package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import java.time.Duration

class YooKassaMcpPropertiesTests {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(TestConfiguration::class.java)

    @Test
    fun bindsYooKassaMcpProperties() {
        contextRunner
            .withPropertyValues(
                "payment-gateway.yookassa.mcp.url=https://example.test/mcp",
                "payment-gateway.yookassa.mcp.shop-id=test-shop-id",
                "payment-gateway.yookassa.mcp.token=test-token",
                "payment-gateway.yookassa.mcp.connect-timeout=12s"
            )
            .run { context ->
                val properties = context.getBean(YooKassaMcpProperties::class.java)

                assertEquals("https://example.test/mcp", properties.url)
                assertEquals("test-shop-id", properties.shopId)
                assertEquals("test-token", properties.token)
                assertEquals(Duration.ofSeconds(12), properties.connectTimeout)
            }
    }

    @Test
    fun usesHackathonEndpointByDefault() {
        contextRunner.run { context ->
            val properties = context.getBean(YooKassaMcpProperties::class.java)

            assertEquals("https://mcp.yookassa.ru/hackathon", properties.url)
            assertEquals(Duration.ofSeconds(10), properties.connectTimeout)
        }
    }

    @Configuration
    @EnableConfigurationProperties(YooKassaMcpProperties::class)
    class TestConfiguration
}
