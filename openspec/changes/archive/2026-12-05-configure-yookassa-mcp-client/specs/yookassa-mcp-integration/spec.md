# Spec Delta

## Purpose

Обеспечивает безопасное подключение сервиса к MCP-серверу платежей ЮKassa с настройками тестового магазина и MCP-токеном из окружения.

## ADDED Requirements

### Requirement: Load YooKassa MCP connection settings from environment

Система SHALL загружать адрес MCP-сервера, ShopID тестового магазина и MCP-токен из настроек `payment-gateway.yookassa.mcp`. ShopID SHALL браться из `YOO_KASSA_SHOP_ID`, MCP-токен — из `YOO_KASSA_MCP_TOKEN`, а адрес по умолчанию SHALL указывать на `https://mcp.yookassa.ru/hackathon`.

#### Scenario: Bind connection settings from environment

- **WHEN** заданы `YOO_KASSA_SHOP_ID` и `YOO_KASSA_MCP_TOKEN`, а приложение запускается с настройками по умолчанию
- **THEN** MCP-клиент использует адрес `https://mcp.yookassa.ru/hackathon`, а конфигурация содержит переданные ShopID и MCP-токен

#### Scenario: Override the MCP endpoint

- **WHEN** в `payment-gateway.yookassa.mcp.url` задан явный адрес
- **THEN** MCP-клиент использует этот адрес вместо адреса для хакатона

### Requirement: Authenticate MCP requests with the MCP token

Система SHALL добавлять к каждому HTTP-запросу MCP-клиента заголовок `Authorization` со значением `Bearer <MCP-токен>`. ShopID SHALL NOT использоваться как MCP-учётные данные или заменять MCP-токен.

#### Scenario: Send Bearer authorization

- **WHEN** MCP-клиент отправляет протокольный запрос, включая получение списка инструментов
- **THEN** HTTP-запрос содержит `Authorization: Bearer <значение YOO_KASSA_MCP_TOKEN>`

#### Scenario: Keep ShopID separate from MCP authentication

- **WHEN** ShopID задан в конфигурации
- **THEN** заголовок `Authorization` остаётся основанным только на MCP-токене, а ShopID не подставляется вместо него

### Requirement: Reject incomplete MCP credentials at startup

Система SHALL отказывать в запуске, если `YOO_KASSA_SHOP_ID` или `YOO_KASSA_MCP_TOKEN` отсутствует либо содержит только пробелы, и SHALL сообщать, какая обязательная настройка не задана.

#### Scenario: Missing ShopID

- **WHEN** `YOO_KASSA_SHOP_ID` не задан или пуст
- **THEN** запуск завершается ошибкой конфигурации с указанием ShopID и MCP-клиент не создаётся

#### Scenario: Missing MCP token

- **WHEN** `YOO_KASSA_MCP_TOKEN` не задан или пуст
- **THEN** запуск завершается ошибкой конфигурации с указанием MCP-токена и MCP-клиент не создаётся

### Requirement: Keep the MCP token secret

Система SHALL NOT записывать фактическое значение MCP-токена в исходный код, файлы конфигурации репозитория, логи или сообщения об ошибках.

#### Scenario: Do not expose the token in errors

- **WHEN** подключение к MCP-серверу или проверка конфигурации завершается ошибкой
- **THEN** сообщение содержит имя переменной или настройки, но не фактическое значение MCP-токена
