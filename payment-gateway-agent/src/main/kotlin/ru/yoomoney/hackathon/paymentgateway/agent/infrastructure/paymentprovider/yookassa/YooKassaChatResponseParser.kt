package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.PropertyNamingStrategies
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule

class YooKassaChatResponseParser(
    private val objectMapper: ObjectMapper = strictMapper()
) {
    fun parse(content: String?, expectedOperation: YooKassaOperation): YooKassaChatResponse {
        if (content.isNullOrBlank()) {
            throw YooKassaProtocolException("ChatClient returned an empty response")
        }

        val response = try {
            objectMapper.readValue(content.trim(), YooKassaChatResponse::class.java)
        } catch (exception: Exception) {
            throw YooKassaProtocolException("ChatClient returned invalid JSON", exception)
        }

        if (response.ok == false) {
            throw YooKassaProviderException(response.error?.ifBlank { "YooKassa MCP operation failed" }
                ?: "YooKassa MCP operation failed")
        }
        if (response.ok != true) {
            throw YooKassaProtocolException("ChatClient response is missing ok=true")
        }
        if (response.operation != expectedOperation.toolName) {
            throw YooKassaProtocolException(
                "ChatClient response operation ${response.operation ?: "missing"} does not match ${expectedOperation.toolName}"
            )
        }

        when (expectedOperation) {
            YooKassaOperation.CREATE_PAYMENT,
            YooKassaOperation.GET_PAYMENT -> requirePayment(response.payment)

            YooKassaOperation.CREATE_REFUND,
            YooKassaOperation.GET_REFUND -> requireRefund(response.refund)
        }
        return response
    }

    private fun requirePayment(payment: YooKassaPaymentResult?) {
        if (payment == null) {
            throw YooKassaProtocolException("ChatClient response is missing payment")
        }
        requireText(payment.id, "payment.id")
        requireText(payment.status, "payment.status")
        requireAmount(payment.amount, "payment.amount")
    }

    private fun requireRefund(refund: YooKassaRefundResult?) {
        if (refund == null) {
            throw YooKassaProtocolException("ChatClient response is missing refund")
        }
        requireText(refund.id, "refund.id")
        requireText(refund.paymentId, "refund.payment_id")
        requireText(refund.status, "refund.status")
        requireAmount(refund.amount, "refund.amount")
    }

    private fun requireAmount(amount: YooKassaProviderAmount?, field: String) {
        if (amount == null) {
            throw YooKassaProtocolException("ChatClient response is missing $field")
        }
        requireText(amount.value, "$field.value")
        requireText(amount.currency, "$field.currency")
    }

    private fun requireText(value: String?, field: String) {
        if (value.isNullOrBlank()) {
            throw YooKassaProtocolException("ChatClient response is missing $field")
        }
    }

    private companion object {
        fun strictMapper(): ObjectMapper = JsonMapper.builder()
            .addModule(KotlinModule.Builder().build())
            .propertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build()
    }
}
