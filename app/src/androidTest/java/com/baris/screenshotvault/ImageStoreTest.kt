package com.baris.screenshotvault

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.baris.screenshotvault.core.database.STORAGE_COPY
import com.baris.screenshotvault.data.image.AndroidImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ImportError
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The real platform code. file: URIs cannot be persisted, so they exercise the copy fallback. */
@RunWith(AndroidJUnit4::class)
class ImageStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = AndroidImageStore(context)

    @Test
    fun copiesAndDeletesOnlyItsOwnFile() = runBlocking {
        val source = testImage(context, "store.png", Color.RED)
        val stored = store.keep(source, store.inspect(source))
        assertEquals(STORAGE_COPY, stored.storageType)
        assertTrue(store.isDurable(stored.uri, stored.storageType))

        // A path outside the import folder is never deleted, even if marked as a copy.
        store.discard(source, STORAGE_COPY)
        assertTrue(File(Uri.parse(source).path!!).exists())

        store.discard(stored.uri, stored.storageType)
        assertFalse(File(Uri.parse(stored.uri).path!!).exists())
    }

    @Test
    fun readsALargeImageByItsBounds() = runBlocking {
        val info = store.inspect(testImage(context, "large.png", Color.BLUE, 6000, 6000))
        assertEquals(6000, info.width)
        assertEquals(6000, info.height)
        assertEquals("image/png", info.mimeType)
    }

    @Test
    fun rejectsMissingAndNonImageFiles() = runBlocking {
        assertEquals(ImportError.INACCESSIBLE, errorFor("file://${context.cacheDir}/missing.png"))
        val text = File(context.cacheDir, "note.txt").apply { writeText("not an image") }
        assertEquals(ImportError.UNSUPPORTED_TYPE, errorFor(Uri.fromFile(text).toString()))
        val broken = File(context.cacheDir, "broken.png").apply { writeText("not an image") }
        assertEquals(ImportError.CORRUPT, errorFor(Uri.fromFile(broken).toString()))
    }

    @Test
    fun tellsUnsupportedFilesFromDamagedOnes() = runBlocking {
        fun file(name: String, text: String) = Uri.fromFile(File(context.cacheDir, name).apply { writeText(text) }).toString()
        val svg = file("drawing.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\"/>")
        assertEquals(ImportError.UNSUPPORTED_TYPE, errorFor(svg))
        for (name in listOf("broken.jpg", "broken.jpeg", "broken.webp", "empty.png")) {
            assertEquals(name, ImportError.CORRUPT, errorFor(file(name, if (name == "empty.png") "" else "not an image")))
        }
    }

    @Test
    fun readsEverySupportedCommonFormat() = runBlocking {
        val png = BitmapFactory.decodeFile(Uri.parse(testImage(context, "formats.png", Color.RED)).path)
        @Suppress("DEPRECATION")
        val formats = listOf(
            "a.jpg" to Bitmap.CompressFormat.JPEG, "a.jpeg" to Bitmap.CompressFormat.JPEG,
            "a.png" to Bitmap.CompressFormat.PNG, "a.webp" to Bitmap.CompressFormat.WEBP,
        )
        for ((name, format) in formats) {
            val target = File(context.cacheDir, name)
            target.outputStream().use { png.compress(format, 90, it) }
            assertEquals(name, png.width, store.inspect(Uri.fromFile(target).toString()).width)
        }
    }

    @Test
    fun readsAContentUri() = runBlocking {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "vault-content-test.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
        try {
            val bytes = File(Uri.parse(testImage(context, "c.png", Color.GREEN)).path!!).readBytes()
            resolver.openOutputStream(uri)!!.use { it.write(bytes) }
            val info = store.inspect(uri.toString())
            assertEquals("vault-content-test.png", info.displayName)
            assertEquals(bytes.size.toLong(), info.fileSize)
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private suspend fun errorFor(uri: String): ImportError? = try {
        store.inspect(uri)
        null
    } catch (e: ImageStoreException) {
        e.error
    }
}
