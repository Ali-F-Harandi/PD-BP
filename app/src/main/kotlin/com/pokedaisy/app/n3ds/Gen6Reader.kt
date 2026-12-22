package com.pokedaisy.app.n3ds

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pokemon X / Y's party and bag, read from the game's memory (docs/3DS_GAMES_PLAN.md, found headless with n3ds_dump on
 * the player's save and checked on two boots). Addresses are the game process's.
 *
 * - The live party: six slots of [Config.partyStride] bytes. Each starts with a Gen 6 Pokemon's 0xE8 bytes (PK6:
 *   encrypted by an LCRNG seeded with its encryption constant, its four 0x38-byte blocks shuffled by that constant), and
 *   its 0x1C bytes of party stats (status, level, HP, stats) sit at [Config.partyStatsAt], encrypted by the same cipher
 *   started again.
 * - The bag: the save's pockets as the game keeps them (u16 item, u16 count), from [Config.bag].
 * - MyStatus (the trainer): its language at +0x2D (1 Japanese, 2 English, 3 French, 4 Italian, 5 German, 7 Spanish,
 *   8 Korean), which picks the text the names come from.
 */
object Gen6Reader {
    data class Config(
        val party: Int,
        val partyStride: Int,
        val partyStatsAt: Int,
        val myStatus: Int,
        val bag: Int,
        /** The current zone (u16; the save's situation, the player's coordinates as floats after it): [Gen6Zones]. */
        val zone: Int,
        /** Each pocket: its offset from [bag] and how many entries it holds, with the companion's pocket. */
        val pockets: List<Pocket>,
        /** The static module's (CRS) header: the loaded modules' chain starts there ([N3dsNative.modules]). */
        val staticModule: Int = 0,
        /** The field's X menu ([sceneOf]): at [fieldMenuRoot] the field's object, and in it, +[fieldMenuOffset], a
         * pointer set while the menu is open, with at +0x24 a byte that's 1 then; both 0 on the field, in dialogue,
         * through doors. The object moves with the heap (it sat at 0x086036D4, then after a Save at 0x08602794: a fixed
         * 0x08603714 went blind), its root doesn't. Mapped while the field module is loaded. Found on the RP6 and
         * headless (two saves), the root checked against ten dumps on two devices (2026-11-15). */
        val fieldMenuRoot: Int = 0,
        val fieldMenuOffset: Int = 0x40,
        /** A u32 whose bit 1 ([FIELD_HELD]) is set while the game holds the player on the field: talking, a scripted
         * scene, a door (0x3D1 free, 0x3D3 held; the same in the player's save on the RP6 and a test save headless,
         * 2026-11-15). The HUD's bottom row steps away meanwhile (the game's text box is there). */
        val fieldHold: Int = 0,
        /** The battle's touch-screen controller ([battleInput]); its command panel points at the battlers' records
         * ([battleMon]): the player's at +[panelPlayer], the foe's at +[panelFoe]. */
        val battleUi: Int = 0,
        val panelPlayer: Int = 0xDC,
        val panelFoe: Int = 0xE4,
        /** The word that leads to the controller ([chained], with [battleUiPath]), wherever the heap put it: [battleUi] is
         * only where most battles have it (the rival's sat 0x1DDF0 past it, a double battle's 0x73500). 0 = not known. */
        val battleUiRoot: Int = 0,
        val battleUiPath: IntArray? = null,
        /** Where [battleUi] holds the battle bag's own screen while it's up (a heap pointer, zero once it closes), 0 = not
         * mapped: the bag's 1 at +0x10 is left set after the bag closes ([battleInput]). */
        val bagUiAt: Int = 0,
        /** Where [battleUi] holds the touch screen's other screens of a battle while one is up (heap pointers, zero
         * otherwise; [battleInput] reads them as the party, so the touch screen floats in for them): see [XY_SCREENS]. */
        val screensAt: IntArray = IntArray(0),
        /** Sun / Moon's battle instead of [battleUi] ([battleInputSm]): a byte for the menu up ([battleMenu]: 5 the
         * command menu, 2 the moves, 1 the bag or the party, 3 a turn playing, 0 out of battle), a byte telling the
         * bag (3) from the party (2) ([battleSubmenu]), and words pointing at the player's and the foe's battler
         * records ([battlerPlayer] / [battlerFoe]). */
        val battleMenu: Int = 0,
        val battleSubmenu: Int = 0,
        /** [battleMenu] / [battleSubmenu] as roots with these paths ([chained]), where the bytes move with the heap. */
        val battleMenuPath: IntArray? = null,
        val battleSubmenuPath: IntArray? = null,
        /** Sun / Moon, from [battleMenu]: the word pointing at the battler the game is asking (X / ORAS: [panelPlayer]'s). */
        val battleAskingPath: IntArray? = null,
        /** Sun / Moon, from [battleMenu]: the battle scene's four places, 12 bytes each from its battler's record (0 = nobody
         * stands there): the player's first and second, the foe's second and first ([battlerRecords]' `places`). */
        val battlePlacesPath: IntArray? = null,
        val battlerPlayer: Int = 0,
        val battlerFoe: Int = 0,
        /** Sun / Moon: the player's live world position (floats x, y, z), for the Town Map's pin ([SmTownMap]). */
        val playerPos: Int = 0,
        val playerPosPath: IntArray? = null,
        /** Where a battler's four moves start in its record ([battleMon]): X / ORAS +0x116, Sun / Moon +0x1FC. */
        val battleMovesAt: Int = 0x116,
        /** The field camera ([Camera]); null where it isn't mapped (no ZOOM or free camera there). */
        val camera: Camera? = null,
        /** MyStatus' language byte (X / ORAS +0x2D, Sun / Moon +0x35). */
        val languageAt: Int = 0x2D,
        /** MyStatus' trainer name, UTF-16 (X / ORAS +0x48, Sun / Moon +0x38). */
        val nameAt: Int = 0x48,
        /** The save's other blocks in memory ([SaveBlocks]); null = not mapped (no money, badges or Pokédex counts). */
        val save: SaveBlocks? = null,
        /** The bag's entries: Gen 6's u16 item + u16 count, or Gen 7's u32 (item 10 bits, count the next 10). */
        val bagGen7: Boolean = false,
        /** The field's and the battle's modules ([sceneOf]): X / ORAS "DllField" / "DllBattle", Sun / Moon "FieldRo" /
         * "Battle". */
        val fieldModule: String = "DllField",
        val battleModule: String = "DllBattle",
        /** The title's / start's modules: no screen of the game's own. */
        val notScreens: Set<String> = NOT_SCREENS,
        /** Field modules that wait on the touch screen alone ([FIELD_TOUCH]). */
        val fieldTouch: Set<String> = FIELD_TOUCH,
        /** Sun / Moon: a byte that's non-zero while the X menu is open (instead of [fieldMenuRoot]'s object). It's set
         * under a text box too, so it counts only while [fieldHold] isn't. */
        val fieldMenuWord: Int = 0,
        /** [fieldHold]'s bits that mean held (X / ORAS [FIELD_HELD]), when [fieldHoldFrom] is 0. */
        val fieldHoldMask: Int = FIELD_HELD,
        /** Sun / Moon: [fieldHold]'s byte from this value up means held ([holdsField]): 2 free, 3 a text box, 4 a yes / no
         * question (bit 0 alone let the HUD back over the question: the RP6, 2026-12-06). */
        val fieldHoldFrom: Int = 0,
        /** Sun / Moon: [fieldMenuWord] and [fieldHold] are roots, not the bytes ([chained]): their objects move with the
         * heap from save to save, so the pointers are followed each read. */
        val fieldMenuPath: IntArray? = null,
        val fieldHoldPath: IntArray? = null,
        /** A battler's record: the word into the battle's table of parties ([foeSide]) at this offset, which points this far
         * past the table's start (X / ORAS +0x210 and 0x74, Sun / Moon +0x2F8 and 0xD4). */
        val recordBattle: Int = RECORD_BATTLE,
        val battleBack: Int = 0x74,
        /** A battle's Pokémon object ([paramMon]): its party stats where the word at this offset points, encrypted on their
         * own (Sun / Moon +8, the 0x1C bytes after the record in a party record); -1 = after its record, [partyStatsAt]
         * from the record's start, as X / ORAS keep them. */
        val paramStatsAt: Int = -1,
        /** The foe's own record, its party and wild or trainer are read in this game's battles ([foeSide]). */
        val foeRecords: Boolean = battleUi != 0,
        /** A battler's record: its stats as the battle has them (u16 Attack, Defense, Sp. Atk, Sp. Def, Speed) at this
         * offset and its seven stat stages at [recordStagesAt] (bytes, 6 = none: those five, accuracy, evasion); 0 = not
         * read. */
        val recordStatsAt: Int = 0,
        /** Where [recordStatsAt]'s stages are: Sun / Moon 0x10 after the stats, X / ORAS 0xE. */
        val recordStagesAt: Int = if (recordStatsAt != 0) recordStatsAt + 0x10 else 0,
        /** How far the save's data sits from this table's addresses ([moved]): not 0 in a game with an update installed. */
        val shift: Int = 0,
    ) {
        /** [zone] is the save's own copy, beside the bag (X / Y, Omega Ruby / Alpha Sapphire); Sun / Moon's is a live one far off. */
        private val zoneInSave: Boolean get() = zone in bag - 0x1000..bag

        /** The same game with its save's data [by] bytes further on (an update's code is longer: X's 1.5, which X Legacy is
         * built on, keeps the party, MyStatus, the bag, the zone and the hold word 0x10 past X's, the field's root and the
         * camera where they were). [module]: the static module's header there. */
        fun moved(by: Int, module: Int): Config = copy(
            party = party + by, myStatus = myStatus + by, bag = bag + by, zone = if (zoneInSave) zone + by else zone, staticModule = module,
            fieldHold = if (fieldHold != 0 && fieldHoldPath == null) fieldHold + by else fieldHold, shift = shift + by,
        )
    }

    /** How far [findShift] looks each way, and [findModule] in pages. */
    const val SHIFT_SEARCH = 0x4000
    private const val MODULE_PAGES = 0x40
    private const val CRO_MAGIC = 0x304F5243 // "CRO0"

    private fun plausible(m: Mon) = m.species in 1..MAX_SPECIES && m.level in 1..100 && m.maxHp in 1..999 && m.hp <= m.maxHp
    private const val MAX_SPECIES = 807
    /** 1 Japanese ... 5 German, 7 Spanish, 8 Korean, 9 / 10 Chinese; 6 is none. */
    private fun languageOk(l: Int) = l in 1..10 && l != 6

