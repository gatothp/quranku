package com.quranku.app.data

import android.content.Context
import android.media.MediaPlayer
import com.quranku.app.domain.model.AyatAudioRef
import com.quranku.app.domain.repository.AudioRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads Quran ayat audio clips on-demand and caches them in the app's internal
 * files directory under `audio/`.
 *
 * Playback is handled by [android.media.MediaPlayer].
 *
 * Thread safety: all MediaPlayer interactions happen on the main thread (posted via
 * [android.os.Handler]) while the download runs on an IO dispatcher.
 */
class AudioRepositoryImpl(
    private val context: Context,
) : AudioRepository {

    private val cacheDir: File = File(context.filesDir, "audio").also { it.mkdirs() }

    @Volatile private var mediaPlayer: MediaPlayer? = null
    @Volatile private var stopped = false

    override suspend fun play(
        ref: AyatAudioRef,
        onDownloading: () -> Unit,
        onPlaying: () -> Unit,
        onFinished: () -> Unit,
        onError: (String) -> Unit,
    ) {
        // Stop anything currently playing
        stop()
        stopped = false

        val localFile = File(cacheDir, ref.localFileName())

        // Download if not cached
        if (!localFile.exists()) {
            onDownloading()
            try {
                withContext(Dispatchers.IO) {
                    downloadTo(ref.remoteUrl(), localFile)
                }
            } catch (e: Exception) {
                localFile.delete() // clean up partial download
                onError("Could not download audio: ${e.message ?: "unknown error"}")
                return
            }
        }

        if (stopped) {
            onFinished()
            return
        }

        // Play the cached file on the main thread
        withContext(Dispatchers.Main) {
            try {
                val player = MediaPlayer().also { mediaPlayer = it }
                player.setDataSource(localFile.absolutePath)
                player.setOnPreparedListener {
                    if (!stopped) {
                        onPlaying()
                        it.start()
                    } else {
                        it.release()
                        mediaPlayer = null
                        onFinished()
                    }
                }
                player.setOnCompletionListener {
                    it.release()
                    mediaPlayer = null
                    onFinished()
                }
                player.setOnErrorListener { mp, what, extra ->
                    mp.release()
                    mediaPlayer = null
                    onError("Playback error ($what/$extra)")
                    true
                }
                player.prepareAsync()
            } catch (e: Exception) {
                mediaPlayer?.release()
                mediaPlayer = null
                onError("Could not play audio: ${e.message ?: "unknown error"}")
            }
        }
    }

    override fun stop() {
        stopped = true
        try {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        } catch (_: Exception) { /* ignore errors during stop */ }
        mediaPlayer = null
    }

    override fun release() {
        stop()
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Downloads [urlString] to [dest], writing atomically via a temp file.
     * Throws [java.io.IOException] on HTTP errors or network failures.
     */
    private fun downloadTo(urlString: String, dest: File) {
        val tmp = File(dest.parent, "${dest.name}.tmp")
        val url = URL(urlString)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout    = 30_000
            requestMethod  = "GET"
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw java.io.IOException("HTTP $code for $urlString")
            }
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output)
                }
            }
            tmp.renameTo(dest)
        } finally {
            conn.disconnect()
            if (tmp.exists()) tmp.delete()
        }
    }
}
