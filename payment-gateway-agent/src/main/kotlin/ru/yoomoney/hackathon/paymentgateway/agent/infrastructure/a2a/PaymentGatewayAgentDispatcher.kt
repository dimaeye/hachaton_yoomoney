package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a

import org.springframework.stereotype.Service
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreatePaymentCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreateRefundCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetPaymentStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetRefundStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.PaymentAggregatorService
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.AgentSkillIds
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.CreatePaymentRequest
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.CreateRefundRequest
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.GetPaymentStatusRequest
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.GetRefundStatusRequest
import tools.jackson.databind.ObjectMapper
import java.util.UUID

@Service
class PaymentGatewayAgentDispatcher(
    private val paymentAggregatorService: PaymentAggregatorService,
    private val objectMapper: ObjectMapper = AgentJsonMapper.mapper
) {

    fun dispatch(payload: Map<String, Any?>): Any {
        val skill = payload["skill"] as? String
            ?: throw IllegalArgumentException("skill must be a non-blank string")
        val params = payload - "skill"

        return when (skill) {
            AgentSkillIds.CREATE_PAYMENT -> {
                val request = objectMapper.convertValue(params, CreatePaymentRequest::class.java)
                paymentAggregatorService.createPayment(
                    CreatePaymentCommand(
                        userId = request.userId,
                        paymentAggregatorId = request.paymentAggregatorId,
                        idempotencyKey = request.idempotencyKey,
                        amount = request.amount,
                        description = request.description,
                        receipt = request.receipt
                    )
                )
            }

            AgentSkillIds.GET_PAYMENT_STATUS -> {
                val request = objectMapper.convertValue(params, GetPaymentStatusRequest::class.java)
                paymentAggregatorService.getPaymentStatus(
                    GetPaymentStatusQuery(
                        paymentId = parseUuid(request.paymentId, "paymentId"),
                        userId = request.userId,
                        paymentAggregatorId = request.paymentAggregatorId
                    )
                )
            }

            AgentSkillIds.CREATE_REFUND -> {
                val request = objectMapper.convertValue(params, CreateRefundRequest::class.java)
                paymentAggregatorService.createRefund(
                    CreateRefundCommand(
                        userId = request.userId,
                        paymentAggregatorId = request.paymentAggregatorId,
                        idempotencyKey = request.idempotencyKey,
                        paymentId = parseUuid(request.paymentId, "paymentId"),
                        amount = request.amount,
                        description = request.description,
                        receipt = request.receipt
                    )
                )
            }

            AgentSkillIds.GET_REFUND_STATUS -> {
                val request = objectMapper.convertValue(params, GetRefundStatusRequest::class.java)
                paymentAggregatorService.getRefundStatus(
                    GetRefundStatusQuery(
                        refundId = parseUuid(request.refundId, "refundId"),
                        userId = request.userId,
                        paymentAggregatorId = request.paymentAggregatorId
                    )
                )
            }

            else -> throw IllegalArgumentException("Unknown skill: $skill")
        }
    }

    fun toJsonValue(value: Any): Any =
        objectMapper.convertValue(value, Map::class.java)
            .entries
            .filter { it.value != null }
            .associate { it.key.toString() to it.value }

    private fun parseUuid(value: String, field: String): UUID {
        require(value.isNotBlank()) { "$field must not be blank" }
        return try {
            UUID.fromString(value)
        } catch (exception: IllegalArgumentException) {
            throw IllegalArgumentException("$field must be a valid UUID", exception)
        }
    }
}