    /**
     * Where a game's save data really is, as a distance from [c]'s addresses: a game with an update installed keeps it a little
     * further on, so X / Y 1.5 and Omega Ruby / Alpha Sapphire 1.4 stayed on LOADING (Discord, 2026-12-07). The nearest
     * distance where the party's first record decrypts to a Pokémon (its 16-bit checksum) and, the same distance on, MyStatus
     * has a language and a trainer's name; null while no save is loaded.
     */
    fun findShift(c: Config, memory: Memory): Int? {
        val span = SHIFT_SEARCH
        val recordEnd = c.partyStatsAt + PARTY_SIZE - STORED_SIZE
        val party = memory.read(c.party - span, 2 * span + recordEnd)?.takeIf { it.size == 2 * span + recordEnd } ?: return null
        val status = memory.read(c.myStatus - span, 2 * span + 0x170)?.takeIf { it.size == 2 * span + 0x170 } ?: return null
        val p = ByteBuffer.wrap(party).order(ByteOrder.LITTLE_ENDIAN)
        fun fits(by: Int): Boolean {
            val at = span + by
            if (p.getInt(at) == 0 || p.getShort(at + 4).toInt() != 0 || !languageOk(status[at + c.languageAt].toInt() and 0xFF)) return false
            val name = String(status, at + c.nameAt, 26, Charsets.UTF_16LE).substringBefore('\u0000')
            if (name.length !in 1..12 || name.any { it.isISOControl() || it.isSurrogate() || it.code >= 0xE000 && it.code < 0xFF00 }) return false
            val raw = ByteArray(PARTY_SIZE)
            System.arraycopy(party, at, raw, 0, STORED_SIZE)
            System.arraycopy(party, at + c.partyStatsAt, raw, STORED_SIZE, PARTY_SIZE - STORED_SIZE)
            return decode(raw)?.let(::plausible) == true
        }
        for (d in 0 until span step 4) {
            if (fits(d)) return d
            if (d != 0 && fits(-d)) return -d
        }
        return null
    }

    /** [c]'s game with its data [by] further on and its static module at [module]: X / Y 1.5 is the code X Legacy is built on,
     * so that table, battle controller and all; any other, [c] [Config.moved]. */
    fun updated(c: Config, by: Int, module: Int): Config = when {
        by == 0 && module == c.staticModule -> c
        c.party == POKEMON_X_USA.party && by == POKEMON_X_LEGACY.party - POKEMON_X_USA.party ->
            if (module == c.staticModule) POKEMON_X_LEGACY else POKEMON_X_LEGACY.copy(staticModule = module)
        else -> c.moved(by, module)
    }

    /** The static module's header near [c]'s (a longer code moves it by whole pages): the nearest page with a module's magic. */
    fun findModule(c: Config, memory: Memory): Int? {
        fun at(page: Int) = memory.read(c.staticModule + page * 0x1000 + 0x80, 4)?.takeIf { it.size == 4 && word(it, 0) == CRO_MAGIC } != null
        for (k in 0..MODULE_PAGES) {
            if (at(k)) return c.staticModule + k * 0x1000
            if (k != 0 && at(-k)) return c.staticModule - k * 0x1000
        }
        return null
    }

    class Pocket(val offset: Int, val capacity: Int, val companionPocket: Int)

    /** The address [path] leads to from [root] ([readWord] reads the game's memory): the word at [root], then for each
     * offset but the last the word that far into the last object, and the last offset added; [root] itself without a
     * path. Null where a pointer isn't one into the heap. */
    fun chained(root: Int, path: IntArray?, readWord: (Int) -> Int?): Int? {
        if (path == null || path.isEmpty()) return root
        var a = readWord(root) ?: return null
        for (off in path.dropLast(1)) {
            if (!inHeap(a)) return null
            a = readWord(a + off) ?: return null
        }
        return if (inHeap(a)) a + path.last() else null
    }

    /**
     * Where a game keeps its field camera's settings and how: the word at [root] is an object, then each of [path]
     * is the next pointer's offset in the last, and the settings sit [setupAt] past the last object. In them the
     * pitch (negative = looking down), the yaw and the distance at their offsets, in degrees or [radians]. Written
     * there, a value sticks and the camera follows. [turnsPad]: the game walks the tile grid as it was (X / Y,
     * Omega Ruby / Alpha Sapphire), so the circle pad is turned with the camera; Sun / Moon turn it themselves.
     */
    class Camera(
        val root: Int,
        val path: IntArray,
        val setupAt: Int,
        val pitch: Int,
        val yaw: Int,
        val distance: Int,
        val radians: Boolean = false,
        val turnsPad: Boolean = true,
    )

    /** Modules a battle loads that are the touch screen's own: the nickname keyboard after a catch (DllStrInput, Pokemon Y
     * headless: loaded beside DllBattle, so the scene read as the battle and the keyboard never showed on one screen, a
     * player's report on 1.7.0 beta 2), and Omega Ruby / Alpha Sapphire's contests (DllContestCommon beside DllBattle, their
     * stages drawn by it: the camera button and the appeal's moves; Omega Ruby headless, 2026-12-20). */
    val BATTLE_SCREENS = setOf("DllStrInput", "DllContestCommon")

    /**
     * X / Y's battle screens of the touch screen besides the bag and the party, each a heap pointer in the controller
     * ([Config.screensAt]) while it's up and zero once it closes; none sets the party's 2 at +0x10, so on one screen
     * nothing floated in and the player was stuck (Discord, Pokemon Y on a Retroid Pocket Nova). Pokemon Y headless,
     * 2026-12-06 (n3ds_dump, a wild battle on Route 2): +0x1C0 the two big buttons (USE NEXT POKéMON / RUN after a
     * faint, FORGET / KEEP OLD MOVES on a level up), +0x114 the party a fainted Pokemon's place is picked from (its
     * SWITCH page too; the command menu's own party leaves it zero), +0x1F0 the move to forget's list and its page.
     * All zero at the command menu, the move list, the bag, the party and through a turn.
     */
    val XY_SCREENS = intArrayOf(0x114, 0x1C0, 0x1F0)

    /**
     * Omega Ruby / Alpha Sapphire's, each 4 bytes past X / Y's, as the bag's own (+0x174). Without them the touch screen
     * never came in to forget a move or after a faint (Discord, 1.7.2 beta 4). Omega Ruby headless, 2026-12-20 (n3ds_dump,
     * wild battles on Route 110, the lead's record edited in memory): the two buttons of both questions at +0x1C4, the
     * fainted one's party at +0x118, the move list and a move's page at +0x1F4, each zero once it closed and at the command
     * menu, the moves and its party.
     */
    val ORAS_SCREENS = intArrayOf(0x118, 0x1C4, 0x1F4)

    /** The modules that are the title and the start menu, and the field's: a screen is any other. */
    val NOT_SCREENS = setOf("DllTitle", "DllBackGround", "DllSequence", "DllStartMenu")

    /** Field modules that wait on the touch screen alone, the top screen dimmed: MENU too. Save's "save the game?" with
     * its Yes / No (the X menu's marker is cleared meanwhile), and START's PSS menu and its pages (headless, 2026-11-15:
     * START loads DllPssMainMenu beside the field; the cart's other DllPss* are its pages). Not DllPssMessageWindow:
     * the PSS's notes ride along on the plain field. */
    val FIELD_TOUCH = setOf(
        "DllReport", "DllPssMainMenu", "DllPssCharaMenu", "DllPssConfig", "DllPssFavorite", "DllPssIconSelect",
        "DllPssPlaySelect", "DllPssRuleSelect", "DllPssAssistPower",
    )


    /** X / Y's save blocks from the bag's base (the Legacy hacks keep them, 0x10 later with their bag). The keep-away
     * spray's steps: headless, 2026-12-15 (X, a Max Repel used in a Pokemon Center): a byte 0 -> 250 with the spray's item
     * id in the word before it, 248 after two steps; one byte, as Omega Ruby's (set to 0x0103 it wore off at 0x0100). */
    val XY_SAVE = SaveBlocks(playTime = 0x1170, misc = 0x3540, zukan = 0x1377C, eventWork = 0x13274, box = 0x1F064, boxLayout = 0x3684, hallOfFame = 0x170A0, repel = 0x160D6)

    /**
     * X / Y and Omega Ruby / Alpha Sapphire: where the battle's controller is ([Config.battleUiRoot]): the heap's object
     * the word here points at, the battle's touch screen at its +0x264, the controller at that one's +0x7C. Headless,
     * 2026-12-15: the same in X's trainer's, rival's and double battle, X Legacy's wild one and Omega Ruby's double
     * battle, whose controllers sat as far as 0x73500 apart.
     */
    private const val BATTLE_ROOT = 0x08000158
    private val BATTLE_PATH = intArrayOf(0x264, 0x7C)

    /** Pokemon X (USA). */

    val POKEMON_X_USA = Config(
        party = 0x08CE1CE8,
        partyStride = 0x1E4,
        partyStatsAt = 0x158,
        myStatus = 0x08C79C2C,
        bag = 0x08C67154,
        zone = 0x08C6709E,
        pockets = listOf(
            Pocket(0x400, 400, com.pokedaisy.app.companion.data.POCKET_ITEMS),
            Pocket(0xA40, 96, com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS),
            Pocket(0xBC0, 106, com.pokedaisy.app.companion.data.POCKET_TM_HM),
            Pocket(0xD68, 64, com.pokedaisy.app.companion.data.POCKET_MEDICINE),
            Pocket(0xE68, 64, com.pokedaisy.app.companion.data.POCKET_BERRIES),
        ),
        staticModule = 0x012B6000,
        fieldMenuRoot = 0x08C54044,
        fieldHold = 0x08D03400,
        battleUi = 0x08515980,
        battleUiRoot = BATTLE_ROOT,
        battleUiPath = BATTLE_PATH,
        // A battler's stats and stages, at Omega Ruby's places (headless, 2026-12-15: a wild battle on Route 2 dumped before
        // and after both sides' Growl: the Attack byte at +0x104 6 -> 5 on each).
        recordStatsAt = 0xF6,
        recordStagesAt = 0x104,
        // Pokemon Y headless, 2026-12-02 (n3ds_dump, New 3DS mode): +0x170 to +0x17C heap pointers with the bag up, zero
        // at the command menu and from the moment a Poke Ball is thrown (the bag's 1 at +0x10 stays through the catch).
        bagUiAt = 0x170,
        screensAt = XY_SCREENS,
        camera = Camera(root = 0x08C54044, path = intArrayOf(0xD8, 0x21C, 0xB0C), setupAt = CAMERA_SETUP, pitch = 0x4, yaw = 0x8, distance = CAMERA_DISTANCE),
        // Headless, 2026-12-04: every block of the player's save file looked up in a dump of X on the field with it
        // (PlayTime 0x08C682C4, Misc 0x08C6A694, the boxes' layout 0x08C6A7D8, EventWork 0x08C7A3C8, Zukan 0x08C7A8D0, the boxes 0x08C861B8, each
        // found once and whole; 9,999,999 money, eight badges, 651:50, 721 caught as the file says).
        save = XY_SAVE,
    )

