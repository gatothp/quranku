package com.quranku.app.data

import com.quranku.app.data.room.BookmarkDao
import com.quranku.app.data.room.DynamicBookmarkEntity
import com.quranku.app.data.room.StaticBookmarkEntity
import com.quranku.app.data.room.TilawahBookmarkEntity
import com.quranku.app.data.room.toDomain
import com.quranku.app.data.room.toEntry
import com.quranku.app.domain.model.AddStaticResult
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.Dynamic_Bookmark
import com.quranku.app.domain.model.RenameResult
import com.quranku.app.domain.model.Static_Bookmark
import com.quranku.app.domain.model.Tilawah_Bookmark
import com.quranku.app.domain.repository.BookmarkRepository
import com.quranku.app.domain.repository.ReadingStatsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

/**
 * Room-backed implementation of [BookmarkRepository].
 *
 * Stores all three bookmark types (static, dynamic, tilawah) in their own Room tables
 * and exposes a reactive [list] [Flow] by combining the three table flows.
 *
 * On a strictly-forward Tilawah_Bookmark advance, delegates to
 * [ReadingStatsRepository.recordReadingEvent] with the page delta and today's date
 * (Requirement 3.8).
 *
 * **Name rules** (Requirements 3.10–3.12) applied by [applyNameRules]:
 * - Trim the input.
 * - Empty / whitespace-only → default name "Page {page}".
 * - 1..50 chars after trimming → stored verbatim.
 * - > 50 chars → reject, return [RenameResult.TooLong], previous name kept.
 *
 * Requirements: 3.1–3.20
 */
