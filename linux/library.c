/* The library (library.h): the app's LibraryActivity drawn with the companion's pieces (3ds/core). */
#include "library.h"
#include "bug_report.h"
#include "rom_zip.h"
#include "shared_save.h"

// Names and paths are cut to their buffers on purpose.
#pragma GCC diagnostic ignored "-Wformat-truncation"

#include <SDL.h>
#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <signal.h>
/* PD_CURL: covers are downloaded by starting curl. Windows has no posix_spawn, and the Switch build never goes online
 * (docs/plans/switch-port.md): both keep the local covers only. */
#if !defined(_WIN32) && !defined(PD_SWITCH)
#define PD_CURL 1
#endif
#ifdef PD_CURL
#include <spawn.h>
#endif
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#ifdef PD_CURL
#include <sys/wait.h>
#endif
#include <time.h>
#include <unistd.h>

#include "cover_png.h"
#include "licenses.h"
#include "pd_bps.h"
#include "pd_ds_save.h"
#include "pd_fs.h"
#include "pd_games.h"
#include "pd_icons_gen.h"
#include "pd_library.h"
#include "pd_library_internal.h"
#include "pd_menu.h"
#include "pd_save.h"
#include "pd_settings.h"
#include "pd_tables.h"
#include "bug_report.h"
#include "rom_zip.h"
#ifdef PD_RETROACHIEVEMENTS
#include "ra.h"
#endif
#include "pd_sha1.h"
#include "pd_style.h"
#include "pd_tr.h"

/* The 3DS library's art (pd_library_draw.c): the rail's icons and the flower at 24 px. */
extern const struct pd_art LIB_ICON_GAMES, LIB_ICON_EDIT, LIB_ICON_TRADE, LIB_ICON_SETTINGS;
void lib_draw_logo_24(struct pd_canvas *c, int x, int y);

#define COVER 320 // a cover's square, in pixels: drawn at the screen's resolution, not the canvas's
#define MAX_GAMES 1024
#define FOCUS_RING 0xFFB238 // AppColors.focusRing
#define M 8                 // the page's margin
#define HEADER_H 30
#define PILL_H 22
#define GAP 8

enum console { C_GB, C_GBC, C_GBA, C_DS, C_GC };
enum view { V_ALL, V_FAV, V_RECENT, V_GB, V_GBC, V_GBA, V_DS, V_GC, V_HACKS, V_COUNT };
enum page {
  P_GAMES, P_TOOLS, P_SETTINGS,
#ifdef PD_RETROACHIEVEMENTS
  P_RETRO,
#endif
  P_COUNT
};
enum focus { F_RAIL, F_HEADER, F_PILLS, F_GAMES };
#define TOOL_COUNT 7 // TOOLS' cards: SAVE EDITOR, TRADE SAVES, PATCH A ROM, COLLECTION, PAL PARK, POKé TRANSFER, LINK PLAY
enum sort { S_NAME, S_RECENT, S_ADDED, S_COUNT }; // the app's NAME / LAST PLAYED / DATE ADDED
enum { CS_NONE, CS_PATH, CS_READY, CS_FAILED };

struct game {
  char path[PATH_MAX], file[256], rom[256], title[96], coverPath[PATH_MAX]; // rom: rom_name
  enum console console;
  bool hack, fav, favSet, hasSave;
  bool hidden; // HIDE (a game's menu): out of every view until SETTINGS > HIDDEN GAMES shows it again
  unsigned long long played; // YYYYMMDDhhmmss, 0 = never
  long long added;           // when the list first had it (seconds since 1970), 0 = not yet dated
  bool addedInitial;         // dated with the whole list the first time (or a new folder's first scan): never NEW
  long size, mtime;
  char sha1[41];
  bool sha1Known, named;
  // Filled by the worker: the cover's pixels, then its state; a hash, then hashed.
  uint32_t *coverPx;
  SDL_atomic_t coverState, hashed;
  char workerSha1[41]; // the worker's own copy (it never reads sha1, the UI thread's): set, then hashed = 2
  unsigned serial;
  char coverFile[PATH_MAX]; // DATA/covers/<file>.png: a fetched cover
  bool coverFit;            // a box (no square icon on SteamGridDB): drawn whole
  char code[5];             // a DS cart's game code
};

static struct game *games;
static int gameCount;
static int shown[MAX_GAMES], shownCount, counts[V_COUNT];
static char dataDir[PATH_MAX], savesDir[PATH_MAX], stateFile[PATH_MAX], titlesFile[PATH_MAX], settingsFile[PATH_MAX];
static const struct lib_host *host;
static struct pd_settings settings;
static int page = P_GAMES, focus = F_GAMES, view = V_ALL, sortBy = S_NAME, railCursor, headerCursor;
static bool grid = true, quit, menuOpen, closeAsk, importAsk;
// A seasonal theme's window opened: its one-time "a limited theme is here" notice (once a season, kept in library.txt).
static bool seasonalAsk;
static int seasonalTheme;
static char seasonalShown[24];
static char importSrc[PATH_MAX];
static int importGame;
/* SEND A BUG REPORT's question (bug_report.h): asked from SETTINGS, or by itself after a crash ([bugAskCrash]). */
static bool bugAsk, bugAskCrash;
static bool infoOpen;   // a game's INFO window (its menu's INFO)
static bool licensesOpen; // SETTINGS > LICENSES' text over the library (licenses.h)
static int licensesTop;   // its first line shown
static int licenses_page_lines(void);
static int licenses_section(int from, int dir);
static bool searchOpen; // SEARCH's field in the header takes the keyboard (or Steam's on-screen keyboard)
static char query[64];  // what SEARCH filters the list by (kept after the field closes, until cleared)
static bool sortOpen;   // the header's sort button opened its pick-list (NAME / LAST PLAYED / DATE ADDED)
static bool addedStore; // the state file has dates already: a game seen now for the first time is new
// BUTTON COLORS: 0 the app's (red A, yellow B, blue X, green Y), 1 the Xbox pad's (green A, red B, blue X, yellow Y).
// The hosts start on 1, so the legend reads green A, red B; the setting still switches them.
static int faceColors = 1;
static int selected, scroll, columns = 4, menuCursor, settingsCursor, settingsScroll, toolCursor;
static int toolScroll;
static bool cheatsOpen, cheatFormOpen;
static const char *picked;

/* What the last draw laid out under the pointer: the same rectangles it drew, so clicks need no second copy of the layout. */
enum {
  LIB_HIT_RAIL = 1, LIB_HIT_SORT, LIB_HIT_GRID, LIB_HIT_SEARCH, LIB_HIT_PILL, LIB_HIT_GAME, LIB_HIT_SETTING, LIB_HIT_TOOL, LIB_HIT_MENU, LIB_HIT_CLOSE, LIB_HIT_SORT_PICK, LIB_HIT_IMPORT,
  LIB_HIT_PATCH, LIB_HIT_LINK, LIB_HIT_COLLECTION, LIB_HIT_DS_ROW,
  LIB_HIT_RA_ROW, LIB_HIT_SEASONAL, LIB_HIT_CHEAT, LIB_HIT_BUG, LIB_HIT_LICENSES,
};
struct lib_hit {
  int x, y, w, h, action, arg;
};
static struct lib_hit libHits[512];
static int libHitCount;
static void hit_add(int x, int y, int w, int h, int action, int arg);

/* PATCH A ROM: a small file browser of its own, in the page. A .bps first, then the ROM it fits, then the folder the
 * patched copy goes in. */
enum { PS_NONE, PS_PATCH, PS_ROM, PS_DIR, PS_DONE };
static int patchStage, patchCursor, patchScroll, patchCount;
static char patchCwd[PATH_MAX], patchBps[PATH_MAX], patchRom[PATH_MAX], patchOut[PATH_MAX], patchNote[256];
static char patchNames[200][PATH_MAX];
static unsigned char patchKind[200]; // 0 use-this-folder, 1 folder, 2 file, 3 parent
static int hit_under(int x, int y);
static void patch_list(void);
static void patch_start(void);
static void patch_keys(unsigned down);
static void patch_pointer(int x, int y, bool click, int wheel);
static void patch_draw(struct pd_canvas *c);
static void say(const char *text);

/* LINK PLAY: two to four GBA games, run together by armGBA (a pair file). Player 1 keeps the keyboard and controller 1;
 * player 2 has WASD, K / L, U / I and O / P, player 3 the numpad, player 4 T / F / G / H and R / Y. */
static int linkStage, linkCursor, linkScroll, linkCount, linkPick[4];
static char linkPairPath[PATH_MAX];
static void link_start(void);
static void link_keys(unsigned down);
static void link_pointer(int x, int y, bool click, int wheel);
static void link_draw(struct pd_canvas *c);
static int link_rows(void) {
  int n = 0;
  for (int i = 0; i < gameCount; i++)
    if (games[i].console == C_GBA)
      n++;
  return n;
}
static int link_game_at(int row) {
  for (int i = 0; i < gameCount; i++)
    if (games[i].console == C_GBA && row-- == 0)
      return i;
  return -1;
}
static void link_start(void) {
  linkStage = 1;
  linkCursor = linkScroll = linkCount = 0;
  linkPairPath[0] = 0;
}
static void link_write(void) {
  if (linkCount < 2) {
    say("Pick at least two games");
    return;
  }
  char dir[PATH_MAX];
  snprintf(dir, sizeof dir, "%s/links", savesDir);
  pd_mkdir(dir);
  snprintf(linkPairPath, sizeof linkPairPath, "%s/PokeDaisy Link.gba2", dir);
  FILE *f = fopen(linkPairPath, "wb");
  if (!f) {
    say("Can't make the link file");
    linkStage = 0;
    return;
  }
  for (int i = 0; i < linkCount; i++)
    fprintf(f, "%s\n", games[linkPick[i]].path);
  fclose(f);
  picked = linkPairPath;
  linkStage = 0;
}
static void link_enter(void) {
  int at = link_game_at(linkCursor);
  if (at < 0)
    return;
  for (int i = 0; i < linkCount; i++)
    if (linkPick[i] == at) {
      for (int j = i; j + 1 < linkCount; j++)
        linkPick[j] = linkPick[j + 1];
      linkCount--;
      return;
    }
  if (linkCount >= 4) {
    say("Four players at most");
    return;
  }
  linkPick[linkCount++] = at;
}
static void link_keys(unsigned down) {
  if (down & LIB_MENU) {
    linkStage = 0;
    return;
  }
  if (down & LIB_START) {
    if (linkCount) link_write();
    else linkStage = 0;
    return;
  }
  if (down & LIB_B) {
    if (linkCount) {
      linkCount = 0;
    } else {
      linkStage = 0;
    }
    return;
  }
  int n = link_rows();
  if (down & LIB_UP) {
    if (linkCursor > 0)
      linkCursor--;
    else
      linkCursor = n ? n - 1 : 0;
  }
  if (down & LIB_DOWN) {
    if (n)
      linkCursor = (linkCursor + 1) % n;
  }
  if (down & LIB_A)
    link_enter();
}
static void link_draw(struct pd_canvas *c) {
  pd_fill(c, 0, 0, c->w, c->h, 0x0E0E12);
  int x = M, y = M, w = c->w - 2 * M, h = c->h - 2 * M;
  int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
  int ix = x + f + 10, iy = y + f + 8, iw = w - 2 * f - 20;
  char title[64];
  snprintf(title, sizeof title, "LINK PLAY: %d OF 4 PICKED", linkCount);
  pd_text_fit(c, ix, iy, iw, title, PD_VALUE, PD_VALUE_SHADOW);
  iy += 24;
  pd_text_fit(c, ix, iy, iw, "Player 1 first, then player 2, and so on", PD_MUTED, PD_MUTED_SHADOW);
  iy += 20;
  int rows = (y + h - f - 34 - iy) / 24;
  if (rows < 1) rows = 1;
  if (linkCursor < linkScroll) linkScroll = linkCursor;
  if (linkCursor >= linkScroll + rows) linkScroll = linkCursor - rows + 1;
  for (int r = 0; r < rows; r++) {
    int row = linkScroll + r;
    int at = link_game_at(row);
    if (at < 0) break;
    int ry = iy + r * 24;
    bool cur = row == linkCursor;
    if (cur) pd_fill(c, ix - 4, ry, iw + 8, 22, PD_ROW_SELECTED);
    int place = 0;
    for (int i = 0; i < linkCount; i++)
      if (linkPick[i] == at)
        place = i + 1;
    char line[96];
    if (place)
      snprintf(line, sizeof line, "%d %s", place, games[at].title);
    else
      snprintf(line, sizeof line, "  %s", games[at].title);
    pd_text_fit(c, ix + 4, pd_text_y(ry, 24), iw - 8, line, cur ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
    hit_add(ix - 4, ry, iw + 8, 22, LIB_HIT_LINK, row);
  }
  pd_text_fit(c, ix, y + h - f - 26, iw, "A picks 2 to 4   START links   B clears", PD_MUTED, PD_MUTED_SHADOW);
}
static void link_pointer(int x, int y, bool click, int wheel) {
  (void)x;
  int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (click && h && h->action == LIB_HIT_LINK) {
    linkCursor = h->arg;
    link_enter();
  } else if (wheel) {
    linkCursor += wheel > 0 ? -wheel : -wheel;
    int n = link_rows();
    if (linkCursor < 0) linkCursor = 0;
    if (linkCursor >= n) linkCursor = n ? n - 1 : 0;
  }
}

/* COLLECTION: every Pokémon this host can read, from each GBA, Gen 4 and Gen 5 save's party and boxes. */
struct collection_mon {
  char game[42], name[28], where[10];
  int level;
  bool shiny;
};
static struct collection_mon *collMons;
static int collCount, collCap, collCursor, collScroll;
static int collectionOpen;
static void collection_add(const char *game, const char *name, int level, bool shiny, const char *where) {
  if (collCount == collCap) {
    int cap = collCap ? collCap * 2 : 256;
    struct collection_mon *grown = realloc(collMons, (size_t)cap * sizeof *grown);
    if (!grown)
      return;
    collMons = grown;
    collCap = cap;
  }
  struct collection_mon *row = &collMons[collCount++];
  snprintf(row->game, sizeof row->game, "%s", game);
  snprintf(row->name, sizeof row->name, "%s", name);
  row->level = level;
  row->shiny = shiny;
  snprintf(row->where, sizeof row->where, "%s", where);
}

static void collection_ds(const char *path) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return;
  if (fseek(f, 0, SEEK_END) || ftell(f) < 0x80000) {
    fclose(f);
    return;
  }
  fseek(f, 0, SEEK_SET);
  size_t len = 0x80000;
  uint8_t *bytes = malloc(len);
  if (!bytes || fread(bytes, 1, len, f) != len) {
    free(bytes);
    fclose(f);
    return;
  }
  fclose(f);
  struct pd_ds_save save;
  if (pd_ds_open(&save, bytes, len)) {
    free(bytes);
    return;
  }
  free(bytes);
  for (int i = 0; i < pd_ds_party_count(&save); i++) {
    struct pd_ds_mon m;
    if (!pd_ds_party_mon(&save, i, &m) || m.empty || m.badEgg || m.egg || m.species <= 0)
      continue;
    collection_add(save.l.label, m.nickname[0] ? m.nickname : pd_ds_save_species_name(m.species), m.level, pd_ds_shiny(&m), "PARTY");
  }
  for (int box = 0; box < save.l.boxes; box++) {
    for (int slot = 0; slot < 30; slot++) {
      struct pd_ds_mon m;
      if (!pd_ds_box_mon(&save, box, slot, &m) || m.empty || m.badEgg || m.egg || m.species <= 0)
        continue;
      char where[10];
      snprintf(where, sizeof where, "BOX %d", box + 1);
      collection_add(save.l.label, m.nickname[0] ? m.nickname : pd_ds_save_species_name(m.species), m.level, pd_ds_shiny(&m), where);
    }
  }
  pd_ds_close(&save);
}

static void collection_open(void) {
  collCount = 0;
  collCursor = collScroll = 0;
  collectionOpen = 1;
  for (int gi = 0; gi < gameCount; gi++) {
    const char *path = games[gi].path;
    const char *ext = strrchr(path, '.');
    if (!ext || strcasecmp(ext, ".gba"))
      continue;
    char code[5] = {0};
    FILE *rf = fopen(path, "rb");
    if (rf) {
      if (fseek(rf, 0xAC, SEEK_SET) == 0 && fread(code, 1, 4, rf) != 4)
        code[0] = 0; // a short read leaves no game code, so no save layout
      fclose(rf);
    }
    const struct pd_save_layout *layout = pd_save_layout_for(code);
    if (!layout)
      continue;
    char sav[PATH_MAX];
    pd_save_path(savesDir, path, sav, sizeof sav);
    FILE *f = fopen(sav, "rb");
    if (!f)
      continue;
    static unsigned char bytes[PD_SAVE_MAX_SIZE];
    size_t n = fread(bytes, 1, sizeof bytes, f);
    fclose(f);
    struct pd_save *save = calloc(1, sizeof *save);
    if (!save)
      continue;
    if (n && !pd_save_parse(save, bytes, n, layout)) {
      int party = pd_save_party_count(save);
      for (int i = 0; i < party + PD_SAVE_BOXES * PD_SAVE_BOX_SLOTS; i++) {
        struct pd_mon mon;
        bool have = i < party ? pd_save_party_mon(save, i, &mon)
                              : pd_save_box_mon(save, (i - party) / PD_SAVE_BOX_SLOTS, (i - party) % PD_SAVE_BOX_SLOTS, &mon);
        if (!have || mon.egg || mon.species <= 0)
          continue;
        const char *name = mon.nickname[0] ? mon.nickname
                           : mon.species > 0 && mon.species < pd_species_names_count ? pd_species_names[mon.species]
                                                                                    : "?";
        char where[10];
        if (i < party)
          snprintf(where, sizeof where, "PARTY");
        else
          snprintf(where, sizeof where, "BOX %d", (i - party) / PD_SAVE_BOX_SLOTS + 1);
        collection_add(games[gi].title, name, mon.level, mon.shiny, where);
      }
    }
    free(save);
  }
  DIR *d = opendir(savesDir);
  if (d) {
    struct dirent *e;
    while ((e = readdir(d))) {
      const char *dot = strrchr(e->d_name, '.');
      if (!dot || strcasecmp(dot, ".sav"))
        continue;
      char path[PATH_MAX];
      snprintf(path, sizeof path, "%s/%s", savesDir, e->d_name);
      collection_ds(path);
    }
    closedir(d);
  }
}
static void collection_keys(unsigned down) {
  if (down & (LIB_B | LIB_START | LIB_MENU)) {
    collectionOpen = 0;
    return;
  }
  if (down & LIB_UP) {
    if (collCursor > 0) collCursor--;
    else collCursor = collCount ? collCount - 1 : 0;
  }
  if (down & LIB_DOWN) {
    if (collCount) collCursor = (collCursor + 1) % collCount;
  }
}
static void collection_draw(struct pd_canvas *c) {
  pd_fill(c, 0, 0, c->w, c->h, 0x0E0E12);
  int x = M, y = M, w = c->w - 2 * M, h = c->h - 2 * M;
  int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
  int ix = x + f + 10, iy = y + f + 8, iw = w - 2 * f - 20;
  char title[64];
  snprintf(title, sizeof title, "COLLECTION: %d POKéMON", collCount);
  pd_text_fit(c, ix, iy, iw, title, PD_VALUE, PD_VALUE_SHADOW);
  iy += 24;
  if (!collCount) {
    pd_text_fit(c, ix, iy, iw, "No GBA saves with Pokémon yet.", PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, ix, iy + 24, iw, "Play a game and save, then come back.", PD_MUTED, PD_MUTED_SHADOW);
    return;
  }
  int rows = (y + h - f - 30 - iy) / 20;
  if (rows < 1) rows = 1;
  if (collCursor < collScroll) collScroll = collCursor;
  if (collCursor >= collScroll + rows) collScroll = collCursor - rows + 1;
  for (int r = 0; r < rows; r++) {
    int i = collScroll + r;
    if (i >= collCount) break;
    int ry = iy + r * 20;
    bool cur = i == collCursor;
    if (cur) pd_fill(c, ix - 4, ry, iw + 8, 20, PD_ROW_SELECTED);
    char line[96];
    snprintf(line, sizeof line, "%s%s", collMons[i].name, collMons[i].shiny ? " *" : "");
    pd_text_fit(c, ix + 4, ry + 2, iw / 2, line, cur ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
    snprintf(line, sizeof line, "Lv%d  %s", collMons[i].level, collMons[i].where);
    pd_text(c, ix + iw / 2, ry + 2, line, PD_MUTED, PD_MUTED_SHADOW);
    snprintf(line, sizeof line, "%s", collMons[i].game);
    pd_text_fit(c, ix + iw - iw / 3, ry + 2, iw / 3, line, PD_MUTED, PD_MUTED_SHADOW);
    hit_add(ix - 4, ry, iw + 8, 20, LIB_HIT_COLLECTION, i);
  }
  pd_text_fit(c, ix, y + h - f - 22, iw, "B / START closes", PD_MUTED, PD_MUTED_SHADOW);
}
static void collection_pointer(int x, int y, bool click, int wheel) {
  (void)x;
  int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (click && h && h->action == LIB_HIT_COLLECTION)
    collCursor = h->arg;
  else if (wheel) {
    collCursor += wheel > 0 ? -wheel : -wheel;
    if (collCursor < 0) collCursor = 0;
    if (collCursor >= collCount) collCursor = collCount ? collCount - 1 : 0;
  }
}

static void say(const char *text);
static void state_save(void);

/* ---- TOOLS: the 3DS library's SAVE EDITOR and TRADE SAVES, drawn on this host's canvas ----
 * The editor is the shared C one (3ds/core/pd_library_saves.c). It is given a view of this library's games whose save is
 * in SAVES/, and the host callbacks below read and write those files. The 3DS's two screens are drawn one above the other
 * when the window has room, else side by side. */
static struct pd_library toolLib;
static bool toolOpen;
static int toolPage;
static int toolViewW = LIB_W, toolViewH = LIB_H;
static uint8_t *toolRomBuf;
static size_t toolRomCap;

static const char *file_name_of(const char *path) {
  const char *slash = strrchr(path, '/'), *back = strrchr(path, '\\');
  if (back && (!slash || back > slash))
    slash = back;
  return slash ? slash + 1 : path;
}

static long tool_read_rom(void *ctx, const char *file, long offset, void *buf, long len) {
  (void)ctx;
  FILE *f = fopen(file, "rb");
  if (!f)
    return -1;
  long n = fseek(f, offset, SEEK_SET) ? 0 : (long)fread(buf, 1, (size_t)len, f);
  fclose(f);
  return n;
}

static void tool_save_path(const char *romPath, char *out, size_t size);
static void save_seen(const char *path);

static long tool_read_save(void *ctx, const char *file, uint8_t *buf, long max) {
  (void)ctx;
  char path[PATH_MAX];
  tool_save_path(file, path, sizeof path);
  save_seen(path); // what a write later checks the file against (or that there's still none)
  FILE *f = fopen(path, "rb");
  if (!f)
    return -1;
  long n = (long)fread(buf, 1, (size_t)max, f);
  bool bad = ferror(f) != 0;
  fclose(f);
  return bad ? -1 : n;
}

static bool tool_same_file(const char *path, const uint8_t *bytes, long len) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return false;
  uint8_t back[8192];
  long at = 0;
  bool same = true;
  while (same) {
    size_t n = fread(back, 1, sizeof back, f);
    if (at + (long) n > len || memcmp(back, bytes + at, n)) {
      same = false;
      break;
    }
    at += (long) n;
    if (n < sizeof back)
      break;
  }
  bool eof = fgetc(f) == EOF;
  fclose(f);
  return same && eof && at == len;
}

/* ---- writing saves (TOOLS, PAL PARK, POKé TRANSFER, IMPORT SAVE): the only way this file writes one ----
 * The app's rules: never a write without a backup first, never over a save that changed since it was read (another
 * emulator, a sync, a copy put in by hand: its newer progress would be lost), never while a game is open (the core
 * writes its battery save on its own), and saves that go together (a trade, PAL PARK, POKé TRANSFER) all written or none. */
static bool gamePlaying; // library_pause: a core has a game open, so no save is written from here

// What the tools read of each save, by its path's hash: its length and a hash of its bytes ("absent" when there was
// none), to tell at write time that the file is still what they read. Room for every game's save (MISSING and COLLECTION
// read them all), the one read longest ago giving its place past that.
#define SEEN_SAVES (2 * MAX_GAMES)
static struct seen_save {
  uint64_t key; // 0 = free
  bool absent;
  long long size;
  uint64_t hash;
  unsigned age;
} seenSaves[SEEN_SAVES];
static unsigned seenClock;

static uint64_t path_key(const char *path) {
  uint64_t h = 0xCBF29CE484222325ull;
  for (const unsigned char *p = (const unsigned char *)path; *p; p++)
    h = (h ^ *p) * 0x100000001B3ull;
  return h ? h : 1;
}

/* The file's length and FNV-1a hash. false = no file (errno ENOENT: [absent]) or it couldn't be read through. */
static bool save_fingerprint(const char *path, bool *absent, long long *size, uint64_t *hash) {
  *absent = false;
  *size = 0;
  *hash = 0xCBF29CE484222325ull;
  FILE *f = fopen(path, "rb");
  if (!f) {
    *absent = errno == ENOENT;
    return false;
  }
  unsigned char chunk[8192];
  size_t got;
  while ((got = fread(chunk, 1, sizeof chunk, f)) > 0) {
    for (size_t i = 0; i < got; i++)
      *hash = (*hash ^ chunk[i]) * 0x100000001B3ull;
    *size += (long long)got;
  }
  bool ok = !ferror(f);
  fclose(f);
  return ok;
}

/* The save at [path] as it is now is the one the tools have read (or none, when there's no file). */
static void save_seen(const char *path) {
  const uint64_t key = path_key(path);
  struct seen_save *slot = NULL;
  for (int i = 0; i < SEEN_SAVES && !slot; i++)
    if (seenSaves[i].key == key)
      slot = &seenSaves[i];
  for (int i = 0; i < SEEN_SAVES && !slot; i++)
    if (!seenSaves[i].key)
      slot = &seenSaves[i];
  if (!slot) { // the one read longest ago gives its place
    slot = &seenSaves[0];
    for (int i = 1; i < SEEN_SAVES; i++)
      if (seenSaves[i].age < slot->age)
        slot = &seenSaves[i];
  }
  slot->key = key;
  bool absent;
  if (!save_fingerprint(path, &absent, &slot->size, &slot->hash) && !absent)
    slot->key = 0; // unreadable: nothing may be written over it
  slot->absent = absent;
  slot->age = ++seenClock;
}

/* The save is still what was read: same bytes, or still no file. false when it was never read or can't be read now. */
static bool save_unchanged(const char *path) {
  const uint64_t key = path_key(path);
  for (int i = 0; i < SEEN_SAVES; i++) {
    const struct seen_save *s = &seenSaves[i];
    if (s->key != key)
      continue;
    bool absent;
    long long size;
    uint64_t hash;
    if (!save_fingerprint(path, &absent, &size, &hash))
      return absent && s->absent;
    return !s->absent && size == s->size && hash == s->hash;
  }
  return false;
}

static int newest_backup_first(const void *a, const void *b) { return -strcmp(*(char *const *)a, *(char *const *)b); }

/* [path]'s copy in SAVES/pokedaisy-backups before it's written, the way the host backs a save up before a game opens
 * (main.c's save_backup, Android's SaveBackups): STEM.backup-YYYYmmdd-HHMMSS.EXT, a new copy only when the bytes differ
 * from the newest one's, the newest 10 kept. No file yet = nothing to keep. false = the copy couldn't be made: then the
 * save isn't written. */
