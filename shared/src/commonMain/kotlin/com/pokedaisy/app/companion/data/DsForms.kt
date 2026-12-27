package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * The forms of a DS game that numbers its Pokemon as retail does (Diamond to White 2 and the hacks on them, but for those with
 * forms among their own species: [BoundlessBlack2], [HgReloaded], [HeartfeltGold], [OriginHeartGold]): Deoxys's, Wormadam's,
 * Giratina's, Shaymin's and Rotom's, and in Gen 5 Castform's, Darmanitan's, Kyurem's and the rest. The game keeps the species
 * and a form number (block B +0x18's top five bits; a battler its own) and reads a personal record of its own for the
 * form, past the species'. The app shows a form under an id of its own, so its picture, types, stats and moves are the form's
 * and everything that goes by Dex number asks [speciesOf].
 *
 * The id is worked out, not the record's number: Black's first form record is 650, which is the egg's picture there. Forms that
 * only look different (Unown's letters, Burmy's cloaks, the seasons) have no record and show as their species.
 */
object DsForms {
    private const val SHIFT = 11
    /** Every species id of every game is under this; a form's is the form number above it, the species below. */
    const val FIRST = 1 shl SHIFT

    fun idOf(species: Int, form: Int): Int = (form shl SHIFT) or species
    fun isForm(id: Int): Boolean = id >= FIRST

    /** A form id's species; any other id itself. */
    fun speciesOf(id: Int): Int = if (isForm(id)) id and (FIRST - 1) else id

    /**
     * One form: [record] its number in the personal, level-up and evolution archives, [personal] that record; its party icon
     * [icon] (as the games number them, after the archive's palettes) in [palette]; [front] and [frontPalette] the members of
     * its front picture and its colours (Gen 4's in the archive of the other forms' pictures).
     */
    class Form(
        val species: Int, val form: Int, val record: Int, val personal: ByteArray,
        val icon: Int, val palette: Int, val front: Int, val frontPalette: Int,
    ) {
        val id: Int get() = idOf(species, form)
    }

    /** A cart's forms ([NdsArt.readForms]); [gen5]: its type ids are Gen 5's. */
    class Data(val forms: List<Form>, gen5: Boolean) {
        private val byId = forms.associateBy { it.id }
        val types: Map<Int, SpeciesTypes> = byId.mapValues { (_, f) ->
            fun type(o: Int) = (f.personal[o].toInt() and 0xFF).let { if (gen5) gen5Type(it) else it }
            SpeciesTypes(type(6), type(7))
        }
        /** [species]' form [form] as the app's id; [species] itself for the first form or one with no record. */
        fun formSpecies(species: Int, form: Int): Int = if (form == 0) species else idOf(species, form).takeIf { it in byId } ?: species
        /** Form id [id], or null: a species' own id, or a form with no record. */
        fun form(id: Int): Form? = byId[id]
        /** Form id [id]'s personal record, or null. */
        fun personal(id: Int): ByteArray? = byId[id]?.personal
        /** [names] with each form under its species' name. */
        fun named(names: Map<Int, String>): Map<Int, String> = names + forms.mapNotNull { f -> names[f.species]?.let { f.id to it } }
    }

    /** The running cart's; null until read, or for a game this doesn't cover. */
    @Volatile var data: Data? = null

    fun formSpecies(species: Int, form: Int): Int = if (form == 0) species else data?.formSpecies(species, form) ?: species

    /**
     * Gen 4's forms, fixed in its code (pret/pokeplatinum's Pokemon_GetFormNarcIndex, PokeIconSpriteIndex and
     * BuildPokemonSpriteTemplate; pokeheartgold's the same but for [Gen4.heartGoldPalette]). For form f: the record
     * [record] + f, the icon [icon] + f (7 members on in the archive) in [palettes]' f - 1, the front picture [front] + 2 f in
     * the other forms' archive, its colours [palette] + [paletteStep] f.
     */
    class Gen4(
        val species: Int, val count: Int, val record: Int, val icon: Int, val palettes: IntArray, val front: Int,
        val palette: Int, val heartGoldPalette: Int, val paletteStep: Int = 2,
    )

    val GEN4 = listOf(
        Gen4(386, 3, 495, 495, intArrayOf(0, 0, 0), front = 1, palette = 154, heartGoldPalette = 158, paletteStep = 0),
        Gen4(413, 2, 498, 528, intArrayOf(1, 0), front = 79, palette = 172, heartGoldPalette = 176),
        Gen4(487, 1, 500, 532, intArrayOf(0), front = 151, palette = 244, heartGoldPalette = 248),
        Gen4(492, 1, 501, 533, intArrayOf(1), front = 135, palette = 228, heartGoldPalette = 232),
        Gen4(479, 5, 502, 534, IntArray(5), front = 139, palette = 232, heartGoldPalette = 236),
    )
}
