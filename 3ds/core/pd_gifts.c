// WONDER CARDS in a DS save: pd_gifts.h. The formats and their traps are in the app's GiftCards.kt and docs/notes/saves.md; a
// change to how something is read or written goes in both.
#include "pd_gifts.h"

#include <stdio.h>
#include <string.h>

enum { CARD4 = 0x358, GIFT4 = 0x104, CARD5 = 0xCC };

static const char NOT_A_CARD[] = "This isn't a Wonder Card file for a DS game";
static const char OTHER_GAME[] = "This card is for another game";
static const char DAMAGED[] = "This card is damaged";
static const char UNKNOWN_KIND[] = "This kind of gift can't be added";
static const char HAD[] = "This save already had this card";
static const char FULL[] = "The game has no room for another card. Throw one away in its Mystery Gift menu first";

static unsigned u16(const uint8_t* b) { return (unsigned) (b[0] | b[1] << 8); }
static uint32_t u32(const uint8_t* b) { return (uint32_t) b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) b[3] << 24; }
static void put16(uint8_t* b, unsigned v) { b[0] = (uint8_t) v; b[1] = (uint8_t) (v >> 8); }
static void put32(uint8_t* b, uint32_t v) { put16(b, v & 0xFFFF); put16(b + 2, v >> 16); }

static bool bit(const uint8_t* flags, int id) { return flags[id / 8] >> (id & 7) & 1; }
static void set_bit(uint8_t* flags, int id) { flags[id / 8] |= (uint8_t) (1 << (id & 7)); }

static bool has_species(const struct pd_gifts* g, int id) { return g->cart.species(g->cart.ctx, id); }
static bool has_move(const struct pd_gifts* g, int id) { return !id || g->cart.move(g->cart.ctx, id); }
static int pocket_of(const struct pd_gifts* g, int item) { return g->cart.pocket(g->cart.ctx, item); }

// A title, without the spaces around it.
static void title_text(const uint8_t* b, int chars, bool gen5, char out[PD_GIFT_TITLE]) {
    pd_ds_text(b, chars, gen5, out, PD_GIFT_TITLE);
    size_t n = strlen(out), at = 0;
    while (at < n && (unsigned char) out[at] <= ' ') at++;
    while (n - at >= 3 && !memcmp(out + at, "\xE3\x80\x80", 3)) at += 3;
    for (;;) {
        if (n > at && (unsigned char) out[n - 1] <= ' ') n--;
        else if (n - at >= 3 && !memcmp(out + n - 3, "\xE3\x80\x80", 3)) n -= 3;
        else break;
    }
    memmove(out, out + at, n - at);
    out[n - at] = 0;
}

// --- Diamond, Pearl, Platinum, HeartGold and SoulSilver ---
// 2048 flags for the cards received, 8 gifts waiting for the delivery person, 3 cards. A gift holds the place of the card it came
// with in two bits: Platinum and HG / SS count from 0 (3: none), Diamond / Pearl from 1 (0: none), and those two mark a used place
// with a word of its own, right after the flags. The others go by the gift's kind and keep a CRC of the block after it.

enum {
    GIFTS = 8, CARDS = 3,
    UNLOCKED = 0x7FF, // the last flag is the menu's own switch
    DAYS_TO_2000 = 10957,
    MANAPHY = 490, OAKS_LETTER = 452, MEMBER_CARD = 454, AZURE_FLUTE = 455, SECRET_KEY = 467, LOCK_CAPSULE = 533,
    POKETCH_APPS = 25, COURSES = 27,
};
#define USED 0xEDB88320u

