package com.quranku.app.data

import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.QuranIndex
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.domain.repository.QuranIndexRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Unit tests for [PageImageRepositoryImpl.buildPath] — the pure path-resolution logic.
 *
 * [buildPath] is a companion-object function that has no I/O and no Android Context
 * dependency, so these tests run fully on the JVM.
 *
 * [loadPage] and [availableEditions] are I/O-bound and are covered by the instrumented
 * integration test in Task 4.3.
 *
 * Requirements: 1.2, 7.1, 7.2, 7.5
 */
class PageImageRepositoryImplTest {

    // ── Fake index repository ──────────────────────────────────────────────────
    //
    // Standard 30-juz boundaries matching the real quran_index.json layout:
    //   juz  1 → page   1   juz  2 → page  22  …  juz 30 → page 582

    private val fakeJuzBoundaries = listOf(
        JuzInfo(number = 1,  firstPage = 1),
        JuzInfo(number = 2,  firstPage = 22),
        JuzInfo(number = 3,  firstPage = 42),
        JuzInfo(number = 4,  firstPage = 62),
        JuzInfo(number = 5,  firstPage = 82),
        JuzInfo(number = 6,  firstPage = 102),
        JuzInfo(number = 7,  firstPage = 121),
        JuzInfo(number = 8,  firstPage = 142),
        JuzInfo(number = 9,  firstPage = 162),
        JuzInfo(number = 10, firstPage = 182),
        JuzInfo(number = 11, firstPage = 201),
        JuzInfo(number = 12, firstPage = 222),
        JuzInfo(number = 13, firstPage = 242),
        JuzInfo(number = 14, firstPage = 262),
        JuzInfo(number = 15, firstPage = 282),
        JuzInfo(number = 16, firstPage = 302),
        JuzInfo(number = 17, firstPage = 322),
        JuzInfo(number = 18, firstPage = 342),
        JuzInfo(number = 19, firstPage = 362),
        JuzInfo(number = 20, firstPage = 382),
        JuzInfo(number = 21, firstPage = 402),
        JuzInfo(number = 22, firstPage = 422),
        JuzInfo(number = 23, firstPage = 442),
        JuzInfo(number = 24, firstPage = 462),
        JuzInfo(number = 25, firstPage = 482),
        JuzInfo(number = 26, firstPage = 502),
        JuzInfo(number = 27, firstPage = 522),
        JuzInfo(number = 28, firstPage = 542),
        JuzInfo(number = 29, firstPage = 562),
        JuzInfo(number = 30, firstPage = 582)
    )

    /** Computes juz folder for a page using the same highest-juz-whose-firstPage≤page rule. */
    private fun juzFolderForPage(page: Int): Result<Int> {
        if (page < 1 || page > 604) {
            return Result.failure(IllegalArgumentException("Page $page out of range 1..604"))
        }
        val folder = fakeJuzBoundaries
            .filter { it.firstPage <= page }
            .maxByOrNull { it.firstPage }
            ?.number
            ?: return Result.failure(NoSuchElementException("No juz folder for page $page"))
        return Result.success(folder)
    }

    private val fakeIndexRepository = object : QuranIndexRepository {
        override suspend fun load(): QuranIndex = error("Not needed for unit tests")
        override fun pageForAyat(surat: Int, ayat: Int): Result<Int> = error("Not needed")
        override fun pageForSurat(surat: Int): Result<Int> = error("Not needed")
        override fun ayatsOnPage(page: Int): List<AyatRef> = error("Not needed")
        override fun pageForJuz(juz: Int): Result<Int> = error("Not needed")
        override fun juzFolderForPage(page: Int): Result<Int> =
            this@PageImageRepositoryImplTest.juzFolderForPage(page)
        override fun surats(): List<SuratInfo> = error("Not needed")
        override fun juzList(): List<JuzInfo> = error("Not needed")
        override fun suratJuzBrowse(): List<SuratJuzListItem> = error("Not needed")
        override fun ayatExists(surat: Int, ayat: Int): Boolean = error("Not needed")
        override fun maxAyat(surat: Int): Int = error("Not needed")
        override fun arabicSuratName(surat: Int): Result<String> = error("Not needed")
    }

    /** Shorthand: call the pure companion function. */
    private fun resolvePath(edition: String, page: Int) =
        PageImageRepositoryImpl.buildPath(edition, page, fakeIndexRepository)

    // ── Path format ───────────────────────────────────────────────────────────

    @Test
    fun `resolvePath formats path with edition name`() {
        val path = resolvePath("madinah", 1).getOrThrow()
        assertTrue(path.startsWith("files/mushaf/madinah/"), "Expected path to contain edition")
    }

    @Test
    fun `resolvePath path starts with files mushaf`() {
        val path = resolvePath("madinah", 1).getOrThrow()
        assertTrue(path.startsWith("files/mushaf/"), "Expected files/mushaf/ prefix")
    }

    @Test
    fun `resolvePath path ends with page number dot png`() {
        val path = resolvePath("madinah", 1).getOrThrow()
        assertTrue(path.endsWith("/1.png"), "Expected path to end with /1.png, got $path")
    }

