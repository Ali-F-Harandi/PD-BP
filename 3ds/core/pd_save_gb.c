// pd_save_gb.h: the app's GbSaveFile.kt, GbGameData.kt, GbSave.kt and GbTrade.kt in C.
#include "pd_save_gb.h"

#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_experience.h"
#include "pd_gb.h"
#include "pd_save.h"
#include "pd_tables.h"
#include "pd_tr.h"

#define EGG 253
#define EVERSTONE 0x70
#define UNOWN 201
#define PIKACHU 25
#define END 0x50
#define MAX_STACK 99
#define MAIL_AT 0x600
#define MAIL_BACKUP 0x71A
#define BOXES_AT 0x4000
#define BANK 0x2000

struct part { int main, copy, len; };
struct pd_gbs_layout {
    int gen;
    int from, last, checksum; // what the main sum covers (last byte included), and where it is
    struct part backup[5];
    int backups, backupChecksum;
    int check[2][2]; // Gen 2's check values, both copies'
    int playerName, playerId, money, badges, badgeBytes, playHours, playMinutes;
    int caught, seen, items, itemSlots, party, curBoxNumber, curBox, boxCount, boxSize, boxesPerBank, events;
    int keyItems, balls, tmsHms, boxNames, unownDex, firstUnown, dailyFlags;
};
static const struct pd_gbs_layout GEN1 = {
    .gen = 1, .from = 0x2598, .last = 0x3522, .checksum = 0x3523,
    .playerName = 0x2598, .playerId = 0x2605, .money = 0x25F3, .badges = 0x2602, .badgeBytes = 1, .playHours = 0x2CED, .playMinutes = 0x2CEF,
    .caught = 0x25A3, .seen = 0x25B6, .items = 0x25C9, .itemSlots = 20,
    .party = 0x2F2C, .curBoxNumber = 0x284C, .curBox = 0x30C0, .boxCount = 12, .boxSize = 0x462, .boxesPerBank = 6, .events = 0x29F3,
};
static const struct pd_gbs_layout GOLD_SILVER = {
    .gen = 2, .from = 0x2009, .last = 0x2D68, .checksum = 0x2D69,
    .backup = { { 0x2009, 0x15C7, 0x226 }, { 0x222F, 0x3D96, 0x1AA }, { 0x23D9, 0x0C6B, 0x47D }, { 0x2856, 0x7E39, 0x34 }, { 0x288A, 0x10E8, 0x4DF } },
    .backups = 5, .backupChecksum = 0x7E6D, .check = { { 0x2008, 0x2D6B }, { 0x7E38, 0x7E6F } },
    .playerName = 0x200B, .playerId = 0x2009, .money = 0x23DB, .badges = 0x23E4, .badgeBytes = 2, .playHours = 0x2053, .playMinutes = 0x2055,
    .caught = 0x2A4C, .seen = 0x2A6C, .items = 0x241F, .itemSlots = 20,
    .party = 0x288A, .curBoxNumber = 0x2724, .curBox = 0x2D6C, .boxCount = 14, .boxSize = 0x450, .boxesPerBank = 7, .events = 0x261F,
    .keyItems = 0x2449, .balls = 0x2464, .tmsHms = 0x23E6, .boxNames = 0x2727, .unownDex = 0x2A8C, .firstUnown = 0x2AA7, .dailyFlags = 0x27D0,
};
static const struct pd_gbs_layout CRYSTAL = {
    .gen = 2, .from = 0x2009, .last = 0x2B82, .checksum = 0x2D0D, .backup = { { 0x2009, 0x1209, 0xB7A } },
    .backups = 1, .backupChecksum = 0x1F0D, .check = { { 0x2008, 0x2D0F }, { 0x1208, 0x1F0F } },
    .playerName = 0x200B, .playerId = 0x2009, .money = 0x23DC, .badges = 0x23E5, .badgeBytes = 2, .playHours = 0x2052, .playMinutes = 0x2054,
    .caught = 0x2A27, .seen = 0x2A47, .items = 0x2420, .itemSlots = 20,
    .party = 0x2865, .curBoxNumber = 0x2700, .curBox = 0x2D10, .boxCount = 14, .boxSize = 0x450, .boxesPerBank = 7, .events = 0x2600,
    .keyItems = 0x244A, .balls = 0x2465, .tmsHms = 0x23E7, .boxNames = 0x2703, .unownDex = 0x2A67, .firstUnown = 0x2A82, .dailyFlags = 0x27AC,
};

// The Western retail carts the core has names for (GbCart; the other European ones are the app's).
static const struct cart_id { const char *sha1, *code; const struct pd_gbs_layout* l; char language; bool yellow; } CARTS[] = {
    { "ea9bcae617fdf159b045185467ae58b2e4a48b9a", "APAE", &GEN1, 'E', false },       // Red
    { "d7037c83e1ae5b39bde3c30787637ba1d4c48ce2", "APEE", &GEN1, 'E', false },       // Blue
    { "cc7d03262ebfaf2f06772c1a480c7d9d5f4a38e1", "APSE", &GEN1, 'E', true },        // Yellow
    { "42f3714eec6eca25200d42461ff08d57c98f6d1d", "APSD", &GEN1, 'D', true },
    { "0aceec0ef7aa2ca5aa831554598d91f61a925591", "APSF", &GEN1, 'F', true },
    { "05bb8e99f24d498613930949730afa8024e77d08", "APSI", &GEN1, 'I', true },
    { "1dc242039218fba50928d1afb66b70565b6b9daf", "APSS", &GEN1, 'S', true },
    { "d8b8a3600a465308c9953dfa04f0081c05bdcb94", "AAUE", &GOLD_SILVER, 'E', false }, // Gold
    { "49b163f7e57702bc939d642a18f591de55d92dae", "AAXE", &GOLD_SILVER, 'E', false }, // Silver
    { "9254195d461ea942eaaa08cc4b83de3cf82aea0d", "AAUD", &GOLD_SILVER, 'D', false },
    { "8ecc58d621faaedf2a934bd2583d527220df7bb9", "AAXD", &GOLD_SILVER, 'D', false },
    { "f4cd194bdee0d04ca4eac29e09b8e4e9d818c133", "BYTE", &CRYSTAL, 'E', false },     // Crystal, its two revisions and Australia
    { "f2f52230b536214ef7c9924f483392993e226cfb", "BYTE", &CRYSTAL, 'E', false },
    { "a0fc810f1d4e124434f7be2c989ab5b5892ddf36", "BYTE", &CRYSTAL, 'E', false },
    { "accb584293ba056152f1fd908439b019017ff2fe", "BYTD", &CRYSTAL, 'D', false },
};
static const struct cart_id* cart_of(const char* sha1) {
    for (size_t i = 0; sha1 && i < sizeof CARTS / sizeof *CARTS; i++)
        if (!strcmp(CARTS[i].sha1, sha1)) return &CARTS[i];
    return NULL;
}
bool pd_gbs_known(const char* sha1) { return cart_of(sha1) != NULL; }

static int be16(const uint8_t* b) { return b[0] << 8 | b[1]; }
static int le16(const uint8_t* b) { return b[0] | b[1] << 8; }
static void put16(uint8_t* b, int v) { b[0] = (uint8_t) (v >> 8); b[1] = (uint8_t) v; }
static int bits8(int v) { int n = 0; for (; v; v &= v - 1) n++; return n; }

// --- text (GbText): 11 bytes ended by 0x50, which the naming screen pads with too ---

// The characters [language]'s Game Boy carts write at [code]; NULL = none.
static const char* gb_char(int gen, char language, int code) {
    static char one[2];
    if ((code >= 0x80 && code < 0x9A) || (code >= 0xA0 && code < 0xBA) || code >= 0xF6) {
        one[0] = (char) (code >= 0xF6 ? '0' + code - 0xF6 : code >= 0xA0 ? 'a' + code - 0xA0 : 'A' + code - 0x80);
        return one;
    }
    static const char* const DF[] = { "à", "è", "é", "ù", "ß", "ç", "Ä", "Ö", "Ü", "ä", "ö", "ü", "ë", "ï", "â", "ô", "û", "ê", "î" };
    static const char* const IS[] = { "à", "è", "é", "ù", "À", "Á", "Ä", "Ö", "Ü", "ä", "ö", "ü", "È", "É", "Ì", "Í", "Ñ", "Ò", "Ó", "Ù",
                                      "Ú", "á", "ì", "í", "ñ", "ò", "ó", "ú", "º", "&" };
    static const char* const DF_MARKS[] = { "c'", "d'", "j'", "l'", "m'", "n'", "p'", "s'", "'s", "t'", "u'", "y'" };
    static const char* const MARKS[] = { "'d", "'l", "'m", "'r", "'s", "'t", "'v" };
    bool df = language == 'F' || (language == 'D' && gen == 1), is = language == 'I' || language == 'S';
    if (df && code >= 0xBA && code < 0xBA + 19) return DF[code - 0xBA];
    if (df && code >= 0xD4 && code < 0xD4 + 12) return DF_MARKS[code - 0xD4];
    if (is && code >= 0xBA && code < 0xBA + 30) return IS[code - 0xBA];
    if (is && code >= 0xD8 && code < 0xD8 + 7) return MARKS[code - 0xD8];
    if (df && code == 0xE4) return "+";
    if (is && code == 0xE4) return "¿";
    if (is && code == 0xE5) return "¡";
    if (!df && !is && gen == 1) switch (code) {
        case 0xBA: return "é";
        case 0xBB: return "'d";
        case 0xBC: return "'l";
        case 0xBD: return "'s";
        case 0xBE: return "'t";
        case 0xBF: return "'v";
        case 0xE4: return "'r";
        case 0xE5: return "'m";
        }
    if (!df && !is && gen == 2) {
        static const char* const DE[] = { "Ä", "Ö", "Ü", "ä", "ö", "ü" };
        if (code >= 0xC0 && code < 0xC6) return DE[code - 0xC0];
        if (code >= 0xD0 && code < 0xD7) return MARKS[code - 0xD0];
    }
    switch (code) {
    case 0x7F: return " ";
    case 0x9A: return "(";
    case 0x9B: return ")";
    case 0x9C: return ":";
    case 0x9D: return ";";
    case 0x9E: return "[";
    case 0x9F: return "]";
    case 0xE0: return "'";
    case 0xE1: return "PK";
    case 0xE2: return "MN";
    case 0xE3: return "-";
    case 0xE6: return "?";
    case 0xE7: return "!";
    case 0xE8: return ".";
    case 0xE9: return gen == 2 ? "&" : NULL;
    case 0xEA: return gen == 2 ? "é" : NULL;
    case 0xEF: return "♂";
    case 0xF0: return "¥";
    case 0xF1: return "×";
    case 0xF2: return gen == 1 ? "." : NULL;
    case 0xF3: return "/";
    case 0xF4: return ",";
    case 0xF5: return "♀";
    }
    return NULL;
}

static void decode(const struct pd_gbs_cart* c, const uint8_t* src, int max, char* out, size_t len) {
    size_t n = 0;
    for (int i = 0; i < max && src[i] != END && src[i]; i++) {
        const char* t = gb_char(c->gen, c->language, src[i]);
        if (!t) t = "?";
        size_t l = strlen(t);
        if (n + l >= len) break;
        memcpy(out + n, t, l);
        n += l;
    }
    if (len) out[n] = 0;
}

static int utf8_len(const char* p) {
    unsigned char ch = (unsigned char) *p;
    int n = ch < 0x80 ? 1 : ch < 0xE0 ? 2 : ch < 0xF0 ? 3 : 4;
    for (int i = 1; i < n; i++) if (!p[i]) return i;
    return n;
}

