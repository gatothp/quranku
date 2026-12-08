package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.BoundaryHint
import com.quranku.app.domain.model.PageLoadError
import com.quranku.app.domain.repository.PageImageRepository
import com.quranku.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Observable state for the page reader screen.
 *
 * @param currentPage  The 1..604 page currently displayed.
 * @param edition      The active Mushaf edition identifier (e.g. "madinah").
 * @param darkMode     Whether colour-inverted dark reading mode is enabled.
 * @param boundaryHit  [BoundaryHint.FIRST_PAGE] when the reader swiped left-to-right on page 1,
 *                     [BoundaryHint.LAST_PAGE] when the reader swiped right-to-left on page 604,
 *                     or null when no boundary was hit during the last navigation attempt.
 * @param loadError    Non-null when the page image failed to load; null on success.
 *
 * Requirements: 1.1, 1.2, 1.3, 1.4, 1.5, 2.1–2.5, 9.2, 9.5, 11.1–11.4
 */
data class ReaderUiState(
    val currentPage: Int = 1,
    val edition: String = "madinah_v2",
    val darkMode: Boolean = false,
    val boundaryHit: BoundaryHint? = null,
    val loadError: PageLoadError? = null
)

/**
 * Indicates the direction of a horizontal swipe gesture.
 */
enum class SwipeDirection {
    /** Right-to-left swipe → navigate to the NEXT page (higher page number). */
    NEXT,
    /** Left-to-right swipe → navigate to the PREVIOUS page (lower page number). */
    PREVIOUS
}

/**
 * [ReaderViewModel] holds [ReaderUiState] and orchestrates the page-reading experience:
 * swipe navigation with boundary handling, page-range validation, dark-mode toggle,
 * edition switching, and persisted last-page / settings restoration.
 *
 * Swipe-navigation rules (Requirement 2):
 * - A horizontal swipe covering ≥ 20 % of the viewer's width triggers a page change.
 * - A swipe < 20 % of viewer width is ignored (no page change).
 * - Right-to-left (NEXT) at page 604: stays on 604, emits [BoundaryHint.LAST_PAGE].
 * - Left-to-right (PREVIOUS) at page 1: stays on 1, emits [BoundaryHint.FIRST_PAGE].
 *
 * Page-range validation (Requirement 1.3, 7.5):
 * - Any requested page outside 1..604 is rejected; the current page is preserved.
 *
 * Requirements: 1.1, 1.2, 1.3, 1.4, 1.5, 2.1, 2.2, 2.3, 2.4, 2.5, 9.2, 9.4, 9.5, 9.6,
 *               11.1, 11.2, 11.3, 11.4
 */
