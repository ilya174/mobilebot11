package ru.ilya174.mobilebot11.core

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore

/** Saves a fixed-template Android project ZIP to Downloads/MobileBot11. */
class AndroidProjectArchiveWriter(private val context: Context) {
    fun createArchive(untrustedProject: AndroidProjectTemplate): String {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Для сохранения проекта требуется Android 10 или новее"
        }
        val archive = AndroidProjectArchiveBuilder.build(untrustedProject)
        val safeName = untrustedProject.name
            .lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-')
            .take(40)
            .ifBlank { "android-starter" }
        val fileName = "${safeName}_${System.currentTimeMillis()}.zip"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MobileBot11")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Android не разрешил создать ZIP в Downloads/MobileBot11")
        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(archive) }
                ?: throw IllegalStateException("Не удалось открыть ZIP для записи")
            context.contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
            return uri.toString()
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
    }
}
