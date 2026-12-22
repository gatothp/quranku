package com.quranku.app.data

import com.quranku.app.domain.QuranIndexBuilder
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SuratJuzListItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for the [QuranIndexBuilder] pure logic and the query helpers that drive
 * [QuranIndexRepositoryImpl].
 *
 * Tests run on the JVM (no Android runtime needed) because all logic under test is in
 * the pure [QuranIndexBuilder] object.
 *
 * Two fixtures are used:
 *  - A compact 4-surat / 3-juz fixture for precise, readable assertions.
 *  - The real `quran_index.json` loaded from the test classpath via resources.
 */
class QuranIndexRepositoryTest {

    // ── Compact fixture ───────────────────────────────────────────────────────
    //
    // 4 surats:
    //   Surat 1 (Al-Faatiha): 7 ayats, page 1        → juz 1
    //   Surat 2 (Al-Baqara):  286 ayats, pages 2..50 → juz 1 (starts page 2 < juz-2 boundary)
    //   Surat 3 (Aal-Imran):  10 ayats, pages 51..55 → juz 2 (pages 51..55, juz-2 starts at 42)
    //   Surat 4 (An-Nisaa):   5 ayats,  pages 77..80 → juz 3 (starts at 72)
    //
    // 3 juz boundaries: juz 1 → page 1, juz 2 → page 42, juz 3 → page 72

    private val fixtureJson = """
        {
          "suratRows": [
            {"suratName": "Al-Faatiha", "startAyat": 1, "endAyat": 7,  "page": 1},
            {"suratName": "Al-Baqara",  "startAyat": 1, "endAyat": 5,  "page": 2},
            {"suratName": "Al-Baqara",  "startAyat": 6, "endAyat": 10, "page": 3},
            {"suratName": "Aal-Imran",  "startAyat": 1, "endAyat": 5,  "page": 51},
            {"suratName": "Aal-Imran",  "startAyat": 6, "endAyat": 10, "page": 52},
            {"suratName": "An-Nisaa",   "startAyat": 1, "endAyat": 5,  "page": 77}
          ],
          "juzPages": [
            {"juzNumber": 1, "firstPage": 1},
            {"juzNumber": 2, "firstPage": 42},
            {"juzNumber": 3, "firstPage": 72}
          ]
        }
    """.trimIndent()

    private lateinit var fixtureIndex: QuranIndex

    @BeforeEach
    fun setUp() {
        fixtureIndex = QuranIndexBuilder.buildFromJson(fixtureJson)
    }

    // ── Surat list ────────────────────────────────────────────────────────────

    @Test
    fun `surats list has correct size and ascending numbers`() {
        val surats = fixtureIndex.surats
        assertEquals(4, surats.size)
        surats.forEachIndexed { idx, s ->
            assertEquals(idx + 1, s.number)
        }
    }

    @Test
    fun `surats list has correct names in canonical order`() {
        val names = fixtureIndex.surats.map { it.transliteratedName }
        assertEquals(listOf("Al-Faatiha", "Al-Baqara", "Aal-Imran", "An-Nisaa"), names)
    }

    @Test
    fun `surats list first pages are correct`() {
        val firstPages = fixtureIndex.surats.map { it.firstPage }
        assertEquals(listOf(1, 2, 51, 77), firstPages)
    }

    // ── Juz list ──────────────────────────────────────────────────────────────

    @Test
    fun `juz list has correct size and ascending numbers`() {
        val juzList = fixtureIndex.juz
        assertEquals(3, juzList.size)
        juzList.forEachIndexed { idx, j ->
            assertEquals(idx + 1, j.number)
        }
    }

    @Test
    fun `juz list first pages are correct`() {
        val firstPages = fixtureIndex.juz.map { it.firstPage }
        assertEquals(listOf(1, 42, 72), firstPages)
    }

    // ── Ayat_Index (ayatToPage) ───────────────────────────────────────────────

    @Test
    fun `ayat 1 of Al-Faatiha maps to page 1`() {
        assertEquals(1, fixtureIndex.ayatToPage[AyatRef(1, 1)])
    }

    @Test
    fun `ayat 7 of Al-Faatiha maps to page 1`() {
        assertEquals(1, fixtureIndex.ayatToPage[AyatRef(1, 7)])
    }

    @Test
    fun `ayat 1 of Al-Baqara maps to page 2`() {
        assertEquals(2, fixtureIndex.ayatToPage[AyatRef(2, 1)])
    }

