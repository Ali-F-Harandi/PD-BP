package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr
import kotlinx.datetime.LocalDate

/**
 * The save a stored Pokémon came from, and what the games' rules need to know of it once it isn't open any more ([facts],
 * as a cloud trade's offer carries). The vault keeps one per save, so what the player does there later counts too.
 */
data class VaultSource(
    /** That save ([VaultSide.home]): going back there is no trade. */
    val home: String,
    /** The game's name as the library shows it. */
    val title: String,
    /** The header game code: Deoxys' form follows the GBA cart ([PalPark.versionOf]). */
    val gameCode: String,
    /** The language of that game (LANGUAGE_*): Pal Park and Poké Transfer take one language. */
    val language: Int,
    val facts: CloudTradeSave.Facts,
    /** The ROM's CRC32 (8 hex digits), or "" when it isn't known. */
    val rom: String = "",
)

/** A stored Pokémon in words and numbers, to draw it and find it with no ROM at hand. The record is the truth, never this. */
data class VaultCard(
    val personality: Long,
    val otTid: Int,
    val otSid: Int,
    val otName: String,
    /** National Dex number, 0 when its game has none for it. */
    val national: Int,
    val form: Int,
    val speciesName: String,
    val nickname: String,
    val level: Int,
    val gender: Gen3Gender,
    val nature: Int,
    val shiny: Boolean,
    val egg: Boolean,
    val moves: List<String>,
    /** A Game Boy game's: no nature, no personality of its own ([gbMonKey] stands in, and changes as it evolves). */
    val gameBoy: Boolean = false,
) {
    /** The same Pokémon, whatever it did since and whichever generation it moved up to. */
    fun isSame(mon: SaveMon): Boolean = when {
        gameBoy || mon is GbBoxMon -> gameBoy && mon is GbBoxMon && mon.isSameAs(national, otTid, (personality and 0xFFFF).toInt())
        else -> !mon.isEmpty && mon.personality == personality && mon.otTid == otTid && mon.otSid == otSid
    }

    companion object {
        fun of(mon: SaveMon, level: Int = mon.level): VaultCard {
            val species = mon.game.speciesName(mon.species).orEmpty()
            return VaultCard(
                mon.personality, mon.otTid, mon.otSid, mon.otName, mon.game.nationalDex(mon.species) ?: 0,
                when (mon) { is Gen4BoxMon -> mon.form; is Gen5BoxMon -> mon.form; is Gen6BoxMon -> mon.form; else -> 0 },
                species, mon.nickname ?: species, level, mon.gender, mon.nature, mon.isShiny, mon.isEgg,
                mon.moves.filter { it != 0 }.map { mon.game.moveName(it) ?: "#$it" }, mon is GbBoxMon,
            )
        }
    }
}

/**
 * A Pokémon kept outside every game: the box record of the game it came from, byte for byte, and the save it's from. It
 * stays in its own generation's form until it lands in a newer game's save.
 */
class VaultMon(val record: ByteArray, val source: VaultSource, val card: VaultCard) {
    val from: CloudTradeSave.Facts get() = source.facts
    val generation: Int get() = from.generation
    /** A ROM hack's own: it goes back to the same hack only. */
    val isHack: Boolean get() = from.family.contains(':')
}

/** A save the vault takes from or gives to. */
class VaultSide(val save: CloudTradeSave, val gameCode: String, val title: String = save.label, val rom: String = "") {
    val editor: MonSaveEditor get() = save.editor
    val label: String get() = save.label
    /** The same playthrough: its game and its trainer's two IDs. The family too: a hack's save made from a retail one keeps
     * the game code and the trainer. */
    val home: String get() = "$gameCode/${save.facts.family}/${editor.data.trainerId}/${editor.data.secretId}"
    val source: VaultSource get() = VaultSource(home, title, gameCode, language, save.facts, rom)
    val language: Int get() = when (val e = editor) {
        is Gen4SaveEditor -> e.game.gameLanguage
        is Gen5SaveEditor -> e.game.gameLanguage
        is Gen6SaveEditor -> e.data.language
        else -> PalPark.languageOf(gameCode)
    }
    internal val trade: TradeSide get() = TradeSide(label, editor, gameCode)

    /** The same save as it was read, none of the changes. */
    fun fresh(): VaultSide = of(editor.fresh(), title, gameCode, rom)

