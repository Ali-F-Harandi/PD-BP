// PokeDaisy — EXPAND on the Game Boy (pk_wide_gb.c): the overworld of Pokémon Yellow, Crystal and the hacks in GB_ROMS
// rebuilt past the 160 x 144 screen.
//
// pk_wide.c hands every call over to this file while a Game Boy game is configured (pk_wide_gb_configure). The GBA's
// rebuild reads a map of metatiles; Gen 1 and Gen 2 keep less, and all of it at hand:
//
// - the map's blocks inside a 3-block border (wOverworldMap / wOverworldMapBlocks), which holds the connected maps'
//   edges and, elsewhere, the map's background / border block;
// - the tileset's blockset in ROM: 4 x 4 tile ids a block;
// - the tiles in VRAM, and the Color palettes as mGBA's renderer has them. Gen 1 has no colour per tile: a tile id's
//   palette is learned from the BG map's attributes wherever that tile is on screen. Crystal's is the tileset's palette
//   map in ROM (a nibble per tile id: palette + VRAM bank), as the game builds its own attribute map;
// - past the border, the connected maps go on (their blocks from the ROM, through the map headers), and past those the
//   background block.
//
// Where the screen sits in that world isn't taken from RAM (it's a frame ahead of the picture, and mid-step the
// scroll and the block pointer move at different times): the visible BG map's tile ids are matched against the
// world around RAM's guess, and the fine scroll is SCX / SCY as drawn. The match is the check too: a frame that
// isn't the field (a menu screen, a battle, a transition's wipe) doesn't match, and the strips go to a bar in the
// screen's own background. Text boxes are font tiles (0x60 and up) and don't count either way, nor does a window
// over part of the screen (Crystal's map name sign).
//
// Objects: what OAM holds (the player, Pikachu, NPCs on screen - one stepping off the edge carries on into the
// strips), plus the NPCs the game doesn't show because they're off screen, drawn standing where they stand: Gen 1's
// from wSpriteStateData1 / 2 (image index $FF; Gen 1 freezes them there) unless the game hides them for good (a
// toggleable object switched off: an item taken, a Pokémon caught); Crystal's from its object structs (OFF_SCREEN)
// and, further out, from the map's objects not loaded into one (where they'll appear, unless masked: an event flag,
// the time of day).

#include "pk_wide.h"

#include <stdbool.h>
#include <math.h>
#include <string.h>

#include <mgba/core/core.h>
#include <mgba/internal/gb/gb.h>
#include <mgba/internal/gb/io.h>
#include <mgba/internal/gb/renderers/software.h>

#define GBW PK_WIDE_GB_W
#define GBH PK_WIDE_GB_H

/** A game's addresses (WRAM unless noted; D000-DFFF in WRAM bank 1). Gen 1's and Crystal's share where they mean the
 * same; the rest is one generation's (0 in the other's rows). */
#ifdef _WIN32
// windows.h (through mGBA's headers) defines these two as empty macros: see pk_wide.c's note.
#undef near
#undef far
#endif

#include "pk_wide_gb_profile.h"
#include "pk_wide_gb_polished_tables.h"   // pcWideConfig: Polished Crystal 3.2.3 (normal), by PC_WIDE_CRC
#include "pk_wide_gb_polished_lz.inc"       // pcLz

#define GB_LINEAR(bank, addr) ((uint32_t) (bank) * 0x4000u + ((addr) - 0x4000u))

// GB_LY_OVERRIDES, GB_TRANSITION, GB_TRAINER_CLASS: Crystal's wLYOverrides, wJumptableIndex and wOtherTrainerClass.
#define GB_CRYSTAL_TRANSITION 0x5D100, 0xCF63, 0xD22F
// Gold / Silver's: wLYOverrides sits in WRAM0, over wOverworldMapBlocks (pokegold unions them).
#define GB_GOLD_TRANSITION 0xC700, 0xCE63, 0xD118

// Ambrosia: its LoadMetatiles has pokecrystal's 128-block wrap fixed, so a block id uses all 8 bits.
#define GB_AMBROSIA_CRC 0x04E29C74u
#define GB_AMBROSIA_V3_2_0_CRC 0x2F6B6F15u   // v3.2.0: 3.2.1's WRAM and these ROM tables (its tag's .sym, the release byte for byte)
#define GB_AMBROSIA_V3_2_2_CRC 0xC2E055DCu   // v3.2.2: 3.2.1's WRAM and the same ROM tables at the same places
#define GB_AMBROSIA_V3_2_2_ALT1_CRC 0x6D7B6A4Cu   // v3.2.2's release as it was replaced: the same again
static const struct GbGame { uint32_t crc; int gen; uint32_t a[GB_CONFIG]; } GB_ROMS[] = {
    // Pokémon Yellow (USA, Europe): pret/pokeyellow's symbols (its build is the cart byte for byte).
    { 0x7D527D62u, 1, { 0xC100, 0xC200, 0xC6E8, 0xD35E, 0xD360, 0xD362, 0xD366, 0xD367, 0xD36F, 0xD52A, 0xD3AC, 0xD056,
                        0xCFC3, 0xD5A5, 0xD5CD, GB_LINEAR(0x3F, 0x41F2), GB_LINEAR(0x3F, 0x43E4), 0xCC2D, 0xD746 } },
    // Yellow with the Gen II Graphics patch (V1.1): retail's RAM and map header tables (8 of its map header pointers moved,
    // read from the cart like the rest). Checked headless (widecheck) from retail Yellow's save.
    { 0x2C98B82Du, 1, { 0xC100, 0xC200, 0xC6E8, 0xD35E, 0xD360, 0xD362, 0xD366, 0xD367, 0xD36F, 0xD52A, 0xD3AC, 0xD056,
                        0xCFC3, 0xD5A5, 0xD5CD, GB_LINEAR(0x3F, 0x41F2), GB_LINEAR(0x3F, 0x43E4), 0xCC2D, 0xD746 } },
    // Pokémon Yellow in German, French, Italian and Spanish (2026-11-18): English's code, its RAM 5 bytes on from wFontLoaded up
    // (scripts/port_gen1.py on pokeyellow.sym, the same in all four), the map header tables where English's are.
#define GB_YELLOW_EU { 0xC100, 0xC200, 0xC6E8, 0xD363, 0xD365, 0xD367, 0xD36B, 0xD36C, 0xD374, 0xD52F, 0xD3B1, 0xD05B, \
                       0xCFC8, 0xD5AA, 0xD5D2, GB_LINEAR(0x3F, 0x41F2), GB_LINEAR(0x3F, 0x43E4), 0xCC2D, 0xD74B }
    { 0x7A01E45Au, 1, GB_YELLOW_EU },   // Gelbe Edition
    { 0xD03426E9u, 1, GB_YELLOW_EU },   // Version Jaune
    { 0x8B56FE33u, 1, GB_YELLOW_EU },   // Versione Gialla
    { 0x964B7A10u, 1, GB_YELLOW_EU },   // Edicion Amarilla
#undef GB_YELLOW_EU
    // Pokémon Yellow Legacy v1.0.10: its pokeyellow.sym (its build is the patched cart byte for byte).
    { 0xE7D07A3Fu, 1, { 0xC100, 0xC200, 0xC6E8, 0xD3AC, 0xD3AE, 0xD3B0, 0xD3B4, 0xD3B5, 0xD3BD, 0xD578, 0xD3FA, 0xD057,
                        0xCFC3, 0xD5F3, 0xD61B, GB_LINEAR(0x3F, 0x41F2), GB_LINEAR(0x3F, 0x43E4), 0xCC2D, 0xD746 } },
    // Pokémon Red / Blue (USA, Europe): pret/pokered's symbols; MapHeaderPointers in Bank 0 (0x01AE), MapHeaderBanks in
    // Bank 3 (0x423D). Checked headless (widecheck): every field frame exact but the first frame of each step of a door's fade - a Super Game
    // Boy cart fades by BGP, which the torn-frame check doesn't see.
#define GB_RED_BLUE { 0xC100, 0xC200, 0xC6E8, 0xD35F, 0xD361, 0xD363, 0xD367, 0xD368, 0xD370, 0xD52B, 0xD3AD, 0xD057, \
                      0xCFC4, 0xD5A6, 0xD5CE, 0x01AEu, GB_LINEAR(0x03, 0x423D), 0xCC2D, 0xD747 }
    { 0x9F7FDD53u, 1, GB_RED_BLUE },
    { 0xD6DA8A1Au, 1, GB_RED_BLUE },
    // Pokémon Brown 6.1.2 / 6.0.1: Red's RAM and its map header tables at Red's addresses (the code that loads them is Red's
    // byte for byte). Checked headless (widecheck) on its own saves.
    { 0x350B9EEAu, 1, GB_RED_BLUE },
    { 0x31085CC3u, 1, GB_RED_BLUE },
    // Red with the Gen II Graphics patch (V2.0): retail Red's RAM and map header tables byte for byte.
    { 0xF2ECF7BAu, 1, GB_RED_BLUE },
#undef GB_RED_BLUE
    // Shin Pokémon Red / Blue 1.25.0: Red's RAM to the byte, MapHeaderBanks at Red's place and MapHeaderPointers a byte
    // lower (0x01AD: the code that loads them, matched to Red's). Checked headless (widecheck) on its own save.
#define GB_SHIN { 0xC100, 0xC200, 0xC6E8, 0xD35F, 0xD361, 0xD363, 0xD367, 0xD368, 0xD370, 0xD52B, 0xD3AD, 0xD057, \
                  0xCFC4, 0xD5A6, 0xD5CE, 0x01ADu, GB_LINEAR(0x03, 0x423D), 0xCC2D, 0xD747 }
    { 0x699F59EFu, 1, GB_SHIN },   // Shin Pokémon Red
    { 0xEBA69FDDu, 1, GB_SHIN },   // Shin Pokémon Blue
#undef GB_SHIN
    // Pokémon Rote / Blaue Edition (German Red / Blue): English Red's code, its RAM 5 bytes on from wOnSGB (CF1B) up
    // (scripts/port_gen1.py on pokered.sym, the same in both carts), the map header tables where English's are.
#define GB_RED_BLUE_DE { 0xC100, 0xC200, 0xC6E8, 0xD364, 0xD366, 0xD368, 0xD36C, 0xD36D, 0xD375, 0xD530, 0xD3B2, 0xD05C, \
                         0xCFC9, 0xD5AB, 0xD5D3, 0x01AEu, GB_LINEAR(0x03, 0x423D), 0xCC2D, 0xD74C }
    { 0x89197825u, 1, GB_RED_BLUE_DE },   // Rote Edition
    { 0x9C336307u, 1, GB_RED_BLUE_DE },   // Blaue Edition
    // French, Italian and Spanish Red / Blue: German Red's RAM, the map header tables where English's are (the same bytes).
    { 0x337FCE11u, 1, GB_RED_BLUE_DE },   // Version Rouge
    { 0x50E2FC1Du, 1, GB_RED_BLUE_DE },   // Version Bleue
    { 0x2945ACEBu, 1, GB_RED_BLUE_DE },   // Versione Rossa
    { 0x4D0984A9u, 1, GB_RED_BLUE_DE },   // Versione Blu
    { 0xD8507D8Au, 1, GB_RED_BLUE_DE },   // Edicion Roja
    { 0xD95416F9u, 1, GB_RED_BLUE_DE },   // Edicion Azul
#undef GB_RED_BLUE_DE
    // Pocket Monsters Green (Japan) in LandaR's English translation v1.0: pret/pokegreen's symbols (the translation leaves code and
    // data in place), Japanese RAM; MapHeaderPointers in Bank 0 (0x1BCB), MapHeaderBanks in Bank 3 (0x4883).
    { 0x5B4CDEBBu, 1, { 0xC100, 0xC200, 0xC6E8, 0xD2DE, 0xD2E0, 0xD2E2, 0xD2E6, 0xD2E7, 0xD2EF, 0xD4AA, 0xD32C, 0xD034,
                        0xCFAB, 0xD525, 0xD54D, 0x1BCBu, GB_LINEAR(0x03, 0x4883), 0xCC2D, 0xD6C6 } },
    // Pokémon Gold / Silver (USA, Europe): pret/pokegold's symbols, the same in both builds (widecheck: every field frame exact).
#define GB_GOLD_SILVER { 0, 0, 0xC700, 0xD07D, 0xDA02, 0xD07F, 0xD082, 0xD087, 0xD091, 0xD0C5, 0xD086, 0xD116, 0xCFE5, 0, 0, \
                         GB_LINEAR(0x25, 0x40ED), 0, 0xCEBF, 0xD7B7, 0xD0CF, 0x02, 0xD1FD, 0xD445, 0xD545, 0xD05D, 0xD555, \
                         GB_LINEAR(0x05, 0x43C1), GB_LINEAR(0x01, 0x4274), 0xFFA0, 0xFFD1, 0xD157, 0xFF96, 0, GB_GOLD_TRANSITION }
    { 0x6BDE3C3Eu, 2, GB_GOLD_SILVER },
    { 0x8AD48636u, 2, GB_GOLD_SILVER },
#undef GB_GOLD_SILVER
    // Pokémon Goldene / Silberne Edition (Germany): English Gold's RAM, SpriteMovementData a byte later (found by its bytes).
#define GB_GOLD_SILVER_DE { 0, 0, 0xC700, 0xD07D, 0xDA02, 0xD07F, 0xD082, 0xD087, 0xD091, 0xD0C5, 0xD086, 0xD116, 0xCFE5, 0, 0, \
                            GB_LINEAR(0x25, 0x40ED), 0, 0xCEBF, 0xD7B7, 0xD0CF, 0x02, 0xD1FD, 0xD445, 0xD545, 0xD05D, 0xD555, \
                            GB_LINEAR(0x05, 0x43C1), GB_LINEAR(0x01, 0x4275), 0xFFA0, 0xFFD1, 0xD157, 0xFF96, 0, GB_GOLD_TRANSITION }
    { 0x4889DFAAu, 2, GB_GOLD_SILVER_DE },   // Goldene Edition
    { 0x96C9DB95u, 2, GB_GOLD_SILVER_DE },   // Silberne Edition
#undef GB_GOLD_SILVER_DE
    // French, Italian and Spanish Gold / Silver: English Gold's RAM, SpriteMovementData where each cart has it (found by its bytes).
#define GB_GOLD_SILVER_EU(movement) { 0, 0, 0xC700, 0xD07D, 0xDA02, 0xD07F, 0xD082, 0xD087, 0xD091, 0xD0C5, 0xD086, 0xD116, 0xCFE5, 0, 0, \
                            GB_LINEAR(0x25, 0x40ED), 0, 0xCEBF, 0xD7B7, 0xD0CF, 0x02, 0xD1FD, 0xD445, 0xD545, 0xD05D, 0xD555, \
                            GB_LINEAR(0x05, 0x43C1), GB_LINEAR(0x01, movement), 0xFFA0, 0xFFD1, 0xD157, 0xFF96, 0, GB_GOLD_TRANSITION }
    { 0x37A70702u, 2, GB_GOLD_SILVER_EU(0x4274) },   // Version Or
    { 0xE0C216EAu, 2, GB_GOLD_SILVER_EU(0x4274) },   // Version Argent
    { 0x4C184CE3u, 2, GB_GOLD_SILVER_EU(0x4273) },   // Versione Oro
    { 0xCBA6D2D4u, 2, GB_GOLD_SILVER_EU(0x4273) },   // Versione Argento
    { 0x3434A92Bu, 2, GB_GOLD_SILVER_EU(0x4272) },   // Edicion Oro
    { 0x1D9FAAC5u, 2, GB_GOLD_SILVER_EU(0x4272) },   // Edicion Plata
#undef GB_GOLD_SILVER_EU
    // Pokémon Crystal rev 1, rev 0, Australia: pret/pokecrystal's symbols, the same in all three builds.
#define GB_CRYSTAL { 0, 0, 0xC800, 0xD194, 0xDCB7, 0xD196, 0xD199, 0xD19E, 0xD1A8, 0xD1DC, 0xD19D, 0xD22D, 0xD0ED, 0, 0, \
                     GB_LINEAR(0x25, 0x4000), 0, 0xCF74, 0xDA72, 0xD1E6, 0x13, 0xD4D6, 0xD71E, 0xD81E, 0xD154, 0xD82E, \
                     GB_LINEAR(0x05, 0x4736), GB_LINEAR(0x01, 0x4273), 0xFF9E, 0xFFCF, 0xD269, 0xFF94, 0, GB_CRYSTAL_TRANSITION }
    { 0x3358E30Au, 2, GB_CRYSTAL },
    { 0xEE6F5188u, 2, GB_CRYSTAL },
    { 0xBB6DD80Cu, 2, GB_CRYSTAL },
#undef GB_CRYSTAL
    // Pokémon Kristall-Edition (Germany): Crystal's, SpriteMovementData 3 bytes later.
    { 0x616D85DEu, 2, { 0, 0, 0xC800, 0xD194, 0xDCB7, 0xD196, 0xD199, 0xD19E, 0xD1A8, 0xD1DC, 0xD19D, 0xD22D, 0xD0ED, 0, 0,
                        GB_LINEAR(0x25, 0x4000), 0, 0xCF74, 0xDA72, 0xD1E6, 0x13, 0xD4D6, 0xD71E, 0xD81E, 0xD154, 0xD82E,
                        GB_LINEAR(0x05, 0x4736), GB_LINEAR(0x01, 0x4276), 0xFF9E, 0xFFCF, 0xD269, 0xFF94, 0, GB_CRYSTAL_TRANSITION } },
    // French, Italian and Spanish Crystal: Crystal's, SpriteMovementData where each cart has it (found by its bytes).
#define GB_CRYSTAL_EU(movement) { 0, 0, 0xC800, 0xD194, 0xDCB7, 0xD196, 0xD199, 0xD19E, 0xD1A8, 0xD1DC, 0xD19D, 0xD22D, 0xD0ED, 0, 0, \
                        GB_LINEAR(0x25, 0x4000), 0, 0xCF74, 0xDA72, 0xD1E6, 0x13, 0xD4D6, 0xD71E, 0xD81E, 0xD154, 0xD82E, \
                        GB_LINEAR(0x05, 0x4736), GB_LINEAR(0x01, movement), 0xFF9E, 0xFFCF, 0xD269, 0xFF94, 0, GB_CRYSTAL_TRANSITION }
    { 0x878B2AA7u, 2, GB_CRYSTAL_EU(0x4273) },   // Version Cristal
    { 0xD45AC039u, 2, GB_CRYSTAL_EU(0x4272) },   // Versione Cristallo
    { 0xFF0A6F8Au, 2, GB_CRYSTAL_EU(0x4272) },   // Edicion Cristal
#undef GB_CRYSTAL_EU
    // Pokémon Crystal Legacy v1.3.1: its pokecrystal.sym (its build is the patched cart byte for byte).
    { 0x12E97FB4u, 2, { 0, 0, 0xC800, 0xD19F, 0xDCC2, 0xD1A1, 0xD1A4, 0xD1A9, 0xD1B3, 0xD1E7, 0xD1A8, 0xD238, 0xD0F8, 0, 0,
                        GB_LINEAR(0x25, 0x4000), 0, 0xCF74, 0xDA7D, 0xD1F1, 0x13, 0xD4E1, 0xD729, 0xD829, 0xD15F, 0xD839,
                        GB_LINEAR(0x05, 0x4586), GB_LINEAR(0x01, 0x4273), 0xFF9E, 0xFFCF, 0xD274, 0xFF94 } },
    // Pokémon Ambrosia v3.2.1: its tag's pokecrystal.sym (WRAM and these ROM tables are the release's; 18 map objects, the
    // last two never drawn far off).
#define GB_AMBROSIA { 0, 0, 0xC800, 0xD19F, 0xDCC2, 0xD1A1, 0xD1A4, 0xD1A9, 0xD1B3, 0xD1E7, 0xD1A8, 0xD238, 0xD0F8, 0, 0, \
                      GB_LINEAR(0x25, 0x4000), 0, 0xCF74, 0xDA7D, 0xD1F1, 0x13, 0xD4E1, 0xD6EE, 0xD80E, 0xD15F, 0xD820, \
                      GB_LINEAR(0x05, 0x478C), GB_LINEAR(0x01, 0x4273), 0xFF9E, 0xFFCF, 0xD274, 0xFF94 }
    { GB_AMBROSIA_CRC, 2, GB_AMBROSIA },
    { GB_AMBROSIA_V3_2_0_CRC, 2, GB_AMBROSIA },
    { GB_AMBROSIA_V3_2_2_CRC, 2, GB_AMBROSIA },
    { GB_AMBROSIA_V3_2_2_ALT1_CRC, 2, GB_AMBROSIA },
#undef GB_AMBROSIA
    // Pokémon Crystal Clear v2.6.0 and v2.5.11, each Standard Colors and Color Filter: Crystal's RAM (scripts/port_gen1.py)
    // but the tileset header (the palette map's bank at D1E4, its pointer a byte before Crystal's); the ROM tables from its
    // code, the same in all four. GB_CLEAR's differences: gbPalAttr, gbCrystalSprite, gbBlock and gbLz.
#define GB_CRYSTAL_CLEAR { 0, 0, 0xC800, 0xD194, 0xDCB7, 0xD196, 0xD199, 0xD19E, 0xD1A8, 0xD1DC, 0xD19D, 0xD22D, 0xD0ED, 0, 0, \
                           GB_LINEAR(0x25, 0x4000), 0, 0xCF74, 0xDA72, 0xD1E5, 0xD1E4, 0xD4D6, 0xD71E, 0xD81E, 0xD154, 0xD82E, \
                           GB_LINEAR(0x05, 0x4B92), GB_LINEAR(0x01, 0x459D), 0xFF9E, 0xFFCF, 0xD269, 0xFF94, 1 }
    { 0x17617CDEu, 2, GB_CRYSTAL_CLEAR },
    { 0x58F40DE1u, 2, GB_CRYSTAL_CLEAR },
    { 0x5AF9A949u, 2, GB_CRYSTAL_CLEAR },
    { 0xFC33D126u, 2, GB_CRYSTAL_CLEAR },
#undef GB_CRYSTAL_CLEAR
};

static bool gbPolished;
static bool gbBlocks256;   // Ambrosia's 256 blocks (both builds)
static pk_wide_gb_decode_fn gbDecode;
#define GB_CRYSTAL_OW_MAX 1300   // Crystal's wOverworldMap buffer
#define GB_OW_MAX 1326           // Polished Crystal's larger buffer
#define GB_MAP_TILES 0x60        // tile ids below this are the map's; the font (text boxes) starts here
#define GB_MIN_SCORE 900         // per mille of the screen's map tiles the world must match
#define GB_MIN_MAP_TILES 120     // ... and at least this many of its 360 tiles are map tiles (else it's a menu screen)
#define GB_OVERLAY_TILES 4       // fewer, all where the field last was: a box over a blanked field (SAVE)
#define GB_START_OPTION 5        // the START menu's OPTION row (counted with POKéDEX)
#define GB_START_TILE_L 0x79     // the START menu's box: '┌' at screen tile (10, 0), '┐' at (19, 0)
#define GB_START_TILE_R 0x7B
#define GB_MIX_STEP 16           // the strips <-> the glow crossfade over 16 frames
#define GB_FADE_LEVEL 12         // a frame this dark (or this near white) everywhere is a fade
#define GB_SEARCH 4              // tiles either way of RAM's guess the screen is looked for
#define GB_DOOR_FRAMES 30        // a screen of map tiles that doesn't match, this soon after the field: a map change

static const uint32_t* gbCfg;
static int gbGen;   // 1 Yellow, 2 Crystal
static struct GB* gbB;
static struct GBVideoSoftwareRenderer* gbR;

// What the drawing reads of the game, as the frame ended: its VRAM, its palettes (converted once a view, not per pixel)
// and Crystal Clear's two RAM bytes.
static const uint8_t* gbVram;   // the core's VRAM
static uint32_t gbPal[64];
static uint8_t gbClearRam[2];   // Crystal Clear: wDecoCarpet (DC10) and D9C2, for its room floor's attributes

static inline int gbClamp(int v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }

/** WRAM, D000-DFFF always from bank 1: Crystal switches that bank mid-frame (whatever SVBK holds as the frame ends isn't
 * necessarily the game's state), and a game that never switches it (Yellow) has bank 1 there all along. */
static uint8_t gbRam(uint32_t a) {
  unsigned bank = a >> 16;
  a &= 0xffff;
  if (a >= 0xC000 && a < 0xD000)
    return gbB->memory.wram[a - 0xC000];
  if (a >= 0xD000 && a < 0xE000 && bank < 8)
    return gbB->memory.wram[(bank ? bank : 1) * 4096 + a - 0xD000];
  return 0;
}
static uint8_t gbHram(uint32_t a) { return a >= 0xFF80 && a < 0xFFFF ? gbB->memory.hram[a - 0xFF80] : 0; }
static uint16_t gbRam16(uint32_t a) { return (uint16_t) (gbRam(a) | gbRam(a + 1) << 8); }
static void gbRamCopy(uint8_t* dst, uint32_t a, int n) {
    for (int i = 0; i < n; i++) dst[i] = gbRam(a + (uint32_t) i);
}

/** ROM bytes at a linear offset, or NULL past its end. */
static const uint8_t* gbRom(uint32_t at, uint32_t n) {
    if (!gbB->memory.rom || at + n > gbB->memory.romSize || at + n < at) return NULL;
    return gbB->memory.rom + at;
}
static uint32_t gbLinear(int bank, uint16_t addr) {
    return addr < 0x4000 ? addr : (uint32_t) bank * 0x4000 + (addr - 0x4000u);
}

// --- the world ---------------------------------------------------------------------------------------

struct GbConn {
    bool on;
    int offX, offY;      // the connected map's block (0, 0) is wOverworldMap's block (offX, offY)
    int w, h;
    uint32_t blocks;     // its blocks (ROM, linear)
    int lz;              // Crystal Clear and Polished: their slot in gbLz
    uint32_t objs;       // Crystal: its object events (ROM, linear; 13 bytes each), nObjs of them
    int nObjs;
};

struct GbSnap {
    bool ok;
    uint8_t ow[GB_OW_MAX];
    int w, h;            // the map in blocks; wOverworldMap is (w + 6) x (h + 6)
    int guessX, guessY;  // RAM's screen top-left, in world tiles
    int px, py;          // the player's step (wXCoord / wYCoord)
    uint32_t blockset;   // ROM, linear
    int bgBlock, tileset;
    struct GbConn conn[4];   // north, south, west, east
    uint8_t spr1[256], spr2[256];
    uint8_t toggleFlags[32], toggleList[40];
    uint32_t palMap;     // Crystal: the tileset's palette map (ROM, linear), a nibble per tile id
    uint8_t objs[13 * 0x28], mapObjs[21 * 16], masks[21], used[64], vars[16];   // Crystal/Polished objects
    uint8_t tiles[4096], attrs[4096];
    uint8_t loadedPals[8];
    uint8_t scx, scy;    // Crystal: the scroll its objects' screen positions go with (hSCX / hSCY)
    bool battle, text;
    int startItem;       // the START menu item picked last, counted with the POKéDEX row (5 = OPTION)
};

static struct GbSnap gbSnaps[2];
static int gbPrev = -1;
static int gbLastWy = -1;   // WY as the last frame ended (gbReadRegs)
// The last snapshot that matched the screen, and where: walking across a map connection, RAM holds the new map a few
// frames before its border has the old view in it - the screen still shows the old one, which this one has.
static struct GbSnap gbGood;
static int gbGoodTx, gbGoodTy;
static bool gbFromStart;   // the START menu was the last thing up on the field (cleared by the plain field, a battle)
static int memoBest = -2;  // pk_wide_gb_view's last search, -2 = none (another game, a reset)

/** Crystal: the map header of group:number (9 bytes: attributes bank, tileset, ..., attributes pointer at +3). */
static const uint8_t* gbCrystalMapHeader(int group, int number) {
    if (group < 1 || number < 1) return NULL;
    const uint8_t* g = gbRom(gbCfg[GB_MAP_HEADER_PTRS] + 2 * (uint32_t) (group - 1), 2);
    if (!g) return NULL;
    uint32_t bank = gbCfg[GB_MAP_HEADER_PTRS] / 0x4000;
    return gbRom(gbLinear((int)bank, (uint16_t)(g[0] | g[1] << 8)) +
                     (gbPolished ? 7 : 9) * (uint32_t)(number - 1),
                 gbPolished ? 7 : 9);
}

// Crystal Clear and Polished keep their blocks compressed in ROM. A connection's strip pointer is into the
// game's decompression buffer. Connected maps are unpacked here once per map. Three snapshots can
// hold four maps each; one that lost its slot draws the background block until it's taken again.
#define GB_LZ_SLOTS 12
#define GB_LZ_BASE 0xD000

static struct GbLz { uint32_t at; int n; uint8_t b[GB_OW_MAX]; } gbLz[GB_LZ_SLOTS];
static int gbLzNext;

/** pokecrystal's LZ (home/decompress.asm) from ROM offset `at`: the bytes written, or -1 if it isn't one that fits. */
static int gbLzDecode(uint32_t at, uint8_t* out, int cap) {
    const uint8_t* d = gbB->memory.rom;
    const uint32_t size = gbB->memory.romSize;
    int n = 0;
    if (!d) return -1;
    while (at + 2 < size) {
        int c = d[at], cmd, len;
        if (c == 0xFF) return n;
        if ((c & 0xE0) == 0xE0) {
            cmd = (c << 3) & 0xE0;
            len = ((c & 3) << 8 | d[at + 1]) + 1;
            at += 2;
        } else {
            cmd = c & 0xE0;
            len = (c & 0x1F) + 1;
            at++;
        }
        if (n + len > cap || at + (uint32_t) len + 2 > size) return -1;
        switch (cmd) {
        case 0x00:   // the bytes as they are
            memcpy(out + n, d + at, (size_t) len);
            at += (uint32_t) len;
            n += len;
            break;
        case 0x20:   // one byte, repeated
            memset(out + n, d[at++], (size_t) len);
            n += len;
            break;
        case 0x40:   // two bytes in turn
            for (int k = 0; k < len; k++) out[n++] = d[at + (uint32_t) (k & 1)];
            at += 2;
            break;
        case 0x60:   // zeros
            memset(out + n, 0, (size_t) len);
            n += len;
            break;
        default: {   // from what's already out: as it is (0x80), its bits reversed (0xA0), backwards (0xC0)
            int src = d[at] & 0x80 ? n - (d[at] & 0x7F) - 1 : d[at] << 8 | d[at + 1];
            at += d[at] & 0x80 ? 1 : 2;
            if (src < 0 || src >= n || (cmd == 0xC0 && src - len + 1 < 0)) return -1;
            for (int k = 0; k < len; k++) {
                uint8_t b = out[cmd == 0xC0 ? src - k : src + k];
                if (cmd == 0xA0) {
                    b = (uint8_t) ((b & 0xF0) >> 4 | (b & 0x0F) << 4);
                    b = (uint8_t) ((b & 0xCC) >> 2 | (b & 0x33) << 2);
                    b = (uint8_t) ((b & 0xAA) >> 1 | (b & 0x55) << 1);
                }
                out[n++] = b;
            }
        }
        }
    }
    return -1;
}

/** The slot holding the blocks at ROM offset `at`, unpacked if none does. */
static int gbLzLoad(uint32_t at) {
    for (int i = 0; i < GB_LZ_SLOTS; i++)
        if (gbLz[i].at == at) return i;
    int i = gbLzNext;
    gbLzNext = (gbLzNext + 1) % GB_LZ_SLOTS;
    gbLz[i].at = at;
    gbLz[i].n = gbPolished
        ? gbDecode(gbB->memory.rom, gbB->memory.romSize, at, gbLz[i].b, GB_OW_MAX)
        : gbLzDecode(at, gbLz[i].b, GB_CRYSTAL_OW_MAX);
    return i;
}

/** A connected map's blocks: where its block (0, 0) sits in the overworld array, its size and its blocks in ROM.
 * `src` is the strip's first block in that map's blocks (an address in its bank), `dst` where it went in the array. */
static void gbConnect(struct GbConn* c, const struct GbSnap* s, int bank, uint16_t blocks, int cw, int ch, uint16_t src,
                      uint16_t dst) {
    int unpacked = gbPolished ? (int)(gbCfg[PC_SCRATCH] & 0xFFFF) :
                   gbCfg[GB_CLEAR] ? GB_LZ_BASE : blocks;
    int from = (int)src - unpacked;
    int to = (int)dst - (int)(gbCfg[GB_OVERWORLD] & 0xFFFF);
    int W = s->w + 6;
    if (to < 0 || to >= W * (s->h + 6) || cw <= 0 || ch <= 0) return;
    int fromRow = from >= 0 ? from / cw : -((-from + cw - 1) / cw);
    c->offX = to % W - (from - fromRow * cw);
    c->offY = to / W - fromRow;
    c->w = cw;
    c->h = ch;
    c->blocks = gbLinear(bank, blocks);
    if (gbPolished || gbCfg[GB_CLEAR]) {
        c->lz = gbLzLoad(c->blocks);
        int count = gbLz[c->lz].n;
        c->on = gbPolished ? count == cw * ch : count >= cw * ch;
    } else {
        c->on = gbRom(c->blocks, (uint32_t)(cw * ch)) != NULL;
    }
}

/** A connected map's block `at`, or NULL. */
static const uint8_t* gbConnBlock(const struct GbConn* c, int at) {
    if (!gbPolished && !gbCfg[GB_CLEAR]) return gbRom(c->blocks + (uint32_t)at, 1);
    return gbLz[c->lz].at == c->blocks ? &gbLz[c->lz].b[at] : NULL;
}

static void pcWideConnectionEvents(struct GbConn *c, const uint8_t *at) {
    uint32_t ev = gbLinear(at[6], at[7] | at[8] << 8);
    static const int sizes[] = {2, 3, 5, 5, 5};
    c->nObjs = 0;
    for (int k = 0; k < 5 && ev; k++) {
      const uint8_t *n = gbRom(ev, 1);
      ev = n ? ev + 1 + n[0] * (uint32_t)sizes[k] : 0;
    }
    const uint8_t *n = ev ? gbRom(ev, 1) : NULL;
    if (n && n[0] <= 20 && gbRom(ev + 1, 13u * n[0])) {
      c->objs = ev + 1;
      c->nObjs = n[0];
    }
}

