package com.quranku.app.data

import android.content.Context
import com.quranku.app.domain.TranslationSearch
import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.SearchResult
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Asset-backed implementation of [TranslationRepository].
 *
 * Translation files live under the `terjemahan/kemenag/` folder within the bundled
 * assets (which corresponds to `files/terjemahan/kemenag/` in the repo root, declared
 * as an additional assets source directory in `build.gradle.kts`):
 *
 * - Per-ayat text: `terjemahan/kemenag/{surat}/{ayat}.txt`
 * - Indonesian surat name: `terjemahan/kemenag/{surat}/name.txt`
 *
 * [corpus] is loaded lazily and cached on first access. It is built by iterating over
 * all known ayats from the [QuranIndexRepository] Ayat_Index and reading the
 * corresponding translation files; ayats whose files are missing are silently omitted.
 *
 * [search] is a pure function so it can be used and tested without I/O.
 *
 * The [assetReader] parameter accepts a path within the asset tree and returns the
 * file contents, or throws if the file is missing or unreadable. This indirection makes
 * the implementation testable on the JVM without an Android [Context].
 *
 * Requirements: 8.1, 8.5
 */
class TranslationRepositoryImpl(
    private val assetReader: (path: String) -> String,
    private val indexRepository: QuranIndexRepository
) : TranslationRepository {

    companion object {
        private const val KEMENAG_BASE = "terjemahan/kemenag"

        /**
         * Convenience factory that wires [TranslationRepositoryImpl] to an Android
         * [Context]'s [AssetManager].
         */
        fun create(context: Context, indexRepository: QuranIndexRepository): TranslationRepositoryImpl =
            TranslationRepositoryImpl(
                assetReader = { path ->
                    context.assets.open(path).bufferedReader().use { it.readText() }.trim()
                },
                indexRepository = indexRepository
            )
    }

    // ── Lazy corpus cache ─────────────────────────────────────────────────────

    @Volatile
    private var cachedCorpus: List<AyatEntry>? = null
    private val corpusMutex = Mutex()

    // ── Per-ayat text ─────────────────────────────────────────────────────────

    /**
     * Reads `terjemahan/kemenag/{surat}/{ayat}.txt` from assets.
     * Returns [Result.failure] when the file is missing or cannot be read.
     *
     * Requirement 8.5
     */
    override suspend fun ayatText(surat: Int, ayat: Int): Result<String> =
        withContext(Dispatchers.IO) {
            readAsset("$KEMENAG_BASE/$surat/$ayat.txt")
        }

    /**
     * Reads `terjemahan/kemenag/{surat}/name.txt` from assets.
     * Returns [Result.failure] when the file is missing or cannot be read.
     */
    override suspend fun indonesianSuratName(surat: Int): Result<String> =
        withContext(Dispatchers.IO) {
            readAsset("$KEMENAG_BASE/$surat/name.txt")
        }

    // ── Corpus ────────────────────────────────────────────────────────────────

    /**
     * Returns the full translation corpus, loading and caching it lazily on first call.
     *
     * Building the corpus:
     * 1. Iterates over all entries in [QuranIndexRepository.ayatToPage] (the Ayat_Index),
     *    sorted ascending by surat number then ayat number.
     * 2. For each ayat, attempts to read the translation file; ayats with missing or
     *    unreadable files are silently omitted.
     * 3. Each [AyatEntry] stores the raw [AyatEntry.text].
     *
     * Requirements: 8.1, 8.5
     */
    override suspend fun corpus(): List<AyatEntry> {
        cachedCorpus?.let { return it }
        return corpusMutex.withLock {
            cachedCorpus?.let { return it }
            val built = buildCorpus()
            cachedCorpus = built
            built
        }
    }

    private suspend fun buildCorpus(): List<AyatEntry> = withContext(Dispatchers.IO) {
        // Ensure the index is loaded
        val index = indexRepository.load()

        // Sort all known ayat refs by surat, then ayat — corpus must be ordered
        val sortedRefs = index.ayatToPage.keys
            .sortedWith(compareBy({ it.surat }, { it.ayat }))

        sortedRefs.mapNotNull { ref ->
            val page = index.ayatToPage[ref] ?: return@mapNotNull null
            val textResult = readAsset("$KEMENAG_BASE/${ref.surat}/${ref.ayat}.txt")
            textResult.getOrNull()?.let { text ->
                AyatEntry(
                    surat      = ref.surat,
                    ayat       = ref.ayat,
                    page       = page,
                    text       = text,
                    lowerText  = text.lowercase()
                )
            }
            // silently omit if file is missing
        }
    }

    // ── Pure search ───────────────────────────────────────────────────────────

    /**
     * Delegates to the pure [TranslationSearch.search] function.
     *
     * Case-insensitive substring search over [corpus].
     * - Results are ordered ascending by surat number, then ayat number (Requirement 6.3).
     * - At most 50 results are returned; [SearchResult.truncated] is true when total
     *   matches exceed the cap (Requirement 6.4).
     * - Empty or blank [query] returns an empty result with truncated = false.
     *
     * Requirements: 6.2, 6.3, 6.4
     */
    override fun search(query: String, corpus: List<AyatEntry>): SearchResult =
        TranslationSearch.search(query, corpus)

    // ── Asset I/O helper ──────────────────────────────────────────────────────

    /**
     * Reads the file at [assetPath] via [assetReader].
     * Returns [Result.failure] if the file does not exist or an I/O error occurs.
     */
    private fun readAsset(assetPath: String): Result<String> =
        runCatching { assetReader(assetPath) }
}
