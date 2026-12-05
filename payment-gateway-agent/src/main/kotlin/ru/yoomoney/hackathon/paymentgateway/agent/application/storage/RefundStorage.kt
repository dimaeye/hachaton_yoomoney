package ru.yoomoney.hackathon.paymentgateway.agent.application.storage

import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import java.util.UUID

interface RefundStorage {
    fun save(refund: Refund): Refund

    fun findById(id: UUID): Refund?

    fun findByIdAndOwner(id: UUID, userId: String, paymentAggregatorId: String): Refund?

    fun findByIdempotencyKey(userId: String, paymentAggregatorId: String, idempotencyKey: String): Refund?

    fun findByPaymentId(paymentId: UUID): List<Refund>

    fun updateStatus(
        id: UUID,
        status: RefundStatus,
        errorDetails: String?,
        updatedAt: Long
    ): Refund

    fun updateProviderResult(
        id: UUID,
        userId: String,
        paymentAggregatorId: String,
        externalId: String?,
        status: RefundStatus,
        errorDetails: String?,
        updatedAt: Long
    ): Refund
}
