package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.moveDataSoulGold
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** LOOK AT A SAVE's reader on made-up saves ([SyntheticGen8]). */
class Gen8SaveTest {
    private fun open(bytes: ByteArray) = Gen8SaveViewer((Gen8SaveFile.parse(bytes) as Gen8SaveFile.Parsed.Ok).save)
    private fun refused(bytes: ByteArray) = Gen8SaveFile.parse(bytes) is Gen8SaveFile.Parsed.Failed

    @Test fun `every part of the save is read`() {
        val v = open(SyntheticGen8.demo())
        val d = v.data
        assertEquals("Brilliant Diamond", v.gameName)
        assertEquals("1.3", v.file.update)
        assertTrue(v.file.intact)
        assertEquals("DAWN", d.trainerName)
        // 0x01023039 is 16920633.
        assertEquals("920633", d.trainerIdText)
        assertEquals(123_456L, v.money)
        assertEquals("47:05", v.playTime)
        assertEquals(5 to 8, v.badges)
        assertEquals(3, d.partyCount)
        assertEquals(listOf(392, 405, 398), d.partyMons.map { it.mon.species })
        assertEquals(40, d.boxCount)
        assertEquals("Favorites", d.boxName(1))
        assertEquals("", d.boxName(2))
        assertEquals(listOf(387, 393, 25, 447, 479, 175, 133, 130), d.boxMons(0).filter { !it.isEmpty }.map { it.species })
        assertTrue((1 until 40).all { b -> d.boxMons(b).all { it.isEmpty && !it.isBadEgg } })
        assertEquals(210, v.dex.seen)
        assertEquals(70, v.dex.caught)
        assertTrue(v.dex.national)
    }

    @Test fun `a Pokemon's own page`() {
        val d = open(SyntheticGen8.demo()).data
        val p = d.partyMons[0]
        val m = p.mon as Gen8BoxMon
        assertEquals("INFERNAPE", m.nickname)
        assertEquals("DAWN", m.otName)
        assertEquals("920633", m.otIdText)
        assertEquals(52, p.level)
        assertEquals("BRILLIANT DIAMOND", m.metGameLabel)
        assertEquals(5, m.metLevel)
        assertEquals(listOf(394, 370, 14, 252), m.moves.toList())
        assertEquals(listOf(10, 11, 12, 13), m.pp.toList())
        assertEquals(0b11_10_01_00, m.ppBonuses)
        assertArrayEquals(intArrayOf(31, 30, 29, 28, 27, 26), m.ivs)
        assertArrayEquals(intArrayOf(4, 252, 0, 252, 0, 0), m.evs)
        assertArrayEquals(intArrayOf(120, 80, 70, 95, 60, 65), m.game.stats(m, 52))
        assertEquals(13, m.nature)
        assertEquals(3, m.statNature)
        assertEquals(70, m.friendship)
        assertEquals("Blaze", m.game.abilityName(m.ability))
        assertEquals("Life Orb", m.game.itemName(m.heldItem))
        assertFalse(m.isShiny)
        assertTrue(d.partyMons[1].mon.isShiny)
        assertEquals(Gen3Gender.FEMALE, d.partyMons[1].mon.gender)
        val box = d.boxMons(0)
        assertEquals(0, box[3].metLevel)
        assertEquals(2, (box[4] as Gen8BoxMon).form)
        assertEquals(Gen3Gender.GENDERLESS, box[4].gender)
        assertTrue(box[5].isEgg)
        assertEquals("SWORD", box[6].metGameLabel)
        // Level by experience, each growth its own: 8,000 is level 20 at medium speed.
        assertEquals(20, box[2].level)
        assertEquals("INFERNAPE" to "920633", SetText.write(m, 52).lines().first().substringBefore(" ").uppercase() to m.otIdText)
    }

    @Test fun `every order of a record's parts`() {
        for (order in 0 until 32) {
            val mon = SyntheticGen8.Mon(25, "PIKA$order", 8_000, 20, listOf(84), constant = (order.toLong() shl 13) or 0x9000_0001L)
            val m = Gen8BoxMon.read(SyntheticGen8.record(mon), 0)
            assertFalse("order $order", m.isBadEgg)
            assertEquals("PIKA$order", m.nickname)
            assertEquals(20, m.storedLevel)
        }
    }

    @Test fun `every update and both games open`() {
        val mon = SyntheticGen8.Mon(393, "PIPLUP", 125, 5, listOf(1))
        for (u in listOf("1.0", "1.1", "1.2", "1.3")) for (pearl in listOf(false, true)) {
            val v = open(SyntheticGen8.save(listOf(mon), update = u, pearl = pearl))
            assertEquals(u, v.file.update)
            assertEquals(if (pearl) "Shining Pearl" else "Brilliant Diamond", v.gameName)
            assertTrue(v.file.intact)
        }
    }

