package ru.ilya174.mobilebot11.agent

import java.security.MessageDigest
import java.util.UUID

const val AGENT_POLICY_VERSION = "agent-policy-v1"

enum class AgentTaskState {
    DRAFT, PLANNED, AWAITING_APPROVAL, READY, RUNNING, COMPLETED, FAILED, BLOCKED
}

enum class AgentStepState {
    PENDING, AWAITING_APPROVAL, READY, RUNNING, COMPLETED, FAILED, BLOCKED
}

object AgentLifecycle {
    private val taskTransitions = mapOf(
        AgentTaskState.DRAFT to setOf(AgentTaskState.PLANNED, AgentTaskState.BLOCKED),
        AgentTaskState.PLANNED to setOf(AgentTaskState.AWAITING_APPROVAL, AgentTaskState.READY, AgentTaskState.BLOCKED, AgentTaskState.FAILED),
        AgentTaskState.AWAITING_APPROVAL to setOf(AgentTaskState.READY, AgentTaskState.BLOCKED, AgentTaskState.FAILED),
        AgentTaskState.READY to setOf(AgentTaskState.RUNNING, AgentTaskState.BLOCKED, AgentTaskState.FAILED),
        AgentTaskState.RUNNING to setOf(AgentTaskState.COMPLETED, AgentTaskState.BLOCKED, AgentTaskState.FAILED),
        AgentTaskState.FAILED to setOf(AgentTaskState.PLANNED, AgentTaskState.BLOCKED),
        AgentTaskState.BLOCKED to emptySet(),
        AgentTaskState.COMPLETED to emptySet()
    )

    private val stepTransitions = mapOf(
        AgentStepState.PENDING to setOf(AgentStepState.AWAITING_APPROVAL, AgentStepState.READY, AgentStepState.BLOCKED, AgentStepState.FAILED),
        AgentStepState.AWAITING_APPROVAL to setOf(AgentStepState.READY, AgentStepState.BLOCKED, AgentStepState.FAILED),
        AgentStepState.READY to setOf(AgentStepState.RUNNING, AgentStepState.BLOCKED, AgentStepState.FAILED),
        AgentStepState.RUNNING to setOf(AgentStepState.COMPLETED, AgentStepState.BLOCKED, AgentStepState.FAILED),
        AgentStepState.FAILED to setOf(AgentStepState.PENDING, AgentStepState.BLOCKED),
        AgentStepState.BLOCKED to emptySet(),
        AgentStepState.COMPLETED to emptySet()
    )

    fun transitionTask(from: AgentTaskState, to: AgentTaskState): AgentTaskState {
        require(to in taskTransitions.getValue(from)) { "Недопустимый переход задачи: $from -> $to" }
        return to
    }

    fun transitionStep(from: AgentStepState, to: AgentStepState): AgentStepState {
        require(to in stepTransitions.getValue(from)) { "Недопустимый переход шага: $from -> $to" }
        return to
    }
}

data class ApprovalRecord(
    val approvalId: String,
    val taskId: String,
    val stepId: String,
    val planHash: String,
    val resourceId: String,
    val resourceFingerprint: String,
    val policyVersion: String,
    val expiresAt: Long,
    val consumedAt: Long? = null,
    val revokedAt: Long? = null
)

data class AuditEvent(
    val eventId: String = UUID.randomUUID().toString(),
    val taskId: String,
    val stepId: String,
    val toolId: String,
    val eventType: String,
    val decision: String,
    val reason: String? = null,
    val planHash: String,
    val timestamp: Long
)

interface AgentStateStore {
    fun taskState(taskId: String): AgentTaskState?
    fun stepState(taskId: String, stepId: String): AgentStepState?
}

interface ApprovalStore {
    fun issue(record: ApprovalRecord)
    /** Atomically marks the matching, unexpired approval consumed exactly once. */
    fun consumeIfValid(
        approvalId: String,
        taskId: String,
        stepId: String,
        planHash: String,
        resourceId: String,
        resourceFingerprint: String,
        policyVersion: String,
        now: Long
    ): Boolean
}

