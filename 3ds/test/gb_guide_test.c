// make test-gbguide: Red, Blue and Yellow's NEXT BOSS (GuideGen1.kt's facts, Gen1GuideTest.kt): the teams as each game
// loads them, the champion's team by the rival's pick, the badge flags of the app's fixtures, the League done for good.
#include "../core/pd_game.c"
#include "../core/pd_guide.h"
#include <stdio.h>
#include <stdlib.h>

static uint8_t wram[0x2000], wramx[0x8000];
static bool rd(void* c, uint32_t a, void* o, size_t n) {
    (void) c;
    if (a >= 0x10000) {
        // A Game Boy Color game's WRAM bank (PD_WRAMX): the fixture's wramx.bin, 0x1000 a bank.
        uint32_t b = a >> 16, x = (a & 0xFFFF) - 0xD000;
        if (b > 7 || x + n > 0x1000) return false;
        memcpy(o, wramx + b * 0x1000 + x, n);
        return true;
    }
    if (a >= 0xC000 && a + n <= 0xE000) { memcpy(o, wram + a - 0xC000, n); return true; }
    return false;
}

static int bad;
#define CHECK(c, ...) do { if (!(c)) { printf("FAIL " __VA_ARGS__); printf("\n"); bad++; } } while (0)

static bool done(const struct pd_snapshot* s, const struct pd_boss* b) {
    bool d = pd_flag(s, b->doneFlag);
    for (const uint16_t* f = b->doneAny; f && *f && !d; f++) d = pd_flag(s, *f);
    return d;
}

static const struct pd_boss* next_boss(const struct pd_guide* gd, const struct pd_snapshot* s) {
    for (int i = 0; i < gd->bossCount; i++) if (!done(s, &gd->bosses[i])) return &gd->bosses[i];
    return NULL;
}

static int team_of(const struct pd_game* g, const struct pd_guide* gd, const struct pd_boss* b, const struct pd_snapshot* s,
                   struct pd_team_mon* t) {
    return pd_trainer_team(g, pd_boss_trainer(gd, b, s), t);
}

static void game(const char* fixtures, const char* fixture, const struct pd_config* cfg, const struct pd_guide* gd,
                 int brock1, int brock1lv, int brock2lv, int teamVarSquirtle, int teamVarCharmander, int lastSquirtle, int lastCharmander, int guardBit, bool leagueOpen) {
    char p[1024];
    snprintf(p, sizeof p, "%s/%s/wram.bin", fixtures, fixture);
    memset(wram, 0, sizeof wram);
    FILE* f = fopen(p, "rb");
    if (!f) { printf("skip %s: no fixture\n", fixture); return; }
    fread(wram, 1, sizeof wram, f);
    fclose(f);
    struct pd_game g;
    memset(&g, 0, sizeof g);
    g.cfg = cfg;
    g.kind = PD_GAME_GB;
    static struct pd_snapshot save, fresh;
    memset(&save, 0, sizeof save);
    pd_snapshot_read(&save, &g, rd, NULL);
    CHECK(save.flagsOk, "%s: guide flags not read", fixture);
    for (int b = 0; b < 8; b++) CHECK(pd_flag(&save, 368 * 8 + b), "%s: badge %d", fixture, b);
    CHECK(gd->bossCount == 13, "%s: %d bosses", fixture, gd->bossCount);
    CHECK(!strcmp(gd->bosses[12].title, "CHAMPION, YOUR RIVAL"), "%s: last boss %s", fixture, gd->bosses[12].title);

    // A fresh game: BROCK's team.
    memset(&fresh, 0, sizeof fresh);
    fresh.flagsOk = true;
    struct pd_team_mon t[PD_TEAM_MAX];
    const struct pd_boss* nb = next_boss(gd, &fresh);
    int n = team_of(&g, gd, nb, &fresh, t);
    CHECK(n == 2 && t[0].species == brock1 && t[0].level == brock1lv && t[1].species == 95 && t[1].level == brock2lv,
          "%s: BROCK's team (%d mons, %d lv%d, %d lv%d)", fixture, n, t[0].species, t[0].level, t[1].species, t[1].level);
    for (int b = 0; b < gd->bossCount; b++) {
        const struct pd_boss* bs = &gd->bosses[b];
        for (int v = 0; v < 4; v++) {
            int id = bs->variants ? (bs->variants[v].label ? (int) bs->variants[v].trainer : -1) : (v ? -1 : (int) bs->a);
            if (id < 0) break;
            int c = pd_trainer_team(&g, id, t);
            bool ok = c >= 1 && c <= 6;
            for (int i = 0; i < c; i++) ok &= t[i].level >= 2 && t[i].level <= 100 && (t[i].moves[0] || t[i].moves[1] || t[i].moves[2] || t[i].moves[3]);
            CHECK(ok, "%s: %s team %d reads %d mons", fixture, bs->title, id, c);
            if (!bs->variants) break;
        }
    }

    // The fixture save has all 8 badges: the League is next.
    nb = next_boss(gd, &save);
    // (The Yellow save has already beaten the League: nothing is left.)
    CHECK(leagueOpen ? nb && !strcmp(nb->title, "ELITE FOUR LORELEI") : !nb, "%s: next boss with 8 badges is %s", fixture, nb ? nb->title : "none");

    // The champion's team follows the rival's pick; before the byte is set, every team.
    const struct pd_boss* champ = &gd->bosses[12];
    CHECK(champ->kind == PD_BOSS_TEAMVAR && champ->variants, "%s: champion has no variants", fixture);
    fresh.vars[0] = (uint16_t) teamVarSquirtle;
    n = team_of(&g, gd, champ, &fresh, t);
    CHECK(n && t[n - 1].species == lastSquirtle, "%s: SQUIRTLE team ends %d", fixture, n ? t[n - 1].species : 0);
    fresh.vars[0] = (uint16_t) teamVarCharmander;
    n = team_of(&g, gd, champ, &fresh, t);
    CHECK(n && t[n - 1].species == lastCharmander, "%s: CHARMANDER team ends %d", fixture, n ? t[n - 1].species : 0);
    int teams = 0;
    for (const struct pd_variant* v = champ->variants; v->label; v++) teams++;
    CHECK(teams == 3, "%s: %d champion teams", fixture, teams);

    // The Hall of Fame clears the League's flags but hides the CERULEAN CAVE guard for good (missable 9).
    memset(&fresh, 0, sizeof fresh);
    fresh.flagsOk = true;
    fresh.flags[368] = 0xFF;
    fresh.flags[320 + 1] = (uint8_t) (1 << guardBit);  // TOGGLE_CERULEAN_CAVE_GUY: missable 9 (Yellow), 8 (Red / Blue)
    CHECK(!next_boss(gd, &fresh), "%s: a boss is left after the Hall of Fame", fixture);
    printf("  %s ok\n", fixture);
}

