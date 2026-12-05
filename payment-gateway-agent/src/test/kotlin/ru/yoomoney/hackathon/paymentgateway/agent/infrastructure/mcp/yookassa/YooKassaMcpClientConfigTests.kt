package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.mcp.yookassa

import com.sun.net.httpserver.HttpServer
import io.modelcontextprotocol.modern.client.McpAsyncClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.mcp.YooKassaMcpClientConfig
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.config.YooKassaMcpProperties
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.assertFails

class YooKassaMcpClientConfigTests {

    private val contextRunner = ApplicationContextRunner()
        .withUserConfiguration(TestConfiguration::class.java)

    private lateinit var server: HttpServer
    private lateinit var capturedAuthorization: CompletableFuture<String?>

    @BeforeEach
    fun startStubServer() {
        capturedAuthorization = CompletableFuture()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/mcp") { exchange ->
            capturedAuthorization.complete(exchange.requestHeaders.getFirst(AUTHORIZATION_HEADER))
            exchange.sendResponseHeaders(401, -1)
            exchange.close()
        }
        server.start()
    }

    @AfterEach
    fun stopStubServer() {
        server.stop(0)
    }

    @Test
    fun failsWhenShopIdIsBlank() {
        contextRunner
            .withPropertyValues(
                "payment-gateway.yookassa.mcp.shop-id=",
                "payment-gateway.yookassa.mcp.token=$SECRET_TOKEN"
            )
            .run { context ->
                val failure = context.startupFailure

                assertNotNull(failure)
                val messages = failure!!.allMessages()
                assertTrue(messages.contains("YOO_KASSA_SHOP_ID"), messages)
                assertFalse(messages.contains(SECRET_TOKEN), messages)
            }
    }

    @Test
    fun failsWhenMcpTokenIsBlank() {
        contextRunner
            .withPropertyValues(
                "payment-gateway.yookassa.mcp.shop-id=test-shop-id",
                "payment-gateway.yookassa.mcp.token= "
            )
            .run { context ->
                val failure = context.startupFailure

                assertNotNull(failure)
                assertTrue(failure!!.allMessages().contains("YOO_KASSA_MCP_TOKEN"), failure.allMessages())
            }
    }

    @Test
    fun sendsBearerTokenInAuthorizationHeader() {
        contextRunner
            .withPropertyValues(
                "payment-gateway.yookassa.mcp.url=$stubUrl",
                "payment-gateway.yookassa.mcp.shop-id=test-shop-id",
                "payment-gateway.yookassa.mcp.token=$MCP_TOKEN"
            )
            .run { context ->
                val client = context.getBean("yooKassaMcpClient", McpAsyncClient::class.java)

                assertFails {
                    client.listTools().list().block(Duration.ofSeconds(5))
                }

                assertEquals("Bearer $MCP_TOKEN", capturedAuthorization.get(5, TimeUnit.SECONDS))
            }
    }

    private val stubUrl: String
        get() = "http://127.0.0.1:${server.address.port}/mcp"

    private fun Throwable.allMessages(): String = generateSequence(this) { it.cause }
        .mapNotNull { it.message }
        .joinToString(" | ")

    @Configuration
    @EnableConfigurationProperties(YooKassaMcpProperties::class)
    @Import(YooKassaMcpClientConfig::class)
    class TestConfiguration

    private companion object {
        const val AUTHORIZATION_HEADER = "Authorization"
        const val SECRET_TOKEN = "secret-token-value"
        const val MCP_TOKEN = "mcp-token-value"
    }
}
