package com.quranku.app.data

import android.content.Context
import com.quranku.app.domain.QuranIndexBuilder
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.QuranIndexRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Asset-backed implementation of [QuranIndexRepository].
 *
 * On first call to [load], invokes [jsonProvider] to obtain the `quran_index.json` text
 * and delegates index construction to [QuranIndexBuilder.buildFromJson]. Subsequent calls
 * return the cached [QuranIndex] without re-reading.
 *
 * The default [jsonProvider] reads directly from the app's bundled assets, which is
 * correct for development builds running without Play Asset Delivery packs. Production
 * builds override the provider to read from the installed PAD `quran_assets` pack path.
 *
 * All query methods are pure lookups against the cached indices and are safe to call from
 * any thread after [load] has been awaited.
 *
 * Requirements: 4.1, 4.3, 5.2, 7.1, 7.3, 7.4, 8.4, 8.6
 */
class QuranIndexRepositoryImpl(
    private val context: Context,
    private val jsonProvider: suspend () -> String = {
        context.assets.open("files/mushaf/madinah_v2/quran_index.json").bufferedReader().use { it.readText() }
    },
) : QuranIndexRepository {

    // ── Cached state ──────────────────────────────────────────────────────────

    @Volatile
    private var cachedIndex: QuranIndex? = null
    private val loadMutex = Mutex()

    // ── Load & build ──────────────────────────────────────────────────────────

    /**
     * Reads `quran_index.json` from assets and builds all indices via [QuranIndexBuilder].
     * Idempotent and thread-safe: the first caller performs the work while concurrent callers
     * wait; all callers receive the same cached [QuranIndex] thereafter.
     */
    override suspend fun load(): QuranIndex {
        cachedIndex?.let { return it }
        return loadMutex.withLock {
            cachedIndex?.let { return it }
            val built = withContext(Dispatchers.IO) {
                val jsonText = jsonProvider()
                QuranIndexBuilder.buildFromJson(jsonText)
            }
            cachedIndex = built
            built
        }
    }

    // ── Cached index accessor (requires load() to have been called) ───────────

    private fun requireIndex(): QuranIndex =
        cachedIndex ?: error(
            "QuranIndexRepository not loaded. Call load() and await it before using query methods."
        )

    // ── QuranIndexRepository query implementations ────────────────────────────

    /**
     * Returns the page on which [ayat] of [surat] begins.
     * Requirements 5.2, 7.3, 8.4
     */
    override fun pageForAyat(surat: Int, ayat: Int): Result<Int> {
        if (surat < 1 || surat > 114) {
            return Result.failure(IllegalArgumentException("surat $surat is out of range 1..114"))
        }
        val index = requireIndex()
        val page = index.ayatToPage[AyatRef(surat, ayat)]
            ?: return Result.failure(
                NoSuchElementException("Ayat $ayat does not exist in surat $surat")
            )
        return Result.success(page)
    }

    /**
     * Returns the page where the first ayat of [surat] begins.
     * Requirement 4.4
     */
    override fun pageForSurat(surat: Int): Result<Int> {
        if (surat < 1 || surat > 114) {
            return Result.failure(IllegalArgumentException("surat $surat is out of range 1..114"))
        }
        val index = requireIndex()
        val suratInfo = index.surats.getOrNull(surat - 1)
            ?: return Result.failure(NoSuchElementException("SuratInfo not found for surat $surat"))
        return Result.success(suratInfo.firstPage)
    }

    /**
     * Returns ayats beginning on [page], ordered by surat then ayat.
     * Returns empty list for out-of-range pages.
     * Requirement 8.6
     */
    override fun ayatsOnPage(page: Int): List<AyatRef> {
        if (page < 1 || page > 604) return emptyList()
        return requireIndex().pageToAyats[page] ?: emptyList()
    }

    /**
     * Returns the first page of [juz] (1..30).
     * Requirement 4.5
     */
    override fun pageForJuz(juz: Int): Result<Int> {
        if (juz < 1 || juz > 30) {
            return Result.failure(IllegalArgumentException("juz $juz is out of range 1..30"))
        }
        val index = requireIndex()
        val juzInfo = index.juz.getOrNull(juz - 1)
            ?: return Result.failure(NoSuchElementException("JuzInfo not found for juz $juz"))
        return Result.success(juzInfo.firstPage)
    }

    /**
     * Returns the juz folder number (1..30) whose page range contains [page].
     * Defined as the highest juz whose first page ≤ [page].
     * Requirement 7.1
     */
    override fun juzFolderForPage(page: Int): Result<Int> {
        if (page < 1 || page > 604) {
            return Result.failure(IllegalArgumentException("page $page is out of range 1..604"))
        }
        val folder = requireIndex().juzFolderForPage[page]
            ?: return Result.failure(NoSuchElementException("No juz folder found for page $page"))
        return Result.success(folder)
    }

    /**
     * Returns all 114 [SuratInfo] entries, ascending by number.
     * Requirement 7.4
     */
    override fun surats(): List<SuratInfo> = requireIndex().surats

    /**
     * Returns all 30 [JuzInfo] entries, ascending by number.
     * Requirement 7.4
     */
    override fun juzList(): List<JuzInfo> = requireIndex().juz

    /**
     * Returns the unified, interleaved Surat/Juz browser list via [QuranIndexBuilder].
     * Requirement 4.1, 4.3
     */
    override fun suratJuzBrowse(): List<SuratJuzListItem> =
        QuranIndexBuilder.buildSuratJuzBrowse(requireIndex())

    /**
     * Returns true if [ayat] exists within [surat] in the loaded Ayat_Index.
     */
    override fun ayatExists(surat: Int, ayat: Int): Boolean {
        if (surat < 1 || surat > 114 || ayat < 1) return false
        return requireIndex().ayatToPage.containsKey(AyatRef(surat, ayat))
    }

    /**
     * Returns the maximum ayat number for [surat], or 0 if [surat] is out of range.
     */
    override fun maxAyat(surat: Int): Int {
        if (surat < 1 || surat > 114) return 0
        return requireIndex().ayatToPage.keys
            .filter { it.surat == surat }
            .maxOfOrNull { it.ayat } ?: 0
    }

    /**
     * Returns the Arabic (transliterated) name of [surat] (e.g., "An-Nisaa").
     * Returns [Result.failure] when [surat] is not 1..114.
     */
    override fun arabicSuratName(surat: Int): Result<String> {
        if (surat < 1 || surat > 114) {
            return Result.failure(IllegalArgumentException("surat $surat is out of range 1..114"))
        }
        val index = requireIndex()
        val suratInfo = index.surats.getOrNull(surat - 1)
            ?: return Result.failure(NoSuchElementException("SuratInfo not found for surat $surat"))
        return Result.success(suratInfo.arabicName)
    }
}
