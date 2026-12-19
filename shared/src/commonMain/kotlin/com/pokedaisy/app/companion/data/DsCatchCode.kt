package com.pokedaisy.app.companion.data

/** One retail cart's ball throw in RAM (DsCatchCodeGen.kt): `address:length:crc32` windows, hex. */
internal class DsCatchCart(val family: CatchFamily, text: String) {
    val windows: List<Triple<Long, Int, Long>> = text.split(',').map {
        val p = it.split(':')
        Triple(p[0].toLong(16), p[1].toInt(16), p[2].toLong(16))
    }
}

/**
 * Whether the running battle throws a ball the retail way, so [Gen4CatchRules]' numbers are the game's. The CATCH line
 * goes by the game's header, and a hack on a retail Platinum / HeartGold / SoulSilver header may throw by rules of its
 * own: the line is offered only while the battle overlay in RAM holds a retail cart's shake routine and the tables it
 * reads, byte for byte at that cart's addresses (scripts/gen_ds_catch_code.py: every language's retail cart). Anything
 * else, a cart not fingerprinted yet included, gets no line.
 */
internal object DsCatchCode {
    @kotlin.concurrent.Volatile
    private var last: DsCatchCart? = null

    fun proven(r: MemoryReader, family: CatchFamily): Boolean {
        val carts = DS_CATCH_CODE.filter { it.family == family }
        val first = last?.takeIf { it in carts }
        for (cart in listOfNotNull(first) + (carts - setOfNotNull(first))) {
            if (cart.windows.all { (address, length, crc) -> crc32(r.readCoreMemory(address, length)) == crc }) {
                last = cart
                return true
            }
        }
        return false
    }
}
