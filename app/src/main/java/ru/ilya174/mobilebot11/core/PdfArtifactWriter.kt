package ru.ilya174.mobilebot11.core

import android.content.ContentValues
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Renders a bounded, text-only PDF locally; no external service or document parser is used. */
class PdfArtifactWriter(private val context: Context) {
    fun create(request: String): String {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Для сохранения в Downloads требуется Android 10 или новее"
        }
        val content = PdfDocumentLayout.fromRequest(request)
        val pages = PdfDocumentLayout.paginate(PdfDocumentLayout.layout(content))
        check(pages.isNotEmpty()) { "В PDF нет содержимого" }
        val bytes = render(pages)

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "mobilebot11_$timestamp.pdf")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MobileBot11")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Android не разрешил создать PDF в Downloads")
        try {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(bytes)
                stream.flush()
            } ?: throw IllegalStateException("Не удалось открыть PDF для записи")
            val completed = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            check(context.contentResolver.update(uri, completed, null, null) == 1) {
                "Не удалось завершить сохранение PDF"
            }
            return uri.toString()
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    private fun render(pages: List<List<PdfTextLine>>): ByteArray {
        val document = PdfDocument()
        try {
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(28, 43, 58)
                textSize = 11f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(16, 32, 51)
                textSize = 18f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            pages.forEachIndexed { index, lines ->
                val pageInfo = PdfDocument.PageInfo.Builder(595, 842, index + 1).create()
                val page = document.startPage(pageInfo)
                var y = 58f
                lines.forEach { line ->
                    if (!line.isBlank && line.text.isNotEmpty()) {
                        val paint = if (line.isTitle) titlePaint else bodyPaint
                        page.canvas.drawText(line.text, 48f, y, paint)
                    }
                    y += if (line.isTitle) 30f else 17f
                }
                val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.GRAY
                    textSize = 8f
                }
                page.canvas.drawText("MobileBot11  •  ${index + 1}/${pages.size}", 48f, 816f, footer)
                document.finishPage(page)
            }
            return java.io.ByteArrayOutputStream().use { output ->
                document.writeTo(output)
                output.toByteArray()
            }
        } finally {
            document.close()
        }
    }
}
