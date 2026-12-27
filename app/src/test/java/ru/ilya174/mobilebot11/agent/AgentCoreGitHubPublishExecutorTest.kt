package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCoreGitHubPublishExecutorTest {
    private class MemoryStore : AgentLifecycleStore {
        private val tasks = mutableMapOf<String, AgentTaskState>()
        private val steps = mutableMapOf<Pair<String, String>, AgentStepState>()
        private val approvals = mutableMapOf<String, ApprovalRecord>()
        val events = mutableListOf<AuditEvent>()

        override fun taskState(taskId: String) = tasks[taskId]
        override fun stepState(taskId: String, stepId: String) = steps[taskId to stepId]
        override fun transitionTask(taskId: String, target: AgentTaskState, planHash: String, now: Long) {
            tasks[taskId] = if (tasks[taskId] == null) {
                require(target == AgentTaskState.DRAFT); target
            } else AgentLifecycle.transitionTask(tasks.getValue(taskId), target)
        }
        override fun transitionStep(taskId: String, stepId: String, target: AgentStepState, now: Long) {
            val key = taskId to stepId
            steps[key] = if (steps[key] == null) {
                require(target == AgentStepState.PENDING); target
            } else AgentLifecycle.transitionStep(steps.getValue(key), target)
        }
        override fun issue(record: ApprovalRecord) { approvals[record.approvalId] = record }
        override fun consumeIfValid(
            approvalId: String, taskId: String, stepId: String, planHash: String,
            resourceId: String, resourceFingerprint: String, policyVersion: String, now: Long
        ): Boolean {
            val current = approvals[approvalId] ?: return false
            if (current.taskId != taskId || current.stepId != stepId || current.planHash != planHash ||
                current.resourceId != resourceId || current.resourceFingerprint != resourceFingerprint ||
                current.policyVersion != policyVersion || current.expiresAt <= now ||
                current.consumedAt != null || current.revokedAt != null
            ) return false
            approvals[approvalId] = current.copy(consumedAt = now)
            return true
        }
        override fun append(event: AuditEvent) { events += event }
    }

    private fun plan(
        description: String,
        taskId: String,
        registry: ToolRegistry,
        branch: String,
        path: String
    ): TaskPlanV1 = TaskPlanV1(
        schemaVersion = 1,
        taskId = taskId,
        createdAt = 1_700_000_000_000L,
        steps = listOf(AgentStepV1(
            stepId = "publish-step",
            toolId = AgentCoreGitHubPublishExecutor.TOOL_ID,
            input = mapOf("targetBranch" to branch, "path" to path),
            riskLevel = RiskLevel.R2,
            timeoutMs = 30_000L,
            idempotencyKey = "github-publish-123456",
            maxAttempts = 1
        ))
    )

    @Test fun publishesOnlyAfterExactOneShotApprovalAndAuditsExecution() {
        val store = MemoryStore()
        var calls = 0
        val branch = "agent/artifact-task-1234567890"
        val path = "artifacts/task.html"
        val executor = AgentCoreGitHubPublishExecutor(
            store = store,
            createPlan = { description, id, registry -> plan(description, id, registry, branch, path) },
            publish = { target, file -> calls++; assertEquals(branch, target); assertEquals(path, file); "https://github.com/ilya174/mobilebot11/pull/99" },
            now = { 1_700_000_000_100L }
        )
        val url = executor.execute("Создай сайт", "github-task-1", branch, path, "a".repeat(64), true)
        assertEquals("https://github.com/ilya174/mobilebot11/pull/99", url)
        assertEquals(1, calls)
        assertEquals(AgentTaskState.COMPLETED, store.taskState("github-task-1"))
        assertEquals(AgentStepState.COMPLETED, store.stepState("github-task-1", "publish-step"))
        assertTrue(store.events.any { it.eventType == "APPROVAL_CONSUMED" })
        assertTrue(store.events.any { it.eventType == "TOOL_EXECUTED" })
    }

    @Test fun rejectsMissingUserConfirmationBeforeAnyWrite() {
        val store = MemoryStore()
        var calls = 0
        val branch = "agent/artifact-task-1234567890"
        val path = "artifacts/task.html"
        val executor = AgentCoreGitHubPublishExecutor(
            store,
            { description, id, registry -> plan(description, id, registry, branch, path) },
            { _, _ -> calls++; "https://github.com/ilya174/mobilebot11/pull/1" }
        )
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute("Создай сайт", "github-task-2", branch, path, "b".repeat(64), false)
        }
        assertEquals(0, calls)
    }

    @Test fun rejectsModelChangingTheApprovedBranchOrPath() {
        val store = MemoryStore()
        var calls = 0
        val branch = "agent/artifact-task-1234567890"
        val path = "artifacts/task.html"
        val executor = AgentCoreGitHubPublishExecutor(
            store,
            { description, id, registry -> plan(description, id, registry, "agent/artifact-other-1234567890", path) },
            { _, _ -> calls++; "https://github.com/ilya174/mobilebot11/pull/1" }
        )
        assertThrows(IllegalArgumentException::class.java) {
            executor.execute("Создай сайт", "github-task-3", branch, path, "c".repeat(64), true)
        }
        assertEquals(0, calls)
    }
}