static void gbTake(struct GbSnap* s) {
    const uint32_t* A = gbCfg;
    s->ok = false;
    int h = gbRam(A[GB_MAP_HEIGHT]), w = gbRam(A[GB_MAP_HEIGHT] + 1);
    if (!w || !h || (w + 6) * (h + 6) > (gbPolished ? GB_OW_MAX : GB_CRYSTAL_OW_MAX)) return;
    s->w = w;
    s->h = h;
    gbRamCopy(s->ow, A[GB_OVERWORLD], (w + 6) * (h + 6));
    int rel = (int)gbRam16(A[GB_VIEW_PTR]) - (int)(A[GB_OVERWORLD] & 65535);
    if (rel < 0 || rel >= (w + 6) * (h + 6)) rel = 0;
    s->guessX = rel % (w + 6) * 4 + (gbRam(A[GB_YBLOCK] + 1) ? 2 : 0);
    s->guessY = rel / (w + 6) * 4 + (gbRam(A[GB_YBLOCK]) ? 2 : 0);
    s->py = gbRam(A[GB_YCOORD]);
    s->px = gbRam(A[GB_YCOORD] + 1);
    s->blockset = gbLinear(gbRam(A[GB_TILESET_BANK]), gbRam16(A[GB_TILESET_BANK] + 1));
    s->bgBlock = gbRam(A[GB_BG_BLOCK]);
    s->tileset = gbRam(A[GB_TILESET]);
    int flags = gbRam(A[GB_CONNECTIONS]);
    for (int d = 0; d < 4; d++) {
        struct GbConn* c = &s->conn[d];
        c->on = false;
        c->nObjs = 0;
        if (!(flags & (8 >> d))) continue;
        if (gbGen == 2) {
            // wNorth/South/West/EastMapConnection: group, number, strip pointer, strip location, ...
            uint32_t hdr = A[GB_CONNECTIONS] + 1 + 12 * (uint32_t) d;
            const uint8_t* mh = gbCrystalMapHeader(gbRam(hdr), gbRam(hdr + 1));
            // Only a map drawn with the same tileset: another tileset's tiles aren't in VRAM.
            if (!mh || mh[gbPolished ? 0 : 1] != s->tileset)
              continue;
            if (gbPolished) {
              const uint8_t *at =
                  gbRom(gbLinear(A[PC_MAP_ATTR_BANK], mh[2] | mh[3] << 8), 10);
              if (at) {
                gbConnect(c, s, at[3], at[4] | at[5] << 8, at[2], at[1],
                          gbRam16(hdr + 2), gbRam16(hdr + 4));
                // Polished combines scripts/events: counted scene (2),
                // callback (3), warp (5), coordinate (5), background (5).
                pcWideConnectionEvents(c, at);
              }
              continue;
            }
            const uint8_t* at = gbRom(gbLinear(mh[0], (uint16_t) (mh[3] | mh[4] << 8)), 11);
            if (!at) continue;
            gbConnect(c, s, at[3], (uint16_t) (at[4] | at[5] << 8), at[2], at[1], gbRam16(hdr + 2), gbRam16(hdr + 4));
            // Its people: the map events (in the scripts' bank) - 2 filler bytes, then warps (5 bytes each), coord events
            // (8), bg events (5), object events (13), each list after its count.
            c->nObjs = 0;
            uint32_t ev = gbLinear(at[6], (uint16_t) (at[9] | at[10] << 8)) + 2;
            static const int SIZE[3] = { 5, 8, 5 };
            for (int k = 0; k < 3 && ev; k++) {
                const uint8_t* n = gbRom(ev, 1);
                ev = n ? ev + 1 + (uint32_t) (n[0] * SIZE[k]) : 0;
            }
            const uint8_t* n = ev ? gbRom(ev, 1) : NULL;
            if (n && n[0] <= 16 && gbRom(ev + 1, 13u * n[0])) {
                c->objs = ev + 1;
                c->nObjs = n[0];
            }
            continue;
        }
        uint32_t hdr = A[GB_CONNECTIONS] + 1 + 11 * (uint32_t) d;
        int id = gbRam(hdr);
        const uint8_t* bank = gbRom(A[GB_MAP_HEADER_BANKS] + (uint32_t) id, 1);
        const uint8_t* ptr = gbRom(A[GB_MAP_HEADER_PTRS] + 2 * (uint32_t) id, 2);
        if (!bank || !ptr) continue;
        const uint8_t* mh = gbRom(gbLinear(bank[0], (uint16_t) (ptr[0] | ptr[1] << 8)), 5);
        if (!mh || mh[0] != s->tileset || !mh[1] || !mh[2]) continue;
        gbConnect(c, s, bank[0], (uint16_t) (mh[3] | mh[4] << 8), mh[2], mh[1], gbRam16(hdr + 1), gbRam16(hdr + 3));
    }
    s->battle = gbRam(A[GB_IN_BATTLE]) != 0;
    if (gbGen == 2) {
        // A wild battle's flashes run on the field before wBattleMode is set: DoBattleTransition's VBlank mode (Crystal's
        // VBLANK_CUTSCENE 1; Polished Crystal's is 3, its 1 is the magnet train's).
        s->battle = s->battle || gbHram(A[GB_VBLANK_MODE]) == (gbPolished ? 3 : 1);
        if (gbPolished) {
          gbRamCopy(s->tiles, A[PC_METATILES], 4096);
          gbRamCopy(s->attrs, A[PC_ATTRIBUTES], 4096);
          memset(s->objs, 0, sizeof s->objs);
          for (int i = 0; i < 13; i++)
            gbRamCopy(s->objs + i * 40, A[GB_OBJECTS] + i * 34, 34);
          memset(s->mapObjs, 0, sizeof s->mapObjs);
          for (int i = 0; i < 21; i++)
            gbRamCopy(s->mapObjs + i * 16, A[GB_MAP_OBJECTS] + i * 14, 14);
          gbRamCopy(s->masks, A[GB_OBJECT_MASKS], 21);
          gbRamCopy(s->loadedPals, A[PC_LOADED_PALS], 8);
          memset(s->used, 0, sizeof s->used);
          gbRamCopy(s->vars, A[GB_VAR_SPRITES], 11);
          s->scx = gbHram(A[GB_HSCX]);
          s->scy = gbHram(A[GB_HSCX] + 1);
          s->text = (gbRam(A[GB_FONT_LOADED]) >> 6) & 1;
          s->startItem = gbRam(A[GB_START_ITEM]);
          s->ok = true;
          return;
        }
        s->scx = gbHram(A[GB_HSCX]);
        s->scy = gbHram(A[GB_HSCX] + 1);
        s->palMap = gbLinear(A[GB_CLEAR] ? gbRam(A[GB_PAL_BANK]) : (int) A[GB_PAL_BANK], gbRam16(A[GB_PAL_MAP]));
        gbRamCopy(s->objs, A[GB_OBJECTS], (int) sizeof(s->objs));
        gbRamCopy(s->mapObjs, A[GB_MAP_OBJECTS], 16 * 16);
        gbRamCopy(s->masks, A[GB_OBJECT_MASKS], 16);
        gbRamCopy(s->used, A[GB_USED_SPRITES], (int) sizeof(s->used));
        gbRamCopy(s->vars, A[GB_VAR_SPRITES], (int) sizeof(s->vars));
        s->text = (gbRam(A[GB_FONT_LOADED]) >> 6) & 1;   // TEXT_STATE_F: a text box or a menu is up
        s->startItem = gbRam(A[GB_START_ITEM]);
        s->ok = gbRom(s->blockset, 256 * 16) != NULL && gbRom(s->palMap, A[GB_CLEAR] ? 256 : 128) != NULL;
        return;
    }
    gbRamCopy(s->spr1, A[GB_SPRITES1], 256);
    gbRamCopy(s->spr2, A[GB_SPRITES2], 256);
    gbRamCopy(s->toggleFlags, A[GB_TOGGLE_FLAGS], 32);
    gbRamCopy(s->toggleList, A[GB_TOGGLE_LIST], 40);
    s->text = gbRam(A[GB_FONT_LOADED]) & 1;
    bool gotDex = (gbRam(A[GB_EVENT_FLAGS] + 37 / 8) >> (37 % 8)) & 1;
    s->startItem = gbRam(A[GB_START_ITEM]) + (gotDex ? 0 : 1);
    s->ok = gbRom(s->blockset, 256 * 16) != NULL;
}

/** The block at the overworld array's (bx, by) - anywhere: past the array, a connected map on that side, else the
 * background block. */
static int gbBlockRaw(const struct GbSnap* s, int bx, int by);
static int gbBlock(const struct GbSnap* s, int bx, int by) {
    int b = gbBlockRaw(s, bx, by);
    if (gbGen != 2) return b;
    // Crystal's LoadMetatiles: block 0 is the border block (the rows above and below a map without a connection there
    // are left at 0), and an id wraps at 128 (its doubling into 8 bits; Crystal Clear and Polished use all 256).
    b = b ? b : s->bgBlock;
    return gbPolished || gbBlocks256 || gbCfg[GB_CLEAR] ? b : b & 0x7F;
}
static int gbBlockRaw(const struct GbSnap* s, int bx, int by) {
    int W = s->w + 6, H = s->h + 6;
    if (bx >= 0 && by >= 0 && bx < W && by < H) return s->ow[by * W + bx];
    const bool side[4] = { by < 3, by >= s->h + 3, bx < 3, bx >= s->w + 3 };
    for (int d = 0; d < 4; d++) {
        const struct GbConn* c = &s->conn[d];
        if (!c->on || !side[d]) continue;
        int cx = bx - c->offX, cy = by - c->offY;
        if (cx < 0 || cy < 0 || cx >= c->w || cy >= c->h) continue;
        const uint8_t* b = gbConnBlock(c, cy * c->w + cx);
        if (b) return b[0];
    }
    return s->bgBlock;
}

/** The blockset's tile byte at world tile (tx, ty) - (0, 0) is the array's top-left block's. Crystal's bit 7 picks the
 * palette map's second half (the VRAM bank 1 tiles); the BG map holds the id without it. */
static int gbTile(const struct GbSnap* s, int tx, int ty) {
    int blk = gbBlock(s, tx >> 2, ty >> 2);
    if (gbPolished)
      return s->tiles[blk * 16 + (ty & 3) * 4 + (tx & 3)];
    const uint8_t* b = gbRom(s->blockset + (uint32_t) blk * 16, 16);
    return b ? b[(ty & 3) * 4 + (tx & 3)] : 0;
}

/** Crystal: a tile byte's attributes, from the palette map (palette in bits 0-2, VRAM bank 1 in bit 3). */
static inline uint8_t gbPalAttr(const struct GbSnap* s, int t) {
    if (gbCfg[GB_CLEAR]) {
        // A byte of attributes per tile id, but for the floor of the player's room (tile 1 of tileset $14): it takes
        // another tile's, the carpet's (wDecoCarpet) or with none down the home's, from a table at $2E90 (00:2E3A's code;
        // its bit 7 swaps the VRAM bank).
        int flip = 0;
        if (t == 1 && s->tileset == 0x14) {
            uint8_t carpet = (uint8_t) (gbClearRam[0] - 7);
            const uint8_t* home = gbRom(0x2E90u + (uint8_t) (gbClearRam[1] - 0x1D), 1);
            if (gbClearRam[0]) t = (uint8_t) ((carpet << 4 | carpet >> 4) + 0x0D);
            else if (home) {
                t = *home;
                flip = t & 0x80 ? 8 : 0;
            }
        }
        const uint8_t* b = gbRom(s->palMap + (uint32_t) t, 1);
        return b ? (uint8_t) (*b ^ flip) : 0;
    }
    const uint8_t* p = gbRom(s->palMap + ((uint32_t) t >> 1), 1);
    return p ? (uint8_t) ((t & 1 ? *p >> 4 : *p) & 0x0F) : 0;
}

static uint8_t gbAttrAt(const struct GbSnap *s, int tx, int ty, int tile) {
  if (gbPolished)
    return s
        ->attrs[gbBlock(s, tx >> 2, ty >> 2) * 16 + (ty & 3) * 4 + (tx & 3)];
  return gbPalAttr(s, tile);
}
/** What the BG map holds for world tile (tx, ty), as gbScreenTile reads it: the tile id, and on Crystal its VRAM bank
 * as 0x100. */
static inline int gbKey(const struct GbSnap* s, int tx, int ty) {
    int t = gbTile(s, tx, ty);
    if (gbGen != 2) return t;
    return (t & (gbPolished ? 0xff : 0x7f)) |
           ((gbAttrAt(s, tx, ty, t) & 8) ? 0x100 : 0);
}

/** A map tile, not text: below the font (0x60), in either bank. */
static inline bool gbMapKey(int k) { return (k & 0xFF) < GB_MAP_TILES; }

// --- the world's tile keys, once per map ---------------------------------------------------------------------
//
// Where the screen is gets looked for by comparing its tiles with the world's at many places; on a screen that isn't the
// field (a menu half drawn, the Pokégear's pages) that's the whole loaded world, every frame. Each world tile's key
// (gbKey: its block, the blockset, the palette map) is the same every frame until the map changes, so it's read once
// into a grid here. A grid is for exactly what gbKey reads from a snapshot (and Crystal Clear's two floor bytes, the
// connected maps' unpacked blocks).

#define GB_GRID_X0 20                // world tiles left of / above the array the searches reach
#define GB_GRID_Y0 18
#define GB_GRID_MAX 0x10000
#define GB_GRIDS 3

struct GbGrid {
    bool ok;
    unsigned used;
    int gw, gh;
    // what it was built from
    int w, h, bgBlock, tileset;
    uint32_t blockset, palMap;
    uint8_t ow[GB_OW_MAX];
    struct GbConn conn[4];
    uint8_t tiles[4096], attrs[4096];
    uint8_t clear[2];
    uint32_t lzAt[GB_LZ_SLOTS];
    uint16_t key[GB_GRID_MAX];
};
static struct GbGrid gbGrids[GB_GRIDS];
static unsigned gbGridClock;

static bool gbGridIs(const struct GbGrid* g, const struct GbSnap* s, const uint8_t clear[2]) {
    if (!g->ok || g->w != s->w || g->h != s->h || g->bgBlock != s->bgBlock || g->tileset != s->tileset ||
        g->blockset != s->blockset || g->palMap != s->palMap || memcmp(g->clear, clear, 2)) return false;
    for (int i = 0; i < GB_LZ_SLOTS; i++)
        if (g->lzAt[i] != gbLz[i].at) return false;
    for (int d = 0; d < 4; d++) {
        const struct GbConn *a = &g->conn[d], *b = &s->conn[d];
        if (a->on != b->on || (b->on && (a->offX != b->offX || a->offY != b->offY || a->w != b->w || a->h != b->h ||
                                         a->blocks != b->blocks || a->lz != b->lz))) return false;
    }
    if (memcmp(g->ow, s->ow, (size_t) ((s->w + 6) * (s->h + 6)))) return false;
    return !gbPolished || (!memcmp(g->tiles, s->tiles, sizeof(s->tiles)) && !memcmp(g->attrs, s->attrs, sizeof(s->attrs)));
}

/** The grid for snapshot s's world (built now if no grid is), or NULL for a world too big for one. */
static const struct GbGrid* gbGridFor(const struct GbSnap* s) {
    if (!s->ok) return NULL;
    int gw = (s->w + 6) * 4 + 2 * GB_GRID_X0, gh = (s->h + 6) * 4 + 2 * GB_GRID_Y0;
    if (gw * gh > GB_GRID_MAX) return NULL;
    uint8_t clear[2] = { 0, 0 };
    if (gbCfg[GB_CLEAR]) { clear[0] = gbClearRam[0]; clear[1] = gbClearRam[1]; }
    struct GbGrid* g = NULL;
    for (int i = 0; i < GB_GRIDS && !g; i++)
        if (gbGridIs(&gbGrids[i], s, clear)) g = &gbGrids[i];
    if (!g) {
        g = &gbGrids[0];
        for (int i = 1; i < GB_GRIDS; i++)
            if (!gbGrids[i].ok || (g->ok && gbGrids[i].used < g->used)) g = &gbGrids[i];
        g->ok = true;
        g->gw = gw;
        g->gh = gh;
        g->w = s->w;
        g->h = s->h;
        g->bgBlock = s->bgBlock;
        g->tileset = s->tileset;
        g->blockset = s->blockset;
        g->palMap = s->palMap;
        memcpy(g->ow, s->ow, sizeof(g->ow));
        memcpy(g->conn, s->conn, sizeof(g->conn));
        if (gbPolished) {
            memcpy(g->tiles, s->tiles, sizeof(g->tiles));
            memcpy(g->attrs, s->attrs, sizeof(g->attrs));
        }
        memcpy(g->clear, clear, 2);
        for (int i = 0; i < GB_LZ_SLOTS; i++) g->lzAt[i] = gbLz[i].at;
        for (int y = 0; y < gh; y++)
            for (int x = 0; x < gw; x++) g->key[y * gw + x] = (uint16_t) gbKey(s, x - GB_GRID_X0, y - GB_GRID_Y0);
    }
    g->used = ++gbGridClock;
    return g;
}

static inline int gbGridKey(const struct GbGrid* g, const struct GbSnap* s, int tx, int ty) {
    int x = tx + GB_GRID_X0, y = ty + GB_GRID_Y0;
    if (g && x >= 0 && y >= 0 && x < g->gw && y < g->gh) return g->key[y * g->gw + x];
    return gbKey(s, tx, ty);
}

// --- the screen ----------------------------------------------------------------------------------------

static uint8_t gbLcdc, gbScx, gbScy;   // as the frame was drawn
static bool gbCgb;
// What the screen shows: the BG map scrolled by SCX / SCY - or, while a text box or the START menu is up on Gen 1, the
// window over the whole screen, unscrolled (Gen 1 copies the screen with the box on it into the window's map and shows
// that; Crystal does the same for a moment as it opens one). A window over part of the screen (Crystal's map name sign)
// covers the BG there: those tiles count as neither map nor anything else.
static int gbMapBase;                // that map in VRAM (0x1800 / 0x1C00)
static int gbSrcX, gbSrcY;           // its scroll
static bool gbWinPart;               // a window over part of the screen, from (gbWinX, gbWinY) to the bottom right
static int gbWinX, gbWinY, gbWinBase;
static uint8_t gbTileAttr[256];      // Gen 1: the BG attributes each map tile id was last seen with on screen
static uint8_t gbAttrSeen[256];
static uint32_t gbAttrBlockset;      // ... for this blockset (another tileset forgets them)
static uint8_t gbAttrDefault;

#define GB_COVERED 0xFFFF            // a screen tile under the window

/** The screen's tile (column i, row j of the map's tiles in view) as gbKey has it, and its attributes. */
static inline int gbScreenTile(int i, int j, uint8_t* attr) {
    if (gbWinPart && j * 8 + 8 - (gbSrcY & 7) > gbWinY && i * 8 + 8 - (gbSrcX & 7) > gbWinX) return GB_COVERED;
    int at = gbMapBase + (((gbSrcY >> 3) + j) & 31) * 32 + (((gbSrcX >> 3) + i) & 31);
    uint8_t a = gbCgb ? gbVram[0x2000 + at] : 0;
    if (attr) *attr = a;
    int t = gbVram[at];
    return gbGen == 2 && (a & 8) ? t | 0x100 : t;
}

static uint16_t gbScreen[18][20];    // this frame's screen tiles (gbScreenTile), read once
static int gbScreenMap;              // ... how many are map tiles

/** Every map tile on screen is the world's at (tx, ty) - however few. */
static bool gbExact(const struct GbSnap* s, int tx, int ty) {
    for (int j = 0; j < 18; j++)
        for (int i = 0; i < 20; i++)
            if (gbMapKey(gbScreen[j][i]) && gbKey(s, tx + i, ty + j) != gbScreen[j][i]) return false;
    return true;
}

static void gbReadScreen(void) {
    gbScreenMap = 0;
    for (int j = 0; j < 18; j++)
        for (int i = 0; i < 20; i++) {
            gbScreen[j][i] = (uint16_t) gbScreenTile(i, j, NULL);
            gbScreenMap += gbMapKey(gbScreen[j][i]);
        }
}

/** Per mille of the screen's map tiles world tile (tx, ty) onwards matches, or -1 with too few map tiles. With
 * `quick`, gives up (0) as soon as it can't reach GB_MIN_SCORE. */
static int gbScore(const struct GbSnap* s, const struct GbGrid* g, int tx, int ty, bool quick) {
    if (gbScreenMap < GB_MIN_MAP_TILES) return -1;
    int miss = 0, allowed = gbScreenMap * (1000 - GB_MIN_SCORE) / 1000;
    for (int j = 0; j < 18; j++)
        for (int i = 0; i < 20; i++) {
            int t = gbScreen[j][i];
            if (!gbMapKey(t) || gbGridKey(g, s, tx + i, ty + j) == t) continue;
            if (++miss > allowed && quick) return 0;
        }
    return (gbScreenMap - miss) * 1000 / gbScreenMap;
}

/** Learns each map tile id's attributes (palette, flips, bank) from the screen. */
static void gbLearnAttrs(const struct GbSnap* s, int tx, int ty) {
    if (gbGen == 2) return;   // Crystal's come from the palette map
    if (s->blockset != gbAttrBlockset) {
        memset(gbAttrSeen, 0, sizeof(gbAttrSeen));
        gbAttrBlockset = s->blockset;
    }
    int votes[8] = { 0 };
    for (int j = 0; j < 18; j++)
        for (int i = 0; i < 20; i++) {
            uint8_t a;
            int t = gbScreenTile(i, j, &a);
            if (!gbMapKey(t) || gbTile(s, tx + i, ty + j) != t) continue;
            gbTileAttr[t] = a;
            gbAttrSeen[t] = 1;
            votes[a & 7]++;
        }
    int best = 0;
    for (int p = 1; p < 8; p++) if (votes[p] > votes[best]) best = p;
    gbAttrDefault = (uint8_t) best;
}

static inline uint32_t gbOpaque(uint32_t c, uint32_t alpha) { return (c & 0x00FFFFFFu) | alpha; }

// The colours the world is drawn in: the renderer's as the frame ends - or, while a screen of its own keeps the field's
// strips (OPTION, which loads palettes of its own), the field's as they last were (gbFieldPal).
static uint32_t gbFieldPal[64];
static bool gbUseFieldPal;

#ifdef COLOR_16_BIT
// The libretro build's renderer keeps 16-bit colours (5-6-5 with red high); everything here draws 32-bit XBGR like the
// frame it sits beside, rounded as the frame's own conversion is (green's low bit from its top).
static inline uint32_t gbPaletteRaw(int i) {
    uint32_t c = gbR->palette[i], r = (c >> 11) & 31, g = (c >> 5) & 63, b = c & 31;
    g |= g >> 5;
    return ((b << 3 | b >> 2) << 16) | ((g << 2 | g >> 4) << 8) | (r << 3 | r >> 2);
}
#else
static inline uint32_t gbPaletteRaw(int i) { return gbR->palette[i]; }
#endif
static inline uint32_t gbLiveRaw(int i) { return gbPaletteRaw(gbR->lookup[i]); }

static inline uint32_t gbLive(int i) { return gbPal[i]; }

static void gbCopyLive(void) {
    gbVram = gbB->video.vram;
    for (int i = 0; i < 64; i++) gbPal[i] = gbLiveRaw(i);
    gbClearRam[0] = gbCfg[GB_CLEAR] ? gbRam(0xDC10) : 0;
    gbClearRam[1] = gbCfg[GB_CLEAR] ? gbRam(0xD9C2) : 0;
}

static inline uint32_t gbWorldColor(int i) { return gbUseFieldPal ? gbFieldPal[i] : gbLive(i); }

/** A BG colour: the world's (`world`), else the screen's own (a text tile in the middle). */
static inline uint32_t gbBgColor(uint8_t attr, int idx, uint32_t alpha, bool world) {
    int i = gbCgb ? (attr & 7) * 4 + idx : idx;
    return gbOpaque(world ? gbWorldColor(i) : gbLive(i), alpha);
}

static inline uint32_t gbObjColor(uint8_t attr, int idx, uint32_t alpha) {
    int i = 0x20 + (gbCgb ? (attr & 7) * 4 : ((attr >> 4) & 1) * 4) + idx;
    return gbOpaque(gbWorldColor(i), alpha);
}

/** Colour index (0..3) of a tile's pixel; `base` is the tile's offset in VRAM. */
static inline int gbTilePixel(uint32_t base, int x, int y) {
    uint8_t lo = gbVram[base + (uint32_t) y * 2], hi = gbVram[base + (uint32_t) y * 2 + 1];
    int bit = 7 - x;
    return ((lo >> bit) & 1) | (((hi >> bit) & 1) << 1);
}

static inline uint32_t gbBgTileBase(int t, uint8_t attr) {
    uint32_t base = (gbLcdc & 0x10) ? (uint32_t) t * 16 : (uint32_t) (0x1000 + (int8_t) t * 16);
    return base + ((gbCgb && (attr & 8)) ? 0x2000u : 0u);
}

// --- writes while the screen is drawn --------------------------------------------------------------------
//
// The strips are drawn from VRAM and the palettes as the frame ends. A game that writes either while the screen is being
// drawn (a door's fade, the colours of the next map as a connection is crossed, Crystal's menus loading their font and
// copying the screen back in thirds) shows the lines above the write as they were - for a frame the strips can't match
// them, and the headless check doesn't count such a frame (pk_wide_gb_last_torn).

static void (*gbOrigWritePalette)(struct GBVideoRenderer*, int, uint16_t);
static void (*gbOrigWriteVRAM)(struct GBVideoRenderer*, uint16_t);
static void (*gbOrigDrawRange)(struct GBVideoRenderer*, int, int, int);
static uint8_t gbLineScx[GBH], gbLineScy[GBH];   // the scroll each line was drawn with (its last pixels')
static struct GB* gbHookGb;
static bool gbPalTorn, gbLastPalTorn;
static int gbMapWriteLy = GBH, gbLastMapWriteLy = GBH;   // the first line the BG map / attributes were written on; GBH none

static inline void gbMarkTorn(void) {
    if (gbHookGb && gbHookGb->video.ly < GBH && (gbHookGb->memory.io[GB_REG_LCDC] & 0x80)) gbPalTorn = true;
}

static void gbHookWritePalette(struct GBVideoRenderer* r, int index, uint16_t value) {
    gbMarkTorn();
    gbOrigWritePalette(r, index, value);
}

static void gbHookWriteVRAM(struct GBVideoRenderer* r, uint16_t address) {
    gbMarkTorn();
    if ((address & 0x1FFF) >= 0x1800 && gbHookGb && gbHookGb->video.ly < gbMapWriteLy &&
        (gbHookGb->memory.io[GB_REG_LCDC] & 0x80))
        gbMapWriteLy = gbHookGb->video.ly;
    gbOrigWriteVRAM(r, address);
}

static void gbHookDrawRange(struct GBVideoRenderer* r, int startX, int endX, int y) {
    if (y >= 0 && y < GBH && startX < endX) {
        const struct GBVideoSoftwareRenderer* sr = (const struct GBVideoSoftwareRenderer*) r;
        gbLineScx[y] = sr->scx;
        gbLineScy[y] = sr->scy;
    }
    gbOrigDrawRange(r, startX, endX, y);
}

static void gbHookPalettes(struct GB* gb) {
    struct GBVideoRenderer* r = gb->video.renderer;
    gbHookGb = gb;
    if (!r || r->writePalette == gbHookWritePalette) return;   // not by address: a new core can get the old one's
    gbOrigWritePalette = r->writePalette;
    gbOrigWriteVRAM = r->writeVRAM;
    r->writePalette = gbHookWritePalette;
    r->writeVRAM = gbHookWriteVRAM;
    gbOrigDrawRange = r->drawRange;
    r->drawRange = gbHookDrawRange;
}

int pk_wide_gb_last_torn(void) { return gbLastPalTorn; }

// --- objects -------------------------------------------------------------------------------------------

// screen pixels; under: the lower half hides in grass; over: drawn over the game's own picture too (gbObjsOffScreen)
struct GbObj { int x, y, tile, attr, under; bool over; };

#define GB_MAX_OBJS 104
static struct GbObj gbObjs[GB_MAX_OBJS];
static int gbNObjs;
static const uint8_t *gbObjectRomTiles[GB_MAX_OBJS];

/** OAM as drawn, past the screen's edges too: an NPC walking off the right edge keeps its objects at x 168-176 for the
 * step (the hardware shows none of them; the strip shows all of them), one walking off the left or top edge wraps to
 * the byte's top. Gen 1 marks an unused entry by y $A0 (PrepareOAMData's clear), so that y is skipped - and an
 * all-zero entry (nothing written yet). */
static void gbObjsFromOam(void) {
    gbNObjs = 0;
    memset(gbObjectRomTiles, 0, sizeof gbObjectRomTiles);
    if (!(gbLcdc & 0x02)) return;
    bool tall = gbLcdc & 0x04;
    for (int i = 0; i < 40 && gbNObjs < GB_MAX_OBJS; i++) {
        const uint8_t* o = &gbB->video.oam.raw[i * 4];
        if (o[0] == 0xA0 || (o[0] == 0 && o[1] == 0)) continue;
        int x = o[1] - 8, y = o[0] - 16;
        if (x >= 200) x -= 256;   // wrapped: left of the screen
        if (y >= 200) y -= 256;   // above it
        int tile = tall ? o[2] & ~1 : o[2];
        gbObjs[gbNObjs++] = (struct GbObj) { x, y, tile, o[3], -1 };
        if (tall) gbObjs[gbNObjs++] = (struct GbObj) { x, y + 8, tile | 1, o[3] | 0x100, -1 };
    }
}

/** Is sprite slot n a toggleable object switched off (IsObjectHidden)? */
static bool gbToggledOff(const struct GbSnap* s, int n) {
    for (int i = 0; i + 1 < (int) sizeof(s->toggleList) && s->toggleList[i] != 0xFF; i += 2) {
        if (s->toggleList[i] != n) continue;
        int g = s->toggleList[i + 1];
        return (s->toggleFlags[(g >> 3) & 31] >> (g & 7)) & 1;
    }
    return false;
}

// The standing frames of a 16 x 16 object: y, x, tile, x-flip (Gen 1's SpriteFacingAndAnimationTable, Crystal's Facings:
// the same 12 tiles).
static const int8_t GB_FACE[4][4][4] = {
    { { 0, 0, 0, 0 }, { 0, 8, 1, 0 }, { 8, 0, 2, 0 }, { 8, 8, 3, 0 } },       // down
    { { 0, 0, 4, 0 }, { 0, 8, 5, 0 }, { 8, 0, 6, 0 }, { 8, 8, 7, 0 } },       // up
    { { 0, 0, 8, 0 }, { 0, 8, 9, 0 }, { 8, 0, 10, 0 }, { 8, 8, 11, 0 } },     // left
    { { 0, 8, 8, 1 }, { 0, 0, 9, 1 }, { 8, 8, 10, 1 }, { 8, 0, 11, 1 } },     // right
};

/** OAM (its first `fromOam` objects) already has a whole 16 x 16 - its four objects - less than a step from (sx, sy):
 * an NPC walking there, drawn as it is. (Any object that near would also have matched the next NPC along, 16 px over.) */
static bool gbOamHas(int sx, int sy, int fromOam) {
    for (int k = 0; k < fromOam; k++) {
        int x = gbObjs[k].x, y = gbObjs[k].y;
        if (x <= sx - 16 || x >= sx + 16 || y <= sy - 16 || y >= sy + 16) continue;
        int quads = 0;
        for (int q = 0; q < fromOam; q++)
            quads |= (gbObjs[q].x == x ? 1 : gbObjs[q].x == x + 8 ? 2 : 0) << (gbObjs[q].y == y ? 0 : gbObjs[q].y == y + 8 ? 2 : 4);
        if ((quads & 0xF) == 0xF) return true;
    }
    return false;
}

/** A 16 x 16 standing at screen (sx, sy): `face` 0 down .. 3 right, `base` its first tile; the lower half's attributes
 * add `lowAttr` (behind tall grass). */
static void gbAddStanding(int sx, int sy, int face, int base, int attr, int lowAttr) {
    for (int k = 0; k < 4 && gbNObjs < GB_MAX_OBJS; k++) {
        const int8_t* f = GB_FACE[face & 3][k];
        int a = attr | (f[3] ? 0x20 : 0) | (k >= 2 ? lowAttr : 0);
        gbObjs[gbNObjs++] = (struct GbObj) { sx + f[1], sy + f[0], base + f[2], a, -1 };
    }
}

#define GB_EDGE_STEP 20   // a step (16 px) from the edge, and the few frames OAM is behind RAM once it's there

/** Every NPC OAM doesn't show, standing where it stands ((ox, oy) is the screen's world pixel): the ones the game hides
 * for being off screen, and one stepping on or off it while OAM, a frame behind RAM, doesn't have it yet. Going by the
 * image index alone ($FF = hidden) made such an NPC vanish for two frames at every edge it crossed: a flicker. */
static void gbObjsOffScreen(const struct GbSnap* s, int ox, int oy) {
    // A battle starting (its flashes and wipe hide the field's sprites) or the sprite layer off: none of them.
    if (s->battle || !(gbLcdc & 0x02)) return;
    const int fromOam = gbNObjs;
    for (int n = 1; n < 15; n++) {   // not the player (0) nor Pikachu (15)
        const uint8_t* a = &s->spr1[n * 16];
        const uint8_t* b = &s->spr2[n * 16];
        if (!a[0] || !b[0xE]) continue;
        int mx = b[5] - 4, my = b[4] - 4;
        bool onScreen = my >= s->py - 4 && my <= s->py + 4 && mx >= s->px - 4 && mx <= s->px + 5;
        // On screen and hidden under a text box: the game's call. (Hidden on screen otherwise is RAM a step ahead of
        // the picture: the player has moved, the NPC's image index catches up a frame later.)
        if (onScreen && a[2] == 0xFF && s->text) continue;
        if (gbToggledOff(s, n)) continue;
        int sx0 = 32 + 16 * b[5] - ox, sy0 = 32 + 16 * b[4] - 4 - oy;
        // Mid-step the map tile is already the step's end (Gen 1 moves it as the step begins, and freezes a sprite that
        // goes off screen right there): its screen pixels (wSpriteStateData1 +4 Y, +6 X, a byte each, kept as the screen
        // scrolls, hidden or not) are where the game has it. One leaving at the edge jumped up to a step and back each
        // frame its OAM came and went (GitHub #675). Taken as the value nearest the tile's; further off (a map just loaded:
        // zeroes) the tile.
        int dxp = (int8_t) (uint8_t) (a[6] - sx0), dyp = (int8_t) (uint8_t) (a[4] - sy0);
        if (dxp >= -16 && dxp <= 16 && dyp >= -16 && dyp <= 16) { sx0 += dxp; sy0 += dyp; }
        if (gbOamHas(sx0, sy0, fromOam)) continue;
        int slot = b[0xE] - 1;
        int face = (a[9] >> 2) & 3, base = slot * 12;
        if (slot >= 10) { face = 0; base = slot == 11 ? 0x7C : 120; }   // one-frame sprites (item balls, boulders)
        int first = gbNObjs;
        gbAddStanding(sx0, sy0, face, base, 0, (b[7] & 0x80) ? 0x80 : 0);
        // Gen 1 shows an NPC only once it stands a tile inside the screen: for the step that brings it in, the game's
        // picture has no NPC, and one drawn in the strip alone was cut at the old edge, then gone until the game drew it
        // (GitHub #385). So one within a step of the edge goes over the picture too - never further in, where a sprite
        // the game left out is the game's business (FLY's animation clears them).
        if (sx0 >= GBW - GB_EDGE_STEP || sx0 <= GB_EDGE_STEP - 16 || sy0 >= GBH - GB_EDGE_STEP || sy0 <= GB_EDGE_STEP - 16)
            for (int k = first; k < gbNObjs; k++) gbObjs[k].over = true;
    }
}

/** Crystal: a sprite's type (1 walking, 2 standing, 3 still: one frame) and palette, as _GetSpritePalette finds them:
 * the variable sprites through wVariableSprites, a Pokémon's (SPRITE_POKEMON on) walking in palette 0. */
