# Аудит MobileBot11 — сводка проверки и решений

Дата: 2026-12-24  
База: main @ `0db172d8ecaab137dd116e2a7f9e6add98001251`  
Рабочая ветка: `docs/mb-audit-decisions-2026-12-24`  
Область текущего PR: документация и отдельное задание Copilot; production code и workflow не менялись.

## Решения владельца, делегированные ChatGPT
- MB-ARC-003: **APPROVED** — локальная генерация, верификация и доставка на Android завершаются независимо от GitHub, токена и сети; GitHub-публикация необязательна.
- MB-SEC-004: **APPROVED WITH ACCEPTED RISK** — временно принять риск подмены loopback-сервера. Не заявлять TLS pinning; не передавать секреты/чувствительные данные через gateway; компенсирующие меры описаны в SECURITY_MODEL.md.
- MB-TST-001: **APPROVED** — 256 KiB ответ модели, 5 MiB файл, 20 шагов, 3 запуска шага суммарно, 120000 ms timeout.

## Результаты по замечаниям

| ID | Результат | Доказательство / действие |
|---|---|---|
| MB-SEC-001 | PARTIALLY REJECTED / CODE VERIFY REQUIRED | В изученном GitHubSync write path обнаружено создание ветки `agent/artifact-*` и PR; доказательств записи в main этим путём нет. Полный inventory всех write-path и негативные тесты ещё не выполнены. Copilot task требует guard до каждого write request и тесты main/empty/default branch. |
| MB-SEC-002 | CONFIRMED; DOC SPEC UPDATED | Approval protocol дополнен contentSha256, baseCommitSha, planVersion, expiresAt, consumedAt и правилами invalidation/one-time atomic consumption. Реализация и тесты переданы Copilot. |
| MB-ARC-001 | CONFIRMED; DOC SPEC UPDATED | Добавлена таблица допустимых переходов, локальный путь без approval и путь VERIFYING → WAITING_APPROVAL → QUEUED. Unit matrix передана Copilot. |
| MB-ARC-002 | CONFIRMED; DOC SPEC UPDATED | AgentStep дополнен riskLevel, timeoutMs, idempotencyKey; уточнена семантика attemptCount/retry. Kotlin-модель и миграции не проверены; переданы Copilot. |
| MB-ARC-003 | CONFIRMED; DECISION RECORDED | Architecture/Blueprint/ADR обновлены: локальная доставка — самостоятельный COMPLETED flow; GitHub optional. Реализация offline path не проверена и передана Copilot. |
| MB-SEC-003 | CONFIRMED; DOC SPEC UPDATED | Произвольные shell/OS-команды классифицированы R3; неизвестный tool без схемы/risk/policy отклоняется. Реализация и тесты переданы Copilot. |
| MB-SEC-004 | CONFIRMED; RISK ACCEPTED | Loopback HTTP не аутентифицирует владельца порта. ADR-009 и SECURITY_MODEL фиксируют остаточный риск и ограничения. Реальная поддержка TLS/pinning в текущей сборке llama.cpp не исследована исчерпывающе. |
| MB-TST-001 | CONFIRMED; LIMITS APPROVED | Числовые пределы добавлены в SECURITY_MODEL, DECISIONS и TEST_STRATEGY. Тесты граница/+1 переданы Copilot. |
| MB-TST-002 | CONFIRMED; CODE TASK CREATED | Проверенный workflow в main содержит APK build/upload шаги, противоречащие стратегии CI. Copilot task требует убрать APK build/upload и добавить lint/docs/secrets checks; workflow в этом PR не изменён. |
| MB-DOC-001 | CONFIRMED; DOCS UPDATED | Роли ChatGPT/Copilot/Claude согласованы; Claude добавлен в общий журнал и этап независимого аудита. |
| MB-ARC-004 | CONFIRMED; DOC UPDATED | Approval и AuditEvent добавлены в целевую карту domain/model. Схема Room и реальные Kotlin-модели не проверены. |
| MB-DOC-002 | CONFIRMED; INDEX CREATED | docs/README.md отсутствовал/не читался; создан индекс. Все ссылки индекса проверены fetch-ом по ветке, включая CURRENT_AUDIT, ROADMAP и TASK_EXECUTION. |
| MB-DOC-003 | PARTIALLY ADDRESSED | Корневая карта дополнена ai-workspace, .github и artifacts; FILE_CATALOG дополнен ai-workspace. Полная инвентаризация дерева репозитория не выполнялась, поэтому полнота каталога ещё не доказана. |
| MB-DOC-004 | CONFIRMED; DOCS UPDATED | Унифицированы статусы задач/журнала, роли трёх участников, список обязательного чтения. Стартовое задание Copilot приведено к общей терминологии. |

## Изменённые файлы
- README.md
- docs/README.md
- docs/AGENT_PROTOCOL.md
- docs/SECURITY_MODEL.md
- docs/ARCHITECTURE.md
- docs/PROJECT_BLUEPRINT.md
- docs/DECISIONS.md
- docs/TEST_STRATEGY.md
- docs/FILE_CATALOG.md
- ai-workspace/README.md
- ai-workspace/IMPROVEMENTS.md
- ai-workspace/FIRST_TASK.md
- ai-workspace/CLAUDE_ONBOARDING.md
- ai-workspace/COPILOT_TASK_MB_AUDIT_CODE.md

## Проверки
- GitHub compare: branch ahead of main, behind 0; changed-file inventory reviewed.
- Повторно получены файлы после изменений.
- Все документы, на которые ссылается docs/README.md, успешно прочитаны из рабочей ветки.
- APK не собирался.
- Локальные unit tests, lint, CI и тесты на физическом Android НЕ запускались.
- Полная проверка write-path, approval implementation, Room migrations и offline delivery НЕ выполнена.

## Следующий шаг
Copilot выполняет `ai-workspace/COPILOT_TASK_MB_AUDIT_CODE.md` в отдельной ветке и PR. Не объединять этот или последующий PR до независимой проверки.
