// make test-missions ROMS=<dir with the ROMs>: the MISSIONS tab's reader (pd_missions.c) against what the app's
// MissionsTest / QuestMenuMissionsTest check on the same saves - Unbound's Mission Log and its story line (the game's own
// GetStory, run on the side), Lazarus's quest menu, Odyssey's flag quests. A game whose ROM isn't there is skipped.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_game.h"
#include "../core/pd_missions.h"
#include "../core/pd_settings.h"
#include "../core/pd_snapshot.h"
#include "../core/pd_ui.h"

static uint8_t ram[0x40000], iram[0x8000];
static int bad;

static bool rd(void* c, uint32_t a, void* o, size_t n) {
    (void) c;
    if (a >= 0x02000000 && a < 0x02040000 && n <= 0x40000 - (a - 0x02000000)) { memcpy(o, ram + a - 0x02000000, n); return true; }
    if (a >= 0x03000000 && a < 0x03008000 && n <= 0x8000 - (a - 0x03000000)) { memcpy(o, iram + a - 0x03000000, n); return true; }
    return false;
}

static bool fixture(const char* dir, const char* name) {
    // dir may list several folders, ':' between them (the fixtures are split across checkouts).
    char p[1024], base[1024];
    memset(ram, 0, sizeof ram);
    memset(iram, 0, sizeof iram);
    FILE* f = NULL;
    for (const char* d = dir; d && *d && !f;) {
        const char* end = strchr(d, ':');
        size_t l = end ? (size_t) (end - d) : strlen(d);
        snprintf(base, sizeof base, "%.*s/%s", (int) l, d, name);
        snprintf(p, sizeof p, "%s/ewram.bin", base);
        f = fopen(p, "rb");
        d = end ? end + 1 : NULL;
    }
    if (!f) { printf("FAIL no %s fixture\n", name); bad++; return false; }
    fread(ram, 1, sizeof ram, f);
    fclose(f);
    snprintf(p, sizeof p, "%s/iwram.bin", base);
    if ((f = fopen(p, "rb"))) { fread(iram, 1, sizeof iram, f); fclose(f); }
    return true;
}

static bool game(struct pd_game* g, const char* romDir, const char* file) {
    static uint8_t* rom;
    char p[1024];
    snprintf(p, sizeof p, "%s/%s", romDir, file);
    FILE* f = fopen(p, "rb");
    if (!f) { printf("skip %s (no ROM)\n", file); return false; }
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    free(rom);
    rom = malloc((size_t) n);
    if (!rom || fread(rom, 1, (size_t) n, f) != (size_t) n) { fclose(f); return false; }
    fclose(f);
    static unsigned load;
    memset(g, 0, sizeof *g);
    pd_game_detect(g, rom, (size_t) n);
    g->rom = rom;
    g->romSize = (size_t) n;
    g->loadId = ++load;
    pd_game_identify(g);
    if (!pd_missions_supported(g)) { printf("FAIL %s: no MISSIONS table\n", file); bad++; return false; }
    return true;
}

static void name_of(const struct pd_game* g, int index, char* out, size_t len) {
    const struct pd_mission_record* recs;
    int n = pd_mission_records(g, &recs);
    out[0] = 0;
    for (int i = 0; i < n; i++)
        if (recs[i].index == index) pd_mission_text(g, recs[i].name, NULL, NULL, out, len);
}

static const struct pd_mission* by_name(const struct pd_game* g, const struct pd_mission_log* log, const char* want) {
    char name[96];
    for (int i = 0; i < log->count; i++) {
        name_of(g, log->missions[i].index, name, sizeof name);
        if (!strcmp(name, want)) return &log->missions[i];
    }
    printf("FAIL no mission %s\n", want);
    bad++;
    return NULL;
}

// PD_SHOT_DIR set: the tab drawn over this log (320x240), the mission named `open` opened.
static void draw_tab(const struct pd_game* g, const struct pd_mission_log* log, const char* open, const char* file) {
    const char* dir = getenv("PD_SHOT_DIR");
    if (!dir) return;
    static uint32_t px[320 * 240];
    static struct pd_settings settings;
    static struct pd_ui ui;
    static struct pd_snapshot snap;
    pd_settings_defaults(&settings);
    pd_ui_init(&ui, &settings);
    struct pd_canvas c;
    pd_canvas_init(&c, 320, 240, px);
    ui.missions = log;
    ui.tab = PD_TAB_MISSIONS;
    char name[96];
    for (int i = 0; open && i < log->count; i++) {
        name_of(g, log->missions[i].index, name, sizeof name);
        if (!strcmp(name, open)) ui.missionOpen = log->missions[i].index;
    }
    pd_ui_draw(&ui, &c, g, &snap, NULL);
    char path[512];
    snprintf(path, sizeof path, "%s/%s", dir, file);
    FILE* f = fopen(path, "wb");
    if (!f) return;
    fprintf(f, "P6\n320 240\n255\n");
    for (int i = 0; i < 320 * 240; i++) { fputc(px[i] >> 16 & 255, f); fputc(px[i] >> 8 & 255, f); fputc(px[i] & 255, f); }
    fclose(f);
}

