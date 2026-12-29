package com.baris.screenshotvault.core.export

import java.util.Locale

/** Writes tables the way the spreadsheets of a language open them without asking. */
class Csv(locale: Locale) {
    private val decimal = java.text.DecimalFormatSymbols.getInstance(locale).decimalSeparator

    /** Where the comma is part of a number, columns are separated by semicolons. */
    private val separator = if (decimal == ',') ';' else ','

    private val lines = StringBuilder("\uFEFF")

    fun row(vararg cells: String?): Csv = apply { lines.append(cells.joinToString(separator.toString()) { cell(it.orEmpty()) }).append("\r\n") }

    /** Without the currency and without grouping, so that it can be added up. */
    fun money(minor: Long): String {
        val sign = if (minor < 0) "-" else ""
        val value = Math.abs(minor)
        return "$sign${value / 100}$decimal${"%02d".format(Locale.ROOT, value % 100)}"
    }

    override fun toString() = lines.toString()

    private fun cell(text: String): String {
        // Text from a picture must not become a formula in someone's spreadsheet. A plain negative number is none.
        val isNumber = text.isNotEmpty() && text.all { it.isDigit() || it == decimal || it == '-' }
        val safe = if (!isNumber && text.firstOrNull() in formula) "'$text" else text
        return if (safe.any { it == separator || it == '"' || it == '\n' || it == '\r' }) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    private companion object {
        val formula = setOf('=', '+', '-', '@', '\t', '\r')
    }
}
