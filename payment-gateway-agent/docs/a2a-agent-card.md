# A2A Agent Card

`payment-gateway-agent` публикует A2A Agent Card и выполняет четыре детерминированные операции: создание платежа, чтение статуса платежа, создание возврата и чтение статуса возврата. Поле `skill` в JSON-запросе напрямую выбирает A2A-операцию. Внутри платёжного шлюза операции с ЮKassa выполняются моделью через `ChatClient` и зарегистрированные MCP-инструменты; A2A-клиент не вызывает MCP напрямую.

Архитектурная схема mTLS-доверия, авторизации по CN и агрегаторам, маршрутизации через MCP/REST и сценариев ассистента подбора товаров: [payment-gateway-integration-architecture.md](payment-gateway-integration-architecture.md). Готовые `curl`-вызовы: [a2a-payment-curl.md](a2a-payment-curl.md).

## Публичные адреса

- Карточка: `GET http://localhost:8081/payment-gateway-agent/a2a/card`.
- A2A endpoint: `http://localhost:8081/payment-gateway-agent/a2a/`.
- Базовый путь задаётся `spring.webflux.base-path`.
- Публичный URL карточки задаётся `payment-gateway.agent.public-url` или переменной окружения `PAYMENT_GATEWAY_AGENT_PUBLIC_URL`.

## Формат запросов и ответов

Запрос передаётся как A2A `DataPart` с JSON-объектом либо как единственный `TextPart`, содержащий тот же JSON. Обязательное поле `skill` выбирает операцию; остальные поля являются параметрами skill.

Успешный ответ возвращается как `DataPart`. В `data` находится полная структура `Payment` или `Refund`.

Ошибки валидации, отсутствующей сущности и конфликта идемпотентности внутри исполнителя преобразуются в `A2AError`. В A2A v0.3 HTTP-транспорт возвращает такую ошибку как Task со статусом `failed`; текст ошибки может отсутствовать в ответе. Синтаксически некорректный JSON отклоняется стандартной JSON-RPC ошибкой `-32700`. Ошибки create-операций после сохранения `INIT` возвращаются как сущность `FAILED`, а не как `A2AError`.

## Интеграция с ЮKassa

- `YooKassaPaymentAggregator` не вызывает `McpAsyncClient` напрямую. Он формирует операционный prompt и передаёт его в `paymentGatewayChatClient`.
- `PaymentGatewayChatClientConfig` регистрирует MCP-инструменты ЮKassa и подключает системный промпт `gateway_system_prompt.st`.
- Разрешённые инструменты: `create_payment`, `get_payment`, `create_refund`, `get_refund`.
- Для create-операций запись сначала сохраняется в БД со статусом `INIT`. После ответа модели и MCP та же запись обновляется до `PENDING`, `SUCCEEDED` или `FAILED`.
- Для статусов `INIT`, `SUCCEEDED` и `FAILED` значение возвращается из БД без обращения к модели. Только `PENDING` запускает сверку через `ChatClient` и инструмент `get_payment` или `get_refund`.
- Если модель, MCP-инструмент или разбор JSON завершаются ошибкой при создании, запись сохраняется как `FAILED` с безопасным `errorDetails`. Для чтения статуса при ошибке сохранённый статус не меняется.

## Статусы

| Локальный статус | Значение |
| --- | --- |
| `INIT` | Запись создана до обращения к модели; внешний идентификатор провайдера отсутствует |
| `PENDING` | ЮKassa приняла операцию; статус можно сверять повторно |
| `SUCCEEDED` | Операция успешно завершена |
| `FAILED` | Операция завершилась ошибкой или отменена |

Ответы ЮKassa `pending` и `waiting_for_capture` отображаются в `PENDING`, `succeeded` — в `SUCCEEDED`, `canceled` — в `FAILED`.

## Общие правила

- `userId` и `paymentAggregatorId` обязательны во всех четырёх операциях.
- Для ЮKassa используйте `paymentAggregatorId = "YOOKASSA"`.
- Значения `userId`, `paymentAggregatorId` и `idempotencyKey` не должны быть пустыми.
- `userId` передаётся клиентом и в текущей версии не подтверждается аутентификацией.
- Чтение платежа или возврата выполняется только при совпадении `userId` и `paymentAggregatorId` с сохранённой записью. Чужая и несуществующая запись одинаково считаются не найденными.
- Неизвестный `paymentAggregatorId` отклоняется как ошибка входных данных.

## `create_payment`

Создаёт платёж через `ChatClient` и MCP-инструмент `create_payment`. Поля `paymentMethod`, `confirmationUrl`, `returnUrl` и `currencyId` берутся из конфигурации агрегатора. До вызова модели сохраняется запись `INIT`; после успешного ответа возвращается та же запись в статусе `PENDING` (или терминальном статусе провайдера), после ошибки — в `FAILED`.

