package com.quranku.app.domain.model

/**
 * Discriminates the two bookmark types used by [BookmarkRepository].
 *
 * - [TILAWAH]: The single mandatory recitation-progress bookmark. Always exists.
 *              Forward advances record Reading_Events via ReadingStatsRepository.
 * - [USER]:    User-created bookmarks (up to 4). Can be renamed, moved, or deleted.
 */
enum class BookmarkType { TILAWAH, USER }

/**
 * Unified list entry returned by [BookmarkRepository.list].
 *
 * Display order: Tilawah first, then User bookmarks by creation time (oldest first).
 */
data class BookmarkEntry(
    val id: Long,
    val page: Int,           // 1..604
    val name: String,        // 1..50 chars after naming rules
    val type: BookmarkType,  // TILAWAH or USER
    val createdAt: Long? = null,
)

// ── Result types ──────────────────────────────────────────────────────────────

/**
 * Result of [BookmarkRepository.addUserBookmark].
 */
sealed interface AddUserResult {
    /** Bookmark was created successfully. */
    data class Added(val bookmark: BookmarkEntry) : AddUserResult
    /** Max 4 user bookmarks already exist; nothing was created. */
    data object LimitReached : AddUserResult
}

/**
 * Result of [BookmarkRepository.updateUserBookmarkPage].
 */
sealed interface UpdatePageResult {
    data class Updated(val bookmark: BookmarkEntry) : UpdatePageResult
    data object NotFound : UpdatePageResult
}

/**
 * Result of rename operations.
 */
sealed interface RenameResult {
    data class Renamed(val bookmark: BookmarkEntry) : RenameResult
    /** Supplied name exceeded 50 chars; previous name was kept. */
    data object TooLong : RenameResult
    data object NotFound : RenameResult
}
