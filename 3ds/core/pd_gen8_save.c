// LOOK AT A SAVE's reader: pd_gen8_save.h.
#include "pd_gen8_save.h"

#include <stdio.h>
#include <string.h>

#include "pd_ds_save.h"
#include "pd_experience.h"
#include "pd_tr.h"

enum {
    ITEMS = 0x563C, PARTY = 0x14098, BOX_LAYOUT = 0x148AA, BOX_NAME = 0x22, BOXES = 0x14EF4, TRAINER = 0x79BB4, PLAY_TIME = 0x79C04,
    DEX = 0x7A328, HASH = 0xE9818,
    MON = 0x158, STORED = 0x148, PART = 0x50, // a record, what its checksum covers, one of its four parts
    NOWHERE = 0xFFFF,                         // "no place": 0 is one here
};

// Each update's file size and the number it starts with.
static const struct { long size; uint32_t number; const char* name; } UPDATES[] = {
    { 0xE9828, 0x25, "1.0" }, { 0xEDC20, 0x2C, "1.1" }, { 0xEED8C, 0x32, "1.2" }, { 0xEF0A4, 0x34, "1.3" },
};
#define UPDATE_COUNT ((int) (sizeof UPDATES / sizeof *UPDATES))

static unsigned u16(const uint8_t* b, size_t o) { return b[o] | (unsigned) b[o + 1] << 8; }
static uint32_t u32(const uint8_t* b, size_t o) { return u16(b, o) | (uint32_t) u16(b, o + 2) << 16; }

// --- the file's MD5 (RFC 1321), its own sixteen bytes taken as zeroes ---

static void md5_block(uint32_t st[4], const uint8_t p[64]) {
    static const uint8_t TURN[4][4] = { { 7, 12, 17, 22 }, { 5, 9, 14, 20 }, { 4, 11, 16, 23 }, { 6, 10, 15, 21 } };
    static const uint32_t K[64] = {
        0xd76aa478, 0xe8c7b756, 0x242070db, 0xc1bdceee, 0xf57c0faf, 0x4787c62a, 0xa8304613, 0xfd469501, 0x698098d8, 0x8b44f7af, 0xffff5bb1,
        0x895cd7be, 0x6b901122, 0xfd987193, 0xa679438e, 0x49b40821, 0xf61e2562, 0xc040b340, 0x265e5a51, 0xe9b6c7aa, 0xd62f105d, 0x02441453,
        0xd8a1e681, 0xe7d3fbc8, 0x21e1cde6, 0xc33707d6, 0xf4d50d87, 0x455a14ed, 0xa9e3e905, 0xfcefa3f8, 0x676f02d9, 0x8d2a4c8a, 0xfffa3942,
        0x8771f681, 0x6d9d6122, 0xfde5380c, 0xa4beea44, 0x4bdecfa9, 0xf6bb4b60, 0xbebfbc70, 0x289b7ec6, 0xeaa127fa, 0xd4ef3085, 0x04881d05,
        0xd9d4d039, 0xe6db99e5, 0x1fa27cf8, 0xc4ac5665, 0xf4292244, 0x432aff97, 0xab9423a7, 0xfc93a039, 0x655b59c3, 0x8f0ccc92, 0xffeff47d,
        0x85845dd1, 0x6fa87e4f, 0xfe2ce6e0, 0xa3014314, 0x4e0811a1, 0xf7537e82, 0xbd3af235, 0x2ad7d2bb, 0xeb86d391,
    };
    uint32_t a = st[0], b = st[1], c = st[2], d = st[3];
    for (int i = 0; i < 64; i++) {
        uint32_t f;
        int g;
        if (i < 16) f = (b & c) | (~b & d), g = i;
        else if (i < 32) f = (d & b) | (~d & c), g = (5 * i + 1) & 15;
        else if (i < 48) f = b ^ c ^ d, g = (3 * i + 5) & 15;
        else f = c ^ (b | ~d), g = 7 * i & 15;
        const uint32_t v = a + f + K[i] + u32(p, (size_t) g * 4);
        const int r = TURN[i / 16][i & 3];
        a = d, d = c, c = b;
        b += v << r | v >> (32 - r);
    }
    st[0] += a, st[1] += b, st[2] += c, st[3] += d;
}

