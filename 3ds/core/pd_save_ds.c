#include "pd_save_ds.h"

#include <string.h>

struct layout {
    uint32_t generalSize, pcOff, pcSize, trainer, party;
    uint32_t boxes, boxStride, curBox, boxNames;
    int boxCount;
    bool sinnoh;
    bool kanto;
    // struct Bag (its pockets' slots in the save's order: items, key items, TMs / HMs, mail, medicine, berries, balls,
    // battle items) and struct Pokedex with its National Pokedex byte: Gen4Save.kt's Gen4Layout.
    uint32_t bag;
    int pocketSlots[8];
    uint32_t dex, dexNational;
    uint32_t location; // struct Location (u32 map header, warp, x, z, direction) in FieldOverworldState
};

static const struct layout HGSS = { 0xF628, 0xF700, 0x12310, 0x64, 0x90, 0, 0x1000, 0x12000, 0x12008, 18, false, true,
                                    0x644, { 165, 50, 101, 12, 40, 64, 24, 30 }, 0x12B8, 0x337, 0x1234 };
static const struct layout PLATINUM = { 0xCF2C, 0xCF2C, 0x121E4, 0x68, 0x98, 4, 30 * 0x88, 0, 4 + 18 * 30 * 0x88, 18, true, false,
                                        0x630, { 165, 50, 100, 12, 40, 64, 15, 30 }, 0x1328, 0x319, 0x1280 };
static const struct layout DIAMOND = { 0xC100, 0xC100, 0x121E0, 0x64, 0x90, 4, 30 * 0x88, 0, 4 + 18 * 30 * 0x88, 18, true, false,
                                       0x624, { 165, 50, 100, 12, 40, 64, 15, 30 }, 0x12DC, 0x139, 0x1238 };
// The Gen 4 struct's pockets as pd_ds_pocket.
static const enum pd_ds_pocket GEN4_POCKETS[8] = { PD_DS_ITEMS, PD_DS_KEY, PD_DS_TMHM, PD_DS_MAIL, PD_DS_MEDICINE, PD_DS_BERRIES,
                                                   PD_DS_BALLS, PD_DS_BATTLE };
#define GEN4_LAST_SPECIES 493
#define GEN5_LAST_SPECIES 649

#define HALF 0x40000
#define HGSS_FOOTER 16
#define PT_FOOTER 20
#define SIGNATURE 0x20060623u
#define MON_SIZE 0x88
#define PARTY_SIZE 0xEC
#define BOX_NAME_CHARS 20

struct layout5 {
    uint32_t size, checksums, checksumsLen, dex, trainerLen, money, moneyLen;
};

static const struct layout5 BW = { 0x24000, 0x23F00, 0x8C, 0x21600, 0x68, 0x21200, 0xEC };
static const struct layout5 B2W2 = { 0x26000, 0x25F00, 0x94, 0x21400, 0xB0, 0x21100, 0xF0 };

#define G5_MAGIC 0x31053527u
#define G5_DEX_MAGIC 0xBEEFCAFEu
#define G5_BOXES 24
#define G5_BOX_STRIDE 0x1000
#define G5_BOX_LEN 0xFF0
#define G5_FIRST_BOX 0x400
#define G5_BOX_NAMES_LEN 0x3E0
#define G5_PARTY 0x18E00
#define G5_PARTY_LEN 0x534
#define G5_PARTY_SIZE 220
#define G5_TRAINER 0x19400
#define G5_ITEMS 0x18400
#define G5_LOCATION 0x19500 // struct Location: u32 type, u16 zone, s16 exit, ... (the same in Black 2 / White 2)
#define MAP_MAX 0xFFFF
// Gen5Save.kt's pocketList: where each pocket starts in the bag block and its slots.
static const struct { enum pd_ds_pocket kind; uint32_t off; int slots; } G5_POCKETS[5] = {
    { PD_DS_ITEMS, 0x000, 310 }, { PD_DS_MEDICINE, 0x7D8, 48 }, { PD_DS_TMHM, 0x624, 109 }, { PD_DS_BERRIES, 0x898, 64 },
    { PD_DS_KEY, 0x4D8, 83 },
};

