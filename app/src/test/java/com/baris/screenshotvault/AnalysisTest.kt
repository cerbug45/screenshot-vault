package com.baris.screenshotvault

import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.analysis.AnalysisControl
import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.Pace
import com.baris.screenshotvault.data.analysis.readersFor
import com.baris.screenshotvault.data.analysis.workersFor
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.data.ocr.OcrScript
import com.baris.screenshotvault.data.vision.VisualScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalysisTest {
    private val gigabyte = 1024L * 1024 * 1024

    @Test
    fun theDeviceDecidesHowManyImagesAreOpenAtOnce() {
        fun workers(pace: Pace, cores: Int = 8, free: Long = 4 * gigabyte, small: Boolean = false, warm: Boolean = false, saving: Boolean = false) =
            workersFor(pace, cores, free, small, warm, saving)
        assertEquals(2, workers(Pace.BALANCED))
        assertEquals(4, workers(Pace.FAST))
        assertEquals(1, workers(Pace.SAVING))
        assertEquals(1, workers(Pace.BALANCED, cores = 4))
        assertEquals(2, workers(Pace.FAST, cores = 4))
        // Neither a warm device, nor the power saver, nor little memory is worked against.
        assertEquals(1, workers(Pace.FAST, warm = true))
        assertEquals(1, workers(Pace.FAST, saving = true))
        assertEquals(1, workers(Pace.FAST, small = true))
        assertEquals(1, workers(Pace.FAST, free = gigabyte / 4))
        assertEquals(2, workers(Pace.FAST, free = gigabyte / 2))
    }

    @Test
    fun severalProcessesReadWhereThereAreCoresAndMemory() {
        fun readers(pace: Pace, cores: Int = 8, free: Long = 4 * gigabyte, small: Boolean = false, warm: Boolean = false, saving: Boolean = false) =
            readersFor(pace, cores, free, small, warm, saving)
        assertEquals(3, readers(Pace.BALANCED))
        assertEquals(4, readers(Pace.FAST))
        assertEquals(2, readers(Pace.BALANCED, cores = 4))
        assertEquals(1, readers(Pace.BALANCED, cores = 2))
        assertEquals(2, readers(Pace.FAST, warm = true))
        assertEquals(1, readers(Pace.SAVING))
        assertEquals(1, readers(Pace.FAST, saving = true))
        assertEquals(1, readers(Pace.FAST, small = true))
        assertEquals(1, readers(Pace.FAST, free = gigabyte / 4))
        assertEquals(4, readers(Pace.FAST, free = gigabyte + gigabyte / 2))
    }

    private val calls = mutableListOf<String>()
    private val settings = FakeAnalysisSettings()
    private val control = AnalysisControl(
        settings,
        object : OcrScheduler {
            override fun schedule() { calls += "texts" }
            override fun cancel() { calls += "no texts" }
        },
        object : VisualScheduler {
            override fun schedule() { calls += "pictures" }
            override fun cancel() { calls += "no pictures" }
        },
    )

    @Test
    fun pausingStopsAllWorkAndAChangeDoesNotStartItAgain() {
        control.pause()
        assertEquals(listOf("no texts", "no pictures"), calls)
        calls.clear()
        control.setPace(Pace.FAST)
        assertTrue(calls.isEmpty())
        assertTrue(control.choices.value.paused && control.choices.value.pace == Pace.FAST)
        control.resume()
        assertEquals("texts", calls.last())
        assertFalse(settings.paused)
    }

    @Test
    fun aChoiceTakesEffectOnRunningWork() {
        control.setScripts(setOf(OcrScript.LATIN))
        assertEquals(listOf("no texts", "no pictures", "texts"), calls)
        assertEquals(setOf(OcrScript.LATIN), control.choices.value.scripts)
        control.setScripts(null)
        assertEquals(null, control.choices.value.scripts)
    }

    @Test
    fun severalOfOneKindShareTheGateAndTheOtherKindWaits() = runTest {
        val gate = HeavyWorkGate(FakeImportDao(FakeDao()))
        val shared = gate.Shared()
        val events = mutableListOf<String>()
        val both = CompletableDeferred<Unit>()
        launch { shared.enter { events += "a"; both.await() } }
        launch { shared.enter { events += "b"; both.await() } }
        delay(1)
        launch { gate.exclusive { events += "alone" } }
        delay(1)
        assertEquals(listOf("a", "b"), events)
        both.complete(Unit)
        delay(1)
        assertEquals(listOf("a", "b", "alone"), events)
        // One that is stopped while it waits leaves nothing behind.
        val inside = CompletableDeferred<Unit>()
        val holder = launch { gate.exclusive { inside.await() } }
        delay(1)
        launch { shared.enter { events += "never" } }.also { delay(1) }.cancelAndJoin()
        inside.complete(Unit)
        holder.join()
        gate.exclusive { events += "free" }
        assertEquals("free", events.last())
        assertFalse("never" in events)
    }
}

internal class FakeAnalysisSettings : AnalysisSettings {
    override var pace = Pace.BALANCED
    override var paused = false
    override var inBackground = false
    override var scripts: Set<OcrScript>? = null
    override var seenScripts = emptySet<OcrScript>()
}
