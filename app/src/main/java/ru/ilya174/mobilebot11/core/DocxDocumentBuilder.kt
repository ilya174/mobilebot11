package ru.ilya174.mobilebot11.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DocxDocument(val title: String, val paragraphs: List<String>)

/** Builds a minimal Word Open XML package. User text is always escaped as XML text. */
object DocxDocumentBuilder {
    const val MAX_PARAGRAPHS = 200
    const val MAX_TEXT_CHARS = 40_000

    fun fromRequest(request: String): DocxDocument {
        val lines = request.replace("\r\n", "\n").replace('\r', '\n')
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(lines.isNotEmpty()) { "Добавь текст для документа" }
        val title = if (lines.size > 1) lines.first().take(120) else "Документ MobileBot11"
        val bodyLines = if (lines.size > 1) lines.drop(1) else lines
        val paragraphs = bodyLines.map { line ->
            if (line.startsWith("- ") || line.startsWith("• ")) "• " + line.drop(2).trim() else line
        }
        require(paragraphs.size <= MAX_PARAGRAPHS) { "Слишком много абзацев: максимум $MAX_PARAGRAPHS" }
        require((title + paragraphs.joinToString("")).length <= MAX_TEXT_CHARS) {
            "Текст документа превышает лимит 40 000 символов"
        }
        return DocxDocument(title, paragraphs)
    }

    fun build(document: DocxDocument): ByteArray {
        require(document.title.isNotBlank()) { "У документа должен быть заголовок" }
        require(document.paragraphs.size <= MAX_PARAGRAPHS) { "Слишком много абзацев" }
        val body = buildString {
            append(paragraph(document.title, bold = true, style = "Title"))
            document.paragraphs.forEach { append(paragraph(it)) }
            append("<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr>")
        }
        val entries = linkedMapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""",
            "word/document.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:body>$body</w:body></w:document>"""
        )
        return ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                entries.forEach { (path, content) ->
                    zip.putNextEntry(ZipEntry(path).apply { time = 0L })
                    zip.write(content.toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
            }
            output.toByteArray()
        }
    }

    private fun paragraph(text: String, bold: Boolean = false, style: String? = null): String {
        val properties = buildString {
            if (style != null) append("<w:pStyle w:val=\"$style\"/>")
            if (bold) append("<w:keepNext/>")
        }.let { if (it.isEmpty()) "" else "<w:pPr>$it</w:pPr>" }
        return "<w:p>$properties<w:r><w:t xml:space=\"preserve\">${escapeXml(text)}</w:t></w:r></w:p>"
    }

    private fun escapeXml(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")
}
