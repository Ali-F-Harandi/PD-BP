package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.BoxSort
import com.pokedaisy.app.companion.data.save.Gen3Gender
import com.pokedaisy.app.companion.data.save.Gen6BoxMon
import com.pokedaisy.app.companion.data.save.Gen6SaveEditor
import com.pokedaisy.app.companion.data.save.Gen6SaveFile
import com.pokedaisy.app.companion.data.save.Gen6Trade
import com.pokedaisy.app.companion.data.save.MonCheck
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.PocketKind
import com.pokedaisy.app.companion.data.save.SetPaste
import com.pokedaisy.app.companion.data.save.SetText
import com.pokedaisy.app.companion.data.save.TradeBack
import com.pokedaisy.app.companion.data.save.TradeRefused
import com.pokedaisy.app.companion.data.save.TradeSide
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipFile
import kotlin.random.Random
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * With N3DS_SAVE_DUMP=<folder>: what the editor reads out of the 3DS saves here, then a long run of edits and trades with what
 * each one left, for the C twin to do over (linux/n3ds/test_saves.cpp). The folder gets copies of the saves: keep it out of the repo.
 */
class N3dsSaveDumpTest {
    private val home = File(System.getProperty("user.home"), "Downloads")
    private val carts = File(File(RETAIL_ROM_DIR).parentFile, "3ds")

    private class Game(val cart: File, val title: Long, val bytes: ByteArray, val side: TradeSide) {
        val e get() = side.editor as Gen6SaveEditor
    }

    private fun game(cart: String, title: Long, bytes: ByteArray?): Game? {
        val c = File(carts, cart).takeIf { it.isFile && bytes != null } ?: return null
        val save = (Gen6SaveFile.parse(bytes!!) as Gen6SaveFile.Parsed.Ok).save
        val game = N3dsSaveTables.read(c, title)!!
        return Game(c, title, bytes, TradeSide(cart.substringBefore(" ("), Gen6SaveEditor(save, game), cart))
    }

    private fun bytes(f: File): ByteArray? = when {
        !f.isFile -> null
        f.extension == "zip" -> ZipFile(f).use { z -> z.getInputStream(z.getEntry("main")).readBytes() }
        else -> f.readBytes()
    }
    private fun found(dir: File, name: String, size: Long) =
        dir.walkTopDown().maxDepth(5).filter { it.isFile && name in it.path && it.length() == size }.minByOrNull { it.path }?.readBytes()

    /** The save without what a trade or a new shininess draws at random: each Pokémon's personality and a memory's feeling. */
    private fun crc(e: Gen6SaveEditor): String {
        val b = e.snapshot().let { k -> // its parts are the shared module's own
            (k.javaClass.getDeclaredField("parts").apply { isAccessible = true }.get(k) as List<*>)[0] as ByteArray
        }
        val l = e.file.layout
        fun plain(off: Int) { // deciphered where it lies, its parts left in their own order
            fun u16(o: Int) = (b[o].toInt() and 255) or ((b[o + 1].toInt() and 255) shl 8)
            val constant = u16(off) or (u16(off + 2) shl 16)
            var seed = constant
            for (o in off + 8 until off + Gen6BoxMon.SIZE step 2) {
                seed = seed * 0x41C64E6D + 0x6073
                val v = u16(o) xor (seed ushr 16)
                b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte()
            }
            val order = ORDERS[(constant ushr 13 and 31) % 24]
            for (i in 0x18..0x1B) b[off + 8 + order.indexOf('A') * 56 + i - 8] = 0
            b[off + 8 + order.indexOf('C') * 56 + 0xA6 - 0x78] = 0
            b[off + 6] = 0; b[off + 7] = 0
        }
        for (i in 0 until l.boxCount * 30) plain(l.boxes + i * Gen6BoxMon.SIZE)
        for (i in 0 until 6) plain(l.party + i * Gen6BoxMon.PARTY_SIZE)
        return "%08x".format(CRC32().apply { update(b) }.value)
    }

    private fun text(at: MonRef) = when (at) { is MonRef.Party -> -1 - at.index; is MonRef.Pc -> at.at.box * 30 + at.at.slot }

