package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus

class YooKassaStatusMapper {
    fun toPaymentStatus(providerStatus: String?): PaymentStatus = when (providerStatus) {
        "pending", "waiting_for_capture" -> PaymentStatus.PENDING
        "succeeded" -> PaymentStatus.SUCCEEDED
        "canceled" -> PaymentStatus.FAILED
        else -> throw unknownStatus("payment", providerStatus)
    }

    fun toRefundStatus(providerStatus: String?): RefundStatus = when (providerStatus) {
        "pending" -> RefundStatus.PENDING
        "succeeded" -> RefundStatus.SUCCEEDED
        "canceled" -> RefundStatus.FAILED
        else -> throw unknownStatus("refund", providerStatus)
    }

    private fun unknownStatus(entity: String, providerStatus: String?) =
        YooKassaProtocolException("Unsupported YooKassa $entity status: ${providerStatus ?: "missing"}")
}
