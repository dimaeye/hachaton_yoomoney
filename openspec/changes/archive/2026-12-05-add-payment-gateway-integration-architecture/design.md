# Design

## Context

См. `proposal.md` для мотивации. Текущее состояние проекта:

- `payment-gateway-agent` публикует A2A Agent Card по `GET /payment-gateway-agent/a2a/card` и обслуживает JSON-RPC A2A endpoint.
- Карточка уже описывает четыре skills: `create_payment`, `get_payment_status`, `create_refund`, `get_refund_status`.
- В `payment-gateway.aggregators` сейчас настроен агрегатор `YOOMONEY`, который соответствует ЮKassa/YooMoney; `paymentAggregatorId` участвует в проверке владельца и выборе defaults. Отдельный идентификатор для ЮKassa не нужен.
- mTLS, проверка цепочки, маппинг CN на агента, ACL по агрегаторам, MCP-коннектор YOOMONEY (ЮKassa), REST-коннекторы и ассистент подбора товаров в коде ещё не реализованы.

Документ фиксирует целевую архитектуру и явно отличает её от текущего состояния, чтобы изменения можно было внедрять отдельными последующими change-ами.

## Goals / Non-Goals

**Goals:**

- Дать одну Markdown-схему взаимодействия пользователя, ассистента подбора товаров, платёжного шлюза и агрегаторов.
- Зафиксировать A2A Agent Card как точку discovery и A2A JSON-RPC как протокол операций.
- Определить mTLS-доверие: проверку цепочки, извлечение CN, маппинг CN на логического агента и проверку доступа к агрегатору.
- Определить единый порт агрегаторов с двумя реализациями: YOOMONEY (ЮKassa) по MCP и N остальных агрегаторов по REST.
- Показать сценарии покупки, проверки статуса платежа и проверки статуса возврата через ассистента.

**Non-Goals:**

- Не реализовывать mTLS, ACL, MCP-клиент, REST-коннекторы или ассистент в этом change.
- Не менять существующий JSON-контракт четырёх A2A skills и модель хранения платежей/возвратов.
- Не выбирать конкретный список N агрегаторов и их vendor-specific API.
- Не описывать LLM-промптинг ассистента; схема ограничивается его местом в интеграции и контрактом вызова платёжного шлюза.

## Current State vs Target State

| Элемент | Сейчас | Целевая схема |
| --- | --- | --- |
| Вход в платёжный шлюз | A2A JSON-RPC без описанного mTLS-контура | mTLS с проверкой цепочки, CN-маппингом и ACL |
| Agent Card | Четыре skills, JSON-режимы, URL endpoint | Дополнительно объявляет `mutualTLS` как обязательную схему безопасности; не содержит ACL и секретов |
| Агрегаторы | `YOOMONEY` и defaults в конфигурации | `YOOMONEY` (ЮKassa) через MCP; остальные N — через REST-адаптеры |
| Статусы | Чтение сохранённой записи | То же чтение плюс опциональная сверка с агрегатором для устаревших/PENDING записей |
| Клиенты | Внешние агенты | Ассистент подбора товаров с отдельным клиентским сертификатом и ограниченными правами |

## Target Architecture

### Main flow

```mermaid
flowchart LR
    A["assistant-agent<br/>ассистент подбора товаров"] -->|"A2A + mTLS"| B["payment-gateway-api<br/>(модуль payment-gateway-agent)"]
    B -->|"MCP"| C["MCP YOOMONEY<br/>(ЮKassa)"]
```

### Component diagram

```mermaid
flowchart LR
    subgraph CLIENT["Клиентский контур"]
        U["Пользователь"]
        PSA["assistant-agent<br/>ассистент подбора товаров<br/>CN=product-selection-assistant"]
        CATALOG["Каталог товаров"]
        U -->|"хочет купить / узнать статус"| PSA
        PSA -->|"выбор товара и суммы"| CATALOG
    end

    subgraph GW["payment-gateway-api<br/>(модуль payment-gateway-agent)"]
        CARD["Agent Card<br/>GET /payment-gateway-agent/a2a/card"]
        TLS["mTLS terminator<br/>TLS 1.3, client certificate"]
        CHAIN["Certificate chain validator<br/>trust anchor, подпись, срок, EKU, revocation"]
        REG["Agent registry<br/>CN -> agentId"]
        ACL["Aggregator access policy<br/>agentId + paymentAggregatorId + skill"]
        A2A["A2A JSON-RPC handler<br/>message/send"]
        SVC["PaymentGatewayService<br/>канонические платёжные операции"]
        ROUTER["Aggregator connector router"]
        DB[("Payments / Refunds<br/>idempotency, ownership, status")]
    end

    subgraph AGG["Агрегаторы платежей"]
        YK["MCP YOOMONEY<br/>(ЮKassa)"]
        REST_A["Агрегатор A<br/>REST API"]
        REST_N["Агрегатор N<br/>REST API"]
    end

    PSA -->|"HTTPS: discovery card"| CARD
    PSA -->|"mTLS + A2A JSON-RPC"| TLS
    TLS --> CHAIN --> REG --> ACL --> A2A --> SVC
    SVC --> DB
    SVC --> ROUTER
    ROUTER -->|"MCP / JSON-RPC tool call"| YK
    ROUTER -->|"REST / HTTPS"| REST_A
    ROUTER -->|"REST / HTTPS"| REST_N
```