    companion object {
        /** The Vault takes this save's Pokémon: every game's but Sun, Moon and the Ultra games', whose saves are never written. */
        fun takes(editor: MonSaveEditor): Boolean = (editor as? Gen6SaveEditor)?.writable != false

        /** [editor]'s save, of the game the library calls [title]; one [takes] says yes to. */
        fun of(editor: MonSaveEditor, title: String, gameCode: String, rom: String = ""): VaultSide = VaultSide(
            when (editor) {
                is Gen3SaveEditor -> CloudTradeSave.Gen3(editor, title, gameCode.endsWith("E"))
                is Gen4SaveEditor -> CloudTradeSave.Gen4(editor, title)
                is Gen5SaveEditor -> CloudTradeSave.Gen5(editor, title)
                is Gen6SaveEditor -> Gen6VaultSave(editor, title).also { require(editor.writable) }
                is GbSaveEditor -> GameBoyVaultSave(editor, title)
                else -> error("no such save")
            },
            // A Game Boy cart's header has no code of its own: the one the app gives it.
            (editor as? GbSaveEditor)?.game?.cart?.code ?: gameCode, title, rom,
        )
    }
}

/**
 * Putting Pokémon into the vault and taking them out, one at a time, by the games' own rules: a trade's between games of
 * one generation ([CloudTradeSave]), Pal Park's from a GBA game to a DS one ([PalPark]), Poké Transfer's on to Black / White
 * ([PokeTransfer]). The Game Boy games keep to themselves, with the Time Capsule between their two generations ([GbTrade]), and the
 * 3DS ones to theirs ([Gen6Trade]). Never to an older game else, and a ROM hack's only to the same hack. It's storage, not a trade: nothing
 * evolves on the way. Both directions check everything first and change nothing when refused ([SaveEditRefused]).
 */
object Vault {
    /** Why the Pokémon at [at] can't go in, or null. */
    fun depositBlocker(side: VaultSide, at: MonRef): String? {
        val mon = side.editor.monAt(at)?.takeIf { !it.isEmpty } ?: return tr("There's no Pokémon there")
        if (mon.isBadEgg) return if (mon is GbBoxMon) tr("A glitch Pokémon can't be traded") else tr("A Bad Egg can't be traded")
        if (mon is GbBoxMon && (side.editor as GbSaveEditor).isWalkingPikachu(mon)) return tr("Your own Pikachu stays with you")
        if (mon.game.isMail(mon.heldItem) || (mon.heldItem == ITEM_ENIGMA_BERRY && mon is Gen3BoxMon)) {
            return tr("Mail and Enigma Berries stay with their save: take it off in the game first")
        }
        return side.trade.rules.partyBlocker(side.trade, at)
    }

    /** Takes the Pokémon at [at] out of [side]'s save, the item it holds back into that game's bag first. */
    fun deposit(side: VaultSide, at: MonRef): VaultMon {
        depositBlocker(side, at)?.let { throw SaveEditRefused(it) }
        val editor = side.editor
        val keep = editor.snapshot()
        try {
            val mon = editor.monAt(at)!!
            val record = withoutItem(mon, editor)
            val stored = VaultMon(record, side.source, VaultCard.of(mon))
            when (editor) {
                is Gen3SaveEditor -> editor.takeOut(at)
                is Gen4SaveEditor -> editor.takeOut(at)
                is Gen5SaveEditor -> editor.takeOut(at)
                is Gen6SaveEditor -> editor.takeOut(at)
                is GbSaveEditor -> editor.takeOut(at)
            }
            return stored
        } catch (e: SaveEditRefused) {
            editor.restore(keep)
            throw e
        }
    }

    /** [mon]'s record holding nothing, its item in [editor]'s bag; a form its item gave it goes with the item. */
    private fun withoutItem(mon: SaveMon, editor: MonSaveEditor): ByteArray {
        val item = mon.heldItem
        val returned = item == 0 || when (editor) {
            is Gen3SaveEditor -> editor.returnToBag(item)
            is Gen4SaveEditor -> editor.returnToBag(item)
            is Gen5SaveEditor -> editor.returnToBag(item)
            is Gen6SaveEditor -> editor.returnToBag(item)
            is GbSaveEditor -> editor.returnToBag(item)
            else -> false
        }
        if (!returned) throw SaveEditRefused(tr("The bag has no room for it"))
        return when (mon) {
            is Gen3BoxMon -> if (item == 0) mon.encode() else mon.withChanges(heldItem = 0)
            is Gen4BoxMon -> if (item == 0) mon.encode() else plainForm(mon.species, mon.form, mon.withChanges(heldItem = 0), mon.game.abilities(mon.species).firstOrNull())
            is Gen5BoxMon -> if (item == 0) mon.encode()
                else plainForm(mon.species, mon.form, mon.withChanges(heldItem = 0), mon.game.abilities(mon.species).firstOrNull().takeIf { !mon.hiddenAbility })
            is Gen6BoxMon -> if (item == 0) mon.encode() else if (mon.form == 0 || mon.species !in ITEM_FORMS) mon.withChanges(heldItem = 0)
                else mon.withChanges(heldItem = 0, form = 0, ability = if (mon.species == GIRATINA) mon.game.abilities(GIRATINA).firstOrNull() else null)
            is GbBoxMon -> (if (item == 0) mon else mon.with(heldItem = 0)).encode()
            else -> error("no such record")
        }
    }

