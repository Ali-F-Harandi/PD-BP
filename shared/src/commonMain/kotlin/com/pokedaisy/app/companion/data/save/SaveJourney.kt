package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.AreaKind
import com.pokedaisy.app.companion.data.Boss
import com.pokedaisy.app.companion.data.CR_BADGE_FLAG
import com.pokedaisy.app.companion.data.G1_BADGE_FLAG
import com.pokedaisy.app.companion.data.GEN4_BADGE_FLAG
import com.pokedaisy.app.companion.data.GEN5_NATIONAL_DEX_FLAG
import com.pokedaisy.app.companion.data.Gen3Text
import com.pokedaisy.app.companion.data.GuideId
import com.pokedaisy.app.companion.data.SaveBank
import com.pokedaisy.app.companion.data.SaveProgress
import com.pokedaisy.app.companion.data.gameGuide
import com.pokedaisy.app.companion.data.hgHeaderPlaces
import com.pokedaisy.app.companion.data.mapPlaceIdsPlatinum
import com.pokedaisy.app.companion.data.mapPlacesHeartGold
import com.pokedaisy.app.companion.data.mapPlacesPlatinum
import com.pokedaisy.app.companion.data.mapSecData
import com.pokedaisy.app.companion.data.mapSecDataEmerald
import com.pokedaisy.app.companion.data.retailAreaThings
import com.pokedaisy.app.companion.i18n.tr

/**
 * The SAVE EDITOR's JOURNEY page: what a save remembers of the way so far, read from an editor's working blocks. The bosses
 * beaten (the GUIDE's own list against the save's flags), the Pokémon met once, the Day Care, the ones roaming and the Hall
 * of Fame. Read only but for [bringBack] (what the game's own Hall of Fame script does, or a beaten one there again) and
 * [putBack] (an item there to pick up again): the short list the user allowed (2026-12-26), whose flags no story script reads.
 *
 * A part is null where the game has none, or where its place in the save was never checked ([DayCares] of Gen 7, Gen 5's and
 * Gen 6's roaming Pokémon), so the page leaves it out instead of saying "none".
 */
class SaveJourney(
    val bosses: List<BossDone>?,
    val once: List<MetOnce>?,
    val dayCares: List<DayCare>?,
    val roaming: List<Roaming>?,
    /** The newest first. */
    val fame: List<FameTeam>?,
    val pickups: List<Pickup>? = null,
) {
    /** [title] and [where] in the GUIDE's English. */
    class BossDone(val title: String, val where: String, val done: Boolean)

    enum class Met {
        /** Not caught, and still there to be met (or not yet). */
        NOT_YET,
        CAUGHT,
        /** Fought: the game doesn't tell a caught one from a beaten one, and never brings it back itself. */
        FOUGHT,
        /** Beaten or run from, not caught: it's there again after the next win at the League. */
        GONE,
    }

    class MetOnce(val id: OneTime, val name: String, val state: Met, /** [bringBack] can have it back now. */ val canReturn: Boolean)

    /**
     * An item lying somewhere (or [hidden]) that the save remembers as [taken]. [place]: its area, [where]: the map in it
     * ("" the area's own), both in the GUIDE's English. A key item, an HM or one whose flag a script asks about is no part of the list.
     */
    class Pickup(val flag: Int, val item: Int, val name: String, val quantity: Int, val place: String, val where: String, val hidden: Boolean, val taken: Boolean)

    /** [level] when it was left, [levelNow] with the experience of its steps. */
    class DayCareMon(val mon: SaveMon, val level: Int, val levelNow: Int)

    /** [name]: which one, where the game has two; null = the only one. */
    class DayCare(val name: String?, val mons: List<DayCareMon>, val eggWaiting: Boolean)

    class Roaming(val species: Int, val level: Int, val hp: Int, /** 0: not known. */ val maxHp: Int, val shiny: Boolean, val hurt: Boolean)

    /** [species] as the game numbers it, for its icon. An [egg] counts too: Gen 3 keeps one that was in the party. */
    class FameMon(val species: Int, val name: String, val level: Int, val shiny: Boolean, val egg: Boolean = false)

    /** The [number]th win (0: not known); [date] as year, month, day where the game keeps it. */
    class FameTeam(val number: Int, val date: Triple<Int, Int, Int>?, val mons: List<FameMon>)

    val isEmpty: Boolean get() = bosses == null && once == null && dayCares == null && roaming == null && fame == null && pickups == null

    companion object {
        /** [editor]'s save as it stands, or null for one this page can't read (a ROM hack that moved its save). */
        fun read(editor: MonSaveEditor): SaveJourney? = JourneyReader.of(editor)?.read()?.takeIf { !it.isEmpty }

        /**
         * Puts a [Met.GONE] Pokémon back where it's met, as entering the Hall of Fame does: refused where that script wouldn't
         * (before the first win at the League, or for one caught). A [Met.FOUGHT] one the game never brings back comes back
         * too when the Pokédex says it was never caught ([OneTime.Flags.again]).
         */
        fun bringBack(editor: MonSaveEditor, id: OneTime) {
            val r = JourneyReader.of(editor)
            val met = r?.once()?.firstOrNull { it.id == id }
            if (r == null || met?.canReturn != true) throw SaveEditRefused(tr("The game wouldn't bring it back now"))
            r.clearFlags(id.returnFlags(r.layoutKey))
        }

        /** The items lying around this save's game, or null for a game without the list. */
        fun pickups(editor: MonSaveEditor): List<Pickup>? = JourneyReader.of(editor)?.pickups()

        /** The item of [flag] lies where it was picked up again. Refused for a flag that's none of [pickups], or not taken. */
        fun putBack(editor: MonSaveEditor, flag: Int) {
            val r = JourneyReader.of(editor)
            if (r?.pickups()?.firstOrNull { it.flag == flag }?.taken != true) throw SaveEditRefused(tr("It hasn't been picked up"))
            r.clearFlags(listOf(flag))
        }
    }
}

