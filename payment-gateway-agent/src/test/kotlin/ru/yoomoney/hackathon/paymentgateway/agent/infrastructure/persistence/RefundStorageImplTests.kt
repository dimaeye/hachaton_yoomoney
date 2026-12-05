package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.context.annotation.Import
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentAggregatorRepository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.RefundRepository
import java.util.UUID

@DataJpaTest
@Import(RefundStorageImpl::class)
class RefundStorageImplTests {

    @Autowired
    lateinit var refundStorage: RefundStorageImpl

    @Autowired
    lateinit var paymentAggregatorRepository: PaymentAggregatorRepository

    @Autowired
    lateinit var refundRepository: RefundRepository

    @Test
    fun savesAndLoadsRefund() {
        val refund = refund()

        refundStorage.save(refund)

        val loaded = refundStorage.findById(refund.id) ?: error("Refund was not found")

        assertEquals(refund.id, loaded.id)
        assertEquals(refund.userId, loaded.userId)
        assertEquals(refund.idempotencyKey, loaded.idempotencyKey)
        assertEquals(refund.paymentId, loaded.paymentId)
        assertEquals(refund.externalId, loaded.externalId)
        assertEquals(
            "aggregator",
            paymentAggregatorRepository.findById(loaded.paymentAggregatorId).orElseThrow().id
        )
    }

    @Test
    fun allowsMultipleInitializedRefundsWithoutExternalIds() {
        val first = refundStorage.save(refund(idempotencyKey = "first"))
        val second = refundStorage.save(refund(idempotencyKey = "second"))

        assertEquals(RefundStatus.INIT, refundStorage.findById(first.id)!!.status)
        assertEquals(RefundStatus.INIT, refundStorage.findById(second.id)!!.status)
        assertEquals(2, refundRepository.count())
    }

    @Test
    fun updatesProviderResultOnTheSameOwnedRefund() {
        val refund = refundStorage.save(refund())

        val updated = refundStorage.updateProviderResult(
            id = refund.id,
            userId = refund.userId,
            paymentAggregatorId = refund.paymentAggregatorId,
            externalId = "provider-refund",
            status = RefundStatus.SUCCEEDED,
            errorDetails = null,
            updatedAt = 2_000
        )

        assertEquals(refund.id, updated.id)
        assertEquals("provider-refund", updated.externalId)
        assertEquals(RefundStatus.SUCCEEDED, updated.status)
        assertEquals(2_000, updated.updatedAt)
        assertEquals(1, refundRepository.count())
    }

    @Test
    fun rejectsProviderResultUpdateForAnotherOwner() {
        val refund = refundStorage.save(refund())

        assertThrows(NoSuchElementException::class.java) {
            refundStorage.updateProviderResult(
                id = refund.id,
                userId = "other-user",
                paymentAggregatorId = refund.paymentAggregatorId,
                externalId = "provider-refund",
                status = RefundStatus.SUCCEEDED,
                errorDetails = null,
                updatedAt = 2_000
            )
        }
    }

    @Test
    fun findsRefundsByPaymentId() {
        val paymentId = UUID.randomUUID()
        val first = refundStorage.save(refund(paymentId = paymentId))
        val second = refundStorage.save(refund(paymentId = paymentId))
        refundStorage.save(refund(paymentId = UUID.randomUUID()))

        val loaded = refundStorage.findByPaymentId(paymentId)

        assertEquals(setOf(first.id, second.id), loaded.map { it.id }.toSet())
    }

    @Test
    fun updatesRefundStatus() {
        val refund = refundStorage.save(refund())

        val updated = refundStorage.updateStatus(
            id = refund.id,
            status = RefundStatus.SUCCEEDED,
            errorDetails = null,
            updatedAt = 2_000
        )

        assertEquals(RefundStatus.SUCCEEDED, updated.status)
        assertEquals(2_000, updated.updatedAt)
    }

    @Test
    fun rejectsStatusUpdateForUnknownRefund() {
        val exception = assertThrows(NoSuchElementException::class.java) {
            refundStorage.updateStatus(
                id = UUID.randomUUID(),
                status = RefundStatus.FAILED,
                errorDetails = "missing",
                updatedAt = 2_000
            )
        }

        assertTrue(exception.message!!.contains("not found"))
    }

    private fun refund(
        paymentId: UUID = UUID.randomUUID(),
        idempotencyKey: String = "refund-${UUID.randomUUID()}"
    ) = Refund(
        id = UUID.randomUUID(),
        userId = "user-1",
        idempotencyKey = idempotencyKey,
        paymentAggregatorId = "aggregator",
        paymentId = paymentId,
        externalId = null,
        status = RefundStatus.INIT,
        amount = 500,
        reason = "Customer request",
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )
}
