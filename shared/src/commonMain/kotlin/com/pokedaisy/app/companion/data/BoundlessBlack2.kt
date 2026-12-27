package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.Path

/**
 * Pokémon Boundless Black 2 (v1.0, v1.0.8, v1.0.9, v1.0.10, v1.1.0, and the community Definitive Edition and Overworld Encounters
 * add-ons over v1.0.9: [DEFINITIVE], [OVERWORLD]): US /
 * Europe Black 2 (IREO rev 0) edited in place under a game code of its own,
 * **IMWE** (the header's title is still `POKEMON B2`). Its ARM9 is retail's with about 440 words of hooks and 167 KB of
 * code added past its end (loaded at 0x021FD0C0), every overlay at retail's RAM address: the save pointer, the
 * GameSystem, the field and the battle read as Black 2's ([GEN5_BLACK2]'s addresses, a new game played headless: the
 * `boundless_black2*` fixtures), PC anywhere calls retail's functions and EXPAND counts as retail's does.
 *
 * It runs as [GameKind.BLACK2] with [boundlessBlack2] set and its own tables, all read from the player's cart by
 * [NdsArt.readBoundless] ([data]): 1,085 species ids (retail's 1..649, the egg 650, then 710..1085 for the species
 * added, in no Pokédex order: [Data.national] has each one's number), 919 moves, 1,178 items, an 18th type (Fairy, Gen
 * 5's id 17, the app's 9: [gen5Type]) and Gen 6's chart. Where the added code keeps what retail's tables can't
 * (offsets into the unpacked ARM9, found by reading each hooked function; each build's own, [Build]):
 * - [Build.chart]: 18 x 18 bytes, 4 = 1x;
 * - [Build.newSpecies]: a u16 for each of the [NEW_SPECIES_COUNT] species from [FIRST_NEW_SPECIES], its low 14 bits the
 *   National Dex number, its top 2 the party icon's palette (retail's species keep retail's byte table);
 * - [Build.itemIconGaps]: the item ids past retail's last (638) with no icon of their own, sorted; the others' icons follow
 *   retail's in `/a/0/2/5` as (graphics, palette) pairs from member [NEW_ITEM_ICONS], after two for items 534 and 535;
 * - [Build.newMachines]: [Build.machineCount] records (item u16, move u16, then the machine's compatibility bit and its
 *   number, [Build.machineStride]: [Machine.read]) for the machines past TM95.
 * Its DEX is a National Dex of 1,025 (the added species 650 .. 1025: [speciesOf] / [nationalOf]), their pages from the
 * cart ([categoryLine] & co.) and their seen / caught bits from a block of its own ([Build.dexData]); its Town Map one
 * map 512 wide, Unova and Johto ([TOWN_MAP_PICTURE]). Its save is 1 MB (Black 2's is 512 KB) and a retail Black 2 save is
 * erased as corrupted: it needs a new game (v1.0's save loads in v1.0.8). [buildOf] checks the
 * ARM9 the header points at by its CRC32 ([Build.arm9Crc]), so a build whose code moved is never read with another's offsets (its chart, species and machines read from the wrong place, its ITCM bytes put
 * back wrong after every job), while one that changed only the game's data, ARM9 untouched, still is. A build that isn't
 * one of [BUILDS] or a kit's is looked for in the cart itself ([BoundlessFinder]), all of it or nothing.
 */
object BoundlessBlack2 {
    const val CODE = "IMWE"
    const val REV = 0
    const val V1_0_SHA1 = "1db491164c7d9475bfd19dfcf328a710489a1981"
    const val V1_0_8_SHA1 = "381dba947f2f8b9429ac31a816cd5e72313e2550"
    const val V1_0_9_SHA1 = "991eeed0106c972e325f1da3c90b2760769712ff"
    const val V1_0_10_SHA1 = "816de7f31deb7a487a78c0584fdab5cf836a00af"
    const val V1_1_0_SHA1 = "fff7875fb2667eff08e0d88c2129860684fea761"
    /** The Definitive Edition's patched cart ([DEFINITIVE]), as its submitter's patcher made it. */
    const val DEFINITIVE_SHA1 = "ce5afaf57b246da29e7279cde92ec11bd1e94017"
    /** Its v1.0.9.3 (8 December 2026, the site's patch over a clean v1.0.9, CRC32 477667dd): the same ARM9 as
     * [DEFINITIVE_SHA1]'s cart ([DEFINITIVE] goes by it), other files changed. */
    const val DEFINITIVE_V1_0_9_3_SHA1 = "986b5dc338a483ee19a4d2d3a91eeb82bd1c9c10"
    /** The Overworld Encounters add-on's patched cart ([OVERWORLD]): its BPS over a clean v1.0.9 (CRC32 362B6CC1 in,
     * DE403FEA out). */
    const val OVERWORLD_SHA1 = "bae2a16b27cb1c2ca1451403aed379163ecb6e35"
    /** The Definitive Edition over v1.1.0 ([DEFINITIVE_V1_1_0]), as its patcher made it from a clean v1.1.0. */
    const val DEFINITIVE_V1_1_0_SHA1 = "17716e48bd094a1ca926afa00059e5a9844efc93"

