package com.baris.screenshotvault.feature.cloud

import android.app.Activity
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ChoiceChip
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.security.SecureScreen
import com.baris.screenshotvault.core.share.Messengers
import com.baris.screenshotvault.data.cloud.CloudAccount
import com.baris.screenshotvault.data.cloud.CloudProvider
import com.baris.screenshotvault.data.cloud.SignInState
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.feature.category.icon
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.share.AppIcon
import com.baris.screenshotvault.feature.share.ShareStatus
import com.baris.screenshotvault.feature.share.ShareViewModel
import com.baris.screenshotvault.feature.vault.SecretField
import com.baris.screenshotvault.core.vault.SecretKind

/** The provider's own icon if its app is installed, or else a cloud. */
@Composable
private fun ProviderIcon(provider: CloudProvider, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val picture = remember(provider) {
        provider.app?.let { app -> runCatching { context.packageManager.getApplicationIcon(app).toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    }
    if (picture != null) Image(picture, null, modifier.size(28.dp)) else Icon(painterResource(R.drawable.ic_cloud), null, modifier.size(28.dp), MaterialTheme.colorScheme.primary)
}

/** Asks where to connect, and takes the user through it. [onApp] is told when this build cannot sign in there itself. */
@Composable
private fun Providers(viewModel: CloudViewModel, onApp: (CloudProvider) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val state by viewModel.signingIn.collectAsStateWithLifecycle()
    var webDav by rememberSaveable { mutableStateOf(false) }
    val google = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        viewModel.googleAnswered(it.data.takeIf { _ -> it.resultCode == Activity.RESULT_OK })
    }
    LaunchedEffect(state) {
        when (val current = state) {
            is SignInState.AskGoogle -> google.launch(IntentSenderRequest.Builder(current.question.intentSender).build())
            is SignInState.Done -> {
                webDav = false
                Toast.makeText(context, resources.getString(R.string.cloud_connected, current.account.name), Toast.LENGTH_LONG).show()
                viewModel.signInShown()
            }
            is SignInState.Failed -> if (current.error == null) viewModel.signInShown()
            else -> Unit
        }
    }
    Group {
        CloudProvider.entries.forEach { provider ->
            val isReady = viewModel.isReady(provider)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = state != SignInState.Working) {
                    when {
                        !isReady -> onApp(provider)
                        provider == CloudProvider.GOOGLE_DRIVE -> viewModel.google()
                        provider == CloudProvider.WEBDAV -> webDav = true
                        else -> if (!viewModel.browser(context, provider)) Toast.makeText(context, R.string.cloud_no_browser, Toast.LENGTH_LONG).show()
                    }
                }.padding(horizontal = 16.dp, vertical = 10.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                ProviderIcon(provider)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(provider.label), style = MaterialTheme.typography.bodyLarge)
                    val text = when {
                        provider == CloudProvider.WEBDAV -> R.string.cloud_webdav_text
                        isReady -> R.string.cloud_own_account
                        else -> R.string.cloud_through_app
                    }
                    Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Chevron()
            }
        }
    }
    if (state == SignInState.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
    (state as? SignInState.Failed)?.let { failed ->
        val error = failed.error ?: return@let
        if (!webDav) {
            AlertDialog(
                onDismissRequest = viewModel::signInShown,
                title = { Text(stringResource(R.string.cloud_not_connected)) },
                text = { Text(stringResource(if (failed.isNotSetUp) R.string.cloud_not_set_up else error.label)) },
                confirmButton = { TextButton(viewModel::signInShown) { Text(stringResource(android.R.string.ok)) } },
            )
        }
    }
    if (webDav) WebDavDialog(state, { webDav = false; viewModel.signInShown() }, viewModel::webDav)
}

/** Servers people often have, with the address up to the user's own name. */
private val servers = listOf(
    "Nextcloud" to "https://", "Yandex Disk" to "https://webdav.yandex.com", "pCloud" to "https://webdav.pcloud.com", "pCloud EU" to "https://ewebdav.pcloud.com",
    "Koofr" to "https://app.koofr.net/dav/Koofr", "Mail.ru" to "https://webdav.cloud.mail.ru",
)

