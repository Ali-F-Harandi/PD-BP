// The Vault (pd_vault.c, pd_vault_moves.c): its file, written byte for byte as the app writes it, its edits, and Pokémon
// going in and out of real saves by the games' rules. Saves are given as CODE=save[=rom] and only read; none are in the repo.
//
//   build/pd_vault_test test/vault/sample.vault [BPRE=<.sav>] [IPKE=<.sav>=<.nds>] [BYTE=<.sav>=<.gbc>] ...
// sample2.vault beside it is the file's version 2: with Game Boy and 3DS Pokémon.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_sha1.h"
#include "../core/pd_vault_moves.h"

static int failures, checks;
#define CHECK(c, ...) do { checks++; if (!(c)) { failures++; printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)
#define DAY "2026-12-24"

static uint8_t* load(const char* path, size_t* len) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    uint8_t* b = malloc(0x100000 + 1);
    *len = fread(b, 1, 0x100000 + 1, f);
    fclose(f);
    return b;
}

// --- the file ---

static struct pd_vault_mon made(int i, int len) {
    static char words[8][32];
    struct pd_vault_mon m;
    memset(&m, 0, sizeof m);
    m.len = len;
    for (int k = 0; k < len; k++) m.record[k] = (uint8_t) (i * 31 + k * 7);
    m.card = (struct pd_vault_card) { .personality = 0xF0000000u + (uint32_t) i, .tid = 65535 - i, .sid = i, .national = 1 + i, .form = i % 3, .level = 1 + i % 100,
                                      .gender = i % 3, .nature = i % 25, .shiny = i % 5 == 0, .egg = i % 7 == 0 };
    snprintf(words[0], 32, "DAISY%d", i);
    snprintf(words[1], 32, "Testling%d", i);
    snprintf(words[2], 32, "N\xC3\xA9 \xE2\x99\x80 %d", i);
    for (int k = 0; k < 4; k++) {
        snprintf(words[3 + k], 32, "Move %d.%d", i, k);
        if (k >= i % 5) words[3 + k][0] = 0;
    }
    m.card.ot = words[0], m.card.species = words[1], m.card.nickname = words[2];
    for (int k = 0; k < 4; k++) m.card.moves[k] = words[3 + k];
    return m;
}

