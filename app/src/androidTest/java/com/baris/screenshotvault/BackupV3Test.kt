package com.baris.screenshotvault

import com.baris.screenshotvault.core.category.CategoryClassifier
import android.net.Uri
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.BuiltInCategories
import com.baris.screenshotvault.core.database.SourceEntity
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.data.backup.BackupManager
import com.baris.screenshotvault.data.backup.BackupState
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.ocr.OcrScheduler
import com.baris.screenshotvault.data.repository.DefaultScreenshotRepository
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.model.TagKind
import com.baris.screenshotvault.domain.model.TagSource
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

private const val NAME = "backup-v3.db"

/** Uses its own database, with no text recognition running behind the test. */
@RunWith(AndroidJUnit4::class)
class BackupV3Test {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: VaultDatabase
    private lateinit var repository: DefaultScreenshotRepository
    private lateinit var manager: BackupManager
    private val dao get() = database.screenshotDao()
    private val file = File(context.cacheDir, "backup-v3-test.zip")
    private val uri = Uri.fromFile(file)

    private val auto = TagOnImage("qr_code", null, TagKind.ATTRIBUTE, TagSource.AUTO, 0.75f, false)
    private val removed = TagOnImage("receipt_total", null, TagKind.TOPIC, TagSource.AUTO, 0.5f, true)
    private val own = TagOnImage(null, "Tatil", TagKind.TOPIC, TagSource.USER, null, false)

    @Before
    fun open() {
        context.deleteDatabase(NAME)
        database = Room.databaseBuilder<VaultDatabase>(context, NAME)
            .setDriver(BundledSQLiteDriver()).addCallback(BuiltInCategories).build()
        repository = DefaultScreenshotRepository(dao, AndroidImageStore(context), object : OcrScheduler {
            override fun schedule() = Unit
        })
        manager = BackupManager(context, dao, repository, CoroutineScope(Dispatchers.Default))
    }

    @After
    fun close() = runBlocking {
        ids().forEach { repository.delete(it) }
        database.close()
        context.deleteDatabase(NAME)
        file.delete()
        Unit
    }

    private suspend fun ids() = dao.allUris().map { dao.findDuplicate(it, "")!!.id }

    private suspend fun add(): Long {
        repository.importImage(textImage(context, "v3.png", listOf("Backup three")))
        return ids().single()
    }

    /** A favorite with a chosen category, a subcategory, a format, text and the three kinds of tag. */
    private suspend fun addFull(): Long {
        val id = add()
        repository.setFavorite(id, true)
        dao.writeCategory(id, CatalogCategory.FINANCE.id, manual = true)
        dao.setManualSubcategory(id, Subcategory.FINANCE_TAX)
        dao.fillContentFormat(id, ContentFormat.SCAN)
        dao.claim(id)
        dao.saveText(id, "Vergi", "vergi", 1)
        dao.mergeTags(id, listOf(auto, removed, own))
        return id
    }

    private suspend fun assertFull(id: Long) {
        val row = dao.findById(id)!!
        assertTrue(row.isFavorite)
        assertEquals(CatalogCategory.FINANCE.id, row.categoryId)
        assertTrue(row.categoryIsManual)
        assertEquals(Subcategory.FINANCE_TAX.id, row.subcategoryId)
        assertEquals(ContentFormat.SCAN, row.contentFormat)
        assertEquals("Vergi", row.extractedText)
        assertEquals(setOf(auto, removed, own), dao.tagsOf(id).toSet())
        assertEquals(3, dao.tagsOf(id).size)
    }

    private fun entries(): Map<String, ByteArray> = ZipFile(file).use { zip ->
        zip.entries().asSequence().associate { it.name to zip.getInputStream(it).readBytes() }
    }

    private fun write(entries: Map<String, ByteArray>) = ZipOutputStream(file.outputStream()).use { zip ->
        entries.forEach { (name, bytes) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }
    }

