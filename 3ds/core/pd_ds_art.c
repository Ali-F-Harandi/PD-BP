#include "pd_ds_art.h"
#include "pd_ds_moves.h"

#include <stdlib.h>
#include <string.h>

#include "pd_ds_art_tables.h"
#include "pd_experience.h"


bool pd_ds_art_open(struct pd_ds_art* a, pd_nds_read_fn read, void* ctx, enum pd_ds_game game) {
    memset(a, 0, sizeof *a);
    memset(a->growth, 0xFF, sizeof a->growth);
    for (int i = 0; i < PD_DS_ICON_CACHE; i++) a->cache[i].key = -1;
    if (!pd_nds_open(&a->nds, read, ctx)) return false;
    a->game = game;
    a->gen5 = pd_ds_game_gen5(game);
    a->egg = a->gen5 ? 650 : 494;
    a->iconBase = 7;
    const char* iconPath;
    const char* msgPath;
    const char* personalPath;
    switch (game) {
    case PD_DS_HEARTGOLD:
    case PD_DS_SOULSILVER:
        msgPath = "/a/0/2/7";
        personalPath = "/a/0/0/2";
        iconPath = "/a/0/2/0";
        a->bankSpecies = 237;
        a->bankMoves = 750;
        a->bankItems = 222;
        a->bankPlaces = 279;
        a->placeOf = PD_DS_PLACE_HG;
        a->placeOfCount = PD_DS_PLACE_HG_N;
        a->palIdx = PD_DS_ICON_PAL_HG;
        break;
    case PD_DS_PLATINUM:
        msgPath = "/msgdata/pl_msg.narc";
        personalPath = "/poketool/personal/pl_personal.narc";
        iconPath = "/poketool/icongra/pl_poke_icon.narc";
        a->bankSpecies = 412;
        a->bankMoves = 647;
        a->bankItems = 392;
        a->bankPlaces = 433;
        a->placeOf = PD_DS_PLACE_PT;
        a->placeOfCount = PD_DS_PLACE_PT_N;
        a->palIdx = PD_DS_ICON_PAL_PT;
        break;
    case PD_DS_DIAMOND:
    case PD_DS_PEARL:
        msgPath = "/msgdata/msg.narc";
        personalPath = game == PD_DS_PEARL ? "/poketool/personal_pearl/personal.narc" : "/poketool/personal/personal.narc";
        iconPath = "/poketool/icongra/poke_icon.narc";
        a->bankSpecies = 362;
        a->bankMoves = 588;
        a->bankItems = 344;
        a->bankPlaces = 382;
        a->placeOf = PD_DS_PLACE_DP;
        a->placeOfCount = PD_DS_PLACE_DP_N;
        a->palIdx = PD_DS_ICON_PAL_PT;
        break;
    case PD_DS_BLACK:
    case PD_DS_WHITE:
    case PD_DS_BLACK2:
    case PD_DS_WHITE2: {
        bool bw2 = game == PD_DS_BLACK2 || game == PD_DS_WHITE2;
        msgPath = "/a/0/0/2";
        personalPath = "/a/0/1/6";
        iconPath = "/a/0/0/7";
        a->bankSpecies = bw2 ? 90 : 70;
        a->bankMoves = bw2 ? 403 : a->nds.header[0x0F] == 'J' ? 204 : 203;
        a->bankItems = bw2 ? 64 : 54;
        a->bankPlaces = bw2 ? 109 : 89;
        a->placeOf = bw2 ? PD_DS_PLACE_B2W2 : PD_DS_PLACE_BW;
        a->placeOfCount = bw2 ? PD_DS_PLACE_B2W2_N : PD_DS_PLACE_BW_N;
        a->palIdx = bw2 ? PD_DS_ICON_PAL_B2W2 : PD_DS_ICON_PAL_BW;
        a->iconBase = bw2 ? 8 : 7;
        break;
    }
    default:
        return false;
    }
    if (!pd_narc_open(&a->msg, &a->nds, msgPath) || !pd_narc_open(&a->icons, &a->nds, iconPath)) return false;

    a->personalOk = pd_narc_open(&a->personal, &a->nds, personalPath);

    // Member 0 is the NCLR: TTLP's 16-colour BGR555 rows.
    uint32_t off, len;
    if (!pd_narc_member(&a->icons, 0, &off, &len) || len < 0x30 || len > 4096) return false;
    uint8_t nclr[4096];
    if (a->nds.read(a->nds.ctx, off, nclr, len) != len) return false;
    uint32_t t = 0;
    while (t + 4 <= len && memcmp(nclr + t, "TTLP", 4)) t++;
    if (t + 4 > len) return false;
    uint32_t data = t + 0x18;
    if (data > len) return false; // TTLP's header runs past the member
    int rows = (int) ((len - data) / 32);
    if (rows > 16) rows = 16;
    for (int p = 0; p < rows; p++)
        for (int c = 0; c < 16; c++) {
            uint32_t v = nclr[data + (p * 16 + c) * 2] | ((uint32_t) nclr[data + (p * 16 + c) * 2 + 1] << 8);
            uint32_t r = (v & 31) * 255 / 31, g = ((v >> 5) & 31) * 255 / 31, b = ((v >> 10) & 31) * 255 / 31;
            a->pal[p][c] = 0xFF000000u | (r << 16) | (g << 8) | b;
        }
    a->palCount = rows;
    return rows > 0;
}

