package ru.ilya174.mobilebot11.core

import android.content.Context

/**
 * Synchronous compatibility facade over Room.
 *
 * Existing Activity and WorkManager call sites use synchronous operations. The database
 * is therefore temporarily configured for main-thread access; moving these calls to
 * asynchronous use cases is an explicit follow-up, not hidden behind this migration.
 */
class TaskRepository(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val database = TaskDatabase.getInstance(context)
    private val dao = database.taskDao()

    init {
        migrateLegacyPreferencesOnce()
    }

    fun getAll(): List<AgentTask> = dao.getAll()
        .mapNotNull { AgentTaskJsonCodec.decode(it.payload) }
        .sortedByDescending { it.createdAt }

    fun get(taskId: String): AgentTask? =
        dao.get(taskId)?.let { AgentTaskJsonCodec.decode(it.payload) }

    /**
     * Import is idempotent: a crash after the Room transaction but before the preference
     * marker simply repeats REPLACE inserts. The source JSON is retained as a recovery copy.
     */
    private fun migrateLegacyPreferencesOnce() {
        synchronized(MIGRATION_LOCK) {
            if (preferences.getBoolean(KEY_MIGRATION_COMPLETE, false)) return

            val raw = preferences.getString(KEY_TASKS, null)
            val legacyTasks = raw?.let(AgentTaskJsonCodec::decodeList).orEmpty()
            database.runInTransaction {
                if (legacyTasks.isNotEmpty()) {
                    dao.upsertAll(legacyTasks.map(::toStoredTask))
                }
            }

            val editor = preferences.edit()
                .putBoolean(KEY_MIGRATION_COMPLETE, true)
            if (!raw.isNullOrBlank()) {
                editor.putString(KEY_LEGACY_BACKUP, raw)
            }
            check(editor.remove(KEY_TASKS).commit()) {
                "Не удалось зафиксировать завершение переноса старых задач"
            }
        }
    }

    /**
     * Converts interrupted tasks and their active checkpoint into retryable failures.
     * An artifact is never considered complete until its saved URI is independently opened.
     */
    fun recoverInterruptedTasks(activeWorkTaskIds: Set<String> = emptySet()): Int {
        var recovered = 0
        val now = System.currentTimeMillis()
        database.runInTransaction {
            val updated = dao.getAll().mapNotNull { row ->
                val task = AgentTaskJsonCodec.decode(row.payload) ?: return@mapNotNull null
                if (task.status == TaskStatus.RUNNING && task.id !in activeWorkTaskIds) {
                    recovered += 1
                    val recoveredSteps = TaskExecutionProgress.recover(task.executionSteps, now)
                    TaskStateMachine.transition(
                        task.copy(executionSteps = recoveredSteps, updatedAt = now),
                        TaskStatus.FAILED,
                        error = "Работа была прервана закрытием приложения или перезапуском устройства. Можно повторить задачу."
                    )
                } else {
                    null
                }
            }
            if (updated.isNotEmpty()) dao.upsertAll(updated.map(::toStoredTask))
        }
        return recovered
    }

    fun create(description: String, steps: List<String>): AgentTask {
        val now = System.currentTimeMillis()
        val task = AgentTask(
            id = java.util.UUID.randomUUID().toString(),
            description = description.trim(),
            status = TaskStatus.PLANNED,
            createdAt = now,
            steps = steps,
            executionSteps = TaskExecutionProgress.initial(now),
            attemptCount = 0,
            updatedAt = now
        )
        dao.upsert(toStoredTask(task))
        return task
    }

    fun update(updated: AgentTask) {
        if (dao.get(updated.id) == null) return
        dao.upsert(toStoredTask(updated.copy(updatedAt = System.currentTimeMillis())))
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
        require(task.status == TaskStatus.RUNNING) {
            "Проверить сохранённый результат можно только у запущенной задачи"
        }
        val now = System.currentTimeMillis()
        task.copy(
            executionSteps = TaskExecutionProgress.resumeVerification(task.executionSteps, now),
            attemptCount = task.attemptCount + 1,
            updatedAt = now
        )
    }

    fun prepareRetry(taskId: String): AgentTask = mutate(taskId) { task ->
        require(task.status == TaskStatus.RUNNING) {
            "Повтор можно подготовить только для запущенной задачи"
        }
        val now = System.currentTimeMillis()
        task.copy(
            executionSteps = TaskExecutionProgress.resetForRetry(task.executionSteps, now),
            attemptCount = task.attemptCount + 1,
            updatedAt = now
        )
    }

    private fun mutate(taskId: String, transform: (AgentTask) -> AgentTask): AgentTask {
        lateinit var result: AgentTask
        database.runInTransaction {
            val stored = checkNotNull(dao.get(taskId)) { "Задача не найдена: $taskId" }
            val current = checkNotNull(AgentTaskJsonCodec.decode(stored.payload)) {
                "Не удалось прочитать сохранённую задачу: $taskId"
            }
            result = transform(current)
            dao.upsert(toStoredTask(result))
        }
        return result
    }

    private fun toStoredTask(task: AgentTask): StoredTask = StoredTask(
        id = task.id,
        createdAt = task.createdAt,
        payload = AgentTaskJsonCodec.encode(task)
    )

    private companion object {
        const val PREFERENCES_NAME = "mobilebot11"
        const val KEY_TASKS = "tasks"
        const val KEY_MIGRATION_COMPLETE = "room_task_migration_v1_complete"
        const val KEY_LEGACY_BACKUP = "legacy_tasks_backup"
        val MIGRATION_LOCK = Any()
    }
}
