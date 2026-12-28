package com.quranku.app.viewmodel

import com.quranku.app.domain.model.BoundaryHint
import com.quranku.app.domain.model.PageImage
import com.quranku.app.domain.model.PageLoadError
import com.quranku.app.domain.repository.PageImageRepository
import com.quranku.app.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.FileNotFoundException

// ── JVM-safe ImageBitmap fake ─────────────────────────────────────────────────
//
// The real [androidx.compose.ui.graphics.ImageBitmap] constructor (ImageBitmap(w, h)) is backed
// by an Android Bitmap which is unavailable in JVM unit tests.  We implement the interface
// returning zero/empty values — the bitmaps are never actually rendered in these tests.
// Named TestFakeImageBitmap to avoid conflicts with the same-named object in other test files
// in this package.

private object TestFakeImageBitmap : androidx.compose.ui.graphics.ImageBitmap {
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

/**
 * Unit tests for [ReaderViewModel].
 *
 * Covers:
 * - First-launch defaults: page 1 and "madinah" (Requirements 1.1, 9.2)
 * - Persisted settings are restored on init (Requirement 1.5)
 * - Out-of-range page requests are rejected (Requirements 1.3, 7.5)
 * - Valid page requests load and persist (Requirements 1.2, 1.5)
 * - Page load failure emits error (Requirements 1.4, 7.6)
 * - Edition-specific error message when file is missing (Requirement 9.6)
 * - Generic error message for non-FileNotFound errors (Requirement 1.4)
 * - Dark mode toggle is applied and persisted (Requirements 11.1, 11.2, 11.4)
 * - Dark mode is preserved across navigation (Requirement 11.3)
 * - Edition switch preserves current page (Requirement 9.4, 9.5)
 * - nextPage/previousPage boundary hints (Requirements 2.3, 2.4)
 * - Error and boundary dismissal
 *
 * Requirements: 1.1, 1.2, 1.3, 1.4, 1.5, 7.5, 7.6, 9.2, 9.4, 9.5, 9.6, 11.1, 11.2, 11.3, 11.4
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelTest {

    // ── Test dispatcher ───────────────────────────────────────────────────────

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUpDispatcher() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDownDispatcher() {
        Dispatchers.resetMain()
    }

    // ── Fakes ─────────────────────────────────────────────────────────────────

    /**
     * Minimal in-memory fake [SettingsRepository].
     */
    private class FakeSettingsRepository(
        initialLastPage: Int = 1,
        initialDarkMode: Boolean = false,
        initialActiveEdition: String = "madinah"
    ) : SettingsRepository {
        private val _lastPage = MutableStateFlow(initialLastPage)
        private val _darkMode = MutableStateFlow(initialDarkMode)
        private val _activeEdition = MutableStateFlow(initialActiveEdition)

        override val lastPage: Flow<Int> = _lastPage
        override val darkMode: Flow<Boolean> = _darkMode
        override val activeEdition: Flow<String> = _activeEdition
        override val lockOrientation: Flow<Boolean> = flowOf(false)
        override val landscapeOrientation: Flow<Boolean> = flowOf(false)
        override val translationLanguage: Flow<String> = flowOf("id")

        val lastPageWrites = mutableListOf<Int>()
        val darkModeWrites = mutableListOf<Boolean>()
        val activeEditionWrites = mutableListOf<String>()

        override suspend fun setLastPage(page: Int) {
            lastPageWrites += page
            _lastPage.value = page
        }

        override suspend fun setDarkMode(enabled: Boolean) {
            darkModeWrites += enabled
            _darkMode.value = enabled
        }

        override suspend fun setActiveEdition(edition: String) {
            activeEditionWrites += edition
            _activeEdition.value = edition
        }

        override suspend fun setLockOrientation(enabled: Boolean) {}
        override suspend fun setLandscapeOrientation(enabled: Boolean) {}
        override suspend fun setTranslationLanguage(language: String) {}

        override val arabicFontSize: Flow<Float> = flowOf(18f)
        override val translationFontSize: Flow<Float> = flowOf(14f)
        override suspend fun setArabicFontSize(size: Float) {}
        override suspend fun setTranslationFontSize(size: Float) {}
        override suspend fun getOrCreateDeviceId(): String = "test-device"

        override val targetPagesPerDay: Flow<Int> = flowOf(10)
        override suspend fun setTargetPagesPerDay(pages: Int) {}

        override val reciterKey: Flow<String> = flowOf("Alafasy_128kbps")
        override suspend fun setReciterKey(key: String) {}

        override suspend fun adjustTodayProgress(newDailyProgress: Int) {}
    }