/**
 * The Pokémon met once whose flags are known, by game. The scripts: pokeemerald's and pokefirered's hall_of_fame.inc
 * (ResetDefeatedEventLegendaries / ResetLegendaries), pokeheartgold's scr_seq_T10R0701 (the Hall of Fame's room).
 */
enum class OneTime(
    /** The species as Gen 3 numbers it; [other]: the second one it may be. */
    internal val gen3: Int, private val national: Int, internal val other: Int, private val flags: Map<String, Flags>,
) {
    MEWTWO(150, 150, 0, mapOf(FRLG to Flags(fought = 0x2BC, again = true), JOHTO to Flags(0x16B, 0x305))),
    MEW(151, 151, 0, mapOf(EMERALD to Flags(0x1CA, 0x1C7))),
    ARTICUNO(144, 144, 0, mapOf(FRLG to Flags(fought = 0x2BE, again = true), JOHTO to Flags(0x16C, 0x306))),
    ZAPDOS(145, 145, 0, mapOf(FRLG to Flags(fought = 0x2BF, again = true),
        // Behind the last Kanto badge: hidden until then, which isn't being gone.
        JOHTO to Flags(0x14A, 0x297, needs = { it.flag(GEN4_BADGE_FLAG + 15) }))),
    MOLTRES(146, 146, 0, mapOf(FRLG to Flags(fought = 0x2BD, again = true), JOHTO to Flags(0x16D, 0x307))),
    LUGIA(249, 249, 0, mapOf(EMERALD to Flags(0x91, 0x1DD), FRLG to Flags(0x2F2, 0x2F5), JOHTO to Flags(0x117, 0x243))),
    HO_OH(250, 250, 0, mapOf(EMERALD to Flags(0x92, 0x1DC), FRLG to Flags(0x2F3, 0x2F6), JOHTO to Flags(0x116, 0x242))),
    // Met on the road first (FLAG_SNORLAX_MEET, VAR_SCENE_ROUTE_25 at 3); the place it's hidden in is only the second meeting's.
    SNORLAX(143, 143, 0, mapOf(JOHTO to Flags(0x173, 0x31B, needs = { it.flag(0xF9) }))),
    SUICUNE(245, 245, 0, mapOf(JOHTO to Flags(0x175, 0x30E, needs = { it.variable(0x4089) == 3 }))),
    SUDOWOODO(185, 185, 0, mapOf(EMERALD to Flags(fought = 0x1C6, again = true), JOHTO to Flags(0x169, 0x1C2))),
    RED_GYARADOS(130, 130, 0, mapOf(JOHTO to Flags(0x16A, 0x1E3))),
    REGIROCK(401, 377, 0, mapOf(EMERALD to Flags(fought = 0x1BB, again = true))),
    REGICE(402, 378, 0, mapOf(EMERALD to Flags(fought = 0x1BC, again = true))),
    REGISTEEL(403, 379, 0, mapOf(EMERALD to Flags(fought = 0x1BD, again = true))),
    KYOGRE(404, 382, 0, mapOf(EMERALD to Flags(fought = 0x1BE))),
    GROUDON(405, 383, 0, mapOf(EMERALD to Flags(fought = 0x1BF))),
    RAYQUAZA(406, 384, 0, mapOf(EMERALD to Flags(fought = 0x1C0, again = true))),
    // Southern Island has whichever of the two isn't roaming.
    LATI(407, 380, 408, mapOf(EMERALD to Flags(0x1C9, 0x1C8))),
    DEOXYS(410, 386, 0, mapOf(EMERALD to Flags(0x1AD, 0x1AC), FRLG to Flags(0x2E4, 0x2F7))),
    ;

    /**
     * [caught], and [gone]: the flag the Hall of Fame's script clears. Or [fought] alone, [again]: its map puts the Pokémon
     * there on every visit while that flag is clear, and nothing else reads it (Kyogre's and Groudon's do more). [needs]: when
     * [gone] means that.
     */
    internal class Flags(val caught: Int = -1, val gone: Int = -1, val fought: Int = -1, val again: Boolean = false, val needs: (SaveProgress) -> Boolean = { true })

    internal fun flags(layout: String): Flags? = flags[layout]
    internal fun returnFlags(layout: String): List<Int> = listOfNotNull(flags[layout]?.let { if (it.again) it.fought else it.gone }?.takeIf { it >= 0 })
    internal val nationalId: Int get() = national

    internal fun name(layout: String, game: SaveGameData): String {
        fun of(id: Int) = game.speciesName(id) ?: "?"
        return if (layout == JOHTO) of(national) else if (other == 0) of(gen3) else "${of(gen3)} / ${of(other)}"
    }
}

