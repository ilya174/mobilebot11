package ru.ilya174.mobilebot11.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/** Strictly extracts the single APK file expected from the generated Actions artifact. */
object AndroidApkArtifactExtractor {
    const val MAX_ARCHIVE_BYTES = 100 * 1024 * 1024
    const val MAX_APK_BYTES = 80 * 1024 * 1024

    fun extract(archive: ByteArray): ByteArray {
        require(archive.isNotEmpty() && archive.size <= MAX_ARCHIVE_BYTES) {
            "Архив APK пуст или превышает лимит"
        }
        val apk = ByteArrayOutputStream()
        ZipInputStream(archive.inputStream()).use { zip ->
            val entry = zip.nextEntry ?: throw IllegalStateException("Архив GitHub пуст")
            require(entry.name == "app-debug.apk" && !entry.isDirectory) {
                "В артефакте найден неожиданный файл"
            }
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val count = zip.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_APK_BYTES) { "APK превышает допустимый размер 80 МБ" }
                apk.write(buffer, 0, count)
            }
            zip.closeEntry()
            require(zip.nextEntry == null) { "В артефакте присутствуют лишние файлы" }
        }
        require(apk.size() > 0) { "GitHub вернул пустой APK" }
        return apk.toByteArray()
    }
}
