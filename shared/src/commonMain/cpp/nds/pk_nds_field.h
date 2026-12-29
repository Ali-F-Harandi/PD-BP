// The DS games' field read (pk_wide.c's pk_field_state for a Gen 4 game): what the overworld is doing this frame, from
// the game's FieldSystem (pret/pokeplatinum's field_system.h). Portable - the app (pk_nds.cpp) and the headless tool
// (native-capture/nds_dump's fieldinfo) read memory through the callback.
#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/** Where one DS game keeps its field state. */
typedef struct PkNdsFieldGame {
    const char* name;
    uint32_t fieldSystemPtr;   // sFieldSystem: the FieldSystem, NULL outside the overworld's process
    uint32_t battleTemplate;   // gBattleApplicationTemplate: the battle's child process copies its init function
    int offProcessManager;     // FieldSystem.processManager: FieldProcessManager { parent, child, pause, kill }
    int offTask;               // FieldSystem.task: a field task (a script, a warp, a menu's own task), NULL when free
    int offPlayerAvatar;       // FieldSystem.playerAvatar
    int offRunningFieldMap;    // FieldSystem.runningFieldMap: the field map is up and drawing
    int offAvatarState;        // PlayerAvatar.playerAvatarState: PLAYER_AVATAR_WALKING / _CYCLING / _SURFING / ...
    int offMapHeaderData;      // FieldSystem.mapHeaderData: the map's events and its WildEncounters, loaded on entering it
    int offGrassRate;          // MapHeaderData.wildEncounters.grassEncounters.encounterRate (0 = no random encounter)
    int offSurfRate;           // ... .surfEncounters.encounterRate
    int offLocation;           // FieldSystem.location: Location { mapHeaderID, ... }
    uint32_t fieldMapMain;     // gFieldMapTemplate.main (Thumb): the field map's per-frame function, where pk_nds_call hooks in
    uint32_t currentBgm;       // sSoundSystem.currentBGM (u16): the song playing (STEADY FF music starts again on a new one)
    uint32_t seqPlayers;       // NitroSystem's sSeqPlayer[16] (NNSSndSeqPlayer, 0x44 bytes): a volume fade running (STEADY waits it out)
    int rateBytes;             // the encounter rates are u8s (HeartGold / SoulSilver's EncounterData), not Platinum's u32s
    int callSet;               // pk_nds_call's functions for this game: 0 none, 1 Platinum's, 2 HeartGold / SoulSilver's, 3 Black's, 4 White's,
                               // 5 Black 2's, 6 White 2's, 7 Origin HeartGold's, 8 French Platinum's, 9 French Black's, 10 French White's,
                               // 100 / 200 / 300 / 400 + n the n-th HeartGold / Gen 5 / Platinum / Diamond language port (pk_nds_ports_gen.h)
    int offBattleContext;      // BattleSystem.ctx (the battle process's data is the BattleSystem), 0 = unknown
    int offCommand;            // BattleContext.command: the battle controller's step (constants/battle.h's CONTROLLER_COMMAND_*)
    // Gen 5 (Black): no FieldSystem. fieldSystemPtr is then the static GameSystem pointer, and the scene comes from it:
    // its proc system's running proc (whose overlay says field / battle / an app), its field map and its event.
    int gen;                   // 5 for Gen 5; 0 = Gen 4
    int offProcSys;            // GameSystem's GFL proc system; its running proc at offCurrentProc
    int offCurrentProc;
    int offProcOverlay;        // the proc's overlay id: fieldOverlay / battleOverlay, anything else an app (the party, the bag, ...)
    int fieldOverlay;
    int battleOverlay;
    int offFieldMap;           // GameSystem's field map work: NULL while a full-screen app or a battle runs
    int offEvent;              // GameSystem's running GMEVENT: NULL when the field is free (a script, a menu, a warp hold one)
    int offProcWork;           // the battle proc's work: the battle's main module
    int offClient;             // main module -> client 0 (the player's)
    int offAdapter;            // client -> its adapter
    int offAdapterCommand;     // adapter's command byte (BTL_ACMD_*)
    int battleSelecting;       // the command while the player chooses (Gen 4: PK_NDS_BATTLE_SELECTING)
    int textBg;                // engine A's BG the field text box is drawn on (0 = Gen 4's BG3)
    int offGameData;           // GameSystem -> GameData
    int offZone;               // GameData's player record: the zone (u16) the player is on, live
    int offMoveForm;           // GameData: the player's form (0 walking, 1 cycling, 2 surfing)
    int offEventData;          // GameData -> the zone's event data, which holds the zone's encounter table inline
    int offEncounterRates;     // the event data's encounter table: 7 rate bytes (grass, dark grass, rustling grass,
                               // surf, rippling surf, fishing, rippling fishing)
    uint32_t bgmDepth;         // the BGM stack's depth (u32); currentBgm is its first entry's song, 0x1C an entry
    // A battle engine of the hack's own (Origin HeartGold): no BattleSystem / BattleContext, but a manager whose static
    // pointer is here, its touch screen's controller at offBattleUi and that controller's input handler at offUiHandler -
    // set only while the battle waits for a tap (the commands, the moves, the party). 0 = HeartGold's battle.
    uint32_t battleManagerPtr;
    int offBattleUi;
    int offUiHandler;
    // Which panel waits: the manager's UI object at offBattlePanels runs the panel's handler at offPanelFn, which is
    // commandsFn at the commands and movesFn at the moves. Not its id: on the way back to the commands the id still says
    // the moves (or the party) for a few frames while the commands' handler already runs. Gen4Reader.kt's
    // readManagedBattleInput reads the same.
    int offBattlePanels;
    int offPanelFn;
    uint32_t commandsFn;
    uint32_t movesFn;
    // The learn prompts run with the touch controller's input handler at 0, so neither the panel's function nor the handler
    // says the touch screen is wanted. offBattleStage is a u32 in the manager that reads learnListStage while the forget-a-move
    // list is up; touchMenuPtr is the static pointer to the touch menu's work, which knows a YES / NO (offMenuKind).
    int offBattleStage;
    uint32_t learnListStage;
    uint32_t touchMenuPtr;
    // Black 2's battle engine as a Gen 4 game's child process (Platinum Reforged): the template that child starts from and,
    // while it runs, the static pointer to the engine's proc system (offCurrentProc, offProcWork, offClient, ... as in Gen 5).
    // battleTemplate stays the game's own engine, which its link and Battle Frontier battles still use. 0 = no such engine.
    uint32_t battle5Template;
    uint32_t battle5ProcSys;
    // The game is played on the DS's lower screen, where its 3D engine draws (Pokemon Conquest: the map of Ransei and the
    // battlefields; its upper screen only tells about them). Such a cart's main screen is that one: the cores hand it out
    // as the "top" picture (with EXPAND's margins) and the upper screen as the other, and the stylus goes to the main one.
    int playsLower;
    // The picture its map scrolls behind the 3D (pk_nds_wide_map_picture's struct); 0: none.
    uint32_t mapPicture;
    // Where it keeps the pointer to its running story's state (the scene in bits 8-11 of its first word); 0: not such a game.
    uint32_t session;
    // battleManagerPtr's engine: panel handlers that run with the touch controller's handler still set while the touch screen
    // asks for nothing. Read as a prompt, one put the touch screen over the companion after every move. 0 = none. Quiet only
    // under panelInputFn: after a faint the party waits under a handler of its own with the last quiet panel still set.
    uint32_t quietPanelFns[3];
    uint32_t panelInputFn;
    // In touchMenuPtr's work: the panel it shows (a byte, menuAsks for a YES / NO) and the byte set while that panel takes a
    // tap. Both are needed: the kind outlives its panel, and the ready byte stays set after a battle was fled.
    int offMenuKind;
    int offMenuReady;
    int menuAsks;
} PkNdsFieldGame;

