package ru.ilya174.mobilebot11.agent

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class AgentExecutionGateTest {
    private class MemoryStore : ApprovalStore {
        private val records = ConcurrentHashMap<String, ApprovalRecord>()
        override fun issue(record: ApprovalRecord) { records[record.approvalId] = record }
        override fun consumeIfValid(approvalId: String, taskId: String, stepId: String, planHash: String,
            resourceId: String, resourceFingerprint: String, policyVersion: String, now: Long): Boolean {
            while (true) {
                val old = records[approvalId] ?: return false
                if (old.taskId != taskId || old.stepId != stepId || old.planHash != planHash ||
                    old.resourceId != resourceId || old.resourceFingerprint != resourceFingerprint ||
                    old.policyVersion != policyVersion || old.expiresAt <= now ||
                    old.consumedAt != null || old.revokedAt != null) return false
                if (records.replace(approvalId, old, old.copy(consumedAt = now))) return true
            }
        }
    }

    private class MemoryStates(
        var task: AgentTaskState? = AgentTaskState.RUNNING,
        var step: AgentStepState? = AgentStepState.READY
    ) : AgentStateStore {
        override fun taskState(taskId: String) = task
        override fun stepState(taskId: String, stepId: String) = step
    }

    private val now = AtomicInteger(1_000)
    private val events = mutableListOf<AuditEvent>()
    private val store = MemoryStore()
    private val states = MemoryStates()
    private val calls = AtomicInteger(0)
    private val spec = ToolSpec("workspace.create_html", RiskLevel.R1, setOf("description"))
    private val registry = ToolRegistry(listOf(ToolRegistration(spec, ToolHandler {
        calls.incrementAndGet()
        ToolResult(mapOf("path" to "workspace/index.html"))
    })))
    private val gate = AgentExecutionGate(registry, PolicyEngine(registry), store, states,
        AuditSink { synchronized(events) { events += it } }, { now.get().toLong() })

    private fun step(risk: RiskLevel = RiskLevel.R1) = AgentStepV1(
        "step-1", "workspace.create_html", mapOf("description" to "test"), risk,
        10_000, "idem-key-1234", 1
    )
    private fun plan(step: AgentStepV1 = step()) = TaskPlanV1(1, "task-1", listOf(step), 100L)
    private val context = ExecutionContext("file:workspace/index.html", "sha256:file-before")

    @Test fun rejectsForbiddenTaskAndStepTransitions() {
        assertThrows(IllegalArgumentException::class.java) {
            AgentLifecycle.transitionTask(AgentTaskState.COMPLETED, AgentTaskState.RUNNING)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentLifecycle.transitionTask(AgentTaskState.DRAFT, AgentTaskState.COMPLETED)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentLifecycle.transitionStep(AgentStepState.PENDING, AgentStepState.COMPLETED)
        }
        assertThrows(IllegalArgumentException::class.java) {
            AgentLifecycle.transitionStep(AgentStepState.BLOCKED, AgentStepState.RUNNING)
        }
    }

    @Test fun r2RequiresApprovalAndR3RemainsBlocked() {
        val r2 = AgentStepV1("step-1", "github.publish", mapOf("targetBranch" to "agent/task"),
            RiskLevel.R2, 10_000, "idem-key-1234", 1)
        val r2Registry = ToolRegistry(listOf(ToolRegistration(
            ToolSpec("github.publish", RiskLevel.R2, setOf("targetBranch"), allowedBranchPrefixes = setOf("agent/")),
            ToolHandler { calls.incrementAndGet(); ToolResult() }
        )))
        val r2Gate = AgentExecutionGate(r2Registry, PolicyEngine(r2Registry), store, states, AuditSink { events += it }, { now.get().toLong() })
        val branchContext = ExecutionContext("branch:agent/task", "sha256:branch-head")
        assertFalse(r2Gate.execute(plan(r2), r2, branchContext).executed)
        assertEquals(0, calls.get())

        val r3 = AgentStepV1("step-1", "os.shell", mapOf("command" to "echo unsafe"),
            RiskLevel.R3, 10_000, "idem-key-1234", 1)
        val r3Registry = ToolRegistry(listOf(ToolRegistration(
            ToolSpec("os.shell", RiskLevel.R3, setOf("command")), ToolHandler { calls.incrementAndGet(); ToolResult() }
        )))
        val r3Gate = AgentExecutionGate(r3Registry, PolicyEngine(r3Registry), store, states, AuditSink { events += it }, { now.get().toLong() })
        assertFalse(r3Gate.execute(plan(r3), r3, context).executed)
        assertEquals(0, calls.get())
    }

    @Test fun approvalIsBoundToPlanResourceAndStepAndCannotBeReplayed() {
        val r2 = AgentStepV1("step-1", "github.publish", mapOf("targetBranch" to "agent/task"),
            RiskLevel.R2, 10_000, "idem-key-1234", 1)
        val r2Registry = ToolRegistry(listOf(ToolRegistration(
            ToolSpec("github.publish", RiskLevel.R2, setOf("targetBranch"), allowedBranchPrefixes = setOf("agent/")),
            ToolHandler { calls.incrementAndGet(); ToolResult() }
        )))
        val r2Gate = AgentExecutionGate(r2Registry, PolicyEngine(r2Registry), store, states,
            AuditSink { synchronized(events) { events += it } }, { now.get().toLong() })
        val originalPlan = plan(r2)
        val branchContext = ExecutionContext("branch:agent/task", "sha256:branch-head")
        states.task = AgentTaskState.AWAITING_APPROVAL
        states.step = AgentStepState.AWAITING_APPROVAL
        val approval = r2Gate.issueApproval(originalPlan, r2, branchContext, userConfirmedExactAction = true)
        states.task = AgentTaskState.RUNNING
        states.step = AgentStepState.READY

        val changedPlan = originalPlan.copy(createdAt = 101L)
        assertFalse(r2Gate.execute(changedPlan, r2, branchContext, approval.approvalId).executed)
        assertFalse(r2Gate.execute(originalPlan, r2, ExecutionContext("branch:agent/task", "sha256:branch-head-after"), approval.approvalId).executed)
        assertFalse(r2Gate.execute(originalPlan, r2, ExecutionContext("branch:agent/other", "sha256:branch-head"), approval.approvalId).executed)
        assertTrue(r2Gate.execute(originalPlan, r2, branchContext, approval.approvalId).executed)
        assertFalse(r2Gate.execute(originalPlan, r2, context, approval.approvalId).executed)
        assertEquals(1, calls.get())
    }

    @Test fun expiredApprovalIsRejected() {
        val r2 = AgentStepV1("step-1", "github.publish", mapOf("targetBranch" to "agent/task"),
            RiskLevel.R2, 10_000, "idem-key-1234", 1)
        val r2Registry = ToolRegistry(listOf(ToolRegistration(
            ToolSpec("github.publish", RiskLevel.R2, setOf("targetBranch"), allowedBranchPrefixes = setOf("agent/")),
            ToolHandler { calls.incrementAndGet(); ToolResult() }
        )))
        val r2Gate = AgentExecutionGate(r2Registry, PolicyEngine(r2Registry), store, states, AuditSink { events += it }, { now.get().toLong() })
        val branchContext = ExecutionContext("branch:agent/task", "sha256:branch-head")
        states.task = AgentTaskState.AWAITING_APPROVAL
        states.step = AgentStepState.AWAITING_APPROVAL
        val approval = r2Gate.issueApproval(plan(r2), r2, branchContext, true, ttlMs = 10L)
        states.task = AgentTaskState.RUNNING
        states.step = AgentStepState.READY
        now.set(1_011)
        assertFalse(r2Gate.execute(plan(r2), r2, branchContext, approval.approvalId).executed)
        assertEquals(0, calls.get())
    }

    @Test fun handlerCannotBeRetrievedThroughPublicRegistryApi() {
        assertFalse(ToolRegistry::class.java.methods.any { it.name == "handler" || it.name == "getHandler" })
        assertFalse(ToolRegistration::class.java.methods.any { it.name == "getHandler" })
    }

    @Test fun taskAndStepMustBeInPersistedReadyStatesBeforeHandlerInvocation() {
        states.task = AgentTaskState.PLANNED
        states.step = AgentStepState.READY
        val deniedTask = gate.execute(plan(), step(), context)
        states.task = AgentTaskState.RUNNING
        states.step = AgentStepState.PENDING
        val deniedStep = gate.execute(plan(), step(), context)
        assertFalse(deniedTask.executed)
        assertFalse(deniedStep.executed)
        assertEquals(0, calls.get())
        assertTrue(events.count { it.eventType == "POLICY_DENIED" } >= 2)
    }

    @Test fun executionAndDenialAreAudited() {
        states.task = AgentTaskState.RUNNING
        states.step = AgentStepState.READY
        assertTrue(gate.execute(plan(), step(), context).executed)
        assertEquals(1, calls.get())
        assertTrue(events.any { it.eventType == "TOOL_STARTED" && it.decision == "ALLOW" })
        assertTrue(events.any { it.eventType == "TOOL_EXECUTED" && it.decision == "ALLOW" })
        val unknown = step().copy(toolId = "unknown.tool")
        assertFalse(gate.execute(plan(unknown), unknown, context).executed)
        assertTrue(events.any { it.eventType == "POLICY_DENIED" && it.decision == "DENY" })
    }
}
