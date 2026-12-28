#include "pd_journey.h"

#include <stdio.h>
#include <string.h>

#include "pd_ctr_save.h"
#include "pd_ds_cart.h"
#include "pd_ds_save.h"
#include "pd_save.h"
#include "pd_save_gb.h"
#include "pd_snapshot.h"

static unsigned u16(const uint8_t* b) { return b[0] | b[1] << 8; }
static uint32_t u32(const uint8_t* b) { return b[0] | b[1] << 8 | b[2] << 16 | (uint32_t) b[3] << 24; }

// --- the flags (SaveProgress) ---

#define NATIONAL_DEX 0x30000

struct progress {
    const uint8_t *flags, *vars;
    int flagCount, varCount;
    uint32_t badges; // the first badge's number, their bits in [badgeBits]
    unsigned badgeBits;
    bool national;
};

static bool flag(const struct progress* p, uint32_t f) {
    if (f < (uint32_t) p->flagCount) return p->flags[f / 8] >> (f % 8) & 1;
    if (f == NATIONAL_DEX) return p->national;
    return p->badges && f >= p->badges && f < p->badges + 16 && p->badgeBits >> (f - p->badges) & 1;
}
static int variable(const struct progress* p, int id) {
    return id >= 0x4000 && id - 0x4000 < p->varCount ? (int) u16(p->vars + (id - 0x4000) * 2) : 0;
}

static bool boss_done(const struct progress* p, const struct pd_journey_boss* b) {
    for (const uint32_t* f = b->any; f && *f; f++)
        if (flag(p, *f)) return true;
    if (b->all) {
        const uint32_t* f = b->all;
        while (*f && flag(p, *f)) f++;
        if (!*f) return true;
    }
    return (b->unless && !flag(p, b->unless)) || (b->below && variable(p, b->variable) < b->below);
}

// [lies]: whether the list has that item in this cart. [caught]: the Pokédex has that National number.
static void read_lists(struct pd_journey* j, enum pd_journey_game game, const struct progress* p, bool cleared,
                       bool (*lies)(void* ctx, int item), bool (*caught)(void* ctx, int national), void* ctx) {
    const struct pd_journey_tables* t = j->t = &pd_journey_tables[game];
    for (int i = 0; i < t->bossCount && i < PD_JOURNEY_BOSSES; i++) {
        // The League's own flags are cleared for the next run; a later one beaten in the same place means this one was too.
        bool done = boss_done(p, &t->bosses[i]) || (cleared && t->bosses[i].league);
        for (int k = i + 1; k < t->bossCount && !done; k++) done = !strcmp(t->bosses[k].where, t->bosses[i].where) && boss_done(p, &t->bosses[k]);
        j->bossDone[i] = done;
        j->bossesDone += done;
    }
    for (int i = 0; i < t->onceCount && i < PD_JOURNEY_ONCE; i++) {
        const struct pd_journey_once* o = &t->once[i];
        enum pd_journey_met m = PD_MET_NOT_YET;
        if (o->fought >= 0) m = flag(p, (uint32_t) o->fought) ? PD_MET_FOUGHT : PD_MET_NOT_YET;
        else if (flag(p, (uint32_t) o->caught)) m = PD_MET_CAUGHT;
        // HeartGold / SoulSilver hide them with the same flag before the story gets there: after the League only.
        else if (flag(p, (uint32_t) o->gone) && (!o->needs || flag(p, o->needs)) && (!o->needsVariable || variable(p, o->needsVariable) == o->needsValue) &&
                 (game != PD_JOURNEY_HEARTGOLD || cleared)) m = PD_MET_GONE;
        j->met[i] = (uint8_t) m;
        j->canReturn[i] = m == PD_MET_GONE ? cleared : m == PD_MET_FOUGHT && o->again && !caught(ctx, o->national);
        j->returned |= j->canReturn[i];
    }
    for (int i = 0; i < t->itemCount && j->items < PD_JOURNEY_ITEMS; i++) {
        if (!lies(ctx, t->items[i].item)) continue;
        j->item[j->items] = (uint16_t) i;
        j->itemsTaken += j->taken[j->items] = flag(p, (uint32_t) t->items[i].flag);
        j->items++;
    }
}