static bool hash_right(const uint8_t* b, size_t len) {
    uint32_t st[4] = { 0x67452301, 0xefcdab89, 0x98badcfe, 0x10325476 };
    uint8_t p[64];
    for (size_t at = 0, end = (len + 9 + 63) / 64 * 64; at < end; at += 64) {
        for (size_t i = 0; i < 64; i++) {
            const size_t o = at + i;
            p[i] = o < len ? (o >= HASH && o < HASH + 16 ? 0 : b[o]) : o == len ? 0x80 : 0;
        }
        if (at + 64 == end)
            for (int i = 0; i < 8; i++) p[56 + i] = (uint8_t) ((uint64_t) len * 8 >> (8 * i));
        md5_block(st, p);
    }
    for (int i = 0; i < 4; i++) if (st[i] != u32(b, HASH + (size_t) i * 4)) return false;
    return true;
}

// --- text and records ---

// [n] UTF-16 units at most, as UTF-8; the games' own gender signs as the letters' font has them.
static void text(const uint8_t* b, size_t off, int n, char* out, size_t len) {
    size_t at = 0;
    for (int i = 0; i < n; i++) {
        uint32_t ch = u16(b, off + (size_t) i * 2);
        if (!ch) break;
        if (ch == 0xE08E) ch = 0x2642;
        else if (ch == 0xE08F) ch = 0x2640;
        else if (ch >= 0xD800 && ch < 0xDC00 && i + 1 < n && (u16(b, off + (size_t) i * 2 + 2) & 0xFC00) == 0xDC00)
            ch = 0x10000 + ((ch & 0x3FF) << 10) + (u16(b, off + (size_t) ++i * 2) & 0x3FF);
        else if (ch >= 0xD800 && ch < 0xE000) ch = '?'; // half a letter
        const int size = ch < 0x80 ? 1 : ch < 0x800 ? 2 : ch < 0x10000 ? 3 : 4;
        if (at + (size_t) size >= len) break;
        if (size == 1) out[at++] = (char) ch;
        else {
            out[at++] = (char) ((0xF00 >> size) | ch >> (6 * (size - 1)));
            for (int k = size - 2; k >= 0; k--) out[at++] = (char) (0x80 | (ch >> (6 * k) & 0x3F));
        }
    }
    out[at] = 0;
}

// Gen 6's cipher: the games' random numbers from [seed] over [len] bytes.
static void decipher(uint8_t* b, int len, uint32_t seed) {
    for (int i = 0; i < len; i += 2) {
        seed = seed * 0x41C64E6Du + 0x6073u;
        const unsigned v = u16(b, (size_t) i) ^ seed >> 16;
        b[i] = (uint8_t) v;
        b[i + 1] = (uint8_t) (v >> 8);
    }
}

// Which part each of the four places holds, by (constant >> 13 & 31) % 24.
static const uint8_t ORDERS[24][4] = {
    { 0, 1, 2, 3 }, { 0, 1, 3, 2 }, { 0, 2, 1, 3 }, { 0, 2, 3, 1 }, { 0, 3, 1, 2 }, { 0, 3, 2, 1 }, { 1, 0, 2, 3 }, { 1, 0, 3, 2 },
    { 1, 2, 0, 3 }, { 1, 2, 3, 0 }, { 1, 3, 0, 2 }, { 1, 3, 2, 0 }, { 2, 0, 1, 3 }, { 2, 0, 3, 1 }, { 2, 1, 0, 3 }, { 2, 1, 3, 0 },
    { 2, 3, 0, 1 }, { 2, 3, 1, 0 }, { 3, 0, 1, 2 }, { 3, 0, 2, 1 }, { 3, 1, 0, 2 }, { 3, 1, 2, 0 }, { 3, 2, 0, 1 }, { 3, 2, 1, 0 },
};

static bool known(int species) { return species >= 1 && species <= PD_G8_SPECIES; }

static int level_for(int species, uint32_t exp) {
    const uint32_t* t = pd_experience_tables[known(species) && pd_g8_growth[species] < 6 ? pd_g8_growth[species] : 0];
    int level = 1;
    while (level < 100 && t[level + 1] <= exp) level++;
    return level;
}

