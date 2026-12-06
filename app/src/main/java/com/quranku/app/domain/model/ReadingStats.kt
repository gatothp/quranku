package com.quranku.app.domain.model

import java.time.LocalDate

/**
 * A persisted record of forward reading progress derived from the Tilawah_Bookmark.
 *
 * [pagesRead] is always a positive integer representing the forward page delta when
 * the Tilawah_Bookmark advanced strictly forward. [date] is the device-local calendar
 * date on which that advance occurred.
 */
data class ReadingEvent(
    val pagesRead: Int,   // > 0
    val date: LocalDate   // device-local calendar date of the forward advance
)

/**
 * Aggregated pages-read totals for the current device-local day, week, and month.
 * Each total is 0 when no [ReadingEvent] falls within that period (Requirement 12.5).
 */
data class ReadingStats(
    val daily: Int,    // pages read in the current device-local day
    val weekly: Int,   // pages read in the current device-local week
    val monthly: Int   // pages read in the current device-local month
)

/**
 * One device's contribution to reading statistics, for cloud sync.
 *
 * Each device syncs its own aggregate under its own [deviceId] (a grow-only,
 * per-device counter). The displayed total is the sum across all devices' latest
 * contributions, filtered by period. Because every device only ever writes its own
 * document, concurrent offline reading on multiple devices merges correctly instead
 * of one device overwriting another's total.
 *
 * [referenceDate] is the day these per-period totals were computed for, used to
 * decide whether a device's daily/weekly/monthly still counts toward the reader's
 * current period.
 */
data class SyncedReadingStats(
    val daily: Int,
    val weekly: Int,
    val monthly: Int,
    val referenceDate: LocalDate,  // The date these stats were calculated for
    val updatedAt: Long,           // Server timestamp for conflict resolution
    val deviceId: String           // Identifies the contributing device
)
