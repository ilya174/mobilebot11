# План разработки MobileBot11

## Текущая стадия: устойчивое локальное хранение и первые контракты Agent Core

### Подтверждённо выполнено
- [x] Android-прототип с локальным планировщиком и адаптером llama.cpp.
- [x] Генерация HTML/CSS/JS проекта и упаковка в ZIP.
- [x] Генерация DOCX, XLSX и текстового PDF.
- [x] Android project scaffolding из фиксированных шаблонов.
- [x] Отдельный workflow облачной сборки APK из валидированного JSON-запроса и allowlist шаблонов.
- [x] TaskRepository, TaskStateMachine, шаги выполнения и WorkManager для отдельных задач.
- [x] Сохранение URI результата до независимой проверки файла и восстановление проверки для уже сохранённого читаемого артефакта.
- [x] Сохранение повреждённых inventory-данных в резервную копию вместо безусловного перезаписывания пустым списком.
- [x] Исправление Kotlin interpolation в inventory-шаблоне и regression test.
- [x] CI без APK-сборки: Python generator tests, MCP pytest, Kotlin unit tests, Android Lint и patch whitespace check.
- [x] MCP GitHub write guard: только `claude/*`, проверка endpoint/method/branch и запрет redirect.
- [x] Android GitHub write guard: только `agent/*`, проверка repository/URL/endpoint/method/branch и запрет прямой записи в `main`.
- [x] GitHub write-операции оформляются PR; автоматического merge из приложения нет.
- [x] Room database и DAO для задач; одноразовый идемпотентный импорт SharedPreferences JSON с сохранением исходного payload в backup.
- [x] Все операции MainActivity с TaskRepository выполняются через фоновый executor; Room main-thread queries запрещены.
- [x] Instrumentation migration tests добавлены и компилируются в CI; их фактический запуск на эмуляторе/устройстве ещё не выполнен.
- [x] Изолированные TaskPlan v1, Tool Registry и fail-closed Policy Engine contracts с unit tests; интеграция в runtime ещё не выполнена.

### Не реализовано
- [ ] JSON decoder TaskPlan v1 и проверка размера сырого ответа внутри LocalLlamaGateway.
- [ ] Регистрация реальных production handlers и подключение Policy Engine к исполнению задач.
- [ ] Полный application layer/use cases; MainActivity всё ещё содержит часть orchestration logic.
- [ ] Approval store, привязанный к content hash, base commit, plan version и сроку действия.
- [ ] AuditEvent журнал с редактированием секретов.
- [ ] Project-level event dispatcher, durable queue, lease/lock и idempotency.
- [ ] Интеграционные тесты: отказ сети, crash recovery, повторные события, истёкший lease и blocked task.
- [ ] Запуск instrumentation tests на эмуляторе и E2E на целевом Android.
- [ ] Отдельный release gate и финальная сборка APK по согласию владельца.

## Следующий этап — подключить Agent Core к реальному исполнению

1. Подключить structured TaskPlan v1 к lifecycle задачи после внедрения durable states и PolicyEngine; не подключать execution до завершения permission stage.
2. Зарегистрировать реальные локальные handlers, затем подключить TaskPlanValidator и PolicyEngine к TaskExecutionWorker.
3. Добавить Approval с одноразовым атомарным consumption и привязкой к SHA-256 diff/content, base commit, plan version и expiry.
4. Добавить AuditEvent для планов, policy decisions, tool calls, approvals и артефактов.
5. Построить durable project-level dispatcher: очередь, lease TTL, idempotency key, checkpoint и событие продолжения.
6. Запустить instrumentation tests на эмуляторе и проверить crash recovery на целевом телефоне.

## Критерии качества
- Не объявлять функцию готовой только по наличию кода или спецификации.
- Каждый write-path отклоняет main/default branch до сетевого запроса.
- Не выполнять неизвестный tool, отсутствующий handler или произвольную команду.
- Не повторять неидемпотентные действия автоматически.
- R2 требует подтверждения точного действия; R3 остаётся закрытым до полноценного approval.
- Обычный CI не собирает и не публикует APK.
- Release build выполняется только через отдельный gate и после явного согласования.
- Документация соответствует проверенному коду, CI и фактическому устройству.
