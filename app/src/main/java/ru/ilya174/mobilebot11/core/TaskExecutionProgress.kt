package ru.ilya174.mobilebot11.core

enum class ExecutionStepStatus(val title: String) {
    PENDING("Ожидает"),
    RUNNING("Выполняется"),
    COMPLETED("Готово"),
    FAILED("Ошибка")
}

data class ExecutionStepProgress(
    val title: String,
    val status: ExecutionStepStatus,
    val updatedAt: Long = 0L,
    val error: String? = null
)

/**
 * Two durable checkpoints for every generated artifact:
 * creation and independent verification of the saved file.
 */
object TaskExecutionProgress {
    fun initial(now: Long = 0L): List<ExecutionStepProgress> = listOf(
        ExecutionStepProgress("Создание результата", ExecutionStepStatus.PENDING, now),
        ExecutionStepProgress("Проверка сохранённого файла", ExecutionStepStatus.PENDING, now)
    )

    fun start(
        steps: List<ExecutionStepProgress>,
        index: Int,
        now: Long
    ): List<ExecutionStepProgress> {
        require(index in steps.indices) { "Неизвестный шаг выполнения" }
        require(steps[index].status == ExecutionStepStatus.PENDING) {
            "Шаг уже запускался; перед повтором необходимо сбросить контрольные точки"
        }
        require(steps.take(index).all { it.status == ExecutionStepStatus.COMPLETED }) {
            "Нельзя начать шаг до завершения предыдущего"
        }
        require(steps.drop(index + 1).none { it.status == ExecutionStepStatus.RUNNING }) {
            "Другой шаг уже выполняется"
        }
        return steps.mapIndexed { current, step ->
            if (current == index) step.copy(status = ExecutionStepStatus.RUNNING, updatedAt = now, error = null)
            else step
        }
    }

    fun complete(
        steps: List<ExecutionStepProgress>,
        index: Int,
        now: Long
    ): List<ExecutionStepProgress> {
        require(index in steps.indices) { "Неизвестный шаг выполнения" }
        require(steps[index].status == ExecutionStepStatus.RUNNING) {
            "Завершить можно только выполняющийся шаг"
        }
        return steps.mapIndexed { current, step ->
            if (current == index) step.copy(status = ExecutionStepStatus.COMPLETED, updatedAt = now, error = null)
            else step
        }
    }

    fun fail(
        steps: List<ExecutionStepProgress>,
        index: Int,
        message: String,
        now: Long
    ): List<ExecutionStepProgress> {
        require(index in steps.indices) { "Неизвестный шаг выполнения" }
        require(steps[index].status == ExecutionStepStatus.RUNNING) {
            "Ошибка может быть назначена только выполняющемуся шагу"
        }
        require(message.isNotBlank()) { "Для ошибки необходимо указать причину" }
        return steps.mapIndexed { current, step ->
            if (current == index) step.copy(
                status = ExecutionStepStatus.FAILED,
                updatedAt = now,
                error = message.take(500)
            ) else step
        }
    }

    /**
     * Resume after an artifact URI was durably saved but verification was interrupted.
     * The creation checkpoint is reused; only independent file verification is repeated.
     */
    fun resumeVerification(
        steps: List<ExecutionStepProgress>,
        now: Long
    ): List<ExecutionStepProgress> {
        val reset = resetForRetry(steps, now)
        val creating = start(reset, 0, now)
        val created = complete(creating, 0, now)
        return start(created, 1, now)
    }

    fun recover(steps: List<ExecutionStepProgress>, now: Long): List<ExecutionStepProgress> =
        steps.map { step ->
            if (step.status == ExecutionStepStatus.RUNNING) step.copy(
                status = ExecutionStepStatus.FAILED,
                updatedAt = now,
                error = "Шаг прерван закрытием приложения или перезапуском устройства."
            ) else step
        }

    fun resetForRetry(steps: List<ExecutionStepProgress>, now: Long): List<ExecutionStepProgress> =
        steps.map { it.copy(status = ExecutionStepStatus.PENDING, updatedAt = now, error = null) }
}
