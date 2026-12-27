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
- contentSha256: обязательный SHA-256 точного содержимого/изменения, которое пользователь видел и подтверждал.
- commitSha: обязательный полный commit SHA целевой базы/состояния, относительно которого рассчитано подтверждаемое изменение.
- planVersion: обязательная версия TaskPlan, для которой выдано подтверждение.
- decision, createdAt, decidedAt, expiresAt, consumedAt.
- Approval одноразовый и атомарно потребляется. Повторное использование запрещено.

## Состояния задачи
DRAFT → PLANNING → PLANNED → WAITING_APPROVAL → QUEUED → RUNNING → VERIFYING → COMPLETED.
Дополнительные состояния: FAILED, CANCELLED, PAUSED, NEEDS_INPUT.

Из VERIFYING разрешён переход обратно в WAITING_APPROVAL, если проверка обнаружила изменение содержимого, цели, commit или плана, которое требует нового решения владельца. После подтверждения WAITING_APPROVAL → QUEUED разрешён только при точном совпадении всех привязок Approval с проверяемым действием. Если хотя бы одна привязка изменилась, Approval считается недействительным: задача возвращается в PLANNING/PLANNED и запрашивает новое подтверждение. Переходы валидируются централизованно. Завершённая задача не возвращается в RUNNING; повтор создаёт новую попытку или явное событие retry.

### Переход VERIFYING → WAITING_APPROVAL
- Проверка не должна автоматически одобрять найденные изменения.
- В VERIFYING агент вычисляет SHA-256 фактического содержимого/изменения, фиксирует целевой commit SHA и текущую версию плана.
- Если действие требует решения владельца, задача переходит в WAITING_APPROVAL и создаёт запрос Approval, привязанный к этим трём значениям.
- Подтверждение разрешает только действие с тем же хешем содержимого, тем же commit SHA и той же версией плана. Любое отличие требует нового Approval.
- После успешного применения действия задача возвращается в VERIFYING; только успешная повторная проверка допускает COMPLETED.

## Формат плана
JSON с версией схемы, кратким обоснованием, шагами и требуемыми tool IDs. Каждый шаг содержит вход, ожидаемый тип результата, лимит времени, риск и idempotency key. Неизвестные tool IDs отклоняются. Текст модели не выполняется напрямую.

### Реализованный контракт TaskPlan v1 (изолированный)
- `schemaVersion` фиксирован на `1`; `taskId` должен совпадать с задачей-владельцем.
- Каждый `AgentStepV1` содержит `stepId`, `toolId`, input map, `riskLevel`, `timeoutMs`, `idempotencyKey` и `maxAttempts`.
- Валидатор ограничивает план 20 шагами, timeout 120000 мс, число запусков шага 3 и размер сырого ответа модели 262144 байта.
- Tool Registry хранит input contract, timeout/output limits, idempotency, branch prefixes и конкретный handler. Сейчас input — карта строковых значений с allowlist имён; типизированные поля и output schema остаются следующим шагом.
- Policy Engine разрешает R0/R1 только при наличии handler; R2 требует отдельного approval и разрешённой рабочей ветки; R3 отклоняется.
- `TaskPlanJsonDecoder` реализован как строгая граница JSON, но пока не подключён к LocalLlamaGateway/TaskExecutionWorker.
- Production handlers и durable Approval store отсутствуют. Этот раздел описывает контракт, а не полностью включённый runtime.

## Аудит
Событие содержит eventId, taskId, timestamp, eventType, actor, resource, outcome и redactedDetails. Секреты, Authorization headers и приватное содержимое файлов в журнал не включаются.

## Идемпотентность
Каждый внешний write-step получает idempotency key, где это поддерживается. Если результат неизвестен после timeout, сначала читается состояние удалённого ресурса; слепой повтор записи запрещён.