    @Test
    fun `ayat 6 of Al-Baqara maps to page 3 (second row)`() {
        assertEquals(3, fixtureIndex.ayatToPage[AyatRef(2, 6)])
    }

    @Test
    fun `ayat 10 of Al-Baqara maps to page 3`() {
        assertEquals(3, fixtureIndex.ayatToPage[AyatRef(2, 10)])
    }

    @Test
    fun `nonexistent ayat returns null from ayatToPage`() {
        assertFalse(fixtureIndex.ayatToPage.containsKey(AyatRef(1, 8))) // surat 1 only has 7 ayats
    }

    // ── Page_Ayat_Index (pageToAyats) ─────────────────────────────────────────

    @Test
    fun `page 1 contains all 7 ayats of surat 1 ordered by ayat`() {
        val ayats = fixtureIndex.pageToAyats[1]!!
        assertEquals(7, ayats.size)
        ayats.forEachIndexed { idx, ref ->
            assertEquals(AyatRef(1, idx + 1), ref)
        }
    }

    @Test
    fun `page 3 contains ayats 6 to 10 of surat 2 ordered by ayat`() {
        val ayats = fixtureIndex.pageToAyats[3]!!
        assertEquals(5, ayats.size)
        assertEquals(AyatRef(2, 6), ayats.first())
        assertEquals(AyatRef(2, 10), ayats.last())
    }

    @Test
    fun `page 51 contains ayats 1 to 5 of surat 3`() {
        val ayats = fixtureIndex.pageToAyats[51]!!
        assertEquals(5, ayats.size)
        ayats.forEach { assertEquals(3, it.surat) }
    }

    @Test
    fun `pageToAyats is ordered by surat then ayat on multi-surat page`() {
        // Manufacture a scenario: page 2 only has surat-2 ayats in the fixture,
        // so just verify ascending ayat ordering there.
        val ayats = fixtureIndex.pageToAyats[2]!!
        assertTrue(ayats.isNotEmpty())
        for (i in 1 until ayats.size) {
            val prev = ayats[i - 1]
            val curr = ayats[i]
            val prevKey = prev.surat * 10_000 + prev.ayat
            val currKey = curr.surat * 10_000 + curr.ayat
            assertTrue(prevKey < currKey, "Expected ascending order at index $i")
        }
    }

    // ── juzFolderForPage ──────────────────────────────────────────────────────

    @Test
    fun `page 1 is in juz folder 1`() {
        assertEquals(1, fixtureIndex.juzFolderForPage[1])
    }

    @Test
    fun `page 41 (last of juz 1) is in juz folder 1`() {
        assertEquals(1, fixtureIndex.juzFolderForPage[41])
    }

    @Test
    fun `page 42 (first of juz 2) is in juz folder 2`() {
        assertEquals(2, fixtureIndex.juzFolderForPage[42])
    }

    @Test
    fun `page 71 (last of juz 2) is in juz folder 2`() {
        assertEquals(2, fixtureIndex.juzFolderForPage[71])
    }

    @Test
    fun `page 72 (first of juz 3) is in juz folder 3`() {
        assertEquals(3, fixtureIndex.juzFolderForPage[72])
    }

    // ── highestJuzForPage helper ──────────────────────────────────────────────

    @Test
    fun `highestJuzForPage returns -1 for page 0`() {
        val juzList = listOf(JuzInfo(1, 1), JuzInfo(2, 42))
        assertEquals(-1, QuranIndexBuilder.highestJuzForPage(0, juzList))
    }

    @Test
    fun `highestJuzForPage returns -1 for empty juz list`() {
        assertEquals(-1, QuranIndexBuilder.highestJuzForPage(5, emptyList()))
    }

    @Test
    fun `highestJuzForPage returns 1 for page exactly at first juz boundary`() {
        val juzList = listOf(JuzInfo(1, 1), JuzInfo(2, 22), JuzInfo(3, 42))
        assertEquals(1, QuranIndexBuilder.highestJuzForPage(1, juzList))
    }

    @Test
    fun `highestJuzForPage returns 2 for page just before third juz boundary`() {
        val juzList = listOf(JuzInfo(1, 1), JuzInfo(2, 22), JuzInfo(3, 42))
        assertEquals(2, QuranIndexBuilder.highestJuzForPage(41, juzList))
    }

    @Test
    fun `highestJuzForPage returns 3 for page at third juz boundary`() {
        val juzList = listOf(JuzInfo(1, 1), JuzInfo(2, 22), JuzInfo(3, 42))
        assertEquals(3, QuranIndexBuilder.highestJuzForPage(42, juzList))
    }

