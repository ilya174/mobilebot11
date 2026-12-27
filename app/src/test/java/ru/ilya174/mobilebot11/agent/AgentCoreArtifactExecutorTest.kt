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
