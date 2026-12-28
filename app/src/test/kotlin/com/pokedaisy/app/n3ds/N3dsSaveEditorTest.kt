package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.BoxSort
import com.pokedaisy.app.companion.data.save.Gen3Gender
import com.pokedaisy.app.companion.data.save.Gen6BoxMon
import com.pokedaisy.app.companion.data.save.Gen6GameData
import com.pokedaisy.app.companion.data.save.Gen6Layout
import com.pokedaisy.app.companion.data.save.Gen6SaveEditor
import com.pokedaisy.app.companion.data.save.Gen6SaveFile
import com.pokedaisy.app.companion.data.save.MonCheck
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.PocketKind
import com.pokedaisy.app.companion.data.save.Gen6Trade
import com.pokedaisy.app.companion.data.save.MissingDex
import com.pokedaisy.app.companion.data.save.SaveEditRefused
import com.pokedaisy.app.companion.data.save.SetPaste
import com.pokedaisy.app.companion.data.save.SetText
import com.pokedaisy.app.companion.data.save.TradeRefused
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.data.save.Vault
import com.pokedaisy.app.companion.data.save.SaveJourney
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultMon
import com.pokedaisy.app.companion.data.save.VaultSide
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The SAVE EDITOR's 3DS side on players' real saves (read, never written) and their carts. */
class N3dsSaveEditorTest {
    private val carts = File(File(RETAIL_ROM_DIR).parentFile, "3ds")
    private val saves = File(System.getProperty("user.home"), "Downloads/3ds-saves")

    private class Case(val name: String, val cart: File, val title: Long, val bytes: ByteArray, val game: Gen6GameData) {
        val file = (Gen6SaveFile.parse(bytes) as Gen6SaveFile.Parsed.Ok).save
        fun editor() = Gen6SaveEditor(file, game)
    }

    private fun case(name: String, cart: String, title: Long, save: File): Case? {
        val c = File(carts, cart)
        if (!c.isFile || !save.isFile) return null
        val bytes = if (save.extension == "zip") ZipFile(save).use { z -> z.getInputStream(z.getEntry("main")).readBytes() } else save.readBytes()
        return Case(name, c, title, bytes, N3dsSaveTables.read(c, title)!!)
    }

