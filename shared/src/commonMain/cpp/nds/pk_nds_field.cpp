// See pk_nds_field.h. Addresses from pret/pokeplatinum's .xMAP (it builds the retail ROM byte for byte), struct
// offsets from its headers, both checked on headless captures (nds_dump's fieldinfo: the field, a text box, the X
// menu, the party screen, a battle). RAM only, through the callbacks, so the Linux host builds it beside DSperate
// (linux/dsperate/); the one read of melonDS itself, pk_nds_bg3_tiles, is in pk_nds_field_gpu.cpp.

#include "pk_nds_field.h"
#include "pk_nds_code_settle.h"
#include "pk_nds_boundless_gen.h"
#include "pk_nds_ports_gen.h"

#include <stddef.h>
#include <string.h>

#include <unordered_map>
#include <utility>
#include <vector>

static const PkNdsFieldGame PLATINUM_US_REV1 = {
    "Platinum (USA, rev 1)",
    0x021C07DC,   // sFieldSystem
    0x020EA358,   // gBattleApplicationTemplate
    0x00, 0x10, 0x3C, 0x68,
    0x1C,
    // MapHeaderData: 4 counts + 4 pointers, tmpEventsBuf[512], initScripts[64], then WildEncounters: grass rate first,
    // surf's after 12 grass slots and the swarm / time / radar / form / dual-slot tables (checked on Route 201: 30, 0)
    0x14, 0x920, 0x920 + 0xCC,
    0x1C,
    0x021D0F69,   // FieldMap_Main (overlay 5)
    // sSoundSystem (0x02101DF8) + 0xBCD0C: found by Sound_Impl_GetCurrentBGM's answer (Twinleaf 0x409, Route 201 0x41A),
    // the only u16 there holding both
    0x021BEB04,
    0x021CAF64,   // sSeqPlayer (libnnssnd's player.c)
    0,
    1,
    0x30,         // BattleSystem.battleCtx (Gen4Reader.kt; checked on retail Platinum)
    0x08,         // BattleContext.command follows two four-byte battler-state arrays
};

// French Platinum, CPUF rev 0 (SHA-1 62f9ec7a…): the US cart's code with its globals 0x1E0 higher and the battle template
// 0x88 (each word found through the US code that uses it, scripts/port_nds.py). The structs are the US cart's.
static const PkNdsFieldGame PLATINUM_FR = {
    "Platinum (France)",
    0x021C09BC,   // sFieldSystem
    0x020EA3E0,   // gBattleApplicationTemplate
    0x00, 0x10, 0x3C, 0x68,
    0x1C,
    0x14, 0x920, 0x920 + 0xCC,
    0x1C,
    0x021D1149,   // FieldMap_Main (overlay 5)
    0x021BECE4,   // sSoundSystem (0x02101FD8) + 0xBCD0C
    0x021CB144,   // sSeqPlayer
    0,
    8,
    0x30,
    0x08,
};

// Diamond / Pearl (USA, rev 5: ADAE / APAE, SHA-1 a46233d8… / 99083bf1…): Platinum's ancestor, with nothing built to take a
// .xMAP from. Each word is pret/pokediamond's asm (its labels carry their addresses) checked in dumps of the headless
// Diamond save (DEVELOPMENT.md's "Diamond / Pearl"): sFieldSystem the one static that points at the FieldSystem whose
// saveData (+0xC) is sSaveDataPtr's and that the ARM9's code loads (0x02037300 ...); FieldSystem (field_system.h) has the
// process manager at 0, the task manager 0x10, the map's events 0x14 (sub_02034A60: their wild encounters at 0x920, the
// encounter file's layout, Platinum's: the surf rate 0xCC on), the Location 0x1C, the PlayerAvatar 0x38 (its state at
// 0x18) and the field map's running word 0x64 (ov05_021D767C ends the map once it's 0). The battle starts from
// UNK_020F2D94 (sub_0203780C: init 0x020377F1, overlay 11); the field map's main is ov05_021D767C. Pearl's code is
// Diamond's at every one of these addresses (the same save, the same reads). No STEADY music words yet.
static const PkNdsFieldGame DIAMOND_PEARL_US = {
    "Diamond / Pearl (USA, rev 5)",
    0x021C5A08,   // sFieldSystem
    0x020F2D94,   // the battle's OverlayManagerTemplate (UNK_020F2D94)
    0x00, 0x10, 0x38, 0x64,
    0x18,
    0x14, 0x920, 0x920 + 0xCC,
    0x1C,
    0x021D767D,   // ov05_021D767C: the field map's main
    0,
    0x021D1E14,   // sSeqPlayer
    0,
    11,
    0x30,         // BattleSystem's BattleContext
    0x08,         // BattleContext.command
};

// HeartGold / SoulSilver (USA): pret/pokeheartgold's .xMAP (the same in both games' builds, compared) and field_system.h, checked on
// the player's saves headless. FieldSystem: processManager 0, taskman 0x10, mapEvents 0x14 (MapEvents' wildEncounters at
// 0x920: u8 walking rate, then u8 surfing), location 0x20, playerAvatar 0x40 (PlayerAvatar.state at 0x18), runningFieldMap
// 0x6C. The field map's main (pk_nds_call's hook) is ov01_02206378's: the same word in both games.
static const PkNdsFieldGame HEARTGOLD_US = {
    "HeartGold / SoulSilver (USA)",
    0x021D4158,   // sFieldSysPtr
    0x020FA484,   // gOverlayTemplate_Battle
    0x00, 0x10, 0x40, 0x6C,
    0x18,
    0x14, 0x920, 0x921,
    0x20,
    0x021E5BE5,   // ov01_02206378's main (the field map's OverlayManagerTemplate)
    0x021D0554,   // sSoundWork (0x02111958) + 0xBEBFC: currentSeqNo, GF_GetCurrentPlayingBGM's answer
    0x021DF984,   // sSeqPlayer
    1,
    2,
    0x30,         // BattleSystem.ctx
    0x08,         // BattleContext.command (5 at the command menus, 22 running a move's script: headless dumps)
};

// German HeartGold, IPKD rev 0 (SHA-1 13b6853a…): ARM9's SaveData / FieldSystem and sound literal pools,
// gOverlayTemplate_Battle's reference in sub_02087C38, and overlay 1's field-map template. Structs and the
// callSet 2 function addresses are shared with the US carts (checked against the German ARM9).
static const PkNdsFieldGame HEARTGOLD_DE = {
    "HeartGold / SoulSilver (Germany)",
    0x021D4138,   // sFieldSysPtr
    0x020FA438,   // gOverlayTemplate_Battle
    0x00, 0x10, 0x40, 0x6C,
    0x18,
    0x14, 0x920, 0x921,
    0x20,
    0x021E5BC5,   // ov01_02206378's main in German overlay 1
    0x021D0534,   // sSoundWork (0x02111938) + 0xBEBFC
    0x021DF964,   // sSeqPlayer
    1,
    2,
    0x30,
    0x08,
};

// French HeartGold / SoulSilver, IPKF / IPGF rev 0 (SHA-1 dba64620… / 6ed98d44…): the US carts' code, the same word in both
// games, their globals and field overlays 0x20 higher, the battle template 0x1C lower (scripts/port_nds.py). The callSet 2
// functions sit low in the ARM9, where nothing moved.
static const PkNdsFieldGame HEARTGOLD_FR = {
    "HeartGold / SoulSilver (France)",
    0x021D4178,   // sFieldSysPtr
    0x020FA468,   // gOverlayTemplate_Battle
    0x00, 0x10, 0x40, 0x6C,
    0x18,
    0x14, 0x920, 0x921,
    0x20,
    0x021E5C05,   // ov01_02206378's main in French overlay 1
    0x021D0574,   // sSoundWork (0x02111978) + 0xBEBFC
    0x021DF9A4,   // sSeqPlayer
    1,
    2,
    0x30,
    0x08,
};

// Origin HeartGold (v4.0.3, English patch 1.0.0; header IPKJ rev 0): Yannanfei TB's hack, rebuilt by Alex on hg-engine over
// the Japanese HeartGold, patched to English. Every global and overlay sits elsewhere than the US cart's, so each word was
// found again through the US code that uses it (pret/pokeheartgold's .xMAP, BLs and pool words masked: SaveData_Get,
// Field_NewGame_AppInit, the battle launchers, GetSoundDataPointer, NNS_SndPlayer's) and checked headless on a new game.
// The structs are HeartGold's. A real Japanese HeartGold shares the header, so [ORIGIN_HEARTGOLD_SIG] is checked first.
static const PkNdsFieldGame ORIGIN_HEARTGOLD = {
    "Origin HeartGold",
    0x021D31F4,   // sFieldSysPtr
    0x020F70B8,   // gOverlayTemplate_Battle
    0x00, 0x10, 0x40, 0x6C,
    0x18,
    0x14, 0x920, 0x921,
    0x20,
    0x021E4C51,   // FieldMap_Main in its overlay 1
    0x021CF39C,   // sSoundWork (0x021107A0) + 0xBEBFC
    0x021DEA04,   // sSeqPlayer
    1,
    7,
    0, 0,         // no BattleSystem / BattleContext: its battle engine is its own (battleManagerPtr below)
    0,
    0, 0, 0, 0, 0,
    0, 0,
    0, 0, 0, 0,
    0,
    0,
    0, 0, 0, 0, 0,
    0,
    // Its battle manager (0x274 bytes, made by its overlay 14's battle init, which gOverlayTemplate_Battle runs): its
    // touch screen's controller at +0x238, whose +0x10 is the input handler while the battle waits for the player (headless:
    // 0x0220368D at the commands and the moves, 0x02203B61 at the party after a faint, 0 while the turn plays). Its
    // UI object at +0x234 runs the waiting panel's handler at +0x57C: 0x02202445 the commands, 0x02202F4D the moves
    // (0x02202955 the bag, 0x0220270D the party; a wild and a trainer battle headless).
    0x02255BAC, 0x238, 0x10, 0x234, 0x57C, 0x02202445, 0x02202F4D,
    // The move-learning prompts (headless, a level-up with four moves known): the handler is 0 through them. The manager's
    // u32 at +0x26C reads 9 while the forget list is up (it is also 9 in the bag and the party, whose handler is set). A
    // YES / NO is the touch menu's panel 4 (1 the commands, 2 the moves). Not the panel object's +0x508: that is the last
    // message's first argument, which a double battle leaves set through whole turns.
    0x26C, 9, 0x02255B94,
    0, 0,
    0, 0, 0,
    // The panel sliding away once a pick is made, the empty one it leaves until the turn starts (18 frames together after a
    // move, headless), and RUN's, which stays for the refusal in a trainer's battle.
    { 0x02202125, 0x022021F1, 0x022025CD }, 0x0220368D,
    0x3D0, 0x1B1, 4,
};

// Black (USA / Europe, IRBO rev 0): no decomp, so from headless captures (nds_dump dumps of the field, a text box, the X
// menu, the party screen and a Battle Subway battle, diffed; the heap's blocks carry their source file's name). The
// GameSystem is procsys.c's proc work, its pointer static; its proc system's running proc names its overlay (21 the field
// map, 91 the party list, 93 the battle); the battle's main module -> client 0 -> its adapter, whose command is 3 while
// the player chooses (FIGHT / the moves) and 8 while the turn plays.
static const PkNdsFieldGame BLACK_US = {
    "Black (USA / Europe)",
    0x02146248,   // the GameSystem
    0,
    0, 0, 0, 0,
    0,
    0, 0, 0,
    0,
    0,            // no field map hook: PC / FLY take the GameSystem's event check's place (pk_nds_call.cpp's Gen5Fns)
    0x020AA1BC,   // the BGM stack's first song (u16; 0x1C an entry, the depth at bgmDepth)
    0x0214E024,   // sSeqPlayer (NitroSDK's, 16 x 0x44: player 6 plays the field's song, 12 a battle's)
    0,
    3,            // pk_nds_call's Gen 5 jobs (BLACK there)
    0, 0,
    5,
    0x08, 0x08, 0x04, 21, 93,
    0x14, 0x18,
    0x14, 0x10, 0x50, 0x0F,
    3,
    1,            // the field's message window: engine A's BG1 (192 tiles while one is up, none on the free field)
    0x1C,         // GameData
    0x114,        // its player record's zone (then fx32 x / y / z)
    0x154,        // the move form (1 on the Bicycle, Y > Bicycle and back)
    0x158,        // EVENTDATA_SYSTEM
    0x38,         // its encounter table: the season's block of /a/1/2/6, rates first (Route 1: 08 08 01 03 01 32 01)
    0x020AA1B0,   // the BGM stack's depth: 0 on the field, 1 in a battle
};

// White (USA / Europe, IRAO rev 0): Black's code, its statics and overlays 0x20 higher (each word found through the code
// that uses it in both carts, then checked in White's headless captures of the same save); the structs are Black's.
static const PkNdsFieldGame WHITE_US = {
    "White (USA / Europe)",
    0x02146268,   // the GameSystem
    0,
    0, 0, 0, 0,
    0,
    0, 0, 0,
    0,
    0,
    0x020AA1DC,   // the BGM stack's first song
    0x0214E044,   // sSeqPlayer
    0,
    4,            // pk_nds_call's Gen 5 jobs (WHITE there)
    0, 0,
    5,
    0x08, 0x08, 0x04, 21, 93,
    0x14, 0x18,
    0x14, 0x10, 0x50, 0x0F,
    3,
    1,
    0x1C,
    0x114,
    0x154,
    0x158,
    0x38,
    0x020AA1D0,   // the BGM stack's depth
};

// French Black / White, IRBF / IRAF rev 0 (SHA-1 a559da54… / 28f07591…): the US / Europe carts' code, their statics and
// field overlays 0x80 lower (scripts/port_nds.py), the structs and overlay numbers the same.
static const PkNdsFieldGame BLACK_FR = {
    "Black (France)",
    0x021461C8,   // the GameSystem
    0,
    0, 0, 0, 0,
    0,
    0, 0, 0,
    0,
    0,
    0x020AA13C,   // the BGM stack's first song
    0x0214DFA4,   // sSeqPlayer
    0,
    9,            // pk_nds_call's Gen 5 jobs
    0, 0,
    5,
    0x08, 0x08, 0x04, 21, 93,
    0x14, 0x18,
    0x14, 0x10, 0x50, 0x0F,
    3,
    1,
    0x1C,
    0x114,
    0x154,
    0x158,
    0x38,
    0x020AA130,   // the BGM stack's depth
};

static const PkNdsFieldGame WHITE_FR = {
    "White (France)",
    0x021461E8,   // the GameSystem
    0,
    0, 0, 0, 0,
    0,
    0, 0, 0,
    0,
    0,
    0x020AA15C,   // the BGM stack's first song
    0x0214DFC4,   // sSeqPlayer
    0,
    10,            // pk_nds_call's Gen 5 jobs
    0, 0,
    5,
    0x08, 0x08, 0x04, 21, 93,
    0x14, 0x18,
    0x14, 0x10, 0x50, 0x0F,
    3,
    1,
    0x1C,
    0x114,
    0x154,
    0x158,
    0x38,
    0x020AA150,   // the BGM stack's depth
};

// Black 2 (USA / Europe, IREO rev 0): a new build of Black's engine, so every static moved, but the GameSystem, its procs,
// the GameData and the battle module keep Black's shapes (headless captures of the player's save, each word found again
// through the code that uses it in Black and Black 2). The field map is overlay 36, the battle 167.
static const PkNdsFieldGame BLACK2_US = {
    "Black 2 (USA / Europe)",
    0x021410F4,   // the GameSystem
    0,
    0, 0, 0, 0,
    0,
    0, 0, 0,
    0,
    0,
    0x0209DA80,   // the BGM stack's first song
    0x02148EE4,   // sSeqPlayer
    0,
    5,            // pk_nds_call's Gen 5 jobs (BLACK2 there)
    0, 0,
    5,
    0x08, 0x08, 0x04, 36, 167,
    0x14, 0x18,
    0x14, 0x10, 0x50, 0x0F,
    3,
    1,
    0x1C,
    0x114,
    0x154,
    0x158,
    0x38,
    0x0209DA74,   // the BGM stack's depth
};

// White 2 (USA / Europe, IRDO rev 0): Black 2's code with its statics and overlays 0x40 higher (each word found through
// the code that uses it in both carts, then checked in White 2's headless captures of the player's save).
static const PkNdsFieldGame WHITE2_US = {
    "White 2 (USA / Europe)",
    0x02141134,   // the GameSystem
    0,
    0, 0, 0, 0,
    0,
    0, 0, 0,
    0,
    0,
    0x0209DAC0,   // the BGM stack's first song
    0x02148F24,   // sSeqPlayer
    0,
    6,            // pk_nds_call's Gen 5 jobs (WHITE2 there)
    0, 0,
    5,
    0x08, 0x08, 0x04, 36, 167,
    0x14, 0x18,
    0x14, 0x10, 0x50, 0x0F,
    3,
    1,
    0x1C,
    0x114,
    0x154,
    0x158,
    0x38,
    0x0209DAB4,   // the BGM stack's depth
};

// WILD ENCOUNTERS OFF's hold: the MapHeaderData whose rates it zeroed, for which map, and their values before.
// Pokemon Conquest (VPYT rev 0 / 1, VPYP, VPYJ): a game of its own, not Gen 4 / 5's engine (docs/DEVELOPMENT.md's "Pokemon
// Conquest"): no overworld, no wild rates, none of the helpers above - only where it's played and what its 3D shows.
static PkNdsFieldGame conquestGame(uint32_t moved)
{
    PkNdsFieldGame g {};
    g.name = "Conquest";
    g.gen = PK_NDS_GEN_CONQUEST;
    g.playsLower = 1;
    g.mapPicture = 0x020CC3C0 + moved;
    g.session = 0x020C4D84 + moved;
    return g;
}
static const PkNdsFieldGame CONQUEST = conquestGame(0), CONQUEST_JAPAN = conquestGame(0x40);

static uint32_t heldData, heldMap, heldGrass, heldSurf;
static int holding;

// The cart's rates by map header id (pk_nds_field_set_rates), and the map ON last checked against them.
static std::unordered_map<uint32_t, std::pair<uint32_t, uint32_t>> cartRates;
static uint32_t checkedData, checkedMap;
static int checked;

// OTHER VERSION (pk_nds_field_set_other_version): by map header id, the loaded EncounterData's slots that differ between
// the two versions, (offset, this game's species, the other's); the frames until the next roll. Off, the slots are kept to
// put this game's species back where a roll (or a state saved while it was on) left the other's: due after each change of
// the setting and each new RAM image, done once on the field.
struct OtherSlot { uint32_t offset; uint16_t own, other; };
static std::unordered_map<uint32_t, std::vector<OtherSlot>> otherSlots;
static int otherRollIn, otherOn, otherBackDue;
static uint32_t otherRng = 0x9E3779B9u;

void pk_nds_field_set_other_version(const int32_t* quads, int n, int on)
{
    otherSlots.clear();
    for (int i = 0; i < n; i++)
        otherSlots[(uint32_t) quads[4 * i]].push_back({ (uint32_t) quads[4 * i + 1], (uint16_t) quads[4 * i + 2], (uint16_t) quads[4 * i + 3] });
    otherRollIn = 0;
    otherOn = on;
    otherBackDue = !on;
}

// A u16 in RAM, through the aligned word.
static uint16_t read16(uint32_t (*read32)(uint32_t), uint32_t a)
{
    return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8));
}

static void write16(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t a, uint16_t v)
{
    int shift = (a & 2) * 8;
    uint32_t w = read32(a & ~3u);
    write32(a & ~3u, (w & ~(0xFFFFu << shift)) | ((uint32_t) v << shift));
}

// Every ~2 s on the free field: each differing slot of the loaded table set to one version's species or the other's, a
// coin flip each, so an encounter's slot is either game's about half the time. Only a slot holding one of the two is
// touched (the table is that map's), and a new map loads its own table anyway.
static void rollOtherVersion(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t table, uint32_t map)
{
    if (!otherOn || otherSlots.empty() || --otherRollIn > 0) return;
    otherRollIn = 120;
    auto it = otherSlots.find(map);
    if (it == otherSlots.end()) return;
    for (const OtherSlot& s : it->second) {
        uint16_t now = read16(read32, table + s.offset);
        if (now != s.own && now != s.other) continue;
        otherRng = otherRng * 1664525u + 1013904223u;
        uint16_t want = (otherRng >> 31) ? s.other : s.own;
        if (now != want) write16(read32, write32, table + s.offset, want);
    }
}

// The loaded table's slots back to this game's own species (a pin going in checks them against the cart's: [pinField4]).
static void ownVersionBack(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t table, uint32_t map)
{
    auto it = otherSlots.find(map);
    if (it == otherSlots.end()) return;
    for (const OtherSlot& s : it->second)
        if (read16(read32, table + s.offset) == s.other) write16(read32, write32, table + s.offset, s.own);
}

void pk_nds_field_set_rates(const int32_t* triples, int n)
{
    cartRates.clear();
    for (int i = 0; i < n; i++)
        cartRates[(uint32_t) triples[3 * i]] = { (uint32_t) triples[3 * i + 1], (uint32_t) triples[3 * i + 2] };
    checked = 0;
}

// PLAYER_AVATAR_* (constants/player_avatar.h)
enum { AVATAR_WALKING = 0, AVATAR_CYCLING = 1, AVATAR_SURFING = 2 };

