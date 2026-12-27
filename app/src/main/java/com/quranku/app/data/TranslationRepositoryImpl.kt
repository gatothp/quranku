package com.quranku.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.quranku.app.domain.TranslationSearch
import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.SearchResult
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * SQLite-backed implementation of [TranslationRepository].
 *
 * **Source priority:**
 * 1. Play Asset Delivery translation pack — when the pack for the active language is installed,
 *    its `translations.db` is opened directly from the pack filesystem path.
 * 2. Bundled `translations.db` — development fallback, copied to internal storage on first access.
 *
 * Schema:
 * - `translations(surat, ayat, language, text)` — per-ayat translation text
 * - `surah_names(surat, language, name)` — Indonesian surah names
 *
 * The [language] parameter defaults to "id" (Indonesian Kemenag). Future languages
 * (e.g., "en", "de") can be added by inserting rows into the same schema.
 *
 * Requirements: 8.1, 8.5
 */
class TranslationRepositoryImpl private constructor(
    private val bundledDb: SQLiteDatabase?,
    private val indexRepository: QuranIndexRepository,
    private val packPathProvider: (packName: String) -> String?,
) : TranslationRepository {

    companion object {
        private const val DB_NAME = "translations.db"
        /** Increment this whenever translations.db is regenerated with new content. */
        private const val DB_VERSION = 3

        /**
         * Creates the repository.
         *
         * @param packPathProvider Returns the filesystem assets root for an installed PAD
         *   translation pack, or null if the pack is not installed.
         *   Pack name convention: `"translation_{language}"` (e.g. `"translation_id"`).
         */
        fun create(
            context: Context,
            indexRepository: QuranIndexRepository,
            packPathProvider: (packName: String) -> String? = { null },
        ): TranslationRepositoryImpl {
            val dbFile = File(context.filesDir, DB_NAME)
            val versionFile = File(context.filesDir, "$DB_NAME.version")

            // Try to copy bundled database.
            // translations.db is only bundled in debug builds (src/debug/assets/).
            // In release, only the PAD translation packs contain the database — so a
            // FileNotFoundException here is expected and handled gracefully.
            val bundledAvailable = try {
                val currentVersion = if (versionFile.exists()) {
                    versionFile.readText().trim().toIntOrNull() ?: 0
                } else 0

                if (!dbFile.exists() || currentVersion < DB_VERSION) {
                    if (dbFile.exists()) dbFile.delete()
                    context.assets.open(DB_NAME).use { input ->
                        dbFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    versionFile.writeText(DB_VERSION.toString())
                }
                true
            } catch (_: java.io.FileNotFoundException) {
                // Release build: translations.db not bundled; PAD packs are the source.
                false
            }

            val bundledDb = if (bundledAvailable && dbFile.exists()) {
                SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            } else null

            return TranslationRepositoryImpl(bundledDb, indexRepository, packPathProvider)
        }
    }

    /**
     * The active translation language code (e.g., "id", "en").
     * Changing this invalidates the cached corpus and switches the database source
     * to the installed PAD pack for the new language (if available).
     */
    var language: String = "id"
        set(value) {
            if (field != value) {
                field = value
                cachedCorpus = null
                refreshPackDb()
            }
        }

    /** Open database from the installed PAD pack for the current language, or null. */
    private var packDb: SQLiteDatabase? = null

    init { refreshPackDb() }

    /**
     * Re-checks whether the PAD pack for the current language is installed and opens
     * its database if so. Called on init and whenever [language] changes.
     */
    private fun refreshPackDb() {
        val packName = "translation_$language"
        val packPath = packPathProvider(packName)
        packDb = if (packPath != null) {
            // Pack database is named after the language: translation_id.db, translation_en.db, etc.
            val dbFile = File("$packPath/translation_$language.db")
            if (dbFile.exists()) {
                runCatching {
                    SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
                }.getOrNull()
            } else null
        } else null
    }

    /**
     * Returns the best available database, refreshing the PAD pack connection if it was
     * not accessible at startup (e.g. fast-follow pack finished downloading after init).
     */
    private fun resolveDb(): SQLiteDatabase? {
        if (packDb == null) refreshPackDb()
        return packDb ?: bundledDb
    }

    /** The effective database — throws when neither pack nor bundled DB is available. */
    private val db: SQLiteDatabase
        get() = resolveDb()
            ?: error(
                "No translation database available. PAD pack '${
                    "translation_$language"
                }' is not installed and no bundled fallback exists (release build)."
            )

    // ── Lazy corpus cache ─────────────────────────────────────────────────────

    @Volatile
    private var cachedCorpus: List<AyatEntry>? = null
    private val corpusMutex = Mutex()

    // ── Per-ayat text ─────────────────────────────────────────────────────────

    /**
     * Queries the translation text for a specific ayat from the database.
     * Returns [Result.failure] when no row is found.
     *
     * Requirement 8.5
     */
    override suspend fun ayatText(surat: Int, ayat: Int): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                db.rawQuery(
                    "SELECT text FROM translations WHERE surat = ? AND ayat = ? AND language = ?",
                    arrayOf(surat.toString(), ayat.toString(), language)
                ).use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)
                    } else {
                        throw NoSuchElementException("No translation for surat $surat ayat $ayat")
                    }
                }
            }
        }

    /**
     * Queries the Indonesian surah name from the database.
     * Returns [Result.failure] when no row is found.
     */
    override suspend fun indonesianSuratName(surat: Int): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                db.rawQuery(
                    "SELECT name FROM surah_names WHERE surat = ? AND language = ?",
                    arrayOf(surat.toString(), "id")
                ).use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)
                    } else {
                        throw NoSuchElementException("No name for surat $surat")
                    }
                }
            }
        }

    /**
     * Returns all surah names from the database as a map of surat number to name.
     * Returns an empty map if no translation database is available yet (e.g. PAD pack
     * not yet installed), rather than throwing.
     */
    override suspend fun allSurahNames(): Map<Int, String> =
        withContext(Dispatchers.IO) {
            val database = resolveDb() ?: return@withContext emptyMap()
            val map = mutableMapOf<Int, String>()
            database.rawQuery(
                "SELECT surat, name FROM surah_names WHERE language = ?",
                arrayOf("id")
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    map[cursor.getInt(0)] = cursor.getString(1)
                }
            }
            map
        }

    // ── Corpus ────────────────────────────────────────────────────────────────

    /**
     * Returns the full translation corpus, loading and caching it lazily on first call.
     *
     * Queries all translations from the database, joined with the ayat-to-page index
     * to build the corpus. Ordered ascending by surat then ayat.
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
        val index = indexRepository.load()

        val entries = mutableListOf<AyatEntry>()
        db.rawQuery(
            "SELECT surat, ayat, text FROM translations WHERE language = ? ORDER BY surat, ayat",
            arrayOf(language)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val surat = cursor.getInt(0)
                val ayat = cursor.getInt(1)
                val text = cursor.getString(2)
                val page = index.ayatToPage[com.quranku.app.domain.model.AyatRef(surat, ayat)]
                    ?: continue
                entries.add(
                    AyatEntry(
                        surat = surat,
                        ayat = ayat,
                        page = page,
                        text = text,
                        lowerText = text.lowercase()
                    )
                )
            }
        }
        entries
    }

    // ── Pure search ───────────────────────────────────────────────────────────

    /**
     * Delegates to the pure [TranslationSearch.search] function.
     *
     * Requirements: 6.2, 6.3, 6.4
     */
    override fun search(query: String, corpus: List<AyatEntry>): SearchResult =
        TranslationSearch.search(query, corpus)
}
