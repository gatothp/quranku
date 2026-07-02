package com.quranku.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for the favorites table.
 * Provides low-level CRUD and query operations for persisting favorite entries.
 *
 * All query methods that back the live UI list return [Flow] so Room emits updates
 * automatically whenever the underlying table changes. Mutation methods are suspend
 * functions to be called from coroutines off the main thread.
 *
 * Requirements: 1.1–1.8, 2.3, 4.2, 6.1, 6.2
 */
@Dao
interface FavoritesDao {

    /**
     * Observes all favorites ordered by creation time (oldest first).
     * Emits a new list whenever the underlying data changes.
     *
     * Requirements: 2.3, 6.3, 6.4, 6.5
     */
    @Query("SELECT * FROM favorites ORDER BY created_at ASC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    /**
     * Inserts a new favorite into the database.
     *
     * @return The generated id of the inserted row.
     *
     * Requirements: 1.1
     */
    @Insert
    suspend fun insert(entity: FavoriteEntity): Long

    /**
     * Deletes the favorite with the given [id].
     * No-op if no such favorite exists.
     *
     * Requirements: 4.2, 4.5
     */
    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteById(id: Long)

    /**
     * Updates the name of the favorite with the given [id].
     *
     * Requirements: 5.3, 5.5
     */
    @Query("UPDATE favorites SET name = :name WHERE id = :id")
    suspend fun updateName(id: Long, name: String)

    /**
     * Retrieves a single favorite by id (for validation before rename).
     *
     * @return The favorite entity, or null if no such favorite exists.
     *
     * Requirements: 5.3
     */
    @Query("SELECT * FROM favorites WHERE id = :id")
    suspend fun getById(id: Long): FavoriteEntity?
}
