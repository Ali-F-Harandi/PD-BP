package com.pokedaisy.app.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CloudOriginTest {
    private val release = "6A37679EAF61E505840DA9B6D74895D28831DED17FE0D5A782B4A6A26EB556FD"
    private val fork = "0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF0123456789ABCDEF"
    private fun signer(pkg: String = "com.pokedaisy.app", vararg sha256: String) =
        CloudOrigin.Signer(pkg, sha256.toList(), sha256.map { "AB:CD:" + it.take(4) })

    @Test fun ourBuildsAreAllowed() {
        assertTrue(CloudOrigin.allowed(signer("com.pokedaisy.app", release)))
        assertTrue(CloudOrigin.allowed(signer("com.pokedaisy.app.dev", CloudOrigin.OFFICIAL_CERTS.last())))
        // apksigner's colons and lower case read the same.
        assertTrue(CloudOrigin.allowed(signer("com.pokedaisy.app", release.lowercase().chunked(2).joinToString(":"))))
    }

    @Test fun forksAreRefused() {
        assertFalse(CloudOrigin.allowed(null))
        assertFalse(CloudOrigin.allowed(signer("com.pokedaisy.app")))
        assertFalse(CloudOrigin.allowed(signer("com.pokedaisy.app", fork)))
        assertFalse(CloudOrigin.allowed(signer("com.pokedaisy.app", release, fork)))
        assertFalse(CloudOrigin.allowed(signer("com.someone.pokedaisy", release)))
        assertTrue(CloudOrigin.headers(signer("com.pokedaisy.app", fork)).isEmpty())
    }

    @Test fun headersCarryPackageAndSha1() {
        val h = CloudOrigin.headers(signer("com.pokedaisy.app", release))
        assertEquals("com.pokedaisy.app", h["X-Android-Package"])
        assertEquals("ABCD6A37", h["X-Android-Cert"])
    }

    /** The release key pinned here is the one every release is checked against. */
    @Test fun releaseCertMatchesTheReleaseScript() {
        val script = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "scripts/ci/android_release.sh") }.first { it.isFile }.readText()
        val pinned = Regex("RELEASE_CERT_SHA256=([0-9a-fA-F]{64})").find(script)!!.groupValues[1].uppercase()
        assertTrue(pinned in CloudOrigin.OFFICIAL_CERTS)
    }
}