// Western codes 0x100..0x1FF as UTF-8; "" = no character.
static const char* const CHARS[256] = {
    "○", "□", "△", "◇", "＠", "♫", "％", "☼",
    "☔", "☰", "❄", "☋", "♔", "♕", "☊", "⇗",
    "⇘", "☾", "¥", "♈", "♉", "♊", "♋", "♌",
    "♍", "♎", "♏", "←", "↑", "↓", "→", "‣",
    "＆", "0", "1", "2", "3", "4", "5", "6",
    "7", "8", "9", "A", "B", "C", "D", "E",
    "F", "G", "H", "I", "J", "K", "L", "M",
    "N", "O", "P", "Q", "R", "S", "T", "U",
    "V", "W", "X", "Y", "Z", "a", "b", "c",
    "d", "e", "f", "g", "h", "i", "j", "k",
    "l", "m", "n", "o", "p", "q", "r", "s",
    "t", "u", "v", "w", "x", "y", "z", "À",
    "Á", "Â", "Ã", "Ä", "Å", "Æ", "Ç", "È",
    "É", "Ê", "Ë", "Ì", "Í", "Î", "Ï", "Ð",
    "Ñ", "Ò", "Ó", "Ô", "Õ", "Ö", "×", "Ø",
    "Ù", "Ú", "Û", "Ü", "Ý", "Þ", "ß", "à",
    "á", "â", "ã", "ä", "å", "æ", "ç", "è",
    "é", "ê", "ë", "ì", "í", "î", "ï", "ð",
    "ñ", "ò", "ó", "ô", "õ", "ö", "÷", "ø",
    "ù", "ú", "û", "ü", "ý", "þ", "ÿ", "Œ",
    "œ", "Ş", "ş", "ª", "º", "¹", "²", "³",
    "$", "¡", "¿", "!", "?", ",", ".", "…",
    "·", "/", "‘", "’", "“", "”", "„", "《",
    "》", "(", ")", "♂", "♀", "+", "-", "*",
    "#", "=", "&", "~", ":", ";", "♠", "♣",
    "♥", "♦", "★", "◉", "●", "■", "▲", "◆",
    "@", "♪", "%", "☀", "☁", "☂", "☃", "☺",
    "♚", "♛", "☹", "↗", "↘", "☽", " ", "⁴",
    "₧", "₦", " ", "", "", "", "", "",
    "°", "_", "＿", "", "", "", "", "",
    "", "", "", "", "", "", "", "",
    "", "", "", "", "", "", "", "",
};

static const char ORDERS[24][5] = {
    "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
    "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA",
};

static uint16_t u16(const uint8_t* b, size_t o) { return (uint16_t) (b[o] | (b[o + 1] << 8)); }
static uint32_t u32(const uint8_t* b, size_t o) { return u16(b, o) | ((uint32_t) u16(b, o + 2) << 16); }

enum pd_ds_game pd_ds_game_from_code(const char* c) {
    if (!c[0] || !c[1] || !c[2] || !c[3]) return PD_DS_NONE;
    if (!memcmp(c, "IPK", 3)) return PD_DS_HEARTGOLD;
    if (!memcmp(c, "IPG", 3)) return PD_DS_SOULSILVER;
    if (!memcmp(c, "CPU", 3)) return PD_DS_PLATINUM;
    if (!memcmp(c, "ADA", 3)) return PD_DS_DIAMOND;
    if (!memcmp(c, "APA", 3)) return PD_DS_PEARL;
    if (!memcmp(c, "IRB", 3)) return PD_DS_BLACK;
    if (!memcmp(c, "IRA", 3)) return PD_DS_WHITE;
    if (!memcmp(c, "IRE", 3)) return PD_DS_BLACK2;
    if (!memcmp(c, "IRD", 3)) return PD_DS_WHITE2;
    return PD_DS_NONE;
}

bool pd_ds_game_gen5(enum pd_ds_game g) { return g >= PD_DS_BLACK && g <= PD_DS_WHITE2; }

bool pd_ds_code_readable(const char* c) { return c[0] && c[1] && c[2] && c[3] != 'J' && c[3] != 'K'; }

uint16_t pd_ds_crc16(const uint8_t* p, size_t len) {
    uint32_t c = 0xFFFF;
    for (size_t i = 0; i < len; i++) {
        c ^= (uint32_t) p[i] << 8;
        for (int k = 0; k < 8; k++) c = (c & 0x8000) ? ((c << 1) ^ 0x1021) & 0xFFFF : (c << 1) & 0xFFFF;
    }
    return (uint16_t) c;
}

