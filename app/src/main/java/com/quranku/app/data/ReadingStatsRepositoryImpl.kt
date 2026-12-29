package com.quranku.app.data

import com.quranku.app.data.room.ReadingEventDao
import com.quranku.app.data.room.ReadingEventEntity
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.ReadingStats
import com.quranku.app.domain.repository.ReadingStatsRepository
import java.time.LocalDate

/**
 * Room-backed implementation of [ReadingStatsRepository].
 *
 * Reading events are stored locally in `reading_events` and aggregated per period.
 * Sync is handled outside this class — [setStatsFromSync] overwrites local events
 * to match the authoritative Firestore values (last-write-wins model).
 *
 * Requirements: 3.8, 12.2, 12.3, 12.4, 12.5, 12.6, 12.7
 */
class ReadingStatsRepositoryImpl(
    private val eventDao: ReadingEventDao,
) : ReadingStatsRepository {

    // ── Core ──────────────────────────────────────────────────────────────────

    override suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate) {
        require(pagesRead > 0) { "pagesRead must be positive, got $pagesRead" }
        val entity = ReadingEventEntity(pagesRead = pagesRead, date = date.toString())
        eventDao.insert(entity)
    }

    /**
     * Returns this device's own stats for [now]. With the new single-document sync
     * model there are no separate remote contributions to add — the stats returned
     * here ARE the combined total (remote data was written into local events by
     * [setStatsFromSync] on the last pull).
     */
    override suspend fun statsFor(now: LocalDate): ReadingStats = ownStatsFor(now)

    override suspend fun ownStatsFor(now: LocalDate): ReadingStats =
        ReadingStatsRepository.aggregate(allEvents(), now)

    override suspend fun allEvents(): List<ReadingEvent> =
        eventDao.getAllEvents().map { ReadingEvent(pagesRead = it.pagesRead, date = java.time.LocalDate.parse(it.date)) }

    // ── Settings adjustments (each isolates its period via bin-rebuild) ───────

    override suspend fun adjustDailyProgress(delta: Int, date: LocalDate): Int {
        if (delta == 0) return statsFor(date).daily
        val own  = ownStatsFor(date)
        val newD = own.daily + delta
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
        val own   = ownStatsFor(date)
        val newM  = own.monthly + delta
        val keepW = own.weekly
        clearBin3(date)
        val bin3 = maxOf(0, newM - keepW)
        if (bin3 > 0) recordReadingEvent(bin3, monthlyAdjustmentDate(date))
        return statsFor(date)
    }

    // ── Sync: set stats from Firestore ────────────────────────────────────────

    /**
     * Overwrites local events so that [statsFor] returns exactly the provided values
     * for [referenceDate]'s periods. Called on every Firestore pull.
     *
     * Clears all three bins relative to [referenceDate] and rebuilds them:
     *   bin1 (today)       = daily
     *   bin2 (non-today band) = weekly − daily
     *   bin3 (non-band month) = monthly − weekly
     */
    override suspend fun setStatsFromSync(
        daily: Int,
        weekly: Int,
        monthly: Int,
        referenceDate: LocalDate,
    ) {
        clearBin1(referenceDate)
        clearBin2(referenceDate)
        clearBin3(referenceDate)
        if (daily > 0)
            recordReadingEvent(daily, referenceDate)
        val bin2 = maxOf(0, weekly - daily)
        if (bin2 > 0)
            recordReadingEvent(bin2, weeklyAdjustmentDate(referenceDate))
        val bin3 = maxOf(0, monthly - weekly)
        if (bin3 > 0)
            recordReadingEvent(bin3, monthlyAdjustmentDate(referenceDate))
    }

    // ── Band date helpers ─────────────────────────────────────────────────────

    private fun bandStartDate(date: LocalDate): LocalDate {
        val start = when {
            date.dayOfMonth <= 7  -> 1
            date.dayOfMonth <= 14 -> 8
            date.dayOfMonth <= 21 -> 15
            date.dayOfMonth <= 28 -> 22
            else                   -> 29
        }
        return date.withDayOfMonth(start)
    }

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

    private fun weeklyAdjustmentDate(date: LocalDate): LocalDate {
        val start = bandStartDate(date)
        val end   = bandEndDate(date)
        return when {
            start != date -> start
            end   != date -> end
            else          -> start
        }
    }

    private fun monthlyAdjustmentDate(date: LocalDate): LocalDate {
        val currentBand = ReadingStatsRepository.weekBand(date.dayOfMonth)
        return if (currentBand == 1) date.withDayOfMonth(8) else date.withDayOfMonth(1)
    }

    // ── Bin clear helpers ─────────────────────────────────────────────────────

    private suspend fun clearBin1(date: LocalDate) {
        val toDelete = eventDao.getAllEvents().filter {
            runCatching { LocalDate.parse(it.date) }.getOrNull() == date
        }
        toDelete.forEach { eventDao.deleteEvent(it.id) }
    }

    private suspend fun clearBin2(date: LocalDate) {
        val refBand = ReadingStatsRepository.weekBand(date.dayOfMonth)
        val toDelete = eventDao.getAllEvents().filter {
            val d = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@filter false
            d != date &&
            d.year == date.year && d.month == date.month &&
            ReadingStatsRepository.weekBand(d.dayOfMonth) == refBand
        }
        toDelete.forEach { eventDao.deleteEvent(it.id) }
    }

    private suspend fun clearBin3(date: LocalDate) {
        val refBand = ReadingStatsRepository.weekBand(date.dayOfMonth)
        val toDelete = eventDao.getAllEvents().filter {
            val d = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@filter false
            d.year == date.year && d.month == date.month &&
            ReadingStatsRepository.weekBand(d.dayOfMonth) != refBand
        }
        toDelete.forEach { eventDao.deleteEvent(it.id) }
    }
}
