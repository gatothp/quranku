package com.quranku.app.data

import com.quranku.app.data.room.ReadingEventDao
import com.quranku.app.data.room.SyncedStatsDao
import com.quranku.app.data.room.toDomain
import com.quranku.app.data.room.toEntity
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import com.quranku.app.domain.model.SyncedReadingStats
import com.quranku.app.domain.repository.ReadingStatsRepository
import java.time.LocalDate

/**
 * Room-backed implementation of [ReadingStatsRepository] using a per-device
 * grow-only-counter model for cross-device merge.
 *
 * - This device's own contribution is always derived from local `reading_events`
 *   ([ownStatsFor]) and is what gets uploaded under this device's id.
 * - Every OTHER device's latest contribution is cached in `synced_stats`
 *   (one row per device, via [applyRemoteDeviceStats]).
 * - The displayed total ([statsFor]) is the local aggregate plus the sum of each
 *   remote device's contribution that still falls in the current period.
 *
 * Because each device only ever writes its own counter, concurrent offline reading
 * on multiple devices merges by summation instead of one device clobbering another.
 *
 * @param eventDao         DAO for this device's local reading events
 * @param syncedStatsDao   DAO caching other devices' per-device contributions
 * @param deviceIdProvider supplies this device's stable id (used to exclude our own
 *                         contribution from the remote sum)
 *
 * Requirements: 3.8, 12.2, 12.3, 12.4, 12.5, 12.6, 12.7
 */
class ReadingStatsRepositoryImpl(
    private val eventDao: ReadingEventDao,
    private val syncedStatsDao: SyncedStatsDao,
    private val deviceIdProvider: suspend () -> String
) : ReadingStatsRepository {

    /**
     * Persists a single [ReadingEvent] for a forward Tilawah_Bookmark advance.
     *
     * [pagesRead] must be positive (the forward page delta). [date] is the device-local
     * calendar date on which the advance occurred. Only local events are touched here;
     * remote contributions are never mutated by local reading.
     *
     * Requirements: 3.8, 12.7
     */
    override suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate) {
        require(pagesRead > 0) {
            "pagesRead must be positive, got $pagesRead"
        }
        eventDao.insert(ReadingEvent(pagesRead = pagesRead, date = date).toEntity())
    }

    /**
     * Returns the combined day/week/month totals as of [now] for display:
     * this device's own aggregate plus every cached remote device's contribution
     * that still falls within the current period.
     *
     * Period matching per remote device uses its stored referenceDate:
     * - daily   counts if referenceDate == now
     * - monthly counts if same calendar month/year as now
     * - weekly  counts if same month/year AND same fixed week band as now
     *
     * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6
     */
    override suspend fun statsFor(now: LocalDate): ReadingStats {
        val own = ownStatsFor(now)

        val myId = deviceIdProvider()
        val refBand = ReadingStatsRepository.weekBand(now.dayOfMonth)

        var daily = own.daily
        var weekly = own.weekly
        var monthly = own.monthly

        for (remote in syncedStatsDao.getAll()) {
            if (remote.deviceId == myId) continue  // our own contribution is `own`
            val refDate = runCatching { LocalDate.parse(remote.referenceDate) }.getOrNull()
                ?: continue

            if (refDate == now) {
                daily += remote.daily
            }
            if (refDate.year == now.year && refDate.month == now.month) {
                monthly += remote.monthly
                if (ReadingStatsRepository.weekBand(refDate.dayOfMonth) == refBand) {
                    weekly += remote.weekly
                }
            }
        }

        return ReadingStats(daily = daily, weekly = weekly, monthly = monthly)
    }

    /**
     * This device's own contribution as of [now], computed purely from local events.
     * This is the value uploaded as this device's per-device counter.
     */
    override suspend fun ownStatsFor(now: LocalDate): ReadingStats =
        ReadingStatsRepository.aggregate(allEvents(), now)

    /**
     * Returns all persisted [ReadingEvent]s in insertion order.
     *
     * Requirements: 12.7
     */
    override suspend fun allEvents(): List<ReadingEvent> =
        eventDao.getAllEvents().map { it.toDomain() }

    /**
     * Adjusts this device's daily progress by [delta] (local events only).
     *
     * For positive delta: records a new [ReadingEvent] with pagesRead = delta.
     * For negative delta: removes recent reading events on [date] (highest id first)
     * until the total removed matches abs(delta).
     *
     * Returns the new combined daily total after adjustment.
     *
     * Requirements: 3.8, 12.7
     */
    override suspend fun adjustDailyProgress(delta: Int, date: LocalDate): Int {
        if (delta == 0) {
            return statsFor(date).daily
        }

        if (delta > 0) {
            recordReadingEvent(delta, date)
        } else {
            // Remove events on `date` (newest first) until abs(delta) pages are removed.
            val toRemove = kotlin.math.abs(delta)
            var removed = 0
            val allEvents = eventDao.getAllEvents().sortedByDescending { it.id }

            for (event in allEvents) {
                if (removed >= toRemove) break
                val eventDate = LocalDate.parse(event.date)
                if (eventDate == date) {
                    eventDao.deleteEvent(event.id)
                    removed += event.pagesRead
                }
            }
        }

        return statsFor(date).daily
    }

    /**
     * Caches one remote device's contribution. Keyed by device id; a newer upload from
     * the same device replaces its previous row. A contribution whose deviceId matches
     * this device is ignored (we represent ourselves via local events).
     */
    override suspend fun applyRemoteDeviceStats(remote: SyncedReadingStats) {
        val myId = deviceIdProvider()
        if (remote.deviceId == myId) return
        syncedStatsDao.upsert(remote.toEntity())
    }
}
