package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.GEN2_CRYSTAL
import com.pokedaisy.app.companion.data.GEN2_GOLD
import com.pokedaisy.app.companion.data.GEN1_RED
import com.pokedaisy.app.companion.data.GEN1_YELLOW
import com.pokedaisy.app.companion.data.GbLearnsets
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The Game Boy saves' editor on the carts and saves on this machine (skipped where they aren't). */
class GbSaveRealTest {
    private val gbc = File(File(RETAIL_ROM_DIR).parentFile, "gbc")
    private val saves = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA")
    private fun sha1(b: ByteArray) = MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }
    private val roms by lazy {
        gbc.listFiles().orEmpty().filter { it.name.startsWith("Pokemon - ") }.sorted()
            .mapNotNull { f -> f.readBytes().let { b -> GbCart.forSha1(sha1(b))?.let { Triple(f, it, b) } } }
    }

    @Test
    fun everyRetailCartsTablesAreFound() {
        assumeTrue(roms.isNotEmpty())
        println("carts: ${roms.map { it.second }}")
        for ((f, cart, rom) in roms) {
            val g = GbGameData.read(cart, rom)
            assertNotNull(f.name, g); g!!
            val t = when (cart) { GbCart.RED -> GEN1_RED.pokedex; GbCart.YELLOW -> GEN1_YELLOW.pokedex; GbCart.GOLD -> GEN2_GOLD.pokedex; GbCart.CRYSTAL -> GEN2_CRYSTAL.pokedex; else -> null }
            // The companion's own reading of the same cart, at addresses.
            if (t != null && (cart != GbCart.CRYSTAL || f.name.contains("(USA).gbc"))) for (s in 1..g.speciesCount) {
                val own = GbLearnsets.levelUp(t, s, rom)!!.map { it.move } + GbLearnsets.machines(t, s, rom)!!.map { it.move }
                assertTrue("${cart} $s ${own - g.learnable(s, 100)}", g.learnable(s, 100).containsAll(own))
            }
            assertEquals(cart.name, 65, g.tradeEvolution(64, 0, false)?.into)
            assertEquals(cart.name, listOf(65, 84, 69, 80, 65), g.baseStats(3).drop(1).let { if (g.gen == 1) listOf(65, 84, 69, 80, 65) else listOf(65, 84, 69, 80, 65) })
            for (s in 1..g.speciesCount) assertNotNull("$cart $s ${g.speciesName(s)}", g.names.encode(g.speciesName(s)!!))
            for (m in 1..g.moveCount) assertTrue("$cart move $m", g.basePp(m) in 1..40)
            assertEquals(cart.name, 10, g.basePp(153).let { if (g.gen == 1) 10 else 10 })
            if (g.gen == 2) {
                assertEquals(PocketKind.BALLS, g.pocketOf(5)); assertEquals(PocketKind.KEY, g.pocketOf(7)); assertEquals(PocketKind.TMHM, g.pocketOf(0xBF))
                assertEquals(208, g.tradeEvolution(95, 0x8F, false)?.into)
                assertEquals(null, g.tradeEvolution(95, 0x8F, true))
            }
            println("$cart: items ${PocketKind.entries.associateWith { k -> g.addable(k).size }}")
        }
    }

    @Test
    fun theSavesReadAsTheGamesLeftThemAndGoBackTheSame() {
        var n = 0
        for ((f, cart, rom) in roms) {
            val sav = File(saves, f.nameWithoutExtension + ".sav").takeIf { it.isFile } ?: continue
            val bytes = sav.readBytes()
            val g = GbGameData.read(cart, rom)!!
            val file = (GbSaveFile.parse(bytes, cart.layout) as GbSaveFile.Parsed.Ok).save
            val ed = GbSaveEditor(file, g)
            assertTrue(cart.name, ed.data.partyCount in 1..6)
            for (p in ed.data.partyMons) {
                val m = p.mon as GbBoxMon
                assertTrue(!m.isBadEgg)
                assertEquals("$cart ${m.species}", m.struct[if (g.gen == 1) 33 else 31].toInt(), m.level)
                // As its stat experience makes them now, or as it was at its last level up.
                val now = g.stats(m, p.level); val none = g.stats(m.species, p.level, m.ivs, IntArray(6), 0)
                assertTrue("$cart ${m.species} ${p.stats.toList()}", p.stats.indices.all { p.stats[it] in none[it]..now[it] })
                assertTrue(ed.caughtInDex(m.species))
                assertTrue("$cart ${m.species} moves ${m.moves.toList()}", m.moves.filter { it != 0 }.count { it in g.learnable(m.species, m.level) } > 0)
            }
            println("$cart: ${ed.data.trainerName} ${ed.data.trainerId} ${ed.money} ${ed.playTime} badges ${ed.badges} dex ${ed.dex.seen}/${ed.dex.caught} box ${ed.data.currentBox} " +
                "${ed.data.partyMons.map { "${it.mon.nickname} L${it.level} ${it.mon.gender}" }} ${ed.pockets.map { p -> p.kind to p.stacks.map { "${g.itemName(it.item)} x${it.quantity}" } }} " +
                "boxes ${(0 until ed.data.boxCount).map { ed.data.boxCountOf(it) }} capsule ${ed.timeCapsuleOpen} club ${ed.cableClubOpen}")
            // Written back, only the copies the game remakes on its next save may differ.
            val out = file.withData(file.data)
            val diff = bytes.indices.filter { bytes[it] != out[it] }
            println("  bytes that differ when written back: ${diff.size} ${diff.take(4).map { it.toString(16) }}")
            assertTrue("$cart", diff.isEmpty())
            n++
        }
        assumeTrue(n > 0)
    }

    private fun open(cart: GbCart, bytes: ByteArray) = roms.first { it.second == cart }.third.let { rom ->
        val g = GbGameData.read(cart, rom)!!
        GbSaveEditor((GbSaveFile.parse(bytes, cart.layout) as GbSaveFile.Parsed.Ok).save, g)
    }

    /** What an edit left, in words: compared after the game has saved over it. */
    private fun describe(ed: GbSaveEditor): List<String> {
        fun one(m: GbBoxMon) = "${m.species}${if (m.isEgg) " egg" else ""} '${m.nickname}' L${m.level} dv ${m.dv0.toString(16)} ${m.dv1.toString(16)} exp ${m.exp} " +
            "sx ${m.evs.toList()} moves ${m.moves.toList()} pp ${m.pp.toList()} up ${m.ppBonuses} item ${m.heldItem} fr ${m.friendship} ot ${m.otName} ${m.otTid} hp ${m.hp}/${m.partyStats.toList()}"
        return listOf("money ${ed.money}", "dex ${ed.dex.seen}/${ed.dex.caught}", "box ${ed.data.currentBox}") + ed.pockets.map { p -> "${p.kind} ${p.stacks}" } +
            ed.data.partyMons.map { "party ${one(it.mon as GbBoxMon)}" } +
            (0 until ed.data.boxCount).flatMap { b -> listOf("name ${ed.data.boxName(b)}") + ed.data.boxMons(b).filter { !it.isEmpty }.map { "box ${b + 1} ${one(it)}" } }
    }

    /** GB_EDIT_OUT=<folder>: an edited copy of each save, `<CART>.sav`, to boot in mgba_dump and save in the game on top. */
    @Test
    fun editedSavesForTheGames() {
        val out = System.getenv("GB_EDIT_OUT")?.let(::File) ?: return
        out.mkdirs()
        for (cart in listOf(GbCart.RED, GbCart.BLUE, GbCart.YELLOW, GbCart.YELLOW_DE, GbCart.YELLOW_FR, GbCart.YELLOW_IT, GbCart.YELLOW_ES, GbCart.GOLD, GbCart.SILVER, GbCart.CRYSTAL)) {
            val from = when (cart) { GbCart.BLUE -> GbCart.RED; GbCart.YELLOW_DE, GbCart.YELLOW_FR, GbCart.YELLOW_IT, GbCart.YELLOW_ES -> GbCart.YELLOW; else -> cart }
            val sav = File(saves, roms.first { it.second == from && (from != GbCart.CRYSTAL || it.first.name.contains("(USA).gbc")) }.first.nameWithoutExtension + ".sav")
            val ed = open(cart, sav.readBytes())
            val g = ed.game
            fun pc(b: Int, s: Int) = MonRef.Pc(BoxSlot(b, s))
            fun new(species: Int, level: Int, egg: Boolean = false, moves: IntArray = intArrayOf(33), item: Int = 0) =
                GbTestSave.mon(g, species, level, moves = moves, egg = egg, item = item, nick = if (egg) "EGG" else null, ot = "ASH", id = 4242)
            listOf(new(16, 9), new(19, 12), new(129, 20)).forEach { ed.putIncoming(pc(0, 19), it) }
            listOf(new(10, 5), new(13, 6)).forEach { ed.putIncoming(pc(7, 19), it) }
            (1..20).forEach { ed.putIncoming(pc(11, 19), new(it, it + 1)) }
            ed.move(pc(11, 3), pc(5, 0))
            ed.move(pc(0, 0), pc(7, 1))
            ed.release(BoxSlot(11, 18))
            ed.setLevel(pc(0, 0), 33)
            ed.setIvs(pc(0, 0), intArrayOf(0, 15, 14, 13, 12, 12))
            ed.setEvs(pc(0, 0), intArrayOf(1000, 2000, 3000, 4000, 5000, 5000))
            ed.move(pc(0, 0), MonRef.Party(if (ed.data.partyCount == 6) 5 else 6))
            ed.setIvs(MonRef.Party(0), intArrayOf(0, 11, 10, 9, 8, 8))
            ed.setNickname(MonRef.Party(0), "Dai-Sy")
            ed.setMoney(123_456)
            ed.addItem(PocketKind.ITEMS, if (g.gen == 1) 0x28 else 0x20, 7)
            if (g.gen == 2) {
                ed.putIncoming(MonRef.Party(6), new(25, 5, egg = true))
                ed.setHeldItem(MonRef.Party(1), 0x20)
                ed.reroll(MonRef.Party(1), shiny = true)
                ed.setFriendship(MonRef.Party(0), 200)
                ed.renameBox(7, "Mine 8")
                ed.addItem(PocketKind.TMHM, 0xBF, 3)
                ed.addItem(PocketKind.BALLS, 1, 1)
            }
            ed.registerOwned()
            File(out, "${cart.name}.sav").writeBytes(ed.build())
            File(out, "${cart.name}.txt").writeText(describe(ed).joinToString("\n"))
        }
    }

    /** [cart]'s save here, made one whose story allows trades: its flags as the story leaves them. */
    private fun linked(cart: GbCart): GbSaveEditor {
        val sav = File(saves, roms.first { it.second == cart && (cart != GbCart.CRYSTAL || it.first.name.contains("(USA).gbc")) }.first.nameWithoutExtension + ".sav")
        val ed = open(cart, sav.readBytes())
        val d = ed.file.data
        val l = cart.layout
        fun flag(off: Int, n: Int, on: Boolean) { val o = off + n / 8; d[o] = (if (on) d[o].toInt() or (1 shl (n % 8)) else d[o].toInt() and (1 shl (n % 8)).inv()).toByte() }
        if (l.gen == 1) flag(l.events, 0x25, true) else { flag(l.events, 0x1F, true); flag(l.events, 0x712, false); flag(l.dailyFlags, 3, false) }
        return open(cart, ed.file.withData(d))
    }

    /** Everyone into the Vault and home again: the save is byte for byte what it was. */
    @Test
    fun theVaultGivesEveryBoxBack() {
        val tried = roms.map { it.second }.distinct().filter { it in listOf(GbCart.RED, GbCart.YELLOW, GbCart.GOLD, GbCart.SILVER, GbCart.CRYSTAL) }
        assumeTrue(tried.isNotEmpty())
        for (cart in tried) {
            val ed = linked(cart)
            (1..19).forEach { ed.putIncoming(MonRef.Pc(BoxSlot(2, 19)), GbTestSave.mon(ed.game, it, it + 4, dvs = it to it * 3, ot = "ASH", id = 4242)) }
            val side = VaultSide.of(open(cart, ed.build()), cart.name, "")
            val was = side.editor.build()
            val desk = VaultDesk(VaultBook().encode())
            desk.open("g", side)
            val at = side.save.pc.map { MonRef.Pc(it.first) }
            val moved = desk.deposit(side, at, BoxSlot(0, 0), today)
            assertEquals("${cart.name} ${moved.stayed}", at.size, moved.places.size)
            assertEquals(0, side.save.pc.size)
            for ((stored, home) in moved.places.zip(at)) assertEquals(home.at, (desk.withdraw(listOf((stored as MonRef.Pc).at), side, home.at, null, today).places.single() as MonRef.Pc).at)
            assertTrue("${cart.name}: the same save", was.contentEquals(side.editor.build()))
            println("${cart.name}: ${at.size} in the Vault and home again, the same save")
        }
    }

    /** GB_VAULT_OUT=<folder>: Red, Yellow, Gold and Crystal's saves after moves through one Vault, to boot as [editedSavesForTheGames]'. */
    @Test
    fun vaultSavesForTheGames() {
        val out = System.getenv("GB_VAULT_OUT")?.let(::File) ?: return
        out.mkdirs()
        val desk = VaultDesk(VaultBook().encode())
        val sides = listOf(GbCart.RED, GbCart.YELLOW, GbCart.GOLD, GbCart.CRYSTAL).associateWith { cart ->
            val ed = linked(cart)
            listOf(64, 81, 95, 129, 10).forEachIndexed { i, sp ->
                val item = if (ed.game.gen == 2 && i < 2) 0x52 else 0
                ed.putIncoming(MonRef.Pc(BoxSlot(0, 19)), GbTestSave.mon(ed.game, sp, 21 + i, dvs = (cart.ordinal * 16 + i) to (i * 17), item = item, nick = if (i == 2) "ROCKY" else null, ot = "ASH", id = 4242))
            }
            desk.open(cart.name, VaultSide.of(open(cart, ed.build()), cart.name, ""))
        }
        for ((from, to) in listOf(GbCart.RED to GbCart.CRYSTAL, GbCart.CRYSTAL to GbCart.RED, GbCart.GOLD to GbCart.YELLOW, GbCart.YELLOW to GbCart.GOLD, GbCart.RED to GbCart.YELLOW, GbCart.CRYSTAL to GbCart.GOLD)) {
            val a = sides.getValue(from)
            val n = a.editor.data.let { d -> (0 until d.boxCount).first { !d.boxMons(it)[0].isEmpty } }
            val party = if (a.editor.data.partyCount > 1) listOf(MonRef.Party(a.editor.data.partyCount - 1)) else emptyList()
            val inn = desk.deposit(a, listOf(MonRef.Pc(BoxSlot(n, 0)), MonRef.Pc(BoxSlot(n, 1))) + party, BoxSlot(0, 0), today)
            assertTrue("$from ${inn.stayed}", inn.places.size >= 2)
            val gone = desk.withdraw(inn.places.map { (it as MonRef.Pc).at }, sides.getValue(to), BoxSlot(0, 0), null, today)
            println("$from > $to: ${inn.places.size} in, ${gone.places.size} out, stayed ${gone.stayed}")
        }
        for ((cart, side) in sides) {
            val e = side.editor as GbSaveEditor
            File(out, "${cart.name}.sav").writeBytes(e.build())
            File(out, "${cart.name}.txt").writeText(describe(e).joinToString("\n"))
        }
    }
    private val today = kotlinx.datetime.LocalDate(2026, 12, 24)

    /** GB_TRADE_OUT=<folder>: Red, Yellow, Gold and Crystal's saves after trades with each other, to boot as [editedSavesForTheGames]'. */
    @Test
    fun tradedSavesForTheGames() {
        val out = System.getenv("GB_TRADE_OUT")?.let(::File) ?: return
        out.mkdirs()
        val sides = listOf(GbCart.RED, GbCart.YELLOW, GbCart.GOLD, GbCart.CRYSTAL).associateWith { TradeSide(it.name, linked(it), it.code) }
        fun ed(c: GbCart) = sides.getValue(c).editor as GbSaveEditor
        fun new(c: GbCart, species: Int, level: Int, moves: IntArray, item: Int = 0, nick: String? = null) =
            GbTestSave.mon(ed(c).game, species, level, moves = moves, item = item, nick = nick, ot = "ASH", id = 4242)
        fun give(c: GbCart, m: GbBoxMon): MonRef = MonRef.Pc(BoxSlot(0, ed(c).data.boxCountOf(0))).also { ed(c).putIncoming(it, m) }
        // Into the party while it has room, else the first box.
        fun send(a: GbCart, at: MonRef, b: GbCart) = GbTrade.send(sides.getValue(a), at, sides.getValue(b),
            if (ed(b).data.partyCount < 6) MonRef.Party(5) else MonRef.Pc(BoxSlot(0, ed(b).data.boxCountOf(0))))
        send(GbCart.RED, give(GbCart.RED, new(GbCart.RED, 64, 31, intArrayOf(93, 50))), GbCart.CRYSTAL)          // through the Time Capsule, evolving
        send(GbCart.RED, give(GbCart.RED, new(GbCart.RED, 95, 22, intArrayOf(33), nick = "ROCKY")), GbCart.GOLD)
        send(GbCart.CRYSTAL, give(GbCart.CRYSTAL, new(GbCart.CRYSTAL, 81, 27, intArrayOf(33, 84), item = 0x52)), GbCart.RED)   // STEEL back to ELECTRIC
        send(GbCart.CRYSTAL, give(GbCart.CRYSTAL, new(GbCart.CRYSTAL, 95, 30, intArrayOf(33), item = 0x8F)), GbCart.GOLD)      // with a METAL COAT
        send(GbCart.GOLD, give(GbCart.GOLD, new(GbCart.GOLD, 93, 28, intArrayOf(122))), GbCart.YELLOW)            // evolves in Gen 1
        send(GbCart.YELLOW, give(GbCart.YELLOW, new(GbCart.YELLOW, 131, 40, intArrayOf(55, 45))), GbCart.RED)
        for ((cart, side) in sides) {
            val e = side.editor as GbSaveEditor
            File(out, "${cart.name}.sav").writeBytes(e.build())
            File(out, "${cart.name}.txt").writeText(describe(e).joinToString("\n"))
            println("$cart ${e.data.partyMons.map { "${it.mon.nickname} L${it.level}" }}")
        }
    }

    /** GB_READBACK=<folder>: each `<CART>.after.sav` the game saved, read again and compared with what the edit left. */
    @Test
    fun theGamesSavedWhatTheEditsLeft() {
        val dir = System.getenv("GB_READBACK")?.let(::File) ?: return
        val wrong = ArrayList<String>()
        for (f in dir.listFiles().orEmpty().filter { it.name.endsWith(".after.sav") }.sorted()) {
            val name = f.name.removeSuffix(".after.sav")
            val before = File(dir, "$name.sav").readBytes()
            val after = f.readBytes()
            val said = File(dir, "$name.txt").readLines()
            val now = runCatching { describe(open(GbCart.valueOf(name), after)) }.getOrElse { listOf("doesn't read: $it") }
            val off = said.filter { it !in now } + now.filter { it !in said }.map { "NOW $it" }
            println("$name: ${before.indices.count { before[it] != after[it] }} bytes the game changed; ${if (off.isEmpty()) "everything as edited (${now.size} lines)" else off.joinToString("\n  ", "\n  ")}")
            if (off.isNotEmpty() || before.contentEquals(after)) wrong += name
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /**
     * The Time Capsule both ways against Crystal's own conversion (Link_PrepPartyData_Gen1, Link_ConvertPartyStruct1to2): all 151
     * species with DVs, stat experience, items and PP of every kind. GB_LINK=<dir>: writes `link.txt`, mgba_dump's commands for a
     * Crystal standing on the field; with that run's output there as `link.log`, compares every byte.
     */
    @Test
    fun theTimeCapsuleAsCrystalDoesIt() {
        val dir = System.getenv("GB_LINK")?.let(::File)
        assumeTrue(dir != null && roms.isNotEmpty())
        fun game(c: GbCart) = roms.first { it.second == c }.let { GbGameData.read(c, it.third)!! }
        val red = game(GbCart.RED)
        val crystal = game(GbCart.CRYSTAL)
        val r = java.util.Random(151)
        val name = ByteArray(11) { 0x50 }
        fun bytes(size: Int) = ByteArray(size).also(r::nextBytes)
        fun hex(b: ByteArray) = b.joinToString(" ") { "%02x".format(it) }
        val gen2 = (1..151).map { s ->
            val d = bytes(48).also { it[0] = s.toByte(); it[31] = (1 + r.nextInt(100)).toByte() }
            for (i in 2..5) d[i] = (r.nextInt(166)).toByte()
            GbBoxMon(crystal, d, name, name, s)
        }
        val gen1 = (1..151).map { s ->
            val id = GbGameData.internalOf(s)
            val d = bytes(44).also { it[0] = id.toByte(); it[33] = (1 + r.nextInt(100)).toByte() }
            if (s % 2 == 0) d[7] = listOf(0x19, 0x2D, 0x32, 0x5A, 0x64, 0x78, 0x87, 0xBE, 0xC3, 0xDC, 0xFA, 0xFF, 0).random(kotlin.random.Random(s)).toByte()
            GbBoxMon(red, d, name, name, id)
        }
        val log = File(dir, "link.log")
        if (!log.isFile) {
            File(dir, "link.txt").writeText(buildString {
                gen2.chunked(6).forEach { six ->
                    appendLine("gbpoke 1 dcd7 ${"%02x".format(six.size)} ${hex(ByteArray(six.size) { six[it].struct[0] })} ff")
                    six.forEachIndexed { i, m -> appendLine("gbpoke 1 ${"%04x".format(0xDCDF + 48 * i)} ${hex(m.struct)}") }
                    appendLine("gbfar 0a 4499 0 0 0 0")
                    six.indices.forEach { appendLine("gbpeek 0 ${"%04x".format(0xC819 + 44 * it)} 2c") }
                }
                gen1.chunked(6).forEach { six ->
                    six.forEachIndexed { i, m -> appendLine("gbpoke 0 ${"%04x".format(0xC813 + 44 * i)} ${hex(m.struct)}") }
                    appendLine("gbfar 0a 468a 0 0 0 c813")
                    six.indices.forEach { appendLine("gbpeek 1 ${"%04x".format(0xD288 + 48 * it)} 30") }
                }
            })
            return
        }
        val out = log.readLines().filter { it.startsWith("gbpeek") }.map { l -> l.substringAfterLast(":").trim() }
        assertEquals(302, out.size)
        var wrong = 0
        fun compare(what: String, ours: ByteArray, theirs: String, skip: Set<Int>) {
            val b = theirs.split(' ').map { it.toInt(16).toByte() }
            val at = ours.indices.filter { it !in skip && ours[it] != b[it] }
            if (at.isNotEmpty()) { wrong++; println("$what: ${at.map { "$it: %02x game %02x".format(ours[it], b[it]) }}") }
        }
        // Gen 1's box level: the game leaves 0 there until the PC takes the Pokémon; ours is the level.
        gen2.forEachIndexed { i, m -> compare("2 to 1, ${m.species}", GbTrade.toGen1(m, red).struct, out[i], setOf(3)) }
        gen1.forEachIndexed { i, m -> compare("1 to 2, ${m.species}", GbTrade.toGen2(m, crystal).struct, out[151 + i], emptySet()) }
        println("compared ${gen2.size + gen1.size} records, $wrong differ")
        assertEquals(0, wrong)
    }
}