// What each naming screen offers past the letters and the space; [box] = Gen 2's for a box.
static bool typed(const struct pd_gbs_cart* c, const char* ch, int len, bool box) {
    if (len == 1 && ((*ch >= 'A' && *ch <= 'Z') || (*ch >= 'a' && *ch <= 'z') || *ch == ' ')) return true;
    if (len == 1 && *ch >= '0' && *ch <= '9') return box;
    const char* more = c->language == 'D' ? "ÄÖÜäöü" : c->language == 'F' ? "àèéùçâêîôûëïü" : c->language == 'I' ? "àèéìòù" : c->language == 'S' ? "ÁÉÍÑÓÚáéíñóúü" : "";
    const char* own = c->gen == 1 ? "×():;[]-?!♂♀/.," : box ? "×():;[]-?!♂♀/.,&é" : "×():;[]-?!/.,";
    for (int k = 0; k < 2; k++)
        for (const char* p = k ? more : own; *p; p += utf8_len(p))
            if (utf8_len(p) == len && !memcmp(p, ch, (size_t) len)) return true;
    return false;
}

// [utf8] in the cart's characters, [size] bytes padded with ends; false = too long, or a character it doesn't have (or, with
// [asTyped], that its naming screen doesn't offer).
static bool encode(const struct pd_gbs_cart* c, const char* utf8, uint8_t* out, int size, bool asTyped, bool box) {
    memset(out, END, (size_t) size);
    int n = 0;
    for (const char* p = utf8; *p; n++) {
        int len = utf8_len(p), code = 0x7F;
        if (n >= size - 1 || (asTyped && !typed(c, p, len, box))) return false;
        for (; code < 0x100; code++) {
            const char* t = gb_char(c->gen, c->language, code);
            if (t && (int) strlen(t) == len && !memcmp(t, p, (size_t) len)) break;
        }
        if (code == 0x100) return false;
        out[n] = (uint8_t) code;
        p += len;
    }
    return true;
}

// --- the cart's tables ---

static long find(const uint8_t* rom, size_t size, const int* want, int n) {
    for (size_t o = 0; o + (size_t) n <= size; o++) {
        if (rom[o] != want[0]) continue;
        int i = 1;
        while (i < n && (want[i] < 0 || rom[o + (size_t) i] == want[i])) i++;
        if (i == n) return (long) o;
    }
    return -1;
}
#define FIND(...) find(rom, size, (const int[]){ __VA_ARGS__ }, (int) (sizeof((const int[]){ __VA_ARGS__ }) / sizeof(int)))

static int dex_of(int internal) { return internal > 0 && internal < pd_gb_internal_count(&pd_gb_yellow) ? pd_gb_yellow.internalToDex[internal] : 0; }
static int internal_of(int dex) {
    for (int i = 1, n = pd_gb_internal_count(&pd_gb_yellow); i < n; i++) if (pd_gb_yellow.internalToDex[i] == dex) return i;
    return 0;
}

static long bank_target(const uint8_t* rom, long table, int bank, int i) {
    int p = le16(rom + table + (i - 1) * 2);
    return p >= 0x4000 && p < 0x8000 ? (long) bank * 0x4000 + p - 0x4000 : -1;
}

// Gold, Silver and Crystal's EggMovePointers (EggMoves.gameBoyColor): in bank 8 a word per species, the lists right behind it,
// each ending 0xFF; IVYSAUR and VENUSAUR share the empty one.
static void read_egg_moves(struct pd_gbs_cart* c, const uint8_t* rom, size_t size) {
    const size_t bank = 8 * 0x4000;
    if (c->gen != 2 || size < bank + 0x4000) return;
    const uint8_t* b = rom + bank;
    for (int o = 0; o < 0x4000 - c->species * 2; o++) {
        if (le16(b + o) != 0x4000 + o + c->species * 2 || le16(b + o + 2) != le16(b + o + 4) || le16(b + o + 2) == le16(b + o)) continue;
        int n = 0;
        bool ok = true;
        for (int s = 1; s <= c->species && ok; s++) {
            int p = le16(b + o + (s - 1) * 2), at = p - 0x4000, k = 0;
            c->eggStart[s] = (uint16_t) n;
            ok = p >= 0x4000 && p < 0x8000;
            for (; ok && b[at] != 0xFF; at++, k++) {
                if (!b[at] || k > 40 || at + 1 >= 0x4000 || n >= PD_GBS_EGG_MAX) ok = false;
                else c->eggs[n++] = b[at];
            }
        }
        c->eggStart[c->species + 1] = (uint16_t) n;
        if (!ok || c->eggStart[2] == c->eggStart[1] || c->eggStart[3] != c->eggStart[2]) continue;
        c->eggMoves = true;
        return;
    }
}

bool pd_gbs_cart_read(struct pd_gbs_cart* c, const char* sha1, const uint8_t* rom, size_t size) {
    const struct cart_id* id = cart_of(sha1);
    if (!id || !rom || size < 0x100000) return false;
    memset(c, 0, sizeof *c);
    c->l = id->l;
    c->gen = id->l->gen;
    c->language = id->language;
    memcpy(c->code, id->code, sizeof c->code);
    c->yellow = id->yellow;
    if (!pd_game_gb_named(&c->names, sha1)) return false;
    const bool gen1 = c->gen == 1;
    const int count = gen1 ? 151 : 251;
    c->species = count;
    c->moves = gen1 ? 165 : 251;

    // BaseStats / BaseData: a record a species, its Dex number first. Red and Blue keep the last of the 151 apart.
    const int record = gen1 ? 28 : 32;
    long baseAt = gen1 ? FIND(1, 45, 49, 49, 45, 65, 0x16, 0x03) : FIND(1, 45, 49, 49, 45, 65, 65, 0x16, 0x03);
    if (baseAt < 0) return false;
    static long at[PD_GBS_SPECIES + 1];
    for (int s = 1; s <= count; s++) at[s] = baseAt + (s - 1) * record;
    if (gen1 && ((size_t) at[151] + record > size || rom[at[151]] != 151)) at[151] = FIND(151, 100, 100, 100, 100, 100, 0x18, 0x18);
    for (int s = 1; s <= count; s++) if (at[s] < 0 || (size_t) at[s] + (size_t) record > size || rom[at[s]] != s) return false;

    // Moves: a record a move, its own number first.
    const int moveSize = gen1 ? 6 : 7;
    long movesAt = gen1 ? FIND(1, 0, 40, 0, 0xFF, 35, 2) : FIND(1, 0, 40, 0, 0xFF, 35, -1, 2);
    if (movesAt < 0 || (size_t) movesAt + (size_t) (c->moves * moveSize) > size) return false;
    for (int m = 1; m <= c->moves; m++) {
        const uint8_t* r = rom + movesAt + (m - 1) * moveSize;
        if (r[0] != m) return false;
        c->pp[m] = r[5];
    }

    // The machines' moves.
    long tmAt = gen1 ? FIND(0x05, 0x0D, 0x0E, 0x12, 0x19, 0x5C, 0x20, 0x22) : FIND(0xDF, 0x1D, 0xAE, 0xCD, 0x2E, 0x5C, 0xC0, 0xF9);
    if (tmAt < 0 || (size_t) tmAt + 64 > size) return false;
    c->machines = 0;
    while (c->machines < (gen1 ? 55 : 64) && (gen1 || rom[tmAt + c->machines])) {
        c->machineMoves[c->machines] = rom[tmAt + c->machines];
        c->machines++;
    }

    // Evolutions and level-up moves: a table of pointers whose first points right behind it.
    const int numbers = gen1 ? 190 : 251, bank = gen1 ? 0x0E : 0x10;
    const int first = gen1 ? internal_of(1) : 1, second = gen1 ? internal_of(2) : 2;
    const long bankAt = (long) bank * 0x4000, end = bankAt + 0x4000;
    long evosAt = -1;
    for (long o = bankAt; o < end - numbers * 2 && evosAt < 0; o++) {
        if (le16(rom + o) != 0x4000 + (int) (o & 0x3FFF) + numbers * 2) continue;
        long t = bank_target(rom, o, bank, first);
        if (t >= 0 && t + 3 < end && rom[t] == 1 && rom[t + 1] == 16 && rom[t + 2] == second && rom[t + 3] == 0) evosAt = o;
    }
    if (evosAt < 0) return false;
    int learned = 0;
    for (int s = 1; s <= count; s++) {
        c->learnStart[s] = (uint16_t) learned;
        long o = bank_target(rom, evosAt, bank, gen1 ? internal_of(s) : s);
        if (o < 0) return false;
        while (o < end && rom[o]) {
            // Gen 1's by item has a level too, Gen 2's by stats which one is higher.
            int n = rom[o] == (gen1 ? 2 : 5) ? 4 : 3;
            if (o + n > end || c->evoCount >= (int) (sizeof c->evos / sizeof *c->evos)) return false;
            c->evos[c->evoCount].species = (uint8_t) s;
            c->evos[c->evoCount].method = rom[o];
            c->evos[c->evoCount].item = rom[o + 1];
            c->evos[c->evoCount].into = (uint8_t) (gen1 ? dex_of(rom[o + n - 1]) : rom[o + n - 1]);
            c->evoCount++;
            o += n;
        }
        o++;
        // The moves a Gen 1 Pokémon starts with are in its base stats.
        for (int k = 0; gen1 && k < 4; k++) {
            int m = rom[at[s] + 15 + k];
            if (!m) continue;
            if (learned >= PD_GBS_LEARN_MAX) return false;
            c->learn[learned].level = 1;
            c->learn[learned++].move = (uint8_t) m;
        }
        for (int k = 0; o + 1 < end && rom[o] && k < 64; k++, o += 2) {
            if (learned >= PD_GBS_LEARN_MAX) return false;
            c->learn[learned].level = rom[o];
            c->learn[learned++].move = rom[o + 1];
        }
        const uint8_t* r = rom + at[s];
        for (int i = 0; i < 6; i++) c->base[s][i] = gen1 ? r[1 + (i < 5 ? i : 4)] : r[1 + i];
        c->growth[s] = r[gen1 ? 19 : 22];
        c->genders[s] = gen1 ? 255 : r[13];
        memcpy(c->types[s], r + (gen1 ? 6 : 7), 2);
        memcpy(c->machineBits[s], r + (gen1 ? 20 : 24), gen1 ? 7 : 8);
    }
    c->learnStart[count + 1] = (uint16_t) learned;

    // Gen 2's ItemAttributes: price, effect, its number, what can be done with it, the pocket.
    if (!gen1) {
        long itemsAt = FIND(0, 0, 0, 0, -1, 3, -1, 0xB0, 0x04, 0, 0, -1, 3, -1);
        if (itemsAt < 0 || (size_t) itemsAt + 255 * 7 > size) return false;
        for (int i = 1; i <= 255; i++) c->pockets[i] = rom[itemsAt + (i - 1) * 7 + 5];
    }
    read_egg_moves(c, rom, size);
    return true;
}

const char* pd_gbs_species_name(const struct pd_gbs_cart* c, int species, char* buf, size_t len) {
    return pd_species_name(&c->names, species, buf, len);
}
bool pd_gbs_is_mail(const struct pd_gbs_cart* c, int item) { return c->gen == 2 && (item == 0x9E || (item >= 0xB5 && item <= 0xBD)); }
int pd_gbs_base_pp(const struct pd_gbs_cart* c, int move) { return move > 0 && move <= c->moves ? c->pp[move] : 0; }
bool pd_gbs_both_genders(const struct pd_gbs_cart* c, int species) {
    int r = species > 0 && species <= c->species ? c->genders[species] : 255;
    return r != 0 && r != 254 && r != 255;
}
static int pp_with_ups(const struct pd_gbs_cart* c, int move, int ups) {
    int b = pd_gbs_base_pp(c, move), more = b / 5;
    return b + (more > 7 ? 7 : more) * ups;
}

static uint32_t exp_for(const struct pd_gbs_cart* c, int species, int level) {
    int g = c->growth[species];
    return pd_experience_tables[g < 6 ? g : 0][level];
}
static int level_for(const struct pd_gbs_cart* c, int species, uint32_t exp) {
    int lv = 1;
    while (lv < 100 && exp_for(c, species, lv + 1) <= exp) lv++;
    return lv;
}

// CalcStats.
static void calc_stats(const struct pd_gbs_cart* c, int species, int level, const int dv[6], const int exp[6], int out[6]) {
    for (int i = 0; i < 6; i++) {
        int root = (int) ceil(sqrt((double) exp[i]));
        if (root > 255) root = 255;
        int core = ((c->base[species][i] + dv[i]) * 2 + root / 4) * level / 100;
        out[i] = i ? core + 5 : core + level + 10;
        if (out[i] > 999) out[i] = 999;
    }
}