static void file(const char* sample, bool write) {
    uint8_t h[32];
    pd_sha256((const uint8_t*) "abc", 3, h);
    CHECK(h[0] == 0xBA && h[1] == 0x78 && h[31] == 0xAD, "SHA-256");
    struct pd_vault* v = pd_vault_new();
    struct pd_vault_source gba = { "BPEE/E/1/2", "Test Emerald", "BPEE", "E", "0012ABCD", 2, 0, true, true, true };
    struct pd_vault_source ds = { "IPKE/HGSS/3/4", "Test\tGold\\", "IPKE", "HGSS", "", 2, 536, true, true, false };
    for (int i = 0; i < 40; i++) {
        struct pd_vault_mon m = made(i, i % 2 ? 136 : 80);
        CHECK(pd_vault_put(v, i * 3, &m, i % 2 ? &ds : &gba, DAY), "put %d", i);
    }
    struct pd_vault_mon m = made(99, 80);
    CHECK(!pd_vault_put(v, 3, &m, &gba, DAY) && pd_vault_count(v) == 40, "a taken place takes nothing");
    CHECK(!pd_vault_put(v, PD_VAULT_BOXES_MAX * PD_VAULT_BOX, &m, &gba, DAY), "no such place");
    CHECK(pd_vault_take_out(v, 0, "X/E/1/1", "Another", DAY) && pd_vault_take_out(v, 3, "", "", DAY) && !pd_vault_take_out(v, 0, "", "", DAY), "out");
    CHECK(pd_vault_outs(v) == 2 && pd_vault_count(v) == 38, "outs");
    CHECK(pd_vault_move(v, 6, 0) && !pd_vault_at(v, 0, 6) && pd_vault_at(v, 0, 0)->record[0] == 62, "moved");
    CHECK(pd_vault_move(v, 0, 9) && pd_vault_at(v, 0, 9)->record[0] == 62 && pd_vault_at(v, 0, 0)->record[0] == 93, "swapped");
    size_t len = 0, again = 0;
    uint8_t* bytes = pd_vault_encode(v, &len);
    if (write) {
        FILE* f = fopen(sample, "wb");
        fwrite(bytes, 1, len, f);
        fclose(f);
    }
    size_t sampleLen = 0;
    uint8_t* kept = load(sample, &sampleLen);
    CHECK(kept && sampleLen == len && !memcmp(kept, bytes, len), "the same edits make the sample's bytes");
    free(kept);
    struct pd_vault* w = NULL;
    CHECK(pd_vault_parse(bytes, len, &w) == PD_VAULT_OK, "reads back");
    uint8_t* second = pd_vault_encode(w, &again);
    CHECK(second && again == len && !memcmp(second, bytes, len), "and writes the same bytes");
    CHECK(!strcmp(pd_vault_source_of(w, pd_vault_at(w, 0, 9))->title, "Test Emerald"), "its source");
    // Every byte of it changed is noticed; so is every length it could be cut to.
    int caught = 0, tried = 0;
    for (size_t i = 0; i < len; i += 1 + len / 400) {
        struct pd_vault* x = NULL;
        bytes[i] ^= 1;
        tried++;
        if (pd_vault_parse(bytes, len, &x) != PD_VAULT_OK) caught++;
        bytes[i] ^= 1;
        pd_vault_free(x);
        x = NULL;
        tried++;
        if (pd_vault_parse(bytes, i, &x) != PD_VAULT_OK) caught++;
        pd_vault_free(x);
    }
    CHECK(caught == tried, "damage: %d of %d noticed", caught, tried);
    CHECK(pd_vault_put_back(w, 0, 200, DAY) && pd_vault_outs(w) == 1 && pd_vault_at(w, 6, 20), "put back");
    free(second);
    free(bytes);
    pd_vault_free(w);
    pd_vault_free(v);
}

// Version 2: a record of every generation, a Game Boy one's 40-bit key, and version 1 again once none is left in it.
static void file2(const char* sample, bool write) {
    static const struct { const char *home, *title, *code, *family; int len, language; } OF[] = {
        { "APAE/RBY/1/0", "Test Red", "APAE", "RBY", 67, 2 },      { "BYTE/GSC/2/0", "Test Crystal", "BYTE", "GSC", 71, 2 },
        { "BPEE/E/1/2", "Test Emerald", "BPEE", "E", 80, 2 },      { "IPKE/HGSS/3/4", "Test Gold", "IPKE", "HGSS", 136, 2 },
        { "IRBO/BW/5/6", "Test Black", "IRBO", "BW", 136, 2 },     { "0004000000055d00/XY/7/8", "Test X", "0004000000055d00", "XY", 232, 2 },
        { "000400000011c400/ORAS/9/10", "Test Ruby", "000400000011c400", "ORAS", 232, 2 },
    };
    struct pd_vault* v = pd_vault_new();
    for (int i = 0; i < 21; i++) {
        const int k = i % 7;
        struct pd_vault_source src = { (char*) OF[k].home, (char*) OF[k].title, (char*) OF[k].code, (char*) OF[k].family, "", OF[k].language, k > 2 ? 500 + k : 0, true, true, k == 2 };
        struct pd_vault_mon m = made(i, OF[k].len);
        if (k < 2) m.card.personality = 0xFF00000000ull + (uint64_t) i, m.card.sid = m.card.nature = m.card.form = 0;
        CHECK(pd_vault_put(v, i * 2, &m, &src, DAY), "put %s", OF[k].family);
        m.len--;
        CHECK(!pd_vault_put(v, 100, &m, &src, DAY), "a record of another length than %s's", OF[k].family);
    }
    CHECK(pd_vault_take_out(v, 0, "BYTE/GSC/2/0", "Test Crystal", DAY) && pd_vault_take_out(v, 10, "", "", DAY), "out");
    size_t len = 0, again = 0, sampleLen = 0;
    uint8_t* bytes = pd_vault_encode(v, &len);
    CHECK(bytes && !memcmp(bytes, "pokedaisy-vault\t2\t", 18), "version 2");
    if (write) {
        FILE* f = fopen(sample, "wb");
        fwrite(bytes, 1, len, f);
        fclose(f);
    }
    uint8_t* kept = load(sample, &sampleLen);
    CHECK(kept && sampleLen == len && !memcmp(kept, bytes, len), "the same edits make the second sample's bytes");
    free(kept);
    struct pd_vault* w = NULL;
    CHECK(pd_vault_parse(bytes, len, &w) == PD_VAULT_OK, "version 2 reads back");
    uint8_t* second = w ? pd_vault_encode(w, &again) : NULL;
    CHECK(second && again == len && !memcmp(second, bytes, len), "and writes the same bytes");
    const struct pd_vault_mon *gb = pd_vault_at(w, 0, 2), *x = pd_vault_at(w, 0, 12);
    CHECK(gb && gb->len == 71 && gb->card.gameBoy && gb->card.personality == 0xFF00000001ull, "a Game Boy one's key");
    CHECK(x && x->len == 232 && !x->card.gameBoy, "a 3DS one");
    free(second);
    free(bytes);
    pd_vault_free(w);
    pd_vault_free(v);
}