// HERE on Route 1 (wCurMap 12): Gen1World's merge - Yellow PIDGEY 70 % / RATTATA 30 %, Red and Blue 50 / 50.
static int here_route1(void) {
    int bad = 0;
    struct { enum pd_guide_id id; int pidgey; const char* name; } C[] = {
        { PD_GUIDE_GB_YELLOW, 70, "Yellow" }, { PD_GUIDE_GB_RED, 50, "Red" }, { PD_GUIDE_GB_BLUE, 50, "Blue" } };
    for (size_t i = 0; i < 3; i++) {
        struct pd_game g;
        memset(&g, 0, sizeof g);
        g.cfg = &PD_GB_CONFIG_RED;  // any Game Boy config: the tables go by guide
        g.guide = C[i].id;
        static struct pd_snapshot s;
        memset(&s, 0, sizeof s);
        s.posOk = true; s.mapNum = 12;
        struct pd_wild_set w;
        int pid = 0, rat = 0;
        if (pd_wild_here(&g, &s, &w))
            for (int k = 0; k < w.count[0]; k++) { if (w.mons[0][k].species == 16) pid = w.mons[0][k].pct; if (w.mons[0][k].species == 19) rat = w.mons[0][k].pct; }
        if (pid != C[i].pidgey || rat != 100 - C[i].pidgey) { printf("FAIL %s Route 1: PIDGEY %d %% RATTATA %d %%\n", C[i].name, pid, rat); bad++; }
    }
    return bad;
}

