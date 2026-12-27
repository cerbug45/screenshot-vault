package com.baris.screenshotvault.data.insight

import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.DocumentWords
import com.baris.screenshotvault.core.insight.Intent
import com.baris.screenshotvault.core.insight.Money
import com.baris.screenshotvault.core.insight.Question
import com.baris.screenshotvault.core.insight.QuestionReader
import com.baris.screenshotvault.core.insight.Spending
import com.baris.screenshotvault.core.text.SearchNames
import com.baris.screenshotvault.core.text.SmartSearch
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/** One statement of an answer. All of them are read off stored facts; there is no free text in them. */
sealed interface Finding {
    data class Images(val count: Int) : Finding

    /** [documents] is how many the sum is made of, [spending] what it is limited to. */
    data class Total(val amounts: List<Money>, val documents: Int, val spending: Spending?) : Finding

    /** Documents among the results in which no amount could be read, so that they are missing from the sum. */
    data class WithoutAmount(val count: Int) : Finding

    /** The same receipt in several images was counted once. */
    data class CountedOnce(val count: Int) : Finding
    data class Day(val day: LocalDate, val minute: Int?) : Finding
    data class Ends(val day: LocalDate) : Finding
    data class Span(val from: LocalDate, val to: LocalDate) : Finding
    data class InCategory(val category: CatalogCategory, val count: Int) : Finding

    /** Nothing fits all of the question; the results leave out [words]. */
    data class LeftOut(val words: String) : Finding
    data object NoDate : Finding
    data object NoAmount : Finding
    data object Nothing : Finding

    /** The question names nothing to look for. */
    data object NotUnderstood : Finding
}

data class Source(val screenshot: Screenshot, val document: DocumentEntity?)

/** [asked] is what was searched for, so that "and how much was that?" can go on from it. */
data class Answer(val findings: List<Finding>, val sources: List<Source>, val more: Int, val asked: Question)

/**
 * Answers questions about the library on the device. It searches like the search screen does, then reads the answer off
 * the documents and analysis results of what was found, and always names the images it comes from.
 */
