package ru.ilya174.mobilebot11.core

import android.content.Context
import android.net.Uri
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * Executes persisted artifact tasks independently of the Activity lifecycle.
 *
 * WorkManager owns scheduling and process-death recovery. Task checkpoints remain
 * the source of truth for the user-visible task state.
 */
class TaskExecutionWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID)
            ?: return Result.failure()

        val repository = TaskRepository(applicationContext)
        val storedTask = repository.get(taskId) ?: return Result.failure()

        if (storedTask.status == TaskStatus.COMPLETED) return Result.success()
        if (storedTask.status != TaskStatus.RUNNING) {
            return failTask(repository, taskId, "Задача не находится в состоянии выполнения.")
        }

        return try {
            // A RUNNING checkpoint means the OS stopped a previous worker attempt.
            // Reset it before safely repeating the idempotent artifact-generation flow.
            val current = repository.get(taskId) ?: return Result.failure()
            val prepared = if (current.executionSteps.any { it.status == ExecutionStepStatus.RUNNING || it.status == ExecutionStepStatus.FAILED }) {
                repository.prepareRetry(taskId)
            } else {
                current
            }
            repository.startStep(taskId, 0)

            val description = prepared.description
            val artifactUri = createArtifact(description)
            completeAndVerify(repository, taskId, artifactUri)
            Result.success()
        } catch (error: Exception) {
            val message = error.message?.takeIf { it.isNotBlank() }
                ?: "Не удалось выполнить задачу."
            failTask(repository, taskId, message)
        }
    }

    private fun createArtifact(description: String): String {
        val taskExecutor = TaskExecutor(applicationContext)
        return when {
            AndroidProjectRequestParser.isAndroidProjectRequest(description) ->
                AndroidProjectTaskRunner(applicationContext).generate(description).artifactUri

            taskExecutor.canCreatePdf(description) ->
                PdfArtifactWriter(applicationContext).create(description)

            taskExecutor.canCreateXlsx(description) ->
                XlsxArtifactWriter(applicationContext).create(description)

            taskExecutor.canCreateDocx(description) ->
                DocxArtifactWriter(applicationContext).create(description)

            taskExecutor.canCreateHtml(description) -> {
                val token = runCatching { GitHubTokenStore(applicationContext).read() }.getOrNull()
                val referenceContext = if (token.isNullOrBlank()) "" else {
                    runCatching {
                        GitHubReferenceResearch().collect(description, token).promptContext
                    }.getOrDefault("")
                }
                val project = LocalProjectGenerator().generate(description, referenceContext)
                ProjectArchiveWriter(applicationContext).createArchive(project)
            }

            else -> throw IllegalArgumentException("Этот тип задачи пока не поддерживается фоновым исполнителем.")
        }
    }

    private fun completeAndVerify(
        repository: TaskRepository,
        taskId: String,
        artifactUri: String
    ) {
        require(artifactUri.isNotBlank()) { "Генератор не вернул адрес сохранённого файла." }
        repository.completeStep(taskId, 0)
        repository.startStep(taskId, 1)

        val readable = runCatching {
            applicationContext.contentResolver
                .openFileDescriptor(Uri.parse(artifactUri), "r")
                ?.use { true } ?: false
        }.getOrDefault(false)

        check(readable) { "Файл создан, но независимая проверка чтения не пройдена." }
        repository.completeStep(taskId, 1)

        val latest = repository.get(taskId)
            ?: throw IllegalStateException("Задача исчезла из хранилища.")
        repository.update(
            TaskStateMachine.transition(
                latest,
                TaskStatus.COMPLETED,
                artifactUri = artifactUri
            )
        )
    }

    private fun failTask(repository: TaskRepository, taskId: String, message: String): Result {
        runCatching {
            val latest = repository.get(taskId) ?: return@runCatching
            val activeStep = latest.executionSteps.indexOfFirst {
                it.status == ExecutionStepStatus.RUNNING
            }
            if (activeStep >= 0) repository.failStep(taskId, activeStep, message)
            val refreshed = repository.get(taskId) ?: return@runCatching
            if (refreshed.status == TaskStatus.RUNNING) {
                repository.update(
                    TaskStateMachine.transition(
                        refreshed,
                        TaskStatus.FAILED,
                        error = message
                    )
                )
            }
        }
        return Result.failure(
            androidx.work.Data.Builder().putString(KEY_ERROR, message.take(500)).build()
        )
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_ERROR = "error"
    }
}