static void clear_flag(struct pd_journey* j, int f) { j->flags[f / 8] &= (uint8_t) ~(1 << (f % 8)); }

const char* pd_journey_bring_back(struct pd_journey* j, int once) {
    if (!j->t || !j->flags || once < 0 || once >= j->t->onceCount || once >= PD_JOURNEY_ONCE || !j->canReturn[once]) return "The game wouldn't bring it back now";
    const struct pd_journey_once* o = &j->t->once[once];
    clear_flag(j, o->again ? o->fought : o->gone);
    return NULL;
}

const char* pd_journey_put_back(struct pd_journey* j, int item) {
    if (!j->t || !j->flags || item < 0 || item >= j->items || !j->taken[item]) return "It hasn't been picked up";
    clear_flag(j, j->t->items[j->item[item]].flag);
    return NULL;
}

static void start(struct pd_journey* j) {
    memset(j, 0, sizeof *j);
    j->roamers = -1;
}

static uint32_t walked(uint32_t exp, uint32_t steps) { return exp + (steps > 0xFFFFFF ? 0xFFFFFF : steps); }

static bool shiny_word(uint32_t pid, uint32_t ot) { return ((pid >> 16) ^ (pid & 0xFFFF) ^ (ot >> 16) ^ (ot & 0xFFFF)) < 8; }

// --- Ruby to LeafGreen (global.h's struct DayCare and struct Roamer; hall_of_fame.c). A step there is a point of experience. ---

static bool gba_species(int sp) { return sp > 0 && sp < PD_SAVE_SPECIES; }
static bool gba_lies(void* ctx, int item) { return (void) ctx, (void) item, true; } // the list leaves the key items and HMs out already
static bool gba_caught(void* ctx, int national) { return pd_save_dex_has(ctx, national); }

static void gba_left(struct pd_journey_day_care* d, const uint8_t* record, uint32_t steps) {
    struct pd_box_mon m;
    pd_box_mon_read(&m, record);
    int sp = pd_box_mon_species(&m);
    if (pd_box_mon_empty(&m) || pd_box_mon_bad_egg(&m) || !gba_species(sp)) return;
    struct pd_journey_left* l = &d->mons[d->count++];
    l->species = sp;
    l->level = pd_save_level_for(sp, pd_box_mon_exp(&m));
    l->levelNow = pd_save_level_for(sp, walked(pd_box_mon_exp(&m), steps));
    pd_gen3_text(m.header + 8, 10, l->name, sizeof l->name);
}

// Two sectors past the slots, each with its checksum where a slot's sector has its id. Fifty teams of six, the oldest first.
static void gba_fame(struct pd_journey* j, const struct pd_save* s, int won) {
    enum { FAME = 28 * PD_SAVE_SECTOR, MON = 20, EGG = PD_SAVE_SPECIES };
    static uint8_t data[2 * PD_SAVE_DATA];
    if (s->rawLen < FAME + 2 * PD_SAVE_SECTOR) return;
    for (int i = 0; i < 2; i++) {
        const uint8_t* b = s->raw + FAME + i * PD_SAVE_SECTOR;
        uint32_t sum = 0;
        if (u32(b + 0xFF8) != 0x08012025) return;
        for (int o = 0; o < PD_SAVE_DATA; o += 4) sum += u32(b + o);
        if ((((sum >> 16) + (sum & 0xFFFF)) & 0xFFFF) != u16(b + 0xFF4) || u16(b + 0xFF6)) return;
        memcpy(data + i * PD_SAVE_DATA, b, PD_SAVE_DATA);
    }
    static struct pd_journey_team team;
    for (int t = PD_JOURNEY_TEAMS - 1; t >= 0; t--) {
        memset(&team, 0, sizeof team);
        for (int m = 0; m < 6; m++) {
            const uint8_t* b = data + t * 6 * MON + m * MON;
            int packed = (int) u16(b + 8), sp = packed & 0x1FF;
            if (sp != EGG && !gba_species(sp)) continue;
            struct pd_journey_fame_mon* f = &team.mons[team.count++];
            f->species = (uint16_t) sp;
            f->egg = sp == EGG;
            if (f->egg) continue;
            f->level = (uint8_t) (packed >> 9);
            f->shiny = shiny_word(u32(b), u32(b + 4));
            pd_gen3_text(b + 10, 10, f->name, sizeof f->name);
        }
        if (team.count) j->team[j->teams++] = team;
    }
    // Past fifty the oldest team is dropped, so the last one's number is the count of the wins.
    int last = j->teams < PD_JOURNEY_TEAMS ? j->teams : won >= 50 && won <= 999 ? won : 0;
    for (int t = 0; t < j->teams; t++) j->team[t].number = last ? last - t : 0;
}

