package com.quranku.app.domain.repository

import com.quranku.app.domain.model.AddStaticResult
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.Dynamic_Bookmark
import com.quranku.app.domain.model.RenameResult
import com.quranku.app.domain.model.Static_Bookmark
import com.quranku.app.domain.model.Tilawah_Bookmark
import kotlinx.coroutines.flow.Flow

/**
 * CRUD operations over the three bookmark types: Static_Bookmarks (max 5),
 * the single Dynamic_Bookmark, and the single Tilawah_Bookmark.
 *
 * Name rules (Requirements 3.10–3.12) apply identically to all three types:
 * - Trim the input.
 * - Empty / whitespace-only → default name containing the page number.
 * - 1..50 characters → stored verbatim.
 * - > 50 characters → rejected; previous name is retained; returns [RenameResult.TooLong].
 *
 * On a strictly-forward Tilawah_Bookmark advance ([setTilawah] with a page greater than
 * the previous one), the implementation records a Reading_Event via
 * [ReadingStatsRepository.recordReadingEvent] for the page delta (Requirement 3.8).
 *
 * Requirements: 3.1–3.20
 */
interface BookmarkRepository {

    /**
     * Returns a reactive [Flow] of the unified, display-ordered list of all stored bookmarks.
     *
     * Order: Tilawah_Bookmark first (if present), then Dynamic_Bookmark (if present),
     * then Static_Bookmarks ordered by creation time (oldest first).
     *
     * The [BookmarkEntry.type] discriminator is set correctly for every entry.
     *
     * Emits a new list whenever the underlying bookmark data changes.
     *
     * Requirements: 3.13
     */
    fun list(): Flow<List<BookmarkEntry>>

    // ── Static bookmark operations ────────────────────────────────────────────

    /**
     * Creates a new Static_Bookmark permanently tied to [page].
     *
     * - Returns [AddStaticResult.Added] when fewer than 5 Static_Bookmarks exist.
     * - Returns [AddStaticResult.LimitReached] when exactly 5 already exist; nothing is created.
     *
     * Name rules are applied: empty/whitespace → "Page [page]"; > 50 chars → use default name.
     *
     * Requirements: 3.1, 3.2, 3.10, 3.11
     */
    suspend fun addStatic(page: Int, name: String?): AddStaticResult

    /**
     * Deletes the Static_Bookmark with the given [id].
     * No-op if no bookmark with that id exists.
     *
     * Requirements: 3.17
     */
    suspend fun deleteStatic(id: Long)

    // ── Dynamic bookmark operations ───────────────────────────────────────────

    /**
     * Atomically replaces any existing Dynamic_Bookmark with a new one at [page].
     * Never returns a limit error — the old bookmark is silently deleted first.
     * Returns the newly created [Dynamic_Bookmark].
     *
     * Name rules are applied to [name].
     *
     * Requirements: 3.4, 3.5, 3.10, 3.11
     */
    suspend fun setDynamic(page: Int, name: String?): Dynamic_Bookmark

    /**
     * Deletes the Dynamic_Bookmark. No-op if none exists.
     *
     * Requirements: 3.18
     */
    suspend fun deleteDynamic()

    // ── Tilawah bookmark operations ───────────────────────────────────────────

    /**
     * Advances the single Tilawah_Bookmark to [page], atomically replacing any
     * previously existing one, and returns the new [Tilawah_Bookmark].
     * Never returns a limit error.
     *
     * If [page] > previous page, a Reading_Event with
     * `pagesRead = page − previousPage` dated to the current device-local day is
     * recorded via [ReadingStatsRepository.recordReadingEvent] (Requirement 3.8).
     * If [page] ≤ previous page (or no previous Tilawah_Bookmark existed), the bookmark
     * still advances but NO Reading_Event is recorded and nothing is subtracted (Req 3.9).
     *
     * Name rules are applied to [name].
     *
     * Requirements: 3.6, 3.7, 3.8, 3.9, 3.10, 3.11
     */
    suspend fun setTilawah(page: Int, name: String?): Tilawah_Bookmark

    /**
     * Deletes the Tilawah_Bookmark. No-op if none exists.
     * All previously recorded Reading_Events are left intact (Requirement 3.19).
     *
     * Requirements: 3.19
     */
    suspend fun deleteTilawah()

    // ── Shared rename ─────────────────────────────────────────────────────────

    /**
     * Renames the bookmark identified by [id] and [type].
     *
     * Applies the same name rules as add:
     * - empty/whitespace → default name containing the page number;
     * - 1..50 chars → stored verbatim;
     * - > 50 chars → [RenameResult.TooLong]; previous name is retained.
     *
     * Requirements: 3.10, 3.11, 3.12, 3.16
     */
    suspend fun rename(id: Long, type: BookmarkType, name: String?): RenameResult
}
