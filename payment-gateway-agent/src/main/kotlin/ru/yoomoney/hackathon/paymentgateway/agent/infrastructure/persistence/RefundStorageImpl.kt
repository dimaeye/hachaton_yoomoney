package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence

import org.springframework.stereotype.Component
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.RefundStorage
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentAggregatorJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.RefundJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentAggregatorRepository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.RefundRepository
import java.util.NoSuchElementException
import java.util.UUID

@Component
class RefundStorageImpl(
    private val refundRepository: RefundRepository,
    private val paymentAggregatorRepository: PaymentAggregatorRepository
) : RefundStorage {

    override fun save(refund: Refund): Refund =
        refundRepository.saveAndFlush(
            refund.toJpaEntity(resolveAggregator(refund.paymentAggregatorId))
        ).toDomain()

    override fun findById(id: UUID): Refund? =
        refundRepository.findById(id).orElse(null)?.toDomain()

    override fun findByIdAndOwner(id: UUID, userId: String, paymentAggregatorId: String): Refund? =
        refundRepository.findByIdAndUserIdAndPaymentAggregatorId(id, userId, paymentAggregatorId)?.toDomain()

    override fun findByIdempotencyKey(
        userId: String,
        paymentAggregatorId: String,
        idempotencyKey: String
    ): Refund? = refundRepository.findByUserIdAndPaymentAggregatorIdAndIdempotencyKey(
        userId,
        paymentAggregatorId,
        idempotencyKey
    )?.toDomain()

    override fun findByPaymentId(paymentId: UUID): List<Refund> =
        refundRepository.findByPaymentId(paymentId).map { it.toDomain() }

    override fun updateStatus(
        id: UUID,
        status: RefundStatus,
        errorDetails: String?,
        updatedAt: Long
    ): Refund {
        val refund = refundRepository.findById(id).orElse(null)
            ?: throw NoSuchElementException("Refund with id $id not found")

        refund.status = status
        refund.errorDetails = errorDetails
        refund.updatedAt = updatedAt
        return refundRepository.save(refund).toDomain()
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
        val refund = refundRepository.findByIdAndUserIdAndPaymentAggregatorId(
            id,
            userId,
            paymentAggregatorId
        ) ?: throw NoSuchElementException("Refund with id $id not found")

        refund.externalId = externalId
        refund.status = status
        refund.errorDetails = errorDetails
        refund.updatedAt = updatedAt
        return refundRepository.save(refund).toDomain()
    }

    private fun resolveAggregator(id: String): PaymentAggregatorJpaEntity =
        paymentAggregatorRepository.findById(id)
            .orElseGet {
                paymentAggregatorRepository.save(PaymentAggregatorJpaEntity(id = id))
            }
}

private fun RefundJpaEntity.toDomain() = Refund(
    id = id,
    userId = userId,
    idempotencyKey = idempotencyKey,
    paymentAggregatorId = paymentAggregator.id,
    paymentId = paymentId,
    externalId = externalId,
    status = status,
    amount = amount,
    reason = reason,
    createdAt = createdAt,
    updatedAt = updatedAt,
    errorDetails = errorDetails
)

private fun Refund.toJpaEntity(paymentAggregator: PaymentAggregatorJpaEntity) = RefundJpaEntity(
    id = id,
    userId = userId,
    idempotencyKey = idempotencyKey,
    paymentAggregator = paymentAggregator,
    paymentId = paymentId,
    externalId = externalId,
    status = status,
    amount = amount,
    reason = reason,
    createdAt = createdAt,
    updatedAt = updatedAt,
    errorDetails = errorDetails
)
