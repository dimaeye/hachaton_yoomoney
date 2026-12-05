# Proposal

## Why

Текущий `YooKassaMcpClientConfig` содержит захардкоженный адрес MCP-сервера и не передаёт обязательный токен доступа, поэтому подключение к платёжному MCP-серверу ЮKassa для хакатона не аутентифицируется. Данные тестового магазина и MCP-токен должны поступать из окружения, а не храниться в исходном коде или конфигурации репозитория.

## What Changes

- Добавить типизированные настройки `payment-gateway.yookassa.mcp` с адресом `https://mcp.yookassa.ru/hackathon`, ShopID тестового магазина и MCP-токеном.
- Привязывать ShopID к переменной окружения `YOO_KASSA_SHOP_ID`, а MCP-токен — к `YOO_KASSA_MCP_TOKEN`; значения из репозитория не задавать.
- Настроить MCP Streamable HTTP клиент так, чтобы каждый запрос содержал заголовок `Authorization: Bearer <YOO_KASSA_MCP_TOKEN>`.
- **BREAKING** Завершать запуск с понятной ошибкой, если ShopID или MCP-токен не заданы либо пусты.
- Сохранить существующий bean `yooKassaMcpClient` как точку подключения для последующих платёжных операций; ShopID хранить в настройках для операций в рамках магазина и не использовать как MCP-учётные данные, поскольку по документации MCP-сервер аутентифицируется токеном.
- Добавить тесты привязки конфигурации и формирования заголовка авторизации без обращения к реальному MCP-серверу.

## Capabilities

### New Capabilities

- `yookassa-mcp-integration`: конфигурация и безопасное подключение `payment-gateway-agent` к MCP-серверу платежей ЮKassa.

### Modified Capabilities

<!-- Нет изменений требований существующих capability. -->

## Impact

- `payment-gateway-agent/src/main/kotlin/ru/yoomoney/hackathon/paymentgateway/agent/infrastructure/mcp/yookassa/`
- `payment-gateway-agent/src/main/kotlin/ru/yoomoney/hackathon/paymentgateway/agent/infrastructure/config/`
- `payment-gateway-agent/src/main/resources/application.yaml`
- Тесты в `payment-gateway-agent/src/test/kotlin/ru/yoomoney/hackathon/paymentgateway/agent/infrastructure/`
- Новые обязательные переменные окружения: `YOO_KASSA_SHOP_ID`, `YOO_KASSA_MCP_TOKEN`.
- Публичные API, схема БД и существующая логика хранения платежей не меняются.