static bool gbCrystalSprite(const struct GbSnap* s, int sprite, int* type, int* pal) {
    if (gbCfg[GB_CLEAR]) {
        // 5 bytes a sprite, no palette: palette 0 but for sprite E2 (02:4189's code). From DE up they all walk.
        *pal = sprite == 0xE2;
        *type = 1;
        if (sprite >= 0xDE) return sprite != 0;
        const uint8_t* d = sprite ? gbRom(gbCfg[GB_SPRITE_DATA] + 5 * (uint32_t) (sprite - 1), 5) : NULL;
        if (!d) return false;
        *type = d[4];
        return true;
    }
  if (gbPolished) {
    for (int k = 0; k < 4 && sprite >= 0xf5; k++)
      sprite = sprite <= 0xff ? s->vars[sprite - 0xf5] : 0;
    if (!sprite || sprite >= 0xf5)
      return false;
    if (sprite >= 0xef) {
      *type = 3;
      *pal = 0;
      return true;
    }
    const uint8_t *d =
        gbRom(gbCfg[GB_SPRITE_DATA] + 4 * (uint32_t)(sprite - 1), 4);
    if (!d)
      return false;
    *type = (d[3] >> 6) + 1;
    *pal = d[3] & 7;
    return true;
  }
    for (int k = 0; k < 4 && sprite >= 0x8C; k++) sprite = sprite - 0x8C < (int) sizeof(s->vars) ? s->vars[sprite - 0x8C] : 0;
    if (!sprite || sprite >= 0x8C) return false;
    if (sprite >= 0x67) { *type = 1; *pal = 0; return true; }
    const uint8_t* d = gbRom(gbCfg[GB_SPRITE_DATA] + 6 * (uint32_t) (sprite - 1), 6);
    if (!d) return false;
    *type = d[4];
    *pal = d[5] & 7;
    return true;
}

/** Crystal: a map object standing at screen (sx, sy) - not yet in an object struct, so drawn as the game will spawn it:
 * its sprite's tiles from wUsedSprites (every sprite of the area is in VRAM), facing its movement's way
 * (SpriteMovementData), its palette byte's colour if it has one (MAPOBJECT_PALETTE's high nibble). */
static void gbAddMapObject(const struct GbSnap* s, int sprite, int sx, int sy, int movement, int palByte, int fromOam) {
    int vtile = -1;
    for (int k = 1; k < 32; k++)
        if (s->used[2 * k] == sprite) { vtile = s->used[2 * k + 1]; break; }
    int type = 1, pal = 0;
    if (vtile < 0 || !gbCrystalSprite(s, sprite, &type, &pal)) return;
    if (palByte & 0xF0) pal = (palByte >> 4) & 7;
    const uint8_t* mv = gbRom(gbCfg[GB_MOVE_DATA] + 6 * (uint32_t) movement, 6);
    int face = type == 3 || !mv ? 0 : mv[1] & 3;
    if (gbOamHas(sx, sy, fromOam)) return;
    gbAddStanding(sx, sy, face, vtile & 0x7F, (vtile & 0x80 ? 0 : 8) | pal, 0);
}

/** Crystal: would an object event with hours h1 / h2 and event flag `flag` be out now? CheckObjectTime: h1 = -1 makes h2
 * times of day (MORN 1, DAY 2, NITE 4; -1 always), else the hours from h1 to h2 (wrapping past midnight when h1 > h2; h1 =
 * h2 always); a set event flag hides it. */
static bool gbCrystalObjectNow(int h1, int h2, uint16_t flag) {
    if ((flag >> 8) == 0xFF) {   // CheckObjectFlag: -1 is always; any other $FFxx never
        if (flag != 0xFFFF) return false;
    } else if ((gbRam(gbCfg[GB_EVENT_FLAGS] + flag / 8u) >> (flag % 8)) & 1) {
        return false;
    }
    if (h1 == 0xFF) {
        if (h2 == 0xFF) return true;
        int tod = gbRam(gbCfg[GB_TIME_OF_DAY]);
        return tod > 2 || (h2 & (1 << tod));
    }
    int hour = gbHram(gbCfg[GB_HOURS]);
    if (h1 == h2) return true;
    return h1 < h2 ? hour >= h1 && hour <= h2 : hour >= h1 || hour <= h2;
}

#include "pk_wide_gb_polished.inc"

/** Crystal: every NPC OAM doesn't show. Those in an object struct where the game would draw them (the game keeps a
 * struct for an object up to a step past the screen's edges, OFF_SCREEN); further out, the map's objects not in one,
 * standing where the game will put them when the player comes near (their own spot, facing their movement's way),
 * unless masked (an event flag, the time of day). Their tiles: the struct's, or wUsedSprites' for the sprite (every
 * sprite the map uses is in VRAM). */
static void gbObjsOffScreenCrystal(const struct GbSnap* s, int ox, int oy) {
    if (s->battle || !(gbLcdc & 0x02)) return;
    const int fromOam = gbNObjs;
    // A struct's screen position (OBJECT_SPRITE_X / Y + offsets) goes with the scroll in hSCX / hSCY, the player's
    // standing at (64, 60): the NPC's is the player's in the world plus the difference - where the game draws it, a
    // step it began and took back (a wandering NPC blocked) included, which its map coordinates move for a frame.
    const uint8_t* me = &s->objs[0];
    int dX = (int8_t) (uint8_t) (s->scx - gbScx), dY = (int8_t) (uint8_t) (s->scy - gbScy);
    if (dX < -8 || dX > 8) dX = 0;
    if (dY < -8 || dY > 8) dY = 0;
    for (int n = 1; n < 13; n++) {
        const uint8_t* o = &s->objs[n * 0x28];
        if (!o[0] || (o[4] & 1) || (o[6] & 0x80)) continue;   // empty, INVISIBLE, a BIG_OBJECT
        int mx = o[0x10], my = o[0x11], face = o[0xD];
        bool onScreen = mx - s->px >= 0 && mx - s->px <= 9 && my - s->py >= 0 && my - s->py <= 8;
        // On screen and not drawn (STANDING) under a text box or a menu: the game's call.
        if (onScreen && face == 0xFF && s->text) continue;
        int sx0 = 64 + dX + (int8_t) (uint8_t) (o[0x17] + o[0x19] - me[0x17]);
        int sy0 = 60 + dY + (int8_t) (uint8_t) (o[0x18] + o[0x1A] - me[0x18]);
        if (gbOamHas(sx0, sy0, fromOam)) continue;
        int type = 1, pal = 0;
        if (!gbCrystalSprite(s, o[0], &type, &pal)) continue;
        int tile = o[2], f2 = o[5];
        int attr = (tile & 0x80 ? 0 : 8) | (f2 & 0x80 ? 0x80 : 0) | (f2 & 0x10 ? 0x10 : 0) | (o[6] & 7);
        int dir = face < 16 ? face >> 2 : (o[8] >> 2) & 3, step = face < 16 ? face & 3 : 0;
        int base = tile & 0x7F;
        if (type == 3) dir = step = 0;
        int grass = f2 & 0x08 ? 0x80 : 0;
        if (step & 1) base += 0x80;   // a walking frame: Facings' tiles + $80 ...
        if (step == 3 && dir < 2) gbAddStanding(sx0, sy0, 3, base - 8 + dir * 4, attr, grass);   // ... down / up's 2nd mirrored
        else gbAddStanding(sx0, sy0, dir, base, attr, grass);
    }
    if (gbPolished) {
      pcWideObjects(s, ox, oy, fromOam);
      return;
    }
    for (int n = 1; n < 16; n++) {
        const uint8_t* m = &s->mapObjs[n * 16];
        if (!m[1] || m[0] != 0xFF || s->masks[n]) continue;
        gbAddMapObject(s, m[1], 16 * m[3] + 32 - ox, 16 * m[2] + 28 - oy, m[4], m[8], fromOam);
    }
    // The connected maps' people, from their object events in ROM (the game loads a map's objects only once it's the
    // player's): unless their event flag is set or the time of day keeps them away (CheckObjectTime).
    for (int d = 0; d < 4; d++) {
        const struct GbConn* c = &s->conn[d];
        for (int n = 0; c->on && n < c->nObjs; n++) {
            const uint8_t* e = gbRom(c->objs + 13u * (uint32_t) n, 13);   // sprite, y + 4, x + 4, movement, ...
            if (!e || !e[0] || !gbCrystalObjectNow(e[5], e[6], (uint16_t) (e[11] | e[12] << 8))) continue;
            gbAddMapObject(s, e[0], 32 * c->offX + 16 * (e[2] - 4) - ox, 32 * c->offY + 16 * (e[1] - 4) - 4 - oy, e[3], e[7],
                           fromOam);
        }
    }
}

// --- drawing -------------------------------------------------------------------------------------------

#define GB_BUF (PK_WIDE_MAX_VIEW_W * PK_WIDE_MAX_VIEW_H)
static uint32_t gbRaw[GB_BUF];       // the last scene that checked out, for the window gbRawView
static uint8_t gbBgIdx[GB_BUF];      // its BG colour index per pixel (| 0x80: the BG tile has priority), for objects
static uint8_t gbObjMask[GB_BUF];    // an object already took this pixel
static struct PkWideView gbRawView;
static bool gbBgPal7;                 // every world tile in palette 7: a trainer's battle transition (gbTrTrainer)
static bool gbDrawWhole;             // draw the world under the frame too (the START menu moves off it: gbFieldMenuLayout)
static uint32_t gbOver[GB_MAX_OBJS * 64];   // gbRaw's pixels (an `over` object's) that go over the game's own picture
static int gbNOver;

static inline bool gbOnFrame(int x, int y) { return x >= 0 && x < GBW && y >= 0 && y < GBH; }

/** The world from screen pixel (x0, y0) for w x h into dst (stride `stride`), then the objects over it. With
 * `screen` (the middle, for the headless check), the screen's own font tiles go over the world, as the PPU draws them:
 * a text box, the START menu. */
static void gbDraw(const struct GbSnap* s, int ox, int oy, int x0, int y0, int w, int h, uint32_t* dst, int stride,
                   uint32_t alpha, bool screen) {
    // The world alone (every frame, the whole view: the 3DS draws ~96,000 pixels of it): a tile row's 8 pixels decoded at
    // once from its two VRAM bytes and its palette's 4 colours, the same pixels the per-pixel loop below draws.
    if (!screen) {
        // Under the game's own picture nothing of this is shown (the view takes the frame's pixels there), but for Gen 1's
        // people a step past the edge, drawn over the picture (`over`): their rows are drawn whole, for what's under them.
        static uint8_t rowWhole[PK_WIDE_MAX_VIEW_H];
        memset(rowWhole, 0, (size_t) h);
        for (int k = 0; k < gbNObjs; k++) {
            if (!gbObjs[k].over) continue;
            for (int yy = 0; yy < 8; yy++) {
                int j = gbObjs[k].y + yy - y0;
                if (j >= 0 && j < h) rowWhole[j] = 1;
            }
        }
        int fa = gbClamp(-x0, 0, w), fb = gbClamp(GBW - x0, fa, w);   // the frame's columns in the view
        // A row of tiles is looked up once (its tile, attributes, colours), then its 8 rows of pixels drawn from it.
        struct GbTileLook { uint32_t base; uint8_t attr; uint32_t col[4]; };
        static struct GbTileLook look[PK_WIDE_MAX_VIEW_W / 8 + 2];
        int firstTx = (ox + x0) >> 3, lastTy = 0x7FFFFFFF;
        int nt = ((ox + x0 + w - 1) >> 3) - firstTx + 1;
        for (int j = 0; j < h; j++) {
            int wy = oy + y0 + j, ty = wy >> 3, fy = wy & 7;
            if (ty != lastTy) {
                lastTy = ty;
                for (int c = 0; c < nt; c++) {
                    int tx = firstTx + c, t = gbTile(s, tx, ty);
                    uint8_t attr;
                    if (gbGen == 2) {
                        attr = gbAttrAt(s, tx, ty, t);
                        if (!gbPolished) t &= 0x7F;
                        if (gbBgPal7) attr = (uint8_t) (attr | 7);
                    } else {
                        attr = gbAttrSeen[t] ? gbTileAttr[t] : gbAttrDefault;
                    }
                    struct GbTileLook* L = &look[c];
                    L->base = gbBgTileBase(t, attr);
                    L->attr = attr;
                    int pal = gbCgb ? (attr & 7) * 4 : 0;
                    for (int q = 0; q < 4; q++) L->col[q] = gbOpaque(gbWorldColor(pal + q), alpha);
                }
            }
            int sy = y0 + j;
            bool skip = sy >= 0 && sy < GBH && !rowWhole[j] && !gbDrawWhole;
            uint32_t* out = dst + j * stride;
            uint8_t* bgIdx = gbBgIdx + j * w;
            for (int i = 0; i < w;) {
                if (skip && i >= fa && i < fb) {
                    i = fb;
                    continue;
                }
                int wx = ox + x0 + i, fx = wx & 7;
                const struct GbTileLook* L = &look[(wx >> 3) - firstTx];
                uint8_t attr = L->attr;
                uint32_t base = L->base + (uint32_t) ((attr & 0x40) ? 7 - fy : fy) * 2;
                unsigned lo = gbVram[base], hi = gbVram[base + 1];
                uint8_t prio = attr & 0x80;
                int n = 8 - fx < w - i ? 8 - fx : w - i;
                for (int k = 0; k < n; k++, i++) {
                    int bit = (attr & 0x20) ? fx + k : 7 - (fx + k);
                    int idx = (int) ((lo >> bit) & 1) | (int) (((hi >> bit) & 1) << 1);
                    out[i] = L->col[idx];
                    bgIdx[i] = (uint8_t) (idx | prio);
                }
            }
        }
    }
    if (!screen) memset(gbObjMask, 0, (size_t) w * (size_t) h);
    for (int j = 0; screen && j < h; j++) {
        int wy = oy + y0 + j, ty = wy >> 3, fy = wy & 7;
        int lastTx = 0x7FFFFFFF, t = 0;
        uint8_t attr = 0;
        uint32_t base = 0;
        for (int i = 0; i < w; i++) {
            int wx = ox + x0 + i, tx = wx >> 3;
            if (tx != lastTx) {
                lastTx = tx;
                t = gbTile(s, tx, ty);
                if (gbGen == 2) {
                  attr = gbAttrAt(s, tx, ty, t);
                  if (!gbPolished)
                    t &= 0x7F;
                  if (gbBgPal7) attr = (uint8_t) (attr | 7);
                } else {
                    attr = gbAttrSeen[t] ? gbTileAttr[t] : gbAttrDefault;
                }
                base = gbBgTileBase(t, attr);
            }
            int px = (attr & 0x20) ? 7 - (wx & 7) : wx & 7, py = (attr & 0x40) ? 7 - fy : fy;
            int idx = -1;
            uint8_t a = attr;
            int sx = x0 + i, sy = y0 + j;
            if (screen && sx >= 0 && sx < GBW && sy >= 0 && sy < GBH) {
                // The screen's own: the window where it covers the BG, the BG's text tiles.
                bool win = gbWinPart && sy >= gbWinY && sx >= gbWinX;
                int mx = win ? sx - gbWinX : gbSrcX + sx, my = win ? sy - gbWinY : gbSrcY + sy;
                int at = (win ? gbWinBase : gbMapBase) + ((my >> 3) & 31) * 32 + ((mx >> 3) & 31);
                int st = gbVram[at];
                uint8_t sa = gbCgb ? gbVram[0x2000 + at] : 0;
                if (win || !gbMapKey(st)) {
                    a = sa;
                    int fx = mx & 7, fyy = my & 7;
                    idx = gbTilePixel(gbBgTileBase(st, a), (a & 0x20) ? 7 - fx : fx, (a & 0x40) ? 7 - fyy : fyy);
                }
            }
            bool world = idx < 0;
            if (world) idx = gbTilePixel(base, px, py);
            dst[j * stride + i] = gbBgColor(a, idx, alpha, world);
            gbBgIdx[j * w + i] = (uint8_t) (idx | (a & 0x80));
            gbObjMask[j * w + i] = 0;
        }
    }
    // Objects, the first (lowest OAM index) on top as on a Color; one behind the BG (its priority bit, or the BG
    // tile's) shows only over BG colour 0. LCDC bit 0 off on a Color lets every object over the BG.
    for (int k = 0; k < gbNObjs; k++) {
        const struct GbObj* o = &gbObjs[k];
        if (o->x >= x0 + w || o->x + 8 <= x0 || o->y >= y0 + h || o->y + 8 <= y0) continue;
        uint32_t tb = (uint32_t) (o->tile & 0xFF) * 16 + ((gbCgb && (o->attr & 8)) ? 0x2000u : 0u);
        for (int yy = 0; yy < 8; yy++) {
            int j = o->y + yy - y0;
            if (j < 0 || j >= h) continue;
            // An 8x16 object's halves swap with a vertical flip.
            int row = (o->attr & 0x40) ? 7 - yy : yy;
            uint32_t tbase = tb;
            if ((gbLcdc & 0x04) && (o->attr & 0x40)) tbase ^= 16;
            for (int xx = 0; xx < 8; xx++) {
                int i = o->x + xx - x0;
                if (i < 0 || i >= w || gbObjMask[j * w + i]) continue;
                int idx = gbTilePixel(tbase, (o->attr & 0x20) ? 7 - xx : xx, row);
                if (gbObjectRomTiles[k]) {
                  int x = (o->attr & 0x20) ? 7 - xx : xx;
                  const uint8_t *tile = gbObjectRomTiles[k] + row * 2;
                  idx = ((tile[0] >> (7 - x)) & 1) | (((tile[1] >> (7 - x)) & 1) << 1);
                }
                if (!idx) continue;
                gbObjMask[j * w + i] = 1;
                uint8_t bg = gbBgIdx[j * w + i];
                bool behind = (o->attr & 0x80) || (gbCgb && (bg & 0x80));
                if (behind && (bg & 3) && (!gbCgb || (gbLcdc & 0x01))) continue;
                dst[j * stride + i] = gbObjColor((uint8_t) o->attr, idx, alpha);
                if (o->over && !screen && gbOnFrame(x0 + i, y0 + j)) gbOver[gbNOver++] = (uint32_t) (j * stride + i);
            }
        }
    }
}

// --- off the field: a bar in the screen's own background ------------------------------------------------------
//
// A menu screen, a battle, the title: nothing to rebuild past the edges, and Gen 1 / Gen 2 draw these on plain
// backgrounds, so the strips are that background, flat - per band of rows, the colour the screen's sides have there
// (white on Yellow's menus, battles and trainer card - its thin red border doesn't count -, black above Crystal's
// Pokégear and its light colour below, black in a fade to black). The GBA's glow spread from the edges looked smeared
// against them. OPTION, opened from the START menu, keeps the field's strips (the user's call, like SAVE's prompt).

#define GB_SIDE 32               // the bars' colour: the most common one in the outer 32 px each side ...
#define GB_BAND 32               // ... of the rows 32 above and below
#define GB_ROW_KINDS 8           // colours counted per row (a row's sides hold a few)

static uint32_t gbFillRow[GBH];
static bool gbFillSet;

/** Each row's bar colour (gbFillRow): the screen's sides around it, by bands. One row's own sides striped the bars
 * wherever an icon or a box touched an edge (the Pokégear's SWITCH button, flush with the right edge over its icons). */
static void gbBackgroundRows(const uint32_t* frame) {
    // Per row: its sides' colours (every other pixel of the outer 32 px, both sides), counted.
    static uint32_t col[GBH][GB_ROW_KINDS];
    static int cnt[GBH][GB_ROW_KINDS], kinds[GBH];
    for (int y = 0; y < GBH; y++) {
        kinds[y] = 0;
        for (int x = 0; x < GB_SIDE; x += 2)
            for (int e = 0; e < 2; e++) {
                uint32_t c = frame[y * GBW + (e ? GBW - 1 - x : x)] & 0x00FFFFFFu;
                int k = 0;
                while (k < kinds[y] && col[y][k] != c) k++;
                if (k == kinds[y]) {
                    if (k == GB_ROW_KINDS) continue;
                    col[y][k] = c;
                    cnt[y][k] = 0;
                    kinds[y]++;
                }
                cnt[y][k]++;
            }
    }
    for (int y = 0; y < GBH; y++) {
        uint32_t c[64];
        int n[64], m = 0, best = 0;
        int a = y - GB_BAND < 0 ? 0 : y - GB_BAND, b = y + GB_BAND >= GBH ? GBH - 1 : y + GB_BAND;
        for (int r = a; r <= b; r++)
            for (int i = 0; i < kinds[r]; i++) {
                int k = 0;
                while (k < m && c[k] != col[r][i]) k++;
                if (k == m) {
                    if (m == 64) continue;
                    c[m] = col[r][i];
                    n[m++] = 0;
                }
                n[k] += cnt[r][i];
            }
        for (int k = 1; k < m; k++) if (n[k] > n[best]) best = k;
        gbFillRow[y] = m ? c[best] : 0xFFFFFFu;
    }
    gbFillSet = true;
}

// The libretro core (PK_WIDE_GB_GLOW=1, libretro/CMakeLists.txt) asks for a glow instead of the bars, the one
// pk_wide.c gives a Game Boy Advance game. The app and the Linux host keep the bars.
#ifndef PK_WIDE_GB_GLOW
#define PK_WIDE_GB_GLOW 0
#endif

// Past the screen's edges, wherever the scene is not drawn (menus, rewind, fast-forward) the window is a glow spread from
// the frame's own edge pixels, the same one pk_wide.c gives a Game Boy Advance game: each pixel takes its colour from the
// nearest edge band, blurred over more of that edge the further out it is, and dimmed towards the window's edge.
#define GB_AMBIENT_BAND 12         // the game's edge columns the glow is spread from

static int32_t gbEdgeAccH[2][GBH][3], gbEdgeAccV[2][GBW][3];   // the edge bands' colour per row / column, x16, smoothed over frames
static int32_t gbPreH[2][GBH + 1][3], gbPreV[2][GBW + 1][3];   // their running sums (a blur is a difference)
static bool gbEdgeAccOk;

static void gbAmbientPrepare(const uint32_t* frame) {
    for (int side = 0; side < 2; side++) {
        int x0 = side ? GBW - GB_AMBIENT_BAND : 0, y0 = side ? GBH - GB_AMBIENT_BAND : 0;
        for (int c = 0; c < 3; c++) gbPreH[side][0][c] = gbPreV[side][0][c] = 0;
        for (int y = 0; y < GBH; y++) {
            int32_t sum[3] = { 0, 0, 0 };
            for (int x = x0; x < x0 + GB_AMBIENT_BAND; x++) {
                uint32_t v = frame[y * GBW + x];
                for (int c = 0; c < 3; c++) sum[c] += (v >> (8 * c)) & 0xFF;
            }
            for (int c = 0; c < 3; c++) {
                int32_t now = sum[c] * 16 / GB_AMBIENT_BAND;
                gbEdgeAccH[side][y][c] = gbEdgeAccOk ? (gbEdgeAccH[side][y][c] + now) / 2 : now;
                gbPreH[side][y + 1][c] = gbPreH[side][y][c] + gbEdgeAccH[side][y][c];
            }
        }
        for (int x = 0; x < GBW; x++) {
            int32_t sum[3] = { 0, 0, 0 };
            for (int y = y0; y < y0 + GB_AMBIENT_BAND; y++) {
                uint32_t v = frame[y * GBW + x];
                for (int c = 0; c < 3; c++) sum[c] += (v >> (8 * c)) & 0xFF;
            }
            for (int c = 0; c < 3; c++) {
                int32_t now = sum[c] * 16 / GB_AMBIENT_BAND;
                gbEdgeAccV[side][x][c] = gbEdgeAccOk ? (gbEdgeAccV[side][x][c] + now) / 2 : now;
                gbPreV[side][x + 1][c] = gbPreV[side][x][c] + gbEdgeAccV[side][x][c];
            }
        }
    }
    gbEdgeAccOk = true;
}

/** The glow at screen pixel (X, Y), off the frame; `reach` is how far the window goes past each edge (left, right, top,
 * bottom), where it is dimmest. */
static uint32_t gbGlowAt(const uint32_t* frame, int X, int Y, const int reach[4], uint32_t alpha) {
    int ox = X < 0 ? -X : X >= GBW ? X - GBW + 1 : 0;
    int oy = Y < 0 ? -Y : Y >= GBH ? Y - GBH + 1 : 0;
    bool across = ox >= oy;   // from the left / right edge, else the top / bottom one
    int side = across ? X >= GBW : Y >= GBH;
    int d = across ? ox : oy, len = across ? GBH : GBW;
    int at = across ? gbClamp(Y, 0, GBH - 1) : gbClamp(X, 0, GBW - 1);
    int32_t (*pre)[3] = across ? gbPreH[side] : gbPreV[side];
    uint32_t exact = across ? frame[at * GBW + (side ? GBW - 1 : 0)] : frame[(side ? GBH - 1 : 0) * GBW + at];
    int far = reach[across ? side : 2 + side];
    int r = 2 + d * 3 / 4;                                            // the glow spreads as it goes out
    int bright = 256 - 136 * (d - 1) / (far > 1 ? far - 1 : 1);       // 1.0 at the game's edge -> ~0.47 at the window's
    if (bright < 120) bright = 120;
    int seam = d >= 4 ? 256 : d * 64;                                 // the first pixels lean on the edge itself
    int lo = at - r < 0 ? 0 : at - r, hi = at + r >= len ? len - 1 : at + r;
    uint32_t v = 0;
    for (int c = 0; c < 3; c++) {
        int32_t blur = (pre[hi + 1][c] - pre[lo][c]) / (hi - lo + 1) / 16;
        int32_t e = (exact >> (8 * c)) & 0xFF;
        int32_t mixd = (e * (256 - seam) + blur * seam) >> 8;
        v |= (uint32_t) ((mixd * bright) >> 8) << (8 * c);
    }
    return v | alpha;
}

static inline uint32_t gbLerp(uint32_t a, uint32_t b, int t) {
    if (t <= 0) return a;
    if (t >= 256) return b;
    uint32_t rb = (((a & 0xFF00FF) * (uint32_t) (256 - t) + (b & 0xFF00FF) * (uint32_t) t) >> 8) & 0xFF00FF;
    uint32_t g = (((a & 0x00FF00) * (uint32_t) (256 - t) + (b & 0x00FF00) * (uint32_t) t) >> 8) & 0x00FF00;
    return (a & 0xFF000000) | rb | g;
}

static bool gbFaded(const uint32_t* frame) {
    int lo = 255, hi = 0;
    for (int y = 2; y < GBH; y += 6)
        for (int x = 3; x < GBW; x += 6) {
            uint32_t p = frame[y * GBW + x];
            int r = p & 0xFF, g = (p >> 8) & 0xFF, b = (p >> 16) & 0xFF;
            int mx = r > g ? (r > b ? r : b) : (g > b ? g : b), mn = r < g ? (r < b ? r : b) : (g < b ? g : b);
            if (mx > hi) hi = mx;
            if (mn < lo) lo = mn;
            if (hi > GB_FADE_LEVEL && lo < 255 - GB_FADE_LEVEL) return false;
        }
    return hi <= GB_FADE_LEVEL || lo >= 255 - GB_FADE_LEVEL;
}

// The whole frame one colour: a step of a palette fade (FLY's, a warp's), white or the time of day's lightest colour.
static bool gbFlat(const uint32_t* frame) {
    uint32_t c = frame[2 * GBW + 3] & 0x00FFFFFFu;
    for (int y = 2; y < GBH; y += 6)
        for (int x = 3; x < GBW; x += 6)
            if ((frame[y * GBW + x] & 0x00FFFFFFu) != c) return false;
    return true;
}

// --- the frame -----------------------------------------------------------------------------------------

static int gbSinceField = 1000;   // frames since the field (or a whole black / white frame) last showed
static bool gbMixSnap; // pk_wide_gb_snap
static int gbMix, gbLastScore = -1, gbLastMode = PK_WIDE_MODE_NONE, gbLastClose = 1, gbLastScene = PK_WIDE_SCENE_OFF;
static bool gbFromBattle;   // a battle since the field last matched: the field comes back at once
static void gbSlideReset(void);   // the battle slide's and the trainers' pictures' state (below)
static int gbLastBattle, gbLastMenu;   // AUTO ZOOM IN's per-screen rows

int pk_wide_gb_knows(uint32_t crc) {
  if (crc && crc == PC_WIDE_CRC)
    return 1;
  for (size_t i = 0; i < sizeof(GB_ROMS) / sizeof(GB_ROMS[0]); i++)
    if (GB_ROMS[i].crc == crc)
      return 1;
  return 0;
}

static int pk_wide_gb_configure_polished(const uint32_t addresses[GB_CONFIG], pk_wide_gb_decode_fn decode);

int pk_wide_gb_configure(uint32_t crc) {
    // Polished Crystal 3.2.3 (normal): its own structs and LZ, a profile of its own (pk_wide_gb_polished.inc)
    if (crc && crc == PC_WIDE_CRC) return pk_wide_gb_configure_polished(pcWideConfig, pcLz);
    gbCfg = NULL;
    for (size_t i = 0; i < sizeof(GB_ROMS) / sizeof(GB_ROMS[0]); i++)
        if (crc && GB_ROMS[i].crc == crc) {
            gbCfg = GB_ROMS[i].a;
            gbGen = GB_ROMS[i].gen;
        }
    gbPolished = false;
    gbBlocks256 = crc == GB_AMBROSIA_CRC || crc == GB_AMBROSIA_V3_2_0_CRC || crc == GB_AMBROSIA_V3_2_2_CRC || crc == GB_AMBROSIA_V3_2_2_ALT1_CRC;
    gbDecode = NULL;
    pcWideSpriteCacheReset();
    gbAttrBlockset = 0;
    memset(gbLz, 0, sizeof(gbLz));
    gbLzNext = 0;
    pk_wide_gb_reset();
    return gbCfg != NULL;
}

static int pk_wide_gb_configure_polished(const uint32_t addresses[GB_CONFIG], pk_wide_gb_decode_fn decode) {
    pk_wide_gb_configure(0);
    if (!addresses || !decode) return 0;
    gbCfg = addresses;
    gbGen = 2;
    gbPolished = true;
    gbDecode = decode;
    return 1;
}

void pk_wide_gb_snap(void) { gbMixSnap = true; }

static int gbInRunnerN;                        // gbInReadObjs
static int gbBoxBaseX = -1, gbBoxBaseY = -1;   // the last whole-tile scroll boxes were found at, unshaken (-1 none yet)

void pk_wide_gb_reset(void) {
    gbBoxBaseX = gbBoxBaseY = -1; // another game's or battle's scroll is no base for this one's boxes
    gbPrev = -1;
    gbLastWy = -1;
    gbSnaps[0].ok = gbSnaps[1].ok = gbGood.ok = false;
    gbMix = 0;
    gbMixSnap = false;
    gbRawView.w = 0;
    gbLastScore = -1;
    gbLastMode = PK_WIDE_MODE_NONE;
    gbLastClose = 1;
    gbLastScene = PK_WIDE_SCENE_OFF;
    gbLastBattle = gbLastMenu = 0;
    gbFromBattle = false;
    gbSlideReset();
    gbSinceField = 1000;
    gbFromStart = false;
    gbEdgeAccOk = false;
    gbFillSet = false;
    gbInRunnerN = 0;
    memoBest = -2;
    for (int i = 0; i < GB_GRIDS; i++) gbGrids[i].ok = false;
}

int pk_wide_gb_scene(void) { return gbLastScene; }
int pk_wide_gb_in_battle(void) { return gbLastBattle; }
int pk_wide_gb_in_menu(void) { return gbLastMenu; }
int pk_wide_gb_wants_close(void) { return gbLastClose; }
int pk_wide_gb_last_mode(void) { return gbLastMode; }
int pk_wide_gb_last_score(void) { return gbLastScore; }


/** How many of a sample of the frame's pixels the window shows drawn from row `wy` (WX `wx`, its map at gbWinBase). */
static int gbWinScore(const uint32_t* frame, int wy, int wx, int fromY) {
    uint32_t alpha = frame[0] & 0xFF000000u;
    int n = 0;
    gbVram = gbB->video.vram;
    for (int y = fromY; y < GBH; y += 3)
        for (int x = wx > 7 ? wx - 7 : 0; x < GBW; x += 5) {
            int sx = x - (wx - 7), sy = y - wy, at = gbWinBase + ((sy >> 3) & 31) * 32 + ((sx >> 3) & 31);
            uint8_t attr = gbCgb ? gbVram[0x2000 + at] : 0;
            int px = sx & 7, py = sy & 7;
            if (gbCgb && (attr & 0x20)) px = 7 - px;
            if (gbCgb && (attr & 0x40)) py = 7 - py;
            int idx = gbTilePixel(gbBgTileBase(gbVram[at], attr), px, py), i = gbCgb ? (attr & 7) * 4 + idx : idx;
            n += gbOpaque(gbLiveRaw(i), alpha) == frame[y * GBW + x];
        }
    return n;
}

/** The LCD registers the screen is read through (gbScreenTile). */
static void gbReadRegs(const uint32_t* frame) {
    gbLcdc = gbB->memory.io[GB_REG_LCDC];
    gbScx = gbB->memory.io[GB_REG_SCX];
    gbScy = gbB->memory.io[GB_REG_SCY];
    gbCgb = gbR->model >= GB_MODEL_CGB;
    int wy = gbB->memory.io[GB_REG_WY], wx = gbB->memory.io[GB_REG_WX];
    gbWinBase = (gbLcdc & 0x40) ? 0x1C00 : 0x1800;
    // A WY written while the screen is drawn moves the window from the next frame on (mGBA keeps it where it started),
    // and Gen 1's vertical shake writes it so: the register as the frame ends can be the next frame's. When it changed
    // since the last frame, the one the frame's own pixels match is the one it was drawn with.
    int regWy = wy;
    if (gbLastWy >= 0 && gbLastWy != wy && gbLastWy < GBH && wy < GBH && (gbLcdc & 0x80) && (gbLcdc & 0x20) && wx < GBW + 7) {
        int from = wy > gbLastWy ? wy : gbLastWy;
        if (gbWinScore(frame, gbLastWy, wx, from) > gbWinScore(frame, wy, wx, from)) wy = gbLastWy;
    }
    gbLastWy = regWy;
    bool window = (gbLcdc & 0x20) && wy < GBH && wx < GBW + 7;
    bool fullWindow = window && wy == 0 && wx <= 7;
    // Gen 1's battle is the window over the whole screen, and its screen shake (the foe's LEER, a hit) moves the window
    // right by WX 8..15 or down by WY 1..8 and back: read as the full window scrolled by that much (the strip it uncovers
    // is the only difference), so the boxes are found the way a shaken scroll's are (gbFindBoxes).
    int winShiftX = 0, winShiftY = 0;
    if (window && !fullWindow && wx >= 7 && wx <= 7 + 8 && wy <= 8 && (wx == 7 || wy == 0)) {
        winShiftX = wx - 7;
        winShiftY = wy;
        fullWindow = true;
    }
    gbMapBase = fullWindow ? gbWinBase : (gbLcdc & 0x08) ? 0x1C00 : 0x1800;
    gbSrcX = fullWindow ? (uint8_t) -winShiftX : gbScx;
    gbSrcY = fullWindow ? (uint8_t) -winShiftY : gbScy;
    gbWinPart = window && !fullWindow;
    gbWinX = wx - 7;
    gbWinY = wy;
}

