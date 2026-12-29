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
 * Shared reading-stats snapshot stored as a single Firestore document per user.
 *
 * The sync model is "last-write-wins": whichever device pushed most recently is
 * authoritative. When a device pulls, it sets its local events to exactly match
 * these values via [ReadingStatsRepository.setStatsFromSync].
 */
data class SharedReadingStats(
    val daily: Int,
    val weekly: Int,
    val monthly: Int,
    val referenceDate: LocalDate,
    val updatedAt: Long,
)
