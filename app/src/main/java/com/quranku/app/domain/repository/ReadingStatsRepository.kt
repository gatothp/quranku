package com.quranku.app.domain.repository

import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

/**
 * Records Reading_Events (driven by the bookmark layer on forward tilawah advances)
 * and aggregates them into day/week/month pages-read totals for the Statistics feature,
 * backed by its own Room table.
 *
 * The aggregation logic is a pure companion-object function so it can be
 * property-tested without any I/O (Requirement 12).
 */
interface ReadingStatsRepository {

    /**
     * Persists a [ReadingEvent]. [pagesRead] must be a positive page-delta and [date]
     * is the device-local calendar date on which the forward tilawah advance occurred.
     * Called by [BookmarkRepository] when the Tilawah_Bookmark advances strictly forward.
     *
     * Requirements: 3.8, 12.7
     */
    suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate)

    /**
     * Returns the day/week/month pages-read totals as of [now], using device-local
     * calendar boundaries. Implemented as [aggregate](allEvents(), now).
     *
     * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6
     */
    suspend fun statsFor(now: LocalDate): ReadingStats

    /**
     * Returns all recorded [ReadingEvent]s in insertion order.
     * Exposed for testing and for the pure [aggregate] function.
     *
     * Requirements: 12.7
     */
    suspend fun allEvents(): List<ReadingEvent>

    companion object {
        /**
         * Pure aggregation: sums [ReadingEvent.pagesRead] of events falling on the same
         * device-local day, week, and month as [referenceDate], producing three totals.
         *
         * - **Daily**:   events where [ReadingEvent.date] == [referenceDate]
         * - **Weekly**:  events where [ReadingEvent.date] falls in the ISO/locale week
         *                that contains [referenceDate], with the week start determined by
         *                [WeekFields] of the default [Locale].
         * - **Monthly**: events where [ReadingEvent.date] is in the same calendar month
         *                and year as [referenceDate].
         *
         * An empty period yields 0. (Requirement 12.5)
         *
         * Requirements: 12.2, 12.3, 12.4, 12.5, 12.6
         */
        fun aggregate(events: List<ReadingEvent>, referenceDate: LocalDate): ReadingStats {
            // Week boundaries from device-local default locale
            val weekFields = WeekFields.of(Locale.getDefault())
            val refWeekYear = referenceDate.get(weekFields.weekBasedYear())
            val refWeek = referenceDate.get(weekFields.weekOfWeekBasedYear())

            var daily = 0
            var weekly = 0
            var monthly = 0

            for (event in events) {
                val date = event.date

                // Daily: same exact date
                if (date == referenceDate) {
                    daily += event.pagesRead
                }

                // Weekly: same locale-week (same week number and week-based year)
                val eventWeekYear = date.get(weekFields.weekBasedYear())
                val eventWeek = date.get(weekFields.weekOfWeekBasedYear())
                if (eventWeekYear == refWeekYear && eventWeek == refWeek) {
                    weekly += event.pagesRead
                }

                // Monthly: same calendar month and year
                if (date.year == referenceDate.year && date.month == referenceDate.month) {
                    monthly += event.pagesRead
                }
            }

            return ReadingStats(daily = daily, weekly = weekly, monthly = monthly)
        }
    }
}
