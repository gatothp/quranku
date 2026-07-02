package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.FavoriteEntry

/**
 * Room entity for persisting a favorite to the on-disk database.
 *
 * @param id Auto-generated primary key.
 * @param page Quran page number (1..604).
 * @param name Display name (1..50 characters).
 * @param createdAt Timestamp when created (milliseconds since epoch).
 *
 * Requirements: 6.1, 6.2
 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "page")
    val page: Int,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Extension: Convert Room entity to domain model.
 *
 * Requirements: 6.1
 */
fun FavoriteEntity.toDomain(): FavoriteEntry =
    FavoriteEntry(
        id = id,
        page = page,
        name = name,
        createdAt = createdAt
    )
