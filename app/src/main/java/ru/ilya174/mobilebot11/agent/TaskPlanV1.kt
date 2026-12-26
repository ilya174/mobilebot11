package ru.ilya174.mobilebot11.agent

import java.nio.charset.StandardCharsets

enum class RiskLevel(val severity: Int) {
    R0(0),
    R1(1),
    R2(2),
    R3(3)
}

/**
 * Versioned, typed plan contract. This is a domain model; model JSON decoding and
 * integration with the current planner are deliberately separate follow-up work.
 */
data class TaskPlanV1(
    val schemaVersion: Int,
    val taskId: String,
    val steps: List<AgentStepV1>,
    val createdAt: Long
)

data class AgentStepV1(
    val stepId: String,
    val toolId: String,
    val input: Map<String, String>,
    val riskLevel: RiskLevel,
    val timeoutMs: Long,
    val idempotencyKey: String,
    val maxAttempts: Int = 1
)

class TaskPlanValidationException(message: String) : IllegalArgumentException(message)

object TaskPlanValidator {
    const val SCHEMA_VERSION = 1
    const val MAX_MODEL_RESPONSE_BYTES = 262_144
    const val MAX_ARTIFACT_BYTES = 5_242_880
    const val MAX_STEPS = 20
    const val MAX_STEP_ATTEMPTS = 3
    const val MAX_STEP_TIMEOUT_MS = 120_000L
    private const val MAX_TASK_ID_LENGTH = 128
    private const val MAX_STEP_ID_LENGTH = 64
    private const val MAX_TOOL_ID_LENGTH = 64
    private const val MAX_IDEMPOTENCY_KEY_LENGTH = 128

    fun validate(plan: TaskPlanV1, expectedTaskId: String, registry: ToolRegistry) {
        requirePlan(plan.schemaVersion == SCHEMA_VERSION, "Неподдерживаемая версия плана")
        requirePlan(plan.taskId.isNotBlank() && plan.taskId.length <= MAX_TASK_ID_LENGTH, "Некорректный taskId")
        requirePlan(plan.taskId == expectedTaskId, "План относится к другой задаче")
        requirePlan(plan.createdAt > 0L, "Некорректная дата создания плана")
        requirePlan(plan.steps.isNotEmpty(), "План не содержит шагов")
        requirePlan(plan.steps.size <= MAX_STEPS, "План превышает лимит шагов")

        val stepIds = HashSet<String>()
        val idempotencyKeys = HashSet<String>()
        plan.steps.forEach { step ->
            requirePlan(step.stepId.isNotBlank() && step.stepId.length <= MAX_STEP_ID_LENGTH, "Некорректный stepId")
            requirePlan(stepIds.add(step.stepId), "Повторяющийся stepId")
            requirePlan(step.toolId.isNotBlank() && step.toolId.length <= MAX_TOOL_ID_LENGTH, "Некорректный toolId")
            requirePlan(step.idempotencyKey.length in 8..MAX_IDEMPOTENCY_KEY_LENGTH, "Некорректный idempotencyKey")
            requirePlan(idempotencyKeys.add(step.idempotencyKey), "Повторяющийся idempotencyKey")
            requirePlan(step.timeoutMs in 1..MAX_STEP_TIMEOUT_MS, "Превышен допустимый timeout шага")
            requirePlan(step.maxAttempts in 1..MAX_STEP_ATTEMPTS, "Превышен лимит запусков шага")

            val spec = registry.find(step.toolId)
                ?: throw TaskPlanValidationException("Неизвестный инструмент: ${step.toolId}")
            requirePlan(step.riskLevel == spec.riskLevel, "Уровень риска шага не совпадает с реестром")
            requirePlan(step.timeoutMs <= spec.maxTimeoutMs, "Timeout превышает лимит инструмента")
            requirePlan(step.input.keys.containsAll(spec.requiredInputs), "Отсутствуют обязательные входные поля")
            requirePlan(step.input.keys.all { it in spec.allowedInputs }, "План содержит неизвестные входные поля")
            requirePlan(
                step.input.all { (key, value) -> key.isNotBlank() && value.isNotBlank() },
                "Входные поля не могут быть пустыми"
            )
            if (!spec.idempotent) {
                requirePlan(step.maxAttempts == 1, "Неидемпотентный шаг нельзя автоматически повторять")
            }
        }

        val inputBytes = plan.steps.sumOf { step ->
            step.input.entries.sumOf { (key, value) ->
                key.toByteArray(StandardCharsets.UTF_8).size.toLong() +
                    value.toByteArray(StandardCharsets.UTF_8).size.toLong()
            }
        }
        requirePlan(inputBytes <= MAX_MODEL_RESPONSE_BYTES.toLong(), "Входные данные плана превышают лимит")
    }

    private fun requirePlan(condition: Boolean, message: String) {
        if (!condition) throw TaskPlanValidationException(message)
    }
}
