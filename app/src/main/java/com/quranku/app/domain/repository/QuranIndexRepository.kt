package com.quranku.app.domain.repository

import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem

/**
 * Provides the derived reference data built from `quran_index.json`.
 *
 * The index is loaded and built once on first access and cached for the lifetime of the
 * repository. All query functions are synchronous (pure lookups on in-memory maps); only
 * [load] performs I/O. Call [load] at least once before calling any query function, or
 * arrange for eager loading at application startup.
 *
 * Requirements: 4.1, 4.3, 5.2, 7.1, 7.3, 7.4, 8.4, 8.6
 */
interface QuranIndexRepository {

    /**
     * Parses `quran_index.json`, builds the indices ([QuranIndex]), and caches them.
     * Subsequent calls return the cached result without re-parsing.
     */
    suspend fun load(): QuranIndex

    // ── Ayat_Index ────────────────────────────────────────────────────────────

    /**
     * Returns the Page_Number (1..604) on which [ayat] of [surat] begins.
     * Returns [Result.failure] when [surat] is not 1..114 or [ayat] does not exist in the surat.
     *
     * Requirement 5.2, 7.3, 8.4
     */
    fun pageForAyat(surat: Int, ayat: Int): Result<Int>

    /**
     * Returns the Page_Number of the first page of [surat] (i.e. the page where ayat 1 begins).
     * Returns [Result.failure] when [surat] is not 1..114.
     *
     * Requirement 4.4
     */
    fun pageForSurat(surat: Int): Result<Int>

    // ── Page_Ayat_Index ───────────────────────────────────────────────────────

    /**
     * Returns the list of ayats that begin on [page], ordered ascending by surat number and,
     * within a surat, by ayat number.
     * Returns an empty list when [page] has no ayats or is out of range.
     *
     * Requirement 8.6
     */
    fun ayatsOnPage(page: Int): List<AyatRef>

    // ── Juz_Index ─────────────────────────────────────────────────────────────

    /**
     * Returns the first Page_Number of [juz] (1..30).
     * Returns [Result.failure] when [juz] is not 1..30.
     *
     * Requirement 4.5
     */
    fun pageForJuz(juz: Int): Result<Int>

    /**
     * Returns the juz folder number (1..30) that contains [page].
     * Defined as the highest juz whose first page ≤ [page].
     * Returns [Result.failure] when [page] is not 1..604.
     *
     * Requirement 7.1
     */
    fun juzFolderForPage(page: Int): Result<Int>

    // ── Metadata ─────────────────────────────────────────────────────────────

    /**
     * Returns all 114 [SuratInfo] entries, ordered ascending by surat number.
     *
     * Requirement 7.4
     */
    fun surats(): List<SuratInfo>

    /**
     * Returns all 30 [JuzInfo] entries, ordered ascending by juz number.
     *
     * Requirement 7.4
     */
    fun juzList(): List<JuzInfo>

    /**
     * Returns the unified, display-ordered Surat/Juz browser list:
     * 30 [SuratJuzListItem.JuzHeader] items interleaved with 114 [SuratJuzListItem.SuratRow] items
     * in reading order (juz 1 header → juz-1 surats → juz 2 header → juz-2 surats → … → juz 30).
     *
     * Grouping rule: each surat is placed under the juz whose page range contains the surat's
     * first page — the highest juz whose first page ≤ the surat's starting page.
     *
     * Requirement 4.1, 4.3
     */
    fun suratJuzBrowse(): List<SuratJuzListItem>

    // ── Validation helpers ────────────────────────────────────────────────────

    /**
     * Returns true if [ayat] exists within [surat] according to the loaded Ayat_Index.
     */
    fun ayatExists(surat: Int, ayat: Int): Boolean

    /**
     * Returns the maximum (last) ayat number for [surat], or 0 when [surat] is not 1..114.
     */
    fun maxAyat(surat: Int): Int

    /**
     * Returns the Arabic (transliterated) name of [surat] (e.g., "An-Nisaa").
     * Returns [Result.failure] when [surat] is not 1..114.
     */
    fun arabicSuratName(surat: Int): Result<String>
}