    /** The header's ARM9 offset and size (0x20, 0x2C): the ARM9 was stored again at the cart's end, with its added code.
     * [SIG_ARM9_SIZE] is v1.0's and v1.0.8's; v1.0.9's is 0x200 longer, v1.0.10's 0x1000 ([Build.arm9Size]). v1.1.0 stored
     * its ARM9 further on in the cart ([Build.arm9Offset]). */
    const val SIG_OFFSET = 0x20L
    const val SIG_ARM9_OFFSET = 0x1D0DA000L
    const val SIG_ARM9_SIZE = 0x900A4L
    private const val TITLE = "POKEMON B2"
    /** An ARM9 size a build may have (the native check's own range, pk_nds_field_set_kit_arm9). */
    private val ARM9_SIZES = 0x80000L..0x200000L

    const val CHART_TYPES = 18
    const val FIRST_NEW_SPECIES = 710
    const val NEW_SPECIES_COUNT = 376
    const val LAST_SPECIES = FIRST_NEW_SPECIES + NEW_SPECIES_COUNT - 1
    const val LAST_RETAIL_ITEM = 638
    const val LAST_ITEM = 1178
    /** `/a/0/2/5`'s first added member (retail's archive has 1025). */
    const val NEW_ITEM_ICONS = 0x401
    const val NEW_MACHINE_COUNT = 25
    /** The first added machine's item id (TM96); [Build.ownedMachines] counts from it. */
    const val FIRST_MACHINE_ITEM = 1024

    /**
     * One machine past TM95 ([Build.newMachines]): the item, the move it teaches, its number (TM96, ... HM07: as the bag's
     * TM pocket shows it) and [bit], its compatibility bit (the game's own rule: 0 .. 100 are retail's TM / HM bits in the
     * personal record, past those a row of the cart's [MACHINE_FITS] file, row bit - 101).
     */
    class Machine(val item: Int, val move: Int, val number: Int, val hm: Boolean, val bit: Int) {
        val label: String get() = (if (hm) "HM" else "TM") + number.pad(2)

        companion object {
            /** Record [i] of a build's table: v1.0's 6 bytes (the bit, then the number, its top bit = HM), v1.1.0's 8 (the number
             * as a u16, its top bit = HM, then the bit as a u16). */
            fun read(arm9: ByteArray, build: Build, i: Int): Machine {
                val o = build.newMachines + i * build.machineStride
                val item = u16le(arm9, o)
                val move = u16le(arm9, o + 2)
                return if (build.machineStride >= 8) {
                    val n = u16le(arm9, o + 4)
                    Machine(item, move, n and 0x7FFF, n and 0x8000 != 0, u16le(arm9, o + 6))
                } else {
                    val n = arm9[o + 5].toInt() and 0xFF
                    Machine(item, move, n and 0x7F, n and 0x80 != 0, arm9[o + 4].toInt() and 0xFF)
                }
            }
        }
    }

    /**
     * The added machines' compatibility: `/a/0/2/5`'s member that starts "TML1" (its last but one: 1535 on v1.0.9, 1687 on
     * v1.1.0), then a u16 count of personal records (1547) and a u16 row size (194 bytes), then a row a machine bit past
     * retail's 101, a bit per personal record low bit first. Read by the added code's check (headless, on all four builds:
     * `"TML1"`, row = bit - 101, byte = 8 + row x size + id / 8).
     */
    const val MACHINE_FITS = "TML1"
    const val FIRST_FITS_BIT = 101

    /**
     * One build's code: its ARM9 by CRC32 ([arm9Crc]: the [arm9Size] bytes at [arm9Offset]), where its added
     * code keeps each table (offsets into the unpacked ARM9) and how far its static buffers sit past v1.0's ([ramShift]:
     * [dexHeader], [dexData], [flagBanks]). v1.0.8 rebuilt the added code over the same header and data: every table
     * byte for byte 0x74 / 0x78 later, the item icon list 0x7A later and one shorter (item 887 got an icon: the game's
     * loop counts 287), the buffers 0x74 later (each one's every reference in the code moved by that), its ITCM image
     * 0xD8 later (the unpacked ARM9 is 0xD8 longer). v1.0.9 changed only code past the tables (its stored ARM9 0x200
     * longer, [arm9Size]): every table and buffer where v1.0.8's are, its ITCM image 0x200 later.
     */
    class Build(
        val version: String,
        val sha1: String,
        val arm9Crc: Long,
        val chart: Int,
        val newSpecies: Int,
        val itemIconGaps: Int,
        val itemIconGapCount: Int,
        val newMachines: Int,
        /** Where 0x01FF8000 (the ITCM's image) sits in the unpacked ARM9 ([ITCM_KEEP_ADDR]). */
        val itcmInArm9: Int,
        val ramShift: Long,
        /** The header's ARM9 size (0x2C), the bytes at [arm9Offset] [arm9Crc] is taken over. */
        val arm9Size: Long = SIG_ARM9_SIZE,
        /** Where in those bytes [arm9Crc] starts: 0 the whole ARM9; [DEFINITIVE]'s from its packed part on ([buildOf]). */
        val crcFrom: Int = 0,
        /** The header's ARM9 offset (0x20): [SIG_ARM9_OFFSET] until v1.1.0 stored it further on. */
        val arm9Offset: Long = SIG_ARM9_OFFSET,
        /** How many [newMachines] records there are and each one's size: 25 of 6 bytes until v1.1.0's 100 of 8. */
        val machineCount: Int = NEW_MACHINE_COUNT,
        val machineStride: Int = 6,
        /** Whether PC anywhere and FLY's jobs may run: false only for a build found by itself ([BoundlessFinder]) whose
         * code at the functions they call isn't Black 2's. */
        val calls: Boolean = true,
        /**
         * Whether the Gen 5 helpers that act on Black 2's own code or RAM at Black 2's addresses were tried headless on this
         * build ([gen5QolProven]; each helper's gate says what it proved): [V1_0_9], [DEFINITIVE] and [V1_1_0] so far, as
         * another build's code may have moved under the same header.
         */
        val gen5Qol: Boolean = false,
    ) {
        /** Which added machines the player has: a bit per item from 1024 ([FIRST_MACHINE_ITEM]), item - 1024 low bit first
         * (the game's TM pocket lists them from it, a static buffer of its added code: they never go in the save's pocket). */
        val ownedMachines: Long get() = BoundlessBuildsGen.OWNED_MACHINES + ramShift
        /** "B2DEXEXT" as the game loaded its block: [dexData] - 0x100 ([Gen5ExtraDex]). Another copy 0x80 before the
         * bits is written only by its save code, so it's missing until the player saves in a session (both builds,
         * headless after CONTINUE): the reader checks this one. */
        val dexHeader: Long get() = BoundlessBuildsGen.DEX_HEADER + ramShift
        /** Nine bit sets of [DEX_SET_BYTES], bit n = species id n (a static buffer of its added code; headless, a wild
         * battle with an added species). */
        val dexData: Long get() = BoundlessBuildsGen.DEX_DATA + ramShift
        /**
         * Its flags past the save's 3,064 (v1.0's flag lookup at 0x02203C1C): 0x3000 .. 0x33FF from 0x0220B680, 0x3400 ..
         * 0x3FFF from 0x0220B3E8 (v1.0's), a bit each, static buffers of its added code (saved in its own blocks).
         * Johto's arrival flags are 15801 on (headless: FLY's job to New Bark Town set 15803, byte 0x0220B51F bit 3).
         */
        val flagBanks: List<Gen5FlagBank> = BoundlessBuildsGen.FLAG_BANKS.map { Gen5FlagBank(it.first, it.last, it.addr + ramShift) }
    }