struct album4 {
    uint8_t* base;
    enum pd_ds_kind kind;
    bool marked;
    int crc; // where the block's own CRC is in it, 0 = none
    uint8_t *gifts, *cards;
};
static struct album4 album4_of(const struct pd_gifts* g) {
    struct album4 a = { .kind = g->s->l.kind };
    a.marked = a.kind == PD_DS_DP;
    a.base = g->s->general + (a.kind == PD_DS_HGSS ? 0x9D3C : a.kind == PD_DS_PLATINUM ? 0xB4C0 : 0xA6D0);
    a.crc = a.kind == PD_DS_HGSS ? 0x1680 : a.kind == PD_DS_PLATINUM ? 0x132C : 0; // Platinum's is rounded up by the game
    a.gifts = a.base + 0x100 + (a.marked ? 4 * (GIFTS + CARDS) : 0);
    a.cards = a.gifts + GIFTS * GIFT4;
    return a;
}
static uint8_t* mark(const struct album4* a, int place) { return a->base + 0x100 + 4 * place; }
static bool used_kind(const struct album4* a, unsigned kind) { return kind >= 1 && kind < (a->kind == PD_DS_HGSS ? 16 : 14); }
static bool gift_used(const struct album4* a, int i) { return a->marked ? u32(mark(a, i)) != 0 : used_kind(a, u16(a->gifts + i * GIFT4)); }
static bool card_used(const struct album4* a, int i) {
    return a->marked ? u32(mark(a, GIFTS + i)) != 0 : used_kind(a, u16(a->cards + i * CARD4));
}
static int first_card(const struct album4* a) { return a->marked ? 1 : 0; }
static int no_card(const struct album4* a) { return a->marked ? 0 : 3; }

static bool sound4(const struct album4* a) {
    if (!a->marked) return u16(a->base + a->crc) == pd_ds_crc(a->base, a->crc);
    for (int i = 0; i < GIFTS + CARDS; i++)
        if (u32(mark(a, i)) && u32(mark(a, i)) != USED) return false;
    return true;
}

static const char* item4(const struct pd_gifts* g, uint32_t id, struct pd_gift* out) {
    if (!id || id > 0xFFFF || pocket_of(g, (int) id) < 0) return OTHER_GAME;
    *out = (struct pd_gift) { PD_GIFT_ITEM, (int) id, false };
    return NULL;
}

// What the gift at [b] hands over, checked against this cart.
static const char* gift4(const struct pd_gifts* g, const uint8_t* b, struct pd_gift* out) {
    const enum pd_ds_kind kind = g->s->l.kind;
    memset(out, 0, sizeof *out);
    switch (u16(b)) {
        case 1: case 2: {
            struct pd_ds_mon m;
            pd_ds_record(b + 8, false, &m);
            if (m.empty || m.badEgg) return DAMAGED;
            bool known = has_species(g, m.species) && (!m.heldItem || pocket_of(g, m.heldItem) >= 0);
            for (int i = 0; i < 4; i++) known = known && has_move(g, m.moves[i]);
            if (!known) return OTHER_GAME;
            *out = (struct pd_gift) { PD_GIFT_MON, m.species, u16(b) == 2 || m.egg };
            return NULL;
        }
        case 3: return item4(g, u32(b + 4), out);
        case 7: *out = (struct pd_gift) { PD_GIFT_MON, MANAPHY, true }; return NULL;
        // Three events that start with an item, and Platinum's fourth. HG / SS have the kinds but not the places.
        case 8: return kind == PD_DS_HGSS ? OTHER_GAME : item4(g, MEMBER_CARD, out);
        case 9: return kind == PD_DS_HGSS ? OTHER_GAME : item4(g, OAKS_LETTER, out);
        case 10: return kind == PD_DS_HGSS ? OTHER_GAME : item4(g, AZURE_FLUTE, out);
        case 11:
            if (kind != PD_DS_PLATINUM) return OTHER_GAME;
            if (u32(b + 4) >= POKETCH_APPS) return DAMAGED;
            *out = (struct pd_gift) { PD_GIFT_POKETCH, (int) u32(b + 4), false };
            return NULL;
        case 12: return kind != PD_DS_PLATINUM ? OTHER_GAME : item4(g, SECRET_KEY, out);
        case 14:
            if (kind != PD_DS_HGSS) return OTHER_GAME;
            if (b[4] >= COURSES) return DAMAGED;
            *out = (struct pd_gift) { PD_GIFT_WALKER, b[4], false };
            return NULL;
        // Battle rules, decorations, a film's Pokémon, a photo: not checked against a real card, so not taken.
        default: return UNKNOWN_KIND;
    }
}

static int card_id4(const uint8_t* b) { return (int) u16(b + 0x150); }
static bool switch4(const uint8_t* b, int n) { return b[0x152] >> n & 1; }
static bool has_card4(const struct pd_gift_card* c) { return c->len == CARD4 && switch4(c->bytes, 2); }

