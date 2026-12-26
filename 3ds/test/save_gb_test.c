// pd_save_gb.c on real carts and saves, none of them in the repo: each save is read, written back the same, and given the
// same edits and trades as the app's own test (GbSaveRealTest's editedSavesForTheGames / tradedSavesForTheGames), whose
// files the real games loaded, saved over and kept as edited: this port must make them byte for byte.
//
//   build/pd_save_gb_test CART=<rom>=<save>[=<the app's edited copy>[=<the app's traded copy>]] ...
//
// CART as the app's GbCart (RED, YELLOW_DE, CRYSTAL...). Without a copy to compare with, the edits still have to read back.
#include "../core/pd_save_gb.c"

#include "../core/pd_sha1.h"

static int failures;
#define CHECK(c, ...) do { if (!(c)) { failures++; printf("FAIL %d: ", __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)
#define DONE(call) do { const char* w_ = (call); CHECK(!w_, "%s: %s", #call, w_ ? w_ : ""); } while (0)

static uint8_t* load_file(const char* path, size_t* len) {
    FILE* f = path && *path ? fopen(path, "rb") : NULL;
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    *len = (size_t) ftell(f);
    rewind(f);
    uint8_t* b = malloc(*len + 1);
    *len = fread(b, 1, *len, f);
    fclose(f);
    return b;
}

struct one { char name[16]; struct pd_gbs_cart cart; struct pd_gbs s; uint8_t *file, *edited, *traded; size_t len; };
static struct one carts[16];
static int count;

// GbTestSave.mon.
static struct pd_gbm made(const struct pd_gbs_cart* c, int species, int level, const int* moves, int n, int item, const char* nick, bool egg) {
    struct pd_gbm m;
    char name[32];
    memset(&m, 0, sizeof m);
    m.rec[0] = (uint8_t) (c->gen == 1 ? internal_of(species) : species);
    m.listed = egg ? EGG : m.rec[0];
    put16(m.rec + off(c)->ot, 4242);
    encode(c, "ASH", m.ot, PD_GBS_NAME, false, false);
    encode(c, nick ? nick : pd_gbs_species_name(c, species, name, sizeof name), m.nick, PD_GBS_NAME, false, false);
    uint32_t e = exp_for(c, species, level);
    uint8_t* p = m.rec + off(c)->exp;
    p[0] = (uint8_t) (e >> 16), p[1] = (uint8_t) (e >> 8), p[2] = (uint8_t) e;
    for (int i = 0; i < n; i++) m.rec[off(c)->moves + i] = (uint8_t) moves[i], m.rec[off(c)->pp + i] = (uint8_t) pd_gbs_base_pp(c, moves[i]);
    m.rec[off(c)->dvs] = 0x98, m.rec[off(c)->dvs + 1] = 0x76;
    if (c->gen == 2) m.rec[1] = (uint8_t) item, m.rec[27] = 70;
    recompute(c, &m, true);
    return m;
}
static struct pd_gbm new_mon(const struct pd_gbs_cart* c, int species, int level) { return made(c, species, level, (int[]){ 33 }, 1, 0, NULL, false); }

static void compare(const struct one* o, const uint8_t* want, const char* what) {
    static uint8_t out[PD_GBS_SIZE * 2];
    memcpy(out, o->file, o->len < sizeof out ? o->len : sizeof out);
    DONE(pd_gbs_build(&o->s, out, o->len));
    if (!want) {
        printf("%s: %s, nothing to compare with\n", o->name, what);
        return;
    }
    int off_ = 0, first = -1;
    for (size_t i = 0; i < o->len; i++)
        if (out[i] != want[i] && off_++ == 0) first = (int) i;
    CHECK(!off_, "%s %s: %d bytes differ from the app's, first at %04X (%02X, the app's %02X)", o->name, what, off_, first, first < 0 ? 0 : out[first], first < 0 ? 0 : want[first]);
    if (!off_) printf("%s: %s, the app's file byte for byte\n", o->name, what);
}

