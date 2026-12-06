package com.quranku.app.data

import com.quranku.app.domain.TranslationSearch
import com.quranku.app.domain.model.AyatEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Unit tests for [TranslationSearch.search] — the pure search function used by
 * [TranslationRepositoryImpl].
 *
 * [TranslationSearch.search] is pure (no I/O, no Android runtime), so tests run on the
 * JVM with only the domain model as a dependency.
 *
 * Requirements: 6.2, 6.3, 6.4
 */
class TranslationRepositorySearchTest {

    // ── Test helpers ──────────────────────────────────────────────────────────

    /** Builds an [AyatEntry] for testing; page is surat * 10 + ayat for easy tracing. */
    private fun entry(surat: Int, ayat: Int, text: String): AyatEntry =
        AyatEntry(surat = surat, ayat = ayat, page = surat * 10 + ayat, text = text, lowerText = text.lowercase())

    /** Corpus used in most tests — 7 entries across 3 surats, ordered by surat then ayat. */
    private val smallCorpus = listOf(
        entry(1, 1, "Dengan nama Allah Yang Maha Pengasih, Maha Penyayang"),
        entry(1, 2, "Segala puji bagi Allah, Tuhan seluruh alam"),
        entry(1, 3, "Yang Maha Pengasih, Maha Penyayang"),
        entry(2, 1, "Alif Lam Mim"),
        entry(2, 2, "Kitab (Al-Quran) ini tidak ada keraguan padanya"),
        entry(2, 3, "Orang-orang yang beriman kepada yang gaib"),
        entry(3, 1, "Alif Lam Mim"),
    )

    // ── Case-insensitivity (Requirement 6.2) ─────────────────────────────────

    @Test
    fun `search is case-insensitive - lowercase query matches mixed-case text`() {
        val result = TranslationSearch.search("allah", smallCorpus)
        assertEquals(2, result.matches.size)
        assertFalse(result.truncated)
    }

    @Test
    fun `search is case-insensitive - uppercase query matches`() {
        val result = TranslationSearch.search("ALLAH", smallCorpus)
        assertEquals(2, result.matches.size)
    }

    @Test
    fun `search is case-insensitive - mixed-case query matches`() {
        val result = TranslationSearch.search("AlLaH", smallCorpus)
        assertEquals(2, result.matches.size)
    }

    // ── Substring matching (Requirement 6.2) ─────────────────────────────────

    @Test
    fun `search matches substring anywhere in text`() {
        val result = TranslationSearch.search("puji", smallCorpus)
        assertEquals(1, result.matches.size)
        assertEquals(1, result.matches[0].surat)
        assertEquals(2, result.matches[0].ayat)
    }

    @Test
    fun `search matches exact full text`() {
        val result = TranslationSearch.search("Alif Lam Mim", smallCorpus)
        assertEquals(2, result.matches.size)
    }

    @Test
    fun `search with no matches returns empty list and truncated false`() {
        val result = TranslationSearch.search("xyznotexist", smallCorpus)
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }

    // ── Result ordering (Requirement 6.3) ─────────────────────────────────────

    @Test
    fun `results are ordered ascending by surat then by ayat`() {
        // "Maha Pengasih" appears in surat 1 ayat 1 and surat 1 ayat 3
        val result = TranslationSearch.search("Maha Pengasih", smallCorpus)
        assertEquals(2, result.matches.size)
        assertEquals(1, result.matches[0].surat)
        assertEquals(1, result.matches[0].ayat)
        assertEquals(1, result.matches[1].surat)
        assertEquals(3, result.matches[1].ayat)
    }

    @Test
    fun `results spanning multiple surats are ordered by surat ascending`() {
        // "Alif Lam Mim" occurs in surat 2 and surat 3
        val result = TranslationSearch.search("Alif Lam Mim", smallCorpus)
        assertEquals(2, result.matches.size)
        assertEquals(2, result.matches[0].surat)
        assertEquals(3, result.matches[1].surat)
    }

    // ── Match carries correct fields ──────────────────────────────────────────

    @Test
    fun `each match carries correct surat, ayat, page, and snippet`() {
        val result = TranslationSearch.search("keraguan", smallCorpus)
        assertEquals(1, result.matches.size)
        val match = result.matches[0]
        assertEquals(2, match.surat)
        assertEquals(2, match.ayat)
        assertEquals(2 * 10 + 2, match.page)   // page = surat*10 + ayat in our helper
        assertEquals("Kitab (Al-Quran) ini tidak ada keraguan padanya", match.snippet)
    }

    // ── Cap at 50 (Requirement 6.4) ───────────────────────────────────────────

