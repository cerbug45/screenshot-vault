package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.category.CategoryClassifier
import com.baris.screenshotvault.core.database.CloudCounts
import com.baris.screenshotvault.core.database.CloudTaskEntity
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.core.text.SearchText
import com.baris.screenshotvault.data.cloud.AndroidCloudSource
import com.baris.screenshotvault.data.cloud.CloudAccount
import com.baris.screenshotvault.data.cloud.CloudAccounts
import com.baris.screenshotvault.data.cloud.CloudProvider
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.domain.model.CatalogCategory
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The queue of uploads in the real database, the files that are made for it, and where the keys are kept. */
@RunWith(AndroidJUnit4::class)
class CloudDatabaseTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder<VaultDatabase>(context).setDriver(BundledSQLiteDriver()).addCallback(BuiltInCategories).build()
    private val dao = database.screenshotDao()
    private val cloud = database.cloudDao()

    @After
    fun close() = database.close()

    private suspend fun add(name: String, isRead: Boolean = true): Long {
        val id = dao.insert(imageRow(name))
        if (isRead) {
            dao.saveText(id, "text", SearchText.indexBody("text"), 1)
            dao.setClassifierVersion(id, CategoryClassifier.VERSION)
        }
        return id
    }

    @Test
    fun anImageIsQueuedOnceForEachFolder() = runBlocking {
        val ids = listOf(add("a"), add("b"))
        assertEquals(2, cloud.enqueue(ids, "D:1", "Yemek"))
        assertEquals(0, cloud.enqueue(ids, "D:1", "Yemek"))
        assertEquals(1, cloud.enqueue(ids.take(1), "D:1", "Tatil"))
        val task = cloud.next()!!
        assertEquals(1, cloud.claim(task.id))
        assertEquals("nobody else gets it", 0, cloud.claim(task.id))
        cloud.finish(task, "remote", 5)
        assertEquals(0, cloud.enqueue(ids.take(1), "D:1", "Yemek"))
        assertEquals(CloudCounts(2, 0), cloud.observeCounts().first())
        assertEquals(1, cloud.observeStates().first().single().images)
        assertEquals(ids.take(1), cloud.observeCopied().first())
        assertTrue(database.insightDao().observeStored().first().single { it.id == ids[0] }.isInCloud)
        // What failed can be asked for again, and what was interrupted goes on.
        val next = cloud.next()!!
        cloud.claim(next.id)
        cloud.recover()
        assertEquals(next.id, cloud.next()!!.id)
        cloud.setState(next.id, CloudTaskEntity.FAILED, "FULL")
        assertEquals("FULL", cloud.observeLastError().first())
        assertEquals(1, cloud.enqueue(listOf(next.screenshotId), "D:1", next.folder))
        assertEquals(CloudCounts(2, 0), cloud.observeCounts().first())
        // An image that leaves the app leaves the queue as well.
        ids.forEach { dao.deleteWithIndex(it) }
        assertEquals(CloudCounts(0, 0), cloud.observeCounts().first())
        assertTrue(cloud.observeStates().first().isEmpty())
    }

    @Test
    fun onlyWhatIsNewAndReadIsMissing() = runBlocking {
        val (done, waiting, fresh) = listOf(add("a"), add("b"), add("c"))
        add("d", isRead = false)
        cloud.enqueue(listOf(done), "D:1", "x")
        cloud.finish(cloud.next()!!, "r", 1)
        cloud.enqueue(listOf(waiting), "D:1", "x")
        assertEquals(listOf(fresh), cloud.missing("D:1"))
        assertEquals(listOf(done, waiting, fresh), cloud.missing("G:2"))
    }

    @Test
    fun partsOfTheLibraryCanBeChosen() = runBlocking {
        val (a, b, c) = listOf(add("a"), add("b"), add("c"))
        dao.writeCategory(b, CatalogCategory.FOOD.id, manual = true)
        dao.setFavorite(c, true)
        dao.addUserTag(a, "Tatil")
        assertEquals(listOf(a, b, c), cloud.ids())
        assertEquals(listOf(b), cloud.ids(category = CatalogCategory.FOOD.id))
        assertEquals(listOf(c), cloud.ids(onlyFavorites = true))
        assertEquals(listOf(a), cloud.withTag(dao.imageTags(a).single().tagId))
    }

    @Test
    fun theFileThatIsSentIsTheWholeImageOrASmallerOne() = runBlocking {
        val uri = paintedImage(context, "cloud.png", 1_440, 3_000, android.graphics.Rect(0, 0, 1_440, 3_000))
        val original = File(checkNotNull(android.net.Uri.parse(uri).path))
        val id = dao.insert(imageRow("Fiş: 1.png", size = original.length()).copy(uri = uri))
        val source = AndroidCloudSource(context, cloud, AndroidImageStore(context))
        val whole = source.prepare(id, smaller = false)!!
        assertEquals("Fiş 1.png", whole.file.name)
        assertEquals(original.length(), whole.file.size)
        assertTrue(whole.file.open().use { it.readBytes() }.contentEquals(original.readBytes()))
        whole.done()
        val small = source.prepare(id, smaller = true)!!
        assertEquals("Fiş 1.jpg" to "image/jpeg", small.file.name to small.file.mimeType)
        assertTrue("${small.file.size}", small.file.size in 1 until original.length())
        small.done()
        assertTrue(File(context.cacheDir, AndroidCloudSource.DIR).listFiles().orEmpty().isEmpty())
        assertNull(source.prepare(12_345, smaller = false))
        Unit
    }

    @Test
    fun keysAreKeptEncrypted() {
        val accounts = CloudAccounts(context)
        val account = CloudAccount(CloudProvider.DROPBOX, "device-test", "me", token = "very-secret-key")
        try {
            accounts.connect(account)
            accounts.change(account.key) { it.copy(isAutomatic = true) }
            // As after a restart of the app.
            val read = CloudAccounts(context).find(account.key)
            assertNotNull(read)
            assertEquals("very-secret-key", read!!.token)
            assertTrue(read.isAutomatic)
            // Signing in again keeps what the user has chosen.
            accounts.connect(account.copy(token = "new"))
            assertTrue(accounts.find(account.key)!!.isAutomatic)
            val stored = context.getSharedPreferences("cloud-accounts", 0).all.values.joinToString()
            assertFalse("secret" in stored || "device-test" in stored)
        } finally {
            accounts.forget(account.key)
        }
        assertNull(CloudAccounts(context).find(account.key))
    }
}