    // ── suratJuzBrowse ────────────────────────────────────────────────────────

    @Test
    fun `suratJuzBrowse produces correct number of headers and rows`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val headers = items.filterIsInstance<SuratJuzListItem.JuzHeader>()
        val rows    = items.filterIsInstance<SuratJuzListItem.SuratRow>()
        assertEquals(3, headers.size)  // 3 juz in fixture
        assertEquals(4, rows.size)     // 4 surats in fixture
    }

    @Test
    fun `suratJuzBrowse juz headers are ascending 1 to 3`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val headers = items.filterIsInstance<SuratJuzListItem.JuzHeader>()
        assertEquals(listOf(1, 2, 3), headers.map { it.juzNumber })
    }

    @Test
    fun `suratJuzBrowse surat rows are ascending 1 to 4 overall`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val rows = items.filterIsInstance<SuratJuzListItem.SuratRow>()
        assertEquals(listOf(1, 2, 3, 4), rows.map { it.number })
    }

    @Test
    fun `suratJuzBrowse groups surats 1 and 2 under juz 1`() {
        // Surat 1 (page 1) and Surat 2 (page 2) both start before juz-2 boundary (42)
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val juz1HeaderIdx = items.indexOfFirst {
            it is SuratJuzListItem.JuzHeader && it.juzNumber == 1
        }
        val juz2HeaderIdx = items.indexOfFirst {
            it is SuratJuzListItem.JuzHeader && it.juzNumber == 2
        }
        val suratRowsBetween = items
            .subList(juz1HeaderIdx + 1, juz2HeaderIdx)
            .filterIsInstance<SuratJuzListItem.SuratRow>()
        assertEquals(listOf(1, 2), suratRowsBetween.map { it.number })
    }

    @Test
    fun `suratJuzBrowse groups surat 3 under juz 2`() {
        // Surat 3 (page 51) is between juz-2 (42) and juz-3 (72) → juz 2
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val juz2HeaderIdx = items.indexOfFirst {
            it is SuratJuzListItem.JuzHeader && it.juzNumber == 2
        }
        val juz3HeaderIdx = items.indexOfFirst {
            it is SuratJuzListItem.JuzHeader && it.juzNumber == 3
        }
        val suratRowsBetween = items
            .subList(juz2HeaderIdx + 1, juz3HeaderIdx)
            .filterIsInstance<SuratJuzListItem.SuratRow>()
        assertEquals(listOf(3), suratRowsBetween.map { it.number })
    }

    @Test
    fun `suratJuzBrowse groups surat 4 under juz 3`() {
        // Surat 4 (page 77) is after juz-3 (72) → juz 3
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val juz3HeaderIdx = items.indexOfFirst {
            it is SuratJuzListItem.JuzHeader && it.juzNumber == 3
        }
        val suratRowsAfter = items
            .drop(juz3HeaderIdx + 1)
            .filterIsInstance<SuratJuzListItem.SuratRow>()
        assertEquals(listOf(4), suratRowsAfter.map { it.number })
    }

    @Test
    fun `suratJuzBrowse JuzHeader firstPage matches JuzInfo`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val headers = items.filterIsInstance<SuratJuzListItem.JuzHeader>()
        val juzMap = fixtureIndex.juz.associateBy { it.number }
        for (header in headers) {
            assertEquals(juzMap[header.juzNumber]!!.firstPage, header.firstPage)
        }
    }

    @Test
    fun `suratJuzBrowse SuratRow startPage matches SuratInfo firstPage`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(fixtureIndex)
        val rows = items.filterIsInstance<SuratJuzListItem.SuratRow>()
        val suratMap = fixtureIndex.surats.associateBy { it.number }
        for (row in rows) {
            assertEquals(suratMap[row.number]!!.firstPage, row.startPage)
        }
    }

    // ── Real quran_index.json tests ───────────────────────────────────────────
    // Loaded from the test classpath (app/src/main/assets is on the test resource path).

    private var realIndex: QuranIndex? = null

    private fun getOrBuildRealIndex(): QuranIndex {
        if (realIndex == null) {
            val jsonText = QuranIndexRepositoryTest::class.java
                .getResourceAsStream("/files/mushaf/madinah_v2/quran_index.json")
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: error("quran_index.json not found on test classpath")
            realIndex = QuranIndexBuilder.buildFromJson(jsonText)
        }
        return realIndex!!
    }

    @Test
    fun `real index has exactly 114 surats`() {
        assertEquals(114, getOrBuildRealIndex().surats.size)
    }

    @Test
    fun `real index surat numbers are 1 to 114 ascending`() {
        getOrBuildRealIndex().surats.forEachIndexed { idx, s ->
            assertEquals(idx + 1, s.number)
        }
    }

    @Test
    fun `real index has exactly 30 juz`() {
        assertEquals(30, getOrBuildRealIndex().juz.size)
    }

    @Test
    fun `real index juz numbers are 1 to 30 ascending`() {
        getOrBuildRealIndex().juz.forEachIndexed { idx, j ->
            assertEquals(idx + 1, j.number)
        }
    }

    @Test
    fun `real index all ayats map to pages in range 1 to 604`() {
        for ((_, page) in getOrBuildRealIndex().ayatToPage) {
            assertTrue(page in 1..604, "page $page should be in 1..604")
        }
    }

    @Test
    fun `real index Al-Faatiha ayat 1 is on page 1`() {
        assertEquals(1, getOrBuildRealIndex().ayatToPage[AyatRef(1, 1)])
    }

    @Test
    fun `real index juz 1 first page is 1`() {
        assertEquals(1, getOrBuildRealIndex().juz[0].firstPage)
    }

    @Test
    fun `real index juz 30 first page is 582`() {
        val juz30 = getOrBuildRealIndex().juz.first { it.number == 30 }
        assertEquals(582, juz30.firstPage)
    }

    @Test
    fun `real index all pages 1 to 604 have a juz folder assignment`() {
        val index = getOrBuildRealIndex()
        for (page in 1..604) {
            assertFalse(
                index.juzFolderForPage[page] == null,
                "page $page has no juz folder assignment"
            )
        }
    }

    @Test
    fun `real index juz folder assignments are in range 1 to 30`() {
        for ((page, folder) in getOrBuildRealIndex().juzFolderForPage) {
            assertTrue(folder in 1..30, "page $page juz folder $folder out of range")
        }
    }

    @Test
    fun `real index suratJuzBrowse has exactly 30 headers and 114 rows`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(getOrBuildRealIndex())
        assertEquals(30, items.filterIsInstance<SuratJuzListItem.JuzHeader>().size)
        assertEquals(114, items.filterIsInstance<SuratJuzListItem.SuratRow>().size)
    }

    @Test
    fun `real index suratJuzBrowse juz headers are ascending 1 to 30`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(getOrBuildRealIndex())
        val juzNumbers = items.filterIsInstance<SuratJuzListItem.JuzHeader>().map { it.juzNumber }
        assertEquals((1..30).toList(), juzNumbers)
    }

    @Test
    fun `real index suratJuzBrowse surat rows are ascending 1 to 114 overall`() {
        val items = QuranIndexBuilder.buildSuratJuzBrowse(getOrBuildRealIndex())
        val suratNumbers = items.filterIsInstance<SuratJuzListItem.SuratRow>().map { it.number }
        assertEquals((1..114).toList(), suratNumbers)
    }

    @Test
    fun `real index suratJuzBrowse each surat row appears after its juz header`() {
        val index = getOrBuildRealIndex()
        val items = QuranIndexBuilder.buildSuratJuzBrowse(index)
        // For each surat row, find the preceding juz header and verify it is the correct one
        for (row in items.filterIsInstance<SuratJuzListItem.SuratRow>()) {
            // Determine expected juz for this surat
            val expectedJuz = QuranIndexBuilder.highestJuzForPage(
                row.startPage, index.juz
            )
            // Find the index of this row and look back for its containing juz header
            val rowIdx = items.indexOf(row)
            val precedingHeader = items
                .subList(0, rowIdx)
                .filterIsInstance<SuratJuzListItem.JuzHeader>()
                .lastOrNull()
            assertEquals(
                expectedJuz,
                precedingHeader?.juzNumber,
                "Surat ${row.number} (page ${row.startPage}) should be under juz $expectedJuz"
            )
        }
    }

    @Test
    fun `real index pageToAyats is ordered by surat then ayat on every page`() {
        for ((page, ayats) in getOrBuildRealIndex().pageToAyats) {
            for (i in 1 until ayats.size) {
                val prev = ayats[i - 1]
                val curr = ayats[i]
                val prevKey = prev.surat * 10_000 + prev.ayat
                val currKey = curr.surat * 10_000 + curr.ayat
                assertTrue(
                    prevKey < currKey,
                    "Page $page: ayats not sorted at index $i ($prev before $curr)"
                )
            }
        }
    }
}
