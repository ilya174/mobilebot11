package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AgentToolCatalogTest {
    @Test
    fun planningCatalogDeclaresHtmlToolWithoutRegisteringAnExecutor() {
        val registry = AgentToolCatalog.planningRegistry()
        val spec = registry.find("workspace.create_html")

        assertEquals(RiskLevel.R1, spec?.riskLevel)
        assertEquals(setOf("description"), spec?.requiredInputs)
        assertFalse(registry.hasHandler("workspace.create_html"))
    }

    @Test
    fun planningCatalogDeclaresEveryLocalArtifactToolWithoutHandlers() {
        val registry = AgentToolCatalog.planningRegistry()
        val expected = setOf(
            AgentToolCatalog.HTML_TOOL_ID,
            AgentToolCatalog.DOCX_TOOL_ID,
            AgentToolCatalog.PDF_TOOL_ID,
            AgentToolCatalog.XLSX_TOOL_ID
        )

        assertEquals(expected, registry.all().map { it.toolId }.toSet())
        expected.forEach { toolId ->
            assertEquals(RiskLevel.R1, registry.find(toolId)?.riskLevel)
            assertFalse(registry.hasHandler(toolId))
        }
    }

    @Test
    fun policyEngineDeniesDeclaredToolUntilReviewedHandlerIsAdded() {
        val registry = AgentToolCatalog.planningRegistry()
        val step = AgentStepV1(
            stepId = "step-1",
            toolId = "workspace.create_html",
            input = mapOf("description" to "Create a page"),
            riskLevel = RiskLevel.R1,
            timeoutMs = 30_000L,
            idempotencyKey = "idem-key-123456",
            maxAttempts = 1
        )

        assertEquals(
            PolicyDecision.Denied("У инструмента пока нет подключённого исполнителя"),
            PolicyEngine(registry).evaluate(step)
        )
    }
}
