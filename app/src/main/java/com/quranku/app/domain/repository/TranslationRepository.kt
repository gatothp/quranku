package com.quranku.app.domain.repository

import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.SearchResult

/**
 * Provides access to the Indonesian Kemenag translation corpus stored in the
 * `files/terjemahan/kemenag/` asset tree.
 *
 * - Per-ayat text lives at `files/terjemahan/kemenag/{surat}/{ayat}.txt`.
 * - Indonesian surat names live at `files/terjemahan/kemenag/{surat}/name.txt`.
 * - The full corpus is loaded lazily and cached on first access.
 *
 * The [search] function is pure and works over a caller-supplied corpus slice so it
 * can be property-tested independently of I/O.
 *
 * Requirements: 6.2, 6.3, 6.4, 8.1, 8.5
 */
interface TranslationRepository {

    /**
     * Reads the Indonesian Kemenag translation text for the ayat identified by
     * [surat] (1..114) and [ayat] (≥ 1) from
     * `files/terjemahan/kemenag/{surat}/{ayat}.txt`.
     *
     * Returns [Result.failure] if the file does not exist or cannot be read
     * (Requirement 8.5).
     */
    suspend fun ayatText(surat: Int, ayat: Int): Result<String>

    /**
     * Reads the Indonesian surat name for [surat] (1..114) from
     * `files/terjemahan/kemenag/{surat}/name.txt`.
     *
     * Returns [Result.failure] if the file does not exist or cannot be read.
     */
    suspend fun indonesianSuratName(surat: Int): Result<String>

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