fun interface AuditSink {
    fun append(event: AuditEvent)
}

/** Durable lifecycle, approval and audit boundary required by Agent Core execution. */
interface AgentLifecycleStore : AgentStateStore, ApprovalStore, AuditSink {
    fun transitionTask(taskId: String, target: AgentTaskState, planHash: String, now: Long)
    fun transitionStep(taskId: String, stepId: String, target: AgentStepState, now: Long)
}

data class ExecutionContext(
    /** Stable identity such as "file:workspace/index.html" or "branch:agent/task". */
    val resourceId: String,
    /** SHA-256 of exact file content, branch head, or other mutable target snapshot. */
    val resourceFingerprint: String
)

data class GatedExecutionResult(
    val executed: Boolean,
    val decision: String,
    val reason: String? = null,
    val output: ToolResult? = null
)

/**
 * The sole public execution entry point for Agent Core tools.
 * Policy evaluation, approval binding and one-time consumption all happen before
 * the handler is retrieved or invoked. Failures are audited and fail closed.
 */
class AgentExecutionGate(
    private val registry: ToolRegistry,
    private val policyEngine: PolicyEngine,
    private val approvals: ApprovalStore,
    private val states: AgentStateStore,
    private val audit: AuditSink,
    private val now: () -> Long = System::currentTimeMillis
) {
    fun issueApproval(
        plan: TaskPlanV1,
        step: AgentStepV1,
        context: ExecutionContext,
        userConfirmedExactAction: Boolean,
        ttlMs: Long = DEFAULT_APPROVAL_TTL_MS
    ): ApprovalRecord {
        require(states.taskState(plan.taskId) == AgentTaskState.AWAITING_APPROVAL &&
            states.stepState(plan.taskId, step.stepId) == AgentStepState.AWAITING_APPROVAL) {
            "Подтверждение можно запросить только для задачи и шага в состоянии AWAITING_APPROVAL"
        }
        require(userConfirmedExactAction) { "Подтверждение пользователя обязательно" }
        require(ttlMs in 1..MAX_APPROVAL_TTL_MS) { "Недопустимый срок действия подтверждения" }
        val decision = policyEngine.evaluate(step)
        require(decision is PolicyDecision.RequiresApproval) {
            "Подтверждение нельзя выпустить для действия без статуса RequiresApproval"
        }
        require(plan.steps.any { it == step }) { "Шаг не принадлежит указанному плану" }
        require(contextMatchesStep(step, context)) { "Контекст подтверждения не совпадает с целью шага" }
        val issuedAt = now()
        val record = ApprovalRecord(
            approvalId = UUID.randomUUID().toString(),
            taskId = plan.taskId,
            stepId = step.stepId,
            planHash = hashPlan(plan),
            resourceId = context.resourceId,
            resourceFingerprint = context.resourceFingerprint,
            policyVersion = AGENT_POLICY_VERSION,
            expiresAt = issuedAt + ttlMs
        )
        approvals.issue(record)
        audit.append(AuditEvent(
            taskId = plan.taskId, stepId = step.stepId, toolId = step.toolId,
            eventType = "APPROVAL_ISSUED", decision = "ALLOW",
            planHash = record.planHash, timestamp = issuedAt
        ))
        return record
    }

    fun execute(
        plan: TaskPlanV1,
        step: AgentStepV1,
        context: ExecutionContext,
        approvalId: String? = null
    ): GatedExecutionResult {
        val timestamp = now()
        val planHash = hashPlan(plan)
        fun deny(reason: String): GatedExecutionResult {
            audit.append(AuditEvent(
                taskId = plan.taskId, stepId = step.stepId, toolId = step.toolId,
                eventType = "POLICY_DENIED", decision = "DENY", reason = reason,
                planHash = planHash, timestamp = timestamp
            ))
            return GatedExecutionResult(false, "DENY", reason)
        }

        if (plan.steps.none { it == step }) return deny("Шаг отсутствует в исходном плане")
        if (!contextMatchesStep(step, context)) return deny("Контекст выполнения не совпадает с целью шага")
        if (states.taskState(plan.taskId) != AgentTaskState.RUNNING ||
            states.stepState(plan.taskId, step.stepId) != AgentStepState.READY) {
            return deny("Исполнение возможно только для задачи RUNNING и шага READY")
        }
        val decision = policyEngine.evaluate(step)
        when (decision) {
            is PolicyDecision.Denied -> return deny(decision.reason)
            is PolicyDecision.RequiresApproval -> {
                if (approvalId.isNullOrBlank()) return deny("Для действия требуется подтверждение")
                val consumed = approvals.consumeIfValid(
                    approvalId = approvalId,
                    taskId = plan.taskId,
                    stepId = step.stepId,
                    planHash = planHash,
                    resourceId = context.resourceId,
                    resourceFingerprint = context.resourceFingerprint,
                    policyVersion = AGENT_POLICY_VERSION,
                    now = timestamp
                )
                if (!consumed) return deny("Подтверждение отсутствует, истекло, отозвано, изменилось или уже использовано")
                audit.append(AuditEvent(
                    taskId = plan.taskId, stepId = step.stepId, toolId = step.toolId,
                    eventType = "APPROVAL_CONSUMED", decision = "ALLOW",
                    planHash = planHash, timestamp = now()
                ))
            }
            PolicyDecision.Allowed -> Unit
        }

        // Handler lookup is deliberately after every policy and approval check.
        val handler = registry.handler(step.toolId) ?: return deny("Исполнитель инструмента отсутствует")
        audit.append(AuditEvent(
            taskId = plan.taskId, stepId = step.stepId, toolId = step.toolId,
            eventType = "TOOL_STARTED", decision = "ALLOW",
            planHash = planHash, timestamp = now()
        ))
        return try {
            val output = handler.execute(step.input)
            audit.append(AuditEvent(
                taskId = plan.taskId, stepId = step.stepId, toolId = step.toolId,
                eventType = "TOOL_EXECUTED", decision = "ALLOW",
                planHash = planHash, timestamp = now()
            ))
            GatedExecutionResult(true, "ALLOW", output = output)
        } catch (error: Exception) {
            val reason = (error.message ?: error::class.java.simpleName).take(500)
            audit.append(AuditEvent(
                taskId = plan.taskId, stepId = step.stepId, toolId = step.toolId,
                eventType = "TOOL_FAILED", decision = "ERROR", reason = reason,
                planHash = planHash, timestamp = now()
            ))
            GatedExecutionResult(false, "ERROR", reason)
        }
    }

    private fun contextMatchesStep(step: AgentStepV1, context: ExecutionContext): Boolean {
        val targetBranch = step.input["targetBranch"]
        if (targetBranch != null) return context.resourceId == "branch:$targetBranch"
        val targetPath = step.input["path"] ?: step.input["filePath"]
        if (targetPath != null) return context.resourceId == "file:$targetPath"
        return context.resourceId.isNotBlank() && context.resourceFingerprint.isNotBlank()
    }

    companion object {
        const val DEFAULT_APPROVAL_TTL_MS = 5 * 60 * 1000L
        const val MAX_APPROVAL_TTL_MS = 24 * 60 * 60 * 1000L

        fun hashPlan(plan: TaskPlanV1): String {
            val canonical = buildString {
                append(plan.schemaVersion).append('|').append(plan.taskId).append('|').append(plan.createdAt)
                plan.steps.forEach { step ->
                    append('\n').append(step.stepId).append('|').append(step.toolId)
                    append('|').append(step.riskLevel.name).append('|').append(step.timeoutMs)
                    append('|').append(step.idempotencyKey).append('|').append(step.maxAttempts)
                    step.input.toSortedMap().forEach { (key, value) ->
                        append('|').append(key.length).append(':').append(key)
                        append('=').append(value.length).append(':').append(value)
                    }
                }
            }
            return MessageDigest.getInstance("SHA-256")
                .digest(canonical.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }
    }
}
