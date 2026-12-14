package com.pokedaisy.app.cloud

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/** This APK's [CloudOrigin.Signer], read once from the package manager (null if Android won't say). */
object CloudSigner {
    @Volatile private var cached: CloudOrigin.Signer? = null
    @Volatile private var read = false

    fun of(context: Context): CloudOrigin.Signer? {
        if (read) return cached
        cached = runCatching { load(context) }.getOrNull()
        read = true
        return cached
    }

    @Suppress("DEPRECATION")
    private fun load(context: Context): CloudOrigin.Signer? {
        val pm = context.packageManager
        val pkg = context.packageName
        val certs: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo ?: return null
            // The current signers (several only for an APK signed with more than one key), never the rotation history.
            (if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory?.takeLast(1)?.toTypedArray())
                ?.map { it.toByteArray() }.orEmpty()
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures?.map { it.toByteArray() }.orEmpty()
        }
        if (certs.isEmpty()) return null
        fun hex(algo: String, b: ByteArray) = MessageDigest.getInstance(algo).digest(b).joinToString("") { "%02X".format(it) }
        return CloudOrigin.Signer(pkg, certs.map { hex("SHA-256", it) }, certs.map { hex("SHA-1", it) })
    }
}
