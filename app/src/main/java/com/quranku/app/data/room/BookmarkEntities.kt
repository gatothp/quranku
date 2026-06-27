package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.Dynamic_Bookmark
import com.quranku.app.domain.model.Static_Bookmark
import com.quranku.app.domain.model.Tilawah_Bookmark

// ── Static bookmark ───────────────────────────────────────────────────────────

/**
 * Room entity for a Static_Bookmark. Up to 5 may exist simultaneously.
 * The [page] is immutable after creation — it is never updated, only inserted or deleted.
 *
 * Requirements: 3.1, 3.2, 3.3, 3.17
 */
@Entity(tableName = "static_bookmarks")
data class StaticBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    /** The permanently tied page number (1..604). */
    @ColumnInfo(name = "page")
    val page: Int,

    /** Display name (1..50 chars after name-rule application). */
    @ColumnInfo(name = "name")
    val name: String
)

fun StaticBookmarkEntity.toDomain(): Static_Bookmark =
    Static_Bookmark(id = id, page = page, name = name)

fun StaticBookmarkEntity.toEntry(): BookmarkEntry =
    BookmarkEntry(id = id, page = page, name = name, type = BookmarkType.STATIC)

// ── Dynamic bookmark ──────────────────────────────────────────────────────────

/**
 * Room entity for the single Dynamic_Bookmark. At most one row exists at a time;
 * setting a new Dynamic_Bookmark deletes the previous one atomically.
 *
 * Requirements: 3.4, 3.5, 3.18
 */
@Entity(tableName = "dynamic_bookmark")
data class DynamicBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    /** The current reading-position page (1..604). */
    @ColumnInfo(name = "page")
    val page: Int,

    /** Display name (1..50 chars after name-rule application). */
    @ColumnInfo(name = "name")
    val name: String
)

fun DynamicBookmarkEntity.toDomain(): Dynamic_Bookmark =
    Dynamic_Bookmark(id = id, page = page, name = name)

fun DynamicBookmarkEntity.toEntry(): BookmarkEntry =
    BookmarkEntry(id = id, page = page, name = name, type = BookmarkType.DYNAMIC)

// ── Tilawah bookmark ──────────────────────────────────────────────────────────

/**
 * Room entity for the single Tilawah_Bookmark. At most one row exists at a time;
 * advancing it deletes the previous one atomically.
 *
 * Requirements: 3.6, 3.7, 3.8, 3.9, 3.19
 */
@Entity(tableName = "tilawah_bookmark")
data class TilawahBookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    /** The current tilawah-progress page (1..604). */
    @ColumnInfo(name = "page")
    val page: Int,

    /** Display name (1..50 chars after name-rule application). */
    @ColumnInfo(name = "name")
    val name: String
)

fun TilawahBookmarkEntity.toDomain(): Tilawah_Bookmark =
    Tilawah_Bookmark(id = id, page = page, name = name)

fun TilawahBookmarkEntity.toEntry(): BookmarkEntry =
    BookmarkEntry(id = id, page = page, name = name, type = BookmarkType.TILAWAH)
