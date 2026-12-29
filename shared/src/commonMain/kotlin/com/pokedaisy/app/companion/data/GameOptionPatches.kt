package com.pokedaisy.app.companion.data

/** The native core owns reversible, expected-byte-checked ROM edits. File bytes never change. */
interface RomOptionPatcher {
    fun unpatch()
    fun patch(expectAt: Long, expect: ByteArray, at: Long, value: ByteArray): Boolean
}

/** Game options share one native patch set; a failed group must not leave half a feature or erase another. */
object GameOptionPatches {
    data class Result(val tms: Boolean, val text: Boolean, val hm: Boolean = false,
                      val full: Boolean = false, val cap: Boolean = false,
                      val beep: Boolean = false, val poison: Boolean = false, val run: Boolean = false,
                      val wild: Boolean = false, val evo: Boolean = false,
                      val catchAll: Boolean = false, val fish: Boolean = false,
                      val pin: Boolean = false, val mirage: Boolean = false,
                      val nick: Boolean = false, val click: Boolean = false)
    fun apply(host: RomOptionPatcher, sites: List<ReusableTms.Site>, text: InstantText.Patch?,
              hm: HmFree.Patch? = null, full: ExpShare.Found? = null,
              cap: LevelCap.Found? = null, level: Int = 0,
              beepOff: InstantText.Patch? = null, poisonOff: InstantText.Patch? = null, run: InstantText.Patch? = null,
              wildOff: InstantText.Patch? = null,
              /** A RANDOMIZE-made FireRed / LeafGreen's evolutions before the National Dex ([EvolutionUnlock]). */
              evo: HmFree.Patch? = null,
              /** ALWAYS CATCH ([AlwaysCatch]). */
              catchAll: InstantText.Patch? = null,
              /** EASY FISHING ([EasyFishing]). */
              fish: InstantText.Patch? = null,
              /** WILD PIN on a Game Boy game whose slots are in ROM ([GbWildPin.gen2]). */
              pin: InstantText.Patch? = null,
              /** MIRAGE ISLAND ([MirageIsland]). */
              mirage: InstantText.Patch? = null,
              /** SKIP NICKNAMES ([SkipNicknames]). */
              nick: InstantText.Patch? = null,
              /** TEXT CLICK off ([TextClick]). */
              clickOff: InstantText.Patch? = null): Result {
        fun writes(items: List<InstantText.Write>) = items.all { host.patch(it.addr, it.expect, it.addr, it.value) }
        val enabled = listOf(sites.isNotEmpty(), text != null, hm != null, full != null, cap != null && level in 1..99,
            beepOff != null, poisonOff != null, run != null, wildOff != null, evo != null, catchAll != null,
            fish != null, pin != null, mirage != null, nick != null, clickOff != null)
        val groups: List<() -> Boolean> = listOf(
            { sites.all { host.patch(it.at, it.expect, it.branch, it.value) } },
            { writes(text!!.writes) }, { writes(hm!!.writes) }, { writes(full!!.full) },
            { writes(LevelCap.writes(cap!!, level)) },
            // LOW HP BEEP / FIELD POISON off (QuietPatches).
            { writes(beepOff!!.writes) }, { writes(poisonOff!!.writes) },
            // RUNNING SHOES (a Game Boy cart's, GbGamePatches): its trampoline, then the jump to it.
            { writes(run!!.writes) },
            // WILD ENCOUNTERS off where the game has no switch byte (WildEncounters.Gate).
            { writes(wildOff!!.writes) },
            { writes(evo!!.writes) },
            { writes(catchAll!!.writes) },
            { writes(fish!!.writes) },
            { writes(pin!!.writes) },
            { writes(mirage!!.writes) },
            { writes(nick!!.writes) },
            { writes(clickOff!!.writes) },
        )
        val applied = BooleanArray(groups.size)
        host.unpatch()
        for (i in groups.indices) {
            if (!enabled[i]) continue
            if (groups[i]()) { applied[i] = true; continue }
            // Restore successful groups from clean bytes. A restoration can itself fail, so drop that
            // group and retry the remaining ones; at most one group is dropped on each pass.
            while (true) {
                host.unpatch()
                val failed = groups.indices.firstOrNull { applied[it] && !groups[it]() } ?: break
                applied[failed] = false
            }
        }
        return Result(applied[0], applied[1], applied[2], applied[3], applied[4], applied[5], applied[6], applied[7], applied[8], applied[9], applied[10],
            applied[11], applied[12], applied[13], applied[14], applied[15])
    }
}
