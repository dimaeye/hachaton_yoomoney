package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.dao.DataIntegrityViolationException
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentAggregatorJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentAggregatorRepository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentRepository
import java.util.UUID

@DataJpaTest
class PaymentRepositoryTests {

    @Autowired
    lateinit var paymentRepository: PaymentRepository

    @Autowired
    lateinit var paymentAggregatorRepository: PaymentAggregatorRepository

    @Test
    fun savesAndLoadsPaymentWithAggregator() {
        val aggregator = paymentAggregatorRepository.saveAndFlush(
            PaymentAggregatorJpaEntity(id = "aggregator", description = "Test aggregator")
        )
        val payment = PaymentJpaEntity(
            id = UUID.randomUUID(),
            userId = "user-1",
            idempotencyKey = "payment-key",
            paymentAggregator = aggregator,
            paymentMethod = "card",
            confirmationUrl = "https://example.com/confirm",
            returnUrl = "https://example.com/return",
            externalId = "payment-1",
            status = PaymentStatus.PENDING,
            description = "Test payment",
            amount = 1000,
            currencyId = 643,
            createdAt = 1_000,
            updatedAt = null,
            errorDetails = null
        )

        paymentRepository.saveAndFlush(payment)

        val loaded = paymentRepository.findById(payment.id).orElseThrow()

        assertEquals(payment.id, loaded.id)
        assertEquals(payment.userId, loaded.userId)
        assertEquals(payment.idempotencyKey, loaded.idempotencyKey)
        assertEquals(payment.externalId, loaded.externalId)
        assertEquals(payment.status, loaded.status)
        assertEquals(payment.amount, loaded.amount)
        assertEquals("aggregator", loaded.paymentAggregator.id)
    }

    @Test
    fun defaultsNewPaymentsToInitWithNullableExternalIdAndAllowsMultiple() {
        val aggregator = paymentAggregatorRepository.saveAndFlush(
            PaymentAggregatorJpaEntity(id = "aggregator", description = "Test aggregator")
        )
        val first = PaymentJpaEntity(
            id = UUID.randomUUID(),
            userId = "user-1",
            idempotencyKey = "payment-key-1",
            paymentAggregator = aggregator,
            createdAt = 1_000
        )
        val second = PaymentJpaEntity(
            id = UUID.randomUUID(),
            userId = "user-1",
            idempotencyKey = "payment-key-2",
            paymentAggregator = aggregator,
            createdAt = 1_000
        )

        paymentRepository.saveAllAndFlush(listOf(first, second))

        assertEquals(PaymentStatus.INIT, paymentRepository.findById(first.id).orElseThrow().status)
        assertEquals(PaymentStatus.INIT, paymentRepository.findById(second.id).orElseThrow().status)
        assertEquals(null, first.externalId)
        assertEquals(null, second.externalId)
    }

    @Test
    fun findsPaymentByOwnerAndAggregator() {
        val aggregator = paymentAggregatorRepository.saveAndFlush(
            PaymentAggregatorJpaEntity(id = "aggregator", description = "Test aggregator")
        )
        val payment = PaymentJpaEntity(
            id = UUID.randomUUID(),
            userId = "user-1",
            idempotencyKey = "payment-key",
            paymentAggregator = aggregator,
            externalId = "payment-owner-1",
            createdAt = 1_000
        )
        paymentRepository.saveAndFlush(payment)

        val loaded = paymentRepository.findByIdAndUserIdAndPaymentAggregatorId(
            payment.id,
            payment.userId,
            payment.paymentAggregator.id
        )

        assertEquals(payment.id, loaded?.id)
        assertEquals(null, paymentRepository.findByIdAndUserIdAndPaymentAggregatorId(payment.id, "other-user", "aggregator"))
    }

    @Test
    fun findsPaymentByIdempotencyKeyAndRejectsDuplicateKey() {
        val aggregator = paymentAggregatorRepository.saveAndFlush(
            PaymentAggregatorJpaEntity(id = "aggregator", description = "Test aggregator")
        )
        val payment = PaymentJpaEntity(
            id = UUID.randomUUID(),
            userId = "user-1",
            idempotencyKey = "payment-key",
            paymentAggregator = aggregator,
            externalId = "payment-idempotent-1",
            createdAt = 1_000
        )
        paymentRepository.saveAndFlush(payment)

        val found = paymentRepository.findByUserIdAndPaymentAggregatorIdAndIdempotencyKey(
            "user-1",
            "aggregator",
            "payment-key"
        )

        assertEquals(payment.id, found?.id)
        assertThrows(DataIntegrityViolationException::class.java) {
            paymentRepository.saveAndFlush(
                PaymentJpaEntity(
                    id = UUID.randomUUID(),
                    userId = "user-1",
                    idempotencyKey = "payment-key",
                    paymentAggregator = aggregator,
                    externalId = "payment-idempotent-2",
                    createdAt = 1_000
                )
            )
        }
    }
}
