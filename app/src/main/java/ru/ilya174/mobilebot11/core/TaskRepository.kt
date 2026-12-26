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

    fun get(taskId: String): AgentTask? = getAll().firstOrNull { it.id == taskId }

    /**
     * Converts interrupted tasks and their active checkpoint into retryable failures.
     * An artifact is never considered complete until its saved URI is independently opened.
     */
    fun recoverInterruptedTasks(activeWorkTaskIds: Set<String> = emptySet()): Int {
        val tasks = getAll()
        var recovered = 0
        val now = System.currentTimeMillis()
        val updated = tasks.map { task ->
            if (task.status == TaskStatus.RUNNING && task.id !in activeWorkTaskIds) {
                recovered += 1
                val recoveredSteps = TaskExecutionProgress.recover(task.executionSteps, now)
                TaskStateMachine.transition(
                    task.copy(executionSteps = recoveredSteps, updatedAt = now),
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
        val now = System.currentTimeMillis()
        val task = AgentTask(
            id = UUID.randomUUID().toString(),
            description = description.trim(),
            status = TaskStatus.PLANNED,
            createdAt = now,
            steps = steps,
            executionSteps = TaskExecutionProgress.initial(now),
            attemptCount = 0,
            updatedAt = now
        )
        save(getAll() + task)
        return task
    }

    fun update(updated: AgentTask) {
        save(getAll().map { if (it.id == updated.id) updated.copy(updatedAt = System.currentTimeMillis()) else it })
    }

    fun startStep(taskId: String, index: Int): AgentTask = mutate(taskId) { task ->
        task.copy(executionSteps = TaskExecutionProgress.start(
            task.executionSteps, index, System.currentTimeMillis()
        ))
    }

    fun completeStep(taskId: String, index: Int): AgentTask = mutate(taskId) { task ->
        task.copy(executionSteps = TaskExecutionProgress.complete(
            task.executionSteps, index, System.currentTimeMillis()
        ))
    }

    fun failStep(taskId: String, index: Int, message: String): AgentTask = mutate(taskId) { task ->
        task.copy(executionSteps = TaskExecutionProgress.fail(
            task.executionSteps, index, message, System.currentTimeMillis()
        ))
    }

    fun prepareArtifactVerification(taskId: String): AgentTask = mutate(taskId) { task ->
        require(task.status == TaskStatus.RUNNING) { "Проверить сохранённый результат можно только у запущенной задачи" }
        val now = System.currentTimeMillis()
        task.copy(
            executionSteps = TaskExecutionProgress.resumeVerification(task.executionSteps, now),
            attemptCount = task.attemptCount + 1,
            updatedAt = now
        )
    }

    fun prepareRetry(taskId: String): AgentTask = mutate(taskId) { task ->
        require(task.status == TaskStatus.RUNNING) { "Повтор можно подготовить только для запущенной задачи" }
        val now = System.currentTimeMillis()
        task.copy(
            executionSteps = TaskExecutionProgress.resetForRetry(task.executionSteps, now),
            attemptCount = task.attemptCount + 1,
            updatedAt = now
        )
    }

    private fun mutate(taskId: String, transform: (AgentTask) -> AgentTask): AgentTask {
        var result: AgentTask? = null
        val updated = getAll().map { task ->
            if (task.id == taskId) transform(task).also { result = it }
            else task
        }
        check(result != null) { "Задача не найдена: $taskId" }
        save(updated)
        return result!!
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
                put("attemptCount", task.attemptCount)
                put("updatedAt", task.updatedAt)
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
            })
        }
        check(preferences.edit().putString(KEY_TASKS, array.toString()).commit()) {
            "Не удалось надёжно сохранить состояние задач"
        }
    }

    private fun JSONObject.toTask(): AgentTask {
        val stepArray = optJSONArray("steps") ?: JSONArray()
        val steps = buildList {
            for (index in 0 until stepArray.length()) add(stepArray.optString(index))
        }
        val status = runCatching { TaskStatus.valueOf(optString("status", TaskStatus.DRAFT.name)) }
            .getOrDefault(TaskStatus.DRAFT)
        val now = optLong("updatedAt", optLong("createdAt"))
        val executionSteps = if (has("executionSteps")) {
            val saved = optJSONArray("executionSteps") ?: JSONArray()
            buildList {
                for (index in 0 until saved.length()) {
                    val item = saved.optJSONObject(index) ?: continue
                    val stepStatus = runCatching {
                        ExecutionStepStatus.valueOf(item.optString("status", ExecutionStepStatus.PENDING.name))
                    }.getOrDefault(ExecutionStepStatus.PENDING)
                    add(ExecutionStepProgress(
                        item.optString("title"),
                        stepStatus,
                        item.optLong("updatedAt"),
                        item.optString("error").takeIf { it.isNotBlank() && it != "null" }
                    ))
                }
            }
        } else {
            // Backward-compatible migration for tasks saved before execution checkpoints existed.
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
            updatedAt = now
        )
    }

    private companion object {
        const val KEY_TASKS = "tasks"
    }
}
