package com.quranku.app.data

import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.QuranIndexRepository
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for [TranslationRepositoryImpl].
 *
 * Avoids Android dependencies by:
 * 1. Supplying an in-memory [assetReader] that simulates the asset tree.
 * 2. Using a [FakeQuranIndexRepository] backed by a fixed [QuranIndex].
 *
 * Test fixture uses surat 1 (7 ayats, page 1) and surat 2 (3 ayats, pages 2-3).
 */
class TranslationRepositoryImplTest {

    // ── Fixture ───────────────────────────────────────────────────────────────

    /**
     * In-memory asset tree. Keys are relative asset paths (no leading slash).
     */
    private val fakeAssets = mutableMapOf(
        "terjemahan/kemenag/1/1.txt" to "Dengan nama Allah Yang Maha Pengasih, Maha Penyayang.",
        "terjemahan/kemenag/1/2.txt" to "Segala puji bagi Allah, Tuhan seluruh alam,",
        "terjemahan/kemenag/1/3.txt" to "Yang Maha Pengasih, Maha Penyayang,",
        "terjemahan/kemenag/1/4.txt" to "Pemilik hari pembalasan.",
        "terjemahan/kemenag/1/5.txt" to "Hanya kepada Engkaulah kami menyembah.",
        "terjemahan/kemenag/1/6.txt" to "Tunjukilah kami jalan yang lurus,",
        "terjemahan/kemenag/1/7.txt" to "yaitu jalan orang-orang yang telah Engkau beri nikmat.",
        "terjemahan/kemenag/1/name.txt" to "Pembukaan",
        "terjemahan/kemenag/2/1.txt" to "Alif Lam Mim.",
        "terjemahan/kemenag/2/2.txt" to "Kitab (Al-Qur'an) ini tidak ada keraguan padanya.",
        "terjemahan/kemenag/2/3.txt" to "yaitu mereka yang beriman kepada yang gaib.",
        "terjemahan/kemenag/2/name.txt" to "Sapi Betina"
    )

    private fun assetReader(path: String): String =
        fakeAssets[path] ?: throw java.io.FileNotFoundException("No fake asset at $path")

    // Fixed QuranIndex covering surat 1 (7 ayats, page 1) and surat 2 (3 ayats, pages 2..3)
    private val fakeIndex = QuranIndex(
        surats = listOf(
            SuratInfo(1, "Al-Faatiha", "Al-Faatiha", 1),
            SuratInfo(2, "Al-Baqara", "Al-Baqara", 2)
        ),
        juz = listOf(JuzInfo(1, 1)),
        ayatToPage = mapOf(
            AyatRef(1, 1) to 1, AyatRef(1, 2) to 1, AyatRef(1, 3) to 1,
            AyatRef(1, 4) to 1, AyatRef(1, 5) to 1, AyatRef(1, 6) to 1,
            AyatRef(1, 7) to 1,
            AyatRef(2, 1) to 2, AyatRef(2, 2) to 2, AyatRef(2, 3) to 3
        ),
        pageToAyats = mapOf(
            1 to listOf(
                AyatRef(1, 1), AyatRef(1, 2), AyatRef(1, 3),
                AyatRef(1, 4), AyatRef(1, 5), AyatRef(1, 6), AyatRef(1, 7)
            ),
            2 to listOf(AyatRef(2, 1), AyatRef(2, 2)),
            3 to listOf(AyatRef(2, 3))
        ),
        juzFolderForPage = (1..10).associateWith { 1 }
    )

