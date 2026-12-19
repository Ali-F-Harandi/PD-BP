package com.pokedaisy.app.companion.data

/**
 * Runs a small piece of the game's own Thumb code on the side, never in the game: reads go to [mem] (the ROM and the
 * game's RAM as they are), writes land in an overlay of its own, and the calls in [calls] are answered by Kotlin
 * (VarGet / FlagGet from the save we read). Anything it can't do (ARM code, SWI, an address it can't read, too many
 * steps) gives null, never a guess. The MISSIONS tab runs Unbound's story-line function with it ([MissionLogs.story]).
 *
 * Thumb-1 (ARMv4T) only: the formats GCC / agbcc emit, including the switch helpers it then just runs.
 */
class ThumbEval(
    private val mem: MemoryReader,
    /** Function address (Thumb bit clear) -> what it returns in r0, given r0-r3. */
    private val calls: Map<Long, (IntArray) -> Int>,
    private val maxSteps: Int = 50_000,
) {
    private val r = IntArray(16)
    private var n = false; private var z = false; private var c = false; private var v = false
    private val overlay = HashMap<Long, Byte>()
    private val romCache = HashMap<Long, ByteArray>()

    /** Why the last [call] gave null (the instruction or address it stopped at), for debugging. */
    var failure: String? = null
        private set

    /** Calls the Thumb function at [fn] (Thumb bit ignored) with [args] in r0-r3; null if it couldn't be run to its return. */
    fun call(fn: Long, vararg args: Int): Int? {
        r.fill(0)
        args.forEachIndexed { i, a -> r[i] = a }
        r[SP] = STACK_TOP.toInt()
        r[LR] = (RETURN or 1L).toInt()
        r[PC] = (fn and 1L.inv()).toInt()
        repeat(maxSteps) {
            val pc = r[PC].toLong() and 0xFFFFFFFFL
            if (pc == RETURN) return r[0]
            calls[pc]?.let { f ->
                r[0] = f(intArrayOf(r[0], r[1], r[2], r[3]))
                r[PC] = r[LR] and 1.inv()
                return@repeat
            }
            if (!step()) { failure = "stopped at 0x${pc.toString(16)} (op 0x${(read16(pc) ?: -1).toString(16)})"; return null }
        }
        failure = "over $maxSteps steps"
        return null
    }

    fun read32(a: Long): Int? = runCatching { u32(a) }.getOrNull()
    fun read16(a: Long): Int? = runCatching { u16(a) }.getOrNull()
    fun read8(a: Long): Int? = runCatching { u8(a) }.getOrNull()

    private fun u8(a: Long): Int {
        val addr = a and 0xFFFFFFFFL
        overlay[addr]?.let { return it.toInt() and 0xFF }
        if (addr in SCRATCH until STACK_TOP + 0x100) return 0
        if (addr !in 0x02000000L until 0x02040000L && addr !in 0x03000000L until 0x03008000L && addr !in 0x08000000L until 0x0A000000L)
            throw Unreadable("can't read 0x${addr.toString(16)}")
        if (addr >= 0x08000000L) {
            val page = addr and 0xFFFL.inv()
            val b = romCache.getOrPut(page) { mem.readCoreMemory(page, 0x1000) }
            return b[(addr - page).toInt()].toInt() and 0xFF
        }
        return mem.readCoreMemory(addr, 1)[0].toInt() and 0xFF
    }
    private fun u16(a: Long) = u8(a) or (u8(a + 1) shl 8)
    private fun u32(a: Long) = u16(a) or (u16(a + 2) shl 16)
    private fun w8(a: Long, x: Int) { overlay[a and 0xFFFFFFFFL] = x.toByte() }
    private fun w16(a: Long, x: Int) { w8(a, x); w8(a + 1, x shr 8) }
    private fun w32(a: Long, x: Int) { w16(a, x); w16(a + 2, x shr 16) }
    private fun addr(x: Int) = x.toLong() and 0xFFFFFFFFL

    private fun nz(x: Int) { n = x < 0; z = x == 0 }
    private fun add(a: Int, b: Int, carry: Int = 0): Int {
        val res = a.toLong().and(0xFFFFFFFFL) + b.toLong().and(0xFFFFFFFFL) + carry
        val x = res.toInt()
        c = res > 0xFFFFFFFFL
        v = ((a xor x) and (b xor x)) < 0
        nz(x)
        return x
    }
    private fun sub(a: Int, b: Int, carry: Int = 1) = add(a, b.inv(), carry)

    private fun cond(cc: Int): Boolean = when (cc) {
        0 -> z; 1 -> !z; 2 -> c; 3 -> !c; 4 -> n; 5 -> !n; 6 -> v; 7 -> !v
        8 -> c && !z; 9 -> !c || z; 10 -> n == v; 11 -> n != v; 12 -> !z && n == v; 13 -> z || n != v
        else -> true
    }

    private fun step(): Boolean = try { exec() } catch (e: Unreadable) { failure = e.message; false }

    private fun exec(): Boolean {
        val pc = addr(r[PC])
        val op = u16(pc)
        r[PC] = (pc + 2).toInt()
        val pcv = (pc + 4).toInt() // what an instruction reads as PC
        when {
            op shr 11 == 0b00011 -> { // add / sub, register or 3-bit immediate
                val rd = op and 7; val rs = (op shr 3) and 7; val x = (op shr 6) and 7
                val b = if (op and 0x400 != 0) x else r[x]
                r[rd] = if (op and 0x200 != 0) sub(r[rs], b) else add(r[rs], b)
            }
            op shr 13 == 0 -> { // lsl / lsr / asr #imm
                val rd = op and 7; val rs = (op shr 3) and 7; val sh = (op shr 6) and 31; val a = r[rs]
                val res = when ((op shr 11) and 3) {
                    0 -> { if (sh != 0) c = (a shr (32 - sh)) and 1 != 0; a shl sh }
                    1 -> { val s = if (sh == 0) 32 else sh; c = ((a.toLong() and 0xFFFFFFFFL) shr (s - 1)) and 1L != 0L; if (s == 32) 0 else a ushr s }
                    else -> { val s = if (sh == 0) 32 else sh; c = (a shr (minOf(s, 32) - 1)) and 1 != 0; if (s == 32) (if (a < 0) -1 else 0) else a shr s }
                }
                r[rd] = res; nz(res)
            }
            op shr 13 == 1 -> { // mov / cmp / add / sub #imm8
                val rd = (op shr 8) and 7; val imm = op and 0xFF
                when ((op shr 11) and 3) {
                    0 -> { r[rd] = imm; nz(imm) }
                    1 -> sub(r[rd], imm)
                    2 -> r[rd] = add(r[rd], imm)
                    else -> r[rd] = sub(r[rd], imm)
                }
            }
            op shr 10 == 0b010000 -> { // ALU
                val rd = op and 7; val rs = (op shr 3) and 7; val a = r[rd]; val b = r[rs]
                when ((op shr 6) and 15) {
                    0 -> { r[rd] = a and b; nz(r[rd]) }
                    1 -> { r[rd] = a xor b; nz(r[rd]) }
                    2 -> { val s = b and 0xFF; r[rd] = if (s >= 32) 0 else a shl s; if (s in 1..32) c = (a.toLong() shl s shr 32) and 1L != 0L; nz(r[rd]) }
                    3 -> { val s = b and 0xFF; r[rd] = if (s >= 32) 0 else a ushr s; if (s in 1..32) c = ((a.toLong() and 0xFFFFFFFFL) shr (s - 1)) and 1L != 0L; nz(r[rd]) }
                    4 -> { val s = b and 0xFF; r[rd] = if (s >= 32) (if (a < 0) -1 else 0) else a shr s; if (s > 0) c = (a shr (minOf(s, 32) - 1)) and 1 != 0; nz(r[rd]) }
                    5 -> r[rd] = add(a, b, if (c) 1 else 0)
                    6 -> r[rd] = sub(a, b, if (c) 1 else 0)
                    7 -> { val s = b and 31; r[rd] = if (s == 0) a else (a ushr s) or (a shl (32 - s)); nz(r[rd]) }
                    8 -> nz(a and b)
                    9 -> r[rd] = sub(0, b)
                    10 -> sub(a, b)
                    11 -> add(a, b)
                    12 -> { r[rd] = a or b; nz(r[rd]) }
                    13 -> { r[rd] = a * b; nz(r[rd]) }
                    14 -> { r[rd] = a and b.inv(); nz(r[rd]) }
                    else -> { r[rd] = b.inv(); nz(r[rd]) }
                }
            }
            op shr 10 == 0b010001 -> { // hi register add / cmp / mov, bx
                val rd = (op and 7) or ((op shr 4) and 8); val rs = (op shr 3) and 15
                val b = if (rs == PC) pcv else r[rs]
                when ((op shr 8) and 3) {
                    0 -> { val a = if (rd == PC) pcv else r[rd]; r[rd] = a + b; if (rd == PC) r[PC] = r[PC] and 1.inv() }
                    1 -> sub(if (rd == PC) pcv else r[rd], b)
                    2 -> { r[rd] = b; if (rd == PC) r[PC] = r[PC] and 1.inv() }
                    else -> { if (b and 1 == 0) return false; r[PC] = b and 1.inv() }
                }
            }
            op shr 11 == 0b01001 -> r[(op shr 8) and 7] = u32(((pc + 4) and 3L.inv()) + (op and 0xFF) * 4)
            op shr 12 == 0b0101 -> { // load / store, register offset
                val rd = op and 7; val a = addr(r[(op shr 3) and 7] + r[(op shr 6) and 7])
                when ((op shr 9) and 7) {
                    0 -> w32(a, r[rd]); 1 -> w16(a, r[rd]); 2 -> w8(a, r[rd]); 3 -> r[rd] = u8(a).toByte().toInt()
                    4 -> r[rd] = u32(a); 5 -> r[rd] = u16(a); 6 -> r[rd] = u8(a); else -> r[rd] = u16(a).toShort().toInt()
                }
            }
            op shr 13 == 0b011 -> { // ldr / str (b) #imm
                val rd = op and 7; val base = r[(op shr 3) and 7]; val off = (op shr 6) and 31
                val byte = op and 0x1000 != 0; val load = op and 0x800 != 0
                val a = addr(base + if (byte) off else off * 4)
                if (load) r[rd] = if (byte) u8(a) else u32(a) else if (byte) w8(a, r[rd]) else w32(a, r[rd])
            }
            op shr 12 == 0b1000 -> { // ldrh / strh #imm
                val rd = op and 7; val a = addr(r[(op shr 3) and 7] + ((op shr 6) and 31) * 2)
                if (op and 0x800 != 0) r[rd] = u16(a) else w16(a, r[rd])
            }
            op shr 12 == 0b1001 -> { // sp-relative
                val rd = (op shr 8) and 7; val a = addr(r[SP] + (op and 0xFF) * 4)
                if (op and 0x800 != 0) r[rd] = u32(a) else w32(a, r[rd])
            }
            op shr 12 == 0b1010 -> { // add rd, pc / sp, #imm
                val rd = (op shr 8) and 7; val imm = (op and 0xFF) * 4
                r[rd] = if (op and 0x800 != 0) r[SP] + imm else (((pc + 4) and 3L.inv()) + imm).toInt()
            }
            op shr 8 == 0b10110000 -> { val imm = (op and 0x7F) * 4; r[SP] += if (op and 0x80 != 0) -imm else imm }
            op shr 9 == 0b1011010 -> { // push
                val list = op and 0xFF; val lr = op and 0x100 != 0
                var sp = r[SP] - 4 * (list.countOneBits() + if (lr) 1 else 0)
                r[SP] = sp
                for (i in 0..7) if (list shr i and 1 != 0) { w32(addr(sp), r[i]); sp += 4 }
                if (lr) w32(addr(sp), r[LR])
            }
            op shr 9 == 0b1011110 -> { // pop
                val list = op and 0xFF; var sp = r[SP]
                for (i in 0..7) if (list shr i and 1 != 0) { r[i] = u32(addr(sp)); sp += 4 }
                if (op and 0x100 != 0) { val t = u32(addr(sp)); sp += 4; if (t and 1 == 0) return false; r[PC] = t and 1.inv() }
                r[SP] = sp
            }
            op shr 12 == 0b1100 -> { // ldmia / stmia
                val rb = (op shr 8) and 7; var a = r[rb]; val list = op and 0xFF
                for (i in 0..7) if (list shr i and 1 != 0) {
                    if (op and 0x800 != 0) r[i] = u32(addr(a)) else w32(addr(a), r[i]); a += 4
                }
                if (op and 0x800 == 0 || list shr rb and 1 == 0) r[rb] = a
            }
            op shr 12 == 0b1101 -> { // conditional branch (0xF = swi)
                val cc = (op shr 8) and 15
                if (cc >= 14) return false
                if (cond(cc)) r[PC] = pcv + ((op and 0xFF).toByte().toInt() shl 1)
            }
            op shr 11 == 0b11100 -> r[PC] = pcv + (((op and 0x7FF) shl 21) shr 20)
            op shr 11 == 0b11110 -> { // bl, first half
                val lo = u16(pc + 2)
                if (lo shr 11 != 0b11111) return false
                val off = (((op and 0x7FF) shl 21) shr 9) or ((lo and 0x7FF) shl 1)
                r[LR] = (pc + 4).toInt() or 1
                r[PC] = pcv + off
            }
            else -> return false
        }
        return true
    }

    private class Unreadable(message: String) : Exception(message)

    companion object {
        private const val SP = 13
        private const val LR = 14
        private const val PC = 15
        /** Where the evaluation's own stack and the out values live: an address the GBA doesn't have. */
        const val SCRATCH = 0x0F000000L
        private const val STACK_TOP = 0x0F010000L
        private const val RETURN = 0x0F0FFFF0L
    }
}
