package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfDocumentLayoutTest {
    @Test fun parsesRussianMultilineRequestAndBullets() {
        val document = PdfDocumentLayout.fromRequest("План работ\nПервый пункт\n- Второй пункт")
        assertEquals("План работ", document.title)
        assertEquals(listOf("Первый пункт", "• Второй пункт"), document.paragraphs)
    }

    @Test fun keepsSingleLineAsBodyText() {
        val document = PdfDocumentLayout.fromRequest("Подготовить отчёт за месяц")
        assertEquals("Документ MobileBot11", document.title)
        assertEquals(listOf("Подготовить отчёт за месяц"), document.paragraphs)
    }

    @Test fun wrapsLongWordsAndKeepsEveryLineWithinLimit() {
        val document = PdfDocumentContent("Заголовок", listOf("слово".repeat(40) + " несколько слов"))
        val lines = PdfDocumentLayout.layout(document)
        assertTrue(lines.drop(1).all { it.text.length <= PdfDocumentLayout.CHARS_PER_LINE })
        assertTrue(lines.any { it.text.isNotEmpty() })
    }

    @Test fun wrapsLongTitleAcrossMultipleLines() {
        val lines = PdfDocumentLayout.layout(PdfDocumentContent("Заголовок ".repeat(12), emptyList()))
        assertTrue(lines.size > 1)
        assertTrue(lines.first().isTitle)
        assertFalse(lines[1].isTitle)
    }

    @Test fun paginatesWithoutLosingLines() {
        val source = (1..100).map { PdfTextLine("Строка $it") }
        val pages = PdfDocumentLayout.paginate(source)
        assertEquals(3, pages.size)
        assertEquals(source, pages.flatten())
    }

    @Test fun emptyRequestIsRejected() {
        val error = runCatching { PdfDocumentLayout.fromRequest("  \n ") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun rejectsOversizedContentEvenWhenConstructedDirectly() {
        val document = PdfDocumentContent("Большой документ", listOf("x".repeat(40_001)))
        val error = runCatching { PdfDocumentLayout.layout(document) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
