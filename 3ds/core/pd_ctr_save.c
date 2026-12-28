// A 3DS game's save, read and written: pd_ctr_save.h. The app's Gen6Save.kt / Gen6Editor.kt / Gen6Trade.kt, ported.
#include "pd_ctr_save.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_ds_tables_gen.h"
#include "pd_experience.h"
#include "pd_save.h"
#include "pd_save_ds.h"
#include "pd_tr.h"

#define EXT (PD_CTR_PARTY_RECORD - PD_CTR_RECORD) // a party one's status, level, HP and stats
#define BLOCK_MAGIC 0x42454546u                   // "FEEB"
#define DEX_MAGIC 0x2F120F17u
#define BOX_NAME_BYTES 0x22
#define MALE_SIGN 0xE08E // the games print these two with signs of their own
#define FEMALE_SIGN 0xE08F
#define DEXNAV 0x686 // Omega Ruby / Alpha Sapphire's DexNav counts in the Pokédex, 16 bits a species
#define EVERSTONE 229
#define PRETTY_WING 571 // one real save has it with the items, another with the medicine: offered in neither
#define MEOWSTIC 678
#define SMEARGLE 235
#define SHEDINJA 292
#define STRUGGLE 165

static const char LOOK_ONLY[] = "This game's save can only be looked at";
static const char NOBODY[] = "There's no Pokémon there";
static const char NO_MEMORY[] = "Out of memory.";
static const char NOT_ONE[] = "Not one it can have";
static const char LAST_ONE[] = "That's your last POKéMON that can fight.";

static const struct pd_ctr_layout LAYOUTS[PD_CTR_KINDS] = {
    { PD_CTR_XY, "X / Y", 0x65600, 6, .trainer = 0x14000, .nameAt = 0x48, .languageAt = 0x2D, .party = 0x14200, .boxes = 0x22600, .boxCount = 31,
      .boxNames = 0x4400, .currentBoxAt = 0x43F, .dex = 0x15000, .dexOwned = 0x8, .money = 0x4208, .badgesAt = 0x420C, .playTime = 0x1800,
      .lastSpecies = 721, .signatureBlock = -1 },
    { PD_CTR_ORAS, "Omega Ruby / Alpha Sapphire", 0x76000, 6, .trainer = 0x14000, .nameAt = 0x48, .languageAt = 0x2D, .party = 0x14200, .boxes = 0x33000,
      .boxCount = 31, .boxNames = 0x4400, .currentBoxAt = 0x43F, .dex = 0x15000, .dexOwned = 0x8, .money = 0x4208, .badgesAt = 0x420C, .playTime = 0x1800,
      .lastSpecies = 721, .signatureBlock = -1 },
    { PD_CTR_SM, "Sun / Moon", 0x6BE00, 7, .trainer = 0x1200, .nameAt = 0x38, .languageAt = 0x35, .party = 0x1400, .boxes = 0x4E00, .boxCount = 32,
      .boxNames = 0x4800, .currentBoxAt = 0x5E3, .dex = 0x2A00, .dexOwned = 0x88, .money = 0x4004, .badgesAt = -1, .playTime = 0x40C00,
      .lastSpecies = 802, .signatureBlock = 36 },
    { PD_CTR_USUM, "Ultra Sun / Ultra Moon", 0x6CC00, 7, .trainer = 0x1400, .nameAt = 0x38, .languageAt = 0x35, .party = 0x1600, .boxes = 0x5200,
      .boxCount = 32, .boxNames = 0x4C00, .currentBoxAt = 0x5E3, .dex = 0x2C00, .dexOwned = 0x88, .money = 0x4404, .badgesAt = -1, .playTime = 0x41000,
      .lastSpecies = 807, .signatureBlock = 36 },
};

const struct pd_ctr_layout* pd_ctr_layout_of(enum pd_ctr_kind kind) { return &LAYOUTS[kind]; }

bool pd_ctr_kind_of(uint64_t titleId, enum pd_ctr_kind* out) {
    if (titleId >> 32 != 0x00040000) return false;
    switch ((uint32_t) titleId) {
    case 0x00055D00: case 0x00055E00: *out = PD_CTR_XY; return true;
    case 0x0011C400: case 0x0011C500: *out = PD_CTR_ORAS; return true;
    case 0x00164800: case 0x00175E00: *out = PD_CTR_SM; return true;
    case 0x001B5000: case 0x001B5100: *out = PD_CTR_USUM; return true;
    }
    return false;
}

static unsigned u16(const uint8_t* p) { return p[0] | (unsigned) p[1] << 8; }
static uint32_t u32(const uint8_t* p) { return u16(p) | (uint32_t) u16(p + 2) << 16; }
static void put16(uint8_t* p, unsigned v) { p[0] = (uint8_t) v, p[1] = (uint8_t) (v >> 8); }
static void put32(uint8_t* p, uint32_t v) { put16(p, v & 0xFFFF), put16(p + 2, v >> 16); }
static bool gen7(const struct pd_ctr_layout* l) { return l->generation == 7; }
static int least(int a, int b) { return a < b ? a : b; }

// --- the cart ---

static const char* name_of(const struct pd_ctr_names* n, int id) { return id >= 0 && id < n->count && n->text ? n->text + n->at[id] : ""; }
static bool blank(const char* s) {
    for (; *s; s++) if (*s != ' ') return false;
    return true;
}

int pd_ctr_record_of(const struct pd_ctr_cart* c, int species, int form) {
    if (species < 0 || species >= c->records) return species;
    const struct pd_ctr_personal* base = &c->personal[species];
    return form >= 1 && form < base->formCount && base->formRecords ? base->formRecords + form - 1 : species;
}
static const struct pd_ctr_personal* personal(const struct pd_ctr_cart* c, int species, int form) {
    int r = pd_ctr_record_of(c, species, form);
    return r >= 0 && r < c->records ? &c->personal[r] : NULL;
}

bool pd_ctr_cart_ready(struct pd_ctr_cart* c) {
    if (!c->records || !c->personal || !c->levelAt || !c->evoAt || !c->pp || !c->pockets || !c->species.text || !c->items.text) return false;
    c->before = calloc((size_t) c->records, sizeof *c->before);
    if (!c->before) return false;
    for (int from = 1; from < c->records; from++)
        for (uint32_t i = c->evoAt[from]; i < c->evoAt[from + 1]; i++) {
            const struct pd_ctr_evolution* e = &c->evolutions[i];
            if (e->species < 1 || e->species > LAYOUTS[c->kind].lastSpecies) continue;
            int to = pd_ctr_record_of(c, e->species, e->form > 0 ? e->form : 0);
            if (to < c->records && !c->before[to]) c->before[to] = (uint16_t) from;
        }
    return true;
}

static void free_names(struct pd_ctr_names* n) { free(n->text), free(n->at); }
void pd_ctr_cart_free(struct pd_ctr_cart* c) {
    free_names(&c->species), free_names(&c->moves), free_names(&c->items), free_names(&c->abilities);
    free(c->personal), free(c->levelAt), free(c->evoAt), free(c->levelUp), free(c->evolutions), free(c->pp);
    free(c->machineMoves), free(c->machineItems), free(c->pockets), free(c->forms), free(c->icons), free(c->hasIcon), free(c->before);
    memset(c, 0, sizeof *c);
}

const char* pd_ctr_species_name(const struct pd_ctr_cart* c, int species) {
    const char* n = species >= 1 && species <= LAYOUTS[c->kind].lastSpecies ? name_of(&c->species, species) : "";
    return blank(n) ? NULL : n;
}
const char* pd_ctr_move_name(const struct pd_ctr_cart* c, int move) {
    const char* n = move > 0 ? name_of(&c->moves, move) : "";
    return blank(n) ? NULL : n;
}
const char* pd_ctr_item_name(const struct pd_ctr_cart* c, int item) {
    const char* n = item > 0 ? name_of(&c->items, item) : "";
    return blank(n) || !strcmp(n, "???") ? NULL : n;
}
const char* pd_ctr_ability_name(const struct pd_ctr_cart* c, int ability) { return name_of(&c->abilities, ability); }
int pd_ctr_base_pp(const struct pd_ctr_cart* c, int move) { return move >= 0 && move < c->movePps ? c->pp[move] : 0; }

int pd_ctr_abilities(const struct pd_ctr_cart* c, int species, int form, int out[2]) {
    const struct pd_ctr_personal* p = personal(c, species, form);
    int n = 0;
    for (int i = 0; p && i < 2; i++)
        if (p->abilities[i] && !(n && out[0] == p->abilities[i])) out[n++] = p->abilities[i];
    if (!n) out[n++] = 0;
    return n;
}
int pd_ctr_hidden_ability(const struct pd_ctr_cart* c, int species, int form) {
    const struct pd_ctr_personal* p = personal(c, species, form);
    return p ? p->abilities[2] : 0;
}
int pd_ctr_gender_ratio(const struct pd_ctr_cart* c, int species) {
    const struct pd_ctr_personal* p = personal(c, species, 0);
    return p ? p->genderRatio : 127;
}
bool pd_ctr_both_genders(const struct pd_ctr_cart* c, int species) {
    int r = pd_ctr_gender_ratio(c, species);
    return r != 0 && r != 254 && r != 255;
}

static const uint32_t* curve(const struct pd_ctr_cart* c, int species) {
    const struct pd_ctr_personal* p = personal(c, species, 0);
    return pd_experience_tables[p && p->growth < 6 ? p->growth : 0];
}
uint32_t pd_ctr_exp_for(const struct pd_ctr_cart* c, int species, int level) { return curve(c, species)[level < 1 ? 1 : level > 100 ? 100 : level]; }
static int level_for(const struct pd_ctr_cart* c, int species, uint32_t exp) {
    const uint32_t* t = curve(c, species);
    int level = 1;
    while (level < 100 && exp >= t[level + 1]) level++;
    return level;
}