    val V1_0 = BoundlessBuildsGen.V1_0
    val V1_0_8 = BoundlessBuildsGen.V1_0_8
    /**
     * Background_Border_33's English Definitive Edition, a community BPS over v1.0.9 (the clean cart CRC32 362B6CC1 in,
     * the patched cart CRC32 AC6506FC out; its patcher checks both): v1.0.9's header and the same game code, its ARM9 at
     * the same offset but 0x93D90 bytes (the add-on's code; the header's 0x2C). Every value here was read
     * off the patch itself, which carries all of that ARM9 but the first 0x4000 bytes (stored unpacked, the BLZ footer's
     * head; the patch copies 0x2F2C of them from v1.0.9 as they are): so [arm9Crc] is the CRC32 of the packed part
     * ([crcFrom] 0x4000 .. [arm9Size]), what any cart the patcher accepts has, and the build's code all sits there.
     * Unpacked (0xC7BD4 bytes) the added code keeps v1.0.8's tables at v1.0.8's offsets (the Gen 6 chart, the 376
     * species' National Dex words, 656 for species 710, the 287 item ids without an icon, the 25 machines TM96 581 ..
     * HM07 431) and v1.0.8's buffers ([ramShift] 0x74: 31 code words point at its dex header, dex data and both flag
     * banks; no other shift gets more than two of them). Its ITCM image sits 0x200 later than v1.0.8's: the autoload list
     * (0x020CBB34 .. 0x020CBBD4, 16-byte entries) loads the added code, 0x22394 bytes, at 0x021FD080 and the ITCM's
     * second part (0x01FF93A0, 0x6A00 bytes, still to 0x01FFFDA0) after it, and the [ITCM_KEEP_LEN] window from
     * [ITCM_KEEP_ADDR] there starts and ends with v1.0.8's test words; 232 of the 263 ARM9 words that point into the
     * ITCM land on a `push` there (10 at v1.0.8's offset). Black 2's SaveControl (0x0209A338) and GameSystem
     * (0x021410F4) are still the code's, and of the six overlays it changed (12, 36, 165, 167, 168, 287) field overlay
     * 12 still has StartMenuEvent, ScriptEvent(Check) and FldSkill_* and overlay 36 FieldEventCheck at Black 2's
     * addresses, each a `push` (PC and FLY's calls). Its machines are v1.0.9's 25 and six more (items 1048 .. 1053, TM120 ..
     * TM125), a copy right after v1.0.9's table ([newMachines] 0xB0BFC, 0x022130BC in RAM), which the code's nine references
     * read, the loops' counts 25 -> 31. Its cart's SHA-1 is [DEFINITIVE_SHA1], from its submitter's
     * patched cart. Played headless on v1.0.9.3 ([DEFINITIVE_V1_0_9_3_SHA1], the same ARM9): the
     * boundless_black2_definitive* fixtures (v1.0's save on the lookout, the rival's battle, PC and FLY, then an overworld
     * Pokemon's battle on Route 1).
     */
    val DEFINITIVE = BoundlessBuildsGen.DEFINITIVE
    /**
     * The Overworld Encounters add-on (by Background_Border_33, who made [DEFINITIVE]; a BPS over the clean English v1.0.9,
     * CRC32 362B6CC1 in, DE403FEA out): wild Pokemon walking the grass, on v1.0.9's code. Its stored ARM9 is 0x91564
     * bytes ([arm9Crc] over all of it); unpacked (0xC4DC8 bytes) it is v1.0.9's byte for byte but for the module params,
     * one 4-byte call in the added code (0x0220EB16), the ITCM image's last 0x60 bytes (0x01FFFDA0 .. 0x01FFFE00, past the
     * [ITCM_KEEP_LEN] window, which is v1.0.9's) and 0x1414 bytes added after it: every table, buffer ([ramShift] 0x74)
     * and the ITCM image ([itcmInArm9]) at v1.0.9's offsets. The only overlay it changed is the field's, 36: three
     * 4-byte calls (0x0218022C, 0x021815E6, 0x021A18CA), none at a function PC or FLY call or check.
     */
    val OVERWORLD = BoundlessBuildsGen.OVERWORLD
    val V1_0_9 = BoundlessBuildsGen.V1_0_9
    /**
     * v1.0.10 (the hack's own xdelta over the clean cart; its site lists the patched SHA-256 0461a6c1...): the added code
     * rebuilt again under the same header, its stored ARM9 0x910A4 bytes ([arm9Size], CRC32 11BBA091), 0xC4DDC unpacked
     * (v1.0.9's 0xC39B4: the added code 0x237BC bytes from 0x021FD080, 0x1428 more). Mapped against v1.0.9's unpacked
     * ARM9: the chart, the item icon list and the machines each alone and byte for byte 0x670 later, the 376 species
     * words 0x8C later; the function walking the item icon list is v1.0.9's byte for byte (`movs r4, #0x20; adds r4,
     * #0xFF`: 287). The buffers moved 0x5AC past v1.0.9's ([ramShift] 0x620): of every shift from -0x10000 to 0x10000
     * only that one has code words pointing at all four of the dex header, dex data and both flag banks (31, as v1.0.9's
     * have). Its ITCM image sits 0x1428 later ([itcmInArm9] 0xBCFDC, still the ARM9's last 0x7E00 bytes): 230 of the 272
     * ARM9 words pointing into the ITCM land on a `push` there, as on v1.0.9 at its own (no other offset gets over 40).
     * Black 2's SaveControl keeps its four references. Played headless on v1.0's save (the boundless_black2_v1010*
     * fixtures): CONTINUE, "B2DEXEXT" at 0x02208E24, the running ITCM's [ITCM_KEEP_LEN] window equal to the cart's
     * after CONTINUE, PC anywhere's job and FLY's (to Accumula Town); EXPAND's `widecheck` counts as v1.0.9's on the same
     * walk; a walking OMASTAR's battle on Route 1 (v1.0.10 has the walking wild Pokemon of its own) where FIGHT and a move
     * tap at Black 2's places used the move; WILD ENCOUNTERS OFF kept Route 1's grass empty for 40 steps, on a BOLTUND came.
     */
    val V1_0_10 = BoundlessBuildsGen.V1_0_10
    /**
     * v1.1.0 (the hack's own xdelta over the clean cart; its site lists the patched SHA-256 de9de7d5..., which ours
     * matched): its ARM9 stored again, now at 0x1D176000 ([arm9Offset]: the header's ARM9 offset moved for the first time),
     * 0x920A4 bytes, CRC32 33D61749; unpacked 0xC62BC bytes, the added code 0x24A74 bytes from 0x021FD080 and the ITCM's
     * second part 0x6C28 bytes from 0x01FF93A0 (now to 0x01FFFFC8; our jobs' hook and arguments, 0x01FFC000 .. 0x01FFE000,
     * are still inside the [ITCM_KEEP_LEN] window), per the autoload list. Against v1.0.10's: the chart and the 376
     * species words alone and byte for byte (0xAEAAA, 0xA4462); 76 more of the added items have icons (`/a/0/2/5` 152
     * members longer), so the list of those without is 211 ids at 0xB19AC, v1.0.10's minus those 76, and the function
     * walking it is v1.0.10's but its `cmp r1, #0xD3` (211); the added machines are 100 records of 8 bytes at 0xB1CBA
     * ([machineCount], [machineStride]: TM96 .. items 1024 .. 1122, then HM07 1178 -> 431; the first 24 teach what
     * v1.0.10's did). The buffers moved 0x714 past v1.0.10's ([ramShift] 0xD34: the only shift with code words at all four,
     * 31 of them). The ITCM image is at 0xBE294 ([itcmInArm9]; no longer the ARM9's last 0x7E00 bytes): 230 of the 265
     * ARM9 words pointing into the ITCM land on a `push` there.
     */
    val V1_1_0 = BoundlessBuildsGen.V1_1_0
    /**
     * Background_Border_33's Definitive Edition again, now over v1.1.0: v1.1.0's header place for its ARM9 (0x1D176000), 0x96790
     * bytes (CRC32 7685FF09 over all of them); unpacked 0xCB118 bytes, v1.1.0's 0xC62BC with eight more autoload blocks after
     * it (0x02231380 .. 0x02236EC8, past v1.1.0's added code and its buffers). Against v1.1.0's unpacked ARM9: the chart, the
     * 376 species words and the 211 item ids without an icon at v1.1.0's offsets byte for byte; the ITCM's
     * two parts where v1.1.0's are (33 bytes of hooks in its code; 21 bytes of [ITCM_KEEP_ADDR]'s 12 KB window differ from
     * v1.1.0's, which is kept from this cart's own image), 31 bytes in retail's
     * part and 63 in the added code (calls redirected), and the buffers v1.1.0's ([ramShift] 0xD34: the only shift with code
     * words at all four, 29 of them, as in v1.1.0). Of its overlays 12, 36, 140, 165 (0xB40 longer), 167, 168, 186, 207 and
     * 287 changed, none within 16 bytes of an address the field read, the battle read or PC and FLY's jobs use. The machines
     * moved: v1.1.0's 100 are still there, but the code's nine references to that table point at a copy the add-on loads at
     * 0x02236B80 ([newMachines] 0xCACF0) with five more (items 1123 .. 1127: 105 records of 8 bytes), the loops' counts 100 -> 105.
     */
    val DEFINITIVE_V1_1_0 = BoundlessBuildsGen.DEFINITIVE_V1_1_0
    val BUILDS = listOf(V1_0, V1_0_8, DEFINITIVE, OVERWORLD, V1_0_9, V1_0_10, V1_1_0, DEFINITIVE_V1_1_0)

