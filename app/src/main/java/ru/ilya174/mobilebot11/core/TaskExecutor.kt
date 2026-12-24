package ru.ilya174.mobilebot11.core

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Creates a safe HTML artifact in Downloads.
 * Model output is treated only as text and escaped before insertion.
 */
class TaskExecutor(private val context: Context) {
    fun canCreateDocx(description: String): Boolean {
        val text = description.lowercase()
        val documentKeywords = listOf("docx", "word", "ворд", "документ", "отчёт", "отчет")
        val creationKeywords = listOf("создай", "создать", "сделай", "сделать", "напиши", "подготовь", "generate", "create", "write")
        return documentKeywords.any { keyword -> text.contains(keyword) } &&
            (creationKeywords.any { keyword -> text.contains(keyword) } || text.contains("файл"))
    }

    fun canCreateXlsx(description: String): Boolean {
        val text = description.lowercase()
        val spreadsheetKeywords = listOf("xlsx", "excel", "эксель", "электронную таблицу", "электронная таблица")
        val creationKeywords = listOf("создай", "создать", "сделай", "сделать", "подготовь", "generate", "create", "write")
        return spreadsheetKeywords.any { keyword -> text.contains(keyword) } &&
            (creationKeywords.any { keyword -> text.contains(keyword) } || text.contains("файл"))
    }

    fun canCreatePdf(description: String): Boolean {
        val text = description.lowercase()
        val pdfKeywords = listOf("pdf", "пдф")
        val creationKeywords = listOf("создай", "создать", "сделай", "сделать", "подготовь", "напиши", "generate", "create", "write")
        return pdfKeywords.any { keyword -> text.contains(keyword) } &&
            (creationKeywords.any { keyword -> text.contains(keyword) } || text.contains("файл"))
    }

    fun canCreateHtml(description: String): Boolean {
        val text = description.lowercase()
        return listOf("html", "сайт", "страниц", "веб", "web", "лендинг", "landing")
            .any { keyword -> text.contains(keyword) }
    }

    fun createHtmlArtifact(
        description: String,
        pageContent: GeneratedPageContent? = null
    ): String {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Для сохранения в Downloads требуется Android 10 или новее"
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "mobilebot11_$timestamp.html"
        val content = pageContent ?: GeneratedPageContent(
            title = description.trim().take(90).ifBlank { "Моя страница" },
            heading = description.trim().take(120).ifBlank { "Моя страница" },
            introduction = description.trim().take(500),
            sections = listOf("Страница создана MobileBot11.", "Подключи локальную модель, чтобы создавать более подробное содержание.")
        )
        val html = buildHtml(content)

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/html")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MobileBot11")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Android не разрешил создать файл в Downloads")

        try {
            context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                it.write(html)
            } ?: throw IllegalStateException("Не удалось открыть файл для записи")
            val completed = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(uri, completed, null, null)
            return uri.toString()
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    private fun buildHtml(content: GeneratedPageContent): String {
        val safeTitle = escapeHtml(content.title)
        val safeHeading = escapeHtml(content.heading)
        val safeIntroduction = escapeHtml(content.introduction)
        val safeSections = content.sections.joinToString("\n") { section ->
            "      <section><p>${escapeHtml(section)}</p></section>"
        }
        return """<!doctype html>
<html lang="ru">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <meta name="theme-color" content="#102033">
  <title>$safeTitle</title>
  <style>
    :root { color-scheme: light; font-family: system-ui, sans-serif; }
    body { margin: 0; background: #f3f7fa; color: #172b40; }
    main { max-width: 760px; margin: 8vh auto; padding: 20px; }
    article { background: white; border-radius: 18px; padding: 28px;
      box-shadow: 0 12px 36px rgba(16,32,51,.08); }
    h1 { margin-top: 0; color: #102033; }
    .tag { color: #138f83; font-weight: 700; }
    section { border-top: 1px solid #e6edf2; margin-top: 18px; padding-top: 8px; }
  </style>
</head>
<body>
  <main><article>
    <p class="tag">Создано MobileBot11</p>
    <h1>$safeHeading</h1>
    <p>$safeIntroduction</p>
$safeSections
  </article></main>
</body>
</html>
"""
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")
}