static bool save_backup_before_write(const char *path) {
  FILE *in = fopen(path, "rb");
  if (!in)
    return errno == ENOENT;
  unsigned char *data = NULL;
  size_t len = 0, cap = 0;
  bool ok = true;
  for (;;) {
    if (len == cap) {
      unsigned char *more = cap < (64u << 20) ? realloc(data, cap ? cap * 2 : 1u << 16) : NULL;
      if (!more) {
        ok = false;
        break;
      }
      data = more;
      cap = cap ? cap * 2 : 1u << 16;
    }
    size_t got = fread(data + len, 1, cap - len, in);
    len += got;
    if (got == 0)
      break;
  }
  ok = ok && !ferror(in);
  fclose(in);
  if (!ok || !len) {
    free(data);
    return ok; // an empty file holds no progress to keep
  }
  char dir[PATH_MAX];
  snprintf(dir, sizeof dir, "%s/pokedaisy-backups", savesDir);
  struct stat st;
  if (stat(dir, &st) && pd_mkdir(dir) && stat(dir, &st)) {
    free(data);
    return false;
  }
  const char *file = file_name_of(path), *dot = strrchr(file, '.');
  char stem[300], ext[32] = "sav";
  snprintf(stem, sizeof stem, "%.*s.backup-", dot && dot != file ? (int)(dot - file) : (int)strlen(file), file);
  if (dot && dot != file)
    snprintf(ext, sizeof ext, "%s", dot + 1);
  char *names[256];
  int count = 0;
  DIR *d = opendir(dir);
  for (struct dirent *e; d && (e = readdir(d)) && count < 256;)
    if (!strncmp(e->d_name, stem, strlen(stem)) && !strstr(e->d_name, ".tmp") && (names[count] = strdup(e->d_name)))
      count++;
  if (d)
    closedir(d);
  qsort(names, (size_t)count, sizeof *names, newest_backup_first);
  bool write = true;
  char dst[PATH_MAX + 320], tmp[PATH_MAX + 330];
  if (count) { // the newest copy already holds these bytes: nothing new to keep
    snprintf(dst, sizeof dst, "%s/%s", dir, names[0]);
    FILE *last = fopen(dst, "rb");
    if (last) {
      size_t at = 0, got;
      unsigned char chunk[8192];
      bool same = true;
      while (same && (got = fread(chunk, 1, sizeof chunk, last)) > 0) {
        same = at + got <= len && !memcmp(chunk, data + at, got);
        at += got;
      }
      write = !(same && !ferror(last) && at == len);
      fclose(last);
    }
  }
  if (write) {
    char stamp[40];
    time_t now = time(NULL);
    struct tm *t = localtime(&now);
    if (!t || !strftime(stamp, sizeof stamp, "%Y%m%d-%H%M%S", t))
      snprintf(stamp, sizeof stamp, "%lld", (long long)now);
    // A second write in the same second gets a letter: it sorts after the plain name, so it stays the newest.
    size_t base = strlen(stamp);
    for (char c = 'a'; c <= 'z'; c++) {
      snprintf(dst, sizeof dst, "%s/%s%s.%s", dir, stem, stamp, ext);
      if (stat(dst, &st))
        break;
      stamp[base] = c;
      stamp[base + 1] = 0;
    }
    snprintf(tmp, sizeof tmp, "%s.tmp", dst);
    FILE *out = fopen(tmp, "wb");
    ok = out && fwrite(data, 1, len, out) == len && fflush(out) == 0 && fsync(fileno(out)) == 0;
    if (out && fclose(out))
      ok = false;
    ok = ok && !stat(tmp, &st) && st.st_size == (off_t)len && pd_rename(tmp, dst) == 0;
    if (!ok)
      remove(tmp);
  }
  // The newest 10 stay (a new copy counts as the newest).
  for (int i = ok && write ? 9 : 10; ok && i < count; i++) {
    snprintf(dst, sizeof dst, "%s/%s", dir, names[i]);
    remove(dst);
  }
  for (int i = 0; i < count; i++)
    free(names[i]);
  free(data);
  return ok;
}

/* [len] bytes into [path], flushed to the disk and read back. false = not all there (the file is removed). */
static bool write_synced(const char *path, const uint8_t *bytes, size_t len) {
  FILE *f = fopen(path, "wb");
  bool ok = f && fwrite(bytes, 1, len, f) == len && fflush(f) == 0 && fsync(fileno(f)) == 0;
  if (f && fclose(f))
    ok = false;
  ok = ok && tool_same_file(path, bytes, (long)len);
  if (!ok)
    remove(path);
  return ok;
}

/* [n] saves written together: each still what was read, backed up, its new bytes written beside it and read back,
 * then put in place. Any failure before the first is in place leaves every save as it was; if a later one can't be put
 * in place, the ones already replaced get their old bytes back. false = refused, with why. */
static bool saves_write_all(int n, const char *const *paths, const uint8_t *const *bytes, const size_t *lens, char *why,
                            size_t whyLen) {
  enum { MAX = 2 };
  if (n < 1 || n > MAX) {
    snprintf(why, whyLen, "Couldn't write the saves");
    return false;
  }
  if (gamePlaying) {
    snprintf(why, whyLen, "Close the game first");
    return false;
  }
  if (n == 2 && !strcmp(paths[0], paths[1])) {
    snprintf(why, whyLen, "Pick two different saves");
    return false;
  }
  for (int i = 0; i < n; i++)
    if (!save_unchanged(paths[i])) {
      snprintf(why, whyLen, "%s changed since it was read: open it again", file_name_of(paths[i]));
      return false;
    }
  char temps[MAX][PATH_MAX + 8], undo[MAX][PATH_MAX + 8];
  bool hadOld[MAX] = {false};
  for (int i = 0; i < n; i++) {
    snprintf(temps[i], sizeof temps[i], "%s.new", paths[i]);
    snprintf(undo[i], sizeof undo[i], "%s.old", paths[i]);
  }
  for (int i = 0; i < n; i++)
    if (!save_backup_before_write(paths[i])) {
      snprintf(why, whyLen, "Couldn't back up %s: nothing was written", file_name_of(paths[i]));
      return false;
    }
  for (int i = 0; i < n; i++)
    if (!write_synced(temps[i], bytes[i], lens[i])) {
      for (int k = 0; k < i; k++)
        remove(temps[k]);
      snprintf(why, whyLen, "Couldn't write %s: nothing was written", file_name_of(paths[i]));
      return false;
    }
  // Each old save's bytes beside it, so a save already replaced can be put back if a later one can't be.
  for (int i = 0; n > 1 && i < n; i++) {
    FILE *in = fopen(paths[i], "rb");
    if (!in)
      continue; // a new save: nothing to put back
    FILE *out = fopen(undo[i], "wb");
    bool ok = out != NULL;
    unsigned char chunk[8192];
    size_t got;
    while (ok && (got = fread(chunk, 1, sizeof chunk, in)) > 0)
      ok = fwrite(chunk, 1, got, out) == got;
    ok = ok && !ferror(in) && out && fflush(out) == 0 && fsync(fileno(out)) == 0;
    fclose(in);
    if (out && fclose(out))
      ok = false;
    if (!ok) {
      for (int k = 0; k <= i; k++)
        remove(undo[k]);
      for (int k = 0; k < n; k++)
        remove(temps[k]);
      snprintf(why, whyLen, "Couldn't write %s: nothing was written", file_name_of(paths[i]));
      return false;
    }
    hadOld[i] = true;
  }
  for (int i = 0; i < n; i++) {
    if (pd_rename(temps[i], paths[i]) == 0)
      continue;
    bool restored = true;
    for (int k = 0; k < i; k++) // put back what was already replaced (a save that wasn't there goes again)
      restored = (hadOld[k] ? pd_rename(undo[k], paths[k]) == 0 : remove(paths[k]) == 0) && restored;
    for (int k = i; k < n; k++) {
      remove(temps[k]);
      if (hadOld[k])
        remove(undo[k]);
    }
    snprintf(why, whyLen, restored ? "Couldn't put %s in place: nothing was written"
                                   : "Couldn't put %s in place: the backups are in pokedaisy-backups",
             file_name_of(paths[i]));
    return false;
  }
  for (int i = 0; i < n; i++) {
    if (hadOld[i])
      remove(undo[i]);
    save_seen(paths[i]); // what's there now is what the tools hold
  }
  return true;
}

/* The save the game itself plays with (library.c's save_path): PokeDaisy's own, a zip's by its ROM's name, else a shared
 * one; with none yet, the name the host would make. */
static void tool_save_path(const char *romPath, char *out, size_t size) {
  char name[256];
  if (!rom_save_name(romPath, savesDir, name, sizeof name))
    snprintf(name, sizeof name, "%s", file_name_of(romPath));
  pd_save_path_named(savesDir, romPath, name, out, size);
  struct stat st;
  char shared[PATH_MAX];
  if (stat(out, &st) && shared_save_path(romPath, name, shared, sizeof shared) >= 1 && !stat(shared, &st))
    snprintf(out, size, "%s", shared);
}

// The 3DS host's write (lib_write_saves): saves_write_all's rules, so a failed write leaves every original untouched.
static bool tool_write_saves(void *ctx, int n, const char *const *files, const uint8_t *const *bytes, const long *lens,
                             char *why, size_t whyLen) {
  (void)ctx;
  if (n < 1 || n > 2)
    return false;
  char paths[2][PATH_MAX];
  const char *names[2];
  size_t sizes[2];
  for (int i = 0; i < n; i++) {
    if (lens[i] <= 0) {
      snprintf(why, whyLen, "Couldn't write %s", file_name_of(files[i]));
      return false;
    }
    tool_save_path(files[i], paths[i], sizeof paths[i]);
    names[i] = paths[i];
    sizes[i] = (size_t)lens[i];
  }
  return saves_write_all(n, names, bytes, sizes, why, whyLen);
}

static const uint8_t *tool_load_rom(void *ctx, const char *file, size_t *size) {
  (void)ctx;
  FILE *f = fopen(file, "rb");
  if (!f)
    return NULL;
  long len = fseek(f, 0, SEEK_END) ? -1 : ftell(f); // its length before going back: after SEEK_SET ftell said 0
  if (len <= 0 || fseek(f, 0, SEEK_SET)) {
    fclose(f);
    return NULL;
  }
  if ((size_t)len > toolRomCap) {
    uint8_t *p = realloc(toolRomBuf, (size_t)len);
    if (!p) {
      fclose(f);
      return NULL;
    }
    toolRomBuf = p;
    toolRomCap = (size_t)len;
  }
  bool ok = fread(toolRomBuf, 1, (size_t)len, f) == (size_t)len;
  fclose(f);
  if (!ok)
    return NULL;
  *size = (size_t)len;
  return toolRomBuf;
}

/* PAL PARK and POKé TRANSFER: the DS saves' own page. Gen 4 / 5 saves come from SAVES/ (one .sav per .nds game);
 * the source GBA save is the running library's. */
#define DS_MAX_SAVES 32
enum {
  DS_OFF, DS_PAL_GAME, DS_PAL_MONS, DS_PAL_SAVE, DS_PAL_CONFIRM,
  DS_TR_GAME, DS_TR_MONS, DS_TR_SAVE, DS_TR_CONFIRM, DS_DONE,
};
struct ds_save_ref { char path[PATH_MAX], label[40], file[80]; bool gen5; };
struct ds_pick { int at, species, level; bool shiny; char name[28]; };
static struct ds_save_ref dsSaves[DS_MAX_SAVES];
static int dsSaveCount, dsStage, dsCursor, dsScroll, dsPickCount, dsPick[6];
#define DS_MAX_MONS (24 * 30)
static struct ds_pick dsMons[DS_MAX_MONS];
static int dsMonCount;
static char dsGbaPath[PATH_MAX], dsSrcPath[PATH_MAX], dsDstPath[PATH_MAX], dsNote[160];
static struct pd_save dsGba;
static struct pd_ds_save dsSrc, dsDst;
static bool dsGbaOpen, dsSrcOpen, dsDstOpen;

static void ds_scan_saves(void) {
  dsSaveCount = 0;
  DIR *d = opendir(savesDir);
  if (!d)
    return;
  struct dirent *e;
  while ((e = readdir(d)) && dsSaveCount < DS_MAX_SAVES) {
    const char *dot = strrchr(e->d_name, '.');
    if (!dot || strcasecmp(dot, ".sav"))
      continue;
    char path[PATH_MAX];
    snprintf(path, sizeof path, "%s/%s", savesDir, e->d_name);
    FILE *f = fopen(path, "rb");
    if (!f)
      continue;
    if (fseek(f, 0, SEEK_END) || ftell(f) < 0x80000) {
      fclose(f);
      continue;
    }
    fseek(f, 0, SEEK_SET);
    uint8_t *bytes = malloc(0x80000);
    bool ok = bytes && fread(bytes, 1, 0x80000, f) == 0x80000;
    fclose(f);
    struct pd_ds_save save;
    if (!ok || pd_ds_open(&save, bytes, 0x80000)) {
      free(bytes);
      continue;
    }
    free(bytes);
    struct ds_save_ref *ref = &dsSaves[dsSaveCount++];
    snprintf(ref->path, sizeof ref->path, "%s", path);
    snprintf(ref->label, sizeof ref->label, "%s", save.l.label);
    snprintf(ref->file, sizeof ref->file, "%s", e->d_name);
    ref->gen5 = save.l.gen5;
    pd_ds_close(&save);
  }
  closedir(d);
}

static int ds_gba_rows(void) {
  int n = 0;
  for (int i = 0; i < gameCount; i++)
    if (games[i].console == C_GBA)
      n++;
  return n;
}

static int ds_gba_at(int row) {
  for (int i = 0; i < gameCount; i++)
    if (games[i].console == C_GBA && row-- == 0)
      return i;
  return -1;
}

static int ds_save_at(int row, bool gen5) {
  for (int i = 0; i < dsSaveCount; i++)
    if (dsSaves[i].gen5 == gen5 && row-- == 0)
      return i;
  return -1;
}

static int ds_save_rows(bool gen5) {
  int n = 0;
  for (int i = 0; i < dsSaveCount; i++)
    n += dsSaves[i].gen5 == gen5;
  return n;
}

static int ds_rows(void) {
  switch (dsStage) {
    case DS_PAL_GAME: return ds_gba_rows();
    case DS_PAL_MONS: return dsMonCount;
    case DS_PAL_SAVE: return ds_save_rows(false);
    case DS_TR_GAME: return ds_save_rows(false);
    case DS_TR_MONS: return dsMonCount;
    case DS_TR_SAVE: return ds_save_rows(true);
    case DS_PAL_CONFIRM: return dsPickCount;
    case DS_TR_CONFIRM: return dsPickCount;
    default: return 0;
  }
}

static bool ds_picked(int at) {
  for (int i = 0; i < dsPickCount; i++)
    if (dsPick[i] == at)
      return true;
  return false;
}

static void ds_toggle(void) {
  if (dsCursor < 0 || dsCursor >= dsMonCount)
    return;
  int at = dsMons[dsCursor].at;
  for (int i = 0; i < dsPickCount; i++) {
    if (dsPick[i] != at)
      continue;
    for (int j = i; j + 1 < dsPickCount; j++)
      dsPick[j] = dsPick[j + 1];
    dsPickCount--;
    return;
  }
  if (dsPickCount >= 6) {
    snprintf(dsNote, sizeof dsNote, "Six at a time: untick one first");
    return;
  }
  dsPick[dsPickCount++] = at;
  dsNote[0] = 0;
}

static void ds_fill_mons(struct pd_save *gba, struct pd_ds_save *ds) {
  dsMonCount = 0;
  if (gba) {
    for (int box = 0; box < PD_SAVE_BOXES; box++) {
      for (int slot = 0; slot < PD_SAVE_BOX_SLOTS; slot++) {
        struct pd_mon mon;
        if (!pd_save_box_mon(gba, box, slot, &mon) || mon.egg || mon.species <= 0)
          continue;
        struct ds_pick *p = &dsMons[dsMonCount++];
        p->at = PD_AT_BOX(box, slot);
        p->species = mon.species;
        p->level = mon.level;
        p->shiny = mon.shiny;
        snprintf(p->name, sizeof p->name, "%s", mon.nickname[0] ? mon.nickname : pd_species_name(NULL, mon.species, p->name, sizeof p->name));
      }
    }
  } else if (ds) {
    for (int box = 0; box < ds->l.boxes; box++) {
      for (int slot = 0; slot < 30; slot++) {
        struct pd_ds_mon mon;
        if (!pd_ds_box_mon(ds, box, slot, &mon) || mon.empty || mon.badEgg || mon.egg || mon.species <= 0)
          continue;
        struct ds_pick *p = &dsMons[dsMonCount++];
        p->at = box * 30 + slot;
        p->species = mon.species;
        p->level = mon.level;
        p->shiny = pd_ds_shiny(&mon);
        snprintf(p->name, sizeof p->name, "%s", mon.nickname[0] ? mon.nickname : pd_ds_save_species_name(mon.species));
      }
    }
  }
}

static void ds_close_saves(void) {
  if (dsGbaOpen) dsGbaOpen = false;
  if (dsSrcOpen) { pd_ds_close(&dsSrc); dsSrcOpen = false; }
  if (dsDstOpen) { pd_ds_close(&dsDst); dsDstOpen = false; }
}

static void ds_start(bool transfer) {
  ds_close_saves();
  ds_scan_saves();
  dsCursor = dsScroll = dsPickCount = 0;
  dsNote[0] = 0;
  dsStage = transfer ? DS_TR_GAME : DS_PAL_GAME;
}

static char dsGbaCode[5]; // the GBA cart's game code: its version (Deoxys' form) and language for Pal Park

static int gba_language(const char *code) { // LANGUAGE_* from the game code's last letter (PalPark.languageOf)
  switch (code[3]) {
  case 'J': return 1;
  case 'F': return 3;
  case 'I': return 4;
  case 'D': return 5;
  case 'S': return 7;
  default: return 2;
  }
}

static bool ds_load_gba(int gi) {
  if (games[gi].hack) { // a ROM hack's Pokémon are its own species and moves: Pal Park knows the five GBA games'
    snprintf(dsNote, sizeof dsNote, "Pal Park only takes Pokémon from FireRed, LeafGreen, Ruby, Sapphire and Emerald");
    return false;
  }
  char code[5] = {0};
  FILE *rf = fopen(games[gi].path, "rb");
  if (rf) {
    if (fseek(rf, 0xAC, SEEK_SET) == 0 && fread(code, 1, 4, rf) != 4)
      code[0] = 0; // a short read leaves no game code, so no save layout
    fclose(rf);
  }
  const struct pd_save_layout *layout = pd_save_layout_for(code);
  if (!layout) {
    snprintf(dsNote, sizeof dsNote, "This GBA game's save layout isn't known");
    return false;
  }
  tool_save_path(games[gi].path, dsGbaPath, sizeof dsGbaPath);
  save_seen(dsGbaPath); // what the write checks it against
  FILE *f = fopen(dsGbaPath, "rb");
  if (!f) {
    snprintf(dsNote, sizeof dsNote, "This game has no save yet");
    return false;
  }
  uint8_t bytes[PD_SAVE_MAX_SIZE];
  size_t n = fread(bytes, 1, sizeof bytes, f);
  bool bad = ferror(f) != 0;
  fclose(f);
  const char *why = bad ? "Couldn't read its save" : n ? pd_save_parse(&dsGba, bytes, n, layout) : "It's empty";
  if (why) {
    snprintf(dsNote, sizeof dsNote, "%s", why);
    return false;
  }
  dsGbaOpen = true;
  memcpy(dsGbaCode, code, sizeof dsGbaCode);
  ds_fill_mons(&dsGba, NULL);
  return true;
}

static bool ds_load_source(int which) {
  save_seen(dsSaves[which].path);
  FILE *f = fopen(dsSaves[which].path, "rb");
  if (!f)
    return false;
  uint8_t *bytes = malloc(0x80000);
  bool ok = bytes && fread(bytes, 1, 0x80000, f) == 0x80000;
  fclose(f);
  if (!ok) { free(bytes); return false; }
  const char *why = pd_ds_open(&dsSrc, bytes, 0x80000);
  free(bytes);
  if (why) {
    snprintf(dsNote, sizeof dsNote, "%s", why);
    return false;
  }
  dsSrcOpen = true;
  snprintf(dsSrcPath, sizeof dsSrcPath, "%s", dsSaves[which].path);
  ds_fill_mons(NULL, &dsSrc);
  return true;
}

static bool ds_load_dest(int which) {
  save_seen(dsSaves[which].path);
  FILE *f = fopen(dsSaves[which].path, "rb");
  if (!f)
    return false;
  uint8_t *bytes = malloc(0x80000);
  bool ok = bytes && fread(bytes, 1, 0x80000, f) == 0x80000;
  fclose(f);
  if (!ok) { free(bytes); return false; }
  const char *why = pd_ds_open(&dsDst, bytes, 0x80000);
  free(bytes);
  if (why) {
    snprintf(dsNote, sizeof dsNote, "%s", why);
    return false;
  }
  dsDstOpen = true;
  snprintf(dsDstPath, sizeof dsDstPath, "%s", dsSaves[which].path);
  return true;
}

/* PAL PARK / POKé TRANSFER's two saves: both written or neither (saves_write_all), each backed up first. */
static bool ds_write_two(const char *path1, const uint8_t *b1, size_t n1, const char *path2, const uint8_t *b2, size_t n2) {
  const char *paths[2] = {path1, path2};
  const uint8_t *bytes[2] = {b1, b2};
  const size_t lens[2] = {n1, n2};
  char why[160];
  if (saves_write_all(2, paths, bytes, lens, why, sizeof why))
    return true;
  snprintf(dsNote, sizeof dsNote, "%s", why);
  return false;
}

static void ds_apply_palpark(void) {
  if (dsPickCount != 6) { snprintf(dsNote, sizeof dsNote, "Pick six Pokémon"); return; }
  if (!dsGbaOpen || !dsDstOpen) return;
  if (!pd_ds_national_dex(&dsDst)) { snprintf(dsNote, sizeof dsNote, "The DS game needs its National Pokédex"); return; }
  if (gba_language(dsGbaCode) != pd_ds_trainer_language(&dsDst)) {
    snprintf(dsNote, sizeof dsNote, "Pal Park only takes a GBA game in the DS game's language");
    return;
  }
  int dest[6], n = 0, start = pd_ds_current_box(&dsDst);
  for (int k = 0; k < dsDst.l.boxes && n < 6; k++) {
    int box = (start + k) % dsDst.l.boxes;
    for (int slot = 0; slot < 30 && n < 6; slot++)
      if (pd_ds_slot_empty(&dsDst, box, slot)) dest[n++] = box * 30 + slot;
  }
  if (n < 6) { snprintf(dsNote, sizeof dsNote, "The DS PC has no room for six more"); return; }
  int version = pd_ds_palpark_version(dsGbaCode);
  uint8_t records[6][136];
  for (int i = 0; i < 6; i++) {
    struct pd_box_mon rec;
    if (!pd_save_record_at(&dsGba, dsPick[i], &rec)) { snprintf(dsNote, sizeof dsNote, "There's no Pokémon there"); return; }
    const char *why = pd_ds_palpark_blocker(&rec);
    if (why) { snprintf(dsNote, sizeof dsNote, "%s", why); return; }
    why = pd_ds_palpark_record_for(&dsDst, &rec, version, records[i]);
    if (why) { snprintf(dsNote, sizeof dsNote, "%s", why); return; }
  }
  // From here the saves in memory change: a refusal ends the visit unwritten (DONE closes them), never half applied.
  for (int i = 0; i < 6; i++) {
    const char *why = pd_ds_put_record(&dsDst, dest[i] / 30, dest[i] % 30, records[i]);
    if (why) { snprintf(dsNote, sizeof dsNote, "%s", why); dsStage = DS_DONE; return; }
    pd_ds_register_caught(&dsDst, records[i]); // the Pokédex marks the game makes for them (PalPark.migrate)
  }
  for (int i = 0; i < 6; i++) pd_save_take_out_at(&dsGba, dsPick[i]);
  uint8_t *gbaOut = NULL, *dsOut = NULL;
  size_t gbaLen = 0, dsLen = 0;
  gbaOut = malloc(PD_SAVE_MAX_SIZE);
  const char *why = gbaOut ? pd_save_build(&dsGba, gbaOut) : "out of memory";
  gbaLen = dsGba.rawLen;
  if (!why) why = pd_ds_build(&dsDst, &dsOut, &dsLen);
  if (!why && ds_write_two(dsGbaPath, gbaOut, gbaLen, dsDstPath, dsOut, dsLen))
    snprintf(dsNote, sizeof dsNote, "Six Pokémon went to Pal Park");
  else if (why)
    snprintf(dsNote, sizeof dsNote, "%s", why);
  free(gbaOut);
  free(dsOut);
  dsStage = DS_DONE;
}

static void ds_apply_transfer(void) {
  if (dsPickCount != 6) { snprintf(dsNote, sizeof dsNote, "Pick six Pokémon"); return; }
  if (!dsSrcOpen || !dsDstOpen) return;
  if (!pd_ds_national_dex(&dsDst)) { snprintf(dsNote, sizeof dsNote, "The Black / White save needs its National Pokédex"); return; }
  int dest[6], n = 0, start = pd_ds_current_box(&dsDst);
  for (int k = 0; k < dsDst.l.boxes && n < 6; k++) {
    int box = (start + k) % dsDst.l.boxes;
    for (int slot = 0; slot < 30 && n < 6; slot++)
      if (pd_ds_slot_empty(&dsDst, box, slot)) dest[n++] = box * 30 + slot;
  }
  if (n < 6) { snprintf(dsNote, sizeof dsNote, "The Gen 5 PC has no room for six more"); return; }
  struct pd_ds_mon mons[6];
  for (int i = 0; i < 6; i++) {
    if (!pd_ds_box_mon(&dsSrc, dsPick[i] / 30, dsPick[i] % 30, &mons[i]) || mons[i].empty) {
      snprintf(dsNote, sizeof dsNote, "There's no Pokémon there");
      return;
    }
    const char *why = pd_ds_transfer_blocker(&mons[i], dsSrc.l.kind == PD_DS_HGSS);
    if (why) { snprintf(dsNote, sizeof dsNote, "%s", why); return; }
  }
  uint8_t records[6][136];
  for (int i = 0; i < 6; i++) {
    const char *why = pd_ds_transfer_record(mons[i].raw, records[i]);
    if (why) { snprintf(dsNote, sizeof dsNote, "%s", why); return; }
  }
  // From here the saves in memory change: a refusal ends the visit unwritten (DONE closes them), never half applied, and
  // never with the items handed back twice on a second try.
  for (int i = 0; i < 6; i++)
    if (mons[i].heldItem && !pd_ds_return_item(&dsSrc, mons[i].heldItem)) {
      snprintf(dsNote, sizeof dsNote, "The Gen 4 bag has no room for their items");
      dsStage = DS_DONE;
      return;
    }
  for (int i = 0; i < 6; i++) {
    const char *why = pd_ds_put_record(&dsDst, dest[i] / 30, dest[i] % 30, records[i]);
    if (why) { snprintf(dsNote, sizeof dsNote, "%s", why); dsStage = DS_DONE; return; }
    pd_ds_register_caught(&dsDst, records[i]); // the Pokédex marks the Lab's arrivals make (PokeTransfer)
  }
  for (int i = 0; i < 6; i++) pd_ds_take_out(&dsSrc, dsPick[i] / 30, dsPick[i] % 30);
  uint8_t *srcOut = NULL, *dstOut = NULL;
  size_t srcLen = 0, dstLen = 0;
  const char *why = pd_ds_build(&dsSrc, &srcOut, &srcLen);
  if (!why) why = pd_ds_build(&dsDst, &dstOut, &dstLen);
  if (!why && ds_write_two(dsSrcPath, srcOut, srcLen, dsDstPath, dstOut, dstLen))
    snprintf(dsNote, sizeof dsNote, "Six Pokémon went to Unova");
  else if (why)
    snprintf(dsNote, sizeof dsNote, "%s", why);
  free(srcOut);
  free(dstOut);
  dsStage = DS_DONE;
}

static void ds_activate(void) {
  int n = ds_rows();
  if (!n) {
    snprintf(dsNote, sizeof dsNote, "No saves here yet: play the game and save first");
    return;
  }
  if (dsCursor < 0 || dsCursor >= n)
    dsCursor = 0;
  switch (dsStage) {
    case DS_PAL_GAME: {
      int gi = ds_gba_at(dsCursor);
      if (gi >= 0 && ds_load_gba(gi)) { dsStage = DS_PAL_MONS; dsCursor = dsScroll = dsPickCount = 0; }
      break;
    }
    case DS_PAL_MONS:
      ds_toggle();
      break;
    case DS_PAL_SAVE: {
      int si = ds_save_at(dsCursor, false);
      if (si >= 0 && ds_load_dest(si)) { dsStage = DS_PAL_CONFIRM; dsCursor = dsScroll = 0; }
      break;
    }
    case DS_PAL_CONFIRM:
      ds_apply_palpark();
      break;
    case DS_TR_GAME: {
      int si = ds_save_at(dsCursor, false);
      if (si >= 0 && ds_load_source(si)) { dsStage = DS_TR_MONS; dsCursor = dsScroll = dsPickCount = 0; }
      break;
    }
    case DS_TR_MONS:
      ds_toggle();
      break;
    case DS_TR_SAVE: {
      int si = ds_save_at(dsCursor, true);
      if (si >= 0 && ds_load_dest(si)) { dsStage = DS_TR_CONFIRM; dsCursor = dsScroll = 0; }
      break;
    }
    case DS_TR_CONFIRM:
      ds_apply_transfer();
      break;
    default:
      break;
  }
}

static void ds_keys(unsigned down) {
  if (down & (LIB_B | LIB_MENU)) {
    if (dsStage == DS_PAL_CONFIRM) dsStage = DS_PAL_MONS;
    else if (dsStage == DS_TR_CONFIRM) dsStage = DS_TR_MONS;
    else if (dsStage == DS_PAL_MONS) dsStage = DS_PAL_GAME;
    else if (dsStage == DS_TR_MONS) dsStage = DS_TR_GAME;
    else if (dsStage == DS_PAL_SAVE) dsStage = DS_PAL_MONS;
    else if (dsStage == DS_TR_SAVE) dsStage = DS_TR_MONS;
    else { ds_close_saves(); dsStage = DS_OFF; }
    dsCursor = dsScroll = 0;
    dsNote[0] = 0;
    return;
  }
  if (down & LIB_START) {
    if (dsStage == DS_PAL_MONS) { dsStage = DS_PAL_SAVE; dsCursor = dsScroll = 0; }
    else if (dsStage == DS_TR_MONS) { dsStage = DS_TR_SAVE; dsCursor = dsScroll = 0; }
    else if (dsStage == DS_PAL_CONFIRM) ds_apply_palpark();
    else if (dsStage == DS_TR_CONFIRM) ds_apply_transfer();
    else { ds_close_saves(); dsStage = DS_OFF; }
    return;
  }
  if (dsStage == DS_DONE) {
    if (down & LIB_A) { ds_close_saves(); dsStage = DS_OFF; }
    return;
  }
  int n = ds_rows();
  if (n <= 0)
    return;
  if (down & LIB_UP)
    dsCursor = dsCursor ? dsCursor - 1 : n - 1;
  if (down & LIB_DOWN)
    dsCursor = (dsCursor + 1) % n;
  if (down & LIB_A)
    ds_activate();
}

