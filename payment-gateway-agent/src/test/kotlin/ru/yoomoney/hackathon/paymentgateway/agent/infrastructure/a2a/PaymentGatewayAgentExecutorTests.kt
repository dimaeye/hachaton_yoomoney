package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a

import org.a2aproject.sdk.server.agentexecution.RequestContext
import org.a2aproject.sdk.server.tasks.AgentEmitter
import org.a2aproject.sdk.spec.A2AError
import org.a2aproject.sdk.spec.DataPart
import org.a2aproject.sdk.spec.Message
import org.a2aproject.sdk.spec.Part
import org.a2aproject.sdk.spec.TextPart
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Payment
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.PaymentStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.Refund
import ru.yoomoney.hackathon.paymentgateway.agent.application.entity.RefundStatus
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreatePaymentCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.CreateRefundCommand
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetPaymentStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.GetRefundStatusQuery
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.IdempotencyConflictException
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.PaymentAggregatorService
import ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a.model.AgentSkillIds
import java.util.UUID

class PaymentGatewayAgentExecutorTests {

    private val paymentId: UUID = UUID.fromString("11111111-1111-1111-1111-111111111111")
    private val refundId: UUID = UUID.fromString("22222222-2222-2222-2222-222222222222")
    private lateinit var paymentGatewayService: RecordingPaymentAggregatorService
    private lateinit var executor: PaymentGatewayAgentExecutor

    @BeforeEach
    fun setUp() {
        paymentGatewayService = RecordingPaymentAggregatorService()
        executor = PaymentGatewayAgentExecutor(
            PaymentGatewayAgentDispatcher(paymentGatewayService, AgentJsonMapper.mapper),
            PaymentGatewayAgentPayloadParser()
        )
    }

    @Test
    fun createsPaymentFromDataPartAndReturnsFullPayment() {
        val payment = payment()
        paymentGatewayService.paymentResult = payment
        val receipt = mapOf(
            "customer" to mapOf("email" to "customer@example.test"),
            "items" to listOf(mapOf("description" to "Order 42"))
        )

        val emitter = mock(AgentEmitter::class.java)
        executor.execute(
            context(
                DataPart(
                    mapOf(
                        "skill" to AgentSkillIds.CREATE_PAYMENT,
                        "userId" to "user-1",
                        "paymentAggregatorId" to "YOOKASSA",
                        "idempotencyKey" to "payment-key",
                        "amount" to 1_500L,
                        "description" to "Order 42",
                        "receipt" to receipt
                    )
                )
            ),
            emitter
        )

        val data = singleArtifactData(emitter)
        assertEquals(paymentId.toString(), data["id"])
        assertEquals("user-1", data["userId"])
        assertEquals("payment-key", data["idempotencyKey"])
        assertEquals("YOOKASSA", data["paymentAggregatorId"])
        assertEquals("PENDING", data["status"])
        assertEquals(1_500, (data["amount"] as Number).toInt())

        val command = paymentGatewayService.createPaymentCommands.single()
        assertEquals("user-1", command.userId)
        assertEquals("YOOKASSA", command.paymentAggregatorId)
        assertEquals("payment-key", command.idempotencyKey)
        assertEquals(1_500, command.amount)
        assertEquals("Order 42", command.description)
        assertEquals(receipt, command.receipt)
        verify(emitter).complete()
    }

    @Test
    fun readsPaymentStatusFromJsonTextPart() {
        val payment = payment()
        paymentGatewayService.paymentResult = payment

        val emitter = mock(AgentEmitter::class.java)
        executor.execute(
            context(
                TextPart(
                    """{"skill":"get_payment_status","paymentId":"$paymentId","userId":"user-1","paymentAggregatorId":"YOOKASSA"}"""
                )
            ),
            emitter
        )

        val data = singleArtifactData(emitter)
        assertEquals(paymentId.toString(), data["id"])
        assertEquals("PENDING", data["status"])

        val query = paymentGatewayService.paymentStatusQueries.single()
        assertEquals(paymentId, query.paymentId)
        assertEquals("user-1", query.userId)
        assertEquals("YOOKASSA", query.paymentAggregatorId)
    }

