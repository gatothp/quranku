package com.quranku.app

import android.app.Application
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.quranku.app.R
import com.quranku.app.data.ArabicTextRepositoryImpl
import com.quranku.app.data.AssetPackRepositoryImpl
import com.quranku.app.data.AudioRepositoryImpl
import com.quranku.app.data.BboxRepositoryImpl
import com.quranku.app.data.BookmarkRepositoryImpl
import com.quranku.app.data.FavoritesRepositoryImpl
import com.quranku.app.data.FirebaseAuthRepositoryImpl
import com.quranku.app.data.FirestoreSyncRepositoryImpl
import com.quranku.app.data.LastReadRepositoryImpl
import com.quranku.app.data.PageImageRepositoryImpl
import com.quranku.app.data.QuranIndexRepositoryImpl
import com.quranku.app.data.ReadingStatsRepositoryImpl
import com.quranku.app.data.TranslationRepositoryImpl
import com.quranku.app.data.datastore.SettingsRepositoryImpl
import com.quranku.app.data.room.AppDatabase
import com.quranku.app.domain.repository.ArabicTextRepository
import com.quranku.app.domain.repository.AssetPackRepository
import com.quranku.app.domain.repository.AudioRepository
import com.quranku.app.domain.repository.AuthRepository
import com.quranku.app.domain.repository.BboxRepository
import com.quranku.app.domain.repository.BookmarkRepository
import com.quranku.app.domain.repository.FavoritesRepository
import com.quranku.app.domain.repository.LastReadRepository
import com.quranku.app.domain.repository.PageImageRepository
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.ReadingStatsRepository
import com.quranku.app.domain.repository.SettingsRepository
import com.quranku.app.domain.repository.SyncRepository
import com.quranku.app.domain.repository.TranslationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

// DataStore singleton scoped to the Application context.
private val Application.dataStore by preferencesDataStore(name = "quranku_settings")

/**
 * Application subclass that acts as the manual dependency-injection root.
 *
 * All repositories are initialized lazily as singletons here so they are available for
 * the lifetime of the process. ViewModels receive their dependencies through the custom
 * [ViewModelFactory] which reads from this registry.
 *
 * No Hilt/Dagger is used — the app is small enough that a simple `by lazy` singleton
 * pattern is sufficient and keeps the dependency graph easy to trace.
 *
 * Requirements: 1.1, 1.5, 3.8, 4.3, 4.4, 5.2, 6.6, 8.4, 9.4, 12.1, 12.7
 */
class QurankulApplication : Application() {

