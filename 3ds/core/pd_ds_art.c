#include "pd_ds_art.h"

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
