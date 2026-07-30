package com.quranku.app.data

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.quranku.app.domain.model.AuthUser
import com.quranku.app.domain.repository.AuthRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Firebase Authentication + Google Sign-In implementation of [AuthRepository].
 *
 * Uses [CredentialManager] (Android Credential Manager API) for Google Sign-In,
 * which provides the modern "one-tap" sign-in experience.
 *
 * The [webClientId] must match the OAuth 2.0 Web Client ID from the Firebase console
 * (found in google-services.json as `client/oauth_client/client_id` where
 * `client_type == 3`). Pass it in via [BuildConfig] or a string resource.
 */
class FirebaseAuthRepositoryImpl(
    private val webClientId: String,
) : AuthRepository {

    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    /** Emits the mapped [AuthUser] whenever Firebase auth state changes. */
    override val currentUser: Flow<AuthUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser?.toAuthUser())
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override fun getCurrentUserSync(): AuthUser? =
        auth.currentUser?.toAuthUser()

    /**
     * Signs in the user via Google using Credential Manager.
     *
     * 1. Requests a Google ID token credential using [CredentialManager].
     * 2. Exchanges the token for a Firebase credential.
     * 3. Signs in to Firebase and returns the mapped [AuthUser].
     */
    override suspend fun signIn(context: Context): AuthUser {
        val credentialManager = CredentialManager.create(context)

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)   // show all accounts, not just previously used
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(false)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val result = credentialManager.getCredential(context = context, request = request)
        val credential = result.credential

        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdToken, null)
            val authResult = auth.signInWithCredential(firebaseCredential).await()
            return authResult.user?.toAuthUser()
                ?: throw IllegalStateException("Sign-in succeeded but user is null")
        } else {
            throw IllegalStateException("Unexpected credential type: ${credential.type}")
        }
    }

    override suspend fun signOut() {
        auth.signOut()
    }

    // ── Mapping helper ────────────────────────────────────────────────────────

    private fun com.google.firebase.auth.FirebaseUser.toAuthUser() = AuthUser(
        uid         = uid,
        displayName = displayName,
        email       = email,
        photoUrl    = photoUrl?.toString(),
    )
}