void pd_journey_gba(struct pd_journey* j, struct pd_save* s) {
    start(j);
    const bool emerald = s->f->kind == PD_SAVE_EMERALD, frlg = s->f->kind == PD_SAVE_FIRERED_LEAFGREEN, rs = !emerald && !frlg;
    uint8_t* b = s->block1;
    j->flags = b + s->f->flagsOff;
    struct progress p = { .flags = j->flags, .vars = b + s->f->varsOff, .flagCount = 0x12C * 8, .varCount = 0x100 };
    // FLAG_SYS_GAME_CLEAR.
    read_lists(j, emerald ? PD_JOURNEY_EMERALD : frlg ? PD_JOURNEY_FIRERED : PD_JOURNEY_RUBY, &p, flag(&p, emerald ? 0x864 : frlg ? 0x82C : 0x804),
               gba_lies, gba_caught, s);

    // Ruby / Sapphire: the two records, their letters, their steps; the later ones a record, its letter and its steps twice.
    const uint8_t* at = b + (emerald ? 0x3030 : frlg ? 0x2F80 : 0x2F9C);
    struct pd_journey_day_care* d = &j->dayCare[j->dayCares++];
    d->name = frlg ? "FOUR ISLAND" : NULL;
    for (int i = 0; i < 2; i++) gba_left(d, at + i * (rs ? 0x50 : 0x8C), u32(rs ? at + 0x110 + i * 4 : at + i * 0x8C + 0x88));
    d->egg = emerald ? u32(at + 0x118) != 0 : u16(at + 0x118) != 0;
    if (frlg) {
        d = &j->dayCare[j->dayCares++];
        d->name = "ROUTE 5";
        gba_left(d, b + 0x3C98, u32(b + 0x3C98 + 0x88));
    }

    j->roamers = 0;
    const uint8_t* r = b + (emerald ? 0x31DC : frlg ? 0x30D0 : 0x3144);
    int sp = (int) u16(r + 8), level = r[12];
    if (r[0x13] == 1 && level >= 1 && level <= 100 && gba_species(sp)) {
        struct pd_journey_roaming* o = &j->roaming[j->roamers++];
        const uint32_t pid = u32(r + 4);
        int ivs[6], evs[6] = { 0 }, stats[6];
        for (int i = 0; i < 6; i++) ivs[i] = (int) (u32(r) >> (i * 5) & 31);
        pd_save_stats(sp, level, ivs, evs, (int) (pid % 25), stats);
        *o = (struct pd_journey_roaming) { sp, level, (int) u16(r + 10), stats[0],
                                          shiny_word(pid, (uint32_t) pd_save_trainer_id(s) | (uint32_t) pd_save_secret_id(s) << 16) };
    }

    // GAME_STAT_ENTERED_HOF.
    const uint32_t key = s->f->encryptionKeyOff >= 0 ? u32(s->block2 + s->f->encryptionKeyOff) : 0;
    gba_fame(j, s, (int) (u32(b + (emerald ? 0x159C : frlg ? 0x1200 : 0x1540) + 10 * 4) ^ key));
}

// --- Diamond to White 2. The places are the games' own tables' (SaveData's arrayHeaders), or found on players' saves (Gen 5). ---

struct ds { struct pd_ds_save* s; struct pd_ds_cart* cart; };

static bool ds_species(const struct ds* d, int sp) {
    const char* n = sp > 0 ? pd_ds_cart_species(d->cart, sp) : NULL;
    return n && *n;
}
static bool ds_lies(void* ctx, int item) {
    int pocket = pd_ds_cart_item_pocket(((struct ds*) ctx)->cart, item);
    return !(item >= 420 && item <= 427) && pocket >= 0 && pocket != 7;
}
static bool ds_caught(void* ctx, int national) {
    bool seen, caught;
    pd_ds_dex_has(((struct ds*) ctx)->s, national, &seen, &caught);
    return caught;
}

