// The Vault's rules: pd_vault_moves.h.
#include "pd_vault_moves.h"

#include <stdio.h>
#include <string.h>

#include "pd_tables.h"
#include "pd_tr.h"

#define SHEDINJA 292

const char PD_VAULT_BROKEN[] = "That went wrong: leave without saving";

static int language_of(const char* code) {
    switch (code[0] && code[1] && code[2] ? code[3] : 0) {
        case 'J': return 1;
        case 'F': return 3;
        case 'I': return 4;
        case 'D': return 5;
        case 'S': return 7;
        case 'K': return 8;
        default: return 2;
    }
}

bool pd_vault_side_read(struct pd_vault_side* side, const char* title, const char* code, const char* rom) {
    static const char* const GBA[] = { "RS", "E", "FRLG" };
    if (!side->gba + !side->ds + !side->gb != 2) return false;
    char t[sizeof side->title], c[sizeof side->code], r[sizeof side->rom];
    snprintf(t, sizeof t, "%s", title);
    snprintf(c, sizeof c, "%s", code);
    snprintf(r, sizeof r, "%s", rom ? rom : "");
    memcpy(side->title, t, sizeof t);
    memcpy(side->code, c, sizeof c);
    memcpy(side->rom, r, sizeof r);
    struct pd_vault_source* src = &side->src;
    int tid, sid;
    src->maxItem = 0;
    if (side->gb) { // its header has no code: the one the app gives its cart
        const struct pd_gbs* s = side->gb;
        memcpy(side->code, s->cart->code, sizeof side->code);
        snprintf(side->family, sizeof side->family, "%s", s->cart->gen == 1 ? "RBY" : "GSC");
        tid = pd_gbs_trainer_id(s);
        sid = 0;
        src->national = pd_gbs_links(s);
        src->linkRs = pd_gbs_time_capsule(s);
        src->english = false;
    } else if (side->gba) {
        const struct pd_save* s = side->gba;
        snprintf(side->family, sizeof side->family, "%s", GBA[s->f->kind]);
        tid = pd_save_trainer_id(s);
        sid = pd_save_secret_id(s);
        src->national = pd_save_national_dex(s);
        src->linkRs = s->f->linkRsFlag < 0 || pd_save_flag(s, s->f->linkRsFlag);
        src->english = side->code[0] && side->code[strlen(side->code) - 1] == 'E';
    } else {
        const struct pd_ds_save* s = side->ds;
        const char* f = s->l.kind == PD_DS_HGSS ? "HGSS" : s->l.kind == PD_DS_PLATINUM ? "PT" : s->l.kind == PD_DS_DP ? "DP" : s->l.kind == PD_DS_BW ? "BW" : "B2W2";
        snprintf(side->family, sizeof side->family, "%s", f);
        tid = pd_ds_trainer_id(s);
        sid = pd_ds_secret_id(s);
        src->national = src->linkRs = true;
        src->english = false;
        for (int i = 2000; side->cart && i > 0 && !src->maxItem; i--)
            if (pd_ds_cart_item_pocket(side->cart, i) >= 0) src->maxItem = i;
    }
    snprintf(side->home, sizeof side->home, "%s/%s/%d/%d", side->code, side->family, tid, sid);
    src->home = side->home;
    src->title = side->title;
    src->code = side->code;
    src->family = side->family;
    src->rom = side->rom;
    src->language = language_of(side->code);
    return true;
}

// --- in ---

// A card's texts while it's on its way in (pd_vault_put copies them).
struct card_text { char ot[32], species[32], nickname[32], moves[4][32]; };

static void card_moves(const int moves[4], struct pd_ds_cart* cart, const struct pd_game* names, struct card_text* t) {
    int n = 0;
    for (int i = 0; i < 4; i++) t->moves[i][0] = 0;
    for (int i = 0; i < 4; i++) {
        if (!moves[i]) continue;
        const char* name = cart ? pd_ds_cart_move(cart, moves[i]) : NULL;
        if (name && *name) snprintf(t->moves[n], sizeof t->moves[n], "%s", name);
        else if (names) {
            char buf[32];
            snprintf(t->moves[n], sizeof t->moves[n], "%s", pd_move_name(names, moves[i], buf, sizeof buf));
        }
        else snprintf(t->moves[n], sizeof t->moves[n], "#%d", moves[i]);
        n++;
    }
}

