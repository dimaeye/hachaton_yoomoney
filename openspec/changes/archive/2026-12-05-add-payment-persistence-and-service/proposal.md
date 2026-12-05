# Proposal

## Why

В `payment-gateway-agent` уже есть доменные заготовки `Payment`, `Refund`, интерфейсы `PaymentStorage`, `RefundStorage` и пустой `PaymentService`, но они не сохраняют данные и не описывают жизненный цикл платежей и возвратов. Для агента нужна рабочая in-memory persistence-база, на которой можно создавать платежи, менять их статусы и управлять возвратами без внешней БД.

## What Changes

- Превратить `Payment` и `Refund` в JPA-сущности с явными таблицами, колонками, enum-маппингом и идентификаторами UUID. **BREAKING**: существующие immutable data-классы станут JPA-классами с изменяемыми полями состояния.
- Подключить к `payment-gateway-agent` Spring Data JPA, H2 in-memory и конфигурацию `ddl-auto` для локального запуска.
- Добавить Spring Data JPA репозитории для платежей и возвратов.
- Дополнить `PaymentStorage` и `RefundStorage` операциями сохранения, чтения и смены статуса; реализовать их в `infrastructure/persistence` поверх репозиториев.
- Определить контракт `PaymentService` для создания/чтения платежей, смены статуса платежа, создания/чтения возвратов и смены статуса возврата; реализовать его через `PaymentStorage` и `RefundStorage`.
- Добавить тесты persistence-слоя на H2 и unit-тесты сервиса с подменёнными storage.

## Capabilities

### New Capabilities

- `payment-management`: хранение и жизненный цикл платежей и возвратов через сервис и in-memory H2.

### Modified Capabilities

Нет. Существующих спецификаций в проекте пока нет.

## Impact

- Код: `application/entity`, `application/storage`, `application/service`, новый `infrastructure/persistence`.
- Зависимости: `spring-boot-starter-data-jpa` и runtime H2 в подпроекте; версии остаются в `gradle/libs.versions.toml`.
- Конфигурация: H2 datasource и JPA-настройки в `payment-gateway-agent/src/main/resources/application.yaml`.
- Тесты: `@DataJpaTest` для репозиториев/storage и unit-тесты `PaymentService`.
- Вне scope: HTTP/gRPC endpoints, интеграция с платёжными провайдерами, исправление текущего `CardConfig`/A2A smoke-теста.