    private fun edit(change: (JSONObject) -> Unit) {
        val entries = entries()
        val manifest = JSONObject(entries.getValue("manifest.json").decodeToString())
        change(manifest)
        write(entries + ("manifest.json" to manifest.toString().toByteArray()))
    }

    private fun JSONObject.item() = getJSONArray("items").getJSONObject(0)

    private suspend fun assertRejected() {
        assertTrue(runCatching { manager.import(uri) }.isFailure)
        assertTrue(ids().isEmpty())
    }

    @Test
    fun everythingComesBackAndASecondImportAddsNothing() = runBlocking {
        val id = addFull()
        manager.export(uri)
        assertEquals(3, JSONObject(entries().getValue("manifest.json").decodeToString()).getInt("version"))
        repository.delete(id)
        assertEquals(BackupState.Imported(1, 0, 0), manager.import(uri))
        assertFull(ids().single())
        assertEquals(BackupState.Imported(0, 1, 0), manager.import(uri))
        assertFull(ids().single())
    }

    @Test
    fun choicesMadeHereAreKept() = runBlocking {
        val id = add()
        dao.mergeTags(id, listOf(auto.copy(isRemoved = true)))
        manager.export(uri)
        repository.delete(id)
        // The library's own choices: a category, a favorite and the same tag added by the user.
        val again = add()
        dao.writeCategory(again, CatalogCategory.FOOD.id, manual = true)
        repository.setFavorite(again, true)
        val mine = auto.copy(source = TagSource.USER, confidence = null)
        dao.mergeTags(again, listOf(mine))
        manager.import(uri)
        val row = dao.findById(again)!!
        assertEquals(CatalogCategory.FOOD.id, row.categoryId)
        assertTrue(row.isFavorite)
        assertEquals(listOf(mine), dao.tagsOf(again))
    }

    @Test
    fun theAlbumIsLinkedWhenTheFolderIsStillListed() = runBlocking {
        database.importDao().insertSource(
            SourceEntity(treeUri = "content://album", type = "FOLDER", lastScannedAt = null, accessState = "OK"),
        )
        val source = database.importDao().sourceByUri("content://album")!!.id
        val id = add()
        dao.setSource(id, source)
        manager.export(uri)
        repository.delete(id)
        manager.import(uri)
        assertEquals(source, dao.findById(ids().single())!!.sourceId)
    }

    @Test
    fun aRemovalInTheBackupAppliesToAnAutomaticTagHere() = runBlocking {
        val id = add()
        dao.mergeTags(id, listOf(auto.copy(isRemoved = true)))
        manager.export(uri)
        repository.delete(id)
        val again = add()
        dao.mergeTags(again, listOf(auto))
        manager.import(uri)
        assertEquals(listOf(auto.copy(isRemoved = true)), dao.tagsOf(again))
    }

    @Test
    fun aRemovedTagIsBroughtBackWithoutASecondRow() = runBlocking {
        val id = add()
        repository.addTag(id, "  Tatil ")
        val tagId = dao.imageTags(id).single().tagId
        repository.removeTag(id, tagId)
        assertEquals(listOf(own.copy(isRemoved = true)), dao.tagsOf(id))
        repository.addTag(id, "tatil")
        assertEquals(listOf(own), dao.tagsOf(id))
    }

    @Test
    fun removingAnAutomaticTagMakesItTheUsersChoice() = runBlocking {
        val id = add()
        dao.mergeTags(id, listOf(auto))
        repository.removeTag(id, dao.imageTags(id).single().tagId)
        dao.deleteAutomaticTags(id)
        dao.mergeTags(id, listOf(auto))
        assertEquals(listOf(auto.copy(source = TagSource.USER, confidence = null, isRemoved = true)), dao.tagsOf(id))
    }

