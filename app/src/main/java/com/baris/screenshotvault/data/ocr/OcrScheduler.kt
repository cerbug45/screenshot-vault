package com.baris.screenshotvault.data.ocr

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baris.screenshotvault.data.analysis.AnalysisOutcome
import com.baris.screenshotvault.data.analysis.AnalysisSettings
import com.baris.screenshotvault.data.analysis.AnalysisStep
import com.baris.screenshotvault.data.analysis.enqueueAnalysis
import com.baris.screenshotvault.di.AnalysisEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Asks for the pending screenshots to be processed. Safe to call as often as needed. */
interface OcrScheduler {
    /** Does nothing while the user has paused analysis. */
    fun schedule()

    fun cancel() = Unit
}

private const val WORK_NAME = "ocr"

class WorkManagerOcrScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: AnalysisSettings,
) : OcrScheduler {
    override fun schedule() = WorkManager.getInstance(context).enqueueAnalysis(WORK_NAME, OneTimeWorkRequestBuilder<OcrWorker>(), settings)

    override fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}

/** Reads texts. A hot device backs off and tries later. */
class OcrWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, AnalysisEntryPoint::class.java)
        return try {
            when (dependencies.analysisWork().run(this, applicationContext, AnalysisStep.TEXTS)) {
                AnalysisOutcome.HOT -> return Result.retry()
                AnalysisOutcome.MORE -> dependencies.ocrScheduler().schedule()
                // Only the last work asks for the pictures to be looked at. One such work covers them all, and the models of
                // both are not in memory at once.
                AnalysisOutcome.DONE -> dependencies.visualScheduler().schedule()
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