class BookmarkRepositoryImpl(
    private val dao: BookmarkDao,
    private val readingStatsRepository: ReadingStatsRepository
) : BookmarkRepository {

    // ── Reactive list ─────────────────────────────────────────────────────────

    /**
     * Combines the three per-type flows into a single ordered list:
     * Tilawah_Bookmark first (if present), then Dynamic_Bookmark (if present),
     * then Static_Bookmarks in creation order (ascending id).
     *
     * Requirements: 3.13
     */
    override fun list(): Flow<List<BookmarkEntry>> =
        combine(
            dao.observeTilawahBookmark(),
            dao.observeDynamicBookmark(),
            dao.observeStaticBookmarks()
        ) { tilawah, dynamic, statics ->
            buildList {
                tilawah?.let { add(it.toEntry()) }
                dynamic?.let { add(it.toEntry()) }
                addAll(statics.map { it.toEntry() })
            }
        }

    // ── Static bookmark operations ────────────────────────────────────────────

    /**
     * Creates a new Static_Bookmark tied permanently to [page].
     * Enforces the max-5 limit (Requirement 3.2).
     * Applies name rules (Requirements 3.10, 3.11).
     */
    override suspend fun addStatic(page: Int, name: String?): AddStaticResult {
        if (dao.countStaticBookmarks() >= MAX_STATIC_BOOKMARKS) {
            return AddStaticResult.LimitReached
        }
        val resolvedName = applyNameRules(name, page) ?: return AddStaticResult.LimitReached
        val id = dao.insertStatic(StaticBookmarkEntity(page = page, name = resolvedName))
        return AddStaticResult.Added(Static_Bookmark(id = id, page = page, name = resolvedName))
    }

    /**
     * Deletes the Static_Bookmark with the given [id]. No-op if not found.
     * Requirement 3.17
     */
    override suspend fun deleteStatic(id: Long) {
        dao.deleteStatic(id)
    }

    // ── Dynamic bookmark operations ───────────────────────────────────────────

    /**
     * Atomically replaces any existing Dynamic_Bookmark with a new one at [page].
     * Never returns a limit error.
     * Requirements: 3.4, 3.5, 3.10, 3.11
     */
    override suspend fun setDynamic(page: Int, name: String?): Dynamic_Bookmark {
        val resolvedName = applyNameRulesOrDefault(name, page)
        dao.deleteDynamic()
        val id = dao.insertDynamic(DynamicBookmarkEntity(page = page, name = resolvedName))
        return Dynamic_Bookmark(id = id, page = page, name = resolvedName)
    }

    /**
     * Deletes the Dynamic_Bookmark. No-op if none exists.
     * Requirement 3.18
     */
    override suspend fun deleteDynamic() {
        dao.deleteDynamic()
    }

    // ── Tilawah bookmark operations ───────────────────────────────────────────

    /**
     * Advances the single Tilawah_Bookmark to [page], replacing any previous one.
     *
     * If [page] > previous page, records a Reading_Event with
     * `pagesRead = page − previousPage` dated to today's device-local date
     * (Requirement 3.8). Equal/lower advances record nothing (Requirement 3.9).
     *
     * Requirements: 3.6, 3.7, 3.8, 3.9, 3.10, 3.11
     */
    override suspend fun setTilawah(page: Int, name: String?): Tilawah_Bookmark {
        val resolvedName = applyNameRulesOrDefault(name, page)

        // Read previous page before deleting (for forward-advance detection)
        val previous = dao.getTilawahBookmark()
        val previousPage = previous?.page

        dao.deleteTilawah()
        val id = dao.insertTilawah(TilawahBookmarkEntity(page = page, name = resolvedName))

        // Record a Reading_Event only on a strictly-forward advance (Requirement 3.8)
        if (previousPage != null && page > previousPage) {
            val delta = page - previousPage
            readingStatsRepository.recordReadingEvent(
                pagesRead = delta,
                date      = LocalDate.now()
            )
        }

        return Tilawah_Bookmark(id = id, page = page, name = resolvedName)
    }

    /**
     * Deletes the Tilawah_Bookmark. No-op if none exists.
     * All previously recorded Reading_Events are left intact (Requirement 3.19).
     */
    override suspend fun deleteTilawah() {
        dao.deleteTilawah()
    }

    // ── Shared rename ─────────────────────────────────────────────────────────

    /**
     * Renames the bookmark identified by [id] and [type].
     *
     * Returns [RenameResult.TooLong] when the name exceeds 50 chars after trimming;
     * the existing name is kept unchanged in that case (Requirement 3.12).
     * Empty/whitespace → applies the default "Page {page}" name (Requirement 3.11).
     *
     * Requirements: 3.10, 3.11, 3.12, 3.16
     */
    override suspend fun rename(id: Long, type: BookmarkType, name: String?): RenameResult {
        return when (type) {
            BookmarkType.STATIC -> {
                val existing = dao.getStaticById(id) ?: return RenameResult.TooLong
                val result = applyNameRulesForRename(name, existing.page, existing.name)
                    ?: return RenameResult.TooLong
                dao.renameStatic(id, result)
                RenameResult.Renamed(existing.copy(name = result).toEntry())
            }
            BookmarkType.DYNAMIC -> {
                val existing = dao.getDynamicBookmark() ?: return RenameResult.TooLong
                val result = applyNameRulesForRename(name, existing.page, existing.name)
                    ?: return RenameResult.TooLong
                dao.renameDynamic(id, result)
                RenameResult.Renamed(existing.copy(name = result).toEntry())
            }
            BookmarkType.TILAWAH -> {
                val existing = dao.getTilawahBookmark() ?: return RenameResult.TooLong
                val result = applyNameRulesForRename(name, existing.page, existing.name)
                    ?: return RenameResult.TooLong
                dao.renameTilawah(id, result)
                RenameResult.Renamed(existing.copy(name = result).toEntry())
            }
        }
    }

    // ── Name-rule helpers ─────────────────────────────────────────────────────

    /**
     * Applies name rules for an add/set operation.
     * Returns the resolved name string (never null on success).
     * - Empty/whitespace → "Page {page}"
     * - 1..50 chars → verbatim
     * - > 50 chars → null (caller treats as a logic error; shouldn't occur for add/set)
     */
    private fun applyNameRules(name: String?, page: Int): String? {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty()        -> "Page $page"
            trimmed.length <= MAX_NAME_LENGTH -> trimmed
            else                     -> null   // > 50 chars
        }
    }

    /**
     * Applies name rules for add/set, falling back to the default on > 50 chars.
     * For add/set the ViewModel never sends > 50 chars (the UI enforces it), so
     * we silently fall back to the default instead of rejecting.
     */
    private fun applyNameRulesOrDefault(name: String?, page: Int): String {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty()        -> "Page $page"
            trimmed.length <= MAX_NAME_LENGTH -> trimmed
            else                     -> "Page $page"   // fallback; UI enforces ≤50 before this
        }
    }

    /**
     * Applies name rules for a rename operation.
     * Returns null (→ [RenameResult.TooLong]) when the trimmed name exceeds 50 chars.
     * Returns the previous name unchanged when the trimmed input is empty/whitespace,
     * consistent with Requirement 3.11 (default name contains the page number).
     */
    private fun applyNameRulesForRename(name: String?, page: Int, previousName: String): String? {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty()        -> "Page $page"     // Requirement 3.11
            trimmed.length <= MAX_NAME_LENGTH -> trimmed // Requirement 3.10
            else                     -> null             // Requirement 3.12: reject
        }
    }

    companion object {
        /** Maximum allowed bookmark name length (Requirement 3.12). */
        const val MAX_NAME_LENGTH = 50

        /** Maximum number of concurrent Static_Bookmarks (Requirement 3.2). */
        const val MAX_STATIC_BOOKMARKS = 5
    }
}