/** Where the GUIDE's lists put the first League, Gen 1's second (its rematch has a name of its own). */
internal val LEAGUE = setOf("POKéMON LEAGUE", "INDIGO PLATEAU")
/** Items whose flag somebody asks about: the man on Route 116 his glasses, the Trick House its Nugget. */
internal val ASKED_ABOUT = mapOf(GuideId.EMERALD to setOf(501, 596), GuideId.RUBY to setOf(601, 696))
internal val HG_PLACES: Map<Int, String> by lazy { placesById(hgHeaderPlaces, mapPlacesHeartGold) }
internal val PT_PLACES: Map<Int, String> by lazy { placesById(mapPlaceIdsPlatinum, mapPlacesPlatinum) }
private fun placesById(ids: Map<Int, Int>, names: Map<Int, String>) =
    ids.entries.mapNotNull { (header, place) -> names[header]?.let { place to it } }.toMap()
internal const val EMERALD = "emerald"
internal const val FRLG = "frlg"
internal const val JOHTO = "johto"

private fun u8(b: ByteArray, o: Int): Int = b[o].toInt() and 0xFF

/** One generation's way to read the page. [snap] is the editor's working copy, taken apart by [MonSaveEditor.snapshot]. */
private abstract class JourneyReader(protected val editor: MonSaveEditor) {
    protected val snap = editor.snapshot()
    protected val game: SaveGameData get() = editor.data.game

    /** Which of [OneTime]'s flags the save has; "" for none. */
    open val layoutKey: String get() = ""
    protected open val guide: GuideId? get() = null
    protected open fun progress(): SaveProgress? = null
    /** The League has been won. */
    protected open fun cleared(p: SaveProgress): Boolean = false
    protected open fun dayCares(): List<SaveJourney.DayCare>? = null
    protected open fun roaming(): List<SaveJourney.Roaming>? = null
    protected open fun fame(): List<SaveJourney.FameTeam>? = null
    /** Where flag 0 is: (the snapshot's part, the offset in it). */
    protected open val flagsAt: Pair<Int, Int>? get() = null

    /** The game whose items [pickups] lists: one whose every item flag was checked against its scripts. */
    protected open val itemsOf: GuideId? get() = null
    /** Whether [item] is one of those the list leaves out: a key item, an HM, or one this game's bag doesn't know. */
    protected open fun keyItem(item: Int): Boolean = true
    protected open fun placeName(guide: GuideId, section: Int): String? = null

    fun read() = SaveJourney(bosses(), once(), dayCares(), roaming(), fame(), pickups())

    fun pickups(): List<SaveJourney.Pickup>? {
        val g = itemsOf ?: return null
        val p = progress() ?: return null
        return retailAreaThings(g).flatMap { (sec, things) -> things.map { sec to it } }
            .filter { (_, t) -> (t.kind == AreaKind.ITEM || t.kind == AreaKind.HIDDEN) && t.flag > 0 && t.flag !in ASKED_ABOUT[g].orEmpty() && !keyItem(t.id) }
            .distinctBy { it.second.flag }   // a map with two versions lists its ball twice
            .mapNotNull { (sec, t) ->
                val name = game.itemName(t.id) ?: return@mapNotNull null
                SaveJourney.Pickup(t.flag, t.id, name, t.qty, placeName(g, sec) ?: "?", t.where, t.kind == AreaKind.HIDDEN, p.flag(t.flag))
            }.takeIf { it.isNotEmpty() }
    }

    private fun bosses(): List<SaveJourney.BossDone>? {
        val p = progress() ?: return null
        val list = gameGuide(guide ?: return null, randomized = false)?.bosses?.takeIf { it.isNotEmpty() } ?: return null
        // The League's own flags are cleared for the next run (FireRed's champion's too): won once means all of it was beaten.
        val won = cleared(p)
        fun done(i: Int, b: Boss) = b.isDone(p) || (won && b.where in LEAGUE) || list.drop(i + 1).any { it.where == b.where && it.isDone(p) }
        return list.mapIndexed { i, b -> SaveJourney.BossDone(b.title, b.where, done(i, b)) }
    }

