package com.baris.screenshotvault.feature.detail

import com.baris.screenshotvault.domain.model.ImageTag
import com.baris.screenshotvault.domain.model.CatalogCategory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.InsightDao
import com.baris.screenshotvault.data.ocr.ReadFirst
import com.baris.screenshotvault.core.database.VisualAnalysisEntity
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DetailState {
    data object Loading : DetailState
    data object Missing : DetailState
    data class Content(val screenshot: Screenshot) : DetailState
}

@HiltViewModel
class DetailViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val repository: ScreenshotRepository,
    private val insights: InsightDao,
    private val first: ReadFirst,
) : ViewModel() {
    private val id: Long = checkNotNull(saved["id"])

    init {
        first.id = id
    }

    override fun onCleared() {
        if (first.id == id) first.id = null
    }

    val state: StateFlow<DetailState> = repository.observeById(id)
        .map { if (it == null) DetailState.Missing else DetailState.Content(it) }
        .catch { emit(DetailState.Missing) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailState.Loading)

    /** What the image model saw; null until it has looked. */
    val visual: StateFlow<VisualAnalysisEntity?> = insights.observeVisual(id)
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val tags: StateFlow<List<ImageTag>> = repository.observeTags(id)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Null while the text has not been read as a document. */
    val document: StateFlow<DocumentEntity?> = insights.observeDocument(id)
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveDocument(document: DocumentEntity) = run { insights.saveDocument(document) }

    fun addTag(name: String) = run { repository.addTag(id, name) }

    fun removeTag(tagId: Long) = run { repository.removeTag(id, tagId) }

    fun restoreTag(tagId: Long) = run { repository.restoreTag(id, tagId) }

    private val mutableFailed = MutableStateFlow(false)
    val actionFailed = mutableFailed.asStateFlow()

    fun setFavorite(favorite: Boolean) = run { repository.setFavorite(id, favorite) }

    fun retryOcr() = run { repository.retryOcr(id) }

    fun setCategory(category: CatalogCategory) = run { repository.setCategory(id, category) }

    private val mutableOutdated = MutableStateFlow(false)

    /** True while the user has to be told that a subcategory choice was dropped. */
    val subcategoryOutdated = mutableOutdated.asStateFlow()

    fun setSubcategory(category: CatalogCategory, subcategory: Subcategory?) = run {
        if (!repository.setSubcategory(id, category, subcategory)) mutableOutdated.value = true
    }

    fun reportOutdatedSubcategory() { mutableOutdated.value = true }

    fun dismissOutdatedSubcategory() { mutableOutdated.value = false }

    fun recalculateCategory() = run { repository.recalculateCategory(id) }

    private fun run(action: suspend () -> Unit) {
        viewModelScope.launch {
            mutableFailed.value = false
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableFailed.value = true
            }
        }
    }
}