    /**
     * X Legacy / Y Legacy v1.0 (the games PATCH A ROM builds, [XyLegacyPatch]): X's update 1.5 code with the hack's
     * changes, so its code is longer (the static module's header 0x4000 later) and the save's blocks sit 0x10 later.
     * Headless, 2026-11-28: vanilla X and X Legacy booted on one save and dumped on the same spot. The party's first
     * record, MyStatus (the same name at +0x48), the key items pocket and the zone were each found once in X Legacy's
     * memory, 0x10 past X's; the hold word reads X's 0x3D1 on the field there; the field object's root is X's address
     * with X's pointer, and the camera's chain from it ends on the same settings.
     * The battle's controller is 0x180 past X's (a wild battle on Route 2, headless: found from the battlers' records
     * and the panel pointing at them; +0x17 1 at the command menu and 2 at the moves, the bag's 1 at +0x10, the
     * player's moves and PP at +0x116, each as X's).
     */
    val POKEMON_X_LEGACY = Config(
        party = POKEMON_X_USA.party + 0x10,
        partyStride = POKEMON_X_USA.partyStride,
        partyStatsAt = POKEMON_X_USA.partyStatsAt,
        myStatus = POKEMON_X_USA.myStatus + 0x10,
        bag = POKEMON_X_USA.bag + 0x10,
        zone = POKEMON_X_USA.zone + 0x10,
        pockets = POKEMON_X_USA.pockets,
        save = XY_SAVE,
        staticModule = 0x012BA000,
        fieldMenuRoot = POKEMON_X_USA.fieldMenuRoot,
        fieldHold = POKEMON_X_USA.fieldHold + 0x10,
        battleUi = 0x08515B00,
        battleUiRoot = POKEMON_X_USA.battleUiRoot,
        battleUiPath = POKEMON_X_USA.battleUiPath,
        recordStatsAt = POKEMON_X_USA.recordStatsAt,
        recordStagesAt = POKEMON_X_USA.recordStagesAt,
        bagUiAt = POKEMON_X_USA.bagUiAt,
        screensAt = POKEMON_X_USA.screensAt,
        camera = POKEMON_X_USA.camera,
    )

    /**
     * Omega Ruby / Alpha Sapphire's bag: two machines more than X / Y, so medicine and Berries start 8 bytes later (read off
     * four save files, 2026-12-19). At X's places TAKE put a Potion in the last machine's slot, and the game listed it under
     * TMs & HMs ([N3dsBag.tidy] puts those back); the companion's bag was empty of both.
     */
    private val ORAS_POCKETS = listOf(
        Pocket(0x400, 400, com.pokedaisy.app.companion.data.POCKET_ITEMS),
        Pocket(0xA40, 96, com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS),
        Pocket(0xBC0, 108, com.pokedaisy.app.companion.data.POCKET_TM_HM),
        Pocket(0xD70, 64, com.pokedaisy.app.companion.data.POCKET_MEDICINE),
        Pocket(0xE70, 64, com.pokedaisy.app.companion.data.POCKET_BERRIES),
    )

    /**
     * Omega Ruby / Alpha Sapphire (USA, Rev 2 carts): X's structures at their own addresses, the same in both (headless,
     * 2026-11-17, n3ds_dump on the players' saves: an Omega Ruby one in Slateport's Pokemon Center, an Alpha Sapphire one
     * in Littleroot). The live party (Azelf Lv100 219 / 300 HP decoded with its stats at +0x158, as X's), the bag's five
     * pockets ([ORAS_POCKETS]), MyStatus (the name at +0x48), the save's situation (the zone at +2, then the
     * coordinates). The X menu: the field object's root at 0x08C57660, its menu pointer at +0x4C (X's +0x40) with the
     * byte at +0x24 that's 1 while it's open (menu open / closed dumps). The hold word reads 0x3D1 on the field and 0x3D3
     * with the menu up, as X's.
     * The zone: the save's situation (0x08C6B89E) keeps the place of the last save; the live one is 0x08C6A7B2 (Alpha
     * Sapphire walked out of a Littleroot house, 224, into the town, 6, and up Route 101, 23).
     * The battle's controller is X's at 0x0852FCF0 (Alpha Sapphire, a wild battle on Route 101: +0x17 1 at the command
     * menu, 2 at the moves, the bag's 1 at +0x10; the foe's record Zigzagoon Lv2 14 / 14 with Tackle / Growl, as X's).
     * The camera: the field object +0xE8, +0x5C, +0xAF8 = X's controller, its setup at +0x64 (pitch -40.74, FOV 30;
     * a distance and a yaw written there moved the camera).
     */
    val POKEMON_ORAS_USA = Config(
        party = 0x08CF727C,
        partyStride = 0x1E4,
        partyStatsAt = 0x158,
        myStatus = 0x08C7D350,
        bag = 0x08C6A880,
        zone = 0x08C6A7B2,
        pockets = ORAS_POCKETS,
        // Headless, 2026-12-04: an Omega Ruby save's blocks looked up in a dump of the game on the field with it (PlayTime
        // 0x08C6B9F8, Misc 0x08C6DDC8, EventWork 0x08C7DAEC, Zukan 0x08C7DFF4, the boxes 0x08C9A144; 9,999,999 money,
        // eight badges and 140:49 read back from memory).
        save = SaveBlocks(playTime = 0x1178, misc = 0x3548, zukan = 0x13774, eventWork = 0x1326C, box = 0x2F8C4, boxLayout = 0x367C, hallOfFame = 0x17BC8, repel = 0x16BFE),
        staticModule = 0x01307000,
        fieldMenuRoot = 0x08C57660,
        fieldMenuOffset = 0x4C,
        fieldHold = 0x08D1E3FC,
        battleUi = 0x0852FCF0,
        battleUiRoot = BATTLE_ROOT,
        battleUiPath = BATTLE_PATH,
        bagUiAt = 0x174,
        screensAt = ORAS_SCREENS,
        // A battler's stats and stages (headless, 2026-12-15: an Omega Ruby wild battle on Route 110 dumped before and
        // after the player's Nasty Plot and the foe's Howl: the Sp. Atk byte at +0x106 6 -> 8, the Attack one at +0x104
        // 6 -> 7; Azelf Lv100's 245 / 159 / 382 / 212 / 248 and Electrike Lv10's 17 / 13 / 17 / 13 / 21 at +0xF6, after
        // the species at +0xF4).
        recordStatsAt = 0xF6,
        recordStagesAt = 0x104,
        camera = Camera(
            root = 0x08C57660, path = intArrayOf(0xE8, 0x5C, 0xAF8), setupAt = CAMERA_SETUP,
            pitch = 0x4, yaw = 0x8, distance = CAMERA_DISTANCE,
        ),
    )

    /**
     * Sun / Moon (USA): Gen 7's game keeps its heap at 0x30000000 up (headless, 2026-11-17, n3ds_dump on a Moon save in
     * Seafolk Village's Pokemon Center; Sun's saves crashed the Mac's software renderer as the field loaded). The live
     * party is X's shape (0x1E4 a slot, the stats at +0x158: Mimikyu Lv100 251 / 251 decoded); the save's blocks packed
     * as X's: the bag at the save's own offset 0 (six pockets of u32 entries, PKHeX's MyItem7SM: items 430, key items
     * 184, TMs 108, medicine 64, berries 72, Z-Crystals 30), MyStatus (the language at +0x35, the name at +0x38), the
     * situation (the zone at +2, 263 = Seafolk Village). The X menu: 0x083FE170 holds a pointer while it's open, 0 on
     * the field (open / closed dumps). The modules have no "Dll": FieldRo the field, Battle the battle.
     */
    val POKEMON_SM_USA = Config(
        party = 0x34195E10,
        partyStride = 0x1E4,
        partyStatsAt = 0x158,
        myStatus = 0x330D67D0,
        bag = 0x330D5934,
        // The live zone (the save's situation at 0x330D6736 keeps the last save's place): 263 in the Moon save's dumps,
        // 77 / 134 walking out of / into Heahea City's Pokemon Center in Sun's.
        zone = 0x300019AC,
        nameAt = 0x38,
        // Headless, 2026-12-04: a Moon save's blocks looked up in a dump of Moon on the field with it (the Pokédex
        // 0x330D7CC0, Misc 0x330D8FBC with the money at +4, the boxes' layout 0x330D924C, the 32 boxes 0x330D9838, the
        // play time 0x3311558C). No badges in Alola. The event flags follow the party's copy (0x330D6EB8, not checked).
        save = SaveBlocks(
            playTime = 0x3FC58, misc = 0x3688, moneyAt = 0x4, badgesAt = -1,
            zukan = 0x238C, ownedAt = 0x88, seenAt = 0xF0, seenBytes = 0x8C, species = 807,
            eventWork = 0x1584, box = 0x3F04,
            boxLayout = 0x3918, boxCount = 32, layoutSize = 0x5E6, wallpapersAt = 0x5C0, currentBoxAt = 0x5E3,
            // Headless, 2026-12-15 (a Sun save outside Heahea's Pokemon Center, a Max Repel used): a u16 0 -> 500, then 494
            // after a few steps, Ultra Sun's count 0xC0 earlier.
            repel = 0x1F64, repelPerStep = 2, repelMax = 0xFFFF,
        ),
        pockets = listOf(
            Pocket(0x000, 430, com.pokedaisy.app.companion.data.POCKET_ITEMS),
            Pocket(0x6B8, 184, com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS),
            Pocket(0x998, 108, com.pokedaisy.app.companion.data.POCKET_TM_HM),
            Pocket(0xB48, 64, com.pokedaisy.app.companion.data.POCKET_MEDICINE),
            Pocket(0xC48, 72, com.pokedaisy.app.companion.data.POCKET_BERRIES),
            Pocket(0xD68, 30, com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS),
        ),
        staticModule = 0x00869000,
        // The X menu's byte: in the field object the camera's in ([0x300002A0] +0x2A8, then +0x235): 1 while the menu
        // or Save's question is up, 0 on the field. First found at a fixed 0x30004D1D in the Moon save; Sun's own save
        // has it elsewhere (0x300064AD), so the chain, which reads the same on every dump of both saves.
        fieldMenuWord = 0x300002A0,
        fieldMenuPath = intArrayOf(0x2A8, 0x235),
        // The hold byte ([0x30001A9C] +0x7C, then +0x14C; the Moon save's 0x300046C8): 2 on the field and in the X menu,
        // 3 with a text box up (Sun, the Ride Pokemon's "can't call it here" box twice, field / box / field / box
        // dumps), 4 with a yes / no question (the nurse's, on the RP6); the menu byte above is 1 under both as well.
        fieldHold = 0x30001A9C,
        fieldHoldPath = intArrayOf(0x7C, 0x14C),
        fieldHoldFrom = 3,
        languageAt = 0x35,
        bagGen7 = true,
        fieldModule = "FieldRo",
        battleModule = "Battle",
        // The field camera (Sun, headless, 2026-11-17: Heahea City at night and in its Pokemon Center; the same chain on
        // every Moon dump): its controller (outdoors 0x300065EC, indoors 0x30004E5C) holds the pitch (radians) at
        // +0x10, the yaw at +0x14 and the distance at +0x20 (756.8 = the camera's distance from its target, -0.613 =
        // its -35.1 degrees); written there, the camera pulled back, turned and tilted. The game walks relative to
        // the yaw by itself (turned 0.8, DOWN walked diagonally).
        camera = Camera(
            root = 0x300002A0, path = intArrayOf(0x2A8), setupAt = 0x374,
            pitch = 0x10, yaw = 0x14, distance = 0x20, radians = true, turnsPad = false,
        ),
        notScreens = setOf("Title", "TitleMenu", "Background", "SequencePlayer", "LangSelect", "HeroSelect", "Object", "FieldMenu"),
        fieldTouch = emptySet(),
        // The battle (Sun, headless, two wild battles on Route 4 - a Grubbin, an Alolan Rattata - each at the command
        // menu, the moves, back, the cursor moved, the bag, the party and mid-turn): the same bytes in both.
        // The bytes sat at 0x3003D508 / 0x302E13E0 in both battles; read through the heap's fixed start
        // ([0x30000380] +0x1D0, +0xC08 and +0x1B8, +0x170: the same in every dump of both) since the X menu's moved
        // between saves.
        battleMenu = 0x30000380,
        battleMenuPath = intArrayOf(0x1D0, 0xC08),
        battleSubmenu = 0x30000380,
        battleSubmenuPath = intArrayOf(0x1B8, 0x170),
        battleAskingPath = intArrayOf(0x1D0, 0x10),
        battlePlacesPath = intArrayOf(0x1B8, 0x140, 0x1C4, 0x310),
        battlerPlayer = 0x30000404,
        battlerFoe = 0x30000420,
        battleMovesAt = 0x1FC,
        // The foe's own record and its party (Ultra Sun, headless, 2026-12-14: a wild Tapu Koko at the command menu): the
        // battler's record +0 is its Pokémon object as X's, whose +4 is its record and +8 its party stats apart (level 60,
        // 172 / 172); the record's +0x2F8 points 0xD4 past the battle's table, the player's party list then the foe's
        // (six objects, the count at +0x18). Moon reads the same (a wild Gumshoos in Poni Wilds' grass, the same day); a
        // trainer's battle not seen yet ([foeSide] reads nothing unless the record's checksum and species hold).
        recordBattle = 0x2F8,
        battleBack = 0xD4,
        paramStatsAt = 8,
        foeRecords = true,
        recordStatsAt = 0x1DA,
        // The field camera's target, the player's position a few units ahead ([0x300002A0] +0x2A8, +0x3A4 = the camera's
        // object, its target at +0x68): Sun's own save had the player's own copy at 0x30001B2C, the Moon save 0x18 lower,
        // so the camera's chain, which both read. Indoors it's the room's own: read only on the island's main world.
        playerPos = 0x300002A0,
        playerPosPath = intArrayOf(0x2A8, 0x3A4, 0x68),
    )