    fun once(): List<SaveJourney.MetOnce>? {
        val p = progress() ?: return null
        return OneTime.entries.mapNotNull { id ->
            val f = id.flags(layoutKey) ?: return@mapNotNull null
            val state = when {
                f.fought >= 0 -> if (p.flag(f.fought)) SaveJourney.Met.FOUGHT else SaveJourney.Met.NOT_YET
                p.flag(f.caught) -> SaveJourney.Met.CAUGHT
                // HeartGold / SoulSilver hide them with the same flag before the story gets there: after the League only.
                p.flag(f.gone) && f.needs(p) && (layoutKey != JOHTO || cleared(p)) -> SaveJourney.Met.GONE
                else -> SaveJourney.Met.NOT_YET
            }
            val back = when (state) {
                SaveJourney.Met.GONE -> cleared(p)
                SaveJourney.Met.FOUGHT -> f.again && !MissingDex.caught(editor, id.nationalId)
                else -> false
            }
            SaveJourney.MetOnce(id, id.name(layoutKey, game), state, back)
        }.takeIf { it.isNotEmpty() }
    }

    fun clearFlags(ids: List<Int>) {
        val (part, off) = flagsAt ?: throw SaveEditRefused(tr("The game wouldn't bring it back now"))
        val b = snap.parts[part]
        for (id in ids) b[off + id / 8] = (u8(b, off + id / 8) and (1 shl (id % 8)).inv()).toByte()
        editor.restore(snap)
    }

    /** One left with [level]'s experience and [steps] of it since. */
    protected fun left(mon: SaveMon, steps: Long): SaveJourney.DayCareMon? {
        if (mon.isEmpty || mon.isBadEgg || game.speciesName(mon.species) == null) return null
        return SaveJourney.DayCareMon(mon, mon.level, game.levelFor(mon.species, mon.exp + steps.coerceIn(0, 0xFFFFFF)))
    }

    /** The DS games' and Gen 3's struct Roamer, whose first fields differ: [ivs], personality, species, HP, level, status. */
    protected fun roamer(b: ByteArray, ivs: Int, active: Int): SaveJourney.Roaming? {
        val species = u16(b, ivs + 8)
        val level = u8(b, ivs + 12)
        if (u8(b, active) != 1 || level !in 1..100 || game.speciesName(species) == null) return null
        val personality = u32(b, ivs + 4)
        val packed = u32(b, ivs)
        val max = game.stats(species, level, IntArray(6) { ((packed shr (it * 5)) and 31).toInt() }, IntArray(6), (personality % 25).toInt())[0]
        val d = editor.data
        val shiny = (d.trainerId xor d.secretId xor (personality and 0xFFFF).toInt() xor (personality shr 16).toInt()) < 8
        val hp = u16(b, ivs + 10)
        return SaveJourney.Roaming(species, level, hp, max, shiny, hurt = u8(b, ivs + 13) != 0)
    }

    companion object {
        fun of(e: MonSaveEditor): JourneyReader? = when (e) {
            is Gen3SaveEditor -> if (e.file.format.retail) Gen3Journey(e) else null
            is Gen4SaveEditor -> if (e.file.layout == Gen4Layout.HEARTFELT || e.game.originRecord) null else Gen4Journey(e)
            is Gen5SaveEditor -> Gen5Journey(e)
            is Gen6SaveEditor -> Gen6Journey(e)
            is GbSaveEditor -> GbJourney(e)
            else -> null
        }
    }
}

/**
 * Ruby to LeafGreen (global.h's struct DayCare and struct Roamer; hall_of_fame.c). The Day Care and roamer checked on real
 * Sapphire, Ruby and LeafGreen saves. A step in the Day Care is a point of experience.
 */
private class Gen3Journey(private val e: Gen3SaveEditor) : JourneyReader(e) {
    private val f = e.file.format
    private val sb1 = snap.parts[1]
    private val emerald = f == Gen3SaveFormat.EMERALD
    private val frlg = f == Gen3SaveFormat.FIRERED_LEAFGREEN
    private val ownScripts = e.file.rules.family == RETAIL

    override val layoutKey get() = if (!ownScripts) "" else if (emerald) EMERALD else if (frlg) FRLG else ""
    override val guide get() = if (!ownScripts) null else if (emerald) GuideId.EMERALD else if (frlg) GuideId.FIRERED else GuideId.RUBY
    override val flagsAt get() = 1 to f.flagsOff
    override val itemsOf get() = guide
    override fun keyItem(item: Int) = e.file.rules.let { r -> r.isHm(item) || r.pocketOf(item).let { it == null || it == BagPocket.KEY } }
    override fun placeName(guide: GuideId, section: Int) = (if (frlg) mapSecData else mapSecDataEmerald)[section]?.name
    override fun progress() = SaveProgress(sb1.copyOfRange(f.flagsOff, f.flagsOff + FLAG_BYTES), sb1.copyOfRange(f.varsOff, f.varsOff + 0x200))
    /** FLAG_SYS_GAME_CLEAR. */
    override fun cleared(p: SaveProgress) = p.flag(if (emerald) 0x864 else if (frlg) 0x82C else 0x804)

