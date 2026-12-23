package ru.ilya174.mobilebot11.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class TaskRepository(context: Context) {
    private val preferences = context.getSharedPreferences("mobilebot11", Context.MODE_PRIVATE)

    fun getAll(): List<AgentTask> {
        val raw = preferences.getString(KEY_TASKS, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    array.optJSONObject(index)?.let { add(it.toTask()) }
                }
            }.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Converts tasks left in RUNNING after process death into retryable failures.
     * The generated artifact is not assumed to exist unless it was persisted.
     *
     * @return number of interrupted tasks recovered.
     */
    fun recoverInterruptedTasks(): Int {
        val tasks = getAll()
        var recovered = 0
        val updated = tasks.map { task ->
            if (task.status == TaskStatus.RUNNING) {
                recovered += 1
                TaskStateMachine.transition(
                    task,
                    TaskStatus.FAILED,
                    error = "Работа была прервана закрытием приложения или перезапуском устройства. Можно повторить задачу."
                )
            } else {
                task
            }
        }
        if (recovered > 0) save(updated)
        return recovered
    }

    fun create(description: String, steps: List<String>): AgentTask {
        val task = AgentTask(UUID.randomUUID().toString(), description.trim(), TaskStatus.PLANNED,
            System.currentTimeMillis(), steps)
        save(getAll() + task)
        return task
    }

    fun update(updated: AgentTask) {
        save(getAll().map { if (it.id == updated.id) updated else it })
    }

    private fun save(tasks: List<AgentTask>) {
        val array = JSONArray()
        tasks.forEach { task ->
            array.put(JSONObject().apply {
                put("id", task.id)
                put("description", task.description)
                put("status", task.status.name)
                put("createdAt", task.createdAt)
                put("steps", JSONArray(task.steps))
                put("error", task.error)
                put("artifactUri", task.artifactUri)
            })
        }
        preferences.edit().putString(KEY_TASKS, array.toString()).apply()
    }

    private fun JSONObject.toTask(): AgentTask {
        val stepArray = optJSONArray("steps") ?: JSONArray()
        val steps = buildList {
            for (index in 0 until stepArray.length()) add(stepArray.optString(index))
        }
        val status = runCatching { TaskStatus.valueOf(optString("status", TaskStatus.DRAFT.name)) }
            .getOrDefault(TaskStatus.DRAFT)
        return AgentTask(
            optString("id"),
            optString("description"),
            status,
            optLong("createdAt"),
            steps,
            optString("error").takeIf { it.isNotBlank() && it != "null" },
            optString("artifactUri").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private companion object {
        const val KEY_TASKS = "tasks"
    }
}
