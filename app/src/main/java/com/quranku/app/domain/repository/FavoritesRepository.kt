package com.quranku.app.domain.repository

import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.FavoriteDeleteResult
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.FavoriteRenameResult
import kotlinx.coroutines.flow.Flow

/**
 * Domain repository interface for CRUD operations on user-saved favorites.
 *
 * Name rules (Requirement 5):
 * - Trim the input.
 * - Empty / whitespace-only → default name "Page {page}".
 * - 1..50 characters → stored verbatim.
 * - > 50 characters → rejected; returns TooLong result.
 *
 * All operations persist to an on-disk Room database.
 *
 * Requirements: 1–6
 */
interface FavoritesRepository {

    /**
     * Returns a reactive Flow of all stored favorites ordered by creation time (oldest first).
     * Emits a new list whenever the underlying data changes (add, delete, rename).
     *
     * Requirement 6 (Persistence AC 3, 4, 5)
     */
    fun list(): Flow<List<FavoriteEntry>>

    /**
     * Adds a new favorite for [page] with the supplied [name].
     *
     * @param page Quran page number (1..604).
     * @param name User-supplied name (may be null, empty, or > 50 chars).
     * @return [FavoriteAddResult] indicating success or error.
     *
     * Validates that page is in range 1–604 before persisting (Requirement 1 AC 2, 3).
     * Allows duplicate page numbers — each call creates a new entry (Requirement 1 AC 5).
     * No application-level cap on the number of favorites (Requirement 1 AC 6).
     * Applies name rules (Requirement 5 AC 2).
     *
     * Requirements: 1 (AC 1–6), 5 (AC 2)
     */
    suspend fun add(page: Int, name: String?): FavoriteAddResult

    /**
     * Deletes the favorite with the given [id].
     * No-op (silent success) if no favorite with that id exists.
     * Requirement 4 (AC 5)
     */
    suspend fun delete(id: Long): FavoriteDeleteResult

    /**
     * Renames the favorite identified by [id] with the supplied [name].
     *
     * @param id The favorite's unique identifier.
     * @param name User-supplied new name (may be null, empty, or > 50 chars).
     * @return [FavoriteRenameResult] indicating success or TooLong error.
     *
     * Returns TooLong if the trimmed name exceeds 50 chars; previous name is retained unchanged
     * (Requirement 5 AC 5).
     * Empty/whitespace → applies default "Page {page}" name (Requirement 5 AC 4).
     * Applies name rules (Requirement 5 AC 2, 3).
     *
     * Requirements: 5 (AC 2, 3, 5, 6)
     */
    suspend fun rename(id: Long, name: String?): FavoriteRenameResult
}