// The games before Sun and Moon (and the 3DS's Game Boy ones) print an ID of five digits, the later ones six.
static void id_text(uint32_t tid, uint32_t sid, bool five, char out[8]) {
    if (five) snprintf(out, 8, "%05u", (unsigned) (tid & 0xFFFF));
    else snprintf(out, 8, "%06u", (unsigned) ((sid << 16 | tid) % 1000000u));
}

static void read_mon(const uint8_t* at, bool party, struct pd_g8_mon* m) {
    uint8_t raw[MON], p[MON];
    memset(m, 0, sizeof *m);
    memcpy(raw, at, MON);
    bool blank = true;
    for (int i = 0; blank && i < MON; i++) blank = !raw[i];
    if (blank) {
        m->empty = true;
        return;
    }
    const uint32_t constant = u32(raw, 0);
    decipher(raw + 8, STORED - 8, constant);
    decipher(raw + STORED, MON - STORED, constant);
    memcpy(p, raw, MON);
    for (int k = 0; k < 4; k++) memcpy(p + 8 + PART * ORDERS[(constant >> 13 & 31) % 24][k], raw + 8 + PART * k, PART);
    unsigned sum = 0;
    for (size_t i = 8; i < STORED; i += 2) sum += u16(p, i);
    const bool adds = (sum & 0xFFFF) == u16(p, 6);
    m->species = (int) u16(p, 0x08);
    m->empty = adds && !m->species;
    m->badEgg = !adds || u16(p, 4) != 0;
    m->item = (int) u16(p, 0x0A);
    m->tid = u16(p, 0x0C);
    m->sid = u16(p, 0x0E);
    m->exp = u32(p, 0x10);
    m->ability = (int) u16(p, 0x14);
    m->personality = u32(p, 0x1C);
    m->nature = p[0x20];
    m->statNature = p[0x21];
    m->gender = (p[0x22] >> 2 & 3) > 1 ? 2 : p[0x22] >> 2 & 3;
    m->form = p[0x24];
    m->pokerus = p[0x32];
    text(p, 0x58, 13, m->nickname, sizeof m->nickname);
    const uint32_t ivs = u32(p, 0x8C);
    m->egg = ivs >> 30 & 1;
    for (int i = 0; i < 6; i++) {
        m->evs[i] = p[0x26 + i];
        m->ivs[i] = (int) (ivs >> (5 * i) & 31);
        m->stats[i] = u16(p, 0x14A) ? (int) u16(p, 0x14A + (size_t) i * 2) : 0; // HP 0: the game left them out
    }
    for (int i = 0; i < 4; i++) {
        m->moves[i] = (int) u16(p, 0x72 + (size_t) i * 2);
        m->pp[i] = p[0x7A + i];
        m->ppUps[i] = p[0x7E + i] & 3;
    }
    m->hp = (int) u16(p, 0x8A);
    m->friendship = p[p[0xC4] == 1 ? 0xC8 : 0x112]; // the trainer's it's with
    m->version = p[0xDE];
    text(p, 0xF8, 13, m->ot, sizeof m->ot);
    const unsigned egg = u16(p, 0x120); // where its egg came from
    m->hatched = egg && egg != NOWHERE;
    m->metLevel = m->hatched ? 0 : p[0x125] & 0x7F;
    const uint32_t mix = m->personality ^ m->personality >> 16 ^ m->tid ^ m->sid;
    m->shiny = (mix & 0xFFFF) < 16;
    m->level = party && p[0x148] >= 1 && p[0x148] <= 100 ? p[0x148] : level_for(m->species, m->exp);
    id_text(m->tid, m->sid, (m->version >= 1 && m->version <= 29) || (m->version >= 35 && m->version <= 41), m->id);
}

// --- the save ---

bool pd_g8_size(long size) {
    for (int i = 0; i < UPDATE_COUNT; i++) if (UPDATES[i].size == size) return true;
    return false;
}

bool pd_g8_mon(const struct pd_g8_save* s, int box, int slot, struct pd_g8_mon* out) {
    const bool party = box == PD_G8_PARTY;
    memset(out, 0, sizeof *out);
    out->empty = true;
    if (party ? slot < 0 || slot >= s->party : box < 0 || box >= PD_G8_BOXES || slot < 0 || slot >= PD_G8_BOX_SLOTS) return false;
    read_mon(s->b + (party ? PARTY + slot * MON : BOXES + (box * PD_G8_BOX_SLOTS + slot) * MON), party, out);
    return !out->empty;
}