void pd_ds_crypt(const uint8_t* src, size_t len, uint32_t seed, uint8_t* dst) {
    uint32_t s = seed;
    for (size_t i = 0; i + 1 < len; i += 2) {
        s = s * 0x41C64E6Du + 0x6073u;
        uint16_t w = (uint16_t) (u16(src, i) ^ (s >> 16));
        dst[i] = (uint8_t) w;
        dst[i + 1] = (uint8_t) (w >> 8);
    }
}

const char* pd_ds_block_order(uint32_t personality) { return ORDERS[((personality >> 13) & 0x1F) % 24]; }

const char* pd_ds_char_utf8(unsigned code) { return code >= 0x100 && code <= 0x1FF ? CHARS[code - 0x100] : ""; }

// Up to max chars of u16 codes to UTF-8; stops at 0xFFFF or 0.
static void text(const uint8_t* b, size_t off, int max, char* out) {
    size_t n = 0;
    for (int i = 0; i < max; i++) {
        uint16_t c = u16(b, off + (size_t) i * 2);
        if (c == 0xFFFF || c == 0) break;
        if (c < 0x100 || c > 0x1FF) continue;
        const char* s = CHARS[c - 0x100];
        size_t l = strlen(s);
        if (n + l >= PD_DS_NAME_BYTES) break;
        memcpy(out + n, s, l);
        n += l;
    }
    out[n] = 0;
}

// UTF-16 units to UTF-8; stops at 0xFFFF or 0. Gen 5 prints male / female as 0x246D / 0x246E.
static void text5(const uint8_t* b, size_t off, int max, char* out) {
    size_t n = 0;
    for (int i = 0; i < max; i++) {
        uint16_t c = u16(b, off + (size_t) i * 2);
        if (c == 0xFFFF || c == 0) break;
        if (c == 0x246D) c = 0x2642;
        else if (c == 0x246E) c = 0x2640;
        if (c >= 0xD800 && c <= 0xDFFF) continue;
        char s[3];
        size_t l;
        if (c < 0x80) s[0] = (char) c, l = 1;
        else if (c < 0x800) s[0] = (char) (0xC0 | (c >> 6)), s[1] = (char) (0x80 | (c & 0x3F)), l = 2;
        else s[0] = (char) (0xE0 | (c >> 12)), s[1] = (char) (0x80 | ((c >> 6) & 0x3F)), s[2] = (char) (0x80 | (c & 0x3F)), l = 3;
        if (n + l >= PD_DS_NAME_BYTES) break;
        memcpy(out + n, s, l);
        n += l;
    }
    out[n] = 0;
}

static void decode_mon(const uint8_t* rec, struct pd_ds_mon* m, bool gen5) {
    memset(m, 0, sizeof *m);
    size_t i = 0;
    while (i < MON_SIZE && !rec[i]) i++;
    if (i == MON_SIZE) {
        m->empty = true;
        m->checksumOk = true;
        return;
    }
    uint32_t pid = u32(rec, 0);
    uint16_t sum = u16(rec, 6);
    uint8_t stored[128], logical[128];
    pd_ds_crypt(rec + 8, 128, sum, stored);
    const char* order = pd_ds_block_order(pid);
    for (int slot = 0; slot < 4; slot++) memcpy(logical + (order[slot] - 'A') * 32, stored + slot * 32, 32);
    uint32_t t = 0;
    for (int k = 0; k < 64; k++) t = (t + u16(logical, (size_t) k * 2)) & 0xFFFF;
    m->checksumOk = t == sum;
    if (m->checksumOk && !u16(logical, 0)) {
        memset(m, 0, sizeof *m);
        m->empty = m->checksumOk = true;
        return;
    }
    m->personality = pid;
    m->species = u16(logical, 0);
    m->heldItem = u16(logical, 2);
    m->otId = u16(logical, 4);
    m->otSecret = u16(logical, 6);
    m->exp = u32(logical, 8);
    for (int k = 0; k < 4; k++) {
        m->moves[k] = u16(logical, 32 + (size_t) k * 2);
        m->pp[k] = logical[32 + 8 + k];
    }
    uint32_t iv = u32(logical, 32 + 0x10);
    m->egg = (iv >> 30) & 1;
    m->shiny = ((m->otId ^ m->otSecret ^ (pid >> 16) ^ (pid & 0xFFFF)) < 8);
    if (gen5) text5(logical, 64, 11, m->nickname);
    else text(logical, 64, 11, m->nickname);
}

