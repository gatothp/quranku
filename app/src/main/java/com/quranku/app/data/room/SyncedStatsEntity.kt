package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity for the `synced_stats` table (kept for schema compatibility).
 * No longer written or read by the app — the new sync model uses a single
 * shared Firestore document instead of per-device rows.
 */
@Entity(tableName = "synced_stats")
data class SyncedStatsEntity(
    @PrimaryKey
    @ColumnInfo(name = "device_id")
    val deviceId: String,
    @ColumnInfo(name = "daily")       val daily: Int,
    @ColumnInfo(name = "weekly")      val weekly: Int,
    @ColumnInfo(name = "monthly")     val monthly: Int,
    @ColumnInfo(name = "reference_date") val referenceDate: String,
    @ColumnInfo(name = "updated_at")  val updatedAt: Long,
)
