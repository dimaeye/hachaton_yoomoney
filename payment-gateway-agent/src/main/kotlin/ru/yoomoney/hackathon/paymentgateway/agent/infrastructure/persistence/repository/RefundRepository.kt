package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.RefundJpaEntity
import java.util.UUID

@Repository
interface RefundRepository : JpaRepository<RefundJpaEntity, UUID> {
    fun findByPaymentId(paymentId: UUID): List<RefundJpaEntity>

    fun findByIdAndUserIdAndPaymentAggregatorId(
        id: UUID,
        userId: String,
        paymentAggregatorId: String
    ): RefundJpaEntity?

    fun findByUserIdAndPaymentAggregatorIdAndIdempotencyKey(
        userId: String,
        paymentAggregatorId: String,
        idempotencyKey: String
    ): RefundJpaEntity?
}
