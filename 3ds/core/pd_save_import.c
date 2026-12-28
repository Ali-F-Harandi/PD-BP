#include "pd_save_import.h"

#include <stdlib.h>
#include <string.h>

#include "pd_save.h"

#define FLASH 0x20000
#define SECTORS (FLASH / PD_SAVE_SECTOR)
#define ID_OFF 0xFF4
#define SIGNATURE_OFF 0xFF8
// Of a slot's 14 sectors, how many say a slot is there where the ROM's own layout isn't known: some hacks write 12 or 13.
#define SLOT_ENOUGH 10

// The games' own, then the two hacks that changed it: Unbound, GS Chronicles (the app's Gen3SaveFormat.signature).
static const uint32_t SIGNATURES[] = { 0x08012025, 0x01121999, 0x66290096 };

static uint32_t u32(const uint8_t* p) { return (uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24; }

static bool signed_at(const uint8_t* b, size_t len, size_t sector) {
    if (sector + PD_SAVE_SECTOR > len) return false;
    uint32_t v = u32(b + sector + SIGNATURE_OFF);
    for (size_t i = 0; i < sizeof(SIGNATURES) / sizeof(*SIGNATURES); i++)
        if (v == SIGNATURES[i]) return true;
    return false;
}

// The signed sectors of the 128 KB that starts at [at].
static int signed_sectors(const uint8_t* b, size_t len, size_t at) {
    int n = 0;
    for (int i = 0; i < SECTORS; i++) n += signed_at(b, len, at + (size_t) i * PD_SAVE_SECTOR);
    return n;
}

// Where the save memory starts: the header before it is shorter than a sector, so any signature's place says how long it
// is. The start with the most signed sectors wins (the same four bytes can be anywhere by chance). [count]: how many.
static size_t memory_start(const uint8_t* b, size_t len, int* count) {
    size_t best = 0;
    *count = signed_sectors(b, len, 0);
    for (size_t at = 1; at < PD_SAVE_SECTOR && at + PD_SAVE_SECTOR <= len; at++) {
        int n = signed_sectors(b, len, at);
        if (n > *count) *count = n, best = at;
    }
    return best;
}

// A slot whose sectors carry [SLOT_ENOUGH] different ids.
static bool slot_there(const uint8_t* flash) {
    for (int slot = 0; slot < 2; slot++) {
        unsigned ids = 0;
        int n = 0;
        for (int i = 0; i < PD_SAVE_SLOT_SECTORS; i++) {
            size_t sector = (size_t) (slot * PD_SAVE_SLOT_SECTORS + i) * PD_SAVE_SECTOR;
            int id = flash[sector + ID_OFF] | flash[sector + ID_OFF + 1] << 8;
            if (!signed_at(flash, FLASH, sector) || id >= PD_SAVE_SLOT_SECTORS || (ids >> id & 1)) continue;
            ids |= 1u << id;
            n++;
        }
        if (n >= SLOT_ENOUGH) return true;
    }
    return false;
}

// The three kinds' saves pass each other's checksums (what one leaves empty is zeroes in the next), so what only one of them
// writes tells them apart, in the save block's sector:
// - 0xAC is always 1 in FireRed / LeafGreen, Emerald's encryption key, and in Ruby / Sapphire the Battle Tower record's name;
// - Ruby / Sapphire's block ends at 0x890, zeroes from there on: the other two keep their encryption key or Frontier there;
// - Emerald's money is under its key, Ruby / Sapphire's is as it is.
static bool kind_is(const struct pd_save* s, enum pd_save_kind kind) {
    const uint8_t* sector = s->raw + (s->slot * PD_SAVE_SLOT_SECTORS + s->rotation) * PD_SAVE_SECTOR;
    uint32_t word = u32(sector + 0xAC), money = u32(s->block1 + s->f->moneyOff);
    bool past = false;
    for (int i = 0x890; i < 0xF2C; i++) past |= sector[i] != 0;
    if (kind == PD_SAVE_FIRERED_LEAFGREEN) return word == 1;
    if (word == 1) return false;
    if (kind == PD_SAVE_RUBY_SAPPHIRE) return !past && money <= PD_SAVE_MAX_MONEY;
    return pd_save_money(s) <= PD_SAVE_MAX_MONEY && (past || money > PD_SAVE_MAX_MONEY);
}

// Whether the party and the PC read as an original game's. Milder than pd_save_mismatch, which guards edits: a player's own
// Bad Egg is no reason to turn the save away, a hack's layout (noise everywhere) is.
static bool pokemon_read(const struct pd_save* s) {
    int party = pd_save_party_count(s), used = 0, good = 0;
    if (party > 6) return false;
    for (int i = 0; i < party; i++) {
        struct pd_box_mon m;
        pd_box_mon_read(&m, s->block1 + s->f->partyOff + i * PD_SAVE_PARTY_MON);
        int species = pd_box_mon_species(&m);
        good += m.checksumOk && species >= 1 && species <= PD_SAVE_SPECIES;
    }
    if (party && !good) return false;
    good = 0;
    for (int i = 0; i < PD_SAVE_BOXES * PD_SAVE_BOX_SLOTS; i++) {
        struct pd_box_mon m;
        pd_box_mon_read(&m, s->storage + 4 + i * PD_SAVE_RECORD);
        if (pd_box_mon_empty(&m)) continue;
        int species = pd_box_mon_species(&m);
        used++;
        good += m.checksumOk && species >= 1 && species <= PD_SAVE_SPECIES;
    }
    return used < 4 || good * 2 >= used;
}

static bool reads_as(const uint8_t* flash, const struct pd_save_layout* f) {
    struct pd_save* s = malloc(sizeof *s);
    bool ok = s && !pd_save_parse(s, flash, FLASH, f) && kind_is(s, f->kind) && pokemon_read(s);
    free(s);
    return ok;
}

// The five games' engine, a hack's under their codes too: their saves are signed.
static bool signs_its_saves(const char* code) {
    return !strncmp(code, "AXV", 3) || !strncmp(code, "AXP", 3) || !strncmp(code, "BPE", 3) || !strncmp(code, "BPR", 3) || !strncmp(code, "BPG", 3);
}

// Mystery Dungeon and Pinball, whose saves never are.
static bool never_signs(const char* code) { return !strncmp(code, "B24", 3) || !strncmp(code, "BPP", 3); }

// A save with no signature (another kind of game, a hack with one of its own): nothing in it says whose it is, so only a
// whole save memory passes, by its size, with a clock behind it at most.
static enum pd_save_import unsigned_save(const uint8_t* file, size_t len, uint8_t* out, size_t* outLen) {
    static const size_t SIZES[] = { 0x200, 0x2000, 0x8000, 0x10000, FLASH };
    size_t size = 0;
    for (size_t i = 0; i < sizeof(SIZES) / sizeof(*SIZES); i++)
        if (len == SIZES[i] || len == SIZES[i] + 16 || (SIZES[i] >= 0x8000 && len == SIZES[i] + 48)) size = SIZES[i];
    bool blank = true;
    for (size_t i = 1; i < size && blank; i++) blank = file[i] == file[0];
    if (!size || blank) return PD_SAVE_IMPORT_OTHER;
    *outLen = len == size + 16 ? len : size;
    memcpy(out, file, *outLen);
    return PD_SAVE_IMPORT_OK;
}

enum pd_save_import pd_save_import_gba(const uint8_t* file, size_t len, const struct pd_save_import_rom* rom, uint8_t* out, size_t* outLen) {
    int count;
    size_t start = memory_start(file, len, &count), have = len - start;
    bool engine = signs_its_saves(rom->code);
    *outLen = 0;
    if (count ? never_signs(rom->code) : rom->retail && engine) return PD_SAVE_IMPORT_OTHER;
    if (!count) return unsigned_save(file, len, out, outLen);
    if (have < FLASH / 2) return PD_SAVE_IMPORT_OTHER;
    // More signed sectors past the flash: a dump of several saves, and nothing says which one is meant.
    for (size_t at = start + FLASH; at + PD_SAVE_SECTOR <= len; at += PD_SAVE_SECTOR)
        if (signed_at(file, len, at)) return PD_SAVE_IMPORT_OTHER;
    size_t took = have >= FLASH ? FLASH : have / PD_SAVE_SECTOR * PD_SAVE_SECTOR;
    memset(out, 0xFF, FLASH); // erased flash, where the file has none
    memcpy(out, file + start, took);
    const struct pd_save_layout* f = rom->retail ? pd_save_layout_for(rom->code) : NULL;
    // A hack's own file as this app and mGBA write it goes in as it always has, whatever its save looks like.
    bool plain = !start && (len == FLASH || len == FLASH + 16);
    if (f ? !reads_as(out, f) : !slot_there(out) && (rom->retail || !plain)) return PD_SAVE_IMPORT_OTHER;
    *outLen = FLASH;
    if (plain && len > FLASH) {
        memcpy(out + FLASH, file + FLASH, 16);
        *outLen += 16;
    }
    return took < PD_SAVE_MIN_SIZE ? PD_SAVE_IMPORT_HALF : PD_SAVE_IMPORT_OK;
}
