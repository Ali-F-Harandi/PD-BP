// WONDER CARDS (pd_gifts.c) on made-up saves and a made-up cart: where each byte goes and what's refused (the app's GiftCardsTest).
// Then, against the app's own answers on the carts and saves of this machine (GiftCardsRealTest with GIFT_DUMP=<folder>): thousands of
// cards read, some put in, and the save written byte for byte. The saves themselves are only ever read.
//
//   pd_gifts_test [<file> ...]
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_gifts.h"
#include "../core/pd_library.h"
#include "../core/pd_library_internal.h"
#include "../core/pd_library_saves_ds.h"

static int fails, checks;
static void check(bool ok, const char* what) {
    checks++;
    if (!ok) fails++, printf("FAIL %s\n", what);
}
static bool same(const char* a, const char* b) { return a == b || (a && b && !strcmp(a, b)); }
static void le(uint8_t* b, uint32_t v, int n) { for (int i = 0; i < n; i++) b[i] = (uint8_t) (v >> 8 * i); }
static uint32_t rd(const uint8_t* b, int n) { uint32_t v = 0; while (n--) v = v << 8 | b[n]; return v; }

// --- made up ---

static bool cart_species(void* ctx, int id) { (void) ctx; return id >= 1 && id <= 649; }
static bool cart_move(void* ctx, int id) { (void) ctx; return id <= 559; }
static int cart_pocket(void* ctx, int item) { (void) ctx; return item == 450 || item == 574 ? 4 : item >= 1 && item <= 536 ? 0 : -1; }
static const struct pd_gift_cart CART = { NULL, cart_species, cart_move, cart_pocket };

static struct pd_ds_save made(enum pd_ds_kind kind) {
    struct pd_ds_save s;
    memset(&s, 0, sizeof s);
    s.l.kind = kind;
    s.l.gen5 = kind == PD_DS_BW || kind == PD_DS_B2W2;
    s.l.dex = kind == PD_DS_HGSS ? 0x12B8 : kind == PD_DS_PLATINUM ? 0x1328 : 0x12DC;
    s.l.nationalDex = kind == PD_DS_HGSS ? 0x337 : kind == PD_DS_PLATINUM ? 0x31B : 0x139;
    s.general = calloc(1, 0x80000);
    if (s.l.gen5) {
        s.raw = calloc(1, 0x80000);
        le(s.general + 0x1C800 + 0xA90, 0x12345678, 4);
        uint32_t x = 0x12345678; // an empty block: zeroes, encrypted
        for (int i = 0; i < 0xA90; i += 2) x = x * 0x41C64E6D + 0x6073, le(s.general + 0x1C800 + i, x >> 16, 2);
        le(s.general + 0x1C800 + 0xA94 + 2, pd_ds_crc(s.general + 0x1C800, 0xA94), 2);
        memcpy(s.raw, s.general, 0x80000);
    } else s.general[s.l.dex + s.l.nationalDex - 1] = 1;
    return s;
}
static void unmake(struct pd_ds_save* s) { free(s->general), free(s->raw), memset(s, 0, sizeof *s); }
static void crc4(struct pd_ds_save* s, int at, int len) { le(s->general + at + len, pd_ds_crc(s->general + at, len), 2); }

// A Gen 4 card of [item], [switches]: 1 once only, 4 it has a card, 8 it gives the gift.
static void card4(uint8_t b[0x358], int item, int number, uint32_t games, int switches) {
    memset(b, 0, 0x358);
    le(b, 3, 2);
    le(b + 4, (uint32_t) item, 4);
    memset(b + 0x104, 0xFF, 72);
    le(b + 0x104, 0x12B, 2); // A
    le(b + 0x14C, games, 4);
    le(b + 0x150, (uint32_t) number, 2);
    b[0x152] = (uint8_t) switches;
}
static void card5(uint8_t b[0xCC], int item, int number) {
    memset(b, 0, 0xCC);
    le(b, (uint32_t) item, 2);
    le(b + 0x60, 'A', 2), le(b + 0x62, 0xFFFF, 2);
    le(b + 0xB0, (uint32_t) number, 2);
    b[0xB3] = 2;
}
static const char* put(struct pd_gifts* g, const uint8_t* file, size_t len) {
    struct pd_gift_card c;
    const char* why = pd_gifts_read(g, file, len, &c);
    return why ? why : pd_gifts_add(g, &c, 2010, 1, 11); // 3663 days after 2000-01-01
}
static bool open_made(struct pd_gifts* g, struct pd_ds_save* s, const char* code) { return pd_gifts_open(g, s, &CART, code); }