int pd_ctr_machine_move(const struct pd_ctr_cart* c, int item) {
    for (int i = 0; i < c->machines; i++) if (c->machineItems[i] == item) return c->machineMoves[i];
    return 0;
}
static int pocket_of(const struct pd_ctr_cart* c, int item) {
    return item > 0 && item < c->pocketCount && c->pockets[item] >= 0 && pd_ctr_item_name(c, item) ? c->pockets[item] : -1;
}
static bool has_item(const struct pd_ctr_cart* c, int item) {
    return !item || (pd_ctr_item_name(c, item) && item < c->pocketCount && c->pockets[item] >= 0);
}
static bool has_form(const struct pd_ctr_cart* c, int species, int form) {
    return !form || form < (species >= 0 && species < c->records ? c->personal[species].formCount : 1);
}
// The bits of [species]' forms in a form row of the Pokédex: the first and how many, 0 = it keeps none for it.
static int dex_forms(const struct pd_ctr_cart* c, int species, int* first) {
    int at = 0, count = 0;
    for (int i = 0; i < c->formRows; i++) {
        if (c->forms[i][0] == species) *first = at, count = c->forms[i][1]; // the later one, as the app's map keeps
        at += c->forms[i][1];
    }
    return count;
}

// --- a record ---

static const char ORDERS[24][5] = { "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
                                    "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA" };
static const char* order_of(uint32_t constant) { return ORDERS[(constant >> 13 & 31) % 24]; }

static unsigned sum_of(const uint8_t* plain) {
    unsigned s = 0;
    for (int i = 8; i < PD_CTR_RECORD; i += 2) s += u16(plain + i);
    return s & 0xFFFF;
}

void pd_ctm_read(const uint8_t record[PD_CTR_RECORD], struct pd_ctr_mon* out) {
    uint8_t parts[PD_CTR_RECORD - 8];
    memset(out, 0, sizeof *out);
    memcpy(out->raw, record, PD_CTR_RECORD);
    memcpy(out->plain, record, 8);
    const uint32_t constant = u32(record);
    pd_ds_crypt(record + 8, sizeof parts, constant, parts);
    for (int k = 0; k < 4; k++) memcpy(out->plain + 8 + 56 * (order_of(constant)[k] - 'A'), parts + 56 * k, 56);
    out->ok = sum_of(out->plain) == u16(out->plain + 6);
}

static void encode(uint8_t* plain, uint8_t out[PD_CTR_RECORD]) {
    uint8_t parts[PD_CTR_RECORD - 8];
    put16(plain + 6, sum_of(plain));
    const uint32_t constant = u32(plain);
    for (int k = 0; k < 4; k++) memcpy(parts + 56 * k, plain + 8 + 56 * (order_of(constant)[k] - 'A'), 56);
    memcpy(out, plain, 8);
    pd_ds_crypt(parts, sizeof parts, constant, out + 8);
}

// An empty place as the games leave one a Pokémon was taken out of: nothing, enciphered from 0.
static void empty_record(uint8_t out[PD_CTR_RECORD]) {
    uint8_t plain[PD_CTR_RECORD] = { 0 };
    encode(plain, out);
}

static size_t put_utf8(char* out, size_t n, size_t len, unsigned u) {
    char b[3];
    size_t k = 0;
    if (u < 0x80) b[k++] = (char) u;
    else {
        if (u < 0x800) b[k++] = (char) (0xC0 | u >> 6);
        else b[k++] = (char) (0xE0 | u >> 12), b[k++] = (char) (0x80 | (u >> 6 & 0x3F));
        b[k++] = (char) (0x80 | (u & 0x3F));
    }
    if (n + k + 1 > len) return n;
    memcpy(out + n, b, k);
    return n + k;
}
void pd_ctr_text(const uint8_t* src, int max, char* out, size_t len) {
    size_t n = 0;
    if (!len) return;
    for (int i = 0; i < max; i++) {
        unsigned u = u16(src + i * 2);
        if (!u) break;
        n = put_utf8(out, n, len, u == MALE_SIGN ? 0x2642 : u == FEMALE_SIGN ? 0x2640 : u);
    }
    out[n] = 0;
}

// The characters of [t], their count; -1 = not UTF-8, -2 = more than [max].
static int units_of(const char* t, unsigned* out, int max) {
    int n = 0;
    const unsigned char* p = (const unsigned char*) t;
    while (*p) {
        int extra = *p < 0x80 ? 0 : (*p & 0xE0) == 0xC0 ? 1 : (*p & 0xF0) == 0xE0 ? 2 : -1;
        if (extra < 0 || n >= max) return extra < 0 ? -1 : -2;
        unsigned u = !extra ? *p : extra == 1 ? *p & 0x1Fu : *p & 0x0Fu;
        for (p++; extra; extra--, p++) {
            if ((*p & 0xC0) != 0x80) return -1;
            u = u << 6 | (*p & 0x3F);
        }
        out[n++] = u;
    }
    return n;
}
// A name the player typed: -1 too when it has a character the games can't write.
static int name_units(const char* t, unsigned* out, int max) {
    const int n = units_of(t, out, max);
    for (int i = 0; i < n; i++) {
        bool known = false;
        for (int k = 0; k < pd_ds_gen4_chars_count && !known; k++) known = pd_ds_gen4_chars[k][1] == out[i] && pd_ds_gen4_chars[k][0] != 0xFFFF;
        if (!known) return -1;
    }
    return n;
}
static bool space(unsigned u) { return u == 0x20 || u == 0x3000 || u == 0xA0 || (u >= 9 && u <= 13); }
static bool all_space(const unsigned* u, int n) {
    for (int i = 0; i < n; i++) if (!space(u[i])) return false;
    return true;
}
static void put_units(uint8_t* at, const unsigned* u, int n, int chars) {
    for (int i = 0; i < chars; i++) put16(at + i * 2, i >= n ? 0 : u[i] == 0x2642 ? MALE_SIGN : u[i] == 0x2640 ? FEMALE_SIGN : u[i] == '\'' ? 0x2019 : u[i]);
}

bool pd_ctm_empty(const struct pd_ctr_mon* m) { return m->ok && !pd_ctm_species(m); }
bool pd_ctm_bad(const struct pd_ctr_mon* m) { return !m->ok || u16(m->plain + 4); }
bool pd_ctm_egg(const struct pd_ctr_mon* m) { return u32(m->plain + 0x74) >> 30 & 1; }
int pd_ctm_species(const struct pd_ctr_mon* m) { return (int) u16(m->plain + 0x08); }
int pd_ctm_form(const struct pd_ctr_mon* m) { return m->plain[0x1D] >> 3; }
int pd_ctm_item(const struct pd_ctr_mon* m) { return (int) u16(m->plain + 0x0A); }
static uint32_t ot_id(const struct pd_ctr_mon* m) { return u32(m->plain + 0x0C); }
uint32_t pd_ctm_exp(const struct pd_ctr_mon* m) { return u32(m->plain + 0x10); }
int pd_ctm_ability(const struct pd_ctr_mon* m) { return m->plain[0x14]; }
bool pd_ctm_hidden(const struct pd_ctr_mon* m) { return (m->plain[0x15] & 7) == 4; }
static int ability_num(const struct pd_ctr_mon* m) { return (m->plain[0x15] & 7) == 2; }
uint32_t pd_ctm_personality(const struct pd_ctr_mon* m) { return u32(m->plain + 0x18); }
int pd_ctm_nature(const struct pd_ctr_mon* m) { return m->plain[0x1C]; }
int pd_ctm_gender(const struct pd_ctr_mon* m) { return least(m->plain[0x1D] >> 1 & 3, 2); }
static bool with_handler(const struct pd_ctr_mon* m) { return m->plain[0x93] == 1; }
int pd_ctm_friendship(const struct pd_ctr_mon* m) { return m->plain[with_handler(m) ? 0xA2 : 0xCA]; }
int pd_ctm_move(const struct pd_ctr_mon* m, int i) { return (int) u16(m->plain + 0x5A + i * 2); }
static int relearn(const struct pd_ctr_mon* m, int i) { return (int) u16(m->plain + 0x6A + i * 2); }
int pd_ctm_pp(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m, int i, int* most) {
    int base = pd_ctr_base_pp(c, pd_ctm_move(m, i));
    if (most) *most = base + base * 20 * (m->plain[0x66 + i] & 3) / 100;
    return m->plain[0x62 + i];
}
void pd_ctm_ivs(const struct pd_ctr_mon* m, int out[6]) {
    for (int i = 0; i < 6; i++) out[i] = (int) (u32(m->plain + 0x74) >> (i * 5) & 31);
}
void pd_ctm_evs(const struct pd_ctr_mon* m, int out[6]) {
    for (int i = 0; i < 6; i++) out[i] = m->plain[0x1E + i];
}
static bool shiny_of(uint32_t personality, uint32_t ot) { return ((personality ^ personality >> 16 ^ ot ^ ot >> 16) & 0xFFFF) < 16; }
bool pd_ctm_shiny(const struct pd_ctr_mon* m) { return shiny_of(pd_ctm_personality(m), ot_id(m)); }
int pd_ctm_version(const struct pd_ctr_mon* m) { return m->plain[0xDF]; }
static int language(const struct pd_ctr_mon* m) { return m->plain[0xE3]; }
int pd_ctm_met_level(const struct pd_ctr_mon* m) { return m->plain[0xDD] & 0x7F; }
static bool ot_female(const struct pd_ctr_mon* m) { return m->plain[0xDD] & 0x80; }
bool pd_ctm_fateful(const struct pd_ctr_mon* m) { return m->plain[0x1D] & 1; }
bool pd_ctm_from_older_game(const struct pd_ctr_mon* m) { return pd_ctm_version(m) < 24 || pd_ctm_version(m) > 33; }
void pd_ctm_nickname(const struct pd_ctr_mon* m, char* out, size_t len) { pd_ctr_text(m->plain + 0x40, 13, out, len); }
void pd_ctm_ot(const struct pd_ctr_mon* m, char* out, size_t len) { pd_ctr_text(m->plain + 0xB0, 13, out, len); }
int pd_ctm_level(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m) { return m->party ? m->partyLevel : level_for(c, pd_ctm_species(m), pd_ctm_exp(m)); }

