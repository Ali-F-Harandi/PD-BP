// DS cart names and icons (core/pd_ds_art.c). PD_DS_ROM = a cart (read in place), PD_DS_GAME = its game code (IPKE),
// PD_DS_ICONS = a folder for icon PNGs, PD_DS_SAVE = a save whose party is printed with names.
#include "../core/pd_ds_art.h"
#include "../core/pd_ds_cart.h"
#include "../desktop/pd_png.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <time.h>

static int fails;
static size_t reads, readBytes;

#define CHECK(c, ...) \
    do { \
        if (!(c)) { \
            printf("FAIL line %d: ", __LINE__); \
            printf(__VA_ARGS__); \
            printf("\n"); \
            fails++; \
        } \
    } while (0)

static size_t file_read(void* ctx, uint32_t off, void* buf, size_t len) {
    FILE* f = ctx;
    if (fseek(f, (long) off, SEEK_SET)) return 0;
    reads++;
    readBytes += len;
    return fread(buf, 1, len, f);
}

static double now(void) {
    struct timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (double) t.tv_sec * 1000 + (double) t.tv_nsec / 1e6;
}

static bool printable(const char* s) {
    if (!*s) return false;
    for (; *s; s++)
        if ((unsigned char) *s < 0x20) return false;
    return true;
}

static void write_icon(const char* dir, const char* tag, const uint32_t* argb) {
    enum { SCALE = 8, N = PD_DS_ICON * SCALE };
    uint32_t* px = malloc(N * N * sizeof *px);
    for (int y = 0; y < N; y++)
        for (int x = 0; x < N; x++) {
            uint32_t c = argb[(y / SCALE) * PD_DS_ICON + x / SCALE];
            px[y * N + x] = (c >> 24) ? (c & 0xFFFFFF) : (((x / 8 + y / 8) & 1) ? 0xC8C8C8 : 0xE8E8E8);
        }
    char path[512];
    snprintf(path, sizeof path, "%s/%s.png", dir, tag);
    printf("icon %s %s\n", path, pd_png_write(path, N, N, px) ? "written" : "NOT written");
    free(px);
}

static void level_unit_check(void) {
    struct pd_ds_art* a = calloc(1, sizeof *a);
    memset(a->growth, 0xFF, sizeof a->growth);
    a->personalOk = true;
    a->growth[25] = 0;
    a->growth[1] = 3;
    a->growth[2] = 5;
    CHECK(pd_ds_level_from_exp(a, 25, 0) == 1, "level 1 at 0 exp");
    CHECK(pd_ds_level_from_exp(a, 25, 1000) == 10, "medium fast 1000 = Lv10");
    CHECK(pd_ds_level_from_exp(a, 25, 999) == 9, "medium fast 999 = Lv9");
    CHECK(pd_ds_level_from_exp(a, 25, 1000000) == 100, "medium fast 1000000 = Lv100");
    CHECK(pd_ds_level_from_exp(a, 25, 4000000000u) == 100, "capped at 100");
    CHECK(pd_ds_level_from_exp(a, 1, 1059860) == 100, "medium slow Lv100");
    CHECK(pd_ds_level_from_exp(a, 1, 1059859) == 99, "medium slow just under Lv100");
    CHECK(pd_ds_level_from_exp(a, 2, 1250000) == 100, "slow Lv100");
    CHECK(pd_ds_level_from_exp(a, 2, 1249999) == 99, "slow just under Lv100");
    a->personalOk = false;
    a->growth[25] = 0xFF;
    CHECK(pd_ds_level_from_exp(a, 3, 1000) == 0, "no personal data = unknown");
    free(a);
}

// --- crafted carts: files that lie about their sizes and offsets must be refused, never read past ---

struct mem { uint8_t* b; size_t len, cap; };

static void mem_put(struct mem* m, size_t at, const void* src, size_t n) {
    if (at + n > m->cap) {
        size_t cap = (at + n) * 2;
        m->b = realloc(m->b, cap);
        memset(m->b + m->cap, 0, cap - m->cap);
        m->cap = cap;
    }
    memcpy(m->b + at, src, n);
    if (at + n > m->len) m->len = at + n;
}