static void gen4(enum pd_ds_kind kind, const char* code, int at, int crcAt) {
    struct pd_ds_save s = made(kind);
    struct pd_gifts g;
    struct pd_gift_held held[PD_GIFTS_HELD];
    uint8_t c[0x358];
    check(!open_made(&g, &s, code), "a block without its CRC isn't the game's");
    crc4(&s, at, crcAt);
    check(!open_made(&g, &s, "XXXE"), "nor is another cart's");
    check(open_made(&g, &s, code) && pd_gifts_held(&g, held) == 0, "an empty album");
    uint8_t* was = malloc(0x80000);
    memcpy(was, s.general, 0x80000);
    card4(c, 17, 60, 0, 1 | 4 | 8);
    check(!put(&g, c, sizeof c), "a card goes in");
    check(!put(&g, c, 0x104), "and a bare gift");
    const uint8_t* b = s.general + at;
    check(b[60 / 8] == 1 << 60 % 8 && b[255] == 0x80, "its number and the menu's switch set");
    check(!memcmp(b + 0x100, c, 0x104) && (b[0x204 + 2] & 3) == 3, "the gift, on card 0; the bare one on none");
    check(!memcmp(b + 0x920, c, 0x354) && rd(b + 0x920 + 0x354, 4) == 3663, "the card, dated");
    check(rd(b + crcAt, 2) == pd_ds_crc(b, crcAt), "the block's CRC");
    int others = 0;
    for (int i = 0; i < 0x80000; i++) others += (i < at || i >= at + crcAt + 2) && was[i] != s.general[i];
    check(!others && s.dirty, "nothing else changed");
    check(pd_gifts_held(&g, held) == 2 && !strcmp(held[0].title, "A") && !held[1].title[0] && held[0].waiting && held[1].waiting && held[0].gift.id == 17,
          "both are listed, waiting");
    check(same(put(&g, c, sizeof c), "This save already had this card"), "once only");
    for (int n = 61; n < 63; n++) card4(c, 17, n, 0, 4 | 8), check(!put(&g, c, sizeof c), "two more cards");
    card4(c, 17, 64, 0, 4 | 8);
    const char* full = put(&g, c, sizeof c);
    check(full && !strncmp(full, "The game has no room", 20), "the album is full");
    for (int i = 0; i < 4; i++) check(!put(&g, c, 0x104), "bare gifts fill the rest");
    check(same(put(&g, c, 0x104), "Pick up the gifts that are waiting first"), "no place for another");
    check(pd_gifts_held(&g, held) == 8, "eight waiting");
    s.general[s.l.dex + s.l.nationalDex - 1] = 0;
    check(same(put(&g, c, 0x104), "Mystery Gift opens once you have the Pokédex"), "it needs the Pokédex");
    // What isn't one.
    static const char other[] = "This card is for another game", no[] = "This isn't a Wonder Card file for a DS game", bad[] = "This card is damaged";
    struct pd_gift_card out;
    card4(c, 17, 60, 1u << 10 | 1u << 11, 4 | 8);
    check(same(pd_gifts_read(&g, c, sizeof c, &out), other), "Diamond / Pearl's");
    card4(c, 17, 100, 1u << 10 | 1u << 11, 4 | 8);
    check(!pd_gifts_read(&g, c, sizeof c, &out), "but 100 to 152 work here too");
    card4(c, 600, 60, 0, 4 | 8);
    check(same(pd_gifts_read(&g, c, sizeof c, &out), other), "an item this cart hasn't");
    const int numbers[] = { 0x7FF, 0x800, 0xFFFF };
    for (int i = 0; i < 3; i++) card4(c, 17, numbers[i], 0, 4 | 8), check(same(pd_gifts_read(&g, c, sizeof c, &out), bad), "a number past the flags");
    memset(c, 0, sizeof c);
    check(same(pd_gifts_read(&g, c, sizeof c, &out), no) && same(pd_gifts_read(&g, c, 0, &out), no) && same(pd_gifts_read(&g, c, 100, &out), no), "not a card");
    le(c, 4, 2);
    check(same(pd_gifts_read(&g, c, sizeof c, &out), "This kind of gift can't be added"), "battle rules");
    check(same(pd_gifts_read(&g, c, 0xCC, &out), other), "a Gen 5 one");
    free(was);
    unmake(&s);
}

