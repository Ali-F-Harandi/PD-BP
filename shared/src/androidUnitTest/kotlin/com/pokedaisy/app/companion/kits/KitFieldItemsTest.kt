package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.FIELD_ITEMS_EMERALD
import com.pokedaisy.app.companion.data.FIELD_ITEMS_EPSILON_EMERALD_V1_0_5
import com.pokedaisy.app.companion.data.FIELD_ITEMS_FIRERED_REV1
import com.pokedaisy.app.companion.data.FIELD_ITEMS_PORTS
import com.pokedaisy.app.companion.data.FieldItemFns
import com.pokedaisy.app.companion.data.KIT_BASE_KEYS
import com.pokedaisy.app.companion.data.PC_EMERALD
import com.pokedaisy.app.companion.data.fieldItemsFor
import com.pokedaisy.app.companion.data.kitBaseConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * A kit's own PC anywhere / FLY / bag USE tables (`[config.fieldItems]`, KitFieldChecks): the app's own tables all pass
 * the checks a kit's must, a kit spells one out the way the app's configs do (Epsilon Emerald v1.0.5's, from v1.0's), and
 * one that isn't whole or points outside the GBA's memory is refused.
 */
class KitFieldItemsTest {
    private fun kit(config: String) = """
        format = 1

        [kit]
        id = 'someone.test'
        name = 'Test'
        author = 'Someone'
        version = 1

        [game]
        title = 'A Game'
        engine = 'emerald'
        sha1 = 'aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'
    """.trimIndent() + "\n\n" + config.trimIndent() + "\n"

    private fun refused(config: String, why: String) {
        try {
            GameKits.read(kit(config), official = false)
            fail("taken:\n$config")
        } catch (e: KitError) {
            assertTrue("$why: ${e.message}", e.message.orEmpty().contains(why))
        }
    }

    @Test
    fun theAppsOwnTablesPassAKitsChecks() {
        val tables = LinkedHashMap<String, FieldItemFns>()
        for (key in KIT_BASE_KEYS) kitBaseConfig(key)?.fieldItems?.let { tables["config $key"] = it }
        for ((code, rev) in listOf("BPRE" to 1, "BPGE" to 0, "BPGE" to 1, "BPEE" to 0, "AXVE" to 1, "AXPE" to 1))
            fieldItemsFor(code, rev)?.let { tables["$code$rev"] = it }
        FIELD_ITEMS_PORTS.forEach { (k, v) -> tables["port $k"] = v }
        val failures = tables.mapNotNull { (name, t) ->
            runCatching { KitFieldChecks.check(t, "fieldItems") }.exceptionOrNull()?.let { "$name: ${it.message}" }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
        assertTrue("${tables.size} tables", tables.size > 40)
    }

    @Test
    fun aKitMovesTheTablesItsGameMoved() {
        val k = GameKits.read(kit("""
            [config]
            base = 'emerald'

            [config.fieldItems]
            base = 'FIELD_ITEMS_EMERALD'
            items = 0x09A00000

            [config.fieldItems.pc]
            base = 'PC_EMERALD'
            specials = 0x09A10000
        """), official = false)
        assertEquals(FIELD_ITEMS_EMERALD.copy(items = 0x09A00000L, pc = PC_EMERALD.copy(specials = 0x09A10000L)), k.config!!.fieldItems)
    }

    /** Epsilon Emerald v1.0.5's table as a kit would write it on v1.0's: every function it moved, with their CRCs. */
    @Test
    fun aRebuiltHacksTableSpelledOutIsTheAppsOwn() {
        val k = GameKits.read(kit("""
            [config]
            base = 'epsilon_emerald_v1_0_4'

            [config.fieldItems]
            base = 'FIELD_ITEMS_EPSILON_EMERALD'
            varGet = 0x088CC360
            varSet = 0x088CC398
            fieldControlsLocked = 0x088C6BA0

            [config.fieldItems.party]
            getMonData = 0x0888CDE8
            setMonData = 0x0888D8D0
            codeCrcs = [0xDC02AE53, 0x6596E572]

            [config.fieldItems.pc]
            setupScript = 0x088C6C2C
            special = 63
            specials = 0x08A4A7D0
            pcFn = 0x0890055D
            codeCrcs = [0x794EBC3D, 0x7241993F]

            [config.fieldItems.fly]
            flagGet = 0x088CC4AC
            setUpFieldMoveFly = 0x08A139EC
            getMapsecType = 0x0896B550
            fadeScreen = 0x088DC5E4
            lockControls = 0x088C6B88
            unlockControls = 0x088C6B94
            destinations = 0x090245D0
            partyMenuSlotId = 0x0203DE49
            codeCrcs = [0xC3EAF912, 0x4942611E, 0x09F347BC, 0xCE0E8C28, 0xB9FB85A7, 0xB037C8AF, 0xB515CAC6, 0x2F1D18CA, 0x40CC6B03]

            [config.fieldItems.fly.healWarp]
            toHealLocation = 0x088AC428
            toMapWarp = 0x088AC384
            returnToField = 0x088E8B28
        """), official = false)
        assertEquals(FIELD_ITEMS_EPSILON_EMERALD_V1_0_5, k.config!!.fieldItems)
    }

    @Test
    fun tablesThatArentWholeAreRefused() {
        val base = "[config]\nbase = 'firered_rev1'\n\n"
        // A function with no CRC: the start's check would pair them and skip it.
        refused(base + "[config.fieldItems]\nbase = 'FIELD_ITEMS_FIRERED_REV1'\ncodeCrcs = [0xE6DE47BA, 0x6E7CC2BE]", "codeCrcs")
        // A function outside the cart's ROM.
        refused(base + "[config.fieldItems]\nbase = 'FIELD_ITEMS_FIRERED_REV1'\nvarGet = 0x02000000", "ROM")
        // The party's scratch bytes in ROM: the app writes there.
        refused(base + "[config.fieldItems]\nbase = 'FIELD_ITEMS_FIRERED_REV1'\n\n[config.fieldItems.party]\nscratch = 0x08000000", "scratch")
        // A special past any table's end.
        refused(base + "[config.fieldItems]\nbase = 'FIELD_ITEMS_FIRERED_REV1'\n\n[config.fieldItems.pc]\nspecial = 5000", "special")
        // The Fly list's length.
        refused(base + "[config.fieldItems]\nbase = 'FIELD_ITEMS_FIRERED_REV1'\n\n[config.fieldItems.fly]\ncount = 0", "count")
        // A whole table with no base needs every field.
        refused(base + "[config.fieldItems]\nvarGet = 0x0806E57C", "must be set")
        // And the base one is fine.
        GameKits.read(kit(base + "[config.fieldItems]\nbase = 'FIELD_ITEMS_FIRERED_REV1'"), official = false).also {
            assertEquals(FIELD_ITEMS_FIRERED_REV1, it.config!!.fieldItems)
        }
    }
}
