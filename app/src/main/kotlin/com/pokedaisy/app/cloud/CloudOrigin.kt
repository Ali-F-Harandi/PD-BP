package com.pokedaisy.app.cloud

/**
 * Which builds may use CLOUD SYNC: PokeDaisy's own, never a fork's. The repo is public and the project's Web API key
 * ships in every APK, so a fork could build the cloud in with the keys copied out of ours. Two locks against that:
 *
 * - The app: [allowed] turns the cloud off (no screens, no request) unless this APK's package is one of ours and every
 *   key it's signed with is the release key or the owner's debug key ([OFFICIAL_CERTS], SHA-256 of the certificate).
 *   A fork has its own signing key, so its build has no cloud even with the keys in.
 * - Google: every request carries [headers] (the package and the signing certificate's SHA-1), the way Google's own
 *   Android libraries do, so the API key can be restricted to these apps in the Cloud console. The Google sign-in's
 *   Android OAuth clients are bound to the same package + certificate already.
 *
 * Neither is proof against someone patching their own copy: the server's invite list is the real gate (CLAUDE.md's
 * "Cloud sync"). This keeps honest forks, and the copies people pass around, off the project's backend and quota.
 */
object CloudOrigin {
    /** The release app and the dev build that installs beside it (`make install-dev`). */
    val OFFICIAL_PACKAGES = setOf("com.pokedaisy.app", "com.pokedaisy.app.dev")

    /** SHA-256 of the signing certificates, upper-case hex without colons. */
    val OFFICIAL_CERTS = setOf(
        // The release key (scripts/ci/android_release.sh's RELEASE_CERT_SHA256): every published APK.
        "6A37679EAF61E505840DA9B6D74895D28831DED17FE0D5A782B4A6A26EB556FD",
        // The owner's debug key: debug, dev and benchmark builds from their Mac.
        "B869296BA6C9572E79B88A705033F99E1B605D5537E60A14EA57F9608D1F91C8",
    )

    /** How this APK is signed: its package and the SHA-256 / SHA-1 of each signing certificate (upper-case hex). */
    class Signer(val packageName: String, val sha256: List<String>, val sha1: List<String>)

    /** One of our packages, signed only with our keys (no signer at all = no). */
    fun allowed(signer: Signer?): Boolean =
        signer != null && signer.packageName in OFFICIAL_PACKAGES && signer.sha256.isNotEmpty() &&
            signer.sha256.all { it.uppercase().replace(":", "") in OFFICIAL_CERTS }

    /** What Google checks an Android-restricted API key against. Empty for a signer [allowed] refuses. */
    fun headers(signer: Signer?): Map<String, String> =
        if (!allowed(signer) || signer!!.sha1.isEmpty()) emptyMap()
        else mapOf("X-Android-Package" to signer.packageName, "X-Android-Cert" to signer.sha1.first().uppercase().replace(":", ""))
}