    /** Application-scoped coroutine scope for startup work. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // The quran index is loaded lazily after setup completes (see QurankulApp.kt),
        // because quran_index.json lives in the PAD 'quran_assets' pack which may not
        // be installed on first run. The index load is deferred until SetupPhase.DONE.

        // Ensure the mandatory Tilawah bookmark always exists from first launch.
        // BookmarkRepository does not depend on the quran index so it is safe to run eagerly.
        appScope.launch {
            bookmarkRepository.ensureTilawahExists()
        }
    }

    // ── Room database ─────────────────────────────────────────────────────────

    /**
     * The single Room database instance for the entire app. Contains tables for:
     * - reading_events (statistics)
     * - static_bookmarks, dynamic_bookmark, tilawah_bookmark
     *
     * Version 2 adds the bookmark tables; no migration is needed since the database is
     * expected to be fresh (destructive migration is acceptable during development).
     */
    val database: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "quranku.db")
            .addMigrations(AppDatabase.MIGRATION_8_9)
            .fallbackToDestructiveMigration() // acceptable fallback for older dev builds
            .build()
    }

    // ── Repositories (singletons) ─────────────────────────────────────────────

    /** Quran index (surat/ayat/juz/page reference data). Requirements: 4.3, 5.2, 7.3, 7.4 */
    val quranIndexRepository: QuranIndexRepository by lazy {
        QuranIndexRepositoryImpl(
            context      = this,
            jsonProvider = {
                // Production: read from the installed PAD 'quran_assets' pack.
                // Fallback: quran_index.json (~51 KB) is also bundled in src/main/assets/
                // (synced by the syncIndexToMainAssets Gradle task) for devices where
                // getPackLocation() returns null despite the pack being COMPLETED — a known
                // transient Play Services inconsistency on first install.
                val packPath = assetPackRepository.assetsPackPath()
                if (packPath != null) {
                    java.io.File("$packPath/quran_index.json").readText()
                } else {
                    assets.open("files/mushaf/madinah_v2/quran_index.json").bufferedReader().use { it.readText() }
                }
            }
        )
    }

    /** Persisted scalar reader settings (last page, dark mode, active edition). Req: 1.5, 9.5 */
    val settingsRepository: SettingsRepository by lazy {
        SettingsRepositoryImpl(dataStore)
    }

    /**
     * Reading statistics (persisted Reading_Events via Room).
     * Initialized before BookmarkRepository because the latter depends on it.
     * Requirements: 3.8, 12.2, 12.7
     */
    val readingStatsRepository: ReadingStatsRepository by lazy {
        ReadingStatsRepositoryImpl(
            eventDao = database.readingEventDao(),
            syncedStatsDao = database.syncedStatsDao(),
            deviceIdProvider = { settingsRepository.getOrCreateDeviceId() }
        )
    }

    /**
     * Bookmark CRUD over all three types (static, dynamic, tilawah).
     * Depends on [readingStatsRepository] for forward-tilawah Reading_Event recording.
     * Requirements: 3.1–3.20
     */
    val bookmarkRepository: BookmarkRepository by lazy {
        BookmarkRepositoryImpl(
            dao = database.bookmarkDao(),
            readingStatsRepository = readingStatsRepository
        )
    }

    /**
     * Page image loading and path resolution.
     * Production: reads from the installed PAD 'quran_assets' pack.
     * Development: falls back to bundled assets when the pack is not installed.
     * Requirements: 1.2, 7.1, 7.2, 9.1
     */
    val pageImageRepository: PageImageRepository by lazy {
        PageImageRepositoryImpl(
            context          = this,
            indexRepository  = quranIndexRepository,
            packPathProvider = { assetPackRepository.assetsPackPath() },
        )
    }

    /**
     * Indonesian Kemenag translation text and search corpus.
     * Production: reads from the installed PAD translation pack for the active language.
     * Development: falls back to bundled translations.db.
     * Requirements: 8.1, 8.5, 6.2
     */
    val translationRepository: TranslationRepository by lazy {
        TranslationRepositoryImpl.create(
            context          = this,
            indexRepository  = quranIndexRepository,
            packPathProvider = { packName -> assetPackRepository.translationPackPath(packName) },
        )
    }

    /**
     * Favorites CRUD operations backed by Room database.
     * Requirements: 1–6
     */
    val favoritesRepository: FavoritesRepository by lazy {
        FavoritesRepositoryImpl(
            dao = database.favoritesDao()
        )
    }

    /**
     * Bounding-box data for ayah long-press hit-testing.
     * Production: reads bbox.json from the installed PAD 'quran_assets' pack.
     * Development: falls back to bundled assets/files/bbox.json.
     * Requirements: 1.3
     */
    val bboxRepository: BboxRepository by lazy {
        BboxRepositoryImpl(
            context          = this,
            packPathProvider = { assetPackRepository.assetsPackPath() },
        )
    }

    /**
     * Last-read page history (up to 10 entries). Backed by Room `last_read` table.
     */
    val lastReadRepository: LastReadRepository by lazy {
        LastReadRepositoryImpl(
            dao = database.lastReadDao()
        )
    }

    /**
     * Uthmani Arabic text for every ayat, loaded from the bundled `arabic.json` asset.
     * Used to display the original Arabic above the Indonesian translation.
     */
    val arabicTextRepository: ArabicTextRepository by lazy {
        ArabicTextRepositoryImpl(context = this)
    }

    /**
     * Audio playback and on-demand download for ayat recitation clips.
     * Each call to [AudioRepositoryImpl] uses a fresh [android.media.MediaPlayer].
     */
    val audioRepository: AudioRepository by lazy {
        AudioRepositoryImpl(context = this)
    }

    /**
     * Firebase Authentication — Google Sign-In.
     *
     * IMPORTANT: Replace the webClientId string with your actual OAuth 2.0 Web Client ID
     * from the Firebase console (google-services.json → client/oauth_client/client_id
     * where client_type == 3).
     */
    val authRepository: AuthRepository by lazy {
        FirebaseAuthRepositoryImpl(
            webClientId = getString(R.string.default_web_client_id)
        )
    }

    /**
     * Firestore sync layer — uploads bookmarks/favorites and listens for remote changes.
     */
    val syncRepository: SyncRepository by lazy {
        FirestoreSyncRepositoryImpl(appScope = appScope)
    }

    /**
     * Play Asset Delivery manager for page images, bbox.json, and translation packs.
     * Used by [SetupViewModel] to drive the first-run download flow.
     */
    val assetPackRepository: AssetPackRepository by lazy {
        AssetPackRepositoryImpl(this)
    }
}
