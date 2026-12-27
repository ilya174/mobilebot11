package ru.ilya174.mobilebot11.agent

import java.security.MessageDigest

/**
 * Executes one local artifact tool through AgentExecutionGate. The requested tool
 * is fixed by the application; the model cannot switch output formats.
 */
class AgentCoreArtifactExecutor(
    private val toolId: String,
    private val store: AgentLifecycleStore,
    private val createPlan: (description: String, taskId: String, registry: ToolRegistry) -> TaskPlanV1,
    private val createArtifact: (description: String) -> String,
    private val persistArtifact: ((artifactUri: String) -> Unit)? = null,
    private val loadSavedPlan: ((taskId: String, registry: ToolRegistry) -> TaskPlanV1?)? = null,
    private val persistPlan: ((TaskPlanV1) -> Unit)? = null,
    private val now: () -> Long = System::currentTimeMillis
) {
    fun execute(description: String, taskId: String): String {
        require(description.isNotBlank()) { "Описание задачи не может быть пустым" }
        require(description.length <= MAX_DESCRIPTION_CHARS) { "Описание задачи слишком длинное" }
        require(taskId.matches(Regex("[A-Za-z0-9._:-]{1,128}"))) { "Некорректный taskId" }

        val registry = AgentToolCatalog.executionRegistry(toolId, ToolHandler { input ->
            val requestedDescription = input["description"]
                ?: throw IllegalArgumentException("В плане отсутствует описание задачи")
            require(requestedDescription == description) {
                "План изменил исходное задание пользователя"
            }
            val artifactUri = createArtifact(requestedDescription)
            require(artifactUri.isNotBlank()) { "Генератор не вернул адрес сохранённого файла" }
            persistArtifact?.invoke(artifactUri)
            ToolResult(mapOf("artifactUri" to artifactUri))
        })

        val savedPlan = loadSavedPlan?.invoke(taskId, registry)
        val plan = savedPlan ?: createPlan(description, taskId, registry)
        TaskPlanValidator.validate(plan, taskId, registry)
        require(plan.steps.size == 1) { "Задача создания файла должна содержать ровно один исполняемый шаг" }
        val step = plan.steps.single()
        require(step.toolId == toolId) { "План выбрал другой тип инструмента для этой задачи" }
        require(step.input["description"] == description) {
            "План не сохранил исходное задание пользователя без изменений"
        }
        if (savedPlan == null) persistPlan?.invoke(plan)

        val planHash = AgentExecutionGate.hashPlan(plan)
        prepareTask(taskId, planHash)
        prepareStep(taskId, step.stepId)

        val result = AgentExecutionGate(
            registry = registry,
            policyEngine = PolicyEngine(registry),
            approvals = store,
            states = store,
            audit = store,
            now = now
        ).execute(
            plan,
            step,
            ExecutionContext(
                resourceId = "artifact:$toolId:$taskId",
                resourceFingerprint = sha256(description)
            )
        )
        if (!result.executed) {
            fail(taskId, step.stepId, planHash)
            throw IllegalStateException(result.reason ?: "Agent Core отклонил выполнение инструмента")
        }

        val artifactUri = result.output?.values?.get("artifactUri")
            ?.takeIf { it.isNotBlank() }
            ?: run {
                fail(taskId, step.stepId, planHash)
                throw IllegalStateException("Agent Core не получил адрес созданного файла")
            }

        store.transitionStep(taskId, step.stepId, AgentStepState.RUNNING, now())
        store.transitionStep(taskId, step.stepId, AgentStepState.COMPLETED, now())
        store.transitionTask(taskId, AgentTaskState.COMPLETED, planHash, now())
        return artifactUri
    }

    private fun prepareTask(taskId: String, planHash: String) {
        when (store.taskState(taskId)) {
            null -> {
                store.transitionTask(taskId, AgentTaskState.DRAFT, planHash, now())
                store.transitionTask(taskId, AgentTaskState.PLANNED, planHash, now())
            }
            AgentTaskState.DRAFT -> store.transitionTask(taskId, AgentTaskState.PLANNED, planHash, now())
            AgentTaskState.FAILED -> store.transitionTask(taskId, AgentTaskState.PLANNED, planHash, now())
            AgentTaskState.RUNNING -> {
                store.transitionTask(taskId, AgentTaskState.FAILED, planHash, now())
                store.transitionTask(taskId, AgentTaskState.PLANNED, planHash, now())
            }
            AgentTaskState.PLANNED, AgentTaskState.READY -> Unit
            else -> throw IllegalStateException("Задача Agent Core не готова к повторному выполнению")
        }
        if (store.taskState(taskId) == AgentTaskState.PLANNED) {
            store.transitionTask(taskId, AgentTaskState.READY, planHash, now())
        }
        if (store.taskState(taskId) == AgentTaskState.READY) {
            store.transitionTask(taskId, AgentTaskState.RUNNING, planHash, now())
        }
        check(store.taskState(taskId) == AgentTaskState.RUNNING) {
            "Не удалось перевести задачу Agent Core в RUNNING"
        }
    }

    private fun prepareStep(taskId: String, stepId: String) {
        when (store.stepState(taskId, stepId)) {
            null -> store.transitionStep(taskId, stepId, AgentStepState.PENDING, now())
            AgentStepState.FAILED -> store.transitionStep(taskId, stepId, AgentStepState.PENDING, now())
            AgentStepState.RUNNING -> {
                store.transitionStep(taskId, stepId, AgentStepState.FAILED, now())
                store.transitionStep(taskId, stepId, AgentStepState.PENDING, now())
            }
            AgentStepState.PENDING, AgentStepState.READY -> Unit
            else -> throw IllegalStateException("Шаг Agent Core не готов к выполнению")
        }
        if (store.stepState(taskId, stepId) == AgentStepState.PENDING) {
            store.transitionStep(taskId, stepId, AgentStepState.READY, now())
        }
        check(store.stepState(taskId, stepId) == AgentStepState.READY) {
            "Не удалось перевести шаг Agent Core в READY"
        }
    }

    private fun fail(taskId: String, stepId: String, planHash: String) {
        if (store.stepState(taskId, stepId) == AgentStepState.READY) {
            store.transitionStep(taskId, stepId, AgentStepState.FAILED, now())
        }
        if (store.taskState(taskId) == AgentTaskState.RUNNING) {
            store.transitionTask(taskId, AgentTaskState.FAILED, planHash, now())
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        const val MAX_DESCRIPTION_CHARS = 2_000

        /** Completes Agent Core checkpoints only after the worker independently opens the saved artifact. */
        fun completeRecoveredArtifact(
            store: AgentLifecycleStore,
            plan: TaskPlanV1,
            now: () -> Long = System::currentTimeMillis
        ) {
            require(plan.steps.size == 1) { "Сохранённый план содержит недопустимое число шагов" }
            val planHash = AgentExecutionGate.hashPlan(plan)
            val step = plan.steps.single()

            when (store.stepState(plan.taskId, step.stepId)) {
                null -> store.transitionStep(plan.taskId, step.stepId, AgentStepState.PENDING, now())
                AgentStepState.FAILED -> store.transitionStep(plan.taskId, step.stepId, AgentStepState.PENDING, now())
                AgentStepState.PENDING -> Unit
                AgentStepState.AWAITING_APPROVAL, AgentStepState.BLOCKED ->
                    throw IllegalStateException("Сохранённый шаг Agent Core заблокирован")
                AgentStepState.READY, AgentStepState.RUNNING, AgentStepState.COMPLETED -> Unit
            }
            if (store.stepState(plan.taskId, step.stepId) == AgentStepState.PENDING) {
                store.transitionStep(plan.taskId, step.stepId, AgentStepState.READY, now())
            }
            if (store.stepState(plan.taskId, step.stepId) == AgentStepState.READY) {
                store.transitionStep(plan.taskId, step.stepId, AgentStepState.RUNNING, now())
            }
            if (store.stepState(plan.taskId, step.stepId) == AgentStepState.RUNNING) {
                store.transitionStep(plan.taskId, step.stepId, AgentStepState.COMPLETED, now())
            }

            when (store.taskState(plan.taskId)) {
                null -> throw IllegalStateException("Состояние задачи Agent Core отсутствует")
                AgentTaskState.DRAFT -> {
                    store.transitionTask(plan.taskId, AgentTaskState.PLANNED, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.READY, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.RUNNING, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.COMPLETED, planHash, now())
                }
                AgentTaskState.PLANNED -> {
                    store.transitionTask(plan.taskId, AgentTaskState.READY, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.RUNNING, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.COMPLETED, planHash, now())
                }
                AgentTaskState.READY -> {
                    store.transitionTask(plan.taskId, AgentTaskState.RUNNING, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.COMPLETED, planHash, now())
                }
                AgentTaskState.RUNNING -> store.transitionTask(plan.taskId, AgentTaskState.COMPLETED, planHash, now())
                AgentTaskState.FAILED -> {
                    store.transitionTask(plan.taskId, AgentTaskState.PLANNED, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.READY, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.RUNNING, planHash, now())
                    store.transitionTask(plan.taskId, AgentTaskState.COMPLETED, planHash, now())
                }
                AgentTaskState.COMPLETED -> Unit
                AgentTaskState.AWAITING_APPROVAL, AgentTaskState.BLOCKED ->
                    throw IllegalStateException("Задача Agent Core заблокирована и не может быть восстановлена автоматически")
            }
        }
    }
}
