package com.baris.screenshotvault

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.baris.screenshotvault.data.vision.PrefsVisualSwitch
import com.baris.screenshotvault.data.vision.VisualSwitch
import com.baris.screenshotvault.data.vision.WorkManagerVisualScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Analysis the user stopped must not come back by itself. */
@RunWith(AndroidJUnit4::class)
class VisualSchedulerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val switch = object : VisualSwitch {
        override var enabled = true
    }
    private val settings = FixedAnalysis()
    private val scheduler = WorkManagerVisualScheduler(context, switch, settings)

    private fun work() = WorkManager.getInstance(context).getWorkInfosForUniqueWork("visual").get()

    @Test
    fun cancelledOrSwitchedOffWorkStaysStopped() {
        scheduler.schedule()
        scheduler.cancel()
        assertTrue(work().all { it.state.isFinished })

        val before = work().map { it.id }.toSet()
        switch.enabled = false
        scheduler.schedule()
        assertTrue(before.containsAll(work().map { it.id }))
    }

    @Test
    fun pausedWorkIsNotAskedFor() {
        val before = work().map { it.id }.toSet()
        settings.paused = true
        scheduler.schedule()
        assertTrue(before.containsAll(work().map { it.id }))
    }

    @Test
    fun theSwitchSurvivesANewInstance() {
        val first = PrefsVisualSwitch(context)
        val original = first.enabled
        try {
            first.enabled = false
            assertEquals(false, PrefsVisualSwitch(context).enabled)
        } finally {
            first.enabled = original
        }
    }
}
