package com.studypur.quizx.owner.banners

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.studypur.quizx.banner.HomepageBanner
import com.studypur.quizx.common.Logger
import com.studypur.quizx.data.banners.HomepageBannerRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ManageBannersUiState(
    val isLoading: Boolean = true,
    val banners: List<HomepageBanner> = emptyList(),
    val error: Throwable? = null
)

@HiltViewModel
class ManageBannersViewModel @Inject constructor(
    private val repo: HomepageBannerRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ManageBannersUiState())
    val state: StateFlow<ManageBannersUiState> = _state.asStateFlow()
    private val reorderMutex = Mutex()
    private var reorderVersion = 0L

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = it.banners.isEmpty(), error = null) }
            try {
                val rows = repo.getAll().sortedWith(BANNER_ORDER)
                _state.update { it.copy(isLoading = false, banners = rows) }
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun save(
        banner: HomepageBanner,
        onDone: () -> Unit,
        onError: (Throwable) -> Unit = {}
    ) {
        viewModelScope.launch {
            try {
                require(banner.bannerId.isNotBlank()) { "Banner ID is required." }
                val current = _state.value.banners
                val existing = current.firstOrNull { it.bannerId == banner.bannerId }
                val nextOrder = current.maxOfOrNull { it.sortOrder }?.let { maxOrder ->
                    if (maxOrder == Int.MAX_VALUE) current.size else maxOrder + 1
                } ?: 0
                // New banners always start at the end of the carousel. Editing
                // a banner must not silently reset its manually chosen order.
                val saved = banner.copy(
                    sortOrder = existing?.sortOrder ?: nextOrder,
                    createdAt = existing?.createdAt?.takeIf { it > 0L }
                        ?: banner.createdAt.takeIf { it > 0L }
                        ?: System.currentTimeMillis()
                )
                repo.upsert(saved)
                _state.update { state ->
                    state.copy(
                        banners = (state.banners.filterNot { it.bannerId == saved.bannerId } + saved)
                            .sortedWith(BANNER_ORDER),
                        error = null
                    )
                }
                onDone()
                load()
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "save failed", e)
                _state.update { it.copy(error = e) }
                onError(e)
            }
        }
    }

    fun toggleActive(bannerId: String, currentlyActive: Boolean) {
        _state.update { state ->
            state.copy(banners = state.banners.map {
                if (it.bannerId == bannerId) it.copy(isActive = !currentlyActive) else it
            })
        }
        viewModelScope.launch {
            try {
                repo.setActive(bannerId, !currentlyActive)
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "toggleActive failed", e)
                _state.update { state ->
                    state.copy(
                        banners = state.banners.map {
                            if (it.bannerId == bannerId) it.copy(isActive = currentlyActive) else it
                        },
                        error = e
                    )
                }
            }
        }
    }

    fun delete(
        bannerId: String,
        onDone: () -> Unit = {},
        onError: (Throwable) -> Unit = {}
    ) {
        val before = _state.value.banners
        _state.update { state -> state.copy(banners = state.banners.filterNot { it.bannerId == bannerId }) }
        viewModelScope.launch {
            try {
                repo.delete(bannerId)
                _state.update { it.copy(error = null) }
                onDone()
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "delete failed", e)
                _state.update { it.copy(banners = before, error = e) }
                onError(e)
            }
        }
    }

    /**
     * Move a banner one slot and persist a normalized 0..N-1 order. Swapping
     * the raw values used to do nothing when older rows shared sortOrder=0.
     */
    fun move(bannerId: String, up: Boolean) {
        val before = _state.value.banners.sortedWith(BANNER_ORDER)
        val index = before.indexOfFirst { it.bannerId == bannerId }
        if (index < 0) return
        val target = if (up) index - 1 else index + 1
        if (target !in before.indices) return

        val reordered = before.toMutableList().apply {
            add(target, removeAt(index))
        }.mapIndexed { order, banner -> banner.copy(sortOrder = order) }
        val version = ++reorderVersion
        _state.update { it.copy(banners = reordered, error = null) }
        viewModelScope.launch {
            try {
                // Serialize rapid taps. Each queued write persists the latest
                // optimistic ordering so a slower earlier commit cannot win.
                reorderMutex.withLock {
                    val latest = _state.value.banners
                    repo.updateSortOrders(latest.associate { it.bannerId to it.sortOrder })
                }
                if (version == reorderVersion) _state.update { it.copy(error = null) }
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "move failed", e)
                if (version == reorderVersion) {
                    val persisted = runCatching { repo.getAll().sortedWith(BANNER_ORDER) }.getOrNull()
                    _state.update { state ->
                        if (version == reorderVersion) {
                            state.copy(banners = persisted ?: before, error = e)
                        } else state
                    }
                }
            }
        }
    }

    private companion object {
        val BANNER_ORDER = compareBy<HomepageBanner> { it.sortOrder }
            .thenBy { it.createdAt }
            .thenBy { it.bannerId }
    }
}
