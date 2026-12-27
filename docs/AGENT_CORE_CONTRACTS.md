# Контракты ядра агента

## Назначение

Пакет `app/.../agent/` содержит первый изолированный слой типизированного плана, реестра инструментов и проверки политики. Это основа для последующего подключения planner/dispatcher, а не самостоятельный исполнитель.

## TaskPlan v1

- `TaskPlanV1` содержит версию схемы, task ID, время создания и список шагов.
- `AgentStepV1` содержит step ID, tool ID, входные данные, risk level, timeout, idempotency key и лимит попыток.
- `TaskPlanValidator` отклоняет неизвестную версию, чужой task ID, пустой/слишком большой план, повторяющиеся ID/ключи, неизвестный tool, несовпадение уровня риска, неизвестные входные поля, чрезмерный timeout и небезопасные повторы.
- Исходные лимиты: 256 KiB на сырой ответ модели, 5 MiB на выходной файл, 20 шагов, 3 запуска шага суммарно и 120 секунд timeout.
- `TaskPlanJsonDecoder` проверяет строгий JSON синтаксис (включая duplicate keys, trailing commas, comments, single quotes и trailing data), allowlist полей/типов и размер сырого ответа.
- `StructuredTaskPlanner` передаёт модельному completion только текстовый prompt, затем обязательно вызывает decoder/validator и возвращает только валидный `TaskPlanV1`.
- `LocalLlamaGateway.createStructuredPlan` подключает llama.cpp к этому пути; это отдельный метод, legacy free-text path пока сохранён для существующего UI.
- JVM unit tests исполняют strict syntax, task binding, unknown tool, risk downgrade, metadata binding и no-handler cases.

## Tool Registry

- `ToolSpec` задаёт ID, риск, обязательные/необязательные поля, timeout, максимальный размер результата, идемпотентность и допустимые префиксы веток.
- Дублирующиеся ID, некорректные схемы и лимиты отклоняются при создании реестра; `isOutputSizeAllowed` проверяет размер результата относительно лимита инструмента. Dispatcher ещё должен вызывать эту проверку перед сохранением артефакта.
- Реестр хранит `ToolRegistration`: спецификацию и необязательный конкретный handler.
- Одна спецификация без handler считается неисполняемой и блокируется политикой; handler должен быть передан приложением явно.

Текущий input contract — карта строковых значений с allowlist обязательных и необязательных имён. Типы значений, enum/range constraints и отдельная output schema пока не реализованы; dispatcher должен добавить их до подключения реальных инструментов.

## Policy Engine

- Неизвестный tool, отсутствующий handler, несовпадение риска, неверная схема входа и чрезмерный timeout отклоняются.
- R0/R1 могут быть разрешены только для регистрации с конкретным handler.
- R2 возвращает `RequiresApproval` только для безопасного имени ветки с разрешённым префиксом; это не означает, что публикация уже выполнена.
- R3 остаётся заблокированным, пока нет проверяемого механизма отдельного подтверждения.
- Прямая запись в `main` и default branch не допускается.

## Текущее ограничение

`LocalLlamaGateway.createStructuredPlan` уже вызывает `StructuredTaskPlanner` и строгий decoder, но этот путь ещё не подключён к `MainActivity`/`TaskExecutionWorker`. Legacy free-text planner продолжает использоваться существующим UI. `AgentToolCatalog` содержит только декларативный `workspace.create_html` без handler; `PolicyEngine` отклоняет его исполнение. Room-backed Approval store, AuditEvent и AgentExecutionGate добавлены на этапе 3, но production handlers ещё не зарегистрированы. Нельзя заявлять о полной автономности или о том, что все существующие legacy действия уже проходят через Agent Core.

## Проверки

Unit-тесты покрывают строгий JSON syntax, версию/привязку плана, дубли, лимиты, неизвестные инструменты, downgrade риска, схему входов, metadata binding, отсутствие handler и fail-closed поведение R2/R3.


## Stage 3 — lifecycle, approvals and audit boundary

- `AgentLifecycle` defines explicit task and step transition matrices; invalid transitions fail closed.
- `AgentExecutionGate` is the only public Agent Core dispatch entry point. It reads task `RUNNING` and step `READY` from the persisted `AgentStateStore`, evaluates `PolicyEngine`, then consumes an exact one-time approval when policy requires it, and only then retrieves the internal handler.
- Approval records bind task ID, step ID, canonical SHA-256 plan hash, resource identity (file path or branch), resource fingerprint (content hash or branch head), policy version and expiry. Consumption is atomic and one-time in Room.
- R2 is blocked without a matching approval. R3 remains denied even if an approval is presented; it is not an executable class in this stage.
- Audit events are stored append-only for policy denials, approval issuance/consumption, tool start, success and failure. Audit writes occur before dispatch for tool start.
- Room migration 1→2 creates durable task/step state, approval and audit tables.

### Stage 3 limits

The new runtime is not wired into MainActivity or TaskExecutionWorker yet. No production handler is registered; no HTML file is created. Test-only handlers exercise the gate. Approval issuance currently accepts an explicit confirmation signal from its caller; a user-facing confirmation screen/flow is not connected. R3 remains disabled. GitHub publication remains deferred.
