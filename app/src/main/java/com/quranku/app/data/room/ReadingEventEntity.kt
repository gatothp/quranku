package com.quranku.app.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.quranku.app.domain.model.ReadingEvent
import java.time.LocalDate

/**
 * Room entity representing a single persisted Reading_Event.
 *
 * Table: reading_events
 *
 * [pagesRead] is always a positive integer (a forward page delta from a tilawah advance).
 * [date] is stored as an ISO-8601 text string (yyyy-MM-dd) because Room lacks a native
 * LocalDate type; [LocalDate.toString()] and [LocalDate.parse] provide a stable round-trip.
 *
 * Requirements: 3.8, 12.2, 12.7
 */
@Entity(tableName = "reading_events")
data class ReadingEventEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    /** Number of pages read in this forward advance. Always > 0. */
    @ColumnInfo(name = "pages_read")
    val pagesRead: Int,

    /** Device-local calendar date of the advance, stored as ISO-8601 text (yyyy-MM-dd). */
    @ColumnInfo(name = "date")
    val date: String   // LocalDate.toString() / LocalDate.parse()
)

// ── Mapping helpers ───────────────────────────────────────────────────────────

/** Maps the Room entity to the domain [ReadingEvent] model. */
fun ReadingEventEntity.toDomain(): ReadingEvent =
    ReadingEvent(pagesRead = pagesRead, date = LocalDate.parse(date))

/** Maps a domain [ReadingEvent] to a new (unsaved) Room entity. */
fun ReadingEvent.toEntity(): ReadingEventEntity =
    ReadingEventEntity(pagesRead = pagesRead, date = date.toString())
