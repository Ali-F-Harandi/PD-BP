package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.Gen4Text
import com.pokedaisy.app.companion.i18n.tr
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime

/**
 * Mystery Gift's Wonder Cards in a DS save: the cards it holds, and a card file of the player's own put among them.
 *
 * Adding one does what the game does when it receives a card, and refuses what the game would refuse; the gift itself is
 * still handed over by the game, by the delivery person, with its own checks. So the app never makes a Pokémon or an item
 * from a card. Nothing here comes with a card in it: they're only ever read from a file the player picks.
 */
sealed class CardGift {
    data class Mon(val species: Int, val egg: Boolean = false) : CardGift()
    data class Item(val item: Int) : CardGift()
    data class PoketchApp(val app: Int) : CardGift()
    data class WalkerCourse(val course: Int) : CardGift()

    /** The gift's name as the player's cart writes it. */
    fun label(game: SaveGameData): String = when (this) {
        is Mon -> (game.speciesName(species) ?: "?").let { if (egg) tr("{0} (Egg)", it) else it }
        is Item -> game.itemName(item) ?: "?"
        is PoketchApp -> tr("A Pokétch app")
        is WalkerCourse -> tr("A Pokéwalker course")
    }
}

/** A card file that this save's game can read. [title] is empty for a bare gift, which has no card to show. */
class GiftCard internal constructor(internal val bytes: ByteArray, val title: String, val gift: CardGift)

/** A card in the save (or a gift without one: [title] empty). [gift] is null for a kind that isn't read. */
class HeldGift(val title: String, val gift: CardGift?, /** The delivery person still has it for the player. */ val waiting: Boolean)

/** The save editors of the games whose cards can be added to. */
interface GiftCardEditor {
    /** The save's cards, or null when they aren't where this game keeps them (a hack that moved them). */
    val gifts: GiftAlbum?
}

abstract class GiftAlbum internal constructor() {
    abstract val held: List<HeldGift>
    /** How many cards the game keeps. */
    abstract val cardMax: Int
    /** Where the delivery person stands. */
    abstract val pickUp: String

    /** The card in [file], or [SaveEditRefused] with why it isn't one for this game. */
    abstract fun read(file: ByteArray): GiftCard

    /** Why the game wouldn't take [card] now, or null. */
    abstract fun refusal(card: GiftCard): String?

    protected abstract fun put(card: GiftCard, today: LocalDate)

    fun add(card: GiftCard, today: LocalDate = today()) {
        refusal(card)?.let { throw SaveEditRefused(it) }
        put(card, today)
    }

    internal companion object {
        fun today(): LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        fun refuse(why: String): Nothing = throw SaveEditRefused(why)
        fun notACard(): Nothing = refuse(tr("This isn't a Wonder Card file for a DS game"))
        fun otherGame(): Nothing = refuse(tr("This card is for another game"))
        fun damaged(): Nothing = refuse(tr("This card is damaged"))
        fun unknownKind(): Nothing = refuse(tr("This kind of gift can't be added"))
        fun had() = tr("This save already had this card")
        fun full() = tr("The game has no room for another card. Throw one away in its Mystery Gift menu first")
        const val CARD4 = 0x358
        const val GIFT4 = 0x104
        const val CARD5 = 0xCC
    }
}

/**
 * Diamond, Pearl, Platinum, HeartGold and SoulSilver (pret's mystery_gift.c in each decompilation, and their receiving code:
 * SaveReceivedGift, and the check before it). 2048 flags for the cards received, 8 gifts of 0x104 bytes waiting for the
 * delivery person, 3 cards of 0x358 (a gift, 0x50 bytes of title / games / number / switches, the text, the date).
 *
 * - A gift holds the place of the card it came with in two bits. Platinum and HG / SS count the cards from 0 and use 3 for
 *   none; Diamond / Pearl count from 1 and use 0.
 * - Diamond / Pearl mark a used place with a word of its own, right after the flags; the others go by the gift's kind.
 * - Platinum and HG / SS keep a CRC of the whole block after it. It's also how the block's place is checked before use.
 */