    @Test
    fun returnsInitializedPaymentWithoutProviderId() {
        paymentGatewayService.paymentResult = payment().copy(
            externalId = null,
            status = PaymentStatus.INIT
        )

        val emitter = mock(AgentEmitter::class.java)
        executor.execute(
            context(
                TextPart(
                    """{"skill":"get_payment_status","paymentId":"$paymentId","userId":"user-1","paymentAggregatorId":"YOOKASSA"}"""
                )
            ),
            emitter
        )

        val data = singleArtifactData(emitter)
        assertEquals("YOOKASSA", data["paymentAggregatorId"])
        assertEquals("INIT", data["status"])
        assertTrue(!data.containsKey("externalId"))
    }

    @Test
    fun createsRefundFromDataPartAndReturnsFullRefund() {
        val refund = refund()
        paymentGatewayService.refundResult = refund

        val emitter = mock(AgentEmitter::class.java)
        executor.execute(
            context(
                DataPart(
                    mapOf(
                        "skill" to AgentSkillIds.CREATE_REFUND,
                        "userId" to "user-1",
                        "paymentAggregatorId" to "YOOKASSA",
                        "idempotencyKey" to "refund-key",
                        "paymentId" to paymentId.toString(),
                        "amount" to 500L,
                        "description" to "Customer request"
                    )
                )
            ),
            emitter
        )

        val data = singleArtifactData(emitter)
        assertEquals(refundId.toString(), data["id"])
        assertEquals(paymentId.toString(), data["paymentId"])
        assertEquals("refund-key", data["idempotencyKey"])
        assertEquals("PENDING", data["status"])
        assertEquals("Customer request", data["reason"])

        val command = paymentGatewayService.createRefundCommands.single()
        assertEquals(paymentId, command.paymentId)
        assertEquals("refund-key", command.idempotencyKey)
        assertEquals(500, command.amount)
        assertEquals("Customer request", command.description)
    }

    @Test
    fun readsRefundStatusFromJsonTextPart() {
        val refund = refund()
        paymentGatewayService.refundResult = refund

        val emitter = mock(AgentEmitter::class.java)
        executor.execute(
            context(
                TextPart(
                    """{"skill":"get_refund_status","refundId":"$refundId","userId":"user-1","paymentAggregatorId":"YOOKASSA"}"""
                )
            ),
            emitter
        )

        val data = singleArtifactData(emitter)
        assertEquals(refundId.toString(), data["id"])
        assertEquals(paymentId.toString(), data["paymentId"])
        assertEquals("PENDING", data["status"])

        val query = paymentGatewayService.refundStatusQueries.single()
        assertEquals(refundId, query.refundId)
        assertEquals("user-1", query.userId)
        assertEquals("YOOKASSA", query.paymentAggregatorId)
    }

    @Test
    fun rejectsUnknownSkillWithoutCallingService() {
        val emitter = mock(AgentEmitter::class.java)

        executor.execute(
            context(DataPart(mapOf("skill" to "delete_everything", "userId" to "user-1"))),
            emitter
        )

        val error = failure(emitter)
        assertEquals(-32602, error.code)
        assertTrue(error.message!!.contains("Unknown skill"))
        assertEquals(0, paymentGatewayService.interactionCount)
    }

    @Test
    fun rejectsInvalidUuidWithoutCallingService() {
        val emitter = mock(AgentEmitter::class.java)

        executor.execute(
            context(
                TextPart(
                    """{"skill":"get_refund_status","refundId":"not-a-uuid","userId":"user-1","paymentAggregatorId":"YOOKASSA"}"""
                )
            ),
            emitter
        )

        val error = failure(emitter)
        assertEquals(-32602, error.code)
        assertTrue(error.message!!.contains("refundId"))
        assertEquals(0, paymentGatewayService.interactionCount)
    }

    @Test
    fun rejectsMalformedJsonWithoutCallingService() {
        val emitter = mock(AgentEmitter::class.java)

        executor.execute(context(TextPart("not-json")), emitter)

        val error = failure(emitter)
        assertEquals(-32602, error.code)
        assertEquals(0, paymentGatewayService.interactionCount)
    }

