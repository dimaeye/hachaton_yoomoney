package ru.yoomoney.hackathon.paymentgateway.agent.application.service

import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import java.util.*

interface PaymentAggregatorService {
    val paymentAggregatorId: String
    fun createPayment(command: CreatePaymentCommand): Payment

    fun getPaymentStatus(query: GetPaymentStatusQuery): Payment

    fun createRefund(command: CreateRefundCommand): Refund

    fun getRefundStatus(query: GetRefundStatusQuery): Refund
}

data class CreatePaymentCommand(
    val userId: String,
    val paymentAggregatorId: String,
    val idempotencyKey: String,
    val amount: Long,
    val description: String,
    val receipt: Map<String, Any?>? = null
)

data class GetPaymentStatusQuery(
    val paymentId: UUID,
    val userId: String,
    val paymentAggregatorId: String
)

data class CreateRefundCommand(
    val userId: String,
    val paymentAggregatorId: String,
    val idempotencyKey: String,
    val paymentId: UUID,
    val amount: Long,
    val description: String,
    val receipt: Map<String, Any?>? = null
)

data class GetRefundStatusQuery(
    val refundId: UUID,
    val userId: String,
    val paymentAggregatorId: String
)

class IdempotencyConflictException(message: String) : RuntimeException(message)
