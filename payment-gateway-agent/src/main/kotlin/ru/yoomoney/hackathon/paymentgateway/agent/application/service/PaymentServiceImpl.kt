package ru.yoomoney.hackathon.paymentgateway.agent.application.service

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.PaymentStorage
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.RefundStorage
import java.util.NoSuchElementException
import java.util.UUID

@Service
@Transactional(readOnly = true)
class PaymentServiceImpl(
    private val paymentStorage: PaymentStorage,
    private val refundStorage: RefundStorage
) : PaymentService {

    @Transactional
    override fun createPayment(payment: Payment): Payment = paymentStorage.save(payment)

    override fun getPayment(id: UUID): Payment =
        paymentStorage.findById(id)
            ?: throw NoSuchElementException("Payment with id $id not found")

    override fun getPayment(id: UUID, userId: String, paymentAggregatorId: String): Payment =
        paymentStorage.findByIdAndOwner(id, userId, paymentAggregatorId)
            ?: throw NoSuchElementException("Payment with id $id not found")

    override fun findPaymentByIdempotencyKey(
        userId: String,
        paymentAggregatorId: String,
        idempotencyKey: String
    ): Payment? = paymentStorage.findByIdempotencyKey(userId, paymentAggregatorId, idempotencyKey)

    @Transactional
    override fun updatePaymentStatus(
        id: UUID,
        status: PaymentStatus,
        errorDetails: String?
    ): Payment {
        requirePaymentExists(id)
        return paymentStorage.updateStatus(
            id = id,
            status = status,
            errorDetails = errorDetails,
            updatedAt = System.currentTimeMillis()
        )
    }

    @Transactional
    override fun updatePaymentResult(
        id: UUID,
        userId: String,
        paymentAggregatorId: String,
        externalId: String?,
        status: PaymentStatus,
        paymentMethod: String?,
        confirmationUrl: String?,
        errorDetails: String?
    ): Payment = paymentStorage.updateProviderResult(
        id = id,
        userId = userId,
        paymentAggregatorId = paymentAggregatorId,
        externalId = externalId,
        status = status,
        paymentMethod = paymentMethod,
        confirmationUrl = confirmationUrl,
        errorDetails = errorDetails,
        updatedAt = System.currentTimeMillis()
    )

    @Transactional
    override fun createRefund(refund: Refund): Refund {
        requirePaymentExists(refund.paymentId, refund.userId, refund.paymentAggregatorId)
        return refundStorage.save(refund)
    }

    override fun getRefund(id: UUID): Refund =
        refundStorage.findById(id)
            ?: throw NoSuchElementException("Refund with id $id not found")

    override fun getRefund(id: UUID, userId: String, paymentAggregatorId: String): Refund =
        refundStorage.findByIdAndOwner(id, userId, paymentAggregatorId)
            ?: throw NoSuchElementException("Refund with id $id not found")

    override fun findRefundByIdempotencyKey(
        userId: String,
        paymentAggregatorId: String,
        idempotencyKey: String
    ): Refund? = refundStorage.findByIdempotencyKey(userId, paymentAggregatorId, idempotencyKey)

    override fun getRefundsByPayment(paymentId: UUID): List<Refund> =
        refundStorage.findByPaymentId(paymentId)

    @Transactional
    override fun updateRefundStatus(
        id: UUID,
        status: RefundStatus,
        errorDetails: String?
    ): Refund {
        refundStorage.findById(id)
            ?: throw NoSuchElementException("Refund with id $id not found")
        return refundStorage.updateStatus(
            id = id,
            status = status,
            errorDetails = errorDetails,
            updatedAt = System.currentTimeMillis()
        )
    }

    @Transactional
    override fun updateRefundResult(
        id: UUID,
        userId: String,
        paymentAggregatorId: String,
        externalId: String?,
        status: RefundStatus,
        errorDetails: String?
    ): Refund = refundStorage.updateProviderResult(
        id = id,
        userId = userId,
        paymentAggregatorId = paymentAggregatorId,
        externalId = externalId,
        status = status,
        errorDetails = errorDetails,
        updatedAt = System.currentTimeMillis()
    )

    private fun requirePaymentExists(id: UUID) {
        paymentStorage.findById(id)
            ?: throw NoSuchElementException("Payment with id $id not found")
    }

    private fun requirePaymentExists(id: UUID, userId: String, paymentAggregatorId: String) {
        paymentStorage.findByIdAndOwner(id, userId, paymentAggregatorId)
            ?: throw NoSuchElementException("Payment with id $id not found")
    }
}
