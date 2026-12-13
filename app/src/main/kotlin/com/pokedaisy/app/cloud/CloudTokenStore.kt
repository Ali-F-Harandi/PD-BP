package com.pokedaisy.app.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The cloud sign-in on this device: `filesDir/cloud/session.bin`, AES-GCM under a key in the Android Keystore that never
 * leaves it (so a copied file or a backup is useless elsewhere). Not in Prefs, never logged. A key or file that can't be
 * read (a restored phone, a wiped Keystore) is just signed out.
 */
class CloudTokenStore(context: Context) : CloudSessionStore {
    private val file = File(context.filesDir, "cloud/session.bin")

    override fun load(): CloudSession? = runCatching {
        if (!file.isFile) return null
        val all = file.readBytes()
        val iv = all.copyOfRange(0, 12)
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val j = JSONObject(c.doFinal(all, 12, all.size - 12).decodeToString())
        CloudSession(
            uid = j.getString("uid"), did = j.getString("did"), email = j.optString("email").takeIf { it.isNotEmpty() },
            idToken = j.getString("idToken"), refreshToken = j.getString("refreshToken"), expiresAt = j.getLong("expiresAt"),
        )
    }.onFailure { Log.w("pokedaisy/cloud", "sign-in not readable: ${it.javaClass.simpleName}") }.getOrNull()

    override fun save(session: CloudSession?) {
        if (session == null) {
            file.delete()
            return
        }
        val j = JSONObject().put("uid", session.uid).put("did", session.did).put("email", session.email.orEmpty())
            .put("idToken", session.idToken).put("refreshToken", session.refreshToken).put("expiresAt", session.expiresAt)
        val c = Cipher.getInstance(TRANSFORM)
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(j.toString().toByteArray())
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(out)
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        g.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return g.generateKey()
    }

    private companion object {
        const val ALIAS = "pokedaisy-cloud-session"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