    /** What [matches] goes by, for a cache of its answers (the library's): the last number goes up with a change to what
     * [BoundlessFinder] takes. */
    val SUPPORT_STAMP: String get() = "boundless:${BUILDS.joinToString(",") { it.version }}:search2"

    /** Builds the player's game kits describe (a kit's `[boundless]` table, GameKit.kt), looked at before [BUILDS]: a
     * kit naming the cart wins over the app's own row, like any kit for a game the app supports. Set by the activity when a
     * kit for the cart is found, emptied for any other game. */
    @Volatile var kitBuilds: List<Build> = emptyList()

    /** Whether the running game is a build PC anywhere and FLY stay off in ([Build.calls]). */
    val callsOff: Boolean get() = boundlessBlack2 && build?.calls == false

    /** The builds whose own soft reset (L + R + START + SELECT) goes back to the title: the hack's own, each tried headless
     * on the field. */
    private val SOFT_RESETS = listOf(V1_0, V1_0_8, V1_0_9, V1_0_10, V1_1_0)

    /**
     * Whether the running game crashes on its own soft reset: both Definitive Editions and Overworld Encounters do, from
     * the field, with nothing of the app's in the game (the ARM9 runs off into the heap and the picture stays white: a
     * player's report, 1.7.2-beta.3). The app restarts the game from its save there instead, which is all a soft reset
     * does. A build nobody tried (a kit's, one found by [BoundlessFinder]) counts as one of them: a restart is safe on any.
     */
    val softResetCrashes: Boolean get() = boundlessBlack2 && softResetCrashes(build ?: data?.build)
    fun softResetCrashes(build: Build?): Boolean = SOFT_RESETS.none { it === build }

