package com.quranku.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for all three bookmark types (static, dynamic, tilawah).
 *
 * All query methods that back the live UI list return [Flow] so Room emits updates
 * automatically whenever the underlying tables change. Mutation methods are suspend
 * functions to be called from coroutines off the main thread.
 *
 * Requirements: 3.1–3.20
 */
@Dao
interface BookmarkDao {

    // ── Static bookmarks ─────────────────────────────────────────────────────

    /**
     * Returns all static bookmarks ordered by ascending [id] (creation order).
     * Emits a new list whenever the table changes. Requirements: 3.13
     */
    @Query("SELECT * FROM static_bookmarks ORDER BY id ASC")
    fun observeStaticBookmarks(): Flow<List<StaticBookmarkEntity>>

    /** Counts the current number of static bookmarks. Requirements: 3.2 */
    @Query("SELECT COUNT(*) FROM static_bookmarks")
    suspend fun countStaticBookmarks(): Int

    /** Inserts a new static bookmark and returns its auto-generated id. Requirements: 3.1 */
    @Insert
    suspend fun insertStatic(entity: StaticBookmarkEntity): Long

    /** Deletes the static bookmark with the given id. Requirements: 3.17 */
    @Query("DELETE FROM static_bookmarks WHERE id = :id")
    suspend fun deleteStatic(id: Long)

    /** Renames the static bookmark with the given id. Requirements: 3.16 */
    @Query("UPDATE static_bookmarks SET name = :name WHERE id = :id")
    suspend fun renameStatic(id: Long, name: String)

    /** Returns the static bookmark with the given id, or null if it does not exist. */
    @Query("SELECT * FROM static_bookmarks WHERE id = :id LIMIT 1")
    suspend fun getStaticById(id: Long): StaticBookmarkEntity?

    // ── Dynamic bookmark ──────────────────────────────────────────────────────

    /**
     * Returns the current dynamic bookmark as a [Flow] (emits null when none exists).
     * Requirements: 3.13
     */
    @Query("SELECT * FROM dynamic_bookmark LIMIT 1")
    fun observeDynamicBookmark(): Flow<DynamicBookmarkEntity?>

    /** Returns the current dynamic bookmark, or null if none exists. Requirements: 3.4 */
    @Query("SELECT * FROM dynamic_bookmark LIMIT 1")
    suspend fun getDynamicBookmark(): DynamicBookmarkEntity?

    /** Deletes the current dynamic bookmark (no-op when none exists). Requirements: 3.18 */
    @Query("DELETE FROM dynamic_bookmark")
    suspend fun deleteDynamic()

    /** Inserts a new dynamic bookmark and returns its auto-generated id. Requirements: 3.4 */
    @Insert
    suspend fun insertDynamic(entity: DynamicBookmarkEntity): Long

    /** Renames the dynamic bookmark. Requirements: 3.16 */
    @Query("UPDATE dynamic_bookmark SET name = :name WHERE id = :id")
    suspend fun renameDynamic(id: Long, name: String)

    // ── Tilawah bookmark ──────────────────────────────────────────────────────

    /**
     * Returns the current tilawah bookmark as a [Flow] (emits null when none exists).
     * Requirements: 3.13
     */
    @Query("SELECT * FROM tilawah_bookmark LIMIT 1")
    fun observeTilawahBookmark(): Flow<TilawahBookmarkEntity?>

    /** Returns the current tilawah bookmark, or null if none exists. Requirements: 3.6 */
    @Query("SELECT * FROM tilawah_bookmark LIMIT 1")
    suspend fun getTilawahBookmark(): TilawahBookmarkEntity?

    /** Deletes the current tilawah bookmark (no-op when none exists). Requirements: 3.19 */
    @Query("DELETE FROM tilawah_bookmark")
    suspend fun deleteTilawah()

    /** Inserts a new tilawah bookmark and returns its auto-generated id. Requirements: 3.6 */
    @Insert
    suspend fun insertTilawah(entity: TilawahBookmarkEntity): Long

    /** Renames the tilawah bookmark. Requirements: 3.16 */
    @Query("UPDATE tilawah_bookmark SET name = :name WHERE id = :id")
    suspend fun renameTilawah(id: Long, name: String)
}