// pk_wide.h's PK_FIELD_* bits, which the engine already reads, plus two the DS sets:
#define PK_NDS_FIELD_KNOWN 1
#define PK_NDS_FIELD_LOCKED 2
#define PK_NDS_FIELD_BATTLE 4
#define PK_NDS_FIELD_TEXT 8
#define PK_NDS_FIELD_BIKE 16
#define PK_NDS_FIELD_WILD_HELD 32
#define PK_NDS_FIELD_SURF 64
#define PK_NDS_FIELD_AVATAR 128
/** The overworld itself is on screen (the field map process runs, no child process over it). */
#define PK_NDS_FIELD_SCREEN 256
/** A menu screen (the party, the bag, the Pokédex, ...) runs over the field as its child process. */
#define PK_NDS_FIELD_MENU 512
/** A battle waits for the player's command (pk_nds_battle_command is PK_NDS_BATTLE_SELECTING): SMART FF's 1x. */
#define PK_NDS_FIELD_BATTLE_INPUT 1024
/** The game wants its touch screen now - one screen's DS LAYOUT floats it in over the game (HeartGold / SoulSilver, Black /
 * White: the X menu, a menu screen, a battle's bag / party / prompts; Platinum: a menu screen, a battle's; pk_nds_field.cpp's
 * touch rules). */
