package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The DS CATCH line end to end on a real battle: an nds_dump `dump` of main RAM taken mid-battle, read by the companion's
 * own [readGen4Telemetry] with the cart's Pokedex pages, then [CatchChance.forSnapshot]. Opt-in, because it needs the
 * player's own cart: DS_CATCH_ROM (the .nds), DS_CATCH_RAM (a dump's mainram.bin), DS_CATCH_GAME (heartgold / platinum /
 * diamond / pearl / origin).
 */
class Gen4CatchLiveTest {
    @Test
    fun `a dumped wild battle gives the CATCH line`() {
        val rom = System.getenv("DS_CATCH_ROM")?.let(::File)
        val ram = System.getenv("DS_CATCH_RAM")?.let(::File)
        assumeTrue("set DS_CATCH_ROM / DS_CATCH_RAM / DS_CATCH_GAME", rom?.isFile == true && ram?.isFile == true)
        val origin = System.getenv("DS_CATCH_GAME") == "origin"
        val (game, cfg) = when (System.getenv("DS_CATCH_GAME")) {
            "platinum" -> GameKind.PLATINUM to GEN4_PLATINUM_US
            "diamond" -> GameKind.PLATINUM to GEN4_DIAMOND_US
            "pearl" -> GameKind.PLATINUM to GEN4_PEARL_US
            "origin" -> GameKind.HEARTGOLD to GEN4_ORIGIN_HEARTGOLD
            else -> GameKind.HEARTGOLD to GEN4_HEARTGOLD_US
        }
        activeGame = game
        romLanguage = 'E'
        diamondPearl = cfg === GEN4_DIAMOND_US || cfg === GEN4_PEARL_US
        romGameCode = if (origin) OriginHeartGold.CODE else if (diamondPearl) (if (cfg === GEN4_PEARL_US) "APAE" else "ADAE") else ""
        originHeartGold = origin
        val art = kotlin.io.path.createTempDirectory("ds-catch").toFile()
        try {
            if (origin) {
                OriginHeartGold.data = NdsArt.readOrigin(rom!!.toOkioPath())
                NdsArt.names = NdsArt.readNames(rom.toOkioPath())
            }
            assertTrue(NdsArt.extractTo(rom!!.toOkioPath(), art.toOkioPath()))
            NdsArt.dir = art.toOkioPath()
            val bytes = ram!!.readBytes()
            val reader = object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                    val o = (addr - 0x02000000L).toInt()
                    return if (o >= 0 && o + size <= bytes.size) bytes.copyOfRange(o, o + size) else ByteArray(size)
                }
            }
            val t = readGen4Telemetry(reader, cfg)
            val read = t.catchRead
            assertNotNull("no catch read (in a battle: ${t.inBattle})", read)
            println("CATCH READ $read")
            println("FOE ${speciesName(read!!.species)} Lv ${read.level} ${read.hp}/${read.maxHp} status ${read.status1}")
            val snap = buildSnapshotView(t)
            println("BAG BALLS " + BattleBall.balls(snap.items).map { "${itemName(it.itemId)} x${it.quantity}" })
            println("BAG ${snap.items.size} items, pockets ${snap.items.map { it.pocket }.distinct()}; party ${t.party.map { speciesName(it.species) }}, money ${t.money}, map ${t.mapSecName}")
            for (b in CatchChance.forSnapshot(snap)) println("LINE ${b.name} ${CatchChance.percent(b.chance)} (${b.chance})")
            // A save with no balls yet shows no line; the same battle with balls added shows what the player would see.
            fun ball(id: Int, n: Int) = ItemView(id, itemName(id), n, null, POCKET_POKE_BALLS)
            val withBalls = snap.copy(items = snap.items + listOf(ball(CatchRules.POKE_BALL, 5), ball(Gen4CatchRules.DUSK_BALL, 2)))
            for (b in CatchChance.forSnapshot(withBalls)) println("LINE+ ${b.name} x${b.count} ${CatchChance.percent(b.chance)}")
            // Every ball the game knows, bag or not, for the comparison with a calculator.
            val dex = snap.pokedex?.let { d -> PokedexSource.nationalOf(d.tables, read.species) in d.caught }
            val ids = (1..16) + when (read.family) {
                CatchFamily.HEARTGOLD -> (492..500).toList()
                CatchFamily.ORIGIN -> (492..500).toList() + listOf(683, 684)
                else -> emptyList()
            }
            val count = snap.pokedex?.caught?.count { it in 1..OriginCatchRules.DEX_LAST }
            for (id in ids) {
                val c = CatchChance.chance(id, read, dex, -1, count, false) ?: continue
                println("BALL ${itemName(id)} ${CatchChance.percent(c)} (${"%.6f".format(c)})")
            }
        } finally {
            originHeartGold = false
            diamondPearl = false
            OriginHeartGold.data = null
            NdsArt.names = null
            NdsArt.dir = null
            art.deleteRecursively()
        }
    }
}
