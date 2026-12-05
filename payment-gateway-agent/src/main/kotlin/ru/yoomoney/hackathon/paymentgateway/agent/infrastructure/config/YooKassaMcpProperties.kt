package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "payment-gateway.yookassa.mcp")
class YooKassaMcpProperties {
    var url: String = "https://mcp.yookassa.ru/hackathon"
    var shopId: String = ""
    var token: String = ""
    var connectTimeout: Duration = Duration.ofSeconds(10)
}