int pd_gbs_learnable(const struct pd_gbs_cart* c, int species, int level, uint8_t out[32]) {
    memset(out, 0, 32);
    if (species < 1 || species > c->species) return 0;
    for (int s = species, guard = 0; s && guard < 4; guard++) {
        for (int i = c->learnStart[s]; i < c->learnStart[s + 1]; i++)
            if (c->learn[i].level <= level) out[c->learn[i].move / 8] |= (uint8_t) (1 << (c->learn[i].move % 8));
        int from = 0;
        for (int e = 0; e < c->evoCount && !from; e++) if (c->evos[e].into == s) from = c->evos[e].species;
        s = from;
    }
    for (int i = 0; i < c->machines; i++)
        if (c->machineBits[species][i / 8] >> (i % 8) & 1) out[c->machineMoves[i] / 8] |= (uint8_t) (1 << (c->machineMoves[i] % 8));
    int n = 0;
    out[0] &= (uint8_t) ~1;
    for (int i = 0; i < 32; i++) n += bits8(out[i]);
    return n;
}

bool pd_gbs_egg_moves(const struct pd_gbs_cart* c, int species, uint8_t out[32]) {
    memset(out, 0, 32);
    if (!c->eggMoves || species < 1 || species > c->species) return false;
    for (int s = species, guard = 0; s && guard < 4; guard++) {
        for (int i = c->eggStart[s]; i < c->eggStart[s + 1]; i++) out[c->eggs[i] / 8] |= (uint8_t) (1 << (c->eggs[i] % 8));
        int from = 0;
        for (int e = 0; e < c->evoCount && !from; e++) if (c->evos[e].into == s) from = c->evos[e].species;
        s = from;
    }
    return true;
}

// What [species] becomes traded holding [item], or 0; [used] whether the item goes.
static int evolution_of(const struct pd_gbs_cart* c, int species, int item, bool timeCapsule, bool* used) {
    *used = false;
    if (c->gen == 2 && item == EVERSTONE) return 0;
    for (int e = 0; e < c->evoCount; e++) {
        if (c->evos[e].species != species || c->evos[e].method != 3) continue;
        if (c->gen == 1 || c->evos[e].item == 0xFF) return c->evos[e].into;
        if (!timeCapsule && c->evos[e].item == item) {
            *used = true;
            return c->evos[e].into;
        }
    }
    return 0;
}

// --- a Pokémon ---

struct offs { int moves, ot, exp, statExp, dvs, pp, hp, level, stats, status; };
static const struct offs O1 = { 8, 12, 14, 17, 27, 29, 1, 33, 34, 4 }, O2 = { 2, 6, 8, 11, 21, 23, 34, 31, 36, 32 };
static const struct offs* off(const struct pd_gbs_cart* c) { return c->gen == 1 ? &O1 : &O2; }
static int party_size(const struct pd_gbs_cart* c) { return c->gen == 1 ? 44 : 48; }
static int box_size(const struct pd_gbs_cart* c) { return c->gen == 1 ? 33 : 32; }

static bool shiny_dvs(int dv0, int dv1) { return (dv0 & 0x2F) == 0x2A && dv1 == 0xAA; }
static int gender_of(int ratio, int dv0, int dv1) {
    if (ratio == 255) return 2;
    if (ratio == 0) return 0;
    if (ratio == 254) return 1;
    return ((dv0 & 0xF0) | dv1 >> 4) <= ratio ? 1 : 0;
}
static int unown_letter(int dv0, int dv1) {
    return ((dv0 & 0x60) << 1 | (dv0 & 0x06) << 3 | (dv1 & 0x60) >> 3 | (dv1 & 0x06) >> 1) / 10 + 1;
}
static void dvs_of(int dv0, int dv1, int out[6]) {
    int a = dv0 >> 4, d = dv0 & 15, s = dv1 >> 4, p = dv1 & 15;
    out[0] = (a & 1) << 3 | (d & 1) << 2 | (s & 1) << 1 | (p & 1);
    out[1] = a, out[2] = d, out[3] = s, out[4] = out[5] = p;
}

bool pd_gbm_egg(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return c->gen == 2 && m->listed == EGG; }
int pd_gbm_species(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return c->gen == 1 ? dex_of(m->rec[0]) : m->rec[0]; }
bool pd_gbm_bad(const struct pd_gbs_cart* c, const struct pd_gbm* m) {
    int sp = pd_gbm_species(c, m), lv = m->rec[off(c)->level];
    return sp < 1 || sp > c->species || (!pd_gbm_egg(c, m) && m->listed != m->rec[0]) || lv < 1 || lv > 100;
}
static uint32_t exp_of(const struct pd_gbs_cart* c, const struct pd_gbm* m) {
    const uint8_t* p = m->rec + off(c)->exp;
    return (uint32_t) p[0] << 16 | (uint32_t) p[1] << 8 | p[2];
}
uint32_t pd_gbm_exp(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return exp_of(c, m); }
uint32_t pd_gbs_exp_for(const struct pd_gbs_cart* c, int species, int level) { return exp_for(c, species, level); }
int pd_gbm_level(const struct pd_gbs_cart* c, const struct pd_gbm* m) {
    int sp = pd_gbm_species(c, m);
    return sp < 1 || sp > c->species ? m->rec[off(c)->level] : level_for(c, sp, exp_of(c, m));
}
int pd_gbm_item(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return c->gen == 1 ? 0 : m->rec[1]; }
int pd_gbm_friendship(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return c->gen == 1 ? 0 : m->rec[27]; }
int pd_gbm_move(const struct pd_gbs_cart* c, const struct pd_gbm* m, int i) { return m->rec[off(c)->moves + i]; }
int pd_gbm_pp(const struct pd_gbs_cart* c, const struct pd_gbm* m, int i, int* most) {
    int b = m->rec[off(c)->pp + i];
    if (most) *most = pp_with_ups(c, pd_gbm_move(c, m, i), b >> 6);
    return b & 0x3F;
}
int pd_gbm_hp(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return be16(m->rec + off(c)->hp); }
int pd_gbm_ot_id(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return be16(m->rec + off(c)->ot); }
void pd_gbm_dvs(const struct pd_gbs_cart* c, const struct pd_gbm* m, int out[6]) { dvs_of(m->rec[off(c)->dvs], m->rec[off(c)->dvs + 1], out); }
void pd_gbm_stat_exp(const struct pd_gbs_cart* c, const struct pd_gbm* m, int out[6]) {
    for (int i = 0; i < 6; i++) out[i] = be16(m->rec + off(c)->statExp + 2 * (i < 5 ? i : 4));
}
void pd_gbm_stats(const struct pd_gbs_cart* c, const struct pd_gbm* m, int out[6]) {
    for (int i = 0; i < 6; i++) out[i] = be16(m->rec + off(c)->stats + 2 * (c->gen == 1 && i > 4 ? 4 : i));
}
bool pd_gbm_shiny(const struct pd_gbs_cart* c, const struct pd_gbm* m) {
    return c->gen == 2 && shiny_dvs(m->rec[off(c)->dvs], m->rec[off(c)->dvs + 1]);
}
int pd_gbm_gender(const struct pd_gbs_cart* c, const struct pd_gbm* m) {
    int sp = pd_gbm_species(c, m);
    return sp < 1 || sp > c->species ? 2 : gender_of(c->genders[sp], m->rec[off(c)->dvs], m->rec[off(c)->dvs + 1]);
}
void pd_gbm_nickname(const struct pd_gbs_cart* c, const struct pd_gbm* m, char* out, size_t len) { decode(c, m->nick, PD_GBS_NAME, out, len); }
void pd_gbm_ot(const struct pd_gbs_cart* c, const struct pd_gbm* m, char* out, size_t len) { decode(c, m->ot, PD_GBS_NAME, out, len); }
static int letter_of(const struct pd_gbs_cart* c, const struct pd_gbm* m) { return unown_letter(m->rec[off(c)->dvs], m->rec[off(c)->dvs + 1]); }
static uint32_t key_of(const struct pd_gbs_cart* c, const struct pd_gbm* m) {
    // Its species byte, trainer ID and DVs (gbMonKey's parts, folded).
    return ((uint32_t) m->rec[0] * 0x9E3779B1u) ^ ((uint32_t) pd_gbm_ot_id(c, m) << 16) ^ (uint32_t) be16(m->rec + off(c)->dvs);
}

// The level its experience gives, the stats and the HP that go with it; [heal] fills the HP and clears the status.
static void recompute(const struct pd_gbs_cart* c, struct pd_gbm* m, bool heal) {
    const struct offs* o = off(c);
    int sp = pd_gbm_species(c, m), dv[6], ex[6], now[6];
    if (sp < 1 || sp > c->species) return;
    int lv = pd_gbm_level(c, m), wasMax = be16(m->rec + o->stats), was = pd_gbm_hp(c, m);
    pd_gbm_dvs(c, m, dv);
    pd_gbm_stat_exp(c, m, ex);
    calc_stats(c, sp, lv, dv, ex, now);
    m->rec[o->level] = (uint8_t) lv;
    if (c->gen == 1) {
        m->rec[3] = (uint8_t) lv;
        memcpy(m->rec + 5, c->types[sp], 2);
    }
    for (int i = 0; i < (c->gen == 1 ? 5 : 6); i++) put16(m->rec + o->stats + 2 * i, now[i]);
    int hp;
    if (pd_gbm_egg(c, m)) hp = 0;
    else if (heal) hp = now[0];
    else if (!was) hp = 0;
    else {
        hp = wasMax ? was + now[0] - wasMax : was;
        if (hp < 1) hp = 1;
        if (hp > now[0]) hp = now[0];
    }
    put16(m->rec + o->hp, hp);
    if (heal) m->rec[o->status] = 0;
}

// --- the file ---

static int box_at(const struct pd_gbs_layout* l, int box) { return BOXES_AT + box / l->boxesPerBank * BANK + box % l->boxesPerBank * l->boxSize; }
static int current_box(const uint8_t* d, const struct pd_gbs_layout* l) {
    int b = d[l->curBoxNumber] & 0x7F;
    return b < l->boxCount ? b : 0;
}
static bool boxes_ready(const uint8_t* d) { return d[GEN1.curBoxNumber] & 0x80; }
static int box_off(const uint8_t* d, const struct pd_gbs_layout* l, int box) {
    return l->gen == 1 && box == current_box(d, l) ? l->curBox : box_at(l, box);
}
// A box nothing was ever written to: erased battery RAM.
static bool unset(const uint8_t* d, const struct pd_gbs_layout* l, int box) {
    int o = box_off(d, l, box);
    return d[o] == 0xFF && d[o + 1] == 0xFF;
}
static bool ready(const uint8_t* d, const struct pd_gbs_layout* l, int box) { return l->gen == 2 || box == current_box(d, l) || boxes_ready(d); }

static int inverted_sum(const uint8_t* d, int from, int until) {
    int s = 0;
    for (int i = from; i < until; i++) s += d[i];
    return ~s & 0xFF;
}
static int sum16(const uint8_t* d, const struct pd_gbs_layout* l) {
    int s = 0;
    for (int i = l->from; i <= l->last; i++) s += d[i];
    return s & 0xFFFF;
}
static bool bad_list(const uint8_t* d, int at, int slots) { return d[at] > slots || d[at + 1 + d[at]] != 0xFF; }

// The 32 KB the game would load from [bytes] into [d].
static const char* load(const struct pd_gbs_layout* l, const uint8_t* bytes, size_t len, uint8_t* d) {
    if (len < PD_GBS_SIZE) return "It's too small for a Game Boy save.";
    memcpy(d, bytes, PD_GBS_SIZE);
    if (l->gen == 1) {
        bool same = true;
        for (int i = l->from; i <= l->last && same; i++) same = d[i] == d[l->from];
        if (same || inverted_sum(d, l->from, l->last + 1) != d[l->checksum]) return "Its checksum is wrong: the game wouldn't load it.";
    } else if (d[l->check[0][0]] != 99 || d[l->check[0][1]] != 127 || sum16(d, l) != le16(d + l->checksum)) {
        for (int i = 0; i < l->backups; i++) memcpy(d + l->backup[i].main, bytes + l->backup[i].copy, (size_t) l->backup[i].len);
        if (d[l->check[1][0]] != 99 || d[l->check[1][1]] != 127 || sum16(d, l) != le16(d + l->backupChecksum))
            return "Its checksum is wrong: the game wouldn't load it.";
    }
    if (bad_list(d, l->party, PD_GBS_PARTY)) return "Its party can't be read.";
    for (int b = 0; b < l->boxCount; b++) {
        if (l->gen == 1 && b != current_box(d, l) && !boxes_ready(d)) continue;
        if (!unset(d, l, b) && bad_list(d, box_off(d, l, b), PD_GBS_BOX_SLOTS)) return "One of its boxes can't be read.";
    }
    return NULL;
}

