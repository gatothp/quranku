package com.quranku.app.data

import com.quranku.app.data.room.ReadingEventDao
import com.quranku.app.data.room.ReadingEventEntity
import com.quranku.app.data.room.SyncedStatsDao
import com.quranku.app.data.room.SyncedStatsEntity
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import com.quranku.app.domain.repository.ReadingStatsRepository
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate

/**
 * Unit tests for [ReadingStatsRepository.aggregate] (pure logic) and
 * [ReadingStatsRepositoryImpl] (with in-memory fake DAOs).
 *
 * The [ReadingStatsRepository.aggregate] function is the property-tested core of the
 * Statistics feature; these example-based tests cover key edge cases and boundary
 * conditions (Requirements 12.2 – 12.6).
 *
 * Periods follow the fixed-band model documented on [ReadingStatsRepository]:
 * - Daily: same calendar date.
 * - Weekly: fixed 7-day bands anchored to the 1st of the month (1-7, 8-14, 15-21,
 *   22-28, 29-end), matched via [ReadingStatsRepository.weekBand].
 * - Monthly: same calendar month/year.
 *
 * [ReadingStatsRepositoryImpl] is tested via minimal in-memory fake DAOs, keeping the
 * JVM tests free of Android/Room runtime dependencies.
 */
class ReadingStatsRepositoryTest {

    // A stable reference date: Monday 2024-01-15 (band 3: days 15–21), mid-month.
    private val referenceDate: LocalDate = LocalDate.of(2024, 1, 15)

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Returns the first day of the fixed week band containing [date]. */
    private fun bandStart(date: LocalDate): LocalDate {
        val start = when {
            date.dayOfMonth <= 7  -> 1
            date.dayOfMonth <= 14 -> 8
            date.dayOfMonth <= 21 -> 15
            date.dayOfMonth <= 28 -> 22
            else                   -> 29
        }
        return date.withDayOfMonth(start)
    }

    /** Returns the last day of the fixed week band containing [date]. */
    private fun bandEnd(date: LocalDate): LocalDate {
        val daysInMonth = date.month.length(date.isLeapYear)
        val end = when {
            date.dayOfMonth <= 7  -> 7
            date.dayOfMonth <= 14 -> 14
            date.dayOfMonth <= 21 -> 21
            date.dayOfMonth <= 28 -> 28
            else                   -> daysInMonth
        }
        return date.withDayOfMonth(end)
    }

    private fun event(pages: Int, date: LocalDate) = ReadingEvent(pagesRead = pages, date = date)

    private fun aggregate(events: List<ReadingEvent>, ref: LocalDate = referenceDate): ReadingStats =
        ReadingStatsRepository.aggregate(events, ref)