static void id_text(uint32_t id, bool six, char* out, size_t len) {
    if (six) snprintf(out, len, "%06u", (unsigned) (id % 1000000));
    else snprintf(out, len, "%05u", (unsigned) (id & 0xFFFF));
}
void pd_ctm_ot_id(const struct pd_ctr_mon* m, char* out, size_t len) {
    int v = pd_ctm_version(m);
    id_text(ot_id(m), !((v >= 1 && v <= 29) || (v >= 35 && v <= 41)), out, len);
}

static void stats_at(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m, int level, int out[6]) {
    static const uint8_t NONE[6];
    // Hyper Training (Alola) counts a stat's IV as 31 and leaves the IV as it is; its bits end with Speed, the fourth here.
    static const uint8_t TRAINED[6] = { 0, 1, 2, 5, 3, 4 };
    const struct pd_ctr_personal* p = personal(c, pd_ctm_species(m), pd_ctm_form(m));
    const uint8_t* base = p ? p->stats : NONE;
    const int nature = pd_ctm_nature(m), trained = gen7(&LAYOUTS[c->kind]) ? m->plain[0xDE] : 0;
    int ivs[6], evs[6];
    pd_ctm_ivs(m, ivs), pd_ctm_evs(m, evs);
    for (int i = 0; i < 6; i++) {
        if (trained >> TRAINED[i] & 1) ivs[i] = 31;
        int n = (2 * base[i] + ivs[i] + evs[i] / 4) * level / 100;
        if (!i) out[i] = pd_ctm_species(m) == SHEDINJA ? 1 : n + level + 10;
        else out[i] = nature / 5 == nature % 5 ? n + 5 : i - 1 == nature / 5 ? (n + 5) * 110 / 100 : i - 1 == nature % 5 ? (n + 5) * 90 / 100 : n + 5;
    }
}
void pd_ctm_stats(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m, int out[6]) {
    if (m->party) memcpy(out, m->stats, sizeof m->stats);
    else stats_at(c, m, pd_ctm_level(c, m), out);
}

// --- the file ---

static unsigned crc_of(const struct pd_ctr_layout* l, const uint8_t* p, size_t len) {
    if (!gen7(l)) return pd_ds_crc16(p, len);
    unsigned c = 0xFFFF;
    for (size_t i = 0; i < len; i++) {
        c ^= p[i];
        for (int k = 0; k < 8; k++) c = c & 1 ? c >> 1 ^ 0xA001 : c >> 1;
    }
    return c ^ 0xFFFF;
}

struct block { int off, len, id, crcAt; };
// The [i]-th block of the table at the file's end, following on from [prev]; 0 = no more, -1 = the table is wrong.
static int next_block(const struct pd_ctr_layout* l, const uint8_t* d, int i, struct block* b) {
    const int table = l->size - 0x1F0, at = table + 4 + i * 8;
    if (at + 8 > l->size) return 0;
    const int off = i ? b->off + ((b->len + 0x1FF) & ~0x1FF) : 0;
    const uint32_t len = u32(d + at);
    if (!len) return 0;
    if (off > table || len > (uint32_t) (table - off)) return -1;
    *b = (struct block) { off, (int) len, (int) u16(d + at + 4), at + 6 };
    return 1;
}

static int party_off(const struct pd_ctr_save* s, int i) { return s->l->party + i * PD_CTR_PARTY_RECORD; }
static int count_at(const struct pd_ctr_save* s) { return party_off(s, 6); }

static const char* mismatch(const struct pd_ctr_save* s) {
    static const char OTHER[] = "It isn't this game's save.";
    struct pd_ctr_mon m;
    if (s->d[count_at(s)] > 6) return OTHER;
    for (int i = 0; i < pd_ctr_party_count(s); i++) {
        if (!pd_ctr_mon(s, PD_AT_PARTY(i), &m) || pd_ctm_bad(&m)) return OTHER;
        if (!pd_ctm_species(&m) || pd_ctm_species(&m) > s->l->lastSpecies || (!pd_ctm_egg(&m) && (m.partyLevel < 1 || m.partyLevel > 100))) return OTHER;
    }
    int used = 0, bad = 0;
    for (int at = 0; at < s->l->boxCount * PD_CTR_BOX_SLOTS; at++) {
        if (!pd_ctr_mon(s, at, &m)) continue;
        used++;
        bad += pd_ctm_bad(&m) || pd_ctm_species(&m) > s->l->lastSpecies || !pd_ctm_species(&m);
    }
    return used >= 4 && bad * 2 > used ? OTHER : NULL;
}

const char* pd_ctr_parse(struct pd_ctr_save* s, const struct pd_ctr_cart* cart, const uint8_t* bytes, size_t len) {
    const struct pd_ctr_layout* l = &LAYOUTS[cart->kind];
    memset(s, 0, sizeof *s);
    if (len != (size_t) l->size) return "It isn't this game's save.";
    if (u32(bytes + l->size - 0x1F0) != BLOCK_MAGIC) return "It isn't a save this editor reads.";
    struct block b = { 0 };
    int n = 0, got;
    while ((got = next_block(l, bytes, n, &b)) > 0) {
        n++;
        // The signature's own block is summed before it's signed.
        if (b.id != l->signatureBlock && crc_of(l, bytes + b.off, (size_t) b.len) != u16(bytes + b.crcAt)) return "Its checksum is wrong: the game wouldn't load it.";
    }
    if (got < 0 || !n || u32(bytes + l->dex) != DEX_MAGIC) return "It isn't a save this editor reads.";
    s->cart = cart, s->l = l;
    s->d = malloc(len), s->read = malloc(len);
    const char* why = NO_MEMORY;
    if (s->d && s->read) {
        memcpy(s->d, bytes, len), memcpy(s->read, bytes, len);
        why = mismatch(s);
    }
    if (why) pd_ctr_close(s);
    return why;
}

void pd_ctr_close(struct pd_ctr_save* s) {
    free(s->d), free(s->read);
    memset(s, 0, sizeof *s);
}
bool pd_ctr_writable(const struct pd_ctr_save* s) { return !gen7(s->l); }
bool pd_ctr_changed(const struct pd_ctr_save* s) { return memcmp(s->d, s->read, (size_t) s->l->size) != 0; }
void pd_ctr_revert(struct pd_ctr_save* s) { memcpy(s->d, s->read, (size_t) s->l->size); }
void* pd_ctr_keep(const struct pd_ctr_save* s) {
    void* k = malloc((size_t) s->l->size);
    if (k) memcpy(k, s->d, (size_t) s->l->size);
    return k;
}
void pd_ctr_restore(struct pd_ctr_save* s, void* kept, bool put) {
    if (kept && put) memcpy(s->d, kept, (size_t) s->l->size);
    free(kept);
}

const char* pd_ctr_build(const struct pd_ctr_save* s, uint8_t** out, size_t* len) {
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    const size_t size = (size_t) s->l->size, table = size - 0x1F0;
    uint8_t* o = malloc(size);
    if (!o) return NO_MEMORY;
    memcpy(o, s->d, table);
    memcpy(o + table, s->read + table, size - table);
    struct block b = { 0 };
    for (int i = 0; next_block(s->l, s->read, i, &b) > 0; i++)
        if (memcmp(o + b.off, s->read + b.off, (size_t) b.len)) put16(o + b.crcAt, crc_of(s->l, o + b.off, (size_t) b.len));
    // Read back as the game would, before anyone writes it.
    struct pd_ctr_save back;
    const char* why = pd_ctr_parse(&back, s->cart, o, size);
    if (why) {
        free(o);
        return why;
    }
    pd_ctr_close(&back);
    *out = o, *len = size;
    return NULL;
}

// --- reading ---

static const uint8_t* trainer(const struct pd_ctr_save* s) { return s->d + s->l->trainer; }
void pd_ctr_trainer(const struct pd_ctr_save* s, char* out, size_t len) { pd_ctr_text(trainer(s) + s->l->nameAt, 13, out, len); }
void pd_ctr_trainer_id(const struct pd_ctr_save* s, char* out, size_t len) { id_text(u32(trainer(s)), gen7(s->l), out, len); }
int pd_ctr_language(const struct pd_ctr_save* s) { return trainer(s)[s->l->languageAt]; }
int pd_ctr_version(const struct pd_ctr_save* s) { return trainer(s)[4]; }
static bool female(const struct pd_ctr_save* s) { return trainer(s)[5] & 1; }
int pd_ctr_party_count(const struct pd_ctr_save* s) { return least(s->d[count_at(s)], 6); }
int pd_ctr_boxes(const struct pd_ctr_save* s) { return s->l->boxCount; }
int pd_ctr_current_box(const struct pd_ctr_save* s) { return least(s->d[s->l->boxNames + s->l->currentBoxAt], s->l->boxCount - 1); }
void pd_ctr_box_name(const struct pd_ctr_save* s, int box, char* out, size_t len) {
    pd_ctr_text(s->d + s->l->boxNames + BOX_NAME_BYTES * box, BOX_NAME_BYTES / 2, out, len);
    if (len && !out[0]) snprintf(out, len, pd_tr("BOX %d"), box + 1);
}
int pd_ctr_badges(const struct pd_ctr_save* s) {
    if (s->l->badgesAt < 0) return -1;
    int n = 0;
    for (int b = s->d[s->l->badgesAt]; b; b >>= 1) n += b & 1;
    return n;
}
int pd_ctr_hours(const struct pd_ctr_save* s) { return (int) u16(s->d + s->l->playTime); }
int pd_ctr_minutes(const struct pd_ctr_save* s) { return s->d[s->l->playTime + 2]; }

