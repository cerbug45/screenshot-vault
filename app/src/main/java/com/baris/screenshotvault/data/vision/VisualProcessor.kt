package com.baris.screenshotvault.data.vision

import android.util.Log
import com.baris.screenshotvault.core.category.FormatDetector
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.TagSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Looks at the queued images one at a time, never at the same moment as text recognition or an import. */
@Singleton
class VisualProcessor @Inject constructor(
    private val dao: ScreenshotDao,
    private val store: ImageStore,
    private val analyzer: VisualAnalyzer,
    private val gate: HeavyWorkGate,
    private val switch: VisualSwitch,
    private val prints: PrintProcessor,
) {
    private val running = Mutex()
    private var resumed = false

    /** Processes up to [limit] images, fewer if [shouldPause] says so. True if untried ones are still waiting. */
    suspend fun run(limit: Int, shouldPause: () -> Boolean = { false }): Boolean = running.withLock {
        try {
            dao.recoverInterruptedVisual(MAX_ATTEMPTS)
            // Images that were out of reach get one new chance after each start of the app.
            if (!resumed) dao.resumeDeferredVisual()
            resumed = true
            for (id in dao.visualQueue(VisualMapper.VERSION, MAX_ATTEMPTS, limit)) {
                if (!switch.enabled || gate.importRunning()) return false
                // Text goes first. Its last batch asks for this work again.
                if (dao.nextPendingId() != null) return false
                // The rest is still waiting. The next work looks at the reason for the pause before it starts.
                if (shouldPause()) return true
                gate.exclusive { process(id) }
            }
            if (!switch.enabled || gate.importRunning()) return false
            if (dao.untriedVisualCount(VisualMapper.VERSION) > 0) return true
            prints.run(limit * PRINTS_PER_IMAGE, shouldPause)
        } finally {
            analyzer.release()
        }
    }

    private suspend fun process(id: Long) {
        val row = dao.findById(id) ?: return
        dao.claimVisual(id, VisualMapper.VERSION)
        try {
            val labels = mutableListOf<Pair<String, Float>>()
            var tiles = 0
            try {
                store.forEachTile(row.uri) { tile ->
                    // The whole image is in memory anyway, which saves opening it again for its print.
                    if (tiles == 0 && tile.isLast) prints.save(id, tile.bitmap)
                    analyzer.analyze(tile.bitmap).forEach { labels += it.label to it.confidence }
                    // A very long screenshot is judged by its top; the rest costs battery and adds little.
                    if (++tiles >= MAX_TILES && !tile.isLast) throw EnoughSeen()
                }
            } catch (_: EnoughSeen) {
            }
            val found = VisualMapper.map(labels)
            var format = row.contentFormat
            if (format == ContentFormat.UNKNOWN) {
                format = FormatDetector.detect(
                    row.displayName, row.mimeType, store.hasCameraExif(row.uri),
                    looksLikeScreen = found.screenshot >= VisualMapper.SCREENSHOT_MIN,
                )
                dao.fillContentFormat(id, format)
            }
            // What may be a picture of a screen is not filed by what that screen happens to show.
            val subcategory = found.subcategory.takeUnless { format == ContentFormat.UNKNOWN && found.screenshot > 0f }
            val tags = found.tags.map { TagOnImage(it.key, null, it.kind, TagSource.AUTO, it.confidence, false) }
            dao.setVisualLabels(id, StoredLabels.write(labels))
            dao.saveVisual(id, VisualMapper.VERSION, subcategory?.id, subcategory?.let { found.confidence }, tags)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { dao.releaseVisual(id) }
            throw e
        } catch (e: ImageStoreException) {
            if (e.error == ImportError.INACCESSIBLE) dao.deferVisual(id) else fail(id, e)
        } catch (e: Exception) {
            fail(id, e)
        } catch (e: OutOfMemoryError) {
            fail(id, e)
        } catch (e: LinkageError) {
            fail(id, e)
        }
    }

    /** The cause is only visible here. Nothing about the image itself is logged. */
    private suspend fun fail(id: Long, cause: Throwable) {
        Log.w("VaultVisual", "Analysis failed", cause)
        dao.failVisual(id)
    }

    private class EnoughSeen : RuntimeException()

    companion object {
        const val MAX_ATTEMPTS = 3
        private const val MAX_TILES = 3

        /** Taking a print costs a fraction of looking at an image. */
        private const val PRINTS_PER_IMAGE = 4
    }
}