// Origin HeartGold's cart: SaveData_Get's literal pool (0x0202773C in its ARM9, which the cart keeps uncompressed at 0x4000)
// holds the save's static block (its SaveData pointer 4 bytes in: `ldr r0, [r0, #4]`, where the US cart's has the pointer
// alone). Another build of the hack (or a real Japanese HeartGold) moves it, and gets no table.
static const uint32_t ORIGIN_HEARTGOLD_SIG_OFFSET = 0x4000 + 0x2773C, ORIGIN_HEARTGOLD_SIG = 0x021D11B0;

int pk_nds_origin_heartgold(const uint8_t* rom, uint32_t romLen)
{
    if (!rom || romLen < ORIGIN_HEARTGOLD_SIG_OFFSET + 4 || memcmp(rom + 0xC, "IPKJ", 4) != 0 || rom[0x1E] != 0) return 0;
    const uint8_t* w = rom + ORIGIN_HEARTGOLD_SIG_OFFSET;
    return (uint32_t) (w[0] | w[1] << 8 | w[2] << 16 | (uint32_t) w[3] << 24) == ORIGIN_HEARTGOLD_SIG;
}

// Boundless Black 2 (BoundlessBlack2.kt): Black 2 edited in place under the game code IMWE, its ARM9 stored again at
// the cart's end with 167 KB of added code. Retail's ARM9 with hooks, every overlay and static where Black 2 has it (a
// new game played headless: the field, a trainer battle's commands, PC anywhere, EXPAND's counts as retail's), so it
// runs on Black 2's table. Told by the header's title, ARM9 offset and size: a row of gamedata/nds/boundless.toml's, or a
// build the app read off the cart or a game kit (pk_nds_field_set_kit_arm9); another gets no table. The Definitive
// Editions and Overworld Encounters change field overlays in place, none at an address the tables here or pk_nds_call use.
static uint32_t kitArm9Size, kitArm9Offset;

void pk_nds_field_set_kit_arm9(uint32_t size, uint32_t offset)
{
    kitArm9Size = size >= 0x80000u && size <= 0x200000u && offset >= 0x4000u ? size : 0;
    kitArm9Offset = kitArm9Size ? offset : 0;
}

int pk_nds_boundless_black2(const uint8_t* rom, uint32_t romLen)
{
    if (!rom || romLen < 0x30 || memcmp(rom + 0xC, "IMWE", 4) != 0 || rom[0x1E] != 0) return 0;
    if (memcmp(rom, "POKEMON B2", 10) != 0) return 0;
    const uint8_t* o = rom + 0x20;
    const uint8_t* z = rom + 0x2C;
    uint32_t size = (uint32_t) (z[0] | z[1] << 8 | z[2] << 16 | (uint32_t) z[3] << 24);
    uint32_t offset = (uint32_t) (o[0] | o[1] << 8 | o[2] << 16 | (uint32_t) o[3] << 24);
    if (kitArm9Size && size == kitArm9Size && offset == kitArm9Offset) return 1;
    for (const PkNdsBoundlessBuild& b : PK_NDS_BOUNDLESS_BUILDS)
        if (offset == b.arm9Offset && size == b.arm9Size) return 1;
    return 0;
}

static int mainFirst = 0;
void pk_nds_field_main_first(int on) { mainFirst = on; }
int pk_nds_plays_lower(const PkNdsFieldGame* game) { return mainFirst && game && game->playsLower; }

const PkNdsFieldGame* pk_nds_field_game_rom(const uint8_t* rom, uint32_t romLen)
{
    if (pk_nds_origin_heartgold(rom, romLen)) return &ORIGIN_HEARTGOLD;
    if (pk_nds_boundless_black2(rom, romLen)) return &BLACK2_US;
    if (!rom || romLen < 0x20) return 0;
    char code[5];
    pk_nds_cart_code(rom, romLen, code);
    return pk_nds_field_game(code, rom[0x1E]);
}

static const PkNdsFieldGame* portGame(const char code[4], int revision);

// US Platinum's ScriptManager_Set (RAM 0x0203E880) starts so in every cart that keeps retail's code: rev 0, 1 and 10, and
// each hack edited in place (Renegade Platinum, Redux, the Following ones, Kaizo). One rebuilt from the source has it
// elsewhere.
static const uint32_t PLATINUM_PROBE = 0x3E880;
static const uint8_t PLATINUM_PROBE_CODE[8] = { 0xF8, 0xB5, 0x05, 0x1C, 0x0E, 0x1C, 0x17, 0x1C };
static const uint32_t REFORGED_ARM9_SIZE = 0x105E98;   // Platinum Reforged v0.7.4-beta

void pk_nds_cart_code(const uint8_t* rom, uint32_t romLen, char out[5])
{
    memset(out, 0, 5);
    if (!rom || romLen < 0x10) return;
    memcpy(out, memcmp(rom + 0xC, "JAK7", 4) == 0 ? "CPUE" : (const char*) rom + 0xC, 4);
    if (romLen < 0x30 || memcmp(out, "CPUE", 4) != 0) return;
    const auto word = [rom](uint32_t o) {
        return (uint32_t) (rom[o] | rom[o + 1] << 8 | rom[o + 2] << 16 | (uint32_t) rom[o + 3] << 24);
    };
    const uint32_t arm9 = word(0x20), probe = arm9 + PLATINUM_PROBE;
    if (arm9 < 0x4000 || probe < arm9 || probe > romLen - 8) return;   // no ARM9, or not all of it here: as the header says
    if (memcmp(rom + probe, PLATINUM_PROBE_CODE, 8) == 0) return;
    out[3] = rom[0x1E] == 1 && word(0x2C) == REFORGED_ARM9_SIZE ? 'Z' : '?';
}

const PkNdsFieldGame* pk_nds_field_game(const char code[4], int revision)
{
    if (memcmp(code, "VPY", 3) == 0 && (code[3] == 'T' || code[3] == 'P' || code[3] == 'J')) return code[3] == 'J' ? &CONQUEST_JAPAN : &CONQUEST;
    if (memcmp(code, "CPUE", 4) == 0 && revision == 1) return &PLATINUM_US_REV1;
    if (memcmp(code, "CPUF", 4) == 0 && revision == 0) return &PLATINUM_FR;
    if ((memcmp(code, "ADAE", 4) == 0 || memcmp(code, "APAE", 4) == 0) && revision == 5) return &DIAMOND_PEARL_US;
    if ((memcmp(code, "IPKE", 4) == 0 || memcmp(code, "IPGE", 4) == 0) && revision == 0) return &HEARTGOLD_US;
    if ((memcmp(code, "IPKD", 4) == 0 || memcmp(code, "IPGD", 4) == 0) && revision == 0) return &HEARTGOLD_DE;
    if ((memcmp(code, "IPKF", 4) == 0 || memcmp(code, "IPGF", 4) == 0) && revision == 0) return &HEARTGOLD_FR;
    if (memcmp(code, "IRBO", 4) == 0 && revision == 0) return &BLACK_US;
    if (memcmp(code, "IRAO", 4) == 0 && revision == 0) return &WHITE_US;
    if (memcmp(code, "IRBF", 4) == 0 && revision == 0) return &BLACK_FR;
    if (memcmp(code, "IRAF", 4) == 0 && revision == 0) return &WHITE_FR;
    if (memcmp(code, "IREO", 4) == 0 && revision == 0) return &BLACK2_US;
    if (memcmp(code, "IRDO", 4) == 0 && revision == 0) return &WHITE2_US;
    return portGame(code, revision);
}

static int inMainRam(uint32_t p) { return p >= 0x02000000u && p < 0x02400000u; }

// When the game wants its touch screen (PK_NDS_FIELD_TOUCH), for the games whose touch-screen moments are mapped.
// HeartGold / SoulSilver (pret/pokeheartgold, checked headless on the player's save): the X menu is the field task
// Task_StartMenu (start_menu.c), its buttons on the touch screen (its SAVE too); every menu screen it opens (party,
// bag, Pokégear, Pokédex, trainer card, options) has its controls there. A battle's touch panels hang off
// BattleSystem.battleInput: its text objects are set only while a panel is drawn; battler 0's selection step
// (BattleContext's first byte, SSI_STATE_*) is 1 / 2 at the commands, 3 / 4 the moves, 7 / 8 the bag, 9 / 10 the party.
// A menu screen whose page is the touch screen's alone: its template's init function (the child's first word) and, where
// only some pages are, the app's states (OverlayManager +0x14) on those pages as a bit mask (0 = every page). [overlay]: the
// template's overlay (its fourth word, 0 = any) for an app that loads where many others do: HeartGold's options (overlay 54)
// share their init's address with 24 other apps, its starter pick (61) among them, and Platinum's (74) with 26 - each was
// read as the options (the starter's table and Elm's words hidden behind the floating touch screen, Discord 1.6.2-beta.1).
struct PkNdsTouchApp {
    uint32_t init;
    uint32_t states;
    uint32_t overlay;
};

// HeartGold / SoulSilver's options app's overlay, and Platinum's (every language: their carts' templates).
static const uint32_t OPTIONS_OVERLAY_HGSS = 54;
static const uint32_t OPTIONS_OVERLAY_PLATINUM = 74;

struct PkNdsTouchRules {
    const PkNdsFieldGame* game;
    uint32_t startMenuTask;   // Task_StartMenu (Thumb)
    int offBattleInput;       // BattleSystem.battleInput
    int offPanelShown;        // BattleInput.textObj[]'s first pointer: NULL while no panel is drawn
    PkNdsTouchApp touchOnly[4];
    int offMenuInputState;    // FieldSystem.menuInputState: 0 buttons, 1 touch (the last input on a menu screen)
    PkNdsTouchApp topOnly[2]; // menu screens all on the top screen (their touch screen only a picture): no touch screen
    int offFieldTouch;        // FieldSystem's touch screen task (a SysTask, 0 = none): see fieldScriptMenu
};

// HeartGold / SoulSilver's touch-screen-only pages (headless, the player's saves): the party list (its summary is an app of
// its own, two screens), the options, the Pokédex's first page (states 0 / 2 / 5 opening it, 6 on it; 11 is its list, an
// INFO page on top). Everything here is the same address in both games but the Pokédex's init: SoulSilver's overlay has it
// 4 bytes earlier (its version's dex differs), so both are listed.
static const PkNdsTouchRules TOUCH_RULES[] = {
    // Origin HeartGold: its Task_StartMenu found through StartMenu_Init's pool (checked headless: the X menu's field task),
    // PartyMenuApp_Init by its code (HeartGold's, byte for byte but the calls); its options are a page of its own, all on
    // the touch screen (init 0x023DE0F9, read off the child process while it was up headless). Its Pokédex is its own too
    // (not reached headless: side by side). Its battles are pk_nds_field.cpp's managed battle (battleManagerPtr).
    { &ORIGIN_HEARTGOLD, 0x0203B3E9, 0x19C, 0x4D0, {
        { 0x02076E9D, 0 },                                      // the party
        { 0x023DE0F9, 0 },                                      // the options
    }, 0x10C, {}, 0xD8 },
    { &HEARTGOLD_US, 0x0203BEF1, 0x19C, 0x4D0, {
        { 0x02078E31, 0 },                                      // the party
        { 0x021E5901, 0, OPTIONS_OVERLAY_HGSS },                // the options
        { 0x021E5AA1, (1u << 0) | (1u << 2) | (1u << 5) | (1u << 6) },   // the Pokédex (HeartGold)
        { 0x021E5A9D, (1u << 0) | (1u << 2) | (1u << 5) | (1u << 6) },   // the Pokédex (SoulSilver)
    }, 0x10C, {}, 0xD8 },
    // German HeartGold / SoulSilver: the US apps, their overlays 0x20 lower (scripts/port_nds_fns.py, checked headless).
    { &HEARTGOLD_DE, 0x0203BEF1, 0x19C, 0x4D0, {
        { 0x02078E31, 0 },                                      // the party
        { 0x021E58E1, 0, OPTIONS_OVERLAY_HGSS },                // the options
        { 0x021E5A81, (1u << 0) | (1u << 2) | (1u << 5) | (1u << 6) },   // the Pokédex (HeartGold)
        { 0x021E5A7D, (1u << 0) | (1u << 2) | (1u << 5) | (1u << 6) },   // the Pokédex (SoulSilver)
    }, 0x10C, {}, 0xD8 },
    // The French carts: the US apps at their French addresses (the ARM9's the same, the overlays 0x20 higher).
    { &HEARTGOLD_FR, 0x0203BEF1, 0x19C, 0x4D0, {
        { 0x02078E31, 0 },                                      // the party
        { 0x021E5921, 0, OPTIONS_OVERLAY_HGSS },                // the options
        { 0x021E5AC1, (1u << 0) | (1u << 2) | (1u << 5) | (1u << 6) },   // the Pokédex (HeartGold)
        { 0x021E5ABD, (1u << 0) | (1u << 2) | (1u << 5) | (1u << 6) },   // the Pokédex (SoulSilver)
    }, 0x10C, {}, 0xD8 },
    // Platinum (pret/pokeplatinum, headless on a new game): its X menu is on the top screen (no field task to follow), its
    // battle's touch panels are HeartGold's (BattleSystem.battleSubscreen at 0x19C, its first font OAM at 0x4D0; the
    // command selection's states the same). The party and the options are top-screen pages, their touch screen a picture.
    { &PLATINUM_US_REV1, 0, 0x19C, 0x4D0, {}, 0, {
        { 0x0207E0B9, 0 },   // the party
        { 0x021D0D81, 0, OPTIONS_OVERLAY_PLATINUM },   // the options
    } },
    { &PLATINUM_FR, 0, 0x19C, 0x4D0, {}, 0, {
        { 0x0207E159, 0 },   // the party
        { 0x021D0F61, 0, OPTIONS_OVERLAY_PLATINUM },   // the options
    } },
    // Diamond / Pearl (headless on the Diamond save, Pearl's the same): Platinum's way, its X menu on the top screen, the
    // battle's touch panels Platinum's (BattleInput at BattleSystem +0x19C, whose first word is the BattleSystem) but the
    // panel's first text pointer at +0x4CC (Platinum's struct has a word more before it). The party and the options
    // (overlay 60) are top-screen pages; the bag's pockets are on the touch screen.
    { &DIAMOND_PEARL_US, 0, 0x19C, 0x4CC, {}, 0, {
        { 0x0206F3FD, 0 },       // the party
        { 0x021D74E1, 0, 60 },   // the options
    } },
};

static int pageIn(const PkNdsTouchApp* apps, int n, uint32_t (*read32)(uint32_t), uint32_t child)
{
    uint32_t init = read32(child);
    for (int i = 0; i < n; i++) {
        const PkNdsTouchApp& a = apps[i];
        if (!a.init || a.init != init) continue;
        if (a.overlay && read32(child + 0xC) != a.overlay) continue;
        if (!a.states) return 1;
        uint32_t state = read32(child + 0x14);
        return state < 32 && (a.states >> state & 1);
    }
    return 0;
}

// HeartGold / SoulSilver: a script's screen on the touch screen. The field's touch screen is a SysTask at FieldSystem
// +0xD8 (ov01_021F69C0); its data's first byte is the mode, the second its phase: 1 up and running, 2-5 the previous
// mode's screen going (the mode byte still names it), 6-7 the new one coming in. Its modes (ov01_02206C60's table, and
// who asks for each: ov01_021F6A9C's callers in pret/pokeheartgold): 0 the X menu, 1 SAVE (from the X menu, which its
// own rule covers), 2 a Poke Mart's list (shop_menu.c: the items and CANCEL all on the touch screen, the top screen only
// the field), 3 a script's menu (below), 4 the Dowsing Machine, 5 the bank's amount (ScrCmd_BankTransaction: a number
// pad, BACK / CONFIRM / QUIT), 6 and 7 screens that stay up while the player walks (7 the Union Room's), 8 the
// Pokegear's. Mode 3: the script's own SysTask at data +4 (ov27_0225C434), whose data's first word is its state
// (ov27_0225D4D4's table): 1 idle / a text box, 3 GetMenuChoice's YES / NO being set up ("Would you like to cut it?"),
// 4 it waiting for a tap, 5 the tapped button's press (then 6: the answer handed back), 7 MenuExec's menu being set up
// (the PC's DEPOSIT / WITHDRAW / MOVE, a move tutor's list), 8 it waiting for a pick, 9 the picked button's press (12
// frames: headless, SEE YA! in the PC job's menu), 10 the pick handed back. A Mart and the bank were headless on the
// player's HeartGold save (their scripts run through nds_dump): mode 2 / 5 at phase 1 while the list / the pad waits.
// Struct offsets, not addresses: the same in every language. A SysTask's data is at +0x10 (sys_task.h).
static uint32_t fieldTouchData(const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t fs)
{
    uint32_t task = t->offFieldTouch ? read32(fs + t->offFieldTouch) : 0;
    uint32_t data = inMainRam(task) ? read32(task + 0x10) : 0;
    return inMainRam(data) ? data : 0;
}

// Mode 4, up and running: the Dowsing Machine, which the player walks with.
static int fieldDowsing(const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t fs)
{
    uint32_t data = fieldTouchData(t, read32, fs);
    return data && (read32(data) & 0xFFFF) == 0x0104;
}

static int fieldScriptMenu(const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t fs)
{
    uint32_t data = fieldTouchData(t, read32, fs);
    if (!data) return 0;
    const uint32_t head = read32(data), mode = head & 0xFF, phase = (head >> 8) & 0xFF;
    if (mode == 2 || mode == 5) return phase == 1;
    if (mode != 3) return 0;
    uint32_t sub = read32(data + 4);
    uint32_t subData = inMainRam(sub) ? read32(sub + 0x10) : 0;
    if (!inMainRam(subData)) return 0;
    uint32_t state = read32(subData);
    return (state >= 3 && state <= 5) || (state >= 7 && state <= 9);
}

// The X menu's task, or a task it called (TaskManager: its caller at 0, its function at 4).
static int underStartMenu(const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t task)
{
    for (int depth = 0; depth < 4 && inMainRam(task); depth++, task = read32(task))
        if (read32(task + 4) == t->startMenuTask) return 1;
    return 0;
}

// [child]'s app is on a page all on the touch screen.
static int touchOnlyPage(const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t child)
{
    return pageIn(t->touchOnly, 4, read32, child);
}

// [child]'s app is all on the top screen.
static int topOnlyPage(const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t child)
{
    return pageIn(t->topOnly, 2, read32, child);
}

// Black / White and their sequels (headless on the player's saves, the heap's blocks named by their source files): the X menu is a field
// event (GMEVENT: parent at 0, its function at 4) on the touch screen, and so is what it starts on the field (the save's
// prompt runs two events under it); the party, the bag, the trainer card and the options are apps all on the touch screen
// (their overlays; the top screen a pattern). A battle's touch screen is btlv_scd's (client -> btlv_core +0x54 -> scd
// +0x180), its panel btlv_input's (scd +0xB0): the panel's kind at +0x58 (1 the commands, 2 the moves, 4 a prompt such
// as "Use next Pokémon?"), scd +0x60 set while a panel is up and input +0x08 its slide's task (NULL once it takes touches:
// a tap before that is lost - headless, FIGHT's moves 10 frames after +0x58 says 2), scd +0x98 the screen it opened (2 the
// bag, 3 the party; stale after, so only while the adapter's command is the choice's); command 5 is a fainted Pokémon's
// party.
struct PkNdsGen5Touch {
    const PkNdsFieldGame* game;
    uint32_t startMenuEvent;  // the X menu's event function (Thumb)
    int touchOnly[4];         // apps' overlays all on the touch screen (0: none)
    int offScd, offInput, offSubscreen;   // btlv_core -> btlv_scd, btlv_scd -> btlv_input, btlv_scd's opened screen
    // Before the GameSystem exists (a new game's intro): the running app's overlay (a static word, 0 = not mapped) and
    // the name entry's, whose keyboard is on the touch screen (the player's and the rival's names).
    uint32_t introOverlay;
    int nameEntryOverlay;
};

// The bag (Black / White 70, their sequels 142) isn't one: the item picked shows on the top screen, its picture, count
// and description (headless, Black's and Black 2's), so it's a menu screen on both, side by side.
static const PkNdsGen5Touch GEN5_TOUCH[] = {
    { &BLACK_US, 0x0215FD0D, { 91, 111, 68, 0 }, 0x180, 0xB0, 0x98 },
    // White: Black's code, its overlays 0x20 higher (the X menu's function checked in White's capture of the same save).
    { &WHITE_US, 0x0215FD2D, { 91, 111, 68, 0 }, 0x180, 0xB0, 0x98 },
    // The French carts: the X menu's function 0x90 lower (overlay 10 lost 0x10 before it), the rest the same.
    { &BLACK_FR, 0x0215FC7D, { 91, 111, 68, 0 }, 0x180, 0xB0, 0x98 },
    { &WHITE_FR, 0x0215FC9D, { 91, 111, 68, 0 }, 0x180, 0xB0, 0x98 },
    // Black 2 (headless on the player's save, its wild battle on Route 20 / Humilau's water): the apps renumbered
    // (party 165, trainer card 186, options 140; the Pokédex, 302, and the bag, 142, both screens), btlv_scd 0x1C4 into the core,
    // btlv_input 0xBC into it, the opened screen at +0xA4; the rest Black's. White 2: Black 2's code 0x40 higher (its X
    // menu's function and apps checked on its save; its battle not reached headless: Black 2's structs).
    // Their intros (Discord, 2026-11-17: the name entry's keyboard never came up on one screen): the running app's overlay
    // at 0x02141910 (White 2: 0x02141950), 31 on the name entry, 21 through the rest, 0 from the field on (headless, a new
    // game on each).
    { &BLACK2_US, 0x0215A875, { 165, 186, 140, 0 }, 0x1C4, 0xBC, 0xA4, 0x02141910, 31 },
    { &WHITE2_US, 0x0215A8B5, { 165, 186, 140, 0 }, 0x1C4, 0xBC, 0xA4, 0x02141950, 31 },
};

