package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a

import org.a2aproject.sdk.server.agentexecution.AgentExecutor
import org.a2aproject.sdk.server.agentexecution.RequestContext
import org.a2aproject.sdk.server.tasks.AgentEmitter
import org.a2aproject.sdk.spec.A2AError
import org.a2aproject.sdk.spec.DataPart
import org.springframework.stereotype.Service
import ru.yoomoney.hackathon.paymentgateway.agent.application.service.IdempotencyConflictException

@Service
class PaymentGatewayAgentExecutor(
    private val dispatcher: PaymentGatewayAgentDispatcher,
    private val payloadParser: PaymentGatewayAgentPayloadParser = PaymentGatewayAgentPayloadParser()
) : AgentExecutor {

    override fun execute(context: RequestContext, emitter: AgentEmitter) {
        if (context.task == null) {
            emitter.submit()
        }
        emitter.startWork()

        try {
            val payload = payloadParser.parse(context.message?.parts())
            val response = dispatcher.dispatch(payload)
            emitter.addArtifact(listOf(DataPart(dispatcher.toJsonValue(response))))
            emitter.complete()
        } catch (exception: Throwable) {
            emitter.fail(exception.toA2AError())
        }
    }

    override fun cancel(context: RequestContext, emitter: AgentEmitter) {
        emitter.cancel()
    }

    private fun Throwable.toA2AError(): A2AError = when (this) {
        is A2AError -> this
        is IdempotencyConflictException -> A2AError(
            -32009,
            message ?: "Idempotency key conflict",
            emptyMap()
        )
        is NoSuchElementException -> A2AError(
            -32004,
            message ?: "Entity not found",
            emptyMap()
        )
        is IllegalArgumentException -> A2AError(
            -32602,
            message ?: "Invalid params",
            emptyMap()
        )
        else -> A2AError(
            -32603,
            "Internal payment gateway error: ${message ?: javaClass.simpleName}",
            emptyMap()
        )
    }
}
