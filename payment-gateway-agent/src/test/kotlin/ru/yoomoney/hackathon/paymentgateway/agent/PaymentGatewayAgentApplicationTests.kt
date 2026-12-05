package ru.yoomoney.hackathon.paymentgateway.agent

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest

@SpringBootTest(
    properties = [
        "spring.ai.deepseek.api-key=test-model-key",
        "payment-gateway.yookassa.mcp.shop-id=test-shop-id",
        "payment-gateway.yookassa.mcp.token=test-mcp-token"
    ]
)
class PaymentGatewayAgentApplicationTests {

	@Test
	fun contextLoads() {
	}

}
