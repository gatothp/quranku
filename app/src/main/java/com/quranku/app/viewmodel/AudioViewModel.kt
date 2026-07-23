package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.AyatAudioRef
import com.quranku.app.domain.model.AudioPlaybackState
import com.quranku.app.domain.model.RangePlaybackConfig
import com.quranku.app.domain.model.RangePlaybackState
import com.quranku.app.domain.model.ReciterOption
import com.quranku.app.domain.repository.AudioRepository
import com.quranku.app.domain.repository.QuranIndexRepository
import com.quranku.app.domain.repository.SettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Manages single-ayat and range audio playback.
 *
 * ## Single-ayat playback
 * [playAyat] plays one clip, toggling stop if the same ayat is tapped again.
 * State is exposed via [playbackState].
 *
 * ## Range playback
 * [playRange] sequentially plays every ayat in a [RangePlaybackConfig] and loops
 * the full sequence [RangePlaybackConfig.loopCount] times (0 = infinite).
 * State (current surat/ayat/loop) is exposed via [rangePlaybackState].
 * [stopRange] cancels an active range session.
 */
class AudioViewModel(
    private val audioRepository: AudioRepository,
    private val settingsRepository: SettingsRepository,
    private val indexRepository: QuranIndexRepository,
) : ViewModel() {

    // ── Single-ayat state ─────────────────────────────────────────────────────

    private val _playbackState = MutableStateFlow<AudioPlaybackState>(AudioPlaybackState.Idle)

    /** Observable playback state for single-ayat play. */
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    // ── Range playback state ──────────────────────────────────────────────────

    private val _rangePlaybackState = MutableStateFlow<RangePlaybackState>(RangePlaybackState.Idle)

    /** Observable state for an active range playback session. */
    val rangePlaybackState: StateFlow<RangePlaybackState> = _rangePlaybackState.asStateFlow()

    /** Coroutine job driving the current range session; null when idle. */
    private var rangeJob: Job? = null

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Plays the audio for a single ayat using the currently selected reciter.
     *
     * If the same ayat is already playing, stops it (toggle). Any active range
     * session is stopped first.
     */
    fun playAyat(surat: Int, ayat: Int) {
        val current = _playbackState.value
        if (current is AudioPlaybackState.Playing &&
            current.ref.surat == surat && current.ref.ayat == ayat) {
            stopPlayback()
            return
        }
        stopRange()

        viewModelScope.launch {
            val reciter = resolveReciter()
            val ref = AyatAudioRef(surat = surat, ayat = ayat, reciter = reciter)
            audioRepository.play(
                ref           = ref,
                onDownloading = { _playbackState.value = AudioPlaybackState.Downloading(ref) },
                onPlaying     = { _playbackState.value = AudioPlaybackState.Playing(ref) },
                onFinished    = { _playbackState.value = AudioPlaybackState.Stopped },
                onError       = { msg -> _playbackState.value = AudioPlaybackState.Error(msg) },
            )
        }
    }

    /**
     * Starts a sequential range playback session.
     *
     * Any previously active range session or single-ayat playback is stopped first.
     * The session walks every ayat from [config.fromSurat]/[config.fromAyat] through
     * [config.toSurat]/[config.toAyat] in Quran order and repeats the entire sequence
     * [config.loopCount] times (0 = infinite loop).
     *
     * Ayats that span multiple surat are handled correctly: after the last ayat of
     * [fromSurat] the session advances to surat+1 ayat 1, continuing until it reaches
     * [toSurat]/[toAyat].
     */
    fun playRange(config: RangePlaybackConfig) {
        stopRange()
        stopPlayback()

        rangeJob = viewModelScope.launch {
            val reciter = resolveReciter()

            // Build a flat ordered list of all (surat, ayat) pairs in the range
            val ayats = buildRangeAyats(config)
            if (ayats.isEmpty()) {
                _rangePlaybackState.value = RangePlaybackState.Error("Invalid range: no ayats found.")
                return@launch
            }

            val totalLoops = if (config.loopCount == 0) Int.MAX_VALUE else config.loopCount
            var loop = 1

            outer@ while (loop <= totalLoops) {
                for ((surat, ayat) in ayats) {
                    // Update current progress
                    _rangePlaybackState.value = RangePlaybackState.Playing(
                        config = config,
                        currentSurat = surat,
                        currentAyat = ayat,
                        currentLoop = loop,
                        isDownloading = false,
                    )

                    val ref = AyatAudioRef(surat = surat, ayat = ayat, reciter = reciter)
                    var playError: String? = null
                    var finished = false

                    // Use a simple suspend-style handoff via a CompletableDeferred
                    val deferred = kotlinx.coroutines.CompletableDeferred<Unit>()

                    audioRepository.play(
                        ref           = ref,
                        onDownloading = {
                            _rangePlaybackState.value = RangePlaybackState.Playing(
                                config = config,
                                currentSurat = surat,
                                currentAyat = ayat,
                                currentLoop = loop,
                                isDownloading = true,
                            )
                        },
                        onPlaying = {
                            _rangePlaybackState.value = RangePlaybackState.Playing(
                                config = config,
                                currentSurat = surat,
                                currentAyat = ayat,
                                currentLoop = loop,
                                isDownloading = false,
                            )
                        },
                        onFinished = {
                            finished = true
                            deferred.complete(Unit)
                        },
                        onError = { msg ->
                            playError = msg
                            deferred.complete(Unit)
                        },
                    )

                    // Wait for this clip to finish (or error)
                    deferred.await()

                    // Check if range was cancelled externally
                    if (!coroutineContext[kotlinx.coroutines.Job]!!.isActive) break@outer

                    if (playError != null) {
                        _rangePlaybackState.value = RangePlaybackState.Error(playError!!)
                        return@launch
                    }
                }
                loop++
            }

            _rangePlaybackState.value = RangePlaybackState.Finished
        }
    }

    /**
     * Stops the active range session and resets [rangePlaybackState] to Idle.
     */
    fun stopRange() {
        rangeJob?.cancel()
        rangeJob = null
        audioRepository.stop()
        _rangePlaybackState.value = RangePlaybackState.Idle
    }

    /**
     * Stops any single-ayat playback and resets [playbackState] to Idle.
     */
    fun stopPlayback() {
        audioRepository.stop()
        _playbackState.value = AudioPlaybackState.Idle
    }

    /**
     * Clears an error state in [playbackState] after it has been shown.
     */
    fun clearError() {
        if (_playbackState.value is AudioPlaybackState.Error) {
            _playbackState.value = AudioPlaybackState.Idle
        }
    }

    /**
     * Clears an error in [rangePlaybackState] after it has been shown.
     */
    fun clearRangeError() {
        if (_rangePlaybackState.value is RangePlaybackState.Error) {
            _rangePlaybackState.value = RangePlaybackState.Idle
        }
    }

    override fun onCleared() {
        super.onCleared()
        rangeJob?.cancel()
        audioRepository.release()
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private suspend fun resolveReciter(): ReciterOption {
        val key = settingsRepository.reciterKey.first()
        return ReciterOption.entries.firstOrNull { it.urlKey == key } ?: ReciterOption.ALAFASY
    }

    /**
     * Builds a flat, ordered list of (surat, ayat) pairs covering the range.
     *
     * Handles single-surat ranges and multi-surat spans correctly. Uses [indexRepository]
     * to find the max ayat of each surat so we know when to advance to the next surat.
     */
    private fun buildRangeAyats(config: RangePlaybackConfig): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()

        var surat = config.fromSurat
        var ayat = config.fromAyat

        while (surat < config.toSurat ||
            (surat == config.toSurat && ayat <= config.toAyat)) {

            result.add(surat to ayat)

            val maxAyat = indexRepository.maxAyat(surat)
            if (ayat < maxAyat) {
                ayat++
            } else {
                // Move to the next surat
                surat++
                ayat = 1
            }

            // Safety guard against malformed index data
            if (result.size > 10_000) break
        }

        return result
    }
}
