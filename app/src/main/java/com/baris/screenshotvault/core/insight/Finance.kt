package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.database.DocumentEntity
import java.time.LocalDate
import java.time.YearMonth

/** What was spent in one currency. Different currencies are never added up. */
data class CurrencyReport(
    val currency: String?,
    val total: Long,
    val tax: Long,
    val byCategory: List<Pair<Spending, Long>>,
    /** One amount for each month of the year, or an empty list for a report on a single month. */
    val byMonth: List<Long>,
)

data class FinanceReport(
    val currencies: List<CurrencyReport>,
    /** Each purchase once, the latest first. */
    val documents: List<DocumentEntity>,
    /** Bills without a readable amount; they are not in the totals. */
    val withoutAmount: List<DocumentEntity>,
)

/** Adds up what receipts and invoices say. */
object Finance {
    val types = listOf(DocumentType.RECEIPT, DocumentType.INVOICE)

    /** The same purchase in several images counts once. Without a day or number two equal amounts may be two purchases. */
    fun unique(documents: List<DocumentEntity>): List<DocumentEntity> = documents.distinctBy { doc ->
        if (doc.day == null && doc.reference == null) doc.screenshotId
        else listOf(doc.merchant?.lowercase(), doc.day, doc.minute, doc.reference, doc.totalMinor, doc.currency)
    }

    fun spending(document: DocumentEntity): Spending = Spending.entries.firstOrNull { it.name == document.spending } ?: Spending.OTHER

    /** Documents without a date belong to no period, see [undated]. */
    fun report(documents: List<DocumentEntity>, period: Period): FinanceReport {
        val inside = documents.filter { doc -> doc.day?.let { LocalDate.ofEpochDay(it) in period } == true }
        val (with, without) = inside.partition { it.totalMinor != null }
        val counted = unique(with).sortedWith(compareByDescending<DocumentEntity> { it.day }.thenByDescending { it.minute ?: 0 }.thenByDescending { it.screenshotId })
        val wholeYear = YearMonth.from(period.from) != YearMonth.from(period.to)
        val currencies = counted.groupBy { it.currency }.map { (currency, docs) ->
            CurrencyReport(
                currency, docs.sumOf { it.totalMinor!! }, docs.sumOf { it.taxMinor ?: 0 },
                docs.groupBy(::spending).mapValues { (_, group) -> group.sumOf { it.totalMinor!! } }.toList().sortedByDescending { it.second },
                if (!wholeYear) emptyList() else (1..12).map { month -> docs.filter { LocalDate.ofEpochDay(it.day!!).monthValue == month }.sumOf { it.totalMinor!! } },
            )
        }.sortedByDescending { it.total }
        return FinanceReport(currencies, counted, without)
    }

    fun undated(documents: List<DocumentEntity>): List<DocumentEntity> = documents.filter { it.day == null }
}