static const char *ds_title(void) {
  switch (dsStage) {
    case DS_PAL_GAME: return "PAL PARK: THE GBA GAME";
    case DS_PAL_MONS: return "PAL PARK: PICK SIX";
    case DS_PAL_SAVE: return "PAL PARK: THE DS GAME";
    case DS_PAL_CONFIRM: return "PAL PARK: READY";
    case DS_TR_GAME: return "POKé TRANSFER: THE GEN 4 GAME";
    case DS_TR_MONS: return "POKé TRANSFER: PICK SIX";
    case DS_TR_SAVE: return "POKé TRANSFER: THE GEN 5 GAME";
    case DS_TR_CONFIRM: return "POKé TRANSFER: READY";
    default: return "DONE";
  }
}

static void ds_draw(struct pd_canvas *c) {
  pd_fill(c, 0, 0, c->w, c->h, 0x0E0E12);
  int x = M, y = M, w = c->w - 2 * M, h = c->h - 2 * M;
  int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
  int ix = x + f + 10, iy = y + f + 8, iw = w - 2 * f - 20;
  pd_text_fit(c, ix, iy, iw, ds_title(), PD_VALUE, PD_VALUE_SHADOW);
  iy += 22;
  if (dsStage == DS_PAL_MONS || dsStage == DS_TR_MONS) {
    char line[64];
    snprintf(line, sizeof line, "%d of 6 picked   START goes on", dsPickCount);
    pd_text_fit(c, ix, iy, iw, line, PD_MUTED, PD_MUTED_SHADOW);
    iy += 18;
  }
  int rows = (y + h - f - 34 - iy) / 20;
  if (rows < 1) rows = 1;
  int n = ds_rows();
  if (dsCursor < dsScroll) dsScroll = dsCursor;
  if (dsCursor >= dsScroll + rows) dsScroll = dsCursor - rows + 1;
  for (int r = 0; r < rows && dsScroll + r < n; r++) {
    int i = dsScroll + r, ry = iy + r * 20;
    bool cur = i == dsCursor;
    if (cur) pd_fill(c, ix - 4, ry, iw + 8, 20, PD_ROW_SELECTED);
    char line[128];
    if (dsStage == DS_PAL_GAME) {
      int gi = ds_gba_at(i);
      pd_text_fit(c, ix + 4, ry + 2, iw - 8, gi >= 0 ? games[gi].title : "", cur ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
    } else if (dsStage == DS_PAL_SAVE || dsStage == DS_TR_GAME) {
      int si = ds_save_at(i, false);
      if (si >= 0) {
        snprintf(line, sizeof line, "%s", dsSaves[si].label);
        pd_text_fit(c, ix + 4, ry + 2, iw * 3 / 5, line, cur ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, ix + iw * 3 / 5, ry + 2, iw * 2 / 5 - 4, dsSaves[si].file, PD_MUTED, PD_MUTED_SHADOW);
      }
    } else if (dsStage == DS_TR_SAVE) {
      int si = ds_save_at(i, true);
      if (si >= 0) {
        snprintf(line, sizeof line, "%s", dsSaves[si].label);
        pd_text_fit(c, ix + 4, ry + 2, iw * 3 / 5, line, cur ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, ix + iw * 3 / 5, ry + 2, iw * 2 / 5 - 4, dsSaves[si].file, PD_MUTED, PD_MUTED_SHADOW);
      }
    } else if (dsStage == DS_PAL_MONS || dsStage == DS_TR_MONS) {
      bool on = ds_picked(dsMons[i].at);
      snprintf(line, sizeof line, "%c %s", on ? 'x' : ' ', dsMons[i].name);
      pd_text_fit(c, ix + 4, ry + 2, iw * 2 / 3, line, cur ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
      snprintf(line, sizeof line, "Lv%d  BOX %d", dsMons[i].level, dsMons[i].at / 30 + 1);
      pd_text(c, ix + iw * 2 / 3, ry + 2, line, PD_MUTED, PD_MUTED_SHADOW);
    } else if (dsStage == DS_PAL_CONFIRM || dsStage == DS_TR_CONFIRM) {
      int at = dsPick[i];
      if (!dsGbaOpen) {
        struct pd_ds_mon m;
        if (pd_ds_box_mon(&dsSrc, at / 30, at % 30, &m))
          snprintf(line, sizeof line, "%s  Lv%d", m.nickname[0] ? m.nickname : pd_ds_save_species_name(m.species), m.level);
        else
          snprintf(line, sizeof line, "?");
      } else {
        struct pd_mon m;
        pd_save_mon_at(&dsGba, at, &m);
        snprintf(line, sizeof line, "%s  Lv%d", m.nickname, m.level);
      }
      pd_text_fit(c, ix + 4, ry + 2, iw - 8, line, cur ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
    }
    hit_add(ix - 4, ry, iw + 8, 20, LIB_HIT_DS_ROW, i);
  }
  const char *foot;
  if (dsStage == DS_DONE) foot = "A or B closes";
  else if (dsStage == DS_PAL_CONFIRM || dsStage == DS_TR_CONFIRM) foot = "A moves them   B back";
  else if (dsStage == DS_PAL_MONS || dsStage == DS_TR_MONS) foot = "A picks   START moves   B back";
  else foot = "A choose   B back";
  if (dsNote[0])
    pd_text_fit(c, ix, y + h - f - 38, iw, dsNote, PD_VALUE, PD_VALUE_SHADOW);
  pd_text_fit(c, ix, y + h - f - 22, iw, foot, PD_MUTED, PD_MUTED_SHADOW);
}

static void ds_pointer(int x, int y, bool click, int wheel) {
  (void)x;
  int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (click && h && h->action == LIB_HIT_DS_ROW) {
    dsCursor = h->arg;
    ds_activate();
  } else if (wheel) {
    int n = ds_rows();
    dsCursor += wheel > 0 ? -wheel : -wheel;
    if (dsCursor < 0) dsCursor = 0;
    if (dsCursor >= n) dsCursor = n ? n - 1 : 0;
  }
}

static bool tool_read_card(void *ctx, const char *file, struct pd_game_card *out) {
  (void)ctx;
  (void)file;
  (void)out;
  return false;
}

static void tool_settings_changed(void *ctx) { (void)ctx; state_save(); }
static void tool_cache_changed(void *ctx) { (void)ctx; }

// The editor's text keyboard is the console's own on a 3DS; this host has none while the save tools draw, so a name keeps
// the one the game gave it (the rest of the editor, values and moves, still works).
static bool tool_edit_text(void *ctx, const char *hint, const char *initial, int max, char *out, size_t outLen) {
  (void)ctx;
  (void)hint;
  (void)initial;
  (void)max;
  (void)out;
  (void)outLen;
  return false;
}

static const struct pd_library_host toolHost = {
    .read_rom = tool_read_rom,
    .read_save = tool_read_save,
    .write_saves = tool_write_saves,
    .load_rom = tool_load_rom,
    .read_card = tool_read_card,
    .settings_changed = tool_settings_changed,
    .cache_changed = tool_cache_changed,
    .version = "PokeDaisy",
    .edit_text = tool_edit_text,
};

static void tool_fill_game(struct pd_library_game *out, const struct game *g) {
  memset(out, 0, sizeof *out);
  out->file = g->path;
  snprintf(out->title, sizeof out->title, "%s", g->title);
  out->console = g->console == C_GBA ? PD_CONSOLE_GBA : g->console == C_GBC ? PD_CONSOLE_GBC : PD_CONSOLE_GB;
  out->size = g->size;
  out->hack = g->hack;
  out->named = true;
  if (g->console == C_GBA) {
    // The editor needs the game code (BPRE, BPEE, ...). It isn't read while the library only lists games.
    FILE *f = fopen(g->path, "rb");
    if (f) {
      uint8_t h[0xC0];
      if (fseek(f, 0, SEEK_SET) == 0 && fread(h, 1, sizeof h, f) == sizeof h)
        memcpy(out->code, h + 0xAC, 4);
      fclose(f);
    }
    out->code[4] = 0;
    for (int i = 0; i < 4; i++)
      if (out->code[i] < 0x20 || out->code[i] > 0x7E)
        out->code[0] = 0;
  }
}

static void tools_open(int page) {
  if (gameCount <= 0) {
    say("No games to edit yet");
    return;
  }
  lib_saves_reset();
  memset(&toolLib, 0, sizeof toolLib);
  toolLib.settings = &settings;
  toolLib.host = &toolHost;
  toolLib.columns = 4;
  toolLib.view = PD_VIEW_ALL;
  toolLib.batteryPct = -1;
  toolLib.count = gameCount < PD_LIBRARY_MAX ? gameCount : PD_LIBRARY_MAX;
  for (int i = 0; i < toolLib.count; i++) {
    tool_fill_game(&toolLib.games[i], &games[i]);
    toolLib.list.items[i] = i;
  }
  toolLib.list.count = toolLib.count;
  toolOpen = true;
  toolPage = page;
  lib_saves_open(&toolLib, page);
}

static void tools_close(void) {
  toolOpen = false;
  lib_saves_reset();
}

static void patch_join(char *out, size_t size, const char *dir, const char *name) {
  size_t n = strlen(dir);
  snprintf(out, size, "%s%s%s", dir, n && (dir[n - 1] == '/' || dir[n - 1] == '\\') ? "" : "/", name);
}

static void patch_parent(char *path) {
  char *slash = strrchr(path, '/'), *back = strrchr(path, '\\');
  if (!slash || (back && back > slash))
    slash = back;
  if (!slash)
    return;
  if (slash == path)
    slash[1] = 0;
  else if (slash - path == 2 && path[1] == ':')
    slash[1] = 0; // C:/ stays C:/
  else
    *slash = 0;
}

static int patch_name_cmp(const void *a, const void *b) {
  return strcasecmp(*(char *const *)a, *(char *const *)b);
}

static bool patch_extension(const char *name, int stage) {
  const char *dot = strrchr(name, '.');
  if (!dot || dot == name)
    return false;
  if (stage == PS_PATCH)
    return !strcasecmp(dot, ".bps");
  return !strcasecmp(dot, ".gba") || !strcasecmp(dot, ".gb") || !strcasecmp(dot, ".gbc") || !strcasecmp(dot, ".nds");
}

static void patch_list(void) {
  patchCount = 0;
  patchCursor = 0;
  patchScroll = 0;
  if (patchStage == PS_DIR) {
    snprintf(patchNames[patchCount], PATH_MAX, "PATCH INTO THIS FOLDER");
    patchKind[patchCount++] = 0;
  }
  snprintf(patchNames[patchCount], PATH_MAX, "..");
  patchKind[patchCount++] = 3;
  char *dirs[150], *files[150];
  int nd = 0, nf = 0;
  DIR *d = opendir(patchCwd);
  if (d) {
    struct dirent *e;
    while ((e = readdir(d))) {
      if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, ".."))
        continue;
      char path[PATH_MAX];
      struct stat st;
      patch_join(path, sizeof path, patchCwd, e->d_name);
      if (stat(path, &st))
        continue;
      if (S_ISDIR(st.st_mode) && nd < 150)
        dirs[nd++] = strdup(e->d_name);
      else if (S_ISREG(st.st_mode) && patchStage != PS_DIR && patch_extension(e->d_name, patchStage) && nf < 150)
        files[nf++] = strdup(e->d_name);
    }
    closedir(d);
  } else
    snprintf(patchNote, sizeof patchNote, "Can't open this folder");
  qsort(dirs, nd, sizeof *dirs, patch_name_cmp);
  qsort(files, nf, sizeof *files, patch_name_cmp);
  for (int i = 0; i < nd && patchCount < 200; i++) {
    snprintf(patchNames[patchCount], PATH_MAX, "%s", dirs[i]);
    patchKind[patchCount++] = 1;
  }
  for (int i = 0; i < nf && patchCount < 200; i++) {
    snprintf(patchNames[patchCount], PATH_MAX, "%s", files[i]);
    patchKind[patchCount++] = 2;
  }
  for (int i = 0; i < nd; i++) free(dirs[i]);
  for (int i = 0; i < nf; i++) free(files[i]);
}

static void patch_start(void) {
  patchStage = PS_PATCH;
  patchBps[0] = patchRom[0] = patchOut[0] = 0;
  patchNote[0] = 0;
  patchCwd[0] = 0;
  if (shownCount > 0 && selected >= 0 && selected < shownCount) {
    snprintf(patchCwd, sizeof patchCwd, "%s", games[shown[selected]].path);
    patch_parent(patchCwd);
  }
  if (!patchCwd[0])
    snprintf(patchCwd, sizeof patchCwd, ".");
  patch_list();
}

static void patch_enter(void) {
  if (patchStage == PS_DONE) {
    patchStage = PS_NONE;
    return;
  }
  if (patchCursor < 0 || patchCursor >= patchCount)
    return;
  unsigned char kind = patchKind[patchCursor];
  if (kind == 0) {
    char err[192];
    patchNote[0] = 0;
    if (pd_bps_apply_to(patchRom, patchBps, patchCwd, patchOut, sizeof patchOut, err, sizeof err)) {
      patchStage = PS_DONE;
      snprintf(patchNote, sizeof patchNote, "Patched: %s", patchOut);
    } else {
      patchStage = PS_DONE;
      snprintf(patchNote, sizeof patchNote, "%s", err[0] ? err : "The patch didn't apply");
    }
    return;
  }
  if (kind == 3) {
    patch_parent(patchCwd);
    patch_list();
    return;
  }
  char path[PATH_MAX];
  patch_join(path, sizeof path, patchCwd, patchNames[patchCursor]);
  if (kind == 1) {
    snprintf(patchCwd, sizeof patchCwd, "%s", path);
    patch_list();
    return;
  }
  if (patchStage == PS_PATCH) {
    snprintf(patchBps, sizeof patchBps, "%s", path);
    patchStage = PS_ROM;
    patch_list();
  } else if (patchStage == PS_ROM) {
    snprintf(patchRom, sizeof patchRom, "%s", path);
    patchStage = PS_DIR;
    patch_list();
  }
}

static void patch_keys(unsigned down) {
  if (patchStage == PS_DONE) {
    if (down & (LIB_A | LIB_B | LIB_START | LIB_MENU))
      patchStage = PS_NONE;
    return;
  }
  if (down & (LIB_START | LIB_MENU)) {
    patchStage = PS_NONE;
    return;
  }
  if (down & LIB_UP) {
    if (patchCursor > 0)
      patchCursor--;
    else
      patchCursor = patchCount > 0 ? patchCount - 1 : 0;
  }
  if (down & LIB_DOWN) {
    if (patchCount > 0)
      patchCursor = (patchCursor + 1) % patchCount;
  }
  if (down & LIB_A)
    patch_enter();
  else if (down & LIB_B) {
    patch_parent(patchCwd);
    patch_list();
  }
}

/* The list sits in the page's content box: 26-pixel rows, the cursor kept in view. */
#define PATCH_ROW 26
static void patch_draw(struct pd_canvas *c) {
  pd_fill(c, 0, 0, c->w, c->h, 0x0E0E12);
  int x = M, y = M, w = c->w - 2 * M, h = c->h - 2 * M;
  int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
  int ix = x + f + 10, iy = y + f + 8, iw = w - 2 * f - 20;
  const char *title = patchStage == PS_PATCH ? "PATCH A ROM: PICK THE .BPS"
                      : patchStage == PS_ROM ? "PATCH A ROM: PICK THE ROM"
                      : patchStage == PS_DIR ? "PATCH A ROM: PICK THE OUTPUT FOLDER"
                                             : "PATCH A ROM";
  pd_text_fit(c, ix, iy, iw, title, PD_VALUE, PD_VALUE_SHADOW);
  iy += 26;
  if (patchStage != PS_DONE) {
    pd_text_fit(c, ix, iy, iw, patchCwd, PD_MUTED, PD_MUTED_SHADOW);
    iy += 20;
  }
  if (patchStage == PS_DONE) {
    pd_text_fit(c, ix, iy + 8, iw, patchNote, PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, ix, iy + 34, iw, "A / B closes. Reopen GAMES to see a new ROM.", PD_MUTED, PD_MUTED_SHADOW);
    return;
  }
  int rows = (y + h - f - 40 - iy) / PATCH_ROW;
  if (rows < 1) rows = 1;
  if (patchCursor < patchScroll) patchScroll = patchCursor;
  if (patchCursor >= patchScroll + rows) patchScroll = patchCursor - rows + 1;
  if (patchScroll < 0) patchScroll = 0;
  for (int r = 0; r < rows; r++) {
    int i = patchScroll + r;
    if (i >= patchCount) break;
    int ry = iy + r * PATCH_ROW;
    bool cur = i == patchCursor;
    if (cur) pd_fill(c, ix - 4, ry, iw + 8, PATCH_ROW - 2, PD_ROW_SELECTED);
    if (patchKind[i] == 1) {
      pd_triangle(c, ix + 2, ry + 8, 8, PD_RIGHT, cur ? PD_VALUE : PD_LABEL);
      pd_text_fit(c, ix + 18, pd_text_y(ry, PATCH_ROW), iw - 22, patchNames[i], PD_MUTED, PD_MUTED_SHADOW);
    } else {
      uint32_t col = patchKind[i] == 0 ? PD_VALUE : PD_LABEL;
      pd_text_fit(c, ix + 4, pd_text_y(ry, PATCH_ROW), iw - 8, patchNames[i], col, PD_LABEL_SHADOW);
    }
    hit_add(ix - 4, ry, iw + 8, PATCH_ROW - 2, LIB_HIT_PATCH, i);
  }
  pd_text_fit(c, ix, y + h - f - 24, iw, "A choose   B up   START cancel", PD_MUTED, PD_MUTED_SHADOW);
  if (patchNote[0])
    pd_text_fit(c, ix, y + h - f - 44, iw, patchNote, PD_VALUE, PD_VALUE_SHADOW);
}

static void patch_pointer(int x, int y, bool click, int wheel) {
  (void)x;
  if (patchStage == PS_DONE) {
    if (click) patchStage = PS_NONE;
    return;
  }
  int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (click && h && h->action == LIB_HIT_PATCH) {
    patchCursor = h->arg;
    patch_enter();
  } else if (wheel) {
    patchCursor += wheel > 0 ? -wheel : -wheel;
    if (patchCursor < 0) patchCursor = 0;
    if (patchCursor >= patchCount) patchCursor = patchCount ? patchCount - 1 : 0;
  }
}

// The two 3DS screens as one picture: stacked at 2x when the canvas has room, side by side at 1x otherwise.
static void tools_place(const struct pd_canvas *c, int *s, int *bx, int *by, int *tx, int *ty) {
  int sc = c->w >= 1280 && c->h >= 960 ? 2 : 1;
  int bw = 320 * sc, bh = 240 * sc, tw = 400 * sc, th = 240 * sc;
  if (sc == 2) {
    int x = (c->w - (bw > tw ? bw : tw)) / 2;
    int y = (c->h - (bh + th)) / 2;
    *bx = x;
    *by = y < 0 ? 0 : y;
    *tx = x;
    *ty = *by + bh;
  } else {
    int x = (c->w - (bw + tw + 8)) / 2, y = (c->h - bh) / 2;
    *bx = x < 0 ? 0 : x;
    *by = y < 0 ? 0 : y;
    *tx = *bx + bw + 8;
    *ty = *by;
  }
  *s = sc;
}

static void blit(struct pd_canvas *c, const struct pd_canvas *src, int x, int y, int s) {
  for (int sy = 0; sy < src->h; sy++)
    for (int sx = 0; sx < src->w; sx++) {
      int dx = x + sx * s, dy = y + sy * s;
      if (dx < 0 || dy < 0 || dx + s > c->w || dy + s > c->h)
        continue;
      uint32_t p = src->px[sy * src->w + sx];
      for (int yy = 0; yy < s; yy++)
        for (int xx = 0; xx < s; xx++)
          c->px[(dy + yy) * c->w + dx + xx] = p;
    }
}

static void tools_draw(struct pd_canvas *c) {
  static uint32_t bottomPx[LIB_W * LIB_H], topPx[400 * 240];
  struct pd_canvas bottom, top;
  pd_fill(c, 0, 0, c->w, c->h, 0x181818);
  toolViewW = c->w;
  toolViewH = c->h;
  pd_canvas_init(&bottom, LIB_W, LIB_H, bottomPx);
  pd_canvas_init(&top, 400, 240, topPx);
  pd_library_draw(&toolLib, &bottom);
  pd_library_draw_top(&toolLib, &top);
  int s, bx, by, tx, ty;
  tools_place(c, &s, &bx, &by, &tx, &ty);
  blit(c, &bottom, bx, by, s);
  blit(c, &top, tx, ty, s);
}

bool library_tools_open(void) { return toolOpen; }
#ifdef PD_RETROACHIEVEMENTS
static bool raPrompt, raPromptInput;
static struct pd_menu raPageMenu, raPromptMenu;
static const char *raRows[PD_RA_MAX_ROWS], *raPromptRows[4];
#endif
static char notice[96];
static unsigned noticeUntil;
static void say_for(const char *text, unsigned ms);
static SDL_Thread *worker;
static SDL_atomic_t stopWorker, pauseWorker;
// Where the games were drawn last frame (for library_covers) and the content's place.
static int contentY, contentH, contentX, contentW;

static struct lib_hit libHits[512];
static int libHitCount;
static void hit_add(int x, int y, int w, int h, int action, int arg) {
  if (w > 0 && h > 0 && libHitCount < (int)(sizeof libHits / sizeof *libHits))
    libHits[libHitCount++] = (struct lib_hit){x, y, w, h, action, arg};
}
/* A target cut to the clip its draw used, so a click on the hidden part of a scrolled row doesn't hit it. */
static void hit_add_clipped(int x, int y, int w, int h, int clipX, int clipY, int clipW, int clipH, int action, int arg) {
  int x0 = x > clipX ? x : clipX, y0 = y > clipY ? y : clipY;
  int x1 = x + w < clipX + clipW ? x + w : clipX + clipW;
  int y1 = y + h < clipY + clipH ? y + h : clipY + clipH;
  if (x1 > x0 && y1 > y0)
    hit_add(x0, y0, x1 - x0, y1 - y0, action, arg);
}

/* ---- names ---- */

static const char *const RETAIL[] = {
    "Red", "Blue", "Green", "Yellow", "Gold", "Silver", "Crystal", "Ruby", "Sapphire", "Emerald", "FireRed", "LeafGreen",
    "Diamond", "Pearl", "Platinum", "HeartGold", "SoulSilver", "Black", "White", "Rote", "Blaue", "Grune", "Gelbe",
    "Goldene", "Silberne", "Kristall", "Rubin", "Saphir", "Smaragd", "Feuerrote", "Blattgrune", "Diamant", "Perl",
    "Platin", "Schwarze", "Weisse", "Weiße", "Kin", "Gin", "Aka", "Midori", "Ao", "Pikachu"};

/* A retail cart's name: "<Pokemon> - <word>" with nothing after but Version / Edition (and its other half) or a 2. */
static bool retail_name(const char *title) {
  const char *rest = title;
  if (!strncasecmp(rest, "Pokemon - ", 10))
    rest += 10;
  else if (!strncasecmp(rest, "Pokémon ", 9))
    rest += 9;
  else if (!strncasecmp(rest, "Pokemon ", 8))
    rest += 8;
  else if (!strncasecmp(rest, "Pocket Monsters ", 16))
    rest += 16;
  else if (!strncasecmp(rest, "Pocket Monsters - ", 18))
    rest += 18;
  else
    return false;
  for (size_t i = 0; i < sizeof RETAIL / sizeof *RETAIL; i++) {
    size_t n = strlen(RETAIL[i]);
    if (strncasecmp(rest, RETAIL[i], n))
      continue;
    const char *after = rest + n;
    if (!*after || !strcasecmp(after, " Version") || !strncasecmp(after, " Edition", 8) ||
        !strncasecmp(after, "-Edition", 8) || !strcmp(after, " 2") || !strcmp(after, " 2 Version"))
      return true;
  }
  return false;
}

/* The app's way of naming a file it doesn't know: "Pokemon - Crystal Version" is "Pokémon Crystal". */
static void pretty(const char *tidy, char *out, size_t len) {
  const char *rest = tidy;
  if (!strncmp(rest, "Pokemon - ", 10))
    rest += 10;
  else if (!strncmp(rest, "Pokemon ", 8))
    rest += 8;
  else
    rest = NULL;
  if (rest)
    snprintf(out, len, "Pokémon %s", rest);
  else
    snprintf(out, len, "%s", tidy);
  size_t n = strlen(out);
  if (n > 8 && !strcmp(out + n - 8, " Version"))
    out[n - 8] = 0;
}

static void name_game(struct game *g) {
  bool hack = false, supported = false;
  char tidy[96];
  pd_library_title(g->rom, tidy, sizeof tidy, &hack, &supported);
  if (supported) {
    snprintf(g->title, sizeof g->title, "%s", tidy);
    g->hack = hack;
    g->named = true;
    return;
  }
  pretty(tidy, g->title, sizeof g->title);
  g->hack = !retail_name(tidy);
}

static void name_by_sha1(struct game *g) {
  const struct pd_game_entry *e = pd_game_entry_for(g->sha1);
  if (!e)
    return;
  snprintf(g->title, sizeof g->title, "%s", e->title);
  g->hack = strncmp(e->file, "Pokemon - ", 10) && strncmp(e->file, "Pocket Monsters - ", 18);
  g->named = true;
}

/* ---- the saved state: DATA/library.txt and the titles' cache ---- */

static void state_save(void) {
  FILE *f = fopen(stateFile, "w");
  if (!f)
    return;
  fprintf(f, "view=%d\nsort=%d\ngrid=%d\nfaces=%d\nseasonal=%s\n", view, sortBy, grid, faceColors, seasonalShown);
  for (int i = 0; i < gameCount; i++) {
    if (games[i].favSet)
      fprintf(f, "fav\t%d\t%s\n", games[i].fav, games[i].rom);
    if (games[i].played)
      fprintf(f, "played\t%llu\t%s\n", games[i].played, games[i].rom);
    if (games[i].added)
      fprintf(f, "added\t%lld\t%d\t%s\n", games[i].added, games[i].addedInitial, games[i].rom);
    if (games[i].hidden)
      fprintf(f, "hidden\t%s\n", games[i].rom);
  }
  fclose(f);
}

static struct game *by_rom(const char *rom) {
  for (int i = 0; i < gameCount; i++)
    if (!strcmp(games[i].rom, rom) || !strcmp(games[i].file, rom))
      return &games[i];
  return NULL;
}

static void state_load(void) {
  FILE *f = fopen(stateFile, "r");
  char line[PATH_MAX + 64];
  while (f && fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    int v;
    unsigned long long t;
    char file[256];
    if (sscanf(line, "view=%d", &v) == 1 && v >= 0 && v < V_COUNT)
      view = v;
    else if (sscanf(line, "sort=%d", &v) == 1 && v >= 0 && v < S_COUNT)
      sortBy = v;
    else if (sscanf(line, "grid=%d", &v) == 1)
      grid = v != 0;
    else if (sscanf(line, "faces=%d", &v) == 1)
      faceColors = v == 1;
    else if (!strncmp(line, "seasonal=", 9))
      snprintf(seasonalShown, sizeof seasonalShown, "%s", line + 9);
    else if (sscanf(line, "fav\t%d\t%255[^\n]", &v, file) == 2 && by_rom(file)) {
      by_rom(file)->fav = v != 0;
      by_rom(file)->favSet = true;
    } else if (sscanf(line, "played\t%llu\t%255[^\n]", &t, file) == 2 && by_rom(file))
      by_rom(file)->played = t;
    else if (sscanf(line, "hidden\t%255[^\n]", file) == 1 && by_rom(file))
      by_rom(file)->hidden = true;
    else {
      long long when;
      if (sscanf(line, "added\t%lld\t%d\t%255[^\n]", &when, &v, file) == 3) {
        addedStore = true;
        if (by_rom(file)) {
          by_rom(file)->added = when;
          by_rom(file)->addedInitial = v != 0;
        }
      }
    }
  }
  if (f)
    fclose(f);
}

// Once a season: the first time its window opens, offer its limited theme. The key is kept in library.txt so the notice is
// not repeated until the next window (Android's seasonal announcement, desktop's own copy).
static void seasonal_check(void) {
  if (getenv("POCKET_NO_SEASONAL")) // the host test: its scripted keys are the game list's
    return;
  const time_t now = time(NULL);
  for (int i = 0; i < pd_theme_count; i++) {
    const struct pd_theme *t = &pd_themes[i];
    if (!t->seasonal || !pd_theme_available(t, now) || settings.theme == t->id)
      continue;
    const int key = pd_theme_season_key(t, now);
    char shown[24];
    snprintf(shown, sizeof shown, "%d", key);
    if (key && strcmp(seasonalShown, shown)) {
      seasonalAsk = true;
      seasonalTheme = t->id;
      menuCursor = 0;
      return;
    }
  }
}

static void titles_save(void) {
  FILE *f = fopen(titlesFile, "w");
  for (int i = 0; f && i < gameCount; i++)
    if (games[i].sha1Known)
      fprintf(f, "%ld\t%ld\t%s\t%s\n", games[i].size, games[i].mtime, games[i].sha1, games[i].rom);
  if (f)
    fclose(f);
}

static void titles_load(void) {
  FILE *f = fopen(titlesFile, "r");
  char line[PATH_MAX + 128], sha1[41], file[256];
  long size, mtime;
  while (f && fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    struct game *g;
    if (sscanf(line, "%ld\t%ld\t%40[0-9a-f]\t%255[^\n]", &size, &mtime, sha1, file) == 4 && (g = by_rom(file)) &&
        g->size == size && g->mtime == mtime) {
      snprintf(g->sha1, sizeof g->sha1, "%s", sha1);
      snprintf(g->workerSha1, sizeof g->workerSha1, "%s", sha1); // before the worker starts
      g->sha1Known = true;
      SDL_AtomicSet(&g->hashed, 1);
      name_by_sha1(g);
    }
  }
  if (f)
    fclose(f);
}

/* ---- the firmware's gamelist.xml: covers, favorites, last played ---- */

static void xml_text(const char *from, const char *to, char *out, size_t len) {
  size_t o = 0;
  while (from < to && o + 1 < len) {
    static const struct { const char *ent, *ch; } ENT[] = {{"&amp;", "&"}, {"&apos;", "'"}, {"&quot;", "\""}, {"&lt;", "<"}, {"&gt;", ">"}};
    bool hit = false;
    for (size_t i = 0; i < sizeof ENT / sizeof *ENT; i++) {
      size_t n = strlen(ENT[i].ent);
      if (from + n <= to && !strncmp(from, ENT[i].ent, n)) {
        out[o++] = ENT[i].ch[0];
        from += n;
        hit = true;
        break;
      }
    }
    if (!hit)
      out[o++] = *from++;
  }
  out[o] = 0;
}

static bool xml_tag(const char *block, const char *end, const char *tag, char *out, size_t len) {
  char open[32], close[32];
  snprintf(open, sizeof open, "<%s>", tag);
  snprintf(close, sizeof close, "</%s>", tag);
  const char *a = strstr(block, open);
  if (!a || a >= end)
    return false;
  a += strlen(open);
  const char *b = strstr(a, close);
  if (!b || b > end)
    return false;
  xml_text(a, b, out, len);
  return true;
}

static bool is_png(const char *path) {
  size_t n = strlen(path);
  struct stat st;
  return n > 4 && !strcasecmp(path + n - 4, ".png") && !stat(path, &st);
}

static void gamelist_read(const char *dir) {
  char path[PATH_MAX];
  snprintf(path, sizeof path, "%s/gamelist.xml", dir);
  FILE *f = fopen(path, "rb");
  if (!f)
    return;
  fseek(f, 0, SEEK_END);
  long size = ftell(f);
  fseek(f, 0, SEEK_SET);
  char *xml = size > 0 && size < (32l << 20) ? malloc((size_t)size + 1) : NULL;
  if (xml && fread(xml, 1, (size_t)size, f) == (size_t)size)
    xml[size] = 0;
  else {
    free(xml);
    xml = NULL;
  }
  fclose(f);
  for (char *at = xml ? strstr(xml, "<game") : NULL; at; at = strstr(at + 5, "<game")) {
    char *end = strstr(at, "</game>");
    if (!end)
      break;
    char rel[PATH_MAX], value[PATH_MAX];
    if (!xml_tag(at, end, "path", rel, sizeof rel)) {
      at = end;
      continue;
    }
    const char *file = strrchr(rel, '/') ? strrchr(rel, '/') + 1 : rel;
    for (int i = 0; i < gameCount; i++) {
      struct game *g = &games[i];
      if (strcmp(g->file, file))
        continue;
      static const char *const ART[] = {"thumbnail"}; // box art; "image" is often a screenshot
      for (size_t k = 0; k < 1 && !g->coverPath[0]; k++) {
        if (!xml_tag(at, end, ART[k], value, sizeof value))
          continue;
        char full[PATH_MAX * 2];
        snprintf(full, sizeof full, "%s/%s", dir, value[0] == '.' && value[1] == '/' ? value + 2 : value);
        if (value[0] == '/')
          snprintf(full, sizeof full, "%s", value);
        if (is_png(full))
          snprintf(g->coverPath, sizeof g->coverPath, "%s", full);
      }
      if (!g->favSet && xml_tag(at, end, "favorite", value, sizeof value))
        g->fav = !strcmp(value, "true");
      if (!g->played && xml_tag(at, end, "lastplayed", value, sizeof value)) {
        char digits[20];
        int n = 0;
        for (const char *p = value; *p && n < 14; p++)
          if (isdigit((unsigned char)*p))
            digits[n++] = *p;
        digits[n] = 0;
        if (n == 14)
          g->played = strtoull(digits, NULL, 10);
      }
    }
    at = end;
  }
  free(xml);
}

/* A game EmulationStation never listed: its scraper's file name in an images/ folder beside any of the games. */
static void cover_guess(struct game *g) {
  char base[256];
  snprintf(base, sizeof base, "%s", g->file);
  char *dot = strrchr(base, '.');
  if (dot)
    *dot = 0;
  for (int i = 0; i < gameCount && !g->coverPath[0]; i++) {
    char dir[PATH_MAX];
    snprintf(dir, sizeof dir, "%s", games[i].path);
    char *slash = strrchr(dir, '/');
    if (!slash)
      continue;
    *slash = 0;
    static const char *const KIND[] = {"thumb"};
    for (size_t k = 0; k < 1 && !g->coverPath[0]; k++) {
      char path[PATH_MAX * 2];
      snprintf(path, sizeof path, "%s/images/%s-%s.png", dir, base, KIND[k]);
      if (is_png(path))
        snprintf(g->coverPath, sizeof g->coverPath, "%s", path);
    }
  }
}

/* ---- SteamGridDB (the app's SteamGridDbClient): square icons, the preferred uploader's first, through the firmware's
 * curl. Only with the player's own key (DATA/steamgriddb-key.txt; never bundled), each game once: DATA/covers/<file>.png,
 * or <file>.none when SteamGridDB answered that it has nothing. No answer at all (offline, a timeout, no curl) writes
 * nothing: that game is asked for again next start, and a few in a row end the pass for this one. ---- */

#define SGDB_API "https://www.steamgriddb.com/api/v2"
#define SGDB_PREFERRED "76561198034412095" // SteamGridDbClient.PREFERRED_AUTHOR_STEAM64
static char sgdbKey[128];

/* SteamGridDbGames.BY_SHA1: the hacks' entries, by the whole file's SHA-1. */
static const struct { const char *sha1; int id; } SGDB_GAMES[] = {
    {"b4776b82a4c7915d0fadeaa27e013523f99dfd94", 5274554}, {"0ce2a880aa097f1dce4e1db8ee513d0e82d15859", 5274554},
    {"d5b1e77975fcda831e0e9a7b527906bf3f40ecd0", 5345283}, {"964f951a0fdaf209e4ea1344883ef0d557bb3a80", 5274514},
    {"8745ddbdbfadf6abaf66de4e9055923b62eb4668", 5445119}, {"79ee6df0869c1773c8c6a5f764afc1f8d833d8bb", 5503721},
    {"7dcdc7e280bc4631487e13dd37e6e0cea04adea6", 5505418}, {"81bd0f4bfa1c04ab2c6faab1bddd10e8a390ea77", 5355865},
    {"7600af1fe08444c850c3c1227fd7dfd81336ae8e", 5361485}, {"b9f4d332d30fc88c379f9e037f9eae3b2755ead4", 5462842},
};

static void sgdb_key_load(void) {
  char path[PATH_MAX + 32];
  snprintf(path, sizeof path, "%s/steamgriddb-key.txt", dataDir);
  sgdbKey[0] = 0;
  FILE *f = fopen(path, "r");
  if (!f)
    return;
  char line[256] = {0};
  if (fgets(line, sizeof line, f)) {
    size_t n = 0;
    for (const char *p = line; *p && n + 1 < sizeof sgdbKey; p++)
      if (isalnum((unsigned char)*p))
        sgdbKey[n++] = *p;
      else if (!isspace((unsigned char)*p)) {
        n = 0; // not a key
        break;
      }
    sgdbKey[n] = 0;
  }
  fclose(f);
}

/* While a game plays the worker waits (no hashing, no downloads); true once it's to stop. */
static bool stopping(void) {
  while (SDL_AtomicGet(&pauseWorker) && !SDL_AtomicGet(&stopWorker))
    SDL_Delay(100);
  return SDL_AtomicGet(&stopWorker) != 0;
}

static bool sha1_take(void *user, const void *data, size_t n) {
  pd_sha1_update(user, data, n);
  return !stopping();
}

/* Only what a URL of ours or SteamGridDB's CDN holds. */
static bool url_safe(const char *u) {
  if (strncmp(u, "https://", 8))
    return false;
  for (const char *p = u; *p; p++)
    if (!isalnum((unsigned char)*p) && !strchr(":/._-%?=&~", *p))
      return false;
  return true;
}

enum net {
  NET_OK,   // an answer with something in it
  NET_NONE, // SteamGridDB answered: nothing there
  NET_FAIL, // no answer (offline, DNS, a timeout, a failed download, the server's own trouble): ask again next start
  NET_STOP, // no use going on: no curl, or the key refused
};

/* curl runs without a shell, the key in a config file only we can read (never on its command line, which `ps` shows);
 * library_close kills a running one, so quitting doesn't wait for a download. */
static char curlConfig[PATH_MAX];
static SDL_mutex *curlLock;
#ifdef PD_CURL
static pid_t curlPid;
extern char **environ;

static bool curl_config_write(void) {
  const char *tmp = getenv("TMPDIR");
  for (int at = 0; at < 3; at++) {
    const char *dir = at == 0 ? tmp : at == 1 ? "/tmp" : dataDir;
    if (!dir || !*dir)
      continue;
    snprintf(curlConfig, sizeof curlConfig, "%s/pokedaisy-sgdb-XXXXXX", dir);
    int fd = mkstemp(curlConfig); // 0600
    if (fd < 0)
      continue;
    char text[256];
    int n = snprintf(text, sizeof text, "header = \"Authorization: Bearer %s\"\n", sgdbKey);
    bool ok = write(fd, text, (size_t)n) == n;
    close(fd);
    if (ok)
      return true;
    remove(curlConfig);
  }
  curlConfig[0] = 0;
  return false;
}

/* curl [args] -> its exit status, -1 when it couldn't start (or the worker is stopping); its output into *out (malloc'd,
 * NUL-ended) when out is given. */
static int curl_run(const char *const *args, char **out) {
  if (out)
    *out = NULL;
  int fd[2] = {-1, -1};
  if (out && pipe(fd))
    return -1;
  if (out) { // ours alone: not handed to curl but as its stdout, nor to anything else started meanwhile
    fcntl(fd[0], F_SETFD, FD_CLOEXEC);
    fcntl(fd[1], F_SETFD, FD_CLOEXEC);
  }
  posix_spawn_file_actions_t fa;
  posix_spawn_file_actions_init(&fa);
  posix_spawn_file_actions_addopen(&fa, 2, "/dev/null", O_WRONLY, 0);
  if (out)
    posix_spawn_file_actions_adddup2(&fa, fd[1], 1);
  else
    posix_spawn_file_actions_addopen(&fa, 1, "/dev/null", O_WRONLY, 0);
  const char *argv[24];
  int n = 0;
  argv[n++] = "curl";
  argv[n++] = "-K";
  argv[n++] = curlConfig;
  for (int i = 0; args[i] && n < 23; i++)
    argv[n++] = args[i];
  argv[n] = NULL;
  pid_t pid = 0;
  SDL_LockMutex(curlLock);
  int err = SDL_AtomicGet(&stopWorker) ? ECANCELED : posix_spawnp(&pid, "curl", &fa, NULL, (char *const *)argv, environ);
  if (!err)
    curlPid = pid;
  SDL_UnlockMutex(curlLock);
  posix_spawn_file_actions_destroy(&fa);
  if (out)
    close(fd[1]);
  if (err) {
    if (out)
      close(fd[0]);
    return -1;
  }
  if (out) {
    size_t len = 0, cap = 1 << 16;
    char *body = malloc(cap), drain[4096];
    bool whole = body != NULL;
    for (;;) {
      ssize_t got = whole ? read(fd[0], body + len, cap - len - 1) : read(fd[0], drain, sizeof drain);
      if (got < 0 && errno == EINTR)
        continue;
      if (got <= 0)
        break;
      if (!whole)
        continue; // too big: read to its end so curl can finish, keep none of it
      len += (size_t)got;
      if (len + 1 >= cap) {
        char *grown = cap < (4u << 20) ? realloc(body, cap * 2) : NULL;
        if (grown) {
          body = grown;
          cap *= 2;
        } else {
          free(body);
          body = NULL;
          whole = false;
        }
      }
    }
    close(fd[0]);
    if (body)
      body[len] = 0;
    *out = body;
  }
  SDL_LockMutex(curlLock);
  curlPid = 0; // still unreaped here, so a kill until now hit this curl, never another process
  SDL_UnlockMutex(curlLock);
  int status = 0;
  while (waitpid(pid, &status, 0) < 0 && errno == EINTR)
    ;
  int rc = WIFEXITED(status) ? WEXITSTATUS(status) : 255;
  if (rc && out) {
    free(*out);
    *out = NULL;
  }
  return rc;
}

static void curl_kill(void) {
  if (!curlLock)
    return;
  SDL_LockMutex(curlLock);
  if (curlPid > 0)
    kill(curlPid, SIGKILL);
  SDL_UnlockMutex(curlLock);
}
#else
/* No curl (Windows has no posix_spawn; the Switch build stays offline): local covers still show; SteamGridDB downloads
 * wait for a port that can run curl. */
static bool curl_config_write(void) { return false; }
static int curl_run(const char *const *args, char **out) {
  (void)args;
  if (out)
    *out = NULL;
  return -1;
}
static void curl_kill(void) {}
#endif

/* GET [url] with the key: NET_OK with the body (malloc'd) in *body, else what kind of nothing. */
static enum net http_get(const char *url, char **body) {
  *body = NULL;
  if (!url_safe(url))
    return NET_NONE;
  if (stopping())
    return NET_FAIL;
  const char *args[] = {"-sS", "--connect-timeout", "8", "--max-time", "20", "-w", "\n%{http_code}", url, NULL};
  char *out = NULL;
  int rc = curl_run(args, &out);
  if (rc < 0) {
    if (!SDL_AtomicGet(&stopWorker))
      fprintf(stderr, "Cover: no curl: no covers from SteamGridDB\n");
    return SDL_AtomicGet(&stopWorker) ? NET_FAIL : NET_STOP;
  }
  if (rc || !out)
    return NET_FAIL;
  char *nl = strrchr(out, '\n');
  int code = nl ? atoi(nl + 1) : 0;
  if (nl)
    *nl = 0;
  if (code == 200) {
    *body = out;
    return NET_OK;
  }
  free(out);
  if (code == 404)
    return NET_NONE;
  if (code == 401 || code == 403) {
    fprintf(stderr, "Cover: SteamGridDB refused the key (HTTP %d)\n", code);
    return NET_STOP;
  }
  return NET_FAIL; // 429, 5xx: next start
}

/* A JSON string's value after [key] from [from] (\/ unescaped), false if none before [end]. */
static bool json_string(const char *from, const char *end, const char *key, char *out, size_t len) {
  char pat[48];
  snprintf(pat, sizeof pat, "\"%s\":\"", key);
  const char *a = strstr(from, pat);
  if (!a || (end && a >= end))
    return false;
  a += strlen(pat);
  size_t o = 0;
  for (; *a && *a != '"' && o + 1 < len; a++) {
    if (*a == '\\' && a[1])
      a++;
    out[o++] = *a;
  }
  out[o] = 0;
  return true;
}

/* A hit's name holds every telling word of ours (not "Pokemon", "Version", "Edition"): letters and digits, any case.
 * [loose]: a last single digit of ours may be missing (Heart & Soul 2 is SteamGridDB's Heart & Soul). */
static bool name_matches(const char *ours, const char *hit, bool loose) {
  char words[8][32];
  int n = 0, len = 0;
  for (const char *p = ours;; p++) {
    if (*p && isalnum((unsigned char)*p) && len < 31) {
      words[n][len++] = (char)tolower((unsigned char)*p);
      continue;
    }
    if (len) {
      words[n][len] = 0;
      if (strcmp(words[n], "pokemon") && strcmp(words[n], "pok") && strcmp(words[n], "mon") && strcmp(words[n], "version") &&
          strcmp(words[n], "edition") && n < 7)
        n++;
      len = 0;
    }
    if (!*p)
      break;
  }
  if (loose && n > 1 && strlen(words[n - 1]) == 1 && isdigit((unsigned char)words[n - 1][0]))
    n--;
  if (!n)
    return false;
  bool pokemon = !strncasecmp(ours, "Pok", 3);
  char low[256];
  size_t k = 0;
  for (const char *p = hit; *p && k + 1 < sizeof low; p++) // letters and digits only: R.O.W.E. is rowe
    if (isalnum((unsigned char)*p))
      low[k++] = (char)tolower((unsigned char)*p);
  low[k] = 0;
  if (pokemon && strncmp(low, "pok", 3)) // ours is a Pokemon game: so is the hit (a bare "Ambrosia" is another game)
    return false;
  for (int i = 0; i < n; i++)
    if (!strstr(low, words[i]))
      return false;
  return true;
}

static void url_encode(const char *in, char *out, size_t len) {
  size_t o = 0;
  for (const char *p = in; *p && o + 4 < len; p++) {
    unsigned char ch = (unsigned char)*p;
    if (isalnum(ch) || ch == '-' || ch == '.')
      out[o++] = (char)ch;
    else
      o += (size_t)snprintf(out + o, len - o, "%%%02X", ch);
  }
  out[o] = 0;
}

/* A retail DS cart in another language goes by its English name (Weiße Edition 2 is White Version 2 there). */
static const char *ds_english(const struct game *g) {
  static const struct { const char *code, *name; } DS[] = {
      {"ADA", "Pokémon Diamond"}, {"APA", "Pokémon Pearl"}, {"CPU", "Pokémon Platinum"}, {"IPK", "Pokémon HeartGold"},
      {"IPG", "Pokémon SoulSilver"}, {"IRB", "Pokémon Black Version"}, {"IRA", "Pokémon White Version"},
      {"IRE", "Pokémon Black Version 2"}, {"IRD", "Pokémon White Version 2"}};
  for (size_t i = 0; g->console == C_DS && !g->hack && i < sizeof DS / sizeof *DS; i++)
    if (!strncmp(g->code, DS[i].code, 3))
      return DS[i].name;
  return NULL;
}

/* The game's SteamGridDB id into *id: NET_OK, NET_NONE when no search found it, else no answer. */
static enum net sgdb_game(const struct game *g, int *id) {
  *id = 0;
  bool known = g->workerSha1[0] != 0;
  for (size_t i = 0; known && i < sizeof SGDB_GAMES / sizeof *SGDB_GAMES; i++)
    if (!strcmp(SGDB_GAMES[i].sha1, g->workerSha1)) {
      *id = SGDB_GAMES[i].id;
      return NET_OK;
    }
  // Else SteamGridDB's own search, by the game's name, taken only when the hit names it. The name as the worker knows it
  // (the UI thread renames a game by its hash meanwhile).
  const struct pd_game_entry *e = known ? pd_game_entry_for(g->workerSha1) : NULL;
  const char *title = e ? e->title : ds_english(g) ? ds_english(g) : g->title;
  // Its search is literal: the name, the name without "Pokémon", and that with a capitals-only word dotted (R.O.W.E.).
  char queries[4][128];
  snprintf(queries[0], sizeof queries[0], "%s", title);
  const char *bare = !strncmp(title, "Pokémon ", 9) ? title + 9 : !strncmp(title, "Pokemon ", 8) ? title + 8 : title;
  snprintf(queries[1], sizeof queries[1], "%s", bare);
  size_t o = 0;
  for (const char *p = bare; *p && o + 3 < sizeof queries[2];) {
    const char *w = p;
    while (*p && *p != ' ')
      p++;
    bool caps = p - w >= 3 && p - w <= 6;
    for (const char *q = w; caps && q < p; q++)
      caps = isupper((unsigned char)*q) != 0;
    for (const char *q = w; q < p && o + 3 < sizeof queries[2]; q++) {
      queries[2][o++] = *q;
      if (caps)
        queries[2][o++] = '.';
    }
    if (*p && o + 2 < sizeof queries[2])
      queries[2][o++] = *p++;
  }
  queries[2][o] = 0;
  snprintf(queries[3], sizeof queries[3], "Pokemon %s", queries[2]);
  for (int loose = 0; loose < 2; loose++)
    for (int q = 0; q < 4; q++) {
      if (q && !strcmp(queries[q], queries[q - 1]))
        continue;
      char term[384], url[512];
      url_encode(queries[q], term, sizeof term);
      snprintf(url, sizeof url, SGDB_API "/search/autocomplete/%s", term);
      char *body;
      enum net r = http_get(url, &body);
      if (r == NET_FAIL || r == NET_STOP)
        return r;
      for (const char *at = body ? strstr(body, "\"id\":") : NULL; at && !*id; at = strstr(at + 5, "\"id\":")) {
        int hit = atoi(at + 5);
        const char *next = strstr(at + 5, "\"id\":");
        char name[160];
        if (hit && json_string(at, next, "name", name, sizeof name) && name_matches(title, name, loose))
          *id = hit;
      }
      free(body);
      if (*id)
        return NET_OK;
    }
  return NET_NONE;
}

/* The game's icon into DATA/covers/<file>.png: the preferred uploader's, else the best voted (the API's order). NET_OK
 * when it's there, NET_NONE when SteamGridDB has none, else no answer. */
static enum net sgdb_fetch(struct game *g) {
  int id;
  enum net r = sgdb_game(g, &id);
  if (r == NET_NONE)
    fprintf(stderr, "Cover: %s: not on SteamGridDB\n", g->file);
  if (r != NET_OK)
    return r;
  char url[256], best[512] = "", icon[512];
  bool preferred = false;
  for (int page = 0; page < 6 && !preferred; page++) {
    snprintf(url, sizeof url, SGDB_API "/icons/game/%d?mimes=image/png&page=%d", id, page);
    char *body;
    r = http_get(url, &body);
    if ((r == NET_FAIL || r == NET_STOP) && !best[0])
      return r; // a later page lost: the best of those read
    if (!body || !strstr(body, "\"success\":true")) {
      free(body);
      break;
    }
    bool any = false;
    for (const char *at = strstr(body, "\"url\":\""); at; at = strstr(at + 6, "\"url\":\"")) {
      const char *next = strstr(at + 6, "\"url\":\"");
      char author[32] = "";
      if (!json_string(at, NULL, "url", icon, sizeof icon) || !url_safe(icon))
        continue;
      any = true;
      json_string(at, next, "steam64", author, sizeof author);
      if (!best[0])
        snprintf(best, sizeof best, "%s", icon);
      if (!strcmp(author, SGDB_PREFERRED)) {
        snprintf(best, sizeof best, "%s", icon);
        preferred = true;
        break;
      }
    }
    free(body);
    if (!any)
      break;
  }
  // No square icon: the game's box (SteamGridDB's 600 x 900 grids), drawn whole.
  if (!best[0]) {
    snprintf(url, sizeof url, SGDB_API "/grids/game/%d?mimes=image/png&dimensions=600x900", id);
    char *body;
    r = http_get(url, &body);
    if (r == NET_FAIL || r == NET_STOP)
      return r;
    for (const char *at = body ? strstr(body, "\"url\":\"") : NULL; at && !best[0]; at = strstr(at + 6, "\"url\":\""))
      if (json_string(at, NULL, "url", icon, sizeof icon) && url_safe(icon))
        snprintf(best, sizeof best, "%s", icon);
    free(body);
    if (best[0]) {
      size_t n = strlen(g->coverFile);
      if (n > 4 && n + 4 < sizeof g->coverFile)
        snprintf(g->coverFile + n - 4, sizeof g->coverFile - (n - 4), ".box.png");
      g->coverFit = true;
    }
  }
  fprintf(stderr, "Cover: %s: SteamGridDB game %d, %s\n", g->file, id, best[0] ? (g->coverFit ? "a box" : "an icon") : "no art");
  if (!best[0])
    return NET_NONE;
  if (stopping())
    return NET_FAIL;
  char tmp[PATH_MAX + 8];
  snprintf(tmp, sizeof tmp, "%s.tmp", g->coverFile);
  const char *args[] = {"-fsSL", "--connect-timeout", "8", "--max-time", "30", "-o", tmp, best, NULL};
  int rc = curl_run(args, NULL);
  if (rc || rename(tmp, g->coverFile)) {
    remove(tmp);
    return rc < 0 && !SDL_AtomicGet(&stopWorker) ? NET_STOP : NET_FAIL;
  }
  return NET_OK;
}

/* ---- the worker: covers, then hashes ---- */

static int work(void *unused) {
  (void)unused;
  for (int i = 0; i < gameCount && !stopping(); i++) {
    struct game *g = &games[i];
    if (SDL_AtomicGet(&g->coverState) != CS_PATH)
      continue;
    uint32_t *px = malloc((size_t)COVER * COVER * 4);
    if (px && cover_png_square(g->coverPath, COVER, px, g->coverFit)) {
      g->coverPx = px;
      SDL_MemoryBarrierRelease();
      SDL_AtomicSet(&g->coverState, CS_READY);
    } else {
      free(px);
      SDL_AtomicSet(&g->coverState, CS_FAILED);
    }
  }
  for (int i = 0; i < gameCount && !stopping(); i++) {
    struct game *g = &games[i];
    // DS carts run to 512 MB: they go by their file name.
    if (g->console == C_DS || SDL_AtomicGet(&g->hashed))
      continue;
    struct pd_sha1 s;
    pd_sha1_init(&s);
    bool whole = rom_read(g->path, sha1_take, &s);
    if (SDL_AtomicGet(&stopWorker))
      break;
    if (!whole)
      continue;
    pd_sha1_hex(&s, g->workerSha1); // the UI thread copies it into sha1 once hashed is 2 (library_tick)
    SDL_MemoryBarrierRelease();
    SDL_AtomicSet(&g->hashed, 2);
  }
  // No art from the firmware: SteamGridDB's, with the player's key. ".none" only once it answered there's nothing.
  bool config = sgdbKey[0] && curl_config_write();
  for (int i = 0, failed = 0; config && i < gameCount && !stopping(); i++) {
    struct game *g = &games[i];
    if (SDL_AtomicGet(&g->coverState) != CS_NONE)
      continue;
    char none[PATH_MAX + 8];
    snprintf(none, sizeof none, "%.*s.none", (int)(strlen(g->coverFile) - 4), g->coverFile);
    struct stat st;
    if (!stat(none, &st))
      continue;
    enum net r = sgdb_fetch(g);
    if (r == NET_STOP)
      break;
    if (r == NET_FAIL) {
      if (!SDL_AtomicGet(&stopWorker) && ++failed >= 3) {
        fprintf(stderr, "Cover: SteamGridDB doesn't answer: the rest next start\n");
        break;
      }
      continue;
    }
    failed = 0;
    if (r == NET_NONE) {
      FILE *f = fopen(none, "w");
      if (f)
        fclose(f);
      continue;
    }
    uint32_t *px = malloc((size_t)COVER * COVER * 4);
    if (px && cover_png_square(g->coverFile, COVER, px, g->coverFit)) {
      g->coverPx = px;
      SDL_MemoryBarrierRelease();
      SDL_AtomicSet(&g->coverState, CS_READY);
    } else
      free(px);
  }
  if (config)
    remove(curlConfig);
  return 0;
}

/* ---- the views and the order ---- */

static bool in_view(const struct game *g, int v) {
  if (g->hidden)
    return false;
  switch (v) {
  case V_ALL: return true;
  case V_FAV: return g->fav;
  case V_RECENT: return g->played != 0;
  case V_GB: return g->console == C_GB;
  case V_GBC: return g->console == C_GBC;
  case V_GBA: return g->console == C_GBA;
  case V_DS: return g->console == C_DS;
  case V_GC: return g->console == C_GC;
  case V_HACKS: return g->hack;
  default: return false;
  }
}

static int compare(const void *a, const void *b) {
  const struct game *x = &games[*(const int *)a], *y = &games[*(const int *)b];
  if (x->fav != y->fav)
    return x->fav ? -1 : 1;
  if (sortBy == S_RECENT && x->played != y->played)
    return x->played > y->played ? -1 : 1;
  if (sortBy == S_ADDED && x->added != y->added)
    return x->added > y->added ? -1 : 1;
  int byTitle = strcasecmp(x->title, y->title);
  return byTitle ? byTitle : strcasecmp(x->file, y->file);
}

/* [needle] in [hay], letters of either case alike (ASCII; MinGW has no strcasestr). */
static bool contains(const char *hay, const char *needle) {
  for (; *hay; hay++) {
    size_t i = 0;
    while (needle[i] && hay[i] && tolower((unsigned char)hay[i]) == tolower((unsigned char)needle[i]))
      i++;
    if (!needle[i])
      return true;
  }
  return !*needle;
}

/* SEARCH's filter: the title or the file name holds what was typed. */
static bool matches_search(const struct game *g) {
  return !*query || contains(g->title, query) || contains(g->file, query);
}

static void relist(void) {
  int keep = selected >= 0 && selected < shownCount ? shown[selected] : -1;
  for (int v = 0; v < V_COUNT; v++) {
    counts[v] = 0;
    for (int i = 0; i < gameCount; i++)
      counts[v] += in_view(&games[i], v) && matches_search(&games[i]);
  }
  if (view != V_ALL && !counts[view])
    view = V_ALL;
  shownCount = 0;
  for (int i = 0; i < gameCount; i++)
    if (in_view(&games[i], view) && matches_search(&games[i]))
      shown[shownCount++] = i;
  if (view == V_RECENT) {
    int save = sortBy;
    sortBy = S_RECENT;
    qsort(shown, (size_t)shownCount, sizeof *shown, compare);
    sortBy = save;
  } else
    qsort(shown, (size_t)shownCount, sizeof *shown, compare);
  selected = 0;
  for (int i = 0; i < shownCount; i++)
    if (shown[i] == keep)
      selected = i;
}

/* ---- opening ---- */

static long file_size(const char *path, long *mtime) {
  struct stat st;
  if (stat(path, &st))
    return -1;
  *mtime = (long)st.st_mtime;
  return (long)st.st_size;
}

static void look_save(void) {
  char dir[PATH_MAX + 16];
  snprintf(dir, sizeof dir, "%s/pokedaisy", savesDir);
  pd_mkdir(dir);
  pd_settings_save(&settings, settingsFile);
  pd_look_apply(NULL, &settings);
}

// The save a game plays with, PokeDaisy's own or a shared one. false = none yet.
static bool save_path(const struct game *g, char *out, size_t size) {
  struct stat st;
  char name[256]; // a zip's saves go by its ROM's name, as the game's do (rom_save_name)
  if (!rom_save_name(g->path, savesDir, name, sizeof name))
    snprintf(name, sizeof name, "%s", g->rom);
  pd_save_path_named(savesDir, g->path, name, out, size);
  if (stat(out, &st) && (shared_save_path(g->path, name, out, size) < 1 || stat(out, &st)))
    return false;
  return st.st_size > 0;
}

static void check_saves(struct game *g) {
  char sav[PATH_MAX * 2];
  g->hasSave = save_path(g, sav, sizeof sav);
}

void library_saves(void) {
  for (int i = 0; i < gameCount; i++)
    check_saves(&games[i]);
}

void library_open(char *const *paths, int count, const char *data, const char *saves, const struct lib_host *h) {
  library_close();
  searchOpen = false;
  query[0] = 0;
  host = h;
  snprintf(dataDir, sizeof dataDir, "%s", data);
  snprintf(savesDir, sizeof savesDir, "%s", saves);
  snprintf(stateFile, sizeof stateFile, "%s/library.txt", data);
  snprintf(titlesFile, sizeof titlesFile, "%s/library-titles.txt", data);
  snprintf(settingsFile, sizeof settingsFile, "%s/pokedaisy/settings.ini", saves);
  // The cores' own settings (the companion's DARK MODE, THEME, ASPECT): one look in the library and the games. The first
  // start writes them with EXPAND: a handheld's games fill its screen (the cores' own default is ORIGINAL, for any frontend).
  if (!pd_settings_load(&settings, settingsFile)) {
    settings.aspect = PD_ASPECT_EXPAND;
    look_save();
  }
  pd_look_apply(NULL, &settings);
  games = calloc((size_t)(count < MAX_GAMES ? count : MAX_GAMES), sizeof *games);
  gameCount = 0;
  for (int i = 0; games && i < count && gameCount < MAX_GAMES; i++) {
    const char *file = strrchr(paths[i], '/') ? strrchr(paths[i], '/') + 1 : paths[i];
    char rom[256];
    if (!rom_name(paths[i], rom, sizeof rom))
      snprintf(rom, sizeof rom, "%s", file);
    if (by_rom(rom)) // the same game in DATA/roms and a firmware folder, or loose and zipped: the first one listed
      continue;
    struct game *g = &games[gameCount++];
    snprintf(g->path, sizeof g->path, "%s", paths[i]);
    snprintf(g->file, sizeof g->file, "%s", file);
    snprintf(g->rom, sizeof g->rom, "%s", rom);
    const char *ext = strrchr(g->rom, '.');
    g->console = !ext ? C_GBA : !strcasecmp(ext, ".nds") ? C_DS
                 : !strcasecmp(ext, ".iso") || !strcasecmp(ext, ".gcm") || !strcasecmp(ext, ".ciso") || !strcasecmp(ext, ".rvz") ||
                   !strcasecmp(ext, ".gcz") || !strcasecmp(ext, ".wbfs") || !strcasecmp(ext, ".wia") || !strcasecmp(ext, ".tgc") ? C_GC
                 : !strcasecmp(ext, ".gbc") ? C_GBC
                 : !strcasecmp(ext, ".gb") ? C_GB
                                           : C_GBA;
    g->size = file_size(g->path, &g->mtime);
    name_game(g);
    check_saves(g);
  }
  state_load();
  seasonal_check();
  // DATE ADDED (the app's RomAdded): a game the list hasn't dated gets today; the whole list the first time the dates
  // are kept is dated as it was (never NEW: an update mustn't tag every game NEW), later ones are new.
  bool dated = false;
  for (int i = 0; i < gameCount; i++)
    if (!games[i].added) {
      games[i].added = (long long)time(NULL);
      games[i].addedInitial = !addedStore;
      dated = true;
    }
  if (dated)
    state_save();
  titles_load();
  // Each folder's gamelist.xml once.
  for (int i = 0; i < gameCount; i++) {
    char dir[PATH_MAX];
    snprintf(dir, sizeof dir, "%s", games[i].path);
    char *slash = strrchr(dir, '/');
    if (!slash)
      continue;
    *slash = 0;
    bool seen = false;
    for (int j = 0; j < i && !seen; j++)
      seen = !strncmp(games[j].path, dir, strlen(dir)) && games[j].path[strlen(dir)] == '/' && !strchr(games[j].path + strlen(dir) + 1, '/');
    if (!seen)
      gamelist_read(dir);
  }
  char covers[PATH_MAX + 16];
  snprintf(covers, sizeof covers, "%s/covers", dataDir);
  pd_mkdir(covers);
  sgdb_key_load();
  for (int i = 0; i < gameCount; i++) {
    struct game *g = &games[i];
    snprintf(g->coverFile, sizeof g->coverFile, "%s/%.*s.png", covers, (int)(strrchr(g->file, '.') ? strrchr(g->file, '.') - g->file : (long)strlen(g->file)), g->file);
    cover_guess(g);
    char box[PATH_MAX + 8];
    snprintf(box, sizeof box, "%.*s.box.png", (int)strlen(g->coverFile) - 4, g->coverFile);
    if (!g->coverPath[0] && is_png(g->coverFile)) // fetched before
      snprintf(g->coverPath, sizeof g->coverPath, "%s", g->coverFile);
    else if (!g->coverPath[0] && is_png(box)) {
      snprintf(g->coverPath, sizeof g->coverPath, "%s", box);
      g->coverFit = true;
    }
    if (g->console == C_DS) {
      unsigned char h[0x10];
      if (rom_head(g->path, h, sizeof h) == sizeof h)
        memcpy(g->code, h + 0x0C, 4);
    }
    SDL_AtomicSet(&g->coverState, g->coverPath[0] ? CS_PATH : CS_NONE);
  }
  relist();
  SDL_AtomicSet(&stopWorker, 0);
  SDL_AtomicSet(&pauseWorker, 0);
  if (!curlLock)
    curlLock = SDL_CreateMutex();
  worker = gameCount && curlLock ? SDL_CreateThread(work, "library", NULL) : NULL;
  if (pd_bug_crash_pending() && !bugAsk) { // the last session crashed: asked once, as the list opens
    bugAsk = bugAskCrash = true;
    menuCursor = 0;
  }
}

void library_close(void) {
  // A closed library starts fresh if a host opens it again: no page or overlay left from the last one.
  toolOpen = false;
  patchStage = PS_NONE;
  linkStage = 0;
  collectionOpen = 0;
  ds_close_saves();
  dsStage = DS_OFF;
  menuOpen = closeAsk = importAsk = seasonalAsk = cheatsOpen = cheatFormOpen = false;
  page = P_GAMES;
  focus = F_GAMES;
  railCursor = toolCursor = 0;
  if (worker) {
    SDL_AtomicSet(&stopWorker, 1);
    curl_kill(); // a download in flight ends now, not at its timeout
    SDL_WaitThread(worker, NULL);
    worker = NULL;
  }
  for (int i = 0; games && i < gameCount; i++)
    free(games[i].coverPx);
  free(games);
  games = NULL;
  gameCount = shownCount = 0;
}

void library_pause(bool paused) {
  SDL_AtomicSet(&pauseWorker, paused);
  gamePlaying = paused; // a game is open: its core owns the save, so the tools write none
}

void library_tick(void) {
  char code[16], text[160];
  switch (pd_bug_take(code, sizeof code)) {
  case PD_BUG_SENT:
    SDL_SetClipboardText(code);
    snprintf(text, sizeof text, pd_tr("Bug report sent: %s (copied)"), code);
    say_for(text, 30000);
    break;
  case PD_BUG_FAILED:
    say_for("The bug report couldn't be sent", 6000);
    break;
  case PD_BUG_NO_CURL:
    say_for("No curl to send it: the report is in DATA/logs", 10000);
    break;
  default:
    break;
  }
  if (toolOpen) {
    lib_saves_tick(&toolLib);
    return;
  }
  bool renamed = false;
  for (int i = 0; i < gameCount; i++) {
    struct game *g = &games[i];
    if (SDL_AtomicGet(&g->hashed) == 2) {
      SDL_MemoryBarrierAcquire();
      snprintf(g->sha1, sizeof g->sha1, "%s", g->workerSha1); // the worker is done with it: hashed was 2
      g->sha1Known = true;
      SDL_AtomicSet(&g->hashed, 1);
      char before[96];
      snprintf(before, sizeof before, "%s", g->title);
      name_by_sha1(g);
      renamed |= strcmp(before, g->title) != 0;
      titles_save();
    }
  }
  if (renamed)
    relist();
}

/* ---- input ---- */

static void say(const char *text) {
  snprintf(notice, sizeof notice, "%s", pd_tr(text));
  noticeUntil = SDL_GetTicks() + 2500;
}
static void say_for(const char *text, unsigned ms) {
  say(text);
  noticeUntil = SDL_GetTicks() + ms;
}

#ifdef PD_RETROACHIEVEMENTS
static void ra_page_sync(void) {
  int n = pd_ra_menu_count();
  if (n > PD_RA_MAX_ROWS)
    n = PD_RA_MAX_ROWS;
  for (int i = 0; i < n; i++)
    raRows[i] = pd_ra_menu_row(i);
  raPageMenu.count = n;
  if (raPageMenu.selected >= n)
    raPageMenu.selected = n - 1;
  if (raPageMenu.selected < 0)
    raPageMenu.selected = 0;
  if (raPageMenu.scroll > raPageMenu.selected)
    raPageMenu.scroll = raPageMenu.selected;
  if (raPageMenu.scroll > n - 1)
    raPageMenu.scroll = n > 0 ? n - 1 : 0;
  if (raPageMenu.scroll < 0)
    raPageMenu.scroll = 0;
}

static void ra_page_enter(void) {
  raPrompt = false;
  raPromptInput = false;
  pd_ra_menu_open();
  pd_menu_init(&raPageMenu, "RETROACHIEVEMENTS", raRows, 0);
  raPageMenu.overlay = true;
  ra_page_sync();
}

static void ra_prompt_end(void) {
  if (raPromptInput)
    SDL_StopTextInput();
  raPrompt = false;
  raPromptInput = false;
}

static void ra_page_choose(void) {
  int action = pd_ra_menu_action(raPageMenu.selected);
  if (action == PD_RA_ROW_SIGN_IN) {
    pd_ra_sign_in();
    raPrompt = true;
    raPromptInput = true;
    SDL_StartTextInput();
  } else if (action == PD_RA_ROW_SIGN_OUT) {
    pd_ra_sign_out();
  } else if (action == PD_RA_ROW_NOTIFICATIONS) {
    pd_ra_toggle_notifications();
  } else if (action == PD_RA_ROW_PROGRESS) {
    pd_ra_toggle_progress_notifications();
  } else {
    char detail[256];
    pd_ra_menu_detail(raPageMenu.selected, detail, sizeof detail);
    say(detail);
  }
  ra_page_sync();
}

struct pd_menu *library_ra_page(void) {
  if (!raPrompt)
    return NULL;
  raPromptRows[0] = pd_ra_prompt_value();
  raPromptRows[1] = "OK  (ENTER)";
  raPromptRows[2] = "CANCEL  (ESC)";
  raPromptRows[3] = "PASTE  (CTRL+V)";
  pd_menu_init(&raPromptMenu, pd_ra_prompt_title(), raPromptRows, 4);
  raPromptMenu.overlay = true;
  return &raPromptMenu;
}

bool library_ra_prompt(void) { return raPromptInput; }

void library_ra_pointer(int x, int y, bool click) {
  if (!raPrompt || !click)
    return;
  pd_menu_touch(&raPromptMenu, x, y, true);
  int row = pd_menu_touch(&raPromptMenu, x, y, false);
  if (row == 1) {
    if (pd_ra_prompt_submit())
      ra_prompt_end();
  } else if (row == 2) {
    pd_ra_prompt_cancel();
    ra_prompt_end();
  } else if (row == 3) {
    library_ra_paste();
  }
}

void library_ra_paste_text(const char *utf8) {
  if (raPromptInput)
    pd_ra_prompt_text(utf8);
}

void library_ra_paste(void) {
  if (!raPromptInput)
    return;
#ifdef PD_UWP
  pd_uwp_clipboard_request();
#else
  char *text = SDL_GetClipboardText();
  if (text) {
    library_ra_paste_text(text);
    SDL_free(text);
  }
#endif
}

void library_ra_text(const char *utf8) {
  if (!raPromptInput)
    return;
  // Some Windows text input paths report Enter as a line break here instead of a keydown.
  if (strchr(utf8, '\r') || strchr(utf8, '\n')) {
    if (pd_ra_prompt_submit())
      ra_prompt_end();
    return;
  }
  pd_ra_prompt_text(utf8);
}

void library_ra_key(int key) {
  if (!raPromptInput || !key)
    return;
  if (key == SDLK_ESCAPE) {
    pd_ra_prompt_cancel();
    ra_prompt_end();
  } else if (key == SDLK_BACKSPACE || key == SDLK_DELETE) {
    pd_ra_prompt_backspace();
  } else if (key == SDLK_RETURN || key == SDLK_KP_ENTER) {
    if (pd_ra_prompt_submit())
      ra_prompt_end();
  }
}
#else
struct pd_menu *library_ra_page(void) { return NULL; }
bool library_ra_prompt(void) { return false; }
void library_ra_pointer(int x, int y, bool click) { (void)x, (void)y, (void)click; }
void library_ra_text(const char *utf8) { (void)utf8; }
void library_ra_paste(void) {}
void library_ra_paste_text(const char *utf8) { (void)utf8; }
void library_ra_key(int key) { (void)key; }
#endif

static int visible_views(int *out) {
  int n = 0;
  for (int v = 0; v < V_COUNT; v++)
    if (v == V_ALL || counts[v])
      out[n++] = v;
  return n;
}

static void step_view(int dir) {
  int vs[V_COUNT], n = visible_views(vs), at = 0;
  for (int i = 0; i < n; i++)
    if (vs[i] == view)
      at = i;
  at = (at + dir + n) % n;
  view = vs[at];
  selected = 0;
  scroll = 0;
  relist();
  selected = 0;
  state_save();
}

/* SETTINGS' rows: the library's three, then the host's, BUTTON COLORS (after the host's A/B BUTTONS), then VERSION and
 * LICENSES. */
enum { SET_DARK, SET_THEME, SET_ASPECT, SET_OWN };
static int host_rows(void) { return host ? host->settings : 0; }
// + BUTTON COLORS, HIDDEN GAMES, SEND A BUG REPORT (where this build can send one), VERSION, LICENSES
static int bug_row(void) { return pd_bug_available() ? SET_OWN + host_rows() + 2 : -1; }
static int settings_rows(void) { return SET_OWN + host_rows() + (pd_bug_available() ? 5 : 4); }
static int licenses_row(void) { return settings_rows() - 1; }
static int hidden_count(void) {
  int n = 0;
  for (int i = 0; i < gameCount; i++)
    n += games[i].hidden;
  return n;
}
static const char *setting_group(int row) {
  if (row < SET_OWN)
    return "SCREEN";
  if (row - SET_OWN < host_rows())
    return host->group(row - SET_OWN);
  return row == SET_OWN + host_rows() ? "CONTROLS" : row == SET_OWN + host_rows() + 1 ? "LIBRARY" : "APP";
}
static void setting_label(int row, char *label, int llen, char *value, int vlen) {
  value[0] = 0;
  if (row == SET_DARK) {
    snprintf(label, (size_t)llen, "DARK MODE");
    snprintf(value, (size_t)vlen, "%s", settings.darkMode ? "ON" : "OFF");
  } else if (row == SET_THEME) {
    snprintf(label, (size_t)llen, "THEME");
    for (int i = 0; i < pd_theme_count; i++)
      if (pd_themes[i].id == settings.theme)
        snprintf(value, (size_t)vlen, "%s", pd_themes[i].label);
  } else if (row == SET_ASPECT) {
    snprintf(label, (size_t)llen, "ASPECT");
    snprintf(value, (size_t)vlen, "%s", pd_aspect_name(settings.aspect));
  } else if (row - SET_OWN < host_rows()) {
    snprintf(label, (size_t)llen, "%s", host->label(row - SET_OWN));
    host->value(row - SET_OWN, value, vlen);
  } else if (row == SET_OWN + host_rows()) {
    snprintf(label, (size_t)llen, "BUTTON COLORS");
    snprintf(value, (size_t)vlen, "%s", faceColors ? "GREEN A" : "RED A");
  } else if (row == SET_OWN + host_rows() + 1) {
    // HIDDEN GAMES: how many; A shows them all again.
    snprintf(label, (size_t)llen, "HIDDEN GAMES");
    if (hidden_count())
      snprintf(value, (size_t)vlen, "%d", hidden_count());
    else
      snprintf(value, (size_t)vlen, "NONE");
  } else if (row == bug_row()) {
    snprintf(label, (size_t)llen, "SEND A BUG REPORT");
    // The last code sent this session, to read it again; while one is on its way, says so.
    snprintf(value, (size_t)vlen, "%s", pd_bug_sending() ? "..." : pd_bug_last_code());
  } else if (row == licenses_row()) {
    snprintf(label, (size_t)llen, "LICENSES");
  } else {
    snprintf(label, (size_t)llen, "VERSION");
    snprintf(value, (size_t)vlen, "%s", host && host->version ? host->version : "");
  }
}
static void setting_step(int row, int dir) {
  if (row == SET_DARK) {
    settings.darkMode = !settings.darkMode;
    look_save();
  } else if (row == SET_THEME) {
    // The year-round themes (the seasonal ones come and go on Android's calendar).
    int ids[64], n = 0, at = 0;
    for (int i = 0; i < pd_theme_count && n < 64; i++)
      if (!pd_themes[i].seasonal)
        ids[n++] = pd_themes[i].id;
    for (int i = 0; i < n; i++)
      if (ids[i] == settings.theme)
        at = i;
    if (n) {
      settings.theme = ids[(at + dir + n) % n];
      look_save();
    }
  } else if (row == SET_ASPECT) {
    settings.aspect = (settings.aspect + dir + PD_ASPECTS) % PD_ASPECTS;
    look_save();
  } else if (row - SET_OWN < host_rows())
    host->step(row - SET_OWN, dir);
  else if (row == SET_OWN + host_rows()) {
    faceColors = !faceColors;
    state_save();
  } else if (row == SET_OWN + host_rows() + 1 && hidden_count()) {
    for (int i = 0; i < gameCount; i++)
      games[i].hidden = false;
    state_save();
    relist();
    say("Hidden games are back in the list");
  } else if (row == licenses_row()) {
    licensesOpen = true;
    licensesTop = 0;
  } else if (row == bug_row()) {
    bugAsk = true;
    bugAskCrash = false;
    menuCursor = 1; // NO first: nothing goes out on a stray press
  }
}

/* The question's answer: YES sends, either way a crash isn't asked about again. */
static void bug_answer(bool yes) {
  if (yes) {
    pd_bug_send(bugAskCrash);
    say_for("Sending the bug report...", 60000);
  }
  if (bugAskCrash)
    pd_bug_crash_asked();
  bugAsk = false;
}

static void play(void) {
  if (selected >= 0 && selected < shownCount)
    picked = games[shown[selected]].path;
  searchOpen = false; // the field closes; what it found stays, as when it's left
}

/* IMPORT SAVE: the picked file becomes the game's save (the one it plays with), the old one backed up first, only if it
 * is still the save the player was asked about. A source that can't be read whole is refused, never written cut short. */
static bool import_write(const char *src, int gi) {
  char dst[PATH_MAX];
  tool_save_path(games[gi].path, dst, sizeof dst);
  FILE *in = fopen(src, "rb");
  if (!in) {
    say("Can't read that save");
    return false;
  }
  struct stat st;
  long size = fstat(fileno(in), &st) ? -1 : (long)st.st_size;
  uint8_t *data = size > 0 && size <= 1024 * 1024 ? malloc((size_t)size) : NULL;
  size_t got = data ? fread(data, 1, (size_t)size, in) : 0;
  bool whole = data && got == (size_t)size && !ferror(in) && fgetc(in) == EOF;
  fclose(in);
  if (!whole) {
    free(data);
    say("Can't read that save");
    return false;
  }
  const char *paths[1] = {dst};
  const uint8_t *bytes[1] = {data};
  const size_t lens[1] = {got};
  char why[160];
  bool ok = saves_write_all(1, paths, bytes, lens, why, sizeof why);
  free(data);
  if (ok) {
    check_saves(&games[gi]);
    say("Save imported");
  } else
    say_for(why, 5000);
  return ok;
}

/* ---- CHEATS (the game's menu > CHEATS): the app's own .cheats file for this ROM, in the same
 * <saves>/pokedaisy/cheats/<CRC32>.cheats the core reads. The codes are listed and flipped here, and ADD / EDIT
 * write the file back, so armGBA and the mGBA GBA core both pick the change up on the next game start. ---- */
#define CHEAT_MAX 64
#define CHEAT_NAME 64
#define CHEAT_CODE 2048
struct cheat_entry {
  char name[CHEAT_NAME], code[CHEAT_CODE], directive[24];
  bool on;
};
static struct cheat_entry cheats[CHEAT_MAX];
static int cheatCount, cheatCursor, cheatScroll;
static bool cheatFormEdit;
static char cheatFormName[CHEAT_NAME], cheatFormCode[CHEAT_CODE], cheatPath[PATH_MAX];
static int cheatFormField;
#ifdef PD_SWITCH
/* The console types each field on its own keyboard (SDL's text input has brought it down): the field to type next (0
 * the name, 1 the code, -1 none), and whether the code follows the name (an ADD / EDIT just opened). */
static int cheatFormType = -1;
static bool cheatFormBoth;
#endif
static void cheatsFormCancel(void);

static uint32_t rom_crc_file(const char *path) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return 0;
  uint32_t crc = 0xFFFFFFFFu;
  unsigned char buf[65536];
  size_t n;
  while ((n = fread(buf, 1, sizeof buf, f)) > 0)
    for (size_t i = 0; i < n; i++) {
      crc ^= buf[i];
      for (int b = 0; b < 8; b++)
        crc = (crc >> 1) ^ (0xEDB88320u & (0u - (crc & 1u)));
    }
  fclose(f);
  return ~crc;
}