void pd_ds_art_close(struct pd_ds_art* a) {
    pd_msg_free(&a->species);
    pd_msg_free(&a->moves);
    pd_msg_free(&a->items);
    pd_msg_free(&a->places);
}

static struct pd_msg* table(struct pd_ds_art* a, int t) { return t == 0 ? &a->species : t == 1 ? &a->moves : t == 2 ? &a->items : &a->places; }

static const char* name(struct pd_ds_art* a, int t, int id) {
    if (id < 0) return "";
    if (!a->loaded[t]) {
        a->loaded[t] = true;
        int bank = t == 0 ? a->bankSpecies : t == 1 ? a->bankMoves : t == 2 ? a->bankItems : a->bankPlaces;
        (a->gen5 ? pd_msg_load5 : pd_msg_load)(table(a, t), &a->msg, (uint32_t) bank);
    }
    return pd_msg_line(table(a, t), (uint32_t) id);
}

const char* pd_ds_species_name(struct pd_ds_art* a, int species) { return name(a, 0, species); }
const char* pd_ds_move_name(struct pd_ds_art* a, int move) { return name(a, 1, move); }
const char* pd_ds_item_name(struct pd_ds_art* a, int item) { return name(a, 2, item); }

const char* pd_ds_place_name(struct pd_ds_art* a, int map) {
    if (!a->placeOf || map < 0 || map >= a->placeOfCount || a->placeOf[map] == 0xFFFF) return "";
    return name(a, 3, a->placeOf[map]);
}

uint32_t pd_ds_names_ram(const struct pd_ds_art* a, int t) {
    const struct pd_msg* m = t == 0 ? &a->species : t == 1 ? &a->moves : t == 2 ? &a->items : &a->places;
    return m->count ? (uint32_t) ((m->count + 1) * sizeof *m->off) + m->poolBytes : 0;
}

bool pd_ds_icon(struct pd_ds_art* a, int species, bool egg, uint32_t* out) {
    int n = egg ? a->egg : species;
    if (n < 1 || n > a->egg) return false;
    for (int i = 0; i < PD_DS_ICON_CACHE; i++)
        if (a->cache[i].key == n) {
            memcpy(out, a->cache[i].px, sizeof a->cache[i].px);
            return true;
        }
    uint32_t off, len;
    if (!pd_narc_member(&a->icons, (uint32_t) (a->iconBase + (a->gen5 ? 2 * n : n)), &off, &len) || len < 0x20 + 512 || len > 4096) return false;
    uint8_t ncgr[4096];
    if (a->nds.read(a->nds.ctx, off, ncgr, len) != len) return false;
    uint32_t o = 0;
    while (o + 4 <= len && memcmp(ncgr + o, "RAHC", 4)) o++;
    uint32_t px = o + 0x20;
    if (o + 4 > len || px + 512 > len) return false;
    unsigned pi = a->palIdx[n];
    if ((int) pi >= a->palCount) pi = 0;
    struct pd_ds_icon_slot* s = &a->cache[a->cacheNext];
    a->cacheNext = (a->cacheNext + 1) % PD_DS_ICON_CACHE;
    for (int i = 0; i < PD_DS_ICON * PD_DS_ICON; i++) {
        uint8_t b = ncgr[px + i / 2];
        unsigned v = (i & 1) ? (unsigned) (b >> 4) : (unsigned) (b & 15);
        int tile = i / 64, within = i % 64;
        int x = (tile % 4) * 8 + within % 8, y = (tile / 4) * 8 + within / 8;
        s->px[y * PD_DS_ICON + x] = v ? a->pal[pi][v] : 0;
    }
    s->key = n;
    memcpy(out, s->px, sizeof s->px);
    return true;
}

