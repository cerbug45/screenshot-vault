package com.baris.screenshotvault.data.vision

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

/** Whether the user wants images looked at. Survives restarts, so analysis that was turned off stays off. */
interface VisualSwitch {
    var enabled: Boolean
}

class PrefsVisualSwitch @Inject constructor(@ApplicationContext context: Context) : VisualSwitch {
    private val store = context.getSharedPreferences("visual", Context.MODE_PRIVATE)

    override var enabled: Boolean
        get() = store.getBoolean("enabled", true)
        set(value) {
            store.edit().putBoolean("enabled", value).commit()
        }
}

interface VisualScheduler {
    /** Safe to call as often as needed. Does nothing while analysis is turned off or paused. */
    fun schedule()

    fun cancel()
}

private const val WORK_NAME = "visual"

class WorkManagerVisualScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val switch: VisualSwitch,
    private val settings: AnalysisSettings,
) : VisualScheduler {
    override fun schedule() {
        if (switch.enabled) WorkManager.getInstance(context).enqueueAnalysis(WORK_NAME, OneTimeWorkRequestBuilder<VisualWorker>(), settings)
    }

    override fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}

/** Looks at pictures. A hot device backs off and tries later. */
class VisualWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, AnalysisEntryPoint::class.java)
        return try {
            when (dependencies.analysisWork().run(this, applicationContext, AnalysisStep.PICTURES)) {
                AnalysisOutcome.HOT -> return Result.retry()
                AnalysisOutcome.MORE -> dependencies.visualScheduler().schedule()
                AnalysisOutcome.DONE -> Unit
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