// The language ports (gamedata/nds/ports.toml, pk_nds_ports_gen.h): each its base cart's tables with its own words. Built
// once; callSet 100 + n / 200 + n / 300 + n / 400 + n is the n-th port of each kind (pk_nds_call.cpp builds its functions from the same rows).
struct PortTables {
    std::vector<PkNdsFieldGame> games4, games4p, games4d, games5;
    std::vector<PkNdsTouchRules> touch4;
    std::vector<PkNdsGen5Touch> touch5;
};

// One port's tables, each from its base cart's: HeartGold US, Platinum US rev 1, Black / Black 2 US.
static PkNdsFieldGame game4(const PkNdsPort4& r, int callSet)
{
    PkNdsFieldGame g = HEARTGOLD_US;
    g.name = r.name;
    g.fieldSystemPtr = r.fieldSystemPtr;
    g.battleTemplate = r.battleTemplate;
    g.fieldMapMain = r.fieldMapMain;
    g.currentBgm = r.soundWork + 0xBEBFC;
    g.seqPlayers = r.seqPlayer;
    g.callSet = callSet;
    return g;
}

// Platinum builds: the US rev 1 table, callSet 300 + n (pk_nds_call.cpp's portPlatinumFns).
static PkNdsFieldGame game4p(const PkNdsPort4P& r, int callSet)
{
    PkNdsFieldGame g = PLATINUM_US_REV1;
    g.name = r.name;
    g.fieldSystemPtr = r.fieldSystemPtr;
    g.battleTemplate = r.battleTemplate;
    g.fieldMapMain = r.fieldMapMain;
    g.currentBgm = r.soundSystem + 0xBCD0C;
    g.seqPlayers = r.seqPlayer;
    g.callSet = callSet;
    // Platinum Reforged (DsCartCode.kt's PlatinumReforged.BATTLE has the same): Black 2's engine and offsets.
    if (memcmp(r.code, "CPUZ", 4) == 0) {
        g.battle5Template = 0x020ED6E0;
        g.battle5ProcSys = 0x02211D00;
        g.offCurrentProc = BLACK2_US.offCurrentProc;
        g.offProcWork = BLACK2_US.offProcWork;
        g.offClient = BLACK2_US.offClient;
        g.offAdapter = BLACK2_US.offAdapter;
        g.offAdapterCommand = BLACK2_US.offAdapterCommand;
    }
    return g;
}

// Diamond / Pearl builds: the US rev 5 table, callSet 400 + n (pk_nds_call.cpp's portDiamondFns).
static PkNdsFieldGame game4d(const PkNdsPort4D& r, int callSet)
{
    PkNdsFieldGame g = DIAMOND_PEARL_US;
    g.name = r.name;
    g.fieldSystemPtr = r.fieldSystemPtr;
    g.battleTemplate = r.battleTemplate;
    g.fieldMapMain = r.fieldMapMain;
    g.seqPlayers = r.seqPlayer;
    g.callSet = callSet;
    return g;
}

// Diamond or Pearl, the US carts or a port.
static bool diamondPearl(const PkNdsFieldGame* g) { return g->callSet == 11 || (g->callSet >= 400 && g->callSet < 500); }

static PkNdsFieldGame game5(const PkNdsPort5& r, int callSet)
{
    PkNdsFieldGame g = r.sequel ? BLACK2_US : BLACK_US;
    g.name = r.name;
    g.fieldSystemPtr = r.gameSystem;
    g.currentBgm = r.bgmStack;
    g.seqPlayers = r.seqPlayer;
    g.callSet = callSet;
    g.bgmDepth = r.bgmStack - 0xC;
    return g;
}

static bool touch4(const PkNdsPort4& r, const PkNdsFieldGame* g, PkNdsTouchRules* out)
{
    if (!r.startMenu || !r.partyInit || !r.optionsInit || !r.dexInit) return false;
    PkNdsTouchRules t = {};
    t.game = g;
    t.startMenuTask = r.startMenu;
    t.offBattleInput = 0x19C;
    t.offPanelShown = 0x4D0;
    t.touchOnly[0] = { r.partyInit, 0 };
    t.touchOnly[1] = { r.optionsInit, 0, OPTIONS_OVERLAY_HGSS };
    t.touchOnly[2] = { r.dexInit, (1u << 0) | (1u << 2) | (1u << 5) | (1u << 6), 0 };
    t.offMenuInputState = 0x10C;
    t.offFieldTouch = 0xD8;
    *out = t;
    return true;
}

// Platinum's: no X menu task to follow, HeartGold's battle panels, the party and options as top-screen pages.
static bool touch4p(const PkNdsPort4P& r, const PkNdsFieldGame* g, PkNdsTouchRules* out)
{
    if (!r.partyInit || !r.optionsInit) return false;
    PkNdsTouchRules t = {};
    t.game = g;
    t.offBattleInput = 0x19C;
    t.offPanelShown = 0x4D0;
    t.topOnly[0] = { r.partyInit, 0 };
    t.topOnly[1] = { r.optionsInit, 0, OPTIONS_OVERLAY_PLATINUM };
    *out = t;
    return true;
}

// Diamond / Pearl's: Platinum's way, its battle panel's first text pointer and its options' overlay their own.
static bool touch4d(const PkNdsPort4D& r, const PkNdsFieldGame* g, PkNdsTouchRules* out)
{
    if (!r.partyInit || !r.optionsInit) return false;
    PkNdsTouchRules t = {};
    t.game = g;
    t.offBattleInput = 0x19C;
    t.offPanelShown = 0x4CC;
    t.topOnly[0] = { r.partyInit, 0 };
    t.topOnly[1] = { r.optionsInit, 0, 60 };
    *out = t;
    return true;
}

static bool touch5(const PkNdsPort5& r, const PkNdsFieldGame* g, PkNdsGen5Touch* out)
{
    if (!r.startMenuEvent) return false;
    PkNdsGen5Touch t = r.sequel ? PkNdsGen5Touch{ nullptr, 0, { 165, 186, 140, 0 }, 0x1C4, 0xBC, 0xA4 }
                                : PkNdsGen5Touch{ nullptr, 0, { 91, 111, 68, 0 }, 0x180, 0xB0, 0x98 };
    t.game = g;
    t.startMenuEvent = r.startMenuEvent;
    *out = t;
    return true;
}

static const PortTables& ports()
{
    static const PortTables t = [] {
        PortTables p;
        p.games4.reserve(PK_NDS_PORTS4_COUNT);
        p.games4p.reserve(PK_NDS_PORTS4P_COUNT);
        p.games4d.reserve(PK_NDS_PORTS4D_COUNT);
        p.games5.reserve(PK_NDS_PORTS5_COUNT);
        for (int i = 0; i < PK_NDS_PORTS4_COUNT; i++) p.games4.push_back(game4(PK_NDS_PORTS4[i], 100 + i));
        for (int i = 0; i < PK_NDS_PORTS4P_COUNT; i++) p.games4p.push_back(game4p(PK_NDS_PORTS4P[i], 300 + i));
        for (int i = 0; i < PK_NDS_PORTS4D_COUNT; i++) p.games4d.push_back(game4d(PK_NDS_PORTS4D[i], 400 + i));
        for (int i = 0; i < PK_NDS_PORTS5_COUNT; i++) p.games5.push_back(game5(PK_NDS_PORTS5[i], 200 + i));
        // After every reserve, so these pointers stay put.
        PkNdsTouchRules r;
        PkNdsGen5Touch r5;
        for (int i = 0; i < PK_NDS_PORTS4_COUNT; i++)
            if (touch4(PK_NDS_PORTS4[i], &p.games4[i], &r)) p.touch4.push_back(r);
        for (int i = 0; i < PK_NDS_PORTS4P_COUNT; i++)
            if (touch4p(PK_NDS_PORTS4P[i], &p.games4p[i], &r)) p.touch4.push_back(r);
        for (int i = 0; i < PK_NDS_PORTS4D_COUNT; i++)
            if (touch4d(PK_NDS_PORTS4D[i], &p.games4d[i], &r)) p.touch4.push_back(r);
        for (int i = 0; i < PK_NDS_PORTS5_COUNT; i++)
            if (touch5(PK_NDS_PORTS5[i], &p.games5[i], &r5)) p.touch5.push_back(r5);
        return p;
    }();
    return t;
}

// A game kit's DS cart (pk_nds_field_set_kit, docs/plans/game-kits.md): one port row given at run time, looked up after
// every built-in cart. callSet 100 / 300 / 200 + PK_NDS_KIT_PORT, a number no list of ports reaches.
static_assert(PK_NDS_PORTS4_COUNT < PK_NDS_KIT_PORT && PK_NDS_PORTS4P_COUNT < PK_NDS_KIT_PORT && PK_NDS_PORTS5_COUNT < PK_NDS_KIT_PORT,
              "a port's callSet runs into the game kit's");
static_assert(offsetof(PkNdsPort4, taskRunScripts) - offsetof(PkNdsPort4, fieldSystemPtr) == 4 * (PK_NDS_PORT4_WORDS - 1), "PkNdsPort4's words");
static_assert(offsetof(PkNdsPort4P, journalSaveData) - offsetof(PkNdsPort4P, fieldSystemPtr) == 4 * (PK_NDS_PORT4P_WORDS - 1), "PkNdsPort4P's words");
static_assert(offsetof(PkNdsPort5, skillUse) - offsetof(PkNdsPort5, gameSystem) == 4 * (PK_NDS_PORT5_WORDS - 1), "PkNdsPort5's words");

static struct {
    int base;   // PK_NDS_KIT_*; 0 = none
    PkNdsPort4 r4;
    PkNdsPort4P r4p;
    PkNdsPort5 r5;
    PkNdsFieldGame game;
    bool touch;
    PkNdsTouchRules touch4;
    PkNdsGen5Touch touch5;
} kit;

int pk_nds_field_set_kit(int base, const char code[4], int revision, const uint32_t* words, int count)
{
    kit.base = 0;
    if (base == 0 || !code) return 1;
    static const int WORDS[] = { 0, PK_NDS_PORT4_WORDS, PK_NDS_PORT4P_WORDS, PK_NDS_PORT5_WORDS, PK_NDS_PORT5_WORDS };
    if (base < PK_NDS_KIT_HEARTGOLD || base > PK_NDS_KIT_BLACK2 || !words || count != WORDS[base]) return 0;
    // Every word is a main RAM address or 0 (the app checks them as the kit is read; checked again here).
    for (int i = 0; i < count; i++)
        if (words[i] && !(words[i] >= 0x02000000u && words[i] < 0x02400000u)) return 0;
    if (base == PK_NDS_KIT_HEARTGOLD) {
        kit.r4 = {};
        memcpy(kit.r4.code, code, 4);
        kit.r4.revision = revision;
        kit.r4.name = "game kit";
        memcpy(&kit.r4.fieldSystemPtr, words, sizeof(uint32_t) * count);
        kit.game = game4(kit.r4, 100 + PK_NDS_KIT_PORT);
        kit.touch = touch4(kit.r4, &kit.game, &kit.touch4);
    } else if (base == PK_NDS_KIT_PLATINUM) {
        kit.r4p = {};
        memcpy(kit.r4p.code, code, 4);
        kit.r4p.revision = revision;
        kit.r4p.name = "game kit";
        memcpy(&kit.r4p.fieldSystemPtr, words, sizeof(uint32_t) * count);
        kit.game = game4p(kit.r4p, 300 + PK_NDS_KIT_PORT);
        kit.touch = touch4p(kit.r4p, &kit.game, &kit.touch4);
    } else {
        kit.r5 = {};
        memcpy(kit.r5.code, code, 4);
        kit.r5.revision = revision;
        kit.r5.name = "game kit";
        kit.r5.sequel = base == PK_NDS_KIT_BLACK2;
        memcpy(&kit.r5.gameSystem, words, sizeof(uint32_t) * count);
        kit.game = game5(kit.r5, 200 + PK_NDS_KIT_PORT);
        kit.touch = touch5(kit.r5, &kit.game, &kit.touch5);
    }
    kit.base = base;
    return 1;
}

const PkNdsPort4* pk_nds_field_kit4(void) { return kit.base == PK_NDS_KIT_HEARTGOLD ? &kit.r4 : nullptr; }
const PkNdsPort4P* pk_nds_field_kit4p(void) { return kit.base == PK_NDS_KIT_PLATINUM ? &kit.r4p : nullptr; }
const PkNdsPort5* pk_nds_field_kit5(void) { return kit.base >= PK_NDS_KIT_BLACK ? &kit.r5 : nullptr; }

static const char* kitCode() { return kit.base == PK_NDS_KIT_HEARTGOLD ? kit.r4.code : kit.base == PK_NDS_KIT_PLATINUM ? kit.r4p.code : kit.r5.code; }
static int kitRevision() { return kit.base == PK_NDS_KIT_HEARTGOLD ? kit.r4.revision : kit.base == PK_NDS_KIT_PLATINUM ? kit.r4p.revision : kit.r5.revision; }

static const PkNdsFieldGame* portGame(const char code[4], int revision)
{
    const PortTables& p = ports();
    for (int i = 0; i < PK_NDS_PORTS4_COUNT; i++)
        if (memcmp(code, PK_NDS_PORTS4[i].code, 4) == 0 && revision == PK_NDS_PORTS4[i].revision) return &p.games4[i];
    for (int i = 0; i < PK_NDS_PORTS4P_COUNT; i++)
        if (memcmp(code, PK_NDS_PORTS4P[i].code, 4) == 0 && revision == PK_NDS_PORTS4P[i].revision) return &p.games4p[i];
    for (int i = 0; i < PK_NDS_PORTS4D_COUNT; i++)
        if (memcmp(code, PK_NDS_PORTS4D[i].code, 4) == 0 && revision == PK_NDS_PORTS4D[i].revision) return &p.games4d[i];
    for (int i = 0; i < PK_NDS_PORTS5_COUNT; i++)
        if (memcmp(code, PK_NDS_PORTS5[i].code, 4) == 0 && revision == PK_NDS_PORTS5[i].revision) return &p.games5[i];
    if (kit.base && memcmp(code, kitCode(), 4) == 0 && revision == kitRevision()) return &kit.game;
    return 0;
}

static const int GEN5_OFF_VIEW = 0x54;
static const int GEN5_OFF_SLIDE = 0x08, GEN5_OFF_PANEL = 0x58, GEN5_OFF_WAITING = 0x60;
static const int GEN5_ACMD_SELECTING = 3;
static const int GEN5_ACMD_PARTY = 5;
// The party a move switches out from mid-turn (U-turn, Volt Switch, Baton Pass): the command after the faint's. On one
// screen the touch screen never came in for it, and the player picked blind or brought it up by hand (Discord, Boundless
// Black 2 1.1.0 on a Redmi, 1.7.2-beta.2). Read off the command order, not yet seen headless.
static const int GEN5_ACMD_PARTY_CHANGE = 6;
// "Will you switch your Pokémon?" after a foe faints (SHIFT style): the prompt (panel 4), then on SWITCH POKéMON the party,
// both under this one command with the panel at 0 for the party and nothing in btlv_scd's opened screen; KEEP BATTLING
// leaves the command ~12 frames on (headless, Black 2 on the player's state at that prompt, 2026-11-09).
static const int GEN5_ACMD_SWITCH_ASK = 4;
static int gen5SwitchAsked;   // the prompt was up during this GEN5_ACMD_SWITCH_ASK
// Field reads since the battle's overlay went (-1: the field has been back since). GEN5_BATTLE_CLOSING of them are its
// closing overlays'.
static int gen5SinceBattle = -1;
// Frames since the map itself was up with nothing in between: a door or a warp (gen5FieldState). -1: something else was.
static int gen5SinceMap = -1;
static constexpr int GEN5_WARP = 600;   // give up after this many
static const int GEN5_BATTLE_CLOSING = 16;
// btlv_input's resource pointer: cleared while the move to forget is picked. A fifth move at a level-up asks FORGET / KEEP
// OLD MOVES! (panel 4), then on FORGET the moves are a screen of their own: the input module torn down, the panel 0, the
// adapter's command what it was (GitHub #916 / #1077: Black headless, CHARMELEON learning DRAGON RAGE on Route 1; the
// word is set again as a move is picked and stays set through the battle's end).
static const int GEN5_OFF_INPUT_RES = 0x48;
static const int GEN5_ACMD_MESSAGES = 8;   // the battle playing out: its messages, the level-up's prompts and the moves
static int gen5ForgetAsked;  // the FORGET prompt (panel 4) was up during this command
static int gen5ForgetCommand;
// Frames since that prompt went: the list takes 20 to come up after FORGET (headless), so the touch screen stays up that
// long rather than closing and opening again; a prompt that leads on to messages (KEEP OLD MOVES, then "stop learning")
// keeps it up these few frames more at most.
static int gen5ForgetGap;
static const int GEN5_FORGET_GAP = 48;   // field reads (one a frame in the app; nds_dump makes two)

// Black 2's battle screens, for its engine in a Gen 4 game (battle5Template): no menu of Gen 5's there.
static const PkNdsGen5Touch BATTLE5_TOUCH = { nullptr, 0, {}, 0x1C4, 0xBC, 0xA4 };

static const PkNdsGen5Touch* gen5Touch(const PkNdsFieldGame* g)
{
    if (g->battle5Template) return &BATTLE5_TOUCH;
    for (const PkNdsGen5Touch& t : GEN5_TOUCH)
        if (t.game == g) return &t;
    for (const PkNdsGen5Touch& t : ports().touch5)
        if (t.game == g) return &t;
    if (kit.base >= PK_NDS_KIT_BLACK && kit.touch && kit.touch5.game == g) return &kit.touch5;
    return nullptr;
}

static int byteAt(uint32_t (*read32)(uint32_t), uint32_t a) { return (int) ((read32(a & ~3u) >> ((a & 3) * 8)) & 0xFF); }

static int gen5BattlePanel(const PkNdsFieldGame* g, const PkNdsGen5Touch* t, uint32_t (*read32)(uint32_t), uint32_t proc,
                           int* panel, int* waiting, int* subscreen, int* inputDown = nullptr)
{
    uint32_t main = read32(proc + g->offProcWork);
    uint32_t client = inMainRam(main) ? read32(main + g->offClient) : 0;
    uint32_t view = inMainRam(client) ? read32(client + GEN5_OFF_VIEW) : 0;
    uint32_t scd = inMainRam(view) ? read32(view + t->offScd) : 0;
    uint32_t input = inMainRam(scd) ? read32(scd + t->offInput) : 0;
    if (!inMainRam(input)) return 0;
    *panel = byteAt(read32, input + GEN5_OFF_PANEL);
    *waiting = byteAt(read32, scd + GEN5_OFF_WAITING) && !read32(input + GEN5_OFF_SLIDE);
    *subscreen = byteAt(read32, scd + t->offSubscreen);
    if (inputDown) *inputDown = read32(input + GEN5_OFF_INPUT_RES) == 0;
    return 1;
}

static const PkNdsTouchRules* touchRules(const PkNdsFieldGame* g)
{
    for (const PkNdsTouchRules& r : TOUCH_RULES)
        if (r.game == g) return &r;
    for (const PkNdsTouchRules& r : ports().touch4)
        if (r.game == g) return &r;
    if (kit.base && kit.base <= PK_NDS_KIT_PLATINUM && kit.touch && kit.touch4.game == g) return &kit.touch4;
    return nullptr;
}

// A hack's own battle engine (PkNdsFieldGame.battleManagerPtr): its touch screen's input handler, set while the battle waits
// for a tap; 0 while it plays (or no manager yet).
static uint32_t managedBattleInput(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    uint32_t mgr = read32(g->battleManagerPtr);
    uint32_t ui = inMainRam(mgr) ? read32(mgr + g->offBattleUi) : 0;
    return inMainRam(ui) ? read32(ui + g->offUiHandler) : 0;
}

// battleManagerPtr's touch menu has a YES / NO up that takes a tap.
static bool menuAsks(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    uint32_t menu = g->touchMenuPtr ? read32(g->touchMenuPtr) : 0;
    if (!inMainRam(menu)) return false;
    auto byteAt = [&](int off) { return (int)(read32(menu + (off & ~3)) >> (8 * (off & 3)) & 0xFF); };
    return byteAt(g->offMenuReady) == 1 && byteAt(g->offMenuKind) == g->menuAsks;
}

static bool quietPanel(const PkNdsFieldGame* g, uint32_t fn)
{
    for (uint32_t quiet : g->quietPanelFns)
        if (quiet && fn == quiet) return true;
    return false;
}

