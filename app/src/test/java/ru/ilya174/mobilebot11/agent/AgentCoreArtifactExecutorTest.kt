package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCoreArtifactExecutorTest {
    private class MemoryStore : AgentLifecycleStore {
        private val tasks = mutableMapOf<String, AgentTaskState>()
        private val steps = mutableMapOf<Pair<String, String>, AgentStepState>()
        val events = mutableListOf<AuditEvent>()

        override fun taskState(taskId: String): AgentTaskState? = tasks[taskId]
        override fun stepState(taskId: String, stepId: String): AgentStepState? = steps[taskId to stepId]

        override fun transitionTask(taskId: String, target: AgentTaskState, planHash: String, now: Long) {
            val current = tasks[taskId]
            tasks[taskId] = if (current == null) {
                require(target == AgentTaskState.DRAFT)
                target
            } else AgentLifecycle.transitionTask(current, target)
        }

        override fun transitionStep(taskId: String, stepId: String, target: AgentStepState, now: Long) {
            val key = taskId to stepId
            val current = steps[key]
            steps[key] = if (current == null) {
                require(target == AgentStepState.PENDING)
                target
            } else AgentLifecycle.transitionStep(current, target)
        }

        override fun issue(record: ApprovalRecord) = Unit
        override fun consumeIfValid(
            approvalId: String, taskId: String, stepId: String, planHash: String,
            resourceId: String, resourceFingerprint: String, policyVersion: String, now: Long
        ): Boolean = false

        override fun append(event: AuditEvent) {
            events += event
        }
    }

    private fun plan(description: String, taskId: String, registry: ToolRegistry, toolId: String): TaskPlanV1 {
        val spec = requireNotNull(registry.find(toolId))
        return TaskPlanV1(
            schemaVersion = 1,
            taskId = taskId,
            createdAt = 1_000L,
            steps = listOf(
                AgentStepV1(
                    stepId = "artifact-step",
                    toolId = toolId,
                    input = mapOf("description" to description),
                    riskLevel = spec.riskLevel,
                    timeoutMs = 30_000L,
                    idempotencyKey = "artifact-idem-001",
                    maxAttempts = 1
                )
            )
        )
    }

    @Test
    fun docxPdfAndXlsxAllExecuteThroughAgentExecutionGate() {
        val formats = listOf(
            AgentToolCatalog.DOCX_TOOL_ID,
            AgentToolCatalog.PDF_TOOL_ID,
            AgentToolCatalog.XLSX_TOOL_ID
        )
        formats.forEachIndexed { index, toolId ->
            val store = MemoryStore()
            var generatorCalls = 0
            val taskId = "document-task-$index"
            val description = "Создай файл $toolId"
            val executor = AgentCoreArtifactExecutor(
                toolId = toolId,
                store = store,
                createPlan = { request, id, registry -> plan(request, id, registry, toolId) },
                createArtifact = {
                    generatorCalls += 1
                    "content://downloads/$toolId"
                },
                now = { 2_000L }
            )

            assertEquals("content://downloads/$toolId", executor.execute(description, taskId))
            assertEquals(1, generatorCalls)
            assertEquals(AgentTaskState.COMPLETED, store.taskState(taskId))
            assertEquals(AgentStepState.COMPLETED, store.stepState(taskId, "artifact-step"))
            assertTrue(store.events.any { it.eventType == "TOOL_EXECUTED" && it.decision == "ALLOW" })
        }
    }

    @Test
    fun selectedArtifactToolCannotBeChangedByModelPlan() {
        val store = MemoryStore()
        var generatorCalled = false
        val executor = AgentCoreArtifactExecutor(
            toolId = AgentToolCatalog.PDF_TOOL_ID,
            store = store,
            createPlan = { description, taskId, registry ->
                plan(description, taskId, registry, AgentToolCatalog.PDF_TOOL_ID)
                    .copy(steps = listOf(
                        plan(description, taskId, registry, AgentToolCatalog.PDF_TOOL_ID).steps.single()
                            .copy(toolId = AgentToolCatalog.DOCX_TOOL_ID)
                    ))
            },
            createArtifact = {
                generatorCalled = true
                "content://unexpected"
            }
        )

        assertThrows(IllegalArgumentException::class.java) {
            executor.execute("Создай PDF", "wrong-format-task")
        }
        assertFalse(generatorCalled)
        assertTrue(store.events.isEmpty())
    }

    @Test
    fun retryRestoresPersistedPlanInsteadOfCallingPlannerAgain() {
        val store = MemoryStore()
        var persistedPlan: String? = null
        var plannerCalls = 0
        val taskId = "persisted-plan-retry"
        val description = "Создай DOCX"

        val firstAttempt = AgentCoreArtifactExecutor(
            toolId = AgentToolCatalog.DOCX_TOOL_ID,
            store = store,
            createPlan = { request, id, registry ->
                plannerCalls += 1
                plan(request, id, registry, AgentToolCatalog.DOCX_TOOL_ID)
            },
            createArtifact = { throw IllegalStateException("process stopped after planning") },
            persistPlan = { persistedPlan = TaskPlanJsonCodec.encode(it) },
            now = { 5_000L }
        )
        assertThrows(IllegalStateException::class.java) {
            firstAttempt.execute(description, taskId)
        }
        assertTrue(!persistedPlan.isNullOrBlank())
        assertEquals(1, plannerCalls)

        val resumedAttempt = AgentCoreArtifactExecutor(
            toolId = AgentToolCatalog.DOCX_TOOL_ID,
            store = store,
            createPlan = { _, _, _ -> throw AssertionError("planner must not run after a saved plan is restored") },
            createArtifact = { "content://downloads/restored.docx" },
            loadSavedPlan = { id, registry ->
                TaskPlanJsonCodec.decodeAndValidate(requireNotNull(persistedPlan), id, registry)
            },
            persistPlan = { throw AssertionError("restored plan must not be persisted again") },
            now = { 6_000L }
        )

        assertEquals("content://downloads/restored.docx", resumedAttempt.execute(description, taskId))
        assertEquals(1, plannerCalls)
        assertEquals(AgentTaskState.COMPLETED, store.taskState(taskId))
    }

    @Test
    fun verifiedSavedArtifactCompletesInterruptedAgentCoreCheckpoints() {
        val store = MemoryStore()
        val taskId = "verified-artifact-recovery"
        val toolId = AgentToolCatalog.PDF_TOOL_ID
        val registry = AgentToolCatalog.executionRegistry(toolId, ToolHandler { ToolResult() })
        val plan = plan("Создай PDF", taskId, registry, toolId)
        val hash = AgentExecutionGate.hashPlan(plan)

        store.transitionTask(taskId, AgentTaskState.DRAFT, hash, 1L)
        store.transitionTask(taskId, AgentTaskState.PLANNED, hash, 2L)
        store.transitionTask(taskId, AgentTaskState.READY, hash, 3L)
        store.transitionTask(taskId, AgentTaskState.RUNNING, hash, 4L)
        store.transitionStep(taskId, "artifact-step", AgentStepState.PENDING, 5L)
        store.transitionStep(taskId, "artifact-step", AgentStepState.READY, 6L)

        AgentCoreArtifactExecutor.completeRecoveredArtifact(store, plan) { 7L }

        assertEquals(AgentTaskState.COMPLETED, store.taskState(taskId))
        assertEquals(AgentStepState.COMPLETED, store.stepState(taskId, "artifact-step"))
    }

    @Test
    fun documentGeneratorFailureIsAuditedAndFailsTheAgentTask() {
        val store = MemoryStore()
        val executor = AgentCoreArtifactExecutor(
            toolId = AgentToolCatalog.DOCX_TOOL_ID,
            store = store,
            createPlan = { description, taskId, registry ->
                plan(description, taskId, registry, AgentToolCatalog.DOCX_TOOL_ID)
            },
            createArtifact = { throw IllegalStateException("DOCX storage failed") },
            now = { 3_000L }
        )

        assertThrows(IllegalStateException::class.java) {
            executor.execute("Создай DOCX", "docx-failure-task")
        }

        assertEquals(AgentTaskState.FAILED, store.taskState("docx-failure-task"))
        assertEquals(AgentStepState.FAILED, store.stepState("docx-failure-task", "artifact-step"))
        assertTrue(store.events.any { it.eventType == "TOOL_FAILED" && it.decision == "ERROR" })
    }
}