    override fun dayCares(): List<SaveJourney.DayCare> {
        val at = if (emerald) 0x3030 else if (frlg) 0x2F80 else 0x2F9C
        val rs = !emerald && !frlg
        // Ruby / Sapphire: the two records, their letters, their steps; the later ones a record, its letter and its steps twice.
        fun mon(i: Int) = left(
            Gen3BoxMon.read(sb1, at + i * (if (rs) 0x50 else MON), e.file.rules), u32(sb1, if (rs) at + 0x110 + i * 4 else at + i * MON + 0x88),
        )
        val egg = if (emerald) u32(sb1, at + 0x118) != 0L else u16(sb1, at + 0x118) != 0
        val pair = SaveJourney.DayCare(if (frlg) tr("FOUR ISLAND") else null, listOfNotNull(mon(0), mon(1)), egg)
        if (!frlg) return listOf(pair)
        val single = left(Gen3BoxMon.read(sb1, ROUTE_5, e.file.rules), u32(sb1, ROUTE_5 + 0x88))
        return listOf(pair, SaveJourney.DayCare(tr("ROUTE 5"), listOfNotNull(single), false))
    }

    override fun roaming(): List<SaveJourney.Roaming> {
        val at = if (emerald) 0x31DC else if (frlg) 0x30D0 else 0x3144
        return listOfNotNull(roamer(sb1, at, at + 0x13))
    }

    /** Two sectors past the slots, each with its checksum where a slot's sector has its id. Some hacks keep other things there. */
    override fun fame(): List<SaveJourney.FameTeam> {
        val raw = e.file.raw
        val data = ByteArray(2 * SECTOR)
        for (i in 0..1) {
            val s = (28 + i) * 0x1000
            if (raw.size < s + 0x1000 || u32(raw, s + 0xFF8) != 0x08012025L) return emptyList()
            var sum = 0L
            for (o in 0 until SECTOR step 4) sum += u32(raw, s + o)
            if ((((sum shr 16) and 0xFFFF) + (sum and 0xFFFF)).toInt() and 0xFFFF != u16(raw, s + 0xFF4) || u16(raw, s + 0xFF6) != 0) return emptyList()
            raw.copyInto(data, i * SECTOR, s, s + SECTOR)
        }
        val teams = (0 until 50).map { t ->
            (0 until 6).mapNotNull { m ->
                val o = t * 120 + m * 20
                val packed = u16(data, o + 8)
                val species = packed and 0x1FF
                val name = game.speciesName(species)
                if (species == EGG) SaveJourney.FameMon(species, tr("EGG"), 0, shiny = false, egg = true) else if (name == null) null else {
                    val shiny = (u16(data, o) xor u16(data, o + 2) xor u16(data, o + 4) xor u16(data, o + 6)) < 8
                    SaveJourney.FameMon(species, Gen3Text.decode(data, o + 10, 10).ifBlank { name }, packed shr 9, shiny)
                }
            }
        }.filter { it.isNotEmpty() }
        // GAME_STAT_ENTERED_HOF: past fifty the oldest team is dropped, so the last one's number is the count.
        val stats = if (emerald) 0x159C else if (frlg) 0x1200 else 0x1540
        val key = if (f.encryptionKeyOff >= 0) u32(snap.parts[0], f.encryptionKeyOff) else 0L
        val won = (u32(sb1, stats + 10 * 4) xor key).toInt()
        val last = if (teams.size < 50) teams.size else won.takeIf { it in 50..999 } ?: 0
        return teams.mapIndexed { i, mons -> SaveJourney.FameTeam(if (last == 0) 0 else last - (teams.size - 1 - i), null, mons) }.reversed()
    }

    private companion object {
        const val FLAG_BYTES = 0x12C
        const val MON = 0x8C
        const val SECTOR = 0xF80
        /** SPECIES_EGG. */
        const val EGG = 412
        /** FireRed / LeafGreen's route5DayCareMon. */
        const val ROUTE_5 = 0x3C98
    }
}

/**
 * Diamond to SoulSilver. The sections' offsets are the games' own tables (SaveData's arrayHeaders / pageInfo, read from the
 * memory of all three running); the structs are pokeheartgold's and pokeplatinum's.
 */
private class Gen4Journey(private val e: Gen4SaveEditor) : JourneyReader(e) {
    private val l = e.file.layout
    private val general = snap.parts[0]
    private val johto = l == Gen4Layout.HGSS
    private val platinum = l == Gen4Layout.PLATINUM
    private val vars = if (johto) 0xDE4 else if (platinum) 0xDAC else 0xD9C
    private val varCount = if (johto) 0x170 else 288

    override val layoutKey get() = if (johto && e.game.family == RETAIL) JOHTO else ""
    override val guide get() = if (e.game.family != RETAIL) null else if (johto) GuideId.HEARTGOLD else if (platinum) GuideId.PLATINUM else null
    override val flagsAt get() = 0 to vars + varCount * 2
    override val itemsOf get() = guide
    override fun keyItem(item: Int) = item in Gen4SaveEditor.HMS || e.game.fieldPocket(item).let { it == null || it == Gen4SaveEditor.FIELD_KEY_ITEMS }
    override fun placeName(guide: GuideId, section: Int) = (if (johto) HG_PLACES else PT_PLACES)[section]
    override fun progress(): SaveProgress? {
        if (!johto && !platinum) return null
        val flags = vars + varCount * 2
        val mask = l.badges.mask(general.copyOfRange(l.trainer, l.trainer + 0x20))
        return SaveProgress(
            general.copyOfRange(flags, flags + 2912 / 8), general.copyOfRange(vars, flags),
            flagBanks = listOf(SaveBank(GEN4_BADGE_FLAG, 0, 16) to byteArrayOf(mask.toByte(), (mask shr 8).toByte())),
        )
    }
    /** FLAG_GAME_CLEAR, the same number in both. */
    override fun cleared(p: SaveProgress) = p.flag(2404)