static void diamond(void) {
    struct pd_ds_save s = made(PD_DS_DP);
    struct pd_gifts g;
    struct pd_gift_held held[PD_GIFTS_HELD];
    uint8_t c[0x358], *b = s.general + 0xA6D0;
    check(open_made(&g, &s, "ADAE"), "Diamond's");
    card4(c, 17, 60, 0, 4 | 8);
    check(!put(&g, c, sizeof c) && !put(&g, c, 0x104), "a card and a bare gift");
    check(rd(b + 0x100, 4) == 0xEDB88320 && rd(b + 0x104, 4) == 0xEDB88320 && !rd(b + 0x108, 4) && rd(b + 0x120, 4) == 0xEDB88320 && !rd(b + 0x124, 4),
          "a word for each place used");
    check((b[0x12C + 2] & 3) == 1 && !(b[0x12C + 0x104 + 2] & 3) && rd(b + 0x94C, 2) == 3, "the first card is 1, none is 0");
    le(b + 0x100, 0, 4), b[0x12E] = 0; // picked up in the game
    check(pd_gifts_held(&g, held) == 2 && !held[0].waiting && held[1].waiting, "picked up");
    le(b + 0x104, 5, 4);
    check(!open_made(&g, &s, "ADAE"), "words that aren't the game's");
    unmake(&s);
}

static void black(void) {
    struct pd_ds_save s = made(PD_DS_BW);
    struct pd_gifts g;
    struct pd_gift_held held[PD_GIFTS_HELD];
    struct pd_gift_card out;
    uint8_t c[0xCC];
    check(open_made(&g, &s, "IRBO") && !pd_gifts_held(&g, held), "Black's, empty");
    card5(c, 17, 77);
    c[0xB4] = 3; // as one copied from a save that had picked it up
    check(!put(&g, c, sizeof c), "a card goes in");
    check(pd_gifts_held(&g, held) == 1 && held[0].waiting && !strcmp(held[0].title, "A") && held[0].gift.id == 17, "waiting again");
    check(rd(s.general + 0x1C800 + 0xA90, 4) == 0x12345678, "the seed stays");
    uint8_t p[0x1CC];
    memcpy(p, s.general + 0x1C800, sizeof p);
    uint32_t x = 0x12345678;
    for (size_t i = 0; i < sizeof p; i += 2) x = x * 0x41C64E6D + 0x6073, le(p + i, rd(p + i, 2) ^ (x >> 16 & 0xFFFF), 2);
    check(p[77 / 8] == 1 << 77 % 8 && p[0x100 + 0xAC] == 11 && p[0x100 + 0xAD] == 1 && rd(p + 0x100 + 0xAE, 2) == 2010 && p[0x100 + 0xB4] == 1, "its number and date");
    check(same(put(&g, c, sizeof c), "This save already had this card"), "never twice");
    for (int n = 100; n < 111; n++) card5(c, 17, n), check(!put(&g, c, sizeof c), "eleven more");
    card5(c, 17, 111);
    const char* full = put(&g, c, sizeof c);
    check(full && !strncmp(full, "The game has no room", 20), "full");
    card5(c, 574, 9);
    check(!pd_gifts_read(&g, c, sizeof c, &out), "the pass");
    card5(c, 450, 9);
    check(same(pd_gifts_read(&g, c, sizeof c, &out), "This card is for another game"), "but no other key item");
    card5(c, 0, 9);
    c[0xB3] = 1, le(c + 0x1A, 646, 2);
    check(!pd_gifts_read(&g, c, sizeof c, &out), "a Pokémon");
    c[0x1C] = 1;
    check(same(pd_gifts_read(&g, c, sizeof c, &out), "This card is for another game"), "not in a form only the sequels have");
    s.l.kind = PD_DS_B2W2;
    check(!pd_gifts_read(&g, c, sizeof c, &out), "the sequels take it");
    s.raw[0x1C800 + 5] ^= 1;
    check(!open_made(&g, &s, "IRBO"), "a block whose CRC doesn't hold");
    unmake(&s);
}

// --- the app's answers ---

static char *saveFile, *romFile;
static uint8_t* slurp(const char* path, long* len) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    *len = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* b = malloc((size_t) *len + 1);
    if (fread(b, 1, (size_t) *len, f) != (size_t) *len) *len = 0;
    b[*len] = 0;
    fclose(f);
    return b;
}
static long read_rom(void* ctx, const char* file, long offset, void* buf, long len) {
    (void) ctx, (void) file;
    static FILE* f;
    static char open[1024];
    if (!f || strcmp(open, romFile)) {
        if (f) fclose(f);
        f = fopen(romFile, "rb");
        snprintf(open, sizeof open, "%s", romFile);
    }
    if (!f || offset < 0 || fseek(f, offset, SEEK_SET)) return -1;
    return (long) fread(buf, 1, (size_t) len, f);
}
static long read_save(void* ctx, const char* file, uint8_t* buf, long max) {
    (void) ctx, (void) file;
    long n = 0;
    uint8_t* b = slurp(saveFile, &n);
    if (!b || n > max) return free(b), -1;
    memcpy(buf, b, (size_t) n);
    free(b);
    return n;
}
static const struct pd_library_host HOST = { .read_rom = read_rom, .read_save = read_save, .dsSaves = true };
static struct pd_library lib;