static void card_of_gba(const struct pd_vault_side* side, int at, struct pd_vault_card* c, struct card_text* t) {
    const struct pd_save* s = side->gba;
    struct pd_box_mon b;
    struct pd_mon m;
    pd_save_record_at(s, at, &b);
    pd_save_mon_at(s, at, &m);
    const int sp = pd_box_mon_species(&b);
    c->personality = pd_box_mon_personality(&b);
    c->tid = (int) (pd_box_mon_ot_id(&b) & 0xFFFF);
    c->sid = (int) (pd_box_mon_ot_id(&b) >> 16);
    c->national = sp > 0 && sp < PD_SAVE_SPECIES ? pd_species_national[sp] : 0;
    c->form = 0;
    c->egg = pd_box_mon_egg(&b);
    c->level = pd_save_level_at(s, at);
    c->gender = pd_save_gender_of(sp, c->personality);
    c->nature = (int) (c->personality % 25);
    c->shiny = pd_save_is_shiny(c->personality, pd_box_mon_ot_id(&b));
    snprintf(t->species, sizeof t->species, "%s", sp > 0 && sp < pd_species_names_count && pd_species_names[sp] ? pd_species_names[sp] : "");
    snprintf(t->nickname, sizeof t->nickname, "%.31s", c->egg || !m.nickname[0] ? t->species : m.nickname);
    pd_box_mon_ot_name(&b, t->ot, sizeof t->ot);
    int moves[4];
    for (int i = 0; i < 4; i++) moves[i] = pd_box_mon_move(&b, i);
    card_moves(moves, NULL, side->names, t);
}

static bool ds_at(const struct pd_ds_save* s, int at, struct pd_ds_mon* m) {
    if (at == PD_AT_NONE) return false;
    bool ok = PD_AT_IS_PARTY(at) ? pd_ds_party_mon(s, PD_AT_PARTY_INDEX(at), m)
                                 : pd_ds_box_mon(s, at / PD_SAVE_BOX_SLOTS, at % PD_SAVE_BOX_SLOTS, m);
    return ok && !m->empty;
}

static void card_of_ds(const struct pd_vault_side* side, int at, const struct pd_ds_mon* m, struct pd_vault_card* c, struct card_text* t) {
    struct pd_ds_species_data d;
    c->personality = m->pid;
    c->tid = m->otTid;
    c->sid = m->otSid;
    c->national = m->species;
    c->form = m->form;
    c->egg = m->egg;
    c->level = m->level;
    if (!PD_AT_IS_PARTY(at) && !m->egg && side->cart && pd_ds_cart_base_form(side->cart, m->species, m->form, d.base, &d.growth)) {
        int level = pd_ds_level_for(d.growth, m->exp);
        if (level > 0) c->level = level;
    }
    c->gender = m->gender;
    c->nature = m->nature;
    c->shiny = pd_ds_shiny(m);
    const char* name = side->cart ? pd_ds_cart_species(side->cart, m->species) : NULL;
    snprintf(t->species, sizeof t->species, "%s", name && *name ? name : pd_ds_save_species_name(m->species));
    snprintf(t->nickname, sizeof t->nickname, "%s", m->nickname[0] ? m->nickname : t->species);
    snprintf(t->ot, sizeof t->ot, "%s", m->otName);
    card_moves(m->moves, side->cart, NULL, t);
}

