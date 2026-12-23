package ru.ilya174.mobilebot11.core

import android.content.Context

data class AndroidProjectTaskResult(
    val artifactUri: String,
    val projectName: String,
    val fileCount: Int
)

/**
 * Generates and archives only the trusted fixed Android starter template.
 * User text is metadata; it is never interpreted as build logic or source code.
 */
class AndroidProjectTaskRunner(context: Context) {
    private val archiveWriter = AndroidProjectArchiveWriter(context.applicationContext)

    fun generate(description: String): AndroidProjectTaskResult {
        val spec = AndroidProjectRequestParser.createSpec(description)
        val project = AndroidProjectTemplateGenerator.generate(spec)
        val uri = archiveWriter.createArchive(project)
        return AndroidProjectTaskResult(
            artifactUri = uri,
            projectName = project.name,
            fileCount = project.files.size
        )
    }
}
