package com.quranku.app.domain

import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import org.json.JSONObject

/**
 * Pure, stateless index builder extracted from the repository implementation so it can be
 * unit- and property-tested on the JVM without an Android Context.
 *
 * Parses the `quran_index.json` format:
 * ```json
 * {
 *   "suratRows": [ { "suratName": "...", "startAyat": n, "endAyat": n, "page": n }, … ],
 *   "juzPages":  [ { "juzNumber": n, "firstPage": n }, … ]
 * }
 * ```
 * and produces the fully built [QuranIndex].
 */
object QuranIndexBuilder {

    /**
     * Parses [jsonText] and builds all five indices.
     *
     * @throws org.json.JSONException   if the JSON is malformed
     * @throws IllegalArgumentException if the data does not meet basic expectations
     */
    fun buildFromJson(jsonText: String): QuranIndex {
        val root = JSONObject(jsonText)

        // ── Parse surat rows ─────────────────────────────────────────────────

        data class SuratPageRowRaw(
            val suratName: String,
            val startAyat: Int,
            val endAyat: Int,
            val page: Int
        )

        val suratRowsJson = root.getJSONArray("suratRows")
        val suratRows = ArrayList<SuratPageRowRaw>(suratRowsJson.length())
        // Canonical surat order: first appearance of each distinct name
        val suratNameOrder = linkedSetOf<String>()

        for (i in 0 until suratRowsJson.length()) {
            val obj = suratRowsJson.getJSONObject(i)
            val name = obj.getString("suratName")
            suratNameOrder.add(name)
            suratRows.add(
                SuratPageRowRaw(
                    suratName = name,
                    startAyat = obj.getInt("startAyat"),
                    endAyat   = obj.getInt("endAyat"),
                    page      = obj.getInt("page")
                )
            )
        }

        // suratNumber is determined by canonical first-appearance order (1-indexed)
        val suratNameToNumber: Map<String, Int> = suratNameOrder
            .mapIndexed { idx, name -> name to (idx + 1) }
            .toMap()

        // ── Parse juz entries ────────────────────────────────────────────────

        val juzPagesJson = root.getJSONArray("juzPages")
        val juzInfoList = ArrayList<JuzInfo>(juzPagesJson.length())
        for (i in 0 until juzPagesJson.length()) {
            val obj = juzPagesJson.getJSONObject(i)
            juzInfoList.add(
                JuzInfo(number = obj.getInt("juzNumber"), firstPage = obj.getInt("firstPage"))
            )
        }
        juzInfoList.sortBy { it.number }

        // Sorted first-pages array for binary search (parallel to juzInfoList)
        val juzFirstPages = IntArray(juzInfoList.size) { juzInfoList[it].firstPage }

        // ── Build Ayat_Index (ayatToPage) ─────────────────────────────────────
        val ayatToPage = HashMap<AyatRef, Int>(suratRows.size * 10)
        for (row in suratRows) {
            val suratNum = suratNameToNumber[row.suratName] ?: continue
            for (ayat in row.startAyat..row.endAyat) {
                ayatToPage[AyatRef(suratNum, ayat)] = row.page
            }
        }

        // ── Build Page_Ayat_Index (pageToAyats) ───────────────────────────────
        val pageToAyatsMutable = HashMap<Int, MutableList<AyatRef>>(604)
        for ((ref, page) in ayatToPage) {
            pageToAyatsMutable.getOrPut(page) { mutableListOf() }.add(ref)
        }
        val pageToAyats: Map<Int, List<AyatRef>> = pageToAyatsMutable.mapValues { (_, list) ->
            list.sortedWith(compareBy({ it.surat }, { it.ayat }))
        }

        // ── Build juzFolderForPage ─────────────────────────────────────────────
        val juzFolderForPageMap = HashMap<Int, Int>(604)
        for (page in 1..604) {
            val folder = highestJuzForPage(page, juzInfoList, juzFirstPages)
            if (folder >= 1) juzFolderForPageMap[page] = folder
        }

        // ── Build SuratInfo list ──────────────────────────────────────────────
        val suratNumberToFirstPage = HashMap<Int, Int>(114)
        for (row in suratRows) {
            val suratNum = suratNameToNumber[row.suratName] ?: continue
            if (row.startAyat == 1) {
                suratNumberToFirstPage[suratNum] = row.page
            }
        }
        // Fallback for surats not found via startAyat == 1
        for ((_, num) in suratNameToNumber) {
            if (!suratNumberToFirstPage.containsKey(num)) {
                val page = ayatToPage[AyatRef(num, 1)]
                if (page != null) suratNumberToFirstPage[num] = page
            }
        }

        val suratInfoList = suratNameToNumber.entries
            .sortedBy { it.value }
            .mapNotNull { (name, number) ->
                val firstPage = suratNumberToFirstPage[number] ?: return@mapNotNull null
                SuratInfo(number = number, transliteratedName = name, arabicName = name, firstPage = firstPage)
            }

        return QuranIndex(
            surats            = suratInfoList,
            juz               = juzInfoList,
            ayatToPage        = ayatToPage,
            pageToAyats       = pageToAyats,
            juzFolderForPage  = juzFolderForPageMap
        )
    }

    /**
     * Returns the 1-based juz number whose page range contains [page].
     * Defined as the highest juz whose [JuzInfo.firstPage] ≤ [page].
     * Returns -1 when [page] ≤ 0 or no such juz exists.
     */
    fun highestJuzForPage(
        page: Int,
        juzList: List<JuzInfo>,
        firstPages: IntArray = IntArray(juzList.size) { juzList[it].firstPage }
    ): Int {
        if (page <= 0 || juzList.isEmpty()) return -1
        var lo = 0
        var hi = firstPages.size - 1
        var result = -1
        while (lo <= hi) {
            val mid = (lo + hi).ushr(1)
            if (firstPages[mid] <= page) {
                result = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return if (result < 0) -1 else juzList[result].number
    }

    /**
     * Builds the unified Surat/Juz browser list from an already-constructed [QuranIndex].
     *
     * Result: exactly 30 [SuratJuzListItem.JuzHeader] + 114 [SuratJuzListItem.SuratRow]
     * in reading order (juz 1..30 ascending, each juz followed by its surats ascending).
     *
     * Requirement 4.1, 4.3
     */
    fun buildSuratJuzBrowse(index: QuranIndex): List<SuratJuzListItem> {
        val juzSorted = index.juz
        val juzFirstPages = IntArray(juzSorted.size) { juzSorted[it].firstPage }

        val suratsByJuz = HashMap<Int, MutableList<SuratJuzListItem.SuratRow>>(30)
        for (surat in index.surats) {
            val juzNum = highestJuzForPage(surat.firstPage, juzSorted, juzFirstPages)
            suratsByJuz.getOrPut(juzNum) { mutableListOf() }.add(
                SuratJuzListItem.SuratRow(
                    number    = surat.number,
                    name      = surat.transliteratedName,
                    startPage = surat.firstPage
                )
            )
        }

        for (bucket in suratsByJuz.values) bucket.sortBy { it.number }

        val result = ArrayList<SuratJuzListItem>(30 + 114)
        for (juz in juzSorted) {
            result.add(SuratJuzListItem.JuzHeader(juzNumber = juz.number, firstPage = juz.firstPage))
            result.addAll(suratsByJuz[juz.number] ?: emptyList())
        }
        return result
    }
}