static void card_of_gb(const struct pd_vault_side* side, const struct pd_gbm* m, struct pd_vault_card* c, struct card_text* t) {
    const struct pd_gbs_cart* cart = side->gb->cart;
    const int dvs = pd_gbm_dv_word(cart->gen, m);
    c->gameBoy = true;
    c->tid = pd_gbm_ot_id(cart, m);
    c->sid = c->form = c->nature = 0;
    c->personality = (uint64_t) m->rec[0] << 32 | (uint64_t) c->tid << 16 | (uint64_t) dvs; // gbMonKey
    c->national = pd_gbm_species(cart, m);
    c->egg = pd_gbm_egg(cart, m);
    c->level = pd_gbm_level(cart, m);
    c->gender = pd_gbm_gender(cart, m);
    c->shiny = (dvs & 0x2FFF) == 0x2AAA; // in Gen 1 too: one the Time Capsule makes shiny
    pd_gbs_species_name(cart, c->national, t->species, sizeof t->species);
    pd_gbm_nickname(cart, m, t->nickname, sizeof t->nickname);
    if (!t->nickname[0]) memcpy(t->nickname, t->species, sizeof t->nickname);
    pd_gbm_ot(cart, m, t->ot, sizeof t->ot);
    int moves[4];
    for (int i = 0; i < 4; i++) moves[i] = pd_gbm_move(cart, m, i);
    card_moves(moves, NULL, &cart->names, t);
}

bool pd_vault_look_at(const struct pd_vault_side* side, int at, struct pd_vault_look* out) {
    struct card_text t;
    memset(out, 0, sizeof *out);
    if (at == PD_AT_NONE) return false;
    if (side->ds) {
        struct pd_ds_mon m;
        if ((PD_AT_IS_PARTY(at) && PD_AT_PARTY_INDEX(at) >= pd_ds_party_count(side->ds)) || !ds_at(side->ds, at, &m)) return false;
        card_of_ds(side, at, &m, &out->card, &t);
    } else if (side->gb) {
        struct pd_gbm m;
        if (!pd_gbs_mon(side->gb, at, &m)) return false;
        card_of_gb(side, &m, &out->card, &t);
    } else {
        struct pd_box_mon m;
        if (PD_AT_IS_PARTY(at) && PD_AT_PARTY_INDEX(at) >= pd_save_party_count(side->gba)) return false;
        if (!pd_save_record_at(side->gba, at, &m) || pd_box_mon_empty(&m)) return false;
        card_of_gba(side, at, &out->card, &t);
    }
    memcpy(out->ot, t.ot, sizeof out->ot);
    memcpy(out->species, t.species, sizeof out->species);
    memcpy(out->nickname, t.nickname, sizeof out->nickname);
    memcpy(out->moves, t.moves, sizeof out->moves);
    out->card.ot = out->ot;
    out->card.species = out->species;
    out->card.nickname = out->nickname;
    for (int i = 0; i < 4; i++) out->card.moves[i] = out->moves[i];
    return true;
}

const char* pd_vault_deposit_blocker(const struct pd_vault_side* side, int at, char* buf, size_t len) {
    if (side->ds) {
        if (at == PD_AT_NONE) return "There's no Pokémon there";
        return PD_AT_IS_PARTY(at) ? pd_ds_store_blocker(side->ds, -1, PD_AT_PARTY_INDEX(at))
                                  : pd_ds_store_blocker(side->ds, at / PD_SAVE_BOX_SLOTS, at % PD_SAVE_BOX_SLOTS);
    }
    if (side->gb) return pd_gbs_leaving_blocker(&(struct pd_gbs_side) { side->gb, side->title }, at, buf, len);
    struct pd_box_mon m;
    if (!pd_save_record_at(side->gba, at, &m) || pd_box_mon_empty(&m)) return "There's no Pokémon there";
    if (pd_box_mon_bad_egg(&m)) return "A Bad Egg can't be traded";
    if (pd_save_is_mail(pd_box_mon_item(&m)) || pd_box_mon_item(&m) == PD_SAVE_ENIGMA_BERRY)
        return "Mail and Enigma Berries stay with their save: take it off in the game first";
    const struct pd_trade_side t = { side->gba, side->title, "" };
    return pd_save_leaving_blocker(&t, at, buf, len);
}

