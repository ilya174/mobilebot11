package ru.ilya174.mobilebot11.agent

sealed interface PolicyDecision {
    data object Allowed : PolicyDecision
    data class RequiresApproval(val reason: String) : PolicyDecision
    data class Denied(val reason: String) : PolicyDecision
}

/**
 * Fail-closed policy evaluation. This stage does not execute tools and does not
 * pretend that the approval subsystem already exists.
 */
class PolicyEngine(
    private val registry: ToolRegistry,
    private val defaultBranch: String = "main"
) {
    fun evaluate(step: AgentStepV1): PolicyDecision {
        val spec = registry.find(step.toolId)
            ?: return PolicyDecision.Denied("Инструмент не зарегистрирован")
        if (!registry.hasHandler(step.toolId)) {
            return PolicyDecision.Denied("У инструмента пока нет подключённого исполнителя")
        }
        if (step.riskLevel != spec.riskLevel) {
            return PolicyDecision.Denied("Модель не может изменить уровень риска инструмента")
        }
        if (step.timeoutMs !in 1..spec.maxTimeoutMs) {
            return PolicyDecision.Denied("Timeout выходит за разрешённые пределы")
        }
        if (step.maxAttempts !in 1..TaskPlanValidator.MAX_STEP_ATTEMPTS) {
            return PolicyDecision.Denied("Недопустимое число попыток")
        }
        if (!step.input.keys.containsAll(spec.requiredInputs) ||
            step.input.keys.any { it !in spec.allowedInputs } ||
            step.input.any { (key, value) -> key.isBlank() || value.isBlank() }
        ) {
            return PolicyDecision.Denied("Входные данные не соответствуют схеме инструмента")
        }
        if (!step.stepId.matches(Regex("[A-Za-z0-9._-]{1,64}")) ||
            !step.idempotencyKey.matches(Regex("[A-Za-z0-9._:-]{8,128}"))
        ) {
            return PolicyDecision.Denied("Некорректный идентификатор шага или ключ идемпотентности")
        }
        if (!spec.idempotent && step.maxAttempts > 1) {
            return PolicyDecision.Denied("Неидемпотентный инструмент нельзя автоматически повторять")
        }

        return when (spec.riskLevel) {
            RiskLevel.R0, RiskLevel.R1 -> PolicyDecision.Allowed
            RiskLevel.R2 -> {
                val targetBranch = step.input["targetBranch"]
                if (targetBranch.isNullOrBlank() || !isSafeWorkingBranch(targetBranch, spec.allowedBranchPrefixes)) {
                    PolicyDecision.Denied("Внешняя запись разрешена только в явно разрешённую рабочую ветку")
                } else {
                    PolicyDecision.RequiresApproval("Внешняя запись требует подтверждения точного diff")
                }
            }
            RiskLevel.R3 -> PolicyDecision.Denied(
                "Операции R3 заблокированы: проверяемый механизм отдельного подтверждения ещё не подключён"
            )
        }
    }

    private fun isSafeWorkingBranch(branch: String, allowedPrefixes: Set<String>): Boolean {
        if (branch.length !in 1..128 ||
            branch == "main" ||
            branch == defaultBranch ||
            !branch.matches(Regex("[A-Za-z0-9._/-]+")) ||
            branch.startsWith("/") ||
            branch.endsWith("/") ||
            branch.contains("//") ||
            branch.contains("..") ||
            branch.contains("@{")
        ) {
            return false
        }
        val segments = branch.split("/")
        if (segments.any { it.isBlank() || it.startsWith(".") || it.endsWith(".") || it.endsWith(".lock") }) {
            return false
        }
        return allowedPrefixes.any { branch.startsWith(it) }
    }
}