static void cheat_dir(char *out, size_t len) {
  char root[PATH_MAX + 16];
  snprintf(root, sizeof root, "%s/pokedaisy", savesDir);
  pd_mkdir(root);
  snprintf(root, sizeof root, "%s/pokedaisy/cheats", savesDir);
  pd_mkdir(root);
  snprintf(out, len, "%s", root);
}

static void cheats_load(int gi) {
  cheatCount = cheatCursor = cheatScroll = 0;
  cheatPath[0] = 0;
  char dir[PATH_MAX + 32];
  cheat_dir(dir, sizeof dir);
  snprintf(cheatPath, sizeof cheatPath, "%s/%08x.cheats", dir, rom_crc_file(games[gi].path));
  FILE *f = fopen(cheatPath, "rb");
  if (!f)
    return;
  char line[2100], directive[24] = "";
  bool nextOff = false;
  struct cheat_entry *cur = NULL;
  while (fgets(line, sizeof line, f)) {
    size_t n = strlen(line);
    while (n && (line[n - 1] == '\n' || line[n - 1] == '\r'))
      line[--n] = 0;
    char *s = line;
    while (isspace((unsigned char)*s))
      s++;
    if (*s == '#') {
      if (cheatCount >= CHEAT_MAX)
        continue;
      cur = &cheats[cheatCount++];
      memset(cur, 0, sizeof *cur);
      cur->on = !nextOff;
      nextOff = false;
      snprintf(cur->name, sizeof cur->name, "%s", s + 1);
      char *p = cur->name;
      while (isspace((unsigned char)*p))
        p++;
      memmove(cur->name, p, strlen(p) + 1);
      snprintf(cur->directive, sizeof cur->directive, "%s", directive);
      directive[0] = 0;
    } else if (*s == '!') {
      char *d = s + 1;
      while (isspace((unsigned char)*d))
        d++;
      if (!strcasecmp(d, "disabled"))
        nextOff = true;
      else if (!strcasecmp(d, "reset")) {
        directive[0] = 0;
      } else {
        snprintf(directive, sizeof directive, "%s", d);
      }
    } else if (*s && cur) {
      size_t have = strlen(cur->code);
      if (have + strlen(s) + 2 < sizeof cur->code) {
        if (have)
          cur->code[have++] = '\n';
        strcpy(cur->code + have, s);
      }
    }
  }
  fclose(f);
}

