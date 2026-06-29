package com.quranku.app.domain.repository

import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.SearchResult

/**
 * Provides access to translation data stored in the `translations.db` SQLite database.
 *
 * The database contains:
 * - `translations(surat, ayat, language, text)` — per-ayat translation text
 * - `surah_names(surat, language, name)` — localized surah names
 *
 * The [search] function is pure and works over a caller-supplied corpus slice so it
 * can be property-tested independently of I/O.
 *
 * Requirements: 6.2, 6.3, 6.4, 8.1, 8.5
 */
interface TranslationRepository {

    /**
     * Returns the translation text for the ayat identified by [surat] (1..114)
     * and [ayat] (≥ 1).
     *
     * Returns [Result.failure] if the entry does not exist (Requirement 8.5).
     */
    suspend fun ayatText(surat: Int, ayat: Int): Result<String>

    /**
     * Returns the Indonesian surah name for [surat] (1..114).
     *
     * Returns [Result.failure] if the entry does not exist.
     */
    suspend fun indonesianSuratName(surat: Int): Result<String>

    /**
     * Returns all surah names from the database as a map of surat number (1..114) to name.
     */
    suspend fun allSurahNames(): Map<Int, String>

    /**
     * Returns the full translation corpus as an ordered list of [AyatEntry] values,
     * loading and caching it lazily on first call.
     *
     * Entries are ordered ascending by surat number, and within a surat by ayat number.
     * Ayats whose translation file is missing are silently omitted from the corpus.
     * Each [AyatEntry] also carries a precomputed lowercase copy of the translation text
     * to avoid repeated normalization during search.
     *
     * Requirements: 8.1, 8.5
     */
    suspend fun corpus(): List<AyatEntry>

    /**
     * Performs a pure, case-insensitive substring search over [corpus].
     *
     * - Matches any [AyatEntry] whose translation [AyatEntry.text] contains [query]
     *   (case-insensitive, Indonesian locale comparison performed via lowercase).
     * - Results are ordered ascending by surat number, then by ayat number
     *   (Requirement 6.3).
     * - At most 50 results are returned; [SearchResult.truncated] is true when
     *   additional matches beyond the cap exist (Requirement 6.4).
     *
     * This is a pure function over the supplied [corpus] list, so it can be
     * property-tested without I/O.
     *
     * Requirements: 6.2, 6.3, 6.4
     */
    fun search(query: String, corpus: List<AyatEntry>): SearchResult
}
