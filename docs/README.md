# Документация MobileBot11

## Архитектура и проектирование
- [ARCHITECTURE.md](ARCHITECTURE.md) — компоненты и потоки.
- [PROJECT_BLUEPRINT.md](PROJECT_BLUEPRINT.md) — целевой сценарий и границы автономности.
- [CONTINUOUS_AGENT_LOOP.md](CONTINUOUS_AGENT_LOOP.md) — целевой событийный цикл и фактический статус.
- [AGENT_CORE_CONTRACTS.md](AGENT_CORE_CONTRACTS.md) — типизированный план, реестр инструментов и fail-closed policy.
- [ROADMAP.md](ROADMAP.md) — этапы разработки.
- [FILE_CATALOG.md](FILE_CATALOG.md) — структура проекта и назначение файлов.
- [DECISIONS.md](DECISIONS.md) — журнал решений.

## Протоколы и безопасность
- [AGENT_PROTOCOL.md](AGENT_PROTOCOL.md) — сущности и переходы.
- [SECURITY_MODEL.md](SECURITY_MODEL.md) — активы, угрозы и меры защиты.
- [TASK_EXECUTION.md](TASK_EXECUTION.md) — фактическое исполнение задач.

## Проверки и текущее состояние
- [CURRENT_AUDIT.md](CURRENT_AUDIT.md) — проверенное состояние реализации.
- [TEST_STRATEGY.md](TEST_STRATEGY.md) — unit, integration, Android и CI проверки.

## Рабочие правила команды ИИ
- [../ai-workspace/README.md](../ai-workspace/README.md) — роли и процесс команды.
- [../ai-workspace/IMPROVEMENTS.md](../ai-workspace/IMPROVEMENTS.md) — реестр улучшений.
- [../ai-workspace/CLAUDE_ONBOARDING.md](../ai-workspace/CLAUDE_ONBOARDING.md) — вводная для Claude.
- [../ai-workspace/FIRST_TASK.md](../ai-workspace/FIRST_TASK.md) — стартовое задание Copilot.

## Правило актуальности
Документация не является доказательством реализации. Фактический статус подтверждается исходным кодом, тестами, CI и проверкой на целевом устройстве. Если функция описана только как целевая, она не должна обозначаться как реализованная.
