package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "payment-gateway")
class PaymentGatewayProperties {
    var agent: AgentProperties = AgentProperties()
    var aggregators: MutableMap<String, AggregatorProperties> = linkedMapOf()
}

class AgentProperties {
    var name: String = "YooMoney Payment Gateway Agent"
    var description: String = "A2A payment gateway for creating payments and refunds and checking their status."
    var version: String = "1.0.0"
    var publicUrl: String = "http://localhost:8081/payment-gateway-agent/a2a/"
}

class AggregatorProperties {
    var paymentMethod: String = ""
    var confirmationUrl: String = ""
    var returnUrl: String = ""
    var currencyId: Int = 0
}