static void ds_left(struct pd_journey_day_care* d, const struct ds* ds, const uint8_t* record, uint32_t steps) {
    struct pd_ds_mon m;
    struct pd_ds_species_data data;
    pd_ds_record(record, ds->s->l.gen5, &m);
    if (m.empty || m.badEgg || !ds_species(ds, m.species) || !pd_ds_cart_base(ds->cart, m.species, data.base, &data.growth)) return;
    struct pd_journey_left* l = &d->mons[d->count++];
    l->species = m.species;
    l->level = pd_ds_level_for(data.growth, m.exp);
    l->levelNow = pd_ds_level_for(data.growth, walked(m.exp, steps));
    snprintf(l->name, sizeof l->name, "%s", m.nickname);
}

static void ds_roamer(struct pd_journey* j, const struct ds* ds, const uint8_t* r) {
    const int sp = (int) u16(r + 12), level = r[16];
    struct pd_ds_species_data data;
    if (r[0x12] != 1 || level < 1 || level > 100 || !ds_species(ds, sp) || !pd_ds_cart_base(ds->cart, sp, data.base, &data.growth)) return;
    struct pd_ds_mon m;
    memset(&m, 0, sizeof m);
    m.species = sp;
    for (int i = 0; i < 6; i++) m.ivs[i] = (int) (u32(r + 4) >> (i * 5) & 31);
    int stats[6];
    pd_ds_calc_stats(&m, data.base, level, stats);
    j->roaming[j->roamers++] = (struct pd_journey_roaming) { sp, level, (int) u16(r + 14), stats[0],
                                                             shiny_word(u32(r + 8), (uint32_t) pd_ds_trainer_id(ds->s) | (uint32_t) pd_ds_secret_id(ds->s) << 16) };
}

#define DS_TEAM 0x16C
// Six 0x3C-byte Pokémon and a date a team, then the next one's place and how many wins there were.
static void ds_fame(struct pd_journey* j, const struct ds* ds, const uint8_t* at, int slots) {
    const uint32_t next = u32(at + slots * DS_TEAM), total = u32(at + slots * DS_TEAM + 4);
    if (next > (uint32_t) slots || total < 1 || total > 99999) return;
    for (int back = 0; back < slots && back < (int) total; back++) {
        const uint8_t* o = at + ((int) next - 1 - back + 2 * slots) % slots * DS_TEAM;
        struct pd_journey_team* t = &j->team[j->teams];
        memset(t, 0, sizeof *t);
        for (int m = 0; m < 6; m++) {
            const uint8_t* b = o + m * 0x3C;
            if (!ds_species(ds, (int) u16(b))) continue;
            struct pd_journey_fame_mon* f = &t->mons[t->count++];
            f->species = (uint16_t) u16(b);
            f->level = b[2];
            f->shiny = shiny_word(u32(b + 4), u32(b + 8));
            pd_ds_text(b + 0xC, 11, ds->s->l.gen5, f->name, sizeof f->name);
        }
        const int y = 2000 + (int) u16(o + 0x168), mo = o[0x16A], d = o[0x16B];
        if (y <= 2255 && mo >= 1 && mo <= 12 && d >= 1 && d <= 31) t->year = y, t->month = mo, t->day = d;
        t->number = (int) total - back;
        if (t->count) j->teams++;
    }
}

