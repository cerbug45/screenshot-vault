package com.baris.screenshotvault.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import com.baris.screenshotvault.BuildConfig
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.core.settings.ThemeMode
import com.baris.screenshotvault.data.backup.BackupLog
import com.baris.screenshotvault.feature.cloud.CloudSection
import com.baris.screenshotvault.feature.lock.LocalLockController
import com.baris.screenshotvault.feature.premium.AdPrivacyRow
import com.baris.screenshotvault.feature.premium.isPremium
import com.baris.screenshotvault.feature.premium.openPrivacyPolicy
import java.text.DateFormat
import java.util.Date

/** The parts of the settings that have a screen of their own, besides backup and premium. */
enum class SettingsPage(@StringRes val title: Int) {
    LOCK(R.string.lock_title), ANALYSIS(R.string.analysis_title), PRIVACY(R.string.settings_privacy)
}

/** One short list. What is behind a row is only seen by who is looking for it. */
@Composable
fun SettingsScreen(prefs: AppPrefs, onBack: () -> Unit, onPremium: () -> Unit, onBackup: () -> Unit, onPage: (SettingsPage) -> Unit) {
    val context = LocalContext.current
    val version = BuildConfig.VERSION_NAME
    val lock = LocalLockController.current.appLock
    Page(stringResource(R.string.settings), onBack) {
        Group {
            GroupRow(
                stringResource(R.string.premium_title), Modifier.clickable(onClick = onPremium), R.drawable.ic_star,
                stringResource(if (isPremium()) R.string.premium_on else R.string.premium_subtitle),
            ) { Chevron() }
        }
        SettingsTitle(stringResource(R.string.settings_theme))
        ThemeChoice(prefs.theme) { prefs.theme = it }
        Group(Modifier.padding(top = 20.dp)) {
            GroupRow(
                stringResource(R.string.lock_title), Modifier.clickable { onPage(SettingsPage.LOCK) }, R.drawable.ic_lock,
                stringResource(if (lock.enabled) R.string.state_on else R.string.state_off),
            ) { Chevron() }
            GroupRow(
                stringResource(R.string.analysis_title), Modifier.clickable { onPage(SettingsPage.ANALYSIS) }, R.drawable.ic_text,
                stringResource(R.string.settings_analysis_text),
            ) { Chevron() }
            GroupRow(
                stringResource(R.string.backup_title), Modifier.clickable(onClick = onBackup), R.drawable.ic_backup,
                BackupLog.last(context).takeIf { it > 0 }?.let { stringResource(R.string.backup_last, DateFormat.getDateInstance().format(Date(it))) }
                    ?: stringResource(R.string.backup_never),
            ) { Chevron() }
            GroupRow(
                stringResource(R.string.settings_privacy), Modifier.clickable { onPage(SettingsPage.PRIVACY) }, R.drawable.ic_shield,
                stringResource(R.string.settings_privacy_short),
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

@Composable
fun SettingsPageScreen(page: SettingsPage, prefs: AppPrefs, onBack: () -> Unit) = Page(stringResource(page.title), onBack) {
    when (page) {
        SettingsPage.LOCK -> AppLockSection()
        SettingsPage.ANALYSIS -> AnalysisSection()
        SettingsPage.PRIVACY -> {
            val context = LocalContext.current
            Group {
                GroupRow(stringResource(R.string.settings_privacy_text), icon = R.drawable.ic_shield)
                AdPrivacyRow()
                GroupRow(stringResource(R.string.privacy_policy), Modifier.clickable { context.openPrivacyPolicy() }, R.drawable.ic_info) { Chevron() }
                GroupRow(stringResource(R.string.settings_intro), Modifier.clickable { prefs.onboardingDone = false }, R.drawable.ic_bulb) { Chevron() }
            }
        }
    }
}

@Composable
fun BackupScreen(onBack: () -> Unit) = Page(stringResource(R.string.backup_title), onBack) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CloudSection()
        SectionTitle(stringResource(R.string.backup_file), Modifier.padding(top = 8.dp))
        BackupSection()
    }
}

@Composable
private fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title, onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp), content = content,
        )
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
