package com.studypur.quizx.student.purchases

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.common.Logger
import com.studypur.quizx.content.viewer.SecureDownloadManager
import com.studypur.quizx.creator.content.Content
import com.studypur.quizx.data.content.ContentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Surfaces every video + PDF that's been downloaded via
 * [SecureDownloadManager], joined with the content's Firestore metadata
 * so the screen can render titles instead of opaque content ids.
 *
 * Why a VM (not a direct screen): each downloaded item needs a
 * `getContent(id)` lookup; doing that inline from the screen would
 * fan out N reads on every recomposition. The VM caches the result on
 * load and only re-queries on explicit refresh / delete.
 */
data class DownloadedItem(
    val contentId: String,
    val title: String,
    val sizeBytes: Long,
    val isPdf: Boolean
)

data class MyDownloadsUiState(
    val isLoading: Boolean = true,
    val items: List<DownloadedItem> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class MyDownloadsViewModel @Inject constructor(
    private val contentRepo: ContentRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _state = MutableStateFlow(MyDownloadsUiState())
    val state: StateFlow<MyDownloadsUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                // Both lookups are local (DownloadIndex + filesystem
                // listing) so there's no network cost; the only
                // remote hop is the per-item content metadata lookup.
                val videos = SecureDownloadManager.listDownloadedVideos(appContext)
                val pdfs = SecureDownloadManager.listDownloadedPdfs(appContext)

                val items = mutableListOf<DownloadedItem>()
                for (v in videos) {
                    val content = lookupContent(v.contentId)
                    items += DownloadedItem(
                        contentId = v.contentId,
                        title = content?.title.orEmpty().ifBlank { v.contentId },
                        sizeBytes = v.bytesDownloaded,
                        isPdf = false
                    )
                }
                for (p in pdfs) {
                    val content = lookupContent(p.contentId)
                    items += DownloadedItem(
                        contentId = p.contentId,
                        title = content?.title.orEmpty().ifBlank { p.contentId },
                        sizeBytes = p.bytesOnDisk,
                        isPdf = true
                    )
                }
                _state.update { it.copy(isLoading = false, items = items) }
            } catch (e: Exception) {
                Logger.e("MyDownloadsVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    private suspend fun lookupContent(contentId: String): Content? =
        runCatching { contentRepo.getContent(contentId) }
            .onFailure { Logger.w("MyDownloadsVM", "getContent($contentId) failed", it) }
            .getOrNull()

    fun delete(item: DownloadedItem) {
        viewModelScope.launch {
            if (item.isPdf) {
                SecureDownloadManager.deletePdfDownload(appContext, item.contentId)
            } else {
                SecureDownloadManager.deleteVideoDownload(appContext, item.contentId)
            }
            // Optimistic local update — the underlying delete is async
            // (DownloadService) but the row should disappear immediately.
            _state.update { s ->
                s.copy(items = s.items.filterNot { it.contentId == item.contentId })
            }
        }
    }
}
