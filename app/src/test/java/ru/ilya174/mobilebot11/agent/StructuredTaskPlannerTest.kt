package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class StructuredTaskPlannerTest {
    private val registry = AgentToolCatalog.planningRegistry()

    private fun response(
        taskId: String = "task-123",
        createdAt: Long = 100L,
        toolId: String = "workspace.create_html",
        risk: String = "R1"
    ) = """
        {
          "schemaVersion": 1,
          "taskId": "$taskId",
          "createdAt": $createdAt,
          "steps": [{
            "stepId": "step-1",
            "toolId": "$toolId",
            "input": {"description": "Create a simple page"},
            "riskLevel": "$risk",
            "timeoutMs": 30000,
            "idempotencyKey": "idem-key-123456",
            "maxAttempts": 1
          }]
        }
    """.trimIndent()

    @Test
    fun returnsOnlyDecodedAndValidatedPlans() {
        val planner = StructuredTaskPlanner(
            complete = { response() },
            registry = registry
        )
        val plan = planner.createPlan("Create a simple HTML page", "task-123", 100L)

        assertEquals("task-123", plan.taskId)
        assertEquals("workspace.create_html", plan.steps.single().toolId)
        assertEquals(RiskLevel.R1, plan.steps.single().riskLevel)
        assertFalse(registry.hasHandler("workspace.create_html"))
    }

    @Test
    fun rejectsUnknownToolBeforeAnyExecutionCanExist() {
        val planner = StructuredTaskPlanner(
            complete = { response(toolId = "os.shell") },
            registry = registry
        )
        assertThrows(TaskPlanValidationException::class.java) {
            planner.createPlan("Create a simple HTML page", "task-123", 100L)
        }
    }

    @Test
    fun rejectsRiskDowngradeAndTaskMetadataChanges() {
        listOf(
            response(risk = "R0"),
            response(taskId = "other-task"),
            response(createdAt = 101L)
        ).forEach { modelOutput ->
            val planner = StructuredTaskPlanner({ modelOutput }, registry)
            assertThrows(TaskPlanValidationException::class.java) {
                planner.createPlan("Create a simple HTML page", "task-123", 100L)
            }
        }
    }

    @Test
    fun rejectsNonJsonAndLenientJsonEvenWhenJsonObjectParserWouldAcceptIt() {
        listOf(
            "Here is your plan: " + response(),
            response().replace("\"schemaVersion\"", "'schemaVersion'"),
            response().replace("\"schemaVersion\": 1,", "\"schemaVersion\": 1, // note")
        ).forEach { modelOutput ->
            val planner = StructuredTaskPlanner({ modelOutput }, registry)
            assertThrows(TaskPlanValidationException::class.java) {
                planner.createPlan("Create a simple HTML page", "task-123", 100L)
            }
        }
    }

    @Test
    fun rejectsOversizedUserDescriptionBeforeCallingModel() {
        var called = false
        val planner = StructuredTaskPlanner(
            complete = { called = true; response() },
            registry = registry
        )
        assertThrows(IllegalArgumentException::class.java) {
            planner.createPlan("x".repeat(8_001), "task-123", 100L)
        }
        assertFalse(called)
    }
}
