package ru.ilya174.mobilebot11.core

/**
 * Recognizes only explicit Android-project requests. A generic "make an APK"
 * request is deliberately not routed here because this starter is not a
 * general-purpose APK compiler.
 */
object AndroidProjectRequestParser {
    private val androidTerms = listOf("android", "андроид")
    private val projectTerms = listOf("проект", "прилож", "каркас", "шаблон", "apk", "project", "app", "scaffold", "template", "счетчик", "счётчик", "замет", "список задач", "список дел", "задачник", "counter", "notes", "todo", "калькулятор", "calculator", "склад", "учет", "инвентар", "товар", "остатк", "inventory", "stock")

    fun isAndroidProjectRequest(description: String): Boolean {
        val normalized = description.lowercase().replace('ё', 'е')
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

        val normalized = safeDescription.lowercase().replace('ё', 'е')
        val templateId = when {
            listOf("склад", "учет", "инвентар", "товар", "остатк", "inventory", "stock").any { it in normalized } -> "inventory"
            "счетчик" in normalized || "counter" in normalized -> "counter"
            "замет" in normalized || "notes" in normalized -> "notes"
            "список задач" in normalized || "список дел" in normalized ||
                "todo" in normalized || "задачник" in normalized -> "todo"
            "калькулятор" in normalized || "calculator" in normalized -> "calculator"
            else -> "starter"
        }
        val appLabel = when (templateId) {
            "counter" -> "Счётчик"
            "notes" -> "Заметки"
            "todo" -> "Список задач"
            "calculator" -> "Калькулятор"
            "inventory" -> "Складской учёт"
            else -> "Моё приложение"
        }

        return AndroidProjectSpec(
            projectName = "MobileBot11 Starter",
            packageName = "ru.ilya174.generated.starter",
            appLabel = appLabel,
            description = safeDescription,
            templateId = templateId
        ).let(AndroidProjectSpecValidator::validate)
    }
}
