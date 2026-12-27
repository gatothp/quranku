package com.quranku.app.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.FavoriteEntry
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

    /** Per-device timestamp of the last reading-stats contribution we applied from
     *  Firestore. Lets us skip re-applying (and re-refreshing) unchanged contributions,
     *  which prevents a refresh↔upload↔listener echo loop. */
    private val lastRemoteStatsUpdatedAtByDevice = mutableMapOf<String, Long>()

    /** This device's own contribution as last uploaded, to skip duplicate uploads. */
    private var lastUploadedStats: com.quranku.app.domain.model.ReadingStats? = null
    
    /** Counter that increments whenever remote stats are applied - triggers UI refresh */
    private val _statsRefreshTrigger = MutableStateFlow(0)
    val statsRefreshTrigger: StateFlow<Int> = _statsRefreshTrigger.asStateFlow()

    /** Tracks the updatedAt of the last page we received from Firestore,
     *  so we don't re-upload a page we just received (avoid echo loop). */
    private var lastRemotePageUpdatedAt: Long = 0L

    /** True once we've done an initial pull on this sign-in session.
     *  Prevents re-pulling the same data multiple times. */
    private var hasInitialPulled = false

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

    /** Returns the Google Sign-In Intent to be launched by the UI. */
    fun getSignInIntent(context: Context): android.content.Intent =
        authRepository.getSignInIntent(context)

    /** Called by the UI with the Activity result to complete sign-in. */
    fun handleSignInResult(data: android.content.Intent?) {
        viewModelScope.launch {
            _syncState.update { it.copy(status = SyncStatus.SYNCING) }
            try {
                authRepository.handleSignInResult(data)
                // Auth state listener above handles the rest
            } catch (e: Exception) {
                val detail = "${e.javaClass.simpleName}: ${e.message}"
                android.util.Log.e("SyncViewModel", "signIn failed", e)
                _syncState.update {
                    it.copy(
                        status = SyncStatus.ERROR,
                        errorMessage = detail,
                    )
                }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            syncRepository.stopListening()
            authRepository.signOut()
            hasInitialPulled = false  // Reset for next sign-in
        }
    }

    /**
     * Performs a one-time pull of all remote data from Firestore to initialize
     * local state on sign-in or app resume. This ensures the device has the latest
     * remote state before listeners start.
     * 
     * Internally calls [applyRemoteBookmarks], [applyRemoteFavorites], 
     * [applyRemoteReadingStats], and [applyRemoteLastPage].
     * 
     * Guards: Only runs once per sign-in session to prevent redundant fetches.
     */
    suspend fun performInitialPull(uid: String) {
        if (hasInitialPulled) {
            Log.d(TAG, "performInitialPull: already done this session")
            return
        }
        Log.d(TAG, "performInitialPull: START for uid=$uid")
        try {
            // Fetch all remote data from Firestore via the sync repository's internal queries
            val bookmarks = syncRepository.fetchRemoteBookmarks(uid)
            val favorites = syncRepository.fetchRemoteFavorites(uid)
            val stats = syncRepository.fetchRemoteReadingStats(uid)
            val lastPage = syncRepository.fetchRemoteLastPage(uid)

            // Apply all remote data locally
            applyingRemoteData = true
            try {
                applyRemoteBookmarks(bookmarks)
                applyRemoteFavorites(favorites)
                applyRemoteReadingStats(stats)
                if (lastPage != null) {
                    applyRemoteLastPage(lastPage.first, lastPage.second)
                }
            } finally {
                kotlinx.coroutines.delay(300)
                applyingRemoteData = false
            }
            
            hasInitialPulled = true
            Log.d(TAG, "performInitialPull: DONE")
        } catch (e: Exception) {
            Log.e(TAG, "performInitialPull: FAILED — ${e.message}", e)
            // Don't mark as pulled on failure — retry on next resume
        }
    }

    // ── Sync triggers called after local mutations ────────────────────────────

    /**
     * Uploads current local bookmarks to Firestore.
     * Uses Flow.first() to reliably collect one snapshot — no fragile delay hack.
     * Skips if currently applying remote data to avoid echo loop.
     */
    fun triggerBookmarkSync() {
        if (applyingRemoteData) {
            Log.d(TAG, "triggerBookmarkSync: skipped — currently applying remote data")
            return
        }
        val uid = _syncState.value.user?.uid ?: return
        viewModelScope.launch {
            Log.d(TAG, "triggerBookmarkSync: uploading local bookmarks")
            val bookmarks = bookmarkRepository.list().first()
            syncRepository.uploadBookmarks(uid, bookmarks)
            bookmarksUploadedOnce = true
        }
    }

    /**
     * Uploads current local favorites to Firestore.
     * Skips if currently applying remote data to avoid echo loop.
     */
    fun triggerFavoriteSync() {
        if (applyingRemoteData) {
            Log.d(TAG, "triggerFavoriteSync: skipped — currently applying remote data")
            return
        }
        val uid = _syncState.value.user?.uid ?: return
        viewModelScope.launch {
            Log.d(TAG, "triggerFavoriteSync: uploading local favorites")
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
     * Uploads current reading statistics (daily/weekly/monthly totals) to Firestore.
     * Called after a new reading event is recorded (Tilawah bookmark moves forward).
     * 
     * Guards:
     * 1. Skips if currently applying remote data (prevent echo loop)
     * 2. Skips if stats haven't changed since last upload (prevent duplicates)
     */
    fun triggerReadingStatsSync() {
        if (applyingRemoteData) {
            Log.d(TAG, "triggerReadingStatsSync: skipped — currently applying remote data")
            return
        }
        // Guard: never upload before the initial pull has completed. On a fresh
        // device, local stats start at 0; uploading that 0 (with a newer timestamp)
        // to the shared reading_stats/current doc would clobber another device's
        // real progress. We must pull remote stats first, then only upload genuine
        // local changes made after the pull.
        if (!hasInitialPulled) {
            Log.d(TAG, "triggerReadingStatsSync: skipped — initial pull not complete yet")
            return
        }
        val uid = _syncState.value.user?.uid ?: run {
            Log.d(TAG, "triggerReadingStatsSync: skipped — not signed in")
            return
        }
        viewModelScope.launch {
            val now = java.time.LocalDate.now()
            // Upload ONLY this device's own contribution (from local events), never the
            // combined total — otherwise the sum across devices would double-count.
            val ownStats = readingStatsRepository.ownStatsFor(now)

            // Guard: Skip if our own contribution hasn't changed since last upload.
            if (lastUploadedStats != null &&
                ownStats.daily == lastUploadedStats!!.daily &&
                ownStats.weekly == lastUploadedStats!!.weekly &&
                ownStats.monthly == lastUploadedStats!!.monthly) {
                Log.d(TAG, "triggerReadingStatsSync: skipped — own contribution unchanged since last upload")
                return@launch
            }

            val deviceId = settingsRepository.getOrCreateDeviceId()
            val syncedStats = com.quranku.app.domain.model.SyncedReadingStats(
                daily = ownStats.daily,
                weekly = ownStats.weekly,
                monthly = ownStats.monthly,
                referenceDate = now,
                updatedAt = System.currentTimeMillis(),
                deviceId = deviceId
            )

            Log.d(TAG, "triggerReadingStatsSync: uploading own contribution for $now: daily=${ownStats.daily}, weekly=${ownStats.weekly}, monthly=${ownStats.monthly}")
            syncRepository.uploadReadingStats(uid, syncedStats)

            // Remember what we uploaded to prevent duplicates
            lastUploadedStats = ownStats
        }
    }

    fun clearError() {
        _syncState.update { it.copy(errorMessage = null) }
    }

    /** True while remote data is being applied — callers should skip outbound sync. */
    fun isApplyingRemoteData(): Boolean = applyingRemoteData

    /**
     * Public method to trigger a refresh pull when app resumes.
     * If signed in, performs a pull (even if we've already done one this session)
     * to catch up with changes from other devices while offline.
     * 
     * This is different from [performInitialPull] which only runs once per session;
     * this method always runs to ensure we're up-to-date on app resume.
     */
    fun pullDataOnResume() {
        val uid = _syncState.value.user?.uid ?: return
        viewModelScope.launch {
            Log.d(TAG, "pullDataOnResume: triggered for uid=$uid")
            try {
                val bookmarks = syncRepository.fetchRemoteBookmarks(uid)
                val favorites = syncRepository.fetchRemoteFavorites(uid)
                val stats = syncRepository.fetchRemoteReadingStats(uid)
                val lastPage = syncRepository.fetchRemoteLastPage(uid)

                applyingRemoteData = true
                try {
                    applyRemoteBookmarks(bookmarks)
                    applyRemoteFavorites(favorites)
                    applyRemoteReadingStats(stats)
                    if (lastPage != null) {
                        applyRemoteLastPage(lastPage.first, lastPage.second)
                    }
                } finally {
                    kotlinx.coroutines.delay(300)
                    applyingRemoteData = false
                }
                // A successful resume-pull also counts as having caught up with
                // remote state, so allow outbound stats uploads from here on even
                // if the one-time initial pull had previously failed.
                hasInitialPulled = true
                Log.d(TAG, "pullDataOnResume: complete")
            } catch (e: Exception) {
                Log.e(TAG, "pullDataOnResume: FAILED — ${e.message}", e)
            }
        }
    }

    /**
     * Lightweight periodic refresh of ONLY the reading-stats contributions.
     *
     * Cross-device real-time delivery via the Firestore listener is unreliable on
     * devices with aggressive OEM battery management (MIUI, Transsion, etc.), which
     * freeze background processes and tear down listeners. And when two devices are
     * both kept awake, the one you switch away from never gets an ON_RESUME to trigger
     * a pull. Polling the reading-stats collection on a short interval while the app is
     * in the foreground guarantees the displayed total converges regardless.
     *
     * This intentionally does NOT re-mirror bookmarks/favorites (heavier and already
     * covered by their listeners + resume-pull); it only refreshes reading stats.
     */
    fun refreshReadingStatsFromRemote() {
        if (applyingRemoteData) return
        val uid = _syncState.value.user?.uid ?: return
        viewModelScope.launch {
            try {
                val stats = syncRepository.fetchRemoteReadingStats(uid)
                applyRemoteReadingStats(stats)
            } catch (e: Exception) {
                Log.e(TAG, "refreshReadingStatsFromRemote: FAILED — ${e.message}", e)
            }
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private fun startSync(uid: String) {
        // Perform one-time initial pull first, then upload, then start listeners
        viewModelScope.launch {
            // Step 1: Pull remote data to catch up with other devices
            performInitialPull(uid)

            // Step 2: Upload local state to ensure this device's data is on Firestore
            val bookmarks = bookmarkRepository.list().first()
            syncRepository.uploadBookmarks(uid, bookmarks)
            bookmarksUploadedOnce = true

            val favorites = favoritesRepository.list().first()
            syncRepository.uploadFavorites(uid, favorites)
            favoritesUploadedOnce = true

            val page = settingsRepository.lastPage.first()
            syncRepository.uploadLastPage(uid, page)

            // Publish THIS device's own reading-stats contribution now that the pull
            // has completed. This is conflict-free (it only writes our own per-device
            // document) and ensures offline reading done before sign-in is uploaded
            // even when no remote change arrives to re-trigger the stats effect.
            triggerReadingStatsSync()

            // Only start listeners AFTER pull + uploads are done
            syncRepository.startListening(
                uid             = uid,
                onBookmarks     = { remoteBookmarks -> applyRemoteBookmarks(remoteBookmarks) },
                onFavorites     = { remoteFavorites -> applyRemoteFavorites(remoteFavorites) },
                onLastPage      = { pg, updatedAt   -> applyRemoteLastPage(pg, updatedAt) },
                onReadingStats  = { remoteStats     -> applyRemoteReadingStats(remoteStats) },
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
     * Caches every OTHER device's reading-stats contribution locally so the reader's
     * displayed total (computed in the repository) is the sum across all devices.
     *
     * Per-device merge is conflict-free: each device only ever writes its own document,
     * and we never overwrite our own contribution (that comes from local events, so
     * contributions carrying our own deviceId are skipped).
     *
     * A per-device updatedAt guard skips contributions we've already applied, which
     * avoids a refresh→upload→listener echo loop (our own upload re-fires the collection
     * listener, but other devices' timestamps are unchanged so nothing is re-applied).
     */
    private suspend fun applyRemoteReadingStats(remoteStatsList: List<com.quranku.app.domain.model.SyncedReadingStats>) {
        if (remoteStatsList.isEmpty()) {
            Log.d(TAG, "applyRemoteReadingStats: no remote contributions")
            return
        }
        val myDeviceId = settingsRepository.getOrCreateDeviceId()
        Log.d(TAG, "applyRemoteReadingStats: received ${remoteStatsList.size} contribution(s)")

        applyingRemoteData = true
        var changed = false
        try {
            for (remote in remoteStatsList) {
                if (remote.deviceId == myDeviceId) continue  // our own contribution
                val lastSeen = lastRemoteStatsUpdatedAtByDevice[remote.deviceId] ?: Long.MIN_VALUE
                if (remote.updatedAt <= lastSeen) continue   // already applied — skip

                readingStatsRepository.applyRemoteDeviceStats(remote)
                lastRemoteStatsUpdatedAtByDevice[remote.deviceId] = remote.updatedAt
                changed = true
                Log.d(TAG, "  applied device=${remote.deviceId} for ${remote.referenceDate}: daily=${remote.daily}, weekly=${remote.weekly}, monthly=${remote.monthly}")
            }
        } finally {
            kotlinx.coroutines.delay(300)
            applyingRemoteData = false
            if (changed) {
                // Refresh the displayed total after merging remote contributions.
                viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    _statsRefreshTrigger.value = _statsRefreshTrigger.value + 1
                }
            }
        }
        Log.d(TAG, "applyRemoteReadingStats: DONE (changed=$changed)")
    }

    /**
     * Applies the full remote bookmark list into local Room.
     * - Tilawah: updated if remote is newer (timestamp comparison).
     * - User bookmarks: mirrored exactly — adds missing, deletes removed.
     * 
     * This method is wrapped in applyingRemoteData flag to suppress outbound
     * sync triggers while merging remote changes.
     */
    private suspend fun applyRemoteBookmarks(remoteBookmarks: List<BookmarkEntry>) {
        applyingRemoteData = true
        try {
            Log.d(TAG, "applyRemoteBookmarks: START — received ${remoteBookmarks.size} remote bookmarks")

            // ── Tilawah ───────────────────────────────────────────────────────────
            val remoteTilawah = remoteBookmarks.firstOrNull { it.type == BookmarkType.TILAWAH }
            if (remoteTilawah != null) {
                val local = bookmarkRepository.getTilawah()
                val remoteTime = remoteTilawah.createdAt ?: 0L
                val localTime  = local?.createdAt ?: 0L
                Log.d(TAG, "  Tilawah: name='${remoteTilawah.name}' page=${remoteTilawah.page} remoteTime=$remoteTime localTime=$localTime")
                if (remoteTime > localTime) {
                    Log.d(TAG, "    → updating Tilawah (remote is newer)")
                    bookmarkRepository.updateTilawahPositionOnly(remoteTilawah.page, remoteTilawah.name)
                }
            }

            // ── User bookmarks ────────────────────────────────────────────────────
            val remoteUserBookmarks = remoteBookmarks.filter { it.type == BookmarkType.USER }
            val localUserBookmarks  = bookmarkRepository.list().first()
                .filter { it.type == BookmarkType.USER }

            Log.d(TAG, "  User bookmarks: ${localUserBookmarks.size} local, ${remoteUserBookmarks.size} remote")
            Log.d(TAG, "    Local:  ${localUserBookmarks.map { "'${it.name}' page=${it.page} id=${it.id}" }}")
            Log.d(TAG, "    Remote: ${remoteUserBookmarks.map { "'${it.name}' page=${it.page}" }}")

            // Add remote entries not present locally (matched by name)
            remoteUserBookmarks.forEach { remote ->
                val localMatch = localUserBookmarks.firstOrNull { it.name == remote.name }
                if (localMatch == null) {
                    // New bookmark on remote — add it locally
                    Log.d(TAG, "    → adding missing remote bookmark: '${remote.name}' page=${remote.page}")
                    bookmarkRepository.addUserBookmark(remote.page, remote.name)
                } else if (localMatch.page != remote.page) {
                    // Same bookmark, page moved on remote — update local page
                    Log.d(TAG, "    → updating page of '${remote.name}': ${localMatch.page} → ${remote.page}")
                    bookmarkRepository.updateUserBookmarkPage(localMatch.id, remote.page)
                }
            }

            // Delete local user bookmarks no longer in remote (matched by name)
            Log.d(TAG, "  Checking deletions: ${localUserBookmarks.size} local bookmarks")
            localUserBookmarks.forEach { local ->
                val stillExists = remoteUserBookmarks.any { it.name == local.name }
                Log.d(TAG, "    local '${local.name}' (id=${local.id}): stillExists=$stillExists")
                if (!stillExists) {
                    Log.d(TAG, "      → DELETING local bookmark '${local.name}' (id=${local.id}) — no longer in remote")
                    bookmarkRepository.deleteUserBookmark(local.id)
                }
            }
            Log.d(TAG, "applyRemoteBookmarks: DONE")
        } finally {
            // Add a small delay to ensure all database writes are committed
            // before we release the flag and allow outbound syncs again
            kotlinx.coroutines.delay(300)
            applyingRemoteData = false
        }
    }

    /**
     * Applies the full remote favorites list into local Room.
     * - Adds remote entries not present locally (matched by surat+ayat).
     * - Deletes local entries no longer present in the remote list.
     * This makes the local list an exact mirror of Firestore.
     * 
     * Sets applyingRemoteData flag to suppress outbound sync during merge.
     */
    private suspend fun applyRemoteFavorites(remoteFavorites: List<FavoriteEntry>) {
        applyingRemoteData = true
        try {
            Log.d(TAG, "applyRemoteFavorites: START — received ${remoteFavorites.size} remote favorites")
            val localFavorites = favoritesRepository.list().first()
            Log.d(TAG, "  Local: ${localFavorites.size} favorites")
            Log.d(TAG, "  Remote: ${remoteFavorites.size} favorites")

            // Add missing, or rename existing if the name differs (matched by surat+ayat)
            for (remote in remoteFavorites) {
                val localMatch = localFavorites.firstOrNull { it.surat == remote.surat && it.ayat == remote.ayat }
                if (localMatch == null) {
                    Log.d(TAG, "    → adding missing remote favorite: ${remote.surat}:${remote.ayat} (${remote.name})")
                    favoritesRepository.add(remote.surat, remote.ayat, remote.name)
                } else if (localMatch.name != remote.name) {
                    Log.d(TAG, "    → renaming favorite ${remote.surat}:${remote.ayat}: '${localMatch.name}' → '${remote.name}'")
                    favoritesRepository.rename(localMatch.id, remote.name)
                }
            }

            // Delete local entries no longer in remote
            Log.d(TAG, "  Checking deletions: ${localFavorites.size} local favorites")
            for (local in localFavorites) {
                val stillExists = remoteFavorites.any { it.surat == local.surat && it.ayat == local.ayat }
                Log.d(TAG, "    local ${local.surat}:${local.ayat} (${local.name}): stillExists=$stillExists")
                if (!stillExists) {
                    Log.d(TAG, "      → DELETING local favorite ${local.surat}:${local.ayat} (id=${local.id}) — no longer in remote")
                    favoritesRepository.delete(local.id)
                }
            }
            Log.d(TAG, "applyRemoteFavorites: DONE")
        } finally {
            // Add a small delay to ensure all database writes are committed
            // before we release the flag and allow outbound syncs again
            kotlinx.coroutines.delay(300)
            applyingRemoteData = false
        }
    }
}

