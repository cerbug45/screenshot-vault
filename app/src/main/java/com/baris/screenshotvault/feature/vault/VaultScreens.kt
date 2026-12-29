package com.baris.screenshotvault.feature.vault

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.core.database.NameCount
import com.baris.screenshotvault.core.database.VaultDao
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ChoiceField
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.insight.SensitiveKind
import com.baris.screenshotvault.core.insight.SensitiveScanner
import com.baris.screenshotvault.core.security.BiometricGate
import com.baris.screenshotvault.core.security.SecureScreen
import com.baris.screenshotvault.core.security.NothingLearned
import com.baris.screenshotvault.core.security.copySecret
import com.baris.screenshotvault.core.vault.SecretKind
import com.baris.screenshotvault.core.vault.VaultEntry
import com.baris.screenshotvault.core.vault.VaultImage
import com.baris.screenshotvault.data.vault.Vault
import com.baris.screenshotvault.data.vault.VaultState
import com.baris.screenshotvault.data.vault.VaultTransfer
import com.baris.screenshotvault.data.vault.decodePicture
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.gallery.GridState
import com.baris.screenshotvault.feature.gallery.GridStateContent
import com.baris.screenshotvault.feature.gallery.asGridState
import com.baris.screenshotvault.feature.lock.LocalLockController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@get:StringRes
val SensitiveKind.label: Int
    get() = when (this) {
        SensitiveKind.IDENTITY -> R.string.sensitive_identity
        SensitiveKind.PASSPORT -> R.string.sensitive_passport
        SensitiveKind.LICENCE -> R.string.sensitive_licence
        SensitiveKind.CARD -> R.string.sensitive_card
        SensitiveKind.IBAN -> R.string.sensitive_iban
        SensitiveKind.BANK_ACCOUNT -> R.string.sensitive_bank_account
        SensitiveKind.PHONE -> R.string.sensitive_phone
        SensitiveKind.EMAIL -> R.string.sensitive_email
        SensitiveKind.ADDRESS -> R.string.sensitive_address
        SensitiveKind.INVOICE -> R.string.sensitive_invoice
        SensitiveKind.HEALTH -> R.string.sensitive_health
        SensitiveKind.PRESCRIPTION -> R.string.sensitive_prescription
        SensitiveKind.CHAT -> R.string.sensitive_chat
        SensitiveKind.OTHER -> R.string.sensitive_other
    }

@HiltViewModel
class VaultViewModel @Inject constructor(
    private val vault: Vault,
    private val dao: VaultDao,
    private val transfer: VaultTransfer,
    insights: InsightDao,
) : ViewModel() {
    enum class Notice(@StringRes val text: Int) { FAILED(R.string.error_unknown), CHANGED(R.string.vault_changed), WRONG(R.string.vault_wrong), PUT_BACK(R.string.vault_put_back_done) }

    val state = vault.state
    val hasBiometrics: Boolean get() = vault.hasBiometrics
    val secretKind: SecretKind get() = vault.secretKind ?: SecretKind.PIN

    /** Null until they have been read. */
    val entries: StateFlow<List<VaultEntry>?> = vault.entries
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), null)

    val found: StateFlow<List<NameCount>> = insights.observeFindingCounts()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val mutableNotice = MutableStateFlow<Notice?>(null)
    val notice = mutableNotice.asStateFlow()

    fun noticeShown() { mutableNotice.value = null }

    fun lock() = vault.close()

    fun tidyUp() = run { vault.removeOrphans(vault.entries.first()) }

    fun save(entry: VaultEntry) = run { if (entry.id == 0L) vault.add(entry) else vault.change(entry) }

    fun delete(entry: VaultEntry) = run { vault.delete(entry) }

    fun destroy() = run { vault.destroy() }

    fun putBack(entry: VaultEntry) = run {
        transfer.putBack(entry)
        mutableNotice.value = Notice.PUT_BACK
    }

    fun changeSecret(old: String, new: String, kind: SecretKind) = run {
        mutableNotice.value = if (vault.changeSecret(old.toCharArray(), new.toCharArray(), kind)) Notice.CHANGED else Notice.WRONG
    }

    fun toggleBiometrics(gate: BiometricGate, title: String) {
        if (vault.hasBiometrics) return run { vault.disableBiometrics() }
        val cipher = try {
            vault.cipherForSetup()
        } catch (_: Exception) {
            mutableNotice.value = Notice.FAILED
            return
        }
        gate.release(cipher, title) { released -> if (released != null) run { vault.enableBiometrics(released) } }
    }

    /** The image an entry was read from, if it is still in the archive. */
    suspend fun sourceOf(entry: VaultEntry): Long? = try {
        entry.sourceHash?.let { dao.imageWith(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Kept in memory only for as long as it is shown. */
    suspend fun picture(image: VaultImage, side: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        try {
            decodePicture(vault.open(image).use { it.readBytes() }, side)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun run(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableNotice.value = Notice.FAILED
            }
        }
    }
}

@Composable
fun VaultRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, onFound: (SensitiveKind) -> Unit, viewModel: VaultViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(notice) {
        notice?.let { Toast.makeText(context, it.text, Toast.LENGTH_LONG).show() }
        viewModel.noticeShown()
    }
    SecureScreen()
    if (state == VaultState.OPEN) {
        OpenVault(onBack, onOpen, onFound, viewModel)
    } else {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(stringResource(R.string.vault_title), onBack)
            VaultGate()
        }
    }
}

