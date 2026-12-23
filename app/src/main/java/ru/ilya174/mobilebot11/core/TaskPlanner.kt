package ru.ilya174.mobilebot11.core

/** Local deterministic planner. It proposes steps but does not execute them. */
class TaskPlanner {
    fun createPlan(description: String): List<String> {
        val text = description.trim().lowercase()
        return when {
            text.contains("html") || text.contains("сайт") || text.contains("страниц") ->
                listOf("Уточнить назначение и содержимое страницы", "Подготовить HTML, CSS и ресурсы", "Проверить структуру и работу страницы", "Сохранить файлы в проект")
            text.contains("apk") || text.contains("приложен") ->
                listOf("Определить функции и экраны приложения", "Подготовить структуру Android-проекта", "Реализовать функции и обработку ошибок", "Собрать APK и проверить результат")
            text.contains("документ") || text.contains("word") || text.contains("docx") ->
                listOf("Определить структуру и содержание документа", "Подготовить текст и оформление", "Проверить документ и сохранить файл")
            else ->
                listOf("Разобрать задачу и определить ожидаемый результат", "Составить последовательность действий", "Выполнить работу доступными инструментами", "Проверить и сохранить результат")
        }
    }
}
