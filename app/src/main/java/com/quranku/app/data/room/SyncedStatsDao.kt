package com.quranku.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Room DAO for the `synced_stats` table.
 * 
 * Stores aggregate reading statistics synced from other devices.
 * These values override calculated stats when present.
 */
@Dao
interface SyncedStatsDao {

    /**
     * Inserts or replaces synced stats for a specific date.
     * Uses REPLACE strategy so updating the same date overwrites previous values.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrReplace(stats: SyncedStatsEntity)

    /**
     * Retrieves synced stats for a specific date.
     * Returns null if no synced stats exist for that date.
     */
    @Query("SELECT * FROM synced_stats WHERE reference_date = :date LIMIT 1")
    suspend fun getStatsForDate(date: String): SyncedStatsEntity?

    /**
     * Deletes synced stats for a specific date.
     * After deletion, statsFor() will calculate from events again.
     */
    @Query("DELETE FROM synced_stats WHERE reference_date = :date")
    suspend fun deleteStatsForDate(date: String)

    /**
     * Deletes all synced stats (for testing or reset).
     */
    @Query("DELETE FROM synced_stats")
    suspend fun deleteAll()
}
