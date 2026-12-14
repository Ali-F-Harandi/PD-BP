package com.pokedaisy.app.cloud

import android.content.Context

// CLOUD SYNC's Android-only pieces (Keystore, Credential Manager, ConnectivityManager): the preview never signs in
// for real; its cloud is FakeCloud (Cloud.usePreview).

class CloudTokenStore(@Suppress("UNUSED_PARAMETER") context: Context) : CloudSessionStore by MemorySessionStore()

object GoogleSignIn {
    sealed class Result {
        class Token(val idToken: String) : Result()
        object Cancelled : Result()
        object Unavailable : Result()
    }
    /** The preview shows the Google button (as a build with the project's keys does). */
    fun possible(@Suppress("UNUSED_PARAMETER") webClientId: String) = true
    suspend fun pick(@Suppress("UNUSED_PARAMETER") activity: androidx.activity.ComponentActivity, @Suppress("UNUSED_PARAMETER") webClientId: String): Result = Result.Cancelled
}

object CloudNet {
    enum class Kind { NONE, METERED, UNMETERED }
    fun kind(@Suppress("UNUSED_PARAMETER") context: Context) = Kind.UNMETERED
}

object CloudFiles {
    fun toDownloads(@Suppress("UNUSED_PARAMETER") context: Context, name: String, @Suppress("UNUSED_PARAMETER") bytes: ByteArray): String? = name
}

/** The preview stands in for the release app (its cloud is FakeCloud anyway). */
object CloudSigner {
    fun of(@Suppress("UNUSED_PARAMETER") context: Context) =
        CloudOrigin.Signer("com.pokedaisy.app", CloudOrigin.OFFICIAL_CERTS.take(1), emptyList())
}
