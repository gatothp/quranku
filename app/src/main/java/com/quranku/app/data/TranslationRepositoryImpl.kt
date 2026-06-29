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
 * Reads translation data from a pre-built `translations.db` bundled in assets.
 * The database is copied from assets to the app's internal storage on first access
 * (standard pattern for read-only pre-populated databases on Android).
 *
 * Schema:
 * - `translations(surat, ayat, language, text)` — per-ayat translation text
 * - `surah_names(surat, language, name)` — Indonesian surah names
 *
 * The [language] parameter defaults to "id" (Indonesian Kemenag). Future languages
 * (e.g., "en", "de") can be added by inserting rows into the same database.
 *
 * Requirements: 8.1, 8.5
 */
class TranslationRepositoryImpl private constructor(
    private val db: SQLiteDatabase,
    private val indexRepository: QuranIndexRepository
) : TranslationRepository {

    companion object {
        private const val DB_NAME = "translations.db"
        /** Increment this whenever translations.db is regenerated with new content. */
        private const val DB_VERSION = 3

        /**
         * Creates the repository by copying the database from assets to internal storage.
         * Re-copies when the DB version changes (e.g., new languages added).
         */
        fun create(context: Context, indexRepository: QuranIndexRepository): TranslationRepositoryImpl {
            val dbFile = File(context.filesDir, DB_NAME)
            val versionFile = File(context.filesDir, "$DB_NAME.version")

            // Check if we need to (re-)copy the DB
            val currentVersion = if (versionFile.exists()) {
                versionFile.readText().trim().toIntOrNull() ?: 0
            } else 0

            if (!dbFile.exists() || currentVersion < DB_VERSION) {
                // Delete old DB and copy fresh from assets
                if (dbFile.exists()) dbFile.delete()
                context.assets.open(DB_NAME).use { input ->
                    dbFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                versionFile.writeText(DB_VERSION.toString())
            }

            val db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )

            return TranslationRepositoryImpl(db, indexRepository)
        }
    }

    /**
     * The active translation language code (e.g., "id", "en").
     * Changing this invalidates the cached corpus so the next [corpus] call reloads.
     */
    var language: String = "id"
        set(value) {
            if (field != value) {
                field = value
                cachedCorpus = null
            }
        }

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
     */
    override suspend fun allSurahNames(): Map<Int, String> =
        withContext(Dispatchers.IO) {
            val map = mutableMapOf<Int, String>()
            db.rawQuery(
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
