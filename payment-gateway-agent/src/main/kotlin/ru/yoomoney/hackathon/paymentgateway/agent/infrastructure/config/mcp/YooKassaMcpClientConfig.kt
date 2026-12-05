package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.mcp

import io.modelcontextprotocol.modern.client.McpAsyncClient
import io.modelcontextprotocol.modern.client.McpClient
import io.modelcontextprotocol.modern.client.transport.HttpClientMcpTransport
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import reactor.core.publisher.Mono
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.YooKassaMcpProperties

@Configuration
class YooKassaMcpClientConfig {
    @Bean
    @Qualifier("yooKassaMcpClient")
    fun yooKassaMcpClient(properties: YooKassaMcpProperties): McpAsyncClient {
        requireConfigured(SHOP_ID_ENV, properties.shopId)
        requireConfigured(MCP_TOKEN_ENV, properties.token)

        val transport = HttpClientMcpTransport
            .builder(properties.url)
            .connectTimeout(properties.connectTimeout)
            .requestCustomizer { _, headers, _ ->
                headers.set(AUTHORIZATION_HEADER, "Bearer ${properties.token}")
                Mono.empty()
            }
            .build()

        val mcpClient = McpClient.async(transport).build()
        return mcpClient
    }

    private fun requireConfigured(environmentVariable: String, value: String) {
        check(value.isNotBlank()) { "$environmentVariable must be configured" }
    }

    private companion object {
        const val AUTHORIZATION_HEADER = "Authorization"
        const val SHOP_ID_ENV = "YOO_KASSA_SHOP_ID"
        const val MCP_TOKEN_ENV = "YOO_KASSA_MCP_TOKEN"
    }
}
