package com.quranku.app.viewmodel

import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SearchResult
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for [NavigationViewModel].
 *
 * Uses a [FakeQuranIndexRepository] backed by a compact 4-surat / 3-juz fixture to keep
 * tests hermetic and fast (no Android runtime, no asset I/O).
 *
 * Requirements tested: 4.1, 4.2, 4.3, 4.4, 4.5, 4.6, 4.7, 5.1, 5.2, 5.3, 5.4, 5.5
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NavigationViewModelTest {

    // ── Fake repository ───────────────────────────────────────────────────────

    /**
     * Minimal in-memory implementation of [QuranIndexRepository] for testing.
     *
     * Fixture (matches the compact fixture used in QuranIndexRepositoryTest):
     *   Surat 1 (Al-Faatiha):  7 ayats, starts page 1  → juz 1
     *   Surat 2 (Al-Baqara):  10 ayats, starts page 2  → juz 1
     *   Surat 3 (Aal-Imran):  10 ayats, starts page 51 → juz 2
     *   Surat 4 (An-Nisaa):    5 ayats, starts page 77 → juz 3
     *
     *   Juz 1 → page 1, Juz 2 → page 42, Juz 3 → page 72
     */
    private class FakeQuranIndexRepository : QuranIndexRepository {

        private val suratList = listOf(
            SuratInfo(number = 1, transliteratedName = "Al-Faatiha", arabicName = "Al-Faatiha", firstPage = 1),
            SuratInfo(number = 2, transliteratedName = "Al-Baqara", arabicName = "Al-Baqara", firstPage = 2),
            SuratInfo(number = 3, transliteratedName = "Aal-Imran", arabicName = "Aal-Imran", firstPage = 51),
            SuratInfo(number = 4, transliteratedName = "An-Nisaa", arabicName = "An-Nisaa", firstPage = 77)
        )

        private val juzInfoList = listOf(
            JuzInfo(number = 1, firstPage = 1),
            JuzInfo(number = 2, firstPage = 42),
            JuzInfo(number = 3, firstPage = 72)
        )

        // Ayat index: surat1 ayats 1-7 on page 1; surat2 ayats 1-10 on pages 2-3;
        //             surat3 ayats 1-10 on pages 51-52; surat4 ayats 1-5 on page 77
        private val ayatToPageMap: Map<AyatRef, Int> = buildMap {
            for (a in 1..7)  put(AyatRef(1, a), 1)
            for (a in 1..5)  put(AyatRef(2, a), 2)
            for (a in 6..10) put(AyatRef(2, a), 3)
            for (a in 1..5)  put(AyatRef(3, a), 51)
            for (a in 6..10) put(AyatRef(3, a), 52)
            for (a in 1..5)  put(AyatRef(4, a), 77)
        }

        private val cachedIndex = QuranIndex(
            surats = suratList,
            juz = juzInfoList,
            ayatToPage = ayatToPageMap,
            pageToAyats = emptyMap(),   // not needed for NavigationViewModel tests
            juzFolderForPage = emptyMap()
        )

        override suspend fun load(): QuranIndex = cachedIndex

        override fun pageForAyat(surat: Int, ayat: Int): Result<Int> {
            if (surat < 1 || surat > suratList.size) {
                return Result.failure(IllegalArgumentException("surat $surat out of range"))
            }
            return ayatToPageMap[AyatRef(surat, ayat)]
                ?.let { Result.success(it) }
                ?: Result.failure(NoSuchElementException("ayat $ayat not found in surat $surat"))
        }

        override fun pageForSurat(surat: Int): Result<Int> {
            val info = suratList.getOrNull(surat - 1)
                ?: return Result.failure(IllegalArgumentException("surat $surat out of range"))
            return Result.success(info.firstPage)
        }

        override fun ayatsOnPage(page: Int): List<AyatRef> =
            ayatToPageMap.entries.filter { it.value == page }
                .map { it.key }
                .sortedWith(compareBy({ it.surat }, { it.ayat }))

        override fun pageForJuz(juz: Int): Result<Int> {
            val info = juzInfoList.getOrNull(juz - 1)
                ?: return Result.failure(IllegalArgumentException("juz $juz out of range"))
            return Result.success(info.firstPage)
        }

        override fun juzFolderForPage(page: Int): Result<Int> =
            Result.failure(UnsupportedOperationException("not needed in this test"))

        override fun surats(): List<SuratInfo> = suratList

        override fun juzList(): List<JuzInfo> = juzInfoList

        override fun suratJuzBrowse(): List<SuratJuzListItem> {
            // Build the simplified interleaved list for the fixture
            val items = mutableListOf<SuratJuzListItem>()
            // Juz 1 (page 1): surats 1 (page 1) and 2 (page 2) → both < juz-2 boundary (42)
            items += SuratJuzListItem.JuzHeader(juzNumber = 1, firstPage = 1)
            items += SuratJuzListItem.SuratRow(number = 1, name = "Al-Faatiha", startPage = 1)
            items += SuratJuzListItem.SuratRow(number = 2, name = "Al-Baqara",  startPage = 2)
            // Juz 2 (page 42): surat 3 (page 51) → 42 ≤ 51 < 72
            items += SuratJuzListItem.JuzHeader(juzNumber = 2, firstPage = 42)
            items += SuratJuzListItem.SuratRow(number = 3, name = "Aal-Imran",  startPage = 51)
            // Juz 3 (page 72): surat 4 (page 77)
            items += SuratJuzListItem.JuzHeader(juzNumber = 3, firstPage = 72)
            items += SuratJuzListItem.SuratRow(number = 4, name = "An-Nisaa",   startPage = 77)
            return items
        }

        override fun ayatExists(surat: Int, ayat: Int): Boolean =
            ayatToPageMap.containsKey(AyatRef(surat, ayat))

        override fun maxAyat(surat: Int): Int =
            ayatToPageMap.keys.filter { it.surat == surat }.maxOfOrNull { it.ayat } ?: 0

        override fun arabicSuratName(surat: Int): Result<String> =
            suratList.getOrNull(surat - 1)
                ?.let { Result.success(it.arabicName) }
                ?: Result.failure(NoSuchElementException("No surat $surat"))
    }

    // ── Fake TranslationRepository ────────────────────────────────────────────

    private class FakeTranslationRepository : TranslationRepository {
        override suspend fun ayatText(surat: Int, ayat: Int): Result<String> =
            Result.success("fake")
        override suspend fun indonesianSuratName(surat: Int): Result<String> =
            Result.success("Surat $surat")
        override suspend fun allSurahNames(): Map<Int, String> = mapOf(
            1 to "Al-Fatihah",
            2 to "Al-Baqarah",
            3 to "Ali 'Imran",
            4 to "An-Nisa'"
        )
        override suspend fun corpus(): List<AyatEntry> = emptyList()
        override fun search(query: String, corpus: List<AyatEntry>): SearchResult =
            SearchResult(matches = emptyList(), truncated = false)
    }

    // ── Test setup ────────────────────────────────────────────────────────────

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repo: FakeQuranIndexRepository
    private lateinit var viewModel: NavigationViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repo = FakeQuranIndexRepository()
        viewModel = NavigationViewModel(repo, FakeTranslationRepository())
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ── Browse list loading ───────────────────────────────────────────────────

    @Test
    fun `browse list is populated after init`() = runTest {
        advanceUntilIdle()
        val items = viewModel.uiState.value.browseUiState.items
        assertNotNull(items)
        assertTrue(items.isNotEmpty(), "browse list should not be empty after load")
        // 3 juz headers + 4 surat rows in fixture
        assertEquals(7, items.size)
    }

    @Test
    fun `browse list starts with JuzHeader for juz 1`() = runTest {
        advanceUntilIdle()
        val first = viewModel.uiState.value.browseUiState.items.first()
        assertTrue(first is SuratJuzListItem.JuzHeader)
        assertEquals(1, (first as SuratJuzListItem.JuzHeader).juzNumber)
    }

    @Test
    fun `browse list has juz headers in ascending order`() = runTest {
        advanceUntilIdle()
        val headers = viewModel.uiState.value.browseUiState.items
            .filterIsInstance<SuratJuzListItem.JuzHeader>()
        assertEquals(listOf(1, 2, 3), headers.map { it.juzNumber })
    }

    @Test
    fun `browse list has surat rows in ascending order`() = runTest {
        advanceUntilIdle()
        val rows = viewModel.uiState.value.browseUiState.items
            .filterIsInstance<SuratJuzListItem.SuratRow>()
        assertEquals(listOf(1, 2, 3, 4), rows.map { it.number })
    }

    @Test
    fun `browse list JuzHeader firstPage matches juz data`() = runTest {
        advanceUntilIdle()
        val headers = viewModel.uiState.value.browseUiState.items
            .filterIsInstance<SuratJuzListItem.JuzHeader>()
        assertEquals(1, headers[0].firstPage)   // juz 1
        assertEquals(42, headers[1].firstPage)  // juz 2
        assertEquals(72, headers[2].firstPage)  // juz 3
    }

    @Test
    fun `browse list SuratRow startPage matches surat first page`() = runTest {
        advanceUntilIdle()
        val rows = viewModel.uiState.value.browseUiState.items
            .filterIsInstance<SuratJuzListItem.SuratRow>()
        assertEquals(1,  rows[0].startPage)   // surat 1
        assertEquals(2,  rows[1].startPage)   // surat 2
        assertEquals(51, rows[2].startPage)   // surat 3
        assertEquals(77, rows[3].startPage)   // surat 4
    }

    // ── Surat selection — valid ───────────────────────────────────────────────

    @Test
    fun `selecting valid surat 1 navigates to page 1`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(1)
        assertEquals(1, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.navigationError)
    }

    @Test
    fun `selecting valid surat 2 navigates to page 2`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(2)
        assertEquals(2, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.navigationError)
    }

    @Test
    fun `selecting valid surat 3 navigates to page 51`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(3)
        assertEquals(51, viewModel.uiState.value.navigateToPage)
    }

    @Test
    fun `selecting valid surat 4 navigates to page 77`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(4)
        assertEquals(77, viewModel.uiState.value.navigateToPage)
    }

    // ── Surat selection — invalid (Requirement 4.6) ───────────────────────────

    @Test
    fun `selecting surat 0 is rejected with error message`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(0)
        assertNull(viewModel.uiState.value.navigateToPage,
            "navigateToPage should remain null on rejection")
        assertNotNull(viewModel.uiState.value.navigationError)
        val msg = viewModel.uiState.value.navigationError!!.message
        assertTrue(msg.contains("1") && msg.contains("114"),
            "error should mention valid range 1..114 but was: $msg")
    }

    @Test
    fun `selecting surat 115 is rejected with error message`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(115)
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.navigationError)
        val msg = viewModel.uiState.value.navigationError!!.message
        assertTrue(msg.contains("1") && msg.contains("114"),
            "error should mention valid range 1..114 but was: $msg")
    }

    @Test
    fun `selecting surat negative number is rejected`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(-5)
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.navigationError)
    }

    // ── Juz selection — valid ─────────────────────────────────────────────────

    @Test
    fun `selecting juz 1 navigates to page 1`() = runTest {
        advanceUntilIdle()
        viewModel.onJuzSelected(1)
        assertEquals(1, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.navigationError)
    }

    @Test
    fun `selecting juz 2 navigates to page 42`() = runTest {
        advanceUntilIdle()
        viewModel.onJuzSelected(2)
        assertEquals(42, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.navigationError)
    }

    @Test
    fun `selecting juz 3 navigates to page 72`() = runTest {
        advanceUntilIdle()
        viewModel.onJuzSelected(3)
        assertEquals(72, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.navigationError)
    }

    // ── Juz selection — invalid (Requirement 4.7) ────────────────────────────

    @Test
    fun `selecting juz 0 is rejected with error message`() = runTest {
        advanceUntilIdle()
        viewModel.onJuzSelected(0)
        assertNull(viewModel.uiState.value.navigateToPage,
            "navigateToPage should remain null on rejection")
        assertNotNull(viewModel.uiState.value.navigationError)
        val msg = viewModel.uiState.value.navigationError!!.message
        assertTrue(msg.contains("1") && msg.contains("30"),
            "error should mention valid range 1..30 but was: $msg")
    }

    @Test
    fun `selecting juz 31 is rejected with error message`() = runTest {
        advanceUntilIdle()
        viewModel.onJuzSelected(31)
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.navigationError)
        val msg = viewModel.uiState.value.navigationError!!.message
        assertTrue(msg.contains("1") && msg.contains("30"),
            "error should mention valid range 1..30 but was: $msg")
    }

    @Test
    fun `selecting juz negative number is rejected`() = runTest {
        advanceUntilIdle()
        viewModel.onJuzSelected(-1)
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.navigationError)
    }

    // ── Go-to: valid surat + ayat (Requirement 5.2) ───────────────────────────

    @Test
    fun `go-to surat 1 ayat 1 navigates to page 1`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("1", "1")
        assertEquals(1, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.goToSuratError)
        assertNull(viewModel.uiState.value.goToAyatError)
        assertNull(viewModel.uiState.value.goToGeneralError)
    }

    @Test
    fun `go-to surat 2 ayat 6 navigates to page 3`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("2", "6")
        assertEquals(3, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.goToSuratError)
        assertNull(viewModel.uiState.value.goToAyatError)
    }

    @Test
    fun `go-to surat 3 ayat 1 navigates to page 51`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("3", "1")
        assertEquals(51, viewModel.uiState.value.navigateToPage)
    }

    @Test
    fun `go-to surat 4 ayat 5 navigates to page 77`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("4", "5")
        assertEquals(77, viewModel.uiState.value.navigateToPage)
    }

    @Test
    fun `go-to trims whitespace from input`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("  1  ", "  7  ")
        assertEquals(1, viewModel.uiState.value.navigateToPage)
        assertNull(viewModel.uiState.value.goToGeneralError)
    }

    // ── Go-to: empty / non-whole-number (Requirement 5.5) ────────────────────

    @Test
    fun `go-to empty surat field produces general error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("", "1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToGeneralError)
        val msg = viewModel.uiState.value.goToGeneralError!!
        assertTrue(msg.contains("whole"), "should ask for whole number but was: $msg")
    }

    @Test
    fun `go-to empty ayat field produces general error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("1", "")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToGeneralError)
    }

    @Test
    fun `go-to non-numeric surat produces general error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("abc", "1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToGeneralError)
    }

    @Test
    fun `go-to non-numeric ayat produces general error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("1", "xyz")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToGeneralError)
    }

    @Test
    fun `go-to decimal surat produces general error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("1.5", "1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToGeneralError)
    }

    @Test
    fun `go-to whitespace-only surat produces general error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("   ", "1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToGeneralError)
    }

    // ── Go-to: surat out of range (Requirement 5.3) ───────────────────────────

    @Test
    fun `go-to surat 0 produces surat-specific error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("0", "1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToSuratError)
        assertNull(viewModel.uiState.value.goToGeneralError)
        val msg = viewModel.uiState.value.goToSuratError!!
        assertTrue(msg.contains("1") && msg.contains("114"),
            "should mention valid range 1..114 but was: $msg")
    }

    @Test
    fun `go-to surat 115 produces surat-specific error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("115", "1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToSuratError)
        val msg = viewModel.uiState.value.goToSuratError!!
        assertTrue(msg.contains("1") && msg.contains("114"),
            "should mention valid range 1..114 but was: $msg")
    }

    @Test
    fun `go-to surat out of range keeps navigateToPage null`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("999", "1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToSuratError)
    }

    // ── Go-to: ayat out of range or not existing (Requirement 5.4) ───────────

    @Test
    fun `go-to ayat 0 produces ayat-specific error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("1", "0")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToAyatError)
        assertNull(viewModel.uiState.value.goToSuratError)
        assertNull(viewModel.uiState.value.goToGeneralError)
    }

    @Test
    fun `go-to ayat that does not exist in surat produces ayat-specific error`() = runTest {
        advanceUntilIdle()
        // surat 1 only has 7 ayats; ayat 8 does not exist
        viewModel.onGoToSubmitted("1", "8")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToAyatError)
        val msg = viewModel.uiState.value.goToAyatError!!
        assertTrue(msg.contains("8") || msg.contains("surat") || msg.contains("1"),
            "error should reference the invalid ayat or surat but was: $msg")
    }

    @Test
    fun `go-to ayat negative number produces ayat-specific error`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("1", "-1")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToAyatError)
    }

    @Test
    fun `go-to valid surat but non-existent ayat keeps navigateToPage null`() = runTest {
        advanceUntilIdle()
        // surat 2 has ayats 1-10; ayat 11 does not exist
        viewModel.onGoToSubmitted("2", "11")
        assertNull(viewModel.uiState.value.navigateToPage)
        assertNotNull(viewModel.uiState.value.goToAyatError)
    }

    // ── State consumption helpers ─────────────────────────────────────────────

    @Test
    fun `consumeNavigation clears navigateToPage`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(1)
        assertNotNull(viewModel.uiState.value.navigateToPage)
        viewModel.consumeNavigation()
        assertNull(viewModel.uiState.value.navigateToPage)
    }

    @Test
    fun `clearError clears navigationError`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(0)   // produces error
        assertNotNull(viewModel.uiState.value.navigationError)
        viewModel.clearError()
        assertNull(viewModel.uiState.value.navigationError)
    }

    @Test
    fun `clearGoToErrors clears all go-to error fields`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("0", "0")   // will produce errors
        viewModel.clearGoToErrors()
        assertNull(viewModel.uiState.value.goToSuratError)
        assertNull(viewModel.uiState.value.goToAyatError)
        assertNull(viewModel.uiState.value.goToGeneralError)
    }

    @Test
    fun `valid surat selection clears previous navigation error`() = runTest {
        advanceUntilIdle()
        viewModel.onSuratSelected(999)       // set error
        assertNotNull(viewModel.uiState.value.navigationError)
        viewModel.onSuratSelected(1)         // valid — should clear error
        assertNull(viewModel.uiState.value.navigationError)
        assertEquals(1, viewModel.uiState.value.navigateToPage)
    }

    @Test
    fun `valid go-to clears previous go-to errors`() = runTest {
        advanceUntilIdle()
        viewModel.onGoToSubmitted("0", "1")   // surat out of range → goToSuratError
        assertNotNull(viewModel.uiState.value.goToSuratError)
        viewModel.onGoToSubmitted("1", "1")   // valid → errors should be cleared
        assertNull(viewModel.uiState.value.goToSuratError)
        assertNull(viewModel.uiState.value.goToAyatError)
        assertNull(viewModel.uiState.value.goToGeneralError)
        assertEquals(1, viewModel.uiState.value.navigateToPage)
    }
}
