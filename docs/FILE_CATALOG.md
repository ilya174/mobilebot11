# Каталог файлов и ответственность компонентов

## Текущая структура
- app/ — Android-приложение и точка входа.
- app/src/main/java/ru/ilya174/mobilebot11/ — Kotlin-код.
- app/src/main/java/ru/ilya174/mobilebot11/agent/ — изолированные TaskPlan v1, ToolRegistry и PolicyEngine contracts; пока не подключены к runtime.
- app/src/main/res/ — Android-ресурсы.
- docs/ — архитектура, протоколы, решения и инструкции.
- .github/workflows/ — автоматические проверки.
- artifacts/ — только проверенные файлы, которые пользователь решил опубликовать. Не хранить секреты и временные данные.

## Целевая карта Kotlin-пакетов
- app/ — Application и composition root.
- presentation/ — UI, state holders, навигация.
- domain/model/ — AgentTask, AgentStep, Artifact, Permission.
- domain/usecase/ — CreateTask, ApprovePlan, RunTask, CancelTask.
- domain/policy/ — PolicyEngine, RiskLevel, PermissionDecision.
- agent/core/ — AgentOrchestrator, TaskRunner.
- agent/planner/ — Planner, PlanValidator.
- agent/execution/ — StepExecutor, RetryPolicy.
- agent/registry/ — ToolRegistry, ToolDescriptor.
- model/api/ — ModelGateway contract и DTO.
- model/local/ — llama.cpp adapter.
- model/fallback/ — deterministic local planner.
- tools/github/ — GitHub API adapter.
- tools/workspace/ — sandboxed project workspace.
- tools/document/ — document generation.
- tools/webproject/ — HTML/CSS/JS project generation.
- data/database/ — Room database, DAO, migrations.
- data/repository/ — repository implementations.
- data/preferences/ — non-secret settings.
- data/security/ — Android Keystore token store.
- background/ — WorkManager workers.
- delivery/ — artifact validation and Android delivery.
- diagnostics/ — redacted logs.

## Каталоги верхнего уровня
- agent-core/ — спецификация ядра и его контрактов.
- model-gateway/ — контракт локальных и дополнительных моделей.
- tools/ — спецификации инструментов и разрешений.
- storage/ — схема Room, миграции и retention.
- workspace/ — структура временной рабочей области и изоляция.
- delivery/ — протокол проверки и доставки.
- scripts/ — воспроизводимые проверки.
- test-fixtures/ — обезличенные входы и ответы для тестов.

## Правила
1. Один файл — одна основная ответственность.
2. UI не выполняет HTTP-запросы и не содержит бизнес-логику.
3. Модель не обращается напрямую к Android API, GitHub или файловой системе.
4. Все внешние действия идут через зарегистрированные инструменты.
5. Секреты не попадают в assets, fixtures, логи и Git.
6. Временные результаты создаются в workspace; в artifacts попадают только одобренные результаты.
7. Каждая новая папка получает README/спецификацию.