static void gen4(struct pd_journey* j, struct ds* ds) {
    struct pd_ds_save* s = ds->s;
    uint8_t* g = s->general;
    const bool johto = s->l.kind == PD_DS_HGSS, platinum = s->l.kind == PD_DS_PLATINUM;
    if (johto || platinum) {
        const int vars = johto ? 0xDE4 : 0xDAC, count = johto ? 0x170 : 288;
        j->flags = g + vars + count * 2;
        struct progress p = { .flags = j->flags, .vars = g + vars, .flagCount = 2912, .varCount = count, .badges = 0x20000,
                              .badgeBits = g[s->l.trainer + 0x1A] | (johto ? g[s->l.trainer + 0x1F] << 8 : 0) };
        read_lists(j, johto ? PD_JOURNEY_HEARTGOLD : PD_JOURNEY_PLATINUM, &p, flag(&p, 2404), ds_lies, ds_caught, ds); // FLAG_GAME_CLEAR
    }
    struct pd_journey_day_care* d = &j->dayCare[j->dayCares++];
    const uint8_t* at = g + (johto ? 0x15FC : platinum ? 0x1654 : 0x141C);
    for (int i = 0; i < 2; i++) ds_left(d, ds, at + i * 0xEC, u32(at + i * 0xEC + 0xE8));
    d->egg = u32(at + 2 * 0xEC) != 0;
    if (johto || platinum) { // Diamond / Pearl's table is shorter and wasn't checked
        j->roamers = 0;
        for (int i = 0; i < (johto ? 4 : 6); i++) ds_roamer(j, ds, g + (johto ? 0x68B4 : 0x7FF4) + i * 0x14);
    }
    // A sector of its own in either half, with a footer: the magic, a save number, its size and a CRC over all that.
    enum { SIZE = 0x2AB0 };
    const uint8_t* best = NULL;
    for (int half = 0; half < 2; half++) {
        const size_t o = (size_t) (half * 0x40000 + (johto ? 0x23000 : 0x20000));
        const uint8_t* b = s->raw + o;
        if (s->rawLen < o + SIZE + 0x10 || !pd_ds_magic(u32(b + SIZE)) || u32(b + SIZE + 8) != SIZE || pd_ds_crc(b, SIZE + 0xE) != u16(b + SIZE + 0xE)) continue;
        if (!best || u32(b + SIZE + 4) > u32(best + SIZE + 4)) best = b;
    }
    if (best) ds_fame(j, ds, best, 30);
}

static void gen5(struct pd_journey* j, struct ds* ds) {
    struct pd_ds_save* s = ds->s;
    uint8_t* g = s->general;
    const bool first = s->l.kind == PD_DS_BW;
    const int vars = first ? 0x20100 : 0x1FF00, count = first ? 0x13E : 0x1AF;
    j->flags = g + vars + count * 2;
    struct progress p = { .flags = j->flags, .vars = g + vars, .flagCount = first ? 0xB60 : 0xBF8, .varCount = count, .badges = 0x20000,
                          .badgeBits = g[s->l.money + 4], .national = pd_ds_national_dex(s) };
    // The trainer's version byte: 21 Black, 20 White (their eighth leaders differ). Black / White's ending, past the Elite Four,
    // gives the National Pokédex; Black 2 / White 2's champion has a flag that stays.
    read_lists(j, !first ? PD_JOURNEY_BLACK2 : g[s->l.trainer + 0x1F] == 20 ? PD_JOURNEY_WHITE : PD_JOURNEY_BLACK, &p, first && p.national, ds_lies, ds_caught, ds);
    struct pd_journey_day_care* d = &j->dayCare[j->dayCares++];
    const uint8_t* at = g + (first ? 0x20E00 : 0x20D00);
    for (int i = 0; i < 2; i++, at += 0xE4)
        if (u32(at) == 1) ds_left(d, ds, at + 4, u32(at + 0xE0)); // a slot taken from keeps its old record
    enum { END = 15 * DS_TEAM + 8 };
    for (int copy = 0; copy < 2; copy++) {
        const size_t o = first ? (copy ? 0x7E000 : 0x7C800) : (copy ? 0x75800 : 0x74000);
        if (s->rawLen < o + END + 4) continue;
        const uint8_t* b = s->raw + o;
        const uint32_t total = u32(b + 15 * DS_TEAM + 4);
        if (total < 1 || total > 99999 || pd_ds_crc(b, END) != u16(b + END + 2)) continue;
        ds_fame(j, ds, b, 15);
        break;
    }
}

void pd_journey_ds(struct pd_journey* j, struct pd_ds_save* s, struct pd_ds_cart* cart) {
    start(j);
    j->nationalIds = true;
    struct ds ds = { s, cart };
    if (s->l.gen5) gen5(j, &ds);
    else gen4(j, &ds);
}

// --- Red to Crystal. Gen 1's places are pokered's; Gen 2's were read from the carts' own code. A Pokémon in these Day Cares
// gains its experience in its own record. ---

static bool gb_lies(void* ctx, int item) { return (void) ctx, (void) item, false; }
static bool gb_caught(void* ctx, int national) { return pd_gbs_dex(ctx, national, true); }