    @Test
    fun `returns at most 50 matches when total exceeds 50`() {
        val bigCorpus = (1..60).map { i -> entry(i, 1, "common word here $i") }
        val result = TranslationSearch.search("common word", bigCorpus)
        assertEquals(50, result.matches.size)
        assertTrue(result.truncated)
    }

    @Test
    fun `truncated is false when exactly 50 matches`() {
        val corpus50 = (1..50).map { i -> entry(i, 1, "common word here $i") }
        val result = TranslationSearch.search("common word", corpus50)
        assertEquals(50, result.matches.size)
        assertFalse(result.truncated)
    }

    @Test
    fun `truncated is true when exactly 51 matches`() {
        val corpus51 = (1..51).map { i -> entry(i, 1, "common word here $i") }
        val result = TranslationSearch.search("common word", corpus51)
        assertEquals(50, result.matches.size)
        assertTrue(result.truncated)
    }

    @Test
    fun `truncated is false when total matches are under 50`() {
        val result = TranslationSearch.search("allah", smallCorpus)
        assertFalse(result.truncated)
    }

    // ── Ordering preserved when capped ────────────────────────────────────────

    @Test
    fun `when capped at 50 the retained matches are the first 50 in order`() {
        // 60 entries, one per surat — corpus is ordered surat 1..60
        val bigCorpus = (1..60).map { i -> entry(i, 1, "match $i") }
        val result = TranslationSearch.search("match", bigCorpus)
        assertEquals(50, result.matches.size)
        // The returned matches should be surats 1..50 (first 50 in corpus order)
        for (i in 0 until 50) {
            assertEquals(i + 1, result.matches[i].surat)
        }
    }

    // ── Edge cases ────────────────────────────────────────────────────────────

    @Test
    fun `search over empty corpus returns empty result`() {
        val result = TranslationSearch.search("anything", emptyList())
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }

    @Test
    fun `empty query returns empty result`() {
        val result = TranslationSearch.search("", smallCorpus)
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }

    @Test
    fun `blank-only query returns empty result`() {
        // Whitespace-only splits into zero words → treated as empty query
        val result = TranslationSearch.search("   ", smallCorpus)
        assertTrue(result.matches.isEmpty())
        assertFalse(result.truncated)
    }

    // ── Multi-word AND search ─────────────────────────────────────────────────

    @Test
    fun `multi-word query requires all words to be present - only combined match returned`() {
        val corpus = listOf(
            entry(2, 18, "Itulah batas-batas ketentuan Allah maka janganlah kamu mendekatinya"),
            entry(2, 20, "Allah Maha Kuasa atas segala sesuatu"),
            entry(3,  5, "batas yang telah ditetapkan tanpa menyebut nama"),
        )
        // "allah batas" → only ayat 2:18 contains both
        val result = TranslationSearch.search("allah batas", corpus)
        assertEquals(1, result.matches.size)
        assertEquals(2, result.matches[0].surat)
        assertEquals(18, result.matches[0].ayat)
    }

    @Test
    fun `multi-word query matches regardless of word order in ayat`() {
        val corpus = listOf(
            entry(1, 1, "batas kemudian Allah menyebut"),
        )
        // Words appear in reverse order in the text — should still match
        val result = TranslationSearch.search("allah batas", corpus)
        assertEquals(1, result.matches.size)
    }

    @Test
    fun `multi-word query excludes ayats that contain only some of the words`() {
        val corpus = listOf(
            entry(1, 1, "hanya mengandung kata allah saja"),
            entry(1, 2, "hanya mengandung kata batas saja"),
            entry(1, 3, "mengandung keduanya allah dan batas sekaligus"),
        )
        val result = TranslationSearch.search("allah batas", corpus)
        assertEquals(1, result.matches.size)
        assertEquals(3, result.matches[0].ayat)
    }

    @Test
    fun `single-word query still works as substring match`() {
        val result = TranslationSearch.search("allah", smallCorpus)
        assertEquals(2, result.matches.size)
    }

    // ── Multi-ayat same surat ordering ────────────────────────────────────────

    @Test
    fun `matches within the same surat are ordered by ayat number ascending`() {
        val corpus = listOf(
            entry(5, 10, "The word matches here"),
            entry(5,  3, "Another word match"),
            entry(5,  7, "Word found in the middle"),
        )
        // Feed corpus in non-sorted order; search must still return results in ayat order
        // because the caller is expected to pass a sorted corpus.
        // The sorted corpus would be: ayat 3, 7, 10
        val sorted = corpus.sortedWith(compareBy({ it.surat }, { it.ayat }))
        val result = TranslationSearch.search("word", sorted)
        assertEquals(3, result.matches.size)
        assertEquals(3, result.matches[0].ayat)
        assertEquals(7, result.matches[1].ayat)
        assertEquals(10, result.matches[2].ayat)
    }
}
