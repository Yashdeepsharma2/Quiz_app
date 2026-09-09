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

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                // Repository already orders by sortOrder.
                val rows = repo.getAll()
                _state.update { it.copy(isLoading = false, banners = rows) }
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "load failed", e)
                _state.update { it.copy(isLoading = false, error = e) }
            }
        }
    }

    fun save(banner: HomepageBanner, onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                repo.upsert(banner)
                onDone()
                load()
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "save failed", e)
                _state.update { it.copy(error = e) }
            }
        }
    }

    fun toggleActive(bannerId: String, currentlyActive: Boolean) {
        // Optimistic toggle; roll back on failure.
        _state.update { s ->
            s.copy(banners = s.banners.map {
                if (it.bannerId == bannerId) it.copy(isActive = !currentlyActive) else it
            })
        }
        viewModelScope.launch {
            try {
                repo.setActive(bannerId, !currentlyActive)
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "toggleActive failed", e)
                _state.update { s ->
                    s.copy(banners = s.banners.map {
                        if (it.bannerId == bannerId) it.copy(isActive = currentlyActive) else it
                    })
                }
            }
        }
    }

    fun delete(bannerId: String) {
        val before = _state.value.banners
        _state.update { s -> s.copy(banners = s.banners.filter { it.bannerId != bannerId }) }
        viewModelScope.launch {
            try {
                repo.delete(bannerId)
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "delete failed", e)
                _state.update { it.copy(banners = before) }
            }
        }
    }

    /**
     * Swap sortOrder with the neighbour above/below so the owner can
     * visually re-order the carousel. Mutates the two docs, then mirrors
     * the swap locally.
     */
    fun move(bannerId: String, up: Boolean) {
        val current = _state.value.banners
        val index = current.indexOfFirst { it.bannerId == bannerId }
        if (index < 0) return
        val target = if (up) index - 1 else index + 1
        if (target < 0 || target >= current.size) return

        val a = current[index]
        val b = current[target]
        // Optimistic swap.
        _state.update { s ->
            s.copy(banners = s.banners.map {
                when (it.bannerId) {
                    a.bannerId -> it.copy(sortOrder = b.sortOrder)
                    b.bannerId -> it.copy(sortOrder = a.sortOrder)
                    else -> it
                }
            }.sortedBy { it.sortOrder })
        }
        viewModelScope.launch {
            try {
                repo.updateSortOrder(a.bannerId, b.sortOrder)
                repo.updateSortOrder(b.bannerId, a.sortOrder)
            } catch (e: Exception) {
                Logger.e("ManageBannersVM", "move failed", e)
                load() // resync
            }
        }
    }
}
