package com.pokedaisy.app.companion.data

/**
 * The MISSIONS tab over an invented mission log: a small made-up ROM image in Unbound's record layout (Missions.kt),
 * read by the real [MissionLogs] and [RomMissionText], so no game's words are shown (the manual's rule) and no ROM is
 * needed. [mapsec] places the missions on the preview game's map (0: no place line, the manual's shot). Shared by
 * ui-preview (copied in by its prepSrc), the docs shot and the Paparazzi test.
 */
object InventedMissions {
    private const val BASE = 0x09F00000L
    private const val TABLE = BASE
    private const val RECORDS = BASE + 0x400
    private const val BLOCKS = BASE + 0x1000
    private const val TEXT = BASE + 0x4000
    private const val VARS = 0x02030000L

    private class Rom : MemoryReader {
        val bytes = ByteArray(0x10000)
        override fun readCoreMemory(addr: Long, size: Int): ByteArray =
            if (addr in BASE until BASE + bytes.size - size) bytes.copyOfRange((addr - BASE).toInt(), (addr - BASE).toInt() + size) else ByteArray(size)
        fun u8(a: Long, v: Int) { bytes[(a - BASE).toInt()] = v.toByte() }
        fun u16(a: Long, v: Int) { u8(a, v); u8(a + 1, v shr 8) }
        fun u32(a: Long, v: Long) { u16(a, v.toInt()); u16(a + 2, (v shr 16).toInt()) }
    }

    fun snapshot(base: SnapshotView, mapsec: Int = 0x58, lists: Boolean = false): SnapshotView = base.copy(missions = log(mapsec, lists))

    /** [lists]: the missions split into three lists under invented headings (a game like Rhythm, with several). */
    fun log(mapsec: Int, lists: Boolean = false): MissionLog {
        val rom = Rom()
        var text = TEXT
        fun str(s: String): Long {
            val at = text
            // The game's charset; FD 02 where a number goes (written as "#").
            val parts = s.split('#')
            parts.forEachIndexed { i, part ->
                val b = Gen3Text.encode(part) ?: error("not in the charset: $part")
                b.forEach { rom.u8(text++, it.toInt()) }
                if (i < parts.lastIndex) { rom.u8(text++, 0xFD); rom.u8(text++, 0x02) }
            }
            rom.u8(text++, 0xFF)
            return at
        }
        var block = BLOCKS
        data class Def(val name: String, val variable: Int, val at: IntArray, val kind: Int, val data: () -> Long, val place: Int)
        val defs = listOf(
            Def("A Daisy's Journey", 0x5011, intArrayOf(1, 0, 255), 5, { 0L }, mapsec),
            Def("Lost Lantern", 0x5020, intArrayOf(1, 0, 2), 0,
                { str("The lighthouse keeper dropped his lantern somewhere on the beach. Find it and bring it back!") }, mapsec),
            Def("Seed Collector", 0x5021, intArrayOf(1, 0, 2), 4, {
                val at = block
                rom.u32(at, str("Find the six rare seeds hidden around the region and plant them in the garden."))
                val items = listOf("Sunny Seed" to "Found under the old well.", "Moon Seed" to "Found in a hollow tree.",
                    "Rain Seed" to "", "Wind Seed" to "", "Frost Seed" to "", "Ember Seed" to "")
                items.forEachIndexed { i, (n, t) ->
                    val e = at + 4 + 16L * i
                    rom.u32(e, str(n)); rom.u32(e + 4, str(t.ifEmpty { "A seed." })); rom.u16(e + 8, 0x900 + i)
                }
                block += 4 + 16L * (items.size + 1)
                at
            }, mapsec),
            Def("Long Walk", 0x5022, intArrayOf(1, 0, 2), 2, {
                val at = block
                rom.u32(at, 5); rom.u32(at + 4, 5000); rom.u32(at + 8, str("Walk # steps with a happy partner to earn a prize."))
                block += 12
                at
            }, mapsec),
            Def("Bakery Run", 0x5023, intArrayOf(1, 2, 3), 0, { str("Bring three fresh rolls to the baker before they get cold.") }, mapsec),
            Def("Garden Helper", 0x5024, intArrayOf(1, 0, 2), 0, { str("Water the flower beds by the town square.") }, mapsec),
            Def("Night Owl", 0x5025, intArrayOf(1, 0, 2), 0, { str("Spot the owl that only comes out after dark.") }, mapsec),
        )
        defs.forEachIndexed { i, d ->
            val r = RECORDS + 16L * i
            rom.u32(TABLE + 4L * i, r)
            rom.u32(r, str(d.name)); rom.u16(r + 4, d.variable)
            rom.u8(r + 6, d.at[0]); rom.u8(r + 7, d.at[1]); rom.u8(r + 8, d.at[2])
            rom.u8(r + 10, d.place); rom.u8(r + 11, d.kind); rom.u32(r + 12, d.data())
        }
        val reward = str("Return to # to receive your reward!")
        val remaining = str("Remaining: ")
        val story = str("Head to the cove and talk to the lighthouse keeper!")
        val t = MissionTable(
            table = TABLE, maxCount = defs.size, flagsAddr = VARS - 0x200, flagsFirst = 0x900, flagsCount = 0x1000,
            varsAddr = VARS, varsFirst = 0x5000, varsCount = 0x200, lowFlagsOff = 0, lowVarsOff = 0, gameStatsOff = 0,
            caughtOff = 0, rivalNameOff = 0, remainingText = remaining, rewardText = reward,
            storyFn = 0, varGet = 0, flagGet = 0,
        )
        // The save: the story under way, Lost Lantern and Seed Collector (two seeds) and Long Walk going, Bakery Run's
        // reward waiting, the last two done.
        val vars = ByteArray(0x400).also { v ->
            fun set(id: Int, x: Int) { v[(id - 0x5000) * 2] = x.toByte() }
            set(0x5011, 14); set(0x5020, 1); set(0x5021, 1); set(0x5022, 1); set(0x5023, 2); set(0x5024, 2); set(0x5025, 2)
        }
        val flags = ByteArray(0x200).also { it[0] = 0b11 }
        val stats = ByteArray(64 * 4).also { it[5 * 4] = 0xB0.toByte(); it[5 * 4 + 1] = 0x0E } // 3760 steps
        val save = MissionSave(t, ByteArray(0x120), ByteArray(0x200), flags, vars, stats, 0L, ByteArray(125))
        RomMissionText.source = rom
        RomMissionText.clear()
        val log = MissionLogs.read(rom, t, save) { it } ?: error("the preview's log didn't read")
        if (lists) {
            val heads = listOf(str("Town Errands"), str("Daily Chores"), str("Big Hunts"))
            return log.copy(
                story = null, storyLine = null, table = t.copy(categoryNames = heads),
                missions = log.missions.mapIndexed { i, m -> m.copy(category = i % 3) },
            )
        }
        return log.copy(storyLine = StoryLine(story, mapsec))
    }
}
