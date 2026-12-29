package com.baris.screenshotvault.core.security

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import com.baris.screenshotvault.R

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

private const val CLIP_MS = 60_000L
private val clearing = Handler(Looper.getMainLooper())

/**
 * For what comes out of the vault: other apps can read the clipboard, so it is emptied again after a minute. Android does not
 * tell an app in the background what is on it by then, so something copied in between goes too.
 */
fun copySecret(context: Context, label: String, text: String) {
    copySensitive(context, label, text)
    val clipboard = context.applicationContext.getSystemService(ClipboardManager::class.java)
    clearing.removeCallbacksAndMessages(null)
    clearing.postDelayed({
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
    }, CLIP_MS)
    Toast.makeText(context, R.string.copied_cleared, Toast.LENGTH_SHORT).show()
}

/** Asks the keyboard not to remember what is typed in here. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NothingLearned(content: @Composable () -> Unit) = InterceptPlatformTextInput(
    interceptor = { request, next ->
        next.startInputMethod { info ->
            request.createInputConnection(info).also { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
        }
    },
    content = content,
)
