# Design

## Context

See `proposal.md` for motivation and the delta specs for required behavior. The current module already has:

- A2A skills `create_payment`, `get_payment_status`, `create_refund`, and `get_refund_status`.
- `YooKassaPaymentAggregator` as a stub with `private val paymentGatewayChatClient: ChatClient`.
- `PaymentGatewayChatClientConfig`, which registers the YooKassa MCP tool callbacks and loads `gateway_system_prompt.st`.
- `gateway_system_prompt.st` as an empty resource.
- Payment/refund persistence with owner-scoped reads, status updates, and idempotency lookups.
- `INIT` added to both status enums in the working tree, but no code path writes it yet.
- Existing A2A configuration, examples, and tests using `YOOMONEY`, while the aggregator implementation is expected to expose `YOOKASSA`.
- `external_id` fields and columns that are currently non-null, which conflicts with saving a row before the provider returns an identifier.

The captured MCP tool listing advertises `create_payment`, `get_payment`, `create_refund`, and `get_refund`. The live YooKassa page currently documents refund creation as unavailable through MCP while still documenting `get_refund`. Because the requested implementation path is ChatClient, tool availability is handled through the model/tool-call result rather than by adding a direct MCP discovery path in the aggregator.

## Goals / Non-Goals

**Goals:**

- Keep the model-driven integration: ChatClient receives operation-specific prompts and invokes the registered YooKassa MCP tools.
- Persist every create attempt before calling ChatClient and persist the outcome on the same row.
- Refresh only `PENDING` records on status reads.
- Use `YOOKASSA` consistently across the aggregator, A2A contract, configuration, docs, and tests.
- Make prompt construction and response parsing independently testable with a stubbed ChatClient.
- Produce a verified curl guide for the A2A endpoints.

**Non-Goals:**

- Direct `McpAsyncClient.tool(...).call()` invocation from the aggregator.
- Receipts, item baskets, tax fields, saved payment methods, and subaccount routing beyond default account configuration.
- Provider-side idempotency that the MCP tool schema does not expose.
- REST fallback when MCP or the model is unavailable.
- Webhooks, background polling, automatic retry of `INIT` records, and mTLS changes.
- Persisting `INIT` records across application restarts; storage remains H2 in-memory.

## Decisions

### Use ChatClient with registered MCP tools

`YooKassaPaymentAggregator` keeps the requested constructor shape:

```kotlin
@Service
class YooKassaPaymentAggregator(
    private val paymentGatewayChatClient: ChatClient
) : PaymentAggregatorService
```

The MCP tools are already registered through `PaymentGatewayChatClientConfig` and `AsyncMcpToolCallbackProvider`. For each operation, the aggregator builds a prompt that names the required MCP tool and the exact data, calls `paymentGatewayChatClient`, and parses the final structured response.

No direct MCP tool call is added. The model remains responsible for selecting and invoking `create_payment`, `get_payment`, `create_refund`, or `get_refund`; the system prompt constrains that choice and output format.

Alternative rejected: inject `McpAsyncClient` and call tools directly. It is deterministic, but it removes the requested model-assisted MCP capability and changes the constructor contract.

### Use YOOKASSA as the public aggregator key

`paymentAggregatorId` is `YOOKASSA`. The existing `YOOMONEY` key is replaced in `application.yaml`, Agent Card examples/descriptions, tests, architecture docs, and the new curl guide. This is a breaking A2A/configuration change for existing callers.

The ChatClient bean and MCP settings may retain YooKassa-specific names because they identify the provider, not the A2A aggregator key.

### Persist INIT before the ChatClient call, then update the same row

The create sequence is:

1. Validate the command, owner, aggregator, positive amount, and idempotency scope.
2. Return the existing entity when the same `idempotencyKey` and payload already exist; raise `IdempotencyConflictException` when the payload differs.
3. Save the entity with status `INIT`, no provider external ID, and required local data.
4. Build the operation prompt and call ChatClient outside a transaction that spans the remote call.
5. Parse the structured response and update the same row with the provider identifier, mapped status, confirmation URL/payment method where applicable, and timestamp.
6. On a model/tool/parsing failure, update the same row to `FAILED`, store safe error details, and return that stored entity so the caller receives the internal ID.