const char* pd_vault_deposit(struct pd_vault* v, int place, struct pd_vault_side* side, int at, const char* day, char* buf, size_t len) {
    const char* why = pd_vault_deposit_blocker(side, at, buf, len);
    if (why) return why;
    if (place < 0 || pd_vault_free_place(v, place) != place) return "That slot isn't empty";
    struct pd_vault_mon mon;
    struct card_text text;
    memset(&mon, 0, sizeof mon);
    // The Vault first, on the record as it will leave: whatever is refused after that is taken back.
    if (side->ds) {
        struct pd_ds_mon m;
        int abilities[2] = { 0, 0 };
        if (!ds_at(side->ds, at, &m)) return "There's no Pokémon there";
        card_of_ds(side, at, &m, &mon.card, &text);
        if (side->cart) pd_ds_cart_abilities(side->cart, m.species, abilities);
        const int kind = m.heldItem ? pd_ds_bag_kind_of(side->ds, side->cart ? pd_ds_cart_item_pocket(side->cart, m.heldItem) : -1) : 0;
        if (kind < 0) return "That item's pocket can't be read here";
        const int box = PD_AT_IS_PARTY(at) ? -1 : at / PD_SAVE_BOX_SLOTS, slot = PD_AT_IS_PARTY(at) ? PD_AT_PARTY_INDEX(at) : at % PD_SAVE_BOX_SLOTS;
        why = pd_ds_store(side->ds, box, slot, kind, abilities[0], mon.record);
        mon.len = 136;
    } else if (side->gb) {
        struct pd_gbm m;
        pd_gbs_mon(side->gb, at, &m);
        card_of_gb(side, &m, &mon.card, &text);
        const int item = pd_gbm_item(side->gb->cart, &m);
        if (item && !pd_gbs_return_item(side->gb, item)) return "The bag has no room for it";
        if (item) m.rec[1] = 0;
        mon.len = pd_gbm_encode(side->gb->cart, &m, mon.record);
        pd_gbs_take_out(side->gb, at);
    } else {
        struct pd_box_mon m;
        pd_save_record_at(side->gba, at, &m);
        card_of_gba(side, at, &mon.card, &text);
        const int item = pd_box_mon_item(&m);
        if (item && !pd_save_return_item(side->gba, item)) return "The bag has no room for it";
        if (item) m.data[2] = m.data[3] = 0;
        pd_box_mon_encode(&m, mon.record);
        why = pd_save_take_out_at(side->gba, at);
        mon.len = 80;
    }
    if (why) return why;
    mon.card.ot = text.ot;
    mon.card.species = text.species;
    mon.card.nickname = text.nickname;
    for (int i = 0; i < 4; i++) mon.card.moves[i] = text.moves[i];
    return pd_vault_put(v, place, &mon, &side->src, day) ? NULL : PD_VAULT_BROKEN;
}

// --- out ---

static bool same(uint32_t pidA, uint32_t otA, bool shedA, uint32_t pidB, uint32_t otB, bool shedB) {
    return pidA == pidB && otA == otB && shedA == shedB; // SaveMon.sameAs: Shedinja is its Ninjask's twin
}

int pd_vault_side_boxes(const struct pd_vault_side* side) {
    return side->gb ? pd_gbs_boxes(side->gb) : side->ds ? side->ds->l.boxes : PD_SAVE_BOXES;
}

