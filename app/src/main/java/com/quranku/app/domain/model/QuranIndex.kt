package com.quranku.app.domain.model

/**
 * One row of the "Quran Pages" sheet from quran.xlsx.
 * Represents a contiguous ayat range within a single surat that falls on a single page.
 */
data class SuratPageRow(
    val suratName: String,  // transliterated name
    val startAyat: Int,
    val endAyat: Int,
    val page: Int           // 1..604
)

/**
 * Metadata for a single surat derived from the canonical order in the Surat_Page_Index.
 */
data class SuratInfo(
    val number: Int,                 // 1..114, from canonical row order
    val transliteratedName: String,  // transliterated name (e.g., "An-Nisaa")
    val arabicName: String,          // same as transliteratedName, for clarity in display
    val firstPage: Int               // page where ayat 1 begins
)

/**
 * Juz boundary metadata from the "Juz Pages" sheet of quran.xlsx.
 */
data class JuzInfo(
    val number: Int,    // 1..30
    val firstPage: Int  // from "Juz Pages" sheet
)

/**
 * One row of the unified Surat/Juz browser list (Requirement 4). The list interleaves
 * juz section headers with the surat rows that begin within each juz, in reading order.
 * The two variants carry exactly the fields the rows display — no revelation type
 * (Makki/Madani) and no verse/ayat count are included.
 */
sealed interface SuratJuzListItem {
    /** A sticky juz section header: its juz number and the page its first page sits on. */
    data class JuzHeader(
        val juzNumber: Int,  // 1..30
        val firstPage: Int   // Juz_Index first page, shown trailing
    ) : SuratJuzListItem

    /** A surat row grouped under the juz it begins in. */
    data class SuratRow(
        val number: Int,     // 1..114, shown leading
        val name: String,    // surat name, primary text
        val startPage: Int   // page where the surat's first ayat begins, shown trailing
    ) : SuratJuzListItem
}

/**
 * A reference to a specific ayat identified by its surat and ayat number.
 */
data class AyatRef(
    val surat: Int,  // 1..114
    val ayat: Int    // >= 1
)

/**
 * The fully built Quran reference index, parsed from quran_index.json.
 * All indices are derived from the Surat_Page_Index and Juz_Index.
 */
data class QuranIndex(
    val surats: List<SuratInfo>,               // size 114, ascending by surat number
    val juz: List<JuzInfo>,                    // size 30, ascending by juz number
    val ayatToPage: Map<AyatRef, Int>,         // Ayat_Index: AyatRef -> page 1..604
    val pageToAyats: Map<Int, List<AyatRef>>,  // Page_Ayat_Index: page -> ordered ayats
    val juzFolderForPage: Map<Int, Int>        // page -> juz folder number 1..30
)
