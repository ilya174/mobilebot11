package ru.ilya174.mobilebot11.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class XlsxDocument(
    val title: String,
    val headers: List<String>,
    val rows: List<List<String>>
)

/** Builds a minimal Excel Open XML workbook using inline strings (no formula evaluation). */
object XlsxDocumentBuilder {
    const val MAX_ROWS = 500
    const val MAX_COLUMNS = 20
    const val MAX_CELL_CHARS = 32_767
    const val MAX_TEXT_CHARS = 100_000

    fun fromRequest(request: String): XlsxDocument {
        val lines = request.replace("\r\n", "\n").replace('\r', '\n')
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(lines.isNotEmpty()) { "Добавь данные для таблицы" }

        val title = if (lines.size > 1) lines.first().take(120) else "Таблица MobileBot11"
        val body = if (lines.size > 1) lines.drop(1) else lines
        val delimiter = detectDelimiter(body.firstOrNull().orEmpty())
        val headers: List<String>
        val rows: List<List<String>>

        if (delimiter != null) {
            val parsed = body.map { splitRow(it, delimiter) }
            headers = parsed.first().map { it.trim().ifBlank { "Столбец" } }
            require(headers.size in 1..MAX_COLUMNS) {
                "В таблице допускается от 1 до $MAX_COLUMNS столбцов"
            }
            rows = parsed.drop(1).map { row ->
                require(row.size <= headers.size) { "В строке больше ячеек, чем заголовков" }
                row.map(String::trim) + List(headers.size - row.size) { "" }
            }
        } else {
            headers = listOf("№", "Пункт")
            rows = body.mapIndexed { index, line -> listOf((index + 1).toString(), line) }
        }

        require(rows.size <= MAX_ROWS) { "Слишком много строк: максимум $MAX_ROWS" }
        val allValues = listOf(title) + headers + rows.flatten()
        require(allValues.sumOf { it.length } <= MAX_TEXT_CHARS) {
            "Общий объём текста таблицы превышает 100 000 символов"
        }
        allValues.forEach { require(it.length <= MAX_CELL_CHARS) { "Одна ячейка превышает лимит Excel" } }
        return XlsxDocument(title, headers, rows)
    }

    fun build(document: XlsxDocument): ByteArray {
        require(document.title.isNotBlank()) { "У таблицы должен быть заголовок" }
        require(document.headers.isNotEmpty() && document.headers.size <= MAX_COLUMNS) {
            "Недопустимое число столбцов"
        }
        require(document.rows.size <= MAX_ROWS) { "Слишком много строк" }
        require(document.rows.all { it.size == document.headers.size }) {
            "Количество ячеек в строках должно совпадать с числом заголовков"
        }
        val values = listOf(document.title) + document.headers + document.rows.flatten()
        require(values.sumOf { it.length } <= MAX_TEXT_CHARS) { "Таблица слишком большая" }
        values.forEach { require(it.length <= MAX_CELL_CHARS) { "Одна ячейка превышает лимит Excel" } }

        val sheetRows = buildString {
            append(rowXml(1, listOf(document.title)))
            append(rowXml(2, document.headers))
            document.rows.forEachIndexed { index, row -> append(rowXml(index + 3, row)) }
        }
        val sheetXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<sheetViews><sheetView workbookViewId="0"/></sheetViews>
<sheetFormatPr defaultRowHeight="15"/>
<sheetData>$sheetRows</sheetData>
<autoFilter ref="A2:${columnName(document.headers.size)}${document.rows.size + 2}"/>
</worksheet>"""

        val entries = linkedMapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""",
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="Данные" sheetId="1" r:id="rId1"/></sheets>
</workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>""",
            "xl/worksheets/sheet1.xml" to sheetXml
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

    private fun rowXml(rowNumber: Int, values: List<String>): String = buildString {
        append("<row r=\"").append(rowNumber).append("\">")
        values.forEachIndexed { index, value ->
            append("<c r=\"").append(columnName(index + 1)).append(rowNumber)
                .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                .append(escapeXml(value))
                .append("</t></is></c>")
        }
        append("</row>")
    }

    private fun detectDelimiter(line: String): Char? =
        listOf('\t', ';', '|').firstOrNull { delimiter -> line.count { it == delimiter } > 0 }

    private fun splitRow(line: String, delimiter: Char): List<String> =
        line.split(delimiter).map { it.trim() }

    private fun columnName(number: Int): String {
        var value = number
        val result = StringBuilder()
        while (value > 0) {
            val remainder = (value - 1) % 26
            result.append(('A'.code + remainder).toChar())
            value = (value - 1) / 26
        }
        return result.reverse().toString()
    }

    private fun escapeXml(value: String): String {
        val result = StringBuilder()
        var index = 0
        while (index < value.length) {
            val char = value[index]
            when {
                char == '&' -> result.append("&amp;")
                char == '<' -> result.append("&lt;")
                char == '>' -> result.append("&gt;")
                char == '"' -> result.append("&quot;")
                char == '\'' -> result.append("&apos;")
                char == '\t' || char == '\n' || char == '\r' ||
                    char.code in 0x20..0xD7FF || char.code in 0xE000..0xFFFD -> result.append(char)
                Character.isHighSurrogate(char) && index + 1 < value.length &&
                    Character.isLowSurrogate(value[index + 1]) -> {
                    result.append(char)
                    index++
                    result.append(value[index])
                }
                else -> result.append(' ')
            }
            index++
        }
        return result.toString()
    }
}
