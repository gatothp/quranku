package com.quranku.app.data

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.quranku.app.viewmodel.VoiceSearchState

/**
 * Android-facing controller that owns the [SpeechRecognizer] lifecycle for Indonesian
 * voice search (Phase 1).
 *
 * Usage lifecycle:
 * 1. Create with the Activity/Composable context (application context is used internally).
 * 2. Call [isAvailable] to decide whether to show the microphone button.
 * 3. Call [startListening] to begin a recognition session.
 * 4. Call [cancel] when the user dismisses the listening state.
 * 5. Call [release] when the owning screen is destroyed (e.g. DisposableEffect.onDispose).
 *
 * All public methods must be called on the **main thread** only.
 * [SpeechRecognizer] is created lazily — only on the first [startListening] call.
 *
 * Design: files/designs/09-search-by-audio.md §5, §6
 */
class VoiceSearchController(context: Context) {

    // Always hold application context to avoid leaking the host Activity.
    private val appContext: Context = context.applicationContext

    private var recognizer: SpeechRecognizer? = null

    // Guards against late result/error callbacks arriving after the user has canceled
    // or after [release] was called.
    private var sessionCanceled = false

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Returns true when the platform has a speech recognition service available.
     * When false, the microphone button should be hidden or disabled.
     */
    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(appContext)

    /**
     * Starts a speech recognition session using the given [locale].
     *
     * Pass the locale derived from the active translation language via
     * [localeForTranslationLanguage]. If a previous session is still active it is
     * destroyed first so that only one session is ever running at a time.
     *
     * [onStateChanged] is invoked on state transitions (always on the main thread).
     * [onResult] is invoked with the best recognized phrase, trimmed.
     * Neither callback fires after [cancel] or [release].
     */
    fun startListening(
        locale: String,
        onStateChanged: (VoiceSearchState) -> Unit,
        onResult: (String) -> Unit,
    ) {
        // Destroy any previous instance to avoid leaks / duplicate sessions.
        recognizer?.destroy()
        sessionCanceled = false

        recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(buildListener(onStateChanged, onResult))
            startListening(buildIntent(locale))
        }
        // Optimistically enter Listening state; onReadyForSpeech will confirm.
        onStateChanged(VoiceSearchState.Listening)
    }

    /**
     * Cancels the active recognition session.
     *
     * No result or error callback will fire after this call. The UI caller is responsible
     * for updating the voice state to [VoiceSearchState.Idle].
     */
    fun cancel() {
        sessionCanceled = true
        recognizer?.cancel()
    }

    /**
     * Releases all resources. Must be called when the owning screen is destroyed.
     */
    fun release() {
        sessionCanceled = true
        recognizer?.destroy()
        recognizer = null
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun buildIntent(locale: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
    }

    private fun buildListener(
        onStateChanged: (VoiceSearchState) -> Unit,
        onResult: (String) -> Unit,
    ): RecognitionListener = object : RecognitionListener {

        override fun onReadyForSpeech(params: Bundle?) {
            if (sessionCanceled) return
            onStateChanged(VoiceSearchState.Listening)
        }

        override fun onEndOfSpeech() {
            if (sessionCanceled) return
            onStateChanged(VoiceSearchState.Processing)
        }

        override fun onResults(results: Bundle?) {
            if (sessionCanceled) return
            val phrases = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = phrases?.firstOrNull()?.trim().orEmpty()
            if (best.isEmpty()) {
                onStateChanged(VoiceSearchState.Error(ERROR_NO_MATCH))
            } else {
                onStateChanged(VoiceSearchState.Idle)
                onResult(best)
            }
        }

        override fun onError(error: Int) {
            if (sessionCanceled) return
            onStateChanged(VoiceSearchState.Error(mapError(error)))
        }

        // ── Unused callbacks (required by the interface) ──────────────────
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onPartialResults(partialResults: Bundle?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun mapError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT          -> ERROR_NO_MATCH
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER                  -> ERROR_NETWORK
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> ERROR_PERMISSION
        12, 13                                         -> ERROR_LANGUAGE
        // 12 = ERROR_LANGUAGE_NOT_SUPPORTED (API 31+)
        // 13 = ERROR_LANGUAGE_UNAVAILABLE   (API 31+)
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY         -> ERROR_BUSY
        else                                           -> ERROR_GENERIC
    }

    companion object {
        /** Error-key constants — resolved to Indonesian string resources in the UI layer. */
        const val ERROR_NO_MATCH   = "VOICE_ERROR_NO_MATCH"
        const val ERROR_NETWORK    = "VOICE_ERROR_NETWORK"
        const val ERROR_PERMISSION = "VOICE_ERROR_PERMISSION"
        const val ERROR_LANGUAGE   = "VOICE_ERROR_LANGUAGE"
        const val ERROR_BUSY       = "VOICE_ERROR_BUSY"
        const val ERROR_GENERIC    = "VOICE_ERROR_GENERIC"

        /**
         * Maps a translation language code (as stored in [SettingsRepository.translationLanguage])
         * to a BCP-47 locale tag for speech recognition.
         *
         * | Language code | BCP-47 locale | Recognition language    |
         * |---------------|---------------|-------------------------|
         * | `"id"`        | `"id-ID"`     | Bahasa Indonesia        |
         * | `"en"`        | `"en-US"`     | English (United States) |
         * | other         | `"id-ID"`     | fallback to Indonesian  |
         */
        fun localeForTranslationLanguage(language: String): String = when (language) {
            "en" -> "en-US"
            else -> "id-ID"
        }
    }
}
