package com.quranku.app.domain.repository

import com.quranku.app.domain.model.AddUserResult
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.RenameResult
import com.quranku.app.domain.model.UpdatePageResult
import kotlinx.coroutines.flow.Flow

/**
 * CRUD operations for the two bookmark types:
 *
 * - **Tilawah** (always exactly 1): tracks recitation progress and drives reading statistics.
 *   Cannot be permanently deleted. Forward advances record a Reading_Event.
 *
 * - **User bookmarks** (0–4): user-created, fully mutable markers for important pages.
 *
 * Naming rules applied to every name parameter:
 * 1. Trim leading/trailing whitespace.
 * 2. Empty/whitespace-only → default "Page {page}".
 * 3. 1–50 chars → stored verbatim.
 * 4. >50 chars → rejected; previous name retained; operation returns [RenameResult.TooLong].
 */
interface BookmarkRepository {

    // ── Query ─────────────────────────────────────────────────────────────────

    /**
     * Reactive stream of all bookmarks in display order:
     * Tilawah bookmark first, then User bookmarks by creation time (oldest first).
     *
     * Emits a new list whenever any bookmark data changes.
     */
    fun list(): Flow<List<BookmarkEntry>>

    /**
     * Returns the current Tilawah bookmark, or null if it has never been initialised.
     * In normal operation this is always non-null after [ensureTilawahExists].
     */
    suspend fun getTilawah(): BookmarkEntry?

    /**
     * Returns true if [page] has any bookmark (Tilawah or User).
     */
    suspend fun isPageBookmarked(page: Int): Boolean

    // ── Tilawah operations ────────────────────────────────────────────────────

    /**
     * Creates or moves the Tilawah bookmark to [page].
     *
     * If [page] > previous page: records a Reading_Event via
     * [ReadingStatsRepository.recordReadingEvent] with `pagesRead = page - previousPage`
     * dated to the current device-local day.
     *
     * If [page] ≤ previous page: moves the bookmark but does NOT record an event.
     *
     * Naming rules applied to [name].
     */
    suspend fun setTilawah(page: Int, name: String? = null): BookmarkEntry

    /**
     * Renames the Tilawah bookmark.
     * Returns [RenameResult.TooLong] if [name] exceeds 50 chars; previous name kept.
     */
    suspend fun renameTilawah(name: String?): RenameResult

    /**
     * Ensures a Tilawah bookmark exists (creates one at page 1 with name "Tilawah" if absent).
     * Safe to call multiple times; no-op when one already exists.
     */
    suspend fun ensureTilawahExists()

    // ── User bookmark operations ──────────────────────────────────────────────

    /**
     * Creates a new User bookmark at [page] with [name].
     *
     * Returns [AddUserResult.Added] if fewer than 4 User bookmarks currently exist.
     * Returns [AddUserResult.LimitReached] if exactly 4 already exist; nothing created.
     *
     * Naming rules applied to [name].
     */
    suspend fun addUserBookmark(page: Int, name: String? = null): AddUserResult

    /**
     * Deletes the User bookmark with [id]. No-op if it doesn't exist.
     */
    suspend fun deleteUserBookmark(id: Long)

    /**
     * Moves the User bookmark with [id] to [page].
     * Returns [UpdatePageResult.NotFound] if [id] doesn't match any User bookmark.
     */
    suspend fun updateUserBookmarkPage(id: Long, page: Int): UpdatePageResult

    /**
     * Renames the bookmark identified by [id] and [type].
     *
     * - [BookmarkType.TILAWAH]: renames the Tilawah bookmark (id is ignored; there is only one).
     * - [BookmarkType.USER]: renames the User bookmark with the given id.
     *
     * Returns [RenameResult.TooLong] if name > 50 chars (previous name kept).
     * Returns [RenameResult.NotFound] if the User bookmark id doesn't exist.
     */
    suspend fun rename(id: Long, type: BookmarkType, name: String?): RenameResult

    /**
     * Updates the Tilawah bookmark position WITHOUT recording a reading event.
     * Used when syncing bookmark position from remote device to avoid double-counting.
     * Naming rules applied to [name].
     */
    suspend fun updateTilawahPositionOnly(page: Int, name: String? = null): BookmarkEntry

    /**
     * Undoes a Tilawah move that was made in the same session (e.g. user checks then
     * immediately unchecks in the bookmark checklist sheet).
     *
     * - Moves the Tilawah bookmark back to [originalPage] without recording an event.
     * - If [currentPage] > [originalPage] (the original click was a forward move), subtracts
     *   the previously recorded reading event so the stats are not double-counted.
     */
    suspend fun undoTilawahMove(currentPage: Int, originalPage: Int)
}