static int held4(const struct pd_gifts* g, struct pd_gift_held* out) {
    const struct album4 a = album4_of(g);
    int n = 0, links[GIFTS];
    for (int i = 0; i < GIFTS; i++) links[i] = gift_used(&a, i) ? (int) (u16(a.gifts + i * GIFT4 + 2) & 3) : -1;
    for (int c = 0; c < CARDS; c++) {
        if (!card_used(&a, c)) continue;
        struct pd_gift_held* h = &out[n++];
        memset(h, 0, sizeof *h);
        title_text(a.cards + c * CARD4 + 0x104, 36, false, h->title);
        if (gift4(g, a.cards + c * CARD4, &h->gift)) h->gift.kind = PD_GIFT_UNKNOWN;
        for (int i = 0; i < GIFTS; i++) h->waiting |= links[i] == c + first_card(&a);
    }
    for (int i = 0; i < GIFTS && n < PD_GIFTS_HELD; i++) {
        const int c = links[i] - first_card(&a);
        if (links[i] < 0 || (c >= 0 && c < CARDS && card_used(&a, c))) continue;
        struct pd_gift_held* h = &out[n++];
        memset(h, 0, sizeof *h);
        if (gift4(g, a.gifts + i * GIFT4, &h->gift)) h->gift.kind = PD_GIFT_UNKNOWN;
        h->waiting = true;
    }
    return n;
}

static const char* read4(const struct pd_gifts* g, const uint8_t* file, size_t len, struct pd_gift_card* out) {
    const struct album4 a = album4_of(g);
    if (len == CARD5) return OTHER_GAME;
    if (len != CARD4 && len != GIFT4) return NOT_A_CARD;
    const unsigned kind = u16(file);
    if (!used_kind(&a, kind)) return kind >= 1 && kind <= 15 ? OTHER_GAME : NOT_A_CARD;
    const char* why = gift4(g, file, &out->gift);
    if (why) return why;
    memcpy(out->bytes, file, len);
    out->len = (int) len;
    if (len == GIFT4) // a bare gift says nothing of the games it's for: only what every one of them hands out
        return kind == 1 || kind == 2 || kind == 3 || kind == 7 ? NULL : UNKNOWN_KIND;
    const int id = card_id4(file);
    if (id >= UNLOCKED) return DAMAGED;
    uint32_t games = u32(file + 0x14C);
    if (id >= 100 && id <= 152) games |= 1u << 12 | 1u << 7 | 1u << 8; // the games' own exception: these work in the later three too
    if (games && !(games >> g->version & 1)) return OTHER_GAME;
    // The one item HG / SS keep apart from the rest: the delivery person never has it.
    if (a.kind == PD_DS_HGSS && has_card4(out) && kind == 3 && out->gift.id == LOCK_CAPSULE) return UNKNOWN_KIND;
    title_text(file + 0x104, 36, false, out->title);
    return NULL;
}

static const char* refusal4(const struct pd_gifts* g, const struct pd_gift_card* card) {
    const struct album4 a = album4_of(g);
    int cards = 0, gifts = 0;
    for (int i = 0; i < CARDS; i++) cards += card_used(&a, i);
    for (int i = 0; i < GIFTS; i++) gifts += gift_used(&a, i);
    if (!g->s->general[g->s->l.dex + g->s->l.nationalDex - 1]) return "Mystery Gift opens once you have the Pokédex"; // pokedexObtained
    if (card->len == CARD4 && switch4(card->bytes, 0) && bit(a.base, card_id4(card->bytes))) return HAD;
    if (has_card4(card) && cards == CARDS) return FULL;
    if (gifts == GIFTS) return "Pick up the gifts that are waiting first";
    return NULL;
}

static void put_gift4(const struct album4* a, const uint8_t* b, int link) {
    int place = 0;
    while (gift_used(a, place)) place++; // refusal4 made sure of one
    memcpy(a->gifts + place * GIFT4, b, GIFT4);
    put16(a->gifts + place * GIFT4 + 2, (u16(b + 2) & ~3u) | (unsigned) link);
    if (a->marked) put32(mark(a, place), USED);
}

