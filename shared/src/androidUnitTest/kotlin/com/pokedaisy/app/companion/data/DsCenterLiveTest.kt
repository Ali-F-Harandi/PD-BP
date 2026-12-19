package com.pokedaisy.app.companion.data

import org.junit.Assume
import org.junit.Test
import java.io.File
import okio.Path.Companion.toPath

/**
 * Opt-in: [DsCenter] on a real game's RAM, for nds_dump. `DS_CENTER_LIVE=<dir>` holds `mainram.bin` (nds_dump's `dump`),
 * `DS_CENTER_ROM` the cart, `DS_CENTER_GAME` its [GameKind] and `DS_CENTER_MODE` one of
 * - `damage`: each Pokémon's HP to 1, status poisoned, its first move's PP to 0 (to see the game take a record of ours),
 * - `heal`: HEAL THE PARTY,
 * - `forget:SLOT:INDEX`: FORGET A MOVE,
 * - `tm:ITEM:MOVE:SLOT:INDEX`: a TM / HM used from the bag ([DsTm]),
 * - `relearn:SLOT:MOVE:INDEX`: RELEARN A MOVE (INDEX -1 = a free slot),
 * - `nick:SLOT:NAME:SPECIES_NAME`: NICKNAME,
 * - `clone:SRC:PERSONALITY:SPECIES`: slot SRC's Pokémon copied into a new last slot as SPECIES with another personality (a
 *   second Pokémon for `swap` on a save that has one),
 * - `givetm:ITEM:COUNT`: COUNT of TM / HM ITEM into the bag's TM pocket's first free slot (one of Boundless Black 2's
 *   added machines: its bit, [BoundlessBlack2.Build.ownedMachines]),
 * - `check`: print the party as the companion reads it,
 * - `tms`: each TM / HM in the bag's pocket (and Boundless Black 2's added machines, [boundlessMachines]) and the move the
 *   app's [MoveLearning.tmMove] says it teaches,
 * - `relearnable:SLOT`: the moves RELEARN would offer [SLOT] ([relearnableMoves], the cart's pages extracted into `DS_CENTER_ART`).
 * Boundless Black 2 ([BoundlessBlack2]) is read as the app reads it: its build, tables and move records from the cart.
 * Several modes run one after the other, comma separated. The words that changed go to `<dir>/pokes.txt` as nds_dump `poke32` lines.
 */
class DsCenterLiveTest {
    /** Every DS HM's move (Gen 4's eight with HeartGold's Whirlpool, Gen 5's Dive): never forgotten for a TM. */
    private val HM_MOVES = setOf(15, 19, 57, 70, 127, 249, 250, 291, 431, 432)

    @org.junit.After
    fun reset() {
        boundlessBlack2 = false
        BoundlessBlack2.data = null
        BoundlessBlack2.build = null
        DsMoveStats.hackStats = null
        DsMoveStats.hackEffects = null
        NdsArt.dir = null
    }

