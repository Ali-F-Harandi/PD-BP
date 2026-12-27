package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomIdentityReader
import java.io.File
import java.security.MessageDigest
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Every Pokémon of the saves on this machine (skipped where there are none, only ever read): copied as text and pasted back it stays
 * as it is, and CHECK finds nothing its game never makes in it.
 */
class SetTextRealTest {
    init { SaveEditorHacks.enabled = true }

    private val gba = File(RETAIL_ROM_DIR)
    private val gbc = File(gba.parentFile, "gbc")
    private val nds = File(gba.parentFile, "nds")
    private val home = File(System.getProperty("user.home"))
    private val played = File(home, "Documents/RetroArch/saves/mGBA")

    private class Seen(var mons: Int = 0, var odd: Int = 0, val wrong: MutableList<String> = ArrayList())

    /** SET_TEXT_OUT: a folder for what the text, CHECK and a set pasted on it say of every Pokémon, for 3ds/test/set_text_test.c to compare. */
    private val out = System.getenv("SET_TEXT_OUT")?.let(::File)

    private fun dump(e: MonSaveEditor, at: MonRef, mon: SaveMon, text: String): String {
        val g = e.data.game
        val place = when (at) { is MonRef.Party -> -1 - at.index; is MonRef.Pc -> at.at.box * 30 + at.at.slot }
        val r = MonCheck.check(e, at)!!
        val ability = if (g.traits.ability) g.abilities(mon).lastOrNull()?.let { SetNames.ability(g, it) } else null
        val set = "Testy (${SetNames.species(g, mon.species)}) (F) @ Leftovers\n" + (ability?.let { "Ability: $it\n" } ?: "") +
            "Level: 100\nShiny: Yes\nHappiness: 12\nEVs: 252 Atk / 4 SpD / 252 Spe\nJolly Nature\nIVs: 30 HP / 0 Atk\n- Protect\n- Toxic\n- Hidden Power [Ice]\n- Surf\n"
        val plan = SetPaste.plan(e, at, set)
        return buildString {
            append("@@ $place\n$text%%\n")
            for (f in r.findings.sortedByDescending { it.state }) append(when (f.state) { MonCheck.State.OK -> "-"; MonCheck.State.ODD -> "?"; else -> "!" }).append(" ${f.text}\n")
            r.notCovered.forEach { append("- $it\n") }
            append("&&\n$set&&\n")
            plan.changes.forEach { append("+ ${it.label}: ${it.text}\n") }
            plan.refused.forEach { append("x ${it.label}: ${it.text}\n") }
            plan.notes.forEach { append("n $it\n") }
        }
    }

    private fun sweep(name: String, e: MonSaveEditor, sav: File? = null, rom: File? = null): Seen {
        val seen = Seen()
        val dumped = StringBuilder()
        val d = e.data
        val all = (0 until d.partyCount).map { MonRef.Party(it) } +
            (0 until d.boxCount).flatMap { b -> (0 until d.game.traits.boxSlots).map { MonRef.Pc(BoxSlot(b, it)) } }
        for (at in all) {
            val (mon, level) = runCatching { d.mon(at) }.getOrNull() ?: continue
            if (mon.isEmpty || mon.isEgg || mon.isBadEgg || d.game.speciesName(mon.species) == null) continue
            seen.mons++
            val text = SetText.write(mon, level)
            assertEquals("$name\n$text", 1, SetText.parse(text).size)
            val plan = SetPaste.plan(e, at, text)
            assertTrue("$name\n$text\n${(plan.refused + plan.changes).map { it.label + ": " + it.text }}", plan.refused.isEmpty() && plan.changes.isEmpty())
            if (out != null && sav != null) dumped.append(dump(e, at, mon, text))
            val r = MonCheck.check(e, at)!!
            if (r.worst == MonCheck.State.ODD) seen.odd++
            if (r.worst == MonCheck.State.WRONG) seen.wrong += "$name ${d.game.speciesName(mon.species)} Lv$level: ${r.findings.filter { it.state == MonCheck.State.WRONG }.map { it.text }}"
        }
        if (out != null && sav != null && rom != null) File(out, "$name.txt").writeText("${sav.path}\n${rom.path}\n$dumped")
        println("$name: ${seen.mons} copied and pasted back, ${seen.odd} with a ? line, ${seen.wrong.size} with a ! line")
        seen.wrong.take(5).forEach { println("  $it") }
        return seen
    }

