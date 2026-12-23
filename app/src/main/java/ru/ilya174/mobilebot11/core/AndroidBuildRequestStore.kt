package ru.ilya174.mobilebot11.core

import android.content.Context

/** Stores non-secret build branch references so tasks can check their cloud APK later. */
class AndroidBuildRequestStore(context: Context) {
    private val preferences = context.getSharedPreferences("android_build_requests", Context.MODE_PRIVATE)

    fun save(taskId: String, branch: String) {
        require(taskId.isNotBlank())
        require(branch.startsWith("agent/build-request-") && branch.length <= 180)
        preferences.edit().putString(taskKey(taskId), branch).apply()
    }

    fun get(taskId: String): String? =
        preferences.getString(taskKey(taskId), null)
            ?.takeIf { it.startsWith("agent/build-request-") && it.length <= 180 }

    fun clear(taskId: String) {
        preferences.edit().remove(taskKey(taskId)).apply()
    }

    private fun taskKey(taskId: String): String = "task_" +
        taskId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(100)
}