static void note_floor(struct pd_gbs* s, uint32_t key, int level) {
    for (int i = 0; i < s->floorCount; i++)
        if (s->floors[i].key == key) return;
    if (s->floorCount >= PD_GBS_FLOORS) return;
    s->floors[s->floorCount].key = key;
    s->floors[s->floorCount++].level = (uint8_t) level;
}

const char* pd_gbs_parse(struct pd_gbs* s, const struct pd_gbs_cart* cart, const uint8_t* bytes, size_t len) {
    memset(s, 0, sizeof *s);
    s->cart = cart;
    const char* why = load(cart->l, bytes, len, s->d);
    if (why) return why;
    memcpy(s->read, s->d, sizeof s->read);
    struct pd_gbm m;
    for (int i = 0; i < pd_gbs_party_count(s); i++)
        if (pd_gbs_mon(s, PD_AT_PARTY(i), &m)) note_floor(s, key_of(cart, &m), pd_gbm_level(cart, &m));
    for (int b = 0; b < cart->l->boxCount; b++)
        for (int i = 0; i < pd_gbs_box_count(s, b); i++)
            if (pd_gbs_mon(s, PD_AT_BOX(b, i), &m)) note_floor(s, key_of(cart, &m), pd_gbm_level(cart, &m));
    return NULL;
}

const char* pd_gbs_build(const struct pd_gbs* s, uint8_t* file, size_t len) {
    const struct pd_gbs_layout* l = s->cart->l;
    if (len < PD_GBS_SIZE) return "It's too small for a Game Boy save.";
    uint8_t* d = malloc(2 * PD_GBS_SIZE);
    if (!d) return "Out of memory.";
    memcpy(d, s->d, PD_GBS_SIZE);
    if (l->gen == 1) {
        d[l->checksum] = (uint8_t) inverted_sum(d, l->from, l->last + 1);
        for (int bank = 0; boxes_ready(d) && bank < l->boxCount / l->boxesPerBank; bank++) {
            int base = BOXES_AT + bank * BANK, sums = base + l->boxesPerBank * l->boxSize;
            d[sums] = (uint8_t) inverted_sum(d, base, sums);
            for (int i = 0; i < l->boxesPerBank; i++)
                d[sums + 1 + i] = (uint8_t) inverted_sum(d, base + i * l->boxSize, base + (i + 1) * l->boxSize);
        }
    } else {
        for (int k = 0; k < 2; k++) d[l->check[k][0]] = 99, d[l->check[k][1]] = 127;
        for (int i = 0; i < l->backups; i++) memcpy(d + l->backup[i].copy, d + l->backup[i].main, (size_t) l->backup[i].len);
        int sum = sum16(d, l);
        d[l->checksum] = d[l->backupChecksum] = (uint8_t) sum;
        d[l->checksum + 1] = d[l->backupChecksum + 1] = (uint8_t) (sum >> 8);
    }
    const char* why = load(l, d, PD_GBS_SIZE, d + PD_GBS_SIZE);
    if (!why && memcmp(d, d + PD_GBS_SIZE, PD_GBS_SIZE)) why = "The rebuilt save doesn't read back.";
    if (!why) memcpy(file, d, PD_GBS_SIZE);
    free(d);
    return why;
}

bool pd_gbs_changed(const struct pd_gbs* s) { return memcmp(s->d, s->read, sizeof s->d) != 0; }
void pd_gbs_revert(struct pd_gbs* s) { memcpy(s->d, s->read, sizeof s->d); }

// --- reading ---

int pd_gbs_boxes(const struct pd_gbs* s) { return s->cart->l->boxCount; }
int pd_gbs_party_count(const struct pd_gbs* s) { return s->d[s->cart->l->party]; }
int pd_gbs_box_count(const struct pd_gbs* s, int box) {
    const struct pd_gbs_layout* l = s->cart->l;
    return box < 0 || box >= l->boxCount || !ready(s->d, l, box) || unset(s->d, l, box) ? 0 : s->d[box_off(s->d, l, box)];
}
int pd_gbs_current_box(const struct pd_gbs* s) { return current_box(s->d, s->cart->l); }
bool pd_gbs_box_names(const struct pd_gbs* s) { return s->cart->l->boxNames != 0; }
void pd_gbs_box_name(const struct pd_gbs* s, int box, char* out, size_t len) {
    if (len) out[0] = 0;
    if (s->cart->l->boxNames) decode(s->cart, s->d + s->cart->l->boxNames + box * PD_GBS_BOX_NAME, PD_GBS_BOX_NAME, out, len);
    if (len && !out[0]) snprintf(out, len, pd_tr("BOX %d"), box + 1);
}
void pd_gbs_trainer(const struct pd_gbs* s, char* out, size_t len) { decode(s->cart, s->d + s->cart->l->playerName, PD_GBS_NAME, out, len); }
int pd_gbs_trainer_id(const struct pd_gbs* s) { return be16(s->d + s->cart->l->playerId); }
int pd_gbs_play_hours(const struct pd_gbs* s) { const uint8_t* p = s->d + s->cart->l->playHours; return s->cart->gen == 1 ? p[0] : be16(p); }
int pd_gbs_play_minutes(const struct pd_gbs* s) { return s->d[s->cart->l->playMinutes]; }
int pd_gbs_badges(const struct pd_gbs* s) {
    int n = 0;
    for (int i = 0; i < s->cart->l->badgeBytes; i++) n += bits8(s->d[s->cart->l->badges + i]);
    return n;
}

static void list_mon(const struct pd_gbs* s, int o, int slots, int size, int i, struct pd_gbm* m) {
    int structs = o + 2 + slots, names = structs + slots * size;
    memset(m, 0, sizeof *m);
    m->listed = s->d[o + 1 + i];
    memcpy(m->rec, s->d + structs + i * size, (size_t) size);
    memcpy(m->ot, s->d + names + i * PD_GBS_NAME, PD_GBS_NAME);
    memcpy(m->nick, s->d + names + (slots + i) * PD_GBS_NAME, PD_GBS_NAME);
}

bool pd_gbs_mon(const struct pd_gbs* s, int at, struct pd_gbm* m) {
    const struct pd_gbs_cart* c = s->cart;
    if (at <= PD_AT_NONE) return false;
    if (PD_AT_IS_PARTY(at)) {
        int i = PD_AT_PARTY_INDEX(at);
        if (i >= pd_gbs_party_count(s)) return false;
        list_mon(s, c->l->party, PD_GBS_PARTY, party_size(c), i, m);
        if (pd_gbs_is_mail(c, pd_gbm_item(c, m))) {
            memcpy(m->mail, s->d + MAIL_BACKUP + i * PD_GBS_MAIL, PD_GBS_MAIL);
            m->hasMail = true;
        }
        return m->listed != 0;
    }
    int box = at / PD_SAVE_BOX_SLOTS, slot = at % PD_SAVE_BOX_SLOTS;
    if (slot >= pd_gbs_box_count(s, box)) return false;
    list_mon(s, box_off(s->d, c->l, box), PD_GBS_BOX_SLOTS, box_size(c), slot, m);
    // A box keeps no stats: they come back with the level as the PC gives it out (Gen 1 keeps the HP, Gen 2 heals).
    if (c->gen == 1) m->rec[33] = m->rec[3];
    if (!pd_gbm_bad(c, m)) recompute(c, m, c->gen == 2 && !pd_gbm_egg(c, m));
    return m->listed != 0;
}

bool pd_gbs_is_own(const struct pd_gbs* s, const struct pd_gbm* m) {
    char a[48], b[48];
    pd_gbm_ot(s->cart, m, a, sizeof a);
    pd_gbs_trainer(s, b, sizeof b);
    return pd_gbm_ot_id(s->cart, m) == pd_gbs_trainer_id(s) && !strcmp(a, b);
}
// Yellow's own Pikachu: the player's first, which follows them.
static bool walking(const struct pd_gbs* s, const struct pd_gbm* m) {
    return s->cart->yellow && pd_gbm_species(s->cart, m) == PIKACHU && pd_gbs_is_own(s, m);
}

// --- the lists ---

struct list { int n; struct pd_gbm m[PD_GBS_BOX_SLOTS + 1]; };

static void party_list(const struct pd_gbs* s, struct list* out) {
    out->n = pd_gbs_party_count(s);
    for (int i = 0; i < out->n; i++) pd_gbs_mon(s, PD_AT_PARTY(i), &out->m[i]);
}
static void box_list(const struct pd_gbs* s, int box, struct list* out) {
    out->n = pd_gbs_box_count(s, box);
    for (int i = 0; i < out->n; i++) pd_gbs_mon(s, PD_AT_BOX(box, i), &out->m[i]);
}
static void list_out(struct list* l, int i) {
    memmove(&l->m[i], &l->m[i + 1], (size_t) (l->n - i - 1) * sizeof l->m[0]);
    l->n--;
}

static void write_list(struct pd_gbs* s, int o, int slots, int size, const struct list* l) {
    int structs = o + 2 + slots, names = structs + slots * size;
    s->d[o] = (uint8_t) l->n;
    for (int i = 0; i < l->n; i++) {
        s->d[o + 1 + i] = l->m[i].listed;
        memcpy(s->d + structs + i * size, l->m[i].rec, (size_t) size);
        memcpy(s->d + names + i * PD_GBS_NAME, l->m[i].ot, PD_GBS_NAME);
        memcpy(s->d + names + (slots + i) * PD_GBS_NAME, l->m[i].nick, PD_GBS_NAME);
    }
    s->d[o + 1 + l->n] = 0xFF;
}
static void write_party(struct pd_gbs* s, const struct list* l) {
    write_list(s, s->cart->l->party, PD_GBS_PARTY, party_size(s->cart), l);
    for (int i = 0; s->cart->gen == 2 && i < l->n; i++) {
        if (!l->m[i].hasMail) continue;
        memcpy(s->d + MAIL_AT + i * PD_GBS_MAIL, l->m[i].mail, PD_GBS_MAIL);
        memcpy(s->d + MAIL_BACKUP + i * PD_GBS_MAIL, l->m[i].mail, PD_GBS_MAIL);
    }
}
static void write_box(struct pd_gbs* s, int box, const struct list* l) {
    const struct pd_gbs_layout* y = s->cart->l;
    if (!ready(s->d, y, box)) { // EmptyAllSRAMBoxes: what Gen 1 does the first time the player changes box
        for (int b = 0; b < y->boxCount; b++) s->d[box_at(y, b)] = 0, s->d[box_at(y, b) + 1] = 0xFF;
        s->d[y->curBoxNumber] |= 0x80;
    }
    write_list(s, box_off(s->d, y, box), PD_GBS_BOX_SLOTS, box_size(s->cart), l);
    // Gen 2 loads the box the PC is on from the banks, and keeps it open in a copy of its own.
    if (s->cart->gen == 2 && box == current_box(s->d, y)) memmove(s->d + y->curBox, s->d + box_at(y, box), (size_t) (y->boxSize - 2));
}

static int alive_except(const struct pd_gbs* s, int except) {
    struct pd_gbm m;
    int n = 0;
    for (int i = 0; i < pd_gbs_party_count(s); i++)
        if (i != except && pd_gbs_mon(s, PD_AT_PARTY(i), &m) && !pd_gbm_egg(s->cart, &m) && !pd_gbm_bad(s->cart, &m) && pd_gbm_hp(s->cart, &m) > 0) n++;
    return n;
}

