package ru.ilya174.mobilebot11.agent

import org.json.JSONObject
import org.json.JSONTokener

/**
 * Strict JSON boundary for model-produced TaskPlan v1 responses.
 * The raw response size is checked before parsing; unknown fields and non-string
 * input values are rejected rather than silently ignored.
 */
object TaskPlanJsonDecoder {
    private val planKeys = setOf("schemaVersion", "taskId", "createdAt", "steps")
    private val stepKeys = setOf(
        "stepId",
        "toolId",
        "input",
        "riskLevel",
        "timeoutMs",
        "idempotencyKey",
        "maxAttempts"
    )

    fun decodeAndValidate(
        rawJson: String,
        expectedTaskId: String,
        registry: ToolRegistry
    ): TaskPlanV1 {
        TaskPlanValidator.validateModelResponseSize(rawJson.toByteArray(Charsets.UTF_8).size)
        StrictJsonSyntaxValidator.validate(rawJson)
        try {
            val tokener = JSONTokener(rawJson)
            val root = tokener.nextValue()
            if (root !is JSONObject || tokener.nextClean() != '\u0000') {
                throw TaskPlanValidationException("Ответ модели должен содержать ровно один JSON object")
            }
            requireOnlyKeys(root, planKeys, "плана")

            val version = requiredInt(root, "schemaVersion")
            val taskId = requiredString(root, "taskId")
            val createdAt = requiredLong(root, "createdAt")
            val stepsArray = root.optJSONArray("steps")
                ?: throw TaskPlanValidationException("Поле steps должно быть массивом")

            val steps = buildList {
                for (index in 0 until stepsArray.length()) {
                    val item = stepsArray.optJSONObject(index)
                        ?: throw TaskPlanValidationException("Шаг плана должен быть JSON object")
                    requireOnlyKeys(item, stepKeys, "шага")
                    val inputObject = item.optJSONObject("input")
                        ?: throw TaskPlanValidationException("Поле input должно быть JSON object")
                    val input = readStringMap(inputObject)
                    val risk = runCatching {
                        RiskLevel.valueOf(requiredString(item, "riskLevel"))
                    }.getOrElse {
                        throw TaskPlanValidationException("Неизвестный уровень риска шага")
                    }
                    add(
                        AgentStepV1(
                            stepId = requiredString(item, "stepId"),
                            toolId = requiredString(item, "toolId"),
                            input = input,
                            riskLevel = risk,
                            timeoutMs = requiredLong(item, "timeoutMs"),
                            idempotencyKey = requiredString(item, "idempotencyKey"),
                            maxAttempts = requiredInt(item, "maxAttempts")
                        )
                    )
                }
            }

            val plan = TaskPlanV1(
                schemaVersion = version,
                taskId = taskId,
                steps = steps,
                createdAt = createdAt
            )
            TaskPlanValidator.validate(plan, expectedTaskId, registry)
            return plan
        } catch (error: TaskPlanValidationException) {
            throw error
        } catch (_: Exception) {
            throw TaskPlanValidationException("Не удалось разобрать JSON-план модели")
        }
    }

    private fun requireOnlyKeys(json: JSONObject, allowed: Set<String>, subject: String) {
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key !in allowed) {
                throw TaskPlanValidationException("Неизвестное поле $key в $subject")
            }
        }
    }

    private fun readStringMap(json: JSONObject): Map<String, String> {
        val values = LinkedHashMap<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.opt(key)
            if (value !is String) {
                throw TaskPlanValidationException("Все значения input должны быть строками")
            }
            values[key] = value
        }
        return values
    }

    private fun requiredString(json: JSONObject, key: String): String {
        val value = json.opt(key)
        return value as? String
            ?: throw TaskPlanValidationException("Поле $key должно быть строкой")
    }

    private fun requiredLong(json: JSONObject, key: String): Long {
        val value = json.opt(key)
        if (value !is Number) {
            throw TaskPlanValidationException("Поле $key должно быть числом")
        }
        val result = value.toLong()
        if (value.toDouble() != result.toDouble()) {
            throw TaskPlanValidationException("Поле $key должно быть целым числом")
        }
        return result
    }

    private fun requiredInt(json: JSONObject, key: String): Int {
        val value = requiredLong(json, key)
        if (value !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            throw TaskPlanValidationException("Поле $key выходит за диапазон Int")
        }
        return value.toInt()
    }
}