    override fun dayCares(): List<SaveJourney.DayCare> {
        val at = if (johto) 0x15FC else if (platinum) 0x1654 else 0x141C
        val mons = (0..1).mapNotNull { i -> left(Gen4BoxMon.read(general, at + i * MON, e.game), u32(general, at + i * MON + 0xE8)) }
        return listOf(SaveJourney.DayCare(null, mons, eggWaiting = u32(general, at + 2 * MON) != 0L))
    }

    override fun roaming(): List<SaveJourney.Roaming>? {
        // Diamond / Pearl's table is shorter and wasn't checked.
        val (at, n) = if (johto) 0x68B4 to 4 else if (platinum) 0x7FF4 to 6 else return null
        return (0 until n).mapNotNull { i -> (at + i * 0x14).let { roamer(general, it + 4, it + 0x12) } }
    }

    /** A sector of its own, twice in the file, with a footer: the magic, a save number, its size and a CRC over all that. */
    override fun fame(): List<SaveJourney.FameTeam> {
        val raw = e.file.raw
        val best = listOf(0, Gen4SaveFile.HALF).map { it + if (johto) 0x23000 else 0x20000 }.filter { o ->
            u32(raw, o + SIZE) in Gen4SaveFile.MAGICS && u32(raw, o + SIZE + 8) == SIZE.toLong() &&
                Gen4SaveFile.crc16(raw, o, SIZE + 0xE) == u16(raw, o + SIZE + 0xE)
        }.maxByOrNull { u32(raw, it + SIZE + 4) } ?: return emptyList()
        return dsFame(raw, best, 30, u32(raw, best + 30 * DS_TEAM), u32(raw, best + 30 * DS_TEAM + 4), game) { o, n -> gen4String(raw, o, n) }
    }

    private companion object {
        const val MON = 0xEC
        const val SIZE = 0x2AB0
    }
}

private const val DS_TEAM = 0x16C

/** The DS games' teams: six 0x3C-byte Pokémon and a date each, the next to write at [next] of [slots] after [total] wins. */
private fun dsFame(b: ByteArray, at: Int, slots: Int, next: Long, total: Long, game: SaveGameData, text: (Int, Int) -> String): List<SaveJourney.FameTeam> {
    if (next !in 0..slots.toLong() || total !in 1..99_999) return emptyList()
    return (0 until minOf(slots.toLong(), total).toInt()).mapNotNull { back ->
        val o = at + ((next.toInt() - 1 - back + 2 * slots) % slots) * DS_TEAM
        val mons = (0 until 6).mapNotNull { m ->
            val p = o + m * 0x3C
            val species = u16(b, p)
            val name = if (species == 0) null else game.speciesName(species)
            if (name == null) null else {
                val pid = u32(b, p + 4)
                val ot = u32(b, p + 8)
                val shiny = ((pid shr 16) xor (pid and 0xFFFF) xor (ot shr 16) xor (ot and 0xFFFF)) < 8
                SaveJourney.FameMon(species, text(p + 0xC, 11).ifBlank { name }, u8(b, p + 2), shiny)
            }
        }
        if (mons.isEmpty()) null
        else SaveJourney.FameTeam((total - back).toInt(), date(2000 + u16(b, o + 0x168), u8(b, o + 0x16A), u8(b, o + 0x16B)), mons)
    }
}

private fun date(y: Int, m: Int, d: Int): Triple<Int, Int, Int>? = Triple(y, m, d).takeIf { y in 2000..2255 && m in 1..12 && d in 1..31 }

/**
 * Black to White 2, found on four players' saves: the Day Care's two slots (in use, the record with its battle part, the
 * steps) and the Hall of Fame's own two copies past the save's. A slot taken from keeps its old record.
 */
private class Gen5Journey(private val e: Gen5SaveEditor) : JourneyReader(e) {
    private val d = snap.parts[0]
    private val first = e.file.layout == Gen5Layout.BW

    override val guide: GuideId? get() = when {
        e.game.family != RETAIL -> null
        !first -> GuideId.BLACK2
        // The trainer's version byte: 21 Black, 20 White (their eighth leaders differ).
        u8(d, Gen5Layout.TRAINER + 0x1F) == 20 -> GuideId.WHITE
        else -> GuideId.BLACK
    }
    override fun progress(): SaveProgress {
        val vars = if (first) 0x20100 else 0x1FF00
        val flags = vars + (if (first) 0x13E else 0x1AF) * 2
        return SaveProgress(
            d.copyOfRange(flags, flags + (if (first) 0xB60 else 0xBF8) / 8), d.copyOfRange(vars, flags),
            flagBanks = listOf(
                SaveBank(GEN4_BADGE_FLAG, 0, 8) to byteArrayOf(d[e.file.layout.money + 4]),
                SaveBank(GEN5_NATIONAL_DEX_FLAG, 0, 1) to byteArrayOf(if (e.nationalDex) 1 else 0),
            ),
        )
    }

