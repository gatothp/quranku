package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.repository.ArabicTextRepository
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// ── UI state models ────────────────────────────────────────────────────────────

/**
 * Represents a single ayat row inside the per-page translation list (Requirement 8.6, 8.7).
 *
 * [translationText] is null when the translation file for this ayat could not be loaded;
 * the UI renders an "unavailable" message in that case while keeping the rest of the list
 * visible (Requirement 8.5).
 */
data class PageAyatItem(
    val surat: Int,            // 1..114
    val indonesianSuratName: String,
    val arabicSuratName: String,   // Arabic name from quran_index.json (e.g., "An-Nisaa")
    val ayat: Int,             // ≥ 1
    val translationText: String?, // null = file missing / unreadable
    val arabicText: String?    // null = not found in arabic.json
)

/**
 * UI state for the single-ayat Translation_View (Requirements 8.1, 8.2, 8.3, 8.4, 8.5).
 *
 * Sealed to distinguish loading, success, and failure states.
 */
sealed interface SingleAyatUiState {
    /** Loading is in progress. */
    data object Loading : SingleAyatUiState

    /**
     * Translation loaded successfully.
     *
     * Exposes all required display fields (Requirement 8.3):
     * Arabic surat name, ayat number, and the page on which the ayat begins.
     * [translationText] is the full Indonesian Kemenag translation paragraph.
     * [page] enables the "Open page" action (Requirement 8.4).
     * [canNavigatePrevious] is true when ayat > 1.
     * [canNavigateNext] is true when ayat < the last ayat in the surat.
     */
    data class Success(
        val surat: Int,
        val indonesianSuratName: String,
        val arabicSuratName: String,           // Arabic transliterated name from index
        val ayat: Int,
        val page: Int,                         // page on which the ayat begins (Ayat_Index)
        val translationText: String,
        val arabicText: String?,               // Uthmani Arabic text; null if not found
        val canNavigatePrevious: Boolean = false,
        val canNavigateNext: Boolean = false,
    ) : SingleAyatUiState

    /**
     * The translation file for this ayat could not be loaded (Requirement 8.5).
     * The UI shows a message indicating that the translation is unavailable.
     *
     * Still provides surat / ayat / page so an "Open page" action can remain available.
     * [canNavigatePrevious] and [canNavigateNext] enable tray navigation even when the
     * translation is missing.
     */
    data class Unavailable(
        val surat: Int,
        val indonesianSuratName: String,
        val arabicSuratName: String,           // Arabic transliterated name from index
        val ayat: Int,
        val page: Int,
        val canNavigatePrevious: Boolean = false,
        val canNavigateNext: Boolean = false,
    ) : SingleAyatUiState

    /**
     * A general error occurred (e.g. the ayat itself does not exist in the index).
     */
    data class Error(val message: String) : SingleAyatUiState
}

/**
 * UI state for the per-page Translation_View (Requirements 8.6, 8.7).
 */
sealed interface PageTranslationUiState {
    /** Loading is in progress. */
    data object Loading : PageTranslationUiState

    /**
     * Translation list loaded (possibly partially — individual ayats may be unavailable).
     *
     * [items] is ordered ascending by surat number then ayat number (Requirement 8.6).
     * Each [PageAyatItem] whose [PageAyatItem.translationText] is null should display
     * "Translation unavailable for this ayat." (Requirement 8.5).
     */
    data class Success(val items: List<PageAyatItem>) : PageTranslationUiState

    /** The page has no ayats in the index (should not normally occur for pages 1..604). */
    data class Empty(val page: Int) : PageTranslationUiState

    /** A fatal error occurred while loading the page-ayat index. */
    data class Error(val message: String) : PageTranslationUiState
}

// ── ViewModel ─────────────────────────────────────────────────────────────────

/**
 * Backs the Translation_View UI.
 *
 * Exposes two observable states:
 * - [singleAyatState] — for the per-ayat translation sheet (Requirement 8.1, 8.2, 8.3, 8.4, 8.5)
 * - [pageTranslationState] — for the per-page translation list (Requirement 8.6, 8.7)
 *
 * Also exposes [openPage] — the page number the UI should navigate to — as a one-shot
 * event flow (Requirement 8.4).
 *
 * Requirements: 8.1, 8.2, 8.3, 8.4, 8.5, 8.6, 8.7
 */
