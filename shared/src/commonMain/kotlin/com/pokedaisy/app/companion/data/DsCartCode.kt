package com.pokedaisy.app.companion.data

/**
 * The code a DS cart is read by: its [header]'s (the first 0x30 bytes or more), but for three kinds of cart. The C twin is
 * pk_nds_field.cpp's `pk_nds_cart_code`, which is what a running game answers.
 *
 * - A hack under a code of its own that is a retail cart edited in place goes by the retail cart's (Platinum Kaizo's JAK7:
 *   US Platinum rev 1).
 * - A hack rebuilt from the source that kept retail's header has everything at addresses of its own, so it gets a code no
 *   cart has and a row in gamedata/nds/ports.toml ([PlatinumReforged]).
 * - Any other US Platinum whose code moved is [UNKNOWN_PLATINUM], which nothing maps: reading (and writing) it at retail's
 *   addresses would hit whatever this build keeps there. A new version of a rebuilt hack lands here until it's mapped.
 */
fun dsCartCode(header: ByteArray, read: (Long, Int) -> ByteArray?): String {
    if (header.size < 0x10) return ""
    val code = asciiString(header, 0x0C, 4).let { if (it == RenegadePlatinum.KAIZO_CODE) RenegadePlatinum.CODE else it }
    if (code != RenegadePlatinum.CODE || header.size < 0x30) return code
    val arm9 = u32le(header, 0x20).takeIf { it >= 0x4000 } ?: return code
    val probe = read(arm9 + PLATINUM_PROBE, PLATINUM_PROBE_CODE.size)
        ?.takeIf { it.size == PLATINUM_PROBE_CODE.size } ?: return code
    return when {
        probe.contentEquals(PLATINUM_PROBE_CODE) -> code
        header[0x1E].toInt() == PlatinumReforged.REV && u32le(header, 0x2C) == PlatinumReforged.ARM9_SIZE -> PlatinumReforged.CODE
        else -> UNKNOWN_PLATINUM
    }
}

/** A US Platinum rebuilt in a way the app has no addresses for ([dsCartCode]). */
const val UNKNOWN_PLATINUM = "CPU?"

/** US Platinum's ScriptManager_Set (RAM 0x0203E880) starts so in every cart that keeps retail's code: rev 0, 1 and 10, and
 * each hack edited in place (Renegade Platinum, Redux, the Following ones, Kaizo). */
private const val PLATINUM_PROBE = 0x3E880L
private val PLATINUM_PROBE_CODE = hexBytes("f8b5051c0e1c171c")

/**
 * Pokémon Platinum Reforged (v0.7.4-beta): US Platinum rebuilt from pret/pokeplatinum, its header the retail cart's (CPUE
 * rev 1). Its species, moves, learnsets, evolutions, wild tables and trainers are retail's files byte for byte; its code
 * moved, so it runs as a port of Platinum ([DsPorts], gamedata/nds/ports.toml) under a code of its own.
 */
object PlatinumReforged {
    /** The code [dsCartCode] gives it. No cart has it. */
    const val CODE = "CPUZ"
    const val REV = 1
    const val V0_7_4_BETA_SHA1 = "8d58f7245a2664a129673cc5d4a0d86e19dd7c62"
    const val ARM9_SIZE = 0x105E98L

    /**
     * Its battles: Black 2's engine (its heap names btl_main.c, btl_pokeparam.c and btlv_*.c), at Black 2's offsets, but for
     * the link and Battle Frontier ones, which the game leaves to Platinum's own (unk_0203D1B8.c's picker at 0x0203E130). The
     * types in a battler are Gen 5's numbers (fire 9, dark 16). Read headless in two wild battles, a trainer's and a double.
     */
    val BATTLE = Gen5Battle(
        gameSystemPtr = 0, offView = 0x54, offScd = 0x1C4, offInput = 0xBC, offSubscreen = 0xA4, offActions = 0x12C,
        onGen4 = Gen5BattleOnGen4(fieldSystemPtr = 0x021C47B4, battleTemplate = 0x020ED6E0, procSysPtr = 0x02211D00),
    )
}
