package ru.yoomoney.hackathon.paymentgateway.agent.infrastructure.paymentprovider.yookassa

import java.math.BigDecimal

data class YooKassaCurrency(
    val alphabeticCode: String,
    val fractionDigits: Int
)

class YooKassaAmountConverter(
    private val currencies: Map<Int, YooKassaCurrency> = DEFAULT_CURRENCIES
) {
    fun toProviderAmount(minorUnits: Long, currencyId: Int): YooKassaProviderAmount {
        val currency = resolve(currencyId)
        val value = BigDecimal.valueOf(minorUnits, currency.fractionDigits)
            .setScale(currency.fractionDigits)
            .toPlainString()
        return YooKassaProviderAmount(value = value, currency = currency.alphabeticCode)
    }

    fun toMinorUnits(value: String, currencyId: Int): Long {
        val currency = resolve(currencyId)
        val decimal = try {
            BigDecimal(value)
        } catch (exception: NumberFormatException) {
            throw YooKassaProtocolException("Provider amount is not a decimal value", exception)
        }

        return try {
            decimal.movePointRight(currency.fractionDigits).longValueExact()
        } catch (exception: ArithmeticException) {
            throw YooKassaProtocolException(
                "Provider amount has more fraction digits than currency $currencyId allows",
                exception
            )
        }
    }

    fun matches(providerAmount: YooKassaProviderAmount, minorUnits: Long, currencyId: Int): Boolean {
        val expected = toProviderAmount(minorUnits, currencyId)
        return providerAmount.currency == expected.currency &&
            toMinorUnits(providerAmount.value, currencyId) == minorUnits
    }

    fun alphabeticCode(currencyId: Int): String = resolve(currencyId).alphabeticCode

    private fun resolve(currencyId: Int): YooKassaCurrency =
        currencies[currencyId]
            ?: throw IllegalArgumentException("Unsupported currency id: $currencyId")

    private companion object {
        val DEFAULT_CURRENCIES = mapOf(
            156 to YooKassaCurrency("CNY", 2),
            392 to YooKassaCurrency("JPY", 0),
            398 to YooKassaCurrency("KZT", 2),
            643 to YooKassaCurrency("RUB", 2),
            840 to YooKassaCurrency("USD", 2),
            933 to YooKassaCurrency("BYN", 2),
            978 to YooKassaCurrency("EUR", 2)
        )
    }
}