int pd_g8_box_count(const struct pd_g8_save* s, int box) {
    if (box == PD_G8_PARTY) return s->party;
    struct pd_g8_mon m;
    int n = 0;
    for (int i = 0; i < PD_G8_BOX_SLOTS; i++) n += pd_g8_mon(s, box, i, &m);
    return n;
}

void pd_g8_box_name(const struct pd_g8_save* s, int box, char* out, size_t len) {
    out[0] = 0;
    if (box >= 0 && box < PD_G8_BOXES) text(s->b, BOX_LAYOUT + (size_t) (BOX_NAME * box), BOX_NAME / 2, out, len);
}

// Whether the party and most of what's in the boxes decode.
static bool readable(const struct pd_g8_save* s) {
    struct pd_g8_mon m;
    int used = 0, bad = 0;
    for (int i = 0; i < s->party; i++)
        if (pd_g8_mon(s, PD_G8_PARTY, i, &m), m.badEgg || !known(m.species)) return false;
    for (int b = 0; b < PD_G8_BOXES; b++)
        for (int i = 0; i < PD_G8_BOX_SLOTS; i++)
            if (pd_g8_mon(s, b, i, &m)) used++, bad += m.badEgg || !known(m.species);
    return bad * 2 <= used;
}

const char* pd_g8_open(struct pd_g8_save* s, const uint8_t* b, size_t len) {
    static char why[400];
    memset(s, 0, sizeof *s);
    for (int i = 0; i < UPDATE_COUNT; i++)
        if ((size_t) UPDATES[i].size == len && u32(b, 0) == UPDATES[i].number) s->update = UPDATES[i].name;
    if (!s->update) {
        PD_TRF1(why, "This isn't a Brilliant Diamond or Shining Pearl save. The file is named {0}", PD_G8_FILE);
        return why;
    }
    s->b = b;
    s->len = len;
    s->party = b[PARTY + 6 * MON];
    if (s->party > 6 || !readable(s)) return pd_tr("The save doesn't read as Brilliant Diamond's or Shining Pearl's");
    s->intact = hash_right(b, len);
    text(b, TRAINER, 13, s->trainer, sizeof s->trainer);
    s->tid = u16(b, TRAINER + 0x1C);
    s->sid = u16(b, TRAINER + 0x1E);
    id_text(s->tid, s->sid, false, s->id);
    s->money = u32(b, TRAINER + 0x20);
    s->badges = b[TRAINER + 0x29] > 8 ? 8 : b[TRAINER + 0x29];
    s->pearl = b[TRAINER + 0x2B] == 1;
    snprintf(s->time, sizeof s->time, "%u:%02u", u16(b, PLAY_TIME), b[PLAY_TIME + 2]);
    s->currentBox = b[BOX_LAYOUT + 0x61E] >= PD_G8_BOXES ? PD_G8_BOXES - 1 : b[BOX_LAYOUT + 0x61E];
    for (int i = 0; i < PD_G8_SPECIES; i++) { // each species' word: 2 seen, 3 caught
        const uint32_t state = u32(b, DEX + (size_t) i * 4);
        s->seen += state == 2 || state == 3;
        s->caught += state == 3;
    }
    s->national = u32(b, DEX + 0x30B4) == 1;
    return NULL;
}

// 16 bytes an item at its number, how many first; one never had has no place in the sort order.
int pd_g8_pocket(const struct pd_g8_save* s, int pocket, int* items, int* counts, int max) {
    unsigned orders[PD_G8_POCKET_ITEMS];
    int n = 0;
    if (pocket < 0 || pocket >= PD_G8_POCKETS) return 0;
    if (max > PD_G8_POCKET_ITEMS) max = PD_G8_POCKET_ITEMS;
    for (int i = pd_g8_pocket_start[pocket]; i < pd_g8_pocket_start[pocket + 1] && n < max; i++) {
        const int item = pd_g8_pocket_items[i];
        const uint32_t many = u32(s->b, ITEMS + (size_t) item * 16);
        const unsigned order = u16(s->b, ITEMS + (size_t) item * 16 + 12);
        if (many < 1 || many > 999 || !order) continue;
        int at = n++;
        for (; at > 0 && orders[at - 1] > order; at--) orders[at] = orders[at - 1], items[at] = items[at - 1], counts[at] = counts[at - 1];
        orders[at] = order, items[at] = item, counts[at] = (int) many;
    }
    return n;
}

