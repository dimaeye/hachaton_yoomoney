package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

import org.springframework.ai.chat.client.ChatClient
import org.springframework.core.env.Environment
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreatePaymentCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreateRefundCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetPaymentStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetRefundStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.IdempotencyConflictException
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.PaymentAggregatorService
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.PaymentService
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.AggregatorProperties
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.PaymentGatewayProperties
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.YooKassaMcpProperties
import java.util.UUID

@Service
class YooKassaPaymentAggregator(
    private val paymentGatewayChatClient: ChatClient,
    private val paymentService: PaymentService,
    private val properties: PaymentGatewayProperties,
    yooKassaMcpProperties: YooKassaMcpProperties,
    environment: Environment
) : PaymentAggregatorService {
    override val paymentAggregatorId: String = "YOOKASSA"

    private val amountConverter = YooKassaAmountConverter()
    private val statusMapper = YooKassaStatusMapper()
    private val promptBuilder = YooKassaPromptBuilder()
    private val responseParser = YooKassaChatResponseParser()
    private val errorSanitizer = YooKassaErrorSanitizer(
        listOfNotNull(
            yooKassaMcpProperties.token.takeIf { it.isNotBlank() },
            environment.getProperty("spring.ai.deepseek.api-key"),
            environment.getProperty("MY_DEEPSEEK_API_KEY")
        )
    )

    override fun createPayment(command: CreatePaymentCommand): Payment {
        validateCreatePayment(command)
        val aggregator = resolveAggregator(command.paymentAggregatorId)

        paymentService.findPaymentByIdempotencyKey(
            command.userId,
            command.paymentAggregatorId,
            command.idempotencyKey
        )?.let { existing ->
            return existing.requireSamePaymentPayload(command)
        }

        val payment = Payment(
            id = UUID.randomUUID(),
            userId = command.userId,
            idempotencyKey = command.idempotencyKey,
            paymentAggregatorId = command.paymentAggregatorId,
            paymentMethod = aggregator.paymentMethod.ifBlank { null },
            confirmationUrl = null,
            returnUrl = aggregator.returnUrl.ifBlank { null },
            externalId = null,
            status = PaymentStatus.INIT,
            description = command.description,
            amount = command.amount,
            currencyId = aggregator.currencyId,
            createdAt = System.currentTimeMillis(),
            updatedAt = null,
            errorDetails = null
        )

        return executePaymentCreation(savePaymentIdempotently(payment, command), command.receipt)
    }

    override fun getPaymentStatus(query: GetPaymentStatusQuery): Payment {
        validateStatusQuery(query.userId, query.paymentAggregatorId)
        resolveAggregator(query.paymentAggregatorId)
        val payment = paymentService.getPayment(
            query.paymentId,
            query.userId,
            query.paymentAggregatorId
        )
        if (payment.status != PaymentStatus.PENDING) {
            return payment
        }

        val externalId = payment.externalId
            ?: throw YooKassaProtocolException("Pending payment has no provider id")
        return try {
            val response = callChatClient(YooKassaOperation.GET_PAYMENT, promptBuilder.getPayment(payment))
            val providerPayment = response.payment
                ?: throw YooKassaProtocolException("ChatClient response is missing payment")
            if (providerPayment.id != externalId) {
                throw YooKassaProtocolException("Provider payment id does not match the stored payment")
            }
            if (!amountConverter.matches(providerPayment.amount, payment.amount, payment.currencyId)) {
                throw YooKassaProtocolException("Provider payment amount does not match the stored payment")
            }
            val status = statusMapper.toPaymentStatus(providerPayment.status)
            paymentService.updatePaymentResult(
                id = payment.id,
                userId = payment.userId,
                paymentAggregatorId = payment.paymentAggregatorId,
                externalId = providerPayment.id,
                status = status,
                paymentMethod = providerPayment.paymentMethod,
                confirmationUrl = providerPayment.confirmationUrl,
                errorDetails = null
            )
        } catch (exception: Exception) {
            throw providerFailure(exception, "Payment status refresh failed")
        }
    }

    override fun createRefund(command: CreateRefundCommand): Refund {
        validateCreateRefund(command)
        resolveAggregator(command.paymentAggregatorId)

        paymentService.findRefundByIdempotencyKey(
            command.userId,
            command.paymentAggregatorId,
            command.idempotencyKey
        )?.let { existing ->
            return existing.requireSameRefundPayload(command)
        }

        val payment = paymentService.getPayment(
            command.paymentId,
            command.userId,
            command.paymentAggregatorId
        )
        val refund = Refund(
            id = UUID.randomUUID(),
            userId = command.userId,
            idempotencyKey = command.idempotencyKey,
            paymentAggregatorId = command.paymentAggregatorId,
            paymentId = command.paymentId,
            externalId = null,
            status = RefundStatus.INIT,
            amount = command.amount,
            reason = command.description,
            createdAt = System.currentTimeMillis(),
            updatedAt = null,
            errorDetails = null
        )

        val stored = saveRefundIdempotently(refund, command)
        val providerPaymentId = payment.externalId
            ?: return failRefund(stored, "Payment has no provider id and cannot be refunded")
        return executeRefundCreation(stored, payment, providerPaymentId, command.receipt)
    }

    override fun getRefundStatus(query: GetRefundStatusQuery): Refund {
        validateStatusQuery(query.userId, query.paymentAggregatorId)
        resolveAggregator(query.paymentAggregatorId)
        val refund = paymentService.getRefund(
            query.refundId,
            query.userId,
            query.paymentAggregatorId
        )
        if (refund.status != RefundStatus.PENDING) {
            return refund
        }

        val externalId = refund.externalId
            ?: throw YooKassaProtocolException("Pending refund has no provider id")
        return try {
            val response = callChatClient(YooKassaOperation.GET_REFUND, promptBuilder.getRefund(refund))
            val providerRefund = response.refund
                ?: throw YooKassaProtocolException("ChatClient response is missing refund")
            if (providerRefund.id != externalId) {
                throw YooKassaProtocolException("Provider refund id does not match the stored refund")
            }
            val payment = paymentService.getPayment(
                refund.paymentId,
                refund.userId,
                refund.paymentAggregatorId
            )
            if (!amountConverter.matches(providerRefund.amount, refund.amount, payment.currencyId)) {
                throw YooKassaProtocolException("Provider refund amount does not match the stored refund")
            }
            val status = statusMapper.toRefundStatus(providerRefund.status)
            paymentService.updateRefundResult(
                id = refund.id,
                userId = refund.userId,
                paymentAggregatorId = refund.paymentAggregatorId,
                externalId = providerRefund.id,
                status = status,
                errorDetails = null
            )
        } catch (exception: Exception) {
            throw providerFailure(exception, "Refund status refresh failed")
        }
    }

    private fun executePaymentCreation(payment: Payment, receipt: Map<String, Any?>?): Payment {
        val amount = amountConverter.toProviderAmount(payment.amount, payment.currencyId)
        return try {
            val response = callChatClient(
                YooKassaOperation.CREATE_PAYMENT,
                promptBuilder.createPayment(payment, amount, receipt)
            )
            val providerPayment = response.payment
                ?: throw YooKassaProtocolException("ChatClient response is missing payment")
            if (!amountConverter.matches(providerPayment.amount, payment.amount, payment.currencyId)) {
                throw YooKassaProtocolException("Provider payment amount does not match the requested payment")
            }
            val status = statusMapper.toPaymentStatus(providerPayment.status)
            paymentService.updatePaymentResult(
                id = payment.id,
                userId = payment.userId,
                paymentAggregatorId = payment.paymentAggregatorId,
                externalId = providerPayment.id,
                status = status,
                paymentMethod = providerPayment.paymentMethod,
                confirmationUrl = providerPayment.confirmationUrl,
                errorDetails = null
            )
        } catch (exception: Exception) {
            paymentService.updatePaymentResult(
                id = payment.id,
                userId = payment.userId,
                paymentAggregatorId = payment.paymentAggregatorId,
                externalId = payment.externalId,
                status = PaymentStatus.FAILED,
                paymentMethod = payment.paymentMethod,
                confirmationUrl = payment.confirmationUrl,
                errorDetails = errorSanitizer.sanitize(exception)
            )
        }
    }

    private fun executeRefundCreation(
        refund: Refund,
        payment: Payment,
        providerPaymentId: String,
        receipt: Map<String, Any?>?
    ): Refund {
        val amount = amountConverter.toProviderAmount(refund.amount, payment.currencyId)
        return try {
            val response = callChatClient(
                YooKassaOperation.CREATE_REFUND,
                promptBuilder.createRefund(refund, payment, amount, receipt)
            )
            val providerRefund = response.refund
                ?: throw YooKassaProtocolException("ChatClient response is missing refund")
            if (providerRefund.paymentId != providerPaymentId) {
                throw YooKassaProtocolException("Provider refund payment id does not match the stored payment")
            }
            if (!amountConverter.matches(providerRefund.amount, refund.amount, payment.currencyId)) {
                throw YooKassaProtocolException("Provider refund amount does not match the requested refund")
            }
            val status = statusMapper.toRefundStatus(providerRefund.status)
            paymentService.updateRefundResult(
                id = refund.id,
                userId = refund.userId,
                paymentAggregatorId = refund.paymentAggregatorId,
                externalId = providerRefund.id,
                status = status,
                errorDetails = null
            )
        } catch (exception: Exception) {
            failRefund(refund, errorSanitizer.sanitize(exception))
        }
    }

    private fun failRefund(refund: Refund, safeError: String): Refund =
        paymentService.updateRefundResult(
            id = refund.id,
            userId = refund.userId,
            paymentAggregatorId = refund.paymentAggregatorId,
            externalId = refund.externalId,
            status = RefundStatus.FAILED,
            errorDetails = errorSanitizer.sanitize(safeError)
        )

    private fun callChatClient(operation: YooKassaOperation, prompt: String): YooKassaChatResponse {
        val content = try {
            paymentGatewayChatClient.prompt()
                .user(prompt)
                .call()
                .content()
        } catch (exception: Exception) {
            throw YooKassaProviderException(
                "ChatClient call failed: ${errorSanitizer.sanitize(exception)}",
                exception
            )
        }

        return try {
            responseParser.parse(content, operation)
        } catch (exception: Exception) {
            throw YooKassaProviderException(errorSanitizer.sanitize(exception), exception)
        }
    }

    private fun providerFailure(exception: Exception, prefix: String): YooKassaProviderException =
        if (exception is YooKassaProviderException) {
            YooKassaProviderException(exception.message ?: prefix, exception)
        } else {
            YooKassaProviderException("$prefix: ${errorSanitizer.sanitize(exception)}", exception)
        }

    private fun savePaymentIdempotently(payment: Payment, command: CreatePaymentCommand): Payment =
        try {
            paymentService.createPayment(payment)
        } catch (exception: DataIntegrityViolationException) {
            paymentService.findPaymentByIdempotencyKey(
                command.userId,
                command.paymentAggregatorId,
                command.idempotencyKey
            )?.requireSamePaymentPayload(command) ?: throw exception
        }

    private fun saveRefundIdempotently(refund: Refund, command: CreateRefundCommand): Refund =
        try {
            paymentService.createRefund(refund)
        } catch (exception: DataIntegrityViolationException) {
            paymentService.findRefundByIdempotencyKey(
                command.userId,
                command.paymentAggregatorId,
                command.idempotencyKey
            )?.requireSameRefundPayload(command) ?: throw exception
        }

    private fun Payment.requireSamePaymentPayload(command: CreatePaymentCommand): Payment {
        if (amount != command.amount || description != command.description) {
            throw IdempotencyConflictException(
                "Payment idempotency key was reused with a different payload"
            )
        }
        return this
    }

    private fun Refund.requireSameRefundPayload(command: CreateRefundCommand): Refund {
        if (paymentId != command.paymentId || amount != command.amount || reason != command.description) {
            throw IdempotencyConflictException(
                "Refund idempotency key was reused with a different payload"
            )
        }
        return this
    }

    private fun validateCreatePayment(command: CreatePaymentCommand) {
        require(command.userId.isNotBlank()) { "userId must not be blank" }
        require(command.paymentAggregatorId.isNotBlank()) { "paymentAggregatorId must not be blank" }
        require(command.idempotencyKey.isNotBlank()) { "idempotencyKey must not be blank" }
        require(command.amount > 0) { "amount must be positive" }
        require(command.description.isNotBlank()) { "description must not be blank" }
        require(command.description.length <= 128) { "description must contain at most 128 characters" }
        validateReceipt(command.receipt)
    }

    private fun validateCreateRefund(command: CreateRefundCommand) {
        require(command.userId.isNotBlank()) { "userId must not be blank" }
        require(command.paymentAggregatorId.isNotBlank()) { "paymentAggregatorId must not be blank" }
        require(command.idempotencyKey.isNotBlank()) { "idempotencyKey must not be blank" }
        require(command.amount > 0) { "amount must be positive" }
        require(command.description.isNotBlank()) { "description must not be blank" }
        require(command.description.length <= 250) { "description must contain at most 250 characters" }
        validateReceipt(command.receipt)
    }

    private fun validateReceipt(receipt: Map<String, Any?>?) {
        if (receipt == null) {
            return
        }
        require(receipt.isNotEmpty()) { "receipt must not be empty" }
        val customer = receipt["customer"] as? Map<*, *>
            ?: throw IllegalArgumentException("receipt.customer must be an object")
        require(
            listOf(customer["email"], customer["phone"]).any { it is String && it.isNotBlank() }
        ) { "receipt.customer must contain email or phone" }
        val items = receipt["items"] as? List<*>
            ?: throw IllegalArgumentException("receipt.items must be an array")
        require(items.isNotEmpty()) { "receipt.items must contain at least one item" }
    }

    private fun validateStatusQuery(userId: String, paymentAggregatorId: String) {
        require(userId.isNotBlank()) { "userId must not be blank" }
        require(paymentAggregatorId.isNotBlank()) { "paymentAggregatorId must not be blank" }
    }

    private fun resolveAggregator(paymentAggregatorId: String): AggregatorProperties {
        require(paymentAggregatorId == this.paymentAggregatorId) {
            "Unsupported payment aggregator: $paymentAggregatorId"
        }
        return properties.aggregators[paymentAggregatorId]
            ?: throw IllegalArgumentException("Payment aggregator is not configured: $paymentAggregatorId")
    }
}