/** Battles, laid out like a Game Boy Advance battle on the wide view (the user's pick, 2026-11-25): a box touching a side
 * of the screen (the message box, the FIGHT / PKMN menu, the move list) runs on into the margin, its corner a GBA-like
 * distance from the view's side and the frame's edge between; its text stays where the game put it. On the battle
 * screen the HUDs move apart too: the foe's name / level / HP to the left and half a tile down, yours to the right (Crystal's layout: the foe's
 * "HP:" tiles 0x60 0x61 at (2, 2), yours at (10, 9); Gen 1's the same places, its "HP:" one tile 0x71 - the party screen has them
 * elsewhere, so it stays as it is). Off the field outside battles (party, bag, Pokégear) the boxes touching a side do the same.
 * gbBoxRow: per row of the frame, bit 0 a box on the left edge, bit 1 on the right, bits 2 / 3 that side's tile a corner - found by the box border's tiles
 * ('┌' '│' '└' / '┐' '│' '┘', 0x79-0x7E in every Gen 1 / Gen 2 cart) in the screen's first and last columns. */
static uint8_t gbBoxRow[GBH];
// A screen shake scrolls the battle off whole tiles: Crystal's when the foe's move hits you (SCY -2 / +2 for half a
// second), Sweet Scent's (SCX the same), the foe's LEER / SCREECH and the like (SCX out to -6 / +6 and back). The boxes are
// then read from the screen at the whole-tile scroll they stand on (gbBoxTy / gbBoxTx tiles from the screen's own): frame
// row Y shows its tile row (Y + gbBoxDy) / 8, frame column X that screen's pixel column X + gbBoxDx; 0 when the scroll is
// on whole tiles. Which whole-tile scroll is the one that frames the boxes - the shake can take the scroll past half a tile
// either way - is found by trying the ones near it (gbFindBoxes), never assumed from the amplitude.
static int gbBoxDy, gbBoxDx, gbBoxTy, gbBoxTx;
#define GB_SHAKE_MAX 32                        // the farthest a shake is taken to reach from that scroll, in pixels
static bool gbHudFoe;           // the foe's HUD (tile rows 0-3, columns 0-11) moves left
static int8_t gbHudMine[5];     // your HUD (tile rows 7-11, from column 9) moves right: per row its first column, -1 none

#define GB_TILE 8
#define GB_HP_L 0x60            // Gen 2's "HP:" in the battle HUDs
#define GB_HP_R 0x61
#define GB1_HP 0x71             // Gen 1's "HP:", one tile
#define GB1_BAR_L 0x62          // ... the HP bar's left end
#define GB1_BAR_FOE_R 0x6C      // ... its right end on the foe's HUD
#define GB1_BAR_MINE_R 0x6D     // ... and on yours
#define GB1_BRACKET_R 0x77      // your HUD's bracket, its right end (column 18)
#define GB_FOE_ROWS 32          // the foe's HUD: tile rows 0-3 ...
#define GB_FOE_COLS 96          // ... columns 0-11
#define GB_FOE_DROP 4           // ... moved down half a tile, off the top edge (a back picture can start at row 40)

static bool gbBorderTile(int t) { return t >= 0x79 && t <= 0x7E; }

/** The screen's tile (i, j) at the boxes' whole-tile scroll (gbBoxTy, gbBoxTx): gbScreen's, or one past its rows / columns. */
static int gbBoxTile(int j, int i) {
    int r = j + gbBoxTy, c = i + gbBoxTx;
    return r >= 0 && r < 18 && c >= 0 && c < 20 ? gbScreen[r][c] : gbScreenTile(c, r, NULL);
}

static int gbBoxPxY;   // the frame row gbBoxPx reads (gbBattleLayout sets it per row)

/** Pixel A of a row of gbBoxTile's screen in the frame's row f. Past the frame's sides (a shake has moved a box's edge
 * tile partly off the screen) it is drawn from the tile itself, its corner kept whole; else the frame's own pixel. */
static inline uint32_t gbBoxPx(const uint32_t* f, int A) {
    int X = A - gbBoxDx;
    if (X >= 0 && X < GBW) return f[X];
    if (!(gbLcdc & 0x80) || gbWinPart) return f[X < 0 ? 0 : GBW - 1];
    int sx = (gbSrcX & 7) + X, sy = (gbSrcY & 7) + gbBoxPxY;
    uint8_t attr = 0;
    gbVram = gbB->video.vram;
    int t = gbScreenTile(sx >> 3, sy >> 3, &attr) & 0xFF;
    int px = sx & 7, py = sy & 7;
    if (gbCgb && (attr & 0x20)) px = 7 - px;
    if (gbCgb && (attr & 0x40)) py = 7 - py;
    int idx = gbTilePixel(gbBgTileBase(t, attr), px, py), i = gbCgb ? (attr & 7) * 4 + idx : idx;
    return gbOpaque(gbLiveRaw(i), f[0] & 0xFF000000u);
}

/** Frame row Y's tile row in gbBoxTile's screen, -1 / 18 above / below it. */
static int gbBoxTileRow(int Y) {
    int y = Y + gbBoxDy;
    return y < 0 ? -1 : y / GB_TILE;
}

static int gbmHidden;   // HIDE BATTLE MENU (below): 320 = the move list's frame replaced by the kept action menu's

static void gbFindBoxes(bool offField) {
    memset(gbBoxRow, 0, sizeof(gbBoxRow));
    gbHudFoe = false;
    for (int j = 0; j < 5; j++) gbHudMine[j] = -1;
    int fy = gbSrcY & 7, fx = gbSrcX & 7;
    // The nearest whole tile first (and with nothing to go by, it stays): the scroll's own fine part, rounded.
    gbBoxDy = fy > 4 ? fy - 8 : fy;
    gbBoxDx = fx > 4 ? fx - 8 : fx;
    gbBoxTy = (fy - gbBoxDy) / 8;
    gbBoxTx = (fx - gbBoxDx) / 8;
    if (!offField || !(gbLcdc & 0x80)) return;
    // The whole-tile scrolls to try: the last one boxes stood on unshaken (a battle's 0), then the scroll rounded down and up
    // each way. The one that puts the most box sides on the screen's edge columns is where the boxes are: a LEER's +5 is the
    // battle shaken right, not the next tile shaken back (rounded to the nearest, its boxes' sides were a column off and
    // the layout fell back to the plain picture for those frames).
    int bx[3] = { gbBoxBaseX, gbSrcX - fx + (fx > 4 ? 8 : 0), gbSrcX - fx + (fx > 4 ? 0 : 8) };
    int by[3] = { gbBoxBaseY, gbSrcY - fy + (fy > 4 ? 8 : 0), gbSrcY - fy + (fy > 4 ? 0 : 8) };
    uint8_t rowBits[18];
    int best = 0, bestDx = gbBoxDx, bestDy = gbBoxDy; // only a scroll with a box side on the edges moves it
    for (int a = 0; a < 3; a++) {
        if (by[a] < 0) continue;
        for (int b = 0; b < 3; b++) {
            if (bx[b] < 0) continue;
            int dy = (int8_t) (uint8_t) (gbSrcY - by[a]), dx = (int8_t) (uint8_t) (gbSrcX - bx[b]);
            if (dy < -GB_SHAKE_MAX || dy > GB_SHAKE_MAX || dx < -GB_SHAKE_MAX || dx > GB_SHAKE_MAX) continue;
            gbBoxTy = (fy - dy) / 8;
            gbBoxTx = (fx - dx) / 8;
            int found = 0;
            for (int j = 0; j < 18; j++) {
                int l = gbBoxTile(j, 0), r = gbBoxTile(j, 19);
                found += (l == 0x79 || l == 0x7C || l == 0x7D) + (r == 0x7B || r == 0x7C || r == 0x7E);
            }
            if (found > best) { best = found; bestDx = dx; bestDy = dy; }
        }
    }
    gbBoxDy = bestDy;
    gbBoxDx = bestDx;
    gbBoxTy = (fy - gbBoxDy) / 8;
    gbBoxTx = (fx - gbBoxDx) / 8;
    if (best > 0 && fx == 0 && fy == 0) { gbBoxBaseX = gbSrcX; gbBoxBaseY = gbSrcY; }
    for (int j = 0; j < 18; j++) {
        int l = gbBoxTile(j, 0), r = gbBoxTile(j, 19);
        rowBits[j] = (uint8_t) ((l == 0x79 || l == 0x7C || l == 0x7D) | (r == 0x7B || r == 0x7C || r == 0x7E) << 1
                                | (l == 0x79 || l == 0x7D) << 2 | (r == 0x7B || r == 0x7E) << 3);
    }
    // HIDE BATTLE MENU over the move list: the frame shows the kept action menu, whose rows 8-11 have no TYPE box.
    bool keptFrame = gbmHidden == 320;
    if (keptFrame) for (int j = 8; j <= 11; j++) rowBits[j] = 0;
    for (int Y = 0; Y < GBH; Y++) {
        int j = gbBoxTileRow(Y);
        gbBoxRow[Y] = j >= 0 && j < 18 ? rowBits[j] : 0;
    }
    bool mine;
    if (gbGen == 2) {
        gbHudFoe = gbBoxTile(2, 2) == GB_HP_L && gbBoxTile(2, 3) == GB_HP_R;
        mine = gbBoxTile(9, 11) == GB_HP_R;
    } else {
        // Gen 1: "HP:" is one tile (0x71) before the bar's left end (0x62), the bar's right ends 0x6C (the foe's) / 0x6D
        // (yours, its numbers under it and the bracket's end 0x77 at column 18). The move list's TYPE box covers your
        // "HP:", so yours goes by the bar's right end and the bracket.
        gbHudFoe = gbBoxTile(2, 2) == GB1_HP && gbBoxTile(2, 3) == GB1_BAR_L && gbBoxTile(2, 10) == GB1_BAR_FOE_R;
        mine = gbBoxTile(9, 18) == GB1_BAR_MINE_R && gbBoxTile(11, 18) == GB1_BRACKET_R;
    }
    if (mine) {
        // The move list's TYPE box covers its left part (tile rows 8-12 up to column 10): only what is right of it moves.
        for (int j = 0; j < 5; j++) {
            int from = 9;
            for (int i = 9; i < 20 && !keptFrame; i++) if (gbBorderTile(gbBoxTile(7 + j, i))) from = i + 1;
            gbHudMine[j] = (int8_t) (from < 20 ? from : -1);
        }
    }
}

static bool gbEnding(uint32_t* out, struct PkWideView v, uint32_t alpha);
static int gbIntroFound(void);
static void gbIntro(int kind, uint32_t* out, struct PkWideView v, uint32_t alpha);

/** A battle's opening slide: the game brings the foe in from the left and your trainer from the right by scrolling
 * their lines of the BG (SCX per line, back to 0 as they arrive). Drawn as the game does, they came out of the frame's
 * edges in the middle of the view. Each such line is drawn from the BG map here, unwrapped (map columns 0-159 are the
 * picture, everything else the bars' colour) and scrolled further by the margin on its way in, so a picture starts
 * past the view's side and arrives where and when the game's does. The way a line moves tells its side: the scroll
 * runs down to 0 from the left, up to 256 from the right. A shake (a move's, up to 6 px) is left alone. The sprites a
 * picture is partly made of (the top of your trainer's) go with its side. Nothing waits: the pictures only move faster. */
#define GB_SLIDE_MIN 12
static uint8_t gbSlidePrev[GBH];
static int8_t gbSlideDir[GBH];
static int gbSlideFrom[2];   // the slide's largest scroll so far, coming from the left / right; 0 none running

static uint8_t gbSlideObjX[40];

static void gbBattleSlide(const uint32_t* frame, uint32_t* out, struct PkWideView v, uint32_t alpha) {
    // Only before the battle's HUDs are up: a move's effect that scrolls lines (a wave) is left as the game draws it.
    bool hud = gbHudFoe;
    for (int t = 0; t < 5; t++) hud = hud || gbHudMine[t] >= 0;
    bool on = !hud && (gbLcdc & 0x80) && (gbCgb || (gbLcdc & 0x01));
    int base = (gbLcdc & 0x08) ? 0x1C00 : 0x1800, any = 0;
    int val[GBH];
    for (int Y = 0; Y < GBH; Y++) {
        uint8_t raw = gbLineScx[Y];
        int d = (int8_t) (uint8_t) (raw - gbSlidePrev[Y]);
        gbSlidePrev[Y] = raw;
        val[Y] = 0;
        if (!on || ((int8_t) raw > -GB_SLIDE_MIN && (int8_t) raw < GB_SLIDE_MIN) || (gbWinPart && Y >= gbWinY)) {
            gbSlideDir[Y] = 0;
            continue;
        }
        if (d < 0) gbSlideDir[Y] = 1;
        else if (d > 0) gbSlideDir[Y] = -1;
        if (!gbSlideDir[Y]) continue;
        val[Y] = gbSlideDir[Y] > 0 ? raw : raw - 256;
        int k = gbSlideDir[Y] > 0 ? 0 : 1, m = val[Y] > 0 ? val[Y] : -val[Y];
        if (m > gbSlideFrom[k]) gbSlideFrom[k] = m;
        any = 1;
    }
    // The sprites a picture is partly made of (the top of your trainer's: it reaches into the foe's lines), told by how
    // they move this frame, before the lines are drawn over: each goes with its side, as far again as that side's lines.
    int tall = (gbLcdc & 0x04) ? 16 : 8;
    int8_t objSide[40];
    for (int i = 0; i < 40; i++) {
        const uint8_t* o = &gbB->video.oam.raw[i * 4];
        int d = (int) o[1] - gbSlideObjX[i];
        // A step of a few pixels: the slide's. A jump is an entry put somewhere else (a sprite of the screen before).
        objSide[i] = !any || !(gbLcdc & 0x02) || !d || d > 8 || d < -8 ? -1 : d > 0 ? 0 : 1;
        gbSlideObjX[i] = o[1];
    }
    if (!any) {
        gbSlideFrom[0] = gbSlideFrom[1] = 0;
        return;
    }
    int margin[2] = { -v.x, v.x + v.w - GBW }, ext[2] = { 0, 0 };
    bool has[2] = { false, false };   // a side's sprites go only with lines of that side in this frame
    for (int Y = 0; Y < GBH; Y++)
        if (val[Y]) {
            int k = val[Y] > 0 ? 0 : 1, from = gbSlideFrom[k], m = margin[k] > 0 ? margin[k] : 0;
            ext[k] = (from ? val[Y] * (from + m) / from : val[Y]) - val[Y];
            has[k] = true;
        }
    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j;
        if (Y < 0 || Y >= GBH || !val[Y]) continue;
        int k = val[Y] > 0 ? 0 : 1, from = gbSlideFrom[k], m = margin[k] > 0 ? margin[k] : 0;
        int eff = from ? val[Y] * (from + m) / from : val[Y];
        int my = (Y + gbLineScy[Y]) & 255;
        uint32_t fill = gbFillRow[Y] | alpha;
        for (int i = 0; i < v.w; i++) {
            int u = v.x + i + eff;
            if (u < 0 || u >= GBW) {
                out[j * v.w + i] = fill;
                continue;
            }
            int at = base + (my >> 3) * 32 + (u >> 3);
            uint8_t attr = gbCgb ? gbVram[0x2000 + at] : 0;
            int px = u & 7, py = my & 7;
            if (attr & 0x20) px = 7 - px;
            if (attr & 0x40) py = 7 - py;
            int idx = gbTilePixel(gbBgTileBase(gbVram[at], attr), px, py);
            out[j * v.w + i] = gbOpaque(gbLiveRaw(gbCgb ? (attr & 7) * 4 + idx : idx), alpha);
        }
    }
    // Drawn from VRAM, not from the frame: a sprite still past the frame's edge has to show in the margin too. The first
    // entry over the later ones, as the hardware draws them.
    for (int e = 39; e >= 0; e--) {
        if (objSide[e] < 0 || !has[objSide[e]]) continue;
        const uint8_t* o = &gbB->video.oam.raw[e * 4];
        int y0 = o[0] - 16, x0 = o[1] - 8, k = objSide[e];
        uint8_t attr = o[3];
        for (int r = 0; r < tall; r++) {
            int Y = y0 + r, j = Y - v.y;
            if (Y < 0 || Y >= GBH || !val[Y] || j < 0 || j >= v.h) continue;
            int row = (attr & 0x40) ? tall - 1 - r : r;
            int t = tall == 16 ? (o[2] & 0xFE) + (row >> 3) : o[2];
            uint32_t base = (uint32_t) t * 16 + ((gbCgb && (attr & 8)) ? 0x2000u : 0u);
            for (int xx = 0; xx < 8; xx++) {
                int i = x0 + xx - ext[k] - v.x;
                if (i < 0 || i >= v.w) continue;
                int idx = gbTilePixel(base, (attr & 0x20) ? 7 - xx : xx, row & 7);
                if (!idx) continue;
                int pi = 0x20 + (gbCgb ? (attr & 7) * 4 : ((attr >> 4) & 1) * 4) + idx;
                out[j * v.w + i] = gbOpaque(gbLiveRaw(pi), alpha);
            }
        }
    }
}

/** Your HUD is up: on from your first Pokémon to the battle's end, but while your own move runs. */
static bool gbMineUp(void) {
    for (int t = 0; t < 5; t++) if (gbHudMine[t] >= 0) return true;
    return false;
}

/** Your trainer leaving at a battle's start: the game redraws the picture a tile further left each step (no scroll), so
 * what passes the frame's left edge is gone and it vanished there, in the middle of the view. The picture as it stood is
 * kept (gbOutSnap) and, while the frame shows it moved left by whole tiles, drawn from that copy instead, moved further
 * by the margin so it leaves the view on the frame the game's leaves the screen. Only before your HUD is up (a move
 * that shifts your Pokémon's picture is left as the game draws it). */
#define GB_OUT_Y0 32              // under the foe's HUD (its line does not move)
#define GB_OUT_Y1 96
#define GB_OUT_X1 72              // left of your HUD's line
static uint32_t gbOutSnap[GBH * GBW];
static bool gbOutHave, gbOutGoing;   // a copy; the picture is leaving (the copy frozen as it stood)

static void gbPicOut(const uint32_t* frame, uint32_t* out, struct PkWideView v, uint32_t alpha) {
    if (gbMineUp() || !(gbLcdc & 0x80)) {
        gbOutHave = gbOutGoing = false;
        return;
    }
    // The picture's columns in the copy (anything not the bars' colour of its line).
    int cr = 0;
    bool content = false, now = false;
    for (int Y = GB_OUT_Y0; Y < GB_OUT_Y1; Y++) {
        uint32_t fill = gbFillRow[Y] | alpha;
        for (int X = 0; X < GB_OUT_X1; X++) {
            if (gbOutHave && gbOutSnap[Y * GBW + X] != fill) {
                content = true;
                if (X + 1 > cr) cr = X + 1;
            }
            if (frame[Y * GBW + X] != fill) now = true;
        }
    }
    // How far the frame shows the copy moved left, in whole tiles (a step, then a few frames as it is: the copy stays as
    // the picture stood until it has gone). Before it goes, only a step counts.
    int dx = -1;
    if (gbOutHave && content && now)
        for (int d = gbOutGoing ? 0 : GB_TILE; d <= cr && dx < 0; d += GB_TILE) {
            bool ok = true;
            for (int Y = GB_OUT_Y0; Y < GB_OUT_Y1 && ok; Y++) {
                uint32_t fill = gbFillRow[Y] | alpha;
                for (int X = 0; X < GB_OUT_X1 && ok; X++)
                    ok = frame[Y * GBW + X] == (X + d < GB_OUT_X1 ? gbOutSnap[Y * GBW + X + d] : fill);
            }
            if (ok) dx = d;
        }
    if (dx < 0 || (dx == 0 && !gbOutGoing)) {   // at rest, something else, or gone: the copy follows the frame
        for (int Y = GB_OUT_Y0; Y < GB_OUT_Y1; Y++)
            memcpy(&gbOutSnap[Y * GBW], &frame[Y * GBW], GB_OUT_X1 * sizeof(uint32_t));
        gbOutHave = true;
        gbOutGoing = false;
        return;
    }
    gbOutGoing = true;
    if (!dx) return;
    int m = -v.x > 0 ? -v.x : 0, eff = dx * (cr + m) / cr;
    for (int Y = GB_OUT_Y0; Y < GB_OUT_Y1; Y++) {
        int j = Y - v.y;
        if (j < 0 || j >= v.h) continue;
        uint32_t fill = gbFillRow[Y] | alpha;
        bool any = false;
        for (int X = 0; X < GB_OUT_X1 && !any; X++) any = gbOutSnap[Y * GBW + X] != fill;
        if (!any) continue;
        for (int X = v.x; X < GB_OUT_X1; X++) {
            int i = X - v.x;
            if (i >= 0 && i < v.w) out[j * v.w + i] = fill;
        }
        for (int X = 0; X < GB_OUT_X1; X++) {
            uint32_t c = gbOutSnap[Y * GBW + X];
            int i = X - eff - v.x;
            if (c != fill && i >= 0 && i < v.w) out[j * v.w + i] = c;
        }
    }
}

/** The foe trainer leaving to the right at a trainer battle's start, as gbPicOut does for yours: the game redraws the
 * picture a tile further right each step and it vanished at the frame's right edge. Both generations redraw a step over
 * two frames (some tile rows, then the rest), so each tile row is matched on its own and the whole copy drawn at the
 * furthest (a row already off the screen matches no further than the picture went). Only before either HUD is up: the
 * foe's is off too while the foe's own move runs, and one that redraws its picture (GROWTH, CURSE, SPIKES, RAPID SPIN)
 * read as a trainer leaving and the foe was gone for a moment. */
#define GB_FOE_Y1 56              // the picture's seven tile rows
#define GB_FOE_X0 96              // right of the foe's HUD
static uint32_t gbFoeSnap[GB_FOE_Y1 * GBW];
static bool gbFoeHave, gbFoeGoing;

static void gbFoeOut(const uint32_t* frame, uint32_t* out, struct PkWideView v, uint32_t alpha) {
    if (gbHudFoe || gbMineUp() || !(gbLcdc & 0x80)) {
        gbFoeHave = gbFoeGoing = false;
        return;
    }
    // The picture's leftmost and rightmost columns in the copy, and whether the frame still shows any of it.
    int c0 = GBW, c1 = 0;
    bool now = false;
    for (int Y = 0; Y < GB_FOE_Y1; Y++) {
        uint32_t fill = gbFillRow[Y] | alpha;
        for (int X = GB_FOE_X0; X < GBW; X++) {
            if (gbFoeHave && gbFoeSnap[Y * GBW + X] != fill) {
                if (X < c0) c0 = X;
                if (X + 1 > c1) c1 = X + 1;
            }
            if (frame[Y * GBW + X] != fill) now = true;
        }
    }
    // How far the frame shows each tile row of the copy moved right, in whole tiles (-1: not the copy).
    int dr[GB_FOE_Y1 / GB_TILE], most = 0;
    // At rest the picture keeps the screen's last tile column free (a flash or a wipe's band reaches the edge).
    bool ok = gbFoeHave && c0 < GBW && now && (gbFoeGoing || c1 <= GBW - GB_TILE);
    for (int r = 0; r < GB_FOE_Y1 / GB_TILE && ok; r++) {
        dr[r] = -1;
        for (int d = 0; d <= GBW - GB_FOE_X0 && dr[r] < 0; d += GB_TILE) {
            bool same = true;
            for (int Y = r * GB_TILE; Y < (r + 1) * GB_TILE && same; Y++) {
                uint32_t fill = gbFillRow[Y] | alpha;
                for (int X = GB_FOE_X0; X < GBW && same; X++)
                    same = frame[Y * GBW + X] == (X - d >= GB_FOE_X0 ? gbFoeSnap[Y * GBW + X - d] : fill);
            }
            if (same) dr[r] = d;
        }
        if (dr[r] < 0) ok = false;
        else if (dr[r] > most) most = dr[r];
    }
    if (!ok || (!most && !gbFoeGoing)) {   // at rest, something else, or gone: the copy follows the frame
        for (int Y = 0; Y < GB_FOE_Y1; Y++)
            memcpy(&gbFoeSnap[Y * GBW], &frame[Y * GBW], GBW * sizeof(uint32_t));
        gbFoeHave = true;
        gbFoeGoing = false;
        return;
    }
    gbFoeGoing = true;
    if (!most) return;
    // Scaled so the picture leaves the view's right side on the frame the game's leaves the screen.
    int len = GBW - c0, m = v.x + v.w - GBW > 0 ? v.x + v.w - GBW : 0;
    for (int Y = 0; Y < GB_FOE_Y1; Y++) {
        int j = Y - v.y;
        if (j < 0 || j >= v.h) continue;
        int eff = most * (len + m) / len;
        uint32_t fill = gbFillRow[Y] | alpha;
        bool any = false;
        for (int X = GB_FOE_X0; X < GBW && !any; X++) any = gbFoeSnap[Y * GBW + X] != fill;
        if (!any) continue;
        for (int i = GB_FOE_X0 - v.x; i < v.w; i++)
            if (i >= 0) out[j * v.w + i] = fill;
        for (int X = GB_FOE_X0; X < GBW; X++) {
            uint32_t c = gbFoeSnap[Y * GBW + X];
            int i = X + eff - v.x;
            if (c != fill && i >= 0 && i < v.w) out[j * v.w + i] = c;
        }
    }
}

/** The foe trainer coming back after a won trainer battle (Gen 2): the game places the picture a tile column further
 * left each step from the screen's last column (only the columns already on the screen are in the BG map), so it came
 * out of the frame's right edge in the middle of the view. The picture is the game's PlaceGraphic layout, its tiles
 * numbered down each column then across (base + row + 7 * column): from the column on the screen the rest is known, and
 * the whole picture is drawn from VRAM, coming from past the view's right side and arriving where and when the game's
 * does. Told from your trainer's way out by its direction (the picture's first column moving left, or showing up in
 * the last column). Only before the foe's HUD is up. */
#define GB_IN_COL0 12             // the picture's place, tile columns 12-18
static int gbFoeInPrev = -1;
static bool gbFoeComing;

/** A new game or a reset: none of the last game's scrolls, copies or pictures carried over. */
static void gbSlideReset(void) {
    memset(gbSlidePrev, 0, sizeof gbSlidePrev);
    memset(gbSlideDir, 0, sizeof gbSlideDir);
    memset(gbSlideObjX, 0, sizeof gbSlideObjX);
    gbSlideFrom[0] = gbSlideFrom[1] = 0;
    gbOutHave = gbOutGoing = false;
    gbFoeHave = gbFoeGoing = false;
    gbFoeInPrev = -1;
    gbFoeComing = false;
}

static void gbFoeIn(uint32_t* out, struct PkWideView v, uint32_t alpha) {
    if (gbHudFoe || !(gbLcdc & 0x80) || (!gbCgb && !(gbLcdc & 0x01))) {
        gbFoeInPrev = -1;
        gbFoeComing = false;
        return;
    }
    for (int Y = 0; Y < 7 * GB_TILE; Y++)
        if (gbLineScx[Y] || gbLineScy[Y]) {   // a scroll (the opening slide, a shake): not this
            gbFoeInPrev = -1;
            gbFoeComing = false;
            return;
        }
    gbVram = gbB->video.vram;
    int map = (gbLcdc & 0x08) ? 0x1C00 : 0x1800;
    // Each tile row's first picture column: base + row there, base + row + 7 * k in the k columns after it.
    int c0 = GBW / GB_TILE, rows = 0, base = -1;
    for (int r = 0; r < 7; r++) {
        for (int c = GB_IN_COL0; c < GBW / GB_TILE; c++) {
            int id = gbVram[map + r * 32 + c];
            int b = (id - r) & 0xFF;
            if (base >= 0 && b != base) continue;
            bool ok = true;
            for (int k = 1; k < 7 && c + k < GBW / GB_TILE && ok; k++)
                ok = gbVram[map + r * 32 + c + k] == ((b + r + 7 * k) & 0xFF);
            if (!ok) continue;
            // Column 0 of the picture: nothing of it before (the blank tile there).
            if (c > GB_IN_COL0 && gbVram[map + r * 32 + c - 1] == ((b + r - 7) & 0xFF)) continue;
            if (base < 0) base = b;
            if (c < c0) c0 = c;
            rows++;
            break;
        }
    }
    if (rows < 4) {
        gbFoeInPrev = -1;
        gbFoeComing = false;
        return;
    }
    gbFoeComing = (gbFoeInPrev < 0 && c0 == GBW / GB_TILE - 1) || (gbFoeInPrev >= 0 && c0 < gbFoeInPrev) ||
                  (gbFoeComing && c0 == gbFoeInPrev);
    gbFoeInPrev = c0;
    if (!gbFoeComing || c0 <= GB_IN_COL0) return;
    int rest = GB_IN_COL0 * GB_TILE, len = GBW - rest, m = v.x + v.w - GBW > 0 ? v.x + v.w - GBW : 0;
    int x0 = rest + (c0 * GB_TILE - rest) * (len + m) / len;
    for (int Y = 0; Y < 7 * GB_TILE; Y++) {
        int j = Y - v.y;
        if (j < 0 || j >= v.h) continue;
        uint32_t fill = gbFillRow[Y] | alpha;
        for (int i = rest - v.x; i < v.w; i++)
            if (i >= 0) out[j * v.w + i] = fill;
        int r = Y / GB_TILE;
        // The row's palette and bank from its first column on the screen (the rest aren't in the map yet).
        int at = -1;
        for (int c = GB_IN_COL0; c < GBW / GB_TILE && at < 0; c++)
            if (gbVram[map + r * 32 + c] == ((base + r) & 0xFF)) at = map + r * 32 + c;
        if (at < 0) continue;
        uint8_t attr = gbCgb ? gbVram[0x2000 + at] : 0;
        for (int k = 0; k < 7; k++) {
            int id = (base + r + 7 * k) & 0xFF;
            for (int px = 0; px < GB_TILE; px++) {
                int i = x0 + k * GB_TILE + px - v.x;
                if (i < 0 || i >= v.w) continue;
                int tx = (attr & 0x20) ? 7 - px : px, ty = (attr & 0x40) ? 7 - (Y & 7) : (Y & 7);
                int idx = gbTilePixel(gbBgTileBase(id, attr), tx, ty);
                out[j * v.w + i] = gbOpaque(gbLiveRaw(gbCgb ? (attr & 7) * 4 + idx : idx), alpha);
            }
        }
    }
}

// A battle's sprites (a thrown ball, a move's animation, the smoke a Pokémon comes out of) are not the HUDs': they stay
// where the game drew them while a HUD under them moves out. gbSprite: per frame pixel, a sprite shows there - an OAM
// object covers it and it isn't the colour the BG has there. The moved HUD takes the BG's own pixel for those.
static uint8_t gbSprite[GBH * GBW];
static bool gbSpriteAny;

/** How far line Y's own scroll is from the frame's: a move that makes the picture wobble (a WATER GUN, a CONFUSION) scrolls
 * each line apart, so a HUD's last row can show a line or two past its own place. 0 under a window, which doesn't wobble. */
static inline int gbLineOff(int Y) {
    int d = gbSrcY == gbScy && !(gbWinPart && Y >= gbWinY) ? (int8_t) (uint8_t) (gbLineScy[Y] - gbScy) : 0;
    return d < -GB_SHAKE_MAX || d > GB_SHAKE_MAX ? 0 : d;
}

/** The BG's (or the window's) pixel at frame (X, Y), as the registers and VRAM have it now. */
static uint32_t gbBgPx(int X, int Y, uint32_t alpha) {
    bool win = gbWinPart && Y >= gbWinY && X >= gbWinX;
    int mx = win ? X - gbWinX : gbSrcX + X, my = win ? Y - gbWinY : gbSrcY + Y + gbLineOff(Y);
    int at = (win ? gbWinBase : gbMapBase) + ((my >> 3) & 31) * 32 + ((mx >> 3) & 31);
    uint8_t attr = gbCgb ? gbVram[0x2000 + at] : 0;
    int px = mx & 7, py = my & 7;
    if (attr & 0x20) px = 7 - px;
    if (attr & 0x40) py = 7 - py;
    int idx = gbTilePixel(gbBgTileBase(gbVram[at], attr), px, py);
    return gbOpaque(gbLiveRaw(gbCgb ? (attr & 7) * 4 + idx : idx), alpha);
}

static void gbFindSprites(const uint32_t* frame) {
    gbSpriteAny = false;
    // The screen and its sprites on, and a BG to tell them from (a Game Boy's BG switched off is blank).
    if ((gbLcdc & 0x82) != 0x82 || (!gbCgb && !(gbLcdc & 0x01))) return;
    uint32_t alpha = frame[0] & 0xFF000000u;
    int tall = (gbLcdc & 0x04) ? 16 : 8;
    gbVram = gbB->video.vram;
    memset(gbSprite, 0, sizeof gbSprite);
    for (int i = 0; i < 40; i++) {
        const uint8_t* o = &gbB->video.oam.raw[i * 4];
        int y0 = o[0] - 16, x0 = o[1] - 8;
        if (y0 >= GBH || y0 + tall <= 0 || x0 >= GBW || x0 + 8 <= 0) continue;
        for (int Y = y0 < 0 ? 0 : y0; Y < y0 + tall && Y < GBH; Y++)
            for (int X = x0 < 0 ? 0 : x0; X < x0 + 8 && X < GBW; X++) {
                if (gbSprite[Y * GBW + X] || frame[Y * GBW + X] == gbBgPx(X, Y, alpha)) continue;
                gbSpriteAny = true;
                gbSprite[Y * GBW + X] = 1;
            }
    }
}

/** A HUD's pixel to move: the frame's, or under a sprite the BG's own. */
static inline uint32_t gbHudPx(const uint32_t* frame, int X, int Y) {
    return gbSpriteAny && gbSprite[Y * GBW + X] ? gbBgPx(X, Y, frame[0] & 0xFF000000u) : frame[Y * GBW + X];
}

/** Moves a piece of the frame's row Y (columns [a, b)) by dx in the view's row, the bars' colour where it was. */
static void gbShiftRun(const uint32_t* frame, int Y, uint32_t* row, struct PkWideView v, int a, int b, int dx, uint32_t fill) {
    for (int X = a; X < b; X++) if (X - v.x >= 0 && X - v.x < v.w) row[X - v.x] = fill;
    for (int X = a; X < b; X++) if (X + dx - v.x >= 0 && X + dx - v.x < v.w) row[X + dx - v.x] = gbHudPx(frame, X, Y);
}

/** Whether frame line Y shows a row of the foe's HUD. */
static inline bool gbFoeHudLine(int Y) {
    int r = Y + gbBoxDy + gbLineOff(Y);
    return r >= 0 && r < GB_FOE_ROWS;
}

