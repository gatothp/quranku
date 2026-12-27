package com.quranku.app.data

import android.content.Context
import com.quranku.app.BuildConfig
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import com.google.android.play.core.assetpacks.AssetPackState
import com.google.android.play.core.assetpacks.AssetPackStateUpdateListener
import com.google.android.play.core.assetpacks.model.AssetPackStatus
import com.google.android.gms.tasks.Task
import com.quranku.app.domain.model.PackDownloadState
import com.quranku.app.domain.model.TranslationOption
import com.quranku.app.domain.repository.AssetPackRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Play Asset Delivery implementation of [AssetPackRepository].
 *
 * Asset pack module names (must match Gradle submodule directory names):
 *  - [PACK_QURAN_ASSETS]   – fast-follow: 602 page images + bbox.json (~120–200 MB)
 *  - [PACK_TRANSLATION_EN] – on-demand:  English translation (~2 MB)
 *  - [PACK_TRANSLATION_ID] – on-demand:  Indonesian translation (~2 MB)
 *
 * Size labels are estimates; update [availableTranslations] once actual packs are built.
 *
 * **Local development note**: when running from Android Studio without an actual Play Store
 * deployment the AssetPackManager returns mock state. All packs appear as NOT_INSTALLED and
 * fetch() calls appear to succeed but never reach COMPLETED. Set up local asset pack testing
 * per the Play Asset Delivery documentation to validate the full flow in development.
 */
class AssetPackRepositoryImpl(private val context: Context) : AssetPackRepository {

    companion object {
        /** Fast-follow pack: Quran page images (1–604) + bbox.json + quran_index.json. */
        const val PACK_QURAN_ASSETS    = "quran_assets"
        /** On-demand pack: English translation (Sahih International). */
        const val PACK_TRANSLATION_EN  = "translation_en"
        /** On-demand pack: Indonesian translation (Kemenag). */
        const val PACK_TRANSLATION_ID  = "translation_id"

        // ── Canonical file layout within every Quran asset pack ───────────────
        //
        // This structure applies to quran_assets and all future style packs
        // (e.g. quran_assets_warsh, quran_assets_indopak, …).
        //
        //   {assetsPath()}/
        //   ├── quran_index.json   – page / surat / juz reference data for this layout
        //   ├── bbox.json          – ayah bounding boxes calibrated for this layout
        //   └── images/
        //       ├── p001.jpg       – page 1 image
        //       ├── p002.jpg
        //       └── …
        //       └── p604.jpg       – page 604 image
        //
        const val PACK_FILE_QURAN_INDEX = "quran_index.json"
        const val PACK_FILE_BBOX        = "bbox.json"
        const val PACK_DIR_IMAGES       = "images"

        /**
         * Relative path to a page image within a pack's assets directory.
         *
         * Example: `packImagePath(42)` → `"images/p042.jpg"`
         */
        fun packImagePath(page: Int): String =
            "$PACK_DIR_IMAGES/p${page.toString().padStart(3, '0')}.jpg"
    }

    private val manager = AssetPackManagerFactory.getInstance(context)

    // ── Debug-build asset detection ───────────────────────────────────────────
    //
    // In debug builds (Android Studio / direct ADB install), Play Asset Delivery
    // is unavailable — AssetPackManager always reports packs as NOT_INSTALLED.
    // The actual files are present in src/debug/assets/ and merged into the APK,
    // so we detect them by checking the asset filesystem instead of PAD.

    private fun debugAssetsInstalled(): Boolean {
        if (!com.quranku.app.BuildConfig.DEBUG) return false
        return try {
            // quran_assets presence: images/ subdirectory in madinah_v2 has files
            (context.assets.list("files/mushaf/madinah_v2/images")?.size ?: 0) > 0
        } catch (_: Exception) { false }
    }

    private fun debugTranslationInstalled(): Boolean {
        if (!com.quranku.app.BuildConfig.DEBUG) return false
        return try {
            // translations.db bundled in debug assets (src/debug/assets/)
            context.assets.open("translations.db").close()
            true
        } catch (_: Exception) { false }
    }

    // ── Available translations (static catalogue) ─────────────────────────────

    override val availableTranslations: List<TranslationOption> = listOf(
        TranslationOption(
            packName     = PACK_TRANSLATION_EN,
            languageCode = "en",
            displayName  = "English — Sahih International",
            sizeLabel    = "~2 MB",
        ),
        TranslationOption(
            packName     = PACK_TRANSLATION_ID,
            languageCode = "id",
            displayName  = "Indonesian — Kemenag",
            sizeLabel    = "~2 MB",
        ),
    )

