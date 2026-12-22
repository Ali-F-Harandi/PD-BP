package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.Gen3Gender
import com.pokedaisy.app.companion.data.save.Gen4BoxMon
import com.pokedaisy.app.companion.data.save.Gen4GameData
import com.pokedaisy.app.companion.data.save.Gen4SaveData
import com.pokedaisy.app.companion.data.save.Gen5BoxMon
import com.pokedaisy.app.companion.data.save.Gen5GameData
import com.pokedaisy.app.companion.data.save.Gen5SaveData
import com.pokedaisy.app.companion.data.save.MonSave
import com.pokedaisy.app.companion.data.save.SaveMon
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * The BOXES tab on a DS game: the PC's boxes read from the save the game keeps in memory, decoded by the SAVE EDITOR's
 * own records ([Gen4SaveData], [Gen5SaveData]) with the cart's tables ([NdsArt.prefetch] reads them once a game:
 * [gen4] / [gen5]; null = not read, no tab).
 *
 * Where they are (headless, 2026-12-04: each game booted with a player's save and its file's PC block looked up in a
 * dump of main RAM): a Gen 4 game's PC block sits in the SaveData's body where the save file's half has it
 * ([com.pokedaisy.app.companion.data.save.Gen4Layout.pcOff]: Platinum right after the general block, HeartGold /
 * SoulSilver at 0xF700); Black / White and their sequels' live save image is the file's own layout (the box names at
 * its start, the boxes from +0x400).
 *
 * A box record keeps no level or stats: the level comes from its EXP (the editor's rule) and the stats are worked out
 * from the cart's base stats, as the game does when the Pokémon is withdrawn. The read is ~100 KB, so it's taken every
 * fifth sample and decoded again only when its bytes changed.
 */
object DsBoxes {
    @Volatile var gen4: Gen4GameData? = null
    @Volatile var gen5: Gen5GameData? = null

    private val lock = SynchronizedObject()
    private var tick = 0
    private var lastSum = 0
    private var lastFor: Any? = null
    private var last: PcBoxes? = null

    /** Another game: nothing kept. */
    fun reset() = synchronized(lock) { gen4 = null; gen5 = null; tick = 0; lastFor = null; last = null }

    /** A Gen 4 game's boxes, [body] the SaveData's body ([Gen4Config.bodyOff] past its pointer). */
    fun gen4Boxes(r: MemoryReader, body: Long): PcBoxes? {
        val game = gen4 ?: return null
        val l = game.layout
        return boxes(game, { r.readCoreMemory(body + l.pcOff, l.pcSize) }) { Gen4SaveData(game, ByteArray(0), it, l) }
    }

    /** A Gen 5 game's boxes, [image] its live save image. */
    fun gen5Boxes(r: MemoryReader, image: Long): PcBoxes? {
        val game = gen5 ?: return null
        return boxes(game, { r.readCoreMemory(image, GEN5_BOX_BYTES) }) { Gen5SaveData(game, it.copyOf(game.layout.size)) }
    }

    /** The box names' block and the 24 boxes after it (0x1000 each from +0x400). */
    private const val GEN5_BOX_BYTES = 0x400 + 24 * 0x1000

    private fun boxes(game: Any, read: () -> ByteArray, save: (ByteArray) -> MonSave): PcBoxes? = synchronized(lock) {
        if (lastFor === game && last != null && tick++ % 5 != 0) return last
        val raw = runCatching(read).getOrNull() ?: return last.takeIf { lastFor === game }
        val sum = raw.contentHashCode()
        if (lastFor === game && last != null && sum == lastSum) return last
        val built = runCatching { build(save(raw)) }.onFailure { Logs.w("DS boxes failed", it) }.getOrNull()
        lastFor = game
        lastSum = sum
        last = built
        built
    }

    internal fun build(save: MonSave): PcBoxes? {
        val names = (0 until save.boxCount).map { save.boxName(it) }
        // Before a save is loaded the block is blank (the games name every box): no tab rather than boxes of nothing.
        if (names.all { it.isBlank() }) return null
        val records = names.indices.map { save.boxMons(it) }
        // Not a PC at all (a cart whose block sits elsewhere): records whose checksums don't hold. A real save has at
        // most a stray one; no tab rather than boxes of names and nothing readable.
        if (records.sumOf { box -> box.count { it.isBadEgg } } > MAX_BAD_RECORDS) return null
        val boxes = names.mapIndexed { box, name -> PcBox(name.ifBlank { "BOX ${box + 1}" }, PLAIN_WALLPAPER, records[box].map(::mon)) }
        return PcBoxes(save.currentBox, boxes)
    }

    private const val MAX_BAD_RECORDS = 6

    /** The BOXES tab's plain wallpaper (the DS games' own aren't drawn). */
    private const val PLAIN_WALLPAPER = 15

    private fun mon(m: SaveMon): Mon? {
        if (m.isEmpty || m.isBadEgg || m.species <= 0) return null
        val level = m.level.coerceIn(1, 100)
        val ivs = m.ivs.toList()
        val evs = m.evs.toList()
        // A form with an id of its own (HG Reloaded, Boundless Black 2): its picture, types and base stats are that id's.
        val species = when (m) {
            is Gen4BoxMon -> m.game.formSpecies?.invoke(m.species, m.form)
            is Gen5BoxMon -> (m.game as? Gen5GameData)?.formSpecies?.invoke(m.species, m.form)
            else -> null
        } ?: m.species
        val base = m.game.baseStats(species)
        val stats = if (base.size >= 6 && base.any { it > 0 }) gen3Stats(species, base, ivs, evs, m.nature, level) else null
        return Mon(
            species = species,
            level = level,
            hp = stats?.get(STAT_HP) ?: 0,
            maxHp = stats?.get(STAT_HP) ?: 0,
            status = 0,
            moves = m.moves.copyOf(4),
            pp = m.pp.copyOf(4),
            genderSymbol = when (m.gender) {
                Gen3Gender.MALE -> GENDER_SYMBOL_MALE
                Gen3Gender.FEMALE -> GENDER_SYMBOL_FEMALE
                Gen3Gender.GENDERLESS -> GENDER_SYMBOL_NONE
            },
            exp = m.exp,
            personality = m.personality,
            stats = if (m.isEgg || stats == null) null else MonStats(ivs, evs, m.nature.takeIf { it in 0..24 } ?: NO_NATURE, stats),
            isEgg = m.isEgg,
            heldItem = m.heldItem,
            nickname = m.nickname?.takeIf { it.isNotBlank() },
            shiny = m.isShiny && !m.isEgg,
        )
    }
}
