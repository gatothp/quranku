package com.quranku.app.domain.repository

import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.SyncStatus
import com.quranku.app.domain.model.SyncedReadingStats
import kotlinx.coroutines.flow.Flow

/**
 * Coordinates upload and real-time listener-based download of bookmarks and favorites
 * between the local Room database and Firebase Firestore.
 *
 * ## Data flow
 *
 * Local → Cloud (upload):
 *   Call [uploadBookmarks] or [uploadFavorites] after every local mutation.
 *
 * Cloud → Local (download):
 *   Call [startListening] once when the user signs in.
 *   Firestore snapshot listeners push ADDED/MODIFIED/REMOVED changes into Room automatically.
 *
 * ## Conflict resolution
 *   Latest `updatedAt` timestamp wins (both directions).
 *
 * ## Offline
 *   Firestore's built-in offline cache queues writes automatically.
 *   No special handling needed in this layer.
 */
interface SyncRepository {

    /** Live sync status stream consumed by [SyncViewModel]. */
    val syncStatus: Flow<SyncStatus>

    /**
     * Uploads all local bookmarks (Tilawah + User) for [uid] to Firestore.
     * Called after any bookmark mutation.
     */
    suspend fun uploadBookmarks(uid: String, bookmarks: List<BookmarkEntry>)

    /**
     * Uploads all local favorites for [uid] to Firestore.
     * Called after any favorite mutation.
     */
    suspend fun uploadFavorites(uid: String, favorites: List<FavoriteEntry>)

    /**
     * Uploads the current last-read page for [uid] to Firestore.
     * Called whenever the reader page changes.
     */
    suspend fun uploadLastPage(uid: String, page: Int)

    /**
     * Uploads THIS device's own reading-stats contribution for [uid] to Firestore.
     * Written under the device's own id (`reading_stats/{deviceId}`) so multiple
     * devices never overwrite each other. Called after a new reading event is
     * recorded (Tilawah bookmark moves forward) or when the displayed stats change.
     *
     * @param stats This device's per-device contribution (carries its deviceId)
     */
    suspend fun uploadReadingStats(uid: String, stats: SyncedReadingStats)

    /**
     * Starts Firestore snapshot listeners for [uid].
     */
    fun startListening(
        uid: String,
        onBookmarks:     suspend (List<BookmarkEntry>) -> Unit,
        onFavorites:     suspend (List<FavoriteEntry>) -> Unit,
        onLastPage:      suspend (page: Int, updatedAt: Long) -> Unit,
        onReadingStats:  suspend (List<SyncedReadingStats>) -> Unit,
    )

    /** Stops all active Firestore listeners. Call on sign-out. */
    fun stopListening()

    /**
     * Performs a one-time pull (fetch) of remote bookmarks from Firestore for [uid].
     * Used for initial sync when app resumes or user signs in.
     * Does not start listeners — call [startListening] separately.
     */
    suspend fun fetchRemoteBookmarks(uid: String): List<BookmarkEntry>

    /**
     * Performs a one-time pull (fetch) of remote favorites from Firestore for [uid].
     * Used for initial sync when app resumes or user signs in.
     * Does not start listeners — call [startListening] separately.
     */
    suspend fun fetchRemoteFavorites(uid: String): List<FavoriteEntry>

    /**
     * Performs a one-time pull (fetch) of every device's reading-stats contribution
     * from Firestore for [uid]. Used for initial sync when app resumes or user signs in.
     * Does not start listeners — call [startListening] separately.
     *
     * @return one [SyncedReadingStats] per contributing device (empty if none exist)
     */
    suspend fun fetchRemoteReadingStats(uid: String): List<SyncedReadingStats>

    /**
     * Performs a one-time pull (fetch) of remote last-read page from Firestore for [uid].
     * Returns a Pair of (page, updatedAt) or null if not found.
     * Used for initial sync when app resumes or user signs in.
     * Does not start listeners — call [startListening] separately.
     */
    suspend fun fetchRemoteLastPage(uid: String): Pair<Int, Long>?
}
