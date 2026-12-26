package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Test

class PolicyEngineTest {
    private fun step(
        toolId: String,
        risk: RiskLevel,
        input: Map<String, String> = mapOf("content" to "hello"),
        attempts: Int = 1
    ) = AgentStepV1(
        stepId = "step-1",
        toolId = toolId,
        input = input,
        riskLevel = risk,
        timeoutMs = 10_000L,
        idempotencyKey = "idem-key-0001",
        maxAttempts = attempts
    )

    @Test
    fun localImplementedToolIsAllowed() {
        val registry = ToolRegistry(
            listOf(
                ToolSpec(
                    toolId = "artifact.write_text",
                    riskLevel = RiskLevel.R1,
                    availability = ToolAvailability.IMPLEMENTED,
                    requiredInputs = setOf("content")
                )
            )
        )
        assertEquals(PolicyDecision.Allowed, PolicyEngine(registry).evaluate(step("artifact.write_text", RiskLevel.R1)))
    }

    @Test
    fun specifiedButUnimplementedToolIsDenied() {
        val registry = ToolRegistry(
            listOf(
                ToolSpec(
                    toolId = "artifact.write_text",
                    riskLevel = RiskLevel.R1,
                    availability = ToolAvailability.SPECIFIED,
                    requiredInputs = setOf("content")
                )
            )
        )
        assertEquals(
            PolicyDecision.Denied("У инструмента пока нет подключённого исполнителя"),
            PolicyEngine(registry).evaluate(step("artifact.write_text", RiskLevel.R1))
        )
    }

    @Test
    fun externalWriteRequiresApprovalAndBranchAllowlist() {
        val registry = ToolRegistry(
            listOf(
                ToolSpec(
                    toolId = "github.create_pr",
                    riskLevel = RiskLevel.R2,
                    availability = ToolAvailability.IMPLEMENTED,
                    requiredInputs = setOf("targetBranch"),
                    allowedBranchPrefixes = setOf("agent/", "claude/")
                )
            )
        )
        val engine = PolicyEngine(registry)
        assertEquals(
            PolicyDecision.RequiresApproval("Внешняя запись требует подтверждения точного diff"),
            engine.evaluate(step("github.create_pr", RiskLevel.R2, mapOf("targetBranch" to "agent/task-1")))
        )
        assertEquals(
            PolicyDecision.Denied("Внешняя запись разрешена только в явно разрешённую рабочую ветку"),
            engine.evaluate(step("github.create_pr", RiskLevel.R2, mapOf("targetBranch" to "main")))
        )
    }

    @Test
    fun r3AndUnknownToolsFailClosed() {
        val registry = ToolRegistry(
            listOf(
                ToolSpec(
                    toolId = "os.shell",
                    riskLevel = RiskLevel.R3,
                    availability = ToolAvailability.IMPLEMENTED,
                    requiredInputs = setOf("command")
                )
            )
        )
        val engine = PolicyEngine(registry)
        assertEquals(
            PolicyDecision.Denied("Операции R3 заблокированы: проверяемый механизм отдельного подтверждения ещё не подключён"),
            engine.evaluate(step("os.shell", RiskLevel.R3, mapOf("command" to "echo hello")))
        )
        assertEquals(
            PolicyDecision.Denied("Инструмент не зарегистрирован"),
            engine.evaluate(step("unknown.tool", RiskLevel.R0))
        )
    }

    @Test
    fun registryRejectsDuplicateToolIds() {
        val spec = ToolSpec(
            toolId = "artifact.write_text",
            riskLevel = RiskLevel.R1,
            availability = ToolAvailability.IMPLEMENTED,
            requiredInputs = setOf("content")
        )
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ToolRegistry(listOf(spec, spec))
        }
    }
}
