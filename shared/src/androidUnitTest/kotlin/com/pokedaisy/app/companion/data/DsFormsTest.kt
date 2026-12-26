package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The forms of the DS games numbered as retail ([DsForms]): Rotom's, Deoxys's, Shaymin's and the rest, read from each cart
 * (these skip without the ROMs: `-DromDir=`'s ../nds/), their pictures, and a party, a battle and a box holding them.
 * The battles' form bytes were read in the games themselves (2026-12-21, nds_dump): a Rotom, a Deoxys and a Wormadam in
 * Black's Battle Subway and Black 2's sea, a Rotom in HeartGold's and Platinum's wild battles. POKEDAISY_DS_FORM_DUMPS names a folder of
 * those `<black|black2|heartgold|platinum>/mainram.bin`, never committed.
 */
class DsFormsTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")

    @After
    fun reset() {
        DsForms.data = null
        NdsArt.names = null
        DsBoxes.reset()
        activeGame = GameKind.FIRERED
    }

    private fun cart(name: String) = File(nds, "$name.nds").also { assumeTrue("no ROM at $it", it.isFile) }

    private fun load(rom: File, kind: GameKind): DsForms.Data {
        activeGame = kind
        NdsArt.names = NdsArt.readNames(rom.toOkioPath())
        return NdsArt.readForms(rom.toOkioPath())!!.also { DsForms.data = it }
    }

    /** Deoxys's attack form, Rotom's heat one, Shaymin's sky one: the same pictures in both games of a generation. */
    private val pinnedGen5 = pins(3695176554, 39880293, 1642394263)
    private val pinnedGen4 = pins(3531529967, 1318199910, 1731452513)
    private fun pins(attack: Long, heat: Long, sky: Long) =
        mapOf(DsForms.idOf(386, 1) to attack, DsForms.idOf(479, 1) to heat, DsForms.idOf(492, 1) to sky)

    private val rotom = (1..5).map { DsForms.idOf(479, it) }
    private fun DsForms.Data.second(ids: List<Int>) = ids.map { types.getValue(it).type2 }

    @Test
    fun `an id of a form's own, and its species back`() {
        val id = DsForms.idOf(649, 31)
        assertTrue(DsForms.isForm(id) && !DsForms.isForm(1546))
        assertEquals(649, DsForms.speciesOf(id))
        assertEquals(650, DsForms.speciesOf(650))                       // Black's egg is no form
        assertEquals(479, DsForms.formSpecies(479, 1))                  // no cart read
        activeGame = GameKind.EMERALD
        assertEquals(id, baseSpeciesOf(id))                             // a GBA game's ids are its own
        activeGame = GameKind.PLATINUM
        assertEquals(649, baseSpeciesOf(id))
    }

    /** Every Gen 5 cart: the same forms by species, whatever its records' numbers; its own types. */
    @Test
    fun `the Gen 5 carts`() {
        val bw = listOf("Pokemon - Black Version (USA, Europe) (NDSi Enhanced)", "Pokemon - White Version (USA, Europe) (NDSi Enhanced) [b]",
            "Pokemon Blaze Black (v3.1) (Full)", "Pokemon Blaze Black (v3.1) (Clean)", "Pokemon Volt White (v3.1) (Full)", "Pokemon Volt White (v3.1) (Clean)",
            "Pokemon - Version Noire (France) (NDSi Enhanced)", "Pocket Monsters - White (Japan) (NDSi Enhanced)")
        val b2w2 = listOf("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)", "Pokemon - White Version 2 (USA, Europe) (NDSi Enhanced) [b]",
            "Pokemon Blaze Black 2 Redux (v1.4.1) (EVless)", "Pokemon Volt White 2 Redux (v1.4.1) (EVless)", "Pokemon Black 2 251 Edition (v2.1)")
        val present = (bw + b2w2).filter { File(nds, "$it.nds").isFile }
        assumeTrue("no Gen 5 ROMs in $nds", present.isNotEmpty())
        val inBw = mapOf(351 to 3, 386 to 3, 413 to 2, 479 to 5, 487 to 1, 492 to 1, 550 to 1, 555 to 1, 648 to 1)
        val inB2w2 = inBw + mapOf(641 to 1, 642 to 1, 645 to 1, 646 to 2, 647 to 1)
        for (name in present) {
            val d = load(cart(name), if (name in bw) GameKind.BLACK else GameKind.BLACK2)
            assertEquals(name, if (name in bw) inBw else inB2w2, d.forms.groupingBy { it.species }.eachCount())
            assertEquals(name, (1..5).toList(), d.forms.filter { it.species == 479 }.map { it.form })
            assertEquals(name, listOf(10, 11, 15, 2, 12), d.second(rotom))                  // Fire, Water, Ice, Flying, Grass
            assertEquals(name, 12 to 2, d.types.getValue(DsForms.idOf(492, 1)).let { it.type1 to it.type2 })
            // HP, Attack, Defense, Speed, Sp. Atk, Sp. Def: the attack form's in every one of these.
            assertArrayEquals(name, byteArrayOf(50, 180.toByte(), 20, 150.toByte(), 180.toByte(), 20), d.personal(DsForms.idOf(386, 1))!!.copyOf(6))
            assertTrue(name, speciesName(479).let { it.isNotEmpty() && it[0] != '#' && "Species" !in it })
            assertEquals(name, speciesName(479), speciesName(rotom[4]))
        }
    }

    /** Every Gen 4 cart: the same records in all of them, each with the types its hack gave them. */
    @Test
    fun `the Gen 4 carts`() {
        val carts = listOf(
            "Pokemon - Platinum Version (USA) (Rev 1)" to GameKind.PLATINUM, "Pokemon - Platinum Version (USA)" to GameKind.PLATINUM,
            "Pokemon Renegade Platinum (v1.3.0)" to GameKind.PLATINUM, "Pokemon Following Platinum (v1.1.3)" to GameKind.PLATINUM,
            "Pokemon Platinum Redux (v4.0)" to GameKind.PLATINUM, "Pokemon - HeartGold Version (USA)" to GameKind.HEARTGOLD,
            "Pokemon - SoulSilver Version (USA)" to GameKind.HEARTGOLD, "Pokemon Sacred Gold (v1.05) (Complete)" to GameKind.HEARTGOLD,
            "Pokemon Storm Silver (v1.05) (Complete)" to GameKind.HEARTGOLD,
        ).filter { File(nds, "${it.first}.nds").isFile }
        assumeTrue("no Gen 4 ROMs in $nds", carts.isNotEmpty())
        for ((name, kind) in carts) {
            val d = load(cart(name), kind)
            assertEquals(name, mapOf(386 to 3, 413 to 2, 487 to 1, 492 to 1, 479 to 5), d.forms.groupingBy { it.species }.eachCount())
            assertEquals(name, (503..507).toList(), rotom.map { id -> d.forms.first { it.id == id }.record })
            if (" - " in name) assertEquals(name, List(5) { 7 }, d.second(rotom))           // Electric / Ghost, all of them
            val attack = d.personal(DsForms.idOf(386, 1))!!.copyOf(6)
            // (Platinum Redux gave it 90 HP and more.)
            if ("Redux" !in name) assertArrayEquals(name, byteArrayOf(50, 180.toByte(), 20, 150.toByte(), 180.toByte(), 20), attack)
            else assertEquals(name, 90, attack[0].toInt())
            assertFalse(name, d.personal(rotom[0])!!.copyOf(6).contentEquals(NdsArt.readSaveTables(cart(name).toOkioPath())?.baseStats(479)?.map { it.toByte() }?.toByteArray() ?: ByteArray(0)))
            assertTrue(name, speciesName(479).let { it.isNotEmpty() && it[0] != '#' && "Species" !in it })
            assertEquals(name, speciesName(479), speciesName(rotom[4]))
        }
    }

    @Test
    fun `Diamond and Pearl - Deoxys's and Wormadam's`() {
        for (name in listOf("Pokemon - Diamond Version (USA) (Rev 5)", "Pokemon - Pearl Version (USA) (Rev 5)")) {
            val d = load(cart(name), GameKind.PLATINUM)
            assertEquals(name, mapOf(386 to 3, 413 to 2), d.forms.groupingBy { it.species }.eachCount())
        }
    }

    /** Carts with forms among their own species have their own reader. */
    @Test
    fun `the hacks with their own numbering aren't read as retail's`() {
        val own = listOf("Pokemon Boundless Black 2 (v1.0)", "Pokemon HG Reloaded (v0.9.6.4)", "Pokemon Heartfelt Gold (v1.0.15)",
            "Pokemon Origin HeartGold (v4.0.3) (EN 1.0.0-rc8)").map { File(nds, "$it.nds") }.filter { it.isFile }
        assumeTrue("none of them in $nds", own.isNotEmpty())
        for (rom in own) assertNull(rom.name, NdsArt.readForms(rom.toOkioPath()))
    }

    // ---- the art and the DEX's rows ----

    /** The CRC32 of a picture's ARGB pixels, clear ones as 0 (never the picture itself). */
    private fun pixels(f: File): Long = java.util.zip.CRC32().also { crc ->
        for (p in RomArt.Image.decodePng(f.readBytes())!!.argb) (if (p ushr 24 == 0) 0 else p).let { v -> for (s in intArrayOf(24, 16, 8, 0)) crc.update((v ushr s) and 0xFF) }
    }.value

    private fun art(rom: File, icons: String, front: String, count: Int, species: List<Int>, pinned: Map<Int, Long>) {
        val out = File("build/nds-art/forms-${front.split('/')[1]}").apply { deleteRecursively(); mkdirs() }
        val d = NdsArt.readForms(rom.toOkioPath())!!
        assertTrue(NdsArt.extractTo(rom.toOkioPath(), out.toOkioPath()))
        for (f in d.forms) {
            for (dir in listOf(icons, front)) {
                val own = File(out, "$dir/${f.id}.png")
                assertTrue("$own", own.length() > 100)
                assertFalse("$own is its species' picture", own.readBytes().contentEquals(File(out, "$dir/${f.species}.png").readBytes()))
            }
        }
        for (dir in listOf(icons, front)) {
            val pictures = d.forms.map { File(out, "$dir/${it.id}.png").readBytes().contentHashCode() }
            assertEquals("two forms with one picture in $dir", pictures.size, pictures.distinct().size)
        }
        assertEquals(count, d.forms.size)
        // The right picture, not only one of its own: Black's and Black 2's were once two forms off. Looked at, then pinned.
        for ((id, crc) in pinned) assertEquals("$front/$id", crc, pixels(File(out, "$front/$id.png")))
        NdsArt.dir = out.toOkioPath()
        DsForms.data = d
        assertTrue(species.all { File(out, "$front/$it.png").isFile })
    }

    @Test
    fun `Black - each form's icon, picture and DEX row`() {
        activeGame = GameKind.BLACK
        art(cart("Pokemon - Black Version (USA, Europe) (NDSi Enhanced)"), NdsArt.BLACK_ICONS, NdsArt.BLACK_FRONT, 18, listOf(479, 649), pinnedGen5)
        rows(GEN5_DEX_BLACK)
    }

    @Test
    fun `Black 2 - each form's icon, picture and DEX row`() {
        activeGame = GameKind.BLACK2
        art(cart("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)"), NdsArt.BLACK2_ICONS, NdsArt.BLACK2_FRONT, 24, listOf(479, 649), pinnedGen5)
        rows(GEN5_DEX_BLACK2)
    }

    @Test
    fun `Platinum - each form's icon, picture and DEX row`() {
        activeGame = GameKind.PLATINUM
        art(cart("Pokemon - Platinum Version (USA) (Rev 1)"), NdsArt.PLATINUM_ICONS, NdsArt.PLATINUM_FRONT, 12, listOf(479, 493), pinnedGen4)
        rows(GEN4_DEX_PLATINUM)
    }

    @Test
    fun `HeartGold - each form's icon, picture and DEX row`() {
        activeGame = GameKind.HEARTGOLD
        art(cart("Pokemon - HeartGold Version (USA)"), NdsArt.HEARTGOLD_ICONS, NdsArt.HEARTGOLD_FRONT, 12, listOf(479, 493), pinnedGen4)
        rows(GEN4_DEX_HEARTGOLD)
    }

    /** The hack keeps retail's records for these, so their pictures are Black 2's own (they were two forms off until 2026-12-21). */
    @Test
    fun `Boundless Black 2 - retail's own forms in their own pictures`() {
        val roms = listOf(cart("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)"), cart("Pokemon Boundless Black 2 (v1.0)"))
        val out = List(2) { File("build/nds-art/forms-boundless-$it").apply { deleteRecursively(); mkdirs() } }
        for (i in 0..1) assertTrue(NdsArt.extractTo(roms[i].toOkioPath(), out[i].toOkioPath()))
        val boundless = NdsArt.readBoundless(roms[1].toOkioPath())!!
        for (f in NdsArt.readForms(roms[0].toOkioPath())!!.forms.filter { it.species in listOf(386, 413, 479, 487, 492) }) {
            val id = boundless.formSpecies(f.species, f.form)
            val own = File(out[0], "${NdsArt.BLACK2_FRONT}/${f.id}.png").readBytes()
            assertTrue("${f.species} form ${f.form}", own.contentEquals(File(out[1], "${NdsArt.BOUNDLESS_FRONT}/$id.png").readBytes()))
        }
    }

    /** A form's page is its own, and the DEX still has one page, one number and one family a species. */
    private fun rows(t: Gen4DexTables) {
        val last = if (activeGame == GameKind.PLATINUM || activeGame == GameKind.HEARTGOLD) 493 else 649
        for (n in listOf(386, 479, 492)) assertEquals(n, Gen4Dex.entry(t, n)!!.species)
        assertEquals((1..last).toList(), (1..last).mapNotNull { Gen4Dex.entry(t, it)?.species })
        assertNotNull(Gen4Dex.levelUp(t, DsForms.idOf(386, 1)))
        assertTrue(Gen4Dex.levelUp(t, DsForms.idOf(386, 1))!!.map { it.move } != Gen4Dex.levelUp(t, 386)!!.map { it.move })
        assertTrue(Gen4Dex.evolutions(t)!!.let { e -> e.keys.none(DsForms::isForm) && e.values.flatten().none { DsForms.isForm(it.to) } })
        val shaymin = Gen4Dex.ofSpecies(t, DsForms.idOf(492, 1))!!
        assertEquals(12 to 2, shaymin.type1 to shaymin.type2)
    }

    // ---- the species is what's counted ----

    @Test
    fun `DEX, hunts and holdings go by the species`() {
        load(cart("Pokemon - Black Version (USA, Europe) (NDSi Enhanced)"), GameKind.BLACK)
        assertEquals(479, baseSpeciesOf(rotom[2]))
        assertEquals(DsForms.data!!.types[rotom[2]], activeSpeciesTypeData[rotom[2]])
        assertEquals(speciesName(479), speciesName(rotom[2]))
        assertEquals(386, PokedexSource.nationalOf(POKEDEX_BLACK, DsForms.idOf(386, 1)))
        assertTrue(Hunt(0, target = 479).wants(rotom[2]))
        assertFalse(Hunt(0, target = rotom[2]).wants(479))
    }

    // ---- a party, a battle and a box ----

    /** [base]'s RAM with [bytes] over it at their addresses. */
    private fun poked(base: MemoryReader, bytes: List<Pair<Long, ByteArray>>) = object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int): ByteArray = base.readCoreMemory(addr, size).also {
            for ((at, b) in bytes) for (i in b.indices) (at + i - addr).let { o -> if (o in 0 until size) it[o.toInt()] = b[i] }
        }
    }

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, o: Int) = u16(b, o).toLong() or (u16(b, o + 2).toLong() shl 16)
    private fun put16(b: ByteArray, o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }

    /** A Gen 4 / 5 record as [species] in [form]: decrypted by its checksum, block B +0x18's top five bits set, and back. */
    private fun asForm(record: ByteArray, species: Int, form: Int): ByteArray {
        fun crypt(b: ByteArray, seed: Int) {
            var s = seed
            for (o in 8 until 136 step 2) {
                s = s * 0x41C64E6D + 0x6073
                put16(b, o, u16(b, o) xor (s ushr 16))
            }
        }
        val out = record.copyOf()
        crypt(out, u16(out, 6))
        val order = listOf("ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
            "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA")[(((u32(out, 0) shr 13) and 31) % 24).toInt()]
        put16(out, 8 + order.indexOf('A') * 32, species)
        val at = 8 + order.indexOf('B') * 32 + 0x18
        out[at] = ((out[at].toInt() and 7) or (form shl 3)).toByte()
        var sum = 0
        for (o in 8 until 136 step 2) sum += u16(out, o)
        put16(out, 6, sum and 0xFFFF)
        crypt(out, sum and 0xFFFF)
        return out
    }

    @Test
    fun `Black - three forms in the party, one out in a battle`() {
        val rom = cart("Pokemon - Black Version (USA, Europe) (NDSi Enhanced)")
        load(rom, GameKind.BLACK)
        val base = FixtureMemoryReader.load("black_battle")
        val read: (Long, Int) -> ByteArray = base::readCoreMemory
        val party = gen5Image(read, GEN5_BLACK) + GEN5_BLACK.partyOff + 8
        fun p(a: Long) = u32(read(a, 4), 0)
        val out = p(p(p(p(p(GEN5_BLACK.battle!!.gameSystemPtr) + 8) + 8) + 0x14) + 0xCC)
        val want = listOf(479 to 3, 386 to 2, 413 to 1)
        DsBoxes.gen5 = NdsArt.readGen5SaveTables(rom.toOkioPath())
        val box = gen5Image(read, GEN5_BLACK) + 0x400
        val t = readGen5Telemetry(poked(base, want.mapIndexed { i, (s, f) -> party + i * 220 to asForm(read(party + i * 220, 220), s, f) } +
            listOf(out + 0x0C to byteArrayOf(0xDF.toByte(), 1), out + 0x141 to byteArrayOf(3), box to asForm(read(party, 220), 479, 3).copyOf(136))), GEN5_BLACK)
        assertEquals(rotom[2], t.pcBoxes!!.boxes[0].mons[0]!!.species)
        assertEquals(want.map { (s, f) -> DsForms.idOf(s, f) }, t.party.take(3).map { it.species })
        assertEquals(rotom[2], t.battleMons[BATTLE_POS_PLAYER_LEFT].species)
        assertEquals(350, t.battleMons[BATTLE_POS_OPPONENT_LEFT].species)            // the foe's as it was
    }

    @Test
    fun `Platinum - a form in the party, a battle and a box`() {
        val rom = cart("Pokemon - Platinum Version (USA) (Rev 1)")
        load(rom, GameKind.PLATINUM)
        val base = FixtureMemoryReader.load("platinum_battle")
        val cfg = GEN4_PLATINUM_US
        val body = u32(base.readCoreMemory(cfg.saveDataPtr, 4), 0) + cfg.bodyOff
        val party = body + cfg.partyOff + 8
        val record = asForm(base.readCoreMemory(party, 236), 479, 5)
        DsBoxes.gen4 = NdsArt.readSaveTables(rom.toOkioPath())
        val game = DsBoxes.gen4!!
        // The same record in the PC's first box, with the form's own stats.
        val box = body + game.layout.pcOff + game.layout.boxes
        val t = readGen4Telemetry(poked(base, listOf(party to record, box to record.copyOf(136))), cfg)
        assertEquals(rotom[4], t.party[0].species)
        val boxed = t.pcBoxes!!.boxes[0].mons[0]!!
        assertEquals(rotom[4] to t.party[0].level, boxed.species to boxed.level)
        val st = boxed.stats!!
        assertEquals(gen3Stats(rotom[4], intArrayOf(50, 65, 107, 86, 105, 107), st.ivs, st.evs, st.nature, boxed.level), st.stats)
        assertEquals(listOf(50, 65, 107, 86, 105, 107), game.baseStats(rotom[4]).toList())
        assertEquals(listOf(50, 50, 77, 91, 95, 77), game.baseStats(479).toList())
        // The SAVE EDITOR writes a party form's stats as the game works them out: the form's, not plain Rotom's.
        val mon = com.pokedaisy.app.companion.data.save.Gen4BoxMon.read(record, 0, game)
        assertEquals(479 to 5, mon.species to mon.form)
        assertEquals(st.stats, game.stats(mon, boxed.level).toList())
        assertFalse(game.stats(mon, boxed.level).contentEquals(game.stats(479, boxed.level, mon.ivs, mon.evs, mon.nature)))
    }

    @Test
    fun `the games' own memory with forms in a battle`() {
        val dumps = System.getenv("POKEDAISY_DS_FORM_DUMPS")?.let(::File)?.takeIf { it.isDirectory }
        assumeTrue("no POKEDAISY_DS_FORM_DUMPS", dumps != null)
        fun ram(name: String) = object : MemoryReader {
            val b = File(dumps, "$name/mainram.bin").readBytes()
            override fun readCoreMemory(addr: Long, size: Int) = (addr - 0x02000000L).toInt().let { b.copyOfRange(it, it + size) }
        }
        fun check(name: String, rom: String, kind: GameKind, third: Int, read: (MemoryReader) -> Telemetry) {
            val d = load(cart(rom), kind)
            val t = read(ram(name))
            assertEquals(name, listOf(rotom[2], DsForms.idOf(386, 2), third), t.party.take(3).map { it.species })
            val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
            assertTrue(name, t.inBattle)
            assertEquals(name, rotom[2], me.species)
            // The game's own types for it are its record's.
            assertEquals(name, d.types.getValue(rotom[2]).let { it.type1 to it.type2 }, me.type1 to me.type2)
        }
        val sandy = DsForms.idOf(413, 1)
        val sky = DsForms.idOf(492, 1)
        check("black", "Pokemon - Black Version (USA, Europe) (NDSi Enhanced)", GameKind.BLACK, sandy) { readGen5Telemetry(it, GEN5_BLACK) }
        check("black2", "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)", GameKind.BLACK2, sandy) { readGen5Telemetry(it, GEN5_BLACK2) }
        check("platinum", "Pokemon - Platinum Version (USA) (Rev 1)", GameKind.PLATINUM, sky) { readGen4Telemetry(it, GEN4_PLATINUM_US) }
        check("heartgold", "Pokemon - HeartGold Version (USA)", GameKind.HEARTGOLD, sky) { readGen4Telemetry(it, GEN4_HEARTGOLD_US) }
    }
}