void pd_ds_decode_mon(const uint8_t* rec, struct pd_ds_mon* m) { decode_mon(rec, m, false); }

static bool party_mon(const uint8_t* g, size_t off, size_t size, bool gen5, struct pd_ds_mon* m) {
    decode_mon(g + off, m, gen5);
    if (m->empty) return false;
    uint8_t ext[PARTY_SIZE - MON_SIZE];
    pd_ds_crypt(g + off + MON_SIZE, size - MON_SIZE, m->personality, ext);
    m->level = ext[4];
    m->hp = u16(ext, 6);
    m->maxHp = u16(ext, 8);
    return true;
}

// SaveCounterCompare: 1 if a is newer, -1 if older; 0 is newer than 0xFFFFFFFF.
static int compare(uint32_t a, uint32_t b) {
    if (a == 0xFFFFFFFFu && b == 0) return -1;
    if (a == 0 && b == 0xFFFFFFFFu) return 1;
    return a > b ? 1 : a < b ? -1 : 0;
}

struct check {
    bool valid;
    uint32_t global, count;
};

static struct check hgss_check(const uint8_t* f, size_t off, uint32_t size, int slot) {
    struct check c = { false, 0, 0 };
    size_t o = off + size - HGSS_FOOTER;
    uint32_t magic = u32(f, o + 8);
    c.count = c.global = u32(f, o);
    c.valid = u32(f, o + 4) == size && (magic == 0x20060623u || magic == 0x20070903u) && u16(f, o + 12) == slot &&
              pd_ds_crc16(f + off, size - HGSS_FOOTER) == u16(f, o + 14);
    return c;
}

static struct check pt_check(const uint8_t* f, size_t off, uint32_t size, int id) {
    struct check c = { false, 0, 0 };
    size_t o = off + size - PT_FOOTER;
    c.global = u32(f, o);
    c.count = u32(f, o + 4);
    c.valid = u32(f, o + 8) == size && u32(f, o + 12) == SIGNATURE && f[o + 16] == id &&
              pd_ds_crc16(f + off, size - PT_FOOTER) == u16(f, o + 18);
    return c;
}

static int pick(struct check a, struct check b) {
    if (a.valid && b.valid) {
        int gd = compare(a.global, b.global);
        if (gd) return gd > 0 ? 0 : 1;
        return compare(a.count, b.count) < 0 ? 1 : 0;
    }
    return a.valid ? 0 : b.valid ? 1 : -1;
}

static bool pick_blocks(const uint8_t* f, const struct layout* l, int* gh, int* ph, uint32_t* counter) {
    if (!l->sinnoh) {
        int best = -1;
        for (int h = 0; h < 2; h++) {
            struct check g = hgss_check(f, (size_t) h * HALF, l->generalSize, 0);
            struct check p = hgss_check(f, (size_t) h * HALF + l->pcOff, l->pcSize, 1);
            if (!g.valid || !p.valid || g.count != p.count) continue;
            if (best < 0 || compare(g.count, *counter) > 0) {
                best = h;
                *counter = g.count;
            }
        }
        *gh = *ph = best;
        return best >= 0;
    }
    struct check g[2], p[2];
    for (int h = 0; h < 2; h++) {
        g[h] = pt_check(f, (size_t) h * HALF, l->generalSize, 0);
        p[h] = pt_check(f, (size_t) h * HALF + l->pcOff, l->pcSize, 1);
    }
    *gh = pick(g[0], g[1]);
    *ph = pick(p[0], p[1]);
    if (*gh < 0 || *ph < 0 || g[*gh].global != p[*ph].global) return false;
    *counter = g[*gh].global;
    return true;
}

