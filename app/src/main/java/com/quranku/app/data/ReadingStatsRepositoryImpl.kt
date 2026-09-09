package com.quranku.app.data

import com.quranku.app.data.room.ReadingEventDao
import com.quranku.app.data.room.SyncedStatsDao
import com.quranku.app.data.room.SyncedStatsEntity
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
 * Synced period totals are stored in the `synced_stats` table via [SyncedStatsDao].
 * 
 * Statistics aggregation:
 * - If synced stats exist for the requested date, returns those directly
 * - Otherwise calculates from events using [ReadingStatsRepository.aggregate]
 *
 * @param eventDao DAO for reading events
 * @param syncedStatsDao DAO for synced aggregate statistics
 *
 * Requirements: 3.8, 12.2, 12.3, 12.4, 12.5, 12.6, 12.7
 */
class ReadingStatsRepositoryImpl(
    private val eventDao: ReadingEventDao,
    private val syncedStatsDao: SyncedStatsDao
) : ReadingStatsRepository {

    /**
     * Persists a single [ReadingEvent] for a forward Tilawah_Bookmark advance.
     *
     * [pagesRead] must be a positive integer (the page delta of the forward advance).
     * [date] is the device-local calendar date on which the advance occurred.
     *
     * If synced stats exist for this date, updates them by adding the new pages.
     * Otherwise, the stats will be calculated from events.
     *
     * Requirements: 3.8, 12.7
     */
    override suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate) {
        require(pagesRead > 0) {
            "pagesRead must be positive, got $pagesRead"
        }
        eventDao.insert(ReadingEvent(pagesRead = pagesRead, date = date).toEntity())
        
        // Update synced stats if they exist (add the new pages)
        // If no synced stats exist, statsFor() will calculate from events
        val existing = syncedStatsDao.getStatsForDate(date.toString())
        if (existing != null) {
            val updated = SyncedStatsEntity(
                referenceDate = existing.referenceDate,
                daily = existing.daily + pagesRead,
                weekly = existing.weekly + pagesRead,
                monthly = existing.monthly + pagesRead,
                syncedAt = System.currentTimeMillis()
            )
            syncedStatsDao.insertOrReplace(updated)
        }
    }

    /**
     * Returns the day/week/month pages-read totals as of [now].
     *
     * Logic:
     * - If synced stats exist for today: use them directly (all three values)
     * - Otherwise: calculate all three from events
     *
     * This ensures synced stats from other devices are used as-is without recalculation.
     *
     * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6
     */
    override suspend fun statsFor(now: LocalDate): ReadingStats {
        // Check if we have synced stats for this date
        val syncedStats = syncedStatsDao.getStatsForDate(now.toString())
        if (syncedStats != null) {
            // Use synced stats directly (they already include events from all devices)
            return syncedStats.toDomain()
        }
        
        // No synced stats - calculate from local events
        return ReadingStatsRepository.aggregate(allEvents(), now)
    }

    /**
     * Returns all persisted [ReadingEvent]s in insertion order.
     *
     * Requirements: 12.7
     */
    override suspend fun allEvents(): List<ReadingEvent> =
        eventDao.getAllEvents().map { it.toDomain() }

    /**
     * Adjusts the daily progress by [delta].
     *
     * For positive delta: records a new [ReadingEvent] with pagesRead = delta.
     * For negative delta: removes recent reading events in reverse chronological order
     * (highest id first) until the total removed matches abs(delta).
     *
     * Updates synced stats if they exist (doesn't clear them).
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
            val allEvents = eventDao.getAllEvents().sortedByDescending { it.id }
            
            for (event in allEvents) {
                if (removed >= toRemove) break
                val eventDate = LocalDate.parse(event.date)
                // Only remove events from the specified date
                if (eventDate == date) {
                    val eventPages = event.pagesRead
                    eventDao.deleteEvent(event.id)
                    removed += eventPages
                }
            }
            
            // Update synced stats if they exist (subtract the removed pages)
            val existing = syncedStatsDao.getStatsForDate(date.toString())
            if (existing != null) {
                val updated = SyncedStatsEntity(
                    referenceDate = existing.referenceDate,
                    daily = (existing.daily - removed).coerceAtLeast(0),
                    weekly = (existing.weekly - removed).coerceAtLeast(0),
                    monthly = (existing.monthly - removed).coerceAtLeast(0),
                    syncedAt = System.currentTimeMillis()
                )
                syncedStatsDao.insertOrReplace(updated)
            }
        }

        // Return the new daily total
        val newStats = statsFor(date)
        return newStats.daily
    }

    /**
     * Stores synced period totals from remote device.
     * These override calculated values from events when present for the same date.
     * 
     * @param stats The reading statistics with daily/weekly/monthly totals
     * @param referenceDate The date these stats apply to
     */
    override suspend fun setSyncedStats(stats: ReadingStats, referenceDate: LocalDate) {
        syncedStatsDao.insertOrReplace(stats.toEntity(referenceDate))
    }

    /**
     * Clears synced period totals for a given date.
     * After clearing, statsFor() will calculate from events again.
     */
    override suspend fun clearSyncedStats(referenceDate: LocalDate) {
        syncedStatsDao.deleteStatsForDate(referenceDate.toString())
    }

    /**
     * Clears all reading events for a specific date.
     * Used when applying remote synced stats to prevent double-counting old local events.
     */
    override suspend fun clearEventsForDate(date: LocalDate) {
        val dateStr = date.toString()
        val events = eventDao.getAllEvents().filter { it.date == dateStr }
        events.forEach { eventDao.deleteEvent(it.id) }
    }
}