Discovery карточки может выполняться по обычному HTTPS, если карточка не содержит секретов и ACL. Если политика безопасности требует закрытого discovery, тот же mTLS применяется и к `GET /card`; A2A-операции всегда требуют mTLS.

### Agent Card

Карточка отвечает на вопрос «что умеет агент и как с ним безопасно соединиться», но не является средством авторизации. Права конкретного агента на агрегатор проверяются на сервере после установления mTLS-сессии.

Фрагмент целевой карточки (имена полей соответствуют A2A SDK, используемому проектом):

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

Контракт skills остаётся прежним: `skill` в JSON-запросе выбирает операцию; `userId` и `paymentAggregatorId` обязательны; create-операции требуют `idempotencyKey`. Полные примеры запросов и ответов остаются в `payment-gateway-agent/docs/a2a-agent-card.md`.

## mTLS Trust and Authorization

### Validation algorithm

1. Терминировать TLS 1.3 и запросить клиентский сертификат.
2. Построить цепочку `leaf -> intermediate -> root` и проверить её до доверенного root/trust anchor; не принимать самоподписанный leaf как доверенный.
3. Проверить подпись каждого сертификата, срок действия, `basicConstraints`, `keyUsage` и `extendedKeyUsage = clientAuth`.
4. Проверить отзыв через OCSP/CRL или короткоживущие сертификаты; при недоступности проверки отзыва применять fail-closed.
5. Извлечь `CN`, нормализовать его и найти точное совпадение в allow-list реестре агентов. Не использовать префиксный или wildcard-матчинг.
6. Проверить, что агент активен и что ему разрешён запрошенный `paymentAggregatorId` и `skill`.
7. Только после этого передать запрос в `PaymentGatewayService`. Любая ошибка на шагах 1–6 завершает запрос до платёжной логики.

Дополнительно можно проверять SAN URI и согласованность SAN с CN; CN остаётся обязательным ключом маппинга по требованию задачи.

### Authorization flow

```mermaid
flowchart TD
    A["Клиентский сертификат"] --> B{"Цепочка до trust anchor<br/>подпись, срок, constraints"}
    B -->|"нет"| Z["401/403<br/>соединение отклонено"]
    B -->|"да"| C{"EKU clientAuth<br/>и revocation OK?"}
    C -->|"нет"| Z
    C -->|"да"| D["Извлечь и нормализовать CN"]
    D --> E{"CN найден<br/>в allow-list?"}
    E -->|"нет"| Z
    E -->|"да"| F["agentId = mapping[CN]"]
    F --> G{"Агент активен?"}
    G -->|"нет"| Z
    G -->|"да"| H{"paymentAggregatorId<br/>разрешён агенту?"}
    H -->|"нет"| Y["403<br/>aggregator forbidden"]
    H -->|"да"| I{"skill разрешён агенту?"}
    I -->|"нет"| Y2["403<br/>skill forbidden"]
    I -->|"да"| J["PaymentGatewayService"]
```

### CN -> agent -> aggregator policy

Политика хранится на стороне платёжного шлюза в защищённой конфигурации или реестре, а не в Agent Card. Пример:

| CN | agentId | Разрешённые агрегаторы | Разрешённые skills |
| --- | --- | --- | --- |
| `product-selection-assistant` | `product-selection-assistant` | `YOOMONEY`, `AGGREGATOR_A` | `create_payment`, `get_payment_status`, `get_refund_status` |
| `merchant-backoffice` | `merchant-backoffice` | `YOOMONEY` | все четыре |
| `partner-agent-01` | `partner-agent-01` | `AGGREGATOR_N` | статусы |

Фактические значения не публикуются в карточке и не должны попадать в клиентские приложения. Если агрегатор не разрешён, шлюз не обращается к агрегатору и не раскрывает, существует ли платёж у этого агрегатора.

## Aggregator Integration

### Canonical connector port

`PaymentGatewayService` не должен знать про MCP или vendor-specific REST. Внутри шлюза используется единый порт:

