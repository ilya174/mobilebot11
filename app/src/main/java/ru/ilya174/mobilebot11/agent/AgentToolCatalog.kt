package ru.ilya174.mobilebot11.agent

/**
 * Only declarative contracts live here. No handler is registered in this stage,
 * so PolicyEngine must deny execution until the permission/state stage and a
 * reviewed local implementation are added.
 */
object AgentToolCatalog {
    fun planningRegistry(): ToolRegistry = ToolRegistry(
        listOf(
            ToolRegistration(
                spec = ToolSpec(
                    toolId = "workspace.create_html",
                    riskLevel = RiskLevel.R1,
                    requiredInputs = setOf("description"),
                    optionalInputs = setOf("fileName"),
                    maxTimeoutMs = 30_000L,
                    maxOutputBytes = 1_048_576L,
                    idempotent = true
                ),
                handler = null
            )
        )
    )
}
