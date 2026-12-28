package com.baris.screenshotvault.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.feature.premium.PremiumSection
import com.baris.screenshotvault.feature.premium.AdPrivacyRow
import com.baris.screenshotvault.core.settings.ThemeMode

@Composable
fun SettingsScreen(prefs: AppPrefs, onBack: () -> Unit) {
    val context = LocalContext.current
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.settings), onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp),
        ) {
            SettingsTitle(stringResource(R.string.premium_title))
            PremiumSection()
            SettingsTitle(stringResource(R.string.settings_theme))
            ThemeChoice(prefs.theme) { prefs.theme = it }
            SettingsTitle(stringResource(R.string.lock_title))
            AppLockSection()
            SettingsTitle(stringResource(R.string.analysis_title))
            AnalysisSection()
            SettingsTitle(stringResource(R.string.backup_title))
            BackupSection()
            SettingsTitle(stringResource(R.string.settings_privacy))
            Group {
                GroupRow(stringResource(R.string.settings_privacy_text), icon = R.drawable.ic_shield)
                AdPrivacyRow()
                GroupRow(
                    stringResource(R.string.settings_intro),
                    Modifier.clickable { prefs.onboardingDone = false },
                    icon = R.drawable.ic_info,
                ) { Chevron() }
            }
            Text(
                stringResource(R.string.settings_version, version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
        }
    }
}

/** The backup settings on their own, for the card on Home. */
@Composable
fun BackupScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.backup_title), onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp)) {
            BackupSection()
        }
    }
}

@Composable
private fun SettingsTitle(text: String) = SectionTitle(text, Modifier.padding(start = 4.dp, top = 12.dp))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeChoice(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        ThemeMode.entries.forEach { mode ->
            SegmentedButton(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(mode.ordinal, ThemeMode.entries.size),
                modifier = Modifier.fillMaxHeight(),
                // The fill already says which one is on; a tick would only push longer names onto two lines.
                icon = {},
            ) {
                Text(
                    stringResource(
                        when (mode) {
                            ThemeMode.SYSTEM -> R.string.theme_system
                            ThemeMode.LIGHT -> R.string.theme_light
                            ThemeMode.DARK -> R.string.theme_dark
                        },
                    ),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
