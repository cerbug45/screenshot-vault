package com.baris.screenshotvault.feature.reminder

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.DocumentEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** An event as it is handed to the calendar app. Without a time it lasts the whole of its days. */
data class CalendarEvent(val title: String, val start: LocalDateTime, val end: LocalDateTime, val wholeDay: Boolean, val place: String? = null, val note: String? = null)

/** Null if the document names no day. */
fun calendarEvent(document: DocumentEntity, title: String): CalendarEvent? {
    val day = document.day?.let(LocalDate::ofEpochDay) ?: return null
    val note = document.reference
    val minute = document.minute
    if (minute == null) return CalendarEvent(title, day.atStartOfDay(), (document.endDay?.let(LocalDate::ofEpochDay) ?: day).plusDays(1).atStartOfDay(), true, document.place, note)
    val start = day.atStartOfDay().plusMinutes(minute.toLong())
    return CalendarEvent(title, start, start.plusHours(1), false, document.place, note)
}

/**
 * Opens the calendar app with the event filled in. It is only saved if the user does so there; this app neither reads
 * nor writes the calendar and needs no permission for it.
 */
fun addToCalendar(context: Context, event: CalendarEvent) {
    // A whole day is the same everywhere and therefore given in UTC.
    val zone: ZoneId = if (event.wholeDay) ZoneOffset.UTC else ZoneId.systemDefault()
    val intent = Intent(Intent.ACTION_INSERT)
        .setData(CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, event.title)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.start.atZone(zone).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end.atZone(zone).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, event.wholeDay)
    event.place?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
    event.note?.let { intent.putExtra(CalendarContract.Events.DESCRIPTION, it) }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.calendar_missing, Toast.LENGTH_LONG).show()
    }
}