static void put4(struct pd_gifts* g, const struct pd_gift_card* card, long days) {
    const struct album4 a = album4_of(g);
    uint8_t b[CARD4];
    memcpy(b, card->bytes, sizeof b);
    if (card->len == CARD4) set_bit(a.base, card_id4(b));
    if (has_card4(card)) {
        b[0x350] = 0;                       // passed on: never
        if (!switch4(b, 4)) b[0x348] = 0;   // a card that can't be passed on
        put32(b + 0x354, (uint32_t) (days - DAYS_TO_2000));
        int place = 0;
        while (card_used(&a, place)) place++;
        memcpy(a.cards + place * CARD4, b, CARD4);
        if (a.marked) put32(mark(&a, GIFTS + place), USED);
        if (switch4(b, 3)) put_gift4(&a, b, place + first_card(&a));
    } else put_gift4(&a, b, no_card(&a));
    // The main menu sets this once the option shows, as it does when an event's gift is there to receive.
    set_bit(a.base, UNLOCKED);
    if (a.crc) put16(a.base + a.crc, pd_ds_crc(a.base, a.crc));
}

// --- Black, White, Black 2 and White 2 ---
// A block of its own: 2048 flags, then 12 cards, encrypted with the seed that ends it. A card's number stays set in the flags when
// it's thrown away; bit 1 of its last byte is set once the gift is picked up.

enum {
    BLOCK5 = 0x1C800, BLOCK5_LEN = 0xA94, SEED5 = 0xA90, CARDS5 = 12, FLAGS5 = 2048,
    SWITCHES5 = 0xB4, PICKED_UP = 2, KEY_ITEMS5 = 4, LIBERTY_PASS = 574,
};

static void crypt5(const struct pd_gifts* g, uint8_t* p) {
    uint32_t s = u32(g->s->general + BLOCK5 + SEED5);
    for (int i = 0; i < SEED5; i += 2) {
        s = s * 0x41C64E6D + 0x6073;
        put16(p + i, u16(p + i) ^ s >> 16);
    }
}
static void plain5(const struct pd_gifts* g, uint8_t p[SEED5]) {
    memcpy(p, g->s->general + BLOCK5, SEED5);
    crypt5(g, p);
}
static uint8_t* card5(uint8_t* p, int i) { return p + 0x100 + i * CARD5; }
static bool all_zero(const uint8_t* b, size_t len) {
    while (len) if (b[--len]) return false;
    return true;
}
static int card_id5(const uint8_t* c) { return (int) u16(c + 0xB0); }

static const char* gift5(const struct pd_gifts* g, const uint8_t* c, struct pd_gift* out) {
    const bool sequel = g->s->l.kind == PD_DS_B2W2;
    memset(out, 0, sizeof *out);
    if (c[0xB3] == 1) {
        const int species = (int) u16(c + 0x1A), held = (int) u16(c + 0x10);
        if (!species) return DAMAGED;
        bool known = has_species(g, species) && (!held || pocket_of(g, held) >= 0);
        for (int i = 0; i < 4; i++) known = known && has_move(g, (int) u16(c + 0x12 + i * 2));
        // The forms only the sequels have.
        const bool newForm = species == 641 || species == 642 || (species >= 645 && species <= 647);
        if (!known || (!sequel && c[0x1C] && newForm)) return OTHER_GAME;
        *out = (struct pd_gift) { PD_GIFT_MON, species, c[0x5C] != 0 };
        return NULL;
    }
    if (c[0xB3] == 2) {
        const int item = (int) u16(c), pocket = item ? pocket_of(g, item) : -1;
        // The only key item handed out: Black / White's pass.
        if (pocket < 0 || (pocket == KEY_ITEMS5 && (item != LIBERTY_PASS || sequel))) return OTHER_GAME;
        *out = (struct pd_gift) { PD_GIFT_ITEM, item, false };
        return NULL;
    }
    return UNKNOWN_KIND;
}

static int held5(const struct pd_gifts* g, struct pd_gift_held* out) {
    uint8_t p[SEED5];
    plain5(g, p);
    int n = 0;
    for (int i = 0; i < CARDS5; i++) {
        const uint8_t* c = card5(p, i);
        if (all_zero(c, CARD5)) continue;
        struct pd_gift_held* h = &out[n++];
        memset(h, 0, sizeof *h);
        title_text(c + 0x60, 37, true, h->title);
        if (gift5(g, c, &h->gift)) h->gift.kind = PD_GIFT_UNKNOWN;
        h->waiting = !(c[SWITCHES5] & PICKED_UP);
    }
    return n;
}