    private fun reading(g: Game, side: Int, out: (String) -> Unit) {
        val e = g.e; val d = e.data; val c = e.game
        out("trainer\t$side\t${d.trainerName}\t${d.trainerIdText}\t${d.language}\t${d.version}\t${d.partyCount}\t${d.currentBox}\t${d.badges?.first ?: -1}\t${d.playTime}\t${e.money}")
        val dex = e.dex
        out("dex\t$side\t${dex.seen}\t${dex.caught}\t${e.file.layout.lastSpecies}\t" +
            CRC32().apply { for (s in 1..e.file.layout.lastSpecies) update((if (e.seen(s)) 1 else 0) + (if (e.caughtInDex(s)) 2 else 0)) }.value)
        for (b in 0 until d.boxCount) out("box\t$side\t$b\t${d.boxName(b)}\t${d.boxMons(b).count { !it.isEmpty }}")
        for (p in e.pockets) {
            out("pocket\t$side\t${KINDS.indexOf(p.kind)}\t${p.slots}\t" + p.stacks.joinToString(",") { "${it.item}x${it.quantity}" })
            if (p.kind != PocketKind.KEY) out("addable\t$side\t${KINDS.indexOf(p.kind)}\t" + e.addable(p.kind).sorted().joinToString(","))
        }
        out("holdable\t$side\t" + e.holdable().joinToString(","))
        val all = (0 until d.partyCount).map { MonRef.Party(it) } + (0 until d.boxCount).flatMap { b -> (0 until 30).map { MonRef.Pc(BoxSlot(b, it)) } }
        for (at in all) {
            val (m, level) = d.mon(at) ?: continue
            if (m.isEmpty) continue
            m as Gen6BoxMon
            if (m.isBadEgg) { out("bad\t$side\t${text(at)}"); continue }
            val learn = e.learnable(at)
            out(listOf("mon", side, text(at), m.species, m.form, m.heldItem, level, m.exp, m.personality, m.ability, if (m.hiddenAbility) 1 else 0, m.nature,
                m.gender.ordinal, m.friendship, m.moves.joinToString(","), m.pp.joinToString(","), m.ivs.joinToString(","), m.evs.joinToString(","),
                (if (at is MonRef.Party) d.partyMons[at.index].stats else c.stats(m, level)).joinToString(","), if (m.isShiny) 1 else 0, m.version, m.metLevel, if (m.fromOlderGame) 1 else 0,
                if (m.isEgg) 1 else 0, m.nickname ?: "", m.otName ?: "", m.otIdText, if (e.isOwn(m)) 1 else 0, e.nicknameMax(at), e.levelAsRead(at),
                learn.size, CRC32().apply { learn.sorted().forEach { update(it and 255); update(it shr 8) } }.value,
                c.speciesName(m.species) ?: "", c.abilityName(m.ability)).joinToString("\t"))
        }
    }

    /** SetTextRealTest's file for one of these saves: every Pokémon's text, its CHECK and what a set pasted on it does (3ds/test/set_text_test.c). */
    private fun sets(g: Game, sav: File): String = buildString {
        // As the app opens it: the names in the language the save plays in.
        val e = N3dsSaveTables.open(g.cart, g.title, g.bytes) as Gen6SaveEditor; val d = e.data; val c = e.game
        append("${sav.path}\n${g.cart.path}\n")
        val all = (0 until d.partyCount).map { MonRef.Party(it) } + (0 until d.boxCount).flatMap { b -> (0 until 30).map { MonRef.Pc(BoxSlot(b, it)) } }
        for (at in all) {
            val (m, level) = d.mon(at) ?: continue
            if (m.isEmpty || m.isEgg || m.isBadEgg || c.speciesName(m.species) == null) continue
            val r = MonCheck.check(e, at)!!
            val name = SetText.parse(SetText.write(m, level)).single().species
            val set = "Testy ($name) (F) @ Leftovers\n" + (c.abilities(m).lastOrNull()?.let { "Ability: ${c.abilityName(it)}\n" } ?: "") +
                "Level: 100\nShiny: Yes\nHappiness: 12\nEVs: 252 Atk / 4 SpD / 252 Spe\nJolly Nature\nIVs: 30 HP / 0 Atk\n- Protect\n- Toxic\n- Hidden Power [Ice]\n- Surf\n"
            append("@@ ${text(at)}\n${SetText.write(m, level)}%%\n")
            for (f in r.findings.sortedByDescending { it.state }) append(when (f.state) { MonCheck.State.OK -> "-"; MonCheck.State.ODD -> "?"; else -> "!" }).append(" ${f.text}\n")
            r.notCovered.forEach { append("- $it\n") }
            append("&&\n${if (e.writable) set else ""}&&\n")
            if (!e.writable) continue // only to look at: nothing is pasted there
            val plan = SetPaste.plan(e, at, set)
            plan.changes.forEach { append("+ ${it.label}: ${it.text}\n") }
            plan.refused.forEach { append("x ${it.label}: ${it.text}\n") }
            plan.notes.forEach { append("n $it\n") }
        }
    }

