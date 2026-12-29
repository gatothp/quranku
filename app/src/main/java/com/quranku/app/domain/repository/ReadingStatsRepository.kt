package com.quranku.app.domain.repository

import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import java.time.LocalDate

/**
 * Records forward-only tilawah Reading_Events and aggregates them into
 * day / fixed-week / month totals for the Progres Tilawah feature.
 *
 * ## Period definitions
 *
 * **Daily** — resets at 00:00 every day.
 *   - Counts events on the same calendar date as [referenceDate].
 *
 * **Weekly** — fixed 7-day bands anchored to the 1st of each month,
 *   resetting at 00:00 on the 1st, 8th, 15th, 22nd, 29th, and 1st of the
 *   following month:
 *   - Week A: day  1 – 7
 *   - Week B: day  8 – 14
 *   - Week C: day 15 – 21
 *   - Week D: day 22 – 28
 *   - Week E: day 29 – end of month
 *   An event falls in the same week as [referenceDate] if both share the same
 *   month/year *and* the same band.
 *
 * **Monthly** — resets at 00:00 on the 1st of each month.
 *   - Counts events in the same calendar month and year as [referenceDate].
 *
 * ## Backward-move rule
 * Only *forward* tilawah advances are recorded as events (handled by the
 * bookmark layer). Moving the bookmark backward never creates an event, so
 * no deduction logic is needed here.
 *
 * ## Progress bar cap
 * The UI clamps progress fractions to [0, 1] (max 100 %). The repository
 * only returns raw page totals; clamping is the UI/ViewModel's responsibility.
 */
interface ReadingStatsRepository {

    /**
     * Persists a [ReadingEvent].
     *
     * [pagesRead] must be positive (the forward page delta of a tilawah advance).
     * [date] is the device-local calendar date on which the advance occurred.
     */
    suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate)

    /**
     * Returns the combined day/week/month totals as of [now] for display.
     *
     * This is the sum of this device's own contribution ([ownStatsFor]) plus every
     * cached remote device's contribution whose reference date still falls in the
     * current period. This is the value shown to the user.
     */
    suspend fun statsFor(now: LocalDate): ReadingStats

    /**
     * Returns ONLY this device's own contribution as of [now], computed purely from
     * local reading events. This is what gets uploaded as this device's per-device
     * counter — never the combined total, which would double-count on merge.
     */
    suspend fun ownStatsFor(now: LocalDate): ReadingStats

    /** Returns all persisted [ReadingEvent]s in insertion order. */
    suspend fun allEvents(): List<ReadingEvent>

    /**
     * Adjusts the daily progress by a delta.
     *
     * [delta] can be positive (increase) or negative (decrease).
     * If [delta] is 0, this is a no-op.
     *
     * For positive delta: records a new [ReadingEvent] with pagesRead = delta.
     * For negative delta: removes recent reading events in reverse chronological order
     * until the total removed matches abs(delta).
     *
     * Dates are applied as LocalDate.now() (current device-local day).
     *
     * Returns the new daily total after adjustment.
     */
    suspend fun adjustDailyProgress(delta: Int, date: LocalDate = LocalDate.now()): Int

    /**
     * Adjusts the weekly (band) progress by [delta] pages relative to [date].
     *
     * For positive delta: records an event on the first day of [date]'s week band.
     * For negative delta: removes events within the week band, preferring non-today
     * events first to preserve the daily total where possible.
     *
     * Returns the updated [ReadingStats] after adjustment.
     */
    suspend fun adjustWeeklyProgress(delta: Int, date: LocalDate = LocalDate.now()): ReadingStats

    /**
     * Adjusts the monthly progress by [delta] pages relative to [date].
     *
     * For positive delta: records an event on the first day of [date]'s month.
     * For bands 2–5 this date is outside the current week band, so weekly/daily
     * totals are unaffected. For band 1 (days 1–7) the event also counts toward
     * weekly (unavoidable in that period).
     * For negative delta: removes events within the month, preferring non-week-band
     * events first to preserve the weekly total where possible.
     *
     * Returns the updated [ReadingStats] after adjustment.
     */
    suspend fun adjustMonthlyProgress(delta: Int, date: LocalDate = LocalDate.now()): ReadingStats

    /**
     * Sets local reading events so that [statsFor] returns exactly the provided
     * values for [referenceDate]'s periods. Used when pulling authoritative stats
     * from Firestore (last-write-wins sync model).
     *
     * Clears all local events for the day / week band / month of [referenceDate]
     * and reconstructs the three bins to match daily/weekly/monthly exactly.
     */
    suspend fun setStatsFromSync(daily: Int, weekly: Int, monthly: Int, referenceDate: LocalDate)

    companion object {

        /**
         * Returns the fixed-week band number (1–5) for a given day-of-month.
         *
         *  1–7  → band 1
         *  8–14 → band 2
         * 15–21 → band 3
         * 22–28 → band 4
         * 29+   → band 5
         */
        fun weekBand(dayOfMonth: Int): Int = when {
            dayOfMonth <= 7  -> 1
            dayOfMonth <= 14 -> 2
            dayOfMonth <= 21 -> 3
            dayOfMonth <= 28 -> 4
            else             -> 5
        }

        /**
         * Pure aggregation using the fixed-period definitions.
         *
         * - **Daily**:   events on the same date as [referenceDate]
         * - **Weekly**:  events in the same month/year *and* same [weekBand]
         * - **Monthly**: events in the same calendar month and year
         *
         * Each total is 0 when no events fall in the period.
         */
        fun aggregate(events: List<ReadingEvent>, referenceDate: LocalDate): ReadingStats {
            val refBand = weekBand(referenceDate.dayOfMonth)

            var daily   = 0
            var weekly  = 0
            var monthly = 0

            for (event in events) {
                val d = event.date

                // Daily
                if (d == referenceDate) {
                    daily += event.pagesRead
                }

                // Same calendar month/year
                val sameMonth = d.year == referenceDate.year && d.month == referenceDate.month

                if (sameMonth) {
                    monthly += event.pagesRead

                    // Weekly: same fixed band within the same month
                    if (weekBand(d.dayOfMonth) == refBand) {
                        weekly += event.pagesRead
                    }
                }
            }

            return ReadingStats(daily = daily, weekly = weekly, monthly = monthly)
        }
    }
}