class TranslationViewModel(
    private val translationRepository: TranslationRepository,
    private val indexRepository: QuranIndexRepository,
    private val arabicTextRepository: ArabicTextRepository
) : ViewModel() {

    // ── Single-ayat state ─────────────────────────────────────────────────────

    private val _singleAyatState = MutableStateFlow<SingleAyatUiState>(SingleAyatUiState.Loading)

    /** Observable state for the single-ayat translation sheet. */
    val singleAyatState: StateFlow<SingleAyatUiState> = _singleAyatState.asStateFlow()

    // ── Per-page state ────────────────────────────────────────────────────────

    private val _pageTranslationState =
        MutableStateFlow<PageTranslationUiState>(PageTranslationUiState.Loading)

    /** Observable state for the per-page translation list. */
    val pageTranslationState: StateFlow<PageTranslationUiState> =
        _pageTranslationState.asStateFlow()

    // ── Open-page event ───────────────────────────────────────────────────────

    /**
     * One-shot event emitted when the reader activates the "Open page" action from the
     * single-ayat translation view (Requirement 8.4).
     *
     * The value is the Page_Number to navigate to; null means no pending navigation.
     * Consumers should collect this and reset it after acting.
     */
    private val _openPage = MutableStateFlow<Int?>(null)
    val openPage: StateFlow<Int?> = _openPage.asStateFlow()

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Loads the Indonesian Kemenag translation and display metadata for a single ayat.
     *
     * Sets [singleAyatState] to [SingleAyatUiState.Loading] immediately, then either
     * [SingleAyatUiState.Success] or [SingleAyatUiState.Unavailable] once the I/O
     * completes (Requirement 8.1, 8.3, 8.5).
     *
     * If [surat] and [ayat] cannot be resolved to a page via the Ayat_Index, emits
     * [SingleAyatUiState.Error] (which should not occur for valid inputs from the
     * search/go-to flows).
     *
     * @param surat  1..114
     * @param ayat   ≥ 1 and existing within [surat]
     */
    fun loadSingleAyat(surat: Int, ayat: Int) {
        _singleAyatState.value = SingleAyatUiState.Loading
        viewModelScope.launch {
            // Ensure the index is available
            indexRepository.load()

            // Resolve the page from the Ayat_Index (Requirement 8.3, 8.4)
            val pageResult = indexRepository.pageForAyat(surat, ayat)
            if (pageResult.isFailure) {
                _singleAyatState.value = SingleAyatUiState.Error(
                    "Ayat $surat:$ayat not found in the index."
                )
                return@launch
            }
            val page = pageResult.getOrThrow()

            // Load the Indonesian surat name
            val suratNameResult = translationRepository.indonesianSuratName(surat)
            val suratName = suratNameResult.getOrElse { "Surat $surat" }

            // Load the Arabic (transliterated) surat name
            val arabicNameResult = indexRepository.arabicSuratName(surat)
            val arabicName = arabicNameResult.getOrElse { "Surat $surat" }

            // Load the translation text; unavailable if file missing (Requirement 8.5)
            val textResult = translationRepository.ayatText(surat, ayat)
            val maxAyat = indexRepository.maxAyat(surat)
            _singleAyatState.value = if (textResult.isSuccess) {
                SingleAyatUiState.Success(
                    surat = surat,
                    indonesianSuratName = suratName,
                    arabicSuratName = arabicName,
                    ayat = ayat,
                    page = page,
                    translationText = textResult.getOrThrow(),
                    arabicText = arabicTextRepository.arabicText(surat, ayat),
                    canNavigatePrevious = ayat > 1,
                    canNavigateNext = maxAyat > 0 && ayat < maxAyat,
                )
            } else {
                SingleAyatUiState.Unavailable(
                    surat = surat,
                    indonesianSuratName = suratName,
                    arabicSuratName = arabicName,
                    ayat = ayat,
                    page = page,
                    canNavigatePrevious = ayat > 1,
                    canNavigateNext = maxAyat > 0 && ayat < maxAyat,
                )
            }
        }
    }

    /**
     * Loads translations for every ayat on [page], ordered ascending by surat then ayat
     * (Requirement 8.6, 8.7).
     *
     * Sets [pageTranslationState] to [PageTranslationUiState.Loading] immediately.
     * Each ayat that fails to load is represented as a [PageAyatItem] with a null
     * [PageAyatItem.translationText] so the rest of the list still renders
     * (Requirement 8.5).
     *
     * @param page  1..604
     */
    fun loadPageTranslation(page: Int) {
        _pageTranslationState.value = PageTranslationUiState.Loading
        viewModelScope.launch {
            // Ensure the index is available
            indexRepository.load()

            // Page_Ayat_Index: ordered surat then ayat (Requirement 8.6)
            val ayatRefs: List<AyatRef> = indexRepository.ayatsOnPage(page)
            if (ayatRefs.isEmpty()) {
                _pageTranslationState.value = PageTranslationUiState.Empty(page)
                return@launch
            }

            // Load each ayat's surat name and translation text
            val items = ayatRefs.map { ref ->
                val suratName = translationRepository.indonesianSuratName(ref.surat)
                    .getOrElse { "Surat ${ref.surat}" }

                val arabicName = indexRepository.arabicSuratName(ref.surat)
                    .getOrElse { "Surat ${ref.surat}" }

                val translationText = translationRepository.ayatText(ref.surat, ref.ayat)
                    .getOrNull() // null = unavailable (Requirement 8.5)

                val arabicText = arabicTextRepository.arabicText(ref.surat, ref.ayat)

                PageAyatItem(
                    surat = ref.surat,
                    indonesianSuratName = suratName,
                    arabicSuratName = arabicName,
                    ayat = ref.ayat,
                    translationText = translationText,
                    arabicText = arabicText
                )
            }

            _pageTranslationState.value = PageTranslationUiState.Success(items)
        }
    }

    /**
     * Returns the current surat/ayat from [singleAyatState], or null when the state
     * does not carry a valid ayat reference (e.g. Loading or Error).
     */
    private fun currentSuratAyat(): Pair<Int, Int>? = when (val s = _singleAyatState.value) {
        is SingleAyatUiState.Success     -> Pair(s.surat, s.ayat)
        is SingleAyatUiState.Unavailable -> Pair(s.surat, s.ayat)
        else                             -> null
    }

    /**
     * Navigates to the next ayat within the same surat (ayat + 1).
     * No-op when already at the last ayat or when [singleAyatState] is not a
     * [SingleAyatUiState.Success] or [SingleAyatUiState.Unavailable].
     */
    fun navigateNextAyat() {
        val (surat, ayat) = currentSuratAyat() ?: return
        val maxAyat = indexRepository.maxAyat(surat)
        if (maxAyat > 0 && ayat < maxAyat) loadSingleAyat(surat, ayat + 1)
    }

    /**
     * Navigates to the previous ayat within the same surat (ayat - 1).
     * No-op when already at the first ayat or when [singleAyatState] is not a
     * [SingleAyatUiState.Success] or [SingleAyatUiState.Unavailable].
     */
    fun navigatePreviousAyat() {
        val (surat, ayat) = currentSuratAyat() ?: return
        if (ayat > 1) loadSingleAyat(surat, ayat - 1)
    }

    /**
     * Triggers navigation to the page containing the ayat currently shown in the
     * single-ayat view (Requirement 8.4).
     *
     * Emits a page number via [openPage]. No-op when the current state does not carry
     * a page number.
     */
    fun openCurrentAyatPage() {
        val page = when (val state = _singleAyatState.value) {
            is SingleAyatUiState.Success     -> state.page
            is SingleAyatUiState.Unavailable -> state.page
            else                             -> null
        }
        if (page != null) {
            _openPage.value = page
        }
    }

    /**
     * Resets the [openPage] one-shot event after the consumer has handled it.
     */
    fun onOpenPageHandled() {
        _openPage.value = null
    }
}