// The commands' / the moves' panel is still drawn after the choice was made (the controller past SELECTION_SCREEN_INPUT):
// ~6 frames of it going (headless, HeartGold on Route 29, a move picked by touch). Not a prompt: read as one, the touch
// screen flashed in before every move (Discord, 1.6.1 and 1.6.2-beta.1). Cleared once no panel is drawn, before any
// prompt of its own ("Use next Pokemon?", YES / NO) comes up.
static int choicePanelLeft;

// The touch bits for a battle child process [child] (its data the BattleSystem). While the controller waits for the
// player (SELECTION_SCREEN_INPUT), battler 0's step says which: 1 - 4 the commands and the moves (what BATTLE BUTTONS stand
// in for - whatever BattleMenuID draws them: HG redraws the commands under another one after a move's CANCEL), 7 - 10 the
// bag and the party (screens of their own); anything else with a panel drawn (a target, YES / NO, "Use next Pokémon?") is
// the touch screen's.
static int battleTouch(const PkNdsFieldGame* g, const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t child)
{
    // A battle of its own (Origin HeartGold): its commands and moves sit where HeartGold's do, so BATTLE BUTTONS press
    // them; anything else waiting for a tap (the party, a prompt) is the touch screen's.
    if (g->battleManagerPtr) {
        uint32_t mgr = read32(g->battleManagerPtr);
        if (!inMainRam(mgr)) return 0;
        uint32_t panels = read32(mgr + g->offBattlePanels);
        uint32_t fn = inMainRam(panels) ? read32(panels + g->offPanelFn) : 0;
        uint32_t input = managedBattleInput(g, read32);
        if (!input) {
            if (!g->offBattleStage) return 0;
            if (read32(mgr + g->offBattleStage) == g->learnListStage) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
            return menuAsks(g, read32) ? PK_NDS_FIELD_TOUCH : 0;
        }
        if (input == g->panelInputFn && quietPanel(g, fn)) return 0;
        return fn == g->commandsFn || fn == g->movesFn ? PK_NDS_FIELD_TOUCH_BATTLE_MENU : PK_NDS_FIELD_TOUCH;
    }
    uint32_t bs = read32(child + 0x1C);
    if (!inMainRam(bs)) return 0;
    uint32_t ctx = read32(bs + g->offBattleContext);
    uint32_t input = read32(bs + t->offBattleInput);
    // BattleInput's first word is the BattleSystem while the battle's own touch screen is up. A screen of its own takes
    // that block meanwhile - the party (also the one a fainted Pokémon forces, outside the command selection), the bag,
    // the move to forget for a new one, the naming screen after a catch - and the word is then something else (HeartGold
    // and Platinum headless, GitHub #490).
    if (inMainRam(input) && read32(input) != bs) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
    bool panel = inMainRam(input) && inMainRam(read32(input + t->offPanelShown));
    if (inMainRam(ctx) && read32(ctx + g->offCommand) == PK_NDS_BATTLE_SELECTING) {
        // A byte per battler: in a double (BattleSystem.battleType, the word before its BattleContext: BATTLE_TYPE_DOUBLES
        // 2) the player's second (battler 2) chooses once the first is done (past the selection: 14) - Renegade Platinum
        // headless, a two-trainer battle: battler 0 at 1, 6 at its target, then 14 while battler 2 is at 1.
        uint32_t steps = read32(ctx);
        int step = (int) (steps & 0xFF);
        bool doubles = (read32(bs + g->offBattleContext - 4) & 2) != 0;
        auto choosing = [](int s) { return s <= 10 || s == 15; };
        int second = (int) ((steps >> 16) & 0xFF);
        if (doubles && !choosing(step) && choosing(second)) step = second;
        // Which foe to hit (a double's): no BATTLE BUTTONS of ours for it, and no panel text there (BattleInput +0x4D0 is
        // NULL), so the touch screen floats in (GitHub #663: it only came up with L2). A single battle passes through
        // these steps for a few frames after a move is picked: nothing then.
        if (step == 5 || step == 6) return doubles ? PK_NDS_FIELD_TOUCH : 0;
        // The bag / the party: their own screens, faded in and out (the engine waits the fades out).
        if (step >= 7 && step <= 10) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
        // The commands and the moves (1 - 4), the steps between them (0 - 2: back from the moves goes through the
        // command init, its panel still drawn), a message's wait (15): the battle buttons' own.
        if (step <= 4 || step == 15) {
            choicePanelLeft = panel;
            return panel ? PK_NDS_FIELD_TOUCH_BATTLE_MENU : 0;
        }
    }
    if (!panel) choicePanelLeft = 0;
    return panel && !choicePanelLeft ? PK_NDS_FIELD_TOUCH : 0;
}

// An encounter rate: a u32 (Platinum) or a u8 (HeartGold / SoulSilver), read and written through the aligned word.
static uint32_t rateRead(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), uint32_t a)
{
    if (!g->rateBytes) return read32(a);
    return (read32(a & ~3u) >> ((a & 3) * 8)) & 0xFF;
}

static void rateWrite(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                      uint32_t a, uint32_t v)
{
    if (!g->rateBytes) { write32(a, v); return; }
    int shift = (a & 3) * 8;
    uint32_t w = read32(a & ~3u);
    write32(a & ~3u, (w & ~(0xFFu << shift)) | ((v & 0xFF) << shift));
}

static void releaseWild(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                        uint32_t data, uint32_t map)
{
    // Only the struct it changed, still holding the same map's data: a map change reloaded both rates already.
    if (holding && data == heldData && map == heldMap) {
        if (rateRead(g, read32, heldData + g->offGrassRate) == 0) rateWrite(g, read32, write32, heldData + g->offGrassRate, heldGrass);
        if (rateRead(g, read32, heldData + g->offSurfRate) == 0) rateWrite(g, read32, write32, heldData + g->offSurfRate, heldSurf);
    }
    holding = 0;
}

// The battle running (the last pk_nds_field_state's) is on Black 2's engine in a Gen 4 game (battle5Template).
static bool battle5Running;

int pk_nds_battle_margins(const PkNdsFieldGame* g) { return g && !pk_nds_battle_3d(g); }

int pk_nds_battle_3d(const PkNdsFieldGame* g) { return g && (g->gen == 5 || g->gen == PK_NDS_GEN_CONQUEST || (g->battle5Template && battle5Running)); }

int pk_nds_battle_selecting(const PkNdsFieldGame* g) { return g && g->battleSelecting ? g->battleSelecting : PK_NDS_BATTLE_SELECTING; }

// The naming screen's engine A DISPCNT (BG0-2, OBJ, window 0, no 3D): the same in HeartGold and Platinum, in a battle and in
// the new game's intro (headless).
static const uint32_t NAMING_SCREEN_DISPCNT = 0x00013710;

int pk_nds_field_screen_touch(const PkNdsFieldGame* g, int bits, uint32_t dispCntA)
{
    if (!g || g->gen != 0 || !touchRules(g)) return 0;
    return bits == PK_NDS_FIELD_KNOWN && dispCntA == NAMING_SCREEN_DISPCNT ? PK_NDS_FIELD_TOUCH : 0;
}

int pk_nds_field_screen_bits(int bits, bool darkTop, bool darkBottom)
{
    if (darkTop && !darkBottom && !(bits & (PK_NDS_FIELD_SCREEN | PK_NDS_FIELD_BATTLE | PK_NDS_FIELD_STAGE))) bits |= PK_NDS_FIELD_TOUCH;
    if (darkTop) bits |= PK_NDS_FIELD_DARK_TOP;
    if (darkBottom) bits |= PK_NDS_FIELD_DARK_BOTTOM;
    return bits;
}

// Gen 5: the GameSystem's running proc, or 0.
static uint32_t gen5Proc(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), uint32_t gs)
{
    uint32_t ps = read32(gs + g->offProcSys);
    if (!inMainRam(ps)) return 0;
    uint32_t proc = read32(ps + g->offCurrentProc);
    return inMainRam(proc) ? proc : 0;
}

// The battle proc of Black 2's engine in a Gen 4 game, from the field's child process, or 0: another child, the game's own
// battle engine, or the moments before the engine's proc is up (its work's first word is the proc's param).
static uint32_t battle5Proc(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), uint32_t child)
{
    if (!g->battle5Template || !inMainRam(child) || read32(child) != read32(g->battle5Template)) return 0;
    uint32_t ps = read32(g->battle5ProcSys);
    uint32_t proc = inMainRam(ps) ? read32(ps + g->offCurrentProc) : 0;
    uint32_t main = inMainRam(proc) ? read32(proc + g->offProcWork) : 0;
    return inMainRam(main) && read32(main) == read32(proc + 0x10) ? proc : 0;
}

// The field's touch screen (field_subscreen.c) is an object at the field map's +0x24: its kind at 0 (0 the C-Gear, 1 the X
// menu, 6 the Dowsing Machine), the field map again at +0x14. The same in Black, White, Black 2 and White 2 (headless).
static int gen5Dowsing(uint32_t (*read32)(uint32_t), uint32_t fieldMap)
{
    uint32_t sub = read32(fieldMap + 0x24);
    return inMainRam(sub) && read32(sub + 0x14) == fieldMap && read32(sub) == 6;
}

static uint32_t gen5BattleProc(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    uint32_t gs = read32(g->fieldSystemPtr);
    if (!inMainRam(gs)) return 0;
    if (g->battle5Template) {
        uint32_t pm = read32(gs + g->offProcessManager);
        return inMainRam(pm) ? battle5Proc(g, read32, read32(pm + 4)) : 0;
    }
    uint32_t proc = gen5Proc(g, read32, gs);
    return proc && (int) read32(proc + g->offProcOverlay) == g->battleOverlay ? proc : 0;
}

static int gen5BattleCommand(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    uint32_t proc = gen5BattleProc(g, read32);
    if (!proc) return -1;
    uint32_t main = read32(proc + g->offProcWork);
    uint32_t client = inMainRam(main) ? read32(main + g->offClient) : 0;
    uint32_t adapter = inMainRam(client) ? read32(client + g->offAdapter) : 0;
    if (!inMainRam(adapter)) return -1;
    uint32_t a = adapter + g->offAdapterCommand;
    return (int) ((read32(a & ~3u) >> ((a & 3) * 8)) & 0xFF);
}

int pk_nds_gen5_battle_panel(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), int out[3])
{
    const PkNdsGen5Touch* t = g && (g->gen == 5 || g->battle5Template) ? gen5Touch(g) : nullptr;
    uint32_t proc = t ? gen5BattleProc(g, read32) : 0;
    if (!proc) return 0;
    return gen5BattlePanel(g, t, read32, proc, &out[0], &out[1], &out[2]);
}

// Gen 5's touch bits in a battle (proc: the battle's): the commands and the moves are the battle buttons' own while their
// panel takes touches; the bag and the party (and a fainted Pokémon's party) are screens of their own, faded in; any
// other panel (a prompt, a double's or triple's choice of target: panel 3) is the touch screen's.
static int gen5BattleTouch(const PkNdsFieldGame* g, const PkNdsGen5Touch* t, uint32_t (*read32)(uint32_t), uint32_t proc)
{
    int panel = 0, waiting = 0, sub = 0, inputDown = 0;
    if (!gen5BattlePanel(g, t, read32, proc, &panel, &waiting, &sub, &inputDown)) return 0;
    int command = gen5BattleCommand(g, read32);
    // The move to forget: only right after the FORGET prompt under the same command, so the input module's gaps elsewhere
    // (it's rebuilt as a battle starts) never float anything in.
    if (command != gen5ForgetCommand) gen5ForgetAsked = 0;
    gen5ForgetCommand = command;
    if (command == GEN5_ACMD_MESSAGES && panel == 4 && !inputDown) gen5ForgetAsked = 1, gen5ForgetGap = 0;
    else if (gen5ForgetAsked && panel == 0 && (inputDown || ++gen5ForgetGap <= GEN5_FORGET_GAP)) return PK_NDS_FIELD_TOUCH;
    if (command == GEN5_ACMD_SELECTING) {
        if (panel == 1 || panel == 2) return waiting ? PK_NDS_FIELD_TOUCH_BATTLE_MENU : 0;
        if (sub == 2 || sub == 3) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
        // Which foe to hit (panel 3, GitHub #833: Black headless in a double battle, both Pokémon's turns): no BATTLE
        // BUTTONS of ours for it, so the touch screen floats in; it read as nothing and only L2 brought it up.
        return panel >= 3 ? PK_NDS_FIELD_TOUCH : 0;
    }
    if (command == GEN5_ACMD_PARTY || command == GEN5_ACMD_PARTY_CHANGE) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
    // The switch prompt's party: after the prompt, no panel (the party's own screen, faded in - the engine waits the fade
    // out, so KEEP BATTLING's few frames never float anything in).
    if (command != GEN5_ACMD_SWITCH_ASK) gen5SwitchAsked = 0;
    else if (panel == 4) gen5SwitchAsked = 1;
    else if (gen5SwitchAsked && panel == 0) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
    return panel >= 3 ? PK_NDS_FIELD_TOUCH : 0;
}

// Gen 5's WILD ENCOUNTERS hold: the zone's seven rates (the event data's encounter table, reloaded on every zone
// change), zeroed while it's off and put back after. Two words: rates 0-3, then 4-6 under the table's flag byte.
static uint32_t heldTable, heldZone5, heldRates[2];
static int holding5;

// WILD PIN on Gen 5 (WildPin.kt's DS pin): the zone's encounter table in RAM (the event data's, rates first: 8 bytes, then
// 56 slots of {u16 species | form << 11, u8 min, u8 max}: 12 grass, 12 dark grass, 12 rustling grass, 5 surf, 5 rippling
// surf, 5 fishing, 5 rippling fishing), one way's slots ([first], [count]) rewritten on the free field as the pinned
// species at its own slots' level range (its form from its own slot), so the next encounter that way is it. Only over the
// cart's own slots (their species and levels, [orig], as the app read them from the cart), or over a pin already there (a
// state taken with one in): anything else is refused. Out again as a battle starts: a wild one ends the pin (its
// encounter is made by then), a trainer's keeps it for the field. A zone change loads the zone's own table.
namespace {
enum { PIN_NONE = 0, PIN_WAITING = 1, PIN_IN = 2, PIN_ENDED = 3, PIN_REFUSED = 4 };
constexpr int PIN_MAX = 12, PIN_TABLE_SLOTS = 56;
struct WildPinReq { int zone = -1, first = 0, count = 0; uint32_t orig[PIN_MAX] = {}; uint16_t species = 0; uint8_t min = 0, max = 0; };
WildPinReq pinReq;
int pinState = PIN_NONE, pinApplied = 0;
uint32_t pinTable = 0, pinSaved[PIN_MAX] = {}, pinWord = 0;
// A pin that was in when another was asked for: its slots go back on the next field frame, before the new one goes in.
// (Forgetting it left the old species in the zone's table, and the new pin, finding neither the cart's slots nor its
// own there, was refused.)
struct PinOld { int pending = 0, first = 0, count = 0; uint32_t table = 0, word = 0, saved[PIN_MAX] = {}; };
PinOld pinOld;
// The last pins put in, with the game's own slots: a state or a REWIND entry made while one was in brings its slots back,
// and with no pin on they'd stay (achievements running) until the zone loads again. [pinHeal] puts the game's own back.
struct PinPast { int zone = -1, first = 0, count = 0; uint32_t word = 0, saved[PIN_MAX] = {}; };
constexpr int PIN_PAST = 8;
PinPast pinPast[PIN_PAST];
int pinPastNext = 0;

// Gen 4's pin (pk_nds_field_set_wild_pin_writes): the map's loaded table rewritten value by value, [first] -1 in the
// request. Each write: its offset in the table, its width (1, 2 or 4), whether its value now must be the cart's ([check]:
// the slots HERE read; the swarm / radar / radio / dual-slot words that may stand in for them are taken whatever they hold).
struct PinWrite { uint16_t off = 0; uint8_t width = 0, check = 0; uint32_t orig = 0, value = 0; };
constexpr int PIN_WRITES = 96;
// Platinum's WildEncounters (0x1A8 bytes) is the larger of the two tables.
constexpr uint32_t PIN_GEN4_TABLE_BYTES = 0x1A8;
PinWrite pinWrites[PIN_WRITES];
int pinWriteCount = 0;
uint32_t pinWriteSaved[PIN_WRITES] = {};
// A pin replaced while it was in: its writes, taken out on the next field frame before the new one goes in.
PinWrite undoWrites[PIN_WRITES];
uint32_t undoSaved[PIN_WRITES] = {}, undoTable = 0;
int undoCount = 0;
// The last Gen 4 pins put in, with the game's own values ([pinPast]'s twin): a state or a REWIND entry made while one was in
// brings its values back, and [pinHeal4] puts the game's own back on that map's next field frame with no pin of ours in.
struct PinPast4 { int map = -1, count = 0; PinWrite writes[PIN_WRITES]; uint32_t saved[PIN_WRITES] = {}; };
constexpr int PIN_PAST4 = 4;
PinPast4 pinPast4[PIN_PAST4];
int pinPast4Next = 0;

uint32_t pinGet(uint32_t (*read32)(uint32_t), uint32_t a, int width)
{
    const uint32_t w = read32(a & ~3u);
    const int shift = (int) (a & 3) * 8;
    return width == 4 ? w : (w >> shift) & (width == 2 ? 0xFFFFu : 0xFFu);
}

void pinPut(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t a, int width, uint32_t v)
{
    if (width == 4) { write32(a, v); return; }
    const int shift = (int) (a & 3) * 8;
    const uint32_t mask = (width == 2 ? 0xFFFFu : 0xFFu) << shift;
    const uint32_t w = read32(a & ~3u);
    write32(a & ~3u, (w & ~mask) | ((v << shift) & mask));
}

bool pinWritesIn(uint32_t (*read32)(uint32_t), uint32_t table)
{
    for (int i = 0; i < pinWriteCount; i++)
        if (pinGet(read32, table + pinWrites[i].off, pinWrites[i].width) != pinWrites[i].value) return false;
    return true;
}

uint32_t pinSlotWord(uint32_t species, uint32_t min, uint32_t max) { return (species & 0xFFFF) | (min & 0xFF) << 16 | (max & 0xFF) << 24; }
// The slot's species and levels, its form left out (the app's tables have none).
uint32_t pinMasked(uint32_t w) { return w & 0xFFFF07FFu; }

bool pinIsPinned(uint32_t (*read32)(uint32_t), uint32_t slots)
{
    for (int i = 0; i < pinReq.count; i++)
        if (pinMasked(read32(slots + 4 * i)) != pinSlotWord(pinReq.species, pinReq.min, pinReq.max)) return false;
    return true;
}

void pinRestore(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t))
{
    if (pinApplied && inMainRam(pinTable) && pinReq.first < 0) {
        // Gen 4: each value we wrote that's still there goes back.
        for (int i = 0; i < pinWriteCount; i++) {
            const PinWrite& w = pinWrites[i];
            if (pinGet(read32, pinTable + w.off, w.width) == w.value) pinPut(read32, write32, pinTable + w.off, w.width, pinWriteSaved[i]);
        }
    } else if (pinApplied && inMainRam(pinTable)) {
        const uint32_t slots = pinTable + 8 + 4 * pinReq.first;
        // Only what we wrote goes back (the game may have loaded another table there since).
        for (int i = 0; i < pinReq.count; i++)
            if (read32(slots + 4 * i) == pinWord) write32(slots + 4 * i, pinSaved[i]);
    }
    pinApplied = 0;
}

void pinRestoreOld(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t))
{
    if (pinOld.pending && inMainRam(pinOld.table)) {
        const uint32_t slots = pinOld.table + 8 + 4 * pinOld.first;
        for (int i = 0; i < pinOld.count; i++)
            if (read32(slots + 4 * i) == pinOld.word) write32(slots + 4 * i, pinOld.saved[i]);
    }
    pinOld.pending = 0;
}

void pinHeal(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t table, uint32_t zone)
{
    for (const PinPast& p : pinPast) {
        if (p.zone < 0 || (uint32_t) p.zone != zone) continue;
        const uint32_t slots = table + 8 + 4 * p.first;
        bool ours = true;
        for (int i = 0; i < p.count && ours; i++) ours = read32(slots + 4 * i) == p.word;
        for (int i = 0; i < p.count && ours; i++) write32(slots + 4 * i, p.saved[i]);
    }
}

// The free field: in on the pinned zone, out (or forgotten) elsewhere.
void pinField(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t table, uint32_t zone)
{
    pinRestoreOld(read32, write32);
    if (pinReq.zone < 0) pinRestore(read32, write32);
    if (!pinApplied) pinHeal(read32, write32, table, zone);
    if (pinReq.zone < 0) return;
    if (zone != (uint32_t) pinReq.zone) { pinApplied = 0; return; }   // another zone's table: nothing of ours in it
    const uint32_t slots = table + 8 + 4 * pinReq.first;
    if (pinApplied && table == pinTable && pinIsPinned(read32, slots)) { pinState = PIN_IN; return; }
    pinApplied = 0;
    bool own = true;
    for (int i = 0; i < pinReq.count && own; i++) own = pinMasked(read32(slots + 4 * i)) == pinReq.orig[i];
    const bool stale = !own && pinIsPinned(read32, slots);
    if (!own && !stale) {
        pinState = PIN_REFUSED;
        return;
    }
    uint32_t form = 0;
    for (int i = 0; i < pinReq.count; i++) {
        const uint32_t w = read32(slots + 4 * i);
        pinSaved[i] = own ? w : pinReq.orig[i];
        if (own && (w & 0x7FF) == pinReq.species && !form) form = w & 0xF800;
    }
    pinWord = pinSlotWord(pinReq.species | form, pinReq.min, pinReq.max);
    for (int i = 0; i < pinReq.count; i++) write32(slots + 4 * i, pinWord);
    pinTable = table;
    pinApplied = 1;
    int at = pinPastNext;
    for (int i = 0; i < PIN_PAST; i++)
        if (pinPast[i].zone == pinReq.zone && pinPast[i].first == pinReq.first && pinPast[i].word == pinWord) at = i;
    if (at == pinPastNext) pinPastNext = (pinPastNext + 1) % PIN_PAST;
    PinPast& past = pinPast[at];
    past.zone = pinReq.zone;
    past.first = pinReq.first;
    past.count = pinReq.count;
    past.word = pinWord;
    for (int i = 0; i < pinReq.count; i++) past.saved[i] = pinSaved[i];
    pinState = PIN_IN;
}

