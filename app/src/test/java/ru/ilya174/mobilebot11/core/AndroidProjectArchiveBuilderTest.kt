package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class AndroidProjectArchiveBuilderTest {
    private val project = AndroidProjectTemplateGenerator.generate(
        AndroidProjectSpec(
            projectName = "Starter App",
            packageName = "ru.example.starter",
            appLabel = "Старт",
            description = "Пример приложения"
        )
    )

    @Test
    fun createsReadableZipWithAllTemplateFiles() {
        val archive = AndroidProjectArchiveBuilder.build(project)
        val entries = AndroidProjectArchiveBuilder.inspect(archive)

        assertEquals(project.files.size + 1, entries.size)
        assertTrue(entries.contains("settings.gradle.kts"))
        assertTrue(entries.contains("app/src/main/AndroidManifest.xml"))
        assertTrue(entries.contains("MOBILEBOT11-PROJECT.txt"))
    }

    @Test
    fun zipContainsExactUtf8FileContents() {
        val archive = AndroidProjectArchiveBuilder.build(project)
        val contents = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                contents[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }

        project.files.forEach { file ->
            assertEquals(file.content, contents[file.path])
        }
    }

    @Test
    fun rejectsTraversalAndAbsolutePathsBeforePackaging() {
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectArchiveBuilder.build(project.copy(
                files = project.files + AndroidProjectFile("../outside.txt", "bad")
            ))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectArchiveBuilder.build(project.copy(
                files = project.files + AndroidProjectFile("/root.txt", "bad")
            ))
        }
    }

    @Test
    fun inspectRejectsCorruptAndEmptyArchives() {
        assertThrows(IllegalArgumentException::class.java) {
            AndroidProjectArchiveBuilder.inspect(byteArrayOf())
        }
        assertThrows(Exception::class.java) {
            AndroidProjectArchiveBuilder.inspect("not a zip".toByteArray())
        }
    }
}
