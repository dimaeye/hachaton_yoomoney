# yookassa-payment-operations Specification

## Purpose

Обеспечивает выполнение платежных операций через ChatClient с зарегистрированными YooKassa MCP-инструментами и согласованное хранение их локального жизненного цикла, чтобы A2A-клиенты видели созданные платежи, возвраты и их актуальные статусы.

## Requirements

### Requirement: Create payments through ChatClient and MCP tools
Система SHALL выполнять создание платежа через настроенный ChatClient, которому доступен MCP-инструмент `create_payment`, и SHALL сохранить платёж со статусом `INIT` до обращения к ChatClient. Необязательный `receipt` SHALL передаваться в prompt без переименования вложенных полей.

#### Scenario: Successful payment creation
- **WHEN** A2A-клиент создаёт платёж с валидными `userId`, `paymentAggregatorId`, `idempotencyKey`, положительным `amount`, описанием и необязательным валидным `receipt`
- **THEN** система сохраняет запись `INIT`, передаёт операцию в ChatClient, получает результат вызова `create_payment`, сохраняет внешний идентификатор, URL подтверждения и способ оплаты и возвращает платёж в статусе `PENDING` или соответствующем терминальном статусе

#### Scenario: Receipt data is invalid
- **WHEN** `receipt` передан без `customer.email`/`customer.phone` или с пустым `items`
- **THEN** система возвращает ошибку входных данных и не создаёт запись платежа

#### Scenario: Payment model or provider call fails
- **WHEN** ChatClient, MCP-инструмент или разбор ответа завершаются ошибкой
- **THEN** система сохраняет в той же записи статус `FAILED` и безопасные сведения об ошибке и возвращает эту запись без создания второй строки

#### Scenario: Required payment data is invalid
- **WHEN** сумма, идентификаторы или описание не проходят валидацию до вызова ChatClient
- **THEN** система возвращает ошибку входных данных и не создаёт запись платежа

### Requirement: Create refunds through ChatClient and MCP tools
Система SHALL создавать возврат для платежа, принадлежащего указанному `userId` и агрегатору, через ChatClient с MCP-инструментом `create_refund`; до обращения к ChatClient система SHALL сохранить возврат со статусом `INIT`. Необязательный `receipt` SHALL передаваться в prompt без переименования вложенных полей.

#### Scenario: Successful refund creation
- **WHEN** A2A-клиент создаёт возврат с положительной суммой и необязательным валидным `receipt` для существующего платежа с внешним идентификатором
- **THEN** система сохраняет возврат `INIT`, передаёт внешний идентификатор платежа и сумму в ChatClient, получает результат `create_refund` и возвращает сохранённый возврат в статусе `PENDING` или соответствующем терминальном статусе

#### Scenario: Refund creation is unavailable
- **WHEN** ChatClient сообщает, что `create_refund` недоступен, или MCP-инструмент возвращает ошибку
- **THEN** система сохраняет возврат `FAILED` с понятной причиной, не выполняет неявный fallback на другой транспорт и возвращает эту запись

#### Scenario: Payment is not eligible for refund
- **WHEN** платёж не найден для указанного владельца либо не имеет внешнего идентификатора провайдера
- **THEN** система возвращает ошибку и не создаёт возврат

### Requirement: Reconcile statuses only for pending records
Система SHALL возвращать сохранённый платёж или возврат без обращения к ChatClient, если его статус не равен `PENDING`; для записи `PENDING` система SHALL запросить актуальный статус через ChatClient и обновить сохранённую запись.

#### Scenario: Pending payment is refreshed
- **WHEN** владелец запрашивает статус платежа, сохранённого в `PENDING`
- **THEN** система передаёт операцию в ChatClient для вызова `get_payment`, преобразует статус провайдера в локальный статус и сохраняет обновлённые статус, внешние данные и временную метку

#### Scenario: Terminal record is returned from the database
- **WHEN** владелец запрашивает статус платежа или возврата в статусе `INIT`, `SUCCEEDED` или `FAILED`
- **THEN** система возвращает сохранённое значение и не вызывает ChatClient

#### Scenario: Status request fails
- **WHEN** ChatClient или MCP-инструмент статуса недоступен либо возвращает некорректный ответ
- **THEN** система не меняет сохранённый статус и сообщает об ошибке провайдера

### Requirement: Require structured ChatClient responses
Система SHALL требовать от ChatClient структурированный JSON с результатом MCP-инструмента и SHALL NOT принимать свободный текст модели за успешный платёжный результат.

#### Scenario: Valid structured response is returned
- **WHEN** ChatClient возвращает JSON с идентификатором, статусом и суммой платежа или возврата
- **THEN** система использует эти поля для обновления локальной записи

#### Scenario: Response is not valid JSON or is incomplete
- **WHEN** ChatClient возвращает свободный текст либо JSON без обязательных полей
- **THEN** операция создания сохраняет `FAILED`, операция статуса сообщает об ошибке протокола, а неполные данные не сохраняются как успешный результат

### Requirement: Normalize YooKassa statuses and amounts
Система SHALL преобразовывать статусы YooKassa в локальные значения `PENDING`, `SUCCEEDED` и `FAILED` и SHALL преобразовывать локальную сумму и код валюты в десятичную строку MCP и обратно без потери точности.

#### Scenario: Provider status is terminal
- **WHEN** YooKassa сообщает `succeeded` или `canceled`
- **THEN** локальная запись получает соответственно `SUCCEEDED` или `FAILED`

#### Scenario: Provider is still processing
- **WHEN** YooKassa сообщает `pending` или `waiting_for_capture`
- **THEN** локальная запись остаётся или становится `PENDING`

#### Scenario: Provider returns an unknown status
- **WHEN** результат MCP содержит статус, которого нет в поддерживаемом словаре
- **THEN** система не изменяет сохранённый статус и сообщает об ошибке протокола провайдера

### Requirement: Preserve idempotent create behavior
Система SHALL связывать `idempotencyKey` с типом сущности, владельцем и агрегатором; повторный create с тем же ключом и тем же payload SHALL возвращать сохранённую запись без повторного обращения к ChatClient, а другое payload SHALL отклоняться как конфликт.

#### Scenario: Same create request is repeated
- **WHEN** повторный create приходит с тем же ключом и теми же параметрами, что и сохранённая запись
- **THEN** система возвращает сохранённый платёж или возврат без создания дубля и без нового вызова ChatClient

#### Scenario: Idempotency key is reused with different data
- **WHEN** тот же ключ используется с другой суммой, описанием или платежом
- **THEN** система возвращает ошибку конфликта и не изменяет существующую запись

### Requirement: Keep provider credentials and raw errors out of responses
Система SHALL NOT включать MCP-токен, API-ключ модели, заголовок авторизации или необработанный ответ провайдера с секретами в A2A-ответы, сохранённые ошибки или логи.

#### Scenario: ChatClient or MCP request fails
- **WHEN** ChatClient или MCP-клиент сообщает об ошибке
- **THEN** сохранённые `errorDetails` и ответ A2A содержат только безопасное описание ошибки и не содержат токен, API-ключ или заголовок `Authorization`
