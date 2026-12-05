# Tasks

## 1. Typed MCP Configuration

- [x] 1.1 Добавить `YooKassaMcpProperties` с prefix `payment-gateway.yookassa.mcp` и полями `url`, `shopId`, `token`, `connectTimeout`; проверить binding unit-тестом `YooKassaMcpPropertiesTests` и запуском `.\gradlew.bat :payment-gateway-agent:test --tests "*YooKassaMcpPropertiesTests" --console=plain` на JDK 21.
- [x] 1.2 Обновить `application.yaml`: адрес `https://mcp.yookassa.ru/hackathon` по умолчанию, `shop-id: ${YOO_KASSA_SHOP_ID:}`, `token: ${YOO_KASSA_MCP_TOKEN:}` и timeout подключения; проверить тестом, что явный URL переопределяет значение по умолчанию.

## 2. Authenticated MCP Client

- [x] 2.1 Перевести `YooKassaMcpClientConfig` на `YooKassaMcpProperties`, сохранить bean `yooKassaMcpClient` и добавить проверку непустых ShopID и MCP-токена с сообщениями, содержащими имена `YOO_KASSA_SHOP_ID` / `YOO_KASSA_MCP_TOKEN`; проверить оба отказа тестами контекста и убедиться, что значение токена не попадает в сообщение.
- [x] 2.2 Настроить `HttpClientMcpTransport` через `requestCustomizer` с заголовком `Authorization: Bearer <token>` и убрать `listTools()`/`println` из создания bean; проверить локальным HTTP-стабом на JDK `HttpServer`, что первый MCP-запрос содержит ожидаемый заголовок и что ShopID не подменяет токен.
- [x] 2.3 Запустить `.\gradlew.bat :payment-gateway-agent:test --tests "ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.mcp.yookassa.*" --console=plain` и устранить только регрессии, внесённые этой конфигурацией.

## 3. Context and Build Verification

- [x] 3.1 Передать фиктивные `payment-gateway.yookassa.mcp.shop-id` и `payment-gateway.yookassa.mcp.token` в `PaymentGatewayAgentApplicationTests` и `PaymentGatewayAgentCardIntegrationTests` (либо в тестовые свойства, не содержащие реальных секретов); проверить загрузку Spring-контекста обоими тестами.
- [x] 3.2 Запустить полный `.\gradlew.bat :payment-gateway-agent:test --console=plain` и `.\gradlew.bat :payment-gateway-agent:build --console=plain` на JDK 21; подтвердить успешную сборку и отсутствие реальных MCP-запросов во время тестов.

## Workflow follow-up

- Проверить изменение на ревью и задокументировать в PR обязательные переменные `YOO_KASSA_SHOP_ID` и `YOO_KASSA_MCP_TOKEN`.
- Завершить change после успешной проверки в целевом окружении.
