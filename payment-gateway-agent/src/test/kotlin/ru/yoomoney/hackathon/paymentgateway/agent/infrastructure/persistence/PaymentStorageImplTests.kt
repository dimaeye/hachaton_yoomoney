package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.context.annotation.Import
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentAggregatorRepository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentRepository
import java.util.UUID

@DataJpaTest
@Import(PaymentStorageImpl::class)
class PaymentStorageImplTests {

    @Autowired
    lateinit var paymentStorage: PaymentStorageImpl

    @Autowired
    lateinit var paymentAggregatorRepository: PaymentAggregatorRepository

    @Autowired
    lateinit var paymentRepository: PaymentRepository

    @Test
    fun savesAndLoadsPayment() {
        val payment = payment()

        paymentStorage.save(payment)

        val loaded = paymentStorage.findById(payment.id) ?: error("Payment was not found")

        assertEquals(payment.id, loaded.id)
        assertEquals(payment.userId, loaded.userId)
        assertEquals(payment.idempotencyKey, loaded.idempotencyKey)
        assertEquals(payment.externalId, loaded.externalId)
        assertEquals(payment.status, loaded.status)
        assertEquals(
            "aggregator",
            paymentAggregatorRepository.findById(loaded.paymentAggregatorId).orElseThrow().id
        )
    }

    @Test
    fun allowsMultipleInitializedPaymentsWithoutExternalIds() {
        val first = paymentStorage.save(payment(idempotencyKey = "first"))
        val second = paymentStorage.save(payment(idempotencyKey = "second"))

        assertEquals(PaymentStatus.INIT, paymentStorage.findById(first.id)!!.status)
        assertEquals(PaymentStatus.INIT, paymentStorage.findById(second.id)!!.status)
        assertNull(first.externalId)
        assertNull(second.externalId)
        assertEquals(2, paymentRepository.count())
    }

    @Test
    fun updatesProviderResultOnTheSameOwnedPayment() {
        val payment = paymentStorage.save(payment())

        val updated = paymentStorage.updateProviderResult(
            id = payment.id,
            userId = payment.userId,
            paymentAggregatorId = payment.paymentAggregatorId,
            externalId = "provider-payment",
            status = PaymentStatus.PENDING,
            paymentMethod = "bank_card",
            confirmationUrl = "https://yookassa.test/confirm",
            errorDetails = null,
            updatedAt = 2_000
        )

        assertEquals(payment.id, updated.id)
        assertEquals("provider-payment", updated.externalId)
        assertEquals(PaymentStatus.PENDING, updated.status)
        assertEquals("bank_card", updated.paymentMethod)
        assertEquals("https://yookassa.test/confirm", updated.confirmationUrl)
        assertEquals(2_000, updated.updatedAt)
        assertEquals(1, paymentRepository.count())
    }

    @Test
    fun rejectsProviderResultUpdateForAnotherOwner() {
        val payment = paymentStorage.save(payment())

        assertThrows(NoSuchElementException::class.java) {
            paymentStorage.updateProviderResult(
                id = payment.id,
                userId = "other-user",
                paymentAggregatorId = payment.paymentAggregatorId,
                externalId = "provider-payment",
                status = PaymentStatus.PENDING,
                paymentMethod = null,
                confirmationUrl = null,
                errorDetails = null,
                updatedAt = 2_000
            )
        }
    }

    @Test
    fun updatesPaymentStatus() {
        val payment = paymentStorage.save(payment())

        val updated = paymentStorage.updateStatus(
            id = payment.id,
            status = PaymentStatus.SUCCEEDED,
            errorDetails = null,
            updatedAt = 2_000
        )

        assertEquals(PaymentStatus.SUCCEEDED, updated.status)
        assertEquals(2_000, updated.updatedAt)
        assertNull(updated.errorDetails)
    }

    @Test
    fun rejectsStatusUpdateForUnknownPayment() {
        val exception = assertThrows(NoSuchElementException::class.java) {
            paymentStorage.updateStatus(
                id = UUID.randomUUID(),
                status = PaymentStatus.FAILED,
                errorDetails = "missing",
                updatedAt = 2_000
            )
        }

        assertTrue(exception.message!!.contains("not found"))
    }

    private fun payment(idempotencyKey: String = "payment-${UUID.randomUUID()}") = Payment(
        id = UUID.randomUUID(),
        userId = "user-1",
        idempotencyKey = idempotencyKey,
        paymentAggregatorId = "aggregator",
        paymentMethod = "card",
        confirmationUrl = "https://example.com/confirm",
        returnUrl = "https://example.com/return",
        externalId = null,
        status = PaymentStatus.INIT,
        description = "Test payment",
        amount = 1_000,
        currencyId = 643,
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )
}