// --- names ---

const char* pd_g8_species_name(int species) { return known(species) ? pd_ds_save_species_name(species) : ""; }
const char* pd_g8_move_name(int move) { return move > 0 && move < PD_G8_MOVES && pd_g8_move_names[move] ? pd_g8_move_names[move] : ""; }
const char* pd_g8_item_name(int item) { return item > 0 && item < PD_G8_ITEMS && pd_g8_item_names[item] ? pd_g8_item_names[item] : ""; }
const char* pd_g8_ability_name(int ability, char* buf, size_t len) {
    if (ability > 0 && ability < PD_G8_ABILITIES && pd_g8_ability_names[ability]) return pd_g8_ability_names[ability];
    snprintf(buf, len, "#%d", ability);
    return buf;
}

const char* pd_g8_game_name(int version) {
    static const char* const NAMES[] = {
        [1] = "SAPPHIRE", [2] = "RUBY", [3] = "EMERALD", [4] = "FIRERED", [5] = "LEAFGREEN", [7] = "HEARTGOLD", [8] = "SOULSILVER",
        [10] = "DIAMOND", [11] = "PEARL", [12] = "PLATINUM", [15] = "COLOSSEUM / XD", [20] = "WHITE", [21] = "BLACK", [22] = "WHITE 2",
        [23] = "BLACK 2", [24] = "X", [25] = "Y", [26] = "ALPHA SAPPHIRE", [27] = "OMEGA RUBY", [30] = "SUN", [31] = "MOON",
        [32] = "ULTRA SUN", [33] = "ULTRA MOON", [34] = "GO", [35] = "RED", [36] = "GREEN", [37] = "BLUE", [38] = "YELLOW", [39] = "GOLD",
        [40] = "SILVER", [41] = "CRYSTAL", [42] = "LET'S GO PIKACHU", [43] = "LET'S GO EEVEE", [44] = "SWORD", [45] = "SHIELD",
        [47] = "LEGENDS ARCEUS", [48] = "BRILLIANT DIAMOND", [49] = "SHINING PEARL", [50] = "SCARLET", [51] = "VIOLET",
    };
    const int count = (int) (sizeof NAMES / sizeof *NAMES);
    return version > 0 && version < count && NAMES[version] ? NAMES[version] : "?";
}

void pd_g8_set_mon(const struct pd_g8_mon* m, struct pd_set_mon* o) {
    char buf[16];
    memset(o, 0, sizeof *o);
    o->gen = 8;
    o->species = m->species;
    o->form = m->form;
    snprintf(o->speciesOwn, sizeof o->speciesOwn, "%s", pd_g8_species_name(m->species));
    if (!known(m->species)) snprintf(o->speciesOwn, sizeof o->speciesOwn, "#%d", m->species);
    snprintf(o->nickname, sizeof o->nickname, "%s", m->nickname);
    o->egg = m->egg;
    o->badEgg = m->badEgg;
    o->gender = m->gender;
    o->genderRatio = known(m->species) ? pd_g8_genders[m->species] : 127;
    o->item = m->item;
    snprintf(o->itemOwn, sizeof o->itemOwn, "%s", pd_g8_item_name(m->item));
    o->ability = m->ability;
    snprintf(o->abilityOwn, sizeof o->abilityOwn, "%s", pd_g8_ability_name(m->ability, buf, sizeof buf));
    o->level = m->level;
    o->exp = m->exp;
    o->shiny = m->shiny;
    o->friendship = m->friendship;
    o->nature = m->nature;
    for (int i = 0; i < 6; i++) o->ivs[i] = m->ivs[i], o->evs[i] = m->evs[i];
    for (int i = 0; i < 4; i++) {
        o->moves[i] = m->moves[i];
        o->pp[i] = m->pp[i];
        snprintf(o->moveOwn[i], sizeof o->moveOwn[i], "%s", pd_g8_move_name(m->moves[i]));
    }
    o->metLevel = m->metLevel;
    o->origin = m->version;
    o->personality = m->personality;
}
