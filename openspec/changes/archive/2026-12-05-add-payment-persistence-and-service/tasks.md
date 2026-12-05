# Tasks

## 1. Dependencies and Configuration

- [x] 1.1 Подключить к `payment-gateway-agent` `spring-boot-starter-data-jpa`, `runtimeOnly(libs.h2)` и Kotlin JPA plugin; проверить `.\gradlew.bat :payment-gateway-agent:dependencies --configuration runtimeClasspath --console=plain` и отсутствие inline-версий.
- [x] 1.2 Добавить в `payment-gateway-agent/src/main/resources/application.yaml` H2 datasource `jdbc:h2:mem:payment_gateway` и JPA `ddl-auto=create-drop`; проверить `rg -n datasource|jdbc:h2|ddl-auto payment-gateway-agent/src/main/resources/application.yaml` и успешный `processResources`.

## 2. JPA Entities and Repositories

- [x] 2.1 Преобразовать `Payment` в JPA-сущность `payments` с маппингом полей, `@Enumerated(EnumType.STRING)` и ограничением агрегатор+externalId; проверить наличие аннотаций и успешную компиляцию.
- [x] 2.2 Преобразовать `Refund` в JPA-сущность `refunds` с маппингом `paymentId` и статуса; проверить наличие аннотаций и успешную компиляцию.
- [x] 2.3 Добавить `PaymentRepository` в `infrastructure/persistence` и `@DataJpaTest` на сохранение/чтение платежа; проверить targeted-тест.
- [x] 2.4 Добавить `RefundRepository` с поиском по `paymentId` и `@DataJpaTest` на сохранение/чтение возврата; проверить targeted-тест.

## 3. Storage Implementations

- [x] 3.1 Дополнить `PaymentStorage` методами `save`, `findById`, `updateStatus` и реализовать `PaymentStorageImpl`; проверить тестами сохранение, чтение, смену статуса и not-found.
- [x] 3.2 Дополнить `RefundStorage` методами `save`, `findById`, `findByPaymentId`, `updateStatus` и реализовать `RefundStorageImpl`; проверить тестами сохранение, поиск по платежу, смену статуса и not-found.

## 4. Payment Service

- [x] 4.1 Определить методы `PaymentService` для платежей и возвратов в соответствии с design; проверить компиляцию интерфейса.
- [x] 4.2 Реализовать `PaymentServiceImpl` через `PaymentStorage` и `RefundStorage` с транзакциями и проверкой существования платежа при создании возврата; проверить targeted-unit-тестами.
- [x] 4.3 Добавить тесты not-found и делегирования для операций сервиса; проверить `.\gradlew.bat :payment-gateway-agent:test --tests ru.yoomoney.hackathon.paymentgateway.agent.application.service.* --console=plain`.

## 5. Integration

- [x] 5.1 Запустить все новые targeted-тесты persistence и service одной командой; проверить, что они проходят на H2.
- [x] 5.2 Проверить `.\gradlew.bat :payment-gateway-agent:compileKotlin --console=plain` и отсутствие изменений вне data-слоя.

## Workflow follow-up

- Исправить существующий `CardConfig`/A2A smoke-test отдельным change, после чего полный `:payment-gateway-agent:test` сможет проходить.
- Заархивировать change после review и проверки targeted-тестов.