    /** Arceus' type, Giratina's Origin Forme (and its ability) and Genesect's drive come from the held item: without it, the
     * plain one, as the games settle it when the item is taken. */
    private fun plainForm(species: Int, form: Int, record: ByteArray, ability: Int?): ByteArray {
        if (form == 0 || species !in ITEM_FORMS) return record
        val (n, _) = Gen4BoxMon.decode(record, 0)!!
        n[FORM] = (n[FORM].toInt() and 7).toByte()
        if (species == GIRATINA && ability != null) n[ABILITY] = ability.toByte()
        return Gen4BoxMon.build(u32(record, 0), u16(record, 4), n)
    }

    /**
     * [mon]'s record as [to] would take it, or why it wouldn't. [gen4]: a Gen 4 cart's data, which the step to Gen 5 is made
     * with (the Pokémon's own game, or any retail one).
     */
    private fun arriving(mon: VaultMon, to: VaultSide, gen4: Gen4GameData?, today: LocalDate): ByteArray {
        fun no(why: String): Nothing = throw SaveEditRefused(why)
        val gen = to.save.facts.generation
        if (mon.source.home == to.home) return mon.record
        if (mon.generation <= 2 && gen <= 2) {
            to.save.incomingBlocker(mon.record, mon.from, mon.source.title)?.let { no(it) }
            val game = (to.editor as GbSaveEditor).game
            return GbTrade.received(GbBoxMon.read(mon.record, game), game).encode()
        }
        if (mon.generation <= 2) no(tr("A Game Boy Pokémon only goes to another Game Boy game"))
        if (mon.generation == gen) {
            to.save.incomingBlocker(mon.record, mon.from, mon.source.title)?.let { no(it) }
            if (mon.isHack && renumbered(mon, to)) no(tr("This version of {0} numbers its Pokémon another way", to.title))
            return (to.editor as? Gen6SaveEditor)?.let { it.received(Gen6BoxMon.read(mon.record, 0, it.game)) } ?: mon.record
        }
        if (mon.generation > gen) no(tr("A Pokémon can't go back to an older game"))
        if (gen == 6) no(tr("Only a 3DS game's Pokémon can go to {0}", to.title))
        if (mon.isHack || to.save.facts.family.contains(':')) no(tr("{0} and {1} can't link", to.label, mon.source.title))
        var record = mon.record
        val target = to.editor
        if (mon.generation == 3) {
            val m = Gen3BoxMon.read(record, 0)
            PalPark.blocker(m)?.let { no(it) }
            val cart = (target as? Gen4SaveEditor)?.game ?: gen4 ?: no(tr("It goes through a Gen 4 game first: add one to your library"))
            if (target is Gen4SaveEditor && !target.nationalDex) no(tr("{0} needs its National Pokédex for Pal Park", to.label))
            if (mon.source.language != cart.gameLanguage) no(tr("Pal Park only takes a GBA game in {0}'s language", to.label))
            record = PalPark.convert(m, PalPark.versionOf(mon.source.gameCode), cart, today)
            if (target is Gen4SaveEditor) return record
        }
        val cart = gen4 ?: no(tr("It goes through a Gen 4 game first: add one to your library"))
        val m = Gen4BoxMon.read(record, 0, cart)
        PokeTransfer.blocker(m, mon.from.family == "HGSS")?.let { no(it) }
        val g5 = target as Gen5SaveEditor
        if (!g5.data.nationalDex) no(tr("{0} needs its National Pokédex for Poké Transfer", to.label))
        if (mon.source.language != g5.game.gameLanguage) no(tr("Poké Transfer only takes a game in {0}'s language", to.label))
        return PokeTransfer.convert(m, cart, today)
    }

    /** Why [mon] can't go to [to], or null. */
    fun withdrawBlocker(mon: VaultMon, to: VaultSide, gen4: Gen4GameData?, today: LocalDate): String? = try {
        val record = arriving(mon, to, gen4, today)
        if (mon.source.home != to.home && to.save.holds(record)) tr("This save already has that Pokémon") else null
    } catch (e: SaveEditRefused) {
        e.message
    }

