# План разработки MobileBot11

## Текущая стадия: ограниченный локальный исполнитель и безопасные GitHub-ветки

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
- [x] MCP GitHub write guard: только `claude/*`, проверка фактического endpoint/method/branch и запрет redirect.
- [x] Android GitHub write guard: только `agent/*`, проверка репозитория/URL/endpoint/method/branch и запрет прямой записи в `main`.
- [x] GitHub write-операции оформляются PR; автоматический merge отсутствует.

### Не реализовано
- [ ] Room и миграции вместо SharedPreferences JSON.
- [ ] Полный Agent Core и раздельные use cases.
- [ ] Версионированная схема плана и строгая проверка JSON модели.
- [ ] Tool Registry с типизированными input/output schema.
- [ ] Policy Engine и матрица рисков/разрешений.
- [ ] Approval, привязанный к hash содержимого, base commit, plan version и сроку действия.
- [ ] AuditEvent журнал с редактированием секретов.
- [ ] Project-level event dispatcher, durable queue, lease/lock и idempotency.
- [ ] Интеграционные тесты, включая отказ сети, восстановление и повторные события.
- [ ] E2E-проверка на целевом Android.
- [ ] Отдельный release gate и проверка финальной сборки по согласию владельца.

## Следующий этап — надёжное ядро исполнения

1. Перенести задачи и шаги в Room; добавить миграции и тесты совместимости старого SharedPreferences JSON.
2. Разделить MainActivity на UI, application use cases и инфраструктурные адаптеры.
3. Ввести TaskPlan v1 с JSON schema, лимитами и явными tool IDs.
4. Реализовать Tool Registry и Policy Engine с fail-closed поведением.
5. Добавить Approval и AuditEvent; тестировать replay, изменённый diff, истёкшее подтверждение и неизвестный инструмент.
6. Построить durable очередь и project-level dispatcher: lease TTL, idempotency key, checkpoint и событие продолжения.
7. Проверить crash recovery, отмену и повтор на эмуляторе и целевом телефоне.

## Критерии качества
- Не объявлять функцию готовой только по наличию кода.
- Каждый write-path должен отклонять main до сетевого запроса.
- Не выполнять неизвестный tool или произвольную команду.
- Не допускать дублирующей работы при повторном событии.
- Обычный CI не собирает и не публикует APK.
- Release build выполняется только через отдельный gate и после явного согласования.
- Документация должна соответствовать проверенному коду и CI.
