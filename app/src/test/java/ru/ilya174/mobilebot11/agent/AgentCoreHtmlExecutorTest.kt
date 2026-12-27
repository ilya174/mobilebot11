package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCoreHtmlExecutorTest {
    private class MemoryStore : AgentLifecycleStore {
        private val tasks = mutableMapOf<String, AgentTaskState>()
        private val steps = mutableMapOf<Pair<String, String>, AgentStepState>()
        private val approvals = mutableMapOf<String, ApprovalRecord>()
        val events = mutableListOf<AuditEvent>()

        override fun taskState(taskId: String): AgentTaskState? = tasks[taskId]
        override fun stepState(taskId: String, stepId: String): AgentStepState? = steps[taskId to stepId]

        override fun transitionTask(taskId: String, target: AgentTaskState, planHash: String, now: Long) {
            val current = tasks[taskId]
            tasks[taskId] = if (current == null) {
                require(target == AgentTaskState.DRAFT)
                target
            } else {
                AgentLifecycle.transitionTask(current, target)
            }
        }

        override fun transitionStep(taskId: String, stepId: String, target: AgentStepState, now: Long) {
            val key = taskId to stepId
            val current = steps[key]
            steps[key] = if (current == null) {
                require(target == AgentStepState.PENDING)
                target
            } else {
                AgentLifecycle.transitionStep(current, target)
            }
        }

        override fun issue(record: ApprovalRecord) {
            approvals[record.approvalId] = record
        }

        override fun consumeIfValid(
            approvalId: String,
            taskId: String,
            stepId: String,
            planHash: String,
            resourceId: String,
            resourceFingerprint: String,
            policyVersion: String,
            now: Long
        ): Boolean = false

        override fun append(event: AuditEvent) {
            events += event
        }
    }

    private fun plan(description: String, taskId: String, registry: ToolRegistry): TaskPlanV1 {
        val spec = requireNotNull(registry.find(AgentCoreHtmlExecutor.HTML_TOOL_ID))
        return TaskPlanV1(
            schemaVersion = 1,
            taskId = taskId,
            createdAt = 1_000L,
            steps = listOf(
                AgentStepV1(
                    stepId = "html-step-1",
                    toolId = spec.toolId,
                    input = mapOf("description" to description),
                    riskLevel = spec.riskLevel,
                    timeoutMs = 30_000L,
                    idempotencyKey = "html-idem-0001",
                    maxAttempts = 1
                )
            )
        )
    }

    @Test
    fun htmlArtifactRunsThroughGateAndCompletesPersistedLifecycle() {
        val store = MemoryStore()
        var generatorCalls = 0
        val executor = AgentCoreHtmlExecutor(
            store = store,
            createPlan = ::plan,
            createArtifact = {
                generatorCalls += 1
                "content://downloads/mobilebot11/site.zip"
            },
            now = { 2_000L }
        )

        val result = executor.execute("Создай сайт-визитку", "task-html-1")

        assertEquals("content://downloads/mobilebot11/site.zip", result)
        assertEquals(1, generatorCalls)
        assertEquals(AgentTaskState.COMPLETED, store.taskState("task-html-1"))
        assertEquals(AgentStepState.COMPLETED, store.stepState("task-html-1", "html-step-1"))
        assertTrue(store.events.any { it.eventType == "TOOL_STARTED" && it.decision == "ALLOW" })
        assertTrue(store.events.any { it.eventType == "TOOL_EXECUTED" && it.decision == "ALLOW" })
    }

    @Test
    fun generatorFailureIsAuditedAndMarksTaskAndStepFailed() {
        val store = MemoryStore()
        val executor = AgentCoreHtmlExecutor(
            store = store,
            createPlan = ::plan,
            createArtifact = { throw IllegalStateException("local model unavailable") },
            now = { 3_000L }
        )

        assertThrows(IllegalStateException::class.java) {
            executor.execute("Создай сайт", "task-html-failed")
        }

        assertEquals(AgentTaskState.FAILED, store.taskState("task-html-failed"))
        assertEquals(AgentStepState.FAILED, store.stepState("task-html-failed", "html-step-1"))
        assertTrue(store.events.any { it.eventType == "TOOL_FAILED" && it.decision == "ERROR" })
    }

    @Test
    fun retryCanRestartFailedHtmlTaskWithoutBypassingGate() {
        val store = MemoryStore()
        var calls = 0
        val executor = AgentCoreHtmlExecutor(
            store = store,
            createPlan = ::plan,
            createArtifact = {
                calls += 1
                if (calls == 1) throw IllegalStateException("temporary failure")
                "content://downloads/mobilebot11/retry.zip"
            },
            now = { 4_000L }
        )

        assertThrows(IllegalStateException::class.java) {
            executor.execute("Создай сайт", "task-html-retry")
        }
        assertEquals("content://downloads/mobilebot11/retry.zip",
            executor.execute("Создай сайт", "task-html-retry"))
        assertEquals(2, calls)
        assertEquals(AgentTaskState.COMPLETED, store.taskState("task-html-retry"))
    }

    @Test
    fun rejectsPlanThatChangesUserRequestBeforeCallingGenerator() {
        val store = MemoryStore()
        var generatorCalled = false
        val executor = AgentCoreHtmlExecutor(
            store = store,
            createPlan = { _, taskId, registry -> plan("другое задание", taskId, registry) },
            createArtifact = {
                generatorCalled = true
                "content://unexpected"
            }
        )

        assertThrows(IllegalArgumentException::class.java) {
            executor.execute("Создай сайт", "task-html-tampered")
        }
        assertFalse(generatorCalled)
        assertTrue(store.events.isEmpty())
    }
}