internal class Gen4GiftAlbum private constructor(
    private val g: ByteArray, private val l: Gen4Layout, private val game: Gen4GameData,
) : GiftAlbum() {
    private val base = l.gifts
    private val marked = l == Gen4Layout.DP
    private val giftsAt = base + if (marked) 0x100 + 4 * (GIFTS + CARDS) else 0x100
    private val cardsAt = giftsAt + GIFTS * GIFT4
    private val firstCard = if (marked) 1 else 0
    private val noCard = if (marked) 0 else 3

    override val cardMax: Int get() = CARDS
    override val pickUp: String get() = tr("The delivery person in a Poké Mart has the gift")

    private fun giftAt(i: Int) = giftsAt + i * GIFT4
    private fun cardAt(i: Int) = cardsAt + i * CARD4
    private fun mark(place: Int) = base + 0x100 + 4 * place
    /** CheckIsValidWcType. */
    private fun usedKind(kind: Int) = kind in 1 until if (l == Gen4Layout.HGSS) 16 else 14
    private fun giftUsed(i: Int) = if (marked) u32(g, mark(i)) != 0L else usedKind(u16(g, giftAt(i)))
    private fun cardUsed(i: Int) = if (marked) u32(g, mark(GIFTS + i)) != 0L else usedKind(u16(g, cardAt(i)))
    private fun flag(id: Int) = (g[base + id / 8].toInt() shr (id and 7)) and 1 == 1
    private fun setFlag(id: Int) { g[base + id / 8] = (g[base + id / 8].toInt() or (1 shl (id and 7))).toByte() }

    override val held: List<HeldGift> get() {
        val links = (0 until GIFTS).filter(::giftUsed).associateWith { u16(g, giftAt(it) + 2) and 3 }
        val cards = (0 until CARDS).filter(::cardUsed)
        return cards.map { c ->
            HeldGift(title(g, cardAt(c)), runCatching { gift(g, cardAt(c)) }.getOrNull(), waiting = links.containsValue(c + firstCard))
        } + links.filterValues { it - firstCard !in cards }.keys.map { i ->
            HeldGift("", runCatching { gift(g, giftAt(i)) }.getOrNull(), waiting = true)
        }
    }

    private fun title(b: ByteArray, at: Int) = Gen4Text.name(b, at + 0x104, 36).trim()

    /** What the gift at [at] hands over, checked against this cart. */
    private fun gift(b: ByteArray, at: Int): CardGift {
        fun event(item: Int) = if (l == Gen4Layout.HGSS) otherGame() else item(item)
        return when (u16(b, at)) {
            1, 2 -> {
                val mon = Gen4BoxMon.read(b, at + 8, game)
                if (mon.isEmpty || mon.isBadEgg) damaged()
                if (mon.species > game.lastSpecies || game.speciesName(mon.species) == null || mon.moves.any { it != 0 && game.moveName(it) == null } ||
                    !game.hasItem(mon.heldItem)) otherGame()
                CardGift.Mon(mon.species, egg = u16(b, at) == 2 || mon.isEgg)
            }
            3 -> item(u32(b, at + 4).toInt())
            7 -> CardGift.Mon(MANAPHY, egg = true)
            // Three events that start with an item, and Platinum's fourth. HG / SS have the kinds but not the places.
            8 -> event(MEMBER_CARD)
            9 -> event(OAKS_LETTER)
            10 -> event(AZURE_FLUTE)
            11 -> if (l != Gen4Layout.PLATINUM) otherGame() else CardGift.PoketchApp(u32(b, at + 4).toInt().also { if (it !in 0 until POKETCH_APPS) damaged() })
            12 -> if (l != Gen4Layout.PLATINUM) otherGame() else item(SECRET_KEY)
            14 -> if (l != Gen4Layout.HGSS) otherGame() else CardGift.WalkerCourse((b[at + 4].toInt() and 0xFF).also { if (it >= COURSES) damaged() })
            // Battle rules, decorations, a film's Pokémon, a photo: not checked against a real card, so not taken.
            else -> unknownKind()
        }
    }

    private fun item(id: Int): CardGift {
        if (id <= 0 || id >= game.itemCount || !game.hasItem(id) || game.itemName(id) == null) otherGame()
        return CardGift.Item(id)
    }

    override fun read(file: ByteArray): GiftCard {
        if (file.size == CARD5) otherGame()
        if (file.size != CARD4 && file.size != GIFT4) notACard()
        if (!usedKind(u16(file, 0))) if (u16(file, 0) in 1..15) otherGame() else notACard()
        val gift = gift(file, 0)
        if (file.size == GIFT4) {
            // A bare gift says nothing of the games it's for: only what every one of them hands out.
            if (u16(file, 0) !in setOf(1, 2, 3, 7)) unknownKind()
            return GiftCard(file.copyOf(), "", gift)
        }
        if (cardId(file) >= UNLOCKED) damaged()
        var games = u32(file, 0x14C)
        // The games' own exception: the cards numbered 100 to 152 also work in the later three.
        if (cardId(file) in 100..152) games = games or (1L shl 12) or (1L shl 7) or (1L shl 8)
        if (games != 0L && (games shr game.cartVersion) and 1L == 0L) otherGame()
        // The one item HG / SS keep apart from the rest: the delivery person never has it.
        if (l == Gen4Layout.HGSS && hasCard(file) && u16(file, 0) == 3 && gift == CardGift.Item(LOCK_CAPSULE)) unknownKind()
        return GiftCard(file.copyOf(), title(file, 0), gift)
    }

    private fun cardId(b: ByteArray) = u16(b, 0x150)
    private fun switch(b: ByteArray, bit: Int) = (b[0x152].toInt() shr bit) and 1 == 1
    private fun hasCard(b: ByteArray) = b.size == CARD4 && switch(b, 2)

    override fun refusal(card: GiftCard): String? {
        val b = card.bytes
        return when {
            g[l.dex + l.dexNational - 1].toInt() == 0 -> tr("Mystery Gift opens once you have the Pokédex")
            b.size == CARD4 && switch(b, 0) && flag(cardId(b)) -> had()
            hasCard(b) && (0 until CARDS).all(::cardUsed) -> full()
            (0 until GIFTS).all(::giftUsed) -> tr("Pick up the gifts that are waiting first")
            else -> null
        }
    }

    override fun put(card: GiftCard, today: LocalDate) {
        val b = card.bytes.copyOf()
        if (b.size == CARD4) setFlag(cardId(b))
        if (hasCard(b)) {
            b[0x350] = 0                                                                // passed on: never
            if (!switch(b, 4)) b[0x348] = 0                                             // a card that can't be passed on
            putU32(b, 0x354, today.toEpochDays() - DAYS_TO_2000)
            val place = (0 until CARDS).first { !cardUsed(it) }
            b.copyInto(g, cardAt(place))
            if (marked) putU32(g, mark(GIFTS + place), USED)
            if (switch(b, 3)) putGift(b, place + firstCard)
        } else putGift(b, noCard)
        // The main menu sets this once the option shows, as it does when an event's gift is there to receive.
        setFlag(UNLOCKED)
        if (!marked) putU16(g, base + l.giftsCrc, Gen4SaveFile.crc16(g, base, l.giftsCrc))
    }

    private fun putGift(b: ByteArray, link: Int) {
        val place = (0 until GIFTS).first { !giftUsed(it) }
        b.copyInto(g, giftAt(place), 0, GIFT4)
        putU16(g, giftAt(place) + 2, (u16(b, 2) and 3.inv()) or link)
        if (marked) putU32(g, mark(place), USED)
    }

    companion object {
        private const val GIFTS = 8
        private const val CARDS = 3
        private const val UNLOCKED = 0x7FF
        private const val USED = 0xEDB88320L
        /** The days from 1970 to 2000, which the DS counts from. */
        private const val DAYS_TO_2000 = 10957L
        private const val MANAPHY = 490
        private const val OAKS_LETTER = 452
        private const val MEMBER_CARD = 454
        private const val AZURE_FLUTE = 455
        private const val SECRET_KEY = 467
        private const val LOCK_CAPSULE = 533
        private const val POKETCH_APPS = 25
        private const val COURSES = 27

        /** [general]'s cards, or null when this isn't a retail layout or the block isn't what the game writes there. */
        fun of(general: ByteArray, l: Gen4Layout, game: Gen4GameData): Gen4GiftAlbum? {
            if (l.gifts < 0 || game.cartVersion == 0) return null
            val sound = if (l == Gen4Layout.DP) (0 until GIFTS + CARDS).all { u32(general, l.gifts + 0x100 + 4 * it).let { w -> w == 0L || w == USED } }
            else u16(general, l.gifts + l.giftsCrc) == Gen4SaveFile.crc16(general, l.gifts, l.giftsCrc)
            return if (sound) Gen4GiftAlbum(general, l, game) else null
        }
    }
}