static void held_lines(const struct pd_gifts* g, char* out, size_t len) {
    struct pd_gift_held held[PD_GIFTS_HELD];
    size_t at = 0;
    out[0] = 0;
    for (int i = 0, n = pd_gifts_held(g, held); i < n && at < len; i++) {
        char name[96];
        at += (size_t) snprintf(out + at, len - at, "%s|%s|%d;", held[i].title, lib_dsed_gift_text(&held[i].gift, name, sizeof name), held[i].waiting);
    }
}

// One file: ROM, SAVE, then READ (a card and the app's answer), ADD, HELD and OUT (the save it built), a line each.
static void one(const char* path) {
    long len, n;
    char* text = (char*) slurp(path, &len);
    if (!text) return check(false, path);
    const char* name = strrchr(path, '/') ? strrchr(path, '/') + 1 : path;
    struct pd_gifts g;
    static struct pd_gift_card card;
    int reads = 0, adds = 0, bad = 0;
    bool open = false;
    for (char *line = strtok(text, "\n"); line; line = strtok(NULL, "\n")) {
        char* arg = strchr(line, ' ');
        if (!arg) continue;
        *arg++ = 0;
        if (!strcmp(line, "ROM")) romFile = arg;
        else if (!strcmp(line, "SAVE")) {
            saveFile = arg;
            struct pd_library_game* lg = &lib.games[0];
            memset(lg, 0, sizeof *lg);
            lg->file = romFile;
            lg->console = PD_CONSOLE_DS;
            read_rom(NULL, NULL, 0x0C, lg->code, 4);
            lib.host = &HOST;
            lib.count = 1;
            check(!lib_dsed_load(&lib, 0), name);
            lib_dsed_cart(&lib, 0);
            open = lib_dsed_gifts(&g);
            check(open, name);
            if (!open) break;
        } else if (!strcmp(line, "READ")) {
            char* want = strchr(arg, ' ');
            *want++ = 0;
            static uint8_t file[PD_GIFT_FILE_MAX];
            const size_t bytes = strcmp(arg, "-") ? strlen(arg) / 2 : 0;
            for (size_t i = 0; i < bytes; i++) {
                unsigned v;
                sscanf(arg + 2 * i, "%2x", &v);
                file[i] = (uint8_t) v;
            }
            char got[400], label[96];
            const char* why = pd_gifts_read(&g, file, bytes, &card);
            const char* no = why ? NULL : pd_gifts_refusal(&g, &card);
            if (why) snprintf(got, sizeof got, "NO %s", why);
            else snprintf(got, sizeof got, "%s|%s|%s", card.title, lib_dsed_gift_text(&card.gift, label, sizeof label), no ? no : "");
            reads++;
            if (strcmp(got, want) && ++bad < 12) printf("  %s: read %s, the app: %s\n", name, got, want);
        } else if (!strcmp(line, "ADD")) {
            int y, m, d;
            sscanf(arg, "%d %d %d", &y, &m, &d);
            adds++;
            if (pd_gifts_add(&g, &card, y, m, d) && ++bad < 12) printf("  %s: a card the app added was refused\n", name);
        } else if (!strcmp(line, "HELD")) {
            static char got[8000];
            held_lines(&g, got, sizeof got);
            if (strcmp(got, arg) && ++bad < 12) printf("  %s: held %s, the app: %s\n", name, got, arg);
        } else if (!strcmp(line, "OUT")) {
            uint8_t *out, *want = slurp(arg, &n);
            size_t outLen;
            const char* why = lib_dsed_build(&out, &outLen);
            int differ = 0;
            for (long i = 0; !why && want && i < n && (size_t) i < outLen; i++)
                if (out[i] != want[i] && ++differ < 4) printf("  %s: byte %lX is %02X, the app wrote %02X\n", name, i, out[i], want[i]);
            if (why || !want || (size_t) n != outLen || differ) bad++, printf("  %s: the save written isn't the app's (%d bytes)\n", name, differ);
            if (!why) free(out);
            free(want);
        }
    }
    printf("%s: %d cards read, %d put in, %d differ\n", name, reads, adds, bad);
    check(open && reads && !bad, name);
    lib_dsed_close_all();
    free(text);
}

int main(int argc, char** argv) {
    gen4(PD_DS_HGSS, "IPKE", 0x9D3C, 0x1680);
    gen4(PD_DS_PLATINUM, "CPUE", 0xB4C0, 0x132C);
    diamond();
    black();
    for (int i = 1; i < argc; i++) one(argv[i]);
    if (argc < 2) printf("SKIPPED: the real carts and saves (GIFTS, see the Makefile)\n");
    printf("%d checks, %d failed\n", checks, fails);
    return fails != 0;
}