#define CHECK(cond, ...) do { if (!(cond)) { printf("FAIL " __VA_ARGS__); printf("\n"); bad++; } } while (0)

static void unbound(const char* roms, const char* fixtures) {
    struct pd_game g;
    if (!game(&g, roms, "Pokemon Unbound (v2.1.1.1).gba")) return;
    const struct pd_mission_record* recs;
    char s[512];
    CHECK(pd_mission_records(&g, &recs) == 84, "Unbound: %d records", pd_mission_records(&g, &recs));
    CHECK(recs[0].kind == PD_MISSION_KIND_STORY && recs[0].variable == 0x5011, "Unbound: record 0 isn't the story");
    pd_mission_text(&g, recs[0].name, NULL, NULL, s, sizeof s);
    CHECK(!strcmp(s, "A Hero's Journey"), "Unbound: story named '%s'", s);
    const struct pd_mission_item* items;
    CHECK(pd_mission_items(&g, 3, &items) == 25 && pd_mission_items(&g, 6, &items) == 9, "Unbound: checklist sizes");
    pd_mission_items(&g, 3, &items);
    pd_mission_item_name(&g, &items[0], s, sizeof s);
    CHECK(!strcmp(s, "Raikou"), "Unbound: item 0 is '%s'", s);

    static struct pd_mission_log log;
    if (fixture(fixtures, "unbound")) {
        pd_missions_read(&log, &g, rd, NULL);
        CHECK(log.valid && log.hasStory && log.count == 0, "Unbound early: valid %d story %d count %d", log.valid, log.hasStory, log.count);
        pd_mission_text(&g, log.lineText, &log, NULL, s, sizeof s);
        CHECK(log.hasLine && !strcmp(s, "Get Prof. Log's package from the Bellin Town Mart!") && log.lineMapsec == 89,
              "Unbound early story line '%s' (%d)", s, log.lineMapsec);
    }
    if (!fixture(fixtures, "unbound_missions")) return;
    pd_missions_read(&log, &g, rd, NULL);
    static const char* const WANT[] = { "The West Borrius Pokédex", "Portal Purge", "Neighbourly Assistance", "Am I Blind?",
                                        "Honey Gather", "Leg Day", "Major Miner", "Sweet Pie", "Juicy Pie", "Seasonal Research",
                                        "A Life of No Regrets" };
    CHECK(log.count == 11, "Unbound: %d missions", log.count);
    for (int i = 0; i < log.count && i < 11; i++) {
        name_of(&g, log.missions[i].index, s, sizeof s);
        CHECK(!strcmp(s, WANT[i]), "Unbound mission %d is '%s', want '%s'", i, s, WANT[i]);
    }
    const struct pd_mission* m;
    if ((m = by_name(&g, &log, "Honey Gather"))) CHECK(m->state == PD_MISSION_REWARD, "Honey Gather's state");
    if ((m = by_name(&g, &log, "Sweet Pie"))) CHECK(m->state == PD_MISSION_DONE, "Sweet Pie's state");
    if ((m = by_name(&g, &log, "Juicy Pie"))) CHECK(m->state == PD_MISSION_ACTIVE, "Juicy Pie's state");
    if ((m = by_name(&g, &log, "Leg Day"))) {
        CHECK(m->remaining == 148844 && m->number == 150000, "Leg Day %lld / %lld", (long long) m->remaining, (long long) m->number);
        pd_mission_remaining(&g, m, s, sizeof s);
        CHECK(!strcmp(s, "Remaining: 148844"), "Leg Day's remaining '%s'", s);
        pd_mission_description(&g, &log, m, s, sizeof s);
        CHECK(strstr(s, " 150000 ") != NULL, "Leg Day's text '%s'", s);
    }
    if ((m = by_name(&g, &log, "Major Miner"))) CHECK(m->number == 1, "Major Miner %lld", (long long) m->number);
    if ((m = by_name(&g, &log, "A Life of No Regrets"))) CHECK(m->number == 2000, "No Regrets %lld", (long long) m->number);
    if ((m = by_name(&g, &log, "Portal Purge"))) CHECK(m->remaining == 24, "Portal Purge %lld", (long long) m->remaining);
    if ((m = by_name(&g, &log, "Am I Blind?"))) CHECK(m->remaining == 8 && (m->itemsDone & 1), "Am I Blind? %lld", (long long) m->remaining);
    if ((m = by_name(&g, &log, "Seasonal Research"))) {
        pd_mission_description(&g, &log, m, s, sizeof s);
        CHECK(strstr(s, "Summer") != NULL, "Seasonal Research '%s'", s);
    }
    int active = log.hasStory && log.story.state == PD_MISSION_ACTIVE;
    for (int i = 0; i < log.count; i++) active += log.missions[i].state == PD_MISSION_ACTIVE;
    CHECK(active == 9, "Unbound: %d active", active);
    char line[256];
    pd_mission_text(&g, log.lineText, &log, NULL, line, sizeof line);
    CHECK(!strcmp(line, "Challenge the Dresco Town Gym!") && log.lineMapsec == 90, "Unbound story line '%s' (%d)", line, log.lineMapsec);
    pd_mission_reward(&g, &log, "Flower Paradise", s, sizeof s);
    CHECK(!strcmp(s, "Return to Flower Paradise to receive your reward!"), "Unbound reward '%s'", s);
    draw_tab(&g, &log, NULL, "missions-unbound.ppm");
    draw_tab(&g, &log, "Am I Blind?", "missions-unbound-checklist.ppm");
    draw_tab(&g, &log, "Honey Gather", "missions-unbound-reward.ppm");
    printf("PASS Unbound: %d missions, the story line '%s' (the game's GetStory, run on the side)\n", log.count, line);
}