    /** Black / White's ending, past the Elite Four, gives the National Pokédex; Black 2 / White 2's champion has a flag that stays. */
    override fun cleared(p: SaveProgress) = first && p.flag(GEN5_NATIONAL_DEX_FLAG)

    override fun dayCares(): List<SaveJourney.DayCare> {
        val at = if (first) 0x20E00 else 0x20D00
        val mons = (0..1).mapNotNull { i ->
            val o = at + i * 0xE4
            if (u32(d, o) != 1L) null else left(Gen5BoxMon.read(d, o + 4, e.game), u32(d, o + 0xE0))
        }
        return listOf(SaveJourney.DayCare(null, mons, eggWaiting = false))
    }

    override fun fame(): List<SaveJourney.FameTeam> {
        val raw = e.file.bytes
        val at = (if (first) listOf(0x7C800, 0x7E000) else listOf(0x74000, 0x75800)).firstOrNull { o ->
            raw.size >= o + END + 4 && u32(raw, o + 15 * DS_TEAM + 4) in 1..99_999 && Gen4SaveFile.crc16(raw, o, END) == u16(raw, o + END + 2)
        } ?: return emptyList()
        return dsFame(raw, at, 15, u32(raw, at + 15 * DS_TEAM), u32(raw, at + 15 * DS_TEAM + 4), game) { o, n -> Gen5BoxMon.gen5String(raw, o, n) }
    }

    private companion object {
        /** Fifteen teams, the next one's place and the count; then the footer: a number and the CRC. */
        const val END = 15 * DS_TEAM + 8
    }
}

/**
 * X to Alpha Sapphire, found on five saves: a Day Care's slots (in use, the steps, the record), Omega Ruby / Alpha Sapphire's
 * second one, and the Hall of Fame's sixteen teams: the first win for good, then the last fifteen. Sun and later: not checked.
 */
private class Gen6Journey(private val e: Gen6SaveEditor) : JourneyReader(e) {
    private val d = snap.parts[0]
    private val l = e.file.layout

    override fun dayCares(): List<SaveJourney.DayCare>? {
        fun at(o: Int, name: String?) = SaveJourney.DayCare(name, (0..1).mapNotNull { i ->
            val s = o + i * 0xF0
            if (u32(d, s) != 1L) null else left(Gen6BoxMon.read(d, s + 8, e.game), u32(d, s + 4))
        }, eggWaiting = false)
        return when (l) {
            Gen6Layout.XY -> listOf(at(0x1B200, null))
            Gen6Layout.ORAS -> listOf(at(0x1BC00, tr("ROUTE 117")), at(0x1BDF0, tr("BATTLE RESORT")))
            else -> null
        }
    }

    override fun fame(): List<SaveJourney.FameTeam>? {
        val at = when (l) { Gen6Layout.XY -> 0x19400; Gen6Layout.ORAS -> 0x19E00; else -> return null }
        val teams = (0 until 16).mapNotNull { t ->
            val o = at + t * TEAM
            // The win's number (from 0), the year, the month and the day; the top bit says it's there.
            val v = u32(d, o + 6 * MON)
            if (v shr 31 == 0L) return@mapNotNull null
            val mons = (0 until 6).mapNotNull { m ->
                val p = o + m * MON
                val species = u16(d, p)
                val name = if (species == 0) null else game.speciesName(species)
                val w = u32(d, p + 0x14)
                if (name == null) null
                else SaveJourney.FameMon(species, Gen6BoxMon.text(d, p + 0x18, 12).ifBlank { name }, ((w shr 7) and 0x7F).toInt(), (w shr 14) and 1L == 1L)
            }
            val n = (v and 0x3FFF).toInt()
            if (mons.isEmpty()) null
            else t to SaveJourney.FameTeam(if (t == 0) 1 else n, date(2000 + ((v shr 14) and 0xFF).toInt(), ((v shr 22) and 15).toInt(), ((v shr 26) and 31).toInt()), mons)
        }
        // The first win is kept twice until fifteen later ones push it out of the rest.
        val rest = teams.filter { it.first > 0 }.map { it.second }.sortedByDescending { it.number }
        return if (rest.any { it.number == 1 }) rest else rest + teams.filter { it.first == 0 }.map { it.second }
    }

    private companion object {
        const val MON = 0x48
        const val TEAM = 0x1B4
    }
}

/**
 * Red to Crystal. Gen 1's places are pokered's; Gen 2's were read from the carts' own code (the Day-Care couple's
 * `set 0, [hl]`, the beasts' release, the Hall of Fame PC's `ld bc, HOF_LENGTH`), since no save here has used any of them.
 * A Pokémon in these Day Cares gains its experience in its own record.
 */
