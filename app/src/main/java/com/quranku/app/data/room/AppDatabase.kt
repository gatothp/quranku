package com.quranku.app.data.room

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Single Room database for the Quranku app.
 *
 * Tables:
 *  - `reading_events`   — [ReadingEventEntity] records (reading statistics)
 *  - `synced_stats`     — [SyncedStatsEntity] (synced aggregate statistics)
 *  - `tilawah_bookmark` — [TilawahBookmarkEntity] (exactly 1 row; mandatory)
 *  - `user_bookmarks`   — [UserBookmarkEntity] (0–4 rows; user-created)
 *  - `favorites`        — [FavoriteEntity] (unlimited)
 *  - `last_read`        — [LastReadEntity] (up to 10 entries; most-recent first)
 *
 * Version history:
 *  - 1: initial schema
 *  - 2: added bookmark tables (static_bookmarks, dynamic_bookmark, tilawah_bookmark)
 *  - 3: removed static_bookmarks and dynamic_bookmark; replaced with user_bookmarks;
 *       added created_at column to tilawah_bookmark table
 *  - 4: minor schema fix
 *  - 5: replaced `page` column with `surat`+`ayat` in favorites table (ayat-level favorites)
 *  - 6: added `last_read` table for recent page tracking
 *  - 7: added `updated_at` column to tilawah_bookmark for sync conflict resolution
 *  - 8: added `synced_stats` table for storing synced aggregate reading statistics
 *  - 9: re-keyed `synced_stats` from per-date to per-device (device_id PK) for
 *       conflict-free per-device reading-stats merge
 *
 * fallbackToDestructiveMigration is used during development — acceptable for this project.
 */
@Database(
    entities = [
        ReadingEventEntity::class,
        SyncedStatsEntity::class,
        TilawahBookmarkEntity::class,
        UserBookmarkEntity::class,
        FavoriteEntity::class,
        LastReadEntity::class,
    ],
    version = 9,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    companion object {
        /**
         * v8 → v9: the `synced_stats` table changed from being keyed by date to being
         * keyed by device. The old rows were only a re-derivable cache, so we drop and
         * recreate the table. All other tables (events, bookmarks, favorites, last_read)
         * are preserved. Providing this explicit migration avoids the destructive
         * fallback wiping user data on this version bump.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `synced_stats`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `synced_stats` (
                        `device_id` TEXT NOT NULL,
                        `daily` INTEGER NOT NULL,
                        `weekly` INTEGER NOT NULL,
                        `monthly` INTEGER NOT NULL,
                        `reference_date` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`device_id`)
                    )
                    """.trimIndent()
                )
            }
        }
    }

    /** Provides access to the `reading_events` table. */
    abstract fun readingEventDao(): ReadingEventDao

    /** Provides access to the `synced_stats` table. */
    abstract fun syncedStatsDao(): SyncedStatsDao

    /** Provides access to the bookmark tables (tilawah + user). */
    abstract fun bookmarkDao(): BookmarkDao

    /** Provides access to the `favorites` table. */
    abstract fun favoritesDao(): FavoritesDao

    /** Provides access to the `last_read` table. */
    abstract fun lastReadDao(): LastReadDao
}
