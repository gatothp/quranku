package com.quranku.app.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.domain.model.ReadingEvent
import com.quranku.app.domain.model.SyncState
import com.quranku.app.domain.model.SyncStatus
import com.quranku.app.domain.repository.AuthRepository
import com.quranku.app.domain.repository.BookmarkRepository
import com.quranku.app.domain.repository.FavoritesRepository
import com.quranku.app.domain.repository.ReadingStatsRepository
import com.quranku.app.domain.repository.SettingsRepository
import com.quranku.app.domain.repository.SyncRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "SyncViewModel"

/**
 * Manages authentication state and data sync between Room and Firestore.
 */
class SyncViewModel(
    private val authRepository: AuthRepository,
    private val syncRepository: SyncRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val favoritesRepository: FavoritesRepository,
    private val settingsRepository: SettingsRepository,
    private val readingStatsRepository: ReadingStatsRepository,
) : ViewModel() {

    /** True while we are applying remote data — suppresses outbound sync triggers. */
    @Volatile private var applyingRemoteData = false

    /** True once favorites have been uploaded at least once this session. */
    private var favoritesUploadedOnce = false

    /** True once bookmarks have been uploaded at least once this session. */
    private var bookmarksUploadedOnce = false

    /** Tracks the updatedAt of the last page we received from Firestore,
     *  so we don't re-upload a page we just received (avoid echo loop). */
    private var lastRemotePageUpdatedAt: Long = 0L

    private val _syncState = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    init {
        // Observe Firebase auth state changes
        authRepository.currentUser
            .onEach { user ->
                _syncState.update { it.copy(user = user) }
                if (user != null) {
                    startSync(user.uid)
                } else {
                    syncRepository.stopListening()
                    _syncState.update { it.copy(status = SyncStatus.NOT_SIGNED_IN) }
                }
            }
            .launchIn(viewModelScope)

        // Observe sync status from Firestore layer
        syncRepository.syncStatus
            .onEach { status ->
                _syncState.update {
                    it.copy(
                        status = status,
                        errorMessage = if (status == SyncStatus.ERROR) "Sync failed" else null,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    // ── Auth actions ──────────────────────────────────────────────────────────

    fun signIn(context: Context) {
        viewModelScope.launch {
            _syncState.update { it.copy(status = SyncStatus.SYNCING) }
            try {
                authRepository.signIn(context)
                // Auth state listener above handles the rest
            } catch (e: Exception) {
                _syncState.update {
                    it.copy(
                        status = SyncStatus.ERROR,
                        errorMessage = e.message ?: "Sign-in failed",
                    )
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            syncRepository.stopListening()
            authRepository.signOut()
        }
    }

    // ── Sync triggers called after local mutations ────────────────────────────

    /**
     * Uploads current local bookmarks to Firestore.
     * Uses Flow.first() to reliably collect one snapshot — no fragile delay hack.
     */
    fun triggerBookmarkSync() {
        val uid = _syncState.value.user?.uid ?: return
        viewModelScope.launch {
            val bookmarks = bookmarkRepository.list().first()
            syncRepository.uploadBookmarks(uid, bookmarks)
            bookmarksUploadedOnce = true
        }
    }

    /**
     * Uploads current local favorites to Firestore.
     */
    fun triggerFavoriteSync() {
        val uid = _syncState.value.user?.uid ?: return
        viewModelScope.launch {
            val favorites = favoritesRepository.list().first()
            syncRepository.uploadFavorites(uid, favorites)
            favoritesUploadedOnce = true
        }
    }

    /**
     * Uploads the current reader page to Firestore.
     * Called whenever the reader page changes.
     */
    fun triggerLastPageSync(page: Int) {
        val uid = _syncState.value.user?.uid ?: return
        viewModelScope.launch {
            syncRepository.uploadLastPage(uid, page)
        }
    }

    /**
     * Uploads all local reading events to Firestore.
     * Called after a new reading event is recorded.
     */
    fun triggerReadingEventsSync() {
        val uid = _syncState.value.user?.uid ?: run {
            Log.d(TAG, "triggerReadingEventsSync: skipped — not signed in")
            return
        }
        viewModelScope.launch {
            val events = readingStatsRepository.allEvents()
            Log.d(TAG, "triggerReadingEventsSync: uploading ${events.size} events — $events")
            syncRepository.uploadReadingEvents(uid, events)
        }
    }

    fun clearError() {
        _syncState.update { it.copy(errorMessage = null) }
    }

    /** True while remote data is being applied — callers should skip outbound sync. */
    fun isApplyingRemoteData(): Boolean = applyingRemoteData

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun startSync(uid: String) {
        // Upload local state FIRST, then start listeners.
        // This ensures Firestore has the authoritative local state before
        // any incoming snapshot can overwrite it.
        viewModelScope.launch {
            val bookmarks = bookmarkRepository.list().first()
            syncRepository.uploadBookmarks(uid, bookmarks)
            bookmarksUploadedOnce = true

            val favorites = favoritesRepository.list().first()
            syncRepository.uploadFavorites(uid, favorites)
            favoritesUploadedOnce = true

            val events = readingStatsRepository.allEvents()
            syncRepository.uploadReadingEvents(uid, events)

            val page = settingsRepository.lastPage.first()
            syncRepository.uploadLastPage(uid, page)

            // Only start listeners AFTER uploads are done
            syncRepository.startListening(
                uid             = uid,
                onBookmarks     = { remoteBookmarks -> applyRemoteBookmarks(remoteBookmarks) },
                onFavorites     = { remoteFavorites -> applyRemoteFavorites(remoteFavorites) },
                onLastPage      = { pg, updatedAt   -> applyRemoteLastPage(pg, updatedAt) },
                onReadingEvents = { remoteEvents    -> applyRemoteReadingEvents(remoteEvents) },
            )
        }
    }

    /**
     * Applies remote last-read page to local DataStore.
     * Only applies if the remote updatedAt is strictly newer than the last
     * remote update we processed — prevents echo loop.
     */
    private suspend fun applyRemoteLastPage(page: Int, updatedAt: Long) {
        if (updatedAt <= lastRemotePageUpdatedAt) return
        lastRemotePageUpdatedAt = updatedAt
        val localPage = settingsRepository.lastPage.first()
        if (page != localPage) {
            settingsRepository.setLastPage(page)
        }
    }

    /**
     * Merges remote reading events into local Room.
     * Uses date as the deduplication key — only inserts the delta between
     * remote total and local total per date, so events are never double-counted.
     */
    private suspend fun applyRemoteReadingEvents(remoteEvents: List<ReadingEvent>) {
        Log.d(TAG, "applyRemoteReadingEvents: received ${remoteEvents.size} remote date-totals")
        if (remoteEvents.isEmpty()) return

        val localEvents = readingStatsRepository.allEvents()
        // Sum all local events per date
        val localByDate = localEvents.groupBy { it.date }
            .mapValues { (_, e) -> e.sumOf { it.pagesRead } }

        // remoteEvents already holds one entry per date (the authoritative total)
        var insertedAny = false
        for (remote in remoteEvents) {
            val localTotal = localByDate[remote.date] ?: 0
            val delta = remote.pagesRead - localTotal
            Log.d(TAG, "  date=${remote.date} remote=${remote.pagesRead} local=$localTotal delta=$delta")
            if (delta > 0) {
                Log.d(TAG, "  → inserting delta $delta for ${remote.date}")
                applyingRemoteData = true
                readingStatsRepository.recordReadingEvent(delta, remote.date)
                insertedAny = true
            }
            // If delta <= 0: local is already equal or ahead — do nothing.
            // (Local can be ahead when this device uploaded first and the listener
            //  fires for its own write — delta=0 so nothing happens.)
        }
        if (insertedAny) {
            kotlinx.coroutines.delay(300)
            applyingRemoteData = false
        }
    }

    /**
     * Applies the full remote bookmark list into local Room.
     * - Tilawah: updated if remote is newer (timestamp comparison).
     * - User bookmarks: mirrored exactly — adds missing, deletes removed.
     */
    private suspend fun applyRemoteBookmarks(remoteBookmarks: List<BookmarkEntry>) {
        // ── Tilawah ───────────────────────────────────────────────────────────
        val remoteTilawah = remoteBookmarks.firstOrNull { it.type == BookmarkType.TILAWAH }
        if (remoteTilawah != null) {
            val local = bookmarkRepository.getTilawah()
            val remoteTime = remoteTilawah.createdAt ?: 0L
            val localTime  = local?.createdAt ?: 0L
            if (remoteTime > localTime) {
                bookmarkRepository.setTilawah(remoteTilawah.page, remoteTilawah.name)
            }
        }

        // ── User bookmarks ────────────────────────────────────────────────────
        val remoteUserBookmarks = remoteBookmarks.filter { it.type == BookmarkType.USER }
        val localUserBookmarks  = bookmarkRepository.list().first()
            .filter { it.type == BookmarkType.USER }

        // Add remote entries not present locally (matched by name)
        remoteUserBookmarks.forEach { remote ->
            val localMatch = localUserBookmarks.firstOrNull { it.name == remote.name }
            if (localMatch == null) {
                // New bookmark on remote — add it locally
                bookmarkRepository.addUserBookmark(remote.page, remote.name)
            } else if (localMatch.page != remote.page) {
                // Same bookmark, page moved on remote — update local page
                bookmarkRepository.updateUserBookmarkPage(localMatch.id, remote.page)
            }
        }

        // Delete local user bookmarks no longer in remote (matched by name)
        localUserBookmarks.forEach { local ->
            val stillExists = remoteUserBookmarks.any { it.name == local.name }
            if (!stillExists) {
                bookmarkRepository.deleteUserBookmark(local.id)
            }
        }
    }

    /**
     * Applies the full remote favorites list into local Room.
     * - Adds remote entries not present locally (matched by surat+ayat).
     * - Deletes local entries no longer present in the remote list.
     * This makes the local list an exact mirror of Firestore.
     */
    private suspend fun applyRemoteFavorites(remoteFavorites: List<FavoriteEntry>) {
        val localFavorites = favoritesRepository.list().first()

        // Add remote entries missing locally
        for (remote in remoteFavorites) {
            val exists = localFavorites.any { it.surat == remote.surat && it.ayat == remote.ayat }
            if (!exists) {
                favoritesRepository.add(remote.surat, remote.ayat, remote.name)
            }
        }

        // Delete local entries no longer in remote
        for (local in localFavorites) {
            val stillExists = remoteFavorites.any { it.surat == local.surat && it.ayat == local.ayat }
            if (!stillExists) {
                favoritesRepository.delete(local.id)
            }
        }
    }
}
