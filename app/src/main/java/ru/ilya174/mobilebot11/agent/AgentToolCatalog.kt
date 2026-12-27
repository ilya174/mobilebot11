package ru.ilya174.mobilebot11.agent

/**
 * Agent tool contracts are shared by planning and execution. Planning receives
 * the same schema without handlers; execution receives only reviewed handlers.
 */
object AgentToolCatalog {
    private fun htmlRegistration(handler: ToolHandler? = null) = ToolRegistration(
        spec = ToolSpec(
            toolId = "workspace.create_html",
            riskLevel = RiskLevel.R1,
            requiredInputs = setOf("description"),
            maxTimeoutMs = 120_000L,
            maxOutputBytes = 1_048_576L,
            idempotent = true
        ),
        handler = handler
    )

    fun planningRegistry(): ToolRegistry = ToolRegistry(listOf(htmlRegistration()))

    fun htmlExecutionRegistry(handler: ToolHandler): ToolRegistry =
        ToolRegistry(listOf(htmlRegistration(handler)))
}