void pinHeal4(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t table, uint32_t map)
{
    for (const PinPast4& p : pinPast4) {
        if (p.map < 0 || (uint32_t) p.map != map) continue;
        bool ours = true;
        for (int i = 0; i < p.count && ours; i++) ours = pinGet(read32, table + p.writes[i].off, p.writes[i].width) == p.writes[i].value;
        for (int i = 0; i < p.count && ours; i++) pinPut(read32, write32, table + p.writes[i].off, p.writes[i].width, p.saved[i]);
    }
}

// Gen 4's free field: the map's table [table] (its MapHeaderData's WildEncounters / EncounterData) for map header [map].
void pinField4(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), uint32_t table, uint32_t map)
{
    if (undoCount) {
        for (int i = 0; i < undoCount && inMainRam(undoTable); i++) {
            const PinWrite& w = undoWrites[i];
            if (pinGet(read32, undoTable + w.off, w.width) == w.value) pinPut(read32, write32, undoTable + w.off, w.width, undoSaved[i]);
        }
        undoCount = 0;
    }
    if (pinReq.zone < 0) pinRestore(read32, write32);
    if (!pinApplied) pinHeal4(read32, write32, table, map);
    if (pinReq.zone < 0) return;
    if (pinReq.first >= 0) return;                                      // a Gen 5 pin: not this game's
    if (map != (uint32_t) pinReq.zone) { pinApplied = 0; return; }      // another map's table: nothing of ours in it
    if (pinApplied && table == pinTable && pinWritesIn(read32, table)) { pinState = PIN_IN; return; }
    pinApplied = 0;
    // OTHER VERSION may have the other game's species in some of the slots: they're the cart's own again first.
    if (!pinWritesIn(read32, table)) ownVersionBack(read32, write32, table, map);
    bool own = true;
    for (int i = 0; i < pinWriteCount && own; i++)
        own = !pinWrites[i].check || pinGet(read32, table + pinWrites[i].off, pinWrites[i].width) == pinWrites[i].orig;
    const bool stale = !own && pinWritesIn(read32, table);
    if (!own && !stale) {
        pinState = PIN_REFUSED;
        return;
    }
    for (int i = 0; i < pinWriteCount; i++) {
        const PinWrite& w = pinWrites[i];
        // A stale pin (a state taken with one in): the checked values go back as the cart's, the others as the pin's own
        // (what they held before isn't known; the next map load brings the cart's back anyway).
        pinWriteSaved[i] = own ? pinGet(read32, table + w.off, w.width) : w.check ? w.orig : w.value;
    }
    for (int i = 0; i < pinWriteCount; i++) pinPut(read32, write32, table + pinWrites[i].off, pinWrites[i].width, pinWrites[i].value);
    pinTable = table;
    pinApplied = 1;
    int at = pinPast4Next;
    for (int i = 0; i < PIN_PAST4; i++) {
        const PinPast4& p = pinPast4[i];
        bool same = p.map == pinReq.zone && p.count == pinWriteCount;
        for (int j = 0; same && j < p.count; j++) same = p.writes[j].off == pinWrites[j].off && p.writes[j].value == pinWrites[j].value;
        if (same) at = i;
    }
    if (at == pinPast4Next) pinPast4Next = (pinPast4Next + 1) % PIN_PAST4;
    PinPast4& past = pinPast4[at];
    past.map = pinReq.zone;
    past.count = pinWriteCount;
    for (int i = 0; i < pinWriteCount; i++) { past.writes[i] = pinWrites[i]; past.saved[i] = pinWriteSaved[i]; }
    pinState = PIN_IN;
}

// A battle's first frames: [competitor] 0 a wild Pokémon, else a trainer's (-1 unreadable yet: wait).
void pinBattle(uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t), int competitor)
{
    if (!pinApplied || competitor < 0) return;
    pinRestore(read32, write32);
    if (competitor == 0) {
        pinReq.zone = -1;
        pinState = PIN_ENDED;
    }
}
}

void pk_nds_field_set_wild_pin(int zone, int first, int count, const uint32_t* orig, int species, int min, int max)
{
    if (zone < 0 || first < 0 || count < 1 || count > PIN_MAX || first + count > PIN_TABLE_SLOTS || !orig
        || species <= 0 || species > 0x7FF || min < 1 || max < min || max > 100) {
        pinReq.zone = -1;   // out on the next field frame
        if (pinState != PIN_ENDED) pinState = PIN_NONE;
        return;
    }
    if (pinApplied && (zone != pinReq.zone || first != pinReq.first || count != pinReq.count || species != pinReq.species
                       || min != pinReq.min || max != pinReq.max)) {
        pinOld.pending = 1;
        pinOld.table = pinTable;
        pinOld.first = pinReq.first;
        pinOld.count = pinReq.count;
        pinOld.word = pinWord;
        for (int i = 0; i < pinReq.count; i++) pinOld.saved[i] = pinSaved[i];
        pinApplied = 0;
    }
    pinReq.zone = zone;
    pinReq.first = first;
    pinReq.count = count;
    for (int i = 0; i < count; i++) pinReq.orig[i] = pinMasked(orig[i]);
    pinReq.species = (uint16_t) species;
    pinReq.min = (uint8_t) min;
    pinReq.max = (uint8_t) max;
    pinState = PIN_WAITING;
}

void pk_nds_field_set_wild_pin_writes(int map, const uint32_t* triples, int n)
{
    bool ok = map >= 0 && triples && n >= 1 && n <= PIN_WRITES;
    for (int i = 0; ok && i < n; i++) {
        const uint32_t off = triples[3 * i] & 0xFFFF, width = triples[3 * i] >> 16 & 0xFF;
        ok = (width == 1 || width == 2 || width == 4) && off % width == 0 && off + width <= PIN_GEN4_TABLE_BYTES;
    }
    if (!ok) {
        pinReq.zone = -1;   // out on the next field frame
        if (pinState != PIN_ENDED) pinState = PIN_NONE;
        return;
    }
    bool same = pinApplied && pinReq.first < 0 && map == pinReq.zone && n == pinWriteCount;
    for (int i = 0; same && i < n; i++) same = pinWrites[i].off == (triples[3 * i] & 0xFFFF) && pinWrites[i].value == triples[3 * i + 2];
    if (pinApplied && !same && pinReq.first < 0) {
        // The pin in now comes out on the next field frame (pinField4), before this one goes in.
        for (int i = 0; i < pinWriteCount; i++) { undoWrites[i] = pinWrites[i]; undoSaved[i] = pinWriteSaved[i]; }
        undoCount = pinWriteCount;
        undoTable = pinTable;
    }
    if (!same) pinApplied = 0;
    pinReq.zone = map;
    pinReq.first = -1;
    pinReq.count = 0;
    pinWriteCount = n;
    for (int i = 0; i < n; i++) {
        pinWrites[i].off = (uint16_t) (triples[3 * i] & 0xFFFF);
        pinWrites[i].width = (uint8_t) (triples[3 * i] >> 16 & 0xFF);
        pinWrites[i].check = (uint8_t) (triples[3 * i] >> 24 & 1);
        pinWrites[i].orig = triples[3 * i + 1];
        pinWrites[i].value = triples[3 * i + 2];
    }
    pinState = PIN_WAITING;
}

int pk_nds_field_wild_pin_state(void)
{
    return pinState;
}

void pk_nds_field_reset_wild(void)
{
    holding = holding5 = checked = 0;
    pinApplied = 0;   // a new RAM image: the pin goes in again (or is found there) on the field
    pinOld.pending = 0;
    undoCount = 0;
    otherBackDue = !otherOn;
    checkedData = checkedMap = 0;
    heldData = heldMap = heldTable = heldZone5 = 0;
    gen5SwitchAsked = gen5ForgetAsked = 0;
    gen5SinceBattle = gen5SinceMap = -1;
}

static void gen5Wild(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                     uint32_t gd, int wildOff, int* bits);

// Gen 5's field bits: the scene from the running proc, the field map and the event; the form from the GameData.
static int gen5FieldState(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                          int wildOff)
{
    int bits = PK_NDS_FIELD_KNOWN;
    uint32_t gs = read32(g->fieldSystemPtr);
    const PkNdsGen5Touch* touch = gen5Touch(g);
    if (!inMainRam(gs)) {
        // The title screen, the intro: nothing to read but the name entry, a screen on both (the prompt over its keyboard).
        if (touch && touch->introOverlay && (int) read32(touch->introOverlay) == touch->nameEntryOverlay)
            bits |= PK_NDS_FIELD_MENU | PK_NDS_FIELD_LOCKED | PK_NDS_FIELD_TOUCH;
        return bits;
    }
    uint32_t proc = gen5Proc(g, read32, gs);
    // A door or a warp: no process for ~10 frames, then the field's own with its map still loading (~95), while the top
    // screen zooms into the door, lit. Still the field, only busy: read as a menu screen, EXPAND dropped to the 4:3 and the
    // touch screen floated in, black, at every door (White 2, headless; Gen 4 fades both screens out instead).
    if (gen5SinceMap >= 0 && ++gen5SinceMap > GEN5_WARP) gen5SinceMap = -1;
    const int warping = gen5SinceMap >= 0 ? PK_NDS_FIELD_SCREEN | PK_NDS_FIELD_LOCKED | PK_NDS_FIELD_TEXT : 0;   // as its event has it before and after
    if (!proc) return bits | warping;
    int overlay = (int) read32(proc + g->offProcOverlay);
    uint32_t fieldMap = read32(gs + g->offFieldMap);
    uint32_t event = read32(gs + g->offEvent);
    if (overlay == g->battleOverlay) {
        gen5SinceBattle = 0;
        gen5SinceMap = -1;
        // WILD PIN: BATTLE_SETUP_PARAM (the proc's param) competitor, 0 a wild Pokémon (ShinyOdds.DsRoller's read).
        if (pinApplied && write32) {
            const uint32_t param = read32(proc + 0x10);
            pinBattle(read32, write32, inMainRam(param) ? (int) read32(param) : -1);
        }
        return bits | PK_NDS_FIELD_BATTLE | PK_NDS_FIELD_LOCKED | (touch ? gen5BattleTouch(g, touch, read32, proc) : 0);
    }
    gen5SwitchAsked = gen5ForgetAsked = 0;
    // The way back from a battle: a few frames of its closing overlay (92 in Black), then the field's own overlay while
    // its map loads (~95 frames). Neither is an app on the touch screen; read as one, the touch screen floated in empty,
    // with its loading dots, after every battle (headless, Black on Route 1). The field's next app comes in as usual.
    if (gen5SinceBattle >= 0 && gen5SinceBattle < 1000) gen5SinceBattle++;
    const bool fieldReady = overlay == g->fieldOverlay && inMainRam(fieldMap);
    if (fieldReady) gen5SinceBattle = -1;
    else if (gen5SinceBattle >= 0 && (overlay == g->fieldOverlay || gen5SinceBattle <= GEN5_BATTLE_CLOSING))
        return bits | PK_NDS_FIELD_LOCKED;
    if (overlay == g->fieldOverlay && !fieldReady && warping) return bits | warping;
    gen5SinceMap = fieldReady ? 0 : -1;
    if (overlay != g->fieldOverlay || !inMainRam(fieldMap)) {
        bits |= PK_NDS_FIELD_MENU | PK_NDS_FIELD_LOCKED;
        if (touch) {
            bits |= PK_NDS_FIELD_TOUCH;
            for (int o : touch->touchOnly) if (o && o == overlay) bits |= PK_NDS_FIELD_TOUCH_ONLY;
        }
        return bits;
    }
    bits |= PK_NDS_FIELD_SCREEN;
    // A script, a text box, the X menu (drawn on the touch screen over the field), a warp: each runs as an event.
    if (event) bits |= PK_NDS_FIELD_LOCKED | PK_NDS_FIELD_TEXT;
    // The X menu, or what it runs on the field (the save's prompt: two events under it).
    if (touch && inMainRam(event)) {
        uint32_t e = event;
        for (int depth = 0; depth < 3 && inMainRam(e); depth++, e = read32(e)) {
            if (read32(e + 4) == touch->startMenuEvent) { bits |= PK_NDS_FIELD_TOUCH; break; }
        }
    }
    if (touch && gen5Dowsing(read32, fieldMap)) bits |= PK_NDS_FIELD_TOUCH_BESIDE;
    uint32_t gd = read32(gs + g->offGameData);
    if (!inMainRam(gd)) return bits;
    uint32_t form = read32(gd + g->offMoveForm);
    bits |= PK_NDS_FIELD_AVATAR;
    if (form == AVATAR_CYCLING) bits |= PK_NDS_FIELD_BIKE;
    if (form == AVATAR_SURFING) bits |= PK_NDS_FIELD_SURF;
    if (write32) gen5Wild(g, read32, write32, gd, wildOff, &bits);
    return bits;
}

static void gen5Wild(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                     uint32_t gd, int wildOff, int* bits)
{
    uint32_t ev = read32(gd + g->offEventData);
    if (!inMainRam(ev)) return;
    uint32_t table = ev + g->offEncounterRates;
    uint32_t zone = read32(gd + g->offZone) & 0xFFFF;
    pinField(read32, write32, table, zone);
    uint32_t w0 = read32(table), w1 = read32(table + 4);
    if (holding5 && (table != heldTable || zone != heldZone5)) holding5 = 0;   // a new zone loaded its own table
    if (wildOff) {
        if (!holding5 || w0 || (w1 & 0x00FFFFFFu)) {
            // Rates back while held are the game's: the zone's table loaded again (as in Gen 4's hold), what goes back.
            heldRates[0] = w0;
            heldRates[1] = w1 & 0x00FFFFFFu;
            heldTable = table;
            heldZone5 = zone;
            holding5 = 1;
        }
        checked = 0;
        if (w0) write32(table, 0);
        if (w1 & 0x00FFFFFFu) write32(table + 4, w1 & 0xFF000000u);
    } else {
        if (holding5 && table == heldTable && zone == heldZone5 && !w0 && !(w1 & 0x00FFFFFFu)) {
            write32(table, heldRates[0]);
            write32(table + 4, (w1 & 0xFF000000u) | heldRates[1]);
        }
        holding5 = 0;
        // A zone still at 0 where the cart has rates: a hold this process doesn't remember (a resume state taken while
        // OFF) - the cart's go back ([zone, rates 0-3, rates 4-6], pk_nds_field_set_rates).
        if (!checked || table != checkedData || zone != checkedMap) {
            auto it = cartRates.find(zone);
            if (it != cartRates.end() && !w0 && !(w1 & 0x00FFFFFFu) && (it->second.first || it->second.second)) {
                write32(table, it->second.first);
                write32(table + 4, (w1 & 0xFF000000u) | (it->second.second & 0x00FFFFFFu));
            }
            checked = 1;
            checkedData = table;
            checkedMap = zone;
        }
    }
    if (holding5) *bits |= PK_NDS_FIELD_WILD_HELD;
}

int pk_nds_bgm_settle(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    if (!g || !g->seqPlayers) return 0x7F00;
    // NNSSndSeqPlayer (0x44 bytes): its handle's address first, the volume fader { origin, target, counter, frame } at
    // 0x1C, status at 0x2C (byte 0 playing, byte 2 paused). A fade is run by the ARM9 a frame at a time
    // (NNS_SndPlayerMoveVolume), so a copy taken mid-fade would stay at that volume.
    for (uint32_t i = 0; i < 16; i++) {
        uint32_t p = g->seqPlayers + i * 0x44;
        if ((read32(p + 0x2C) & 0xFF) && (int32_t) read32(p + 0x24) < (int32_t) read32(p + 0x28)) return -1;
    }
    if (!g->bgmDepth) return 0x7F00;   // Gen 4: no song's player read, so always full volume
    // Gen 5: the song's player is the one holding the BGM stack entry's handle (the entry + 4). Headless in Black, a
    // song coming back after a battle (or the battle's after its interlude) was paused at volume 0 when its id changed,
    // un-paused and faded in 6 - 24 frames later: a copy taken in between stayed silent until the next song.
    uint32_t depth = read32(g->bgmDepth);
    if (depth > 7) return -1;
    uint32_t handle = g->currentBgm + 0x1C * depth + 4;
    for (uint32_t i = 0; i < 16; i++) {
        uint32_t p = g->seqPlayers + i * 0x44;
        if (read32(p) != handle) continue;
        uint32_t status = read32(p + 0x2C);
        if (!(status & 0xFF) || (status & 0xFF0000)) return -1;
        uint32_t target = read32(p + 0x20) & 0xFFFF;
        return (int) ((i << 16) | target);
    }
    return -1;
}

// The US cart's call set (1 Platinum's, 2 HeartGold / SoulSilver's, 11 Diamond / Pearl's) for the builds that are its code whole (DsBag.kt's
// SAME_CODE_BUILDS: the English carts sold in Europe, rev 10, and US Platinum rev 0; Europe's Diamond / Pearl, rev 13): the helpers' tables below are theirs
// too. Any other cart its own.
static int usSet(const PkNdsFieldGame* g)
{
    const int set = g->callSet;
    if (set >= 300 && set < 300 + PK_NDS_PORTS4P_COUNT) {
        const PkNdsPort4P& p = PK_NDS_PORTS4P[set - 300];
        if (!strcmp(p.code, "CPUE") && (p.revision == 0 || p.revision == 10)) return 1;
    }
    if (set >= 100 && set < 100 + PK_NDS_PORTS4_COUNT) {
        const PkNdsPort4& p = PK_NDS_PORTS4[set - 100];
        if ((!strcmp(p.code, "IPKE") || !strcmp(p.code, "IPGE")) && p.revision == 10) return 2;
    }
    if (set >= 400 && set < 400 + PK_NDS_PORTS4D_COUNT) {
        const PkNdsPort4D& p = PK_NDS_PORTS4D[set - 400];
        if ((!strcmp(p.code, "ADAE") || !strcmp(p.code, "APAE")) && p.revision == 13) return 11;
    }
    return set;
}

