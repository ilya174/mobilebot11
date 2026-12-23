package ru.ilya174.mobilebot11.core

data class PdfDocumentContent(val title: String, val paragraphs: List<String>)

data class PdfTextLine(val text: String, val isTitle: Boolean = false, val isBlank: Boolean = false)

/** Pure text parsing and pagination rules shared by the Android PDF renderer and JVM tests. */
object PdfDocumentLayout {
    const val MAX_PARAGRAPHS = 300
    const val MAX_TEXT_CHARS = 40_000
    const val MAX_LINES = 2_200
    const val MAX_PAGES = 50
    const val CHARS_PER_LINE = 82
    const val LINES_PER_PAGE = 44

    fun fromRequest(request: String): PdfDocumentContent {
        val lines = request.replace("\r\n", "\n").replace('\r', '\n')
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(lines.isNotEmpty()) { "Добавь текст для PDF-документа" }
        val title = if (lines.size > 1) lines.first().take(120) else "Документ MobileBot11"
        val body = if (lines.size > 1) lines.drop(1) else lines
        val paragraphs = body.map { line ->
            if (line.startsWith("- ") || line.startsWith("• ")) "• " + line.drop(2).trim() else line
        }
        require(paragraphs.size <= MAX_PARAGRAPHS) {
            "Слишком много абзацев: максимум $MAX_PARAGRAPHS"
        }
        val total = (title + paragraphs.joinToString("")).length
        require(total <= MAX_TEXT_CHARS) { "Текст PDF превышает лимит 40 000 символов" }
        return PdfDocumentContent(title, paragraphs)
    }

    fun layout(document: PdfDocumentContent): List<PdfTextLine> {
        require(document.title.isNotBlank()) { "У документа должен быть заголовок" }
        require(document.paragraphs.size <= MAX_PARAGRAPHS) { "Слишком много абзацев" }
        require((document.title + document.paragraphs.joinToString("")).length <= MAX_TEXT_CHARS) {
            "Текст PDF превышает лимит 40 000 символов"
        }
        val lines = mutableListOf<PdfTextLine>()
        wrap(document.title.take(120)).forEachIndexed { index, line ->
            lines += PdfTextLine(line, isTitle = index == 0)
        }
        document.paragraphs.forEach { paragraph ->
            if (paragraph.isBlank()) {
                lines += PdfTextLine("", isBlank = true)
            } else {
                wrap(paragraph).forEach { lines += PdfTextLine(it) }
                lines += PdfTextLine("", isBlank = true)
            }
        }
        while (lines.lastOrNull()?.isBlank == true) lines.removeAt(lines.lastIndex)
        require(lines.size <= MAX_LINES) { "Документ слишком большой: максимум $MAX_LINES строк" }
        require((lines.size + LINES_PER_PAGE - 1) / LINES_PER_PAGE <= MAX_PAGES) {
            "Документ превышает лимит $MAX_PAGES страниц"
        }
        return lines
    }

    fun paginate(lines: List<PdfTextLine>): List<List<PdfTextLine>> {
        require(lines.size <= MAX_LINES) { "Слишком много строк" }
        if (lines.isEmpty()) return emptyList()
        val pages = lines.chunked(LINES_PER_PAGE)
        require(pages.size <= MAX_PAGES) { "Документ превышает лимит $MAX_PAGES страниц" }
        return pages
    }

    private fun wrap(value: String): List<String> {
        val words = value.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("")
        val result = mutableListOf<String>()
        var current = StringBuilder()
        words.forEach { word ->
            var remaining = word
            while (remaining.isNotEmpty()) {
                val separator = if (current.isEmpty()) "" else " "
                val available = CHARS_PER_LINE - current.length - separator.length
                if (available <= 0) {
                    result += current.toString()
                    current = StringBuilder()
                    continue
                }
                if (remaining.length <= available) {
                    if (separator.isNotEmpty()) current.append(separator)
                    current.append(remaining)
                    remaining = ""
                } else if (current.isNotEmpty()) {
                    result += current.toString()
                    current = StringBuilder()
                } else {
                    result += remaining.take(CHARS_PER_LINE)
                    remaining = remaining.drop(CHARS_PER_LINE)
                }
            }
        }
        if (current.isNotEmpty()) result += current.toString()
        return result
    }
}