static void mem_u16(struct mem* m, size_t at, uint32_t v) {
    uint8_t b[2] = { (uint8_t) v, (uint8_t) (v >> 8) };
    mem_put(m, at, b, 2);
}

static void mem_u32(struct mem* m, size_t at, uint32_t v) {
    mem_u16(m, at, v & 0xFFFF);
    mem_u16(m, at + 2, v >> 16);
}

static size_t mem_read(void* ctx, uint32_t off, void* buf, size_t len) {
    const struct mem* m = ctx;
    if (off >= m->len) return 0;
    if (len > m->len - off) len = m->len - off;
    memcpy(buf, m->b + off, len);
    return len;
}

// A NARC of [n] members (bytes, sizes); [btafAt] moves its BTAF header offset (0x10 normally).
static void narc(struct mem* out, const uint8_t* const* members, const size_t* sizes, int n, uint32_t btafAt) {
    memset(out, 0, sizeof *out);
    mem_put(out, 0, "NARC", 4);
    mem_u16(out, 4, 0xFFFE);
    mem_u16(out, 6, 0x0100);
    mem_u16(out, 0x0C, btafAt);
    mem_u16(out, 0x0E, 3);
    size_t btaf = 0x10, btafLen = 12 + (size_t) n * 8;
    mem_put(out, btaf, "BTAF", 4);
    mem_u32(out, btaf + 4, (uint32_t) btafLen);
    mem_u16(out, btaf + 8, (uint32_t) n);
    size_t at = 0;
    for (int i = 0; i < n; i++) {
        mem_u32(out, btaf + 12 + i * 8, (uint32_t) at);
        mem_u32(out, btaf + 16 + i * 8, (uint32_t) (at + sizes[i]));
        at += sizes[i];
    }
    size_t btnf = btaf + btafLen;
    mem_put(out, btnf, "BTNF", 4);
    mem_u32(out, btnf + 4, 0x10);
    mem_u32(out, btnf + 8, 4);
    mem_u16(out, btnf + 12, 0);
    mem_u16(out, btnf + 14, 1);
    size_t gmif = btnf + 0x10;
    mem_put(out, gmif, "GMIF", 4);
    mem_u32(out, gmif + 4, (uint32_t) (8 + at));
    at = 0;
    for (int i = 0; i < n; i++) {
        mem_put(out, gmif + 8 + at, members[i], sizes[i]);
        at += sizes[i];
    }
    mem_u32(out, 8, (uint32_t) out->len);
}

// A cart holding /a/0/0/2 and /a/0/0/7 (Black's message and icon archives): [msg] and [icons].
static void cart(struct mem* c, const struct mem* msg, const struct mem* icons) {
    memset(c, 0, sizeof *c);
    // FNT: directories 0xF000 (root) .. 0xF003 (a/0/0), each a main entry then its sub-table.
    struct mem fnt = { 0 };
    const char* names[4] = { "a", "0", "0", NULL };
    size_t sub = 4 * 8;
    for (int d = 0; d < 4; d++) {
        mem_u32(&fnt, d * 8, (uint32_t) sub);
        mem_u16(&fnt, d * 8 + 4, 0);
        mem_u16(&fnt, d * 8 + 6, d ? 0xF000 + d - 1 : 4);
        uint8_t e[8];
        if (names[d]) {
            e[0] = 0x80 | 1;
            e[1] = (uint8_t) names[d][0];
            e[2] = (uint8_t) (0xF001 + d);
            e[3] = (uint8_t) ((0xF001 + d) >> 8);
            e[4] = 0;
            mem_put(&fnt, sub, e, 5);
            sub += 5;
        } else {
            uint8_t f[5] = { 1, '2', 1, '7', 0 };
            mem_put(&fnt, sub, f, 5);
            sub += 5;
        }
    }
    uint32_t fntOff = 0x200, fatOff = (uint32_t) (fntOff + ((fnt.len + 3) & ~3u));
    uint32_t data = fatOff + 16;
    mem_u32(c, 0x40, fntOff);
    mem_u32(c, 0x44, (uint32_t) fnt.len);
    mem_u32(c, 0x48, fatOff);
    mem_u32(c, 0x4C, 16);
    mem_put(c, 0x0C, "IRBO", 4);
    mem_put(c, fntOff, fnt.b, fnt.len);
    mem_u32(c, fatOff, data);
    mem_u32(c, fatOff + 4, (uint32_t) (data + msg->len));
    mem_u32(c, fatOff + 8, (uint32_t) (data + msg->len));
    mem_u32(c, fatOff + 12, (uint32_t) (data + msg->len + icons->len));
    mem_put(c, data, msg->b, msg->len);
    mem_put(c, data + msg->len, icons->b, icons->len);
    free(fnt.b);
}

