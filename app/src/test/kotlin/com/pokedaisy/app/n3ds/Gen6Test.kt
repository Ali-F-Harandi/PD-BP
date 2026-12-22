package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Gen6Test {
    private val orders = arrayOf(
        "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
        "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
    )

    /** What the game stores: [plain] (0x104 bytes, checksum set) shuffled and encrypted, the party stats apart. */
    private fun encrypt(plain: ByteArray): ByteArray {
        val p = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN)
        val ec = p.getInt(0).toLong() and 0xFFFFFFFFL
        val order = orders[(((ec ushr 13) and 31) % 24).toInt()]
        val stored = plain.copyOf()
        for (k in 0 until 4) System.arraycopy(plain, 8 + 56 * "ABCD".indexOf(order[k]), stored, 8 + 56 * k, 56)
        val s = ByteBuffer.wrap(stored).order(ByteOrder.LITTLE_ENDIAN)
        var seed = ec
        var i = 8
        while (i < Gen6Reader.PARTY_SIZE) {
            if (i == Gen6Reader.STORED_SIZE) seed = ec
            seed = (seed * 0x41C64E6DL + 0x6073L) and 0xFFFFFFFFL
            s.putShort(i, ((s.getShort(i).toInt() xor (seed ushr 16).toInt()) and 0xFFFF).toShort())
            i += 2
        }
        return stored
    }

    private fun mon(ec: Int): ByteArray {
        val b = ByteBuffer.allocate(Gen6Reader.PARTY_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        b.putInt(0, ec)
        b.putShort(0x08, 658) // species
        b.putShort(0x0A, 17)  // held item
        b.putInt(0x10, 1_059_860)
        b.put(0x14, 67)
        b.put(0x1C, 10) // Timid
        byteArrayOf(4, 0, 0, 252.toByte(), 252.toByte(), 0).copyInto(b.array(), 0x1E)
        b.putInt(0x74, 31 or (30 shl 5) or (29 shl 10) or (28 shl 15) or (27 shl 20) or (26 shl 25))
        b.put(0xCA.toInt(), 200.toByte())
        intArrayOf(120, 130, 377, 280, 140).forEachIndexed { i, v -> b.putShort(0xF4 + i * 2, v.toShort()) }
        "Greninja".toByteArray(Charsets.UTF_16LE).copyInto(b.array(), 0x40)
        intArrayOf(518, 122, 326, 56).forEachIndexed { i, m -> b.putShort(0x5A + i * 2, m.toShort()) }
        b.put(0xEC, 100)
        b.putShort(0xF0, 250); b.putShort(0xF2, 289)
        var sum = 0
        for (i in 8 until Gen6Reader.STORED_SIZE step 2) sum += b.getShort(i).toInt() and 0xFFFF
        b.putShort(6, sum.toShort())
        return b.array()
    }

    @Test fun decodesWhatTheGameStores() {
        for (ec in intArrayOf(0x011DE1FB, 0x53E9935E, 0x9564DDE7.toInt(), 0x7FFFE000)) {
            val m = Gen6Reader.decode(encrypt(mon(ec)))!!
            assertEquals(658, m.species)
            assertEquals(17, m.heldItem)
            assertEquals("Greninja", m.nickname)
            assertArrayEquals(intArrayOf(518, 122, 326, 56), m.moves)
            assertEquals(100, m.level)
            assertEquals(250, m.hp)
            assertEquals(289, m.maxHp)
            assertArrayEquals(intArrayOf(31, 30, 29, 28, 27, 26), m.ivs)
            assertArrayEquals(intArrayOf(4, 0, 0, 252, 252, 0), m.evs)
            assertEquals(10, m.nature)
            assertEquals(200, m.friendship)
        }
    }

    /** What the summary's STATS page takes: the IVs, EVs and nature, max HP then the party stats, the EXP's place. */
    @Test fun partyViewCarriesItsStats() {
        val m = Gen6Reader.decode(encrypt(mon(0x011DE1FB)))!!
        val info = List(700) { Gen6Personal.Info(IntArray(6), 10, 16, 3, intArrayOf(67, 67, 168), 0, 1) }
        val view = N3dsCompanionData.party(Gen6Reader.Sample(listOf(m), 2, emptyList()), null, info = info).single()
        val stats = view.stats!!
        assertEquals(listOf(31, 30, 29, 28, 27, 26), stats.ivs)
        assertEquals(listOf(289, 120, 130, 377, 280, 140), stats.stats)
        assertEquals(10, stats.nature)
        assertEquals(67, view.abilityId)
        assertEquals(1_059_860L, view.exp!!.total)
        assertEquals(1_059_860L, view.exp!!.levelStart) // medium slow's Lv 100
    }

    /** The trainer from MyStatus, the play time, Misc and the Pokedex's flags, as [Gen6Reader.trainerRanges] hands
     * them over; nothing before a save is loaded (no name). */
    @Test fun readsTheTrainer() {
        val c = Gen6Reader.POKEMON_X_USA
        val ranges = Gen6Reader.trainerRanges(c)!!
        assertEquals(0x08C682C4, ranges[2])
        assertEquals(0x08C6A694, ranges[4])
        assertEquals(0x08C7A8D0 + 8, ranges[6])
        val bytes = ByteArray((1 until ranges.size step 2).sumOf { ranges[it] })
        assertEquals(null, Gen6Reader.readTrainer(c, bytes))
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(0, 58557.toShort())
        bytes[5] = 1
        "Mattia".toByteArray(Charsets.UTF_16LE).copyInto(bytes, 0x48)
        b.putShort(0x170, 651); bytes[0x172] = 50
        b.putInt(0x174 + 8, 9_999_999); bytes[0x174 + 0xC] = 0x0F
        val dex = 0x174 + 0x10
        bytes[dex] = 0b0000_0111                 // three caught
        bytes[dex + 0x60] = 0b0000_0011          // seen male: two of them
        bytes[dex + 0x60 * 2] = 0b0001_0000      // seen female: another
        bytes[dex + 0x60 * 4 + 1] = 0b0000_0001  // a shiny female seen
        bytes[dex + 0x60 - 1] = 0x80.toByte()    // past species 721: not a species
        val t = Gen6Reader.readTrainer(c, bytes)!!
        assertEquals("Mattia", t.name)
        assertEquals(58557, t.trainerId)
        assertTrue(t.female)
        assertEquals(9_999_999L, t.money)
        assertEquals(651 to 50, t.hours to t.minutes)
        assertEquals(0x0F, t.badges)
        assertEquals(3, t.dexCaught)
        assertEquals(5, t.dexSeen) // the three caught, the female and the shiny one
        assertTrue(Gen6Reader.POKEMON_X_LEGACY.save === c.save)
        // The Hall of Fame's first entry (the range after the Pokédex's, found in a real save's dump at 0x08C7E1F4):
        // empty = not Champion yet; a species there = in the Hall of Fame.
        assertEquals(0x08C7E1F4, ranges[8])
        assertTrue(!t.champion)
        b.putShort(bytes.size - 2, 681.toShort())
        assertTrue(Gen6Reader.readTrainer(c, bytes)!!.champion)
        b.putShort(bytes.size - 2, 0xFFFF.toShort())
        assertTrue(!Gen6Reader.readTrainer(c, bytes)!!.champion)
        // The same place past the bag in Omega Ruby (its dump: 0x08C82448); Sun / Moon's isn't mapped.
        assertEquals(0x08C82448, Gen6Reader.trainerRanges(Gen6Reader.POKEMON_ORAS_USA)!![8])
        assertEquals(8, Gen6Reader.trainerRanges(Gen6Reader.POKEMON_SM_USA)!!.size)
    }

    /** Sun / Moon: the money at Misc +4, no badges, the Pokedex's caught bits at +0x88 and its seen sets at +0xF0. */
    @Test fun readsSunMoonsTrainer() {
        val c = Gen6Reader.POKEMON_SM_USA
        val ranges = Gen6Reader.trainerRanges(c)!!
        assertEquals(0x3311558C, ranges[2])
        assertEquals(0x330D8FBC, ranges[4])
        assertEquals(0x330D7CC0 + 0x88, ranges[6])
        val bytes = ByteArray((1 until ranges.size step 2).sumOf { ranges[it] })
        "Deadshot".toByteArray(Charsets.UTF_16LE).copyInto(bytes, 0x38)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(0x170, 24); bytes[0x172] = 28
        b.putInt(0x174 + 4, 9_999_999)
        val dex = 0x174 + 0x10
        bytes[dex + 100] = 0x40                       // species 807 caught
        bytes[dex + 0x68 + 0x8C * 2] = 1              // species 1 seen (a female)
        bytes[dex + 0x68 + 110] = 0xFF.toByte()       // forms' bits: not species
        val t = Gen6Reader.readTrainer(c, bytes)!!
        assertEquals("Deadshot", t.name)
        assertEquals(9_999_999L, t.money)
        assertEquals(-1, t.badges)
        assertEquals(1, t.dexCaught)
        assertEquals(2, t.dexSeen)
        val r = Gen6Reader.boxRanges(c)!!
        assertEquals(0x330D924C, r[0]); assertEquals(0x5E6, r[1])
        assertEquals(0x330D9838, r[2]); assertEquals(32 * 30 * 0xE8, r[3])
    }

    /** A PC record: no party stats, so the level comes from the EXP and the stats from the base stats, IVs, EVs and
     * nature, as the game works them out; and a box block as the game keeps it. */
    @Test fun readsThePcBoxes() {
        val party = mon(0x011DE1FB)
        val stored = encrypt(party).copyOf(Gen6Reader.STORED_SIZE)
        // Greninja's base stats (72 / 95 / 67 / 122 / 103 / 71), medium slow.
        val info = List(700) { Gen6Personal.Info(intArrayOf(72, 95, 67, 122, 103, 71), 10, 16, 3, intArrayOf(67, 67, 168), 0, 1) }
        val m = Gen6Reader.decodeStored(stored, info)!!
        assertEquals(658, m.species)
        assertEquals(100, m.level)
        // Timid (+Speed, -Attack), IVs 31 / 30 / 29 / 28 / 27 / 26, EVs 4 HP, 252 Speed and Sp. Atk.
        assertEquals(2 * 72 + 31 + 1 + 110, m.maxHp)
        assertEquals(m.maxHp, m.hp)
        assertArrayEquals(intArrayOf((2 * 95 + 30 + 5) * 90 / 100, 2 * 67 + 29 + 5, (2 * 122 + 28 + 63 + 5) * 110 / 100, 2 * 103 + 27 + 63 + 5, 2 * 71 + 26 + 5), m.stats)

        val block = ByteArray(0x440 + Gen6Reader.BOX_COUNT * Gen6Reader.BOX_SLOTS * Gen6Reader.STORED_SIZE)
        assertEquals(null, Gen6Reader.readBoxes(block, info))
        "Love".toByteArray(Charsets.UTF_16LE).copyInto(block, 0)
        "Spare".toByteArray(Charsets.UTF_16LE).copyInto(block, 0x22 * 2)
        block[0x43F] = 2
        stored.copyInto(block, 0x440 + (2 * 30 + 7) * Gen6Reader.STORED_SIZE)
        val boxes = Gen6Reader.readBoxes(block, info)!!
        assertEquals(2, boxes.current)
        assertEquals("Love", boxes.names[0])
        assertEquals(658, boxes.mons[2][7]!!.species)
        assertEquals(1, boxes.mons.sumOf { b -> b.count { it != null } })
        val view = N3dsCompanionData.boxes(boxes, null, null, null, N3dsLayout.XY, info)
        assertEquals("Spare", view.boxes[2].name)
        assertEquals("BOX 2", view.boxes[1].name)
        assertEquals(100, view.boxes[2].mons[7]!!.level)
        val r = Gen6Reader.boxRanges(Gen6Reader.POKEMON_X_USA)!!
        assertEquals(0x08C6A7D8, r[0])
        assertEquals(0x08C861B8, r[2])
    }

    /**
     * A player's own X / Y save through the box reader, with the cart's records and names. Opt-in: POKEDAISY_XY_SAVE
     * names a `main` (never committed); the file keeps the boxes' layout at 0x4400 and the boxes at 0x22600.
     */
    @Test fun aRealSavesBoxes() {
        val save = System.getenv("POKEDAISY_XY_SAVE")?.let(::File)
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(save != null && save.isFile && cart.isFile)
        val file = save!!.readBytes()
        val block = file.copyOfRange(0x4400, 0x4400 + 0x440) + file.copyOfRange(0x22600, 0x22600 + Gen6Reader.BOX_COUNT * Gen6Reader.BOX_SLOTS * Gen6Reader.STORED_SIZE)
        val info = Gen6Personal.info(cart)!!
        val boxes = Gen6Reader.readBoxes(block, info)!!
        val text = Gen6Text.load(cart, 2)!!
        val view = N3dsCompanionData.boxes(boxes, text, Gen6Moves.load(cart), Gen6Personal.load(cart), N3dsLayout.XY, info)
        val all = view.boxes.flatMap { it.mons.filterNotNull() }
        println("XY BOXES current=${view.currentBox} boxes=${view.boxes.count { it.count > 0 }} mons=${all.size}")
        view.boxes.first { it.count > 0 }.let { b -> println("XY BOX ${b.name}: " + b.mons.filterNotNull().take(8).joinToString { "${it.name} Lv${it.level} ${it.hp}hp ${it.types} ${it.stats?.stats}" }) }
        assertTrue(all.isNotEmpty())
        assertTrue(all.all { it.isEgg || it.level in 1..100 && it.maxHp > 0 && it.types.isNotEmpty() })
    }

    /** A DEX entry's page from the X cart: the family in the DEX pages' own phrases, where it's met wild, its moves. */
    @Test fun dexEntryFromTheCart() {
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(cart.isFile)
        val text = Gen6Text.load(cart, 2)!!
        val zones = Gen6Zones.load(cart)
        fun detail(species: Int) = N3dsCompanionData.dexDetail(
            species, text, Gen6Personal.info(cart), Gen6Moves.load(cart), Gen6Dex.levelUp(cart), Gen6Dex.evolutions(cart),
            Gen6Wild.load(cart), { Gen6Zones.placeName(zones, text, it) }, sunMoon = false,
        )!!
        val pikachu = detail(25)
        println("DEX pikachu ${pikachu.evolutions} ${pikachu.areas} ${pikachu.abilities} ${pikachu.hiddenAbility} ${pikachu.stats}")
        assertEquals(listOf(35, 55, 40, 50, 50, 90), pikachu.stats)
        assertEquals(listOf("Static"), pikachu.abilities)
        assertEquals("Lightning Rod", pikachu.hiddenAbility)
        assertEquals(listOf("FIELD", "FAIRY"), pikachu.eggGroups)
        assertEquals(127 to 190, pikachu.genderRatio to pikachu.catchRate)
        assertEquals(listOf("Pichu" to "Pikachu", "Pikachu" to "Raichu"), pikachu.evolutions.map { it.from to it.to })
        assertEquals("Level up, high friendship", pikachu.evolutions[0].how)
        assertEquals("Use Thunder Stone", pikachu.evolutions[1].how)
        assertTrue(pikachu.areas.any { it.startsWith("Santalune Forest") })
        assertEquals("Thunder Shock", pikachu.moves.first { it.type == "ELECTRIC" }.name)
        val eevee = detail(133)
        println("DEX eevee ${eevee.evolutions}")
        assertEquals(8, eevee.evolutions.size)
        assertTrue(eevee.evolutions.any { it.to == "Sylveon" && "FAIRY" in it.how })
        assertEquals("LV 16", detail(1).evolutions[0].how)
        // The summary's LEARN list: a Lv 7 Bulbasaur knowing Tackle and Growl has Leech Seed now, then the next three.
        val next = com.pokedaisy.app.companion.ui.xyUpcomingMoves(detail(1).moves, 7, listOf("Tackle", "Growl"))
        assertEquals(listOf(7 to "Leech Seed", 9 to "Vine Whip", 13 to "Poison Powder", 13 to "Sleep Powder"), next.map { it.level to it.name })
        assertTrue(com.pokedaisy.app.companion.ui.xyUpcomingMoves(detail(1).moves, 100, emptyList()).isEmpty())
        // Its verdicts (the move advice over the cart's moves and Gen 6's types): a free slot learns, a full set swaps a
        // weaker hit for a stronger one of the same type, and a status move it can't rate gets none.
        val game = com.pokedaisy.app.companion.data.activeGame
        val facts = com.pokedaisy.app.companion.data.ownMoveFacts
        try {
            com.pokedaisy.app.companion.data.activeGame = com.pokedaisy.app.companion.data.GameKind.POKEMON_X
            com.pokedaisy.app.companion.data.OwnTypeChart.names = Gen6Types.names
            com.pokedaisy.app.companion.data.OwnTypeChart.chart = Gen6Types.pairs
            com.pokedaisy.app.companion.data.ownMoveFacts = N3dsCompanionData.moveFacts(Gen6Moves.load(cart)!!, text)
            val vineWhip = com.pokedaisy.app.companion.data.lookupMove(22)
            assertEquals("Vine Whip" to 45, vineWhip.name to vineWhip.power)
            assertEquals("GRASS", com.pokedaisy.app.companion.data.typeName(vineWhip.type))
            val types = listOf("GRASS", "POISON").map { com.pokedaisy.app.companion.data.typeIdOf(it) }
            val bulbasaur = com.pokedaisy.app.companion.data.AdviceMon(types, attack = 12, spAttack = 14, level = 13, moves = listOf(33, 45))
            val adv = com.pokedaisy.app.companion.data.MoveAdvisor
            assertEquals(com.pokedaisy.app.companion.data.Verdict.LEARN, adv.advise(bulbasaur, 22).verdict)
            val full = bulbasaur.copy(moves = listOf(33, 45, 73, 22))
            val razorLeaf = adv.advise(full, 75)
            assertEquals(com.pokedaisy.app.companion.data.Verdict.REPLACE, razorLeaf.verdict)
            assertEquals(22, razorLeaf.forget)
            // Sleep Powder: a status move, no verdict on a full set.
            assertEquals(com.pokedaisy.app.companion.data.Verdict.UNSURE, adv.advise(full, 79).verdict)
        } finally {
            com.pokedaisy.app.companion.data.activeGame = game
            com.pokedaisy.app.companion.data.ownMoveFacts = facts
            com.pokedaisy.app.companion.data.OwnTypeChart.names = emptyMap()
            com.pokedaisy.app.companion.data.OwnTypeChart.chart = emptyMap()
        }
        // The list: every species with the save's marks.
        val trainer = Gen6Reader.Trainer("A", 1, false, 0, 0, 0, 0, 1, 2, BooleanArray(722).also { it[25] = true }, BooleanArray(722).also { it[25] = true; it[1] = true })
        val rows = N3dsCompanionData.dexRows(trainer, text, Gen6Personal.load(cart), N3dsLayout.XY)
        assertEquals(721, rows.size)
        assertEquals("Pikachu", rows[24].name)
        assertTrue(rows[24].caught && rows[0].seen && !rows[0].caught && !rows[1].seen)
        assertEquals(listOf("GRASS", "POISON"), rows[0].types)
    }

    /** The carts' item descriptions, Pokedex categories and Pokedex text (one file a version). */
    @Test fun readsTheCartsDescriptions() {
        val dir = File(File(RETAIL_ROM_DIR).parentFile, "3ds")
        var seen = 0
        for ((name, layout) in listOf(
            "Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds" to N3dsLayout.XY,
            "Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds" to N3dsLayout.ORAS,
            "Pokemon Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds" to N3dsLayout.SM,
        )) {
            val cart = File(dir, name)
            if (!cart.isFile) continue
            seen++
            val t = Gen6Text.load(cart, 2, layout)!!
            assertTrue(name, t.itemDescription(17).startsWith("A spray-type medicine"))
            assertTrue(name, '\n' !in t.itemDescription(17))
            assertEquals(name, "", t.itemDescription(0))
            assertEquals(name, "Seed Pokémon", t.categories[1])
            if (layout != N3dsLayout.SM) {
                assertTrue(name, t.dexText(1, second = false).isNotBlank())
                assertTrue(name, t.dexText(1, second = true).isNotBlank())
            } else {
                // Sun / Moon write pages for Alola's own Pokédex alone: Paras has one in each version, Bulbasaur none.
                assertTrue(t.dexText(46, second = false).startsWith("No matter how much it eats"))
                assertTrue(t.dexText(46, second = true).isNotBlank())
                assertTrue(t.dexText(46, second = true) != t.dexText(46, second = false))
                assertEquals("", t.dexText(1, second = false))
            }
        }
        assumeTrue(seen > 0)
    }

    /** Gen 6's status is one number (1 paralysis ... 5 poison): read as Gen 3's bits, a paralysis showed SLP (X Legacy). */
    @Test fun statusIsOneNumber() {
        assertEquals(listOf("", "PAR", "SLP", "FRZ", "BRN", "PSN", ""), (0..6).map(Gen6Reader::statusLabel))
    }

    /** The player's battler takes its status, nickname and ability from its party record; the foe has none. */
    @Test fun thePlayersBattlerIsItsPartyRecord() {
        val raw = mon(0x011DE1FB).also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(0xE8, 5) } // poisoned
        val info = List(700) { Gen6Personal.Info(IntArray(6), 10, 16, 3, intArrayOf(67, 67, 168), 0, 1) }
        val party = N3dsCompanionData.party(Gen6Reader.Sample(listOf(Gen6Reader.decode(encrypt(raw))!!), 2, emptyList()), null, info = info)
        val battler = Gen6Reader.BattleMon(658, 100, 120, 289, emptyList())
        assertEquals(0, N3dsCompanionData.partyIndexOf(battler, party))
        val view = N3dsCompanionData.battleMon(battler, null, null, null, party = party)
        assertEquals("PSN", view.status)
        assertEquals("Greninja", view.nickname)
        assertEquals(67, view.abilityId)
        assertEquals(120, view.hp)
        assertEquals("FNT", N3dsCompanionData.battleMon(battler.copy(hp = 0), null, null, null, party = party).status)
        val foe = Gen6Reader.BattleMon(16, 3, 12, 12, emptyList())
        assertEquals(-1, N3dsCompanionData.partyIndexOf(foe, party))
        assertEquals("", N3dsCompanionData.battleMon(foe, null, null, null, party = party).status)
    }

    /** Level-up moves and evolutions from each family's cart, a form's by its own record. */
    @Test fun readsTheCartsLearnsetsAndEvolutions() {
        val dir = File(File(RETAIL_ROM_DIR).parentFile, "3ds")
        var seen = 0
        for ((name, layout) in listOf(
            "Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds" to N3dsLayout.XY,
            "Pokemon Alpha Sapphire (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds" to N3dsLayout.ORAS,
            "Pokemon Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds" to N3dsLayout.SM,
        )) {
            val cart = File(dir, name)
            if (!cart.isFile) continue
            seen++
            val learn = Gen6Dex.levelUp(cart, layout)!!
            val bulbasaur = learn[1].map { it.level to it.move }
            assertTrue(name, (1 to 33) in bulbasaur)  // Tackle from the start
            assertTrue(name, ((if (layout == N3dsLayout.SM) 7 else 9) to 22) in bulbasaur) // Vine Whip: 9, Sun / Moon 7
            assertTrue(name, bulbasaur.zipWithNext().all { (a, b) -> a.first <= b.first })
            val evo = Gen6Dex.evolutions(cart, layout)!!
            val toIvysaur = evo[1].single()
            assertEquals(name, 2, toIvysaur.species)
            assertEquals(name, 4, toIvysaur.method) // level up
            assertEquals(name, 16, if (layout == N3dsLayout.SM) toIvysaur.level else toIvysaur.argument)
            assertTrue(name, evo[3].isEmpty())
            assertEquals(name, setOf(134, 135, 136, 196, 197, 470, 471, 700), evo[133].map { it.species }.toSet())
            assertEquals(name, Gen6Personal.info(cart, layout)!!.size, learn.size + if (learn.size < Gen6Personal.info(cart, layout)!!.size) 1 else 0)
        }
        assumeTrue(seen > 0)
    }

    /** The personal records' other fields, in each family's cart: base stats, abilities, growth and a form's own record. */
    @Test fun readsTheCartsPersonalRecords() {
        val dir = File(File(RETAIL_ROM_DIR).parentFile, "3ds")
        var seen = 0
        for ((name, layout) in listOf(
            "Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds" to N3dsLayout.XY,
            "Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds" to N3dsLayout.ORAS,
            "Pokemon Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds" to N3dsLayout.SM,
        )) {
            val cart = File(dir, name)
            if (!cart.isFile) continue
            seen++
            val info = Gen6Personal.info(cart, layout)!!
            val charizard = info[6]
            assertArrayEquals(name, intArrayOf(78, 84, 78, 100, 109, 85), charizard.stats)
            assertArrayEquals(name, intArrayOf(66, 66, 94), charizard.abilities) // Blaze twice, Solar Power hidden
            assertEquals(name, 3, charizard.growth) // medium slow
            val megaX = info[Gen6Personal.index(info, 6, 1)]
            assertEquals(name, listOf("FIRE", "DRAGON"), listOf(megaX.type1, megaX.type2).map { Gen6Moves.TYPES[it] })
            assertEquals(name, 6, Gen6Personal.index(info, 6, 9)) // no such form: the species' own
            // X / Y's Pikachu has one form; Omega Ruby's Cosplay ones have records of their own.
            if (layout == N3dsLayout.XY) assertEquals(25, Gen6Personal.index(info, 25, 1))
            if (layout == N3dsLayout.SM) {
                val raichu = info[Gen6Personal.index(info, 26, 1)]
                assertEquals(listOf("ELECTRIC", "PSYCHIC"), listOf(raichu.type1, raichu.type2).map { Gen6Moves.TYPES[it] })
            }
        }
        assumeTrue(seen > 0)
    }

    @Test fun refusesABrokenChecksum() {
        val stored = encrypt(mon(0x011DE1FB))
        stored[0x20] = (stored[0x20] + 1).toByte()
        assertNull(Gen6Reader.decode(stored))
    }

    /** The cart's own text, where the player's Pokemon X sits (`3ds/` beside the GBA folder): skipped without it. */
    @Test fun readsTheCartsText() {
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(cart.isFile)
        val it = Gen6Text.load(cart, 4)!!
        assertEquals("Greninja", it.species[658])
        assertEquals("Azione", it.moves[33])
        assertEquals("Pozione", it.items[17])
        val en = Gen6Text.load(cart, 2)!!
        assertEquals("Bulbasaur", en.species[1])
        assertEquals("Tackle", en.moves[33])
        assertEquals("Potion", en.items[17])
        assertTrue(en.types.contains("Fairy"))
    }

    /** The zones' place names from the cart (zone numbers as the RP6 read them, 2026-11-15: 67 outside in Lumiose's
     * south, 359 its Pokemon Center). */
    @Test fun readsTheCartsZones() {
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(cart.isFile)
        val zones = Gen6Zones.load(cart)!!
        assertEquals(360, zones.size)
        val en = Gen6Text.load(cart, 2)!!
        assertEquals("Vaniville Town", Gen6Zones.placeName(zones, en, 0))
        assertEquals("Lumiose City", Gen6Zones.placeName(zones, en, 67))
        assertEquals("Lumiose City", Gen6Zones.placeName(zones, en, 359))
        assertEquals("", Gen6Zones.placeName(zones, en, 9999))
        assertEquals("Luminopoli", Gen6Zones.placeName(zones, Gen6Text.load(cart, 4), 67))
    }

    /** Gen 6's chart: Fairy's matchups, Steel no longer resisting Ghost / Dark, two types multiplied. */
    @Test fun typeChart() {
        fun t(n: String) = Gen6Moves.TYPES.indexOf(n)
        fun pct(a: String, d1: String, d2: String = d1) = Gen6Types.multiplierPct(t(a), t(d1), t(d2))
        assertEquals(200, pct("FAIRY", "DRAGON"))
        assertEquals(0, pct("DRAGON", "FAIRY"))
        assertEquals(50, pct("FAIRY", "FIRE"))
        assertEquals(200, pct("POISON", "FAIRY"))
        assertEquals(100, pct("GHOST", "STEEL"))
        assertEquals(100, pct("DARK", "STEEL"))
        assertEquals(400, pct("ICE", "GROUND", "FLYING"))
        assertEquals(0, pct("ELECTRIC", "WATER", "GROUND"))
        assertEquals(25, pct("GRASS", "FIRE", "FLYING"))
        assertEquals(100, pct("FIRE", "WATER", "GRASS"))
        assertEquals(100, Gen6Types.multiplierPct(99, 0, 0))
    }

    /** The zones' wild Pokemon from the cart: Route 2 (zone 259) is grass alone, its levels 2-4. */
    @Test fun readsTheCartsWildPokemon() {
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(cart.isFile)
        val wild = Gen6Wild.load(cart)!!
        val route2 = wild[259]
        assertEquals(listOf("GRASS / CAVE"), route2.map { it.method })
        val grass = route2[0].slots
        assertEquals(12, grass.size)
        assertEquals(setOf(659, 263, 661, 16, 664, 13), grass.map { it.species }.toSet())
        assertEquals(100, grass.sumOf { it.percent })
        assertEquals(2, grass.minOf { it.minLevel })
        assertEquals(4, grass.maxOf { it.maxLevel })
        assertTrue(wild[67].isEmpty())
    }

    /** The Town Map's places from the cart (checked against the map: Vaniville, Route 2, Lumiose's centre for its
     * Pokemon Center). */
    @Test fun readsTheCartsTownMap() {
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(cart.isFile)
        val spots = Gen6TownMap.spots(cart)
        assertEquals(360, spots.size)
        fun at(zone: Int) = spots.getValue(zone).let { it.x.toInt() to it.y.toInt() }
        assertEquals(212 to 180, at(0))
        assertEquals(212 to 145, at(259))
        assertEquals(166 to 78, at(359))
    }

    /** The species' types from the cart's personal records. */
    @Test fun readsTheCartsSpeciesTypes() {
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(cart.isFile)
        val personal = Gen6Personal.load(cart)!!
        fun types(species: Int) = personal[species].map { Gen6Moves.TYPES[it] }
        assertEquals(listOf("FIRE", "FLYING"), types(6))
        assertEquals(listOf("ELECTRIC", "ELECTRIC"), types(25))
        assertEquals(listOf("PSYCHIC", "FAIRY"), types(282))
        assertEquals(listOf("FAIRY", "FAIRY"), types(716))
    }

    /** The icon table as the game's party screen drew it (the RP6, 2026-11-15), and the cart's icons decoded. */
    @Test fun iconTableAndTheCartsIcons() {
        assertEquals(1, Gen6IconTable.index(1, 0, female = false))
        assertEquals(4, Gen6IconTable.index(3, 0, female = true))         // Venusaur: no female icon
        assertEquals(3, Gen6IconTable.index(3, 1, female = false))        // its Mega, before it
        assertEquals(7, Gen6IconTable.index(6, 1, female = false))
        assertEquals(8, Gen6IconTable.index(6, 2, female = false))
        assertEquals(22, Gen6IconTable.index(18, 0, female = false))      // Pidgeot: 8-bit pixels
        assertEquals(833, Gen6IconTable.index(668, 0, female = true))     // Pyroar's female
        assertEquals(834, Gen6IconTable.index(668, 0, female = false))
        assertEquals(886, Gen6IconTable.index(658, 0, female = false))    // the player's Greninja
        assertNull(Gen6IconTable.index(722, 0, female = false))
        val cart = File(File(RETAIL_ROM_DIR).parentFile, "3ds/Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(cart.isFile)
        val files = RomFs(cart).use { it.read("a/0/9/3") }!!.let { Gen6Text.garcFiles(it) }
        assertEquals(945, files.size)
        for (i in listOf(1, 22, 886, 944)) {
            val img = Gen6Icons.decode(files[i])!!
            assertTrue("icon $i has pixels", img.argb.count { it != 0 } > 100)
        }
    }

    /** Pokemon Y's cart through the same readers: its RomFS is X's layout, so everything reads, and what isn't a version
     * difference (text, zones, the Town Map, types, icons) reads the same as X's. Skipped without both carts. */
    @Test fun pokemonYReadsLikeX() {
        val dir = File(File(RETAIL_ROM_DIR).parentFile, "3ds")
        val x = File(dir, "Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        val y = File(dir, "Pokemon Y (USA) (En,Ja,Fr,De,Es,It,Ko).3ds")
        assumeTrue(x.isFile && y.isFile)
        assertEquals(N3dsCart.POKEMON_Y_USA, N3dsCart.header(y)!!.titleId)
        assertTrue(N3dsCart.supported(y))
        val tx = Gen6Text.load(x, 2)!!
        val ty = Gen6Text.load(y, 2)!!
        assertEquals(tx.species, ty.species)
        assertEquals(tx.moves, ty.moves)
        assertEquals(tx.items, ty.items)
        assertEquals(Gen6Zones.load(x)!!.toList(), Gen6Zones.load(y)!!.toList())
        assertEquals(Gen6TownMap.spots(x).mapValues { it.value.x to it.value.y }, Gen6TownMap.spots(y).mapValues { it.value.x to it.value.y })
        assertEquals(Gen6Personal.load(x)!!.map { it.toList() }, Gen6Personal.load(y)!!.map { it.toList() })
        val wild = Gen6Wild.load(y)!!
        assertEquals(Gen6Wild.load(x)!!.size, wild.size)
        // Its own version's Pokemon: Route 2 has Caterpie (10) where X has Weedle (13).
        assertEquals(setOf(659, 263, 661, 16, 664, 10), wild[259][0].slots.map { it.species }.toSet())
        val icons = RomFs(y).use { it.read("a/0/9/3") }!!.let { Gen6Text.garcFiles(it) }
        assertEquals(945, icons.size)
    }

    /** The field menu's bytes ([Gen6Reader.Config.fieldMenuRoot]) as the RP6 read them: the menu's pointer and the byte at +0x24. */
    private fun fieldMenu(pointer: Int, flag: Int): ByteArray =
        ByteBuffer.allocate(Gen6Reader.FIELD_MENU_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0, pointer)
            put(0x24, flag.toByte())
        }.array()

    @Test
    fun sceneFromModulesAndTheFieldMenu() {
        fun scene(modules: String, menu: ByteArray?) = Gen6Reader.sceneOf(modules, menu)
        // The field (also in dialogue and through doors: both 0) and its X menu (2026-11-15, two saves).
        assertEquals(Gen6Reader.Scene.FIELD, scene("DllField\nDllUSC02", fieldMenu(0, 0)))
        assertEquals(Gen6Reader.Scene.FIELD, scene("DllField\nDllPssMessageWindow", fieldMenu(0, 0)))
        assertEquals(Gen6Reader.Scene.MENU, scene("DllField\nDllUSC02", fieldMenu(0x086511A4, 1)))
        assertEquals(Gen6Reader.Scene.MENU, scene("DllField", fieldMenu(0x0862C97C, 1)))
        // Half of it isn't the menu.
        assertEquals(Gen6Reader.Scene.FIELD, scene("DllField", fieldMenu(0x086511A4, 0)))
        assertEquals(Gen6Reader.Scene.FIELD, scene("DllField", fieldMenu(0, 1)))
        assertEquals(Gen6Reader.Scene.FIELD, scene("DllField", null))
        // Save's question waits on the touch screen alone (the menu's marker cleared meanwhile; the Thor, 2026-11-15).
        assertEquals(Gen6Reader.Scene.MENU, scene("DllField\nDllUSC02\nDllReport", fieldMenu(0, 0)))
        // A screen of the game's own: the party, the Pokedex, the trainer card, the options.
        assertEquals(Gen6Reader.Scene.SCREEN, scene("DllPokeList", null))
        assertEquals(Gen6Reader.Scene.SCREEN, scene("DllTownmap\nDllZukan\nDllBackGround", null))
        assertEquals(Gen6Reader.Scene.SCREEN, scene("DllTrainerCase", null))
        assertEquals(Gen6Reader.Scene.SCREEN, scene("DllConfig", null))
        // Between two screens and on the title: can't tell.
        // START's PSS menu (and a page of it) waits on the touch screen: MENU, as the X menu; its notes don't.
        assertEquals(Gen6Reader.Scene.MENU, scene("DllField\nDllPssMainMenu", fieldMenu(0, 0)))
        assertEquals(Gen6Reader.Scene.MENU, scene("DllField\nDllUSC02\nDllPssCharaMenu", fieldMenu(0, 0)))
        assertEquals(Gen6Reader.Scene.FIELD, scene("DllField\nDllUSC02\nDllPssMessageWindow", fieldMenu(0, 0)))
        assertNull(scene("", null))
        assertNull(scene("DllTitle\nDllBackGround\nDllSequence", null))
        assertNull(scene("DllStartMenu", null))
    }

    /** X Legacy / Y Legacy: their own addresses, and the battle controller's bytes as n3ds_dump read them at 0x08515B00
     * in a wild battle on Route 2 (the command menu, the moves after FIGHT, the bag) with the player's record. */
    @Test fun legacyConfigAndItsBattleBytes() {
        val c = Gen6Reader.configFor(N3dsCart.POKEMON_X_LEGACY)!!
        assertTrue(c === Gen6Reader.configFor(N3dsCart.POKEMON_Y_LEGACY))
        val x = Gen6Reader.POKEMON_X_USA
        assertEquals(x.party + 0x10, c.party)
        assertEquals(x.bag + 0x10, c.bag)
        assertEquals(0x012BA000, c.staticModule)
        assertEquals(0x08515B00, c.battleUi)
        assertEquals(Gen6Reader.Scene.BATTLE, Gen6Reader.sceneOf("DllBattle\nDllBackGround", null, c))
        fun bytes(hex: String) = hex.split(' ').map { it.toInt(16).toByte() }.toByteArray()
        val command = bytes("bc c1 56 08 18 c3 56 08 00 00 00 00 bc c1 56 08 00 00 00 00 00 00 00 01")
        val moves = bytes("bc c1 56 08 18 c3 56 08 00 00 00 00 18 c3 56 08 00 00 00 00 00 00 00 02")
        val bag = ByteArray(0x18).also { it[0x10] = 1 }
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT, Gen6Reader.battleInput(command))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT, Gen6Reader.battleInput(moves))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN, Gen6Reader.battleInput(bag))
        assertEquals(0x0856C1BC, Gen6Reader.commandPanel(command))
        // The player's record: species 650 Lv6 24 / 24, three moves with their PP.
        val record = ByteArray(Gen6Reader.battleMonBytes(c))
        bytes("18 d4 1f 08 00 00 00 00 ca 00 00 00 8a 02 18 00 18 00 00 00 00 00 41 00 06 00 3d 80 00 00 00 00").copyInto(record)
        bytes("21 00 23 23 00 00 21 00 23 23 00 00 01 00 2d 00 28 28 00 00 2d 00 28 28 00 00 01 00 16 00 19 19 00 00 16 00 19 19 00 00 01 00")
            .copyInto(record, c.battleMovesAt)
        val mon = Gen6Reader.battleMon(record, c.battleMovesAt)!!
        assertEquals(650, mon.species)
        assertEquals(6, mon.level)
        assertEquals(24, mon.hp)
        assertEquals(24, mon.maxHp)
        assertEquals(listOf(Gen6Reader.BattleMove(33, 35, 35), Gen6Reader.BattleMove(45, 40, 40), Gen6Reader.BattleMove(22, 25, 25)), mon.moves)
    }

    /** The battlers out, from the words the games keep them in (X's and Sun's double and single battles, headless, 2026-12-15). */
    @Test fun readsEveryBattlerOut() {
        val x = Gen6Reader.POKEMON_X_USA
        val a = 0x08600000; val b = 0x08600400; val f = 0x08600800; val g = 0x08600C00; val junk = 0x081FD3CC
        assertEquals(x.panelPlayer to 7, Gen6Reader.battlerWords(x))
        // The one asked, then player / foe by turns.
        Gen6Reader.battlerRecords(x, intArrayOf(b, a, f, b, g, junk, junk)).let {
            assertEquals(listOf(a, b, junk), it.own)
            assertEquals(listOf(f, g, junk), it.foes)
            assertEquals(b, it.asking)
        }
        // A single battle's says the same two three times.
        Gen6Reader.battlerRecords(x, intArrayOf(a, a, f, a, f, a, f)).let {
            assertEquals(listOf(a), it.own)
            assertEquals(listOf(f), it.foes)
        }
        val sm = Gen6Reader.POKEMON_SM_USA
        assertEquals(sm.battlerPlayer to 14, Gen6Reader.battlerWords(sm))
        val p = 0x30010000
        // Three of the player's, two of the foe's, whichever are out: the places say who.
        val words = IntArray(14).also { it[0] = p; it[1] = p + 0x400; it[2] = p + 0x800; it[6] = 3; it[7] = p + 0xC00; it[8] = p + 0x1000; it[13] = 2 }
        fun sides(vararg at: Int): Pair<List<Int>, List<Int>> {
            val places = java.nio.ByteBuffer.allocate(Gen6Reader.BATTLE_PLACES_BYTES).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            at.forEachIndexed { i, rec -> places.putInt(12 * i, rec); places.putInt(12 * i + 8, i / 2) }
            return Gen6Reader.battlerRecords(sm, words, places.array()).let { it.own to it.foes }
        }
        // The player's two, then the foe's second and first.
        assertEquals(listOf(p, p + 0x400) to listOf(p + 0xC00, p + 0x1000), sides(p, p + 0x400, p + 0x1000, p + 0xC00))
        assertEquals(listOf(p) to listOf(p + 0xC00), sides(p, 0, 0, p + 0xC00))
        // A wild one that called another: two against one (Sun on the RP6, 2026-12-15).
        assertEquals(listOf(p) to listOf(p + 0xC00, p + 0x1000), sides(p, 0, p + 0x1000, p + 0xC00))
        // The first of a side gone, its second still there.
        assertEquals(listOf(p + 0x400) to listOf(p + 0x1000), sides(0, p + 0x400, p + 0x1000, 0))
        // Nobody read there: one a side.
        assertEquals(listOf(p) to listOf(p + 0xC00), sides(0, 0, 0, 0))
        assertEquals(listOf(p) to listOf(p + 0xC00), Gen6Reader.battlerRecords(sm, words, null).let { it.own to it.foes })
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT, Gen6Reader.battleInputSm(6, 0))
        // The keep-away spray's count on X / Y and their hacks.
        assertEquals(0x160D6, Gen6Reader.XY_SAVE.repel)
    }

    /** Each damaging move's multiplier on every foe out, physical and special alike; a status move has none. */
    @Test fun movesHaveTheirMultiplierOnEachFoe() {
        val fire = Gen6Moves.TYPES.indexOf("FIRE"); val grass = Gen6Moves.TYPES.indexOf("GRASS"); val water = Gen6Moves.TYPES.indexOf("WATER")
        val moves = listOf(Gen6Moves.Move(0, 0, 0), Gen6Moves.Move(fire, 1, 75), Gen6Moves.Move(fire, 2, 40), Gen6Moves.Move(fire, 0, 0))
        val personal = listOf(intArrayOf(0, 0), intArrayOf(fire, fire), intArrayOf(grass, grass), intArrayOf(water, water))
        fun mon(species: Int, vararg ids: Int) = Gen6Reader.BattleMon(species, 6, 20, 20, ids.map { Gen6Reader.BattleMove(it, 10, 10) })
        val view = N3dsCompanionData.battleMon(mon(1, 1, 2, 3), null, moves, personal, listOf(mon(2), mon(3)))
        assertEquals(listOf(listOf(200, 50), listOf(200, 50), emptyList()), view.moves.map { m -> m.vs.map { it.pct } })
    }

    /** The party during a battle takes the battle's HP, PP, level and FNT; not a facility's lower level, nor another species. */
    @Test fun partyFollowsTheBattle() {
        fun mon(species: Int, level: Int, hp: Int) = com.pokedaisy.app.companion.data.MonView(species, "M$species", level, hp, 30, "PAR", emptyList(), null,
            moves = listOf(com.pokedaisy.app.companion.data.MoveView("Tackle", "NORMAL", 35, 50, id = 33)))
        fun own(species: Int, level: Int, hp: Int) = Gen6Reader.BattleMon(species, level, hp, 31, listOf(Gen6Reader.BattleMove(33, 12, 35)))
        val party = listOf(mon(650, 6, 24), mon(10, 5, 20), mon(16, 60, 30), mon(19, 4, 9))
        val now = N3dsCompanionData.withBattle(party, mapOf(0 to own(650, 7, 11), 1 to own(10, 5, 0), 2 to own(16, 50, 1), 3 to own(20, 4, 1)))
        assertEquals(listOf(11, 0, 30, 9), now.map { it.hp })
        assertEquals(listOf(7, 5, 60, 4), now.map { it.level })
        assertEquals(listOf("PAR", "FNT", "PAR", "PAR"), now.map { it.status })
        assertEquals(listOf(12, 12, 35, 35), now.map { it.moves[0].pp })
        assertEquals(party, N3dsCompanionData.withBattle(party, emptyMap()))
    }

    /** The battle controller found by its shape at a menu ([Gen6Reader.battleUiAtMenu] / [Gen6Reader.battleUiCandidates]):
     * the bytes n3ds_dump read at Y Legacy's 0x08515B00 in a New 3DS mode battle (2026-12-02), put in a window of other
     * heap words; the bytes X's address holds there (other data) and an unopened controller don't count. */
    @Test fun battleControllerFoundByItsShape() {
        fun bytes(hex: String) = hex.split(' ').map { it.toInt(16).toByte() }.toByteArray()
        val command = bytes("7c c1 56 08 d8 c2 56 08 00 00 00 00 7c c1 56 08 00 00 00 00 00 00 00 01")
        val moves = bytes("7c c1 56 08 d8 c2 56 08 00 00 00 00 d8 c2 56 08 00 00 00 00 00 00 00 02")
        assertTrue(Gen6Reader.battleUiAtMenu(command))
        assertTrue(Gen6Reader.battleUiAtMenu(moves))
        assertFalse(Gen6Reader.battleUiAtMenu(ByteArray(0x18)))
        assertFalse(Gen6Reader.battleUiAtMenu(bytes("04 05 06 07 51 00 0f 00 12 13 14 1f 52 00 0f 00 08 09 0a 0b 53 00 0f 00")))
        assertFalse(Gen6Reader.battleUiAtMenu(bytes("7c c1 56 08 d8 c2 56 08 00 00 00 00 7c c1 56 08 00 00 00 00 00 00 00 03")))
        // A double battle's (Omega Ruby headless, 2026-12-15): a third panel at +8, the one up with 3 on the "which target" screen.
        val double = command.copyOf().also { bytes("74 c4 56 08").copyInto(it, 8) }
        assertTrue(Gen6Reader.battleUiAtMenu(double))
        val target = double.copyOf().also { bytes("74 c4 56 08").copyInto(it, 0xC); it[0x17] = 3 }
        assertTrue(Gen6Reader.battleUiAtMenu(target))
        assertFalse(Gen6Reader.battleUiAtMenu(double.copyOf().also { it[0x17] = 3 }))
        // Back from the second one's menu to the first's (X on the RP6, 2026-12-15); a single battle never has that 1.
        assertTrue(Gen6Reader.battleUiAtMenu(double.copyOf().also { it[0x14] = 1 }))
        assertFalse(Gen6Reader.battleUiAtMenu(command.copyOf().also { it[0x14] = 1 }))
        assertFalse(Gen6Reader.battleUiAtMenu(command.copyOf().also { it[8] = 5 }))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT, Gen6Reader.battleInput(target))
        // The menu again after POKéMON or BAG was opened: what was opened stays at +0x10 (a game resumed there, RP6, 2026-12-15).
        assertTrue(Gen6Reader.battleUiAtMenu(command.copyOf().also { it[0x10] = 2 }))
        assertTrue(Gen6Reader.battleUiAtMenu(command.copyOf().also { it[0x10] = 1 }))
        assertFalse(Gen6Reader.battleUiAtMenu(command.copyOf().also { it[0x10] = 9 }))
        // A state loaded with the party or the bag up (the bag only with its own screen there); nothing up, or garbage, isn't one.
        val c = Gen6Reader.configFor(N3dsCart.POKEMON_Y_USA)!!
        fun screen(vararg words: Pair<Int, Int>) = ByteArray(Gen6Reader.battleUiBytes(c)).also { a ->
            for ((at, v) in words) ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN).putInt(at, v)
        }
        assertTrue(Gen6Reader.battleUiAtScreen(screen(0x10 to 2), c))
        assertTrue(Gen6Reader.battleUiAtScreen(screen(0x10 to 0x202), c))
        assertTrue(Gen6Reader.battleUiAtScreen(screen(0x10 to 1, 0x170 to 0x0856BF34), c))
        assertFalse(Gen6Reader.battleUiAtScreen(screen(0x10 to 1), c))
        assertFalse(Gen6Reader.battleUiAtScreen(screen(), c))
        assertFalse(Gen6Reader.battleUiAtScreen(screen(0x4 to 7, 0x10 to 2), c))
        assertFalse(Gen6Reader.battleUiAtScreen(null, c))
        val from = 0x08515B00 - Gen6Reader.BATTLE_UI_SEARCH
        val window = ByteArray(2 * Gen6Reader.BATTLE_UI_SEARCH)
        // Heap pointers and small numbers everywhere else, as a heap has.
        for (i in window.indices step 4) java.nio.ByteBuffer.wrap(window).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(i, if (i % 8 == 0) 0x08500000 + i else i and 0xFF)
        val at = 0x08515B00 + 0x1240 - from
        command.copyInto(window, at)
        assertEquals(listOf(0x08515B00 + 0x1240), Gen6Reader.battleUiCandidates(window, from))
        moves.copyInto(window, at)
        assertEquals(listOf(0x08515B00 + 0x1240), Gen6Reader.battleUiCandidates(window, from))
    }

    /**
     * Omega Ruby headless (2026-12-20, n3ds_dump, wild battles on Route 110): its touch screen's own screens, X / Y's 4 bytes
     * on. Not mapped, a move couldn't be forgotten on one screen (Discord, 1.7.2 beta 4). The controller's words as dumped.
     */
    @Test fun orasTouchScreenPromptsFloatIn() {
        val c = Gen6Reader.configFor(N3dsCart.POKEMON_OR_USA)!!
        assertArrayEquals(intArrayOf(0x118, 0x1C4, 0x1F4), c.screensAt)
        assertEquals(0x1F8, Gen6Reader.battleUiBytes(c))
        fun input(vararg words: Pair<Int, Int>): Int {
            val a = ByteArray(Gen6Reader.battleUiBytes(c))
            val b = ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN)
            for ((at, v) in words) b.putInt(at, v)
            return Gen6Reader.battleInput(a, c.bagUiAt, c.screensAt)
        }
        val tail = arrayOf(0x138 to 0x00070304, 0x15C to 0x007D9090, 0x160 to 0x083F83C0, 0x164 to 0x0852FC74,
            0x1B8 to 0x007D81C8, 0x1BC to 0x083F83C0, 0x1C0 to 0x0852FC74, 0x1EC to 0x00000800)
        val party = com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
        val none = com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
        // The command menu, the moves, its bag and party, and a turn playing.
        val panels = arrayOf(0x0 to 0x0857907C, 0x4 to 0x085791D8)
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT, input(*panels, 0xC to 0x0857907C, 0x14 to 0x01000000, *tail))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT, input(*panels, 0xC to 0x085791D8, 0x14 to 0x02000000, *tail))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN,
            input(0x10 to 1, *tail, 0x174 to 0x0857907C, 0x178 to 0x0857907C, 0x17C to 0x08579198, 0x180 to 0x085794D8))
        assertEquals(none, input(0x10 to 1, *tail))   // the bag's 1 stays once a ball is thrown
        assertEquals(party, input(0x10 to 2, *tail))
        assertEquals(none, input(*tail))
        // A level up with four moves: FORGET / KEEP OLD MOVES, the moves, a move's page, then "wants to learn" again.
        assertEquals(party, input(*tail, 0x1C4 to 0x08553650, 0x1C8 to 0x08553650, 0x1CC to 0x00020001, 0x1D0 to 3))
        val list = arrayOf(0x1CC to 0x100, 0x1D0 to 3, 0x1D4 to 0x083F82EC, 0x1D8 to 0x145E5CD4, 0x1DC to 0x084FEB58, 0x1E4 to 0x082041F4, 0x1E8 to 0x48)
        assertEquals(party, input(*tail, *list, 0x1F0 to 0x08553650, 0x1F4 to 0x08553650))
        assertEquals(party, input(*tail, *list, 0x1EC to 0x01000800, 0x1F0 to 0x08553780, 0x1F4 to 0x08553650))
        assertEquals(none, input(*tail, *list, 0x1EC to 0x00000501, 0x1F0 to 0x08553650))
        // A faint: USE NEXT POKéMON / RUN, the party it's picked from, then the battle again.
        assertEquals(party, input(*tail, 0x1C4 to 0x08553650, 0x1C8 to 0x08553650, 0x1CC to 0x00020001, 0x1D0 to 1))
        val chosen = arrayOf(0x108 to 0x0820B344, 0x110 to 1, 0x13C to 0x00010000, 0x14C to 0x0820B344, 0x154 to 1, 0x1CC to 0x100, 0x1D0 to 1)
        assertEquals(party, input(*tail, *chosen, 0x118 to 0x085629D4, 0x11C to 0x085629D4, 0x120 to 0x08553650))
        assertEquals(none, input(*tail, *chosen))
    }

    /**
     * Pokemon Y headless (2026-12-06, n3ds_dump, a wild battle on Route 2): the touch screen's screens that aren't the
     * bag or the command menu's party read as the party ([Gen6Reader.XY_SCREENS]), so on one screen the touch screen
     * floats in for them: the faint's USE NEXT POKéMON / RUN, the party picked from after it (and its SWITCH page), a
     * level up's FORGET / KEEP OLD MOVES, the move to forget's list and its page. The controller's words as dumped, the
     * first 0x20 bytes and from 0x100 on (what's read); the ones in between are the same at every step.
     */
    @Test fun touchScreenPromptsFloatIn() {
        val c = Gen6Reader.configFor(N3dsCart.POKEMON_Y_USA)!!
        assertArrayEquals(intArrayOf(0x114, 0x1C0, 0x1F0), c.screensAt)
        assertArrayEquals(c.screensAt, Gen6Reader.configFor(N3dsCart.POKEMON_X_LEGACY)!!.screensAt)
        assertEquals(0x1F4, Gen6Reader.battleUiBytes(c))
        fun ui(vararg words: Pair<Int, Int>): ByteArray = ByteArray(Gen6Reader.battleUiBytes(c)).also { a ->
            val b = ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN)
            for ((at, v) in words) b.putInt(at, v)
        }
        fun input(vararg words: Pair<Int, Int>) = Gen6Reader.battleInput(ui(*words), c.bagUiAt, c.screensAt)
        val tail = arrayOf(0x134 to 0x00070304, 0x144 to 0x00020000, 0x158 to 0x007807CC, 0x15C to 0x083E60B8,
            0x160 to 0x08515904, 0x1A8 to 0x00020000, 0x1B4 to 0x0077FA00, 0x1B8 to 0x083E60B8, 0x1BC to 0x08515904)
        // The command menu, a turn playing, the command menu's own party: as before.
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT,
            input(0x0 to 0x0856BF94, 0x4 to 0x0856C0F0, 0xC to 0x0856BF94, 0x14 to 0x01000000, *tail, 0x1C8 to 0x00020000, 0x1E8 to 0x00000700))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE,
            input(0x10 to 0x00000100, *tail, 0x1C8 to 0x00020000, 0x1E8 to 0x00000700))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(0x10 to 0x00000002, *tail, 0x1C8 to 0x00020000, 0x1E8 to 0x00000700))
        // After the battle's first move +0x11 is 2: POKEMON reads 514, still the party (bug reports, 1.7.1-beta.4: an Odin
        // 3 and a OnePlus, the touch screen never came in after the first turn), and the command menu is still the menu.
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(0x10 to 0x00000202, *tail, 0x1C8 to 0x00020000, 0x1E8 to 0x00000700))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE,
            input(0x10 to 0x00000200, *tail, 0x1C8 to 0x00020000, 0x1E8 to 0x00000700))
        assertTrue(Gen6Reader.battleUiAtMenu(ui(0x0 to 0x0856BF94, 0x4 to 0x0856C0F0, 0xC to 0x0856BF94, 0x10 to 0x00000200, 0x14 to 0x01000000)))
        // The faint: USE NEXT POKéMON / RUN, then the party ("Battle using which Pokémon?") and a Pokemon's SWITCH page.
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(0x10 to 0x00000100, *tail, 0x1C0 to 0x0853C170, 0x1C4 to 0x0853C170, 0x1C8 to 0x00020001, 0x1CC to 0x00000001, 0x1E8 to 0x00000700))
        val chosen = arrayOf(0x104 to 0x0820B4A0, 0x10C to 0x00000001, 0x138 to 0x00010002, 0x140 to 0x00000001,
            0x148 to 0x0820B4A0, 0x150 to 0x00000001, 0x1C8 to 0x00000100, 0x1CC to 0x00000001, 0x1E8 to 0x00000700)
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(0x10 to 0x00000100, *tail, *chosen, 0x114 to 0x0853C170, 0x118 to 0x0853C170, 0x11C to 0x0853C46C))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(0x10 to 0x00000100, *tail, *chosen, 0x114 to 0x0853C46C, 0x118 to 0x0853C170, 0x11C to 0x0853C46C))
        // Switched in: the party's pointers gone (its +0x104 stays), back to the battle.
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE, input(*tail, *chosen))
        // A level up with four moves: FORGET / KEEP OLD MOVES, the moves' list, a move's page with FORGET; once it's
        // forgotten ("1, 2, and... Poof!") the list's other words stay a moment, its +0x1F0 gone.
        val learned = arrayOf(*chosen, 0x1CC to 0x00000003)
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(*tail, *learned, 0x1C0 to 0x085425CC, 0x1C4 to 0x085425CC, 0x1C8 to 0x00000001))
        val list = arrayOf(0x1D0 to 0x083E5FE4, 0x1D4 to 0x145E5CD4, 0x1D8 to 0x084E6094, 0x1E0 to 0x08204350, 0x1E4 to 0x00000062)
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(*tail, *learned, *list, 0x1EC to 0x085425CC, 0x1F0 to 0x085425CC))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN,
            input(*tail, *learned, *list, 0x1E8 to 0x01030700, 0x1EC to 0x085426F8, 0x1F0 to 0x085425CC))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE,
            input(*tail, *learned, *list, 0x1E8 to 0x01030301, 0x1EC to 0x085426F8))
        // Without the offsets (another game's controller) none of it counts.
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE,
            Gen6Reader.battleInput(ui(0x10 to 0x00000100, 0x1C0 to 0x0853C170), c.bagUiAt))
    }

    /** Pokemon Y headless (2026-12-02, n3ds_dump, a wild battle on Route 2): the bag counts as open only while its own
     * screen is at the controller's +0x170 (the bag's 1 at +0x10 stays through a whole catch), and the nickname keyboard
     * after a catch is a screen of its own, not the battle; the Pokedex page before it stays the battle (its touch screen
     * is the battle's, dimmed). */
    @Test fun catchScreensOnOneScreen() {
        val c = Gen6Reader.configFor(N3dsCart.POKEMON_Y_USA)!!
        assertEquals(0x170, c.bagUiAt)
        assertEquals(0x170, Gen6Reader.configFor(N3dsCart.POKEMON_X_LEGACY)!!.bagUiAt)
        fun bytes(hex: String) = hex.split(' ').map { it.toInt(16).toByte() }.toByteArray()
        fun controller(bagScreen: String): ByteArray = ByteArray(Gen6Reader.battleUiBytes(c)).also { ui ->
            ui[0x10] = 1
            bytes(bagScreen).copyInto(ui, 0x16C)
        }
        // The bag up: its screen's pointers; a ball thrown: zeros, the 1 left.
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN,
            Gen6Reader.battleInput(controller("01 00 00 00 34 bf 56 08"), c.bagUiAt))
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE,
            Gen6Reader.battleInput(controller("00 03 00 00 00 00 00 00"), c.bagUiAt))
        // The party has no such screen: its 2 as before.
        val party = ByteArray(Gen6Reader.battleUiBytes(c)).also { it[0x10] = 2 }
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN, Gen6Reader.battleInput(party, c.bagUiAt))
        // The bag after the battle's first move: +0x11's 2 beside its 1.
        assertEquals(com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN,
            Gen6Reader.battleInput(controller("01 00 00 00 34 bf 56 08").also { it[0x11] = 2 }, c.bagUiAt))
        assertEquals(Gen6Reader.Scene.SCREEN,
            Gen6Reader.sceneOf("DllCaptureRegister\nDllBattle\nDllTownmap\nDllZukan\nDllBackGround\nDllStrInput", null, c))
        assertEquals(Gen6Reader.Scene.BATTLE,
            Gen6Reader.sceneOf("DllCaptureRegister\nDllBattle\nDllTownmap\nDllZukan\nDllBackGround", null, c))
        // A contest (Omega Ruby headless, 2026-12-20): drawn by the battle's module, with no menu of the battle's.
        assertEquals(Gen6Reader.Scene.SCREEN,
            Gen6Reader.sceneOf("DllContestCommon\nDllContestOhirome\nDllBattle\nDllBackGround", null, Gen6Reader.POKEMON_ORAS_USA))
    }

    /**
     * The foe's side of a battle, on a made-up heap laid out as the game's (found in real dumps: [aRealBattlesFoe]): the
     * battler's record names its Pokémon object and the battle's table of parties; the foe's party lists its members;
     * each object's word at +4 is its record, the party stats 0x158 on.
     */
    @Test fun readsTheFoesSide() {
        val c = Gen6Reader.POKEMON_X_USA
        val base = 0x08100000
        val heap = ByteArray(0x4000)
        val h = ByteBuffer.wrap(heap).order(ByteOrder.LITTLE_ENDIAN)
        val table = 0x100; val party = 0x1000
        fun obj(i: Int) = 0x2000 + i * 0x200
        h.putInt(table + 4, base + party)
        fun put(i: Int, ec: Int, species: Int, tid: Int, sid: Int) {
            val plain = mon(ec)
            val p = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN)
            p.putShort(0x08, species.toShort()); p.putShort(0x0C, tid.toShort()); p.putShort(0x0E, sid.toShort())
            var sum = 0
            for (k in 8 until Gen6Reader.STORED_SIZE step 2) sum += p.getShort(k).toInt() and 0xFFFF
            p.putShort(6, sum.toShort())
            val stored = encrypt(plain)
            val core = obj(i) + 0x40
            h.putInt(obj(i) + 4, base + core)
            stored.copyInto(heap, core, 0, Gen6Reader.STORED_SIZE)
            stored.copyInto(heap, core + c.partyStatsAt, Gen6Reader.STORED_SIZE, Gen6Reader.PARTY_SIZE)
            h.putInt(party + 4 * i, base + obj(i))
        }
        put(0, 0x011DE1FB, 25, 111, 222)
        put(1, 0x53E9935E, 658, 111, 222)
        h.putInt(party + 0x18, 2)
        val memory = Gen6Reader.Memory { a, n -> if (a - base < 0 || a - base + n > heap.size) null else heap.copyOfRange(a - base, a - base + n) }
        val foe = Gen6Reader.BattleMon(658, 100, 250, 289, emptyList(), source = base + obj(1), battle = base + table + 0x74)
        val side = Gen6Reader.foeSide(c, foe, memory)!!
        assertEquals(listOf(25, 658), side.team.map { it.species })
        assertEquals(1, side.activeIndex)
        assertEquals(listOf(base + obj(0), base + obj(1)), side.objects)
        assertEquals(10, side.active.nature)
        // The player's own ID on it: wild. Any other: a trainer's.
        assertTrue(Gen6Reader.isWild(side.active, 111, 222))
        assertTrue(!Gen6Reader.isWild(side.active, 111, 223))
        // The record's Pokémon must be the species the battle shows, else nothing is read from it.
        assertEquals(null, Gen6Reader.foeSide(c, foe.copy(species = 1), memory))
        // A table that doesn't lead to a party listing it: the one Pokémon alone.
        assertEquals(listOf(658), Gen6Reader.foeSide(c, foe.copy(battle = base + 0x3000), memory)!!.team.map { it.species })
        assertEquals(null, Gen6Reader.foeSide(c, foe.copy(source = 0), memory))
        // The record's two words, where the whole record is read.
        val rec = ByteArray(Gen6Reader.battleMonBytes(c))
        val r = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN)
        r.putInt(0, base + obj(1)); r.putShort(0xC, 658); r.putShort(0xE, 289); r.putShort(0x10, 250); rec[0x18] = 100
        r.putInt(Gen6Reader.RECORD_BATTLE, base + table + 0x74)
        val read = Gen6Reader.battleMon(rec, c.battleMovesAt)!!
        assertEquals(base + obj(1) to base + table + 0x74, read.source to read.battle)
    }

    /**
     * Sun / Moon's foe on a made-up heap laid out as Ultra Sun's ([aRealBattlesFoe]): the object's +4 is the record, its
     * +8 the party stats apart (encrypted on their own, the record's key), the record +0x2F8 points 0xD4 into the table.
     */
    @Test fun readsSunMoonsFoeSide() {
        val c = Gen6Reader.POKEMON_USUM
        val base = 0x30002000
        val heap = ByteArray(0x4000)
        val h = ByteBuffer.wrap(heap).order(ByteOrder.LITTLE_ENDIAN)
        val table = 0x100; val party = 0x1000
        fun obj(i: Int) = 0x2000 + i * 0x200
        h.putInt(table + 4, base + party)
        fun put(i: Int, ec: Int, species: Int, tid: Int, sid: Int) {
            val plain = mon(ec)
            val p = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN)
            p.putShort(0x08, species.toShort()); p.putShort(0x0C, tid.toShort()); p.putShort(0x0E, sid.toShort())
            var sum = 0
            for (k in 8 until Gen6Reader.STORED_SIZE step 2) sum += p.getShort(k).toInt() and 0xFFFF
            p.putShort(6, sum.toShort())
            val stored = encrypt(plain)
            val core = obj(i) + 0x40
            val stats = obj(i) + 0x140
            h.putInt(obj(i) + 4, base + core)
            h.putInt(obj(i) + 8, base + stats)
            stored.copyInto(heap, core, 0, Gen6Reader.STORED_SIZE)
            stored.copyInto(heap, stats, Gen6Reader.STORED_SIZE, Gen6Reader.PARTY_SIZE)
            h.putInt(party + 4 * i, base + obj(i))
        }
        put(0, 0x011DE1FB, 785, 39137, 29673)
        h.putInt(party + 0x18, 1)
        val memory = Gen6Reader.Memory { a, n -> if (a - base < 0 || a - base + n > heap.size) null else heap.copyOfRange(a - base, a - base + n) }
        val rec = ByteArray(Gen6Reader.battleMonBytes(c))
        val r = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN)
        r.putInt(0, base + obj(0)); r.putShort(0xC, 785); r.putShort(0xE, 289); r.putShort(0x10, 250); rec[0x18] = 100
        r.putInt(c.recordBattle, base + table + 0xD4)
        val foe = Gen6Reader.battleMon(rec, c)!!
        assertEquals(base + table + 0xD4, foe.battle)
        val side = Gen6Reader.foeSide(c, foe, memory)!!
        assertEquals(listOf(785), side.team.map { it.species })
        // The party stats from where +8 points, decrypted with the record's key.
        assertEquals(100, side.active.level)
        assertEquals(289, side.active.maxHp)
        assertEquals(250, side.active.hp)
        assertTrue(Gen6Reader.isWild(side.active, 39137, 29673))
        // An object whose +8 isn't a heap pointer: nothing.
        h.putInt(obj(0) + 8, 0)
        assertEquals(null, Gen6Reader.paramMon(c, base + obj(0), memory))
    }

    /**
     * Sun / Moon's battler record: the battle's stats (Attack, Defense, Sp. Atk, Sp. Def, Speed) at +0x1DA and seven
     * stages 0x10 on (6 = none), as an Ultra Sun and a Moon battle keep them; handed over in the companion's order.
     */
    @Test fun readsSunMoonsBattleStatsAndStages() {
        val c = Gen6Reader.POKEMON_SM_USA
        val rec = ByteArray(Gen6Reader.battleMonBytes(c))
        val r = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN)
        r.putShort(0xC, 735); r.putShort(0xE, 137); r.putShort(0x10, 137); rec[0x18] = 42
        intArrayOf(104, 67, 66, 55, 40).forEachIndexed { i, v -> r.putShort(c.recordStatsAt + 2 * i, v.toShort()) }
        byteArrayOf(8, 6, 6, 6, 4, 6, 5).copyInto(rec, c.recordStatsAt + 0x10)
        val mon = Gen6Reader.battleMon(rec, c)!!
        assertEquals(listOf(104, 67, 40, 66, 55), mon.stats)
        assertEquals(listOf(2, 0, -2, 0, 0, 0, -1), mon.stages)
        // A stage past +6 isn't a stage: none read.
        rec[c.recordStatsAt + 0x10] = 13
        assertEquals(null, Gen6Reader.battleMon(rec, c)!!.stages)
        // X's are Omega Ruby's places (headless, 2026-12-15: a Lv6 starter after the foe's Growl, Attack one stage down).
        val x = Gen6Reader.POKEMON_X_USA
        val own = ByteArray(Gen6Reader.battleMonBytes(x))
        val o = ByteBuffer.wrap(own).order(ByteOrder.LITTLE_ENDIAN)
        o.putShort(0xC, 650); o.putShort(0xE, 24); o.putShort(0x10, 24); own[0x18] = 6
        intArrayOf(12, 15, 10, 9, 11).forEachIndexed { i, v -> o.putShort(x.recordStatsAt + 2 * i, v.toShort()) }
        byteArrayOf(5, 6, 6, 6, 6, 6, 6).copyInto(own, x.recordStagesAt)
        val read = Gen6Reader.battleMon(own, x)!!
        assertEquals(listOf(12, 15, 11, 10, 9), read.stats)
        assertEquals(listOf(-1, 0, 0, 0, 0, 0, 0), read.stages)
    }

    /**
     * Omega Ruby / Alpha Sapphire's battler record: the stats at +0xF6 in Sun / Moon's order and the stages at +0x104,
     * 0xE on (an Omega Ruby battle: Nasty Plot put the Sp. Atk byte from 6 to 8, Howl the foe's Attack byte to 7).
     */
    @Test fun readsOmegaRubysBattleStatsAndStages() {
        val c = Gen6Reader.POKEMON_ORAS_USA
        val rec = ByteArray(Gen6Reader.battleMonBytes(c))
        val r = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN)
        r.putShort(0xC, 482); r.putShort(0xE, 300); r.putShort(0x10, 219); rec[0x18] = 100
        intArrayOf(245, 159, 382, 212, 248).forEachIndexed { i, v -> r.putShort(0xF6 + 2 * i, v.toShort()) }
        r.putShort(0x100, 3341); r.putShort(0x102, 530)
        byteArrayOf(6, 6, 8, 6, 6, 6, 6).copyInto(rec, 0x104)
        val mon = Gen6Reader.battleMon(rec, c)!!
        assertEquals(listOf(245, 159, 248, 382, 212), mon.stats)
        assertEquals(listOf(0, 0, 0, 2, 0, 0, 0), mon.stages)
    }

    /** FOE TEAM's member that's out follows the battle record's HP; a record of another Pokémon changes nothing. */
    @Test fun foeTeamFollowsTheBattlersHp() {
        fun mon(species: Int, hp: Int) = MonView(species = species, name = "", level = 50, hp = hp, maxHp = hp, status = "", types = emptyList(), iconAsset = null)
        val team = listOf(mon(25, 100), mon(658, 140))
        val out = Gen6Reader.BattleMon(658, 50, 0, 140, emptyList())
        val now = N3dsCompanionData.withActiveHp(team, 1, out)
        assertEquals(listOf(100, 0), now.map { it.hp })
        assertEquals("FNT", now[1].status)
        assertEquals(team, N3dsCompanionData.withActiveHp(team, 1, out.copy(species = 25)))
        assertEquals(team, N3dsCompanionData.withActiveHp(team, -1, out))
    }

    /**
     * The foe's side of a battle from a real game's memory. Opt-in: POKEDAISY_N3DS_BATTLE_DUMPS names a folder of
     * n3ds_dump `dump` folders taken at a battle's command menu, Omega Ruby's, (named x...) X's, (sm...) Sun / Moon's or (us...)
     * Ultra Sun / Ultra Moon's (never committed: game memory). Each must
     * give the foe that's out as its own record, alone in a wild battle's party and carrying the player's trainer ID.
     */
    @Test fun aRealBattlesFoe() {
        val root = System.getenv("POKEDAISY_N3DS_BATTLE_DUMPS")?.let(::File)
        assumeTrue(root != null && root.isDirectory)
        var seen = 0
        for (dump in root!!.listFiles { f -> f.isDirectory }!!.sortedBy { it.name }) {
            // A folder named x... is an X / Y dump, sm... Sun / Moon's, us... Ultra Sun / Ultra Moon's; any other Omega Ruby's.
            val c = when {
                dump.name.startsWith("x") -> Gen6Reader.POKEMON_X_USA
                dump.name.startsWith("sm") -> Gen6Reader.POKEMON_SM_USA
                dump.name.startsWith("us") -> Gen6Reader.POKEMON_USUM
                else -> Gen6Reader.POKEMON_ORAS_USA
            }
            val regions = dump.listFiles { f -> f.name.endsWith(".bin") }!!.map { it.name.removeSuffix(".bin").toLong(16).toInt() to it }
            val memory = Gen6Reader.Memory { address, n ->
                val (base, file) = regions.firstOrNull { (b, f) -> address >= b && address.toLong() + n <= b.toLong() + f.length() } ?: return@Memory null
                java.io.RandomAccessFile(file, "r").use { r -> r.seek((address - base).toLong()); ByteArray(n).also(r::readFully) }
            }
            fun word(at: Int) = ByteBuffer.wrap(memory.read(at, 4)!!).order(ByteOrder.LITTLE_ENDIAN).getInt()
            val foeAt = if (c.battleUi == 0) word(c.battlerFoe) else {
                val panel = Gen6Reader.commandPanel(memory.read(c.battleUi, Gen6Reader.battleUiBytes(c)))
                if (panel == 0) continue
                word(panel + c.panelFoe)
            }
            val foe = Gen6Reader.battleMon(memory.read(foeAt, Gen6Reader.battleMonBytes(c)), c)!!
            assertTrue(Gen6Reader.inHeap(foe.source) && Gen6Reader.inHeap(foe.battle))
            val side = Gen6Reader.foeSide(c, foe, memory)!!
            assertEquals(foe.species, side.active.species)
            assertEquals(foe.level, side.active.level)
            assertEquals(foe.maxHp, side.active.maxHp)
            assertEquals(foe.moves.map { it.id }, side.active.moves.filter { it != 0 }.toList())
            // Where the record's stats are read (Sun / Moon, Omega Ruby), they're the party's. No stage moved at a battle's
            // start; a dump named ...-moved is from later in one (each stage then within -6..+6).
            foe.stats?.let { assertEquals(side.active.stats.toList(), it) }
            foe.stages?.let { st -> if (dump.name.endsWith("-moved")) assertTrue(st.all { it in -6..6 }) else assertEquals(List(7) { 0 }, st) }
            assertEquals(1, side.team.size)
            assertEquals(0, side.activeIndex)
            assertTrue(side.active.ivs.all { it in 0..31 } && side.active.nature in 0..24)
            val status = memory.read(c.myStatus, 4)!!
            val id = ByteBuffer.wrap(status).order(ByteOrder.LITTLE_ENDIAN)
            assertTrue(Gen6Reader.isWild(side.active, id.getShort(0).toInt() and 0xFFFF, id.getShort(2).toInt() and 0xFFFF))
            assertTrue(!Gen6Reader.isWild(side.active, 1, 2))
            println("\nBATTLE ${dump.name}: team ${side.team.size} wild ${Gen6Reader.isWild(side.active, id.getShort(0).toInt() and 0xFFFF, id.getShort(2).toInt() and 0xFFFF)} species ${side.active.species} Lv${side.active.level} nature ${side.active.nature} ivs ${side.active.ivs.toList()} shiny ${side.active.shiny} item ${side.active.heldItem} ability ${side.active.ability}")
            seen++
        }
        assertTrue(seen > 0)
    }

    /**
     * Trainer and double battles from a real game's memory, read as the session reads them: the controller or Sun / Moon's
     * menu, every battler out, the foes' side, the player's battle party. Opt-in: POKEDAISY_N3DS_TRAINER_DUMPS names a
     * folder of n3ds_dump `dump` folders, named as [aRealBattlesFoe]'s with -<own>v<foes>-<input>-<asked> at the end
     * (x-2v2-6-0: X, two against two, the "which target" screen for the first one). Never committed: game memory.
     */
    @Test fun aRealTrainersBattlers() {
        val root = System.getenv("POKEDAISY_N3DS_TRAINER_DUMPS")?.let(::File)
        assumeTrue(root != null && root.isDirectory)
        var seen = 0
        for (dump in root!!.listFiles { f -> f.isDirectory }!!.sortedBy { it.name }) {
            val (sides, input, asked) = dump.name.split('-').takeLast(3)
            val (own, foes) = sides.split('v').map { it.toInt() }
            val c = when {
                dump.name.startsWith("x") -> Gen6Reader.POKEMON_X_USA
                dump.name.startsWith("sm") -> Gen6Reader.POKEMON_SM_USA
                dump.name.startsWith("us") -> Gen6Reader.POKEMON_USUM
                else -> Gen6Reader.POKEMON_ORAS_USA
            }
            val regions = dump.listFiles { f -> f.name.endsWith(".bin") }!!.map { it.name.removeSuffix(".bin").toLong(16).toInt() to it }
            val memory = Gen6Reader.Memory { address, n ->
                val (base, file) = regions.firstOrNull { (b, f) -> address >= b && address.toLong() + n <= b.toLong() + f.length() } ?: return@Memory null
                java.io.RandomAccessFile(file, "r").use { r -> r.seek((address - base).toLong()); ByteArray(n).also(r::readFully) }
            }
            fun word(at: Int) = memory.read(at, 4)?.let { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).getInt() }
            var base = 0
            var asking = 0
            val state = if (c.battleUi != 0) {
                val at = Gen6Reader.chained(c.battleUiRoot, c.battleUiPath, ::word)!!
                val ui = memory.read(at, Gen6Reader.battleUiBytes(c))!!
                assertTrue(dump.name, Gen6Reader.battleUiAtMenu(ui) || Gen6Reader.battleUiAtScreen(ui, c))
                base = Gen6Reader.commandPanel(ui)
                Gen6Reader.battleInput(ui, c.bagUiAt)
            } else {
                asking = word(Gen6Reader.chained(c.battleMenu, c.battleAskingPath, ::word)!!) ?: 0
                val menu = memory.read(Gen6Reader.chained(c.battleMenu, c.battleMenuPath, ::word)!!, 1)!![0].toInt()
                val sub = memory.read(Gen6Reader.chained(c.battleMenu, c.battleSubmenuPath, ::word)!!, 1)!![0].toInt()
                Gen6Reader.battleInputSm(menu, sub)
            }
            assertEquals(dump.name, input.toInt(), state)
            if (c.battleUi != 0 && base == 0) { seen++; continue }  // The party up: the session keeps the battlers it read.
            val (at, count) = Gen6Reader.battlerWords(c)
            val places = c.battlePlacesPath?.let { Gen6Reader.chained(c.battleMenu, it, ::word) }?.let { memory.read(it, Gen6Reader.BATTLE_PLACES_BYTES) }
            val records = Gen6Reader.battlerRecords(c, IntArray(count) { word(base + at + 4 * it) ?: 0 }, places)
            fun mon(rec: Int) = Gen6Reader.battleMon(memory.read(rec, Gen6Reader.battleMonBytes(c)), c)
            val lead = mon(records.own[0])!!
            val players = records.own.mapNotNull { r -> mon(r)?.takeIf { it.battle == lead.battle }?.let { r to it } }
            val against = records.foes.mapNotNull { mon(it)?.takeIf { m -> m.battle == lead.battle } }
            println("BATTLERS ${dump.name}: ${players.map { it.second.species to it.second.level }} vs ${against.map { it.species to it.level }}")
            assertEquals(dump.name, own, players.size)
            assertEquals(dump.name, foes, against.size)
            assertEquals(dump.name, asked.toInt(), players.indexOfFirst { it.first == (records.asking.takeIf { a -> a != 0 } ?: asking) })
            val side = Gen6Reader.foeSide(c, against[0], memory)!!
            assertTrue(dump.name, against.all { it.source in side.objects })
            for (f in against) assertEquals(dump.name, f.species, side.team[side.objects.indexOf(f.source)].species)
            for ((_, p) in players) assertEquals(dump.name, 5, p.stats!!.size)
            val list = Gen6Reader.playerList(c, lead, memory)!!
            assertTrue(dump.name, players.all { it.second.source in list })
            seen++
        }
        assertTrue(seen > 0)
    }

    /** The HUD's steps left: Omega Ruby's count is the steps, Sun's and Ultra Sun's twice them (500 for a Max Repel), all
     * headless. */
    @Test fun repelStepsByGame() {
        val oras = Gen6Reader.POKEMON_ORAS_USA.save!!
        val usum = Gen6Reader.POKEMON_USUM.save!!
        assertEquals(0x16BFE, oras.repel)
        assertEquals(247, Gen6Reader.repelSteps(247, oras))
        assertEquals(0x2024, usum.repel)
        assertEquals(250, Gen6Reader.repelSteps(500, usum))
        assertEquals(243, Gen6Reader.repelSteps(485, usum))
        assertEquals(1, Gen6Reader.repelSteps(1, usum))
        assertEquals(0, Gen6Reader.repelSteps(0, usum))
        val sm = Gen6Reader.POKEMON_SM_USA.save!!
        assertEquals(0x1F64, sm.repel)
        assertEquals(247, Gen6Reader.repelSteps(494, sm))
        // X (a Max Repel: 250, 248 after two steps), one byte; Y and the Legacy hacks from their own bag.
        val x = Gen6Reader.POKEMON_X_USA.save!!
        assertEquals(0x160D6, x.repel)
        assertEquals(248, Gen6Reader.repelSteps(0x0100 or 248, x))
    }

    /** A game's memory with a save [by] bytes past where [c] says and its static module [pages] on: zeros elsewhere. */
    private fun memory(c: Gen6Reader.Config, by: Int, pages: Int): Gen6Reader.Memory {
        val record = encrypt(mon(0x011DE1FB))
        val at = HashMap<Int, Byte>()
        fun put(where: Int, b: ByteArray) = b.forEachIndexed { i, v -> at[where + i] = v }
        put(c.party + by, record.copyOf(Gen6Reader.STORED_SIZE))
        put(c.party + by + c.partyStatsAt, record.copyOfRange(Gen6Reader.STORED_SIZE, Gen6Reader.PARTY_SIZE))
        put(c.myStatus + by + c.languageAt, byteArrayOf(2))
        put(c.myStatus + by + c.nameAt, "Daisy".toByteArray(Charsets.UTF_16LE))
        put(c.staticModule + pages * 0x1000 + 0x80, "CRO0".toByteArray())
        return Gen6Reader.Memory { a, n -> ByteArray(n) { at[a + it] ?: 0 } }
    }

    /** An update moves a game's save data and its module: found again near the mapped place (Y 1.5 and Alpha Sapphire 1.4
     * stayed on LOADING, Discord 2026-12-07). */
    @Test fun findsAnUpdatedGamesData() {
        for (c in listOf(Gen6Reader.POKEMON_X_USA, Gen6Reader.POKEMON_ORAS_USA, Gen6Reader.POKEMON_SM_USA, Gen6Reader.POKEMON_USUM))
            for ((by, pages) in listOf(0 to 0, 0x10 to 4, 0x2A8 to 9, -0x40 to -1)) {
                val m = memory(c, by, pages)
                assertEquals(by, Gen6Reader.findShift(c, m))
                assertEquals(c.staticModule + pages * 0x1000, Gen6Reader.findModule(c, m))
            }
    }

    @Test fun findsNothingBeforeASaveIsLoaded() {
        val empty = Gen6Reader.Memory { _, n -> ByteArray(n) }
        assertNull(Gen6Reader.findShift(Gen6Reader.POKEMON_ORAS_USA, empty))
        assertNull(Gen6Reader.findModule(Gen6Reader.POKEMON_ORAS_USA, empty))
        assertNull(Gen6Reader.findShift(Gen6Reader.POKEMON_ORAS_USA) { _, _ -> null })
    }

    /** X / Y 1.5 is what X Legacy is built on: its whole table. Another game's: every save address moved alike, its roots kept. */
    @Test fun anUpdatedGamesTable() {
        val x = Gen6Reader.POKEMON_X_USA
        assertTrue(Gen6Reader.updated(x, 0, x.staticModule) === x)
        assertEquals(Gen6Reader.POKEMON_X_LEGACY, Gen6Reader.updated(x, 0x10, 0x012BA000))
        assertEquals(Gen6Reader.POKEMON_X_LEGACY, Gen6Reader.updated(x, 0x10, x.staticModule))
        val c = Gen6Reader.POKEMON_ORAS_USA
        val u = Gen6Reader.updated(c, 0x18, c.staticModule + 0x3000)
        assertEquals(listOf(c.party + 0x18, c.myStatus + 0x18, c.bag + 0x18, c.zone + 0x18, c.staticModule + 0x3000), listOf(u.party, u.myStatus, u.bag, u.zone, u.staticModule))
        assertEquals(c.fieldMenuRoot, u.fieldMenuRoot)
        assertEquals(0x18, u.shift)
        // Moon's zone and hold are roots apart from the save's data: only the save moves.
        val sm = Gen6Reader.POKEMON_SM_USA
        val v = Gen6Reader.updated(sm, 0x18, sm.staticModule)
        assertEquals(listOf(sm.party + 0x18, sm.zone), listOf(v.party, v.zone))
    }
}