// Every Pokémon of a save, one at a time: [i] from 0; false past the last one ([has] = this place holds one).
static bool each(const struct pd_vault_side* side, int i, bool* has, uint32_t* pid, uint32_t* ot, int* national) {
    const int boxes = pd_vault_side_boxes(side);
    if (i >= PD_SAVE_PARTY + boxes * PD_SAVE_BOX_SLOTS) return false;
    const int at = i < PD_SAVE_PARTY ? PD_AT_PARTY(i) : i - PD_SAVE_PARTY;
    if (side->ds) {
        struct pd_ds_mon m;
        *has = !(PD_AT_IS_PARTY(at) && i >= pd_ds_party_count(side->ds)) && ds_at(side->ds, at, &m);
        if (*has) *pid = m.pid, *ot = m.otId, *national = m.species;
    } else if (side->gb) { // no personality: its DVs
        struct pd_gbm m;
        *has = pd_gbs_mon(side->gb, at, &m);
        const int gen = side->gb->cart->gen;
        if (*has) *pid = (uint32_t) pd_gbm_dv_word(gen, &m), *ot = (uint32_t) pd_gbm_trainer(gen, &m), *national = pd_gbm_national(gen, &m);
    } else {
        struct pd_box_mon m;
        *has = !(PD_AT_IS_PARTY(at) && i >= pd_save_party_count(side->gba)) && pd_save_record_at(side->gba, at, &m) && !pd_box_mon_empty(&m);
        if (*has) {
            const int sp = pd_box_mon_species(&m);
            *pid = pd_box_mon_personality(&m);
            *ot = pd_box_mon_ot_id(&m);
            *national = sp > 0 && sp < PD_SAVE_SPECIES ? pd_species_national[sp] : 0;
        }
    }
    return true;
}

// A Game Boy one has only its trainer and DVs, and may have evolved.
static bool holds_gb(const struct pd_vault_side* side, int national, int tid, uint32_t dvs) {
    bool has;
    uint32_t dv, ot;
    int is;
    for (int i = 0; each(side, i, &has, &dv, &ot, &is); i++)
        if (has && dv == dvs && (int) ot == tid && pd_gbs_same_line(side->gb->cart, national, is)) return true;
    return false;
}

bool pd_vault_is_in(const struct pd_vault_card* card, const struct pd_vault_side* side) {
    bool has;
    uint32_t pid, ot;
    int national;
    if (card->gameBoy || side->gb) return card->gameBoy && side->gb && holds_gb(side, card->national, card->tid, (uint32_t) (card->personality & 0xFFFF));
    for (int i = 0; each(side, i, &has, &pid, &ot, &national); i++)
        if (has && pid == card->personality && (int) (ot & 0xFFFF) == card->tid && (int) (ot >> 16) == card->sid) return true;
    return false;
}

static bool holds(const struct pd_vault_side* side, const uint8_t* record, int recordLen) {
    uint32_t mine, mineOt, pid, ot;
    int mineSpecies, national;
    bool has;
    if (side->gb) {
        struct pd_gbm m;
        const int gen = pd_gbm_decode(record, recordLen, &m);
        return holds_gb(side, pd_gbm_national(gen, &m), pd_gbm_trainer(gen, &m), (uint32_t) pd_gbm_dv_word(gen, &m));
    }
    if (side->ds) {
        struct pd_ds_mon m;
        pd_ds_read_record(record, false, NULL, &m);
        mine = m.pid, mineOt = m.otId, mineSpecies = m.species;
    } else {
        struct pd_box_mon m;
        pd_box_mon_read(&m, record);
        const int sp = pd_box_mon_species(&m);
        mine = pd_box_mon_personality(&m), mineOt = pd_box_mon_ot_id(&m), mineSpecies = sp > 0 && sp < PD_SAVE_SPECIES ? pd_species_national[sp] : 0;
    }
    for (int i = 0; each(side, i, &has, &pid, &ot, &national); i++)
        if (has && same(mine, mineOt, mineSpecies == SHEDINJA, pid, ot, national == SHEDINJA)) return true;
    return false;
}

