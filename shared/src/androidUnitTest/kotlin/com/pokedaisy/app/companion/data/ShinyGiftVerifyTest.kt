package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.Gen3BoxMon
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * The JVM half of scripts/verify_shiny_gifts.py (skipped unless it ran): SHINY ODDS on a gift, from headless dumps of the
 * game's own `givemon`. For each line of build/shiny-gifts/runs.tsv (key, game code, revision, ROM path):
 *
 *  - `before/` (the save on the field) and `given/` (30 frames after `givemon PIKACHU 5`): [ShinyOdds.Roller] with the
 *    config the Poller would pick, ticked on the first (what the player has), then twice on the second (the gift turns
 *    up, then decides), as on the device with the field up. Writes `shiny.txt` (the rewritten gift copied over party slot
 *    0, so it leads the battle) and `plain.txt` (the gift as the game made it, copied the same way).
 *  - `shiny/` and `plain/` (a wild battle started from those): party slot 0 still reads (checksum good, not a bad egg),
 *    shiny in one and not the other, and gBattleMons' player battler the same.
 *
 * Writes build/shiny-gifts/jvm.tsv (key, the gift's slot, rewritten, shiny run, plain run) for the script's report.
 */
class ShinyGiftVerifyTest {
    private val dir = File("../build/shiny-gifts")

    private fun configFor(code: String, rev: Int): NativeConfig? = when ("$code$rev") {
        "BPRE0" -> NATIVE_FIRERED_REV0
        "BPRE1" -> NATIVE_FIRERED_REV1
        "BPEE0" -> NATIVE_EMERALD_RETAIL
        else -> TelemetrySampler.otherRetailConfig(code, rev)
    }

    private class Ram(src: MemoryReader) : MemoryReader {
        val ewram: ByteArray = src.readCoreMemory(0x02000000L, 0x40000)
        val iwram: ByteArray = src.readCoreMemory(0x03000000L, 0x8000)
        private fun at(addr: Long) = if (addr >= 0x03000000L) iwram to (addr - 0x03000000L).toInt() else ewram to (addr - 0x02000000L).toInt()
        override fun readCoreMemory(addr: Long, size: Int): ByteArray { val (b, o) = at(addr); return b.copyOfRange(o, o + size) }
        fun write(addr: Long, bytes: ByteArray): Boolean { val (b, o) = at(addr); bytes.copyInto(b, o); return true }
    }

    private fun u32(b: ByteArray, o: Int) =
        (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun pokes(at: Long, bytes: ByteArray) =
        (bytes.indices step 4).joinToString("") { "poke32 0x%08X 0x%08X\n".format(at + it, u32(bytes, it)) }

    @Test fun `a gift turns shiny in every version checked`() {
        val tsv = File(dir, "runs.tsv")
        assumeTrue("run scripts/verify_shiny_gifts.py", tsv.isFile)
        val out = StringBuilder()
        for (line in tsv.readLines().filter { it.isNotBlank() }) {
            val (key, code, revText, romPath) = line.split("\t")
            val cfg = configFor(code, revText.toInt())
            if (cfg == null) { out.append("$key\tno config\n"); continue }
            val fireRed = code.startsWith("BPR") || code.startsWith("BPG")
            activeGame = if (fireRed) GameKind.FIRERED else GameKind.EMERALD
            romLanguage = cfg.language
            romGameCode = cfg.gameCode
            resetNativeBagCache()
            val target = ShinyOdds.targetFor(cfg.copy(shinyBelow = 8), fireRedFamily = fireRed, gifts = true)!!
            val row = mutableListOf(key)

            val before = File(dir, "$key/before")
            val given = File(dir, "$key/given")
            if (File(before, "ewram.bin").isFile && File(given, "ewram.bin").isFile) {
                var ram = Ram(FixtureMemoryReader.fromDir(before))
                val written = HashMap<Long, ByteArray>()
                val roller = ShinyOdds.Roller(target, Random(1)) { true }
                roller.tick(1, { a, n -> ram.readCoreMemory(a, n) }, { a, b -> ram.write(a, b) })
                ram = Ram(FixtureMemoryReader.fromDir(given))
                val plainRam = Ram(FixtureMemoryReader.fromDir(given))
                // The gift: the slot whose record the first dump didn't have.
                val beforeRam = Ram(FixtureMemoryReader.fromDir(before))
                val slot = (0 until PARTY_SIZE).firstOrNull { s ->
                    val a = target.playerParty + s * 100L
                    u32(ram.readCoreMemory(a, 4), 0) != 0L && !ram.readCoreMemory(a, 8).contentEquals(beforeRam.readCoreMemory(a, 8))
                }
                row += slot?.toString() ?: "none"
                val n = (0 until 2).sumOf {
                    roller.tick(1, { a, len -> ram.readCoreMemory(a, len) }, { a, b -> written[a] = b; ram.write(a, b) })
                }
                row += if (n > 0) "rewritten" else "not rewritten"
                if (slot != null) {
                    val at = target.playerParty + slot * 100L
                    File(dir, "$key/shiny.txt").writeText(pokes(target.playerParty, ram.readCoreMemory(at, 100)))
                    File(dir, "$key/plain.txt").writeText(pokes(target.playerParty, plainRam.readCoreMemory(at, 100)))
                }
            } else row += listOf("-", "-")

            val rom = RomFileReader.load(romPath)
            fun lead(run: String): String {
                val d = File(dir, "$key/$run")
                if (!File(d, "ewram.bin").isFile) return "-"
                val r = Ram(FixtureMemoryReader.fromDir(d))
                val rec = r.readCoreMemory(target.playerParty, 100)
                val mon = Gen3BoxMon.read(rec, 0)
                if (!mon.checksumOk || mon.isBadEgg) return "bad egg"
                if (mon.species != PIKACHU) return "species ${mon.species}"
                val party = if (shinyValue(mon.personality, mon.otId) < 8) "shiny" else "plain"
                val battler = rom?.let {
                    val t = readNativeTelemetry(it.withRam(FixtureMemoryReader.fromDir(d)), cfg.copy(shinyBelow = 8))
                    val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
                    if (me.species != PIKACHU) "battler ${me.species}" else if (me.shiny) "shiny" else "plain"
                } ?: "-"
                return "$party/$battler"
            }
            row += lead("shiny")
            row += lead("plain")
            out.append(row.joinToString("\t")).append('\n')
        }
        File(dir, "jvm.tsv").writeText(out.toString())
    }

    private companion object {
        const val PIKACHU = 25
    }
}
