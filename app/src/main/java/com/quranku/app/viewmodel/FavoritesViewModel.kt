package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.FavoriteDeleteResult
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.FavoriteRenameResult
import com.quranku.app.domain.repository.FavoritesRepository
import com.quranku.app.domain.repository.QuranIndexRepository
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
 * FavoritesRepository, and emits one-shot navigation events for ayat selection.
 *
 * **Navigation**: When the reader taps a favorite entry, [navigateToFavorite] emits
 * the surat/ayat reference via [navigateToAyat] so the host can forward it to
 * [ReaderViewModel.requestAyat] (Requirement 3 AC 1, 2, 3).
 *
 * Requirements: 1, 2, 3, 4, 5, 6, 7
 */
class FavoritesViewModel(
    private val favoritesRepository: FavoritesRepository,
    private val indexRepository: QuranIndexRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState())

    /**
     * Observable UI state for the FavoritesScreen.
     * Requirement 6.3, 6.4, 6.5
     */
    val uiState: StateFlow<FavoritesUiState> = _uiState.asStateFlow()

    /**
     * One-shot navigation event: non-null when the reader selected a favorite and
     * should navigate to ReaderScreen at that surat/ayat.
     * Requirement 3 (AC 1, 2)
     */
    private val _navigateToAyat = MutableStateFlow<AyatRef?>(null)
    val navigateToAyat: StateFlow<AyatRef?> = _navigateToAyat.asStateFlow()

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
     * Adds a new favorite for [surat]/[ayat] with the supplied [name].
     * Called from ReaderScreen (star button) or manually from FavoritesScreen.
     *
     * On [FavoriteAddResult.Added] the list updates reactively via the repository Flow.
     * On [FavoriteAddResult.InvalidAyat] or [FavoriteAddResult.DatabaseError], sets addError = true
     * so the UI displays: "Could not save favorite. Please try again."
     * (Requirement 1 AC 7, 8).
     *
     * Requirement 1 (AC 1–8), 7 (AC 5)
     */
    fun addFavorite(surat: Int, ayat: Int, name: String? = null) {
        viewModelScope.launch {
            val result = favoritesRepository.add(surat, ayat, name)
            when (result) {
                is FavoriteAddResult.Added -> {
                    _uiState.update { it.copy(addError = false) }
                    val name = indexRepository.arabicSuratName(surat).getOrElse { "Surat $surat" }
                    _uiState.update {
                        it.copy(successMessage = FavoriteAddedInfo(suratDisplayName = name, ayat = ayat))
                    }
                }
                is FavoriteAddResult.InvalidAyat, is FavoriteAddResult.DatabaseError -> {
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
     * On [FavoriteRenameResult.Renamed] the list updates reactively.
     * On [FavoriteRenameResult.TooLong] sets nameTooLong = true so the UI displays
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
     * Emits the surat/ayat reference via [navigateToAyat] so the host can forward it to
     * [ReaderViewModel.requestAyat] and navigate to ReaderScreen (Requirement 3 AC 1, 2, 3).
     */
    fun navigateToFavorite(entry: FavoriteEntry) {
        _navigateToAyat.value = AyatRef(entry.surat, entry.ayat)
    }

    /**
     * Resets the [navigateToAyat] one-shot event after the consumer has handled it.
     * Should be called immediately after the navigation was triggered.
     */
    fun onNavigationHandled() {
        _navigateToAyat.value = null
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

    // ── Check if ayat is favorited ─────────────────────────────────────────────

    /**
     * Checks if the given [surat]/[ayat] is already in the favorites list.
     * Returns true if at least one favorite entry matches this surat and ayat number.
     */
    fun isAyatFavorited(surat: Int, ayat: Int): Boolean {
        return _uiState.value.favorites.any { it.surat == surat && it.ayat == ayat }
    }

    /**
     * Returns the transliterated surat name for [surat] (e.g. "Al-Fatihah"),
     * falling back to "Surat N" if the index hasn't been loaded yet.
     */
    fun suratName(surat: Int): String =
        indexRepository.arabicSuratName(surat).getOrElse { "Surat $surat" }
}
