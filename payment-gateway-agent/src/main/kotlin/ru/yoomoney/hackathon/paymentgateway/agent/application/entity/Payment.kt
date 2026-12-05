package ru.yoomoney.hackathon.paymentgateway.agent.application.entity

import java.util.*

data class Payment(
    val id: UUID,
    val userId: String,
    val idempotencyKey: String,
    val paymentAggregatorId: String,
    val paymentMethod: String?, //	Метод оплаты
    val confirmationUrl: String?, //	Ссылка для подтверждения платежа
    val returnUrl: String?, // Ссылка для возврата пользователя after payment
    val externalId: String?, //	Внешний идентификатор платежа
    val status: PaymentStatus,
    val description: String?, //	Описание платежа
    val amount: Long,
    val currencyId: Int,
    val createdAt: Long,
    val updatedAt: Long?,
    val errorDetails: String?
)
