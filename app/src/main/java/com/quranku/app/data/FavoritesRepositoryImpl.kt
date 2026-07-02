package com.quranku.app.data

import com.quranku.app.data.room.FavoriteEntity
import com.quranku.app.data.room.FavoritesDao
import com.quranku.app.data.room.toDomain
import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.FavoriteDeleteResult
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.FavoriteRenameResult
import com.quranku.app.domain.repository.FavoritesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed implementation of [FavoritesRepository].
 *
 * Persists all favorite data in the "favorites" Room table and exposes a reactive Flow
 * via [list] that emits whenever the underlying data changes.
 *
 * **Name rules** (Requirement 5) applied by [applyNameRulesOrDefault] and [applyNameRulesForRename]:
 * - Trim the input.
 * - Empty / whitespace-only → default name "Page {page}".
 * - 1..50 chars after trimming → stored verbatim.
 * - > 50 chars → reject, return [RenameResult.TooLong], previous name kept.
 *
 * Requirements: 1–6
 */
class FavoritesRepositoryImpl(
    private val dao: FavoritesDao
) : FavoritesRepository {

    /**
     * Reactive Flow of all favorites ordered by creation time (oldest first).
     * Emits a new list whenever the underlying data changes.
     *
     * Requirements: 6 (AC 3, 4, 5)
     */
    override fun list(): Flow<List<FavoriteEntry>> =
        dao.observeAll()
            .map { entities -> entities.map { it.toDomain() } }

    /**
     * Adds a new favorite for [page] with optional [name].
     *
     * Validates that page is in range 1–604 (Requirement 1 AC 2, 3).
     * Allows duplicate page numbers — each call creates a new entry (Requirement 1 AC 5).
     * No application-level cap (Requirement 1 AC 6).
     *
     * Applies name rules:
     * - Empty/whitespace → "Page {page}"
     * - 1..50 chars → stored verbatim
     * - > 50 chars → "Page {page}" (fallback for add)
     *
     * On database error, returns [AddResult.DatabaseError] (Requirement 1 AC 7).
     *
     * Requirement 1 (AC 1–8), 5 (AC 2)
     */
    override suspend fun add(page: Int, name: String?): FavoriteAddResult {
        // Validate page is in range 1–604 (Requirement 1 AC 2, 3).
        if (page < MIN_PAGE || page > MAX_PAGE) {
            return FavoriteAddResult.InvalidPage
        }

        return try {
            val resolvedName = applyNameRulesOrDefault(name, page)
            val entity = FavoriteEntity(
                page = page,
                name = resolvedName,
                createdAt = System.currentTimeMillis()
            )
            val id = dao.insert(entity)
            FavoriteAddResult.Added(entity.copy(id = id).toDomain())
        } catch (e: Exception) {
            FavoriteAddResult.DatabaseError
        }
    }

    /**
     * Deletes the favorite with the given [id].
     * No-op (silent success) if no favorite with that id exists (Requirement 4 AC 5).
     *
     * On database error, returns [DeleteResult.DatabaseError] (Requirement 4 AC 6).
     */
    override suspend fun delete(id: Long): FavoriteDeleteResult {
        return try {
            dao.deleteById(id)
            FavoriteDeleteResult.Deleted
        } catch (e: Exception) {
            FavoriteDeleteResult.DatabaseError
        }
    }

    /**
     * Renames the favorite identified by [id] with the supplied [name].
     *
     * On [name] exceeding 50 chars, returns [RenameResult.TooLong] and retains
     * the previous name unchanged (Requirement 5 AC 5).
     * On empty/whitespace, stores the default "Page {page}" name (Requirement 5 AC 4).
     *
     * Requirement 5 (AC 2, 3, 5)
     */
    override suspend fun rename(id: Long, name: String?): FavoriteRenameResult {
        return try {
            val existing = dao.getById(id)
                ?: return FavoriteRenameResult.Renamed(
                    FavoriteEntry(id, 0, "", 0)
                ) // Handle missing entry gracefully

            val result = applyNameRulesForRename(name, existing.page, existing.name)
                ?: return FavoriteRenameResult.TooLong

            dao.updateName(id, result)
            FavoriteRenameResult.Renamed(existing.copy(name = result).toDomain())
        } catch (e: Exception) {
            FavoriteRenameResult.DatabaseError
        }
    }

    // ── Name-rule helpers ─────────────────────────────────────────────────────

    /**
     * Applies name rules for add/set operations.
     * - Empty/whitespace → "Page {page}"
     * - 1..50 chars → verbatim
     * - > 50 chars → "Page {page}" (fallback)
     *
     * Requirements: 1.2, 1.3, 1.5, 1.6, 5.2, 5.4, 5.5
     */
    private fun applyNameRulesOrDefault(name: String?, page: Int): String {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty() -> "Page $page"
            trimmed.length <= MAX_NAME_LENGTH -> trimmed
            else -> "Page $page"  // fallback; UI enforces ≤50 before this
        }
    }

    /**
     * Applies name rules for rename operations.
     * - Empty/whitespace → "Page {page}"
     * - 1..50 chars → verbatim
     * - > 50 chars → null (caller treats as TooLong rejection)
     *
     * Requirements: 1.2, 1.3, 1.5, 1.6, 5.2, 5.4, 5.5
     */
    private fun applyNameRulesForRename(name: String?, page: Int, previousName: String): String? {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty() -> "Page $page"     // default name
            trimmed.length <= MAX_NAME_LENGTH -> trimmed // store verbatim
            else -> null             // reject; return TooLong
        }
    }

    companion object {
        const val MIN_PAGE = 1
        const val MAX_PAGE = 604
        const val MAX_NAME_LENGTH = 50
    }
}