static const char* read5(const struct pd_gifts* g, const uint8_t* file, size_t len, struct pd_gift_card* out) {
    if (len == CARD4 || len == GIFT4) return OTHER_GAME;
    if (len != CARD5 || file[0xB3] < 1 || file[0xB3] > 3) return NOT_A_CARD;
    const char* why = gift5(g, file, &out->gift);
    if (why) return why;
    if (card_id5(file) < 1 || card_id5(file) >= FLAGS5) return DAMAGED;
    memcpy(out->bytes, file, len);
    out->len = (int) len;
    title_text(file + 0x60, 37, true, out->title);
    return NULL;
}

static const char* refusal5(const struct pd_gifts* g, const struct pd_gift_card* card) {
    uint8_t p[SEED5];
    plain5(g, p);
    if (bit(p, card_id5(card->bytes))) return HAD;
    for (int i = 0; i < CARDS5; i++)
        if (all_zero(card5(p, i), CARD5)) return NULL;
    return FULL;
}

static void put5(struct pd_gifts* g, const struct pd_gift_card* card, int year, int month, int day) {
    uint8_t p[SEED5], c[CARD5];
    plain5(g, p);
    memcpy(c, card->bytes, sizeof c);
    set_bit(p, card_id5(c));
    c[SWITCHES5] &= (uint8_t) ~PICKED_UP; // a card copied out of a save says it was picked up there
    if (!u16(c + 0xAE)) {
        c[0xAC] = (uint8_t) day;
        c[0xAD] = (uint8_t) month;
        put16(c + 0xAE, (unsigned) year);
    }
    int place = 0;
    while (!all_zero(card5(p, place), CARD5)) place++;
    memcpy(card5(p, place), c, CARD5);
    crypt5(g, p);
    memcpy(g->s->general + BLOCK5, p, SEED5);
}

// --- both ---

bool pd_gifts_open(struct pd_gifts* g, struct pd_ds_save* s, const struct pd_gift_cart* cart, const char* code) {
    static const struct { char code[4]; uint8_t version; } VERSIONS[] = { { "IPK", 7 }, { "IPG", 8 }, { "ADA", 10 }, { "APA", 11 }, { "CPU", 12 } };
    memset(g, 0, sizeof *g);
    if (!s || !s->general) return false;
    g->s = s;
    g->cart = *cart;
    if (s->l.gen5) { // by the file as it was read: the block's CRC is written with the save
        const uint8_t* b = s->raw + BLOCK5;
        return u16(b + BLOCK5_LEN + 2) == pd_ds_crc(b, BLOCK5_LEN);
    }
    for (size_t i = 0; i < sizeof VERSIONS / sizeof *VERSIONS; i++)
        if (!strncmp(code, VERSIONS[i].code, 3)) g->version = VERSIONS[i].version;
    const struct album4 a = album4_of(g);
    return g->version && sound4(&a);
}

int pd_gifts_held(const struct pd_gifts* g, struct pd_gift_held out[PD_GIFTS_HELD]) { return g->s->l.gen5 ? held5(g, out) : held4(g, out); }

const char* pd_gifts_pick_up(const struct pd_gifts* g) {
    return g->s->l.gen5 ? "The delivery person in a Pokémon Center has the gift" : "The delivery person in a Poké Mart has the gift";
}

const char* pd_gifts_read(const struct pd_gifts* g, const uint8_t* file, size_t len, struct pd_gift_card* out) {
    memset(out, 0, sizeof *out);
    return g->s->l.gen5 ? read5(g, file, len, out) : read4(g, file, len, out);
}

const char* pd_gifts_refusal(const struct pd_gifts* g, const struct pd_gift_card* card) {
    return g->s->l.gen5 ? refusal5(g, card) : refusal4(g, card);
}

// The days from 1970-01-01.
static long epoch_days(int y, int m, int d) {
    y -= m <= 2;
    const long era = y / 400, yoe = y - era * 400, doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
    return era * 146097 + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468;
}

const char* pd_gifts_add(struct pd_gifts* g, const struct pd_gift_card* card, int year, int month, int day) {
    const char* why = pd_gifts_refusal(g, card);
    if (why) return why;
    if (g->s->l.gen5) put5(g, card, year, month, day);
    else put4(g, card, epoch_days(year, month, day));
    g->s->dirty = true;
    return NULL;
}
