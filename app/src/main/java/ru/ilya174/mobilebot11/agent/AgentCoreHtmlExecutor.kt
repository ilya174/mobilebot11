package ru.ilya174.mobilebot11.agent

import java.security.MessageDigest

/**
 * Runs the HTML artifact tool exclusively through the AgentExecutionGate.
 * Planning, policy evaluation, lifecycle state, audit and the handler all share
 * the same validated tool contract.
 */
class AgentCoreHtmlExecutor(
    private val store: AgentLifecycleStore,
    private val createPlan: (description: String, taskId: String, registry: ToolRegistry) -> TaskPlanV1,
    private val createArtifact: (description: String) -> String,
    private val now: () -> Long = System::currentTimeMillis
) {
    fun execute(description: String, taskId: String): String {
        require(description.isNotBlank()) { "Описание HTML-проекта не может быть пустым" }
        require(description.length <= MAX_DESCRIPTION_CHARS) { "Описание HTML-проекта слишком длинное" }
        require(taskId.matches(Regex("[A-Za-z0-9._:-]{1,128}"))) { "Некорректный taskId" }

        val registry = AgentToolCatalog.htmlExecutionRegistry(ToolHandler { input ->
            val requestedDescription = input["description"]
                ?: throw IllegalArgumentException("В плане отсутствует описание HTML-проекта")
            require(requestedDescription == description) {
                "План изменил исходное задание пользователя"
            }
            val artifactUri = createArtifact(requestedDescription)
            require(artifactUri.isNotBlank()) { "HTML-генератор не вернул адрес архива" }
            ToolResult(mapOf("artifactUri" to artifactUri))
        })

        val plan = createPlan(description, taskId, registry)
        TaskPlanValidator.validate(plan, taskId, registry)
        require(plan.steps.size == 1) { "HTML-задача должна содержать ровно один исполняемый шаг" }
        val step = plan.steps.single()
        require(step.toolId == HTML_TOOL_ID) { "План содержит неподдерживаемый инструмент" }
        require(step.input["description"] == description) {
            "План не сохранил исходное задание пользователя без изменений"
        }

        val planHash = AgentExecutionGate.hashPlan(plan)
        prepareTask(taskId, planHash)
        prepareStep(taskId, step.stepId)

        val context = ExecutionContext(
            resourceId = "artifact:html:$taskId",
            resourceFingerprint = sha256(description)
        )
        val gate = AgentExecutionGate(
            registry = registry,
            policyEngine = PolicyEngine(registry),
            approvals = store,
            states = store,
            audit = store,
            now = now
        )
        val result = gate.execute(plan, step, context)
        if (!result.executed) {
            fail(taskId, step.stepId, planHash)
            throw IllegalStateException(result.reason ?: "Agent Core отклонил выполнение HTML-инструмента")
        }

        val artifactUri = result.output?.values?.get("artifactUri")
            ?.takeIf { it.isNotBlank() }
            ?: run {
                fail(taskId, step.stepId, planHash)
                throw IllegalStateException("Agent Core не получил адрес созданного архива")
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
        const val HTML_TOOL_ID = "workspace.create_html"
        const val MAX_DESCRIPTION_CHARS = 2_000
    }
}