static bool cheats_save(void) {
  if (!cheatPath[0])
    return false;
  char temp[PATH_MAX + 8];
  snprintf(temp, sizeof temp, "%s.tmp", cheatPath);
  FILE *f = fopen(temp, "wb");
  if (!f)
    return false;
  bool ok = true;
  for (int i = 0; i < cheatCount; i++) {
    const struct cheat_entry *e = &cheats[i];
    if (!e->on)
      ok = fprintf(f, "!disabled\n") > 0 && ok;
    if (e->directive[0])
      ok = fprintf(f, "!%s\n", e->directive) > 0 && ok;
    ok = fprintf(f, "# %s\n%s\n", e->name[0] ? e->name : "CHEAT", e->code) > 0 && ok;
  }
  ok = fclose(f) == 0 && ok;
  if (!ok || pd_rename(temp, cheatPath) != 0) { // pd_rename: Windows' rename won't replace the file
    remove(temp);
    return false;
  }
  return true;
}

static void cheats_open(int gi) {
  cheats_load(gi);
  cheatsOpen = true;
  cheatFormOpen = false;
  cheatCursor = cheatCount ? 0 : -1; // no codes yet: the cursor starts on the master switch
  cheatScroll = 0;
}

static void cheats_begin_add(void) {
  if (cheatCount >= CHEAT_MAX) {
    say("No room for more cheats");
    return;
  }
  cheatFormOpen = true;
  cheatFormEdit = false;
  cheatFormField = 0;
  cheatFormName[0] = cheatFormCode[0] = 0;
#ifdef PD_SWITCH
  cheatFormType = 0;
  cheatFormBoth = true;
#else
  SDL_StartTextInput();
#endif
}

static void cheats_begin_edit(void) {
  if (cheatCursor < 0 || cheatCursor >= cheatCount)
    return;
  cheatFormOpen = true;
  cheatFormEdit = true;
  cheatFormField = 0;
  snprintf(cheatFormName, sizeof cheatFormName, "%s", cheats[cheatCursor].name);
  snprintf(cheatFormCode, sizeof cheatFormCode, "%s", cheats[cheatCursor].code);
#ifdef PD_SWITCH
  cheatFormType = 0;
  cheatFormBoth = true;
#else
  SDL_StartTextInput();
#endif
}

static void cheats_form_done(void) {
  if (!cheatFormCode[0]) {
    say("A cheat needs a code");
    return;
  }
  struct cheat_entry *e;
  if (cheatFormEdit)
    e = &cheats[cheatCursor];
  else {
    e = &cheats[cheatCount++];
    memset(e, 0, sizeof *e);
    e->on = true;
  }
  snprintf(e->name, sizeof e->name, "%s", cheatFormName[0] ? cheatFormName : "CHEAT");
  snprintf(e->code, sizeof e->code, "%s", cheatFormCode);
  cheatsFormCancel();
  if (!cheats_save())
    say("Couldn't write the cheat file");
}

static void cheatsFormCancel(void) {
  cheatFormOpen = false;
#ifdef PD_SWITCH
  cheatFormType = -1;
#else
  SDL_StopTextInput();
#endif
}

static void cheats_remove(void) {
  if (cheatCursor < 0 || cheatCursor >= cheatCount)
    return;
  memmove(&cheats[cheatCursor], &cheats[cheatCursor + 1], (size_t)(cheatCount - cheatCursor - 1) * sizeof cheats[0]);
  cheatCount--;
  if (cheatCursor >= cheatCount)
    cheatCursor = cheatCount - 1;
  if (!cheats_save())
    say("Couldn't write the cheat file");
}

