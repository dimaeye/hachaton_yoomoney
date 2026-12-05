package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentJpaEntity
import java.util.UUID

@Repository
interface PaymentRepository : JpaRepository<PaymentJpaEntity, UUID> {
    fun findByIdAndUserIdAndPaymentAggregatorId(
        id: UUID,
        userId: String,
        paymentAggregatorId: String
    ): PaymentJpaEntity?

    fun findByUserIdAndPaymentAggregatorIdAndIdempotencyKey(
        userId: String,
        paymentAggregatorId: String,
        idempotencyKey: String
    ): PaymentJpaEntity?
}
