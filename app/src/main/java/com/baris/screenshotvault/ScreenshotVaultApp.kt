package com.baris.screenshotvault

import com.baris.screenshotvault.data.category.Categorizer
import android.app.Application
import com.baris.screenshotvault.di.ApplicationScope
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@HiltAndroidApp
class ScreenshotVaultApp : Application() {
    @Inject lateinit var repository: ScreenshotRepository
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    @Inject lateinit var categorizer: Categorizer

    override fun onCreate() {
        super.onCreate()
        // Reads screenshots from earlier versions and anything interrupted by the last shutdown.
        scope.launch { runCatching { repository.resumeOcr() } }
        // A database error must not take the app down; the next start picks the work up again.
        scope.launch { runCatching { categorizer.run() } }
    }
}