/* IMPORT SAVE: the host's native picker, then a confirmation when the game already has a save. */
static void import_pick(void) {
  if (!host || !host->pickSave) {
    say("Save import isn't available here");
    return;
  }
  const char *src = host->pickSave("IMPORT SAVE");
  if (!src || !*src || selected < 0 || selected >= shownCount)
    return;
  struct stat st;
  if (stat(src, &st) || !S_ISREG(st.st_mode) || st.st_size <= 0 || st.st_size > 1024 * 1024) {
    say("Can't read that save");
    return;
  }
  snprintf(importSrc, sizeof importSrc, "%s", src);
  importGame = shown[selected];
  char dst[PATH_MAX];
  tool_save_path(games[importGame].path, dst, sizeof dst);
  save_seen(dst); // the save the player is asked about (or that there's none): what import_write checks it's still
  if (!stat(dst, &st)) {
    menuCursor = 0;
    importAsk = true;
    return;
  }
  import_write(importSrc, importGame);
}


/* The game's B menu (PLAY / FAVORITE / CHEATS / IMPORT SAVE / INFO / HIDE / ADD TO DESKTOP / CANCEL): A, or a click on its row. */
static const char *const SORT_NAMES[S_COUNT] = {"NAME", "LAST PLAYED", "DATE ADDED"};
static void sort_choose(int v) {
  sortOpen = false;
  if (v < 0 || v >= S_COUNT)
    return;
  sortBy = v;
  say(v == S_NAME ? "Sorted by name" : v == S_RECENT ? "Sorted by last played" : "Sorted by date added");
  relist();
  state_save();
}

/* ---- ADD TO DESKTOP (a Linux desktop only): a desktop entry that starts the game ----
 * ~/.local/share/applications/pokedaisy-<file>.desktop (XDG_DATA_HOME's when set): the game in the desktop's app menu,
 * started straight away by this program; Steam's "Add a Non-Steam Game" lists such entries too (the Steam Deck's desktop
 * mode). Offered where a desktop runs (XDG_CURRENT_DESKTOP set, not gamescope), never on Windows or the Switch. */
static char exePath[PATH_MAX];
void library_set_exe(const char *path) { snprintf(exePath, sizeof exePath, "%s", path ? path : ""); }

static bool desktop_entries(void) {
#if defined(_WIN32) || defined(PD_SWITCH)
  return false;
#else
  const char *d = getenv("XDG_CURRENT_DESKTOP");
  return exePath[0] && d && *d && !strstr(d, "gamescope") && getenv("HOME");
#endif
}

/* The game menu's rows: PLAY, FAVORITE, CHEATS, IMPORT SAVE, INFO, HIDE, [ADD TO DESKTOP], CANCEL. */
static int menu_rows(void) { return desktop_entries() ? 8 : 7; }

/* A desktop entry's Exec argument, quoted: ", `, $ and \ escaped (the spec's rules). */
static void exec_quote(FILE *f, const char *s) {
  fputc('"', f);
  for (; *s; s++) {
    // The quoting rule's backslash, then the string rule's doubling of it: \\" for a quote, \\\\ for a backslash.
    if (*s == '\\')
      fputs("\\\\\\\\", f);
    else {
      if (*s == '"' || *s == '`' || *s == '$')
        fputs("\\\\", f);
      fputc(*s, f);
    }
  }
  fputc('"', f);
}

static void desktop_entry(const struct game *g) {
  char dir[PATH_MAX], file[PATH_MAX + 300];
  const char *data = getenv("XDG_DATA_HOME");
  if (data && *data)
    snprintf(dir, sizeof dir, "%s/applications", data);
  else
    snprintf(dir, sizeof dir, "%s/.local/share/applications", getenv("HOME"));
  // ~/.local/share exists on any desktop; applications/ may not yet.
  pd_mkdir(dir);
  char name[256];
  size_t n = 0;
  for (const char *s = g->file; *s && n + 1 < sizeof name; s++)
    name[n++] = (isalnum((unsigned char)*s) || *s == '-' || *s == '_') ? *s : '-';
  name[n] = 0;
  snprintf(file, sizeof file, "%s/pokedaisy-%s.desktop", dir, name);
  FILE *f = fopen(file, "w");
  if (!f) {
    say("Couldn't write the shortcut");
    return;
  }
  fprintf(f, "[Desktop Entry]\nType=Application\nName=%s\nComment=PokeDaisy\nExec=", g->title);
  exec_quote(f, exePath);
  fputc(' ', f);
  exec_quote(f, g->path);
  fprintf(f, "\nTerminal=false\nCategories=Game;\n");
  if (g->coverPath[0])
    fprintf(f, "Icon=%s\n", g->coverPath);
  fclose(f);
  say("Added to your desktop's app menu");
}

static char infoSave[PATH_MAX * 2];
static void info_open(const struct game *g) {
  if (!save_path(g, infoSave, sizeof infoSave))
    infoSave[0] = 0;
  infoOpen = true;
}

static void menu_choose(void) {
  if (selected < 0 || selected >= shownCount) {
    menuOpen = false;
    return;
  }
  struct game *g = &games[shown[selected]];
  const bool desktop = desktop_entries();
  switch (menuCursor) {
  case 0:
    play();
    break;
  case 1:
    g->fav = !g->fav;
    g->favSet = true;
    state_save();
    relist();
    break;
  case 2:
    menuOpen = false;
    cheats_open(shown[selected]);
    return;
  case 3:
    import_pick();
    break;
  case 4:
    info_open(g);
    break;
  case 5:
    g->hidden = true; // the app's HIDE: SETTINGS > HIDDEN GAMES brings it back
    state_save();
    relist();
    say("Hidden: SETTINGS > HIDDEN GAMES shows it again");
    break;
  case 6:
    if (desktop)
      desktop_entry(g);
    break;
  default:
    break; // CANCEL
  }
  menuOpen = false;
}

static void move_games(unsigned down) {
  int cols = grid ? columns : 1;
  if (!shownCount) {
    if (down & LIB_UP)
      focus = F_PILLS;
    if (down & LIB_LEFT)
      focus = F_RAIL;
    return;
  }
  if (down & LIB_UP) {
    if (selected - cols >= 0)
      selected -= cols;
    else
      focus = F_PILLS;
  }
  if (down & LIB_DOWN) {
    if (selected + cols < shownCount)
      selected += cols;
    else if (selected / cols < (shownCount - 1) / cols)
      selected = shownCount - 1; // a short last row: its last game
    else if (selected != shownCount - 1 && cols > 1 && (shownCount - 1) / cols == selected / cols)
      selected = shownCount - 1;
  }
  if (down & LIB_LEFT) {
    if (grid && selected % cols)
      selected--;
    else
      focus = F_RAIL, railCursor = P_GAMES;
  }
  if ((down & LIB_RIGHT) && grid && selected % cols < cols - 1 && selected + 1 < shownCount)
    selected++;
}

static void cheat_form_append(const char *utf8) {
  char *dst = cheatFormField == 0 ? cheatFormName : cheatFormCode;
  size_t cap = cheatFormField == 0 ? sizeof cheatFormName : sizeof cheatFormCode;
  size_t n = strlen(dst);
  for (const unsigned char *p = (const unsigned char *)utf8; *p && n + 1 < cap; p++) {
    if (*p < 0x20 || *p == 0x7F)
      continue;
    dst[n++] = (char)*p;
  }
  dst[n] = 0;
}

static void search_close(void) {
  searchOpen = false;
  query[0] = 0;
  relist();
}

static void seasonal_finish(bool wear) {
  const time_t now = time(NULL);
  for (int i = 0; i < pd_theme_count; i++) {
    if (pd_themes[i].id != seasonalTheme) continue;
    snprintf(seasonalShown, sizeof seasonalShown, "%d", pd_theme_season_key(&pd_themes[i], now));
    if (wear) {
      const struct pd_theme *old = pd_theme_current(&settings);
      if (old && !old->seasonal) settings.themeBefore = old->id;
      settings.theme = seasonalTheme;
      look_save();
    }
    break;
  }
  seasonalAsk = false;
  state_save();
}

void library_keys(unsigned down) {
  if (!down)
    return;
  if (licensesOpen) {
    // A line with UP / DOWN, a page with LEFT / RIGHT, the previous / next licence with L / R; draw_licenses keeps it
    // in the text.
    const int pageLines = licenses_page_lines();
    if (down & LIB_UP)
      licensesTop--;
    if (down & LIB_DOWN)
      licensesTop++;
    if (down & LIB_LEFT)
      licensesTop -= pageLines;
    if (down & LIB_RIGHT)
      licensesTop += pageLines;
    if (down & (LIB_L | LIB_R))
      licensesTop = licenses_section(licensesTop, down & LIB_R ? 1 : -1);
    if (down & (LIB_A | LIB_B | LIB_START | LIB_MENU))
      licensesOpen = false;
    return;
  }
  if (patchStage != PS_NONE) {
    patch_keys(down);
    return;
  }
  if (linkStage) {
    link_keys(down);
    return;
  }
  if (collectionOpen) {
    collection_keys(down);
    return;
  }
  if (dsStage) {
    ds_keys(down);
    return;
  }
  if (toolOpen) {
    if (down & (LIB_START | LIB_MENU)) {
      tools_close();
      return;
    }
    if (down & LIB_B && !lib_saves_busy(&toolLib)) {
      tools_close();
      return;
    }
    lib_saves_keys(&toolLib, down);
    return;
  }
#ifdef PD_RETROACHIEVEMENTS
  if (raPrompt)
    return; // text input owns the keys; Enter / Esc and the prompt's buttons do the rest
#endif
  if (cheatFormOpen) {
    if (down & (LIB_LEFT | LIB_RIGHT | LIB_UP | LIB_DOWN))
      cheatFormField ^= 1;
#ifdef PD_SWITCH
    if (down & LIB_A) { // the picked field, on the console's keyboard
      cheatFormType = cheatFormField;
      cheatFormBoth = false;
    } else if (down & LIB_START)
#else
    if (down & (LIB_A | LIB_START))
#endif
      cheats_form_done();
    if (down & (LIB_B | LIB_MENU))
      cheatsFormCancel();
    return;
  }
  if (cheatsOpen) {
    if (down & LIB_UP) {
      if (cheatCursor > 0)
        cheatCursor--;
    }
    if (down & LIB_DOWN) {
      if (cheatCursor + 1 < cheatCount)
        cheatCursor++;
    }
    if (down & LIB_A && cheatCursor < cheatCount) {
      cheats[cheatCursor].on = !cheats[cheatCursor].on;
      if (!cheats_save())
        say("Couldn't write the cheat file");
    }
    if (down & LIB_X)
      cheats_begin_edit();
    if (down & LIB_Y)
      cheats_begin_add();
    if (down & LIB_SELECT)
      cheats_remove();
    if (down & (LIB_B | LIB_START | LIB_MENU)) {
      cheatsOpen = false;
      SDL_StopTextInput();
    }
    return;
  }
  if (importAsk) {
    if (down & (LIB_UP | LIB_DOWN | LIB_LEFT | LIB_RIGHT))
      menuCursor ^= 1;
    if (down & LIB_A) {
      if (menuCursor == 0)
        import_write(importSrc, importGame);
      importAsk = false;
    }
    if (down & (LIB_B | LIB_START | LIB_MENU))
      importAsk = false;
    return;
  }
  // The controller while SEARCH's field is open (a keyboard or Steam's on-screen one types): A is done (what it found
  // stays), B clears it, START plays the game under the cursor, the D-pad still walks the games it found.
  if (searchOpen) {
    if (down & (LIB_A | LIB_Y | LIB_L | LIB_R)) {
      searchOpen = false;
      focus = F_GAMES;
      return;
    }
    if (down & (LIB_B | LIB_MENU)) {
      search_close();
      return;
    }
    if (down & LIB_START) {
      if (shownCount)
        play();
      return;
    }
  } else if (page == P_GAMES && (down & LIB_SELECT)) {
    searchOpen = true; // SELECT opens SEARCH (as its header button does)
    focus = F_GAMES;
    return;
  }
  if (seasonalAsk) {
    if (down & (LIB_LEFT | LIB_RIGHT | LIB_UP | LIB_DOWN))
      menuCursor ^= 1;
    if (down & LIB_A)
      seasonal_finish(menuCursor == 0);
    if (down & (LIB_B | LIB_START | LIB_MENU))
      seasonal_finish(false);
    return;
  }
  if (bugAsk) {
    if (down & (LIB_LEFT | LIB_RIGHT | LIB_UP | LIB_DOWN))
      menuCursor ^= 1;
    if (down & LIB_A)
      bug_answer(menuCursor == 0);
    else if (down & (LIB_B | LIB_START | LIB_MENU))
      bug_answer(false);
    return;
  }
  if (closeAsk) {
    if (down & (LIB_LEFT | LIB_RIGHT | LIB_UP | LIB_DOWN))
      menuCursor ^= 1;
    if (down & LIB_A) {
      if (menuCursor == 0)
        quit = true;
      closeAsk = false;
    }
    if (down & (LIB_B | LIB_START | LIB_MENU))
      closeAsk = false;
    return;
  }
  if (infoOpen) {
    if (down & (LIB_A | LIB_B | LIB_START | LIB_MENU))
      infoOpen = false;
    return;
  }
  if (sortOpen) {
    if (down & LIB_UP)
      menuCursor = (menuCursor + S_COUNT - 1) % S_COUNT;
    if (down & LIB_DOWN)
      menuCursor = (menuCursor + 1) % S_COUNT;
    if (down & LIB_A)
      sort_choose(menuCursor);
    if (down & (LIB_B | LIB_START))
      sortOpen = false;
    return;
  }
  if (menuOpen) {
    if (down & LIB_UP)
      menuCursor = (menuCursor + menu_rows() - 1) % menu_rows();
    if (down & LIB_DOWN)
      menuCursor = (menuCursor + 1) % menu_rows();
    if (down & LIB_A)
      menu_choose();
    if (down & (LIB_B | LIB_START))
      menuOpen = false;
    return;
  }
  if (down & (LIB_START | LIB_MENU)) {
    closeAsk = true;
    menuCursor = 1;
    return;
  }
  if (focus == F_RAIL) {
    if (down & LIB_UP)
      railCursor = (railCursor + P_COUNT - 1) % P_COUNT;
    if (down & LIB_DOWN)
      railCursor = (railCursor + 1) % P_COUNT;
    if (down & (LIB_A | LIB_RIGHT)) {
      page = railCursor;
      focus = F_GAMES;
#ifdef PD_RETROACHIEVEMENTS
      if (page == P_RETRO)
        ra_page_enter();
#endif
    }
    if ((down & LIB_B) && page != P_GAMES)
      page = P_GAMES, railCursor = P_GAMES;
    return;
  }
#ifdef PD_RETROACHIEVEMENTS
  if (page == P_RETRO) {
    if (down & LIB_UP)
      pd_menu_move(&raPageMenu, -1);
    if (down & LIB_DOWN)
      pd_menu_move(&raPageMenu, 1);
    if (down & (LIB_A | LIB_RIGHT))
      ra_page_choose();
    if (down & LIB_LEFT)
      focus = F_RAIL, railCursor = P_RETRO;
    if (down & LIB_B)
      page = P_GAMES, focus = F_GAMES;
    return;
  }
#endif
  if (page == P_SETTINGS) {
    int n = settings_rows();
    if (down & LIB_UP)
      settingsCursor = (settingsCursor + n - 1) % n;
    if (down & LIB_DOWN)
      settingsCursor = (settingsCursor + 1) % n;
    if (down & (LIB_A | LIB_RIGHT))
      setting_step(settingsCursor, 1);
    if (down & LIB_LEFT)
      focus = F_RAIL, railCursor = P_SETTINGS;
    if (down & LIB_B)
      page = P_GAMES, focus = F_GAMES;
    return;
  }
  if (page == P_TOOLS) {
    if (down & LIB_UP)
      toolCursor = (toolCursor + TOOL_COUNT - 1) % TOOL_COUNT;
    if (down & LIB_DOWN)
      toolCursor = (toolCursor + 1) % TOOL_COUNT;
    if (down & LIB_A) {
      if (toolCursor == 0)
        tools_open(PD_PAGE_EDITOR);
      else if (toolCursor == 1)
        tools_open(PD_PAGE_TRADE);
      else if (toolCursor == 2)
        patch_start();
      else if (toolCursor == 3)
        collection_open();
      else if (toolCursor == 4)
        ds_start(false);
      else if (toolCursor == 5)
        ds_start(true);
      else if (toolCursor == 6)
        link_start();
    }
    if (down & LIB_LEFT)
      focus = F_RAIL, railCursor = P_TOOLS;
    if (down & LIB_B)
      page = P_GAMES, focus = F_GAMES;
    return;
  }
  // GAMES.
  if (down & LIB_Y) {
    page = P_SETTINGS;
    settingsCursor = 0;
    return;
  }
  if (down & LIB_X) {
    grid = !grid;
    state_save();
  }
  if (down & LIB_L)
    step_view(-1);
  if (down & LIB_R)
    step_view(1);
  if (focus == F_HEADER) {
    if (down & LIB_LEFT) {
      if (headerCursor)
        headerCursor--;
      else
        focus = F_RAIL, railCursor = P_GAMES;
    }
    if ((down & LIB_RIGHT) && headerCursor < 2)
      headerCursor++;
    if (down & LIB_DOWN)
      focus = F_PILLS;
    if (down & LIB_A) {
      if (headerCursor == 0) {
        sortOpen = true; // three orders: a pick-list (the app's), never a cycle
        menuCursor = sortBy;
        relist();
      } else if (headerCursor == 1)
        searchOpen = true; // SEARCH: what's typed narrows the list (Steam's keyboard in Game Mode)
      else
        grid = !grid;
      state_save();
    }
    if (down & LIB_B)
      focus = F_GAMES;
    return;
  }
  if (focus == F_PILLS) {
    int vs[V_COUNT], n = visible_views(vs), at = 0;
    for (int i = 0; i < n; i++)
      if (vs[i] == view)
        at = i;
    if (down & LIB_LEFT) {
      if (at)
        step_view(-1);
      else
        focus = F_RAIL, railCursor = P_GAMES;
    }
    if ((down & LIB_RIGHT) && at < n - 1)
      step_view(1);
    if (down & LIB_UP)
      focus = F_HEADER;
    if (down & (LIB_DOWN | LIB_A | LIB_B))
      focus = F_GAMES;
    return;
  }
  move_games(down);
  if (shownCount && (down & LIB_A))
    play();
  if (shownCount && (down & LIB_B)) {
    menuOpen = true;
    menuCursor = 0;
  }
}

const char *library_picked(void) {
  const char *p = picked;
  picked = NULL;
  return p;
}

bool library_quit(void) { return quit; }

void library_played(const char *path) {
  time_t now = time(NULL);
  struct tm tm;
#ifdef _WIN32
  localtime_s(&tm, &now);
#else
  localtime_r(&now, &tm);
#endif
  unsigned long long stamp = (unsigned long long)(tm.tm_year + 1900) * 10000000000ull + (unsigned long long)(tm.tm_mon + 1) * 100000000ull +
                             (unsigned long long)tm.tm_mday * 1000000ull + (unsigned long long)tm.tm_hour * 10000ull +
                             (unsigned long long)tm.tm_min * 100ull + (unsigned long long)tm.tm_sec;
  for (int i = 0; i < gameCount; i++)
    if (!strcmp(games[i].path, path)) {
      games[i].played = stamp;
      check_saves(&games[i]);
    }
  // The game may have changed the look (the companion's DARK MODE / THEME).
  pd_settings_load(&settings, settingsFile);
  pd_look_apply(NULL, &settings);
  state_save();
  relist();
  for (int i = 0; i < shownCount; i++)
    if (!strcmp(games[shown[i]].path, path))
      selected = i;
}

/* ---- drawing ---- */

struct look { uint32_t back, stripe, text, shadow; };
static const struct look LOOKS[V_COUNT] = {
    {0x4A5670, 0x404B63, 0xFFFFFF, 0x1C2233}, {0xE0A010, 0xCC9008, 0xFFFFFF, 0x6E4A00},
    {0x2F7FD8, 0x2670C4, 0xFFFFFF, 0x0C315E}, {0x8A8A94, 0x7A7A84, 0xFFFFFF, 0x3A3A42},
    {0xF5C524, 0xE6B312, 0xFFFFFF, 0x8A5A00}, {0x6A35A8, 0x5A2A94, 0xFFFFFF, 0x24093F},
    {0x1FB8AA, 0x17A396, 0xFFFFFF, 0x0A4C46}, {0x453C8E, 0x383074, 0xFFFFFF, 0x120C34},
    {0xD9302E, 0xC22422, 0xFFFFFF, 0x5C0A0A},
};
static const char *const VIEW_NAMES[V_COUNT] = {"ALL", "FAVORITES", "RECENT", "GB", "GBC", "GBA", "DS", "GC", "HACKS"};
static const char *const PAGE_NAMES[P_COUNT] = {"GAMES", "TOOLS", "SETTINGS"
#ifdef PD_RETROACHIEVEMENTS
                                                , "RETRO"
#endif
};

static const char *const TOOLBOX_ROWS[] = {
    "................", ".....kkkkkk.....", "....kggggggk....", "....kgkkkkgk....", ".kkkkkkkkkkkkkk.", "khhhhhhhhhhhhhhk",
    "krrrrrrrrrrrrrrk", "krrrrrrrrrrrrrrk", "kddddddkkddddddk", "kkkkkkkyykkkkkkk", "krrrrrrkkrrrrrrk", "krrrrrrrrrrrrrrk",
    "krrrrrrrrrrrrrrk", "kddddddddddddddk", ".kkkkkkkkkkkkkk.", "................",
};
static const uint32_t TOOLBOX_COLORS[] = {0x303038, 0xA8A8B8, 0xFF9080, 0xE04040, 0xA02828, 0xF8D030};
static const struct pd_art TOOLBOX = {16, 16, TOOLBOX_ROWS, "kghrdy", TOOLBOX_COLORS};

#ifdef PD_RETROACHIEVEMENTS
// RETRO: a small trophy, our own 16 px drawing like the toolbox.
static const char *const RA_ROWS[] = {
    "................", "..kkkkkkkkkkkk..", "..kyyyyyyyyyyk..", "..kkyyyyyyyykk..", "..kkyywwwwyykk..",
    "..kkyywwwwyykk..", "..kkyywwwwyykk..", "...kyyyyyyyyk...", "....kyyyyyyk....", ".....kyyyyk.....",
    "......kyyk......", ".....kyyyyk.....", "....kkkkkkkkk...", "...kdddddddddk..", "...kkkkkkkkkk...", "................",
};
static const uint32_t RA_COLORS[] = {0x303038, 0xF8C838, 0xFFF3B0, 0xA07018};
static const struct pd_art RA_ICON = {16, 16, RA_ROWS, "kywd", RA_COLORS};
#endif

static const char *const SAVE_ROWS[] = {"1111111..", "1.1111.1.", "1.1111.11", "1.......1", "1.11111.1",
                                        "1.1...1.1", "1.11111.1", "111111111"};
static const struct pd_mono SAVE_ICON = {9, 8, SAVE_ROWS};
static const char *const SORT_ROWS[] = {"111111111", ".........", "1111111..", ".........", "11111....", ".........", "111......"};
static const struct pd_mono SORT_ICON = {9, 7, SORT_ROWS};
static const char *const GRID_ROWS[] = {"111.111", "111.111", "111.111", ".......", "111.111", "111.111", "111.111"};
static const struct pd_mono GRID_ICON = {7, 7, GRID_ROWS};
static const char *const LIST_ROWS[] = {"1.11111", ".......", "1.11111", ".......", "1.11111", ".......", "1.11111"};
static const struct pd_mono LIST_ICON = {7, 7, LIST_ROWS};

static void mono(struct pd_canvas *c, const struct pd_mono *m, int x, int y, int scale, uint32_t color) {
  for (int r = 0; r < m->h; r++)
    for (int k = 0; k < m->w && m->rows[r][k]; k++)
      if (m->rows[r][k] != '.')
        pd_fill(c, x + k * scale, y + r * scale, scale, scale, color);
}

/* D-pad focus: a ring flush inside the element's own outline (the app's gbaFocusRing), two pixels of orange. */
static void ring(struct pd_canvas *c, int x, int y, int w, int h) {
  pd_fill(c, x + 2, y, w - 4, 2, FOCUS_RING);
  pd_fill(c, x + 2, y + h - 2, w - 4, 2, FOCUS_RING);
  pd_fill(c, x, y + 2, 2, h - 4, FOCUS_RING);
  pd_fill(c, x + w - 2, y + 2, 2, h - 4, FOCUS_RING);
  pd_fill(c, x + 1, y + 1, 2, 2, FOCUS_RING);
  pd_fill(c, x + w - 3, y + 1, 2, 2, FOCUS_RING);
  pd_fill(c, x + 1, y + h - 3, 2, 2, FOCUS_RING);
  pd_fill(c, x + w - 3, y + h - 3, 2, 2, FOCUS_RING);
}

/* The PokéDaisy page (the app's DaisyBackdrop, still): soft blobs and a dot grid; kept per size and light / dark. */
static uint32_t *pagePx;
static int pageW, pageH, pageDark = -1;
static void backdrop(struct pd_canvas *c) {
  if (!pagePx || pageW != c->w || pageH != c->h || pageDark != pd_dark) {
    free(pagePx);
    pagePx = malloc((size_t)c->w * c->h * 4);
    pageW = c->w;
    pageH = c->h;
    pageDark = pd_dark;
    static const struct { int x, y, yw, r; uint32_t day, night; } BLOBS[3] = {
        {11, 0, 9, 23, 0xFFD2CC, 0x6A2F45}, {90, 18, 20, 20, 0xFFF0B0, 0x6A4418}, {45, 100, 5, 25, 0xD6E2FF, 0x233A7A}};
    int big = c->w > c->h ? c->w : c->h;
    for (int y = 0; pagePx && y < c->h; y++)
      for (int x = 0; x < c->w; x++) {
        uint32_t col = pd_dark ? 0x12141C : 0xF7F6FB;
        for (int i = 0; i < 3; i++) {
          int bx = BLOBS[i].x * c->w / 100, by = BLOBS[i].y * c->h / 100 + BLOBS[i].yw * big / 100;
          int r = BLOBS[i].r * big / 100, reach = 2 * r, dx = x - bx, dy = y - by;
          long d2 = (long)dx * dx + (long)dy * dy;
          if (d2 >= (long)reach * reach)
            continue;
          int k = 140;
          if (d2 > (long)r * r) {
            int d = 0;
            while ((long)(d + 1) * (d + 1) <= d2)
              d++;
            k = 140 * (reach - d) / (reach - r);
          }
          col = pd_mix(col, pd_dark ? BLOBS[i].night : BLOBS[i].day, k);
        }
        if (x % 12 == 0 && y % 12 == 0)
          col = pd_mix(col, pd_dark ? 0xFFFFFF : 0x1D1B26, pd_dark ? 16 : 23);
        pagePx[(size_t)y * c->w + x] = col;
      }
  }
  if (pagePx)
    memcpy(c->px, pagePx, (size_t)c->w * c->h * 4);
}

static int rail_w(void) {
  int w = 0;
  for (int i = 0; i < P_COUNT; i++)
    if (pd_text_width(pd_tr(PAGE_NAMES[i])) > w)
      w = pd_text_width(pd_tr(PAGE_NAMES[i]));
  return w + 24 < 72 ? 72 : w + 24;
}

