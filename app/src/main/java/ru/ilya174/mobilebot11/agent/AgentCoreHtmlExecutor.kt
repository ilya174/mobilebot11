package ru.ilya174.mobilebot11.agent

/** Compatibility entry point for the HTML worker; execution is shared with all artifact tools. */
class AgentCoreHtmlExecutor(
    store: AgentLifecycleStore,
    createPlan: (description: String, taskId: String, registry: ToolRegistry) -> TaskPlanV1,
    createArtifact: (description: String) -> String,
    now: () -> Long = System::currentTimeMillis
) {
    private val delegate = AgentCoreArtifactExecutor(
        toolId = AgentToolCatalog.HTML_TOOL_ID,
        store = store,
        createPlan = createPlan,
        createArtifact = createArtifact,
        now = now
    )

    fun execute(description: String, taskId: String): String =
        delegate.execute(description, taskId)

    companion object {
        const val HTML_TOOL_ID = AgentToolCatalog.HTML_TOOL_ID
        const val MAX_DESCRIPTION_CHARS = AgentCoreArtifactExecutor.MAX_DESCRIPTION_CHARS
    }
}
