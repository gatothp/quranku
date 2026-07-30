package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType

// ── Tilawah bookmark ──────────────────────────────────────────────────────────

/**
 * Room entity for the single mandatory Tilawah bookmark.
 * At most one row exists in this table at any time.
 *
 * Created automatically on first app launch via [BookmarkRepository.ensureTilawahExists].
 */
@Entity(tableName = "tilawah_bookmark")
data class TilawahBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    /** Current recitation-progress page (1..604). Mutable. */
    @ColumnInfo(name = "page")
    val page: Int,

    /** Display name (1..50 chars after naming rules). Default: "Tilawah". */
    @ColumnInfo(name = "name")
    val name: String,

    /** Unix epoch ms — updated on every setTilawah call; used for sync conflict resolution. */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long = System.currentTimeMillis(),
)

fun TilawahBookmarkEntity.toEntry(): BookmarkEntry =
    BookmarkEntry(id = id, page = page, name = name, type = BookmarkType.TILAWAH, createdAt = updatedAt)

// ── User bookmarks ────────────────────────────────────────────────────────────

/**
 * Room entity for a user-created bookmark. Up to 4 may exist simultaneously.
 * Unlike the old Static_Bookmark, the [page] is mutable (user can move the bookmark).
 *
 * Ordered by [createdAt] ascending for consistent display.
 */
@Entity(tableName = "user_bookmarks")
data class UserBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    /** The bookmarked page (1..604). Mutable. */
    @ColumnInfo(name = "page")
    val page: Int,

    /** Display name (1..50 chars after naming rules). */
    @ColumnInfo(name = "name")
    val name: String,

    /** Unix epoch milliseconds — used to sort bookmarks oldest-first. */
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

fun UserBookmarkEntity.toEntry(): BookmarkEntry =
    BookmarkEntry(id = id, page = page, name = name, type = BookmarkType.USER, createdAt = createdAt)
