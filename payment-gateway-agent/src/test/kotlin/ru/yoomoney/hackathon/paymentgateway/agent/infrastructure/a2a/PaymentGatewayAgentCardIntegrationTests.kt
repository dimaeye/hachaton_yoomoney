package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.AgentSkillIds

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.ai.deepseek.api-key=test-model-key",
        "payment-gateway.yookassa.mcp.shop-id=test-shop-id",
        "payment-gateway.yookassa.mcp.token=test-mcp-token"
    ]
)
class PaymentGatewayAgentCardIntegrationTests {

    @LocalServerPort
    private var port: Int = 0

    @Value("\${spring.webflux.base-path}")
    private lateinit var basePath: String

    @Test
    fun publishesAgentCardAtConfiguredPublicPath() {
        WebTestClient.bindToServer()
            .baseUrl("http://localhost:$port$basePath")
            .build()
            .get()
            .uri("/card")
            .exchange()
            .expectStatus().isOk
            .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
            .expectBody()
            .jsonPath("$.name").isEqualTo("Payment Gateway Agent")
            .jsonPath("$.version").isEqualTo("1.0.0")
            .jsonPath("$.url").isEqualTo("http://localhost:8081/payment-gateway-agent/a2a/")
            .jsonPath("$.defaultInputModes[0]").isEqualTo("application/json")
            .jsonPath("$.defaultOutputModes[0]").isEqualTo("application/json")
            .jsonPath("$.skills.length()").isEqualTo(AgentSkillIds.ALL.size)
            .jsonPath("$.skills[0].id").isEqualTo(AgentSkillIds.CREATE_PAYMENT)
            .jsonPath("$.skills[1].id").isEqualTo(AgentSkillIds.GET_PAYMENT_STATUS)
            .jsonPath("$.skills[2].id").isEqualTo(AgentSkillIds.CREATE_REFUND)
            .jsonPath("$.skills[3].id").isEqualTo(AgentSkillIds.GET_REFUND_STATUS)
            .jsonPath("$.skills[0].description").value<String> { it.contains("ChatClient") }
            .jsonPath("$.skills[0].examples[0]").value<String> { it.contains("YOOKASSA") }
    }
}
