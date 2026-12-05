# Proposal

## Why

`YooKassaPaymentAggregator` is still a stub and `gateway_system_prompt.st` is empty, so the A2A payment gateway cannot create payments or refunds with the model-assisted YooKassa MCP integration or reconcile their statuses. The gateway also needs a durable local lifecycle: every create attempt must be visible in the database before the model is asked to perform the operation, with the provider outcome recorded afterwards.

## What Changes

- Implement `YooKassaPaymentAggregator` with the existing model-driven integration: keep `private val paymentGatewayChatClient: ChatClient` and let the configured ChatClient invoke the registered YooKassa MCP tools; the aggregator SHALL NOT call `McpAsyncClient` tools directly.
- Set `paymentAggregatorId` to `YOOKASSA`. **BREAKING** Replace the existing `YOOMONEY` aggregator key in configuration, Agent Card examples, documentation, and tests with `YOOKASSA`.
- Persist a new payment or refund with status `INIT` before invoking the ChatClient create flow, then update the same row to `PENDING` or `FAILED` with the provider identifier, confirmation data, or error details after the model/MCP call.
- Add an optional `receipt` object to `create_payment` and `create_refund` so A2A clients can provide the customer, item, tax and payment data required by the YooKassa MCP tools when receipt generation is enabled. The object is passed to the prompt unchanged and is validated before the `INIT` row is saved.
- For status reads, enforce owner and aggregator checks; ask ChatClient to invoke the corresponding MCP status tool and update the stored record only when its current status is `PENDING`, otherwise return the stored value without a model/provider call.
- Map YooKassa provider statuses into the existing `PaymentStatus` and `RefundStatus` model, including terminal `SUCCEEDED` and `FAILED` values, and preserve provider-facing identifiers and confirmation URLs.
- Populate `gateway_system_prompt.st` with the MCP tool contract, required operation flow, strict JSON response format, and safety rules: use only provided data, never fabricate payment data, never expose secrets, and report provider errors explicitly.
- Add focused tests for ChatClient prompt construction, structured response parsing, lifecycle transitions, and persistence of `INIT` records; add an end-to-end verification checklist for ChatClient + YooKassa MCP when credentials are available.
- Add an operator-facing Markdown document with copy-paste `curl` calls for the agent card plus each of the four A2A operations, including success and error examples.

## Capabilities

### New Capabilities

- `yookassa-payment-operations`: model-assisted YooKassa payment/refund creation, status reconciliation, idempotency, and A2A behavior over ChatClient and MCP tools.

### Modified Capabilities

- `payment-management`: payment and refund lifecycle now starts at `INIT` and records provider identifiers and outcomes as part of the ChatClient/MCP create flow.
- `yookassa-mcp-integration`: MCP tools are exposed through ChatClient and governed by a strict system-prompt and JSON-response contract.

## Impact

- `payment-gateway-agent/src/main/kotlin/ru/yoomoney/hackathon/paymentgateway/agent/infrastructure/paymentprovider/yookassa/`
- `payment-gateway-agent/src/main/kotlin/ru/yoomoney/hackathon/paymentgateway/agent/application/` and persistence adapters for provider-result updates
- `payment-gateway-agent/src/main/kotlin/ru/yoomoney/hackathon/paymentgateway/agent/infrastructure/a2a/` and ChatClient/MCP configuration for `YOOKASSA`
- `payment-gateway-agent/src/main/resources/gateway_system_prompt.st` and `application.yaml`
- `payment-gateway-agent/docs/` for the Agent Card examples and A2A curl guide
- Tests under `payment-gateway-agent/src/test/kotlin/ru/yoomoney/hackathon/paymentgateway/agent/`
- Verification requires `YOO_KASSA_SHOP_ID`, `YOO_KASSA_MCP_TOKEN`, `MY_DEEPSEEK_API_KEY`, and a reachable YooKassa MCP endpoint; credentials must not be committed.
