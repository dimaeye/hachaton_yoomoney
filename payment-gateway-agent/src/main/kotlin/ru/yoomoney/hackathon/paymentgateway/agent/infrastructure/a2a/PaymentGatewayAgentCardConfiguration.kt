package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a

import org.a2aproject.sdk.spec.AgentCapabilities
import org.a2aproject.sdk.spec.AgentCard
import org.a2aproject.sdk.spec.AgentInterface
import org.a2aproject.sdk.spec.AgentSkill
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.AgentSkillIds
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.PaymentGatewayProperties

@Configuration
class PaymentGatewayAgentCardConfiguration {

    @Bean
    fun agentCard(properties: PaymentGatewayProperties): AgentCard {
        val agent = properties.agent
        val publicUrl = agent.publicUrl.ensureTrailingSlash()

        return AgentCard.builder()
            .name(agent.name)
            .description(agent.description)
            .version(agent.version)
            .url(publicUrl)
            .supportedInterfaces(listOf(AgentInterface("JSONRPC", publicUrl)))
            .capabilities(
                AgentCapabilities.builder()
                    .streaming(false)
                    .pushNotifications(false)
                    .build()
            )
            .defaultInputModes(JSON_MODES)
            .defaultOutputModes(JSON_MODES)
            .skills(agentSkills())
            .build()
    }

    private fun agentSkills(): List<AgentSkill> = listOf(
        skill(
            id = AgentSkillIds.CREATE_PAYMENT,
            name = "Create payment",
            description = "Create a payment through the model-assisted YooKassa MCP flow. Requires userId, paymentAggregatorId, idempotencyKey, positive amount and description. Optional receipt passes YooKassa customer, item, tax and payment data unchanged. Payment method, confirmation URL, return URL and currency are resolved from aggregator configuration. The gateway stores INIT before calling ChatClient and returns the same Payment as PENDING or FAILED after the provider result.",
            examples = listOf(
                """{"skill":"create_payment","userId":"user-1","paymentAggregatorId":"YOOKASSA","idempotencyKey":"payment-key-1","amount":1500,"description":"Order 42","receipt":{"customer":{"email":"customer@example.test"},"internet":true,"items":[{"amount":{"value":"15.00","currency":"RUB"},"description":"Order 42","measure":"piece","payment_mode":"full_prepayment","payment_subject":"service","quantity":1,"vat_code":1}],"tax_system_code":1}}"""
            )
        ),
        skill(
            id = AgentSkillIds.GET_PAYMENT_STATUS,
            name = "Get payment status",
            description = "Return the full Payment with its current status. Requires paymentId, userId and paymentAggregatorId. A PENDING payment is reconciled through the ChatClient and the YooKassa get_payment MCP tool; INIT and terminal statuses are returned from local storage without a model call. A user or aggregator mismatch is reported as not found.",
            examples = listOf(
                """{"skill":"get_payment_status","paymentId":"11111111-1111-1111-1111-111111111111","userId":"user-1","paymentAggregatorId":"YOOKASSA"}"""
            )
        ),
        skill(
            id = AgentSkillIds.CREATE_REFUND,
            name = "Create refund",
            description = "Create a refund for an owned payment through the model-assisted YooKassa MCP flow. Requires userId, paymentAggregatorId, idempotencyKey, paymentId, positive amount and description. Optional receipt passes refund customer, item, tax and payment data unchanged. The gateway stores INIT before calling ChatClient; an unavailable create_refund tool, provider error or missing provider payment id produces an explicit FAILED Refund record.",
            examples = listOf(
                """{"skill":"create_refund","userId":"user-1","paymentAggregatorId":"YOOKASSA","idempotencyKey":"refund-key-1","paymentId":"11111111-1111-1111-1111-111111111111","amount":500,"description":"Customer request","receipt":{"customer":{"email":"customer@example.test"},"internet":true,"items":[{"amount":{"value":"5.00","currency":"RUB"},"description":"Customer request","measure":"piece","payment_mode":"full_prepayment","payment_subject":"service","quantity":1,"vat_code":1}],"tax_system_code":1}}"""
            )
        ),
        skill(
            id = AgentSkillIds.GET_REFUND_STATUS,
            name = "Get refund status",
            description = "Return the full Refund with its current status. Requires refundId, userId and paymentAggregatorId. A PENDING refund is reconciled through the ChatClient and the YooKassa get_refund MCP tool; INIT and terminal statuses are returned from local storage without a model call. A user or aggregator mismatch is reported as not found.",
            examples = listOf(
                """{"skill":"get_refund_status","refundId":"22222222-2222-2222-2222-222222222222","userId":"user-1","paymentAggregatorId":"YOOKASSA"}"""
            )
        )
    )

    private fun skill(id: String, name: String, description: String, examples: List<String>) =
        AgentSkill.builder()
            .id(id)
            .name(name)
            .description(description)
            .tags(listOf("payments", "refunds", "payment-gateway"))
            .examples(examples)
            .inputModes(JSON_MODES)
            .outputModes(JSON_MODES)
            .build()

    private fun String.ensureTrailingSlash(): String = trimEnd('/') + "/"

    private companion object {
        val JSON_MODES = listOf("application/json")
    }
}
