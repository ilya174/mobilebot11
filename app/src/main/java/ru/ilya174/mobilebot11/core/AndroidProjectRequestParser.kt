package ru.ilya174.mobilebot11.core

/**
 * Recognizes only explicit Android-project requests. A generic "make an APK"
 * request is deliberately not routed here because this starter is not a
 * general-purpose APK compiler.
 */
object AndroidProjectRequestParser {
    private val androidTerms = listOf("android", "андроид")
    private val projectTerms = listOf("проект", "прилож", "каркас", "шаблон", "apk", "project", "app", "scaffold", "template")

    fun isAndroidProjectRequest(description: String): Boolean {
        val normalized = description.lowercase()
        return androidTerms.any { term -> normalized.contains(term) } &&
            projectTerms.any { term -> normalized.contains(term) }
    }

    fun createSpec(description: String): AndroidProjectSpec {
        require(isAndroidProjectRequest(description)) {
            "Для этого генератора укажи, что нужен именно Android-проект или Android-приложение"
        }
        val safeDescription = description
            .map { if (it.isISOControl()) ' ' else it }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(160)
            .ifBlank { "Стартовый Android-проект MobileBot11" }

        return AndroidProjectSpec(
            projectName = "MobileBot11 Starter",
            packageName = "ru.ilya174.generated.starter",
            appLabel = "Моё приложение",
            description = safeDescription
        ).let(AndroidProjectSpecValidator::validate)
    }
}
