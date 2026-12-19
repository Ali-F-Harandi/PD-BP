package com.pokedaisy.app.companion.data

/**
 * WILD PIN on the Game Boy ([WildPin] is the GBA's; the same PIN on GUIDE > HERE's and the HUD WILD's GRASS / CAVE and
 * SURFING rows): the next encounter that way on this map is the pinned species, at the levels its own slots there have.
 * The game still makes the Pokémon; only the slot it can roll changes, for one encounter. The two generations keep their
 * slots apart, so each is pinned its own way:
 *
 * - Gen 1 (Red / Blue / Yellow, every language [GbField] knows): LoadWildData copies the map's slots from ROM into
 *   wGrassMons / wWaterMons (10 {level, species} each, right after wGrassRate / wWaterRate) as the map loads, and
 *   TryDoWildEncounter rolls on that copy. While a pin is on, those 20 bytes are written over each free frame they hold
 *   anything else (a reload, a state load) and put back when it ends, only where they still hold the pin's. A state (the
 *   resume one, a REWIND entry) or the save made while pinned carries the pin's slots: [Runner.frame] puts the map's own
 *   back ([heal]), so a pin never comes back by itself, with achievements on. Species are the carts' internal ids ([gen1InternalToDexYellow], the same in every retail cart).
 * - Gen 2 (Gold / Silver / Crystal): ChooseWildEncounter reads the map's record in ROM each time (grass: map group,
 *   number, three rates, then morning / day / night's 7 {level, species}; water: group, number, rate, 3 slots), so the
 *   record's slots go into the running ROM as a game-option patch (every time of day's), each write checked against the
 *   file's bytes; the file is never written. The records are found by the tables' own shape (a chain of records ending
 *   with -1), not an address, so another language or a RANDOMIZE cart finds its own. A swarm on the map (the game's own
 *   table checked first) keeps its swarm.
 *
 * The pin ends on the frame a wild battle starts ([battle] = Gen 1's wIsInBattle / Gen 2's wBattleMode going 0 -> 1; a
 * trainer's, 2, keeps it), on another map, or on UNPIN. Fishing, headbutt and rock smash aren't pinned: Gen 1's first two
 * rods aren't the map's at all, and Gen 2's rods go through shared fish groups and their time-of-day tables.
 */
object GbWildPin {
    /** Gen 1's copy in WRAM: [at] holds [original] (the map's slots, as the ROM has them) and takes [pinned]. */
    class Ram(val at: Long, original: ByteArray, pinned: ByteArray, val curMap: Long, val map: Int) {
        private val o = original.copyOf()
        private val p = pinned.copyOf()
        val original: ByteArray get() = o.copyOf()
        val pinned: ByteArray get() = p.copyOf()
    }

    /** A pin's way in: [ram] (Gen 1) or [rom] (Gen 2), and the battle byte that ends it ([battle], 1 = a wild battle). */
    class Plan(val ram: Ram?, val rom: InstantText.Patch?, val battle: Long)

    /** The methods a Game Boy pin takes. */
    val METHODS = setOf(WildPin.Method.LAND, WildPin.Method.WATER)

    /** The games so far: retail Red / Blue / Yellow (every language [GbField] has) and Gold / Silver / Crystal. */
    fun offered(game: GameKind?): Boolean = when (game) {
        GameKind.RED, GameKind.BLUE, GameKind.YELLOW -> !gen1Shin && GbField.forGame(game) is GbField.Gen1
        GameKind.GOLD, GameKind.SILVER, GameKind.CRYSTAL -> true
        else -> false
    }

    /** [dex] pinned by [method] on map [group].[num] of the running [game] (its cart's bytes [rom]), or null where it can't be. */
    fun plan(game: GameKind, rom: ByteArray, group: Int, num: Int, method: WildPin.Method, dex: Int): Plan? {
        if (!offered(game) || method !in METHODS) return null
        if (game.isGen1) {
            val field = GbField.forGame(game) as? GbField.Gen1 ?: return null
            return gen1(field, { off, len -> if (off < 0 || off + len > rom.size) null else rom.copyOfRange(off.toInt(), off.toInt() + len) }, num, method, dex)
        }
        return gen2(rom, group, num, method, dex, activeGen2.battleMode)
    }

    /** Each slot [i] of [count] gets [species] at the level of its own slots' [levels], in turn: their spread kept. */
    internal fun slots(count: Int, species: Int, levels: List<Int>): ByteArray =
        ByteArray(count * 2).also { b -> for (i in 0 until count) { b[2 * i] = levels[i % levels.size].toByte(); b[2 * i + 1] = species.toByte() } }

