package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.AddUserResult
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
 * UI state for the Bookmarks screen.
 *
 * @param bookmarks     All bookmarks in display order: Tilawah first, then User by creation time.
 * @param limitReached  True when [addUserBookmark] was rejected because 4 User bookmarks exist.
 *                      Clear with [clearLimitReached] after the UI shows the message.
 * @param nameTooLong   Transient flag; true when a rename was rejected due to >50 chars.
 *                      Clear with [clearNameTooLong] after the UI shows the inline error.
 */
data class BookmarkUiState(
    val bookmarks: List<BookmarkEntry> = emptyList(),
    val limitReached: Boolean = false,
    val nameTooLong: Boolean = false,
) {
    /** True when no bookmarks of any type are stored. */
    val isEmpty: Boolean get() = bookmarks.isEmpty()

    /** The Tilawah bookmark entry, or null if not yet initialised. */
    val tilawah: BookmarkEntry? get() = bookmarks.firstOrNull { it.type == BookmarkType.TILAWAH }

    /** All User bookmark entries in creation order. */
    val userBookmarks: List<BookmarkEntry> get() = bookmarks.filter { it.type == BookmarkType.USER }

    /** True when the User bookmark limit (4) is already reached. */
    val userLimitReached: Boolean get() = userBookmarks.size >= BookmarkViewModel.MAX_USER_BOOKMARKS
}

/**
 * ViewModel for the Bookmarks feature.
 *
 * Orchestrates [BookmarkRepository] for both bookmark types and exposes
 * [BookmarkUiState] to drive the bookmarks UI.
 *
 * On startup, [ensureTilawahExists] is called so the Tilawah bookmark always exists.
 *
 * Navigation to a bookmarked page is a one-shot event via [navigateToPage].
 */
class BookmarkViewModel(
    private val bookmarkRepository: BookmarkRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookmarkUiState())
    val uiState: StateFlow<BookmarkUiState> = _uiState.asStateFlow()

    /** One-shot page navigation event. Consume with [onNavigationHandled]. */
    private val _navigateToPage = MutableStateFlow<Int?>(null)
    val navigateToPage: StateFlow<Int?> = _navigateToPage.asStateFlow()

    init {
        // Ensure Tilawah bookmark always exists
        viewModelScope.launch {
            bookmarkRepository.ensureTilawahExists()
        }
        // Subscribe to the reactive bookmark list
        bookmarkRepository.list()
            .onEach { entries ->
                _uiState.update { it.copy(bookmarks = entries) }
            }
            .catch { /* preserve last known list on I/O error */ }
            .launchIn(viewModelScope)
    }

    // ── Tilawah operations ────────────────────────────────────────────────────

    /**
     * Moves the Tilawah bookmark to [page].
     * If [page] > current Tilawah page a Reading_Event is recorded automatically.
     * [name] may be null to keep the existing name.
     */
    fun setTilawahBookmark(page: Int, name: String? = null) {
        viewModelScope.launch {
            bookmarkRepository.setTilawah(page, name)
        }
    }

    /**
     * Undoes a Tilawah move made in the checklist sheet (user checked then unchecked).
     * Restores Tilawah to [originalPage] and reverses any reading event that was recorded
     * for the original forward move from [originalPage] to [currentPage].
     */
    fun undoTilawahMove(currentPage: Int, originalPage: Int) {
        viewModelScope.launch {
            bookmarkRepository.undoTilawahMove(currentPage, originalPage)
        }
    }

    // ── User bookmark operations ──────────────────────────────────────────────

    /**
     * Adds a new User bookmark at [page].
     * Sets [BookmarkUiState.limitReached] when the 4-bookmark limit is hit.
     */
    fun addUserBookmark(page: Int, name: String? = null) {
        viewModelScope.launch {
            when (bookmarkRepository.addUserBookmark(page, name)) {
                is AddUserResult.Added       -> _uiState.update { it.copy(limitReached = false) }
                is AddUserResult.LimitReached -> _uiState.update { it.copy(limitReached = true) }
            }
        }
    }

    /**
     * Deletes the User bookmark with [id].
     */
    fun deleteUserBookmark(id: Long) {
        viewModelScope.launch {
            bookmarkRepository.deleteUserBookmark(id)
        }
    }

    /**
     * Moves the User bookmark with [id] to [page].
     */
    fun moveUserBookmark(id: Long, page: Int) {
        viewModelScope.launch {
            bookmarkRepository.updateUserBookmarkPage(id, page)
        }
    }

    // ── Rename (both types) ───────────────────────────────────────────────────

    /**
     * Renames the bookmark identified by [id] and [type].
     * Sets [BookmarkUiState.nameTooLong] when the supplied name exceeds 50 chars.
     */
    fun renameBookmark(id: Long, type: BookmarkType, name: String?) {
        viewModelScope.launch {
            when (bookmarkRepository.rename(id, type, name)) {
                is RenameResult.Renamed  -> _uiState.update { it.copy(nameTooLong = false) }
                is RenameResult.TooLong  -> _uiState.update { it.copy(nameTooLong = true) }
                is RenameResult.NotFound -> Unit
            }
        }
    }

    // ── Page-level queries ────────────────────────────────────────────────────

    /**
     * Returns true if [page] is the current Tilawah page.
     * Used by the reader top bar to show the filled bookmark icon.
     */
    fun isTilawahPage(page: Int): Boolean =
        _uiState.value.tilawah?.page == page

    /**
     * Returns true if [page] has any bookmark (Tilawah or User).
     */
    fun isPageBookmarked(page: Int): Boolean =
        _uiState.value.bookmarks.any { it.page == page }

    // ── Navigation ────────────────────────────────────────────────────────────

    /** Called when the reader taps a bookmark entry to navigate to its page. */
    fun navigateToBookmark(entry: BookmarkEntry) {
        _navigateToPage.value = entry.page
    }

    /** Call after the navigation event has been consumed. */
    fun onNavigationHandled() {
        _navigateToPage.value = null
    }

    // ── Error flag clearers ───────────────────────────────────────────────────

    fun clearLimitReached() {
        _uiState.update { it.copy(limitReached = false) }
    }

    fun clearNameTooLong() {
        _uiState.update { it.copy(nameTooLong = false) }
    }

    companion object {
        const val MAX_USER_BOOKMARKS = 4
        
        @Deprecated(
            "Use stringResource(R.string.bookmark_limit_reached_message, MAX_USER_BOOKMARKS) in UI instead",
            ReplaceWith("stringResource(R.string.bookmark_limit_reached_message, MAX_USER_BOOKMARKS)")
        )
        const val MSG_LIMIT_REACHED  = "You've reached the maximum of 4 bookmarks."
    }
}
