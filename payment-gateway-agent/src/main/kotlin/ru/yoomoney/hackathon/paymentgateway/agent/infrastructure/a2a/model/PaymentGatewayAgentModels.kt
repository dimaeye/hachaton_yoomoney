package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model

object AgentSkillIds {
    const val CREATE_PAYMENT = "create_payment"
    const val GET_PAYMENT_STATUS = "get_payment_status"
    const val CREATE_REFUND = "create_refund"
    const val GET_REFUND_STATUS = "get_refund_status"

    val ALL = listOf(CREATE_PAYMENT, GET_PAYMENT_STATUS, CREATE_REFUND, GET_REFUND_STATUS)
}

data class CreatePaymentRequest(
    val userId: String = "",
    val paymentAggregatorId: String = "",
    val idempotencyKey: String = "",
    val amount: Long = 0,
    val description: String = "",
    val receipt: Map<String, Any?>? = null
)

data class GetPaymentStatusRequest(
    val paymentId: String = "",
    val userId: String = "",
    val paymentAggregatorId: String = ""
)

data class CreateRefundRequest(
    val userId: String = "",
    val paymentAggregatorId: String = "",
    val idempotencyKey: String = "",
    val paymentId: String = "",
    val amount: Long = 0,
    val description: String = "",
    val receipt: Map<String, Any?>? = null
)

data class GetRefundStatusRequest(
    val refundId: String = "",
    val userId: String = "",
    val paymentAggregatorId: String = ""
)

data class AgentErrorResponse(
    val code: Int,
    val message: String,
    val details: Map<String, Any?> = emptyMap()
)
