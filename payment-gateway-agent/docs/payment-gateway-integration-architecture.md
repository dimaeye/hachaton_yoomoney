# Архитектура интеграции платёжного шлюза

Документ описывает целевую схему взаимодействия `assistant-agent` с A2A-сервисом `payment-gateway-api` (в текущем репозитории — модуль `payment-gateway-agent`): Agent Card, mTLS-доверие и авторизацию по CN, маршрутизацию к агрегаторам через MCP/REST и сценарии ассистента подбора товаров.

## 1. Статус документа и границы

Схема разделяет текущую реализацию и целевую архитектуру. В текущем коде уже есть A2A Agent Card, четыре операции и model-assisted интеграция `YOOKASSA` через `ChatClient` и MCP-инструменты `create_payment`, `get_payment`, `create_refund`, `get_refund`. mTLS-проверка цепочки, маппинг CN, ACL по агрегаторам, REST-коннекторы для остальных агрегаторов и ассистент подбора товаров ещё не реализованы; для них потребуются отдельные изменения.

`YOOKASSA` — публичный `paymentAggregatorId` для ЮKassa. Историческое имя YooMoney сохраняется только в Kotlin-пакете `ru.yoomoney.hackathon` и не используется как ключ агрегатора.

### Текущее и целевое состояние

| Элемент | Сейчас | Целевая схема |
| --- | --- | --- |
| Вход в платёжный шлюз | A2A JSON-RPC без описанного mTLS-контура | mTLS с проверкой цепочки, CN-маппингом и ACL |
| Agent Card | Четыре skills, JSON-режимы и URL endpoint | Дополнительно объявляет `mutualTLS`; не содержит ACL и секретов |
| Агрегаторы | `YOOKASSA` и defaults в конфигурации | `YOOKASSA` (ЮKassa) через ChatClient и MCP; остальные N агрегаторов через REST |
| Статусы | `INIT`/`PENDING`/`SUCCEEDED`/`FAILED`; `PENDING` сверяется через ChatClient, терминальные статусы читаются из БД | Чтение сохранённой записи и сверка незавершённых операций с агрегатором |
| Клиенты | Внешние A2A-агенты | Ассистент подбора товаров с отдельным сертификатом и ограниченными правами |

## 2. Основной поток и компонентная схема

### 2.1. Основной поток

```text
┌──────────────────┐    A2A + mTLS    ┌───────────────────────────────┐    MCP    ┌──────────────────────┐
│  assistant-agent │ ───────────────▶ │      payment-gateway-api      │ ────────▶ │  MCP YOOKASSA        │
│  подбор товаров  │                  │ (модуль payment-gateway-agent)│           │  (ЮKassa)            │
└──────────────────┘                  └───────────────────────────────┘           └──────────────────────┘
```

### 2.2. Детальная компонентная схема

```text
┌──────────────┐
│ Пользователь │
└──────┬───────┘
       ▼
┌──────────────────┐   A2A + mTLS   ┌────────────────────────────────────┐
│ assistant-agent  │ ─────────────▶ │ payment-gateway-api                │
│ подбор товаров   │                │ - Agent Card / A2A JSON-RPC        │
└──────────────────┘                │ - mTLS chain / EKU / revocation    │
                                    │ - CN -> registry -> aggregator ACL │
                                    │ - PaymentGatewayService            │
                                    │       │ read/write                 │
                                    │       ▼                            │
                                    │ - Payments / Refunds DB            │
                                    └───────────────┬────────────────────┘
                                                    │
                              ┌─────────────────────┴─────────────────────┐
                              │ MCP                                       │ REST
                              ▼                                           ▼
                   ┌──────────────────────┐                  ┌──────────────────────┐
                   │ MCP YOOKASSA (ЮKassa)│                  │ N агрегаторов REST    │
                   └──────────────────────┘                  └──────────────────────┘
```

Карточка может отдаваться по обычному HTTPS, если не содержит секретов и ACL. Если политика безопасности требует закрытого discovery, mTLS применяется и к `GET /card`. A2A-операции всегда защищены mTLS.

## 3. A2A Agent Card

Agent Card отвечает на вопросы «что умеет агент» и «как безопасно установить соединение». Он не является средством авторизации: права конкретного агента на агрегатор проверяются на сервере после mTLS-сессии.

Фрагмент целевой карточки:

```json
{
  "name": "Payment Gateway Agent",
  "description": "A2A payment gateway for payments, refunds and their statuses.",
  "version": "1.0.0",
  "url": "https://payments.example.com/payment-gateway-agent/a2a/",
  "supportedInterfaces": [
    {
      "protocolBinding": "JSONRPC",
      "url": "https://payments.example.com/payment-gateway-agent/a2a/"
    }
  ],
  "capabilities": {
    "streaming": false,
    "pushNotifications": false
  },
  "defaultInputModes": ["application/json"],
  "defaultOutputModes": ["application/json"],
  "securitySchemes": {
    "mtls": {
      "type": "mutualTLS",
      "description": "Client certificate issued by the payment platform trust anchor is required."
    }
  },
  "securityRequirements": [
    {
      "mtls": []
    }
  ],
  "skills": [
    {
      "id": "create_payment",
      "name": "Create payment",
      "description": "Creates a payment and returns the full Payment.",
      "tags": ["payments", "refunds", "payment-gateway"]
    },
    {
      "id": "get_payment_status",
      "name": "Get payment status",
      "description": "Returns the full Payment with its current status.",
      "tags": ["payments", "refunds", "payment-gateway"]
    },
    {
      "id": "create_refund",
      "name": "Create refund",
      "description": "Creates a refund for an owned payment and returns the full Refund.",
      "tags": ["payments", "refunds", "payment-gateway"]
    },
    {
      "id": "get_refund_status",
      "name": "Get refund status",
      "description": "Returns the full Refund with its current status.",
      "tags": ["payments", "refunds", "payment-gateway"]
    }
  ]
}
```

Контракт skills остаётся прежним: поле `skill` выбирает операцию; `userId` и `paymentAggregatorId` обязательны; create-операции требуют `idempotencyKey`. Полные примеры запросов и ответов приведены в [a2a-agent-card.md](a2a-agent-card.md).

| Skill | Обязательные параметры | Результат |
| --- | --- | --- |
| `create_payment` | `userId`, `paymentAggregatorId`, `idempotencyKey`, `amount`, `description` | Полная структура `Payment` |
| `get_payment_status` | `paymentId`, `userId`, `paymentAggregatorId` | Полная структура `Payment` |
| `create_refund` | `userId`, `paymentAggregatorId`, `idempotencyKey`, `paymentId`, `amount`, `description` | Полная структура `Refund` |
| `get_refund_status` | `refundId`, `userId`, `paymentAggregatorId` | Полная структура `Refund` |

## 4. mTLS, проверка цепочки и авторизация

### 4.1. Проверка входящего соединения

1. Терминировать TLS 1.3 и запросить клиентский сертификат.
2. Построить цепочку `leaf -> intermediate -> root` и проверить её до доверенного root/trust anchor; самоподписанный leaf не считается доверенным.
3. Проверить подпись каждого сертификата, срок действия, `basicConstraints`, `keyUsage` и `extendedKeyUsage = clientAuth`.
4. Проверить отзыв через OCSP/CRL или короткоживущие сертификаты; при недоступности проверки отзыва применять fail-closed.
5. Извлечь `CN`, нормализовать его и найти точное совпадение в allow-list реестре агентов. Не использовать префиксный или wildcard-матчинг.
6. Проверить, что агент активен и что ему разрешён запрошенный `paymentAggregatorId` и `skill`.
7. Только после этого передать запрос в `PaymentGatewayService`. Любая ошибка на шагах 1–6 завершает запрос до платёжной логики.

Дополнительно можно проверять SAN URI и согласованность SAN с CN; CN остаётся обязательным ключом маппинга по требованию задачи.

### 4.2. Схема принятия решения

```text
┌────────────────────┐
│ Client certificate │
└─────────┬──────────┘
          ▼
┌────────────────────────────┐   нет   ┌────────────────────┐
│ Цепочка до trust anchor?   │ ──────▶ │ 401/403, reject    │
└─────────┬──────────────────┘         └────────────────────┘
          │ да
          ▼
┌────────────────────────────┐   нет   ┌────────────────────┐
│ EKU clientAuth + revocation│ ──────▶ │ 401/403, reject    │
└─────────┬──────────────────┘         └────────────────────┘
          │ да
          ▼
┌────────────────────────────┐   нет   ┌────────────────────┐
│ CN найден в allow-list?    │ ──────▶ │ 401/403, reject    │
└─────────┬──────────────────┘         └────────────────────┘
          │ да
          ▼
┌────────────────────────────┐   нет   ┌──────────────────────┐
│ Агрегатор разрешён агенту? │ ──────▶ │ 403 aggregator       │
└─────────┬──────────────────┘         │ forbidden            │
          │ да                         └──────────────────────┘
          ▼
┌────────────────────────────┐
│ PaymentGatewayService      │
└────────────────────────────┘
```

### 4.3. Маппинг CN на агента и агрегаторы

Политика хранится на стороне платёжного шлюза в защищённой конфигурации или реестре, а не в Agent Card. Пример:

| CN | agentId | Разрешённые агрегаторы | Разрешённые skills |
| --- | --- | --- | --- |
| `product-selection-assistant` | `product-selection-assistant` | `YOOKASSA`, `AGGREGATOR_A` | `create_payment`, `get_payment_status`, `get_refund_status` |
| `merchant-backoffice` | `merchant-backoffice` | `YOOKASSA` | все четыре |
| `partner-agent-01` | `partner-agent-01` | `AGGREGATOR_N` | статусы |

Если агрегатор не разрешён, шлюз не обращается к агрегатору и не раскрывает, существует ли платёж у этого агрегатора. Фактические значения не публикуются в карточке и не должны попадать в клиентские приложения.

## 5. Маршрутизация агрегаторов

### 5.1. Единый контракт коннектора

`PaymentGatewayService` не должен знать про MCP или vendor-specific REST. Внутри шлюза используется единый порт:

```text
AggregatorConnector
  createPayment(command) -> AggregatorPaymentResult
  getPaymentStatus(query) -> AggregatorPaymentResult
  createRefund(command) -> AggregatorRefundResult
  getRefundStatus(query) -> AggregatorRefundResult
```

`PaymentGatewayService` сохраняет платежи и возвраты в БД и читает их оттуда; `AggregatorConnectorRouter` выбирает реализацию по `paymentAggregatorId`. Все коннекторы маппят канонические `Payment`/`Refund` в vendor-модель и обратно, а также нормализуют статусы и ошибки.

```text
┌────────────────────────┐
│ PaymentGatewayService  │
└───────┬───────────┬────┘
        │ read/write│ operation
        ▼           ▼
┌────────────────┐  ┌──────────────────────────┐
│ Payments /     │  │ AggregatorConnector      │
│ Refunds DB     │  └───────┬────────────┬─────┘
└────────────────┘          │ MCP        │ REST
                            ▼            ▼
                  ┌──────────────────┐  ┌──────────────────┐
                  │ YooKassaMcp      │  │ RestAggregator   │
                  │ Connector        │  │ Connector        │
                  └────────┬─────────┘  └────┬────────┬────┘
                           ▼                 ▼        ▼
                  ┌──────────────────┐  ┌─────────┐ ┌─────────┐
                  │ MCP YOOKASSA     │  │ Adapter │ │ Adapter │
                  │ (ЮKassa)         │  │ A       │ │ N       │
                  └──────────────────┘  └─────────┘ └─────────┘
```

### 5.2. MCP YOOKASSA (ЮKassa)

- `YooKassaPaymentAggregator` передаёт операцию в `ChatClient`; зарегистрированные MCP-инструменты `create_payment`, `get_payment`, `create_refund` и `get_refund` выбираются моделью по операционному prompt. Прямой вызов `McpAsyncClient.tool(...).call()` из агрегатора не выполняется.
- MCP-транспорт защищён HTTPS; service-to-service аутентификация выполняется по требованиям MCP-сервера (mTLS и/или OAuth2/API key). Секреты хранятся только в secret store платёжного шлюза.
- `idempotencyKey` передаётся в MCP-вызов, если MCP-сервер его поддерживает; иначе шлюз хранит ключ у себя и не создаёт дубль при повторе.
- Create-операция сначала сохраняет запись `INIT`, затем обновляет ту же строку результатом модели/MCP. Read-операция вызывает ChatClient только для `PENDING`; остальные статусы возвращаются из БД.

### 5.3. Остальные N агрегаторов через REST

- `RestAggregatorConnector` реализует общий контракт и выбирает vendor adapter по `paymentAggregatorId`.
- Adapter задаёт base URL, TLS-профиль, схему аутентификации, формат idempotency header, маппинг статусов и ошибок.
- Для каждого адаптера обязательны таймауты, ограничение размера ответа, circuit breaker и логирование correlation id без секретов и полных платёжных данных.
- Список N агрегаторов остаётся конфигурационным; добавление агрегатора не должно менять A2A-контракт.

### 5.4. Ошибки и повторы

| Ситуация | Поведение |
| --- | --- |
| Невалидная цепочка или неизвестный CN | 401/403, A2A handler не вызывается |
| Агрегатор не разрешён агенту | 403 до вызова коннектора |
| Неизвестный `paymentAggregatorId` | Ошибка валидации входных данных |
| Таймаут MCP/REST на read | Ограниченный retry с backoff; при исчерпании — временная ошибка |
| Таймаут MCP/REST на create | Запись переводится в `FAILED`; повтор только с тем же idempotency key и без создания дубля |
| Отказ агрегатора | Платёж/возврат сохраняется с доменным статусом и `errorDetails`, а не маскируется под `-32603` |
| Конфликт idempotency key | Существующая семантика `-32009` |

Ассистент не обращается к ЮKassa MCP или REST-агрегаторам напрямую: все платёжные операции проходят через платёжный шлюз, который применяет mTLS-аутентификацию, ACL и идемпотентность.