#define MAIL_STAYS "A Pokémon holding mail can't go in the PC"
#define PIKACHU_STAYS "Your own Pikachu stays with you"
#define LAST_ONE "That's your last Pokémon able to battle"

static const char* into_pc(const struct pd_gbs* s, struct pd_gbm* m) {
    const struct pd_gbs_cart* c = s->cart;
    if (pd_gbs_is_mail(c, pd_gbm_item(c, m))) return MAIL_STAYS;
    if (walking(s, m)) return PIKACHU_STAYS;
    // A box keeps a Gen 1 Pokémon's level in a byte of its own, which a traded one's party record may not have.
    if (c->gen == 1) {
        m->rec[3] = (uint8_t) pd_gbm_level(c, m);
        return NULL;
    }
    if (pd_gbm_egg(c, m)) return NULL;
    for (int i = 0; i < 4; i++) { // RestorePPOfDepositedPokemon
        int mv = pd_gbm_move(c, m, i), ups = m->rec[O2.pp + i] >> 6;
        m->rec[O2.pp + i] = (uint8_t) (mv ? pp_with_ups(c, mv, ups) | ups << 6 : 0);
    }
    recompute(c, m, true);
    return NULL;
}

const char* pd_gbs_move(struct pd_gbs* s, int from, int to) {
    static struct list a, b;
    const struct pd_gbs_cart* c = s->cart;
    struct pd_gbm mon, other;
    if (from == to) return NULL;
    if (!pd_gbs_mon(s, from, &mon)) return "There's no Pokémon there";
    bool has = pd_gbs_mon(s, to, &other);
    if (pd_gbm_bad(c, &mon) || (has && pd_gbm_bad(c, &other))) return "A glitch Pokémon stays where it is.";
    bool fromParty = PD_AT_IS_PARTY(from), toParty = PD_AT_IS_PARTY(to);
    int fi = fromParty ? PD_AT_PARTY_INDEX(from) : from % PD_SAVE_BOX_SLOTS, fb = fromParty ? -1 : from / PD_SAVE_BOX_SLOTS;
    int ti = toParty ? PD_AT_PARTY_INDEX(to) : to % PD_SAVE_BOX_SLOTS, tb = toParty ? -1 : to / PD_SAVE_BOX_SLOTS;
    if (fromParty) party_list(s, &a); else box_list(s, fb, &a);
    if (fb == tb && fromParty == toParty) { // within the party, or one box
        if (has) a.m[fi] = other, a.m[ti] = mon;
        else {
            list_out(&a, fi);
            a.m[a.n++] = mon;
        }
        if (fromParty) write_party(s, &a); else write_box(s, fb, &a);
        return NULL;
    }
    if (toParty) party_list(s, &b); else box_list(s, tb, &b);
    if (!has && b.n >= (toParty ? PD_GBS_PARTY : PD_GBS_BOX_SLOTS)) return toParty ? "Your party is full" : "This box is full";
    const char* why = NULL;
    if (fromParty) {
        if ((!has || pd_gbm_egg(c, &other) || !pd_gbm_hp(c, &other)) && !alive_except(s, fi)) return LAST_ONE;
        why = into_pc(s, &mon);
    } else if (toParty && has) {
        if ((pd_gbm_egg(c, &mon) || !pd_gbm_hp(c, &mon)) && !alive_except(s, ti)) return LAST_ONE;
        why = into_pc(s, &other);
    }
    if (why) return why;
    if (has) a.m[fi] = other, b.m[ti] = mon;
    else {
        list_out(&a, fi);
        b.m[b.n++] = mon;
    }
    if (fromParty) write_party(s, &a); else write_box(s, fb, &a);
    if (toParty) write_party(s, &b); else write_box(s, tb, &b);
    return NULL;
}

static void take_out(struct pd_gbs* s, int at) {
    static struct list l;
    if (PD_AT_IS_PARTY(at)) {
        party_list(s, &l);
        list_out(&l, PD_AT_PARTY_INDEX(at));
        write_party(s, &l);
    } else {
        box_list(s, at / PD_SAVE_BOX_SLOTS, &l);
        list_out(&l, at % PD_SAVE_BOX_SLOTS);
        write_box(s, at / PD_SAVE_BOX_SLOTS, &l);
    }
}

// Puts [m] at [at]: in place of one there, or last.
static const char* put_at(struct pd_gbs* s, int at, const struct pd_gbm* m, bool incoming) {
    static struct list l;
    struct pd_gbm in = *m;
    if (PD_AT_IS_PARTY(at)) {
        int i = PD_AT_PARTY_INDEX(at);
        party_list(s, &l);
        if (i < l.n) l.m[i] = in; else l.m[l.n++] = in;
        write_party(s, &l);
        return NULL;
    }
    const char* why = incoming ? into_pc(s, &in) : NULL;
    if (why) return why;
    int i = at % PD_SAVE_BOX_SLOTS;
    box_list(s, at / PD_SAVE_BOX_SLOTS, &l);
    if (i < l.n) l.m[i] = in; else l.m[l.n++] = in;
    write_box(s, at / PD_SAVE_BOX_SLOTS, &l);
    return NULL;
}

const char* pd_gbs_release(struct pd_gbs* s, int at) {
    struct pd_gbm m;
    if (PD_AT_IS_PARTY(at)) return "Only a Pokémon in a box can be released";
    if (!pd_gbs_mon(s, at, &m)) return "There's no Pokémon there";
    if (pd_gbm_bad(s->cart, &m)) return "A glitch Pokémon stays where it is.";
    if (pd_gbm_egg(s->cart, &m)) return "An egg can't be released";
    if (walking(s, &m)) return PIKACHU_STAYS;
    take_out(s, at);
    return NULL;
}

static const struct pd_gbs_cart* sortCart;
static int sortBy;
static int sort_cmp(const void* x, const void* y) {
    const struct pd_gbm *a = x, *b = y;
    int ba = pd_gbm_bad(sortCart, a), bb = pd_gbm_bad(sortCart, b);
    if (ba != bb) return ba - bb;
    int ea = pd_gbm_egg(sortCart, a), eb = pd_gbm_egg(sortCart, b);
    if (ea != eb) return ea - eb;
    int sa = pd_gbm_species(sortCart, a), sb = pd_gbm_species(sortCart, b), la = pd_gbm_level(sortCart, a), lb = pd_gbm_level(sortCart, b);
    int d;
    if (sortBy == 2) {
        char na[48], nb[48];
        pd_gbm_nickname(sortCart, a, na, sizeof na);
        pd_gbm_nickname(sortCart, b, nb, sizeof nb);
        d = strcmp(na, nb);
    } else d = sortBy == 1 ? (lb != la ? lb - la : sa - sb) : (sa != sb ? sa - sb : lb - la);
    return d ? d : memcmp(a, b, sizeof *a);
}
void pd_gbs_sort_box(struct pd_gbs* s, int box, int by) {
    static struct list l;
    box_list(s, box, &l);
    sortCart = s->cart;
    sortBy = by;
    qsort(l.m, (size_t) l.n, sizeof l.m[0], sort_cmp);
    if (l.n) write_box(s, box, &l);
}

static bool blank(const char* t) {
    for (; *t; t++) if (*t != ' ') return false;
    return true;
}
#define NOT_TYPED "The game can't write that name"

const char* pd_gbs_rename_box(struct pd_gbs* s, int box, const char* utf8) {
    uint8_t name[PD_GBS_BOX_NAME];
    if (!s->cart->l->boxNames) return "This game's boxes have no names";
    if (blank(utf8) || !encode(s->cart, utf8, name, PD_GBS_BOX_NAME, true, true)) return NOT_TYPED;
    memcpy(s->d + s->cart->l->boxNames + box * PD_GBS_BOX_NAME, name, sizeof name);
    return NULL;
}

// --- a Pokémon's page ---

const char* pd_gbs_editable(const struct pd_gbs* s, int at) {
    struct pd_gbm m;
    if (!pd_gbs_mon(s, at, &m)) return "There's no Pokémon there";
    if (pd_gbm_bad(s->cart, &m)) return "A glitch Pokémon isn't edited.";
    if (pd_gbm_egg(s->cart, &m)) return "An egg isn't edited: it hatches first.";
    return NULL;
}
static int floor_of(const struct pd_gbs* s, uint32_t key, int level) {
    for (int i = 0; i < s->floorCount; i++)
        if (s->floors[i].key == key) return s->floors[i].level < level ? s->floors[i].level : level;
    return level;
}
int pd_gbs_level_as_read(const struct pd_gbs* s, int at) {
    struct pd_gbm m;
    return pd_gbs_mon(s, at, &m) ? floor_of(s, key_of(s->cart, &m), pd_gbm_level(s->cart, &m)) : 1;
}
// Writes an edited one back, its level in the file carried along when what tells it apart changed.
static void put_edited(struct pd_gbs* s, int at, const struct pd_gbm* was, const struct pd_gbm* m) {
    uint32_t a = key_of(s->cart, was), b = key_of(s->cart, m);
    if (a != b) note_floor(s, b, floor_of(s, a, pd_gbm_level(s->cart, was)));
    put_at(s, at, m, false);
}
#define EDIT(m) \
    struct pd_gbm m, was; \
    const char* no = pd_gbs_editable(s, at); \
    if (no) return no; \
    pd_gbs_mon(s, at, &m); \
    was = m;
#define NOT_THAT "The game couldn't have that value"

const char* pd_gbs_set_level(struct pd_gbs* s, int at, int level) {
    EDIT(m)
    if (level < pd_gbs_level_as_read(s, at) || level > 100) return NOT_THAT;
    uint32_t e = exp_for(s->cart, pd_gbm_species(s->cart, &m), level);
    uint8_t* p = m.rec + off(s->cart)->exp;
    p[0] = (uint8_t) (e >> 16), p[1] = (uint8_t) (e >> 8), p[2] = (uint8_t) e;
    recompute(s->cart, &m, false);
    put_edited(s, at, &was, &m);
    return NULL;
}
static void set_dv_bytes(struct pd_gbs* s, int at, struct pd_gbm* m, const struct pd_gbm* was, int dv0, int dv1) {
    m->rec[off(s->cart)->dvs] = (uint8_t) dv0;
    m->rec[off(s->cart)->dvs + 1] = (uint8_t) dv1;
    recompute(s->cart, m, false);
    put_edited(s, at, was, m);
}
const char* pd_gbs_set_dvs(struct pd_gbs* s, int at, const int dvs[6]) {
    EDIT(m)
    for (int i = 1; i < 5; i++) if (dvs[i] < 0 || dvs[i] > 15) return NOT_THAT;
    int dv0 = dvs[1] << 4 | dvs[2], dv1 = dvs[3] << 4 | dvs[4];
    if (s->cart->gen == 2 && pd_gbm_species(s->cart, &m) == UNOWN && unown_letter(dv0, dv1) != letter_of(s->cart, &m))
        return "That would make it another letter";
    set_dv_bytes(s, at, &m, &was, dv0, dv1);
    return NULL;
}
const char* pd_gbs_set_stat_exp(struct pd_gbs* s, int at, const int exp[6]) {
    EDIT(m)
    for (int i = 0; i < 5; i++) if (exp[i] < 0 || exp[i] > 0xFFFF) return NOT_THAT;
    for (int i = 0; i < 5; i++) put16(m.rec + off(s->cart)->statExp + 2 * i, exp[i]);
    recompute(s->cart, &m, false);
    put_edited(s, at, &was, &m);
    return NULL;
}
const char* pd_gbs_set_friendship(struct pd_gbs* s, int at, int value) {
    EDIT(m)
    if (s->cart->gen == 1 || value < 0 || value > 255) return NOT_THAT;
    m.rec[27] = (uint8_t) value;
    put_edited(s, at, &was, &m);
    return NULL;
}
const char* pd_gbs_set_nickname(struct pd_gbs* s, int at, const char* utf8) {
    EDIT(m)
    if (!pd_gbs_is_own(s, &m)) return "Only the trainer who caught it can rename it";
    if (blank(utf8) || !encode(s->cart, utf8, m.nick, PD_GBS_NAME, true, false)) return NOT_TYPED;
    put_edited(s, at, &was, &m);
    return NULL;
}
const char* pd_gbs_reroll(struct pd_gbs* s, int at, int shiny, int gender) {
    EDIT(m)
    const struct pd_gbs_cart* c = s->cart;
    if (c->gen == 1) return NOT_THAT;
    int sp = pd_gbm_species(c, &m), now[6], best = -1, bestAway = 0;
    if (shiny < 0) shiny = pd_gbm_shiny(c, &m);
    if (gender < 0) gender = pd_gbm_gender(c, &m);
    pd_gbm_dvs(c, &m, now);
    for (int v = 0; v < 0x10000; v++) {
        int a = v >> 8, b = v & 0xFF, dv[6], away = 0;
        if (shiny_dvs(a, b) != (shiny != 0) || gender_of(c->genders[sp], a, b) != gender) continue;
        if (sp == UNOWN && unown_letter(a, b) != letter_of(c, &m)) continue;
        dvs_of(a, b, dv);
        for (int i = 1; i < 5; i++) away += (dv[i] - now[i]) * (dv[i] - now[i]);
        if (best < 0 || away < bestAway) best = v, bestAway = away;
    }
    if (best < 0) return "No Pokémon like that can exist";
    set_dv_bytes(s, at, &m, &was, best >> 8, best & 0xFF);
    return NULL;
}
const char* pd_gbs_set_moves(struct pd_gbs* s, int at, const int* moves, int n) {
    EDIT(m)
    const struct pd_gbs_cart* c = s->cart;
    uint8_t learn[32], ids[4] = { 0 }, pp[4] = { 0 };
    if (n < 1 || n > 4) return NOT_THAT;
    pd_gbs_learnable(c, pd_gbm_species(c, &m), pd_gbm_level(c, &m), learn);
    for (int i = 0; i < n; i++) {
        int mv = moves[i], known = -1;
        for (int k = 0; k < i; k++) if (moves[k] == mv) return "It knows that move already";
        for (int k = 0; k < 4; k++) if (pd_gbm_move(c, &m, k) == mv) known = k;
        if (!pd_gbs_base_pp(c, mv) || (known < 0 && !(learn[mv / 8] >> (mv % 8) & 1))) return "It can't learn that move";
        ids[i] = (uint8_t) mv;
        pp[i] = known >= 0 ? m.rec[off(c)->pp + known] : (uint8_t) pd_gbs_base_pp(c, mv);
    }
    memcpy(m.rec + off(c)->moves, ids, 4);
    memcpy(m.rec + off(c)->pp, pp, 4);
    put_edited(s, at, &was, &m);
    return NULL;
}

