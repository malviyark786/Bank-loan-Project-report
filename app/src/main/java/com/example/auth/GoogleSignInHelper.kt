package com.example.auth

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object GoogleSignInHelper {

    private const val TAG = "GoogleSignInHelper"
    const val BOOTSTRAP_ADMIN_EMAIL = "funinlife786@gmail.com"

    fun isBootstrapAdmin(user: FirebaseUser?): Boolean {
        if (user == null) return false
        return user.email?.equals(BOOTSTRAP_ADMIN_EMAIL, ignoreCase = true) == true &&
            user.isEmailVerified
    }

    /**
     * Interactive sign-in invoked when the user taps the "Continue with Google" button.
     * Uses GetSignInWithGoogleOption so the native Google account sheet always appears.
     */
    suspend fun signInInteractive(activityContext: Context): Result<FirebaseUser> {
        return try {
            val credentialManager = CredentialManager.create(activityContext)
            val webClientId = activityContext.getString(R.string.default_web_client_id)
            val option = GetSignInWithGoogleOption.Builder(webClientId)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()

            val response = credentialManager.getCredential(
                context = activityContext,
                request = request
            )
            authenticateWithGoogleCredential(response.credential)
        } catch (e: GetCredentialCancellationException) {
            Result.failure(Exception("Sign-in cancelled."))
        } catch (e: NoCredentialException) {
            Log.w(TAG, "No Google credentials found on device", e)
            Result.failure(Exception("No Google account found on this device. Please add a Google account in device settings."))
        } catch (e: GetCredentialException) {
            Log.e(TAG, "Credential Manager error during sign-in", e)
            Result.failure(Exception(e.localizedMessage ?: "Google Sign-In failed. Please try again."))
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error during Google Sign-In", e)
            Result.failure(Exception(e.localizedMessage ?: "Sign-in failed. Please try again."))
        }
    }

    /**
     * Silent auto sign-in for returning users using GetGoogleIdOption (separate from interactive flow).
     */
    suspend fun trySilentSignIn(activityContext: Context): FirebaseUser? {
        return try {
            val existing = FirebaseAuth.getInstance().currentUser
            if (existing != null) return existing

            val credentialManager = CredentialManager.create(activityContext)
            val webClientId = activityContext.getString(R.string.default_web_client_id)
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(true)
                .setServerClientId(webClientId)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val response = credentialManager.getCredential(
                context = activityContext,
                request = request
            )
            authenticateWithGoogleCredential(response.credential).getOrNull()
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun authenticateWithGoogleCredential(
        credential: androidx.credentials.Credential
    ): Result<FirebaseUser> {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            val authResult = FirebaseAuth.getInstance()
                .signInWithCredential(firebaseCred)
                .await()
            val user = authResult.user
                ?: return Result.failure(Exception("Authentication succeeded but user profile was missing."))
            return Result.success(user)
        }
        return Result.failure(Exception("Unsupported credential type returned."))
    }

    suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            try {
                FirebaseAuth.getInstance().signOut()
                CredentialManager.create(context)
                    .clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w(TAG, "Non-fatal error clearing credential state", e)
            }
        }
    }
}
