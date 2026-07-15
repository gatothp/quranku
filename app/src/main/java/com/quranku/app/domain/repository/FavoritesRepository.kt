package com.quranku.app.domain.repository

import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.FavoriteDeleteResult
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.FavoriteRenameResult
import kotlinx.coroutines.flow.Flow

/**
 * Domain repository interface for CRUD operations on user-saved ayat favorites.
 *
 * Name rules (Requirement 9):
 * - Trim the input.
 * - Empty / whitespace-only → default name "Surat {surat}, Ayat {ayat}".
 * - 1..50 characters → stored verbatim.
 * - > 50 characters → rejected; returns TooLong result.
 *
 * All operations persist to an on-disk Room database.
 *
 * Requirements: 8, 9
 */
interface FavoritesRepository {

    /**
     * Returns a reactive Flow of all stored favorites ordered by creation time (oldest first).
     * Emits a new list whenever the underlying data changes (add, delete, rename).
     *
     * Requirements: 8.6
     */
    fun list(): Flow<List<FavoriteEntry>>

    /**
     * Adds a new favorite for the ayat at [surat]/[ayat] with the supplied [name].
     *
     * @param surat Surat number (1–114).
     * @param ayat  Ayat number within the surat (≥ 1).
     * @param name  User-supplied name (may be null, empty, or > 50 chars).
     * @return [FavoriteAddResult] indicating success or error.
     *
     * Validates that surat is in range 1–114 and ayat ≥ 1 before persisting (Requirement 8.3).
     * Allows duplicate surat/ayat — each call creates a new entry.
     * No application-level cap on the number of favorites.
     * Applies name rules (Requirement 9.1).
     *
     * Requirements: 8.2, 8.3, 9.1
     */
    suspend fun add(surat: Int, ayat: Int, name: String?): FavoriteAddResult

    /**
     * Deletes the favorite with the given [id].
     * No-op (silent success) if no favorite with that id exists.
     *
     * Requirements: 7.3
     */
    suspend fun delete(id: Long): FavoriteDeleteResult

    /**
     * Renames the favorite identified by [id] with the supplied [name].
     *
     * @param id   The favorite's unique identifier.
     * @param name User-supplied new name (may be null, empty, or > 50 chars).
     * @return [FavoriteRenameResult] indicating success or TooLong error.
     *
     * Returns TooLong if the trimmed name exceeds 50 chars; previous name is retained unchanged
     * (Requirement 9.4).
     * Empty/whitespace → applies default "Surat {surat}, Ayat {ayat}" name (Requirement 9.2).
     * Applies name rules (Requirement 9.3).
     *
     * Requirements: 9.2, 9.3, 9.4
     */
    suspend fun rename(id: Long, name: String?): FavoriteRenameResult

    /**
     * Returns true if an ayat with the given [surat] and [ayat] is already saved as a favorite.
     *
     * Requirements: 7.7
     */
    suspend fun isFavorited(surat: Int, ayat: Int): Boolean

    /**
     * Returns the first favorite entry matching [surat] and [ayat], or null if none exists.
     * Used for toggle-delete in the long-press context menu.
     *
     * Requirements: 7.3
     */
    suspend fun findBySuratAyat(surat: Int, ayat: Int): FavoriteEntry?
}
