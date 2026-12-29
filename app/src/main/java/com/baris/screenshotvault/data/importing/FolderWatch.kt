package com.baris.screenshotvault.data.importing

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baris.screenshotvault.core.database.ImportDao
import com.baris.screenshotvault.core.premium.Entitlements
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.di.ImportEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Remembers the watched folders: the number of each source and the time of the newest image that has been dealt with. */
interface WatchList {
    val folders: StateFlow<Map<Long, Long>>
    fun set(sourceId: Long, since: Long?)
}

/** Has the watched folders looked at now and then while the app is closed. */
interface WatchScheduler {
    fun set(active: Boolean)
}

/**
 * Brings in the new images of folders the user has chosen for it. Android does not tell an app about new files in a folder
 * without access to all images, which this app does not ask for, so the folders are read: whenever the app is opened and
 * every few hours. What is already here is recognised by its content, as with any import.
 */
@Singleton
class FolderWatch @Inject constructor(
    private val list: WatchList,
    private val dao: ImportDao,
    private val access: FolderAccess,
    private val imports: ImportManager,
    private val entitlements: Entitlements,
    private val scheduler: WatchScheduler,
) {
    private val checking = Mutex()
    val folders: StateFlow<Map<Long, Long>> get() = list.folders

    /** Only what is added from now on; the rest of the folder can be imported by hand. */
    fun watch(sourceId: Long, on: Boolean) {
        list.set(sourceId, if (on) System.currentTimeMillis() else null)
        scheduler.set(list.folders.value.isNotEmpty())
    }

    /** Returns how many images were found. */
    suspend fun check(): Int = checking.withLock {
        if (list.folders.value.isEmpty() || !entitlements.has(PremiumFeature.WATCH)) return 0
        var count = 0
        for ((id, since) in list.folders.value) {
            val source = dao.source(id)
            if (source == null || source.accessState == "HIDDEN") {
                watch(id, false)
                continue
            }
            if (!access.hasAccess(source.treeUri)) continue
            val new = try {
                access.images(source.treeUri, true).filter { it.modified > since }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue // The card may be out, or the provider busy. The next time will do.
            }
            if (new.isEmpty()) continue
            imports.importNow(new.map { it.uri }, id)
            // A file from the future would otherwise keep everything after it out.
            list.set(id, new.maxOf { it.modified }.coerceAtMost(maxOf(since, System.currentTimeMillis())))
            count += new.size
        }
        count
    }
}

class PreferencesWatchList @Inject constructor(@ApplicationContext context: Context) : WatchList {
    private val store = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(
        store.all.mapNotNull { (key, value) -> (key.toLongOrNull() ?: return@mapNotNull null) to (value as? Long ?: return@mapNotNull null) }.toMap(),
    )
    override val folders = state.asStateFlow()

    override fun set(sourceId: Long, since: Long?) {
        val key = sourceId.toString()
        store.edit().apply { if (since == null) remove(key) else putLong(key, since) }.apply()
        state.value = if (since == null) state.value - sourceId else state.value + (sourceId to since)
    }
}

class WorkManagerWatchScheduler @Inject constructor(@ApplicationContext private val context: Context) : WatchScheduler {
    override fun set(active: Boolean) {
        val manager = WorkManager.getInstance(context)
        if (!active) {
            manager.cancelUniqueWork(NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<WatchWorker>(HOURS, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build()
        manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private companion object {
        const val NAME = "watch"
        const val HOURS = 3L
    }
}

class WatchWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        return try {
            EntryPointAccessors.fromApplication(applicationContext, ImportEntryPoint::class.java).folderWatch().check()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success() // It comes round again anyway.
        }
    }
}
