package com.quranku.app.data.room

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Single Room database for the Quranku app.
 *
 * Contains six tables:
 *  - `reading_events`    — persisted [ReadingEventEntity] records (Requirement 12.7)
 *  - `static_bookmarks`  — [StaticBookmarkEntity] (up to 5; Requirement 3.1)
 *  - `dynamic_bookmark`  — [DynamicBookmarkEntity] (at most 1; Requirement 3.4)
 *  - `tilawah_bookmark`  — [TilawahBookmarkEntity] (at most 1; Requirement 3.6)
 *  - `favorites`         — [FavoriteEntity] (unlimited; Requirement 6.1)
 *
 * Build the singleton via [androidx.room.Room.databaseBuilder] in the DI layer:
 *
 * ```kotlin
 * Room.databaseBuilder(context, AppDatabase::class.java, "quranku.db").build()
 * ```
 *
 * Requirements: 3.1, 3.4, 3.6, 3.8, 6.1, 6.2, 12.2, 12.7
 */
@Database(
    entities = [
        ReadingEventEntity::class,
        StaticBookmarkEntity::class,
        DynamicBookmarkEntity::class,
        TilawahBookmarkEntity::class,
        FavoriteEntity::class,
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    /** Provides access to the `reading_events` table. */
    abstract fun readingEventDao(): ReadingEventDao

    /** Provides access to the three bookmark tables. */
    abstract fun bookmarkDao(): BookmarkDao

    /** Provides access to the `favorites` table. */
    abstract fun favoritesDao(): FavoritesDao
}