    /** The levels [species] has in the {level, species} pairs [pairs], in slot order (empty = none). */
    internal fun levelsOf(pairs: ByteArray, species: Int): List<Int> =
        (0 until pairs.size / 2).filter { (pairs[2 * it + 1].toInt() and 0xFF) == species }.map { pairs[2 * it].toInt() and 0xFF }

    /**
     * Gen 1: [dex] pinned by [method] on map [map] of the running [field]'s cart ([rom] reads it). Null where the map has no
     * such slots or [dex] isn't in them.
     */
    fun gen1(field: GbField.Gen1, rom: (Long, Int) -> ByteArray?, map: Int, method: WildPin.Method, dex: Int): Plan? {
        val (at, original) = field.wildSlots(rom, map, water = method == WildPin.Method.WATER) ?: return null
        val internal = gen1InternalToDexYellow.indices.filter { it > 0 && gen1InternalToDexYellow[it] == dex }
        val mine = (0 until original.size / 2).filter { (original[2 * it + 1].toInt() and 0xFF) in internal }
        if (mine.isEmpty() || method !in METHODS) return null
        val species = original[2 * mine.first() + 1].toInt() and 0xFF
        val pinned = slots(original.size / 2, species, mine.map { original[2 * it].toInt() and 0xFF })
        return Plan(Ram(at, original, pinned, field.curMapAt, map), null, field.inBattleAt)
    }

    /**
     * Gen 1: the current map's slots put back from the cart where the WRAM copy holds an earlier pin's (one species in every
     * slot, which the cart's own list doesn't have): a state or a save made while one was on. [keep] is the pin that's on now.
     */
    fun heal(field: GbField.Gen1, g: GameCalls, keep: Ram? = null) {
        val map = g.read(field.curMapAt, 1).firstOrNull()?.toInt()?.and(0xFF) ?: return
        for (water in listOf(false, true)) {
            val (at, original) = field.wildSlots({ off, len -> g.rom(off, len) }, map, water) ?: continue
            if (keep != null && keep.map == map && keep.at == at) continue
            val now = g.read(at, original.size)
            if (now.size == original.size && !now.contentEquals(original) && oneSpecies(now) && !oneSpecies(original)) g.write(at, original)
        }
    }

    private fun oneSpecies(pairs: ByteArray): Boolean = pairs[1].toInt() != 0 && (1 until pairs.size step 2).all { pairs[it] == pairs[1] }

    private const val GRASS_SLOTS = 7
    private const val TIMES = 3
    private const val WATER_SLOTS = 3
    private const val GRASS_BYTES = 2 + TIMES + TIMES * GRASS_SLOTS * 2
    private const val WATER_BYTES = 2 + 1 + WATER_SLOTS * 2
    /** A grass table runs at least this many records (the swarm tables are two or three). */
    private const val MIN_RECORDS = 8

    /**
     * Gen 2: [dex] pinned by [method] on map [group].[num] of cart [rom] (its bytes), its battle byte [battle]. Null where
     * the record isn't found once in the tables or doesn't hold [dex].
     */
    fun gen2(rom: ByteArray, group: Int, num: Int, method: WildPin.Method, dex: Int, battle: Long): Plan? {
        val water = when (method) { WildPin.Method.LAND -> false; WildPin.Method.WATER -> true; else -> return null }
        val at = gen2Record(rom, group, num, water) ?: return null
        val slotsAt = at + if (water) 3 else 2 + TIMES
        val sets = if (water) 1 else TIMES
        val per = if (water) WATER_SLOTS else GRASS_SLOTS
        val all = rom.copyOfRange(slotsAt, slotsAt + sets * per * 2)
        val everywhere = levelsOf(all, dex).ifEmpty { return null }
        val pinned = ByteArray(all.size)
        for (t in 0 until sets) {
            val set = all.copyOfRange(t * per * 2, (t + 1) * per * 2)
            slots(per, dex, levelsOf(set, dex).ifEmpty { everywhere }).copyInto(pinned, t * per * 2)
        }
        val writes = (all.indices step 4).map { o ->
            val n = minOf(4, all.size - o)
            InstantText.Write(GbGamePatches.TAG + slotsAt + o, all.copyOfRange(o, o + n), pinned.copyOfRange(o, o + n))
        }.filter { !it.expect.contentEquals(it.value) }
        return Plan(null, InstantText.Patch(writes.ifEmpty { return null }), battle)
    }