private const val IDLE_MS = 3 * 60_000L

@Composable
private fun OpenVault(onBack: () -> Unit, onOpen: (Long) -> Unit, onFound: (SensitiveKind) -> Unit, viewModel: VaultViewModel) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val found by viewModel.found.collectAsStateWithLifecycle()
    val biometrics = LocalLockController.current.biometrics
    val owner = LocalLockController.current.authenticator
    var shownId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<VaultEntry?>(null) }
    var changing by rememberSaveable { mutableStateOf(false) }
    var destroying by rememberSaveable { mutableStateOf(false) }
    val all = entries
    LaunchedEffect(all != null) { if (all != null) viewModel.tidyUp() }
    val shown = all?.firstOrNull { it.id == shownId }
    // A vault left open on a table closes by itself, but not under someone who is typing.
    var touches by remember { mutableIntStateOf(0) }
    val isTyping = editing != null || changing
    LaunchedEffect(touches, isTyping, shownId) {
        delay(IDLE_MS)
        if (!isTyping) viewModel.lock()
    }
    val watched = Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) touches++ }
    }
    if (shown?.image != null) {
        return Box(watched) { PictureScreen(shown, shown.image, { shownId = null }, viewModel) }
    }

    Column(watched) {
        ScreenHeader(stringResource(R.string.vault_title), onBack) {
            IconButton(viewModel::lock) { Icon(painterResource(R.drawable.ic_lock), stringResource(R.string.vault_lock)) }
            val title = stringResource(R.string.vault_open_biometric)
            val menu = listOfNotNull(
                stringResource(R.string.vault_change_secret) to { changing = true },
                if (!biometrics.isAvailable() && !viewModel.hasBiometrics) null
                else stringResource(if (viewModel.hasBiometrics) R.string.vault_biometric_off else R.string.vault_biometric_on) to { viewModel.toggleBiometrics(biometrics, title) },
                stringResource(R.string.vault_destroy) to { destroying = true },
            )
            MoreMenu(*menu.toTypedArray())
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenEdge), Arrangement.spacedBy(8.dp),
        ) {
            val (images, texts) = all.orEmpty().partition { it.image != null }
            if (all != null && all.isEmpty()) Text(stringResource(R.string.vault_empty), Modifier.padding(vertical = 16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            texts.groupBy { it.kind }.toSortedMap().forEach { (kind, group) ->
                SectionTitle(stringResource(kind.label))
                Group {
                    group.forEach { entry -> GroupRow(entry.title, Modifier.clickable { shownId = entry.id }, R.drawable.ic_vault, SensitiveScanner.masked(entry.value)) { Chevron() } }
                }
            }
            if (images.isNotEmpty()) {
                SectionTitle(stringResource(R.string.vault_images))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                    items(images, key = { it.id }) { entry ->
                        Picture(entry.image!!, 240, viewModel, Modifier.size(96.dp, 128.dp).clip(MaterialTheme.shapes.small).clickable { shownId = entry.id })
                    }
                }
            }
            if (found.isNotEmpty()) {
                SectionTitle(stringResource(R.string.vault_found))
                Group {
                    found.forEach { count ->
                        val kind = SensitiveKind.entries.firstOrNull { it.name == count.name } ?: return@forEach
                        GroupRow(
                            stringResource(kind.label), Modifier.clickable { onFound(kind) },
                            text = pluralStringResource(R.plurals.images_count, count.images, count.images),
                        ) { Chevron() }
                    }
                }
            }
        }
        Button(
            { editing = VaultEntry(kind = SensitiveKind.OTHER, title = "", value = "", createdAt = System.currentTimeMillis()) },
            Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp).heightIn(min = 48.dp),
        ) { Text(stringResource(R.string.vault_add)) }
    }
    if (shown != null) EntryDialog(shown, viewModel, { shownId = null }, onOpen, { shownId = null; editing = shown })
    editing?.let { EntryEditor(it, { editing = null }) { changed -> editing = null; viewModel.save(changed) } }
    if (changing) SecretEditor(viewModel.secretKind, { changing = false }) { old, new, kind -> changing = false; viewModel.changeSecret(old, new, kind) }
    if (destroying) {
        ConfirmDialog(
            stringResource(R.string.vault_destroy), stringResource(R.string.vault_destroy_text), stringResource(R.string.delete), { destroying = false }, { owner.confirm(viewModel::destroy) },
        )
    }
}