// --- real saves ---

struct game {
    char code[5];
    uint8_t* bytes;
    size_t len;
    struct pd_save gba;
    struct pd_ds_save ds;
    struct pd_ds_cart* cart;
    struct pd_gbs gb;
    struct pd_gbs_cart gbCart;
    FILE* rom;
    bool isDs, isGb;
    struct pd_vault_side side;
};
static struct game games[16];
static int gameCount;

static size_t rom_read(void* ctx, uint32_t off, void* buf, size_t len) {
    return fseek(ctx, (long) off, SEEK_SET) ? 0 : fread(buf, 1, len, ctx);
}

static bool open_again(struct game* g, const uint8_t* bytes, size_t len) {
    if (g->isGb) {
        if (pd_gbs_parse(&g->gb, &g->gbCart, bytes, len)) return false;
        g->side.gb = &g->gb;
    } else if (g->isDs) {
        pd_ds_close(&g->ds);
        if (pd_ds_open(&g->ds, bytes, len)) return false;
        g->side.ds = &g->ds;
        g->side.cart = g->cart;
    } else {
        if (pd_save_parse(&g->gba, bytes, len, pd_save_layout_for(g->code)) || pd_save_mismatch(&g->gba)) return false;
        g->side.gba = &g->gba;
    }
    return pd_vault_side_read(&g->side, g->code, g->code, "");
}

static bool open_game(struct game* g, const char* arg) {
    char path[1024];
    snprintf(g->code, sizeof g->code, "%.4s", arg);
    snprintf(path, sizeof path, "%s", arg + 5);
    char* rom = strchr(path, '=');
    if (rom) *rom++ = 0;
    g->bytes = load(path, &g->len);
    if (!g->bytes) {
        printf("skip %s: no save\n", g->code);
        return false;
    }
    static uint8_t cart[2 * 1024 * 1024];
    if (rom && (g->rom = fopen(rom, "rb"))) {
        const size_t n = fread(cart, 1, sizeof cart, g->rom);
        char sha1[41];
        struct pd_sha1 sha;
        pd_sha1_init(&sha);
        pd_sha1_update(&sha, cart, n);
        pd_sha1_hex(&sha, sha1);
        g->isGb = pd_gbs_cart_read(&g->gbCart, sha1, cart, n);
        fclose(g->rom);
        g->rom = NULL;
    }
    g->isDs = !g->isGb && !pd_save_layout_for(g->code);
    if (g->isDs && rom && (g->rom = fopen(rom, "rb"))) g->cart = pd_ds_cart_open(rom_read, g->rom, g->code);
    if (g->isDs && !g->cart) {
        printf("skip %s: no cart\n", g->code);
        return false;
    }
    bool ok = open_again(g, g->bytes, g->len);
    if (!ok) printf("skip %s: not a save of its (never saved in?)\n", g->code);
    return ok;
}

