package ru.ilya174.mobilebot11.core

import org.json.JSONArray
import org.json.JSONObject

/** Stable JSON representation used for Room payloads and one-time legacy import. */
internal object AgentTaskJsonCodec {
    fun encode(task: AgentTask): String = JSONObject().apply {
        put("id", task.id)
        put("description", task.description)
        put("status", task.status.name)
        put("createdAt", task.createdAt)
        put("steps", JSONArray(task.steps))
        put("error", task.error)
        put("artifactUri", task.artifactUri)
        put("attemptCount", task.attemptCount)
        put("updatedAt", task.updatedAt)
        put("agentPlanJson", task.agentPlanJson)
        put("agentPlanHash", task.agentPlanHash)
        put("agentPlanVersion", task.agentPlanVersion)
        put("executionSteps", JSONArray().apply {
            task.executionSteps.forEach { step ->
                put(JSONObject().apply {
                    put("title", step.title)
                    put("status", step.status.name)
                    put("updatedAt", step.updatedAt)
                    put("error", step.error)
                })
            }
        })
    }.toString()

    fun decodeList(raw: String): List<AgentTask> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                runCatching { item.toTask() }
                    .getOrNull()
                    ?.takeIf { it.id.isNotBlank() }
                    ?.let(::add)
            }
        }.sortedByDescending { it.createdAt }
    }.getOrDefault(emptyList())

    fun decode(raw: String): AgentTask? = runCatching {
        JSONObject(raw).toTask().takeIf { it.id.isNotBlank() }
    }.getOrNull()

    private fun JSONObject.toTask(): AgentTask {
        val stepArray = optJSONArray("steps") ?: JSONArray()
        val steps = buildList {
            for (index in 0 until stepArray.length()) add(stepArray.optString(index))
        }
        val status = runCatching {
            TaskStatus.valueOf(optString("status", TaskStatus.DRAFT.name))
        }.getOrDefault(TaskStatus.DRAFT)
        val now = optLong("updatedAt", optLong("createdAt"))
        val executionSteps = if (has("executionSteps")) {
            val saved = optJSONArray("executionSteps") ?: JSONArray()
            buildList {
                for (index in 0 until saved.length()) {
                    val item = saved.optJSONObject(index) ?: continue
                    val stepStatus = runCatching {
                        ExecutionStepStatus.valueOf(
                            item.optString("status", ExecutionStepStatus.PENDING.name)
                        )
                    }.getOrDefault(ExecutionStepStatus.PENDING)
                    add(
                        ExecutionStepProgress(
                            item.optString("title"),
                            stepStatus,
                            item.optLong("updatedAt"),
                            item.optString("error").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
            }
        } else {
            // Backward-compatible conversion for records predating execution checkpoints.
            val legacy = TaskExecutionProgress.initial(now)
            when (status) {
                TaskStatus.COMPLETED -> legacy.map { it.copy(status = ExecutionStepStatus.COMPLETED) }
                TaskStatus.RUNNING -> TaskExecutionProgress.start(legacy, 0, now)
                else -> legacy
            }
        }
        return AgentTask(
            id = optString("id"),
            description = optString("description"),
            status = status,
            createdAt = optLong("createdAt"),
            steps = steps,
            error = optString("error").takeIf { it.isNotBlank() && it != "null" },
            artifactUri = optString("artifactUri").takeIf { it.isNotBlank() && it != "null" },
            executionSteps = executionSteps,
            attemptCount = optInt("attemptCount", 0).coerceAtLeast(0),
            updatedAt = now,
            agentPlanJson = optString("agentPlanJson").takeIf { it.isNotBlank() && it != "null" },
            agentPlanHash = optString("agentPlanHash").takeIf { it.isNotBlank() && it != "null" },
            agentPlanVersion = optInt("agentPlanVersion").takeIf { has("agentPlanVersion") && !isNull("agentPlanVersion") }
        )
    }
}
