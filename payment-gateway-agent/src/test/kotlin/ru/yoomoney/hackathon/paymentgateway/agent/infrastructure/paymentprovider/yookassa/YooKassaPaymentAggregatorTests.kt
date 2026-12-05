package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.clearInvocations
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.ai.chat.client.ChatClient
import org.springframework.core.env.Environment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreatePaymentCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreateRefundCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetPaymentStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetRefundStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.IdempotencyConflictException
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.PaymentServiceImpl
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.PaymentStorage
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.RefundStorage
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.AggregatorProperties
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.PaymentGatewayProperties
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.YooKassaMcpProperties
import java.util.UUID

class YooKassaPaymentAggregatorTests {
    private lateinit var paymentStorage: InMemoryPaymentStorage
    private lateinit var refundStorage: InMemoryRefundStorage
    private lateinit var chatClient: ChatClient
    private lateinit var aggregator: YooKassaPaymentAggregator
    private val responses = ArrayDeque<String?>()
    private var onChatClientCall: (() -> Unit)? = null

    @BeforeEach
    fun setUp() {
        paymentStorage = InMemoryPaymentStorage()
        refundStorage = InMemoryRefundStorage()
        chatClient = mock(ChatClient::class.java, RETURNS_DEEP_STUBS)
        `when`(chatClient.prompt().user(anyString()).call().content()).thenAnswer {
            onChatClientCall?.invoke()
            responses.removeFirst()
        }
        clearInvocations(chatClient)

        val environment = mock(Environment::class.java)
        `when`(environment.getProperty(anyString())).thenReturn(null)
        aggregator = YooKassaPaymentAggregator(
            paymentGatewayChatClient = chatClient,
            paymentService = PaymentServiceImpl(paymentStorage, refundStorage),
            properties = properties(),
            yooKassaMcpProperties = YooKassaMcpProperties().apply { token = "mcp-secret" },
            environment = environment
        )
    }

    @Test
    fun persistsInitBeforeChatClientAndUpdatesSamePaymentRow() {
        responses.addLast(paymentResponse("create_payment", "pay-1", "pending"))
        onChatClientCall = {
            val stored = paymentStorage.payments.values.single()
            assertEquals(PaymentStatus.INIT, stored.status)
            assertNull(stored.externalId)
        }

        val result = aggregator.createPayment(paymentCommand())

        assertEquals(PaymentStatus.PENDING, result.status)
        assertEquals("pay-1", result.externalId)
        assertEquals("https://yookassa.test/confirm", result.confirmationUrl)
        assertEquals("bank_card", result.paymentMethod)
        assertEquals(1, paymentStorage.payments.size)
        assertEquals(result.id, paymentStorage.payments.values.single().id)
    }

    @Test
    fun marksPaymentFailedAndReturnsStoredRecordWhenResponseIsInvalid() {
        responses.addLast("not-json")

        val result = aggregator.createPayment(paymentCommand())

        assertEquals(PaymentStatus.FAILED, result.status)
        assertNull(result.externalId)
        assertTrue(result.errorDetails!!.contains("invalid JSON"))
        assertEquals(1, paymentStorage.payments.size)
        assertEquals(result.id, paymentStorage.payments.values.single().id)
    }

    @Test
    fun replaysIdempotentPaymentWithoutCallingChatClientAndRejectsDifferentPayload() {
        responses.addLast(paymentResponse("create_payment", "pay-1", "pending"))
        val command = paymentCommand()
        val first = aggregator.createPayment(command)

        val replay = aggregator.createPayment(command)

        assertEquals(first, replay)
        verify(chatClient, times(1)).prompt()
        assertThrows(IdempotencyConflictException::class.java) {
            aggregator.createPayment(command.copy(amount = command.amount + 1))
        }
        verify(chatClient, times(1)).prompt()
    }

    @Test
    fun createsRefundAfterInitAndUpdatesTheSameRow() {
        val payment = seedPayment(externalId = "pay-1", status = PaymentStatus.SUCCEEDED)
        responses.addLast(refundResponse("create_refund", "ref-1", "pay-1", "pending"))
        onChatClientCall = {
            val stored = refundStorage.refunds.values.single()
            assertEquals(RefundStatus.INIT, stored.status)
            assertNull(stored.externalId)
        }

        val result = aggregator.createRefund(refundCommand(payment.id))

        assertEquals(RefundStatus.PENDING, result.status)
        assertEquals("ref-1", result.externalId)
        assertEquals(1, refundStorage.refunds.size)
        assertEquals(result.id, refundStorage.refunds.values.single().id)
    }