int pd_ds_growth(struct pd_ds_art* a, int species) {
    if (!a->personalOk || species < 1 || species > (a->gen5 ? 649 : 493)) return -1;
    if (a->growth[species] == 0xFF) {
        uint32_t off, len;
        uint8_t g;
        if (!pd_narc_member(&a->personal, (uint32_t) species, &off, &len) || len < 0x16 || a->nds.read(a->nds.ctx, off + (a->gen5 ? 0x15 : 0x13), &g, 1) != 1 || g > 5)
            return -1;
        a->growth[species] = g;
    }
    return a->growth[species];
}

int pd_ds_level_from_exp(struct pd_ds_art* a, int species, uint32_t exp) {
    int g = pd_ds_growth(a, species);
    if (g < 0) return 0;
    int level = 1;
    while (level < 100 && exp >= pd_experience_tables[g][level + 1]) level++;
    return level;
}

// --- pd_ds_cart.h ---

#include "pd_ds_cart.h"

#include "pd_ds_items_gen.h"

struct pd_ds_cart {
    struct pd_ds_art art;
    struct pd_narc itemData; // HeartGold's /a/0/1/7, Gen 5's /a/0/2/4: opened on the first pocket asked
    int itemDataState;       // 0 not tried, 1 open, -1 not there
    struct pd_narc zukan;    // Gen 4's regional numbers (member 0)
    int zukanState;
    struct pd_narc learnsets, evolutions, moves; // MOVES' rules: opened on the first ask
    int movesState;
    struct pd_msg abilities; // the ability names' bank, read on the first ask
    bool abilitiesLoaded;
    struct pd_msg memories; // the MEMORY LIST's, read on the first ask
    bool memoriesLoaded;
    struct pd_ds_moves taught; // egg and tutor moves, read on the first ask
    bool taughtLoaded;
    uint16_t before[PD_DS_MOVES_SPECIES]; // what each species evolved from (0: nothing), read on the first ask
    bool beforeLoaded;
};

struct pd_ds_cart* pd_ds_cart_open(pd_nds_read_fn read, void* ctx, const char* code4) {
    enum pd_ds_game game = pd_ds_game_from_code(code4);
    if (game == PD_DS_NONE || !pd_ds_code_readable(code4)) return NULL;
    struct pd_ds_cart* c = calloc(1, sizeof *c);
    if (!c) return NULL;
    if (!pd_ds_art_open(&c->art, read, ctx, game)) {
        free(c);
        return NULL;
    }
    return c;
}

void pd_ds_cart_close(struct pd_ds_cart* c) {
    if (!c) return;
    pd_ds_art_close(&c->art);
    pd_msg_free(&c->abilities);
    pd_msg_free(&c->memories);
    pd_ds_moves_close(&c->taught);
    free(c);
}

const char* pd_ds_cart_species(struct pd_ds_cart* c, int species) { return c ? pd_ds_species_name(&c->art, species) : ""; }
const char* pd_ds_cart_move(struct pd_ds_cart* c, int move) { return c ? pd_ds_move_name(&c->art, move) : ""; }
const char* pd_ds_cart_item(struct pd_ds_cart* c, int item) { return c ? pd_ds_item_name(&c->art, item) : ""; }
bool pd_ds_cart_icon(struct pd_ds_cart* c, int species, bool egg, uint32_t* out) { return c && pd_ds_icon(&c->art, species, egg, out); }