/**
 * Black, White, Black 2 and White 2: a block of their own (2048 flags, then 12 cards of 0xCC bytes), encrypted with the
 * seed that ends it. Read from a player's Black that had received ten cards: each one's number is set in the flags (a
 * thrown away card's stays set), and bit 1 of its last byte is set once the gift is picked up.
 */
internal class Gen5GiftAlbum private constructor(private val work: ByteArray, private val game: Gen5GameData) : GiftAlbum() {
    override val cardMax: Int get() = CARDS
    override val pickUp: String get() = tr("The delivery person in a Pokémon Center has the gift")

    private fun plain(): ByteArray = Gen4BoxMon.crypt(work, BLOCK, SEED, u32(work, BLOCK + SEED))
    private fun cardAt(i: Int) = 0x100 + i * CARD5
    private fun used(p: ByteArray, i: Int) = (cardAt(i) until cardAt(i + 1)).any { p[it].toInt() != 0 }

    override val held: List<HeldGift> get() {
        val p = plain()
        return (0 until CARDS).filter { used(p, it) }.map { i ->
            val c = p.copyOfRange(cardAt(i), cardAt(i + 1))
            HeldGift(title(c), runCatching { gift(c) }.getOrNull(), waiting = c[SWITCHES].toInt() and PICKED_UP == 0)
        }
    }

