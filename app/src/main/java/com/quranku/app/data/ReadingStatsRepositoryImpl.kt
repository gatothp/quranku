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
     * Sets today's reading progress to (current + [delta]) in isolation.
     *
     * Rebuilds bin 1 (today) to the new daily value, then rebuilds bin 2
     * (non-today band) to keep weekly unchanged.  Bin 3 is not touched, so
     * monthly is also unchanged.
     *
     * Requirements: 3.8, 12.7
     */
    override suspend fun adjustDailyProgress(delta: Int, date: LocalDate): Int {
        if (delta == 0) return statsFor(date).daily
        // Clear remote cached stats whose referenceDate matches today, so the
        // rebuild operates on a clean combined total without remote interference.
        clearRemoteForPeriod(date, clearDaily = true, clearWeekly = false, clearMonthly = false)
        val own   = ownStatsFor(date)
        val newD  = own.daily + delta
        val keepW = own.weekly
        clearBin1(date)
        if (newD > 0) recordReadingEvent(newD, date)
        clearBin2(date)
        val bin2 = maxOf(0, keepW - newD)
        if (bin2 > 0) recordReadingEvent(bin2, weeklyAdjustmentDate(date))
        return statsFor(date).daily
    }

    override suspend fun adjustWeeklyProgress(delta: Int, date: LocalDate): ReadingStats {
        if (delta == 0) return statsFor(date)
        // Clear remote cached stats for this band so the rebuild is unaffected.
        clearRemoteForPeriod(date, clearDaily = false, clearWeekly = true, clearMonthly = false)
        val own   = ownStatsFor(date)
        val newW  = own.weekly + delta
        val keepD = own.daily
        val keepM = own.monthly
        clearBin2(date)
        val bin2 = maxOf(0, newW - keepD)
        if (bin2 > 0) recordReadingEvent(bin2, weeklyAdjustmentDate(date))
        clearBin3(date)
        val bin3 = maxOf(0, keepM - newW)
        if (bin3 > 0) recordReadingEvent(bin3, monthlyAdjustmentDate(date))
        return statsFor(date)
    }

    override suspend fun adjustMonthlyProgress(delta: Int, date: LocalDate): ReadingStats {
        if (delta == 0) return statsFor(date)
        // Clear remote cached stats for this month so the rebuild is unaffected.
        clearRemoteForPeriod(date, clearDaily = false, clearWeekly = false, clearMonthly = true)
        val own   = ownStatsFor(date)
        val newM  = own.monthly + delta
        val keepW = own.weekly
        clearBin3(date)
        val bin3 = maxOf(0, newM - keepW)
        if (bin3 > 0) recordReadingEvent(bin3, monthlyAdjustmentDate(date))
        return statsFor(date)
    }

    /**
     * Removes cached remote-device stats entries that fall within the period being
     * adjusted.  This ensures the rebuild sets the COMBINED total (not just the local
     * contribution) to exactly the user's target.
     *
     * Remote devices will re-upload their data on the next sync, restoring their
     * contribution.  Between the adjustment and the next sync the displayed stats
     * will reflect only the user's explicitly-set value.
     */
    private suspend fun clearRemoteForPeriod(
        date: LocalDate,
        clearDaily: Boolean,
        clearWeekly: Boolean,
        clearMonthly: Boolean,
    ) {
        val refBand = ReadingStatsRepository.weekBand(date.dayOfMonth)
        for (remote in syncedStatsDao.getAll()) {
            val refDate = runCatching {
                LocalDate.parse(remote.referenceDate)
            }.getOrNull() ?: continue

            val sameDate  = refDate == date
            val sameBand  = refDate.year == date.year && refDate.month == date.month &&
                            ReadingStatsRepository.weekBand(refDate.dayOfMonth) == refBand
            val sameMonth = refDate.year == date.year && refDate.month == date.month

            val shouldClear = (clearDaily && sameDate) ||
                              (clearWeekly && sameBand) ||
                              (clearMonthly && sameMonth)

            if (shouldClear) syncedStatsDao.deleteForDevice(remote.deviceId)
        }
    }

    // ── Band date helpers ─────────────────────────────────────────────────────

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
     * Returns the last calendar date of the week band containing [date].
     */
    private fun bandEndDate(date: LocalDate): LocalDate {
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

    /**
     * Returns a date in [date]'s week band to place weekly-extra events on.
     *
     * Chosen to be a different day from [date] (today) so the event does NOT inflate
     * the daily total. Prefers band start; falls back to band end; in the rare
     * single-day-band edge case (e.g. Feb 29 in a leap year) returns band start and
     * the daily side-effect is unavoidable.
     */
    private fun weeklyAdjustmentDate(date: LocalDate): LocalDate {
        val start = bandStartDate(date)
        val end   = bandEndDate(date)
        return when {
            start != date -> start
            end   != date -> end
            else          -> start  // single-day band; daily side-effect unavoidable
        }
    }

    /**
     * Returns a date in [date]'s calendar month to place monthly-extra events on.
     *
     * Chosen to NOT be in the current week band so the event does NOT inflate the
     * weekly total:
     * - Current band 1 (days 1–7): use day 8 (band-2 start), outside band 1.
     * - Current bands 2–5:         use day 1 (band-1 start), outside bands 2–5.
     *
     * The returned date is never [date] itself:
     * - day 1 is always in band 1; if the current band ≠ 1, today is not day 1.
     * - day 8 is always in band 2; if the current band = 1, today is not day 8.
     */
    private fun monthlyAdjustmentDate(date: LocalDate): LocalDate {
        val currentBand = ReadingStatsRepository.weekBand(date.dayOfMonth)
        return if (currentBand == 1) {
            date.withDayOfMonth(8)   // band 2; outside band 1 and ≠ today
        } else {
            date.withDayOfMonth(1)   // band 1; outside bands 2–5 and ≠ today
        }
    }

    // ── Bin clear/add helpers ─────────────────────────────────────────────────
    //
    // The three non-overlapping bins that make up the totals:
    //
    //   Bin 1 — today         (date == today)                  → D + W + M
    //   Bin 2 — band, non-today (same band, date ≠ today)      →     W + M
    //   Bin 3 — month, non-band (same month, different band)   →         M
    //
    // The rebuild pattern:  clearBinN → recordReadingEvent(target, binNDate)
    // This sets each bin to exactly the right value regardless of prior state.

    /** Removes all local events on [date] (bin 1 — today). */
    private suspend fun clearBin1(date: LocalDate) {
        eventDao.getAllEvents()
            .filter { runCatching { LocalDate.parse(it.date) }.getOrNull() == date }
            .forEach { eventDao.deleteEvent(it.id) }
    }

    /** Removes all local events in [date]'s week band that are NOT on [date] (bin 2). */
    private suspend fun clearBin2(date: LocalDate) {
        val refBand = ReadingStatsRepository.weekBand(date.dayOfMonth)
        eventDao.getAllEvents().filter {
            val d = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@filter false
            d != date &&
            d.year == date.year && d.month == date.month &&
            ReadingStatsRepository.weekBand(d.dayOfMonth) == refBand
        }.forEach { eventDao.deleteEvent(it.id) }
    }

    /** Removes all local events in [date]'s calendar month that are NOT in [date]'s band (bin 3). */
    private suspend fun clearBin3(date: LocalDate) {
        val refBand = ReadingStatsRepository.weekBand(date.dayOfMonth)
        eventDao.getAllEvents().filter {
            val d = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@filter false
            d.year == date.year && d.month == date.month &&
            ReadingStatsRepository.weekBand(d.dayOfMonth) != refBand
        }.forEach { eventDao.deleteEvent(it.id) }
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
