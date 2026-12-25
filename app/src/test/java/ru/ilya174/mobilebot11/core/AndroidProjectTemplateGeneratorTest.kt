package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class AndroidProjectTemplateGeneratorTest {
    private val validSpec = AndroidProjectSpec(
        projectName = "Weather Helper",
        packageName = "ru.example.weatherhelper",
        appLabel = "Погода",
        description = "Прогноз погоды на сегодня"
    )

    @Test
    fun generatesCompleteDeterministicAndroidProject() {
        val project = AndroidProjectTemplateGenerator.generate(validSpec)

        assertEquals("ru.example.weatherhelper", project.packageName)
        assertEquals(8, project.files.size)
        assertTrue(project.files.any { it.path == "app/src/main/AndroidManifest.xml" })
        assertTrue(project.files.any { it.path.endsWith("/ru/example/weatherhelper/MainActivity.kt") })
        assertTrue(project.files.any { it.path == "app/build.gradle.kts" })
        assertTrue(project.files.all { it.content.isNotBlank() })
    }

    @Test
    fun escapesUserTextBeforeWritingXml() {
        val project = AndroidProjectTemplateGenerator.generate(
            validSpec.copy(appLabel = "A & B <Test>", description = "Use <safe> & sound")
        )
        val strings = project.files.single { it.path.endsWith("strings.xml") }.content

        assertTrue(strings.contains("A &amp; B &lt;Test&gt;"))
        assertTrue(strings.contains("Use &lt;safe&gt; &amp; sound"))
        assertFalse(strings.contains("<string name=\"app_name\">A & B"))
    }

    @Test
    fun rejectsInvalidPackageName() {
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectTemplateGenerator.generate(validSpec.copy(packageName = "ru.example..bad"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectTemplateGenerator.generate(validSpec.copy(packageName = "ru.example../bad"))
        }
    }

    @Test
    fun rejectsUnsafeProjectNameAndOversizedMetadata() {
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectTemplateGenerator.generate(validSpec.copy(projectName = "../escape"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectTemplateGenerator.generate(validSpec.copy(description = "x".repeat(161)))
        }
    }

    @Test
    fun userTextNeverBecomesExecutableKotlinOrGradleCode() {
        val hostile = validSpec.copy(
            appLabel = "Demo",
            description = "${'$'}{Runtime.getRuntime().exec(\"id\")}"
        )
        val project = AndroidProjectTemplateGenerator.generate(hostile)
        val activity = project.files.single { it.path.endsWith("MainActivity.kt") }.content
        val gradle = project.files.single { it.path == "app/build.gradle.kts" }.content

        assertFalse(activity.contains("Runtime.getRuntime"))
        assertFalse(gradle.contains("Runtime.getRuntime"))
        assertTrue(project.files.single { it.path.endsWith("strings.xml") }.content.contains("Runtime.getRuntime"))
    }
    @Test
    fun counterTemplateContainsIncrementResetAndStateRestoration() {
        val project = AndroidProjectTemplateGenerator.generate(validSpec.copy(templateId = "counter"))
        val activity = project.files.single { it.path.endsWith("MainActivity.kt") }.content
        assertTrue(activity.contains("Добавить"))
        assertTrue(activity.contains("Сбросить"))
        assertTrue(activity.contains("onSaveInstanceState"))
    }

    @Test
    fun notesTemplatePersistsTextLocally() {
        val project = AndroidProjectTemplateGenerator.generate(validSpec.copy(templateId = "notes"))
        val activity = project.files.single { it.path.endsWith("MainActivity.kt") }.content
        assertTrue(activity.contains("getSharedPreferences"))
        assertTrue(activity.contains("putString"))
    }

    @Test
    fun todoTemplateAddsItemsToTheList() {
        val project = AndroidProjectTemplateGenerator.generate(validSpec.copy(templateId = "todo"))
        val activity = project.files.single { it.path.endsWith("MainActivity.kt") }.content
        assertTrue(activity.contains("Добавить задачу"))
        assertTrue(activity.contains("items.addView"))
        assertTrue(activity.contains("putStringSet"))
    }


    @Test
    fun inventoryTemplatePersistsStockAndSupportsQuantityChanges() {
        val project = AndroidProjectTemplateGenerator.generate(validSpec.copy(templateId = "inventory"))
        val activity = project.files.single { it.path.endsWith("MainActivity.kt") }.content

        assertTrue(activity.contains("getSharedPreferences(\"inventory\""))
        assertTrue(activity.contains("JSONArray"))
        assertTrue(activity.contains("JSONObject"))
        assertTrue(activity.contains("Добавить товар"))
        assertTrue(activity.contains("Уменьшить количество"))
        assertTrue(activity.contains("Увеличить количество"))
        assertTrue(activity.contains("99999"))
        assertTrue(activity.contains("saveItems()"))
    }

    @Test
    fun inventoryTemplatePreservesCorruptDataAndClearsValidationErrors() {
        val project = AndroidProjectTemplateGenerator.generate(validSpec.copy(templateId = "inventory"))
        val activity = project.files.single { it.path.endsWith("MainActivity.kt") }.content

        assertTrue(activity.contains("nameInput.error = null"))
        assertTrue(activity.contains("quantityInput.error = null"))
        assertTrue(activity.contains("saveItems()\\n                                loadError = false"))
        assertTrue(activity.contains("items_corrupt_backup"))
        assertTrue(activity.contains("Исходная запись сохранена в резервной копии"))
        assertFalse(activity.contains("putString(\"items\", \"[]\")"))
    }

    @Test
    fun rejectsUnknownTemplateId() {
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectTemplateGenerator.generate(validSpec.copy(templateId = "arbitrary-code"))
        }
    }

    @Test
    fun calculatorTemplateSupportsFourOperationsAndDivisionGuard() {
        val project = AndroidProjectTemplateGenerator.generate(validSpec.copy(templateId = "calculator"))
        val activity = project.files.single { it.path.endsWith("MainActivity.kt") }.content
        assertTrue(activity.contains("toDoubleOrNull"))
        assertTrue(activity.contains("На ноль делить нельзя"))
        assertTrue(activity.contains("÷"))
    }

}