    private val x by lazy { case("X", "Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsCart.POKEMON_X_USA, File(saves.parentFile, "main")) }
    private val y by lazy { case("Y", "Pokemon Y (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsCart.POKEMON_Y_USA, File(saves.parentFile, "XY Citra Saves/yz Post Elite Four Male/yz male post game extra/main")) }
    /** The first save under [dir] with [name] in its file name, by its size: whoever's it is, its name stays out of here. */
    private fun found(dir: File, name: String, size: Long): File =
        dir.walkTopDown().maxDepth(4).filter { it.isFile && name in it.name && it.length() == size }.minByOrNull { it.path } ?: File(dir, name)

    private val sun by lazy { case("Sun", "Pokemon Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_SUN_USA, found(File(System.getProperty("user.home"), "Documents/PokeDaisy"), "Pokemon Sun", 0x6BE00)) }
    private val omegaRuby by lazy { case("Omega Ruby", "Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsCart.POKEMON_OR_USA, File(saves, "main (1)")) }
    private val alphaSapphire by lazy { case("Alpha Sapphire", "Pokemon Alpha Sapphire (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsCart.POKEMON_AS_USA, File(saves, "5. After Elite 4")) }
    private val moon by lazy { case("Moon", "Pokemon Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_MOON_USA, File(saves, "main Deadshot626.zip")) }
    private val ultraSun by lazy { case("Ultra Sun", "Pokemon Ultra Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_ULTRA_SUN, found(File(saves, "usum"), "UltraSun", 0x6CC00)) }
    private val ultraMoon by lazy { case("Ultra Moon", "Pokemon Ultra Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_ULTRA_MOON, found(File(saves, "usum"), "UltraMoon", 0x6CC00)) }

    private fun all() = listOfNotNull(x, y, omegaRuby, alphaSapphire, sun, moon, ultraSun, ultraMoon).also { assumeTrue("no 3DS saves here", it.isNotEmpty()) }
    private fun written() = listOfNotNull(x, y, omegaRuby, alphaSapphire).also { assumeTrue("no Gen 6 saves here", it.isNotEmpty()) }

    /** JOURNEY: the Day Care and Hall of Fame of the four that are written, sensible and in order; none for the later ones. */
    @Test
    fun theJourneyPage() {
        for (c in all()) {
            val j = SaveJourney.read(c.editor())
            println("${c.name}: day care ${j?.dayCares?.map { d -> d.mons.map { "${c.game.speciesName(it.mon.species)} ${it.level}>${it.levelNow}" } }} fame ${j?.fame?.map { t -> "#${t.number} ${t.date} ${t.mons.map { "${it.name} ${it.level}" }}" }}")
            if (c.game.layout.gen7) { assertEquals(c.name, null, j); continue }
            for (m in j!!.dayCares!!.flatMap { it.mons }) assertTrue(c.name, m.level in 1..100 && m.levelNow in m.level..100)
            val fame = j.fame!!
            assertTrue(c.name, fame.all { t -> t.date != null && t.mons.size in 1..6 && t.mons.all { it.level in 1..100 } })
            assertEquals(c.name, fame.map { it.number }.distinct().sortedDescending(), fame.map { it.number })
            val days = fame.map { it.date!!.let { (y, m, d) -> y * 10000 + m * 100 + d } }
            println("${c.name}: ${fame.size} wins, dates in order: ${days == days.sortedDescending()}")
        }
    }

    /** Copied as text and pasted back nothing changes; CHECK finds nothing the game never makes; the text's English names are the cart's. */
    @Test
    fun everyPokemonCopiesAsTextAndPassesTheCheck() {
        for (c in all()) {
            val e = c.editor()
            val g = c.game
            val names = (1..188).filter { !SetText.sameAbility(g, it) }
            assertEquals("${c.name}: abilities $names", 0, names.size)
            var n = 0; var odd = 0
            val wrong = ArrayList<String>()
            val all = (0 until e.data.partyCount).map { MonRef.Party(it) } + (0 until e.data.boxCount).flatMap { b -> (0 until 30).map { MonRef.Pc(BoxSlot(b, it)) } }
            for (at in all) {
                val (mon, level) = e.data.mon(at) ?: continue
                if (mon.isEmpty || mon.isEgg || mon.isBadEgg) continue
                n++
                val text = SetText.write(mon, level)
                val plan = SetPaste.plan(e, at, text)
                assertTrue("${c.name}\n$text\n${(plan.refused + plan.changes).map { it.label + ": " + it.text }}", plan.refused.isEmpty() && plan.changes.isEmpty())
                val r = MonCheck.check(e, at)!!
                if (r.worst == MonCheck.State.ODD) odd++
                if (r.worst == MonCheck.State.WRONG) wrong += "${g.speciesName(mon.species)} Lv$level ${r.findings.filter { it.state == MonCheck.State.WRONG }.map { it.text }} from ${mon.metGameLabel}, PP ${mon.pp.toList()} of ${mon.moves.map { g.basePp(it) }}, ups ${mon.ppBonuses}"
            }
            println("${c.name}: $n copied and pasted back, $odd with a ? line, ${wrong.size} with a ! line ${wrong.take(8)}")
            // The other saves are shared around and hold Pokémon made outside the games.
            if (c.name == "X" || c.name == "Omega Ruby") assertEquals(c.name, emptyList<String>(), wrong)
        }
    }

    @Test
    fun everyRecordReadsAndGoesBackAsItWas() {
        for (c in all()) {
            val d = c.editor().data
            assertNull(c.name, d.mismatch())
            var read = 0
            for (b in 0 until d.boxCount) for (s in 0 until Gen6Layout.BOX_SLOTS) {
                val at = BoxSlot(b, s)
                val off = c.game.layout.boxes + (b * 30 + s) * Gen6BoxMon.SIZE
                val m = d.mon(at)
                assertArrayEquals("${c.name} $at", c.bytes.copyOfRange(off, off + Gen6BoxMon.SIZE), m.encode())
                if (m.isEmpty || m.isBadEgg) continue
                read++
                assertTrue("${c.name} $at species ${m.species}", c.game.speciesName(m.species) != null)
                assertTrue("${c.name} $at level", m.level in 1..100)
                for (move in m.moves) if (move != 0) assertTrue("${c.name} $at move $move", c.game.moveName(move) != null && c.game.basePp(move) > 0)
            }
            println("${c.name}: ${d.trainerName.length} letters, party ${d.partyCount}, $read in the PC, dex ${c.editor().dex.caught} / ${c.editor().dex.seen}, ${d.playTime}, badges ${d.badges}")
        }
    }

    /** The games worked these out themselves: base stats, forms, natures, IVs, EVs and level all read right, or they'd differ. */
    @Test
    fun thePartysStatsAreTheGames() {
        for (c in all()) for ((i, p) in c.editor().data.partyMons.withIndex()) {
            assertEquals("${c.name} party $i level", p.level, p.mon.level)
            assertEquals("${c.name} party $i (${c.game.speciesName(p.mon.species)})", p.stats.toList(), c.game.stats(p.mon, p.level).toList())
        }
    }

    @Test
    fun theBagIsWhereTheCartFilesIt() {
        for (c in all()) {
            val e = c.editor()
            for (p in e.pockets) {
                val wrong = p.stacks.filter { c.game.itemName(it.item) == null || (p.kind != PocketKind.KEY && e.writable && it.item !in e.addable(p.kind) && !e.fixedStack(p.kind, it.item)) }
                println("${c.name} ${p.kind}: ${p.stacks.size}, elsewhere on the cart: ${wrong.map { "${it.item} ${c.game.itemName(it.item)} -> ${c.game.pocketOf(it.item)}" }}")
                assertTrue("${c.name} ${p.kind} $wrong", wrong.size <= p.stacks.size / 10)
            }
        }
    }

    /** An edit touches its own blocks and their checksums, and reads back as it was made. */
    @Test
    fun editsReadBackAndTouchNothingElse() {
        for (c in written()) {
            assertArrayEquals("${c.name} unchanged", c.bytes, c.editor().build())
            val e = c.editor()
            val at = MonRef.Party(0)
            val was = e.monAt(at)!!
            e.setMoney(1234)
            e.setIvs(at, IntArray(6) { 31 })
            e.setEvs(at, intArrayOf(252, 252, 0, 6, 0, 0))
            e.setFriendship(at, 200)
            val out = e.build()
            val again = Gen6SaveEditor((Gen6SaveFile.parse(out) as Gen6SaveFile.Parsed.Ok).save, c.game)
            assertEquals(1234L, again.money)
            val now = again.data.partyMons[0]
            assertEquals(List(6) { 31 }, now.mon.ivs.toList())
            assertEquals(200, now.mon.friendship)
            assertEquals(c.game.stats(now.mon, now.level).toList(), now.stats.toList())
            assertEquals(was.nickname, now.mon.nickname)
            assertEquals(was.moves.toList(), now.mon.moves.toList())
            val touched = c.file.blocks.filter { b -> (b.off until b.off + b.len).any { out[it] != c.bytes[it] } }
            assertEquals("${c.name}: the money's and the party's blocks alone", 2, touched.size)
            val outside = c.bytes.indices.filter { i -> out[i] != c.bytes[i] && touched.none { i in it.off until it.off + it.len || i in it.crcAt..it.crcAt + 1 } }
            assertEquals(emptyList<Int>(), outside)
        }
    }

    @Test
    fun movesKeepEveryPokemon() {
        for (c in written()) {
            val e = c.editor()
            fun everyone() = (e.data.partyMons.map { it.mon as Gen6BoxMon } + (0 until e.data.boxCount).flatMap { b -> e.data.boxMons(b).map { it as Gen6BoxMon } })
                .filter { !it.isEmpty && !it.isBadEgg }.map { listOf(it.constant, it.personality, it.exp, it.species.toLong()) }.sortedBy { it.toString() }
            val before = everyone()
            val free = (0 until e.data.boxCount).firstNotNullOf { b -> e.data.boxMons(b).indexOfFirst { it.isEmpty }.takeIf { it >= 0 }?.let { BoxSlot(b, it) } }
            if (e.data.partyCount == 1) { // the only one stays, as in the games
                assertThrows(SaveEditRefused::class.java) { e.move(MonRef.Party(0), MonRef.Pc(free)) }
                assertFalse(c.name, e.changed)
                continue
            }
            e.move(MonRef.Party(1), MonRef.Pc(free))
            assertEquals(before, everyone())
            e.move(MonRef.Pc(free), MonRef.Party(5))
            assertEquals(before, everyone())
            assertEquals(c.editor().data.partyCount, e.data.partyCount)
            e.sortBox(free.box, BoxSort.DEX) { it.nickname.orEmpty() }
            assertEquals(before, everyone())
            assertTrue(Gen6SaveFile.parse(e.build()) is Gen6SaveFile.Parsed.Ok)
        }
    }

    @Test
    fun aRerollChangesOnlyWhatWasAsked() {
        for (c in written()) {
            val e = c.editor()
            val own = e.data.partyMons.indices.firstOrNull { i -> e.monAt(MonRef.Party(i))!!.let { !it.fromOlderGame && !it.isEgg } } ?: continue
            val at = MonRef.Party(own)
            val was = e.monAt(at)!!
            e.reroll(at, shiny = !was.isShiny)
            val now = e.monAt(at)!!
            assertEquals(!was.isShiny, now.isShiny)
            assertEquals(listOf(was.constant, was.nature, was.gender, was.ability, was.form), listOf(now.constant, now.nature, now.gender, now.ability, now.form))
            e.reroll(at, nature = 3)
            assertEquals(3, e.monAt(at)!!.nature)
            assertEquals(now.personality, e.monAt(at)!!.personality)
        }
    }

    @Test
    fun onesFromOlderGamesKeepTheirTraits() {
        val c = omegaRuby ?: return assumeTrue("no Omega Ruby save", false)
        val e = c.editor()
        val at = (0 until e.data.boxCount).firstNotNullOf { b -> e.data.boxMons(b).indexOfFirst { !it.isEmpty && !it.isBadEgg && !it.isEgg && (it as Gen6BoxMon).fromOlderGame }.takeIf { it >= 0 }?.let { MonRef.Pc(BoxSlot(b, it)) } }
        assertThrows(SaveEditRefused::class.java) { e.reroll(at, nature = (e.monAt(at)!!.nature + 1) % 25) }
        assertFalse(e.changed)
    }

    /** Sun, Moon and the Ultra games refuse a save whose signature is off, so nothing here may write one. */
    @Test
    fun aSignedSaveIsNeverWritten() {
        val signed = listOfNotNull(sun, moon, ultraSun, ultraMoon).also { assumeTrue("no Gen 7 saves here", it.isNotEmpty()) }
        for (c in signed) {
            val e = c.editor()
            assertFalse(e.writable)
            val at = MonRef.Party(0)
            for (edit in listOf<() -> Unit>(
                { e.setMoney(1) }, { e.setLevel(at, 100) }, { e.setIvs(at, IntArray(6)) }, { e.move(at, MonRef.Party(1)) }, { e.markAllDex(true) },
                { e.reroll(at, gender = Gen3Gender.MALE, nature = 1) }, { e.renameBox(0, "A") }, { e.takeOut(at) }, { e.release(BoxSlot(0, 0)) }, { e.registerOwned() },
            )) assertThrows(SaveEditRefused::class.java) { edit() }
            assertFalse(e.changed)
            assertThrows(IllegalStateException::class.java) { e.build() }
        }
    }

    private fun Gen6SaveEditor.freeSlot() = (0 until data.boxCount).firstNotNullOf { b -> data.boxMons(b).indexOfFirst { it.isEmpty }.takeIf { it >= 0 }?.let { MonRef.Pc(BoxSlot(b, it)) } }

    /** There and back: the new trainer is marked as the games mark one, and coming home clears that. */
    @Test
    fun aTradeMarksItsNewTrainer() {
        val a = x; val b = omegaRuby
        assumeTrue("no X and Omega Ruby saves", a != null && b != null)
        val from = TradeSide("X", a!!.editor(), "X"); val to = TradeSide("Omega Ruby", b!!.editor(), "OR")
        val src = from.editor as Gen6SaveEditor; val dst = to.editor as Gen6SaveEditor
        val at = (0 until src.data.boxCount).firstNotNullOf { bx -> src.data.boxMons(bx).indexOfFirst { m ->
            !m.isEmpty && !m.isEgg && !m.isBadEgg && src.isOwn(m) && Gen6Trade.blocker(m, from, to) == null && Gen6Trade.evolution(m, to, null) == null
        }.takeIf { it >= 0 }?.let { MonRef.Pc(BoxSlot(bx, it)) } }
        val was = src.monAt(at)!!
        val land = dst.freeSlot()
        Gen6Trade.send(from, at, to, land, evolve = true)
        val there = dst.monAt(land)!!
        assertNull(src.monAt(at))
        assertTrue(there.withHandler)
        assertEquals(dst.data.trainerName, there.handlerName)
        assertEquals(b.game.firstFriendship(was.species, was.form), there.friendship)
        // The games' own trades: the memory's place is 9, its feeling one of those the traded Pokemon in these saves have.
        val real = listOf(a, b).flatMap { c -> (0 until 31).flatMap { bx -> c.editor().data.boxMons(bx) } }.map { it as Gen6BoxMon }
            .filter { !it.isEmpty && !it.isBadEgg && it.handlerName.isNotEmpty() }.map { it.handlerMemory }.filter { it[0] == 4 && it[3] == 9 }.toSet()
        assertTrue("${there.handlerMemory} among $real", there.handlerMemory in real)
        assertEquals(listOf(was.constant, was.personality, was.exp), listOf(there.constant, there.personality, there.exp))
        assertTrue(dst.caughtInDex(was.species))
        Gen6Trade.send(to, land, from, at, evolve = true)
        val home = src.monAt(at)!!
        assertFalse(home.withHandler)
        assertEquals(was.friendship, home.friendship)
        assertTrue(Gen6SaveFile.parse(src.build()) is Gen6SaveFile.Parsed.Ok)
        assertTrue(Gen6SaveFile.parse(dst.build()) is Gen6SaveFile.Parsed.Ok)
    }

    private fun Case.dex(bytes: ByteArray) = file.blocks.first { it.off == 0x15000 }.let { bytes.copyOfRange(it.off, it.off + it.len) }

    /** The games registered what they hold as it came: registering it all again changes nothing of the Pokedex. */
    @Test
    fun whatASaveOwnsIsRegisteredAsTheGameDidIt() {
        for (c in listOfNotNull(x, y, alphaSapphire).also { assumeTrue("no Gen 6 saves", it.isNotEmpty()) }) {
            val e = c.editor()
            e.registerOwned()
            val was = c.dex(c.bytes); val now = c.dex(e.build())
            assertEquals("${c.name}: Pokedex bytes changed", emptyList<String>(), was.indices.filter { was[it] != now[it] }.map { "%x: %x to %x".format(it, was[it], now[it]) })
        }
    }

    /** ALL SEEN leaves what a game's own Pokedex has: a species with forms shows one of them, and the DexNav counts it. */
    @Test
    fun allSeenKeepsThePokedexWhole() {
        for ((c, forms) in listOf(y to 189, alphaSapphire to 271).also { l -> assumeTrue("no Gen 6 saves", l.any { it.first != null }) }) {
            val e = (c ?: continue).editor()
            val rows = (1..721).mapNotNull { e.game.dexForms(it) }
            assertEquals(c.name, forms, rows.sumOf { it.count() })
            assertEquals(0..27, e.game.dexForms(201))
            e.markAllDex(false)
            val dex = c.dex(e.build())
            val len = if (forms == 189) 0x18 else 0x26
            fun formBit(row: Int, n: Int) = dex[0x368 + row * len + n / 8].toInt() shr (n % 8) and 1
            for (r in rows) {
                assertEquals(c.name, 1, r.sumOf { formBit(2, it) + formBit(3, it) })
                assertTrue(c.name, r.any { formBit(0, it) + formBit(1, it) > 0 })
            }
            if (forms == 271) assertTrue((0 until 721).all { dex[0x686 + it * 2].toInt() != 0 || dex[0x687 + it * 2].toInt() != 0 })
        }
    }

    /** What the games' own trades left: every traded Pokemon's friendship starts at the cart's number for its species. */
    @Test
    fun theCartsFirstFriendshipIsTheOneTradesGive() {
        var same = 0; var all = 0
        for (c in listOfNotNull(x, omegaRuby)) for (b in 0 until c.game.layout.boxCount) for (m in c.editor().data.boxMons(b)) {
            m as Gen6BoxMon
            if (m.isEmpty || m.isBadEgg || !m.withHandler) continue
            all++
            if (m.friendship == c.game.firstFriendship(m.species, m.form)) same++
        }
        println("traded: $all, friendship as the species starts: $same")
        assumeTrue("no traded Pokemon", all > 0)
        assertTrue("$same of $all", same * 10 >= all * 9)
    }

    @Test
    fun aSignedSaveTakesAndGivesNothing() {
        val a = moon; val b = ultraSun
        assumeTrue("no Moon and Ultra Sun saves", a != null && b != null)
        val from = TradeSide("Moon", a!!.editor(), "M"); val to = TradeSide("Ultra Sun", b!!.editor(), "US")
        assertThrows(TradeRefused::class.java) { Gen6Trade.send(from, MonRef.Party(0), to, (to.editor as Gen6SaveEditor).freeSlot(), true) }
        assertFalse(from.editor.changed || to.editor.changed)
        val entries = MissingDex.find(to, listOf(from))
        println("Ultra Sun misses ${entries.size}, ${entries.count { it.sources.isNotEmpty() }} of them in Moon's")
        assertTrue(entries.any { it.sources.isNotEmpty() })
        assertTrue(entries.all { e -> e.sources.none { it.reachable } })
    }

    /** With N3DS_EDIT_OUT: edited copies to start the games from (never the saves themselves). */
    @Test
    fun editedCopiesForTheGames() {
        val out = System.getenv("N3DS_EDIT_OUT")?.let(::File)
        assumeTrue("N3DS_EDIT_OUT not set", out != null && x != null && omegaRuby != null)
        val a = TradeSide("X", x!!.editor(), "X"); val b = TradeSide("Omega Ruby", omegaRuby!!.editor(), "OR")
        val ea = a.editor as Gen6SaveEditor; val eb = b.editor as Gen6SaveEditor
        for (e in listOf(ea, eb)) {
            e.setMoney(1234567)
            val at = MonRef.Party(0)
            e.setIvs(at, IntArray(6) { 31 })
            e.data.partyMons.indices.map { MonRef.Party(it) }.firstOrNull { !e.monAt(it)!!.fromOlderGame && !e.monAt(it)!!.isEgg }
                ?.let { e.reroll(it, shiny = !e.monAt(it)!!.isShiny) }
            e.move(MonRef.Party(1), e.freeSlot())
        }
        val at = (0 until ea.data.boxCount).firstNotNullOf { bx -> ea.data.boxMons(bx).indexOfFirst { m ->
            !m.isEmpty && !m.isEgg && !m.isBadEgg && Gen6Trade.blocker(m, a, b) == null
        }.takeIf { it >= 0 }?.let { MonRef.Pc(BoxSlot(bx, it)) } }
        Gen6Trade.send(a, at, b, MonRef.Party(6), evolve = true)
        for ((e, name) in listOf(ea to "x", eb to "or")) {
            File(out, "$name.main").writeBytes(e.build())
            println("$name: " + e.data.partyMons.joinToString { "${it.mon.nickname} Lv${it.level} hp ${it.hp} shiny ${it.mon.isShiny}" } + " money ${e.money}")
        }
    }

    // ---- The Vault ----

    private fun vaultSide(c: Case) = VaultSide.of(c.editor(), c.name, "%016x".format(c.title))
    private val today = kotlinx.datetime.LocalDate(2026, 12, 24)
    private fun VaultSide.at(at: BoxSlot) = editor.monAt(MonRef.Pc(at)) as Gen6BoxMon

    @Test
    fun theVaultGivesBackWhatItTook() {
        var tried = 0
        for (c in written()) {
            val side = vaultSide(c)
            println("${c.name}: ${side.save.pc.size} in the PC, ${side.save.pc.count { (_, m) -> m.heldItem != 0 }} holding something, kept: ${side.save.pc.mapNotNull { (at) -> Vault.depositBlocker(side, MonRef.Pc(at)) }.groupingBy { it }.eachCount()}")
            val plain = side.save.pc.filter { (at, m) -> m.heldItem == 0 && Vault.depositBlocker(side, MonRef.Pc(at)) == null }.map { it.first }
            if (plain.isEmpty()) continue
            val book = VaultBook()
            val places = plain.map { at -> at to book.put(Vault.deposit(side, MonRef.Pc(at)), today) }
            for ((at) in places) assertNull("${c.name} $at", side.editor.monAt(MonRef.Pc(at)))
            // Through the file, and home.
            val read = (VaultBook.parse(book.encode()) as VaultBook.Parsed.Ok).book
            assertArrayEquals(c.name, book.encode(), read.encode())
            for ((at, place) in places) assertEquals(at, Vault.withdraw(read.mon(place)!!, side, at, null, today))
            assertArrayEquals("${c.name}: ${plain.size} in and home", c.bytes, side.editor.build())
            println("${c.name}: ${plain.size} in the Vault and home again, the same save")
            tried++
        }
        assertTrue("no save with a Pokémon in its PC", tried > 0)
    }

    @Test
    fun theVaultHandsOverAsATradeDoes() {
        val cases = written()
        for (a in cases) for (b in cases) {
            if (a === b) continue
            val from = vaultSide(a)
            val to = vaultSide(b)
            var went = 0
            val stayed = LinkedHashMap<String, Int>()
            for ((at, was) in from.save.pc) {
                if (Vault.depositBlocker(from, MonRef.Pc(at)) != null) continue
                val mon = Vault.deposit(from, MonRef.Pc(at))
                val why = Vault.withdrawBlocker(mon, to, null, today)
                if (why != null) {
                    stayed[why] = (stayed[why] ?: 0) + 1
                    assertThrows(SaveEditRefused::class.java) { Vault.withdraw(mon, to, null, null, today) }
                    continue
                }
                if (to.save.pc.size == to.editor.data.boxCount * Gen6Layout.BOX_SLOTS) {
                    assertThrows(SaveEditRefused::class.java) { Vault.withdraw(mon, to, null, null, today) }
                    println("${b.name}'s PC is full")
                    break
                }
                val here = to.at(Vault.withdraw(mon, to, null, null, today))
                went++
                was as Gen6BoxMon
                assertTrue(mon.card.isSame(here))
                assertEquals(listOf(was.species, was.level, was.nickname, was.moves.toList(), was.ivs.toList(), 0), listOf(here.species, here.level, here.nickname, here.moves.toList(), here.ivs.toList(), here.heldItem))
                // Received as a trade is: with the player now, and the first trainer still its own.
                assertEquals(listOf(was.otId, was.otName), listOf(here.otId, here.otName))
                if (!was.isEgg) assertArrayEquals("nothing left to hand over", here.encode().copyOfRange(8, Gen6BoxMon.SIZE), (to.editor as Gen6SaveEditor).received(here).copyOfRange(8, Gen6BoxMon.SIZE))
                if (!was.isEgg) assertTrue((to.editor as Gen6SaveEditor).caughtInDex(was.species))
                assertTrue(Vault.isIn(mon.card, to))
            }
            println("${a.name} > ${b.name}: $went went, stayed $stayed")
            if (went == 0 && stayed.isEmpty()) continue
            val again = Gen6SaveEditor((Gen6SaveFile.parse(to.editor.build()) as Gen6SaveFile.Parsed.Ok).save, b.game)
            assertEquals(went, VaultSide.of(again, to.gameCode, b.name).save.pc.size - vaultSide(b).save.pc.size)
        }
    }

    @Test
    fun theVaultPutsAHeldItemBack() {
        for (c in written()) {
            val side = vaultSide(c)
            val at = side.save.pc.firstOrNull { (at, m) -> m.heldItem != 0 && Vault.depositBlocker(side, MonRef.Pc(at)) == null }?.first ?: continue
            val item = side.at(at).heldItem
            fun many() = (side.editor as Gen6SaveEditor).pockets.sumOf { p -> p.stacks.filter { it.item == item }.sumOf { it.quantity } }
            val before = many()
            assertEquals(0, Gen6BoxMon.read(Vault.deposit(side, MonRef.Pc(at)).record, 0, c.game).heldItem)
            assertEquals("${c.name} ${c.game.itemName(item)}", before + 1, many())
        }
    }

    @Test
    fun theVaultKeepsTo3dsGames() {
        val a = written().first()
        val side = vaultSide(a)
        val at = MonRef.Pc(side.save.pc.first { (at) -> Vault.depositBlocker(side, MonRef.Pc(at)) == null }.first)
        val mon = Vault.deposit(side, at)
        // One from an older game: whatever it is, it stays.
        for (family in listOf("RBY", "GSC", "E", "HGSS", "B2W2")) {
            val old = VaultMon(mon.record, mon.source.copy(home = "older", facts = mon.source.facts.copy(family = family)), mon.card)
            assertTrue(family, Vault.withdrawBlocker(old, side, null, today) != null)
        }
        for (c in all().filter { it.game.layout.gen7 }) assertFalse(c.name, VaultSide.takes(c.editor()))
        for (c in written()) assertTrue(c.name, VaultSide.takes(c.editor()))
    }

    /** With N3DS_VAULT_OUT: X and Omega Ruby after moves through one Vault, to start the games from. */
    @Test
    fun vaultCopiesForTheGames() {
        val out = System.getenv("N3DS_VAULT_OUT")?.let(::File)
        assumeTrue("N3DS_VAULT_OUT not set", out != null && x != null && omegaRuby != null)
        val a = vaultSide(x!!); val b = vaultSide(omegaRuby!!)
        val book = VaultBook()
        // The party's last and two of the boxes each way, landing in the first box, then one into the party.
        for ((from, to) in listOf(a to b, b to a)) {
            val party = MonRef.Party(from.editor.data.partyCount - 1)
            val boxes = from.save.pc.map { MonRef.Pc(it.first) }
            val kept = (listOf<MonRef>(party) + boxes).filter { Vault.depositBlocker(from, it) == null }.take(3).map { book.put(Vault.deposit(from, it), today) }
            for (at in kept) {
                val mon = book.mon(at)!!
                val why = Vault.withdrawBlocker(mon, to, null, today)
                println("${from.label} > ${to.label}: ${mon.card.nickname} ${why ?: "went"}")
                if (why == null) {
                    val here = Vault.withdraw(mon, to, null, null, today)
                    if (to.editor.data.partyCount < 6) to.editor.move(MonRef.Pc(here), MonRef.Party(to.editor.data.partyCount))
                }
            }
        }
        for ((side, name) in listOf(a to "x", b to "or")) {
            File(out, "$name.main").writeBytes(side.editor.build())
            println("$name: " + side.editor.data.partyMons.joinToString { "${it.mon.nickname} Lv${it.level}" } + ", ${side.save.pc.size} in the PC")
        }
    }

    /** The carts write the male and female signs with codes of their own: names read with everyone's. */
    @Test
    fun theSignsInANameReadAsAnyones() {
        for (c in all()) {
            assertTrue(c.name, c.game.speciesName(29)!!.endsWith("♀") && c.game.speciesName(32)!!.endsWith("♂"))
        }
    }

    /** A regional form with its own abilities: CHECK and a pasted set go by the form's, not the species'. */
    @Test
    fun aFormsOwnAbilitiesCount() {
        var forms = 0
        for (c in listOfNotNull(ultraSun, ultraMoon).also { assumeTrue("no Ultra saves here", it.isNotEmpty()) }) {
            val d = c.editor().data
            for (b in 0 until d.boxCount) for (s in 0 until 30) {
                val m = d.mon(BoxSlot(b, s)) as? Gen6BoxMon ?: continue
                if (m.isEmpty || m.isEgg || m.isBadEgg || m.form == 0) continue
                assertEquals(c.name, c.game.abilities(m.species, m.form), c.game.abilities(m))
                if (c.game.abilities(m) != c.game.abilities(m.species)) forms++
            }
        }
        assertTrue("$forms forms with abilities of their own", forms > 0)
    }

    @Test
    fun theCartsIconsAreThere() {
        for (c in all()) {
            val icons = Gen6MonIcons.open(c.cart, N3dsLayout.forTitle(c.title))!!
            val missing = (1..c.game.layout.lastSpecies).filter { icons.get(it, false) == null }
            assertEquals("${c.name}", emptyList<Int>(), missing)
            // A form is drawn as itself (No. 201's letters), one the game has no picture for as the first.
            assertTrue(c.name, !icons.get(201, false, form = 1)!!.argb.contentEquals(icons.get(201, false)!!.argb))
            assertTrue(c.name, icons.get(1, false, form = 20)!!.argb.contentEquals(icons.get(1, false)!!.argb))
        }
    }
}