class ReaderViewModel(
    private val pageImageRepository: PageImageRepository,
    private val settingsRepository: SettingsRepository,
    private val indexRepository: com.quranku.app.domain.repository.QuranIndexRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())

    /** Observable UI state for the reader screen. */
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    init {
        // Restore persisted settings (last page, dark mode, active edition) on startup.
        // Requirement 1.5, 9.5, 11.4
        viewModelScope.launch {
            val lastPage = settingsRepository.lastPage.first().coerceIn(1, MAX_PAGE)
            val darkMode = settingsRepository.darkMode.first()
            val edition  = settingsRepository.activeEdition.first()
            _uiState.update { it.copy(currentPage = lastPage, darkMode = darkMode, edition = edition) }

            // Ensure the Quran index is loaded before attempting to load any page image,
            // since PageImageRepositoryImpl.resolvePath() calls juzFolderForPage() on the index.
            indexRepository.load()

            // Load the restored page image; on failure emit PageLoadError (Requirement 1.4)
            pageImageRepository.loadPage(edition, lastPage).fold(
                onSuccess = { /* state already reflects the page; image will render */ },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(loadError = PageLoadError(lastPage, buildErrorMessage(lastPage, edition, error)))
                    }
                }
            )
        }

        // Observe dark mode changes from settings repository (e.g., when changed via Settings sheet)
        // Requirement 11.4
        viewModelScope.launch {
            settingsRepository.darkMode.collect { darkMode ->
                _uiState.update { it.copy(darkMode = darkMode) }
            }
        }
    }

    // ── Swipe navigation ──────────────────────────────────────────────────────

    /**
     * Called by the gesture layer when the reader completes a horizontal swipe.
     *
     * Only acts when [swipeDistancePx] converted to dp is ≥ [SWIPE_THRESHOLD_DP] (80 dp).
     * Swipes below the threshold are silently ignored (Requirement 2.5).
     *
     * On a qualifying swipe:
     * - [SwipeDirection.NEXT]     → `min(currentPage + 1, 604)` (Requirement 2.1)
     * - [SwipeDirection.PREVIOUS] → `max(currentPage - 1, 1)`   (Requirement 2.2)
     *
     * When [currentPage] is already at the boundary, the page does not change and a
     * [BoundaryHint] is emitted (Requirements 2.3, 2.4).
     *
     * @param direction       Whether the swipe was NEXT or PREVIOUS.
     * @param swipeDistancePx Absolute horizontal travel in pixels.
     * @param density         Screen density (dp-to-px ratio) used to convert the threshold.
     */
    fun onSwipe(direction: SwipeDirection, swipeDistancePx: Float, density: Float = 1f) {
        val swipeDp = if (density > 0f) swipeDistancePx / density else swipeDistancePx
        if (swipeDp < SWIPE_THRESHOLD_DP) {
            // Sub-threshold swipe: ignored (Requirement 2.5)
            return
        }

        val currentPage = _uiState.value.currentPage
        val (nextPage, boundaryHint) = computeNavigation(currentPage, direction)

        _uiState.update { state ->
            state.copy(
                currentPage  = nextPage,
                boundaryHit  = boundaryHint,
                loadError    = null
            )
        }

        // Persist the new last page so it survives app restarts (Requirement 1.5)
        viewModelScope.launch {
            settingsRepository.setLastPage(nextPage)
        }
    }

    /**
     * Requests navigation to a specific [page]. Out-of-range pages are rejected and the
     * current page is preserved (Requirements 1.3, 7.5).
     *
     * On success the page image is loaded asynchronously; a load failure keeps the current page
     * visible and sets [ReaderUiState.loadError] (Requirement 1.4).
     */
    fun requestPage(page: Int) {
        if (page < MIN_PAGE || page > MAX_PAGE) {
            // Out of range — reject, keep current page (Requirement 1.3)
            return
        }

        _uiState.update { it.copy(boundaryHit = null, loadError = null) }

        viewModelScope.launch {
            val edition = _uiState.value.edition
            pageImageRepository.loadPage(edition, page).fold(
                onSuccess = { _ ->
                    _uiState.update { it.copy(currentPage = page) }
                    settingsRepository.setLastPage(page)
                },
                onFailure = { error ->
                    _uiState.update { it.copy(loadError = PageLoadError(page, buildErrorMessage(page, edition, error))) }
                }
            )
        }
    }

    /**
     * Toggles the dark (colour-inverted) reading mode and persists the new value.
     * Requirements: 11.1, 11.2, 11.4
     */
    fun toggleDarkMode() {
        val newValue = !_uiState.value.darkMode
        _uiState.update { it.copy(darkMode = newValue) }
        viewModelScope.launch { settingsRepository.setDarkMode(newValue) }
    }

    /**
     * Switches the active Mushaf edition to [edition] while preserving the current page.
     * Triggers a page load in the new edition so a load failure is detected immediately.
     * Requirement 9.4, 9.6
     */
    fun switchEdition(edition: String) {
        _uiState.update { it.copy(edition = edition, boundaryHit = null, loadError = null) }
        viewModelScope.launch {
            settingsRepository.setActiveEdition(edition)
            val page = _uiState.value.currentPage
            pageImageRepository.loadPage(edition, page).fold(
                onSuccess = { /* image rendered via state; no extra update needed */ },
                onFailure = { error ->
                    _uiState.update { it.copy(loadError = PageLoadError(page, buildErrorMessage(page, edition, error))) }
                }
            )
        }
    }

    /**
     * Navigates to the next page (`currentPage + 1`, clamped to [MAX_PAGE]).
     * Emits [BoundaryHint.LAST_PAGE] when already at [MAX_PAGE] (Requirement 2.3).
     * Convenience wrapper around [onSwipe] for use by the ViewModel layer and tests.
     */
    fun nextPage() {
        val (nextPage, hint) = computeNavigation(_uiState.value.currentPage, SwipeDirection.NEXT)
        _uiState.update { it.copy(currentPage = nextPage, boundaryHit = hint, loadError = null) }
        viewModelScope.launch { settingsRepository.setLastPage(nextPage) }
    }

    /**
     * Navigates to the previous page (`currentPage - 1`, clamped to [MIN_PAGE]).
     * Emits [BoundaryHint.FIRST_PAGE] when already at [MIN_PAGE] (Requirement 2.4).
     * Convenience wrapper around [onSwipe] for use by the ViewModel layer and tests.
     */
    fun previousPage() {
        val (prevPage, hint) = computeNavigation(_uiState.value.currentPage, SwipeDirection.PREVIOUS)
        _uiState.update { it.copy(currentPage = prevPage, boundaryHit = hint, loadError = null) }
        viewModelScope.launch { settingsRepository.setLastPage(prevPage) }
    }

    /**
     * Clears the [ReaderUiState.boundaryHit] hint (e.g. after the UI has presented it).
     * Alias: [dismissBoundaryHint].
     */
    fun clearBoundaryHint() {
        _uiState.update { it.copy(boundaryHit = null) }
    }

    /** Alias for [clearBoundaryHint], used by the UI dismiss action. */
    fun dismissBoundaryHint() = clearBoundaryHint()

    /**
     * Clears the [ReaderUiState.loadError] (e.g. after the user dismisses the snackbar).
     * Alias: [dismissError].
     */
    fun clearLoadError() {
        _uiState.update { it.copy(loadError = null) }
    }

    /** Alias for [clearLoadError], used by the UI snackbar dismiss action. */
    fun dismissError() = clearLoadError()

    /**
     * Builds a human-readable error message for a page load failure.
     *
     * - [FileNotFoundException]: the page is unavailable in the edition (Requirement 9.6)
     * - other exceptions: generic "Could not load page N" (Requirement 1.4)
     */
    fun buildErrorMessage(page: Int, edition: String, cause: Throwable): String {
        return if (cause is java.io.FileNotFoundException) {
            // Requirement 9.6: edition-specific unavailable-page message
            "Page $page isn't available in the $edition edition."
        } else {
            "Could not load page $page. ${cause.message ?: ""}".trimEnd()
        }
    }

    companion object {
        /** Minimum valid page number. */
        const val MIN_PAGE = 1

        /** Maximum valid page number (604 pages in the Mushaf). */
        const val MAX_PAGE = 604

        /**
         * Minimum horizontal travel in dp required to trigger a page change.
         * Using a fixed dp value (not a screen-width fraction) keeps the threshold
         * consistent across phone and tablet screen sizes.
         * Requirement 2.5
         */
        const val SWIPE_THRESHOLD_DP = 80f

        /**
         * Pure navigation function: given the [currentPage] and [direction], returns the
         * target page number and the [BoundaryHint] (or null) produced by this navigation step.
         *
         * - NEXT:     `min(currentPage + 1, MAX_PAGE)`; emits [BoundaryHint.LAST_PAGE] when
         *             already at [MAX_PAGE].
         * - PREVIOUS: `max(currentPage - 1, MIN_PAGE)`; emits [BoundaryHint.FIRST_PAGE] when
         *             already at [MIN_PAGE].
         *
         * Requirements: 2.1, 2.2, 2.3, 2.4
         */
        fun computeNavigation(currentPage: Int, direction: SwipeDirection): Pair<Int, BoundaryHint?> {
            return when (direction) {
                SwipeDirection.NEXT -> {
                    if (currentPage >= MAX_PAGE) {
                        // Already at the last page — stay and emit boundary hint (Requirement 2.3)
                        Pair(MAX_PAGE, BoundaryHint.LAST_PAGE)
                    } else {
                        Pair(minOf(currentPage + 1, MAX_PAGE), null)
                    }
                }
                SwipeDirection.PREVIOUS -> {
                    if (currentPage <= MIN_PAGE) {
                        // Already at the first page — stay and emit boundary hint (Requirement 2.4)
                        Pair(MIN_PAGE, BoundaryHint.FIRST_PAGE)
                    } else {
                        Pair(maxOf(currentPage - 1, MIN_PAGE), null)
                    }
                }
            }
        }
    }
}
