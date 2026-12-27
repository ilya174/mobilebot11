package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TaskPlanJsonCodecTest {
    private val registry = ToolRegistry(listOf(
        ToolRegistration(
            ToolSpec(
                toolId = "workspace.create_docx",
                riskLevel = RiskLevel.R1,
                requiredInputs = setOf("description"),
                maxTimeoutMs = 120_000L
            ),
            ToolHandler { ToolResult(mapOf("artifactUri" to "content://test")) }
        )
    ))

    private fun samplePlan() = TaskPlanV1(
        schemaVersion = 1,
        taskId = "persisted-task-1",
        createdAt = 1_700_000_000_000L,
        steps = listOf(
            AgentStepV1(
                stepId = "step-1",
                toolId = "workspace.create_docx",
                input = mapOf("description" to "Создай документ", "extra" to "значение"),
                riskLevel = RiskLevel.R1,
                timeoutMs = 30_000L,
                idempotencyKey = "persisted-key-1",
                maxAttempts = 1
            )
        )
    )

    @Test
    fun encodedPlanRestoresWithSameValidatedFieldsAndHash() {
        val original = samplePlan()
        val restored = TaskPlanJsonCodec.decodeAndValidate(
            TaskPlanJsonCodec.encode(original),
            original.taskId,
            registry
        )

        assertEquals(original, restored)
        assertEquals(
            AgentExecutionGate.hashPlan(original),
            AgentExecutionGate.hashPlan(restored)
        )
    }

    @Test
    fun persistedPlanStillRejectsUnknownFieldsAndWrongTaskId() {
        val encoded = TaskPlanJsonCodec.encode(samplePlan())
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonCodec.decodeAndValidate(
                encoded.replace("\"schemaVersion\":1", "\"schemaVersion\":1,\"unexpected\":true"),
                "persisted-task-1",
                registry
            )
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonCodec.decodeAndValidate(encoded, "another-task", registry)
        }
    }
}
