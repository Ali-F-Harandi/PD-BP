package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Origin HeartGold (OriginHeartGold): HeartGold's reader over its grown save, on a new game played headless (the
 * origin_heartgold fixture's README), and its tables read from the cart (skips without the ROM: `-DromDir=`'s ../nds/).
 */
class OriginHeartGoldTest {
    private val rom = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon Origin HeartGold (v4.0.3) (EN 1.0.0-rc8).nds")

    private fun read(): Telemetry {
        activeGame = GameKind.HEARTGOLD
        originHeartGold = true
        romLanguage = 'E'
        romGameCode = OriginHeartGold.CODE
        return readGen4Telemetry(FixtureMemoryReader.load("origin_heartgold"), GEN4_ORIGIN_HEARTGOLD)
    }

    @After
    fun reset() {
        originHeartGold = false
        OriginHeartGold.data = null
        NdsArt.names = null
        NdsArt.dir = null
        romGameCode = ""
    }

    // Origin Heart Gold EX passes the build's check with its chart elsewhere: what lies at the known offset showed a move as
    // "57x" (PD-WM3DKV).
    @Test
    fun `type chart - only a real one is read, wherever the overlay has it`() {
        val normal = byteArrayOf(4, 4, 4, 4, 4, 2, 4, 0, 2)
        val chart = ByteArray(18 * 18) { 4 }.also { normal.copyInto(it) }
        chart[2 * 18 + 1] = 8   // Flying on Fighting
        val want = mapOf(5 to 50, 7 to 0, 8 to 50, 201 to 200)
        assertEquals(want, OriginHeartGold.typeChart(chart))
        assertNull(OriginHeartGold.typeChart(chart.copyOf().also { it[2 * 18 + 1] = 0xE4.toByte() }))
        assertNull(OriginHeartGold.typeChart(ByteArray(18 * 18) { it.toByte() }))
        assertNull(OriginHeartGold.typeChart(chart.copyOf(100)))
        val overlay = ByteArray(0x1000) { (it * 7).toByte() }.also { chart.copyInto(it, 0x346) }
        assertEquals(want, OriginHeartGold.findTypeChart(overlay))
        assertNull(OriginHeartGold.findTypeChart(ByteArray(0x1000) { 4 }))
    }