    /** The build [read] (cart offset, length) is, or null for anything else: one the app or a kit knows,
     * else one whose tables are all found in the cart itself ([BoundlessFinder]: a build newer than the app). */
    fun buildOf(read: (Long, Int) -> ByteArray?): Build? = buildOf(read, kitBuilds + BUILDS, search = true)

    /** [buildOf] among [known] alone, or with the search too. */
    fun buildOf(read: (Long, Int) -> ByteArray?, known: List<Build>, search: Boolean): Build? {
        val head = read(0, 0x30)?.takeIf { it.size == 0x30 } ?: return null
        if (asciiString(head, 0x0C, 4) != CODE || (head[0x1E].toInt() and 0xFF) != REV ||
            asciiString(head, 0, TITLE.length) != TITLE) return null
        val offset = u32le(head, SIG_OFFSET.toInt())
        val size = u32le(head, 0x2C)
        // The header's ARM9 offset and size pick the builds to try, each its own CRC32 over its own range of that ARM9.
        val sized = known.filter { it.arm9Offset == offset && it.arm9Size == size }
        if (sized.isEmpty() && !search || size !in ARM9_SIZES) return null
        val arm9 = read(offset, size.toInt())?.takeIf { it.size == size.toInt() } ?: return null
        return sized.firstOrNull { it.crcFrom < arm9.size && crc32(arm9, it.crcFrom) == it.arm9Crc }
            ?: if (search) BoundlessFinder.cached(read, arm9, offset).build else null
    }

    /** Whether [read] is Boundless Black 2 at all, any build: its game code and title. One that isn't one of [BUILDS]
     * (v1.0.4, v1.0.6...) is told so by name, with the versions that are ([UNSUPPORTED_BUILD]): until 1.7.1 it read as
     * "DS game IMWE isn't supported yet", which players took for the app mistaking it for another game. */
    fun isAnyBuild(read: (Long, Int) -> ByteArray?): Boolean {
        val head = read(0, 0x30)?.takeIf { it.size == 0x30 } ?: return false
        return asciiString(head, 0x0C, 4) == CODE && asciiString(head, 0, TITLE.length) == TITLE
    }

    /** The NOT SUPPORTED page's line for a build [isAnyBuild] but not [buildOf]. */
    val UNSUPPORTED_BUILD: String get() =
        "this Boundless Black 2 build isn't supported: ${BUILDS.filter { it !== DEFINITIVE && it !== OVERWORLD && it !== DEFINITIVE_V1_1_0 }.joinToString(", ") { it.version }}, " +
            "the Definitive Edition and the Overworld Encounters add-on are (PATCH A ROM makes ${V1_1_0.version} from a clean Black 2)"

    /** Whether [build] is one the Gen 5 helpers were tried headless on ([Build.gen5Qol]). */
    fun gen5QolProven(build: Build?): Boolean = build?.gen5Qol == true