    /**
     * Ultra Sun / Ultra Moon (the US and Europe carts, one title id each): Sun / Moon's engine, its heap again from
     * 0x30000000, its structures at their own addresses (headless, 2026-12-13, n3ds_dump on a player's Ultra Sun save,
     * standing on Poni's stairs). Each block of the save file found once and whole in a dump of the field (the bag at
     * 0x33011934, the rest from it), the live party Sun / Moon's shape (0x1E4 a slot), MyStatus the name at +0x38 and the
     * language at +0x35; 2,707,258 money, 40:20 played, 399 caught and the box names read back from memory.
     * The bag is seven pockets (PKHeX's MyItem7USUM): items 427, key items 198, TMs 108, medicine 60, berries 67,
     * Z-Crystals 35 and the Roto powers 11 (both shown with the key items, as Sun / Moon's Z-Crystals).
     * The field object's root is Sun / Moon's ([0x300002A0] +0x2A8): the X menu's byte +0x239 (0 on the field, 1 with
     * the menu open: field / menu / field dumps), the camera's setup +0x378 (pitch -0.534 rad, yaw, distance 842.1 at
     * +0x10 / +0x14 / +0x20; a distance written there pulled the camera back and stayed). The hold byte's root is Sun /
     * Moon's + 0x20, its path theirs. Checked again on a second save (Sean's, in Poni Grove): the zone (267), party,
     * MyStatus, both chains and the camera (pitch -0.62, distance 973.9) read the same way.
     */
    val POKEMON_USUM = Config(
        party = 0x33F7FA44,
        partyStride = 0x1E4,
        partyStatsAt = 0x158,
        myStatus = 0x33012818,
        bag = 0x33011934,
        // The live zone (the save's situation at bag +0xE48 keeps the last save's place): 280 on Poni's stairs.
        zone = 0x300019CC,
        nameAt = 0x38,
        save = SaveBlocks(
            playTime = 0x3FED0, misc = 0x38D8, moneyAt = 0x4, badgesAt = -1,
            zukan = 0x23D4, ownedAt = 0x88, seenAt = 0xF0, seenBytes = 0x8C, species = 807,
            eventWork = 0x15D0, box = 0x417C,
            boxLayout = 0x3B90, boxCount = 32, layoutSize = 0x5E6, wallpapersAt = 0x5C0, currentBoxAt = 0x5E3,
            // Headless, 2026-12-15 (the player's Ultra Sun save, a Max Repel used in the bedroom): a u16 0 -> 500, then 495
            // and 485 as the player walked; the last spray's item id at bag +0x200A (a Super Repel's before, the Max Repel's).
            repel = 0x2024, repelPerStep = 2, repelMax = 0xFFFF,
        ),
        pockets = listOf(
            Pocket(0x000, 427, com.pokedaisy.app.companion.data.POCKET_ITEMS),
            Pocket(0x6AC, 198, com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS),
            Pocket(0x9C4, 108, com.pokedaisy.app.companion.data.POCKET_TM_HM),
            Pocket(0xB74, 60, com.pokedaisy.app.companion.data.POCKET_MEDICINE),
            Pocket(0xC64, 67, com.pokedaisy.app.companion.data.POCKET_BERRIES),
            Pocket(0xD70, 35, com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS),
            Pocket(0xDFC, 11, com.pokedaisy.app.companion.data.POCKET_KEY_ITEMS),
        ),
        staticModule = 0x008B2000,
        fieldMenuWord = 0x300002A0,
        fieldMenuPath = intArrayOf(0x2A8, 0x239),
        fieldHold = 0x30001ABC,
        fieldHoldPath = intArrayOf(0x7C, 0x14C),
        fieldHoldFrom = 3,
        languageAt = 0x35,
        bagGen7 = true,
        fieldModule = "FieldRo",
        battleModule = "Battle",
        camera = Camera(
            root = 0x300002A0, path = intArrayOf(0x2A8), setupAt = 0x378,
            pitch = 0x10, yaw = 0x14, distance = 0x20, radians = true, turnsPad = false,
        ),
        notScreens = POKEMON_SM_USA.notScreens,
        fieldTouch = emptySet(),
        // Sun / Moon's battle, at the same addresses: checked in a dump of each menu of an Ultra Sun wild battle (the
        // command menu 5, the moves 2, the bag 1 / 3, the party 1 / 2; both battlers' species, HP and moves).
        battleMenu = 0x30000380,
        battleMenuPath = intArrayOf(0x1D0, 0xC08),
        battleSubmenu = 0x30000380,
        battleSubmenuPath = intArrayOf(0x1B8, 0x170),
        battleAskingPath = intArrayOf(0x1D0, 0x10),
        // (Sun / Moon's, 8 further into the last object: Ultra Sun's Tapu Koko battle, headless, 2026-12-15.)
        battlePlacesPath = intArrayOf(0x1B8, 0x140, 0x1C4, 0x318),
        battlerPlayer = 0x30000404,
        battlerFoe = 0x30000420,
        battleMovesAt = 0x1FC,
        // The foe's own record and its party (Ultra Sun, headless, 2026-12-14: a wild Tapu Koko at the command menu): the
        // battler's record +0 is its Pokémon object as X's, whose +4 is its record and +8 its party stats apart (level 60,
        // 172 / 172); the record's +0x2F8 points 0xD4 past the battle's table, the player's party list then the foe's
        // (six objects, the count at +0x18). Moon reads the same (a wild Gumshoos in Poni Wilds' grass, the same day); a
        // trainer's battle not seen yet ([foeSide] reads nothing unless the record's checksum and species hold).
        recordBattle = 0x2F8,
        battleBack = 0xD4,
        paramStatsAt = 8,
        foeRecords = true,
        recordStatsAt = 0x1DA,
        // The player's own position (x, y, z): its object moves with the save (0x30001B20 in the player's save, 8 later in
        // another), the word at 0x3000087C points at it in both. (The camera's target pointer, Sun / Moon's way, was
        // empty in the second save.)
        playerPos = 0x3000087C,
        playerPosPath = intArrayOf(0xC),
    )

    /** What the game's two screens show, for where the touch screen goes ([sceneOf]). */
    enum class Scene {
        /** The field, the touch screen its own (PSS): nothing to touch there that buttons can't do. */
        FIELD,
        /** The field's X menu: on the touch screen alone, the top screen still the field. */
        MENU,
        /** A screen of its own (party, bag...): both screens matter. */
        SCREEN,
        /** A battle: full size, the app's strip for its commands, the game's bag / party floating in. */
        BATTLE,
    }

    /**
     * The field camera's setup, from the field object ([Config.fieldMenuRoot]): +0xD8, then +0x21C (the camera system),
     * then +0xB0C (its controller), and +[CAMERA_SETUP] in that the 68 bytes the game copies into the drawn camera every
     * frame (DllField's 0x7242B4): floats target height, pitch (degrees), yaw (degrees), 0, near, far, FOV (degrees),
     * distance (+[CAMERA_DISTANCE]), ... Written there, a value sticks and the camera follows it (found headless with
     * n3ds_dump's watchw, checked live on the RP6, 2026-11-15: the controller at 0x084C0AB0 / 0x084C0D90).
     */
    val CAMERA_PATH = intArrayOf(0xD8, 0x21C, 0xB0C)
    const val CAMERA_SETUP = 0x64
    const val CAMERA_DISTANCE = 0x1C

    /** [Config.fieldHold]'s bit while the game holds the player. */
    const val FIELD_HELD = 2

    /** Whether [fieldHold]'s low byte [value] says the game holds the player ([Config.fieldHoldFrom], else [Config.fieldHoldMask]). */
    fun holdsField(c: Config, value: Int): Boolean =
        if (c.fieldHoldFrom != 0) (value and 0xFF) >= c.fieldHoldFrom else value and c.fieldHoldMask != 0

    /** What [sceneOf] reads at the field object's [Config.fieldMenuOffset]. */
    const val FIELD_MENU_BYTES = 0x28

