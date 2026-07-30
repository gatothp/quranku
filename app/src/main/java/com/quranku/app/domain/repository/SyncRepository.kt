package com.quranku.app.domain.repository

import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.SyncStatus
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
     * Uploads all local reading events for [uid] to Firestore.
     * Called after a new reading event is recorded (Tilawah bookmark moves forward).
     */
    suspend fun uploadReadingEvents(uid: String, events: List<ReadingEvent>)

    /**
     * Starts Firestore snapshot listeners for [uid].
     */
    fun startListening(
        uid: String,
        onBookmarks:     suspend (List<BookmarkEntry>) -> Unit,
        onFavorites:     suspend (List<FavoriteEntry>) -> Unit,
        onLastPage:      suspend (page: Int, updatedAt: Long) -> Unit,
        onReadingEvents: suspend (List<ReadingEvent>) -> Unit,
    )

    /** Stops all active Firestore listeners. Call on sign-out. */
    fun stopListening()
}