static void edits(struct one* o) {
    struct pd_gbs* s = &o->s;
    const struct pd_gbs_cart* c = &o->cart;
    static const int A[][2] = { { 16, 9 }, { 19, 12 }, { 129, 20 } }, B[][2] = { { 10, 5 }, { 13, 6 } };
    for (int i = 0; i < 3; i++) { struct pd_gbm m = new_mon(c, A[i][0], A[i][1]); DONE(put_at(s, PD_AT_BOX(0, 19), &m, true)); }
    for (int i = 0; i < 2; i++) { struct pd_gbm m = new_mon(c, B[i][0], B[i][1]); DONE(put_at(s, PD_AT_BOX(7, 19), &m, true)); }
    for (int i = 1; i <= 20; i++) { struct pd_gbm m = new_mon(c, i, i + 1); DONE(put_at(s, PD_AT_BOX(11, 19), &m, true)); }
    CHECK(pd_gbs_move(s, PD_AT_BOX(0, 0), PD_AT_BOX(11, 25)) != NULL, "a full box took one more");
    DONE(pd_gbs_move(s, PD_AT_BOX(11, 3), PD_AT_BOX(5, 0)));
    DONE(pd_gbs_move(s, PD_AT_BOX(0, 0), PD_AT_BOX(7, 1)));
    DONE(pd_gbs_release(s, PD_AT_BOX(11, 18)));
    DONE(pd_gbs_set_level(s, PD_AT_BOX(0, 0), 33));
    CHECK(pd_gbs_level_as_read(s, PD_AT_BOX(0, 0)) <= 33, "the level it had");
    DONE(pd_gbs_set_dvs(s, PD_AT_BOX(0, 0), (int[]){ 0, 15, 14, 13, 12, 12 }));
    DONE(pd_gbs_set_stat_exp(s, PD_AT_BOX(0, 0), (int[]){ 1000, 2000, 3000, 4000, 5000, 5000 }));
    DONE(pd_gbs_move(s, PD_AT_BOX(0, 0), PD_AT_PARTY(pd_gbs_party_count(s) == 6 ? 5 : 6)));
    DONE(pd_gbs_set_dvs(s, PD_AT_PARTY(0), (int[]){ 0, 11, 10, 9, 8, 8 }));
    DONE(pd_gbs_set_nickname(s, PD_AT_PARTY(0), "Dai-Sy"));
    CHECK(pd_gbs_set_nickname(s, PD_AT_PARTY(0), "Seven 7") != NULL, "a digit isn't on the naming screen");
    CHECK(pd_gbs_set_nickname(s, PD_AT_PARTY(0), "ElevenChars") != NULL, "too long");
    DONE(pd_gbs_set_money(s, 123456));
    CHECK(pd_gbs_money(s) == 123456, "money %ld", pd_gbs_money(s));
    DONE(pd_gbs_add(s, PD_GBS_ITEMS, c->gen == 1 ? 0x28 : 0x20, 7));
    if (c->gen == 2) {
        struct pd_gbm egg = made(c, 25, 5, (int[]){ 33 }, 1, 0, "EGG", true);
        DONE(put_at(s, PD_AT_PARTY(6), &egg, true));
        DONE(pd_gbs_set_item(s, PD_AT_PARTY(1), 0x20));
        DONE(pd_gbs_reroll(s, PD_AT_PARTY(1), 1, -1));
        DONE(pd_gbs_set_friendship(s, PD_AT_PARTY(0), 200));
        DONE(pd_gbs_rename_box(s, 7, "Mine 8"));
        DONE(pd_gbs_add(s, PD_GBS_TMHM, 0xBF, 3));
        DONE(pd_gbs_add(s, PD_GBS_BALLS, 1, 1));
    }
    pd_gbs_register_owned(s);
    compare(o, o->edited, "edited");
}