    @Test
    fun failsRefundWhenPaymentHasNoProviderIdWithoutCallingChatClient() {
        val payment = seedPayment(externalId = null, status = PaymentStatus.INIT)

        val result = aggregator.createRefund(refundCommand(payment.id))

        assertEquals(RefundStatus.FAILED, result.status)
        assertTrue(result.errorDetails!!.contains("provider id"))
        verify(chatClient, never()).prompt()
    }

    @Test
    fun recordsExplicitFailedRefundWhenToolIsUnavailable() {
        val payment = seedPayment(externalId = "pay-1", status = PaymentStatus.SUCCEEDED)
        responses.addLast(
            """{"ok":false,"operation":"create_refund","error":"create_refund is unavailable"}"""
        )

        val result = aggregator.createRefund(refundCommand(payment.id))

        assertEquals(RefundStatus.FAILED, result.status)
        assertTrue(result.errorDetails!!.contains("unavailable"))
    }

    @Test
    fun refreshesPendingPaymentThenReturnsTerminalDatabaseValue() {
        val payment = seedPayment(externalId = "pay-1", status = PaymentStatus.PENDING)
        responses.addLast(paymentResponse("get_payment", "pay-1", "succeeded"))

        val refreshed = aggregator.getPaymentStatus(paymentQuery(payment.id))
        val databaseOnly = aggregator.getPaymentStatus(paymentQuery(payment.id))

        assertEquals(PaymentStatus.SUCCEEDED, refreshed.status)
        assertEquals(PaymentStatus.SUCCEEDED, databaseOnly.status)
        verify(chatClient, times(1)).prompt()
    }

    @Test
    fun returnsInitWithoutCallingChatClient() {
        val payment = seedPayment(externalId = null, status = PaymentStatus.INIT)

        val result = aggregator.getPaymentStatus(paymentQuery(payment.id))

        assertEquals(PaymentStatus.INIT, result.status)
        verify(chatClient, never()).prompt()
    }

    @Test
    fun leavesPendingPaymentUnchangedOnUnknownProviderStatus() {
        val payment = seedPayment(externalId = "pay-1", status = PaymentStatus.PENDING)
        responses.addLast(paymentResponse("get_payment", "pay-1", "mystery"))

        assertThrows(RuntimeException::class.java) {
            aggregator.getPaymentStatus(paymentQuery(payment.id))
        }

        assertEquals(PaymentStatus.PENDING, paymentStorage.payments.getValue(payment.id).status)
    }

    @Test
    fun sanitizesProviderFailureReturnedFromStatusRefresh() {
        val payment = seedPayment(externalId = "pay-1", status = PaymentStatus.PENDING)
        responses.addLast(
            """{"ok":false,"operation":"get_payment","error":"YOO_KASSA_MCP_TOKEN=mcp-secret"}"""
        )

        val error = assertThrows(RuntimeException::class.java) {
            aggregator.getPaymentStatus(paymentQuery(payment.id))
        }

        assertTrue(!error.message.orEmpty().contains("mcp-secret"))
        assertEquals(PaymentStatus.PENDING, paymentStorage.payments.getValue(payment.id).status)
    }

    @Test
    fun refreshesPendingRefundThenReturnsTerminalDatabaseValue() {
        val payment = seedPayment(externalId = "pay-1", status = PaymentStatus.SUCCEEDED)
        val refund = seedRefund(payment.id, externalId = "ref-1", status = RefundStatus.PENDING)
        responses.addLast(refundResponse("get_refund", "ref-1", "pay-1", "succeeded"))

        val refreshed = aggregator.getRefundStatus(refundQuery(refund.id))
        val databaseOnly = aggregator.getRefundStatus(refundQuery(refund.id))

        assertEquals(RefundStatus.SUCCEEDED, refreshed.status)
        assertEquals(RefundStatus.SUCCEEDED, databaseOnly.status)
        verify(chatClient, times(1)).prompt()
    }

    @Test
    fun rejectsUnknownAggregatorBeforeWriting() {
        assertThrows(IllegalArgumentException::class.java) {
            aggregator.createPayment(paymentCommand().copy(paymentAggregatorId = "UNKNOWN"))
        }

        assertTrue(paymentStorage.payments.isEmpty())
        verify(chatClient, never()).prompt()
    }

