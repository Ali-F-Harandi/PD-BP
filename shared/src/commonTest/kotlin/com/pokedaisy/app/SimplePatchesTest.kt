package com.pokedaisy.app

import com.pokedaisy.app.companion.data.crc32
import kotlin.test.*

/** UPS and IPS patches made by hand with every kind of record, applied and checked. */
class SimplePatchesTest {
    private val source = ByteArray(4096) { (it * 13).toByte() }

    private fun number(v: Long): ByteArray {
        val out = ArrayList<Byte>()
        var data = v
        while (true) {
            val x = (data and 0x7F).toInt()
            data = data shr 7
            if (data == 0L) { out += (0x80 or x).toByte(); break }
            out += x.toByte()
            data--
        }
        return out.toByteArray()
    }

    private fun le32(v: Long) = ByteArray(4) { ((v shr (8 * it)) and 0xFF).toByte() }

    @Test fun upsXorsRunsAndChecksBothEnds() {
        val target = source.copyOf(4100).also { it[10] = 1; it[11] = 2; it[4099] = 9 }
        // Two runs: at 10 (two bytes), then at 4099 (past the source: grown).
        val body = "UPS1".encodeToByteArray() + number(4096) + number(4100) +
            number(10) + byteArrayOf((source[10].toInt() xor 1).toByte(), (source[11].toInt() xor 2).toByte(), 0) +
            number(4099L - 13) + byteArrayOf(9, 0)
        val noCrc = body + le32(crc32(source)) + le32(crc32(target))
        val patch = noCrc + le32(crc32(noCrc))
        val ups = UpsPatch.parse(patch)
        assertEquals(4096, ups.sourceSize)
        assertContentEquals(target, ups.apply(source))
        val wrong = source.copyOf().also { it[0] = 99 }
        assertEquals(BpsPatch.Reason.WRONG_SOURCE, assertFailsWith<BpsPatch.Error> { ups.apply(wrong) }.reason)
        patch[20] = (patch[20] + 1).toByte()
        assertEquals(BpsPatch.Reason.DAMAGED, assertFailsWith<BpsPatch.Error> { UpsPatch.parse(patch) }.reason)
    }

    @Test fun ipsWritesBytesRunsGrowsAndCuts() {
        val patch = "PATCH".encodeToByteArray() +
            byteArrayOf(0, 0, 5, 0, 3, 7, 8, 9) +          // 3 bytes at 5
            byteArrayOf(0, 0x10, 0, 0, 0, 0, 4, 0x55) +    // a run of four 0x55 at 0x1000 (past the end: grown)
            "EOF".encodeToByteArray()
        val ips = IpsPatch.parse(patch)
        assertEquals(0x1004, ips.extent)
        val out = ips.apply(source)
        assertEquals(0x1004, out.size)
        assertContentEquals(byteArrayOf(7, 8, 9), out.copyOfRange(5, 8))
        assertContentEquals(ByteArray(4) { 0x55 }, out.copyOfRange(0x1000, 0x1004))
        assertEquals(source[4], out[4])
        val cut = IpsPatch.parse(patch + byteArrayOf(0, 0x08, 0))
        assertEquals(0x800, cut.apply(source).size)
        assertEquals(BpsPatch.Reason.DAMAGED, assertFailsWith<BpsPatch.Error> { IpsPatch.parse(patch.copyOf(12)) }.reason)
        // A run's value byte missing at the file's end ("PATCH", the first record, the run's offset, size and length).
        assertEquals(BpsPatch.Reason.DAMAGED, assertFailsWith<BpsPatch.Error> { IpsPatch.parse(patch.copyOf(20)) }.reason)
    }
}
