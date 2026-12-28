package com.quranku.app.data

import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SearchResult
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.ArabicTextRepository
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.TranslationRepository
import com.quranku.app.viewmodel.PageAyatItem
import com.quranku.app.viewmodel.PageTranslationUiState
import com.quranku.app.viewmodel.SingleAyatUiState
import com.quranku.app.viewmodel.TranslationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
 * Unit tests for [TranslationViewModel].
 *
 * Tests the single-ayat view state and per-page view state, including:
 *  - Successful loading of translation text with all required display fields (Requirements 8.1, 8.3)
 *  - "Unavailable" per-ayat state when a translation file is missing (Requirement 8.5)
 *  - Per-page list ordered by surat then ayat with all required fields (Requirement 8.6, 8.7)
 *  - "Open page" action emitting the correct page (Requirement 8.4)
 *  - Per-page list renders partially when some ayat files fail (Requirement 8.5)
 *  - Empty per-page state when page has no ayats in the index
 *  - Error state when the ayat is not found in the index
 *
 * All tests use in-memory fakes — no Android runtime required.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TranslationViewModelTest {

    // ── Fixtures ──────────────────────────────────────────────────────────────

    /**
     * Fake asset tree for translations.
     * Keys: "terjemahan/kemenag/{surat}/{ayat}.txt" or "terjemahan/kemenag/{surat}/name.txt"
     */
    private val fakeAssets = mutableMapOf(
        "terjemahan/kemenag/1/1.txt" to "Dengan nama Allah Yang Maha Pengasih, Maha Penyayang.",
        "terjemahan/kemenag/1/2.txt" to "Segala puji bagi Allah, Tuhan seluruh alam,",
        "terjemahan/kemenag/1/3.txt" to "Yang Maha Pengasih, Maha Penyayang,",
        "terjemahan/kemenag/1/name.txt" to "Pembukaan",
        "terjemahan/kemenag/2/1.txt" to "Alif Lam Mim.",
        "terjemahan/kemenag/2/2.txt" to "Kitab (Al-Qur'an) ini tidak ada keraguan padanya.",
        "terjemahan/kemenag/2/name.txt" to "Sapi Betina"
    )

    /**
     * Minimal QuranIndex covering:
     *  - Surat 1: 3 ayats, all on page 1
     *  - Surat 2: 2 ayats, both on page 2
     *  - Surat 3: no entries (for index-not-found test)
     */
    private val fakeIndex = QuranIndex(
        surats = listOf(
            SuratInfo(1, "Al-Faatiha", "Al-Faatiha", 1),
            SuratInfo(2, "Al-Baqara", "Al-Baqara", 2)
        ),
        juz = listOf(JuzInfo(1, 1)),
        ayatToPage = mapOf(
            AyatRef(1, 1) to 1, AyatRef(1, 2) to 1, AyatRef(1, 3) to 1,
            AyatRef(2, 1) to 2, AyatRef(2, 2) to 2
        ),
        pageToAyats = mapOf(
            1 to listOf(AyatRef(1, 1), AyatRef(1, 2), AyatRef(1, 3)),
            2 to listOf(AyatRef(2, 1), AyatRef(2, 2))
        ),
        juzFolderForPage = mapOf(1 to 1, 2 to 1)
    )

    private val fakeIndexRepo = object : QuranIndexRepository {
        override suspend fun load() = fakeIndex
        override fun pageForAyat(surat: Int, ayat: Int) =
            fakeIndex.ayatToPage[AyatRef(surat, ayat)]
                ?.let { Result.success(it) }
                ?: Result.failure(NoSuchElementException("Ayat $surat:$ayat not found"))
        override fun pageForSurat(surat: Int) =
            fakeIndex.surats.getOrNull(surat - 1)
                ?.let { Result.success(it.firstPage) }
                ?: Result.failure(NoSuchElementException())
        override fun ayatsOnPage(page: Int) = fakeIndex.pageToAyats[page] ?: emptyList()
        override fun pageForJuz(juz: Int) =
            fakeIndex.juz.getOrNull(juz - 1)
                ?.let { Result.success(it.firstPage) }
                ?: Result.failure(NoSuchElementException())
        override fun juzFolderForPage(page: Int) =
            fakeIndex.juzFolderForPage[page]
                ?.let { Result.success(it) }
                ?: Result.failure(NoSuchElementException())
        override fun surats() = fakeIndex.surats
        override fun juzList() = fakeIndex.juz
        override fun suratJuzBrowse(): List<SuratJuzListItem> = emptyList()
        override fun ayatExists(surat: Int, ayat: Int) =
            fakeIndex.ayatToPage.containsKey(AyatRef(surat, ayat))
        override fun maxAyat(surat: Int) =
            fakeIndex.ayatToPage.keys.filter { it.surat == surat }.maxOfOrNull { it.ayat } ?: 0
        override fun arabicSuratName(surat: Int): Result<String> =
            fakeIndex.surats.getOrNull(surat - 1)
                ?.let { Result.success(it.arabicName) }
                ?: Result.failure(NoSuchElementException("No surat $surat"))
    }

    private val fakeTranslationRepo = object : TranslationRepository {
        override suspend fun ayatText(surat: Int, ayat: Int): Result<String> =
            runCatching {
                fakeAssets["terjemahan/kemenag/$surat/$ayat.txt"]
                    ?: throw java.io.FileNotFoundException("No fake asset for $surat:$ayat")
            }

        override suspend fun indonesianSuratName(surat: Int): Result<String> =
            runCatching {
                fakeAssets["terjemahan/kemenag/$surat/name.txt"]
                    ?: throw java.io.FileNotFoundException("No name for surat $surat")
            }

        override suspend fun allSurahNames(): Map<Int, String> = emptyMap()

        override suspend fun corpus(): List<AyatEntry> = emptyList()

        override fun search(query: String, corpus: List<AyatEntry>): SearchResult =
            SearchResult(emptyList(), false)
    }

    /** No Arabic text available in these fixtures — views fall back to null. */
    private val fakeArabicTextRepo = object : ArabicTextRepository {
        override suspend fun arabicText(surat: Int, ayat: Int): String? = null
        override suspend fun load() {}
    }

    private lateinit var viewModel: TranslationViewModel
    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModel = TranslationViewModel(
            translationRepository = fakeTranslationRepo,
            indexRepository = fakeIndexRepo,
            arabicTextRepository = fakeArabicTextRepo
        )
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ── loadSingleAyat – Success ───────────────────────────────────────────────

    @Test
    fun `loadSingleAyat success contains all required display fields (Req 8 3)`() = runTest {
        viewModel.loadSingleAyat(1, 1)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value
        assertTrue(state is SingleAyatUiState.Success, "Expected Success but got $state")
        val success = state as SingleAyatUiState.Success
        // Requirement 8.3: surat number, Indonesian surat name, ayat number, and page
        assertEquals(1, success.surat)
        assertEquals("Pembukaan", success.indonesianSuratName)
        assertEquals(1, success.ayat)
        assertEquals(1, success.page)
    }

    @Test
    fun `loadSingleAyat success contains correct translation text`() = runTest {
        viewModel.loadSingleAyat(1, 1)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value as SingleAyatUiState.Success
        assertEquals(
            "Dengan nama Allah Yang Maha Pengasih, Maha Penyayang.",
            state.translationText
        )
    }

    @Test
    fun `loadSingleAyat resolves page from Ayat_Index (Req 8 4)`() = runTest {
        viewModel.loadSingleAyat(2, 1)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value as SingleAyatUiState.Success
        // Surat 2, ayat 1 is on page 2 per the fake index
        assertEquals(2, state.page)
    }

    @Test
    fun `loadSingleAyat success for second surat has correct Indonesian surat name`() = runTest {
        viewModel.loadSingleAyat(2, 2)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value as SingleAyatUiState.Success
        assertEquals("Sapi Betina", state.indonesianSuratName)
        assertEquals(2, state.surat)
        assertEquals(2, state.ayat)
        assertEquals(2, state.page)
    }

    @Test
    fun `loadSingleAyat sets Loading state before completing`() = runTest {
        viewModel.loadSingleAyat(1, 1)
        // Before advanceUntilIdle the coroutine is enqueued but not complete
        assertEquals(SingleAyatUiState.Loading, viewModel.singleAyatState.value)
        advanceUntilIdle()
        assertTrue(viewModel.singleAyatState.value is SingleAyatUiState.Success)
    }

    // ── loadSingleAyat – Unavailable ──────────────────────────────────────────

    @Test
    fun `loadSingleAyat emits Unavailable when translation file is missing (Req 8 5)`() = runTest {
        // Ayat 1:99 is not in fake assets but is also not in the fake index
        // Use a real ayat that IS in the index but remove its file
        fakeAssets.remove("terjemahan/kemenag/1/2.txt")
        viewModel.loadSingleAyat(1, 2)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value
        assertTrue(state is SingleAyatUiState.Unavailable, "Expected Unavailable but got $state")
        val unavailable = state as SingleAyatUiState.Unavailable
        // Still provides surat/ayat/page so Open page action can remain available
        assertEquals(1, unavailable.surat)
        assertEquals(2, unavailable.ayat)
        assertEquals(1, unavailable.page)
    }

    @Test
    fun `loadSingleAyat Unavailable still carries Indonesian surat name`() = runTest {
        fakeAssets.remove("terjemahan/kemenag/1/3.txt")
        viewModel.loadSingleAyat(1, 3)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value as SingleAyatUiState.Unavailable
        assertEquals("Pembukaan", state.indonesianSuratName)
    }

    // ── loadSingleAyat – Error ────────────────────────────────────────────────

    @Test
    fun `loadSingleAyat emits Error when ayat is not in the index`() = runTest {
        // Surat 1 only has ayats 1-3 in fakeIndex; ayat 99 does not exist
        viewModel.loadSingleAyat(1, 99)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value
        assertTrue(state is SingleAyatUiState.Error, "Expected Error but got $state")
    }

    @Test
    fun `loadSingleAyat emits Error for entirely unknown surat`() = runTest {
        viewModel.loadSingleAyat(3, 1) // surat 3 has no ayats in fakeIndex
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value
        assertTrue(state is SingleAyatUiState.Error, "Expected Error but got $state")
    }

    // ── loadPageTranslation – Success ─────────────────────────────────────────

    @Test
    fun `loadPageTranslation produces items for every ayat on the page (Req 8 6)`() = runTest {
        viewModel.loadPageTranslation(1) // page 1 has ayats 1:1, 1:2, 1:3
        advanceUntilIdle()

        val state = viewModel.pageTranslationState.value
        assertTrue(state is PageTranslationUiState.Success, "Expected Success but got $state")
        val items = (state as PageTranslationUiState.Success).items
        assertEquals(3, items.size)
    }

    @Test
    fun `loadPageTranslation items are ordered surat then ayat (Req 8 6)`() = runTest {
        viewModel.loadPageTranslation(1)
        advanceUntilIdle()

        val items = (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
        for (i in 1 until items.size) {
            val prev = items[i - 1]
            val curr = items[i]
            val prevKey = prev.surat * 10_000 + prev.ayat
            val currKey = curr.surat * 10_000 + curr.ayat
            assertTrue(prevKey < currKey, "Items not sorted at index $i: $prev before $curr")
        }
    }

    @Test
    fun `loadPageTranslation each item contains surat number, Indonesian name, ayat number (Req 8 7)`() =
        runTest {
            viewModel.loadPageTranslation(1)
            advanceUntilIdle()

            val items =
                (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
            for (item in items) {
                assertTrue(item.surat > 0, "surat must be > 0, got ${item.surat}")
                assertTrue(item.indonesianSuratName.isNotBlank(),
                    "Indonesian surat name must be non-blank")
                assertTrue(item.ayat > 0, "ayat must be > 0, got ${item.ayat}")
            }
        }

    @Test
    fun `loadPageTranslation items have the correct Indonesian surat name`() = runTest {
        viewModel.loadPageTranslation(1) // surat 1 → "Pembukaan"
        advanceUntilIdle()

        val items = (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
        assertTrue(items.all { it.indonesianSuratName == "Pembukaan" })
    }

    @Test
    fun `loadPageTranslation items contain the correct translation text when available`() = runTest {
        viewModel.loadPageTranslation(1)
        advanceUntilIdle()

        val items = (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
        // First item should have the translation of surat 1 ayat 1
        val firstItem = items.first { it.surat == 1 && it.ayat == 1 }
        assertNotNull(firstItem.translationText)
        assertEquals(
            "Dengan nama Allah Yang Maha Pengasih, Maha Penyayang.",
            firstItem.translationText
        )
    }

    // ── loadPageTranslation – Partial unavailable (Req 8.5) ──────────────────

    @Test
    fun `loadPageTranslation renders unavailable per ayat when file is missing keeping others (Req 8 5)`() =
        runTest {
            // Remove translation for surat 1 ayat 2 — the other two should still render
            fakeAssets.remove("terjemahan/kemenag/1/2.txt")
            viewModel.loadPageTranslation(1)
            advanceUntilIdle()

            val items =
                (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
            // Still 3 items — only the file-missing one is null
            assertEquals(3, items.size)

            val missingItem = items.first { it.surat == 1 && it.ayat == 2 }
            assertNull(missingItem.translationText,
                "translationText should be null for the missing file ayat")

            // The other two items should still have translation text
            val presentItems = items.filter { it.ayat != 2 }
            assertTrue(presentItems.all { it.translationText != null },
                "Other ayats should have translation text")
        }

    @Test
    fun `loadPageTranslation renders partial list correctly when all files are missing`() = runTest {
        // Remove all translation files for page 1 ayats
        fakeAssets.remove("terjemahan/kemenag/1/1.txt")
        fakeAssets.remove("terjemahan/kemenag/1/2.txt")
        fakeAssets.remove("terjemahan/kemenag/1/3.txt")
        viewModel.loadPageTranslation(1)
        advanceUntilIdle()

        val state = viewModel.pageTranslationState.value
        // Still Success — 3 items with null translationText each
        assertTrue(state is PageTranslationUiState.Success, "Expected Success but got $state")
        val items = (state as PageTranslationUiState.Success).items
        assertEquals(3, items.size)
        assertTrue(items.all { it.translationText == null },
            "All translationText values should be null")
    }

    // ── loadPageTranslation – Loading state ───────────────────────────────────

    @Test
    fun `loadPageTranslation sets Loading state before completing`() = runTest {
        viewModel.loadPageTranslation(1)
        assertEquals(PageTranslationUiState.Loading, viewModel.pageTranslationState.value)
        advanceUntilIdle()
        assertTrue(viewModel.pageTranslationState.value is PageTranslationUiState.Success)
    }

    // ── loadPageTranslation – Empty ───────────────────────────────────────────

    @Test
    fun `loadPageTranslation emits Empty when page has no ayats in index`() = runTest {
        viewModel.loadPageTranslation(99) // page 99 has no ayats in fakeIndex
        advanceUntilIdle()

        val state = viewModel.pageTranslationState.value
        assertTrue(state is PageTranslationUiState.Empty, "Expected Empty but got $state")
        val empty = state as PageTranslationUiState.Empty
        assertEquals(99, empty.page)
    }

    // ── openCurrentAyatPage (Req 8.4) ─────────────────────────────────────────

    @Test
    fun `openCurrentAyatPage emits correct page after successful load (Req 8 4)`() = runTest {
        viewModel.loadSingleAyat(2, 1) // surat 2 ayat 1 → page 2
        advanceUntilIdle()

        assertNull(viewModel.openPage.value, "No page should be emitted before action")
        viewModel.openCurrentAyatPage()
        assertEquals(2, viewModel.openPage.value)
    }

    @Test
    fun `openCurrentAyatPage emits page even when translation is unavailable (Req 8 4)`() =
        runTest {
            fakeAssets.remove("terjemahan/kemenag/1/1.txt")
            viewModel.loadSingleAyat(1, 1) // ayat exists in index, file missing → Unavailable
            advanceUntilIdle()

            assertTrue(viewModel.singleAyatState.value is SingleAyatUiState.Unavailable)
            viewModel.openCurrentAyatPage()
            assertEquals(1, viewModel.openPage.value)
        }

    @Test
    fun `openCurrentAyatPage is no-op when state is Loading`() = runTest {
        // Initial state is Loading — openPage should remain null
        viewModel.openCurrentAyatPage()
        assertNull(viewModel.openPage.value)
    }

    @Test
    fun `openCurrentAyatPage is no-op when state is Error`() = runTest {
        viewModel.loadSingleAyat(1, 99) // will produce Error
        advanceUntilIdle()

        assertTrue(viewModel.singleAyatState.value is SingleAyatUiState.Error)
        viewModel.openCurrentAyatPage()
        assertNull(viewModel.openPage.value)
    }

    // ── onOpenPageHandled ─────────────────────────────────────────────────────

    @Test
    fun `onOpenPageHandled resets openPage to null`() = runTest {
        viewModel.loadSingleAyat(1, 1)
        advanceUntilIdle()
        viewModel.openCurrentAyatPage()
        assertNotNull(viewModel.openPage.value)

        viewModel.onOpenPageHandled()
        assertNull(viewModel.openPage.value)
    }

    // ── Multiple sequential loads ──────────────────────────────────────────────

    @Test
    fun `loadSingleAyat replaces previous state on re-load`() = runTest {
        viewModel.loadSingleAyat(1, 1)
        advanceUntilIdle()
        val firstState = viewModel.singleAyatState.value as SingleAyatUiState.Success
        assertEquals(1, firstState.ayat)

        viewModel.loadSingleAyat(1, 2)
        advanceUntilIdle()
        val secondState = viewModel.singleAyatState.value as SingleAyatUiState.Success
        assertEquals(2, secondState.ayat)
    }

    @Test
    fun `loadPageTranslation replaces previous state on re-load`() = runTest {
        viewModel.loadPageTranslation(1)
        advanceUntilIdle()
        val firstItems =
            (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
        assertEquals(3, firstItems.size) // page 1 has 3 ayats

        viewModel.loadPageTranslation(2)
        advanceUntilIdle()
        val secondItems =
            (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
        assertEquals(2, secondItems.size) // page 2 has 2 ayats
    }

    // ── Surat name fallback ───────────────────────────────────────────────────

    @Test
    fun `loadSingleAyat uses fallback name when surat name file is missing`() = runTest {
        fakeAssets.remove("terjemahan/kemenag/1/name.txt")
        viewModel.loadSingleAyat(1, 1)
        advanceUntilIdle()

        val state = viewModel.singleAyatState.value as SingleAyatUiState.Success
        // Fallback is "Surat 1" when name.txt is missing
        assertTrue(
            state.indonesianSuratName.contains("1"),
            "Fallback surat name should contain the surat number"
        )
    }

    @Test
    fun `loadPageTranslation uses fallback name for each ayat when surat name file is missing`() =
        runTest {
            fakeAssets.remove("terjemahan/kemenag/1/name.txt")
            viewModel.loadPageTranslation(1)
            advanceUntilIdle()

            val items =
                (viewModel.pageTranslationState.value as PageTranslationUiState.Success).items
            assertTrue(items.all { it.indonesianSuratName.contains("1") },
                "All items should carry the fallback surat name containing '1'")
        }
}
