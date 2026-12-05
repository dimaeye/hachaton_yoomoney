package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.dao.DataIntegrityViolationException
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentAggregatorJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.RefundJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentAggregatorRepository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.RefundRepository
import java.util.UUID

@DataJpaTest
class RefundRepositoryTests {

    @Autowired
    lateinit var refundRepository: RefundRepository

    @Autowired
    lateinit var paymentAggregatorRepository: PaymentAggregatorRepository

    @Test
    fun savesAndLoadsRefundWithAggregator() {
        val aggregator = aggregator()
        val refund = refund(aggregator = aggregator, externalId = "refund-1")

        refundRepository.saveAndFlush(refund)

        val loaded = refundRepository.findById(refund.id).orElseThrow()

        assertEquals(refund.id, loaded.id)
        assertEquals(refund.userId, loaded.userId)
        assertEquals(refund.idempotencyKey, loaded.idempotencyKey)
        assertEquals(refund.paymentId, loaded.paymentId)
        assertEquals(refund.externalId, loaded.externalId)
        assertEquals(refund.status, loaded.status)
        assertEquals("aggregator", loaded.paymentAggregator.id)
    }

    @Test
    fun defaultsNewRefundsToInitWithNullableExternalIdAndAllowsMultiple() {
        val aggregator = aggregator()
        val first = RefundJpaEntity(
            id = UUID.randomUUID(),
            userId = "user-1",
            idempotencyKey = "refund-key-1",
            paymentAggregator = aggregator,
            paymentId = UUID.randomUUID(),
            createdAt = 1_000
        )
        val second = RefundJpaEntity(
            id = UUID.randomUUID(),
            userId = "user-1",
            idempotencyKey = "refund-key-2",
            paymentAggregator = aggregator,
            paymentId = UUID.randomUUID(),
            createdAt = 1_000
        )

        refundRepository.saveAllAndFlush(listOf(first, second))

        assertEquals(RefundStatus.INIT, refundRepository.findById(first.id).orElseThrow().status)
        assertEquals(RefundStatus.INIT, refundRepository.findById(second.id).orElseThrow().status)
        assertEquals(null, first.externalId)
        assertEquals(null, second.externalId)
    }

    @Test
    fun findsRefundsByPaymentId() {
        val aggregator = aggregator()
        val paymentId = UUID.randomUUID()
        val matchingRefunds = listOf(
            refund(aggregator = aggregator, paymentId = paymentId, externalId = "refund-1"),
            refund(aggregator = aggregator, paymentId = paymentId, externalId = "refund-2")
        )
        val otherRefund = refund(
            aggregator = aggregator,
            paymentId = UUID.randomUUID(),
            externalId = "refund-3"
        )
        refundRepository.saveAllAndFlush(matchingRefunds + otherRefund)

        val loaded = refundRepository.findByPaymentId(paymentId)

        assertEquals(2, loaded.size)
        assertTrue(loaded.all { it.paymentId == paymentId })
    }

    @Test
    fun findsRefundByOwnerAndAggregator() {
        val aggregator = aggregator()
        val refund = refund(aggregator = aggregator, externalId = "refund-owner-1")
        refundRepository.saveAndFlush(refund)

        val loaded = refundRepository.findByIdAndUserIdAndPaymentAggregatorId(
            refund.id,
            refund.userId,
            refund.paymentAggregator.id
        )

        assertEquals(refund.id, loaded?.id)
        assertEquals(null, refundRepository.findByIdAndUserIdAndPaymentAggregatorId(refund.id, "other-user", "aggregator"))
    }

    @Test
    fun findsRefundByIdempotencyKeyAndRejectsDuplicateKey() {
        val aggregator = aggregator()
        val refund = refund(
            aggregator = aggregator,
            externalId = "refund-idempotent-1",
            idempotencyKey = "refund-key"
        )
        refundRepository.saveAndFlush(refund)

        val found = refundRepository.findByUserIdAndPaymentAggregatorIdAndIdempotencyKey(
            "user-1",
            "aggregator",
            "refund-key"
        )

        assertEquals(refund.id, found?.id)
        assertThrows(DataIntegrityViolationException::class.java) {
            refundRepository.saveAndFlush(
                refund(
                    aggregator = aggregator,
                    externalId = "refund-idempotent-2",
                    idempotencyKey = "refund-key"
                )
            )
        }
    }

    private fun aggregator() = paymentAggregatorRepository.saveAndFlush(
        PaymentAggregatorJpaEntity(id = "aggregator", description = "Test aggregator")
    )

    private fun refund(
        aggregator: PaymentAggregatorJpaEntity,
        paymentId: UUID = UUID.randomUUID(),
        externalId: String,
        idempotencyKey: String = "refund-${UUID.randomUUID()}"
    ) = RefundJpaEntity(
        id = UUID.randomUUID(),
        userId = "user-1",
        idempotencyKey = idempotencyKey,
        paymentAggregator = aggregator,
        paymentId = paymentId,
        externalId = externalId,
        status = RefundStatus.PENDING,
        amount = 500,
        reason = "Customer request",
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )
}
