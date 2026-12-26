package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertThrows
import org.junit.Test

class TaskPlanValidatorTest {
    private val registry = ToolRegistry(
        listOf(
            ToolRegistration(
                ToolSpec(
                    toolId = "artifact.write_text",
                    riskLevel = RiskLevel.R1,
                    requiredInputs = setOf("content"),
                    optionalInputs = setOf("fileName")
                ),
                ToolHandler { ToolResult() }
            )
        )
    )

    private fun validPlan() = TaskPlanV1(
        schemaVersion = 1,
        taskId = "task-123",
        createdAt = 100L,
        steps = listOf(
            AgentStepV1(
                stepId = "step-1",
                toolId = "artifact.write_text",
                input = mapOf("content" to "hello"),
                riskLevel = RiskLevel.R1,
                timeoutMs = 10_000L,
                idempotencyKey = "idem-key-0001",
                maxAttempts = 2
            )
        )
    )

    @Test
    fun acceptsValidPlan() {
        TaskPlanValidator.validate(validPlan(), "task-123", registry)
    }

    @Test
    fun enforcesRawModelResponseSizeAndStepCount() {
        TaskPlanValidator.validateModelResponseSize(TaskPlanValidator.MAX_MODEL_RESPONSE_BYTES)
        assertThrows( TaskPlanValidationException::class.java) {
            TaskPlanValidator.validateModelResponseSize(TaskPlanValidator.MAX_MODEL_RESPONSE_BYTES + 1)
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validateModelResponseSize(-1)
        }
        val step = validPlan().steps.single()
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(
                validPlan().copy(steps = List(TaskPlanValidator.MAX_STEPS + 1) { index ->
                    step.copy(stepId = "step-$index", idempotencyKey = "idem-key-$index-000")
                }),
                "task-123",
                registry
            )
        }
    }

    @Test
    fun rejectsWrongVersionAndTaskBinding() {
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan().copy(schemaVersion = 2), "task-123", registry)
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan(), "another-task", registry)
        }
    }

    @Test
    fun rejectsDuplicateStepsAndIdempotencyKeys() {
        val first = validPlan().steps.single()
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan().copy(steps = listOf(first, first)), "task-123", registry)
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(
                validPlan().copy(
                    steps = listOf(first, first.copy(stepId = "step-2"))
                ),
                "task-123",
                registry
            )
        }
    }

    @Test
    fun rejectsTimeoutAttemptsAndUnknownTool() {
        val step = validPlan().steps.single()
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan().copy(steps = listOf(step.copy(timeoutMs = 120_001L))), "task-123", registry)
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan().copy(steps = listOf(step.copy(maxAttempts = 4))), "task-123", registry)
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan().copy(steps = listOf(step.copy(toolId = "os.shell"))), "task-123", registry)
        }
    }

    @Test
    fun rejectsRiskDowngradeAndUnexpectedInputs() {
        val step = validPlan().steps.single()
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan().copy(steps = listOf(step.copy(riskLevel = RiskLevel.R0))), "task-123", registry)
        }
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(
                validPlan().copy(steps = listOf(step.copy(input = mapOf("content" to "ok", "shell" to "rm -rf")))),
                "task-123",
                registry
            )
        }
    }

    @Test
    fun rejectsNonIdempotentAutomaticRetry() {
        val nonIdempotent = ToolRegistry(
            listOf(
                ToolRegistration(
                    ToolSpec(
                        toolId = "github.publish",
                        riskLevel = RiskLevel.R2,
                        requiredInputs = setOf("targetBranch"),
                        idempotent = false,
                        allowedBranchPrefixes = setOf("agent/")
                    ),
                    ToolHandler { ToolResult() }
                )
            )
        )
        val step = validPlan().steps.single().copy(
            toolId = "github.publish",
            input = mapOf("targetBranch" to "agent/task-123"),
            riskLevel = RiskLevel.R2,
            maxAttempts = 2
        )
        assertThrows(TaskPlanValidationException::class.java) {
            TaskPlanValidator.validate(validPlan().copy(steps = listOf(step)), "task-123", nonIdempotent)
        }
    }
}