Обязательные параметры: `userId`, `paymentAggregatorId`, `idempotencyKey`, `amount`, `description`. Необязательный `receipt` передаётся в MCP без изменения состава вложенных полей; используйте схему `create_payment` из документации ЮKassa. Тестовый магазин ЮKassa требует чек, поэтому для live-вызовов `receipt` обычно обязателен.

Пример запроса:

```json
{
  "skill": "create_payment",
  "userId": "user-1",
  "paymentAggregatorId": "YOOKASSA",
  "idempotencyKey": "payment-key-1",
  "amount": 1500,
  "description": "Order 42",
  "receipt": {
    "customer": {
      "email": "customer@example.test"
    },
    "internet": true,
    "items": [
      {
        "amount": {
          "value": "15.00",
          "currency": "RUB"
        },
        "description": "Order 42",
        "measure": "piece",
        "payment_mode": "full_prepayment",
        "payment_subject": "service",
        "quantity": 1,
        "vat_code": 1
      }
    ],
    "tax_system_code": 1
  }
}
```

Пример полного ответа `Payment`:

```json
{
  "id": "11111111-1111-1111-1111-111111111111",
  "userId": "user-1",
  "idempotencyKey": "payment-key-1",
  "paymentAggregatorId": "YOOKASSA",
  "paymentMethod": "bank_card",
  "confirmationUrl": "https://example.test/confirm",
  "returnUrl": "https://example.test/return",
  "externalId": "payment-12345678-1234-1234-1234-123456789abc",
  "status": "PENDING",
  "description": "Order 42",
  "amount": 1500,
  "currencyId": 643,
  "createdAt": 1764979200000,
  "updatedAt": 1764979201000,
  "errorDetails": null
}
```

При ошибке модели или MCP ответ содержит ту же структуру с `externalId: null`, `status: "FAILED"` и безопасным текстом в `errorDetails`.

## `get_payment_status`

Возвращает полную структуру `Payment`, включая текущий статус. Пользователь и агрегатор должны совпадать с исходным платежом.

- Для `PENDING` выполняется `ChatClient` с инструментом `get_payment`; результат обновляет ту же запись.
- Для `INIT`, `SUCCEEDED` и `FAILED` возвращается сохранённое значение без обращения к модели.

Обязательные параметры: `paymentId`, `userId`, `paymentAggregatorId`.

```json
{
  "skill": "get_payment_status",
  "paymentId": "11111111-1111-1111-1111-111111111111",
  "userId": "user-1",
  "paymentAggregatorId": "YOOKASSA"
}
```

Ответ имеет структуру `Payment`, показанную для `create_payment`.

## `create_refund`

Создаёт возврат для платежа, принадлежащего тому же `userId` и `paymentAggregatorId`. Платёж должен иметь внешний идентификатор `externalId`, полученный от ЮKassa. До вызова `ChatClient` сохраняется возврат `INIT`; после ответа та же запись обновляется до `PENDING` или терминального статуса. `description` сохраняется в поле `reason`.

Если у платежа нет `externalId`, инструмент `create_refund` недоступен или MCP вернул ошибку, создаётся и возвращается запись `Refund` со статусом `FAILED` и понятным `errorDetails`. Неявного fallback на REST нет.

Обязательные параметры: `userId`, `paymentAggregatorId`, `idempotencyKey`, `paymentId`, `amount`, `description`. Необязательный `receipt` используется для чека возврата и передаётся в MCP без изменения состава вложенных полей. Если отправка чеков включена, сумма и состав товаров в чеке возврата должны соответствовать возврату.

```json
{
  "skill": "create_refund",
  "userId": "user-1",
  "paymentAggregatorId": "YOOKASSA",
  "idempotencyKey": "refund-key-1",
  "paymentId": "11111111-1111-1111-1111-111111111111",
  "amount": 500,
  "description": "Customer request",
  "receipt": {
    "customer": {
      "email": "customer@example.test"
    },
    "internet": true,
    "items": [
      {
        "amount": {
          "value": "5.00",
          "currency": "RUB"
        },
        "description": "Customer request",
        "measure": "piece",
        "payment_mode": "full_prepayment",
        "payment_subject": "service",
        "quantity": 1,
        "vat_code": 1
      }
    ],
    "tax_system_code": 1
  }
}
```

Пример полного ответа `Refund`:

```json
{
  "id": "22222222-2222-2222-2222-222222222222",
  "userId": "user-1",
  "idempotencyKey": "refund-key-1",
  "paymentAggregatorId": "YOOKASSA",
  "paymentId": "11111111-1111-1111-1111-111111111111",
  "externalId": "refund-12345678-1234-1234-1234-123456789abc",
  "status": "PENDING",
  "amount": 500,
  "reason": "Customer request",
  "createdAt": 1764979200000,
  "updatedAt": 1764979201000,
  "errorDetails": null
}
```

### Если `create_refund` недоступен

Набор инструментов MCP-аккаунта может не содержать `create_refund` либо аккаунт может запрещать возвраты. В этом случае A2A-вызов не маскируется под успешный: возвращается `Refund` со статусом `FAILED`, `externalId: null`, а `errorDetails` объясняет недоступность инструмента или ошибку провайдера.

