// See pk_nds_field.h. Addresses from pret/pokeplatinum's .xMAP (it builds the retail ROM byte for byte), struct
// offsets from its headers, both checked on headless captures (nds_dump's fieldinfo: the field, a text box, the X
// menu, the party screen, a battle). RAM only, through the callbacks, so the Linux host builds it beside DSperate
// (linux/dsperate/); the one read of melonDS itself, pk_nds_bg3_tiles, is in pk_nds_field_gpu.cpp.

#include "pk_nds_field.h"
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
static uint32_t heldData, heldMap, heldGrass, heldSurf;
static int holding;

// The cart's rates by map header id (pk_nds_field_set_rates), and the map ON last checked against them.
static std::unordered_map<uint32_t, std::pair<uint32_t, uint32_t>> cartRates;
static uint32_t checkedData, checkedMap;
static int checked;

// OTHER VERSION (pk_nds_field_set_other_version): by map header id, the loaded EncounterData's slots that differ between
// the two versions, (offset, this game's species, the other's); the frames until the next roll.
struct OtherSlot { uint32_t offset; uint16_t own, other; };
static std::unordered_map<uint32_t, std::vector<OtherSlot>> otherSlots;
static int otherRollIn;
static uint32_t otherRng = 0x9E3779B9u;

void pk_nds_field_set_other_version(const int32_t* quads, int n)
{
    otherSlots.clear();
    for (int i = 0; i < n; i++)
        otherSlots[(uint32_t) quads[4 * i]].push_back({ (uint32_t) quads[4 * i + 1], (uint16_t) quads[4 * i + 2], (uint16_t) quads[4 * i + 3] });
    otherRollIn = 0;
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
    if (otherSlots.empty() || --otherRollIn > 0) return;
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
// runs on Black 2's table. Told by the header's title, ARM9 offset and size (v1.0 / v1.0.8 0x900A4, v1.0.9 0x902A4, the
// Definitive Edition 0x93D90 - its field overlays edited in place, StartMenuEvent, ScriptEvent, FldSkill_* and
// FieldEventCheck at Black 2's addresses - the Overworld Encounters add-on 0x91564 (v1.0.9's code but three calls in
// overlay 36), v1.0.10 0x910A4 or a game kit's build: pk_nds_field_set_kit_arm9): another size gets no table. v1.1.0
// stored its ARM9 at 0x1D176000, 0x920A4 bytes, the Definitive Edition over it 0x96790 there (its overlays changed, none at
// an address the tables here or pk_nds_call use); a kit's size is taken at either offset (KitBoundless's arm9Offset).
static uint32_t kitArm9Size;

void pk_nds_field_set_kit_arm9(uint32_t size)
{
    kitArm9Size = size >= 0x80000u && size <= 0x200000u ? size : 0;
}

int pk_nds_boundless_black2(const uint8_t* rom, uint32_t romLen)
{
    if (!rom || romLen < 0x30 || memcmp(rom + 0xC, "IMWE", 4) != 0 || rom[0x1E] != 0) return 0;
    if (memcmp(rom, "POKEMON B2", 10) != 0) return 0;
    const uint8_t* o = rom + 0x20;
    const uint8_t* z = rom + 0x2C;
    uint32_t size = (uint32_t) (z[0] | z[1] << 8 | z[2] << 16 | (uint32_t) z[3] << 24);
    uint32_t offset = (uint32_t) (o[0] | o[1] << 8 | o[2] << 16 | (uint32_t) o[3] << 24);
    if (offset == 0x1D176000u) return size == 0x920A4u || size == 0x96790u || (kitArm9Size != 0 && size == kitArm9Size);
    return offset == 0x1D0DA000u &&
        (size == 0x900A4u || size == 0x902A4u || size == 0x93D90u || size == 0x91564u || size == 0x910A4u || (kitArm9Size != 0 && size == kitArm9Size));
}

const PkNdsFieldGame* pk_nds_field_game_rom(const uint8_t* rom, uint32_t romLen)
{
    if (pk_nds_origin_heartgold(rom, romLen)) return &ORIGIN_HEARTGOLD;
    if (pk_nds_boundless_black2(rom, romLen)) return &BLACK2_US;
    if (!rom || romLen < 0x20) return 0;
    return pk_nds_field_game((const char*) rom + 0xC, rom[0x1E]);
}

static const PkNdsFieldGame* portGame(const char code[4], int revision);

const PkNdsFieldGame* pk_nds_field_game(const char code[4], int revision)
{
    if (memcmp(code, "CPUE", 4) == 0 && revision == 1) return &PLATINUM_US_REV1;
    if (memcmp(code, "CPUF", 4) == 0 && revision == 0) return &PLATINUM_FR;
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
static int fieldScriptMenu(const PkNdsTouchRules* t, uint32_t (*read32)(uint32_t), uint32_t fs)
{
    if (!t->offFieldTouch) return 0;
    uint32_t task = read32(fs + t->offFieldTouch);
    uint32_t data = inMainRam(task) ? read32(task + 0x10) : 0;
    if (!inMainRam(data)) return 0;
    const uint32_t head = read32(data), mode = head & 0xFF, phase = (head >> 8) & 0xFF;
    if (mode == 2 || mode == 5) return phase == 1;
    if (mode != 3) return 0;
    uint32_t sub = read32(data + 4);
    uint32_t subData = inMainRam(sub) ? read32(sub + 0x10) : 0;
    if (!inMainRam(subData)) return 0;
    uint32_t state = read32(subData);
    return (state >= 3 && state <= 5) || (state >= 7 && state <= 9);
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
// once; callSet 100 + n / 200 + n is the n-th port of each kind (pk_nds_call.cpp builds its functions from the same rows).
struct PortTables {
    std::vector<PkNdsFieldGame> games4, games4p, games5;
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
    return g;
}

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
        p.games5.reserve(PK_NDS_PORTS5_COUNT);
        for (int i = 0; i < PK_NDS_PORTS4_COUNT; i++) p.games4.push_back(game4(PK_NDS_PORTS4[i], 100 + i));
        for (int i = 0; i < PK_NDS_PORTS4P_COUNT; i++) p.games4p.push_back(game4p(PK_NDS_PORTS4P[i], 300 + i));
        for (int i = 0; i < PK_NDS_PORTS5_COUNT; i++) p.games5.push_back(game5(PK_NDS_PORTS5[i], 200 + i));
        // After both reserves, so these pointers stay put.
        PkNdsTouchRules r;
        PkNdsGen5Touch r5;
        for (int i = 0; i < PK_NDS_PORTS4_COUNT; i++)
            if (touch4(PK_NDS_PORTS4[i], &p.games4[i], &r)) p.touch4.push_back(r);
        for (int i = 0; i < PK_NDS_PORTS4P_COUNT; i++)
            if (touch4p(PK_NDS_PORTS4P[i], &p.games4p[i], &r)) p.touch4.push_back(r);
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
    for (int i = 0; i < PK_NDS_PORTS5_COUNT; i++)
        if (memcmp(code, PK_NDS_PORTS5[i].code, 4) == 0 && revision == PK_NDS_PORTS5[i].revision) return &p.games5[i];
    if (kit.base && memcmp(code, kitCode(), 4) == 0 && revision == kitRevision()) return &kit.game;
    return 0;
}

static const int GEN5_OFF_VIEW = 0x54;
static const int GEN5_OFF_SLIDE = 0x08, GEN5_OFF_PANEL = 0x58, GEN5_OFF_WAITING = 0x60;
static const int GEN5_ACMD_PARTY = 5;
// "Will you switch your Pokémon?" after a foe faints (SHIFT style): the prompt (panel 4), then on SWITCH POKéMON the party,
// both under this one command with the panel at 0 for the party and nothing in btlv_scd's opened screen; KEEP BATTLING
// leaves the command ~12 frames on (headless, Black 2 on the player's state at that prompt, 2026-11-09).
static const int GEN5_ACMD_SWITCH_ASK = 4;
static int gen5SwitchAsked;   // the prompt was up during this GEN5_ACMD_SWITCH_ASK
// Field reads since the battle's overlay went (-1: the field has been back since). GEN5_BATTLE_CLOSING of them are its
// closing overlays'.
static int gen5SinceBattle = -1;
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

static const PkNdsGen5Touch* gen5Touch(const PkNdsFieldGame* g)
{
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
        if (!managedBattleInput(g, read32)) return 0;
        uint32_t panels = read32(read32(g->battleManagerPtr) + g->offBattlePanels);
        uint32_t fn = inMainRam(panels) ? read32(panels + g->offPanelFn) : 0;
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

int pk_nds_battle_margins(const PkNdsFieldGame* g) { return g && g->gen != 5; }

int pk_nds_battle_3d(const PkNdsFieldGame* g) { return g && g->gen == 5; }

int pk_nds_battle_selecting(const PkNdsFieldGame* g) { return g && g->battleSelecting ? g->battleSelecting : PK_NDS_BATTLE_SELECTING; }

// The naming screen's engine A DISPCNT (BG0-2, OBJ, window 0, no 3D): the same in HeartGold and Platinum, in a battle and in
// the new game's intro (headless).
static const uint32_t NAMING_SCREEN_DISPCNT = 0x00013710;

int pk_nds_field_screen_touch(const PkNdsFieldGame* g, int bits, uint32_t dispCntA)
{
    if (!g || g->gen == 5 || !touchRules(g)) return 0;
    return bits == PK_NDS_FIELD_KNOWN && dispCntA == NAMING_SCREEN_DISPCNT ? PK_NDS_FIELD_TOUCH : 0;
}

int pk_nds_field_screen_bits(int bits, bool darkTop, bool darkBottom)
{
    if (darkTop && !darkBottom && !(bits & (PK_NDS_FIELD_SCREEN | PK_NDS_FIELD_BATTLE))) bits |= PK_NDS_FIELD_TOUCH;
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

static int gen5BattleCommand(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t))
{
    uint32_t gs = read32(g->fieldSystemPtr);
    if (!inMainRam(gs)) return -1;
    uint32_t proc = gen5Proc(g, read32, gs);
    if (!proc || (int) read32(proc + g->offProcOverlay) != g->battleOverlay) return -1;
    uint32_t main = read32(proc + g->offProcWork);
    uint32_t client = inMainRam(main) ? read32(main + g->offClient) : 0;
    uint32_t adapter = inMainRam(client) ? read32(client + g->offAdapter) : 0;
    if (!inMainRam(adapter)) return -1;
    uint32_t a = adapter + g->offAdapterCommand;
    return (int) ((read32(a & ~3u) >> ((a & 3) * 8)) & 0xFF);
}

int pk_nds_gen5_battle_panel(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), int out[3])
{
    const PkNdsGen5Touch* t = g && g->gen == 5 ? gen5Touch(g) : nullptr;
    uint32_t gs = t ? read32(g->fieldSystemPtr) : 0;
    uint32_t proc = inMainRam(gs) ? gen5Proc(g, read32, gs) : 0;
    if (!proc || (int) read32(proc + g->offProcOverlay) != g->battleOverlay) return 0;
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
    if (command == g->battleSelecting) {
        if (panel == 1 || panel == 2) return waiting ? PK_NDS_FIELD_TOUCH_BATTLE_MENU : 0;
        if (sub == 2 || sub == 3) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
        // Which foe to hit (panel 3, GitHub #833: Black headless in a double battle, both Pokémon's turns): no BATTLE
        // BUTTONS of ours for it, so the touch screen floats in; it read as nothing and only L2 brought it up.
        return panel >= 3 ? PK_NDS_FIELD_TOUCH : 0;
    }
    if (command == GEN5_ACMD_PARTY) return PK_NDS_FIELD_TOUCH | PK_NDS_FIELD_TOUCH_FADES;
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

void pk_nds_field_reset_wild(void)
{
    holding = holding5 = checked = 0;
    checkedData = checkedMap = 0;
    heldData = heldMap = heldTable = heldZone5 = 0;
    gen5SwitchAsked = gen5ForgetAsked = 0;
    gen5SinceBattle = -1;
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
    if (!proc) return bits;
    int overlay = (int) read32(proc + g->offProcOverlay);
    uint32_t fieldMap = read32(gs + g->offFieldMap);
    uint32_t event = read32(gs + g->offEvent);
    if (overlay == g->battleOverlay) {
        gen5SinceBattle = 0;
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
    uint32_t w0 = read32(table), w1 = read32(table + 4);
    if (holding5 && (table != heldTable || zone != heldZone5)) holding5 = 0;   // a new zone loaded its own table
    if (wildOff) {
        if (!holding5) {
            heldTable = table;
            heldZone5 = zone;
            heldRates[0] = w0;
            heldRates[1] = w1 & 0x00FFFFFFu;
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
namespace {
struct ExpSite { uint32_t addr; uint16_t orig, patched; };
struct ExpGame { int callSet; ExpSite sites[3]; int n; };
constexpr uint16_t THUMB_NOP = 0x46C0;   // mov r8, r8
const ExpGame EXP_GAMES[] = {
    {1, {{0x02241D34 + 0x102, 0x9901, 0x2101}, {0x02241D34 + 0x104, 0x1C20, 0x1C00}, {0x02241D34 + 0x142, 0x9901, 0x2101}}, 3},
    {2, {{0x0223E6A0 + 0x102, 0x9901, 0x2101}, {0x0223E6A0 + 0x104, 0x1C20, 0x1C00}, {0x0223E6A0 + 0x142, 0x9901, 0x2101}}, 3},
    {3, {{0x021CB368, 0x1A09, THUMB_NOP}, {0x021CB3EE, 0x1C31, 0x2101}}, 2},   // Black (overlay 93)
    {4, {{0x021CB388, 0x1A09, THUMB_NOP}, {0x021CB40E, 0x1C31, 0x2101}}, 2},   // White
    {5, {{0x021AEEB0, 0x1A09, THUMB_NOP}, {0x021AEF36, 0x1C31, 0x2101}}, 2},   // Black 2 (overlay 167)
    {6, {{0x021AEEF0, 0x1A09, THUMB_NOP}, {0x021AEF76, 0x1C31, 0x2101}}, 2},   // White 2
};

// The other Gen 4 carts (2026-11-24): BtlCmd_CalcExpGain is the US carts' code byte for byte in each one's battle overlay
// (Platinum's 16, HeartGold / SoulSilver's 12; found by its code with the BLs and literal pools masked, one match each),
// at its own address, the three sites at the same offsets with the same bytes. By the game table's name: the German and
// French HeartGold / SoulSilver share a table (and an address); Spain's two don't.
struct ExpGen4Cart { const char* name; uint32_t calcExpGain; };
const ExpGen4Cart EXP_GEN4_CARTS[] = {
    {"Platinum (France)", 0x0224201C}, {"Platinum (Spain)", 0x0224203C},
    {"HeartGold / SoulSilver (Germany)", 0x0223E680}, {"HeartGold / SoulSilver (France)", 0x0223E6C0},
    {"HeartGold (Europe, rev 10)", 0x0223E6A0}, {"SoulSilver (Europe, rev 10)", 0x0223E6A0},
    {"HeartGold (Spain)", 0x0223E6C0}, {"SoulSilver (Spain)", 0x0223E6E0},
    {"HeartGold (Italy)", 0x0223E640}, {"SoulSilver (Italy)", 0x0223E640},
    {"HeartGold (Korea)", 0x0223F0A4}, {"SoulSilver (Korea)", 0x0223F0A4},
    {"HeartGold (Japan)", 0x0223DBE8}, {"SoulSilver (Japan)", 0x0223DBE8},
};

ExpGame gen4CartExp(const PkNdsFieldGame* g)
{
    ExpGame e = {};
    if (!g || !g->name || g->gen == 5) return e;
    for (const ExpGen4Cart& c : EXP_GEN4_CARTS) {
        if (strcmp(c.name, g->name) != 0) continue;
        e.callSet = g->callSet;
        e.sites[0] = {c.calcExpGain + 0x102, 0x9901, 0x2101};
        e.sites[1] = {c.calcExpGain + 0x104, 0x1C20, 0x1C00};
        e.sites[2] = {c.calcExpGain + 0x142, 0x9901, 0x2101};
        e.n = 3;
    }
    return e;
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
    const ExpGame* e = nullptr;
    const ExpGame cart = gen4CartExp(g);
    if (cart.n) e = &cart;
    else for (const ExpGame& x : EXP_GAMES) if (x.callSet == g->callSet) e = &x;
    if (!e) return false;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
    // FULL EXP's patch: all of the game's sites the game's (or ours) before anything changes.
    bool orig = true, ours = true;
    for (int k = 0; k < e->n; k++) {
        const uint16_t now = r16(e->sites[k].addr);
        orig &= now == e->sites[k].orig;
        ours &= now == e->sites[k].patched;
    }
    (void) patched;
    if (mode == 2 && orig) {
        for (int k = 0; k < e->n; k++) write16(e->sites[k].addr, e->sites[k].patched);
        ours = true;
    } else if (mode != 2 && ours) {
        for (int k = 0; k < e->n; k++) write16(e->sites[k].addr, e->sites[k].orig);
        ours = false;
    }
    // SPLIT / FULL: who fought, in a battle.
    if (mode != 0 && mask) {
        if (g->gen == 5) {
            gen5MarkFought(g, mask, read32, write32);
        } else if (const uint32_t ctx = pk_nds_battle_context(g, read32)) {
            for (uint32_t side = 0; side < 2; side++)
                if (read32(ctx + 0xA4 + side * 4) != mask) write32(ctx + 0xA4 + side * 4, mask);
        }
    }
    return mode == 2 && ours;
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
struct CapSite { uint32_t addr; uint16_t orig; uint16_t patched; bool imm; bool arm9; };   // imm: the cap into the low byte
struct CapGame { int callSet; CapSite sites[3]; int n; };
const CapGame CAP_GAMES[] = {
    {1, {{0x02249008, 0x2864, 0x2800, true, false}, {0x0224900A, 0xD100, 0xD300, false, false}, {0x02076B68, 0x2964, 0x2900, true, true}}, 3},
    {2, {{0x02245A2C, 0x2864, 0x2800, true, false}, {0x02245A2E, 0xD100, 0xD300, false, false}, {0x02070E08, 0x2964, 0x2900, true, true}}, 3},
    {3, {{0x021C5384, 0x2864, 0x2800, true, false}, {0x021D69C4, 0x2A64, 0x2A00, true, false}}, 2},   // Black (overlay 93)
    {4, {{0x021C53A4, 0x2864, 0x2800, true, false}, {0x021D69E4, 0x2A64, 0x2A00, true, false}}, 2},   // White
    {5, {{0x021A8E9C, 0x2864, 0x2800, true, false}, {0x021BC1C4, 0x2A64, 0x2A00, true, false}}, 2},   // Black 2 (overlay 167)
    {6, {{0x021A8EDC, 0x2864, 0x2800, true, false}, {0x021BC204, 0x2A64, 0x2A00, true, false}}, 2},   // White 2
};
uint16_t capValue(const CapSite& s, int cap) { return s.imm ? (uint16_t) (s.patched | (cap & 0xFF)) : s.patched; }
}

int pk_nds_level_cap_tick(const PkNdsFieldGame* g, int cap, int written, uint32_t (*read32)(uint32_t),
                          void (*write16)(uint32_t, uint16_t))
{
    if (!g) return 0;
    const CapGame* e = nullptr;
    for (const CapGame& x : CAP_GAMES) if (x.callSet == g->callSet) e = &x;
    if (!e) return 0;
    if (cap < 1 || cap > 99) cap = 0;
    auto r16 = [&](uint32_t a) { return (uint16_t) (read32(a & ~3u) >> ((a & 2) * 8)); };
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
    if (cap && (orig || (ours && written != cap)) && (arm9Ok(0) || (written && arm9Ok(written)))) {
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
    if (!g || g->gen == 5 || g->battleManagerPtr || !g->offBattleContext) return 0;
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

int pk_nds_field_state(const PkNdsFieldGame* g, uint32_t (*read32)(uint32_t), void (*write32)(uint32_t, uint32_t),
                       int wildOff)
{
    if (!g) return 0;
    if (g->gen == 5) return gen5FieldState(g, read32, write32, wildOff);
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
        int battle = read32(child) == read32(g->battleTemplate) && !battleEvolving(read32, child);
        bits |= battle ? PK_NDS_FIELD_BATTLE : PK_NDS_FIELD_MENU;
        // (A top-screen page wants no touch screen: the game alone, not side by side.)
        if (touch) bits |= battle ? battleTouch(g, touch, read32, child)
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
    // The X menu (HeartGold / SoulSilver: on the touch screen): its field task.
    if (touch && touch->startMenuTask && inMainRam(task) && read32(task + 4) == touch->startMenuTask) bits |= PK_NDS_FIELD_TOUCH;
    // A script's screen on the touch screen (the PC's menu, a move tutor's, a field move's YES / NO, a Poke Mart's list,
    // the bank's number pad): it floats in like the X menu (players' reports: PC anywhere's DEPOSIT / WITHDRAW, and Cut's
    // "cut it?", never came up on one screen).
    else if (touch && task && running && fieldScriptMenu(touch, read32, fs)) bits |= PK_NDS_FIELD_TOUCH;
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
        if (holding) bits |= PK_NDS_FIELD_WILD_HELD;
        // OTHER VERSION: the loaded table (HeartGold / SoulSilver's EncounterData, its walking rate first).
        else if (g->rateBytes) rollOtherVersion(read32, write32, data + g->offGrassRate, map);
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
    if (!g || !write32 || g->gen != 0) return;  // Gen 4's field: HeartGold / SoulSilver, Platinum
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
