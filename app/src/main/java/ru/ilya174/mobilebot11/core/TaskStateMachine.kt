package ru.ilya174.mobilebot11.core

/**
 * Enforces legal task lifecycle transitions in one place.
 * A completed task must carry a saved artifact; a failed task must explain why.
 */
object TaskStateMachine {
    fun transition(
        task: AgentTask,
        target: TaskStatus,
        error: String? = null,
        artifactUri: String? = null
    ): AgentTask {
        val allowed = when (task.status) {
            TaskStatus.DRAFT -> setOf(TaskStatus.PLANNED, TaskStatus.FAILED)
            TaskStatus.PLANNED -> setOf(TaskStatus.RUNNING, TaskStatus.FAILED)
            TaskStatus.RUNNING -> setOf(TaskStatus.COMPLETED, TaskStatus.FAILED)
            TaskStatus.FAILED -> setOf(TaskStatus.PLANNED)
            TaskStatus.COMPLETED -> emptySet()
        }
        require(target in allowed) {
            "Недопустимый переход задачи: ${task.status.name} -> ${target.name}"
        }
        if (target == TaskStatus.FAILED) {
            require(!error.isNullOrBlank()) { "Для ошибки задачи необходимо указать причину" }
        }
        if (target == TaskStatus.COMPLETED) {
            require(!artifactUri.isNullOrBlank() || !task.artifactUri.isNullOrBlank()) {
                "Нельзя завершить задачу без сохранённого результата"
            }
        }
        return task.copy(
            status = target,
            error = if (target == TaskStatus.FAILED) error!!.take(1000) else null,
            artifactUri = artifactUri ?: task.artifactUri
        )
    }
}
