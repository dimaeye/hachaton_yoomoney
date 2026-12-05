package ru.yoomoney.hackathon.paymentgateway.agent.application.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.PaymentStorage
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.RefundStorage
import java.util.UUID

class PaymentServiceImplTests {

    private lateinit var paymentStorage: FakePaymentStorage
    private lateinit var refundStorage: FakeRefundStorage
    private lateinit var paymentService: PaymentServiceImpl

    @BeforeEach
    fun setUp() {
        paymentStorage = FakePaymentStorage()
        refundStorage = FakeRefundStorage()
        paymentService = PaymentServiceImpl(paymentStorage, refundStorage)
    }

    @Test
    fun createsPaymentThroughStorage() {
        val payment = payment()

        val created = paymentService.createPayment(payment)

        assertSame(payment, created)
        assertSame(payment, paymentStorage.payments[payment.id])
    }

    @Test
    fun loadsPaymentFromStorage() {
        val payment = paymentStorage.save(payment())

        val loaded = paymentService.getPayment(payment.id)

        assertSame(payment, loaded)
    }

    @Test
    fun rejectsUnknownPaymentOnLoad() {
        assertThrows(NoSuchElementException::class.java) {
            paymentService.getPayment(UUID.randomUUID())
        }
    }

    @Test
    fun loadsPaymentForMatchingOwner() {
        val payment = paymentStorage.save(payment())

        val loaded = paymentService.getPayment(payment.id, payment.userId, payment.paymentAggregatorId)

        assertSame(payment, loaded)
    }

    @Test
    fun rejectsPaymentForOtherOwner() {
        val payment = paymentStorage.save(payment())

        assertThrows(NoSuchElementException::class.java) {
            paymentService.getPayment(payment.id, "other-user", payment.paymentAggregatorId)
        }
    }

    @Test
    fun findsPaymentByIdempotencyKey() {
        val payment = paymentStorage.save(payment())

        val found = paymentService.findPaymentByIdempotencyKey(
            payment.userId,
            payment.paymentAggregatorId,
            payment.idempotencyKey
        )

        assertSame(payment, found)
    }

    @Test
    fun updatesPaymentStatusWithCurrentTimestamp() {
        val payment = paymentStorage.save(payment())
        val before = System.currentTimeMillis()

        val updated = paymentService.updatePaymentStatus(
            id = payment.id,
            status = PaymentStatus.SUCCEEDED,
            errorDetails = null
        )
        val after = System.currentTimeMillis()

        assertEquals(PaymentStatus.SUCCEEDED, updated.status)
        assertTrue(paymentStorage.lastUpdatedAt in before..after)
    }

    @Test
    fun updatesPaymentProviderResultForMatchingOwner() {
        val payment = paymentStorage.save(payment())
        val before = System.currentTimeMillis()

        val updated = paymentService.updatePaymentResult(
            id = payment.id,
            userId = payment.userId,
            paymentAggregatorId = payment.paymentAggregatorId,
            externalId = "provider-payment",
            status = PaymentStatus.PENDING,
            paymentMethod = "bank_card",
            confirmationUrl = "https://yookassa.test/confirm",
            errorDetails = null
        )
        val after = System.currentTimeMillis()

        assertEquals("provider-payment", updated.externalId)
        assertEquals(PaymentStatus.PENDING, updated.status)
        assertEquals("bank_card", updated.paymentMethod)
        assertEquals("https://yookassa.test/confirm", updated.confirmationUrl)
        assertTrue(paymentStorage.lastUpdatedAt in before..after)
    }

    @Test
    fun rejectsUnknownPaymentOnStatusUpdate() {
        assertThrows(NoSuchElementException::class.java) {
            paymentService.updatePaymentStatus(
                id = UUID.randomUUID(),
                status = PaymentStatus.FAILED,
                errorDetails = "missing"
            )
        }
    }

    @Test
    fun createsRefundForExistingPayment() {
        val payment = paymentStorage.save(payment())
        val refund = refund(payment.id)

        val created = paymentService.createRefund(refund)

        assertSame(refund, created)
        assertSame(refund, refundStorage.refunds[refund.id])
    }

    @Test
    fun rejectsRefundForUnknownPayment() {
        val refund = refund(UUID.randomUUID())

        assertThrows(NoSuchElementException::class.java) {
            paymentService.createRefund(refund)
        }
        assertTrue(refundStorage.refunds.isEmpty())
    }

    @Test
    fun rejectsRefundForForeignPayment() {
        val payment = paymentStorage.save(payment())
        val refund = refund(payment.id, userId = "other-user")

        assertThrows(NoSuchElementException::class.java) {
            paymentService.createRefund(refund)
        }
        assertTrue(refundStorage.refunds.isEmpty())
    }

    @Test
    fun loadsRefundFromStorage() {
        val refund = refundStorage.save(refund(UUID.randomUUID()))

        val loaded = paymentService.getRefund(refund.id)

        assertSame(refund, loaded)
    }

    @Test
    fun rejectsUnknownRefundOnLoad() {
        assertThrows(NoSuchElementException::class.java) {
            paymentService.getRefund(UUID.randomUUID())
        }
    }

    @Test
    fun loadsRefundForMatchingOwner() {
        val refund = refundStorage.save(refund(UUID.randomUUID()))

        val loaded = paymentService.getRefund(refund.id, refund.userId, refund.paymentAggregatorId)

        assertSame(refund, loaded)
    }

