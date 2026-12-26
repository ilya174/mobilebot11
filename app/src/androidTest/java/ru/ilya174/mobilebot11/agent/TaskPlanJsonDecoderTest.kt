package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TaskPlanJsonDecoderTest {
    private val registry = ToolRegistry(
        listOf(
            ToolRegistration(
                ToolSpec(
                    toolId = "artifact.write_text",
                    riskLevel = RiskLevel.R1,
                    requiredInputs = setOf("content")
                ),
                ToolHandler { ToolResult() }
            )
        )
    )

    private val validJson = """
        {
          "schemaVersion": 1,
          "taskId": "task-123",
          "createdAt": 100,
          "steps": [
            {
              "stepId": "step-1",
              "toolId": "artifact.write_text",
              "input": {"content": "hello"},
              "riskLevel": "R1",
              "timeoutMs": 10000,
              "idempotencyKey": "idem-key-0001",
              "maxAttempts": 1
            }
          ]
        }
    """.trimIndent()

    @Test
    fun decodesAndValidatesValidPlan() {
        val plan = TaskPlanJsonDecoder.decodeAndValidate(validJson, "task-123", registry)

        assertEquals(1, plan.schemaVersion)
        assertEquals("task-123", plan.taskId)
        assertEquals("artifact.write_text", plan.steps.single().toolId)
        assertEquals("hello", plan.steps.single().input["content"])
    }

    @Test
    fun rejectsUnknownFieldsAndTrailingData() {
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate(
                validJson.replace("\"createdAt\": 100,", "\"createdAt\": 100, \"extra\": true,"),
                "task-123",
                registry
            )
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate(validJson + "{}", "task-123", registry)
        }
    }

    @Test
    fun rejectsWrongTaskAndUnknownTool() {
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate(validJson, "other-task", registry)
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate(
                validJson.replace("artifact.write_text", "os.shell"),
                "task-123",
                registry
            )
        }
    }

    @Test
    fun rejectsNonStringInputAndRiskMismatch() {
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate(
                validJson.replace("\"content\": \"hello\"", "\"content\": 123"),
                "task-123",
                registry
            )
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate(
                validJson.replace("\"riskLevel\": \"R1\"", "\"riskLevel\": \"R0\""),
                "task-123",
                registry
            )
        }
    }

    @Test
    fun rejectsMalformedAndOversizedResponses() {
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate("{broken", "task-123", registry)
        }
        val oversized = validJson + " ".repeat(TaskPlanValidator.MAX_MODEL_RESPONSE_BYTES)
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanJsonDecoder.decodeAndValidate(oversized, "task-123", registry)
        }
    }
}
