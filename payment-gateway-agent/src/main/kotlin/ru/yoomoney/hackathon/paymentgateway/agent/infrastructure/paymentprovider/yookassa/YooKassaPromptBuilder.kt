package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.json.JsonMapper

class YooKassaPromptBuilder(
    private val objectMapper: ObjectMapper = JsonMapper.builder().build()
) {
    fun createPayment(
        payment: Payment,
        amount: YooKassaProviderAmount,
        receipt: Map<String, Any?>? = null
    ): String = buildPrompt(
        operation = YooKassaOperation.CREATE_PAYMENT,
        operationId = payment.id.toString(),
        fields = linkedMapOf(
            "amount.value" to amount.value,
            "amount.currency" to amount.currency,
            "description" to payment.description.orEmpty()
        ).withReceipt(receipt),
        responseEntity = "payment"
    )

    fun getPayment(payment: Payment): String = buildPrompt(
        operation = YooKassaOperation.GET_PAYMENT,
        operationId = payment.id.toString(),
        fields = linkedMapOf("id" to payment.externalId.orEmpty()),
        responseEntity = "payment"
    )

    fun createRefund(
        refund: Refund,
        payment: Payment,
        amount: YooKassaProviderAmount,
        receipt: Map<String, Any?>? = null
    ): String = buildPrompt(
        operation = YooKassaOperation.CREATE_REFUND,
        operationId = refund.id.toString(),
        fields = linkedMapOf(
            "amount.value" to amount.value,
            "amount.currency" to amount.currency,
            "payment_id" to payment.externalId.orEmpty(),
            "description" to refund.reason.orEmpty()
        ).withReceipt(receipt),
        responseEntity = "refund"
    )

    fun getRefund(refund: Refund): String = buildPrompt(
        operation = YooKassaOperation.GET_REFUND,
        operationId = refund.id.toString(),
        fields = linkedMapOf("id" to refund.externalId.orEmpty()),
        responseEntity = "refund"
    )

    private fun buildPrompt(
        operation: YooKassaOperation,
        operationId: String,
        fields: Map<String, String>,
        responseEntity: String
    ): String = buildString {
        appendLine("Execute exactly one YooKassa operation using the MCP tool `${operation.toolName}`.")
        appendLine("Do not call any other MCP tool and do not replace this operation.")
        appendLine("Use only the request data below. Never invent or guess values.")
        appendLine("Internal operation id: $operationId")
        appendLine("Tool parameters:")
        fields.forEach { (name, value) -> appendLine("- $name: $value") }
        appendLine()
        appendLine("Rules:")
        appendLine("- Copy every value exactly as provided.")
        appendLine("- If receipt is provided, pass its JSON object unchanged to the tool and do not omit, reshape or invent receipt fields.")
        appendLine("- confirmation_url and payment_method are optional payment fields; omit them when the tool result does not contain them.")
        appendLine("- Do not expose MCP tokens, model API keys, Authorization headers or raw provider responses.")
        appendLine("- If the tool is unavailable or fails, return the error JSON shape.")
        appendLine("- Return exactly one JSON object without Markdown, prose, comments or code fences.")
        appendLine()
        appendLine("Success JSON shape:")
        appendLine(successShape(operation, responseEntity))
        appendLine("Failure JSON shape:")
        appendLine("""{"ok":false,"operation":"${operation.toolName}","error":"safe error"}""")
    }

    private fun LinkedHashMap<String, String>.withReceipt(receipt: Map<String, Any?>?): LinkedHashMap<String, String> =
        apply {
            receipt?.let { put("receipt", objectMapper.writeValueAsString(it)) }
        }

    private fun successShape(operation: YooKassaOperation, responseEntity: String): String =
        if (responseEntity == "payment") {
            """{"ok":true,"operation":"${operation.toolName}","payment":{"id":"provider-id","status":"pending","amount":{"value":"15.00","currency":"RUB"},"confirmation_url":"https://...","payment_method":"bank_card"}}"""
        } else {
            """{"ok":true,"operation":"${operation.toolName}","refund":{"id":"provider-id","payment_id":"provider-payment-id","status":"pending","amount":{"value":"5.00","currency":"RUB"}}}"""
        }
}
