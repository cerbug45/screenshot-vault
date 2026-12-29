package com.baris.screenshotvault

import android.app.ActivityManager
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.ocr.MlKitOcrEngine
import com.baris.screenshotvault.data.ocr.ScriptPlan
import com.baris.screenshotvault.data.ocr.SharedOcrEngine
import com.baris.screenshotvault.domain.model.ImportError
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** The processes that read text next to the app. */
@RunWith(AndroidJUnit4::class)
class ReadersTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = FixedAnalysis()
    private val plan = ScriptPlan(settings, { listOf("tr-TR") }, NothingPostponed)
    private val local = MlKitOcrEngine(AndroidImageStore(context), plan)
    private val engine = SharedOcrEngine(context, local, plan)

    @After
    fun release() = engine.release()

    private fun readers() = context.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty().filter { ":reader" in it.processName }

    private fun image(name: String, vararg lines: String) = textImage(context, "$name.png", lines.toList())

    @Test
    fun severalProcessesReadWhatOneWouldRead() = runBlocking {
        val images = listOf(image("readers-1", "Order number 48213"), image("readers-2", "Teşekkür ederiz"), image("readers-3", "Meeting tomorrow"))
        val alone = images.map { local.recognize(it) }
        assertTrue(alone.all { it.isNotEmpty() })
        var told = 0
        assertEquals(alone, images.map { async { engine.recognize(it) { synchronized(images) { told++ } } } }.awaitAll())
        assertEquals("each text is handed over as soon as it is there", 3, told)
        assertEquals(3, readers().size)
    }

    @Test
    fun aScriptFoundInAnotherProcessIsNotedHere() = runBlocking {
        assertTrue("서울" in engine.recognize(image("readers-ko", "서울 날씨 정보", "감사합니다")))
        assertEquals(setOf(com.baris.screenshotvault.data.ocr.OcrScript.KOREAN), settings.seenScripts)
    }

    @Test
    fun whatIsWrongWithAnImageComesBack() = runBlocking {
        try {
            engine.recognize("file://${File(context.cacheDir, "gone.png")}")
            fail("read an image that is not there")
        } catch (e: ImageStoreException) {
            assertEquals(ImportError.INACCESSIBLE, e.error)
        }
        // The reader is fine and takes the next one.
        assertTrue("48213" in engine.recognize(image("readers-next", "Order number 48213")))
        assertEquals(1, readers().size)
    }

    @Test
    fun aReaderThatDiesIsReplaced() = runBlocking {
        val uri = image("readers-dies", "Order number 48213")
        engine.recognize(uri)
        val before = readers().single()
        Process.killProcess(before.pid)
        assertTrue("48213" in engine.recognize(uri))
        assertTrue(readers().none { it.pid == before.pid })
    }

    @Test
    fun stoppingDoesNotWaitForTheWholeImage() = runBlocking {
        val long = textImage(context, "readers-long.png", (1..120).map { "Line $it of a very long conversation" })
        engine.recognize(image("readers-warm", "Order number 48213"))
        val job = launch { engine.recognize(long) }
        delay(300)
        withTimeout(60_000) { job.cancelAndJoin() }
        assertTrue("48213" in engine.recognize(image("readers-after", "Order number 48213")))
        assertEquals(1, readers().size)
    }

    @Test
    fun theProcessesGoWhenThereIsNothingToRead() = runBlocking {
        engine.recognize(image("readers-go", "Order number 48213"))
        engine.release()
        withTimeout(20_000) { while (readers().isNotEmpty()) delay(100) }
    }
}