// Form [form]'s personal record (DsForms / NdsArt.gen4Forms / gen5Forms): Gen 5's record names its forms' first record (0x1C)
// and how many forms (0x20); Gen 4's sit at fixed numbers (pret's Pokemon_GetFormNarcIndex), only on a cart with retail's
// records (508, Diamond / Pearl 501: an hg-engine hack has 1,300 and more, numbered its own way). [species] when there's none.
static int form_record(struct pd_ds_art* a, int species, int form) {
    if (form <= 0) return species;
    uint32_t off, len;
    if (a->gen5) {
        uint8_t p[0x21];
        if (species < 1 || species > 649 || !pd_narc_member(&a->personal, (uint32_t) species, &off, &len) || len < 0x38 ||
            a->nds.read(a->nds.ctx, off, p, sizeof p) != sizeof p)
            return species;
        int first = p[0x1C] | p[0x1D] << 8, count = p[0x20];
        uint32_t own, ownLen;
        int rec = first + form - 1;
        return first > 649 && form < count && pd_narc_member(&a->personal, (uint32_t) rec, &own, &ownLen) && ownLen == len ? rec : species;
    }
    if (a->personal.count != 508 && a->personal.count != 501) return species;
    static const int T[][3] = { { 386, 3, 495 }, { 413, 2, 498 }, { 487, 1, 500 }, { 492, 1, 501 }, { 479, 5, 502 } };
    for (size_t i = 0; i < sizeof T / sizeof T[0]; i++)
        if (T[i][0] == species) return form <= T[i][1] ? T[i][2] + form : species;
    return species;
}

static bool read_base(struct pd_ds_art* a, int record, uint8_t base[6]) {
    uint32_t off, len;
    return pd_narc_member(&a->personal, (uint32_t) record, &off, &len) && len >= 6 && a->nds.read(a->nds.ctx, off, base, 6) == 6;
}

bool pd_ds_cart_base(struct pd_ds_cart* c, int species, uint8_t base[6], int* growth) { return pd_ds_cart_base_form(c, species, 0, base, growth); }

bool pd_ds_cart_base_form(struct pd_ds_cart* c, int species, int form, uint8_t base[6], int* growth) {
    if (!c) return false;
    struct pd_ds_art* a = &c->art;
    int g = pd_ds_growth(a, species);
    if (g < 0) return false;
    int rec = form_record(a, species, form);
    if (!(rec != species && read_base(a, rec, base)) && !read_base(a, species, base)) return false;
    *growth = g;
    return true;
}

int pd_ds_cart_gender_ratio(struct pd_ds_cart* c, int species) {
    if (!c) return -1;
    struct pd_ds_art* a = &c->art;
    uint32_t off, len;
    uint8_t r;
    if (!a->personalOk || species < 1 || species > (a->gen5 ? 649 : 493) || !pd_narc_member(&a->personal, (uint32_t) species, &off, &len) ||
        len < 0x14 || a->nds.read(a->nds.ctx, off + (a->gen5 ? 0x12 : 0x10), &r, 1) != 1)
        return -1;
    return r;
}

int pd_ds_cart_regional(struct pd_ds_cart* c, int species) {
    if (!c || species < 1) return -2;
    struct pd_ds_art* a = &c->art;
    uint32_t off, len;
    uint8_t b[2];
    if (a->gen5) {
        // NdsArt.readGen5SaveTables: the personal archive's member 668 (Black / White) or 709 (the sequels), 999 = not in it.
        const uint32_t member = a->game == PD_DS_BLACK2 || a->game == PD_DS_WHITE2 ? 709 : 668;
        if (!a->personalOk || !pd_narc_member(&a->personal, member, &off, &len)) return -2;
        if ((uint32_t) species * 2 + 2 > len || a->nds.read(a->nds.ctx, off + (uint32_t) species * 2, b, 2) != 2) return -1;
        int v = b[0] | b[1] << 8;
        return v == 999 ? -1 : v;
    }
    if (!c->zukanState) {
        const char* path = a->game == PD_DS_PLATINUM ? "/poketool/pl_pokezukan.narc"
                         : a->game == PD_DS_DIAMOND || a->game == PD_DS_PEARL ? "/poketool/pokezukan.narc" : "/a/1/3/8";
        c->zukanState = pd_narc_open(&c->zukan, &a->nds, path) ? 1 : -1;
    }
    if (c->zukanState < 0 || !pd_narc_member(&c->zukan, 0, &off, &len)) return -2;
    if ((uint32_t) species * 2 + 2 > len || a->nds.read(a->nds.ctx, off + (uint32_t) species * 2, b, 2) != 2) return -1;
    int v = b[0] | b[1] << 8;
    return v ? v : -1;
}