// [mon]'s record as [to] would take it, or why it wouldn't (Vault.arriving).
static const char* arriving(const struct pd_vault_mon* mon, const struct pd_vault_source* src, const struct pd_vault_side* to, uint8_t out[PD_VAULT_RECORD_MAX],
                            int* outLen, char* buf, size_t len) {
    const int gen = pd_vault_generation(to->family), from = pd_vault_generation(src->family);
    memcpy(out, mon->record, (size_t) mon->len);
    *outLen = mon->len;
    if (!strcmp(src->home, to->home)) return NULL;
    if (from <= 2 && gen <= 2) {
        struct pd_gbm m;
        if (pd_gbm_decode(out, mon->len, &m) != from) return "That Pokémon can't be read";
        const char* why = pd_gbs_arriving(from, src->national, src->linkRs, src->title, &(struct pd_gbs_side) { to->gb, to->title }, &m, buf, len);
        if (!why) *outLen = pd_gbm_encode(to->gb->cart, &m, out);
        return why;
    }
    if (from <= 2) return "A Game Boy Pokémon only goes to another Game Boy game";
    if (from > gen) return "A Pokémon can't go back to an older game";
    if (pd_vault_is_hack(src->family)) {
        pd_trf(buf, len, "{0} and {1} can't link", to->title, src->title, NULL, NULL);
        return buf;
    }
    if (from == gen && gen == 3) {
        struct pd_box_mon m;
        pd_box_mon_read(&m, out);
        if (pd_box_mon_empty(&m)) return "That Pokémon can't be read";
        struct pd_trade_side side = { to->gba, to->title, "" };
        return pd_save_incoming_blocker(&m, src->code, src->national, src->linkRs, src->title, &side, buf, len);
    }
    struct pd_ds_mon m;
    if (from == gen) {
        pd_ds_read_record(out, false, NULL, &m);
        if (m.empty) return "That Pokémon can't be read";
        if (m.badEgg || !m.checksumOk) return "A Bad Egg can't be traded";
        if (gen == 5) return NULL;
        if (m.species == 172 && m.form == 1) return "This Pichu can't be traded";
        if (to->ds->l.kind == PD_DS_DP && m.form && (m.species == 479 || m.species == 492)) {
            pd_trf(buf, len, "{0} doesn't have this form", to->title, NULL, NULL, NULL);
            return buf;
        }
        return NULL;
    }
    if (from == 3) {
        struct pd_box_mon g3;
        uint8_t record[136];
        pd_box_mon_read(&g3, out);
        if (pd_box_mon_empty(&g3)) return "That Pokémon can't be read";
        const char* why = pd_ds_palpark_blocker(&g3);
        if (why) return why;
        if (gen == 4 && !pd_ds_national_dex(to->ds)) {
            pd_trf(buf, len, "{0} needs its National Pokédex for Pal Park", to->title, NULL, NULL, NULL);
            return buf;
        }
        if (src->language != to->src.language) {
            pd_trf(buf, len, "Pal Park only takes a GBA game in {0}'s language", to->title, NULL, NULL, NULL);
            return buf;
        }
        const int version = pd_ds_palpark_version(src->code);
        *outLen = 136;
        why = gen == 4 ? pd_ds_palpark_record_for(to->ds, &g3, version, record) : pd_ds_palpark_record(&g3, version, src->language, record);
        if (why) return why;
        memcpy(out, record, 136);
        if (gen == 4) return NULL;
    }
    pd_ds_read_record(out, false, NULL, &m);
    if (m.empty) return "That Pokémon can't be read";
    const char* why = pd_ds_transfer_blocker(&m, !strcmp(src->family, "HGSS"));
    if (why) return why;
    if (!pd_ds_national_dex(to->ds)) {
        pd_trf(buf, len, "{0} needs its National Pokédex for Poké Transfer", to->title, NULL, NULL, NULL);
        return buf;
    }
    if (src->language != to->src.language) {
        pd_trf(buf, len, "Poké Transfer only takes a game in {0}'s language", to->title, NULL, NULL, NULL);
        return buf;
    }
    uint8_t record[136];
    why = pd_ds_transfer_record(out, record);
    if (!why) memcpy(out, record, 136);
    return why;
}