static void gbBattleLayout(const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    int left = -v.x, right = v.x + v.w - GBW;   // the margins, in pixels
    int inset = v.w * 11 / 128;                 // a box's corner from the view's side (FireRed's ~8.6%)
    int shift = v.w * 3 / 32;                   // how far the HUDs move out
    int foeShift = shift < left ? shift : left, myShift = shift < right ? shift : right;
    uint32_t alpha = frame[0] & 0xFF000000u;
    bool hudMoves = gbHudFoe && foeShift > 0;
    for (int t = 0; t < 5 && myShift > 0; t++) hudMoves = hudMoves || gbHudMine[t] >= 0;
    gbSpriteAny = false;
    if (hudMoves) gbFindSprites(frame);
    if (gbHudFoe && foeShift > 0) {
        // The foe's HUD, out to the left and a tile down from the top edge (over the frame's empty rows 32-39 there).
        // In a shake its rows are gbBoxDy off and it shakes along; in a wobble each line goes by its own (gbLineOff).
        int x0 = -gbBoxDx, y1 = GB_FOE_ROWS + 2 * GB_SHAKE_MAX;
        for (int Y = 0; Y < y1; Y++)
            for (int X = x0; X < x0 + GB_FOE_COLS; X++)
                if (gbFoeHudLine(Y) && X >= 0 && X < GBW && Y - v.y >= 0 && Y - v.y < v.h && X - v.x >= 0 && X - v.x < v.w)
                    out[(Y - v.y) * v.w + X - v.x] = gbFillRow[Y] | alpha;
        for (int Y = 0; Y < y1; Y++)
            for (int X = x0; X < x0 + GB_FOE_COLS; X++) {
                int i = X - foeShift - v.x, j = Y + GB_FOE_DROP - v.y;
                if (gbFoeHudLine(Y) && X >= 0 && X < GBW && i >= 0 && i < v.w && j >= 0 && j < v.h)
                    out[j * v.w + i] = gbHudPx(frame, X, Y);
            }
    }
    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j;
        if (Y < 0 || Y >= GBH) continue;
        const uint32_t* f = frame + Y * GBW;
        uint32_t* row = out + j * v.w;
        uint32_t fill = gbFillRow[Y] | alpha;
        gbBoxPxY = Y;
        int t = gbBoxTileRow(Y + gbLineOff(Y)) - 7;   // the tile row this line shows, a wobble's line by its own scroll
        if (t >= 0 && t < 5 && gbHudMine[t] >= 0 && myShift > 0)
            gbShiftRun(frame, Y, row, v, gbHudMine[t] * GB_TILE - gbBoxDx < 0 ? 0 : gbHudMine[t] * GB_TILE - gbBoxDx, GBW, myShift, fill);
        // Each side only while the frame's edge tile is inside the view: looking around can put it past the view's
        // other side, and the edge lines would then be written outside the row.
        // In a sideways shake the corners stay and the line runs to where the frame's edge tile is now (gbBoxDx).
        int dx = gbBoxDx;
        if ((gbBoxRow[Y] & 1) && left - inset >= GB_TILE && left + GB_TILE - dx <= v.w) {
            for (int i = 0; i < GB_TILE; i++) row[inset + i] = gbBoxPx(f, i);        // the corner, in from the side
            // The edge, over the old one: a corner row repeats the line tile next to it (Gen 1's corners bend in their
            // last column), a '│' row its own last column.
            uint32_t edge = gbBoxPx(f, gbBoxRow[Y] & 4 ? GB_TILE : GB_TILE - 1);
            for (int i = inset + GB_TILE; i < left + GB_TILE - dx; i++) row[i] = edge;
        }
        if ((gbBoxRow[Y] & 2) && right - inset >= GB_TILE && GBW - 2 * GB_TILE + left - dx >= 0) {
            int end = v.w - inset - GB_TILE;                                            // where the corner goes
            uint32_t edge = gbBoxPx(f, gbBoxRow[Y] & 8 ? GBW - GB_TILE - 1 : GBW - GB_TILE);
            int from = GBW - GB_TILE + left - dx;
            if (gbBoxRow[Y] & 8) {
                // A corner row whose tile before the corner isn't the line: the text box's "more" arrow (▼, blinking) in
                // its bottom line. The arrow goes with the corner and the line is read from a '─' further left - read
                // from the arrow's tile, the whole stretched line blinked with it.
                int ty = gbBoxTileRow(Y), k = 18;
                while (k > 1 && gbBoxTile(ty, k) != 0x7A) k--;
                if (k < 18 && gbBoxTile(ty, k) == 0x7A && end - GB_TILE >= from) {
                    edge = gbBoxPx(f, k * GB_TILE);
                    from -= GB_TILE;
                    end -= GB_TILE;
                    for (int i = 0; i < GB_TILE; i++) row[end + i] = gbBoxPx(f, GBW - 2 * GB_TILE + i);
                    for (int i = from; i < end; i++) row[i] = edge;
                    end += GB_TILE;
                    from = end;
                }
            }
            for (int i = from; i < end; i++) row[i] = edge;
            for (int i = 0; i < GB_TILE; i++) row[end + i] = gbBoxPx(f, GBW - GB_TILE + i);
        }
    }
    // The sprites, where the game has them, over whatever moved under or onto them.
    if (gbSpriteAny)
        for (int j = 0; j < v.h; j++) {
            int Y = v.y + j;
            if (Y < 0 || Y >= GBH) continue;
            for (int X = v.x < 0 ? 0 : v.x; X < GBW && X - v.x < v.w; X++)
                if (gbSprite[Y * GBW + X]) out[j * v.w + X - v.x] = frame[Y * GBW + X];
        }
}

/** The START menu on the field, laid out like the battles' boxes (the user's call, 2026-11-26): its box (top right, from
 * '┐' at (19, 0) down to its '┘', or to the row before another box's top) moves right to a box's distance from the view's
 * side, the rebuilt field where it was. Crystal's item description under the map (rows 13-17, columns 0-9, spaces
 * around its two lines) moves with it, joined to the box, a tile of white on its left so its text isn't on the edge;
 * when the START box is whole on screen the description gets a box from its tiles, a dialogue box's shape (top line on
 * row 12, bottom on 17), open on the right: its lines run on to the START box's. Gen 1 has no description: only the box moves. */
#define GB_SPACE 0x7F
#define GB_DESC_ROW 13
#define GB_DESC_COLS 10

static int gbStartBl, gbStartRows;   // the START menu's box on the field this frame: its left column, its tile rows; 0 none
static bool gbStartDesc;             // ... and Crystal's item description beside it
static bool gbStartFramed;           // ... framed: the START box's '└' '┘' on screen and the description's row 17 blank
static int gbPrevStartBl, gbPrevStartRows;   // last frame's START box
static bool gbPrevStartDesc;
static int gbEraseBl, gbEraseRows;   // the START box closed while this frame was drawn: its place, to cover with the field
static bool gbEraseDesc;
static int8_t gbMoveCol[18];         // per tile row: the column from which it moves right, the box there; 0 none
// SAVE's YES / NO, opened from the left over the box (its player / badges / time): per tile row, the last column of the YES / NO
// over it, 0 none. What it hides of the box comes from the box as it last showed whole (gbBoxKept, its frame's pixels).
static int8_t gbCoverCol[18];
static uint32_t gbBoxKept[GBH * GBW];
static int gbBoxKeptBl, gbBoxKeptRows;   // the box kept: its left column and tile rows, 0 none

/** Gen 1's menus on the field stack their boxes (ITEM over START, USE / TOSS over ITEM, SAVE's over START, a YES / NO over a
 * dialogue): each tile row whose last column is a box's right side moves from that box's left side on, so every box
 * touching the right comes off it together, the START menu's tail under ITEM too. A box the whole width across stays:
 * gbBattleLayout insets it. '│' is one tile on both sides: a column of them is a left side unless it hangs from a '┐'. */
static int gbSideAt(int j, int i) {   // 1 a box's left side at (row j, column i), -1 a right side, 0 no border
    int t = gbScreen[j][i];
    if (t == 0x79 || t == 0x7D) return 1;
    if (t == 0x7B || t == 0x7E) return -1;
    if (t != 0x7C) return 0;
    int k = j - 1;
    while (k >= 0 && gbScreen[k][i] == 0x7C) k--;
    return k >= 0 && gbScreen[k][i] == 0x7B ? -1 : 1;
}

/** The first border left of column `from` in row j: its column when a left side, -(column + 1) when a right side, 0 none. */
static int gbBorderLeftOf(int j, int from) {
    for (int i = from - 1; i > 0; i--) {
        int side = gbSideAt(j, i);
        if (side > 0) return i;
        if (side < 0) return -(i + 1);
    }
    return 0;
}

static bool gbFindRightBoxesGen1(void) {
    memset(gbMoveCol, 0, sizeof(gbMoveCol));
    memset(gbCoverCol, 0, sizeof(gbCoverCol));
    gbStartRows = 0;
    gbStartDesc = gbStartFramed = false;
    if (!(gbLcdc & 0x80) || (gbSrcX & 7) || (gbSrcY & 7)) return false;
    bool any = false, covered[18] = {false};
    for (int j = 0; j < 18; j++) {
        int r = gbScreen[j][19];
        if (r != 0x7B && r != 0x7C && r != 0x7E) continue;
        int c = gbBorderLeftOf(j, 19);
        if (c < 0) { c = -c; covered[j] = true; }   // a box from the left over this one (SAVE's YES / NO)
        if (c > 0 && c < 19) { gbMoveCol[j] = (int8_t) c; any = true; }
    }
    // A box over another (USE / TOSS over ITEM's list): the rows it covers move from the lower box's side too, where that
    // side carries on from the rows next to them.
    for (bool changed = any; changed;) {
        changed = false;
        for (int j = 0; j < 18; j++) {
            if (!gbMoveCol[j]) continue;
            int c = gbBorderLeftOf(j, gbMoveCol[j]);
            if (c <= 0) continue;
            if ((j > 0 && gbMoveCol[j - 1] == c) || (j < 17 && gbMoveCol[j + 1] == c)) { gbMoveCol[j] = (int8_t) c; changed = true; }
        }
    }
    // Boxes a box from the left covers: moved, what it hid would show, and that isn't on screen. Those rows (and the rest
    // of their stack) stay where they are and stretch like a battle's instead.
    any = false;
    for (int j = 0; j < 18;) {
        if (!gbMoveCol[j]) { j++; continue; }
        int k = j;
        bool hidden = false;
        while (k < 18 && gbMoveCol[k]) hidden |= covered[k++];
        if (hidden) memset(gbMoveCol + j, 0, (size_t) (k - j));
        else any = true;
        j = k;
    }
    return any;
}

static bool gbFindStartBox(void) {
    gbStartRows = 0;
    memset(gbMoveCol, 0, sizeof(gbMoveCol));
    memset(gbCoverCol, 0, sizeof(gbCoverCol));
    if (!(gbLcdc & 0x80) || (gbSrcX & 7) || (gbSrcY & 7) || gbScreen[0][19] != 0x7B) return false;
    int bl = -1;
    for (int i = 18; i > 0; i--) if (gbScreen[0][i] == 0x79) { bl = i; break; }
    if (bl < 0) return false;
    for (int i = bl + 1; i < 19; i++) if (gbScreen[0][i] != 0x7A) return false;   // '─' all along its top
    int rows = 1;
    for (int j = 1; j < 18; j++) {
        int r = gbScreen[j][19], l = gbScreen[j][bl];
        if (r == 0x7B) break;                                           // another box starts here (SAVE's text box)
        if (r == 0x7C && l == 0x7C) { rows++; continue; }
        if (r == 0x7E && l == 0x7D) { rows++; break; }
        // SAVE's YES / NO, opened from the left over the box's lower left part (the user's report, 2026-12-15: the box
        // jumped back to its 4:3 place for every question and out again after it). Still the box, moved as without it,
        // when it was there last frame and showed whole since: its right side carries on to the '┘' it had, and each row
        // from here down is a box from the left edge over it, ending ('┐' '│' '┘') at or past the box's left side.
        if (gbBoxKeptRows > j && gbBoxKeptBl == bl && gbPrevStartBl == bl && gbPrevStartRows == gbBoxKeptRows) {
            bool over = true;
            for (int k = j; over && k < gbBoxKeptRows; k++) {
                int t = gbScreen[k][0];
                over = gbScreen[k][19] == (k == gbBoxKeptRows - 1 ? 0x7E : 0x7C) && (t == 0x79 || t == 0x7C || t == 0x7D);
                int c = bl;
                while (c < 19 && gbScreen[k][c] != 0x7B && gbScreen[k][c] != 0x7C && gbScreen[k][c] != 0x7E) c++;
                if (c >= 18) over = false;
                for (int i = c + 1; over && i < 19; i++) {   // the rest the box's own: no border but its bottom line
                    int u = gbScreen[k][i];
                    if (u >= 0x79 && u <= 0x7E && !(u == 0x7A && k == gbBoxKeptRows - 1)) over = false;
                }
                gbCoverCol[k] = (int8_t) c;
            }
            if (over) { rows = gbBoxKeptRows; break; }
            memset(gbCoverCol, 0, sizeof(gbCoverCol));
        }
        return false;                                                   // not a box after all
    }
    bool desc = gbGen == 2 && bl == GB_DESC_COLS;
    if (desc)
        for (int i = 0; i < GB_DESC_COLS; i++) if (gbScreen[GB_DESC_ROW][i] != GB_SPACE) { desc = false; break; }
    bool closed = gbScreen[rows - 1][19] == 0x7E;
    bool framed = desc && closed;
    if (framed)
        for (int i = 0; i < GB_DESC_COLS; i++) if (gbScreen[17][i] != GB_SPACE) { framed = false; break; }
    gbStartBl = bl;
    gbStartRows = rows;
    for (int j = 0; j < rows; j++) gbMoveCol[j] = (int8_t) bl;
    gbStartDesc = desc;
    gbStartFramed = framed;
    return true;
}

static void gbEraseClosedStart(uint32_t* out, struct PkWideView v) {
    if (gbRawView.x != v.x || gbRawView.y != v.y || gbRawView.w != v.w || gbRawView.h != v.h) return;
    for (int Y = 0; Y < GBH; Y++) {
        int x0 = Y < gbEraseRows * GB_TILE ? gbEraseBl * GB_TILE : GBW;
        if (gbEraseDesc && Y >= (GB_DESC_ROW - 1) * GB_TILE) x0 = 0;
        int j = Y - v.y;
        if (x0 >= GBW || j < 0 || j >= v.h) continue;
        for (int X = x0; X < GBW; X++) {
            int i = X - v.x;
            if (i >= 0 && i < v.w) out[j * v.w + i] = gbRaw[j * v.w + i];
        }
    }
}

static void gbFieldMenuLayout(const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    bool anyRow = false, covered = false;
    for (int j = 0; j < 18; j++) {
        if (gbMoveCol[j]) anyRow = true;
        if (gbCoverCol[j]) covered = true;
    }
    if (!anyRow) return;
    if (gbGen == 2 && !covered) {   // the box whole: kept for a YES / NO over it later
        gbBoxKeptBl = gbStartBl;
        gbBoxKeptRows = gbStartRows;
        for (int Y = 0; Y < gbStartRows * GB_TILE && Y < GBH; Y++)
            memcpy(gbBoxKept + Y * GBW + gbStartBl * GB_TILE, frame + Y * GBW + gbStartBl * GB_TILE,
                   (size_t) (GBW - gbStartBl * GB_TILE) * sizeof(uint32_t));
    }
    // Also while the field fades in again (back from the party screen, say): the box at the edge from the first frame,
    // the field under its old place fading in like the margins. Waiting for the fade moved the box a moment later.
    if (gbRawView.x != v.x || gbRawView.y != v.y || gbRawView.w != v.w || gbRawView.h != v.h) return;
    int bl = gbStartBl, rows = gbStartRows;
    int right = v.x + v.w - GBW, inset = v.w * 11 / 128, shift = right - inset;
    if (shift < GB_TILE) return;
    bool desc = gbStartDesc;
    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j;
        if (Y < 0 || Y >= GBH) continue;
        const uint32_t* f = frame + Y * GBW;
        const uint32_t* raw = gbRaw + j * v.w;
        uint32_t* row = out + j * v.w;
        uint32_t fill = gbFillRow[Y] | (frame[0] & 0xFF000000u);
        #define GB_UNDER(i) (gbMix >= 256 ? raw[i] : gbLerp(fill, raw[i], gbMix))
        bool moved = gbMoveCol[Y / GB_TILE] != 0;
        if (moved) {
            int a = gbMoveCol[Y / GB_TILE] * GB_TILE;
            for (int X = a; X < a + shift && X < GBW; X++) if (X - v.x >= 0 && X - v.x < v.w) row[X - v.x] = GB_UNDER(X - v.x);
        }
        bool framedRow = desc && gbStartFramed && Y >= (GB_DESC_ROW - 1) * GB_TILE;
        if (framedRow) {
            // The box: left line, a tile of white, the description's 10 columns, then white on to the START box's right
            // edge, closed there by a line of its own; the START box is drawn over it (the user's call, 2026-12-01). A START
            // box down to the bottom (a POKéDEX entry: 8 rows) covers its right part, one that stops higher (no POKéDEX
            // yet) leaves it running on under the START box to the right edge.
            int ty = Y / GB_TILE, yy = Y % GB_TILE, last = rows - 1;
            int c0 = shift - GB_TILE, lb = c0 - 2 * GB_TILE, rb = c0 + GB_DESC_COLS * GB_TILE, sr = GBW + shift;
            uint32_t paper = frame[GB_DESC_ROW * GB_TILE * GBW];
            #define GB_BOXPX(tx, tyy, xx) frame[((tyy) * GB_TILE + yy) * GBW + (tx) * GB_TILE + (xx)]
            if (ty > GB_DESC_ROW - 1)
                for (int X = 0; X < lb && X < GBW; X++) if (X - v.x >= 0 && X - v.x < v.w) row[X - v.x] = GB_UNDER(X - v.x);
            for (int X = lb; X < sr; X++) {
                if (X - v.x < 0 || X - v.x >= v.w) continue;
                int xx = (X - lb) % GB_TILE;
                bool L = X < lb + GB_TILE, R = X >= sr - GB_TILE;
                int tx = L ? bl : R ? 19 : bl + 1;
                uint32_t px;
                if (ty == GB_DESC_ROW - 1) px = GB_BOXPX(tx, 0, xx);
                else if (ty == 17) px = GB_BOXPX(tx, last, xx);
                else if (L || R) px = GB_BOXPX(tx, 1, xx);
                else if (X >= c0 && X < rb) px = f[X - c0];
                else px = paper;
                row[X - v.x] = px;
            }
            #undef GB_BOXPX
        }
        if (moved)
            for (int X = GBW - 1; X >= gbMoveCol[Y / GB_TILE] * GB_TILE; X--)
                if (X + shift - v.x >= 0 && X + shift - v.x < v.w) row[X + shift - v.x] = f[X];
        int cover = gbCoverCol[Y / GB_TILE];
        if (moved && cover) {
            // Under SAVE's YES / NO: the box's hidden part as it last showed, moved with the rest; the YES / NO back
            // where it is, over whatever of the box still reaches under it.
            int a = gbMoveCol[Y / GB_TILE] * GB_TILE, end = (cover + 1) * GB_TILE;
            const uint32_t* kept = gbBoxKept + Y * GBW;
            for (int X = a; X < end; X++)
                if (X + shift - v.x >= 0 && X + shift - v.x < v.w) row[X + shift - v.x] = kept[X];
            for (int X = 0; X < end; X++) if (X - v.x >= 0 && X - v.x < v.w) row[X - v.x] = f[X];
        }
        if (!framedRow && desc && Y >= GB_DESC_ROW * GB_TILE) {
            int w = GB_DESC_COLS * GB_TILE;
            uint32_t paper = frame[GB_DESC_ROW * GB_TILE * GBW];
            for (int X = 0; X < shift - GB_TILE; X++) if (X - v.x >= 0 && X - v.x < v.w) row[X - v.x] = GB_UNDER(X - v.x);
            for (int X = w - 1; X >= 0; X--) if (X + shift - v.x >= 0 && X + shift - v.x < v.w) row[X + shift - v.x] = f[X];
            for (int X = shift - GB_TILE; X < shift; X++) if (X - v.x >= 0 && X - v.x < v.w) row[X - v.x] = paper;
        }
        #undef GB_UNDER
    }
}

// --- a device drawn to the screen's edges (Gold / Silver / Crystal's Pokédex) -----------------------------------
//
// The Pokédex is a device's case in one colour round its panels, right up to the screen's sides. Bars in the panels'
// black beside it read as a narrow device in a black box, so on the wide view the case runs to the view's sides and
// the device is wider (the user's call, 2026-12-13; with EXPAND MENUS on, as the GBA's menus, else the bars): on each side the frame's first few columns (the case's edge, a
// panel's border, the list's scroll bar: up to the cut column gbDevCut) move out to a dialogue box's distance from the
// view's side, and the room between is each row's own background there - the panel's colour, a border line carried
// on - never a stretched glyph or picture. A narrow panel's content (the picture, SEEN / OWN) goes to the middle of
// its widened panel. Told by the picture alone: Gen 2, both of the frame's outer columns one saturated colour nearly
// top to bottom. Crystal's trainer card is one too: its patterned border moves out (a row that repeats every 8 or 16 px
// carries its pattern on), the paper between.

#define GB_DEV_ROWS 130          // rows (of 144) whose two outer pixels are the case's colour
#define GB_DEV_SAT 0x40          // ... a colour, not a paper white, grey or black (max - min of its channels)
#define GB_DEV_CUT 20            // the cut column is at most this far in
#define GB_DEV_RUN 10            // a row's background at the cut: one colour this far in (a glyph's stroke is shorter)
#define GB_DEV_REACH 80          // how far in a run is followed
#define GB_DEV_NARROW 72         // a panel this narrow or less has its content centred ...
#define GB_DEV_BAND 16           // ... if it is this many rows tall

#define GB_DEV_PAPER 40          // a patterned border's paper is read this far in
#define GB_DEV_EDGE 32           // ... and a row's own edge (border + corner piece) ends within this
#define GB_DEV_LINE 48           // ... and a line across it is a run this long
#define GB_DEV_BOX_ROWS 112      // Gen 1: a text box over the whole screen has its sides on this many rows
#define GB_DEV_RULE_ROWS 96      // a panel's border: a column one colour on this many rows, another colour past it (the picture's side: 65)
#define GB_DEV_PAST 4            // the cut is at most this far past it (the list cursor's bracket corner)
#define GB_DEV_PICTURE 56        // a Pokémon's picture: 7 x 7 tiles
#define GB_DEV_PERIOD 48        // a border's pattern: the row repeats every 8 or 16 px this far in from the cut

struct GbDevSide { int cut; uint32_t fill[GBH]; uint8_t shift[GBH], end[GBH], period[GBH], edge[GBH], tile[GBH]; };

static inline uint32_t gbDevPx(const uint32_t* frame, int side, int x, int y) {
    return frame[y * GBW + (side ? GBW - 1 - x : x)] & 0x00FFFFFFu;
}

static int gbDevRun(const uint32_t* frame, int side, int c, int y) {
    uint32_t a = gbDevPx(frame, side, c, y);
    int n = 1;
    while (c + n < GB_DEV_REACH && gbDevPx(frame, side, c + n, y) == a) n++;
    return n;
}

/** The period (8 or 16 px) row y repeats with from column c in: a patterned border (the trainer card's). 0: none. */
static int gbDevPeriod(const uint32_t* frame, int side, int c, int y) {
    for (int p = 8; p <= 16; p += 8) {
        bool same = true, flat = true;
        for (int x = c; x < c + GB_DEV_PERIOD && same; x++) {
            same = gbDevPx(frame, side, x, y) == gbDevPx(frame, side, x + p, y);
            flat = flat && gbDevPx(frame, side, x, y) == gbDevPx(frame, side, c, y);
        }
        if (same && !flat) return p;
    }
    return 0;
}

static bool gbDevBox;   // gbDeviceScreen found Gen 1's text box over the whole screen

static bool gbDeviceScreen(const uint32_t* frame) {
    gbDevBox = false;
    if (!(gbLcdc & 0x80)) return false;
    // Gen 1's trainer card: a patterned box against each side, top and bottom (its top box and its badge box) - the
    // frame's first and last rows repeat every 8 or 16 px from both sides.
    if (gbGen == 1 && gbDevPeriod(frame, 0, 0, 0) && gbDevPeriod(frame, 1, 0, 0) && gbDevPeriod(frame, 0, 0, GBH - 1) &&
        gbDevPeriod(frame, 1, 0, GBH - 1))
        return true;
    // ... and a text box over the whole screen (OPTION): its sides' 6 outer columns the same as the middle row's on 112+
    // rows, with the box's lines in them - more than one colour in those columns (blank ones, the copyright screen's,
    // are no box: its text took the screen for one before).
    if (gbGen == 1) {
        const uint32_t* mid = frame + (GBH / 2) * GBW;
        bool lines = false;
        for (int x = 1; x < 6; x++) lines = lines || mid[x] != mid[0] || mid[GBW - 1 - x] != mid[GBW - 1];
        int same = 0;
        for (int y = 0; lines && y < GBH; y++) {
            const uint32_t* f = frame + y * GBW;
            same += !memcmp(f, mid, 6 * sizeof *f) && !memcmp(f + GBW - 6, mid + GBW - 6, 6 * sizeof *f);
        }
        if (same >= GB_DEV_BOX_ROWS) return gbDevBox = true;
    }
    uint32_t a = frame[(GBH / 2) * GBW] & 0x00FFFFFFu;
    int r = a & 0xFF, g = (a >> 8) & 0xFF, b = (a >> 16) & 0xFF;
    int hi = r > g ? (r > b ? r : b) : (g > b ? g : b), lo = r < g ? (r < b ? r : b) : (g < b ? g : b);
    if (hi - lo < GB_DEV_SAT) return false;
    int rows = 0;
    for (int y = 0; y < GBH; y++) rows += gbDevPx(frame, 0, 0, y) == a && gbDevPx(frame, 1, 0, y) == a;
    return rows >= GB_DEV_ROWS;
}

/** Gen 1's text box over the whole screen: its border is the last line within the first tile of the middle row; the
 * corner tiles' rows (the first and last 8) move out a whole tile. Past it each row goes on in the colour of a line
 * across the box (a run of 48+ px starting within the next 24 px: its top and bottom lines), else the paper: a glyph
 * close to the border (OPTION's BATTLESTYLE:SHIFT ends 6 px from it) is never cut, and a picture's short runs (the
 * Pokédex entry's whiskers, which takes this path too: its brown border is the same on every row) don't run on. */
static void gbDevBoxSide(const uint32_t* frame, int side, struct GbDevSide* d) {
    int b = 0;
    uint32_t paper = gbDevPx(frame, side, GB_DEV_CUT, GBH / 2);
    for (int x = 0; x < GB_TILE; x++) if (gbDevPx(frame, side, x, GBH / 2) != paper) b = x + 1;
    d->cut = b;
    memset(d->tile, 0, sizeof d->tile);
    memset(d->shift, 0, sizeof d->shift);
    memset(d->end, 0, sizeof d->end);
    memset(d->period, 0, sizeof d->period); // only the paper rows set theirs below: a line's row must not keep another screen's
    for (int y = 0; y < GBH; y++) {
        int e = y < GB_TILE || y >= GBH - GB_TILE ? GB_TILE : b;
        d->edge[y] = (uint8_t) e;
        d->fill[y] = paper;
        for (int x = e; x < e + 24; x++) {
            int n = gbDevRun(frame, side, x, y);
            if (n >= GB_DEV_LINE) { d->fill[y] = gbDevPx(frame, side, x, y); break; }
            x += n - 1;
        }
        // ... or a patterned one (the entry's dotted rule, its boxes every 16 px) with its pattern.
        if (d->fill[y] == paper) d->period[y] = (uint8_t) gbDevPeriod(frame, side, b, y);
    }
}

/** The first column inside this side's panels: past the last of the outer columns that is a border (a line down
 * GB_DEV_RULE_ROWS rows in one colour, `ink`, with another past it). 0: none. */
static int gbDevInside(const uint32_t* frame, int side, uint32_t* ink) {
    int inside = 0;
    for (int x = 1; x < GB_DEV_CUT; x++) {
        uint32_t a = 0;
        int n = 0;   // the column's commonest colour (a majority vote), then its rows
        for (int y = 0; y < GBH; y++) {
            uint32_t v = gbDevPx(frame, side, x, y);
            if (!n) a = v;
            n += v == a ? 1 : -1;
        }
        int rows = 0;
        for (int y = 0; y < GBH; y++) rows += gbDevPx(frame, side, x, y) == a && gbDevPx(frame, side, x + 1, y) != a;
        if (rows >= GB_DEV_RULE_ROWS) { inside = x + 1; *ink = a; }
    }
    return inside;
}

/** The column from `from` to `to` that has the most rows a side can be cut at: one colour, or a pattern. */
static int gbDevCut(const uint32_t* frame, int side, int from, int to) {
    int best = -1, cut = from;
    for (int c = from; c <= to; c++) {
        int ok = 0;
        for (int y = 0; y < GBH; y++) ok += gbDevRun(frame, side, c, y) >= GB_DEV_RUN || gbDevPeriod(frame, side, c, y);
        if (ok > best) { best = ok; cut = c; }
    }
    return cut;
}

/** A Pokémon's picture on this side: a box of one colour inside the panel, the panel's own colour round it (`inside`
 * and the rows above and below). `y0`, `y1` its rows, `x0`, `x1` its columns, `paper` its colour. Found by that frame, so a
 * picture as wide as its box (Snorlax's, Lugia's) hides nothing. False: none. */
static bool gbDevPicture(const uint32_t* frame, int side, int inside, int* y0, int* y1, int* x0, int* x1, uint32_t* paper) {
    int x = inside, a = -1, b = -1;
    // Its rows: the longest stretch whose pixels right past the panel's colour are something else, but for a few where
    // the picture's own outline, in that colour, touches the side (Moltres', Lugia's).
    for (int y = 0, from = -1, last = -1; y < GBH; y++) {
        if (gbDevPx(frame, side, x, y) == gbDevPx(frame, side, x + 1, y)) continue;
        if (from < 0 || y - last > GB_TILE) from = y;
        last = y;
        if (y + 1 - from > b - a) { a = from; b = y + 1; }
    }
    if (a < 1 || b >= GBH || b - a < GB_DEV_PICTURE - 8) return false;
    uint32_t round = gbDevPx(frame, side, x, a);
    for (int y = a - 1; y <= b; y++) if (gbDevPx(frame, side, x, y) != round) return false;
    int e = x + 1;
    for (; e <= GB_DEV_NARROW; e++) {   // the other side: the first column all in the panel's colour, right down the box
        int same = 0;
        for (int y = a; y < b; y++) same += gbDevPx(frame, side, e, y) == round;
        if (same == b - a && e >= x + 1 + GB_DEV_PICTURE - 8) break;
    }
    if (e > GB_DEV_NARROW) return false;
    // Its colour: the commonest round its edges.
    int most = 0;
    for (int y = a; y < b; y++) {
        uint32_t v = gbDevPx(frame, side, x + 1, y);
        int n = 0;
        for (int k = a; k < b; k++) n += (gbDevPx(frame, side, x + 1, k) == v) + (gbDevPx(frame, side, e - 1, k) == v);
        if (n > most) { most = n; *paper = v; }
    }
    *y0 = a; *y1 = b; *x0 = x + 1; *x1 = e;
    return true;
}

/** One side's cut column, each row's background beside it, and the narrow panels whose content is centred (by `room`,
 * how far the side moves out). */
static void gbDevSide(const uint32_t* frame, int side, int room, struct GbDevSide* d) {
    if (gbDevBox) { gbDevBoxSide(frame, side, d); return; }
    static uint8_t valid[GBH];
    d->cut = gbDevCut(frame, side, 2, GB_DEV_CUT);
    // By the plain rows alone the cut went into what a panel holds as soon as that reached its border: a wide picture
    // (Snorlax's, Golbat's) and SEEN / OWN under it, a ten-letter name's last letter, the entry's footprint came out in
    // two (players' reports, 1.7.2-beta.5). So past the Pokédex's border it stays. Not on the trainer card, whose border is
    // a pattern: told by its top rows, since a picture's shading can repeat like one (Moltres').
    uint32_t ink = 0;
    int inside = 0, bordered = 0;
    for (int y = 0; y < GB_TILE; y++) bordered += gbDevRun(frame, side, d->cut, y) < GB_DEV_RUN && gbDevPeriod(frame, side, d->cut, y);
    if (gbGen == 2 && bordered < 2 && (inside = gbDevInside(frame, side, &ink)) > 0)
        d->cut = gbDevCut(frame, side, inside < 2 ? 2 : inside, inside + GB_DEV_PAST);
    int c = d->cut;
    for (int y = 0; y < GBH; y++) {
        valid[y] = gbDevRun(frame, side, c, y) >= GB_DEV_RUN;
        d->period[y] = (uint8_t) (valid[y] || inside ? 0 : gbDevPeriod(frame, side, c, y));
    }
    for (int y = 0; y < GBH; y++) {
        d->fill[y] = gbDevPx(frame, side, c, y);
        d->edge[y] = (uint8_t) c;
        if (valid[y] || d->period[y]) continue;
        // A glyph or the picture at the cut: the background of the nearest plain row above or below, the one this row
        // itself holds more of.
        int up = y - 1, dn = y + 1;
        while (up >= 0 && !valid[up]) up--;
        while (dn < GBH && !valid[dn]) dn++;
        uint32_t cu = up >= 0 ? gbDevPx(frame, side, c, up) : 0, cd = dn < GBH ? gbDevPx(frame, side, c, dn) : 0;
        int nu = 0, nd = 0;
        for (int x = c; x < c + 32; x++) {
            uint32_t v = gbDevPx(frame, side, x, y);
            nu += up >= 0 && v == cu;
            nd += dn < GBH && v == cd;
        }
        if (up >= 0 && (dn >= GBH || nu >= nd)) d->fill[y] = cu;
        else if (dn < GBH) d->fill[y] = cd;
    }
    // Text (in the border's colour) between the border and the cut stays where it is: that row's edge is its border.
    for (int y = 0; inside && y < GBH; y++) {
        bool text = false;
        for (int x = inside; x < c; x++) text = text || gbDevPx(frame, side, x, y) == ink;
        if (!text || d->fill[y] == ink) continue;
        for (int x = inside; x < c; x++) if (gbDevPx(frame, side, x, y) == d->fill[y]) { d->edge[y] = (uint8_t) x; break; }
    }
    // A patterned border (the trainer card's) has pieces past the cut (its corners) and things that stand closer to it
    // than the cut (the trainer, 2 px from it): moved out by the cut, a corner stayed behind beside the trainer's head
    // and the trainer's last columns went out, the picture cut in two. There a row's edge is its own: everything up to
    // its first two pixels of paper (the side's commonest colour further in). A row with no paper that close (a line
    // that starts at the border) keeps the cut.
    int patterned = 0;
    for (int y = 0; y < GBH; y++) patterned += d->period[y] != 0;
    if (patterned >= 4) {
        uint32_t paper = 0;
        int most = 0;
        for (int y = 0; y < GBH; y++) {
            uint32_t v = gbDevPx(frame, side, GB_DEV_PAPER, y);
            int n = 0;
            for (int k = 0; k < GBH; k++) n += gbDevPx(frame, side, GB_DEV_PAPER, k) == v;
            if (n > most) { most = n; paper = v; }
        }
        for (int y = 0; y < GBH; y++) {
            if (d->period[y]) continue;
            // Gen 1's card: a line inside the border (its inner frame's top and bottom) runs on in its colour from the
            // cut - with the paper there it started a few pixels in from the moved border.
            if (gbGen == 1 && valid[y] && d->fill[y] != paper) continue;
            for (int x = 0; x < GB_DEV_EDGE; x++)
                if (gbDevPx(frame, side, x, y) == paper && gbDevPx(frame, side, x + 1, y) == paper) {
                    d->edge[y] = (uint8_t) x;
                    d->fill[y] = paper;
                    break;
                }
        }
    }
    memset(d->shift, 0, sizeof d->shift);
    memset(d->end, 0, sizeof d->end);
    int py0 = 0, py1 = 0, px0 = 0, px1 = 0;
    uint32_t paper = 0;
    if (inside && gbDevPicture(frame, side, inside, &py0, &py1, &px0, &px1, &paper))
        for (int y = py0; y < py1; y++) {
            d->fill[y] = paper;
            d->edge[y] = (uint8_t) px0;
            d->shift[y] = (uint8_t) (room / 2);
            d->end[y] = (uint8_t) px1;
        }
    uint32_t casing = gbDevPx(frame, side, 0, GBH / 2);
    for (int y = 0; y < GBH;) {
        if (d->shift[y]) { y++; continue; }
        int j = y, end = c;
        while (j < GBH && d->fill[j] == d->fill[y] && !d->shift[j]) j++;
        for (int k = y; k < j; k++)
            if (gbDevPx(frame, side, c, k) == d->fill[y]) {
                int e = c + gbDevRun(frame, side, c, k);
                if (e > end) end = e;
            }
        // A panel with a side of its own there: some of its rows run plain up to it, and what stands past it is one
        // other colour all down the band (a border, or the panel's end against the screen). A picture's outline is
        // neither - the trainer card's trainer, while the card under it is still being drawn, came out cut in two.
        int plain = 0, edge = 0;
        uint32_t past = gbDevPx(frame, side, end, y + (j - y) / 2);
        for (int k = y; k < j; k++) {
            plain += gbDevPx(frame, side, c, k) == d->fill[y] && c + gbDevRun(frame, side, c, k) == end;
            edge += gbDevPx(frame, side, end, k) == past;
        }
        if (j - y >= GB_DEV_BAND && end - c <= GB_DEV_NARROW && end < GB_DEV_REACH && d->fill[y] != casing &&
            plain >= 4 && plain * 8 >= j - y && past != d->fill[y] && edge * 20 >= (j - y) * 19)
        {
            // Its content is everything from where the panel's own colour starts, a picture that reaches past the cut too.
            int from = c;
            for (int k = y; inside && k < j; k++)
                for (int x = inside; x < from; x++) if (gbDevPx(frame, side, x, k) == d->fill[y]) from = x;
            for (int k = y; k < j; k++) {
                d->shift[k] = (uint8_t) (room / 2);
                d->end[k] = (uint8_t) end;
                d->edge[k] = (uint8_t) from;
            }
        }
        y = j;
    }
}