static void gb_left(struct pd_journey_day_care* d, const struct pd_gbs_cart* c, const uint8_t* at) {
    struct pd_journey_left l;
    memset(&l, 0, sizeof l);
    if (pd_gbs_left(c, at, &l.species, &l.level, &l.levelNow, l.name, sizeof l.name)) d->mons[d->count++] = l;
}

static void gb_fame_mon(struct pd_journey_team* t, const struct pd_gbs_cart* c, int species, int level, const uint8_t* name, int len, bool shiny) {
    struct pd_journey_fame_mon* f = &t->mons[t->count++];
    f->species = (uint16_t) species;
    f->level = (uint8_t) level;
    f->shiny = shiny;
    pd_gbs_text(c, name, len, f->name, sizeof f->name);
}

void pd_journey_gb(struct pd_journey* j, struct pd_gbs* s) {
    start(j);
    j->nationalIds = true;
    const struct pd_gbs_cart* c = s->cart;
    const bool gen1 = c->gen == 1, crystal = !gen1 && !strncmp(c->code, "BYT", 3);
    uint8_t* d = s->d;
    struct pd_gbs_places at;
    pd_gbs_places(s, &at);
    j->flags = d + at.events;
    struct progress p = { .flags = j->flags, .flagCount = (gen1 ? 320 : 256) * 8, .badges = gen1 ? 0x40000 : 0x10000,
                          .badgeBits = d[at.badges] | (gen1 ? 0 : d[at.badges + 1] << 8) };
    // wNumHoFTeams; Gen 2's list reads its own flag for it.
    read_lists(j, gen1 ? (c->yellow ? PD_JOURNEY_YELLOW : PD_JOURNEY_RED) : crystal ? PD_JOURNEY_CRYSTAL : PD_JOURNEY_GOLD, &p, gen1 && d[0x284E] > 0,
               gb_lies, gb_caught, s);
    struct pd_journey_day_care* care = &j->dayCare[j->dayCares++];
    if (gen1) {
        if (d[0x2CF4] == 1) gb_left(care, c, d + 0x2CF5);
        // sHallOfFame: up to fifty teams of six 16-byte entries, the oldest first; wNumHoFTeams counts on.
        const int won = d[0x284E], n = won < 50 ? won : 50;
        for (int i = n - 1; i >= 0; i--) {
            struct pd_journey_team* t = &j->team[j->teams];
            memset(t, 0, sizeof *t);
            t->number = won - n + i + 1;
            for (int m = 0; m < 6; m++) {
                const uint8_t* b = d + 0x598 + i * 96 + m * 16;
                const int sp = b[0] == 0xFF ? 0 : pd_gbs_dex_of(b[0]);
                if (sp && b[1] >= 1 && b[1] <= 100) gb_fame_mon(t, c, sp, b[1], b + 2, 11, false);
            }
            if (t->count) j->teams++;
        }
        return;
    }
    // wDayCareMan / wDayCareLady: bit 0 it has one, the man's bit 6 an Egg is waiting.
    const uint8_t* man = d + at.firstUnown + 1;
    if (man[0] & 1) gb_left(care, c, man + 1);
    if (man[55] & 1) gb_left(care, c, man + 58);
    care->egg = man[0] & 0x40;
    j->roamers = 0;
    for (int i = 0; i < (crystal ? 2 : 3); i++) { // two in Crystal; its third is never let out
        const uint8_t* r = d + (crystal ? 0x2B5D : 0x2B82) + i * 7;
        // Its HP is made at the first meeting: 0 until then.
        if (r[0] >= 243 && r[0] <= 245 && r[1] >= 1 && r[1] <= 100) j->roaming[j->roamers++] = (struct pd_journey_roaming) { r[0], r[1], r[4], 0, false };
    }
    // Thirty teams, the newest first: the win's number, then six 16-byte entries.
    for (int i = 0; i < 30; i++) {
        const uint8_t* o = d + (crystal ? 0x32C0 : 0x321A) + i * 98;
        if (o[0] == 0 || o[0] > 200) continue;
        struct pd_journey_team* t = &j->team[j->teams];
        memset(t, 0, sizeof *t);
        t->number = o[0];
        for (int m = 0; m < 6; m++) {
            const uint8_t* b = o + 1 + m * 16;
            if (b[0] < 1 || b[0] > 251) break;
            if (b[5] >= 1 && b[5] <= 100) gb_fame_mon(t, c, b[0], b[5], b + 6, 10, (b[3] & 0x2F) == 0x2A && b[4] == 0xAA);
        }
        if (t->count) j->teams++;
    }
}

