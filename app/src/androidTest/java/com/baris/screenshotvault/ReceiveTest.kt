package com.baris.screenshotvault

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.di.RepositoryEntryPoint
import com.baris.screenshotvault.domain.model.SortOrder
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** "Share" in another app, with this app as the target. */
@RunWith(AndroidJUnit4::class)
class ReceiveTest {
    @get:Rule
    val onboarded = OnboardingDoneRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repository = EntryPointAccessors.fromApplication(context, RepositoryEntryPoint::class.java).screenshotRepository()
    private val shared = mutableListOf<Uri>()

    private suspend fun count() = repository.observe(false, SortOrder.NEWEST).first().size

    @After
    fun clean() = runBlocking {
        repository.observe(false, SortOrder.NEWEST).first().forEach { repository.delete(it.id) }
        shared.forEach { context.contentResolver.delete(it, null, null) }
    }

    private fun published(name: String, color: Int): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        }
        val uri = checkNotNull(context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        shared += uri
        val picture = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        checkNotNull(context.contentResolver.openOutputStream(uri)).use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return uri
    }

    private fun send(intent: Intent) = ActivityScenario.launch<ReceiveActivity>(intent.setClass(context, ReceiveActivity::class.java).setType("image/png"))

    @Test
    fun sharedImagesEndUpInTheArchive() = runBlocking {
        // Before Android 10 a permission is needed to publish an image, which the app does not have.
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val uris = arrayListOf(published("shared-a.png", Color.RED), published("shared-b.png", Color.BLUE))
        send(Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)).use {
            assertNotNull("not added in time", withTimeoutOrNull(30_000) { while (count() < 2) delay(200) })
        }
        assertEquals(2, count())
    }

    @Test
    fun theAppsOwnFilesAreNotTaken() = runBlocking {
        val database = Uri.fromFile(context.getDatabasePath("vault.db"))
        send(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, database)).use { scenario ->
            withTimeout(10_000) { while (scenario.state != androidx.lifecycle.Lifecycle.State.DESTROYED) delay(100) }
        }
        assertEquals(0, count())
        assertTrue(context.getDatabasePath("vault.db").exists())
    }
}
