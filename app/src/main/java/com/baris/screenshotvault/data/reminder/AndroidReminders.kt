package com.baris.screenshotvault.data.reminder

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.baris.screenshotvault.MainActivity
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.ReminderEntity
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.di.ReminderEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.launch

private const val CHANNEL = "reminders"
private const val ACTION_DUE = "com.baris.screenshotvault.REMINDER_DUE"
private const val ACTION_DONE = "com.baris.screenshotvault.REMINDER_DONE"
private const val EXTRA_ID = "id"

class SystemReminderAlarm @Inject constructor(@ApplicationContext private val context: Context) : ReminderAlarm {
    private val manager = context.getSystemService(AlarmManager::class.java)

    private fun intent() = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(ACTION_DUE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // Not exact, which would need a permission of its own: Android may be some minutes late while the device sleeps.
    override fun set(at: Long) = manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent())

    override fun cancel() = manager.cancel(intent())
}

class SystemReminderNotifier @Inject constructor(@ApplicationContext private val context: Context) : ReminderNotifier {
    private val manager = context.getSystemService(NotificationManager::class.java)

    override fun isAllowed(): Boolean = manager.areNotificationsEnabled()

    override fun show(reminder: ReminderEntity) {
        if (!isAllowed()) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminders_title), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_REMINDERS, true)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val done = PendingIntent.getBroadcast(
            context, reminder.id.toInt(), Intent(context, ReminderReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_ID, reminder.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun builder(title: String) = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_bell).setContentTitle(title)
            .setContentIntent(open).setAutoCancel(true).setCategory(Notification.CATEGORY_REMINDER)
        val neutral = context.getString(R.string.reminder_notification)
        // With the app locked, its contents are not for everyone who sees the phone.
        val locked = AppPrefs(context).lockEnabled
        manager.notify(
            CHANNEL, reminder.id.toInt(),
            builder(if (locked) neutral else reminder.title)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(builder(neutral).build())
                .addAction(Notification.Action.Builder(null, context.getString(R.string.reminder_done), done).build())
                .build(),
        )
    }

    override fun dismiss(id: Long) = manager.cancel(CHANNEL, id.toInt())
}

/** Also called after a restart of the device, which forgets every alarm, and when its clock or time zone has changed. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val dependencies = EntryPointAccessors.fromApplication(context.applicationContext, ReminderEntryPoint::class.java)
        val pending = goAsync()
        dependencies.scope().launch {
            try {
                val id = intent.getLongExtra(EXTRA_ID, 0)
                if (intent.action == ACTION_DONE && id > 0) dependencies.reminders().done(id) else dependencies.reminders().check()
            } catch (_: Exception) {
                // The next start of the app looks again.
            } finally {
                pending.finish()
            }
        }
    }
}