    @Test
    fun rejectsReceiptWithoutCustomerContactBeforeWriting() {
        val command = paymentCommand().copy(
            receipt = mapOf(
                "customer" to mapOf("email" to ""),
                "items" to listOf(mapOf("description" to "Order 42"))
            )
        )

        assertThrows(IllegalArgumentException::class.java) {
            aggregator.createPayment(command)
        }

        assertTrue(paymentStorage.payments.isEmpty())
        verify(chatClient, never()).prompt()
    }

    @Test
    fun runsCreateStatusRefundStatusLifecycleWithStubbedChatClient() {
        responses.addLast(paymentResponse("create_payment", "pay-1", "pending"))
        responses.addLast(paymentResponse("get_payment", "pay-1", "succeeded"))
        responses.addLast(refundResponse("create_refund", "ref-1", "pay-1", "pending"))
        responses.addLast(refundResponse("get_refund", "ref-1", "pay-1", "succeeded"))

        val payment = aggregator.createPayment(paymentCommand())
        val refreshedPayment = aggregator.getPaymentStatus(paymentQuery(payment.id))
        val storedPayment = aggregator.getPaymentStatus(paymentQuery(payment.id))
        val refund = aggregator.createRefund(refundCommand(payment.id))
        val refreshedRefund = aggregator.getRefundStatus(refundQuery(refund.id))
        val storedRefund = aggregator.getRefundStatus(refundQuery(refund.id))

        assertEquals(PaymentStatus.PENDING, payment.status)
        assertEquals(PaymentStatus.SUCCEEDED, refreshedPayment.status)
        assertEquals(PaymentStatus.SUCCEEDED, storedPayment.status)
        assertEquals(RefundStatus.PENDING, refund.status)
        assertEquals(RefundStatus.SUCCEEDED, refreshedRefund.status)
        assertEquals(RefundStatus.SUCCEEDED, storedRefund.status)
        assertEquals(1, paymentStorage.payments.size)
        assertEquals(1, refundStorage.refunds.size)
        verify(chatClient, times(4)).prompt()
    }

    private fun seedPayment(externalId: String?, status: PaymentStatus): Payment =
        paymentStorage.save(
            Payment(
                id = UUID.randomUUID(),
                userId = USER_ID,
                idempotencyKey = "seed-payment-${UUID.randomUUID()}",
                paymentAggregatorId = AGGREGATOR,
                paymentMethod = "bank_card",
                confirmationUrl = null,
                returnUrl = "https://example.test/return",
                externalId = externalId,
                status = status,
                description = "Order 42",
                amount = 1_500,
                currencyId = 643,
                createdAt = 1_000,
                updatedAt = null,
                errorDetails = null
            )
        )

    private fun seedRefund(paymentId: UUID, externalId: String?, status: RefundStatus): Refund =
        refundStorage.save(
            Refund(
                id = UUID.randomUUID(),
                userId = USER_ID,
                idempotencyKey = "seed-refund-${UUID.randomUUID()}",
                paymentAggregatorId = AGGREGATOR,
                paymentId = paymentId,
                externalId = externalId,
                status = status,
                amount = 500,
                reason = "Customer request",
                createdAt = 1_000,
                updatedAt = null,
                errorDetails = null
            )
        )

    private fun paymentCommand() = CreatePaymentCommand(
        userId = USER_ID,
        paymentAggregatorId = AGGREGATOR,
        idempotencyKey = "payment-key",
        amount = 1_500,
        description = "Order 42"
    )

    private fun refundCommand(paymentId: UUID) = CreateRefundCommand(
        userId = USER_ID,
        paymentAggregatorId = AGGREGATOR,
        idempotencyKey = "refund-key",
        paymentId = paymentId,
        amount = 500,
        description = "Customer request"
    )

    private fun paymentQuery(paymentId: UUID) = GetPaymentStatusQuery(
        paymentId = paymentId,
        userId = USER_ID,
        paymentAggregatorId = AGGREGATOR
    )

    private fun refundQuery(refundId: UUID) = GetRefundStatusQuery(
        refundId = refundId,
        userId = USER_ID,
        paymentAggregatorId = AGGREGATOR
    )

    private fun paymentResponse(operation: String, id: String, status: String) =
        """{"ok":true,"operation":"$operation","payment":{"id":"$id","status":"$status","amount":{"value":"15.00","currency":"RUB"},"confirmation_url":"https://yookassa.test/confirm","payment_method":"bank_card"}}"""

