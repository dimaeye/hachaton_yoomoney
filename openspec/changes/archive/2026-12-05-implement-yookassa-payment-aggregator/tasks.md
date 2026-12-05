# Tasks

## 1. Persistence and domain lifecycle

- [x] 1.1 Make `Payment.externalId` and `Refund.externalId` nullable, make the JPA columns nullable, and default newly constructed/persisted entities to `INIT`; verify with storage tests that two different `INIT` records with no external ID can coexist under the existing unique constraint.
- [x] 1.2 Add owner-scoped service/storage operations for updating an existing payment or refund with provider result fields (external ID, status, confirmation URL/payment method, safe error details, `updatedAt`); verify the operations update the same internal ID and do not insert another row.
- [x] 1.3 Extend `PaymentStorageImplTests`, `RefundStorageImplTests`, `PaymentServiceImplTests`, and repository tests for nullable external IDs, `INIT` creation, provider-result updates, and terminal status updates; run `.\gradlew.bat :payment-gateway-agent:test --tests "*PaymentStorageImplTests" --tests "*RefundStorageImplTests" --tests "*PaymentServiceImplTests"`.
- [x] 1.4 Update payment/refund test fixtures and JSON response expectations for nullable external IDs and the new status defaults; run the affected persistence and A2A model tests and confirm they pass.

## 2. ChatClient prompts and value mapping

- [x] 2.1 Add operation-specific prompt builders for `create_payment`, `get_payment`, `create_refund`, and `get_refund`; each prompt must name the required MCP tool, include only request/configuration data, and forbid fabricated or secret values; verify builder tests assert tool name, operation ID, amount/currency, and absence of credentials.
- [x] 2.2 Add a strict JSON response model/parser for ChatClient output containing `ok`, `operation`, payment/refund fields, and safe errors; verify tests accept valid success JSON and reject prose, malformed JSON, `ok:false`, and missing required fields.
- [x] 2.3 Add a shared amount/currency converter from the existing minor-unit `Long` and numeric currency ID to YooKassa decimal-string values and back; verify tests for `643/RUB` and a zero-fraction currency and confirm no precision loss.
- [x] 2.4 Add a status mapper for `pending`, `waiting_for_capture`, `succeeded`, `canceled`, and unknown values; verify unit tests cover payment and refund mappings and assert that unknown statuses raise a protocol error.
- [x] 2.5 Add safe error normalization and length capping for ChatClient/MCP failures; verify tests confirm the MCP token, model API key, and `Authorization` header never appear in stored or returned error text.
- [x] 2.6 Verify `PaymentGatewayChatClientConfig` still registers the YooKassa MCP tool callbacks and loads the non-empty system prompt; add a configuration test that constructs the ChatClient bean contract without contacting the real MCP server.

## 3. YooKassa aggregator behavior

- [x] 3.1 Implement `createPayment` with owner/aggregator validation, idempotent replay/conflict handling, `INIT` persistence before `paymentGatewayChatClient` is called, provider-result update, and `FAILED` persistence/return on model/tool/parsing failure; verify with a stubbed ChatClient that an `INIT` row exists before invocation and the same row is updated afterwards.
- [x] 3.2 Implement `createRefund` by resolving the owned payment's external ID, persisting `INIT` before prompting ChatClient for `create_refund`, updating the stored refund, and returning an explicit `FAILED` record when the model reports the tool unavailable; verify success, missing external payment ID, tool-unavailable, and provider-failure tests.
- [x] 3.3 Implement `getPaymentStatus` and `getRefundStatus` with owner checks, database-only returns for non-`PENDING` records, ChatClient refreshes for `PENDING` records, and no status mutation on model/provider failure; verify ChatClient call counts for every status branch.
- [x] 3.4 Set `YooKassaPaymentAggregator.paymentAggregatorId` to `YOOKASSA` and update all `YOOMONEY` references in `application.yaml`, Agent Card configuration, docs, examples, and tests; verify requests using `YOOKASSA` succeed and stale `YOOMONEY` examples no longer appear.
- [x] 3.5 Add focused aggregator tests covering idempotency replay, idempotency conflict, invalid JSON, unknown status, terminal status short-circuiting, and provider error sanitization; run `.\gradlew.bat :payment-gateway-agent:test --tests "*YooKassaPaymentAggregatorTests"`.
- [x] 3.6 Update A2A dispatcher/card tests for `YOOKASSA`, `INIT`, and the ChatClient/MCP description; verify the four skill IDs and updated examples pass.

## 4. Prompt and operator documentation

- [x] 4.1 Populate `gateway_system_prompt.st` with the four allowed MCP tool names, operation flow, real-data-only rules, strict JSON response shapes, provider-error reporting, and secret-handling rules; verify a test loads the resource and asserts the tool names and secret-safety instructions are present.
- [x] 4.2 Update `payment-gateway-agent/docs/a2a-agent-card.md` and Agent Card descriptions/examples for `YOOKASSA`, `INIT`, `PENDING`, `FAILED`, model-assisted reconciliation, and the unchanged base request fields; verify the card integration test publishes four skills and the documented JSON examples match the request models.
- [x] 4.3 Create `payment-gateway-agent/docs/a2a-payment-curl.md` with prerequisites, `GET /card`, and one `curl` example for each of `create_payment`, `get_payment_status`, `create_refund`, and `get_refund_status`, including an error example and a note about unavailable `create_refund`; verify each command against a locally running agent or stubbed ChatClient before marking complete.
- [x] 4.4 Add optional `receipt` passthrough to `create_payment` and `create_refund` for YooKassa customer/item/tax/payment data, validate it before `INIT`, and document that saved-method/subaccount fields remain out of scope; verify the curl guide, Agent Card, models and prompt tests cover the receipt object.

## 5. Integration verification

- [x] 5.1 Run `.\gradlew.bat :payment-gateway-agent:test` and confirm all module tests pass without contacting the real YooKassa MCP server or model.
- [x] 5.2 Run `.\gradlew.bat :payment-gateway-agent:build` and confirm the module compiles and packages with no `TODO("Not yet implemented")` left in the aggregator and no direct `McpAsyncClient.tool(...).call()` in the aggregator package.
- [x] 5.3 Run an end-to-end create/status/refund/status smoke test when `YOO_KASSA_SHOP_ID`, `YOO_KASSA_MCP_TOKEN`, and `MY_DEEPSEEK_API_KEY` are set, using the curl guide and unique idempotency keys; record returned statuses and confirm repeated status reads do not duplicate rows. Live evidence on 2026-12-05: payment `PENDING` with provider id; two status reads returned the same internal/provider ids while pending; refund was stored `FAILED` with the provider message that the payment had not been received; two refund reads returned the stored row with unchanged `updatedAt`; create replays reused the same internal ids.
- [x] 5.4 If live credentials are unavailable, run the lifecycle against a stubbed ChatClient and record that live ChatClient + YooKassa MCP verification requires the three environment variables; do not mark live verification as passed without evidence.
- [x] 5.5 Scan changed source, prompt, and documentation for committed credentials or leaked headers with `rg -n "sk-|BEGIN .*PRIVATE KEY|Authorization: Bearer [^<]|YOO_KASSA_MCP_TOKEN=|MY_DEEPSEEK_API_KEY=" payment-gateway-agent`; confirm any environment-variable mentions contain placeholders, not values.

## Workflow follow-up

- Review the live ChatClient/refund-tool result and adjust the A2A refund promise if YooKassa does not expose `create_refund` in the target account.
- Archive the change after review and successful verification.
