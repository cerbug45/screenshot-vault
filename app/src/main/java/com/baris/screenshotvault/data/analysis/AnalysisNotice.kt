package com.baris.screenshotvault.data.analysis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.StringRes
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import com.baris.screenshotvault.MainActivity
import com.baris.screenshotvault.R
import com.baris.screenshotvault.di.AnalysisEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlin.coroutines.cancellation.CancellationException

private const val CHANNEL = "analysis"
private const val NOTIFICATION_ID = 1

/**
 * The notification that lets analysis go on while the app is not open. Only there if the user has asked for it. It says how
 * far the work has come and nothing about the images, and has a button that stops the work.
 */
internal class AnalysisNotice(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun build(@StringRes text: Int, done: Int, total: Int): Notification {
        manager.createNotificationChannel(
            // Low: it is there to be looked up, not to ask for attention.
            NotificationChannel(CHANNEL, context.getString(R.string.analysis_title), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        )
        val open = PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val pause = PendingIntent.getBroadcast(context, 0, Intent(context, AnalysisReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_eye).setContentTitle(context.getString(text))
            .setContentText(context.getString(R.string.statistics_of, "$done", "$total")).setProgress(total, done, total == 0)
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_PROGRESS)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.analysis_pause), pause).build())
            .build()
    }

    /** False if Android does not allow it right now, for example because the app is not open. The work then goes on without. */
    suspend fun start(worker: CoroutineWorker, @StringRes text: Int, done: Int, total: Int): Boolean = try {
        val notification = build(text, done, total)
        worker.setForeground(
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) ForegroundInfo(NOTIFICATION_ID, notification)
            else ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC),
        )
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    fun update(@StringRes text: Int, done: Int, total: Int) = manager.notify(NOTIFICATION_ID, build(text, done, total))
}

/** The button on the notification. */
class AnalysisReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        EntryPointAccessors.fromApplication(context.applicationContext, AnalysisEntryPoint::class.java).analysisControl().pause()
}
