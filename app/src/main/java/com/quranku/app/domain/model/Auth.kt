package com.quranku.app.domain.model

/**
 * Represents a signed-in user.
 *
 * @param uid         Firebase user ID — stable across sign-ins.
 * @param displayName User's Google display name, or null if unavailable.
 * @param email       User's Google email, or null if unavailable.
 * @param photoUrl    Profile photo URL string, or null.
 */
data class AuthUser(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?,
)

/**
 * Sync status shown in the UI.
 */
enum class SyncStatus {
    /** User is not signed in — data is local-only. */
    NOT_SIGNED_IN,
    /** All local changes have been uploaded; listening for remote changes. */
    SYNCED,
    /** An upload or listener operation is in progress. */
    SYNCING,
    /** The device has no network connection. */
    OFFLINE,
    /** A sync error occurred; details in [SyncState.errorMessage]. */
    ERROR,
}

/**
 * Combined auth + sync state exposed by [SyncViewModel].
 */
data class SyncState(
    val user: AuthUser? = null,
    val status: SyncStatus = SyncStatus.NOT_SIGNED_IN,
    val errorMessage: String? = null,
) {
    val isSignedIn: Boolean get() = user != null
}