class ArchiveAssistant @Inject constructor(
    private val repository: ScreenshotRepository,
    private val insights: InsightDao,
    private val names: SearchNames,
) {
    suspend fun answer(text: String, previous: Question?, today: LocalDate = LocalDate.now()): Answer {
        val read = QuestionReader.read(text, today)
        // "Ne kadar tuttu?" says nothing about what: it goes on from the question before.
        val meaning = SmartSearch.parse(read.about, names.wideBook(), today)
        val isEmpty = !meaning.understood && meaning.rest.all { it in DocumentWords.fillers }
        val question = if (isEmpty && read.spending == null && previous != null) {
            read.copy(about = previous.about, latest = read.latest || previous.latest, upcoming = read.upcoming || previous.upcoming, spending = previous.spending)
        } else if (isEmpty) {
            read.copy(about = "")
        } else {
            read
        }
        if (question.about.isBlank() && question.intent == Intent.FIND && !question.latest && !question.upcoming) {
            return Answer(listOf(Finding.NotUnderstood), emptyList(), 0, question)
        }
        val (ids, leftOut) = search(question, today)
        val documents = ids.chunked(CHUNK).flatMap { insights.documentsOf(it) }.associateBy { it.screenshotId }
        val chosen = order(narrow(ids, documents, question), documents, question, today)
        if (chosen.isEmpty()) {
            val found = question.intent == Intent.SUM && ids.isNotEmpty() && question.spending == null
            return Answer(listOf(if (found) Finding.NoAmount else Finding.Nothing), emptyList(), 0, question)
        }
        val findings = listOfNotNull(leftOut?.let { Finding.LeftOut(it) }) + when (question.intent) {
            Intent.FIND -> find(chosen, documents)
            Intent.SUM -> sum(chosen, documents, question.spending)
            Intent.COUNT -> listOf(Finding.Images(chosen.size))
            Intent.WHEN -> days(documents[chosen.first()], question)
            Intent.SUMMARY -> summary(chosen, documents)
        }
        val shown = repository.observeByIds(flowOf(chosen.take(SOURCES))).first().associateBy { it.id }
        return Answer(
            findings, chosen.take(SOURCES).mapNotNull { id -> shown[id]?.let { Source(it, documents[id]) } },
            (chosen.size - SOURCES).coerceAtLeast(0), question,
        )
    }

    /** The images, and the words that had to be left out to find any. */
    private suspend fun search(question: Question, today: LocalDate): Pair<List<Long>, String?> {
        val all = repository.findIds(question.about)
        if (all.isNotEmpty() || question.about.isBlank()) return all to null
        val query = SmartSearch.parse(question.about, names.wideBook(), today)
        if (query.understood) {
            // What is only seen in a picture says less than the kind of document, so it goes before that does.
            val seen = query.concepts.zip(query.conceptWords)
                .filter { (concept, _) -> concept.categories.isEmpty() && concept.subcategories.isEmpty() && concept.documents.isEmpty() }
                .flatMap { it.second }
            for (dropped in listOf(query.rest, query.rest + seen).distinct().filter { it.isNotEmpty() }) {
                val kept = query.tokens.filterNot { it in dropped }
                if (kept.all { it in DocumentWords.fillers }) continue
                val found = repository.findIds(kept.joinToString(" "))
                if (found.isNotEmpty()) return found to query.tokens.filter { it in dropped }.joinToString(" ")
            }
        }
        if (query.period != null && query.words.isNotEmpty()) {
            val found = repository.findIds(query.words.joinToString(" "))
            if (found.isNotEmpty()) return found to query.tokens.filterNot { it in query.words || it in DocumentWords.fillers }.joinToString(" ")
        }
        return emptyList<Long>() to null
    }

    private fun narrow(ids: List<Long>, documents: Map<Long, DocumentEntity>, question: Question): List<Long> {
        if (question.intent != Intent.SUM) return ids
        fun ofTypes(vararg types: DocumentType) = ids.filter { id ->
            documents[id]?.let { doc -> types.any { it.name == doc.type } && (question.spending == null || doc.spending == question.spending.name) } == true
        }
        // A payment or an order is usually for something that has a bill of its own; they only count if there is no bill.
        return ofTypes(DocumentType.RECEIPT, DocumentType.INVOICE).ifEmpty { ofTypes(DocumentType.PAYMENT, DocumentType.ORDER) }.ifEmpty {
            ofTypes(DocumentType.FLIGHT, DocumentType.HOTEL, DocumentType.TRANSPORT, DocumentType.EVENT)
        }
    }

    private fun order(ids: List<Long>, documents: Map<Long, DocumentEntity>, question: Question, today: LocalDate): List<Long> {
        if (question.upcoming) {
            return ids.mapNotNull { id -> documents[id]?.let { it.endDay ?: it.day }?.takeIf { it >= today.toEpochDay() }?.let { id to it } }
                .sortedBy { it.second }.map { it.first }.let { if (question.latest) it.take(1) else it }
        }
        if (!question.latest) return ids
        return ids.filter { documents[it]?.day != null }.maxByOrNull { documents.getValue(it).day!! }?.let(::listOf) ?: ids.take(1)
    }

    private fun find(ids: List<Long>, documents: Map<Long, DocumentEntity>): List<Finding> = buildList {
        add(Finding.Images(ids.size))
        // With a single result there is no doubt which one the details belong to.
        if (ids.size == 1) documents[ids.single()]?.let { doc ->
            doc.day?.let { add(Finding.Day(LocalDate.ofEpochDay(it), doc.minute)) }
            doc.totalMinor?.let { add(Finding.Total(listOf(Money(it, doc.currency)), 1, null)) }
            doc.endDay?.let { add(Finding.Ends(LocalDate.ofEpochDay(it))) }
        }
    }

    private fun sum(ids: List<Long>, documents: Map<Long, DocumentEntity>, spending: Spending?): List<Finding> {
        val all = ids.mapNotNull { documents[it] }
        val (with, without) = all.partition { it.totalMinor != null }
        if (with.isEmpty()) return listOf(Finding.NoAmount)
        val single = with.distinctBy { doc ->
            // Only what is surely the same: without a day or a number two equal amounts may be two purchases.
            if (doc.day == null && doc.reference == null) doc.screenshotId else listOf(doc.merchant?.lowercase(), doc.day, doc.minute, doc.reference, doc.totalMinor, doc.currency)
        }
        val amounts = single.groupBy { it.currency }.map { (currency, docs) -> Money(docs.sumOf { it.totalMinor!! }, currency) }.sortedByDescending { it.minor }
        return listOfNotNull(
            Finding.Total(amounts, single.size, spending),
            Finding.CountedOnce(with.size - single.size).takeIf { it.count > 0 },
            Finding.WithoutAmount(without.size).takeIf { it.count > 0 },
        )
    }

    private fun days(document: DocumentEntity?, question: Question): List<Finding> {
        val day = document?.day
        val end = document?.endDay
        if (day == null && end == null) return listOf(Finding.NoDate)
        val ends = end?.let { Finding.Ends(LocalDate.ofEpochDay(it)) }
        val on = day?.let { Finding.Day(LocalDate.ofEpochDay(it), document.minute) }
        return listOfNotNull(on.takeUnless { question.upcoming && ends != null }, ends)
    }

    private suspend fun summary(ids: List<Long>, documents: Map<Long, DocumentEntity>): List<Finding> {
        val images = ids.chunked(CHUNK).flatMap { repository.observeByIds(flowOf(it)).first() }
        val days = ids.mapNotNull { documents[it]?.day }
        val money = sum(narrow(ids, documents, Question(Intent.SUM, "", latest = false, upcoming = false, spending = null)), documents, null)
        return listOf(Finding.Images(ids.size)) +
            images.mapNotNull { it.category }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(4).map { Finding.InCategory(it.key, it.value) } +
            listOfNotNull(if (days.size > 1) Finding.Span(LocalDate.ofEpochDay(days.min()), LocalDate.ofEpochDay(days.max())) else null) +
            money.filter { it != Finding.NoAmount }
    }

    private companion object {
        const val SOURCES = 12
        const val CHUNK = 500
    }
}