static void draw_rail(struct pd_canvas *c) {
  int rw = rail_w();
  // Docked to the screen's edge: its frame only on the side facing the page.
  pd_layered_box(c, -8, -8, rw + 8, c->h + 16, 3, pd_cur->list, pd_cur->listCount, PD_LIST_FILL);
  const struct pd_art *art[P_COUNT] = {&LIB_ICON_GAMES, &TOOLBOX, &LIB_ICON_SETTINGS
#ifdef PD_RETROACHIEVEMENTS
                                                                        , &RA_ICON
#endif
  };
  int ih = 56;
  for (int i = 0; i < P_COUNT; i++) {
    int x = 6, y = M + i * (ih + 6), w = rw - 14;
    bool on = page == i;
    if (on)
      pd_round_rect(c, x, y, w, ih, 3, PD_TITLE_FILL);
    ui_art_at(c, art[i], x + (w - 32) / 2, y + 5, 2);
    const char *name = pd_tr(PAGE_NAMES[i]);
    int tw = pd_text_width(name);
    pd_text(c, x + (w - tw) / 2, y + 36, name, on ? PD_VALUE : PD_LABEL, on ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
    if (focus == F_RAIL && railCursor == i)
      ring(c, x, y, w, ih);
    hit_add(x, y, w, ih, LIB_HIT_RAIL, i);
  }
}

static void draw_header(struct pd_canvas *c, int x, int w, const char *title, bool buttons) {
  int f;
  if (pd_style) {
    // The app's LibraryHeaderBar: a band docked to the screen's top and right edges, its frame only along the bottom and
    // the side facing the rail; the header's buttons as keys.
    const int bx = x - 3, bw = c->w - bx, bh = M + HEADER_H;
    pd_fill(c, bx, 0, bw, bh, pd_style->header[0].color);
    pd_fill(c, bx + 1, 0, bw - 1, bh - 1, pd_style->header[1].color);
    pd_fill(c, bx + 2, 0, bw - 2, bh - 2, pd_style->headerFill);
    f = 2;
  } else
    f = pd_title_box(c, x, M, w, HEADER_H, PD_TITLE_FILL);
  lib_draw_logo_24(c, x + f + 3, M + (HEADER_H - 24) / 2);
  pd_text(c, x + f + 32, pd_text_y(M, HEADER_H), pd_tr(title), PD_HEADER_TEXT, PD_HEADER_SHADOW);
  if (!buttons)
    return;
  // SEARCH's field, between the title and the buttons, while it's open or a search is on (the app's header search).
  if (searchOpen || *query) {
    const int fx = x + f + 32 + pd_text_width(pd_tr(title)) + 12, fr = x + w - f - 4 - 3 * 30 - 6;
    if (fr - fx > 60) {
      int lf = pd_list_box(c, fx, M + f + 2, fr - fx, HEADER_H - 2 * f - 4);
      int tx = fx + lf + 4, tw = fr - fx - 2 * lf - 8, ty = pd_text_y(M + f + 2, HEADER_H - 2 * f - 4);
      if (*query)
        pd_text_fit(c, tx, ty, tw - 6, query, PD_LABEL, PD_LABEL_SHADOW);
      else
        pd_text_fit(c, tx, ty, tw - 6, pd_tr("SEARCH"), PD_MUTED, PD_MUTED_SHADOW);
      if (searchOpen && (SDL_GetTicks() / 500) % 2 == 0) { // the caret
        int cx = tx + (*query ? pd_text_width(query) + 1 : 0);
        if (cx < tx + tw - 2)
          pd_fill(c, cx, ty + 3, 2, 12, PD_LABEL);
      }
      hit_add(fx, M + f + 2, fr - fx, HEADER_H - 2 * f - 4, LIB_HIT_SEARCH, 0);
    }
  }
  // SORT, SEARCH and GRID / LIST: the app's HeaderIcons, at the window's right end.
  for (int i = 0; i < 3; i++) {
    int bw = 26, bh = HEADER_H - 2 * f - 4, bx = x + w - f - 4 - (3 - i) * (bw + 4), by = M + f + 2;
    if (pd_style)
      pd_key(c, bx, by, bw, bh, &pd_style->button);
    else
      pd_layered_two_tone(c, bx, by, bw, bh, 3, pd_cur->chip, pd_cur->chipCount, pd_cur->tabIdleFill, 0);
    const struct pd_mono *icon = i == 0 ? &SORT_ICON : i == 1 ? &PD_ICON_SEARCH : grid ? &LIST_ICON : &GRID_ICON;
    const int sc = icon->w > 10 ? 1 : 2; // the 16-pixel search glass at 1x, the 7-pixel icons at 2x
    mono(c, icon, bx + (bw - icon->w * sc) / 2, by + (bh - icon->h * sc) / 2 - (pd_style ? 1 : 0), sc,
         pd_style ? pd_style->button.text : PD_LABEL);
    if ((focus == F_HEADER && headerCursor == i) || (i == 1 && searchOpen))
      ring(c, bx, by, bw, bh);
    hit_add(bx, by, bw, bh, i == 0 ? LIB_HIT_SORT : i == 1 ? LIB_HIT_SEARCH : LIB_HIT_GRID, 0);
  }
}

static int pill_width(int v) {
  char count[16];
  snprintf(count, sizeof count, "%d", counts[v]);
  return 16 + ((v == V_FAV || v == V_RECENT) ? 13 : 0) + pd_text_width(pd_tr(VIEW_NAMES[v])) + 5 + pd_text_width(count);
}

static void draw_pills(struct pd_canvas *c, int x, int y, int w) {
  int vs[V_COUNT], n = visible_views(vs), total = 0, at = 0;
  for (int i = 0; i < n; i++) {
    total += pill_width(vs[i]) + 6;
    if (vs[i] == view)
      at = i;
  }
  // Scrolled so the open pill shows (a narrow screen's row is wider than it).
  int shift = 0, left = 0;
  for (int i = 0; i < at; i++)
    left += pill_width(vs[i]) + 6;
  if (total > w && left + pill_width(view) > w)
    shift = left + pill_width(view) - w + 6;
  pd_clip(c, x, y - 2, w, PILL_H + 4);
  int px = x - shift;
  for (int i = 0; i < n; i++) {
    int v = vs[i], pw = pill_width(v);
    const struct look *k = &LOOKS[v];
    bool on = v == view;
    if (on) {
      struct pd_layer edge = {k->shadow, 2};
      pd_layered_box(c, px, y, pw, PILL_H, 5, &edge, 1, k->back);
      for (int sy = y + 2; sy < y + PILL_H - 2; sy += 2)
        for (int sx = px + 2; sx < px + pw - 2; sx += 2)
          if (((sx - px) / 2 + (sy - y) / 2) % 4 < 1)
            pd_fill(c, sx, sy, 2, 2, k->stripe);
    } else {
      struct pd_layer edge = {k->back, 3};
      pd_layered_box(c, px, y, pw, PILL_H, 5, &edge, 1, PD_TITLE_FILL);
    }
    uint32_t text = on ? 0xFFFFFF : pd_dark ? PD_TITLE_TEXT : k->shadow, shadow = on ? k->shadow : PD_TITLE_SHADOW;
    int tx = px + 8, ty = pd_text_y(y, PILL_H);
    if (v == V_FAV || v == V_RECENT) {
      mono(c, v == V_FAV ? &PD_ICON_STAR : &PD_ICON_CLOCK, tx, y + (PILL_H - 9) / 2, 1, on ? 0xFFFFFF : k->back);
      tx += 13;
    }
    tx += pd_text(c, tx, ty, pd_tr(VIEW_NAMES[v]), text, shadow) + 5;
    char count[16];
    snprintf(count, sizeof count, "%d", counts[v]);
    pd_text(c, tx, ty, count, pd_mix(text, on ? k->back : PD_TITLE_FILL, 77), PD_NO_SHADOW);
    if (focus == F_PILLS && on)
      ring(c, px, y, pw, PILL_H);
    hit_add_clipped(px, y, pw, PILL_H, x, y - 2, w, PILL_H + 4, LIB_HIT_PILL, v);
    px += pw + 6;
  }
  pd_unclip(c);
}

/* A game with no cover: the app's CategoryArt, its kind's initials (GB, GBC, GBA, NDS, HACK) in a 3 x 5 pixel font over
 * diagonal stripes in the kind's colours, on one grid of whole pixels. */
static const char *glyph(char ch) {
  switch (ch) {
  case 'A': return "010101111101101";
  case 'B': return "110101110101110";
  case 'C': return "011100100100011";
  case 'D': return "110101101101110";
  case 'G': return "011100101101011";
  case 'H': return "101101111101101";
  case 'K': return "101101110101101";
  case 'S': return "011100010001110";
  default: return "000000000000000";
  }
}

static void category_art(struct pd_canvas *c, const struct game *g, int x, int y, int s) {
  int v = g->hack ? V_HACKS
          : g->console == C_GB ? V_GB
          : g->console == C_GBC ? V_GBC
          : g->console == C_GBA ? V_GBA
          : g->console == C_GC ? V_GC
                               : V_DS;
  const char *label = g->hack ? "HACK"
                      : g->console == C_GB ? "GB"
                      : g->console == C_GBC ? "GBC"
                      : g->console == C_GBA ? "GBA"
                      : g->console == C_GC ? "GC"
                                           : "NDS";
  const struct look *k = &LOOKS[v];
  enum { GRID = 18 };
  int cell = s / GRID > 0 ? s / GRID : 1, left = x + (s - cell * GRID) / 2, top = y + (s - cell * GRID) / 2;
  pd_fill(c, x, y, s, s, k->back);
  for (int gy = 0; gy * cell < s; gy++)
    for (int gx = 0; gx * cell < s; gx++)
      if ((gx + gy) % 4 < 1)
        pd_fill(c, x + gx * cell, y + gy * cell, cell, cell, k->stripe);
  int width = -1;
  for (const char *p = label; *p; p++)
    width += (*p == 'N' ? 4 : 3) + 1;
  for (int pass = 0; pass < 2; pass++) {
    int gx = (GRID - width) / 2, gy = (GRID - 5) / 2;
    for (const char *p = label; *p; p++) {
      static const char N[] = "10011101101110011001";
      int w = *p == 'N' ? 4 : 3;
      const char *rows = *p == 'N' ? N : glyph(*p);
      for (int r = 0; r < 5; r++)
        for (int col = 0; col < w; col++)
          if (rows[r * w + col] == '1')
            pd_fill(c, left + (gx + col) * cell, top + (gy + r + (pass ? 0 : 1)) * cell, cell, cell, pass ? k->text : k->shadow);
      gx += w + 1;
    }
  }
}

static struct lib_cover spots[64];
static int spotCount;

static void cover_well(struct pd_canvas *c, const struct game *g, int x, int y, int s, int clipY, int clipH) {
  struct pd_layer frame[2] = {{pd_cur->frameDark, 1}, {pd_cur->frameLight, 1}};
  pd_layered_box(c, x, y, s, s, 3, frame, 2, pd_cur->imageWell);
  if (SDL_AtomicGet((SDL_atomic_t *)&g->coverState) == CS_READY && spotCount < 64) {
    SDL_MemoryBarrierAcquire();
    spots[spotCount++] = (struct lib_cover){x + 2, y + 2, s - 4, s - 4, contentX, clipY, contentW, clipH,
                                            (int)(g - games), g->serial, g->coverPx, COVER};
  } else {
    int y0 = y + 2 > clipY ? y + 2 : clipY, y1 = y + s - 2 < clipY + clipH ? y + s - 2 : clipY + clipH;
    if (y1 <= y0)
      return;
    pd_clip(c, x + 2, y0, s - 4, y1 - y0);
    category_art(c, g, x + 2, y + 2, s - 4);
    pd_clip(c, contentX - 4, clipY, contentW + 8, clipH);
  }
}

int ui_game_tag(struct pd_canvas *c, int x, int y, const char *text, uint32_t fill, uint32_t ink, int minW); // pd_ui_widgets.c

// NEW (the app's green tag): a game the list first had in the last 24 hours, not dated with the whole list.
static bool is_new(const struct game *g) {
  return g->added && !g->addedInitial && (long long)time(NULL) - g->added < 24 * 60 * 60;
}

static void title_line(struct pd_canvas *c, const struct game *g, int x, int y, int w) {
  int newW = is_new(g) ? ui_game_tag(NULL, 0, 0, pd_tr("NEW"), 0, 0, 0) + 3 : 0;
  int icons = (g->fav ? 13 : 0) + (g->hasSave ? 13 : 0) + newW;
  pd_text_fit(c, x, y, w - icons, g->title, PD_LABEL, PD_LABEL_SHADOW);
  int ix = x + w - icons;
  if (newW) {
    ui_game_tag(c, ix + 2, y + 2, pd_tr("NEW"), 0x38A048, 0xFFFFFF, 0);
    ix += newW;
  }
  if (g->fav) {
    mono(c, &PD_ICON_STAR, ix + 2, y + 4, 1, pd_cur->favorite);
    ix += 13;
  }
  if (g->hasSave)
    mono(c, &SAVE_ICON, ix + 2, y + 4, 1, PD_LABEL);
}

static void draw_games(struct pd_canvas *c) {
  if (!shownCount) {
    int f = pd_list_box(c, contentX, contentY, contentW, 44);
    pd_text_fit(c, contentX + f + 8, contentY + 14, contentW - 2 * f - 16,
                pd_tr(*query ? "No games found." : gameCount ? "No games in this view yet." : "No Pokemon games found. Put them in roms/ beside PokeDaisy."),
                PD_LABEL, PD_LABEL_SHADOW);
    return;
  }
  pd_clip(c, contentX - 4, contentY, contentW + 8, contentH);
  if (grid) {
    columns = (contentW + GAP) / (118 + GAP);
    if (columns < 2)
      columns = 2;
    int tw = (contentW - (columns - 1) * GAP) / columns, f = 3, cs = tw - 2 * (f + 3), th = 2 * f + 3 + cs + 3 + 18 + 1;
    int rowH = th + GAP, row = selected / columns;
    if (row * rowH < scroll)
      scroll = row * rowH;
    if (row * rowH + th > scroll + contentH)
      scroll = row * rowH + th - contentH;
    for (int i = 0; i < shownCount; i++) {
      int x = contentX + (i % columns) * (tw + GAP), y = contentY + (i / columns) * rowH - scroll;
      if (y + th < contentY || y > contentY + contentH)
        continue;
      const struct game *g = &games[shown[i]];
      bool cur = i == selected && focus == F_GAMES;
      pd_layered_box(c, x, y, tw, th, 3, pd_cur->list, pd_cur->listCount, cur ? PD_ROW_SELECTED : PD_LIST_FILL);
      cover_well(c, g, x + f + 3, y + f + 3, cs, contentY, contentH);
      title_line(c, g, x + f + 3, y + f + 3 + cs + 2, cs);
      if (cur)
        ring(c, x, y, tw, th);
      hit_add_clipped(x, y, tw, th, contentX - 4, contentY, contentW + 8, contentH, LIB_HIT_GAME, i);
    }
  } else {
    columns = 1;
    int rh = 46, rowH = rh + 6;
    if (selected * rowH < scroll)
      scroll = selected * rowH;
    if (selected * rowH + rh > scroll + contentH)
      scroll = selected * rowH + rh - contentH;
    for (int i = 0; i < shownCount; i++) {
      int y = contentY + i * rowH - scroll;
      if (y + rh < contentY || y > contentY + contentH)
        continue;
      const struct game *g = &games[shown[i]];
      bool cur = i == selected && focus == F_GAMES;
      pd_layered_box(c, contentX, y, contentW, rh, 3, pd_cur->list, pd_cur->listCount, cur ? PD_ROW_SELECTED : PD_LIST_FILL);
      cover_well(c, g, contentX + 6, y + 5, rh - 10, contentY, contentH);
      int tx = contentX + rh + 4;
      title_line(c, g, tx, y + 5, contentW - rh - 12);
      int v = g->console == C_GB ? V_GB
              : g->console == C_GBC ? V_GBC
              : g->console == C_GBA ? V_GBA
              : g->console == C_GC ? V_GC
                                   : V_DS;
      const char *tags[2] = {pd_tr(VIEW_NAMES[v]), g->hack ? pd_tr("HACK") : NULL};
      int lv[2] = {v, V_HACKS};
      for (int k = 0; k < 2 && tags[k]; k++) {
        int bw = pd_text_width(tags[k]) + 8;
        pd_round_rect(c, tx, y + 25, bw, 15, 3, LOOKS[lv[k]].back);
        pd_text(c, tx + 4, y + 23, tags[k], 0xFFFFFF, LOOKS[lv[k]].shadow);
        tx += bw + 4;
      }
      if (cur)
        ring(c, contentX, y, contentW, rh);
      hit_add_clipped(contentX, y, contentW, rh, contentX - 4, contentY, contentW + 8, contentH, LIB_HIT_GAME, i);
    }
  }
  pd_unclip(c);
}

static void draw_settings(struct pd_canvas *c) {
  int n = settings_rows(), rowH = 24, f = 4;
  int lines = 0;
  // Each group a title row over its rows.
  const char *last = NULL;
  int cursorLine = 0;
  for (int i = 0; i < n; i++) {
    if (!last || strcmp(last, setting_group(i)))
      lines++, last = setting_group(i);
    if (i == settingsCursor)
      cursorLine = lines;
    lines++;
  }
  int viewH = contentH - 2 * f;
  if (cursorLine * rowH < settingsScroll)
    settingsScroll = cursorLine * rowH - rowH;
  if ((cursorLine + 1) * rowH > settingsScroll + viewH)
    settingsScroll = (cursorLine + 1) * rowH - viewH;
  if (settingsScroll < 0)
    settingsScroll = 0;
  f = pd_list_box(c, contentX, contentY, contentW, contentH);
  pd_clip(c, contentX + f, contentY + f, contentW - 2 * f, contentH - 2 * f);
  int y = contentY + f - settingsScroll, parity = 0;
  last = NULL;
  for (int i = 0; i < n; i++) {
    if (!last || strcmp(last, setting_group(i))) {
      last = setting_group(i);
      if (pd_style) { // the style's section band, as the companion's SETTINGS
        pd_section_title(c, contentX + f + 4, y, contentW - 2 * f - 8, rowH, pd_tr(last));
      } else {
        pd_text(c, contentX + f + 8, pd_text_y(y, rowH), pd_tr(last), PD_MUTED, PD_MUTED_SHADOW);
        pd_fill(c, contentX + f + 8, y + rowH - 3, contentW - 2 * f - 16, 1, PD_DIVIDER);
      }
      y += rowH;
      parity = 0;
    }
    char label[48], value[48];
    setting_label(i, label, sizeof label, value, sizeof value);
    bool cur = i == settingsCursor && focus == F_GAMES;
    if (cur)
      pd_fill(c, contentX + f, y, contentW - 2 * f, rowH, PD_ROW_SELECTED);
    else if (pd_style && (parity & 1)) // striped rows
      pd_fill(c, contentX + f, y, contentW - 2 * f, rowH, pd_style->stripe);
    parity++;
    pd_text(c, contentX + f + 12, pd_text_y(y, rowH), pd_tr(label), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_right(c, contentX + contentW - f - 12, pd_text_y(y, rowH), pd_tr(value), PD_VALUE, PD_VALUE_SHADOW);
    hit_add_clipped(contentX + f, y, contentW - 2 * f, rowH, contentX + f, contentY + f, contentW - 2 * f, contentH - 2 * f,
                    LIB_HIT_SETTING, i);
    y += rowH;
  }
  pd_unclip(c);
}

#ifdef PD_RETROACHIEVEMENTS
static void draw_retro(struct pd_canvas *c) {
  ra_page_sync();
  int f = pd_list_box(c, contentX, contentY, contentW, contentH);
  int rowH = 24, rows = (contentH - 2 * f - 4) / rowH;
  if (rows < 1)
    rows = 1;
  int n = raPageMenu.count;
  if (raPageMenu.selected < raPageMenu.scroll)
    raPageMenu.scroll = raPageMenu.selected;
  if (raPageMenu.selected >= raPageMenu.scroll + rows)
    raPageMenu.scroll = raPageMenu.selected - rows + 1;
  if (raPageMenu.scroll < 0)
    raPageMenu.scroll = 0;
  pd_clip(c, contentX + f, contentY + f, contentW - 2 * f, contentH - 2 * f);
  if (!n) {
    pd_text(c, contentX + f + 8, contentY + f + 6, "No RetroAchievements information yet.", PD_LABEL, PD_LABEL_SHADOW);
  } else {
    for (int r = 0; r < rows; r++) {
      int i = raPageMenu.scroll + r;
      if (i >= n)
        break;
      int y = contentY + f + 2 + r * rowH;
      int action = pd_ra_menu_action(i);
      bool cur = i == raPageMenu.selected && focus == F_GAMES;
      if (cur)
        pd_fill(c, contentX + f, y, contentW - 2 * f, rowH, PD_ROW_SELECTED);
      uint32_t text = action == PD_RA_ROW_INFO ? PD_MUTED : PD_LABEL;
      uint32_t shadow = action == PD_RA_ROW_INFO ? PD_MUTED_SHADOW : PD_LABEL_SHADOW;
      int right = action == PD_RA_ROW_SIGN_IN || action == PD_RA_ROW_SIGN_OUT ? 42 : 12;
      pd_text_fit(c, contentX + f + 12, pd_text_y(y, rowH), contentW - 2 * f - right - 12, raRows[i], text, shadow);
      if (action == PD_RA_ROW_SIGN_IN || action == PD_RA_ROW_SIGN_OUT)
        pd_text_right(c, contentX + contentW - f - 12, pd_text_y(y, rowH), "OPEN", PD_VALUE, PD_VALUE_SHADOW);
      hit_add_clipped(contentX + f, y, contentW - 2 * f, rowH, contentX + f, contentY + f, contentW - 2 * f, contentH - 2 * f,
                      LIB_HIT_RA_ROW, i);
    }
  }
  if (n > rows) {
    int track = rows * rowH, th = track * rows / n, ty = track * raPageMenu.scroll / n;
    if (th < 6)
      th = 6;
    pd_fill(c, contentX + contentW - f - 4, contentY + f + 2 + ty, 2, th, PD_MUTED);
  }
  pd_unclip(c);
}
#else
static void draw_retro(struct pd_canvas *c) { (void)c; }
#endif

static void draw_tools(struct pd_canvas *c) {
  static const char *const NAMES[TOOL_COUNT] = {"SAVE EDITOR", "TRADE SAVES", "PATCH A ROM", "COLLECTION", "PAL PARK",
                                                "POKé TRANSFER", "LINK PLAY"};
  static const char *const BLURBS[TOOL_COUNT] = {
      "Party, PC boxes, bag, money and the Pokédex.", "Trade Pokémon between two of your saves.",
      "Pick a .bps, then its ROM, then where the patched copy goes.", "Every Pokémon across your GBA, Gen 4 and Gen 5 saves.",
      "Move GBA Pokémon into a Gen 4 save.", "Move Gen 4 Pokémon into a Gen 5 save.",
      "Play two to four GBA games linked by a cable."};
  const struct pd_art *art[TOOL_COUNT] = {&LIB_ICON_EDIT, &LIB_ICON_TRADE, &LIB_ICON_GAMES, &LIB_ICON_SETTINGS,
                                          &LIB_ICON_GAMES, &LIB_ICON_TRADE, &LIB_ICON_GAMES};
  const int n = TOOL_COUNT, h = 56, gap = 8, total = n * (h + gap) - gap;
  if (toolCursor < 0)
    toolCursor = 0;
  if (toolCursor >= n)
    toolCursor = n - 1;
  int viewH = contentH - 4;
  int cursorTop = toolCursor * (h + gap);
  if (cursorTop < toolScroll)
    toolScroll = cursorTop;
  if (cursorTop + h > toolScroll + viewH)
    toolScroll = cursorTop + h - viewH;
  if (toolScroll > total - viewH)
    toolScroll = total - viewH;
  if (toolScroll < 0)
    toolScroll = 0;
  pd_clip(c, contentX, contentY, contentW, contentH);
  for (int i = 0; i < n; i++) {
    int y = contentY + i * (h + gap) - toolScroll;
    if (y + h <= contentY || y >= contentY + contentH)
      continue;
    bool cur = focus == F_GAMES && toolCursor == i;
    // A card (ToolsPage's): the list window's frame in the style, the title window's without.
    int f = pd_style ? pd_layered_box(c, contentX, y, contentW, h, 3, pd_cur->list, pd_cur->listCount, cur ? PD_ROW_SELECTED : PD_LIST_FILL)
                     : pd_layered_box(c, contentX, y, contentW, h, 3, pd_cur->title, pd_cur->titleCount, cur ? PD_ROW_SELECTED : PD_TITLE_FILL);
    ui_art_at(c, art[i], contentX + f + 6, y + (h - 32) / 2, 2);
    pd_text(c, contentX + f + 48, y + f + 6, pd_tr(NAMES[i]), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, contentX + f + 48, y + f + 24, contentW - f * 2 - 56, pd_tr(BLURBS[i]), PD_MUTED, PD_MUTED_SHADOW);
    if (cur)
      ring(c, contentX, y, contentW, h);
    hit_add_clipped(contentX, y, contentW, h, contentX, contentY, contentW, contentH, LIB_HIT_TOOL, i);
  }
  pd_unclip(c);
  if (total > viewH) {
    int track = viewH, th = track * viewH / total, ty = track * toolScroll / total;
    if (th < 8)
      th = 8;
    pd_fill(c, contentX + contentW - 3, contentY + ty, 2, th, PD_MUTED);
  }
}

void library_draw(struct pd_canvas *c) {
  if (toolOpen) {
    tools_draw(c);
    return;
  }
  pd_look_apply(NULL, &settings);
  backdrop(c);
  spotCount = 0;
  libHitCount = 0;
  int rw = rail_w(), x = rw + M, w = c->w - x - M;
  draw_rail(c);
  contentX = x;
  contentW = w;
  if (page == P_GAMES) {
    draw_header(c, x, w, "POKéDAISY", true);
    int py = M + HEADER_H + GAP;
    draw_pills(c, x, py, w);
    contentY = py + PILL_H + GAP;
    contentH = c->h - contentY;
    draw_games(c);
  } else {
#ifdef PD_RETROACHIEVEMENTS
    const char *title = page == P_TOOLS ? "TOOLS" : page == P_SETTINGS ? "SETTINGS" : "RETROACHIEVEMENTS";
#else
    const char *title = page == P_TOOLS ? "TOOLS" : "SETTINGS";
#endif
    draw_header(c, x, w, title, false);
    contentY = M + HEADER_H + GAP;
    // The list ends above the floating button legend (28 tall, M from the bottom): its rows' values sit at the right
    // edge, where the legend covered the last ones.
    contentH = c->h - contentY - M - 28 - GAP;
    if (page == P_TOOLS)
      draw_tools(c);
#ifdef PD_RETROACHIEVEMENTS
    else if (page == P_RETRO)
      draw_retro(c);
#endif
    else
      draw_settings(c);
  }
  if (patchStage != PS_NONE)
    patch_draw(c);
  if (linkStage)
    link_draw(c);
  if (collectionOpen)
    collection_draw(c);
  if (dsStage)
    ds_draw(c);
}

int library_covers(struct lib_cover *out, int max) {
  int n = spotCount < max ? spotCount : max;
  memcpy(out, spots, (size_t)n * sizeof *out);
  return n;
}

static void face(struct pd_canvas *c, int x, int y, char letter) {
  // The legend's buttons in your device's colours (BUTTON COLORS): the app's, or green A, red B, blue X, yellow Y.
  static const uint32_t COLORS[2][4] = {{0xD83A3A, 0xE8B020, 0x3A6AD8, 0x30A050}, {0x30A050, 0xD83A3A, 0x3A6AD8, 0xE8B020}};
  int k = letter == 'A' ? 0 : letter == 'B' ? 1 : letter == 'X' ? 2 : 3;
  uint32_t col = COLORS[faceColors][k];
  pd_round_rect(c, x, y, 18, 18, 8, pd_mix(col, 0x000000, 70));
  pd_round_rect(c, x + 1, y + 1, 16, 16, 7, col);
  char s[2] = {letter, 0};
  pd_text(c, x + (18 - pd_text_width(s)) / 2, y - 1, s, 0xFFFFFF, pd_mix(col, 0x000000, 128));
}

static int window(struct pd_canvas *c, int x, int y, int w, int h, const char *title, const char *const *rows, int n, int cursor) {
  int f;
  if (pd_style && title) {
    // The style's pick-list: the title in a header band, the rows in a list window under it, where the callers' taps are.
    f = 0;
    for (int i = 0; i < pd_cur->titleCount; i++)
      f += pd_cur->title[i].width;
    int hf = pd_header_box(c, x, y, w, 26);
    pd_text_fit(c, x + hf + 6, pd_text_y(y, 26), w - 2 * hf - 12, title, PD_HEADER_TEXT, PD_HEADER_SHADOW);
    pd_list_box(c, x, y + 27, w, h - 27);
  } else
    f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
  int ry = y + f + 4;
  if (title) {
    if (!pd_style)
      pd_text_fit(c, x + f + 8, ry, w - 2 * f - 16, title, PD_VALUE, PD_VALUE_SHADOW);
    ry += 24;
  }
  for (int i = 0; i < n; i++) {
    if (i == cursor) {
      pd_fill(c, x + f + 2, ry, w - 2 * f - 4, 22, PD_ROW_SELECTED);
      pd_triangle(c, x + f + 6, ry + 6, 8, PD_RIGHT, PD_VALUE);
    }
    pd_text_fit(c, x + f + 18, pd_text_y(ry, 22), w - 2 * f - 26, pd_tr(rows[i]), PD_LABEL, PD_LABEL_SHADOW);
    ry += 24;
  }
  return f;
}

/* A game's INFO (the app's GameInfo, the parts the desktop knows): its file, folder, size, console, SHA-1 and save. */
static void draw_info(struct pd_canvas *c, const struct game *g) {
  char size[32], folder[PATH_MAX];
  if (g->size >= 1024 * 1024)
    snprintf(size, sizeof size, "%.1f MB", g->size / (1024.0 * 1024.0));
  else
    snprintf(size, sizeof size, "%ld KB", (g->size + 1023) / 1024);
  snprintf(folder, sizeof folder, "%s", g->path);
  char *slash = strrchr(folder, '/');
  if (slash)
    *slash = 0;
  static const char *const CONSOLES[] = {"GB", "GBC", "GBA", "DS", "GC"}; // by enum console
  const char *labels[6] = {"FILE", "FOLDER", "SIZE", "CONSOLE", "SHA-1", "SAVE"};
  const char *values[6] = {g->file, folder, size, CONSOLES[g->console], g->sha1Known ? g->sha1 : "...",
                           infoSave[0] ? infoSave : pd_tr("none yet")};
  int w = c->w - 80 > 520 ? 520 : c->w - 80, rowH = 22, h = 27 + 8 + 6 * rowH + 8;
  int x = (c->w - w) / 2, y = (c->h - h) / 2;
  int hf = pd_header_box(c, x, y, w, 26);
  pd_text_fit(c, x + hf + 6, pd_text_y(y, 26), w - 2 * hf - 12, g->title, PD_HEADER_TEXT, PD_HEADER_SHADOW);
  int lf = pd_list_box(c, x, y + 27, w, h - 27);
  int lw = 0;
  for (int i = 0; i < 6; i++)
    if (pd_text_width(pd_tr(labels[i])) > lw)
      lw = pd_text_width(pd_tr(labels[i]));
  for (int i = 0; i < 6; i++) {
    int ry = y + 27 + lf + 4 + i * rowH, vx = x + lf + 10 + lw + 12;
    if (i & 1)
      pd_fill(c, x + lf, ry, w - 2 * lf, rowH, pd_style ? pd_style->stripe : pd_mix(PD_LIST_FILL, PD_LABEL, 20));
    pd_text(c, x + lf + 10, pd_text_y(ry, rowH), pd_tr(labels[i]), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, vx, pd_text_y(ry, rowH), x + w - lf - 10 - vx, values[i], PD_VALUE, PD_VALUE_SHADOW);
  }
}

/* ---- SETTINGS > LICENSES: the text (licenses.h) word-wrapped to the window, kept until the width changes ---- */
static char **licLines;
static int licCount, licWidth, licPageLines = 10, licensesMidY;
static int licenses_page_lines(void) { return licPageLines > 2 ? licPageLines - 1 : 1; }
/* The first line of the next (dir 1) or previous (dir -1) licence's title ("==== ... ====", licenses.cmake) from line
 * [from]: the top or the end when there's none. */
static int licenses_section(int from, int dir) {
  for (int i = from + dir; i >= 0 && i < licCount; i += dir)
    if (!strncmp(licLines[i], "==== ", 5))
      return i;
  return dir > 0 ? licCount : 0;
}
static void licenses_add(const char *s, size_t n) {
  if (!(licCount & 255)) {
    char **grown = realloc(licLines, (size_t)(licCount + 256) * sizeof *licLines);
    if (!grown)
      return;
    licLines = grown;
  }
  char *line = malloc(n + 1);
  if (!line)
    return;
  memcpy(line, s, n);
  line[n] = 0;
  licLines[licCount++] = line;
}
static bool licenses_fits(char *buf, size_t from, size_t to, int width) {
  char keep = buf[to];
  buf[to] = 0;
  int w = pd_text_width(buf + from);
  buf[to] = keep;
  return w <= width;
}
static void licenses_wrap(int width) {
  for (int i = 0; i < licCount; i++)
    free(licLines[i]);
  licCount = 0;
  licWidth = width;
  char buf[1024];
  for (const char *p = pd_licenses_text(); *p;) {
    // One line of the text, tabs as spaces, cut to the buffer (no licence has a line that long).
    size_t n = 0;
    for (; *p && *p != '\n'; p++)
      if (n < sizeof buf - 1)
        buf[n++] = *p == '\t' || *p == '\f' || *p == '\r' ? ' ' : *p;
    if (*p)
      p++;
    buf[n] = 0;
    // Greedy word wrap: the most whole words that fit; a word wider than the line alone is cut where it stops fitting.
    size_t at = 0;
    if (!n)
      licenses_add("", 0);
    while (at < n) {
      size_t best = at;
      for (size_t e = at; e < n;) {
        while (e < n && buf[e] == ' ')
          e++;
        while (e < n && buf[e] != ' ')
          e++;
        if (!licenses_fits(buf, at, e, width))
          break;
        best = e;
      }
      if (best == at) { // the first word alone is too wide
        best = at + 1;
        while (best < n && licenses_fits(buf, at, best + 1, width))
          best++;
        while (best < n && best > at + 1 && (buf[best] & 0xC0) == 0x80) // never inside a UTF-8 character
          best--;
      }
      licenses_add(buf + at, best - at);
      at = best;
      while (at < n && buf[at] == ' ')
        at++;
    }
  }
}
static void draw_licenses(struct pd_canvas *c) {
  const int lineH = 18;
  int w = c->w - 2 * M, h = c->h - 2 * M, x = M, y = M;
  int hf = pd_header_box(c, x, y, w, 26);
  pd_text(c, x + hf + 6, pd_text_y(y, 26), pd_tr("LICENSES"), PD_HEADER_TEXT, PD_HEADER_SHADOW);
  // B closes it, said as the legend says it (the legend itself is hidden while it's up).
  const char *close = pd_tr("CLOSE");
  int cw = pd_text_width(close);
  pd_text(c, x + w - hf - 6 - cw, pd_text_y(y, 26), close, PD_HEADER_TEXT, PD_HEADER_SHADOW);
  face(c, x + w - hf - 6 - cw - 22, y + (26 - 18) / 2, 'B');
  hit_add(x, y, w, 26, LIB_HIT_LICENSES, 0);
  int lf = pd_list_box(c, x, y + 27, w, h - 27);
  int tx = x + lf + 10, tw = w - 2 * lf - 20, ty = y + 27 + lf + 4, th = h - 27 - 2 * lf - 8;
  if (tw < 40 || th < lineH)
    return;
  if (tw != licWidth || !licCount)
    licenses_wrap(tw);
  licPageLines = th / lineH;
  licensesMidY = ty + th / 2;
  if (licensesTop > licCount - licPageLines)
    licensesTop = licCount - licPageLines;
  if (licensesTop < 0)
    licensesTop = 0;
  pd_clip(c, tx, ty, tw, th);
  for (int i = 0; i < licPageLines && licensesTop + i < licCount; i++)
    pd_text(c, tx, pd_text_y(ty + i * lineH, lineH), licLines[licensesTop + i], PD_LABEL, PD_LABEL_SHADOW);
  pd_unclip(c);
  // Where in the text: a thin bar along the right edge.
  if (licCount > licPageLines) {
    int barH = th * licPageLines / licCount, barY = ty + (th - barH) * licensesTop / (licCount - licPageLines);
    pd_fill(c, x + w - lf - 5, barY, 3, barH < 8 ? 8 : barH, PD_MUTED);
  }
}

bool library_dimmed(void) { return licensesOpen || menuOpen || closeAsk || bugAsk || sortOpen || infoOpen || importAsk || seasonalAsk || cheatsOpen || cheatFormOpen; }

void library_draw_top(struct pd_canvas *c, uint32_t clear) {
  pd_fill(c, 0, 0, c->w, c->h, clear);
  if (toolOpen)
    return;
  if (patchStage != PS_NONE)
    return;
  if (linkStage)
    return;
  if (collectionOpen)
    return;
  // The button legend, floating bottom right (the launcher's ButtonLegend).
  if (!licensesOpen && !menuOpen && !closeAsk && !bugAsk && !sortOpen && !infoOpen && !importAsk && !seasonalAsk && !cheatsOpen &&
      !cheatFormOpen) {
    static const char *const GAMES_LEGEND[][2] = {{"A", "OPEN"}, {"B", "OPTIONS"}, {"Y", "SETTINGS"}};
    static const char *const PAGE_LEGEND[][2] = {{"A", "CHOOSE"}, {"B", "BACK"}};
    bool gamesPage = page == P_GAMES;
    int n = gamesPage ? 3 : 2, w = 10;
    for (int i = 0; i < n; i++)
      w += 22 + pd_text_width(pd_tr(gamesPage ? GAMES_LEGEND[i][1] : PAGE_LEGEND[i][1])) + 10;
    int h = 28, x = c->w - M - w, y = c->h - M - h;
    int f = pd_style ? pd_list_box(c, x, y, w, h) : pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    int lx = x + f + 5;
    for (int i = 0; i < n; i++) {
      const char *k = gamesPage ? GAMES_LEGEND[i][0] : PAGE_LEGEND[i][0], *l = gamesPage ? GAMES_LEGEND[i][1] : PAGE_LEGEND[i][1];
      face(c, lx, y + (h - 18) / 2, k[0]);
      lx += 22;
      lx += pd_text(c, lx, pd_text_y(y, h), pd_tr(l), PD_LABEL, PD_LABEL_SHADOW) + 10;
    }
  }
  if (cheatsOpen) {
    int w = c->w - 2 * M, h = c->h - 2 * M, x = M, y = M;
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    char title[128];
    snprintf(title, sizeof title, "CHEATS: %s", selected < shownCount ? games[shown[selected]].title : "");
    pd_text_fit(c, x + f + 8, y + f + 4, w - 2 * f - 16, title, PD_VALUE, PD_VALUE_SHADOW);
    int top = y + f + 30, footer = 46, rowH = 22;
    int visible = (h - (top - y) - footer - 8) / rowH;
    if (visible < 1) visible = 1;
    if (cheatCursor < -1) cheatCursor = -1;
    if (cheatCursor >= cheatCount) cheatCursor = cheatCount - 1;
    int line = cheatCursor + 1; // the master switch is line 0
    if (line * rowH < cheatScroll) cheatScroll = line * rowH;
    if (line * rowH + rowH > cheatScroll + visible * rowH) cheatScroll = line * rowH + rowH - visible * rowH;
    if (cheatScroll < 0) cheatScroll = 0;
    for (int i = 0; i < visible; i++) {
      int n = i + cheatScroll / rowH;
      if (n > cheatCount) break;
      int ry = top + i * rowH;
      bool cur = n - 1 == cheatCursor;
      if (cur) pd_fill(c, x + f + 2, ry, w - 2 * f - 4, rowH - 2, PD_ROW_SELECTED);
      const char *label = n == 0 ? "ALL CHEATS" : (cheats[n - 1].name[0] ? cheats[n - 1].name : "CHEAT");
      bool on = n == 0 ? settings.cheats : cheats[n - 1].on;
      pd_text_fit(c, x + f + 10, pd_text_y(ry, rowH - 2), w - 2 * f - 80, label, PD_LABEL, PD_LABEL_SHADOW);
      pd_text(c, x + w - f - 46, pd_text_y(ry, rowH - 2), on ? "ON" : "OFF", on ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
      hit_add(x + f + 2, ry, w - 2 * f - 4, rowH - 2, LIB_HIT_CHEAT, n - 1);
    }
    if (!cheatCount)
      pd_text_fit(c, x + f + 10, top + rowH + 12, w - 2 * f - 20, "No cheats yet. Y adds a code.", PD_LABEL, PD_LABEL_SHADOW);
    pd_text(c, x + f + 10, y + h - f - 38, "A ON/OFF   X EDIT   Y ADD", PD_LABEL, PD_LABEL_SHADOW);
    pd_text(c, x + f + 10, y + h - f - 20, "SELECT REMOVE   B DONE", PD_LABEL, PD_LABEL_SHADOW);
  }
  if (cheatFormOpen) {
    int w = c->w - 2 * M, h = c->h - 2 * M, x = M, y = M;
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    pd_text_fit(c, x + f + 8, y + f + 4, w - 2 * f - 16, cheatFormEdit ? "EDIT CODE" : "ADD CODE", PD_VALUE, PD_VALUE_SHADOW);
    int fy = y + f + 38, fw = w - 2 * f - 16, fx = x + f + 8;
    pd_text(c, fx, fy, "NAME", PD_LABEL, PD_LABEL_SHADOW);
    pd_round_rect(c, fx, fy + 16, fw, 20, 3, cheatFormField == 0 ? PD_ROW_SELECTED : PD_LIST_FILL);
    pd_text_fit(c, fx + 5, fy + 20, fw - 10, cheatFormName[0] ? cheatFormName : "CHEAT", PD_VALUE, PD_VALUE_SHADOW);
    pd_text(c, fx, fy + 48, "CODE", PD_LABEL, PD_LABEL_SHADOW);
    pd_round_rect(c, fx, fy + 64, fw, 20, 3, cheatFormField == 1 ? PD_ROW_SELECTED : PD_LIST_FILL);
    pd_text_fit(c, fx + 5, fy + 68, fw - 10, cheatFormCode[0] ? cheatFormCode : "XXXXXXXX YYYYYYYY", PD_VALUE, PD_VALUE_SHADOW);
#ifdef PD_SWITCH
    pd_text(c, fx, y + h - f - 20, "A TYPE   + SAVE   B CANCEL", PD_LABEL, PD_LABEL_SHADOW);
#else
    pd_text(c, fx, y + h - f - 20, "TAB SWITCH   ENTER SAVE   ESC CANCEL", PD_LABEL, PD_LABEL_SHADOW);
#endif
  }
  if (menuOpen && selected < shownCount) {
    const struct game *g = &games[shown[selected]];
    const int rowsN = menu_rows();
    const char *rows[8] = {"PLAY", g->fav ? "UNFAVORITE" : "FAVORITE", "CHEATS", "IMPORT SAVE", "INFO",
                           "HIDE", "ADD TO DESKTOP", "CANCEL"};
    if (rowsN == 7)
      rows[6] = "CANCEL";
    int w = 240, h = 2 * 6 + 24 + rowsN * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, g->title, rows, rowsN, menuCursor);
    for (int i = 0; i < rowsN; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_MENU, i);
  }
  if (infoOpen && selected < shownCount)
    draw_info(c, &games[shown[selected]]);
  if (licensesOpen)
    draw_licenses(c);
  if (sortOpen) {
    int w = 240, h = 2 * 6 + 24 + S_COUNT * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, pd_tr("SORT BY"), SORT_NAMES, S_COUNT, menuCursor);
    for (int i = 0; i < S_COUNT; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_SORT_PICK, i);
  }
  if (importAsk) {
    const char *rows[2] = {"IMPORT", "CANCEL"};
    int w = 260, h = 2 * 6 + 24 + 2 * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, "REPLACE THIS SAVE?", rows, 2, menuCursor);
    for (int i = 0; i < 2; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_IMPORT, i);
  }
  if (closeAsk) {
    const char *rows[2] = {"YES", "NO"};
    int w = 240, h = 2 * 6 + 24 + 2 * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, pd_tr("CLOSE POKéDAISY?"), rows, 2, menuCursor);
    for (int i = 0; i < 2; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_CLOSE, i);
  }
  if (seasonalAsk) {
    char title[80];
    const struct pd_theme *t = NULL;
    for (int i = 0; i < pd_theme_count; i++)
      if (pd_themes[i].id == seasonalTheme) t = &pd_themes[i];
    snprintf(title, sizeof title, "%s IS HERE", t ? t->label : "A SEASONAL THEME");
    const char *rows[2] = {"WEAR IT", "NOT NOW"};
    int w = 300, h = 2 * 6 + 24 + 2 * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, title, rows, 2, menuCursor);
    for (int i = 0; i < 2; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_SEASONAL, i);
  }
  if (bugAsk) {
    // After a crash: what happened, then the choice; from SETTINGS: the question alone. NO / NOT NOW leaves it be.
    const char *title = pd_tr(bugAskCrash ? "POKéDAISY CLOSED UNEXPECTEDLY" : "SEND A BUG REPORT?");
    const char *rows[2] = {bugAskCrash ? "SEND A BUG REPORT" : "YES", bugAskCrash ? "NOT NOW" : "NO"};
    int w = pd_text_width(title) + 48;
    for (int i = 0; i < 2; i++)
      if (pd_text_width(pd_tr(rows[i])) + 48 > w)
        w = pd_text_width(pd_tr(rows[i])) + 48;
    if (w < 240)
      w = 240;
    int h = 2 * 6 + 24 + 2 * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, title, rows, 2, menuCursor);
    for (int i = 0; i < 2; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_BUG, i);
  }
  if (SDL_GetTicks() < noticeUntil) {
    int w = pd_text_width(notice) + 24, h = 28, x = (c->w - w) / 2, y = c->h - M - h - 36;
    int f = pd_style ? pd_list_box(c, x, y, w, h) : pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    pd_text(c, x + f + 8, pd_text_y(y, h), notice, PD_LABEL, PD_LABEL_SHADOW);
  }
}