static uint8_t* box_record(const struct pd_ctr_save* s, int at) { return s->d + s->l->boxes + at * PD_CTR_RECORD; }
static bool box_place(const struct pd_ctr_save* s, int at) { return at >= 0 && at < s->l->boxCount * PD_CTR_BOX_SLOTS; }

bool pd_ctr_mon(const struct pd_ctr_save* s, int at, struct pd_ctr_mon* out) {
    if (box_place(s, at)) {
        pd_ctm_read(box_record(s, at), out);
        return !pd_ctm_empty(out);
    }
    if (!PD_AT_IS_PARTY(at) || PD_AT_PARTY_INDEX(at) >= pd_ctr_party_count(s)) return false;
    const uint8_t* p = s->d + party_off(s, PD_AT_PARTY_INDEX(at));
    uint8_t ext[EXT];
    pd_ctm_read(p, out);
    pd_ds_crypt(p + PD_CTR_RECORD, EXT, u32(p), ext);
    out->party = true;
    out->partyLevel = ext[4];
    out->hp = (int) u16(ext + 8);
    for (int i = 0; i < 6; i++) out->stats[i] = (int) u16(ext + 0x0A + i * 2);
    return true;
}
int pd_ctr_box_count(const struct pd_ctr_save* s, int box) {
    struct pd_ctr_mon m;
    int n = 0;
    for (int i = 0; i < PD_CTR_BOX_SLOTS; i++) n += pd_ctr_mon(s, PD_AT_BOX(box, i), &m);
    return n;
}

bool pd_ctr_is_own(const struct pd_ctr_save* s, const struct pd_ctr_mon* m) {
    char a[PD_CTR_NAME], b[PD_CTR_NAME];
    pd_ctr_trainer(s, a, sizeof a), pd_ctm_ot(m, b, sizeof b);
    return ot_id(m) == u32(trainer(s)) && !strcmp(a, b);
}

// --- the party and the PC ---

// Whether another party Pokémon than [except] can fight.
static bool others_fight(const struct pd_ctr_save* s, int except) {
    struct pd_ctr_mon m;
    for (int i = 0; i < pd_ctr_party_count(s); i++)
        if (i != except && pd_ctr_mon(s, PD_AT_PARTY(i), &m) && !pd_ctm_egg(&m) && !pd_ctm_bad(&m) && m.hp > 0) return true;
    return false;
}

// [record] as party slot [index]: no status, its level and stats, full HP; [keep] keeps a party Pokémon's own.
static void write_party(struct pd_ctr_save* s, int index, const uint8_t* record, const uint8_t* keep) {
    struct pd_ctr_mon m;
    uint8_t ext[EXT] = { 0 }, rec[PD_CTR_RECORD];
    memcpy(rec, record, sizeof rec);
    pd_ctm_read(rec, &m);
    if (keep) pd_ds_crypt(keep + PD_CTR_RECORD, EXT, u32(keep), ext);
    const int level = level_for(s->cart, pd_ctm_species(&m), pd_ctm_exp(&m));
    const int hp = (int) u16(ext + 8), oldMax = (int) u16(ext + 0x0A);
    int stats[6];
    stats_at(s->cart, &m, level, stats);
    ext[4] = (uint8_t) level;
    int now = !keep || (!hp && !oldMax) ? stats[0] : !hp ? 0 : hp + stats[0] - oldMax;
    if (hp && keep) now = now < 1 ? 1 : least(now, stats[0]);
    put16(ext + 8, (unsigned) now);
    for (int i = 0; i < 6; i++) put16(ext + 0x0A + i * 2, (unsigned) stats[i]);
    uint8_t* p = s->d + party_off(s, index);
    memcpy(p, rec, sizeof rec);
    pd_ds_crypt(ext, EXT, u32(rec), p + PD_CTR_RECORD);
}

static void remove_party(struct pd_ctr_save* s, int index) {
    const int count = pd_ctr_party_count(s);
    static const uint8_t NOTHING[EXT];
    memmove(s->d + party_off(s, index), s->d + party_off(s, index + 1), (size_t) (count - 1 - index) * PD_CTR_PARTY_RECORD);
    uint8_t* last = s->d + party_off(s, count - 1);
    empty_record(last);
    pd_ds_crypt(NOTHING, EXT, 0, last + PD_CTR_RECORD);
    s->d[count_at(s)] = (uint8_t) (count - 1);
}

const char* pd_ctr_move(struct pd_ctr_save* s, int from, int to) {
    struct pd_ctr_mon a, b;
    if (from == to) return NULL;
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    if ((!box_place(s, to) && !PD_AT_IS_PARTY(to)) || !pd_ctr_mon(s, from, &a)) return NOBODY;
    const bool has = pd_ctr_mon(s, to, &b);
    uint8_t ra[PD_CTR_PARTY_RECORD], rb[PD_CTR_PARTY_RECORD];
    if (PD_AT_IS_PARTY(from) && PD_AT_IS_PARTY(to)) {
        const int i = PD_AT_PARTY_INDEX(from), j = least(PD_AT_PARTY_INDEX(to), pd_ctr_party_count(s) - 1);
        if (i == j) return NULL;
        memcpy(ra, s->d + party_off(s, i), sizeof ra);
        memcpy(s->d + party_off(s, i), s->d + party_off(s, j), sizeof ra);
        memcpy(s->d + party_off(s, j), ra, sizeof ra);
        return NULL;
    }
    if ((box_place(s, from) && pd_ctm_bad(&a)) || (box_place(s, to) && has && pd_ctm_bad(&b))) return "A Bad Egg stays where it is";
    if (box_place(s, from) && box_place(s, to)) {
        memcpy(ra, box_record(s, from), PD_CTR_RECORD);
        memcpy(box_record(s, from), box_record(s, to), PD_CTR_RECORD);
        memcpy(box_record(s, to), ra, PD_CTR_RECORD);
        return NULL;
    }
    if (box_place(s, from)) {
        const int count = pd_ctr_party_count(s), i = PD_AT_PARTY_INDEX(to);
        memcpy(ra, box_record(s, from), PD_CTR_RECORD);
        if (i >= count) {
            if (count >= 6) return "Your party is full";
            write_party(s, count, ra, NULL);
            s->d[count_at(s)] = (uint8_t) (count + 1);
            empty_record(box_record(s, from));
            return NULL;
        }
        if (pd_ctm_egg(&a) && !others_fight(s, i)) return LAST_ONE;
        memcpy(rb, s->d + party_off(s, i), PD_CTR_RECORD);
        write_party(s, i, ra, NULL);
        memcpy(box_record(s, from), rb, PD_CTR_RECORD);
        return NULL;
    }
    const int i = PD_AT_PARTY_INDEX(from);
    if ((!has || pd_ctm_egg(&b)) && !others_fight(s, i)) return LAST_ONE;
    memcpy(ra, s->d + party_off(s, i), PD_CTR_RECORD);
    if (has) write_party(s, i, box_record(s, to), NULL);
    else remove_party(s, i);
    memcpy(box_record(s, to), ra, PD_CTR_RECORD);
    return NULL;
}

const char* pd_ctr_release(struct pd_ctr_save* s, int at) {
    struct pd_ctr_mon m;
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    if (PD_AT_IS_PARTY(at)) return "Only a Pokémon in a box can be released";
    if (!pd_ctr_mon(s, at, &m)) return NOBODY;
    if (pd_ctm_bad(&m)) return "A Bad Egg stays where it is";
    if (pd_ctm_egg(&m)) return "An egg can't be released";
    empty_record(box_record(s, at));
    return NULL;
}

struct sorted { uint8_t raw[PD_CTR_RECORD]; int group, species, level, was; char name[PD_CTR_NAME]; };
static int sort_by;
static int compare(const void* pa, const void* pb) {
    const struct sorted *a = pa, *b = pb;
    if (a->group != b->group) return a->group - b->group; // Eggs after the rest, Bad Eggs last and as they were
    int d = 0;
    if (a->group < 2) {
        if (sort_by == 0) d = a->species != b->species ? a->species - b->species : b->level - a->level;
        else if (sort_by == 1) d = a->level != b->level ? b->level - a->level : a->species - b->species;
        else d = strcmp(a->name, b->name);
    }
    return d ? d : a->was - b->was;
}
void pd_ctr_sort_box(struct pd_ctr_save* s, int box, int by) {
    if (!pd_ctr_writable(s) || box < 0 || box >= s->l->boxCount) return;
    struct sorted all[PD_CTR_BOX_SLOTS];
    struct pd_ctr_mon m;
    int n = 0;
    for (int i = 0; i < PD_CTR_BOX_SLOTS; i++) {
        if (!pd_ctr_mon(s, PD_AT_BOX(box, i), &m)) continue;
        struct sorted* o = &all[n++];
        memcpy(o->raw, m.raw, sizeof o->raw);
        o->group = pd_ctm_bad(&m) ? 2 : pd_ctm_egg(&m), o->species = pd_ctm_species(&m), o->level = pd_ctm_level(s->cart, &m), o->was = i;
        pd_ctm_nickname(&m, o->name, sizeof o->name);
        const char* own = pd_ctr_species_name(s->cart, o->species);
        if (o->group == 1) o->name[0] = 0; // Eggs all have one name
        else if (!o->name[0] && own) snprintf(o->name, sizeof o->name, "%s", own);
    }
    sort_by = by;
    qsort(all, (size_t) n, sizeof *all, compare);
    for (int i = 0; i < PD_CTR_BOX_SLOTS; i++) {
        if (i < n) memcpy(box_record(s, PD_AT_BOX(box, i)), all[i].raw, PD_CTR_RECORD);
        else empty_record(box_record(s, PD_AT_BOX(box, i)));
    }
}

