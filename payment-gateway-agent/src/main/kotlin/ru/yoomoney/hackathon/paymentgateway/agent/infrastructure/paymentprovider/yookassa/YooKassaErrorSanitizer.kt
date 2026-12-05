package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

class YooKassaErrorSanitizer(
    private val knownSecrets: List<String> = emptyList(),
    private val maxLength: Int = DEFAULT_MAX_LENGTH
) {
    fun sanitize(throwable: Throwable): String =
        sanitize(
            generateSequence(throwable) { it.cause }
                .map { it.message ?: it.javaClass.simpleName }
                .distinct()
                .joinToString(": ")
        )

    fun sanitize(message: String?): String {
        var safe = message?.trim().orEmpty()
        knownSecrets
            .filter { it.isNotBlank() }
            .sortedByDescending { it.length }
            .forEach { secret -> safe = safe.replace(secret, REDACTED) }

        safe = AUTHORIZATION_PATTERN.replace(safe) { match -> "${match.groupValues[1]}$REDACTED" }
        safe = SECRET_ASSIGNMENT_PATTERN.replace(safe) { match -> "${match.groupValues[1]}=$REDACTED" }
        safe = OPENAI_KEY_PATTERN.replace(safe, REDACTED)
        safe = safe.ifBlank { DEFAULT_ERROR }
        return if (safe.length <= maxLength) safe else safe.take(maxLength)
    }

    private companion object {
        const val REDACTED = "[REDACTED]"
        const val DEFAULT_ERROR = "Payment provider operation failed"
        const val DEFAULT_MAX_LENGTH = 512
        val AUTHORIZATION_PATTERN = Regex(
            "(?i)(authorization\\s*:\\s*)(?:bearer\\s+)?[^\\s,;]+"
        )
        val SECRET_ASSIGNMENT_PATTERN = Regex(
            "(?i)(YOO_KASSA_MCP_TOKEN|MY_DEEPSEEK_API_KEY)\\s*=\\s*[^\\s,;]+"
        )
        val OPENAI_KEY_PATTERN = Regex("sk-[A-Za-z0-9_-]+")
    }
}
