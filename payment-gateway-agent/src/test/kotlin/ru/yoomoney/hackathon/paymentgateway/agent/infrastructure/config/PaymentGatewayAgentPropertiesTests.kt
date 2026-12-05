package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration

class PaymentGatewayAgentPropertiesTests {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(TestConfiguration::class.java)
        .withPropertyValues(
            "payment-gateway.agent.name=Test Payment Gateway",
            "payment-gateway.agent.public-url=http://localhost:9090/a2a/",
            "payment-gateway.aggregators.YOOKASSA.payment-method=bank_card",
            "payment-gateway.aggregators.YOOKASSA.confirmation-url=https://example.test/confirm",
            "payment-gateway.aggregators.YOOKASSA.return-url=https://example.test/return",
            "payment-gateway.aggregators.YOOKASSA.currency-id=643"
        )

    @Test
    fun bindsAgentAndAggregatorProperties() {
        contextRunner.run { context ->
            val properties = context.getBean(PaymentGatewayProperties::class.java)
            val yookassa = properties.aggregators.getValue("YOOKASSA")

            assertEquals("Test Payment Gateway", properties.agent.name)
            assertEquals("http://localhost:9090/a2a/", properties.agent.publicUrl)
            assertEquals("bank_card", yookassa.paymentMethod)
            assertEquals("https://example.test/confirm", yookassa.confirmationUrl)
            assertEquals("https://example.test/return", yookassa.returnUrl)
            assertEquals(643, yookassa.currencyId)
        }
    }

    @Configuration
    @EnableConfigurationProperties(PaymentGatewayProperties::class)
    class TestConfiguration
}
