package com.baris.screenshotvault

import com.baris.screenshotvault.data.category.Categorizer
import android.app.Application
import com.baris.screenshotvault.core.share.Outbox
import com.baris.screenshotvault.data.vault.VaultTransfer
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.feature.premium.Premium
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@HiltAndroidApp
class ScreenshotVaultApp : Application() {
    @Inject lateinit var repository: ScreenshotRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    @Inject lateinit var categorizer: Categorizer

    @Inject lateinit var judge: com.baris.screenshotvault.data.category.Judge

    @Inject lateinit var insights: com.baris.screenshotvault.data.insight.InsightRunner

    @Inject lateinit var relations: com.baris.screenshotvault.data.insight.RelationRunner

    @Inject lateinit var trips: com.baris.screenshotvault.data.insight.TripRunner

    @Inject lateinit var reminders: com.baris.screenshotvault.data.reminder.ReminderCenter

    @Inject lateinit var visualScheduler: com.baris.screenshotvault.data.vision.VisualScheduler

    /** Created at start so that it clears up after a backup that was cut off. */
    @Inject lateinit var backups: com.baris.screenshotvault.data.backup.BackupManager

    /** Created at start so that an unfinished import is picked up again. */
    @Inject lateinit var importManager: com.baris.screenshotvault.data.importing.ImportManager

    override fun onCreate() {
        super.onCreate()
        Premium.reload(this)
        scope.launch(Dispatchers.IO) { runCatching { Premium.renewCode(this@ScreenshotVaultApp) } }
        scope.launch(Dispatchers.IO) {
            runCatching {
                VaultTransfer.tidyUp(this@ScreenshotVaultApp)
                Outbox.clear(this@ScreenshotVaultApp)
            }
        }
        // Reads screenshots from earlier versions and anything interrupted by the last shutdown.
        scope.launch { runCatching { repository.resumeOcr() } }
        // A database error must not take the app down; the next start picks the work up again.
        scope.launch { runCatching { categorizer.run() } }
        // Learns from what the user files by hand, and files the like the same way.
        scope.launch { runCatching { judge.learn() } }
        scope.launch { runCatching { insights.run() } }
        scope.launch { runCatching { relations.run() } }
        scope.launch { runCatching { trips.run() } }
        // Sets the next alarm again, which Android forgets when the app is updated or stopped by the user.
        scope.launch { runCatching { reminders.check() } }
        // Picks up images analysis has not finished, for example after an update or a restart.
        scope.launch { runCatching { visualScheduler.schedule() } }
    }
}