// EXP SHARE on the DS.
// Gen 4 (Platinum US rev 1, HeartGold / SoulSilver US; pret's pokeplatinum / pokeheartgold): BtlCmd_CalcExpGain counts the
// party Pokémon standing with their bit in BattleContext.sideGetExpMask[the foe's side] (+0xA4, two words: set as each one
// is sent out, cleared for a new foe) and gives each `gainedExp` (+0x9C) = the EXP over that count - or, with an Exp.
// Share held, half of it over that count, the other half (`sharedExp`, +0xA0) over the holders; GetExp pays the masked
// ones and the holders, never the fainted. FULL EXP divides by 1 (`ldr r1, [sp, #4]`, the count, -> `movs r1, #1`, at
// +0x102 and +0x142 of the function) and takes the whole EXP on the Exp. Share path (+0x104: `adds r0, r4, #0`, the halved
// EXP, -> `adds r0, r0, #0`, the whole). The same code at those offsets in both games, read off headless battles.
// Gen 5 (Black / White / Black 2 / White 2 US; no decomp: the battle overlay's EXP routine, found by the traded bonus's
// fx32 0x1B33 and read in Ghidra): each foe's BTL_POKEPARAM keeps who fought it (+0xD0 a count, +0xD1 the ids, up to 24);
// the routine counts the standing ones and gives each the EXP over that count - with an Exp. Share (item 216) held, the
// EXP halved first (`subs r1, r1, r0`), the half over the holders. FULL EXP: that `subs` -> a `nop` (the participants keep
// the whole) and the count -> 1 (`adds r1, r6, #0` -> `movs r1, #1`). White is Black's code 0x20 higher, White 2 Black
// 2's 0x40.
// SPLIT (and FULL) mark every party Pokémon that isn't an egg as having fought, every frame of a battle: Gen 4 the
// masks, Gen 5 every foe's list (the player's ids are their party places, the mask's bits). The patch: all of a game's
// sites or none, only over the bytes expected (the battle's overlay is loaded only in a battle), put back when FULL goes,
// so with the item held everyone gets the whole EXP and a holder its half on top.
// MODERN (Gen 4; Gen 6's way: the ones that fought the whole, the rest half): FULL's patch, the game's own masks left alone,
// and two places of Task_GetExp (pret's pokeheartgold, pokeplatinum and pokediamond: one routine, Diamond / Pearl's with its
// stack a word lower and the Exp. Share's effect 0x32), each rewritten in its own room. The search for the next slot to pay stops at a holder or a masked one: its item read becomes
// MON_DATA_IS_EGG, and anything but an egg is paid (the fainted and Lv 100 ones are skipped further on, as ever). The
// amount, `if (mask & slot) exp = gainedExp; if (holds an Exp. Share) exp += sharedExp`, becomes `exp = gainedExp; if
// (!(mask & slot)) exp = max(exp / 2, 1)`, the holder's half on top as before. Each one keeps its own message box. The
// German cart's code run in an emulator (600 EXP: 600 / 300, an egg passed over).
// Task_GetExp is looked for around its usual distance from BtlCmd_CalcExpGain (EXP_GETEXP_REACH: a hack's calls move it, and
// not every language's was read); every word of it has to match, or MODERN runs as FULL EXP.
namespace {
struct ExpSite { uint32_t addr; uint16_t orig, patched; };
struct ExpWord { uint16_t off, orig, patched; };
struct ExpGame { int callSet; ExpSite sites[3]; int n; uint32_t getExp; const ExpWord* modern; };   // getExp: MODERN's places count from here, 0 = none
// From BtlCmd_CalcExpGain to MODERN's first place, and how far around it that is looked for.
constexpr uint32_t EXP_GETEXP_HGSS = 0x723C, EXP_GETEXP_PLATINUM = 0x7184, EXP_GETEXP_DP = 0x6EE4;
constexpr uint32_t EXP_GETEXP_REACH = 0x100;
constexpr int EXP_MODERN_WORDS = 20;
const ExpWord EXP_MODERN[EXP_MODERN_WORDS] = {   // Platinum, HeartGold / SoulSilver
    // The next slot to pay: `movs r1, #6` (the item) -> IS_EGG; then `cmp r0, #0; beq <pay it>; b <the next slot>`.
    {0x000, 0x2106, 0x214C}, {0x00A, 0x0400, 0x2800}, {0x00C, 0x0C00, 0xD017}, {0x00E, 0x2101, 0xE00F},
    // How much: r2 = gainedExp (ctx +0x9C), halved (at least 1) unless the slot's bit is in the mask ...
    {0x16C, 0x4208, 0x9A09}, {0x16E, 0xD003, 0x329C}, {0x170, 0x9809, 0x6812}, {0x172, 0x309C, 0x4208},
    {0x174, 0x6800, 0xD102}, {0x176, 0x900E, 0x0852}, {0x178, 0x9806, 0xD100}, {0x17A, 0x2833, 0x2201},
    // ... and sharedExp (+0xA0) on top for a holder (HOLD_EFFECT_EXP_SHARE, 0x33).
    {0x17C, 0xD106, 0x9806}, {0x17E, 0x9809, 0x2833}, {0x180, 0x30A0, 0xD103}, {0x182, 0x9009, 0x9909},
    {0x184, 0x6801, 0x31A0}, {0x186, 0x980E, 0x6809}, {0x188, 0x1840, 0x1852}, {0x18A, 0x900E, 0x920E},
};
const ExpWord EXP_MODERN_DP[EXP_MODERN_WORDS] = {   // Diamond / Pearl
    {0x000, 0x2106, 0x214C}, {0x00A, 0x0400, 0x2800}, {0x00C, 0x0C00, 0xD017}, {0x00E, 0x2101, 0xE00F},
    {0x16C, 0x4208, 0x9A08}, {0x16E, 0xD003, 0x329C}, {0x170, 0x9808, 0x6812}, {0x172, 0x309C, 0x4208},
    {0x174, 0x6800, 0xD102}, {0x176, 0x900D, 0x0852}, {0x178, 0x9806, 0xD100}, {0x17A, 0x2832, 0x2201},
    {0x17C, 0xD106, 0x9806}, {0x17E, 0x9808, 0x2832}, {0x180, 0x30A0, 0xD103}, {0x182, 0x9008, 0x9908},
    {0x184, 0x6801, 0x31A0}, {0x186, 0x980D, 0x6809}, {0x188, 0x1840, 0x1852}, {0x18A, 0x900D, 0x920D},
};
constexpr uint32_t EXP_MODERN_LEN = 0x18C;
constexpr uint16_t THUMB_NOP = 0x46C0;   // mov r8, r8
const ExpGame EXP_GAMES[] = {
    {1, {{0x02241D34 + 0x102, 0x9901, 0x2101}, {0x02241D34 + 0x104, 0x1C20, 0x1C00}, {0x02241D34 + 0x142, 0x9901, 0x2101}}, 3,
        0x02241D34 + EXP_GETEXP_PLATINUM, EXP_MODERN},
    {2, {{0x0223E6A0 + 0x102, 0x9901, 0x2101}, {0x0223E6A0 + 0x104, 0x1C20, 0x1C00}, {0x0223E6A0 + 0x142, 0x9901, 0x2101}}, 3,
        0x0223E6A0 + EXP_GETEXP_HGSS, EXP_MODERN},
    {3, {{0x021CB368, 0x1A09, THUMB_NOP}, {0x021CB3EE, 0x1C31, 0x2101}}, 2, 0, nullptr},   // Black (overlay 93)
    {4, {{0x021CB388, 0x1A09, THUMB_NOP}, {0x021CB40E, 0x1C31, 0x2101}}, 2, 0, nullptr},   // White
    {5, {{0x021AEEB0, 0x1A09, THUMB_NOP}, {0x021AEF36, 0x1C31, 0x2101}}, 2, 0, nullptr},   // Black 2 (overlay 167)
    {6, {{0x021AEEF0, 0x1A09, THUMB_NOP}, {0x021AEF76, 0x1C31, 0x2101}}, 2, 0, nullptr},   // White 2
    // Diamond / Pearl (overlay 11; pokediamond's CalcExperienceGain): Platinum's routine but for two constants, the
    // BattleContext words and the three sites at the same offsets.
    {11, {{0x022338FC + 0x102, 0x9901, 0x2101}, {0x022338FC + 0x104, 0x1C20, 0x1C00}, {0x022338FC + 0x142, 0x9901, 0x2101}}, 3,
        0x022338FC + EXP_GETEXP_DP, EXP_MODERN_DP},
};

// The other Gen 4 carts (2026-11-24): BtlCmd_CalcExpGain is the US carts' code byte for byte in each one's battle overlay
// (Platinum's 16, HeartGold / SoulSilver's 12; found by its code with the BLs and literal pools masked, one match each),
// at its own address, the three sites at the same offsets with the same bytes. By the game table's name: the German and
// French HeartGold / SoulSilver share a table (and an address); Spain's two don't. German Platinum's was worked out, not
// read: its overlays sit 0x40 below the French cart's and 0x60 below the Spanish one's, and both give this address. The app
// offers it only where the player's cart has the routine there (DsExpRoutine.kt).
struct ExpGen4Cart { const char* name; uint32_t calcExpGain; };
const ExpGen4Cart EXP_GEN4_CARTS[] = {
    {"Platinum (France)", 0x0224201C}, {"Platinum (Spain)", 0x0224203C},
    {"Platinum (Germany)", 0x02241FDC},
    {"HeartGold / SoulSilver (Germany)", 0x0223E680}, {"HeartGold / SoulSilver (France)", 0x0223E6C0},
    {"HeartGold (Europe, rev 10)", 0x0223E6A0}, {"SoulSilver (Europe, rev 10)", 0x0223E6A0},
    {"HeartGold (Spain)", 0x0223E6C0}, {"SoulSilver (Spain)", 0x0223E6E0},
    {"Platinum (Italy)", 0x02241EB0}, {"Diamond (Italy)", 0x02233A70}, {"Pearl (Italy)", 0x02233A70},
    {"Diamond (France)", 0x02233BFC}, {"Pearl (France)", 0x02233BFC},
    {"Diamond (Spain)", 0x02233C1C}, {"Pearl (Spain)", 0x02233C1C},
    {"Diamond (Germany)", 0x02233AD0}, {"Pearl (Germany)", 0x02233AD0},
    {"Diamond (Korea)", 0x02233A70}, {"Pearl (Korea)", 0x02233A70},
    {"HeartGold (Italy)", 0x0223E640}, {"SoulSilver (Italy)", 0x0223E640},
    {"HeartGold (Korea)", 0x0223F0A4}, {"SoulSilver (Korea)", 0x0223F0A4},
    {"HeartGold (Japan)", 0x0223DBE8}, {"SoulSilver (Japan)", 0x0223DBE8},
};

// Japanese Diamond / Pearl's (2026-12-27): the same routine from another compiler, the three places a few bytes later and the
// halved EXP loaded before the count.
const ExpGen4Cart EXP_GEN4_JA[] = {
    {"Diamond (Japan)", 0x0223E520}, {"Diamond (Japan, rev 5)", 0x0223E520},
    {"Pearl (Japan)", 0x0223E520}, {"Pearl (Japan, rev 5)", 0x0223E520},
    {"Pearl (Japan, rev 1)", 0x0223E660}, {"Pearl (Japan, rev 6)", 0x0223E660},
};

ExpGame gen4CartExp(const PkNdsFieldGame* g)
{
    ExpGame e = {};
    if (!g || !g->name || g->gen == 5) return e;
    for (const ExpGen4Cart& c : EXP_GEN4_JA) {
        if (strcmp(c.name, g->name) != 0) continue;
        e.callSet = g->callSet;
        e.sites[0] = {c.calcExpGain + 0x10A, 0x1C20, 0x1C00};
        e.sites[1] = {c.calcExpGain + 0x10C, 0x9901, 0x2101};
        e.sites[2] = {c.calcExpGain + 0x14A, 0x9901, 0x2101};
        e.n = 3;
    }
    for (const ExpGen4Cart& c : EXP_GEN4_CARTS) {
        if (strcmp(c.name, g->name) != 0) continue;
        e.callSet = g->callSet;
        e.sites[0] = {c.calcExpGain + 0x102, 0x9901, 0x2101};
        e.sites[1] = {c.calcExpGain + 0x104, 0x1C20, 0x1C00};
        e.sites[2] = {c.calcExpGain + 0x142, 0x9901, 0x2101};
        e.n = 3;
        // MODERN's places, by the family (Japanese Diamond / Pearl's, another compiler's code, has none).
        const bool platinum = !strncmp(c.name, "Platinum", 8), dp = !strncmp(c.name, "Diamond", 7) || !strncmp(c.name, "Pearl", 5);
        e.getExp = c.calcExpGain + (platinum ? EXP_GETEXP_PLATINUM : dp ? EXP_GETEXP_DP : EXP_GETEXP_HGSS);
        e.modern = dp ? EXP_MODERN_DP : EXP_MODERN;
    }
    return e;
}

// Where MODERN's places start: [e]'s usual place, else the nearest one around it whose words are all the game's or all ours; 0
// = the code isn't there.
template <typename Read16>
uint32_t modernAt(const ExpGame& e, Read16 r16, bool& orig, bool& ours)
{
    auto stands = [&](uint32_t at) {
        orig = ours = true;
        for (int i = 0; i < EXP_MODERN_WORDS && (orig || ours); i++) {
            const uint16_t now = r16(at + e.modern[i].off);
            orig &= now == e.modern[i].orig;
            ours &= now == e.modern[i].patched;
        }
        return orig || ours;
    };
    for (uint32_t d = 0; d <= EXP_GETEXP_REACH; d += 2) {
        if (stands(e.getExp + d)) return e.getExp + d;
        if (d && stands(e.getExp - d)) return e.getExp - d;
    }
    return 0;
}

// Gen 5: every foe-side BTL_POKEPARAM's who-fought-it list set to the mask's ids. The main module holds two BTL_POKECONs,
// the clients' (+0xC8) and the server's (+0xC8 + 0xE8: the EXP routine's, through the server flow's +8), each a party a
// client from +4, 0x1C bytes apart: { BTL_POKEPARAM* member[6], u32 count }; client 0 the player's, left alone.
void gen5MarkFought(const PkNdsFieldGame* g, uint32_t mask, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t))
{
    uint32_t gs = read32(g->fieldSystemPtr);
    uint32_t proc = inMainRam(gs) ? gen5Proc(g, read32, gs) : 0;
    if (!proc || (int) read32(proc + g->offProcOverlay) != g->battleOverlay) return;
    uint32_t main = read32(proc + g->offProcWork);
    if (!inMainRam(main)) return;
    uint8_t list[8] = {0};
    int n = 0;
    for (int slot = 0; slot < 6; slot++) if (mask & (1u << slot)) list[1 + n++] = (uint8_t) slot;
    list[0] = (uint8_t) n;
    const uint32_t w0 = list[0] | (list[1] << 8) | (list[2] << 16) | ((uint32_t) list[3] << 24);
    const uint32_t w1 = list[4] | (list[5] << 8) | (list[6] << 16) | ((uint32_t) list[7] << 24);
    for (uint32_t con : { main + 0xC8, main + 0xC8 + 0xE8 }) {
        for (int client = 1; client < 4; client++) {
            const uint32_t party = con + 4 + client * 0x1C;
            const uint32_t count = read32(party + 0x18);
            if (count == 0 || count > 6) continue;
            for (uint32_t i = 0; i < count; i++) {
                const uint32_t pp = read32(party + i * 4);
                if (!inMainRam(pp) || (pp & 3)) continue;
                if (read32(pp + 0xD0) != w0) write32(pp + 0xD0, w0);
                if (read32(pp + 0xD4) != w1) write32(pp + 0xD4, w1);
            }
        }
    }
}
}

bool pk_nds_exp_share_tick(const PkNdsFieldGame* g, int mode, uint32_t mask, bool patched, uint32_t (*read32)(uint32_t),
                           void (*write32)(uint32_t, uint32_t), void (*write16)(uint32_t, uint16_t))
{
    if (!g) return false;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    const ExpGame* e = nullptr;
    const ExpGame cart = gen4CartExp(g);
    if (cart.n) e = &cart;
    else for (const ExpGame& x : EXP_GAMES) if (x.callSet == usSet(g)) e = &x;
    if (!e) return false;
    // FULL EXP's patch: all of the game's sites the game's (or ours) before anything changes.
    bool orig = true, ours = true;
    for (int k = 0; k < e->n; k++) {
        const uint16_t now = r16(e->sites[k].addr);
        orig &= now == e->sites[k].orig;
        ours &= now == e->sites[k].patched;
    }
    (void) patched;
    const bool loaded = orig || ours;   // the battle's code is there
    const uint32_t first = e->sites[0].addr, length = e->sites[e->n - 1].addr + 2 - first;
    const bool whole = mode == 2 || mode == 3;
    if (!whole || !orig) pk_nds_settle::forget(first);
    if (whole && orig && pk_nds_settle::settled(first, length, read32)) {
        for (int k = 0; k < e->n; k++) write16(e->sites[k].addr, e->sites[k].patched);
        ours = true;
    } else if (!whole && ours) {
        for (int k = 0; k < e->n; k++) write16(e->sites[k].addr, e->sites[k].orig);
        ours = false;
    }
    // MODERN's part of GetExp, the same way.
    bool modernOrig = false, modernOurs = false;
    if (e->getExp) {
        const uint32_t at = loaded ? modernAt(*e, r16, modernOrig, modernOurs) : 0;
        if (mode != 3 || !modernOrig) pk_nds_settle::forget(at ? at : e->getExp);
        if (mode == 3 && modernOrig && pk_nds_settle::settled(at, EXP_MODERN_LEN, read32)) {
            for (int i = 0; i < EXP_MODERN_WORDS; i++) write16(at + e->modern[i].off, e->modern[i].patched);
        } else if (mode != 3 && modernOurs) {
            for (int i = 0; i < EXP_MODERN_WORDS; i++) write16(at + e->modern[i].off, e->modern[i].orig);
        }
    }
    // SPLIT / FULL: who fought, in a battle. MODERN reads the game's own marks; only where GetExp isn't the cart's (a hack,
    // known once FULL's part is in) does it run as FULL EXP.
    const bool marks = mode == 1 || mode == 2 || (mode == 3 && ours && !modernOrig && !modernOurs);
    if (marks && mask) {
        if (g->gen == 5) {
            gen5MarkFought(g, mask, read32, write32);
        } else if (const uint32_t ctx = pk_nds_battle_context(g, read32)) {
            for (uint32_t side = 0; side < 2; side++)
                if (read32(ctx + 0xA4 + side * 4) != mask) write32(ctx + 0xA4 + side * 4, mask);
        }
    }
    return whole && ours;
}

// LEVEL CAP on the DS: the battle's own "level 100" checks made the cap's.
// Gen 4 (pret's pokeplatinum BattleScript_GetExpTask / pokeheartgold Task_GetExp): a Pokémon gets EXP only while its level
// != MAX_POKEMON_LEVEL (`cmp r0, #100; bne`) -> `cmp r0, #cap; bcc`, so none at or past the cap; Pokemon_ShouldLevelUp /
// Pokemon_TryLevelUp (ARM9) stops at 100 (`cmp r1, #100; bls`, the next level) -> the cap, so a win that crosses it stops
// there - with the whole win's EXP, which the task adds before that check: the level catches up when the cap moves, or when
// the game works it out from the EXP (Pokemon_FromBoxPokemon, the day care's CalcLevelAndStats). That ARM9 function is
// also the day care's (Platinum's overlay 5, HG / SS's get_egg.c): it's capped only while the battle's overlay holds our
// bytes, and put back the first frame it doesn't; the day care runs from the field's scripts, never in a battle.
// Gen 5 (no decomp; Black's overlay 93 read by hand): the EXP loop skips a Pokémon whose level >= 100 (`cmp r0, #100;
// bge`) and the level-up step (one level a call) stops at 100 (`cmp r2, #100; blo`), returning without adding the rest of
// the EXP - so the cap there is GBA's rule exactly: nothing at the cap, a crossing win's rest lost. White is Black's code
// 0x20 higher, Black 2's overlay 167 by the same bytes, White 2 Black 2's 0x40 higher.
namespace {
// imm: the cap into the low byte. next: the halfword after an imm site while ours is in, which tells a cap from other code there.
struct CapSite { uint32_t addr; uint16_t orig; uint16_t patched; bool imm; bool arm9; uint16_t next; };
struct CapGame { int callSet; CapSite sites[3]; int n; };
const CapGame CAP_GAMES[] = {
    {1, {{0x02249008, 0x2864, 0x2800, true, false, 0xD300}, {0x0224900A, 0xD100, 0xD300, false, false, 0}, {0x02076B68, 0x2964, 0x2900, true, true, 0xD902}}, 3},
    {2, {{0x02245A2C, 0x2864, 0x2800, true, false, 0xD300}, {0x02245A2E, 0xD100, 0xD300, false, false, 0}, {0x02070E08, 0x2964, 0x2900, true, true, 0xD902}}, 3},
    {3, {{0x021C5384, 0x2864, 0x2800, true, false, 0xDA3D}, {0x021D69C4, 0x2A64, 0x2A00, true, false, 0xD300}}, 2},   // Black (overlay 93)
    {4, {{0x021C53A4, 0x2864, 0x2800, true, false, 0xDA3D}, {0x021D69E4, 0x2A64, 0x2A00, true, false, 0xD300}}, 2},   // White
    {5, {{0x021A8E9C, 0x2864, 0x2800, true, false, 0xDA3C}, {0x021BC1C4, 0x2A64, 0x2A00, true, false, 0xD300}}, 2},   // Black 2 (overlay 167)
    {6, {{0x021A8EDC, 0x2864, 0x2800, true, false, 0xDA3C}, {0x021BC204, 0x2A64, 0x2A00, true, false, 0xD300}}, 2},   // White 2
};
uint16_t capValue(const CapSite& s, int cap) { return s.imm ? (uint16_t) (s.patched | (cap & 0xFF)) : s.patched; }
}

int pk_nds_level_cap_tick(const PkNdsFieldGame* g, int cap, int written, uint32_t (*read32)(uint32_t),
                          void (*write16)(uint32_t, uint16_t))
{
    if (!g) return 0;
    const CapGame* e = nullptr;
    for (const CapGame& x : CAP_GAMES) if (x.callSet == usSet(g)) e = &x;
    if (!e) return 0;
    if (cap < 1 || cap > 99) cap = 0;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    // The cap the code holds, read from it: a state saved in a battle brings its own back, whatever [written] says. Taken for
    // the game's own it was never moved nor put back, and ARM9's check kept every level under the old cap from then on.
    int held = 0;
    bool arm9Site = false;
    for (int k = 0; k < e->n; k++) arm9Site |= e->sites[k].arm9;
    for (int k = 0, first = 1; k < e->n; k++) {
        const CapSite& s = e->sites[k];
        if (!s.imm || s.arm9 != arm9Site) continue;   // Gen 4: ARM9's place, always there; Gen 5: both of the battle's
        const uint16_t now = r16(s.addr);
        const int in = now & 0xFF;
        const int c = (now & 0xFF00) == s.patched && in >= 1 && in <= 99 && r16(s.addr + 2) == s.next ? in : 0;
        held = first || c == held ? c : 0;
        first = 0;
    }
    if (held) written = held;
    // The battle's sites (an overlay: there only in a battle) as the game has them, or ours at the written cap.
    bool orig = true, ours = written != 0;
    for (int k = 0; k < e->n; k++) {
        if (e->sites[k].arm9) continue;
        const uint16_t now = r16(e->sites[k].addr);
        orig &= now == e->sites[k].orig;
        ours &= written && now == capValue(e->sites[k], written);
    }
    auto arm9Ok = [&](int c) {   // every ARM9 site the game's (c = 0) or ours at c
        for (int k = 0; k < e->n; k++)
            if (e->sites[k].arm9 && r16(e->sites[k].addr) != (c ? capValue(e->sites[k], c) : e->sites[k].orig)) return false;
        return true;
    };
    // The game's own code there: only once it's unpacked (pk_nds_code_settle.h), every place of it.
    bool ready = true;
    for (int k = 0; k < e->n; k++) {
        if (e->sites[k].arm9) continue;
        if (cap && orig) ready &= pk_nds_settle::settled(e->sites[k].addr, 2, read32);
        else pk_nds_settle::forget(e->sites[k].addr);
    }
    if (cap && ((orig && ready) || (ours && written != cap)) && (arm9Ok(0) || (written && arm9Ok(written)))) {
        for (int k = 0; k < e->n; k++) write16(e->sites[k].addr, capValue(e->sites[k], cap));
        return cap;
    }
    if (cap && ours && written == cap) return cap;
    // Off, or the battle's code gone: ours out (the overlay's bytes go with it; ARM9's are put back).
    if (written) {
        if (ours) for (int k = 0; k < e->n; k++) if (!e->sites[k].arm9) write16(e->sites[k].addr, e->sites[k].orig);
        if (arm9Ok(written)) for (int k = 0; k < e->n; k++) if (e->sites[k].arm9) write16(e->sites[k].addr, e->sites[k].orig);
    }
    return 0;
}