    @Test
    fun rejectsRefundForOtherOwner() {
        val refund = refundStorage.save(refund(UUID.randomUUID()))

        assertThrows(NoSuchElementException::class.java) {
            paymentService.getRefund(refund.id, "other-user", refund.paymentAggregatorId)
        }
    }

    @Test
    fun findsRefundByIdempotencyKey() {
        val refund = refundStorage.save(refund(UUID.randomUUID()))

        val found = paymentService.findRefundByIdempotencyKey(
            refund.userId,
            refund.paymentAggregatorId,
            refund.idempotencyKey
        )

        assertSame(refund, found)
    }

    @Test
    fun loadsRefundsByPaymentFromStorage() {
        val paymentId = UUID.randomUUID()
        val first = refundStorage.save(refund(paymentId))
        val second = refundStorage.save(refund(paymentId))
        refundStorage.save(refund(UUID.randomUUID()))

        val loaded = paymentService.getRefundsByPayment(paymentId)

        assertEquals(setOf(first.id, second.id), loaded.map { it.id }.toSet())
    }

    @Test
    fun updatesRefundStatusWithCurrentTimestamp() {
        val refund = refundStorage.save(refund(UUID.randomUUID()))
        val before = System.currentTimeMillis()

        val updated = paymentService.updateRefundStatus(
            id = refund.id,
            status = RefundStatus.SUCCEEDED,
            errorDetails = null
        )
        val after = System.currentTimeMillis()

        assertEquals(RefundStatus.SUCCEEDED, updated.status)
        assertTrue(refundStorage.lastUpdatedAt in before..after)
    }

    @Test
    fun updatesRefundProviderResultForMatchingOwner() {
        val payment = paymentStorage.save(payment())
        val refund = refundStorage.save(refund(payment.id))

        val updated = paymentService.updateRefundResult(
            id = refund.id,
            userId = refund.userId,
            paymentAggregatorId = refund.paymentAggregatorId,
            externalId = "provider-refund",
            status = RefundStatus.SUCCEEDED,
            errorDetails = null
        )

        assertEquals("provider-refund", updated.externalId)
        assertEquals(RefundStatus.SUCCEEDED, updated.status)
        assertTrue(refundStorage.lastUpdatedAt != null)
    }

    @Test
    fun rejectsUnknownRefundOnStatusUpdate() {
        assertThrows(NoSuchElementException::class.java) {
            paymentService.updateRefundStatus(
                id = UUID.randomUUID(),
                status = RefundStatus.FAILED,
                errorDetails = "missing"
            )
        }
    }

    private fun payment(userId: String = "user-1", paymentAggregatorId: String = "aggregator") = Payment(
        id = UUID.randomUUID(),
        userId = userId,
        idempotencyKey = "payment-${UUID.randomUUID()}",
        paymentAggregatorId = paymentAggregatorId,
        paymentMethod = "card",
        confirmationUrl = "https://example.com/confirm",
        returnUrl = "https://example.com/return",
        externalId = "payment-${UUID.randomUUID()}",
        status = PaymentStatus.PENDING,
        description = "Test payment",
        amount = 1_000,
        currencyId = 643,
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )

    private fun refund(
        paymentId: UUID,
        userId: String = "user-1",
        paymentAggregatorId: String = "aggregator"
    ) = Refund(
        id = UUID.randomUUID(),
        userId = userId,
        idempotencyKey = "refund-${UUID.randomUUID()}",
        paymentAggregatorId = paymentAggregatorId,
        paymentId = paymentId,
        externalId = "refund-${UUID.randomUUID()}",
        status = RefundStatus.PENDING,
        amount = 500,
        reason = "Customer request",
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )

    private class FakePaymentStorage : PaymentStorage {
        val payments = mutableMapOf<UUID, Payment>()
        var lastUpdatedAt: Long? = null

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
            val payment = payments[id]
                ?: throw NoSuchElementException("Payment with id $id not found")
            val updated = payment.copy(
                status = status,
                errorDetails = errorDetails,
                updatedAt = updatedAt
            )
            payments[id] = updated
            lastUpdatedAt = updatedAt
            return updated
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
            val payment = payments[id]
                ?.takeIf { it.userId == userId && it.paymentAggregatorId == paymentAggregatorId }
                ?: throw NoSuchElementException("Payment with id $id not found")
            val updated = payment.copy(
                externalId = externalId,
                status = status,
                paymentMethod = paymentMethod ?: payment.paymentMethod,
                confirmationUrl = confirmationUrl ?: payment.confirmationUrl,
                errorDetails = errorDetails,
                updatedAt = updatedAt
            )
            payments[id] = updated
            lastUpdatedAt = updatedAt
            return updated
        }
    }

    private class FakeRefundStorage : RefundStorage {
        val refunds = mutableMapOf<UUID, Refund>()
        var lastUpdatedAt: Long? = null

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
            val refund = refunds[id]
                ?: throw NoSuchElementException("Refund with id $id not found")
            val updated = refund.copy(
                status = status,
                errorDetails = errorDetails,
                updatedAt = updatedAt
            )
            refunds[id] = updated
            lastUpdatedAt = updatedAt
            return updated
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
            val refund = refunds[id]
                ?.takeIf { it.userId == userId && it.paymentAggregatorId == paymentAggregatorId }
                ?: throw NoSuchElementException("Refund with id $id not found")
            val updated = refund.copy(
                externalId = externalId,
                status = status,
                errorDetails = errorDetails,
                updatedAt = updatedAt
            )
            refunds[id] = updated
            lastUpdatedAt = updatedAt
            return updated
        }
    }
}
