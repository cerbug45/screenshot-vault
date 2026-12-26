package com.baris.screenshotvault.data.importing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baris.screenshotvault.di.ImportEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

interface ImportScheduler {
    /** New or continued work. */
    fun schedule()

    /** Makes sure unfinished work is queued, without adding to a chain that already exists. */
    fun resume()

    fun cancel()
}

private const val WORK_NAME = "import"
private const val CHUNK = 20

class WorkManagerImportScheduler @Inject constructor(@ApplicationContext private val context: Context) : ImportScheduler {
    // One unique chain for all batches, so two import workers never run side by side.
    private fun enqueue(policy: ExistingWorkPolicy) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, policy, OneTimeWorkRequestBuilder<ImportWorker>().build())
    }

    override fun schedule() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE)
    override fun resume() = enqueue(ExistingWorkPolicy.KEEP)
    override fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}

/** A short run; it asks for another if there is more. */
class ImportWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val dependencies = EntryPointAccessors.fromApplication(applicationContext, ImportEntryPoint::class.java)
        return try {
            val processor = dependencies.importProcessor()
            processor.prepare()
            if (processor.run(CHUNK)) dependencies.importScheduler().schedule()
            else dependencies.ocrScheduler().schedule()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Only a database problem gets here; file failures are recorded per item.
            Result.retry()
        }
    }
}