private class GbJourney(private val e: GbSaveEditor) : JourneyReader(e) {
    private val d = snap.parts[0]
    private val l = e.file.layout
    private val gb = e.game
    private val gen1 = l.gen == 1
    private val crystal = l == GbLayout.CRYSTAL

    override val guide get() = when (l) {
        GbLayout.GEN1 -> if (gb.cart.yellow) GuideId.YELLOW else GuideId.RED
        GbLayout.CRYSTAL -> GuideId.CRYSTAL
        GbLayout.GOLD_SILVER -> GuideId.GOLD
    }
    override fun progress() = SaveProgress(
        d.copyOfRange(l.events, l.events + if (gen1) 320 else 256), ByteArray(0),
        flagBanks = listOf(SaveBank(if (gen1) G1_BADGE_FLAG else CR_BADGE_FLAG, 0, l.badgeBytes * 8) to d.copyOfRange(l.badges, l.badges + l.badgeBytes)),
    )

    /** wNumHoFTeams; Gen 2's list reads its own flag for it. */
    override fun cleared(p: SaveProgress) = gen1 && u8(d, 0x284E) > 0

    /** A nickname, the trainer's name and a box record at [o]. */
    private fun mon(o: Int): SaveJourney.DayCareMon? {
        val struct = ByteArray(l.partyMon)
        d.copyInto(struct, 0, o + 22, o + 22 + l.boxMon)
        val left = u8(struct, if (gen1) 3 else 31)
        if (gen1) struct[33] = struct[3]
        val m = GbBoxMon(gb, struct, d.copyOfRange(o + 11, o + 22), d.copyOfRange(o, o + 11), u8(struct, 0))
        if (m.isEmpty || m.isBadEgg || gb.speciesName(m.species) == null) return null
        return SaveJourney.DayCareMon(m, left, m.level)
    }

    override fun dayCares(): List<SaveJourney.DayCare> {
        if (gen1) return listOf(SaveJourney.DayCare(null, listOfNotNull(if (u8(d, 0x2CF4) == 1) mon(0x2CF5) else null), false))
        // wDayCareMan / wDayCareLady: bit 0 it has one, the man's bit 6 an Egg is waiting.
        val man = l.firstUnown + 1
        val mons = listOfNotNull(if (u8(d, man) and 1 != 0) mon(man + 1) else null, if (u8(d, man + 55) and 1 != 0) mon(man + 58) else null)
        return listOf(SaveJourney.DayCare(null, mons, eggWaiting = u8(d, man) and 0x40 != 0))
    }

    override fun roaming(): List<SaveJourney.Roaming>? {
        if (gen1) return null
        val at = if (crystal) 0x2B5D else 0x2B82
        // Two in Crystal; its third is never let out.
        return (0 until if (crystal) 2 else 3).mapNotNull { i ->
            val o = at + i * 7
            val species = u8(d, o)
            val level = u8(d, o + 1)
            // Its HP is made at the first meeting: 0 until then.
            if (species !in 243..245 || level !in 1..100) null else SaveJourney.Roaming(species, level, u8(d, o + 4), 0, shiny = false, hurt = false)
        }
    }

    override fun fame(): List<SaveJourney.FameTeam> {
        fun name(o: Int, n: Int) = gb.names.decode(d, o, n)
        if (gen1) {
            // sHallOfFame: up to fifty teams of six 16-byte entries, the oldest first; wNumHoFTeams counts on.
            val won = u8(d, 0x284E)
            val n = minOf(won, 50)
            return (0 until n).mapNotNull { t ->
                val mons = (0 until 6).mapNotNull { m ->
                    val o = 0x598 + t * 96 + m * 16
                    val species = GbGameData.dexOf(u8(d, o))
                    val level = u8(d, o + 1)
                    if (u8(d, o) == 0xFF || species == 0 || level !in 1..100) null
                    else SaveJourney.FameMon(species, name(o + 2, 11).ifBlank { gb.speciesName(species) ?: "?" }, level, false)
                }
                if (mons.isEmpty()) null else SaveJourney.FameTeam(won - n + t + 1, null, mons)
            }.reversed()
        }
        // Thirty teams, the newest first: the win's number, then six 16-byte entries.
        val at = if (crystal) 0x32C0 else 0x321A
        return (0 until 30).mapNotNull { t ->
            val o = at + t * 98
            val won = u8(d, o)
            val mons = if (won == 0 || won > 200) emptyList() else (0 until 6).map { o + 1 + it * 16 }.takeWhile { u8(d, it) in 1..251 }.mapNotNull { p ->
                val species = u8(d, p)
                val level = u8(d, p + 5)
                if (level !in 1..100) null else SaveJourney.FameMon(species, name(p + 6, 10).ifBlank { gb.speciesName(species) ?: "?" }, level, gbShiny(u8(d, p + 3), u8(d, p + 4)))
            }
            if (mons.isEmpty()) null else SaveJourney.FameTeam(won, null, mons)
        }
    }

    private fun gbShiny(dv0: Int, dv1: Int) = dv0 and 0x20 != 0 && dv0 and 0xF == 10 && dv1 == 0xAA
}
