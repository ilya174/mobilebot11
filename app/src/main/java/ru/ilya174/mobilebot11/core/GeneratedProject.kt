package ru.ilya174.mobilebot11.core

data class ProjectFile(
    val path: String,
    val content: String
)

data class GeneratedProject(
    val name: String,
    val summary: String,
    val files: List<ProjectFile>
)

/**
 * Validates model-produced web projects before they enter the Android workspace.
 * The validator deliberately accepts a small text-only file set and rejects
 * traversal, hidden paths, duplicate names, and oversized responses.
 */
object ProjectValidator {
    const val MAX_FILES = 8
    const val MAX_FILE_BYTES = 64 * 1024
    const val MAX_TOTAL_BYTES = 256 * 1024

    private val allowedExtensions = setOf("html", "css", "js", "json", "md", "txt", "svg")

    fun validate(project: GeneratedProject): GeneratedProject {
        require(project.name.isNotBlank()) { "Модель не указала название проекта" }
        require(project.summary.isNotBlank()) { "Модель не указала описание проекта" }
        require(project.files.isNotEmpty()) { "Проект не содержит файлов" }
        require(project.files.size <= MAX_FILES) { "Слишком много файлов: максимум $MAX_FILES" }

        val normalized = project.files.map { file ->
            val path = file.path.trim()
            validatePath(path)
            val bytes = file.content.toByteArray(Charsets.UTF_8)
            require(bytes.isNotEmpty()) { "Файл $path пустой" }
            require(bytes.size <= MAX_FILE_BYTES) { "Файл $path превышает лимит 64 КБ" }
            ProjectFile(path, file.content)
        }

        require(normalized.map { it.path.lowercase() }.distinct().size == normalized.size) {
            "В проекте обнаружены повторяющиеся пути файлов"
        }
        require(normalized.none { it.path.equals("PROJECT-INFO.txt", ignoreCase = true) }) {
            "Имя PROJECT-INFO.txt зарезервировано для служебного файла архива"
        }
        require(normalized.sumOf { it.content.toByteArray(Charsets.UTF_8).size } <= MAX_TOTAL_BYTES) {
            "Общий размер проекта превышает 256 КБ"
        }
        require(normalized.any { it.path.equals("index.html", ignoreCase = true) }) {
            "В проекте отсутствует обязательный index.html"
        }

        return project.copy(
            name = project.name.trim().take(80),
            summary = project.summary.trim().take(500),
            files = normalized
        )
    }

    private fun validatePath(path: String) {
        require(path.isNotBlank() && path.length <= 120) { "Недопустимая длина пути файла" }
        require(!path.startsWith("/") && !path.contains('\\') && !path.contains('\u0000')) {
            "Абсолютные пути и обратные слеши запрещены"
        }
        val parts = path.split("/")
        require(parts.all { part ->
            part.isNotBlank() && part != "." && part != ".." &&
                !part.startsWith(".") && part.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}"))
        }) { "Недопустимый путь файла: $path" }
        val extension = path.substringAfterLast(".", "").lowercase()
        require(extension in allowedExtensions) { "Тип файла .$extension не разрешён" }
    }
}
