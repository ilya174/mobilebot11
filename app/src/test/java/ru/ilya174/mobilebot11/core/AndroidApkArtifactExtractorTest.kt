package ru.ilya174.mobilebot11.core

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AndroidApkArtifactExtractorTest {
    @Test
    fun extractsOnlyExpectedApk() {
        val expected = byteArrayOf(1, 2, 3, 4, 5)
        assertArrayEquals(expected, AndroidApkArtifactExtractor.extract(zip("app-debug.apk" to expected)))
    }

    @Test
    fun rejectsUnexpectedFileName() {
        assertThrows(IllegalArgumentException::class.java) {
            AndroidApkArtifactExtractor.extract(zip("other.apk" to byteArrayOf(1)))
        }
    }

    @Test
    fun rejectsAdditionalArchiveEntries() {
        val archive = zip("app-debug.apk" to byteArrayOf(1), "payload.txt" to byteArrayOf(2))
        assertThrows(IllegalArgumentException::class.java) {
            AndroidApkArtifactExtractor.extract(archive)
        }
    }

    @Test
    fun rejectsEmptyApkAndEmptyArchive() {
        assertThrows(IllegalArgumentException::class.java) {
            AndroidApkArtifactExtractor.extract(zip("app-debug.apk" to byteArrayOf()))
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidApkArtifactExtractor.extract(byteArrayOf())
        }
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { stream ->
            entries.forEach { (name, bytes) ->
                stream.putNextEntry(ZipEntry(name))
                stream.write(bytes)
                stream.closeEntry()
            }
        }
        return output.toByteArray()
    }
}