// One Gen 5 copy: footer magic, the checksum block's CRC, the Pokedex magic, and every block read here with its CRC
// matching both the table and its inline copy.
static bool g5_valid(const uint8_t* f, const struct layout5* l) {
    size_t foot = l->checksums + l->checksumsLen;
    if (u32(f, foot + 8) != G5_MAGIC || pd_ds_crc16(f + l->checksums, l->checksumsLen) != u16(f, foot + 0x0E)) return false;
    if (u32(f, l->dex) != G5_DEX_MAGIC) return false;
    for (int i = 0; i < 4 + G5_BOXES; i++) {
        uint32_t off, len;
        int idx;
        if (i == 0) off = 0, len = G5_BOX_NAMES_LEN, idx = 0;
        else if (i <= G5_BOXES) off = G5_FIRST_BOX + (uint32_t) (i - 1) * G5_BOX_STRIDE, len = G5_BOX_LEN, idx = i;
        else if (i == G5_BOXES + 1) off = G5_PARTY, len = G5_PARTY_LEN, idx = 26;
        else if (i == G5_BOXES + 2) off = G5_TRAINER, len = l->trainerLen, idx = 27;
        else off = l->money, len = l->moneyLen, idx = 52;
        uint16_t c = pd_ds_crc16(f + off, len);
        if (c != u16(f, l->checksums + 2 * (size_t) idx) || c != u16(f, off + len + 2)) return false;
    }
    return true;
}

static void read_pocket(const uint8_t* g, uint32_t off, int slots, struct pd_ds_bag_pocket* p) {
    p->count = 0;
    for (int i = 0; i < slots && p->count < PD_DS_POCKET_SLOTS; i++) {
        uint16_t id = u16(g, off + (size_t) i * 4), n = u16(g, off + (size_t) i * 4 + 2);
        if (id && n) p->items[p->count++] = (struct pd_ds_item) { id, n };
    }
}

static bool bit(const uint8_t* b, size_t off, int index) { return (b[off + (size_t) index / 8] >> (index % 8)) & 1; }

static bool seen5(const uint8_t* g, uint32_t dex, int species) {
    for (int r = 0; r < 4; r++)
        if (bit(g, dex + 0x5C + (size_t) r * 0x54, species - 1)) return true;
    return false;
}

static void count_dex(const uint8_t* g, uint32_t dex, bool gen5, struct pd_ds_save* out) {
    int last = gen5 ? GEN5_LAST_SPECIES : GEN4_LAST_SPECIES;
    out->dexLast = last;
    for (int sp = 1; sp <= last; sp++) {
        bool caught = bit(g, dex + (gen5 ? 0x08 : 0x04), sp - 1);
        bool seen = caught || (gen5 ? seen5(g, dex, sp) : bit(g, dex + 0x44, sp - 1));
        out->dexCaught += caught;
        out->dexSeen += seen;
        if (caught) out->dexCaughtBits[sp / 8] |= (uint8_t) (1 << sp % 8);
        if (seen) out->dexSeenBits[sp / 8] |= (uint8_t) (1 << sp % 8);
    }
}

static bool read5(const uint8_t* file, enum pd_ds_game game, struct pd_ds_save* out) {
    const struct layout5* l = game == PD_DS_BLACK || game == PD_DS_WHITE ? &BW : &B2W2;
    int h = g5_valid(file, l) ? 0 : g5_valid(file + l->size, l) ? 1 : -1;
    if (h < 0) return false;
    const uint8_t* g = file + (size_t) h * l->size;
    uint32_t count = u32(g, G5_PARTY + 4);
    if (count > 6) return false;
    out->game = game;
    out->half = out->pcHalf = h;
    out->generalOk = out->pcOk = true;
    text5(g, G5_TRAINER + 4, 8, out->trainer);
    out->trainerId = u16(g, G5_TRAINER + 0x14);
    out->secretId = u16(g, G5_TRAINER + 0x16);
    out->gender = g[G5_TRAINER + 0x21] & 1;
    out->money = u32(g, l->money);
    out->badgeBits[0] = g[l->money + 4];
    for (int b = 0; b < 8; b++) out->badgeCount += (out->badgeBits[0] >> b) & 1;
    out->playHours = u16(g, G5_TRAINER + 0x24);
    out->playMinutes = g[G5_TRAINER + 0x26];
    out->partyCount = (int) count;
    for (int i = 0; i < out->partyCount; i++) party_mon(g, G5_PARTY + 8 + (size_t) i * G5_PARTY_SIZE, G5_PARTY_SIZE, true, &out->party[i]);
    for (int p = 0; p < 5; p++) read_pocket(g, G5_ITEMS + G5_POCKETS[p].off, G5_POCKETS[p].slots, &out->bag[G5_POCKETS[p].kind]);
    count_dex(g, l->dex, true, out);
    out->nationalDex = u32(g, l->dex + 4) & 1;
    out->savedMap = u16(g, G5_LOCATION + 4);
    out->boxCount = G5_BOXES;
    out->currentBox = g[0] < G5_BOXES ? g[0] : 0;
    for (int b = 0; b < G5_BOXES; b++) {
        text5(g, 4 + 0x28 * (size_t) b, 10, out->boxes[b].name);
        for (int s = 0; s < PD_DS_BOX_SLOTS; s++)
            decode_mon(g + G5_FIRST_BOX + (size_t) b * G5_BOX_STRIDE + (size_t) s * MON_SIZE, &out->boxes[b].mons[s], true);
    }
    return true;
}