Concurrent identical creates are protected by the existing unique idempotency constraint. If the insert loses a race, the aggregator re-reads the winner and applies the same payload comparison before calling ChatClient.

`INIT` is not automatically retried or reconciled in this change. A process crash between the local `INIT` commit and the ChatClient call leaves an auditable record, which matches the requested visible lifecycle; retry policy is a separate concern.

Alternative rejected: create the local row only after the provider responds. That loses the required audit trail when the remote call fails.

### Make provider identifiers nullable until creation completes

`Payment.externalId` and `Refund.externalId` become nullable. The corresponding JPA columns become nullable, while the existing aggregator plus external-ID uniqueness rule remains. H2 permits multiple `NULL` values in a unique constraint, so multiple `INIT` records can coexist.

`PaymentJpaEntity` and `RefundJpaEntity` default new records to `INIT` rather than `PENDING`. Refund creation rejects a payment whose external ID is absent because there is no provider payment to refund yet.

Alternative rejected: use a synthetic external ID such as the internal UUID. It would leak non-provider data into the provider identifier field and make later reconciliation ambiguous.

### Add explicit persistence operations for provider results

`PaymentStorage`/`PaymentService` and `RefundStorage`/the combined `PaymentService` contract gain operations that update the existing entity with provider result data. They update the row by internal ID and do not create a new entity.

The update writes only whitelisted fields: external ID, status, confirmation URL, payment method, safe error details, and `updatedAt`. Provider error text is normalized and length-capped to fit the persistence column.

### Use one status mapper and one amount/currency converter

Payment status mapping:

| YooKassa status | Local status |
| --- | --- |
| `pending` | `PENDING` |
| `waiting_for_capture` | `PENDING` |
| `succeeded` | `SUCCEEDED` |
| `canceled` | `FAILED` |

Refund status mapping uses the same set without `waiting_for_capture`. Unknown or missing statuses raise a provider protocol error and leave the stored status unchanged on status reads; on create, the row becomes `FAILED`.

The existing A2A `amount` is a `Long` in minor units. A shared converter resolves the ISO-4217 alphabetic code and fraction digits from the configured numeric `currencyId` (for example `643` to `RUB`), formats the amount supplied to the model as a decimal string in major units, and parses provider amounts back to minor units. This keeps the A2A contract stable while satisfying the MCP string/decimal schema. Tests cover zero-fraction and two-fraction currencies.

### Reconcile only PENDING records

Owner-scoped status reads return the database value immediately for `INIT`, `SUCCEEDED`, and `FAILED`. Only `PENDING` triggers a ChatClient prompt for `get_payment` or `get_refund` using the stored external ID. A successful provider read updates status, provider fields, and `updatedAt`; a failed read leaves the row untouched and returns a provider error. This follows the requested read policy and avoids unnecessary model/provider traffic.

### Require a strict operation prompt and JSON response contract

The system prompt and per-operation prompts define:

- The exact MCP tool allowed for the operation.
- The fields that must be copied from the A2A request/configuration and the fields that must never be invented.
- That the model must not expose tokens, API keys, or raw authorization headers.
- That the final answer must be a single JSON object with no Markdown or prose around it.

Payment success response shape:

```json
{
  "ok": true,
  "operation": "create_payment",
  "payment": {
    "id": "provider-payment-id",
    "status": "pending",
    "amount": {"value": "15.00", "currency": "RUB"},
    "confirmation_url": "https://...",
    "payment_method": "bank_card"
  }
}
```

Refund success response shape:

```json
{
  "ok": true,
  "operation": "create_refund",
  "refund": {
    "id": "provider-refund-id",
    "payment_id": "provider-payment-id",
    "status": "pending",
    "amount": {"value": "5.00", "currency": "RUB"}
  }
}
```

Failure shape:

```json
{
  "ok": false,
  "operation": "create_payment",
  "error": "safe provider/model error"
}
```

The aggregator parses the content with the existing Jackson mapper. Invalid JSON, missing required fields, `ok: false`, or a tool-call exception is handled as a provider/model failure. For create operations the stored row becomes `FAILED`; for status reads the stored status is not changed.

