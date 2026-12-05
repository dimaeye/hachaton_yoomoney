# yookassa-mcp-integration Specification

## Purpose

Обеспечивает безопасное подключение сервиса к MCP-серверу платежей ЮKassa с настройками тестового магазина и MCP-токеном из окружения.

## Requirements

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

### Requirement: Expose YooKassa MCP tools through ChatClient
Система SHALL регистрировать MCP-инструменты YooKassa в настроенном ChatClient и SHALL выполнять платежные операции через модель; платежный агрегатор SHALL NOT вызывать MCP-инструменты напрямую через `McpAsyncClient`.

#### Scenario: ChatClient performs payment creation
- **WHEN** агрегатор получает команду создания платежа
- **THEN** он формирует операционный prompt для ChatClient, который использует доступный MCP-инструмент `create_payment`, и не выполняет прямой `tool(...).call()`

#### Scenario: ChatClient performs status lookup
- **WHEN** агрегатор обновляет статус платежа или возврата
- **THEN** он передаёт задачу в ChatClient, который использует соответственно `get_payment` или `get_refund` с внешним идентификатором сохранённой сущности

### Requirement: Handle unavailable MCP tools explicitly
Система SHALL сообщать об ошибке, если ChatClient сообщает, что нужный MCP-инструмент недоступен или его вызов завершился ошибкой; система SHALL NOT выполнять неявный fallback на REST или другой транспорт.

#### Scenario: Refund tool is unavailable
- **WHEN** ChatClient не может вызвать `create_refund`
- **THEN** операция возврата завершается явной ошибкой о недоступности инструмента, а созданная локальная запись получает `FAILED`

#### Scenario: Required payment tool fails
- **WHEN** вызов `create_payment` или инструмента статуса завершается ошибкой
- **THEN** агрегатор фиксирует безопасную ошибку и не подменяет операцию другим инструментом

### Requirement: Describe the MCP contract in the system prompt
Системный промпт SHALL описывать разрешённые MCP-инструменты, порядок платежной операции, обязательность реальных пользовательских данных, запрет на выдумывание сумм, валют, идентификаторов и данных чеков, а также строгий JSON-формат ответа.

#### Scenario: Prompt guides payment creation
- **WHEN** системный промпт загружается для работы с YooKassa MCP
- **THEN** он требует использовать `create_payment` только с явно переданными или конфигурационными данными и не изобретать отсутствующие параметры

#### Scenario: Prompt requires structured output
- **WHEN** ChatClient завершает вызов MCP-инструмента
- **THEN** системный промпт требует вернуть JSON с идентификатором, статусом, суммой и дополнительными полями результата без свободного текста вокруг JSON

#### Scenario: Prompt protects secrets
- **WHEN** промпт описывает ошибки и служебные данные
- **THEN** он запрещает раскрывать MCP-токен, API-ключ модели, заголовок `Authorization` и сырые ответы, содержащие секреты

### Requirement: Normalize ChatClient responses into domain data
Система SHALL принимать только структурированный JSON-ответ ChatClient, содержащий результат MCP-инструмента, и SHALL преобразовывать обязательные поля платежа или возврата в доменную модель либо сообщать об ошибке протокола.

#### Scenario: Structured result is returned
- **WHEN** ChatClient возвращает JSON с полями `id`, `status`, `amount` и дополнительными данными
- **THEN** агрегатор использует их для обновления локальной записи

#### Scenario: Model returns incomplete data
- **WHEN** в ответе отсутствует обязательный идентификатор, статус или сумма, либо ответ не является JSON
- **THEN** операция завершается ошибкой протокола и не сохраняет неполные данные как успешный результат
