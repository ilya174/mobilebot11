# Протокол задачи и обмена данными агента

## Сущности

### AgentTask
- id: UUID.
- title, description: запрос пользователя.
- status: состояние задачи.
- createdAt, updatedAt: epoch milliseconds.
- planVersion: версия утверждённого плана.
- currentStepId: текущий шаг.
- resultSummary: краткий итог.
- errorCode, errorMessage: безопасная ошибка.
- requiresApproval: ожидается ли подтверждение.

### AgentStep
- id, taskId, order.
- toolId: зарегистрированный инструмент.
- inputJson: валидированный вход без секретов.
- status, attemptCount.
- startedAt, finishedAt.
- outputRef: ссылка на локальный результат, не произвольный код.
- errorCode, errorMessage.

### Artifact
- id, taskId, name, mimeType, sizeBytes, sha256.
- workspacePath и optional remotePath.
- verificationStatus, createdAt.

### Approval
- id, taskId, stepId, actionSummary, target, diffRef.
- decision, createdAt, decidedAt.

## Состояния задачи
DRAFT → PLANNING → PLANNED → WAITING_APPROVAL → QUEUED → RUNNING → VERIFYING → COMPLETED.
Дополнительные состояния: FAILED, CANCELLED, PAUSED, NEEDS_INPUT.
Переходы валидируются централизованно. Завершённая задача не возвращается в RUNNING; повтор создаёт новую попытку или явное событие retry.

## Формат плана
JSON с версией схемы, кратким обоснованием, шагами и требуемыми tool IDs. Каждый шаг содержит вход, ожидаемый тип результата, лимит времени и риск. Неизвестные tool IDs отклоняются. Текст модели не выполняется напрямую.

## Аудит
Событие содержит eventId, taskId, timestamp, eventType, actor, resource, outcome и redactedDetails. Секреты, Authorization headers и приватное содержимое файлов в журнал не включаются.

## Идемпотентность
Каждый внешний write-step получает idempotency key, где это поддерживается. Если результат неизвестен после timeout, сначала читается состояние удалённого ресурса; слепой повтор записи запрещён.