static const char* check(const struct pd_vault* v, int place, const struct pd_vault_side* to, uint8_t record[PD_VAULT_RECORD_MAX], int* recordLen, bool* home,
                         char* buf, size_t len) {
    const struct pd_vault_mon* mon = place < 0 ? NULL : pd_vault_at(v, place / PD_VAULT_BOX, place % PD_VAULT_BOX);
    if (!mon) return "There's no Pokémon there";
    const struct pd_vault_source* src = pd_vault_source_of(v, mon);
    const char* why = arriving(mon, src, to, record, recordLen, buf, len);
    *home = !strcmp(src->home, to->home);
    // Going home is never refused: a save with two copies of one Pokémon would keep the stored one out for good.
    if (!why && to->gb) {
        struct pd_gbm m;
        why = pd_gbm_decode(record, *recordLen, &m) == to->gb->cart->gen ? pd_gbs_receive_blocker(to->gb, &m) : "That Pokémon can't be read";
    }
    return why ? why : !*home && holds(to, record, *recordLen) ? "This save already has that Pokémon" : NULL;
}

const char* pd_vault_withdraw_blocker(const struct pd_vault* v, int place, const struct pd_vault_side* to, char* buf, size_t len) {
    uint8_t record[PD_VAULT_RECORD_MAX];
    int recordLen;
    bool home;
    return check(v, place, to, record, &recordLen, &home, buf, len);
}

static bool box_empty(const struct pd_vault_side* to, int at) {
    if (to->gb) {
        int box = at / PD_SAVE_BOX_SLOTS, slot = at % PD_SAVE_BOX_SLOTS;
        return box < pd_gbs_boxes(to->gb) && slot < PD_GBS_BOX_SLOTS && slot >= pd_gbs_box_count(to->gb, box);
    }
    if (to->ds) return at < to->ds->l.boxes * PD_SAVE_BOX_SLOTS && pd_ds_slot_empty(to->ds, at / PD_SAVE_BOX_SLOTS, at % PD_SAVE_BOX_SLOTS);
    struct pd_box_mon m;
    return at < PD_SAVE_BOXES * PD_SAVE_BOX_SLOTS && (!pd_save_record_at(to->gba, at, &m) || pd_box_mon_empty(&m));
}

const char* pd_vault_withdraw(struct pd_vault* v, int place, struct pd_vault_side* to, int at, const char* day, int* landed, char* buf, size_t len) {
    uint8_t record[PD_VAULT_RECORD_MAX];
    int recordLen;
    bool home;
    const char* why = check(v, place, to, record, &recordLen, &home, buf, len);
    if (why) return why;
    const int places = pd_vault_side_boxes(to) * PD_SAVE_BOX_SLOTS;
    if (at == PD_AT_NONE) {
        at = 0;
        while (at < places && !box_empty(to, at)) at++;
        if (at == places) return "The PC is full";
    } else if (at < 0 || !box_empty(to, at)) return "That slot isn't empty";
    // [mon] and its source move as it leaves: its game's code first.
    char code[8];
    snprintf(code, sizeof code, "%s", pd_vault_source_of(v, pd_vault_at(v, place / PD_VAULT_BOX, place % PD_VAULT_BOX))->code);
    // The Vault first: it keeps what left, so a refusal after this loses nothing.
    if (!pd_vault_take_out(v, place, to->home, to->title, day)) return "Out of memory.";
    if (to->ds) {
        struct pd_ds_mon m;
        why = pd_ds_put_record(to->ds, at / PD_SAVE_BOX_SLOTS, at % PD_SAVE_BOX_SLOTS, record);
        pd_ds_read_record(record, false, NULL, &m);
        if (!why && !home && !m.egg) pd_ds_register_caught(to->ds, record);
    } else if (to->gb) {
        struct pd_gbm m;
        pd_gbm_decode(record, recordLen, &m);
        at = pd_gbs_receive(to->gb, at / PD_SAVE_BOX_SLOTS, &m, !home);
        if (at == PD_AT_NONE) why = "This box is full";
    } else if (!pd_save_receive(to->gba, at, record, home ? NULL : code)) why = "That slot isn't empty";
    if (why) return PD_VAULT_BROKEN;
    if (landed) *landed = at;
    return NULL;
}
