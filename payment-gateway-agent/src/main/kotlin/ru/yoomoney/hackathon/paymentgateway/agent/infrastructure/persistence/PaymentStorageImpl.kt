package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence

import org.springframework.stereotype.Component
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.storage.PaymentStorage
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentAggregatorJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.jpa.PaymentJpaEntity
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentAggregatorRepository
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.persistence.repository.PaymentRepository
import java.util.NoSuchElementException
import java.util.UUID

@Component
class PaymentStorageImpl(
    private val paymentRepository: PaymentRepository,
    private val paymentAggregatorRepository: PaymentAggregatorRepository
) : PaymentStorage {

    override fun save(payment: Payment): Payment =
        paymentRepository.saveAndFlush(
            payment.toJpaEntity(resolveAggregator(payment.paymentAggregatorId))
        ).toDomain()

    override fun findById(id: UUID): Payment? =
        paymentRepository.findById(id).orElse(null)?.toDomain()

    override fun findByIdAndOwner(id: UUID, userId: String, paymentAggregatorId: String): Payment? =
        paymentRepository.findByIdAndUserIdAndPaymentAggregatorId(id, userId, paymentAggregatorId)?.toDomain()

    override fun findByIdempotencyKey(
        userId: String,
        paymentAggregatorId: String,
        idempotencyKey: String
    ): Payment? = paymentRepository.findByUserIdAndPaymentAggregatorIdAndIdempotencyKey(
        userId,
        paymentAggregatorId,
        idempotencyKey
    )?.toDomain()

    override fun updateStatus(
        id: UUID,
        status: PaymentStatus,
        errorDetails: String?,
        updatedAt: Long
    ): Payment {
        val payment = paymentRepository.findById(id).orElse(null)
            ?: throw NoSuchElementException("Payment with id $id not found")

        payment.status = status
        payment.errorDetails = errorDetails
        payment.updatedAt = updatedAt
        return paymentRepository.save(payment).toDomain()
    }

    override fun updateProviderResult(
        id: UUID,
        userId: String,
        paymentAggregatorId: String,
        externalId: String?,
        status: PaymentStatus,
        paymentMethod: String?,
        confirmationUrl: String?,
        errorDetails: String?,
        updatedAt: Long
    ): Payment {
        val payment = paymentRepository.findByIdAndUserIdAndPaymentAggregatorId(
            id,
            userId,
            paymentAggregatorId
        ) ?: throw NoSuchElementException("Payment with id $id not found")

        payment.externalId = externalId
        payment.status = status
        payment.paymentMethod = paymentMethod ?: payment.paymentMethod
        payment.confirmationUrl = confirmationUrl ?: payment.confirmationUrl
        payment.errorDetails = errorDetails
        payment.updatedAt = updatedAt
        return paymentRepository.save(payment).toDomain()
    }

    private fun resolveAggregator(id: String): PaymentAggregatorJpaEntity =
        paymentAggregatorRepository.findById(id)
            .orElseGet {
                paymentAggregatorRepository.save(PaymentAggregatorJpaEntity(id = id))
            }
}

private fun PaymentJpaEntity.toDomain() = Payment(
    id = id,
    userId = userId,
    idempotencyKey = idempotencyKey,
    paymentAggregatorId = paymentAggregator.id,
    paymentMethod = paymentMethod,
    confirmationUrl = confirmationUrl,
    returnUrl = returnUrl,
    externalId = externalId,
    status = status,
    description = description,
    amount = amount,
    currencyId = currencyId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    errorDetails = errorDetails
)

private fun Payment.toJpaEntity(paymentAggregator: PaymentAggregatorJpaEntity) = PaymentJpaEntity(
    id = id,
    userId = userId,
    idempotencyKey = idempotencyKey,
    paymentAggregator = paymentAggregator,
    paymentMethod = paymentMethod,
    confirmationUrl = confirmationUrl,
    returnUrl = returnUrl,
    externalId = externalId,
    status = status,
    description = description,
    amount = amount,
    currencyId = currencyId,
    createdAt = createdAt,
    updatedAt = updatedAt,
    errorDetails = errorDetails
)