    /**
     * The scene from the loaded modules ([N3dsNative.modules], one name a line) and the field menu's ([Config.fieldMenuRoot])
     * [FIELD_MENU_BYTES]; null while it can't tell (between two screens no module is loaded; the title): the last
     * one stands. (The field's lower-screen object's flags, tried first, also read as the menu in dialogue and on
     * every door.)
     */
    fun sceneOf(modules: String, fieldMenu: ByteArray?, c: Config = POKEMON_X_USA): Scene? {
        val names = modules.split('\n').filter { it.isNotEmpty() }
        if (names.isEmpty()) return null
        if (c.fieldModule in names) {
            if (names.any { it in c.fieldTouch }) return Scene.MENU
            if (c.fieldMenuWord != 0) {
                // Sun / Moon: one word, set while the menu is open.
                // [fieldMenu] here: the menu byte, then the hold byte (a text box sets the menu byte too).
                val open = fieldMenu != null && fieldMenu.isNotEmpty() && fieldMenu[0].toInt() != 0 &&
                    !(fieldMenu.size >= 2 && holdsField(c, fieldMenu[1].toInt()))
                return if (open) Scene.MENU else Scene.FIELD
            }
            if (fieldMenu == null || fieldMenu.size < FIELD_MENU_BYTES) return Scene.FIELD
            val open = ByteBuffer.wrap(fieldMenu).order(ByteOrder.LITTLE_ENDIAN).getInt(0) != 0 && fieldMenu[0x24].toInt() == 1
            return if (open) Scene.MENU else Scene.FIELD
        }
        // A battle whose controller isn't mapped ([Config.battleUi] 0: Omega Ruby / Alpha Sapphire, Sun / Moon so far) has
        // no battle buttons to stand for its touch screen: both screens side by side, as a screen of the game's own.
        if (c.battleModule in names) {
            if (names.any { it in BATTLE_SCREENS }) return Scene.SCREEN
            return if (c.battleUi != 0 || c.battleMenu != 0) Scene.BATTLE else Scene.SCREEN
        }
        return if (names.all { it in c.notScreens }) null else Scene.SCREEN
    }

    /** How recent an X press must be for Sun / Moon to enter the X menu from the field ([menuFromX]). */
    const val X_MENU_MS = 2000L

    /**
     * Sun / Moon's X menu read from [sceneOf] ([now]), kept only when it can be the menu: the menu's byte is set by a text
     * box and a door too, and the hold byte doesn't always say so, so on one screen the touch screen floated in while
     * talking or walking through a door (Discord, 2026-12-03: Sun on an RP5, Moon on a Retroid Nova). From the field (or a
     * battle) the menu needs the player's X within [X_MENU_MS] ([sinceX], ms); back from one of its own screens it doesn't.
     * Other games' reads stand as they are.
     */
    fun menuFromX(c: Config, from: Scene, now: Scene?, sinceX: Long): Scene? =
        if (now == Scene.MENU && c.fieldMenuWord != 0 && (from == Scene.FIELD || from == Scene.BATTLE) && sinceX > X_MENU_MS)
            Scene.FIELD else now

    // ---- battles (found on the RP6 with heap dumps, 2026-11-15: a wild battle at its command menu, its move list,
    // mid-turn, its bag and party) ----------------------------------------------------------------------------------

    /** What [battleInput] reads at [Config.battleUi] at least ([battleUiBytes] with the bag's pointer). */
    const val BATTLE_UI_BYTES = 0x18

    /** What to read at [Config.battleUi] for [battleInput] in [c]'s game. */
    fun battleUiBytes(c: Config): Int =
        maxOf(BATTLE_UI_BYTES, if (c.bagUiAt != 0) c.bagUiAt + 4 else 0, (c.screensAt.maxOrNull() ?: -4) + 4)
    /** What [battleMon] reads of a battler's record (to its last move). */
    const val BATTLE_MON_BYTES = 0x150

    /**
     * The battle's state from its touch-screen controller: +0 / +4 the command and move panels, +0xC the one up, +0x10
     * the bag (1) or the party (2) while those are open (the panels zero then; left as it was once they close), +0x17
     * 1 at the command menu, 2 at the move list, 3 at a double battle's "which target" panel, 0 otherwise. As the companion's BATTLE_INPUT_* values. The touch
     * screen's other screens ([screensAt], [XY_SCREENS]) read as the party: like it, they're the game's own, so the
     * touch screen floats in for them.
     */
    fun battleInput(ui: ByteArray?, bagUiAt: Int = 0, screensAt: IntArray = IntArray(0)): Int {
        if (ui == null || ui.size < BATTLE_UI_BYTES) return com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
        val b = ByteBuffer.wrap(ui).order(ByteOrder.LITTLE_ENDIAN)
        // The bag only while its own screen is there ([Config.bagUiAt]): its 1 stays through the turn after an item and a
        // whole catch, which floated the touch screen in after a Poke Ball was thrown (a player's report, 1.7.0 beta 2).
        fun bagUp() = bagUiAt == 0 || (ui.size >= bagUiAt + 4 && inHeap(b.getInt(bagUiAt)))
        fun screenUp() = screensAt.any { ui.size >= it + 4 && inHeap(b.getInt(it)) }
        return when (ui[0x17].toInt()) {
            1 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
            2 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
            3 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
            else -> if (screenUp()) com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
            // The pick is the byte at +0x10 alone: +0x11 turns 2 after the battle's first move, which read POKEMON as 514
            // and BAG as 513, and the touch screen stopped coming in after the first turn (bug reports, 1.7.1-beta.4:
            // Pokemon X on an Odin 3, X and Omega Ruby on a OnePlus).
            else if (b.getInt(0) == 0 && b.getInt(4) == 0 && b.getInt(0xC) == 0) when (ui[0x10].toInt() and 0xFF) {
                1 -> if (bagUp()) com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN else com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
                2 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
                else -> com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
            } else com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
        }
    }

    /**
     * [ui] (from [at]) is the battle's controller at a menu, as nothing else in the heap reads: the command and move
     * panels two heap pointers apart, +8 zero (a double battle: the target panel), +0xC the one up (or none), +0x10 what was last opened from the menu (0 to
     * 2: the bag's 1 or the party's 2 stays once the menu is back; a game resumed there read as no battle menu until FIGHT
     * was opened, RP6, 2026-12-15), +0x12 to +0x16 zero (+0x11 is 2 after a battle's first move; +0x14 is 1 in a double
     * battle once the second one's menu was left for the first's: X resumed there, RP6, 2026-12-15) and +0x17 1, 2 or (the target panel up) 3. Until a
     * battle has shown this at [Config.battleUi], the address isn't trusted ([findBattleUi]).
     */
    fun battleUiAtMenu(ui: ByteArray?, at: Int = 0): Boolean {
        if (ui == null || ui.size < at + BATTLE_UI_BYTES) return false
        val b = ByteBuffer.wrap(ui).order(ByteOrder.LITTLE_ENDIAN)
        val command = b.getInt(at)
        val moves = b.getInt(at + 4)
        val target = b.getInt(at + 8)
        val up = b.getInt(at + 0xC)
        val menu = ui[at + 0x17].toInt()
        return inHeap(command) && inHeap(moves) && command != moves &&
            (target == 0 || (inHeap(target) && target != command && target != moves)) &&
            (up == 0 || up == command || up == moves || up == target) && ui[at + 0x10].toInt() in 0..2 && b.getShort(at + 0x12).toInt() == 0 &&
            ui[at + 0x14].toInt() in 0..(if (target != 0) 1 else 0) && ui[at + 0x15].toInt() == 0 && ui[at + 0x16].toInt() == 0 &&
            (menu == 1 || menu == 2 || (menu == 3 && target != 0 && up == target))
    }

    /**
     * [ui] reads as the controller while the bag or the party (or another screen of the game's own) is up: the panels
     * gone, +0x12 to +0x17 zero and [battleInput] naming a screen. Far weaker than [battleUiAtMenu] (zeros and a small
     * number), so it only counts right after a state was loaded into a battle, where no menu has been seen yet.
     */
    fun battleUiAtScreen(ui: ByteArray?, c: Config): Boolean {
        if (ui == null || ui.size < battleUiBytes(c)) return false
        val empty = (0 until 0x10).all { ui[it].toInt() == 0 } && (0x12..0x17).all { ui[it].toInt() in 0..(if (it == 0x14) 1 else 0) } && ui[0x11].toInt() in 0..2
        return empty && battleInput(ui, c.bagUiAt, c.screensAt).let {
            it == com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN || it == com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
        }
    }

    /** How far each way from [Config.battleUi] [findBattleUi] looks. */
    const val BATTLE_UI_SEARCH = 0x40000

    /**
     * Where in [window] (the game's memory from [from]) a battle controller at a menu sits ([battleUiAtMenu]): the
     * addresses. X / Y Legacy players' battles (1.7.0 beta 2, one of them a German game) showed no battle buttons with
     * the controller mapped headless from an English one; in two Y Legacy battle dumps (headless, New 3DS mode, two
     * wild battles on Route 2) this shape is found once within [BATTLE_UI_SEARCH] of the mapped address: at it.
     */
    fun battleUiCandidates(window: ByteArray, from: Int): List<Int> {
        val out = ArrayList<Int>()
        var i = (4 - (from and 3)) and 3
        while (i + BATTLE_UI_BYTES <= window.size) {
            if (window[i + 0x17].toInt() in 1..3 && battleUiAtMenu(window, i)) out += from + i
            i += 4
        }
        return out
    }

    /** Sun / Moon's battle state from [Config.battleMenu]'s and [Config.battleSubmenu]'s bytes. The ball button's panel
     * (which ball, Use) is the bag's: 5 (Ultra Sun headless, 2026-12-14). Menu 6: a double battle's "which target" screen
     * (Sun headless, 2026-12-15). */
    fun battleInputSm(menu: Int, submenu: Int): Int = when (menu) {
        6 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT
        5 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
        2 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
        1 -> when (submenu) {
            3, 5 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
            2 -> com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
            else -> com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
        }
        else -> com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
    }

    /** What [battleMon] reads of a battler's record in [c]'s game. */
    fun battleMonBytes(c: Config): Int = maxOf(c.battleMovesAt + 4 * 14, if (c.foeRecords) c.recordBattle + 4 else 0,
        if (c.recordStatsAt != 0) maxOf(c.recordStatsAt + 10, c.recordStagesAt + 7) else 0)

    /** The command panel's address in [ui] (0 = none), where the battlers' record pointers are. */
    fun commandPanel(ui: ByteArray?): Int =
        if (ui == null || ui.size < 4) 0 else ByteBuffer.wrap(ui).order(ByteOrder.LITTLE_ENDIAN).getInt(0).takeIf { inHeap(it) } ?: 0

    /** A pointer into the game's heap: Gen 6's at 0x08000000, Sun / Moon's at 0x30000000. */
    fun inHeap(a: Int): Boolean = a in 0x08000000 until 0x10000000 || a in 0x30000000 until 0x40000000

