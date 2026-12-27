package com.baris.screenshotvault.core.insight

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

/** A span of days, both ends included. */
data class Period(val from: LocalDate, val to: LocalDate) {
    operator fun contains(day: LocalDate) = !day.isBefore(from) && !day.isAfter(to)

    companion object {
        fun month(month: YearMonth) = Period(month.atDay(1), month.atEndOfMonth())
        fun year(year: Int) = Period(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
    }
}

/** Understands when something was: "geçen ay", "last week", "vor 3 Tagen", "março 2026". */
object PeriodReader {
    /** [size] words of the query make up [period]. */
    data class Match(val size: Int, val period: Period)

    private enum class Unit { DAY, WEEK, MONTH, YEAR }

    private fun of(unit: Unit, back: Long, today: LocalDate): Period = when (unit) {
        Unit.DAY -> today.minusDays(back).let { Period(it, it) }
        Unit.WEEK -> today.minusWeeks(back).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { Period(it, it.plusDays(6)) }
        Unit.MONTH -> Period.month(YearMonth.from(today).minusMonths(back))
        Unit.YEAR -> Period.year(today.year - back.toInt())
    }

    private class Fixed(val unit: Unit, val back: Long, phrases: String) {
        val phrases = phrases.split(',').map { it.split(' ') }
    }

    // Spelled as SearchText.normalize leaves them. Longer phrases are tried first.
    private val fixed = listOf(
        Fixed(Unit.DAY, 0, "bugun,bugunku,today,heute,aujourd hui,hoy,hoje,hari ini"),
        Fixed(Unit.DAY, 1, "dun,dunku,yesterday,gestern,hier,ayer,ontem,kemarin"),
        Fixed(Unit.WEEK, 0, "bu hafta,bu haftaki,this week,diese woche,cette semaine,esta semana,minggu ini"),
        Fixed(Unit.WEEK, 1, "gecen hafta,gecen haftaki,last week,letzte woche,semaine derniere,la semaine derniere,semana pasada,la semana pasada,semana passada,minggu lalu"),
        Fixed(Unit.MONTH, 0, "bu ay,bu ayki,this month,diesen monat,dieser monat,ce mois,ce mois ci,este mes,bulan ini"),
        Fixed(Unit.MONTH, 1, "gecen ay,gecen ayki,last month,letzten monat,letzter monat,mois dernier,le mois dernier,mes pasado,el mes pasado,mes passado,bulan lalu"),
        Fixed(Unit.YEAR, 0, "bu yil,bu yilki,bu sene,this year,dieses jahr,cette annee,este ano,tahun ini"),
        Fixed(Unit.YEAR, 1, "gecen yil,gecen yilki,gecen sene,last year,letztes jahr,annee derniere,l annee derniere,ano pasado,el ano pasado,ano passado,tahun lalu"),
    ).flatMap { entry -> entry.phrases.map { it to entry } }.sortedByDescending { it.first.size }

    private val units = mapOf(
        Unit.DAY to "gun,gunde,gundur,day,days,tag,tage,tagen,jour,jours,dia,dias,hari",
        Unit.WEEK to "hafta,haftada,week,weeks,woche,wochen,semaine,semaines,semana,semanas,minggu",
        Unit.MONTH to "ay,ayda,month,months,monat,monate,monaten,mois,mes,meses,bulan",
        Unit.YEAR to "yil,yilda,sene,year,years,jahr,jahre,jahren,an,ans,ano,anos,tahun",
    ).flatMap { (unit, words) -> words.split(',').map { it to unit } }.toMap()

    private val lastWords = "son,last,past,letzte,letzten,derniers,dernieres,ultimos,ultimas,ultimo".split(',').toSet()
    private val lastAfter = "terakhir,derniers,dernieres".split(',').toSet()
    private val agoAfter = "once,onceki,ago,lalu".split(',').toSet()
    private val agoBefore = "vor,hace,ha,depuis".split(',').toSet()

    /** Turkish puts endings on months and years: "aralıkta", "2025'te" (two words by now). */
    private val endings = setOf("", "da", "de", "ta", "te", "dan", "den", "tan", "ten", "daki", "deki", "taki", "teki", "in", "nin")
    private val years = 1990..2100

    fun at(tokens: List<String>, index: Int, today: LocalDate): Match? {
        fun token(offset: Int) = tokens.getOrNull(index + offset)
        fixed.firstOrNull { (phrase, _) -> phrase.indices.all { token(it) == phrase[it] } }
            ?.let { (phrase, entry) -> return Match(phrase.size, of(entry.unit, entry.back, today)) }

        // "son 30 gün", "last 2 weeks", "2 derniers mois", "30 hari terakhir"
        val first = token(0) ?: return null
        val number = first.toIntOrNull()?.takeIf { it in 1..999 }
        val second = token(1)?.toIntOrNull()?.takeIf { it in 1..999 }
        fun span(count: Int, unit: Unit) = Period(
            when (unit) {
                Unit.DAY -> today.minusDays(count - 1L)
                Unit.WEEK -> today.minusWeeks(count.toLong()).plusDays(1)
                Unit.MONTH -> today.minusMonths(count.toLong()).plusDays(1)
                Unit.YEAR -> today.minusYears(count.toLong()).plusDays(1)
            },
            today,
        )
        if (first in lastWords && second != null) units[token(2)]?.let { return Match(3, span(second, it)) }
        if (first in agoBefore && second != null) units[token(2)]?.let { return Match(3, of(it, second.toLong(), today)) }
        if (number != null) {
            units[token(1)]?.let { unit ->
                if (token(2) in agoAfter) return Match(3, of(unit, number.toLong(), today))
                if (token(2) in lastAfter) return Match(3, span(number, unit))
            }
            if (token(1) in lastAfter) units[token(2)]?.let { return Match(3, span(number, it)) }
        }
        return month(tokens, index, today) ?: year(first)?.let { year ->
            // "2026 aralık"
            monthOf(token(1))?.let { return Match(2 + endingAt(tokens, index + 2), Period.month(YearMonth.of(year, it))) }
            Match(1 + endingAt(tokens, index + 1), Period.year(year))
        }
    }

    private fun month(tokens: List<String>, index: Int, today: LocalDate): Match? {
        val month = monthOf(tokens[index]) ?: return null
        val of = if (tokens.getOrNull(index + 1) in setOf("de", "ayi", "ayinda")) 1 else 0
        val year = tokens.getOrNull(index + 1 + of)?.let { year(it) }
        if (year != null) {
            val size = 2 + of
            return Match(size + endingAt(tokens, index + size), Period.month(YearMonth.of(year, month)))
        }
        // Without a year it is the last one that has begun.
        val now = YearMonth.from(today)
        val last = YearMonth.of(today.year, month).let { if (it.isAfter(now)) it.minusYears(1) else it }
        return Match(if (of == 1 && tokens[index + 1] != "de") 2 else 1, Period.month(last))
    }

    private fun monthOf(token: String?): Int? = token?.let { word ->
        Months.fullName(word) ?: endings.firstNotNullOfOrNull { ending ->
            if (ending.isEmpty() || !word.endsWith(ending)) null else Months.fullName(word.removeSuffix(ending))
        }
    }

    private fun year(token: String): Int? = token.takeIf { it.length == 4 }?.toIntOrNull()?.takeIf { it in years }

    private fun endingAt(tokens: List<String>, index: Int) = if (tokens.getOrNull(index)?.let { it.isNotEmpty() && it in endings } == true) 1 else 0
}
