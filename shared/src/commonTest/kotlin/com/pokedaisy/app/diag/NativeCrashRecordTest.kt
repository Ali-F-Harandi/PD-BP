package com.pokedaisy.app.diag

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class NativeCrashRecordTest {
    private fun varint(v: Long): ByteArray {
        var x = v.toULong(); val out = ArrayList<Byte>()
        while (x >= 0x80u) { out += ((x and 0x7Fu) or 0x80u).toByte(); x = x shr 7 }
        out += x.toByte()
        return out.toByteArray()
    }
    private fun num(n: Int, v: Long) = varint((n shl 3).toLong()) + varint(v)
    private fun msg(n: Int, b: ByteArray) = varint((n shl 3 or 2).toLong()) + varint(b.size.toLong()) + b
    private fun str(n: Int, s: String) = msg(n, s.encodeToByteArray())
    private fun frame(pc: Long, fn: String, off: Long, file: String, build: String) =
        num(1, pc) + num(2, 0x7000000000 + pc) + (if (fn.isEmpty()) ByteArray(0) else str(4, fn) + num(5, off)) + str(6, file) + str(8, build)
    private fun thread(id: Long, vararg parts: ByteArray) = msg(16, num(1, id) + msg(2, num(1, id) + parts.fold(ByteArray(0)) { a, b -> a + b }))

    private val record = num(1, 1) + str(2, "maker/device:13") + num(5, 5434) + num(6, 5485) +
        msg(10, num(1, 11) + str(2, "SIGSEGV") + num(3, 1) + str(4, "SEGV_MAPERR") + num(8, 1) + num(9, 0x10)) +
        str(14, "something broke\n") + msg(15, str(1, "null pointer dereference")) +
        thread(5434, str(2, "isy.app")) +
        thread(5485, str(2, "pokedaisy-emu"), msg(3, str(1, "x0") + num(2, 99)),
            msg(4, frame(0x1234, "pk_wide_frame", 40, "/data/app/~~abc==/com.pokedaisy.app-xyz==/lib/arm64/libpokedaisy.so", "c0ffee")),
            msg(4, frame(0x56789, "", 0, "/apex/com.android.runtime/lib64/bionic/libc.so", "")),
            msg(5, str(1, "x0") + str(3, "the game's memory"))) +
        msg(17, str(7, "/storage/emulated/0/secret folder"))

    @Test
    fun theCrashedThreadsStackAndNothingElse() {
        val s = NativeCrashRecord.summary(record)!!
        assertEquals(
            """
            |  signal 11 (SIGSEGV, SEGV_MAPERR) at 0x10, thread pokedaisy-emu
            |  abort: something broke
            |  cause: null pointer dereference
            |  #00 00001234 libpokedaisy.so (pk_wide_frame+40) c0ffee
            |  #01 00056789 libc.so
            """.trimMargin(), s)
        for (w in listOf("memory", "secret", "x0", "~~abc")) assertFalse(w in s, w)
    }

    @Test
    fun anythingElseIsNothing() {
        assertNull(NativeCrashRecord.summary(ByteArray(0)))
        assertNull(NativeCrashRecord.summary("Subject: an ANR's text".encodeToByteArray()))
        assertNull(NativeCrashRecord.summary(record.copyOf(record.size - 60)))
    }
}
