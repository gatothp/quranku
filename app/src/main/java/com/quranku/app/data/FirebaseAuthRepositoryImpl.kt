package com.quranku.app.data

import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.quranku.app.domain.model.AuthUser
import com.quranku.app.domain.repository.AuthRepository
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Firebase Authentication + Google Sign-In implementation using the legacy
 * [GoogleSignIn] API (play-services-auth).
 *
 * The Credential Manager API (androidx.credentials) consistently threw
 * NoCredentialException on real devices despite correct OAuth configuration,
 * so the app falls back to the battle-tested GoogleSignInClient flow:
 *
 * 1. [getSignInIntent] — builds and returns the sign-in Intent.
 * 2. [handleSignInResult] — exchanges the result for a Firebase credential.
 *
 * The [webClientId] must be the OAuth 2.0 Web Client ID from Firebase console
 * (google-services.json → default_web_client_id).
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
     * Builds the Google Sign-In Intent.
     * Launch this with [ActivityResultContracts.StartActivityForResult];
     * pass the result data to [handleSignInResult].
     */
    override fun getSignInIntent(context: Context): Intent {
        // Log the runtime signing certificate SHA-1 so we can verify it matches a
        // registered Android OAuth client in Firebase/Google Cloud Console.
        if (com.quranku.app.BuildConfig.DEBUG) {
            try {
                @Suppress("DEPRECATION")
                val sigs = context.packageManager
                    .getPackageInfo(context.packageName,
                        android.content.pm.PackageManager.GET_SIGNATURES)
                    .signatures
                sigs?.forEach { sig ->
                    val md = java.security.MessageDigest.getInstance("SHA-1")
                    val bytes = md.digest(sig.toByteArray())
                    val hex = bytes.joinToString(":") { "%02X".format(it) }
                    android.util.Log.d("SignIn_SHA1", "Runtime SHA-1: $hex")
                }
            } catch (e: Exception) {
                android.util.Log.e("SignIn_SHA1", "Could not read signing cert", e)
            }
        }
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(webClientId)
            .requestEmail()
            .build()
        return GoogleSignIn.getClient(context, gso).signInIntent
    }

    /**
     * Completes sign-in by exchanging the Google ID token for a Firebase credential.
     * Call this with the Intent from the Activity result.
     */
    override suspend fun handleSignInResult(data: Intent?): AuthUser {
        val account = GoogleSignIn.getSignedInAccountFromIntent(data).await()
        val idToken = account.idToken
            ?: throw IllegalStateException("Google Sign-In succeeded but ID token is null")
        val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
        val authResult = auth.signInWithCredential(firebaseCredential).await()
        return authResult.user?.toAuthUser()
            ?: throw IllegalStateException("Firebase sign-in succeeded but user is null")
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