static int boxes(const struct game* g) { return pd_vault_side_boxes(&g->side); }

// The record at [at], 0 = none there.
static int record(const struct game* g, int at, uint8_t out[232], int* item) {
    if (g->isGb) {
        struct pd_gbm m;
        if (!pd_gbs_mon(&g->gb, at, &m)) return 0;
        *item = pd_gbm_item(&g->gbCart, &m);
        return pd_gbm_encode(&g->gbCart, &m, out);
    }
    if (g->isDs) {
        struct pd_ds_mon m;
        bool ok = PD_AT_IS_PARTY(at) ? PD_AT_PARTY_INDEX(at) < pd_ds_party_count(&g->ds) && pd_ds_party_mon(&g->ds, PD_AT_PARTY_INDEX(at), &m)
                                     : pd_ds_box_mon(&g->ds, at / 30, at % 30, &m);
        if (!ok || m.empty) return 0;
        memcpy(out, m.raw, 136);
        *item = m.heldItem;
        return 136;
    }
    struct pd_box_mon m;
    if (PD_AT_IS_PARTY(at) && PD_AT_PARTY_INDEX(at) >= pd_save_party_count(&g->gba)) return 0;
    if (!pd_save_record_at(&g->gba, at, &m) || pd_box_mon_empty(&m)) return 0;
    pd_box_mon_encode(&m, out);
    *item = pd_box_mon_item(&m);
    return 80;
}

static int count(const struct game* g) {
    uint8_t r[232];
    int n = 0, item;
    for (int at = PD_AT_PARTY(5); at < boxes(g) * 30; at++) n += record(g, at, r, &item) > 0;
    return n;
}

static int bag_of(const struct game* g, int item) {
    int n = 0;
    if (g->isGb) {
        int items[64], counts[64];
        for (int p = 0; p < pd_gbs_pockets(&g->gb); p++) {
            int k = pd_gbs_stacks(&g->gb, (enum pd_gbs_pocket) p, items, counts, 64);
            for (int i = 0; i < k; i++) if (items[i] == item) n += counts[i];
        }
        return n;
    }
    if (g->isDs) {
        int kinds[8], pockets = pd_ds_bag_pockets(&g->ds, kinds), items[PD_DS_BAG_MAX_SLOTS], counts[PD_DS_BAG_MAX_SLOTS];
        for (int p = 0; p < pockets; p++) {
            int k = pd_ds_bag_stacks(&g->ds, kinds[p], items, counts, PD_DS_BAG_MAX_SLOTS);
            for (int i = 0; i < k; i++) if (items[i] == item) n += counts[i];
        }
        return n;
    }
    struct pd_stack st[64];
    for (int p = 0; p < PD_BAG_POCKETS; p++) {
        int k = pd_save_pocket(&g->gba, (enum pd_save_pocket) p, st, 64);
        for (int i = 0; i < k; i++) if (st[i].item == item) n += st[i].quantity;
    }
    return n;
}

// The save written the game's way and read again.
static void rebuilt(struct game* g) {
    static uint8_t out[PD_SAVE_MAX_SIZE];
    const char* why;
    if (g->isGb) {
        uint8_t* bytes = malloc(g->len);
        memcpy(bytes, g->bytes, g->len);
        why = pd_gbs_build(&g->gb, bytes, g->len);
        CHECK(!why, "%s builds: %s", g->code, why ? why : "");
        if (!why) CHECK(open_again(g, bytes, g->len), "%s opens again", g->code);
        free(bytes);
        return;
    }
    if (g->isDs) {
        uint8_t* bytes = NULL;
        size_t len = 0;
        why = pd_ds_build(&g->ds, &bytes, &len);
        CHECK(!why, "%s builds: %s", g->code, why ? why : "");
        if (!why) CHECK(open_again(g, bytes, len), "%s opens again", g->code);
        free(bytes);
        return;
    }
    size_t len = g->gba.rawLen;
    why = pd_save_build(&g->gba, out);
    CHECK(!why, "%s builds: %s", g->code, why ? why : "");
    if (!why) CHECK(open_again(g, out, len), "%s opens again", g->code);
}