// The level-up, evolution and move archives (NdsArt.readSaveTables / readGen5SaveTables' files).
static bool moves_open(struct pd_ds_cart* c) {
    struct pd_ds_art* a = &c->art;
    if (!c->movesState) {
        const char *learn, *evo, *waza;
        if (a->gen5) learn = "/a/0/1/8", evo = "/a/0/1/9", waza = "/a/0/2/1";
        else if (a->game == PD_DS_HEARTGOLD || a->game == PD_DS_SOULSILVER) learn = "/a/0/3/3", evo = "/a/0/3/4", waza = "/a/0/1/1";
        else {
            learn = "/poketool/personal/wotbl.narc", evo = "/poketool/personal/evo.narc";
            waza = a->game == PD_DS_PLATINUM ? "/poketool/waza/pl_waza_tbl.narc" : "/poketool/waza/waza_tbl.narc";
        }
        c->movesState = pd_narc_open(&c->learnsets, &a->nds, learn) && pd_narc_open(&c->evolutions, &a->nds, evo) &&
                                pd_narc_open(&c->moves, &a->nds, waza)
                            ? 1
                            : -1;
    }
    return c->movesState > 0;
}

bool pd_ds_cart_abilities(struct pd_ds_cart* c, int species, int out[2]) {
    out[0] = out[1] = 0;
    if (!c || !c->art.personalOk || species < 1 || species > (c->art.gen5 ? 649 : 493)) return false;
    uint32_t off, len;
    uint8_t b[2];
    const uint32_t at = c->art.gen5 ? 0x18 : 0x16;
    if (!pd_narc_member(&c->art.personal, (uint32_t) species, &off, &len) || len < at + 2 || c->art.nds.read(c->art.nds.ctx, off + at, b, 2) != 2)
        return false;
    out[0] = b[0];
    out[1] = b[1] == b[0] ? 0 : b[1];
    return out[0] != 0;
}

void pd_ds_cart_memory(struct pd_ds_cart* c, int line, char* out, size_t len) {
    *out = 0;
    if (!c || (c->art.game != PD_DS_BLACK2 && c->art.game != PD_DS_WHITE2)) return;
    if (!c->memoriesLoaded) {
        c->memoriesLoaded = true;
        pd_msg_load5(&c->memories, &c->art.msg, 67); // SaveMemoryLink.TEXT
    }
    size_t n = 0;
    bool gap = false;
    for (const char* t = pd_msg_line(&c->memories, (uint32_t) line); *t; t++) { // a line break and a page break each a space, one at most
        if (*t == ' ' || (*t >= '\t' && *t <= '\r')) {
            gap = n > 0;
            continue;
        }
        if (n + 2 >= len && ((unsigned char) *t & 0xC0) != 0x80) break;
        if (gap && n + 2 < len) out[n++] = ' ';
        gap = false;
        if (n + 1 < len) out[n++] = *t;
    }
    out[n] = 0;
}

const char* pd_ds_cart_ability(struct pd_ds_cart* c, int ability) {
    if (!c || ability <= 0) return "";
    if (!c->abilitiesLoaded) {
        c->abilitiesLoaded = true;
        // NdsArt.readSaveTables / readGen5SaveTables' banks.
        struct pd_ds_art* a = &c->art;
        const char lang = (char) a->nds.header[0x0F];
        bool bw2 = a->game == PD_DS_BLACK2 || a->game == PD_DS_WHITE2;
        int bank = a->gen5 ? (bw2 ? 374 : 182)
                   : a->game == PD_DS_PLATINUM ? 610
                   : a->game == PD_DS_DIAMOND || a->game == PD_DS_PEARL ? 552
                   : lang == 'K' ? 715 : lang == 'J' ? 711 : 720;
        (a->gen5 ? pd_msg_load5 : pd_msg_load)(&c->abilities, &a->msg, (uint32_t) bank);
    }
    return pd_msg_line(&c->abilities, (uint32_t) ability);
}

