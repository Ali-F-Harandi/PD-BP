// MEMORY LINK (pd_memory_link.c) on made-up saves (the app's SaveMemoryLinkTest): what goes across, what's refused, and that nothing
// but the block changes. Then against the app's own answers (SaveMemoryLinkRealTest with MEMORY_LINK_DUMP=<folder>), the save written
// compared by its CRC32. The saves are only ever read.
//
//   pd_memory_link_test [<folder>]
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_ds_cart.h"
#include "../core/pd_memory_link.h"

bool pd_ds_code_readable(const char* code4); // pd_save_ds.h, which can't be included beside pd_ds_save.h

static int fails, checks;
static void check(bool ok, const char* what) {
    checks++;
    if (!ok) fails++, printf("FAIL %s\n", what);
}
static void put(uint8_t* b, uint32_t v, int n) { for (int i = 0; i < n; i++) b[i] = (uint8_t) (v >> 8 * i); }
static uint32_t get(const uint8_t* b, int n) { uint32_t v = 0; while (n--) v = v << 8 | b[n]; return v; }

// --- made up ---

static struct pd_ds_save blank(enum pd_ds_kind kind) {
    struct pd_ds_save s;
    memset(&s, 0, sizeof s);
    s.l.kind = kind;
    s.l.gen5 = true;
    s.l.size = 0x26000;
    s.l.money = 0x21200;
    s.l.checksums = 0x23F00;
    s.l.checksumsLen = 0x8C;
    s.general = calloc(1, 0x26000);
    s.pc = s.general;
    s.raw = calloc(1, 0x80000);
    s.rawLen = 0x80000;
    return s;
}
static void unmake(struct pd_ds_save* s) { free(s->general), free(s->raw), memset(s, 0, sizeof *s); }

static void seal(struct pd_ds_save* s) {
    const int blocks[5][3] = { { 0x19400, 0x68, 27 }, { 0x1F700, 0x2A4, 42 }, { 0x20100, 0x3EC, 45 }, { s->l.money, 0xEC, 52 }, { 0x23B00, 0x16C, 66 } };
    for (int i = 0; i < 5; i++) {
        const uint32_t crc = pd_ds_crc(s->general + blocks[i][0], blocks[i][1]);
        put(s->general + blocks[i][0] + blocks[i][1] + 2, crc, 2), put(s->general + s->l.checksums + blocks[i][2] * 2, crc, 2);
    }
}
static struct pd_ds_save black(const char* name, bool won, int badges, int props) {
    struct pd_ds_save s = blank(PD_DS_BW);
    uint8_t* d = s.general;
    put(d + 0x19414, 0x12345678, 4);
    for (size_t i = 0; i < 8; i++) put(d + 0x19404 + i * 2, i < strlen(name) ? (uint8_t) name[i] : 0xFFFF, 2);
    d[0x1941F] = 21;
    if (won) d[0x20100 + 0x27C + 2400 / 8] |= 1 << 2400 % 8;
    d[0x20100 + 0x27C + 682 / 8] |= 1 << 682 % 8 | 1 << 684 % 8; // two of the five met
    put(d + 0x20100 + 0x60, 3, 2);
    d[s.l.money + 4] = (uint8_t) badges;
    for (int i = 0; i < props; i++) d[0x1F958 + i / 8] |= 1 << i % 8;
    if (props) put(d + 0x1F952, 1, 2), put(d + 0x1F956, 7, 2);
    for (int i = 0; i < 0x168 && won; i++) d[0x23B00 + i] = (uint8_t) (i * 3 + strlen(name));
    seal(&s);
    return s;
}

static struct pd_memory_link now;
static struct pd_link_source from;
static struct pd_link_plan plan;
static int opened(void) { int n = 0; for (int i = 0; i < PD_LINK_MEMORIES; i++) n += now.open[i]; return n; }