    private fun title(c: ByteArray) = Gen5BoxMon.gen5String(c, 0x60, 37).trim()
    private fun cardId(c: ByteArray) = u16(c, 0xB0)

    private fun gift(c: ByteArray): CardGift = when (c[0xB3].toInt()) {
        1 -> {
            val species = u16(c, 0x1A)
            if (species == 0) damaged()
            if (game.speciesName(species) == null || (0 until 4).any { u16(c, 0x12 + it * 2).let { m -> m != 0 && game.moveName(m) == null } } ||
                !game.hasItem(u16(c, 0x10))) otherGame()
            // The forms only the sequels have.
            if (game.layout == Gen5Layout.BW && c[0x1C].toInt() != 0 && species in SEQUEL_FORMS) otherGame()
            CardGift.Mon(species, egg = c[0x5C].toInt() != 0)
        }
        2 -> {
            val item = u16(c, 0)
            val pocket = game.pocketOf(item)
            // The only key item handed out: Black / White's pass.
            if (item == 0 || pocket == null || pocket == KEY_ITEMS && !(item == LIBERTY_PASS && game.layout == Gen5Layout.BW)) otherGame()
            CardGift.Item(item)
        }
        else -> unknownKind()
    }

    override fun read(file: ByteArray): GiftCard {
        if (file.size == CARD4 || file.size == GIFT4) otherGame()
        if (file.size != CARD5 || file.all { it.toInt() == 0 }) notACard()
        if (file[0xB3].toInt() !in 1..3) notACard()
        val gift = gift(file)
        if (cardId(file) !in 1 until FLAGS) damaged()
        return GiftCard(file.copyOf(), title(file), gift)
    }

    override fun refusal(card: GiftCard): String? {
        val p = plain()
        val id = cardId(card.bytes)
        return when {
            (p[id / 8].toInt() shr (id and 7)) and 1 == 1 -> had()
            (0 until CARDS).all { used(p, it) } -> full()
            else -> null
        }
    }

    override fun put(card: GiftCard, today: LocalDate) {
        val p = plain()
        val c = card.bytes.copyOf()
        val id = cardId(c)
        p[id / 8] = (p[id / 8].toInt() or (1 shl (id and 7))).toByte()
        // A card copied out of a save says it was picked up there.
        c[SWITCHES] = (c[SWITCHES].toInt() and PICKED_UP.inv()).toByte()
        if (u16(c, 0xAE) == 0) {
            c[0xAC] = today.day.toByte()
            c[0xAD] = today.month.number.toByte()
            putU16(c, 0xAE, today.year)
        }
        c.copyInto(p, cardAt((0 until CARDS).first { !used(p, it) }))
        Gen4BoxMon.crypt(p, 0, SEED, u32(work, BLOCK + SEED)).copyInto(work, BLOCK)
    }

    companion object {
        const val BLOCK = Gen5Layout.GIFTS
        /** Where the seed is in the block: after everything it encrypts. */
        private const val SEED = 0xA90
        private const val CARDS = 12
        private const val FLAGS = 2048
        private const val SWITCHES = 0xB4
        private const val PICKED_UP = 2
        private const val KEY_ITEMS = 4
        private const val LIBERTY_PASS = 574
        private val SEQUEL_FORMS = setOf(641, 642, 645, 646, 647)

        /** [work]'s cards, or null when the block's CRC (as the file was read) doesn't hold. */
        fun of(work: ByteArray, sound: Boolean, game: Gen5GameData): Gen5GiftAlbum? = if (sound) Gen5GiftAlbum(work, game) else null
    }
}
