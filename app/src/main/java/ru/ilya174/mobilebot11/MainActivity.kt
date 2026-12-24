package ru.ilya174.mobilebot11

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ru.ilya174.mobilebot11.core.LocalLlamaGateway
import ru.ilya174.mobilebot11.core.GitHubSync
import ru.ilya174.mobilebot11.core.GitHubTokenStore
import ru.ilya174.mobilebot11.core.GitHubRepositoryExplorer
import ru.ilya174.mobilebot11.core.GitHubRepositoryCandidate
import ru.ilya174.mobilebot11.core.GitHubReferenceResearch
import ru.ilya174.mobilebot11.core.TaskPlanner
import ru.ilya174.mobilebot11.core.TaskExecutor
import ru.ilya174.mobilebot11.core.DocxArtifactWriter
import ru.ilya174.mobilebot11.core.XlsxArtifactWriter
import ru.ilya174.mobilebot11.core.PdfArtifactWriter
import ru.ilya174.mobilebot11.core.LocalProjectGenerator
import ru.ilya174.mobilebot11.core.ProjectArchiveWriter
import ru.ilya174.mobilebot11.core.AgentTask
import ru.ilya174.mobilebot11.core.TaskRepository
import ru.ilya174.mobilebot11.core.TaskStatus
import ru.ilya174.mobilebot11.core.TaskStateMachine
import ru.ilya174.mobilebot11.core.AndroidProjectRequestParser
import ru.ilya174.mobilebot11.core.AndroidProjectTaskRunner
import ru.ilya174.mobilebot11.core.AndroidBuildRequestStore
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var taskInput: EditText
    private lateinit var taskList: LinearLayout
    private lateinit var emptyState: TextView
    private lateinit var statusText: TextView
    private lateinit var addButton: Button
    private lateinit var githubTokenInput: EditText
    private lateinit var githubFilesContainer: LinearLayout
    private lateinit var projectFilesContainer: LinearLayout
    private lateinit var githubRepoQueryInput: EditText
    private lateinit var githubRepoResultsContainer: LinearLayout
    private val githubTokenStore by lazy { GitHubTokenStore(this) }
    private lateinit var repository: TaskRepository
    private val planner = TaskPlanner()
    private val localModel = LocalLlamaGateway()
    private val taskExecutor by lazy { TaskExecutor(this) }
    private val projectGenerator = LocalProjectGenerator()
    private val projectArchiveWriter by lazy { ProjectArchiveWriter(this) }
    private val androidProjectTaskRunner by lazy { AndroidProjectTaskRunner(this) }
    private val androidBuildRequestStore by lazy { AndroidBuildRequestStore(this) }
    private val docxArtifactWriter by lazy { DocxArtifactWriter(this) }
    private val xlsxArtifactWriter by lazy { XlsxArtifactWriter(this) }
    private val pdfArtifactWriter by lazy { PdfArtifactWriter(this) }
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = TaskRepository(this)
        val recoveredTasks = repository.recoverInterruptedTasks()
        window.statusBarColor = Color.rgb(16, 32, 51)
        window.navigationBarColor = Color.rgb(16, 32, 51)
        renderScreen()
        renderTasks()
        if (recoveredTasks > 0) {
            statusText.text = "Восстановлено прерванных задач: $recoveredTasks. Их можно запустить повторно."
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun renderScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(245, 248, 251))
            setPadding(dp(20), dp(24), dp(20), dp(16))
        }
        root.addView(TextView(this).apply {
            text = "MobileBot11"; textSize = 28f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Твой мобильный помощник"; textSize = 15f
            setTextColor(Color.rgb(91, 107, 125)); setPadding(0, dp(4), 0, dp(20))
        })
        root.addView(TextView(this).apply {
            text = "Новая задача"; textSize = 18f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
        })
        taskInput = EditText(this).apply {
            hint = "Например: создай сайт-визитку с формой обратной связи"; textSize = 16f
            minLines = 2; maxLines = 4; gravity = Gravity.TOP
            setPadding(dp(12), dp(12), dp(12), dp(12)); setBackgroundColor(Color.WHITE)
        }
        root.addView(taskInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        addButton = Button(this).apply {
            text = "Запустить задачу"; setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(22, 184, 166)); setOnClickListener { addTask() }
        }
        root.addView(addButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(10) })
        statusText = TextView(this).apply {
            text = "Локальная модель: 127.0.0.1:8080"; textSize = 12f
            setTextColor(Color.rgb(91, 107, 125)); setPadding(0, dp(8), 0, dp(4))
        }
        root.addView(statusText)
        root.addView(TextView(this).apply {
            text = "Синхронизация с GitHub"; textSize = 17f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = if (runCatching { githubTokenStore.read() }.getOrNull() != null) {
                "Токен сохранён на этом устройстве"
            } else {
                "Нужны права Contents и Pull requests: Read and write для mobilebot11"
            }
            textSize = 12f; setTextColor(Color.rgb(91, 107, 125))
        })
        githubTokenInput = EditText(this).apply {
            hint = "Вставь токен GitHub сюда"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            textSize = 14f
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.WHITE)
        }
        root.addView(githubTokenInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        root.addView(Button(this).apply {
            text = "Зашифровать и сохранить токен"
            setOnClickListener {
                val token = githubTokenInput.text.toString().trim()
                if (token.isBlank()) {
                    githubTokenInput.error = "Вставь токен GitHub"
                } else {
                    runCatching { githubTokenStore.save(token) }
                        .onSuccess {
                            githubTokenInput.text.clear()
                            statusText.text = "Токен зашифрован и сохранён только на этом устройстве."
                        }
                        .onFailure { statusText.text = "Не удалось сохранить токен: ${it.message}" }
                }
            }
        })
        root.addView(Button(this).apply {
            text = "Обновить список файлов GitHub"
            setOnClickListener { loadGithubFiles() }
        })
        githubFilesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(githubFilesContainer)

        root.addView(TextView(this).apply {
            text = "Исходники проекта в GitHub"; textSize = 17f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "Просмотр файлов репозитория только для чтения. Скачивание — в Downloads/MobileBot11."
            textSize = 12f; setTextColor(Color.rgb(91, 107, 125))
        })
        root.addView(Button(this).apply {
            text = "Обновить исходники проекта"
            setOnClickListener { loadProjectFiles() }
        })
        projectFilesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(projectFilesContainer)

        root.addView(TextView(this).apply {
            text = "Поиск проектов на GitHub"; textSize = 17f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(16), 0, dp(4))
        })
        root.addView(TextView(this).apply {
            text = "Ищет публичные репозитории и читает README. Чужой код не запускается."
            textSize = 12f; setTextColor(Color.rgb(91, 107, 125))
        })
        githubRepoQueryInput = EditText(this).apply {
            hint = "Например: android offline notes app"
            textSize = 14f; setSingleLine(true)
            setPadding(dp(12), dp(10), dp(12), dp(10)); setBackgroundColor(Color.WHITE)
        }
        root.addView(githubRepoQueryInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        root.addView(Button(this).apply {
            text = "Найти примеры на GitHub"
            setOnClickListener { searchGithubRepositories() }
        })
        githubRepoResultsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        root.addView(githubRepoResultsContainer)

        root.addView(TextView(this).apply {
            text = "Мои задачи"; textSize = 18f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(10))
        })
        val scroll = ScrollView(this)
        taskList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        emptyState = TextView(this).apply {
            text = "Пока задач нет. Добавь первую!"; textSize = 14f
            setTextColor(Color.rgb(110, 124, 140)); setPadding(dp(4), dp(12), dp(4), dp(12))
        }
        scroll.addView(taskList)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }

    private fun addTask() {
        val description = taskInput.text.toString().trim()
        if (description.isEmpty()) {
            taskInput.error = "Напиши, что нужно сделать"
            return
        }
        addButton.isEnabled = false
        statusText.text = "Пробую составить план локальной нейросетью…"
        executor.execute {
            val referenceResearch = if (taskExecutor.canCreateHtml(description)) {
                val token = runCatching { githubTokenStore.read() }.getOrNull()
                if (token.isNullOrBlank()) null else {
                    runCatching { GitHubReferenceResearch().collect(description, token) }.getOrNull()
                }
            } else null
            val referenceContext = referenceResearch?.promptContext.orEmpty()
            val result = runCatching { localModel.createPlan(description, referenceContext) }
            val usedModel = result.isSuccess
            val steps = result.getOrElse { planner.createPlan(description) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val created = repository.create(description, steps)
                taskInput.text.clear()
                addButton.isEnabled = true
                val plannerStatus = if (usedModel) {
                    "План создан локальной моделью llama.cpp"
                } else {
                    "llama.cpp недоступен — использован встроенный шаблонный план"
                }

                when {
                    AndroidProjectRequestParser.isAndroidProjectRequest(description) ->
                        executeAndroidProject(created, description, plannerStatus)
                    taskExecutor.canCreatePdf(description) ->
                        executePdfArtifact(created, description, plannerStatus)
                    taskExecutor.canCreateHtml(description) ->
                        executeHtmlProject(created, description, plannerStatus, referenceContext, referenceResearch?.repositories.orEmpty())
                    taskExecutor.canCreateXlsx(description) ->
                        executeXlsxArtifact(created, description, plannerStatus)
                    taskExecutor.canCreateDocx(description) ->
                        executeDocxArtifact(created, description, plannerStatus)
                    else -> {
                        statusText.text = "$plannerStatus. Автовыполнение этого типа задач пока не подключено."
                        renderTasks()
                    }
                }
            }
        }
    }

    private fun executeAndroidProject(task: AgentTask, description: String, plannerStatus: String) {
        val transitioned = TaskStateMachine.transition(task, TaskStatus.RUNNING)
        repository.update(transitioned)
        val running = repository.startStep(task.id, 0)
        statusText.text = "Создаю безопасный Android-шаблон и собираю ZIP…"
        renderTasks()

        executor.execute {
            val generated = runCatching { androidProjectTaskRunner.generate(description) }
            val artifact = generated.map { it.artifactUri }
            val finished = finishArtifactTask(running, artifact, "Не удалось создать Android-проект")
            repository.update(finished)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = if (finished.status == TaskStatus.COMPLETED) {
                    val project = generated.getOrNull()
                    "Android-проект «${project?.projectName}»: ${project?.fileCount ?: 0} файлов. ZIP сохранён и проверен в Downloads/MobileBot11. $plannerStatus"
                } else {
                    "Не удалось завершить Android-проект: ${finished.error}"
                }
                renderTasks()
            }
        }
    }

    private fun executeHtmlProject(task: AgentTask, description: String, plannerStatus: String, referenceContext: String = "", referenceRepositories: List<String> = emptyList()) {
        val transitioned = TaskStateMachine.transition(task, TaskStatus.RUNNING)
        repository.update(transitioned)
        val running = repository.startStep(task.id, 0)
        statusText.text = "Генерирую файлы веб-проекта и собираю ZIP…"
        renderTasks()

        executor.execute {
            val generatedProject = runCatching { projectGenerator.generate(description, referenceContext) }
            val artifact = generatedProject.mapCatching { project ->
                projectArchiveWriter.createArchive(project)
            }
            val finished = finishArtifactTask(running, artifact, "Не удалось собрать архив проекта")
            repository.update(finished)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = if (finished.status == TaskStatus.COMPLETED) {
                    val projectStatus = generatedProject.getOrNull()?.let { project ->
                        "Создано файлов: ${project.files.size}. ${project.summary}"
                    } ?: "Проект создан."
                    "ZIP-архив веб-проекта сохранён и проверен в Downloads/MobileBot11. $projectStatus $plannerStatus" +
                        if (referenceRepositories.isNotEmpty()) " Использованы справочные README: ${referenceRepositories.joinToString()}" else ""
                } else {
                    "Не удалось завершить веб-проект: ${finished.error}"
                }
                renderTasks()
            }
        }
    }

    private fun executeDocxArtifact(task: AgentTask, description: String, plannerStatus: String) {
        val transitioned = TaskStateMachine.transition(task, TaskStatus.RUNNING)
        repository.update(transitioned)
        val running = repository.startStep(task.id, 0)
        statusText.text = "Создаю документ Word (.docx)…"
        renderTasks()
        executor.execute {
            val artifact = runCatching { docxArtifactWriter.create(description) }
            val finished = finishArtifactTask(running, artifact, "Не удалось создать DOCX")
            repository.update(finished)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = if (finished.status == TaskStatus.COMPLETED) {
                    "Документ Word сохранён и проверен в Downloads/MobileBot11. $plannerStatus"
                } else {
                    "Не удалось завершить DOCX: ${finished.error}"
                }
                renderTasks()
            }
        }
    }

    private fun executePdfArtifact(task: AgentTask, description: String, plannerStatus: String) {
        val transitioned = TaskStateMachine.transition(task, TaskStatus.RUNNING)
        repository.update(transitioned)
        val running = repository.startStep(task.id, 0)
        statusText.text = "Создаю PDF-документ…"
        renderTasks()
        executor.execute {
            val artifact = runCatching { pdfArtifactWriter.create(description) }
            val finished = finishArtifactTask(running, artifact, "Не удалось создать PDF")
            repository.update(finished)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = if (finished.status == TaskStatus.COMPLETED) {
                    "PDF-документ сохранён и проверен в Downloads/MobileBot11. $plannerStatus"
                } else {
                    "Не удалось завершить PDF: ${finished.error}"
                }
                renderTasks()
            }
        }
    }

    private fun executeXlsxArtifact(task: AgentTask, description: String, plannerStatus: String) {
        val transitioned = TaskStateMachine.transition(task, TaskStatus.RUNNING)
        repository.update(transitioned)
        val running = repository.startStep(task.id, 0)
        statusText.text = "Создаю таблицу Excel (.xlsx)…"
        renderTasks()
        executor.execute {
            val artifact = runCatching { xlsxArtifactWriter.create(description) }
            val finished = finishArtifactTask(running, artifact, "Не удалось создать XLSX")
            repository.update(finished)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = if (finished.status == TaskStatus.COMPLETED) {
                    "Таблица Excel сохранена и проверена в Downloads/MobileBot11. $plannerStatus"
                } else {
                    "Не удалось завершить XLSX: ${finished.error}"
                }
                renderTasks()
            }
        }
    }

    /**
     * Persist a checkpoint before and after generation, then independently open the
     * saved URI. A task is completed only when the output can actually be read.
     */
    private fun finishArtifactTask(
        running: AgentTask,
        artifact: Result<String>,
        fallbackError: String
    ): AgentTask {
        val uri = artifact.getOrNull()
        if (uri.isNullOrBlank()) {
            val message = artifact.exceptionOrNull()?.message?.takeIf { it.isNotBlank() } ?: fallbackError
            repository.failStep(running.id, 0, message)
            val latest = repository.get(running.id) ?: running
            return TaskStateMachine.transition(latest, TaskStatus.FAILED, error = message)
        }

        repository.completeStep(running.id, 0)
        repository.startStep(running.id, 1)
        val readable = runCatching {
            contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
        }.getOrDefault(false)

        return if (readable) {
            repository.completeStep(running.id, 1)
            val latest = repository.get(running.id) ?: running
            TaskStateMachine.transition(latest, TaskStatus.COMPLETED, artifactUri = uri)
        } else {
            val message = "Файл создан, но проверка чтения не пройдена. Повтори генерацию."
            repository.failStep(running.id, 1, message)
            val latest = repository.get(running.id) ?: running
            TaskStateMachine.transition(latest, TaskStatus.FAILED, error = message)
        }
    }

    private fun retryTask(task: AgentTask) {
        val isAndroidProject = AndroidProjectRequestParser.isAndroidProjectRequest(task.description)
        val isPdf = taskExecutor.canCreatePdf(task.description)
        val isXlsx = taskExecutor.canCreateXlsx(task.description)
        val isDocx = taskExecutor.canCreateDocx(task.description)
        if (!isAndroidProject && !isPdf && !isXlsx && !isDocx && !taskExecutor.canCreateHtml(task.description)) {
            statusText.text = "Для этого типа задач повторное выполнение пока недоступно."
            return
        }
        val running = runCatching {
            val planned = TaskStateMachine.transition(task, TaskStatus.PLANNED)
            TaskStateMachine.transition(planned, TaskStatus.RUNNING)
        }.getOrElse {
            statusText.text = "Не удалось перезапустить задачу: ${it.message}"
            return
        }
        repository.update(running)
        repository.prepareRetry(task.id)
        val active = repository.startStep(task.id, 0)
        statusText.text = when {
            isAndroidProject -> "Повторно создаю Android-шаблон…"
            isPdf -> "Повторно создаю PDF-документ…"
            isXlsx -> "Повторно создаю таблицу Excel…"
            isDocx -> "Повторно создаю документ Word…"
            else -> "Повторно выполняю веб-проект локальной моделью…"
        }
        renderTasks()

        executor.execute {
            val artifact = runCatching {
                when {
                    isAndroidProject -> androidProjectTaskRunner.generate(task.description).artifactUri
                    isPdf -> pdfArtifactWriter.create(task.description)
                    isXlsx -> xlsxArtifactWriter.create(task.description)
                    isDocx -> docxArtifactWriter.create(task.description)
                    else -> {
                        val project = projectGenerator.generate(task.description)
                        projectArchiveWriter.createArchive(project)
                    }
                }
            }
            val finished = finishArtifactTask(active, artifact, "Не удалось повторно создать проект")
            repository.update(finished)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = if (finished.status == TaskStatus.COMPLETED) {
                    if (isPdf) "PDF-документ повторно создан, сохранён и проверен в Downloads/MobileBot11." else "Повторная генерация завершена, файл сохранён и проверен в Downloads/MobileBot11."
                } else {
                    "Повторная генерация не удалась: ${finished.error}"
                }
                renderTasks()
            }
        }
    }

    private fun submitAndroidBuild(task: AgentTask) {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub в разделе синхронизации."
            return
        }
        statusText.text = "Отправляю безопасный запрос на облачную сборку APK…"
        executor.execute {
            val result = runCatching {
                GitHubSync(this).submitAndroidBuildRequest(task.id, task.description, token)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = result.fold(
                    onSuccess = { branch ->
                        androidBuildRequestStore.save(task.id, branch)
                        renderTasks()
                        "Запрос принят GitHub. Ветка: $branch. Сборка запустится автоматически; APK появится в Actions после успешной проверки."
                    },
                    onFailure = { "Не удалось отправить запрос на сборку: ${it.message}" }
                )
            }
        }
    }

    private fun checkAndroidBuild(task: AgentTask) {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub в разделе синхронизации."
            return
        }
        val branch = androidBuildRequestStore.get(task.id)
        if (branch.isNullOrBlank()) {
            statusText.text = "Для этой задачи ещё не отправлялся запрос облачной сборки."
            return
        }
        statusText.text = "Проверяю статус облачной сборки…"
        executor.execute {
            val result = runCatching {
                val sync = GitHubSync(this)
                val build = sync.getAndroidBuildStatus(branch, token)
                when {
                    build.runId == null -> "Запрос отправлен. GitHub ещё создаёт запуск сборки." to null
                    build.state != "completed" ->
                        "Сборка выполняется: ${build.state}. Проверь ещё раз немного позже." to null
                    build.conclusion != "success" ->
                        "Облачная сборка завершилась: ${build.conclusion ?: "без результата"}. APK не создан." to null
                    build.artifactId == null ->
                        "Сборка прошла, но APK-артефакт не найден или уже истёк." to null
                    else -> {
                        val uri = sync.downloadAndroidBuildApk(build.artifactId, build.runId, token)
                        "APK скачан и сохранён в Downloads/MobileBot11." to uri
                    }
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = result.fold(
                    onSuccess = { it.first },
                    onFailure = { "Не удалось проверить или скачать APK: ${it.message}" }
                )
            }
        }
    }

    private fun uploadArtifactToGitHub(taskId: String, artifactUri: String) {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub в разделе синхронизации."
            return
        }
        statusText.text = "Отправляю файл результата в GitHub…"
        executor.execute {
            val result = runCatching {
                GitHubSync(this).uploadArtifact(
                    Uri.parse(artifactUri), taskId, token,
                    extension = when (contentResolver.getType(Uri.parse(artifactUri))) {
                        "application/zip" -> "zip"
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
                        else -> "html"
                    }
                )
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = result.fold(
                    onSuccess = { "Файл отправлен в GitHub: $it" },
                    onFailure = { "Ошибка синхронизации: ${it.message}" }
                )
            }
        }
    }

    private fun searchGithubRepositories() {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub."
            return
        }
        val query = githubRepoQueryInput.text.toString()
        statusText.text = "Ищу публичные GitHub-репозитории…"
        githubRepoResultsContainer.removeAllViews()
        executor.execute {
            val result = runCatching { GitHubRepositoryExplorer().searchRepositories(query, token) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { repositories ->
                    statusText.text = "Найдено подходящих репозиториев: ${repositories.size}"
                    if (repositories.isEmpty()) {
                        githubRepoResultsContainer.addView(TextView(this).apply {
                            text = "Ничего не найдено. Попробуй изменить поисковую фразу."
                            textSize = 13f; setTextColor(Color.rgb(91, 107, 125))
                        })
                    } else {
                        repositories.forEach { candidate ->
                            val card = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(10), dp(8), dp(10), dp(8))
                                setBackgroundColor(Color.WHITE)
                            }
                            card.addView(TextView(this).apply {
                                text = candidate.fullName
                                textSize = 14f; setTextColor(Color.rgb(31, 45, 61))
                                setTypeface(null, Typeface.BOLD)
                            })
                            val metadata = listOfNotNull(
                                candidate.language.takeIf { it.isNotBlank() },
                                "★ ${candidate.stars}"
                            ).joinToString(" · ")
                            card.addView(TextView(this).apply {
                                text = metadata; textSize = 11f
                                setTextColor(Color.rgb(91, 107, 125))
                            })
                            if (candidate.description.isNotBlank()) {
                                card.addView(TextView(this).apply {
                                    text = candidate.description; textSize = 12f
                                    setTextColor(Color.rgb(75, 89, 105))
                                })
                            }
                            card.addView(Button(this).apply {
                                text = "Читать README"
                                setOnClickListener { showGithubReadme(candidate) }
                            })
                            githubRepoResultsContainer.addView(card, LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(6) })
                        }
                    }
                }.onFailure { error ->
                    statusText.text = "Поиск GitHub не удался: ${error.message}"
                }
            }
        }
    }

    private fun showGithubReadme(candidate: GitHubRepositoryCandidate) {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub."
            return
        }
        statusText.text = "Читаю README ${candidate.fullName}…"
        executor.execute {
            val result = runCatching { GitHubRepositoryExplorer().readReadme(candidate.fullName, token) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { readme ->
                    val content = readme.content + if (readme.truncated) {
                        "\n\n[Показана безопасная часть README; текст обрезан по лимиту. ]"
                    } else ""
                    val body = ScrollView(this).apply {
                        addView(TextView(this@MainActivity).apply {
                            text = content; textSize = 13f
                            setTextColor(Color.rgb(31, 45, 61))
                            setPadding(dp(14), dp(12), dp(14), dp(12))
                        })
                    }
                    AlertDialog.Builder(this)
                        .setTitle("${candidate.fullName} · ${readme.fileName}")
                        .setView(body)
                        .setPositiveButton("Закрыть", null)
                        .show()
                    statusText.text = "README загружен. Содержимое показано как недоверочный справочный текст."
                }.onFailure { error ->
                    statusText.text = "Не удалось прочитать README: ${error.message}"
                }
            }
        }
    }

    private fun loadGithubFiles() {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub."
            return
        }
        statusText.text = "Получаю список файлов из GitHub…"
        githubFilesContainer.removeAllViews()
        executor.execute {
            val result = runCatching { GitHubSync(this).listArtifacts(token) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { files ->
                    statusText.text = "Файлов в папке artifacts: ${files.size}"
                    if (files.isEmpty()) {
                        githubFilesContainer.addView(TextView(this).apply {
                            text = "Пока нет файлов в папке artifacts репозитория."
                            textSize = 13f
                            setTextColor(Color.rgb(91, 107, 125))
                        })
                    } else {
                        files.forEach { file ->
                            val item = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(10), dp(8), dp(10), dp(8))
                                setBackgroundColor(Color.WHITE)
                            }
                            item.addView(TextView(this).apply {
                                text = file.name
                                textSize = 14f
                                setTextColor(Color.rgb(31, 45, 61))
                                setTypeface(null, Typeface.BOLD)
                            })
                            item.addView(TextView(this).apply {
                                text = "${file.size} байт"
                                textSize = 11f
                                setTextColor(Color.rgb(91, 107, 125))
                            })
                            item.addView(Button(this).apply {
                                text = "Скачать на телефон"
                                setOnClickListener { downloadGithubFile(file.path) }
                            })
                            githubFilesContainer.addView(item, LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(6) })
                        }
                    }
                }.onFailure {
                    statusText.text = "Не удалось получить список GitHub: ${it.message}"
                }
            }
        }
    }

    private fun loadProjectFiles() {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub."
            return
        }
        statusText.text = "Читаю дерево файлов репозитория…"
        projectFilesContainer.removeAllViews()
        executor.execute {
            val result = runCatching { GitHubSync(this).listProjectFiles(token) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { files ->
                    statusText.text = "Найдено исходных и проектных файлов: ${files.size}"
                    if (files.isEmpty()) {
                        projectFilesContainer.addView(TextView(this).apply {
                            text = "Подходящих файлов не найдено."
                            textSize = 13f
                            setTextColor(Color.rgb(91, 107, 125))
                        })
                    } else {
                        files.forEach { file ->
                            val item = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                                setPadding(dp(10), dp(8), dp(10), dp(8))
                                setBackgroundColor(Color.WHITE)
                            }
                            item.addView(TextView(this).apply {
                                text = file.path
                                textSize = 13f
                                setTextColor(Color.rgb(31, 45, 61))
                                setTypeface(null, Typeface.BOLD)
                            })
                            item.addView(TextView(this).apply {
                                text = "${file.size} байт"
                                textSize = 11f
                                setTextColor(Color.rgb(91, 107, 125))
                            })
                            item.addView(Button(this).apply {
                                text = "Скачать исходник"
                                setOnClickListener { downloadGithubFile(file.path) }
                            })
                            projectFilesContainer.addView(item, LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(6) })
                        }
                    }
                }.onFailure {
                    statusText.text = "Не удалось прочитать репозиторий: ${it.message}"
                }
            }
        }
    }

    private fun downloadGithubFile(path: String) {
        val token = runCatching { githubTokenStore.read() }.getOrNull()
        if (token.isNullOrBlank()) {
            statusText.text = "Сначала сохрани токен GitHub."
            return
        }
        statusText.text = "Скачиваю файл из GitHub…"
        executor.execute {
            val result = runCatching { GitHubSync(this).downloadArtifact(path, token) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                statusText.text = result.fold(
                    onSuccess = { "Файл сохранён в Downloads/MobileBot11: ${path.substringAfterLast("/")}" },
                    onFailure = { "Ошибка скачивания: ${it.message}" }
                )
            }
        }
    }

    private fun renderTasks() {
        taskList.removeAllViews()
        val tasks = repository.getAll()
        if (tasks.isEmpty()) {
            taskList.addView(emptyState)
            return
        }
        tasks.forEach { task ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundColor(Color.WHITE)
            }
            card.addView(TextView(this).apply {
                text = task.description; textSize = 16f
                setTextColor(Color.rgb(31, 45, 61)); setTypeface(null, Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = "Статус: ${task.status.title}"; textSize = 12f
                setTextColor(Color.rgb(22, 145, 132)); setPadding(0, dp(6), 0, dp(8))
            })
            card.addView(TextView(this).apply {
                text = "Повторных запусков: ${task.attemptCount}"
                textSize = 11f; setTextColor(Color.rgb(91, 107, 125))
            })
            val progressText = task.executionSteps.joinToString("\n") { step ->
                val marker = when (step.status) {
                    ru.ilya174.mobilebot11.core.ExecutionStepStatus.PENDING -> "○"
                    ru.ilya174.mobilebot11.core.ExecutionStepStatus.RUNNING -> "◌"
                    ru.ilya174.mobilebot11.core.ExecutionStepStatus.COMPLETED -> "✓"
                    ru.ilya174.mobilebot11.core.ExecutionStepStatus.FAILED -> "!"
                }
                "$marker ${step.title}: ${step.status.title}" +
                    (step.error?.let { " — $it" } ?: "")
            }
            card.addView(TextView(this).apply {
                text = "Ход выполнения:\n$progressText"
                textSize = 12f; setTextColor(Color.rgb(75, 89, 105))
                setPadding(0, dp(6), 0, dp(8))
            })
            val numberedSteps = task.steps.mapIndexed { index, step -> "${index + 1}. $step" }
            card.addView(TextView(this).apply {
                text = "План:\n" + numberedSteps.joinToString("\n")
                textSize = 13f; setTextColor(Color.rgb(75, 89, 105))
            })
            task.error?.let { message ->
                card.addView(TextView(this).apply {
                    text = "Ошибка: $message"; textSize = 12f
                    setTextColor(Color.rgb(180, 55, 55)); setPadding(0, dp(8), 0, 0)
                })
            }
            if (task.status == TaskStatus.FAILED && (AndroidProjectRequestParser.isAndroidProjectRequest(task.description) || taskExecutor.canCreatePdf(task.description) || taskExecutor.canCreateHtml(task.description) || taskExecutor.canCreateDocx(task.description) || taskExecutor.canCreateXlsx(task.description))) {
                card.addView(Button(this).apply {
                    text = "Повторить генерацию"
                    setOnClickListener { retryTask(task) }
                })
            }
            task.artifactUri?.let { artifact ->
                card.addView(Button(this).apply {
                    text = "Открыть файл результата"
                    setOnClickListener {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(artifact), contentResolver.getType(Uri.parse(artifact)) ?: "application/octet-stream")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { startActivity(intent) }.onFailure {
                            statusText.text = "Не найдено приложение для открытия этого файла"
                        }
                    }
                })
                if (task.status == TaskStatus.COMPLETED &&
                    AndroidProjectRequestParser.isAndroidProjectRequest(task.description)
                ) {
                    if (androidBuildRequestStore.get(task.id) != null) {
                        card.addView(Button(this).apply {
                            text = "Проверить сборку / скачать APK"
                            setOnClickListener { checkAndroidBuild(task) }
                        })
                    }
                    card.addView(Button(this).apply {
                        text = "Собрать APK в облаке"
                        setOnClickListener {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Запустить облачную сборку?")
                                .setMessage("В GitHub будет отправлено только проверенное описание Android-проекта. Исходники, Gradle-скрипты и команды с телефона не загружаются. GitHub соберёт APK из выбранного безопасного шаблона: стартовый экран, счётчик, заметки, список задач или калькулятор.")
                                .setPositiveButton("Запустить сборку") { _, _ -> submitAndroidBuild(task) }
                                .setNegativeButton("Отмена", null)
                                .show()
                        }
                    })
                }
                card.addView(Button(this).apply {
                    text = "Подготовить Pull Request"
                    setOnClickListener {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Отправить результат на проверку?")
                            .setMessage("Файл результата будет загружен в отдельную ветку GitHub и оформлен как Pull Request. Основная ветка main не изменится. Слияние автоматически выполняться не будет.")
                            .setPositiveButton("Создать Pull Request") { _, _ ->
                                uploadArtifactToGitHub(task.id, artifact)
                            }
                            .setNegativeButton("Отмена", null)
                            .show()
                    }
                })
            }
            taskList.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