static struct one* cart(const char* name) {
    for (int i = 0; i < count; i++) if (!strcmp(carts[i].name, name)) return &carts[i];
    return NULL;
}
static void set_flag(struct pd_gbs* s, int at, int n, bool on) {
    if (on) s->d[at + n / 8] |= (uint8_t) (1 << (n % 8)); else s->d[at + n / 8] &= (uint8_t) ~(1 << (n % 8));
}
static int give(struct one* o, struct pd_gbm m) {
    int at = PD_AT_BOX(0, pd_gbs_box_count(&o->s, 0));
    DONE(put_at(&o->s, at, &m, true));
    return at;
}
static void send_to(struct one* a, int at, struct one* b) {
    char buf[200];
    struct pd_gbs_side sa = { &a->s, a->name }, sb = { &b->s, b->name };
    int to = pd_gbs_party_count(&b->s) < 6 ? PD_AT_PARTY(5) : PD_AT_BOX(0, pd_gbs_box_count(&b->s, 0));
    DONE(pd_gbs_trade(&sa, at, &sb, to, true, buf, sizeof buf));
}

static void trades(void) {
    struct one *red = cart("RED"), *yellow = cart("YELLOW"), *gold = cart("GOLD"), *crystal = cart("CRYSTAL"), *all[4] = { red, yellow, gold, crystal };
    if (!red || !yellow || !gold || !crystal) return;
    for (int i = 0; i < 4; i++) {
        struct pd_gbs* s = &all[i]->s;
        const struct pd_gbs_layout* l = s->cart->l;
        pd_gbs_revert(s);
        if (l->gen == 1) set_flag(s, l->events, 0x25, true);
        else set_flag(s, l->events, 0x1F, true), set_flag(s, l->events, 0x712, false), set_flag(s, l->dailyFlags, 3, false);
        // As the app's: from here on, the levels the save was opened with.
        s->floorCount = 0;
    }
    send_to(red, give(red, made(&red->cart, 64, 31, (int[]){ 93, 50 }, 2, 0, NULL, false)), crystal);
    send_to(red, give(red, made(&red->cart, 95, 22, (int[]){ 33 }, 1, 0, "ROCKY", false)), gold);
    send_to(crystal, give(crystal, made(&crystal->cart, 81, 27, (int[]){ 33, 84 }, 2, 0x52, NULL, false)), red);
    send_to(crystal, give(crystal, made(&crystal->cart, 95, 30, (int[]){ 33 }, 1, 0x8F, NULL, false)), gold);
    send_to(gold, give(gold, made(&gold->cart, 93, 28, (int[]){ 122 }, 1, 0, NULL, false)), yellow);
    send_to(yellow, give(yellow, made(&yellow->cart, 131, 40, (int[]){ 55, 45 }, 2, 0, NULL, false)), red);
    for (int i = 0; i < 4; i++) compare(all[i], all[i]->traded, "traded");

    // TRADE AND BACK: evolved, and in its old place; a trip that can't be made changes nothing.
    char buf[200];
    struct pd_gbs_side sr = { &red->s, "RED" }, sy = { &yellow->s, "YELLOW" }, sg = { &gold->s, "GOLD" };
    struct pd_gbm m;
    int at = give(red, made(&red->cart, 67, 30, (int[]){ 33 }, 1, 0, NULL, false));
    give(red, new_mon(&red->cart, 16, 5));
    int n = pd_gbs_box_count(&red->s, 0);
    DONE(pd_gbs_trade_back(&sr, at, &sy, buf, sizeof buf));
    CHECK(pd_gbs_box_count(&red->s, 0) == n && pd_gbs_mon(&red->s, at, &m) && pd_gbm_species(&red->cart, &m) == 68, "trade and back");
    CHECK(pd_gbs_trade_back(&sr, at, &sy, buf, sizeof buf) != NULL, "it evolved again");
    at = give(gold, new_mon(&gold->cart, 152, 9));
    const char* no = pd_gbs_trade_check(&sg, at, &sr, PD_AT_BOX(3, 0), buf, sizeof buf);
    CHECK(no, "Gen 1 took a Pokémon it doesn't have");
    printf("refused: %s\n", no ? no : "");
    set_flag(&gold->s, gold->cart.l->events, 0x712, true);
    at = give(gold, new_mon(&gold->cart, 16, 9));
    no = pd_gbs_trade_check(&sg, at, &sr, PD_AT_BOX(3, 0), buf, sizeof buf);
    CHECK(no, "the Time Capsule is closed");
    printf("refused: %s\n", no ? no : "");
}

