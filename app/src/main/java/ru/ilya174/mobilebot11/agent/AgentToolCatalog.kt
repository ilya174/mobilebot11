package ru.ilya174.mobilebot11.agent

/**
 * Shared contracts for local artifact tools. Planning sees only schemas;
 * execution receives exactly one reviewed handler for the selected artifact.
 */
object AgentToolCatalog {
    const val HTML_TOOL_ID = "workspace.create_html"
    const val DOCX_TOOL_ID = "workspace.create_docx"
    const val PDF_TOOL_ID = "workspace.create_pdf"
    const val XLSX_TOOL_ID = "workspace.create_xlsx"
    const val GITHUB_CREATE_PULL_REQUEST_TOOL_ID = "github.create_pull_request"

    private val specs = listOf(
        spec(HTML_TOOL_ID),
        spec(DOCX_TOOL_ID),
        spec(PDF_TOOL_ID),
        spec(XLSX_TOOL_ID)
    )

    private fun spec(toolId: String) = ToolSpec(
        toolId = toolId,
        riskLevel = RiskLevel.R1,
        requiredInputs = setOf("description"),
        maxTimeoutMs = 120_000L,
        maxOutputBytes = 1_048_576L,
        idempotent = true
    )

    fun planningRegistry(): ToolRegistry =
        ToolRegistry(specs.map { ToolRegistration(it) })

    fun executionRegistry(toolId: String, handler: ToolHandler): ToolRegistry {
        val contract = specs.singleOrNull { it.toolId == toolId }
            ?: throw IllegalArgumentException("Неизвестный локальный инструмент: $toolId")
        return ToolRegistry(listOf(ToolRegistration(contract, handler)))
    }

    /** External GitHub writes are isolated from the default local-artifact planner. */
    fun githubPublishPlanningRegistry(): ToolRegistry =
        ToolRegistry(listOf(ToolRegistration(githubPublishSpec())))

    fun githubPublishExecutionRegistry(handler: ToolHandler): ToolRegistry =
        ToolRegistry(listOf(ToolRegistration(githubPublishSpec(), handler)))

    private fun githubPublishSpec() = ToolSpec(
        toolId = GITHUB_CREATE_PULL_REQUEST_TOOL_ID,
        riskLevel = RiskLevel.R2,
        requiredInputs = setOf("targetBranch", "path"),
        maxTimeoutMs = 120_000L,
        maxOutputBytes = 4096L,
        idempotent = false,
        allowedBranchPrefixes = setOf("agent/")
    )
}
