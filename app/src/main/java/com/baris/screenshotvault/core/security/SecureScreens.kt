package com.baris.screenshotvault.core.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** Counts the visible parts of the app that must not be photographed or shown among the recent apps. */
object SecureScreens {
    var count by mutableIntStateOf(0)
        private set

    val active: Boolean get() = count > 0

    internal fun enter() { count++ }

    internal fun leave() { count-- }
}

/** While this is part of the screen, the window blocks screenshots and has no picture among the recent apps. */
@Composable
fun SecureScreen() {
    DisposableEffect(Unit) {
        SecureScreens.enter()
        onDispose { SecureScreens.leave() }
    }
}

/** Android 13 and later then hide the text in the preview they show after copying. */
fun copySensitive(context: Context, label: String, text: String) {
    val clip = ClipData.newPlainText(label, text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
