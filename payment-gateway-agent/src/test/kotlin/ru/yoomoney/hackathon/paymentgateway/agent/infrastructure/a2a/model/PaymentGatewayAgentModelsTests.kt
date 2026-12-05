package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.util.UUID

class PaymentGatewayAgentModelsTests {

    private val objectMapper = JsonMapper.builder()
        .addModule(KotlinModule.Builder().build())
        .build()

    @Test
    fun exposesFourCanonicalSkillIds() {
        assertEquals(4, AgentSkillIds.ALL.size)
        assertEquals(AgentSkillIds.ALL.distinct(), AgentSkillIds.ALL)
    }

    @Test
    fun roundTripsCreateRequestsWithIdempotencyKeys() {
        val receipt = mapOf(
            "customer" to mapOf("email" to "customer@example.test"),
            "internet" to true,
            "items" to listOf(mapOf("description" to "Order 42"))
        )
        val paymentRequest = CreatePaymentRequest(
            userId = "user-1",
            paymentAggregatorId = "YOOKASSA",
            idempotencyKey = "payment-key",
            amount = 1_500,
            description = "Order 42",
            receipt = receipt
        )
        val refundRequest = CreateRefundRequest(
            userId = "user-1",
            paymentAggregatorId = "YOOKASSA",
            idempotencyKey = "refund-key",
            paymentId = UUID.randomUUID().toString(),
            amount = 500,
            description = "Customer request",
            receipt = receipt
        )

        assertEquals(
            paymentRequest,
            objectMapper.readValue(objectMapper.writeValueAsString(paymentRequest), CreatePaymentRequest::class.java)
        )
        assertEquals(
            refundRequest,
            objectMapper.readValue(objectMapper.writeValueAsString(refundRequest), CreateRefundRequest::class.java)
        )
        assertEquals(receipt, paymentRequest.receipt)
        assertEquals(receipt, refundRequest.receipt)
    }

    @Test
    fun roundTripsStatusRequests() {
        val paymentRequest = GetPaymentStatusRequest(
            paymentId = UUID.randomUUID().toString(),
            userId = "user-1",
            paymentAggregatorId = "YOOKASSA"
        )
        val refundRequest = GetRefundStatusRequest(
            refundId = UUID.randomUUID().toString(),
            userId = "user-1",
            paymentAggregatorId = "YOOKASSA"
        )

        assertEquals(
            paymentRequest,
            objectMapper.readValue(objectMapper.writeValueAsString(paymentRequest), GetPaymentStatusRequest::class.java)
        )
        assertEquals(
            refundRequest,
            objectMapper.readValue(objectMapper.writeValueAsString(refundRequest), GetRefundStatusRequest::class.java)
        )
    }

    @Test
    fun roundTripsFullPaymentAndRefund() {
        val payment = payment()
        val refund = refund(payment.id)

        val loadedPayment = objectMapper.readValue(objectMapper.writeValueAsString(payment), Payment::class.java)
        val loadedRefund = objectMapper.readValue(objectMapper.writeValueAsString(refund), Refund::class.java)

        assertEquals(payment, loadedPayment)
        assertEquals(refund, loadedRefund)
    }

    @Test
    fun roundTripsInitializedPaymentAndRefundWithoutProviderIds() {
        val payment = payment().copy(
            paymentAggregatorId = "YOOKASSA",
            externalId = null,
            status = PaymentStatus.INIT
        )
        val refund = refund(payment.id).copy(
            paymentAggregatorId = "YOOKASSA",
            externalId = null,
            status = RefundStatus.INIT
        )

        val loadedPayment = objectMapper.readValue(objectMapper.writeValueAsString(payment), Payment::class.java)
        val loadedRefund = objectMapper.readValue(objectMapper.writeValueAsString(refund), Refund::class.java)

        assertEquals(payment, loadedPayment)
        assertEquals(refund, loadedRefund)
        assertEquals(null, loadedPayment.externalId)
        assertEquals(null, loadedRefund.externalId)
    }

    private fun payment() = Payment(
        id = UUID.randomUUID(),
        userId = "user-1",
        idempotencyKey = "payment-key",
        paymentAggregatorId = "YOOKASSA",
        paymentMethod = "bank_card",
        confirmationUrl = "https://example.test/confirm",
        returnUrl = "https://example.test/return",
        externalId = "payment-1",
        status = PaymentStatus.PENDING,
        description = "Order 42",
        amount = 1_500,
        currencyId = 643,
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )

    private fun refund(paymentId: UUID) = Refund(
        id = UUID.randomUUID(),
        userId = "user-1",
        idempotencyKey = "refund-key",
        paymentAggregatorId = "YOOKASSA",
        paymentId = paymentId,
        externalId = "refund-1",
        status = RefundStatus.PENDING,
        amount = 500,
        reason = "Customer request",
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )
}
