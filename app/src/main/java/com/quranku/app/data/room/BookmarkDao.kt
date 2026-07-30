package com.quranku.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for both bookmark types (Tilawah and User).
 *
 * Reactive [Flow] methods are used for the UI list so Room emits updates automatically.
 * Mutation methods are suspend functions for off-main-thread coroutine use.
 */
@Dao
interface BookmarkDao {

    // ── Tilawah bookmark ──────────────────────────────────────────────────────

    /** Reactive stream of the Tilawah bookmark; emits null when none exists. */
    @Query("SELECT * FROM tilawah_bookmark LIMIT 1")
    fun observeTilawahBookmark(): Flow<TilawahBookmarkEntity?>

    /** Returns the current Tilawah bookmark, or null. */
    @Query("SELECT * FROM tilawah_bookmark LIMIT 1")
    suspend fun getTilawahBookmark(): TilawahBookmarkEntity?

    /** Inserts a new Tilawah bookmark row (replaces by deleting first). */
    @Insert
    suspend fun insertTilawah(entity: TilawahBookmarkEntity): Long

    /** Deletes the Tilawah bookmark row (used before re-inserting on setTilawah). */
    @Query("DELETE FROM tilawah_bookmark")
    suspend fun deleteTilawahAll()

    /** Updates only the page, name, and updatedAt of the existing Tilawah bookmark. */
    @Query("UPDATE tilawah_bookmark SET page = :page, name = :name, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateTilawah(id: Long, page: Int, name: String, updatedAt: Long = System.currentTimeMillis())

    /** Renames the Tilawah bookmark. */
    @Query("UPDATE tilawah_bookmark SET name = :name, updated_at = :updatedAt")
    suspend fun renameTilawah(name: String, updatedAt: Long = System.currentTimeMillis())

    // ── User bookmarks ────────────────────────────────────────────────────────

    /** Reactive stream of all User bookmarks, ordered oldest-first. */
    @Query("SELECT * FROM user_bookmarks ORDER BY created_at ASC")
    fun observeUserBookmarks(): Flow<List<UserBookmarkEntity>>

    /** Counts the current number of User bookmarks. */
    @Query("SELECT COUNT(*) FROM user_bookmarks")
    suspend fun countUserBookmarks(): Int

    /** Inserts a new User bookmark and returns its auto-generated id. */
    @Insert
    suspend fun insertUserBookmark(entity: UserBookmarkEntity): Long

    /** Deletes the User bookmark with [id]. No-op if not found. */
    @Query("DELETE FROM user_bookmarks WHERE id = :id")
    suspend fun deleteUserBookmark(id: Long)

    /** Updates the page of a User bookmark. */
    @Query("UPDATE user_bookmarks SET page = :page WHERE id = :id")
    suspend fun updateUserBookmarkPage(id: Long, page: Int)

    /** Renames a User bookmark. */
    @Query("UPDATE user_bookmarks SET name = :name WHERE id = :id")
    suspend fun renameUserBookmark(id: Long, name: String)

    /** Returns a single User bookmark by id, or null. */
    @Query("SELECT * FROM user_bookmarks WHERE id = :id LIMIT 1")
    suspend fun getUserBookmarkById(id: Long): UserBookmarkEntity?

    /** Returns true if any bookmark (Tilawah or User) is on [page]. */
    @Query(
        """
        SELECT (
            SELECT COUNT(*) FROM tilawah_bookmark WHERE page = :page
        ) + (
            SELECT COUNT(*) FROM user_bookmarks WHERE page = :page
        ) > 0
        """
    )
    suspend fun isPageBookmarked(page: Int): Boolean
}
