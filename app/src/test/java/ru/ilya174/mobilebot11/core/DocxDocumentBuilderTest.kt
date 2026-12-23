package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class DocxDocumentBuilderTest {
    @Test fun createsValidOpenXmlPackageWithEscapedText() {
        val bytes = DocxDocumentBuilder.build(DocxDocument("Отчёт & план", listOf("Текст <важный>", "Вторая строка")))
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertEquals(setOf("[Content_Types].xml", "_rels/.rels", "word/document.xml"), entries.keys)
        val xml = entries.getValue("word/document.xml")
        assertTrue(xml.contains("Отчёт &amp; план"))
        assertTrue(xml.contains("Текст &lt;важный&gt;"))
        assertTrue(xml.contains("<w:rPr><w:b/></w:rPr>"))
        assertFalse(xml.contains("Текст <важный>"))
        assertTrue(entries.getValue("[Content_Types].xml").contains("wordprocessingml.document.main+xml"))
        assertTrue(entries.getValue("_rels/.rels").contains("word/document.xml"))
        entries.values.forEach { content ->
            DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(ByteArrayInputStream(content.toByteArray(Charsets.UTF_8)))
        }
    }

    @Test fun parsesMultilineRequestAndBulletLines() {
        val document = DocxDocumentBuilder.fromRequest("План работ\\nПервый пункт\\n- Второй пункт")
        assertEquals("План работ", document.title)
        assertEquals(listOf("Первый пункт", "• Второй пункт"), document.paragraphs)
    }

    @Test fun singleLineRequestIsKeptAsBodyText() {
        val document = DocxDocumentBuilder.fromRequest("Подготовить отчёт за месяц")
        assertEquals("Документ MobileBot11", document.title)
        assertEquals(listOf("Подготовить отчёт за месяц"), document.paragraphs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyRequest() { DocxDocumentBuilder.fromRequest("  \\n ") }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooManyParagraphs() {
        // One line becomes the title; 201 remaining lines exceed the 200-paragraph limit.
        DocxDocumentBuilder.fromRequest((1..202).joinToString("\\n") { "Строка $it" })
    }
}
