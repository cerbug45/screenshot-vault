package com.baris.screenshotvault.data.analysis

import android.content.Context
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.category.VisualMapper
import com.baris.screenshotvault.core.database.ScreenshotDao
import com.baris.screenshotvault.data.ocr.OcrProcessor
import com.baris.screenshotvault.data.retryingSoon
import com.baris.screenshotvault.data.vision.VisualProcessor
import com.baris.screenshotvault.data.vision.VisualSwitch
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Android stops ordinary work after ten minutes; this is comfortably before. */
private const val WORK_MS = 8 * 60_000L

/** Large, as time ends a run. It only makes sure that a run looks at the database again now and then. */
private const val IMAGES = 1_000

/** Texts are read one after the other, whatever is asked for. A second worker opens the next image meanwhile; a third would only wait. */
private const val READERS = 2
private const val NOTICE_MS = 2_000L
private const val COOLING_MS = 20_000L

internal fun WorkManager.enqueueAnalysis(name: String, request: OneTimeWorkRequest.Builder, settings: AnalysisSettings) {
    if (settings.paused) return
    val constraints = Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresCharging(settings.pace == Pace.SAVING).build()
    // Appending (rather than keeping the running work) means an image added just as a run finishes is still picked up; a
    // run with nothing to do ends at once. One unique chain, so there is never a second run beside the first.
    enqueueUniqueWork(name, ExistingWorkPolicy.APPEND_OR_REPLACE, request.setConstraints(constraints).retryingSoon().build())
}

enum class AnalysisStep(@StringRes val label: Int) { TEXTS(R.string.analysis_reading), PICTURES(R.string.analysis_looking) }

/** What came of one piece of work. MORE: images are waiting. HOT: the device has to cool down first. */
enum class AnalysisOutcome { DONE, MORE, HOT }

/** Runs analysis inside a worker: for some minutes, or to the end if the user lets it go on in the background. */
class AnalysisWork @Inject constructor(
    private val settings: AnalysisSettings,
    private val device: DeviceState,
    private val texts: OcrProcessor,
    private val pictures: VisualProcessor,
    private val switch: VisualSwitch,
    private val dao: ScreenshotDao,
) {
    private suspend fun process(step: AnalysisStep, shouldPause: () -> Boolean): Boolean {
        val workers = { device.workers(settings.pace) }
        return when (step) {
            AnalysisStep.TEXTS -> texts.run(IMAGES, { workers().coerceAtMost(READERS) }, shouldPause)
            AnalysisStep.PICTURES -> pictures.run(IMAGES, workers, shouldPause)
        }
    }

    suspend fun run(worker: CoroutineWorker, context: Context, first: AnalysisStep): AnalysisOutcome {
        if (settings.paused) return AnalysisOutcome.DONE
        if (device.isTooHot()) return AnalysisOutcome.HOT
        if (settings.inBackground && count(first).let { it.first < it.second }) {
            val notice = AnalysisNotice(context)
            val (done, total) = count(first)
            if (notice.start(worker, first.label, done, total)) return toTheEnd(notice, first)
        }
        val until = SystemClock.elapsedRealtime() + WORK_MS
        val more = process(first) { settings.paused || device.isTooHot() || SystemClock.elapsedRealtime() >= until }
        return if (more && !settings.paused) AnalysisOutcome.MORE else AnalysisOutcome.DONE
    }

    /** From the background no second notification of this kind could be started, so both steps are done in one go. */
    private suspend fun toTheEnd(notice: AnalysisNotice, first: AnalysisStep): AnalysisOutcome = coroutineScope {
        for (step in AnalysisStep.entries.drop(first.ordinal)) {
            if (step == AnalysisStep.PICTURES && !switch.enabled) break
            val news = tell(notice, step)
            try {
                while (process(step) { settings.paused || device.isTooHot() } && !settings.paused) while (device.isTooHot() && !settings.paused) delay(COOLING_MS)
            } finally {
                news.cancel()
            }
        }
        AnalysisOutcome.DONE
    }

    private fun CoroutineScope.tell(notice: AnalysisNotice, step: AnalysisStep) = launch {
        while (isActive) {
            val (done, total) = count(step)
            notice.update(step.label, done, total)
            delay(NOTICE_MS)
        }
    }

    private suspend fun count(step: AnalysisStep): Pair<Int, Int> = when (step) {
        AnalysisStep.TEXTS -> dao.ocrCounts().let { it.completed + it.failed to it.total }
        AnalysisStep.PICTURES -> dao.visualCounts(VisualMapper.VERSION).let { it.done + it.failed to it.total }
    }
}
