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
        Log.d(TAG, "uploadReadingStats: START device=${stats.deviceId} for ${stats.referenceDate}: daily=${stats.daily}, weekly=${stats.weekly}, monthly=${stats.monthly}")
        try {
            // One document per device (keyed by deviceId) so devices never overwrite
            // each other. The reader's total is summed across all device documents.
            db.collection("users").document(uid)
                .collection("reading_stats").document(stats.deviceId)
                .set(mapOf(
                    "daily"         to stats.daily,
                    "weekly"        to stats.weekly,
                    "monthly"       to stats.monthly,
                    "referenceDate" to stats.referenceDate.toString(),
                    "updatedAt"     to stats.updatedAt,
                    "deviceId"      to stats.deviceId,
                )).await()
            Log.d(TAG, "uploadReadingStats: SUCCESS - device stats uploaded to Firestore")
            _syncStatus.value = SyncStatus.SYNCED
        } catch (e: Exception) {
            Log.e(TAG, "uploadReadingStats: FAILED — ${e.message}", e)
            _syncStatus.value = SyncStatus.ERROR
        }
    }

    /**
     * The pre-per-device schema stored a single shared aggregate here. New builds
     * ignore it (both in the listener and the one-time fetch) so it can't be
     * double-counted; totals are rebuilt from per-device documents.
     */
    private val LEGACY_STATS_DOC_ID = "current"

    /**
     * Parses a `reading_stats` document into a per-device contribution, or null if it's
     * the legacy shared doc / missing a deviceId / malformed.
     */
    private fun com.google.firebase.firestore.DocumentSnapshot.toSyncedReadingStats(): SyncedReadingStats? {
        if (id == LEGACY_STATS_DOC_ID) return null
        val deviceId = getString("deviceId")
        if (deviceId.isNullOrBlank()) return null
        return try {
            val referenceDate = java.time.LocalDate.parse(
                getString("referenceDate") ?: return null
            )
            SyncedReadingStats(
                daily = getLong("daily")?.toInt() ?: 0,
                weekly = getLong("weekly")?.toInt() ?: 0,
                monthly = getLong("monthly")?.toInt() ?: 0,
                referenceDate = referenceDate,
                updatedAt = getLong("updatedAt") ?: 0L,
                deviceId = deviceId,
            )
        } catch (e: Exception) {
            Log.e(TAG, "  failed to parse reading stats doc ${id}: ${e.message}")
            null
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
        onReadingStats:  suspend (List<SyncedReadingStats>) -> Unit,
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

        // Reading stats listener — whole collection, one doc per device
        val readingStatsListener = db.collection("users").document(uid)
            .collection("reading_stats")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "reading_stats listener error: ${error.message}", error)
                    _syncStatus.value = SyncStatus.ERROR
                    return@addSnapshotListener
                }
                val docs = snapshot?.documents ?: return@addSnapshotListener
                val statsList = docs.mapNotNull { it.toSyncedReadingStats() }
                Log.d(TAG, "reading_stats listener fired: ${docs.size} docs, ${statsList.size} device contributions")
                appScope.launch(Dispatchers.IO) {
                    onReadingStats(statsList)
                    _syncStatus.value = SyncStatus.SYNCED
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

    override suspend fun fetchRemoteReadingStats(uid: String): List<SyncedReadingStats> {
        val col = db.collection("users").document(uid).collection("reading_stats")
        // Prefer fresh server data, but fall back to the local cache if the server
        // round-trip fails (transient connectivity). Returning nothing on a failed
        // SERVER fetch would leave the device stuck on a stale value; the cache holds
        // whatever the live snapshot listener last delivered, which is far better.
        val snapshot = try {
            val s = col.get(com.google.firebase.firestore.Source.SERVER).await()
            consecutiveServerFailures = 0  // healthy connection
            s
        } catch (e: Exception) {
            consecutiveServerFailures++
            Log.w(TAG, "fetchRemoteReadingStats: server fetch failed #$consecutiveServerFailures (${e.message}); falling back to cache")
            // The Firestore gRPC stream can wedge (all server ops fail while plain
            // connectivity is fine, and it doesn't self-recover). After repeated
            // failures, force a network toggle to rebuild the connection and flush
            // any queued writes. The next poll then succeeds.
            if (consecutiveServerFailures >= 2) {
                recoverStuckConnection()
            }
            try {
                col.get().await()
            } catch (e2: Exception) {
                Log.e(TAG, "fetchRemoteReadingStats: cache fallback also failed: ${e2.message}", e2)
                return emptyList()
            }
        }
        val statsList = snapshot.documents.mapNotNull { it.toSyncedReadingStats() }
        Log.d(TAG, "fetchRemoteReadingStats: got ${statsList.size} device contributions")
        return statsList
    }

    /** Consecutive failed server fetches — used to detect a wedged connection. */
    private var consecutiveServerFailures = 0

    /** Timestamp of the last network-toggle recovery, to throttle it. */
    private var lastConnectionRecoveryAt = 0L

    /**
     * Forces Firestore to rebuild its backend connection by toggling the network
     * off and on. This clears a wedged gRPC stream (a known Firestore condition
     * where every server op fails even though plain internet works) and flushes any
     * writes queued in the offline cache. Throttled to at most once per 20s so the
     * 12s poll can't thrash it.
     */
    private suspend fun recoverStuckConnection() {
        val now = System.currentTimeMillis()
        if (now - lastConnectionRecoveryAt < 20_000) return
        lastConnectionRecoveryAt = now
        try {
            Log.w(TAG, "recoverStuckConnection: toggling Firestore network to rebuild connection")
            db.disableNetwork().await()
            db.enableNetwork().await()
            Log.d(TAG, "recoverStuckConnection: network re-enabled")
        } catch (e: Exception) {
            Log.e(TAG, "recoverStuckConnection: failed: ${e.message}", e)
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