    /**
     * Configurable fake [PageImageRepository].
     * [shouldFail]: null = success, "fnf" = FileNotFoundException, "generic" = generic error.
     */
    private class FakePageImageRepository(
        private val shouldFail: String? = null
    ) : PageImageRepository {

        val loadedPages = mutableListOf<Pair<String, Int>>()

        override fun resolvePath(edition: String, page: Int): Result<String> =
            if (page < 1 || page > 604) Result.failure(IllegalArgumentException("Out of range $page"))
            else Result.success("files/mushaf/$edition/juz-01/$page.png")

        override suspend fun loadPage(edition: String, page: Int): Result<PageImage> {
            loadedPages += Pair(edition, page)
            return when (shouldFail) {
                "fnf" -> Result.failure(
                    FileNotFoundException("Asset not found: $edition/$page.png")
                )
                "generic" -> Result.failure(
                    IllegalStateException("BitmapFactory decode error for $edition/$page")
                )
                else -> Result.success(PageImage(page = page, bitmap = TestFakeImageBitmap))
            }
        }

        override suspend fun availableEditions(): List<String> = listOf("madinah", "warsh", "hafs")
    }

    private fun buildViewModel(
        settings: FakeSettingsRepository = FakeSettingsRepository(),
        pageRepo: FakePageImageRepository = FakePageImageRepository(),
        indexRepo: FakeQuranIndexRepository = FakeQuranIndexRepository()
    ) = ReaderViewModel(
        pageImageRepository = pageRepo,
        settingsRepository = settings,
        indexRepository = indexRepo
    )

    // ── Fakes ─────────────────────────────────────────────────────────────────

    private class FakeQuranIndexRepository : com.quranku.app.domain.repository.QuranIndexRepository {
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

    // ─────────────────────────────────────────────────────────────────────────
    // 1. First-launch defaults (Requirements 1.1, 9.2)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `first launch shows page 1 with madinah edition`() = runTest {
        val settings = FakeSettingsRepository(
            initialLastPage = 1,
            initialDarkMode = false,
            initialActiveEdition = "madinah"
        )
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals(1, state.currentPage, "First launch should show page 1")
        assertEquals("madinah", state.edition, "First launch should use madinah edition")
        assertFalse(state.darkMode, "Dark mode should be off on first launch")
    }

