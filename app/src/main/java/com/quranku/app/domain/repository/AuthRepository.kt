package com.quranku.app.domain.repository

import android.content.Context
import android.content.Intent
import com.quranku.app.domain.model.AuthUser
import kotlinx.coroutines.flow.Flow

/**
 * Handles Google Sign-In via Firebase Authentication.
 *
 * Login is optional. The app works fully offline without signing in.
 * Sync features require a signed-in user.
 *
 * Sign-in uses the legacy GoogleSignInClient flow (two steps):
 * 1. [getSignInIntent] — returns an Intent the UI launches with ActivityResultLauncher.
 * 2. [handleSignInResult] — called with the result Intent to complete authentication.
 */
interface AuthRepository {

    /** Hot flow of the currently signed-in user, or null when signed out. */
    val currentUser: Flow<AuthUser?>

    /** Returns the current user synchronously (for non-reactive reads). */
    fun getCurrentUserSync(): AuthUser?

    /**
     * Returns the Google Sign-In Intent to be launched by the UI.
     * Launch it with [ActivityResultContracts.StartActivityForResult].
     */
    fun getSignInIntent(context: Context): Intent

    /**
     * Completes sign-in using the result Intent from the launched Activity.
     * @return The signed-in [AuthUser] on success.
     * @throws Exception with a human-readable message on failure.
     */
    suspend fun handleSignInResult(data: Intent?): AuthUser

    /** Signs out the current user. */
    suspend fun signOut()
}
