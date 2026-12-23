package ru.ilya174.mobilebot11.core

data class AgentTask(
    val id: String,
    val description: String,
    val status: TaskStatus,
    val createdAt: Long,
    val steps: List<String> = emptyList(),
    val error: String? = null,
    val artifactUri: String? = null
)

enum class TaskStatus(val title: String) {
    DRAFT("Черновик"),
    PLANNED("План готов"),
    RUNNING("Выполняется"),
    COMPLETED("Завершена"),
    FAILED("Ошибка")
}
