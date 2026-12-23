package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class XlsxDocumentBuilderTest {
    @Test fun createsValidWorkbookWithEscapedInlineStrings() {
        val bytes = XlsxDocumentBuilder.build(
            XlsxDocument("Расходы & план", listOf("Товар", "Цена"), listOf(listOf("Кофе ☕ <арабика>", "=1+1")))
        )
        val entries = readEntries(bytes)
        assertEquals(
            setOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels",
                "xl/worksheets/sheet1.xml"
            ),
            entries.keys
        )
        val sheet = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("Кофе ☕ &lt;арабика&gt;"))
        assertTrue(sheet.contains("Расходы")) // title is used by request parsing; workbook data remains safe inline text
        assertTrue(sheet.contains("r=\"B2\" t=\"inlineStr\""))
        assertTrue(sheet.contains("B3"))
        assertTrue(sheet.contains("=1+1"))
        assertFalse(sheet.contains("<f>"))
        entries.values.forEach { xml ->
            DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        }
    }

    @Test fun parsesDelimitedTableWithHeaderAndRows() {
        val document = XlsxDocumentBuilder.fromRequest(
            "План закупок\nНаименование;Количество;Цена\nБолты;10;25\nГайки;20;15"
        )
        assertEquals("План закупок", document.title)
        assertEquals(listOf("Наименование", "Количество", "Цена"), document.headers)
        assertEquals(listOf(listOf("Болты", "10", "25"), listOf("Гайки", "20", "15")), document.rows)
        val sheet = readEntries(XlsxDocumentBuilder.build(document)).getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet.contains("C4"))
        assertTrue(sheet.contains("Болты"))
    }

    @Test fun convertsPlainLinesIntoNumberedRows() {
        val document = XlsxDocumentBuilder.fromRequest("Список покупок\nМолоко\nХлеб")
        assertEquals(listOf("№", "Пункт"), document.headers)
        assertEquals(listOf(listOf("1", "Молоко"), listOf("2", "Хлеб")), document.rows)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRowsWithMoreCellsThanHeader() {
        XlsxDocumentBuilder.fromRequest("Таблица\nИмя;Количество\nБолты;10;лишнее")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyRequest() {
        XlsxDocumentBuilder.fromRequest("  \n ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooManyRows() {
        XlsxDocumentBuilder.fromRequest("Заголовок\n" + (1..502).joinToString("\n") { "Строка $it" })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooManyColumns() {
        val row = (1..21).joinToString(";") { "Колонка $it" }
        XlsxDocumentBuilder.fromRequest("Таблица\n$row")
    }

    private fun readEntries(bytes: ByteArray): Map<String, String> {
        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        return entries
    }
}