int pd_ds_cart_move_pp(struct pd_ds_cart* c, int move) {
    if (!c || move <= 0 || !moves_open(c)) return 0;
    uint32_t off, len;
    uint8_t pp;
    const uint32_t at = c->art.gen5 ? 5 : 6; // Gen 5's move record keeps its PP a byte earlier
    if (!pd_narc_member(&c->moves, (uint32_t) move, &off, &len) || len <= at || c->art.nds.read(c->art.nds.ctx, off + at, &pp, 1) != 1)
        return 0;
    return pp;
}

static void add_move(uint16_t* out, int* n, int max, int move) {
    if (move <= 0) return;
    for (int i = 0; i < *n; i++)
        if (out[i] == move) return;
    if (*n < max) out[(*n)++] = (uint16_t) move;
}

// What [species] evolved from: the first whose evolution names it (seven (method, param, target) u16 triples), 0 none.
static int evolved_from(struct pd_ds_cart* c, int species) {
    const struct pd_nds* n = &c->art.nds;
    if (!c->beforeLoaded) {
        c->beforeLoaded = true;
        const int last = c->art.gen5 ? 649 : 493;
        for (int from = 1; from <= last; from++) {
            uint32_t off, len;
            uint8_t e[42];
            if (!pd_narc_member(&c->evolutions, (uint32_t) from, &off, &len)) continue;
            const uint32_t want = len < sizeof e ? len : sizeof e;
            if (n->read(n->ctx, off, e, want) != want) continue;
            for (uint32_t i = 0; i + 6 <= want; i += 6) {
                const int to = e[i + 4] | e[i + 5] << 8;
                if ((e[i] | e[i + 1] << 8) != 0 && to >= 1 && to <= last && !c->before[to]) c->before[to] = (uint16_t) from;
            }
        }
    }
    return species >= 1 && species < PD_DS_MOVES_SPECIES ? c->before[species] : 0;
}

static struct pd_ds_moves* taught(struct pd_ds_cart* c) {
    if (!c->taughtLoaded) {
        c->taughtLoaded = true;
        pd_ds_moves_open(&c->taught, &c->art.nds, &c->art.personal, c->art.gen5);
    }
    return &c->taught;
}

// Gen4GameData.learnable / Gen5GameData.learnable: its level-up moves to [level], its machines and the tutors' moves, then the
// same for what it evolved from (up to four steps back); every move with PP but STRUGGLE for SMEARGLE.
int pd_ds_cart_learnable(struct pd_ds_cart* c, int species, int level, uint16_t* out, int max) {
    if (!c || !moves_open(c) || !c->art.personalOk) return 0;
    struct pd_ds_art* a = &c->art;
    const int last = a->gen5 ? 649 : 493;
    int n = 0;
    if (species == 235) {
        for (uint32_t m = 1; m < c->moves.count && n < max; m++)
            if (m != 165 && pd_ds_cart_move_pp(c, (int) m) > 0) out[n++] = (uint16_t) m;
        return n;
    }
    const uint16_t* machines = a->gen5 ? pd_ds_tm_moves_black
                               : a->game == PD_DS_HEARTGOLD || a->game == PD_DS_SOULSILVER ? pd_ds_tm_moves_hgss
                                                                                            : pd_ds_tm_moves_platinum;
    const int machineCount = a->gen5 ? 101 : 100, bitsAt = a->gen5 ? 0x28 : 0x1C;
    int s = species;
    for (int guard = 0; s >= 1 && s <= last && guard < 4; guard++) {
        uint32_t off, len;
        uint8_t buf[512];
        if (pd_narc_member(&c->learnsets, (uint32_t) s, &off, &len)) {
            if (len > sizeof buf) len = sizeof buf;
            if (a->nds.read(a->nds.ctx, off, buf, len) == len) {
                if (a->gen5) { // (move, level) u16 pairs to 0xFFFF
                    for (uint32_t i = 0; i + 4 <= len; i += 4) {
                        int m = buf[i] | buf[i + 1] << 8, lv = buf[i + 2] | buf[i + 3] << 8;
                        if (m == 0xFFFF) break;
                        if (lv <= level) add_move(out, &n, max, m);
                    }
                } else { // level << 9 | move to 0xFFFF
                    for (uint32_t i = 0; i + 2 <= len; i += 2) {
                        int w = buf[i] | buf[i + 1] << 8;
                        if (w == 0xFFFF) break;
                        if ((w >> 9) <= level) add_move(out, &n, max, w & 0x1FF);
                    }
                }
            }
        }
        uint8_t bits[13];
        if (pd_narc_member(&a->personal, (uint32_t) s, &off, &len) && len >= (uint32_t) bitsAt + 13 &&
            a->nds.read(a->nds.ctx, off + (uint32_t) bitsAt, bits, 13) == 13)
            for (int bit = 0; bit < machineCount; bit++)
                if (bits[bit / 8] >> (bit % 8) & 1) add_move(out, &n, max, machines[bit]);
        uint16_t tutors[PD_DS_MOVES_TUTORS];
        const int taughtCount = pd_ds_moves_tutors(taught(c), &a->personal, s, tutors);
        for (int i = 0; i < taughtCount; i++) add_move(out, &n, max, tutors[i]);
        s = evolved_from(c, s);
    }
    return n;
}

