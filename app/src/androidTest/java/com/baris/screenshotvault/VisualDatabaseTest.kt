package com.baris.screenshotvault

import android.graphics.Rect
import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.data.category.analyse
import com.baris.screenshotvault.data.vision.PrintProcessor
import android.graphics.Bitmap
import android.net.Uri
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.core.database.AnalysisResult
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.MIGRATION_5_6
import com.baris.screenshotvault.core.database.MIGRATION_6_7
import com.baris.screenshotvault.core.database.MIGRATION_7_8
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.vision.VisualAnalyzer
import com.baris.screenshotvault.data.vision.VisualLabel
import com.baris.screenshotvault.data.vision.VisualProcessor
import com.baris.screenshotvault.data.vision.VisualSwitch
import com.baris.screenshotvault.data.vision.visualLabel
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisualDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context)
        .setDriver(BundledSQLiteDriver())
        .addCallback(BuiltInCategories)
        .build()
    private val dao = database.screenshotDao()

    private var answer: suspend () -> List<VisualLabel> = { listOf(visualLabel("Cat", 0.95f, 118)) }
    private val sizes = mutableListOf<Pair<Int, Int>>()
    private val analyzer = object : VisualAnalyzer {
        override suspend fun analyze(bitmap: Bitmap): List<VisualLabel> {
            sizes += bitmap.width to bitmap.height
            return answer()
        }
        override fun release() = Unit
    }
    private val switch = object : VisualSwitch {
        override var enabled = true
    }
    private val prints = PrintProcessor(database.insightDao(), AndroidImageStore(context), HeavyWorkGate(database.importDao()))
    private val processor = newProcessor()

    /** A second one stands for the app after it was closed and opened again. */
    private fun newProcessor() =
        VisualProcessor(dao, AndroidImageStore(context), analyzer, HeavyWorkGate(database.importDao()), switch, prints)

    @After
    fun close() = database.close()

    @Test
    fun whatWasSeenIsKeptAndUnsureImagesAreOffered() = runBlocking {
        val sure = add(textImage(context, "seen1.png", listOf("a")), "COMPLETED")
        val unsure = add(textImage(context, "seen2.png", listOf("b")), "COMPLETED")
        answer = { listOf(visualLabel("Couch", 0.81f, 1), visualLabel("Lamp", 0.4f, 2)) }
        processor.run(10)
        assertEquals("couch:81", database.insightDao().observeVisual(unsure).first()?.labels)
        assertEquals(listOf(unsure, sure), database.insightDao().observeUncertain(0.65f, 10).first())
        // What the user files is settled, whatever analysis thinks.
        dao.writeCategory(sure, CatalogCategory.OTHER.id, manual = true)
        assertEquals(listOf(unsure), database.insightDao().observeUncertain(0.65f, 10).first())
    }

    private suspend fun add(uri: String, status: String = "FAILED") = dao.insert(
        ScreenshotEntity(
            uri = uri, sourceId = null, displayName = "photo.png", mimeType = "image/png", fileSize = 1, width = 1,
            height = 1, dateAdded = 1, dateModified = 1, indexedAt = null, extractedText = "", categoryId = null,
            categoryIsManual = false, isFavorite = true, ocrStatus = status, ocrError = null, contentHash = uri,
        ),
    )

    private fun picture(name: String) = textImage(context, name, listOf("x"))

    private suspend fun isLookedAt(id: Long) = dao.imageTags(id).any { it.key == "visual_cat" }

    private suspend fun failed() = dao.observeVisualCounts(VisualMapper.VERSION).first().failed

    @Test
    fun analysisIsRepeatableAndKeepsWhatTheUserDecided() = runBlocking {
        val id = add(picture("visual-a.png"))
        dao.addUserTag(id, "Mine")
        assertEquals(false, processor.run(10))
        val cat = dao.imageTags(id).single { it.key == "visual_cat" }
        assertEquals(Subcategory.PEOPLE_PETS_PET.id, dao.findById(id)!!.subcategoryId)

        // Text analysis replacing its own tags leaves the visual ones.
        dao.deleteAutomaticTags(id)
        assertEquals(2, dao.imageTags(id).size)

        // A removed tag stays removed when the image is looked at again, and nothing is doubled.
        dao.setTagState(id, cat.tagId, true)
        dao.forgetVisual(id)
        processor.run(10)
        val tags = dao.imageTags(id)
        assertEquals(2, tags.size)
        assertTrue(tags.single { it.key == "visual_cat" }.isRemoved)
        assertTrue(dao.findById(id)!!.isFavorite)
    }

    @Test
    fun aCategoryChosenByTheUserStays() = runBlocking {
        val id = add(picture("visual-b.png"))
        dao.writeCategory(id, 1, manual = true)
        processor.run(10)
        assertEquals(1L, dao.findById(id)!!.categoryId)
        assertNull(dao.findById(id)!!.subcategoryId)
    }

    @Test
    fun interruptedWorkResumesAndABrokenImageDoesNotBlockOthers() = runBlocking {
        val good = add(picture("visual-c.png"))
        val missing = add("file:///does/not/exist.png")
        answer = { throw CancellationException("stopped") }
        runCatching { processor.run(10) }
        assertTrue(good in dao.visualQueue(VisualMapper.VERSION, 3, 10))

        answer = { listOf(visualLabel("Cat", 0.95f, 118)) }
        repeat(4) { processor.run(10) }
        assertEquals(emptyList<Long>(), dao.visualQueue(VisualMapper.VERSION, 3, 10))
        assertTrue(dao.imageTags(good).any { it.key == "visual_cat" })
        assertTrue(dao.imageTags(missing).isEmpty())
    }

    @Test
    fun anImageOutOfReachIsNotGivenUp() = runBlocking {
        val uri = picture("visual-f.png")
        val file = File(Uri.parse(uri).path!!)
        val away = File(file.path + ".away")
        assertTrue(file.renameTo(away))
        val id = add(uri)
        // More often than a failing image is tried.
        repeat(5) { assertEquals(false, processor.run(10)) }
        assertEquals(1, failed())

        assertTrue(away.renameTo(file))
        processor.run(10)
        assertEquals("it waits to be asked for", false, isLookedAt(id))
        newProcessor().run(10)
        assertTrue("the app was opened again", isLookedAt(id))
        assertEquals(0, failed())
    }

    @Test
    fun theUserCanHaveFailedImagesLookedAtAgain() = runBlocking {
        val id = add(picture("visual-g.png"))
        answer = { throw IllegalStateException("model") }
        repeat(5) { processor.run(10) }
        assertEquals(emptyList<Long>(), dao.visualQueue(VisualMapper.VERSION, 3, 10))
        assertEquals(1, failed())

        answer = { listOf(visualLabel("Cat", 0.95f, 118)) }
        dao.retryFailedVisual()
        assertEquals(1, dao.untriedVisualCount(VisualMapper.VERSION))
        processor.run(10)
        assertTrue(isLookedAt(id))
        assertEquals(0, failed())
    }

    @Test
    fun workLeftByADeadProcessIsResumedButNotForever() = runBlocking {
        val once = add(picture("visual-h.png"))
        val always = add(picture("visual-i.png"))
        dao.claimVisual(once, VisualMapper.VERSION)
        repeat(3) { dao.claimVisual(always, VisualMapper.VERSION) }

        newProcessor().run(10)

        assertTrue(isLookedAt(once))
        assertEquals(false, isLookedAt(always))
        assertEquals(1, failed())
    }

    @Test
    fun aPauseSaysThatMoreIsWaiting() = runBlocking {
        repeat(3) { add(picture("visual-j$it.png")) }
        var looked = 0
        answer = {
            looked++
            emptyList()
        }
        assertEquals(true, processor.run(10) { looked == 2 })
        assertEquals(2, looked)
        assertEquals(1, dao.untriedVisualCount(VisualMapper.VERSION))
        assertEquals(false, processor.run(10))
        assertEquals(3, looked)
    }

    @Test
    fun textIsReadBeforePicturesAreLookedAt() = runBlocking {
        val id = add(picture("visual-k.png"))
        val unread = add("file:///visual/unread.png", status = "PENDING")
        assertEquals(false, processor.run(10))
        assertEquals(false, isLookedAt(id))

        dao.deleteById(unread)
        processor.run(10)
        assertTrue(isLookedAt(id))
    }

    @Test
    fun textThatArrivesDuringABatchGoesFirst() = runBlocking {
        repeat(3) { add(picture("visual-n$it.png")) }
        var looked = 0
        answer = {
            looked++
            add("file:///visual/unread.png", status = "PENDING")
            emptyList()
        }
        assertEquals(false, processor.run(10))
        assertEquals(1, looked)
        assertEquals(2, dao.untriedVisualCount(VisualMapper.VERSION))
    }

    @Test
    fun aPictureOfAScreenIsNotFiledByWhatItShows() = runBlocking {
        // The system's photo picker passes on a number instead of the name, so only the picture can tell.
        val id = add(picture("visual-l.png"), status = "COMPLETED")
        answer = { listOf(visualLabel("Screenshot", 0.93f, 121), visualLabel("Cat", 0.95f, 118)) }
        processor.run(10)
        assertEquals(ContentFormat.SCREENSHOT, dao.findById(id)!!.contentFormat)
        // There is no picture in it, so nothing is said about it either.
        assertFalse(isLookedAt(id))
        assertEquals("@share:0", dao.visualResult(id)?.labels)

        // Its text is analysed later, by the name alone. That must not turn it into a photo of a cat.
        assertTrue(dao.applyAnalysis(id, "", AnalysisResult(null, null, null, ContentFormat.UNKNOWN, emptyList(), 1)))
        assertEquals(ContentFormat.SCREENSHOT, dao.findById(id)!!.contentFormat)
        assertNull(dao.findById(id)!!.categoryId)
    }

    /** A screen with a picture on it that runs from [top] to [bottom], out of 2,000. */
    private suspend fun screen(name: String, text: String, top: Int, bottom: Int): Long {
        val id = add(paintedImage(context, name, 900, 2_000, Rect(60, top, 840, bottom)), "COMPLETED")
        dao.fillContentFormat(id, ContentFormat.SCREENSHOT)
        dao.saveText(id, text, SearchText.indexBody(text), 1)
        assertTrue(dao.applyAnalysis(id, text, AnalysisResult(null, null, null, ContentFormat.SCREENSHOT, emptyList(), CategoryClassifier.VERSION)))
        return id
    }

    @Test
    fun aPictureInAScreenCountsTogetherWithTheText() = runBlocking {
        val meals = screen("inner-a.png", "Meals\nMonday\nPizza", 300, 900)
        answer = { listOf(visualLabel("Food", 0.95f, 1), visualLabel("Cuisine", 0.9f, 2)) }
        processor.run(10)
        // Only the picture was looked at, not the screen around it.
        val (width, height) = sizes.single()
        assertEquals(780f / 600f, width / height.toFloat(), 0.1f)
        assertEquals(CatalogCategory.FOOD.id, dao.findById(meals)!!.categoryId)
        assertTrue(dao.imageTags(meals).any { it.key == "visual_food" })
        assertEquals(listOf("food" to 95, "cuisine" to 90), StoredLabels.inside(dao.visualResult(meals)?.labels))

        // The same picture next to words about nothing in particular says nothing.
        val other = screen("inner-b.png", "Monday\nNext\nBack\nSettings and one more line of words that go on and on", 300, 900)
        processor.run(10)
        assertNull(dao.findById(other)!!.categoryId)
        // Asked for again, the answer stays the same: the text is judged together with what was seen.
        assertTrue(dao.applyAnalysis(meals, "Meals\nMonday\nPizza", analyse(AndroidImageStore(context), dao.findById(meals)!!, labels = dao.visualResult(meals)?.labels)))
        assertEquals(CatalogCategory.FOOD.id, dao.findById(meals)!!.categoryId)
    }

    @Test
    fun aScreenThatIsOnePictureIsFiledByIt() = runBlocking {
        answer = { listOf(visualLabel("Dog", 0.96f, 1)) }
        val story = screen("inner-c.png", "20:14", 200, 1_800)
        processor.run(10)
        assertEquals(Subcategory.PEOPLE_PETS_PET.id, dao.findById(story)!!.subcategoryId)
        val chat = screen("inner-d.png", "20:14", 300, 700)
        processor.run(10)
        assertNull(dao.findById(chat)!!.categoryId)
    }

    @Test
    fun screensFromBeforeAreLookedAtAgainAndPhotosAreNot() = runBlocking {
        val screen = screen("inner-e.png", "20:14", 300, 700)
        val photo = add(picture("inner-f.png"), "COMPLETED")
        dao.fillContentFormat(photo, ContentFormat.CAMERA_PHOTO)
        listOf(screen, photo).forEach {
            dao.claimVisual(it, 1)
            dao.setVisualLabels(it, "cat:95")
            dao.finishVisual(it, 1, null, null)
        }
        answer = { listOf(visualLabel("Food", 0.95f, 1)) }
        processor.run(10)
        assertEquals("only the picture in the screen", 1, sizes.size)
        assertTrue(dao.visualResult(screen)!!.labels!!.startsWith("@food:95 @share:"))
        assertEquals("cat:95", dao.visualResult(photo)?.labels)
        assertTrue(isLookedAt(photo))
        // A later version can go by what is stored for screens as well.
        assertEquals(setOf(screen, photo), dao.outdatedLabels(VisualMapper.VERSION + 1, 10).map { it.id }.toSet())
    }

    @Test
    fun searchKnowsWhichTagsAreTheUsers() = runBlocking {
        val id = add(picture("visual-m.png"))
        processor.run(10)
        dao.addUserTag(id, "Pamuk")
        suspend fun meta() = dao.observeSearchMeta().first().single()
        assertEquals("visual_cat", meta().tagKeys)
        assertEquals("Pamuk", meta().tagNames)
        assertNull(meta().ownTagKeys)

        val cat = dao.imageTags(id).single { it.key == "visual_cat" }
        dao.setTagState(id, cat.tagId, false)
        assertEquals("visual_cat", meta().ownTagKeys)
        dao.setTagState(id, cat.tagId, true)
        assertNull(meta().tagKeys)
        assertNull(meta().ownTagKeys)
    }

    @Test
    fun turnedOffAnalysisDoesNotRun() = runBlocking {
        val id = add(picture("visual-d.png"))
        switch.enabled = false
        processor.run(10)
        assertTrue(dao.imageTags(id).isEmpty())
    }

    @Test
    fun aLargeQueueIsTakenInSmallBatches() = runBlocking {
        val uri = picture("visual-e.png")
        repeat(1_000) { add("$uri#$it") }
        assertEquals(10, dao.visualQueue(VisualMapper.VERSION, 3, 10).size)
        assertEquals(1_000, dao.untriedVisualCount(VisualMapper.VERSION))
    }

    @Test
    fun migration5To6OnlyAddsItsTable() = runBlocking {
        val name = "migration56.db"
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs() }
        BundledSQLiteDriver().open(file.path).use { connection ->
            connection.execSQL("CREATE TABLE screenshot (id INTEGER PRIMARY KEY)")
            connection.execSQL("INSERT INTO screenshot VALUES (7)")
            MIGRATION_5_6.migrate(connection)
            connection.execSQL("PRAGMA foreign_keys = ON")
            connection.execSQL("INSERT INTO visual_analysis VALUES (7, 1, 1, 'DONE', NULL, NULL)")
            connection.execSQL("DELETE FROM screenshot")
            connection.prepare("SELECT COUNT(*) FROM visual_analysis").use {
                it.step()
                assertEquals(0L, it.getLong(0))
            }
        }
        context.deleteDatabase(name)
        Unit
    }
}
