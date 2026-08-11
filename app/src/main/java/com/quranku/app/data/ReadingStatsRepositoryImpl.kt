package com.quranku.app.data

import com.quranku.app.data.room.ReadingEventDao
import com.quranku.app.data.room.toDomain
import com.quranku.app.data.room.toEntity
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import com.quranku.app.domain.repository.ReadingStatsRepository
import java.time.LocalDate

/**
 * Room-backed implementation of [ReadingStatsRepository].
 *
 * Reading_Events are persisted in the `reading_events` table via [ReadingEventDao].
 * Statistics aggregation is fully delegated to the pure [ReadingStatsRepository.aggregate]
 * companion function, keeping calendar-bucketing logic free of Room and independently
 * property-testable (Requirement 12).
 *
 * @param dao the [ReadingEventDao] bound to the app's [AppDatabase] instance.
 *
 * Requirements: 3.8, 12.2, 12.3, 12.4, 12.5, 12.6, 12.7
 */
class ReadingStatsRepositoryImpl(
    private val dao: ReadingEventDao
) : ReadingStatsRepository {

    /**
     * Persists a single [ReadingEvent] for a forward Tilawah_Bookmark advance.
     *
     * [pagesRead] must be a positive integer (the page delta of the forward advance).
     * [date] is the device-local calendar date on which the advance occurred.
     *
     * Requirements: 3.8, 12.7
     */
    override suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate) {
        require(pagesRead > 0) {
            "pagesRead must be positive, got $pagesRead"
        }
        dao.insert(ReadingEvent(pagesRead = pagesRead, date = date).toEntity())
    }

    /**
     * Returns the day/week/month pages-read totals as of [now].
     *
     * Implemented as [ReadingStatsRepository.aggregate](allEvents(), now) so that the
     * pure aggregation logic handles all calendar-bucketing and yields 0 for empty
     * periods (Requirement 12.5).
     *
     * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6
     */
    override suspend fun statsFor(now: LocalDate): ReadingStats =
        ReadingStatsRepository.aggregate(allEvents(), now)

    /**
     * Returns all persisted [ReadingEvent]s in insertion order.
     *
     * Requirements: 12.7
     */
    override suspend fun allEvents(): List<ReadingEvent> =
        dao.getAllEvents().map { it.toDomain() }

    /**
     * Adjusts the daily progress by [delta].
     *
     * For positive delta: records a new [ReadingEvent] with pagesRead = delta.
     * For negative delta: removes recent reading events in reverse chronological order
     * (highest id first) until the total removed matches abs(delta).
     *
     * Returns the new daily total after adjustment.
     *
     * Requirements: 3.8, 12.7
     */
    override suspend fun adjustDailyProgress(delta: Int, date: LocalDate): Int {
        if (delta == 0) {
            // No-op; return current daily total
            val stats = statsFor(date)
            return stats.daily
        }

        if (delta > 0) {
            // Simple case: record a new forward event
            recordReadingEvent(delta, date)
        } else {
            // Negative delta: remove events from the end until we've removed abs(delta) pages
            val toRemove = kotlin.math.abs(delta)
            var removed = 0
            val allEvents = dao.getAllEvents().sortedByDescending { it.id }
            
            for (event in allEvents) {
                if (removed >= toRemove) break
                val eventDate = LocalDate.parse(event.date)
                // Only remove events from the specified date
                if (eventDate == date) {
                    val eventPages = event.pagesRead
                    dao.deleteEvent(event.id)
                    removed += eventPages
                }
            }
        }

        // Return the new daily total
        val newStats = statsFor(date)
        return newStats.daily
    }
}
