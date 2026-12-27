package com.baris.screenshotvault.data.vision

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baris.screenshotvault.data.isTooHot
import com.baris.screenshotvault.data.retryingSoon
import com.baris.screenshotvault.di.VisualEntryPoint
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
    /** Safe to call as often as needed. Does nothing while analysis is turned off. */
    fun schedule()

    fun cancel()
}

private const val WORK_NAME = "visual"
private const val BATCH_SIZE = 10

class WorkManagerVisualScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val switch: VisualSwitch,
) : VisualScheduler {
    override fun schedule() {
        if (!switch.enabled) return
        val request = OneTimeWorkRequestBuilder<VisualWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .retryingSoon()
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    override fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}

/** Short batches. A hot device backs off and tries later. */
class VisualWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, VisualEntryPoint::class.java)
        if (applicationContext.isTooHot()) return Result.retry()
        return try {
            if (dependencies.visualProcessor().run(BATCH_SIZE, applicationContext::isTooHot)) {
                dependencies.visualScheduler().schedule()
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
