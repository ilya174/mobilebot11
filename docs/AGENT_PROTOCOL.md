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
- status, riskLevel (R0–R3), attemptCount.
- timeoutMs: предел выполнения одного шага; начальное значение 120000.
- idempotencyKey: уникальный ключ внешней операции; обязателен для write-step, если удалённый API поддерживает ключи идемпотентности.
- startedAt, finishedAt.
- outputRef: ссылка на локальный результат, не произвольный код.
- errorCode, errorMessage.

### Artifact
- id, taskId, name, mimeType, sizeBytes, sha256.
- workspacePath и optional remotePath.
- verificationStatus, createdAt.

### Approval
- id, taskId, stepId, actionSummary, target, diffRef.
- contentSha256: SHA-256 точных байтов утверждённого diff/содержимого.
- baseCommitSha: базовый commit целевого репозитория; обязателен для GitHub write approval.
- planVersion: версия плана, для которой выдано подтверждение.
- expiresAt, consumedAt: срок действия и время однократного использования.
- decision, createdAt, decidedAt.

Подтверждение действительно только при совпадении contentSha256, baseCommitSha и planVersion с текущей операцией, до expiresAt. Изменение содержимого, базы или плана аннулирует подтверждение. Потребление выполняется атомарно: consumedAt устанавливается до внешней записи; повторное использование запрещено.

## Состояния задачи

| Из | В | Условие |
|---|---|---|
| DRAFT | PLANNING, CANCELLED | Запрос принят либо отменён |
| PLANNING | PLANNED, NEEDS_INPUT, FAILED, CANCELLED | План валиден, нужны данные или произошла ошибка |
| PLANNED | QUEUED, WAITING_APPROVAL, CANCELLED | Только автоматические разрешённые шаги — QUEUED; иначе ожидание подтверждения |
| WAITING_APPROVAL | QUEUED, PLANNED, CANCELLED | Подтверждение прошло проверку — QUEUED; отклонено/истекло — PLANNED или CANCELLED |
| QUEUED | RUNNING, PAUSED, CANCELLED | Исполнитель получил задачу либо задача остановлена |
| RUNNING | VERIFYING, NEEDS_INPUT, PAUSED, FAILED, CANCELLED | Шаги завершены или выполнение остановлено |
| VERIFYING | COMPLETED, WAITING_APPROVAL, QUEUED, NEEDS_INPUT, FAILED, CANCELLED | Локальный результат прошёл проверку — COMPLETED; diff требует approval — WAITING_APPROVAL; разрешённое продолжение — QUEUED |
| PAUSED | QUEUED, CANCELLED, FAILED | Возобновление, отмена или невозможность восстановления |
| NEEDS_INPUT | PLANNING, QUEUED, CANCELLED | Данные получены; продолжение допускается только после повторной валидации |
| FAILED | QUEUED, CANCELLED | Явный retry создаёт новую попытку; завершённые неидемпотентные операции не повторяются вслепую |
| COMPLETED | — | Терминальное состояние |
| CANCELLED | — | Терминальное состояние |

Переходы валидируются централизованно. Любая неуказанная пара запрещена. Для безопасных локальных действий подтверждение не требуется: PLANNED → QUEUED → RUNNING → VERIFYING → COMPLETED. Для внешней записи после подготовки diff используется VERIFYING → WAITING_APPROVAL → QUEUED. Повтор после FAILED — новая попытка с отдельным номером; завершённая задача не переводится обратно в RUNNING. Отмена/пауза проверяются на границах шагов; уже начатую внешнюю запись нельзя считать отменённой без сверки удалённого состояния.

## Формат плана
JSON с версией схемы, кратким обоснованием, шагами и требуемыми tool IDs. Каждый шаг содержит вход, ожидаемый тип результата, лимит времени и риск. Неизвестные tool IDs отклоняются. Текст модели не выполняется напрямую.

## Аудит
Событие содержит eventId, taskId, timestamp, eventType, actor, resource, outcome и redactedDetails. Секреты, Authorization headers и приватное содержимое файлов в журнал не включаются.

## Идемпотентность
Каждый внешний write-step получает idempotencyKey, где это поддерживается. attemptCount — число фактических запусков шага в рамках одной попытки задачи; новая попытка создаёт отдельное поколение выполнения и не стирает аудит предыдущих запусков. Если результат неизвестен после timeout, сначала читается состояние удалённого ресурса; слепой повтор записи запрещён.
