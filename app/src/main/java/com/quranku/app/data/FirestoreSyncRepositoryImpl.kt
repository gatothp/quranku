package com.quranku.app.data

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.SyncStatus
import com.quranku.app.domain.model.SyncedReadingStats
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

    override suspend fun uploadReadingStats(uid: String, stats: SyncedReadingStats) {
        _syncStatus.value = SyncStatus.SYNCING
        Log.d(TAG, "uploadReadingStats: START uploading stats for ${stats.referenceDate}: daily=${stats.daily}, weekly=${stats.weekly}, monthly=${stats.monthly}")
        try {
            // Store a single document with the aggregated stats
            db.collection("users").document(uid)
                .collection("reading_stats").document("current")
                .set(mapOf(
                    "daily"         to stats.daily,
                    "weekly"        to stats.weekly,
                    "monthly"       to stats.monthly,
                    "referenceDate" to stats.referenceDate.toString(),
                    "updatedAt"     to stats.updatedAt,
                )).await()
            Log.d(TAG, "uploadReadingStats: SUCCESS - stats uploaded to Firestore")
            _syncStatus.value = SyncStatus.SYNCED
        } catch (e: Exception) {
            Log.e(TAG, "uploadReadingStats: FAILED — ${e.message}", e)
            _syncStatus.value = SyncStatus.ERROR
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
        onReadingStats:  suspend (SyncedReadingStats) -> Unit,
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

        // Reading stats listener
        val readingStatsListener = db.collection("users").document(uid)
            .collection("reading_stats").document("current")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "reading_stats listener error: ${error.message}", error)
                    _syncStatus.value = SyncStatus.ERROR
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    Log.w(TAG, "reading_stats listener: no stats document exists yet")
                    return@addSnapshotListener
                }
                Log.d(TAG, "reading_stats listener fired: ${snapshot.data}")
                try {
                    val daily = snapshot.getLong("daily")?.toInt() ?: 0
                    val weekly = snapshot.getLong("weekly")?.toInt() ?: 0
                    val monthly = snapshot.getLong("monthly")?.toInt() ?: 0
                    val referenceDate = java.time.LocalDate.parse(
                        snapshot.getString("referenceDate") ?: return@addSnapshotListener
                    )
                    val updatedAt = snapshot.getLong("updatedAt") ?: 0L
                    
                    val stats = SyncedReadingStats(
                        daily = daily,
                        weekly = weekly,
                        monthly = monthly,
                        referenceDate = referenceDate,
                        updatedAt = updatedAt
                    )
                    Log.d(TAG, "  parsed stats: $stats")
                    appScope.launch(Dispatchers.IO) {
                        onReadingStats(stats)
                        _syncStatus.value = SyncStatus.SYNCED
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "  failed to parse reading stats: ${e.message}")
                }
            }

        listeners.add(bookmarkListener)
        listeners.add(favoriteListener)
        listeners.add(lastPageListener)
        listeners.add(readingStatsListener)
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

    override suspend fun fetchRemoteReadingStats(uid: String): SyncedReadingStats? {
        return try {
            // Force fetch from server, not cache
            val snapshot = db.collection("users").document(uid)
                .collection("reading_stats").document("current")
                .get(com.google.firebase.firestore.Source.SERVER).await()
            
            if (!snapshot.exists()) {
                Log.d(TAG, "fetchRemoteReadingStats: no stats document exists on server")
                return null
            }
            
            val daily = snapshot.getLong("daily")?.toInt() ?: 0
            val weekly = snapshot.getLong("weekly")?.toInt() ?: 0
            val monthly = snapshot.getLong("monthly")?.toInt() ?: 0
            val referenceDate = java.time.LocalDate.parse(
                snapshot.getString("referenceDate") ?: return null
            )
            val updatedAt = snapshot.getLong("updatedAt") ?: 0L
            
            Log.d(TAG, "fetchRemoteReadingStats: got from server - daily=$daily, weekly=$weekly, monthly=$monthly, date=$referenceDate")
            
            SyncedReadingStats(
                daily = daily,
                weekly = weekly,
                monthly = monthly,
                referenceDate = referenceDate,
                updatedAt = updatedAt
            )
        } catch (e: Exception) {
            Log.e(TAG, "fetchRemoteReadingStats failed: ${e.message}", e)
            null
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
