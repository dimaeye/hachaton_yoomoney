package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.model

import io.modelcontextprotocol.modern.client.McpAsyncClient
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.mcp.modern.client.AsyncModernMcpToolCallbackProvider

class PaymentGatewayChatClientConfigTests {

    @Test
    fun buildsChatClientWithSystemPromptAndMcpToolCallbacksWithoutNetworkAccess() {
        val builder = mock(ChatClient.Builder::class.java, RETURNS_SELF)
        val chatClient = mock(ChatClient::class.java)
        val mcpClient = mock(McpAsyncClient::class.java)
        `when`(builder.build()).thenReturn(chatClient)

        val configured = PaymentGatewayChatClientConfig()
            .paymentGatewayChatClient(builder, mcpClient)

        assertSame(chatClient, configured)

        val systemPrompt = ArgumentCaptor.forClass(String::class.java)
        verify(builder).defaultSystem(systemPrompt.capture())
        assertTrue(systemPrompt.value.contains("create_payment"))
        assertTrue(systemPrompt.value.contains("get_payment"))
        assertTrue(systemPrompt.value.contains("create_refund"))
        assertTrue(systemPrompt.value.contains("get_refund"))
        assertTrue(systemPrompt.value.contains("Authorization"))
        assertTrue(systemPrompt.value.contains("Never expose"))
        verify(builder).defaultTools(any(AsyncModernMcpToolCallbackProvider::class.java))
    }
}
