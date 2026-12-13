package com.pokedaisy.app.cloud

import android.app.Activity
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/**
 * SIGN IN WITH GOOGLE: Android's own account picker (Credential Manager), one tap, no typing. Gives the Google ID token
 * that [CloudAuth.signInWithGoogle] trades for a cloud sign-in. Needs Google Play services and this build's certificate
 * registered with the project; where either is missing, the screen offers the QR code instead.
 */
object GoogleSignIn {
    sealed class Result {
        class Token(val idToken: String) : Result()
        object Cancelled : Result()
        /** No Google account picker here (no Play services, or a build the project doesn't know). */
        object Unavailable : Result()
    }

    /** Whether this build can try at all: it has the project's web client id. */
    fun possible(webClientId: String) = webClientId.isNotEmpty()

    suspend fun pick(activity: Activity, webClientId: String): Result {
        val option = GetGoogleIdOption.Builder()
            .setServerClientId(webClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
        return try {
            val r = CredentialManager.create(activity).getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
            val c = r.credential
            if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                Result.Token(GoogleIdTokenCredential.createFrom(c.data).idToken)
            } else {
                Log.e("pokedaisy/cloud", "google sign-in: got ${c.javaClass.simpleName} ${c.type}, not a Google ID token")
                Result.Unavailable
            }
        } catch (_: GetCredentialCancellationException) {
            Result.Cancelled
        } catch (e: GetCredentialException) {
            Log.e("pokedaisy/cloud", "google sign-in: ${e.type} ${e.errorMessage ?: ""}")
            Result.Unavailable
        }
    }
}
