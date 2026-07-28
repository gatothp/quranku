package com.quranku.app.domain.model

/**
 * Supported Quran reciters available from everyayah.com.
 *
 * Each entry maps a human-readable display name to the URL directory segment used
 * to construct audio download URLs.
 *
 * URL format: https://everyayah.com/data/{urlKey}/{SSS}{AAA}.mp3
 *   SSS = zero-padded surat number (3 digits)
 *   AAA = zero-padded ayat number (3 digits)
 *
 * Entries are ordered alphabetically by display name.
 */
enum class ReciterOption(
    val displayName: String,
    val urlKey: String,
) {
    HUSSARY("Mahmoud K. Al-Hussary", "Husary_128kbps"),
    ALAFASY("Mishary Rashid Alafasy", "Alafasy_128kbps"),
    MINSHAWI("Muhammad S. Al-Minshawi", "Minshawy_Murattal_128kbps"),
    GHAMADI("Saad al-Ghamdi", "Ghamadi_40kbps"),
}

/**
 * Identifies a single ayat audio clip.
 */
data class AyatAudioRef(
    val surat: Int,  // 1..114
    val ayat: Int,   // >= 1
    val reciter: ReciterOption,
) {
    /** Constructs the remote download URL for this clip. */
    fun remoteUrl(): String {
        val sss = surat.toString().padStart(3, '0')
        val aaa = ayat.toString().padStart(3, '0')
        return "https://everyayah.com/data/${reciter.urlKey}/${sss}${aaa}.mp3"
    }

    /** Returns a stable filename used for local caching. */
    fun localFileName(): String {
        val sss = surat.toString().padStart(3, '0')
        val aaa = ayat.toString().padStart(3, '0')
        return "${reciter.urlKey}_${sss}${aaa}.mp3"
    }
}

/**
 * The playback state exposed by [AudioViewModel] for single-ayat play.
 */
sealed interface AudioPlaybackState {
    /** No audio is active. */
    data object Idle : AudioPlaybackState

    /** Downloading audio for [ref] from the network. */
    data class Downloading(val ref: AyatAudioRef) : AudioPlaybackState

    /** Audio for [ref] is currently playing. */
    data class Playing(val ref: AyatAudioRef) : AudioPlaybackState

    /** Playback finished or was stopped. */
    data object Stopped : AudioPlaybackState

    /** An error occurred while downloading or playing. */
    data class Error(val message: String) : AudioPlaybackState
}

// ── Range playback ────────────────────────────────────────────────────────────

/**
 * Configuration for a continuous range playback session.
 *
 * @param fromSurat  Starting surat number (1–114).
 * @param fromAyat   Starting ayat within [fromSurat].
 * @param toSurat    Ending surat number (1–114, ≥ fromSurat).
 * @param toAyat     Ending ayat within [toSurat].
 * @param loopCount  Number of full-range repetitions. 0 = infinite loop.
 */
data class RangePlaybackConfig(
    val fromSurat: Int,
    val fromAyat: Int,
    val toSurat: Int,
    val toAyat: Int,
    val loopCount: Int,   // 0 = ∞
)

/**
 * Live state of an ongoing range playback session, exposed by [AudioViewModel].
 */
sealed interface RangePlaybackState {
    /** No range session is active. */
    data object Idle : RangePlaybackState

    /**
     * A range session is running.
     *
     * @param config        The original configuration.
     * @param currentSurat  Surat currently being played.
     * @param currentAyat   Ayat currently being played.
     * @param currentLoop   1-based loop index (always 1 when [config.loopCount] == 0).
     * @param isDownloading True while the next clip is being fetched.
     */
    data class Playing(
        val config: RangePlaybackConfig,
        val currentSurat: Int,
        val currentAyat: Int,
        val currentLoop: Int,
        val isDownloading: Boolean = false,
    ) : RangePlaybackState

    /** The range finished all loops normally. */
    data object Finished : RangePlaybackState

    /** An error interrupted the range session. */
    data class Error(val message: String) : RangePlaybackState
}