```text
AggregatorConnector
  createPayment(command) -> AggregatorPaymentResult
  getPaymentStatus(query) -> AggregatorPaymentResult
  createRefund(command) -> AggregatorRefundResult
  getRefundStatus(query) -> AggregatorRefundResult
```

`PaymentGatewayService` сохраняет платежи и возвраты в БД и читает их оттуда; `AggregatorConnectorRouter` выбирает реализацию по `paymentAggregatorId`. Все коннекторы маппят канонические `Payment`/`Refund` в vendor-модель и обратно, а также нормализуют статусы и ошибки.

```mermaid
flowchart LR
    SVC["PaymentGatewayService"] -->|"read/write"| DB[("Payments / Refunds<br/>платежи, возвраты, idempotency, status")]
    SVC --> PORT["AggregatorConnector"]
    PORT --> MCP["YooKassaMcpConnector"]
    PORT --> REST["RestAggregatorConnector"]
    MCP --> YK["MCP YOOMONEY / ЮKassa"]
    REST --> A["REST adapter A"]
    REST --> N["REST adapter N"]
```

### MCP YOOMONEY (ЮKassa)

- `YooKassaMcpConnector` использует MCP-клиент YOOMONEY и вызывает tools, соответствующие каноническим операциям: создание платежа, статус платежа, создание возврата, статус возврата.
- MCP-транспорт защищён HTTPS; service-to-service аутентификация выполняется по требованиям MCP-сервера (mTLS и/или OAuth2/API key). Секреты хранятся только в secret store платёжного шлюза.
- `idempotencyKey` передаётся в MCP-вызов, если MCP-сервер его поддерживает; иначе шлюз хранит ключ у себя и не создаёт дубль при повторе.
- Для read-операций допускаются ограниченные повторы с backoff; create-операции повторяются только с тем же idempotency key.

### Остальные N агрегаторов через REST

- `RestAggregatorConnector` реализует общий контракт и выбирает vendor adapter по `paymentAggregatorId`.
- Adapter задаёт base URL, TLS-профиль, схему аутентификации, формат idempotency header, маппинг статусов и ошибок.
- Для каждого адаптера обязательны таймауты, ограничение размера ответа, circuit breaker и логирование correlation id без секретов и полных платёжных данных.
- Список N агрегаторов остаётся конфигурационным; добавление агрегатора не должно менять A2A-контракт.

### Routing and error policy

| Ситуация | Поведение |
| --- | --- |
| Невалидная цепочка или неизвестный CN | 401/403, A2A handler не вызывается |
| Агрегатор не разрешён агенту | 403 до вызова коннектора |
| Неизвестный `paymentAggregatorId` | Ошибка валидации входных данных |
| Таймаут MCP/REST на read | Ограниченный retry с backoff; при исчерпании — временная ошибка |
| Таймаут MCP/REST на create | Повтор только с тем же idempotency key; иначе статус `PENDING`/ошибка без дубля |
| Отказ агрегатора | Платёж/возврат сохраняется с доменным статусом и `errorDetails`, а не маскируется под `-32603` |
| Конфликт idempotency key | Существующая семантика `-32009` |

## Product Selection Assistant

Ассистент подбора товаров — отдельный агент с собственным клиентским сертификатом. Он не обращается к ЮKassa MCP или REST-агрегаторам напрямую: все платёжные операции проходят через платёжный шлюз, который применяет mTLS-аутентификацию, ACL и идемпотентность.

Ответственность ассистента:

- аутентифицировать пользователя в своём канале и формировать доверенный пользовательский контекст;
- выбрать товар, сумму и доступный агрегатор;
- сгенерировать или получить `idempotencyKey` для покупки/возврата;
- вызвать `create_payment`, `get_payment_status` или `get_refund_status` по A2A;
- вернуть пользователю ссылку на подтверждение или текущий статус.

mTLS аутентифицирует ассистента, но не конечного пользователя. Шлюз по-прежнему проверяет владельца платежа по `userId` и `paymentAggregatorId`; для усиления модели можно передавать подписанный user assertion, но это отдельное развитие контракта.

### Покупка товара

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
    participant YK as MCP YOOMONEY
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
        SVC->>DB: Сохранить PENDING и idempotencyKey
        alt YOOMONEY (ЮKassa)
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

### Проверка статуса платежа или возврата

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

## Decisions

### 1. mTLS как обязательный транспорт для A2A-операций

**Решение:** A2A JSON-RPC endpoint принимает только клиентов с валидным клиентским сертификатом; Agent Card объявляет `mutualTLS`.

**Почему:** сертификат даёт криптографическую аутентификацию агента до разбора платёжного payload и не зависит от доверия к полю `userId` в JSON.