/** The view of a device screen (gbDeviceScreen): 1 if drawn. */
static int gbDeviceLayout(const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    if (!gbDeviceScreen(frame)) return 0;
    static struct GbDevSide sides[2];
    uint32_t alpha = frame[0] & 0xFF000000u, casing = (frame[(GBH / 2) * GBW] & 0x00FFFFFFu) | alpha;
    // Gen 1's are cards on the screen's paper (the trainer card, the Pokédex entry's framed page), not a device's case:
    // past their moved sides and above and below them, the paper (the frame's commonest colour), not their border's
    // outer pixel carried on.
    bool paperOut = gbGen == 1;
    if (paperOut) {
        static uint32_t seen[8];
        static int count[8];
        int n = 0;
        for (int k = 0; k < GBW * GBH; k += 7) {
            uint32_t c = frame[k] & 0x00FFFFFFu;
            int i = 0;
            while (i < n && seen[i] != c) i++;
            if (i == n) { if (n == 8) continue; seen[n] = c; count[n++] = 0; }
            count[i]++;
        }
        int best = 0;
        for (int i = 1; i < n; i++) if (count[i] > count[best]) best = i;
        casing = seen[best] | alpha;
    }
    int inset = v.w * 11 / 128;
    int margin[2] = { -v.x, v.x + v.w - GBW }, room[2];
    for (int s = 0; s < 2; s++) {
        room[s] = margin[s] - inset >= GB_TILE / 2 ? margin[s] - inset : 0;
        if (room[s]) gbDevSide(frame, s, room[s], &sides[s]);
    }
    // A patterned strip with a label at one end (the trainer card's STATUS / BADGES line): the label's side has no
    // pattern to carry on past its border, so the room there was paper, the other end patterned. It takes the border's
    // own pattern, by the period the other end repeats with.
    for (int s = 0; s < 2; s++) {
        if (!room[s]) continue;
        int patterned = 0;   // a card with a patterned border (gbDevSide), not the Pokédex
        for (int y = 0; y < GBH; y++) patterned += sides[s].period[y] != 0;
        for (int y = 0; y < GBH; y++) {
            int p = room[1 - s] ? sides[1 - s].period[y] : 0;
            sides[s].tile[y] = (uint8_t) (!sides[s].period[y] && p && sides[s].edge[y] >= p ? p : 0);
            // ... and the strip's plain rows (the line under the pattern) go on in their colour, where this side's
            // edge ends in it.
            uint32_t far = room[1 - s] ? sides[1 - s].fill[y] : 0;
            int e = sides[s].edge[y];
            if (patterned >= 4 && room[1 - s] && !sides[s].period[y] && !p && e > 0 && far != sides[s].fill[y] &&
                gbDevPx(frame, s, e - 1, y) == far)
                sides[s].fill[y] = far;
        }
    }
    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j;
        uint32_t* row = out + j * v.w;
        if (Y < 0 || Y >= GBH) {   // above and below the frame: the case
            for (int i = 0; i < v.w; i++) row[i] = casing;
            continue;
        }
        const uint32_t* f = frame + Y * GBW;
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i;
            int s = X < GBW / 2 ? 0 : 1;
            int x = s ? GBW - 1 - X : X;          // columns in from this side's edge of the frame (negative: the margin)
            #define GB_DEV_AT(x) f[s ? GBW - 1 - (x) : (x)]
            if (!room[s]) { row[i] = x < 0 ? (paperOut ? casing : GB_DEV_AT(0)) : f[X]; continue; }
            const struct GbDevSide* d = &sides[s];
            int out_x = x + room[s];              // the same, from where the moved edge starts
            int sh = d->shift[Y];
            if (out_x < 0) row[i] = paperOut ? casing : GB_DEV_AT(0);
            else if (out_x < d->edge[Y]) row[i] = GB_DEV_AT(out_x);
            else if (x < d->cut - sh && d->period[Y]) {
                int p = d->period[Y];
                row[i] = GB_DEV_AT(d->cut + (((x - d->cut) % p) + p) % p);
            } else if (x < d->edge[Y] - sh && d->tile[Y]) row[i] = GB_DEV_AT(out_x % d->tile[Y]);
            else if (x < d->edge[Y] - sh) row[i] = d->fill[Y] | alpha;
            else if (sh && x < d->end[Y] - sh) row[i] = GB_DEV_AT(x + sh);
            else if (sh && x < d->end[Y]) row[i] = d->fill[Y] | alpha;
            else row[i] = f[X];
            #undef GB_DEV_AT
        }
    }
    return 1;
}

/** Gen 2's menu screens: rows of the frame that are one colour right across (the line under the stats screen's header,
 * the black band across the Pokégear) go on in the bars - by their band's colour alone (gbFillRow) they stopped at the
 * frame's sides. Only whole rows (a row's own edge pixel striped the bars wherever a button touched a side), and only
 * between rows whose bars already are their sides' colour: the top line of a header band with text in it (the PACK's,
 * the AREA page's) would run on alone, a thin line across bars of another colour. */
static void gbWholeRows(const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    if (gbGen != 2 || !gbFillSet) return;
    static uint8_t whole[GBH], sided[GBH];
    for (int Y = 0; Y < GBH; Y++) {
        const uint32_t* f = frame + Y * GBW;
        uint32_t bar = gbFillRow[Y] & 0x00FFFFFFu;
        whole[Y] = 1;
        for (int X = 1; X < GBW && whole[Y]; X++) whole[Y] = f[X] == f[0];
        sided[Y] = (f[0] & 0x00FFFFFFu) == bar && (f[GBW - 1] & 0x00FFFFFFu) == bar;
    }
    for (int a = 0; a < GBH;) {
        if (!whole[a]) { a++; continue; }
        int b = a;
        while (b + 1 < GBH && whole[b + 1] && frame[(b + 1) * GBW] == frame[a * GBW]) b++;
        if ((a == 0 || sided[a - 1] || whole[a - 1]) && (b == GBH - 1 || sided[b + 1] || whole[b + 1]))
            for (int Y = a; Y <= b; Y++) {
                int j = Y - v.y;
                if (j < 0 || j >= v.h) continue;
                for (int i = 0; i < v.w; i++) if (v.x + i < 0 || v.x + i >= GBW) out[j * v.w + i] = frame[Y * GBW];
            }
        a = b + 1;
    }
}

/** Gen 2's PACK: the pocket column down the frame's left (a dithered strip with the bag's picture and the pocket's
 * name, paper right of it) moves out to a dialogue box's distance from the view's side, like the Pokédex's panels, and
 * the header band above it goes on to both sides. Told by the picture: 24+ rows that are a 2 px dither from the frame's
 * left edge to the same column, paper after it. Drawn over the bars already in `out`. */
/** The PACK's pocket column: its width, 0 when the frame has none. */
static int gbPackColumn(const uint32_t* frame, uint8_t* width) {
    if (gbGen != 2) return 0;
    int count[GBW / 2 + 1] = {0}, W = 0;
    for (int Y = 0; Y < GBH; Y++) {
        const uint32_t* f = frame + Y * GBW;
        int x = 0;
        if (f[0] != f[1]) while (x + 2 < GBW / 2 && f[x + 2] == f[x]) x++;
        width[Y] = (uint8_t) (x ? x + 2 : 0);
        if (width[Y] >= 16 && width[Y] <= 64) count[width[Y]]++;
    }
    for (int w = 16; w <= 64; w++) if (count[w] > count[W]) W = w;
    return W && count[W] >= 24 ? W : 0;
}

static void gbPackLayout(const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    static uint8_t width[GBH];
    int W = gbPackColumn(frame, width);
    if (!W) return;
    int room = -v.x - v.w * 11 / 128;
    int y0 = 0;
    while (width[y0] != W) y0++;
    // The paper is at the frame's right side. Not told by what's beside the column: the TM / HM pocket's numbers stand
    // right against it, and ended it at the first one (a player's report, 1.7.2-beta.5).
    uint32_t paper = frame[y0 * GBW + GBW - 1];
    #define GB_PACK_ROW(Y) (frame[(Y) * GBW + GBW - 1] == paper && frame[(Y) * GBW + W - 1] != paper && \
                            frame[(Y) * GBW] != paper)
    int y1 = y0;
    while (y0 > 0 && GB_PACK_ROW(y0 - 1)) y0--;
    while (y1 + 1 < GBH && GB_PACK_ROW(y1 + 1)) y1++;
    #undef GB_PACK_ROW
    // The header: the rows above the column, their two ends one colour.
    for (int Y = 0; Y < y0; Y++) {
        const uint32_t* f = frame + Y * GBW;
        int j = Y - v.y;
        if (j < 0 || j >= v.h || f[0] != f[GBW - 1] || f[0] != frame[0]) continue;
        for (int i = 0; i < v.w; i++) if (v.x + i < 0 || v.x + i >= GBW) out[j * v.w + i] = f[0];
    }
    if (room < GB_TILE / 2) return;
    for (int Y = y0; Y <= y1; Y++) {
        const uint32_t* f = frame + Y * GBW;
        int j = Y - v.y;
        if (j < 0 || j >= v.h) continue;
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i;
            if (X >= W) break;
            out[j * v.w + i] = X + room >= 0 && X + room < W ? f[X + room] : paper;
        }
    }
}

/** Gen 1's Pokédex list: the list on the left, a vertical rule with the menu (SEEN / OWN, DATA ... QUIT) right of it,
 * all on the screen's paper. The list moves out to a dialogue box's distance from the view's left side and the rule with
 * its menu to the same distance from the right; between them each row's dashes (the underline of a name) go on with
 * their period, or the paper. Rows that reach the frame's side in a colour (the double line under OWN) go on to the
 * view's side. Told by the picture: a column 96..136 in that is a rule through the rows drawn so far (gaps
 * only at its boxes), the frame's outer columns paper,
 * the menu right of the rule at most 56 px wide. 1 if drawn. */
#define GB_DEX1_DRAWN 16   // rows of the list drawn at least
static int gbDex1Layout(const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    if (gbGen != 1 || !(gbLcdc & 0x80)) return 0;
    uint32_t paper = frame[0] & 0x00FFFFFFu;
    int sidePaper = 0;
    for (int y = 0; y < GBH; y++)
        sidePaper += (frame[y * GBW] & 0x00FFFFFFu) == paper && (frame[y * GBW + GBW - 1] & 0x00FFFFFFu) == paper;
    if (sidePaper < GB_DEV_ROWS) return 0;
    // Back from an entry the game draws the list a third of the screen a frame (English Yellow from the top, German
    // Yellow the middle third first): rows outside the ones drawn so far are all paper, and the rule only has to run
    // through those - else those frames were the narrow screen, the width jumping on the way back.
    int top = -1, drawn = 0;
    for (int y = 0; y < GBH; y++)
        for (int x = 0; x < GBW; x++)
            if ((frame[y * GBW + x] & 0x00FFFFFFu) != paper) {
                if (top < 0) top = y;
                drawn = y + 1;
                break;
            }
    if (top < 0 || drawn - top < GB_DEX1_DRAWN) return 0;
    int rule = -1;
    // The rule is broken where a box sits on it (their insides are paper): it, or the boxes 2 px either side, on
    // all but 4 of the rows drawn, and the rule alone on two thirds of them; it starts at the first row drawn.
    for (int c = 96; c <= 136 && rule < 0; c++) {
        if ((frame[top * GBW + c] & 0x00FFFFFFu) == paper) continue;
        int n = 0, near = 0;
        for (int y = top; y < drawn; y++) {
            const uint32_t* f = frame + y * GBW;
            n += (f[c] & 0x00FFFFFFu) != paper;
            bool any = false;
            for (int k = c - 2; k <= c + 2 && !any; k++) any = (f[k] & 0x00FFFFFFu) != paper;
            near += any;
        }
        if (n * 3 >= (drawn - top) * 2 && near >= drawn - top - 4) rule = c;
    }
    if (rule < 0 || GBW - rule > 56) return 0;
    // The cut: the first column left of the rule (and the boxes on it) that is paper all the way down.
    int cut = -1;
    for (int c = rule - 1; c >= rule - 12 && cut < 0; c--) {
        int n = 0;
        for (int y = 0; y < GBH; y++) n += (frame[y * GBW + c] & 0x00FFFFFFu) == paper;
        if (n >= GBH - 2) cut = c;
    }
    if (cut < 24) return 0;
    int inset = v.w * 11 / 128;
    int roomL = -v.x - inset, roomR = v.x + v.w - GBW - inset;
    if (roomL < 0) roomL = 0;
    if (roomR < 0) roomR = 0;
    if (!roomL && !roomR) return 0;
    uint32_t alpha = frame[0] & 0xFF000000u;
    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j;
        uint32_t* row = out + j * v.w;
        if (Y < 0 || Y >= GBH) {
            for (int i = 0; i < v.w; i++) row[i] = paper | alpha;
            continue;
        }
        const uint32_t* f = frame + Y * GBW;
        // The row left of the cut repeats every p px (a name's dashes): the gap carries it on. 0: paper.
        int p = 0;
        for (int q = 2; q <= 16 && !p; q++) {
            bool same = true, flat = true;
            for (int k = 1; k <= 24 && same; k++) {
                same = f[cut - k] == f[cut - k - q];
                flat = flat && f[cut - k] == f[cut - 1];
            }
            if (same && !flat) p = q;
        }
        uint32_t left = f[0], right = f[GBW - 1];
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i;   // the view's column in the frame's coordinates
            int lx = X + roomL, rx = X - roomR;   // where it reads from on the moved list / the moved menu
            uint32_t c;
            if (lx < 0) c = (left & 0x00FFFFFFu) == paper ? paper | alpha : left;
            else if (lx < cut) c = f[lx];
            else if (rx >= GBW) c = (right & 0x00FFFFFFu) == paper ? paper | alpha : right;
            else if (rx >= cut) c = f[rx];
            else c = p ? f[cut - p + ((lx - cut) % p)] : paper | alpha;
            row[i] = c;
        }
    }
    return 1;
}

/** A frame shown without its window (fast-forward): the frame over the ambient glow, no map read.
 * The RAM history is the caller's (pk_wide_skip). */
int pk_wide_gb_glow(struct mCore* core, const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    if (!core || core->platform(core) != mPLATFORM_GB || !gbCfg || !out) return 0;
    uint32_t alpha = frame[0] & 0xFF000000u;
    if (PK_WIDE_GB_GLOW) gbAmbientPrepare(frame);
    else gbBackgroundRows(frame);
    int reach[4] = { -v.x, v.x + v.w - GBW, -v.y, v.y + v.h - GBH };
    for (int j = 0; j < v.h; j++)
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i, Y = v.y + j;
            out[j * v.w + i] = gbOnFrame(X, Y) ? frame[Y * GBW + X]
                : PK_WIDE_GB_GLOW ? gbGlowAt(frame, X, Y, reach, alpha) : gbFillRow[gbClamp(Y, 0, GBH - 1)] | alpha;
        }
    if (!PK_WIDE_GB_GLOW && gbPrev >= 0) {
        gbB = (struct GB*) core->board;
        gbR = (struct GBVideoSoftwareRenderer*) gbB->video.renderer;
        gbReadRegs(frame);
        if (gbLcdc & 0x80) gbReadScreen();
        if (gbEnding(out, v, alpha)) return 1;
        int intro = gbIntroFound();
        if (intro) {
            gbIntro(intro, out, v, alpha);
            return 1;
        }
        if (gbScreenMap < GB_MIN_MAP_TILES && !gbLastBattle && pk_wide_menus_wide()) {   // EXPAND MENUS
            if (gbDex1Layout(frame, out, v) || gbDeviceLayout(frame, out, v)) return 1;
            gbWholeRows(frame, out, v);
            gbPackLayout(frame, out, v);
        }
        gbFindBoxes(gbScreenMap < GB_MIN_MAP_TILES);
        gbBattleLayout(frame, out, v);
    }
    return 1;
}

/** The view from the frame, the rebuilt scene (gbRaw, at gbMix) and the bars, then the objects that go over the frame. */
static void gbCompose(const uint32_t* frame, uint32_t* out, struct PkWideView v, uint32_t alpha, bool over) {
    int reach[4] = { -v.x, v.x + v.w - GBW, -v.y, v.y + v.h - GBH };

    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j;
        uint32_t* row = out + j * v.w;
        uint32_t fill = gbFillRow[gbClamp(Y, 0, GBH - 1)] | alpha;   // above / below the frame: its top / bottom band
        int ry = Y - gbRawView.y;
        bool rawRow = ry >= 0 && ry < gbRawView.h;
        // The scene as it is (the field, fully in): whole runs from gbRaw, the frame's rows over the middle.
        bool whole = gbMix >= 256 && rawRow && gbRawView.x == v.x && gbRawView.w == v.w;
        if (whole) {
            const uint32_t* raw = gbRaw + ry * gbRawView.w;
            if (Y >= 0 && Y < GBH) {
                int a = -v.x > 0 ? -v.x : 0, b = GBW - v.x < v.w ? GBW - v.x : v.w;   // the frame's columns in the row
                if (a > v.w) a = v.w;
                if (b < a) b = a;
                memcpy(row, raw, (size_t) a * sizeof(uint32_t));
                memcpy(row + a, frame + Y * GBW + v.x + a, (size_t) (b - a) * sizeof(uint32_t));
                memcpy(row + b, raw + b, (size_t) (v.w - b) * sizeof(uint32_t));
            } else {
                memcpy(row, raw, (size_t) v.w * sizeof(uint32_t));
            }
            continue;
        }
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i;
            if (gbOnFrame(X, Y)) {
                int n = (GBW - X) < (v.w - i) ? GBW - X : v.w - i;
                memcpy(row + i, frame + Y * GBW + X, (size_t) n * sizeof(uint32_t));
                i += n - 1;
                continue;
            }
            int rx = X - gbRawView.x, m = gbMix;
            uint32_t scene = 0;
            if (rawRow && rx >= 0 && rx < gbRawView.w) scene = gbRaw[ry * gbRawView.w + rx];
            else m = 0;
            row[i] = m >= 256 ? scene : gbLerp(PK_WIDE_GB_GLOW ? gbGlowAt(frame, X, Y, reach, alpha) : fill, scene, m);
        }
    }
    if (over) for (int k = 0; k < gbNOver; k++) out[gbOver[k]] = gbRaw[gbOver[k]];
}



// --- the magnet train ----------------------------------------------------------------------------------------------
// Crystal's and Gold / Silver's ride between Goldenrod and Saffron (engine/events/magnet_train.asm) is a screen of its own
// (hVBlank VBLANK_CUTSCENE, no map): a BG map drawn once - a 2 x 18 tile pattern repeated across all 32 columns (bushes,
// rails), the train's 20 x 4 tiles over rows 6-9 - shown in three bands, each scrolled by the LCD interrupt's SCX per
// line (wLYOverrides): the bushes and rails at the ride's speed, the train's band where the train is. The strips used to
// be plain bars; now every line runs on at its own scroll, the way a wider screen would show that map, except that the
// train is one train (past its 20 columns the band's pattern goes on, not the train's copy 256 px along). Found by the BG
// map's shape, not by an address: every row the pattern in every column, rows 6-9 the train in the first 20.
#define GB_MT_TRAIN_ROW 6
#define GB_MT_TRAIN_ROWS 4
#define GB_MT_TRAIN_COLS 20
static int gbMtBase;            // the BG map the ride is drawn on
static uint8_t gbMtScx[GBH];    // each line's SCX, as the frame was drawn (gbMtReadScroll)

static bool gbMtFound(void) {
    if (gbGen != 2 || !(gbLcdc & 0x80) || !gbCfg[GB_VBLANK_MODE] || gbHram(gbCfg[GB_VBLANK_MODE]) != 1) return false;
    if (gbScy || ((gbLcdc & 0x20) && gbB->memory.io[GB_REG_WY] < GBH)) return false;   // the ride shows no window, no SCY
    gbMtBase = (gbLcdc & 0x08) ? 0x1C00 : 0x1800;
    const uint8_t* map = gbVram + gbMtBase;
    bool trainSeen = false;
    for (int r = 0; r < 18; r++) {
        const uint8_t* row = map + r * 32;
        bool train = r >= GB_MT_TRAIN_ROW && r < GB_MT_TRAIN_ROW + GB_MT_TRAIN_ROWS;
        for (int c = train ? GB_MT_TRAIN_COLS : 0; c < 32; c++)
            if (row[c] != row[GB_MT_TRAIN_COLS + (c & 1)]) return false;
        for (int c = 0; train && c < GB_MT_TRAIN_COLS && !trainSeen; c++)
            trainSeen = row[c] != row[GB_MT_TRAIN_COLS + (c & 1)];
    }
    return trainSeen;
}

/** The ride's BG pixel at map column `col` (any: 0-19 the train's rows as drawn, 20 / 21 the pattern), pixel (px, y). */
static inline uint32_t gbMtPixel(int col, int px, int y, uint32_t alpha) {
    int at = gbMtBase + (y >> 3) * 32 + col, py = y & 7;
    uint8_t attr = gbCgb ? gbVram[0x2000 + at] : 0;
    if (gbCgb && (attr & 0x20)) px = 7 - px;
    if (gbCgb && (attr & 0x40)) py = 7 - py;
    return gbBgColor(attr, gbTilePixel(gbBgTileBase(gbVram[at], attr), px, py), alpha, false);
}

/** Column X of map line y (0-143) at scroll `scx`: on screen what the hardware shows, past it the train's band carried on
 * from the train where it stands (the scroll read as -128..127: the ride keeps it within 96 px of the screen's edge). */
static inline uint32_t gbMtAt(int X, int scx, int y, uint32_t alpha) {
    int u = X + (int8_t) scx;
    int c = u >= 0 ? u / 8 : (u - 7) / 8;
    int px = u - c * 8;
    if (u < 0 || u >= GB_MT_TRAIN_COLS * 8) c = GB_MT_TRAIN_COLS + (c & 1);
    return gbMtPixel(c, px, y, alpha);
}

/** How many of line Y's pixels the frame shows otherwise than scroll `scx` draws (the player's sprite is a few), up to `stop`. */
static int gbMtMisses(const uint32_t* frame, int Y, int scx, uint32_t alpha, int stop) {
    int miss = 0;
    for (int X = 0; X < GBW && miss < stop; X++) miss += gbMtAt(X, scx, Y, alpha) != frame[Y * GBW + X];
    return miss;
}

/** Each line's SCX as the frame was drawn: the LCD interrupt writes wLYOverrides[LY] after line LY, so line Y shows the
 * value before it, line 0 what VBlank left - but which values RAM holds by now depends on where the frame ended, so the
 * frame's own pixels decide among them (and, failing those, among all 256). */
static void gbMtReadScroll(const uint32_t* frame, uint32_t alpha) {
    uint32_t ly = gbCfg[GB_LY_OVERRIDES];
    int searches = 4;   // a frame none of them fits (a palette written mid-frame) searches a few lines, not all 144
    for (int Y = 0; Y < GBH; Y++) {
        int cand[6], n = 0;
        if (Y) cand[n++] = gbMtScx[Y - 1];   // the band above: the same scroll, most lines
        if (ly) {
            if (Y) cand[n++] = gbRam(ly + (uint32_t) Y - 1);
            cand[n++] = gbRam(ly + (uint32_t) Y);
        }
        cand[n++] = gbScx;
        cand[n++] = gbHram(gbCfg[GB_HSCX]);
        int best = -1, bestMiss = GBW + 1;
        for (int k = 0; k < n && bestMiss; k++) {
            int m = gbMtMisses(frame, Y, cand[k], alpha, bestMiss);
            if (m < bestMiss) { bestMiss = m; best = cand[k]; }
        }
        if (bestMiss > GBW / 8 && searches-- > 0)
            for (int s = 0; s < 256 && bestMiss > GBW / 8; s++) {
                int m = gbMtMisses(frame, Y, s, alpha, bestMiss);
                if (m < bestMiss) { bestMiss = m; best = s; }
            }
        gbMtScx[Y] = (uint8_t) best;
    }
}

/** The ride across the view: each line of the strips at its own scroll; above and below the screen, the bushes' two rows
 * repeated at the top / bottom line's scroll. */
static void gbMagnetTrain(const uint32_t* frame, uint32_t* out, struct PkWideView v, uint32_t alpha) {
    gbMtReadScroll(frame, alpha);
    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j;
        int y = Y < 0 ? ((Y % 16) + 16) % 16 : Y >= GBH ? GBH - 16 + (Y - GBH) % 16 : Y;
        int scx = gbMtScx[gbClamp(Y, 0, GBH - 1)];
        uint32_t* row = out + j * v.w;
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i;
            if (!gbOnFrame(X, Y)) row[i] = gbMtAt(X, scx, y, alpha);
        }
    }
}

// --- Gen 2's Hall of Fame and credits -----------------------------------------------------------------------------
// The credits (engine/movie/credits.asm) are bands of a pattern four tiles wide, repeated across the screen: the dancing
// Pokémon (rows 0-3; Gold / Silver's again in rows 14-17) and two wavy borders the LCD interrupt scrolls (row 4 and row 17,
// Gold / Silver's 13), with the names on plain paper between them. So the strips go on with the pattern, each line at the
// scroll it was drawn with. In the Hall of Fame (engine/events/halloffame.asm) a back picture crosses the screen from right
// to left, then the front picture comes in from the left: one picture on an empty BG map, moved by SCX. It starts and stops
// just past the screen's old edges, inside the strips: there it fades in, and the back picture runs on until it has left
// the view. Both are told by what the BG map holds, so every language works.
#define GB_END_PAPER 0x7F
#define GB_END_FADE 32           // of 256 a frame
#define GB_END_BACK_SCY 0xD0     // the back picture's SCY, its last SCX, its speed
#define GB_END_BACK_STOP 0x70
#define GB_END_BACK_STEP 4

static inline const uint8_t* gbEndMap(void) { return gbVram + ((gbLcdc & 0x08) ? 0x1C00 : 0x1800); }

/** Pixel (px, py) of the BG map's cell (row, col), with that cell's attributes; `tile` in its place, -1 its own. */
static uint32_t gbEndPixel(int row, int col, int tile, int px, int py, uint32_t alpha) {
    const uint8_t* at = gbEndMap() + row * 32 + col;
    uint8_t attr = at[0x2000];
    if (attr & 0x20) px = 7 - px;
    if (attr & 0x40) py = 7 - py;
    return gbBgColor(attr, gbTilePixel(gbBgTileBase(tile < 0 ? *at : tile, attr), px, py), alpha, false);
}

/** The credits' lower border row (17, Gold / Silver 13), 0 when this isn't the credits. */
static int gbCreditsFound(void) {
    const uint8_t* map = gbEndMap();
    int low = map[17 * 32] == 0x20 ? 17 : 13;
    for (int c = 0; c < 32; c++)
        if (map[4 * 32 + c] != 0x24 + (c & 3) || map[low * 32 + c] != 0x20 + (c & 3)) return 0;
    for (int r = 0; r < 4; r++)
        for (int c = 0; c < 20; c++)
            if (map[r * 32 + c] != r * 4 + (c & 3)) return 0;
    return low;
}

static void gbCredits(int low, uint32_t* out, struct PkWideView v, uint32_t alpha) {
    for (int j = 0; j < v.h; j++) {
        int Y = v.y + j, r = Y >> 3;
        bool pattern = r <= 4 || r >= low;
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i;
            if (gbOnFrame(X, Y)) continue;
            uint32_t* o = &out[j * v.w + i];
            if (Y < 0 || Y >= GBH) *o = gbBgColor(0, 2, alpha, false);   // the Pokémon's background
            else if (pattern) {
                int mx = (X + gbLineScx[Y]) & 31;
                *o = gbEndPixel(r, mx >> 3, -1, mx & 7, Y & 7, alpha);
            } else *o = gbEndPixel(r, 0, GB_END_PAPER, X & 7, Y & 7, alpha);
        }
    }
}

struct GbEndPic { int row, col, size; bool back; };   // on the BG map, in tiles

/** The Hall of Fame's picture on its way: tiles down each column from $31 (the back, 6 x 6) or $00 (the front, 7 x 7; yours
 * stands further right than a Pokémon's), and nothing else on the map. */
static bool gbFamePic(struct GbEndPic* pic) {
    static const struct GbEndPic PICS[] = { { 6, 6, 6, true }, { 5, 6, 7, false }, { 5, 12, 7, false } };
    const uint8_t* map = gbEndMap();
    if (!gbLineScx[GBH / 2]) return false;
    for (int k = 0; k < 3; k++) {
        const struct GbEndPic* p = &PICS[k];
        if (gbLineScy[GBH / 2] != (p->back ? GB_END_BACK_SCY : 0)) continue;
        bool is = true;
        for (int r = 0; r < 18 && is; r++)
            for (int c = 0; c < 20 && is; c++) {
                int y = r - p->row, x = c - p->col;
                bool in = y >= 0 && y < p->size && x >= 0 && x < p->size;
                is = map[r * 32 + c] == (in ? (p->back ? 0x31 : 0) + x * p->size + y : GB_END_PAPER);
            }
        if (is) {
            *pic = *p;
            return true;
        }
    }
    return false;
}

static void gbFame(const struct GbEndPic* pic, uint32_t* out, struct PkWideView v, uint32_t alpha) {
    static uint32_t seen, from, moved;   // the last frame a picture was drawn on, its first, the last one it moved on
    static int lastScx, lastRow;
    uint32_t now = (uint32_t) gbB->video.frameCounter;
    int scx = gbLineScx[GBH / 2], size = pic->size * 8;
    bool hidden = gbLive(0) == gbLive(1) && gbLive(0) == gbLive(2) && gbLive(0) == gbLive(3);   // the colours come last
    if (now - seen > 8 || lastRow != pic->row || hidden) from = moved = now;
    if (scx != lastScx) moved = now;
    seen = now;
    lastScx = scx;
    lastRow = pic->row;
    int x0 = pic->col * 8 - scx, y0 = (uint8_t) (pic->row * 8 - gbLineScy[GBH / 2]);
    if (pic->back) {
        if (x0 < pic->col * 8 - GB_END_BACK_STOP) x0 += 256;   // still on its way in from the right
        if (scx == GB_END_BACK_STOP) x0 -= GB_END_BACK_STEP * (int) (now - moved);
    }
    int t = now - from >= 256 / GB_END_FADE ? 256 : (int) (now - from + 1) * GB_END_FADE;
    uint32_t paper = gbBgColor(0, 0, alpha, false);
    for (int j = 0; j < v.h; j++)
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i, Y = v.y + j, x = X - x0, y = Y - y0;
            if (gbOnFrame(X, Y)) continue;
            bool in = x >= 0 && x < size && y >= 0 && y < size && Y < GBH;
            out[j * v.w + i] = in ? gbLerp(paper, gbEndPixel(pic->row + y / 8, pic->col + x / 8, -1, x & 7, y & 7, alpha), t) : paper;
        }
}

/** The strips of the Hall of Fame's moving pictures and the credits; false: another screen. */
static bool gbEnding(uint32_t* out, struct PkWideView v, uint32_t alpha) {
    if (gbGen != 2 || !gbCgb || !(gbLcdc & 0x80) || gbLastBattle) return false;
    if ((gbLcdc & 0x20) && gbB->memory.io[GB_REG_WY] < GBH && gbB->memory.io[GB_REG_WX] < GBW + 7) return false;
    int low = gbCreditsFound();
    struct GbEndPic pic;
    if (low) gbCredits(low, out, v, alpha);
    else if (gbFamePic(&pic)) gbFame(&pic, out, v, alpha);
    else return false;
    return true;
}

// --- Crystal's opening and title --------------------------------------------------------------------------------
// The opening film (engine/movie/intro.asm: CrystalIntro) draws its scenes on whole 32 x 32 BG maps and scrolls them, the
// forest's trees and grass at two speeds (SCX per line), and the title's logo comes in from both sides, every other
// line from the left and the rest from the right (TitleScreenEntrance). So a wider screen has a picture to show: each line
// of the strips goes on at the scroll that line was drawn with (gbLineScx), the sprites past the edges where OAM has them.
// The film is told by the bank its loop runs in with WRAM bank 5 switched in (OPTION shares the ROM bank, not the WRAM
// one); the title by its logo in the BG map, tiles $80 on, 20 columns from (0, 3).
#define GB_IN_ROM_BANK 0x39
#define GB_IN_WRAM_BANK 5
#define GB_IN_WRAP 208           // an object from here on is left of the screen (OAM x is a byte: 48 px either side)
#define GB_IN_LOGO_ROW 3
#define GB_IN_LOGO_ROWS 2        // of its 7: the game copies them in by thirds of the screen as the logo starts to move
#define GB_IN_LOGO_TILE 0x80
#define GB_IN_LAG 2
#define GB_IN_GS_ROM_BANK 0xFF9F // pokegold's hROMBank, hInMenu (OPTION sets it), hLCDCPointer, hSCX, hSCY
#define GB_IN_GS_IN_MENU 0xFFAC
#define GB_IN_GS_LCD_PTR 0xFFC8
#define GB_IN_GS_SCX 0xFFD1
#define GB_IN_GS_SCY 0xFFD2
enum { GB_IN_NONE, GB_IN_FILM, GB_IN_TITLE, GB_IN_GS_FILM, GB_IN_GS_TITLE,
       GB_IN_BARS, GB_IN_RB_TITLE, GB_IN_Y_KICK, GB_IN_Y_SURF, GB_IN_Y_SKY };

