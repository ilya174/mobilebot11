package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidProjectRequestParserTest {
    @Test
    fun recognizesExplicitRussianAndroidProjectRequest() {
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Создай Android-приложение"))
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Нужен каркас проекта для Андроид"))
    }

    @Test
    fun recognizesExplicitEnglishAndroidProjectRequest() {
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Create an Android starter project"))
    }

    @Test
    fun doesNotCaptureGenericApkOrWebRequests() {
        assertFalse(AndroidProjectRequestParser.isAndroidProjectRequest("Создай APK"))
        assertFalse(AndroidProjectRequestParser.isAndroidProjectRequest("Создай сайт для магазина"))
        assertFalse(AndroidProjectRequestParser.isAndroidProjectRequest("Нужен проект на Python"))
    }

    @Test
    fun createsValidatedNotesTemplateMetadata() {
        val spec = AndroidProjectRequestParser.createSpec("Создай Android-приложение для заметок")
        assertEquals("MobileBot11 Starter", spec.projectName)
        assertEquals("ru.ilya174.generated.starter", spec.packageName)
        assertEquals("Создай Android-приложение для заметок", spec.description)
        assertEquals("notes", spec.templateId)
        assertEquals("Заметки", spec.appLabel)
        assertEquals(spec, AndroidProjectSpecValidator.validate(spec))
    }

    @Test
    fun selectsCounterTemplate() {
        val spec = AndroidProjectRequestParser.createSpec("Создай Android-приложение счётчик")
        assertEquals("counter", spec.templateId)
        assertEquals("Счётчик", spec.appLabel)
    }

    @Test
    fun selectsTaskListTemplate() {
        val spec = AndroidProjectRequestParser.createSpec("Создай Android-приложение список задач")
        assertEquals("todo", spec.templateId)
        assertEquals("Список задач", spec.appLabel)
    }


    @Test
    fun selectsInventoryTemplateForRussianAndEnglishRequests() {
        val russian = AndroidProjectRequestParser.createSpec("Создай Android-приложение для учёта товаров на складе")
        assertEquals("inventory", russian.templateId)
        assertEquals("Складской учёт", russian.appLabel)

        val english = AndroidProjectRequestParser.createSpec("Create Android inventory app")
        assertEquals("inventory", english.templateId)
    }

    @Test
    fun usesStarterForUnmatchedAndroidRequests() {
        val spec = AndroidProjectRequestParser.createSpec("Создай Android-приложение для чтения")
        assertEquals("starter", spec.templateId)
    }

    @Test
    fun recognizesConciseAndroidTemplateRequests() {
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Android счётчик"))
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Android заметки"))
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Android учёт"))
        assertEquals("inventory", AndroidProjectRequestParser.createSpec("Android учёт").templateId)
    }

    @Test
    fun sanitizesControlCharactersAndBoundsDescription() {
        val input = "Android-проект " + "x".repeat(220) + "\n\u0000"
        val spec = AndroidProjectRequestParser.createSpec(input)
        assertTrue(spec.description.length <= 160)
        assertTrue(spec.description.none { it.isISOControl() })
    }
    @Test
    fun selectsCalculatorTemplate() {
        val spec = AndroidProjectRequestParser.createSpec("Создай Android-приложение калькулятор")
        assertEquals("calculator", spec.templateId)
        assertEquals("Калькулятор", spec.appLabel)
    }

}
