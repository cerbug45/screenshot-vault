package com.baris.screenshotvault.core.insight

import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.TripEntity
import com.baris.screenshotvault.core.database.TripItemEntity

/** What has to be written so that the stored trips match the travel documents. A new trip has the id 0. */
data class TripPlan(val changed: List<Pair<TripEntity, List<Long>>>, val obsolete: List<Long>)

/** Gathers tickets, bookings and events that are close together in time into trips. */
object Trips {
    val types = listOf(DocumentType.FLIGHT, DocumentType.HOTEL, DocumentType.TRANSPORT, DocumentType.EVENT)
    private val event = DocumentType.EVENT.name

    /** Where a trip leads, or null if no document says so. */
    fun destination(documents: List<DocumentEntity>): String? {
        val sorted = documents.sortedWith(compareBy({ it.day }, { it.minute ?: 0 }))
        val home = sorted.firstNotNullOfOrNull { doc -> doc.place?.let(Airports::origin) }
        return sorted.firstNotNullOfOrNull { doc -> doc.place?.let(Airports::destination)?.takeIf { it != home } }
            ?: sorted.firstOrNull { it.type == DocumentType.HOTEL.name }?.merchant
    }

    /**
     * [items] are all stored ones, those the user took out included. A trip keeps its id as long as one of its documents
     * is left, and one the user has edited keeps its name and days whatever is found.
     */
    fun plan(documents: List<DocumentEntity>, trips: List<TripEntity>, items: List<TripItemEntity>, unnamed: String): TripPlan {
        val dated = documents.filter { doc -> doc.day != null && types.any { it.name == doc.type } }
        val removed = items.filter { it.isRemoved }.map { it.tripId to it.screenshotId }.toSet()
        val inTrip = items.filterNot { it.isRemoved }.groupBy({ it.screenshotId }, { it.tripId })
        val byId = trips.associateBy { it.id }
        val used = mutableSetOf<Long>()
        val changed = DayGroups.of(dated.map { it.day!! to maxOf(it.day, it.endDay ?: 0) }).mapNotNull { indices ->
            val group = indices.map { dated[it] }
            // A concert at home is no trip.
            if (group.all { it.type == event }) return@mapNotNull null
            val start = group.minOf { it.day!! }
            val end = group.maxOf { maxOf(it.day!!, it.endDay ?: 0) }
            val old = group.flatMap { inTrip[it.screenshotId].orEmpty() }.firstOrNull { it in byId && it !in used }?.let(byId::getValue)
                ?: trips.firstOrNull { it.isEdited && it.id !in used && it.startDay <= end && start <= it.endDay }
            val members = group.map { it.screenshotId }.filterNot { old != null && (old.id to it) in removed }
            if (members.isEmpty()) return@mapNotNull null
            val name = destination(group) ?: unnamed
            old?.let { used += it.id }
            val trip = when {
                old == null -> TripEntity(name = name, startDay = start, endDay = end)
                old.isEdited -> old
                else -> old.copy(name = name, startDay = start, endDay = end)
            }
            trip to members
        }
        // What the user has made or changed is never taken away, nor is a trip they have put something into.
        val kept = items.filter { !it.isRemoved && it.source == com.baris.screenshotvault.domain.model.TagSource.USER }.map { it.tripId }.toSet()
        return TripPlan(changed, trips.filter { !it.isEdited && it.id !in used && it.id !in kept }.map { it.id })
    }
}