// --- X to Alpha Sapphire, found on five saves: a Day Care's slots (in use, the steps, the record), Omega Ruby / Alpha Sapphire's
// second one, and the Hall of Fame's sixteen teams: the first win for good, then the last fifteen. Sun and later: not checked. ---

static void ctr_left(struct pd_journey_day_care* d, const struct pd_ctr_cart* c, const uint8_t* at) {
    struct pd_ctr_mon m;
    if (u32(at) != 1) return;
    pd_ctm_read(at + 8, &m);
    const int sp = pd_ctm_species(&m);
    if (pd_ctm_empty(&m) || pd_ctm_bad(&m) || !pd_ctr_species_name(c, sp)) return;
    struct pd_journey_left* l = &d->mons[d->count++];
    l->species = sp;
    l->level = l->levelNow = pd_ctm_level(c, &m);
    const uint32_t steps = u32(at + 4), now = pd_ctm_exp(&m) + (steps < 0xFFFFFF ? steps : 0xFFFFFF);
    while (l->levelNow < 100 && pd_ctr_exp_for(c, sp, l->levelNow + 1) <= now) l->levelNow++;
    pd_ctm_nickname(&m, l->name, sizeof l->name);
}

bool pd_journey_ctr(struct pd_journey* j, const struct pd_ctr_save* s) {
    enum { MON = 0x48, TEAM = 0x1B4, WINS = 16 };
    start(j);
    j->nationalIds = true;
    const enum pd_ctr_kind kind = s->l->kind;
    if (kind != PD_CTR_XY && kind != PD_CTR_ORAS) return false;
    const bool hoenn = kind == PD_CTR_ORAS;
    for (int i = 0; i < (hoenn ? 2 : 1); i++) {
        struct pd_journey_day_care* d = &j->dayCare[j->dayCares++];
        d->name = !hoenn ? NULL : i ? "BATTLE RESORT" : "ROUTE 117";
        for (int k = 0; k < 2; k++) ctr_left(d, s->cart, s->d + (!hoenn ? 0x1B200 : i ? 0x1BDF0 : 0x1BC00) + k * 0xF0);
    }
    struct pd_journey_team first = { 0 };
    bool again = false; // the first win is kept twice until fifteen later ones push it out of the rest
    for (int i = 0; i < WINS; i++) {
        const uint8_t* o = s->d + (hoenn ? 0x19E00 : 0x19400) + i * TEAM;
        // The win's number (from 0), the year, the month and the day; the top bit says it's there.
        const uint32_t v = u32(o + 6 * MON);
        struct pd_journey_team t = { 0 };
        if (!(v >> 31)) continue;
        for (int m = 0; m < 6; m++) {
            const uint8_t* b = o + m * MON;
            const char* name = pd_ctr_species_name(s->cart, (int) u16(b));
            const uint32_t w = u32(b + 0x14);
            if (!name) continue;
            struct pd_journey_fame_mon* f = &t.mons[t.count++];
            f->species = (uint16_t) u16(b);
            f->level = w >> 7 & 0x7F;
            f->shiny = w >> 14 & 1;
            pd_ctr_text(b + 0x18, 12, f->name, sizeof f->name);
            if (!f->name[strspn(f->name, " ")]) snprintf(f->name, sizeof f->name, "%s", name);
        }
        if (!t.count) continue;
        const int mo = v >> 22 & 15, day = v >> 26 & 31;
        if (mo >= 1 && mo <= 12 && day >= 1) t.year = 2000 + (int) (v >> 14 & 0xFF), t.month = mo, t.day = day;
        t.number = i ? (int) (v & 0x3FFF) : 1;
        if (!i) {
            first = t;
            continue;
        }
        again |= t.number == 1;
        int at = j->teams++;
        for (; at && j->team[at - 1].number < t.number; at--) j->team[at] = j->team[at - 1];
        j->team[at] = t;
    }
    if (first.count && !again) j->team[j->teams++] = first;
    return true;
}
