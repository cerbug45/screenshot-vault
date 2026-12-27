package com.baris.screenshotvault.core.insight

/** An amount of money in minor units; [currency] is null when the text does not name one. */
data class Money(val minor: Long, val currency: String?)

/** Reads amounts such as "1.234,56 TL", "$1,234.56", "₺250" and "Rp 150.000". */
object MoneyReader {
    /** Longer signs first: "R$" is not "$". */
    private val signs = listOf(
        "US$" to "USD", "R$" to "BRL", "₺" to "TRY", "€" to "EUR", "$" to "USD", "£" to "GBP", "¥" to "JPY",
        "TRY" to "TRY", "TL" to "TRY", "EURO" to "EUR", "EUR" to "EUR", "USD" to "USD", "GBP" to "GBP", "BRL" to "BRL",
        "IDR" to "IDR", "RP" to "IDR", "CHF" to "CHF", "MXN" to "MXN", "JPY" to "JPY", "CAD" to "CAD", "ARS" to "ARS", "COP" to "COP",
    )
    val currencies: List<String> = listOf("TRY", "EUR", "USD", "GBP", "BRL", "IDR", "CHF", "MXN", "JPY", "CAD", "ARS", "COP")

    /** These are written without cents. */
    private val whole = setOf("JPY", "IDR")

    private val sign = signs.joinToString("|") { Regex.escape(it.first) }
    private const val NUMBER = """\d{1,3}(?:[.,' \u00A0]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?"""

    // A sign made of letters must not be the end or the beginning of a word.
    private val pattern = Regex("""(?<![\p{L}\d.,])(?:($sign)\s?)?($NUMBER)(?:\s?($sign))?(?![\p{L}\d]|[.,]\d)""", RegexOption.IGNORE_CASE)

    private fun code(sign: String?) = sign?.let { text -> signs.firstOrNull { it.first.equals(text, ignoreCase = true) }?.second }

    /** Every number that can be an amount. Without a currency it needs two decimals, or it is just a number. */
    fun find(line: String): List<Money> = pattern.findAll(line).mapNotNull { match ->
        val currency = code(match.groupValues[1].ifEmpty { null }) ?: code(match.groupValues[3].ifEmpty { null })
        val number = match.groupValues[2]
        if (currency == null && !Regex("""[.,]\d{2}$""").containsMatchIn(number)) return@mapNotNull null
        minor(number, currency)?.let { Money(it, currency) }
    }.toList()

    /** What the user types into a field: a plain number, with or without decimals. */
    fun parse(text: String): Long? = Regex("^(?:$NUMBER)$").matchEntire(text.trim())?.let { minor(it.value, null) }

    private fun minor(number: String, currency: String?): Long? {
        val last = number.lastIndexOfAny(charArrayOf('.', ','))
        val decimals = if (last >= 0) number.length - last - 1 else 0
        // Three digits after the last sign are thousands; one or two are cents.
        val cents = decimals in 1..2 && (currency !in whole)
        val digits = number.filter { it.isDigit() }
        if (digits.length > 13) return null
        val units = if (cents) digits.dropLast(decimals) else digits
        val rest = if (cents) digits.takeLast(decimals).padEnd(2, '0') else "00"
        return (units.ifEmpty { "0" } + rest).toLongOrNull()
    }
}
