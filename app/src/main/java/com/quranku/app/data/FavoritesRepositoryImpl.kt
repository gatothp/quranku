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
 * **Name rules** (Requirement 9) applied by [applyNameRulesOrDefault] and [applyNameRulesForRename]:
 * - Trim the input.
 * - Empty / whitespace-only → default name "Surat {surat}, Ayat {ayat}".
 * - 1..50 chars after trimming → stored verbatim.
 * - > 50 chars → reject, return [FavoriteRenameResult.TooLong], previous name kept.
 *
 * Requirements: 8, 9
 */
class FavoritesRepositoryImpl(
    private val dao: FavoritesDao
) : FavoritesRepository {

    /**
     * Reactive Flow of all favorites ordered by creation time (oldest first).
     * Emits a new list whenever the underlying data changes.
     *
     * Requirements: 8.6
     */
    override fun list(): Flow<List<FavoriteEntry>> =
        dao.observeAll()
            .map { entities -> entities.map { it.toDomain() } }

    /**
     * Adds a new favorite for the ayat at [surat]/[ayat] with optional [name].
     *
     * Validates that surat is in range 1–114 and ayat >= 1 (Requirement 8.3).
     * Allows duplicate surat/ayat — each call creates a new entry.
     * No application-level cap on the number of favorites.
     *
     * Applies name rules:
     * - Empty/whitespace → "Surat {surat}, Ayat {ayat}"
     * - 1..50 chars → stored verbatim
     * - > 50 chars → "Surat {surat}, Ayat {ayat}" (fallback for add)
     *
     * Requirements: 8.2, 8.3, 9.1
     */
    override suspend fun add(surat: Int, ayat: Int, name: String?): FavoriteAddResult {
        if (surat < MIN_SURAT || surat > MAX_SURAT || ayat < MIN_AYAT) {
            return FavoriteAddResult.InvalidAyat
        }

        return try {
            val resolvedName = applyNameRulesOrDefault(name, surat, ayat)
            val entity = FavoriteEntity(
                surat = surat,
                ayat = ayat,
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
     * No-op (silent success) if no favorite with that id exists (Requirement 7.3).
     *
     * On database error, returns [FavoriteDeleteResult.DatabaseError].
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
     * On [name] exceeding 50 chars, returns [FavoriteRenameResult.TooLong] and retains
     * the previous name unchanged (Requirement 9.4).
     * On empty/whitespace, stores the default "Surat {surat}, Ayat {ayat}" name (Requirement 9.2).
     *
     * Requirements: 9.2, 9.3, 9.4
     */
    override suspend fun rename(id: Long, name: String?): FavoriteRenameResult {
        return try {
            val existing = dao.getById(id)
                ?: return FavoriteRenameResult.Renamed(
                    FavoriteEntry(id, 0, 0, "", 0)
                ) // Handle missing entry gracefully

            val result = applyNameRulesForRename(name, existing.surat, existing.ayat, existing.name)
                ?: return FavoriteRenameResult.TooLong

            dao.updateName(id, result)
            FavoriteRenameResult.Renamed(existing.copy(name = result).toDomain())
        } catch (e: Exception) {
            FavoriteRenameResult.DatabaseError
        }
    }

    /**
     * Returns true if a favorite with the given [surat] and [ayat] exists.
     *
     * Requirements: 7.7
     */
    override suspend fun isFavorited(surat: Int, ayat: Int): Boolean {
        return try {
            dao.isFavorited(surat, ayat)
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Returns the first favorite entry matching [surat] and [ayat], or null if none exists.
     *
     * Requirements: 7.3
     */
    override suspend fun findBySuratAyat(surat: Int, ayat: Int): FavoriteEntry? {
        return try {
            dao.findBySuratAyat(surat, ayat)?.toDomain()
        } catch (e: Exception) {
            null
        }
    }

    // ── Name-rule helpers ─────────────────────────────────────────────────────

    /**
     * Applies name rules for add/set operations.
     * - Empty/whitespace → "Surat {surat}, Ayat {ayat}"
     * - 1..50 chars → verbatim
     * - > 50 chars → "Surat {surat}, Ayat {ayat}" (fallback; UI enforces ≤50 before this)
     *
     * Requirements: 9.1
     */
    private fun applyNameRulesOrDefault(name: String?, surat: Int, ayat: Int): String {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty() -> defaultName(surat, ayat)
            trimmed.length <= MAX_NAME_LENGTH -> trimmed
            else -> defaultName(surat, ayat)  // fallback; UI enforces ≤50 before this
        }
    }

    /**
     * Applies name rules for rename operations.
     * - Empty/whitespace → "Surat {surat}, Ayat {ayat}"
     * - 1..50 chars → verbatim
     * - > 50 chars → null (caller treats as TooLong rejection)
     *
     * Requirements: 9.2, 9.3, 9.4
     */
    private fun applyNameRulesForRename(
        name: String?,
        surat: Int,
        ayat: Int,
        @Suppress("UNUSED_PARAMETER") previousName: String
    ): String? {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty() -> defaultName(surat, ayat)   // default name
            trimmed.length <= MAX_NAME_LENGTH -> trimmed    // store verbatim
            else -> null                                     // reject; return TooLong
        }
    }

    private fun defaultName(surat: Int, ayat: Int) = "Surat $surat, Ayat $ayat"

    companion object {
        const val MIN_SURAT = 1
        const val MAX_SURAT = 114
        const val MIN_AYAT = 1
        const val MAX_NAME_LENGTH = 50
    }
}