#define PK_NDS_FIELD_TOUCH 2048
/** A battle's command or move panel is on the touch screen (BATTLE BUTTONS take its place where they can). */
#define PK_NDS_FIELD_TOUCH_BATTLE_MENU 4096
/** A menu screen whose page is all on the touch screen (HG/SS's party list, options, the Pokédex's first page; Black /
 * White's party, bag, trainer card, options): it floats in alone, not beside the top screen. */
#define PK_NDS_FIELD_TOUCH_ONLY 8192
/** The touch screen PK_NDS_FIELD_TOUCH wants is a new one the game fades in first (a battle's bag / party): it floats in
 * once that's done, not over the old screen fading out. */
#define PK_NDS_FIELD_TOUCH_FADES 16384
/** The top screen / the touch screen is one colour (black between scenes, a fade's end; pk_nds.cpp's oneColour). */
#define PK_NDS_FIELD_DARK_TOP 32768
#define PK_NDS_FIELD_DARK_BOTTOM 65536
/** A menu screen all on the top screen, its touch screen only a picture (Platinum's party and options): one screen's DS
 * LAYOUT keeps the game alone, not side by side. */
#define PK_NDS_FIELD_TOP_ONLY 131072
// A game that is no field (Pokemon Conquest's maps and scenes): what's on the main screen is there for EXPAND to widen, and
// nothing that waits for a field (the HUD, AUTO-RUN, PC, FLY) belongs over it.
#define PK_NDS_FIELD_STAGE 524288
/** HeartGold / SoulSilver: something on the overworld holds the touch screen: the X menu's task (itself or under what
 * it called), or a script's screen (a YES / NO, a menu, a Mart's list, the bank's pad). (262144 is GameField.WINDOW's.) */
#define PK_NDS_FIELD_OVERWORLD_TOUCH 1048576
/** The touch screen has something to look at while the player walks (the Dowsing Machine; HeartGold / SoulSilver, Black / White
 * and their sequels): ONE SCREEN keeps it in the corner meanwhile, not over the dimmed game as PK_NDS_FIELD_TOUCH does. */
#define PK_NDS_FIELD_TOUCH_BESIDE 2097152

#ifdef __cplusplus
}
namespace melonDS { class NDS; }
/** How many of the top screen's BG3 map entries show a tile (tile number not 0) in its 24 visible rows: Platinum's
 * field text box, sign and yes / no windows (field_message.c: BG_LAYER_MAIN_3). PK_NDS_FIELD_TEXT needs some: a field
 * task alone (a warp, a door) isn't a text box. */
