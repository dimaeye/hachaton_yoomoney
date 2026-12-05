package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

enum class YooKassaOperation(val toolName: String) {
    CREATE_PAYMENT("create_payment"),
    GET_PAYMENT("get_payment"),
    CREATE_REFUND("create_refund"),
    GET_REFUND("get_refund")
}

data class YooKassaProviderAmount(
    val value: String,
    val currency: String
)

data class YooKassaPaymentResult(
    val id: String,
    val status: String,
    val amount: YooKassaProviderAmount,
    val confirmationUrl: String? = null,
    val paymentMethod: String? = null
)

data class YooKassaRefundResult(
    val id: String,
    val status: String,
    val amount: YooKassaProviderAmount,
    val paymentId: String? = null
)

data class YooKassaChatResponse(
    val ok: Boolean? = null,
    val operation: String? = null,
    val payment: YooKassaPaymentResult? = null,
    val refund: YooKassaRefundResult? = null,
    val error: String? = null
)

class YooKassaProviderException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

class YooKassaProtocolException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
