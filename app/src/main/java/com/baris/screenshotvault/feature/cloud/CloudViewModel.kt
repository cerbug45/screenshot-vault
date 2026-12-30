package com.baris.screenshotvault.feature.cloud

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.core.database.CloudCounts
import com.baris.screenshotvault.core.database.CloudDao
import com.baris.screenshotvault.core.database.CloudState
import com.baris.screenshotvault.core.database.OrganizerDao
import com.baris.screenshotvault.data.cloud.CloudAccount
import com.baris.screenshotvault.data.cloud.CloudAccounts
import com.baris.screenshotvault.data.cloud.CloudClients
import com.baris.screenshotvault.data.cloud.CloudError
import com.baris.screenshotvault.data.cloud.CloudException
import com.baris.screenshotvault.data.cloud.CloudProvider
import com.baris.screenshotvault.data.cloud.CloudQueue
import com.baris.screenshotvault.data.cloud.CloudRoom
import com.baris.screenshotvault.data.cloud.CloudSignIn
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.smart.AlbumRules
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A set of images that can be backed up as a whole. [name] is null for one the app gives a name itself, see [category] and [isFavorites]. */
data class BackupPart(val name: String?, val images: Int, val category: CatalogCategory? = null, val isFavorites: Boolean = false, val tag: Long? = null, val album: Long? = null)

/** What the backup screen shows about the user's clouds. */
data class CloudOverview(
    val accounts: List<CloudAccount> = emptyList(),
    val states: Map<String, CloudState> = emptyMap(),
    val counts: CloudCounts = CloudCounts(0, 0),
    val error: CloudError? = null,
)

@HiltViewModel
class CloudViewModel @Inject constructor(
    private val accounts: CloudAccounts,
    private val clients: CloudClients,
    private val queue: CloudQueue,
    private val signIn: CloudSignIn,
    private val dao: CloudDao,
    private val repository: ScreenshotRepository,
    private val organizer: OrganizerDao,
) : ViewModel() {
    val signingIn = signIn.state
    val settings = queue.settings

    val overview: StateFlow<CloudOverview> = combine(accounts.all, dao.observeStates(), dao.observeCounts(), dao.observeLastError()) { accounts, states, counts, error ->
        CloudOverview(accounts, states.associateBy { it.account }, counts, CloudError.entries.firstOrNull { it.name == error })
    }
        .catch { emit(CloudOverview(accounts.all.value)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CloudOverview(accounts.all.value))

    private val mutableRooms = MutableStateFlow<Map<String, CloudRoom>>(emptyMap())
    val rooms = mutableRooms.asStateFlow()

    private val mutableParts = MutableStateFlow<List<BackupPart>?>(null)
    val parts = mutableParts.asStateFlow()

    /** How many images were put into the queue by the last request, null before one. */
    private val mutableAdded = MutableStateFlow<Int?>(null)
    val added = mutableAdded.asStateFlow()

    fun addedShown() { mutableAdded.value = null }

    fun isReady(provider: CloudProvider) = signIn.isReady(provider)

    /** The account a backup goes to unless the user says otherwise: the one used last. */
    fun usual(from: List<CloudAccount>): CloudAccount? = from.firstOrNull { it.key == settings.last } ?: from.firstOrNull()

    fun google() = launch { signIn.google() }
    fun googleAnswered(data: Intent?) = launch { signIn.googleAnswered(data) }
    fun browser(activity: Context, provider: CloudProvider): Boolean = signIn.browser(activity, provider)
    fun webDav(address: String, user: String, password: String) = launch { signIn.webDav(address, user, password) }
    fun signInShown() = signIn.shown()

    fun back(ids: Collection<Long>, account: CloudAccount, folder: String?) = launch { mutableAdded.value = queue.add(ids, account, folder) }

    /** Everything in [part], under [folder] or, if that is null, each image under its category. */
    fun back(part: BackupPart, account: CloudAccount, folder: String?) = launch { mutableAdded.value = queue.add(idsOf(part), account, folder) }

    suspend fun idsOf(part: BackupPart): List<Long> = when {
        part.tag != null -> dao.withTag(part.tag)
        part.album != null -> organizer.observeAlbum(part.album).first()?.let { album ->
            val rules = AlbumRules.read(album.rules)
            repository.findIds(rules.text, rules.filters(LocalDate.now()))
        }.orEmpty()
        else -> dao.ids(part.isFavorites, part.category?.id ?: 0)
    }

    /** What the user can choose from: everything, favorites, each category, each tag of their own and each album. */
    fun loadParts() = launch {
        val counts = repository.observeCategoryCounts().first()
        val total = dao.ids().size
        val favorites = dao.ids(onlyFavorites = true).size
        mutableParts.value = listOf(BackupPart(null, total)) +
            listOfNotNull(BackupPart(null, favorites, isFavorites = true).takeIf { favorites > 0 }) +
            counts.entries.filter { it.value > 0 }.sortedByDescending { it.value }.map { BackupPart(null, it.value, category = it.key) } +
            organizer.observeAlbums().first().map { BackupPart(it.name, -1, album = it.id) } +
            organizer.observeTags().first().filter { it.customName != null && it.images > 0 }.map { BackupPart(it.customName, it.images, tag = it.id) }
    }

    fun loadRooms() = launch {
        accounts.all.value.forEach { account ->
            try {
                clients.of(account).room()?.let { mutableRooms.value += account.key to it }
            } catch (_: CloudException) {
                // It is only a figure; an upload says what is wrong.
            }
        }
    }

    fun setAutomatic(account: CloudAccount, isOn: Boolean) = launch {
        queue.setAutomatic(account, isOn)
        if (isOn) queue.addNew()
    }

    fun change(change: () -> Unit) {
        change()
        queue.schedule(isChanged = true)
    }

    fun retry() = launch { queue.retry() }
    fun cancel() = launch { queue.cancel() }
    fun disconnect(account: CloudAccount) = launch { queue.disconnect(account, clients) }

    private fun launch(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The screen shows what there is.
            }
        }
    }
}