    @Test
    fun aCurrentAnalysisDoesNotTakeAutomaticTagsFromTheBackup() = runBlocking {
        val id = add()
        dao.mergeTags(id, listOf(auto, own))
        manager.export(uri)
        repository.delete(id)
        val again = add()
        dao.claim(again)
        dao.saveText(again, "Vergi", "vergi", 1)
        dao.setClassifierVersion(again, CategoryClassifier.VERSION)
        manager.import(uri)
        assertEquals(listOf(own), dao.tagsOf(again))
    }

    @Test
    fun versionTwoStillRestores() = runBlocking {
        val id = add()
        manager.export(uri)
        val image = entries().getValue("images/0")
        repository.delete(id)
        val manifest = """{"version":2,"items":[{"id":"0","name":"old.png","mime":"image/png","added":5,
            "modified":6,"favorite":true,"category":3,"hasText":true}]}"""
        write(mapOf("images/0" to image, "texts/0" to "eski".toByteArray(), "manifest.json" to manifest.toByteArray()))
        assertEquals(BackupState.Imported(1, 0, 0), manager.import(uri))
        val row = dao.findById(ids().single())!!
        assertEquals(CatalogCategory.TRAVEL.id, row.categoryId)
        assertTrue(row.categoryIsManual && row.isFavorite)
        assertEquals("eski", row.extractedText)
        assertEquals(null, row.subcategoryId)
        assertEquals(ContentFormat.UNKNOWN, row.contentFormat)
    }

    @Test
    fun unknownKeysStopTheImport() = runBlocking {
        val id = addFull()
        manager.export(uri)
        repository.delete(id)
        val original = file.readBytes()
        listOf("category", "subcategory", "format").forEach { field ->
            file.writeBytes(original)
            edit { it.item().put(field, "from_the_future") }
            assertRejected()
        }
    }

    @Test
    fun damagedBackupsChangeNothing() = runBlocking {
        val id = addFull()
        manager.export(uri)
        repository.delete(id)
        val original = file.readBytes()

        file.writeBytes(original.copyOf(original.size / 2))
        assertRejected()
        file.writeBytes(original)
        write(entries() - "images/0")
        assertRejected()
        file.writeBytes(original)
        edit { it.item().remove("tags") }
        assertRejected()
    }

    /** The database fails after the row is inserted: the row must not stay behind. */
    @Test
    fun aHalfWrittenRecordIsRolledBack() = runBlocking {
        val id = addFull()
        manager.export(uri)
        repository.delete(id)
        BundledSQLiteDriver().open(context.getDatabasePath(NAME).path).use {
            it.execSQL("CREATE TRIGGER stop BEFORE INSERT ON screenshot_tag BEGIN SELECT RAISE(ABORT, 'stop'); END")
        }
        assertRejected()
    }

    /** The second record fails: the first must not stay behind either, nor any of the new files. */
    @Test
    fun aFailureLaterInTheBackupRollsEverythingBack() = runBlocking {
        repository.importImage(textImage(context, "one.png", listOf("First image")))
        repository.importImage(textImage(context, "two.png", listOf("Second image")))
        manager.export(uri)
        ids().forEach { repository.delete(it) }
        val imports = File(context.filesDir, "imports")
        val before = imports.list().orEmpty().toSet()
        BundledSQLiteDriver().open(context.getDatabasePath(NAME).path).use {
            it.execSQL(
                "CREATE TRIGGER stop BEFORE INSERT ON screenshot WHEN (SELECT COUNT(*) FROM screenshot) >= 1 " +
                    "BEGIN SELECT RAISE(ABORT, 'stop'); END",
            )
        }
        assertRejected()
        assertEquals(before, imports.list().orEmpty().toSet())
    }

    @Test
    fun anImageListedTwiceCountsOnceAsUnlinked() = runBlocking {
        val id = add()
        manager.export(uri)
        repository.delete(id)
        edit {
            it.item().put("album", "content://missing")
            it.getJSONArray("items").put(it.item())
        }
        assertEquals(BackupState.Imported(1, 1, 0, 1), manager.import(uri))
    }
}