    // ── Reactive state ────────────────────────────────────────────────────────

    override val assetsPackState: Flow<PackDownloadState> =
        observePack(PACK_QURAN_ASSETS)

    override fun translationPackState(packName: String): Flow<PackDownloadState> =
        observePack(packName)

    // ── Download triggers ─────────────────────────────────────────────────────

    override suspend fun downloadAssetsPack() {
        manager.fetch(listOf(PACK_QURAN_ASSETS)).awaitTask()
    }

    override suspend fun downloadTranslation(packName: String) {
        manager.fetch(listOf(packName)).awaitTask()
    }

    // ── File path accessors ───────────────────────────────────────────────────

    override fun assetsPackPath(): String? =
        manager.getPackLocation(PACK_QURAN_ASSETS)?.assetsPath()

    override fun translationPackPath(packName: String): String? =
        manager.getPackLocation(packName)?.assetsPath()

    // ── One-shot queries ──────────────────────────────────────────────────────

    override suspend fun areAssetsInstalled(): Boolean {
        if (debugAssetsInstalled()) return true
        // Use getPackLocation() as the authoritative check — it is the same API that
        // assetsPackPath() uses at runtime.  getPackStates() can report COMPLETED while
        // getPackLocation() still returns null during the brief transfer phase on a fresh
        // install, which would let setup declare DONE before the files are actually
        // accessible, leading to a FileNotFoundException when the index is loaded.
        return manager.getPackLocation(PACK_QURAN_ASSETS) != null
    }

    override suspend fun isAnyTranslationInstalled(): Boolean {
        if (debugTranslationInstalled()) return true
        return runCatching {
            val packNames = availableTranslations.map { it.packName }
            val states = manager.getPackStates(packNames).awaitTask()
            states.packStates().values.any { it.status() == AssetPackStatus.COMPLETED }
        }.getOrDefault(false)
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Returns a cold [Flow] that emits the current state of [packName] immediately,
     * then continues emitting on every PAD status update until the collector cancels.
     *
     * The listener is registered before the initial query to avoid a race where a
     * status change arrives between the query response and listener registration.
     */
    private fun observePack(packName: String): Flow<PackDownloadState> = callbackFlow {
        // The listener fires once per updated pack with its individual AssetPackState.
        val listener = object : AssetPackStateUpdateListener {
            override fun onStateUpdate(packState: AssetPackState) {
                if (packState.name() == packName) {
                    trySend(packState.toPackDownloadState())
                }
            }
        }
        manager.registerListener(listener)

        // Emit current state immediately via the batch query
        runCatching {
            val states = manager.getPackStates(listOf(packName)).awaitTask()
            val packState = states.packStates()[packName]
            trySend(packState?.toPackDownloadState() ?: PackDownloadState.NotInstalled)
        }.onFailure {
            trySend(PackDownloadState.NotInstalled)
        }

        awaitClose { manager.unregisterListener(listener) }
    }
}

// ── Extension helpers ─────────────────────────────────────────────────────────

/**
 * Coroutine-friendly Task await.
 *
 * Uses [suspendCancellableCoroutine] rather than the play-services KTX extension
 * to avoid an extra transitive dependency; Firebase already provides play-services-base
 * which makes [Task] available on the classpath.
 */
private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result -> cont.resume(result) }
    addOnFailureListener { e -> cont.resumeWithException(e) }
}

/** Maps an [AssetPackState] to its domain [PackDownloadState] equivalent. */
private fun AssetPackState.toPackDownloadState(): PackDownloadState = when (status()) {
    AssetPackStatus.COMPLETED                  -> PackDownloadState.Installed
    AssetPackStatus.DOWNLOADING,
    AssetPackStatus.TRANSFERRING               -> PackDownloadState.Downloading(
        bytesDownloaded = bytesDownloaded(),
        totalBytes      = totalBytesToDownload(),
    )
    AssetPackStatus.PENDING,
    AssetPackStatus.WAITING_FOR_WIFI,
    AssetPackStatus.REQUIRES_USER_CONFIRMATION -> PackDownloadState.Pending
    AssetPackStatus.FAILED                     -> PackDownloadState.Failed(errorCode = errorCode())
    AssetPackStatus.CANCELED,
    AssetPackStatus.NOT_INSTALLED              -> PackDownloadState.NotInstalled
    else                                       -> PackDownloadState.NotInstalled
}
