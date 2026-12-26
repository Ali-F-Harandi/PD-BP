package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.Path

/**
 * Pokémon HG Reloaded (v0.9.6.4): an hg-engine build over the US HeartGold, its header the retail cart's (IPKE rev 0), a
 * sibling of Heartfelt Gold ([HeartfeltGold]). The same RAM, the same save layout section by section (the SaveData's own
 * table, +0x2F014, entry for entry: a Heartfelt Gold save loads in it), the same species numbering to the National Dex's
 * last (1075), so it runs on [GEN4_HEARTFELT_GOLD]'s reader ([GEN4_HG_RELOADED]). What it keeps its own way:
 *
 * - its forms: species ids 1076..[LAST_SPECIES], told by a table of (base species, form, its id) triples in `/a/0/2/8`
 *   member [FORM_TABLE_MEMBER]; the cart's name bank only has dashes for them, so they go by their base species' name;
 * - abilities a byte each in the personal record (+0x16, +0x17: none past 255, so the newest species have none there),
 *   the TM / HM bits in retail's place (+0x1C, HeartGold's machines), level-up moves a file a species;
 * - its type chart in overlay [TYPE_CHART_OVERLAY] (HeartGold's triples with Fairy's rows; overlay 12 still holds the old
 *   one, which nothing reads) and its party icons' palettes in overlay [ICON_PALETTE_OVERLAY], where GetMonIconPalette's
 *   pointer ([ICON_PALETTE_POINTER]) leads: both are looked up in the cart, never by a fixed place in the file;
 * - 264 items past HeartGold's, their icons two by two in `/a/0/1/8` ([addedItemIcon]).
 *
 * It's told apart by a mark of its own in the ARM9, "HGRL" and a 1 ([SIG_OFFSET]). Its ARM9 is as long as Heartfelt
 * Gold's, so a check by that size alone must look for this one first.
 */
object HgReloaded {
    const val CODE = "IPKE"
    const val REV = 0
    const val V0_9_6_4_SHA1 = "f076e706a99c84691b5f1086fe4813197ea20460"
    val SHA1S = listOf(V0_9_6_4_SHA1)

    /** "HGRL" in the cart (the ARM9's 0xC88: it isn't compressed and starts at 0x4000), then the u32 1. */
    const val SIG_OFFSET = 0x4C88L
    const val SIG = 0x4C524748L

    /** The personal records' last (1364 of them). */
    const val LAST_SPECIES = 1363
    const val FIRST_FORM = HeartfeltGold.LAST_NATIONAL_SPECIES + 1
    const val FORM_TABLE_MEMBER = 11
    const val TYPE_CHART_OVERLAY = 130
    const val ICON_PALETTE_OVERLAY = 129
    /** The ARM9 word GetMonIconPalette loads (RAM 0x02074408). */
    const val ICON_PALETTE_POINTER = 0x4000L + 0x74408

    /** HeartGold's last item with an icon in its index table, and the items this build added after it. */
    const val LAST_RETAIL_ITEM = 536
    const val LAST_ITEM = 800

    /** Item [id]'s icon and palette members in `/a/0/1/8` for an item past HeartGold's, or null. The last (EXP. ALL) wears
     * item 216's. */
    fun addedItemIcon(id: Int): Pair<Int, Int>? =
        if (id in LAST_RETAIL_ITEM + 1 until LAST_ITEM) id * 2 - 267 to id * 2 - 266 else null

    fun speciesOf(national: Int): Int = HeartfeltGold.speciesOf(national)

    /** A form id's species; any other id itself. */
    fun baseSpecies(species: Int): Int = if (species >= FIRST_FORM) data?.base(species)?.takeIf { it > 0 } ?: species else species

    /** [species]' National Dex number: a form's is its base species', 0 for an egg. */
    fun nationalOf(species: Int): Int = HeartfeltGold.nationalOf(baseSpecies(species))

    /** Whether [read] (cart offset, length) is this hack's cart. */
    fun matches(read: (Long, Int) -> ByteArray?): Boolean {
        val h = read(0, 0x60)?.takeIf { it.size == 0x60 } ?: return false
        if (asciiString(h, 0x0C, 4) != CODE || (h[0x1E].toInt() and 0xFF) != REV) return false
        val mark = read(SIG_OFFSET, 8)?.takeIf { it.size == 8 } ?: return false
        return u32le(mark, 0) == SIG && u32le(mark, 4) == 1L
    }

    /** [matches] on a plain ROM file. */
    fun matches(rom: Path): Boolean = runCatching { withRomFile(rom) { matches(it.cartReader()) } }.getOrDefault(false)

    /** Its tables from the player's cart ([NdsArt.readHgReloaded]): the hg-engine ones Heartfelt Gold has too, and the forms. */
    class Data(
        val tables: HeartfeltGold.Data,
        /** species shl 8 or form -> the form's own species id. */
        private val forms: Map<Int, Int>,
    ) {
        private val bases = forms.entries.associate { (k, id) -> id to (k shr 8) }
        fun formSpecies(species: Int, form: Int): Int = if (form == 0) species else forms[(species shl 8) or form] ?: species
        /** A form id's base species (0: not a form). */
        fun base(form: Int): Int = bases[form] ?: 0
    }

    @Volatile var data: Data? = null

    val typeNames: Map<Int, String> get() = HeartfeltGold.typeNames
}