    @Test
    fun dump() {
        val dir = System.getenv("N3DS_SAVE_DUMP")?.let(::File)
        assumeTrue("no N3DS_SAVE_DUMP", dir != null)
        dir!!.mkdirs()
        val steps = System.getenv("N3DS_SAVE_STEPS")?.toInt() ?: 1500
        val x = { game("Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsCart.POKEMON_X_USA, bytes(File(home, "main"))) }
        val y = { game("Pokemon Y (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", N3dsCart.POKEMON_Y_USA, found(File(home, "XY Citra Saves"), "Male", 0x65600)) }
        val or = { game("Pokemon Omega Ruby (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsCart.POKEMON_OR_USA, bytes(File(home, "3ds-saves/main (1)"))) }
        val a = { game("Pokemon Alpha Sapphire (USA) (En,Ja,Fr,De,Es,It,Ko) (Rev 2).3ds", N3dsCart.POKEMON_AS_USA, bytes(File(home, "3ds-saves/5. After Elite 4"))) }
        val moon = { game("Pokemon Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_MOON_USA, bytes(File(home, "3ds-saves/main Deadshot626.zip"))) }
        val us = { game("Pokemon Ultra Sun (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_ULTRA_SUN, found(File(home, "3ds-saves/usum"), "UltraSun", 0x6CC00)) }
        val um = { game("Pokemon Ultra Moon (USA) (En,Ja,Fr,De,Es,It,Zh,Ko).3ds", N3dsCart.POKEMON_ULTRA_MOON, found(File(home, "3ds-saves/usum"), "UltraMoon", 0x6CC00)) }
        val pairs = listOf(x to or, y to a, x to y, a to or, us to um, moon to x)
        for ((n, pair) in pairs.withIndex()) {
            val g = listOf(pair.first() ?: continue, pair.second() ?: continue)
            File(dir, "$n.txt").bufferedWriter().use { w ->
                val out = { s: String -> w.write(s); w.write("\n") }
                for ((i, one) in g.withIndex()) {
                    File(dir, "$n-$i.sav").writeBytes(one.bytes)
                    out("game\t$i\t${one.cart.path}\t$n-$i.sav\t${one.side.label}")
                }
                g.forEachIndexed { i, one -> reading(one, i, out) }
                for ((i, one) in g.withIndex()) File(File(dir, "sets").apply { mkdirs() }, "$n-$i.txt").writeText(sets(one, File(dir, "$n-$i.sav")))
                edits(g, Random(n + 1), if (g.any { it.e.file.layout.gen7 }) 200 else steps, out)
                g.forEachIndexed { i, one -> reading(one, i, out) }
                for ((i, one) in g.withIndex()) if (one.e.writable) {
                    check(Gen6SaveFile.parse(one.e.build()) is Gen6SaveFile.Parsed.Ok)
                    out("build\t$i\tok")
                }
            }
            println("$n: ${g.map { it.side.label }} ${File(dir, "$n.txt").length()} bytes")
        }
    }

    private fun edits(g: List<Game>, r: Random, steps: Int, out: (String) -> Unit) {
        fun place(e: Gen6SaveEditor): Int = when (r.nextInt(10)) {
            in 0..3 -> -1 - r.nextInt(6)
            in 4..7 -> { val d = e.data; val b = r.nextInt(d.boxCount); d.boxMons(b).withIndex().filter { !it.value.isEmpty }.randomOrNull(r)?.let { b * 30 + it.index } ?: (b * 30) }
            else -> r.nextInt(e.data.boxCount * 30)
        }
        fun ref(at: Int) = if (at < 0) MonRef.Party(-1 - at) else MonRef.Pc(BoxSlot(at / 30, at % 30))
        repeat(steps) {
            val i = r.nextInt(2)
            val e = g[i].e; val other = g[1 - i].e
            val at = place(e); val m = e.data.mon(ref(at))?.first
            val op: String
            val run: () -> Unit
            when (r.nextInt(22)) {
                0, 1, 2 -> { val to = place(e); op = "move\t$at\t$to"; run = { e.move(ref(at), ref(to)) } }
                3 -> { val b = if (at < 0) 7 else at; op = "release\t$b"; run = { e.release(BoxSlot(b / 30, b % 30)) } }
                4 -> { val b = r.nextInt(e.data.boxCount); val by = r.nextInt(3); op = "sort\t$b\t$by"
                    run = { e.sortBox(b, BoxSort.entries[by]) { s -> s.nickname ?: e.game.speciesName(s.species) ?: "" } } }
                5 -> { val b = r.nextInt(e.data.boxCount); val t = NAMES.random(r); op = "box\t$b\t$t"; run = { e.renameBox(b, t) } }
                6 -> { val v = if (m == null || r.nextInt(4) == 0) r.nextInt(-1, 103) else r.nextInt(e.levelAsRead(ref(at)), 101); op = "level\t$at\t$v"; run = { e.setLevel(ref(at), v) } }
                7 -> { val v = IntArray(6) { r.nextInt(32) }.also { if (r.nextInt(8) == 0) it[r.nextInt(6)] = 32 }; op = "ivs\t$at\t${v.joinToString(",")}"; run = { e.setIvs(ref(at), v) } }
                8 -> { val v = IntArray(6) { r.nextInt(if (r.nextInt(5) == 0) 254 else 86) }; op = "evs\t$at\t${v.joinToString(",")}"; run = { e.setEvs(ref(at), v) } }
                9 -> { val v = r.nextInt(-3, 259); op = "friendship\t$at\t$v"; run = { e.setFriendship(ref(at), v) } }
                10 -> { val t = if (m != null && r.nextInt(5) == 0) e.game.speciesName(m.species) ?: "A" else NAMES.random(r); op = "nickname\t$at\t$t"; run = { e.setNickname(ref(at), t) } }
                11, 12 -> {
                    val n = if (r.nextBoolean()) null else r.nextInt(25); val s = if (r.nextBoolean()) null else r.nextInt(2)
                    val x = if (r.nextInt(3) > 0) null else r.nextInt(3); val a = if (r.nextInt(3) > 0) null else r.nextInt(2)
                    op = "reroll\t$at\t${n ?: -1}\t${s ?: -1}\t${x ?: -1}\t${a ?: -1}"
                    run = { e.reroll(ref(at), n, s?.let { it == 1 }, x?.let { Gen3Gender.entries[it] }, a) }
                }
                13 -> {
                    val learn = (if (m != null && !m.isEmpty) e.learnable(ref(at)) else emptySet()).sorted()
                    val v = List(r.nextInt(0, 5)) { if (learn.isEmpty() || r.nextInt(12) == 0) r.nextInt(1, 620) else learn.random(r) }
                    op = "moves\t$at\t${v.joinToString(",")}"; run = { e.setMoves(ref(at), v) }
                }
                14 -> { val v = if (r.nextInt(4) == 0) 0 else if (r.nextInt(6) == 0) r.nextInt(1, 700) else e.holdable().randomOrNull(r) ?: 0; op = "item\t$at\t$v"; run = { e.setHeldItem(ref(at), v) } }
                15 -> { val k = r.nextInt(5); val n = r.nextInt(40); val c = if (k == 2) r.nextInt(3) else r.nextInt(1002); op = "count\t$k\t$n\t$c"; run = { e.setQuantity(KINDS[k], n, c) } }
                16 -> { val k = r.nextInt(5); val v = e.addable(KINDS[k]).randomOrNull(r)?.takeIf { r.nextInt(6) > 0 } ?: r.nextInt(1, 780); val c = if (k == 2) 1 else r.nextInt(1001)
                    op = "add\t$k\t$v\t$c"; run = { e.addItem(KINDS[k], v, c) } }
                17 -> { val v = r.nextLong(-5, 10_000_500); op = "money\t$v"; run = { e.setMoney(v) } }
                18 -> when (r.nextInt(40)) {
                    0 -> { op = "seen"; run = { e.markAllDex(false) } }
                    1 -> { op = "caught"; run = { e.markAllDex(true) } }
                    in 2..20 -> { op = "register"; run = { e.registerOwned() } }
                    else -> { op = "revert"; run = { e.restore(e.fresh().snapshot()) } }
                }
                19, 20 -> {
                    val to = place(other); val evolve = r.nextBoolean()
                    op = "trade\t$at\t$to\t${if (evolve) 1 else 0}"
                    run = {
                        val a = e.monAt(ref(at)); val b = other.monAt(ref(to))
                        when {
                            a != null && b != null -> Gen6Trade.swap(g[i].side, ref(at), g[1 - i].side, ref(to), evolve, evolve)
                            a != null -> Gen6Trade.send(g[i].side, ref(at), g[1 - i].side, ref(to), evolve)
                            b != null -> Gen6Trade.send(g[1 - i].side, ref(to), g[i].side, ref(at), evolve)
                            else -> throw TradeRefused("Both places are empty.")
                        }
                    }
                }
                else -> { op = "back\t$at"; run = { TradeBack.run(g[i].side, ref(at), g[1 - i].side) } }
            }
            val why = try { run(); "" } catch (x: Exception) { x.message ?: "?" }
            out("op\t$i\t$op\t=\t${if (why.isEmpty()) "ok" else "no"}\t${crc(g[0].e)}\t${crc(g[1].e)}\t${why.replace('\n', ' ').replace('\t', ' ')}")
        }
    }

    private companion object {
        val ORDERS = listOf("ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
            "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA")
        val KINDS = listOf(PocketKind.ITEMS, PocketKind.MEDICINE, PocketKind.TMHM, PocketKind.BERRIES, PocketKind.KEY)
        val NAMES = listOf("A", "Bo's", "", "  ", "MORETHANTWELVECHARS", "Exactly12chr", "FourteenLetter", "Éclair", "ポケ", "漢字", "♂♀", "a", "Z z", "É!?.")
    }
}