    data class BattleMove(val id: Int, val pp: Int, val maxPp: Int)
    data class BattleMon(
        val species: Int, val level: Int, val hp: Int, val maxHp: Int, val moves: List<BattleMove>,
        /** The record's first word: the Pokémon it was made from ([paramMon]); 0 = not read. */
        val source: Int = 0,
        /** The record's word at [Config.recordBattle]: into the battle's own table of parties ([foeSide]); 0 = not read. */
        val battle: Int = 0,
        /** Attack, Defense, Speed, Sp. Atk, Sp. Def as the battle has them ([Config.recordStatsAt]); null = not read. */
        val stats: List<Int>? = null,
        /** The stages on [stats] in that order, then accuracy, evasion (-6..+6); null = not read. */
        val stages: List<Int>? = null,
    )
    /** A battle as read: the menu up, the battlers out on each side (two in a double battle; one that fainted stays until
     * another takes its place), and which of [players] the game is asking. */
    data class Battle(val input: Int, val players: List<BattleMon>, val foes: List<BattleMon>, val asking: Int = 0) {
        val player: BattleMon? get() = players.getOrNull(asking) ?: players.firstOrNull()
        val foe: BattleMon? get() = foes.firstOrNull()
    }

    /** What [Config.battlePlacesPath] leads to, in bytes. */
    const val BATTLE_PLACES_BYTES = 48

    /** The words [battlerRecords] wants: where they are (X / ORAS from the command panel's start, Sun / Moon an address) and
     * how many. */
    fun battlerWords(c: Config): Pair<Int, Int> = if (c.battleUi != 0) c.panelPlayer to 7 else c.battlerPlayer to 14

    /** The battlers' records, each side's in order, and the one the game is asking (0 = it isn't here: Sun / Moon's is at
     * [Config.battleAskingPath]). */
    class Battlers(val own: List<Int>, val foes: List<Int>, val asking: Int)

    /**
     * The battlers out from [words] ([battlerWords]). X / ORAS: the one asked, then the player's first, the foe's first, the
     * player's second, the foe's second and so on; a side with fewer repeats its first (a single battle's panel: the same
     * two, three times) and a place past the last holds other things, which the caller's read of the record turns down.
     * Sun / Moon: each side's whole battle party (six and a count, the player's then the foe's) with the ones out first, a
     * switch trading two places; the ones out are [places]' ([Config.battlePlacesPath]), the first of a side where nobody
     * of it stands there. Headless, 2026-12-15: X's, Omega Ruby's and Sun's trainers in a double battle, Moon's six
     * against a wild one. (Sun's bytes at +0x3B8 of the battle count a side's places, empty ones too: a wild one that
     * called another gave the player a second one out, RP6, 2026-12-15.)
     */
    fun battlerRecords(c: Config, words: IntArray, places: ByteArray? = null): Battlers {
        fun side(at: List<Int>) = at.mapNotNull { words.getOrNull(it)?.takeIf(::inHeap) }.distinct()
        if (c.battleUi != 0) return Battlers(side(listOf(1, 3, 5)), side(listOf(2, 4, 6)), words.getOrNull(0)?.takeIf(::inHeap) ?: 0)
        fun out(first: Int, vararg at: Int) =
            at.map { word(places, 12 * it) }.filter(::inHeap).distinct().ifEmpty { side(listOf(first)) }
        return Battlers(out(0, 0, 1), out(7, 3, 2), 0)
    }

    /** A battler's record: +0xC species, +0xE max HP, +0x10 HP, +0x18 level, from +0x116 four 14-byte moves (id, PP,
     * max PP, then the move as it was). Null for an empty or broken one. */
    fun battleMon(rec: ByteArray?, c: Config): BattleMon? = battleMon(rec, c.battleMovesAt, c.recordBattle, c.recordStatsAt, c.recordStagesAt)

