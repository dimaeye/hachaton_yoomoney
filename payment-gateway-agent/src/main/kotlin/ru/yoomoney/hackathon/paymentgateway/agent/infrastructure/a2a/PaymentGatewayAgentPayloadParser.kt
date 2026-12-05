package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.a2a

import org.a2aproject.sdk.spec.DataPart
import org.a2aproject.sdk.spec.Part
import org.a2aproject.sdk.spec.TextPart
import tools.jackson.databind.ObjectMapper

class PaymentGatewayAgentPayloadParser(
    private val objectMapper: ObjectMapper = AgentJsonMapper.mapper
) {
    fun parse(parts: List<Part<*>>?): Map<String, Any?> {
        val dataPart = parts.orEmpty().filterIsInstance<DataPart>().firstOrNull()
        if (dataPart != null) {
            return when (val data = dataPart.data()) {
                is Map<*, *> -> data.entries.associate { entry -> entry.key.toString() to entry.value }
                is String -> parseJson(data)
                else -> throw IllegalArgumentException("A2A DataPart must contain a JSON object")
            }
        }

        val text = parts.orEmpty()
            .filterIsInstance<TextPart>()
            .joinToString(separator = "") { it.text() }
            .trim()

        require(text.isNotBlank()) { "A2A message must contain a JSON DataPart or TextPart" }
        return parseJson(text)
    }

    fun parseJson(json: String): Map<String, Any?> {
        try {
            @Suppress("UNCHECKED_CAST")
            return objectMapper.readValue(json, Map::class.java) as Map<String, Any?>
        } catch (exception: Exception) {
            throw IllegalArgumentException("A2A payload must be a valid JSON object", exception)
        }
    }
}