// --- the bag ---

int pd_gbs_pockets(const struct pd_gbs* s) { return s->cart->gen == 1 ? 1 : PD_GBS_POCKETS; }
int pd_gbs_slots(const struct pd_gbs* s, enum pd_gbs_pocket p) { return p == PD_GBS_ITEMS ? s->cart->l->itemSlots : p == PD_GBS_BALLS ? 12 : p == PD_GBS_KEY ? 25 : 57; }
static int pocket_at(const struct pd_gbs* s, enum pd_gbs_pocket p) {
    return p == PD_GBS_ITEMS ? s->cart->l->items : p == PD_GBS_BALLS ? s->cart->l->balls : s->cart->l->keyItems;
}
static int tm_item(int i) { return pd_gb_crystal.tmItems[i]; }

static int machine_of(const struct pd_gbs_cart* c, int item) {
    if (c->gen == 1) return item >= 0xC9 && item < 0xC9 + 50 ? item - 0xC9 : item >= 0xC4 && item < 0xC9 ? 50 + item - 0xC4 : -1;
    for (int i = 0; i < 57; i++) if (tm_item(i) == item) return i;
    return -1;
}
int pd_gbs_machine_move(const struct pd_gbs_cart* c, int item) {
    int i = machine_of(c, item);
    return i >= 0 && i < c->machines ? c->machineMoves[i] : 0;
}
// The pocket an item goes in, -1 = one that doesn't exist (the unused items all share one name).
static int pocket_of(const struct pd_gbs_cart* c, int item) {
    if (item < 1 || item > 255) return -1;
    if (c->gen == 1) return item <= 0x53 || (item >= 0xC4 && item <= 0xFA) ? PD_GBS_ITEMS : -1;
    const char *name = pd_item_name(&c->names, item), *junk = pd_item_name(&c->names, 0x19);
    if (!name || !name[0] || (junk && !strcmp(name, junk))) return -1;
    switch (c->pockets[item]) {
    case 1: return PD_GBS_ITEMS;
    case 2: return PD_GBS_KEY;
    case 3: return PD_GBS_BALLS;
    case 4: return PD_GBS_TMHM;
    }
    return -1;
}
// Handed out once and needed: key items, HMs.
static bool fixed_item(const struct pd_gbs_cart* c, int item) {
    if (c->gen == 2) return pocket_of(c, item) == PD_GBS_KEY || (item >= 0xF3 && item <= 0xF9);
    static const uint8_t KEY[] = { 0x05, 0x06, 0x07, 0x08, 0x09, 0x1F, 0x29, 0x2A, 0x2B, 0x2C, 0x2D, 0x30, 0x3F, 0x40, 0x45, 0x46, 0x47, 0x48, 0x49,
                                   0x4A, 0x4C, 0x4D, 0x4E, 0x15, 0x16, 0x17, 0x18, 0x19, 0x1A, 0x1B, 0x1C };
    for (size_t i = 0; i < sizeof KEY; i++) if (KEY[i] == item) return true;
    return item >= 0xC4 && item < 0xC9;
}

int pd_gbs_stacks(const struct pd_gbs* s, enum pd_gbs_pocket p, int* items, int* counts, int max) {
    int n = 0;
    if (p == PD_GBS_TMHM) {
        for (int i = 0; i < 57 && n < max; i++) {
            int k = s->d[s->cart->l->tmsHms + i];
            if (k) items[n] = tm_item(i), counts[n++] = k;
        }
        return n;
    }
    const uint8_t* o = s->d + pocket_at(s, p);
    int have = o[0] < pd_gbs_slots(s, p) ? o[0] : pd_gbs_slots(s, p);
    for (; n < have && n < max; n++) {
        items[n] = p == PD_GBS_KEY ? o[1 + n] : o[1 + 2 * n];
        counts[n] = p == PD_GBS_KEY ? 1 : o[2 + 2 * n];
    }
    return n;
}
static void write_pocket(struct pd_gbs* s, enum pd_gbs_pocket p, const int* items, const int* counts, int n) {
    if (p == PD_GBS_TMHM) {
        for (int i = 0; i < 57; i++) {
            int k = 0;
            for (int j = 0; j < n; j++) if (items[j] == tm_item(i)) k = counts[j];
            s->d[s->cart->l->tmsHms + i] = (uint8_t) k;
        }
        return;
    }
    uint8_t* o = s->d + pocket_at(s, p);
    o[0] = (uint8_t) n;
    for (int i = 0; i < n; i++) o[1 + 2 * i] = (uint8_t) items[i], o[2 + 2 * i] = (uint8_t) counts[i];
    o[1 + 2 * n] = 0xFF;
}
int pd_gbs_stack_most(const struct pd_gbs* s, enum pd_gbs_pocket p, int item) { return p == PD_GBS_KEY || fixed_item(s->cart, item) ? 0 : MAX_STACK; }

const char* pd_gbs_set_count(struct pd_gbs* s, enum pd_gbs_pocket p, int index, int count) {
    int items[64], counts[64], n = pd_gbs_stacks(s, p, items, counts, 64);
    if (index < 0 || index >= n) return NOT_THAT;
    int most = pd_gbs_stack_most(s, p, items[index]);
    if (!most) return "That item stays in the bag";
    if (count < 0 || count > most) return NOT_THAT;
    counts[index] = count;
    if (!count) {
        n--;
        for (int i = index; i < n; i++) items[i] = items[i + 1], counts[i] = counts[i + 1];
    }
    write_pocket(s, p, items, counts, n);
    return NULL;
}
int pd_gbs_addable(const struct pd_gbs* s, enum pd_gbs_pocket p, uint16_t* out, int max) {
    int items[64], counts[64], have = pd_gbs_stacks(s, p, items, counts, 64), n = 0;
    if (p == PD_GBS_KEY) return 0;
    for (int item = 1; item < 256 && n < max; item++) {
        if (pocket_of(s->cart, item) != (int) p || fixed_item(s->cart, item)) continue;
        // Items no bag ever holds: unused doubles, unused boxes, the contest's own ball.
        if (s->cart->gen == 1 ? item == 0x32 || item == 0x3B : item == 0xA7 || item == 0xA8 || item == 0xB1) continue;
        bool held = false;
        for (int i = 0; i < have; i++) held |= items[i] == item;
        if (!held) out[n++] = (uint16_t) item;
    }
    return n;
}
const char* pd_gbs_add(struct pd_gbs* s, enum pd_gbs_pocket p, int item, int count) {
    uint16_t can[256];
    int items[65], counts[65], n = pd_gbs_stacks(s, p, items, counts, 64), k = pd_gbs_addable(s, p, can, 256);
    bool ok = false;
    for (int i = 0; i < k; i++) ok |= can[i] == item;
    if (!ok || count < 1 || count > MAX_STACK) return NOT_THAT;
    if (n >= pd_gbs_slots(s, p)) return "The pocket is full";
    items[n] = item, counts[n++] = count;
    write_pocket(s, p, items, counts, n);
    return NULL;
}

int pd_gbs_holdable(const struct pd_gbs* s, uint16_t* out, int max) {
    int n = 0;
    if (s->cart->gen == 1) return 0;
    for (int p = PD_GBS_ITEMS; p <= PD_GBS_BALLS; p++) {
        int items[64], counts[64], k = pd_gbs_stacks(s, (enum pd_gbs_pocket) p, items, counts, 64);
        for (int i = 0; i < k && n < max; i++) {
            bool listed = pd_gbs_is_mail(s->cart, items[i]);
            for (int j = 0; j < n; j++) listed |= out[j] == items[i];
            if (!listed) out[n++] = (uint16_t) items[i];
        }
    }
    return n;
}
bool pd_gbs_return_item(struct pd_gbs* s, int item) {
    int items[65], counts[65], p = pocket_of(s->cart, item), i = 0;
    int n = p < 0 ? 0 : pd_gbs_stacks(s, (enum pd_gbs_pocket) p, items, counts, 64);
    while (i < n && !(items[i] == item && counts[i] < MAX_STACK)) i++;
    if (p < 0 || (i == n && n >= pd_gbs_slots(s, (enum pd_gbs_pocket) p))) return false;
    if (i < n) counts[i]++;
    else items[n] = item, counts[n++] = 1;
    write_pocket(s, (enum pd_gbs_pocket) p, items, counts, n);
    return true;
}

const char* pd_gbs_set_item(struct pd_gbs* s, int at, int item) {
    EDIT(m)
    const struct pd_gbs_cart* c = s->cart;
    int now = pd_gbm_item(c, &m), items[65], counts[65], n;
    if (c->gen == 1) return NOT_THAT;
    if (item == now) return NULL;
    if (pd_gbs_is_mail(c, now)) return "Mail stays with its letter";
    if (item) {
        uint16_t can[64];
        int k = pd_gbs_holdable(s, can, 64);
        bool ok = false;
        for (int i = 0; i < k; i++) ok |= can[i] == item;
        if (!ok) return "The bag doesn't have it";
    }
    uint8_t* before = malloc(PD_GBS_SIZE);
    if (!before) return "Out of memory.";
    memcpy(before, s->d, PD_GBS_SIZE);
    if (item) {
        enum pd_gbs_pocket p = (enum pd_gbs_pocket) pocket_of(c, item);
        n = pd_gbs_stacks(s, p, items, counts, 64);
        for (int i = 0; i < n; i++)
            if (items[i] == item) {
                pd_gbs_set_count(s, p, i, counts[i] - 1);
                break;
            }
    }
    if (now && !pd_gbs_return_item(s, now)) {
        memcpy(s->d, before, PD_GBS_SIZE);
        free(before);
        return "The bag has no room for it";
    }
    free(before);
    m.rec[1] = (uint8_t) item;
    put_edited(s, at, &was, &m);
    return NULL;
}

