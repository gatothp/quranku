package com.quranku.app.data

import com.quranku.app.data.room.ReadingEventDao
import com.quranku.app.data.room.ReadingEventEntity
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import com.quranku.app.domain.repository.ReadingStatsRepository
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Unit tests for [ReadingStatsRepository.aggregate] (pure logic) and
 * [ReadingStatsRepositoryImpl] (with an in-memory fake DAO).
 *
 * The [ReadingStatsRepository.aggregate] function is the property-tested core of the
 * Statistics feature; these example-based tests cover key edge cases and boundary
 * conditions (Requirements 12.2 – 12.6).
 *
 * [ReadingStatsRepositoryImpl] is tested via a minimal in-memory [ReadingEventDao]
 * implementation, keeping the JVM tests free of Android/Room runtime dependencies.
 */
class ReadingStatsRepositoryTest {

    // A stable reference date: Monday 2024-01-15 (in the middle of a week and month).
    private val referenceDate: LocalDate = LocalDate.of(2024, 1, 15)

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Returns the first day of the week containing [date] according to the default locale. */
    private fun weekStart(date: LocalDate): LocalDate {
        val weekFields = WeekFields.of(Locale.getDefault())
        return date.with(weekFields.dayOfWeek(), 1)
    }

    /** Returns the last day of the week containing [date] according to the default locale. */
    private fun weekEnd(date: LocalDate): LocalDate {
        val weekFields = WeekFields.of(Locale.getDefault())
        return date.with(weekFields.dayOfWeek(), 7)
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
    // aggregate – weekly
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `aggregate sums pages for events within the same week`() {
        val start = weekStart(referenceDate)
        val events = listOf(
            event(5, start),
            event(3, start.plusDays(2)),
            event(2, referenceDate)
        )
        val stats = aggregate(events)
        assertEquals(10, stats.weekly)
    }

    @Test
    fun `aggregate weekly is 0 when all events are outside the reference week`() {
        val prevWeek = referenceDate.minusWeeks(1)
        val events = listOf(event(10, prevWeek))
        val stats = aggregate(events)
        assertEquals(0, stats.weekly)
    }

    @Test
    fun `aggregate weekly excludes the day before the week start`() {
        val start = weekStart(referenceDate)
        val events = listOf(
            event(9, start.minusDays(1)),
            event(1, start)
        )
        val stats = aggregate(events)
        assertEquals(1, stats.weekly)
    }

    @Test
    fun `aggregate weekly excludes the day after the week end`() {
        val end = weekEnd(referenceDate)
        val events = listOf(
            event(9, end.plusDays(1)),
            event(1, end)
        )
        val stats = aggregate(events)
        assertEquals(1, stats.weekly)
    }

    @Test
    fun `aggregate weekly includes both the week start and week end`() {
        val start = weekStart(referenceDate)
        val end = weekEnd(referenceDate)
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
            event(3, referenceDate),                   // counts for all three
            event(5, weekStart(referenceDate)),        // counts for weekly + monthly only
            event(2, referenceDate.withDayOfMonth(1)) // counts for monthly only (may not be in same week)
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
        // Build events across several weeks and months
        val thisMonthPrevWeek = weekStart(referenceDate).minusWeeks(1)
        val prevMonthDate = referenceDate.minusMonths(1)

        val events = listOf(
            event(10, referenceDate),        // day + week + month
            event(5, thisMonthPrevWeek),     // may be in same month depending on locale week start
            event(3, prevMonthDate)          // previous month — excluded from all three periods
        )
        val stats = aggregate(events)

        assertEquals(10, stats.daily)
        // weekly: only events in same week as referenceDate
        assert(stats.weekly >= 10) { "weekly should include today's 10 pages" }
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
    // ReadingStatsRepositoryImpl – in-memory fake DAO
    // ─────────────────────────────────────────────────────────────────────────

    /** In-memory fake DAO — no Room, no Android runtime needed. */
    private class FakeReadingEventDao : ReadingEventDao {
        private val events = mutableListOf<ReadingEventEntity>()
        private var nextId = 1L

        override suspend fun insert(event: ReadingEventEntity) {
            events.add(event.copy(id = nextId++))
        }

        override suspend fun getAllEvents(): List<ReadingEventEntity> = events.toList()
    }

    private lateinit var fakeDao: FakeReadingEventDao
    private lateinit var repository: ReadingStatsRepositoryImpl

    @BeforeEach
    fun setUpRepo() {
        fakeDao = FakeReadingEventDao()
        repository = ReadingStatsRepositoryImpl(fakeDao)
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
        repository.recordReadingEvent(3, weekStart(referenceDate))
        repository.recordReadingEvent(10, referenceDate.minusMonths(2)) // excluded

        val stats = repository.statsFor(referenceDate)
        assertEquals(2, stats.daily)
        assert(stats.weekly >= 2) { "weekly should include at least today's 2" }
        // monthly: only events within same year-month
        val monthlyExpected = listOf(
            event(2, referenceDate),
            event(3, weekStart(referenceDate))
        ).filter { e ->
            e.date.year == referenceDate.year && e.date.month == referenceDate.month
        }.sumOf { it.pagesRead }
        assertEquals(monthlyExpected, stats.monthly)
    }
}
