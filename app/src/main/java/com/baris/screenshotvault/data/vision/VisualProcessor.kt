package com.baris.screenshotvault.data.vision

import android.util.Log
import com.baris.screenshotvault.core.category.FormatDetector
import com.baris.screenshotvault.core.category.TextJudge
import com.baris.screenshotvault.core.category.VisualFinding
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.ScreenshotEntity
import com.baris.screenshotvault.core.vision.StoredLabels
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.Detail
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.domain.model.ContentFormat
import com.baris.screenshotvault.domain.model.ImportError
import com.baris.screenshotvault.domain.model.TagSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Looks at the queued images, as many at a time as the device can take, never while texts are read or images imported. */
@Singleton
class VisualProcessor @Inject constructor(
    private val dao: ScreenshotDao,
    private val store: ImageStore,
    private val analyzer: VisualAnalyzer,
    private val gate: HeavyWorkGate,
    private val switch: VisualSwitch,
    private val prints: PrintProcessor,
    private val judge: TextJudge = TextJudge.Plain,
) {
    private val running = Mutex()
    private var resumed = false

    /**
     * Processes up to [limit] images, fewer if [shouldPause] says so, [workers] at once. True if untried ones are still
     * waiting.
     */
    suspend fun run(limit: Int, workers: () -> Int = { 1 }, shouldPause: () -> Boolean = { false }): Boolean = running.withLock {
        var more = false
        try {
            more = work(limit, workers, shouldPause)
            more
        } finally {
            if (more) analyzer.rest() else analyzer.release()
        }
    }

    private suspend fun work(limit: Int, workers: () -> Int, shouldPause: () -> Boolean): Boolean {
        dao.recoverInterruptedVisual(MAX_ATTEMPTS)
        // Images that were out of reach get one new chance after each start of the app.
        if (!resumed) dao.resumeDeferredVisual()
        resumed = true
        understandAnew()
        val queue = dao.visualQueue(VisualMapper.VERSION, MAX_ATTEMPTS, limit)
        val next = AtomicInteger()
        val stopped = AtomicBoolean()
        val together = gate.Shared()
        coroutineScope {
            repeat(workers().coerceIn(1, queue.size.coerceAtLeast(1))) { index ->
                launch {
                    while (index == 0 || index < workers()) {
                        // Text goes first. Its last batch asks for this work again.
                        if (!switch.enabled || gate.importRunning() || dao.nextPendingId() != null) stopped.set(true)
                        // The rest is still waiting. The next work looks at the reason for the pause before it starts.
                        if (stopped.get() || shouldPause()) break
                        val id = queue.getOrNull(next.getAndIncrement()) ?: break
                        together.enter { process(id) }
                    }
                }
            }
        }
        if (stopped.get() || !switch.enabled || gate.importRunning()) return false
        if (dao.untriedVisualCount(VisualMapper.VERSION) > 0) return true
        return prints.run(limit * PRINTS_PER_IMAGE, workers, shouldPause)
    }

    /** With new rules, what the model has seen in an image before is still known: only what it means is worked out again. */
    private suspend fun understandAnew() {
        while (switch.enabled) {
            val seen = dao.outdatedLabels(VisualMapper.VERSION, BATCH)
            if (seen.isEmpty()) return
            seen.forEach { image ->
                val row = dao.findById(image.id) ?: return@forEach
                save(row, VisualMapper.map(StoredLabels.read(image.labels).map { (label, percent) -> label to percent / 100f }), row.contentFormat)
            }
        }
    }

    private suspend fun save(row: ScreenshotEntity, found: VisualFinding, format: ContentFormat) {
        // What may be a picture of a screen is not filed by what that screen happens to show.
        val subcategory = found.subcategory.takeUnless { format == ContentFormat.UNKNOWN && found.screenshot > 0f }
        val tags = found.tags.map { TagOnImage(it.key, null, it.kind, TagSource.AUTO, it.confidence, false) }
        dao.saveVisual(row.id, VisualMapper.VERSION, subcategory?.id, subcategory?.let { found.confidence }, tags, judge)
    }

    private suspend fun process(id: Long) {
        val row = dao.findById(id) ?: return
        dao.claimVisual(id, VisualMapper.VERSION)
        try {
            val labels = mutableListOf<Pair<String, Float>>()
            var tiles = 0
            try {
                store.forEachTile(row.uri, Detail.SUBJECT) { tile ->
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
                    looksLikeScreen = found.screenshot >= VisualMapper.SCREENSHOT_MIN, width = row.width, height = row.height,
                )
                dao.fillContentFormat(id, format)
            }
            dao.setVisualLabels(id, StoredLabels.write(labels))
            save(row, found, format)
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
        private const val BATCH = 200

        /** Taking a print costs a fraction of looking at an image. */
        private const val PRINTS_PER_IMAGE = 4
    }
}