## 6. Ассистент подбора товаров

Ассистент подбора товаров — отдельный агент с собственным клиентским сертификатом. Он аутентифицирует пользователя в своём канале, выбирает товар и агрегатор, формирует `idempotencyKey` и вызывает платёжный шлюз по A2A.

mTLS аутентифицирует ассистента, но не конечного пользователя. Шлюз по-прежнему проверяет владельца платежа по `userId` и `paymentAggregatorId`; для усиления модели можно передавать подписанный user assertion, но это отдельное развитие контракта.

### 6.1. Покупка товара

```mermaid
sequenceDiagram
    autonumber
    actor U as Пользователь
    participant PSA as assistant-agent
    participant GW as payment-gateway-api
    participant REG as Agent registry
    participant ACL as Aggregator ACL
    participant SVC as PaymentGatewayService
    participant DB as Payments / Refunds
    participant R as Connector router
    participant YK as MCP YOOKASSA
    participant REST as N агрегаторов REST

    U->>PSA: Хочу купить товар X
    PSA->>PSA: Выбрать SKU, сумму и idempotencyKey
    PSA->>GW: GET Agent Card по HTTPS
    GW-->>PSA: Agent Card: skills + securitySchemes
    PSA->>GW: TLS handshake + client certificate
    GW->>GW: Проверить цепочку, EKU, срок и revocation
    GW->>REG: CN -> agentId
    REG-->>GW: agentId или отказ
    PSA->>GW: A2A create_payment {userId, aggregator, ...}
    GW->>ACL: Разрешён ли aggregator и skill?
    alt Доступ запрещён
        GW-->>PSA: 403 / A2A error
    else Доступ разрешён
        GW->>SVC: Выполнить create_payment
        SVC->>DB: Сохранить INIT и idempotencyKey
        alt YOOKASSA (ЮKassa)
            SVC->>R: Выбрать MCP connector
            R->>YK: MCP create_payment
            YK-->>R: externalId и статус
        else Остальной агрегатор
            SVC->>R: Выбрать REST connector
            R->>REST: REST create payment
            REST-->>R: externalId и статус
        end
        SVC->>DB: Обновить externalId и статус
        SVC-->>GW: Payment
        GW-->>PSA: DataPart Payment
        PSA-->>U: Ссылка на подтверждение оплаты
    end
```

### 6.2. Проверка статуса платежа или возврата

```mermaid
sequenceDiagram
    autonumber
    actor U as Пользователь
    participant PSA as assistant-agent
    participant GW as payment-gateway-api
    participant SVC as PaymentGatewayService
    participant DB as Payments / Refunds
    participant R as Connector router

    U->>PSA: Какой статус платежа/возврата?
    PSA->>GW: mTLS + A2A get_payment_status или get_refund_status
    GW->>GW: Проверить CN, skill и aggregator ACL
    GW->>SVC: Выполнить owner-aware read
    SVC->>DB: Найти запись по id + userId + aggregator
    alt Запись найдена
        opt Статус устарел или PENDING
            SVC->>R: Запросить актуальный статус у агрегатора
            R-->>SVC: Нормализованный статус
        end
        SVC-->>GW: Payment или Refund
        GW-->>PSA: DataPart с текущим статусом
        PSA-->>U: Статус и детали
    else Запись отсутствует или чужая
        SVC-->>GW: not found
        GW-->>PSA: A2A error -32004
        PSA-->>U: Информация не найдена
    end
```

## 7. Риски и ограничения

- Компрометация CA или клиентского сертификата -> строгий trust anchor, короткоживущие сертификаты, revocation и отдельные сертификаты по средам.
- CN не является надёжным идентификатором без проверки цепочки -> CN используется только после полной проверки и точного allow-list; SAN добавляется как дополнительная проверка.
- MCP-сервер YOOKASSA (ЮKassa) или модель недоступны -> шлюз фиксирует `FAILED` для create-операции либо временную ошибку для сверки статуса и не делает неявный fallback на REST.
- Разнородность N REST-агрегаторов -> обязательный adapter contract и contract-тесты на маппинг статусов и ошибок.
- Потеря статуса после создания платежа -> idempotency key, сохранение `INIT` до вызова ChatClient и повторная сверка `PENDING`.
- mTLS аутентифицирует агента, а не пользователя -> ассистент отвечает за пользовательскую сессию, шлюз проверяет владельца записи.

## 8. Связанные документы

- [A2A Agent Card](a2a-agent-card.md) — текущий JSON-контракт четырёх skills и примеры запросов/ответов.
- [Структура сущностей](структура_сущностей.txt) — описание доменных сущностей платёжного шлюза.
