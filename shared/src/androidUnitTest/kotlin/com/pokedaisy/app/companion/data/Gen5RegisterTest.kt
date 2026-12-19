package com.pokedaisy.app.companion.data

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Y's list of key items on Black and Black 2 ([gen5RegisterAddr]), on dumps of the players' saves in the field with only the
 * BICYCLE ticked: the list is its place (0), then the list's end. Opt-in: `DS_REGISTER_DUMPS=<dir>` holding `black/mainram.bin`
 * and `black2/mainram.bin` (nds_dump's `dump`, never committed).
 */
class Gen5RegisterTest {
    @Test
    fun `the BICYCLE alone in Y's list`() {
        val dir = System.getenv("DS_REGISTER_DUMPS") ?: return
        for ((name, cfg) in listOf("black" to GEN5_BLACK, "black2" to GEN5_BLACK2)) {
            val ram = File(dir, "$name/mainram.bin").takeIf { it.isFile }?.readBytes() ?: continue
            val read = { a: Long, n: Int -> ram.copyOfRange((a - 0x02000000L).toInt(), (a - 0x02000000L).toInt() + n) }
            val addr = gen5RegisterAddr(cfg, read)!!
            val list = read(addr, 4).map { it.toInt() and 0xFF }
            println("REGISTER $name ${list.joinToString(" ") { it.toString(16) }}")
            assertEquals(listOf(GEN5_REGISTER_INDEX.getValue(450), cfg.registerNone, cfg.registerNone), list.take(3))
        }
    }
}