static void lazarus(const char* roms, const char* fixtures) {
    struct pd_game g;
    if (!game(&g, roms, "Pokemon Lazarus (v2.0).gba")) return;
    const struct pd_mission_record* recs;
    char s[256];
    CHECK(pd_mission_records(&g, &recs) == 68, "Lazarus: %d records", pd_mission_records(&g, &recs));
    pd_mission_place(&g, &recs[0], s, sizeof s);
    CHECK(!strcmp(s, "Bronze Fields"), "Lazarus quest 0's place '%s'", s);
    static struct pd_mission_log log;
    if (!fixture(fixtures, "lazarus_srm")) return;
    pd_missions_read(&log, &g, rd, NULL);
    int done = 0, active = 0;
    for (int i = 0; i < log.count; i++) {
        done += log.missions[i].state == PD_MISSION_DONE;
        active += log.missions[i].state == PD_MISSION_ACTIVE;
    }
    CHECK(!log.hasStory && log.count == 41 && done == 16 && active == 25, "Lazarus: %d quests, %d done, %d active", log.count, done, active);
    const struct pd_mission* m = by_name(&g, &log, "Find Pokédex");
    if (m) CHECK(m->text == recs[0].doneText, "Lazarus: a done quest shows its done text");
    draw_tab(&g, &log, "Gym 6", "missions-lazarus.ppm");
    if (fixture(fixtures, "lazarus")) {
        pd_missions_read(&log, &g, rd, NULL);
        name_of(&g, log.count ? log.missions[0].index : -1, s, sizeof s);
        CHECK(log.count == 1 && !strcmp(s, "Find Pokédex") && log.missions[0].state == PD_MISSION_ACTIVE, "Lazarus early: %d quests", log.count);
    }
    pd_mission_reward(&g, &log, "Bronze Fields", s, sizeof s);
    CHECK(!strcmp(s, "Return to Bronze Fields to recieve your reward!"), "Lazarus reward '%s'", s);
    printf("PASS Lazarus: the late save's 41 quests, the early save's first\n");
}

static void mariomon(const char* roms) {
    static const char* const FILES[] = { "Super Mariomon (v1.5.2 Anniversary).gba", "Super Mariomon (v1.5.1 Anniversary).gba",
                                         "Super Mariomon (v1.4.2).gba", "Super Mariomon (v1.3).gba", "Super Mariomon (v1.2.2).gba", "Super Mariomon (v1.2.1).gba" };
    for (size_t k = 0; k < sizeof FILES / sizeof *FILES; k++) {
        struct pd_game g;
        if (!game(&g, roms, FILES[k])) continue;
        const struct pd_mission_record* recs;
        const struct pd_mission_item* items;
        char s[128];
        int n = pd_mission_records(&g, &recs);
        pd_mission_text(&g, recs[0].name, NULL, NULL, s, sizeof s);
        int subs = pd_mission_items(&g, 1, &items);
        bool keys = subs == 7;
        for (int i = 0; keys && i < 7; i++) keys = items[i].key == i;
        CHECK(n == 30 && !strcmp(s, "TOADETTE's Battle School") && keys, "%s: %d quests, '%s', %d sub-quests", FILES[k], n, s, subs);
        if (n == 30 && keys) printf("PASS %s: 30 quests, TOADETTE's seven challenges\n", FILES[k]);
    }
}

