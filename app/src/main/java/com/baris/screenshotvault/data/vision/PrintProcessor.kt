package com.baris.screenshotvault.data.vision

import android.graphics.Bitmap
import android.util.Log
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.vision.Pixels
import com.baris.screenshotvault.core.vision.Prints
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.image.toPreview
import com.baris.screenshotvault.domain.model.ImportError
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** Takes the prints by which copies are found. Each image is only opened once for it. */
@Singleton
class PrintProcessor @Inject constructor(private val dao: InsightDao, private val store: ImageStore, private val gate: HeavyWorkGate) {
    private var resumed = false

    /** Prints up to [limit] images. True if more are waiting. */
    suspend fun run(limit: Int, shouldPause: () -> Boolean = { false }): Boolean {
        if (!resumed) dao.retryDeferredPrints()
        resumed = true
        val waiting = dao.unprinted(Prints.VERSION, limit + 1)
        for (image in waiting.take(limit)) {
            if (shouldPause()) return true
            gate.exclusive {
                try {
                    val pixels = store.preview(image.uri)
                    if (pixels == null) dao.savePrint(image.id, Prints.VERSION, "FAILED", null, null, null, null) else save(image.id, pixels)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ImageStoreException) {
                    val state = if (e.error == ImportError.INACCESSIBLE) "DEFERRED" else "FAILED"
                    dao.savePrint(image.id, Prints.VERSION, state, null, null, null, null)
                } catch (e: Exception) {
                    fail(image.id, e)
                } catch (e: OutOfMemoryError) {
                    fail(image.id, e)
                }
            }
        }
        return waiting.size > limit
    }

    /** [bitmap] has to show the whole image. An error here must not cost the analysis its result. */
    suspend fun save(id: Long, bitmap: Bitmap) {
        try {
            save(id, bitmap.toPreview())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fail(id, e)
        }
    }

    private suspend fun save(id: Long, pixels: Pixels) {
        val print = Prints.of(pixels)
        dao.savePrint(id, Prints.VERSION, "DONE", print.hash, Prints.writeCrops(print.crops), print.color, print.sharpness)
    }

    private suspend fun fail(id: Long, cause: Throwable) {
        Log.w("VaultPrint", "No print: ${cause.javaClass.simpleName}")
        dao.savePrint(id, Prints.VERSION, "FAILED", null, null, null, null)
    }
}
