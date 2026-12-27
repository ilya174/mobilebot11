package ru.ilya174.mobilebot11.agent

data class ToolResult(val values: Map<String, String> = emptyMap())

fun interface ToolHandler {
    fun execute(input: Map<String, String>): ToolResult
}

/**
 * Declarative tool contract. A tool is not executable merely because its specification
 * exists: a concrete handler must be registered alongside it.
 */
data class ToolSpec(
    val toolId: String,
    val riskLevel: RiskLevel,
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

class ToolRegistration(
    val spec: ToolSpec,
    internal val handler: ToolHandler? = null
)

class ToolRegistry(registrations: Collection<ToolRegistration>) {
    private val byId: Map<String, ToolRegistration>

    init {
        require(registrations.map { it.spec.toolId }.distinct().size == registrations.size) {
            "Tool IDs must be unique"
        }
        registrations.forEach { registration ->
            val spec = registration.spec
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
            require(spec.allowedBranchPrefixes.all { it.matches(Regex("[a-z][a-z0-9_-]{0,31}/")) }) {
                "Branch allowlist entries must be safe lowercase prefixes ending in '/': ${spec.toolId}"
            }
        }
        byId = registrations.associateBy { it.spec.toolId }
    }

    fun find(toolId: String): ToolSpec? = byId[toolId]?.spec

    fun hasHandler(toolId: String): Boolean = byId[toolId]?.handler != null

    internal fun handler(toolId: String): ToolHandler? = byId[toolId]?.handler

    fun isOutputSizeAllowed(toolId: String, outputBytes: Long): Boolean {
        val spec = find(toolId) ?: return false
        return outputBytes in 0..spec.maxOutputBytes
    }

    fun all(): List<ToolSpec> = byId.values.map { it.spec }.sortedBy { it.toolId }
}