// Crystal: HERE on Route 29 (map 24.3) by day - PIDGEY 50 %, SENTRET 40, RATTATA 5, HOPPIP 5 (data/wild/johto_grass.asm's
// day slots at 30 30 20 10 5 4 1) and by night (HOOTHOOT); RED is done only with both his flags.
static int crystal(void) {
    int bad = 0;
    struct pd_game g;
    memset(&g, 0, sizeof g);
    g.cfg = &PD_GB_CONFIG_CRYSTAL;
    g.guide = PD_GUIDE_GB_CRYSTAL;
    static struct pd_snapshot s;
    memset(&s, 0, sizeof s);
    s.posOk = true; s.mapGroup = 24; s.mapNum = 3; s.hour = 1;
    struct pd_wild_set w;
    int want[4][2] = { { 16, 50 }, { 161, 40 }, { 19, 5 }, { 187, 5 } };
    if (!pd_wild_here(&g, &s, &w) || w.count[0] != 4) { printf("FAIL Crystal Route 29: %d grass\n", w.count[0]); return 1; }
    for (int i = 0; i < 4; i++) {
        int got = -1;
        for (int k = 0; k < w.count[0]; k++) if (w.mons[0][k].species == want[i][0]) got = w.mons[0][k].pct;
        if (got != want[i][1]) { printf("FAIL Crystal Route 29 species %d: %d %%\n", want[i][0], got); bad++; }
    }
    s.hour = 2;
    bool hoot = false;
    if (pd_wild_here(&g, &s, &w)) for (int k = 0; k < w.count[0]; k++) hoot |= w.mons[0][k].species == 163;
    if (!hoot) { printf("FAIL Crystal Route 29 at night: no HOOTHOOT\n"); bad++; }
    const struct pd_guide* gd = &pd_guide_gb_crystal;
    const struct pd_boss* red = &gd->bosses[gd->bossCount - 1];
    if (strcmp(red->title, "RED") || !red->doneAll || !red->doneAll[1]) { printf("FAIL Crystal's RED\n"); bad++; }
    s.flagsOk = true;
    s.flags[red->doneAll[0] / 8] |= (uint8_t) (1 << (red->doneAll[0] % 8));
    if (pd_boss_done(red, &s)) { printf("FAIL Crystal's RED done with one flag\n"); bad++; }
    s.flags[red->doneAll[1] / 8] |= (uint8_t) (1 << (red->doneAll[1] % 8));
    if (!pd_boss_done(red, &s)) { printf("FAIL Crystal's RED not done with both\n"); bad++; }
    for (int b = 0; b < gd->bossCount; b++) {
        struct pd_team_mon team[PD_TEAM_MAX];
        int n = pd_trainer_team(&g, pd_boss_trainer(gd, &gd->bosses[b], &s), team);
        if (n < 1 || n > 6 || team[0].level < 1) { printf("FAIL Crystal %s's team\n", gd->bosses[b].title); bad++; }
    }
    if (!bad) printf("  crystal ok (%d bosses)\n", gd->bossCount);
    return bad;
}

// German Crystal (Kristall) plays Crystal's GUIDE (pd_game.c's identify): its fixture is the crystal fixture's game written
// out as its save, so under PD_GB_CONFIG_CRYSTAL_DE it must read the same place, HERE and NEXT BOSS as English Crystal's.
static bool crystal_fixture(const char* fixtures, const char* fixture, const struct pd_config* cfg, struct pd_snapshot* s) {
    char p[1024];
    snprintf(p, sizeof p, "%s/%s/wram.bin", fixtures, fixture);
    memset(wram, 0, sizeof wram);
    memset(wramx, 0, sizeof wramx);
    FILE* f = fopen(p, "rb");
    if (!f) return false;
    fread(wram, 1, sizeof wram, f);
    fclose(f);
    snprintf(p, sizeof p, "%s/%s/wramx.bin", fixtures, fixture);
    if (!(f = fopen(p, "rb"))) return false;
    fread(wramx, 1, sizeof wramx, f);
    fclose(f);
    struct pd_game g;
    memset(&g, 0, sizeof g);
    g.cfg = cfg;
    g.kind = PD_GAME_GB;
    memset(s, 0, sizeof *s);
    pd_snapshot_read(s, &g, rd, NULL);
    return true;
}

static int crystal_de(const char* fixtures) {
    int bad = 0;
    static struct pd_snapshot en, de;
    if (!crystal_fixture(fixtures, "crystal", &PD_GB_CONFIG_CRYSTAL, &en) ||
        !crystal_fixture(fixtures, "crystal_de", &PD_GB_CONFIG_CRYSTAL_DE, &de)) {
        printf("skip crystal_de: no fixture\n");
        return 0;
    }
    CHECK(de.posOk && de.mapGroup == 24 && de.mapNum == 3, "crystal_de: on %d.%d, not ROUTE 29 (24.3)", de.mapGroup, de.mapNum);
    CHECK(de.flagsOk, "crystal_de: guide flags not read");
    struct pd_game g;
    memset(&g, 0, sizeof g);
    g.cfg = &PD_GB_CONFIG_CRYSTAL_DE;
    g.guide = PD_GUIDE_GB_CRYSTAL;
    const struct pd_guide* gd = &pd_guide_gb_crystal;
    const struct pd_boss *nbEn = next_boss(gd, &en), *nbDe = next_boss(gd, &de);
    CHECK(nbDe && nbEn && !strcmp(nbDe->title, nbEn->title), "crystal_de: next boss %s, English %s", nbDe ? nbDe->title : "none",
          nbEn ? nbEn->title : "none");
    struct pd_wild_set w;
    CHECK(pd_wild_here(&g, &de, &w) && w.count[0] > 0, "crystal_de: no wild Pokémon HERE on ROUTE 29");
    if (nbDe) {
        struct pd_team_mon t[PD_TEAM_MAX];
        int n = team_of(&g, gd, nbDe, &de, t);
        CHECK(n >= 1 && n <= 6 && t[0].level >= 1, "crystal_de: %s's team reads %d mons", nbDe->title, n);
    }
    if (!bad) printf("  crystal_de ok (next boss %s)\n", nbDe->title);
    return bad;
}