// --- the trainer and the Pokédex ---

long pd_gbs_money(const struct pd_gbs* s) {
    const uint8_t* p = s->d + s->cart->l->money;
    if (s->cart->gen == 2) return (long) p[0] << 16 | (long) p[1] << 8 | p[2];
    long v = 0;
    for (int i = 0; i < 3; i++) v = v * 100 + (p[i] >> 4) * 10 + (p[i] & 15); // decimal digits, two a byte
    return v;
}
const char* pd_gbs_set_money(struct pd_gbs* s, long money) {
    uint8_t* p = s->d + s->cart->l->money;
    if (money < 0 || money > 999999) return NOT_THAT;
    static const int UNIT[3] = { 10000, 100, 1 };
    for (int i = 0; i < 3; i++) {
        int two = (int) (money / UNIT[i] % 100);
        p[i] = (uint8_t) (s->cart->gen == 1 ? two / 10 << 4 | two % 10 : money >> (16 - 8 * i));
    }
    return NULL;
}

bool pd_gbs_dex(const struct pd_gbs* s, int species, bool caught) {
    int n = species - 1;
    return n >= 0 && species <= s->cart->species && s->d[(caught ? s->cart->l->caught : s->cart->l->seen) + n / 8] >> (n % 8) & 1;
}
static void mark(struct pd_gbs* s, int species, bool caught, int letter) {
    const struct pd_gbs_layout* l = s->cart->l;
    int n = species - 1;
    s->d[l->seen + n / 8] |= (uint8_t) (1 << (n % 8));
    if (caught) s->d[l->caught + n / 8] |= (uint8_t) (1 << (n % 8));
    if (s->cart->gen == 1 || species != UNOWN) return;
    // The Pokédex draws the letter seen first; the caught ones are listed in the order they came.
    if (!s->d[l->firstUnown]) s->d[l->firstUnown] = (uint8_t) letter;
    for (int i = 0; caught && i < 26; i++) {
        if (s->d[l->unownDex + i] == letter) return;
        if (s->d[l->unownDex + i]) continue;
        s->d[l->unownDex + i] = (uint8_t) letter;
        return;
    }
}
static bool register_caught(struct pd_gbs* s, const struct pd_gbm* m) {
    if (pd_gbm_egg(s->cart, m) || pd_gbm_bad(s->cart, m)) return false;
    int sp = pd_gbm_species(s->cart, m);
    bool fresh = !pd_gbs_dex(s, sp, true);
    mark(s, sp, true, letter_of(s->cart, m));
    return fresh;
}
int pd_gbs_register_owned(struct pd_gbs* s) {
    struct pd_gbm m;
    int n = 0;
    for (int i = 0; i < pd_gbs_party_count(s); i++) n += pd_gbs_mon(s, PD_AT_PARTY(i), &m) && register_caught(s, &m);
    for (int b = 0; b < pd_gbs_boxes(s); b++)
        for (int i = 0; i < pd_gbs_box_count(s, b); i++) n += pd_gbs_mon(s, PD_AT_BOX(b, i), &m) && register_caught(s, &m);
    return n;
}
void pd_gbs_mark_all(struct pd_gbs* s, bool caught) {
    for (int sp = 1; sp <= s->cart->species; sp++) if (!pd_gbs_dex(s, sp, caught)) mark(s, sp, caught, 1);
}

// --- trades ---

static bool event(const struct pd_gbs* s, int flag) { return s->d[s->cart->l->events + flag / 8] >> (flag % 8) & 1; }

static const char* link_blocker(const struct pd_gbs_side* a, const struct pd_gbs_side* b, char* buf, size_t len) {
    const struct pd_gbs_side* sides[2] = { a, b };
    for (int i = 0; i < 2; i++) {
        bool gen1 = sides[i]->s->cart->gen == 1;
        if (event(sides[i]->s, gen1 ? 0x25 : 0x1F)) continue;
        return pd_trf(buf, len, gen1 ? "{0} can't trade yet: get the Pokédex first" : "{0} can't trade yet: bring Prof. Elm the egg first", sides[i]->label, NULL, NULL, NULL);
    }
    if (a->s->cart->gen == b->s->cart->gen) return NULL;
    // The Time Capsule: open the day after BILL has been met (his event is cleared then).
    const struct pd_gbs_side* gen2 = a->s->cart->gen == 2 ? a : b;
    if (!event(gen2->s, 0x712) && !(gen2->s->d[gen2->s->cart->l->dailyFlags] & 8)) return NULL;
    return pd_trf(buf, len, "{0}'s Time Capsule isn't open: meet Bill in Ecruteak City, then come back the next day", gen2->label, NULL, NULL, NULL);
}

const char* pd_gbs_blocker(const struct pd_gbs_side* from, const struct pd_gbm* m, const struct pd_gbs_side* to, char* buf, size_t len) {
    const struct pd_gbs_cart* c = from->s->cart;
    char name[32];
    if (pd_gbm_bad(c, m)) return "A glitch Pokémon can't be traded";
    const char* why = link_blocker(from, to, buf, len);
    if (why) return why;
    if (walking(from->s, m)) return PIKACHU_STAYS;
    if (c->gen != 2 || to->s->cart->gen != 1) return NULL;
    if (pd_gbm_egg(c, m)) return "Eggs can't go through the Time Capsule";
    if (pd_gbm_species(c, m) > 151)
        return pd_trf(buf, len, "{0} doesn't have {1}", to->label, pd_gbs_species_name(c, pd_gbm_species(c, m), name, sizeof name), NULL, NULL);
    if (pd_gbs_is_mail(c, pd_gbm_item(c, m))) return "Mail can't go through the Time Capsule: take it off in the game first";
    for (int i = 0; i < 4; i++)
        if (pd_gbm_move(c, m, i) > 165)
            return pd_trf(buf, len, "{0} doesn't have the move {1}", to->label, pd_move_name(&c->names, pd_gbm_move(c, m, i), name, sizeof name), NULL, NULL);
    return NULL;
}

static int evolves(const struct pd_gbs_cart* to, const struct pd_gbs_cart* from, const struct pd_gbm* m, bool* used) {
    *used = false;
    if (pd_gbm_bad(from, m) || pd_gbm_egg(from, m)) return 0;
    bool timeCapsule = from->gen != to->gen;
    if (pd_gbm_species(from, m) > to->species) return 0;
    return evolution_of(to, pd_gbm_species(from, m), timeCapsule ? 0 : pd_gbm_item(from, m), timeCapsule, used);
}
int pd_gbs_trade_evolution(const struct pd_gbs_side* to, const struct pd_gbs_cart* from, const struct pd_gbm* m) {
    bool used;
    return evolves(to->s->cart, from, m, &used);
}

// Link_PrepPartyData_Gen1 / Link_ConvertPartyStruct1to2: the Time Capsule's records.
static void to_gen1(const struct pd_gbs_cart* to, const struct pd_gbm* m, struct pd_gbm* out) {
    const uint8_t* g2 = m->rec;
    int sp = g2[0], dv[6], ex[6], st[6];
    dvs_of(g2[21], g2[22], dv);
    for (int i = 0; i < 6; i++) ex[i] = be16(g2 + 11 + 2 * (i < 5 ? i : 4));
    uint8_t* r = out->rec;
    memset(r, 0, sizeof out->rec);
    r[0] = (uint8_t) internal_of(sp);
    memcpy(r + 1, g2 + 34, 2);
    r[3] = g2[31];
    r[4] = g2[32];
    if (sp == 81 || sp == 82) r[5] = r[6] = 0x17; // not STEEL yet
    else memcpy(r + 5, to->types[sp], 2);
    memcpy(r + 7, g2 + 1, 26);
    r[33] = g2[31];
    memcpy(r + 34, g2 + 36, 8);
    calc_stats(to, sp, g2[31], dv, ex, st);
    put16(r + 42, st[4]);
    out->listed = r[0];
}
static void to_gen2(const struct pd_gbs_cart* to, const struct pd_gbm* m, struct pd_gbm* out) {
    // TimeCapsule_CatchRateItems: the catch rates that aren't an item in Gen 2, and what the game gives instead.
    static const uint8_t ITEMS[][2] = { { 0x19, 0x92 }, { 0x2D, 0x53 }, { 0x32, 0xAE }, { 0x5A, 0xAD }, { 0x64, 0xAD }, { 0x78, 0xAD }, { 0x87, 0xAD },
                                        { 0xBE, 0xAD }, { 0xC3, 0xAD }, { 0xDC, 0xAD }, { 0xFA, 0xAD }, { 0xFF, 0xAD } };
    const uint8_t* g1 = m->rec;
    int sp = dex_of(g1[0]), dv[6], ex[6], st[6];
    dvs_of(g1[27], g1[28], dv);
    for (int i = 0; i < 6; i++) ex[i] = be16(g1 + 17 + 2 * (i < 5 ? i : 4));
    uint8_t* r = out->rec;
    memset(r, 0, sizeof out->rec);
    r[0] = (uint8_t) sp;
    memcpy(r + 1, g1 + 7, 26);
    for (size_t i = 0; i < sizeof ITEMS / sizeof *ITEMS; i++) if (ITEMS[i][0] == g1[7]) r[1] = ITEMS[i][1];
    r[27] = 70;
    r[31] = g1[33];
    r[32] = g1[4];
    memcpy(r + 34, g1 + 1, 2);
    memcpy(r + 36, g1 + 34, 8);
    calc_stats(to, sp, g1[33], dv, ex, st);
    put16(r + 44, st[4]);
    put16(r + 46, st[5]);
    out->listed = r[0];
}

// [m], of generation [gen], in [c]'s own record, as a trade hands it over.
static void received(int gen, const struct pd_gbm* m, const struct pd_gbs_cart* c, struct pd_gbm* here) {
    *here = *m;
    if (gen != c->gen) {
        here->hasMail = false;
        if (c->gen == 1) to_gen1(c, m, here); else to_gen2(c, m, here);
    } else if (c->gen == 2 && !pd_gbm_egg(c, m)) here->rec[27] = 70;
}

// [m] as it lands in [to]: in that game's own record, registered in its Pokédex, then evolved if it trade-evolves.
static void arrive(const struct pd_gbs_cart* from, const struct pd_gbm* m, struct pd_gbs* to, bool evolve, struct pd_gbm* here) {
    const struct pd_gbs_cart* c = to->cart;
    bool used;
    int into = evolve ? evolves(c, from, m, &used) : 0;
    received(from->gen, m, c, here);
    register_caught(to, here);
    if (!into) return;
    // EvolvePokemon: its new species' name unless it was nicknamed, the item it needed used up, a move its new form learns at
    // this very level when there's room for one.
    char nick[48], name[48];
    pd_gbm_nickname(c, here, nick, sizeof nick);
    if (!strcmp(nick, pd_gbs_species_name(c, pd_gbm_species(c, here), name, sizeof name))) {
        uint8_t n[PD_GBS_NAME];
        if (encode(c, pd_gbs_species_name(c, into, name, sizeof name), n, PD_GBS_NAME, false, false)) memcpy(here->nick, n, sizeof n);
    }
    here->rec[0] = (uint8_t) (c->gen == 1 ? internal_of(into) : into);
    here->listed = here->rec[0];
    if (used && c->gen == 2) here->rec[1] = 0;
    recompute(c, here, false);
    int lv = pd_gbm_level(c, here);
    for (int i = c->learnStart[into]; i < c->learnStart[into + 1]; i++) {
        if (c->learn[i].level != lv) continue;
        int slot = -1;
        bool knows = false;
        for (int k = 3; k >= 0; k--) {
            knows |= pd_gbm_move(c, here, k) == c->learn[i].move;
            if (!pd_gbm_move(c, here, k)) slot = k;
        }
        if (slot < 0 || knows) continue;
        here->rec[off(c)->moves + slot] = c->learn[i].move;
        here->rec[off(c)->pp + slot] = (uint8_t) pd_gbs_base_pp(c, c->learn[i].move);
    }
    register_caught(to, here);
}

