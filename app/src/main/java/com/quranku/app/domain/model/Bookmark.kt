package com.quranku.app.domain.model

/**
 * Discriminates the three bookmark types stored and returned by [BookmarkRepository].
 */
enum class BookmarkType { STATIC, DYNAMIC, TILAWAH }

/**
 * Unified list entry returned by [BookmarkRepository.list].
 * The [type] discriminator distinguishes Static_Bookmarks, the Dynamic_Bookmark,
 * and the Tilawah_Bookmark so the UI can render a visual distinction for each.
 */
data class BookmarkEntry(
    val id: Long,
    val page: Int,           // 1..604
    val name: String,        // 1..50 chars after applying naming rules
    val type: BookmarkType   // STATIC, DYNAMIC, or TILAWAH
)

/**
 * A permanently page-tied bookmark. Up to 5 may exist simultaneously.
 * Once created, [page] cannot be changed; the bookmark can only be renamed or deleted.
 */
data class Static_Bookmark(
    val id: Long,
    val page: Int,    // 1..604; immutable after creation
    val name: String  // 1..50 chars
)

/**
 * The single reading-position bookmark. At most one exists at a time.
 * Setting a new one atomically replaces any previous Dynamic_Bookmark.
 */
data class Dynamic_Bookmark(
    val id: Long,
    val page: Int,    // 1..604
    val name: String  // 1..50 chars
)

/**
 * The single tilawah (recitation) progress bookmark. At most one exists at a time.
 * Advancing it to a strictly greater page records a [ReadingEvent] for the page delta.
 * An equal or lower advance moves the bookmark but records nothing.
 */
data class Tilawah_Bookmark(
    val id: Long,
    val page: Int,    // 1..604
    val name: String  // 1..50 chars
)

// ── Typed result types ────────────────────────────────────────────────────────

/**
 * Result of [BookmarkRepository.addStatic].
 * Returns [Added] when a new Static_Bookmark was created, or [LimitReached] when
 * the maximum of 5 Static_Bookmarks already exist.
 */
sealed interface AddStaticResult {
    /** A new Static_Bookmark was successfully created. */
    data class Added(val bookmark: Static_Bookmark) : AddStaticResult

    /** The 5-bookmark limit is already reached; no bookmark was created. */
    data object LimitReached : AddStaticResult
}

/**
 * Result of [BookmarkRepository.rename].
 * Returns [Renamed] when the name was accepted and stored, or [TooLong] when the
 * supplied name exceeded 50 characters and the previous name was retained.
 */
sealed interface RenameResult {
    /** The bookmark was successfully renamed; [entry] reflects the updated state. */
    data class Renamed(val entry: BookmarkEntry) : RenameResult

    /** The supplied name was > 50 chars; the old name was kept unchanged. */
    data object TooLong : RenameResult
}