    /** Whether SHINY ODDS (and so SHINY ALERT) runs on [build]: Black 2's own way in ([ShinyOdds.DsRoller]), whose window
     * and wild setup the hack keeps; tried headless on [V1_0_9] and [V1_1_0], a grass foe made shiny and drawn in its
     * shiny colours. Not the Definitive Editions yet: their wild Pokemon walk the grass and their battles are set up as a
     * trainer's, which the roller leaves alone, and no wild battle of theirs was met headless. */
    fun shinyOddsProven(build: Build?): Boolean = build === V1_0_9 || build === V1_1_0

    /** Whether [read] (cart offset, length) is one of its builds ([buildOf]). */
    fun matches(read: (Long, Int) -> ByteArray?): Boolean = buildOf(read) != null

    /** A species' party icon in `/a/0/0/7` (member 8 + 2 x this): retail's species their own id, the added ones theirs
     * + [NEW_ICON_SHIFT] (the game's own function: member (species - 710 + 755) x 2); forms' icons come after. */
    fun iconNumber(species: Int): Int = if (species >= FIRST_NEW_SPECIES) species + NEW_ICON_SHIFT else species
    const val NEW_ICON_SHIFT = 41

    /** Where its cart keeps the added species' DEX pages: categories (a/0/0/2 bank 464) from line [NEW_CATEGORIES],
     * descriptions (bank 442) from [NEW_DESCRIPTIONS] (both past retail's lines, forms included), front pictures
     * (a/0/0/4, 20 members a species as retail's) from member [NEW_FRONTS], each in species id order. */
    const val NEW_CATEGORIES = 650
    const val NEW_DESCRIPTIONS = 733
    const val NEW_FRONTS = 15065
    fun categoryLine(species: Int): Int = if (species >= FIRST_NEW_SPECIES) NEW_CATEGORIES + species - FIRST_NEW_SPECIES else species
    fun descriptionLine(species: Int): Int = if (species >= FIRST_NEW_SPECIES) NEW_DESCRIPTIONS + species - FIRST_NEW_SPECIES else species
    fun frontMember(species: Int): Int = if (species >= FIRST_NEW_SPECIES) NEW_FRONTS + (species - FIRST_NEW_SPECIES) * 20 else species * 20

    /**
     * Its Town Map is one map 512 x 168 pixels wide, Unova on the left (Black 2's places, at Black 2's points) and the
     * region it added on the right, which the game scrolls to: in `/a/0/8/4` member [TOWN_MAP_PICTURE] the picture (a
     * 256-colour palette, then 512 x 256 8bpp pixels, one a byte), member [TOWN_MAP_SCREEN] the routes and places drawn
     * on it (a 64 x 21 screen over member [TOWN_MAP_TILES]'s 8bpp tiles in member [TOWN_MAP_PALETTE]'s palettes); its
     * places `/a/0/8/5` member [TOWN_MAP_PLACES] (Black 2's 54-byte records, Black 2's 85 then 53 of its own). Its
     * sprites are Black 2's (members 2, 8, 12 unchanged). Checked against the game's own Town Map headless.
     */
    const val TOWN_MAP_PICTURE = 23
    const val TOWN_MAP_SCREEN = 24
    const val TOWN_MAP_TILES = 22
    const val TOWN_MAP_PALETTE = 21
    const val TOWN_MAP_PLACES = 1
    const val TOWN_MAP_WIDTH = 512
    /**
     * Its own code fills the ITCM to 0x01FFFDA0 (retail Black 2's ends at 0x01FF9400), over where the PC and FLY jobs'
     * hook and arguments go (pk_nds_call_abi.h: from 0x01FFC000). The [ITCM_KEEP_LEN] bytes from [ITCM_KEEP_ADDR] as
     * its cart has them ([Data.itcm]) go to the core (pk_nds_call_keep_itcm), which puts them back after every job:
     * left written over, its battle bag and party screens jumped into our job's arguments (headless, a data abort and a
     * hung battle). The ITCM's image is the unpacked ARM9's from [Build.itcmInArm9] (0x01FF8000 there; v1.0: every byte
     * of 0x01FF9400 .. 0x01FFFDA0 checked against the running game's; v1.0.8: all but 12 bytes at 0x01FFFC54, past the
     * window, which the game changes as it runs).
     * 12 KB since the bag's USE / GIVE / TAKE (its helper at 0x01FFE000, its arguments right after it): the window ends
     * at 0x01FFF000, under the first bytes the running game changes (0x01FFFC54 on v1.0.9, 0x01FFFE7C on v1.1.0: the
     * window matched the running game's ITCM byte for byte on the field, in the party and bag screens). Written over
     * with undefined instructions, 0x01FFC670 .. 0x01FFF000 left the field, its walking and the X menu running (v1.0.9,
     * v1.1.0); 0x01FFF400 .. 0x01FFF800 (v1.0.9) and 0x01FFF800 .. 0x01FFFC00 (v1.1.0, PK_NDS_ITEM_ARGS) froze it.
     */
    const val ITCM_KEEP_ADDR = 0x01FFC000
    const val ITCM_KEEP_LEN = 0x3000

    /** The flags its Town Map marks places by, in [places]' order: a town's arrival flag (kinds 0, 3, 5), what shows a
     * kind 4 place (below 0xF000: a story flag). [Telemetry.townsVisited]'s bit n is the n-th. */
    fun markFlags(places: List<Gen5TownMapPlace>): List<Int> = places.mapNotNull { p ->
        when {
            p.kind == 4 -> p.shownBy.takeIf { it in 0 until 0xF000 }
            p.flag >= 0 && p.kind in intArrayOf(0, 3, 5) -> p.flag
            else -> null
        }
    }.distinct()

