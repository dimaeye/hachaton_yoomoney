package ru.yoomoney.hackathon.paymentgateway.agent

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@ConfigurationPropertiesScan
@SpringBootApplication
class PaymentGatewayAgentApplication

fun main(args: Array<String>) {
	runApplication<PaymentGatewayAgentApplication>(*args)
}