@Composable
private fun EntryDialog(entry: VaultEntry, viewModel: VaultViewModel, onDismiss: () -> Unit, onOpen: (Long) -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val source by produceState<Long?>(null, entry.id) { value = viewModel.sourceOf(entry) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    EditDialog(entry.title, onDismiss, onEdit, confirm = stringResource(R.string.edit)) {
        Text(stringResource(entry.kind.label), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(entry.value, style = MaterialTheme.typography.titleMedium)
        if (entry.note.isNotBlank()) Text(entry.note)
        Column {
            TextButton({ copySecret(context, entry.title, entry.value) }) { Text(stringResource(R.string.vault_copy)) }
            source?.let { id -> TextButton({ onOpen(id) }) { Text(stringResource(R.string.vault_source)) } }
            TextButton({ deleting = true }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
        }
    }
    if (deleting) DeleteEntry({ deleting = false }) { onDismiss(); viewModel.delete(entry) }
}

@Composable
private fun DeleteEntry(onDismiss: () -> Unit, onDelete: () -> Unit) = ConfirmDialog(
    stringResource(R.string.vault_delete_entry), stringResource(R.string.vault_delete_entry_text), stringResource(R.string.delete), onDismiss, onDelete,
)

/** Also used on the detail screen, filled with what was found there. */
@Composable
fun EntryEditor(entry: VaultEntry, onDismiss: () -> Unit, onSave: (VaultEntry) -> Unit) {
    SecureScreen()
    var kind by remember { mutableStateOf(entry.kind) }
    var title by remember { mutableStateOf(entry.title) }
    var value by remember { mutableStateOf(entry.value) }
    var note by remember { mutableStateOf(entry.note) }
    EditDialog(
        stringResource(if (entry.id == 0L) R.string.vault_save else R.string.edit), onDismiss,
        { onSave(entry.copy(kind = kind, title = title.trim(), value = value.trim(), note = note.trim())) }, title.isNotBlank() && value.isNotBlank(),
    ) {
        ChoiceField(stringResource(R.string.vault_kind), kind, SensitiveKind.entries, { stringResource(it.label) }) { kind = it }
        NothingLearned {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextFieldRow(stringResource(R.string.vault_entry_title), title, { title = it })
                TextFieldRow(stringResource(R.string.vault_entry_value), value, { value = it }, maxLength = 500)
                TextFieldRow(stringResource(R.string.vault_entry_note), note, { note = it }, maxLength = 500)
            }
        }
    }
}

@Composable
private fun SecretEditor(current: SecretKind, onDismiss: () -> Unit, onSave: (String, String, SecretKind) -> Unit) {
    var kind by rememberSaveable { mutableStateOf(current) }
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    EditDialog(stringResource(R.string.vault_change_secret), onDismiss, { onSave(old, new, kind) }, current.accepts(old) && kind.allows(new) && new == again) {
        SecretField(stringResource(R.string.vault_old_secret), old, current, { old = it }, null)
        ChoiceField(stringResource(R.string.vault_kind), kind, SecretKind.entries, { stringResource(it.label) }) { kind = it; new = ""; again = "" }
        SecretField(stringResource(kind.label), new, kind, { new = it }, ruleFor(kind, new))
        SecretField(
            stringResource(R.string.vault_repeat), again, kind, { again = it },
            if (again.length >= new.length && again != new) stringResource(R.string.vault_different) else null,
        )
    }
}

@Composable
private fun Picture(image: VaultImage, side: Int, viewModel: VaultViewModel, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val picture by produceState<ImageBitmap?>(null, image.file) { value = viewModel.picture(image, side) }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest), Alignment.Center) {
        val current = picture
        if (current == null) Icon(painterResource(R.drawable.ic_vault), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        else Image(current, null, Modifier.fillMaxSize(), Alignment.TopCenter, scale)
    }
}

@Composable
private fun PictureScreen(entry: VaultEntry, image: VaultImage, onBack: () -> Unit, viewModel: VaultViewModel) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    var deleting by rememberSaveable { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(1f) }
    var move by remember { mutableStateOf(Offset.Zero) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(entry.title, onBack) {
            MoreMenu(
                stringResource(R.string.vault_put_back) to { onBack(); viewModel.putBack(entry) },
                stringResource(R.string.delete) to { deleting = true },
            )
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(Unit) {
                detectTransformGestures { _, pan, change, _ ->
                    zoom = (zoom * change).coerceIn(1f, 8f)
                    val limit = Offset(size.width / 2f * (zoom - 1), size.height / 2f * (zoom - 1))
                    val next = move + pan
                    move = Offset(next.x.coerceIn(-limit.x, limit.x), next.y.coerceIn(-limit.y, limit.y))
                }
            },
        ) {
            Picture(
                image, 1440, viewModel,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = move.x
                    translationY = move.y
                },
                ContentScale.Fit,
            )
        }
    }
    if (deleting) DeleteEntry({ deleting = false }) { onBack(); viewModel.delete(entry) }
}

@HiltViewModel
class SensitiveViewModel @Inject constructor(saved: SavedStateHandle, insights: InsightDao, repository: ScreenshotRepository, vault: Vault) : ViewModel() {
    val kind = SensitiveKind.entries.firstOrNull { it.name == saved.get<String>("kind") } ?: SensitiveKind.OTHER
    val state = vault.state
    val grid: StateFlow<GridState> = repository.observeByIds(insights.observeImagesWith(kind.name)).asGridState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GridState.Loading)
}

/** Images of the archive with one kind of sensitive information. Reached from the open vault and closed along with it. */
@Composable
fun SensitiveRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: SensitiveViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    SecureScreen()
    LaunchedEffect(state) { if (state != VaultState.OPEN) onBack() }
    if (state != VaultState.OPEN) return
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(viewModel.kind.label), onBack)
        GridStateContent(grid, R.string.storage_empty, {}, onOpen, emptyIcon = R.drawable.ic_check)
    }
}