static void odyssey(const char* roms, const char* fixtures) {
    struct pd_game g;
    if (!game(&g, roms, "Pokemon Odyssey (v4.1.1).gba")) return;
    const struct pd_mission_record* recs;
    char s[128];
    CHECK(pd_mission_records(&g, &recs) == 38, "Odyssey: %d quests", pd_mission_records(&g, &recs));
    pd_mission_text(&g, recs[6].name, NULL, NULL, s, sizeof s);
    CHECK(!strcmp(s, "Shop LV.3") && recs[5].doneFlag == recs[6].unlockFlag, "Odyssey quest 6 '%s'", s);
    static struct pd_mission_log log;
    if (!fixture(fixtures, "odyssey_quests")) return;
    pd_missions_read(&log, &g, rd, NULL);
    static const char* const WANT[] = { "Talk to me!", "Shop LV.2", "I Want a Shroomish!", "Holy Cow!" };
    static const enum pd_mission_state STATE[] = { PD_MISSION_DONE, PD_MISSION_ACTIVE, PD_MISSION_ACTIVE, PD_MISSION_ACTIVE };
    CHECK(log.count == 4, "Odyssey: %d quests", log.count);
    for (int i = 0; i < log.count && i < 4; i++) {
        name_of(&g, log.missions[i].index, s, sizeof s);
        CHECK(!strcmp(s, WANT[i]) && log.missions[i].state == STATE[i], "Odyssey quest %d '%s'", i, s);
    }
    draw_tab(&g, &log, NULL, "missions-odyssey.ppm");
    printf("PASS Odyssey: four quests as the game showed them\n");
}

// Rhythm's Quest Menu (three lists) on its save, as QuestMenuMissionsTest's rhythmQuestMenu: Main lists Crimescene, Daily
// Pokemart Lottery and A Mysterious Man, Raid ten Team up!, all under way. Both builds.
static void rhythm(const char* roms, const char* fixtures) {
    static const char* const FILES[2][2] = { { "Pokemon Rhythm (v1.6.0).gba", "rhythm_v1_6_0" }, { "Pokemon Rhythm (v1.4.0).gba", "rhythm" } };
    for (int k = 0; k < 2; k++) {
        struct pd_game g;
        if (!game(&g, roms, FILES[k][0])) continue;
        const struct pd_mission_record* recs;
        int n = pd_mission_records(&g, &recs);
        CHECK(n == 82, "%s: %d quests", FILES[k][0], n);
        if (!fixture(fixtures, FILES[k][1])) continue;
        static struct pd_mission_log log;
        pd_missions_read(&log, &g, rd, NULL);
        char s[128], lists[3][400] = { "", "", "" };
        bool active = log.count > 0;
        for (int i = 0; i < log.count; i++) {
            int c = log.missions[i].category;
            if (c < 0 || c > 2) continue;
            name_of(&g, log.missions[i].index, s, sizeof s);
            snprintf(lists[c] + strlen(lists[c]), sizeof lists[c] - strlen(lists[c]), "%s%s", lists[c][0] ? "," : "", s);
            active = active && log.missions[i].state == PD_MISSION_ACTIVE;
        }
        CHECK(!strcmp(lists[0], "Crimescene") && !strcmp(lists[1], "Pokemart Lottery,A Mysterious Man") &&
                  !strcmp(lists[2], "Team up!,Team up!,Team up!,Team up!,Team up!,Team up!,Team up!,Team up!,Team up!,Team up!") && active,
              "%s: [%s] [%s] [%s]", FILES[k][0], lists[0], lists[1], lists[2]);
        if (!bad) printf("PASS %s: 82 quests, the save's three lists\n", FILES[k][0]);
    }
}

int main(int argc, char** argv) {
    if (argc < 3) { fprintf(stderr, "missions_test <fixtures> <roms>\n"); return 2; }
    unbound(argv[2], argv[1]);
    lazarus(argv[2], argv[1]);
    mariomon(argv[2]);
    odyssey(argv[2], argv[1]);
    rhythm(argv[2], argv[1]);
    if (bad) printf("%d failures\n", bad);
    return bad ? 1 : 0;
}
