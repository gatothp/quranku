package com.quranku.app.data

import com.quranku.app.data.room.BookmarkDao
import com.quranku.app.data.room.TilawahBookmarkEntity
import com.quranku.app.data.room.UserBookmarkEntity
import com.quranku.app.data.room.toEntry
import com.quranku.app.domain.model.AddUserResult
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.RenameResult
import com.quranku.app.domain.model.UpdatePageResult
import com.quranku.app.domain.repository.BookmarkRepository
import com.quranku.app.domain.repository.ReadingStatsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate

/**
 * Room-backed implementation of [BookmarkRepository].
 *
 * Two bookmark types are stored:
 * - **Tilawah** (`tilawah_bookmark` table): exactly 1 row; mandatory.
 * - **User** (`user_bookmarks` table): 0–4 rows; user-created.
 *
 * Naming rules (applied by [applyNameRules] / [applyNameRulesForRename]):
 * 1. Trim whitespace.
 * 2. Empty/whitespace-only → "Page {page}".
 * 3. 1–50 chars → stored verbatim.
 * 4. >50 chars → return null / [RenameResult.TooLong]; previous name unchanged.
 *
 * Forward Tilawah advances record a Reading_Event via [ReadingStatsRepository].
 */
class BookmarkRepositoryImpl(
    private val dao: BookmarkDao,
    private val readingStatsRepository: ReadingStatsRepository,
) : BookmarkRepository {

    // ── Reactive list ─────────────────────────────────────────────────────────

    override fun list(): Flow<List<BookmarkEntry>> =
        combine(
            dao.observeTilawahBookmark(),
            dao.observeUserBookmarks()
        ) { tilawah, users ->
            buildList {
                tilawah?.let { add(it.toEntry()) }
                addAll(users.map { it.toEntry() })
            }
        }

    // ── Query ─────────────────────────────────────────────────────────────────

    override suspend fun getTilawah(): BookmarkEntry? =
        dao.getTilawahBookmark()?.toEntry()

    override suspend fun isPageBookmarked(page: Int): Boolean =
        dao.isPageBookmarked(page)

    // ── Tilawah operations ────────────────────────────────────────────────────

    override suspend fun setTilawah(page: Int, name: String?): BookmarkEntry {
        val previous = dao.getTilawahBookmark()
        val previousPage = previous?.page
        val isFirstMove = previous == null || previousPage == 1

        // Determine the name to store
        val resolvedName = if (previous != null && name == null) {
            // No new name supplied — keep the existing name
            previous.name
        } else {
            applyNameRules(name, page)
        }

        if (previous != null) {
            dao.updateTilawah(previous.id, page, resolvedName, System.currentTimeMillis())
        } else {
            dao.insertTilawah(TilawahBookmarkEntity(page = page, name = resolvedName))
        }

        // Record a Reading_Event for forward advances, including wrap-around past page 604.
        // BUT: Skip recording if this is the first move from page 1 (initial position setting)
        //
        // Wrap-around detection: if the new page is less than the previous page but the
        // gap backwards is more than half the Quran (300 pages), we treat this as the user
        // finishing near page 604 and continuing from the beginning, NOT as a backward move.
        //
        //   Normal forward:   previousPage=300 → page=310  → +10 pages
        //   Wrap-around:      previousPage=598 → page=10   → (604-598)+10 = 16 pages
        //   Backward (review): previousPage=300 → page=200 → no event recorded
        //   Initial position:  previousPage=1   → page=162 → no event recorded (first move)
        if (previousPage != null && !isFirstMove) {
            val pagesRead = if (page > previousPage) {
                // Simple forward advance
                page - previousPage
            } else if (previousPage - page > QURAN_HALF_PAGES) {
                // Wrap-around: user passed page 604 and continued from near the start
                (QURAN_TOTAL_PAGES - previousPage) + page
            } else {
                // Genuine backward move — no event
                0
            }
            if (pagesRead > 0) {
                readingStatsRepository.recordReadingEvent(
                    pagesRead = pagesRead,
                    date      = LocalDate.now()
                )
            }
        }

        return dao.getTilawahBookmark()!!.toEntry()
    }

    override suspend fun renameTilawah(name: String?): RenameResult {
        val existing = dao.getTilawahBookmark()
            ?: return RenameResult.NotFound
        val resolved = applyNameRulesForRename(name, existing.page)
            ?: return RenameResult.TooLong
        dao.renameTilawah(resolved)
        return RenameResult.Renamed(dao.getTilawahBookmark()!!.toEntry())
    }

    override suspend fun ensureTilawahExists() {
        if (dao.getTilawahBookmark() == null) {
            dao.insertTilawah(TilawahBookmarkEntity(page = 1, name = DEFAULT_TILAWAH_NAME))
        }
    }

    override suspend fun updateTilawahPositionOnly(page: Int, name: String?): BookmarkEntry {
        val previous = dao.getTilawahBookmark()
        
        val resolvedName = if (previous != null && name == null) {
            previous.name
        } else {
            applyNameRules(name, page)
        }

        if (previous != null) {
            dao.updateTilawah(previous.id, page, resolvedName, System.currentTimeMillis())
        } else {
            dao.insertTilawah(TilawahBookmarkEntity(page = page, name = resolvedName))
        }

        // DO NOT record reading event - this is for sync updates only
        return dao.getTilawahBookmark()!!.toEntry()
    }

    override suspend fun undoTilawahMove(currentPage: Int, originalPage: Int) {
        // Restore position without recording an event
        updateTilawahPositionOnly(originalPage)
        // Reverse the reading event that was recorded when the user clicked forward
        if (currentPage > originalPage) {
            readingStatsRepository.adjustDailyProgress(
                delta = -(currentPage - originalPage),
                date  = LocalDate.now()
            )
        }
    }

    // ── User bookmark operations ──────────────────────────────────────────────

    override suspend fun addUserBookmark(page: Int, name: String?): AddUserResult {
        if (dao.countUserBookmarks() >= MAX_USER_BOOKMARKS) {
            return AddUserResult.LimitReached
        }
        val resolvedName = applyNameRules(name, page)
        val id = dao.insertUserBookmark(
            UserBookmarkEntity(page = page, name = resolvedName)
        )
        return AddUserResult.Added(
            BookmarkEntry(id = id, page = page, name = resolvedName, type = BookmarkType.USER)
        )
    }

    override suspend fun deleteUserBookmark(id: Long) {
        dao.deleteUserBookmark(id)
    }

    override suspend fun updateUserBookmarkPage(id: Long, page: Int): UpdatePageResult {
        val existing = dao.getUserBookmarkById(id)
            ?: return UpdatePageResult.NotFound
        dao.updateUserBookmarkPage(id, page)
        return UpdatePageResult.Updated(
            BookmarkEntry(
                id   = existing.id,
                page = page,
                name = existing.name,
                type = BookmarkType.USER
            )
        )
    }

    override suspend fun rename(id: Long, type: BookmarkType, name: String?): RenameResult =
        when (type) {
            BookmarkType.TILAWAH -> renameTilawah(name)
            BookmarkType.USER    -> {
                val existing = dao.getUserBookmarkById(id)
                    ?: return RenameResult.NotFound
                val resolved = applyNameRulesForRename(name, existing.page)
                    ?: return RenameResult.TooLong
                dao.renameUserBookmark(id, resolved)
                val updated = dao.getUserBookmarkById(id)!!
                RenameResult.Renamed(updated.toEntry())
            }
        }

    // ── Naming rule helpers ───────────────────────────────────────────────────

    /**
     * Applies naming rules for create/set operations.
     * >50 chars falls back to default rather than failing (the UI enforces the limit before
     * calling this, so the fallback is a safety net only).
     */
    private fun applyNameRules(name: String?, page: Int): String {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty()             -> "Page $page"
            trimmed.length <= MAX_NAME_LEN -> trimmed
            else                          -> "Page $page"   // UI guard; shouldn't reach here
        }
    }

    /**
     * Applies naming rules for rename operations.
     * Returns null when the trimmed name exceeds 50 chars (caller returns [RenameResult.TooLong]).
     */
    private fun applyNameRulesForRename(name: String?, page: Int): String? {
        val trimmed = name?.trim() ?: ""
        return when {
            trimmed.isEmpty()             -> "Page $page"
            trimmed.length <= MAX_NAME_LEN -> trimmed
            else                          -> null   // reject
        }
    }

    companion object {
        const val MAX_NAME_LEN         = 50
        const val MAX_USER_BOOKMARKS   = 4
        const val DEFAULT_TILAWAH_NAME = "Tilawah"
        const val QURAN_TOTAL_PAGES    = 604
        const val QURAN_HALF_PAGES     = QURAN_TOTAL_PAGES / 2   // 302 — wrap threshold
    }
}
