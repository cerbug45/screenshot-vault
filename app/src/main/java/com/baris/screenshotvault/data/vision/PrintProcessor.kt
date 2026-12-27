package com.baris.screenshotvault.data.vision

import android.graphics.Bitmap
import android.util.Log
import com.baris.screenshotvault.core.database.ImagePrintEntity
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.UnprintedImage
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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Takes the prints by which copies are found. Each image is only opened once for it. */
@Singleton
class PrintProcessor @Inject constructor(private val dao: InsightDao, private val store: ImageStore, private val gate: HeavyWorkGate) {
    private var resumed = false

    /** Prints up to [limit] images, [workers] at once, and stores them a group at a time. True if more are waiting. */
    suspend fun run(limit: Int, workers: () -> Int = { 1 }, shouldPause: () -> Boolean = { false }): Boolean {
        if (!resumed) dao.retryDeferredPrints()
        resumed = true
        val waiting = dao.unprinted(Prints.VERSION, limit + 1)
        for (group in waiting.take(limit).chunked(GROUP)) {
            if (shouldPause()) return true
            val open = Semaphore(workers().coerceAtLeast(1))
            val prints = gate.exclusive {
                coroutineScope { group.map { image -> async { open.withPermit { print(image) } } }.awaitAll() }
            }
            dao.savePrints(prints)
        }
        return waiting.size > limit
    }

    private suspend fun print(image: UnprintedImage): ImagePrintEntity = try {
        store.preview(image.uri)?.let { of(image.id, it) } ?: without(image.id)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ImageStoreException) {
        without(image.id, if (e.error == ImportError.INACCESSIBLE) "DEFERRED" else "FAILED")
    } catch (e: Exception) {
        failed(image.id, e)
    } catch (e: OutOfMemoryError) {
        failed(image.id, e)
    }

    /** [bitmap] has to show the whole image. An error here must not cost the analysis its result. */
    suspend fun save(id: Long, bitmap: Bitmap) {
        dao.savePrints(
            listOf(
                try {
                    of(id, bitmap.toPreview())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed(id, e)
                },
            ),
        )
    }

    private fun of(id: Long, pixels: Pixels): ImagePrintEntity {
        val print = Prints.of(pixels)
        return ImagePrintEntity(id, Prints.VERSION, "DONE", print.hash, Prints.writeCrops(print.crops), print.color, print.sharpness)
    }

    private fun without(id: Long, state: String = "FAILED") = ImagePrintEntity(id, Prints.VERSION, state)

    private fun failed(id: Long, cause: Throwable): ImagePrintEntity {
        Log.w("VaultPrint", "No print: ${cause.javaClass.simpleName}")
        return without(id)
    }

    private companion object {
        const val GROUP = 24
    }
}