static void there_and_back(struct game* g) {
    char buf[160];
    struct pd_vault* v = pd_vault_new();
    int went = 0, stayed = 0, held = 0, partied = 0;
    const int before = count(g);
    for (int k = 0; k < 6 + boxes(g) * 30; k++) { // the party from its end, as it closes up behind one that leaves
        // A Game Boy box closes up too.
        const int at = k < 6 ? PD_AT_PARTY(5 - k) : g->isGb ? boxes(g) * 30 - 1 - (k - 6) : k - 6;
        uint8_t was[232], now[232];
        int item = 0, none = 0, len = record(g, at, was, &item);
        if (!len) continue;
        const int bag = item ? bag_of(g, item) : 0;
        const char* why = pd_vault_deposit(v, went, &g->side, at, DAY, buf, sizeof buf);
        if (why) {
            stayed++;
            uint8_t still[232];
            CHECK(record(g, at, still, &none) == len && !memcmp(still, was, (size_t) len), "%s: refused (%s) and changed", g->code, why);
            CHECK(!item || bag_of(g, item) == bag, "%s: refused and the bag changed", g->code);
            continue;
        }
        const struct pd_vault_mon* m = pd_vault_at(v, went / 30, went % 30);
        CHECK(m && m->len == len, "%s: stored", g->code);
        if (item) {
            held++;
            CHECK(bag_of(g, item) == bag + 1, "%s: item %d back in the bag", g->code, item);
        } else CHECK(m && !memcmp(m->record, was, (size_t) len), "%s: byte for byte", g->code);
        if (!PD_AT_IS_PARTY(at) && !g->isGb) CHECK(!record(g, at, now, &none), "%s: its place is empty", g->code);
        went++;
        partied += PD_AT_IS_PARTY(at);
    }
    CHECK(count(g) == before - went && pd_vault_count(v) == went, "%s: none lost, none twice", g->code);
    rebuilt(g);
    CHECK(count(g) == before - went, "%s: written: %d of %d left", g->code, count(g), before - went);
    // The Vault through its file, then everything home.
    size_t len = 0;
    uint8_t* bytes = pd_vault_encode(v, &len);
    struct pd_vault* w = NULL;
    CHECK(pd_vault_parse(bytes, len, &w) == PD_VAULT_OK && pd_vault_count(w) == went, "%s: the Vault's file", g->code);
    free(bytes);
    for (int i = 0; i < went; i++) {
        uint8_t is[232], want[232];
        int at = PD_AT_NONE, none;
        const struct pd_vault_mon* m = pd_vault_at(w, i / 30, i % 30);
        const int n = m->len;
        memcpy(want, m->record, (size_t) n);
        const char* why = pd_vault_withdraw(w, i, &g->side, PD_AT_NONE, DAY, &at, buf, sizeof buf);
        CHECK(!why, "%s: home: %s", g->code, why ? why : "");
        if (why) continue;
        const bool same = record(g, at, is, &none) == n && !memcmp(is, want, (size_t) n);
        struct pd_gbm a, b;
        // One out of a Game Boy party has been healed by the PC: the rest of it is as it was.
        CHECK(same || (g->isGb && i < partied && pd_gbm_decode(is, n, &a) && pd_gbm_decode(want, n, &b) && !strcmp((char*) a.nick, (char*) b.nick) && a.listed == b.listed &&
                       pd_gbm_dv_word(g->gbCart.gen, &a) == pd_gbm_dv_word(g->gbCart.gen, &b) && pd_gbm_level(&g->gbCart, &a) == pd_gbm_level(&g->gbCart, &b)),
              "%s: home as it left", g->code);
    }
    CHECK(pd_vault_count(w) == 0 && pd_vault_outs(w) == went && count(g) == before, "%s: all home", g->code);
    rebuilt(g);
    CHECK(count(g) == before, "%s: all home, written", g->code);
    printf("%s: %d in the save, %d went in and came home (%d held an item), %d stayed\n", g->side.home, before, went, held, stayed);
    pd_vault_free(w);
    pd_vault_free(v);
    open_again(g, g->bytes, g->len);
}

