package com.quranku.app.data

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.SyncStatus
import com.quranku.app.domain.repository.SyncRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

private const val TAG = "FirestoreSync"

/**
 * Firestore-backed implementation of [SyncRepository].
 *
 * ## Firestore path layout
 * ```
 * users/{uid}/bookmarks/{bookmarkId}   — Tilawah + user bookmarks
 * users/{uid}/favorites/{favoriteId}   — ayat favorites
 * ```
 *
 * ## Conflict resolution
 * Both local and remote documents carry an `updatedAt` millisecond timestamp.
 * On incoming listener updates, data is accepted as-is (Firestore is the source
 * of truth for remote changes; the local write that triggered an upload already
 * holds the latest state on the writing device).
 *
 * ## Offline behaviour
 * Firestore's built-in offline persistence is enabled in [FirebaseFirestore.getInstance].
 * Writes made offline are queued and flushed automatically when connectivity returns.
 */
class FirestoreSyncRepositoryImpl(
    private val appScope: CoroutineScope,
) : SyncRepository {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()

    private val _syncStatus = MutableStateFlow(SyncStatus.NOT_SIGNED_IN)
    override val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    /** Active Firestore snapshot listeners, stopped on sign-out. */
    private val listeners = mutableListOf<ListenerRegistration>()

    // ── Upload ────────────────────────────────────────────────────────────────

    override suspend fun uploadBookmarks(uid: String, bookmarks: List<BookmarkEntry>) {
        _syncStatus.value = SyncStatus.SYNCING
        try {
            val col = db.collection("users").document(uid).collection("bookmarks")
            val batch = db.batch()
            val now = System.currentTimeMillis()

            // Clear existing docs and replace with current local state
            val existing = col.get().await()
            existing.documents.forEach { batch.delete(it.reference) }

            bookmarks.forEach { entry ->
                val docId = "${entry.type.name.lowercase()}_${entry.id}"
                val doc = col.document(docId)
                batch.set(doc, entry.toFirestoreMap(now))
            }
            batch.commit().await()
            _syncStatus.value = SyncStatus.SYNCED
        } catch (e: Exception) {
            _syncStatus.value = SyncStatus.ERROR
        }
    }

    override suspend fun uploadFavorites(uid: String, favorites: List<FavoriteEntry>) {
        _syncStatus.value = SyncStatus.SYNCING
        try {
            val col = db.collection("users").document(uid).collection("favorites")
            val batch = db.batch()
            val now = System.currentTimeMillis()

            val existing = col.get().await()
            existing.documents.forEach { batch.delete(it.reference) }

            favorites.forEach { entry ->
                val doc = col.document("fav_${entry.id}")
                batch.set(doc, entry.toFirestoreMap(now))
            }
            batch.commit().await()
            _syncStatus.value = SyncStatus.SYNCED
        } catch (e: Exception) {
            _syncStatus.value = SyncStatus.ERROR
        }
    }

    override suspend fun uploadReadingEvents(uid: String, events: List<ReadingEvent>) {
        if (events.isEmpty()) {
            Log.d(TAG, "uploadReadingEvents: skipped — no events")
            return
        }
        // Aggregate by date — store one document per date with the total pages.
        // This is idempotent: re-uploading the same data produces the same documents.
        val byDate = events.groupBy { it.date }
            .mapValues { (_, evts) -> evts.sumOf { it.pagesRead } }
        Log.d(TAG, "uploadReadingEvents: uploading ${byDate.size} date-totals: $byDate")
        try {
            val col = db.collection("users").document(uid).collection("reading_events")
            val batch = db.batch()
            byDate.forEach { (date, total) ->
                // Document ID = the date string. One doc per day, always replaced with the total.
                batch.set(col.document(date.toString()), mapOf(
                    "pagesRead" to total,
                    "date"      to date.toString(),
                ))
            }
            batch.commit().await()
            Log.d(TAG, "uploadReadingEvents: upload success")
        } catch (e: Exception) {
            Log.e(TAG, "uploadReadingEvents: FAILED — ${e.message}", e)
        }
    }

    override suspend fun uploadLastPage(uid: String, page: Int) {
        try {
            db.collection("users").document(uid)
                .collection("settings").document("last_page")
                .set(mapOf(
                    "page"      to page,
                    "updatedAt" to System.currentTimeMillis(),
                )).await()
        } catch (_: Exception) {}
    }

    // ── Listeners ─────────────────────────────────────────────────────────────

    override fun startListening(
        uid: String,
        onBookmarks:     suspend (List<BookmarkEntry>) -> Unit,
        onFavorites:     suspend (List<FavoriteEntry>) -> Unit,
        onLastPage:      suspend (page: Int, updatedAt: Long) -> Unit,
        onReadingEvents: suspend (List<ReadingEvent>) -> Unit,
    ) {
        stopListening()
        _syncStatus.value = SyncStatus.SYNCING

        // Bookmark listener
        val bookmarkListener = db.collection("users").document(uid)
            .collection("bookmarks")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "bookmarks listener ERROR: ${error.message}", error)
                    _syncStatus.value = SyncStatus.ERROR
                    return@addSnapshotListener
                }
                val docs = snapshot?.documents ?: return@addSnapshotListener
                Log.d(TAG, "bookmarks listener fired: ${docs.size} documents in Firestore")
                docs.forEach { doc ->
                    Log.d(TAG, "  doc ${doc.id}: ${doc.data}")
                }
                val bookmarks = docs.mapNotNull { it.toBookmarkEntry() }
                Log.d(TAG, "  → parsed to ${bookmarks.size} BookmarkEntry objects")
                appScope.launch(Dispatchers.IO) {
                    onBookmarks(bookmarks)
                    _syncStatus.value = SyncStatus.SYNCED
                }
            }

        // Favorite listener
        val favoriteListener = db.collection("users").document(uid)
            .collection("favorites")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "favorites listener ERROR: ${error.message}", error)
                    _syncStatus.value = SyncStatus.ERROR
                    return@addSnapshotListener
                }
                val docs = snapshot?.documents ?: return@addSnapshotListener
                Log.d(TAG, "favorites listener fired: ${docs.size} documents in Firestore")
                docs.forEach { doc ->
                    Log.d(TAG, "  doc ${doc.id}: ${doc.data}")
                }
                val favorites = docs.mapNotNull { it.toFavoriteEntry() }
                Log.d(TAG, "  → parsed to ${favorites.size} FavoriteEntry objects")
                appScope.launch(Dispatchers.IO) {
                    onFavorites(favorites)
                    _syncStatus.value = SyncStatus.SYNCED
                }
            }

        // Last-page listener
        val lastPageListener = db.collection("users").document(uid)
            .collection("settings").document("last_page")
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                val page      = snapshot.getLong("page")?.toInt() ?: return@addSnapshotListener
                val updatedAt = snapshot.getLong("updatedAt") ?: 0L
                appScope.launch(Dispatchers.IO) {
                    onLastPage(page, updatedAt)
                    _syncStatus.value = SyncStatus.SYNCED
                }
            }

        // Reading events listener
        val readingEventsListener = db.collection("users").document(uid)
            .collection("reading_events")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "reading_events listener error: ${error.message}", error)
                    _syncStatus.value = SyncStatus.ERROR
                    return@addSnapshotListener
                }
                if (snapshot == null) {
                    Log.w(TAG, "reading_events listener: null snapshot")
                    return@addSnapshotListener
                }
                Log.d(TAG, "reading_events listener fired: ${snapshot.documents.size} docs")
                val events = snapshot.documents.mapNotNull { doc ->
                    try {
                        val pagesRead = doc.getLong("pagesRead")?.toInt() ?: return@mapNotNull null
                        val date      = java.time.LocalDate.parse(doc.getString("date") ?: return@mapNotNull null)
                        Log.d(TAG, "  parsed event: $pagesRead pages on $date")
                        ReadingEvent(pagesRead = pagesRead, date = date)
                    } catch (e: Exception) {
                        Log.e(TAG, "  failed to parse event doc ${doc.id}: ${e.message}")
                        null
                    }
                }
                Log.d(TAG, "reading_events listener: calling onReadingEvents with ${events.size} events")
                appScope.launch(Dispatchers.IO) {
                    onReadingEvents(events)
                    _syncStatus.value = SyncStatus.SYNCED
                }
            }

        listeners.add(bookmarkListener)
        listeners.add(favoriteListener)
        listeners.add(lastPageListener)
        listeners.add(readingEventsListener)
    }

    override fun stopListening() {
        listeners.forEach { it.remove() }
        listeners.clear()
        _syncStatus.value = SyncStatus.NOT_SIGNED_IN
    }

    // ── Pull (fetch-once) operations for initial sync ─────────────────────────

    override suspend fun fetchRemoteBookmarks(uid: String): List<BookmarkEntry> {
        return try {
            val snapshot = db.collection("users").document(uid)
                .collection("bookmarks")
                .get().await()
            snapshot.documents.mapNotNull { it.toBookmarkEntry() }
        } catch (e: Exception) {
            Log.e(TAG, "fetchRemoteBookmarks failed: ${e.message}", e)
            emptyList()
        }
    }

    override suspend fun fetchRemoteFavorites(uid: String): List<FavoriteEntry> {
        return try {
            val snapshot = db.collection("users").document(uid)
                .collection("favorites")
                .get().await()
            snapshot.documents.mapNotNull { it.toFavoriteEntry() }
        } catch (e: Exception) {
            Log.e(TAG, "fetchRemoteFavorites failed: ${e.message}", e)
            emptyList()
        }
    }

    override suspend fun fetchRemoteReadingEvents(uid: String): List<ReadingEvent> {
        return try {
            val snapshot = db.collection("users").document(uid)
                .collection("reading_events")
                .get().await()
            snapshot.documents.mapNotNull { doc ->
                try {
                    val pagesRead = doc.getLong("pagesRead")?.toInt() ?: return@mapNotNull null
                    val date      = java.time.LocalDate.parse(doc.getString("date") ?: return@mapNotNull null)
                    ReadingEvent(pagesRead = pagesRead, date = date)
                } catch (e: Exception) {
                    Log.e(TAG, "failed to parse reading event doc ${doc.id}: ${e.message}")
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "fetchRemoteReadingEvents failed: ${e.message}", e)
            emptyList()
        }
    }

    override suspend fun fetchRemoteLastPage(uid: String): Pair<Int, Long>? {
        return try {
            val snapshot = db.collection("users").document(uid)
                .collection("settings").document("last_page")
                .get().await()
            val page      = snapshot.getLong("page")?.toInt() ?: return null
            val updatedAt = snapshot.getLong("updatedAt") ?: return null
            Pair(page, updatedAt)
        } catch (e: Exception) {
            Log.e(TAG, "fetchRemoteLastPage failed: ${e.message}", e)
            null
        }
    }

    // ── Firestore ↔ Domain mappers ────────────────────────────────────────────

    private fun BookmarkEntry.toFirestoreMap(updatedAt: Long): Map<String, Any?> = mapOf(
        "bookmark_name" to name,
        "page_number"   to page,
        "type"          to type.name,
        "createdAt"     to (createdAt ?: updatedAt),
        "updatedAt"     to updatedAt,
    )

    private fun FavoriteEntry.toFirestoreMap(updatedAt: Long): Map<String, Any?> = mapOf(
        "favorite_name" to name,
        "surah"         to surat,
        "ayat"          to ayat,
        "createdAt"     to createdAt,
        "updatedAt"     to updatedAt,
    )

    private fun com.google.firebase.firestore.DocumentSnapshot.toBookmarkEntry(): BookmarkEntry? {
        return try {
            val type = BookmarkType.valueOf(getString("type") ?: return null)
            BookmarkEntry(
                id        = 0L,   // local Room id not stored in Firestore; assigned by Room on merge
                page      = getLong("page_number")?.toInt() ?: return null,
                name      = getString("bookmark_name") ?: return null,
                type      = type,
                createdAt = getLong("createdAt"),
            )
        } catch (_: Exception) { null }
    }

    private fun com.google.firebase.firestore.DocumentSnapshot.toFavoriteEntry(): FavoriteEntry? {
        return try {
            FavoriteEntry(
                id        = 0L,
                surat     = getLong("surah")?.toInt() ?: return null,
                ayat      = getLong("ayat")?.toInt() ?: return null,
                name      = getString("favorite_name") ?: return null,
                createdAt = getLong("createdAt") ?: System.currentTimeMillis(),
            )
        } catch (_: Exception) { null }
    }
}
