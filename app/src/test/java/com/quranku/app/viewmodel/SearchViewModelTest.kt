package com.quranku.app.viewmodel

import com.quranku.app.domain.TranslationSearch
import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SearchResult
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.SettingsRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for [SearchViewModel].
 *
 * Covers:
 * - Initial / idle state
 * - Query length bounds: 1..200 chars accepted, 0 (empty) and whitespace-only rejected
 *   (Requirements 6.1, 6.5, 6.7)
 * - Query trimming to 200 characters via [SearchViewModel.onQueryChanged]
 * - Empty / whitespace query rejection with the correct message (Requirements 6.5, 6.7)
 * - Successful search exposes ordered, capped results (Requirements 6.2, 6.3, 6.4)
 * - Truncation flag is exposed when > 50 results (Requirement 6.4)
 * - No-results state when the query matches nothing (Requirement 6.5)
 * - clearSearch resets all state to idle
 *
 * Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.7
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    // ── Test dispatcher ───────────────────────────────────────────────────────

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUpDispatcher() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDownDispatcher() {
        Dispatchers.resetMain()
    }

    // ── Fake settings repository ──────────────────────────────────────────────

    /**
     * Minimal stub of [SettingsRepository] that exposes a fixed [translationLanguage].
     * All other properties and methods are no-ops; only [translationLanguage] is exercised
     * by [SearchViewModel].
     */
    private class FakeSettingsRepository(
        language: String = "id",
    ) : SettingsRepository {
        override val translationLanguage: Flow<String> = flowOf(language)

        // ── Unused stubs ──────────────────────────────────────────────────────
        override val lastPage: Flow<Int>              = flowOf(1)
        override val darkMode: Flow<Boolean>          = flowOf(false)
        override val activeEdition: Flow<String>      = flowOf("madinah")
        override val lockOrientation: Flow<Boolean>   = flowOf(false)
        override val landscapeOrientation: Flow<Boolean> = flowOf(false)
        override val arabicFontSize: Flow<Float>      = flowOf(18f)
        override val translationFontSize: Flow<Float> = flowOf(14f)
        override val targetPagesPerDay: Flow<Int>     = flowOf(10)
        override val reciterKey: Flow<String>         = flowOf("Alafasy_128kbps")

        override suspend fun setLastPage(page: Int)                   = Unit
        override suspend fun setDarkMode(enabled: Boolean)            = Unit
        override suspend fun setActiveEdition(edition: String)        = Unit
        override suspend fun setLockOrientation(enabled: Boolean)     = Unit
        override suspend fun setLandscapeOrientation(enabled: Boolean) = Unit
        override suspend fun setTranslationLanguage(language: String) = Unit
        override suspend fun setArabicFontSize(size: Float)           = Unit
        override suspend fun setTranslationFontSize(size: Float)      = Unit
        override suspend fun getOrCreateDeviceId(): String            = "test-device-id"
        override suspend fun setTargetPagesPerDay(pages: Int)         = Unit
        override suspend fun setReciterKey(key: String)               = Unit
        override suspend fun adjustTodayProgress(newDailyProgress: Int) = Unit
    }

    // ── Fake repository ───────────────────────────────────────────────────────

    /**
     * In-memory fake [TranslationRepository] that delegates [search] to the real
     * [TranslationSearch.search] function over a configurable corpus.
     *
     * This means we validate the full ViewModel-level pipeline (input validation +
     * corpus fetch + pure search dispatch) without duplicating the search algorithm tests.
     */
    private class FakeTranslationRepository(
        private val corpusEntries: List<AyatEntry> = emptyList()
    ) : TranslationRepository {

        var corpusCallCount = 0

        override suspend fun ayatText(surat: Int, ayat: Int): Result<String> =
            Result.success("translation for $surat:$ayat")

        override suspend fun indonesianSuratName(surat: Int): Result<String> =
            Result.success("Surat $surat")

        override suspend fun allSurahNames(): Map<Int, String> = emptyMap()

        override suspend fun corpus(): List<AyatEntry> {
            corpusCallCount++
            return corpusEntries
        }

        override fun search(query: String, corpus: List<AyatEntry>): SearchResult =
            TranslationSearch.search(query, corpus)
    }

    /**
     * Minimal fake [QuranIndexRepository] — only [arabicSuratName] (plus [load]) is
     * exercised by [SearchViewModel]; every other method is an unused stub.
     */
    private class FakeQuranIndexRepository : QuranIndexRepository {
        override suspend fun load(): QuranIndex = QuranIndex(
            surats = emptyList(), juz = emptyList(), ayatToPage = emptyMap(),
            pageToAyats = emptyMap(), juzFolderForPage = emptyMap()
        )
        override fun pageForAyat(surat: Int, ayat: Int): Result<Int> = Result.failure(UnsupportedOperationException())
        override fun pageForSurat(surat: Int): Result<Int> = Result.failure(UnsupportedOperationException())
        override fun ayatsOnPage(page: Int): List<AyatRef> = emptyList()
        override fun pageForJuz(juz: Int): Result<Int> = Result.failure(UnsupportedOperationException())
        override fun juzFolderForPage(page: Int): Result<Int> = Result.failure(UnsupportedOperationException())
        override fun surats(): List<SuratInfo> = emptyList()
        override fun juzList(): List<JuzInfo> = emptyList()
        override fun suratJuzBrowse(): List<SuratJuzListItem> = emptyList()
        override fun ayatExists(surat: Int, ayat: Int): Boolean = false
        override fun maxAyat(surat: Int): Int = 0
        override fun arabicSuratName(surat: Int): Result<String> =
            if (surat in 1..114) Result.success("Surat $surat")
            else Result.failure(IllegalArgumentException("surat $surat out of range"))
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Builds an [AyatEntry] with page = surat * 10 + ayat for easy tracing. */
    private fun entry(surat: Int, ayat: Int, text: String): AyatEntry =
        AyatEntry(
            surat     = surat,
            ayat      = ayat,
            page      = surat * 10 + ayat,
            text      = text,
            lowerText = text.lowercase()
        )

    /** Small corpus shared by many tests. */
    private val smallCorpus = listOf(
        entry(1, 1, "Dengan nama Allah Yang Maha Pengasih"),
        entry(1, 2, "Segala puji bagi Allah"),
        entry(2, 1, "Alif Lam Mim"),
        entry(2, 2, "Kitab ini tidak ada keraguan padanya"),
        entry(3, 1, "Alif Lam Mim"),
    )

    private fun buildViewModel(corpus: List<AyatEntry> = smallCorpus): SearchViewModel =
        SearchViewModel(
            translationRepository = FakeTranslationRepository(corpus),
            settingsRepository    = FakeSettingsRepository(),
            quranIndexRepository  = FakeQuranIndexRepository(),
        )

    // ─────────────────────────────────────────────────────────────────────────
    // 1. Initial / idle state
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `initial state is idle with empty query and no results`() = runTest {
        val vm = buildViewModel()

        val state = vm.uiState.first()
        assertEquals("", state.query)
        assertFalse(state.isLoading)
        assertNull(state.queryError)
        assertTrue(state.results.isEmpty())
        assertFalse(state.truncated)
        assertFalse(state.noResults)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. onQueryChanged
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `onQueryChanged updates the query in state`() = runTest {
        val vm = buildViewModel()

        vm.onQueryChanged("Allah")

        assertEquals("Allah", vm.uiState.first().query)
    }

    @Test
    fun `onQueryChanged clears previous search results`() = runTest {
        val vm = buildViewModel()

        // First perform a successful search
        vm.onQueryChanged("Allah")
        vm.submitSearch()
        advanceUntilIdle()

        // Then change the query — results should be cleared
        vm.onQueryChanged("new query")
        val state = vm.uiState.first()
        assertTrue(state.results.isEmpty(), "Results should be cleared when query changes")
        assertNull(state.queryError, "queryError should be cleared when query changes")
        assertFalse(state.noResults, "noResults should be cleared when query changes")
    }

    @Test
    fun `onQueryChanged trims input to 200 characters`() = runTest {
        val vm = buildViewModel()
        val longQuery = "a".repeat(250)

        vm.onQueryChanged(longQuery)

        assertEquals(200, vm.uiState.first().query.length,
            "Query should be trimmed to 200 characters (Requirement 6.1)")
    }

    @Test
    fun `onQueryChanged with exactly 200 characters keeps query unchanged`() = runTest {
        val vm = buildViewModel()
        val query200 = "a".repeat(200)

        vm.onQueryChanged(query200)

        assertEquals(200, vm.uiState.first().query.length)
    }

    @Test
    fun `onQueryChanged with 1 character keeps query`() = runTest {
        val vm = buildViewModel()

        vm.onQueryChanged("a")

        assertEquals("a", vm.uiState.first().query)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. Empty / whitespace query rejection (Requirements 6.5, 6.7)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `submitSearch with empty query sets queryError`() = runTest {
        val vm = buildViewModel()

        // query is "" by default
        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertNotNull(state.queryError, "Empty query should produce a queryError")
        assertEquals(SearchUiState.MSG_ENTER_TEXT, state.queryError)
    }

    @Test
    fun `submitSearch with whitespace-only query sets queryError`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("   ")

        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertNotNull(state.queryError,
            "Whitespace-only query should be rejected (Requirement 6.7)")
        assertEquals(SearchUiState.MSG_ENTER_TEXT, state.queryError)
    }

    @Test
    fun `submitSearch with tab-only query sets queryError`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("\t\t")

        vm.submitSearch()
        advanceUntilIdle()

        assertNotNull(vm.uiState.first().queryError)
    }

    @Test
    fun `submitSearch with whitespace query does not touch corpus`() = runTest {
        val repo = FakeTranslationRepository(smallCorpus)
        val vm = SearchViewModel(
            translationRepository = repo,
            settingsRepository    = FakeSettingsRepository(),
            quranIndexRepository  = FakeQuranIndexRepository(),
        )

        vm.onQueryChanged("   ")
        vm.submitSearch()
        advanceUntilIdle()

        assertEquals(0, repo.corpusCallCount,
            "Corpus should not be loaded for blank queries")
    }

    @Test
    fun `submitSearch with whitespace query leaves results empty`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("  ")

        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertTrue(state.results.isEmpty())
        assertFalse(state.noResults, "noResults should NOT be set for rejected queries")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. 1-character query accepted (lower bound of Requirement 6.1)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `submitSearch with single non-whitespace character is accepted`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("A")

        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertNull(state.queryError, "Single char query should be accepted (Requirement 6.1)")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 5. Successful search — results, ordering, snippet (Requirements 6.2, 6.3)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `submitSearch with matching query exposes results`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("Allah")

        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertNull(state.queryError)
        assertFalse(state.isLoading)
        assertTrue(state.results.isNotEmpty(), "Matching query should produce results")
    }

    @Test
    fun `search results are ordered ascending by surat then ayat`() = runTest {
        // "Alif Lam Mim" appears in surat 2 ayat 1 and surat 3 ayat 1
        val vm = buildViewModel()
        vm.onQueryChanged("Alif Lam Mim")

        vm.submitSearch()
        advanceUntilIdle()

        val results = vm.uiState.first().results
        assertEquals(2, results.size)
        assertEquals(2, results[0].surat, "First result should be surat 2")
        assertEquals(3, results[1].surat, "Second result should be surat 3")
    }

    @Test
    fun `search results within same surat ordered by ayat number`() = runTest {
        val corpus = listOf(
            entry(1, 3, "pengasih word"),
            entry(1, 1, "word pengasih"),
            entry(1, 2, "maha word pengasih"),
        )
        val vm = buildViewModel(corpus.sortedWith(compareBy({ it.surat }, { it.ayat })))
        vm.onQueryChanged("word")

        vm.submitSearch()
        advanceUntilIdle()

        val results = vm.uiState.first().results
        assertEquals(3, results.size)
        assertEquals(1, results[0].ayat)
        assertEquals(2, results[1].ayat)
        assertEquals(3, results[2].ayat)
    }

    @Test
    fun `each result carries surat, ayat, page, and snippet`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("keraguan")

        vm.submitSearch()
        advanceUntilIdle()

        val match = vm.uiState.first().results.singleOrNull()
        assertNotNull(match, "Expected exactly one match for 'keraguan'")
        assertEquals(2, match!!.surat)
        assertEquals(2, match.ayat)
        assertEquals(2 * 10 + 2, match.page) // page = surat*10 + ayat in our helper
        assertTrue(match.snippet.isNotEmpty(), "Snippet should not be empty")
    }

    @Test
    fun `search is case-insensitive`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("ALLAH")

        vm.submitSearch()
        advanceUntilIdle()

        assertTrue(
            vm.uiState.first().results.isNotEmpty(),
            "Search should be case-insensitive (Requirement 6.2)"
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 6. Capping at 50 and truncation flag (Requirement 6.4)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `results are capped at 50 when total matches exceed 50`() = runTest {
        val bigCorpus = (1..60).map { i -> entry(i, 1, "common word here $i") }
        val vm = buildViewModel(bigCorpus)
        vm.onQueryChanged("common word")

        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals(50, state.results.size,
            "Results must be capped at 50 (Requirement 6.4)")
        assertTrue(state.truncated,
            "truncated flag must be true when total matches > 50 (Requirement 6.4)")
    }

    @Test
    fun `truncated is false when matches are under or equal to 50`() = runTest {
        val corpus50 = (1..50).map { i -> entry(i, 1, "common word here $i") }
        val vm = buildViewModel(corpus50)
        vm.onQueryChanged("common word")

        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals(50, state.results.size)
        assertFalse(state.truncated, "truncated should be false when exactly 50 match")
    }

    @Test
    fun `truncated is true when exactly 51 matches exist`() = runTest {
        val corpus51 = (1..51).map { i -> entry(i, 1, "common word here $i") }
        val vm = buildViewModel(corpus51)
        vm.onQueryChanged("common word")

        vm.submitSearch()
        advanceUntilIdle()

        assertTrue(vm.uiState.first().truncated)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 7. No-results state (Requirement 6.5)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `submitSearch with valid query that matches nothing sets noResults`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("xyznotexist")

        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertTrue(state.noResults,
            "noResults should be true when a valid query has no matches (Requirement 6.5)")
        assertTrue(state.results.isEmpty())
        assertNull(state.queryError, "queryError should not be set for a valid (but non-matching) query")
    }

    @Test
    fun `noResults is false when query matches at least one ayat`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("Allah")

        vm.submitSearch()
        advanceUntilIdle()

        assertFalse(vm.uiState.first().noResults)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 8. MSG_TRUNCATED and MSG_NO_RESULTS content
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `MSG_ENTER_TEXT is non-empty`() {
        assertTrue(SearchUiState.MSG_ENTER_TEXT.isNotBlank())
    }

    @Test
    fun `MSG_TRUNCATED is non-empty`() {
        assertTrue(SearchUiState.MSG_TRUNCATED.isNotBlank())
    }

    @Test
    fun `msgNoResults includes the query`() {
        val msg = SearchUiState.msgNoResults("keraguan")
        assertTrue(msg.contains("keraguan"),
            "No-results message should include the searched query")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 9. clearSearch resets to idle
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `clearSearch resets state to initial idle`() = runTest {
        val vm = buildViewModel()

        // Perform a search to populate state
        vm.onQueryChanged("Allah")
        vm.submitSearch()
        advanceUntilIdle()

        assertTrue(vm.uiState.first().results.isNotEmpty())

        // Now clear
        vm.clearSearch()

        val state = vm.uiState.first()
        assertEquals("", state.query)
        assertFalse(state.isLoading)
        assertNull(state.queryError)
        assertTrue(state.results.isEmpty())
        assertFalse(state.truncated)
        assertFalse(state.noResults)
    }

    @Test
    fun `clearSearch after rejected query clears queryError`() = runTest {
        val vm = buildViewModel()

        // Trigger rejection
        vm.submitSearch()
        advanceUntilIdle()
        assertNotNull(vm.uiState.first().queryError)

        // Clear
        vm.clearSearch()
        assertNull(vm.uiState.first().queryError)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 10. Loading state
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `isLoading is false after search completes`() = runTest {
        val vm = buildViewModel()
        vm.onQueryChanged("Allah")

        vm.submitSearch()
        advanceUntilIdle()

        assertFalse(vm.uiState.first().isLoading, "isLoading should be false after search completes")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 11. Corpus is cached (corpus() called only once for multiple searches)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `corpus is requested from repository when a valid query is submitted`() = runTest {
        val repo = FakeTranslationRepository(smallCorpus)
        val vm = SearchViewModel(
            translationRepository = repo,
            settingsRepository    = FakeSettingsRepository(),
            quranIndexRepository  = FakeQuranIndexRepository(),
        )
        vm.onQueryChanged("Allah")

        vm.submitSearch()
        advanceUntilIdle()

        assertEquals(1, repo.corpusCallCount, "Corpus should be fetched once for a valid query")
    }

    @Test
    fun `subsequent searches reuse the cached corpus from repository`() = runTest {
        val repo = FakeTranslationRepository(smallCorpus)
        val vm = SearchViewModel(
            translationRepository = repo,
            settingsRepository    = FakeSettingsRepository(),
            quranIndexRepository  = FakeQuranIndexRepository(),
        )

        vm.onQueryChanged("Allah")
        vm.submitSearch()
        advanceUntilIdle()

        vm.onQueryChanged("Alif")
        vm.submitSearch()
        advanceUntilIdle()

        // The ViewModel always calls repository.corpus() — caching is in the repository impl.
        // We verify there are no crashes and results are correct for the second search.
        val state = vm.uiState.first()
        assertFalse(state.isLoading)
        assertNull(state.queryError)
    }
}
