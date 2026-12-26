package com.pokedaisy.app.companion.data

import okio.FileHandle
import okio.Path

/** A DS helper whose native code addresses are a retail cart's ([DsRetailCode]). */
enum class DsHelper {
    /** EXP SHARE: the battle's EXP routine. */
    EXP,
    /** NO HMS NEEDED: the two party move checks it hooks and what its helper calls. */
    HM,
    /** The bag's USE / GIVE / TAKE: the party menu's own functions. */
    BAG,
    /** TRADE EVOS: the evolution scene's functions. */
    EVO,
    /** PC anywhere and FLY: the script and field task functions. */
    CALLS,
}

/** One retail cart's fingerprints (DsRetailCodeGen.kt): per helper, `binary:address:length:crc32` windows. */
class DsRetailCart(val code: String, val revision: Int, features: Map<String, String>) {
    /** [binary] -1 = the ARM9, else an overlay's id; [address] where the window sits in RAM. */
    class Window(val binary: Int, val address: Long, val length: Int, val crc: Long)

    val windows: Map<DsHelper, List<Window>> by lazy {
        features.mapNotNull { (name, text) ->
            val helper = DsHelper.entries.firstOrNull { it.name == name } ?: return@mapNotNull null
            helper to text.split(',').filter { it.isNotEmpty() }.map {
                val p = it.split(':')
                Window(p[0].toInt(), p[1].toLong(16), p[2].toInt(16), p[3].toLong(16))
            }
        }.toMap()
    }
}

/**
 * A DS hack that keeps its retail cart's header (Renegade Platinum, Sacred Gold / Storm Silver, the Redux pair, Heartfelt
 * Gold) runs on that cart's native tables, so a helper is safe there exactly when the code it patches, hooks and calls is
 * still the retail cart's. That is proven from the player's own file, helper by helper: every address a helper's table
 * names is a window of code fingerprinted on the retail cart (DsRetailCodeGen.kt, scripts/gen_ds_retail_code.py: one
 * routine each, by RAM address), and the hack's bytes at that address, in the same binary, must have the same CRC32. One
 * window off and the helper stays off for that game.
 *
 * Measured 2026-12-02: Renegade Platinum v1.2.0 / v1.3.0 (its four builds) and Sacred Gold / Storm Silver v1.05 prove all
 * five (they change data tables, never this code). Blaze Black 2 / Volt White 2 Redux's battle overlay grew at its front
 * (the type chart with a new type) and loads 0x180 lower, so its code sits where retail's does: 34 halfwords differ, the
 * type count and the chart's pointer; it proves all five too. Heartfelt Gold (hg-engine) proves the party move checks and the
 * PC / FLY calls, not the battle's EXP, the bag or the evolution. Platinum Kaizo (2026-12-22) proves all but the bag, whose map
 * check it patched; its EXP window by [SAME_CODE].
 * The native side still checks each routine's first word and each patch's bytes before it acts.
 */
object DsRetailCode {
    /** What a file proved, and the same in words with what differed (for the log). */
    class Proof(val helpers: Set<DsHelper>, val report: String)

    /** A hack's window whose code is the retail cart's but for the calls out of it, which reach the same routines moved: read
     * through and played headless. By binary, address and the hack's CRC32. Platinum Kaizo's battle overlay grew by 0x1C past its
     * EXP routine, so two calls in the window moved (SPLIT and FULL EXP each gave a benched pair their share). */
    private val SAME_CODE = setOf(Triple(16, 0x02241CF4L, 0x74DD6F81L))

    private val cache = HashMap<String, Proof>()
    private val lock = kotlinx.atomicfu.locks.SynchronizedObject()

    fun cart(code: String, revision: Int?): DsRetailCart? = DS_RETAIL_CODE.firstOrNull { it.code == code && it.revision == revision }

    /** The helpers whose code in [rom] is the retail [code] / [revision] cart's. Reads the file: off the UI thread; cached per file. */
    fun proven(rom: Path, code: String, revision: Int?): Set<DsHelper> = proof(rom, code, revision).helpers

    fun proof(rom: Path, code: String, revision: Int?): Proof {
        val cart = cart(code, revision) ?: return Proof(emptySet(), "retail code: no retail $code cart of revision $revision")
        val key = fileKey(rom)
        kotlinx.atomicfu.locks.synchronized(lock) { cache[key] }?.let { return it }
        val found = runCatching { withRomFile(rom) { proof(it, cart) } }.getOrElse { Proof(emptySet(), "retail code: unreadable ($it)") }
        kotlinx.atomicfu.locks.synchronized(lock) { cache[key] = found }
        return found
    }

    internal fun proof(f: FileHandle, cart: DsRetailCart): Proof {
        val header = f.readFully(0, 0x200)
        // Each binary unpacked once, with the RAM address this cart loads it at.
        val binaries = HashMap<Int, Pair<Long, ByteArray>?>()
        fun binary(id: Int): Pair<Long, ByteArray>? = binaries.getOrPut(id) {
            runCatching { if (id < 0) Gen5Lz.arm9(f, header)?.let { it.ramBase to it.bytes } else overlay(f, header, id) }.getOrNull()
        }
        val out = LinkedHashSet<DsHelper>()
        val off = ArrayList<String>()
        for ((helper, windows) in cart.windows) {
            val bad = windows.firstOrNull { w ->
                val (ram, b) = binary(w.binary) ?: return@firstOrNull true
                val at = w.address - ram
                if (at < 0 || at + w.length > b.size) return@firstOrNull true
                val crc = crc32(b, at.toInt(), w.length)
                crc != w.crc && Triple(w.binary, w.address, crc) !in SAME_CODE
            }
            if (bad == null && windows.isNotEmpty()) out += helper
            else off += "$helper (${if (bad == null) "no windows" else (if (bad.binary < 0) "arm9" else "overlay ${bad.binary}") + " at " + bad.address.toString(16)})"
        }
        return Proof(out, "retail code: ${out.joinToString(" ").ifEmpty { "none" }}${if (off.isEmpty()) "" else "; changed: " + off.joinToString(", ")}")
    }

    /** ARM9 overlay [id]: where it loads and its bytes unpacked (the overlay table at the header's 0x50, its file in the FAT, 0x48). */
    internal fun overlay(f: FileHandle, header: ByteArray, id: Int): Pair<Long, ByteArray>? = overlay({ off, len -> f.readFully(off, len) }, header, id)

    /** [overlay] through [read] (cart offset, length): a cart in the core's memory as well as a file. */
    internal fun overlay(read: (Long, Int) -> ByteArray?, header: ByteArray, id: Int): Pair<Long, ByteArray>? {
        val table = u32le(header, 0x50)
        if (id * 32L + 32 > u32le(header, 0x54)) return null
        val entry = read(table + id * 32L, 32)?.takeIf { it.size == 32 } ?: return null
        val packed = (entry[0x1F].toInt() and 1) != 0
        val fat = read(u32le(header, 0x48) + u32le(entry, 0x18) * 8, 8)?.takeIf { it.size == 8 } ?: return null
        val start = u32le(fat, 0)
        val end = u32le(fat, 4)
        if (end <= start || end - start > (4L shl 20)) return null
        val raw = read(start, (end - start).toInt())?.takeIf { it.size == (end - start).toInt() } ?: return null
        return (if (packed) Gen5Lz.blz(raw) else raw)?.let { u32le(entry, 0x04) to it }
    }
}
