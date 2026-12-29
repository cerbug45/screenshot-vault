package com.baris.screenshotvault

import android.app.Application
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.data.backup.BackupManager
import com.baris.screenshotvault.data.category.Categorizer
import com.baris.screenshotvault.data.category.Judge
import com.baris.screenshotvault.data.importing.ImportManager
import com.baris.screenshotvault.data.insight.InsightRunner
import com.baris.screenshotvault.data.insight.RelationRunner
import com.baris.screenshotvault.data.insight.TripRunner
import com.baris.screenshotvault.data.reminder.ReminderCenter
import com.baris.screenshotvault.data.vault.VaultTransfer
import com.baris.screenshotvault.data.vision.VisualScheduler
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.premium.Premium
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Everything here is lazy: this class is also created in the processes that read text, which must not touch the database. */
@HiltAndroidApp
class ScreenshotVaultApp : Application() {
    @Inject @ApplicationScope lateinit var scope: CoroutineScope
    @Inject lateinit var repository: Lazy<ScreenshotRepository>
    @Inject lateinit var categorizer: Lazy<Categorizer>
    @Inject lateinit var judge: Lazy<Judge>
    @Inject lateinit var insights: Lazy<InsightRunner>
    @Inject lateinit var relations: Lazy<RelationRunner>
    @Inject lateinit var trips: Lazy<TripRunner>
    @Inject lateinit var reminders: Lazy<ReminderCenter>
    @Inject lateinit var visualScheduler: Lazy<VisualScheduler>
    @Inject lateinit var backups: Lazy<BackupManager>
    @Inject lateinit var importManager: Lazy<ImportManager>

    override fun onCreate() {
        super.onCreate()
        if (!isMainProcess()) return
        // Clears up after a backup that was cut off, and picks up an unfinished import.
        backups.get()
        importManager.get()
        Premium.reload(this)
        scope.launch(Dispatchers.IO) { runCatching { Premium.renewCode(this@ScreenshotVaultApp) } }
        scope.launch(Dispatchers.IO) {
            runCatching {
                VaultTransfer.tidyUp(this@ScreenshotVaultApp)
                Outbox.clear(this@ScreenshotVaultApp)
            }
        }
        // Reads screenshots from earlier versions and anything interrupted by the last shutdown.
        scope.launch { runCatching { repository.get().resumeOcr() } }
        // A database error must not take the app down; the next start picks the work up again.
        scope.launch { runCatching { categorizer.get().run() } }
        // Learns from what the user files by hand, and files the like the same way.
        scope.launch { runCatching { judge.get().learn() } }
        scope.launch { runCatching { insights.get().run() } }
        scope.launch { runCatching { relations.get().run() } }
        scope.launch { runCatching { trips.get().run() } }
        // Sets the next alarm again, which Android forgets when the app is updated or stopped by the user.
        scope.launch { runCatching { reminders.get().check() } }
        // Picks up images analysis has not finished, for example after an update or a restart.
        scope.launch { runCatching { visualScheduler.get().schedule() } }
    }

    /** The other processes have a colon in their names. Android only tells the name itself since version 9. */
    private fun isMainProcess(): Boolean = runCatching { ':' !in File("/proc/self/cmdline").readText() }.getOrDefault(true)
}
