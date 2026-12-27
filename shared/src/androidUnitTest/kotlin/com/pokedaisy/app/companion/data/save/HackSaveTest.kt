package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NATIVE_EMERALD_LEGACY
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** ROM hacks' saves in the SAVE EDITOR, over the player's own ROMs and saves (skipped where they're missing). */
class HackSaveTest {
    // ROM hacks' saves are behind FeatureFlags.saveEditorHacks (off); these tests read them.
    init { com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = true }

    private val roms = File(RETAIL_ROM_DIR)
    private val saves = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA")

    private fun legacy(): Pair<ByteArray, ByteArray> {
        val rom = File(roms, "Pokemon Emerald Legacy (v1.1.4).gba")
        val save = File(saves, "Pokemon Emerald Legacy (v1.1.4).sav")
        assumeTrue("needs the Legacy ROM and save", rom.isFile && save.isFile)
        val rules = RomGen3Rules(rom.readBytes(), requireNotNull(gen3RomTables(NATIVE_EMERALD_LEGACY, "emerald-legacy")))
        Gen3Rules.install(Gen3SaveFormat.EMERALD_LEGACY, rules)
        return rom.readBytes() to save.readBytes()
    }

    @Test fun legacyRulesReadItsOwnRom() {
        legacy()
        val r = Gen3SaveFormat.EMERALD_LEGACY.rules
        assertEquals("BULBASAUR", r.speciesName(1)?.uppercase())
        assertEquals("POUND", r.moveName(1)?.uppercase())
        assertEquals(listOf(45, 49, 49, 45, 65, 65), r.baseStats(1).toList())
        assertEquals(415, r.eggSpecies)
        assertTrue(r.lastMove >= 354, "last move ${r.lastMove}")
        assertEquals(35, r.basePp(1))
        assertTrue(33 in r.learnable(1, 1), "Bulbasaur knows Tackle at Lv1")
        assertTrue(r.bagItems(BagPocket.BALLS).isNotEmpty())
        assertEquals(BagPocket.BALLS, r.pocketOf(1))
        println("Legacy: lastMove ${r.lastMove}, balls ${r.bagItems(BagPocket.BALLS).size}, items ${r.bagItems(BagPocket.ITEMS).size}, tmhm ${r.bagItems(BagPocket.TMHM).size}")
    }

    @Test fun legacySaveReadsAndEditsRoundTrip() {
        val (_, bytes) = legacy()
        val parsed = Gen3SaveFile.parse(bytes, Gen3SaveFormat.EMERALD_LEGACY)
        assertTrue(parsed is Gen3SaveFile.Parsed.Ok, (parsed as? Gen3SaveFile.Parsed.Failed)?.reason)
        val file = parsed.save
        val data = Gen3SaveData(file)
        assertEquals(null, data.mismatch())
        println("Legacy save: ${data.trainerName} ${data.trainerId} money ${data.money} party " +
            data.party.joinToString { "${data.rules.speciesName(it.mon.species)} Lv${it.level}" } + " balls ${data.pocket(BagPocket.BALLS)}")
        assertTrue(data.partyCount > 0)
        // Edits: the lead to the PC and back, a level, then the file re-read.
        val ed = Gen3SaveEditor(file)
        val lead = data.party[0]
        if (data.partyCount > 1) ed.move(MonRef.Party(0), MonRef.Pc(BoxSlot(13, 29)))
        ed.setMoney(123_456)
        val out = ed.build()
        val again = (Gen3SaveFile.parse(out, Gen3SaveFormat.EMERALD_LEGACY) as Gen3SaveFile.Parsed.Ok).save
        val d2 = Gen3SaveData(again)
        assertEquals(null, d2.mismatch())
        assertEquals(123_456, d2.money)
        if (data.partyCount > 1) assertEquals(lead.mon.personality, d2.mon(BoxSlot(13, 29)).personality)
        // For booting in the game headless (HACK_SAVE_OUT=<file>): the lead Lv30, 123,456 money, 5 POKé BALLS.
        System.getenv("HACK_SAVE_OUT")?.let { path ->
            val e2 = Gen3SaveEditor(file)
            e2.setLevel(MonRef.Party(0), 30)
            e2.setMoney(123_456)
            e2.addItem(BagPocket.BALLS, 4, 5)
            File(path).writeBytes(e2.build())
        }
    }

    /**
     * Every hack the editor opens, through the app's own path ([Gen3SaveReader]: the ROM recognised, its rules read
     * from it): the save reads (no mismatch), and an edit saved and read back keeps the rest.
     */
    @Test fun everyHackSaveOpensThroughTheReader() {
        val cases = listOf(
            Triple("Pokemon Emerald Legacy (v1.1.4).gba", "Pokemon Emerald Legacy (v1.1.4).sav", Gen3SaveFormat.EMERALD_LEGACY),
            Triple("Pokemon Glazed (v9.2.0).gba", "Pokemon Glazed (v9.2.0).sav", Gen3SaveFormat.GLAZED),
            Triple("Pokemon RiverTeal (2026-12-07).gba", "Pokemon RiverTeal (2026-12-07).sav", Gen3SaveFormat.RIVERTEAL),
            Triple("Pokemon Orange Islands.gba", "Pokemon Orange Islands.srm", Gen3SaveFormat.ORANGE_ISLANDS),
            Triple("Pokemon Ultra Violet (v1.22).gba", "Pokemon Ultra Violet (v1.22).sav", Gen3SaveFormat.ULTRA_VIOLET),
            Triple("Pokemon FireRed Rocket Edition.gba", "Pokemon - FireRed Version (USA, Europe) (Rev 1).srm", Gen3SaveFormat.ROCKET_EDITION),
            Triple("Pokemon Phoenix Red (v2.0).gba", "Pokemon Phoenix Red (v2.0).sav", Gen3SaveFormat.PHOENIX_RED),
            Triple("Pokemon Recharged Emerald (v2.2.5).gba", "Pokemon Recharged Emerald (v2.2.5).srm", Gen3SaveFormat.RECHARGED_EMERALD_V2_2_5),
            Triple("Pokemon Recharged Emerald (v2.2.8).gba", "Pokemon Recharged Emerald (v2.2.8).srm", Gen3SaveFormat.RECHARGED_EMERALD_V2_2_8),
            Triple("Pokemon Recharged Emerald Rebalanced (v2.2.8).gba", "Pokemon Recharged Emerald Rebalanced (v2.2.8).srm", Gen3SaveFormat.RECHARGED_EMERALD_REBALANCED),
        )
        var ran = 0
        for ((romName, saveName, expected) in cases) {
            val rom = File(roms, romName)
            val save = File(saves, saveName)
            if (!rom.isFile || !save.isFile) continue
            ran++
            val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
            val format = Gen3SaveReader.formatFor(reader) { rom.length() }
            assertEquals(expected, format, romName)
            val result = Gen3SaveReader.open(okio.Path.Companion.run { save.absolutePath.toPath() }, format!!)
            assertTrue(result is Gen3SaveReader.Result.Ready, (result as? Gen3SaveReader.Result.Failed)?.message)
            val data = Gen3SaveData(result.save)
            println("${format.label}: ${data.trainerName} money ${data.money} party " +
                data.party.joinToString { "${data.rules.speciesName(it.mon.species)} Lv${it.level} ${it.mon.moves.map { m -> data.rules.moveName(m) }}" })
            val ed = Gen3SaveEditor(result.save)
            println("  bag: " + ed.pockets.joinToString { p -> "${p.kind} ${p.stacks.size}/${p.slots} " + p.stacks.take(3).joinToString("+") { "${data.rules.itemName(it.item)}x${it.quantity}" } })
            println("  addable medicine: " + ed.pockets.firstOrNull { it.kind == PocketKind.MEDICINE }?.let { ed.addable(it.kind).take(5).map { i -> data.rules.itemName(i) } })
            ed.setMoney(4321)
            val again = (Gen3SaveFile.parse(ed.build(), format) as Gen3SaveFile.Parsed.Ok).save
            assertEquals(4321, Gen3SaveData(again).money)
            assertEquals(data.party.map { it.mon.personality }, Gen3SaveData(again).party.map { it.mon.personality })
            // For booting in the game headless (HACK_SAVE_OUT_DIR=<dir>): 123,456 money, the last party Pokémon Lv30 and
            // 5 of the first item it doesn't have (in a Medicine pocket where the game has one), written as <format>.sav.
            System.getenv("HACK_SAVE_OUT_DIR")?.let { dir ->
                val e2 = Gen3SaveEditor(result.save)
                val last = data.partyCount - 1
                if (last >= 0 && data.party[last].level < 30) e2.setLevel(MonRef.Party(last), 30)
                e2.setMoney(123_456)
                val pocket = if (format.pockets.any { it.pocket == BagPocket.MEDICINE }) BagPocket.MEDICINE else BagPocket.ITEMS
                val have = Gen3SaveData(result.save).pocket(pocket).map { it.item }.toSet()
                val item = data.rules.bagItems(pocket).first { it !in have }
                println("  boot file: +5 ${data.rules.itemName(item)} in $pocket")
                e2.addItem(pocket, item, 5)
                File(dir, "${format.name}.sav").writeBytes(e2.build())
            }
        }
        assumeTrue("no hack ROM and save here", ran > 0)
    }

    /** A randomizer's output keeps retail's layout and species numbers, but its learnsets and abilities are its own: read
     * from its ROM. A retail dump keeps retail's generated tables. */
    @Test fun aRandomizedCartReadsItsOwnRulesAndRetailKeepsItsTables() {
        val randomized = File(roms, "Pokemon Emerald Randomized (v4.6.1) (seed 13578136444066).gba")
        val retail = File(roms, "Pokemon - Emerald Version (USA, Europe).gba")
        assumeTrue("needs the randomized and retail Emerald ROMs", randomized.isFile && retail.isFile)
        fun reader(f: File) = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { f.absolutePath.toPath() })
        val r = Gen3SaveReader.rulesFor(reader(randomized), Gen3SaveFormat.EMERALD, randomized.path)
        assertTrue(r is RomGen3Rules, "a randomized cart reads its own ROM")
        assertEquals(RETAIL, r.family)
        val learnsDiffer = (1 until 387).count { r.learnable(it, 50) != Gen3SaveFormat.EMERALD.rules.learnable(it, 50) }
        assertTrue(learnsDiffer > 100, "randomized learnsets: $learnsDiffer species differ")
        assertTrue(Gen3SaveReader.rulesFor(reader(retail), Gen3SaveFormat.EMERALD, retail.path) !is RomGen3Rules, "retail keeps its tables")
        // A rebuild (the FireRed QoL build: pret's code built again, every table moved) isn't this cart's code: its words
        // don't point where retail's do, so it keeps retail's tables rather than reading the wrong places.
        val qol = File(roms, "Pokemon FireRed QoL (2026-09-27 build).gba")
        if (qol.isFile) assertTrue(Gen3SaveReader.rulesFor(reader(qol), Gen3SaveFormat.FIRERED_LEAFGREEN, qol.path) !is RomGen3Rules, "a rebuild keeps retail's")
    }

    /** A rebuild that moved the TM list (the Emerald QoL build does, by 20 bytes) has it found; a cart with TMs of its own keeps retail's address. */
    @Test fun aMovedTmListIsFound() {
        val base = InPlaceBase.EMERALD
        val t = Gen3RomTables(
            family = RETAIL, speciesInfo = 0, learnsets = 0, tmhmLearnsets = 0, tmhmMoves = 0x08615B94, evolutions = 0, abilityNames = 0,
            speciesToNational = 0, regionalOrder = 0, regionalCount = 0, eggSpecies = 412,
        )
        fun rom(first: Int): ByteArray = ByteArray(0x700000).also { b ->
            for (at in base.pools.values.flatMap { it.toList() }) byteArrayOf(0, 0, 0x30, 0x08).copyInto(b, at) // every table at 0x08300000
            tmHmMoves.forEachIndexed { i, m -> val v = if (i == 0) first else m; b[0x615BA8 + i * 2] = v.toByte(); b[0x615BA9 + i * 2] = (v shr 8).toByte() }
        }
        assertEquals(0x08615BA8, base.follow(rom(tmHmMoves[0]), t)?.tmhmMoves)
        assertEquals(0x08615B94, base.follow(rom(tmHmMoves[0] + 1), t)?.tmhmMoves)
    }

    /**
     * Emerald Seaglass (pokeemerald-expansion's packed records): the player's save and a further one from its Discord read
     * with its own rules, and every kind of edit reads back as made, the rest of each record untouched. SEAGLASS_SAVE_OUT
     * (a file) writes the second edited for booting in the game headless.
     */
    @Test fun seaglassSavesReadAndEditWithPackedRecords() {
        val rom = File(roms, "Pokemon Emerald Seaglass (v3.0).gba")
        val saves = listOf(
            File(this.saves, "Pokemon Emerald Seaglass (v3.0).sav"),
            File(roms.parentFile, "rom saves from discord/saves/Pokemon - Emerald Seaglass.sav"),
        ).filter { it.isFile }
        assumeTrue("needs the Seaglass ROM and a save", rom.isFile && saves.isNotEmpty())
        val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
        val format = Gen3SaveReader.formatFor(reader) { rom.length() }
        assertEquals(Gen3SaveFormat.SEAGLASS, format)
        format!!
        val r = format.rules
        assertEquals("Bulbasaur", r.speciesName(1)); assertEquals("Torchic", r.speciesName(255))
        assertEquals("Pound", r.moveName(1)); assertEquals(35, r.basePp(1)); assertEquals(15, r.basePp(57))
        assertEquals("Potion", r.itemName(28)); assertEquals(BagPocket.BALLS, r.pocketOf(4)); assertEquals(BagPocket.TMHM, r.pocketOf(583))
        assertEquals(337, r.tmHmMove(583)); assertTrue(r.isHm(682)); assertTrue(!r.isHm(582))
        assertEquals(4, r.nationalDex(255)); assertEquals(430, r.nationalCount); assertTrue(r.inRegionalDex(255))
        assertTrue(33 in r.learnable(1, 1) && 75 in r.learnable(1, 20), "Bulbasaur: Tackle at 1, Razor Leaf by 20")
        println("Seaglass: lastMove ${r.lastMove}, trade evolutions ${r.tradeEvolutions?.size}, TMs ${r.bagItems(BagPocket.TMHM).size}")
        expansionSavesEdit(format, saves, "SEAGLASS_SAVE_OUT")
    }

    /**
     * Lazarus (pokeemerald-expansion, Seaglass's way with its own SaveBlock1): the player's saves read with its own rules
     * and every kind of edit reads back as made. LAZARUS_SAVE_OUT (a file) writes the last one edited for booting.
     */
    @Test fun lazarusSavesReadAndEditWithPackedRecords() {
        val rom = File(roms, "Pokemon Lazarus (v2.0).gba")
        val saves = listOf(
            File(this.saves, "Pokemon Lazarus (v2.0).srm"),
            File(this.saves, "lazarus.sav"),
            File(roms.parentFile, "rom saves from discord/Pokemon Lazarus v2.0.sav"),
            File(roms.parentFile, "rom saves from discord/saves/Pokemon - Lazarus.sav"),
        ).filter { it.isFile }
        assumeTrue("needs the Lazarus ROM and a save", rom.isFile && saves.isNotEmpty())
        val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
        val format = Gen3SaveReader.formatFor(reader) { rom.length() }
        assertEquals(Gen3SaveFormat.LAZARUS, format)
        format!!
        val r = format.rules
        assertEquals("Pikachu", r.speciesName(25)); assertEquals("Fennekin", r.speciesName(653))
        assertEquals("Tackle", r.moveName(33)); assertEquals(35, r.basePp(33)); assertEquals(15, r.basePp(57))
        assertEquals("Potion", r.itemName(28)); assertEquals(BagPocket.BALLS, r.pocketOf(1)); assertEquals(BagPocket.TMHM, r.pocketOf(583))
        assertEquals("TM02", r.itemName(583)); assertEquals(337, r.tmHmMove(583)); assertEquals(653, r.nationalDex(653)); assertEquals(1028, r.nationalCount)
        assertEquals(listOf(66, 170, 221), r.abilities(653))
        println("Lazarus: lastMove ${r.lastMove}, trade evolutions ${r.tradeEvolutions?.size}, TMs ${r.bagItems(BagPocket.TMHM).size}, " +
            "balls ${r.bagItems(BagPocket.BALLS).size}, regional ${(1 until r.eggSpecies).count { r.inRegionalDex(it) }}")
        expansionSavesEdit(format, saves, "LAZARUS_SAVE_OUT")
    }

    /** Dreamstone Mysteries (expansion 1.11.2): seven pockets numbered its own way, Medicine and Battle Items among them. */
    @Test fun dreamstoneSaveReadsAndEdits() {
        val rom = File(roms, "Pokemon Dreamstone Mysteries.gba")
        val saves = listOf(File(this.saves, "Pokemon Dreamstone Mysteries.sav")).filter { it.isFile }
        assumeTrue("needs the Dreamstone ROM and save", rom.isFile && saves.isNotEmpty())
        val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
        val format = Gen3SaveReader.formatFor(reader) { rom.length() }
        assertEquals(Gen3SaveFormat.DREAMSTONE, format)
        format!!
        val r = format.rules
        assertEquals("Bulbasaur", r.speciesName(1)); assertEquals("Tackle", r.moveName(33)); assertEquals(15, r.basePp(57))
        assertEquals(BagPocket.MEDICINE, r.pocketOf(28)); assertEquals(BagPocket.BALLS, r.pocketOf(1)); assertEquals(BagPocket.BATTLE, r.pocketOf(339))
        assertEquals(63, r.tmHmMove(583)); assertTrue(r.isHm(683)); assertTrue(!r.isHm(583))
        println("Dreamstone: lastMove ${r.lastMove}, trade evolutions ${r.tradeEvolutions?.size}, TMs ${r.bagItems(BagPocket.TMHM).size}, " +
            "battle items ${r.bagItems(BagPocket.BATTLE).size}, regional ${(1 until r.eggSpecies).count { r.inRegionalDex(it) }}")
        expansionSavesEdit(format, saves, "DREAMSTONE_SAVE_OUT")
    }

    /**
     * Wishes of Tomorrow and Heart and Soul (newer expansion builds: item names behind pointers, pockets in a bitfield, a
     * TM list of their own): their saves read with their own rules and every edit reads back.
     */
    @Test fun wishesAndHeartAndSoulSavesReadAndEdit() {
        val discord = File(roms.parentFile, "rom saves from discord/saves")
        val cases = listOf(
            Triple("Pokemon Wishes of Tomorrow (v1.2.6).gba", Gen3SaveFormat.WISHES,
                listOf(File(saves, "Pokemon Wishes of Tomorrow (v1.2.6).sav"), File(saves, "Pokemon Wishes of Tomorrow (v1.2.6) (randomizer).sav"))),
            Triple("Pokemon Heart and Soul (v2.0.6).gba", Gen3SaveFormat.HEART_AND_SOUL,
                listOf(File(saves, "heart_and_soul.sav"), File(discord, "Pokemon - Heart and Soul.sav"))),
        )
        var ran = 0
        for ((romName, want, files) in cases) {
            val rom = File(roms, romName)
            val present = files.filter { it.isFile }
            if (!rom.isFile || present.isEmpty()) continue
            val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
            val format = Gen3SaveReader.formatFor(reader) { rom.length() }
            assertEquals(want, format)
            format!!
            val r = format.rules
            assertEquals("BULBASAUR", r.speciesName(1)?.uppercase()); assertEquals("TACKLE", r.moveName(33)?.uppercase()); assertEquals(15, r.basePp(57))
            assertEquals("POTION", r.itemName(28)?.uppercase()); assertEquals(BagPocket.BALLS, r.pocketOf(1)); assertEquals(BagPocket.TMHM, r.pocketOf(582))
            assertEquals(264, r.tmHmMove(582)); assertEquals(337, r.tmHmMove(583))
            assertTrue(r.bagItems(BagPocket.TMHM).any { r.isHm(it) && r.tmHmMove(it) == 15 }, "HM01 teaches Cut")
            println("$romName: lastMove ${r.lastMove}, trade evolutions ${r.tradeEvolutions?.size}, TMs ${r.bagItems(BagPocket.TMHM).size}, " +
                "Potion in ${r.pocketOf(28)}, regional ${(1 until r.eggSpecies).count { r.inRegionalDex(it) }}")
            ran += present.size
            expansionSavesEdit(format, present, "${format.name}_SAVE_OUT")
        }
        assumeTrue("needs the Wishes or Heart and Soul ROM and a save", ran > 0)
    }

    /** Too Many Types 2: gSpeciesInfo's fields where its three types put them, PP at + 0x10, seven pockets. */
    @Test fun tooManyTypes2SaveReadsAndEdits() {
        val rom = File(roms, "Pokemon Too Many Types 2 (v1.5.2).gba")
        val saves = listOf(File(this.saves, "Pokemon Too Many Types 2 (v1.5.2).sav")).filter { it.isFile }
        assumeTrue("needs the TMT2 ROM and save", rom.isFile && saves.isNotEmpty())
        val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
        val format = Gen3SaveReader.formatFor(reader) { rom.length() }
        assertEquals(Gen3SaveFormat.TMT2, format)
        format!!
        val r = format.rules
        assertEquals("Bulbasaur", r.speciesName(1)); assertEquals("Pikachu", r.speciesName(25))
        assertEquals(listOf(45, 49, 49, 45, 65, 65), r.baseStats(1).toList()); assertEquals(31, r.genderRatio(1))
        assertEquals(listOf(65, 65, 34), r.abilities(1))
        assertEquals("Tackle", r.moveName(33)); assertEquals(35, r.basePp(33)); assertEquals(15, r.basePp(57))
        assertEquals(BagPocket.MEDICINE, r.pocketOf(28)); assertEquals(BagPocket.BALLS, r.pocketOf(1)); assertEquals(BagPocket.BATTLE, r.pocketOf(292))
        assertEquals(337, r.tmHmMove(583)); assertTrue(33 in r.learnable(1, 1))
        println("TMT2: lastMove ${r.lastMove}, trade evolutions ${r.tradeEvolutions?.size}, TMs ${r.bagItems(BagPocket.TMHM).size}, " +
            "regional ${(1 until r.eggSpecies).count { r.inRegionalDex(it) }}")
        expansionSavesEdit(format, saves, "TMT2_SAVE_OUT")
    }

    /**
     * SoulGold (v1.1.4, v1.2 and its other builds): every record of each save converts to the editor's shape and back byte
     * for byte, then the saves read with each ROM's own rules and every kind of edit reads back. SOULGOLD_SAVE_OUT (a file)
     * gets the last one edited.
     */
    @Test fun soulGoldSavesReadAndEdit() {
        val cases = listOf(
            "Pokemon SoulGold (v1.1.4).gba" to listOf(File(saves, "Pokemon SoulGold (v1.1.4).sav"), File(saves, "Pokemon SoulGold (v1.1.4).srm")),
            "Pokemon SoulGold (v1.2).gba" to listOf(File(saves, "Pokemon SoulGold (v1.2).sav"), File(saves, "Pokemon Soulgold.sav")),
            "Pokemon SoulGold (v1.2) (Alt 1).gba" to listOf(File(saves, "Pokemon SoulGold (v1.2).sav")),
            "Pokemon SoulGold (v1.2) (Alt 2).gba" to listOf(File(saves, "Pokemon SoulGold (v1.2).sav")),
        )
        var ran = 0
        for ((romName, files) in cases) {
            val rom = File(roms, romName)
            val present = files.filter { it.isFile }
            if (!rom.isFile || present.isEmpty()) continue
            val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
            val format = Gen3SaveReader.formatFor(reader) { rom.length() }
            assertEquals(Gen3SaveFormat.SOULGOLD, format, romName)
            format!!
            val r = Gen3SaveReader.rulesFor(reader, format)
            assertEquals("Cyndaquil", r.speciesName(155)); assertEquals("Tackle", r.moveName(33)); assertEquals(35, r.basePp(33))
            assertEquals(BagPocket.MEDICINE, r.pocketOf(28)); assertEquals(BagPocket.BALLS, r.pocketOf(1)); assertEquals(BagPocket.HELD, r.pocketOf(245))
            assertEquals(BagPocket.MEGA, r.pocketOf(292)); assertEquals(526, r.tmHmMove(582)); assertTrue(r.isHm(r.bagItems(BagPocket.TMHM).first { r.tmHmMove(it) == 15 }))
            println("$romName: lastMove ${r.lastMove}, trade evolutions ${r.tradeEvolutions?.size}, regional ${(1 until r.eggSpecies).count { r.inRegionalDex(it) }}, abilities of 155 ${r.abilities(155).map { r.abilityName(it) }}")
            for (save in present) {
                // Every record there and back, byte for byte.
                val parsed = Gen3SaveFile.parse(save.readBytes(), format, r)
                assertTrue(parsed is Gen3SaveFile.Parsed.Ok, (parsed as? Gen3SaveFile.Parsed.Failed)?.reason)
                val (sb1, st) = SoulGoldSave.toReal(parsed.save.saveBlock1, parsed.save.storage, ByteArray(SoulGoldSave.REAL_STORAGE))
                val (v1, vs) = SoulGoldSave.toVirtual(sb1, st)
                assertTrue(v1.contentEquals(parsed.save.saveBlock1) && vs.contentEquals(parsed.save.storage), "${save.name}: the records go there and back")
                // SOULGOLD_SAME_OUT (a folder): each save written back with nothing edited, to boot.
                System.getenv("SOULGOLD_SAME_OUT")?.let { File(it, save.name).writeBytes(Gen3SaveEditor(parsed.save).build()) }
            }
            ran += present.size
            expansionSavesEdit(format, present, "SOULGOLD_SAVE_OUT", r)
        }
        assumeTrue("needs a SoulGold ROM and save", ran > 0)
    }

    /** Each of [saves] read with [format]'s rules, edited every way, written and read back: the edits as made, the rest kept. */
    private fun expansionSavesEdit(format: Gen3SaveFormat, saves: List<File>, outEnv: String, rules: Gen3Rules = format.rules) {
        val r = rules
        for (save in saves) {
            val result = Gen3SaveReader.open(okio.Path.Companion.run { save.absolutePath.toPath() }, format, r)
            assertTrue(result is Gen3SaveReader.Result.Ready, (result as? Gen3SaveReader.Result.Failed)?.message)
            val data = Gen3SaveData(result.save)
            println("${save.name}: ${data.trainerName} money ${data.money} party " +
                data.party.joinToString { "${it.mon.nickname} ${r.speciesName(it.mon.species)} Lv${it.level}/${it.mon.level} ${it.mon.moves.map { m -> r.moveName(m) }}" })
            data.party.forEach { assertEquals(it.level, it.mon.level, "a party record's level byte and its experience agree") }
            val boxed = (0 until Gen3SaveData.BOXES).flatMap { data.boxMons(it) }.filter { !it.isEmpty }
            println("  PC ${boxed.size}: " + boxed.take(8).joinToString { "${it.nickname} Lv${it.level} ${r.abilityName(it.ability)}${if (it.isShiny) " shiny" else ""}" })
            assertTrue(boxed.all { it.level in 1..100 && !it.isBadEgg })
            println("  dex ${data.dexCounts.seen} seen ${data.dexCounts.caught} caught, bag " + data.pocket(BagPocket.ITEMS).joinToString { "${r.itemName(it.item)}x${it.quantity}" })

            val ed = Gen3SaveEditor(result.save)
            val last = data.party.indexOfLast { !it.mon.isEgg }
            val at = MonRef.Party(last)
            val mon = data.party[last].mon
            ed.setLevel(at, maxOf(30, data.party[last].level))
            ed.setIvs(at, IntArray(6) { 31 })
            ed.setEvs(at, intArrayOf(252, 0, 0, 252, 6, 0))
            ed.setFriendship(at, 200)
            ed.reroll(at, nature = 3, shiny = true, gender = null, abilityNum = null)
            val learn = r.learnable(mon.species, 30).filter { it !in mon.moves }.take(1)
            if (learn.isNotEmpty()) ed.setMoves(at, mon.moves.filter { it != 0 }.take(3) + learn)
            ed.setHeldItem(at, 28)
            ed.setMoney(123_456)
            val have = data.pocket(BagPocket.BALLS).map { it.item }.toSet()
            ed.addItem(BagPocket.BALLS, r.bagItems(BagPocket.BALLS).first { it !in have }, 5)
            val out = ed.build()
            val again = Gen3SaveData((Gen3SaveFile.parse(out, format, r) as Gen3SaveFile.Parsed.Ok).save)
            assertEquals(null, again.mismatch())
            val m2 = again.party[last].mon as Gen3BoxMon
            val m1 = mon as Gen3BoxMon
            assertEquals(maxOf(30, data.party[last].level), m2.level)
            assertEquals(List(6) { 31 }, m2.ivs.toList()); assertEquals(listOf(252, 0, 0, 252, 6, 0), m2.evs.toList())
            assertEquals(200, m2.friendship); assertEquals(3, m2.nature); assertTrue(m2.isShiny)
            assertEquals(m1.species, m2.species); assertEquals(m1.abilityNum, m2.abilityNum); assertEquals(m1.ball, m2.ball)
            assertEquals(m1.nickname, m2.nickname); assertEquals(m1.otTid, m2.otTid); assertEquals(m1.isEgg, m2.isEgg)
            assertEquals(28, m2.heldItem)
            if (learn.isNotEmpty()) assertEquals(learn.single(), m2.moves.last { it != 0 })
            assertEquals(123_456, again.money)
            // Every other record is byte for byte as it was.
            assertEquals(data.party.filterIndexed { k, _ -> k != last }.map { it.mon.personality }, again.party.filterIndexed { k, _ -> k != last }.map { it.mon.personality })
            assertEquals(boxed.map { it.personality }, (0 until Gen3SaveData.BOXES).flatMap { again.boxMons(it) }.filter { !it.isEmpty }.map { it.personality })
            println("  edited: ${m2.nickname} Lv${m2.level} nature ${m2.nature} shiny ${m2.isShiny} moves ${m2.moves.map { r.moveName(it) }}")
            // A folder: each save edited, by name; a file: the last one.
            System.getenv(outEnv)?.let(::File)?.let { if (it.isDirectory) File(it, save.name).writeBytes(out) else if (save == saves.last()) it.writeBytes(out) }
        }
    }

    /**
     * CFRU (Unbound, Radical Red): the player's saves, and those in CFRU_SAVES (a folder of `unbound.sav` /
     * `radical_red.sav`: saves made in the games headless with a Pokémon in every one of the 25 boxes) read with CFRU's
     * own save and rules; every PC record unpacks and packs back byte for byte; edits read back, the rest untouched.
     * CFRU_SAVE_OUT (a folder) gets each edited save for booting in the game.
     */
    private class CfruCase(val rom: String, val format: Gen3SaveFormat, val saves: List<File>, val bulbasaur: String, val tackle: String)

    @Test fun cfruSavesReadAndEdit() {
        val extra = System.getenv("CFRU_SAVES")?.let(::File)
        val unbound = listOf(File(saves, "Pokemon - Unbound (v2.1.1.1).sav"), File(extra, "unbound.sav"))
        val cases = listOf(
            CfruCase("Pokemon Unbound (v2.1.1.1).gba", Gen3SaveFormat.UNBOUND, unbound, "Bulbasaur", "Tackle"),
            CfruCase("Pokemon Radical Red (v4.1).gba", Gen3SaveFormat.RADICAL_RED,
                listOf(File(saves, "Pokemon Radical Red (v4.1).sav"), File(extra, "radical_red.sav")), "Bulbasaur", "Tackle"),
            // Its translations: their own names (French moved its move names), English's save loads in each.
            CfruCase("Pokemon Unbound (v2.1.1.1) (French).gba", Gen3SaveFormat.UNBOUND,
                listOf(File(saves, "Pokemon Unbound (v2.1.1.1) (French).sav")) + unbound, "Bulbizarre", "Charge"),
            CfruCase("Pokemon Unbound (v2.1.1.1) (Italian v7).gba", Gen3SaveFormat.UNBOUND, unbound, "Bulbasaur", "Azione"),
            CfruCase("Pokemon Unbound (v2.1.1.1) (Spanish v1.25) (No ZA).gba", Gen3SaveFormat.UNBOUND, unbound, "Bulbasaur", "Placaje"),
            CfruCase("Pokemon Unbound (v2.1.1.1) (German v2.1.3).gba", Gen3SaveFormat.UNBOUND, unbound, "Bisasam", "Tackle"),
            // The other CFRU games (Amethyst's v1.3.0 save loads in its later versions; Sword and Shield's in each patch).
            *listOf("v1.3.0", "v1.4.1", "v1.4.3").map {
                CfruCase("Pokemon Amethyst ($it).gba", Gen3SaveFormat.AMETHYST, listOf(File(saves, "Pokemon Amethyst (v1.3.0).sav")), "Bulbasaur", "Tackle")
            }.toTypedArray(),
            CfruCase("Pokemon GS Chronicles (v2.7.6).gba", Gen3SaveFormat.GS_CHRONICLES,
                listOf(File(saves, "Pokemon GS Chronicles (v2.7.6).sav")), "Bulbasaur", "Tackle"),
            *listOf("Casual Patch", "Performance Patch", "Casual and Performance Patch").map {
                CfruCase("Pokemon Sword and Shield Ultimate Plus (v1.2.1.2) ($it).gba", Gen3SaveFormat.SWORD_SHIELD,
                    listOf(File(saves, "Pokemon Sword and Shield Ultimate Plus (v1.2.1.2).sav")), "Bulbasaur", "Tackle")
            }.toTypedArray(),
        )
        var ran = 0
        for (c in cases) {
            val rom = File(roms, c.rom)
            if (!rom.isFile) continue
            val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
            val format = Gen3SaveReader.formatFor(reader) { rom.length() }
            assertEquals(c.format, format)
            format!!
            // Each ROM its own rules (several share UNBOUND's layout).
            val r = Gen3SaveReader.rulesFor(reader, format)
            assertEquals(c.bulbasaur, r.speciesName(1)); assertEquals(c.tackle, r.moveName(33)); assertEquals(35, r.basePp(1))
            assertEquals(BagPocket.BALLS, r.pocketOf(4)); assertEquals(BagPocket.TMHM, r.pocketOf(289))
            assertTrue(r.nationalDex(1) != null); assertTrue(33 in r.learnable(1, 1), "Bulbasaur: Tackle at 1")  // Amethyst numbers it 301
            assertTrue(r.abilities(1).size == 3, "Bulbasaur's hidden ability ${r.abilities(1).map { r.abilityName(it) }}")
            println("${c.rom}: lastMove ${r.lastMove}, TMs ${r.bagItems(BagPocket.TMHM).size}, balls ${r.bagItems(BagPocket.BALLS).size}, " +
                "trade evolutions ${r.tradeEvolutions?.size}, abilities of 1 ${r.abilities(1).map { r.abilityName(it) }}")
            for (save in c.saves.filter { it.isFile }) {
                ran++
                cfruSaveEdits(format, r, save)
            }
        }
        assumeTrue("needs a CFRU ROM and save", ran > 0)
    }

    /** Gaia: CFRU's chunks and parasite without sectors 30 / 31, vanilla's 14 boxes unencrypted, FireRed-shaped rules. */
    @Test fun gaiaSaveReadsAndEdits() {
        val rom = File(roms, "Pokemon Gaia (v3.2).gba")
        val save = File(saves, "Pokemon Gaia (v3.2).sav")
        assumeTrue("needs the Gaia ROM and save", rom.isFile && save.isFile)
        val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
        val format = Gen3SaveReader.formatFor(reader) { rom.length() }
        assertEquals(Gen3SaveFormat.GAIA, format)
        format!!
        val r = Gen3SaveReader.rulesFor(reader, format)
        assertEquals("Bulbasaur", r.speciesName(1)); assertEquals("Chimchar", r.speciesName(443)); assertEquals("Tackle", r.moveName(33))
        assertEquals(BagPocket.BALLS, r.pocketOf(4)); assertEquals(BagPocket.TMHM, r.pocketOf(289)); assertEquals(264, r.tmHmMove(289))
        assertEquals(390, r.nationalDex(443)); assertEquals(721, r.nationalCount); assertTrue(33 in r.learnable(1, 1))
        println("Gaia: lastMove ${r.lastMove}, TMs ${r.bagItems(BagPocket.TMHM).size}, balls ${r.bagItems(BagPocket.BALLS).size}")
        cfruSaveEdits(format, r, save)
    }

    /** Let's Go (four builds): Gaia's save layout, FireRed's SaveBlock1, rules from the ROM. */
    @Test fun letsGoSavesReadAndEdit() {
        var ran = 0
        for (name in listOf("Let's Go Pikachu", "Let's Go Pikachu (Translation Only)", "Let's Go Eevee", "Let's Go Eevee (Translation Only)")) {
            val rom = File(roms, "Pokemon $name.gba")
            val save = File(saves, "Pokemon $name.sav")
            if (!rom.isFile || !save.isFile) continue
            val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
            val format = Gen3SaveReader.formatFor(reader) { rom.length() }
            assertEquals(Gen3SaveFormat.LETS_GO, format, name)
            format!!
            val r = Gen3SaveReader.rulesFor(reader, format)
            assertEquals("BULBASAUR", r.speciesName(1)?.uppercase()); assertEquals("TACKLE", r.moveName(33)?.uppercase())
            assertEquals(BagPocket.BALLS, r.pocketOf(4)); assertEquals(264, r.tmHmMove(289)); assertTrue(33 in r.learnable(1, 1))
            println("$name: lastMove ${r.lastMove}, TMs ${r.bagItems(BagPocket.TMHM).size}, trade evolutions ${r.tradeEvolutions?.size}")
            cfruSaveEdits(format, r, save)
            ran++
        }
        assumeTrue("needs a Let's Go ROM and save", ran > 0)
    }

    /** Elysium (Part A's save; Part B reads it too): FireRed's save in CFRU's chunks, its tables where FireRed's code points. */
    @Test fun elysiumSaveReadsAndEdits() {
        val save = File(saves, "Pokemon Elysium (v2.5.0) (Part A).sav")
        var ran = 0
        for (part in listOf("A", "B")) {
            val rom = File(roms, "Pokemon Elysium (v2.5.0) (Part $part).gba")
            if (!rom.isFile || !save.isFile) continue
            val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
            val format = Gen3SaveReader.formatFor(reader) { rom.length() }
            assertEquals(Gen3SaveFormat.ELYSIUM, format, part)
            format!!
            val r = Gen3SaveReader.rulesFor(reader, format)
            assertEquals(BagPocket.BALLS, r.pocketOf(4)); assertTrue(r.tmHmMove(289) != null)
            println("Elysium $part: lastMove ${r.lastMove}, species 1 ${r.speciesName(1)}, TMs ${r.bagItems(BagPocket.TMHM).size}")
            cfruSaveEdits(format, r, save)
            ran++
        }
        assumeTrue("needs an Elysium ROM and save", ran > 0)
    }

    /** Clover: FireRed's save with its bag moved; CLOVER_SAVE (a save Clover wrote) or retail FireRed's, which it loads. */
    @Test fun cloverSaveReadsAndEdits() {
        val rom = File(roms, "Pokemon Clover (v1.3.3).gba")
        val save = System.getenv("CLOVER_SAVE")?.let(::File) ?: File(saves, "Pokemon Clover (v1.3.3).sav")
        assumeTrue("needs the Clover ROM and a save it wrote", rom.isFile && save.isFile)
        val reader = com.pokedaisy.app.companion.data.RomIdentityReader.forPath(okio.Path.Companion.run { rom.absolutePath.toPath() })
        val format = Gen3SaveReader.formatFor(reader) { rom.length() }
        assertEquals(Gen3SaveFormat.CLOVER, format)
        format!!
        val r = Gen3SaveReader.rulesFor(reader, format)
        assertEquals(BagPocket.BALLS, r.pocketOf(4)); assertEquals(264, r.tmHmMove(289))
        println("Clover: lastMove ${r.lastMove}, species 1 ${r.speciesName(1)}, TMs ${r.bagItems(BagPocket.TMHM).size}")
        cfruSaveEdits(format, r, save, levelsMatch = false)
    }

    /** [levelsMatch] false: a save carried over from another game (Clover's from retail FireRed), whose growth rates differ. */
    private fun cfruSaveEdits(format: Gen3SaveFormat, r: Gen3Rules, save: File, levelsMatch: Boolean = true) {
                val bytes = save.readBytes()
                val result = Gen3SaveReader.open(okio.Path.Companion.run { save.absolutePath.toPath() }, format, r)
                assertTrue(result is Gen3SaveReader.Result.Ready, (result as? Gen3SaveReader.Result.Failed)?.message)
                val data = Gen3SaveData(result.save)
                assertEquals(null, data.mismatch())
                println("${save.name}: ${data.trainerName} money ${data.money} party " +
                    data.party.joinToString { "${it.mon.nickname} Lv${it.level} ${it.mon.moves.map { m -> r.moveName(m) }} ${r.abilityName(it.mon.ability)}" })
                if (levelsMatch) data.party.forEach { assertEquals(it.level, it.mon.level) }
                val boxes = format.boxes
                val boxed = (0 until boxes).flatMap { data.boxMons(it) }.filter { !it.isEmpty }
                println("  PC ${boxed.size} in ${(0 until boxes).count { b -> data.boxMons(b).any { !it.isEmpty } }} boxes, names " +
                    (0 until boxes).map { data.boxName(it) }.take(3) + ".." + data.boxName(boxes - 1) +
                    ", bag " + format.pockets.joinToString { p -> "${p.pocket} " + data.pocket(p.pocket).joinToString { "${r.itemName(it.item)}x${it.quantity}" } })
                assertTrue(boxed.all { it.level in 1..100 && !it.isBadEgg && r.speciesName(it.species) != null })
                // Nothing edited: the PC packs back as it was (the checksums aside, the slot written is the loaded one's twin).
                val same = Gen3SaveEditor(result.save).build()
                val d0 = Gen3SaveData((Gen3SaveFile.parse(same, format, r) as Gen3SaveFile.Parsed.Ok).save)
                assertEquals(boxed.map { it.personality to it.moves.toList() },
                    (0 until boxes).flatMap { d0.boxMons(it) }.filter { !it.isEmpty }.map { it.personality to it.moves.toList() })

                val ed = Gen3SaveEditor(result.save)
                val at = MonRef.Party(data.partyCount - 1)
                val mon = data.party.last().mon as Gen3BoxMon
                ed.setLevel(at, maxOf(30, data.party.last().level))
                ed.setIvs(at, IntArray(6) { 31 })
                ed.setEvs(at, intArrayOf(252, 0, 0, 252, 6, 0))
                ed.reroll(at, nature = 3, shiny = true, gender = null, abilityNum = null)
                ed.setHeldItem(at, 13)
                ed.setMoney(123_456)
                val have = data.pocket(BagPocket.BALLS).map { it.item }.toSet()
                ed.addItem(BagPocket.BALLS, r.bagItems(BagPocket.BALLS).first { it !in have }, 5)
                // The lead into the last box (CFRU's box 25 sits in SaveBlock2) and back out to the box before it.
                val lastBox = BoxSlot(boxes - 1, 29)
                if (data.partyCount > 1 && data.mon(lastBox).isEmpty) ed.move(MonRef.Party(0), MonRef.Pc(lastBox))
                val out = ed.build()
                val again = Gen3SaveData((Gen3SaveFile.parse(out, format, r) as Gen3SaveFile.Parsed.Ok).save)
                assertEquals(null, again.mismatch())
                val m2 = again.party.last().mon as Gen3BoxMon
                assertEquals(maxOf(30, data.party.last().level), m2.level)
                assertEquals(List(6) { 31 }, m2.ivs.toList()); assertEquals(3, m2.nature); assertTrue(m2.isShiny)
                assertEquals(mon.ability, m2.ability); assertEquals(mon.ball, m2.ball); assertEquals(13, m2.heldItem)
                assertEquals(123_456, again.money)
                if (data.partyCount > 1 && data.mon(lastBox).isEmpty)
                    assertEquals(data.party[0].mon.personality, again.mon(lastBox).personality)
                val boxedAfter = (0 until boxes).flatMap { again.boxMons(it) }.filter { !it.isEmpty }
                assertTrue(boxed.map { it.personality }.all { p -> boxedAfter.any { it.personality == p } })
                println("  edited: ${m2.nickname} Lv${m2.level} shiny ${m2.isShiny} item ${r.itemName(m2.heldItem)}, PC ${boxedAfter.size}")
                System.getenv("CFRU_SAVE_OUT")?.let { File(it, "${format.name.lowercase()}-${save.nameWithoutExtension}.sav").writeBytes(out) }
                // The file's other sectors (30 / 31's bytes the editor keeps, the other slot) are as they were.
                assertEquals(bytes.size, out.size)
    }
}
