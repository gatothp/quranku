package com.quranku.app.domain.repository

import com.quranku.app.domain.model.PackDownloadState
import com.quranku.app.domain.model.TranslationOption
import kotlinx.coroutines.flow.Flow

/**
 * Abstraction over Play Asset Delivery.
 *
 * Two asset pack categories are defined:
 *
 * **Quran assets** (fast-follow pack, mandatory)
 * - Page images (1–604) + bbox.json
 * - Downloaded automatically right after installation; always required.
 *
 * **Translation packs** (on-demand, one per language)
 * - At least one must be installed before the user can read the Quran.
 * - Additional packs can be downloaded later from Settings.
 *
 * All file access goes through the path helpers ([assetsPackPath], [translationPackPath])
 * so the rest of the app remains unaware of the PAD filesystem layout.
 */
interface AssetPackRepository {

    /** All translation packs available for download, in display order. */
    val availableTranslations: List<TranslationOption>

    // ── Reactive state ────────────────────────────────────────────────────────

    /** Live download/install state of the mandatory Quran assets pack. */
    val assetsPackState: Flow<PackDownloadState>

    /**
     * Live state of a specific translation pack.
     *
     * @param packName Must be one of the [availableTranslations] pack names.
     */
    fun translationPackState(packName: String): Flow<PackDownloadState>

    // ── Download triggers ─────────────────────────────────────────────────────

    /**
     * Request the mandatory assets pack download.
     *
     * For fast-follow packs this is usually a no-op after installation, but calling it
     * explicitly guarantees the download is queued in environments where fast-follow
     * did not fire automatically (e.g. sideloaded builds, low-storage devices).
     *
     * This function returns as soon as the fetch request is accepted; actual progress
     * is reported via [assetsPackState].
     */
    suspend fun downloadAssetsPack()

    /**
     * Request a translation pack download.
     *
     * Returns when the fetch request is accepted; progress via [translationPackState].
     */
    suspend fun downloadTranslation(packName: String)

    // ── File path accessors ───────────────────────────────────────────────────

    /**
     * Root directory of the installed assets pack (images + bbox.json).
     *
     * Returns `null` when the pack is not yet installed.
     * Callers append relative paths such as `images/001.webp` to this prefix.
     */
    fun assetsPackPath(): String?

    /**
     * Root directory of an installed translation pack.
     *
     * Returns `null` when the specified pack is not installed.
     */
    fun translationPackPath(packName: String): String?

    // ── One-shot queries ──────────────────────────────────────────────────────

    /** Returns `true` if the mandatory assets pack is fully installed. */
    suspend fun areAssetsInstalled(): Boolean

    /** Returns `true` if at least one translation pack is fully installed. */
    suspend fun isAnyTranslationInstalled(): Boolean
}