    @Test
    fun live() {
        val dir = System.getenv("DS_CENTER_LIVE")
        Assume.assumeTrue("set DS_CENTER_LIVE", dir != null)
        val game = GameKind.valueOf(System.getenv("DS_CENTER_GAME"))
        val rom = System.getenv("DS_CENTER_ROM").toPath()
        val gen5 = game.isGen5
        activeGame = game
        val boundless = BoundlessBlack2.matches(rom)
        boundlessBlack2 = boundless
        if (boundless) {
            BoundlessBlack2.build = BoundlessBlack2.buildOf(rom)
            BoundlessBlack2.data = NdsArt.readBoundless(rom)!!
            NdsArt.readHackMoves(rom)!!.let { (stats, effects) -> DsMoveStats.hackStats = stats; DsMoveStats.hackEffects = effects }
        }
        System.getenv("DS_CENTER_ART")?.let { art -> NdsArt.extractTo(rom, art.toPath()); NdsArt.dir = art.toPath() }
        val maxSpecies = if (boundless) BoundlessBlack2.LAST_SPECIES else if (gen5) 1000 else 600
        val tables5 = if (gen5 && !boundless) NdsArt.readGen5SaveTables(rom)!! else null
        val tables4 = if (gen5) null else NdsArt.readSaveTables(rom)!!
        val basePp: (Int) -> Int? = { m -> (if (boundless) DsMoveStats.stats(m)?.pp ?: 0 else tables5?.basePp(m) ?: tables4!!.basePp(m)).takeIf { it > 0 } }
        val ram = File(dir, "mainram.bin").readBytes()
        val before = ram.copyOf()
        val calls = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = ram.copyOfRange((addr - 0x02000000L).toInt(), (addr - 0x02000000L).toInt() + len)
            override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.copyInto(ram, (addr - 0x02000000L).toInt()); return true }
        }
        val free = GameField.SCREEN or GameField.KNOWN
        fun records(): Triple<Long, Int, Int> {
            val cfg5 = gen5ConfigFor(game)
            if (cfg5 != null) {
                val img = gen5Image(calls::read, cfg5)
                return Triple(img + cfg5.partyOff + 8, u32le(calls.read(img + cfg5.partyOff + 4, 4), 0).toInt(), GEN5_MON_SIZE)
            }
            val cfg = gen4ConfigFor(game)!!
            val body = u32le(calls.read(cfg.saveDataPtr, 4), 0) + cfg.bodyOff
            return Triple(body + cfg.partyOff + 8, u32le(calls.read(body + cfg.partyOff + 4, 4), 0).toInt(), GEN4_MON_SIZE)
        }
        val (base, count, size) = records()
        // Several modes in one run, comma separated (tm:..,relearn:..,nick:..), each on the RAM the last left.
        for (mode in (System.getenv("DS_CENTER_MODE") ?: "check").split(",")) when {
            mode == "damage" -> for (s in 0 until records().second) {
                val o = DsCenter.open(calls.read(base + s * size, size), gen5) ?: error("slot $s doesn't open")
                if (o.isEgg) continue
                o.party[0] = if (gen5) 5 else 0x08; o.party[1] = 0; o.party[2] = 0; o.party[3] = 0
                o.party[6] = 1; o.party[7] = 0
                o.blocks[o.block('B') + 8] = 0
                calls.write(base + s * size, o.close())
            }
            mode == "heal" -> println("heal: " + DsCenter.heal(game, calls, free, basePp))
            mode.startsWith("moves:") -> {
                val (slot, from, to) = mode.removePrefix("moves:").split(":").map { it.toInt() }
                val mon = decodeGen4PartyMon(calls.read(base + slot * size, size), 0, maxSpecies, size)!!
                println("moves: " + DsPartyOrder.reorderMoves(game, calls, free, slot, mon.personality, from, to))
            }
            mode.startsWith("swap:") -> {
                val (a, b) = mode.removePrefix("swap:").split(":").map { it.toInt() }
                fun pers(s: Int) = u32le(calls.read(base + s * size, 4), 0)
                println("swap: " + DsPartyOrder.swap(game, calls, free, a, b, pers(a), pers(b)))
            }
            mode.startsWith("tm:") -> {
                // tm:ITEM:MOVE:SLOT:INDEX (the move the machine teaches, its PP the cart's)
                val (item, move, slot, index) = mode.removePrefix("tm:").split(":").map { it.toInt() }
                val mon = decodeGen4PartyMon(calls.read(base + slot * size, size), 0, maxSpecies, size)!!
                val hm = item in 420..427 || boundless && BoundlessBlack2.data!!.machine(item)?.hm == true
                println("tm: " + DsTm.use(game, calls, free, item, move, basePp(move) ?: 0, hm, HM_MOVES,
                    slot, mon.personality, index))
            }
            mode.startsWith("relearn:") -> {
                // relearn:SLOT:MOVE:INDEX (INDEX -1 = into a free slot)
                val (slot, move, index) = mode.removePrefix("relearn:").split(":").map { it.toInt() }
                val mon = decodeGen4PartyMon(calls.read(base + slot * size, size), 0, maxSpecies, size)!!
                println("relearn: " + DsCenter.relearn(game, calls, free, slot, mon.personality, move, index, basePp(move) ?: 0, HM_MOVES))
            }
            mode.startsWith("nick:") -> {
                // nick:SLOT:NAME:SPECIES_NAME
                val (slot, name, species) = mode.removePrefix("nick:").split(":")
                val mon = decodeGen4PartyMon(calls.read(base + slot.toInt() * size, size), 0, maxSpecies, size)!!
                println("nick: " + DsCenter.nickname(game, calls, free, slot.toInt(), mon.personality, name, species))
            }
            mode.startsWith("clone:") -> {
                val (src, pers, species) = mode.removePrefix("clone:").split(":").map { it.removePrefix("0x").toLong(if (it.startsWith("0x")) 16 else 10) }
                val (_, n, _) = records()
                val o = DsCenter.open(calls.read(base + src * size, size), gen5)!!
                val blocks = ByteArray(0x80)
                val order = GEN4_BLOCK_ORDERS[(((pers ushr 13) and 0x1F) % 24).toInt()]
                for ((i, c) in order.withIndex()) o.blocks.copyInto(blocks, i * 32, o.block(c), o.block(c) + 32)
                blocks[order.indexOf('A') * 32] = species.toByte(); blocks[order.indexOf('A') * 32 + 1] = (species shr 8).toByte()
                var sum = 0
                for (i in 0 until 0x80 step 2) sum += u16le(blocks, i)
                val rec = ByteArray(size)
                for (k in 0 until 4) rec[k] = (pers shr (8 * k)).toByte()
                rec[6] = sum.toByte(); rec[7] = (sum shr 8).toByte()
                gen4Crypt(blocks, 0, 0x80, (sum and 0xFFFF).toLong()).copyInto(rec, 8)
                gen4Crypt(o.party, 0, o.party.size, pers).copyInto(rec, GEN4_BOX_SIZE)
                calls.write(base + n * size, rec)
                val countAt = base - 4
                calls.write(countAt, byteArrayOf((n + 1).toByte(), 0, 0, 0))
                println("clone: slot $n species $species personality %08X".format(pers))
            }
            mode.startsWith("givetm:") && boundless && BoundlessBlack2.data!!.machine(mode.split(":")[1].toInt()) != null -> {
                // Boundless Black 2's added machines: their bit (BoundlessBlack2.Build.ownedMachines), never the pocket.
                val item = mode.split(":")[1].toInt()
                val i = item - BoundlessBlack2.FIRST_MACHINE_ITEM
                val at = BoundlessBlack2.data!!.build.ownedMachines + i / 8
                calls.write(at, byteArrayOf((calls.read(at, 1)[0].toInt() or (1 shl (i % 8))).toByte()))
                println("givetm: added machine $item (${BoundlessBlack2.data!!.machine(item)!!.label}) bit at 0x${at.toString(16)}")
            }
            mode.startsWith("givetm:") -> {
                val (item, n) = mode.removePrefix("givetm:").split(":").map { it.toInt() }
                val (at, slots) = DsTm.tmPocket(game, calls::read)!!
                val raw = calls.read(at, slots * 4)
                val i = (0 until slots).first { u16le(raw, it * 4) == 0 }
                calls.write(at + i * 4, byteArrayOf(item.toByte(), (item shr 8).toByte(), n.toByte(), 0))
                println("givetm: $item x$n into slot $i")
            }
            mode == "tms" -> {
                val (at, slots) = DsTm.tmPocket(game, calls::read)!!
                val raw = calls.read(at, slots * 4)
                val t = (gen5ConfigFor(game)?.pokedexTables ?: gen4ConfigFor(game)?.pokedexTables)
                for (i in 0 until slots) {
                    val item = u16le(raw, i * 4).takeIf { it != 0 } ?: continue
                    println("tm item $item x${u16le(raw, i * 4 + 2)}: ${MoveLearning.tmLabel(item)} isTm ${MoveLearning.isTm(item)} " +
                        "move ${t?.let { MoveLearning.tmMove(it, item) }} pp ${t?.let { MoveLearning.tmMove(it, item) }?.let(basePp)}")
                }
                if (boundless) {
                    val reader = object : MemoryReader { override fun readCoreMemory(addr: Long, size: Int) = calls.read(addr, size) }
                    val names = t?.let { MoveLearning.tmMoveNames(it) }.orEmpty()
                    for (it in boundlessMachines(reader)) println("added machine ${it.itemId} x${it.quantity} pocket ${it.pocket}: " +
                        "${MoveLearning.tmLabel(it.itemId)} isTm ${MoveLearning.isTm(it.itemId)} move ${t?.let { tt -> MoveLearning.tmMove(tt, it.itemId) }} " +
                        "name ${names[it.itemId]} pp ${t?.let { tt -> MoveLearning.tmMove(tt, it.itemId) }?.let(basePp)}")
                }
                for (s in 0 until records().second) {
                    val mon = decodeGen4PartyMon(calls.read(base + s * size, size), 0, maxSpecies, size) ?: continue
                    println("tm learnable by slot $s (species ${mon.species}): " +
                        t?.gen4?.let { Gen4Dex.machines(it, mon.species) }?.joinToString { "${it.label} ${it.move}" })
                }
            }
            mode.startsWith("relearnable:") -> {
                val slot = mode.removePrefix("relearnable:").toInt()
                val mon = decodeGen4PartyMon(calls.read(base + slot * size, size), 0, maxSpecies, size)!!
                val t = (gen5ConfigFor(game)?.pokedexTables ?: gen4ConfigFor(game)?.pokedexTables)!!
                println("relearnable $slot (species ${mon.species} lv ${mon.level}): " +
                    relearnableMoves(t, null, mon.species, mon.level, mon.moves.toList())?.map { it to basePp(it) })
            }
            mode.startsWith("forget:") -> {
                val (slot, index) = mode.removePrefix("forget:").split(":").map { it.toInt() }
                val mon = decodeGen4PartyMon(calls.read(base + slot * size, size), 0, maxSpecies, size)!!
                println("forget: " + DsCenter.forget(game, calls, free, slot, mon.personality, index, mon.moves[index]))
            }
        }
        for (s in 0 until records().second) {
            val m = decodeGen4PartyMon(calls.read(base + s * size, size), 0, maxSpecies, size)
            println("slot $s: " + (m?.let { "species ${it.species} \"${it.nickname}\" hp ${it.hp}/${it.maxHp} status ${it.status} moves ${it.moves.toList()} pp ${it.pp.toList()}" } ?: "doesn't decode"))
        }
        DsTm.tmPocket(game, calls::read)?.let { (at, slots) ->
            val raw = calls.read(at, slots * 4)
            println("tm pocket: " + (0 until slots).map { u16le(raw, it * 4) to u16le(raw, it * 4 + 2) }.filter { it.first != 0 })
        }
        File(dir, "pokes.txt").printWriter().use { out ->
            for (i in ram.indices step 4) {
                if ((0 until 4).any { ram[i + it] != before[i + it] }) out.println("poke32 0x%08X 0x%08X".format(0x02000000L + i, u32le(ram, i)))
            }
        }
    }
}
