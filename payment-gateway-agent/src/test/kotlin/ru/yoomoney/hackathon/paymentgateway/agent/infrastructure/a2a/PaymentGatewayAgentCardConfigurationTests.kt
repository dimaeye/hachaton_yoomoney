package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.AgentSkillIds
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.PaymentGatewayProperties

class PaymentGatewayAgentCardConfigurationTests {

    private val card = PaymentGatewayAgentCardConfiguration().agentCard(properties())

    @Test
    fun publishesCardMetadataAndJsonModes() {
        assertEquals("Test Payment Gateway", card.name)
        assertEquals("1.2.3", card.version)
        assertEquals("http://localhost:9090/a2a/", card.supportedInterfaces.single().url())
        assertEquals(listOf("application/json"), card.defaultInputModes)
        assertEquals(listOf("application/json"), card.defaultOutputModes)
        assertEquals(false, card.capabilities.streaming())
        assertEquals(false, card.capabilities.pushNotifications())
    }

    @Test
    fun publishesFourSkillsWithIdempotencyContract() {
        assertEquals(AgentSkillIds.ALL, card.skills.map { it.id() })

        val createPayment = card.skills.first { it.id() == AgentSkillIds.CREATE_PAYMENT }
        val getPayment = card.skills.first { it.id() == AgentSkillIds.GET_PAYMENT_STATUS }
        val createRefund = card.skills.first { it.id() == AgentSkillIds.CREATE_REFUND }
        val getRefund = card.skills.first { it.id() == AgentSkillIds.GET_REFUND_STATUS }

        assertTrue(createPayment.description().contains("idempotencyKey"))
        assertTrue(createPayment.description().contains("userId"))
        assertTrue(createPayment.description().contains("paymentAggregatorId"))
        assertTrue(createPayment.description().contains("ChatClient"))
        assertTrue(createPayment.description().contains("MCP"))
        assertTrue(createPayment.description().contains("INIT"))
        assertTrue(getPayment.description().contains("get_payment"))
        assertTrue(getPayment.description().contains("PENDING"))
        assertTrue(createRefund.description().contains("idempotencyKey"))
        assertTrue(createRefund.description().contains("paymentId"))
        assertTrue(createRefund.description().contains("create_refund"))
        assertTrue(createRefund.description().contains("FAILED"))
        assertTrue(getRefund.description().contains("get_refund"))
        assertEquals(listOf("application/json"), createPayment.inputModes())
        assertEquals(listOf("application/json"), createPayment.outputModes())

        val examples = card.skills.flatMap { it.examples().orEmpty() }
        assertEquals(AgentSkillIds.ALL.size, examples.size)
        assertTrue(examples.all { it.contains("\"paymentAggregatorId\":\"YOOKASSA\"") })
        assertTrue(examples.none { it.contains("MONEY") })
    }

    private fun properties() = PaymentGatewayProperties().apply {
        agent.name = "Test Payment Gateway"
        agent.version = "1.2.3"
        agent.publicUrl = "http://localhost:9090/a2a"
    }
}
