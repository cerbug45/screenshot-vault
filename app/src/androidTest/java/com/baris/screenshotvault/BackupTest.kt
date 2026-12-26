package com.baris.screenshotvault

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.data.backup.BackupState
import com.baris.screenshotvault.di.RepositoryEntryPoint
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Category
import com.baris.screenshotvault.domain.model.SortOrder
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val entry = EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java)
    private val repository = entry.screenshotRepository()

    private suspend fun all() = repository.observe(false, SortOrder.NEWEST).first()

    @After
    fun clean() = runBlocking { all().forEach { repository.delete(it.id) } }

    @Test
    fun aTruncatedBackupIsRejectedAndChangesNothing() = runBlocking {
        clean()
        val file = File(context.cacheDir, "backup-cut.zip")
        repository.importImage(textImage(context, "cut.png", listOf("Cut me")))
        entry.backupManager().export(Uri.fromFile(file))
        file.writeBytes(file.readBytes().let { it.copyOf(it.size / 2) })
        val result = runCatching { entry.backupManager().import(Uri.fromFile(file)) }
        assertTrue(result.isFailure)
        assertEquals(1, all().size)
    }

    @Test
    fun anExistingRecordKeepsItsFavoriteAndChosenCategory() = runBlocking {
        clean()
        val backup = Uri.fromFile(File(context.cacheDir, "backup-keep.zip"))
        repository.importImage(textImage(context, "keep.png", listOf("Keep me")))
        val id = all().single().id
        repository.setCategory(id, Category.TRAVEL)
        entry.backupManager().export(backup)
        repository.setCategory(id, Category.FOOD)
        repository.setFavorite(id, true)
        entry.backupManager().import(backup)
        assertEquals(CatalogCategory.FOOD, all().single().category)
        assertTrue(all().single().isFavorite)
    }

    @Test
    fun aDeletedFavoriteComesBackFromTheBackup() = runBlocking {
        clean()
        val backup = Uri.fromFile(File(context.cacheDir, "backup-test.zip"))
        repository.importImage(textImage(context, "backup.png", listOf("Backup me")))
        repository.setFavorite(all().single().id, true)
        assertEquals(BackupState.Exported(1, 0), entry.backupManager().export(backup))
        repository.delete(all().single().id)
        assertEquals(BackupState.Imported(1, 0, 0), entry.backupManager().import(backup))
        assertTrue(all().single().isFavorite)
        assertEquals(BackupState.Imported(0, 1, 0), entry.backupManager().import(backup))
    }
}