int pd_ds_cart_egg_moves(struct pd_ds_cart* c, int species, uint16_t* out, int max) {
    if (!c || !c->art.personalOk || !moves_open(c)) return -1;
    int n = 0;
    for (int s = species, guard = 0; s > 0 && guard < 4; guard++, s = evolved_from(c, s)) {
        const uint16_t* own = pd_ds_moves_eggs(taught(c), s);
        if (!own) return -1;
        while (*own) add_move(out, &n, max, *own++);
    }
    return n;
}

int pd_ds_cart_trade_evolution(struct pd_ds_cart* c, int species, int heldItem, int partner, bool* itemUsed) {
    *itemUsed = false;
    if (!c || heldItem == 229 || !moves_open(c)) return 0; // an Everstone stops it
    uint32_t off, len;
    uint8_t e[42];
    if (!pd_narc_member(&c->evolutions, (uint32_t) species, &off, &len)) return 0;
    uint32_t want = len < sizeof e ? len : sizeof e;
    if (c->art.nds.read(c->art.nds.ctx, off, e, want) != want) return 0;
    for (uint32_t i = 0; i + 6 <= want; i += 6) {
        int method = e[i] | e[i + 1] << 8, param = e[i + 2] | e[i + 3] << 8, target = e[i + 4] | e[i + 5] << 8;
        if (method == 5) return target;
        if (method == 6 && param == heldItem) {
            *itemUsed = true;
            return target;
        }
        if (c->art.gen5 && method == 7 && partner > 0 && param == partner) return target; // traded for that species
    }
    return 0;
}

int pd_ds_cart_hidden_ability(struct pd_ds_cart* c, int species) {
    uint32_t off, len;
    uint8_t b;
    if (!c || !c->art.gen5 || !c->art.personalOk || !pd_narc_member(&c->art.personal, (uint32_t) species, &off, &len) || len < 0x1B ||
        c->art.nds.read(c->art.nds.ctx, off + 0x1A, &b, 1) != 1)
        return 0;
    return b;
}

int pd_ds_cart_item_pocket(struct pd_ds_cart* c, int item) {
    if (!c || item <= 0) return -1;
    struct pd_ds_art* a = &c->art;
    if (a->game == PD_DS_PLATINUM || a->game == PD_DS_DIAMOND || a->game == PD_DS_PEARL) {
        // Platinum's table; Diamond / Pearl have its items but the GRISEOUS ORB (112) and the three past 464 (NdsArt).
        if (item >= PD_DS_PLATINUM_ITEMS || (a->game != PD_DS_PLATINUM && (item == 112 || item >= 465))) return -1;
        return pd_ds_platinum_item_pocket[item];
    }
    if (!a->gen5 && item >= PD_DS_HGSS_ITEMS) return -1;
    if (!c->itemDataState) c->itemDataState = pd_narc_open(&c->itemData, &a->nds, a->gen5 ? "/a/0/2/4" : "/a/0/1/7") ? 1 : -1;
    if (c->itemDataState < 0) return -1;
    uint32_t off, len;
    uint8_t b[2];
    const uint32_t member = a->gen5 ? (uint32_t) item : pd_ds_hgss_item_record[item];
    if (!pd_narc_member(&c->itemData, member, &off, &len) || len < 10 || a->nds.read(a->nds.ctx, off + 8, b, 2) != 2) return -1;
    return ((b[0] | b[1] << 8) >> 7) & 0xF;
}