    @Test fun `the bag in the order the game sorts it`() {
        val v = open(SyntheticGen8.demo())
        fun names(k: PocketKind) = v.pocket(k)!!.stacks.map { "${Gen8GameData.itemName(it.item)} ${it.quantity}" }
        assertEquals(listOf("Poké Ball 12", "Master Ball 1", "Fast Ball 3"), names(PocketKind.BALLS))
        assertEquals(listOf("HP Up 2", "Adamant Mint 3", "Ability Capsule 1"), names(PocketKind.ITEMS))
        assertEquals(listOf("TM01 3", "TM93 1"), names(PocketKind.TMHM))
        assertEquals(listOf("Tiny Mushroom 4", "Kanto Slate 1"), names(PocketKind.TREASURE))
        assertEquals(listOf("Explorer Kit 1", "Bike 1", "DS Sounds 1"), names(PocketKind.KEY))
        assertEquals(8, v.pockets.size)
    }

    @Test fun `what isn't one of these saves is refused`() {
        val good = SyntheticGen8.demo()
        assertTrue(refused(ByteArray(0)))
        assertTrue(refused(ByteArray(3)))
        assertTrue(refused(good.copyOf(good.size - 1)))
        assertTrue(refused(good.copyOf(Gen8SaveFile.MAX_BYTES)))
        assertTrue("another update's number", refused(good.copyOf().also { it[0] = 0x25 }))
        assertTrue("noise", refused(kotlin.random.Random(1).nextBytes(good.size).also { good.copyInto(it, 0, 0, 4) }))
        assertTrue("a party that doesn't decode", refused(good.copyOf().also { it[0x14098 + 40] = (it[0x14098 + 40] + 1).toByte() }))
        assertTrue("seven in the party", refused(good.copyOf().also { it[0x148A8] = 7 }))
        // A byte off elsewhere: it opens, and says the file isn't what the game wrote.
        assertFalse(open(good.copyOf().also { it[0x79BD4]++ }).file.intact)
        // One spoilt box record is a Bad Egg, not a reason to refuse the rest.
        assertTrue(open(good.copyOf().also { it[0x14EF4 + 40]++ }).data.boxMons(0)[0].isBadEgg)
    }

    @Test fun `nothing can change it`() {
        val bytes = SyntheticGen8.demo()
        val before = bytes.copyOf()
        val v = open(bytes)
        val at = MonRef.Pc(BoxSlot(0, 0))
        val party = MonRef.Party(0)
        val edits = listOf<Gen8SaveViewer.() -> Unit>(
            { build() }, { move(at, party) }, { release(at.at) }, { sortBox(0, BoxSort.LEVEL) { "" } }, { renameBox(0, "A") }, { setNickname(party, "A") },
            { setLevel(party, 60) }, { setIvs(party, IntArray(6)) }, { setEvs(party, IntArray(6)) }, { setFriendship(party, 1) },
            { reroll(party, shiny = true) }, { setMoves(party, listOf(1)) }, { setHeldItem(party, 1) }, { setMoney(1) },
            { setQuantity(PocketKind.BALLS, 0, 1) }, { addItem(PocketKind.BALLS, 2, 1) }, { registerOwned() }, { markAllDex(true) },
        )
        for ((i, e) in edits.withIndex()) assertThrows("edit $i", SaveEditRefused::class.java) { v.e() }
        assertTrue(v.readOnly)
        assertFalse(v.changed)
        assertArrayEquals(before, bytes)
        assertNull(SaveJourney.read(v))
    }

    @Test fun `the names go by the games' own numbers`() {
        fun move(id: Int) = Gen8Names.move(id)
        assertEquals(
            listOf("Pound", "Double Slap", "Thunder Punch", "Hyperspace Fury", null, "Shore Up", "Throat Chop", "Aurora Veil", "Shell Trap", "Liquidation"),
            listOf(1, 3, 9, 621, 658, 659, 675, 694, 704, 710).map(::move),
        )
        assertEquals(
            listOf(null, "Photon Geyser", "Double Iron Bash", "Court Change", "Clangorous Soul", "Body Press", "Steel Beam", "Dual Wingbeat", "Eerie Spell", null),
            listOf(719, 722, 742, 756, 775, 776, 796, 814, 826, 827).map(::move),
        )
        // The expansion lists the same moves in the same order without the ones no Pokémon knows: a name left out or misspelt shows.
        val listed = (1..826).mapNotNull(::move)
        // Its one capital of its own ("Light Of Ruin") aside.
        assertEquals((1..754).map { moveDataSoulGold.getValue(it).name.replace(" Of ", " of ") }, listed)
        assertEquals(listOf("Stench", "Teravolt", "Delta Stream", "Stamina", "Neutralizing Gas", "As One", null),
            listOf(1, 164, 191, 192, 256, 267, 268).map(Gen8Names::ability))
        for ((kind, ids) in Gen8Names.pockets) for (id in ids) assertNotNull("$kind $id", Gen8Names.item(id))
        assertEquals(listOf("TM01", "TM100", "Never-Melt Ice", "Black Glasses", "Serious Mint", "Distortion Slate"),
            listOf(328, 427, 246, 240, 1251, 1821).map(Gen8Names::item))
        for (n in 1..493) assertNotNull("species $n", Gen8Names.species(n))
        assertNull(Gen8Names.species(494))
    }
}