const char* pd_ctr_rename_box(struct pd_ctr_save* s, int box, const char* utf8) {
    unsigned u[14];
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    if (box < 0 || box >= s->l->boxCount) return "No such box";
    int n = name_units(utf8, u, 14);
    if (n == -1) return "The games can't write that name.";
    if (n < 0 || all_space(u, n)) return "That name doesn't fit";
    put_units(s->d + s->l->boxNames + BOX_NAME_BYTES * box, u, n, BOX_NAME_BYTES / 2);
    return NULL;
}

// --- a Pokémon's page ---

static const char* page_mon(const struct pd_ctr_save* s, int at, struct pd_ctr_mon* m) {
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    if (!pd_ctr_mon(s, at, m)) return NOBODY;
    if (pd_ctm_bad(m)) return "Eggs and Bad Eggs aren't edited";
    return pd_ctm_egg(m) ? "An egg isn't edited: it hatches first." : NULL;
}
const char* pd_ctr_editable(const struct pd_ctr_save* s, int at) {
    struct pd_ctr_mon m;
    return page_mon(s, at, &m);
}
// [m]'s fields, changed, back in its place.
static const char* put_back(struct pd_ctr_save* s, int at, struct pd_ctr_mon* m) {
    uint8_t record[PD_CTR_RECORD], keep[PD_CTR_PARTY_RECORD];
    encode(m->plain, record);
    if (!PD_AT_IS_PARTY(at)) memcpy(box_record(s, at), record, sizeof record);
    else {
        const int i = PD_AT_PARTY_INDEX(at);
        memcpy(keep, s->d + party_off(s, i), sizeof keep);
        write_party(s, i, record, keep);
    }
    return NULL;
}

static bool same_mon(const struct pd_ctr_mon* a, const struct pd_ctr_mon* b) {
    return u32(a->plain) == u32(b->plain) && pd_ctm_personality(a) == pd_ctm_personality(b) && ot_id(a) == ot_id(b) &&
           (pd_ctm_species(a) == SHEDINJA) == (pd_ctm_species(b) == SHEDINJA);
}
int pd_ctr_level_as_read(const struct pd_ctr_save* s, int at) {
    struct pd_ctr_mon m, o;
    if (!pd_ctr_mon(s, at, &m)) return 1;
    struct pd_ctr_save was = *s;
    was.d = s->read;
    const int places = s->l->boxCount * PD_CTR_BOX_SLOTS;
    for (int i = -6; i < places; i++)
        if (pd_ctr_mon(&was, i < 0 ? PD_AT_PARTY(i + 6) : i, &o) && same_mon(&o, &m)) return level_for(s->cart, pd_ctm_species(&o), pd_ctm_exp(&o));
    return level_for(s->cart, pd_ctm_species(&m), pd_ctm_exp(&m));
}

const char* pd_ctr_set_level(struct pd_ctr_save* s, int at, int level) {
    struct pd_ctr_mon m;
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    if (level < pd_ctr_level_as_read(s, at) || level > 100) return NOT_ONE;
    put32(m.plain + 0x10, pd_ctr_exp_for(s->cart, pd_ctm_species(&m), level));
    return put_back(s, at, &m);
}
const char* pd_ctr_set_ivs(struct pd_ctr_save* s, int at, const int ivs[6]) {
    struct pd_ctr_mon m;
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    uint32_t w = u32(m.plain + 0x74) & 0xC0000000u;
    for (int i = 0; i < 6; i++) {
        if (ivs[i] < 0 || ivs[i] > 31) return NOT_ONE;
        w |= (uint32_t) ivs[i] << (i * 5);
    }
    put32(m.plain + 0x74, w);
    return put_back(s, at, &m);
}
const char* pd_ctr_set_evs(struct pd_ctr_save* s, int at, const int evs[6]) {
    struct pd_ctr_mon m;
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    int sum = 0;
    for (int i = 0; i < 6; i++) {
        if (evs[i] < 0 || evs[i] > PD_CTR_EV_MAX) return NOT_ONE;
        sum += evs[i];
    }
    if (sum > 510) return NOT_ONE;
    for (int i = 0; i < 6; i++) m.plain[0x1E + i] = (uint8_t) evs[i];
    return put_back(s, at, &m);
}
const char* pd_ctr_set_friendship(struct pd_ctr_save* s, int at, int value) {
    struct pd_ctr_mon m;
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    if (value < 0 || value > 255) return NOT_ONE;
    m.plain[with_handler(&m) ? 0xA2 : 0xCA] = (uint8_t) value;
    return put_back(s, at, &m);
}

static int nickname_most(const struct pd_ctr_mon* m) {
    const int l = language(m);
    return l == 1 || (l >= 8 && l <= 10) ? 6 : 12; // Japanese, Korean and the two Chinese
}
int pd_ctr_nickname_max(const struct pd_ctr_save* s, int at) {
    struct pd_ctr_mon m;
    return pd_ctr_mon(s, at, &m) ? nickname_most(&m) : 12;
}
static void set_nicknamed(struct pd_ctr_mon* m, bool on) { put32(m->plain + 0x74, (u32(m->plain + 0x74) & 0x7FFFFFFFu) | (uint32_t) on << 31); }
const char* pd_ctr_set_nickname(struct pd_ctr_save* s, int at, const char* utf8) {
    struct pd_ctr_mon m;
    unsigned u[12];
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    if (!pd_ctr_is_own(s, &m)) return "Only the trainer who caught it can rename it";
    int n = name_units(utf8, u, 12);
    if (n == -1) return "The games can't write that name.";
    if (n < 0 || n > nickname_most(&m) || all_space(u, n)) return "That name doesn't fit";
    const char* own = pd_ctr_species_name(s->cart, pd_ctm_species(&m));
    put_units(m.plain + 0x40, u, n, 13);
    set_nicknamed(&m, !own || strcmp(utf8, own));
    return put_back(s, at, &m);
}

// xorshift32: any spread will do, it only has to find a personality that fits.
static uint32_t rng_state = 0x9E3779B9u;
static uint32_t rng(void) {
    rng_state ^= rng_state << 13;
    rng_state ^= rng_state >> 17;
    return rng_state ^= rng_state << 5;
}
static void stir(const struct pd_ctr_mon* m) { rng_state = (rng_state ^ u32(m->plain) ^ pd_ctm_exp(m)) | 1; }
static uint32_t personality_for(uint32_t ot, bool shiny) {
    const uint32_t ids = (ot >> 16 ^ ot) & 0xFFFF;
    for (;;) {
        const uint32_t low = rng() >> 16, high = shiny ? ids ^ low ^ (rng() >> 28) : rng() >> 16;
        const uint32_t p = high << 16 | low;
        if (p && shiny_of(p, ot) == shiny) return p;
    }
}

const char* pd_ctr_reroll(struct pd_ctr_save* s, int at, int nature, int shiny, int gender, int ability) {
    struct pd_ctr_mon m;
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    int own[2];
    const int sp = pd_ctm_species(&m), count = pd_ctr_abilities(s->cart, sp, pd_ctm_form(&m), own);
    if (nature > 24 || ability >= count) return NOT_ONE;
    const bool newNature = nature >= 0 && nature != pd_ctm_nature(&m), newGender = gender >= 0 && gender != pd_ctm_gender(&m);
    const bool newShiny = shiny >= 0 && (shiny != 0) != pd_ctm_shiny(&m), newAbility = ability >= 0 && own[ability] != pd_ctm_ability(&m);
    if (!newNature && !newGender && !newShiny && !newAbility) return NULL;
    if (pd_ctm_from_older_game(&m)) return "It came from an older game, where these can't change";
    if (newGender && (gender > 1 || !pd_ctr_both_genders(s->cart, sp))) return "No Pokémon like that can exist";
    if (newAbility && (pd_ctm_hidden(&m) || !own[ability])) return "No Pokémon like that can exist";
    if (newNature) m.plain[0x1C] = (uint8_t) nature;
    if (newGender) {
        m.plain[0x1D] = (uint8_t) ((m.plain[0x1D] & 0xF9) | gender << 1);
        if (sp == MEOWSTIC) m.plain[0x1D] = (uint8_t) ((m.plain[0x1D] & 7) | gender << 3); // its two forms are its genders
    }
    if (newAbility) {
        m.plain[0x14] = (uint8_t) own[ability];
        m.plain[0x15] = (uint8_t) ((m.plain[0x15] & 0xF8) | (ability + 1));
    }
    stir(&m);
    if (newShiny) put32(m.plain + 0x18, personality_for(ot_id(&m), shiny != 0));
    return put_back(s, at, &m);
}