## `get_refund_status`

Возвращает полную структуру `Refund` с текущим статусом.

- Для `PENDING` выполняется `ChatClient` с инструментом `get_refund`; результат обновляет ту же запись.
- Для `INIT`, `SUCCEEDED` и `FAILED` возвращается сохранённое значение без обращения к модели.

Обязательные параметры: `refundId`, `userId`, `paymentAggregatorId`.

```json
{
  "skill": "get_refund_status",
  "refundId": "22222222-2222-2222-2222-222222222222",
  "userId": "user-1",
  "paymentAggregatorId": "YOOKASSA"
}
```

Ответ имеет структуру `Refund`, показанную для `create_refund`.

## Идемпотентность

`idempotencyKey` обязателен для `create_payment` и `create_refund`; операции чтения ключ не принимают.

Ключ уникален в scope `userId + paymentAggregatorId + тип сущности`. Платежи и возвраты проверяются независимо.

- Повторный create с тем же ключом и тем же payload возвращает ранее сохранённые `Payment` или `Refund` без вызова модели и без создания дубля.
- Для платежа payload считается тем же при совпадении `amount` и `description`.
- Для возврата payload считается тем же при совпадении `paymentId`, `amount` и `description`.
- Повторное использование ключа с другим payload возвращает ошибку конфликта и не изменяет сохранённую запись.
- Одновременные одинаковые запросы защищены уникальным ограничением БД; второй запрос возвращает существующую запись либо конфликт.

## Дополнительные поля запроса

Для `create_payment` и `create_refund` добавлен необязательный объект `receipt` в формате MCP-инструмента ЮKassa. Он содержит `customer`, `internet`, `items` и `tax_system_code`; вложенные поля товара (`amount`, `description`, `measure`, `payment_mode`, `payment_subject`, `quantity`, `vat_code`) передаются в модель без переименования и без подстановки выдуманных значений.

Агент проверяет наличие `receipt.customer.email` или `receipt.customer.phone` и непустой `receipt.items` до сохранения `INIT`. Остальные обязательные поля чека проверяет ЮKassa. Сохранённый способ оплаты и субаккаунт (`payment_method_id`, `gateway_id`) в A2A-контракт не добавлены.

## Ошибки

Коды ниже описывают внутреннее отображение исключений исполнителя в `A2AError`. В A2A v0.3 ошибка исполнителя видна как Task со статусом `failed`; текущий HTTP-мост может не передавать `A2AError.message`, поэтому для диагностики используйте серверные логи. Невалидный JSON-RPC отклоняется до исполнителя отдельной ошибкой разбора.

| Код | Значение | Типичные причины |
| --- | --- | --- |
| `-32700` | JSON parse error | Тело запроса не является JSON-объектом |
| `-32602` | Invalid params | Неизвестный или отсутствующий `skill`, невалидный UUID, пустые обязательные поля, неположительный `amount`, неизвестный агрегатор |
| `-32004` | Not found | Платёж или возврат не существует либо не принадлежит указанному `userId`/агрегатору |
| `-32009` | Idempotency conflict | `idempotencyKey` уже использован с другим payload |
| `-32603` | Internal error | Непредвиденная ошибка платежного шлюза, включая недоступность модели при сверке `PENDING` |

Для любого `A2AError` ответ не содержит частично созданную сущность. Неизвестный skill и ошибки разбора запроса не вызывают операции записи.

Ошибки create-операций после сохранения `INIT` не возвращаются как `A2AError`: клиент получает сохранённую сущность `FAILED`, чтобы у него оставался внутренний `id` для аудита и повторного чтения. При этом A2A Task может иметь статус `completed`, потому что артефакт с сущностью был успешно сформирован.

## Конфигурация агрегатора

Агрегаторы и defaults платежа задаются в `application.yaml`:

```yaml
spring:
  webflux:
    base-path: /payment-gateway-agent/a2a

payment-gateway:
  agent:
    public-url: ${PAYMENT_GATEWAY_AGENT_PUBLIC_URL:http://localhost:8081/payment-gateway-agent/a2a/}
  yookassa:
    mcp:
      url: https://mcp.yookassa.ru/hackathon
      shop-id: ${YOO_KASSA_SHOP_ID}
      token: ${YOO_KASSA_MCP_TOKEN}
  aggregators:
    YOOKASSA:
      payment-method: bank_card
      confirmation-url: ${YOOKASSA_CONFIRMATION_URL:https://example.test/confirm}
      return-url: ${YOOKASSA_RETURN_URL:https://example.test/return}
      currency-id: 643
```

`YOOKASSA` является ключом агрегатора и должен передаваться в `paymentAggregatorId` без изменения регистра. Для добавления нового агрегатора достаточно добавить запись в `payment-gateway.aggregators`; все четыре поля defaults обязательны для создания платежа.
