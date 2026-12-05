package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import java.util.UUID

class YooKassaComponentsTests {
    private val paymentId = UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val refundId = UUID.fromString("22222222-2222-2222-2222-222222222222")

    @Test
    fun promptBuilderNamesEveryAllowedOperationAndRequiredData() {
        val builder = YooKassaPromptBuilder()
        val payment = payment(externalId = "payment-external")
        val refund = refund(externalId = "refund-external")
        val amount = YooKassaProviderAmount("15.00", "RUB")
        val receipt = mapOf(
            "customer" to mapOf("email" to "customer@example.test"),
            "internet" to true,
            "items" to listOf(
                mapOf(
                    "description" to "Order 42",
                    "amount" to mapOf("value" to "15.00", "currency" to "RUB"),
                    "quantity" to 1,
                    "vat_code" to 1,
                    "payment_subject" to "service",
                    "payment_mode" to "full_prepayment",
                    "measure" to "piece"
                )
            ),
            "tax_system_code" to 1
        )

        val createPayment = builder.createPayment(payment, amount, receipt)
        val getPayment = builder.getPayment(payment)
        val createRefund = builder.createRefund(refund, payment, amount, receipt)
        val getRefund = builder.getRefund(refund)

        assertTrue(createPayment.contains("create_payment"))
        assertTrue(createPayment.contains(payment.id.toString()))
        assertTrue(createPayment.contains("15.00"))
        assertTrue(createPayment.contains("RUB"))
        assertTrue(createPayment.contains("\"customer\":{\"email\":\"customer@example.test\"}"))
        assertTrue(createPayment.contains("\"items\":[{"))
        assertTrue(getPayment.contains("get_payment"))
        assertTrue(getPayment.contains("payment-external"))
        assertTrue(createRefund.contains("create_refund"))
        assertTrue(createRefund.contains("payment-external"))
        assertTrue(createRefund.contains("refund.id".replace("refund.id", refund.id.toString())))
        assertTrue(createRefund.contains("\"tax_system_code\":1"))
        assertTrue(getRefund.contains("get_refund"))
        assertTrue(getRefund.contains("refund-external"))
        listOf(createPayment, getPayment, createRefund, getRefund).forEach { prompt ->
            assertFalse(prompt.contains("Bearer secret-token"))
            assertFalse(prompt.contains("MY_DEEPSEEK_API_KEY=secret"))
        }
    }

    @Test
    fun parsesStrictPaymentAndRefundResponses() {
        val parser = YooKassaChatResponseParser()
        val paymentResponse = parser.parse(
            """{"ok":true,"operation":"create_payment","payment":{"id":"p1","status":"pending","amount":{"value":"15.00","currency":"RUB"},"confirmation_url":"https://example.test","payment_method":"bank_card"}}""",
            YooKassaOperation.CREATE_PAYMENT
        )
        val refundResponse = parser.parse(
            """{"ok":true,"operation":"get_refund","refund":{"id":"r1","payment_id":"p1","status":"succeeded","amount":{"value":"5.00","currency":"RUB"}}}""",
            YooKassaOperation.GET_REFUND
        )

        assertEquals("p1", paymentResponse.payment?.id)
        assertEquals("https://example.test", paymentResponse.payment?.confirmationUrl)
        assertEquals("r1", refundResponse.refund?.id)
        assertEquals("p1", refundResponse.refund?.paymentId)
    }

    @Test
    fun parsesPaymentResponseWithoutOptionalProviderFields() {
        val response = YooKassaChatResponseParser().parse(
            """{"ok":true,"operation":"create_payment","payment":{"id":"p1","status":"pending","amount":{"value":"15.00","currency":"RUB"}}}""",
            YooKassaOperation.CREATE_PAYMENT
        )

        assertNull(response.payment?.paymentMethod)
        assertNull(response.payment?.confirmationUrl)
    }

