package com.quranku.app.domain.repository

import android.content.Context
import com.quranku.app.domain.model.AuthUser
import kotlinx.coroutines.flow.Flow

/**
 * Handles Google Sign-In via Firebase Authentication.
 *
 * Login is optional. The app works fully offline without signing in.
 * Sync features require a signed-in user.
 */
interface AuthRepository {

    /** Hot flow of the currently signed-in user, or null when signed out. */
    val currentUser: Flow<AuthUser?>

    /** Returns the current user synchronously (for non-reactive reads). */
    fun getCurrentUserSync(): AuthUser?

    /**
     * Launches Google Sign-In using Credential Manager.
     *
     * @param context Activity context required by Credential Manager.
     * @return The signed-in [AuthUser] on success.
     * @throws Exception with a human-readable message on failure.
     */
    suspend fun signIn(context: Context): AuthUser

    /** Signs out the current user. */
    suspend fun signOut()
}