    // ─────────────────────────────────────────────────────────────────────────
    // aggregate – empty list
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `aggregate on empty list yields all zeros`() {
        val stats = aggregate(emptyList())
        assertEquals(ReadingStats(0, 0, 0), stats)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // aggregate – daily
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `aggregate sums pages on the exact reference day`() {
        val events = listOf(
            event(5, referenceDate),
            event(3, referenceDate)
        )
        val stats = aggregate(events)
        assertEquals(8, stats.daily)
    }

    @Test
    fun `aggregate daily is 0 when no event falls on reference day`() {
        val events = listOf(event(10, referenceDate.minusDays(1)))
        val stats = aggregate(events)
        assertEquals(0, stats.daily)
    }

    @Test
    fun `aggregate daily excludes events from the day before`() {
        val events = listOf(
            event(7, referenceDate.minusDays(1)),
            event(3, referenceDate)
        )
        val stats = aggregate(events)
        assertEquals(3, stats.daily)
    }

    @Test
    fun `aggregate daily excludes events from the day after`() {
        val events = listOf(
            event(4, referenceDate.plusDays(1)),
            event(2, referenceDate)
        )
        val stats = aggregate(events)
        assertEquals(2, stats.daily)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // aggregate – weekly (fixed band)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `aggregate sums pages for events within the same week band`() {
        val start = bandStart(referenceDate)
        val events = listOf(
            event(5, start),
            event(3, start.plusDays(2)),
            event(2, referenceDate)
        )
        val stats = aggregate(events)
        assertEquals(10, stats.weekly)
    }

    @Test
    fun `aggregate weekly is 0 when all events are outside the reference band`() {
        val prevBand = bandStart(referenceDate).minusDays(1) // day 14 → band 2
        val events = listOf(event(10, prevBand))
        val stats = aggregate(events)
        assertEquals(0, stats.weekly)
    }

    @Test
    fun `aggregate weekly excludes the day before the band start`() {
        val start = bandStart(referenceDate)
        val events = listOf(
            event(9, start.minusDays(1)),
            event(1, start)
        )
        val stats = aggregate(events)
        assertEquals(1, stats.weekly)
    }

    @Test
    fun `aggregate weekly excludes the day after the band end`() {
        val end = bandEnd(referenceDate)
        val events = listOf(
            event(9, end.plusDays(1)),
            event(1, end)
        )
        val stats = aggregate(events)
        assertEquals(1, stats.weekly)
    }

    @Test
    fun `aggregate weekly includes both the band start and band end`() {
        val start = bandStart(referenceDate)
        val end = bandEnd(referenceDate)
        val events = listOf(event(4, start), event(6, end))
        val stats = aggregate(events)
        assertEquals(10, stats.weekly)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // aggregate – monthly
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `aggregate sums pages for events within the same calendar month`() {
        // referenceDate is 2024-01-15; January has 31 days
        val lastDayOfMonth = referenceDate.withDayOfMonth(
            referenceDate.month.length(referenceDate.isLeapYear)
        )
        val events = listOf(
            event(5, referenceDate.withDayOfMonth(1)),
            event(3, referenceDate.withDayOfMonth(15)),
            event(2, lastDayOfMonth)
        )
        val stats = aggregate(events)
        assertEquals(10, stats.monthly)
    }

    @Test
    fun `aggregate monthly is 0 when all events are in a different month`() {
        val prevMonth = referenceDate.minusMonths(1)
        val events = listOf(event(10, prevMonth))
        val stats = aggregate(events)
        assertEquals(0, stats.monthly)
    }

    @Test
    fun `aggregate monthly excludes events from the previous month`() {
        val lastDayPrevMonth = referenceDate.withDayOfMonth(1).minusDays(1)
        val events = listOf(
            event(9, lastDayPrevMonth),
            event(1, referenceDate.withDayOfMonth(1))
        )
        val stats = aggregate(events)
        assertEquals(1, stats.monthly)
    }

    @Test
    fun `aggregate monthly excludes events from the next month`() {
        val firstDayNextMonth = referenceDate.plusMonths(1).withDayOfMonth(1)
        val events = listOf(
            event(9, firstDayNextMonth),
            event(1, referenceDate)
        )
        val stats = aggregate(events)
        assertEquals(1, stats.monthly)
    }

    @Test
    fun `aggregate monthly includes first and last day of the month`() {
        val firstDay = referenceDate.withDayOfMonth(1)
        val lastDay = referenceDate.withDayOfMonth(
            referenceDate.month.length(referenceDate.isLeapYear)
        )
        val events = listOf(event(4, firstDay), event(6, lastDay))
        val stats = aggregate(events)
        assertEquals(10, stats.monthly)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // aggregate – combined (daily is a subset of weekly which is a subset of monthly)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `aggregate daily is always a subset of weekly total`() {
        val events = listOf(
            event(3, referenceDate),                    // counts for all three
            event(5, referenceDate.plusDays(1)),         // same band, different day: weekly + monthly only
            event(2, referenceDate.withDayOfMonth(1))    // counts for monthly only (different band)
        )
        val stats = aggregate(events)
        // Daily is exactly what's on referenceDate
        assertEquals(3, stats.daily)
        // Weekly >= daily
        assert(stats.weekly >= stats.daily) {
            "weekly (${stats.weekly}) should be >= daily (${stats.daily})"
        }
        // Monthly >= weekly
        assert(stats.monthly >= stats.weekly) {
            "monthly (${stats.monthly}) should be >= weekly (${stats.weekly})"
        }
    }

    @Test
    fun `aggregate with events spanning multiple periods aggregates each correctly`() {
        // Build events across several bands and months
        val prevBandDate = bandStart(referenceDate).minusDays(1) // previous band, same month
        val prevMonthDate = referenceDate.minusMonths(1)

        val events = listOf(
            event(10, referenceDate),    // day + week + month
            event(5, prevBandDate),      // same month, different band
            event(3, prevMonthDate)      // previous month — excluded from all three periods
        )
        val stats = aggregate(events)

        assertEquals(10, stats.daily)
        // weekly: only events in same band as referenceDate
        assertEquals(10, stats.weekly)
        // monthly: today's event + the previous-band (but same month) event
        assertEquals(15, stats.monthly)
        // previous month event should not be counted in any period
        val prevMonthStats = aggregate(listOf(event(3, prevMonthDate)))
        assertEquals(0, prevMonthStats.daily, "prev month event should not count for daily")
        assertEquals(0, prevMonthStats.weekly, "prev month event should not count for weekly")
        assertEquals(0, prevMonthStats.monthly, "prev month event should not count for monthly")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // aggregate – year boundary
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `aggregate does not count same month in different year`() {
        // referenceDate is in January 2024; create an event in January 2023
        val sameMonthLastYear = referenceDate.minusYears(1)
        val events = listOf(
            event(10, sameMonthLastYear),
            event(3, referenceDate)
        )
        val stats = aggregate(events)
        // Monthly should only count the 2024 January event
        assertEquals(3, stats.monthly)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ReadingStatsRepositoryImpl – in-memory fake DAOs
    // ─────────────────────────────────────────────────────────────────────────

    /** In-memory fake DAO — no Room, no Android runtime needed. */
    private class FakeReadingEventDao : ReadingEventDao {
        val events = mutableListOf<ReadingEventEntity>()
        private var nextId = 1L

        override suspend fun insert(event: ReadingEventEntity) {
            events.add(event.copy(id = nextId++))
        }

        override suspend fun getAllEvents(): List<ReadingEventEntity> = events.toList()

        override suspend fun deleteEvent(id: Long) {
            events.removeAll { it.id == id }
        }
    }

    /** In-memory fake DAO for the `synced_stats` table — no remote devices by default. */
    private class FakeSyncedStatsDao : SyncedStatsDao {
        private val byDevice = mutableMapOf<String, SyncedStatsEntity>()

        override suspend fun upsert(stats: SyncedStatsEntity) {
            byDevice[stats.deviceId] = stats
        }

        override suspend fun getAll(): List<SyncedStatsEntity> = byDevice.values.toList()

        override suspend fun getForDevice(deviceId: String): SyncedStatsEntity? = byDevice[deviceId]

        override suspend fun deleteForDevice(deviceId: String) {
            byDevice.remove(deviceId)
        }

        override suspend fun deleteAll() {
            byDevice.clear()
        }
    }

    private lateinit var fakeDao: FakeReadingEventDao
    private lateinit var fakeSyncedStatsDao: FakeSyncedStatsDao
    private lateinit var repository: ReadingStatsRepositoryImpl

    @BeforeEach
    fun setUpRepo() {
        fakeDao = FakeReadingEventDao()
        fakeSyncedStatsDao = FakeSyncedStatsDao()
        repository = ReadingStatsRepositoryImpl(
            eventDao = fakeDao,
            syncedStatsDao = fakeSyncedStatsDao,
            deviceIdProvider = { "test-device" }
        )
    }

    @Test
    fun `recordReadingEvent persists the event and allEvents returns it`() = runTest {
        repository.recordReadingEvent(5, referenceDate)
        val events = repository.allEvents()
        assertEquals(1, events.size)
        assertEquals(5, events[0].pagesRead)
        assertEquals(referenceDate, events[0].date)
    }

    @Test
    fun `recordReadingEvent with positive pages succeeds`() = runTest {
        repository.recordReadingEvent(1, referenceDate)
        assertEquals(1, repository.allEvents().size)
    }

    @Test
    fun `recordReadingEvent with zero pages throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            runTest {
                repository.recordReadingEvent(0, referenceDate)
            }
        }
    }

    @Test
    fun `recordReadingEvent with negative pages throws IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) {
            runTest {
                repository.recordReadingEvent(-3, referenceDate)
            }
        }
    }

    @Test
    fun `allEvents returns events in insertion order`() = runTest {
        repository.recordReadingEvent(3, referenceDate.minusDays(2))
        repository.recordReadingEvent(7, referenceDate.minusDays(1))
        repository.recordReadingEvent(1, referenceDate)
        val events = repository.allEvents()
        assertEquals(listOf(3, 7, 1), events.map { it.pagesRead })
    }

    @Test
    fun `statsFor with no events returns all zeros`() = runTest {
        val stats = repository.statsFor(referenceDate)
        assertEquals(ReadingStats(0, 0, 0), stats)
    }

    @Test
    fun `statsFor aggregates events for today correctly`() = runTest {
        repository.recordReadingEvent(4, referenceDate)
        repository.recordReadingEvent(6, referenceDate)
        val stats = repository.statsFor(referenceDate)
        assertEquals(10, stats.daily)
    }

    @Test
    fun `statsFor delegates to aggregate correctly`() = runTest {
        val dayInPrevMonth = referenceDate.minusMonths(1)
        repository.recordReadingEvent(5, referenceDate)
        repository.recordReadingEvent(3, dayInPrevMonth)  // excluded from all periods
        val stats = repository.statsFor(referenceDate)
        assertEquals(5, stats.daily)
        assertEquals(5, stats.monthly) // prev month event excluded
    }

    @Test
    fun `multiple events on different days are aggregated correctly by statsFor`() = runTest {
        repository.recordReadingEvent(2, referenceDate)
        repository.recordReadingEvent(3, bandEnd(referenceDate)) // same band, different day
        repository.recordReadingEvent(10, referenceDate.minusMonths(2)) // excluded

        val stats = repository.statsFor(referenceDate)
        assertEquals(2, stats.daily)
        assertEquals(5, stats.weekly) // today's 2 + band-start's 3
        assertEquals(5, stats.monthly) // same as weekly here, two-month-old event excluded
    }

    // ─────────────────────────────────────────────────────────────────────────
    // adjustDailyProgress / adjustWeeklyProgress / adjustMonthlyProgress
    // Rebuild approach: each adjustment is fully isolated.
    // Starting state for all tests: D=10, W=20, M=30
    //   bin1 (today) = 10, bin2 (non-today band) = 10, bin3 (non-band month) = 10
    // ─────────────────────────────────────────────────────────────────────────

    private suspend fun seedInitialState() {
        // bin1: 10 pages on referenceDate (today)
        repository.recordReadingEvent(10, referenceDate)
        // bin2: 10 pages on the last day of the same band (≠ today)
        repository.recordReadingEvent(10, bandEnd(referenceDate))
        // bin3: 10 pages on a day in a different band of the same month
        repository.recordReadingEvent(10, referenceDate.withDayOfMonth(1))
        // Verify seeded correctly
        val s = repository.statsFor(referenceDate)
        assertEquals(10, s.daily);  assertEquals(20, s.weekly);  assertEquals(30, s.monthly)
    }

    @Test
    fun `adjustDailyProgress isolates change to daily only`() = runTest {
        seedInitialState()
        repository.adjustDailyProgress(2, referenceDate)   // delta +2 → D:10→12
        val s = repository.statsFor(referenceDate)
        assertEquals(12, s.daily,   "daily should be 12")
        assertEquals(20, s.weekly,  "weekly must be unchanged")
        assertEquals(30, s.monthly, "monthly must be unchanged")
    }

    @Test
    fun `adjustDailyProgress decrease isolates change to daily only`() = runTest {
        seedInitialState()
        repository.adjustDailyProgress(-3, referenceDate)  // delta -3 → D:10→7
        val s = repository.statsFor(referenceDate)
        assertEquals(7,  s.daily,   "daily should be 7")
        assertEquals(20, s.weekly,  "weekly must be unchanged")
        assertEquals(30, s.monthly, "monthly must be unchanged")
    }

    @Test
    fun `adjustWeeklyProgress isolates change to weekly only`() = runTest {
        seedInitialState()
        repository.adjustWeeklyProgress(3, referenceDate)  // delta +3 → W:20→23
        val s = repository.statsFor(referenceDate)
        assertEquals(10, s.daily,   "daily must be unchanged")
        assertEquals(23, s.weekly,  "weekly should be 23")
        assertEquals(30, s.monthly, "monthly must be unchanged")
    }

    @Test
    fun `adjustWeeklyProgress decrease isolates change to weekly only`() = runTest {
        seedInitialState()
        repository.adjustWeeklyProgress(-5, referenceDate) // delta -5 → W:20→15
        val s = repository.statsFor(referenceDate)
        assertEquals(10, s.daily,   "daily must be unchanged")
        assertEquals(15, s.weekly,  "weekly should be 15")
        assertEquals(30, s.monthly, "monthly must be unchanged")
    }

    @Test
    fun `adjustMonthlyProgress isolates change to monthly only`() = runTest {
        seedInitialState()
        repository.adjustMonthlyProgress(5, referenceDate) // delta +5 → M:30→35
        val s = repository.statsFor(referenceDate)
        assertEquals(10, s.daily,   "daily must be unchanged")
        assertEquals(20, s.weekly,  "weekly must be unchanged")
        assertEquals(35, s.monthly, "monthly should be 35")
    }

    @Test
    fun `adjustMonthlyProgress decrease isolates change to monthly only`() = runTest {
        seedInitialState()
        repository.adjustMonthlyProgress(-5, referenceDate) // delta -5 → M:30→25
        val s = repository.statsFor(referenceDate)
        assertEquals(10, s.daily,   "daily must be unchanged")
        assertEquals(20, s.weekly,  "weekly must be unchanged")
        assertEquals(25, s.monthly, "monthly should be 25")
    }

    @Test
    fun `adjustDailyProgress works from all-bin1 state (natural reading)`() = runTest {
        // Natural state: all events on today, D=W=M=20
        repository.recordReadingEvent(20, referenceDate)
        assertEquals(20, repository.statsFor(referenceDate).daily)
        assertEquals(20, repository.statsFor(referenceDate).weekly)

        repository.adjustDailyProgress(-8, referenceDate)  // D:20→12
        val s = repository.statsFor(referenceDate)
        assertEquals(12, s.daily,   "daily should be 12")
        assertEquals(20, s.weekly,  "weekly must be unchanged")
        assertEquals(20, s.monthly, "monthly must be unchanged")
    }

    @Test
    fun `adjustWeeklyProgress works from all-bin1 state (natural reading)`() = runTest {
        // Natural state: D=W=M=20 (all bin1, bin2=0, bin3=0).
        // Setting W=23 when M was only 20 would violate M ≥ W, so M is naturally
        // bumped to 23 (the minimum valid monthly). This is correct behaviour.
        repository.recordReadingEvent(20, referenceDate)

        repository.adjustWeeklyProgress(3, referenceDate)  // W:20→23
        val s = repository.statsFor(referenceDate)
        assertEquals(20, s.daily,   "daily must be unchanged")
        assertEquals(23, s.weekly,  "weekly should be 23")
        assertEquals(23, s.monthly, "monthly bumped to W when it was equal to old W")
    }

    @Test
    fun `adjustDailyProgress with zero delta is a no-op`() = runTest {
        repository.recordReadingEvent(8, referenceDate)
        val newDaily = repository.adjustDailyProgress(0, referenceDate)
        assertEquals(8, newDaily)
    }
}