    @Test
    fun rejectsProseTrailingTokensFailureShapeAndMissingFields() {
        val parser = YooKassaChatResponseParser()

        assertThrows(YooKassaProtocolException::class.java) {
            parser.parse("Here is the result", YooKassaOperation.CREATE_PAYMENT)
        }
        assertThrows(YooKassaProtocolException::class.java) {
            parser.parse(
                """{"ok":true,"operation":"create_payment","payment":{"id":"p1","status":"pending","amount":{"value":"15.00","currency":"RUB"}}} trailing""",
                YooKassaOperation.CREATE_PAYMENT
            )
        }
        assertThrows(YooKassaProviderException::class.java) {
            parser.parse(
                """{"ok":false,"operation":"create_payment","error":"provider failed"}""",
                YooKassaOperation.CREATE_PAYMENT
            )
        }
        assertThrows(YooKassaProtocolException::class.java) {
            parser.parse(
                """{"ok":true,"operation":"create_payment","payment":{"status":"pending","amount":{"value":"15.00","currency":"RUB"}}}""",
                YooKassaOperation.CREATE_PAYMENT
            )
        }
        assertThrows(YooKassaProtocolException::class.java) {
            parser.parse(
                """{"ok":true,"operation":"get_refund","refund":{"id":"r1","status":"pending","amount":{"value":"5.00","currency":"RUB"}}}""",
                YooKassaOperation.GET_REFUND
            )
        }
    }

    @Test
    fun convertsMinorUnitsToProviderDecimalsAndBack() {
        val converter = YooKassaAmountConverter()

        val rub = converter.toProviderAmount(1_500, 643)
        val jpy = converter.toProviderAmount(500, 392)

        assertEquals("15.00", rub.value)
        assertEquals("RUB", rub.currency)
        assertEquals("500", jpy.value)
        assertEquals(1_500, converter.toMinorUnits("15.00", 643))
        assertEquals(500, converter.toMinorUnits("500", 392))
        assertTrue(converter.matches(YooKassaProviderAmount("15.0", "RUB"), 1_500, 643))
        assertThrows(YooKassaProtocolException::class.java) {
            converter.toMinorUnits("15.001", 643)
        }
    }

    @Test
    fun mapsKnownProviderStatusesAndRejectsUnknownValues() {
        val mapper = YooKassaStatusMapper()

        assertEquals(PaymentStatus.PENDING, mapper.toPaymentStatus("pending"))
        assertEquals(PaymentStatus.PENDING, mapper.toPaymentStatus("waiting_for_capture"))
        assertEquals(PaymentStatus.SUCCEEDED, mapper.toPaymentStatus("succeeded"))
        assertEquals(PaymentStatus.FAILED, mapper.toPaymentStatus("canceled"))
        assertEquals(RefundStatus.PENDING, mapper.toRefundStatus("pending"))
        assertEquals(RefundStatus.SUCCEEDED, mapper.toRefundStatus("succeeded"))
        assertEquals(RefundStatus.FAILED, mapper.toRefundStatus("canceled"))
        assertThrows(YooKassaProtocolException::class.java) { mapper.toPaymentStatus("unknown") }
        assertThrows(YooKassaProtocolException::class.java) { mapper.toRefundStatus("waiting_for_capture") }
    }

    @Test
    fun sanitizesSecretsAuthorizationAndLength() {
        val sanitizer = YooKassaErrorSanitizer(listOf("mcp-secret", "sk-model-secret"), maxLength = 80)

        val sanitized = sanitizer.sanitize(
            "Authorization: Bearer mcp-secret; MY_DEEPSEEK_API_KEY=sk-model-secret; provider failed"
        )

        assertFalse(sanitized.contains("mcp-secret"))
        assertFalse(sanitized.contains("sk-model-secret"))
        assertTrue(sanitized.contains("[REDACTED]"))
        assertTrue(sanitized.length <= 80)
    }

    private fun payment(externalId: String?) = Payment(
        id = paymentId,
        userId = "user-1",
        idempotencyKey = "payment-key",
        paymentAggregatorId = "YOOKASSA",
        paymentMethod = null,
        confirmationUrl = null,
        returnUrl = "https://example.test/return",
        externalId = externalId,
        status = PaymentStatus.INIT,
        description = "Order 42",
        amount = 1_500,
        currencyId = 643,
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )

    private fun refund(externalId: String?) = Refund(
        id = refundId,
        userId = "user-1",
        idempotencyKey = "refund-key",
        paymentAggregatorId = "YOOKASSA",
        paymentId = paymentId,
        externalId = externalId,
        status = RefundStatus.INIT,
        amount = 500,
        reason = "Customer request",
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )
}
