# Design

## Context

См. `proposal.md` — Why. В `payment-gateway-agent` уже есть пакет `ru.yoomoney.hackathon.paymentgateway.agent`, доменные data-классы `Payment`/`Refund`, пустые `PaymentStorage`/`RefundStorage` и пустой `PaymentService`. Корневой build применяет Kotlin/Spring Boot к подпроектам, но Kotlin JPA plugin к `payment-gateway-agent` не применён, Spring Data JPA и H2 в модуль не подключены, datasource не настроен. Текущий `PaymentGatewayAgentApplicationTests` падает из-за незаполненного `AgentCard.description` в `CardConfig`; это существующая проблема A2A-слоя, не связанная с платежами.

## Goals / Non-Goals

**Goals:**

- Дать `payment-gateway-agent` рабочее JPA-хранилище платежей и возвратов на H2 in-memory.
- Сохранить существующие доменные поля и статусы, добавив только persistence-аннотации и необходимые ограничения.
- Разделить прикладные контракты (`application`) и реализации persistence (`infrastructure/persistence`).
- Покрыть repositories, storage-адаптеры и сервис targeted-тестами без зависимости от A2A-конфигурации.

**Non-Goals:**

- Не добавлять HTTP/gRPC endpoints, интеграцию с провайдерами и бизнес-правила возврата сверх проверки существования платежа.
- Не исправлять `CardConfig` и не делать текущий полный smoke-test контекста зелёным.
- Не делать `PaymentAggregator` JPA-сущностью и не добавлять справочники провайдеров/методов.

## Decisions

### JPA entities

`Payment` и `Refund` остаются в `application/entity`, но преобразуются из immutable data-классов в обычные Kotlin-классы с `var`-полями и значениями по умолчанию. Это даёт JPA-совместимый no-arg lifecycle и позволяет менять статус, `updatedAt` и `errorDetails`.

- `Payment` маппится на таблицу `payments`; `PaymentStatus` хранится как строка через `@Enumerated(EnumType.STRING)`. Для `paymentAggregatorId + externalId` задаётся unique constraint.
- `Refund` маппится на таблицу `refunds`; `paymentId` хранится как UUID-колонка с индексом, `RefundStatus` — строкой.
- UUID остаётся внутренним идентификатором и генерируется при создании объекта; timestamps остаются `Long` epoch millis, как в текущем домене.
- В `payment-gateway-agent/build.gradle.kts` применяется `org.jetbrains.kotlin.plugin.jpa`, чтобы Kotlin-классы корректно получали JPA-конструкторы.

Альтернатива с `@ManyToOne` для `Refund.payment` отклонена на этом шаге: текущий контракт использует `paymentId: UUID`, а целостность ссылки обеспечивается сервисом через `PaymentStorage`. Это можно ужесточить отдельным изменением схемы.

### Dependencies and H2 configuration

В `payment-gateway-agent` добавляются:

- `implementation(libs.spring.boot.starter.data.jpa)`;
- `runtimeOnly(libs.h2)`.

Обе координаты уже есть в version catalog. В `application.yaml` добавляются `spring.datasource` с `jdbc:h2:mem:payment_gateway`, H2 driver и `spring.jpa.hibernate.ddl-auto=create-drop`. In-memory база намеренно очищается при перезапуске; `open-in-view` отключается.

### Application and persistence boundaries

Контракты остаются в `application`:

- `PaymentStorage`: `save`, `findById`, `updateStatus`.
- `RefundStorage`: `save`, `findById`, `findByPaymentId`, `updateStatus`.
- `PaymentService`: создание и чтение платежей, смена статуса платежа, создание и чтение возвратов, получение возвратов по платежу, смена статуса возврата.

Реализации размещаются в `infrastructure/persistence`:

- `PaymentRepository` и `RefundRepository` — Spring Data JPA.
- `PaymentStorageImpl` и `RefundStorageImpl` — адаптеры над repositories, помеченные `@Repository`.
- `PaymentServiceImpl` — `@Service` с constructor injection обоих storage.

Storage-операции обновления статуса возвращают обновлённую сущность и бросают `NoSuchElementException`, если запись не найдена. `PaymentService` использует те же исключения для чтения и обновления, а при создании возврата проверяет наличие платежа через `PaymentStorage`.

### Transactions and time

Записывающие методы `PaymentServiceImpl` помечаются `@Transactional`, читающие — `@Transactional(readOnly = true)`. Время обновления задаётся в сервисе через `System.currentTimeMillis()`. Отдельный `Clock`-bean не вводится: для текущего объёма достаточно проверять статус и факт обновления временной метки.

### Testing

- `@DataJpaTest` + `@Import` storage-адаптеров проверяет маппинг, сохранение, чтение, обновление статусов и H2-конфигурацию.
- Unit-тесты `PaymentServiceImpl` используют fake `PaymentStorage`/`RefundStorage` и проверяют делегирование, проверку существования платежа при возврате и not-found сценарии.
- Целевые команды не запускают существующий `PaymentGatewayAgentApplicationTests`, пока `CardConfig` не исправлен отдельно.

## Risks / Trade-offs

- Превращение data-классов в JPA-классы меняет конструкторы и mutability → изменения локализованы в новых сущностях, а `PaymentAggregator` и прикладные статусы не меняются.
- H2 in-memory теряет данные после рестарта → это соответствует спецификации и локальному сценарию агента.
- UUID/enum-маппинг может отличаться между H2 и production-БД → используется стандартный JPA-маппинг, а тесты фиксируют поведение на H2.
- `Refund` ссылается на платёж без FK → сервис проверяет существование платежа; отдельное ограничение схемы можно добавить позже.
- Текущий A2A smoke-test остаётся красным → новые тесты targeted и не зависят от `CardConfig`; исправление A2A вынесено в отдельную задачу.

## Migration Plan

Изменение затрагивает только in-memory БД и новые классы. Миграция данных не требуется. Откат — вернуть предыдущие `Payment`/`Refund`, удалить persistence-реализации и убрать JPA/H2-зависимости и настройки из модуля.
