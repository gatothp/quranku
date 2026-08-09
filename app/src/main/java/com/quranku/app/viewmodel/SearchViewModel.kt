package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The maximum number of characters accepted in a search query (Requirement 6.1).
 */
private const val QUERY_MAX_LENGTH = 200

/**
 * A single search result row enriched with the Indonesian surat name for display.
 *
 * Wraps [SearchMatch] (surat, ayat, page, snippet) and adds [indonesianSuratName]
 * loaded from the translation corpus after the search completes (Requirement 6.2 —
 * "showing for each match the surat number, ayat number, referenced Page_Number,
 * and a snippet of the matching translation text" plus the Indonesian surat name
 * as the primary display label per the UI design spec).
 */
data class SearchResultItem(
    val surat: Int,
    val ayat: Int,
    val page: Int,
    val snippet: String,
    /** The Indonesian Kemenag surat name (e.g. "Al-Baqarah"). Falls back to "Surat {n}" if unavailable. */
    val indonesianSuratName: String,
)

/**
 * UI state for the Search screen.
 *
 * The state machine has four exclusive display states conveyed by the combination of
 * [query], [isLoading], [results], and [noResults]:
 *
 * - **Idle** (`query.isBlank()`): no search has been submitted yet.
 * - **Invalid** (`queryError != null`): query was empty/whitespace; show the request-text
 *   message in [queryError].
 * - **Loading** (`isLoading == true`): corpus is being fetched / search is running.
 * - **Results** (`results.isNotEmpty()`): ordered list of up to 50 matches.
 *   If [truncated] is true the UI should display a "Showing first 50 of many matches" footer.
 * - **No results** (`noResults == true`): query was valid but returned no matches.
 *
 * Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.7
 */
data class SearchUiState(
    /** The current text in the search field (may be empty). */
    val query: String = "",
    /** True while the corpus is loading or the search is running. */
    val isLoading: Boolean = false,
    /** Non-null when the query was rejected (empty/whitespace); holds a marker for the error type. */
    val queryError: String? = null,
    /**
     * The list of matching ayats (at most 50), ordered by surat then ayat.
     * Each item is enriched with the Indonesian surat name for display (Requirement 6.2).
     */
    val results: List<SearchResultItem> = emptyList(),
    /** True when the total number of matches exceeded 50 and results are therefore truncated. */
    val truncated: Boolean = false,
    /** True when the query was valid but matched no ayat. */
    val noResults: Boolean = false
) {
    companion object {
        /** Marker key for empty query error - UI should load string from resources */
        const val MSG_ENTER_TEXT = "MSG_ENTER_TEXT"

        @Deprecated("Use stringResource in UI", ReplaceWith("stringResource(R.string.search_msg_truncated)"))
        const val MSG_TRUNCATED = "Showing first 50 of many matches — refine your search."

        @Deprecated("Use stringResource in UI", ReplaceWith("stringResource(R.string.search_msg_no_results, query)"))
        fun msgNoResults(query: String) = "No ayat matched \u201c$query\u201d. Try different words."
    }
}

/**
 * ViewModel for the Search screen (Ayat_Search feature).
 *
 * Responsibilities:
 * - Accept a search query of 1..200 characters (Requirement 6.1).
 * - Reject empty / whitespace-only queries with [SearchUiState.MSG_ENTER_TEXT]
 *   (Requirements 6.5, 6.7).
 * - Delegate the actual search to the pure [TranslationRepository.search] function over the
 *   lazily-cached corpus (Requirements 6.2, 6.3, 6.4).
 * - Enrich each match with the Indonesian surat name for display (UI design spec).
 * - Expose the ordered, capped result list together with the truncation flag and a no-results
 *   indicator.
 *
 * The ViewModel holds no Android UI references in its logic paths and is fully JVM-testable.
 *
 * Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.7
 */
class SearchViewModel(
    private val translationRepository: TranslationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())

    /**
     * Observable UI state for the Search screen.
     */
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Called whenever the search query field text changes.
     *
     * Updates [SearchUiState.query] and clears any previous error / result state so the
     * screen returns to an idle appearance while the user is typing. The actual search is
     * only triggered by [submitSearch].
     *
     * Silently trims the input to [QUERY_MAX_LENGTH] characters to respect the 200-character
     * limit from the UI side (Requirement 6.1).
     */
    fun onQueryChanged(rawQuery: String) {
        val trimmed = rawQuery.take(QUERY_MAX_LENGTH)
        _uiState.value = SearchUiState(query = trimmed)
    }

    /**
     * Submits the current query for searching.
     *
     * Validation rules applied before hitting the corpus:
     * 1. If the query (after stripping leading/trailing whitespace) is empty, set
     *    [SearchUiState.queryError] to [SearchUiState.MSG_ENTER_TEXT] and return early
     *    (Requirements 6.5, 6.7).
     * 2. Otherwise load the corpus (cached after first call) and invoke the pure `search`
     *    function, then enrich each [SearchMatch] with its Indonesian surat name, and
     *    expose the [SearchUiState.results] / [SearchUiState.truncated] /
     *    [SearchUiState.noResults] state accordingly.
     *
     * Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.7
     */
    fun submitSearch() {
        val currentQuery = _uiState.value.query

        // Reject empty / whitespace-only queries (Requirements 6.5, 6.7)
        if (currentQuery.isBlank()) {
            _uiState.value = _uiState.value.copy(
                queryError = SearchUiState.MSG_ENTER_TEXT,
                results = emptyList(),
                truncated = false,
                noResults = false
            )
            return
        }

        // Launch async corpus fetch + search
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading = true,
                queryError = null,
                results = emptyList(),
                truncated = false,
                noResults = false
            )

            // Load the corpus (lazy, cached — subsequent calls are instant)
            val corpus = translationRepository.corpus()

            // Run the pure search (Requirements 6.2, 6.3, 6.4)
            val result = translationRepository.search(currentQuery, corpus)

            // Enrich each match with its Indonesian surat name for display.
            // Surat names are resolved from the translation assets; fall back to "Surat {n}"
            // when the name file is unavailable.
            val enriched = result.matches.map { match ->
                val suratName = translationRepository.indonesianSuratName(match.surat)
                    .getOrElse { "Surat ${match.surat}" }
                SearchResultItem(
                    surat = match.surat,
                    ayat = match.ayat,
                    page = match.page,
                    snippet = match.snippet,
                    indonesianSuratName = suratName,
                )
            }

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                results = enriched,
                truncated = result.truncated,
                noResults = enriched.isEmpty()
            )
        }
    }

    /**
     * Clears all search state and returns the screen to the idle/initial state.
     *
     * Useful when the user taps a clear button or navigates away and back.
     */
    fun clearSearch() {
        _uiState.value = SearchUiState()
    }
}
