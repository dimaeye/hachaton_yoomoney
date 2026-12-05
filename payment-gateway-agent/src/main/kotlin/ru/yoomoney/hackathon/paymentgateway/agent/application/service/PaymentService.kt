package ru.yoomoney.hackathon.paymentgateway.agent.application.service

import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import java.util.UUID

interface PaymentService {
    fun createPayment(payment: Payment): Payment

    fun getPayment(id: UUID): Payment

    fun getPayment(id: UUID, userId: String, paymentAggregatorId: String): Payment

    fun findPaymentByIdempotencyKey(userId: String, paymentAggregatorId: String, idempotencyKey: String): Payment?

    fun updatePaymentStatus(
        id: UUID,
        status: PaymentStatus,
        errorDetails: String?
    ): Payment

    fun updatePaymentResult(
        id: UUID,
        userId: String,
        paymentAggregatorId: String,
        externalId: String?,
        status: PaymentStatus,
        paymentMethod: String?,
        confirmationUrl: String?,
        errorDetails: String?
    ): Payment

    fun createRefund(refund: Refund): Refund

    fun getRefund(id: UUID): Refund

    fun getRefund(id: UUID, userId: String, paymentAggregatorId: String): Refund

    fun findRefundByIdempotencyKey(userId: String, paymentAggregatorId: String, idempotencyKey: String): Refund?

    fun getRefundsByPayment(paymentId: UUID): List<Refund>

    fun updateRefundStatus(
        id: UUID,
        status: RefundStatus,
        errorDetails: String?
    ): Refund

    fun updateRefundResult(
        id: UUID,
        userId: String,
        paymentAggregatorId: String,
        externalId: String?,
        status: RefundStatus,
        errorDetails: String?
    ): Refund
}
