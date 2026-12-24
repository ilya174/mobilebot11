# Документация MobileBot11

Навигация по проектным документам. Корневая карта репозитория находится в [README](../README.md), карта ответственности файлов — в [FILE_CATALOG.md](FILE_CATALOG.md).

## Архитектура и проектирование
- [ARCHITECTURE.md](ARCHITECTURE.md) — обзор компонентов и потоков.
- [PROJECT_BLUEPRINT.md](PROJECT_BLUEPRINT.md) — целевой сценарий, границы автономности и критерии готовности.
- [DECISIONS.md](DECISIONS.md) — журнал архитектурных решений.
- [CONTINUOUS_AGENT_LOOP.md](CONTINUOUS_AGENT_LOOP.md) — событийный цикл, который автоматически запускает следующую задачу после завершения предыдущей.
- [ROADMAP.md](ROADMAP.md) — этапы разработки.
- [FILE_CATALOG.md](FILE_CATALOG.md) — текущая структура и целевая карта пакетов.

## Протоколы и безопасность
- [AGENT_PROTOCOL.md](AGENT_PROTOCOL.md) — модели задач, шагов, подтверждений, состояний и аудита.
- [SECURITY_MODEL.md](SECURITY_MODEL.md) — активы, угрозы, уровни риска и меры защиты.
- [TASK_EXECUTION.md](TASK_EXECUTION.md) — правила выполнения и ограничения задач.

## Проверки и состояние
- [TEST_STRATEGY.md](TEST_STRATEGY.md) — unit, integration, Android и CI проверки.
- [CURRENT_AUDIT.md](CURRENT_AUDIT.md) — текущие результаты аудита.

## Рабочие правила ИИ-команды
- [../ai-workspace/README.md](../ai-workspace/README.md) — роли и общий процесс ChatGPT, GitHub Copilot и Claude.
- [../ai-workspace/IMPROVEMENTS.md](../ai-workspace/IMPROVEMENTS.md) — единый реестр проблем и улучшений.
- [../ai-workspace/CLAUDE_ONBOARDING.md](../ai-workspace/CLAUDE_ONBOARDING.md) — вводная для Claude.
- [../ai-workspace/FIRST_TASK.md](../ai-workspace/FIRST_TASK.md) — стартовое задание Copilot.

## Правило актуальности
Документы описывают целевое поведение и текущие ограничения. Наличие описания не доказывает реализацию: фактическое состояние подтверждается кодом, тестами и результатами CI. Отсутствующий или нечитаемый документ следует отмечать явно, не восстанавливая содержимое по догадкам.