// The copy here made one whose story allows trades: the saves tried are often early ones.
static void link_open(struct game* g) {
    if (!g->isGb) return;
    const int events = g->gbCart.gen == 1 ? 0x29F3 : g->code[0] == 'B' ? 0x2600 : 0x261F, flag = g->gbCart.gen == 1 ? 0x25 : 0x1F;
    g->gb.d[events + flag / 8] |= (uint8_t) (1 << flag % 8);
    if (g->gbCart.gen == 2) { // BILL met, and not today
        g->gb.d[events + 0x712 / 8] &= (uint8_t) ~(1 << 0x712 % 8);
        g->gb.d[g->code[0] == 'B' ? 0x27AC : 0x27D0] &= (uint8_t) ~8;
    }
    pd_vault_side_read(&g->side, g->code, g->code, "");
    CHECK(pd_gbs_links(&g->gb), "%s: its Cable Club is open", g->code);
}

static void across(struct game* a, struct game* b) {
    char buf[160], last[160] = "";
    struct pd_vault* v = pd_vault_new();
    int went = 0, refused = 0, i = 0;
    const int before = count(b);
    link_open(a);
    link_open(b);
    for (int k = 0; k < 6 + boxes(a) * 30; k++) {
        const int at = k < 6 ? PD_AT_PARTY(5 - k) : boxes(a) * 30 - 1 - (k - 6);
        uint8_t r[232];
        int item;
        if (record(a, at, r, &item) && !pd_vault_deposit(v, i, &a->side, at, DAY, buf, sizeof buf)) i++;
    }
    for (int k = 0; k < i; k++) {
        int at = PD_AT_NONE;
        const char* blocked = pd_vault_withdraw_blocker(v, k, &b->side, buf, sizeof buf);
        if (blocked) snprintf(last, sizeof last, "%s", blocked);
        const int had = count(b);
        const char* why = pd_vault_withdraw(v, k, &b->side, PD_AT_NONE, DAY, &at, buf, sizeof buf);
        CHECK(!blocked == !why || (why && !strcmp(why, "The PC is full")), "%s > %s: the blocker says %s, the move %s", a->code, b->code, blocked ? blocked : "yes", why ? why : "yes");
        CHECK(count(b) == had + !why && !pd_vault_at(v, k / 30, k % 30) == !why, "%s > %s: one place at a time", a->code, b->code);
        if (why) {
            refused++;
            continue;
        }
        went++;
        CHECK(pd_vault_is_in(&pd_vault_out(v, 0)->card, &b->side), "%s > %s: it's in the save", a->code, b->code);
    }
    rebuilt(b);
    CHECK(count(b) == before + went && pd_vault_count(v) == i - went && pd_vault_outs(v) == went, "%s > %s: none lost, none twice", a->code, b->code);
    printf("%s > %s: %d went, %d stayed%s%s\n", a->code, b->code, went, refused, last[0] ? ": " : "", last);
    pd_vault_free(v);
    open_again(a, a->bytes, a->len);
    open_again(b, b->bytes, b->len);
}

int main(int argc, char** argv) {
    bool write = argc > 2 && !strcmp(argv[2], "--write");
    if (argc < 2) return 2;
    file(argv[1], write);
    char second[1024];
    snprintf(second, sizeof second, "%.*s2.vault", (int) (strlen(argv[1]) - strlen(".vault")), argv[1]);
    file2(second, write);
    for (int i = 2; i < argc && gameCount < 16; i++)
        if (strlen(argv[i]) > 5 && argv[i][4] == '=' && open_game(&games[gameCount], argv[i])) gameCount++;
    for (int i = 0; i < gameCount; i++) there_and_back(&games[i]);
    for (int i = 0; i < gameCount; i++)
        for (int k = 0; k < gameCount; k++)
            if (i != k) across(&games[i], &games[k]);
    if (failures) printf("%d of %d checks failed\n", failures, checks);
    else printf("vault: ok (%d checks, %d saves)\n", checks, gameCount);
    return failures != 0;
}
