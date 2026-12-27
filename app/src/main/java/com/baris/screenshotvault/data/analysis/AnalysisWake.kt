package com.baris.screenshotvault.data.analysis

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.first

/**
 * Called while the app is on screen. Analysis that the system has put off is started again at once, and only then is
 * it allowed to show its notification and go on to the end. Work that is running is left alone.
 */
suspend fun wakeAnalysis(context: Context, control: AnalysisControl) {
    val manager = WorkManager.getInstance(context)
    val running = listOf("ocr", "visual").any { name ->
        manager.getWorkInfosForUniqueWorkFlow(name).first().any { it.state == WorkInfo.State.RUNNING }
    }
    if (!running) control.restart()
}
