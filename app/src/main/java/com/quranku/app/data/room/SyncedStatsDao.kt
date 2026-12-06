package com.quranku.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Room DAO for the `synced_stats` table.
 *
 * Stores one row per remote device (keyed by device id) with that device's latest
 * reading-stats contribution. The current device never stores its own row here —
 * its contribution comes from local reading events.
 */
@Dao
interface SyncedStatsDao {

    /**
     * Inserts or replaces a device's contribution.
     * REPLACE so a device's newer upload overwrites its previous row.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(stats: SyncedStatsEntity)

    /** Returns every cached remote-device contribution. */
    @Query("SELECT * FROM synced_stats")
    suspend fun getAll(): List<SyncedStatsEntity>

    /** Returns a single device's contribution, or null if none cached. */
    @Query("SELECT * FROM synced_stats WHERE device_id = :deviceId LIMIT 1")
    suspend fun getForDevice(deviceId: String): SyncedStatsEntity?

    /** Removes a single device's contribution. */
    @Query("DELETE FROM synced_stats WHERE device_id = :deviceId")
    suspend fun deleteForDevice(deviceId: String)

    /** Removes all cached contributions (for testing or reset). */
    @Query("DELETE FROM synced_stats")
    suspend fun deleteAll()
}