// Gold and Silver (the app's GoldSilverGuideTest): HERE on ROUTE 29 by the clock, each version's own wild Pokemon, NEXT BOSS from
// FALKNER (Lv7 and Lv9) on their fixtures, ELM's three gifts. The German carts have no guide, as in the app.
static int gold_silver(const char* fixtures) {
    int bad = 0;
    static const struct { const char* fixture; const struct pd_config* cfg; enum pd_guide_id guide; } G[] = {
        { "gold", &PD_GB_CONFIG_GOLD, PD_GUIDE_GB_GOLD }, { "silver", &PD_GB_CONFIG_SILVER, PD_GUIDE_GB_SILVER } };
    for (int i = 0; i < 2; i++) {
        static struct pd_snapshot s;
        if (!crystal_fixture(fixtures, G[i].fixture, G[i].cfg, &s)) { printf("skip %s: no fixture\n", G[i].fixture); continue; }
        CHECK(s.posOk && s.flagsOk && s.hour >= 0 && s.hour <= 2, "%s: the guide's RAM not read", G[i].fixture);
        struct pd_game g;
        memset(&g, 0, sizeof g);
        g.cfg = G[i].cfg;
        g.guide = G[i].guide;
        const struct pd_guide* gd = pd_guide_for(&g);
        const struct pd_boss* next = gd ? next_boss(gd, &s) : NULL;
        struct pd_team_mon t[PD_TEAM_MAX];
        CHECK(next && !strcmp(next->title, "LEADER FALKNER"), "%s: next boss %s", G[i].fixture, next ? next->title : "none");
        CHECK(next && team_of(&g, gd, next, &s, t) == 2 && t[0].level == 7 && t[1].level == 9, "%s: FALKNER's team", G[i].fixture);
        struct pd_wild_set w;
        s.mapGroup = 24;
        s.mapNum = 3;
        s.hour = 1;
        static const int DAY[3][2] = { { 16, 55 }, { 161, 40 }, { 19, 5 } };
        const bool here = pd_wild_here(&g, &s, &w) && w.count[0] == 3;
        for (int k = 0; here && k < 3; k++)
            CHECK(w.mons[0][k].species == DAY[k][0] && w.mons[0][k].pct == DAY[k][1], "%s ROUTE 29: species %d %d %%", G[i].fixture,
                  w.mons[0][k].species, w.mons[0][k].pct);
        CHECK(here, "%s ROUTE 29: %d grass", G[i].fixture, w.count[0]);
        // GROWLITHE is Gold's, VULPIX Silver's
        bool own = false, other = false;
        for (const struct pd_gb2_wild* m = pd_gb_wild_crystal; m->key >= 0; m++) {
            s.mapGroup = m->key >> 8;
            s.mapNum = m->key & 0xFF;
            if (!pd_wild_here(&g, &s, &w)) continue;
            for (int k = 0; k < w.count[0]; k++) {
                own |= w.mons[0][k].species == (i ? 37 : 58);
                other |= w.mons[0][k].species == (i ? 58 : 37);
            }
        }
        CHECK(own && !other, "%s: the other version's wild Pokemon", G[i].fixture);
        int gifts = 0;
        for (int k = 0; k < pd_areas_gb_gold_count; k++) {
            const struct pd_area_thing* a = &pd_areas_gb_gold[k];
            gifts += a->mapsec == 1 && a->kind == PD_AREA_MON && a->flag && (a->id == 152 || a->id == 155 || a->id == 158);
        }
        CHECK(gifts == 3, "%s: %d of ELM's gifts", G[i].fixture, gifts);
        if (!bad) printf("  %s ok (next boss %s)\n", G[i].fixture, next->title);
    }
    return bad;
}

int main(int argc, char** argv) {
    if (argc < 2) return 2;
    game(argv[1], "yellow", &PD_GB_CONFIG_YELLOW, &pd_guide_gb_yellow, 74, 10, 12, 1, 3, 135, 134, 1, false);
    game(argv[1], "red", &PD_GB_CONFIG_RED, &pd_guide_gb_red, 74, 12, 14, 177, 176, 9, 6, 0, true);
    game(argv[1], "blue", &PD_GB_CONFIG_BLUE, &pd_guide_gb_blue, 74, 12, 14, 177, 176, 9, 6, 0, true);
    bad += here_route1();
    bad += crystal();
    bad += crystal_de(argv[1]);
    bad += gold_silver(argv[1]);
    printf("%s\n", bad ? "FAILED" : "PASS gb guide");
    return bad != 0;
}