/** Gold / Silver's title by its attributes (FillTitleScreenPals): the logo's palette in 20 columns, the clouds' in all 32. */
static bool gbInGsTitle(void) {
    const uint8_t* at = gbVram + 0x3800;
    for (int c = 0; c < 32; c++)
        if (at[c] != (c < 20) || at[5 * 32 + c] != (c < 20) || at[12 * 32 + c] != 4 || at[16 * 32 + c] != 4) return false;
    return gbHram(GB_IN_GS_LCD_PTR) == 0x43 && !(gbLcdc & 0x08);   // SCX per line
}

// Gen 1, by what the BG map holds (the same in every language): the black bars over and under the GAME FREAK logo, the
// fight and Yellow's running PIKACHU; Red / Blue's title by its logo; Yellow's other scenes.
#define GB_IN1_ROM_BANK 0xFFB8       // hLoadedROMBank
#define GB_IN1_FILM_BANK 0x3E        // Yellow's film
static bool gbInRows(const uint8_t* map, int from, int to, int cols, int tile) {
    for (int j = from; j < to; j++)
        for (int i = 0; i < cols; i++) if (map[j * 32 + i] != tile) return false;
    return true;
}

static int gbIntro1Now(void) {
    const uint8_t* map = gbVram + ((gbLcdc & 0x08) ? 0x1C00 : 0x1800);
    bool film = gbHram(GB_IN1_ROM_BANK) == GB_IN1_FILM_BANK;
    if (gbLcdc & 0x08) return !(gbLcdc & 0x20) && gbInRows(map, 0, 4, 32, 1) && gbInRows(map, 14, 18, 32, 1) ? GB_IN_BARS : GB_IN_NONE;
    if (film) {
        if (gbInRows(map, 0, 4, 20, 1) && gbInRows(map, 14, 18, 20, 1)) return GB_IN_BARS;
        if (gbInRows(map, 0, 6, 32, 0) && map[6 * 32 + 20] == 0x90 && map[11 * 32 + 25] == 0xE5) return GB_IN_Y_KICK;
        if (gbInRows(map, 0, 3, 32, 0) && map[3 * 32] == 0x20 && map[3 * 32 + 31] == 0x21 && gbInRows(map, 4, 20, 32, 0x10)) return GB_IN_Y_SURF;
        if (gbInRows(map, 0, 4, 32, 2) && map[7 * 32 + 31] == 2 && gbInRows(map, 14, 18, 32, 0)) return GB_IN_Y_SKY;
    }
    for (int j = 0; j < 6; j++)
        for (int i = 0; i < 16; i++) if (map[(j + 1) * 32 + i + 2] != 0x80 + j * 16 + i) return GB_IN_NONE;
    return GB_IN_RB_TITLE;
}

static int gbIntroNow(void) {
    if (gbGen == 1) return (gbLcdc & 0x80) ? gbIntro1Now() : GB_IN_NONE;
    if (gbGen != 2 || gbPolished || gbCfg[GB_CLEAR] || !gbCgb || !(gbLcdc & 0x80)) return GB_IN_NONE;
    if (gbCfg[GB_LY_OVERRIDES] == 0xC700) {
        if (gbHram(GB_IN_GS_ROM_BANK) == GB_IN_ROM_BANK && !gbHram(GB_IN_GS_IN_MENU)) return GB_IN_GS_FILM;
        return gbInGsTitle() ? GB_IN_GS_TITLE : GB_IN_NONE;
    }
    if (gbCfg[GB_LY_OVERRIDES] != 0x5D100) return GB_IN_NONE;
    if (gbHram(0xFF9D) == GB_IN_ROM_BANK && (gbB->memory.io[GB_REG_SVBK] & 7) == GB_IN_WRAM_BANK) return GB_IN_FILM;
    const uint8_t* map = gbVram + ((gbLcdc & 0x08) ? 0x1C00 : 0x1800) + GB_IN_LOGO_ROW * 32;
    for (int r = 0; r < GB_IN_LOGO_ROWS; r++)
        for (int c = 0; c < 20; c++)
            if (map[r * 32 + c] != (uint8_t) (GB_IN_LOGO_TILE + r * 20 + c)) return GB_IN_NONE;
    return GB_IN_TITLE;
}

/** gbIntroNow, and a film a frame's lag ended in another bank's code for stays one. */
static int gbIntroFound(void) {
    static int last;
    static uint32_t at;
    uint32_t now = (uint32_t) gbB->video.frameCounter;
    int kind = gbIntroNow();
    if (kind) {
        last = kind;
        at = now;
    } else if ((gbLcdc & 0x80) && (last == GB_IN_FILM || last == GB_IN_GS_FILM || (last >= GB_IN_BARS && last != GB_IN_RB_TITLE)) && now - at <= GB_IN_LAG) return last;
    return kind;
}

/** A Super Game Boy's colour for colour `i` at (X, Y): its palettes go by the screen's cells, past the screen the nearest's. */
static inline uint32_t gbInSgb(int i, int X, int Y, uint32_t alpha) {
    int x = gbClamp(X, 0, GBW - 1), p = gbR->d.sgbAttributes[(x >> 5) + 5 * (Y >> 3)] >> (6 - ((x >> 2) & 6));
    return gbOpaque(gbPaletteRaw((p & 3) << 2 | gbR->lookup[i]), alpha);
}
static inline bool gbInIsSgb(void) { return (gbR->model & (GB_MODEL_SGB | GB_MODEL_CGB)) == GB_MODEL_SGB && gbR->d.sgbAttributes; }

/** The BG map's pixel (mx, my); its colour index and priority in `under`. */
static inline uint32_t gbInMap(int mx, int my, uint32_t alpha, uint8_t* under) {
    int at = ((gbLcdc & 0x08) ? 0x1C00 : 0x1800) + (my >> 3) * 32 + (mx >> 3);
    uint8_t attr = gbVram[0x2000 + at];
    int px = (attr & 0x20) ? 7 - (mx & 7) : mx & 7, py = (attr & 0x40) ? 7 - (my & 7) : my & 7;
    int idx = gbTilePixel(gbBgTileBase(gbVram[at], attr), px, py);
    *under = (uint8_t) (idx | (attr & 0x80));
    return gbBgColor(attr, idx, alpha, false);
}

// The close-up's picture ends with the map, at the screen's old right edge, in the middle of the mane: past it its lines
// run on as curves of ours in the picture's own colours. Per line: its row in the map's last column, where it goes
// (1/1000 px a column, and that times the column), and the row in that column whose colour is under it.
#define GB_IN_CLOSE_TOP 24
#define GB_IN_CLOSE_END 120
static const struct { int16_t y, slope, bend, under; } GB_IN_MANE[] = {
    { 26, -550, 0, 27 }, { 41, -350, 20, 42 }, { 66, -250, 15, 67 }, { 85, 100, -15, 86 }, { 91, 200, -20, 92 }, { 97, 120, 0, 98 }
};
#define GB_IN_LINES ((int) (sizeof GB_IN_MANE / sizeof GB_IN_MANE[0]))

static int gbInManeY(int k, int x) {
    return GB_IN_MANE[k].y + (GB_IN_MANE[k].slope * x + GB_IN_MANE[k].bend * x * x / 10 + 100500) / 1000 - 100;
}

/** The close-up's pixel x columns past the map's last one. */
static uint32_t gbInMane(int x, int my, uint32_t alpha, uint8_t* under) {
    if (my < GB_IN_CLOSE_TOP || my >= GB_IN_CLOSE_END) return gbInMap(255, my, alpha, under);
    int from = GB_IN_CLOSE_TOP;
    for (int k = 0; k < GB_IN_LINES; k++) {
        int y = gbInManeY(k, x), was = gbInManeY(k, x - 1);   // as tall as its step from the column before
        int top = was < y ? was + 1 : y, end = was > y ? was - 1 : y;
        if (my >= top && my <= end) return gbInMap(255, GB_IN_MANE[k].y, alpha, under);
        if (my > y) from = GB_IN_MANE[k].under;
    }
    return gbInMap(255, from, alpha, under);
}

// The film's scenes (wJumptableIndex) whose sprites need more than OAM's place for them, which is a byte (48 px either side):
//  - SUICUNE's silhouette runs right to left. Before its dash across the still forest it waits just past the right edge,
//    and both runs end once the screen's own edge hid most of it. So where it is comes from wGlobalAnimXOffset; waiting, it
//    is as far out as its dash (8 px a frame) needs to come in from the view's edge, and gone, it runs on until it's out.
//  - The ground's motion lines, a zigzag of 20 sprites 8 px apart, repeat every 64 px.
#define GB_IN_SCENE 0xCF63           // wJumptableIndex, wIntroSceneFrameCounter after it
#define GB_IN_ANIM_X 0xC3C0          // wGlobalAnimXOffset
#define GB_IN_DASH 7                 // IntroScene8
#define GB_IN_DASH_AT 0x41           // ... its frame counter as the dash is first drawn
#define GB_IN_RUN 13                 // IntroScene14
#define GB_IN_JUMP 15                // IntroScene16
#define GB_IN_CLOSE 17               // IntroScene18, still up as IntroScene19 begins
#define GB_IN_BACK 19                // IntroScene20
#define GB_IN_JUMP_LINE 0x80         // the motion lines' tile in each
#define GB_IN_BACK_LINE 0xFF
#define GB_IN_OBJS 200
static struct GbObj gbInObj[GB_IN_OBJS];
static int gbInN;
static struct GbObj gbInRunner[40];  // the silhouette as last drawn, for after the game drops it
static int gbInRunnerY, gbInRunnerDy;
static uint32_t gbInRunnerAt;

static void gbInReadObjs(int kind, int viewX) {
    int scene = kind == GB_IN_FILM ? gbRam(GB_IN_SCENE) : -1;
    uint32_t now = (uint32_t) gbB->video.frameCounter;
    bool runs = scene == GB_IN_DASH || scene == GB_IN_RUN;
    int lo = GB_IN_WRAP - 256, dx = 0, n = 0, top = GBH;
    if (runs) {
        int at = gbRam(GB_IN_ANIM_X);
        lo = (scene == GB_IN_DASH ? at - 80 : at ? at - 208 : 48) - 16;   // a little left of its leftmost sprite
        int wait = GB_IN_DASH_AT - gbRam(GB_IN_SCENE + 1);
        if (scene == GB_IN_DASH && wait > 0) dx = wait * 8;
    }
    gbInN = 0;
    for (int i = 0; i < 40; i++) {
        const uint8_t* o = &gbB->video.oam.raw[i * 4];
        if (!o[0] || o[0] >= GBH + 16) continue;
        int x = o[1] - 8;
        while (x < lo) x += 256;
        while (x >= lo + 256) x -= 256;
        struct GbObj ob = { x + dx, o[0] - 16, o[2], o[3], -1, false };
        gbInObj[gbInN++] = ob;
        if (runs) {
            gbInRunner[n++] = ob;
            if (ob.y < top) top = ob.y;
        }
        if ((scene == GB_IN_JUMP && o[2] == GB_IN_JUMP_LINE) || (scene == GB_IN_BACK && o[2] == GB_IN_BACK_LINE)) {
            int step = ob.x >= GBW - 64 ? 64 : ob.x < 64 ? -64 : 0;   // the outer 64 px each side, twice more
            for (int k = 1; step && k <= 2 && gbInN < GB_IN_OBJS; k++) {
                gbInObj[gbInN] = ob;
                gbInObj[gbInN++].x += k * step;
            }
        }
    }
    if (n) {
        gbInRunnerDy = gbInRunnerN && now - gbInRunnerAt == 1 ? top - gbInRunnerY : 0;
        gbInRunnerY = top;
        gbInRunnerN = n;
        gbInRunnerAt = now;
    } else if (gbInRunnerN) {
        int gone = (int) (now - gbInRunnerAt);
        bool seen = false;
        for (int i = 0; i < gbInRunnerN && gone > 0 && gone < 20 && kind == GB_IN_FILM; i++) {
            struct GbObj ob = gbInRunner[i];
            ob.x -= gone * 8;
            ob.y += gone * gbInRunnerDy;
            seen |= ob.x + 8 > viewX;
            if (gbInN < GB_IN_OBJS) gbInObj[gbInN++] = ob;
        }
        if (!seen) gbInRunnerN = 0;
    }
}

// Gold / Silver's film (pokegold's engine/movie/intro.asm: the sea, the grass, the fire) and title. The same strips from whole
// 32-column maps; here the sprites need the most: the game makes them just past the screen's edge and drops them past the
// other, both inside the strips. So each is followed from frame to frame (OAM's x is a byte: where it was tells which side
// it's on), one about to be made is drawn on its way in (when comes from the scene's own scroll), one dropped goes on
// until it's out.
#define GB_IN_GS_SCENE 0xCB10        // wIntroJumptableIndex
#define GB_IN_GS_COUNT1 0xCB17       // wIntroFrameCounter1, 2 after it
#define GB_IN_GS_RISE 2              // IntroScene3: up to the surface, MAGIKARP, LAPRAS
#define GB_IN_GS_SURF 3
#define GB_IN_GS_GRASS 6             // IntroScene7: the scroll to JIGGLYPUFF; 8: PIKACHU
#define GB_IN_GS_ATTACK 7
#define GB_IN_GONE 32
struct GbInTrack { int x, y, tile, attr; };
static struct GbInTrack gbInWas[40], gbInGone[GB_IN_GONE];
static int gbInWasN, gbInGoneN;
static uint32_t gbInWasAt;

static void gbInAdd(int x, int y, int tile, int attr) {
    if (gbInN < GB_IN_OBJS) gbInObj[gbInN++] = (struct GbObj) { x, y, tile, attr, -1, false };
}

/** A MAGIKARP as IntroScene3 makes it, w frames before: 2 px a frame, the scene sinking 1 in 2. */
static void gbInFish(int x, int y, int w) {
    int t = (w >> 3) & 1 ? 0x4D : 0x2D;
    for (int k = 0; k < 6; k++) gbInAdd(x - 2 * w + 16 - 8 * (k % 3), y - w / 2 + 8 * (k / 3), t + k % 3 + 16 * (k / 3), 0x21);
}

static void gbInComing(int scene) {
    int c1 = gbRam(GB_IN_GS_COUNT1), c2 = gbRam(GB_IN_GS_COUNT1 + 1);
    if (scene == GB_IN_GS_RISE) {
        int clock = 2 * gbHram(GB_IN_GS_SCY) - (c2 & 1), w = clock - 253;   // a frame each
        if (w > 0 && w <= 32) {
            gbInFish(-50, 80, w);
            gbInFish(-18, 63, w);
            gbInFish(-82, 104, w);
        }
        w = clock - 190;
        if ((w > 0 && w <= 32) || (!w && c1 == 6)) {
            gbInFish(-34, 97, w);
            gbInFish(-82, 128, w);
        }
        w = clock - 94;
        static const uint8_t COLS[6] = { 3, 3, 4, 5, 6, 6 };
        if ((w > 0 && w <= 160) || (!w && c1 == 3))
            for (int j = 0; j < 6; j++)
                for (int i = 0; i < COLS[j]; i++) gbInAdd(159 + w / 2 + 8 * i, 40 - w / 2 + 8 * j, 16 * j + i, j < 3 ? 0 : 0x80);
    } else if (scene == GB_IN_GS_GRASS || (scene == GB_IN_GS_ATTACK && c1 >= 0xFE)) {
        int w = c1 == 0xFE ? 1 : 2;
        if (scene == GB_IN_GS_GRASS) {
            w = 3;
            for (int x = gbHram(GB_IN_GS_SCX), c = c2; w < 160; c++, w++)   // 3 px in 4 frames
                if (c & 3 && !x--) break;
        }
        static const uint8_t BODY[4] = { 0x40, 0x44, 0x44, 0x4C }, TAIL[4] = { 0x80, 0x85, 0x8A, 0x85 };
        static const uint8_t TX[5] = { 40, 48, 32, 40, 32 }, TY[5] = { 0, 0, 8, 8, 16 };
        int pose = ((160 - w) >> 2) & 3;
        for (int k = 0; k < 16; k++) gbInAdd(167 + w + 8 * (k & 3), 80 + 8 * (k >> 2), BODY[pose] + (k & 3) + 16 * (k >> 2), 0);
        for (int k = 0; k < 5; k++) gbInAdd(167 + w + TX[k], 80 + TY[k], TAIL[pose] + k, 0);
    }
}

static void gbInReadGs(int kind, int x0, int x1) {
    int scene = kind == GB_IN_GS_FILM ? gbRam(GB_IN_GS_SCENE) : -1;
    uint32_t now = (uint32_t) gbB->video.frameCounter;
    int dt = (int) (now - gbInWasAt), n = 0;
    if (dt < 0 || dt > 8) gbInWasN = gbInGoneN = 0;
    bool gold = kind == GB_IN_GS_TITLE && gbB->memory.rom[0x13C] == 'G';
    struct GbInTrack cur[40];
    gbInN = 0;
    for (int i = 0; i < 40; i++) {
        const uint8_t* o = &gbB->video.oam.raw[i * 4];
        if (!o[0] || o[0] >= GBH + 16) continue;
        struct GbInTrack t = { o[1] - 8, o[0] - 16, o[2], o[3] };
        int near = 8 + 5 * dt, side = 0;
        bool known = false;
        for (int k = 0; k < gbInWasN; k++) {
            int d = (int8_t) (t.x - gbInWas[k].x), e = t.y - gbInWas[k].y;
            if (d < 0) d = -d;
            if (e < 0) e = -e;
            if (d + e >= near) continue;
            near = d + e;
            side = gbInWas[k].x + (int8_t) (t.x - gbInWas[k].x);
            known = true;
        }
        if (known) t.x = side;
        else if (t.x >= (scene == GB_IN_GS_RISE && (t.attr & 1) ? 128 : scene == GB_IN_GS_GRASS ? 176 : scene == GB_IN_GS_ATTACK ? 256 : GB_IN_WRAP)) t.x -= 256;
        cur[n++] = t;
        gbInAdd(t.x, t.y, t.tile, t.attr);
    }
    // A title frame the game was late for shows the last one's sprites again: nothing moves on it.
    if (kind == GB_IN_GS_TITLE && dt && n == gbInWasN && !memcmp(cur, gbInWas, n * sizeof *cur)) {
        dt = 0;
        gbInWasAt = now;
    }
    // Dropped in a strip: none of this frame's is next to where it was.
    bool leaves = scene == GB_IN_GS_SURF || scene == GB_IN_GS_SURF + 1 || scene == GB_IN_GS_ATTACK || kind == GB_IN_GS_TITLE;
    for (int k = 0; k < gbInWasN && dt && leaves; k++) {
        const struct GbInTrack* w = &gbInWas[k];
        if (kind == GB_IN_GS_TITLE ? w->x < GBW - 16 || w->tile < 0xF8 : w->x > -8) continue;
        bool here = false;
        for (int i = 0; i < n && !here; i++) {
            int d = cur[i].x - w->x, e = cur[i].y - w->y;
            here = kind == GB_IN_GS_TITLE ? d >= 0 && d <= 5 * dt && e >= -6 * dt && e <= 6 * dt && cur[i].tile >= 0xF8 && (gold || cur[i].tile == w->tile)
                                          : d >= -3 - 2 * dt && d <= 3 && e >= -5 && e <= 5;
        }
        if (!here && gbInGoneN < GB_IN_GONE) gbInGone[gbInGoneN++] = *w;
    }
    int m = 0;
    for (int k = 0; k < gbInGoneN; k++) {
        struct GbInTrack g = gbInGone[k];
        if (kind == GB_IN_GS_TITLE) {
            g.x += 4 * dt;
            if (gold) g.y += dt;
        } else g.x -= (scene <= GB_IN_GS_SURF + 1 ? 3 : 2) * dt;
        if (g.x + 8 <= x0 || g.x >= x1) continue;
        gbInGone[m++] = g;
        gbInAdd(g.x, g.y, g.tile, g.attr);
    }
    gbInGoneN = m;
    if (dt) {
        memcpy(gbInWas, cur, sizeof cur);
        gbInWasN = n;
        gbInWasAt = now;
    }
    gbInComing(scene);
}

/** A map column past the 32, where Gold / Silver's maps don't join up: the sea floor's cliff turns back, the grass's bushes
 * go on from where the same ones stand in the map. */
static int gbInGsColumn(int mx, int my) {
    int scene = gbRam(GB_IN_GS_SCENE), scy = gbHram(GB_IN_GS_SCY), row = my >> 3;
    if (mx > 255 && row >= 9 && row < 20 && (scene < GB_IN_GS_RISE || (scene == GB_IN_GS_RISE && (!scy || scy > 0xA8)))) return 511 - mx;
    if ((row == 6 || row == 7) && scene >= GB_IN_GS_GRASS - 1 && scene < GB_IN_GS_GRASS + 3) return mx < 0 ? mx + 160 : mx > 255 ? mx - 224 : mx;
    return mx & 255;
}

// Red / Blue's title: the version's name slides in from just past the screen's right edge after a pause, so it's drawn on its
// way there from the pause on (its tiles from the cart: PrintGameVersionOnTitleScreen); the POKéMON that leaves is covered up
// with its tail still at the left edge, so it goes on until it's out.
#define GB_IN_RB_VERSION 0x4598      // ld hl, the tile map's place; ld de, the tiles; jp PlaceString - in every language
#define GB_IN_RB_PAUSE 36            // frames from the logo's last bounce to the name's first
#define GB_IN_RB_MON 72              // the POKéMON's lines, to ..
#define GB_IN_RB_MON_END 136
static uint32_t gbInRbAt, gbInRbSeen;   // the last frame the logo moved on, the last one looked at
static int gbInRbOut, gbInRbAhead;      // how far left the leaving POKéMON is; how far right of its place the name is

static void gbInRbTick(void) {
    uint32_t now = (uint32_t) gbB->video.frameCounter;
    int dt = (int) (now - gbInRbSeen), out = (int8_t) gbLineScx[GB_IN_RB_MON + 8];
    if (!dt) return;
    if (dt < 0 || dt > 8) {
        gbInRbOut = 0;
        gbInRbAt = now - 1000;
    }
    gbInRbSeen = now;
    if (gbLineScy[0]) gbInRbAt = now;
    int left = GB_IN_RB_PAUSE - (int) (now - gbInRbAt);
    gbInRbAhead = left > 0 && now != gbInRbAt ? 112 + 4 * left : 0;
    if (out > 0) gbInRbOut = out;
    else if (gbInRbOut > 80 && gbInRbOut < 256) gbInRbOut += 9 * dt;
    else gbInRbOut = 0;
}

static uint32_t gbInRbTitle(int X, int Y, uint32_t alpha, uint8_t* under) {
    int scx = (int8_t) gbLineScx[Y], my = (Y + gbLineScy[Y]) & 255;
    if (Y >= GB_IN_RB_MON && Y < GB_IN_RB_MON_END) {
        if (gbLineScx[GB_IN_RB_MON + 8] != gbLineScx[GB_IN_RB_MON_END - 8]) scx = 0;   // it starts in the middle of a frame
        if (X < 0 && gbInRbOut) scx = gbInRbOut;
    }
    const uint8_t* code = gbRom(GB_IN_RB_VERSION, 7);
    if (gbInRbAhead && Y >= 64 && Y < 72 && code && code[0] == 0x21 && code[2] == 0xC4 && code[3] == 0x11) {
        int col = ((X - gbInRbAhead) >> 3) - (code[1] - 0x40), px = (X - gbInRbAhead) & 7;
        const uint8_t* text = gbRom(code[4] | code[5] << 8, 12);
        for (int k = 0; text && k < 12 && text[k] != 0x50; k++)
            if (k == col) {
                int idx = gbTilePixel(gbBgTileBase(text[k], 0), px, Y & 7);
                *under = (uint8_t) idx;
                return gbBgColor(0, idx, alpha, false);
            }
    }
    int mx = X + scx;
    return gbInMap(mx >= 0 && mx < GBW ? mx : 255, my, alpha, under);
}

/** Yellow's and Red / Blue's other scenes: the map's column for the screen's X. */
static int gbIn1Column(int kind, int X, int Y) {
    int mx = X + gbLineScx[Y], end = kind == GB_IN_BARS && !(gbLcdc & 0x08) ? GBW : 256;
    if (kind == GB_IN_Y_SURF) return mx & 255;
    // The clouds' picture is the screen's 20 columns: it turns back at both ends.
    if (kind == GB_IN_Y_SKY && mx < 0 && Y >= 64 && Y < 72) return 0;   // a small cloud's lower half is there
    if (kind == GB_IN_Y_SKY) return Y < 64 ? (mx >= 0 && mx < GBW ? mx : 255) : mx < 0 ? -1 - mx : mx >= GBW ? 2 * GBW - 1 - mx : mx;
    return mx >= 0 && mx < end ? mx : 0;
}

static void gbIntro(int kind, uint32_t* out, struct PkWideView v, uint32_t alpha) {
    static uint8_t under[PK_WIDE_MAX_VIEW_W], done[PK_WIDE_MAX_VIEW_W];
    bool tall = gbLcdc & 0x04, close = kind == GB_IN_FILM && (gbRam(GB_IN_SCENE) == GB_IN_CLOSE || gbRam(GB_IN_SCENE) == GB_IN_CLOSE + 1);
    bool sgb = gbInIsSgb();
    if (kind == GB_IN_RB_TITLE) gbInRbTick();
    if (kind >= GB_IN_BARS) {
        // OAM's x is a byte: Yellow's lines cross the screen round and round, so a sprite is on both sides of it.
        gbInN = 0;
        for (int i = 0; i < 40; i++) {
            const uint8_t* o = &gbB->video.oam.raw[i * 4];
            if (!o[0] || o[0] >= GBH + 16) continue;
            gbInAdd(o[1] - 8, o[0] - 16, o[2], o[3]);
            gbInAdd(o[1] - 264, o[0] - 16, o[2], o[3]);
        }
    } else if (kind >= GB_IN_GS_FILM) gbInReadGs(kind, v.x, v.x + v.w);
    else gbInReadObjs(kind, v.x);
    for (int Y = v.y < 0 ? 0 : v.y; Y < GBH && Y < v.y + v.h; Y++) {
        // The title at rest is the screen's own 20 columns on black: the bars are that black already.
        if (kind == GB_IN_TITLE && !gbLineScx[Y]) continue;
        uint32_t* row = out + (Y - v.y) * v.w;
        int my = (Y + gbLineScy[Y]) & 255;
        for (int i = 0; i < v.w; i++) {
            int X = v.x + i, mx = X + gbLineScx[Y];
            done[i] = gbOnFrame(X, Y);
            if (done[i]) continue;
            if (kind == GB_IN_RB_TITLE) row[i] = gbInRbTitle(X, Y, alpha, &under[i]);
            else if (kind >= GB_IN_BARS) row[i] = gbInMap(gbIn1Column(kind, X, Y), my, alpha, &under[i]);
            else if (close && mx > 255) row[i] = gbInMane(mx - 255, my, alpha, &under[i]);
            else if (kind == GB_IN_TITLE) {   // one logo from each side, not the map's next round
                mx = X + (int8_t) gbLineScx[Y];
                row[i] = gbInMap(mx >= 0 && mx < GBW ? mx : 255, my, alpha, &under[i]);
            } else if (kind == GB_IN_GS_FILM) row[i] = gbInMap(gbInGsColumn(mx, my), my, alpha, &under[i]);
            else row[i] = gbInMap(close && mx < 0 ? 0 : mx & 255, my, alpha, &under[i]);
            if (sgb) row[i] = gbInSgb(under[i] & 3, X, Y, alpha);
        }
        if (!(gbLcdc & 0x02)) continue;
        for (int n = 0; n < gbInN; n++) {
            const struct GbObj* o = &gbInObj[n];
            int fy = Y - o->y;
            if (fy < 0 || fy >= (tall ? 16 : 8)) continue;
            if (o->attr & 0x40) fy = (tall ? 15 : 7) - fy;
            uint32_t base = (uint32_t) (tall ? o->tile & ~1 : o->tile) * 16 + ((gbCgb && (o->attr & 8)) ? 0x2000u : 0u);
            for (int k = 0; k < 8; k++) {
                int i = o->x + k - v.x;
                if (i < 0 || i >= v.w || done[i]) continue;
                int idx = gbTilePixel(base, (o->attr & 0x20) ? 7 - k : k, fy);
                if (!idx) continue;
                done[i] = 1;
                if ((gbLcdc & 0x01) && (under[i] & 3) && ((under[i] | o->attr) & 0x80)) continue;
                row[i] = sgb ? gbInSgb(0x20 + ((o->attr >> 4) & 1) * 4 + idx, o->x + k, Y, alpha) : gbObjColor((uint8_t) o->attr, idx, alpha);
            }
        }
    }
}

// --- the battle transition ---------------------------------------------------------------------------------
// Crystal's and Gold / Silver's DoBattleTransition (engine/battle/battle_transition.asm) runs on the field with hVBlank =
// VBLANK_CUTSCENE, one step of its jumptable (wJumptableIndex) a frame or more: the flashes (the palettes, which the
// strips follow by themselves), a trainer's Poké Ball (every tile turned to palette 7, the ball's squares in the middle),
// then one of four ways to black - the cave's wave (SCX per line), the stronger cave foe's zoom (a box of black tiles
// growing from the middle), the spin (black wedges clockwise from 9 o'clock) and the stronger foe's speckle (random black
// tiles). The game draws them in its own 20 x 18 tiles; as they cover the screen it stops matching the field, and the
// strips used to dissolve into flat bars. Now the strips keep the field where it was (it doesn't move) and the same way to
// black runs across the whole view, timed by the game's own step: the wave moves the strips' lines with the screen's, the
// spin sweeps the whole view by angle, the zoom's box grows to the view's edges in the game's nine steps, the speckle
// blacks out the strips' tiles as thickly as the screen's.
enum { GB_TR_NONE, GB_TR_FIELD, GB_TR_WAVE, GB_TR_ZOOM, GB_TR_SPIN, GB_TR_SPECKLE, GB_TR_EDGES, GB_TR_DONE };
#define GB_TR_SQUARE 0xFE    // BATTLETRANSITION_SQUARE: the Poké Ball's tiles
#define GB_TR_BLACK 0xFF     // BATTLETRANSITION_BLACK

static int gbTrKind, gbTrLast, gbTrCounter;
static bool gbTrTrainer;
static bool gbTrBlackout;    // the transition went to black: the strips stay black (no field fading out) until a match
static bool gbTrFieldOk;     // the field was matched since this transition began: gbTrOx / gbTrOy are where it is

static inline bool gbTrOutro(void) { return gbTrKind >= GB_TR_WAVE && gbTrKind <= GB_TR_EDGES; }

/** This frame's step of the battle transition (gbTrKind: NONE outside one). */
static void gbReadTransition(void) {
    gbTrKind = GB_TR_NONE;
    gbTrTrainer = false;
    if (gbGen == 1) {
        // Red / Blue / Yellow keep no step in RAM: BattleTransition loads its solid black tile as tile $FF (where the
        // font's 9 is otherwise) and each kind writes that tile into the screen, a few at a time. The black tiles on
        // screen are the state; the strips carry each row's and column's edge tile on (GB_TR_EDGES).
        bool solid = true;
        for (int k = 0; k < 16 && solid; k++) solid = gbVram[0x0FF0 + k] == 0xFF;
        bool any = false;
        for (int j = 0; j < 18 && !any && solid; j++)
            for (int i = 0; i < 20 && !any; i++) any = (gbScreen[j][i] & 0xFF) == GB_TR_BLACK;
        gbTrKind = solid && any ? GB_TR_EDGES : GB_TR_FIELD;
        if (gbTrKind == GB_TR_FIELD && gbTrLast != GB_TR_EDGES) gbTrFieldOk = false;
        gbTrLast = gbTrKind;
        return;
    }
    if (gbGen != 2 || gbPolished || !gbCfg[GB_TRANSITION] || gbHram(gbCfg[GB_VBLANK_MODE]) != 1) {
        gbTrLast = GB_TR_FIELD;
        gbTrFieldOk = false;
        return;
    }
    int step = gbRam(gbCfg[GB_TRANSITION]);
    if (step > 0x20) {   // JUMPTABLE_EXIT: the screen black while the battle loads - the strips with it, not the field again
        if (gbTrLast >= GB_TR_WAVE) { gbTrKind = GB_TR_DONE; gbTrBlackout = true; }
        return;
    }
    gbTrCounter = gbRam(gbCfg[GB_TRANSITION] + 1);
    // The way to black is the last step of each kind; FINISH (0x20) is the frame after it, still showing it.
    gbTrKind = step == 0x08 ? GB_TR_WAVE : step == 0x0F ? GB_TR_ZOOM : step == 0x17 ? GB_TR_SPIN
             : step == 0x1F ? GB_TR_SPECKLE : step == 0x20 ? gbTrLast : GB_TR_FIELD;
    gbTrLast = gbTrKind;
    // A trainer's: LoadPokeBallGraphics (each kind's first step) turns every tile to palette 7 as it draws the ball. The
    // magnet train shares hVBlank and the jumptable (steps 0-6): before the way to black, only with the ball on screen.
    if (gbRam(gbCfg[GB_TRAINER_CLASS]) && step) {
        bool ball = gbTrOutro();
        for (int j = 0; j < 18 && !ball; j++)
            for (int i = 0; i < 20 && !ball; i++) ball = (gbScreen[j][i] & 0xFF) == GB_TR_SQUARE;
        gbTrTrainer = ball;
    }
}

static inline bool gbTrScreenBlack(int i, int j) {
    return i >= 0 && i < 20 && j >= 0 && j < 18 && (gbScreen[j][i] & 0xFF) == GB_TR_BLACK;
}

/** The zoom's box on screen: k (0-8) of ZoomToBlack's boxes, 4 + 2k x 2 + 2k tiles round the middle, -1 for none yet. */
static int gbTrZoomStep(void) {
    for (int k = 8; k >= 0; k--)
        if (gbTrScreenBlack(8 - k, 8) && gbTrScreenBlack(11 + k, 9)) return k;
    return -1;
}

/** Whether the transition has tile (ci, cj) black, in the frame's tile grid (0-19 x 0-17 on screen, past it in the
 * strips). `kind`'s state: spin `a` = the angle swept (degrees x 16), zoom `a` / `b` = the box's half size (px x 16),
 * speckle `a` = how many of 4096 tiles are black. */
static bool gbTrCellBlack(int ci, int cj, int sx, int sy, int a, int b) {
    int cx = ci * 8 - sx + 4 - GBW / 2, cy = cj * 8 - sy + 4 - GBH / 2;   // the tile's middle from the screen's
    switch (gbTrKind) {
    case GB_TR_SPIN: {
        // Clockwise from 9 o'clock: 0 west, 90 north, 180 east, 270 south (SpinToBlack's quadrants, five wedges each).
        float deg = atan2f((float) -cy, (float) cx) * (180.0f / 3.14159265f);   // counter-clockwise from east
        float from = 180.0f - deg;
        if (from < 0) from += 360.0f;
        if (from >= 360.0f) from -= 360.0f;
        return from * 16.0f < (float) a;
    }
    case GB_TR_ZOOM:
        return a > 0 && abs(cx) * 16 < a && abs(cy) * 16 < b;
    case GB_TR_EDGES:   // Gen 1: the screen's nearest tile (a row's edge tile beside it, a column's above / below it)
        return gbTrScreenBlack(gbClamp(ci, 0, 19), gbClamp(cj, 0, 17));
    case GB_TR_SPECKLE: {
        uint32_t h = (uint32_t) ci * 0x9E3779B1u ^ (uint32_t) cj * 0x85EBCA77u;
        h ^= h >> 15;
        h *= 0x2C1B3C6Du;
        h ^= h >> 12;
        return (int) (h & 4095) < a;
    }
    }
    return false;
}