    fun battleMon(
        rec: ByteArray?, movesAt: Int = 0x116, recordBattle: Int = RECORD_BATTLE, statsAt: Int = 0,
        stagesAt: Int = if (statsAt != 0) statsAt + 0x10 else 0,
    ): BattleMon? {
        if (rec == null || rec.size < movesAt + 4 * 14) return null
        val b = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN)
        val species = b.getShort(0xC).toInt() and 0xFFFF
        if (species == 0 || species > 809) return null
        val moves = (0 until 4).mapNotNull { i ->
            val o = movesAt + i * 14
            val id = b.getShort(o).toInt() and 0xFFFF
            if (id == 0 || id > 1000) null else BattleMove(id, rec[o + 2].toInt() and 0xFF, rec[o + 3].toInt() and 0xFF)
        }
        val full = rec.size >= recordBattle + 4
        // The record's order (Attack, Defense, Sp. Atk, Sp. Def, Speed) put in the companion's (Speed third).
        val read = statsAt != 0 && rec.size >= maxOf(statsAt + 10, stagesAt + 7)
        val stats = if (!read) null else IntArray(5) { b.getShort(statsAt + 2 * it).toInt() and 0xFFFF }
        val stages = if (!read) null else IntArray(7) { rec[stagesAt + it].toInt() and 0xFF }.takeIf { st -> st.all { it in 0..12 } }
        return BattleMon(
            species, rec[0x18].toInt() and 0xFF, b.getShort(0x10).toInt() and 0xFFFF, b.getShort(0xE).toInt() and 0xFFFF, moves,
            source = if (full) b.getInt(0) else 0, battle = if (full) b.getInt(recordBattle) else 0,
            stats = stats?.let { listOf(it[0], it[1], it[4], it[2], it[3]) },
            stages = stages?.let { listOf(it[0], it[1], it[4], it[2], it[3], it[5], it[6]).map { v -> v - 6 } },
        )
    }

    /** A battler's record +0x210 points 0x74 into the battle's table: the four sides' parties first (the player's, the
     * foe's), each a list of six Pokémon objects and its count. Found in three dumps of two Omega Ruby wild battles
     * and read the same in a dump of one of X's (2026-12-04). Sun / Moon: +0x2F8, 0xD4 ([Config.recordBattle]). */
    const val RECORD_BATTLE = 0x210
    private const val PARTY_COUNT_AT = 0x18

    /** Reads [n] bytes of the game's memory at an address, whole or not at all. */
    fun interface Memory { fun read(address: Int, n: Int): ByteArray? }

    private fun word(b: ByteArray?, at: Int): Int =
        if (b == null || b.size < at + 4) 0 else ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(at)

    /**
     * The Pokémon behind a battle object ([BattleMon.source], a party's member): the game's own Pokémon object, whose
     * word at +4 is its record (the party's layout: 0xE8 bytes, the party stats at [Config.partyStatsAt]; Sun / Moon's
     * apart, where the object's word at [Config.paramStatsAt] points). Null when it isn't one (the record's checksum
     * must hold).
     */
    fun paramMon(c: Config, param: Int, memory: Memory): Mon? {
        if (!inHeap(param)) return null
        val words = memory.read(param, 12) ?: return null
        val core = word(words, 4)
        if (!inHeap(core)) return null
        val stored = memory.read(core, STORED_SIZE) ?: return null
        val statsAt = if (c.paramStatsAt >= 0) word(memory.read(param + c.paramStatsAt, 4), 0).takeIf(::inHeap) ?: return null
            else core + c.partyStatsAt
        val stats = memory.read(statsAt, PARTY_SIZE - STORED_SIZE) ?: return null
        return decode(stored + stats)
    }

    /** The other side of a battle: the foe that's out as its own Pokémon record, its whole party in order, and where the
     * one that's out sits in it. */
    class FoeSide(
        val active: Mon, val team: List<Mon>, val activeIndex: Int,
        /** The battle's object of each of [team] ([BattleMon.source]): a double battle's second foe is found by it. */
        val objects: List<Int>,
    )

    /**
     * [foe]'s side from the battle's own objects: null until they hold up (the record's Pokémon must be [foe]'s
     * species, and the party must list it), so a half-built battle or another game's layout reads as nothing.
     */
    fun foeSide(c: Config, foe: BattleMon, memory: Memory): FoeSide? {
        val active = paramMon(c, foe.source, memory)?.takeIf { it.species == foe.species } ?: return null
        val table = foe.battle - c.battleBack
        val party = if (inHeap(foe.battle)) word(memory.read(table, 8), 4) else 0
        val list = if (inHeap(party)) memory.read(party, PARTY_COUNT_AT + 4) else null
        val count = word(list, PARTY_COUNT_AT)
        if (list == null || count !in 1..6) return FoeSide(active, listOf(active), 0, listOf(foe.source))
        val members = (0 until count).map { word(list, it * 4) }
        val at = members.indexOf(foe.source)
        // A party that doesn't list the one that's out isn't the foe's: the one Pokémon alone.
        if (at < 0) return FoeSide(active, listOf(active), 0, listOf(foe.source))
        val team = members.map { if (it == foe.source) active else paramMon(c, it, memory) ?: return FoeSide(active, listOf(active), 0, listOf(foe.source)) }
        return FoeSide(active, team, at, members)
    }

    /**
     * The player's party as the battle holds it ([foeSide]'s table, the side before the foe's): its Pokémon objects in the
     * party's own order, which the battle never changes (the party screen's order is [N3dsPartyOrder]'s). Null until it
     * lists [player]'s. Omega Ruby headless, 2026-12-15: after a switch the list still had the one sent out second.
     */
    fun playerList(c: Config, player: BattleMon, memory: Memory): List<Int>? {
        if (!inHeap(player.battle) || !inHeap(player.source)) return null
        val party = word(memory.read(player.battle - c.battleBack, 4), 0)
        if (!inHeap(party)) return null
        val list = memory.read(party, PARTY_COUNT_AT + 4) ?: return null
        val count = word(list, PARTY_COUNT_AT)
        if (count !in 1..6) return null
        return (0 until count).map { word(list, it * 4) }.takeIf { player.source in it }
    }

    /** A wild Pokémon is made with the player's own trainer ID (public and secret); a trainer's has its own. */
    fun isWild(foe: Mon, trainerId: Int, secretId: Int): Boolean = foe.ot == (trainerId.toLong() or (secretId.toLong() shl 16))

    /**
     * A party record's status (+0xE8) as the companion's tag: X / Y and later keep one number in Game Freak's order
     * (1 paralysis, 2 sleep, 3 freeze, 4 burn, 5 poison), not Gen 3's bits. Read as bits, every status was a sleep counter
     * and showed SLP (Discord, 1.7.1-beta.5: X Legacy's paralyzed Charmander).
     */
    fun statusLabel(status: Int): String = when (status) {
        1 -> "PAR"
        2 -> "SLP"
        3 -> "FRZ"
        4 -> "BRN"
        5 -> "PSN"
        else -> ""
    }

    fun configFor(titleId: Long): Config? = when (titleId) {
        // Y: X's code and memory, every address X's (headless on one save, 2026-11-15).
        N3dsCart.POKEMON_X_USA, N3dsCart.POKEMON_Y_USA -> POKEMON_X_USA
        N3dsCart.POKEMON_X_LEGACY, N3dsCart.POKEMON_Y_LEGACY -> POKEMON_X_LEGACY
        N3dsCart.POKEMON_OR_USA, N3dsCart.POKEMON_AS_USA -> POKEMON_ORAS_USA
        // Moon's addresses: Sun reads the Moon save at every one of them (headless, 2026-11-17).
        N3dsCart.POKEMON_SUN_USA, N3dsCart.POKEMON_MOON_USA -> POKEMON_SM_USA
        N3dsCart.POKEMON_ULTRA_SUN, N3dsCart.POKEMON_ULTRA_MOON -> POKEMON_USUM
        else -> null
    }

    /** One party Pokemon, decoded. [species] 0 = an empty slot (never returned). */
    data class Mon(
        val encryptionConstant: Long,
        val species: Int,
        val form: Int,
        /** The record's gender bits (+0x1D: bit 1 female, bit 2 genderless). */
        val female: Boolean,
        val heldItem: Int,
        val ability: Int,
        val nature: Int,
        val exp: Long,
        val nickname: String,
        val moves: IntArray,
        val pp: IntArray,
        val isEgg: Boolean,
        val shiny: Boolean,
        val level: Int,
        val hp: Int,
        val maxHp: Int,
        /** The party stats' status (+0xE8): one number, [statusLabel]'s order, not Gen 3's bits. */
        val status: Int,
        /** Attack, Defense, Speed, Sp. Atk, Sp. Def. */
        val stats: IntArray,
        /** The record's gender bit 2: no gender. */
        val genderless: Boolean = false,
        /** HP, Attack, Defense, Speed, Sp. Atk, Sp. Def (the IV word at +0x74, five bits each; the EVs at +0x1E). */
        val ivs: IntArray = IntArray(6),
        val evs: IntArray = IntArray(6),
        /** The friendship toward whoever has it now: the trainer's own (+0xCA) or, traded, the new handler's (+0xA2). */
        val friendship: Int = 0,
        /** Its original trainer's full ID: the public number in the low half, the secret one above it. */
        val ot: Long = 0,
    )

    data class Item(val id: Int, val count: Int, val pocket: Int)

    /**
     * Where the save's other blocks sit in memory, from [Config.bag] (the game keeps the whole save there, block after
     * block, without the file's padding: found by looking each block of a save file up in a dump of the game that
     * loaded it): [playTime] (u16 hours, u8 minutes), [misc] (money u32 at [moneyAt], the badges' byte at [badgesAt]),
     * the Pokédex ([zukan]: a bit per species from [ownedAt] and, in [seenSets] sets of the same length after it, per
     * gender and shininess seen), the event flags' block and the PC's boxes ([box]: 31 of 30 stored records).
     */
    class SaveBlocks(
        val playTime: Int, val misc: Int, val moneyAt: Int = 0x8,
        /** The badges' byte in Misc; -1 = the game has none (Sun / Moon's trials). */
        val badgesAt: Int = 0xC,
        val zukan: Int,
        /** The caught bits (a bit per species, from species 1) and the seen sets after them: [seenSets] of [seenBytes]
         * each, whose first bits are the species (Sun / Moon's go on with forms). */
        val ownedAt: Int = 0x8, val seenAt: Int = 0x68, val seenBytes: Int = 0x60, val seenSets: Int = 4,
        /** The species the Pokédex counts (bits past it aren't species). */
        val species: Int = 721,
        val eventWork: Int, val box: Int,
        /** The boxes' names ([boxCount] of 0x22 bytes, UTF-16), wallpapers and the box the PC opens on. */
        val boxLayout: Int, val boxCount: Int = 31, val layoutSize: Int = 0x440, val wallpapersAt: Int = 0x41E, val currentBoxAt: Int = 0x43F,
        /** The Hall of Fame's first entry (its first Pokémon's species): empty until the player first becomes Champion.
         * -1 = not mapped. Found 2026-12-04 in dumps of an X and an Omega Ruby save (the file's block at 0x19400 / 0x19E00). */
        val hallOfFame: Int = -1,
        /** The keep-away spray's steps left (0 = none working), as wide as [repelMax]; -1 = not mapped. Omega Ruby headless, 2026-12-15: 0
         * before a Max Repel, 250 once used, then one less a step (247, 244, 237 as the player walked). */
        val repel: Int = -1,
        /** How much [repel]'s count drops a step: Ultra Sun counts from 500 for a Max Repel, twice its 250 steps. */
        val repelPerStep: Int = 1,
        /** The most [repel]'s count holds: one byte on Omega Ruby / Alpha Sapphire. 270 written there as two ran into the
         * byte after it, and the game said the spray wore off at 256 (RP6, 2026-12-15). */
        val repelMax: Int = 0xFF,
    )

    /** The steps left on a keep-away spray from the two bytes at [SaveBlocks.repel], [count] (rounded up: one count left is
     * a step). */
    fun repelSteps(count: Int, blocks: SaveBlocks): Int = ((count and blocks.repelMax) + blocks.repelPerStep - 1) / blocks.repelPerStep

    /** The trainer as [SaveBlocks] and MyStatus give them; [name] from MyStatus +[Config.nameAt]. */
    class Trainer(
        val name: String, val trainerId: Int, val female: Boolean, val money: Long, val hours: Int, val minutes: Int,
        val badges: Int, val dexCaught: Int, val dexSeen: Int,
        /** By species (index 0 unused): caught, and seen in any way. */
        val caught: BooleanArray = BooleanArray(0), val seen: BooleanArray = BooleanArray(0),
        /** In the Hall of Fame at least once (false where it isn't read). */
        val champion: Boolean = false,
        /** The secret half of the trainer's ID (MyStatus +2). */
        val secretId: Int = 0,
    )

    /** The memory [readTrainer] needs: MyStatus, the play time, Misc's first words and the Pokédex's flags. */
    fun trainerRanges(c: Config): IntArray? {
        val s = c.save ?: return null
        return intArrayOf(
            c.myStatus, 0x170,
            c.bag + s.playTime, 4,
            c.bag + s.misc, 0x10,
            c.bag + s.zukan + s.ownedAt, dexLength(s),
        ) + if (s.hallOfFame >= 0) intArrayOf(c.bag + s.hallOfFame, 2) else IntArray(0)
    }

    private fun dexLength(s: SaveBlocks) = s.seenAt - s.ownedAt + s.seenBytes * s.seenSets

    /** [bytes] is [trainerRanges]' memory. Null before a save is loaded (no name yet). */
    fun readTrainer(c: Config, bytes: ByteArray): Trainer? {
        val s = c.save ?: return null
        if (bytes.size < 0x170 + 4 + 0x10 + dexLength(s)) return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val name = String(bytes, c.nameAt, 26, Charsets.UTF_16LE).substringBefore('\u0000')
        if (name.isEmpty()) return null
        val time = 0x170
        val misc = time + 4
        val dex = misc + 0x10
        val seenAt = dex + s.seenAt - s.ownedAt
        // Seen = any of the sets (male, female, and each shiny) has the species' bit; caught = the owned bit.
        val caughtFlags = BooleanArray(s.species + 1)
        val seenFlags = BooleanArray(s.species + 1)
        for (n in 0 until s.species) {
            val byte = n ushr 3
            val bit = 1 shl (n and 7)
            val own = bytes[dex + byte].toInt() and bit != 0
            caughtFlags[n + 1] = own
            seenFlags[n + 1] = own || (0 until s.seenSets).any { bytes[seenAt + it * s.seenBytes + byte].toInt() and bit != 0 }
        }
        // The Hall of Fame's first species, where it's read (the range after the Pokédex's): a real one = Champion.
        val hof = dex + dexLength(s)
        val champion = s.hallOfFame >= 0 && bytes.size >= hof + 2 && (b.getShort(hof).toInt() and 0xFFFF) in 1..s.species
        val caught = caughtFlags.count { it }
        val seen = seenFlags.count { it }
        return Trainer(
            name = name,
            trainerId = b.getShort(0).toInt() and 0xFFFF,
            female = bytes[5].toInt() and 0xFF == 1,
            money = b.getInt(misc + s.moneyAt).toLong() and 0xFFFFFFFFL,
            hours = b.getShort(time).toInt() and 0xFFFF,
            minutes = bytes[time + 2].toInt() and 0xFF,
            badges = if (s.badgesAt < 0) -1 else bytes[misc + s.badgesAt].toInt() and 0xFF,
            dexCaught = caught,
            dexSeen = seen,
            caught = caughtFlags,
            seen = seenFlags,
            champion = champion,
            secretId = b.getShort(2).toInt() and 0xFFFF,
        )
    }

    /**
     * The party's own list, before its records in every game: six pointers to the slots' objects (each 0x40 before its
     * record) in the party's order, then how many are in it. A SWITCH in the game trades two pointers and leaves the records
     * where they were until the save is loaded again (headless in X and Sun, 2026-12-16), so the records alone read in an
     * old order.
     */
    const val PARTY_LIST = 0x8C
    const val PARTY_LIST_SIZE = 0x1C
    private const val SLOT_OBJECT = 0x40

    /** The party's order from its [list]'s bytes: the record each place holds, as many as it counts. Every record in its
     * place when the list doesn't read as one (no save loaded yet). */
    fun partyOrder(c: Config, list: ByteArray?): IntArray {
        val all = IntArray(6) { it }
        if (list == null || list.size < PARTY_LIST_SIZE) return all
        val b = ByteBuffer.wrap(list).order(ByteOrder.LITTLE_ENDIAN)
        val order = IntArray(6) { i ->
            val off = b.getInt(4 * i) - (c.party - SLOT_OBJECT)
            if (off >= 0 && off % c.partyStride == 0 && off / c.partyStride < 6) off / c.partyStride else return all
        }
        if (order.toSet().size != 6) return all
        val count = list[0x18].toInt() and 0xFF
        return if (count in 1..6) order.copyOf(count) else order
    }

    /** The memory [read] needs for [c], as (address, length) pairs: the party, MyStatus, the bag, the zone and the party's
     * list ([partyOrder]). */
    fun ranges(c: Config): IntArray = intArrayOf(
        c.party, c.partyStride * 6,
        c.myStatus, 0x170,
        c.bag + bagStart(c), bagEnd(c) - bagStart(c),
        c.zone, 2,
        c.party - PARTY_LIST, PARTY_LIST_SIZE,
    )

    /** The bag's pockets from the first to the end of the last, from [Config.bag]. */
    private fun bagStart(c: Config) = c.pockets.minOf { it.offset }
    private fun bagEnd(c: Config) = c.pockets.maxOf { it.offset + it.capacity * 4 }

    class Sample(val party: List<Mon>, val language: Int, val bag: List<Item>, val zone: Int = -1)

    /** [bytes] is [ranges]' memory, one after another. */
    fun read(c: Config, bytes: ByteArray): Sample? {
        val partyLen = c.partyStride * 6
        val zoneAt = partyLen + 0x170 + (bagEnd(c) - bagStart(c))
        if (bytes.size < zoneAt) return null
        val list = if (bytes.size >= zoneAt + 2 + PARTY_LIST_SIZE) bytes.copyOfRange(zoneAt + 2, zoneAt + 2 + PARTY_LIST_SIZE) else null
        val party = partyOrder(c, list).toList().mapNotNull { slot ->
            val at = slot * c.partyStride
            val raw = ByteArray(PARTY_SIZE)
            System.arraycopy(bytes, at, raw, 0, STORED_SIZE)
            System.arraycopy(bytes, at + c.partyStatsAt, raw, STORED_SIZE, PARTY_SIZE - STORED_SIZE)
            decode(raw)
        }
        val language = bytes[partyLen + c.languageAt].toInt() and 0xFF
        val bagAt = partyLen + 0x170
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val bag = c.pockets.flatMap { p ->
            val out = ArrayList<Item>()
            for (i in 0 until p.capacity) {
                val o = bagAt + (p.offset - bagStart(c)) + i * 4
                val id: Int
                val count: Int
                if (c.bagGen7) {
                    val v = b.getInt(o)
                    id = v and 0x3FF
                    count = (v ushr 10) and 0x3FF
                } else {
                    id = b.getShort(o).toInt() and 0xFFFF
                    count = b.getShort(o + 2).toInt() and 0xFFFF
                }
                if (id == 0) break
                // Sun / Moon and Ultra Sun / Ultra Moon keep an item's entry once its last one is used, at 0: the game's
                // bag doesn't list it.
                if (count == 0) continue
                out += Item(id, count, p.companionPocket)
            }
            out
        }
        val zone = if (bytes.size >= zoneAt + 2) ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getShort(zoneAt).toInt() and 0xFFFF else -1
        return Sample(party, language, bag, zone)
    }

    const val STORED_SIZE = 0xE8
    const val PARTY_SIZE = 0x104

    private val BLOCK_ORDERS = arrayOf(
        "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
        "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
    )

    /** A PK6 (0x104 bytes, party stats included) decrypted and unshuffled; null when empty or its checksum is off. */
    fun decrypt(raw: ByteArray): ByteArray? {
        if (raw.size < STORED_SIZE) return null
        val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val ec = b.getInt(0).toLong() and 0xFFFFFFFFL
        // A PC record has no party stats: they stay zero ([decodeStored] works them out).
        val stored = raw.size < PARTY_SIZE
        val out = raw.copyOf(PARTY_SIZE)
        val o = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        var seed = ec
        var i = 8
        while (i < (if (stored) STORED_SIZE else PARTY_SIZE)) {
            if (i == STORED_SIZE) seed = ec // the party stats: the cipher started again
            seed = (seed * 0x41C64E6DL + 0x6073L) and 0xFFFFFFFFL
            o.putShort(i, ((b.getShort(i).toInt() xor (seed ushr 16).toInt()) and 0xFFFF).toShort())
            i += 2
        }
        val order = BLOCK_ORDERS[(((ec ushr 13) and 31) % 24).toInt()]
        val plain = out.copyOf()
        for (k in 0 until 4) {
            val dest = "ABCD".indexOf(order[k])
            System.arraycopy(out, 8 + 56 * k, plain, 8 + 56 * dest, 56)
        }
        val p = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN)
        var sum = 0
        var j = 8
        while (j < STORED_SIZE) { sum = (sum + (p.getShort(j).toInt() and 0xFFFF)) and 0xFFFF; j += 2 }
        if (sum != (p.getShort(6).toInt() and 0xFFFF)) return null
        return plain
    }

    /** [plain] (0x104 bytes, as [decrypt] gives it) as the game keeps it: the checksum worked out again, the blocks in the
     * constant's order, the record and the party stats each enciphered from the constant. */
    fun encrypt(plain: ByteArray): ByteArray {
        val p = ByteBuffer.wrap(plain.copyOf(PARTY_SIZE)).order(ByteOrder.LITTLE_ENDIAN)
        val ec = p.getInt(0).toLong() and 0xFFFFFFFFL
        var sum = 0
        for (j in 8 until STORED_SIZE step 2) sum = (sum + (p.getShort(j).toInt() and 0xFFFF)) and 0xFFFF
        p.putShort(6, sum.toShort())
        val out = p.array().copyOf()
        val order = BLOCK_ORDERS[(((ec ushr 13) and 31) % 24).toInt()]
        for (k in 0 until 4) System.arraycopy(p.array(), 8 + 56 * "ABCD".indexOf(order[k]), out, 8 + 56 * k, 56)
        val o = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        var seed = ec
        for (i in 8 until PARTY_SIZE step 2) {
            if (i == STORED_SIZE) seed = ec
            seed = (seed * 0x41C64E6DL + 0x6073L) and 0xFFFFFFFFL
            o.putShort(i, (o.getShort(i).toInt() xor (seed ushr 16).toInt()).toShort())
        }
        return out
    }

    /**
     * A PC box's record (0xE8 bytes, no party stats) as a [Mon]: its level from its EXP on the species' growth curve and
     * its stats worked out as the game does when it's withdrawn (base stats, IVs, EVs, nature), at full HP. [info] is the
     * cart's personal records ([Gen6Personal.info]); without them the level and stats stay 0.
     */
    fun decodeStored(raw: ByteArray, info: List<Gen6Personal.Info>?): Mon? {
        val m = decode(raw.copyOf(STORED_SIZE)) ?: return null
        val record = info?.getOrNull(Gen6Personal.index(info, m.species, m.form)) ?: return m
        val curve = com.pokedaisy.app.companion.data.gen3ExperienceTables.getOrNull(record.growth)
        // Level 1 whatever the table's first entry says (a fresh hatch has 0 EXP).
        val level = curve?.let { c -> (2..100).lastOrNull { c[it].toLong() <= m.exp } ?: 1 } ?: return m
        fun raw(i: Int) = (2 * record.stats[i] + m.ivs[i] + m.evs[i] / 4) * level / 100
        // Shedinja's one HP is the game's own exception.
        val maxHp = if (m.species == 292) 1 else raw(0) + level + 10
        val up = m.nature / 5
        val down = m.nature % 5
        val stats = IntArray(5) { i ->
            val base = raw(i + 1) + 5
            if (up == down || m.nature !in 0..24) base else if (i == up) base * 110 / 100 else if (i == down) base * 90 / 100 else base
        }
        return m.copy(level = level, hp = maxHp, maxHp = maxHp, stats = stats)
    }

    /** The PC as [boxRanges] hands it over: each box's name, wallpaper and 30 records, and the box the PC opens on. */
    class Boxes(val current: Int, val names: List<String>, val wallpapers: List<Int>, val mons: List<List<Mon?>>)

    /** X / Y's and Omega Ruby / Alpha Sapphire's boxes (Sun / Moon have 32: [SaveBlocks.boxCount]). */
    const val BOX_COUNT = 31
    const val BOX_SLOTS = 30

    /** The memory [readBoxes] needs: the boxes' layout block (names, wallpapers, the current box) and the boxes. */
    fun boxRanges(c: Config): IntArray? {
        val s = c.save ?: return null
        return intArrayOf(c.bag + s.boxLayout, s.layoutSize, c.bag + s.box, s.boxCount * BOX_SLOTS * STORED_SIZE)
    }

    fun readBoxes(bytes: ByteArray, info: List<Gen6Personal.Info>?, s: SaveBlocks = XY_SAVE): Boxes? {
        val layout = s.layoutSize
        val count = s.boxCount
        if (bytes.size < layout + count * BOX_SLOTS * STORED_SIZE) return null
        val names = List(count) { String(bytes, it * 0x22, 0x22, Charsets.UTF_16LE).substringBefore('\u0000') }
        // Before a save is loaded the block is blank: no names, no boxes.
        if (names.all { it.isEmpty() }) return null
        val mons = List(count) { box ->
            List(BOX_SLOTS) { slot ->
                val at = layout + (box * BOX_SLOTS + slot) * STORED_SIZE
                decodeStored(bytes.copyOfRange(at, at + STORED_SIZE), info)
            }
        }
        return Boxes(
            current = (bytes[s.currentBoxAt].toInt() and 0xFF).coerceIn(0, count - 1), names = names,
            wallpapers = List(count) { bytes[s.wallpapersAt + it].toInt() and 0xFF }, mons = mons,
        )
    }

    fun decode(raw: ByteArray): Mon? {
        val p = decrypt(raw) ?: return null
        val b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN)
        val species = b.getShort(0x08).toInt() and 0xFFFF
        if (species == 0) return null
        val nick = N3dsParty.shown(String(p, 0x40, 24, Charsets.UTF_16LE).substringBefore('\u0000'))
        val pid = b.getInt(0x18).toLong() and 0xFFFFFFFFL
        val tid = b.getShort(0x0C).toInt() and 0xFFFF
        val sid = b.getShort(0x0E).toInt() and 0xFFFF
        val shiny = ((tid xor sid xor (pid ushr 16).toInt() xor (pid and 0xFFFF).toInt()) and 0xFFFF) < 16
        return Mon(
            encryptionConstant = b.getInt(0).toLong() and 0xFFFFFFFFL,
            species = species,
            form = (p[0x1D].toInt() and 0xFF) ushr 3,
            female = p[0x1D].toInt() and 2 != 0,
            heldItem = b.getShort(0x0A).toInt() and 0xFFFF,
            ability = p[0x14].toInt() and 0xFF,
            nature = p[0x1C].toInt() and 0xFF,
            exp = b.getInt(0x10).toLong() and 0xFFFFFFFFL,
            nickname = nick,
            moves = IntArray(4) { b.getShort(0x5A + it * 2).toInt() and 0xFFFF },
            pp = IntArray(4) { p[0x62 + it].toInt() and 0xFF },
            isEgg = (b.getInt(0x74) ushr 30) and 1 == 1,
            shiny = shiny,
            status = b.getInt(0xE8),
            level = p[0xEC].toInt() and 0xFF,
            hp = b.getShort(0xF0).toInt() and 0xFFFF,
            maxHp = b.getShort(0xF2).toInt() and 0xFFFF,
            stats = IntArray(5) { b.getShort(0xF4 + it * 2).toInt() and 0xFFFF },
            genderless = p[0x1D].toInt() and 4 != 0,
            ivs = b.getInt(0x74).let { w -> IntArray(6) { (w ushr (5 * it)) and 0x1F } },
            evs = IntArray(6) { p[0x1E + it].toInt() and 0xFF },
            friendship = (if (p[0x93].toInt() and 0xFF == 1) p[0xA2] else p[0xCA]).toInt() and 0xFF,
            ot = tid.toLong() or (sid.toLong() shl 16),
        )
    }
}