static void crafted_check(void) {
    // A Gen 5 message file: 3000 lines that all point at one 200-code line of 3-byte characters (more than the pool
    // holds), and one whose offset wraps past 4 GB.
    enum { LINES = 3000, CODES = 200 };
    struct mem m5 = { 0 };
    mem_u16(&m5, 0, 1);
    mem_u16(&m5, 2, LINES + 1);
    mem_u32(&m5, 0x0C, 0x10);
    size_t text = 0x10 + 4 + (size_t) (LINES + 1) * 8;
    for (int k = 0; k < LINES; k++) {
        mem_u32(&m5, 0x10 + 4 + (size_t) k * 8, (uint32_t) (text - 0x10));
        mem_u16(&m5, 0x10 + 8 + (size_t) k * 8, CODES);
    }
    mem_u32(&m5, 0x10 + 4 + (size_t) LINES * 8, 0xFFFFFFE0u);
    mem_u16(&m5, 0x10 + 8 + (size_t) LINES * 8, 0x10);
    // Codes stored so that, keyed backwards from the last one (which always decodes to 0xFFFF, the end), every other
    // one is U+3042.
    uint16_t raw[CODES];
    uint32_t keys[CODES];
    uint32_t k0 = 0x1234;
    raw[CODES - 1] = (uint16_t) (k0 ^ 0xFFFF);
    uint32_t kk = k0;
    for (int j = CODES - 1; j >= 0; j--) {
        keys[j] = kk;
        kk = ((kk >> 3) | (kk << 13)) & 0xFFFF;
    }
    for (int j = 0; j < CODES - 1; j++) raw[j] = (uint16_t) (0x3042 ^ keys[j]);
    for (int j = 0; j < CODES; j++) mem_u16(&m5, text + (size_t) j * 2, raw[j]);

    // A Gen 4 message file of 2 lines, the second past the file's end.
    struct mem m4 = { 0 };
    mem_u16(&m4, 0, 2);
    mem_u16(&m4, 2, 0);
    mem_u32(&m4, 4, 20);
    mem_u32(&m4, 8, 1);
    mem_u32(&m4, 12, 0xFFFFFFF0u);
    mem_u32(&m4, 16, 0x7FFFFFFFu);
    mem_u16(&m4, 20, 0xFFFF ^ 596947u);

    // An NCLR whose TTLP sits at the member's last bytes (4096: the buffer's size).
    static uint8_t nclr[4096];
    memcpy(nclr + 4092, "TTLP", 4);

    const uint8_t* msgs[2] = { m4.b, m5.b };
    size_t msgSizes[2] = { m4.len, m5.len };
    const uint8_t* icons[1] = { nclr };
    size_t iconSizes[1] = { sizeof nclr };
    struct mem msgNarc, iconNarc, c;
    narc(&msgNarc, msgs, msgSizes, 2, 0x10);
    narc(&iconNarc, icons, iconSizes, 1, 0x10);
    cart(&c, &msgNarc, &iconNarc);
    struct pd_ds_art* a = calloc(1, sizeof *a);
    CHECK(!pd_ds_art_open(a, mem_read, &c, PD_DS_BLACK), "TTLP at the member's end refused");
    CHECK(a->msg.count == 2, "the message archive opened (%u)", a->msg.count);
    struct pd_msg msg;
    CHECK(pd_msg_load5(&msg, &a->msg, 1), "gen 5 file loads");
    CHECK(msg.count == LINES + 1 && msg.poolBytes <= m5.len * 2 + 8, "gen 5 pool kept to its size (%u bytes)", msg.poolBytes);
    CHECK(!strcmp(pd_msg_line(&msg, LINES), ""), "the wrapping line is empty");
    CHECK(!strcmp(pd_msg_line(&msg, LINES - 1), ""), "a line with no room left is empty");
    CHECK(!strncmp(pd_msg_line(&msg, 0), "\xE3\x81\x82\xE3\x81\x82", 6), "the first line decodes");
    pd_msg_free(&msg);
    CHECK(pd_msg_load(&msg, &a->msg, 0), "gen 4 file loads");
    CHECK(msg.count == 2 && !strcmp(pd_msg_line(&msg, 1), ""), "a line past the end is empty");
    pd_msg_free(&msg);

    // A NARC whose BTAF header offset points past the bytes read with it.
    struct mem bad, c2;
    narc(&bad, msgs, msgSizes, 2, 0xFFFF);
    cart(&c2, &bad, &iconNarc);
    CHECK(!pd_ds_art_open(a, mem_read, &c2, PD_DS_BLACK), "BTAF offset 0xFFFF refused");
    CHECK(a->msg.count == 0, "no message archive from it");
    free(a);
    free(m5.b);
    free(m4.b);
    free(msgNarc.b);
    free(iconNarc.b);
    free(c.b);
    free(bad.b);
    free(c2.b);
}

