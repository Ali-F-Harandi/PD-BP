// A Gen 4 DS save file (HeartGold / SoulSilver, Platinum, Diamond / Pearl: 512 KB) read only: the app's Gen4SaveFile /
// Gen4SaveData / Gen4BoxMon (companion/data/save/Gen4Save.kt), ported. Nothing here writes a save.
// Gen 5 (Black / White, Black 2 / White 2) is read too: Gen5Save.kt's Gen5Layout / Gen5SaveFile / Gen5BoxMon / Gen5SaveData.
//
// - Two copies (0x00000 and 0x40000) of two blocks, the general one and the PC's, each ending in a footer with a
//   CRC16-CCITT of the block before it. HG / SS: 16-byte footer, the newer half whose two blocks are valid and share a
//   count. Platinum / D / P: 20-byte footer, each block's copy picked on its own, the two sharing the global count.
// - A Pokemon record is 136 bytes: personality, flags, checksum, four 32-byte blocks shuffled by the personality and
//   XORed with the games' LCG stream seeded by the checksum. A party slot adds 100 bytes (level, HP, stats) XORed with
//   the stream seeded by the personality.
// - Gen 5: two equal-format copies (0 and 0x24000 / 0x26000), each cut into blocks with a CRC16 stored inline and in a
//   checksum block's table; copy 0 is read when valid, else copy 1. Records are Gen 4's with
//   UTF-16 names; party slots are 220 bytes; 24 boxes of 30 at 0x400 + 0x1000 * n.
// - Box Pokemon have no level in the file: pd_ds_box_level gives it from the EXP and the cart's growth rate.
#ifndef PD_SAVE_DS_H
#define PD_SAVE_DS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PD_DS_SAVE_SIZE 0x80000
#define PD_DS_MAX_BOXES 24
#define PD_DS_BOX_SLOTS 30
#define PD_DS_NAME_BYTES 64

enum pd_ds_game {
    PD_DS_NONE,
    PD_DS_HEARTGOLD,
    PD_DS_SOULSILVER,
    PD_DS_PLATINUM,
    PD_DS_DIAMOND,
    PD_DS_PEARL,
    PD_DS_BLACK,
    PD_DS_WHITE,
    PD_DS_BLACK2,
    PD_DS_WHITE2
};

struct pd_ds_mon {
    bool empty;
    bool checksumOk;
    bool egg;
    bool shiny;
    uint16_t species; // National Dex number (Gen 5: to 649)
    uint16_t heldItem;
    uint16_t moves[4];
    uint8_t pp[4];
    uint32_t personality;
    uint16_t otId;
    uint16_t otSecret;
    uint32_t exp;
    uint8_t level; // party: read; box: 0 until pd_ds_box_level
    uint16_t hp, maxHp; // party only
    char nickname[PD_DS_NAME_BYTES];
};

struct pd_ds_box {
    char name[PD_DS_NAME_BYTES];
    struct pd_ds_mon mons[PD_DS_BOX_SLOTS];
};

// The bag's pockets in the order the games' bag screens list them; a game without one leaves it empty (Gen 5 has no
// mail, Poke Ball or battle item pocket: those items sit in ITEMS there).
enum pd_ds_pocket { PD_DS_ITEMS, PD_DS_MEDICINE, PD_DS_BALLS, PD_DS_TMHM, PD_DS_BERRIES, PD_DS_MAIL, PD_DS_BATTLE, PD_DS_KEY, PD_DS_POCKETS };
#define PD_DS_POCKET_SLOTS 310
#define PD_DS_DEX_MAX 649 // Gen 5's last National Dex number // Gen 5's ITEMS, the biggest pocket

struct pd_ds_item {
    uint16_t id, count;
};

struct pd_ds_bag_pocket {
    int count; // slots with an item, in the save's order
    struct pd_ds_item items[PD_DS_POCKET_SLOTS];
};

