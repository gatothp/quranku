package com.quranku.app.data

import android.content.Context
import com.quranku.app.domain.repository.ArabicTextRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Loads the Uthmani Arabic text for every ayat from the bundled `arabic.json` asset.
 *
 * JSON format:
 * ```json
 * [
 *   { "id": 1, "verse_key": "1:1", "text_uthmani": "بِسْمِ اللَّهِ ..." },
 *   ...
 * ]
 * ```
 *
 * The file is parsed once on first access and cached in a [Map] keyed by
 * (surat, ayat) pairs for O(1) lookup thereafter.
 */
class ArabicTextRepositoryImpl(
    private val context: Context
) : ArabicTextRepository {

    /** Maps (surat, ayat) → Uthmani text. Null until [load] is called. */
    @Volatile
    private var cache: Map<Pair<Int, Int>, String>? = null
    private val mutex = Mutex()

    override suspend fun load() {
        if (cache != null) return
        mutex.withLock {
            if (cache != null) return
            cache = parseJson()
        }
    }

    override suspend fun arabicText(surat: Int, ayat: Int): String? {
        load()
        return cache?.get(Pair(surat, ayat))
    }

    private suspend fun parseJson(): Map<Pair<Int, Int>, String> =
        withContext(Dispatchers.IO) {
            val json = context.assets.open("arabic.json").bufferedReader().use { it.readText() }
            // File is {"verses":[...]} — unwrap the top-level object first
            val root = org.json.JSONObject(json)
            val array = root.getJSONArray("verses")
            val map = HashMap<Pair<Int, Int>, String>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val verseKey = obj.getString("verse_key")   // e.g. "2:255"
                val text = obj.getString("text_uthmani")
                val colonIdx = verseKey.indexOf(':')
                if (colonIdx < 0) continue
                val surat = verseKey.substring(0, colonIdx).toIntOrNull() ?: continue
                val ayat  = verseKey.substring(colonIdx + 1).toIntOrNull() ?: continue
                map[Pair(surat, ayat)] = text
            }
            map
        }
}