@Composable
private fun WebDavDialog(state: SignInState?, onDismiss: () -> Unit, onConnect: (String, String, String) -> Unit) {
    SecureScreen()
    var address by rememberSaveable { mutableStateOf("https://") }
    var user by rememberSaveable { mutableStateOf("") }
    // Not saveable: a password does not belong into the state Android writes to disk.
    var password by remember { mutableStateOf("") }
    EditDialog(
        stringResource(R.string.cloud_webdav), onDismiss, { onConnect(address, user, password) },
        address.length > 10 && !address.startsWith("http://") && user.isNotBlank() && password.isNotEmpty() && state != SignInState.Working, stringResource(R.string.cloud_connect),
    ) {
        Text(stringResource(R.string.cloud_webdav_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            servers.forEach { (name, url) -> ChoiceChip(address == url && name != "Nextcloud", { address = url }, name) }
        }
        TextFieldRow(stringResource(R.string.cloud_address), address, { address = it.trim() }, maxLength = 300)
        TextFieldRow(stringResource(R.string.cloud_user), user, { user = it }, maxLength = 200)
        SecretField(stringResource(R.string.cloud_password), password, SecretKind.PASSWORD, { password = it }, null)
        if (state == SignInState.Working) LinearProgressIndicator(Modifier.fillMaxWidth())
        (state as? SignInState.Failed)?.error?.let { Text(stringResource(it.label), color = MaterialTheme.colorScheme.error) }
    }
}

/**
 * Backs up [ids] to an account of the user's own. The folder gets the name the user types, [suggested] to begin with. With
 * several images they can also be put into one folder for each category.
 */
@Composable
fun CloudSheet(ids: Set<Long>, suggested: String?, onDismiss: () -> Unit, onStarted: () -> Unit) {
    val sharing: ShareViewModel = hiltViewModel(key = "cloud")
    ShareStatus(sharing)
    Backup(ids.size, suggested, ids.size > 1, onDismiss, onStarted, onApp = { target -> sharing.images(ids, target = target); onDismiss() }) { viewModel, account, folder -> viewModel.back(ids, account, folder) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Backup(
    count: Int, suggested: String?, canSplit: Boolean, onDismiss: () -> Unit, onStarted: () -> Unit, onApp: ((String?) -> Unit)?,
    onBack: (CloudViewModel, CloudAccount, String?) -> Unit,
) {
    val viewModel: CloudViewModel = hiltViewModel()
    val context = LocalContext.current
    val resources = LocalResources.current
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val added by viewModel.added.collectAsStateWithLifecycle()
    val otherwise = stringResource(R.string.cloud_folder_images)
    var folder by rememberSaveable { mutableStateOf(suggested ?: otherwise) }
    var isSplit by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var onlyWifi by remember { mutableStateOf(viewModel.settings.onlyWifi) }
    var smaller by remember { mutableStateOf(viewModel.settings.smaller) }
    val accounts = overview.accounts
    val account = accounts.firstOrNull { it.key == chosen } ?: viewModel.usual(accounts)
    LaunchedEffect(added) {
        val images = added ?: return@LaunchedEffect
        val text = if (images == 0) resources.getString(R.string.cloud_nothing_new) else resources.getQuantityString(R.plurals.cloud_started, images, images)
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        viewModel.addedShown()
        onStarted()
    }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 28.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.cloud_action), style = MaterialTheme.typography.titleLarge)
            if (count > 0) Text(pluralStringResource(R.plurals.images_count, count, count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (accounts.isEmpty() || adding) {
                Text(stringResource(R.string.cloud_choose), style = MaterialTheme.typography.bodyMedium)
                Providers(viewModel) { provider -> if (onApp != null) onApp(provider.app) else Toast.makeText(context, R.string.cloud_through_app_hint, Toast.LENGTH_LONG).show() }
                LaunchedEffect(accounts.size) { adding = false }
            }
            if (account != null) {
                Text(stringResource(R.string.cloud_where), style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { ChoiceChip(it.key == account.key, { chosen = it.key }, "${stringResource(it.provider.label)} · ${it.name}") }
                    if (!adding) ChoiceChip(false, { adding = true }, stringResource(R.string.cloud_add), R.drawable.ic_add)
                }
                if (!isSplit) {
                    OutlinedTextField(
                        folder, { folder = it.take(100) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.cloud_folder)) }, singleLine = true,
                        supportingText = { Text(stringResource(R.string.cloud_folder_text)) },
                    )
                }
                if (canSplit) Choice(R.string.cloud_split, R.string.cloud_split_text, isSplit) { isSplit = it }
                Choice(R.string.cloud_wifi, null, onlyWifi) { onlyWifi = it; viewModel.change { viewModel.settings.onlyWifi = it } }
                Choice(R.string.cloud_smaller, R.string.cloud_smaller_text, smaller) { smaller = it; viewModel.settings.smaller = it }
                Button({ onBack(viewModel, account, if (isSplit) null else folder.ifBlank { suggested ?: otherwise }) }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Icon(painterResource(R.drawable.ic_cloud_upload), null, Modifier.size(20.dp))
                    Text(stringResource(R.string.cloud_start), Modifier.padding(start = 8.dp))
                }
            }
            if (onApp != null) {
                val apps = remember { Messengers.clouds(context) }
                if (apps.isNotEmpty()) {
                    Text(stringResource(R.string.cloud_apps), style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        apps.forEach { app ->
                            Column(
                                Modifier.width(76.dp).clip(MaterialTheme.shapes.medium).clickable { onApp(app.packageName) }.padding(vertical = 6.dp),
                                Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally,
                            ) {
                                AppIcon(app, Modifier.size(44.dp))
                                Text(app.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(title: Int, text: Int?, isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).toggleable(isOn, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (text != null) Text(stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(isOn, null)
    }
}

/** The part of the backup screen about the user's own clouds: accounts, what to back up, and how far it is. */
@Composable
fun CloudSection(viewModel: CloudViewModel = hiltViewModel()) {
    val overview by viewModel.overview.collectAsStateWithLifecycle()
    val rooms by viewModel.rooms.collectAsStateWithLifecycle()
    val parts by viewModel.parts.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<BackupPart?>(null) }
    var leaving by remember { mutableStateOf<CloudAccount?>(null) }
    var onlyWifi by remember { mutableStateOf(viewModel.settings.onlyWifi) }
    var onlyCharging by remember { mutableStateOf(viewModel.settings.onlyCharging) }
    val context = LocalContext.current
    LaunchedEffect(overview.accounts.size) {
        adding = false
        viewModel.loadRooms()
    }
    SectionTitle(stringResource(R.string.cloud_title))
    Text(stringResource(R.string.cloud_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Progress(overview, viewModel)
    if (overview.accounts.isNotEmpty()) {
        Group {
            overview.accounts.forEach { account ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    ProviderIcon(account.provider)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(account.provider.label), style = MaterialTheme.typography.bodyLarge)
                        Text(account.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val state = overview.states[account.key]
                        val about = listOfNotNull(
                            state?.let { pluralStringResource(R.plurals.cloud_images, it.images, it.images) + " · " + DateUtils.getRelativeTimeSpanString(it.latest) },
                            rooms[account.key]?.let { room ->
                                room.total?.let { stringResource(R.string.cloud_room, Formatter.formatShortFileSize(context, (it - room.used).coerceAtLeast(0))) }
                            },
                        )
                        about.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (account.isExpired) Text(stringResource(R.string.cloud_error_sign_in), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    MoreMenu(stringResource(R.string.cloud_disconnect) to { leaving = account })
                }
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Choice(R.string.cloud_automatic, R.string.cloud_automatic_text, account.isAutomatic) { viewModel.setAutomatic(account, it) }
                }
            }
            GroupRow(
                stringResource(R.string.cloud_what), Modifier.clickable { viewModel.loadParts(); choosing = true }, R.drawable.ic_cloud_upload, stringResource(R.string.cloud_what_text),
            ) { Chevron() }
            GroupRow(stringResource(R.string.cloud_add), Modifier.clickable { adding = !adding }, R.drawable.ic_add)
        }
        Column(Modifier.padding(horizontal = 4.dp)) {
            Choice(R.string.cloud_wifi, null, onlyWifi) { onlyWifi = it; viewModel.change { viewModel.settings.onlyWifi = it } }
            Choice(R.string.cloud_charging, null, onlyCharging) { onlyCharging = it; viewModel.change { viewModel.settings.onlyCharging = it } }
        }
    }
    if (overview.accounts.isEmpty() || adding) {
        Text(stringResource(R.string.cloud_choose), style = MaterialTheme.typography.titleSmall)
        Providers(viewModel) { Toast.makeText(context, R.string.cloud_through_app_hint, Toast.LENGTH_LONG).show() }
    }
    if (choosing) PartsDialog(parts, { choosing = false }) { chosen = it; choosing = false }
    chosen?.let { part ->
        Backup(
            part.images.coerceAtLeast(0), nameOf(part).takeUnless { part.isAll }, part.isAll || part.isFavorites || part.album != null || part.tag != null,
            { chosen = null }, { chosen = null }, onApp = null,
        ) { model, account, folder -> model.back(part, account, folder) }
    }
    leaving?.let { account ->
        ConfirmDialog(
            stringResource(R.string.cloud_disconnect), stringResource(R.string.cloud_disconnect_text), stringResource(R.string.cloud_disconnect), { leaving = null },
        ) { viewModel.disconnect(account); leaving = null }
    }
}

private val BackupPart.isAll get() = name == null && category == null && !isFavorites

@Composable
private fun nameOf(part: BackupPart): String = part.name ?: stringResource(part.category?.label ?: if (part.isFavorites) R.string.nav_favorites else R.string.cloud_everything)

@Composable
private fun Progress(overview: CloudOverview, viewModel: CloudViewModel) {
    val (waiting, failed) = overview.counts
    if (waiting == 0 && failed == 0) return
    Group {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
            if (waiting > 0) {
                Text(pluralStringResource(R.plurals.cloud_waiting, waiting, waiting), style = MaterialTheme.typography.bodyLarge)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                TextButton(viewModel::cancel) { Text(stringResource(R.string.cancel)) }
            }
            if (failed > 0) {
                Text(pluralStringResource(R.plurals.cloud_failed, failed, failed), color = MaterialTheme.colorScheme.error)
                overview.error?.let { Text(stringResource(it.label), style = MaterialTheme.typography.bodySmall) }
                TextButton(viewModel::retry) { Text(stringResource(R.string.retry)) }
            }
        }
    }
}

/** Everything, favorites, a category, a tag or an album. Null while they are being counted. */
@Composable
private fun PartsDialog(parts: List<BackupPart>?, onDismiss: () -> Unit, onChoose: (BackupPart) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cloud_what)) },
        text = {
            if (parts == null) Loading(Modifier.heightIn(max = 160.dp)) else Column(Modifier.verticalScroll(rememberScrollState())) {
                parts.forEach { part ->
                    val icon = when {
                        part.category != null -> part.category.icon
                        part.isFavorites -> R.drawable.ic_favorite
                        part.album != null -> R.drawable.ic_smart
                        part.tag != null -> R.drawable.ic_tag
                        else -> R.drawable.ic_gallery
                    }
                    GroupRow(
                        nameOf(part), Modifier.clip(MaterialTheme.shapes.small).clickable { onChoose(part) }, icon,
                        if (part.images < 0) null else pluralStringResource(R.plurals.images_count, part.images, part.images),
                    )
                }
                Text(stringResource(R.string.cloud_single), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