    /**
     * The cart offset of map [group].[num]'s grass (or [water]) record in the game's tables, or null unless found once. The
     * grass tables (Johto's, Kanto's) are runs of records ending with -1; each region's water table follows its grass
     * table's end (pokecrystal / pokegold's data/wild order), which keeps the short swarm tables and look-alike bytes out.
     */
    internal fun gen2Record(rom: ByteArray, group: Int, num: Int, water: Boolean): Int? {
        fun u(i: Int) = rom[i].toInt() and 0xFF
        fun record(p: Int, size: Int, rates: Int): Boolean {
            if (p < 0 || p + size > rom.size || u(p) == 0xFF || u(p) == 0 || u(p) > 26 || u(p + 1) == 0) return false
            val s = p + 2 + rates
            return (0 until (size - 2 - rates) / 2).all { val l = u(s + 2 * it); val sp = u(s + 2 * it + 1); l in 1..100 && sp in 1..251 }
        }
        /** The records from [p] on, if they end with -1 after at least [min]: their count, else 0. */
        fun run(p: Int, size: Int, rates: Int, min: Int): Int {
            var q = p; var n = 0
            while (record(q, size, rates)) { q += size; n++ }
            return if (n >= min && q < rom.size && u(q) == 0xFF) n else 0
        }
        val hits = ArrayList<Int>()
        var p = 0
        while (p + GRASS_BYTES <= rom.size) {
            if (!record(p, GRASS_BYTES, TIMES) || record(p - GRASS_BYTES, GRASS_BYTES, TIMES)) { p++; continue }
            val n = run(p, GRASS_BYTES, TIMES, MIN_RECORDS)
            if (n == 0) { p++; continue }
            val end = p + n * GRASS_BYTES
            val (start, count, size) = if (!water) Triple(p, n, GRASS_BYTES)
                else Triple(end + 1, run(end + 1, WATER_BYTES, 1, 1), WATER_BYTES)
            for (k in 0 until count) { val r = start + k * size; if (u(r) == group && u(r + 1) == num) hits += r }
            p = end
        }
        return hits.singleOrNull()
    }

    /**
     * The pin's frames (emu thread, once per advancing frame): [select] hands it a plan (null = none). Gen 1's slots are
     * kept in WRAM while the player is on the map and out of battle, and put back when the plan goes; [frame] says when the
     * plan's wild battle has started (the plan is then done: its RAM back, and [hold] on until that battle ends, for
     * RetroAchievements). Gen 2's ROM patch is the host's ([GbWildPin.Plan.rom], through the game options).
     */
    class Runner {
        @kotlin.concurrent.Volatile private var want: Plan? = null
        private var cur: Plan? = null
        private var done: Plan? = null
        private var was = false
        private var holdAt = 0L
        private var frames = 0
        /** The pinned battle is on: achievements stay idle till it ends. */
        var hold = false
            private set

        fun select(plan: Plan?) { want = plan }

        /** A new core (a restart, a state load): no RAM of ours is left in it. */
        fun reset() { cur = null; done = null; was = false; hold = false }

        /** One frame: the plan whose wild battle just started, else null. [gen1]: the running game's field (Gen 1 only), for
         * [heal] every few frames out of battle. */
        fun frame(g: GameCalls, gen1: GbField.Gen1? = null): Plan? {
            if (gen1 != null && frames++ % HEAL_EVERY == 0 && u8(g, gen1.inBattleAt) == 0) heal(gen1, g, want.takeUnless { it === done }?.ram)
            val w = want.takeUnless { it === done }
            cur?.let { c -> if (c !== w) { restore(g, c); cur = null } }
            if (w != null && cur == null) { cur = w; was = u8(g, w.battle) != 0 }
            val p = cur
            if (p == null) {
                if (hold && u8(g, holdAt) == 0) hold = false
                return null
            }
            val b = u8(g, p.battle)
            val started = b != 0 && !was
            was = b != 0
            if (started && b == 1) {
                restore(g, p); cur = null; done = p
                hold = true; holdAt = p.battle
                return p
            }
            if (b == 0) keep(g, p)
            return null
        }

        private fun keep(g: GameCalls, p: Plan) {
            val r = p.ram ?: return
            if (u8(g, r.curMap) != r.map) return
            val now = g.read(r.at, r.original.size)
            if (!now.contentEquals(r.pinned)) g.write(r.at, r.pinned)
        }

        private fun restore(g: GameCalls, p: Plan) {
            val r = p.ram ?: return
            if (g.read(r.at, r.pinned.size).contentEquals(r.pinned)) g.write(r.at, r.original)
        }

        private companion object { const val HEAL_EVERY = 8 }

        private fun u8(g: GameCalls, addr: Long) = g.read(addr, 1).firstOrNull()?.toInt()?.and(0xFF) ?: 0
    }
}