    /** Minimal fake repository that returns [fakeIndex] from [load]. */
    private val fakeIndexRepo = object : QuranIndexRepository {
        override suspend fun load() = fakeIndex
        override fun pageForAyat(surat: Int, ayat: Int) =
            fakeIndex.ayatToPage[AyatRef(surat, ayat)]?.let { Result.success(it) }
                ?: Result.failure(NoSuchElementException())
        override fun pageForSurat(surat: Int) =
            fakeIndex.surats.getOrNull(surat - 1)?.let { Result.success(it.firstPage) }
                ?: Result.failure(NoSuchElementException())
        override fun ayatsOnPage(page: Int) = fakeIndex.pageToAyats[page] ?: emptyList()
        override fun pageForJuz(juz: Int) =
            fakeIndex.juz.getOrNull(juz - 1)?.let { Result.success(it.firstPage) }
                ?: Result.failure(NoSuchElementException())
        override fun juzFolderForPage(page: Int) =
            fakeIndex.juzFolderForPage[page]?.let { Result.success(it) }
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

    private lateinit var repo: TranslationRepositoryImpl

    @BeforeEach
    fun setUp() {
        repo = TranslationRepositoryImpl(
            assetReader = ::assetReader,
            indexRepository = fakeIndexRepo
        )
    }

    // ── ayatText ──────────────────────────────────────────────────────────────

    @Test
    fun `ayatText returns success with trimmed text for existing file`() = runTest {
        val result = repo.ayatText(1, 1)
        assertTrue(result.isSuccess)
        assertEquals(
            "Dengan nama Allah Yang Maha Pengasih, Maha Penyayang.",
            result.getOrNull()
        )
    }

    @Test
    fun `ayatText returns success for last ayat of surat 1`() = runTest {
        val result = repo.ayatText(1, 7)
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()!!.isNotEmpty())
    }

    @Test
    fun `ayatText returns failure when file is missing`() = runTest {
        val result = repo.ayatText(1, 99) // ayat 99 of surat 1 doesn't exist in fake assets
        assertTrue(result.isFailure)
    }

    @Test
    fun `ayatText returns failure for out-of-range surat`() = runTest {
        val result = repo.ayatText(999, 1)
        assertTrue(result.isFailure)
    }

    // ── indonesianSuratName ───────────────────────────────────────────────────

    @Test
    fun `indonesianSuratName returns success with name for surat 1`() = runTest {
        val result = repo.indonesianSuratName(1)
        assertTrue(result.isSuccess)
        assertEquals("Pembukaan", result.getOrNull())
    }

    @Test
    fun `indonesianSuratName returns success for surat 2`() = runTest {
        val result = repo.indonesianSuratName(2)
        assertTrue(result.isSuccess)
        assertEquals("Sapi Betina", result.getOrNull())
    }

    @Test
    fun `indonesianSuratName returns failure when name file is missing`() = runTest {
        val result = repo.indonesianSuratName(999)
        assertTrue(result.isFailure)
    }

    // ── corpus ────────────────────────────────────────────────────────────────

    @Test
    fun `corpus returns all ayats present in fake asset tree`() = runTest {
        val corpus = repo.corpus()
        // 7 ayats for surat 1, 3 for surat 2 — all present in fakeAssets
        assertEquals(10, corpus.size)
    }

    @Test
    fun `corpus entries are ordered ascending by surat then ayat`() = runTest {
        val corpus = repo.corpus()
        for (i in 1 until corpus.size) {
            val prev = corpus[i - 1]
            val curr = corpus[i]
            val prevKey = prev.surat * 10_000 + prev.ayat
            val currKey = curr.surat * 10_000 + curr.ayat
            assertTrue(prevKey < currKey, "Corpus not sorted at index $i: $prev before $curr")
        }
    }

    @Test
    fun `corpus entries carry the correct page from the index`() = runTest {
        val corpus = repo.corpus()
        val byRef = corpus.associateBy { it.surat to it.ayat }
        // Surat 1 ayats should all be on page 1
        for (ayat in 1..7) {
            assertEquals(1, byRef[1 to ayat]?.page, "Surat 1 ayat $ayat should be page 1")
        }
        // Surat 2 ayat 1 and 2 on page 2, ayat 3 on page 3
        assertEquals(2, byRef[2 to 1]?.page)
        assertEquals(2, byRef[2 to 2]?.page)
        assertEquals(3, byRef[2 to 3]?.page)
    }

    @Test
    fun `corpus silently omits ayats whose translation file is missing`() = runTest {
        // Remove one translation file from the fake asset tree
        fakeAssets.remove("terjemahan/kemenag/1/3.txt")
        val freshRepo = TranslationRepositoryImpl(::assetReader, fakeIndexRepo)
        val corpus = freshRepo.corpus()
        // 9 instead of 10 — ayat 3 of surat 1 is gone
        assertEquals(9, corpus.size)
        assertFalse(corpus.any { it.surat == 1 && it.ayat == 3 })
    }

    @Test
    fun `corpus is cached — second call returns same list instance`() = runTest {
        val first = repo.corpus()
        val second = repo.corpus()
        assertTrue(first === second)
    }

