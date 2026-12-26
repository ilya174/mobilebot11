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

    private fun handler() = ToolHandler { ToolResult() }

    @Test
    fun localRegisteredHandlerIsAllowed() {
        val registry = ToolRegistry(
            listOf(
                ToolRegistration(
                    ToolSpec(
                        toolId = "artifact.write_text",
                        riskLevel = RiskLevel.R1,
                        requiredInputs = setOf("content")
                    ),
                    handler()
                )
            )
        )
        assertEquals(PolicyDecision.Allowed, PolicyEngine(registry).evaluate(step("artifact.write_text", RiskLevel.R1)))
    }

    @Test
    fun specifiedButUnimplementedToolIsDenied() {
        val registry = ToolRegistry(
            listOf(
                ToolRegistration(
                    ToolSpec(
                        toolId = "artifact.write_text",
                        riskLevel = RiskLevel.R1,
                        requiredInputs = setOf("content")
                    )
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
                ToolRegistration(
                    ToolSpec(
                        toolId = "github.create_pr",
                        riskLevel = RiskLevel.R2,
                        requiredInputs = setOf("targetBranch"),
                        allowedBranchPrefixes = setOf("agent/", "claude/")
                    ),
                    handler()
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
    fun rejectsUnsafeWorkingBranchNames() {
        val registry = ToolRegistry(
            listOf(
                ToolRegistration(
                    ToolSpec(
                        toolId = "github.create_pr",
                        riskLevel = RiskLevel.R2,
                        requiredInputs = setOf("targetBranch"),
                        allowedBranchPrefixes = setOf("agent/")
                    ),
                    handler()
                )
            )
        )
        val engine = PolicyEngine(registry)
        listOf("agent/../main", "agent/.hidden", "agent/task.lock", "agent/bad name", "agent//double")
            .forEach { branch ->
                assertEquals(
                    PolicyDecision.Denied("Внешняя запись разрешена только в явно разрешённую рабочую ветку"),
                    engine.evaluate(step("github.create_pr", RiskLevel.R2, mapOf("targetBranch" to branch)))
                )
            }
    }

    @Test
    fun r3AndUnknownToolsFailClosed() {
        val registry = ToolRegistry(
            listOf(
                ToolRegistration(
                    ToolSpec(
                        toolId = "os.shell",
                        riskLevel = RiskLevel.R3,
                        requiredInputs = setOf("command")
                    ),
                    handler()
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
    fun registryChecksToolOutputSize() {
        val registry = ToolRegistry(
            listOf(
                ToolRegistration(
                    ToolSpec(
                        toolId = "artifact.write_text",
                        riskLevel = RiskLevel.R1,
                        requiredInputs = setOf("content"),
                        maxOutputBytes = 100L
                    ),
                    handler()
                )
            )
        )
        assertEquals(true, registry.isOutputSizeAllowed("artifact.write_text", 100L))
        assertEquals(false, registry.isOutputSizeAllowed("artifact.write_text", 101L))
        assertEquals(false, registry.isOutputSizeAllowed("missing.tool", 1L))
    }

    @Test
    fun registryRejectsDuplicateToolIds() {
        val spec = ToolSpec(
            toolId = "artifact.write_text",
            riskLevel = RiskLevel.R1,
            requiredInputs = setOf("content")
        )
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ToolRegistry(
                listOf(
                    ToolRegistration(spec, handler()),
                    ToolRegistration(spec, handler())
                )
            )
        }
    }

    @Test
    fun registryRejectsUnsafeBranchPrefix() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            ToolRegistry(
                listOf(
                    ToolRegistration(
                        ToolSpec(
                            toolId = "github.create_pr",
                            riskLevel = RiskLevel.R2,
                            requiredInputs = setOf("targetBranch"),
                            allowedBranchPrefixes = setOf("main")
                        ),
                        handler()
                    )
                )
            )
        }
    }
}
