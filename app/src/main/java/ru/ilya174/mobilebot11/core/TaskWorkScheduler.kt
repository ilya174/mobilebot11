package ru.ilya174.mobilebot11.core

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/** Schedules one durable worker per task; duplicate taps cannot queue duplicate work. */
object TaskWorkScheduler {
    fun enqueue(context: Context, taskId: String) {
        require(taskId.isNotBlank()) { "Не указан идентификатор задачи" }
        val request = OneTimeWorkRequestBuilder<TaskExecutionWorker>()
            .setInputData(workDataOf(TaskExecutionWorker.KEY_TASK_ID to taskId))
            .addTag(ALL_TASKS_TAG)
            .addTag(tag(taskId))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            uniqueName(taskId),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    const val ALL_TASKS_TAG = "mobilebot11-all-tasks"

    fun uniqueName(taskId: String): String = "mobilebot11-task-$taskId"

    fun tag(taskId: String): String = "mobilebot11-task-tag-$taskId"
}
