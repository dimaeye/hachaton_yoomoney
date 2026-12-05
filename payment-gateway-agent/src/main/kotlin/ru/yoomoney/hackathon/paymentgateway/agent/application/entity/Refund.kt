package ru.yoomoney.hackathon.paymentgateway.agent.application.entity

import java.util.UUID

data class Refund(
    val id: UUID,
    val userId: String,
    val idempotencyKey: String,
    val paymentAggregatorId: String,
    val paymentId: UUID,
    val externalId: String?,
    val status: RefundStatus,
    val amount: Long,
    val reason: String?,
    val createdAt: Long,
    val updatedAt: Long?,
    val errorDetails: String?
)