static void made_up(void) {
    struct pd_ds_save b2 = blank(PD_DS_B2W2), b = black("Hilbert", true, 0xFF, 12);
    for (int i = 0; i < 0x38; i++) b2.general[0x25828 + i] = (uint8_t) (i * 5 + 1);
    check(pd_memory_link_read(&now, &b2) && !opened() && !now.linked[0], "a save never linked starts empty");
    check(!pd_memory_link_source(&from, &b), "a Black save is read");
    check(pd_memory_link_source(&from, &b2) != NULL, "a Black 2 save isn't one to link from");
    pd_memory_link_source(&from, &b);
    pd_memory_link_plan(&plan, &now, &from, &b2);
    check(!plan.nothingNew && plan.opens == 8 && plan.kinds[0] && plan.kinds[1] && plan.kinds[2] && !plan.replaces, "all eight open");
    check(!b2.dirty && !get(b2.link, 4), "a plan changes nothing");
    void* kept = pd_ds_keep(&b2);
    pd_memory_link_apply(&b2, &plan);
    check(b2.dirty && get(b2.link, 4) == 0xA10F49AE && get(b2.link + 4, 4) == 1, "linked once");
    check(!memcmp(b2.link + 0x0C, b2.general + 0x25828, 0x38), "the save's own keys come along");
    pd_memory_link_read(&now, &b2);
    check(opened() == 8 && now.linked[2] && !strcmp(now.trainer[2].name, "Hilbert"), "it reads back");
    pd_memory_link_plan(&plan, &now, &from, &b2);
    check(plan.nothingNew, "the same save again: nothing new");
    struct pd_ds_save other = black("Hilda", true, 0xFF, 20);
    check(!pd_memory_link_source(&from, &other), "another Black save");
    pd_memory_link_plan(&plan, &now, &from, &b2);
    check(plan.replaces && !strcmp(plan.before.name, "Hilbert") && !plan.kinds[0] && plan.kinds[1] && plan.kinds[2] && !plan.opens, "somebody else's: asked about");
    pd_ds_restore(&b2, kept, true);
    check(!b2.dirty && !get(b2.link, 4), "an undo takes the link back");
    b2.general[0x1F700 + 0x2A0] = 1;
    pd_memory_link_read(&now, &b2);
    pd_memory_link_plan(&plan, &now, &from, &b2);
    check(!plan.kinds[1] && plan.opens == 7, "with the prop case, no props");
    pd_memory_link_apply(&b2, &plan);
    b2.link[0x100] ^= 1;
    check(!pd_memory_link_read(&now, &b2), "a damaged link is left alone");
    other.general[0x20100] ^= 1;
    check(pd_memory_link_source(&from, &other) != NULL, "a damaged save is refused");
    unmake(&b2), unmake(&b), unmake(&other);
}

// --- against the app ---

static uint8_t* slurp(const char* dir, const char* what, int i, size_t* len) {
    char path[1200];
    snprintf(path, sizeof path, "%s/%s%d.sav", dir, what, i);
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    *len = (size_t) ftell(f);
    rewind(f);
    uint8_t* b = malloc(*len);
    if (fread(b, 1, *len, f) != *len) *len = 0;
    fclose(f);
    return b;
}
static int unhex(const char* t, uint8_t* out, int max) {
    int n = 0;
    unsigned v;
    while (n < max && sscanf(t + n * 2, "%2x", &v) == 1) out[n++] = (uint8_t) v;
    return n;
}
static void text_of(const char* hex, char* out, int max) { out[*hex == '-' ? 0 : unhex(hex, (uint8_t*) out, max - 1)] = 0; }
static void patch(uint8_t* b, size_t len, const char* p) {
    while (p && *p != '-') {
        char* end;
        size_t at = strtoul(p, &end, 16);
        const char* next = strchr(end, ',');
        const size_t n = (next ? (size_t) (next - end) : strlen(end)) / 2;
        if (*end == ':' && at + n <= len) unhex(end + 1, b + at, (int) n);
        p = next ? next + 1 : NULL;
    }
}
static uint32_t crc32(const uint8_t* b, size_t n) {
    static uint32_t t[256];
    if (!t[1])
        for (uint32_t i = 0; i < 256; i++) {
            t[i] = i;
            for (int k = 0; k < 8; k++) t[i] = t[i] >> 1 ^ (t[i] & 1 ? 0xEDB88320u : 0);
        }
    uint32_t c = 0xFFFFFFFF;
    while (n--) c = t[(c ^ *b++) & 0xFF] ^ c >> 8;
    return ~c;
}
static size_t read_file(void* ctx, uint32_t off, void* buf, size_t len) {
    return fseek(ctx, (long) off, SEEK_SET) ? 0 : (size_t) fread(buf, 1, len, ctx);
}

