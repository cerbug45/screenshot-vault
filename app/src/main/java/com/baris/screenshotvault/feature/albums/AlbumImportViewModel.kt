package com.baris.screenshotvault.feature.albums

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.data.importing.FolderAccess
import com.baris.screenshotvault.data.importing.FolderImage
import com.baris.screenshotvault.data.importing.FolderSources
import com.baris.screenshotvault.data.importing.FolderWatch
import com.baris.screenshotvault.data.importing.ImportManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [count] is null if the folder cannot be read. */
data class FolderRow(val id: Long, val treeUri: String, val name: String, val count: Int?, val accessible: Boolean)

enum class FolderError { UNAVAILABLE, UNSUPPORTED }

data class OpenFolder(
    val treeUri: String,
    val sourceId: Long?,
    val name: String = "",
    val images: List<FolderImage> = emptyList(),
    val selected: Set<String> = emptySet(),
    val includeSubfolders: Boolean = false,
    val loading: Boolean = true,
    val error: FolderError? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AlbumImportViewModel @Inject constructor(
    private val sources: FolderSources,
    private val access: FolderAccess,
    private val importManager: ImportManager,
    private val watch: FolderWatch,
) : ViewModel() {
    private val refresh = MutableStateFlow(0)

    val folders = combine(sources.observe(), refresh) { rows, _ -> rows }
        .mapLatest { rows ->
            rows.map { source ->
                val accessible = access.hasAccess(source.treeUri)
                val count = if (accessible) attempt { access.images(source.treeUri, false).size } else null
                FolderRow(source.id, source.treeUri, access.name(source.treeUri), count, accessible)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val mutableOpen = MutableStateFlow<OpenFolder?>(null)
    val open = mutableOpen.asStateFlow()
    private var loading: Job? = null

    init {
        viewModelScope.launch { sources.releaseUnused() }
    }

    /** The folders whose new images come in by themselves. */
    val watched = watch.folders

    fun setWatched(id: Long, on: Boolean) = watch.watch(id, on)

    /** Files may have been added or permissions removed while the app was away. */
    fun refresh() {
        refresh.value++
    }

    fun pick(treeUri: String) {
        viewModelScope.launch { show(treeUri, sources.add(treeUri)) }
    }

    fun show(treeUri: String, sourceId: Long?) = load(OpenFolder(treeUri, sourceId))

    fun includeSubfolders(value: Boolean) {
        val current = mutableOpen.value ?: return
        load(current.copy(includeSubfolders = value, selected = emptySet()))
    }

    private fun load(folder: OpenFolder) {
        loading?.cancel()
        mutableOpen.value = folder.copy(loading = true, error = null)
        loading = viewModelScope.launch {
            val name = access.name(folder.treeUri)
            mutableOpen.value = try {
                val images = access.images(folder.treeUri, folder.includeSubfolders)
                folder.copy(name = name, images = images, loading = false, error = null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                folder.copy(name = name, images = emptyList(), loading = false, error = FolderError.UNAVAILABLE)
            } catch (e: Exception) {
                folder.copy(name = name, images = emptyList(), loading = false, error = FolderError.UNSUPPORTED)
            }
        }
    }

    fun close() {
        loading?.cancel()
        mutableOpen.value = null
    }

    fun toggle(uri: String) = mutableOpen.update {
        it?.copy(selected = if (uri in it.selected) it.selected - uri else it.selected + uri)
    }

    fun selectAll() = mutableOpen.update { it?.copy(selected = it.images.map { image -> image.uri }.toSet()) }

    fun clearSelection() = mutableOpen.update { it?.copy(selected = emptySet()) }

    fun importSelected() {
        val folder = mutableOpen.value ?: return
        importManager.import(folder.images.map { it.uri }.filter { it in folder.selected }, folder.sourceId)
    }

    fun importAll() {
        val folder = mutableOpen.value ?: return
        importManager.import(folder.images.map { it.uri }, folder.sourceId)
    }

    /** Reads the whole folder again. What is already here is recognised by its content and not added twice. */
    fun rescan(folder: FolderRow) {
        viewModelScope.launch {
            val images = attempt { access.images(folder.treeUri, true) } ?: return@launch
            importManager.import(images.map { it.uri }, folder.id)
        }
    }

    fun remove(id: Long) {
        watch.watch(id, false)
        viewModelScope.launch { sources.remove(id) }
    }

    /**
     * The folder was picked again. If it has moved, its files are compared with the records and those that match are
     * connected again; nothing new is added.
     */
    fun reconnect(old: FolderRow, treeUri: String) {
        viewModelScope.launch {
            val id = sources.add(treeUri)
            if (treeUri != old.treeUri) {
                val images = attempt { access.images(treeUri, true) }
                if (images != null) {
                    sources.remove(old.id)
                    importManager.import(images.map { it.uri }, id, repairOnly = true)
                }
            }
            refresh()
        }
    }

    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}
