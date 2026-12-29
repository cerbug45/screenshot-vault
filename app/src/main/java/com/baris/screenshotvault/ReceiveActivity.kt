package com.baris.screenshotvault

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.baris.screenshotvault.core.designsystem.VaultTheme
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.core.settings.ThemeMode
import com.baris.screenshotvault.core.share.Inbox
import com.baris.screenshotvault.data.importing.ImportManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Takes images that are shared from another app, and gives way to that app again. It shows nothing of the archive, so it also
 * works while the app is locked: like a letter box, things can be put in but not looked at.
 *
 * It stays until every image is in safe hands, as the right to read them ends with it.
 */
@AndroidEntryPoint
class ReceiveActivity : ComponentActivity() {
    @Inject lateinit var imports: ImportManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = Inbox.of(intent, packageName)
        if (uris.isEmpty()) {
            Toast.makeText(this, R.string.receive_none, Toast.LENGTH_LONG).show()
            return finish()
        }
        val theme = AppPrefs(this).theme
        setContent {
            VaultTheme(darkTheme = theme == ThemeMode.DARK || theme == ThemeMode.SYSTEM && isSystemInDarkTheme()) {
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.padding(24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                            Text(pluralStringResource(R.plurals.receive_adding, uris.size, uris.size))
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            val text = try {
                imports.importNow(uris)
                resources.getQuantityString(R.plurals.receive_added, uris.size, uris.size)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                getString(R.string.receive_none)
            }
            Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
