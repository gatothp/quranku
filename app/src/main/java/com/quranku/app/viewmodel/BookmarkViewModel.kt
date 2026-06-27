package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.AddStaticResult
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.RenameResult
import com.quranku.app.domain.repository.BookmarkRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Observable UI state for the Bookmarks screen.
 *
 * @param bookmarks   Unified, display-ordered list of all stored bookmarks (all three types):
 *                    Tilawah_Bookmark first (if present), then Dynamic_Bookmark (if present),
 *                    then Static_Bookmarks in creation order.
 * @param limitReached  true when the reader tried to add a 6th Static_Bookmark; resets to false
 *                      automatically once the UI has consumed and dismissed the message.
 * @param nameTooLong   Transient; true while a rename/add was rejected because the supplied name
 *                      exceeded 50 characters. Cleared by [BookmarkViewModel.clearNameTooLong].
 *
 * Requirements: 3.1, 3.2, 3.10, 3.11, 3.12, 3.13
 */
data class BookmarkUiState(
    val bookmarks: List<BookmarkEntry> = emptyList(),

    /**
     * True when the last [BookmarkViewModel.addStaticBookmark] call was rejected because
     * 5 Static_Bookmarks already exist (Requirement 3.2).
     *
     * The UI should surface: "You've reached the maximum of 5 static bookmarks."
     * and then clear this flag by calling [BookmarkViewModel.clearLimitReached].
     */
    val limitReached: Boolean = false,

    /**
     * Transient error flag; true when the last rename/add was rejected because the supplied
     * name was longer than 50 characters (Requirement 3.12).
     *
     * The UI should show an inline validation error on the name field and then call
     * [BookmarkViewModel.clearNameTooLong] once the field is corrected or dismissed.
     */
    val nameTooLong: Boolean = false
) {
    /**
     * True when no bookmarks of any type are currently stored (Requirement 3.14).
     * The UI should show "No bookmarks yet." when this is true.
     */
    val isEmpty: Boolean get() = bookmarks.isEmpty()
}

/**
 * ViewModel for the Bookmarks feature.
 *
 * Orchestrates [BookmarkRepository] for all three bookmark types (Static, Dynamic, Tilawah)
 * and exposes a [BookmarkUiState] that drives the bookmarks list UI plus the error-state flags.
 *
 * **Navigation**: on bookmark selection call [navigateToBookmark] — it emits the page via
 * [navigateToPage] for the UI/host to pass to [ReaderViewModel.requestPage] (Requirement 3.15).
 *
 * Requirements: 3.1, 3.2, 3.4, 3.5, 3.6, 3.7, 3.8, 3.9, 3.10, 3.11, 3.12, 3.13,
 *               3.15, 3.17, 3.18, 3.19
 */
