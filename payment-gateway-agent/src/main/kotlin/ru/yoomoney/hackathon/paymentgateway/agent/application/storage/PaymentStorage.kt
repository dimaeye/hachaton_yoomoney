package ru.yoomoney.hackathon.paymentgateway.agent.application.storage

import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import java.util.UUID

interface PaymentStorage {
    fun save(payment: Payment): Payment

    fun findById(id: UUID): Payment?

    fun findByIdAndOwner(id: UUID, userId: String, paymentAggregatorId: String): Payment?

    fun findByIdempotencyKey(userId: String, paymentAggregatorId: String, idempotencyKey: String): Payment?

    fun updateStatus(
        id: UUID,
        status: PaymentStatus,
        errorDetails: String?,
        updatedAt: Long
    ): Payment

    fun updateProviderResult(
        id: UUID,
        userId: String,
        paymentAggregatorId: String,
        externalId: String?,
        status: PaymentStatus,
        paymentMethod: String?,
        confirmationUrl: String?,
        errorDetails: String?,
        updatedAt: Long
    ): Payment
}
