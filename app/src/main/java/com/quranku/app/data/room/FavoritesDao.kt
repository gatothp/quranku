package com.quranku.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for the favorites table.
 * Provides low-level CRUD and query operations for persisting favorite ayat entries.
 *
 * All query methods that back the live UI list return [Flow] so Room emits updates
 * automatically whenever the underlying table changes. Mutation methods are suspend
 * functions to be called from coroutines off the main thread.
 *
 * Requirements: 8.4, 8.6
 */
@Dao
interface FavoritesDao {

    /**
     * Observes all favorites ordered by creation time (oldest first).
     * Emits a new list whenever the underlying data changes.
     *
     * Requirements: 8.6
     */
    @Query("SELECT * FROM favorites ORDER BY created_at ASC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    /**
     * Inserts a new favorite into the database.
     *
     * @return The generated id of the inserted row.
     *
     * Requirements: 8.2
     */
    @Insert
    suspend fun insert(entity: FavoriteEntity): Long

    /**
     * Deletes the favorite with the given [id].
     * No-op if no such favorite exists.
     *
     * Requirements: 7.3
     */
    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteById(id: Long)

    /**
     * Updates the name of the favorite with the given [id].
     *
     * Requirements: 9.3
     */
    @Query("UPDATE favorites SET name = :name WHERE id = :id")
    suspend fun updateName(id: Long, name: String)

    /**
     * Retrieves a single favorite by id (for validation before rename).
     *
     * @return The favorite entity, or null if no such favorite exists.
     *
     * Requirements: 9.2
     */
    @Query("SELECT * FROM favorites WHERE id = :id")
    suspend fun getById(id: Long): FavoriteEntity?

    /**
     * Returns true if an entry exists with the given [surat] and [ayat].
     * Used to determine favorited state for the long-press context menu icon.
     *
     * Requirements: 7.7
     */
    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE surat = :surat AND ayat = :ayat)")
    suspend fun isFavorited(surat: Int, ayat: Int): Boolean

    /**
     * Returns the first favorite entry matching [surat] and [ayat], or null if none.
     * Used for toggle-delete in the long-press context menu.
     *
     * Requirements: 7.3
     */
    @Query("SELECT * FROM favorites WHERE surat = :surat AND ayat = :ayat LIMIT 1")
    suspend fun findBySuratAyat(surat: Int, ayat: Int): FavoriteEntity?
}