    /** [buildOf] on a plain ROM file. */
    fun buildOf(rom: Path): Build? = runCatching { withRomFile(rom) { buildOf(it.cartReader()) } }.getOrNull()

    /** [matches] on a plain ROM file. */
    fun matches(rom: Path): Boolean = buildOf(rom) != null

    /**
     * An added item's icon in `/a/0/2/5` as graphics shl 16 or palette, by the game's own rule ([gaps] = the cart's
     * [Build.itemIconGaps]): items 534 and 535 take the first two added pairs, an item past retail's last the next ones in
     * id order with the listed ids skipped (those draw item 0's). Null for a retail item (retail's table) or a skipped one.
     */
    fun newItemIcon(item: Int, gaps: IntArray): Int? {
        val index = when {
            item == 534 -> 0
            item == 535 -> 1
            item !in LAST_RETAIL_ITEM + 1..LAST_ITEM || item in gaps -> return null
            else -> item - LAST_RETAIL_ITEM + 1 - gaps.count { it < item }
        }
        return ((NEW_ITEM_ICONS + index * 2) shl 16) or (NEW_ITEM_ICONS + 1 + index * 2)
    }

    /**
     * A species' form (its regional ones, Mega Evolutions, costumes, and retail's own: Rotom's, Deoxys's) with a personal
     * record of its own, by Gen 5's rule: record (species' +0x1C) + form - 1, the form number the top five bits of the
     * Pokemon's own byte (block B +0x18). [id], that record's number, is the app's species id for it (retail's 685 .. 708,
     * the added ones [FIRST_NEW_FORM] on: no species has those), so its types, stats and moves are read as any species'.
     * [icon] its party icon as [iconNumber] counts, in palette [palette]; [front] the first member of its front pictures.
     */
    class Form(val id: Int, val species: Int, val form: Int, val icon: Int, val palette: Int, val front: Int)

    /**
     * The added forms' pictures: [FORM_ROWS] rows of [FORM_ROW] bytes in the added code (species, form, front picture member
     * in `/a/0/0/4`, icon member in `/a/0/0/7`, the icon's palette, then two it draws with), [FORM_ROWS_BEFORE] bytes before
     * [Build.newSpecies] in all eight [BUILDS], byte for byte the same in each. Retail's forms aren't in it (their pictures go by the
     * personal record's +0x1E, [NdsArt.boundlessForms]).
     */
    const val FORM_ROWS = 307
    const val FORM_ROW = 14
    const val FORM_ROWS_BEFORE = 0x148A
    /** The first added form's personal record; the last one's is the archive's last. */
    const val FIRST_NEW_FORM = 1222
    /** The first member of `/a/0/0/4` and `/a/0/0/7` the added forms' pictures take. */
    private const val FORM_FRONTS = 22585
    private const val FORM_ICONS = 2262

    /** [Form]'s picture columns by species shl 8 or form: icon member, palette, front member. Empty where the table isn't as
     * expected (a build that moved it: its forms then show as their species, never as another's picture). */
    fun formPictures(arm9: ByteArray, build: Build): Map<Int, IntArray> {
        val at = build.newSpecies - FORM_ROWS_BEFORE
        if (at < 0 || at + FORM_ROWS * FORM_ROW > arm9.size) return emptyMap()
        val out = HashMap<Int, IntArray>()
        for (i in 0 until FORM_ROWS) {
            val o = at + i * FORM_ROW
            val species = u16le(arm9, o)
            val form = u16le(arm9, o + 2)
            val front = u16le(arm9, o + 4)
            val icon = u16le(arm9, o + 6)
            val palette = u16le(arm9, o + 8)
            if (species !in 1..LAST_SPECIES || form !in 1..31 || palette > 2 || front != FORM_FRONTS + i * 20 || icon != FORM_ICONS + i * 2) return emptyMap()
            out[(species shl 8) or form] = intArrayOf(icon, palette, front)
        }
        return out
    }

    /** Whether [id] is a form's ([Form.id]), or one no species or form has. */
    fun isForm(id: Int): Boolean = id in RETAIL_SPECIES_END + 1 until FIRST_NEW_SPECIES || id > LAST_SPECIES

    /** [species]' form [form] as the app's species id ([Form.id]); [species] itself for its first form, one that only looks
     * different (Unown's letters: no record of its own) or before the cart is read. */
    fun formSpecies(species: Int, form: Int): Int = if (form == 0) species else data?.formSpecies(species, form) ?: species

    /** A form id's species ([Form.species]); any other id itself. */
    fun baseSpecies(id: Int): Int = if (isForm(id)) data?.formById?.get(id)?.species ?: id else id

    /**
     * A species' or form's evolutions from its own record of `/a/0/1/9`: {method, param, target}, the target as the app's id.
     * A target keeps its species in its low 11 bits and a form above them: 0 the form it has already, else that form + 1
     * (No. 37's regional form becomes No. 38's, 0 there; No. 157's ends in one, written 2). A form the target has no record
     * of its own for is the target's plain page.
     */
    fun evolutions(record: ByteArray?, id: Int, forms: List<Form>): List<IntArray> {
        val e = record ?: return emptyList()
        val own = forms.firstOrNull { it.id == id }?.form ?: 0
        fun u16(o: Int) = (e[o].toInt() and 0xFF) or ((e[o + 1].toInt() and 0xFF) shl 8)
        return (0 until minOf(7, e.size / 6)).mapNotNull { i ->
            val raw = u16(i * 6 + 4)
            val species = raw and 0x7FF
            val form = (raw ushr 11).let { if (it == 0) own else it - 1 }
            val to = if (form == 0) species else forms.firstOrNull { it.species == species && it.form == form }?.id ?: species
            if (u16(i * 6) == 0) null else intArrayOf(u16(i * 6), u16(i * 6 + 2), to)
        }
    }

