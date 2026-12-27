package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ── UI state types ────────────────────────────────────────────────────────────

/**
 * The display model for the Surat/Juz browser.
 *
 * [items] is the single, pre-ordered interleaved list produced by
 * [QuranIndexRepository.suratJuzBrowse]: 30 [SuratJuzListItem.JuzHeader] entries
 * interspersed with 114 [SuratJuzListItem.SuratRow] entries in reading order.
 * The UI renders this list directly — no grouping or re-ordering required.
 *
 * Requirement 4.1, 4.2, 4.3
 */
data class SuratJuzBrowseUiState(
    val items: List<SuratJuzListItem> = emptyList()
)

/**
 * Navigation error messages surfaced by [NavigationViewModel] when a request is rejected.
 *
 * [message] should be shown inline (next to the relevant field) or as a snackbar,
 * depending on the surface. The [currentPage] is preserved when this is non-null.
 */
data class NavigationError(val message: String)

/**
 * Combined UI state for the [NavigationViewModel].
 *
 * [browseUiState]  — the browser list; populated after the index is loaded.
 * [navigationError] — non-null when the last navigation request was rejected; the
 *                     caller should clear it (e.g. after showing the error) by calling
 *                     [NavigationViewModel.clearError].
 * [navigateToPage] — non-null when a navigation request was accepted; the caller
 *                    should consume it by calling [NavigationViewModel.consumeNavigation].
 * [goToSuratError] — inline error for the Surat field in Go-to.
 * [goToAyatError]  — inline error for the Ayat field in Go-to.
 * [goToGeneralError] — error when both fields are missing/invalid (non-whole-number or empty).
 */
data class NavigationUiState(
    val browseUiState: SuratJuzBrowseUiState = SuratJuzBrowseUiState(),
    val navigationError: NavigationError? = null,
    val navigateToPage: Int? = null,
    val goToSuratError: String? = null,
    val goToAyatError: String? = null,
    val goToGeneralError: String? = null
)

// ── ViewModel ─────────────────────────────────────────────────────────────────

/**
 * Backs the Surat/Juz browser and the Go-to feature.
 *
 * **Surat/Juz browser** (Requirements 4.1–4.7)
 * Exposes the single interleaved browse list straight from
 * [QuranIndexRepository.suratJuzBrowse] so the UI needs no grouping logic of its own.
 * Selecting a [SuratJuzListItem.SuratRow] navigates to its first-ayat page;
 * selecting a [SuratJuzListItem.JuzHeader] navigates to the juz's first page.
 * Out-of-range surat (not 1..114) or juz (not 1..30) selections are rejected with an
 * explanatory message; the current page is preserved.
 *
 * **Go-to** (Requirements 5.1–5.5)
 * Validates the surat (1..114) and ayat (≥ 1, must exist in the surat) fields; on
 * success navigates to the ayat's page. On any rejection the current page is kept and
 * a specific error message is produced.
 */
