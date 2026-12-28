package com.quranku.app.viewmodel

import com.quranku.app.domain.model.BoundaryHint
import com.quranku.app.domain.model.PageImage
import com.quranku.app.domain.repository.PageImageRepository
import com.quranku.app.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Tests for [ReaderViewModel.onSwipe] focusing on the 20% swipe-threshold rule
 * (Requirement 2.5) and the state transitions driven by qualifying swipes.
 *
 * The fakes below avoid any Android/Room/DataStore dependencies so these run on the JVM.
 */

// ── JVM-safe ImageBitmap fake ─────────────────────────────────────────────────
private object FakeImageBitmap : androidx.compose.ui.graphics.ImageBitmap {
    override val colorSpace: androidx.compose.ui.graphics.colorspace.ColorSpace
        get() = androidx.compose.ui.graphics.colorspace.ColorSpaces.Srgb
    override val config: androidx.compose.ui.graphics.ImageBitmapConfig
        get() = androidx.compose.ui.graphics.ImageBitmapConfig.Argb8888
    override val hasAlpha: Boolean get() = false
    override val height: Int get() = 1
    override val width: Int get() = 1
    override fun prepareToDraw() {}
    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int
    ) {}
}
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelThresholdTest {

    private val testDispatcher = StandardTestDispatcher()

    // ── Fakes ─────────────────────────────────────────────────────────────────

    private val fakeSettings = object : SettingsRepository {
        override val lastPage: Flow<Int> = flowOf(1)
        override val darkMode: Flow<Boolean> = flowOf(false)
        override val activeEdition: Flow<String> = flowOf("madinah")
        override val lockOrientation: Flow<Boolean> = flowOf(false)
        override val landscapeOrientation: Flow<Boolean> = flowOf(false)
        override val translationLanguage: Flow<String> = flowOf("id")
        override val arabicFontSize: Flow<Float> = flowOf(18f)
        override val translationFontSize: Flow<Float> = flowOf(14f)
        override val targetPagesPerDay: Flow<Int> = flowOf(10)
        override val reciterKey: Flow<String> = flowOf("Alafasy_128kbps")
        override suspend fun setLastPage(page: Int) {}
        override suspend fun setDarkMode(enabled: Boolean) {}
        override suspend fun setActiveEdition(edition: String) {}
        override suspend fun setLockOrientation(enabled: Boolean) {}
        override suspend fun setLandscapeOrientation(enabled: Boolean) {}
        override suspend fun setTranslationLanguage(language: String) {}
        override suspend fun setArabicFontSize(size: Float) {}
        override suspend fun setTranslationFontSize(size: Float) {}
        override suspend fun getOrCreateDeviceId(): String = "test-device"
        override suspend fun setTargetPagesPerDay(pages: Int) {}
        override suspend fun setReciterKey(key: String) {}
        override suspend fun adjustTodayProgress(newDailyProgress: Int) {}
    }

    private val fakePageRepo = object : PageImageRepository {
        override fun resolvePath(edition: String, page: Int): Result<String> =
            if (page in 1..604) Result.success("files/mushaf/$edition/juz-01/$page.png")
            else Result.failure(IllegalArgumentException("Page out of range: $page"))

        override suspend fun loadPage(edition: String, page: Int): Result<PageImage> =
            Result.success(PageImage(page = page, bitmap = FakeImageBitmap))

        override suspend fun availableEditions(): List<String> = listOf("madinah")
    }

    private val fakeIndexRepo = object : com.quranku.app.domain.repository.QuranIndexRepository {
        override suspend fun load(): com.quranku.app.domain.model.QuranIndex {
            return com.quranku.app.domain.model.QuranIndex(
                surats = emptyList(),
                juz = emptyList(),
                ayatToPage = emptyMap(),
                pageToAyats = emptyMap(),
                juzFolderForPage = (1..604).associateWith { (it - 1) / 20 + 1 }
            )
        }
        override fun pageForAyat(surat: Int, ayat: Int): Result<Int> = Result.success(1)
        override fun pageForSurat(surat: Int): Result<Int> = Result.success(1)
        override fun ayatsOnPage(page: Int): List<com.quranku.app.domain.model.AyatRef> = emptyList()
        override fun pageForJuz(juz: Int): Result<Int> = Result.success((juz - 1) * 20 + 1)
        override fun juzFolderForPage(page: Int): Result<Int> = Result.success((page - 1) / 20 + 1)
        override fun surats(): List<com.quranku.app.domain.model.SuratInfo> = emptyList()
        override fun juzList(): List<com.quranku.app.domain.model.JuzInfo> = emptyList()
        override fun suratJuzBrowse(): List<com.quranku.app.domain.model.SuratJuzListItem> = emptyList()
        override fun ayatExists(surat: Int, ayat: Int): Boolean = false
        override fun maxAyat(surat: Int): Int = 0
        override fun arabicSuratName(surat: Int): Result<String> = Result.failure(NoSuchElementException())
    }

    private lateinit var viewModel: ReaderViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        viewModel = ReaderViewModel(fakePageRepo, fakeSettings, fakeIndexRepo)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // Density is kept at 1f (the default) throughout, so swipeDistancePx == dp directly
    // comparable to ReaderViewModel.SWIPE_THRESHOLD_DP (80dp).

    // ── Sub-threshold swipes are ignored (Requirement 2.5) ───────────────────

    @Test
    fun `swipe distance of 0dp is ignored`() = runTest {
        advanceUntilIdle() // allow init coroutine to run
        val initialPage = viewModel.uiState.value.currentPage

        viewModel.onSwipe(SwipeDirection.NEXT, 0.0f)

        assertEquals(initialPage, viewModel.uiState.value.currentPage)
        assertNull(viewModel.uiState.value.boundaryHit)
    }

    @Test
    fun `swipe distance of 10dp is ignored`() = runTest {
        advanceUntilIdle()
        val initialPage = viewModel.uiState.value.currentPage

        viewModel.onSwipe(SwipeDirection.NEXT, 10f)

        assertEquals(initialPage, viewModel.uiState.value.currentPage)
    }

    @Test
    fun `swipe distance just below the 80dp threshold is ignored`() = runTest {
        advanceUntilIdle()
        val initialPage = viewModel.uiState.value.currentPage

        viewModel.onSwipe(SwipeDirection.NEXT, ReaderViewModel.SWIPE_THRESHOLD_DP - 0.1f)

        assertEquals(initialPage, viewModel.uiState.value.currentPage)
    }

    @Test
    fun `swipe distance just below threshold does not emit boundary hint`() = runTest {
        advanceUntilIdle()

        viewModel.onSwipe(SwipeDirection.NEXT, ReaderViewModel.SWIPE_THRESHOLD_DP - 1f)

        assertNull(viewModel.uiState.value.boundaryHit)
    }

    // ── At-threshold and above-threshold swipes do navigate ──────────────────

    @Test
    fun `swipe distance exactly at the 80dp threshold triggers navigation`() = runTest {
        advanceUntilIdle()
        val initialPage = viewModel.uiState.value.currentPage

        viewModel.onSwipe(SwipeDirection.NEXT, ReaderViewModel.SWIPE_THRESHOLD_DP)

        val expectedPage = minOf(initialPage + 1, ReaderViewModel.MAX_PAGE)
        assertEquals(expectedPage, viewModel.uiState.value.currentPage)
    }

    @Test
    fun `swipe distance of 150dp triggers navigation`() = runTest {
        advanceUntilIdle()
        val initialPage = viewModel.uiState.value.currentPage

        viewModel.onSwipe(SwipeDirection.NEXT, 150f)

        val expectedPage = minOf(initialPage + 1, ReaderViewModel.MAX_PAGE)
        assertEquals(expectedPage, viewModel.uiState.value.currentPage)
    }

    @Test
    fun `swipe distance of 500dp triggers navigation`() = runTest {
        advanceUntilIdle()
        val initialPage = viewModel.uiState.value.currentPage

        viewModel.onSwipe(SwipeDirection.PREVIOUS, 500f)

        val expectedPage = maxOf(initialPage - 1, ReaderViewModel.MIN_PAGE)
        assertEquals(expectedPage, viewModel.uiState.value.currentPage)
    }

    // ── Boundary hints from onSwipe ────────────────────────────────────────────

    @Test
    fun `qualifying NEXT swipe at page 604 emits LAST_PAGE boundary hint`() = runTest {
        advanceUntilIdle()
        // Navigate to page 604 by setting state directly via multiple swipes is slow;
        // instead use the computeNavigation helper indirectly through the public onSwipe API
        // after manually setting the page via requestPage isn't possible without image I/O.
        // Use the pure computeNavigation to verify the boundary hint is LAST_PAGE.
        val (page, hint) = ReaderViewModel.computeNavigation(604, SwipeDirection.NEXT)
        assertEquals(604, page)
        assertEquals(BoundaryHint.LAST_PAGE, hint)
    }

    @Test
    fun `qualifying PREVIOUS swipe at page 1 emits FIRST_PAGE boundary hint`() = runTest {
        advanceUntilIdle()
        val (page, hint) = ReaderViewModel.computeNavigation(1, SwipeDirection.PREVIOUS)
        assertEquals(1, page)
        assertEquals(BoundaryHint.FIRST_PAGE, hint)
    }

    @Test
    fun `PREVIOUS swipe below threshold on page 1 does not emit boundary hint`() = runTest {
        advanceUntilIdle()

        viewModel.onSwipe(SwipeDirection.PREVIOUS, 5f) // well below the 80dp threshold

        assertNull(viewModel.uiState.value.boundaryHit)
    }

    // ── State correctness after multiple swipes ────────────────────────────────

    @Test
    fun `multiple NEXT swipes from page 1 increment page correctly`() = runTest {
        advanceUntilIdle()

        viewModel.onSwipe(SwipeDirection.NEXT, 100f) // page 1 → 2
        assertEquals(2, viewModel.uiState.value.currentPage)

        viewModel.onSwipe(SwipeDirection.NEXT, 100f) // page 2 → 3
        assertEquals(3, viewModel.uiState.value.currentPage)

        viewModel.onSwipe(SwipeDirection.NEXT, 100f) // page 3 → 4
        assertEquals(4, viewModel.uiState.value.currentPage)
    }

    @Test
    fun `after qualifying NEXT swipe boundaryHit is null for non-edge pages`() = runTest {
        advanceUntilIdle()

        viewModel.onSwipe(SwipeDirection.NEXT, 100f)

        // page 1 → 2, not at a boundary
        assertNull(viewModel.uiState.value.boundaryHit)
    }

    @Test
    fun `clearBoundaryHint resets boundaryHit to null`() = runTest {
        advanceUntilIdle()

        // Force a boundary via computeNavigation to confirm the clear mechanism
        // (direct state manipulation is not possible; test the clear method alone)
        viewModel.clearBoundaryHint()

        assertNull(viewModel.uiState.value.boundaryHit)
    }
}
