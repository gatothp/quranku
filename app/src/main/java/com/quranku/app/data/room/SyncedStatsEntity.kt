package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.SyncedReadingStats
import java.time.LocalDate

/**
 * Room entity caching one remote device's reading-stats contribution.
 *
 * The `synced_stats` table holds one row per OTHER device (keyed by [deviceId]).
 * The current device's own contribution is always derived from local reading events,
 * never stored here. The reader's displayed total is the local aggregate plus the
 * sum of every remote device row whose [referenceDate] still falls in the current
 * period (see ReadingStatsRepositoryImpl.statsFor).
 *
 * Table: synced_stats
 */
@Entity(tableName = "synced_stats")
data class SyncedStatsEntity(
    /** The contributing device's stable id — primary key. */
    @PrimaryKey
    @ColumnInfo(name = "device_id")
    val deviceId: String,

    /** Pages that device read on [referenceDate]. */
    @ColumnInfo(name = "daily")
    val daily: Int,

    /** Pages that device read in the week band containing [referenceDate]. */
    @ColumnInfo(name = "weekly")
    val weekly: Int,

    /** Pages that device read in the month containing [referenceDate]. */
    @ColumnInfo(name = "monthly")
    val monthly: Int,

    /** ISO-8601 date (yyyy-MM-dd) the totals were computed for on the source device. */
    @ColumnInfo(name = "reference_date")
    val referenceDate: String,

    /** Source-device timestamp of this contribution (for echo/conflict handling). */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

// ── Mapping helpers ───────────────────────────────────────────────────────────

/** Maps a synced per-device domain model to a Room row. */
fun SyncedReadingStats.toEntity(): SyncedStatsEntity =
    SyncedStatsEntity(
        deviceId = deviceId,
        daily = daily,
        weekly = weekly,
        monthly = monthly,
        referenceDate = referenceDate.toString(),
        updatedAt = updatedAt
    )

/** Maps a Room row back to the synced per-device domain model. */
fun SyncedStatsEntity.toSyncedReadingStats(): SyncedReadingStats =
    SyncedReadingStats(
        daily = daily,
        weekly = weekly,
        monthly = monthly,
        referenceDate = LocalDate.parse(referenceDate),
        updatedAt = updatedAt,
        deviceId = deviceId
    )
