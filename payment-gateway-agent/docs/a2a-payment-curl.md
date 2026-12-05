# A2A Payment Curl

Примеры вызовов `payment-gateway-agent` для создания платежа, проверки его статуса, создания возврата и проверки статуса возврата. Примеры используют A2A v0.3 (`A2A-Version: 0.3`) и JSON-RPC метод `message/send`. Для этого формата сообщение обязательно содержит `kind: "message"`, а payload skill передаётся в `parts[0]` с `kind: "data"`.

## Предварительные условия

- Java 21 и зависимости проекта установлены.
- Агент запущен на `http://localhost:8081`.
- Для реального вызова ЮKassa заданы `YOO_KASSA_SHOP_ID`, `YOO_KASSA_MCP_TOKEN` и `MY_DEEPSEEK_API_KEY`.
- Для проверки маршрутизации без реальных ключей можно указать непустые placeholder-значения. В этом случае create-операции вернут сохраняемую сущность `FAILED`; это не является live-проверкой ЮKassa.

```powershell
$env:JAVA_HOME = 'C:\Users\User\.jdks\graalvm-jdk-21.0.5'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:YOO_KASSA_SHOP_ID = 'smoke-shop-id'
$env:YOO_KASSA_MCP_TOKEN = 'smoke-mcp-token'
$env:MY_DEEPSEEK_API_KEY = 'smoke-model-key'
.\gradlew.bat :payment-gateway-agent:bootRun
```

В Windows JSON лучше записывать во временный UTF-8 файл: PowerShell может испортить кириллицу или кавычки при inline-аргументе. Все примеры ниже используют `--data-binary "@payload.json"`.

```powershell
$Base = 'http://localhost:8081/payment-gateway-agent/a2a'
```

## Agent Card

```powershell
curl.exe -sS "$Base/card"
```

Карточка содержит четыре skill: `create_payment`, `get_payment_status`, `create_refund`, `get_refund_status`.

## Как читать ответ

Успешный JSON-RPC ответ имеет вид:

```json
{
  "jsonrpc": "2.0",
  "id": "create-payment-1",
  "result": {
    "id": "TASK_ID",
    "contextId": "CONTEXT_ID",
    "status": {
      "state": "completed",
      "timestamp": "2026-12-05T12:31:47Z"
    },
    "artifacts": [
      {
        "artifactId": "ARTIFACT_ID",
        "parts": [
          {
            "kind": "data",
            "metadata": {},
            "data": {
              "id": "PAYMENT_ID",
              "userId": "user-1",
              "idempotencyKey": "payment-key-1",
              "paymentAggregatorId": "YOOKASSA",
              "paymentMethod": "bank_card",
              "confirmationUrl": null,
              "returnUrl": "https://example.test/return",
              "externalId": null,
              "status": "FAILED",
              "description": "Order 42",
              "amount": 1500,
              "currencyId": 643,
              "createdAt": 1764979200000,
              "updatedAt": 1764979201000,
              "errorDetails": "safe provider error"
            }
          }
        ]
      }
    ],
    "history": [],
    "kind": "task"
  }
}
```

`result.status.state` — это состояние A2A Task, а не статус платежа. Статус операции находится в `result.artifacts[0].parts[0].data.status`; идентификатор платежа или возврата — в `result.artifacts[0].parts[0].data.id`.

```powershell
$response = curl.exe -sS -H 'Content-Type: application/json' -H 'A2A-Version: 0.3' -H 'Accept: application/json' --data-binary "@$payloadPath" "$Base/" | ConvertFrom-Json
$data = $response.result.artifacts[0].parts[0].data
$data.id
$data.status
```

## create_payment

