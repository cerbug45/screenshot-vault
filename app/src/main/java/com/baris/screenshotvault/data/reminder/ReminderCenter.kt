package com.baris.screenshotvault.data.reminder

import com.baris.screenshotvault.core.database.ReminderDao
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.insight.RepeatRule
import com.baris.screenshotvault.data.insight.InsightStamps
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Wakes the app once, at about [set]'s time. */
interface ReminderAlarm {
    fun set(at: Long)
    fun cancel()
}

interface ReminderNotifier {
    fun show(reminder: ReminderEntity)
    fun dismiss(id: Long)

    /** False if Android would not show anything, because the user has turned notifications off. */
    fun isAllowed(): Boolean
}

/** Keeps the next alarm in step with the reminders and tells the user about those that fall due. */
@Singleton
class ReminderCenter internal constructor(
    private val dao: ReminderDao,
    private val alarm: ReminderAlarm,
    private val notifier: ReminderNotifier,
    private val stamps: InsightStamps,
    private val now: () -> Long,
) {
    @Inject constructor(dao: ReminderDao, alarm: ReminderAlarm, notifier: ReminderNotifier, stamps: InsightStamps) :
        this(dao, alarm, notifier, stamps, System::currentTimeMillis)

    private val lock = Mutex()

    val isAllowed: Boolean get() = notifier.isAllowed()

    suspend fun add(reminder: ReminderEntity) = then { dao.add(reminder) }

    suspend fun change(id: Long, title: String, dueAt: Long, rule: RepeatRule) = then { dao.change(id, title, dueAt, rule.name) }

    suspend fun delete(id: Long) = then {
        dao.delete(id)
        notifier.dismiss(id)
    }

    /** One that repeats is not over: it moves on to its next time. */
    suspend fun done(id: Long) = then {
        val reminder = dao.find(id) ?: return@then
        val next = reminder.rule.next(reminder.dueAt, maxOf(now(), reminder.dueAt))
        if (next == null) dao.setDone(id, now()) else dao.move(id, next)
        notifier.dismiss(id)
    }

    suspend fun reopen(id: Long) = then { dao.setDone(id, null) }

    /**
     * Called when the alarm goes off, after a restart of the device and whenever the app starts. What fell due since the
     * last time is shown now, so nothing is lost while the device was off.
     */
    suspend fun check() = then {
        val from = stamps[CHECKED]?.toLongOrNull() ?: 0
        val until = now()
        dao.due(from, until).forEach { reminder ->
            notifier.show(reminder)
            // The next time is known now. One without repetition stays, overdue, until the user is done with it.
            reminder.rule.next(reminder.dueAt, until)?.let { dao.move(reminder.id, it) }
        }
        // If the clock was set back, reminders between then and now must not be skipped.
        stamps[CHECKED] = until.toString()
    }

    private val ReminderEntity.rule get() = RepeatRule.entries.firstOrNull { it.name == repeatRule } ?: RepeatRule.NONE

    private suspend fun then(action: suspend () -> Unit) = lock.withLock {
        action()
        val next = dao.nextDue(now())
        if (next == null) alarm.cancel() else alarm.set(next)
    }

    private companion object {
        const val CHECKED = "remindersChecked"
    }
}