/** The way to black over the view (after gbCompose): the strips' tiles the transition has black, and on the screen the
 * tiles the wider pattern has black and the game not yet (the spin's and the zoom's: the screen follows the whole view's
 * shape; the speckle's own random tiles are left as they are). The wave moves the strips' lines instead. */
static void gbTransitionOverlay(const uint32_t* frame, uint32_t* out, struct PkWideView v) {
    if (gbTrKind == GB_TR_WAVE) {
        if (!gbCfg[GB_LY_OVERRIDES] || !gbRawView.w) return;
        for (int j = 0; j < v.h; j++) {
            int Y = v.y + j, ry = Y - gbRawView.y;
            if (Y < 0 || Y >= GBH || ry < 0 || ry >= gbRawView.h) continue;
            int d = (int8_t) gbRam(gbCfg[GB_LY_OVERRIDES] + (uint32_t) Y);   // this line's SCX: it shows the field d px on
            if (!d) continue;
            const uint32_t* raw = gbRaw + ry * gbRawView.w;
            uint32_t* row = out + j * v.w;
            for (int i = 0; i < v.w; i++) {
                int X = v.x + i;
                // On screen the game's line, but where it scrolled past its 20 tiles (black since ReanchorBGMap) the field
                // that lies there.
                if (X >= 0 && X < GBW && X + d >= 0 && X + d < GBW) continue;
                row[i] = raw[gbClamp(X + d - gbRawView.x, 0, gbRawView.w - 1)];
            }
        }
        return;
    }
    // The black: the screen's own black tile, as the frame shows it.
    int sx = gbSrcX & 7, sy = gbSrcY & 7;
    uint32_t black = 0;
    bool have = false;
    int count = 0;
    for (int j = 0; j < 18; j++)
        for (int i = 0; i < 20; i++)
            if (gbTrScreenBlack(i, j)) {
                count++;
                int X = gbClamp(i * 8 - sx + 4, 0, GBW - 1), Y = gbClamp(j * 8 - sy + 4, 0, GBH - 1);
                if (!have) { black = frame[Y * GBW + X]; have = true; }
            }
    if (!have) return;
    int a = 0, b = 0;
    if (gbTrKind == GB_TR_SPIN) {
        a = gbTrCounter * 18 * 16;   // wedges done, 18 degrees each
    } else if (gbTrKind == GB_TR_ZOOM) {
        int k = gbTrZoomStep();
        if (k < 0) return;
        // Box k's half size on screen is (2 + k) x (1 + k) tiles; the view's, the same share of its own half: the last
        // box covers it all.
        int ex = GBW / 2 - v.x > v.x + v.w - GBW / 2 ? GBW / 2 - v.x : v.x + v.w - GBW / 2;
        int ey = GBH / 2 - v.y > v.y + v.h - GBH / 2 ? GBH / 2 - v.y : v.y + v.h - GBH / 2;
        if (ex < GBW / 2) ex = GBW / 2;
        if (ey < GBH / 2) ey = GBH / 2;
        a = k >= 8 ? 0x7FFFFFFF : (2 + k) * ex * 16 / 10;
        b = k >= 8 ? 0x7FFFFFFF : (1 + k) * ey * 16 / 9;
    } else if (gbTrKind == GB_TR_SPECKLE) {
        a = count * 4096 / 360;
    } else if (gbTrKind != GB_TR_EDGES) {
        return;
    }
    bool screen = gbTrKind != GB_TR_SPECKLE && gbTrKind != GB_TR_EDGES;
    int c0 = (v.x + sx) >> 3, c1 = (v.x + v.w - 1 + sx) >> 3, r0 = (v.y + sy) >> 3, r1 = (v.y + v.h - 1 + sy) >> 3;
    for (int cj = r0; cj <= r1; cj++)
        for (int ci = c0; ci <= c1; ci++) {
            bool onScreen = ci >= 0 && ci < 20 && cj >= 0 && cj < 18;
            if (onScreen && (!screen || gbTrScreenBlack(ci, cj))) continue;
            if (!gbTrCellBlack(ci, cj, sx, sy, a, b)) continue;
            int x0 = ci * 8 - sx - v.x, y0 = cj * 8 - sy - v.y;
            for (int y = gbClamp(y0, 0, v.h); y < gbClamp(y0 + 8, 0, v.h); y++)
                for (int x = gbClamp(x0, 0, v.w); x < gbClamp(x0 + 8, 0, v.w); x++) {
                    // On screen only over the field: the game's people stay over its black (OBJ over BG).
                    out[y * v.w + x] = black;
                }
        }
}

int pk_wide_gb_view(struct mCore* core, const uint32_t* frame, uint32_t* out, struct PkWideView v, uint32_t* centre) {
    if (!core || core->platform(core) != mPLATFORM_GB || !gbCfg) {
        if (out) {
            uint32_t alpha = frame[0] & 0xFF000000u;
            for (int j = 0; j < v.h; j++)
                for (int i = 0; i < v.w; i++) {
                    int X = v.x + i, Y = v.y + j;
                    out[j * v.w + i] = gbOnFrame(X, Y) ? frame[Y * GBW + X] : alpha;
                }
        }
        gbLastClose = 1;
        return 0;
    }
    gbB = (struct GB*) core->board;
    gbR = (struct GBVideoSoftwareRenderer*) gbB->video.renderer;
    gbHookPalettes(gbB);
    gbLastPalTorn = gbPalTorn;   // written while the frame just finished was drawn
    gbPalTorn = false;
    gbLastMapWriteLy = gbMapWriteLy;
    gbMapWriteLy = GBH;
    int cur = gbPrev == 0 ? 1 : 0;
    gbTake(&gbSnaps[cur]);
    gbCopyLive();
    if (!out) {   // pk_wide_skip: only the RAM after this frame, for the next one drawn
        gbPrev = cur;
        return gbMix;
    }
    if (v.w > PK_WIDE_MAX_VIEW_W) v.w = PK_WIDE_MAX_VIEW_W;
    if (v.h > PK_WIDE_MAX_VIEW_H) v.h = PK_WIDE_MAX_VIEW_H;
    if (v.w < 1 || v.h < 1) return 0;
    uint32_t alpha = frame[0] & 0xFF000000u;

    gbReadRegs(frame);

    // Where the screen is: the snapshot the frame was drawn from (the one before, else this one) and the world tile
    // around RAM's guess whose tiles match the screen's BG map.
    int best = -1, bestTx = 0, bestTy = 0, bestSnap = -1;
    bool option = false;
    gbScreenMap = 0;
    bool held = false;
    if (!(gbLcdc & 0x80)) { gbTrKind = GB_TR_NONE; gbTrFieldOk = false; }
    if (gbLcdc & 0x80) {
        gbReadScreen();
        gbReadTransition();
        const int order[2] = { gbPrev, cur };
        // A screen that isn't the field (the Pokégear, the trainer card) makes the search below look through the whole
        // loaded world every frame - several times the rest of EXPAND. Its answer depends on nothing but the screen's
        // tiles, the two snapshots (in this order), the last match and Crystal Clear's two floor bytes: while those are
        // the same as last frame, so is the answer.
        static uint16_t memoScreen[18][20];
        static struct GbSnap memoSnap[2], memoGood;
        static int memoGoodTx, memoGoodTy, memoTx, memoTy, memoAt;
        static bool memoOk[2];
        static uint8_t memoClear[2];
        uint8_t clear[2] = { 0, 0 };
        if (gbCfg[GB_CLEAR]) { clear[0] = gbClearRam[0]; clear[1] = gbClearRam[1]; }
        bool same = memoBest != -2 && !memcmp(memoScreen, gbScreen, sizeof(gbScreen)) && !memcmp(memoClear, clear, 2) &&
                    memoGoodTx == gbGoodTx && memoGoodTy == gbGoodTy && !memcmp(&memoGood, &gbGood, sizeof(gbGood));
        for (int k = 0; same && k < 2; k++) {
            bool ok = order[k] >= 0 && gbSnaps[order[k]].ok;
            same = ok == memoOk[k] && (!ok || !memcmp(&memoSnap[k], &gbSnaps[order[k]], sizeof(struct GbSnap)));
        }
        if (same) {
            best = memoBest;
            bestTx = memoTx;
            bestTy = memoTy;
            bestSnap = memoAt < 0 ? -1 : memoAt == 2 ? 2 : order[memoAt];
        }
        bool costly = false;   // past the guess: worth keeping for the next frame (the field at the guess isn't)
        for (int k = 0; !same && k < 2 && best < 1000; k++) {
            int si = order[k];
            if (si < 0 || !gbSnaps[si].ok) continue;
            const struct GbSnap* s = &gbSnaps[si];
            const struct GbGrid* g = NULL;   // the field at the guess needs no grid: built only past it
            // Nearest first: on a tie (a field of grass), the guess wins.
            for (int r = 0; r <= GB_SEARCH && best < 1000; r++)
                for (int dy = -r; dy <= r; dy++)
                    for (int dx = -r; dx <= r; dx++) {
                        if ((dx < 0 ? -dx : dx) != r && (dy < 0 ? -dy : dy) != r) continue;
                        if (r && !g) g = gbGridFor(s);
                        if (r) costly = true;
                        int sc = gbScore(s, g, s->guessX + dx, s->guessY + dy, false);
                        if (sc > best) { best = sc; bestTx = s->guessX + dx; bestTy = s->guessY + dy; bestSnap = si; }
                    }
        }
        // Not near the guess, or not exactly: the last snapshot that matched, around where it did (crossing a connection,
        // both snapshots can hold the new map half loaded - Crystal's zeros, its border block - while the screen still
        // shows the old one).
        if (!same && best >= 0 && best < 1000 && gbGood.ok) {
            costly = true;
            const struct GbGrid* g = gbGridFor(&gbGood);
            for (int dy = -GB_SEARCH; dy <= GB_SEARCH; dy++)
                for (int dx = -GB_SEARCH; dx <= GB_SEARCH; dx++) {
                    int sc = gbScore(&gbGood, g, gbGoodTx + dx, gbGoodTy + dy, true);
                    if (sc > best) { best = sc; bestTx = gbGoodTx + dx; bestTy = gbGoodTy + dy; bestSnap = 2; }
                }
        }
        // Still nothing, but the screen is the field: RAM is somewhere else for a moment - look everywhere in the loaded
        // world, giving up on each spot as soon as it can't match (the best spot wins, not the first).
        bool wide = !same && best >= 0 && best < GB_MIN_SCORE;
        for (int k = 0; k < 2 && wide && best < 1000; k++) {
            int si = order[k];
            if (si < 0 || !gbSnaps[si].ok) continue;
            const struct GbSnap* s = &gbSnaps[si];
            const struct GbGrid* g = gbGridFor(s);
            for (int ty = -18; ty <= (s->h + 6) * 4 && best < 1000; ty++)
                for (int tx = -20; tx <= (s->w + 6) * 4 && best < 1000; tx++) {
                    int sc = gbScore(s, g, tx, ty, true);
                    if (sc > best) { best = sc; bestTx = tx; bestTy = ty; bestSnap = si; }
                }
        }
        if (!same && !costly) memoBest = -2;
        if (!same && costly) {
            memcpy(memoScreen, gbScreen, sizeof(gbScreen));
            memcpy(memoClear, clear, 2);
            memoGood = gbGood;
            memoGoodTx = gbGoodTx;
            memoGoodTy = gbGoodTy;
            for (int k = 0; k < 2; k++) {
                memoOk[k] = order[k] >= 0 && gbSnaps[order[k]].ok;
                if (memoOk[k]) memoSnap[k] = gbSnaps[order[k]];
            }
            memoBest = best;
            memoTx = bestTx;
            memoTy = bestTy;
            memoAt = bestSnap < 0 ? -1 : bestSnap == 2 ? 2 : bestSnap == order[0] ? 0 : 1;
        }
        // A box over a blanked field - SAVE's prompt clears the screen behind its boxes but for a corner of the map: too
        // few map tiles to place the screen by, but every one of them is where the field last was, so it's still the
        // field (the strips keep the map). A menu screen has none of those tiles, or not there.
        static uint8_t packRows[GBH];
        bool pack = gbPackColumn(frame, packRows) != 0;
        if (best < 0 && gbScreenMap >= GB_OVERLAY_TILES && gbGood.ok && !gbSnaps[cur].battle && gbExact(&gbGood, gbGoodTx, gbGoodTy) &&
            !pack) {
            best = 1000;
            bestTx = gbGoodTx;
            bestTy = gbGoodTy;
            bestSnap = 2;
        }
        // OPTION from the START menu: a screen of its own, but the field's strips stay (the user's call) - the field where
        // it last was. The START menu has to have been what was up (its box at the top right), so a later screen with
        // the same row remembered (a naming screen after a gift) doesn't pass for it.
        // Not the PACK, opened from the START menu too: its Balls pocket leaves the cursor's byte at OPTION's value, and
        // its bars showed the field, dimmed.
        // Gen 2 only: Gen 1's OPTION is a text box over the whole screen, wider as a menu screen (gbDeviceLayout) - its
        // bars drawn as the field came out black.
        if (best < GB_MIN_SCORE && gbFromStart && gbGen == 2 && gbGood.ok && !gbSnaps[cur].battle && gbSnaps[cur].ok &&
            gbSnaps[cur].startItem == GB_START_OPTION && !pack) {
            best = 1000;
            bestTx = gbGoodTx;
            bestTy = gbGoodTy;
            bestSnap = 2;
            option = true;
        }
        // The battle transition: the field doesn't move while it runs, but its ball, wedges, boxes and waves cover the
        // screen until nothing matches - the field where it last was, under the transition carried across the view.
        // Gold / Silver keep wLYOverrides over the top of wOverworldMapBlocks, so there the snapshots' blocks are
        // the wave's scroll values and the field is the last match from the start.
        bool trShared = gbCfg[GB_LY_OVERRIDES] && gbCfg[GB_LY_OVERRIDES] == gbCfg[GB_OVERWORLD];
        if ((best < GB_MIN_SCORE || trShared) && gbTrKind != GB_TR_NONE && gbTrKind != GB_TR_DONE &&
            (gbGen == 2 || gbTrKind == GB_TR_EDGES) && gbTrFieldOk && gbGood.ok) {
            best = 1000;
            bestTx = gbGoodTx;
            bestTy = gbGoodTy;
            bestSnap = 2;
            held = true;
        }
    }
    gbLastScore = best;
    bool valid = best >= GB_MIN_SCORE;
    // Outside a transition: whether the field was matched last frame (a transition starts on it); inside one, whether it
    // was matched at all since.
    gbTrFieldOk = gbTrKind == GB_TR_NONE ? valid && !option : gbTrFieldOk || (valid && !held);
    const struct GbSnap* now = &gbSnaps[cur];
    bool battle = now->ok && now->battle;
    bool faded = !valid && gbFaded(frame);
    // FLY fades the whole screen to one colour and back (white, or the night's lavender): the bars take that colour at
    // once, and the field comes back whole, as the game shows it. Dissolving left a box of the frame between pale bars.
    bool flat = gbGen == 2 && !valid && gbFlat(frame);
    static bool wasFlat;
    // A door: between the fade and the new map, VRAM is rewritten a third a frame (the BG transfer) and matches nothing
    // for a few frames - still the field's business (ZOOM holds), not a menu screen to pull in for.
    bool fade = faded || (!valid && best >= 0 && !battle && gbSinceField <= GB_DOOR_FRAMES);
    gbSinceField = valid || faded ? 0 : gbSinceField + 1;
    gbLastMode = valid ? PK_WIDE_MODE_MAP : PK_WIDE_MODE_NONE;
    if (battle) gbFromStart = false;
    else if (valid && bestSnap != 2 && gbScreenMap > 0) {
        const struct GbSnap* m = &gbSnaps[bestSnap];
        bool startBox = gbScreen[0][10] == GB_START_TILE_L && gbScreen[0][19] == GB_START_TILE_R;
        gbFromStart = m->text && startBox ? true : m->text ? gbFromStart : false;
    }
    // A wild battle's flashes and wipe run on the field with wIsInBattle already set: the pull-in starts with them.
    const struct GbSnap* match = !valid ? NULL : bestSnap == 2 ? &gbGood : &gbSnaps[bestSnap];
    gbLastBattle = battle;
    if (battle) gbFromBattle = true;
    // A menu screen, or the title: no map and no battle can't tell them apart, so a Game Boy title follows FULL MENUS
    // (the docs say so). The START menu over the field is TEXT, its box up.
    gbLastMenu = !battle && !valid;
    gbLastScene = fade ? PK_WIDE_SCENE_FADE
                : battle ? (valid ? PK_WIDE_SCENE_BATTLE_START : PK_WIDE_SCENE_OFF)
                : !valid ? PK_WIDE_SCENE_MENU
                : match->text ? PK_WIDE_SCENE_TEXT : PK_WIDE_SCENE_FIELD;
    gbLastClose = gbLastScene != PK_WIDE_SCENE_FIELD;

    if (valid) {
        const struct GbSnap* s = match;
        if (s != &gbGood) {
            gbGood = *s;
            gbGoodTx = bestTx;
            gbGoodTy = bestTy;
        }
        int ox = bestTx * 8 + (gbSrcX & 7), oy = bestTy * 8 + (gbSrcY & 7);
        // The field's colours, kept from the plain field: by the time OPTION shows, the START menu has faded them out.
        if (gbLastScene == PK_WIDE_SCENE_FIELD)
            for (int i = 0; i < 64; i++) gbFieldPal[i] = gbLive(i);
        gbUseFieldPal = option;
        gbLearnAttrs(s, bestTx, bestTy);
        gbObjsFromOam();
        if (gbGen == 2) gbObjsOffScreenCrystal(s, ox, oy);
        else gbObjsOffScreen(s, ox, oy);
        gbNOver = 0;
        gbDrawWhole = gbGen == 2 ? gbFindStartBox() : gbFindRightBoxesGen1();
        // Closing the START menu, Crystal writes the field back while the frame is drawn (the colours first, then the
        // tiles): the lines above the write still show the box, which flashed at its old place for a frame. That frame
        // gets the field over the box's place; below the write it is the field already.
        gbEraseRows = 0;
        if (gbGen == 2 && !gbDrawWhole && gbPrevStartRows && gbLastMapWriteLy < GBH) {
            gbEraseBl = gbPrevStartBl;
            gbEraseRows = gbPrevStartRows;
            gbEraseDesc = gbPrevStartDesc;
            gbDrawWhole = true;
        }
        gbPrevStartBl = gbStartBl;
        gbPrevStartRows = gbStartRows;
        gbPrevStartDesc = gbStartDesc;
        if (gbTrKind == GB_TR_WAVE) gbDrawWhole = true;   // the wave's lines show the field past the screen's edges too
        gbBgPal7 = gbTrTrainer;
        gbDraw(s, ox, oy, v.x, v.y, v.w, v.h, gbRaw, v.w, alpha, false);
        gbDrawWhole = false;
        gbRawView = v;
        if (centre) {
            int n = gbNObjs;
            gbObjsFromOam();   // the middle as the hardware draws it: OAM's objects alone
            gbDraw(s, ox, oy, 0, 0, GBW, GBH, centre, GBW, alpha, true);
            gbNObjs = n;
        }
        gbBgPal7 = false;
        // Back from a battle Gold / Silver / Crystal cut from their white straight to the field: the strips with it, not
        // 16 frames of the screen's 4:3 between bars still fading out. Gen 1 fades its palettes in over a few frames,
        // which the strips' own fade follows.
        if (gbFromBattle) { gbMixSnap = gbGen == 2; gbFromBattle = false; }
        if (wasFlat) gbMixSnap = true;
        gbMix = gbMixSnap || gbMix + GB_MIX_STEP > 256 ? 256 : gbMix + GB_MIX_STEP;
        gbMixSnap = false;
    } else {
        gbMix = flat ? 0 : gbMix - GB_MIX_STEP < 0 ? 0 : gbMix - GB_MIX_STEP;   // the last scene, frozen, dissolves into the glow
        gbPrevStartRows = 0;
        gbMixSnap = false; // pk_wide_jump's cut is the frame after it, as pk_wide.c's mixSnap
    }
    wasFlat = flat;
    if (valid) gbTrBlackout = false;
    if (!gbRawView.w || gbTrBlackout) gbMix = 0;
    if (!PK_WIDE_GB_GLOW) {
        if (!valid || !gbFillSet) gbBackgroundRows(frame);   // fading in again from a menu: from its bars
    } else if (gbMix < 256) gbAmbientPrepare(frame);
    else gbEdgeAccOk = false;   // the glow starts from the edges as they are when it is next needed
    gbCompose(frame, out, v, alpha, valid && gbLastScene == PK_WIDE_SCENE_FIELD);
    if (valid) gbFieldMenuLayout(frame, out, v);
    if (valid && gbEraseRows) gbEraseClosedStart(out, v);
    if (!valid && gbMtFound()) {
        gbMagnetTrain(frame, out, v, alpha);
        gbPrev = cur;
        return gbMix;
    }
    if (!valid && gbEnding(out, v, alpha)) {
        gbPrev = cur;
        return gbMix;
    }
    int intro = valid ? GB_IN_NONE : gbIntroFound();
    if (intro) {
        gbIntro(intro, out, v, alpha);
        gbPrev = cur;
        return gbMix;
    }
    if (!PK_WIDE_GB_GLOW) {
        // On the field too (the user's call, 2026-11-26): a dialogue box, the phone's, SAVE's run on into the bars like a
        // battle's. Not the START menu's box (gbFieldMenuLayout moved it) and no battle HUDs there.
        // EXPAND MENUS on (the user's call, 2026-12-13): the menu screens wider; off, the bars as before.
        if (!valid && !battle && pk_wide_menus_wide()) {
            if (gbDex1Layout(frame, out, v) || gbDeviceLayout(frame, out, v)) {
                gbPrev = cur;
                return gbMix;
            }
            gbWholeRows(frame, out, v);
            gbPackLayout(frame, out, v);
        }
        gbFindBoxes(true);
        if (valid) {
            gbHudFoe = false;
            for (int j = 0; j < 5; j++) gbHudMine[j] = -1;
            // The START box's rows aren't a box at the edges - but where SAVE's YES / NO covers it, its left side is: that
            // runs on like the rows under it, or the YES / NO lost its top line out there.
            for (int Y = 0; Y < gbStartRows * GB_TILE && Y < GBH; Y++)
                gbBoxRow[Y] = gbCoverCol[Y / GB_TILE] ? (uint8_t) (gbBoxRow[Y] & ~0x0A) : 0;
            if (gbGen == 1)
                for (int Y = 0; Y < GBH; Y++) if (gbMoveCol[Y / GB_TILE]) gbBoxRow[Y] &= (uint8_t) ~0x0A;
        }
        gbBattleLayout(frame, out, v);
        // Not while the way to black runs: the forest's / cave's wave moves its lines with the scroll too. (Gen 1 reads
        // FIELD all through a battle: only the way to black itself counts.)
        if (battle && !gbTrOutro() && gbTrKind != GB_TR_DONE) {
            gbBattleSlide(frame, out, v, frame[0] & 0xFF000000u);
            gbPicOut(frame, out, v, frame[0] & 0xFF000000u);
            gbFoeOut(frame, out, v, frame[0] & 0xFF000000u);
            gbFoeIn(out, v, frame[0] & 0xFF000000u);
        } else {
            gbSlideFrom[0] = gbSlideFrom[1] = 0;
            gbOutHave = gbOutGoing = false;
            gbFoeHave = gbFoeGoing = false;
            gbFoeInPrev = -1;
            gbFoeComing = false;
        }
    }
    if (valid && gbTrOutro()) gbTransitionOverlay(frame, out, v);
    else if (gbTrKind == GB_TR_DONE) {
        uint32_t black = frame[(GBH / 2) * GBW + GBW / 2];
        for (int j = 0; j < v.h; j++)
            for (int i = 0; i < v.w; i++)
                if (!gbOnFrame(v.x + i, v.y + j)) out[j * v.w + i] = black;
    }
    gbPrev = cur;
    return gbMix;
}


// --- HIDE BATTLE MENU on the Game Boy (Crystal) --------------------------------------------------------------------
//
// The GBA's way (pk_wide.c's menuHideBegin) swaps BG0's map cells for the frame. Here the finished frame is painted
// over instead (the renderer's finishFrame wrapped): the action menu's box (cols 8-18 of rows 12-17, BattleMenuHeader)
// becomes the empty text box round it, copied from that box's own cells in the same frame, so its colours are the
// game's. The move menu (its box over rows 12-17, the TYPE box over rows 8-12) gets the rows 8-17 the last action
// menu left, kept as it was hidden. Then the two-screens sign at the box's right. VRAM, the game and states never see it.

#define GBM_W 160
static void (*gbmOrigFinish)(struct GBVideoRenderer*);
static struct GBVideoRenderer* gbmHooked;
static struct GB* gbmGb;
static int gbmMode, gbmWhy, gbmSince = 1 << 20;   // gbmSince: frames since a menu was last hidden
static uint32_t gbmBattleMode;   // wBattleMode, (WRAM bank << 16) | address; 0 = not known: shapes alone decide
static color_t gbmKept[10 * 8 * GBM_W];   // rows 8-17 of the last hidden action menu
static bool gbmHaveKept;

static inline uint8_t gbmCell(const uint8_t* map, int c, int r) { return map[r * 32 + c]; }

static inline color_t* gbmPx(struct GBVideoSoftwareRenderer* r, int x, int y) {
    return &r->outputBuffer[y * r->outputBufferStride + x];
}

/** Whether two 8 x 8 cells of the finished frame are the same picture. */
static bool gbmSameCell(struct GBVideoSoftwareRenderer* r, int c0, int r0, int c1, int r1) {
    for (int y = 0; y < 8; y++)
        if (memcmp(gbmPx(r, c0 * 8, r0 * 8 + y), gbmPx(r, c1 * 8, r1 * 8 + y), 8 * sizeof(color_t))) return false;
    return true;
}

static void gbmCopyCell(struct GBVideoSoftwareRenderer* r, int dc, int dr, int sc, int sr) {
    for (int y = 0; y < 8; y++) memcpy(gbmPx(r, dc * 8, dr * 8 + y), gbmPx(r, sc * 8, sr * 8 + y), 8 * sizeof(color_t));
}

#ifdef COLOR_16_BIT
static inline int gbmCh(color_t c, int k) { return k == 0 ? (c >> 11) & 31 : k == 1 ? ((c >> 5) & 63) >> 1 : c & 31; }
static inline color_t gbmMake(int a, int b, int c) { return (color_t) ((a << 11) | ((b << 1 | b >> 4) << 5) | c); }
#else
static inline int gbmCh(color_t c, int k) { return (c >> (k * 8)) & 0xFF; }
static inline color_t gbmMake(int a, int b, int c) { return (color_t) (0xFF000000u | (uint32_t) c << 16 | (uint32_t) b << 8 | (uint32_t) a); }
#endif

/** [a] toward [b] by [t] / 256. */
static color_t gbmMix(color_t a, color_t b, int t) {
    int v[3];
    for (int k = 0; k < 3; k++) v[k] = gbmCh(a, k) + (gbmCh(b, k) - gbmCh(a, k)) * t / 256;
#ifdef COLOR_16_BIT
    return gbmMake(v[0], v[1], v[2]);
#else
    return (gbmMake(v[0], v[1], v[2]) & 0x00FFFFFFu) | (a & 0xFF000000u);
#endif
}

static int gbmLuma(color_t c) { return gbmCh(c, 0) * 3 + gbmCh(c, 1) * 6 + gbmCh(c, 2); }

/** The sign (pk_wide.c's SIGN_* shapes) at the right of the empty box, in its ink and paper; the screen with the
 * buttons ([up]: the top one) lit in a colour between them, nearer the paper. */
static void gbmSign(struct GBVideoSoftwareRenderer* r, bool up) {
    color_t paper = *gbmPx(r, 2 * 8 + 4, 14 * 8 + 4), ink = paper;
    for (int y = 0; y < 8; y++)
        for (int x = 0; x < 8; x++) {
            color_t c = *gbmPx(r, 2 * 8 + x, 12 * 8 + y);
            if (gbmLuma(c) < gbmLuma(ink)) ink = c;
        }
    if (ink == paper) { gbmWhy = 3; return; }
    color_t soft = gbmMix(ink, paper, 128), lit = gbmMix(ink, paper, 176), softLit = gbmMix(ink, lit, 128);
    static const char CORNER[3][4] = { ".ao", "aob", "obi" };
    const int w = 18, h = 11, gap = 3;
    int x0 = 19 * 8 - 3 - w, y0 = 13 * 8 + (32 - (2 * h + gap)) / 2;
    for (int s = 0; s < 2; s++) {
        bool on = (s == 0) == up;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int cx = x < w - 1 - x ? x : w - 1 - x, cy = y < h - 1 - y ? y : h - 1 - y;
                char k = cx < 3 && cy < 3 ? CORNER[cy][cx] : cx == 0 || cy == 0 ? 'o' : 'i';
                color_t* p = gbmPx(r, x0 + x, y0 + s * (h + gap) + y);
                if (k == 'o') *p = ink;
                else if (k == 'a') *p = soft;
                else if (k == 'b') *p = on ? softLit : soft;
                else if (k == 'i' && on) *p = lit;
            }
    }
}

static void gbmFinish(struct GBVideoRenderer* renderer) {
    gbmOrigFinish(renderer);
    gbmHidden = 0;
    struct GB* gb = gbmGb;
    struct GBVideoSoftwareRenderer* r = (struct GBVideoSoftwareRenderer*) renderer;
    if (!gbmMode || !gb || gb->model < GB_MODEL_CGB || r->sgbBorders || !r->outputBuffer) return;
    // In a battle only (wBattleMode 1 wild, 2 trainer): out of one, a field box can have the action menu's shape.
    if (gbmBattleMode) {
        uint32_t bank = gbmBattleMode >> 16, off = gbmBattleMode & 0xFFFFu;
        if (bank <= 7 && off >= 0xD000u && off < 0xE000u && gb->memory.wram &&
            !gb->memory.wram[bank * GB_SIZE_WORKING_RAM_BANK0 + (off - 0xD000u)]) return;
    }
    const uint8_t* io = gb->memory.io;
    uint8_t lcdc = io[GB_REG_LCDC];
    if (!(lcdc & 0x80) || io[GB_REG_SCX] || io[GB_REG_SCY]) { gbmWhy = 1; return; }
    if ((lcdc & 0x20) && io[GB_REG_WY] < 144 && io[GB_REG_WX] < 167) { gbmWhy = 1; return; }
    const uint8_t* map = (const uint8_t*) gb->video.vram + ((lcdc & 0x08) ? 0x1C00 : 0x1800);
    gbmWhy = 0;
    // The action menu's box: its left side's column is the language's (English / Italian 8, French / Spanish 6, German 4:
    // the words' lengths), found as the column whose ┌ │ │ │ │ └ stand inside the text box's row 12-17.
    int menuLeft = 0;
    if (gbmCell(map, 0, 12) == 0x79 && gbmCell(map, 19, 12) == 0x7B && gbmCell(map, 0, 17) == 0x7D && gbmCell(map, 19, 17) == 0x7E)
        for (int c = 18; c >= 2 && !menuLeft; c--)
            if (gbmCell(map, c, 12) == 0x79 && gbmCell(map, c, 17) == 0x7D && gbmCell(map, c, 13) == 0x7C && gbmCell(map, c, 14) == 0x7C
                && gbmCell(map, c, 15) == 0x7C && gbmCell(map, c, 16) == 0x7C) menuLeft = c;
    bool action = menuLeft > 0;
    // The move menu's TYPE box over the player's picture, by its top rows alone: Crystal copies its screen into VRAM a
    // third at a time, so for a frame or two going in or out the rows below are still the other menu's.
    // The frame can also show it before the map has it at the frame's end, or after the map has dropped it (the copy
    // lands while the frame is drawn): its corners drawn as the text box's ┌ ┐ (row 12, the action menu's or empty box's).
    bool moves = gbmCell(map, 19, 12) == 0x7B && gbmCell(map, 19, 17) == 0x7E && (
        (gbmCell(map, 0, 8) == 0x79 && gbmCell(map, 10, 8) == 0x7B && gbmCell(map, 0, 9) == 0x7C && gbmCell(map, 10, 9) == 0x7C)
        || (gbmCell(map, 0, 12) == 0x79 && gbmSameCell(r, 0, 8, 0, 12) && gbmSameCell(r, 10, 8, 19, 12)));
    if (action && !moves) {
        for (int c = menuLeft; c <= 18; c++) {
            gbmCopyCell(r, c, 12, 2, 12);
            for (int row = 13; row <= 16; row++) gbmCopyCell(r, c, row, 2, 14);
            gbmCopyCell(r, c, 17, 2, 17);
        }
        // Kept for the move menu - not from a frame the move menu is being drawn into (Crystal copies its screen in over
        // several frames: the TYPE box can be up above a box still the action menu's).
        bool typeBox = false;
        for (int row = 8; row <= 11 && !typeBox; row++) typeBox = gbmCell(map, 0, row) == 0x79 || gbmCell(map, 0, row) == 0x7C;
        if (!typeBox) {
            for (int y = 0; y < 80; y++) memcpy(&gbmKept[y * GBM_W], gbmPx(r, 0, 64 + y), GBM_W * sizeof(color_t));
            gbmHaveKept = true;
        }
        gbmHidden = 160;
    } else if (moves) {
        if (!gbmHaveKept) { gbmWhy = 2; return; }
        for (int y = 0; y < 80; y++) memcpy(gbmPx(r, 0, 64 + y), &gbmKept[y * GBM_W], GBM_W * sizeof(color_t));
        gbmHidden = 320;
    } else {
        // Between the two menus (going back from the moves) the game shows the empty box for a few frames: the sign stays.
        bool empty = ++gbmSince < 30 && gbmCell(map, 0, 12) == 0x79 && gbmCell(map, 19, 12) == 0x7B && gbmCell(map, 0, 17) == 0x7D
            && gbmCell(map, 19, 17) == 0x7E;
        for (int row = 13; row <= 16 && empty; row++)
            for (int c = 1; c <= 18 && empty; c++) empty = gbmCell(map, c, row) == 0x7F;
        if (empty) gbmSign(r, gbmMode == 2);
        return;
    }
    gbmSince = 0;
    gbmSign(r, gbmMode == 2);
}

void pk_battle_menu_gb_hide(struct mCore* core, int mode, uint32_t battleMode) {
    gbmMode = mode == 1 || mode == 2 ? mode : 0;
    gbmBattleMode = battleMode;
    if (!gbmMode) { gbmHidden = 0; gbmHaveKept = false; }
    if (!core || core->platform(core) != mPLATFORM_GB) return;
    gbmGb = (struct GB*) core->board;
    struct GBVideoRenderer* r = gbmGb->video.renderer;
    if (!r || r == gbmHooked || r->finishFrame == gbmFinish) return;
    gbmOrigFinish = r->finishFrame;
    r->finishFrame = gbmFinish;
    gbmHooked = r;
}

int pk_battle_menu_gb_hidden(void) { return gbmMode ? gbmHidden : 0; }
int pk_battle_menu_gb_sign_why(void) { return gbmMode && gbmHidden ? gbmWhy : 0; }
