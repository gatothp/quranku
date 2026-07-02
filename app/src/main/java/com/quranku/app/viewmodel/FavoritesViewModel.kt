package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.FavoriteDeleteResult
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.FavoriteRenameResult
import com.quranku.app.domain.repository.FavoritesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel for the Favorites feature.
 *
 * Manages FavoritesUiState with StateFlow, coordinates CRUD operations via
 * FavoritesRepository, and emits one-shot navigation events for page selection.
 *
 * **Navigation**: When the reader taps a favorite entry, [navigateToFavorite] emits
 * the page number via [navigateToPage] so the host can forward it to
 * [ReaderViewModel.requestPage] (Requirement 3 AC 1, 2, 3).
 *
 * Requirements: 1, 2, 3, 4, 5, 6, 7
 */
class FavoritesViewModel(
    private val favoritesRepository: FavoritesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState())

    /**
     * Observable UI state for the FavoritesScreen.
     * Requirement 6.3, 6.4, 6.5
     */
    val uiState: StateFlow<FavoritesUiState> = _uiState.asStateFlow()

    /**
     * One-shot navigation event: non-null when the reader selected a favorite and
     * should navigate to ReaderScreen at that page.
     * Requirement 3 (AC 1, 2)
     */
    private val _navigateToPage = MutableStateFlow<Int?>(null)
    val navigateToPage: StateFlow<Int?> = _navigateToPage.asStateFlow()

    // ── Initialization ────────────────────────────────────────────────────────

    init {
        // Collect reactive favorites list from repository; keep uiState.favorites in sync.
        // Requirement 1.4, 6.3, 6.4, 6.5
        favoritesRepository.list()
            .onEach { entries ->
                _uiState.update { current ->
                    current.copy(favorites = entries, addError = false, deleteError = false)
                }
            }
            .catch { /* ignore I/O errors; retain last known list */ }
            .launchIn(viewModelScope)
    }

    // ── CRUD Operations ──────────────────────────────────────────────────────

    /**
     * Adds a new favorite for [page] with the supplied [name].
     * Called from ReaderScreen (star button) or manually from FavoritesScreen.
     *
     * On [AddResult.Added] the list updates reactively via the repository Flow.
     * On [AddResult.InvalidPage] or [AddResult.DatabaseError], sets addError = true
     * so the UI displays: "Could not save favorite. Please try again."
     * (Requirement 1 AC 7, 8).
     *
     * Requirement 1 (AC 1–8), 7 (AC 5)
     */
    fun addFavorite(page: Int, name: String? = null) {
        viewModelScope.launch {
            val result = favoritesRepository.add(page, name)
            when (result) {
                is FavoriteAddResult.Added -> {
                    _uiState.update { it.copy(addError = false) }
                    // On star button from ReaderScreen, show confirmation.
                    _uiState.update { it.copy(successMessage = "Page ${result.entry.page} added to favorites") }
                }
                is FavoriteAddResult.InvalidPage, is FavoriteAddResult.DatabaseError -> {
                    _uiState.update { it.copy(addError = true) }
                }
            }
        }
    }

    /**
     * Deletes the favorite with the given [id].
     * Called when the reader taps the delete icon on a favorite row.
     *
     * On success the list updates reactively.
     * On database error, sets deleteError = true so the UI displays:
     * "Could not delete favorite. Please try again." (Requirement 4 AC 6).
     *
     * Requirement 4 (AC 1, 2, 3, 4, 6)
     */
    fun deleteFavorite(id: Long) {
        viewModelScope.launch {
            val result = favoritesRepository.delete(id)
            when (result) {
                is FavoriteDeleteResult.Deleted -> {
                    _uiState.update { it.copy(deleteError = false) }
                }
                is FavoriteDeleteResult.DatabaseError -> {
                    _uiState.update { it.copy(deleteError = true) }
                }
            }
        }
    }

    /**
     * Renames the favorite identified by [id] with the supplied [name].
     * Called when the reader submits the rename input field.
     *
     * On [RenameResult.Renamed] the list updates reactively.
     * On [RenameResult.TooLong] sets nameTooLong = true so the UI displays
     * the inline error: "Name must be 50 characters or fewer." (Requirement 5 AC 6).
     *
     * Requirement 5 (AC 2, 3, 5, 6)
     */
    fun renameFavorite(id: Long, name: String?) {
        viewModelScope.launch {
            val result = favoritesRepository.rename(id, name)
            when (result) {
                is FavoriteRenameResult.Renamed -> {
                    _uiState.update { it.copy(nameTooLong = false) }
                }
                is FavoriteRenameResult.TooLong -> {
                    _uiState.update { it.copy(nameTooLong = true) }
                }
                is FavoriteRenameResult.DatabaseError -> {
                    _uiState.update { it.copy(deleteError = true) }
                }
            }
        }
    }

    // ── Navigation ────────────────────────────────────────────────────────────

    /**
     * Called when the reader taps a favorite entry in the list.
     * Emits the page number via [navigateToPage] so the host can forward it to
     * [ReaderViewModel.requestPage] and navigate to ReaderScreen (Requirement 3 AC 1, 2, 3).
     */
    fun navigateToFavorite(entry: FavoriteEntry) {
        // Validate page is in range 1–604 before emitting (Requirement 3 AC 5).
        if (entry.page in 1..604) {
            _navigateToPage.value = entry.page
        }
    }

    /**
     * Resets the [navigateToPage] one-shot event after the consumer has handled it.
     * Should be called immediately after the navigation was triggered.
     */
    fun onNavigationHandled() {
        _navigateToPage.value = null
    }

    // ── Error Dismissal ────────────────────────────────────────────────────────

    /**
     * Clears addError flag after the UI has dismissed the error snackbar.
     */
    fun clearAddError() {
        _uiState.update { it.copy(addError = false) }
    }

    /**
     * Clears deleteError flag after the UI has dismissed the error snackbar.
     */
    fun clearDeleteError() {
        _uiState.update { it.copy(deleteError = false) }
    }

    /**
     * Clears nameTooLong flag after the UI corrects the field or dismisses the rename dialog.
     */
    fun clearNameTooLong() {
        _uiState.update { it.copy(nameTooLong = false) }
    }

    /**
     * Clears successMessage after the UI has displayed the snackbar.
     */
    fun clearSuccessMessage() {
        _uiState.update { it.copy(successMessage = null) }
    }

    // ── Check if page is favorited ─────────────────────────────────────────────

    /**
     * Checks if the given [page] is already in the favorites list.
     * Returns true if at least one favorite entry matches this page number.
     */
    fun isPageFavorited(page: Int): Boolean {
        return _uiState.value.favorites.any { it.page == page }
    }
}
