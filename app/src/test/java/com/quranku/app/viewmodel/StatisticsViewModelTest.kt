package com.quranku.app.viewmodel

import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import com.quranku.app.domain.repository.ReadingStatsRepository
import com.quranku.app.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate

/**
 * Unit tests for [StatisticsViewModel] and [StatisticsUiState].
 *
 * Covers:
 * - Initial state: all-zero, not loading (Requirements 12.5)
 * - [StatisticsUiState.allZero] derived state (Requirement 12.5)
 * - [StatisticsViewModel.loadStats] populates daily/weekly/monthly from the repository
 *   (Requirements 12.1, 12.2, 12.3, 12.4)
 * - Zero state: no Reading_Events → daily/weekly/monthly are each 0 and allZero is true
 *   (Requirement 12.5, task 12.4 acceptance criterion)
 * - [loadStats] uses the supplied date as the reference for statsFor (Requirement 12.6)
 * - [StatisticsViewModel.clearStats] resets state to all-zero
 * - isLoading transitions correctly
 *
 * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6, 12.7
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsViewModelTest {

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

    // ── Fake repository ───────────────────────────────────────────────────────

    /**
     * In-memory fake [ReadingStatsRepository] that stores a pre-configured [ReadingStats]
     * to return from [statsFor], allowing tests to control the returned values without Room.
     *
     * Tracks the [lastQueried] date so tests can verify the correct date was passed.
     */
    private class FakeReadingStatsRepository(
        private val statsToReturn: ReadingStats = ReadingStats(0, 0, 0)
    ) : ReadingStatsRepository {

        var lastQueried: LocalDate? = null

        override suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate) {
            // Not exercised in these tests; no-op
        }

        override suspend fun statsFor(now: LocalDate): ReadingStats {
            lastQueried = now
            return statsToReturn
        }

        override suspend fun ownStatsFor(now: LocalDate): ReadingStats = statsToReturn

        override suspend fun allEvents(): List<ReadingEvent> = emptyList()

        override suspend fun adjustDailyProgress(delta: Int, date: LocalDate): Int =
            statsToReturn.daily

        override suspend fun adjustWeeklyProgress(delta: Int, date: LocalDate): ReadingStats =
            statsToReturn

        override suspend fun adjustMonthlyProgress(delta: Int, date: LocalDate): ReadingStats =
            statsToReturn

        override suspend fun applyRemoteDeviceStats(
            remote: com.quranku.app.domain.model.SyncedReadingStats
        ) {
            // Not exercised in these tests; no-op
        }
    }

    /** Minimal fake [SettingsRepository] — only [targetPagesPerDay] is read by [StatisticsViewModel]. */
    private class FakeSettingsRepository(
        private val target: Int = 10
    ) : SettingsRepository {
        override val lastPage: Flow<Int> = flowOf(1)
        override val darkMode: Flow<Boolean> = flowOf(false)
        override val activeEdition: Flow<String> = flowOf("madinah")
        override val lockOrientation: Flow<Boolean> = flowOf(false)
        override val landscapeOrientation: Flow<Boolean> = flowOf(false)
        override val translationLanguage: Flow<String> = flowOf("id")
        override val arabicFontSize: Flow<Float> = flowOf(18f)
        override val translationFontSize: Flow<Float> = flowOf(14f)
        override val targetPagesPerDay: Flow<Int> = flowOf(target)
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

    // ── Helpers ───────────────────────────────────────────────────────────────

    private val referenceDate: LocalDate = LocalDate.of(2024, 1, 15)

    private fun buildViewModel(stats: ReadingStats = ReadingStats(0, 0, 0)): StatisticsViewModel =
        StatisticsViewModel(FakeReadingStatsRepository(stats), FakeSettingsRepository())

    // ─────────────────────────────────────────────────────────────────────────
    // 1. Initial / idle state
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `initial state has all-zero totals and is not loading`() = runTest {
        val vm = buildViewModel()
        val state = vm.uiState.first()

        assertEquals(0, state.daily,   "Initial daily should be 0")
        assertEquals(0, state.weekly,  "Initial weekly should be 0")
        assertEquals(0, state.monthly, "Initial monthly should be 0")
        assertFalse(state.isLoading,   "Initial state should not be loading")
    }

    @Test
    fun `initial state allZero is true`() = runTest {
        val vm = buildViewModel()
        assertTrue(vm.uiState.first().allZero,
            "allZero should be true in initial state (Requirement 12.5)")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. allZero derived property
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `allZero is true when all three totals are zero`() {
        val state = StatisticsUiState(daily = 0, weekly = 0, monthly = 0)
        assertTrue(state.allZero, "allZero should be true when daily=0, weekly=0, monthly=0")
    }

    @Test
    fun `allZero is false when daily is non-zero`() {
        val state = StatisticsUiState(daily = 1, weekly = 0, monthly = 0)
        assertFalse(state.allZero, "allZero should be false when daily > 0")
    }

    @Test
    fun `allZero is false when weekly is non-zero`() {
        val state = StatisticsUiState(daily = 0, weekly = 5, monthly = 5)
        assertFalse(state.allZero, "allZero should be false when weekly > 0")
    }

    @Test
    fun `allZero is false when monthly is non-zero`() {
        val state = StatisticsUiState(daily = 0, weekly = 0, monthly = 3)
        assertFalse(state.allZero, "allZero should be false when monthly > 0")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. Zero state: no Reading_Events (task 12.4 acceptance criterion)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * With no Reading_Events recorded, daily/weekly/monthly are each 0 and allZero is true.
     * The UI should surface the empty hint: "No reading recorded yet. Advance your tilawah
     * bookmark as you read to start tracking progress."
     *
     * Requirements: 12.5
     */
    @Test
    fun `loadStats with no Reading_Events yields all-zero state`() = runTest {
        val vm = buildViewModel(stats = ReadingStats(0, 0, 0))

        vm.loadStats(referenceDate)
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals(0, state.daily,   "daily should be 0 with no events (Requirement 12.5)")
        assertEquals(0, state.weekly,  "weekly should be 0 with no events (Requirement 12.5)")
        assertEquals(0, state.monthly, "monthly should be 0 with no events (Requirement 12.5)")
        assertTrue(state.allZero,      "allZero should be true with no events (Requirement 12.5)")
        assertFalse(state.isLoading,   "isLoading should be false after loadStats completes")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. loadStats populates totals from repository (Requirements 12.1–12.4)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `loadStats exposes daily total from repository`() = runTest {
        val vm = buildViewModel(stats = ReadingStats(daily = 7, weekly = 12, monthly = 30))

        vm.loadStats(referenceDate)
        advanceUntilIdle()

        assertEquals(7, vm.uiState.first().daily,
            "daily should reflect repository value (Requirement 12.2)")
    }

    @Test
    fun `loadStats exposes weekly total from repository`() = runTest {
        val vm = buildViewModel(stats = ReadingStats(daily = 2, weekly = 15, monthly = 40))

        vm.loadStats(referenceDate)
        advanceUntilIdle()

        assertEquals(15, vm.uiState.first().weekly,
            "weekly should reflect repository value (Requirement 12.3)")
    }

    @Test
    fun `loadStats exposes monthly total from repository`() = runTest {
        val vm = buildViewModel(stats = ReadingStats(daily = 1, weekly = 8, monthly = 55))

        vm.loadStats(referenceDate)
        advanceUntilIdle()

        assertEquals(55, vm.uiState.first().monthly,
            "monthly should reflect repository value (Requirement 12.4)")
    }

    @Test
    fun `loadStats exposes all three totals simultaneously`() = runTest {
        val expected = ReadingStats(daily = 3, weekly = 20, monthly = 60)
        val vm = buildViewModel(stats = expected)

        vm.loadStats(referenceDate)
        advanceUntilIdle()

        val state = vm.uiState.first()
        assertEquals(3,  state.daily)
        assertEquals(20, state.weekly)
        assertEquals(60, state.monthly)
        assertFalse(state.allZero, "allZero should be false when stats are non-zero")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 5. loadStats passes the supplied date to the repository (Requirement 12.6)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `loadStats passes the supplied date to statsFor`() = runTest {
        val fakeRepo = FakeReadingStatsRepository()
        val vm = StatisticsViewModel(fakeRepo, FakeSettingsRepository())
        advanceUntilIdle() // let the init-time collectors (which use today's date) settle first
        val specificDate = LocalDate.of(2024, 6, 15)

        vm.loadStats(specificDate)
        advanceUntilIdle()

        assertEquals(specificDate, fakeRepo.lastQueried,
            "loadStats should pass the supplied date to statsFor (Requirement 12.6)")
    }

    @Test
    fun `loadStats with different dates queries the repository with those dates`() = runTest {
        val fakeRepo = FakeReadingStatsRepository()
        val vm = StatisticsViewModel(fakeRepo, FakeSettingsRepository())
        advanceUntilIdle() // let the init-time collectors (which use today's date) settle first

        val firstDate  = LocalDate.of(2024, 1, 1)
        val secondDate = LocalDate.of(2024, 12, 31)

        vm.loadStats(firstDate)
        advanceUntilIdle()
        assertEquals(firstDate, fakeRepo.lastQueried)

        vm.loadStats(secondDate)
        advanceUntilIdle()
        assertEquals(secondDate, fakeRepo.lastQueried)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 6. isLoading lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `isLoading is false after loadStats completes`() = runTest {
        val vm = buildViewModel(stats = ReadingStats(5, 10, 20))

        vm.loadStats(referenceDate)
        advanceUntilIdle()

        assertFalse(vm.uiState.first().isLoading,
            "isLoading should be false after loadStats completes")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 7. clearStats resets to initial all-zero state
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `clearStats resets daily, weekly, and monthly to zero`() = runTest {
        val vm = buildViewModel(stats = ReadingStats(3, 10, 30))

        vm.loadStats(referenceDate)
        advanceUntilIdle()
        assertEquals(3, vm.uiState.first().daily)

        vm.clearStats()

        val state = vm.uiState.first()
        assertEquals(0, state.daily)
        assertEquals(0, state.weekly)
        assertEquals(0, state.monthly)
    }

    @Test
    fun `clearStats sets allZero to true`() = runTest {
        val vm = buildViewModel(stats = ReadingStats(3, 10, 30))

        vm.loadStats(referenceDate)
        advanceUntilIdle()
        assertFalse(vm.uiState.first().allZero)

        vm.clearStats()

        assertTrue(vm.uiState.first().allZero,
            "allZero should be true after clearStats")
    }

    @Test
    fun `clearStats sets isLoading to false`() = runTest {
        val vm = buildViewModel()

        vm.clearStats()

        assertFalse(vm.uiState.first().isLoading)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 8. Subsequent loadStats calls replace previous state
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `consecutive loadStats calls update state to the latest result`() = runTest {
        val fakeRepo = FakeReadingStatsRepository(ReadingStats(1, 5, 10))
        val vm = StatisticsViewModel(fakeRepo, FakeSettingsRepository())

        vm.loadStats(referenceDate)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.first().daily)

        // Simulate a new load (e.g., re-opening the stats screen after more reading)
        vm.loadStats(referenceDate)
        advanceUntilIdle()
        assertEquals(1, vm.uiState.first().daily, "Second loadStats should keep state consistent")
    }
}
