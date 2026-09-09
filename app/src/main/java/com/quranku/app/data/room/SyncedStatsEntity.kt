package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.ReadingStats
import java.time.LocalDate

/**
 * Room entity storing synced reading statistics for a specific date.
 * 
 * When stats are synced from another device, they are stored here
 * and take precedence over calculated values from individual events.
 * This allows the synced aggregate values (weekly/monthly) to be
 * preserved even when the local device doesn't have all historical events.
 * 
 * Table: synced_stats
 */
@Entity(tableName = "synced_stats")
data class SyncedStatsEntity(
    /** ISO-8601 date string (yyyy-MM-dd) - serves as primary key */
    @PrimaryKey
    @ColumnInfo(name = "reference_date")
    val referenceDate: String,

    /** Pages read today (on referenceDate) */
    @ColumnInfo(name = "daily")
    val daily: Int,

    /** Pages read this week (including referenceDate) */
    @ColumnInfo(name = "weekly")
    val weekly: Int,

    /** Pages read this month (including referenceDate) */
    @ColumnInfo(name = "monthly")
    val monthly: Int,

    /** Timestamp when this was synced (for debugging/conflict resolution) */
    @ColumnInfo(name = "synced_at")
    val syncedAt: Long
)

// ── Mapping helpers ───────────────────────────────────────────────────────────

/** Maps the Room entity to domain [ReadingStats]. */
fun SyncedStatsEntity.toDomain(): ReadingStats =
    ReadingStats(daily = daily, weekly = weekly, monthly = monthly)

/** Maps domain [ReadingStats] to a new Room entity for a given date. */
fun ReadingStats.toEntity(referenceDate: LocalDate, syncedAt: Long = System.currentTimeMillis()): SyncedStatsEntity =
    SyncedStatsEntity(
        referenceDate = referenceDate.toString(),
        daily = daily,
        weekly = weekly,
        monthly = monthly,
        syncedAt = syncedAt
    )
