# Tasks

## 1. Architecture Document

- [x] 1.1 Создать `payment-gateway-agent/docs/payment-gateway-integration-architecture.md` на основе `design.md`; проверить, что в файле есть разделы current/target, компонентная схема, Agent Card, mTLS/CN/ACL, маршрутизация MCP/REST и сценарии ассистента.
- [x] 1.2 Отразить flowchart в виде обычной ASCII-схемы квадратиков в Markdown, чтобы она отображалась сразу без Mermaid; проверить наличие пользователя, `assistant-agent`, A2A `payment-gateway-api`, mTLS-проверки, реестра агентов, ACL, БД `Payments / Refunds`, MCP YOOMONEY и N REST-агрегаторов.
- [x] 1.3 Добавить фрагмент Agent Card с `supportedInterfaces`, `securitySchemes.mtls` и четырьмя skills; сверить id skills и обязательные поля с `payment-gateway-agent/docs/a2a-agent-card.md` и `PaymentGatewayAgentCardConfiguration.kt`.
- [x] 1.4 Добавить раздел mTLS с проверкой цепочки, EKU, revocation, извлечением CN и точным allow-list маппингом; проверить, что схема решения отдельно показывает отказ при неизвестном CN и при недоступном агрегаторе.
- [x] 1.5 Добавить раздел маршрутизации агрегаторов: БД `Payments / Refunds`, единый `AggregatorConnector`, YOOMONEY (ЮKassa) через MCP, N остальных через REST, таблица ошибок/retry и явное отсутствие прямого доступа ассистента к агрегаторам; проверить, что каждый путь на Mermaid-схеме подписан транспортом.
- [x] 1.6 Добавить sequence-схемы покупки и проверки статуса платежа/возврата; проверить, что в них есть A2A-вызов, mTLS, ACL, owner-aware чтение и возврат `Payment`/`Refund` в `DataPart`.

## 2. Documentation Integration

- [x] 2.1 Добавить ссылку на новый архитектурный документ в `payment-gateway-agent/docs/a2a-agent-card.md`; проверить, что относительная ссылка открывается из этой директории.
- [x] 2.2 Зафиксировать в документе, что `YOOMONEY` — это ЮKassa, а также различие current/target; проверить, что формулировки не выдают целевую схему за уже реализованную.
- [x] 2.3 Проверить документ на отсутствие секретов и реальных credentials командой `rg -n "sk-|BEGIN .*PRIVATE KEY|password" payment-gateway-agent/docs/payment-gateway-integration-architecture.md`; команда должна не находить совпадений.

## 3. Validation

- [x] 3.1 Проверить количество и парность Mermaid-блоков, а также наличие ключевых терминов командой `rg -n "mermaid|mutualTLS|securitySchemes|assistant-agent|payment-gateway-api|YOOMONEY|MCP|REST|paymentAggregatorId" payment-gateway-agent/docs/payment-gateway-integration-architecture.md`; убедиться, что каждый обязательный элемент задачи присутствует.
- [x] 3.2 Запустить `openspec validate "add-payment-gateway-integration-architecture" --type change --strict` и подтвердить, что change валиден; при наличии ошибок исправить только артефакты этого change.
- [x] 3.3 Проверить, что в change нет изменений кода, Gradle-конфигурации или API; подтвердить `git diff --stat` перед передачей на review.

## Workflow follow-up

- Провести review архитектурной схемы с владельцем платёжного шлюза и владельцем ассистента подбора товаров.
- Архивировать change после успешной проверки и review.
