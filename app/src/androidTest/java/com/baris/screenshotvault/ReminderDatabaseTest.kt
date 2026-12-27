package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.data.insight.InsightStamps
import com.baris.screenshotvault.data.reminder.ReminderAlarm
import com.baris.screenshotvault.data.reminder.ReminderCenter
import com.baris.screenshotvault.data.reminder.ReminderNotifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    private val dao = database.reminderDao()
    private val stamps = InsightStamps(context)
    private var time = 1_000_000L
    private var alarm: Long? = null
    private val shown = mutableListOf<String>()
    private val center = ReminderCenter(
        dao,
        object : ReminderAlarm {
            override fun set(at: Long) { alarm = at }
            override fun cancel() { alarm = null }
        },
        object : ReminderNotifier {
            override fun show(reminder: ReminderEntity) { shown += reminder.title }
            override fun dismiss(id: Long) = Unit
            override fun isAllowed() = true
        },
        stamps,
    ) { time }

    init { stamps["remindersChecked"] = "0" }

    @After
    fun close() {
        stamps["remindersChecked"] = "0"
        database.close()
    }

    private fun reminder(title: String, dueAt: Long, rule: String = "NONE") = ReminderEntity(title = title, dueAt = dueAt, repeatRule = rule, createdAt = 1)

    @Test
    fun theAlarmIsAlwaysSetForTheNextOne() = runBlocking {
        center.add(reminder("b", 3_000_000))
        center.add(reminder("a", 2_000_000))
        assertEquals(2_000_000L, alarm)
        time = 2_000_500
        center.check()
        center.check()
        assertEquals(listOf("a"), shown)
        assertEquals(3_000_000L, alarm)
        // Overdue ones stay in the list until the user is done with them.
        val open = dao.observeOpen().first()
        assertEquals(listOf("a", "b"), open.map { it.title })
        center.done(open[0].id)
        center.delete(open[1].id)
        assertNull(alarm)
        assertEquals(listOf("a"), dao.observeDone().first().map { it.title })
        center.reopen(open[0].id)
        assertTrue(dao.observeDone().first().isEmpty())
    }

    @Test
    fun whatFellDueWhileTheDeviceWasOffIsShownOnce() = runBlocking {
        val day = 86_400_000L
        center.add(reminder("her gün", time + 1000, "DAILY"))
        time += 3 * day
        center.check()
        assertEquals(listOf("her gün"), shown)
        // It has moved on to its next time by itself.
        assertEquals(1_001_000 + 3 * day, alarm)
        center.done(dao.observeOpen().first().single().id)
        assertEquals(1_001_000 + 4 * day, alarm)
    }
}
