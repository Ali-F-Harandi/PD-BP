package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomIdentityReader
import okio.Path.Companion.toPath
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The website's sheets ([Gen3WebSheet]): their shape, and - over the player's own hack ROMs and saves (skipped where
 * they're missing) - what the website's gen3.js must read from each save with its sheet. WEB_SHEET_OUT=<dir> writes, per
 * hack, `<name>.sheet.json`, the save as `<name>.sav` and the app's readout as `<name>.expect.json`, which the website's
 * the cloud repo's `test/saves-gen3-hacks.test.js` reads (GEN3_HACKS_DIR=<dir>); it writes its edit of each as `<name>.web.sav`, which this
 * test then reads back with the app's own reader.
 */
private fun JSONArray.ints(): List<Int> = (0 until length()).map { getInt(it) }

class Gen3WebSheetTest {
    // ROM hacks' saves are behind FeatureFlags.saveEditorHacks (off); these tests read them.
    init { com.pokedaisy.app.companion.data.save.SaveEditorHacks.enabled = true }

    private val roms = File(RETAIL_ROM_DIR)
    private val saves = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA")
    private val discord = File(roms.parentFile, "rom saves from discord")

    @Test fun retailEmeraldsSheetHasItsShape() {
        val json = JSONObject(Gen3WebSheet.build(Gen3SaveFormat.EMERALD, Gen3SaveFormat.EMERALD.rules, "Pokémon Emerald"))
        assertEquals(Gen3WebSheet.VERSION, json.getInt("v"))
        val f = json.getJSONObject("format")
        assertEquals("EMERALD", f.getString("id")); assertEquals(0x3D88, f.getInt("sb1")); assertEquals(0x867, f.getInt("badgeFlag"))
        val first = f.getJSONArray("pockets").getJSONArray(0)
        assertEquals("items", first.getString(0)); assertEquals(0x560, first.getInt(1)); assertEquals(30, first.getInt(2))
        val r = json.getJSONObject("rules")
        assertEquals(412, r.getInt("egg"))
        val bulbasaur = r.getJSONArray("species").getJSONArray(1)
        assertEquals("BULBASAUR", bulbasaur.getString(0).uppercase())
        assertEquals(1, bulbasaur.getInt(1))
        assertEquals(listOf(45, 49, 49, 45, 65, 65), bulbasaur.getJSONArray(5).ints())
        assertTrue(r.getJSONArray("species").isNull(0))
        assertEquals(35, r.getJSONArray("moves").getJSONArray(1).getInt(1))
        val tm01 = r.getJSONObject("items").getJSONArray("289")
        assertEquals("tmhm", tm01.getString(1)); assertEquals(264, tm01.getInt(3))
        assertEquals(2, r.getJSONObject("items").getJSONArray("339").getInt(2), "HM01 is an HM")
        assertTrue(r.getJSONArray("tradeEvolutions").length() > 5)
        // Levels 0..100 of a growth table: Medium Fast is level cubed.
        val growth = r.getJSONArray("expTables").getJSONArray(bulbasaur.getInt(3))
        assertEquals(101, growth.length())
    }

    private class Case(val rom: String, val saves: List<File>)

    private fun cases(): List<Case> {
        val extra = System.getenv("CFRU_SAVES")?.let(::File)
        fun s(vararg f: File?) = f.filterNotNull().filter { it.isFile }
        return listOf(
            Case("Pokemon Emerald Legacy (v1.1.4).gba", s(File(saves, "Pokemon Emerald Legacy (v1.1.4).sav"))),
            Case("Pokemon Glazed (v9.2.0).gba", s(File(saves, "Pokemon Glazed (v9.2.0).sav"))),
            Case("Pokemon Orange Islands.gba", s(File(saves, "Pokemon Orange Islands.srm"))),
            Case("Pokemon Ultra Violet (v1.22).gba", s(File(saves, "Pokemon Ultra Violet (v1.22).sav"))),
            Case("Pokemon FireRed Rocket Edition.gba", s(File(saves, "Pokemon - FireRed Version (USA, Europe) (Rev 1).srm"))),
            Case("Pokemon Recharged Emerald (v2.2.5).gba", s(File(saves, "Pokemon Recharged Emerald (v2.2.5).srm"))),
            Case("Pokemon Recharged Emerald (v2.2.8).gba", s(File(saves, "Pokemon Recharged Emerald (v2.2.8).srm"))),
            Case("Pokemon Recharged Emerald Rebalanced (v2.2.8).gba", s(File(saves, "Pokemon Recharged Emerald Rebalanced (v2.2.8).srm"))),
            Case("Pokemon Emerald Seaglass (v3.0).gba", s(File(saves, "Pokemon Emerald Seaglass (v3.0).sav"), File(discord, "saves/Pokemon - Emerald Seaglass.sav"))),
            Case("Pokemon Lazarus (v2.0).gba", s(File(saves, "Pokemon Lazarus (v2.0).srm"), File(discord, "saves/Pokemon - Lazarus.sav"))),
            Case("Pokemon Unbound (v2.1.1.1).gba", s(File(saves, "Pokemon - Unbound (v2.1.1.1).sav"), extra?.let { File(it, "unbound.sav") })),
            Case("Pokemon Radical Red (v4.1).gba", s(File(saves, "Pokemon Radical Red (v4.1).sav"), extra?.let { File(it, "radical_red.sav") })),
            // The save editor's newer hacks (read once the app's reader knows them).
            Case("Pokemon Dreamstone Mysteries.gba", s(File(saves, "Pokemon Dreamstone Mysteries.sav"))),
            Case("Pokemon Wishes of Tomorrow (v1.2.6).gba", s(File(saves, "Pokemon Wishes of Tomorrow (v1.2.6).sav"))),
            Case("Pokemon Heart and Soul (v2.0.6).gba", s(File(saves, "heart_and_soul.sav"), File(discord, "Pokemon - Heart and Soul.sav"))),
            Case("Pokemon Too Many Types 2 (v1.5.2).gba", s(File(saves, "Pokemon Too Many Types 2 (v1.5.2).sav"))),
            Case("Pokemon Amethyst (v1.3.0).gba", s(File(saves, "Pokemon Amethyst (v1.3.0).sav"))),
            Case("Pokemon GS Chronicles (v2.7.6).gba", s(File(saves, "Pokemon GS Chronicles (v2.7.6).sav"))),
            Case("Pokemon Sword and Shield Ultimate Plus (v1.2.1.2).gba", s(File(saves, "Pokemon Sword and Shield Ultimate Plus (v1.2.1.2).sav"))),
            Case("Pokemon Gaia (v3.2).gba", s(File(saves, "Pokemon Gaia (v3.2).sav"))),
            Case("Pokemon Let's Go Pikachu.gba", s(File(saves, "Pokemon Let's Go Pikachu.sav"))),
        )
    }

    /** What the website must read from a save: the app's own reading of it. */
    private fun readout(file: Gen3SaveFile): JSONObject {
        val d = Gen3SaveData(file)
        val r = file.rules
        fun mon(m: Gen3BoxMon) = JSONObject()
            .put("species", m.species).put("personality", m.personality).put("otId", m.otId).put("exp", m.exp)
            .put("level", m.level).put("heldItem", m.heldItem).put("moves", JSONArray(m.moves.toList())).put("pp", JSONArray(m.pp.toList()))
            .put("ivs", JSONArray(m.ivs.toList())).put("evs", JSONArray(m.evs.toList())).put("nature", m.nature).put("shiny", m.isShiny)
            .put("isEgg", m.isEgg).put("badEgg", m.isBadEgg).put("abilityNum", m.abilityNum).put("ability", m.ability)
            .put("nickname", m.nickname ?: JSONObject.NULL).put("friendship", m.friendship).put("name", r.speciesName(m.species) ?: JSONObject.NULL)
            .put("types", r.types(m.species)?.let { JSONArray(it.toList()) } ?: JSONObject.NULL)
            .put("moveTypes", JSONArray(m.moves.map { if (it == 0) JSONObject.NULL else r.moveType(it) ?: JSONObject.NULL }))
        val party = JSONArray()
        d.party.forEach { p -> party.put(mon(p.mon).put("partyLevel", p.level).put("hp", p.hp).put("stats", JSONArray(p.stats.toList()))) }
        val boxes = JSONArray()
        d.boxes.forEachIndexed { b, box ->
            box.mons.forEachIndexed { s, m -> if (!m.isEmpty) boxes.put(mon(m).put("box", b).put("slot", s)) }
        }
        val bag = JSONObject()
        for (p in file.format.pockets) {
            bag.put(p.pocket.name.lowercase(), JSONArray(d.pocket(p.pocket).map { JSONArray(listOf(it.item, it.quantity)) }))
        }
        val dex = d.dexCounts
        return JSONObject().put("format", file.format.name).put("trainer", d.trainerName).put("money", d.money).put("coins", d.coins)
            .put("party", party).put("boxes", boxes).put("boxNames", JSONArray(d.boxes.map { it.name })).put("bag", bag)
            .put("dex", JSONObject().put("seen", dex.seen).put("caught", dex.caught).put("national", Gen3SaveEditor(file).nationalDex))
    }

    /** Species everyone knows, with their types' first letters: a hack that has them names them so (its own ids and names). */
    private val knownTypes = mapOf(
        "BULBASAUR" to setOf("GRAS", "POIS"), "CHARMANDER" to setOf("FIRE"), "SQUIRTLE" to setOf("WATE"), "PIKACHU" to setOf("ELEC"),
    )

    private fun checkTypes(rom: String, rules: Gen3Rules) {
        // Orange Islands has a Crystal Onix beside the plain one: CRYSTL, its own type 23.
        if (rom.startsWith("Pokemon Orange Islands")) {
            val onixes = (1 until rules.eggSpecies).filter { rules.speciesName(it).equals("ONIX", ignoreCase = true) }
            assertTrue(onixes.any { o -> rules.types(o)!!.map { rules.typeNames!![it]?.take(4) }.toSet() == setOf("CRYS", "GROU") }, "a Crystal Onix")
        }
        val names = Gen3WebSheet.usedTypeNames(rules)
        assertTrue(names.size >= 17, "$rom: type names ${names.size}")
        var checked = 0
        val seen = HashSet<String>()
        for (s in 1 until rules.eggSpecies) {
            // The first of a name: a hack's forms share it (Radical Red's Pikachu in costume).
            // Too Many Types 2 gives every species types of its own (its Bulbasaur is Grass / Anime: the companion's table agrees).
            if (rom.startsWith("Pokemon Too Many Types")) break
            val want = rules.speciesName(s)?.uppercase()?.takeIf { seen.add(it) }?.let { knownTypes[it] } ?: continue
            if (rom.startsWith("Pokemon Orange Islands") && rules.types(s)!!.any { rules.typeNames!![it] == "CRYSTL" }) continue
            val got = rules.types(s)!!.map { names[it]?.take(4) }.toSet()
            assertEquals(want, got, "$rom: ${rules.speciesName(s)}'s types (${rules.types(s)!!.toList()})")
            checked++
        }
        assertTrue(checked > 0 || rom.startsWith("Pokemon Too Many Types"), "$rom: no known species to check")
        println("$rom: ${names.size} types (${names.values.joinToString()}), $checked species checked, Hidden Power ${Gen3WebSheet.hiddenPower(rules)}")
    }

    @Test fun hackSavesForTheWebsite() {
        val out = System.getenv("WEB_SHEET_OUT")?.let(::File)?.also { it.mkdirs() }
        var ran = 0
        for (c in cases()) {
            val rom = File(roms, c.rom)
            if (!rom.isFile || c.saves.isEmpty()) continue
            val reader = RomIdentityReader.forPath(rom.absolutePath.toPath())
            val format = Gen3SaveReader.formatFor(reader) { rom.length() } ?: continue
            val rules = Gen3SaveReader.rulesFor(reader, format, rom.path)
            val sheet = Gen3WebSheet.build(format, rules, rom.nameWithoutExtension)
            JSONObject(sheet)   // it parses
            checkTypes(rom.name, rules)
            for ((i, save) in c.saves.withIndex()) {
                val parsed = Gen3SaveFile.parse(save.readBytes(), format, rules) as? Gen3SaveFile.Parsed.Ok ?: continue
                ran++
                val name = "${format.name.lowercase()}-$i"
                if (out == null) { readout(parsed.save); continue }
                File(out, "$name.sheet.json").writeText(sheet)
                save.copyTo(File(out, "$name.sav"), overwrite = true)
                File(out, "$name.expect.json").writeText(readout(parsed.save).toString(1))
                // The website's edit of it (written by its test): the app reads it as the website meant.
                val web = File(out, "$name.web.sav")
                if (web.isFile) {
                    val again = Gen3SaveFile.parse(web.readBytes(), format, rules)
                    assertTrue(again is Gen3SaveFile.Parsed.Ok, "$name: the website's edit doesn't read: ${(again as? Gen3SaveFile.Parsed.Failed)?.reason}")
                    val d = Gen3SaveData(again.save)
                    assertEquals(null, d.mismatch(), name)
                    val want = JSONObject(File(out, "$name.web.json").readText())
                    assertEquals(want.getLong("money"), d.money.toLong(), "$name money")
                    want.optJSONArray("ivs")?.let { assertEquals(it.ints(), d.party[0].mon.ivs.toList(), "$name IVs") }
                    want.optJSONArray("evs")?.let { assertEquals(it.ints(), d.party[0].mon.evs.toList(), "$name EVs") }
                    want.optString("nickname").takeIf { it.isNotEmpty() }?.let { assertEquals(it, d.party[0].mon.nickname, "$name nickname") }
                    println("$name: the website's edit reads back in the app")
                }
                // A trade the website made into this save (its test's): the Pokémon is in its PC, the save the game's.
                val traded = File(out, "$name.webtrade.sav")
                if (traded.isFile) {
                    val again = Gen3SaveFile.parse(traded.readBytes(), format, rules)
                    assertTrue(again is Gen3SaveFile.Parsed.Ok, "$name: the website's trade doesn't read")
                    val d = Gen3SaveData(again.save)
                    assertEquals(null, d.mismatch(), name)
                    val want = JSONObject(File(out, "$name.webtrade.json").readText())
                    val got = d.boxes.flatMap { it.mons }.firstOrNull { !it.isEmpty && it.personality == want.getLong("personality") }
                    assertEquals(want.getInt("species"), got?.species, "$name: the traded Pokémon")
                    assertTrue(got!!.checksumOk, "$name: the traded record reads")
                    println("$name: the website's trade reads back in the app")
                }
            }
        }
        assumeTrue("no hack ROM and save here", ran > 0)
        println("hack saves for the website: $ran")
    }
}