    // BATTLE BUTTONS steer Origin's panels from this state; the words are a headless wild battle's (manager, its UI object,
    // the touch controller and its handler), with the handler each panel ran.
    @Test
    fun `battle input - which panel waits`() {
        val b = GEN4_ORIGIN_HEARTGOLD.managedBattle!!
        fun state(panel: Long, handler: Long = 0x0220368D, manager: Long = 0x022C0F78): Int {
            val words = mapOf(
                b.managerPtr to manager,
                0x022C0F78L + b.offPanels to 0x0230CB20L,
                0x022C0F78L + b.offBattleUi to 0x0230E4F4L,
                0x0230E4F4L + b.offUiHandler to handler,
                0x0230CB20L + b.offPanelFn to panel,
            )
            val r = object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { i ->
                    val a = addr + i
                    ((words[a and 3L.inv()] ?: 0L) shr (8 * (a and 3L).toInt())).toByte()
                }
            }
            return readManagedBattleInput(r, b)
        }
        assertEquals(BATTLE_INPUT_ACTION_SELECT, state(ORIGIN_COMMANDS_FN))
        assertEquals(BATTLE_INPUT_MOVE_SELECT, state(ORIGIN_MOVES_FN))
        // The bag and the party share a panel id, so the bag read as the party.
        assertEquals(BATTLE_INPUT_BAG_OPEN, state(ORIGIN_BAG_FN))
        assertEquals(BATTLE_INPUT_PARTY_OPEN, state(ORIGIN_PARTY_FN))
        // Between two panels (the turn's end runs one more before the commands').
        assertEquals(BATTLE_INPUT_BUSY, state(0x02203099))
        // The turn playing out: no handler.
        assertEquals(BATTLE_INPUT_BUSY, state(ORIGIN_COMMANDS_FN, handler = 0))
        // Out of a battle the manager pointer is cleared.
        assertEquals(BATTLE_INPUT_NONE, state(ORIGIN_COMMANDS_FN, manager = 0))
    }

    // The touch menu's words as a headless trainer battle had them on the frames around the first tap the game took.
    @Test
    fun `a panel takes taps once its slide is over`() {
        val b = GEN4_ORIGIN_HEARTGOLD.managedBattle!!
        fun takes(wait: Long, marks: Long, menu: Long = 0x022E8ADC): Boolean {
            val words = mapOf(b.touchMenuPtr to menu, menu + 0x1A4 to wait, menu + 0x1B0 to marks)
            return managedPanelTakesTaps(object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { i ->
                    val a = addr + i
                    ((words[a and 3L.inv()] ?: 0L) shr (8 * (a and 3L).toInt())).toByte()
                }
            }, b)
        }
        assertFalse(takes(wait = 0x022147AD, marks = 0x10000))
        assertTrue(takes(wait = 0x022147AD, marks = 0x10100))
        // The panel before it left its mark set.
        assertFalse(takes(wait = 0, marks = 0x10100))
        assertFalse(takes(wait = 0, marks = 0, menu = 0))
    }

    // Origin's party records keep their pre-battle HP, its battle objects sit in the battle's order, and its party screen
    // takes HP from the second set of them.
    @Test
    fun `battle HP and status come from the battle objects`() {
        val b = GEN4_ORIGIN_HEARTGOLD.managedBattle!!
        val mem = HashMap<Long, Byte>()
        fun put(addr: Long, value: Long, size: Int = 4) = repeat(size) { mem[addr + it] = (value shr (8 * it)).toByte() }
        val fs = 0x02200000L
        val pm = 0x02201000L
        val child = 0x02202000L
        val mgr = 0x02203000L
        val party = 0x02204000L
        put(b.fieldSystemPtr, fs)
        put(fs, pm)
        put(pm + 4, child)
        put(child, 0x1234)
        put(b.battleTemplate, 0x1234)
        put(b.managerPtr, mgr)
        put(mgr + b.offParties, party)
        fun obj(at: Int, record: Int, hp: Int, paralysed: Boolean) {
            val o = 0x02210000L + at * 0x400
            val rec = party + 8 + record * GEN4_MON_SIZE
            put(mgr + b.offPlayerObjs + at * 4, o)
            put(rec, 100L + record)
            put(o + b.objSpecies, 25, 2)
            put(o + b.objRecord, rec)
            put(o + b.objHp, 112, 2)
            put(o + b.objMaxHp, 112, 2)
            put(o + b.objLevel, 30, 1)
            if (paralysed) put(o + b.objConditions, 1)
            val second = 0x02220000L + at * 0x400
            val copy = 0x02208000L + record * GEN4_MON_SIZE
            put(mgr + b.offCatchPlayerObjs + at * 4, second)
            put(copy, 100L + record)
            put(second + b.objSpecies, 25, 2)
            put(second + b.objRecord, copy)
            put(second + b.objHp, hp.toLong(), 2)
            put(second + b.objMaxHp, 112, 2)
        }
        obj(at = 0, record = 1, hp = 110, paralysed = true)
        obj(at = 1, record = 0, hp = 1, paralysed = false)
        val r = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { mem[addr + it] ?: 0 }
        }
        val saved = List(2) { Mon(species = 25, level = 30, hp = 112, maxHp = 112, status = 0, moves = IntArray(4), pp = IntArray(4), personality = 100L + it) }
        val now = saved.withManagedBattle(readManagedBattle(r, b, GEN4_ORIGIN_HEARTGOLD)!!.own)
        assertEquals(listOf(1, 110), now.map { it.hp })
        assertEquals(listOf(0L, 0x40L), now.map { it.status })
    }

    // The target screen showed the player's own second Pokemon in a computer partner's place, and no second foe when the
    // first of two trainers had a single Pokemon.
    @Test
    fun `a second Pokemon out is its own trainer's where there is one`() {
        val b = GEN4_ORIGIN_HEARTGOLD.managedBattle!!
        fun battle(type: Long, player: List<Int>, foe: List<Int>, partner: List<Int> = emptyList(), foe2: List<Int> = emptyList()): Gen4BattleRead {
            val mem = HashMap<Long, Byte>()
            fun put(addr: Long, value: Long, size: Int = 4) = repeat(size) { mem[addr + it] = (value shr (8 * it)).toByte() }
            val mgr = 0x02203000L
            put(b.fieldSystemPtr, 0x02200000)
            put(0x02200000, 0x02201000)
            put(0x02201004, 0x02202000)
            put(0x02202000, 0x1234)
            put(b.battleTemplate, 0x1234)
            put(b.managerPtr, mgr)
            put(mgr + b.offSetup, 0x02204000)
            put(0x02204000, type)
            listOf(player to b.offPlayerObjs, foe to b.offFoeObjs, partner to b.offPartnerObjs, foe2 to b.offFoe2Objs)
                .forEachIndexed { group, (team, objs) ->
                    put(mgr + objs + 0x18, team.size.toLong())
                    team.forEachIndexed { i, species ->
                        val o = 0x02210000L + group * 0x4000 + i * 0x400
                        put(mgr + objs + i * 4, o)
                        put(o + b.objSpecies, species.toLong(), 2)
                    }
                }
            val r = object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { mem[addr + it] ?: 0 }
            }
            return readManagedBattle(r, b, GEN4_ORIGIN_HEARTGOLD)!!
        }
        fun Gen4BattleRead.species() = mons.map { it.species }
        val mine = listOf(197, 25)
        // Types as headless: 0x4B with a partner, 0x13 against two trainers, 3 against one.
        assertEquals(listOf(197, 306, 121, 332), battle(0x4B, mine, listOf(306), listOf(121), listOf(332)).species())
        assertEquals(listOf(197, 306, 121, 332), battle(0x4B, mine, listOf(306, 40), listOf(121, 94), listOf(332, 19)).species())
        assertEquals(listOf(197, 306, 25, 332), battle(0x13, mine, listOf(306, 40), foe2 = listOf(332)).species())
        assertEquals(listOf(197, 306, 25, 40), battle(3, mine, listOf(306, 40)).species())
        assertEquals(listOf(197, 306, 25, 0), battle(3, mine, listOf(306)).species())
        assertEquals(listOf(197, 306, 0, 0), battle(1, mine, listOf(306, 40)).species())
    }

    // Origin runs as HEARTGOLD, so a GameKind set alone would offer REUSABLE TMS there, which has nothing to patch.
    @Test
    fun `its TMs are built in, but not retail HeartGold's`() {
        activeGame = GameKind.HEARTGOLD
        assertFalse(ReusableTms.builtIn)
        originHeartGold = true
        assertTrue(ReusableTms.builtIn)
    }

    @Test
    fun `party - species past 493 and a form's own id`() {
        val t = read()
        assertFalse(t.inBattle)
        assertEquals(listOf(155, 700, 25, 1028, 445, 887), t.party.map { it.species })
        assertEquals(listOf(12, 20, 9, 30, 40, 35), t.party.map { it.level })
        assertEquals(listOf(32 to 32, 73 to 73, 28 to 28, 92 to 92, 139 to 139, 117 to 117), t.party.map { it.hp to it.maxHp })
        assertEquals(234, t.party[1].heldItem)
        assertEquals(listOf(33, 43, 108, 52), t.party[0].moves.toList())
    }

    private fun names(places: List<String>) = NdsArt.Names(emptyList(), emptyList(), emptyList(), places, 'E')

    private fun data(placeIds: IntArray, worldMap: Map<Int, Pair<Int, Int>> = emptyMap()) = OriginHeartGold.Data(
        emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), IntArray(0), IntArray(0),
        CartMapHeaders(placeIds, emptySet(), worldMap),
    )

    /** RAM holding only a save pointer and the save's map header, all an indoor Pokégear position needs. */
    private fun indoors(cfg: Gen4Config, header: Int): (Long, Int) -> ByteArray = { addr, len ->
        val v = when (addr) {
            cfg.saveDataPtr -> 0x02200000
            0x02200000L + cfg.bodyOff + cfg.locationOff -> header
            else -> 0
        }
        ByteArray(len) { if (it < 4) (v ushr (it * 8)).toByte() else 0 }
    }

    // The same reused headers put the player at HeartGold's spot: Lavender Town's tower drew them in Violet City.
    @Test
    fun `pokegear - an indoor header is placed by the cart's own table`() {
        OriginHeartGold.data = data(IntArray(540), mapOf(155 to (44 to 7)))
        assertEquals(44 to 7, gen4PokegearBlock(indoors(GEN4_ORIGIN_HEARTGOLD, 155), GEN4_ORIGIN_HEARTGOLD))
        for (retail in listOf(GEN4_HEARTGOLD_US, GEN4_SOULSILVER_US)) assertEquals(15 to 7, gen4PokegearBlock(indoors(retail, 155), retail))
    }

    @Test
    fun `pokegear - no position until the cart is read`() {
        assertNull(gen4PokegearBlock(indoors(GEN4_ORIGIN_HEARTGOLD, 155), GEN4_ORIGIN_HEARTGOLD))
    }

    @Test
    fun `map headers - place, main matrix and Pokegear block`() {
        val raw = ByteArray(540 * 24)
        fun u16(at: Int, v: Int) { raw[at] = v.toByte(); raw[at + 1] = (v shr 8).toByte() }
        u16(155 * 24 + 2, (7 shl 10) or (44 shl 4) or 0xF)
        u16(155 * 24 + 4, 3)
        raw[155 * 24 + 0x12] = 142.toByte()
        u16(156 * 24 + 4, 3)
        val h = OriginHeartGold.mapHeaders(raw)
        assertEquals(142, h.placeIds[155])
        assertEquals(mapOf(155 to (44 to 7)), h.worldMap)
        assertEquals((0 until 540).toSet() - setOf(155, 156), h.mainMatrixHeaders)
    }

    // Origin gave 54 of HeartGold's map headers other places: Lavender Town's tower (155) read as SPROUT TOWER.
    @Test
    fun `place - a header is named by the cart's own table`() {
        val places = MutableList(235) { "" }.also { it[142] = "Lavender Town"; it[204] = "Sprout Tower" }
        NdsArt.names = names(places)
        OriginHeartGold.data = data(IntArray(540).also { it[155] = 142 })
        assertEquals("Lavender Town", GEN4_ORIGIN_HEARTGOLD.placeName(155))
        for (retail in listOf(GEN4_HEARTGOLD_US, GEN4_SOULSILVER_US)) assertEquals("Sprout Tower", retail.placeName(155))
    }

    @Test
    fun `place - none until the cart is read, rather than HeartGold's`() {
        assertNull(GEN4_ORIGIN_HEARTGOLD.placeName(155))
        OriginHeartGold.data = data(IntArray(540).also { it[155] = 142 })
        assertNull(GEN4_ORIGIN_HEARTGOLD.placeName(155))
    }

    @Test
    fun `save - money, the place and the bag's pockets (151 TM slots)`() {
        NdsArt.names = names(List(139) { if (it == 138) "Pallet Town" else "" })
        OriginHeartGold.data = data(IntArray(540).also { it[49] = 138 })
        val t = read()
        assertEquals(3000L, t.money)
        assertEquals(49, t.mapNum)
        assertEquals("Pallet Town", t.mapSecName)
        assertEquals(1033 to 364, t.x to t.y)
        assertEquals(0, t.repelSteps)
        fun pocket(p: Int) = t.items.filter { it.pocket == p }.map { it.itemId to it.quantity }
        assertEquals(listOf(744 to 1, 450 to 1), pocket(POCKET_KEY_ITEMS))
        assertEquals(listOf(328 to 1), pocket(POCKET_TM_HM))
        assertEquals(listOf(137 to 1), pocket(POCKET_MAIL))
        assertEquals(listOf(17 to 5, 780 to 1, 26 to 4), pocket(POCKET_MEDICINE))
        assertEquals(listOf(155 to 3), pocket(POCKET_BERRIES))
        assertEquals(listOf(4 to 10, 1 to 1), pocket(POCKET_POKE_BALLS))
        assertEquals(listOf(55 to 2), pocket(POCKET_BATTLE_ITEMS))
        // The Pokédex's wider flag arrays: the five given by GiveMon (a form's own id, 1028, sets no bit), past 493 too.
        val dex = t.pokedex!!
        assertEquals(setOf(25, 155, 445, 700, 887), dex.caught)
        assertEquals(setOf(25, 155, 445, 700, 887), dex.seen)
        assertEquals(1025, dex.tables.nationalCount)
    }

    private fun battle(fixture: String): Telemetry {
        activeGame = GameKind.HEARTGOLD
        originHeartGold = true
        return readGen4Telemetry(FixtureMemoryReader.load(fixture), GEN4_ORIGIN_HEARTGOLD)
    }

    @Test
    fun `battle - its own engine's objects, after a switch and Agility`() {
        val t = battle("origin_heartgold_battle")
        assertTrue(t.inBattle)
        assertFalse(t.isDoubleBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        // DRAGAPULT (switched in: its object first now) with AGILITY's Speed +2; PIDGEY Lv50.
        assertEquals(887 to 35, me.species to me.level)
        assertEquals(80 to 117, me.hp to me.maxHp)                                    // after PIDGEY's hits
        assertEquals(16 to 7, me.type1 to me.type2)
        assertEquals(listOf(83, 68, 112, 79, 74), me.stats!!.toList())            // Atk, Def, Speed, Sp. Atk, Sp. Def
        assertEquals(listOf(6, 6, 8, 6, 6, 6, 6), me.statStages!!.toList())
        assertEquals(listOf(372, 506, 97, 458), me.moves.toList())
        assertEquals(16 to 50, foe.species to foe.level)
        assertEquals(0 to 2, foe.type1 to foe.type2)                                 // Normal / Flying
        assertEquals(77, foe.ability)                                                // Tangled Feet
        assertEquals(listOf(16), t.battleFoes.map { it.species })
        assertEquals(emptyList<Mon>(), t.enemyParty)                                 // a wild one: no FOE TEAM
        assertEquals(false, t.isTrainerBattle)
        assertEquals(BATTLE_INPUT_BUSY, t.battleInputState)                          // the fixture keeps no touch controller
    }

    @Test
    fun `battle - a trainer's, its team`() {
        val t = battle("origin_heartgold_trainer")
        assertTrue(t.inBattle)
        assertEquals(155, t.battleMons[BATTLE_POS_PLAYER_LEFT].species)
        assertEquals(399, t.battleMons[BATTLE_POS_OPPONENT_LEFT].species)            // BIDOOF
        assertEquals(listOf(399), t.enemyParty.map { it.species })
        assertEquals(0, t.enemyActive)
        assertEquals(true, t.isTrainerBattle)
    }

    // The companion once showed one foe and never the player's second Pokemon (a player's report from the Thor, Vermilion City).
    @Test
    fun `battle - a double, both sides and the one asked`() {
        // Game RAM is never committed: these dumps stay on the machine that made them (the next test builds the same read).
        assumeTrue("no origin_heartgold_double fixtures",
            listOf("origin_heartgold_double", "origin_heartgold_double_second").all { it in FixtureMemoryReader.keys() })
        val first = battle("origin_heartgold_double")
        assertTrue(first.isDoubleBattle)
        assertEquals(true, first.isTrainerBattle)
        assertEquals(listOf(155, 396, 700, 19), first.battleMons.map { it.species })   // CYNDAQUIL, STARLY, SYLVEON, RATTATA
        assertEquals(73 to 73, first.battleMons[BATTLE_POS_PLAYER_RIGHT].let { it.hp to it.maxHp })
        assertEquals(BATTLE_POS_PLAYER_LEFT, first.battleActiveBattler)
        val second = battle("origin_heartgold_double_second")
        assertEquals(listOf(155, 396, 700, 19), second.battleMons.map { it.species })
        assertEquals(BATTLE_POS_PLAYER_RIGHT, second.battleActiveBattler)
    }

    // Weather was read as the battlers' slots: a single battle in the rain became a double of benched Pokemon, and stayed
    // one after the rain stopped (a player's report from the Thor, Route 12).
    @Test
    fun `battle - a single in the rain, and after it`() {
        val fixtures = listOf("origin_heartgold_rain", "origin_heartgold_rain_over")
        assumeTrue("no origin_heartgold_rain fixtures", fixtures.all { it in FixtureMemoryReader.keys() })
        for (t in fixtures.map(::battle)) {
            assertFalse(t.isDoubleBattle)
            assertEquals(listOf(700, 396, 0, 0), t.battleMons.map { it.species })    // SYLVEON against STARLY
            assertEquals(BATTLE_POS_PLAYER_LEFT, t.battleActiveBattler)
        }
    }

    // The same reads over a manager built word by word (the fixtures stay on the machine that made them).
    @Test
    fun `battle - a double's second battler and its turn, from the manager`() {
        val b = GEN4_ORIGIN_HEARTGOLD.managedBattle!!
        val mgr = 0x022C0F78L; val setup = 0x022C2000L; val active = 0x02309E5CL; val panels = 0x0230F860L
        val objs = listOf(0x02309FF4L, 0x0230A408L, 0x0230AC30L, 0x0230B044L)   // player 0, 1, foe 0, 1
        val fs = 0x021E0000L; val pm = 0x021E1000L; val child = 0x021E2000L
        // The word at +0x58's pointer is the weather: id, turns, param, turns gone by.
        fun read(asked: Long, type: Long = 3L, weather: Long = 0xFF00L): Gen4BattleRead {
            val words = HashMap<Long, Long>()
            words[b.fieldSystemPtr] = fs; words[fs] = pm; words[pm + 4] = child
            words[b.battleTemplate] = 0x02012345L; words[child] = 0x02012345L
            words[b.managerPtr] = mgr
            words[mgr + b.offSetup] = setup; words[setup] = type
            words[mgr + 0x58] = active; words[active] = weather
            words[mgr + b.offPlayerObjs] = objs[0]; words[mgr + b.offPlayerObjs + 4] = objs[1]
            words[mgr + b.offFoeObjs] = objs[2]; words[mgr + b.offFoeObjs + 4] = objs[3]
            words[mgr + b.offFoeCount] = 2L
            words[mgr + b.offPanels] = panels; words[panels + b.offPanelMon] = asked
            listOf(155, 700, 396, 19).forEachIndexed { i, sp ->
                words[objs[i] + b.objSpecies] = sp.toLong()
                words[objs[i] + b.objMaxHp] = 0x0014_0014L                         // max HP and HP 20
                words[objs[i] + b.objLevel] = 10L
            }
            val r = object : MemoryReader {
                override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { i ->
                    val a = addr + i
                    ((words[a and 3L.inv()] ?: 0L) shr (8 * (a and 3L).toInt())).toByte()
                }
            }
            return readManagedBattle(r, b, GEN4_ORIGIN_HEARTGOLD)!!
        }
        val first = read(objs[0])
        assertTrue(first.doubles)
        assertEquals(listOf(155, 396, 700, 19), first.mons.map { it.species })
        assertEquals(BATTLE_POS_PLAYER_LEFT, first.asking)
        assertEquals(BATTLE_POS_PLAYER_RIGHT, read(objs[1]).asking)
        // None yet, rain for five turns, and after it ran out.
        for (weather in listOf(0xFF00L, 0x0100_0501L, 0L)) {
            val single = read(objs[0], type = 1L, weather = weather)
            assertFalse("$weather", single.doubles)
            assertEquals("$weather", listOf(155, 396, 0, 0), single.mons.map { it.species })
            assertEquals("$weather", listOf(155, 396, 700, 19), read(objs[0], weather = weather).mons.map { it.species })
            assertEquals("$weather", BATTLE_POS_PLAYER_RIGHT, read(objs[1], weather = weather).asking)
        }
    }

    @Test
    fun `the cart - detection, its tables and art`() {
        assumeTrue("no Origin HeartGold ROM at $rom", rom.isFile)
        assertTrue(OriginHeartGold.matches(rom.toOkioPath()))
        val us = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon - HeartGold Version (USA).nds")
        if (us.isFile) assertFalse(OriginHeartGold.matches(us.toOkioPath()))
        val names = NdsArt.readNames(rom.toOkioPath())!!
        assertEquals('E', names.language)
        assertEquals(listOf("Bulbasaur", "Sylveon", "Dragapult", "Pecharunt"), listOf(1, 700, 887, 1025).map { names.species[it] })
        assertEquals("Rash Mint", names.items[780])
        // Battle INFO / BATTLE FOCUS name a battler's ability from these (its ids run past Gen 4's).
        assertEquals(listOf("Stench", "Blaze", "Pixilate"), listOf(1, 66, 182).map { names.ability(it) })
        val data = NdsArt.readOrigin(rom.toOkioPath())!!
        assertEquals(listOf("Pallet Town", "Lavender Town", "Rock Tunnel", "Mt. Moon"),
            listOf(49, 155, 342, 524).map { names.places[data.headers.placeIds[it]] })
        assertEquals(44 to 7, data.headers.worldMap[155])
        assertEquals(96, data.headers.mainMatrixHeaders.size)
        assertEquals(SpeciesTypes(9, 9), data.speciesTypes[700])           // Sylveon: Fairy
        assertEquals(SpeciesTypes(16, 7), data.speciesTypes[887])          // Dragapult: Dragon / Ghost
        assertEquals(SpeciesTypes(9, 9), data.speciesTypes[35])            // Clefairy, Fairy here
        assertEquals(MoveInfo("Tackle", 0, 40), data.moveData[33])
        assertEquals(MoveInfo("Ember", 10, 40), data.moveData[52])
        assertEquals(920, data.moveData.keys.max())
        // Its records keep Gen 5's category order: read back as Gen 4's (physical, special, status), so the move icons
        // don't swap. Dazzling Gleam and Moonblast are moves past Gen 4's table.
        assertEquals(listOf(0, 1, 2, 1, 1), listOf(33, 52, 45, 605, 585).map { data.moveCategories[it] })
        // Gen 6's chart: Fairy beats Dragon, Dragon can't touch it, Steel no longer resists Ghost.
        assertEquals(200, data.typeChart[9 * 100 + 16])
        assertEquals(0, data.typeChart[16 * 100 + 9])
        assertEquals(200, data.typeChart[8 * 100 + 9])
        assertNull(data.typeChart[7 * 100 + 8])
        assertEquals(1027, data.formSpecies(6, 1))
        assertEquals(1028, data.formSpecies(6, 2))
        assertEquals(6, data.formSpecies(6, 0))
        assertArrayEquals(intArrayOf(264, 337, 352), data.machines.copyOfRange(0, 3))   // TM01 Focus Punch ...
        assertEquals(19, data.machines[93])                                          // HM02 Fly
        assertEquals(473, data.machines[100])                                        // TM93 Psyshock
        assertEquals(815, data.machines[137])                                        // TM130
        assertTrue(data.wildRates.size > 100 * 3)
        // The companion's tables over its own, once read.
        OriginHeartGold.data = data
        NdsArt.names = names
        val t = read()
        assertEquals(listOf("Cyndaquil", "Sylveon", "Pikachu", "Charizard", "Garchomp", "Dragapult"), t.party.map { speciesName(it.species) })
        assertEquals("Fairy", typeName(activeSpeciesTypeData.getValue(700).type1))
        assertEquals(listOf("Tackle", "Leer", "Smokescreen", "Ember"), t.party[0].moves.map { lookupMove(it).name })
        assertEquals(listOf(MoveKind.PHYSICAL, MoveKind.STATUS, MoveKind.STATUS, MoveKind.SPECIAL),
            t.party[0].moves.map { moveKind(MoveView("", "", 0, 0, id = it)) })
        assertEquals(Triple(264, false, 1), OriginHeartGold.machine(328))
        assertEquals(Triple(19, true, 2), OriginHeartGold.machine(421))
        assertEquals(Triple(815, false, 130), OriginHeartGold.machine(574))
        val dir = kotlin.io.path.createTempDirectory("nds-art").toFile()
        try {
            assertTrue(NdsArt.extractTo(rom.toOkioPath(), dir.toOkioPath()))
            for (id in listOf(1, 700, 887, 1025, 1028, 1440, NdsArt.ORIGIN_EGG)) assertTrue("$id", File(dir, "${NdsArt.ORIGIN_ICONS}/$id.png").isFile)
            for (id in listOf(1, 17, 780, 790)) assertTrue("$id", File(dir, "${NdsArt.ORIGIN_ITEMS}/$id.png").isFile)
            // The DEX: its pages and fronts for the National Dex's 1025.
            for (id in listOf(1, 700, 1025)) assertTrue("$id", File(dir, "${NdsArt.ORIGIN_FRONT}/$id.png").isFile)
            NdsArt.dir = dir.toOkioPath()
            val sylveon = Gen4Dex.entry(GEN4_DEX_ORIGIN, 700)!!
            assertEquals(Triple("Intertwine", 10, 235), Triple(sylveon.category, sylveon.heightDm, sylveon.weightHg))
            assertEquals(9 to 9, sylveon.type1 to sylveon.type2)
            assertEquals(listOf(95, 65, 70, 110, 130, 65), sylveon.baseStats)   // its own (the hack buffed it)
            assertEquals(listOf("Cute Charm"), sylveon.abilities)
            assertEquals("Pixilate", sylveon.hiddenAbility)
            val bulbasaur = Gen4Dex.entry(GEN4_DEX_ORIGIN, 1)!!
            assertEquals(listOf("Overgrow", "Chlorophyll"), bulbasaur.abilities)
            assertEquals("Thick Fat", bulbasaur.hiddenAbility)
            val evo = Gen4Dex.evolutions(GEN4_DEX_ORIGIN)!!
            assertEquals(listOf(EvoReq.LevelUp, EvoReq.KnowsMoveType(9)), evo.getValue(133).first { it.to == 700 }.reqs)
            assertEquals(listOf(EvoReq.Level(16)), evo.getValue(1).single().reqs)
            assertEquals(LevelMove(1, 33), Gen4Dex.levelUp(GEN4_DEX_ORIGIN, 1)!!.first())
            OriginHeartGold.data = data
            val tms = Gen4Dex.machines(GEN4_DEX_ORIGIN, 1)!!.map { it.label to it.move }
            assertTrue(tms.toString(), "TM06" to 92 in tms && "HM01" to 15 in tms && tms.any { it.first == "TM101" || it.first.length == 5 })
            assertEquals(138, Gen4Dex.machines(GEN4_DEX_ORIGIN, 151)!!.size)   // MEW: every machine
        } finally {
            dir.deleteRecursively()
        }
    }
}
