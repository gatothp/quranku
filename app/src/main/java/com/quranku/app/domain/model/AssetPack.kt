package com.quranku.app.domain.model

/**
 * Runtime state of a Play Asset Delivery pack.
 *
 * Maps to AssetPackStatus constants from the PAD SDK, but expressed in
 * domain terms so the UI layer has no compile-time dependency on play-core.
 */
sealed interface PackDownloadState {

    /** Pack is not on-device; no download is in progress. */
    data object NotInstalled : PackDownloadState

    /** Download has been queued but not yet started (or waiting for WiFi / confirmation). */
    data object Pending : PackDownloadState

    /**
     * Pack is actively transferring from Play servers.
     *
     * [progress] is 0f–1f; falls back to 0f when total size is not yet known.
     */
    data class Downloading(
        val bytesDownloaded: Long = 0L,
        val totalBytes: Long = 0L,
    ) : PackDownloadState {
        val progress: Float
            get() = if (totalBytes > 0) bytesDownloaded / totalBytes.toFloat() else 0f
    }

    /** Pack is installed and assets are accessible via [AssetPackRepository.assetsPackPath]. */
    data object Installed : PackDownloadState

    /**
     * Download failed.
     *
     * [errorCode] corresponds to [AssetPackErrorCode] from the play-core library;
     * use 0 when the specific code is unavailable.
     */
    data class Failed(val errorCode: Int = 0) : PackDownloadState
}

/**
 * A translation asset pack that the user may download.
 *
 * @param packName PAD module name; must match the Gradle submodule / asset-pack directory.
 * @param languageCode BCP 47 language tag used at runtime to select the translation file.
 * @param displayName Human-readable name shown in the setup checklist.
 * @param sizeLabel Approximate download size (e.g. "~2 MB"); update once packs are built.
 */
data class TranslationOption(
    val packName: String,
    val languageCode: String,
    val displayName: String,
    val sizeLabel: String,
)