// ALWAYS CATCH on the DS. Gen 4 (pret's pokeplatinum BattleScript_CalcCatchShakes / pokeheartgold
// BattleSystem_CalculateBallShakes, the ball throw's command in the battle overlay: Platinum's 16, HeartGold / SoulSilver's
// 12): after the shake loop `if (itemTemp == ITEM_MASTER_BALL) shakes = BALL_3_SHAKES_SUCCESS` - `ldr r0, [ctx, #0x128];
// cmp r0, #1; bne +0; movs r5, #4` - its bne made a nop, so every ball that reaches the formula gets the four shakes (one at a full catch rate
// already does). HeartGold and SoulSilver share the code and its address (callSet 2).
// Gen 5 (no decomp: Black 2's overlay 167 read by hand, the others found by its code). The battle server's catch routine
// (the foe, the ball, out: the shakes and whether it's caught) opens with the Master Ball's own rule:
// `cmp r0, #1; bne <the formula>; movs r0, #3; strb r0, [shakes]; ... return 1`. With that bne a nop every ball gets three
// shakes and the catch. Its caller turns trainer battles away before it (Gen 4's too). The routine is in the battle's
// overlay (Black / White 93, Black 2 / White 2 167), loaded only in a battle, so the patch goes in whenever the code there
// is the game's (the overlay loaded again) and comes out when turned off; the bytes around it say it's that routine, not
// another overlay at the same address. Played headless on Black 2: a Lv 4 PURRLOIN at full HP broke out of a POKé BALL,
// and with the patch the same throw caught it; on Platinum, HeartGold and SoulSilver a Lv 70 MEWTWO the same way.
namespace {
struct CatchGame {
    int callSet;
    uint32_t bne;
    uint16_t bneOrig;
    int guardOff; uint16_t guard;   // a third word of the routine's, this far from the bne
    uint16_t movs;                  // the bne's next instruction: the Master Ball's shakes
};
const CatchGame CATCH_GAMES[] = {
    {1, 0x0224A94A, 0xD100, -4, 0x5820, 0x2504},   // Platinum (USA, rev 1; overlay 16)
    {2, 0x02247614, 0xD100, -4, 0x5820, 0x2504},   // HeartGold / SoulSilver (USA; overlay 12)
    {3, 0x021CBB4C, 0xD104, -0x18, 0xB5F8, 0x2003},   // Black (overlay 93)
    {4, 0x021CBB6C, 0xD104, -0x18, 0xB5F8, 0x2003},   // White
    {5, 0x021AF6C8, 0xD104, -0x18, 0xB5F8, 0x2003},   // Black 2 (overlay 167)
    {6, 0x021AF708, 0xD104, -0x18, 0xB5F8, 0x2003},   // White 2
};
constexpr uint16_t CATCH_CMP = 0x2801;
}

bool pk_nds_always_catch_tick(const PkNdsFieldGame* g, bool on, uint32_t (*read32)(uint32_t), void (*write16)(uint32_t, uint16_t))
{
    if (!g) return false;
    const CatchGame* e = nullptr;
    for (const CatchGame& x : CATCH_GAMES) if (x.callSet == usSet(g)) e = &x;
    if (!e) return false;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    if (r16(e->bne + e->guardOff) != e->guard || r16(e->bne - 2) != CATCH_CMP || r16(e->bne + 2) != e->movs) return false;
    const uint16_t now = r16(e->bne);
    if (!on || now != e->bneOrig) pk_nds_settle::forget(e->bne);
    else if (!pk_nds_settle::settled(e->bne, 2, read32)) return false;
    if (on && now == e->bneOrig) write16(e->bne, THUMB_NOP);
    else if (!on && now == THUMB_NOP) write16(e->bne, e->bneOrig);
    return on && (now == e->bneOrig || now == THUMB_NOP);
}

// LOW HP BEEP off on the DS (Gen 4 below; Gen 5, no decomp: Black 2's battle sound manager read by hand, found in the others by its
// code). Every frame the battle walks its eight battlers and asks the HP gauge's colour (hp, max): one at 2 (red) asks for
// the low-HP sound, none for the battle's song back (`bl <gauge>; cmp r0, #2; bne; movs r7, #1`). With the compare made
// `cmp r0, #0xFF`, a colour the gauge never gives, no battler counts as low: the sound never starts and one already going
// is switched back. Found by the sound handle that starts only with the lead's HP in the red (Black 2, nds_dump's watch);
// played headless on each cart: 5 / 356 HP into a wild battle, the low-HP handle started without the patch, not with it.
namespace {
struct QuietGame { int callSet; uint32_t cmp; };
const QuietGame QUIET_GAMES[] = {
    {3, 0x02208AB6},   // Black
    {4, 0x02208AD6},   // White
    {5, 0x021F1966},   // Black 2
    {6, 0x021F19A6},   // White 2
};
constexpr uint16_t QUIET_CMP = 0x2802, QUIET_OURS = 0x28FF, QUIET_LDR = 0x6800, QUIET_BNE = 0xD100, QUIET_MOVS = 0x2701,
                   QUIET_CMP4 = 0x2804;

// Gen 4 (2026-12-13): SysTask_UpdateRedHPSound (pokeplatinum's battle_main.c, pokeheartgold's overlay 12) asks each battler's
// gauge the same way, red being 1 there (`movs r2, #0x30; bl HealthBar_Color; cmp r0, #1; bne; adds r0, r4, #0; bl
// FlagIndex`). Read in each cart's battle overlay headless (a wild battle, the lead at 5 HP): Platinum's 16, HeartGold /
// SoulSilver's 12 (the same address in both).
struct QuietGen4 { int callSet; uint32_t cmp; };
const QuietGen4 QUIET_GEN4[] = {
    {1, 0x0223D02A},   // Platinum (USA, rev 1)
    {2, 0x022398F2},   // HeartGold / SoulSilver (USA)
};
constexpr uint16_t QUIET4_CMP = 0x2801, QUIET4_MOVS = 0x2230, QUIET4_LSRS = 0x0C09, QUIET4_BNE = 0xD103, QUIET4_ADDS = 0x1C20;
}

bool pk_nds_low_hp_quiet_tick(const PkNdsFieldGame* g, bool quiet, uint32_t (*read32)(uint32_t), void (*write16)(uint32_t, uint16_t))
{
    if (!g) return false;
    const QuietGame* e = nullptr;
    for (const QuietGame& x : QUIET_GAMES) if (x.callSet == usSet(g)) e = &x;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    if (!e && g->gen != 5) {
        for (const QuietGen4& x : QUIET_GEN4) {
            if (x.callSet != usSet(g)) continue;
            if (r16(x.cmp - 6) != QUIET4_MOVS || r16(x.cmp - 8) != QUIET4_LSRS || r16(x.cmp + 2) != QUIET4_BNE
                || r16(x.cmp + 4) != QUIET4_ADDS) return false;
            const uint16_t now = r16(x.cmp);
            if (!quiet || now != QUIET4_CMP) pk_nds_settle::forget(x.cmp);
            else if (!pk_nds_settle::settled(x.cmp, 2, read32)) return false;
            if (quiet && now == QUIET4_CMP) write16(x.cmp, QUIET_OURS);
            else if (!quiet && now == QUIET_OURS) write16(x.cmp, QUIET4_CMP);
            return quiet && (now == QUIET4_CMP || now == QUIET_OURS);
        }
    }
    if (!e) return false;
    if (r16(e->cmp - 0x14) != QUIET_CMP4 || r16(e->cmp - 0x08) != QUIET_LDR || r16(e->cmp + 2) != QUIET_BNE
        || r16(e->cmp + 4) != QUIET_MOVS) return false;
    const uint16_t now = r16(e->cmp);
    if (!quiet || now != QUIET_CMP) pk_nds_settle::forget(e->cmp);
    else if (!pk_nds_settle::settled(e->cmp, 2, read32)) return false;
    if (quiet && now == QUIET_CMP) write16(e->cmp, QUIET_OURS);
    else if (!quiet && now == QUIET_OURS) write16(e->cmp, QUIET_CMP);
    return quiet && (now == QUIET_CMP || now == QUIET_OURS);
}

// EASY FISHING on the DS. Gen 5 (no decomp: Black 2's field code read by hand, found in the others by its code). As the
// rod is cast the field asks whether something bites: no fishing rate here (the zone's rate byte, 5 / 6 for a rippling
// spot) = nothing; a rippling spot always bites; else the rate (doubled by the lead's ability, `bl <rate>`) against a
// random 0..99 (`cmp r0, r4; bls <bite>`, then the "not even a nibble" return 0). With that `bls` made a `b`, every cast
// where something lives gets its bite; the wait, the window for A and "reeled it in too quickly" stay the game's. Found
// by the reads of the zone's fishing rate byte as the rod went out (Black 2, nds_dump's watch); played headless on each
// cart's save with 20 random seeds: 10 of 20 casts bit without the patch, 20 of 20 with, and A on the bite started the
// battle.
// Gen 4 (pret's pokeplatinum WildEncounters_TryFishingEncounter, overlay 6; pokeheartgold
// FieldSystem_PerformFishEncounterCheck, the field's encounter code): as the rod goes out, no rate for this rod on the
// map = nothing; else the rate (Suction Cups / Sticky Hold doubling it, HG / SS's walking Pokemon's friendship adding to
// it) against LCRNG_RandMod(100) / LCRandRange(100), `cmp <rand>, <rate>; blt <bite>`, then the "not even a nibble"
// return FALSE. That `blt` made a `b`: every cast on a map with fish bites, the game still picking which one. The wait
// (one to four seconds), the window for A (the rod's: 45 / 30 / 15 frames), "reeled it in too quickly" and "the Pokemon
// got away" stay the game's. Found by their code in each cart's field overlay (the fishing check's ability call with
// TRUE, the safari flag after it); HeartGold and SoulSilver share the address.
namespace {
struct FishGuard { int off; uint16_t value; };
struct FishGame { int callSet; uint32_t branch; uint16_t orig, ours; FishGuard guards[4]; };
const FishGame FISH_GAMES[] = {
    // Platinum (USA, rev 1): cmp r5, r6; blt; add sp, #0x94; movs r0, #0 (the cmp r5, #100 of the assert before it)
    {1, 0x022410DA, 0xDB02, 0xE002, {{-2, 0x42B5}, {2, 0xB025}, {4, 0x2000}, {-10, 0x2D64}}},
    // HeartGold / SoulSilver (USA): cmp r0, r4; blt; add sp, #0xa0; movs r0, #0 (the lsls r0, r1, #16 before it)
    {2, 0x02246FD2, 0xDB02, 0xE002, {{-2, 0x42A0}, {2, 0xB028}, {4, 0x2000}, {-6, 0x0408}}},
    // Black / White / Black 2 / White 2: cmp r0, r4; bls; add sp, #0x58; movs r0, #0; pop; add r6, sp, #0x30
    {3, 0x021AA1E6, 0xD902, 0xE002, {{-2, 0x42A0}, {2, 0xB016}, {4, 0x2000}, {6, 0xBDF8}}},
    {4, 0x021AA206, 0xD902, 0xE002, {{-2, 0x42A0}, {2, 0xB016}, {4, 0x2000}, {6, 0xBDF8}}},
    {5, 0x021A1A5C, 0xD902, 0xE002, {{-2, 0x42A0}, {2, 0xB016}, {4, 0x2000}, {6, 0xBDF8}}},
    {6, 0x021A1A9C, 0xD902, 0xE002, {{-2, 0x42A0}, {2, 0xB016}, {4, 0x2000}, {6, 0xBDF8}}},
};
constexpr uint16_t FISH_ADD_R6 = 0xAE0C;   // Gen 5's fifth guard word, +8
}

bool pk_nds_easy_fishing_tick(const PkNdsFieldGame* g, bool on, uint32_t (*read32)(uint32_t), void (*write16)(uint32_t, uint16_t))
{
    if (!g) return false;
    const FishGame* e = nullptr;
    for (const FishGame& x : FISH_GAMES) if (x.callSet == usSet(g)) e = &x;
    if (!e) return false;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    for (const FishGuard& k : e->guards) if (r16(e->branch + k.off) != k.value) return false;
    if (g->gen == 5 && r16(e->branch + 8) != FISH_ADD_R6) return false;
    const uint16_t now = r16(e->branch);
    if (!on || now != e->orig) pk_nds_settle::forget(e->branch);
    else if (!pk_nds_settle::settled(e->branch, 2, read32)) return false;
    if (on && now == e->orig) write16(e->branch, e->ours);
    else if (!on && now == e->ours) write16(e->branch, e->orig);
    return on && (now == e->orig || now == e->ours);
}

// FIELD POISON off on the DS (Gen 4; Gen 5 hurts no poisoned Pokémon on the field). Every step the field's
// Field_UpdatePoison (pokeplatinum's overlay005/field_control.c, pokeheartgold's FieldSystem_UpdatePoison: the field
// overlay, 5 / 1) counts the save's poison steps modulo 4 and on 0 calls Pokemon_DoPoisonDamage on the party
// (`ands r1, r2; strh; ldrh r0, [r0]; cmp r0, #0; beq; movs r0, #0; pop`). With that `beq` a `nop`, every step returns
// FALSE before the damage: no HP lost, no flash, no fainting on the way; the counter keeps counting. Found by the party
// record's HP write in a poisoned walk (nds_dump's watch, its callers), played headless on each cart's save.
namespace {
struct PoisonGame { int callSet; uint32_t beq; };
const PoisonGame POISON_GAMES[] = {
    {1, 0x021D2BBC},   // Platinum (USA, rev 1), overlay 5
    {2, 0x021E7974},   // HeartGold / SoulSilver (USA), overlay 1
};
constexpr uint16_t POISON_BEQ = 0xD001, POISON_CMP = 0x2800, POISON_MOVS = 0x2000, POISON_POP = 0xBD38, POISON_ANDS = 0x4011;
}

bool pk_nds_field_poison_quiet_tick(const PkNdsFieldGame* g, bool quiet, uint32_t (*read32)(uint32_t),
                                    void (*write16)(uint32_t, uint16_t))
{
    if (!g || g->gen == 5) return false;
    const PoisonGame* e = nullptr;
    for (const PoisonGame& x : POISON_GAMES) if (x.callSet == usSet(g)) e = &x;
    if (!e) return false;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    if (r16(e->beq - 2) != POISON_CMP || r16(e->beq + 2) != POISON_MOVS || r16(e->beq + 4) != POISON_POP
        || r16(e->beq - 8) != POISON_ANDS) return false;
    const uint16_t now = r16(e->beq);
    if (!quiet || now != POISON_BEQ) pk_nds_settle::forget(e->beq);
    else if (!pk_nds_settle::settled(e->beq, 2, read32)) return false;
    if (quiet && now == POISON_BEQ) write16(e->beq, THUMB_NOP);
    else if (!quiet && now == THUMB_NOP) write16(e->beq, POISON_BEQ);
    return quiet && (now == POISON_BEQ || now == THUMB_NOP);
}

// The Gen 4 games' task queues (pokeheartgold's sys_task.c: the same 20 bytes in Diamond, Pearl, Platinum, HeartGold,
// SoulSilver, every language, and the hacks on them). SysTaskQueue_InsertTask raises the queue's "inserting" flag, and
// SysTaskQueue_RunTasks, which the VBlank interrupt calls, skips the whole frame while it's up. A VBlank landing in those
// few instructions as the field is rebuilt after a battle leaves its ~18 jobs (a model's textures each) waiting, the next
// frame's ~17 fill the queue's 32 places, and the next SysTask_Create returns NULL: the field's own job, whose NULL the
// next battle's start hands to SysTask_Destroy - a black screen for good (Heartfelt Gold and Mirror Gold, four players'
// reports: "ARM9: data abort (0201F96E)"). The flaw is the game's own (the queue overflowed headless at a DS's speed too);
// DS CPU BOOST only makes the moment likelier. Ours adds the job with the interrupts off instead (IME), in the same 20
// bytes, so the VBlank waits those instructions out and no frame's jobs are skipped:
//   push {r4, lr}; ldr r4, =0x04000200; str r4, [r4, #8]; bl InsertTaskCore; movs r1, #1; str r1, [r4, #8]; pop {r4, pc}
// (r4's bit 0 is clear, so storing it clears IME.)
namespace {
struct TaskQueueGame { uint32_t insert, system; };   // InsertTask; the word holding gSystem's address (the API's literal)
const TaskQueueGame TASK_QUEUE_GAMES[] = {
    {0x0201F8C0, 0x0200E338},   // HeartGold / SoulSilver (USA, Europe and its languages)
    {0x0201F574, 0x0200E058},   // HeartGold / SoulSilver (Japan)
    {0x0201F858, 0x0200E2D0},   // HeartGold / SoulSilver (Korea)
    {0x02020080, 0x0200DE8C},   // Origin HeartGold
    {0x0201CE14, 0x0200DA00},   // Platinum (USA, Europe)
    {0x0201CE84, 0x0200DA70},   // Platinum (French, Spanish, Italian)
    {0x0201B60C, 0x0200CA5C},   // Diamond / Pearl (USA)
    {0x0201B658, 0x0200CAA8},   // Diamond / Pearl (French, Spanish, German, Italian)
    {0x0201B730, 0x0200CB84},   // Diamond / Pearl (Korea)
};
// Japanese Diamond / Pearl's own compiler: InsertTask is 22 bytes and its core comes 0x88 bytes before it.
const TaskQueueGame TASK_QUEUE_GAMES_JA[] = {
    {0x0201C26C, 0x0200D178},   // Diamond (rev 0, 5), Pearl (rev 0, 5)
    {0x0201C290, 0x0200D178},   // Pearl (rev 1, 6)
};
const uint16_t INSERT_TASK_JA[11] = {0xB530, 0xB081, 0x1C04, 0x2501, 0x62A5, 0xF7FF, 0xFFB5, 0x2100, 0x62A1, 0xB001, 0xBD30};
const uint16_t INSERT_TASK_JA_OURS[11] = {0xB510, 0x4C03, 0x60A4, 0xF7FF, 0xFFB7, 0x2101, 0x60A1, 0xBD10, 0x0200, 0x0400, 0xBD30};
const uint16_t INSERT_TASK[10] = {0xB538, 0x1C04, 0x2501, 0x62A5, 0xF000, 0xF804, 0x2100, 0x62A1, 0xBD38, 0x0000};
const uint16_t INSERT_TASK_OURS[10] = {0xB510, 0x4C03, 0x60A4, 0xF000, 0xF805, 0x2101, 0x60A1, 0xBD10, 0x0200, 0x0400};
}

bool pk_nds_task_queue_tick(uint32_t (*read32)(uint32_t), void (*write16)(uint32_t, uint16_t))
{
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    auto holds = [&](uint32_t at, const uint16_t* code, int n) {
        for (int i = 0; i < n; i++) if (r16(at + i * 2) != code[i]) return false;
        return n > 10 || r16(at + 20) == 0xB5F8;   // SysTaskQueue_InsertTaskCore's push, which the bl reaches
    };
    // 1: ours is in, 0: this cart's, not yet, -1: another cart's code there.
    auto patch = [&](const TaskQueueGame& g, const uint16_t* theirs, const uint16_t* ours, int n) {
        const uint16_t first = r16(g.insert);
        if (first == ours[0] && holds(g.insert, ours, n)) return 1;
        if (first != theirs[0] || !holds(g.insert, theirs, n)) return -1;
        if (!pk_nds_settle::settled(g.insert, 20, read32)) return 0;
        // Not while one of the four queues (gSystem +0x18 .. +0x24) is inside the function: its flag would stay up.
        const uint32_t sys = read32(g.system);
        if (!inMainRam(sys)) return 0;
        for (uint32_t off = 0x18; off <= 0x24; off += 4) {
            const uint32_t queue = read32(sys + off);
            if (inMainRam(queue) && read32(queue + 0x28)) return 0;
        }
        for (int i = 0; i < n; i++) write16(g.insert + i * 2, ours[i]);
        return 1;
    };
    for (const TaskQueueGame& g : TASK_QUEUE_GAMES)
        if (const int in = patch(g, INSERT_TASK, INSERT_TASK_OURS, 10); in >= 0) return in == 1;
    for (const TaskQueueGame& g : TASK_QUEUE_GAMES_JA)
        if (const int in = patch(g, INSERT_TASK_JA, INSERT_TASK_JA_OURS, 11); in >= 0) return in == 1;
    return false;
}