    /** Puts [mon] into [to]'s PC at the empty slot [at] (the first one free when null), its Pokédex told. Returns the slot. */
    fun withdraw(mon: VaultMon, to: VaultSide, at: BoxSlot?, gen4: Gen4GameData?, today: LocalDate): BoxSlot {
        val record = arriving(mon, to, gen4, today)
        val home = mon.source.home == to.home
        // Going home is never refused: a save with two copies of one Pokémon would keep the stored one out for good.
        if (!home && to.save.holds(record)) throw SaveEditRefused(tr("This save already has that Pokémon"))
        val taken = to.save.pc.map { it.first }.toSet()
        val picked = at ?: (0 until to.editor.data.boxCount).firstNotNullOfOrNull { b ->
            to.editor.data.boxMons(b).indices.firstOrNull { BoxSlot(b, it) !in taken }?.let { BoxSlot(b, it) }
        } ?: throw SaveEditRefused(tr("The PC is full"))
        if (picked in taken) throw SaveEditRefused(tr("That slot isn't empty"))
        // A Game Boy box has no gaps: it goes after the last one there.
        val slot = (to.editor.landing(MonRef.Party(0), MonRef.Pc(picked)) as MonRef.Pc).at
        when (val e = to.editor) {
            is Gen3SaveEditor -> {
                val m = Gen3BoxMon.read(record, 0, e.file.rules)
                if (!home && !m.isEgg) e.markCaught(m.species, m.personality)
                e.putIncoming(MonRef.Pc(slot), record)
                if (!home) to.save.afterTrade(mon.from)
            }
            is Gen4SaveEditor -> {
                e.putIncoming(MonRef.Pc(slot), record)
                Gen4BoxMon.read(record, 0, e.game).let { if (!home && !it.isEgg) e.registerCaught(it) }
            }
            is Gen5SaveEditor -> {
                e.putIncoming(MonRef.Pc(slot), record)
                Gen5BoxMon.read(record, 0, e.game).let { if (!home && !it.isEgg) e.registerCaught(it) }
            }
            is Gen6SaveEditor -> {
                e.putIncoming(MonRef.Pc(slot), record)
                if (!home) e.registerCaught(Gen6BoxMon.read(record, 0, e.game))
            }
            is GbSaveEditor -> GbBoxMon.read(record, e.game).let {
                e.putIncoming(MonRef.Pc(slot), it)
                if (!home) e.registerCaught(it)
            }
        }
        return slot
    }

    /** [mon]'s species and whether it's an egg, as [game]'s save numbers them: for its icon from that game's ROM. Null when
     * [game] can't read the record (another generation's, or another game's own). */
    fun speciesIn(mon: VaultMon, game: VaultSide): Pair<Int, Boolean>? {
        if (mon.generation != game.save.facts.generation) return null
        if ((mon.isHack || game.save.facts.family.contains(':')) && mon.from.family != game.save.facts.family) return null
        val m: SaveMon = when (val e = game.editor) {
            is Gen3SaveEditor -> Gen3BoxMon.read(mon.record, 0, e.file.rules)
            is Gen4SaveEditor -> Gen4BoxMon.read(mon.record, 0, e.game)
            is Gen5SaveEditor -> Gen5BoxMon.read(mon.record, 0, e.game)
            is Gen6SaveEditor -> Gen6BoxMon.read(mon.record, 0, e.game)
            is GbSaveEditor -> GbBoxMon.read(mon.record, e.game)
            else -> return null
        }
        return if (m.isEmpty || m.isBadEgg) null else m.species to m.isEgg
    }

    /** [to] is another version of [mon]'s ROM hack, one that would read it as another species. By number, not name: the same
     * hack in another language is no other game. */
    private fun renumbered(mon: VaultMon, to: VaultSide): Boolean {
        val species = speciesIn(mon, to)?.first ?: return true
        val game = to.editor.data.game
        val national = game.nationalDex(species) ?: 0
        return if (mon.card.national != 0 && national != 0) national != mon.card.national
            // One of its own creatures on either side: only the name is left to go by.
            else mon.card.national != national || (mon.source.language == to.language && !game.speciesName(species).orEmpty().equals(mon.card.speciesName, ignoreCase = true))
    }

    /** Whether [side]'s save has the Pokémon [card] is, as it is now or moved up a generation: what went out is still there. */
    fun isIn(card: VaultCard, side: VaultSide): Boolean {
        val d = side.editor.data
        return d.partyMons.any { card.isSame(it.mon) } || (0 until d.boxCount).any { b -> d.boxMons(b).any(card::isSame) }
    }

    private const val GIRATINA = 487
    private val ITEM_FORMS = setOf(493, GIRATINA, 649)   // Arceus, Giratina, Genesect
    // Into a Gen 4 / 5 record's decrypted blocks: block A's ability, block B's form byte.
    private const val ABILITY = 0x0D
    private const val FORM = 32 + 0x18
}
