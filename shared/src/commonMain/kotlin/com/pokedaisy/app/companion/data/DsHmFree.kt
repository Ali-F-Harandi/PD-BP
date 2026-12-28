package com.pokedaisy.app.companion.data

/**
 * NO HMS NEEDED on the DS (melonDS: pk_nds_call.cpp's pk_nds_call_hm_free, stub/pk_nds_hm.c): the game's two party move
 * checks - the field move scripts' "which Pokémon knows this move" command and the field's own check (the A press on
 * water, a waterfall) - jump into a helper of ours that answers as they did, and with nobody knowing one of the HMs, the
 * first Pokémon that isn't an egg. One that knows the move still goes first; the badges stay. Platinum / HeartGold /
 * SoulSilver from pret's xMAPs; Black / White / Black 2 / White 2 found on the carts' own code (Ghidra).
 *
 * Checked headless on each cart: the field check and (Gen 4) the script command answering slot 0 for the HMs with nobody
 * knowing them and the game's own answer for other moves, back as it was when off; Black 2 surfing from the field with
 * nobody knowing Surf. Also the hacks on a retail header whose own file proves this code is the retail cart's
 * ([DsRetailCode]: Renegade Platinum, Sacred Gold / Storm Silver, the Redux pair, Heartfelt Gold; Origin HeartGold has
 * its own engine); DSperate: N/A.
 *
 * The other Gen 4 carts ([GEN4_BUILDS], 2026-12-02; scripts/gen_ds_hm_ports.py): every build of Platinum, HeartGold and
 * SoulSilver has the same two checks, byte for byte but for their calls, and what they call is what the helper calls.
 * The script finds both in each cart's ARM9 (one place each), reads the seven routines from their calls and writes a
 * table for the builds that aren't where the US ones are (pk_nds_hm_ports_gen.h: Japanese HeartGold / SoulSilver, the
 * two Korean carts, Spanish HeartGold, French / Spanish / Italian Platinum; the German, French, Italian and Europe rev 10 carts
 * and Spanish SoulSilver sit at the US addresses). The native side picks the table whose seven routines' first words
 * are in the game's memory, and hooks only where the check's own bytes are. Checked headless on each of those carts:
 * the hooks in at its two checks and out again, its own bytes back; and on Japanese and Spanish HeartGold with a US
 * save (they load it) the field check's answers with the hooks out, in and out, as on the US carts. French / Spanish
 * Platinum only with an empty party; the Korean carts start a new game on a US save. Gen 5's other languages aren't
 * done (their checks sit in overlays).
 */
object DsHmFree {
    /** Platinum / HeartGold / SoulSilver builds beside the US ones, each read by scripts/gen_ds_hm_ports.py from the cart
     * (it prints this list): the US carts' other revisions, Europe rev 10, German, French, Italian, Spanish, Japanese
     * and Korean. German Platinum isn't here: its cart wasn't at hand. */
    val GEN4_BUILDS = setOf(
        "CPUE" to 0, "CPUE" to 10, "CPUF" to 0, "CPUS" to 0, "CPUI" to 0,
        "IPKE" to 10, "IPKD" to 0, "IPKF" to 0, "IPKI" to 0, "IPKS" to 0, "IPKJ" to 0, "IPKK" to 0,
        "IPGE" to 10, "IPGD" to 0, "IPGF" to 0, "IPGI" to 0, "IPGS" to 0, "IPGJ" to 0, "IPGK" to 0,
    )

    /** The carts it was checked on: code to revision. */
    val CARTS = setOf("CPUE" to 1, "IPKE" to 0, "IPGE" to 0, "IRBO" to 0, "IRAO" to 0, "IREO" to 0, "IRDO" to 0) + GEN4_BUILDS

    fun proved(code: String, revision: Int?): Boolean = (code to revision) in CARTS

    /**
     * Black / White and their sequels have no badge check before a field move: knowing the move was the only gate, so with
     * nobody needing it the player could Surf from the start (Discord, 2026-12-05, Black 2). There a move is stood in for
     * only once the bag holds its HM: HM01 to HM06 (items 420 to 425, in pk_nds_call.cpp's GEN5_HMS order: CUT, FLY, SURF,
     * STRENGTH, WATERFALL, DIVE). Bit i of the mask = the i-th of those; Gen 4 keeps its badges, so every one ([ALL]).
     */
    const val ALL = -1
    private const val GEN5_HM01 = 420
    private const val GEN5_HM_COUNT = 6

    fun ownedMask(gen5: Boolean, itemIds: Iterable<Int>): Int {
        if (!gen5) return ALL
        var mask = 0
        for (id in itemIds) if (id in GEN5_HM01 until GEN5_HM01 + GEN5_HM_COUNT) mask = mask or (1 shl (id - GEN5_HM01))
        return mask
    }

    /** Whether [move] may be stood in for under [mask] ([ownedMask]): FLY from the companion asks too. */
    fun owns(mask: Int, move: Int): Boolean {
        val i = GEN5_MOVES.indexOf(move)
        return i < 0 || mask and (1 shl i) != 0
    }

    private val GEN5_MOVES = intArrayOf(15, 19, 57, 70, 127, 291)
}