void pk_nds_helpers_tick(const PkNdsFieldGame* g, PkNdsHelpers* h, uint32_t (*read32)(uint32_t),
                         void (*write32)(uint32_t, uint32_t), void (*write16)(uint32_t, uint16_t))
{
    if (!g || !h) return;
    h->expPatched = pk_nds_exp_share_tick(g, h->expShare, h->expMask, h->expPatched, read32, write32, write16);
    h->levelCapIn = pk_nds_level_cap_tick(g, h->levelCap, h->levelCapIn, read32, write16);
    pk_nds_always_catch_tick(g, h->alwaysCatch, read32, write16);
    pk_nds_low_hp_quiet_tick(g, h->lowHpQuiet, read32, write16);
    pk_nds_easy_fishing_tick(g, h->easyFishing, read32, write16);
    pk_nds_field_poison_quiet_tick(g, h->fieldPoisonQuiet, read32, write16);
    if (g->gen != 5) pk_nds_task_queue_tick(read32, write16);
}

/** The battle's app is past its battle and on to evolution: its state (OverlayManager +0x14) is 13 or 14 - Platinum's
 * BATTLE_STATE_CHECK_EVOLUTION / WAIT_FOR_EVOLUTION, HeartGold's BSTATE_EVOLUTION_INIT / MAIN (the same numbers). The
 * evolution scene runs in the battle's app after its BattleSystem is freed: read as a battle, EXPAND carried the battle's
 * background out beside it (a player's Platinum report, 1.7.0 beta 1) and the battle reads went through the freed data. */
static bool battleEvolving(uint32_t (*read32)(uint32_t), uint32_t child)
{
    uint32_t st = read32(child + 0x14);
    return st == 13 || st == 14;
}

uint32_t pk_nds_battle_context(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    if (!g || g->gen != 0 || g->battleManagerPtr || !g->offBattleContext) return 0;
    uint32_t fs = read32(g->fieldSystemPtr);
    uint32_t pm = inMainRam(fs) ? read32(fs + g->offProcessManager) : 0;
    uint32_t child = inMainRam(pm) ? read32(pm + 4) : 0;
    if (!inMainRam(child) || read32(child) != read32(g->battleTemplate) || battleEvolving(read32, child)) return 0;
    uint32_t bs = read32(child + 0x1C);   // the battle's OverlayManager: its data is the BattleSystem
    uint32_t ctx = inMainRam(bs) ? read32(bs + g->offBattleContext) : 0;
    return inMainRam(ctx) ? ctx : 0;
}

int pk_nds_battle_command(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    if (g && g->gen == 5) return gen5BattleCommand(g, read32);
    // Black 2's engine in a Gen 4 game: its choice as the Gen 4 command the callers know, anything else as none of theirs.
    if (g && g->battle5Template && gen5BattleProc(g, read32))
        return gen5BattleCommand(g, read32) == GEN5_ACMD_SELECTING ? PK_NDS_BATTLE_SELECTING : 0;
    if (g && g->battleManagerPtr) {
        uint32_t fs = read32(g->fieldSystemPtr);
        uint32_t pm = inMainRam(fs) ? read32(fs + g->offProcessManager) : 0;
        uint32_t child = inMainRam(pm) ? read32(pm + 4) : 0;
        if (!inMainRam(child) || read32(child) != read32(g->battleTemplate)) return -1;
        return managedBattleInput(g, read32) ? PK_NDS_BATTLE_SELECTING : 0;
    }
    if (!g || !g->offBattleContext) return -1;
    uint32_t fs = read32(g->fieldSystemPtr);
    if (!inMainRam(fs)) return -1;
    uint32_t pm = read32(fs + g->offProcessManager);
    if (!inMainRam(pm)) return -1;
    uint32_t child = read32(pm + 4);
    if (!inMainRam(child) || read32(child) != read32(g->battleTemplate) || battleEvolving(read32, child)) return -1;
    // The battle's OverlayManager: its data (+0x1C) is the BattleSystem.
    uint32_t bs = read32(child + 0x1C);
    if (!inMainRam(bs)) return -1;
    uint32_t ctx = read32(bs + g->offBattleContext);
    if (!inMainRam(ctx)) return -1;
    uint32_t c = read32(ctx + g->offCommand);
    return c < 64 ? (int) c : -1;
}

// Pokemon Conquest's screens: 2 the title and its menus, 3 the map of Ransei and its kingdoms, 4 a battle, 5 / 6 a story's
// scenes. Never the field (PK_NDS_FIELD_STAGE); but for the map, text over a picture, which EXPAND's ZOOM pulls in for.
static int conquestState(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    uint32_t s = read32(g->session);
    int scene = inMainRam(s) ? (int) (read32(s) >> 8 & 15) : 0;
    if (!pk_nds_plays_lower(g)) return PK_NDS_FIELD_KNOWN;
    return PK_NDS_FIELD_KNOWN | (scene == 4 ? PK_NDS_FIELD_BATTLE : scene == 3 ? PK_NDS_FIELD_STAGE : PK_NDS_FIELD_STAGE | PK_NDS_FIELD_TEXT);
}

int pk_nds_field_state(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                       int wildOff)
{
    if (!g) return 0;
    if (g->gen == 5) return gen5FieldState(g, read32, write32, wildOff);
    if (g->gen == PK_NDS_GEN_CONQUEST) return conquestState(g, read32);
    int bits = PK_NDS_FIELD_KNOWN;
    uint32_t fs = read32(g->fieldSystemPtr);
    if (!inMainRam(fs)) return bits;   // title screen, the intro: no overworld at all
    uint32_t pm = read32(fs + g->offProcessManager);
    if (!inMainRam(pm)) return bits;
    uint32_t parent = read32(pm), child = read32(pm + 4), pause = read32(pm + 8);
    uint32_t task = read32(fs + g->offTask);
    int running = read32(fs + g->offRunningFieldMap) != 0;
    const PkNdsTouchRules* touch = touchRules(g);
    if (inMainRam(child)) {
        // The battle's child process starts from gBattleApplicationTemplate (its template is copied in whole).
        battle5Running = g->battle5Template && read32(child) == read32(g->battle5Template);
        int battle = battle5Running || (read32(child) == read32(g->battleTemplate) && !battleEvolving(read32, child));
        // WILD PIN: the battle's setup (the child's param, ShinyOdds.DsRoller's read) says wild or a trainer's
        // (BATTLE_TYPE_TRAINER, bit 0): a wild one ends the pin, its foe made by then.
        if (battle && pinApplied && write32 && pinReq.first < 0) {
            const uint32_t setup = read32(child + 0x18);
            pinBattle(read32, write32, inMainRam(setup) ? (int) (read32(setup) & 1) : -1);
        }
        bits |= battle ? PK_NDS_FIELD_BATTLE : PK_NDS_FIELD_MENU;
        // (A top-screen page wants no touch screen: the game alone, not side by side.)
        if (battle5Running) {
            uint32_t proc = battle5Proc(g, read32, child);
            if (proc) bits |= gen5BattleTouch(g, gen5Touch(g), read32, proc);
        } else if (touch) bits |= battle ? battleTouch(g, touch, read32, child)
                         : topOnlyPage(touch, read32, child) ? PK_NDS_FIELD_TOP_ONLY
                         : PK_NDS_FIELD_TOUCH | (touchOnlyPage(touch, read32, child) ? PK_NDS_FIELD_TOUCH_ONLY : 0);
        return bits | PK_NDS_FIELD_LOCKED;
    }
    if (inMainRam(parent) && running) bits |= PK_NDS_FIELD_SCREEN;
    // The field's own input runs only with no task and no pause (field_system.c's HandleFieldInput): a script, a text
    // box, a warp, the X menu all hold a task.
    if (task || pause || !running) {
        bits |= PK_NDS_FIELD_LOCKED;
        if (task && running) bits |= PK_NDS_FIELD_TEXT;
    }
    // Apart from TOUCH, which only the menu's own task sets: what the menu calls is still the menu's.
    if (touch && touch->startMenuTask && underStartMenu(touch, read32, task)) bits |= PK_NDS_FIELD_OVERWORLD_TOUCH;
    // The X menu (HeartGold / SoulSilver: on the touch screen): its field task.
    if (touch && touch->startMenuTask && inMainRam(task) && read32(task + 4) == touch->startMenuTask) bits |= PK_NDS_FIELD_TOUCH;
    // A script's screen on the touch screen (the PC's menu, a move tutor's, a field move's YES / NO, a Poke Mart's list,
    // the bank's number pad): it floats in like the X menu (players' reports: PC anywhere's DEPOSIT / WITHDRAW, and Cut's
    // "cut it?", never came up on one screen).
    else if (touch && task && running && fieldScriptMenu(touch, read32, fs)) bits |= PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_OVERWORLD_TOUCH;
    if (touch && running && fieldDowsing(touch, read32, fs)) bits |= PK_NDS_FIELD_TOUCH_BESIDE;
    // WILD ENCOUNTERS: the current map's rates, held at 0 while it's off.
    uint32_t data = read32(fs + g->offMapHeaderData);
    uint32_t loc = read32(fs + g->offLocation);
    uint32_t map = inMainRam(loc) ? read32(loc) : 0xFFFFFFFFu;
    if (write32 && inMainRam(data) && inMainRam(loc)) {
        if (holding && (data != heldData || map != heldMap)) holding = 0;   // a new map: its own rates were loaded
        if (wildOff) {
            uint32_t grass = rateRead(g, read32, data + g->offGrassRate), surf = rateRead(g, read32, data + g->offSurfRate);
            if (!holding) {
                heldData = data;
                heldMap = map;
                heldGrass = grass;
                heldSurf = surf;
                holding = 1;
            } else {
                // Rates back while held are the game's: it loaded the map's table again (the map's id can change a frame
                // before its table does, and the hold then began on the last map's zeros). They're what goes back, else
                // WILD ENCOUNTERS ON put zeros back and the map stayed without wild Pokémon (players' reports, Origin
                // HeartGold and Boundless Black 2).
                if (grass || surf) heldGrass = grass, heldSurf = surf;
            }
            checked = 0;
            if (grass) rateWrite(g, read32, write32, data + g->offGrassRate, 0);
            if (surf) rateWrite(g, read32, write32, data + g->offSurfRate, 0);
        } else {
            if (holding) releaseWild(g, read32, write32, data, map);
            // Once a map, back on: rates still at 0 where the cart has some are a hold this process doesn't remember (a
            // resume state taken while OFF, which the app restarted from): the cart's own go back. Its rates came from the
            // ROM, and nothing in the game zeroes them.
            if (!checked || data != checkedData || map != checkedMap) {
                auto it = cartRates.find(map);
                if (it != cartRates.end()) {
                    if (it->second.first && rateRead(g, read32, data + g->offGrassRate) == 0)
                        rateWrite(g, read32, write32, data + g->offGrassRate, it->second.first);
                    if (it->second.second && rateRead(g, read32, data + g->offSurfRate) == 0)
                        rateWrite(g, read32, write32, data + g->offSurfRate, it->second.second);
                }
                checked = 1;
                checkedData = data;
                checkedMap = map;
            }
        }
        // WILD PIN (Gen 4): the pinned species over the map's slots that way (pk_nds_field_set_wild_pin_writes).
        pinField4(read32, write32, data + g->offGrassRate, map);
        // OTHER VERSION off: the other's species out of the loaded table (a pin's slots are its own until it goes).
        if (otherBackDue && g->rateBytes && !pinApplied) {
            ownVersionBack(read32, write32, data + g->offGrassRate, map);
            otherBackDue = 0;
        }
        if (holding) bits |= PK_NDS_FIELD_WILD_HELD;
        // OTHER VERSION: the loaded table (HeartGold / SoulSilver's EncounterData, its walking rate first).
        else if (g->rateBytes && !pinApplied) rollOtherVersion(read32, write32, data + g->offGrassRate, map);
    }
    uint32_t avatar = read32(fs + g->offPlayerAvatar);
    if (inMainRam(avatar)) {
        uint32_t state = read32(avatar + g->offAvatarState);
        bits |= PK_NDS_FIELD_AVATAR;
        if (state == AVATAR_CYCLING) bits |= PK_NDS_FIELD_BIKE;
        if (state == AVATAR_SURFING) bits |= PK_NDS_FIELD_SURF;
    }
    return bits;
}

// A menu screen opened from the X menu ends: the X menu comes back for buttons, but closes itself when the screen was
// left by touch (start_menu.c's Task_StartMenu_WaitApp: FieldSystem.menuInputState TOUCH -> START_MENU_STATE_10).
// DS LAYOUT's floating X menu should come back either way, so the screen's closing fade sets it to buttons. (HeartGold /
// SoulSilver; headless: the trainer card's Cancel, then this during its fade - the menu stays, its cursor shown.)
void pk_nds_field_keep_start_menu(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t))
{
    const PkNdsTouchRules* t = touchRules(g);
    if (!t || !t->offMenuInputState || !write32) return;
    uint32_t fs = read32(g->fieldSystemPtr);
    if (!inMainRam(fs)) return;
    uint32_t task = read32(fs + g->offTask);
    if (!inMainRam(task) || read32(task + 4) != t->startMenuTask) return;
    if (read32(fs + t->offMenuInputState) != 0) write32(fs + t->offMenuInputState, 0);
}

// EXPAND's margins in HeartGold / SoulSilver and Platinum. The field keeps the 4 map chunks round the player loaded and draws every
// one's props (lamps, signs, buildings: map_prop_manager.c's ov01_021F3A3C) from the *current* area's models
// (AreaDataManager, loaded per map header's areaDataBank). A chunk of another area - Saffron seen from Route 8, the gate
// between them - had each prop whose model this area didn't load turned into model 0 (MapPropManager_LoadFromNARC), a
// red and purple box. The screen never reaches those (the gate house itself, a model both areas load, is drawn right),
// but EXPAND's wider box test lets the game draw them (a player's report). So for the frame, the model-0 props of a chunk
// in another area are marked culled, as the game marks a prop it hides (MapProp.culled), and put back after it.
// FieldSystem: location 0x20, mapLoadManager 0x2C, mapMatrix 0x30 (field_system.h). MapLoadManager: the 4 loaded maps'
// pointers at 0x90, each with its matrix cell at 0x860 (-1 = none) and its MapPropManager at 0x868
// (MapLoadManager_RenderLoadedMaps, ov01_021F630C); MapPropManager: 32 MapProps of 0x38 bytes, buildModel at 0, active
// at 4, culled at 8. MapMatrix: matrix_id u8 at 2, the cells' map headers (u16) at 6. sMapHeaders: 24-byte MapHeaders,
// areaDataBank at +1, matrixId at +4 - found once by its first three entries (EVERYWHERE and NOTHING: area 0, move models
// 15, one matrix; UNION: area 26; German HeartGold's at 0x020F6B94) and checked against the current map's matrix every
// frame. Platinum is the same with its own offsets (PLATINUM_PROPS; MapPropManager_Load sets modelID 0, MapProp.hidden
// skips one in MapPropManager_Render). (The ground's materials whose textures this area lacks are pk_nds_wide.cpp's
// unboundTexture.)
namespace {
constexpr int MAX_HIDDEN = 4 * 32;
struct ForeignProps {
    const PkNdsFieldGame* game = nullptr;
    uint32_t headers = 0;         // sMapHeaders, 0 = not found
    bool searched = false;
    uint32_t hidden[MAX_HIDDEN];  // the culled words set this frame
    int numHidden = 0;
};
ForeignProps foreign;

// One game's structures for it (see above; Platinum's from pret/pokeplatinum: field_system.h, land_data.c, map_prop.h,
// map_header.h).
struct PropLayout {
    int offLoadManager, offMatrix;   // FieldSystem's MapLoadManager (Platinum: LandDataManager) and MapMatrix
    int offLoadedMaps;               // ... its 4 LoadedMap pointers
    int propStride;                  // MapProp: model id at 0, loaded / active at 4, hidden / culled at 8
    int headerArea, headerMatrix;    // MapHeader: the area data's byte, the matrix id's (a u8 / the low byte of a u16)
};
// HeartGold / SoulSilver
constexpr PropLayout HGSS_PROPS = {0x2C, 0x30, 0x90, 0x38, 1, 4};
// Platinum: FieldSystem.landDataMan 0x28, .mapMatrix 0x2C; LandDataManager.loadedMaps 0x88 (after loadedMapBufs, two
// MapLazyLoaderManagers of 0x2C, the pending loads' 0x1C and the 4 cancel flags); MapProp 0x8C (an NNSG3dRenderObj, the
// model, position / rotation / scale after the 4 words); MapHeader.areaDataArchiveID at 0, mapMatrixID at 2.
constexpr PropLayout PLATINUM_PROPS = {0x28, 0x2C, 0x88, 0x8C, 0, 2};

uint32_t findMapHeaders(uint32_t (*read32)(uint32_t), bool platinum)
{
    auto byte = [&](uint32_t a) { return (read32(a & ~3u) >> ((a & 3) * 8)) & 0xFF; };
    auto half = [&](uint32_t a) { return (read32(a & ~3u) >> ((a & 2) * 8)) & 0xFFFF; };
    for (uint32_t a = 0x02000000u; a < 0x02180000u; a += 4) {
        uint32_t w0 = read32(a);
        if (platinum) {
            // EVERYWHERE, NOTHING (area 0), UNDERGROUND (2), JUBILIFE_CITY (6, the main matrix), its MART (22)
            if ((w0 & 0xFFFF00FF) != 0 || byte(a + 24) != 0 || byte(a + 48) != 2 || byte(a + 72) != 6 ||
                half(a + 74) != 0 || byte(a + 96) != 22 || half(a + 98) == 0)
                continue;
            return a;
        }
        // entry 0: area 0, move model bank 15 (the u16 after it, low 4 bits)
        if (((w0 >> 8) & 0xFF) != 0 || ((w0 >> 16) & 0xF) != 15) continue;
        if (byte(a + 25) != 0 || (half(a + 26) & 0xF) != 15 || half(a + 28) != half(a + 4)) continue;
        if (byte(a + 49) != 26) continue;
        return a;
    }
    return 0;
}
} // namespace

void pk_nds_field_foreign_props(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                                int hide)
{
    if (!hide) {
        // Put back only what is still that prop (model 0, in use, hidden by us): a frame that freed the chunk and gave its
        // block to something else must not get a word zeroed.
        for (int i = 0; i < foreign.numHidden; i++) {
            uint32_t p = foreign.hidden[i];
            if (read32(p) == 0 && read32(p + 4) && read32(p + 8) == 1) write32(p + 8, 0);
        }
        foreign.numHidden = 0;
        return;
    }
    // Gen 4's field: HeartGold / SoulSilver, Platinum (Diamond / Pearl's map headers and load manager aren't mapped)
    if (!g || !write32 || g->gen != 0 || diamondPearl(g)) return;
    const bool platinum = !g->rateBytes;
    const PropLayout& L = platinum ? PLATINUM_PROPS : HGSS_PROPS;
    if (foreign.game != g) {
        foreign = ForeignProps();
        foreign.game = g;
    }
    uint32_t fs = read32(g->fieldSystemPtr);
    if (!inMainRam(fs)) return;
    uint32_t loc = read32(fs + g->offLocation), mlm = read32(fs + L.offLoadManager), mm = read32(fs + L.offMatrix);
    if (!inMainRam(loc) || !inMainRam(mlm) || !inMainRam(mm)) return;
    if (!foreign.searched) {
        foreign.searched = true;
        foreign.headers = findMapHeaders(read32, platinum);
    }
    if (!foreign.headers) return;
    auto byte = [&](uint32_t a) { return (read32(a & ~3u) >> ((a & 3) * 8)) & 0xFF; };
    uint32_t mapId = read32(loc);
    if (mapId > 2000) return;
    uint32_t here = foreign.headers + mapId * 24;
    if (byte(here + L.headerMatrix) != ((read32(mm) >> 16) & 0xFF)) return;  // not this map's matrix
    uint32_t area = byte(here + L.headerArea);
    uint32_t cells = (read32(mm) & 0xFF) * ((read32(mm) >> 8) & 0xFF);
    for (int i = 0; i < 4; i++) {
        uint32_t lm = read32(mlm + L.offLoadedMaps + i * 4);
        if (!inMainRam(lm)) continue;
        uint32_t cell = read32(lm + 0x860), pm = read32(lm + 0x868);
        if (cell >= cells || !inMainRam(pm)) continue;
        uint32_t h = mm + 6 + cell * 2;
        uint32_t header = (read32(h & ~3u) >> ((h & 2) * 8)) & 0xFFFF;
        if (header == 0 || header > 2000) continue;  // no map there (MAP_EVERYWHERE)
        if (byte(foreign.headers + header * 24 + L.headerArea) == area) continue;
        for (int j = 0; j < 32 && foreign.numHidden < MAX_HIDDEN; j++) {
            uint32_t p = pm + j * L.propStride;
            if (read32(p) == 0 && read32(p + 4) && read32(p + 8) == 0) {
                write32(p + 8, 1);
                foreign.hidden[foreign.numHidden++] = p;
            }
        }
    }
}