```powershell
$payloadPath = Join-Path $env:TEMP 'a2a-create-payment.json'
@'
{
  "jsonrpc": "2.0",
  "id": "create-payment-1",
  "method": "message/send",
  "params": {
    "message": {
      "kind": "message",
      "role": "user",
      "messageId": "msg-create-payment-1",
      "parts": [
        {
          "kind": "data",
          "data": {
            "skill": "create_payment",
            "userId": "user-1",
            "paymentAggregatorId": "YOOKASSA",
            "idempotencyKey": "payment-key-20261205-1",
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
        }
      ]
    }
  }
}
'@ | Set-Content -LiteralPath $payloadPath -Encoding UTF8

curl.exe -sS -H 'Content-Type: application/json' -H 'A2A-Version: 0.3' -H 'Accept: application/json' --data-binary "@$payloadPath" "$Base/"
```

Повторный вызов с тем же `userId`, `paymentAggregatorId`, `idempotencyKey`, `amount` и `description` возвращает сохранённую запись без нового вызова ChatClient. Другое описание или сумма с тем же ключом возвращают конфликт идемпотентности.

## get_payment_status

Замените `PAYMENT_ID` на `data.id` из ответа `create_payment`. Для `PENDING` агент вызывает `get_payment` через ChatClient; для `INIT`, `SUCCEEDED` и `FAILED` возвращает сохранённое значение из БД.

```powershell
$payloadPath = Join-Path $env:TEMP 'a2a-get-payment.json'
@'
{
  "jsonrpc": "2.0",
  "id": "get-payment-1",
  "method": "message/send",
  "params": {
    "message": {
      "kind": "message",
      "role": "user",
      "messageId": "msg-get-payment-1",
      "parts": [
        {
          "kind": "data",
          "data": {
            "skill": "get_payment_status",
            "paymentId": "PAYMENT_ID",
            "userId": "user-1",
            "paymentAggregatorId": "YOOKASSA"
          }
        }
      ]
    }
  }
}
'@ | Set-Content -LiteralPath $payloadPath -Encoding UTF8

curl.exe -sS -H 'Content-Type: application/json' -H 'A2A-Version: 0.3' -H 'Accept: application/json' --data-binary "@$payloadPath" "$Base/"
```

## create_refund

Замените `PAYMENT_ID` на внутренний идентификатор платежа, принадлежащего тому же `userId` и агрегатору. Платёж должен иметь `externalId` от ЮKassa; иначе создаётся и возвращается `Refund` со статусом `FAILED`.

```powershell
$payloadPath = Join-Path $env:TEMP 'a2a-create-refund.json'
@'
{
  "jsonrpc": "2.0",
  "id": "create-refund-1",
  "method": "message/send",
  "params": {
    "message": {
      "kind": "message",
      "role": "user",
      "messageId": "msg-create-refund-1",
      "parts": [
        {
          "kind": "data",
          "data": {
            "skill": "create_refund",
            "userId": "user-1",
            "paymentAggregatorId": "YOOKASSA",
            "idempotencyKey": "refund-key-20261205-1",
            "paymentId": "PAYMENT_ID",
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
        }
      ]
    }
  }
}
'@ | Set-Content -LiteralPath $payloadPath -Encoding UTF8

curl.exe -sS -H 'Content-Type: application/json' -H 'A2A-Version: 0.3' -H 'Accept: application/json' --data-binary "@$payloadPath" "$Base/"
```

Если MCP-инструмент `create_refund` недоступен или аккаунт запрещает возвраты, ответ не маскируется под успешный: в `data` будет `status: "FAILED"` и безопасная причина в `errorDetails`. A2A Task при этом может остаться `completed`, потому что артефакт с записью возврата сформирован.

## get_refund_status

Замените `REFUND_ID` на `data.id` из ответа `create_refund`.