struct pd_ds_save {
    enum pd_ds_game game;
    int half, pcHalf; // the copy (0 / 1) each block was read from
    uint32_t counter; // Gen 4 only; 0 for Gen 5
    bool generalOk, pcOk; // both are true after a successful read
    char trainer[PD_DS_NAME_BYTES];
    uint16_t trainerId, secretId;
    uint8_t gender; // 0 boy, 1 girl
    uint32_t money;
    uint8_t badgeBits[2]; // [0] Johto (HG / SS), Sinnoh or Unova, [1] Kanto (HG / SS only)
    int badgeCount;
    int playHours, playMinutes, playSeconds; // Gen 4: trainer block +0x22 u16, +0x24, +0x25 (PKHeX SAV4); Gen 5: +0x24 u16, +0x26, seconds 0
    int partyCount;
    struct pd_ds_mon party[6];
    int boxCount, currentBox;
    struct pd_ds_box boxes[PD_DS_MAX_BOXES];
    struct pd_ds_bag_pocket bag[PD_DS_POCKETS];
    // The Pokedex: National Dex numbers seen / caught (Gen 4 to 493, Gen 5 to 649), and whether the save has the National
    // Pokedex. Gen 4: struct Pokedex's caught bits at +0x04 and seen bits at +0x44 (Gen4Save.kt's DEX_CAUGHT / dexSeen);
    // Gen 5: caught at +0x08, seen in any of the four areas from +0x5C (Gen5Save.kt).
    // A seen species counts as seen, a caught one as both; the bits are by National Dex number (bit n of the array).
    int dexSeen, dexCaught, dexLast;
    uint8_t dexSeenBits[(PD_DS_DEX_MAX + 8) / 8], dexCaughtBits[(PD_DS_DEX_MAX + 8) / 8];
    bool nationalDex;
    // Where the game was saved: the map header (Gen 4: Location.mapId, Gen4Reader.kt's locationOff) or the zone (Gen 5:
    // Location's u16 zone at +4, Gen5Reader.kt's locationOff); pd_ds_place_name names it. -1 when out of range.
    int savedMap;
};

// A species' mark in the save's Pokedex (National Dex number); false past the game's last (dexLast).
bool pd_ds_dex_caught(const struct pd_ds_save* s, int species);
bool pd_ds_dex_seen(const struct pd_ds_save* s, int species);

// "IPKE" -> HeartGold, "IPGE" -> SoulSilver, "CPUE" -> Platinum, "ADAE" / "APAE" -> Diamond / Pearl, "IRBE" / "IRAE" /
// "IREE" / "IRDE" -> Black / White / Black 2 / White 2 (any language letter).
enum pd_ds_game pd_ds_game_from_code(const char* code4);

bool pd_ds_game_gen5(enum pd_ds_game game);

// False for a Japanese or Korean cart (language letter J / K): their names need kana and Hangul, which neither this
// charmap (Western codes only) nor the 3DS font has, and their HG / SS text banks are numbered apart. Their page and
// the library's top screen say the save can't be read; PLAY still works.
bool pd_ds_code_readable(const char* code4);

// GF_CalcCRC16: CRC16-CCITT, poly 0x1021, from 0xFFFF, no reflection.
uint16_t pd_ds_crc16(const uint8_t* p, size_t len);

// The games' LCG stream (x 0x41C64E6D + 0x6073, one u16 a step) XORed over len bytes (even); symmetric.
void pd_ds_crypt(const uint8_t* src, size_t len, uint32_t seed, uint8_t* dst);

// Where block A..D of a record sits in its stored order: "ABCD" .. "DCBA" for ((personality >> 13) & 31) % 24.
const char* pd_ds_block_order(uint32_t personality);

// One 136-byte record decoded (the party extras are not read here).
void pd_ds_decode_mon(const uint8_t* rec, struct pd_ds_mon* out);

// A Western charmap code (0x100..0x1FF) as UTF-8; "" when it has no character.
const char* pd_ds_char_utf8(unsigned code);

bool pd_ds_save_read(const uint8_t* file, size_t len, enum pd_ds_game game, struct pd_ds_save* out);

#endif