bool pd_ds_save_read(const uint8_t* file, size_t len, enum pd_ds_game game, struct pd_ds_save* out) {
    memset(out, 0, sizeof *out);
    if (pd_ds_game_gen5(game)) return file && len >= PD_DS_SAVE_SIZE && read5(file, game, out);
    const struct layout* l = game == PD_DS_HEARTGOLD || game == PD_DS_SOULSILVER ? &HGSS
                             : game == PD_DS_PLATINUM                            ? &PLATINUM
                             : game == PD_DS_DIAMOND || game == PD_DS_PEARL      ? &DIAMOND
                                                                                 : NULL;
    if (!l || !file || len < PD_DS_SAVE_SIZE) return false;
    int gh, ph;
    uint32_t counter = 0;
    if (!pick_blocks(file, l, &gh, &ph, &counter)) return false;
    const uint8_t* g = file + (size_t) gh * HALF;
    const uint8_t* pc = file + (size_t) ph * HALF + l->pcOff;
    out->game = game;
    out->half = gh;
    out->pcHalf = ph;
    out->counter = counter;
    out->generalOk = out->pcOk = true;
    text(g, l->trainer, 8, out->trainer);
    out->trainerId = u16(g, l->trainer + 0x10);
    out->secretId = u16(g, l->trainer + 0x12);
    out->money = u32(g, l->trainer + 0x14);
    out->gender = g[l->trainer + 0x18] & 1;
    out->badgeBits[0] = g[l->trainer + 0x1A];
    out->badgeBits[1] = l->kanto ? g[l->trainer + 0x1F] : 0;
    for (int i = 0; i < 2; i++)
        for (int b = 0; b < 8; b++) out->badgeCount += (out->badgeBits[i] >> b) & 1;
    out->playHours = u16(g, l->trainer + 0x22);
    out->playMinutes = g[l->trainer + 0x24];
    out->playSeconds = g[l->trainer + 0x25];
    uint32_t count = u32(g, l->party + 4);
    if (count > 6) return false;
    out->partyCount = (int) count;
    for (int i = 0; i < out->partyCount; i++) party_mon(g, l->party + 8 + (size_t) i * PARTY_SIZE, PARTY_SIZE, false, &out->party[i]);
    uint32_t pocket = l->bag;
    for (int p = 0; p < 8; p++) {
        read_pocket(g, pocket, l->pocketSlots[p], &out->bag[GEN4_POCKETS[p]]);
        pocket += (uint32_t) l->pocketSlots[p] * 4;
    }
    count_dex(g, l->dex, false, out);
    out->nationalDex = g[l->dex + l->dexNational] != 0;
    uint32_t map = u32(g, l->location);
    out->savedMap = map < MAP_MAX ? (int) map : -1;
    out->boxCount = l->boxCount;
    uint32_t cur = u32(pc, l->curBox);
    out->currentBox = cur < (uint32_t) l->boxCount ? (int) cur : 0;
    for (int b = 0; b < l->boxCount; b++) {
        text(pc, l->boxNames + (size_t) b * BOX_NAME_CHARS * 2, BOX_NAME_CHARS, out->boxes[b].name);
        for (int s = 0; s < PD_DS_BOX_SLOTS; s++)
            pd_ds_decode_mon(pc + l->boxes + (size_t) b * l->boxStride + (size_t) s * MON_SIZE, &out->boxes[b].mons[s]);
    }
    return true;
}

bool pd_ds_dex_caught(const struct pd_ds_save* s, int species) {
    return species >= 1 && species <= s->dexLast && (s->dexCaughtBits[species / 8] >> species % 8 & 1);
}

bool pd_ds_dex_seen(const struct pd_ds_save* s, int species) {
    return species >= 1 && species <= s->dexLast && (s->dexSeenBits[species / 8] >> species % 8 & 1);
}
