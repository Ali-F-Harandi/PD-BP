package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.save.GbaSaveImport

/** One host's picker/read/confirmation lifetime. Native adapters read bytes and run the save transaction;
 * only the current request can publish a confirmation, and only one confirmed import can run at a time.
 * All methods are called on the UI thread, including delivery of native read/import results.
 */
class SaveImportFlow<T>(private val maxBytes: Int) {
    class Request<T> internal constructor(val target: T)
    class Pending<T> internal constructor(val target: T, val bytes: ByteArray, val fileName: String,
        /** A GBA save with its second half missing ([com.pokedaisy.app.companion.data.save.GbaSaveImport]): the confirmation says so. */
        val half: Boolean = false)
    enum class Failure { UNREADABLE, TOO_LARGE, OTHER_GAME }
    data class Problem(val fileName: String, val failure: Failure)

    private var active = true
    private var request: Request<T>? = null
    var pending by mutableStateOf<Pending<T>?>(null)
        private set
    var importing by mutableStateOf<Pending<T>?>(null)
        private set

    fun begin(target: T): Request<T>? {
        if (!active || importing != null) return null
        pending = null
        return Request(target).also { request = it }
    }

    /** What was read, and what the player's game makes of it. */
    class Read(val bytes: ByteArray?, val half: Boolean = false, val otherGame: Boolean = false)

    fun ready(pick: Request<T>, bytes: ByteArray?, fileName: String): Problem? = ready(pick, Read(bytes), fileName)

    /** Null means either accepted or stale; errors are returned only for the current request. */
    fun ready(pick: Request<T>, read: Read, fileName: String): Problem? {
        if (!active || request !== pick) return null
        request = null
        val bytes = read.bytes
        val failure = when {
            bytes == null || bytes.isEmpty() -> Failure.UNREADABLE
            bytes.size > maxBytes -> Failure.TOO_LARGE
            read.otherGame -> Failure.OTHER_GAME
            else -> null
        }
        if (failure != null) return Problem(fileName, failure)
        pending = Pending(pick.target, bytes!!, fileName, read.half)
        return null
    }

    fun cancel(pick: Request<T>) { if (request === pick) request = null }
    fun dismiss(candidate: Pending<T>) { if (pending === candidate) pending = null }

    /** Claim before starting native work; duplicate or superseded confirmation callbacks do nothing. */
    fun confirm(candidate: Pending<T>): Pending<T>? {
        if (!active || pending !== candidate || importing != null) return null
        pending = null
        importing = candidate
        return candidate
    }

    /** An accepted transaction can finish after close; its retired host must not publish the result. */
    fun finished(candidate: Pending<T>): Boolean {
        if (importing !== candidate) return false
        importing = null
        return active
    }

    companion object {
        /** [picked] as [rom]'s save (null = it couldn't be read): a GBA game's comes out of whatever another emulator put
         * around it. Reads the ROM: off the UI thread. */
        fun read(rom: RomIdentityReader, picked: ByteArray?, maxBytes: Int): Read {
            if (picked == null || picked.isEmpty() || picked.size > maxBytes) return Read(picked)
            val save = GbaSaveImport.forRom(rom, picked) ?: return Read(picked, otherGame = true)
            return Read(save.bytes, save.half)
        }
    }

    fun close() { active = false; request = null; pending = null; importing = null }
}
