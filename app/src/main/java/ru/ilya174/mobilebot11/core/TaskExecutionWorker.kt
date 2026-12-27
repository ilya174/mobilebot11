package ru.ilya174.mobilebot11.core

import ru.ilya174.mobilebot11.agent.AgentCoreArtifactExecutor
import ru.ilya174.mobilebot11.agent.AgentToolCatalog
import ru.ilya174.mobilebot11.agent.AgentExecutionGate
import ru.ilya174.mobilebot11.agent.TaskPlanJsonCodec
import ru.ilya174.mobilebot11.agent.ToolHandler
import org.json.JSONObject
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
            val current = repository.get(taskId) ?: return Result.failure()
            val savedArtifact = current.artifactUri?.takeIf(::isReadable)

            if (savedArtifact != null) {
                // The artifact URI was committed before verification. Resume at verification
                // instead of generating a duplicate file after process death.
                repository.prepareArtifactVerification(taskId)
                verifyArtifact(savedArtifact)
                completeRecoveredAgentArtifact(repository, taskId)
                repository.completeStep(taskId, 1)
                completeTask(repository, taskId, savedArtifact)
            } else {
                if (current.artifactUri != null) {
                    // A stale/unreadable URI must not be mistaken for a completed artifact.
                    repository.update(current.copy(artifactUri = null))
                }
                val latest = repository.get(taskId) ?: return Result.failure()
                if (latest.executionSteps.any { it.status != ExecutionStepStatus.PENDING }) {
                    repository.prepareRetry(taskId)
                }
                repository.startStep(taskId, 0)

                val artifactUri = createArtifact(repository, current.id, current.description)
                require(artifactUri.isNotBlank()) { "Генератор не вернул адрес сохранённого файла." }

                // Persist the URI immediately. A later worker attempt can verify this exact file.
                val afterCreation = repository.get(taskId)
                    ?: throw IllegalStateException("Задача исчезла из хранилища.")
                repository.update(afterCreation.copy(artifactUri = artifactUri))

                repository.completeStep(taskId, 0)
                repository.startStep(taskId, 1)
                verifyArtifact(artifactUri)
                repository.completeStep(taskId, 1)
                completeTask(repository, taskId, artifactUri)
            }
            Result.success()
        } catch (error: Exception) {
            val message = error.message?.takeIf { it.isNotBlank() }
                ?: "Не удалось выполнить задачу."
            failTask(repository, taskId, message)
        }
    }

    private fun isReadable(artifactUri: String): Boolean = runCatching {
        applicationContext.contentResolver
            .openFileDescriptor(Uri.parse(artifactUri), "r")
            ?.use { true } ?: false
    }.getOrDefault(false)

    private fun verifyArtifact(artifactUri: String) {
        check(isReadable(artifactUri)) {
            "Файл создан, но независимая проверка чтения не пройдена."
        }
    }

    private fun completeTask(
        repository: TaskRepository,
        taskId: String,
        artifactUri: String
    ) {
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

    private fun completeRecoveredAgentArtifact(repository: TaskRepository, taskId: String) {
        val task = repository.get(taskId) ?: throw IllegalStateException("Задача не найдена при восстановлении")
        val rawPlan = task.agentPlanJson ?: return
        val planJson = JSONObject(rawPlan)
        val steps = planJson.optJSONArray("steps")
            ?: throw IllegalStateException("Сохранённый план Agent Core не содержит шаги")
        require(steps.length() == 1) { "Сохранённый план Agent Core содержит недопустимое число шагов" }
        val toolId = steps.getJSONObject(0).getString("toolId")
        val registry = AgentToolCatalog.executionRegistry(toolId, ToolHandler {
            throw IllegalStateException("Восстановление не должно повторно запускать генератор")
        })
        val plan = TaskPlanJsonCodec.decodeAndValidate(rawPlan, taskId, registry)
        require(task.agentPlanVersion == plan.schemaVersion) {
            "Версия сохранённого плана Agent Core не совпадает"
        }
        require(task.agentPlanHash == AgentExecutionGate.hashPlan(plan)) {
            "Хеш сохранённого плана Agent Core не совпадает"
        }
        AgentCoreArtifactExecutor.completeRecoveredArtifact(
            RoomAgentRuntimeStore(applicationContext),
            plan
        )
    }

    private fun executeAgentArtifact(
        repository: TaskRepository,
        toolId: String,
        taskId: String,
        description: String,
        createArtifact: (String) -> String
    ): String = AgentCoreArtifactExecutor(
        toolId = toolId,
        store = RoomAgentRuntimeStore(applicationContext),
        createPlan = { request, id, registry ->
            LocalLlamaGateway().createStructuredPlan(request, id, registry)
        },
        createArtifact = createArtifact,
        persistArtifact = { artifactUri ->
            val latest = repository.get(taskId)
                ?: throw IllegalStateException("Задача исчезла до сохранения результата Agent Core")
            repository.update(latest.copy(artifactUri = artifactUri))
        },
        loadSavedPlan = { id, registry ->
            val savedTask = repository.get(id)
            val rawPlan = savedTask?.agentPlanJson
            if (savedTask == null || rawPlan.isNullOrBlank()) {
                null
            } else {
                val savedPlan = TaskPlanJsonCodec.decodeAndValidate(rawPlan, id, registry)
                require(savedTask.agentPlanVersion == savedPlan.schemaVersion) {
                    "Версия сохранённого плана Agent Core не совпадает"
                }
                require(savedTask.agentPlanHash == AgentExecutionGate.hashPlan(savedPlan)) {
                    "Хеш сохранённого плана Agent Core не совпадает"
                }
                savedPlan
            }
        },
        persistPlan = { plan ->
            val latest = repository.get(taskId)
                ?: throw IllegalStateException("Задача исчезла до сохранения плана Agent Core")
            repository.update(latest.copy(
                agentPlanJson = TaskPlanJsonCodec.encode(plan),
                agentPlanHash = AgentExecutionGate.hashPlan(plan),
                agentPlanVersion = plan.schemaVersion
            ))
        }
    ).execute(description, taskId)

    private fun createArtifact(repository: TaskRepository, taskId: String, description: String): String {
        val taskExecutor = TaskExecutor(applicationContext)
        return when {
            AndroidProjectRequestParser.isAndroidProjectRequest(description) ->
                AndroidProjectTaskRunner(applicationContext).generate(description).artifactUri

            taskExecutor.canCreatePdf(description) ->
                executeAgentArtifact(repository, AgentToolCatalog.PDF_TOOL_ID, taskId, description) {
                    PdfArtifactWriter(applicationContext).create(it)
                }

            taskExecutor.canCreateXlsx(description) ->
                executeAgentArtifact(repository, AgentToolCatalog.XLSX_TOOL_ID, taskId, description) {
                    XlsxArtifactWriter(applicationContext).create(it)
                }

            taskExecutor.canCreateDocx(description) ->
                executeAgentArtifact(repository, AgentToolCatalog.DOCX_TOOL_ID, taskId, description) {
                    DocxArtifactWriter(applicationContext).create(it)
                }

            taskExecutor.canCreateHtml(description) -> {
                val token = runCatching { GitHubTokenStore(applicationContext).read() }.getOrNull()
                val referenceContext = if (token.isNullOrBlank()) "" else {
                    runCatching {
                        GitHubReferenceResearch().collect(description, token).promptContext
                    }.getOrDefault("")
                }
                executeAgentArtifact(repository, AgentToolCatalog.HTML_TOOL_ID, taskId, description) { request ->
                    val project = LocalProjectGenerator().generate(request, referenceContext)
                    ProjectArchiveWriter(applicationContext).createArchive(project)
                }
            }

            else -> throw IllegalArgumentException("Этот тип задачи пока не поддерживается фоновым исполнителем.")
        }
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
