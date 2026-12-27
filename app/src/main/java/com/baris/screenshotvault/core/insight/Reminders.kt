package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.ProductEntity
import com.baris.screenshotvault.core.database.ReminderEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Stored by name: never rename. */
enum class RepeatRule {
    NONE, DAILY, WEEKLY, MONTHLY, YEARLY;

    /**
     * The first time after [now] that keeps the day and hour of [dueAt]. Counted from [dueAt] and not from one time to the
     * next: the 31st would otherwise become the 28th for good after one February.
     */
    fun next(dueAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (this == NONE) return null
        val start = Instant.ofEpochMilli(dueAt).atZone(zone)
        var step = 1L
        while (true) {
            val time = when (this) {
                NONE -> return null
                DAILY -> start.plusDays(step)
                WEEKLY -> start.plusWeeks(step)
                MONTHLY -> start.plusMonths(step)
                YEARLY -> start.plusYears(step)
            }.toInstant().toEpochMilli()
            if (time > now) return time
            step++
        }
    }
}

/** What a suggestion is about. */
enum class ReminderReason { WARRANTY, DUE, DEPARTURE, STAY, EVENT, APPOINTMENT, EXPIRY }

/** Not a reminder yet: the user decides. [day] is what it is about, [at] when it would remind. */
data class ReminderIdea(val key: String, val reason: ReminderReason, val name: String?, val day: LocalDate, val at: LocalDateTime, val imageId: Long?, val productId: Long?)

/** Finds days worth being reminded of in documents and products. */
object ReminderIdeas {
    private val morning = LocalTime.of(9, 0)
    private val evening = LocalTime.of(18, 0)

    /** [taken] are the keys of suggestions that were turned down. Images and products that have a reminder in [existing], done or not, are left out. */
    fun of(documents: List<DocumentEntity>, products: List<ProductEntity>, existing: List<ReminderEntity>, taken: Set<String>, now: LocalDateTime): List<ReminderIdea> {
        val images = existing.mapNotNull { it.screenshotId }.toSet()
        val owned = existing.mapNotNull { it.productId }.toSet()
        val fromDocuments = documents.filter { it.screenshotId !in images }.mapNotNull { document(it, now) }
        val fromProducts = products.filter { it.id !in owned }.mapNotNull { product ->
            val end = Products.warrantyEnd(product.day?.let(LocalDate::ofEpochDay), product.warrantyMonths) ?: return@mapNotNull null
            idea("product:${product.id}", ReminderReason.WARRANTY, product.name, end, end.minusDays(14).atTime(morning), now, product.screenshotId, product.id)
        }
        return (fromDocuments + fromProducts).filter { it.key !in taken }.sortedBy { it.day }
    }

    /** The one thing about [document] worth a reminder, if its day has not passed. */
    fun document(document: DocumentEntity, now: LocalDateTime): ReminderIdea? {
        val day = document.day?.let(LocalDate::ofEpochDay)
        val end = document.endDay?.let(LocalDate::ofEpochDay)
        val name = document.place ?: document.merchant
        fun of(reason: ReminderReason, about: LocalDate?, at: LocalDateTime?) =
            if (about == null || at == null) null else idea("doc:${document.screenshotId}", reason, name, about, at, now, document.screenshotId, null)
        // The evening before is early enough to pack, and late enough not to be forgotten again.
        val before = day?.minusDays(1)?.atTime(evening)
        return when (DocumentType.entries.firstOrNull { it.name == document.type }) {
            DocumentType.WARRANTY -> of(ReminderReason.WARRANTY, end, end?.minusDays(14)?.atTime(morning))
            DocumentType.INVOICE -> of(ReminderReason.DUE, end, end?.minusDays(1)?.atTime(morning))
            DocumentType.IDENTITY -> of(ReminderReason.EXPIRY, end, end?.minusDays(60)?.atTime(morning))
            DocumentType.FLIGHT, DocumentType.TRANSPORT -> of(ReminderReason.DEPARTURE, day, before)
            DocumentType.HOTEL -> of(ReminderReason.STAY, day, before)
            DocumentType.EVENT -> of(ReminderReason.EVENT, day, before)
            DocumentType.APPOINTMENT -> of(ReminderReason.APPOINTMENT, day, before)
            else -> null
        }
    }

    private fun idea(
        source: String, reason: ReminderReason, name: String?, day: LocalDate, at: LocalDateTime, now: LocalDateTime, image: Long?, product: Long?,
    ): ReminderIdea? {
        if (day.isBefore(now.toLocalDate())) return null
        // Close to the day the usual time has passed; then as soon as it still helps.
        val time = if (at.isAfter(now)) at else now.plusHours(1).withMinute(0).withSecond(0).withNano(0)
        // The day is part of the key: a corrected date is a new suggestion.
        return ReminderIdea("reminder:$source:$day", reason, name, day, time, image, product)
    }
}