    /** Its tables from the player's cart ([NdsArt.readBoundless]); null until read, or for another game. */
    class Data(
        /** The build they came from (its RAM: [Build.dexData], [Build.flagBanks]). */
        val build: Build,
        /** What the Redux hacks' carts give too: types, moves, categories, chart, retail's machines, icons, wild rates. */
        val tables: Black2Redux.Data,
        /** Each added species' National Dex number, by species id ([FIRST_NEW_SPECIES]..[LAST_SPECIES]). */
        val national: Map<Int, Int>,
        /** The machines past TM95: item id -> the move it teaches. */
        val newMachines: Map<Int, Int>,
        /** Each zone's place name line (the cart's zone table; the game has more than 255 places). */
        val zonePlaces: Map<Int, Int>,
        /** Its Town Map's places ([TOWN_MAP_PLACES]: Unova's as Black 2's, then the added region's, east of it) and each
         * zone's place among them (-1 none), as Black 2's [townMapZonesBlack2]. */
        val townMapPlaces: List<Gen5TownMapPlace> = emptyList(),
        val townMapZones: IntArray = IntArray(0),
        /** FLY's towns: its Town Map's places with an arrival flag (Black 2's 24, then Johto's 16), as [flySpotsBlack2]. */
        val flySpots: List<FlySpot> = emptyList(),
        /** Its own ITCM code under our jobs' hook ([ITCM_KEEP_ADDR], [ITCM_KEEP_LEN] bytes); empty if it didn't fit. */
        val itcm: ByteArray = ByteArray(0),
        /** The machines past TM95 in the table's order ([Machine]). */
        val machines: List<Machine> = emptyList(),
        /** The cart's [MACHINE_FITS] file; empty = none read (then no added machine fits anyone). */
        val machineFits: ByteArray = ByteArray(0),
        /** Its species' forms with a record of their own ([Form]). */
        val forms: List<Form> = emptyList(),
    ) {
        val formById: Map<Int, Form> = forms.associateBy { it.id }
        private val formIds = forms.associate { ((it.species shl 8) or it.form) to it.id }
        fun formSpecies(species: Int, form: Int): Int = if (form == 0) species else formIds[(species shl 8) or form] ?: species

        private val byItem = machines.associateBy { it.item }

        /** The added machine that is item [item]; null for any other item. */
        fun machine(item: Int): Machine? = byItem[item]

        /** The added machines where the app lists and teaches them: the builds they were tried on headless ([gen5QolProven]:
         * the bag's list from [Build.ownedMachines], the labels and moves from [Build.newMachines], [fits]); none elsewhere. */
        val shownMachines: List<Machine> get() = if (gen5QolProven(build)) machines else emptyList()

        /** [machine] on the builds [shownMachines] has them. */
        fun shownMachine(item: Int): Machine? = if (gen5QolProven(build)) byItem[item] else null

        /** Whether [m] fits species id [species] ([MACHINE_FITS]: a bit per personal record, so a form's id is its own). */
        fun fits(m: Machine, species: Int): Boolean {
            val f = machineFits
            if (f.size < 8 || species <= 0 || m.bit < FIRST_FITS_BIT || f.decodeToString(0, 4) != MACHINE_FITS) return false
            val count = u16le(f, 4)
            val row = u16le(f, 6)
            if (species >= count || (species ushr 3) >= row) return false
            val at = 8 + (m.bit - FIRST_FITS_BIT) * row + (species ushr 3)
            return at < f.size && (f[at].toInt() shr (species and 7)) and 1 != 0
        }

        /** [national] the other way: the species id of each added National Dex number (650 .. 1025). */
        val speciesByNational: Map<Int, Int> = national.entries.associate { (species, n) -> n to species }
    }

    /** Its Pokédex for the species it added ([Gen5ExtraDex]): "B2DEXEXT" at [Build.dexHeader], nine bit sets of
     * [DEX_SET_BYTES] from [Build.dexData]. */
    const val DEX_SET_BYTES = 0x9A

    /** The last National Dex number: the added species are 650 .. 1025, one each. */
    const val LAST_NATIONAL = 1025

    /** A National Dex number's species id: retail's own to 649, the added ones' from the cart's table ([Data.national]). */
    fun speciesOf(national: Int): Int =
        if (national < RETAIL_SPECIES_END) national else data?.speciesByNational?.get(national) ?: 0

    /** A species id's National Dex number, a form's its species'; 0 for the egg and an id nothing has. */
    fun nationalOf(species: Int): Int = when {
        species < RETAIL_SPECIES_END -> species
        isForm(species) -> data?.formById?.get(species)?.let { nationalOf(it.species) } ?: 0
        species >= FIRST_NEW_SPECIES -> data?.national?.get(species) ?: 0
        else -> 0
    }
    private const val RETAIL_SPECIES_END = 650

    @Volatile var data: Data? = null

    /** The running cart's build (the Poller sets it when it finds the game); null before, or for another game. */
    @Volatile var build: Build? = null
}
