package com.baris.screenshotvault.data.vision

import com.baris.screenshotvault.core.category.FormatDetector
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.core.database.TagOnImage
import com.baris.screenshotvault.data.HeavyWorkGate
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.domain.model.ContentFormat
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
) {
    private val running = Mutex()

    /** Processes up to [limit] images. True if untried ones are still waiting. */
    suspend fun run(limit: Int, shouldPause: () -> Boolean = { false }): Boolean = running.withLock {
        try {
            for (id in dao.visualQueue(VisualMapper.VERSION, MAX_ATTEMPTS, limit)) {
                if (!switch.enabled || gate.importRunning() || shouldPause()) return false
                gate.exclusive { process(id) }
            }
            switch.enabled && !gate.importRunning() && dao.untriedVisualCount(VisualMapper.VERSION) > 0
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
                    analyzer.analyze(tile.bitmap).forEach { labels += it.label to it.confidence }
                    // A very long screenshot is judged by its top; the rest costs battery and adds little.
                    if (++tiles >= MAX_TILES && !tile.isLast) throw EnoughSeen()
                }
            } catch (_: EnoughSeen) {
            }
            val found = VisualMapper.map(labels)
            if (row.contentFormat == ContentFormat.UNKNOWN) {
                val format = FormatDetector.detect(row.displayName, row.mimeType, store.hasCameraExif(row.uri))
                dao.fillContentFormat(id, format)
            }
            val tags = found.tags.map { TagOnImage(it.key, null, it.kind, TagSource.AUTO, it.confidence, false) }
            dao.saveVisual(id, VisualMapper.VERSION, found.subcategory?.id, found.confidence, tags)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { dao.releaseVisual(id) }
            throw e
        } catch (e: Exception) {
            dao.failVisual(id)
        } catch (e: OutOfMemoryError) {
            dao.failVisual(id)
        } catch (e: LinkageError) {
            dao.failVisual(id)
        }
    }

    private class EnoughSeen : RuntimeException()

    companion object {
        const val MAX_ATTEMPTS = 3
        private const val MAX_TILES = 3
    }
}
