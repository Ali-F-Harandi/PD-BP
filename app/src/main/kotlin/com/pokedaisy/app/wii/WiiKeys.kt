package com.pokedaisy.app.wii

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * The player's own Wii keys (docs/plans/battle-revolution.md, the user's rule of 2026-11-28: no console keys in anything
 * we hand out). Our Dolphin is built without its built-in keys (third_party/patches/dolphin-pokedaisy.patch, IOSC.cpp's
 * PK_WII_NO_BUILTIN_KEYS), so a Wii disc can't be read until the player adds the `keys.bin` BootMii saves when they back
 * up their own Wii's NAND. Dolphin reads it from its Wii root (IOSC::LoadEntries): the common key from the file's OTP
 * part, the Korean one from its SEEPROM part, and the console's own ids and key pair.
 *
 * A file is taken only when it's BootMii's size and its common key is a retail Wii's, told by the key's SHA-256: the key
 * itself is never in this code. The file stays in the app's Wii folder ([file]); it's never logged, synced or exported.
 */
object WiiKeys {
    /** BootMii's keys.bin: a 0x100-byte text header, the OTP, the SEEPROM, padding. */
    const val SIZE = 0x400

    /** The common key's place in the file (its OTP part starts at 0x100; the key 0x14 in). */
    private const val COMMON_KEY_AT = 0x114
    private const val KEY_SIZE = 16

    /** SHA-256 of a retail Wii's common key (the same on every retail console). */
    private const val RETAIL_COMMON_KEY_SHA256 = "de38aeab4fe0c36d828a47e6fd315100e7ce234d3b00aa25e6ad6f5ff2824af8"

    enum class Problem {
        /** Not BootMii's 1 KB file. */
        NOT_KEYS_BIN,
        /** The right size, but not a retail Wii's keys (another console's, or damaged). */
        NOT_RETAIL,
    }

    /** Why [bytes] isn't a retail Wii's keys.bin, or null when it is. */
    fun check(bytes: ByteArray): Problem? {
        if (bytes.size != SIZE) return Problem.NOT_KEYS_BIN
        val key = bytes.copyOfRange(COMMON_KEY_AT, COMMON_KEY_AT + KEY_SIZE)
        val hash = MessageDigest.getInstance("SHA-256").digest(key).joinToString("") { "%02x".format(it) }
        return if (hash == RETAIL_COMMON_KEY_SHA256) null else Problem.NOT_RETAIL
    }

    /** Where Dolphin reads it: `<user>/Wii/keys.bin`. */
    fun file(context: Context) = File(WiiFiles.userDir(context), "Wii/keys.bin")

    /** The player has added keys this build can read discs with. */
    fun present(context: Context): Boolean {
        val f = file(context)
        return f.isFile && f.length() == SIZE.toLong() && check(f.readBytes()) == null
    }

    /** Keeps [bytes] as the player's keys, once [check] passes (written beside it, then moved into place). */
    fun install(context: Context, bytes: ByteArray): Problem? {
        check(bytes)?.let { return it }
        val dest = file(context)
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, "keys.bin.new")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(dest)) {
            dest.delete()
            check(tmp.renameTo(dest)) { "couldn't move keys.bin into place" }
        }
        return null
    }

    /** REMOVE: the player's keys gone from the app (Wii discs then need them again). */
    fun remove(context: Context) {
        file(context).delete()
    }
}
