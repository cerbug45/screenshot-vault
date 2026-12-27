package com.baris.screenshotvault.feature.gallery

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.baris.screenshotvault.R
import com.baris.screenshotvault.feature.lock.LocalLockController

/** Returns what opens the system Photo Picker; on devices without it, the contract falls back to the file picker. */
@Composable
fun rememberImagePicker(onPicked: (List<String>) -> Unit): () -> Unit {
    val context = LocalContext.current
    // A picker can return after the app has locked.
    val lock = LocalLockController.current.appLock
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        lock.whenUnlocked { onPicked(uris.map { it.toString() }) }
    }
    return {
        try {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.picker_missing, Toast.LENGTH_LONG).show()
        }
    }
}
