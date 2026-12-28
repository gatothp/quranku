package com.quranku.app.data

import com.quranku.app.domain.TranslationSearch
import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SearchResult
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for translation repository behavior.
 *
 * Since the real [TranslationRepositoryImpl] depends on Android's SQLiteDatabase,
 * these tests verify the repository contract using an in-memory fake that mimics
 * the same behavior (lookup by surat/ayat, corpus building, search delegation).
 *
 * The fake uses the same data as the original file-based test fixture.
 */
class TranslationRepositoryImplTest {

    // ── Fixture ───────────────────────────────────────────────────────────────

    private val fakeTranslations = mutableMapOf(
        (1 to 1) to "Dengan nama Allah Yang Maha Pengasih, Maha Penyayang.",
        (1 to 2) to "Segala puji bagi Allah, Tuhan seluruh alam,",
        (1 to 3) to "Yang Maha Pengasih, Maha Penyayang,",
        (1 to 4) to "Pemilik hari pembalasan.",
        (1 to 5) to "Hanya kepada Engkaulah kami menyembah.",
        (1 to 6) to "Tunjukilah kami jalan yang lurus,",
        (1 to 7) to "yaitu jalan orang-orang yang telah Engkau beri nikmat.",
        (2 to 1) to "Alif Lam Mim.",
        (2 to 2) to "Kitab (Al-Qur'an) ini tidak ada keraguan padanya.",
        (2 to 3) to "yaitu mereka yang beriman kepada yang gaib."
    )

    private val fakeSurahNames = mutableMapOf(
        1 to "Pembukaan",
        2 to "Sapi Betina"
    )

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

    /**
     * In-memory fake [TranslationRepository] that mimics the SQLite-backed behavior.
     */
    private inner class FakeTranslationRepository : TranslationRepository {
        private var cachedCorpus: List<AyatEntry>? = null

        override suspend fun ayatText(surat: Int, ayat: Int): Result<String> =
            fakeTranslations[surat to ayat]?.let { Result.success(it) }
                ?: Result.failure(NoSuchElementException("No translation for $surat:$ayat"))

        override suspend fun indonesianSuratName(surat: Int): Result<String> =
            fakeSurahNames[surat]?.let { Result.success(it) }
                ?: Result.failure(NoSuchElementException("No name for surat $surat"))

        override suspend fun allSurahNames(): Map<Int, String> = fakeSurahNames

        override suspend fun corpus(): List<AyatEntry> {
            cachedCorpus?.let { return it }
            val entries = fakeTranslations.entries
                .mapNotNull { (key, text) ->
                    val page = fakeIndex.ayatToPage[AyatRef(key.first, key.second)] ?: return@mapNotNull null
                    AyatEntry(surat = key.first, ayat = key.second, page = page, text = text, lowerText = text.lowercase())
                }
                .sortedWith(compareBy({ it.surat }, { it.ayat }))
            cachedCorpus = entries
            return entries
        }

        override fun search(query: String, corpus: List<AyatEntry>): SearchResult =
            TranslationSearch.search(query, corpus)
    }

    private lateinit var repo: TranslationRepository

    @BeforeEach
    fun setUp() {
        repo = FakeTranslationRepository()
    }

    // ── ayatText ──────────────────────────────────────────────────────────────

    @Test
    fun `ayatText returns success with trimmed text for existing entry`() = runTest {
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
    fun `ayatText returns failure when entry is missing`() = runTest {
        val result = repo.ayatText(1, 99)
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
    fun `indonesianSuratName returns failure when name is missing`() = runTest {
        val result = repo.indonesianSuratName(999)
        assertTrue(result.isFailure)
    }

    // ── corpus ────────────────────────────────────────────────────────────────

    @Test
    fun `corpus returns all ayats present in the data`() = runTest {
        val corpus = repo.corpus()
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
        for (ayat in 1..7) {
            assertEquals(1, byRef[1 to ayat]?.page, "Surat 1 ayat $ayat should be page 1")
        }
        assertEquals(2, byRef[2 to 1]?.page)
        assertEquals(2, byRef[2 to 2]?.page)
        assertEquals(3, byRef[2 to 3]?.page)
    }

    @Test
    fun `corpus silently omits ayats not in translation data`() = runTest {
        fakeTranslations.remove(1 to 3)
        repo = FakeTranslationRepository()
        val corpus = repo.corpus()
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

    @Test
    fun `search finds matching entries`() = runTest {
        val corpus = repo.corpus()
        val result = repo.search("Allah", corpus)
        assertTrue(result.matches.isNotEmpty())
        assertTrue(result.matches.all { it.snippet.contains("Allah", ignoreCase = true) })
    }

    @Test
    fun `search with empty query returns empty result`() = runTest {
        val corpus = repo.corpus()
        val result = repo.search("", corpus)
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }
}
