package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.LastReadEntry
import com.quranku.app.domain.repository.LastReadRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI state for the Last Read screen.
 *
 * @param entries        Up to 10 most-recently visited pages, most-recent first.
 * @param isLoading      True while the initial list is being fetched.
 */
data class LastReadUiState(
    val entries: List<LastReadEntry> = emptyList(),
    val isLoading: Boolean = true,
) {
    /** True when no last-read entries exist yet. */
    val isEmpty: Boolean get() = !isLoading && entries.isEmpty()
}

/**
 * ViewModel for the Last Read feature.
 *
 * Collects the reactive [LastReadRepository.list] Flow and exposes it as
 * [LastReadUiState]. Navigation to a page is a one-shot event via [navigateToPage].
 */
class LastReadViewModel(
    private val lastReadRepository: LastReadRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LastReadUiState())
    val uiState: StateFlow<LastReadUiState> = _uiState.asStateFlow()

    /** One-shot navigation event — consume with [onNavigationHandled]. */
    private val _navigateToPage = MutableStateFlow<Int?>(null)
    val navigateToPage: StateFlow<Int?> = _navigateToPage.asStateFlow()

    init {
        lastReadRepository.list()
            .onEach { entries ->
                _uiState.update { it.copy(entries = entries, isLoading = false) }
            }
            .catch { _uiState.update { it.copy(isLoading = false) } }
            .launchIn(viewModelScope)
    }

    /** Saves [page] as the current last-read page. Called when the user exits the reader. */
    fun save(page: Int) {
        viewModelScope.launch {
            lastReadRepository.save(page)
        }
    }

    /** Emits a one-shot navigation event to open [entry]'s page. */
    fun navigateTo(entry: LastReadEntry) {
        _navigateToPage.value = entry.pageNumber
    }

    /** Call after the navigation event has been consumed by the host. */
    fun onNavigationHandled() {
        _navigateToPage.value = null
    }
}
