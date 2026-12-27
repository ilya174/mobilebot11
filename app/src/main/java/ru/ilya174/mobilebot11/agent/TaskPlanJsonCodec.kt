package ru.ilya174.mobilebot11.agent

import org.json.JSONArray
import org.json.JSONObject

/** Stable, strict serialization for saving validated plans inside the task record. */
object TaskPlanJsonCodec {
    fun encode(plan: TaskPlanV1): String = JSONObject().apply {
        put("schemaVersion", plan.schemaVersion)
        put("taskId", plan.taskId)
        put("createdAt", plan.createdAt)
        put("steps", JSONArray().apply {
            plan.steps.forEach { step ->
                put(JSONObject().apply {
                    put("stepId", step.stepId)
                    put("toolId", step.toolId)
                    put("input", JSONObject().apply {
                        step.input.toSortedMap().forEach { (key, value) -> put(key, value) }
                    })
                    put("riskLevel", step.riskLevel.name)
                    put("timeoutMs", step.timeoutMs)
                    put("idempotencyKey", step.idempotencyKey)
                    put("maxAttempts", step.maxAttempts)
                })
            }
        })
    }.toString()

    fun decodeAndValidate(
        rawJson: String,
        expectedTaskId: String,
        registry: ToolRegistry
    ): TaskPlanV1 = TaskPlanJsonDecoder.decodeAndValidate(rawJson, expectedTaskId, registry)
}