    @Test
    fun `corpus entries have non-empty text`() = runTest {
        val corpus = repo.corpus()
        assertTrue(corpus.all { it.text.isNotEmpty() })
    }

    @Test
    fun `corpus entries have precomputed lowerText matching text lowercased`() = runTest {
        val corpus = repo.corpus()
        assertTrue(corpus.all { it.lowerText == it.text.lowercase() })
    }

    // ── search ────────────────────────────────────────────────────────────────

    // Use a standalone corpus for pure search tests (no I/O needed)

    private val searchCorpus: List<AyatEntry> by lazy {
        listOf(
            AyatEntry(1, 1, 1, "Dengan nama Allah Yang Maha Pengasih", "dengan nama allah yang maha pengasih"),
            AyatEntry(1, 2, 1, "Segala puji bagi Allah Tuhan semesta alam", "segala puji bagi allah tuhan semesta alam"),
            AyatEntry(1, 3, 1, "Yang Maha Pengasih lagi Maha Penyayang", "yang maha pengasih lagi maha penyayang"),
            AyatEntry(2, 1, 2, "Alif Lam Mim", "alif lam mim"),
            AyatEntry(2, 2, 2, "Kitab ini tidak ada keraguan padanya", "kitab ini tidak ada keraguan padanya"),
            AyatEntry(2, 3, 3, "Petunjuk bagi mereka yang bertakwa", "petunjuk bagi mereka yang bertakwa")
        )
    }

    @Test
    fun `search blank query returns empty result without truncation`() {
        val result = repo.search("   ", searchCorpus)
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }

    @Test
    fun `search empty query returns empty result without truncation`() {
        val result = repo.search("", searchCorpus)
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }

    @Test
    fun `search returns correct matches for a simple query`() {
        val result = repo.search("allah", searchCorpus)
        // Matches ayat 1:1 and 1:2 (both contain "Allah")
        assertEquals(2, result.matches.size)
        assertFalse(result.truncated)
    }

    @Test
    fun `search is case-insensitive`() {
        val lowerResult = repo.search("allah", searchCorpus)
        val upperResult = repo.search("ALLAH", searchCorpus)
        val mixedResult = repo.search("Allah", searchCorpus)
        assertEquals(lowerResult.matches.size, upperResult.matches.size)
        assertEquals(lowerResult.matches.size, mixedResult.matches.size)
    }

    @Test
    fun `search results are ordered ascending by surat then ayat`() {
        val result = repo.search("maha", searchCorpus)
        assertTrue(result.matches.isNotEmpty())
        for (i in 1 until result.matches.size) {
            val prev = result.matches[i - 1]
            val curr = result.matches[i]
            val prevKey = prev.surat * 10_000 + prev.ayat
            val currKey = curr.surat * 10_000 + curr.ayat
            assertTrue(prevKey < currKey, "Search results not sorted at index $i")
        }
    }

    @Test
    fun `search returns no matches when query is not found`() {
        val result = repo.search("xyzzy", searchCorpus)
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }

    @Test
    fun `search caps results at 50 and sets truncated flag`() {
        // Build corpus with 60 entries all matching "test"
        val bigCorpus = (1..60).map { n ->
            AyatEntry(surat = 1, ayat = n, page = 1, text = "test ayat $n", lowerText = "test ayat $n")
        }
        val result = repo.search("test", bigCorpus)
        assertEquals(50, result.matches.size)
        assertTrue(result.truncated)
    }

    @Test
    fun `search does not truncate when results are exactly 50`() {
        val corpus50 = (1..50).map { n ->
            AyatEntry(surat = 1, ayat = n, page = 1, text = "match $n", lowerText = "match $n")
        }
        val result = repo.search("match", corpus50)
        assertEquals(50, result.matches.size)
        assertFalse(result.truncated)
    }

    @Test
    fun `search match carries correct surat, ayat, page, and snippet`() {
        val result = repo.search("Alif", searchCorpus)
        assertEquals(1, result.matches.size)
        val match = result.matches[0]
        assertEquals(2, match.surat)
        assertEquals(1, match.ayat)
        assertEquals(2, match.page)
        assertNotNull(match.snippet)
        assertTrue(match.snippet.contains("Alif", ignoreCase = true))
    }

    @Test
    fun `search on empty corpus returns empty result`() {
        val result = repo.search("allah", emptyList())
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }
}
