package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.kits.KitFeature
import com.pokedaisy.app.companion.kits.KitFeatures
import com.pokedaisy.app.companion.kits.KitHint
import okio.Path

/**
 * The QoL features' finders the way a game kit's `[features]` says ([KitFeatures]): a feature it turns off finds
 * nothing; one it gives places for is looked for only there, each place's CRC32 checked against the ROM first (a place
 * that doesn't hold finds nothing: the app doesn't then search elsewhere); the rest are searched for as in any game.
 * With no kit, each is the finder's own `find`. Reads the file: off the UI thread.
 */
class KitFeatureFinds(private val rom: Path, private val kit: KitFeatures?) {
    /** Why a kit's places found nothing, by feature (for the log). */
    val refused = LinkedHashMap<KitFeature, String>()

    fun wild(): Long = pick(KitFeature.WILD_ENCOUNTERS, { WildEncounters.find(rom).takeIf { it != 0L } }) { r, p ->
        WildEncounters.findAt(r, p[0]).takeIf { it != 0L }
    } ?: 0L

    /** WILD ENCOUNTERS OFF by StandardWildEncounter itself ([WildEncounters.Gate.find]), only where there's no switch or
     * the host can't hold it ([held] false: a build with no field reads). */
    fun wildGate(held: Boolean = true): InstantText.Patch? =
        if (kit?.offers(KitFeature.WILD_ENCOUNTERS) == false || held && wild() != 0L) null
        else runCatching { WildEncounters.Gate.find(rom) }.getOrNull()

    fun tms(): List<ReusableTms.Site> = pick(KitFeature.REUSABLE_TMS, { ReusableTms.find(rom).ifEmpty { null } }) { r, p ->
        ReusableTms.findAt(r, p).ifEmpty { null }
    } ?: emptyList()

    /** A newer-engine hack built with reusable TMs ([ReusableTms.alreadyReusable]): nothing to patch, the row says so. */
    fun tmsBuiltIn(): Boolean = kit?.offers(KitFeature.REUSABLE_TMS) != false && ReusableTms.alreadyReusable(rom)

    fun text(): InstantText.Patch? = pick(KitFeature.INSTANT_TEXT, { InstantText.find(rom) }) { r, p -> InstantText.findAt(r, p) }

    fun hm(): HmFree.Patch? = pick(KitFeature.HM_FREE, { HmFree.find(rom) }) { r, p -> HmFree.locateAt(r, p[0], p[1])?.patch }

    /** Cmd_getexp, for EXP SHARE and LEVEL CAP alike: either one's place stands for both (it's the same function). */
    private fun getexpFeature(): KitFeature =
        if (kit?.hints?.containsKey(KitFeature.LEVEL_CAP) == true && kit.hints[KitFeature.EXP_SHARE] == null) KitFeature.LEVEL_CAP
        else KitFeature.EXP_SHARE

    fun exp(): ExpShare.Found? = if (kit?.offers(KitFeature.EXP_SHARE) == false) null
        else pick(getexpFeature(), { ExpShare.find(rom) }) { r, p -> ExpShare.find(r, p[0]) }

    /** The game pays the whole party itself ([ExpShare.sharedByGame]): nothing to switch, the row says so. */
    fun expBuiltIn(): Boolean = kit?.offers(KitFeature.EXP_SHARE) != false && ExpShare.sharedByGame(rom)

    fun cap(): LevelCap.Found? = if (kit?.offers(KitFeature.LEVEL_CAP) == false) null
        else pick(getexpFeature(), { LevelCap.find(rom) }) { r, p -> LevelCap.find(r, p[0]) }

    fun center(): PokemonCenter.Found? = pick(KitFeature.POKEMON_CENTER, { PokemonCenter.find(rom) }) { r, p -> PokemonCenter.findAt(r, p[0]) }

    /** ALWAYS CATCH: no game kit names its place yet, so always searched. */
    fun catchAll(): InstantText.Patch? = runCatching { AlwaysCatch.find(rom) }.getOrNull()

    fun quiet(): QuietPatches.Found? {
        val beep = pick(KitFeature.LOW_HP_BEEP, { QuietPatches.find(rom)?.beep }) { r, p -> QuietPatches.findAt(r, p[0], NONE)?.beep }
        val poison = pick(KitFeature.FIELD_POISON, { QuietPatches.find(rom)?.poison }) { r, p -> QuietPatches.findAt(r, NONE, p[0])?.poison }
        return if (beep == null && poison == null) null else QuietPatches.Found(beep, poison)
    }

    /** [f]'s result: null when the kit turns it off; at its places when it gives some; else [search]. */
    private fun <T : Any> pick(f: KitFeature, search: () -> T?, at: (LittleEndianReader, List<Int>) -> T?): T? {
        if (kit?.offers(f) == false) return null
        val hints = kit?.hints?.get(f) ?: return runCatching(search).getOrNull()
        return runCatching {
            withRomFile(rom) { file ->
                if (!hints.all { holds(file.cartReader(), it) }) { refused[f] = "the ROM's bytes at its place aren't the kit's (CRC32)"; null }
                else at(FileLittleEndian(file), hints.map { it.offset })
                    ?: null.also { refused[f] = "the code at its place isn't what the app looks for" }
            }
        }.getOrNull()
    }

    companion object {
        /** A place QuietPatches.findAt turns down at once (the other one's is the kit's). */
        private const val NONE = -1

        /** Whether [h]'s CRC32 is the ROM's [KitHint.BYTES] bytes at its place. */
        fun holds(read: (Long, Int) -> ByteArray?, h: KitHint): Boolean {
            val b = read(h.offset.toLong(), KitHint.BYTES) ?: return false
            return crc32(b) == h.crc32
        }
    }
}
