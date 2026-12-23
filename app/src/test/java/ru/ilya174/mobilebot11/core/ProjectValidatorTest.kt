package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ProjectValidatorTest {
    private fun validProject() = GeneratedProject(
        name = "Demo",
        summary = "A small web app",
        files = listOf(
            ProjectFile("index.html", "<!doctype html><html><body>Hello</body></html>"),
            ProjectFile("styles.css", "body { font-family: sans-serif; }"),
            ProjectFile("app.js", "document.title = 'Demo';")
        )
    )

    @Test
    fun acceptsSmallWebProject() {
        val result = ProjectValidator.validate(validProject())
        assertEquals(3, result.files.size)
        assertEquals("index.html", result.files.first().path)
    }

    @Test
    fun rejectsPathTraversal() {
        val project = validProject().copy(
            files = validProject().files + ProjectFile("../outside.txt", "bad")
        )
        assertThrows(IllegalArgumentException::class.java) {
            ProjectValidator.validate(project)
        }
    }

    @Test
    fun rejectsHiddenFiles() {
        val project = validProject().copy(
            files = validProject().files + ProjectFile(".env", "SECRET=value")
        )
        assertThrows(IllegalArgumentException::class.java) {
            ProjectValidator.validate(project)
        }
    }

    @Test
    fun rejectsDuplicatePathsIgnoringCase() {
        val project = validProject().copy(
            files = validProject().files + ProjectFile("INDEX.HTML", "duplicate")
        )
        assertThrows(IllegalArgumentException::class.java) {
            ProjectValidator.validate(project)
        }
    }

    @Test
    fun rejectsReservedArchiveMetadataName() {
        val project = validProject().copy(
            files = validProject().files + ProjectFile("PROJECT-INFO.txt", "collision")
        )
        assertThrows(IllegalArgumentException::class.java) {
            ProjectValidator.validate(project)
        }
    }

    @Test
    fun requiresIndexHtml() {
        val project = validProject().copy(
            files = listOf(ProjectFile("readme.md", "No entry page"))
        )
        assertThrows(IllegalArgumentException::class.java) {
            ProjectValidator.validate(project)
        }
    }

    @Test
    fun rejectsOversizedFile() {
        val project = validProject().copy(
            files = listOf(
                ProjectFile("index.html", "x".repeat(ProjectValidator.MAX_FILE_BYTES + 1))
            )
        )
        assertThrows(IllegalArgumentException::class.java) {
            ProjectValidator.validate(project)
        }
    }
}
