package com.quranku.app.data

import com.quranku.app.data.room.ReadingEventDao
import com.quranku.app.data.room.ReadingEventEntity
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
                    removed += removeOrSplit(event, toRemove - removed)
                }
            }
        }

        return statsFor(date).daily
    }

    /**
     * Adjusts the weekly (band) progress by [delta] pages relative to [date].
     *
     * Positive delta: adds an event on the first day of [date]'s week band.
     * If that day IS [date] (the band started today), the event also counts toward
     * the daily total — unavoidable when the band is a single day.
     *
     * Negative delta: removes events within the current week band newest-first,
     * preferring non-today events to preserve the daily total.
     */
    override suspend fun adjustWeeklyProgress(delta: Int, date: LocalDate): ReadingStats {
        if (delta == 0) return statsFor(date)

        if (delta > 0) {
            recordReadingEvent(delta, bandStartDate(date))
        } else {
            removeEventsFromWeekBand(kotlin.math.abs(delta), date)
        }
        return statsFor(date)
    }

    /**
     * Adjusts the monthly progress by [delta] pages relative to [date].
     *
     * Positive delta: adds an event on the 1st of [date]'s month. For bands 2–5
     * the 1st is outside the current week band, so only the monthly total changes.
     * For band 1 (days 1–7) the 1st is inside the current band and also increments
     * the weekly total — this is an inherent limitation of the event-based model for
     * the first week of the month.
     *
     * Negative delta: removes events within the month newest-first, preferring
     * non-week-band events to preserve the weekly total.
     */
    override suspend fun adjustMonthlyProgress(delta: Int, date: LocalDate): ReadingStats {
        if (delta == 0) return statsFor(date)

        if (delta > 0) {
            recordReadingEvent(delta, date.withDayOfMonth(1))
        } else {
            removeEventsFromMonth(kotlin.math.abs(delta), date)
        }
        return statsFor(date)
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Returns the first calendar date of the week band that contains [date].
     * Band boundaries: 1, 8, 15, 22, 29.
     */
    private fun bandStartDate(date: LocalDate): LocalDate {
        val day = date.dayOfMonth
        val start = when {
            day <= 7  -> 1
            day <= 14 -> 8
            day <= 21 -> 15
            day <= 28 -> 22
            else      -> 29
        }
        return date.withDayOfMonth(start)
    }

    /**
     * Removes up to [toRemove] pages of events from the current week band of [date].
     * Pass 1 targets non-today events (to preserve the daily total); pass 2 targets
     * today's events only if the first pass fell short.
     */
    private suspend fun removeEventsFromWeekBand(toRemove: Int, date: LocalDate) {
        val refBand   = ReadingStatsRepository.weekBand(date.dayOfMonth)
        val allEvents = eventDao.getAllEvents().sortedByDescending { it.id }
        val deleted   = mutableSetOf<Long>()
        var removed   = 0

        fun inCurrentBand(d: LocalDate) =
            d.year == date.year && d.month == date.month &&
            ReadingStatsRepository.weekBand(d.dayOfMonth) == refBand

        // Pass 1: non-today band events
        for (event in allEvents) {
            if (removed >= toRemove) break
            val d = runCatching { LocalDate.parse(event.date) }.getOrNull() ?: continue
            if (d == date) continue
            if (!inCurrentBand(d)) continue
            deleted += event.id
            removed += removeOrSplit(event, toRemove - removed)
        }
        // Pass 2: today's events (UI validation should normally prevent reaching here)
        if (removed < toRemove) {
            for (event in allEvents) {
                if (removed >= toRemove) break
                if (event.id in deleted) continue
                val d = runCatching { LocalDate.parse(event.date) }.getOrNull() ?: continue
                if (d != date) continue
                removed += removeOrSplit(event, toRemove - removed)
            }
        }
    }

    /**
     * Removes up to [toRemove] pages of events from the current calendar month of [date].
     * Pass 1 targets events outside the current week band (to preserve the weekly total);
     * pass 2 targets week-band events if still needed.
     */
    private suspend fun removeEventsFromMonth(toRemove: Int, date: LocalDate) {
        val refBand   = ReadingStatsRepository.weekBand(date.dayOfMonth)
        val allEvents = eventDao.getAllEvents().sortedByDescending { it.id }
        val deleted   = mutableSetOf<Long>()
        var removed   = 0

        fun inCurrentMonth(d: LocalDate) = d.year == date.year && d.month == date.month
        fun inCurrentBand(d: LocalDate)  = ReadingStatsRepository.weekBand(d.dayOfMonth) == refBand

        // Pass 1: month events outside the current week band
        for (event in allEvents) {
            if (removed >= toRemove) break
            val d = runCatching { LocalDate.parse(event.date) }.getOrNull() ?: continue
            if (!inCurrentMonth(d)) continue
            if (inCurrentBand(d)) continue          // skip week-band events
            deleted += event.id
            removed += removeOrSplit(event, toRemove - removed)
        }
        // Pass 2: week-band events (UI validation should normally prevent reaching here)
        if (removed < toRemove) {
            for (event in allEvents) {
                if (removed >= toRemove) break
                if (event.id in deleted) continue
                val d = runCatching { LocalDate.parse(event.date) }.getOrNull() ?: continue
                if (inCurrentMonth(d) && inCurrentBand(d)) {
                    removed += removeOrSplit(event, toRemove - removed)
                }
            }
        }
    }

    /**
     * Removes [pagesToRemove] pages' worth of [event].
     *
     * If [pagesToRemove] covers the whole event, it is deleted outright. Otherwise the
     * event is deleted and replaced with a smaller event on the same date holding the
     * remainder, so a removal never overshoots past the exact amount requested — e.g.
     * removing 5 pages from a 20-page event leaves a 15-page event behind instead of
     * deleting all 20.
     *
     * Returns the number of pages actually removed (== min(pagesToRemove, event.pagesRead)).
     */
    private suspend fun removeOrSplit(event: ReadingEventEntity, pagesToRemove: Int): Int {
        val take = minOf(pagesToRemove, event.pagesRead)
        eventDao.deleteEvent(event.id)
        val remainder = event.pagesRead - take
        if (remainder > 0) {
            eventDao.insert(event.copy(id = 0, pagesRead = remainder))
        }
        return take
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
