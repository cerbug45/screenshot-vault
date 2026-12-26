package com.baris.screenshotvault

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.database.VaultDatabase
import com.baris.screenshotvault.di.RepositoryEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Three phases run as separate processes by .github/scripts/device-test.sh, with a force-stop between them.
 * Skipped in the normal test run.
 */
@RunWith(AndroidJUnit4::class)
class RestartTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun phase(name: String) =
        assumeTrue(InstrumentationRegistry.getArguments().getString("restartPhase") == name)

    private val repository
        get() = EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java).screenshotRepository()

    /** Leaves a row mid-recognition, as if the process had been killed while reading it. */
    @Test
    fun seed(): Unit = runBlocking {
        phase("seed")
        // Let the app open and create its database, and finish its own start-up check, before seeding.
        repository.observeOcrProgress().first()
        delay(2_000)
        val directory = File(context.filesDir, "imports").apply { mkdirs() }
        val source = textImage(context, "restart.png", listOf("Survives restart"))
        val copy = File(directory, "restart.png")
        File(java.net.URI(source)).copyTo(copy, overwrite = true)
        // A second connection to the app's own database, so nothing schedules the work.
        val database = Room.databaseBuilder<VaultDatabase>(context, "vault.db").setDriver(BundledSQLiteDriver()).build()
        database.screenshotDao().insert(
            ScreenshotEntity(
                uri = android.net.Uri.fromFile(copy).toString(), sourceId = null, displayName = "restart.png",
                mimeType = "image/png", fileSize = copy.length(), width = 1080, height = 330, dateAdded = 1,
                dateModified = 1, indexedAt = null, extractedText = "", categoryId = null, categoryIsManual = false,
                isFavorite = true, ocrStatus = "PROCESSING", ocrError = null, contentHash = "restart",
                storageType = STORAGE_COPY, ocrAttempts = 1,
            ),
        )
        database.close()
    }

    /** Only starting the app: it must resume and finish on its own. */
    @Test
    fun resumesPending(): Unit = runBlocking {
        phase("resume")
        InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("settings", 0).edit().putBoolean("onboardingDone", true).commit()
        ActivityScenario.launch(MainActivity::class.java).use {
            withTimeout(90_000) { repository.observeOcrProgress().first { it.total == 1 && it.completed == 1 } }
        }
    }

    @Test
    fun completedSurvives(): Unit = runBlocking {
        phase("verify")
        val hit = repository.search("survives restart", 10).first().single()
        assertEquals(true, hit.isFavorite)
        repository.delete(hit.id)
    }
}