    @Test
    fun theGameBoySaves() {
        val wrong = ArrayList<String>()
        var n = 0
        for (f in gbc.listFiles().orEmpty().filter { it.name.startsWith("Pokemon - ") }.sorted()) {
            val rom = f.readBytes()
            val cart = GbCart.forSha1(MessageDigest.getInstance("SHA-1").digest(rom).joinToString("") { "%02x".format(it) }) ?: continue
            val sav = File(played, f.nameWithoutExtension + ".sav").takeIf { it.isFile } ?: continue
            val save = (GbSaveFile.parse(sav.readBytes(), cart.layout) as? GbSaveFile.Parsed.Ok)?.save ?: continue
            wrong += sweep(cart.name, GbSaveEditor(save, GbGameData.read(cart, rom)!!), sav, f).wrong
            n++
        }
        assumeTrue("no Game Boy saves", n > 0)
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun theGbaSaves() {
        val dirs = listOf(played, gba, File(gba.parentFile, "rom saves from discord/saves"))
        val wrong = ArrayList<String>()
        var n = 0
        for (rom in gba.listFiles { f -> f.name.endsWith(".gba") }.orEmpty().sortedBy { it.name }) {
            val reader = RomIdentityReader.forPath(rom.absolutePath.toPath())
            val format = Gen3SaveReader.formatFor(reader, rom.path) { rom.length() } ?: continue
            val sav = dirs.flatMap { d -> listOf("sav", "srm").map { File(d, "${rom.nameWithoutExtension}.$it") } }.firstOrNull { it.isFile } ?: continue
            val rules = Gen3SaveReader.rulesFor(reader, format, rom.path)
            val ready = Gen3SaveReader.open(sav.absolutePath.toPath(), format, rules) as? Gen3SaveReader.Result.Ready ?: continue
            val seen = sweep(rom.nameWithoutExtension, Gen3SaveEditor(ready.save), sav.takeIf { format.retail }, rom)
            if (format.retail) wrong += seen.wrong
            n++
        }
        assumeTrue("no GBA saves", n > 0)
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun theDsSaves() {
        val folders = listOf(nds, played, File(home, "Downloads")) + File(nds, "backups").listFiles().orEmpty().sorted()
        val named = mapOf("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced)" to listOf("Pokemon Black 2 Version", "Pokemon Black 2 Save 2"))
        val wrong = ArrayList<String>()
        var n = 0
        for (rom in nds.listFiles { f -> f.name.startsWith("Pokemon - ") && f.name.endsWith(".nds") }.orEmpty().sortedBy { it.name }) {
            for (sav in folders.flatMap { d -> (listOf(rom.nameWithoutExtension) + named[rom.nameWithoutExtension].orEmpty()).map { File(d, "$it.sav") } }.filter { it.isFile && it.length() >= 0x80000 }) {
                val bytes = sav.readBytes()
                val e: MonSaveEditor = (Gen4SaveFile.parse(bytes) as? Gen4SaveFile.Parsed.Ok)?.let { s -> NdsArt.readSaveTables(rom.path.toPath())?.let { Gen4SaveEditor(s.save, it) } }
                    ?: (Gen5SaveFile.parse(bytes) as? Gen5SaveFile.Parsed.Ok)?.let { s -> NdsArt.readGen5SaveTables(rom.path.toPath())?.let { Gen5SaveEditor(s.save, it) } }
                    ?: continue
                val seen = sweep("${rom.nameWithoutExtension} (${sav.parentFile.name})", e, sav, rom)
                // One of the Black 2 saves holds a Pokémon with an ability its species never has: the check has to say so.
                if (sav.name == "Pokemon Black 2 Save 2.sav") assertEquals(seen.wrong.toString(), 1, seen.wrong.size) else wrong += seen.wrong
                n++
            }
        }
        assumeTrue("no DS saves", n > 0)
        assertEquals(emptyList<String>(), wrong)
    }

    /** The English names a set is written with are the English carts' own. */
    @Test
    fun theNamesAreTheEnglishCarts() {
        val games = listOfNotNull(
            File(nds, "Pokemon - HeartGold Version (USA).nds").takeIf { it.isFile }?.let { NdsArt.readSaveTables(it.path.toPath()) },
            File(nds, "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds").takeIf { it.isFile }?.let { NdsArt.readGen5SaveTables(it.path.toPath()) },
        )
        assumeTrue("no DS carts", games.isNotEmpty())
        for (g in games) {
            val last = if (g is Gen4GameData) 123 else 164
            val off = ArrayList<String>()
            for (a in 1..last) if (SetNames.key(g.abilityName(a)) != SetNames.key(SetNames.ability(g, a)!!)) off += "$a ${g.abilityName(a)} ${SetNames.ability(g, a)}"
            for (m in 1..(if (g is Gen4GameData) 467 else 559)) if (SetNames.findMove(g, g.moveName(m)!!) != m || SetNames.findMove(g, SetNames.move(g, m)!!) != m) off += "move $m ${g.moveName(m)} ${SetNames.move(g, m)}"
            for (s in 1..(if (g is Gen4GameData) 493 else 649)) if (SetNames.key(g.speciesName(s)!!) != SetNames.key(SetNames.species(g, s)!!)) off += "species $s ${g.speciesName(s)}"
            for (i in 1..(if (g is Gen4GameData) 327 else 327)) if (g.itemName(i) != null && SetNames.key(g.itemName(i)!!) != SetNames.key(SetNames.item(g, i)!!)) off += "item $i ${g.itemName(i)} ${SetNames.item(g, i)}"
            println("${g::class.simpleName}: ${off.size} names differ: $off")
            assertEquals(emptyList<String>(), off.filter { !it.startsWith("item") })
        }
    }

    /** A set pasted on the first of the party, written to SET_PASTE_OUT to load in the games; SET_PASTE_BACK has them after the games saved again. */
    @Test
    fun aPastedSetInTheWrittenSave() {
        val out = System.getenv("SET_PASTE_OUT")?.let(::File)
        val back = System.getenv("SET_PASTE_BACK")?.let(::File)
        val backup = File(nds, "backups").listFiles().orEmpty().sorted()
        val opened = LinkedHashMap<String, (ByteArray) -> MonSaveEditor>()
        val saves = HashMap<String, File>()
        for (name in listOf("Emerald Version (USA, Europe)", "FireRed Version (USA, Europe) (Rev 1)")) {
            val rom = File(gba, "Pokemon - $name.gba").takeIf { it.isFile } ?: continue
            val reader = RomIdentityReader.forPath(rom.absolutePath.toPath())
            val format = Gen3SaveReader.formatFor(reader, rom.path) { rom.length() } ?: continue
            saves[name] = listOf(File(played, "${rom.nameWithoutExtension}.srm"), File(played, "${rom.nameWithoutExtension}.sav")).firstOrNull { it.isFile } ?: continue
            opened[name] = { bytes ->
                val f = File.createTempFile("set", ".sav").also { it.writeBytes(bytes) }
                try {
                    Gen3SaveEditor((Gen3SaveReader.open(f.absolutePath.toPath(), format, Gen3SaveReader.rulesFor(reader, format, rom.path)) as Gen3SaveReader.Result.Ready).save)
                } finally { f.delete() }
            }
        }
        for (name in listOf("HeartGold Version (USA)", "Black Version 2 (USA, Europe) (NDSi Enhanced)")) {
            val rom = File(nds, "Pokemon - $name.nds").takeIf { it.isFile } ?: continue
            val names = listOf("${rom.nameWithoutExtension}.sav", "Pokemon Black 2 Version.sav").take(if ("Black" in name) 2 else 1)
            saves[name] = (listOf(nds) + backup).flatMap { d -> names.map { File(d, it) } }.firstOrNull { f -> f.isFile && f.length() >= 0x80000 &&
                (Gen4SaveFile.parse(f.readBytes()) is Gen4SaveFile.Parsed.Ok || Gen5SaveFile.parse(f.readBytes()) is Gen5SaveFile.Parsed.Ok) } ?: continue
            opened[name] = { bytes ->
                (Gen4SaveFile.parse(bytes) as? Gen4SaveFile.Parsed.Ok)?.let { Gen4SaveEditor(it.save, NdsArt.readSaveTables(rom.path.toPath())!!) }
                    ?: Gen5SaveEditor((Gen5SaveFile.parse(bytes) as Gen5SaveFile.Parsed.Ok).save, NdsArt.readGen5SaveTables(rom.path.toPath())!!)
            }
        }
        assumeTrue("no carts with a save", opened.isNotEmpty())
        val at = MonRef.Party(0)
        for ((name, open) in opened) {
            val e = open(saves.getValue(name).readBytes())
            val (mon, level) = e.data.mon(at) ?: continue
            if (mon.isEgg) continue
            val known = mon.moves.filter { it != 0 }
            val moves = (known.take(1) + e.learnable(at).filter { it !in known }.sorted().take(3)).map { SetNames.move(e.data.game, it) }
            // One it can take: an item of the bag.
            val item = e.holdable().firstOrNull { SetNames.item(e.data.game, it) != null }?.let { " @ ${SetNames.item(e.data.game, it)}" }.orEmpty()
            val text = "${SetNames.species(e.data.game, mon.species)}$item\nLevel: ${(level + 1).coerceAtMost(100)}\nEVs: 252 HP / 4 Def / 252 SpD\nCalm Nature\nIVs: 30 Atk\n" + moves.joinToString("\n") { "- $it" }
            val rest = (1 until e.data.partyCount).map { e.data.mon(MonRef.Party(it))!!.let { (m, l) -> SetText.write(m, l) } }
            val done = SetPaste.apply(e, at, SetText.parse(text).single())
            assertEquals("$name $text", emptyList<String>(), done.refused.map { it.label + ": " + it.text })
            val want = e.data.mon(at)!!.let { (m, l) -> SetText.write(m, l) }
            val written = e.build()
            fun check(where: String, bytes: ByteArray) {
                val r = open(bytes)
                assertEquals("$name $where", want, r.data.mon(at)!!.let { (m, l) -> SetText.write(m, l) })
                assertEquals("$name $where", rest, (1 until r.data.partyCount).map { r.data.mon(MonRef.Party(it))!!.let { (m, l) -> SetText.write(m, l) } })
            }
            check("written", written)
            out?.let { File(it, "$name.sav").writeBytes(written); File(it, "$name.txt").writeText(want + "\n" + (e.data.mon(at)!!.first.pp.toList())) }
            back?.let { File(it, "$name.sav") }?.takeIf { it.isFile }?.let { check("saved by the game", it.readBytes()); println("$name: the game kept the set") }
        }
    }
}
