package com.quranku.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for the `last_read` table.
 *
 * All mutations are coordinated through [LastReadRepositoryImpl] which enforces:
 * - No consecutive duplicate pages.
 * - Maximum 10 entries (oldest pruned automatically after insert).
 */
@Dao
interface LastReadDao {

    /**
     * Reactive stream of up to 10 entries, most-recent first.
     * Emits a new list on every table change.
     */
    @Query("SELECT * FROM last_read ORDER BY timestamp DESC LIMIT 10")
    fun observeAll(): Flow<List<LastReadEntity>>

    /**
     * Inserts a new entry. [OnConflictStrategy.REPLACE] is used for safety but duplicate
     * prevention is handled at the repository layer before this is called.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LastReadEntity): Long

    /**
     * Returns the most-recently inserted entry (highest timestamp), or null when the table
     * is empty. Used to detect consecutive same-page saves.
     */
    @Query("SELECT * FROM last_read ORDER BY timestamp DESC LIMIT 1")
    suspend fun getMostRecent(): LastReadEntity?

    /**
     * Returns the total number of rows in the table.
     */
    @Query("SELECT COUNT(*) FROM last_read")
    suspend fun count(): Int

    /**
     * Deletes the oldest entry (smallest timestamp).
     * Called after insert when [count] exceeds the maximum.
     */
    @Query("DELETE FROM last_read WHERE id = (SELECT id FROM last_read ORDER BY timestamp ASC LIMIT 1)")
    suspend fun deleteOldest()

    /**
     * Deletes all entries with the specified [pageNumber].
     * Used to remove duplicate pages before inserting a new one.
     */
    @Query("DELETE FROM last_read WHERE page_number = :pageNumber")
    suspend fun deleteByPage(pageNumber: Int)
}
