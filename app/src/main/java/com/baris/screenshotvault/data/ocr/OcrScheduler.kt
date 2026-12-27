package com.baris.screenshotvault.data.ocr

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baris.screenshotvault.data.isTooHot
import com.baris.screenshotvault.data.retryingSoon
import com.baris.screenshotvault.di.OcrEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Asks for the pending screenshots to be processed. Safe to call as often as needed. */
interface OcrScheduler {
    fun schedule()
}

private const val WORK_NAME = "ocr"
private const val BATCH_SIZE = 20

class WorkManagerOcrScheduler @Inject constructor(@ApplicationContext private val context: Context) : OcrScheduler {
    /**
     * One unique chain, so images are never processed in parallel. Appending (rather than keeping the running work)
     * means an image added just as a run finishes is still picked up; a run with nothing to do ends at once.
     */
    override fun schedule() {
        val request = OneTimeWorkRequestBuilder<OcrWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .retryingSoon()
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }
}

/** Short batches keep each run well inside the system's time limit. A hot device backs off and tries later. */
class OcrWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, OcrEntryPoint::class.java)
        if (applicationContext.isTooHot()) return Result.retry()
        return try {
            if (dependencies.ocrProcessor().run(BATCH_SIZE, applicationContext::isTooHot)) {
                dependencies.ocrScheduler().schedule()
            } else {
                // Only the last batch asks for the pictures to be looked at. One such work covers them all, and the
                // models of both are not in memory at once.
                dependencies.visualScheduler().schedule()
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only a database problem gets here; image failures are recorded per screenshot.
            Result.retry()
        }
    }
}
