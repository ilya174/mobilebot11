# Текущий аудит реализации

Дата проверки: 27 декабря 2026. Снимок ветки после PR #43 и в рамках PR #46; PR #44 уже объединён. Документ отделяет работающий код от целевой архитектуры.

## Подтверждено в коде

### Android-приложение
- Kotlin Android-прототип с `MainActivity`, локальным планировщиком и адаптером llama.cpp.
- Планирование использует локальную модель с детерминированным fallback; наличие плана не означает, что все его пункты исполняются.
- Типы локальных артефактов включают HTML/CSS/JS ZIP, DOCX, XLSX, текстовый PDF и Android-проекты из фиксированных шаблонов.
- Android-проект из фиксированного шаблона можно отдельно отправить на облачную сборку; произвольные Gradle-скрипты или команды с телефона не загружаются.
- TaskRepository хранит задачи в Room: отдельная строка на задачу с JSON payload. Старый SharedPreferences JSON переносится один раз; исходный payload сохраняется как backup, malformed data не удаляется без сохранения.
- Все обращения MainActivity к TaskRepository перенесены на background executor; Room main-thread queries запрещены. Worker обращается к repository из фонового процесса выполнения.
- Есть TaskStateMachine, checkpoints шагов, WorkManager worker и проверка уже сохранённого URI результата.
- Добавлены instrumentation tests миграции (импорт, повторная инициализация, повреждённый JSON); CI компилирует их, но пока не запускает на эмуляторе.
- Токен GitHub хранится через Android Keystore.

### Agent Core contracts
- Добавлен TaskPlanJsonDecoder: один JSON object, allowlist полей, строковые input значения, проверка task binding и размера до parsing. Его instrumentation tests компилируются в CI, но не исполняются.
- Добавлены типизированные TaskPlanV1/AgentStepV1 и структурный TaskPlanValidator.
- Добавлен ToolRegistry с проверкой уникальности ID, input schema, timeout, output-size и branch prefixes; tool без concrete handler считается неисполняемым.
- Добавлен PolicyEngine: R0/R1 разрешаются только при зарегистрированном handler; R2 может только запросить approval для безопасной рабочей ветки; R3 блокируется.
- Эти классы пока изолированы: LocalLlamaGateway не декодирует TaskPlanV1, production handlers не зарегистрированы, TaskExecutionWorker не вызывает PolicyEngine.

### GitHub и MCP
- Android GitHubSync ограничивает операции записи ветками `agent/*`, проверяет endpoint/method/branch; прямой write в `main` отклоняется.
- MCP-сервер разрешает записи только в `claude/*`, проверяет endpoint/method/branch и не следует редиректам с авторизацией.
- Внешние изменения оформляются Pull Request; автоматического merge в приложении нет.
- Обычный CI: Python generator tests, MCP pytest, Kotlin unit tests, Android Lint, instrumentation-test compilation и patch whitespace check.
- Отдельный workflow облачной сборки APK запускается по request-ветке `agent/build-request-*`; использует фиксированный генератор и отдельный build path.

## Что ещё не реализовано или не подтверждено

### Архитектура агента
- Нет полного runtime цикла plan → validate → policy → tool dispatch → verify → deliver.
- Строгий TaskPlan v1 JSON decoder, strict RFC 8259 syntax gate и StructuredTaskPlanner подключены к отдельному методу LocalLlamaGateway.createStructuredPlan; текущий MainActivity/legacy planner ещё не переведён на этот путь.
- Нет production Tool handlers и реального подключения PolicyEngine к worker.
- Добавлены durable Approval records, привязанные к task/step, canonical plan hash, resource identity/fingerprint, policy version и expiry; consumption атомарный и одноразовый. User-facing confirmation UI ещё не подключён.
- Добавлен append-only Room AuditEvent журнал для policy denial, approval issue/consume и tool start/success/failure.
- Нет постоянно работающего project-level dispatcher; WorkManager обслуживает отдельные пользовательские задачи.

### Хранение и восстановление
- Room хранит целую модель задачи в JSON payload; нормализованные таблицы шагов/артефактов/событий пока не введены.
- Миграционные instrumentation tests скомпилированы, но фактический запуск на эмуляторе и тест на физическом устройстве ещё не подтверждены.
- Не доказана атомарная координация нескольких исполнителей через durable lease/lock.
- Не проверено E2E-восстановление после убийства процесса, перезагрузки и потери доступа к URI на целевом Android.

### Проверки
- GitHub Actions подтверждает unit/static контур, но не заменяет запуск instrumentation tests и проверку на целевом телефоне.
- Не подтверждён полный сценарий от текстового/голосового запроса до открытия готового файла на Honor X8c.
- Не подтверждена производительность локальной модели на длительных задачах.
- Не заявлять, что все типы задач или все переходы протокола полностью автономны.

## Блокирующие направления до полноценной автономности

1. Подключить TaskPlan v1 JSON decoder и response-size guard к Model Gateway.
2. Зарегистрировать реальные tool handlers и подключить PolicyEngine к исполнению.
3. Реализовать Approval и AuditEvent с тестами replay, изменения diff и истечения срока.
4. Реализовать durable queue, lease, idempotency и project-level event dispatcher.
5. Добавить integration tests и прогнать сценарии на эмуляторе и целевом Android.
6. Разделить MainActivity на UI, use cases и infrastructure adapters.
7. Сверить документацию после каждого подтверждённого изменения.

## Статус

Проект умеет создавать несколько типов локальных файлов, запускать отдельные фоновые задачи и ограничивать GitHub write-path. Задачи уже переходят на Room с резервируемой миграцией, а первые типизированные контракты Agent Core добавлены. Это всё ещё ограниченный прототип, а не универсальный автономный агент.


### Stage 3 implementation boundary

AgentLifecycle, AgentExecutionGate and RoomAgentRuntimeStore are implemented on the feature branch with unit and instrumentation coverage. The gate requires RUNNING/READY lifecycle, calls PolicyEngine before handler lookup, requires one-time exact approval for R2, and keeps R3 denied. The new gate is not yet wired into MainActivity/TaskExecutionWorker; no production tool handler exists, and no tool execution against the user's workspace or GitHub occurs.
