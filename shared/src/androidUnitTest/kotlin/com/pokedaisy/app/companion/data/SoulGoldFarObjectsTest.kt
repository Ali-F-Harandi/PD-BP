package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** EXPAND's own SoulGold numbers (pk_wide.c's FAR_OBJECTS, pk_wide_games.h's rows) against the companion's. */
class SoulGoldFarObjectsTest {
    private fun cpp(name: String) =
        listOf(File("../shared/src/commonMain/cpp/$name"), File("src/commonMain/cpp/$name")).first { it.isFile }.readText()

    /** crc to the row's addresses. */
    private val rows = Regex("""\{ 0x([0-9a-f]{8}), PK_WIDE_FAMILY_\w+, \{ (.*?) \} \},\s+// SoulGold """).findAll(cpp("pk_wide_games.h"))
        .associate { m -> m.groupValues[1] to m.groupValues[2].split(", ").map { java.lang.Long.decode(it) } }

    private val far = Regex("""\{ 0x([0-9A-F]{8}), (\w+), (\w+) \},""")
        .findAll(cpp("pk_wide.c").substringAfter("FAR_OBJECTS[] = {").substringBefore("};"))
        .associate { m -> m.groupValues[1].toLong(16) to (java.lang.Long.decode(m.groupValues[2]) to java.lang.Long.decode(m.groupValues[3])) }

    private val slots = cpp("pk_wide.h").substringAfter("enum {").substringBefore("PK_WIDE_ADDRS,")
        .let { Regex("""^\s+PK_WIDE_([A-Z0-9_]+),""", RegexOption.MULTILINE).findAll(it).map { m -> m.groupValues[1] }.toList() }

    @Test
    fun `every build reads its flags and vars where the companion does`() {
        assertEquals(6, rows.size)
        val at = slots.indexOf("SB1_OFFSETS")
        for ((crc, a) in rows) {
            assertEquals(crc, TRAINER_CARD_SOULGOLD.varsOff, a[at] shr 16)
            assertEquals(crc, TRAINER_CARD_SOULGOLD.flagsOff, (a[at] and 0xFFFF) + 0x600)
        }
    }

    @Test
    fun `every build has its far objects, their records in gSpeciesInfo`() {
        val at = slots.indexOf("OBJ_GFX_INFO")
        assertEquals(far.keys, rows.values.map { it[at] }.toSet())
        // overworldData is 0x54 past iconSprite; v1.1.4's shorter entries aren't checked, so it has none.
        val configs = listOf(NATIVE_SOULGOLD_V1_2, NATIVE_SOULGOLD_V1_2B, NATIVE_SOULGOLD_V1_2C, NATIVE_SOULGOLD_V1_2_1)
        val known = far.values.filter { it.first != 0L }
        assertEquals(configs.map { it.monIconTable + 0x54 to it.monIconStride.toLong() }.toSet(), known.toSet())
        assertTrue(far.values.single { it.first == 0L }.second == 0L)
    }
}