int main(void) {
    level_unit_check();
    crafted_check();
    const char* rom = getenv("PD_DS_ROM");
    if (!rom || !*rom) {
        printf(fails ? "ds_art_test: %d failed (no PD_DS_ROM: cart reads skipped)\n" : "skipped (no PD_DS_ROM)\n", fails);
        return fails != 0;
    }
    const char* code = getenv("PD_DS_GAME");
    enum pd_ds_game game = pd_ds_game_from_code(code && *code ? code : "IPKE");
    FILE* f = fopen(rom, "rb");
    if (!f) {
        printf("cannot open %s\n", rom);
        return 1;
    }
    struct pd_ds_art* a = malloc(sizeof *a);
    double t0 = now();
    bool ok = pd_ds_art_open(a, file_read, f, game);
    double tOpen = now();
    printf("open: %s %.2f ms, %zu reads, %zu bytes; art struct %zu bytes\n", ok ? "ok" : "FAILED", tOpen - t0, reads, readBytes,
           sizeof *a);
    if (!ok) {
        printf("archives did not resolve for this cart\n");
        free(a);
        fclose(f);
        return 1;
    }
    printf("icon palettes: %d\n", a->palCount);

    const bool g5 = pd_ds_game_gen5(game);
    const int sp4[] = {1, 16, 155, 493, 494};
    const int sp5[] = {1, 495, 498, 501, 494, 649};
    const int* sp = g5 ? sp5 : sp4;
    const size_t nsp = g5 ? sizeof sp5 / sizeof *sp5 : sizeof sp4 / sizeof *sp4;
    for (size_t i = 0; i < nsp; i++) printf("species %d = \"%s\"\n", sp[i], pd_ds_species_name(a, sp[i]));
    const int mv[] = {33, 43, 108};
    for (size_t i = 0; i < sizeof mv / sizeof *mv; i++) printf("move %d = \"%s\"\n", mv[i], pd_ds_move_name(a, mv[i]));
    const int it[] = {1, 17};
    for (size_t i = 0; i < sizeof it / sizeof *it; i++) printf("item %d = \"%s\"\n", it[i], pd_ds_item_name(a, it[i]));
    double tNames = now();
    printf("names: all three tables %.2f ms (open + tables %.2f ms); RAM kept: species %u, moves %u, items %u bytes\n",
           tNames - tOpen, tNames - t0, pd_ds_names_ram(a, 0), pd_ds_names_ram(a, 1), pd_ds_names_ram(a, 2));

    CHECK(!strcmp(pd_ds_species_name(a, 1), "BULBASAUR") || !strcmp(pd_ds_species_name(a, 1), "Bulbasaur"), "species 1");
    for (size_t i = 0; i < (g5 ? nsp : nsp - 1); i++) CHECK(printable(pd_ds_species_name(a, sp[i])), "species %d", sp[i]);
    for (size_t i = 0; i < sizeof mv / sizeof *mv; i++) CHECK(printable(pd_ds_move_name(a, mv[i])), "move %d", mv[i]);
    for (size_t i = 0; i < sizeof it / sizeof *it; i++) CHECK(printable(pd_ds_item_name(a, it[i])), "item %d", it[i]);
    if (g5) {
        CHECK(!strcasecmp(pd_ds_species_name(a, 494), "VICTINI"), "494 is Victini");
        CHECK(!strcasecmp(pd_ds_species_name(a, 495), "SNIVY"), "495 is Snivy");
        CHECK(!strcasecmp(pd_ds_species_name(a, 498), "TEPIG"), "498 is Tepig");
        CHECK(!strcasecmp(pd_ds_species_name(a, 501), "OSHAWOTT"), "501 is Oshawott");
        CHECK(!strcasecmp(pd_ds_species_name(a, 649), "GENESECT"), "649 is Genesect");
        CHECK(!strcasecmp(pd_ds_move_name(a, 33), "TACKLE"), "move 33");
        CHECK(!strcasecmp(pd_ds_item_name(a, 17), "POTION"), "item 17");
        CHECK(!strcasecmp(pd_ds_item_name(a, 1), "MASTER BALL"), "item 1");
        CHECK(pd_ds_growth(a, 25) == 0 && pd_ds_growth(a, 143) == 5 && pd_ds_growth(a, 1) == 3 && pd_ds_growth(a, 494) == 5 &&
                  pd_ds_growth(a, 649) == 5 && pd_ds_growth(a, 495) == 3,
              "growth rates %d %d %d %d %d %d", pd_ds_growth(a, 25), pd_ds_growth(a, 143), pd_ds_growth(a, 1), pd_ds_growth(a, 494),
              pd_ds_growth(a, 649), pd_ds_growth(a, 495));
        CHECK(pd_ds_growth(a, 0) == -1 && pd_ds_growth(a, 650) == -1, "growth out of range");
        CHECK(pd_ds_level_from_exp(a, 25, 1000) == 10 && pd_ds_level_from_exp(a, 1, 1059860) == 100 && pd_ds_level_from_exp(a, 143, 1249999) == 99,
              "levels from EXP");
    } else {
        CHECK(!strcasecmp(pd_ds_species_name(a, 155), "CYNDAQUIL"), "155 is Cyndaquil");
        CHECK(!strcasecmp(pd_ds_species_name(a, 16), "PIDGEY"), "16 is Pidgey");
        CHECK(!strcasecmp(pd_ds_move_name(a, 33), "TACKLE"), "move 33");
        CHECK(!strcasecmp(pd_ds_move_name(a, 108), "SMOKESCREEN"), "move 108");
        CHECK(!strcasecmp(pd_ds_item_name(a, 1), "MASTER BALL"), "item 1");
        CHECK(!strcasecmp(pd_ds_item_name(a, 17), "POTION"), "item 17");

        CHECK(pd_ds_growth(a, 25) == 0 && pd_ds_growth(a, 143) == 5 && pd_ds_growth(a, 94) == 3 && pd_ds_growth(a, 1) == 3,
              "growth rates %d %d %d %d", pd_ds_growth(a, 25), pd_ds_growth(a, 143), pd_ds_growth(a, 94), pd_ds_growth(a, 1));
        CHECK(pd_ds_growth(a, 0) == -1 && pd_ds_growth(a, 494) == -1, "growth out of range");
    }

    // The save editor's stats for a form (Gen4GameData.stats on the app): Rotom's heat form and Deoxys's attack form take
    // their own records, the plain species its own, a form the cart has no record of the species'.
    struct pd_ds_cart* cart = pd_ds_cart_open(file_read, f, code && *code ? code : "IPKE");
    CHECK(cart != NULL, "the cart opens");
    if (cart) {
        uint8_t b[6], own[6];
        int g;
        static const uint8_t HEAT[6] = { 50, 65, 107, 86, 105, 107 }, ATTACK[6] = { 50, 180, 20, 150, 180, 20 };
        // Retail's numbering: Diamond / Pearl have Deoxys's and Wormadam's forms only; an hg-engine hack (Heartfelt Gold)
        // numbers its records its own way, so every form there takes its species' stats.
        bool retail = g5 || a->personal.count == 508 || a->personal.count == 501, dp = !g5 && a->personal.count == 501;
        CHECK(pd_ds_cart_base_form(cart, 479, 0, b, &g) && pd_ds_cart_base(cart, 479, own, &g) && !memcmp(b, own, 6), "Rotom's own stats");
        CHECK(pd_ds_cart_base_form(cart, 479, 1, b, &g) && !memcmp(b, retail && !dp ? HEAT : own, 6) && g == pd_ds_growth(a, 479),
              "Rotom's heat form %d %d %d", b[0], b[1], b[2]);
        CHECK(pd_ds_cart_base(cart, 386, own, &g) && pd_ds_cart_base_form(cart, 386, 1, b, &g) && !memcmp(b, retail ? ATTACK : own, 6),
              "Deoxys's attack form %d %d", b[1], b[2]);
        CHECK(pd_ds_cart_base_form(cart, 25, 3, b, &g) && pd_ds_cart_base(cart, 25, own, &g) && !memcmp(b, own, 6), "a form with no record");
        pd_ds_cart_close(cart);
    }

    double t1 = now();
    uint32_t icon[PD_DS_ICON * PD_DS_ICON];
    const char* dir = getenv("PD_DS_ICONS");
    const int ic4[] = {16, 155, 1, 493};
    const int ic5[] = {495, 498, 501, 649, 494, 1, 16};
    const int* ic = g5 ? ic5 : ic4;
    const size_t nic = g5 ? sizeof ic5 / sizeof *ic5 : sizeof ic4 / sizeof *ic4;
    for (size_t i = 0; i < nic; i++) {
        bool got = pd_ds_icon(a, ic[i], false, icon);
        CHECK(got, "icon %d", ic[i]);
        int opaque = 0;
        for (int k = 0; k < PD_DS_ICON * PD_DS_ICON; k++) opaque += (icon[k] >> 24) != 0;
        CHECK(!got || opaque > 100, "icon %d has %d opaque pixels", ic[i], opaque);
        if (got && dir && (g5 || ic[i] == 16 || ic[i] == 155)) {
            char tag[32];
            snprintf(tag, sizeof tag, "icon_%d", ic[i]);
            write_icon(dir, tag, icon);
        }
    }
    CHECK(pd_ds_icon(a, 0, true, icon), "egg icon");
    if (dir) write_icon(dir, "icon_egg", icon);
    CHECK(!pd_ds_icon(a, 0, false, icon) && !pd_ds_icon(a, g5 ? 651 : 495, false, icon), "out of range refused");
    printf("%zu icons: %.2f ms\n", nic + 1, now() - t1);

    // Places: a town per game from the app's English tables (Gen 4: a map header, Gen 5: a zone), every mapped id printable.
    {
        int map = game == PD_DS_HEARTGOLD || game == PD_DS_SOULSILVER ? 60 : game == PD_DS_PLATINUM ? 411
                  : game == PD_DS_BLACK2 || game == PD_DS_WHITE2                                  ? 427
                  : g5                                                                             ? 389
                                                                                                   : -1;
        const char* town = game == PD_DS_HEARTGOLD || game == PD_DS_SOULSILVER ? "NEW BARK TOWN" : game == PD_DS_PLATINUM ? "TWINLEAF TOWN"
                           : game == PD_DS_BLACK2 || game == PD_DS_WHITE2                                                ? "ASPERTIA CITY"
                                                                                                                         : "NUVEMA TOWN";
        if (map >= 0) {
            printf("place of map %d = \"%s\"\n", map, pd_ds_place_name(a, map));
            CHECK(!strcasecmp(pd_ds_place_name(a, map), town), "map %d is %s", map, town);
        }
        int named = 0;
        for (int m = 0; m < a->placeOfCount; m++) {
            const char* n = pd_ds_place_name(a, m);
            if (*n) named++;
            CHECK(!*n || printable(n), "map %d's place", m);
        }
        printf("places: %d of %d maps named, %u bytes\n", named, a->placeOfCount, pd_ds_names_ram(a, 3));
        CHECK(named > a->placeOfCount / 2, "most maps named (%d of %d)", named, a->placeOfCount);
        CHECK(!*pd_ds_place_name(a, -1) && !*pd_ds_place_name(a, a->placeOfCount), "out of range");
    }

    const char* savePath = getenv("PD_DS_SAVE");
    if (savePath && *savePath) {
        FILE* sf = fopen(savePath, "rb");
        uint8_t* buf = malloc(PD_DS_SAVE_SIZE + 0x1000);
        struct pd_ds_save* s = malloc(sizeof *s);
        size_t n = sf ? fread(buf, 1, PD_DS_SAVE_SIZE + 0x1000, sf) : 0;
        if (sf) fclose(sf);
        if (pd_ds_save_read(buf, n, game, s)) {
            printf("saved at map %d: \"%s\"\n", s->savedMap, pd_ds_place_name(a, s->savedMap));
            CHECK(*pd_ds_place_name(a, s->savedMap), "the saved map %d has a place", s->savedMap);
            printf("party of %d (%s):\n", s->partyCount, s->trainer);
            for (int i = 0; i < s->partyCount; i++) {
                const struct pd_ds_mon* m = &s->party[i];
                printf("  %s \"%s\" Lv%d item=%s moves:", m->egg ? "EGG" : pd_ds_species_name(a, m->species), m->nickname, m->level,
                       m->heldItem ? pd_ds_item_name(a, m->heldItem) : "-");
                for (int k = 0; k < 4; k++)
                    if (m->moves[k]) printf(" %s", pd_ds_move_name(a, m->moves[k]));
                printf("\n");
                CHECK(pd_ds_icon(a, m->species, m->egg, icon), "party icon %d", i);
                if (!m->egg) {
                    int lv = pd_ds_level_from_exp(a, m->species, m->exp);
                    printf("    exp %u growth %d -> Lv%d\n", m->exp, pd_ds_growth(a, m->species), lv);
                    CHECK(lv == m->level, "party %d: level from EXP %d, saved %d", i, lv, m->level);
                }
            }
        } else {
            printf("save not read\n");
            fails++;
        }
        for (int b = 0; b < s->boxCount; b++)
            for (int k = 0; k < PD_DS_BOX_SLOTS; k++) {
                const struct pd_ds_mon* m = &s->boxes[b].mons[k];
                if (m->empty || m->egg) continue;
                int lv = pd_ds_level_from_exp(a, m->species, m->exp);
                CHECK(lv >= 1 && lv <= 100, "box %d slot %d level %d", b + 1, k + 1, lv);
                for (int i = 0; i < s->partyCount; i++)
                    if (s->party[i].personality == m->personality)
                        CHECK(lv == s->party[i].level, "box %d slot %d: Lv%d from EXP, its party twin is Lv%d", b + 1, k + 1, lv, s->party[i].level);
            }
        free(buf);
        free(s);
    }

    pd_ds_art_close(a);
    free(a);
    fclose(f);
    printf(fails ? "FAILED: %d\n" : "ok\n", fails);
    return fails ? 1 : 0;
}