```powershell
$payloadPath = Join-Path $env:TEMP 'a2a-get-refund.json'
@'
{
  "jsonrpc": "2.0",
  "id": "get-refund-1",
  "method": "message/send",
  "params": {
    "message": {
      "kind": "message",
      "role": "user",
      "messageId": "msg-get-refund-1",
      "parts": [
        {
          "kind": "data",
          "data": {
            "skill": "get_refund_status",
            "refundId": "REFUND_ID",
            "userId": "user-1",
            "paymentAggregatorId": "YOOKASSA"
          }
        }
      ]
    }
  }
}
'@ | Set-Content -LiteralPath $payloadPath -Encoding UTF8

curl.exe -sS -H 'Content-Type: application/json' -H 'A2A-Version: 0.3' -H 'Accept: application/json' --data-binary "@$payloadPath" "$Base/"
```

Для `PENDING` выполняется `get_refund` через ChatClient; для `INIT`, `SUCCEEDED` и `FAILED` возвращается сохранённое значение без обращения к модели.

## Пример ошибки

Невалидный JSON-RPC отклоняется до исполнения skill:

```powershell
$payloadPath = Join-Path $env:TEMP 'a2a-malformed.json'
Set-Content -LiteralPath $payloadPath -Value 'not-json' -Encoding UTF8
curl.exe -sS -H 'Content-Type: application/json' -H 'A2A-Version: 0.3' -H 'Accept: application/json' --data-binary "@$payloadPath" "$Base/"
```

Ответ:

```json
{"jsonrpc":"2.0","error":{"code":-32700,"message":"Not a JSON Object: \"not-json\""}}
```

Логическая ошибка executor (например, неизвестный `skill` или невалидный UUID) в A2A v0.3 возвращается как Task со статусом `failed` и пустыми `artifacts`. HTTP-статус при этом остаётся `200`:

```json
{
  "jsonrpc": "2.0",
  "id": "unknown-skill-1",
  "result": {
    "id": "TASK_ID",
    "status": {
      "state": "failed",
      "timestamp": "2026-12-05T12:32:09Z"
    },
    "artifacts": [],
    "history": [],
    "kind": "task"
  }
}
```

## Дополнительные поля

Для `create_payment` и `create_refund` поддерживается необязательный объект `receipt` в формате MCP-инструмента ЮKassa. Он передаётся модели без изменения вложенных полей. В тестовом магазине ЮKassa отправка чеков включена, поэтому без `receipt` создание платежа или возврата может завершиться `FAILED` с провайдерской ошибкой `receipt is missing or illegal`.

Перед сохранением `INIT` агент проверяет, что в `receipt.customer` указан `email` или `phone`, а `receipt.items` содержит хотя бы один товар. Сохранённый способ оплаты и субаккаунт (`payment_method_id`, `gateway_id`) в A2A-контракт не добавлены.

## Live smoke test 2026-12-05

Проверка выполнена с реальными `YOO_KASSA_SHOP_ID`, `YOO_KASSA_MCP_TOKEN` и `MY_DEEPSEEK_API_KEY`, без вывода значений секретов.

| Шаг | Результат |
| --- | --- |
| `create_payment` с `receipt` | `PENDING`, внутренний id `4a40a968-a113-4db4-8c94-2456dde29dd1`, внешний id `32a623ed-000f-5001-8000-1f504a516ad4`, `confirmationUrl` получен |
| `get_payment_status` дважды | Оба ответа вернули тот же внутренний и внешний id; платёж остался `PENDING`, `updatedAt` обновлялся при сверке |
| `create_refund` с `receipt` | Сохранён `FAILED`, внутренний id `8f57dfe9-da84-4741-8e74-6cfcc276a6fc`; ЮKassa отклонила возврат, потому что платёж ещё не получен |
| `get_refund_status` дважды | Оба ответа вернули сохранённый `FAILED` с одинаковым `updatedAt`, без изменения записи |
| Повторный `create_payment` и `create_refund` с теми же ключами | Вернулись те же внутренние id без создания новых записей |

Отдельно проверено, что без `receipt` тестовый магазин возвращает провайдерскую ошибку `invalid_request: receipt is missing or illegal`; поэтому для live-вызовов в тестовом магазине передавайте `receipt`.
