package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.text.SearchText
import java.time.DateTimeException
import java.time.LocalDate

/** Names of months in the app's languages, as [SearchText.normalize] leaves them. */
internal object Months {
    private val names: Map<String, Int> = listOf(
        "ocak,oca,januar,jan,january,janvier,janv,enero,ene,janeiro,januari",
        "subat,sub,februar,feb,february,fevrier,fev,febrero,fevereiro,februari",
        "mart,mar,marz,march,mars,marzo,marco,maret",
        "nisan,nis,april,apr,avril,avr,abril,abr",
        "mayis,may,mai,mayo,maio,mei",
        "haziran,haz,juni,jun,june,juin,junio,junho",
        "temmuz,tem,juli,jul,july,juillet,juil,julio,julho",
        "agustos,agu,august,aug,aout,agosto,ago,agustus",
        "eylul,eyl,september,sep,sept,septembre,septiembre,setembro,set",
        "ekim,eki,oktober,okt,october,oct,octobre,octubre,outubro,out",
        "kasim,kas,november,nov,novembre,noviembre,novembro",
        "aralik,ara,dezember,dez,december,dec,decembre,diciembre,dic,dezembro,desember,des",
    ).flatMapIndexed { index, line -> line.split(',').map { it to index + 1 } }.toMap()

    fun number(token: String): Int? = names[token]

    /** Only names written out: "mar" and "out" are also words. */
    fun fullName(token: String): Int? = names[token]?.takeIf { token.length >= 4 }
}

data class FoundDay(val day: LocalDate, val line: Int)

/** Reads calendar dates from text. A date that does not exist, such as 31.02., is not one. */
object DayReader {
    private val numeric = Regex("""(?<![\d.,/-])(\d{1,4})\s?([./-])\s?(\d{1,2})\s?\2\s?(\d{2,4})(?![\d/-]|[.,]\d)""")
    private val dayFirst = Regex("""(?<!\d)(\d{1,2})(?:st|nd|rd|th|er|º|\.)?[\s.\-/]*(?:de\s+)?(\p{L}{3,10})\.?[\s,.\-/]*(?:de\s+|del\s+)?(\d{4}|\d{2}(?!\d|[:.]\d))""")
    private val monthFirst = Regex("""(?<!\p{L})(\p{L}{3,10})\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})""")
    private val years = 1950..2100

    /** [monthBeforeDay] decides only what 03/04/2026 cannot say by itself. */
    fun find(text: String, monthBeforeDay: Boolean = false): List<FoundDay> = text.lines().flatMapIndexed { index, line ->
        val found = sortedMapOf<Int, LocalDate>()
        numeric.findAll(line).forEach { match ->
            val (a, _, b, c) = match.destructured
            val date = when {
                a.length == 4 -> date(a.toInt(), b.toInt(), c.toInt())
                a.length > 2 -> null
                else -> {
                    val year = year(c)
                    val first = a.toInt()
                    val second = b.toInt()
                    when {
                        first > 12 -> date(year, second, first)
                        second > 12 -> date(year, first, second)
                        monthBeforeDay && match.groupValues[2] == "/" -> date(year, first, second)
                        else -> date(year, second, first)
                    }
                }
            }
            if (date != null) found[match.range.first] = date
        }
        dayFirst.findAll(line).forEach { match ->
            val (day, month, year) = match.destructured
            Months.number(SearchText.normalize(month))?.let { date(year(year), it, day.toInt()) }?.let { found[match.range.first] = it }
        }
        monthFirst.findAll(line).forEach { match ->
            val (month, day, year) = match.destructured
            Months.number(SearchText.normalize(month))?.let { date(year(year), it, day.toInt()) }?.let { found[match.range.first] = it }
        }
        found.values.map { FoundDay(it, index) }
    }

    private fun year(text: String) = if (text.length == 2) 2000 + text.toInt() else text.toInt()

    private fun date(year: Int, month: Int, day: Int): LocalDate? = try {
        if (year in years) LocalDate.of(year, month, day) else null
    } catch (_: DateTimeException) {
        null
    }

    private val clock = Regex("""(?<![\d.,:/-])([01]?\d|2[0-3])[:.]([0-5]\d)(?![\d.,/-]|\s?(?:TL|₺|€|EUR|kg|%))""")

    /** The first time of day in a line, as minutes after midnight. A dot only counts in the form 08.35. */
    fun time(line: String): Int? = clock.findAll(line).firstOrNull { ':' in it.value || it.groupValues[1].length == 2 }
        ?.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }
}
