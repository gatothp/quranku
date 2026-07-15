package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.FavoriteEntry

/**
 * Room entity for persisting an ayat favorite to the on-disk database.
 *
 * @param id        Auto-generated primary key.
 * @param surat     Surat number (1–114).
 * @param ayat      Ayat number within the surat (≥ 1).
 * @param name      Display name (1..50 characters).
 * @param createdAt Timestamp when created (milliseconds since epoch).
 *
 * Requirements: 8.4
 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "surat")
    val surat: Int,

    @ColumnInfo(name = "ayat")
    val ayat: Int,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Extension: Convert Room entity to domain model.
 *
 * Requirements: 8.4
 */
fun FavoriteEntity.toDomain(): FavoriteEntry =
    FavoriteEntry(
        id = id,
        surat = surat,
        ayat = ayat,
        name = name,
        createdAt = createdAt
    )