If the model cannot use `create_refund`, it returns the failure shape or the ChatClient call throws. The refund row is then stored as `FAILED`; there is no direct tool-discovery check or REST fallback.

### Keep the A2A request contract small and add receipt passthrough

The existing fields already cover the required inputs:

- `create_payment`: amount, description, owner, aggregator, idempotency key, and optional `receipt`; currency and optional payment defaults come from aggregator configuration.
- `get_payment_status`: internal payment ID plus owner and aggregator.
- `create_refund`: internal payment ID, amount, reason, owner, aggregator, idempotency key, and optional `receipt`; the provider payment ID is resolved from the stored payment.
- `get_refund_status`: internal refund ID plus owner and aggregator.

The live test shop requires a 54-FZ receipt, so `create_payment` and `create_refund` accept an optional `receipt` object in the YooKassa MCP shape. The gateway validates `receipt.customer.email|phone` and non-empty `receipt.items` before persisting `INIT`, then serializes the object into the operation prompt without renaming nested fields. The model must pass the object unchanged and must not invent missing receipt fields. Saved-method and subaccount fields remain out of scope.

### Verify with automated tests and then a live smoke test

Automated coverage:

- Pure tests for prompt construction and JSON response parsing.
- Aggregator tests with a stubbed/deep-stubbed ChatClient: INIT-before-call ordering, success/failure updates, status refresh, terminal read short-circuiting, idempotency, invalid JSON, unknown status, and refund-tool failure.
- Persistence tests for nullable external IDs, multiple `INIT` rows, provider-result updates, and status transitions.
- A2A dispatcher/card tests updated from `YOOMONEY` to `YOOKASSA`.

Live verification, when `YOO_KASSA_SHOP_ID`, `YOO_KASSA_MCP_TOKEN`, and `MY_DEEPSEEK_API_KEY` are present:

1. Start the module and confirm the Agent Card exposes `YOOKASSA`.
2. `GET /payment-gateway-agent/a2a/card`.
3. Create a payment with a unique idempotency key; verify the returned `PENDING` record and retained internal ID.
4. Read payment status twice; the first refreshes a pending payment, the second returns the terminal database value without a model call.
5. Create a refund if the model can use `create_refund`; otherwise verify the explicit `FAILED` refund record and document the limitation.
6. Read refund status, repeat A2A reads, and confirm no duplicate rows.

The curl guide will use A2A v0.3 compatibility: `POST /payment-gateway-agent/a2a/`, method `message/send`, role `user`, a `data` part containing the skill payload, and a stable `messageId`.

## Risks / Trade-offs

- Model/tool selection is nondeterministic -> use operation-specific prompts, a strict system prompt, structured JSON validation, idempotency, and tests with a stubbed ChatClient; accept that the model can still fail and record `FAILED`.
- The model may return prose or malformed JSON -> parse strictly, fail closed, and never persist incomplete data as success.
- Live docs say MCP cannot create refunds while the captured tool listing advertises `create_refund` -> let ChatClient attempt it, persist the explicit failure if unavailable, and do not add a direct MCP discovery shortcut.
- Internal idempotency cannot protect against a provider-side duplicate if ChatClient/YooKassa creates a payment but the response is lost -> keep the local `INIT`/`FAILED` audit row and document the limitation.
- `INIT` rows are intentionally not retried -> an interrupted create remains visible but requires an operator decision; automatic recovery is out of scope.
- Amount/currency conversion assumes the existing `Long` amount is in minor units -> centralize conversion and add tests for the configured currency.
- Changing the A2A key from `YOOMONEY` to `YOOKASSA` breaks existing clients/configuration -> update all docs, examples, tests, and deployment configuration in the same change.
- Making external IDs nullable changes the domain shape and tests -> update all constructors, mappers, Agent Card examples, and persistence tests.

## Migration Plan

There is no durable database migration because local storage is H2 in-memory with `create-drop`. Deploy the code and restart the service; existing test data is discarded by design. Update callers and configuration from `YOOMONEY` to `YOOKASSA` before deployment. Rollback is a code/config revert; no external schema or provider data is changed by this module.
