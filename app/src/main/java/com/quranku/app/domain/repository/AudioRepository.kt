package com.quranku.app.domain.repository

import com.quranku.app.domain.model.AyatAudioRef

/**
 * Provides audio playback for individual ayat clips.
 *
 * Clips are downloaded on-demand from everyayah.com and cached locally so that
 * subsequent plays do not require network access.
 *
 * Implementations must release any held [android.media.MediaPlayer] when [release] is called.
 */
interface AudioRepository {

    /**
     * Plays the audio clip identified by [ref].
     *
     * - If a local cache file already exists: plays it immediately.
     * - Otherwise: downloads the clip from [AyatAudioRef.remoteUrl], caches it, then plays.
     *
     * Calls [onDownloading] while the network request is in flight.
     * Calls [onPlaying] when playback begins.
     * Calls [onFinished] when playback completes naturally or is stopped.
     * Calls [onError] with a human-readable message on any failure.
     *
     * Any in-progress playback is stopped before starting the new clip.
     */
    suspend fun play(
        ref: AyatAudioRef,
        onDownloading: () -> Unit = {},
        onPlaying: () -> Unit = {},
        onFinished: () -> Unit = {},
        onError: (String) -> Unit = {},
    )

    /**
     * Stops any currently playing or downloading audio.
     * Silently no-ops when nothing is active.
     */
    fun stop()

    /**
     * Releases all held resources (MediaPlayer, etc.).
     * Must be called when the owning scope is destroyed.
     */
    fun release()
}