    @Test
    fun mapsIdempotencyConflictToA2AError() {
        paymentGatewayService.createPaymentError =
            IdempotencyConflictException("Payment idempotency key was reused with a different payload")

        val emitter = mock(AgentEmitter::class.java)
        executor.execute(
            context(
                DataPart(
                    mapOf(
                        "skill" to AgentSkillIds.CREATE_PAYMENT,
                        "userId" to "user-1",
                        "paymentAggregatorId" to "YOOKASSA",
                        "idempotencyKey" to "payment-key",
                        "amount" to 1_500L,
                        "description" to "Order 42"
                    )
                )
            ),
            emitter
        )

        val error = failure(emitter)
        assertEquals(-32009, error.code)
        assertTrue(error.message!!.contains("idempotency", ignoreCase = true))
    }

    private fun context(vararg parts: Part<*>): RequestContext {
        val message = Message.builder()
            .role(Message.Role.ROLE_USER)
            .parts(*parts)
            .messageId("message-1")
            .build()
        val requestContext = mock(RequestContext::class.java)
        `when`(requestContext.message).thenReturn(message)
        return requestContext
    }

    private fun singleArtifactData(emitter: AgentEmitter): Map<*, *> {
        @Suppress("UNCHECKED_CAST")
        val captor = ArgumentCaptor.forClass(List::class.java) as ArgumentCaptor<List<Part<*>>>
        verify(emitter).addArtifact(captor.capture())
        val part = captor.value.single()
        assertTrue(part is DataPart)
        return (part as DataPart).data() as Map<*, *>
    }

    private fun failure(emitter: AgentEmitter): A2AError {
        val captor = ArgumentCaptor.forClass(A2AError::class.java)
        verify(emitter).fail(captor.capture())
        return captor.value
    }

    private fun payment() = Payment(
        id = paymentId,
        userId = "user-1",
        idempotencyKey = "payment-key",
        paymentAggregatorId = "YOOKASSA",
        paymentMethod = "bank_card",
        confirmationUrl = "https://example.test/confirm",
        returnUrl = "https://example.test/return",
        externalId = "payment-external",
        status = PaymentStatus.PENDING,
        description = "Order 42",
        amount = 1_500,
        currencyId = 643,
        createdAt = 1_000,
        updatedAt = null,
        errorDetails = null
    )

    private fun refund() = Refund(
        id = refundId,
        userId = "user-1",
        idempotencyKey = "refund-key",
        paymentAggregatorId = "YOOKASSA",
        paymentId = paymentId,
        externalId = "refund-external",
        status = RefundStatus.PENDING,
        amount = 500,
        reason = "Customer request",
        createdAt = 2_000,
        updatedAt = null,
        errorDetails = null
    )

    private class RecordingPaymentAggregatorService : PaymentAggregatorService {
        override val paymentAggregatorId: String = "YOOKASSA"
        var paymentResult: Payment? = null
        var refundResult: Refund? = null
        var createPaymentError: RuntimeException? = null
        var createRefundError: RuntimeException? = null
        val createPaymentCommands = mutableListOf<CreatePaymentCommand>()
        val paymentStatusQueries = mutableListOf<GetPaymentStatusQuery>()
        val createRefundCommands = mutableListOf<CreateRefundCommand>()
        val refundStatusQueries = mutableListOf<GetRefundStatusQuery>()

        val interactionCount: Int
            get() = createPaymentCommands.size +
                paymentStatusQueries.size +
                createRefundCommands.size +
                refundStatusQueries.size

        override fun createPayment(command: CreatePaymentCommand): Payment {
            createPaymentCommands += command
            createPaymentError?.let { throw it }
            return checkNotNull(paymentResult) { "Payment result is not configured" }
        }

        override fun getPaymentStatus(query: GetPaymentStatusQuery): Payment {
            paymentStatusQueries += query
            return checkNotNull(paymentResult) { "Payment result is not configured" }
        }

        override fun createRefund(command: CreateRefundCommand): Refund {
            createRefundCommands += command
            createRefundError?.let { throw it }
            return checkNotNull(refundResult) { "Refund result is not configured" }
        }

        override fun getRefundStatus(query: GetRefundStatusQuery): Refund {
            refundStatusQueries += query
            return checkNotNull(refundResult) { "Refund result is not configured" }
        }
    }
}
