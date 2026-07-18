package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.LastReadEntry

/**
 * Room entity for a single last-read page record.
 *
 * @param id         Auto-generated primary key.
 * @param pageNumber Quran page number (1..604).
 * @param timestamp  Milliseconds since epoch — used for ordering (most-recent first)
 *                   and for pruning the oldest entries when the table exceeds 10 rows.
 */
@Entity(tableName = "last_read")
data class LastReadEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "page_number")
    val pageNumber: Int,

    @ColumnInfo(name = "timestamp")
    val timestamp: Long = System.currentTimeMillis()
)

/** Convert Room entity to domain model. */
fun LastReadEntity.toDomain(): LastReadEntry =
    LastReadEntry(id = id, pageNumber = pageNumber, timestamp = timestamp)
