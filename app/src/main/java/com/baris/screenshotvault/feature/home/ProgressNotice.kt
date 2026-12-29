package com.baris.screenshotvault.feature.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.settings.AppPrefs

/**
 * Reading goes on while the app is closed, but since Android 13 its notification only shows if the user has allowed it. Offered
 * where the progress stands and there is something to follow, never by itself, and not again after an answer.
 */
@Composable
fun ProgressNotice(inBackground: Boolean, modifier: Modifier = Modifier) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !inBackground) return
    val context = LocalContext.current
    val prefs = remember { AppPrefs(context) }
    var open by remember {
        mutableStateOf(!prefs.askedForProgress && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        prefs.askedForProgress = true
        open = false
    }
    if (open) TextButton({ ask.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier) { Text(stringResource(R.string.progress_notice)) }
}
