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
    fun createsValidatedFixedTemplateMetadata() {
        val spec = AndroidProjectRequestParser.createSpec("Создай Android-приложение для заметок")
        assertEquals("MobileBot11 Starter", spec.projectName)
        assertEquals("ru.ilya174.generated.starter", spec.packageName)
        assertEquals("Создай Android-приложение для заметок", spec.description)
        assertEquals("notes", spec.templateId)
        assertEquals("Заметки", spec.appLabel)
        assertEquals(spec, AndroidProjectSpecValidator.validate(spec))
    }

    @Test
    fun sanitizesControlCharactersAndBoundsDescription() {
        val input = "Android-проект " + "x".repeat(220) + "\n\u0000"
        val spec = AndroidProjectRequestParser.createSpec(input)
        assertTrue(spec.description.length <= 160)
        assertTrue(spec.description.none { it.isISOControl() })
    }
}
    @Test
    fun recognizesConciseAndroidTemplateRequests() {
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Android счётчик"))
        assertTrue(AndroidProjectRequestParser.isAndroidProjectRequest("Android заметки"))
    }