class NavigationViewModel(
    private val quranIndexRepository: QuranIndexRepository,
    private val translationRepository: TranslationRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(NavigationUiState())
    val uiState: StateFlow<NavigationUiState> = _uiState.asStateFlow()

    /** Surah names loaded from the database, keyed by surat number (1..114). */
    private val _surahNames = MutableStateFlow<Map<Int, String>>(emptyMap())
    val surahNames: StateFlow<Map<Int, String>> = _surahNames.asStateFlow()

    // ── Initialisation ────────────────────────────────────────────────────────

    init {
        // loadBrowseList() is intentionally NOT called here.
        // In release builds the translation database lives in a PAD pack that is not yet
        // installed when the ViewModel is first created (before the setup flow completes).
        // QurankulApp calls onSetupComplete() once setup is done and both the index and
        // the translation pack are available.
    }

    /**
     * Called by QurankulApp after the setup phase completes (index loaded + translation pack
     * installed). Loads the browse list and surah names from the now-available repositories.
     */
    fun onSetupComplete() {
        loadBrowseList()
    }

    /**
     * Loads the browse list from the repository and populates [NavigationUiState.browseUiState].
     * Uses surah names from the database when available.
     */
    private fun loadBrowseList() {
        viewModelScope.launch {
            // Ensure the index is loaded (no-op if already cached).
            quranIndexRepository.load()
            val dbNames = translationRepository.allSurahNames()

            // Fall back to transliterated names from the index when the translation pack
            // is not yet accessible (e.g. getPackLocation() returned null at repo init).
            val resolvedNames: Map<Int, String> = if (dbNames.isNotEmpty()) {
                dbNames
            } else {
                quranIndexRepository.surats()
                    .mapIndexed { idx, info -> (idx + 1) to info.transliteratedName }
                    .toMap()
            }
            _surahNames.value = resolvedNames

            val items = quranIndexRepository.suratJuzBrowse().map { item ->
                when (item) {
                    is SuratJuzListItem.SuratRow -> {
                        val dbName = resolvedNames[item.number]
                        if (dbName != null) item.copy(name = dbName) else item
                    }
                    else -> item
                }
            }
            _uiState.update { current ->
                current.copy(browseUiState = SuratJuzBrowseUiState(items = items))
            }
        }
    }

    // ── Surat/Juz browser selections ─────────────────────────────────────────

    /**
     * Called when the reader selects a [SuratJuzListItem.SuratRow] from the browser.
     *
     * Navigates to the surat's first-ayat page ([QuranIndexRepository.pageForSurat]).
     * Rejects the request with an explanatory message if [suratNumber] is outside 1..114.
     *
     * Requirements 4.4, 4.6
     */
    fun onSuratSelected(suratNumber: Int) {
        if (suratNumber < 1 || suratNumber > 114) {
            _uiState.update { current ->
                current.copy(
                    navigationError = NavigationError(
                        "Invalid surat number $suratNumber. Valid surat numbers are 1 to 114."
                    ),
                    navigateToPage = null
                )
            }
            return
        }

        val result = quranIndexRepository.pageForSurat(suratNumber)
        result.fold(
            onSuccess = { page ->
                _uiState.update { current ->
                    current.copy(
                        navigateToPage = page,
                        navigationError = null
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { current ->
                    current.copy(
                        navigationError = NavigationError(
                            error.message
                                ?: "Could not find the starting page for surat $suratNumber."
                        ),
                        navigateToPage = null
                    )
                }
            }
        )
    }

    /**
     * Called when the reader selects a [SuratJuzListItem.JuzHeader] from the browser.
     *
     * Navigates to the juz's first page ([QuranIndexRepository.pageForJuz]).
     * Rejects the request with an explanatory message if [juzNumber] is outside 1..30.
     *
     * Requirements 4.5, 4.7
     */
    fun onJuzSelected(juzNumber: Int) {
        if (juzNumber < 1 || juzNumber > 30) {
            _uiState.update { current ->
                current.copy(
                    navigationError = NavigationError(
                        "Invalid juz number $juzNumber. Valid juz numbers are 1 to 30."
                    ),
                    navigateToPage = null
                )
            }
            return
        }

        val result = quranIndexRepository.pageForJuz(juzNumber)
        result.fold(
            onSuccess = { page ->
                _uiState.update { current ->
                    current.copy(
                        navigateToPage = page,
                        navigationError = null
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { current ->
                    current.copy(
                        navigationError = NavigationError(
                            error.message
                                ?: "Could not find the starting page for juz $juzNumber."
                        ),
                        navigateToPage = null
                    )
                }
            }
        )
    }

    // ── Go-to feature ─────────────────────────────────────────────────────────

    /**
     * Validates the supplied [suratInput] and [ayatInput] strings and, on success,
     * navigates to the page where the specified ayat begins.
     *
     * Validation rules (Requirements 5.1–5.5):
     * - Either or both inputs being empty / non-whole-number → [NavigationUiState.goToGeneralError].
     * - Surat out of 1..114 → [NavigationUiState.goToSuratError].
     * - Ayat < 1 or not present in the surat → [NavigationUiState.goToAyatError].
     * - On success → [NavigationUiState.navigateToPage] set to the resolved page.
     *
     * The current page is never changed on rejection.
     */
    fun onGoToSubmitted(suratInput: String, ayatInput: String) {
        // Clear previous Go-to errors first.
        _uiState.update { current ->
            current.copy(
                goToSuratError = null,
                goToAyatError = null,
                goToGeneralError = null,
                navigateToPage = null
            )
        }

        val suratTrimmed = suratInput.trim()
        val ayatTrimmed = ayatInput.trim()

        // Requirement 5.5: empty or non-whole-number inputs
        val suratInt = suratTrimmed.toIntOrNull()
        val ayatInt = ayatTrimmed.toIntOrNull()

        if (suratTrimmed.isEmpty() || ayatTrimmed.isEmpty() ||
            suratInt == null || ayatInt == null
        ) {
            _uiState.update { current ->
                current.copy(
                    goToGeneralError = "Enter whole numbers for surat and ayat."
                )
            }
            return
        }

        // Requirement 5.3: surat out of range
        if (suratInt < 1 || suratInt > 114) {
            _uiState.update { current ->
                current.copy(
                    goToSuratError = "Enter a surat number from 1 to 114."
                )
            }
            return
        }

        // Requirement 5.4: ayat < 1 or does not exist in surat
        if (ayatInt < 1 || !quranIndexRepository.ayatExists(suratInt, ayatInt)) {
            _uiState.update { current ->
                current.copy(
                    goToAyatError = "Ayat $ayatInt doesn't exist in surat $suratInt."
                )
            }
            return
        }

        // Requirement 5.2: valid surat and ayat — navigate to the ayat's page
        val result = quranIndexRepository.pageForAyat(suratInt, ayatInt)
        result.fold(
            onSuccess = { page ->
                _uiState.update { current ->
                    current.copy(
                        navigateToPage = page,
                        goToSuratError = null,
                        goToAyatError = null,
                        goToGeneralError = null
                    )
                }
            },
            onFailure = { error ->
                _uiState.update { current ->
                    current.copy(
                        goToAyatError = error.message
                            ?: "Ayat $ayatInt doesn't exist in surat $suratInt."
                    )
                }
            }
        )
    }

    // ── State-consumption helpers ─────────────────────────────────────────────

    /**
     * Clears the [NavigationUiState.navigationError] after the UI has displayed it.
     */
    fun clearError() {
        _uiState.update { current ->
            current.copy(navigationError = null)
        }
    }

    /**
     * Clears all Go-to field errors after the UI has displayed them.
     */
    fun clearGoToErrors() {
        _uiState.update { current ->
            current.copy(
                goToSuratError = null,
                goToAyatError = null,
                goToGeneralError = null
            )
        }
    }

    /**
     * Consumes the [NavigationUiState.navigateToPage] event after the UI has handled it.
     * Should be called immediately after the UI has triggered navigation.
     */
    fun consumeNavigation() {
        _uiState.update { current ->
            current.copy(navigateToPage = null)
        }
    }
}
