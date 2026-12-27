package ru.ilya174.mobilebot11.agent

/**
 * Executes the external GitHub publication action only after an exact, one-shot
 * approval has been issued for the selected branch and artifact fingerprint.
 */
class AgentCoreGitHubPublishExecutor(
    private val store: AgentLifecycleStore,
    private val createPlan: (description: String, taskId: String, registry: ToolRegistry) -> TaskPlanV1,
    private val publish: (targetBranch: String, path: String) -> String,
    private val now: () -> Long = System::currentTimeMillis
) {
    fun execute(
        description: String,
        taskId: String,
        targetBranch: String,
        path: String,
        artifactFingerprint: String,
        userConfirmedExactAction: Boolean
    ): String {
        require(userConfirmedExactAction) { "Подтверждение точной операции GitHub обязательно" }
        require(description.isNotBlank() && description.length <= MAX_DESCRIPTION_CHARS)
        require(taskId.matches(Regex("[A-Za-z0-9._:-]{1,128}")))
        require(TARGET_BRANCH.matches(targetBranch)) { "Недопустимая рабочая ветка GitHub" }
        require(path.matches(ARTIFACT_PATH)) { "Недопустимый путь публикуемого файла" }
        require(artifactFingerprint.matches(Regex("[a-f0-9]{64}"))) { "Некорректный отпечаток файла" }

        val spec = ToolSpec(
            toolId = TOOL_ID,
            riskLevel = RiskLevel.R2,
            requiredInputs = setOf("targetBranch", "path"),
            maxTimeoutMs = 120_000L,
            maxOutputBytes = 4096L,
            idempotent = false,
            allowedBranchPrefixes = setOf("agent/")
        )
        val planningRegistry = ToolRegistry(listOf(ToolRegistration(spec)))
        val planDescription = buildString {
            append(description)
            append("\n\nПодготовь единственный шаг публикации результата в GitHub.")
            append("\nТочная рабочая ветка: ").append(targetBranch)
            append("\nТочный путь файла: ").append(path)
            append("\nЦелевая база Pull Request: main. Слияние запрещено.")
        }
        val plan = createPlan(planDescription, taskId, planningRegistry)
        TaskPlanValidator.validate(plan, taskId, planningRegistry)
        require(plan.steps.size == 1) { "Публикация должна содержать ровно один шаг" }
        val step = plan.steps.single()
        require(step.toolId == TOOL_ID) { "План выбрал неподдерживаемый инструмент" }
        require(step.input["targetBranch"] == targetBranch) {
            "План изменил подтверждённую рабочую ветку"
        }
        require(step.input["path"] == path) {
            "План изменил подтверждённый путь файла"
        }

        val context = ExecutionContext(
            resourceId = "branch:$targetBranch",
            resourceFingerprint = artifactFingerprint
        )
        val gate = AgentExecutionGate(
            registry = ToolRegistry(listOf(ToolRegistration(spec, ToolHandler { input ->
                require(input["targetBranch"] == targetBranch && input["path"] == path) {
                    "Входные данные публикации изменились после подтверждения"
                }
                val pullRequestUrl = publish(targetBranch, path)
                require(pullRequestUrl.startsWith("https://github.com/")) {
                    "GitHub не вернул безопасную ссылку на Pull Request"
                }
                ToolResult(mapOf("pullRequestUrl" to pullRequestUrl))
            }))),
            policyEngine = PolicyEngine(ToolRegistry(listOf(ToolRegistration(spec, ToolHandler { ToolResult() })))),
            approvals = store,
            states = store,
            audit = store,
            now = now
        )

        prepareApprovalState(taskId, step.stepId, AgentExecutionGate.hashPlan(plan))
        val approval = gate.issueApproval(
            plan = plan,
            step = step,
            context = context,
            userConfirmedExactAction = userConfirmedExactAction
        )
        store.transitionStep(taskId, step.stepId, AgentStepState.READY, now())
        store.transitionTask(taskId, AgentTaskState.READY, approval.planHash, now())
        store.transitionTask(taskId, AgentTaskState.RUNNING, approval.planHash, now())

        val result = gate.execute(plan, step, context, approval.approvalId)
        if (!result.executed) {
            store.transitionStep(taskId, step.stepId, AgentStepState.FAILED, now())
            store.transitionTask(taskId, AgentTaskState.FAILED, approval.planHash, now())
            throw IllegalStateException(result.reason ?: "Agent Core отклонил публикацию GitHub")
        }
        store.transitionStep(taskId, step.stepId, AgentStepState.RUNNING, now())
        store.transitionStep(taskId, step.stepId, AgentStepState.COMPLETED, now())
        store.transitionTask(taskId, AgentTaskState.COMPLETED, approval.planHash, now())
        return result.output?.values?.get("pullRequestUrl")
            ?: throw IllegalStateException("Agent Core не получил ссылку на Pull Request")
    }

    private fun prepareApprovalState(taskId: String, stepId: String, planHash: String) {
        store.transitionTask(taskId, AgentTaskState.DRAFT, planHash, now())
        store.transitionTask(taskId, AgentTaskState.PLANNED, planHash, now())
        store.transitionTask(taskId, AgentTaskState.AWAITING_APPROVAL, planHash, now())
        store.transitionStep(taskId, stepId, AgentStepState.PENDING, now())
        store.transitionStep(taskId, stepId, AgentStepState.AWAITING_APPROVAL, now())
    }

    companion object {
        const val TOOL_ID = "github.create_pull_request"
        private const val MAX_DESCRIPTION_CHARS = 8_000
        private val TARGET_BRANCH = Regex("agent/artifact-[A-Za-z0-9_-]{1,80}-[0-9]{10,16}")
        private val ARTIFACT_PATH = Regex("artifacts/[A-Za-z0-9_-]{1,80}\\.(html|zip|docx|pdf|xlsx)")
    }
}