    @Test
    fun `first launch has no load error when page 1 loads successfully`() = runTest {
        val vm = buildViewModel()
        advanceUntilIdle()

        assertNull(vm.uiState.first().loadError)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. Persisted settings restoration (Requirement 1.5)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `init restores last page from persisted settings`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 150)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        assertEquals(150, vm.uiState.first().currentPage)
    }

    @Test
    fun `init restores dark mode from persisted settings`() = runTest {
        val settings = FakeSettingsRepository(initialDarkMode = true)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        assertTrue(vm.uiState.first().darkMode)
    }

    @Test
    fun `init restores active edition from persisted settings`() = runTest {
        val settings = FakeSettingsRepository(initialActiveEdition = "warsh")
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        assertEquals("warsh", vm.uiState.first().edition)
    }

    @Test
    fun `init loads image for the persisted last page`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 99, initialActiveEdition = "madinah")
        val pageRepo = FakePageImageRepository()
        buildViewModel(settings = settings, pageRepo = pageRepo)
        advanceUntilIdle()

        assertTrue(
            pageRepo.loadedPages.any { it.second == 99 },
            "Expected page 99 to be loaded on init"
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. Out-of-range page rejection (Requirements 1.3, 7.5)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `requestPage with page 0 keeps current page`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 100)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.requestPage(0)
        advanceUntilIdle()

        assertEquals(100, vm.uiState.first().currentPage)
    }

    @Test
    fun `requestPage with page 605 keeps current page`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 200)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.requestPage(605)
        advanceUntilIdle()

        assertEquals(200, vm.uiState.first().currentPage)
    }

    @Test
    fun `requestPage with negative page keeps current page`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 1)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.requestPage(-1)
        advanceUntilIdle()

        assertEquals(1, vm.uiState.first().currentPage)
    }

    @Test
    fun `requestPage with Int MAX_VALUE keeps current page`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 50)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.requestPage(Int.MAX_VALUE)
        advanceUntilIdle()

        assertEquals(50, vm.uiState.first().currentPage)
    }

    @Test
    fun `requestPage with page 1 succeeds lower boundary`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 100)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.requestPage(1)
        advanceUntilIdle()

        assertEquals(1, vm.uiState.first().currentPage)
    }

    @Test
    fun `requestPage with page 604 succeeds upper boundary`() = runTest {
        val vm = buildViewModel()
        advanceUntilIdle()

        vm.requestPage(604)
        advanceUntilIdle()

        assertEquals(604, vm.uiState.first().currentPage)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. Valid page load and persistence (Requirements 1.2, 1.5)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `requestPage persists lastPage on success`() = runTest {
        val settings = FakeSettingsRepository()
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()
        settings.lastPageWrites.clear()

        vm.requestPage(42)
        advanceUntilIdle()

        assertTrue(settings.lastPageWrites.contains(42), "Expected lastPage 42 to be persisted")
    }

    @Test
    fun `requestPage updates currentPage on success`() = runTest {
        val vm = buildViewModel()
        advanceUntilIdle()

        vm.requestPage(300)
        advanceUntilIdle()

        assertEquals(300, vm.uiState.first().currentPage)
    }

    @Test
    fun `successful requestPage has no loadError`() = runTest {
        val vm = buildViewModel()
        advanceUntilIdle()

        vm.requestPage(200)
        advanceUntilIdle()

        assertNull(vm.uiState.first().loadError)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 5. Page load failure handling (Requirements 1.4, 7.6)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `page load failure emits PageLoadError`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 1)
        val failingRepo = FakePageImageRepository(shouldFail = "fnf")
        val vm = buildViewModel(settings = settings, pageRepo = failingRepo)
        advanceUntilIdle()

        assertNotNull(vm.uiState.first().loadError, "loadError should be set on failure")
    }

    @Test
    fun `page load failure emits PageLoadError with correct page number`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 99)
        val failingRepo = FakePageImageRepository(shouldFail = "fnf")
        val vm = buildViewModel(settings = settings, pageRepo = failingRepo)
        advanceUntilIdle()

        val error = vm.uiState.first().loadError
        assertNotNull(error)
        assertEquals(99, error!!.page, "loadError.page should match the requested page")
    }

    @Test
    fun `generic page load failure also emits PageLoadError`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 50)
        val failingRepo = FakePageImageRepository(shouldFail = "generic")
        val vm = buildViewModel(settings = settings, pageRepo = failingRepo)
        advanceUntilIdle()

        assertNotNull(vm.uiState.first().loadError)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 6. Error message content (Requirements 1.4, 9.6)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `FileNotFoundException produces edition-specific error message`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 10, initialActiveEdition = "warsh")
        val failingRepo = FakePageImageRepository(shouldFail = "fnf")
        val vm = buildViewModel(settings = settings, pageRepo = failingRepo)
        advanceUntilIdle()

        val error = vm.uiState.first().loadError
        assertNotNull(error)
        val msg = error!!.message
        assertTrue(msg.contains("10"), "Message should mention page number 10; was: $msg")
        assertTrue(msg.contains("warsh"), "Message should mention edition 'warsh'; was: $msg")
    }

    @Test
    fun `generic error produces message with page number`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 100, initialActiveEdition = "madinah")
        val failingRepo = FakePageImageRepository(shouldFail = "generic")
        val vm = buildViewModel(settings = settings, pageRepo = failingRepo)
        advanceUntilIdle()

        val error = vm.uiState.first().loadError
        assertNotNull(error)
        val msg = error!!.message
        assertTrue(msg.contains("100"), "Message should mention page 100; was: $msg")
    }

    @Test
    fun `switchEdition failure with missing file emits edition-specific message`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 10, initialActiveEdition = "madinah")
        var callCount = 0
        val mixedRepo = object : PageImageRepository {
            override fun resolvePath(edition: String, page: Int) = Result.success("path")
            override suspend fun loadPage(edition: String, page: Int): Result<PageImage> {
                callCount++
                return if (callCount == 1) {
                    Result.success(PageImage(page = page, bitmap = TestFakeImageBitmap))
                } else {
                    Result.failure(FileNotFoundException("warsh/$page not found"))
                }
            }
            override suspend fun availableEditions() = listOf("madinah", "warsh")
        }

        val vm = ReaderViewModel(pageImageRepository = mixedRepo, settingsRepository = settings, indexRepository = FakeQuranIndexRepository())
        advanceUntilIdle()

        vm.switchEdition("warsh")
        advanceUntilIdle()

        val error = vm.uiState.first().loadError
        assertNotNull(error)
        assertTrue(
            error!!.message.contains("warsh"),
            "Error should mention edition 'warsh'; was: ${error.message}"
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 7. Dark mode toggle (Requirements 11.1, 11.2, 11.4)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `toggleDarkMode enables dark mode when it was off`() = runTest {
        val settings = FakeSettingsRepository(initialDarkMode = false)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.toggleDarkMode()
        advanceUntilIdle()

        assertTrue(vm.uiState.first().darkMode)
    }

    @Test
    fun `toggleDarkMode disables dark mode when it was on`() = runTest {
        val settings = FakeSettingsRepository(initialDarkMode = true)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.toggleDarkMode()
        advanceUntilIdle()

        assertFalse(vm.uiState.first().darkMode)
    }

    @Test
    fun `toggleDarkMode persists the new state`() = runTest {
        val settings = FakeSettingsRepository(initialDarkMode = false)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()
        settings.darkModeWrites.clear()

        vm.toggleDarkMode()
        advanceUntilIdle()

        assertTrue(settings.darkModeWrites.contains(true), "Expected true to be persisted")
    }

    @Test
    fun `toggleDarkMode twice returns to original state`() = runTest {
        val settings = FakeSettingsRepository(initialDarkMode = false)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.toggleDarkMode()
        vm.toggleDarkMode()
        advanceUntilIdle()

        assertFalse(vm.uiState.first().darkMode)
    }

    @Test
    fun `dark mode state is preserved when requestPage is called (Requirement 11_3)`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 1, initialDarkMode = true)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.requestPage(50)
        advanceUntilIdle()

        assertTrue(vm.uiState.first().darkMode, "Dark mode should be preserved after navigation")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 8. Edition switch preserving current page (Requirements 9.4, 9.5)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `switchEdition preserves current page number`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 77)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.switchEdition("warsh")
        advanceUntilIdle()

        assertEquals(77, vm.uiState.first().currentPage, "Current page should be preserved after edition switch")
    }

    @Test
    fun `switchEdition updates the edition in state`() = runTest {
        val vm = buildViewModel()
        advanceUntilIdle()

        vm.switchEdition("warsh")
        advanceUntilIdle()

        assertEquals("warsh", vm.uiState.first().edition)
    }

    @Test
    fun `switchEdition persists the new edition`() = runTest {
        val settings = FakeSettingsRepository()
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()
        settings.activeEditionWrites.clear()

        vm.switchEdition("hafs")
        advanceUntilIdle()

        assertTrue(settings.activeEditionWrites.contains("hafs"), "Expected 'hafs' to be persisted")
    }

    @Test
    fun `switchEdition reloads the current page from the new edition`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 20, initialActiveEdition = "madinah")
        val pageRepo = FakePageImageRepository()
        val vm = buildViewModel(settings = settings, pageRepo = pageRepo)
        advanceUntilIdle()
        pageRepo.loadedPages.clear()

        vm.switchEdition("warsh")
        advanceUntilIdle()

        assertTrue(
            pageRepo.loadedPages.any { it.first == "warsh" && it.second == 20 },
            "Expected page 20 to be loaded with edition 'warsh'"
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 9. nextPage / previousPage boundary hints (Requirements 2.3, 2.4)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `nextPage at page 604 emits LAST_PAGE boundary hint`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 604)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.nextPage()
        advanceUntilIdle()

        assertEquals(BoundaryHint.LAST_PAGE, vm.uiState.first().boundaryHit)
    }

    @Test
    fun `nextPage at page 604 keeps currentPage at 604`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 604)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.nextPage()
        advanceUntilIdle()

        assertEquals(604, vm.uiState.first().currentPage, "Page should remain 604")
    }

    @Test
    fun `previousPage at page 1 emits FIRST_PAGE boundary hint`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 1)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.previousPage()
        advanceUntilIdle()

        assertEquals(BoundaryHint.FIRST_PAGE, vm.uiState.first().boundaryHit)
    }

    @Test
    fun `previousPage at page 1 keeps currentPage at 1`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 1)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.previousPage()
        advanceUntilIdle()

        assertEquals(1, vm.uiState.first().currentPage, "Page should remain 1")
    }

    @Test
    fun `nextPage at page 603 increments to 604 without boundary hint`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 603)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.nextPage()
        advanceUntilIdle()

        assertEquals(604, vm.uiState.first().currentPage)
        assertNull(vm.uiState.first().boundaryHit)
    }

    @Test
    fun `previousPage at page 2 decrements to 1 without boundary hint`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 2)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.previousPage()
        advanceUntilIdle()

        assertEquals(1, vm.uiState.first().currentPage)
        assertNull(vm.uiState.first().boundaryHit)
    }

    @Test
    fun `nextPage in mid-range increments currentPage by 1`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 100)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.nextPage()
        advanceUntilIdle()

        assertEquals(101, vm.uiState.first().currentPage)
    }

    @Test
    fun `previousPage in mid-range decrements currentPage by 1`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 100)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.previousPage()
        advanceUntilIdle()

        assertEquals(99, vm.uiState.first().currentPage)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 10. Error and boundary dismissal
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `dismissError clears loadError`() = runTest {
        val failingRepo = FakePageImageRepository(shouldFail = "fnf")
        val vm = buildViewModel(pageRepo = failingRepo)
        advanceUntilIdle()

        assertNotNull(vm.uiState.first().loadError)

        vm.dismissError()

        assertNull(vm.uiState.first().loadError)
    }

    @Test
    fun `dismissBoundaryHint clears boundaryHit`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 604)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.nextPage()
        advanceUntilIdle()

        assertNotNull(vm.uiState.first().boundaryHit)

        vm.dismissBoundaryHint()

        assertNull(vm.uiState.first().boundaryHit)
    }

    @Test
    fun `no boundary hint when navigating within range`() = runTest {
        val settings = FakeSettingsRepository(initialLastPage = 300)
        val vm = buildViewModel(settings = settings)
        advanceUntilIdle()

        vm.nextPage()
        advanceUntilIdle()

        assertNull(vm.uiState.first().boundaryHit)
    }
}