int pk_nds_bg3_tiles(melonDS::NDS* nds, int bg = 3);
extern "C" {
#endif

/** A game kit's DS cart (docs/plans/game-kits.md): a language port row (gamedata/nds/ports.toml's) given at run time, for
 * the cart with this header's [code] and [revision], looked up after every built-in cart. [base] its tables' cart
 * (PK_NDS_KIT_*; 0 = no kit's cart: clears it), [words] its words in pk_nds_ports_gen.h's struct order (PkNdsPort4 /
 * PkNdsPort4P / PkNdsPort5), [count] that struct's PK_NDS_PORT*_WORDS. 0 = refused (a count or a word that can't be one);
 * nothing is kept then. Set before the game starts. */
#define PK_NDS_KIT_HEARTGOLD 1
#define PK_NDS_KIT_PLATINUM 2
#define PK_NDS_KIT_BLACK 3
#define PK_NDS_KIT_BLACK2 4
/** The port number a kit's cart gets in its base's callSet range (100 / 300 / 200 + it). */
#define PK_NDS_KIT_PORT 90
int pk_nds_field_set_kit(int base, const char code[4], int revision, const uint32_t* words, int count);
/** A Boundless Black 2 build beside the ones below (a game kit's [boundless] table, docs/game-kits/README.md, or one the app
 *  read off the cart, BoundlessFinder.kt): the header's ARM9 [size] and [offset] the check below takes too; size 0 clears
 *  it. Before the game starts. */
void pk_nds_field_set_kit_arm9(uint32_t size, uint32_t offset);
struct PkNdsPort4;
struct PkNdsPort4P;
struct PkNdsPort5;
/** The kit's row of that base (pk_nds_call.cpp's functions for it), or NULL. */
const struct PkNdsPort4* pk_nds_field_kit4(void);
const struct PkNdsPort4P* pk_nds_field_kit4p(void);
const struct PkNdsPort5* pk_nds_field_kit5(void);

/** PkNdsFieldGame.gen of Pokemon Conquest: neither Gen 4's engine (0) nor Gen 5's (5). */
#define PK_NDS_GEN_CONQUEST 100

/** The host shows a game played on the DS's lower screen (PkNdsFieldGame.playsLower) the other way round: its lower screen
 * as the main picture, EXPAND's and the one that takes the stylus, the upper one as the second. Off (a host whose touches
 * only come from the second picture): both screens where the DS has them, and no EXPAND for such a game. Before its start. */
void pk_nds_field_main_first(int on);
/** [game]'s screens are handed out the other way round: played on the lower one, for a host that asked. */
int pk_nds_plays_lower(const PkNdsFieldGame* game);

/** The code a DS cart is read by, into out[5] (rom: the cart, or its start; PK_NDS_CART_CODE_LEN bytes are enough): its
 *  header's, but for three kinds of cart. A hack under a code of its own that is a retail cart edited in place goes by that
 *  cart's (Platinum Kaizo's JAK7: US Platinum). A rebuilt one that kept retail's header gets a code no cart has, its row in
 *  gamedata/nds/ports.toml (Platinum Reforged's CPUZ). And a US Platinum whose code has moved some other way is "CPU?",
 *  which nothing maps: the retail addresses would be read, and written, in the wrong places. The Kotlin twin is
 *  DsCartCode.kt's dsCartCode. */
#define PK_NDS_CART_CODE_LEN 0x44000
void pk_nds_cart_code(const uint8_t* rom, uint32_t romLen, char out[5]);

/** The table entry for this cart (its code as pk_nds_cart_code gives it, and its header's revision), or NULL. */
const PkNdsFieldGame* pk_nds_field_game(const char code[4], int revision);

/** The table entry for this cart from its bytes (header, and for a hack sharing a retail header its code: Origin
 * HeartGold's IPKJ), or NULL. */
const PkNdsFieldGame* pk_nds_field_game_rom(const uint8_t* rom, uint32_t romLen);

/** The cart is Origin HeartGold's build these tables were taken from (an IPKJ header with its code where it was mapped). */
int pk_nds_origin_heartgold(const uint8_t* rom, uint32_t romLen);
/* Boundless Black 2 (game code IMWE; Black 2's table): by its header's title, ARM9 offset and size (one of its builds'). */
int pk_nds_boundless_black2(const uint8_t* rom, uint32_t romLen);

/** The battle controller's step (BattleContext.command: CONTROLLER_COMMAND_*) while a battle runs, else -1. */
int pk_nds_battle_command(const PkNdsFieldGame* game, uint32_t (*read32)(uint32_t addr));

/**
 * EXP SHARE on the DS (the Gen 4 / Gen 5 carts with a table), after every frame: [mode] 0 off / 1 SPLIT / 2 FULL EXP /
 * 3 MODERN (Gen 4; where its code isn't found it runs as FULL EXP), [mask] the
 * party slots that aren't eggs, [patched] legacy flag (FULL's recognized patch signature is restored whenever [mode] is neither 2 nor 3,
 * including on a fresh core after loading a state saved with FULL EXP). Writes the battle's masks and puts FULL's patch
 * in or back ([write16] must also drop any compiled copy of the code). Returns whether the patch is in.
 */
bool pk_nds_exp_share_tick(const PkNdsFieldGame* game, int mode, uint32_t mask, bool patched, uint32_t (*read32)(uint32_t),
                           void (*write32)(uint32_t, uint32_t), void (*write16)(uint32_t, uint16_t));

/**
 * LEVEL CAP on the DS (Platinum, HeartGold / SoulSilver, Black / White / Black 2 / White 2 US), after every frame: [cap]
 * 1..99 (0 = none) put into the battle's EXP checks while its code is loaded, [written] the cap in now (as this returned last
 * time). Returns the cap in now (0 = the game's own 100 everywhere).
 */
int pk_nds_level_cap_tick(const PkNdsFieldGame* game, int cap, int written, uint32_t (*read32)(uint32_t),
                          void (*write16)(uint32_t, uint16_t));

/**
 * ALWAYS CATCH on the DS (Platinum US rev 1, HeartGold / SoulSilver US, Black / White / Black 2 / White 2 US / Europe),
 * after every frame: the battle's catch routine gives every ball the Master Ball's catch while [on] and its code is
 * loaded, the game's own rule again when off. Returns whether the patch is in.
 */
bool pk_nds_always_catch_tick(const PkNdsFieldGame* game, bool on, uint32_t (*read32)(uint32_t),
                              void (*write16)(uint32_t, uint16_t));

/**
 * LOW HP BEEP off on the DS (Platinum US rev 1, HeartGold / SoulSilver US; Black / White / Black 2 / White 2 US / Europe),
 * after every frame: while [quiet] and the
 * battle's code is loaded, its low-HP sound never starts (and one playing goes back to the battle's song). Returns
 * whether the patch is in.
 */
bool pk_nds_low_hp_quiet_tick(const PkNdsFieldGame* game, bool quiet, uint32_t (*read32)(uint32_t),
                              void (*write16)(uint32_t, uint16_t));

/**
 * EASY FISHING on the DS (Platinum US rev 1, HeartGold / SoulSilver US, Black / White / Black 2 / White 2 US / Europe),
 * after every frame: while [on] and the field's
 * code is loaded, every cast where something can be fished gets a bite. Returns whether the patch is in.
 */
bool pk_nds_easy_fishing_tick(const PkNdsFieldGame* game, bool on, uint32_t (*read32)(uint32_t),
                              void (*write16)(uint32_t, uint16_t));

/**
 * FIELD POISON off on the DS (Platinum US rev 1, HeartGold / SoulSilver US), after every frame: while [quiet] and the
 * field's code is loaded, a poisoned party loses no HP while walking (no flash, no fainting on the way). Returns whether
 * the patch is in.
 */
bool pk_nds_field_poison_quiet_tick(const PkNdsFieldGame* game, bool quiet, uint32_t (*read32)(uint32_t),
                                    void (*write16)(uint32_t, uint16_t));

/**
 * Gen 4's task queues never skip a frame's jobs (a flaw of the games: a VBlank as a job is being added, and the field comes
 * back from a battle with one missing - the next battle's start then hung on a black screen). Always on, after every frame:
 * found by the code itself, so every cart and hack that has it. Returns whether the fix is in.
 */
bool pk_nds_task_queue_tick(uint32_t (*read32)(uint32_t), void (*write16)(uint32_t, uint16_t));

/** What the code-patch helpers above are set to, and what they hold now, for one running game: every DS core keeps one. */
typedef struct PkNdsHelpers {
    int expShare;            /* EXP SHARE: 0 off, 1 SPLIT, 2 FULL EXP, 3 MODERN */
    uint32_t expMask;        /* the party slots that aren't eggs */
    bool expPatched;         /* FULL EXP's patch is ours (pk_nds_exp_share_tick's answer) */
    int levelCap;            /* LEVEL CAP: 1..99, 0 = none */
    int levelCapIn;          /* the cap the battle's checks hold now (0 = the game's own) */
    bool alwaysCatch;        /* ALWAYS CATCH */
    bool lowHpQuiet;         /* LOW HP BEEP off */
    bool easyFishing;        /* EASY FISHING */
    bool fieldPoisonQuiet;   /* FIELD POISON off */
} PkNdsHelpers;

/**
 * Every helper above after a frame, in this order: EXP SHARE, LEVEL CAP, ALWAYS CATCH, LOW HP BEEP, EASY FISHING, FIELD
 * POISON, Gen 4's task queue fix. The same on every DS core: only [write16] is the core's, and it must drop the core's compiled copy of the code it
 * changes (melonDS's and BananaDS's JIT.CheckAndInvalidate, DSperate's mem::store_code). [write32] writes data (the battle's
 * EXP masks). Nothing without a [game].
 */
void pk_nds_helpers_tick(const PkNdsFieldGame* game, PkNdsHelpers* helpers, uint32_t (*read32)(uint32_t),
                         void (*write32)(uint32_t, uint32_t), void (*write16)(uint32_t, uint16_t));

/** The running battle's BattleContext (Gen 4's battle engine: Platinum, HeartGold / SoulSilver), or 0: no battle, or not that engine. */
uint32_t pk_nds_battle_context(const PkNdsFieldGame* game, uint32_t (*read32)(uint32_t addr));
/** Gen 5's battle touch screen as the touch rules read it: [out] = the panel's kind, whether it takes taps, the screen
 * btlv_scd opened (2 the bag, 3 the party). 0 when there's no battle panel (not Gen 5, no battle). nds_dump's fieldinfo. */
int pk_nds_gen5_battle_panel(const PkNdsFieldGame* game, uint32_t (*read32)(uint32_t addr), int out[3]);

/** CONTROLLER_COMMAND_SELECTION_SCREEN_INPUT: the battle waits for the player's command (FIGHT / BAG / POKéMON / RUN, a
 * move, a target - and the bag or party opened from there). */
#define PK_NDS_BATTLE_SELECTING 5

/** EXPAND carries [game]'s battles into the margins (its background, 3D, HP boxes and text box: tuned on HG/SS). Not
 * Black's: its battle is all 3D (pk_nds_battle_3d) and the carried HP boxes streaked across the margins. */
int pk_nds_battle_margins(const PkNdsFieldGame* game);

/** [game]'s battle is all 3D - sky, ground, platforms and the Pokemon (Black) - so EXPAND draws its margins as it does
 * the overworld's: the 3D past the screen, the 2D over it carried where it crosses the screen's edge. */
int pk_nds_battle_3d(const PkNdsFieldGame* game);

/** [game]'s battle command while the player chooses (Gen 4's PK_NDS_BATTLE_SELECTING; Gen 5's adapter has its own). */
int pk_nds_battle_selecting(const PkNdsFieldGame* game);

/** Before the overworld exists ([bits] only PK_NDS_FIELD_KNOWN: the title, the main menu, the new game's intro), the touch
 * screen a Gen 4 game wants there: its naming screen (the player's and the rival's names), known by engine A's DISPCNT
 * ([dispCntA]), since nothing the field read follows runs yet (GitHub #490). PK_NDS_FIELD_TOUCH or 0. */
int pk_nds_field_screen_touch(const PkNdsFieldGame* game, int bits, uint32_t dispCntA);

/** The screens' own say, added to [bits] (the field read's) by each DS core: [darkTop] / [darkBottom] whether each screen is
 * one colour this frame. A blank top over a lit touch screen is the touch screen's moment (the main menu's CONTINUE, a
 * question asked down there: PK_NDS_FIELD_TOUCH) - but not on the overworld or in a battle, where it's a fade or a flash
 * (HeartGold's wild encounter turns the top screen one colour for ~6 frames first, a move's flash for a few), and the touch
 * rules already say what those scenes want: read as wanted, the touch screen floated in with its loading dots before every
 * battle (Discord, 1.6.1 and 1.6.2-beta.1). Then PK_NDS_FIELD_DARK_TOP / _BOTTOM. */
int pk_nds_field_screen_bits(int bits, bool darkTop, bool darkBottom);

/** STEADY FF music: whether the song the game plays can be copied now (pk_nds_music copies what's playing, frozen):
 * -1 while it can't - a volume fade runs, or (Gen 5) the song's own sequence player is missing (not started yet), paused
 * or not yet back to its volume (a song resumed after a battle: paused at 0 for a few frames, then a short fade in) - else
 * the player's index << 16 | the volume it's at (0 faded out; Gen 4: 0x7F00, no player read), which a copy already
 * playing compares: another one means the game paused, faded or resumed the song since (the copy is taken again, or
 * faded out with it). */
int pk_nds_bgm_settle(const PkNdsFieldGame* game, uint32_t (*read32)(uint32_t addr));

/** The cart's own grass / surf rates by map header id: [map, grass, surf] triples (n triples; the app's generated tables,
 * Gen4World.wildRates). WILD ENCOUNTERS back on puts a map's rates back from here when they're still 0 - a hold this
 * process no longer remembers, from a resume state taken while it was off. Emu thread. */
void pk_nds_field_set_rates(const int32_t* triples, int n);

/** OTHER VERSION (HeartGold / SoulSilver): [map header id, offset, this game's species, the other's] quads (n of them,
 * Gen4World.otherVersionSlots; 0 = a game without it). [on]: every ~2 s on the free field each such slot of the loaded wild
 * table gets one version's species or the other's at random, so wild Pokémon can be either game's. Off: this game's species
 * go back into the slots that hold the other's, now and after a state load. The slots stay for the process, so every DS
 * game's start says its own. Emu thread. */
void pk_nds_field_set_other_version(const int32_t* quads, int n, int on);

/** WILD PIN (Gen 5): zone [zone]'s encounter table slots [first] .. [first] + [count] (at most 12; the cart's own
 * {species, min, max} words in [orig], species without its form) held as [species] at [min]..[max] on the free field
 * until a wild battle starts (then out, the pin ended), the player leaves the zone, or a call with [zone] -1 takes it out.
 * Emu thread. */
void pk_nds_field_set_wild_pin(int zone, int first, int count, const uint32_t* orig, int species, int min, int max);
/** WILD PIN (Gen 4): map header [map]'s loaded encounter table (Platinum's WildEncounters, HG / SS's EncounterData, at
 * MapHeaderData + 0x920) rewritten while the pin is in, [n] writes of three words each: offset in the table | width (1, 2,
 * 4) << 16 | 1 << 24 when the value now must be [orig] (the cart's, else the pin is refused), [orig], [value]. Same
 * rules as Gen 5's: in on the free field, out as a wild battle starts (the pin ended), a trainer's keeps it; the other
 * call's [zone] -1 takes it out. Emu thread. */
void pk_nds_field_set_wild_pin_writes(int map, const uint32_t* triples, int n);
/** The pin now: 0 none, 1 waiting for its zone, 2 in, 3 ended by its wild battle, 4 refused (the table wasn't the
 * cart's). Emu thread. */
int pk_nds_field_wild_pin_state(void);

/** Forget the previous RAM image's held rates after reset or state load. Emu thread. */
void pk_nds_field_reset_wild(void);

/** This frame's bits for [game], reading main RAM through [read32] (0 = unreadable). With [wildOff], WILD ENCOUNTERS
 * OFF: while the field is free, the current map's grass and surf encounter rates are held at 0 through [write32] (the
 * game never rolls a random encounter; fishing and scripted battles are untouched) - PK_NDS_FIELD_WILD_HELD while
 * they are; off again, the rates go back (a new map loads its own anyway). */
int pk_nds_field_state(const PkNdsFieldGame* game, uint32_t (*read32)(uint32_t addr),
                       void (*write32)(uint32_t addr, uint32_t value), int wildOff);

/** DS LAYOUT on one screen: the X menu comes back after a menu screen left by touch too (pk_nds_field.cpp). Call on the
 * screen's closing fade. */
void pk_nds_field_keep_start_menu(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t));

/** EXPAND in HeartGold / SoulSilver and Platinum: before a frame ([hide] 1), the props of a loaded map chunk in another
 * area than the player's that the game made model 0 (their model isn't this area's: a box only EXPAND's margins show)
 * are marked culled (Platinum: hidden); after it ([hide] 0), they are put back, so a state between frames never keeps
 * them. */
void pk_nds_field_foreign_props(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                                int hide);

#ifdef __cplusplus
}
#endif