static void add_move(uint8_t* bits, int move) {
    if (move > 0 && move < PD_CTR_MOVES) bits[move / 8] |= (uint8_t) (1 << (move % 8));
}
int pd_ctr_learnable(const struct pd_ctr_save* s, int at, uint8_t out[PD_CTR_MOVES / 8]) {
    const struct pd_ctr_cart* c = s->cart;
    struct pd_ctr_mon m;
    memset(out, 0, PD_CTR_MOVES / 8);
    if (!pd_ctr_mon(s, at, &m)) return 0;
    const int level = pd_ctm_level(c, &m);
    if (pd_ctm_species(&m) == SMEARGLE) {
        for (int i = 1; i < c->movePps; i++) if (i != STRUGGLE && c->pp[i]) add_move(out, i);
    } else {
        int r = pd_ctr_record_of(c, pd_ctm_species(&m), pd_ctm_form(&m));
        for (int k = 0; k < 4 && r > 0 && r < c->records; k++, r = c->before[r]) {
            for (uint32_t i = c->levelAt[r]; i < c->levelAt[r + 1]; i++) if (c->levelUp[i].level <= level) add_move(out, c->levelUp[i].move);
            for (int i = 0; i < c->machines && i < 128; i++) if (c->personal[r].machines[i / 8] >> (i % 8) & 1) add_move(out, c->machineMoves[i]);
        }
    }
    for (int i = 0; i < 4; i++) add_move(out, relearn(&m, i));
    int n = 0;
    for (int i = 0; i < PD_CTR_MOVES; i++) n += out[i / 8] >> (i % 8) & 1;
    return n;
}

const char* pd_ctr_set_moves(struct pd_ctr_save* s, int at, const int* moves, int n) {
    struct pd_ctr_mon m;
    uint8_t learn[PD_CTR_MOVES / 8], pp[4] = { 0 }, ups[4] = { 0 };
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    if (n < 1 || n > 4) return "A Pokémon knows 1 to 4 moves";
    pd_ctr_learnable(s, at, learn);
    for (int i = 0; i < n; i++) {
        const int mv = moves[i];
        if (mv <= 0 || mv >= PD_CTR_MOVES || !pd_ctr_base_pp(s->cart, mv)) return "It can't learn that move";
        for (int k = 0; k < i; k++) if (moves[k] == mv) return "It knows that move already";
        int was = -1;
        for (int k = 3; k >= 0; k--) if (pd_ctm_move(&m, k) == mv) was = k;
        if (was < 0 && !(learn[mv / 8] >> (mv % 8) & 1)) return "It can't learn that move";
        pp[i] = was >= 0 ? m.plain[0x62 + was] : (uint8_t) pd_ctr_base_pp(s->cart, mv);
        ups[i] = was >= 0 ? m.plain[0x66 + was] & 3 : 0;
    }
    for (int i = 0; i < 4; i++) put16(m.plain + 0x5A + i * 2, i < n ? (unsigned) moves[i] : 0);
    memcpy(m.plain + 0x62, pp, 4), memcpy(m.plain + 0x66, ups, 4);
    return put_back(s, at, &m);
}

// --- the bag ---

// [cart]: the pocket's number in the cart's item records.
struct pocket { int off, slots, cart; };
static const struct pocket POCKETS[PD_CTR_KINDS][PD_CTR_POCKETS] = {
    { { 0x400, 400, 0 }, { 0xD68, 64, 1 }, { 0xBC0, 106, 2 }, { 0xE68, 72, 3 }, { 0xA40, 96, 4 } },
    { { 0x400, 400, 0 }, { 0xD70, 64, 1 }, { 0xBC0, 108, 2 }, { 0xE70, 72, 3 }, { 0xA40, 96, 4 } },
    { { 0x000, 430, 0 }, { 0xB48, 64, 1 }, { 0x998, 108, 2 }, { 0xC48, 72, 3 }, { 0x6B8, 184, 4 } },
    { { 0x000, 427, 0 }, { 0xB74, 60, 1 }, { 0x9C4, 108, 2 }, { 0xC64, 67, 3 }, { 0x6AC, 198, 4 } },
};
static const struct pocket* pocket(const struct pd_ctr_save* s, enum pd_ctr_pocket p) { return &POCKETS[s->l->kind][p]; }

struct stack { int item, count; };
static bool filled(const struct stack* k) { return k->item && k->count > 0; }
// Gen 6 keeps an item and its count in 16 bits each, Gen 7 in ten each of one word.
static struct stack slot_of(const struct pd_ctr_save* s, enum pd_ctr_pocket p, int i) {
    const uint32_t w = u32(s->d + pocket(s, p)->off + i * 4);
    return gen7(s->l) ? (struct stack) { (int) (w & 0x3FF), (int) (w >> 10 & 0x3FF) } : (struct stack) { (int) (w & 0xFFFF), (int) (w >> 16) };
}
static void put_slot(struct pd_ctr_save* s, enum pd_ctr_pocket p, int i, struct stack k) {
    uint8_t* at = s->d + pocket(s, p)->off + i * 4;
    put16(at, (unsigned) k.item), put16(at + 2, (unsigned) k.count);
}
static void compact(struct pd_ctr_save* s, enum pd_ctr_pocket p) {
    int n = 0;
    for (int i = 0; i < pocket(s, p)->slots; i++) {
        struct stack k = slot_of(s, p, i);
        if (filled(&k)) put_slot(s, p, n++, k);
    }
    for (; n < pocket(s, p)->slots; n++) put_slot(s, p, n, (struct stack) { 0, 0 });
}

int pd_ctr_slots(const struct pd_ctr_save* s, enum pd_ctr_pocket p) { return pocket(s, p)->slots; }
int pd_ctr_stacks(const struct pd_ctr_save* s, enum pd_ctr_pocket p, int* items, int* counts, int max) {
    int n = 0;
    for (int i = 0; i < pocket(s, p)->slots && n < max; i++) {
        struct stack k = slot_of(s, p, i);
        if (filled(&k)) items[n] = k.item, counts[n++] = k.count;
    }
    return n;
}
static bool is_hm(int item) { return (item >= 420 && item <= 427) || item == 737; }
int pd_ctr_stack_most(enum pd_ctr_pocket p, int item) { return p == PD_CTR_KEY || is_hm(item) ? 0 : p == PD_CTR_TMHM ? 1 : 999; }

int pd_ctr_holdable(const struct pd_ctr_save* s, uint16_t* out, int max) {
    static const enum pd_ctr_pocket HELD[] = { PD_CTR_ITEMS, PD_CTR_MEDICINE, PD_CTR_BERRIES };
    int n = 0;
    for (int h = 0; h < 3; h++)
        for (int i = 0; i < pocket(s, HELD[h])->slots && n < max; i++) {
            struct stack k = slot_of(s, HELD[h], i);
            bool have = !filled(&k);
            for (int j = 0; j < n && !have; j++) have = out[j] == k.item;
            if (!have) out[n++] = (uint16_t) k.item;
        }
    return n;
}

static bool take_one(struct pd_ctr_save* s, int item) {
    static const enum pd_ctr_pocket HELD[] = { PD_CTR_ITEMS, PD_CTR_MEDICINE, PD_CTR_BERRIES };
    for (int h = 0; h < 3; h++)
        for (int i = 0; i < pocket(s, HELD[h])->slots; i++) {
            struct stack k = slot_of(s, HELD[h], i);
            if (k.item != item || k.count <= 0) continue;
            put_slot(s, HELD[h], i, (struct stack) { --k.count ? k.item : 0, k.count });
            if (!k.count) compact(s, HELD[h]);
            return true;
        }
    return false;
}
static bool add_one(struct pd_ctr_save* s, int item) {
    const int cart = pocket_of(s->cart, item);
    for (int p = 0; p < PD_CTR_POCKETS; p++) {
        if (cart < 0 || pocket(s, p)->cart != cart) continue;
        int gap = -1;
        for (int i = 0; i < pocket(s, p)->slots; i++) {
            struct stack k = slot_of(s, p, i);
            if (!filled(&k)) gap = gap < 0 ? i : gap;
            else if (k.item == item) {
                if (k.count >= (p == PD_CTR_TMHM || p == PD_CTR_KEY ? 1 : 999)) return false;
                put_slot(s, p, i, (struct stack) { item, k.count + 1 });
                return true;
            }
        }
        if (gap >= 0) put_slot(s, p, gap, (struct stack) { item, 1 });
        return gap >= 0;
    }
    return false;
}

const char* pd_ctr_set_item(struct pd_ctr_save* s, int at, int item) {
    struct pd_ctr_mon m;
    const char* why = page_mon(s, at, &m);
    if (why) return why;
    const int was = pd_ctm_item(&m);
    if (item == was) return NULL;
    void* before = pd_ctr_keep(s);
    if (!before) return NO_MEMORY;
    if (item && (item < 0 || !take_one(s, item))) why = "The bag doesn't have it";
    else if (was && !add_one(s, was)) why = "The bag has no room for it";
    pd_ctr_restore(s, before, why != NULL);
    if (why) return why;
    put16(m.plain + 0x0A, (unsigned) item);
    return put_back(s, at, &m);
}

const char* pd_ctr_set_count(struct pd_ctr_save* s, enum pd_ctr_pocket p, int index, int count) {
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    for (int i = 0, n = 0; i < pocket(s, p)->slots; i++) {
        struct stack k = slot_of(s, p, i);
        if (!filled(&k) || n++ != index) continue;
        const int most = pd_ctr_stack_most(p, k.item);
        if (!most) return "That item stays in the bag";
        if (count < 0 || count > most) return NOT_ONE;
        put_slot(s, p, i, (struct stack) { count ? k.item : 0, count });
        if (!count) compact(s, p);
        return NULL;
    }
    return "The bag doesn't have it";
}