    private fun refundResponse(operation: String, id: String, paymentId: String, status: String) =
        """{"ok":true,"operation":"$operation","refund":{"id":"$id","payment_id":"$paymentId","status":"$status","amount":{"value":"5.00","currency":"RUB"}}}"""

    private fun properties() = PaymentGatewayProperties().apply {
        aggregators[AGGREGATOR] = AggregatorProperties().apply {
            paymentMethod = "bank_card"
            confirmationUrl = "https://example.test/confirm"
            returnUrl = "https://example.test/return"
            currencyId = 643
        }
    }

    private class InMemoryPaymentStorage : PaymentStorage {
        val payments = linkedMapOf<UUID, Payment>()

        override fun save(payment: Payment): Payment {
            payments[payment.id] = payment
            return payment
        }

        override fun findById(id: UUID): Payment? = payments[id]

        override fun findByIdAndOwner(id: UUID, userId: String, paymentAggregatorId: String): Payment? =
            payments[id]?.takeIf {
                it.userId == userId && it.paymentAggregatorId == paymentAggregatorId
            }

        override fun findByIdempotencyKey(
            userId: String,
            paymentAggregatorId: String,
            idempotencyKey: String
        ): Payment? = payments.values.find {
            it.userId == userId &&
                it.paymentAggregatorId == paymentAggregatorId &&
                it.idempotencyKey == idempotencyKey
        }

        override fun updateStatus(
            id: UUID,
            status: PaymentStatus,
            errorDetails: String?,
            updatedAt: Long
        ): Payment {
            val payment = payments.getValue(id)
            return payment.copy(status = status, errorDetails = errorDetails, updatedAt = updatedAt)
                .also { payments[id] = it }
        }

        override fun updateProviderResult(
            id: UUID,
            userId: String,
            paymentAggregatorId: String,
            externalId: String?,
            status: PaymentStatus,
            paymentMethod: String?,
            confirmationUrl: String?,
            errorDetails: String?,
            updatedAt: Long
        ): Payment {
            val payment = findByIdAndOwner(id, userId, paymentAggregatorId)
                ?: throw NoSuchElementException("Payment with id $id not found")
            return payment.copy(
                externalId = externalId,
                status = status,
                paymentMethod = paymentMethod ?: payment.paymentMethod,
                confirmationUrl = confirmationUrl ?: payment.confirmationUrl,
                errorDetails = errorDetails,
                updatedAt = updatedAt
            ).also { payments[id] = it }
        }
    }

    private class InMemoryRefundStorage : RefundStorage {
        val refunds = linkedMapOf<UUID, Refund>()

        override fun save(refund: Refund): Refund {
            refunds[refund.id] = refund
            return refund
        }

        override fun findById(id: UUID): Refund? = refunds[id]

        override fun findByIdAndOwner(id: UUID, userId: String, paymentAggregatorId: String): Refund? =
            refunds[id]?.takeIf {
                it.userId == userId && it.paymentAggregatorId == paymentAggregatorId
            }

        override fun findByIdempotencyKey(
            userId: String,
            paymentAggregatorId: String,
            idempotencyKey: String
        ): Refund? = refunds.values.find {
            it.userId == userId &&
                it.paymentAggregatorId == paymentAggregatorId &&
                it.idempotencyKey == idempotencyKey
        }

        override fun findByPaymentId(paymentId: UUID): List<Refund> =
            refunds.values.filter { it.paymentId == paymentId }

        override fun updateStatus(
            id: UUID,
            status: RefundStatus,
            errorDetails: String?,
            updatedAt: Long
        ): Refund {
            val refund = refunds.getValue(id)
            return refund.copy(status = status, errorDetails = errorDetails, updatedAt = updatedAt)
                .also { refunds[id] = it }
        }

        override fun updateProviderResult(
            id: UUID,
            userId: String,
            paymentAggregatorId: String,
            externalId: String?,
            status: RefundStatus,
            errorDetails: String?,
            updatedAt: Long
        ): Refund {
            val refund = findByIdAndOwner(id, userId, paymentAggregatorId)
                ?: throw NoSuchElementException("Refund with id $id not found")
            return refund.copy(
                externalId = externalId,
                status = status,
                errorDetails = errorDetails,
                updatedAt = updatedAt
            ).also { refunds[id] = it }
        }
    }

    private companion object {
        const val USER_ID = "user-1"
        const val AGGREGATOR = "YOOKASSA"
    }
}
