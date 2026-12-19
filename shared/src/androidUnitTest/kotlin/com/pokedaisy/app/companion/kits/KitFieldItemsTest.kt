package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.FIELD_ITEMS_EMERALD
import com.pokedaisy.app.companion.data.FIELD_ITEMS_EPSILON_EMERALD_V1_0_5
import com.pokedaisy.app.companion.data.FIELD_ITEMS_FIRERED_REV1
import com.pokedaisy.app.companion.data.FIELD_ITEMS_PORTS
import com.pokedaisy.app.companion.data.FLASH_EMERALD
import com.pokedaisy.app.companion.data.FLASH_PORTS
import com.pokedaisy.app.companion.data.FieldItemFns
import com.pokedaisy.app.companion.data.KIT_BASE_KEYS
import com.pokedaisy.app.companion.data.PC_EMERALD
import com.pokedaisy.app.companion.data.TM_EMERALD
import com.pokedaisy.app.companion.data.TM_EMERALD_LEGACY
import com.pokedaisy.app.companion.data.TM_PORTS
import com.pokedaisy.app.companion.data.TRADE_EVO_EMERALD
import com.pokedaisy.app.companion.data.TRADE_EVO_PORTS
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
        // The TM screen's, FLASH's and TRADE EVOS': a kit's game has them beside the bag's (the app's own are picked by game).
        TM_PORTS.forEach { (k, v) -> tables["TM $k"] = FIELD_ITEMS_EMERALD.copy(tm = v) }
        FLASH_PORTS.forEach { (k, v) -> tables["FLASH $k"] = FIELD_ITEMS_EMERALD.copy(flash = v) }
        TRADE_EVO_PORTS.forEach { (k, v) -> tables["TRADE EVOS $k"] = FIELD_ITEMS_EMERALD.copy(tradeEvo = v) }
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
            checkBagHasItem = 0x089112A4
            removeBagItem = 0x08911AC8
            fieldControlsLocked = 0x088C6BA0
            items = 0x08FF56C0

            [config.fieldItems.party]
            getMonData = 0x0888CDE8
            setMonData = 0x0888D8D0
            itemEffect = 0x0888F294
            addBagItem = 0x089115E0
            codeCrcs = [0xDC02AE53, 0x6596E572, 0xEADAC6C9, 0x2504D6DB]
            useFuncs = [0x0893F9A8, 0x0893FA34, 0x0893FA50, 0x0893FBFC]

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
    fun theTmScreenFlashAndTradeEvosAreAKitsToo() {
        val base = "[config]\nbase = 'emerald'\n\n[config.fieldItems]\nbase = 'FIELD_ITEMS_EMERALD'\n\n"
        val plain = GameKits.read(kit(base), official = false).config!!.fieldItems!!
        assertEquals(listOf(null, null, null), listOf(plain.tm, plain.flash, plain.tradeEvo))
        // Named, or spelled out over one the app has (Emerald Legacy's TM screen, written from retail's).
        val l = TM_EMERALD_LEGACY
        fun hex(v: Long) = "0x" + v.toString(16)
        val named = GameKits.read(kit(base.trimEnd() + "\nflash = 'FLASH_EMERALD'\ntradeEvo = 'TRADE_EVO_EMERALD'\n\n" + """
            [config.fieldItems.tm]
            base = 'TM_EMERALD'
            specialVarItemId = ${hex(l.specialVarItemId)}
            itemUseCb = ${hex(l.itemUseCb)}
            itemUseCbTmhm = ${hex(l.itemUseCbTmhm)}
            showPartyMenuForItemUse = ${hex(l.showPartyMenuForItemUse)}
            partyMenu = ${hex(l.partyMenu)}
            initPartyMenu = ${hex(l.initPartyMenu)}
            mainCallback2 = ${hex(l.mainCallback2)}
            setMainCallback2 = ${hex(l.setMainCallback2)}
            returnToField = ${hex(l.returnToField)}
            cleanupOverworld = ${hex(l.cleanupOverworld)}
            fadeScreen = ${hex(l.fadeScreen)}
            lockControls = ${hex(l.lockControls)}
            unlockControls = ${hex(l.unlockControls)}
            codeCrcs = [${l.codeCrcs.joinToString { hex(it) }}]
        """.trimIndent()), official = false).config!!.fieldItems!!
        assertEquals(TM_EMERALD_LEGACY, named.tm)
        assertEquals(FLASH_EMERALD, named.flash)
        assertEquals(TRADE_EVO_EMERALD, named.tradeEvo)
        assertEquals(TM_EMERALD, GameKits.read(kit(base + "[config.fieldItems.tm]\nbase = 'TM_EMERALD'"), official = false).config!!.fieldItems!!.tm)

        refused(base + "[config.fieldItems.tm]\nbase = 'TM_EMERALD'\npartyMenu = 0x08000000", "partyMenu")
        refused(base + "[config.fieldItems.tm]\nbase = 'TM_EMERALD'\nlastHm = 4000", "256 items")
        refused(base + "[config.fieldItems.flash]\nbase = 'FLASH_EMERALD'\nfieldCallbacks = []\ncodeCrcs = [1, 2]", "fieldCallbacks")
        refused(base + "[config.fieldItems.flash]\nbase = 'FLASH_EMERALD'\nbadgeFn = 0x08001000", "badgeFn")
        refused(base + "[config.fieldItems.tradeEvo]\nbase = 'TRADE_EVO_EMERALD'\nafterEvolution = 0x08001000", "afterEvolution")
        refused(base + "[config.fieldItems.tradeEvo]\nbase = 'TRADE_EVO_EMERALD'\ncodeCrcs = [1, 2]", "codeCrcs")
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