static bool can_add(const struct pd_ctr_save* s, enum pd_ctr_pocket p, int item) {
    return p != PD_CTR_KEY && pd_ctr_writable(s) && item > 0 && item < s->cart->items.count && pocket_of(s->cart, item) == pocket(s, p)->cart && !is_hm(item) &&
           item != PRETTY_WING && (p != PD_CTR_TMHM || pd_ctr_machine_move(s->cart, item));
}
int pd_ctr_addable(const struct pd_ctr_save* s, enum pd_ctr_pocket p, uint16_t* out, int max) {
    int n = 0;
    for (int i = 1; i < s->cart->items.count && n < max; i++) if (can_add(s, p, i)) out[n++] = (uint16_t) i;
    return n;
}
const char* pd_ctr_add(struct pd_ctr_save* s, enum pd_ctr_pocket p, int item, int count) {
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    if (!can_add(s, p, item) || count < 1 || count > pd_ctr_stack_most(p, item)) return NOT_ONE;
    int gap = -1;
    for (int i = 0; i < pocket(s, p)->slots; i++) {
        struct stack k = slot_of(s, p, i);
        if (!filled(&k)) gap = gap < 0 ? i : gap;
        else if (k.item == item) return "It's in the bag already.";
    }
    if (gap < 0) return "The pocket is full";
    put_slot(s, p, gap, (struct stack) { item, count });
    return NULL;
}

long pd_ctr_money(const struct pd_ctr_save* s) { return (long) u32(s->d + s->l->money); }
const char* pd_ctr_set_money(struct pd_ctr_save* s, long money) {
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    if (money < 0 || money > PD_CTR_MONEY) return NOT_ONE;
    put32(s->d + s->l->money, (uint32_t) money);
    return NULL;
}

// --- the Pokédex: caught, seen by gender and shininess (four rows), shown (four), forms (four), then a bit a language ---

static bool bit(const struct pd_ctr_save* s, int off, int n) { return s->d[off + (n >> 3)] >> (n & 7) & 1; }
static void set_bit(struct pd_ctr_save* s, int off, int n) { s->d[off + (n >> 3)] |= (uint8_t) (1 << (n & 7)); }
static int seen_row(const struct pd_ctr_save* s, int r) { return s->l->dex + (gen7(s->l) ? 0xF0 + r * 0x8C : 0x68 + r * 0x60); }
static int languages_at(const struct pd_ctr_save* s) { return s->l->dex + (s->l->kind == PD_CTR_XY ? 0x3C8 : 0x400); }
static int form_row(const struct pd_ctr_save* s, int r) { return seen_row(s, 8) + r * ((languages_at(s) - seen_row(s, 8)) / 4); }

bool pd_ctr_seen(const struct pd_ctr_save* s, int species) {
    if (species < 1 || species > s->l->lastSpecies) return false;
    for (int r = 0; r < 4; r++) if (bit(s, seen_row(s, r), species - 1)) return true;
    return false;
}
bool pd_ctr_caught(const struct pd_ctr_save* s, int species) {
    return species >= 1 && species <= s->l->lastSpecies && bit(s, s->l->dex + s->l->dexOwned, species - 1);
}
void pd_ctr_dex(const struct pd_ctr_save* s, int* seen, int* caught, int* total) {
    *seen = *caught = 0, *total = s->l->lastSpecies;
    for (int sp = 1; sp <= *total; sp++) *caught += pd_ctr_caught(s, sp), *seen += pd_ctr_seen(s, sp) || pd_ctr_caught(s, sp);
}

// As the games keep it: a species with several forms has the one met marked, and one of them shown; Omega Ruby and Alpha
// Sapphire count the meetings the DexNav shows, one at least for any species seen. [form] and [lang] -1 = not known / not caught.
static void mark(struct pd_ctr_save* s, int species, int region, int lang, int form) {
    const int n = species - 1;
    set_bit(s, seen_row(s, region), n);
    bool shown = false;
    for (int r = 0; r < 4; r++) shown |= bit(s, seen_row(s, 4 + r), n);
    if (!shown) set_bit(s, seen_row(s, 4 + region), n);
    int first = 0;
    const int forms = dex_forms(s->cart, species, &first), shiny = region >> 1;
    if (forms) {
        int met = -1, displayed = 0;
        for (int i = first; i < first + forms; i++) {
            if (met < 0 && (bit(s, form_row(s, 0), i) || bit(s, form_row(s, 1), i))) met = i;
            displayed |= bit(s, form_row(s, 2), i) || bit(s, form_row(s, 3), i);
        }
        const bool none = met < 0;
        const int now = form >= 0 && form < forms ? first + form : none ? first : met;
        if (form >= 0 || none) set_bit(s, form_row(s, shiny), now);
        if (!displayed) set_bit(s, form_row(s, 2 + shiny), now);
    }
    if (s->l->kind == PD_CTR_ORAS) {
        uint8_t* met = s->d + s->l->dex + DEXNAV + n * 2;
        if (!u16(met)) put16(met, 1);
    }
    if (lang < 0) return;
    set_bit(s, s->l->dex + s->l->dexOwned, n);
    const int tongue = lang >= 1 && lang <= 5 ? lang - 1 : lang == 7 ? 5 : lang == 8 ? 6 : -1;
    if (tongue >= 0) set_bit(s, languages_at(s), n * 7 + tongue);
}
static void register_caught(struct pd_ctr_save* s, const struct pd_ctr_mon* m) {
    const int sp = pd_ctm_species(m);
    if (sp < 1 || sp > s->l->lastSpecies || pd_ctm_egg(m)) return;
    mark(s, sp, (pd_ctm_shiny(m) ? 2 : 0) | (pd_ctm_gender(m) == 1), language(m), pd_ctm_form(m));
}

const char* pd_ctr_register_owned(struct pd_ctr_save* s, int* marked) {
    int before, after, seen, total;
    *marked = 0;
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    pd_ctr_dex(s, &seen, &before, &total);
    for (int i = -6; i < s->l->boxCount * PD_CTR_BOX_SLOTS; i++) {
        struct pd_ctr_mon m;
        if (pd_ctr_mon(s, i < 0 ? PD_AT_PARTY(i + 6) : i, &m) && !pd_ctm_bad(&m)) register_caught(s, &m);
    }
    pd_ctr_dex(s, &seen, &after, &total);
    *marked = after - before;
    return NULL;
}
const char* pd_ctr_mark_all(struct pd_ctr_save* s, bool caught) {
    if (!pd_ctr_writable(s)) return LOOK_ONLY;
    for (int sp = 1; sp <= s->l->lastSpecies; sp++) {
        if (pd_ctr_caught(s, sp) || (!caught && pd_ctr_seen(s, sp))) continue;
        int as = pd_ctr_gender_ratio(s->cart, sp) == 254;
        for (int r = 3; r >= 0; r--) if (bit(s, seen_row(s, r), sp - 1)) as = r;
        mark(s, sp, as, caught ? pd_ctr_language(s) : -1, -1);
    }
    return NULL;
}

// --- trades ---

const char* pd_ctr_link_blocker(const struct pd_ctr_side* a, const struct pd_ctr_side* b) {
    return pd_ctr_writable(a->s) && pd_ctr_writable(b->s) ? NULL : LOOK_ONLY;
}

const char* pd_ctr_blocker(const struct pd_ctr_mon* m, const struct pd_ctr_side* to, char* buf, size_t len) {
    const struct pd_ctr_cart* c = to->s->cart;
    if (pd_ctm_empty(m)) return NULL;
    if (pd_ctm_bad(m)) return "A Bad Egg can't be traded";
    if (!has_item(c, pd_ctm_item(m))) return pd_trf(buf, len, "{0} doesn't have the item it holds", to->label, NULL, NULL, NULL);
    for (int i = 0; i < 4; i++) {
        const int a = pd_ctm_move(m, i), b = relearn(m, i);
        if ((a && !pd_ctr_base_pp(c, a)) || (b && !pd_ctr_base_pp(c, b))) return pd_trf(buf, len, "{0} doesn't have one of its moves", to->label, NULL, NULL, NULL);
    }
    if (!pd_ctr_species_name(c, pd_ctm_species(m)) || !has_form(c, pd_ctm_species(m), pd_ctm_form(m)) || blank(pd_ctr_ability_name(c, pd_ctm_ability(m))))
        return pd_trf(buf, len, "{0} doesn't have this Pokémon's form", to->label, NULL, NULL, NULL);
    return NULL;
}

const char* pd_ctr_party_blocker(const struct pd_ctr_side* side, int at, char* buf, size_t len) {
    struct pd_ctr_mon m;
    if (!PD_AT_IS_PARTY(at)) return NULL;
    for (int i = 0; i < pd_ctr_party_count(side->s); i++)
        if (i != PD_AT_PARTY_INDEX(at) && pd_ctr_mon(side->s, PD_AT_PARTY(i), &m) && !pd_ctm_egg(&m) && !pd_ctm_bad(&m)) return NULL;
    return pd_trf(buf, len, "That's {0}'s last Pokémon that isn't an egg: it stays in the party", side->label, NULL, NULL, NULL);
}

static const struct pd_ctr_evolution* evolves(const struct pd_ctr_cart* c, const struct pd_ctr_mon* m, int partner) {
    if (pd_ctm_empty(m) || pd_ctm_bad(m) || pd_ctm_egg(m) || pd_ctm_item(m) == EVERSTONE) return NULL;
    const int r = pd_ctr_record_of(c, pd_ctm_species(m), pd_ctm_form(m));
    for (uint32_t i = r < c->records ? c->evoAt[r] : 0; r < c->records && i < c->evoAt[r + 1]; i++) {
        const struct pd_ctr_evolution* e = &c->evolutions[i];
        if (e->method == 5 || (e->method == 6 && e->argument == pd_ctm_item(m)) || (e->method == 7 && partner && e->argument == partner)) return e;
    }
    return NULL;
}
int pd_ctr_trade_evolution(const struct pd_ctr_side* to, const struct pd_ctr_mon* m, int partner) {
    const struct pd_ctr_evolution* e = evolves(to->s->cart, m, partner);
    return e ? e->species : 0;
}