static const char* leaves(const struct pd_gbs_side* from, int at, const struct pd_gbm* m, const struct pd_gbs_side* to, int lands, char* buf, size_t len) {
    const char* why = pd_gbs_blocker(from, m, to, buf, len);
    if (why) return why;
    if (PD_AT_IS_PARTY(at) && !alive_except(from->s, PD_AT_PARTY_INDEX(at)))
        return pd_trf(buf, len, "That's {0}'s last Pokémon able to battle: it stays in the party", from->label, NULL, NULL, NULL);
    return !PD_AT_IS_PARTY(lands) && pd_gbs_is_mail(from->s->cart, pd_gbm_item(from->s->cart, m)) ? MAIL_STAYS : NULL;
}

const char* pd_gbs_trade_check(const struct pd_gbs_side* a, int atA, const struct pd_gbs_side* b, int atB, char* buf, size_t len) {
    struct pd_gbm ma, mb;
    bool hasA = pd_gbs_mon(a->s, atA, &ma), hasB = pd_gbs_mon(b->s, atB, &mb);
    if (!hasA && !hasB) return "Both places are empty.";
    if (hasA != hasB) {
        const struct pd_gbs_side* to = hasA ? b : a;
        int lands = hasA ? atB : atA;
        if (PD_AT_IS_PARTY(lands) && pd_gbs_party_count(to->s) >= PD_GBS_PARTY) return pd_trf(buf, len, "{0}'s party is full", to->label, NULL, NULL, NULL);
        if (!PD_AT_IS_PARTY(lands) && pd_gbs_box_count(to->s, lands / PD_SAVE_BOX_SLOTS) >= PD_GBS_BOX_SLOTS) return "This box is full";
    }
    const char* why = hasA ? leaves(a, atA, &ma, b, atB, buf, len) : NULL;
    return why || !hasB ? why : leaves(b, atB, &mb, a, atA, buf, len);
}

const char* pd_gbs_trade(struct pd_gbs_side* a, int atA, struct pd_gbs_side* b, int atB, bool evolve, char* buf, size_t len) {
    const char* why = pd_gbs_trade_check(a, atA, b, atB, buf, len);
    if (why) return why;
    struct pd_gbm ma, mb, toA, toB;
    bool hasA = pd_gbs_mon(a->s, atA, &ma), hasB = pd_gbs_mon(b->s, atB, &mb);
    if (hasA) arrive(a->s->cart, &ma, b->s, evolve, &toB);
    if (hasB) arrive(b->s->cart, &mb, a->s, evolve, &toA);
    if (hasA) put_at(b->s, atB, &toB, true);
    if (hasB) put_at(a->s, atA, &toA, true);
    if (!hasB) take_out(a->s, atA);
    if (!hasA) take_out(b->s, atB);
    return NULL;
}

const char* pd_gbs_trade_back(struct pd_gbs_side* home, int at, struct pd_gbs_side* partner, char* buf, size_t len) {
    struct pd_gbm m;
    if (!pd_gbs_mon(home->s, at, &m)) return "There's no Pokémon there";
    if (!pd_gbs_trade_evolution(partner, home->s->cart, &m)) return "It wouldn't evolve in the other game";
    int wait = PD_AT_NONE;
    for (int k = 0; k < pd_gbs_boxes(partner->s) && wait == PD_AT_NONE; k++) {
        int b = (pd_gbs_current_box(partner->s) + k) % pd_gbs_boxes(partner->s), n = pd_gbs_box_count(partner->s, b);
        if (n < PD_GBS_BOX_SLOTS) wait = PD_AT_BOX(b, n);
    }
    if (wait == PD_AT_NONE) return "The other game's PC is full";
    uint8_t* was = malloc(2 * PD_GBS_SIZE);
    if (!was) return "Out of memory.";
    memcpy(was, home->s->d, PD_GBS_SIZE);
    memcpy(was + PD_GBS_SIZE, partner->s->d, PD_GBS_SIZE);
    bool party = PD_AT_IS_PARTY(at);
    int box = party ? -1 : at / PD_SAVE_BOX_SLOTS, slot = party ? PD_AT_PARTY_INDEX(at) : at % PD_SAVE_BOX_SLOTS;
    const char* why = pd_gbs_trade(home, at, partner, wait, true, buf, len);
    if (!why) {
        // Back at the list's end, then stepped up to its old place.
        int end = party ? pd_gbs_party_count(home->s) : pd_gbs_box_count(home->s, box);
        why = pd_gbs_trade(home, party ? PD_AT_PARTY(end) : PD_AT_BOX(box, end), partner, wait, true, buf, len);
        for (int i = end; !why && i > slot; i--)
            why = pd_gbs_move(home->s, party ? PD_AT_PARTY(i) : PD_AT_BOX(box, i), party ? PD_AT_PARTY(i - 1) : PD_AT_BOX(box, i - 1));
    }
    if (why) {
        memcpy(home->s->d, was, PD_GBS_SIZE);
        memcpy(partner->s->d, was + PD_GBS_SIZE, PD_GBS_SIZE);
    }
    free(was);
    return why;
}

// --- one Pokémon on its own, outside any save (the app's GbBoxMon.encode) ---

int pd_gbm_encode(const struct pd_gbs_cart* c, const struct pd_gbm* m, uint8_t* out) {
    const int n = party_size(c);
    memcpy(out, m->rec, (size_t) n);
    memcpy(out + n, m->ot, PD_GBS_NAME);
    memcpy(out + n + PD_GBS_NAME, m->nick, PD_GBS_NAME);
    out[n + 2 * PD_GBS_NAME] = m->listed;
    return n + 2 * PD_GBS_NAME + 1;
}

int pd_gbm_decode(const uint8_t* record, int len, struct pd_gbm* m) {
    const int n = len - 2 * PD_GBS_NAME - 1;
    if (n != 44 && n != 48) return 0;
    memset(m, 0, sizeof *m);
    memcpy(m->rec, record, (size_t) n);
    memcpy(m->ot, record + n, PD_GBS_NAME);
    memcpy(m->nick, record + n + PD_GBS_NAME, PD_GBS_NAME);
    m->listed = record[n + 2 * PD_GBS_NAME];
    return n == 44 ? 1 : 2;
}

int pd_gbm_national(int gen, const struct pd_gbm* m) { return gen == 1 ? dex_of(m->rec[0]) : m->rec[0]; }
int pd_gbm_dv_word(int gen, const struct pd_gbm* m) { return be16(m->rec + (gen == 1 ? O1.dvs : O2.dvs)); }
int pd_gbm_trainer(int gen, const struct pd_gbm* m) { return be16(m->rec + (gen == 1 ? O1.ot : O2.ot)); }

static bool grows_into(const struct pd_gbs_cart* c, int from, int to, int deep) {
    if (from == to) return true;
    for (int i = 0; deep < 4 && i < c->evoCount; i++)
        if (c->evos[i].species == from && grows_into(c, c->evos[i].into, to, deep + 1)) return true;
    return false;
}
bool pd_gbs_same_line(const struct pd_gbs_cart* c, int a, int b) { return grows_into(c, a, b, 0) || grows_into(c, b, a, 0); }

bool pd_gbs_links(const struct pd_gbs* s) { return event(s, s->cart->gen == 1 ? 0x25 : 0x1F); }
bool pd_gbs_time_capsule(const struct pd_gbs* s) { return s->cart->gen == 2 && !event(s, 0x712) && !(s->d[s->cart->l->dailyFlags] & 8); }

const char* pd_gbs_leaving_blocker(const struct pd_gbs_side* from, int at, char* buf, size_t len) {
    struct pd_gbm m;
    if (!pd_gbs_mon(from->s, at, &m)) return "There's no Pokémon there";
    if (pd_gbm_bad(from->s->cart, &m)) return "A glitch Pokémon can't be traded";
    if (walking(from->s, &m)) return PIKACHU_STAYS;
    if (pd_gbs_is_mail(from->s->cart, pd_gbm_item(from->s->cart, &m))) return "Mail and Enigma Berries stay with their save: take it off in the game first";
    if (PD_AT_IS_PARTY(at) && !alive_except(from->s, PD_AT_PARTY_INDEX(at)))
        return pd_trf(buf, len, "That's {0}'s last Pokémon able to battle: it stays in the party", from->label, NULL, NULL, NULL);
    return NULL;
}
void pd_gbs_take_out(struct pd_gbs* s, int at) { take_out(s, at); }

const char* pd_gbs_arriving(int gen, bool links, bool capsule, const char* label, const struct pd_gbs_side* to, struct pd_gbm* m, char* buf, size_t len) {
    const struct pd_gbs_cart* c = to->s->cart;
    for (int i = 0; i < 2; i++) {
        if (i ? pd_gbs_links(to->s) : links) continue;
        return pd_trf(buf, len, (i ? c->gen : gen) == 1 ? "{0} can't trade yet: get the Pokédex first" : "{0} can't trade yet: bring Prof. Elm the egg first",
                      i ? to->label : label, NULL, NULL, NULL);
    }
    if (gen != c->gen && !(gen == 2 ? capsule : pd_gbs_time_capsule(to->s)))
        return pd_trf(buf, len, "{0}'s Time Capsule isn't open: meet Bill in Ecruteak City, then come back the next day", gen == 2 ? label : to->label, NULL, NULL, NULL);
    if (gen == 2 && c->gen == 1) {
        // This cart has no names for what it doesn't know.
        struct pd_game later;
        pd_game_gb_named(&later, "f4cd194bdee0d04ca4eac29e09b8e4e9d818c133"); // Crystal
        char name[32];
        if (m->listed == EGG) return "Eggs can't go through the Time Capsule";
        if (m->rec[0] > 151) return pd_trf(buf, len, "{0} doesn't have {1}", to->label, pd_species_name(&later, m->rec[0], name, sizeof name), NULL, NULL);
        for (int i = 0; i < 4; i++)
            if (m->rec[O2.moves + i] > 165)
                return pd_trf(buf, len, "{0} doesn't have the move {1}", to->label, pd_move_name(&later, m->rec[O2.moves + i], name, sizeof name), NULL, NULL);
    }
    struct pd_gbm was = *m;
    received(gen, &was, c, m);
    return NULL;
}

const char* pd_gbs_receive_blocker(const struct pd_gbs* s, const struct pd_gbm* m) {
    struct pd_gbm in = *m;
    return pd_gbm_bad(s->cart, m) ? "That Pokémon can't be read" : into_pc(s, &in);
}

int pd_gbs_receive(struct pd_gbs* s, int box, const struct pd_gbm* m, bool caught) {
    const int slot = box < 0 || box >= pd_gbs_boxes(s) ? PD_GBS_BOX_SLOTS : pd_gbs_box_count(s, box);
    if (slot >= PD_GBS_BOX_SLOTS || put_at(s, PD_AT_BOX(box, slot), m, true)) return PD_AT_NONE;
    if (caught) register_caught(s, m);
    return PD_AT_BOX(box, slot);
}

void pd_gbs_places(const struct pd_gbs* s, struct pd_gbs_places* out) {
    const struct pd_gbs_layout* l = s->cart->l;
    *out = (struct pd_gbs_places) { l->events, l->badges, l->firstUnown };
}
void pd_gbs_text(const struct pd_gbs_cart* c, const uint8_t* src, int max, char* out, size_t len) { decode(c, src, max, out, len); }
int pd_gbs_dex_of(int internal) { return dex_of(internal); }
bool pd_gbs_left(const struct pd_gbs_cart* c, const uint8_t* at, int* species, int* level, int* now, char* name, size_t len) {
    struct pd_gbm m;
    memset(&m, 0, sizeof m);
    memcpy(m.nick, at, PD_GBS_NAME);
    memcpy(m.ot, at + PD_GBS_NAME, PD_GBS_NAME);
    memcpy(m.rec, at + 2 * PD_GBS_NAME, (size_t) box_size(c));
    *level = m.rec[c->gen == 1 ? 3 : 31];
    if (c->gen == 1) m.rec[33] = m.rec[3];
    m.listed = m.rec[0];
    if (!m.listed || pd_gbm_bad(c, &m)) return false;
    *species = pd_gbm_species(c, &m);
    *now = pd_gbm_level(c, &m);
    decode(c, m.nick, PD_GBS_NAME, name, len);
    return true;
}