**Альтернативы:** API key или OAuth2 bearer token проще в эксплуатации, но хуже соответствуют требованию mTLS и хуже привязываются к CN агента.

### 2. CN-маппинг через точный allow-list, а не эвристику

**Решение:** после проверки цепочки CN нормализуется и сравнивается с реестром точным совпадением; неизвестный CN отклоняется.

**Почему:** исключает подмену имени агента префиксом, регистром или wildcard-сертификатом.

**Альтернативы:** SAN URI как единственный идентификатор безопаснее по современным практикам, но требование явно задаёт CN; SAN можно добавить как дополнительную проверку.

### 3. ACL по агрегаторам проверяется на сервере до вызова коннектора

**Решение:** право `agentId -> paymentAggregatorId -> skill` хранится в защищённой политике; карточка его не раскрывает.

**Почему:** карточка может кэшироваться и быть публичной; права должны меняться без перевыпуска карточки и не зависеть от клиента.

**Альтернативы:** хранить список агрегаторов в Agent Card небезопасно, потому что карточка не является авторизационным решением.

### 4. Единый порт агрегаторов с MCP и REST адаптерами

**Решение:** доменный сервис работает с `AggregatorConnector`, а MCP и REST являются взаимозаменяемыми инфраструктурными адаптерами.

**Почему:** A2A-контракт и `PaymentGatewayService` не зависят от vendor-specific протокола; N агрегаторов можно добавлять без изменения skills.

**Альтернативы:** вызывать MCP/REST напрямую из A2A executor проще для одного агрегатора, но приведёт к дублированию авторизации, идемпотентности и маппинга ошибок.

### 5. YOOMONEY (ЮKassa) через MCP, остальные через REST

**Решение:** `YOOMONEY`, он же ЮKassa/YooMoney, подключается через MCP-клиент; остальные агрегаторы — через общий REST-коннектор с vendor adapters.

**Почему:** соответствует требованию и сохраняет единый доменный контракт для разных транспортов.

**Альтернативы:** MCP для всех агрегаторов требует MCP-обёрток у каждого провайдера; REST для всех игнорирует требование.

### 6. Ассистент — A2A-клиент, а не владелец платёжных секретов

**Решение:** ассистент вызывает только платёжный шлюз и не знает credential'ов агрегаторов.

**Почему:** минимизирует поверхность утечки и позволяет централизованно применять ACL и идемпотентность.

**Альтернативы:** ассистент вызывает агрегаторы напрямую — быстрее для прототипа, но размывает границу доверия и дублирует платёжную логику.

## Risks / Trade-offs

- **Компрометация CA или клиентского сертификата** -> строгий trust anchor, короткоживущие сертификаты, revocation, отдельные сертификаты по средам и агентам; при сомнении fail-closed.
- **CN не является надёжным идентификатором без проверки цепочки** -> CN используется только после полной проверки цепочки и точного allow-list; SAN добавляется как дополнительная проверка.
- **MCP-сервер YOOMONEY (ЮKassa) недоступен** -> шлюз возвращает временную ошибку и не делает неявный fallback на REST, чтобы не создать платёж через другой канал.
- **Разнородность N REST-агрегаторов** -> обязательный adapter contract, contract-тесты на маппинг статусов и ошибок, изоляция vendor-деталей.
- **Потеря статуса при сбое после создания платежа** -> idempotency key и сохранение `PENDING` до вызова агрегатора; повторная сверка статуса.
- **mTLS аутентифицирует агента, а не пользователя** -> ассистент отвечает за пользовательскую сессию; шлюз проверяет владельца записи по `userId` и агрегатору.
- **Текущий код ещё не реализует целевую схему** -> документ явно разделяет current/target; внедрение выполняется отдельными change-ами.

## Migration Plan

В рамках этого change выполняется только документирование:

1. Добавить `payment-gateway-agent/docs/payment-gateway-integration-architecture.md`.
2. Сослаться на него из `payment-gateway-agent/docs/a2a-agent-card.md` и корневой документации проекта.
3. Проверить рендеринг Mermaid и отсутствие секретов в примерах.

Runtime-миграции и rollback не требуются. При последующей реализации целевой схемы изменения стоит разделить на этапы: mTLS и реестр агентов, ACL агрегаторов, MCP-коннектор YOOMONEY (ЮKassa), REST-адаптеры, интеграция ассистента. На каждом этапе нужен feature flag и возможность отката к предыдущему контуру без изменения A2A-контракта.

## Open Questions

- Уточнить, должен ли discovery Agent Card быть доступен без mTLS; схема допускает оба варианта, но A2A-операции всегда защищены mTLS.
