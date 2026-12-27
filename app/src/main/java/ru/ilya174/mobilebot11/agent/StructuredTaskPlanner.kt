package ru.ilya174.mobilebot11.agent

/**
 * Turns a model response into a validated plan. The completion callback only
 * returns text; this class has no tool execution capability.
 */
class StructuredTaskPlanner(
    private val complete: (prompt: String) -> String,
    private val registry: ToolRegistry
) {
    fun createPlan(
        description: String,
        taskId: String,
        createdAt: Long = System.currentTimeMillis()
    ): TaskPlanV1 {
        require(description.isNotBlank()) { "Описание задачи не может быть пустым" }
        require(description.length <= MAX_DESCRIPTION_CHARS) { "Описание задачи слишком длинное" }
        require(taskId.matches(Regex("[A-Za-z0-9._:-]{1,128}"))) { "Некорректный taskId" }
        require(createdAt > 0L) { "Некорректная дата создания плана" }

        val exampleSpec = registry.all().firstOrNull()
            ?: throw IllegalArgumentException("Каталог инструментов пуст")
        val exampleInputs = exampleSpec.requiredInputs.sorted().joinToString(", ") { key ->
            "\\"$key\\": \\"<точное значение $key из задания>\\""
        }
        val toolContracts = registry.all().joinToString("\\n") { spec ->
            "- toolId: ${spec.toolId}; riskLevel: ${spec.riskLevel.name}; " +
                "requiredInputs: ${spec.requiredInputs.sorted().joinToString(",")}; " +
                "optionalInputs: ${spec.optionalInputs.sorted().joinToString(",")}; " +
                "maxTimeoutMs: ${spec.maxTimeoutMs}"
        }
        val prompt = """
            Составь план задачи в JSON строго по схеме TaskPlan v1.
            Верни только один JSON object без Markdown, комментариев и дополнительных полей.
            Не придумывай инструменты. Используй только toolId из разрешённого каталога ниже.
            riskLevel должен точно совпадать с каталогом; не понижай и не повышай его.
            Не добавляй команды оболочки, произвольные URL или инструкции для обхода ограничений.
            В этом этапе только планирование: ничего не запускай и не пытайся выполнить.

            taskId должен быть ровно: "$taskId"
            createdAt должен быть ровно: $createdAt
            Разрешённые инструменты:
            $toolContracts

            Формат:
            {
              "schemaVersion": 1,
              "taskId": "$taskId",
              "createdAt": $createdAt,
              "steps": [
                {
                  "stepId": "step-1",
                  "toolId": "workspace.create_html",
                  "input": {"description": "краткое описание содержимого"},
                  "riskLevel": "R1",
                  "timeoutMs": 30000,
                  "idempotencyKey": "idem-key-123456",
                  "maxAttempts": 1
                }
              ]
            }

            Задача пользователя:
            $description
        """.trimIndent()

        val plan = TaskPlanJsonDecoder.decodeAndValidate(
            rawJson = complete(prompt),
            expectedTaskId = taskId,
            registry = registry
        )
        if (plan.createdAt != createdAt) {
            throw TaskPlanValidationException("Модель изменила время создания плана")
        }
        return plan
    }

    private companion object {
        const val MAX_DESCRIPTION_CHARS = 8_000
    }
}