    @Test
    fun `resolvePath page 604 ends with 604 dot png`() {
        val path = resolvePath("madinah", 604).getOrThrow()
        assertTrue(path.endsWith("/604.png"), "Expected path to end with /604.png, got $path")
    }

    // ── Juz folder zero-padding ───────────────────────────────────────────────

    @Test
    fun `resolvePath page 1 uses juz-01 folder`() {
        val path = resolvePath("madinah", 1).getOrThrow()
        assertTrue(path.contains("/juz-01/"), "Expected juz-01 in path for page 1, got $path")
    }

    @Test
    fun `resolvePath page 21 (last in juz 1) uses juz-01 folder`() {
        val path = resolvePath("madinah", 21).getOrThrow()
        assertTrue(path.contains("/juz-01/"), "Expected juz-01 in path for page 21, got $path")
    }

    @Test
    fun `resolvePath page 22 (first in juz 2) uses juz-02 folder`() {
        val path = resolvePath("madinah", 22).getOrThrow()
        assertTrue(path.contains("/juz-02/"), "Expected juz-02 in path for page 22, got $path")
    }

    @Test
    fun `resolvePath page 582 (first in juz 30) uses juz-30 folder`() {
        val path = resolvePath("madinah", 582).getOrThrow()
        assertTrue(path.contains("/juz-30/"), "Expected juz-30 in path for page 582, got $path")
    }

    @Test
    fun `resolvePath page 604 (last page) uses juz-30 folder`() {
        val path = resolvePath("madinah", 604).getOrThrow()
        assertTrue(path.contains("/juz-30/"), "Expected juz-30 in path for page 604, got $path")
    }

    @Test
    fun `resolvePath juz folder is always two digits`() {
        val pagesToCheck = listOf(1, 22, 42, 62, 102, 201, 302, 402, 502, 582, 604)
        for (page in pagesToCheck) {
            val path = resolvePath("madinah", page).getOrThrow()
            val juzFolderSegment = path
                .substringAfter("files/mushaf/madinah/")
                .substringBefore("/")
            assertTrue(
                juzFolderSegment.matches(Regex("juz-\\d{2}")),
                "Page $page: expected juz-NN (two digits), got '$juzFolderSegment'"
            )
        }
    }

    // ── Full path examples ────────────────────────────────────────────────────

    @Test
    fun `resolvePath page 1 edition madinah produces expected full path`() {
        val expected = "files/mushaf/madinah/juz-01/1.png"
        assertEquals(expected, resolvePath("madinah", 1).getOrThrow())
    }

    @Test
    fun `resolvePath page 22 edition madinah produces expected full path`() {
        val expected = "files/mushaf/madinah/juz-02/22.png"
        assertEquals(expected, resolvePath("madinah", 22).getOrThrow())
    }

    @Test
    fun `resolvePath page 582 edition madinah produces expected full path`() {
        val expected = "files/mushaf/madinah/juz-30/582.png"
        assertEquals(expected, resolvePath("madinah", 582).getOrThrow())
    }

    @Test
    fun `resolvePath page 604 edition madinah produces expected full path`() {
        val expected = "files/mushaf/madinah/juz-30/604.png"
        assertEquals(expected, resolvePath("madinah", 604).getOrThrow())
    }

    @Test
    fun `resolvePath works with a different edition name`() {
        val path = resolvePath("warsh", 1).getOrThrow()
        assertEquals("files/mushaf/warsh/juz-01/1.png", path)
    }

    // ── Out-of-range rejection (Requirement 7.5) ──────────────────────────────

    @Test
    fun `resolvePath page 0 returns failure`() {
        val result = resolvePath("madinah", 0)
        assertTrue(result.isFailure, "Expected failure for page 0")
    }

    @Test
    fun `resolvePath page minus 1 returns failure`() {
        val result = resolvePath("madinah", -1)
        assertTrue(result.isFailure, "Expected failure for page -1")
    }

    @Test
    fun `resolvePath page 605 returns failure`() {
        val result = resolvePath("madinah", 605)
        assertTrue(result.isFailure, "Expected failure for page 605")
    }

    @Test
    fun `resolvePath page Int MAX_VALUE returns failure`() {
        val result = resolvePath("madinah", Int.MAX_VALUE)
        assertTrue(result.isFailure, "Expected failure for Int.MAX_VALUE")
    }

    @Test
    fun `resolvePath page 0 failure message mentions page number`() {
        val ex = resolvePath("madinah", 0).exceptionOrNull()!!
        assertTrue(
            ex.message?.contains("0") == true,
            "Expected exception message to mention page 0, got: ${ex.message}"
        )
    }

    @Test
    fun `resolvePath page 605 failure message mentions page number`() {
        val ex = resolvePath("madinah", 605).exceptionOrNull()!!
        assertTrue(
            ex.message?.contains("605") == true,
            "Expected exception message to mention page 605, got: ${ex.message}"
        )
    }

    // ── Boundary values ───────────────────────────────────────────────────────

    @Test
    fun `resolvePath page 1 succeeds (lower boundary)`() {
        assertTrue(resolvePath("madinah", 1).isSuccess)
    }

    @Test
    fun `resolvePath page 604 succeeds (upper boundary)`() {
        assertTrue(resolvePath("madinah", 604).isSuccess)
    }
}
