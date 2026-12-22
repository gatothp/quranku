package com.quranku.app.data

import android.content.Context
import com.quranku.app.domain.model.AyatBbox
import com.quranku.app.domain.repository.BboxRepository
import org.json.JSONObject

/**
 * Asset-backed implementation of [BboxRepository].
 *
 * On first access the bbox data is loaded and cached for the lifetime of the process.
 *
 * **Source priority:**
 * 1. Play Asset Delivery pack (`{packPath}/bbox.json`) — used in production when the
 *    `quran_assets` pack is installed. [packPathProvider] returns the pack's assets root.
 * 2. Bundled assets (`assets/files/bbox.json`) — fallback for development builds that run
 *    without a locally installed PAD pack.
 *
 * JSON format:
 * ```json
 * {
 *   "page1": [ { "id": 1, "x": 0, "y": 0, "width": 100, "height": 50, "surat": 1, "ayat": 1 }, ... ],
 *   "page2": [ ... ],
 *   ...
 * }
 * ```
 *
 * On any I/O or parse error the index is set to an empty map and no exception propagates
 * to the caller (Requirement 1.2).
 *
 * Requirements: 1.1, 1.2, 1.3, 2.3, 2.4
 */
class BboxRepositoryImpl(
    private val context: Context,
    private val packPathProvider: () -> String? = { null },
) : BboxRepository {

    /** Cached index: page number (1-based) → list of AyatBbox records. Null until first access. */
    @Volatile
    private var index: Map<Int, List<AyatBbox>>? = null

    /**
     * Returns all [AyatBbox] records for the given [page] (1-based).
     * Returns an empty list for pages outside 1–604 or pages with no entries.
     *
     * Requirements: 2.3, 2.4
     */
    override fun bboxesForPage(page: Int): List<AyatBbox> {
        if (page < 1 || page > 604) return emptyList()
        ensureLoaded()
        return index?.get(page) ?: emptyList()
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Loads and parses bbox.json on first call; subsequent calls are no-ops.
     * Thread-safe via double-checked locking on [index].
     *
     * Requirements: 1.2, 1.3
     */
    @Synchronized
    private fun ensureLoaded() {
        if (index != null) return
        index = try {
            val packPath = packPathProvider()
            val json = if (packPath != null) {
                // Production: read from installed PAD pack
                java.io.File("$packPath/${AssetPackRepositoryImpl.PACK_FILE_BBOX}").readText()
            } else {
                // Development fallback: read from bundled assets
                context.assets.open("files/mushaf/madinah_v2/bbox.json").bufferedReader().use { it.readText() }
            }
            parseBboxJson(json)
        } catch (_: Exception) {
            // Any I/O or parse exception → empty index (Requirement 1.2)
            emptyMap()
        }
    }

    /**
     * Parses the bbox.json string into a map of page number → list of [AyatBbox].
     *
     * The top-level object has keys of the form `"pageN"` where N is the page number.
     * Each value is a JSON array of bbox objects with fields: id, x, y, width, height, surat, ayat.
     *
     * Any malformed entry is skipped; the rest of the data is still returned.
     */
    private fun parseBboxJson(json: String): Map<Int, List<AyatBbox>> {
        val result = mutableMapOf<Int, MutableList<AyatBbox>>()
        val root = JSONObject(json)
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            // Key format: "pageN" — extract the numeric part
            val pageNumber = key.removePrefix("page").toIntOrNull() ?: continue
            if (pageNumber < 1 || pageNumber > 604) continue

            val array = try { root.getJSONArray(key) } catch (_: Exception) { continue }
            val bboxList = mutableListOf<AyatBbox>()
            for (i in 0 until array.length()) {
                val obj = try { array.getJSONObject(i) } catch (_: Exception) { continue }
                val bbox = try {
                    AyatBbox(
                        id     = obj.getInt("id"),
                        x      = obj.getInt("x"),
                        y      = obj.getInt("y"),
                        width  = obj.getInt("width"),
                        height = obj.getInt("height"),
                        surat  = obj.getInt("surat"),
                        ayat   = obj.getInt("ayat")
                    )
                } catch (_: Exception) {
                    continue  // skip malformed entries
                }
                bboxList.add(bbox)
            }
            if (bboxList.isNotEmpty()) {
                result[pageNumber] = bboxList
            }
        }
        return result
    }
}