static void against(const char* dir) {
    char path[1200];
    snprintf(path, sizeof path, "%s/links.txt", dir);
    FILE* f = fopen(path, "r");
    check(f != NULL, path);
    if (!f) return;
    uint8_t *a[64] = { 0 }, *b[64] = { 0 };
    size_t la[64], lb[64];
    for (int i = 0; i < 64; i++) a[i] = slurp(dir, "from", i, &la[i]), b[i] = slurp(dir, "into", i, &lb[i]);
    static char line[1 << 20];
    FILE* rom = NULL;
    struct pd_ds_cart* cart = NULL;
    bool readable = false;
    int links = 0, carts = 0, differ = 0, linked = 0;
    while (fgets(line, sizeof line, f)) {
        line[strcspn(line, "\n")] = 0;
        if (!strncmp(line, "CART ", 5)) {
            pd_ds_cart_close(cart);
            if (rom) fclose(rom);
            line[9] = 0;
            rom = NULL, cart = NULL;
            readable = pd_ds_code_readable(line + 5); // the Japanese and Korean ones aren't opened here
            if (!readable) continue;
            rom = fopen(line + 10, "rb");
            cart = rom ? pd_ds_cart_open(read_file, rom, line + 5) : NULL;
            check(cart != NULL, line + 10);
            carts++;
            continue;
        }
        char *w[6], want[600], got[600], x[256], y[256];
        if (!strncmp(line, "WORDS ", 6)) {
            strtok(line, " ");
            const int i = atoi(strtok(NULL, " "));
            if (!readable) continue;
            const char *t = strtok(NULL, " "), *h = strtok(NULL, " ");
            for (int k = 0; k < 2; k++) {
                text_of(k ? h : t, want, sizeof want);
                pd_ds_cart_memory(cart, (k ? PD_LINK_HINT : PD_LINK_TITLE) + i, got, 256);
                check(!strcmp(want, got), want);
            }
            continue;
        }
        char* at = line;
        for (int i = 0; i < 5; i++) w[i] = at, at = strchr(at, ' '), *at++ = 0;
        const int s = atoi(w[1]), t = atoi(w[2]);
        uint8_t *ba = malloc(la[s]), *bb = malloc(lb[t]);
        memcpy(ba, a[s], la[s]), memcpy(bb, b[t], lb[t]);
        patch(ba, la[s], w[3]), patch(bb, lb[t], w[4]);
        struct pd_ds_save sa, sb;
        const char *ea = pd_ds_open(&sa, ba, la[s]), *eb = pd_ds_open(&sb, bb, lb[t]);
        const char* why = ea ? ea : eb ? eb : pd_memory_link_source(&from, &sa);
        if (why) snprintf(got, sizeof got, "REFUSED %s", why);
        else if (!pd_memory_link_read(&now, &sb)) snprintf(got, sizeof got, "DAMAGED");
        else {
            pd_memory_link_plan(&plan, &now, &from, &sb);
            if (plan.nothingNew) snprintf(got, sizeof got, "NOTHING");
            else {
                pd_memory_link_apply(&sb, &plan);
                pd_memory_link_read(&now, &sb);
                char open[9] = "";
                for (int i = 0; i < 8; i++) open[i] = now.open[i] ? '1' : '0';
                size_t n = 0;
                uint8_t* built = NULL;
                check(!pd_ds_build(&sb, &built, &n), "it builds");
                snprintf(got, sizeof got, "%d %d%d%d %s %s %s %08x", plan.opens, plan.kinds[0], plan.kinds[1], plan.kinds[2], plan.trainer.name,
                         plan.replaces ? plan.before.name : "NOBODY", open, built ? crc32(built, n) : 0);
                free(built);
                if (linked++ % 50 == 0) { // with another edit, both copies of the save take that one and the link is the same
                    struct pd_ds_save again;
                    sb.general[sb.l.money] ^= 1;
                    check(!pd_ds_build(&sb, &built, &n), "it builds with another edit");
                    check(!memcmp(built, built + sb.l.size, (size_t) sb.l.size) && !memcmp(built + PD_DS_LINK, sb.link, PD_DS_LINK_LEN), "both are in");
                    check(!pd_ds_open(&again, built, n) && pd_memory_link_read(&now, &again), "and it opens again");
                    pd_ds_close(&again);
                    free(built);
                }
                if (!strncmp(at, "LINKED ", 7)) { // the app's, its names out of hex
                    char opens[8], kinds[8], hx[128], hy[128], op[16], crc[16];
                    sscanf(at + 7, "%7s %7s %127s %127s %15s %15s", opens, kinds, hx, hy, op, crc);
                    text_of(hx, x, sizeof x);
                    if (strcmp(hy, "NOBODY")) text_of(hy, y, sizeof y);
                    else strcpy(y, hy);
                    snprintf(want, sizeof want, "%s %s %s %s %s %s", opens, kinds, x, y, op, crc);
                    at = want;
                }
            }
        }
        links++;
        if (strcmp(at, got) && differ++ < 8) printf("  %d into %d: app %s\n              here %s\n", s, t, at, got);
        if (!ea) pd_ds_close(&sa);
        if (!eb) pd_ds_close(&sb);
        free(ba), free(bb);
    }
    fclose(f);
    pd_ds_cart_close(cart);
    if (rom) fclose(rom);
    for (int i = 0; i < 64; i++) free(a[i]), free(b[i]);
    printf("%d links (%d went through), %d carts: %d differ from the app\n", links, linked, carts, differ);
    check(links > 0 && !differ, "the same as the app");
}

int main(int argc, char** argv) {
    made_up();
    if (argc > 1) against(argv[1]);
    printf("memory link: %d checks, %d failed\n", checks, fails);
    return fails != 0;
}