// A trade's mark, as the traded Pokémon of real saves have it: back with its first trainer, that one has it again; with
// another, that one's name, gender and place, the species' first friendship, no affection, and the memory of being traded
// with a feeling at random. The one it was with already keeps what's there.
static void hand_over(const struct pd_ctr_save* s, struct pd_ctr_mon* m) {
    static const uint8_t FEELINGS[] = { 0, 2, 3, 4, 5, 6, 7, 8, 9, 11, 14, 15, 18 }; // all that 130 link-traded ones have
    char name[PD_CTR_NAME], ot[PD_CTR_NAME], handler[PD_CTR_NAME];
    const uint8_t* t = trainer(s);
    uint8_t* n = m->plain;
    pd_ctr_trainer(s, name, sizeof name), pd_ctm_ot(m, ot, sizeof ot);
    if (ot_id(m) == u32(t) && !strcmp(ot, name) && ot_female(m) == female(s)) {
        n[0x93] = 0;
        return;
    }
    n[0x93] = 1;
    pd_ctr_text(n + 0x78, 13, handler, sizeof handler);
    if (!strcmp(handler, name) && (n[0x92] == 1) == female(s)) return;
    bool ended = false;
    for (int i = 0; i < 13; i++) {
        const unsigned u = i < 12 && !ended ? u16(t + s->l->nameAt + i * 2) : 0;
        ended |= !u;
        put16(n + 0x78 + i * 2, u == '\'' ? 0x2019 : u);
    }
    n[0x92] = female(s);
    const uint8_t region = t[0x26], country = t[0x27];
    if (country && (n[0x94] != region || n[0x95] != country)) {
        memmove(n + 0x96, n + 0x94, 8);
        n[0x94] = region, n[0x95] = country;
    }
    const struct pd_ctr_personal* p = personal(s->cart, pd_ctm_species(m), pd_ctm_form(m));
    n[0xA2] = p ? p->friendship : 70;
    stir(m);
    n[0xA3] = 0;
    n[0xA4] = 1;
    n[0xA5] = 4; // "it was traded"
    n[0xA6] = FEELINGS[rng() % sizeof FEELINGS];
    put16(n + 0xA8, 9); // where that memory is set
}

// [from]'s record as it lands in [to] (whose Pokédex is told); the evolved one keeps which of its species' abilities it has.
static void arrive(const struct pd_ctr_mon* from, struct pd_ctr_side* to, bool evolve, int partner, uint8_t out[PD_CTR_RECORD]) {
    const struct pd_ctr_cart* c = to->s->cart;
    struct pd_ctr_mon m = *from;
    m.party = false;
    if (!pd_ctm_egg(&m)) {
        hand_over(to->s, &m);
        register_caught(to->s, &m);
    }
    const struct pd_ctr_evolution* e = evolve ? evolves(c, &m, partner) : NULL;
    if (e) {
        const int form = e->form >= 0 ? e->form : pd_ctm_form(&m);
        int own[2];
        const int count = pd_ctr_abilities(c, e->species, form, own), num = ability_num(&m), hidden = pd_ctr_hidden_ability(c, e->species, form);
        const char* name = pd_ctr_species_name(c, e->species);
        unsigned u[12];
        m.plain[0x14] = (uint8_t) (pd_ctm_hidden(&m) ? (hidden ? hidden : own[0]) : own[num < count ? num : 0]);
        put16(m.plain + 8, e->species);
        m.plain[0x1D] = (uint8_t) ((m.plain[0x1D] & 7) | form << 3);
        if (e->method == 6) put16(m.plain + 0x0A, 0);
        const int n = name ? units_of(name, u, 12) : -1;
        if (!(u32(m.plain + 0x74) >> 31) && n >= 0) put_units(m.plain + 0x40, u, n, 13);
        register_caught(to->s, &m);
    }
    encode(m.plain, out);
}

static void put_incoming(struct pd_ctr_save* s, int at, const uint8_t* record, const uint8_t* keep) {
    if (!PD_AT_IS_PARTY(at)) {
        memcpy(box_record(s, at), record, PD_CTR_RECORD);
        return;
    }
    const int count = pd_ctr_party_count(s), i = least(PD_AT_PARTY_INDEX(at), count);
    write_party(s, i, record, keep);
    if (i == count) s->d[count_at(s)] = (uint8_t) (count + 1);
}
static void take_out(struct pd_ctr_save* s, int at) {
    if (PD_AT_IS_PARTY(at)) remove_party(s, PD_AT_PARTY_INDEX(at));
    else empty_record(box_record(s, at));
}

const char* pd_ctr_trade_check(const struct pd_ctr_side* a, int atA, const struct pd_ctr_side* b, int atB, char* buf, size_t len) {
    const struct pd_ctr_side* side[2] = { a, b };
    const int at[2] = { atA, atB };
    struct pd_ctr_mon m[2];
    bool has[2];
    for (int i = 0; i < 2; i++) {
        if (!box_place(side[i]->s, at[i]) && !PD_AT_IS_PARTY(at[i])) return NOBODY;
        has[i] = pd_ctr_mon(side[i]->s, at[i], &m[i]);
    }
    if (!has[0] && !has[1]) return "Both places are empty.";
    const char* why = pd_ctr_link_blocker(a, b);
    for (int i = 0; i < 2 && !why; i++) {
        if (!has[i]) continue;
        why = pd_ctr_blocker(&m[i], side[1 - i], buf, len);
        // One that is swapped leaves nobody short, but the games ask for another that isn't an egg all the same.
        if (!why) why = pd_ctr_party_blocker(side[i], at[i], buf, len);
        if (!why && !has[1 - i] && PD_AT_IS_PARTY(at[1 - i]) && pd_ctr_party_count(side[1 - i]->s) >= 6)
            why = pd_trf(buf, len, "{0}'s party is full", side[1 - i]->label, NULL, NULL, NULL);
    }
    return why;
}

const char* pd_ctr_trade(struct pd_ctr_side* a, int atA, struct pd_ctr_side* b, int atB, bool evolve, char* buf, size_t len) {
    const char* why = pd_ctr_trade_check(a, atA, b, atB, buf, len);
    if (why) return why;
    struct pd_ctr_side* side[2] = { a, b };
    const int at[2] = { atA, atB };
    struct pd_ctr_mon m[2];
    uint8_t lands[2][PD_CTR_RECORD], keep[2][PD_CTR_PARTY_RECORD];
    bool has[2];
    for (int i = 0; i < 2; i++) {
        has[i] = pd_ctr_mon(side[i]->s, at[i], &m[i]);
        if (has[i] && PD_AT_IS_PARTY(at[i])) memcpy(keep[i], side[i]->s->d + party_off(side[i]->s, PD_AT_PARTY_INDEX(at[i])), PD_CTR_PARTY_RECORD);
    }
    for (int i = 0; i < 2; i++) {
        const struct pd_ctr_mon* o = &m[1 - i];
        const int partner = has[1 - i] && !pd_ctm_egg(o) && !pd_ctm_bad(o) ? pd_ctm_species(o) : 0;
        if (has[i]) arrive(&m[i], side[1 - i], evolve, partner, lands[i]);
    }
    for (int i = 0; i < 2; i++) if (has[i]) put_incoming(side[1 - i]->s, at[1 - i], lands[i], PD_AT_IS_PARTY(at[i]) ? keep[i] : NULL);
    for (int i = 0; i < 2; i++) if (!has[1 - i]) take_out(side[i]->s, at[i]);
    return NULL;
}

// The partner's first empty place, from the box its PC is on.
static int free_place(const struct pd_ctr_save* s) {
    struct pd_ctr_mon m;
    for (int k = 0; k < s->l->boxCount; k++) {
        const int box = (pd_ctr_current_box(s) + k) % s->l->boxCount;
        for (int i = 0; i < PD_CTR_BOX_SLOTS; i++) if (!pd_ctr_mon(s, PD_AT_BOX(box, i), &m)) return PD_AT_BOX(box, i);
    }
    return PD_AT_NONE;
}

const char* pd_ctr_trade_back_check(const struct pd_ctr_side* home, int at, const struct pd_ctr_side* partner, int* into, char* buf, size_t len) {
    struct pd_ctr_mon m;
    *into = 0;
    if (!pd_ctr_mon(home->s, at, &m)) return NOBODY;
    const char* why = pd_ctr_link_blocker(home, partner);
    if (!why) why = pd_ctr_blocker(&m, partner, buf, len);
    if (!why) why = pd_ctr_party_blocker(home, at, buf, len);
    if (why) return why;
    *into = pd_ctr_trade_evolution(partner, &m, 0);
    return !*into ? "It wouldn't evolve in the other game" : free_place(partner->s) == PD_AT_NONE ? "The other game's PC is full" : NULL;
}

const char* pd_ctr_trade_back(struct pd_ctr_side* home, int at, struct pd_ctr_side* partner, char* buf, size_t len) {
    int into;
    const char* why = pd_ctr_trade_back_check(home, at, partner, &into, buf, len);
    if (why) return why;
    void *a = pd_ctr_keep(home->s), *b = pd_ctr_keep(partner->s);
    if (!a || !b) why = NO_MEMORY;
    const int wait = free_place(partner->s);
    if (!why) why = pd_ctr_trade(home, at, partner, wait, true, buf, len);
    if (!why) {
        // A party one left a gap the party closed up: back at the end, then stepped up to its old place.
        const bool party = PD_AT_IS_PARTY(at);
        const int end = party ? pd_ctr_party_count(home->s) : 0;
        why = pd_ctr_trade(partner, wait, home, party ? PD_AT_PARTY(end) : at, false, buf, len);
        for (int i = end; party && !why && i > PD_AT_PARTY_INDEX(at); i--) why = pd_ctr_move(home->s, PD_AT_PARTY(i), PD_AT_PARTY(i - 1));
    }
    pd_ctr_restore(home->s, a, why != NULL);
    pd_ctr_restore(partner->s, b, why != NULL);
    return why;
}