/* The topmost target under a canvas point (the menus are added after the page, so they win). */
static int hit_under(int x, int y) {
  for (int i = libHitCount - 1; i >= 0; i--) {
    const struct lib_hit *h = &libHits[i];
    if (x >= h->x && y >= h->y && x < h->x + h->w && y < h->y + h->h)
      return i;
  }
  return -1;
}

/* A wheel notch on GAMES: one row in the grid, one game in the list. */
static void wheel_games(int dir) {
  if (!shownCount)
    return;
  int cols = grid ? columns : 1;
  if (cols < 1)
    cols = 1;
  if (dir < 0) {
    if (selected >= cols)
      selected -= cols;
    else
      selected = 0;
  } else {
    if (selected + cols < shownCount)
      selected += cols;
    else
      selected = shownCount - 1;
  }
  focus = F_GAMES;
}

/* SEARCH's field or CHEATS' ADD / EDIT form takes the keyboard: the host turns text input on. */
bool library_searching(void) { return searchOpen || cheatFormOpen; }

#ifdef PD_SWITCH
bool library_cheat_form(void) { return cheatFormOpen; }

int library_cheat_typing(const char **text) {
  if (!cheatFormOpen || cheatFormType < 0)
    return -1;
  cheatFormField = cheatFormType;
  *text = cheatFormType == 0 ? cheatFormName : cheatFormCode;
  return cheatFormType;
}

void library_cheat_typed(const char *utf8) {
  if (!cheatFormOpen || cheatFormType < 0)
    return;
  if (utf8) {
    char *dst = cheatFormType == 0 ? cheatFormName : cheatFormCode;
    snprintf(dst, cheatFormType == 0 ? sizeof cheatFormName : sizeof cheatFormCode, "%s", utf8);
  }
  if (cheatFormType == 0 && cheatFormBoth) { // the name, then the code
    cheatFormType = cheatFormField = 1;
    return;
  }
  cheatFormType = -1;
  cheatFormBoth = false;
}
#endif

void library_text(const char *utf8) {
  if (!utf8)
    return;
  if (cheatFormOpen) { // CHEATS' ADD / EDIT: the name or the code
    cheat_form_append(utf8);
    return;
  }
  size_t n = strlen(query), add = strlen(utf8);
  if (!searchOpen || n + add >= sizeof query)
    return;
  memcpy(query + n, utf8, add + 1);
  relist();
}

const char *library_query(void) { return query; }

void library_search_set(const char *utf8) {
  if (!searchOpen)
    return;
  snprintf(query, sizeof query, "%s", utf8);
  searchOpen = false;
  focus = F_GAMES;
  relist();
}

void library_search_key(int key) {
  if (cheatFormOpen) {
    char *dst = cheatFormField == 0 ? cheatFormName : cheatFormCode;
    if (key == LIB_SEARCH_BACKSPACE) {
      size_t n = strlen(dst);
      while (n && ((unsigned char)dst[n - 1] & 0xC0) == 0x80)
        n--;
      if (n)
        n--;
      dst[n] = 0;
    } else if (key == LIB_SEARCH_NEWLINE && cheatFormField == 1) { // a code's next line
      size_t n = strlen(cheatFormCode);
      if (n + 2 < sizeof cheatFormCode) {
        cheatFormCode[n] = '\n';
        cheatFormCode[n + 1] = 0;
      }
    } else if (key == LIB_SEARCH_FIELD || (key == LIB_SEARCH_DONE && cheatFormField == 0 && !cheatFormCode[0]))
      cheatFormField ^= 1; // Tab / Up / Down, or Enter on the name with no code yet: the other field
    else if (key == LIB_SEARCH_DONE || key == LIB_SEARCH_NEWLINE)
      cheats_form_done();
    else if (key == LIB_SEARCH_CANCEL)
      cheatsFormCancel();
    return;
  }
  if (!searchOpen || key < 0)
    return;
  if (key == LIB_SEARCH_BACKSPACE) {
    size_t n = strlen(query);
    while (n > 0 && (query[n - 1] & 0xC0) == 0x80) // a whole UTF-8 character
      n--;
    if (n > 0)
      n--;
    query[n] = 0;
    relist();
  } else if (key == LIB_SEARCH_DONE || key == LIB_SEARCH_CANCEL || key == LIB_SEARCH_NEWLINE) {
    searchOpen = false;
    if (key == LIB_SEARCH_CANCEL) {
      query[0] = 0;
      relist();
    }
    focus = F_GAMES;
  }
}

bool library_search_shortcut(int sym) {
  if (sym != '/' || searchOpen || cheatFormOpen || page != P_GAMES || patchStage != PS_NONE || linkStage || collectionOpen ||
      dsStage || toolOpen || menuOpen || closeAsk || importAsk || bugAsk || sortOpen || infoOpen || seasonalAsk || cheatsOpen)
    return false;
  searchOpen = true;
  focus = F_GAMES;
  return true;
}

void library_menu_at(int x, int y) {
  if (menuOpen || closeAsk || sortOpen || infoOpen || bugAsk || importAsk || seasonalAsk || cheatsOpen || cheatFormOpen || page != P_GAMES)
    return;
  int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (!h || h->action != LIB_HIT_GAME || h->arg < 0 || h->arg >= shownCount)
    return;
  selected = h->arg;
  focus = F_GAMES;
  menuOpen = true;
  menuCursor = 0;
}

void library_pointer(int x, int y, bool click, int wheel) {
  if (licensesOpen) {
    // A tap on its title closes it; on the text's upper half a page back, the lower half a page on. A wheel: 3 lines.
    const int under = click ? hit_under(x, y) : -1;
    const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
    if (h && h->action == LIB_HIT_LICENSES)
      licensesOpen = false;
    else if (click)
      licensesTop += (y < licensesMidY ? -1 : 1) * licenses_page_lines();
    else if (wheel)
      licensesTop -= 3 * wheel;
    return;
  }
  if (patchStage != PS_NONE) {
    patch_pointer(x, y, click, wheel);
    return;
  }
  if (linkStage) {
    link_pointer(x, y, click, wheel);
    return;
  }
  if (collectionOpen) {
    collection_pointer(x, y, click, wheel);
    return;
  }
  if (dsStage) {
    ds_pointer(x, y, click, wheel);
    return;
  }
  if (toolOpen) {
    int s, bx, by, tx, ty;
    struct pd_canvas vc;
    vc.w = toolViewW;
    vc.h = toolViewH;
    tools_place(&vc, &s, &bx, &by, &tx, &ty);
    int px = (x - bx) / s, py = (y - by) / s;
    if (click && px >= 0 && py >= 0 && px < LIB_W && py < LIB_H) {
      lib_saves_tap(&toolLib, lib_hit_at(px, py));
      return;
    }
    if (wheel) {
      struct lib_list *list = lib_saves_list(&toolLib);
      if (list && list->count) {
        list->selected -= wheel;
        if (list->selected < 0)
          list->selected = 0;
        if (list->selected >= list->count)
          list->selected = list->count - 1;
      } else {
        int *sc = lib_saves_scroll(&toolLib);
        if (sc) {
          *sc -= wheel * 18;
          if (*sc < 0)
            *sc = 0;
        }
      }
    }
    return;
  }
  int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (searchOpen && click && (!h || h->action != LIB_HIT_SEARCH))
    searchOpen = false; // a click elsewhere leaves the field; what it found stays

  if (cheatFormOpen) {
    return; // the name and code are typed; Enter saves, Esc cancels
  }
  if (cheatsOpen) {
    if (click) {
      if (h && h->action == LIB_HIT_CHEAT) {
        cheatCursor = h->arg;
        if (cheatCursor < 0)
          settings.cheats = !settings.cheats, look_save();
        else {
          cheats[cheatCursor].on = !cheats[cheatCursor].on;
          if (!cheats_save())
            say("Couldn't write the cheat file");
        }
      }
      return;
    }
    if (wheel) {
      cheatCursor += wheel > 0 ? -1 : 1;
      if (cheatCursor < -1)
        cheatCursor = -1;
      if (cheatCursor >= cheatCount)
        cheatCursor = cheatCount - 1;
    }
    return;
  }
  if (seasonalAsk) {
    if (click) {
      if (h && h->action == LIB_HIT_SEASONAL) {
        menuCursor = h->arg;
        seasonal_finish(menuCursor == 0);
      } else
        seasonal_finish(false);
      return;
    }
    if (wheel)
      menuCursor ^= 1;
    return;
  }
  if (importAsk) {
    if (click) {
      if (h && h->action == LIB_HIT_IMPORT) {
        menuCursor = h->arg;
        if (menuCursor == 0)
          import_write(importSrc, importGame);
        importAsk = false;
      } else
        importAsk = false;
      return;
    }
    if (wheel)
      menuCursor ^= 1;
    return;
  }
  if (infoOpen) {
    if (click)
      infoOpen = false;
    return;
  }
  if (sortOpen) {
    if (click)
      sort_choose(h && h->action == LIB_HIT_SORT_PICK ? h->arg : -1); // beside it: closed, as B
    else if (wheel)
      menuCursor = (menuCursor + (wheel > 0 ? S_COUNT - 1 : 1)) % S_COUNT;
    return;
  }
  if (bugAsk) {
    if (click)
      bug_answer(h && h->action == LIB_HIT_BUG && h->arg == 0); // a click beside it: NO
    else if (wheel)
      menuCursor ^= 1;
    return;
  }
  if (menuOpen || closeAsk) {
    if (click) {
      if (h && ((menuOpen && h->action == LIB_HIT_MENU) || (closeAsk && h->action == LIB_HIT_CLOSE))) {
        menuCursor = h->arg;
        if (menuOpen)
          menu_choose();
        else {
          if (menuCursor == 0)
            quit = true;
          closeAsk = false;
        }
      } else if (menuOpen)
        menuOpen = false; // a click beside the menu closes it, as B does
      else
        closeAsk = false;
      return;
    }
    if (wheel) {
      int n = menuOpen ? menu_rows() : 2, dir = wheel > 0 ? -1 : 1;
      for (int i = wheel > 0 ? wheel : -wheel; i > 0; i--)
        menuCursor = (menuCursor + dir + n) % n;
    }
    return;
  }
  if (click) {
    if (!h)
      return;
    if (h->action == LIB_HIT_RAIL) {
      page = railCursor = h->arg;
      focus = F_GAMES;
    } else if (h->action == LIB_HIT_SORT) {
      sortOpen = true;
      menuCursor = sortBy;
      relist();
      state_save();
      focus = F_HEADER;
      headerCursor = 0;
    } else if (h->action == LIB_HIT_GRID) {
      grid = !grid;
      state_save();
      focus = F_HEADER;
      headerCursor = 2;
    } else if (h->action == LIB_HIT_SEARCH) {
      searchOpen = true;
      focus = F_HEADER;
      headerCursor = 1;
    } else if (h->action == LIB_HIT_PILL) {
      view = h->arg;
      selected = scroll = 0;
      relist();
      state_save();
      focus = F_GAMES;
    } else if (h->action == LIB_HIT_GAME) {
      if (h->arg >= 0 && h->arg < shownCount) {
        selected = h->arg;
        focus = F_GAMES;
        play();
      }
    } else if (h->action == LIB_HIT_SETTING) {
      settingsCursor = h->arg;
      focus = F_GAMES;
      setting_step(settingsCursor, 1);
#ifdef PD_RETROACHIEVEMENTS
    } else if (h->action == LIB_HIT_RA_ROW) {
      raPageMenu.selected = h->arg;
      focus = F_GAMES;
      ra_page_choose();
#endif
    } else if (h->action == LIB_HIT_TOOL) {
      toolCursor = h->arg;
      focus = F_GAMES;
      if (toolCursor == 0)
        tools_open(PD_PAGE_EDITOR);
      else if (toolCursor == 1)
        tools_open(PD_PAGE_TRADE);
      else if (toolCursor == 2)
        patch_start();
      else if (toolCursor == 3)
        collection_open();
      else if (toolCursor == 4)
        ds_start(false);
      else if (toolCursor == 5)
        ds_start(true);
      else if (toolCursor == 6)
        link_start();
    }
    return;
  }
  if (!wheel)
    return;
  int steps = wheel > 0 ? wheel : -wheel, dir = wheel > 0 ? -1 : 1;
  if (steps > 20)
    steps = 20;
  if (h) {
    if (h->action == LIB_HIT_RAIL) {
      for (int i = 0; i < steps; i++)
        railCursor = (railCursor + dir + P_COUNT) % P_COUNT;
      focus = F_RAIL;
    } else if (h->action == LIB_HIT_PILL) {
      for (int i = 0; i < steps; i++)
        step_view(dir);
      focus = F_GAMES;
    } else if (h->action == LIB_HIT_GAME) {
      for (int i = 0; i < steps; i++)
        wheel_games(dir);
    } else if (h->action == LIB_HIT_SETTING) {
      int n = settings_rows();
      for (int i = 0; i < steps; i++)
        settingsCursor = (settingsCursor + dir + n) % n;
      focus = F_GAMES;
    } else if (h->action == LIB_HIT_TOOL) {
      for (int i = 0; i < steps; i++)
        toolCursor = (toolCursor + dir + TOOL_COUNT) % TOOL_COUNT;
      focus = F_GAMES;
#ifdef PD_RETROACHIEVEMENTS
    } else if (h->action == LIB_HIT_RA_ROW) {
      focus = F_GAMES;
      for (int i = 0; i < steps; i++)
        pd_menu_move(&raPageMenu, dir);
#endif
    }
    return;
  }
#ifdef PD_RETROACHIEVEMENTS
  if (page == P_RETRO) {
    focus = F_GAMES;
    for (int i = 0; i < steps; i++)
      pd_menu_move(&raPageMenu, dir);
    return;
  }
#endif
  if (page == P_SETTINGS) {
    int n = settings_rows();
    for (int i = 0; i < steps; i++)
      settingsCursor = (settingsCursor + dir + n) % n;
    focus = F_GAMES;
  } else if (page == P_TOOLS) {
    for (int i = 0; i < steps; i++)
      toolCursor = (toolCursor + dir + TOOL_COUNT) % TOOL_COUNT;
    focus = F_GAMES;
  } else {
    for (int i = 0; i < steps; i++)
      wheel_games(dir);
  }
}
