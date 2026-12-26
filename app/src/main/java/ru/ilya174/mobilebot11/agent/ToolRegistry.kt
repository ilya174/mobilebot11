package ru.ilya174.mobilebot11.agent

enum class ToolAvailability {
    SPECIFIED,
    IMPLEMENTED
}

/**
 * Declarative tool contract. A tool is not executable merely because it is listed:
 * only IMPLEMENTED entries with a real handler may pass the policy engine.
 */
data class ToolSpec(
    val toolId: String,
    val riskLevel: RiskLevel,
    val availability: ToolAvailability,
    val requiredInputs: Set<String>,
    val optionalInputs: Set<String> = emptySet(),
    val maxTimeoutMs: Long = TaskPlanValidator.MAX_STEP_TIMEOUT_MS,
    val maxOutputBytes: Long = TaskPlanValidator.MAX_ARTIFACT_BYTES.toLong(),
    val idempotent: Boolean = true,
    val allowedBranchPrefixes: Set<String> = emptySet()
) {
    val allowedInputs: Set<String>
        get() = requiredInputs + optionalInputs
}

class ToolRegistry(specs: Collection<ToolSpec>) {
    private val byId: Map<String, ToolSpec>

    init {
        require(specs.map { it.toolId }.distinct().size == specs.size) {
            "Tool IDs must be unique"
        }
        specs.forEach { spec ->
            require(spec.toolId.matches(Regex("[a-z][a-z0-9_.-]{1,63}"))) {
                "Invalid tool ID: ${spec.toolId}"
            }
            require(spec.maxTimeoutMs in 1..TaskPlanValidator.MAX_STEP_TIMEOUT_MS) {
                "Invalid tool timeout: ${spec.toolId}"
            }
            require(spec.maxOutputBytes in 1..TaskPlanValidator.MAX_ARTIFACT_BYTES.toLong()) {
                "Invalid tool output limit: ${spec.toolId}"
            }
            require(spec.requiredInputs.intersect(spec.optionalInputs).isEmpty()) {
                "Required and optional input fields overlap: ${spec.toolId}"
            }
            require(spec.requiredInputs.all(String::isNotBlank) && spec.optionalInputs.all(String::isNotBlank)) {
                "Tool input names cannot be blank: ${spec.toolId}"
            }
        }
        byId = specs.associateBy { it.toolId }
    }

    fun find(toolId: String): ToolSpec? = byId[toolId]

    fun all(): List<ToolSpec> = byId.values.sortedBy { it.toolId }
}
