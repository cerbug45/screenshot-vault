package com.baris.screenshotvault.data.cloud

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.baris.screenshotvault.MainActivity
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.CloudCounts
import com.baris.screenshotvault.core.database.CloudDao
import com.baris.screenshotvault.data.image.ImageStore
import com.baris.screenshotvault.data.image.ImageStoreException
import com.baris.screenshotvault.data.retryingSoon
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.feature.category.label
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the user has chosen about uploading. */
class CloudSettings @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.getSharedPreferences("cloud", Context.MODE_PRIVATE)

    var onlyWifi: Boolean
        get() = store.getBoolean("onlyWifi", true)
        set(value) = store.edit().putBoolean("onlyWifi", value).apply()

    var onlyCharging: Boolean
        get() = store.getBoolean("onlyCharging", false)
        set(value) = store.edit().putBoolean("onlyCharging", value).apply()

    /** Smaller copies in the cloud. What is on the phone stays as it is. */
    var smaller: Boolean
        get() = store.getBoolean("smaller", false)
        set(value) = store.edit().putBoolean("smaller", value).apply()

    /** The account that was used last. */
    var last: String?
        get() = store.getString("last", null)
        set(value) = store.edit().putString("last", value).apply()
}

/** The images the user wants in their own cloud, and the work that brings them there. */
@Singleton
class CloudQueue @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: CloudDao,
    private val accounts: CloudAccounts,
    val settings: CloudSettings,
) {
    val counts: Flow<CloudCounts> get() = dao.observeCounts()

    /**
     * Puts [ids] into the folder called [folder], or each into one called like its category if that is null. Returns how many
     * were not there yet.
     */
    suspend fun add(ids: Collection<Long>, account: CloudAccount, folder: String?): Int {
        var added = 0
        if (folder != null) {
            ids.chunked(PART).forEach { added += dao.enqueue(it, account.key, CloudNames.clean(folder)) }
        } else {
            val names = ids.groupBy { id -> folderOf(dao.file(id)?.categoryId) }
            names.forEach { (name, of) -> of.chunked(PART).forEach { added += dao.enqueue(it, account.key, name) } }
        }
        settings.last = account.key
        schedule()
        return added
    }

    /** The folder a category gets if the user names none. */
    fun folderOf(categoryId: Long?): String =
        CloudNames.clean(context.getString(CatalogCategory.fromId(categoryId)?.label ?: R.string.category_none))

    /** Uploads what is new, for accounts where the user wants that. */
    suspend fun addNew() {
        accounts.all.value.filter { it.isAutomatic && !it.isExpired }.forEach { account ->
            val missing = dao.missing(account.key)
            if (missing.isNotEmpty()) add(missing, account, folder = null)
        }
    }

    fun setAutomatic(account: CloudAccount, isOn: Boolean) {
        accounts.change(account.key) { it.copy(isAutomatic = isOn) }
        val work = WorkManager.getInstance(context)
        if (accounts.all.value.any { it.isAutomatic }) {
            val often = PeriodicWorkRequestBuilder<CloudWatchWorker>(6, TimeUnit.HOURS).setConstraints(constraints()).build()
            work.enqueueUniquePeriodicWork(WATCH, ExistingPeriodicWorkPolicy.UPDATE, often)
        } else {
            work.cancelUniqueWork(WATCH)
        }
    }

    private fun constraints() = Constraints.Builder().setRequiredNetworkType(if (settings.onlyWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresCharging(settings.onlyCharging).build()

    /** Replaces work that waits, so that a changed choice counts at once. What is uploading is taken up again. */
    fun schedule(isChanged: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<CloudWorker>().setConstraints(constraints()).retryingSoon().build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, if (isChanged) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    suspend fun retry() {
        dao.retryFailed()
        schedule()
    }

    suspend fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
        dao.deleteAllTasks()
    }

    /** Leaves everything in the cloud as it is; only this device forgets the account. */
    suspend fun disconnect(account: CloudAccount, clients: CloudClients) {
        accounts.forget(account.key)
        clients.forget(account.key)
        dao.deleteTasks(account.key)
        dao.forgetCopies(account.key)
    }

    companion object {
        const val WORK = "cloud"
        private const val WATCH = "cloud-watch"
        private const val PART = 200
    }
}

/** Copies the image out of the user's files first: a file must not change its length on the way. */
class AndroidCloudSource @Inject constructor(@ApplicationContext private val context: Context, private val dao: CloudDao, private val store: ImageStore) : CloudSource {
    override suspend fun prepare(id: Long, smaller: Boolean): CloudSource.Prepared? = withContext(Dispatchers.IO) {
        val image = dao.file(id) ?: return@withContext null
        val copy = File(File(context.cacheDir, DIR).apply { mkdirs() }, UUID.randomUUID().toString())
        try {
            val isSmaller = smaller && shrink(image.uri, copy) && copy.length() < image.fileSize
            if (!isSmaller) store.read(image.uri) { input -> copy.outputStream().use { input.copyTo(it) } }
            val name = CloudNames.clean(image.displayName, "image")
            val file = LocalFile(
                if (isSmaller) name.substringBeforeLast('.') + ".jpg" else name, if (isSmaller) "image/jpeg" else image.mimeType.ifEmpty { "image/*" },
                copy.length(), image.dateModified.takeIf { it > 0 } ?: image.dateAdded, copy::inputStream,
            )
            CloudSource.Prepared(file) { copy.delete() }
        } catch (e: CancellationException) {
            copy.delete()
            throw e
        } catch (e: ImageStoreException) {
            copy.delete()
            throw CloudException(CloudError.IMAGE, cause = e)
        } catch (e: IOException) {
            copy.delete()
            throw CloudException(CloudError.IMAGE, cause = e)
        }
    }

    private suspend fun shrink(uri: String, to: File): Boolean = try {
        val picture = store.picture(uri, PIXELS)
        try {
            to.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        } finally {
            picture.recycle()
        }
    } catch (_: OutOfMemoryError) {
        false
    }

    companion object {
        const val DIR = "cloud"
        private const val PIXELS = 3_000_000L
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface CloudEntryPoint {
    fun cloudDao(): CloudDao
    fun cloudQueue(): CloudQueue
    fun cloudAccounts(): CloudAccounts
    fun cloudClients(): CloudClients
    fun cloudSource(): AndroidCloudSource
}

private fun Context.cloud() = EntryPointAccessors.fromApplication(applicationContext, CloudEntryPoint::class.java)

/** Uploads what is waiting, also while the app is not open. */
class CloudWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override suspend fun doWork(): Result {
        val cloud = applicationContext.cloud()
        val dao = cloud.cloudDao()
        File(applicationContext.cacheDir, AndroidCloudSource.DIR).deleteRecursively()
        dao.recover()
        val waiting = dao.observeCounts().first().waiting
        if (waiting == 0) return Result.success()
        show(0, waiting)
        val accounts = cloud.cloudAccounts()
        val uploader = CloudUploader(
            dao, accounts::find, cloud.cloudClients()::of, cloud.cloudSource(), onExpired = { key -> accounts.change(key) { it.copy(isExpired = true) } }, renew = cloud.cloudClients()::renew,
        )
        val outcome = coroutineScope {
            val news = launch {
                var total = waiting
                while (isActive) {
                    delay(NEWS_MS)
                    val left = dao.observeCounts().first().waiting
                    // More may have been added since.
                    total = maxOf(total, left)
                    manager.notify(NOTIFICATION, notification(total - left, total))
                }
            }
            try {
                uploader.run(cloud.cloudQueue().settings.smaller)
            } finally {
                news.cancel()
            }
        }
        return if (outcome == CloudOutcome.LATER) Result.retry() else Result.success()
    }

    /** Android may not allow it right now; the work then goes on without, for as long as it may. */
    private suspend fun show(done: Int, total: Int) {
        try {
            val notification = notification(done, total)
            setForeground(
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) ForegroundInfo(NOTIFICATION, notification)
                else ForegroundInfo(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // See above.
        }
    }

    private fun notification(done: Int, total: Int): Notification {
        val context = applicationContext
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.cloud_title), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        val open = PendingIntent.getActivity(
            context, 4, Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_cloud_upload).setContentTitle(context.getString(R.string.cloud_uploading))
            .setContentText(context.getString(R.string.statistics_of, "$done", "$total")).setProgress(total, done, false)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_PROGRESS)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.cancel), WorkManager.getInstance(context).createCancelPendingIntent(id)).build())
            .build()
    }

    private companion object {
        const val CHANNEL = "cloud"
        const val NOTIFICATION = 5
        const val NEWS_MS = 1_500L
    }
}

/** Looks for new images now and then. */
class CloudWatchWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        applicationContext.cloud().cloudQueue().addNew()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }
}