class BookmarkViewModel(
    private val bookmarkRepository: BookmarkRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookmarkUiState())

    /**
     * Observable UI state for the Bookmarks screen.
     */
    val uiState: StateFlow<BookmarkUiState> = _uiState.asStateFlow()

    /**
     * One-shot navigation event: non-null when the reader selected a bookmark and the
     * [Page_Viewer] should display the referenced page (Requirement 3.15).
     *
     * Consume via [navigateToBookmark] + [onNavigationHandled].
     */
    private val _navigateToPage = MutableStateFlow<Int?>(null)
    val navigateToPage: StateFlow<Int?> = _navigateToPage.asStateFlow()

    // ── Initialisation ────────────────────────────────────────────────────────

    init {
        // Collect the reactive bookmark list from the repository and keep uiState in sync.
        // The list is already display-ordered by the repository (Tilawah → Dynamic → Static by time).
        bookmarkRepository.list()
            .onEach { entries ->
                _uiState.update { current -> current.copy(bookmarks = entries) }
            }
            .catch { /* ignore I/O errors at the collection layer; keep last known list */ }
            .launchIn(viewModelScope)
    }

    // ── Static bookmark operations ────────────────────────────────────────────

    /**
     * Adds a new Static_Bookmark for [page] with the supplied [name].
     *
     * On [AddStaticResult.Added] the list updates reactively (no explicit state update needed
     * here — the repository Flow handles that).
     *
     * On [AddStaticResult.LimitReached] sets [BookmarkUiState.limitReached] to true so the UI
     * can surface: "You've reached the maximum of 5 static bookmarks." (Requirement 3.2).
     *
     * Requirements: 3.1, 3.2, 3.10, 3.11
     */
    fun addStaticBookmark(page: Int, name: String?) {
        viewModelScope.launch {
            val result = bookmarkRepository.addStatic(page, name)
            when (result) {
                is AddStaticResult.Added -> {
                    // The repository Flow emits the updated list automatically.
                    // Reset limitReached in case it was previously set.
                    _uiState.update { it.copy(limitReached = false) }
                }
                is AddStaticResult.LimitReached -> {
                    _uiState.update { it.copy(limitReached = true) }
                }
            }
        }
    }

    /**
     * Deletes the Static_Bookmark with the given [id] (Requirement 3.17).
     */
    fun deleteStaticBookmark(id: Long) {
        viewModelScope.launch {
            bookmarkRepository.deleteStatic(id)
        }
    }

    // ── Dynamic bookmark operations ───────────────────────────────────────────

    /**
     * Sets (or replaces) the Dynamic_Bookmark at [page] with the supplied [name].
     *
     * The replacement is silent and automatic — no limit error is ever surfaced
     * (Requirements 3.4, 3.5).
     *
     * Requirements: 3.4, 3.5, 3.10, 3.11
     */
    fun setDynamicBookmark(page: Int, name: String?) {
        viewModelScope.launch {
            bookmarkRepository.setDynamic(page, name)
            // Repository Flow handles the list update; no explicit state change needed here.
        }
    }

    /**
     * Deletes the Dynamic_Bookmark (Requirement 3.18). No-op if none exists.
     */
    fun deleteDynamicBookmark() {
        viewModelScope.launch {
            bookmarkRepository.deleteDynamic()
        }
    }

    // ── Tilawah bookmark operations ───────────────────────────────────────────

    /**
     * Sets (or advances) the Tilawah_Bookmark to [page] with the supplied [name].
     *
     * The advance/replacement is silent — no limit error is ever surfaced (Requirements 3.6, 3.7).
     * When [page] > the previous Tilawah_Bookmark page, the repository layer records a
     * Reading_Event for the forward page delta (Requirement 3.8). On equal/lower advances
     * nothing is recorded (Requirement 3.9).
     *
     * Requirements: 3.6, 3.7, 3.8, 3.9, 3.10, 3.11
     */
    fun setTilawahBookmark(page: Int, name: String?) {
        viewModelScope.launch {
            bookmarkRepository.setTilawah(page, name)
            // Repository Flow handles the list update; no explicit state change needed here.
        }
    }

    /**
     * Deletes the Tilawah_Bookmark (Requirement 3.19). No-op if none exists.
     * Previously recorded Reading_Events are left intact.
     */
    fun deleteTilawahBookmark() {
        viewModelScope.launch {
            bookmarkRepository.deleteTilawah()
        }
    }

    // ── Rename ────────────────────────────────────────────────────────────────

    /**
     * Renames the bookmark identified by [id] and [type] with the supplied [name].
     *
     * On [RenameResult.Renamed] the repository Flow updates the list reactively.
     * On [RenameResult.TooLong] sets [BookmarkUiState.nameTooLong] to true so the UI
     * can show an inline error: "Name must be 50 characters or fewer." (Requirement 3.12).
     * The previous name is retained unchanged by the repository in this case.
     *
     * Requirements: 3.10, 3.11, 3.12, 3.16
     */
    fun renameBookmark(id: Long, type: BookmarkType, name: String?) {
        viewModelScope.launch {
            when (bookmarkRepository.rename(id, type, name)) {
                is RenameResult.Renamed -> {
                    // Repository Flow emits the updated list; clear any previous error.
                    _uiState.update { it.copy(nameTooLong = false) }
                }
                is RenameResult.TooLong -> {
                    _uiState.update { it.copy(nameTooLong = true) }
                }
            }
        }
    }

    // ── Navigation ────────────────────────────────────────────────────────────

    /**
     * Called when the reader selects a bookmark entry from the list.
     *
     * Emits [BookmarkEntry.page] via [navigateToPage] so the host (Activity, NavHost, etc.)
     * can forward it to [ReaderViewModel.requestPage] (Requirement 3.15).
     */
    fun navigateToBookmark(entry: BookmarkEntry) {
        _navigateToPage.value = entry.page
    }

    /**
     * Resets the [navigateToPage] one-shot event after the consumer has handled it.
     * Should be called immediately after the navigation was triggered in the UI.
     */
    fun onNavigationHandled() {
        _navigateToPage.value = null
    }

    // ── Error dismissal helpers ───────────────────────────────────────────────

    /**
     * Clears [BookmarkUiState.limitReached] after the UI has shown the limit message.
     * Should be called when the snackbar is dismissed or the user acknowledges the error.
     */
    fun clearLimitReached() {
        _uiState.update { it.copy(limitReached = false) }
    }

    /**
     * Clears [BookmarkUiState.nameTooLong] after the UI has shown the inline field error.
     * Should be called when the user corrects the name field or dismisses the dialog.
     */
    fun clearNameTooLong() {
        _uiState.update { it.copy(nameTooLong = false) }
    }

    companion object {
        /**
         * The user-facing message shown when [BookmarkUiState.limitReached] is true.
         * Requirement 3.2
         */
        const val MSG_LIMIT_REACHED =
            "You've reached the maximum of 5 static bookmarks."
    }
}
