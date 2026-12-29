#include "pd_save_note.h"
#include "pd_game.h"
#include <string.h>

enum { SECTOR = 0x1000, SECTIONS = 14, CHIP = 32 * SECTOR, IWRAM = 0x8000, NOTE = 21 };

static uint16_t le16(const uint8_t* p) { return (uint16_t) (p[0] | p[1] << 8); }
static uint32_t le32(const uint8_t* p) { return le16(p) | (uint32_t) le16(p + 2) << 16; }
static void put32(uint8_t* p, uint32_t v) { for (int i = 0; i < 4; i++) p[i] = (uint8_t) (v >> 8 * i); }

// A section's checksum: its words summed, the halves added. How many are summed differs by section, so any length that
// gives the stored one will do.
static bool section_whole(const uint8_t* p) {
    const uint16_t want = le16(p + 0xFF6);
    uint32_t sum = 0;
    for (int o = 0; o < 0xFF4; o += 4) {
        sum += le32(p + o);
        if ((uint16_t) ((sum >> 16) + sum) == want) return true;
    }
    return false;
}

struct slot {
    int slot;
    uint32_t count;
    uint8_t sector[SECTIONS]; // where each section is
};

static bool read_slot(const uint8_t* chip, int slot, struct slot* out) {
    unsigned there = 0;
    const uint8_t* first = chip + slot * SECTIONS * SECTOR;
    out->slot = slot;
    out->count = le32(first + 0xFFC);
    for (int i = 0; i < SECTIONS; i++) {
        const uint8_t* p = first + i * SECTOR;
        const uint32_t signature = le32(p + 0xFF8);
        const int id = le16(p + 0xFF4);
        if (!signature || signature == 0xFFFFFFFFu || signature != le32(first + 0xFF8) || le32(p + 0xFFC) != out->count
            || id >= SECTIONS || !section_whole(p)) return false;
        out->sector[id] = (uint8_t) (slot * SECTIONS + i);
        there |= 1u << id;
    }
    return there == (1u << SECTIONS) - 1;
}

// The save the game would load: the newer of the whole ones, the counter's wrap included.
static bool newest(const uint8_t* chip, struct slot* out) {
    struct slot a, b;
    const bool hasA = read_slot(chip, 0, &a), hasB = read_slot(chip, 1, &b);
    if (!hasA && !hasB) return false;
    *out = hasA && (!hasB || (int32_t) (a.count - b.count) > 0) ? a : b;
    return true;
}

// The state stopped between the first and the last sector of an in-game save, whose number is [count] already: the game
// goes on writing the rest where that number says, so it stays.
static bool saving(const uint8_t* chip, uint32_t count) {
    struct slot s;
    if (count == (newest(chip, &s) ? s.count + 1 : 1)) return true;
    for (int slot = 0; slot < 2; slot++) {
        if (read_slot(chip, slot, &s)) continue;
        for (int i = 0; i < SECTIONS; i++)
            if (le32(chip + (slot * SECTIONS + i) * SECTOR + 0xFFC) == count) return true;
    }
    return false;
}

static uint8_t* at(uint8_t* iwram, uint32_t address, uint32_t size) {
    return address >= 0x03000000 && address + size <= 0x03000000 + IWRAM ? iwram + (address - 0x03000000) : NULL;
}

bool pd_save_note_refresh(const struct pd_config* cfg, uint8_t* iwram, const uint8_t* was, const uint8_t* now, size_t len) {
    if (!cfg || !cfg->saveCounter || !iwram || !was || !now || len < CHIP) return false;
    uint8_t* counter = at(iwram, cfg->saveCounter, 6);
    uint8_t* note = cfg->loadedSave ? at(iwram, cfg->loadedSave, NOTE) : NULL;
    if (!counter || (cfg->loadedSave && !note) || saving(was, le32(counter))) return false;
    struct slot s;
    const bool any = newest(now, &s);
    // The state's own save is the one on the chip and its RAM names it. Naming another, it was made after such a load.
    if (le32(counter) == (any ? s.count : 0) && !memcmp(was, now, CHIP)) return false;
    if (!any) {
        // An empty chip: as the game starts without a save. Anything else there isn't a save to write a note of.
        if (!note) return false;
        for (int i = 0; i < 2 * SECTIONS; i++)
            if (le32(now + i * SECTOR + 0xFF8) != 0xFFFFFFFFu && le32(now + i * SECTOR + 0xFF8)) return false;
        memset(note, 0, NOTE);
        memset(counter, 0, 6);
        return true;
    }
    const uint8_t last = s.sector[0] % SECTIONS; // the save's first section goes one sector further each time
    if (note) {
        // {u32 count, u8 slot, u8 last, u8 version, u8 sector[14]}. The version is the one the slot's Hall of Fame sector
        // starts with ("BX19": the older versions' saves, "BX21"), which carries the save's count as well.
        const uint8_t* hall = now + (2 * SECTIONS + s.slot) * SECTOR;
        if (hall[0] != 'B' || hall[1] != 'X' || hall[2] < '0' || hall[2] > '9' || hall[3] < '0' || hall[3] > '9'
            || le32(hall + 0xFFC) != s.count) return false;
        put32(note, s.count);
        note[4] = (uint8_t) s.slot;
        note[5] = last;
        note[6] = (uint8_t) ((hall[2] - '0') * 10 + hall[3] - '0');
        memcpy(note + 7, s.sector, SECTIONS);
    }
    put32(counter, s.count);
    counter[4] = last;
    counter[5] = 0;
    return true;
}
