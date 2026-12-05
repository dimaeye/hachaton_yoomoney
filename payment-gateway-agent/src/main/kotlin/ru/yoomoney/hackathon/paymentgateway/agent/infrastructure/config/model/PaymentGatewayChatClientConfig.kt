package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.model

import io.modelcontextprotocol.modern.McpSchema
import io.modelcontextprotocol.modern.client.McpAsyncClient
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.mcp.modern.client.AsyncModernMcpConnection
import org.springframework.ai.mcp.modern.client.AsyncModernMcpToolCallbackProvider
import org.springframework.ai.mcp.modern.client.McpModernConnectionInfo
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration


@Configuration
class PaymentGatewayChatClientConfig {

    @Bean
    fun paymentGatewayChatClient(
        chatClientBuilder: ChatClient.Builder,
        @Qualifier("yooKassaMcpClient") yourKassaMcpClient: McpAsyncClient
    ): ChatClient {
        val connection = AsyncModernMcpConnection.shared(
            McpModernConnectionInfo(
                "payment-agent",
                McpSchema.Implementation("payment-agent", null, "1.0.0", null, null, null)
            ),
            yourKassaMcpClient
        )

        val toolProvider = AsyncModernMcpToolCallbackProvider.builder()
            .connections(listOf(connection))
            .build()

        return chatClientBuilder
            .defaultSystem(
                String(
                    this::class.java.getResourceAsStream("/gateway_system_prompt.st")!!.readAllBytes()
                )
            )
            .defaultTools(
                toolProvider
            )
            .build()
    }
}