static void open_one(char* arg) {
    char* part[5] = { arg };
    for (int i = 1; i < 5; i++) {
        part[i] = part[i - 1] ? strchr(part[i - 1], '=') : NULL;
        if (part[i]) *part[i]++ = 0;
    }
    struct one* o = &carts[count];
    size_t size = 0, n;
    uint8_t* rom = load_file(part[1], &size);
    o->file = load_file(part[2], &o->len);
    if (!rom || !o->file) {
        printf("%s: skipped, no ROM or save there\n", arg);
        free(rom);
        return;
    }
    snprintf(o->name, sizeof o->name, "%s", part[0]);
    o->edited = load_file(part[3], &n);
    o->traded = load_file(part[4], &n);
    struct pd_sha1 h;
    char sha[41];
    pd_sha1_init(&h);
    pd_sha1_update(&h, rom, size);
    pd_sha1_hex(&h, sha);
    CHECK(pd_gbs_cart_read(&o->cart, sha, rom, size), "%s: its tables aren't found", o->name);
    if (!o->cart.l) return;
    rom[0x100] ^= 1;
    static struct pd_gbs_cart hack;
    CHECK(!pd_gbs_cart_read(&hack, "0000", rom, size), "a hack was read as retail");
    free(rom);
    const char* why = pd_gbs_parse(&o->s, &o->cart, o->file, o->len);
    CHECK(!why, "%s: %s", o->name, why ? why : "");
    if (why) return;
    count++;
    char who[48];
    pd_gbs_trainer(&o->s, who, sizeof who);
    printf("%s: %s %05d %ld %d:%02d badges %d, %d evolutions %d moves learned\n", o->name, who, pd_gbs_trainer_id(&o->s), pd_gbs_money(&o->s),
           pd_gbs_play_hours(&o->s), pd_gbs_play_minutes(&o->s), pd_gbs_badges(&o->s), o->cart.evoCount, o->cart.learnStart[o->cart.species + 1]);
    for (int i = 0; i < pd_gbs_party_count(&o->s); i++) {
        struct pd_gbm m;
        char nick[48];
        pd_gbs_mon(&o->s, PD_AT_PARTY(i), &m);
        CHECK(!pd_gbm_bad(&o->cart, &m), "%s party %d", o->name, i);
        pd_gbm_nickname(&o->cart, &m, nick, sizeof nick);
        CHECK(pd_gbs_dex(&o->s, pd_gbm_species(&o->cart, &m), true), "%s: %s isn't caught", o->name, nick);
        CHECK(pd_gbm_level(&o->cart, &m) == m.rec[off(&o->cart)->level], "%s: %s's level", o->name, nick);
        printf("  %s L%d\n", nick, pd_gbm_level(&o->cart, &m));
    }
    CHECK(!pd_gbs_changed(&o->s), "changed as it was read");
    compare(o, o->file, "written back unchanged");
    // A flipped byte is a save the game wouldn't load; Gen 2 falls back to its second copy.
    static uint8_t broken[PD_GBS_SIZE * 2];
    static struct pd_gbs s;
    memcpy(broken, o->file, o->len);
    broken[o->cart.l->money] ^= 1;
    why = pd_gbs_parse(&s, &o->cart, broken, o->len);
    CHECK(o->cart.gen == 1 ? why != NULL : !why && !memcmp(s.d + 0x2009, o->s.d + 0x2009, 0x400), "%s: a broken copy", o->name);
}

int main(int argc, char** argv) {
    for (int i = 1; i < argc && count < 16; i++) open_one(argv[i]);
    for (int i = 0; i < count; i++) edits(&carts[i]);
    trades();
    printf(failures ? "%d FAILED\n" : "ok\n", failures);
    return failures != 0;
}
