/* The library (library.h): the app's LibraryActivity drawn with the companion's pieces (3ds/core). */
#include "library.h"
#include "modern.h"
#include "osk.h"
#include "system_theme.h"
#include "bug_report.h"
#include "rom_zip.h"
#include "save_journal.h"
#include "vault_files.h"
#include "pd_blocked.h"
#include "shared_save.h"
#include "pc_json.h"
#include "screenscraper.h"
#include "secret_file.h"
#include "usrcheat.h"

// Names and paths are cut to their buffers on purpose.
#pragma GCC diagnostic ignored "-Wformat-truncation"

#include <SDL.h>
#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <signal.h>
/* PD_CURL: covers are downloaded by starting curl (Windows: its own System32\\curl.exe, Windows 10 1803 and later, as the
 * bug report does). The Switch build never goes online (docs/plans/switch-port.md): it keeps the local covers only. */
#if !defined(_WIN32) && !defined(PD_SWITCH)
#define PD_CURL 1
#endif
#ifdef _WIN32
#include <windows.h>
#include <shlobj.h> // SHChangeNotify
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
#include "n3ds_backups.h"
#include "pd_fs.h"
#include "pd_gba_slot.h"
#include "pd_games.h"
#include "pd_icons_gen.h"
#include "pd_library.h"
#include "pd_library_internal.h"
#include "pd_library_vault.h"
#include "pd_library_view.h"
#include "pd_menu.h"
#include "pd_romart.h"
#include "pd_save.h"
#include "pd_save_import.h"
#include "pd_settings.h"
#include "pd_tables.h"
#include "bug_report.h"
#include "settings_file.h"
#include "steam.h"
#include "support_ask.h"
#include "rom_zip.h"
#include "texture_pack.h"
#ifdef PD_N3DS_SAVES
#include "n3ds/save_cart.h"
#endif
#ifdef PD_RETROACHIEVEMENTS
#include "ra.h"
#endif
#include "pd_save_gb.h"
#include "pd_sha1.h"
#include "pd_style.h"
#include "pd_support.h"
#include "pd_tr.h"
#include "pd_vault.h"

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

enum console { C_GB, C_GBC, C_GBA, C_DS, C_GC, C_3DS };
// (by number in the state file: a new view goes last)
enum view { V_ALL, V_FAV, V_RECENT, V_GB, V_GBC, V_GBA, V_DS, V_GC, V_HACKS, V_3DS, V_COUNT };
enum page {
  P_GAMES, P_TOOLS, P_SETTINGS,
#ifdef PD_RETROACHIEVEMENTS
  P_RETRO,
#endif
  P_COUNT
};
enum focus { F_RAIL, F_HEADER, F_PILLS, F_GAMES };
#define TOOL_COUNT 9 // TOOLS' cards: SAVE EDITOR, TRADE SAVES, PATCH A ROM, COLLECTION, PAL PARK, POKé TRANSFER, LINK PLAY, LOOK AT A SAVE, VAULT
enum sort { S_NAME, S_RECENT, S_ADDED, S_COUNT }; // the app's NAME / LAST PLAYED / DATE ADDED
enum { CS_NONE, CS_PATH, CS_READY, CS_FAILED };

struct game {
  char path[PATH_MAX], file[256], rom[256], title[96], coverPath[PATH_MAX]; // rom: rom_name
  enum console console;
  bool hack, fav, favSet, hasSave;
  bool dsRetail; // a DS game's header is a retail cart's (ds_retail)
  bool hidden; // HIDE (a game's menu): out of every view until SETTINGS > HIDDEN GAMES shows it again
  unsigned long long played; // YYYYMMDDhhmmss, 0 = never
  long long added;           // when the list first had it (seconds since 1970), 0 = not yet dated
  bool addedInitial;         // dated with the whole list the first time (or a new folder's first scan): never NEW
  long size, mtime;
  char sha1[41];
  bool sha1Known, named;
  // Filled by the worker: the cover's pixels, then its state; a hash, then hashed.
  uint32_t *coverPx;
  uint32_t *ownPx; // REPLACE COVER's picture, picked this session: the UI thread's alone (the worker never sees it)
  SDL_atomic_t coverState, hashed;
  uint32_t *ssPx;       // ScreenScraper's box as the worker got it: the UI thread takes it (library_tick), ssState 1 -> 2
  SDL_atomic_t ssState;
  char workerSha1[41]; // the worker's own copy (it never reads sha1, the UI thread's): set, then hashed = 2
  unsigned serial;
  char coverFile[PATH_MAX]; // DATA/covers/<file>.png: a fetched cover
  bool coverFit;            // a box (no square icon on SteamGridDB): drawn whole
  char code[5];             // a DS cart's game code
  char custom[96];          // RENAME (a game's menu): the player's own name for it, "" = the game's
};

static struct game *games;
static int gameCount;
static int shown[MAX_GAMES], shownCount, counts[V_COUNT];
static char dataDir[PATH_MAX], savesDir[PATH_MAX], stateFile[PATH_MAX], titlesFile[PATH_MAX], settingsFile[PATH_MAX];
static const struct lib_host *host;
static struct pd_settings settings;
static int page = P_GAMES, focus = F_GAMES, view = V_ALL, sortBy = S_NAME, railCursor, headerCursor;
static bool grid = true, quit, menuOpen, closeAsk, importAsk;
static int menuHalf; // the game's menu in two columns (a short screen): the first column's rows, else 0
// A seasonal theme's window opened: its one-time "a limited theme is here" notice (once a season, kept in library.txt).
static bool seasonalAsk;
static int seasonalTheme;
static char seasonalShown[48]; // the last few seasons' keys, newest first ("20277,20266"): two windows can overlap
static char importSrc[PATH_MAX];
static int importGame;
/* SEND A BUG REPORT's question (bug_report.h): asked from SETTINGS, or by itself after a crash ([bugAskCrash]). */
enum { ASK_NONE, ASK_BUG, ASK_CRASH, ASK_SS }; // ... or SCREENSCRAPER's choices for a signed-in account
static int bugAsk;
/* The support window (pd_support.h), over the list once enough was played (support_ask.h). */
static struct pd_support_window supportWin;
#include "pd_update.h" // its window: closed for good on the Switch
#ifndef PD_SWITCH // the Switch build stays offline
#define PD_UPDATES 1
#include "update.h"
#endif
static struct pd_update_window updateWin;
static int betaUpdates = -1; // BETA UPDATES; -1 = not picked: on while this is a beta
static bool betas_on(void);
#ifdef PD_UPDATES
static bool updateOffered, updateAsked, noBrowser;
static void update_look(bool asked);
#endif
#define bugAskCrash (bugAsk == ASK_CRASH)
static int bugTyping; // the report's words being typed in RENAME's field (bug_note_open): 1, 2 for a crash's
/* CRASH REPORTS: asked after a crash, sent without asking, or never mentioned. */
enum { CRASH_ASK, CRASH_ALWAYS, CRASH_OFF };
static int crashReports;
/* SETTINGS FILE (settings_file.h): its EXPORT / IMPORT question, then IMPORT's list of the files in DATA. */
enum { SF_OFF, SF_MENU, SF_LIST };
static int sfStage;
static char sfFiles[PD_SETTINGS_FILE_MAX][96];
static int sfCount;
/* First-time setup (the app's SetupScreen): full pages on a new install, and from SETTINGS > RUN SETUP. A welcome (the
 * language, DARK MODE, a settings file), the games' folder, the saves' folder, the buttons, ScreenScraper, covers, the look. */
enum { SU_WELCOME, SU_ROMS, SU_SAVES, SU_BUTTONS, SU_MEDIA, SU_COVERS, SU_LOOK,
       SU_CZ_VIEW, SU_CZ_THEME, SU_CZ_IN_GAME, SU_CZ_TEXT, SU_CZ_TABS, SU_CZ_PICTURES, SU_CZ_BATTLE, SU_CZ_DONE, // CUSTOMIZE's (customize_start)
       SU_COUNT };
static bool setupOpen, setupDone, setupAsked; // setupAsked: opened from SETTINGS (B on the first step closes it)
static int setupSteps[SU_COUNT], setupCount, setupStep;
static bool infoOpen;   // a game's INFO window (its menu's INFO)
static bool licensesOpen; // SETTINGS > LICENSES' text over the library (licenses.h)
static int licensesTop;   // its first line shown
static int licenses_page_lines(void);
static int licenses_section(int from, int dir);
static bool searchOpen; // SEARCH's field in the header takes the keyboard (or Steam's on-screen keyboard)
static char query[64];  // what SEARCH filters the list by (kept after the field closes, until cleared)
static char setQuery[64]; // SETTINGS' own search (the app's top-screen Settings HOME): the rows whose label holds it
static bool sortOpen;   // the header's sort button opened its pick-list (NAME / LAST PLAYED / DATE ADDED)
static bool addedStore; // the state file has dates already: a game seen now for the first time is new
// BUTTON COLORS: 0 the app's (red A, yellow B, blue X, green Y), 1 the Xbox pad's (green A, red B, blue X, yellow Y).
// The hosts start on 1, so the legend reads green A, red B; the setting still switches them.
static int faceColors = 1;
static int settingsTotal, settingsView; // the list's height and its window's, as last drawn
static bool settingsTabFresh;
static int settingsTab = -1; // the group a tab opened, lit until the list is scrolled somewhere else
static int selected, scroll, columns = 4, menuCursor, settingsCursor, settingsScroll, toolCursor;
static int toolScroll;
static bool followCursor = true; // the page's list scrolls to its cursor (keys moved it; the wheel leaves the list where it is)
static bool cheatsOpen, cheatFormOpen;
/* RENAME (a game's menu): the name typed, kept in library.txt; and RESTORE BACKUP: the save's backups (the host keeps the
 * newest 10 in <saves>/pokedaisy-backups before each start), newest first, one put back over the save. */
static bool renameOpen, restoreOpen;
static int renameGame = -1, restoreGame = -1, restoreCount;
static bool packOpen; // TEXTURE PACK (a 3DS game's menu)
static int packGame = -1, packTextures;
static uint64_t packBytes, packTitle;
static const char *packError; // why the last pack wasn't added
static char renameText[96];
#define RESTORE_MAX 16
static char restoreFiles[RESTORE_MAX][256];
static const char *picked;

/* What the last draw laid out under the pointer: the same rectangles it drew, so clicks need no second copy of the layout. */
enum {
  LIB_HIT_RAIL = 1, LIB_HIT_SORT, LIB_HIT_GRID, LIB_HIT_SEARCH, LIB_HIT_PILL, LIB_HIT_GAME, LIB_HIT_SETTING, LIB_HIT_TOOL, LIB_HIT_MENU, LIB_HIT_CLOSE, LIB_HIT_SORT_PICK, LIB_HIT_IMPORT,
  LIB_HIT_TOOL_ROW, LIB_HIT_TOOL_BUTTON, LIB_HIT_BACK, LIB_HIT_GROUP, LIB_HIT_SET_SEARCH, LIB_HIT_COVER_PICK, LIB_HIT_LEGEND,
  LIB_HIT_RA_ROW, LIB_HIT_SEASONAL, LIB_HIT_CHEAT, LIB_HIT_BUG, LIB_HIT_LICENSES, LIB_HIT_RESTORE, LIB_HIT_SF, LIB_HIT_SETUP,
  LIB_HIT_PACK, LIB_HIT_FIELD, LIB_HIT_CHOICE, LIB_HIT_ADD, LIB_HIT_REFRESH,
};
struct lib_hit {
  int x, y, w, h, action, arg;
};
static struct lib_hit libHits[512];
static int libHitCount;
static void hit_add(int x, int y, int w, int h, int action, int arg);
static int search_paste(struct pd_canvas *c, int right, int y, int h);
static bool field_keys(unsigned down);
static void field_tick(void);

// Where the open page's content goes, under the header and beside the rail (library_draw).
static int contentY, contentH, contentX, contentW;

/* ---- the tools' pages ----
 * A tool (TOOLS' cards) opens as a page of the window: the rail and the header stay, the header's arrow (B) goes back, and
 * the page itself is a band saying what to pick, a list and a row of buttons, at a readable width on a wide screen. The
 * pages share one list (its cursor and scroll) and the buttons below; each tool says what its rows are and what they do. */
enum { TOOL_NONE = -1, TOOL_EDITOR, TOOL_TRADE, TOOL_PATCH, TOOL_COLLECTION, TOOL_PAL, TOOL_TRANSFER, TOOL_LINK, TOOL_VIEW, TOOL_VAULT };
static int toolNow = TOOL_NONE;
struct tool_row {
  char text[112], side[96];
  char badge[8];  // a number in front of it (LINK PLAY's players), "" = none
  int tick;       // 0 none, 1 an empty box, 2 a ticked one
  bool muted, folder;
};
struct tool_button {
  const char *label;
  int id;
  bool primary, off;
};
static struct {
  int cursor, scroll; // the row, the list's scroll in pixels
  int count;          // the rows as last drawn
  int viewH;          // ... and the list's height
  bool follow;        // the cursor was moved by keys: the list scrolls to it (the wheel leaves the list where it is)
} tl;
#define TOOL_ROW_H 24
static int hit_under(int x, int y);
static void hit_add_clipped(int x, int y, int w, int h, int clipX, int clipY, int clipW, int clipH, int action, int arg);
static uint32_t rom_crc_file(const char *path);
/* A long job: with the host's progress bar where it has one. */
static void run_job(const char *text, void (*job)(void *), void *arg) {
  if (host && host->run)
    host->run(text, job, arg);
  else
    job(arg);
}
static void job_at(int done, int total) {
  if (host && host->progress)
    host->progress(done, total);
}
static void say(const char *text);
static void say_for(const char *text, unsigned ms);
static void opens_follow(void); // OPEN GAME FILES
static void relist(void);
static void dark_follow(int dark);
extern char *pd_kit_file_toml(const char *path, size_t *len, char *why); // kit_files.c
static void setup_start(bool asked);
static void setup_draw(struct pd_canvas *c);
static void setup_draw_languages(struct pd_canvas *c);
static bool suLanguages;
static void ring(struct pd_canvas *c, int x, int y, int w, int h);
static int window(struct pd_canvas *c, int x, int y, int w, int h, const char *title, const char *const *rows, int n, int cursor);
static void state_save(void);
static void tool_open(int tool);
static void tool_close(void);
static void tool_keys(unsigned down);
static void tool_pointer(int x, int y, bool click, int wheel);
static void tool_draw(struct pd_canvas *c);
static void tool_list_reset(void) {
  tl.cursor = tl.scroll = 0;
  tl.follow = true;
}
/* The wheel over a list of [total] pixels showing [view]: never past either end. */
static void scroll_by(int *at, int by, int total, int view) {
  *at += by;
  if (*at > total - view)
    *at = total - view;
  if (*at < 0)
    *at = 0;
}
/* The wheel over a short list that has only a cursor (a window's rows): a row at a time, stopping at the ends. */
static void cursor_wheel(int *cursor, int wheel, int n) {
  static int rest;
  rest += wheel;
  int steps = rest / 24;
  rest -= steps * 24;
  int to = *cursor - steps;
  if (n > 0 && steps)
    *cursor = to < 0 ? 0 : to >= n ? n - 1 : to;
}
/* A list's cursor and scroll as it's drawn: scrolled to the cursor when keys moved it, else the cursor brought to the
 * nearest row still showing, so the next arrow press goes on from what the player is looking at. */
static void list_settle(int *cursor, int *scroll, bool follow, int n, int rowH, int view) {
  const int total = n * rowH;
  if (*cursor >= n)
    *cursor = n - 1;
  if (*cursor < 0)
    *cursor = 0;
  if (follow) {
    if (*cursor * rowH < *scroll)
      *scroll = *cursor * rowH;
    if ((*cursor + 1) * rowH > *scroll + view)
      *scroll = (*cursor + 1) * rowH - view;
  }
  scroll_by(scroll, 0, total, view);
  if (!follow && n) {
    while (*cursor * rowH < *scroll && *cursor < n - 1)
      (*cursor)++;
    while ((*cursor + 1) * rowH > *scroll + view && *cursor > 0)
      (*cursor)--;
  }
}
static void scroll_thumb(struct pd_canvas *c, int x, int y, int h, int total, int view, int at) {
  if (total <= view || h < 8)
    return;
  int th = h * view / total;
  if (th < 16)
    th = 16;
  pd_soft_rect(c, x, y + (h - th) * at / (total - view), 4, th, 2, PD_MUTED);
}

/* Where a tool's page sits: the content's height, at most [most] wide, in the middle. */
static int toolX, toolW;
static void tool_area(int most) {
  toolW = contentW < most ? contentW : most;
  toolX = contentX + (contentW - toolW) / 2;
}

/* The page: [step] in a band with [right] at its end, the rows ([row] fills each) and, under them, the note and buttons. */
static void tool_page(struct pd_canvas *c, const char *step, const char *right, int n, void (*row)(int i, struct tool_row *r),
                      const char *empty1, const char *empty2, const char *note, bool noteRed, const struct tool_button *buttons, int bn) {
  tool_area(660);
  const int x = toolX, w = toolW, bandH = 26, footH = bn || (note && *note) ? 32 : 0;
  int hf = pd_header_box(c, x, contentY, w, bandH);
  int rw = right && *right ? pd_text_width(right) + 10 : 0;
  pd_text_fit(c, x + hf + 6, pd_text_y(contentY, bandH), w - 2 * hf - 12 - rw, pd_tr(step), PD_HEADER_TEXT, PD_HEADER_SHADOW);
  if (rw)
    pd_text_right(c, x + w - hf - 6, pd_text_y(contentY, bandH), right, PD_HEADER_TEXT, PD_HEADER_SHADOW);
  const int y = contentY + bandH + 1, h = contentH - bandH - 1 - footH;
  int f = pd_list_box(c, x, y, w, h);
  const int top = y + f + 2, view = h - 2 * f - 4;
  tl.count = n;
  tl.viewH = view;
  list_settle(&tl.cursor, &tl.scroll, tl.follow, n, TOOL_ROW_H, view);
  const int rx = x + f, rowW = w - 2 * f - (n * TOOL_ROW_H > view ? 8 : 0);
  if (!n) {
    int ty = top + 8;
    ty += 16 * pd_text_wrap(c, rx + 10, ty, w - 2 * f - 20, 16, 4, pd_tr(empty1), PD_LABEL, PD_LABEL_SHADOW) + 8;
    if (empty2)
      pd_text_wrap(c, rx + 10, ty, w - 2 * f - 20, 16, 6, pd_tr(empty2), PD_MUTED, PD_MUTED_SHADOW);
  }
  pd_clip(c, rx, top, w - 2 * f, view);
  for (int i = tl.scroll / TOOL_ROW_H; i < n; i++) {
    const int ry = top + i * TOOL_ROW_H - tl.scroll;
    if (ry >= top + view)
      break;
    struct tool_row r;
    memset(&r, 0, sizeof r);
    row(i, &r);
    const bool cur = i == tl.cursor;
    if (cur)
      pd_fill(c, rx, ry, rowW, TOOL_ROW_H, PD_ROW_SELECTED);
    else if (pd_style && (i & 1))
      pd_fill(c, rx, ry, rowW, TOOL_ROW_H, pd_style->stripe);
    if (cur)
      pd_cursor(c, rx + 6, ry, TOOL_ROW_H, PD_LABEL, PD_LABEL_SHADOW);
    int tx = rx + 17;
    const int ty = pd_text_y(ry, TOOL_ROW_H);
    if (r.tick) {
      pd_soft_rect(c, tx, ry + 6, 12, 12, 3, r.tick == 2 ? 0x2F9E5B : PD_MUTED);
      if (r.tick == 2) { // a tick of whole pixels
        static const signed char T[][2] = {{2, 6}, {3, 7}, {4, 8}, {5, 7}, {6, 6}, {7, 5}, {8, 4}};
        for (size_t k = 0; k < sizeof T / sizeof *T; k++)
          pd_fill(c, tx + T[k][0], ry + 5 + T[k][1], 2, 2, 0xFFFFFF);
      } else
        pd_soft_rect(c, tx + 1, ry + 7, 10, 10, 2, PD_LIST_FILL);
      tx += 18;
    }
    if (r.badge[0]) {
      int bw = pd_text_width(r.badge) + 8;
      pd_soft_rect(c, tx, ry + 5, bw, 14, 5, 0x2F63D6);
      pd_text(c, tx + 4, pd_text_y(ry + 5, 14), r.badge, 0xFFFFFF, 0x1B3A86);
      tx += bw + 6;
    }
    if (r.folder) {
      pd_soft_rect(c, tx, ry + 7, 6, 4, 1, 0xC58A1E);
      pd_soft_rect(c, tx, ry + 9, 14, 9, 2, 0xE8B020);
      tx += 20;
    }
    const int end = rx + rowW - 10;
    int sw = r.side[0] ? pd_text_width(r.side) : 0, most = (end - tx) * 3 / 5;
    if (sw > most)
      sw = most;
    pd_text_fit(c, tx, ty, end - tx - (sw ? sw + 10 : 0), r.text, r.muted ? PD_MUTED : PD_LABEL, r.muted ? PD_MUTED_SHADOW : PD_LABEL_SHADOW);
    if (sw)
      pd_text_fit(c, end - sw, ty, sw, r.side, PD_VALUE, PD_VALUE_SHADOW);
    hit_add_clipped(rx, ry, rowW, TOOL_ROW_H, rx, top, w - 2 * f, view, LIB_HIT_TOOL_ROW, i);
  }
  pd_unclip(c);
  scroll_thumb(c, x + w - f - 6, top + 1, view - 2, n * TOOL_ROW_H, view, tl.scroll);
  // The buttons at the right, what there is to say at their left.
  int bx = x + w;
  const int by = contentY + contentH - 26;
  for (int i = bn - 1; i >= 0; i--) {
    const char *l = pd_tr(buttons[i].label);
    const int bw = pd_text_width(l) + 24;
    bx -= bw;
    pd_chip_face(c, bx, by, bw, 26, buttons[i].primary && !buttons[i].off);
    const bool on = buttons[i].primary && !buttons[i].off;
    pd_text(c, bx + 12, pd_text_y(by, 26), l, buttons[i].off ? PD_MUTED : pd_chip_text(on), buttons[i].off ? PD_MUTED_SHADOW : pd_chip_shadow(on));
    hit_add(bx, by, bw, 26, LIB_HIT_TOOL_BUTTON, buttons[i].id);
    bx -= 6;
  }
  if (note && *note && bx - x > 40) {
    // On a window of its own: the page's backdrop is too busy to read on.
    const int nw = bx - x;
    int nf = pd_list_box(c, x, by, nw, 26);
    pd_text_fit(c, x + nf + 6, pd_text_y(by, 26), nw - 2 * nf - 12, pd_tr(note), noteRed ? PD_VALUE : PD_LABEL, noteRed ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
  }
}
static void tool_list_keys(unsigned down) {
  const int n = tl.count, page = tl.viewH / TOOL_ROW_H > 1 ? tl.viewH / TOOL_ROW_H - 1 : 1;
  if (!n)
    return;
  if (down & LIB_UP)
    tl.cursor = (tl.cursor + n - 1) % n;
  if (down & LIB_DOWN)
    tl.cursor = (tl.cursor + 1) % n;
  if (down & LIB_L)
    tl.cursor = tl.cursor > page ? tl.cursor - page : 0;
  if (down & LIB_R)
    tl.cursor = tl.cursor + page < n ? tl.cursor + page : n - 1;
  if (down & (LIB_UP | LIB_DOWN | LIB_L | LIB_R))
    tl.follow = true;
}

/* LINK PLAY: two to four GBA games, run together by armGBA (a pair file). Player 1 keeps the keyboard and controller 1;
 * player 2 has WASD, K / L, U / I and O / P, player 3 the numpad, player 4 T / F / G / H and R / Y. */
static int linkCount, linkPick[4];
static char linkPairPath[PATH_MAX];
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
    return;
  }
  for (int i = 0; i < linkCount; i++)
    fprintf(f, "%s\n", games[linkPick[i]].path);
  fclose(f);
  picked = linkPairPath;
  tool_close();
}
static void link_enter(void) {
  int at = link_game_at(tl.cursor);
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
static void link_row(int i, struct tool_row *r) {
  int at = link_game_at(i);
  if (at < 0)
    return;
  snprintf(r->text, sizeof r->text, "%s", games[at].title);
  for (int k = 0; k < linkCount; k++)
    if (linkPick[k] == at)
      snprintf(r->badge, sizeof r->badge, "P%d", k + 1);
}
static void link_draw(struct pd_canvas *c) {
  char right[48];
  snprintf(right, sizeof right, pd_tr("%d of 4 picked"), linkCount);
  const struct tool_button b[2] = {{"CLEAR", 1, false, !linkCount}, {"LINK", 0, true, linkCount < 2}};
  tool_page(c, "PICK TWO TO FOUR GAMES", right, link_rows(), link_row, "No GBA games in your list yet.",
            "Put them in your ROMs folder, then come back.", "Player 1 first, then player 2, and so on", false, b, 2);
}

static bool is_gb(const struct game *g) { return g->console == C_GB || g->console == C_GBC; }

/* COLLECTION: every Pokémon this host can read, from each Game Boy, GBA, Gen 4 and Gen 5 save's party and boxes. */
struct collection_mon {
  char game[42], name[40], where[10];
  int level;
  bool shiny;
};
static struct collection_mon *collMons;
static int collCount, collCap;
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

static void collection_ds(const char *path, const char *title) {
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
    collection_add(title ? title : save.l.label, m.nickname[0] ? m.nickname : pd_ds_save_species_name(m.species), m.level, pd_ds_shiny(&m), "PARTY");
  }
  for (int box = 0; box < save.l.boxes; box++) {
    for (int slot = 0; slot < 30; slot++) {
      struct pd_ds_mon m;
      if (!pd_ds_box_mon(&save, box, slot, &m) || m.empty || m.badEgg || m.egg || m.species <= 0)
        continue;
      char where[10];
      snprintf(where, sizeof where, "BOX %d", box + 1);
      collection_add(title ? title : save.l.label, m.nickname[0] ? m.nickname : pd_ds_save_species_name(m.species), m.level, pd_ds_shiny(&m), where);
    }
  }
  pd_ds_close(&save);
}

/* COLLECTION's list as shown: an order, and the shiny ones alone. */
enum { CO_SAVE, CO_NAME, CO_LEVEL, CO_COUNT };
static int collOrder, *collShown, collShownCount;
static bool collShiny;
static void coll_list(void);
static bool save_path(const struct game *g, char *out, size_t size);
static const char *file_name_of(const char *path);
static void collection_gba(const struct game *g, const char *sav) {
  char code[5] = {0};
  FILE *rf = fopen(g->path, "rb");
  if (rf) {
    if (fseek(rf, 0xAC, SEEK_SET) == 0 && fread(code, 1, 4, rf) != 4)
      code[0] = 0; // a short read leaves no game code, so no save layout
    fclose(rf);
  }
  const struct pd_save_layout *layout = pd_save_layout_for(code);
  FILE *f = layout ? fopen(sav, "rb") : NULL;
  if (!f)
    return;
  static unsigned char bytes[PD_SAVE_MAX_SIZE];
  size_t n = fread(bytes, 1, sizeof bytes, f);
  fclose(f);
  struct pd_save *save = calloc(1, sizeof *save);
  if (save && n && !pd_save_parse(save, bytes, n, layout) && !pd_save_mismatch(save)) {
    int party = pd_save_party_count(save);
    for (int i = 0; i < party + PD_SAVE_BOXES * PD_SAVE_BOX_SLOTS; i++) {
      struct pd_mon mon;
      bool have = i < party ? pd_save_party_mon(save, i, &mon)
                            : pd_save_box_mon(save, (i - party) / PD_SAVE_BOX_SLOTS, (i - party) % PD_SAVE_BOX_SLOTS, &mon);
      if (!have || mon.egg || mon.species <= 0)
        continue;
      const char *name = mon.nickname[0] ? mon.nickname
                         : mon.species < pd_species_names_count ? pd_species_names[mon.species]
                                                                : "?";
      char where[10];
      if (i < party)
        snprintf(where, sizeof where, "PARTY");
      else
        snprintf(where, sizeof where, "BOX %d", (i - party) / PD_SAVE_BOX_SLOTS + 1);
      collection_add(g->title, name, mon.level, mon.shiny, where);
    }
  }
  free(save);
}

/* A Game Boy cart's bytes and SHA-1, out of its .zip too: what the save tools need of it. NULL = not read; free() it. */
#define GB_ROM_MAX (4 * 1024 * 1024)
struct gb_rom { uint8_t *bytes; long at, len, max; };
static bool gb_rom_take(void *user, const void *data, size_t n) {
  struct gb_rom *r = user;
  long from = r->at < 0 ? -r->at : 0; // what's before the part wanted
  r->at += (long)n;
  if (from >= (long)n)
    return true;
  long k = (long)n - from;
  if (k > r->max - r->len)
    k = r->max - r->len;
  memcpy(r->bytes + r->len, (const uint8_t *)data + from, (size_t)k);
  r->len += k;
  return r->len < r->max;
}
static uint8_t *gb_rom_read(const char *path, long *len, char sha1[41]) {
  struct gb_rom r = {malloc(GB_ROM_MAX), 0, 0, GB_ROM_MAX};
  if (!r.bytes)
    return NULL;
  rom_read(path, gb_rom_take, &r);
  struct pd_sha1 h;
  pd_sha1_init(&h);
  pd_sha1_update(&h, r.bytes, (size_t)r.len);
  pd_sha1_hex(&h, sha1);
  *len = r.len;
  if (r.len > 0)
    return r.bytes;
  free(r.bytes);
  return NULL;
}

static void collection_gb(const struct game *g, const char *sav) {
  if (g->sha1Known && !pd_gbs_known(g->sha1))
    return;
  uint8_t bytes[PD_GBS_SIZE + 0x1000];
  FILE *f = fopen(sav, "rb");
  size_t n = f ? fread(bytes, 1, sizeof bytes, f) : 0;
  if (f)
    fclose(f);
  char sha1[41];
  long romLen = 0;
  uint8_t *rom = n ? gb_rom_read(g->path, &romLen, sha1) : NULL;
  struct pd_gbs_cart *cart = calloc(1, sizeof *cart);
  struct pd_gbs *save = calloc(1, sizeof *save);
  if (rom && cart && save && pd_gbs_cart_read(cart, sha1, rom, (size_t)romLen) && !pd_gbs_parse(save, cart, bytes, n)) {
    for (int i = 0; i < PD_GBS_PARTY + pd_gbs_boxes(save) * PD_GBS_BOX_SLOTS; i++) {
      int k = i - PD_GBS_PARTY;
      struct pd_gbm m;
      if (!pd_gbs_mon(save, k < 0 ? PD_AT_PARTY(i) : PD_AT_BOX(k / PD_GBS_BOX_SLOTS, k % PD_GBS_BOX_SLOTS), &m) || pd_gbm_egg(cart, &m) || pd_gbm_bad(cart, &m))
        continue;
      char name[48], where[16] = "PARTY";
      pd_gbm_nickname(cart, &m, name, sizeof name);
      if (k >= 0)
        snprintf(where, sizeof where, "BOX %d", k / PD_GBS_BOX_SLOTS + 1);
      collection_add(g->title, name, pd_gbm_level(cart, &m), pd_gbm_shiny(cart, &m), where);
    }
  }
  free(save);
  free(cart);
  free(rom);
}

/* Every game's save, wherever the game plays with it, then the DS saves in the folder that no game here goes with. */
#ifdef PD_N3DS_SAVES
/* The 3DS games whose saves the tools open: X to Alpha Sapphire, and Sun to Ultra Moon to look at. */
static bool n3ds_kind(const struct game *g, enum pd_ctr_kind *kind, char *sav, size_t size) {
  if (g->console != C_3DS)
    return false;
  const uint64_t title = n3ds_title_id(g->path);
  struct stat st;
  return pd_ctr_kind_of(title, kind) && n3ds_save_main(savesDir, title, sav, size) && !stat(sav, &st) && st.st_size > 0;
}
static bool is_n3ds_file(const char *path) {
  const char *dot = strrchr(path, '.');
  return dot && (!strcasecmp(dot, ".3ds") || !strcasecmp(dot, ".cci") || !strcasecmp(dot, ".cxi"));
}

static void collection_n3ds(const struct game *g, const char *sav) {
  uint8_t *bytes = malloc(PD_CTR_MOST);
  FILE *f = bytes ? fopen(sav, "rb") : NULL;
  const size_t n = f ? fread(bytes, 1, PD_CTR_MOST, f) : 0;
  if (f)
    fclose(f);
  struct pd_ctr_cart cart;
  if (n && n3ds_save_cart(g->path, 0, &cart)) {
    struct pd_ctr_save save;
    if (!pd_ctr_parse(&save, &cart, bytes, n)) {
      const int party = pd_ctr_party_count(&save), all = party + pd_ctr_boxes(&save) * PD_CTR_BOX_SLOTS;
      for (int i = 0; i < all; i++) {
        const int box = (i - party) / PD_CTR_BOX_SLOTS;
        struct pd_ctr_mon m;
        if (!pd_ctr_mon(&save, i < party ? PD_AT_PARTY(i) : PD_AT_BOX(box, (i - party) % PD_CTR_BOX_SLOTS), &m) || pd_ctm_bad(&m) || pd_ctm_egg(&m))
          continue;
        const char *species = pd_ctr_species_name(&cart, pd_ctm_species(&m));
        char name[PD_CTR_NAME], where[10] = "PARTY";
        pd_ctm_nickname(&m, name, sizeof name);
        if (i >= party)
          snprintf(where, sizeof where, "BOX %d", (box + 1) % 100);
        if (species)
          collection_add(g->title, name[0] ? name : species, pd_ctm_level(&cart, &m), pd_ctm_shiny(&m), where);
      }
      pd_ctr_close(&save);
    }
    pd_ctr_cart_free(&cart);
  }
  free(bytes);
}
#endif

static void collection_read(void *unused) {
  (void)unused;
  collCount = 0;
  static uint64_t seen[MAX_GAMES];
  int seenCount = 0;
  for (int gi = 0; gi < gameCount; gi++) {
    const struct game *g = &games[gi];
    char sav[PATH_MAX * 2];
    job_at(gi, gameCount);
#ifdef PD_N3DS_SAVES
    enum pd_ctr_kind kind;
    if (g->console == C_3DS ? !n3ds_kind(g, &kind, sav, sizeof sav) : (g->console != C_GBA && g->console != C_DS && !is_gb(g)) || !save_path(g, sav, sizeof sav))
#else
    if ((g->console != C_GBA && g->console != C_DS && !is_gb(g)) || !save_path(g, sav, sizeof sav))
#endif
      continue;
    uint64_t key = 1469598103934665603ull;
    for (const char *k = sav; *k; k++)
      key = (key ^ (unsigned char)*k) * 1099511628211ull;
    bool twice = false; // two copies of a game share a save
    for (int i = 0; i < seenCount; i++)
      twice |= seen[i] == key;
    if (twice)
      continue;
    if (seenCount < MAX_GAMES)
      seen[seenCount++] = key;
    if (g->console == C_GBA && !g->hack) // a hack's save is its own layout: read as retail's it would be someone else's Pokémon
      collection_gba(g, sav);
    else if (is_gb(g))
      collection_gb(g, sav);
    else if (g->console == C_DS)
      collection_ds(sav, g->title);
#ifdef PD_N3DS_SAVES
    else if (g->console == C_3DS)
      collection_n3ds(g, sav);
#endif
  }
  DIR *d = opendir(savesDir);
  struct dirent *e;
  while (d && (e = readdir(d))) {
    const char *dot = strrchr(e->d_name, '.');
    if (e->d_name[0] == '.' || !dot || strcasecmp(dot, ".sav"))
      continue;
    char path[PATH_MAX];
    snprintf(path, sizeof path, "%s/%s", savesDir, e->d_name);
    uint64_t key = 1469598103934665603ull;
    for (const char *k = path; *k; k++)
      key = (key ^ (unsigned char)*k) * 1099511628211ull;
    bool known = false;
    for (int i = 0; i < seenCount; i++)
      known |= seen[i] == key;
    if (!known)
      collection_ds(path, NULL);
  }
  if (d)
    closedir(d);
}
static void collection_open(void) {
  run_job("Reading your saves...", collection_read, NULL);
  collOrder = CO_SAVE;
  collShiny = false;
  coll_list();
}

static int coll_compare(const void *a, const void *b) {
  const struct collection_mon *x = &collMons[*(const int *)a], *y = &collMons[*(const int *)b];
  int d = collOrder == CO_NAME ? strcasecmp(x->name, y->name) : collOrder == CO_LEVEL ? y->level - x->level : 0;
  return d ? d : *(const int *)a - *(const int *)b;
}
static void coll_list(void) {
  int *grown = realloc(collShown, (size_t)(collCount ? collCount : 1) * sizeof *grown);
  collShownCount = 0;
  if (!grown)
    return;
  collShown = grown;
  for (int i = 0; i < collCount; i++)
    if (!collShiny || collMons[i].shiny)
      collShown[collShownCount++] = i;
  qsort(collShown, (size_t)collShownCount, sizeof *collShown, coll_compare);
  tool_list_reset();
}
static void collection_row(int i, struct tool_row *r) {
  const struct collection_mon *m = &collMons[collShown[i]];
  snprintf(r->text, sizeof r->text, "%s%s%s", m->name, m->shiny ? "  " : "", m->shiny ? pd_tr("SHINY") : "");
  char where[24];
  int box = 0;
  if (sscanf(m->where, "BOX %d", &box) == 1)
    snprintf(where, sizeof where, pd_tr("BOX %d"), box);
  else
    snprintf(where, sizeof where, "%s", pd_tr("PARTY"));
  snprintf(r->side, sizeof r->side, "Lv%d   %s   %s", m->level, where, m->game);
}
static void collection_draw(struct pd_canvas *c) {
  static const char *const ORDERS[CO_COUNT] = {"ORDER: GAME", "ORDER: NAME", "ORDER: LEVEL"};
  char right[32];
  snprintf(right, sizeof right, "%d", collShownCount);
  const struct tool_button b[2] = {{ORDERS[collOrder], 1, false, false}, {"SHINY ONLY", 2, collShiny, false}};
  tool_page(c, "POKéMON IN YOUR SAVES", right, collShownCount, collection_row,
            collCount ? "No shiny Pokémon in your saves." : "None of your games has a save with Pokémon yet.",
            collCount ? NULL
#ifdef PD_N3DS_SAVES
                      : "Play a game and save, then come back. Game Boy, GBA, DS and 3DS saves are read.",
#else
                      : "Play a game and save, then come back. Game Boy, GBA, Gen 4 and Gen 5 saves are read.",
#endif
            NULL, false, b, 2);
}

/* ---- TOOLS: the 3DS library's SAVE EDITOR and TRADE SAVES, drawn as a page of this window ----
 * The editor is the shared C one (3ds/core/pd_library_saves.c). It is given a view of this library's games that have a
 * save, and the host callbacks below read and write those files. The 3DS's two screens are panes side by side (lib_embed):
 * the touch screen's list on the left, the details beside it when the window has room. */
static struct pd_library toolLib;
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
  const char *dot = strrchr(file, '.');
  if (dot && !strcasecmp(dot, ".zip")) { // a Game Boy cart in one
    struct gb_rom r = {buf, -offset, 0, len};
    rom_read(file, gb_rom_take, &r);
    return r.len;
  }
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

/* The folder [save]'s backups are in: SAVES/pokedaisy-backups. A 3DS game's save is a "main" in a folder of its game's, so its
 * copies go where the host's do (main.c's n3ds_saves_backup, n3ds_backups.h), under 3DS. The length of the first part, 0 = too long. */
static size_t backups_of(const char *save, char *dir, size_t size) {
  const int root = snprintf(dir, size, "%s/pokedaisy-backups", savesDir);
  if (root < 0 || (size_t)root >= size)
    return 0;
  char sd[PATH_MAX + 32];
  const size_t sdLen = (size_t)snprintf(sd, sizeof sd, "%s/Azahar/sdmc/Nintendo 3DS/", savesDir);
  if (!strncmp(save, sd, sdLen)) {
    const int in = snprintf(dir + root, size - root, "/3DS");
    if (in < 0 || (size_t)in + 1 >= size - root)
      return 0;
    pd_n3ds_backups_tidy(dir);
    dir[root + in] = '/';
    if (!pd_n3ds_backup_path(save + sdLen, dir + root + in + 1, size - root - (size_t)in - 1))
      return 0;
    *strrchr(dir, '/') = 0;
  }
  return (size_t)root;
}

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
  char dir[PATH_MAX * 2];
  const size_t root = backups_of(path, dir, sizeof dir);
  struct stat st;
  bool there = root > 0;
  for (char *p = dir + root; there && *p; p++) // a 3DS game's folders in it
    if (*p == '/') {
      *p = 0;
      there = !(stat(dir, &st) && pd_mkdir(dir) && stat(dir, &st));
      *p = '/';
    }
  there = there && !(stat(dir, &st) && pd_mkdir(dir) && stat(dir, &st));
  if (!there) {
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
  char dst[PATH_MAX * 2 + 320], tmp[PATH_MAX * 2 + 330];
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

/* A write of several saves the power cut off, finished or undone (save_journal.h). Before anything reads a save. */
static void journal_path(char out[PATH_MAX + 32]) { snprintf(out, PATH_MAX + 32, "%s/" SAVE_JOURNAL_NAME, dataDir); }
bool library_saves_waiting(void) {
  char journal[PATH_MAX + 32];
  struct stat st;
  journal_path(journal);
  return !stat(journal, &st);
}
static void saves_recover(void) {
  char journal[PATH_MAX + 32];
  journal_path(journal);
  if (save_journal_recover(journal) == SAVE_JOURNAL_WAITING)
    fprintf(stderr, "PokeDaisy: a write of several saves was interrupted and one of them can't be reached: it waits\n");
}

/* [n] files written together: each still what was read, backed up (the Vault's file has copies of its own, vault_open), its
 * new bytes written beside it and read back, then put in place: all or none, whatever stops it (save_journal.h). false =
 * refused, with why. */
static bool saves_put(const struct save_write *files, int n, char *why, size_t whyLen);
static bool saves_write_files(const struct save_write *files, int n, char *why, size_t whyLen) {
  if (gamePlaying) {
    snprintf(why, whyLen, "Close the game first");
    return false;
  }
  return saves_put(files, n, why, whyLen);
}
/* The same with a game open, for a save no core has: GBA SLOT's alone. */
static bool saves_put(const struct save_write *files, int n, char *why, size_t whyLen) {
  if (n < 1 || n > SAVE_JOURNAL_FILES) {
    snprintf(why, whyLen, "Couldn't write the saves");
    return false;
  }
  for (int i = 0; i < n; i++)
    for (int k = 0; k < i; k++)
      if (!strcmp(files[i].path, files[k].path)) {
        snprintf(why, whyLen, "Pick two different saves");
        return false;
      }
  for (int i = 0; i < n; i++)
    if (!save_unchanged(files[i].path)) {
      snprintf(why, whyLen, "%s changed since it was read: open it again", file_name_of(files[i].path));
      return false;
    }
  for (int i = 0; i < n; i++)
    if (!files[i].vault && !save_backup_before_write(files[i].path)) {
      snprintf(why, whyLen, "Couldn't back up %s: nothing was written", file_name_of(files[i].path));
      return false;
    }
  char journal[PATH_MAX + 32];
  journal_path(journal);
  if (!save_journal_write(journal, files, n, why, whyLen))
    return false;
  for (int i = 0; i < n; i++)
    save_seen(files[i].path); // what's there now is what the tools hold
  return true;
}

static bool saves_write_all(int n, const char *const *paths, const uint8_t *const *bytes, const size_t *lens, char *why,
                            size_t whyLen) {
  struct save_write files[2];
  for (int i = 0; i < n && i < 2; i++)
    files[i] = (struct save_write){paths[i], bytes[i], lens[i], false};
  return saves_write_files(files, n > 2 ? 0 : n, why, whyLen);
}

/* The save the game itself plays with (library.c's save_path): PokeDaisy's own, a zip's by its ROM's name, else a shared
 * one; with none yet, the name the host would make. */
#ifdef PD_N3DS_SAVES
// Whether [bytes] are a save of the 3DS game at [rom].
static bool n3ds_own_save(const char *rom, const uint8_t *bytes, size_t len) {
  struct pd_ctr_cart cart;
  if (!n3ds_save_cart(rom, 0, &cart))
    return false;
  struct pd_ctr_save *save = calloc(1, sizeof *save);
  const bool own = save && !pd_ctr_parse(save, &cart, bytes, len);
  if (own)
    pd_ctr_close(save);
  free(save);
  pd_ctr_cart_free(&cart);
  return own;
}
#endif

static void tool_save_path(const char *romPath, char *out, size_t size) {
#ifdef PD_N3DS_SAVES
  if (is_n3ds_file(romPath)) {
    if (!n3ds_save_main(savesDir, n3ds_title_id(romPath), out, size))
      out[0] = 0; // the cart can't be read: no file by that name
    return;
  }
#endif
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

/* ---- GBA SLOT (pd_gba_slot.h): the GBA game in the DS's second slot, picked in the DS game's menu ---- */
static struct {
  char rom[PATH_MAX], save[PATH_MAX];
  const struct pd_save_layout *layout;
  uint8_t *file; // the save as it was read or last written, NULL = not one the DS game may change
  size_t len;
} slot;

struct slot_rom { uint8_t *bytes; size_t len, cap; };
static bool slot_rom_take(void *user, const void *data, size_t n) {
  struct slot_rom *r = user;
  if (r->len + n > 32u << 20)
    return false; // no GBA cart is bigger
  if (r->len + n > r->cap) {
    const size_t cap = r->len + n > 16u << 20 ? 32u << 20 : 16u << 20;
    uint8_t *more = realloc(r->bytes, cap);
    if (!more)
      return false;
    r->bytes = more, r->cap = cap;
  }
  memcpy(r->bytes + r->len, data, n);
  r->len += n;
  return true;
}

void library_gba_slot_close(void) {
  free(slot.file);
  memset(&slot, 0, sizeof slot);
}

bool library_gba_slot_open(const char *dsFile, uint8_t **rom, size_t *romLen, uint8_t **chip, size_t *chipLen) {
  library_gba_slot_close();
  struct stat st;
  // A trade the program was stopped in the middle of, and not put right since: the save may be about to change.
  if (!pd_game_gba_slot(savesDir, dsFile, slot.rom, sizeof slot.rom) || stat(slot.rom, &st) || library_saves_waiting())
    return false;
  struct slot_rom r = {0};
  char code[5] = "";
  if (rom_read(slot.rom, slot_rom_take, &r) && r.len > 0xC0)
    memcpy(code, r.bytes + 0xAC, 4);
  slot.layout = pd_save_layout_for(code);
  uint8_t *out = slot.layout ? malloc(PD_GBA_SLOT_CHIP) : NULL;
  if (!out) {
    free(r.bytes);
    return false;
  }
  tool_save_path(slot.rom, slot.save, sizeof slot.save);
  save_seen(slot.save); // what the write checks it against
  FILE *f = fopen(slot.save, "rb");
  if (f) {
    slot.file = malloc(PD_SAVE_MAX_SIZE + 1);
    slot.len = slot.file ? fread(slot.file, 1, PD_SAVE_MAX_SIZE + 1, f) : 0;
    if (ferror(f))
      slot.len = 0;
    fclose(f);
  }
  if (!pd_gba_slot_chip(slot.file, slot.len, slot.layout, out)) {
    fprintf(stderr, "GBA SLOT: %s has no sound save: the DS game sees one never saved on\n", file_name_of(slot.rom));
    free(slot.file);
    slot.file = NULL;
  }
  fprintf(stderr, "GBA SLOT: %s is in\n", file_name_of(slot.rom));
  *rom = r.bytes, *romLen = r.len, *chip = out, *chipLen = PD_GBA_SLOT_CHIP;
  return true;
}

bool library_gba_slot_store(const uint8_t *chip, size_t len, char *said, size_t saidLen) {
  char name[128], why[160] = "Can't write the save";
  const char *known = library_status_name(slot.rom);
  snprintf(name, sizeof name, "%s", known ? known : file_name_of(slot.rom));
  uint8_t *now = slot.file ? malloc(slot.len) : NULL;
  bool ok = now && pd_gba_slot_updated(slot.file, slot.len, slot.layout, chip, len, now);
  if (ok) {
    const struct save_write w = {slot.save, now, slot.len, false};
    ok = saves_put(&w, 1, why, sizeof why);
  }
  if (ok) {
    free(slot.file);
    slot.file = now;
    pd_trf(said, saidLen, "{0}'s save was updated too", name, NULL, NULL, NULL);
  } else {
    free(now);
    pd_trf(said, saidLen, "{0}'s save wasn't changed: {1}", name, pd_tr(why), NULL, NULL);
  }
  return ok;
}

/* The Vault's folder: a folder of its own in the saves folder, and once it has been made it stays where it is whatever the
 * saves folder becomes ([dataDir]'s vault-folder.txt, the app's Prefs.vaultDir). */
#define VAULT_FOLDER "pokedaisy-vault"
static bool vault_dir(char *out, size_t size) { // whether there was a Vault there before
  char note[PATH_MAX + 32];
  snprintf(note, sizeof note, "%s/vault-folder.txt", dataDir);
  FILE *f = fopen(note, "r");
  out[0] = 0;
  if (f && fgets(out, (int)size, f))
    out[strcspn(out, "\r\n")] = 0;
  if (f)
    fclose(f);
  if (out[0])
    return true;
  snprintf(out, size, "%s/" VAULT_FOLDER, savesDir);
  return false;
}
static void vault_dir_keep(const char *dir) {
  char note[PATH_MAX + 32], line[PATH_MAX + 32];
  snprintf(note, sizeof note, "%s/vault-folder.txt", dataDir);
  const int n = snprintf(line, sizeof line, "%s\n", dir);
  save_journal_publish(note, (const uint8_t *)line, (size_t)n);
}

static enum pd_library_vault tool_vault_read(void *ctx, bool startOver, uint8_t **bytes, size_t *len, char *where, size_t whereLen) {
  (void)ctx;
  char dir[PATH_MAX], file[PATH_MAX + 32];
  const bool known = vault_dir(dir, sizeof dir);
  snprintf(where, whereLen, "%s", dir);
  saves_recover();
  const enum pd_library_vault how = startOver ? vault_files_start_over(dir, bytes, len) : vault_files_open(dir, known, bytes, len);
  if (how > PD_LIBRARY_VAULT_RESTORED)
    return how;
  snprintf(file, sizeof file, "%s/" PD_VAULT_FILE, dir);
  save_seen(file); // what the write checks it against
  if (!known)
    vault_dir_keep(dir);
  return how;
}

static bool tool_vault_write(void *ctx, const uint8_t *vault, size_t vaultLen, const char *file, const uint8_t *bytes, size_t len, char *why,
                             size_t whyLen) {
  (void)ctx;
  char dir[PATH_MAX], vaultFile[PATH_MAX + 32], save[PATH_MAX];
  vault_dir(dir, sizeof dir);
  snprintf(vaultFile, sizeof vaultFile, "%s/" PD_VAULT_FILE, dir);
  struct save_write files[2] = {{vaultFile, vault, vaultLen, true}};
  if (file) {
    tool_save_path(file, save, sizeof save);
    files[1] = (struct save_write){save, bytes, len, false};
  }
  // The copy before is there since it was opened or last written: made again now if that one failed.
  if (!vault_files_backup(dir)) {
    snprintf(why, whyLen, "Couldn't back up the Vault: nothing was written");
    return false;
  }
  if (!saves_write_files(files, file ? 2 : 1, why, whyLen))
    return false;
  vault_files_backup(dir); // what went in has left its save: a copy of the Vault with it, right away
  return true;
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
static int dsSaveCount, dsStage, dsPickCount, dsPick[6];
static bool dsNoteRed; // dsNote says what went wrong
#define DS_MAX_MONS (24 * 30)
static struct ds_pick dsMons[DS_MAX_MONS];
static int dsMonCount;
static char dsGbaPath[PATH_MAX], dsSrcPath[PATH_MAX], dsDstPath[PATH_MAX], dsNote[160];
static struct pd_save dsGba;
static struct pd_ds_save dsSrc, dsDst;
static bool dsGbaOpen, dsSrcOpen, dsDstOpen;

static void ds_scan_file(const char *path, const char *label, const char *file) {
  if (dsSaveCount >= DS_MAX_SAVES)
    return;
  for (int i = 0; i < dsSaveCount; i++)
    if (!strcmp(dsSaves[i].path, path))
      return;
  FILE *f = fopen(path, "rb");
  if (!f)
    return;
  uint8_t *bytes = !fseek(f, 0, SEEK_END) && ftell(f) >= 0x80000 && !fseek(f, 0, SEEK_SET) ? malloc(0x80000) : NULL;
  bool ok = bytes && fread(bytes, 1, 0x80000, f) == 0x80000;
  fclose(f);
  struct pd_ds_save save;
  if (ok && !pd_ds_open(&save, bytes, 0x80000)) {
    struct ds_save_ref *ref = &dsSaves[dsSaveCount++];
    snprintf(ref->path, sizeof ref->path, "%s", path);
    snprintf(ref->label, sizeof ref->label, "%s", label ? label : save.l.label);
    snprintf(ref->file, sizeof ref->file, "%s", file);
    ref->gen5 = save.l.gen5;
    pd_ds_close(&save);
  }
  free(bytes);
}

/* The DS saves the list's games play with (wherever each one's is), then any other in the saves folder. */
static void ds_scan_saves(void) {
  dsSaveCount = 0;
  for (int i = 0; i < gameCount; i++) {
    char path[PATH_MAX * 2];
    if (games[i].console == C_DS && save_path(&games[i], path, sizeof path) && strlen(path) < PATH_MAX)
      ds_scan_file(path, games[i].title, file_name_of(path));
  }
  DIR *d = opendir(savesDir);
  if (!d)
    return;
  struct dirent *e;
  while ((e = readdir(d)) && dsSaveCount < DS_MAX_SAVES) {
    const char *dot = strrchr(e->d_name, '.');
    if (e->d_name[0] == '.' || !dot || strcasecmp(dot, ".sav"))
      continue;
    char path[PATH_MAX];
    snprintf(path, sizeof path, "%s/%s", savesDir, e->d_name);
    ds_scan_file(path, NULL, e->d_name);
  }
  closedir(d);
}

/* The GBA games Pal Park can take from: a retail one with a save. */
static int dsGbaGames[MAX_GAMES], dsGbaCount;
static void ds_scan_gba(void) {
  dsGbaCount = 0;
  for (int i = 0; i < gameCount; i++) {
    char path[PATH_MAX * 2];
    if (games[i].console == C_GBA && !games[i].hack && save_path(&games[i], path, sizeof path))
      dsGbaGames[dsGbaCount++] = i;
  }
}
static int ds_gba_rows(void) { return dsGbaCount; }
static int ds_gba_at(int row) { return row >= 0 && row < dsGbaCount ? dsGbaGames[row] : -1; }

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

static void ds_say(const char *text) {
  snprintf(dsNote, sizeof dsNote, "%s", pd_tr(text));
  dsNoteRed = true;
}

static bool ds_picked(int at) {
  for (int i = 0; i < dsPickCount; i++)
    if (dsPick[i] == at)
      return true;
  return false;
}

static void ds_toggle(void) {
  if (tl.cursor < 0 || tl.cursor >= dsMonCount)
    return;
  int at = dsMons[tl.cursor].at;
  for (int i = 0; i < dsPickCount; i++) {
    if (dsPick[i] != at)
      continue;
    for (int j = i; j + 1 < dsPickCount; j++)
      dsPick[j] = dsPick[j + 1];
    dsPickCount--;
    return;
  }
  if (dsPickCount >= 6) {
    ds_say("Six at a time: untick one first");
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

static void ds_scan_job(void *unused) {
  (void)unused;
  ds_scan_saves();
  ds_scan_gba();
}
static void ds_start(bool transfer) {
  ds_close_saves();
  run_job("Reading your saves...", ds_scan_job, NULL);
  dsPickCount = 0;
  dsNote[0] = 0;
  dsNoteRed = false;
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
    ds_say("Pal Park only takes Pokémon from FireRed, LeafGreen, Ruby, Sapphire and Emerald");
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
    ds_say("This GBA game's save layout isn't known");
    return false;
  }
  tool_save_path(games[gi].path, dsGbaPath, sizeof dsGbaPath);
  save_seen(dsGbaPath); // what the write checks it against
  FILE *f = fopen(dsGbaPath, "rb");
  if (!f) {
    ds_say("This game has no save yet");
    return false;
  }
  uint8_t bytes[PD_SAVE_MAX_SIZE];
  size_t n = fread(bytes, 1, sizeof bytes, f);
  bool bad = ferror(f) != 0;
  fclose(f);
  const char *why = bad ? "Couldn't read its save" : n ? pd_save_parse(&dsGba, bytes, n, layout) : "It's empty";
  if (why) {
    ds_say(why);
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
    ds_say(why);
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
    ds_say(why);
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
  ds_say(why);
  return false;
}

static void ds_apply_palpark(void) {
  if (dsPickCount != 6) { ds_say("Pick six Pokémon"); return; }
  if (!dsGbaOpen || !dsDstOpen) return;
  if (!pd_ds_national_dex(&dsDst)) { ds_say("The DS game needs its National Pokédex"); return; }
  if (gba_language(dsGbaCode) != pd_ds_trainer_language(&dsDst)) {
    ds_say("Pal Park only takes a GBA game in the DS game's language");
    return;
  }
  int dest[6], n = 0, start = pd_ds_current_box(&dsDst);
  for (int k = 0; k < dsDst.l.boxes && n < 6; k++) {
    int box = (start + k) % dsDst.l.boxes;
    for (int slot = 0; slot < 30 && n < 6; slot++)
      if (pd_ds_slot_empty(&dsDst, box, slot)) dest[n++] = box * 30 + slot;
  }
  if (n < 6) { ds_say("The DS PC has no room for six more"); return; }
  int version = pd_ds_palpark_version(dsGbaCode);
  uint8_t records[6][136];
  for (int i = 0; i < 6; i++) {
    struct pd_box_mon rec;
    if (!pd_save_record_at(&dsGba, dsPick[i], &rec)) { ds_say("There's no Pokémon there"); return; }
    const char *why = pd_ds_palpark_blocker(&rec);
    if (why) { ds_say(why); return; }
    why = pd_ds_palpark_record_for(&dsDst, &rec, version, records[i]);
    if (why) { ds_say(why); return; }
  }
  // From here the saves in memory change: a refusal ends the visit unwritten (DONE closes them), never half applied.
  for (int i = 0; i < 6; i++) {
    const char *why = pd_ds_put_record(&dsDst, dest[i] / 30, dest[i] % 30, records[i]);
    if (why) { ds_say(why); dsStage = DS_DONE; return; }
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
    ds_say("Six Pokémon went to Pal Park"), dsNoteRed = false;
  else if (why)
    ds_say(why);
  free(gbaOut);
  free(dsOut);
  dsStage = DS_DONE;
}

static void ds_apply_transfer(void) {
  if (dsPickCount != 6) { ds_say("Pick six Pokémon"); return; }
  if (!dsSrcOpen || !dsDstOpen) return;
  if (!pd_ds_national_dex(&dsDst)) { ds_say("The Black / White save needs its National Pokédex"); return; }
  int dest[6], n = 0, start = pd_ds_current_box(&dsDst);
  for (int k = 0; k < dsDst.l.boxes && n < 6; k++) {
    int box = (start + k) % dsDst.l.boxes;
    for (int slot = 0; slot < 30 && n < 6; slot++)
      if (pd_ds_slot_empty(&dsDst, box, slot)) dest[n++] = box * 30 + slot;
  }
  if (n < 6) { ds_say("The Gen 5 PC has no room for six more"); return; }
  struct pd_ds_mon mons[6];
  for (int i = 0; i < 6; i++) {
    if (!pd_ds_box_mon(&dsSrc, dsPick[i] / 30, dsPick[i] % 30, &mons[i]) || mons[i].empty) {
      ds_say("There's no Pokémon there");
      return;
    }
    const char *why = pd_ds_transfer_blocker(&mons[i], dsSrc.l.kind == PD_DS_HGSS);
    if (why) { ds_say(why); return; }
  }
  uint8_t records[6][136];
  for (int i = 0; i < 6; i++) {
    const char *why = pd_ds_transfer_record(mons[i].raw, records[i]);
    if (why) { ds_say(why); return; }
  }
  // From here the saves in memory change: a refusal ends the visit unwritten (DONE closes them), never half applied, and
  // never with the items handed back twice on a second try.
  for (int i = 0; i < 6; i++)
    if (mons[i].heldItem && !pd_ds_return_item(&dsSrc, mons[i].heldItem)) {
      ds_say("The Gen 4 bag has no room for their items");
      dsStage = DS_DONE;
      return;
    }
  for (int i = 0; i < 6; i++) {
    const char *why = pd_ds_put_record(&dsDst, dest[i] / 30, dest[i] % 30, records[i]);
    if (why) { ds_say(why); dsStage = DS_DONE; return; }
    pd_ds_register_caught(&dsDst, records[i]); // the Pokédex marks the Lab's arrivals make (PokeTransfer)
  }
  for (int i = 0; i < 6; i++) pd_ds_take_out(&dsSrc, dsPick[i] / 30, dsPick[i] % 30);
  uint8_t *srcOut = NULL, *dstOut = NULL;
  size_t srcLen = 0, dstLen = 0;
  const char *why = pd_ds_build(&dsSrc, &srcOut, &srcLen);
  if (!why) why = pd_ds_build(&dsDst, &dstOut, &dstLen);
  if (!why && ds_write_two(dsSrcPath, srcOut, srcLen, dsDstPath, dstOut, dstLen))
    ds_say("Six Pokémon went to Unova"), dsNoteRed = false;
  else if (why)
    ds_say(why);
  free(srcOut);
  free(dstOut);
  dsStage = DS_DONE;
}

static void ds_activate(void) {
  int n = ds_rows();
  dsNote[0] = 0;
  dsNoteRed = false;
  if (dsStage == DS_DONE) {
    tool_close();
    return;
  }
  if (!n)
    return;
  if (tl.cursor < 0 || tl.cursor >= n)
    tl.cursor = 0;
  switch (dsStage) {
    case DS_PAL_GAME: {
      int gi = ds_gba_at(tl.cursor);
      if (gi >= 0 && ds_load_gba(gi)) { dsStage = DS_PAL_MONS; dsPickCount = 0; tool_list_reset(); }
      break;
    }
    case DS_PAL_MONS:
      ds_toggle();
      break;
    case DS_PAL_SAVE: {
      int si = ds_save_at(tl.cursor, false);
      if (si >= 0 && ds_load_dest(si)) { dsStage = DS_PAL_CONFIRM; tool_list_reset(); }
      break;
    }
    case DS_PAL_CONFIRM:
      ds_apply_palpark();
      break;
    case DS_TR_GAME: {
      int si = ds_save_at(tl.cursor, false);
      if (si >= 0 && ds_load_source(si)) { dsStage = DS_TR_MONS; dsPickCount = 0; tool_list_reset(); }
      break;
    }
    case DS_TR_MONS:
      ds_toggle();
      break;
    case DS_TR_SAVE: {
      int si = ds_save_at(tl.cursor, true);
      if (si >= 0 && ds_load_dest(si)) { dsStage = DS_TR_CONFIRM; tool_list_reset(); }
      break;
    }
    case DS_TR_CONFIRM:
      ds_apply_transfer();
      break;
    default:
      break;
  }
}

/* Back a step: from the questions to the list before them, from the first one out of the tool. */
static void ds_back(void) {
  if (dsStage == DS_PAL_CONFIRM) dsStage = DS_PAL_SAVE;
  else if (dsStage == DS_TR_CONFIRM) dsStage = DS_TR_SAVE;
  else if (dsStage == DS_PAL_MONS) dsStage = DS_PAL_GAME;
  else if (dsStage == DS_TR_MONS) dsStage = DS_TR_GAME;
  else if (dsStage == DS_PAL_SAVE) dsStage = DS_PAL_MONS;
  else if (dsStage == DS_TR_SAVE) dsStage = DS_TR_MONS;
  else {
    tool_close();
    return;
  }
  dsNote[0] = 0;
  dsNoteRed = false;
  tool_list_reset();
}
/* The page's own button: on to the next step, the move itself, or closed when it's done. */
static void ds_next(void) {
  if (dsStage == DS_PAL_MONS || dsStage == DS_TR_MONS) {
    if (dsPickCount != 6) {
      ds_say("Pick six Pokémon");
      return;
    }
    dsStage = dsStage == DS_PAL_MONS ? DS_PAL_SAVE : DS_TR_SAVE;
    dsNote[0] = 0;
    tool_list_reset();
  } else if (dsStage == DS_PAL_CONFIRM)
    ds_apply_palpark();
  else if (dsStage == DS_TR_CONFIRM)
    ds_apply_transfer();
  else if (dsStage == DS_DONE)
    tool_close();
  else
    ds_activate();
}

static void ds_row(int i, struct tool_row *r) {
  const bool gen5 = dsStage == DS_TR_SAVE;
  switch (dsStage) {
    case DS_PAL_GAME:
      snprintf(r->text, sizeof r->text, "%s", games[ds_gba_at(i)].title);
      break;
    case DS_PAL_SAVE:
    case DS_TR_GAME:
    case DS_TR_SAVE: {
      int si = ds_save_at(i, gen5);
      if (si < 0)
        return;
      snprintf(r->text, sizeof r->text, "%s", dsSaves[si].label);
      snprintf(r->side, sizeof r->side, "%s", dsSaves[si].file);
      break;
    }
    case DS_PAL_MONS:
    case DS_TR_MONS:
      r->tick = ds_picked(dsMons[i].at) ? 2 : 1;
      snprintf(r->text, sizeof r->text, "%s%s%s", dsMons[i].name, dsMons[i].shiny ? "  " : "", dsMons[i].shiny ? pd_tr("SHINY") : "");
      {
        char box[24];
        snprintf(box, sizeof box, pd_tr("BOX %d"), dsMons[i].at / 30 + 1);
        snprintf(r->side, sizeof r->side, "Lv%d   %s", dsMons[i].level, box);
      }
      break;
    default:
      for (int k = 0; k < dsMonCount; k++)
        if (i < dsPickCount && dsMons[k].at == dsPick[i]) {
          snprintf(r->text, sizeof r->text, "%s", dsMons[k].name);
          snprintf(r->side, sizeof r->side, "Lv%d", dsMons[k].level);
        }
      break;
  }
}

static void ds_draw(struct pd_canvas *c) {
  const char *step, *empty = "", *empty2 = NULL;
  char right[48] = "";
  struct tool_button b[1];
  int bn = 0;
  switch (dsStage) {
    case DS_PAL_GAME:
      step = "THE GBA GAME THEY COME FROM";
      empty = "None of your GBA games has a save yet.";
      empty2 = "Pal Park moves six Pokémon from FireRed, LeafGreen, Ruby, Sapphire or Emerald's PC into a Gen 4 save.";
      break;
    case DS_TR_GAME:
      step = "THE GEN 4 GAME THEY COME FROM";
      empty = "No Gen 4 saves found.";
      empty2 = "Poké Transfer moves six Pokémon from HeartGold, SoulSilver or Platinum's PC into a Black or White save.";
      break;
    case DS_PAL_SAVE:
      step = "THE DS GAME THEY GO TO";
      empty = "No Gen 4 saves found.";
      empty2 = "They go to HeartGold, SoulSilver or Platinum, once it has the National Pokédex.";
      break;
    case DS_TR_SAVE:
      step = "THE GEN 5 GAME THEY GO TO";
      empty = "No Gen 5 saves found.";
      empty2 = "They go to Black, White or their sequels, once the game has the National Pokédex.";
      break;
    case DS_PAL_MONS:
    case DS_TR_MONS:
      step = "PICK SIX POKéMON";
      snprintf(right, sizeof right, pd_tr("%d of 6 picked"), dsPickCount);
      empty = "There are no Pokémon in this game's PC.";
      b[bn++] = (struct tool_button){"GO ON", 0, true, dsPickCount != 6};
      break;
    case DS_DONE:
      step = dsNoteRed ? "NOT MOVED" : "DONE";
      b[bn++] = (struct tool_button){"CLOSE", 0, true, false};
      break;
    default:
      step = "MOVE THESE SIX?";
      b[bn++] = (struct tool_button){"MOVE THEM", 0, true, false};
      break;
  }
  const char *note = dsNote[0] ? dsNote : dsStage == DS_PAL_CONFIRM || dsStage == DS_TR_CONFIRM ? "Both saves are backed up first." : NULL;
  tool_page(c, step, right, ds_rows(), ds_row, empty, empty2, note, dsNoteRed, b, bn);
}

static bool tool_read_card(void *ctx, const char *file, struct pd_game_card *out) {
  (void)ctx;
  (void)file;
  (void)out;
  return false;
}

static void tool_settings_changed(void *ctx) { (void)ctx; state_save(); }
static void tool_cache_changed(void *ctx) { (void)ctx; }

#ifdef PD_N3DS_SAVES
static bool tool_ctr_cart(void *ctx, const char *file, int language, struct pd_ctr_cart *out) {
  (void)ctx;
  return n3ds_save_cart(file, language, out);
}
#endif

static bool tool_has_save(void *ctx, const char *file) {
  (void)ctx;
  for (int i = 0; i < gameCount; i++)
    if (!strcmp(games[i].path, file)) {
      char path[PATH_MAX * 2];
#ifdef PD_N3DS_SAVES
      enum pd_ctr_kind kind;
      if (games[i].console == C_3DS)
        return n3ds_kind(&games[i], &kind, path, sizeof path);
#endif
      return save_path(&games[i], path, sizeof path);
    }
  return false;
}

/* A name typed for the editor (a nickname, a box): RENAME's field, which answers later - so the editor is told "not yet",
 * and asked again (lib_saves_typed) once Enter has been pressed, the answer ready. */
static bool toolTyping, toolTyped;
static int toolTypeMax;
static char toolTypeHint[48];
static bool tool_edit_text(void *ctx, const char *hint, const char *initial, int max, char *out, size_t outLen) {
  (void)ctx;
  if (toolTyped) {
    toolTyped = false;
    snprintf(out, outLen, "%s", renameText);
    return true;
  }
  snprintf(toolTypeHint, sizeof toolTypeHint, "%s", hint);
  snprintf(renameText, sizeof renameText, "%s", initial ? initial : "");
  toolTypeMax = max;
  toolTyping = renameOpen = true;
  return false;
}
static void tool_typed(bool keep) {
  toolTyping = renameOpen = false;
  if (!keep)
    return;
  toolTyped = true;
  lib_saves_typed(&toolLib);
  toolTyped = false;
}

#ifndef PD_SWITCH
static bool tool_copy_text(void *ctx, const char *text) {
  (void)ctx;
  return SDL_SetClipboardText(text) == 0;
}
#ifndef PD_UWP // Xbox's answers later, when the page has nothing to ask it any more
static bool tool_paste_text(void *ctx, char *out, size_t len) {
  (void)ctx;
  char *text = SDL_GetClipboardText();
  if (!text)
    return false;
  snprintf(out, len, "%s", text);
  SDL_free(text);
  return true;
}
#endif
#endif

/* ADD A CARD: the player's own Wonder Card file, in the computer's window (or the host's browser on a controller). */
static long tool_pick_card(void *ctx, uint8_t *buf, long max) {
  (void)ctx;
  const char *path = host && host->pickAny ? host->pickAny(pd_tr("Pick a Wonder Card (.pcd, .pgt or .pgf)"), LIB_PICK_CARD, NULL) : NULL;
  if (!path || !*path)
    return -1;
  FILE *f = fopen(path, "rb");
  const size_t n = f ? fread(buf, 1, (size_t)max, f) : 0;
  if (f)
    fclose(f);
  return (long)n;
}

/* LOOK AT A SAVE's files: only ever read. */
static long view_read(const char *path, uint8_t *buf, long max) {
  FILE *f = fopen(path, "rb");
  const size_t n = f ? fread(buf, 1, (size_t)max, f) : 0;
  if (f)
    fclose(f);
  return (long)n;
}
static long tool_pick_save(void *ctx, uint8_t *buf, long max) {
  (void)ctx;
  const char *path = host && host->pickAny ? host->pickAny(pd_tr("Pick a save file (SaveData.bin)"), LIB_PICK_BIN, NULL) : NULL;
  return path && *path ? view_read(path, buf, max) : -1;
}

/* LOOK IN A FOLDER: the folder and the ones in it, the near ones first, by the files' size alone. */
#define VIEW_FOLDERS 2000
#define VIEW_DEPTH 6
#define VIEW_SAVES 60
static char *viewFound[VIEW_SAVES];
static int viewFoundCount;
struct view_look {
  char *dirs[VIEW_FOLDERS];
  struct { dev_t dev; ino_t ino; } ids[VIEW_FOLDERS]; // a folder that links back to one before it is looked in once
  unsigned char deep[VIEW_FOLDERS];
  int count;
  bool (*wanted)(long);
};
static void view_look_run(void *arg) {
  struct view_look *k = arg;
  for (int i = 0; i < k->count && viewFoundCount < VIEW_SAVES; i++) {
    DIR *d = opendir(k->dirs[i]);
    for (struct dirent *e; d && (e = readdir(d)) && viewFoundCount < VIEW_SAVES;) {
      if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, ".."))
        continue;
      char path[PATH_MAX];
      struct stat st;
      if (snprintf(path, sizeof path, "%s/%s", k->dirs[i], e->d_name) >= (int)sizeof path || stat(path, &st))
        continue;
      if (S_ISDIR(st.st_mode)) {
        bool seen = false;
        for (int n = 0; st.st_ino && !seen && n < k->count; n++) // Windows has no such numbers (0)
          seen = k->ids[n].ino == st.st_ino && k->ids[n].dev == st.st_dev;
        if (!seen && k->deep[i] < VIEW_DEPTH && k->count < VIEW_FOLDERS && (k->dirs[k->count] = strdup(path))) {
          k->ids[k->count].dev = st.st_dev;
          k->ids[k->count].ino = st.st_ino;
          k->deep[k->count++] = k->deep[i] + 1;
        }
      } else if (S_ISREG(st.st_mode) && k->wanted((long)st.st_size) && (viewFound[viewFoundCount] = strdup(path)))
        viewFoundCount++;
    }
    if (d)
      closedir(d);
  }
}
static int by_path(const void *a, const void *b) { return strcasecmp(*(char *const *)a, *(char *const *)b); }
static int tool_find_saves(void *ctx, bool (*wanted)(long size), char (*places)[200], int max) {
  (void)ctx;
  const char *got = host && host->pickAny ? host->pickAny(pd_tr("LOOK IN A FOLDER"), LIB_PICK_FOLDER, NULL) : NULL;
  if (!got || !*got)
    return -1;
  struct view_look *k = calloc(1, sizeof *k);
  if (!k)
    return -1;
  while (viewFoundCount)
    free(viewFound[--viewFoundCount]);
  k->wanted = wanted;
  struct stat st;
  if ((k->dirs[0] = strdup(got)) && !stat(got, &st)) {
    k->ids[0].dev = st.st_dev;
    k->ids[0].ino = st.st_ino;
    k->count = 1;
  }
  const size_t root = strlen(got);
  run_job("Reading your saves...", view_look_run, k);
  qsort(viewFound, (size_t)viewFoundCount, sizeof *viewFound, by_path);
  const int n = viewFoundCount < max ? viewFoundCount : max;
  for (int i = 0; i < n; i++) { // its place in the folder, a long one's end
    const char *at = viewFound[i] + root;
    while (*at == '/')
      at++;
    if (strlen(at) > 199)
      for (at += strlen(at) - 199; (*at & 0xC0) == 0x80;)
        at++;
    snprintf(places[i], sizeof places[i], "%s", at);
  }
  for (int i = 0; i < VIEW_FOLDERS && k->dirs[i]; i++)
    free(k->dirs[i]);
  free(k);
  return n;
}
static long tool_found_save(void *ctx, int i, uint8_t *buf, long max) {
  (void)ctx;
  return i >= 0 && i < viewFoundCount ? view_read(viewFound[i], buf, max) : 0;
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
    .dsSaves = true,
#ifdef PD_N3DS_SAVES
    .ctr_cart = tool_ctr_cart,
#endif
    .has_save = tool_has_save,
    .vault_read = tool_vault_read,
    .vault_write = tool_vault_write,
    .pick_card = tool_pick_card,
    .pick_save = tool_pick_save,
    .find_saves = tool_find_saves,
    .found_save = tool_found_save,
#ifndef PD_SWITCH
    .copy_text = tool_copy_text,
#ifndef PD_UWP
    .paste_text = tool_paste_text,
#endif
#endif
};

static void tool_fill_game(struct pd_library_game *out, const struct game *g) {
  memset(out, 0, sizeof *out);
  out->file = g->path;
  out->supported = true; // these lists only hold games whose save is read
  snprintf(out->title, sizeof out->title, "%s", g->title);
  out->console = g->console == C_GBA ? PD_CONSOLE_GBA : g->console == C_GBC ? PD_CONSOLE_GBC : g->console == C_DS ? PD_CONSOLE_DS
                 : g->console == C_3DS ? PD_CONSOLE_3DS : PD_CONSOLE_GB;
  out->size = g->size;
  out->hack = g->hack;
  out->named = true;
  if (is_gb(g)) {
    // Which cart it is goes by its SHA-1 alone: worked out here if the list hasn't got to it yet.
    if (g->sha1Known)
      snprintf(out->sha1, sizeof out->sha1, "%s", g->sha1);
    else {
      long len;
      free(gb_rom_read(g->path, &len, out->sha1));
    }
    out->hack = !pd_gbs_known(out->sha1);
  } else if (g->console == C_GBA) {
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
  } else if (g->console == C_DS) {
    // The DS editor's too: the header's game code (IPKE, CPUE, IRBO, ...) at 0x0C.
    FILE *f = fopen(g->path, "rb");
    if (f) {
      uint8_t h[0x10];
      if (fread(h, 1, sizeof h, f) == sizeof h)
        memcpy(out->code, h + 0x0C, 4);
      fclose(f);
    }
    out->code[4] = 0;
    for (int i = 0; i < 4; i++)
      if (out->code[i] < 0x20 || out->code[i] > 0x7E)
        out->code[0] = 0;
  }
}

#ifdef PD_N3DS_SAVES
static const char *const N3DS_CODES[PD_CTR_KINDS][2] = {{"EKJ", "EK2"}, {"ECR", "ECL"}, {"BND", "BNE"}, {"A2A", "A2B"}};
static bool tool_fill_n3ds(struct pd_library_game *out, const struct game *g) {
  char path[PATH_MAX * 2];
  enum pd_ctr_kind kind;
  if (!n3ds_kind(g, &kind, path, sizeof path))
    return false;
  tool_fill_game(out, g);
  // The pairs' title ids go up by a hundred, the first of each the lower one.
  const uint32_t id = (uint32_t)n3ds_title_id(g->path);
  snprintf(out->code, sizeof out->code, "%s", N3DS_CODES[kind][id == 0x00055E00 || id == 0x0011C500 || id == 0x00175E00 || id == 0x001B5100]);
  return true;
}
#endif

static void tools_list(void *unused) { // the games with a save, which are all a tool has anything to open in
  (void)unused;
  for (int i = 0; i < gameCount && toolLib.count < PD_LIBRARY_MAX; i++) {
    char path[PATH_MAX * 2];
    job_at(i, gameCount);
#ifdef PD_N3DS_SAVES
    if (games[i].console == C_3DS) {
      if ((toolNow == TOOL_EDITOR || toolNow == TOOL_TRADE) && tool_fill_n3ds(&toolLib.games[toolLib.count], &games[i])) {
        toolLib.list.items[toolLib.count] = toolLib.count;
        toolLib.count++;
      }
      continue;
    }
#endif
    if (toolNow == TOOL_VIEW ? games[i].console != C_DS
                             : (games[i].console != C_GBA && games[i].console != C_DS && !is_gb(&games[i])) || !save_path(&games[i], path, sizeof path))
      continue; // only a game with a save has anything to open (LOOK AT A SAVE: a DS game is there for its sprites)
    tool_fill_game(&toolLib.games[toolLib.count], &games[i]);
    toolLib.list.items[toolLib.count] = toolLib.count;
    toolLib.count++;
  }
}
static void tools_start(int page) {
  lib_saves_reset();
  memset(&toolLib, 0, sizeof toolLib);
  toolLib.settings = &settings;
  toolLib.host = &toolHost;
  toolLib.columns = 4;
  toolLib.view = PD_VIEW_ALL;
  toolLib.batteryPct = -1;
  toolLib.page = page;
  toolLib.pickRow = toolLib.picked = -1;
  run_job("Reading your saves...", tools_list, NULL);
  toolLib.list.count = toolLib.count;
  toolTyping = toolTyped = false;
  lib_embed(LIB_W, LIB_H, TOP_W, lib_top_h);
}
static void tools_open(int page) {
  tools_start(page);
  lib_saves_open(&toolLib, page);
}

/* ---- PATCH A ROM: a .bps, the game it's made for and the folder the patched copy goes to, each
 * a row to pick, then PATCH. The game is found in the list by the size and checksum the patch carries, so most patches need
 * only their file. ---- */
enum { PS_FORM, PS_DONE };
enum { PR_PATCH, PR_ROM, PR_DIR, PR_COUNT };
static int patchStage;
static bool patchRed;
static char patchBps[PATH_MAX], patchRom[PATH_MAX], patchDir[PATH_MAX], patchOut[PATH_MAX], patchNote[256];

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

static void patch_say(const char *text, bool red) {
  snprintf(patchNote, sizeof patchNote, "%s", text);
  patchRed = red;
}

/* The game a .bps is made for, by the size and CRC32 in its footer: a file of the list, NULL = none of them. */
static const char *patch_find_rom(const char *bps) {
  FILE *f = fopen(bps, "rb");
  if (!f)
    return NULL;
  unsigned char head[32] = {0}, foot[12];
  size_t n = fread(head, 1, sizeof head, f);
  bool ok = n > 5 && !memcmp(head, "BPS1", 4) && !fseek(f, -12, SEEK_END) && fread(foot, 1, 12, f) == 12;
  fclose(f);
  if (!ok)
    return NULL;
  uint64_t size = 0, shift = 1;
  for (size_t i = 4; i < n; i++) { // the source's size, in the format's own variable-length number
    size += (head[i] & 0x7Fu) * shift;
    if (head[i] & 0x80)
      break;
    shift <<= 7;
    size += shift;
  }
  const uint32_t crc = foot[0] | foot[1] << 8 | foot[2] << 16 | (uint32_t)foot[3] << 24;
  for (int i = 0; i < gameCount; i++)
    if ((uint64_t)games[i].size == size && rom_crc_file(games[i].path) == crc)
      return games[i].path;
  return NULL;
}

struct patch_find { const char *bps, *rom; };
static void patch_find_run(void *arg) {
  struct patch_find *j = arg;
  j->rom = patch_find_rom(j->bps);
}
static void patch_set(int which, const char *path) {
  if (which == PR_PATCH) {
    snprintf(patchBps, sizeof patchBps, "%s", path);
    patch_say("", false);
    struct patch_find j = {path, NULL};
    run_job("Looking for the game it's for...", patch_find_run, &j);
    const char *rom = j.rom;
    if (rom) {
      snprintf(patchRom, sizeof patchRom, "%s", rom);
      if (!patchDir[0]) {
        snprintf(patchDir, sizeof patchDir, "%s", rom);
        patch_parent(patchDir);
      }
      patch_say("The game it's for is in your list.", false);
      tl.cursor = PR_DIR;
    } else {
      patchRom[0] = 0;
      patch_say("The game it's for isn't in your list: pick its ROM.", true);
      tl.cursor = PR_ROM;
    }
  } else if (which == PR_ROM) {
    snprintf(patchRom, sizeof patchRom, "%s", path);
    patch_say("", false);
    if (!patchDir[0]) {
      snprintf(patchDir, sizeof patchDir, "%s", path);
      patch_parent(patchDir);
    }
    tl.cursor = PR_DIR;
  } else
    snprintf(patchDir, sizeof patchDir, "%s", path);
}

static void patch_start(void) {
  patchStage = PS_FORM;
  patchBps[0] = patchRom[0] = patchDir[0] = patchOut[0] = 0;
  patch_say("", false);
}

static void patch_pick(int which) {
  static const char *const TITLES[PR_COUNT] = {"Pick a .bps patch", "Pick the ROM it's for", "Pick the folder the patched copy goes to"};
  if (!host || !host->pickAny)
    return;
  char start[PATH_MAX];
  snprintf(start, sizeof start, "%s", which == PR_DIR && patchDir[0] ? patchDir : gameCount ? games[0].path : dataDir);
  if (which != PR_DIR || !patchDir[0])
    patch_parent(start);
  const char *got = host->pickAny(pd_tr(TITLES[which]), which == PR_PATCH ? LIB_PICK_BPS : which == PR_ROM ? LIB_PICK_ROM : LIB_PICK_FOLDER,
                                  which == PR_PATCH ? NULL : start);
  if (got && *got) {
    char picked[PATH_MAX];
    snprintf(picked, sizeof picked, "%s", got);
    patch_set(which, picked);
  }
}

struct patch_job { char err[192]; bool ok; };
static void patch_job_run(void *arg) {
  struct patch_job *j = arg;
  j->ok = pd_bps_apply_to(patchRom, patchBps, patchDir[0] ? patchDir : NULL, patchOut, sizeof patchOut, j->err, sizeof j->err);
}
static void patch_run(void) {
  if (!patchBps[0] || !patchRom[0]) {
    patch_say(!patchBps[0] ? "Pick the patch first" : "Pick the ROM it's for", true);
    return;
  }
  struct patch_job j = {"", false};
  run_job("Patching the game...", patch_job_run, &j);
  if (j.ok) {
    char done[256];
    snprintf(done, sizeof done, pd_tr("Made %s"), file_name_of(patchOut));
    patch_say(done, false);
    patchStage = PS_DONE;
    tool_list_reset();
  } else
    patch_say(j.err[0] ? j.err : "The patch didn't apply", true);
}

static void patch_enter(void) {
  if (patchStage == PS_DONE) {
    tool_close();
    return;
  }
  if (patchStage == PS_FORM)
    patch_pick(tl.cursor);
}

static void patch_row(int i, struct tool_row *r) {
  static const char *const NAMES[PR_COUNT] = {"PATCH (.BPS)", "THE ROM IT'S FOR", "SAVE IT IN"};
  const char *v = i == PR_PATCH ? patchBps : i == PR_ROM ? patchRom : patchDir;
  snprintf(r->text, sizeof r->text, "%s", pd_tr(NAMES[i]));
  snprintf(r->side, sizeof r->side, "%s", *v ? file_name_of(v) : pd_tr(i == PR_DIR ? "THE ROM'S FOLDER" : "PICK ONE"));
}

static void patch_draw(struct pd_canvas *c) {
  const struct tool_button b[1] = {{patchStage == PS_DONE ? "CLOSE" : "PATCH", 0, true, patchStage == PS_FORM && (!patchBps[0] || !patchRom[0])}};
  tool_page(c, patchStage == PS_DONE ? "DONE" : "MAKE A PATCHED COPY OF A GAME", NULL, PR_COUNT, patch_row, "",
            NULL, patchNote[0] ? patchNote : "Your ROM isn't changed: the patch goes into a copy.", patchRed, b, 1);
}

/* ---- the save tools' panes ---- */

static uint32_t *panePx;
static size_t paneCap;
static int paneX, paneY; // the left pane's corner on the page, its own margin off
/* One of the 3DS's screens as a pane of the page at (x, y): drawn over what's behind it, its own [m] pixels of margin cut. */
static void pane_draw(struct pd_canvas *c, int x, int y, int w, int h, int m, void (*draw)(struct pd_library *, struct pd_canvas *)) {
  const int s = pd_scale_of(c), cw = c->w * s, ch = c->h * s, pw = (w + 2 * m) * s, ph = (h + 2 * m) * s;
  if ((size_t)pw * ph > paneCap) {
    uint32_t *p = realloc(panePx, (size_t)pw * ph * sizeof *p);
    if (!p)
      return;
    panePx = p;
    paneCap = (size_t)pw * ph;
  }
  for (int py = 0; py < ph; py++)
    for (int px = 0; px < pw; px++) {
      int cx = (x - m) * s + px, cy = (y - m) * s + py;
      cx = cx < 0 ? 0 : cx >= cw ? cw - 1 : cx;
      cy = cy < 0 ? 0 : cy >= ch ? ch - 1 : cy;
      panePx[py * pw + px] = c->px[cy * cw + cx];
    }
  struct pd_canvas p;
  pd_canvas_init_scaled(&p, w + 2 * m, h + 2 * m, panePx, s);
  draw(&toolLib, &p);
  for (int py = 0; py < h * s; py++) {
    const int cy = y * s + py;
    if (cy < 0 || cy >= ch || x < 0 || x + w > c->w)
      continue;
    memcpy(&c->px[cy * cw + x * s], &panePx[(py + m * s) * pw + m * s], (size_t)(w * s) * 4);
  }
}

static void tools_draw(struct pd_canvas *c) {
  const bool vault = toolNow == TOOL_VAULT, view = toolNow == TOOL_VIEW;
  void (*const top)(struct pd_library *, struct pd_canvas *) = view ? lib_view_draw_top : vault ? lib_vault_draw_top : lib_saves_draw_top;
  tool_area(860);
  int right = toolW * 45 / 100;
  right = right > 340 ? 340 : right < 230 ? 230 : right;
  int left = toolW - right - GAP;
  if (left < 264)
    left = toolW, right = 0;
  lib_embed(left + 8, contentH + 8, (right ? right : 384) + 16, contentH + 16); // each with the margin its screen keeps
  lib_hint = "";
  if (right)
    pane_draw(c, toolX + left + GAP, contentY, right, contentH, 8, top);
  else { // no room beside the list: its keys' line still comes from there
    static uint32_t *spare;
    static size_t spareCap;
    const size_t need = (size_t)(384 + 16) * (contentH + 16);
    if (need > spareCap) {
      uint32_t *p = realloc(spare, need * 4);
      if (p)
        spare = p, spareCap = need;
    }
    if (need <= spareCap) {
      struct pd_canvas p;
      pd_canvas_init(&p, 400, contentH + 16, spare);
      top(&toolLib, &p);
    }
  }
  if (view ? false : vault ? lib_vault_dialog() : lib_saves_dialog(&toolLib))
    pd_dim(c, 150); // the whole window behind a question, as any other of the list's windows
  lib_hits_clear();
  paneX = toolX - 4;
  paneY = contentY - 4;
  pane_draw(c, toolX, contentY, left, contentH, 4, view ? lib_view_draw : vault ? lib_vault_draw : lib_saves_draw);
}

/* ---- a tool opened, closed, its keys and the pointer ---- */

static const char *const TOOL_NAMES[TOOL_COUNT] = {"SAVE EDITOR", "TRADE SAVES", "PATCH A ROM", "COLLECTION", "PAL PARK",
                                                   "POKé TRANSFER", "LINK PLAY", "LOOK AT A SAVE", "VAULT"};
/* The VAULT isn't out yet: its card shows with PD_VAULT=1, or with a file named vault in the app folder's features/. */
static bool tools_vault_on(void) {
  static int on = -1;
  if (on < 0) {
    char mark[PATH_MAX + 32];
    struct stat st;
    const char *env = getenv("PD_VAULT");
    snprintf(mark, sizeof mark, "%s/features/vault", dataDir);
    on = env && *env ? *env != '0' : !stat(mark, &st);
  }
  return on;
}
static bool tool_saves(void) { return toolNow == TOOL_EDITOR || toolNow == TOOL_TRADE; }
/* The tools drawn by the pages of 3ds/core (pd_library_saves.c, _vault.c, _view.c) rather than by this file. */
static bool tool_paged(void) { return tool_saves() || toolNow == TOOL_VAULT || toolNow == TOOL_VIEW; }
/* How many cards TOOLS shows: the VAULT's, the last one, only once it's switched on (tools_vault_on). */
static int tools_shown(void) { return tools_vault_on() ? TOOL_COUNT : TOOL_COUNT - 1; }

static void tool_open(int tool) {
  toolNow = tool;
  tool_list_reset();
  if (tool == TOOL_EDITOR || tool == TOOL_TRADE)
    tools_open(tool == TOOL_EDITOR ? PD_PAGE_EDITOR : PD_PAGE_TRADE);
  else if (tool == TOOL_PATCH)
    patch_start();
  else if (tool == TOOL_COLLECTION)
    collection_open();
  else if (tool == TOOL_PAL || tool == TOOL_TRANSFER)
    ds_start(tool == TOOL_TRANSFER);
  else if (tool == TOOL_LINK)
    linkCount = 0;
  else if (tool == TOOL_VAULT) {
    tools_start(PD_PAGE_EDITOR);
    if (!lib_vault_open(&toolLib))
      toolNow = TOOL_NONE;
  } else if (tool == TOOL_VIEW) {
    tools_start(PD_PAGE_EDITOR);
    if (!lib_view_open(&toolLib))
      toolNow = TOOL_NONE;
  }
}

static void tool_close(void) {
  if (tool_saves())
    lib_saves_reset();
  if (toolNow == TOOL_VAULT)
    lib_vault_close();
  if (toolNow == TOOL_VIEW)
    lib_view_close();
  if (toolNow == TOOL_PAL || toolNow == TOOL_TRANSFER) {
    ds_close_saves();
    dsStage = DS_OFF;
  }
  const bool patched = toolNow == TOOL_PATCH && patchStage == PS_DONE;
  toolNow = TOOL_NONE;
  toolTyping = false;
  if (patched && host && host->rescan)
    host->rescan(); // the patched copy is a game of the list
}

/* Leaving from the rail or with START: an open save with changes asks first (its answer is toolLib.quit). */
static bool tool_leave(void) {
  if (tool_saves() && lib_saves_unsaved(&toolLib)) {
    lib_saves_ask_quit(&toolLib);
    return false;
  }
  if (toolNow == TOOL_VAULT && lib_vault_unsaved()) {
    lib_vault_ask_quit();
    return false;
  }
  tool_close();
  return true;
}

static void tool_back(void) {
  if (tool_saves()) {
    if (!lib_saves_busy(&toolLib))
      tool_close();
    else
      lib_saves_keys(&toolLib, PD_LIB_B);
  } else if (toolNow == TOOL_VAULT) {
    if (!lib_vault_busy())
      tool_close();
    else
      lib_vault_keys(&toolLib, PD_LIB_B);
  } else if (toolNow == TOOL_VIEW && lib_view_busy()) {
    lib_view_keys(&toolLib, PD_LIB_B);
  } else if (toolNow == TOOL_PAL || toolNow == TOOL_TRANSFER)
    ds_back();
  else
    tool_close();
}

static void tool_button(int id) {
  if (toolNow == TOOL_PATCH) {
    if (patchStage == PS_DONE)
      tool_close();
    else
      patch_run();
  } else if (toolNow == TOOL_COLLECTION) {
    if (id == 1)
      collOrder = (collOrder + 1) % CO_COUNT;
    else if (id == 2)
      collShiny = !collShiny;
    coll_list();
  } else if (toolNow == TOOL_LINK) {
    if (id == 1)
      linkCount = 0;
    else
      link_write();
  } else
    ds_next();
}

static void tool_row_act(void) {
  if (toolNow == TOOL_PATCH)
    patch_enter();
  else if (toolNow == TOOL_LINK)
    link_enter();
  else if (toolNow == TOOL_PAL || toolNow == TOOL_TRANSFER)
    ds_activate();
}

static void tool_keys(unsigned down) {
  if (tool_saves()) {
    if (down & (LIB_START | LIB_MENU))
      tool_leave();
    else if ((down & LIB_B) && !lib_saves_busy(&toolLib))
      tool_close();
    else
      lib_saves_keys(&toolLib, down);
    return;
  }
  if (toolNow == TOOL_VAULT) {
    if (down & (LIB_START | LIB_MENU))
      tool_leave();
    else if ((down & LIB_B) && !lib_vault_busy())
      tool_close();
    else
      lib_vault_keys(&toolLib, down);
    return;
  }
  if (toolNow == TOOL_VIEW) {
    if (down & (LIB_START | LIB_MENU))
      tool_close();
    else if (down & LIB_B)
      tool_back();
    else
      lib_view_keys(&toolLib, down);
    return;
  }
  if (down & LIB_MENU) {
    tool_close();
    return;
  }
  if (down & LIB_B) {
    tool_back();
    return;
  }
  if (toolNow == TOOL_COLLECTION) {
    if (down & LIB_X)
      tool_button(1);
    if (down & LIB_Y)
      tool_button(2);
    if (down & (LIB_X | LIB_Y))
      return;
  } else if (down & LIB_START) {
    tool_button(0);
    return;
  }
  if (toolNow == TOOL_LINK && (down & LIB_Y))
    tool_button(1);
  tool_list_keys(down);
  if ((down & LIB_A) && (tl.count || dsStage == DS_DONE))
    tool_row_act();
}

static void tool_pointer(int x, int y, bool click, int wheel) {
  const int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (tool_paged()) {
    const bool vault = toolNow == TOOL_VAULT, view = toolNow == TOOL_VIEW;
    if (wheel && view)
      lib_view_wheel(-wheel);
    else if (wheel && vault)
      lib_vault_wheel(&toolLib, -wheel);
    else if (wheel)
      lib_saves_wheel(&toolLib, -wheel);
    if (!click)
      return;
    const int at = lib_hit_at(x - paneX, y - paneY);
    const bool dialog = view ? false : vault ? lib_vault_dialog() : lib_saves_dialog(&toolLib);
    if (!dialog && h && h->action == LIB_HIT_BACK)
      tool_back();
    else if (at == HIT_SCROLL)
      lib_scroll_drag(y - paneY);
    else if (at && view)
      lib_view_tap(&toolLib, at);
    else if (at && vault)
      lib_vault_tap(&toolLib, at);
    else if (at)
      lib_saves_tap(&toolLib, at);
    return;
  }
  if (wheel)
    tl.follow = false, scroll_by(&tl.scroll, -wheel, tl.count * TOOL_ROW_H, tl.viewH);
  if (!click || !h)
    return;
  if (h->action == LIB_HIT_BACK)
    tool_back();
  else if (h->action == LIB_HIT_TOOL_BUTTON)
    tool_button(h->arg);
  else if (h->action == LIB_HIT_TOOL_ROW) {
    tl.cursor = h->arg;
    tool_row_act();
  }
}

static void tool_draw(struct pd_canvas *c) {
  if (tool_paged())
    tools_draw(c);
  else if (toolNow == TOOL_PATCH)
    patch_draw(c);
  else if (toolNow == TOOL_COLLECTION)
    collection_draw(c);
  else if (toolNow == TOOL_LINK)
    link_draw(c);
  else
    ds_draw(c);
}

#ifdef PD_RETROACHIEVEMENTS
static bool raPrompt, raPromptInput;
static struct pd_menu raPageMenu;
static const char *raRows[PD_RA_MAX_ROWS];
#endif
static char notice[256]; // a whole sentence in any language
static unsigned noticeUntil;
static void say_for(const char *text, unsigned ms);
static SDL_Thread *worker;
static SDL_atomic_t stopWorker, pauseWorker;
// Where the games were drawn last frame (for library_covers) and the content's place.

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
    "Platin", "Schwarze", "Weisse", "Weiße", "Kin", "Gin", "Aka", "Midori", "Ao", "Pikachu",
    "X", "Y", "Omega Ruby", "Alpha Sapphire", "Sun", "Moon", "Ultra Sun", "Ultra Moon"};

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

/* The retail DS carts by their header (CRC32 of its first 0x160 bytes: the title, the sizes, where each part is), whatever the
 * file is called. A hack built on one has another: none of the known ones share a retail cart's. */
static const uint32_t DS_RETAIL[] = {
    0x01A41356, 0x02D72917, 0x037A2F8D, 0x15CD7C07, 0x18863368, 0x1B1A44C9, 0x1D2B1604, 0x2042AECC,
    0x2D268604, 0x345B8D9B, 0x3A631784, 0x3E7B4318, 0x42904109, 0x45A9CE05, 0x485E7668, 0x510FAF3D,
    0x51253C1D, 0x51CF8636, 0x55D7D2AA, 0x57854D78, 0x6880B168, 0x689CC317, 0x6BF88C86, 0x7749DD46,
    0x787F54F1, 0x7A631C0F, 0x7EFA6183, 0x80F4E6F0, 0x88A90F6C, 0x8A20AEF7, 0x8AE9C715, 0x928AC43F,
    0x9453650F, 0x96436ECF, 0xA64DA749, 0xAE70680F, 0xBF1C7F4D, 0xBF7317FB, 0xC04CA0BE, 0xC3E00B4B,
    0xC758DC60, 0xCA5FA4E3, 0xCE1D4C5B, 0xD33B3A96, 0xD36CDC65, 0xD63F3454, 0xD8F827AD, 0xDE2B2E11,
    0xEB768273, 0xEE555EDB, 0xEF2EE3F2, 0xF0F072E7, 0xF34681FA, 0xFF35C65D, 0xFF5EDB64, 0xFFE685FA,
};

static bool ds_retail(const unsigned char *head) {
  const uint32_t crc = pd_crc32(head, 0x160);
  for (size_t i = 0; i < sizeof DS_RETAIL / sizeof *DS_RETAIL; i++)
    if (DS_RETAIL[i] == crc)
      return true;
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
  if (g->custom[0]) { // RENAME wins over every name the list would give it
    snprintf(g->title, sizeof g->title, "%s", g->custom);
    g->named = true;
    return;
  }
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
  g->hack = !g->dsRetail && !retail_name(tidy);
}

static void name_by_sha1(struct game *g) {
  const struct pd_game_entry *e = pd_game_entry_for(g->sha1);
  if (!e)
    return;
  if (!g->custom[0])
    snprintf(g->title, sizeof g->title, "%s", e->title);
  g->hack = strncmp(e->file, "Pokemon - ", 10) && strncmp(e->file, "Pocket Monsters - ", 18);
  g->named = true;
}

/* ---- the saved state: DATA/library.txt and the titles' cache ---- */

static void state_save(void) {
  FILE *f = fopen(stateFile, "w");
  if (!f)
    return;
  fprintf(f, "view=%d\nsort=%d\ngrid=%d\nfaces=%d\nseasonal=%s\ncrash_reports=%d\nbeta_updates=%d\n", view, sortBy, grid, faceColors, seasonalShown, crashReports,
          betaUpdates);
  if (setupDone)
    fprintf(f, "setup=1\n");
  for (int i = 0; i < gameCount; i++) {
    if (games[i].favSet)
      fprintf(f, "fav\t%d\t%s\n", games[i].fav, games[i].rom);
    if (games[i].played)
      fprintf(f, "played\t%llu\t%s\n", games[i].played, games[i].rom);
    if (games[i].added)
      fprintf(f, "added\t%lld\t%d\t%s\n", games[i].added, games[i].addedInitial, games[i].rom);
    if (games[i].hidden)
      fprintf(f, "hidden\t%s\n", games[i].rom);
    if (games[i].custom[0])
      fprintf(f, "name\t%s\t%s\n", games[i].rom, games[i].custom);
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
    else if (sscanf(line, "setup=%d", &v) == 1)
      setupDone = v == 1;
    else if (sscanf(line, "crash_reports=%d", &v) == 1 && v >= CRASH_ASK && v <= CRASH_OFF)
      crashReports = v;
    else if (sscanf(line, "beta_updates=%d", &v) == 1 && v >= -1 && v <= 1)
      betaUpdates = v;
    else if (!strncmp(line, "seasonal=", 9))
      snprintf(seasonalShown, sizeof seasonalShown, "%s", line + 9);
    else if (sscanf(line, "fav\t%d\t%255[^\n]", &v, file) == 2 && by_rom(file)) {
      by_rom(file)->fav = v != 0;
      by_rom(file)->favSet = true;
    } else if (sscanf(line, "played\t%llu\t%255[^\n]", &t, file) == 2 && by_rom(file))
      by_rom(file)->played = t;
    else if (sscanf(line, "hidden\t%255[^\n]", file) == 1 && by_rom(file))
      by_rom(file)->hidden = true;
    else if (!strncmp(line, "name\t", 5)) {
      char custom[96];
      struct game *g;
      if (sscanf(line, "name\t%255[^\t]\t%95[^\n]", file, custom) == 2 && (g = by_rom(file))) {
        snprintf(g->custom, sizeof g->custom, "%s", custom);
        name_game(g);
      }
    }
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

static bool seasonal_was_shown(int key) {
  for (const char *p = seasonalShown; *p; p += strspn(p, ",")) {
    char *end;
    if (strtol(p, &end, 10) == key)
      return true;
    if (end == p)
      break;
    p = end;
  }
  return false;
}

static void seasonal_mark_shown(int key) {
  if (!key || seasonal_was_shown(key))
    return;
  char before[sizeof seasonalShown];
  snprintf(before, sizeof before, "%s", seasonalShown);
  snprintf(seasonalShown, sizeof seasonalShown, before[0] ? "%d,%.30s" : "%d%s", key, before);
  // Only whole keys are kept: a cut one could read as another season's.
  int commas = 0;
  for (char *p = seasonalShown; *p; p++)
    if (*p == ',' && ++commas == 4) {
      *p = 0;
      break;
    }
}

// Once a season: the first time its window opens, offer its limited theme. The key is kept in library.txt so the notice is
// not repeated until the next window (Android's seasonal announcement, desktop's own copy).
static void seasonal_check(void) {
  if (getenv("POCKET_NO_SEASONAL") || setupOpen) // the host test: its scripted keys are the game list's; setup first
    return;
  const time_t now = time(NULL);
  for (int i = 0; i < pd_theme_count; i++) {
    const struct pd_theme *t = &pd_themes[i];
    if (!t->seasonal || !pd_theme_available(t, now) || settings.theme == t->id)
      continue;
    const int key = pd_theme_season_key(t, now);
    if (key && !seasonal_was_shown(key)) {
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

static bool curl_config_text(const char *text) {
  const char *tmp = getenv("TMPDIR");
  for (int at = 0; at < 3; at++) {
    const char *dir = at == 0 ? tmp : at == 1 ? "/tmp" : dataDir;
    if (!dir || !*dir)
      continue;
    snprintf(curlConfig, sizeof curlConfig, "%s/pokedaisy-curl-XXXXXX", dir);
    int fd = mkstemp(curlConfig); // 0600
    if (fd < 0)
      continue;
    const ssize_t n = (ssize_t)strlen(text);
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
#elif defined(_WIN32)
/* Windows: System32's curl.exe, started without a shell (CreateProcessW, every argument quoted by the C runtime's
 * rules); the key in a file in the user's own temp folder, never on the command line. */
static HANDLE curlProc;

static bool curl_config_text(const char *text) {
  char dir[MAX_PATH];
  DWORD n = GetTempPathA(sizeof dir, dir);
  if (!n || n >= sizeof dir || !GetTempFileNameA(dir, "pds", 0, curlConfig)) {
    curlConfig[0] = 0;
    return false;
  }
  FILE *f = fopen(curlConfig, "wb");
  bool ok = f && fputs(text, f) >= 0;
  if (f && fclose(f))
    ok = false;
  if (!ok) {
    remove(curlConfig);
    curlConfig[0] = 0;
  }
  return ok;
}

/* One argument onto a command line as the C runtime splits it: quoted, a quote and the backslashes before it doubled.
 * A newline (the -w format's) goes as curl's own \n escape. */
static void win_arg(char *line, size_t cap, const char *a) {
  size_t at = strlen(line);
  if (at + 3 >= cap)
    return;
  if (at)
    line[at++] = ' ';
  line[at++] = '"';
  for (const char *s = a; *s && at + 4 < cap; s++) {
    if (*s == '\n') {
      line[at++] = '\\', line[at++] = 'n';
      continue;
    }
    size_t slashes = 0;
    while (s[slashes] == '\\')
      slashes++;
    if (slashes) {
      bool beforeQuote = s[slashes] == '"' || !s[slashes];
      for (size_t i = 0; i < slashes * (beforeQuote ? 2 : 1) && at + 4 < cap; i++)
        line[at++] = '\\';
      s += slashes - 1;
      continue;
    }
    if (*s == '"')
      line[at++] = '\\';
    line[at++] = *s;
  }
  line[at++] = '"';
  line[at] = 0;
}

static int curl_run(const char *const *args, char **out) {
  if (out)
    *out = NULL;
  char exe[MAX_PATH];
  UINT len = GetSystemDirectoryA(exe, sizeof exe);
  if (!len || len + 10 >= sizeof exe)
    return -1;
  strcat(exe, "\\curl.exe");
  if (GetFileAttributesA(exe) == INVALID_FILE_ATTRIBUTES)
    return -1;
  char line[8192] = "";
  win_arg(line, sizeof line, exe);
  win_arg(line, sizeof line, "-K");
  win_arg(line, sizeof line, curlConfig);
  for (int i = 0; args[i]; i++)
    win_arg(line, sizeof line, args[i]);
  int wlen = MultiByteToWideChar(CP_UTF8, 0, line, -1, NULL, 0);
  wchar_t *wline = wlen > 0 ? malloc((size_t)wlen * sizeof *wline) : NULL;
  if (!wline || !MultiByteToWideChar(CP_UTF8, 0, line, -1, wline, wlen)) {
    free(wline);
    return -1;
  }
  SECURITY_ATTRIBUTES sa = {sizeof sa, NULL, TRUE};
  HANDLE rd = NULL, wr = NULL;
  if (out && !CreatePipe(&rd, &wr, &sa, 0)) {
    free(wline);
    return -1;
  }
  if (rd)
    SetHandleInformation(rd, HANDLE_FLAG_INHERIT, 0);
  STARTUPINFOW si = {.cb = sizeof si};
  if (out) {
    si.dwFlags = STARTF_USESTDHANDLES;
    si.hStdOutput = wr;
    si.hStdError = INVALID_HANDLE_VALUE;
    si.hStdInput = INVALID_HANDLE_VALUE;
  }
  PROCESS_INFORMATION pi;
  SDL_LockMutex(curlLock);
  BOOL started = !SDL_AtomicGet(&stopWorker) &&
                 CreateProcessW(NULL, wline, NULL, NULL, out != NULL, CREATE_NO_WINDOW, NULL, NULL, &si, &pi);
  if (started)
    curlProc = pi.hProcess;
  SDL_UnlockMutex(curlLock);
  free(wline);
  if (wr)
    CloseHandle(wr);
  if (!started) {
    if (rd)
      CloseHandle(rd);
    return -1;
  }
  CloseHandle(pi.hThread);
  if (out) {
    size_t used = 0, cap = 1 << 16;
    char *body = malloc(cap), drain[4096];
    bool whole = body != NULL;
    DWORD got;
    for (;;) {
      BOOL ok = whole ? ReadFile(rd, body + used, (DWORD)(cap - used - 1), &got, NULL) : ReadFile(rd, drain, sizeof drain, &got, NULL);
      if (!ok || !got)
        break;
      if (!whole)
        continue;
      used += got;
      if (used + 1 >= cap) {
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
    CloseHandle(rd);
    if (body)
      body[used] = 0;
    *out = body;
  }
  WaitForSingleObject(pi.hProcess, INFINITE);
  DWORD code = 255;
  GetExitCodeProcess(pi.hProcess, &code);
  SDL_LockMutex(curlLock);
  curlProc = NULL;
  SDL_UnlockMutex(curlLock);
  CloseHandle(pi.hProcess);
  int rc = (int)code;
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
  if (curlProc)
    TerminateProcess(curlProc, 255);
  SDL_UnlockMutex(curlLock);
}
#else
/* No curl (the Switch build stays offline): local covers still show; SteamGridDB downloads wait. */
static bool curl_config_text(const char *text) {
  (void)text;
  return false;
}
static int curl_run(const char *const *args, char **out) {
  (void)args;
  if (out)
    *out = NULL;
  return -1;
}
static void curl_kill(void) {}
#endif

static bool curl_config_write(void) { // SteamGridDB's: the key
  char text[256];
  snprintf(text, sizeof text, "header = \"Authorization: Bearer %s\"\n", sgdbKey);
  return curl_config_text(text);
}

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

/* ---- ScreenScraper (screenscraper.h): a game's facts and its box art, with the player's own account (DATA/
 * screenscraper.txt, its password not readable there: secret_file.h; never in a settings file or a bug report). Kept in DATA/media/: <file>.txt, or a
 * "not known" one asked again after a week, and <file>.png. ---- */

static char ssUser[96], ssPassword[96];
static char ssTryUser[96], ssTryPassword[96]; // typed at the sign-in, not checked yet
static SDL_atomic_t ssCheck;                  // 1 = the worker checks them, 2 = they're right, 3 = not ([ssSaid] why)
static SDL_atomic_t ssDone, ssTotal;          // the pass: games asked for of those to ask for
static const char *ssSaid;                    // what stopped a pass or the sign-in, for a notice (a pd_tr key)
static SDL_atomic_t ssSaying;

static void media_path(const struct game *g, const char *ext, char *out, size_t len) {
  const char *dot = strrchr(g->file, '.');
  snprintf(out, len, "%s/media/%.*s.%s", dataDir, (int)(dot ? dot - g->file : (long)strlen(g->file)), g->file, ext);
}

static void ss_login_file(char *out, size_t len) { snprintf(out, len, "%s/screenscraper.txt", dataDir); }
static void ss_login_load(void) {
  char path[PATH_MAX + 32];
  bool plain = false;
  ssUser[0] = ssPassword[0] = 0;
  ss_login_file(path, sizeof path);
  if (ss_built() && secret_file_load(path, "screenscraper", ssUser, sizeof ssUser, ssPassword, sizeof ssPassword, &plain) && plain)
    secret_file_save(path, "screenscraper", ssUser, ssPassword); // 1.7.3 beta 3 and older kept it as typed
}
static bool ss_login_save(void) {
  char path[PATH_MAX + 32];
  ss_login_file(path, sizeof path);
  return secret_file_save(path, "screenscraper", ssUser, ssPassword);
}

/* One request, its address (which carries both logins) in curl's private config: the body, and the HTTP code. [file]
 * instead: the answer goes there. NULL / false = no answer. Nothing here prints the address. */
static char *ss_request(const char *url, const char *file, int *http) {
  *http = 0;
  for (const char *p = url; *p; p++)
    if ((unsigned char)*p <= ' ' || *p == '"' || *p == '\\')
      return NULL;
  const size_t len = strlen(url) + 64;
  char *text = malloc(len);
  if (!text)
    return NULL;
  snprintf(text, len, "url = \"%s\"\ngloboff\nuser-agent = \"PokeDaisy\"\n", url);
  const bool ok = curl_config_text(text);
  memset(text, 0, len);
  free(text);
  if (!ok)
    return NULL;
  char *out = NULL;
  const char *const get[] = {"-sS", "--connect-timeout", "10", "--max-time", "40", "-w", "\n%{http_code}", NULL};
  const char *const save[] = {"-sS", "--connect-timeout", "10", "--max-time", "60", "-w", "\n%{http_code}", "-o", file, NULL};
  const int rc = curl_run(file ? save : get, &out);
  remove(curlConfig);
  char *nl = rc || !out ? NULL : strrchr(out, '\n');
  if (!nl) {
    free(out);
    return NULL;
  }
  *http = atoi(nl + 1);
  *nl = 0;
  return out;
}

/* A question to the API: its answer's code (ss_answer), 0 = no answer at all. */
static int ss_ask(const char *endpoint, const char *user, const char *password, const char *const *params, struct pc_json **json) {
  char url[2048];
  int http;
  *json = NULL;
  if (stopping() || !ss_url(url, sizeof url, endpoint, user, password, params))
    return 0;
  char *body = ss_request(url, NULL, &http);
  memset(url, 0, sizeof url);
  if (!body)
    return 0;
  const int code = ss_answer(http, body, json);
  free(body);
  return code;
}

/* The game, by its file, then by its name, then (a hack it doesn't list) the game it's built on: 200, 404 or what stopped
 * it (0 = no answer). */
static int ss_find(const struct game *g, struct ss_info *out) {
  static const char *const LANGS[] = {"en", "fr", "de", "it", "es", "pt", "pt", "ja", "ko", "zh"}; // by enum pd_lang
  const int l = pd_tr_language();
  const char *lang = l >= 0 && l < (int)(sizeof LANGS / sizeof *LANGS) ? LANGS[l] : "en";
  unsigned char head[0x144] = {0};
  const bool read = rom_head(g->path, head, sizeof head) == sizeof head;
  char code[5] = "", size[24] = "";
  if (read && (g->console == C_GBA || g->console == C_DS))
    memcpy(code, head + (g->console == C_DS ? 0x0C : 0xAC), 4);
  int systems[2] = {g->console == C_DS ? SS_DS : g->console == C_3DS ? SS_3DS : g->console == C_GC ? SS_GC : SS_GBA, 0};
  if (g->console == C_GB || g->console == C_GBC) { // listed under either: a Color-only cart under Color first
    systems[0] = head[0x143] == 0xC0 ? SS_GBC : SS_GB;
    systems[1] = systems[0] == SS_GBC ? SS_GB : SS_GBC;
  }
  if (!strcmp(g->file, g->rom)) // a zip's size isn't its ROM's
    snprintf(size, sizeof size, "%ld", g->size);
  const struct pd_game_entry *e = g->workerSha1[0] ? pd_game_entry_for(g->workerSha1) : NULL;
  const char *const titles[2] = {e ? e->title : ds_english(g) ? ds_english(g) : g->title, g->console == C_GBA ? ss_base_title(code) : NULL};
  for (int step = 0; step < 3; step++)
    for (int i = 0; i < 2 && systems[i]; i++) {
      char system[8], query[160] = "";
      snprintf(system, sizeof system, "%d", systems[i]);
      const char *title = step ? titles[step - 1] : NULL;
      if (step && !title)
        continue;
      if (step)
        ss_query(title, query, sizeof query);
      const char *const byRom[] = {"systemeid", system, "romtype", "rom", "sha1", g->workerSha1, "romnom", g->rom, "romtaille", size, NULL};
      const char *const byName[] = {"systemeid", system, "recherche", query, NULL};
      struct pc_json *json;
      const int got = ss_ask(step ? "jeuRecherche.php" : "jeuInfos.php", ssUser, ssPassword, step ? byName : byRom, &json);
      const bool found = got == 200 && (step ? ss_search(json, title, code[3], lang, out) : ss_game(json, code[3], lang, out));
      pc_json_free(json);
      if (found)
        return 200;
      if (got != 200 && got != 404)
        return got;
    }
  return 404;
}

static bool ss_host_ok(const char *url) { // the address of a picture carries the logins: ScreenScraper's own servers only
  const char *api = getenv("POCKET_SS_URL");
  if (api && !strncmp(url, api, strlen(api)))
    return true;
  if (strncmp(url, "https://", 8))
    return false;
  const char *host_ = url + 8, *end = strchr(host_, '/');
  static const char OURS[] = "screenscraper.fr";
  const size_t n = end ? (size_t)(end - host_) : 0, m = sizeof OURS - 1;
  return n >= m && !strncmp(end - m, OURS, m) && (n == m || end[-(long)m - 1] == '.') && !memchr(host_, '@', n);
}

/* A cover of the player's own (REPLACE COVER) or their frontend's stays: only ours and SteamGridDB's give way. */
static bool ss_cover_wanted(const struct game *g) {
  char ours[PATH_MAX + 16];
  snprintf(ours, sizeof ours, "%s/covers/", dataDir);
  return !g->coverPath[0] || (!strncmp(g->coverPath, ours, strlen(ours)) && !strstr(g->coverPath + strlen(ours), ".own.png"));
}

static void ss_stopped(const char *why) {
  ssSaid = why;
  SDL_AtomicSet(&ssSaying, 1);
}

static void ss_pass(void) {
  if (SDL_AtomicGet(&ssCheck) == 1) { // the sign-in's: is it an account?
    struct pc_json *json;
    char name[96] = "";
    int used = 0, most = 0;
    const int code = ss_ask("ssuserInfos.php", ssTryUser, ssTryPassword, NULL, &json);
    const bool ok = code == 200 && ss_account(json, name, sizeof name, &used, &most);
    pc_json_free(json);
    if (SDL_AtomicGet(&stopWorker))
      return;
    if (!ok)
      ssSaid = ss_reason(code == 200 || code == 404 ? 401 : code);
    else {
      snprintf(ssUser, sizeof ssUser, "%s", ssTryUser);
      snprintf(ssPassword, sizeof ssPassword, "%s", ssTryPassword);
    }
    SDL_AtomicSet(&ssCheck, ok ? 2 : 3);
    if (!ok)
      return;
  }
  if (!ssUser[0])
    return;
  char path[PATH_MAX * 2], png[PATH_MAX * 2], tmp[PATH_MAX * 2 + 8];
  snprintf(path, sizeof path, "%s/media", dataDir);
  pd_mkdir(path);
  const long long now = (long long)time(NULL);
  struct ss_info info;
  int total = 0;
  for (int pass = 0; pass < 2; pass++) { // counted, then asked for
    if (pass) {
      SDL_AtomicSet(&ssDone, 0);
      SDL_AtomicSet(&ssTotal, total);
    }
    for (int i = 0, failed = 0; i < gameCount && !stopping(); i++) {
      struct game *g = &games[i];
      media_path(g, "txt", path, sizeof path);
      if (ss_info_read(path, &info) && (info.found || now - info.checked < 7 * 86400))
        continue;
      if (!pass) {
        total++;
        continue;
      }
      SDL_AtomicAdd(&ssDone, 1);
      const int code = ss_find(g, &info);
      if (code != 200 && code != 404) {
        if (SDL_AtomicGet(&stopWorker))
          return;
        fprintf(stderr, "ScreenScraper: %s: %s\n", g->file, ss_reason(code));
        if (ss_fatal(code) || ++failed >= 3) {
          ss_stopped(ss_reason(code));
          SDL_AtomicSet(&ssTotal, 0);
          return;
        }
        continue;
      }
      failed = 0;
      if (code == 404)
        memset(&info, 0, sizeof info);
      fprintf(stderr, "ScreenScraper: %s: %s\n", g->file, info.found ? info.name : "not known there");
      info.checked = now;
      media_path(g, "png", png, sizeof png);
      if (info.found && info.box[0] && ss_host_ok(info.box)) {
        int http = 0;
        snprintf(tmp, sizeof tmp, "%s.tmp", png);
        free(stopping() ? NULL : ss_request(info.box, tmp, &http));
        memset(info.box, 0, sizeof info.box);
        // A picture it doesn't have comes as a line of text.
        if (http != 200) {
          remove(tmp);
          continue; // asked again at the next start
        }
        uint32_t *px = malloc((size_t)COVER * COVER * 4);
        if (!px || !cover_png_square(tmp, COVER, px, true)) { // not a picture: the game has no box then
          remove(tmp);
          free(px);
        } else {
          remove(png); // Windows' rename won't replace one
          const bool kept = !rename(tmp, png);
          if (kept && ss_cover_wanted(g)) {
            g->ssPx = px;
            SDL_MemoryBarrierRelease();
            SDL_AtomicSet(&g->ssState, 1);
          } else
            free(px);
        }
      }
      ss_info_write(path, &info);
    }
  }
  SDL_AtomicSet(&ssTotal, 0);
}

/* ---- the worker: covers, then hashes ---- */

static SDL_atomic_t workerRunning; // the pass below is going: REPLACE COVER's search waits for it (one curl config)
static int work_pass(void);
static int work(void *unused) {
  (void)unused;
  SDL_AtomicSet(&workerRunning, 1);
  const int r = work_pass();
  SDL_AtomicSet(&workerRunning, 0);
  return r;
}
static int work_pass(void) {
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
    // DS carts run to 512 MB and 3DS ones to 4 GB: they go by their file name.
    if (g->console == C_DS || g->console == C_3DS || SDL_AtomicGet(&g->hashed))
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
  ss_pass(); // first for covers, as in the app
  // No art from the firmware: SteamGridDB's, with the player's key. ".none" only once it answered there's nothing.
  bool config = sgdbKey[0] && curl_config_write();
  for (int i = 0, failed = 0; config && i < gameCount && !stopping(); i++) {
    struct game *g = &games[i];
    if (SDL_AtomicGet(&g->coverState) != CS_NONE || SDL_AtomicGet(&g->ssState))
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
  case V_3DS: return g->console == C_3DS;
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

static void worker_start(void) {
  SDL_AtomicSet(&stopWorker, 0);
  SDL_AtomicSet(&pauseWorker, 0);
  if (!curlLock)
    curlLock = SDL_CreateMutex();
  worker = gameCount && curlLock ? SDL_CreateThread(work, "library", NULL) : NULL;
}
static void pick_close(void);
static void worker_stop(void) {
  pick_close(); // REPLACE COVER's search too
  if (!worker)
    return;
  SDL_AtomicSet(&stopWorker, 1);
  curl_kill(); // a download in flight ends now, not at its timeout
  SDL_WaitThread(worker, NULL);
  worker = NULL;
  SDL_AtomicSet(&ssTotal, 0);
}

static void say_for(const char *text, unsigned ms);
void library_prepare(const char *data, const char *saves) {
  snprintf(dataDir, sizeof dataDir, "%s", data);
  snprintf(savesDir, sizeof savesDir, "%s", saves);
  snprintf(stateFile, sizeof stateFile, "%s/library.txt", data);
  snprintf(titlesFile, sizeof titlesFile, "%s/library-titles.txt", data);
  snprintf(settingsFile, sizeof settingsFile, "%s/pokedaisy/settings.ini", saves);
  // The cores' own settings (the companion's DARK MODE, THEME, ASPECT): one look in the library and the games. The first
  // start writes them with EXPAND: a handheld's games fill its screen (the cores' own default is ORIGINAL, for any frontend).
  if (!pd_settings_load(&settings, settingsFile)) {
    settings.aspect = PD_ASPECT_EXPAND;
    // A new install starts on VIEW MODERN and the computer's own DARK MODE, as the app's does.
    pd_view_pick(&settings, true);
    settings.darkAuto = true;
    look_save();
  }
  static bool asked;
  if (asked)
    library_system_dark();
  else // before the first picture, so it doesn't come up light and turn dark
    dark_follow(settings.darkAuto ? pd_system_dark() : -1);
  asked = true;
  pd_look_apply(NULL, &settings);
}
static char *const *openPaths;
static int openCount;
static void open_games(void *unused) { // library_open's slow half, on the host's job thread: every game's file looked into
  (void)unused;
  for (int i = 0; i < openCount && gameCount < MAX_GAMES; i++) {
    job_at(i, openCount);
    const char *file = strrchr(openPaths[i], '/') ? strrchr(openPaths[i], '/') + 1 : openPaths[i];
    char rom[256];
    if (!rom_name(openPaths[i], rom, sizeof rom))
      snprintf(rom, sizeof rom, "%s", file);
    if (by_rom(rom)) // the same game in DATA/roms and a firmware folder, or loose and zipped: the first one listed
      continue;
    struct game *g = &games[gameCount++];
    snprintf(g->path, sizeof g->path, "%s", openPaths[i]);
    snprintf(g->file, sizeof g->file, "%s", file);
    snprintf(g->rom, sizeof g->rom, "%s", rom);
    const char *ext = strrchr(g->rom, '.');
    g->console = !ext ? C_GBA : !strcasecmp(ext, ".nds") ? C_DS
                 : !strcasecmp(ext, ".3ds") || !strcasecmp(ext, ".cci") || !strcasecmp(ext, ".cxi") ? C_3DS
                 : !strcasecmp(ext, ".iso") || !strcasecmp(ext, ".gcm") || !strcasecmp(ext, ".ciso") || !strcasecmp(ext, ".rvz") ||
                   !strcasecmp(ext, ".gcz") || !strcasecmp(ext, ".wbfs") || !strcasecmp(ext, ".wia") || !strcasecmp(ext, ".tgc") ? C_GC
                 : !strcasecmp(ext, ".gbc") ? C_GBC
                 : !strcasecmp(ext, ".gb") ? C_GB
                                           : C_GBA;
    g->size = file_size(g->path, &g->mtime);
    name_game(g);
    check_saves(g);
  }
}
static void open_covers(void *unused) { // the other: the scraped lists and the covers there are already
  (void)unused;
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
  ss_login_load();
  for (int i = 0; i < gameCount; i++) {
    job_at(i, gameCount);
    struct game *g = &games[i];
    snprintf(g->coverFile, sizeof g->coverFile, "%s/%.*s.png", covers, (int)(strrchr(g->file, '.') ? strrchr(g->file, '.') - g->file : (long)strlen(g->file)), g->file);
    char own[PATH_MAX + 8];
    snprintf(own, sizeof own, "%.*s.own.png", (int)strlen(g->coverFile) - 4, g->coverFile);
    if (is_png(own)) // REPLACE COVER's, over every other
      snprintf(g->coverPath, sizeof g->coverPath, "%s", own);
    cover_guess(g);
    char box[PATH_MAX + 8];
    snprintf(box, sizeof box, "%.*s.box.png", (int)strlen(g->coverFile) - 4, g->coverFile);
    char media[PATH_MAX * 2];
    media_path(g, "png", media, sizeof media);
    if (!g->coverPath[0] && is_png(media)) { // ScreenScraper's, first
      snprintf(g->coverPath, sizeof g->coverPath, "%s", media);
      g->coverFit = true;
    } else if (!g->coverPath[0] && is_png(g->coverFile)) // fetched before
      snprintf(g->coverPath, sizeof g->coverPath, "%s", g->coverFile);
    else if (!g->coverPath[0] && is_png(box)) {
      snprintf(g->coverPath, sizeof g->coverPath, "%s", box);
      g->coverFit = true;
    }
    if (g->console == C_DS) {
      unsigned char h[0x160];
      if (rom_head(g->path, h, sizeof h) == sizeof h) {
        memcpy(g->code, h + 0x0C, 4);
        if ((g->dsRetail = ds_retail(h)))
          g->hack = false;
      }
    }
    SDL_AtomicSet(&g->coverState, g->coverPath[0] ? CS_PATH : CS_NONE);
  }
}
/* The picked game stays picked when the list is read again (a folder added, REFRESH). */
static char keepPicked[PATH_MAX];
static int keepView = -1;
static bool refreshSay;
static int foldersAgain = -1;
void library_open(char *const *paths, int count, const char *data, const char *saves, const struct lib_host *h) {
  if (games && selected >= 0 && selected < shownCount) {
    snprintf(keepPicked, sizeof keepPicked, "%s", games[shown[selected]].path);
    keepView = view;
  }
  library_close();
  searchOpen = false;
  query[0] = 0;
  host = h;
  library_prepare(data, saves);
  games = calloc((size_t)(count < MAX_GAMES ? count : MAX_GAMES), sizeof *games);
  gameCount = 0;
  openPaths = paths, openCount = games ? count : 0;
#ifdef PD_UPDATES
  // Once a run, by itself in a release's own folder only; a scripted run (POCKET_KEYS) asks no one but a test's own server.
  static bool looked;
  if (!looked && (getenv("POCKET_UPDATE_URL") || (update_packaged() && !getenv("POCKET_KEYS")))) {
    looked = true;
    update_look(false);
  }
#endif
  opens_follow();
  run_job("Looking at your games...", open_games, NULL);
  // A new install (no library.txt yet) opens on the first-time setup; POCKET_NO_SETUP: the host tests' scripted keys.
  FILE *had = fopen(stateFile, "r");
  if (had)
    fclose(had);
  state_load();
  if (!had && !setupDone && !setupOpen && !getenv("POCKET_NO_SETUP"))
    setup_start(false);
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
  run_job("Looking at your games...", open_covers, NULL);
  if (keepView >= 0)
    view = keepView;
  relist();
  for (int i = 0; keepPicked[0] && i < shownCount; i++)
    if (!strcmp(games[shown[i]].path, keepPicked))
      selected = i;
  keepPicked[0] = 0;
  keepView = -1;
  if (refreshSay) {
    char n[48], text[160];
    snprintf(n, sizeof n, pd_tr(gameCount == 1 ? "%d game" : "%d games"), gameCount);
    PD_TRF1(text, "Library refreshed: {0}", n);
    say(text);
  }
  refreshSay = false;
  if (foldersAgain >= 0) // a FOLDERS page was open: with the list's own numbers now
    library_folders(foldersAgain);
  foldersAgain = -1;
  worker_start();
  if (pd_bug_crash_pending() && !bugAsk) { // the last session crashed: asked once, as the list opens
    if (crashReports == CRASH_ASK) {
      bugAsk = ASK_CRASH;
      menuCursor = 0;
    } else {
      if (crashReports == CRASH_ALWAYS) {
        pd_bug_send(true);
        say_for("PokeDaisy closed unexpectedly last time: sending a report...", 60000);
      }
      pd_bug_crash_asked();
    }
  }
}

void library_close(void) {
  // A closed library starts fresh if a host opens it again: no page or overlay left from the last one.
  toolNow = TOOL_NONE;
  toolTyping = false;
  bugTyping = 0;
  ds_close_saves();
  dsStage = DS_OFF;
  supportWin.open = updateWin.open = false;
  menuOpen = closeAsk = importAsk = seasonalAsk = cheatsOpen = cheatFormOpen = renameOpen = restoreOpen = packOpen = false;
  sfStage = SF_OFF;
  page = P_GAMES;
  focus = F_GAMES;
  railCursor = toolCursor = 0;
  worker_stop();
  for (int i = 0; games && i < gameCount; i++) {
    free(games[i].coverPx);
    free(games[i].ownPx);
    if (SDL_AtomicGet(&games[i].ssState) == 1)
      free(games[i].ssPx);
  }
  free(games);
  games = NULL;
  gameCount = shownCount = 0;
}

bool library_settings_open(void) { return page == P_SETTINGS && toolNow == TOOL_NONE; }
void library_show_settings(void) {
  page = railCursor = P_SETTINGS;
  focus = F_GAMES;
}

void library_pause(bool paused) {
  SDL_AtomicSet(&pauseWorker, paused);
  gamePlaying = paused; // a game is open: its core owns the save, so the tools write none
}

/* What the support window was told. A site: its page in the browser, or its code where there's none (a handheld, the Switch). */
static void support_chosen(int what) {
  if (what == PD_SUPPORT_NOTHING)
    return;
  support_answer(what == PD_SUPPORT_CHOSE_NO ? PD_SUPPORT_NO_THANKS : what == PD_SUPPORT_CHOSE_SUPPORTER ? PD_SUPPORT_SUPPORTER : PD_SUPPORT_LATER);
  const int site = what - PD_SUPPORT_CHOSE_SITE;
  if (site >= 0 && !(host && host->openUrl && host->openUrl(pd_support_sites[site].url)))
    pd_support_show_code(&supportWin, site);
}

/* ---- updates (update.h): the offer once a run, or when VERSION asks ---- */
static bool betas_on(void) { return betaUpdates < 0 ? host && host->version && strchr(host->version, '-') : betaUpdates > 0; }
#ifdef PD_UPDATES
static void update_look(bool asked) {
  updateAsked = asked;
  update_check(betas_on());
}
static const char *update_note(void) {
  switch (update_state()) {
  case UPDATE_FAILED:
    return pd_tr("THE DOWNLOAD FAILED - CHECK THE CONNECTION AND TRY AGAIN");
  case UPDATE_REFUSED:
    return pd_tr("THE DOWNLOAD ISN'T A POKEDAISY UPDATE - NOT INSTALLED");
  case UPDATE_STUCK:
    return pd_tr("It couldn't be put in place. Get it from its release page.");
  default:
    return noBrowser ? pd_tr("Get it at pokedaisy.com") : NULL;
  }
}
static void update_chosen(int what) {
  if (update_state() == UPDATE_FETCHING && what != PD_UPDATE_PAGE) {
    updateWin.open = true; // it's on its way: nothing closes it, as in the app
    return;
  }
  if (what == PD_UPDATE_INSTALL) {
    update_fetch();
  } else if (what == PD_UPDATE_PAGE) {
    char url[96];
    snprintf(url, sizeof url, "https://pokedaisy.com/releases/v%s/", update_offer()->version);
    noBrowser = !(host->openUrl && host->openUrl(url));
  }
}
static void update_tick(bool plain) {
  const int st = update_state();
  char text[96];
  if (updateAsked && (st == UPDATE_NEWEST || st == UPDATE_OFFLINE)) {
    updateAsked = false;
    if (st == UPDATE_NEWEST)
      PD_TRF1(text, "PokeDaisy {0} is the newest version", host->version);
    say(st == UPDATE_NEWEST ? text : pd_tr("pokedaisy.com doesn't answer."));
  } else if (st == UPDATE_OFFER && !updateWin.open && (updateAsked ? page == P_SETTINGS && !library_dimmed() : plain && !updateOffered)) {
    updateAsked = false;
    updateOffered = true;
    noBrowser = !host->openUrl;
    pd_update_open(&updateWin, !noBrowser, update_can_install());
  } else if (st == UPDATE_READY && updateWin.open) {
    state_save();
    if (update_install() && !(host->restart && host->restart()))
      quit = true; // in place, but this one can't start it: it closes, and the next start is the new version
  }
}
#endif

void library_tick(void) {
  field_tick();
  // Over the plain list only, never over another window, the first-time setup or something being typed.
  const bool plain = page == P_GAMES && toolNow == TOOL_NONE && !setupOpen && !searchOpen && !library_dimmed();
#ifdef PD_UPDATES
  update_tick(plain);
#endif
  if (!updateWin.open && !supportWin.open && page == P_GAMES && toolNow == TOOL_NONE && !setupOpen && !searchOpen && !library_dimmed() && support_due())
    pd_support_open(&supportWin);
  char code[16], text[160];
  switch (pd_bug_take(code, sizeof code)) {
  case PD_BUG_SENT:
    SDL_SetClipboardText(code);
    snprintf(text, sizeof text, pd_tr("Bug report sent: %s (copied)"), code);
    say_for(text, 30000);
    break;
  case PD_BUG_FAILED:
    // The zip stays where it was made (send_thread removes it only once sent): say where, so it can be attached.
    say_for("The bug report couldn't be sent: it's in DATA/logs", 10000);
    break;
  case PD_BUG_NO_CURL:
    say_for("No curl to send it: the report is in DATA/logs", 10000);
    break;
  default:
    break;
  }
  if (tool_saves() || toolNow == TOOL_VAULT) {
    if (toolNow == TOOL_VAULT)
      lib_vault_tick(&toolLib);
    else
      lib_saves_tick(&toolLib);
    if (toolLib.quit) // left with changes not written, and said yes to it
      tool_close();
  }
  switch (SDL_AtomicGet(&ssCheck)) {
  case 2:
    SDL_AtomicSet(&ssCheck, 0);
    memset(ssTryPassword, 0, sizeof ssTryPassword);
    say_for(ss_login_save() ? "Signed in: covers and facts are on their way" : "Signed in, but the login couldn't be kept", 5000);
    break;
  case 3:
    SDL_AtomicSet(&ssCheck, 0);
    memset(ssTryPassword, 0, sizeof ssTryPassword);
    say_for(ssSaid, 6000);
    break;
  default:
    if (SDL_AtomicGet(&ssSaying)) {
      SDL_AtomicSet(&ssSaying, 0);
      say_for(ssSaid, 6000);
    }
  }
  bool renamed = false;
  for (int i = 0; i < gameCount; i++) {
    struct game *g = &games[i];
    if (SDL_AtomicGet(&g->ssState) == 1) {
      SDL_MemoryBarrierAcquire();
      if (SDL_AtomicGet(&g->coverState) == CS_READY)
        free(g->coverPx);
      g->coverPx = g->ssPx;
      g->coverFit = true;
      g->serial++; // the host uploads the new picture
      SDL_AtomicSet(&g->coverState, CS_READY);
      SDL_AtomicSet(&g->ssState, 2);
    }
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
void library_say(const char *text) { say(text); }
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

static bool ra_typing(void) { return raPromptInput; }
static void ra_text(const char *utf8) {
  // Some Windows text input paths report Enter as a line break here instead of a keydown.
  if (strchr(utf8, '\r') || strchr(utf8, '\n')) {
    if (pd_ra_prompt_submit())
      ra_prompt_end();
    return;
  }
  pd_ra_prompt_text(utf8);
}
static void ra_key(int key) {
  if (key == LIB_SEARCH_CANCEL) {
    pd_ra_prompt_cancel();
    ra_prompt_end();
  } else if (key == LIB_SEARCH_BACKSPACE)
    pd_ra_prompt_backspace();
  else if (key == LIB_SEARCH_DONE || key == LIB_SEARCH_NEWLINE) {
    if (pd_ra_prompt_submit())
      ra_prompt_end();
  }
}
#else
static bool ra_typing(void) { return false; }
static void ra_text(const char *utf8) { (void)utf8; }
static void ra_key(int key) { (void)key; }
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
enum { SET_CUSTOMIZE, SET_VIEW, SET_THEME, SET_IN_GAME, SET_DARK, SET_FONT, SET_FONT_SIZE, SET_APP_BG, SET_COMPANION_BG, SET_ASPECT, SET_OWN };
static int host_rows(void) { return host ? host->settings : 0; }
// The list's own rows after the host's, the ones this build has.
enum { OWN_FF_MUSIC, OWN_COLORS, OWN_HIDDEN, OWN_SS, OWN_LANGUAGE, OWN_OPENS, OWN_STEAM, OWN_FILE, OWN_SETUP, OWN_CRASH, OWN_BUG, OWN_VERSION, OWN_BETAS, OWN_LICENSES, OWN_COUNT };
static bool steam_there(void);
static bool opens_there(void), opens_on(void);
static void opens_set(bool on);
static void steam_shortcut_add(const struct game *g);
static bool own_shown(int own) {
#ifndef PD_UPDATES
  if (own == OWN_BETAS)
    return false;
#endif
#ifdef PD_SWITCH // no STEADY there: FF MUSIC is the companion's SPED-UP / OFF
  if (own == OWN_FF_MUSIC)
    return false;
#endif
  return own == OWN_SS ? ss_built() : own == OWN_STEAM ? steam_there() : own == OWN_OPENS ? opens_there() : own == OWN_CRASH || own == OWN_BUG ? pd_bug_available() : true;
}
static int settings_rows(void) {
  int n = SET_OWN + host_rows();
  for (int i = 0; i < OWN_COUNT; i++)
    n += own_shown(i);
  return n;
}
static int own_row(int row) { // which of them a row is, -1 = one of the rows before
  row -= SET_OWN + host_rows();
  for (int i = 0; row >= 0 && i < OWN_COUNT; i++)
    if (own_shown(i) && row-- == 0)
      return i;
  return -1;
}
static int hidden_count(void) {
  int n = 0;
  for (int i = 0; i < gameCount; i++)
    n += games[i].hidden;
  return n;
}
static const char *setting_group_of(int row) {
  if (row < SET_OWN)
    return row == SET_ASPECT ? "SCREEN" : "LOOK";
  if (row - SET_OWN < host_rows())
    return host->group(row - SET_OWN);
  const int own = own_row(row);
  return own == OWN_FF_MUSIC ? "FF / SPEED" : own == OWN_COLORS ? "CONTROLS" : own == OWN_HIDDEN || own == OWN_SS ? "LIBRARY" : "APP";
}
/* The rows as the list shows them: each group's together, whoever adds them (the library, the host), in this order. */
static bool setting_matches(int row);
static int setting_at(int i) {
  static const char *const ORDER[] = {"LOOK", "SCREEN", "FF / SPEED", "SOUND", "CONTROLS", "FOLDERS", "LIBRARY", "ONLINE", "APP"};
  const int n = settings_rows();
  for (size_t g = 0; g < sizeof ORDER / sizeof *ORDER; g++)
    for (int row = 0; row < n; row++)
      if (!strcmp(setting_group_of(row), ORDER[g]) && setting_matches(row) && i-- == 0)
        return row;
  return n - 1;
}
/* The rows the list shows: all of them, or those SETTINGS' search finds. */
static int settings_listed(void) {
  int m = 0;
  for (int row = 0, n = settings_rows(); row < n; row++)
    m += setting_matches(row);
  return m;
}
static const char *setting_group(int i) { return setting_group_of(setting_at(i)); }
/* SETTINGS' groups, in the list's order: each one's name and first row. */
#define MAX_SET_GROUPS 16
static const char *setGroups[MAX_SET_GROUPS];
static int setGroupRow[MAX_SET_GROUPS], setGroupCount;
static int settings_groups(void) {
  setGroupCount = 0;
  for (int i = 0, n = settings_listed(); i < n; i++)
    if (setGroupCount < MAX_SET_GROUPS && (!setGroupCount || strcmp(setGroups[setGroupCount - 1], setting_group(i)))) {
      setGroupRow[setGroupCount] = i;
      setGroups[setGroupCount++] = setting_group(i);
    }
  return setGroupCount;
}
#define SET_ROW_H 24
/* Where group [g]'s title sits in the list, in pixels (a title row over each group's rows). */
static int settings_group_top(int g) { return (setGroupRow[g] + g) * SET_ROW_H; }
/* A group's tab: the list goes to its title, the cursor to its first row. */
static void settings_group_open(int g) {
  if (g < 0 || g >= settings_groups())
    return;
  settingsCursor = setGroupRow[g];
  settingsScroll = settings_group_top(g);
  settingsTab = g;
  settingsTabFresh = true;
  followCursor = false;
  focus = F_GAMES;
}
static void settings_group_step(int dir) {
  const int n = settings_groups();
  int at = 0;
  for (int g = 0; g < n; g++)
    if (setGroupRow[g] <= settingsCursor)
      at = g;
  settings_group_open((at + dir + n) % n);
}
/* DARK MODE: AUTO is the computer's own (system_theme.h), looked at as the list opens and when its window comes back. */
enum { DARK_OFF, DARK_ON, DARK_AUTO };
static int dark_now(void) { return settings.darkAuto ? DARK_AUTO : settings.darkMode ? DARK_ON : DARK_OFF; }
static void dark_pick(int mode) {
  settings.darkAuto = mode == DARK_AUTO;
  settings.darkMode = mode == DARK_AUTO ? pd_system_dark() == 1 : mode == DARK_ON;
  look_save();
}
static void dark_follow(int dark) {
  if (settings.darkAuto && dark >= 0 && dark != settings.darkMode) {
    settings.darkMode = dark;
    look_save();
  }
}
/* Asked on a thread: a desktop's answer can take a second. library_look picks it up (0 = nothing new, else the answer + 2). */
static SDL_atomic_t darkAnswer, darkAsking;
static int dark_ask(void *unused) {
  (void)unused;
  SDL_AtomicSet(&darkAnswer, pd_system_dark() + 2);
  SDL_AtomicSet(&darkAsking, 0);
  return 0;
}
void library_system_dark(void) {
  if (!settings.darkAuto || SDL_AtomicGet(&darkAsking))
    return;
  SDL_AtomicSet(&darkAsking, 1);
  SDL_Thread *t = SDL_CreateThread(dark_ask, "dark", NULL);
  if (t)
    SDL_DetachThread(t);
  else
    SDL_AtomicSet(&darkAsking, 0);
}
enum { LOOK_APP, LOOK_COMPANION, LOOK_SAME_AS_APP, LOOK_SLOTS }; // the last: the game list's picture cut for the companion
static bool look_have(void);
static bool look_take(int which);
static void look_remove(int which);
static void look_choose(void);
static void look_companion_step(void);
static bool look_companion_kept(void);
static void setting_label_of(int row, char *label, int llen, char *value, int vlen) {
  const int own = own_row(row);
  value[0] = 0;
  if (row == SET_CUSTOMIZE) { // LOOK's first row, as the app's: its steps (customize_start)
    snprintf(label, (size_t)llen, "CUSTOMIZE");
    snprintf(value, (size_t)vlen, "OPEN");
  } else if (row == SET_APP_BG) { // MY LOOK's (look_choose)
    snprintf(label, (size_t)llen, "APP BACKGROUND");
    snprintf(value, (size_t)vlen, "%s", look_have() ? "MY PICTURE" : "DEFAULT");
  } else if (row == SET_COMPANION_BG) { // MY LOOK's, behind the companion in a game (look_companion_step)
    snprintf(label, (size_t)llen, "COMPANION BACKGROUND");
    snprintf(value, (size_t)vlen, "%s", settings.companionBg == 1 ? "MY PICTURE" : settings.companionBg == 2 ? "SAME AS APP" : "DEFAULT");
  } else if (row == SET_VIEW) {
    snprintf(label, (size_t)llen, "VIEW");
    snprintf(value, (size_t)vlen, "%s", settings.viewModern ? "MODERN" : "RETRO");
  } else if (row == SET_FONT) {
    snprintf(label, (size_t)llen, "FONT TYPE");
    snprintf(value, (size_t)vlen, "%s", PD_FONT_TYPE_NAMES[pd_font_type(&settings)]);
  } else if (row == SET_FONT_SIZE) {
    snprintf(label, (size_t)llen, "FONT SIZE");
    snprintf(value, (size_t)vlen, "%s", pd_font_size_name(&settings));
  } else if (row == SET_DARK) {
    snprintf(label, (size_t)llen, "DARK MODE");
    static const char *const MODES[] = {"OFF", "ON", "AUTO"};
    snprintf(value, (size_t)vlen, "%s", MODES[dark_now()]);
  } else if (row == SET_THEME) {
    snprintf(label, (size_t)llen, "THEME");
    for (int i = 0; i < pd_theme_count; i++)
      if (pd_themes[i].id == settings.theme)
        snprintf(value, (size_t)vlen, "%s", pd_themes[i].label);
  } else if (row == SET_IN_GAME) {
    // LOOK > IN GAME: while a game runs, its own colours (GAME COLORS) or THEME (MY THEME), as the app's.
    snprintf(label, (size_t)llen, "IN GAME");
    snprintf(value, (size_t)vlen, "%s", settings.myThemeInGame ? "MY THEME" : "GAME COLORS");
  } else if (row == SET_ASPECT) {
    snprintf(label, (size_t)llen, "ASPECT");
    snprintf(value, (size_t)vlen, "%s", pd_aspect_name(settings.aspect));
  } else if (row - SET_OWN < host_rows()) {
    snprintf(label, (size_t)llen, "%s", host->label(row - SET_OWN));
    host->value(row - SET_OWN, value, vlen);
  } else if (own == OWN_FF_MUSIC) {
    // The companion's own setting (settings.ini): a game without STEADY plays SPED-UP.
    snprintf(label, (size_t)llen, "FF MUSIC");
    snprintf(value, (size_t)vlen, "%s", settings.ffMusicOff ? "OFF" : settings.ffMusicSteady ? "STEADY" : "SPED-UP");
  } else if (own == OWN_COLORS) {
    snprintf(label, (size_t)llen, "BUTTON COLORS");
    snprintf(value, (size_t)vlen, "%s", faceColors ? "GREEN A" : "RED A");
  } else if (own == OWN_HIDDEN) {
    // HIDDEN GAMES: how many; A shows them all again.
    snprintf(label, (size_t)llen, "HIDDEN GAMES");
    if (hidden_count())
      snprintf(value, (size_t)vlen, "%d", hidden_count());
    else
      snprintf(value, (size_t)vlen, "NONE");
  } else if (own == OWN_SS) {
    snprintf(label, (size_t)llen, "SCREENSCRAPER");
    const int total = SDL_AtomicGet(&ssTotal), done = SDL_AtomicGet(&ssDone);
    if (SDL_AtomicGet(&ssCheck) == 1)
      snprintf(value, (size_t)vlen, "...");
    else if (ssUser[0] && total)
      snprintf(value, (size_t)vlen, "%d / %d", done < total ? done : total, total);
    else
      snprintf(value, (size_t)vlen, "%s", ssUser[0] ? ssUser : "SIGN IN");
  } else if (own == OWN_CRASH) {
    snprintf(label, (size_t)llen, "CRASH REPORTS");
    snprintf(value, (size_t)vlen, "%s", crashReports == CRASH_ALWAYS ? "ALWAYS" : crashReports == CRASH_OFF ? "OFF" : "ASK");
  } else if (own == OWN_LANGUAGE) {
    char name[48];
    snprintf(label, (size_t)llen, "LANGUAGE");
    snprintf(value, (size_t)vlen, "%s", pd_lang_label(settings.language, name, sizeof name));
  } else if (own == OWN_OPENS) {
    snprintf(label, (size_t)llen, "OPEN GAME FILES");
    snprintf(value, (size_t)vlen, "%s", opens_on() ? "ON" : "OFF");
  } else if (own == OWN_STEAM) {
    snprintf(label, (size_t)llen, "ADD TO STEAM");
    snprintf(value, (size_t)vlen, "PokeDaisy");
  } else if (own == OWN_FILE) {
    snprintf(label, (size_t)llen, "SETTINGS FILE");
  } else if (own == OWN_SETUP) {
    snprintf(label, (size_t)llen, "RUN SETUP");
  } else if (own == OWN_BUG) {
    snprintf(label, (size_t)llen, "SEND A BUG REPORT");
    // The last code sent this session, to read it again; while one is on its way, says so.
    snprintf(value, (size_t)vlen, "%s", pd_bug_sending() ? "..." : pd_bug_last_code());
  } else if (own == OWN_LICENSES) {
    snprintf(label, (size_t)llen, "LICENSES");
  } else if (own == OWN_BETAS) {
    snprintf(label, (size_t)llen, "BETA UPDATES");
    snprintf(value, (size_t)vlen, "%s", betas_on() ? "ON" : "OFF");
  } else {
    snprintf(label, (size_t)llen, "VERSION");
    snprintf(value, (size_t)vlen, "%s", host && host->version ? host->version : "");
  }
}
static void setting_label(int i, char *label, int llen, char *value, int vlen) { setting_label_of(setting_at(i), label, llen, value, vlen); }
static bool contains(const char *hay, const char *needle);
/* SETTINGS' search: a row whose label (in English or the language on screen), value or group holds what was typed. */
static bool setting_matches(int row) {
  if (!*setQuery)
    return true;
  char label[48], value[48];
  setting_label_of(row, label, sizeof label, value, sizeof value);
  return contains(label, setQuery) || contains(pd_tr(label), setQuery) || contains(value, setQuery) ||
         contains(pd_tr(value), setQuery) || contains(pd_tr(setting_group_of(row)), setQuery);
}
static void ss_sign_in(void);
static void customize_start(void);
static void setting_step_of(int row, int dir) {
  const int own = own_row(row);
  if (row == SET_CUSTOMIZE) {
    if (dir > 0)
      customize_start();
  } else if (row == SET_APP_BG) {
    look_choose();
  } else if (row == SET_COMPANION_BG) {
    look_companion_step();
  } else if (row == SET_VIEW) {
    pd_view_pick(&settings, !settings.viewModern);
    look_save();
  } else if (row == SET_FONT) {
    pd_font_type_pick(&settings, (pd_font_type(&settings) + dir + PD_FONT_TYPES) % PD_FONT_TYPES);
    look_save();
  } else if (row == SET_FONT_SIZE) {
    settings.fontSize = PD_FONT_SIZE_PERCENT[(pd_font_size_index(&settings) + dir + PD_FONT_SIZES) % PD_FONT_SIZES];
    look_save();
  } else if (row == SET_DARK) {
    dark_pick((dark_now() + dir + 3) % 3);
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
  } else if (row == SET_IN_GAME) {
    settings.myThemeInGame = !settings.myThemeInGame;
    look_save();
  } else if (row == SET_ASPECT) {
    settings.aspect = (settings.aspect + dir + PD_ASPECTS) % PD_ASPECTS;
    look_save();
  } else if (row - SET_OWN < host_rows())
    host->step(row - SET_OWN, dir);
  else if (own == OWN_FF_MUSIC) {
    const int v = ((settings.ffMusicOff ? 2 : settings.ffMusicSteady ? 0 : 1) + dir + 3) % 3;
    settings.ffMusicOff = v == 2;
    if (v != 2)
      settings.ffMusicSteady = v == 0;
    look_save();
  } else if (own == OWN_COLORS) {
    faceColors = !faceColors;
    state_save();
  } else if (own == OWN_HIDDEN && hidden_count()) {
    for (int i = 0; i < gameCount; i++)
      games[i].hidden = false;
    state_save();
    relist();
    say("Hidden games are back in the list");
  } else if (own == OWN_LANGUAGE) {
    settings.language = (settings.language + 1 + dir + PD_LANGS + 1) % (PD_LANGS + 1) - 1; // AUTO, then each
    look_save();
  } else if (own == OWN_LICENSES) {
    licensesOpen = true;
    licensesTop = 0;
  } else if (own == OWN_SS && dir > 0) {
    if (SDL_AtomicGet(&ssCheck) == 1)
      return;
    if (ssUser[0]) {
      bugAsk = ASK_SS;
      menuCursor = 0;
    } else
      ss_sign_in();
  } else if (own == OWN_CRASH) {
    crashReports = (crashReports + (dir < 0 ? 2 : 1)) % 3;
    state_save();
  } else if (own == OWN_OPENS) {
    opens_set(!opens_on());
  } else if (own == OWN_STEAM && dir > 0) {
    steam_shortcut_add(NULL);
  } else if (own == OWN_FILE) {
    sfStage = SF_MENU;
    menuCursor = 0;
  } else if (own == OWN_SETUP && dir > 0) {
    setup_start(true);
  } else if (own == OWN_BUG) {
    bugAsk = ASK_BUG;
    menuCursor = 1; // NO first: nothing goes out on a stray press
#ifdef PD_UPDATES
  } else if (own == OWN_BETAS) {
    betaUpdates = !betas_on();
    state_save();
  } else if (own == OWN_VERSION && dir > 0) {
    update_look(true);
#endif
  }
}

/* ---- a pick-list: a choice of more than two is picked from a list, never cycled (the app's rule) ---- */
#define CHOICE_MAX 64
enum { CH_NONE, CH_SETTING, CH_COMPANION_BG, CH_ADD, CH_FOLDERS, CH_FOLDER, CH_KIT, CH_SLOT };
static int choiceKind, choiceArg, choiceCount, choiceNow, choiceCursor, choiceScroll;
static bool choiceFollow;
static int choiceId[64];               // what a row of ours does (CD_*, or a folder's place in its list)
static bool choiceRaw[64];             // the player's own words (a path): never translated, its end kept where it doesn't fit
static char choiceText[512], choicePath[PATH_MAX]; // under the title: what the page is about, and the folder in use
static char choiceTitle[64], choiceNames[CHOICE_MAX][256], choiceNotes[CHOICE_MAX][64]; // a note: small, at the row's right end
static uint32_t choiceSwatch[CHOICE_MAX][3]; // THEME's: the theme's own colours beside its name
static bool choiceSwatches;
static void choice_begin(int kind, int arg, const char *title) {
  choiceKind = kind, choiceArg = arg, choiceCount = 0, choiceNow = -1;
  choiceSwatches = false;
  choiceText[0] = choicePath[0] = 0;
  snprintf(choiceTitle, sizeof choiceTitle, "%s", title);
}
static void choice_add(const char *name, bool now) {
  if (choiceCount >= CHOICE_MAX)
    return;
  if (now)
    choiceNow = choiceCount;
  choiceNotes[choiceCount][0] = 0;
  choiceId[choiceCount] = 0;
  choiceRaw[choiceCount] = false;
  snprintf(choiceNames[choiceCount++], sizeof choiceNames[0], "%s", name);
}
static void choice_show(void) {
  choiceCursor = choiceNow > 0 ? choiceNow : 0;
  choiceScroll = 0;
  choiceFollow = true;
}
static void choice_row(int id, const char *name) {
  choice_add(name, false);
  choiceId[choiceCount - 1] = id;
}
static void choice_path_row(int id, const char *path, const char *note) {
  const size_t n = strlen(path), most = sizeof choiceNames[0] - 1;
  choice_row(id, n > most ? path + n - most : path);
  choiceRaw[choiceCount - 1] = true;
  snprintf(choiceNotes[choiceCount - 1], sizeof choiceNotes[0], "%s", note);
}
/* The end of a path in [w]: "…/hacks/gba", its folders' names whole. */
static const char *path_tail(const char *path, int w) {
  static char out[PATH_MAX + 8];
  if (pd_text_width(path) <= w)
    return path;
  for (const char *p = strchr(path + 1, '/'); p; p = strchr(p + 1, '/')) {
    snprintf(out, sizeof out, "…%s", p);
    if (pd_text_width(out) <= w)
      return out;
  }
  return path;
}

/* ---- FOLDERS (SETTINGS) and the header's +: pages of rows over the list ---- */
enum { CD_ADD = -1, CD_ADD_FILE = -2, CD_REFRESH = -3, CD_DEFAULT = -4, CD_CLOSE = -5, CD_REMOVE = -6, CD_MANAGE = -7, CD_PATCH = -8, CD_KIT = -9 };
static void library_refresh(void) {
  refreshSay = true;
  if (host && host->rescan)
    host->rescan();
}
static int games_under(const char *dir) {
  const size_t n = strlen(dir);
  int count = 0;
  for (int i = 0; i < gameCount; i++)
    count += !strncmp(games[i].path, dir, n) && (games[i].path[n] == '/' || (n && dir[n - 1] == '/'));
  return count;
}
void library_folders(int which) {
  static const char *const TITLES[] = {"ROMS FOLDERS", "GAME SAVES", "ALSO LOOK IN", "SAVE STATES", "SAVE FOLDER"};
  static const char *const TEXTS[] = {
      "Link the folders you keep your games in: their supported ROMs join the library and play from there.",
      "New saves go here. Saves you already have stay where they are: copy them over to play on with them.",
      "A game's save found in one of these folders is played and saved right there, so another emulator keeps seeing it. New saves go to the GAME SAVES folder. A game can have its own folder too: SAVE FOLDER in its library menu.",
      "A folder of your own keeps them when the app is removed. Changing it moves the states already made.",
      "This game's save goes here. The one it has is copied over, unless there's one here already.",
  };
  if (!host || !host->dirAt || which < LIB_DIR_ROMS || which > LIB_DIR_GAME)
    return;
  choice_begin(CH_FOLDERS, which, TITLES[which]);
  snprintf(choiceText, sizeof choiceText, "%s", pd_tr(TEXTS[which]));
  char path[PATH_MAX];
  int kind = LIB_DIR_FOLDER;
  if (which == LIB_DIR_ROMS || which == LIB_DIR_ALSO) {
    for (int i = 0; host->dirAt(which, i, path, sizeof path, &kind); i++) {
      char note[48] = "";
      if (which == LIB_DIR_ROMS && kind != LIB_DIR_FILE) {
        const int n = games_under(path);
        snprintf(note, sizeof note, pd_tr(n == 1 ? "%d game" : "%d games"), n);
      }
      choice_path_row(i, path, note);
    }
    choice_row(CD_ADD, which == LIB_DIR_ROMS ? "ADD A ROMS FOLDER" : "ADD FOLDER");
    if (which == LIB_DIR_ROMS) {
      choice_row(CD_ADD_FILE, "ADD A ROM FILE");
      choice_row(CD_REFRESH, "REFRESH");
    }
  } else {
    if (host->dirAt(which, 0, choicePath, sizeof choicePath, &kind))
      choice_row(CD_ADD, "CHANGE FOLDER");
    if (kind != LIB_DIR_DEFAULT)
      choice_row(CD_DEFAULT, "USE DEFAULT");
  }
  choice_row(CD_CLOSE, "CLOSE");
  choice_show();
}
/* A folder or a file picked for [which], then its page again ([page]) where it was open. */
static void folder_add(int which, bool file, bool page) {
  static const char *const ASK[] = {"Pick the folder your games are in", "Pick the folder your saves go in", "Pick a folder with saves in it",
                                    "Pick the folder your save states go in", "Pick the folder for this game's save"};
  if (!host || !host->pickAny || !host->dirAdd)
    return;
  char start[PATH_MAX] = "";
  int kind;
  if (host->dirAt)
    host->dirAt(which, 0, start, sizeof start, &kind);
  const char *got = host->pickAny(pd_tr(file ? "Pick a game" : ASK[which]), file ? LIB_PICK_GAME : LIB_PICK_FOLDER, start[0] ? start : NULL);
  if (got && *got) {
    char picked[PATH_MAX];
    snprintf(picked, sizeof picked, "%s", got);
    const char *why = host->dirAdd(which, picked);
    if (why)
      say_for(why, 4000);
    foldersAgain = page && (which == LIB_DIR_ROMS || which == LIB_DIR_SAVES) && !why ? which : foldersAgain;
  }
  if (page)
    library_folders(which);
}
static void folder_gone(int which, int i) { // off the list, or back to the default
  const char *said = host && host->dirRemove ? host->dirRemove(which, i) : NULL;
  if (said)
    say_for(said, 4000);
  if (which == LIB_DIR_ROMS)
    foldersAgain = which;
  library_folders(which);
}
static void add_menu(void) {
  choice_begin(CH_ADD, 0, "ADD GAMES");
  choice_row(CD_ADD_FILE, "ADD A ROM FILE");
  choice_row(CD_ADD, "ADD A ROMS FOLDER");
  choice_row(CD_MANAGE, "MANAGE ROMS FOLDERS");
  choice_row(CD_PATCH, "PATCH A ROM");
  choice_row(CD_KIT, "ADD A GAME KIT");
  choice_show();
}
/* ADD A GAME KIT: the file read, its name and maker shown, then a copy into DATA/kits, where the cores look for them. */
static char kitPath[PATH_MAX];
static bool kit_word(const char *toml, const char *key, char *out, size_t size) { // [kit]'s [key], as its maker wrote it
  const char *at = strstr(toml, "[kit]");
  const size_t n = strlen(key);
  for (at = at ? strchr(at, '\n') : NULL; at && at[1] && at[1] != '['; at = strchr(at + 1, '\n')) {
    const char *p = at + 1 + strspn(at + 1, " \t");
    if (strncmp(p, key, n) || (p[n] != ' ' && p[n] != '=' && p[n] != '\t'))
      continue;
    p += n + strspn(p + n, " \t=");
    const char quote = *p == '"' || *p == '\'' ? *p++ : 0;
    size_t len = quote ? strcspn(p, quote == '"' ? "\"\n" : "'\n") : strcspn(p, " \t\r\n#");
    len = len < size ? len : size - 1;
    memcpy(out, p, len);
    out[len] = 0;
    return len > 0;
  }
  return false;
}
static void kit_add(void) {
  const char *got = host && host->pickAny ? host->pickAny(pd_tr("Pick a game kit (.pdkit)"), LIB_PICK_KIT, NULL) : NULL;
  if (!got || !*got)
    return;
  snprintf(kitPath, sizeof kitPath, "%s", got);
  char why[256] = "", name[96], author[96], version[24];
  size_t len = 0;
  char *toml = pd_kit_file_toml(kitPath, &len, why);
  if (!toml || !kit_word(toml, "name", name, sizeof name)) {
    free(toml);
    say_for(why[0] ? why : "That file isn't a game kit", 4000);
    return;
  }
  choice_begin(CH_KIT, 0, "ADD THIS KIT?");
  snprintf(choicePath, sizeof choicePath, "%s", name);
  if (kit_word(toml, "author", author, sizeof author) && kit_word(toml, "version", version, sizeof version))
    PD_TRF2(choiceText, "Made by {0}, version {1}. A kit teaches PokeDaisy a game it doesn't know. The game itself isn't in it: play your own copy.", author, version);
  free(toml);
  choice_row(CD_KIT, "ADD");
  choice_row(CD_CLOSE, "CANCEL");
  choice_show();
}
static void kit_keep(void) {
  char dir[PATH_MAX + 8], to[PATH_MAX * 2], tmp[PATH_MAX * 2 + 8];
  snprintf(dir, sizeof dir, "%s/kits", dataDir);
  pd_mkdir(dir);
  snprintf(to, sizeof to, "%s/%s", dir, file_name_of(kitPath));
  snprintf(tmp, sizeof tmp, "%s.part", to);
  FILE *in = fopen(kitPath, "rb"), *out = in ? fopen(tmp, "wb") : NULL;
  char buf[8192];
  bool ok = out != NULL;
  for (size_t n; ok && (n = fread(buf, 1, sizeof buf, in)) > 0;)
    ok = fwrite(buf, 1, n, out) == n;
  if (in)
    fclose(in);
  if (out && fclose(out))
    ok = false;
  if (!strcmp(kitPath, to)) { // picked from there: it's in place already
    remove(tmp);
    ok = true;
  } else if (!ok || pd_rename(tmp, to)) {
    remove(tmp);
    ok = false;
  }
  say_for(ok ? "Kit added: its game is read with it from now on" : "Couldn't keep the kit", 4000);
}
static void slot_choose(int gi, int with);
static void choice_act(int kind, int arg, int id) {
  if (kind == CH_SLOT) {
    slot_choose(arg, id);
    return;
  }
  if (id == CD_CLOSE) {
    if (kind == CH_FOLDER)
      library_folders(arg >> 8);
    return;
  }
  if (kind == CH_KIT) {
    kit_keep();
    return;
  }
  const int which = kind == CH_FOLDER ? arg >> 8 : arg;
  if (kind == CH_ADD) {
    if (id == CD_MANAGE)
      library_folders(LIB_DIR_ROMS);
    else if (id == CD_PATCH) {
      page = railCursor = P_TOOLS;
      focus = F_GAMES;
      toolCursor = TOOL_PATCH;
      tool_open(TOOL_PATCH);
    } else if (id == CD_KIT)
      kit_add();
    else
      folder_add(LIB_DIR_ROMS, id == CD_ADD_FILE, false);
  } else if (kind == CH_FOLDER)
    folder_gone(which, arg & 255);
  else if (id >= 0) { // a folder of the list: what to do with it
    char path[PATH_MAX];
    int what;
    if (!host->dirAt(which, id, path, sizeof path, &what))
      return;
    choice_begin(CH_FOLDER, which << 8 | id, what == LIB_DIR_FILE ? "ROM FILE" : which == LIB_DIR_ROMS ? "ROMS FOLDER" : "ALSO LOOK IN");
    snprintf(choicePath, sizeof choicePath, "%s", path);
    char other[PATH_MAX];
    int otherKind = LIB_DIR_FILE;
    if (what != LIB_DIR_DEFAULT || (host->dirAt(which, 1, other, sizeof other, &otherKind) && otherKind != LIB_DIR_FILE)) {
      snprintf(choiceText, sizeof choiceText, "%s", pd_tr("Removing it only takes it off this list. The files in it stay where they are."));
      choice_row(CD_REMOVE, "REMOVE");
    } // the data folder's own on its own: there's always one folder
    choice_row(CD_CLOSE, "BACK");
    choice_show();
    choiceCursor = choiceCount - 1;
  } else if (id == CD_REFRESH) {
    foldersAgain = which;
    library_refresh();
  } else if (id == CD_DEFAULT) {
    if (which == LIB_DIR_SAVES)
      foldersAgain = which;
    folder_gone(which, 0);
  } else
    folder_add(which, id == CD_ADD_FILE, true);
}

/* The header's buttons, left to right: the app's HeaderIcons. */
enum { HB_SORT, HB_SEARCH, HB_GRID, HB_ADD, HB_REFRESH, HB_COUNT };
static const int HEADER_HITS[HB_COUNT] = {LIB_HIT_SORT, LIB_HIT_SEARCH, LIB_HIT_GRID, LIB_HIT_ADD, LIB_HIT_REFRESH};
static void header_press(int i) {
  focus = F_HEADER;
  headerCursor = i;
  if (i == HB_SORT) {
    sortOpen = true; // three orders: a pick-list (the app's), never a cycle
    menuCursor = sortBy;
    relist();
  } else if (i == HB_SEARCH)
    searchOpen = true; // SEARCH: what's typed narrows the list (Steam's keyboard in Game Mode)
  else if (i == HB_ADD)
    add_menu();
  else if (i == HB_REFRESH)
    library_refresh();
  else
    grid = !grid;
  if (i == HB_SORT || i == HB_GRID)
    state_save();
}

/* A row's choices, where it has more than two; false = it flips in place or opens something of its own. */
static bool setting_choices(int row) {
  char label[48], value[64];
  setting_label_of(row, label, sizeof label, value, sizeof value);
  const int own = own_row(row);
  choice_begin(CH_SETTING, row, label);
  if (row == SET_FONT)
    for (int i = 0; i < PD_FONT_TYPES; i++)
      choice_add(PD_FONT_TYPE_NAMES[i], i == pd_font_type(&settings));
  else if (row == SET_FONT_SIZE)
    for (int i = 0; i < PD_FONT_SIZES; i++)
      choice_add(PD_FONT_SIZE_NAMES[i], i == pd_font_size_index(&settings));
  else if (row == SET_DARK) {
    static const char *const MODES[] = {"OFF", "ON", "AUTO"};
    for (int i = 0; i < 3; i++)
      choice_add(MODES[i], i == dark_now());
  } else if (row == SET_THEME) {
    const struct pd_theme *worn = pd_theme_current(&settings);
    const time_t now = time(NULL);
    for (int i = 0; i < pd_theme_count && choiceCount < CHOICE_MAX; i++)
      if (pd_theme_available(&pd_themes[i], now)) { // the year-round ones, a seasonal one while it's its time
        const struct pd_look *look = &pd_themes[i].look[settings.darkMode];
        choiceSwatch[choiceCount][0] = look->listFill;
        choiceSwatch[choiceCount][1] = look->tabSelectedFill;
        choiceSwatch[choiceCount][2] = look->groupTitleFill;
        choice_add(pd_themes[i].label, &pd_themes[i] == worn);
      }
    choiceSwatches = true;
  } else if (row == SET_COMPANION_BG) {
    choiceKind = CH_COMPANION_BG;
    choice_add("DEFAULT", settings.companionBg == 0);
    choice_add("MY PICTURE", settings.companionBg == 1);
    if (look_have())
      choice_add("SAME AS APP", settings.companionBg == 2);
  } else if (row == SET_ASPECT)
    for (int i = 0; i < PD_ASPECTS; i++)
      choice_add(pd_aspect_name(i), i == settings.aspect);
  else if (row >= SET_OWN && row - SET_OWN < host_rows()) {
    int now = 0;
    char name[64];
    const int n = host->choices ? host->choices(row - SET_OWN, -1, NULL, 0, &now) : 0;
    for (int i = 0; i < n; i++) {
      host->choices(row - SET_OWN, i, name, sizeof name, &now);
      choice_add(name, i == now);
    }
  } else if (own == OWN_FF_MUSIC) {
    static const char *const MUSIC[] = {"STEADY", "SPED-UP", "OFF"};
    for (int i = 0; i < 3; i++)
      choice_add(MUSIC[i], i == (settings.ffMusicOff ? 2 : settings.ffMusicSteady ? 0 : 1));
  } else if (own == OWN_LANGUAGE) {
    choice_add("AUTO", settings.language < 0);
    for (int i = 0; i < PD_LANGS; i++)
      choice_add(pd_lang_name(i), i == settings.language); // each in its own words
  } else if (own == OWN_CRASH) {
    static const char *const REPORTS[] = {"ASK", "ALWAYS", "OFF"};
    const int now = crashReports == CRASH_ALWAYS ? 1 : crashReports == CRASH_OFF ? 2 : 0;
    for (int i = 0; i < 3; i++)
      choice_add(REPORTS[i], i == now);
  }
  if (choiceCount <= 2 && choiceKind != CH_COMPANION_BG)
    choiceKind = CH_NONE;
  return choiceKind != CH_NONE;
}
/* The [i]th picked. The rows' own steps go round their choices in the list's order, so one step of the difference lands on it. */
static void choice_pick(int i) {
  const int kind = choiceKind, arg = choiceArg, now = choiceNow;
  choiceKind = CH_NONE;
  if (i < 0 || i >= choiceCount) {
    if (kind == CH_FOLDER && i != -2) // B on one folder's page: the list it's in
      library_folders(arg >> 8);
    return;
  }
  if (kind >= CH_ADD) {
    choice_act(kind, arg, choiceId[i]);
    return;
  }
  if (kind == CH_COMPANION_BG) {
    if (i == 1 && !look_take(LOOK_COMPANION))
      return; // no picture picked: as it was
    if (i != 1 && settings.companionBg == 1)
      look_remove(LOOK_COMPANION);
    settings.companionBg = i;
    look_save();
  } else if (kind == CH_SETTING && own_row(arg) == OWN_CRASH) {
    crashReports = i == 1 ? CRASH_ALWAYS : i == 2 ? CRASH_OFF : CRASH_ASK;
    state_save();
  } else if (kind == CH_SETTING && arg == SET_THEME) {
    for (int t = 0; t < pd_theme_count; t++)
      if (!strcmp(pd_themes[t].label, choiceNames[i]))
        settings.theme = pd_themes[t].id;
    look_save();
  } else if (kind == CH_SETTING && i != now)
    setting_step_of(arg, i - (now < 0 ? 0 : now));
}
static void choice_keys(unsigned down) {
  if (down & LIB_UP)
    choiceCursor = (choiceCursor + choiceCount - 1) % choiceCount;
  if (down & LIB_DOWN)
    choiceCursor = (choiceCursor + 1) % choiceCount;
  if (down & (LIB_LEFT | LIB_L))
    choiceCursor = choiceCursor > 5 ? choiceCursor - 5 : 0;
  if (down & (LIB_RIGHT | LIB_R))
    choiceCursor = choiceCursor + 5 < choiceCount ? choiceCursor + 5 : choiceCount - 1;
  choiceFollow = true;
  if (down & LIB_A)
    choice_pick(choiceCursor);
  else if (down & (LIB_B | LIB_START | LIB_MENU))
    choice_pick(down & LIB_B ? -1 : -2);
}
static int window(struct pd_canvas *c, int x, int y, int w, int h, const char *title, const char *const *rows, int n, int cursor);
static void draw_choice(struct pd_canvas *c) {
  enum { ROW = 24 };
  int w = pd_text_width(pd_tr(choiceTitle)) + 40;
  for (int i = 0; i < choiceCount; i++) {
    const int need = pd_text_width(choiceRaw[i] ? choiceNames[i] : pd_tr(choiceNames[i])) + (choiceNotes[i][0] ? pd_text_width(choiceNotes[i]) + 16 : 0) + 64 + (choiceSwatches ? 44 : 0);
    w = need > w ? need : w;
  }
  if (choiceText[0] || choicePath[0]) // a page with something to say: as wide as it reads well
    w = w < 380 ? 380 : w > 460 ? 460 : w;
  w = w < 240 ? 240 : w > c->w - 16 ? c->w - 16 : w;
  const int textW = w - 32, lines = choiceText[0] ? pd_text_wrap(NULL, 0, 0, textW, 16, 6, choiceText, 0, 0) : 0;
  const int textH = lines * 16 + (choicePath[0] ? 20 : 0) + (lines || choicePath[0] ? 8 : 0);
  int show = (c->h - 16 - 36 - 12 - textH) / ROW;
  show = show < 1 ? 1 : show > choiceCount ? choiceCount : show;
  const int h = (pd_style ? 6 : 2 * 6 + 2) + 28 + textH + show * ROW, x = (c->w - w) / 2, y = (c->h - h) / 2;
  const int f = window(c, x, y, w, h, pd_tr(choiceTitle), NULL, 0, -1), top = y + f + 4 + 24 + textH, view = show * ROW;
  if (choicePath[0])
    pd_text_fit(c, x + 16, y + f + 4 + 24 + 2, textW, path_tail(choicePath, textW), PD_VALUE, PD_VALUE_SHADOW);
  if (lines)
    pd_text_wrap(c, x + 16, y + f + 4 + 24 + (choicePath[0] ? 22 : 2), textW, 16, 6, choiceText, PD_LABEL, PD_LABEL_SHADOW);
  if (choiceFollow) { // a key moved it: the list goes along; the wheel moves the list alone
    if (choiceCursor * ROW < choiceScroll)
      choiceScroll = choiceCursor * ROW;
    if ((choiceCursor + 1) * ROW > choiceScroll + view)
      choiceScroll = (choiceCursor + 1) * ROW - view;
  }
  const int most = choiceCount * ROW - view;
  choiceScroll = choiceScroll > most ? most : choiceScroll < 0 ? 0 : choiceScroll;
  pd_clip(c, x + f, top, w - 2 * f, view);
  for (int i = 0; i < choiceCount; i++) {
    const int ry = top + i * ROW - choiceScroll;
    if (ry + ROW <= top || ry >= top + view)
      continue;
    const int right = x + w - f - 12;
    if (i == choiceCursor) {
      pd_fill(c, x + f + 2, ry, w - 2 * f - 4, 22, PD_ROW_SELECTED);
      pd_cursor(c, x + f + 7, ry, 22, PD_LABEL, PD_LABEL_SHADOW);
    }
    const bool now = i == choiceNow;
    int lx = x + f + 18;
    if (choiceSwatches) {
      for (int k = 0; k < 3; k++)
        pd_fill(c, lx + k * 11, ry + 5, 11, 12, choiceSwatch[i][k]);
      lx += 41;
    }
    int end = right;
    if (now) { // a tick
      for (int k = 0; k < 9; k++)
        pd_fill(c, right - 9 + k, ry + (k < 3 ? 10 + k : 15 - k), 1, 3, PD_VALUE);
      end -= 14;
    }
    if (choiceNotes[i][0]) {
      const int nw = pd_text_width(choiceNotes[i]);
      pd_text(c, end - nw, pd_text_y(ry, 22), choiceNotes[i], PD_MUTED, PD_MUTED_SHADOW);
      end -= nw + 8;
    }
    pd_text_fit(c, lx, pd_text_y(ry, 22), end - lx, choiceRaw[i] ? path_tail(choiceNames[i], end - lx) : pd_tr(choiceNames[i]), now ? PD_VALUE : PD_LABEL, now ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
    hit_add_clipped(x + f + 2, ry, w - 2 * f - 4, ROW, x, top, w, view, LIB_HIT_CHOICE, i);
  }
  pd_unclip(c);
  scroll_thumb(c, x + w - f - 4, top, view, choiceCount * ROW, view, choiceScroll);
}
/* A on a row: its pick-list, or its one step. */
static void setting_step(int i, int dir) {
  const int row = setting_at(i);
  if (setting_choices(row))
    choice_show();
  else
    setting_step_of(row, dir);
}

/* SEND A BUG REPORT's words: after YES, RENAME's field asks what went wrong (1, 2 after a crash); Enter sends the
 * report with them (or none: the field may stay empty), Esc sends nothing. Players sent report after empty report. */
static void bug_note_open(bool crash) {
  bugTyping = crash ? 2 : 1;
  renameText[0] = 0;
  renameOpen = true;
}
static void bug_note_typed(bool keep) {
  const bool crash = bugTyping == 2;
  bugTyping = 0;
  renameOpen = false;
  if (keep) {
    pd_bug_send_note(crash, renameText);
    say_for("Sending the bug report...", 60000);
  }
  memset(renameText, 0, sizeof renameText);
}

/* The question's rows, and what each does: a bug report (YES / NO), one after a crash, or a ScreenScraper account's. */
static int ask_rows(const char *rows[3]) {
  if (bugAsk == ASK_SS) {
    rows[0] = "FETCH AGAIN", rows[1] = "SIGN OUT", rows[2] = "CANCEL";
    return 3;
  }
  if (bugAsk == ASK_CRASH) {
    rows[0] = "SEND A BUG REPORT", rows[1] = "ALWAYS SEND THEM", rows[2] = "NOT NOW";
    return 3;
  }
  rows[0] = "YES", rows[1] = "NO";
  return 2;
}
static void ask_choose(int i) { // -1: B, or a click beside it
  const int asked = bugAsk;
  bugAsk = ASK_NONE;
  if (asked == ASK_SS) {
    if (i != 0 && i != 1)
      return;
    worker_stop();
    if (i == 0) {
      char path[PATH_MAX * 2];
      for (int g = 0; g < gameCount; g++) {
        media_path(&games[g], "txt", path, sizeof path);
        remove(path);
      }
    } else {
      ssUser[0] = ssPassword[0] = 0;
      ss_login_save();
      say("Signed out: the covers stay");
    }
    worker_start();
    return;
  }
  const bool crash = asked == ASK_CRASH;
  if (i == 0) {
    bug_note_open(crash);
  } else if (crash && i == 1) {
    pd_bug_send(crash);
    say_for("Sending the bug report...", 60000);
  }
  if (crash) { // asked once about each
    if (i == 1) {
      crashReports = CRASH_ALWAYS;
      state_save();
    }
    pd_bug_crash_asked();
  }
}

/* SCREENSCRAPER's sign-in: the name, then the password, in RENAME's field; the worker asks the server about them. */
static int ssTyping; // 1 the name, 2 the password; 3 SteamGridDB's key
static void ss_sign_in(void) {
  ssTyping = 1;
  renameText[0] = 0;
  renameOpen = true;
}
static void sgdb_key_save(const char *typed) {
  char path[PATH_MAX + 32];
  snprintf(path, sizeof path, "%s/steamgriddb-key.txt", dataDir);
  worker_stop(); // it reads the key
#ifdef _WIN32
  FILE *f = fopen(path, "w");
#else
  remove(path);
  const int fd = open(path, O_WRONLY | O_CREAT | O_EXCL, 0600);
  FILE *f = fd >= 0 ? fdopen(fd, "w") : NULL;
#endif
  if (f) {
    fprintf(f, "%s\n", typed);
    fclose(f);
  }
  sgdb_key_load();
  worker_start();
  say(!f ? "Couldn't save the key" : sgdbKey[0] ? "Key saved. Covers come as they're found" : "That isn't a key");
}
static void ss_typed(bool keep) {
  const int step = ssTyping;
  ssTyping = 0;
  renameOpen = false;
  if (!keep || !renameText[0]) {
    memset(renameText, 0, sizeof renameText);
    return;
  }
  if (step == 3) { // SteamGridDB's key
    sgdb_key_save(renameText);
    memset(renameText, 0, sizeof renameText);
    return;
  }
  snprintf(step == 1 ? ssTryUser : ssTryPassword, sizeof ssTryUser, "%s", renameText);
  memset(renameText, 0, sizeof renameText);
  if (step == 1) {
    ssTyping = 2;
    renameOpen = true;
    return;
  }
  worker_stop();
  SDL_AtomicSet(&ssCheck, 1);
  say_for("Signing in...", 30000);
  worker_start();
  if (!worker) {
    SDL_AtomicSet(&ssCheck, 0);
    say("Add a game first");
  }
}

/* SETTINGS FILE's question: EXPORT writes today's file into DATA, IMPORT lists the files there. */
static void sf_menu_choose(int i) {
  sfStage = SF_OFF;
  if (i == 0) {
    char name[96], text[160];
    if (pd_settings_file_export(dataDir, savesDir, time(NULL), NULL, name, sizeof name)) {
      snprintf(text, sizeof text, "%s %s", pd_tr("Saved in the data folder:"), name);
      say_for(text, 6000);
    } else
      say("Couldn't write the settings file");
  } else if (i == 1) {
    sfCount = pd_settings_file_list(dataDir, sfFiles, PD_SETTINGS_FILE_MAX);
    if (!sfCount) {
      say("No settings file in the data folder yet: EXPORT makes one");
      return;
    }
    sfStage = SF_LIST;
    menuCursor = 0;
  }
}
/* A file picked from IMPORT's list (-1: CANCEL / B): every setting replaced by its, then the host starts again. */
static void sf_import(int i) {
  sfStage = SF_OFF;
  if (i < 0 || i >= sfCount)
    return;
  if (pd_settings_file_import(dataDir, savesDir, sfFiles[i]) <= 0) {
    say("That file holds no settings");
    return;
  }
  // The game list's own settings as the file has them, so nothing it writes later puts the old ones back.
  pd_settings_defaults(&settings);
  pd_settings_load(&settings, settingsFile);
  pd_look_apply(NULL, &settings);
  state_load();
  relist();
  if (host && host->settingsImported && host->settingsImported()) {
    quit = true;
    return;
  }
  say_for("Settings loaded. Close PokeDaisy and open it again to use them all", 8000);
}

/* ---- First-time setup: the app's pages (SetupScreen.kt, AppPages.kt) over the whole window ---- */

// A host row by its label (ROMS FOLDER, CONTROLLER ...), -1 when this build hasn't got it.
static int host_row_named(const char *label) {
  for (int i = 0; i < host_rows(); i++)
    if (!strcmp(host->label(i), label))
      return i;
  return -1;
}
enum { SA_NONE, SA_NEXT, SA_BACK, SA_IMPORT, SA_LANGUAGE, SA_DARK, SA_HOST_ROMS, SA_HOST_SAVES, SA_HOST_CONTROLLER, SA_HOST_KEYBOARD, SA_MEDIA,
       SA_COVERS, SA_VIEW, SA_FONT, SA_THEME, SA_LANG_PICK, SA_FONT_SIZE, SA_UNDO_ALL, SA_TAB, SA_PIC_APP, SA_PIC_COMPANION, SA_BATTLE_STYLE, SA_IN_GAME };
/* What the page has to press, as last drawn: the D-pad goes to the nearest one its way. */
struct su_item { int x, y, w, h, act, arg; bool inCard; };
static struct su_item suItems[64];
static int suCount, suCursor, suScroll, suTotal, suView, suTop;
static bool suFollow, suFresh; // scrolled to the cursor; the page's own first choice takes it
static int suWanted;           // ... the item that is
static int suLangCursor;

static bool setup_import_there(void) {
  char names[PD_SETTINGS_FILE_MAX][96];
  return pd_settings_file_list(dataDir, names, PD_SETTINGS_FILE_MAX) > 0 || (host && host->pickAny);
}
static void setup_go(int step) {
  setupStep = step;
  suScroll = 0;
  suFresh = true;
  suFollow = false;
}
static void setup_start(bool asked) {
  setupCount = 0;
  setupSteps[setupCount++] = SU_WELCOME;
  if (host_row_named("ROMS FOLDERS") >= 0)
    setupSteps[setupCount++] = SU_ROMS;
  if (host_row_named("GAME SAVES") >= 0)
    setupSteps[setupCount++] = SU_SAVES;
  if (host_row_named("CONTROLLER") >= 0 || host_row_named("KEYBOARD") >= 0)
    setupSteps[setupCount++] = SU_BUTTONS;
  if (ss_built())
    setupSteps[setupCount++] = SU_MEDIA;
#ifndef PD_SWITCH // the Switch build stays offline
  setupSteps[setupCount++] = SU_COVERS;
#endif
  setupSteps[setupCount++] = SU_LOOK;
  setupOpen = true;
  setupAsked = asked;
  suLanguages = false;
  setup_go(0);
}
/* CUSTOMIZE (the app's CustomizeWizard, SETTINGS > LOOK): the look's settings a step at a time on setup's pages, the
 * whole program changing as each is tapped; ALL SET says what changed, and UNDO ALL puts back what it was. */
static bool customizing;
// TAB BAR's choices, in the companion's order (pd_ui.c's UI_BAR_CHOICE), each by its chip's word.
static const enum pd_tab CZ_TAB[] = {PD_TAB_PARTY, PD_TAB_DEX,  PD_TAB_MAP,      PD_TAB_BAG,  PD_TAB_BOXES,  PD_TAB_GUIDE,
                                     PD_TAB_NUZLOCKE, PD_TAB_HUNT, PD_TAB_MISSIONS, PD_TAB_CARD, PD_TAB_STATES, PD_TAB_ACHIEVEMENTS};
static const char *const CZ_TAB_NAME[] = {"PARTY", "DEX",      "MAP",  "BAG",    "BOXES",  "GUIDE",
                                          "NUZLOCKE", "HUNT", "MISSIONS", "CARD", "STATES", "CHEEVOS"};
#define CZ_TABS ((int)(sizeof CZ_TAB / sizeof CZ_TAB[0]))
static struct { bool viewModern, battleGen5, myThemeInGame; int font, fontSize, theme, dark, tabBar, companionBg; } czBefore;
static int dark_now(void);
static void cz_snapshot(void) {
  czBefore.viewModern = settings.viewModern;
  czBefore.font = pd_font_type(&settings);
  czBefore.fontSize = settings.fontSize;
  czBefore.theme = settings.theme;
  czBefore.dark = dark_now();
  czBefore.tabBar = settings.tabBar;
  czBefore.companionBg = settings.companionBg;
  czBefore.battleGen5 = settings.battleGen5;
  czBefore.myThemeInGame = settings.myThemeInGame;
}
static int cz_changed(void) {
  return (settings.viewModern != czBefore.viewModern) + (pd_font_type(&settings) != czBefore.font) +
         (settings.fontSize != czBefore.fontSize) + (settings.theme != czBefore.theme) + (dark_now() != czBefore.dark) +
         (settings.tabBar != czBefore.tabBar) + (settings.companionBg != czBefore.companionBg) +
         (settings.battleGen5 != czBefore.battleGen5) + (settings.myThemeInGame != czBefore.myThemeInGame);
}
static void customize_start(void) {
  setupCount = 0;
  setupSteps[setupCount++] = SU_CZ_VIEW;
  setupSteps[setupCount++] = SU_CZ_THEME;
  setupSteps[setupCount++] = SU_CZ_IN_GAME;
  setupSteps[setupCount++] = SU_CZ_TEXT;
  setupSteps[setupCount++] = SU_CZ_TABS;
  setupSteps[setupCount++] = SU_CZ_PICTURES;
  setupSteps[setupCount++] = SU_CZ_BATTLE;
  setupSteps[setupCount++] = SU_CZ_DONE;
  cz_snapshot();
  customizing = true;
  setupOpen = true;
  setupAsked = true; // BACK on the first step closes it
  suLanguages = false;
  setup_go(0);
}
static void setup_finish(void) {
  if (customizing) { // KEEP IT
    customizing = false;
    setupOpen = false;
    look_save();
    return;
  }
  setupOpen = false;
  setupDone = true;
  state_save();
  seasonal_check();
}
static void setup_back(void) {
  if (setupStep > 0)
    setup_go(setupStep - 1);
  else if (setupAsked)
    setupOpen = false, customizing = false;
}
static void setup_next(void) {
  if (setupStep == setupCount - 1)
    setup_finish();
  else
    setup_go(setupStep + 1);
}
/* A settings file from anywhere on the computer, copied beside the others first. */
static void setup_import(void) {
  char names[PD_SETTINGS_FILE_MAX][96];
  if (pd_settings_file_list(dataDir, names, PD_SETTINGS_FILE_MAX) || !(host && host->pickAny)) {
    sf_menu_choose(1);
    return;
  }
  const char *from = host->pickAny("IMPORT SETTINGS FILE", LIB_PICK_SETTINGS, dataDir);
  if (!from || !*from)
    return;
  char to[PATH_MAX + 64];
  snprintf(to, sizeof to, "%s/%s-picked.txt", dataDir, PD_SETTINGS_FILE_PREFIX);
  struct stat st;
  FILE *in = fopen(from, "rb"), *out = in && !fstat(fileno(in), &st) && st.st_size <= 16 * 1024 * 1024 ? fopen(to, "wb") : NULL;
  char buf[8192];
  bool ok = in && out;
  for (size_t n; ok && (n = fread(buf, 1, sizeof buf, in)) > 0;)
    ok = fwrite(buf, 1, n, out) == n;
  if (in)
    fclose(in);
  if (out && fclose(out))
    ok = false;
  sfCount = ok ? pd_settings_file_list(dataDir, sfFiles, PD_SETTINGS_FILE_MAX) : 0;
  for (int i = 0; i < sfCount; i++)
    if (strstr(sfFiles[i], "-picked.txt")) {
      sf_import(i);
      remove(to);
      return;
    }
  if (out)
    remove(to);
  say("That file holds no settings");
}
static void setup_press(const struct su_item *it) {
  const char *row = NULL;
  switch (it->act) {
  case SA_NEXT: setup_next(); return;
  case SA_BACK: setup_back(); return;
  case SA_IMPORT: setup_import(); return;
  case SA_LANGUAGE:
    suLanguages = true;
    suLangCursor = settings.language + 1; // AUTO first
    return;
  case SA_LANG_PICK:
    settings.language = it->arg;
    suLanguages = false;
    look_save();
    return;
  case SA_DARK:
    dark_pick(it->arg);
    return;
  case SA_HOST_ROMS: folder_add(LIB_DIR_ROMS, false, false); return;
  case SA_HOST_SAVES: folder_add(LIB_DIR_SAVES, false, false); return;
  case SA_HOST_CONTROLLER: row = "CONTROLLER"; break;
  case SA_HOST_KEYBOARD: row = "KEYBOARD"; break;
  case SA_MEDIA:
    if (SDL_AtomicGet(&ssCheck) != 1)
      ss_sign_in();
    return;
  case SA_COVERS:
    ssTyping = 3;
    renameText[0] = 0;
    renameOpen = true;
    return;
  case SA_VIEW:
    pd_view_pick(&settings, it->arg);
    look_save();
    return;
  case SA_FONT:
    pd_font_type_pick(&settings, it->arg);
    look_save();
    return;
  case SA_THEME:
    settings.theme = it->arg;
    look_save();
    return;
  case SA_FONT_SIZE:
    settings.fontSize = PD_FONT_SIZE_PERCENT[it->arg];
    look_save();
    return;
  case SA_TAB: { // TAB BAR: never more than PD_MAX_BAR_TABS on, never none (the companion's own rule)
    int on = 0;
    for (int i = 0; i < CZ_TABS; i++)
      on += settings.tabBar >> CZ_TAB[i] & 1;
    const int bit = 1 << it->arg;
    if (settings.tabBar & bit ? on > 1 : on < PD_MAX_BAR_TABS)
      settings.tabBar ^= bit;
    look_save();
    return;
  }
  case SA_PIC_APP:
    look_choose();
    return;
  case SA_PIC_COMPANION:
    look_companion_step();
    return;
  case SA_IN_GAME:
    settings.myThemeInGame = it->arg;
    look_save();
    return;
  case SA_BATTLE_STYLE:
    settings.battleGen5 = it->arg;
    look_save();
    return;
  case SA_UNDO_ALL: // CUSTOMIZE's ALL SET: the look as it was when it opened
    if (settings.viewModern != czBefore.viewModern)
      pd_view_pick(&settings, czBefore.viewModern);
    pd_font_type_pick(&settings, czBefore.font);
    settings.fontSize = czBefore.fontSize;
    settings.theme = czBefore.theme;
    settings.tabBar = czBefore.tabBar;
    settings.battleGen5 = czBefore.battleGen5;
    settings.myThemeInGame = czBefore.myThemeInGame;
    if (czBefore.companionBg != 1 || look_companion_kept()) // a picture taken away stays away
      settings.companionBg = czBefore.companionBg;
    dark_pick(czBefore.dark);
    look_save();
    return;
  }
  if (row && host_row_named(row) >= 0)
    host->step(host_row_named(row), 1);
}
static void setup_move(int dx, int dy) {
  if (suCursor < 0 || suCursor >= suCount)
    return;
  const struct su_item *from = &suItems[suCursor];
  int best = -1, bestAt = 1 << 30;
  for (int i = 0; i < suCount; i++) {
    const struct su_item *to = &suItems[i];
    const int along = dx ? (dx > 0 ? to->x - (from->x + from->w) : from->x - (to->x + to->w)) : dy > 0 ? to->y - (from->y + from->h) : from->y - (to->y + to->h);
    if (i == suCursor || along < -2)
      continue;
    // How far it is to the side: nothing while they overlap, then the gap, the middles breaking a tie.
    const int a0 = dx ? from->y : from->x, a1 = a0 + (dx ? from->h : from->w), b0 = dx ? to->y : to->x, b1 = b0 + (dx ? to->h : to->w);
    const int gap = b0 > a1 ? b0 - a1 : a0 > b1 ? a0 - b1 : 0, mid = abs((a0 + a1) - (b0 + b1)) / 2;
    if (dx && gap > 6)
      continue; // LEFT / RIGHT stay in their row
    const int at = along * 8 + gap * 16 + mid;
    if (at < bestAt)
      bestAt = at, best = i;
  }
  if (best >= 0)
    suCursor = best;
  else if (dy && suTotal > suView) // nothing that way: the page's own text
    scroll_by(&suScroll, dy * 24, suTotal, suView);
  suFollow = best >= 0;
}
static void setup_keys(unsigned down) {
  if (suLanguages) {
    const int n = PD_LANGS + 1;
    if (down & LIB_UP)
      suLangCursor = (suLangCursor + n - 1) % n;
    if (down & LIB_DOWN)
      suLangCursor = (suLangCursor + 1) % n;
    if (down & LIB_A)
      setup_press(&(struct su_item){.act = SA_LANG_PICK, .arg = suLangCursor - 1});
    else if (down & (LIB_B | LIB_START | LIB_MENU))
      suLanguages = false;
    return;
  }
  if (down & LIB_UP)
    setup_move(0, -1);
  if (down & LIB_DOWN)
    setup_move(0, 1);
  if (down & LIB_LEFT)
    setup_move(-1, 0);
  if (down & LIB_RIGHT)
    setup_move(1, 0);
  if (down & LIB_A && suCursor >= 0 && suCursor < suCount)
    setup_press(&suItems[suCursor]);
  else if (down & (LIB_B | LIB_L))
    setup_back();
  else if (down & (LIB_R | LIB_START))
    setup_next();
}
static void setup_pointer(const struct lib_hit *h, bool click, int wheel) {
  if (suLanguages) {
    if (click && (!h || h->action != LIB_HIT_SETUP))
      suLanguages = false; // beside the list
    else if (click)
      setup_press(&(struct su_item){.act = SA_LANG_PICK, .arg = h->arg - 1});
    else if (wheel)
      cursor_wheel(&suLangCursor, wheel, PD_LANGS + 1);
    return;
  }
  if (click && h && h->action == LIB_HIT_SETUP && h->arg < suCount) {
    suCursor = h->arg;
    setup_press(&suItems[h->arg]);
  } else if (wheel)
    scroll_by(&suScroll, -wheel, suTotal, suView), suFollow = false;
}

/* ---- its drawing ---- */
static void su_add(struct pd_canvas *c, int x, int y, int w, int h, int act, int arg, bool first) {
  if (suCount >= (int)(sizeof suItems / sizeof *suItems))
    return;
  const bool inCard = suView > 0;
  if (first)
    suWanted = suCount;
  if (suCursor == suCount && !suLanguages) {
    if (act == SA_VIEW || act == SA_THEME)
      pd_modern ? modern_ring(c, x - 2, y - 2, w + 4, h + 4, 6, FOCUS_RING) : ring(c, x - 2, y - 2, w + 4, h + 4);
    else
      ring(c, x, y, w, h);
  }
  if (suLanguages)
    ; // its list is over the page
  else if (inCard)
    hit_add_clipped(x, y, w, h, 0, suTop, c->w, suView, LIB_HIT_SETUP, suCount);
  else
    hit_add(x, y, w, h, LIB_HIT_SETUP, suCount);
  suItems[suCount++] = (struct su_item){x, y, w, h, act, arg, inCard};
}
static int su_button_w(const char *label) { return pd_text_width(pd_tr(label)) + 26; }
static void su_button(struct pd_canvas *c, int x, int y, int w, int h, const char *label, bool on, int act, int arg, bool first) {
  const char *l = pd_tr(label);
  pd_chip_face(c, x, y, w, h, on);
  const int tw = pd_text_width(l);
  pd_text_fit(c, tw < w - 12 ? x + (w - tw) / 2 : x + 6, pd_text_y(y, h) - (pd_style ? 1 : 0), w - 12, l, pd_chip_text(on), pd_chip_shadow(on));
  su_add(c, x, y, w, h, act, arg, first);
}
// A page's words over its whole width; returns their height.
static int su_text(struct pd_canvas *c, int x, int y, int w, const char *text, bool muted) {
  return 17 * pd_text_wrap(c, x, y, w, 17, 12, pd_tr(text), muted ? PD_MUTED : PD_LABEL, muted ? PD_MUTED_SHADOW : PD_LABEL_SHADOW) + 5;
}
static int su_head(struct pd_canvas *c, int x, int y, int w, const char *text) {
  if (pd_modern)
    modern_text(c, x, y + 14, modern_label(pd_tr(text)), 9.6f, 2, PD_LABEL);
  else
    pd_text_fit(c, x, y, w, pd_tr(text), PD_VALUE, PD_VALUE_SHADOW);
  return 22;
}
static int su_logo(struct pd_canvas *c, int cx, int y, int size) {
  if (pd_modern)
    modern_logo(c, cx - size / 2.f, y, size);
  else if (size < 48)
    lib_draw_logo_24(c, cx - 12, y + (size - 24) / 2);
  else { // the pixel flower at 2x: drawn on black and on white, which tell its colours from how much of it shows
    uint32_t onBlack[24 * 24], onWhite[24 * 24];
    struct pd_canvas t;
    for (int pass = 0; pass < 2; pass++) {
      pd_canvas_init(&t, 24, 24, pass ? onWhite : onBlack);
      pd_fill(&t, 0, 0, 24, 24, pass ? 0xFFFFFF : 0);
      lib_draw_logo_24(&t, 0, 0);
    }
    const int x0 = cx - 24, y0 = y + (size - 48) / 2;
    for (int i = 0; i < 24 * 24; i++) {
      const int a = 255 - ((int)(onWhite[i] >> 8 & 0xFF) - (int)(onBlack[i] >> 8 & 0xFF));
      if (a <= 0)
        continue;
      uint32_t p = 0;
      for (int sh = 0; sh <= 16; sh += 8) {
        const int v = (int)(onBlack[i] >> sh & 0xFF) * 255 / a;
        p |= (uint32_t)(v > 255 ? 255 : v) << sh;
      }
      for (int k = 0; k < 4; k++) {
        const int px = x0 + i % 24 * 2 + k % 2, py = y0 + i / 24 * 2 + k / 2;
        if (a >= 250)
          pd_fill(c, px, py, 1, 1, p);
        else if (px >= c->cx0 && px < c->cx1 && py >= c->cy0 && py < c->cy1 && pd_scale_of(c) == 1)
          c->px[py * c->w + px] = pd_mix(c->px[py * c->w + px], p, a);
      }
    }
  }
  return size;
}
// A picture of the game list in a view, [w] x [h]: the two looks side by side tell more than their names.
static void su_view_picture(struct pd_canvas *c, int x, int y, int w, int h, bool modern) {
  static const uint32_t DOTS[3] = {0xD9302E, 0x6A35A8, 0x1FB8AA};
  const uint32_t accent = pd_style ? pd_style->headerFill : 0x3D6FE0, paper = pd_dark ? 0x232A3C : 0xFFFFFF, ink = pd_dark ? 0x8A93AB : 0x2B3350;
  pd_fill(c, x, y, w, h, modern ? (pd_dark ? 0x151B2B : 0xD6E1F7) : pd_dark ? 0x12141C : 0xFFF3DC);
  const int rail = w / 8;
  pd_fill(c, x, y, rail, h, paper);
  if (!modern)
    pd_fill(c, x + rail, y, 1, h, accent);
  pd_fill(c, x + rail + !modern, y, w - rail - !modern, h / 6, accent);
  for (int i = 0; i < 3; i++) {
    const int rh = (h - h / 6) / 3 - 3, ry = y + h / 6 + 2 + i * (rh + 3), rx = x + rail + 4, rw = w - rail - 8;
    if (modern)
      modern_box(c, rx, ry, rw, rh, 3, paper, paper), modern_box(c, rx + 3, ry + 3, rh - 6, rh - 6, 2, DOTS[i], DOTS[i]),
          modern_box(c, rx + rh + 2, ry + rh / 2.f - 1, rw / 2.f, 2, 1, ink, ink), modern_box(c, x + rail / 2.f - 2, y + 4 + i * 9, 4, 4, 2, i ? PD_MUTED : accent, i ? PD_MUTED : accent);
    else {
      pd_fill(c, rx, ry, rw, rh, accent);
      pd_fill(c, rx + 1, ry + 1, rw - 2, rh - 2, paper);
      pd_fill(c, rx + 3, ry + 3, rh - 6, rh - 6, DOTS[i]);
      pd_fill(c, rx + rh + 2, ry + rh / 2 - 1, rw / 2, 2, ink);
      pd_fill(c, x + rail / 2 - 2, y + 4 + i * 9, 4, 4, i ? PD_MUTED : 0xE83028);
    }
  }
}
// A theme as a tiny window: its band over its paper (never stripes, which read as a flag's).
static void su_theme_picture(struct pd_canvas *c, int x, int y, int w, int h, const struct pd_theme *t) {
  struct pd_settings s = settings;
  s.theme = t->id;
  pd_look_apply(NULL, &s);
  const uint32_t band = pd_style ? pd_style->headerFill : PD_VALUE, paper = PD_LIST_FILL, value = PD_VALUE, page = PD_ROW_SELECTED;
  pd_look_apply(NULL, &settings);
  if (pd_modern) {
    modern_box(c, x, y, w, h, 5, page, page);
    modern_box(c, x, y, w, h / 2.f, 5, band, band);
    modern_box(c, x, y + h / 4.f, w, h * 3 / 4.f, 0.5f, paper, page);
    modern_box(c, x + 5, y + h / 2.f, w - 10, 4, 2, band, band);
    modern_box(c, x + 5, y + h / 2.f + 8, w * 0.45f, 4, 2, value, value);
  } else {
    pd_fill(c, x, y, w, h, band);
    pd_fill(c, x + 1, y + h / 3, w - 2, h - h / 3 - 1, paper);
    pd_fill(c, x + 4, y + h / 2, w - 8, 3, band);
    pd_fill(c, x + 4, y + h / 2 + 6, w / 2, 3, value);
  }
}

static int setup_welcome(struct pd_canvas *c, int x, int y, int w, bool small) {
  const int y0 = y, cx = x + w / 2, bw = w - 20 < 230 ? w - 20 : 230;
  y += su_logo(c, cx, y, small ? 40 : pd_modern ? 62 : 52) + 6;
  const char *title = pd_tr("WELCOME TO POKEDAISY");
  if (pd_modern) {
    title = modern_label(title);
    float cap = 11.5f;
    const float tw = modern_text(NULL, 0, 0, title, cap, 2, 0);
    cap = tw > w ? cap * w / tw : cap;
    modern_text(c, cx - modern_text(NULL, 0, 0, title, cap, 2, 0) / 2, y + 13, title, cap, 2, PD_LABEL);
  } else
    pd_text_fit(c, pd_text_width(title) < w ? cx - pd_text_width(title) / 2 : x, y, w, title, PD_VALUE, PD_VALUE_SHADOW);
  y += 22;
  y += 17 * pd_text_wrap_centered(c, x, y, w, 17, 5, pd_tr("Play your own games with a companion that shows your party, map and battles as you go."), PD_LABEL, PD_LABEL_SHADOW) + 6;
  su_button(c, cx - bw / 2, y, bw, 26, "GET STARTED", true, SA_NEXT, 0, true);
  y += 34;
  if (setup_import_there()) {
    if (!small)
      y += 17 * pd_text_wrap_centered(c, x, y, w, 17, 3, pd_tr("Had PokeDaisy before? Your settings file brings everything back."), PD_MUTED, PD_MUTED_SHADOW) + 3;
    su_button(c, cx - bw / 2, y, bw, 24, "IMPORT SETTINGS FILE", false, SA_IMPORT, 0, false);
    y += 32;
  }
  char label[40];
  const char *value = pd_lang_label(settings.language, label, sizeof label), *name = pd_tr("LANGUAGE");
  int rw = pd_text_width(name) + 10 + pd_text_width(value) + 26, rx = cx - rw / 2;
  pd_text(c, rx, pd_text_y(y, 24), name, PD_LABEL, PD_LABEL_SHADOW);
  su_button(c, rx + pd_text_width(name) + 10, y, pd_text_width(value) + 26, 24, value, false, SA_LANGUAGE, 0, false);
  y += 30;
  static const char *const DARK[3] = {"AUTO", "ON", "OFF"};
  static const int MODES[3] = {DARK_AUTO, DARK_ON, DARK_OFF};
  name = pd_tr("DARK MODE");
  rw = pd_text_width(name) + 10;
  for (int i = 0; i < 3; i++)
    rw += su_button_w(DARK[i]) + (i < 2 ? 5 : 0);
  rx = cx - rw / 2;
  pd_text(c, rx, pd_text_y(y, 24), name, PD_LABEL, PD_LABEL_SHADOW);
  rx += pd_text_width(name) + 10;
  for (int i = 0; i < 3; i++) {
    su_button(c, rx, y, su_button_w(DARK[i]), 24, DARK[i], dark_now() == MODES[i], SA_DARK, MODES[i], false);
    rx += su_button_w(DARK[i]) + 5;
  }
  return y + 24 - y0;
}
static int setup_folder(struct pd_canvas *c, int x, int y, int w, const char *row, int act, bool first) {
  char value[256] = "", now[300];
  host->value(host_row_named(row), value, sizeof value);
  snprintf(now, sizeof now, "%s: %s", pd_tr("NOW"), pd_tr(value));
  pd_text_fit(c, x, y, w, now, PD_VALUE, PD_VALUE_SHADOW);
  su_button(c, x, y + 22, su_button_w("CHOOSE FOLDER"), 26, "CHOOSE FOLDER", first, act, 0, first);
  return 56;
}
static int setup_look(struct pd_canvas *c, int x, int y, int w) {
  const int y0 = y;
  y += su_text(c, x, y, w, "Tap what you like, and the app changes right away.", false);
  const bool wide = w >= 430; // VIEW beside FONT TYPE
  const int half = wide ? (w - 12) / 2 : w, pw = 108, ph = 60;
  pd_section_title(c, x, y, half, 20, pd_tr("VIEW"));
  int vy = y + 26;
  for (int i = 0; i < 2; i++) {
    const int bx = x + i * (half / 2) + (half / 2 - pw) / 2;
    const bool on = settings.viewModern == (i == 1);
    su_view_picture(c, bx, vy, pw, ph, i == 1);
    su_button(c, bx, vy + ph + 4, pw, 24, i ? "MODERN" : "RETRO", on, SA_VIEW + 0, i, false);
  }
  vy += ph + 34;
  int fx = wide ? x + half + 12 : x, fy = wide ? y : vy;
  pd_section_title(c, fx, fy, half, 20, pd_tr("FONT TYPE"));
  fy += 26;
  int bx = fx;
  for (int i = 0; i < PD_FONT_TYPES; i++) {
    const int bw = su_button_w(PD_FONT_TYPE_NAMES[i]);
    if (bx > fx && bx + bw > fx + half)
      bx = fx, fy += 29;
    su_button(c, bx, fy, bw, 25, PD_FONT_TYPE_NAMES[i], pd_font_type(&settings) == i, SA_FONT, i, false);
    bx += bw + 5;
  }
  fy += 33;
  y = vy > fy ? vy : fy;
  pd_section_title(c, x, y, w, 20, pd_tr("THEME"));
  y += 28;
  const int tw = 34, th = 34, gap = 10, cols = (w + gap) / (tw + gap);
  int n = 0;
  for (int i = 0; i < pd_theme_count; i++) {
    if (pd_themes[i].seasonal)
      continue;
    const int tx = x + 2 + n % cols * (tw + gap), ty = y + n / cols * (th + gap);
    if (ty + th > suTop && ty < suTop + suView)
      su_theme_picture(c, tx, ty, tw, th, &pd_themes[i]);
    if (pd_themes[i].id == settings.theme) {
      if (pd_modern)
        modern_ring(c, tx - 2, ty - 2, tw + 4, th + 4, 6, PD_VALUE);
      else
        pd_fill(c, tx, ty + th + 2, tw, 2, PD_VALUE);
    }
    su_add(c, tx, ty, tw, th, SA_THEME, pd_themes[i].id, false);
    n++;
  }
  return y + (n + cols - 1) / cols * (th + gap) - y0;
}
static int setup_page(struct pd_canvas *c, int x, int y, int w) {
  const int y0 = y;
  switch (setupSteps[setupStep]) {
  case SU_ROMS:
    y += su_head(c, x, y, w, "ROMS FOLDER");
    y += su_text(c, x, y, w, "PokeDaisy lists the games in this folder and in the folders inside it. Keep the data folder's own if your games are there.", false);
    y += setup_folder(c, x, y, w, "ROMS FOLDERS", SA_HOST_ROMS, !gameCount);
    if (gameCount) {
      char found[64];
      const char *f = pd_tr("FOUND {0} GAMES"), *at = strstr(f, "{0}");
      if (gameCount == 1 || !at)
        snprintf(found, sizeof found, "%s", pd_tr("FOUND 1 GAME"));
      else
        snprintf(found, sizeof found, "%.*s%d%s", (int)(at - f), f, gameCount, at + 3);
      pd_text_fit(c, x, y, w, found, PD_VALUE, PD_VALUE_SHADOW);
      y += 22;
    }
    y += su_text(c, x, y, w, "You can change this later in SETTINGS > FOLDERS.", true);
    break;
  case SU_SAVES:
    y += su_head(c, x, y, w, "GAME SAVES");
    y += su_text(c, x, y, w, "Where should your saves go? If you already play these games in another emulator, pick its save folder (RetroArch's, for one) and carry on with the same saves: a game finds its save by the ROM's file name (.sav or .srm).", false);
    y += setup_folder(c, x, y, w, "GAME SAVES", SA_HOST_SAVES, false);
    y += su_text(c, x, y, w, "You can change this later in SETTINGS > FOLDERS.", true);
    break;
  case SU_BUTTONS: {
    y += su_head(c, x, y, w, "GAME BUTTONS");
    y += su_text(c, x, y, w, "Set which button does what on your controller or keyboard.", false);
    int bx = x;
    static const struct { const char *row; int act; } B[2] = {{"CONTROLLER", SA_HOST_CONTROLLER}, {"KEYBOARD", SA_HOST_KEYBOARD}};
    for (int i = 0; i < 2; i++)
      if (host_row_named(B[i].row) >= 0) {
        su_button(c, bx, y, su_button_w(B[i].row), 26, B[i].row, false, B[i].act, 0, false);
        bx += su_button_w(B[i].row) + 8;
      }
    y += 34;
    break;
  }
  case SU_MEDIA: {
    y += su_head(c, x, y, w, "GAME MEDIA (OPTIONAL)");
    y += su_text(c, x, y, w, "ScreenScraper.fr has box art and facts about each game. Sign in with your free account and PokeDaisy fetches them for your games.", false);
    const bool asking = SDL_AtomicGet(&ssCheck) == 1;
    if (ssUser[0] || asking) {
      char who[160];
      const char *f = pd_tr("SIGNED IN AS {0}"), *at = strstr(f, "{0}");
      if (asking || !at)
        snprintf(who, sizeof who, "%s", pd_tr("Signing in..."));
      else
        snprintf(who, sizeof who, "%.*s%s%s", (int)(at - f), f, ssUser, at + 3);
      pd_text_fit(c, x, y, w, who, PD_VALUE, PD_VALUE_SHADOW);
      y += 24;
    } else {
      su_button(c, x, y, su_button_w("SIGN IN"), 26, "SIGN IN", false, SA_MEDIA, 0, false);
      y += 34;
    }
    y += su_text(c, x, y, w, "Skip this if you like - sign in any time in SETTINGS > SCREENSCRAPER.", true);
    break;
  }
  case SU_COVERS: {
    y += su_head(c, x, y, w, "COVER ART (OPTIONAL)");
    y += su_text(c, x, y, w, "SteamGridDB has cover pictures for your games. It needs your own free key: make one on steamgriddb.com, in your profile's API page, and type or paste it here.", false);
    if (sgdbKey[0]) {
      pd_text_fit(c, x, y, w, pd_tr("KEY SAVED"), PD_VALUE, PD_VALUE_SHADOW);
      y += 22;
    }
    su_button(c, x, y, su_button_w(sgdbKey[0] ? "CHANGE KEY" : "TYPE THE KEY"), 26, sgdbKey[0] ? "CHANGE KEY" : "TYPE THE KEY", false, SA_COVERS, 0, false);
    y += 34;
    y += su_text(c, x, y, w, "Skip this if you like. RUN SETUP in SETTINGS > APP brings these pages back.", true);
    break;
  }
  case SU_CZ_VIEW:
    y += su_head(c, x, y, w, "VIEW");
    y += su_text(c, x, y, w, "The whole app's look: pixel art, or smooth and round like the newer games.", false);
    for (int i = 0; i < 2; i++) {
      const int pw = 140, ph = 78, bx = x + i * (w / 2) + (w / 2 - pw) / 2;
      su_view_picture(c, bx, y, pw, ph, i == 1);
      su_button(c, bx, y + ph + 4, pw, 26, i ? "MODERN" : "RETRO", settings.viewModern == (i == 1), SA_VIEW, i, false);
    }
    y += 78 + 40;
    break;
  case SU_CZ_THEME: {
    y += su_head(c, x, y, w, "THEME");
    y += su_text(c, x, y, w, "A theme colors the app and the companion. DARK MODE dims them for the night.", false);
    static const char *const DARK[3] = {"AUTO", "ON", "OFF"};
    static const int MODES[3] = {DARK_AUTO, DARK_ON, DARK_OFF};
    pd_section_title(c, x, y, w, 20, pd_tr("DARK MODE"));
    y += 26;
    for (int i = 0, rx = x; i < 3; i++) {
      su_button(c, rx, y, su_button_w(DARK[i]), 24, DARK[i], dark_now() == MODES[i], SA_DARK, MODES[i], false);
      rx += su_button_w(DARK[i]) + 5;
    }
    y += 32;
    pd_section_title(c, x, y, w, 20, pd_tr("THEME"));
    y += 28;
    const int tw = 34, th = 34, gap = 10, cols = (w + gap) / (tw + gap);
    int n = 0;
    for (int i = 0; i < pd_theme_count; i++) {
      if (pd_themes[i].seasonal)
        continue;
      const int tx = x + 2 + n % cols * (tw + gap), ty = y + n / cols * (th + gap);
      if (ty + th > suTop && ty < suTop + suView)
        su_theme_picture(c, tx, ty, tw, th, &pd_themes[i]);
      if (pd_themes[i].id == settings.theme) {
        if (pd_modern)
          modern_ring(c, tx - 2, ty - 2, tw + 4, th + 4, 6, PD_VALUE);
        else
          pd_fill(c, tx, ty + th + 2, tw, 2, PD_VALUE);
      }
      su_add(c, tx, ty, tw, th, SA_THEME, pd_themes[i].id, false);
      n++;
    }
    y += (n + cols - 1) / cols * (th + gap);
    break;
  }
  case SU_CZ_TEXT: {
    y += su_head(c, x, y, w, "TEXT");
    y += su_text(c, x, y, w, "The letters everywhere in the app: their font and their size.", false);
    pd_section_title(c, x, y, w, 20, pd_tr("FONT TYPE"));
    y += 26;
    int bx = x;
    for (int i = 0; i < PD_FONT_TYPES; i++) {
      const int bw = su_button_w(PD_FONT_TYPE_NAMES[i]);
      if (bx > x && bx + bw > x + w)
        bx = x, y += 29;
      su_button(c, bx, y, bw, 25, PD_FONT_TYPE_NAMES[i], pd_font_type(&settings) == i, SA_FONT, i, false);
      bx += bw + 5;
    }
    y += 33;
    pd_section_title(c, x, y, w, 20, pd_tr("FONT SIZE"));
    y += 26;
    bx = x;
    for (int i = 0; i < PD_FONT_SIZES; i++) {
      const int bw = su_button_w(PD_FONT_SIZE_NAMES[i]);
      if (bx > x && bx + bw > x + w)
        bx = x, y += 29;
      su_button(c, bx, y, bw, 25, PD_FONT_SIZE_NAMES[i], pd_font_size_index(&settings) == i, SA_FONT_SIZE, i, false);
      bx += bw + 5;
    }
    y += 33;
    break;
  }
  case SU_CZ_TABS: {
    y += su_head(c, x, y, w, "TAB BAR");
    y += su_text(c, x, y, w, "Five at most: hide one to show another. The rest are under MORE.", false);
    y += su_text(c, x, y, w, "Tap each to show or hide it.", true);
    int bx = x;
    for (int i = 0; i < CZ_TABS; i++) {
      const char *name = CZ_TAB_NAME[i];
      const int bw = su_button_w(name);
      if (bx > x && bx + bw > x + w)
        bx = x, y += 29;
      su_button(c, bx, y, bw, 25, name, settings.tabBar >> CZ_TAB[i] & 1, SA_TAB, CZ_TAB[i], false);
      bx += bw + 5;
    }
    y += 33;
    break;
  }
  case SU_CZ_PICTURES: {
    y += su_head(c, x, y, w, "PICTURES");
    y += su_text(c, x, y, w, "A picture of your own behind the companion, and behind the app's screens.", false);
    for (int i = 0; i < 2; i++) {
      char label[40], value[40];
      setting_label_of(i ? SET_COMPANION_BG : SET_APP_BG, label, sizeof label, value, sizeof value);
      pd_text(c, x, pd_text_y(y, 26), pd_tr(label), PD_LABEL, PD_LABEL_SHADOW);
      const int lw = pd_text_width(pd_tr(label)) + 12, bw = su_button_w(value);
      su_button(c, x + (lw > w / 2 ? lw : w / 2), y, bw, 26, value, false, i ? SA_PIC_COMPANION : SA_PIC_APP, 0, false);
      y += 34;
    }
    break;
  }
  case SU_CZ_IN_GAME:
    y += su_head(c, x, y, w, "IN A GAME");
    y += su_text(c, x, y, w, "While you play: the companion in the game's own colors, or in your theme.", false);
    for (int i = 0, bx = x; i < 2; i++) {
      const char *name = i ? "MY THEME" : "GAME COLORS";
      su_button(c, bx, y, su_button_w(name) + 20, 26, name, settings.myThemeInGame == (i == 1), SA_IN_GAME, i, false);
      bx += su_button_w(name) + 25;
    }
    y += 34;
    break;
  case SU_CZ_BATTLE:
    y += su_head(c, x, y, w, "BATTLE");
    y += su_text(c, x, y, w, "The look of the companion's battle screen. Both work the same way.", false);
    for (int i = 0, bx = x; i < 2; i++) {
      const char *name = i ? "GEN 5" : "GEN 4";
      su_button(c, bx, y, su_button_w(name) + 20, 26, name, settings.battleGen5 == (i == 1), SA_BATTLE_STYLE, i, false);
      bx += su_button_w(name) + 25;
    }
    y += 34;
    break;
  case SU_CZ_DONE: {
    y += su_head(c, x, y, w, "ALL SET");
    y += su_text(c, x, y, w, "Here's what you changed. KEEP IT, or put everything back.", false);
    const int n = cz_changed();
    char count[96], num[8];
    snprintf(num, sizeof num, "%d", n);
    if (n)
      PD_TRF1(count, "You changed {0} of the look's settings.", num);
    else
      snprintf(count, sizeof count, "%s", pd_tr("Nothing changed: the look is as it was."));
    y += su_text(c, x, y, w, count, true);
    if (n) {
      su_button(c, x, y, su_button_w("UNDO ALL"), 26, "UNDO ALL", false, SA_UNDO_ALL, 0, false);
      y += 34;
    }
    break;
  }
  default:
    y += su_head(c, x, y, w, "MAKE IT YOURS (OPTIONAL)");
    y += setup_look(c, x, y, w);
    break;
  }
  return y - y0;
}
static void setup_draw(struct pd_canvas *c) {
  const bool small = c->h < 300, welcome = setupSteps[setupStep] == SU_WELCOME;
  const int m = small ? 5 : 10;
  suCount = 0, suWanted = -1;
  int x = m, w = c->w - 2 * m, top = m, bottom = c->h - m;
  if (w > 760)
    x = (c->w - 760) / 2, w = 760;
  if (welcome) {
    const int cw = w < 440 ? w : 440;
    x += (w - cw) / 2, w = cw;
    const int need = suTotal + 2 * 14 + 12; // as tall as what's in it, as last drawn
    if (suTotal && need < bottom - top)
      top += (bottom - top - need) / 2, bottom = top + need;
  } else {
    const int bandH = small ? 28 : 34, footH = 28;
    const int f = pd_header_box(c, x, top, w, bandH);
    su_logo(c, x + f + 18, top + (bandH - 24) / 2, 24);
    char at[16];
    snprintf(at, sizeof at, "%d / %d", customizing ? setupStep + 1 : setupStep, customizing ? setupCount : setupCount - 1);
    const char *title = pd_tr(customizing ? "CUSTOMIZE" : "WELCOME TO POKEDAISY");
    if (pd_modern) {
      modern_text(c, x + f + 36, top + bandH / 2.f + 4.4f, modern_label(title), 8.8f, 2, PD_HEADER_TEXT);
      modern_text(c, x + w - f - 10 - modern_text(NULL, 0, 0, at, 8.8f, 2, 0), top + bandH / 2.f + 4.4f, at, 8.8f, 2, PD_HEADER_TEXT);
    } else {
      pd_text_fit(c, x + f + 36, pd_text_y(top, bandH), w - 2 * f - 90, title, PD_HEADER_TEXT, PD_HEADER_SHADOW);
      pd_text_right(c, x + w - f - 8, pd_text_y(top, bandH), at, PD_HEADER_TEXT, PD_HEADER_SHADOW);
    }
    top += bandH + (pd_modern ? 6 : 1);
    bottom -= footH + (small ? 4 : 8);
  }
  const int f = pd_list_box(c, x, top, w, bottom - top), pad = small ? 8 : 12;
  suTop = top + f + 2, suView = bottom - top - 2 * f - 4;
  const int ix = x + f + pad, iw = w - 2 * f - 2 * pad, iy = suTop + (welcome ? 8 : 6);
  pd_clip(c, x + f, suTop, w - 2 * f, suView);
  scroll_by(&suScroll, 0, suTotal, suView);
  suTotal = (welcome ? setup_welcome(c, ix, iy - suScroll, iw, small) : setup_page(c, ix, iy - suScroll, iw)) + 14;
  pd_unclip(c);
  scroll_thumb(c, x + w - f - 6, suTop + 2, suView - 4, suTotal, suView, suScroll);
  if (suFollow && suCursor >= 0 && suCursor < suCount) { // for the next frame
    const struct su_item *it = &suItems[suCursor];
    if (it->y < suTop + 8)
      scroll_by(&suScroll, it->y - suTop - 8 < -suScroll || it->y + suScroll - iy < suView / 2 ? -suScroll : it->y - suTop - 8, suTotal, suView);
    else if (it->y + it->h > suTop + suView - 8)
      scroll_by(&suScroll, it->y + it->h - (suTop + suView - 8), suTotal, suView);
  }
  if (!welcome) {
    const int view = suView, step = setupSteps[setupStep];
    suView = 0; // out of the card from here
    const int by = c->h - m - 28, bw = w / 4 > 110 ? (w / 4 < 170 ? w / 4 : 170) : 110;
    const bool last = setupStep == setupCount - 1, skip = (step == SU_MEDIA && !ssUser[0]) || (step == SU_COVERS && !sgdbKey[0]);
    su_button(c, x, by, bw, 28, "BACK", false, SA_BACK, 0, false);
    su_button(c, x + w - bw, by, bw, 28, last ? (customizing ? "KEEP IT" : "DONE") : skip ? "SKIP" : "NEXT|continue", !skip && suWanted < 0, SA_NEXT, 0, suWanted < 0);
    suView = view;
  }
  if (suFresh) {
    suCursor = suWanted < 0 ? 0 : suWanted;
    suFresh = false;
  }
  if (suCursor >= suCount)
    suCursor = suCount - 1;
}
/* LANGUAGE's list, over the page (library_draw_top). */
static void setup_draw_languages(struct pd_canvas *c) {
  char label[40];
  const char *rows[PD_LANGS + 1];
  rows[0] = pd_lang_label(PD_LANG_AUTO, label, sizeof label);
  for (int i = 0; i < PD_LANGS; i++)
    rows[i + 1] = pd_lang_name(i);
  const int n = PD_LANGS + 1, most = (c->h - 8 - 40) / 24, show = n < most ? n : most, w = 220, h = 36 + show * 24, x = (c->w - w) / 2, y = (c->h - h) / 2;
  int from = suLangCursor - show / 2;
  from = from > n - show ? n - show : from;
  from = from < 0 ? 0 : from;
  const int f = window(c, x, y, w, h, pd_tr("LANGUAGE"), rows + from, show, suLangCursor - from);
  for (int i = 0; i < show; i++)
    hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_SETUP, from + i);
}

static void play(void) {
  if (selected >= 0 && selected < shownCount)
    picked = games[shown[selected]].path;
  searchOpen = false; // the field closes; what it found stays, as when it's left
}

/* A GBA game's save as another emulator keeps it (VisualBoyAdvance, My Boy!), made the plain one: [data] is replaced by it
 * (pd_save_import.h). False = it isn't a save of this game. A game of another console: the file as it is. */
/* One of the original GBA games: by its hash, or by its file's name while it's being hashed (a RENAME says nothing). */
static bool gba_retail(const struct game *g) {
  bool hack = true, known = false;
  char title[96];
  const struct pd_game_entry *e = g->sha1Known ? pd_game_entry_for(g->sha1) : NULL;
  if (e)
    known = true, hack = strncmp(e->file, "Pokemon - ", 10) && strncmp(e->file, "Pocket Monsters - ", 18);
  else if (!g->sha1Known)
    pd_library_title(g->rom, title, sizeof title, &hack, &known);
  return known && !hack;
}
static bool import_shape(const struct game *g, const char *src, uint8_t **data, size_t *len, bool *half) {
  if (g->console != C_GBA) {
    const char *dot = strrchr(src, '.'); // VisualBoyAdvance's GameShark exports: only a GBA game's save comes in one
    return !dot || (strcasecmp(dot, ".sps") && strcasecmp(dot, ".xps") && strcasecmp(dot, ".gsv"));
  }
  uint8_t head[0xB0];
  struct gb_rom r = {head, 0, 0, sizeof head};
  rom_read(g->path, gb_rom_take, &r); // out of its .zip too
  struct pd_save_import_rom rom = {"", gba_retail(g)};
  if (r.len == (long)sizeof head)
    memcpy(rom.code, head + 0xAC, 4);
  uint8_t *out = malloc(PD_SAVE_IMPORT_MAX);
  size_t n = 0;
  enum pd_save_import got = out ? pd_save_import_gba(*data, *len, &rom, out, &n) : PD_SAVE_IMPORT_OTHER;
  if (got == PD_SAVE_IMPORT_OTHER) {
    free(out);
    return false;
  }
  free(*data);
  *data = out;
  *len = n;
  *half = got == PD_SAVE_IMPORT_HALF;
  return true;
}

/* IMPORT SAVE: the picked file becomes the game's save (the one it plays with), the old one backed up first, only if it
 * is still the save the player was asked about. A source that can't be read whole is refused, never written cut short. */
static bool import_write(const char *src, int gi, bool ownBackup) {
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
#ifdef PD_N3DS_SAVES
  // A 3DS game's "main" says nothing of whose it is by its name, and the game has no older one to fall back to: only one
  // that reads as this game's goes in. (One of its own backups is.)
  if (!ownBackup && is_n3ds_file(games[gi].path) && !n3ds_own_save(games[gi].path, data, got)) {
    free(data);
    say_for("It isn't this game's save.", 5000);
    return false;
  }
#else
  (void)ownBackup;
#endif
  bool half = false;
  if (!ownBackup && !import_shape(&games[gi], src, &data, &got, &half)) {
    free(data);
    say_for("It isn't this game's save.", 5000);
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
    if (half)
      say_for("Save imported, but half of the file was missing: check that it's your latest save.", 8000);
    else
      say("Save imported");
  } else
    say_for(why, 5000);
  return ok;
}

/* ---- CHEATS (the game's menu > CHEATS): the app's own .cheats file for this ROM, in the same
 * <saves>/pokedaisy/cheats/<CRC32>.cheats the core reads. The codes are listed and flipped here, and ADD / EDIT
 * write the file back, so armGBA and the mGBA GBA core both pick the change up on the next game start. ---- */
#define CHEAT_MAX 256 // an imported database brings dozens; a file the app wrote may hold more than 64, and a save writes back only what was read
#define CHEAT_NAME 64
#define CHEAT_CODE 2048
struct cheat_entry {
  char name[CHEAT_NAME], code[CHEAT_CODE], directive[24];
  bool on;
};
static struct cheat_entry cheats[CHEAT_MAX];
static int cheatCount, cheatCursor, cheatScroll;
// IMPORT FILE, the list's last row: a DS game's cheat database (usrcheat.dat) where this computer has a file window.
// cheatCursor runs from -1 (ALL CHEATS) to cheats_rows() - 1.
static bool cheatImport;
static int cheatGame;
static int cheats_rows(void) { return cheatCount + (cheatImport ? 1 : 0); }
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
  cheatGame = gi;
  cheatImport = games[gi].console == C_DS && strlen(games[gi].code) == 4 && host && host->pickAny;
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

struct cheat_import {
  int added, duplicates, full;
};
static bool cheat_take(void *ctx, const char *name, const char *code) {
  struct cheat_import *r = ctx;
  for (int i = 0; i < cheatCount; i++)
    if (!strcmp(cheats[i].code, code)) {
      r->duplicates++;
      return true;
    }
  if (cheatCount >= CHEAT_MAX) {
    r->full++;
    return true;
  }
  struct cheat_entry *e = &cheats[cheatCount++];
  memset(e, 0, sizeof *e);
  snprintf(e->name, sizeof e->name, "%s", name);
  snprintf(e->code, sizeof e->code, "%s", code);
  e->on = false; // they start OFF, as the app's
  r->added++;
  return true;
}

/* IMPORT FILE: this game's codes from a usrcheat.dat (GitLab #18: on Windows codes could only be typed in). The whole
 * database is read (DeadSkullzJr's, every game's, is ~40 MB), as the app does. */
static void cheats_import(void) {
  if (!cheatImport || cheatGame < 0 || cheatGame >= gameCount)
    return;
  const char *path = host->pickAny(pd_tr("IMPORT FILE"), LIB_PICK_CHEATS, NULL);
  if (!path || !*path)
    return;
  FILE *f = fopen(path, "rb");
  long size = -1;
  if (f && !fseek(f, 0, SEEK_END))
    size = ftell(f), rewind(f);
  uint8_t *db = size > 0 && size <= (96L << 20) ? malloc((size_t)size) : NULL;
  bool ok = db && fread(db, 1, (size_t)size, f) == (size_t)size;
  if (f)
    fclose(f);
  struct cheat_import r = {0};
  int n = ok ? pd_usrcheat_read(db, (size_t)size, games[cheatGame].code, CHEAT_CODE, cheat_take, &r) : -1;
  free(db);
  if (n < 0) {
    say("CAN'T READ THAT FILE");
    return;
  }
  if (!n) {
    say("NO CHEATS FOUND");
    return;
  }
  if (!r.added) {
    say(r.full ? "No room for more cheats" : "NO CHEATS ADDED");
    return;
  }
  if (!cheats_save()) {
    say("Couldn't write the cheat file");
    return;
  }
  char num[16], text[96];
  snprintf(num, sizeof num, "%d", r.added);
  PD_TRF1(text, "{0} CHEATS ADDED", num);
  say_for(text, 3500);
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
  import_write(importSrc, importGame, false);
}


/* The game's B menu (PLAY / FAVORITE / CHEATS / IMPORT SAVE / RESTORE BACKUP / SAVE FOLDER / RENAME / REPLACE COVER / INFO / HIDE /
 * ADD TO DESKTOP / CANCEL): A, or a click on its row. */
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
static char exePath[PATH_MAX], exeData[PATH_MAX];
static void whole_path(char *out, size_t len, const char *path) { // "." and the like said in full
#ifdef PD_SWITCH
  char *full = NULL;
#elif defined(_WIN32)
  char *full = _fullpath(NULL, path, 0);
#else
  char *full = realpath(path, NULL);
#endif
  snprintf(out, len, "%s", full ? full : path);
  free(full);
}
void library_set_exe(const char *path, const char *data) {
  snprintf(exePath, sizeof exePath, "%s", path ? path : "");
  whole_path(exeData, sizeof exeData, data);
}

static bool desktop_entries(void) {
#if defined(_WIN32) || defined(PD_SWITCH)
  return false;
#else
  const char *d = getenv("XDG_CURRENT_DESKTOP");
  return exePath[0] && d && *d && !strstr(d, "gamescope") && getenv("HOME");
#endif
}

/* ---- ADD TO STEAM (steam.h): the game as one of Steam's own list, with its cover; SETTINGS' row does PokeDaisy itself ---- */
#ifdef PD_SWITCH
static bool steam_there(void) { return false; }
static void steam_shortcut_add(const struct game *g) { (void)g; }
#else
/* Only where Steam is. Looked for once: the rows ask every frame, and Steam isn't installed meanwhile. */
static bool steam_there(void) {
  static int there = -1;
  if (there < 0) {
    char root[PATH_MAX];
    there = steam_root(root, sizeof root);
  }
  return exePath[0] && there;
}
static void steam_shortcut_add(const struct game *g) {
  char rom[PATH_MAX], cover[PATH_MAX * 2] = "", backups[PATH_MAX + 20];
  struct steam_shortcut s = {.name = "PokeDaisy", .exe = exePath, .data = exeData};
  if (g) {
    whole_path(rom, sizeof rom, g->path);
    s.name = g->title;
    s.rom = rom;
    if (g->coverPath[0])
      whole_path(cover, sizeof cover, g->coverPath);
  } else { // our own icon, which the downloads keep beside the program
    snprintf(cover, sizeof cover, "%s", exePath);
    char *slash = strrchr(cover, '/'), *back = strrchr(cover, '\\');
    slash = back > slash ? back : slash;
    snprintf(slash ? slash + 1 : cover, sizeof cover - (size_t)(slash ? slash + 1 - cover : 0), "icon.png");
    if (!is_png(cover))
      cover[0] = 0;
  }
  if (cover[0])
    s.cover = cover;
  snprintf(backups, sizeof backups, "%s/steam-backups", dataDir);
  const enum steam_result r = steam_add(&s, backups);
  const char *deck = getenv("XDG_CURRENT_DESKTOP"); // Game Mode is Steam: it can't be closed there
  say_for(r == STEAM_ADDED        ? "Added: you'll see it when you start Steam"
          : r == STEAM_UPDATED    ? "It's in Steam already"
          : r == STEAM_RUNNING    ? deck && strstr(deck, "gamescope") ? "Do this in Desktop Mode, with Steam closed"
                                                                      : "Close Steam first, then try again"
          : r == STEAM_NO_ACCOUNT ? "Sign in to Steam once, then try again"
          : r == STEAM_NONE       ? "Steam isn't there any more"
          : r == STEAM_NO_BACKUP  ? "Steam's list couldn't be backed up, so it wasn't changed"
          : r == STEAM_UNREADABLE ? "Steam's list couldn't be read, so it wasn't changed"
                                  : "Steam's list couldn't be written, so it wasn't changed",
          5000);
}
#endif

/* The game menu's rows: GBA SLOT only for the DS games that look there, TEXTURE PACK only for a 3DS game, ADD TO DESKTOP only where a desktop runs, ADD TO STEAM only
 * where Steam is. */
enum menu_row { M_PLAY, M_FAVORITE, M_CHEATS, M_IMPORT, M_RESTORE, M_SAVE_FOLDER, M_SLOT, M_TEXTURES, M_RENAME, M_COVER, M_INFO, M_HIDE, M_DESKTOP, M_STEAM, M_CANCEL, M_COUNT };
static enum menu_row menuRows[M_COUNT];
static bool slot_offered(const struct game *g);
static int menu_rows(void) {
  int n = 0;
  for (int i = 0; i < M_COUNT; i++)
    if ((i != M_DESKTOP || desktop_entries()) && (i != M_STEAM || steam_there()) &&
        (i != M_SLOT || (selected >= 0 && selected < shownCount && slot_offered(&games[shown[selected]]))) &&
        (i != M_TEXTURES || (selected >= 0 && selected < shownCount && games[shown[selected]].console == C_3DS && host && host->pickPack)))
      menuRows[n++] = (enum menu_row)i;
  return n;
}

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
      if (*s == '%') // else it's one of the spec's field codes
        fputc('%', f);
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
  // Its data folder too: without --data the saves are looked for where the desktop starts the program.
  char rom[PATH_MAX];
  whole_path(rom, sizeof rom, g->path);
  fputs(" --data ", f);
  exec_quote(f, exeData);
  fputc(' ', f);
  exec_quote(f, rom);
  fprintf(f, "\nTerminal=false\nCategories=Game;\n");
  if (g->coverPath[0])
    fprintf(f, "Icon=%s\n", g->coverPath);
  fclose(f);
  say("Added to your desktop's app menu");
}

/* ---- OPEN GAME FILES (Windows and a Linux desktop; a Mac reads the app's Info.plist): the file manager offers PokeDaisy
 * for game files, with --open. It's one of the programs offered, never put before one the player picked. The entry names
 * this program and its data folder, so a start from another folder writes it again (opens_follow). ---- */
#if defined(PD_SWITCH) || defined(PD_UWP)
static bool opens_there(void) { return false; }
static bool opens_on(void) { return false; }
static void opens_set(bool on) { (void)on; }
static void opens_follow(void) {}
#elif defined(_WIN32)
#define OPENS_ID "PokeDaisy.Game"
#define OPENS_KEY "Software\\Classes\\" OPENS_ID
static const char *const OPENS_EXT[] = {".gba", ".gb", ".gbc", ".nds", ".3ds", ".cci", ".cxi"};
static bool opens_there(void) { return exePath[0]; }
static bool reg_put(const char *key, const char *name, const char *value) {
  return RegSetKeyValueA(HKEY_CURRENT_USER, key, name, REG_SZ, value, (DWORD)strlen(value) + 1) == ERROR_SUCCESS;
}
static bool reg_is(HKEY root, const char *key, const char *value) { // value NULL: nothing there
  char now[PATH_MAX * 2] = "";
  DWORD len = sizeof now;
  const bool there = RegGetValueA(root, key, NULL, RRF_RT_REG_SZ, NULL, now, &len) == ERROR_SUCCESS && now[0];
  return value ? there && !strcmp(now, value) : !there;
}
static void opens_line(char *out, size_t len) {
  char exe[PATH_MAX];
  snprintf(exe, sizeof exe, "%s", exePath);
  for (char *c = exe; *c; c++)
    if (*c == '/')
      *c = '\\';
  snprintf(out, len, "\"%s\" --data \"%s\" --open \"%%1\"", exe, exeData);
}
static int opensOn = -1;
static bool opens_on(void) {
  if (opensOn < 0)
    opensOn = !reg_is(HKEY_CURRENT_USER, OPENS_KEY "\\shell\\open\\command", NULL);
  return opensOn;
}
static bool opens_write(void) {
  char line[PATH_MAX * 2 + 40], icon[PATH_MAX + 8];
  opens_line(line, sizeof line);
  snprintf(icon, sizeof icon, "%s,0", exePath);
  bool ok = reg_put(OPENS_KEY, NULL, "Pokemon game") && reg_put(OPENS_KEY "\\DefaultIcon", NULL, icon) &&
            reg_put(OPENS_KEY "\\Application", "ApplicationName", "PokeDaisy");
  for (size_t i = 0; ok && i < sizeof OPENS_EXT / sizeof *OPENS_EXT; i++) {
    char key[96];
    snprintf(key, sizeof key, "Software\\Classes\\%s\\OpenWithProgids", OPENS_EXT[i]);
    ok = reg_put(key, OPENS_ID, "");
    snprintf(key, sizeof key, "Software\\Classes\\%s", OPENS_EXT[i]);
    if (ok && reg_is(HKEY_CLASSES_ROOT, OPENS_EXT[i], NULL)) // nobody's yet
      ok = reg_put(key, NULL, OPENS_ID);
  }
  return ok && reg_put(OPENS_KEY "\\shell\\open\\command", NULL, line); // last: it's what says it's on
}
static void opens_set(bool on) {
  bool ok = true;
  if (on)
    ok = opens_write();
  if (!on || !ok) {
    for (size_t i = 0; i < sizeof OPENS_EXT / sizeof *OPENS_EXT; i++) {
      char key[96];
      snprintf(key, sizeof key, "Software\\Classes\\%s\\OpenWithProgids", OPENS_EXT[i]);
      RegDeleteKeyValueA(HKEY_CURRENT_USER, key, OPENS_ID);
      snprintf(key, sizeof key, "Software\\Classes\\%s", OPENS_EXT[i]);
      if (reg_is(HKEY_CURRENT_USER, key, OPENS_ID)) // ours alone: another program's stays
        RegDeleteKeyValueA(HKEY_CURRENT_USER, key, NULL);
    }
    RegDeleteTreeA(HKEY_CURRENT_USER, OPENS_KEY);
  }
  SHChangeNotify(SHCNE_ASSOCCHANGED, SHCNF_IDLIST, NULL, NULL);
  opensOn = -1;
  say_for(!ok ? "Couldn't be set up on this computer" : on ? "Open a game file from its folder to play it here"
                                                          : "PokeDaisy no longer opens game files", 4000);
}
static void opens_follow(void) {
  char line[PATH_MAX * 2 + 40];
  opens_line(line, sizeof line);
  if (opens_there() && opens_on() && !reg_is(HKEY_CURRENT_USER, OPENS_KEY "\\shell\\open\\command", line))
    opens_write();
}
#else
static bool opens_there(void) {
#ifdef __APPLE__
  return false;
#else
  return desktop_entries();
#endif
}
static void opens_file(char *dir, size_t dirLen, char *file, size_t len) {
  const char *data = getenv("XDG_DATA_HOME"), *home = getenv("HOME");
  if (data && *data)
    snprintf(dir, dirLen, "%s/applications", data);
  else
    snprintf(dir, dirLen, "%s/.local/share/applications", home ? home : "");
  snprintf(file, len, "%s/pokedaisy-files.desktop", dir); // a game's own entry always ends in its file's type
}
static int opensOn = -1;
static bool opens_on(void) {
  if (opensOn < 0) {
    char dir[PATH_MAX], file[PATH_MAX + 40];
    opens_file(dir, sizeof dir, file, sizeof file);
    opensOn = !access(file, F_OK);
  }
  return opensOn;
}
/* The desktop's list of who opens what (mimeinfo.cache); a desktop without the program reads the entries itself. */
static void opens_tell(char *dir) {
  char *const args[] = {(char *)"update-desktop-database", (char *)"-q", dir, NULL};
  posix_spawn_file_actions_t fa;
  posix_spawn_file_actions_init(&fa);
  posix_spawn_file_actions_addopen(&fa, 1, "/dev/null", O_WRONLY, 0);
  posix_spawn_file_actions_addopen(&fa, 2, "/dev/null", O_WRONLY, 0);
  pid_t pid = 0;
  if (!posix_spawnp(&pid, args[0], &fa, NULL, args, environ))
    waitpid(pid, NULL, 0);
  posix_spawn_file_actions_destroy(&fa);
}
static bool opens_write(void) {
  char dir[PATH_MAX], file[PATH_MAX + 40], tmp[PATH_MAX + 48];
  opens_file(dir, sizeof dir, file, sizeof file);
  pd_mkdir(dir);
  snprintf(tmp, sizeof tmp, "%s.tmp", file);
  FILE *f = fopen(tmp, "w");
  if (!f)
    return false;
  fputs("[Desktop Entry]\nType=Application\nName=PokeDaisy\nExec=", f);
  exec_quote(f, exePath);
  fputs(" --data ", f);
  exec_quote(f, exeData);
  // The types shared-mime-info gives .gba, .gb, .gbc, .nds, .3ds and .cci.
  fputs(" --open %f\nTerminal=false\nCategories=Game;\nMimeType=application/x-gba-rom;application/x-gameboy-rom;"
        "application/x-gameboy-color-rom;application/x-nintendo-ds-rom;application/x-nintendo-3ds-rom;\n", f);
  char icon[PATH_MAX + 16];
  snprintf(icon, sizeof icon, "%s", exePath);
  char *slash = strrchr(icon, '/');
  if (slash) {
    snprintf(slash + 1, sizeof icon - (size_t)(slash + 1 - icon), "icon.png"); // the downloads keep it beside the program
    if (is_png(icon))
      fprintf(f, "Icon=%s\n", icon);
  }
  bool ok = !ferror(f);
  ok = !fclose(f) && ok && !rename(tmp, file);
  if (!ok)
    unlink(tmp);
  else
    opens_tell(dir);
  return ok;
}
static void opens_set(bool on) {
  char dir[PATH_MAX], file[PATH_MAX + 40];
  opens_file(dir, sizeof dir, file, sizeof file);
  bool ok = on ? opens_write() : !unlink(file);
  if (!on)
    opens_tell(dir);
  opensOn = -1;
  say_for(!ok ? "Couldn't be set up on this computer" : on ? "Open a game file from its folder to play it here"
                                                          : "PokeDaisy no longer opens game files", 4000);
}
static void opens_follow(void) {
  static bool done; // once a run
  if (done || !opens_there() || !opens_on())
    return;
  done = true;
  char dir[PATH_MAX], file[PATH_MAX + 40], line[PATH_MAX * 2 + 64], *want = NULL;
  size_t wantLen = 0;
  opens_file(dir, sizeof dir, file, sizeof file);
  FILE *w = open_memstream(&want, &wantLen);
  if (!w)
    return;
  fputs("Exec=", w);
  exec_quote(w, exePath);
  fputs(" --data ", w);
  exec_quote(w, exeData);
  fclose(w);
  bool same = false;
  FILE *f = fopen(file, "r");
  while (f && fgets(line, sizeof line, f))
    same |= want && !strncmp(line, want, wantLen);
  if (f)
    fclose(f);
  free(want);
  if (!same)
    opens_write();
}
#endif

static char infoSave[PATH_MAX * 2];
static struct ss_info infoMedia; // ScreenScraper's facts, when it knows the game
static void info_open(const struct game *g) {
  if (!save_path(g, infoSave, sizeof infoSave))
    infoSave[0] = 0;
  char media[PATH_MAX * 2];
  media_path(g, "txt", media, sizeof media);
  if (!ss_info_read(media, &infoMedia) || !infoMedia.found)
    memset(&infoMedia, 0, sizeof infoMedia);
  infoOpen = true;
}

/* RESTORE BACKUP: the backups the host made of this game's save (save_backup_as in main.c: <saves>/pokedaisy-backups/
 * STEM.backup-YYYYmmdd-HHMMSS.EXT, STEM the save file's name or a shared save's), newest first. */
static int restore_newest_first(const void *a, const void *b) {
  const char *x = strstr((const char *)a, ".backup-"), *y = strstr((const char *)b, ".backup-");
  return -strcmp(x ? x : (const char *)a, y ? y : (const char *)b);
}
static void restore_open(int gi) {
  char save[PATH_MAX], dir[PATH_MAX * 2], stem[2][300];
  tool_save_path(games[gi].path, save, sizeof save);
  const char *file = strrchr(save, '/');
  file = file ? file + 1 : save;
  const char *dot = strrchr(file, '.');
  snprintf(stem[0], sizeof stem[0], "%.*s.backup-", dot && dot != file ? (int)(dot - file) : (int)strlen(file), file);
  char name[256];
  if (!rom_save_name(games[gi].path, savesDir, name, sizeof name))
    snprintf(name, sizeof name, "%s", file_name_of(games[gi].path));
  const char *ndot = strrchr(name, '.');
  snprintf(stem[1], sizeof stem[1], "%.*s.backup-", ndot && ndot != name ? (int)(ndot - name) : (int)strlen(name), name);
  backups_of(save, dir, sizeof dir);
  restoreCount = 0;
  DIR *d = opendir(dir);
  for (struct dirent *e; d && (e = readdir(d)) && restoreCount < RESTORE_MAX;) {
    if (strstr(e->d_name, ".tmp") || strlen(e->d_name) >= sizeof restoreFiles[0])
      continue;
    if (!strncmp(e->d_name, stem[0], strlen(stem[0])) || !strncmp(e->d_name, stem[1], strlen(stem[1])))
      snprintf(restoreFiles[restoreCount++], sizeof restoreFiles[0], "%s", e->d_name);
  }
  if (d)
    closedir(d);
  if (!restoreCount) {
    say("No backups of this save yet: one is made each time the game starts");
    return;
  }
  qsort(restoreFiles, restoreCount, sizeof restoreFiles[0], restore_newest_first);
  save_seen(save); // the save as the list was opened: what import_write checks it still is
  restoreGame = gi;
  restoreOpen = true;
  menuCursor = 0;
}
// A backup's row: its date and time, from the name the host gave it.
static void restore_label(int i, char *out, size_t len) {
  const char *at = strstr(restoreFiles[i], ".backup-");
  int yr, mo, dy, hr, mi, se;
  if (at && sscanf(at + 8, "%4d%2d%2d-%2d%2d%2d", &yr, &mo, &dy, &hr, &mi, &se) == 6)
    snprintf(out, len, "%04d-%02d-%02d %02d:%02d", yr, mo, dy, hr, mi);
  else
    snprintf(out, len, "%s", restoreFiles[i]);
}
// A backup picked (or -1, CANCEL / B): written over the save as IMPORT SAVE writes one, which keeps the save it
// replaces among the backups first.
static void restore_choose(int i) {
  restoreOpen = false;
  if (i < 0 || i >= restoreCount || restoreGame < 0 || restoreGame >= gameCount)
    return;
  char save[PATH_MAX], dir[PATH_MAX * 2], src[PATH_MAX * 2 + 260];
  tool_save_path(games[restoreGame].path, save, sizeof save);
  backups_of(save, dir, sizeof dir);
  snprintf(src, sizeof src, "%s/%s", dir, restoreFiles[i]);
  if (import_write(src, restoreGame, true))
    say("Backup restored");
}
/* REPLACE COVER: a PNG the player picks, kept as DATA/covers/<file>.own.png (it wins over the firmware's and
 * SteamGridDB's from the next start on) and shown at once from a copy only the UI thread touches. */
static void cover_take(int gi, const char *src);
static void cover_replace(int gi) {
  if (!host || !host->pickCover) {
    say("Picking a cover isn't available here");
    return;
  }
  const char *src = host->pickCover("REPLACE COVER");
  if (!src || !*src || gi < 0 || gi >= gameCount)
    return;
  cover_take(gi, src);
}
/* [src] (a PNG) as game [gi]'s own cover. */
static void cover_take(int gi, const char *src) {
  if (gi < 0 || gi >= gameCount)
    return;
  struct game *g = &games[gi];
  uint32_t *px = malloc((size_t)COVER * COVER * 4);
  if (!px || !cover_png_square(src, COVER, px, false)) {
    free(px);
    say("That isn't a PNG picture PokeDaisy can read");
    return;
  }
  char own[PATH_MAX + 8], tmp[PATH_MAX + 16];
  snprintf(own, sizeof own, "%.*s.own.png", (int)strlen(g->coverFile) - 4, g->coverFile);
  snprintf(tmp, sizeof tmp, "%s.tmp", own);
  FILE *in = fopen(src, "rb"), *out = in ? fopen(tmp, "wb") : NULL;
  bool ok = in && out;
  char buf[65536];
  for (size_t n; ok && (n = fread(buf, 1, sizeof buf, in)) > 0;)
    ok = fwrite(buf, 1, n, out) == n;
  ok = ok && !ferror(in);
  if (in)
    fclose(in);
  if (out && fclose(out))
    ok = false;
  if (!ok || rename(tmp, own)) {
    remove(tmp);
    free(px);
    say("Couldn't keep that cover");
    return;
  }
  free(g->ownPx);
  g->ownPx = px;
  g->serial++; // the host uploads the new picture
  say("Cover replaced");
}

/* REPLACE COVER (the app's CoverPicker): SteamGridDB's icons for the game to pick from, found and fetched on a thread
 * of its own (after the cover worker's pass: both use one curl config), FROM A FILE first. A pick is kept as the game's
 * own cover (<cover>.own.png), as a file picked is. Without a SteamGridDB key, FROM A FILE alone. */
#define PICK_MAX 24
static bool pickOpen;
static int pickGame = -1, pickCursor, pickScroll;
static SDL_Thread *pickThread;
static SDL_atomic_t pickStop, pickReady, pickState; // pickState: 0 looking, 1 found pickTotal, 2 none, 3 no answer
static int pickTotal;
static char pickUrl[PICK_MAX][512];
static uint32_t *pickPx[PICK_MAX], *pickShown[PICK_MAX]; // as fetched; at the size of its tile
static int pickShownN[PICK_MAX];
static const uint32_t *pick_shown(int i, int n) {
  if (pickPx[i] && n > 0 && (!pickShown[i] || pickShownN[i] != n)) {
    free(pickShown[i]);
    pickShown[i] = malloc((size_t)n * n * 4);
    pickShownN[i] = n;
    if (pickShown[i] && !cover_scale(pickPx[i], COVER, COVER, 0, 0, COVER, pickShown[i], n))
      memset(pickShown[i], 0, (size_t)n * n * 4);
  }
  return pickPx[i] ? pickShown[i] : NULL;
}
static void pick_file(int i, char *out, size_t len) { snprintf(out, len, "%s/covers/.pick-%d.png", dataDir, i); }
static int pick_work(void *unused) {
  (void)unused;
  while (SDL_AtomicGet(&workerRunning) && !SDL_AtomicGet(&pickStop))
    SDL_Delay(50);
  if (SDL_AtomicGet(&pickStop) || pickGame < 0 || pickGame >= gameCount || !curl_config_write()) {
    SDL_AtomicSet(&pickState, 3);
    return 0;
  }
  int id;
  enum net r = sgdb_game(&games[pickGame], &id);
  if (r != NET_OK) {
    SDL_AtomicSet(&pickState, r == NET_NONE ? 2 : 3);
    return 0;
  }
  int n = 0;
  for (int page = 0; page < 3 && n < PICK_MAX && !SDL_AtomicGet(&pickStop); page++) {
    char url[256], *body = NULL;
    snprintf(url, sizeof url, SGDB_API "/icons/game/%d?mimes=image/png&page=%d", id, page);
    if (http_get(url, &body) != NET_OK || !body || !strstr(body, "\"success\":true")) {
      free(body);
      break;
    }
    bool any = false;
    for (const char *at = strstr(body, "\"url\":\""); at && n < PICK_MAX; at = strstr(at + 6, "\"url\":\""))
      if (json_string(at, NULL, "url", pickUrl[n], sizeof pickUrl[n]) && url_safe(pickUrl[n]))
        n++, any = true;
    free(body);
    if (!any)
      break;
  }
  pickTotal = n;
  SDL_MemoryBarrierRelease();
  SDL_AtomicSet(&pickState, n ? 1 : 2);
  for (int i = 0; i < n && !SDL_AtomicGet(&pickStop); i++) {
    char path[PATH_MAX + 32];
    pick_file(i, path, sizeof path);
    const char *args[] = {"-fsSL", "--connect-timeout", "8", "--max-time", "30", "-o", path, pickUrl[i], NULL};
    uint32_t *px = malloc((size_t)COVER * COVER * 4);
    if (px && !curl_run(args, NULL) && cover_png_square(path, COVER, px, false))
      pickPx[i] = px;
    else
      free(px);
    SDL_MemoryBarrierRelease();
    SDL_AtomicSet(&pickReady, i + 1);
  }
  return 0;
}
static void pick_close(void) {
  pickOpen = false;
  if (pickThread) {
    SDL_AtomicSet(&pickStop, 1);
    SDL_WaitThread(pickThread, NULL);
    pickThread = NULL;
  }
  for (int i = 0; i < PICK_MAX; i++) {
    free(pickPx[i]);
    pickPx[i] = NULL;
    free(pickShown[i]);
    pickShown[i] = NULL;
    char path[PATH_MAX + 32];
    pick_file(i, path, sizeof path);
    remove(path);
  }
}
static void pick_open(int gi) {
  pick_close();
  pickGame = gi;
  pickCursor = pickScroll = 0;
  pickTotal = 0;
  SDL_AtomicSet(&pickStop, 0);
  SDL_AtomicSet(&pickReady, 0);
  SDL_AtomicSet(&pickState, sgdbKey[0] ? 0 : 2);
  pickOpen = true;
  if (sgdbKey[0] && curlLock)
    pickThread = SDL_CreateThread(pick_work, "cover-pick", NULL);
  if (!pickThread)
    SDL_AtomicSet(&pickState, sgdbKey[0] ? 3 : 2);
}
/* A tile: 0 FROM A FILE, 1.. the icons. */
static void pick_choose(int tile) {
  const int gi = pickGame;
  if (tile <= 0) {
    pick_close();
    cover_replace(gi);
    return;
  }
  const int i = tile - 1;
  if (i >= SDL_AtomicGet(&pickReady) || !pickPx[i])
    return; // not here yet
  char path[PATH_MAX + 32];
  pick_file(i, path, sizeof path);
  SDL_AtomicSet(&pickStop, 1);
  if (pickThread) {
    SDL_WaitThread(pickThread, NULL);
    pickThread = NULL;
  }
  cover_take(gi, path);
  pick_close();
}

/* TEXTURE PACK (the app's TexturePackWindow): the pack a 3DS game has, ADD / REPLACE and REMOVE. Azahar keeps its files
 * in <saves>/Azahar, and the host turns custom textures on for a game whose folder there has some (texture_pack.h). */
static void pack_root(char *out, size_t size) { snprintf(out, size, "%s/Azahar", savesDir); }
static void pack_read(void) {
  char root[PATH_MAX + 8];
  pack_root(root, sizeof root);
  packTextures = texture_pack_installed(root, packTitle, &packBytes);
}
static void pack_open(int gi) {
  packTitle = n3ds_title_id(games[gi].path);
  if (!packTitle) {
    say("Can't read this game");
    return;
  }
  packGame = gi;
  packError = NULL;
  pack_read();
  packOpen = true;
  menuCursor = 0;
}
static void pack_progress(int percent) { job_at(percent, 100); }
struct pack_job { char zip[PATH_MAX], root[PATH_MAX + 8]; enum texture_pack_result got; };
static void pack_job_run(void *arg) {
  struct pack_job *j = arg;
  j->got = texture_pack_install(j->zip, j->root, packTitle, pack_progress);
}
static void pack_job_remove(void *arg) { texture_pack_remove(((struct pack_job *)arg)->root, packTitle); }
// The window's rows: ADD A PACK / CANCEL, or REPLACE / REMOVE / CANCEL.
static int pack_rows(const char *rows[3]) {
  int n = 0;
  rows[n++] = packTextures ? "REPLACE" : "ADD A PACK";
  if (packTextures)
    rows[n++] = "REMOVE";
  rows[n++] = "CANCEL";
  return n;
}
static void pack_choose(int i) {
  const char *rows[3];
  const int n = pack_rows(rows);
  if (i < 0 || i >= n - 1) {
    packOpen = false;
    return;
  }
  char root[PATH_MAX + 8];
  pack_root(root, sizeof root);
  packError = NULL;
  if (i == 0) {
    const char *zip = host->pickPack("TEXTURE PACK");
    if (!zip || !*zip)
      return;
    struct pack_job j;
    snprintf(j.zip, sizeof j.zip, "%s", zip);
    snprintf(j.root, sizeof j.root, "%s", root);
    run_job("Unpacking the texture pack...", pack_job_run, &j);
    switch (j.got) {
    case TEXTURE_PACK_OK: break;
    case TEXTURE_PACK_NONE: packError = "This zip has no textures in it. A pack's pictures are named like tex1_256x128_…_mip0.png."; break;
    case TEXTURE_PACK_TOO_BIG: packError = "This pack is too big to add."; break;
    case TEXTURE_PACK_DAMAGED: packError = "This pack's zip is damaged. Download it again and try once more."; break;
    case TEXTURE_PACK_FAILED: packError = "The pack couldn't be unpacked. Check there's free space and try again."; break;
    }
  } else {
    struct pack_job j;
    snprintf(j.root, sizeof j.root, "%s", root);
    run_job("Removing the texture pack...", pack_job_remove, &j);
  }
  pack_read();
  menuCursor = 0;
}

// RENAME done: the name typed, or the game's own again when the field is left empty.
static void rename_done(bool keep) {
  if (toolTyping) { // a name for the save editor
    tool_typed(keep);
    return;
  }
  if (ssTyping) {
    ss_typed(keep);
    return;
  }
  if (bugTyping) {
    bug_note_typed(keep);
    return;
  }
  renameOpen = false;
  if (!keep || renameGame < 0 || renameGame >= gameCount)
    return;
  struct game *g = &games[renameGame];
  char clean[96];
  size_t n = 0;
  for (const char *p = renameText; *p && n + 1 < sizeof clean; p++)
    if (*p != '\t' && *p != '\n' && *p != '\r')
      clean[n++] = *p;
  while (n && clean[n - 1] == ' ')
    n--;
  clean[n] = 0;
  const char *start = clean;
  while (*start == ' ')
    start++;
  // The game's own name, worked out again: a name typed as it is (or left as it was) keeps no RENAME.
  g->custom[0] = 0;
  g->named = false;
  name_game(g);
  if (g->sha1Known)
    name_by_sha1(g);
  if (*start && strcmp(start, g->title)) {
    snprintf(g->custom, sizeof g->custom, "%s", start);
    name_game(g);
  }
  state_save();
  relist();
}

/* GBA SLOT's pick-list: the GBA games the DS game would see (a hack's save isn't laid out as it reads one). */
static bool slot_offered(const struct game *g) {
  return g->console == C_DS && pd_gba_slot_looks(g->code) && host && host->gbaSlot && host->gbaSlot();
}
static void slot_key(const struct game *g, char *out, size_t size) {
  if (!rom_save_name(g->path, savesDir, out, size))
    snprintf(out, size, "%s", file_name_of(g->path));
}
// What tells two games of one name apart: their files' "(USA, Europe) (Rev 1)", else the whole file name.
static void slot_note(const struct game *g, char *out, size_t size) {
  const char *at = strstr(g->rom, " ("), *dot = strrchr(g->rom, '.');
  at = at ? at + 1 : g->rom;
  snprintf(out, size, "%.*s", dot > at ? (int)(dot - at) : (int)strlen(at), at);
}
static void slot_open(int gi) {
  if (host->gbaSlot() == LIB_SLOT_OTHER_CORE) {
    say_for("GBA SLOT works with DS CORE on MELONDS", 5000);
    return;
  }
  char key[256], now[PATH_MAX] = "";
  slot_key(&games[gi], key, sizeof key);
  pd_game_gba_slot(savesDir, key, now, sizeof now);
  choice_begin(CH_SLOT, gi, "GBA SLOT");
  choice_add("NONE", true);
  choiceId[0] = -1;
  for (int i = 0; i < gameCount && choiceCount < CHOICE_MAX; i++) {
    const struct game *g = &games[i];
    char code[5] = "", head[0xB0];
    if (g->console != C_GBA || !gba_retail(g) || rom_head(g->path, head, sizeof head) != sizeof head)
      continue;
    memcpy(code, head + 0xAC, 4);
    if (!pd_save_layout_for(code) || !pd_gba_slot_same_language(games[gi].code, code))
      continue;
    choice_add(g->title, !strcmp(g->path, now));
    choiceId[choiceCount - 1] = i;
  }
  for (int i = 1; i < choiceCount; i++)
    for (int k = 1; k < choiceCount; k++)
      if (k != i && !strcmp(choiceNames[i], choiceNames[k]))
        slot_note(&games[choiceId[i]], choiceNotes[i], sizeof choiceNotes[i]);
  snprintf(choiceText, sizeof choiceText, "%s",
           pd_tr(choiceCount > 1 ? "The GBA game in the DS's second slot, from the game's next start. Moving Pokémon over from the DS game's menu takes them out of the GBA game's save (a backup is kept)."
                                 : "No GBA game for it here: FireRed, LeafGreen, Ruby, Sapphire or Emerald, in the DS game's language"));
  choice_show();
}
static void slot_choose(int gi, int with) {
  char key[256];
  slot_key(&games[gi], key, sizeof key);
  if (!pd_set_game_gba_slot(savesDir, key, with < 0 ? NULL : games[with].path))
    say("Couldn't write the settings file");
}

static void menu_choose(void) {
  if (selected < 0 || selected >= shownCount) {
    menuOpen = false;
    return;
  }
  struct game *g = &games[shown[selected]];
  switch (menuCursor >= 0 && menuCursor < menu_rows() ? menuRows[menuCursor] : M_CANCEL) {
  case M_PLAY:
    play();
    break;
  case M_FAVORITE:
    g->fav = !g->fav;
    g->favSet = true;
    state_save();
    relist();
    break;
  case M_CHEATS:
    menuOpen = false;
    cheats_open(shown[selected]);
    return;
  case M_IMPORT:
    import_pick();
    break;
  case M_RESTORE:
    menuOpen = false;
    restore_open(shown[selected]);
    return;
  case M_TEXTURES:
    menuOpen = false;
    pack_open(shown[selected]);
    return;
  case M_SAVE_FOLDER: // SAVE FOLDER: the host's folder browser, its pick kept in <saves>/pokedaisy/save-folders.txt
    menuOpen = false;
    if (host && host->pickSaveFolder)
      host->pickSaveFolder(g->path);
    else
      say("Picking a folder isn't available here");
    return;
  case M_SLOT:
    menuOpen = false;
    slot_open(shown[selected]);
    return;
  case M_RENAME:
    menuOpen = false;
    renameGame = shown[selected];
    snprintf(renameText, sizeof renameText, "%s", g->title);
    renameOpen = true;
    return;
  case M_COVER:
    menuOpen = false;
    pick_open(shown[selected]); // SteamGridDB's icons to pick from, or a file
    return;
  case M_INFO:
    info_open(g);
    break;
  case M_HIDE:
    g->hidden = true; // the app's HIDE: SETTINGS > HIDDEN GAMES brings it back
    state_save();
    relist();
    say("Hidden: SETTINGS > HIDDEN GAMES shows it again");
    break;
  case M_DESKTOP:
    desktop_entry(g);
    break;
  case M_STEAM:
    steam_shortcut_add(g);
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
    if ((*p < 0x20 && !(*p == '\n' && cheatFormField == 1 && n)) || *p == 0x7F) // a pasted code keeps its lines
      continue;
    dst[n++] = (char)*p;
  }
  dst[n] = 0;
}

/* What SEARCH types into: the games' query, or SETTINGS' own on that page; and what follows a change of it. */
static char *search_buf(void) { return page == P_SETTINGS ? setQuery : query; }
static void search_changed(void) {
  if (page == P_SETTINGS)
    settingsCursor = 0, settingsScroll = 0; // the rows it found, from the top
  else
    relist();
}
static void search_close(void) {
  searchOpen = false;
  search_buf()[0] = 0;
  search_changed();
}

static void seasonal_finish(bool wear) {
  const time_t now = time(NULL);
  for (int i = 0; i < pd_theme_count; i++) {
    if (pd_themes[i].id != seasonalTheme) continue;
    seasonal_mark_shown(pd_theme_season_key(&pd_themes[i], now));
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
  if (field_keys(down))
    return;
  if (toolNow != TOOL_NONE && !renameOpen) {
    tool_keys(down);
    return;
  }
  followCursor = true; // keys move a cursor: the list it's in scrolls to it
#ifdef PD_RETROACHIEVEMENTS
  if (raPrompt)
    return; // text input owns the keys (field_keys)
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
    // From ALL CHEATS (-1) to IMPORT FILE: up stopped at the first code, so the master switch was out of reach, and A
    // on it (the cursor's place with no codes) flipped a code before the list's start.
    if (down & LIB_UP) {
      if (cheatCursor > -1)
        cheatCursor--;
    }
    if (down & LIB_DOWN) {
      if (cheatCursor + 1 < cheats_rows())
        cheatCursor++;
    }
    if (down & LIB_A) {
      if (cheatCursor < 0)
        settings.cheats = !settings.cheats, look_save();
      else if (cheatCursor < cheatCount) {
        cheats[cheatCursor].on = !cheats[cheatCursor].on;
        if (!cheats_save())
          say("Couldn't write the cheat file");
      } else
        cheats_import();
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
        import_write(importSrc, importGame, false);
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
      if (shownCount && page == P_GAMES)
        play();
      return;
    }
  } else if ((page == P_GAMES || page == P_SETTINGS) && (down & LIB_SELECT)) {
    searchOpen = true; // SELECT opens SEARCH (as its header button does; SETTINGS' own on that page)
    focus = F_GAMES;
    return;
  }
#ifdef PD_UPDATES
  if (updateWin.open) {
    pd_update_move(&updateWin, !!(down & LIB_RIGHT) - !!(down & LIB_LEFT));
    if (down & LIB_A)
      update_chosen(pd_update_press(&updateWin));
    else if (down & (LIB_B | LIB_START | LIB_MENU))
      update_chosen(pd_update_back(&updateWin));
    return;
  }
#endif
  if (supportWin.open) {
    pd_support_move(&supportWin, !!(down & LIB_RIGHT) - !!(down & LIB_LEFT), !!(down & LIB_DOWN) - !!(down & LIB_UP));
    if (down & LIB_A)
      support_chosen(pd_support_press(&supportWin));
    else if (down & (LIB_B | LIB_START | LIB_MENU))
      support_chosen(pd_support_back(&supportWin));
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
  if (sfStage) {
    const int n = sfStage == SF_MENU ? 3 : sfCount + 1; // EXPORT, IMPORT, CANCEL / the files, then CANCEL
    if (down & LIB_UP)
      menuCursor = (menuCursor + n - 1) % n;
    if (down & LIB_DOWN)
      menuCursor = (menuCursor + 1) % n;
    if (down & LIB_A) {
      if (sfStage == SF_MENU)
        sf_menu_choose(menuCursor);
      else
        sf_import(menuCursor < sfCount ? menuCursor : -1);
    } else if (down & (LIB_B | LIB_START | LIB_MENU))
      sfStage = SF_OFF;
    return;
  }
  if (setupOpen) {
    setup_keys(down);
    return;
  }
  if (bugAsk) {
    const char *rows[3];
    const int n = ask_rows(rows);
    if (down & (LIB_LEFT | LIB_UP))
      menuCursor = (menuCursor + n - 1) % n;
    if (down & (LIB_RIGHT | LIB_DOWN))
      menuCursor = (menuCursor + 1) % n;
    if (down & LIB_A)
      ask_choose(menuCursor);
    else if (down & (LIB_B | LIB_START | LIB_MENU))
      ask_choose(-1);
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
  if (pickOpen) { // REPLACE COVER's tiles: the D-pad walks them, A picks, B closes
    const int tiles = 1 + (SDL_AtomicGet(&pickState) == 1 ? pickTotal : 0), cols = 4;
    if (down & LIB_LEFT)
      pickCursor = pickCursor > 0 ? pickCursor - 1 : 0;
    if (down & LIB_RIGHT)
      pickCursor = pickCursor + 1 < tiles ? pickCursor + 1 : pickCursor;
    if (down & LIB_UP)
      pickCursor = pickCursor >= cols ? pickCursor - cols : pickCursor;
    if (down & LIB_DOWN)
      pickCursor = pickCursor + cols < tiles ? pickCursor + cols : pickCursor;
    if (down & LIB_A)
      pick_choose(pickCursor);
    else if (down & (LIB_B | LIB_MENU))
      pick_close();
    return;
  }
  if (renameOpen) {
#ifdef PD_SWITCH
    if (down & (LIB_B | LIB_MENU))
      rename_done(false);
#else
    if (down & LIB_START)
      rename_done(true);
    if (down & LIB_MENU)
      rename_done(false);
#endif
    return; // typed: Enter keeps it, Esc cancels (library_search_key)
  }
  if (restoreOpen) {
    const int n = restoreCount + 1; // the backups, then CANCEL
    if (down & LIB_UP)
      menuCursor = (menuCursor + n - 1) % n;
    if (down & LIB_DOWN)
      menuCursor = (menuCursor + 1) % n;
    if (down & LIB_A)
      restore_choose(menuCursor < restoreCount ? menuCursor : -1);
    if (down & (LIB_B | LIB_START))
      restoreOpen = false;
    return;
  }
  if (packOpen) {
    const char *rows[3];
    const int n = pack_rows(rows);
    if (down & LIB_UP)
      menuCursor = (menuCursor + n - 1) % n;
    if (down & LIB_DOWN)
      menuCursor = (menuCursor + 1) % n;
    if (down & LIB_A)
      pack_choose(menuCursor);
    else if (down & (LIB_B | LIB_START))
      packOpen = false;
    return;
  }
  if (choiceKind) {
    choice_keys(down);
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
    if (menuHalf && (down & (LIB_LEFT | LIB_RIGHT))) { // the other column's row beside it
      int to = menuCursor < menuHalf ? menuCursor + menuHalf : menuCursor - menuHalf;
      menuCursor = to < menu_rows() ? to : menu_rows() - 1;
    }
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
    int n = settings_listed();
    if (!n) { // a search that found nothing: SELECT to change it, B to clear it
      if (down & LIB_B)
        search_close();
      else if (down & LIB_LEFT)
        focus = F_RAIL, railCursor = P_SETTINGS;
      return;
    }
    if (down & LIB_UP)
      settingsCursor = (settingsCursor + n - 1) % n;
    if (down & LIB_DOWN)
      settingsCursor = (settingsCursor + 1) % n;
    if (down & (LIB_L | LIB_R))
      settings_group_step(down & LIB_R ? 1 : -1);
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
      toolCursor = (toolCursor + tools_shown() - 1) % tools_shown();
    if (down & LIB_DOWN)
      toolCursor = (toolCursor + 1) % tools_shown();
    if (down & LIB_A) {
      tool_open(toolCursor);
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
    if ((down & LIB_RIGHT) && headerCursor < HB_COUNT - 1)
      headerCursor++;
    if (down & LIB_DOWN)
      focus = F_PILLS;
    if (down & LIB_A) {
      header_press(headerCursor);
      return;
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

bool library_tool_open(void) { return toolNow != TOOL_NONE; }
bool library_quit(void) { return quit; }

const char *library_status_name(const char *path) {
  // [hack] doesn't tell: a DS cart is retail by its header alone, whatever its file is called.
  for (int i = 0; i < gameCount; i++)
    if (!strcmp(games[i].path, path))
      return games[i].named || retail_name(games[i].title) ? games[i].title : NULL;
  // Opened without the list (Steam, a launcher): by the same rule. Asked every frame, worked out once a game.
  static char last[PATH_MAX], name[128];
  if (strcmp(last, path)) {
    snprintf(last, sizeof last, "%s", path);
    bool hack = false, supported = false;
    char tidy[128];
    pd_library_title(pd_base_name(path), tidy, sizeof tidy, &hack, &supported);
    if (supported)
      snprintf(name, sizeof name, "%s", tidy);
    else
      pretty(tidy, name, sizeof name);
    if (!supported && !retail_name(name))
      name[0] = 0;
  }
  return *name ? name : NULL;
}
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
    {0xD9302E, 0xC22422, 0xFFFFFF, 0x5C0A0A}, {0x2B9C5A, 0x22874D, 0xFFFFFF, 0x0B3D22},
};
static const char *const VIEW_NAMES[V_COUNT] = {"ALL", "FAVORITES", "RECENT", "GB", "GBC", "GBA", "DS", "GC", "HACKS", "3DS"};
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
  if (pd_modern) { // round a button's capsule, or a card's corners
    modern_ring(c, x - 0.5f, y - 0.5f, w + 1, h + 1, h <= 34 ? h / 2.f : 7, FOCUS_RING);
    return;
  }
  pd_fill(c, x + 2, y, w - 4, 2, FOCUS_RING);
  pd_fill(c, x + 2, y + h - 2, w - 4, 2, FOCUS_RING);
  pd_fill(c, x, y + 2, 2, h - 4, FOCUS_RING);
  pd_fill(c, x + w - 2, y + 2, 2, h - 4, FOCUS_RING);
  pd_fill(c, x + 1, y + 1, 2, 2, FOCUS_RING);
  pd_fill(c, x + w - 3, y + 1, 2, 2, FOCUS_RING);
  pd_fill(c, x + 1, y + h - 3, 2, 2, FOCUS_RING);
  pd_fill(c, x + w - 3, y + h - 3, 2, 2, FOCUS_RING);
}

/* The PokeDaisy page (the app's DaisyBackdrop, still): soft blobs and a dot grid; kept per size and light / dark. */
struct page_picture { uint32_t *px; int w, h, s, dark; };
static void page_draw(struct pd_canvas *c, struct page_picture *p) {
  if (pd_modern) {
    modern_page(c, 0);
    return;
  }
  const int s = pd_scale_of(c), w = c->w * s, h = c->h * s;
  if (!p->px || p->w != w || p->h != h || p->s != s || p->dark != pd_dark) {
    free(p->px);
    *p = (struct page_picture){malloc((size_t)w * h * 4), w, h, s, pd_dark};
    static const struct { int x, y, yw, r; uint32_t day, night; } BLOBS[3] = {
        {11, 0, 9, 23, 0xFFD2CC, 0x6A2F45}, {90, 18, 20, 20, 0xFFF0B0, 0x6A4418}, {45, 100, 5, 25, 0xD6E2FF, 0x233A7A}};
    int big = w > h ? w : h;
    for (int y = 0; p->px && y < h; y++)
      for (int x = 0; x < w; x++) {
        uint32_t col = pd_dark ? 0x12141C : 0xF7F6FB;
        for (int i = 0; i < 3; i++) {
          int bx = BLOBS[i].x * w / 100, by = BLOBS[i].y * h / 100 + BLOBS[i].yw * big / 100;
          int r = BLOBS[i].r * big / 100, reach = 2 * r, dx = x - bx, dy = y - by;
          long d2 = (long)dx * dx + (long)dy * dy;
          if (d2 >= (long)reach * reach)
            continue;
          int k = 140;
          if (d2 > (long)r * r)
            k = 140 * (reach - (int)sqrt((double)d2)) / (reach - r);
          col = pd_mix(col, pd_dark ? BLOBS[i].night : BLOBS[i].day, k);
        }
        if (x / s % 12 == 0 && y / s % 12 == 0)
          col = pd_mix(col, pd_dark ? 0xFFFFFF : 0x1D1B26, pd_dark ? 16 : 23);
        p->px[(size_t)y * w + x] = col;
      }
  }
  if (p->px)
    memcpy(c->px, p->px, (size_t)w * h * 4);
}
static struct page_picture pagePicture, secondPicture;
/* MY LOOK's APP BACKGROUND (the app's LookBackground): a picture of the player's own behind the game list, kept as
 * DATA/look/app-background.png, filling the window (cut to its shape, as the app's ContentScale.Crop). A PNG of at most
 * 16 MB and 2048 pixels a side (the app's LookLimits: checked by its bytes as it's read). */
#define LOOK_BYTES_MAX (16L * 1024 * 1024)
/* The two pictures MY LOOK keeps: APP BACKGROUND (behind the game list) and COMPANION BACKGROUND (behind the companion's
 * tabs in a game, lent to the core: library_companion_backdrop). Each decoded once, then cut to the size asked for. */
static struct look_slot {
  uint32_t *px, *scaled;
  int w, h, sw, sh;
  bool tried, scaledDark;
} looks[LOOK_SLOTS];
static void look_path_of(int slot, char *out, size_t n) {
  snprintf(out, n, "%s/look/%s.png", dataDir, slot == LOOK_COMPANION ? "companion-background" : "app-background");
}
static void look_forget_of(int slot) {
  free(looks[slot].px);
  free(looks[slot].scaled);
  looks[slot] = (struct look_slot){0};
  if (slot == LOOK_APP)
    look_forget_of(LOOK_SAME_AS_APP);
}
static bool look_have_of(int slot) {
  char p[PATH_MAX + 48];
  look_path_of(slot, p, sizeof p);
  struct stat st;
  return !stat(p, &st);
}
static bool look_have(void) { return look_have_of(LOOK_APP); }
static bool look_companion_kept(void) { return look_have_of(LOOK_COMPANION); }
/* [slot]'s picture at w x h pixels (cut to that shape from its middle, as the app's ContentScale.Crop), over the page's
 * colour where it's see-through; the companion's also dimmed toward the night page in [dark] (backdropScrim's 0.55). */
static const uint32_t *look_scaled(int slot, int w, int h, bool dark) {
  struct look_slot *l = &looks[slot];
  if (!l->tried) {
    l->tried = true;
    char p[PATH_MAX + 48];
    look_path_of(slot, p, sizeof p);
    l->px = cover_png_read(p, &l->w, &l->h);
  }
  if (!l->px || l->w <= 0 || l->h <= 0 || w <= 0 || h <= 0)
    return NULL;
  if (l->scaled && l->sw == w && l->sh == h && l->scaledDark == dark)
    return l->scaled;
  free(l->scaled);
  l->scaled = malloc((size_t)w * h * 4);
  if (!l->scaled)
    return NULL;
  l->sw = w, l->sh = h, l->scaledDark = dark;
  // The larger of the two scales covers the window; its middle is kept.
  const double k = (double)w / l->w > (double)h / l->h ? (double)w / l->w : (double)h / l->h;
  const double ox = (l->w - w / k) / 2, oy = (l->h - h / k) / 2;
  const uint32_t under = dark ? 0x12141C : 0xF7F6FB;
  for (int y = 0; y < h; y++) {
    int sy = (int)(oy + (y + 0.5) / k);
    sy = sy < 0 ? 0 : sy >= l->h ? l->h - 1 : sy;
    for (int x = 0; x < w; x++) {
      int sx = (int)(ox + (x + 0.5) / k);
      sx = sx < 0 ? 0 : sx >= l->w ? l->w - 1 : sx;
      const uint32_t px = l->px[(size_t)sy * l->w + sx];
      uint32_t col = pd_mix(under, px & 0xFFFFFF, (int)(px >> 24));
      if (dark && slot != LOOK_APP)
        col = pd_mix(col, 0x12141C, 140);
      l->scaled[(size_t)y * w + x] = col;
    }
  }
  return l->scaled;
}
static bool look_picture(struct pd_canvas *c) {
  const int s = pd_scale_of(c), w = c->w * s, h = c->h * s;
  const uint32_t *px = look_scaled(LOOK_APP, w, h, pd_dark);
  if (!px)
    return false;
  memcpy(c->px, px, (size_t)w * h * 4);
  return true;
}
/* PD_ENV_GET_BACKDROP's answer (main.c): COMPANION BACKGROUND for a core's companion ([which] 1: its own picture, 2: the
 * game list's; 0 = as its SETTINGS picks), or NULL. On the thread that runs the core and draws the game list. */
void library_data_dir(const char *data, const char *saves) {
  if (!dataDir[0] && data)
    snprintf(dataDir, sizeof dataDir, "%s", data);
  if (!savesDir[0] && saves)
    snprintf(savesDir, sizeof savesDir, "%s", saves); // GBA SLOT's game, for a DS game started on its own
  if (!settingsFile[0] && saves) {
    snprintf(settingsFile, sizeof settingsFile, "%s/pokedaisy/settings.ini", saves);
    pd_settings_load(&settings, settingsFile);
  }
  static bool recovered; // the host's start, with a game list or straight into a game: before any save is read
  if (!recovered)
    saves_recover();
  recovered = true;
}
const uint32_t *library_companion_backdrop(int which, int w, int h, bool dark) {
  if (!dataDir[0])
    return NULL;
  if (!which)
    which = settings.companionBg;
  if (which != 1 && which != 2)
    return NULL;
  return look_scaled(which == 1 ? LOOK_COMPANION : LOOK_SAME_AS_APP, w, h, dark);
}
/* A PNG the player picks for [slot] (APP / COMPANION BACKGROUND), copied in after it reads (16 MB and 2048 a side at most:
 * the app's LookLimits), so the original can move or go. True when it's in. */
static bool look_take(int slot) {
  if (!host || !host->pickCover) {
    say("Picking a picture isn't available here");
    return false;
  }
  const char *src = host->pickCover(slot == LOOK_COMPANION ? "COMPANION BACKGROUND" : "APP BACKGROUND");
  if (!src || !*src)
    return false;
  struct stat st;
  int w, h;
  uint32_t *test = !stat(src, &st) && st.st_size > 0 && st.st_size <= LOOK_BYTES_MAX ? cover_png_read(src, &w, &h) : NULL;
  if (!test) {
    say("That isn't a PNG picture PokeDaisy can read");
    return false;
  }
  free(test);
  char dir[PATH_MAX + 8], dst[PATH_MAX + 48], tmp[PATH_MAX + 56];
  snprintf(dir, sizeof dir, "%s/look", dataDir);
  pd_mkdir(dir);
  look_path_of(slot, dst, sizeof dst);
  snprintf(tmp, sizeof tmp, "%s.tmp", dst);
  FILE *in = fopen(src, "rb"), *out = in ? fopen(tmp, "wb") : NULL;
  bool ok = in && out;
  char buf[65536];
  for (size_t n; ok && (n = fread(buf, 1, sizeof buf, in)) > 0;)
    ok = fwrite(buf, 1, n, out) == n;
  ok = ok && !ferror(in);
  if (in)
    fclose(in);
  if (out && fclose(out))
    ok = false;
  if (!ok || rename(tmp, dst)) {
    remove(tmp);
    say("Couldn't keep that picture");
    return false;
  }
  look_forget_of(slot);
  return true;
}
static void look_remove(int slot) {
  char p[PATH_MAX + 48];
  look_path_of(slot, p, sizeof p);
  remove(p);
  look_forget_of(slot);
}
/* APP BACKGROUND's row: DEFAULT picks a PNG; MY PICTURE goes back to DEFAULT (the picture removed). A companion that wore
 * it (SAME AS APP) goes back to its own backdrop with it. */
static void look_choose(void) {
  if (look_have()) {
    look_remove(LOOK_APP);
    if (settings.companionBg == 2)
      settings.companionBg = 0;
    look_save();
    return;
  }
  look_take(LOOK_APP);
}
/* COMPANION BACKGROUND's row (the app's list in steps): DEFAULT, then SAME AS APP where the game list has a picture, then
 * MY PICTURE (a PNG picked each time it's reached: so a new one replaces the last), then DEFAULT again, the picture gone. */
static void look_companion_step(void) {
  int next = settings.companionBg == 0 ? (look_have() ? 2 : 1) : settings.companionBg == 2 ? 1 : 0;
  if (next == 1 && !look_take(LOOK_COMPANION))
    next = settings.companionBg == 2 ? 0 : settings.companionBg; // picking was cancelled: on past it
  if (settings.companionBg == 1 && next == 0)
    look_remove(LOOK_COMPANION);
  settings.companionBg = next;
  look_save();
}
static void backdrop(struct pd_canvas *c) {
  if (!look_picture(c))
    page_draw(c, &pagePicture);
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
  if (pd_modern) {
    static const int GLYPHS[] = {PD_GLYPH_GAMES, PD_GLYPH_TOOLS, PD_GLYPH_SETTINGS, PD_GLYPH_ACHIEVEMENTS};
    modern_shadow(c, 0, -8, rw - 4, c->h + 16, 0.5f);
    pd_fill(c, 0, 0, rw - 4, c->h, PD_LIST_FILL);
    for (int i = 0; i < P_COUNT; i++) {
      const int x = 5, y = M + i * 62, w = rw - 14, ih = 56;
      const bool on = page == i;
      const uint32_t ink = on ? PD_VALUE : PD_MUTED;
      if (on)
        modern_box(c, x + w / 2.f - 24, y + 4, 48, 28, 14, PD_ROW_SELECTED, PD_ROW_SELECTED);
      modern_icon(c, GLYPHS[i], x + w / 2.f - 10, y + 8, 20, ink);
      const char *name = pd_tr(PAGE_NAMES[i]);
      pd_text(c, x + (w - pd_text_width(name)) / 2, y + 35, name, ink, PD_NO_SHADOW);
      if (focus == F_RAIL && railCursor == i)
        modern_ring(c, x, y, w, ih, 9, FOCUS_RING);
      hit_add(x, y, w, ih, LIB_HIT_RAIL, i);
    }
    return;
  }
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

static const char *const PLUS_ROWS[] = {"...11...", "...11...", "...11...", "11111111", "11111111", "...11...", "...11...", "...11..."};
static const struct pd_mono PLUS_ICON = {8, 8, PLUS_ROWS};
static const char *const REFRESH_ROWS[] = {"....1111..1.", "..111..1111.", ".11......11.", ".1.....1111.", "11..........", "11..........",
                                           "11.........1", ".1........11", ".11......11.", "..111..111..", "....1111...."};
static const struct pd_mono REFRESH_ICON = {12, 11, REFRESH_ROWS};
static void draw_header(struct pd_canvas *c, int x, int w, const char *title, bool buttons, bool back) {
  int f, top = M, hh = HEADER_H; // the band's face: everything in the header is centred in it
  if (pd_modern) {
    const int bx = rail_w() - 4, bh = M + HEADER_H;
    modern_shadow(c, bx, -8, c->w - bx + 8, bh + 8, 0.5f);
    modern_box(c, bx, 0, c->w - bx, bh, 0.5f, pd_mix(pd_style->headerFill, 0xFFFFFF, 24), pd_style->headerFill);
    f = 2;
    top = 0, hh = bh;
  } else if (pd_style) {
    // The app's LibraryHeaderBar: a band docked to the screen's top and right edges and to the rail, its frame only along
    // the bottom; the header's buttons as keys.
    const int bx = rail_w(), bw = c->w - bx, bh = M + HEADER_H;
    pd_fill(c, bx, 0, bw, bh, pd_style->header[0].color);
    pd_fill(c, bx, 0, bw, bh - 1, pd_style->header[1].color);
    pd_fill(c, bx, 0, bw, bh - 2, pd_style->headerFill);
    f = 2;
    top = 0, hh = bh - 2;
  } else
    f = pd_title_box(c, x, M, w, HEADER_H, PD_TITLE_FILL);
  if (back) { // a tool's page: the arrow back to TOOLS, in the flower's place
    const int bw = 26, bh = HEADER_H - 8, bx = x + f, by = top + (hh - bh) / 2;
    if (pd_modern)
      modern_icon(c, PD_GLYPH_BACK, bx + 3, by + bh / 2.f - 10, 20, 0xFFFFFF);
    else if (pd_style)
      pd_key(c, bx, by, bw, bh, &pd_style->button);
    else
      pd_layered_two_tone(c, bx, by, bw, bh, 3, pd_cur->chip, pd_cur->chipCount, pd_cur->tabIdleFill, 0);
    if (!pd_modern)
      pd_triangle(c, bx + bw / 2 - 3, by + bh / 2 - 5 - (pd_style ? 1 : 0), 5, PD_LEFT, pd_style ? pd_style->button.text : PD_LABEL);
    hit_add(bx, by, bw, bh, LIB_HIT_BACK, 0);
  } else if (pd_modern)
    modern_logo(c, x + f, top + (hh - 27) / 2.f, 27);
  else
    lib_draw_logo_24(c, x + f + 1, top + (hh - 24) / 2);
  if (pd_modern)
    modern_text(c, x + f + 33, top + hh / 2.f + 4.6f, modern_label(pd_tr(title)), 9.2f, 2, PD_HEADER_TEXT);
  else
    pd_text(c, x + f + 32, pd_text_y(top, hh), pd_tr(title), PD_HEADER_TEXT, PD_HEADER_SHADOW);
  if (!buttons)
    return;
  // SEARCH's field, between the title and the buttons, while it's open or a search is on (the app's header search).
  if (searchOpen || *query) {
    const int titleW = pd_modern ? (int)modern_text(NULL, 0, 0, modern_label(pd_tr(title)), 9.2f, 2, 0) + 1 : pd_text_width(pd_tr(title));
    const int fx = x + f + 32 + titleW + 14, fr = x + w - HB_COUNT * (pd_modern ? HEADER_H - 1 : 30) - 4;
    if (fr - fx > 60) {
      const int fh = HEADER_H - 8, fy = top + (hh - fh) / 2;
      int lf = pd_list_box(c, fx, fy, fr - fx, fh);
      int tx = fx + lf + 4, tw = fr - fx - 2 * lf - 8, ty = pd_text_y(fy, fh);
      hit_add(fx, fy, fr - fx, fh, LIB_HIT_SEARCH, 0);
      if (searchOpen)
        tw -= search_paste(c, fx + lf + 4 + tw, fy, fh);
      if (*query)
        pd_text_fit(c, tx, ty, tw - 6, query, PD_LABEL, PD_LABEL_SHADOW);
      else
        pd_text_fit(c, tx, ty, tw - 6, pd_tr("SEARCH"), PD_MUTED, PD_MUTED_SHADOW);
      if (searchOpen && (SDL_GetTicks() / 500) % 2 == 0) { // the caret
        int cx = tx + (*query ? pd_text_width(query) + 1 : 0);
        if (cx < tx + tw - 2)
          pd_fill(c, cx, ty + 3, 2, 12, PD_LABEL);
      }
    }
  }
  // At the window's right end.
  for (int i = 0; pd_modern && i < HB_COUNT; i++) {
    const int d = HEADER_H - 5, bx = x + w - (HB_COUNT - i) * (d + 4) + 4, by = top + (hh - d) / 2;
    modern_veil(c, bx, by, d, d, d / 2.f, 0xFFFFFF, (i == 1 && searchOpen) ? 90 : 46);
    const int glyphs[HB_COUNT] = {PD_GLYPH_SORT, PD_GLYPH_SEARCH, grid ? PD_GLYPH_LIST : PD_GLYPH_GRID, PD_GLYPH_ADD, PD_GLYPH_REFRESH};
    modern_icon(c, glyphs[i], bx + d / 2.f - 8, by + d / 2.f - 8, 16, 0xFFFFFF);
    if (focus == F_HEADER && headerCursor == i)
      ring(c, bx, by, d, d);
    hit_add(bx, by, d, d, HEADER_HITS[i], 0);
  }
  for (int i = 0; !pd_modern && i < HB_COUNT; i++) {
    int bw = 26, bh = HEADER_H - 8, bx = x + w - (HB_COUNT - i) * (bw + 4) + 4, by = top + (hh - bh) / 2;
    if (pd_style)
      pd_key(c, bx, by, bw, bh, &pd_style->button);
    else
      pd_layered_two_tone(c, bx, by, bw, bh, 3, pd_cur->chip, pd_cur->chipCount, pd_cur->tabIdleFill, 0);
    const struct pd_mono *const icons[HB_COUNT] = {&SORT_ICON, &PD_ICON_SEARCH, grid ? &LIST_ICON : &GRID_ICON, &PLUS_ICON, &REFRESH_ICON}, *icon = icons[i];
    const int sc = icon->w > 10 ? 1 : 2; // the 16-pixel search glass at 1x, the 7-pixel icons at 2x
    mono(c, icon, bx + (bw - icon->w * sc) / 2, by + (bh - icon->h * sc) / 2 - (pd_style ? 1 : 0), sc,
         pd_style ? pd_style->button.text : PD_LABEL);
    if ((focus == F_HEADER && headerCursor == i) || (i == 1 && searchOpen))
      ring(c, bx, by, bw, bh);
    hit_add(bx, by, bw, bh, HEADER_HITS[i], 0);
  }
}

static int pill_width(int v) {
  char count[16];
  snprintf(count, sizeof count, "%d", counts[v]);
  if (pd_modern)
    return 10 + ((v == V_FAV || v == V_RECENT) ? 17 : 12) + pd_text_width(pd_tr(VIEW_NAMES[v])) + 5 + pd_text_width(count) + 10 + 5;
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
    if (pd_modern) { // a white capsule with the view's dot, or its picture, and the count in a pale one
      const float r = PILL_H / 2.f;
      modern_shadow(c, px, y, pw, PILL_H, r);
      modern_box(c, px, y, pw, PILL_H, r, on ? pd_mix(k->back, 0xFFFFFF, 46) : PD_TITLE_FILL, on ? k->back : PD_TITLE_FILL);
      const uint32_t mark = on ? 0xFFFFFF : pd_dark ? pd_mix(k->back, 0xFFFFFF, 64) : k->back, ink = on ? 0xFFFFFF : PD_LABEL;
      int tx = px + 10;
      if (v == V_FAV || v == V_RECENT) {
        modern_icon(c, v == V_FAV ? PD_GLYPH_STAR : PD_GLYPH_CLOCK, tx - 1, y + r - 7, 14, mark);
        tx += 17;
      } else {
        modern_box(c, tx, y + r - 3.5f, 7, 7, 3.5f, mark, mark);
        tx += 12;
      }
      tx += pd_text(c, tx, pd_text_y(y, PILL_H), pd_tr(VIEW_NAMES[v]), ink, PD_NO_SHADOW) + 5;
      char count[16];
      snprintf(count, sizeof count, "%d", counts[v]);
      const int cw = pd_text_width(count) + 10;
      modern_veil(c, tx, y + r - 7.5f, cw, 15, 7.5f, on ? 0xFFFFFF : k->back, on ? 64 : 34);
      pd_text(c, tx + 5, pd_text_y(y, PILL_H), count, on ? 0xFFFFFF : PD_MUTED, PD_NO_SHADOW);
      if (focus == F_PILLS && on)
        ring(c, px, y, pw, PILL_H);
      hit_add_clipped(px, y, pw, PILL_H, x, y - 2, w, PILL_H + 4, LIB_HIT_PILL, v);
      px += pw + 6;
      continue;
    }
    // A type's tag in the GBA games: one flat colour with soft corners, a light line along its top and a dark one along its
    // bottom. The open view's is that; the others are its outline round the windows' paper.
    const uint32_t edge = on ? pd_mix(k->back, k->shadow, 150) : k->back;
    pd_soft_rect(c, px, y, pw, PILL_H, 7, edge);
    if (on) {
      pd_soft_rect(c, px + 1, y + 1, pw - 2, PILL_H - 2, 6, pd_mix(k->back, 0xFFFFFF, 90));
      pd_soft_rect(c, px + 1, y + 2, pw - 2, PILL_H - 3, 6, pd_mix(k->back, k->shadow, 70));
      pd_soft_rect(c, px + 1, y + 2, pw - 2, PILL_H - 5, 6, k->back);
    } else
      pd_soft_rect(c, px + 2, y + 2, pw - 4, PILL_H - 4, 5, PD_TITLE_FILL);
    uint32_t text = on ? 0xFFFFFF : pd_dark ? PD_TITLE_TEXT : k->shadow,
             shadow = on ? k->shadow : pd_mix(PD_TITLE_FILL, k->back, 70);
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
  case '3': return "111001011001111";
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
          : g->console == C_3DS ? V_3DS
                               : V_DS;
  const char *label = g->hack ? "HACK"
                      : g->console == C_GB ? "GB"
                      : g->console == C_GBC ? "GBC"
                      : g->console == C_GBA ? "GBA"
                      : g->console == C_GC ? "GC"
                      : g->console == C_3DS ? "3DS"
                                           : "NDS";
  const struct look *k = &LOOKS[v];
  if (pd_modern) {
    modern_cover(c, x, y, s, k->back, k->shadow, label);
    return;
  }
  enum { GRID = 18 };
  int cell = s / GRID > 0 ? s / GRID : 1, top = y + (s - cell * GRID) / 2;
  pd_fill(c, x, y, s, s, k->back);
  for (int gy = 0; gy * cell < s; gy++)
    for (int gx = 0; gx * cell < s; gx++)
      if ((gx + gy) % 4 < 1)
        pd_fill(c, x + gx * cell, y + gy * cell, cell, cell, k->stripe);
  int width = -1;
  for (const char *p = label; *p; p++)
    width += (*p == 'N' ? 4 : 3) + 1;
  // Centred in pixels: most names are an odd number of cells wide, half a cell off on the grid's even 18.
  const int left = x + (s - width * cell) / 2;
  for (int pass = 0; pass < 2; pass++) {
    int gx = 0, gy = (GRID - 5) / 2;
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
  if (!pd_modern) // VIEW MODERN: the cover alone, its own corners round
    pd_layered_box(c, x, y, s, s, 3, frame, 2, pd_cur->imageWell);
  if (g->ownPx && spotCount < 64)
    spots[spotCount++] = (struct lib_cover){x + 2, y + 2, s - 4, s - 4, contentX, clipY, contentW, clipH,
                                            (int)(g - games), g->serial, g->ownPx, COVER};
  else if (SDL_AtomicGet((SDL_atomic_t *)&g->coverState) == CS_READY && spotCount < 64) {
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

// Removed at its maker's request (pd_blocked.h).
static bool blocked_game(const struct game *g) {
  return g->sha1Known && pd_blocked_sha1(g->sha1);
}

// Such a game's cover in the grid: BLOCKED along its bottom. The covers are drawn over this canvas, so this one stops above it.
static void blocked_well(struct pd_canvas *c, const struct game *g, int x, int y, int s, int clipY, int clipH) {
  const int strip = 15, top = y + s - 2 - strip, room = top - clipY;
  cover_well(c, g, x, y, s, clipY, room < 0 ? 0 : room < clipH ? room : clipH);
  pd_clip(c, contentX - 4, clipY, contentW + 8, clipH);
  pd_fill(c, x + 2, top, s - 4, strip, 0x202020);
  const char *label = pd_tr("BLOCKED");
  const int w = pd_text_width(label);
  pd_text_fit(c, w < s - 8 ? x + (s - w) / 2 : x + 4, pd_text_y(top, strip), s - 8, label, 0xFFFFFF, 0x000000);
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
    if (pd_modern)
      modern_icon(c, PD_GLYPH_STAR, ix, y + 2, 12, pd_cur->favorite);
    else
      mono(c, &PD_ICON_STAR, ix + 2, y + 4, 1, pd_cur->favorite);
    ix += 13;
  }
  if (g->hasSave && pd_modern)
    modern_icon(c, PD_GLYPH_SAVE, ix + 1, y + 2, 12, PD_LABEL);
  else if (g->hasSave)
    mono(c, &SAVE_ICON, ix + 2, y + 4, 1, PD_LABEL);
}

#define LEGEND_ROOM (M + 28) // the last games scroll clear of the floating legend
static int gamesTotal;         // the games' height as last drawn
static void draw_games(struct pd_canvas *c) {
  if (!shownCount) {
    int f = pd_list_box(c, contentX, contentY, contentW, 44);
    pd_text_fit(c, contentX + f + 8, contentY + 14, contentW - 2 * f - 16,
                pd_tr(*query ? "No games found." : gameCount ? "No games in this view yet." : "No Pokemon games found. Pick the + at the top to add the folder yours are in."),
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
    const int rowsN = (shownCount + columns - 1) / columns;
    if (followCursor) {
      if (row * rowH < scroll)
        scroll = row * rowH;
      if (row * rowH + rowH > scroll + contentH - LEGEND_ROOM)
        scroll = row * rowH + rowH - contentH + LEGEND_ROOM;
    }
    gamesTotal = rowsN * rowH + LEGEND_ROOM;
    scroll_by(&scroll, 0, gamesTotal, contentH);
    if (!followCursor) // scrolled by the wheel: the cursor comes along, to the nearest row showing whole
      while (row * rowH < scroll && selected + columns < shownCount)
        selected += columns, row++;
    if (!followCursor)
      while (row * rowH + th > scroll + contentH && row > 0 && (row - 1) * rowH >= scroll)
        selected -= columns, row--;
    for (int i = 0; i < shownCount; i++) {
      int x = contentX + (i % columns) * (tw + GAP), y = contentY + (i / columns) * rowH - scroll;
      if (y + th < contentY || y > contentY + contentH)
        continue;
      const struct game *g = &games[shown[i]];
      bool cur = i == selected && focus == F_GAMES;
      pd_layered_box(c, x, y, tw, th, 3, pd_cur->list, pd_cur->listCount, cur ? PD_ROW_SELECTED : PD_LIST_FILL);
      if (blocked_game(g))
        blocked_well(c, g, x + f + 3, y + f + 3, cs, contentY, contentH);
      else
        cover_well(c, g, x + f + 3, y + f + 3, cs, contentY, contentH);
      title_line(c, g, x + f + 3, y + f + 3 + cs + 2, cs);
      if (cur)
        ring(c, x, y, tw, th);
      hit_add_clipped(x, y, tw, th, contentX - 4, contentY, contentW + 8, contentH, LIB_HIT_GAME, i);
    }
  } else {
    columns = 1;
    int rh = 46, rowH = rh + 6;
    if (followCursor) {
      if (selected * rowH < scroll)
        scroll = selected * rowH;
      if ((selected + 1) * rowH > scroll + contentH - LEGEND_ROOM)
        scroll = (selected + 1) * rowH - contentH + LEGEND_ROOM;
    }
    gamesTotal = shownCount * rowH + LEGEND_ROOM;
    scroll_by(&scroll, 0, gamesTotal, contentH);
    if (!followCursor) {
      while (selected * rowH < scroll && selected + 1 < shownCount)
        selected++;
      while (selected * rowH + rh > scroll + contentH && selected > 0 && (selected - 1) * rowH >= scroll)
        selected--;
    }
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
              : g->console == C_3DS ? V_3DS
                                   : V_DS;
      const bool blocked = blocked_game(g);
      const char *tags[3] = {pd_tr(VIEW_NAMES[v]), g->hack ? pd_tr("HACK") : NULL, blocked ? pd_tr("BLOCKED") : NULL};
      int lv[3] = {v, V_HACKS, -1};
      for (int k = 0; k < 3; k++) {
        if (!tags[k])
          continue;
        int bw = pd_text_width(tags[k]) + 10;
        pd_soft_rect(c, tx, y + 25, bw, 14, 5, lv[k] < 0 ? 0x202020 : LOOKS[lv[k]].back);
        pd_text(c, tx + 5, pd_text_y(y + 25, 14), tags[k], 0xFFFFFF, lv[k] < 0 ? 0x000000 : LOOKS[lv[k]].shadow);
        tx += bw + 4;
      }
      if (cur)
        ring(c, contentX, y, contentW, rh);
      hit_add_clipped(contentX, y, contentW, rh, contentX - 4, contentY, contentW + 8, contentH, LIB_HIT_GAME, i);
    }
  }
  pd_unclip(c);
  scroll_thumb(c, contentX + contentW + 2, contentY + 2, contentH - LEGEND_ROOM - 2, gamesTotal, contentH, scroll);
}

static void draw_settings_list(struct pd_canvas *c);
static void draw_settings(struct pd_canvas *c) {
  // SETTINGS' search (the app's): a field over the list while it's open or holds something; SELECT, '/' or a tap opens it.
  const int saveY = contentY, saveH = contentH;
  {
    const int fh = 26, fy = contentY;
    int lf = pd_list_box(c, contentX, fy, contentW, fh);
    const int tx = contentX + lf + 6, ty = pd_text_y(fy, fh);
    int tw = contentW - 2 * lf - 12;
    hit_add(contentX, fy, contentW, fh, LIB_HIT_SET_SEARCH, 0);
    if (searchOpen)
      tw -= search_paste(c, tx + tw, fy, fh);
    if (*setQuery)
      pd_text_fit(c, tx, ty, tw - 6, setQuery, PD_LABEL, PD_LABEL_SHADOW);
    else
      pd_text_fit(c, tx, ty, tw - 6, pd_tr(searchOpen ? "SEARCH" : "SEARCH SETTINGS (e.g. KEY BINDINGS)"), PD_MUTED, PD_MUTED_SHADOW);
    if (searchOpen && (SDL_GetTicks() / 500) % 2 == 0)
      pd_fill(c, tx + (*setQuery ? pd_text_width(setQuery) + 1 : 0), ty - 1, 1, 14, PD_LABEL);
    contentY += fh + 6;
    contentH -= fh + 6;
  }
  if (settingsCursor >= settings_listed())
    settingsCursor = settings_listed() > 0 ? settings_listed() - 1 : 0;
  draw_settings_list(c);
  contentY = saveY;
  contentH = saveH;
}

static void draw_settings_list(struct pd_canvas *c) {
  const int n = settings_listed(), rowH = SET_ROW_H, groups = settings_groups();
  if (!n) {
    int f = pd_list_box(c, contentX, contentY, contentW, contentH);
    pd_text(c, contentX + f + 10, contentY + f + 8, pd_tr("No settings found."), PD_MUTED, PD_MUTED_SHADOW);
    return;
  }
  int listX = contentX, listW = contentW;
  // The groups' tabs beside the list where there's room for both, as in the app (TabRail): outside the list's window.
  int tabW = 0;
  for (int g = 0; g < groups; g++)
    if (pd_text_width(pd_tr(setGroups[g])) + 22 > tabW)
      tabW = pd_text_width(pd_tr(setGroups[g])) + 22;
  const bool tabs = contentW >= 400 + tabW && groups * 24 <= contentH;
  if (tabs)
    listX += tabW + 6, listW -= tabW + 6;
  const int f = pd_list_box(c, listX, contentY, listW, contentH);
  const int viewH = contentH - 2 * f, total = (n + groups) * rowH;
  int cursorGroup = 0;
  for (int g = 0; g < groups; g++)
    if (setGroupRow[g] <= settingsCursor)
      cursorGroup = g;
  const int cursorLine = settingsCursor + cursorGroup + 1;
  if (followCursor) {
    if (settingsCursor == setGroupRow[cursorGroup] && settings_group_top(cursorGroup) < settingsScroll)
      settingsScroll = settings_group_top(cursorGroup); // a group's first row brings its title
    if (cursorLine * rowH < settingsScroll)
      settingsScroll = cursorLine * rowH;
    if ((cursorLine + 1) * rowH > settingsScroll + viewH)
      settingsScroll = (cursorLine + 1) * rowH - viewH;
  }
  scroll_by(&settingsScroll, 0, total, viewH);
  settingsTotal = total, settingsView = viewH;
  static int tabScroll;
  if (settingsTab >= 0 && followCursor)
    settingsTab = -1;
  if (settingsTab >= 0 && settingsTabFresh)
    tabScroll = settingsScroll, settingsTabFresh = false;
  if (settingsTab >= 0 && settingsScroll != tabScroll)
    settingsTab = -1; // scrolled on from where the tab put it
  if (tabs) {
    int lit = settingsTab;
    if (lit < 0 && followCursor)
      lit = cursorGroup;
    if (lit < 0) {
      lit = 0;
      for (int g = 0; g < groups; g++)
        if (settings_group_top(g) <= settingsScroll + rowH / 2)
          lit = g;
      if (total > viewH && settingsScroll >= total - viewH)
        lit = groups - 1;
    }
    int th = (contentH - (groups - 1) * 4) / groups;
    if (th > 34)
      th = 34;
    for (int g = 0, ty = contentY; g < groups; g++, ty += th + 4) {
      const char *l = pd_tr(setGroups[g]);
      pd_chip_face(c, contentX, ty, tabW, th, g == lit);
      pd_text(c, contentX + (tabW - pd_text_width(l)) / 2, pd_text_y(ty, th), l, pd_chip_text(g == lit), pd_chip_shadow(g == lit));
      hit_add(contentX, ty, tabW, th, LIB_HIT_GROUP, g);
    }
  }
  if (!followCursor) { // the wheel's: the cursor on the nearest row that shows
    int line = cursorLine;
    while (line * rowH < settingsScroll && settingsCursor + 1 < n) {
      settingsCursor++;
      line = settingsCursor + 1;
      for (int g = 1; g < groups; g++)
        line += setGroupRow[g] <= settingsCursor;
    }
    while ((line + 1) * rowH > settingsScroll + viewH && settingsCursor > 0) {
      settingsCursor--;
      line = settingsCursor + 1;
      for (int g = 1; g < groups; g++)
        line += setGroupRow[g] <= settingsCursor;
    }
  }
  pd_clip(c, listX + f, contentY + f, listW - 2 * f, contentH - 2 * f);
  int y = contentY + f - settingsScroll, parity = 0;
  const char *last = NULL;
  for (int i = 0; i < n; i++) {
    if (!last || strcmp(last, setting_group(i))) {
      last = setting_group(i);
      if (pd_style) { // the style's section band, as the companion's SETTINGS
        pd_section_title(c, listX + f + 4, y, listW - 2 * f - 8, rowH, pd_tr(last));
      } else {
        pd_text(c, listX + f + 8, pd_text_y(y, rowH), pd_tr(last), PD_MUTED, PD_MUTED_SHADOW);
        pd_fill(c, listX + f + 8, y + rowH - 3, listW - 2 * f - 16, 1, PD_DIVIDER);
      }
      y += rowH;
      parity = 0;
    }
    char label[48], value[48];
    setting_label(i, label, sizeof label, value, sizeof value);
    bool cur = i == settingsCursor && focus == F_GAMES;
    if (cur)
      pd_fill(c, listX + f, y, listW - 2 * f, rowH, PD_ROW_SELECTED);
    else if (pd_style && (parity & 1)) // striped rows
      pd_fill(c, listX + f, y, listW - 2 * f, rowH, pd_style->stripe);
    parity++;
    if (cur)
      pd_cursor(c, listX + f + 6, y, rowH, PD_LABEL, PD_LABEL_SHADOW);
    pd_text(c, listX + f + 17, pd_text_y(y, rowH), pd_tr(label), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_right(c, listX + listW - f - 14, pd_text_y(y, rowH), pd_tr(value), PD_VALUE, PD_VALUE_SHADOW);
    hit_add_clipped(listX + f, y, listW - 2 * f, rowH, listX + f, contentY + f, listW - 2 * f, contentH - 2 * f,
                    LIB_HIT_SETTING, i);
    y += rowH;
  }
  pd_unclip(c);
  scroll_thumb(c, listX + listW - f - 6, contentY + f + 2, viewH - 4, total, viewH, settingsScroll);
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

static int toolsTotal;
static void draw_tools(struct pd_canvas *c) {
  static const char *const BLURBS[TOOL_COUNT] = {
      "Party, PC boxes, bag, money and the Pokédex.", "Trade Pokémon between two of your saves.",
      "Pick a .bps, then its ROM, then where the patched copy goes.",
#ifdef PD_N3DS_SAVES
      "Every Pokémon across your Game Boy, GBA, DS and 3DS saves.",
#else
      "Every Pokémon across your Game Boy, GBA and DS saves.",
#endif
      "Move GBA Pokémon into a Gen 4 save.", "Move Gen 4 Pokémon into a Gen 5 save.",
      "Play two to four GBA games linked by a cable.", "Brilliant Diamond or Shining Pearl, from a file", "Keep Pokémon outside your games"};
  const struct pd_art *art[TOOL_COUNT] = {&LIB_ICON_EDIT, &LIB_ICON_TRADE, &LIB_ICON_GAMES, &LIB_ICON_SETTINGS,
                                          &LIB_ICON_GAMES, &LIB_ICON_TRADE, &LIB_ICON_GAMES, &LIB_ICON_EDIT, &LIB_ICON_SETTINGS};
  const int n = tools_shown(), h = 56, gap = 8, total = n * (h + gap) - gap;
  if (toolCursor < 0)
    toolCursor = 0;
  if (toolCursor >= n)
    toolCursor = n - 1;
  const int viewH = contentH;
  list_settle(&toolCursor, &toolScroll, followCursor, n, h + gap, viewH + gap);
  toolsTotal = total;
  pd_clip(c, contentX, contentY, contentW, contentH);
  for (int i = 0; i < n; i++) {
    int y = contentY + i * (h + gap) - toolScroll;
    if (y + h <= contentY || y >= contentY + contentH)
      continue;
    bool cur = focus == F_GAMES && toolCursor == i;
    // A card (ToolsPage's): the list window's frame in the style, the title window's without.
    int f = pd_style ? pd_layered_box(c, contentX, y, contentW, h, 3, pd_cur->list, pd_cur->listCount, cur ? PD_ROW_SELECTED : PD_LIST_FILL)
                     : pd_layered_box(c, contentX, y, contentW, h, 3, pd_cur->title, pd_cur->titleCount, cur ? PD_ROW_SELECTED : PD_TITLE_FILL);
    static const int GLYPHS[TOOL_COUNT] = {PD_GLYPH_EDIT, PD_GLYPH_TRADE, PD_GLYPH_PATCH, PD_GLYPH_COLLECTION, PD_GLYPH_PALPARK, PD_GLYPH_TRANSFER, PD_GLYPH_LINK, PD_GLYPH_VIEW, PD_GLYPH_VAULT};
    if (pd_modern)
      modern_tile(c, GLYPHS[i], contentX + f + 6, y + (h - 34) / 2, 34);
    else
      ui_art_at(c, art[i], contentX + f + 6, y + (h - 32) / 2, 2);
    pd_text(c, contentX + f + 48, y + f + 6, pd_tr(TOOL_NAMES[i]), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, contentX + f + 48, y + f + 24, contentW - f * 2 - 56, pd_tr(BLURBS[i]), PD_MUTED, PD_MUTED_SHADOW);
    if (cur)
      ring(c, contentX, y, contentW, h);
    hit_add_clipped(contentX, y, contentW, h, contentX, contentY, contentW, contentH, LIB_HIT_TOOL, i);
  }
  pd_unclip(c);
  scroll_thumb(c, contentX + contentW + 2, contentY + 2, viewH - 4, total, viewH, toolScroll);
}

void library_look(void) {
  const int dark = SDL_AtomicSet(&darkAnswer, 0);
  if (dark)
    dark_follow(dark - 2);
  pd_look_apply(NULL, &settings);
}

void library_draw(struct pd_canvas *c) {
  pd_look_apply(NULL, &settings);
  { // SEARCH belongs to its page: leaving SETTINGS closes its field and forgets what it found
    static int lastPage = -1;
    if (page != lastPage) {
      if (lastPage == P_SETTINGS || page == P_SETTINGS)
        searchOpen = false;
      if (lastPage == P_SETTINGS)
        setQuery[0] = 0;
      lastPage = page;
    }
  }
  backdrop(c);
  spotCount = 0;
  libHitCount = 0;
  if (setupOpen) { // its own pages, the list not behind them
    setup_draw(c);
    return;
  }
  if (tool_paged() && c->h < 300) { // a 320x240 screen: the PC's boxes need all of it
    contentX = contentY = M;
    contentW = c->w - 2 * M;
    contentH = c->h - 3 * M - 28;
    tool_draw(c);
    return;
  }
  int rw = rail_w(), x = rw + M, w = c->w - x - M;
  draw_rail(c);
  contentX = x;
  contentW = w;
  if (page == P_GAMES) {
    draw_header(c, x, w, "POKEDAISY", true, false);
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
    if (toolNow != TOOL_NONE)
      title = TOOL_NAMES[toolNow];
    draw_header(c, x, w, title, false, toolNow != TOOL_NONE);
    contentY = M + HEADER_H + GAP;
    // The list ends above the floating button legend (28 tall, M from the bottom): its rows' values sit at the right
    // edge, where the legend covered the last ones.
    contentH = c->h - contentY - M - 28 - GAP;
    if (toolNow != TOOL_NONE)
      tool_draw(c);
    else if (page == P_TOOLS)
      draw_tools(c);
#ifdef PD_RETROACHIEVEMENTS
    else if (page == P_RETRO)
      draw_retro(c);
#endif
    else
      draw_settings(c);
  }
}

int library_covers(struct lib_cover *out, int max) {
  int n = spotCount < max ? spotCount : max;
  memcpy(out, spots, (size_t)n * sizeof *out);
  return n;
}

static void backdrop_second(struct pd_canvas *c) { page_draw(c, &secondPicture); }

void library_draw_second(struct pd_canvas *c, struct lib_cover *coverOut, bool *hasCover) {
  if (hasCover)
    *hasCover = false;
  pd_look_apply(NULL, &settings);
  pd_unclip(c);
  backdrop_second(c);
  const int cardM = 14;
  const int cw = c->w - 2 * cardM, ch = c->h - 2 * cardM;
  if (cw < 160 || ch < 120)
    return;
  pd_layered_box(c, cardM, cardM, cw, ch, 4, pd_cur->list, pd_cur->listCount, PD_LIST_FILL);
  if (page == P_GAMES && shownCount > 0 && selected >= 0 && selected < shownCount) {
    const struct game *g = &games[shown[selected]];
    int box = ch - 76;
    if (box > cw - 36)
      box = cw - 36;
    if (box < 64)
      box = 64;
    if (box > 220)
      box = 220;
    int bx = (c->w - box) / 2, by = cardM + 14;
    struct pd_layer frame[2] = {{pd_cur->frameDark, 1}, {pd_cur->frameLight, 1}};
    if (!pd_modern)
      pd_layered_box(c, bx, by, box, box, 3, frame, 2, pd_cur->imageWell);
    if (SDL_AtomicGet((SDL_atomic_t *)&g->coverState) == CS_READY && coverOut && hasCover) {
      SDL_MemoryBarrierAcquire();
      *coverOut = (struct lib_cover){bx + 2, by + 2, box - 4, box - 4, bx + 2, by + 2, box - 4, box - 4,
                                     (int)(g - games), g->serial, g->coverPx, COVER};
      *hasCover = true;
    } else {
      pd_clip(c, bx + 2, by + 2, box - 4, box - 4);
      category_art(c, g, bx + 2, by + 2, box - 4);
      pd_unclip(c);
    }
    int ty = by + box + 10;
    int tw = pd_text_width(g->title);
    int maxTw = cw - 24;
    int tx = tw < maxTw ? (c->w - tw) / 2 : cardM + 12;
    pd_text_fit(c, tx, ty, maxTw, g->title, PD_VALUE, PD_VALUE_SHADOW);
    static const char *const CON_NAMES[] = {"GB", "GBC", "GBA", "DS", "GC", "3DS"}; // by enum console
    static const uint32_t CON_COLORS[] = {0x607850, 0x7A4EC0, 0x3D62B8, 0x2E8A98, 0x5E4EA8, 0xB03848};
    const char *con = g->console >= 0 && g->console <= C_3DS ? CON_NAMES[g->console] : "ROM";
    uint32_t conCol = g->console >= 0 && g->console <= C_3DS ? CON_COLORS[g->console] : 0x506070;
    int badgeY = ty + 20;
    int conW = ui_game_tag(NULL, 0, 0, con, 0, 0, 0);
    int hackW = g->hack ? ui_game_tag(NULL, 0, 0, "HACK", 0, 0, 0) + 6 : 0;
    int saveW = g->hasSave ? ui_game_tag(NULL, 0, 0, "SAVE", 0, 0, 0) + 6 : 0;
    int favW = g->fav ? 15 : 0;
    int totalW = conW + hackW + saveW + favW;
    int px = (c->w - totalW) / 2;
    ui_game_tag(c, px, badgeY, con, conCol, 0xFFFFFF, 0);
    px += conW;
    if (g->hack) {
      ui_game_tag(c, px + 6, badgeY, "HACK", 0xB85838, 0xFFFFFF, 0);
      px += hackW;
    }
    if (g->hasSave) {
      ui_game_tag(c, px + 6, badgeY, "SAVE", 0x389050, 0xFFFFFF, 0);
      px += saveW;
    }
    if (g->fav)
      mono(c, &PD_ICON_STAR, px + 4, badgeY + 1, 1, pd_cur->favorite);
    return;
  }
  int cy = c->h / 2 - 22;
  if (pd_modern)
    modern_logo(c, c->w / 2.f - 18, cy - 20, 36);
  else
    lib_draw_logo_24(c, (c->w - 24) / 2, cy - 10);
  const char *brand = "POKEDAISY";
  pd_text(c, (c->w - pd_text_width(brand)) / 2, cy + 20, brand, PD_VALUE, PD_VALUE_SHADOW);
  if (host && host->version && host->version[0]) {
    char ver[48];
    snprintf(ver, sizeof ver, "v%s", host->version);
    pd_text(c, (c->w - pd_text_width(ver)) / 2, cy + 38, ver, PD_MUTED, PD_MUTED_SHADOW);
  }
}

static void face(struct pd_canvas *c, int x, int y, char letter) {
  // The legend's buttons in your device's colours (BUTTON COLORS): the app's, or green A, red B, blue X, yellow Y.
  static const uint32_t COLORS[2][4] = {{0xD83A3A, 0xE8B020, 0x3A6AD8, 0x30A050}, {0x30A050, 0xD83A3A, 0x3A6AD8, 0xE8B020}};
  int k = letter == 'A' ? 0 : letter == 'B' ? 1 : letter == 'X' ? 2 : 3;
  uint32_t col = COLORS[faceColors][k];
  pd_soft_rect(c, x, y, 18, 18, 9, pd_mix(col, 0x000000, 80));
  pd_soft_rect(c, x + 1, y + 1, 16, 16, 8, col);
  char s[2] = {letter, 0};
  if (pd_smooth) { // the letter's own middle on the button's, to a fraction of a pixel, whatever FONT SIZE is
    const float cap = 8.6f;
    modern_text(c, x + 9 - modern_text(NULL, 0, 0, s, cap, 2, 0) / 2, y + 9 + cap / 2, s, cap, 2, 0xFFFFFF);
    return;
  }
  // The pixels the letter really has: a font's line has room above and beside it.
  const struct pd_glyph *g = pd_font_glyph((uint32_t)(unsigned char)letter);
  int x0 = 16, x1 = 0, y0 = PD_FONT_HEIGHT, y1 = 0;
  for (int r = 0; r < PD_FONT_HEIGHT; r++)
    for (int k = 0; k < 16; k++)
      if (g->rows[r] >> k & 1)
        x0 = k < x0 ? k : x0, x1 = k + 1 > x1 ? k + 1 : x1, y0 = r < y0 ? r : y0, y1 = r + 1;
  if (x1 > x0)
    pd_text(c, x + (18 - (x1 - x0)) / 2 - x0, y + (18 - (y1 - y0)) / 2 - y0, s, 0xFFFFFF, pd_mix(col, 0x000000, 128));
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
      pd_cursor(c, x + f + 7, ry, 22, PD_LABEL, PD_LABEL_SHADOW);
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
  static const char *const CONSOLES[] = {"GB", "GBC", "GBA", "DS", "GC", "3DS"}; // by enum console
  const struct ss_info *m = &infoMedia;
  const bool hashed = g->console != C_DS && g->console != C_3DS; // work_pass never reads those: no row, not "..." for good
  const char *const all[][2] = {{"FILE", g->file}, {"FOLDER", folder}, {"SIZE", size}, {"CONSOLE", CONSOLES[g->console]},
                                {"SHA-1", g->sha1Known ? g->sha1 : hashed ? "..." : ""}, {"SAVE", infoSave[0] ? infoSave : pd_tr("none yet")},
                                {"RELEASED", m->released}, {"DEVELOPER", m->developer}, {"PUBLISHER", m->publisher},
                                {"GENRE", m->genre}, {"PLAYERS", m->players}};
  const char *labels[11], *values[11];
  int n = 0, lw = 0;
  for (size_t i = 0; i < sizeof all / sizeof *all; i++)
    if (all[i][1][0]) {
      labels[n] = all[i][0], values[n++] = all[i][1];
      if (pd_text_width(pd_tr(all[i][0])) > lw)
        lw = pd_text_width(pd_tr(all[i][0]));
    }
  const int rowH = 22, lineH = 18, w = c->w - 80 > 520 ? 520 : c->w < 480 ? c->w - 16 : c->w - 80;
  while (n > 6 && 27 + 16 + n * rowH > c->h - 2 * M) // a short screen: the file's own rows first
    n--;
  // Then what the game is about, as many lines as there's room for.
  int lines = (c->h - 2 * M - (27 + 16 + n * rowH + 10)) / lineH;
  if (!m->synopsis[0] || lines < 2)
    lines = 0;
  else {
    const int need = pd_text_wrap(NULL, 0, 0, w - 40, lineH, 99, m->synopsis, 0, 0);
    if (lines > need)
      lines = need;
  }
  const int h = 27 + 16 + n * rowH + (lines ? 10 + lines * lineH : 0);
  const int x = (c->w - w) / 2, y = (c->h - h) / 2;
  int hf = pd_header_box(c, x, y, w, 26);
  pd_text_fit(c, x + hf + 6, pd_text_y(y, 26), w - 2 * hf - 12, g->title, PD_HEADER_TEXT, PD_HEADER_SHADOW);
  int lf = pd_list_box(c, x, y + 27, w, h - 27);
  for (int i = 0; i < n; i++) {
    int ry = y + 27 + lf + 4 + i * rowH, vx = x + lf + 10 + lw + 12;
    if (i & 1)
      pd_fill(c, x + lf, ry, w - 2 * lf, rowH, pd_style ? pd_style->stripe : pd_mix(PD_LIST_FILL, PD_LABEL, 20));
    pd_text(c, x + lf + 10, pd_text_y(ry, rowH), pd_tr(labels[i]), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, vx, pd_text_y(ry, rowH), x + w - lf - 10 - vx, values[i], PD_VALUE, PD_VALUE_SHADOW);
  }
  if (lines)
    pd_text_wrap(c, x + 20, y + 27 + lf + 4 + n * rowH + 6, w - 40, lineH, lines, m->synopsis, PD_LABEL, PD_LABEL_SHADOW);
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

void library_draw_busy(struct pd_canvas *c, uint32_t clear, const char *text, int done, int total) {
  pd_fill(c, 0, 0, c->w, c->h, clear);
  const char *line = pd_tr(text);
  char side[24] = "";
  if (total > 0)
    snprintf(side, sizeof side, "%d%%", (int)((long long)(done < total ? done : total) * 100 / total));
  else if (done > 0)
    snprintf(side, sizeof side, "%d", done);
  const int need = pd_text_width(line) + 90;
  const int w = need < 300 ? 300 : need > c->w - 16 ? c->w - 16 : need, h = 62, x = (c->w - w) / 2, y = (c->h - h) / 2;
  const int f = pd_style ? pd_list_box(c, x, y, w, h) : pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
  const int sw = side[0] ? pd_text_width(side) : 0;
  pd_text_fit(c, x + f + 10, pd_text_y(y + f + 4, 22), w - 2 * f - 28 - sw, line, PD_LABEL, PD_LABEL_SHADOW);
  pd_text(c, x + w - f - 10 - sw, pd_text_y(y + f + 4, 22), side, PD_VALUE, PD_VALUE_SHADOW);
  const int bx = x + f + 10, bw = w - 2 * f - 20, by = y + h - f - 20, bh = 8;
  int from = 0, to = bw;
  if (total > 0)
    to = (int)((long long)(done < total ? done : total) * bw / total);
  else { // no telling how long: a piece goes to and fro
    const int piece = bw / 4, way = bw - piece, at = (int)(SDL_GetTicks() / 6 % (unsigned)(2 * way));
    from = at < way ? at : 2 * way - at;
    to = from + piece;
  }
  if (pd_modern) {
    modern_box(c, bx, by, bw, bh, bh / 2.f, PD_ROW_SELECTED, PD_ROW_SELECTED);
    if (to - from >= 2)
      modern_box(c, bx + from, by, to - from < bh ? bh : to - from, bh, bh / 2.f, PD_VALUE, PD_VALUE);
  } else {
    pd_fill(c, bx, by, bw, bh, PD_LABEL_SHADOW);
    pd_fill(c, bx + 1, by + 1, bw - 2, bh - 2, PD_ROW_SELECTED);
    if (to - from > 2)
      pd_fill(c, bx + from + 1, by + 1, to - from - 2, bh - 2, PD_VALUE);
  }
}
bool library_dimmed(void) { return licensesOpen || pickOpen || menuOpen || closeAsk || bugAsk || sfStage || (setupOpen && suLanguages) || sortOpen || infoOpen || importAsk || seasonalAsk || cheatsOpen || cheatFormOpen || renameOpen || restoreOpen || packOpen || ra_typing() || choiceKind || supportWin.open || updateWin.open; }

/* The shared editor says its keys as one line ("A: PICK   L R: BOXES"): the same line as the list's round buttons and
 * key caps. What doesn't fit is left out, the last one (the way back) never. */
static void hint_legend(struct pd_canvas *c, const char *hint) {
  struct { char key[24], label[64]; bool face; int w; } part[8];
  int n = 0, total = 10;
  const int most = c->w - (c->h < 300 ? 0 : rail_w()) - 2 * M;
  for (const char *p = hint; *p && n < 8;) {
    const char *end = strstr(p, "   "), *stop = end ? end : p + strlen(p), *colon = memchr(p, ':', (size_t)(stop - p));
    const char *label = colon ? colon + 1 : p;
    int keyLen = colon ? (int)(colon - p) : 0;
    while (keyLen && p[keyLen - 1] == ' ') // French writes "A : ..."
      keyLen--;
    while (label < stop && *label == ' ')
      label++;
    snprintf(part[n].key, sizeof part[n].key, "%.*s", keyLen, p);
    snprintf(part[n].label, sizeof part[n].label, "%.*s", (int)(stop - label), label);
    part[n].face = keyLen == 1 && strchr("ABXY", p[0]);
    part[n].w = (part[n].face ? 22 : keyLen ? pd_text_width(part[n].key) + 12 : 0) + pd_text_width(part[n].label) + 10;
    total += part[n++].w;
    for (p = stop; *p == ' '; p++)
      ;
  }
  while (n > 1 && total > most) {
    const int drop = n - 2;
    total -= part[drop].w;
    part[drop] = part[n - 1];
    n--;
  }
  if (!n)
    return;
  const int w = total < most ? total : most, h = 28, x = c->w - M - w, y = c->h - M - h;
  const int f = pd_style ? pd_list_box(c, x, y, w, h) : pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
  int lx = x + f + 5;
  hit_add(x, y, w, h, LIB_HIT_LEGEND, 0);
  for (int i = 0; i < n; i++) {
    const int from = lx;
    if (part[i].face) {
      face(c, lx, y + (h - 18) / 2, part[i].key[0]);
      lx += 22;
    } else if (part[i].key[0]) {
      const int kw = pd_text_width(part[i].key) + 8;
      pd_soft_rect(c, lx, y + (h - 16) / 2, kw, 16, 4, PD_ROW_SELECTED);
      pd_text(c, lx + 4, pd_text_y(y, h), part[i].key, PD_LABEL, PD_LABEL_SHADOW);
      lx += kw + 4;
    }
    pd_text_fit(c, lx, pd_text_y(y, h), x + w - f - 5 - lx, part[i].label, PD_LABEL, PD_LABEL_SHADOW);
    const char k = part[i].key[0];
    const unsigned act = part[i].face ? (k == 'A' ? LIB_A : k == 'B' ? LIB_B : k == 'X' ? LIB_X : LIB_Y) : !strcmp(part[i].key, "SELECT") ? LIB_SELECT : 0;
    lx = from + part[i].w;
    if (act)
      hit_add(from - 3, y, part[i].w - 2, h, LIB_HIT_LEGEND, (int)act);
  }
}

/* ---- a text box's own controls: PASTE, the on-screen keyboard (osk.h), CANCEL and its button ---- */
enum { FIELD_PASTE, FIELD_KEYBOARD, FIELD_CANCEL, FIELD_OK, FIELD_BOX }; // LIB_HIT_FIELD's arg; FIELD_BOX.. = the cheat form's two boxes
static int inputKind; // LIB_INPUT_*: what the player last used
static bool steamKeyboard; // Steam brings its own keyboard up (Game Mode)

/* What's typed, its end in sight when it's too long, and the caret; [empty] in its place while there's nothing. */
static void field_line(struct pd_canvas *c, int x, int y, int w, int h, const char *typed, const char *empty, bool caret) {
  const int ty = pd_text_y(y, h);
  const char *from = typed;
  while (*from && pd_text_width(from) > w - 4)
    do
      from++;
    while (((unsigned char)*from & 0xC0) == 0x80);
  if (*typed)
    pd_text(c, x, ty, from, PD_VALUE, PD_VALUE_SHADOW);
  else
    pd_text_fit(c, x + (caret ? 4 : 0), ty, w - 4, pd_tr(empty), PD_MUTED, PD_MUTED_SHADOW);
  if (caret && (SDL_GetTicks() / 500) % 2 == 0)
    pd_fill(c, x + (*typed ? pd_text_width(from) + 1 : 0), y + (h - 14) / 2, 2, 14, PD_VALUE);
}
static int field_chip(struct pd_canvas *c, int x, int y, const char *label, int arg, bool primary) {
  const int w = pd_text_width(label) + 20;
  if (c) {
    pd_chip_face(c, x, y, w, 24, primary);
    pd_text(c, x + 10, pd_text_y(y, 24), label, pd_chip_text(primary), pd_chip_shadow(primary));
    hit_add(x, y, w, 24, LIB_HIT_FIELD, arg);
  }
  return w;
}
static void field_buttons(struct pd_canvas *c, int x, int y, int w, const char *ok) {
  int right = x + w - field_chip(NULL, 0, 0, ok, 0, true);
  field_chip(c, right, y, ok, FIELD_OK, true);
  right -= field_chip(NULL, 0, 0, pd_tr("CANCEL"), 0, false) + 6;
  field_chip(c, right, y, pd_tr("CANCEL"), FIELD_CANCEL, false);
  int left = x + field_chip(c, x, y, pd_tr("PASTE"), FIELD_PASTE, false) + 6;
  if (!osk_up() && left + field_chip(NULL, 0, 0, pd_tr("KEYBOARD"), 0, false) + 6 <= right)
    field_chip(c, left, y, pd_tr("KEYBOARD"), FIELD_KEYBOARD, false);
}
/* A window with one box, over the on-screen keyboard while that's up. */
static void text_window(struct pd_canvas *c, const char *title, const char *typed, const char *empty, const char *note, const char *ok) {
  const int area = c->h - osk_height(c->w, c->h), w = c->w - 16 < 400 ? c->w - 16 : 400;
  int h = 36 + 24 + (note ? 24 : 8) + 24 + 14;
  if (h > area - 4 && note)
    note = NULL, h -= 16;
  const int x = (c->w - w) / 2, y = area - h > 4 ? (area - h) / 2 : 2, f = window(c, x, y, w, h, title, NULL, 0, -1);
  const int fx = x + f + 8, fw = w - 2 * f - 16, fy = y + f + 30;
  pd_round_rect(c, fx, fy, fw, 22, 3, PD_ROW_SELECTED);
  field_line(c, fx + 6, fy, fw - 12, 22, typed, empty, true);
  if (note)
    pd_text_fit(c, fx, pd_text_y(fy + 24, 20), fw, pd_tr(note), PD_LABEL, PD_LABEL_SHADOW);
  field_buttons(c, fx, y + h - f - 28, fw, pd_tr(ok));
}
/* SEARCH's PASTE, at the end of its open field. How wide it is. */
static int search_paste(struct pd_canvas *c, int right, int y, int h) {
  const char *l = pd_tr("PASTE");
  const int w = pd_text_width(l) + 12;
  pd_round_rect(c, right - w, y + 3, w, h - 6, 3, PD_ROW_SELECTED);
  pd_text(c, right - w + 6, pd_text_y(y, h), l, PD_LABEL, PD_LABEL_SHADOW);
  hit_add(right - w, y, w, h, LIB_HIT_FIELD, FIELD_PASTE);
  return w + 4;
}
static void osk_raise(void) {
#ifndef PD_SWITCH // the console's own keyboard types there
  osk_open(cheatFormOpen ? OSK_LINES | OSK_FIELDS : 0);
#endif
}
void library_input(int kind) {
  inputKind = kind;
  if (kind == LIB_INPUT_KEYS)
    osk_close(); // a real keyboard: it isn't in the way
}
void library_steam_keyboard(bool on) { steamKeyboard = on; }
/* Once a frame: a box that just opened from a controller or a finger has the keyboard up, one that closed takes it along. */
static void field_tick(void) {
  static bool was;
  const bool now = library_searching();
  if (now && !was && (inputKind == LIB_INPUT_PAD || inputKind == LIB_INPUT_TOUCH) && !steamKeyboard)
    osk_raise();
  if (!now)
    osk_close();
  was = now;
}
void library_paste_text(const char *utf8) {
  if (!utf8 || !library_searching())
    return;
  char line[4096];
  snprintf(line, sizeof line, "%s", utf8);
  if (!cheatFormOpen || cheatFormField == 0) { // a cheat's code whole, a name or a key one line of it
    char *from = line + strspn(line, " \t\r\n");
    from[strcspn(from, "\r\n")] = 0;
    for (size_t n = strlen(from); n && (from[n - 1] == ' ' || from[n - 1] == '\t'); n--)
      from[n - 1] = 0;
    if (*from)
      library_text(from);
  } else
    library_text(line);
}
void library_paste(void) {
#ifdef PD_UWP
  pd_uwp_clipboard_request(); // it answers later (library_paste_text)
#elif !defined(PD_SWITCH)
  char *text = SDL_GetClipboardText();
  library_paste_text(text);
  SDL_free(text);
#endif
}
static void osk_did(enum osk_out out, const char *text) {
  switch (out) {
  case OSK_TEXT:
    library_text(text);
    break;
  case OSK_PASTE:
    library_paste();
    break;
  case OSK_NONE:
    break;
  default:
    library_search_key(out == OSK_BACKSPACE ? LIB_SEARCH_BACKSPACE : out == OSK_NEWLINE ? LIB_SEARCH_NEWLINE : out == OSK_FIELD ? LIB_SEARCH_FIELD
                       : out == OSK_DONE ? LIB_SEARCH_DONE : LIB_SEARCH_CANCEL);
  }
}
/* The controller while a box is open: the on-screen keyboard's, brought up by the first button. True = taken. */
static bool field_keys(unsigned down) {
#ifdef PD_SWITCH
  (void)down;
  return false;
#else
  if (!library_searching())
    return false;
  if (!osk_up()) {
    if (searchOpen && (steamKeyboard || search_buf()[0]))
      return false; // the D-pad walks what a real keyboard's search found
    osk_raise();
    return true;
  }
  char text[8];
  const enum osk_out out = osk_keys(down, text);
  osk_did(out, text);
  return true;
#endif
}
/* A press while a box is open. True = it was on the keyboard, or a window of its own has the screen. */
static bool field_pointer(int x, int y, bool click) {
  if (!library_searching())
    return false;
  bool on = false;
  char text[8];
  if (click) {
    const enum osk_out out = osk_tap(x, y, &on, text);
    osk_did(out, text);
    if (on)
      return true;
    const int at = hit_under(x, y);
    if (at >= 0 && libHits[at].action == LIB_HIT_FIELD) {
      const int what = libHits[at].arg;
      if (what == FIELD_PASTE)
        library_paste();
      else if (what == FIELD_KEYBOARD)
        osk_raise();
      else if (what == FIELD_CANCEL)
        library_search_key(LIB_SEARCH_CANCEL);
      else if (what == FIELD_OK) {
        if (cheatFormOpen)
          cheats_form_done(); // SAVE, whichever box is open
        else
          library_search_key(LIB_SEARCH_DONE);
      } else
        cheatFormField = what - FIELD_BOX;
      return true;
    }
  }
  return !searchOpen; // SEARCH isn't a window: a press elsewhere is the page's
}

void library_draw_top(struct pd_canvas *c, uint32_t clear) {
  pd_fill(c, 0, 0, c->w, c->h, clear);
  // The button legend, floating bottom right (the launcher's ButtonLegend).
  if (!library_dimmed() && !setupOpen && !osk_up()) {
    static const struct legend { char key; const char *label; unsigned act; } GAMES_LEGEND[] = {{'A', "OPEN", LIB_A}, {'B', "OPTIONS", LIB_B}, {'Y', "SETTINGS", LIB_Y}},
      PAGE_LEGEND[] = {{'A', "CHOOSE", LIB_A}, {'B', "BACK", LIB_B}};
    if (tool_saves() || toolNow == TOOL_VIEW) { // the editor's keys change with what's open: its line, drawn as the legend
      if (toolNow == TOOL_VIEW || !lib_saves_dialog(&toolLib))
        hint_legend(c, pd_tr(lib_hint));
    } else {
      const bool gamesPage = page == P_GAMES && toolNow == TOOL_NONE;
      const struct legend *keys = gamesPage ? GAMES_LEGEND : PAGE_LEGEND;
      int n = gamesPage ? 3 : 2, w = 10;
      for (int i = 0; i < n; i++)
        w += 22 + pd_text_width(pd_tr(keys[i].label)) + 10;
      int h = 28, x = c->w - M - w, y = c->h - M - h;
      int f = pd_style ? pd_list_box(c, x, y, w, h) : pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
      int lx = x + f + 5;
      hit_add(x, y, w, h, LIB_HIT_LEGEND, 0); // nothing under it is clicked through
      for (int i = 0; i < n; i++) {
        const int from = lx;
        face(c, lx, y + (h - 18) / 2, keys[i].key);
        lx += 22;
        lx += pd_text(c, lx, pd_text_y(y, h), pd_tr(keys[i].label), PD_LABEL, PD_LABEL_SHADOW) + 10;
        hit_add(from - 3, y, lx - from - 2, h, LIB_HIT_LEGEND, (int)keys[i].act);
      }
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
    if (cheatCursor >= cheats_rows()) cheatCursor = cheats_rows() - 1;
    int line = cheatCursor + 1; // the master switch is line 0
    if (line * rowH < cheatScroll) cheatScroll = line * rowH;
    if (line * rowH + rowH > cheatScroll + visible * rowH) cheatScroll = line * rowH + rowH - visible * rowH;
    if (cheatScroll < 0) cheatScroll = 0;
    for (int i = 0; i < visible; i++) {
      int n = i + cheatScroll / rowH;
      if (n > cheats_rows()) break;
      int ry = top + i * rowH;
      bool cur = n - 1 == cheatCursor;
      if (cur) pd_fill(c, x + f + 2, ry, w - 2 * f - 4, rowH - 2, PD_ROW_SELECTED);
      if (n - 1 == cheatCount) { // IMPORT FILE
        pd_text_fit(c, x + f + 10, pd_text_y(ry, rowH - 2), w - 2 * f - 80, pd_tr("IMPORT FILE"), PD_VALUE, PD_VALUE_SHADOW);
        hit_add(x + f + 2, ry, w - 2 * f - 4, rowH - 2, LIB_HIT_CHEAT, n - 1);
        continue;
      }
      const char *label = n == 0 ? "ALL CHEATS" : (cheats[n - 1].name[0] ? cheats[n - 1].name : "CHEAT");
      bool on = n == 0 ? settings.cheats : cheats[n - 1].on;
      pd_text_fit(c, x + f + 10, pd_text_y(ry, rowH - 2), w - 2 * f - 80, label, PD_LABEL, PD_LABEL_SHADOW);
      pd_text(c, x + w - f - 46, pd_text_y(ry, rowH - 2), on ? "ON" : "OFF", on ? PD_VALUE : PD_LABEL, PD_LABEL_SHADOW);
      hit_add(x + f + 2, ry, w - 2 * f - 4, rowH - 2, LIB_HIT_CHEAT, n - 1);
    }
    if (!cheatCount)
      pd_text_fit(c, x + f + 10, top + (cheatImport ? 2 : 1) * rowH + 12, w - 2 * f - 20, "No cheats yet. Y adds a code.", PD_LABEL, PD_LABEL_SHADOW);
    pd_text(c, x + f + 10, y + h - f - 38, "A ON/OFF   X EDIT   Y ADD", PD_LABEL, PD_LABEL_SHADOW);
    pd_text(c, x + f + 10, y + h - f - 20, "SELECT REMOVE   B DONE", PD_LABEL, PD_LABEL_SHADOW);
  }
  if (cheatFormOpen) {
    const int area = c->h - osk_height(c->w, c->h);
    int w = c->w - 2 * M, h = area - 2 * M < 200 ? area - 2 * M : 200, x = M, y = (area - h) / 2;
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    pd_text_fit(c, x + f + 8, y + f + 4, w - 2 * f - 16, pd_tr(cheatFormEdit ? "EDIT CODE" : "ADD CODE"), PD_VALUE, PD_VALUE_SHADOW);
    const int fw = w - 2 * f - 16, fx = x + f + 8, by = y + h - f - 32;
    int gap = (by - (y + f + 28)) / 2; // each box: its name, then the field
    gap = gap > 48 ? 48 : gap;
    for (int i = 0; i < 2; i++) {
      const int fy = y + f + 28 + i * gap, bh = 20, top = fy + gap - bh - (gap > 40 ? 10 : 2);
      const char *typed = i ? cheatFormCode : cheatFormName;
      if (gap > 34)
        pd_text(c, fx, fy, pd_tr(i ? "CODE" : "NAME"), PD_LABEL, PD_LABEL_SHADOW);
      pd_round_rect(c, fx, top, fw, bh, 3, cheatFormField == i ? PD_ROW_SELECTED : PD_LIST_FILL);
      field_line(c, fx + 5, top, fw - 10, bh, typed, i ? "82025840 0044" : "CHEAT", cheatFormField == i);
      hit_add(fx, fy, fw, top + bh - fy, LIB_HIT_FIELD, FIELD_BOX + i);
    }
    field_buttons(c, fx, by, fw, pd_tr("SAVE"));
  }
  if (menuOpen && selected < shownCount) {
    const struct game *g = &games[shown[selected]];
    const int rowsN = menu_rows();
    const char *const names[M_COUNT] = {"PLAY",   g->fav ? "UNFAVORITE" : "FAVORITE", "CHEATS", "IMPORT SAVE", "RESTORE BACKUP",
                                        "SAVE FOLDER", "GBA SLOT", "TEXTURE PACK", "RENAME", "REPLACE COVER", "INFO", "HIDE", "ADD TO DESKTOP", "ADD TO STEAM", "CANCEL"};
    const char *rows[M_COUNT];
    for (int i = 0; i < rowsN; i++)
      rows[i] = names[menuRows[i]];
    int w = 240, h = 2 * 6 + 24 + rowsN * 24 + 4;
    menuHalf = 0;
    if (h > c->h - 8 && c->w >= 2 * 150 + 8) { // too tall for the screen: two columns, down the first then the second
      menuHalf = (rowsN + 1) / 2;
      w = c->w - 8 < 2 * 200 ? c->w - 8 : 2 * 200;
      h = 2 * 6 + 24 + menuHalf * 24 + 4;
    }
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    if (!menuHalf) {
      int f = window(c, x, y, w, h, g->title, rows, rowsN, menuCursor);
      for (int i = 0; i < rowsN; i++)
        hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_MENU, i);
    } else {
      int f = window(c, x, y, w, h, g->title, NULL, 0, -1), colW = (w - 2 * f) / 2;
      for (int i = 0; i < rowsN; i++) {
        int cx = x + f + (i < menuHalf ? 0 : colW), ry = y + f + 4 + 24 + (i % menuHalf) * 24;
        if (i == menuCursor) {
          pd_fill(c, cx + 2, ry, colW - 4, 22, PD_ROW_SELECTED);
          pd_cursor(c, cx + 7, ry, 22, PD_LABEL, PD_LABEL_SHADOW);
        }
        pd_text_fit(c, cx + 18, pd_text_y(ry, 22), colW - 26, pd_tr(rows[i]), PD_LABEL, PD_LABEL_SHADOW);
        hit_add(cx + 2, ry, colW - 4, 22, LIB_HIT_MENU, i);
      }
    }
  }
  if (infoOpen && selected < shownCount)
    draw_info(c, &games[shown[selected]]);
  if (restoreOpen) {
    static char labels[RESTORE_MAX + 1][32];
    const char *rows[RESTORE_MAX + 1];
    for (int i = 0; i < restoreCount; i++) {
      restore_label(i, labels[i], sizeof labels[i]);
      rows[i] = labels[i];
    }
    rows[restoreCount] = "CANCEL";
    const int n = restoreCount + 1;
    int w = 260, h = 2 * 6 + 24 + n * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, pd_tr("RESTORE BACKUP"), rows, n, menuCursor);
    for (int i = 0; i < n; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_RESTORE, i);
  }
  if (packOpen) {
    const char *rows[3];
    const int n = pack_rows(rows);
    const char *text = pd_tr(packError      ? packError
                             : packTextures ? "The game uses these pictures from its next start."
                                            : "A texture pack swaps a 3DS game's pictures for new ones. Pick a pack's .zip (the kind made for Citra or Azahar) and it's used from the game's next start.");
    char have[2][64];
    snprintf(have[0], sizeof have[0], "%d", packTextures);
    snprintf(have[1], sizeof have[1], "%.1f MB", packBytes / (1024.0 * 1024.0));
    const int w = c->w - 8 < 340 ? c->w - 8 : 340, info = packTextures ? 2 * 18 : 0;
    const int lines = pd_text_wrap(NULL, 0, 0, w - 2 * 8 - 20, 16, 6, text, 0, 0);
    const int h = 2 * 6 + 24 + info + lines * 16 + 8 + n * 24 + 4, x = (c->w - w) / 2, y = (c->h - h) / 2;
    const int f = window(c, x, y, w, h, pd_tr("TEXTURE PACK"), NULL, 0, -1);
    int ty = y + f + 4 + 24;
    static const char *const LABELS[2] = {"TEXTURES", "SIZE"};
    for (int i = 0; info && i < 2; i++, ty += 18) {
      pd_text(c, x + f + 10, ty, pd_tr(LABELS[i]), PD_LABEL, PD_LABEL_SHADOW);
      pd_text_fit(c, x + w / 2, ty, w / 2 - f - 10, have[i], PD_VALUE, PD_VALUE_SHADOW);
    }
    pd_text_wrap(c, x + f + 10, ty, w - 2 * f - 20, 16, 6, text, packError ? PD_VALUE : PD_LABEL, packError ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
    ty += lines * 16 + 8;
    for (int i = 0; i < n; i++, ty += 24) {
      if (i == menuCursor) {
        pd_fill(c, x + f + 2, ty, w - 2 * f - 4, 22, PD_ROW_SELECTED);
        pd_cursor(c, x + f + 7, ty, 22, PD_LABEL, PD_LABEL_SHADOW);
      }
      pd_text_fit(c, x + f + 18, pd_text_y(ty, 22), w - 2 * f - 26, pd_tr(rows[i]), PD_LABEL, PD_LABEL_SHADOW);
      hit_add(x + f + 2, ty, w - 2 * f - 4, 22, LIB_HIT_PACK, i);
    }
  }
  if (pickOpen) { // REPLACE COVER: FROM A FILE, then SteamGridDB's icons as they come
    const int w = c->w * 4 / 5 < 560 ? c->w * 4 / 5 : 560, h = c->h * 4 / 5 < 440 ? c->h * 4 / 5 : 440;
    const int x = (c->w - w) / 2, y = (c->h - h) / 2;
    const int f = window(c, x, y, w, h, pd_tr("REPLACE COVER"), NULL, 0, -1);
    const int state = SDL_AtomicGet(&pickState), ready = SDL_AtomicGet(&pickReady);
    SDL_MemoryBarrierAcquire();
    const char *say_ = state == 0 ? "SEARCHING…" : state == 2 ? (sgdbKey[0] ? "SteamGridDB has no covers for this game." : "Add a SteamGridDB key in SETTINGS for covers to pick from.")
                     : state == 3 ? "SteamGridDB doesn't answer." : NULL;
    int top = y + f + 30;
    if (say_) {
      pd_text_fit(c, x + f + 10, top, w - 2 * f - 20, pd_tr(say_), PD_MUTED, PD_MUTED_SHADOW);
      top += 20;
    }
    const int cols = 4, gap = 8, iw = w - 2 * f - 20, ts = (iw - (cols - 1) * gap) / cols;
    const int tiles = 1 + (state == 1 ? pickTotal : 0), viewH = y + h - f - 8 - top;
    const int rowOf = pickCursor / cols;
    if (rowOf * (ts + gap) < pickScroll)
      pickScroll = rowOf * (ts + gap);
    if ((rowOf + 1) * (ts + gap) - gap > pickScroll + viewH)
      pickScroll = (rowOf + 1) * (ts + gap) - gap - viewH;
    pd_clip(c, x + f, top, w - 2 * f, viewH);
    for (int t = 0; t < tiles; t++) {
      const int tx = x + f + 10 + (t % cols) * (ts + gap), ty = top + (t / cols) * (ts + gap) - pickScroll;
      if (ty + ts < top || ty > top + viewH)
        continue;
      const bool cur = t == pickCursor;
      pd_round_rect(c, tx - 2, ty - 2, ts + 4, ts + 4, 4, cur ? PD_VALUE : PD_DIVIDER);
      pd_round_rect(c, tx, ty, ts, ts, 3, PD_LIST_FILL);
      const uint32_t *px = t > 0 && t - 1 < ready ? pick_shown(t - 1, ts * (c->s > 1 ? c->s : 1)) : NULL;
      if (px) { // the icon, at this canvas's own pixels (the host's covers go under the windows)
        const int S = c->s > 1 ? c->s : 1, stride = c->w * S;
        for (int py = 0; py < ts * S; py++) {
          const int cy = ty * S + py;
          if (cy < top * S || cy >= (top + viewH) * S || cy < 0 || cy >= c->h * S)
            continue;
          const uint32_t *row = px + (size_t)py * ts * S;
          for (int qx = 0; qx < ts * S; qx++) {
            const int cx = tx * S + qx;
            if (cx < 0 || cx >= stride)
              continue;
            const uint32_t p = row[qx];
            uint32_t *d = &c->px[(size_t)cy * stride + cx];
            *d = pd_blend(*d & 0xFFFFFFu, p & 0xFFFFFFu, (int)((p >> 24) + (p >> 31)));
          }
        }
      } else {
        const char *l = t == 0 ? pd_tr("CHOOSE A PICTURE") : t - 1 < ready ? "?" : "…";
        pd_text_wrap_centered(c, tx + 6, ty + ts / 2 - 16, ts - 12, 16, 2, l, PD_LABEL, PD_LABEL_SHADOW);
      }
      hit_add(tx, ty, ts, ts, LIB_HIT_COVER_PICK, t);
    }
    pd_unclip(c);
  }
  if (renameOpen) {
    char dots[100];
    size_t n = 0;
    for (const char *p = renameText; ssTyping == 2 && *p && n + 1 < sizeof dots; p++) // a dot for each letter
      if (((unsigned char)*p & 0xC0) != 0x80)
        dots[n++] = '*';
    dots[n] = 0;
    text_window(c, pd_tr(ssTyping == 3 ? "STEAMGRIDDB KEY" : ssTyping == 1 ? "SCREENSCRAPER USERNAME" : ssTyping ? "SCREENSCRAPER PASSWORD" : bugTyping ? "WHAT WENT WRONG?" : toolTyping ? toolTypeHint : "RENAME"),
                ssTyping == 2 ? dots : renameText, "",
                ssTyping == 3 ? "From steamgriddb.com: your profile, then API" : ssTyping ? "Your free account from screenscraper.fr" : toolTyping || bugTyping ? NULL : "EMPTY: THE GAME'S OWN NAME",
                ssTyping == 1 ? "NEXT" : ssTyping == 2 ? "SIGN IN" : bugTyping ? "SEND" : "SAVE");
  }
#ifdef PD_RETROACHIEVEMENTS
  if (ra_typing()) {
    const char *typed = pd_ra_prompt_value(); // "(type a username)" while it's empty
    text_window(c, pd_tr(pd_ra_prompt_title()), typed[0] == '(' ? "" : typed, typed, "Your free account from retroachievements.org",
                !strcmp(pd_ra_prompt_title(), "PASSWORD") ? "SIGN IN" : "NEXT");
  }
#endif
  if (licensesOpen)
    draw_licenses(c);
  if (choiceKind)
    draw_choice(c);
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
    int f = window(c, x, y, w, h, pd_tr("REPLACE THIS SAVE?"), rows, 2, menuCursor);
    for (int i = 0; i < 2; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_IMPORT, i);
  }
  if (closeAsk) {
    const char *rows[2] = {"YES", "NO"};
    int w = 240, h = 2 * 6 + 24 + 2 * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, pd_tr("CLOSE POKEDAISY?"), rows, 2, menuCursor);
    for (int i = 0; i < 2; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_CLOSE, i);
  }
  pd_support_draw(&supportWin, c);
#ifdef PD_UPDATES
  if (updateWin.open)
    pd_update_draw(&updateWin, c, update_offer()->version, host->version, update_state() == UPDATE_FETCHING ? update_percent() : -1, update_note());
#endif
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
  if (setupOpen && suLanguages)
    setup_draw_languages(c);
  if (sfStage) {
    static char labels[PD_SETTINGS_FILE_MAX + 1][48];
    const char *rows[PD_SETTINGS_FILE_MAX + 1];
    int n;
    if (sfStage == SF_MENU) {
      rows[0] = "EXPORT";
      rows[1] = "IMPORT";
      rows[2] = "CANCEL";
      n = 3;
    } else {
      for (int i = 0; i < sfCount; i++) {
        pd_settings_file_label(sfFiles[i], labels[i], sizeof labels[i]);
        rows[i] = labels[i];
      }
      rows[sfCount] = "CANCEL";
      n = sfCount + 1;
    }
    int w = 280, h = 2 * 6 + 24 + n * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, pd_tr(sfStage == SF_MENU ? "SETTINGS FILE" : "IMPORT"), rows, n, menuCursor);
    for (int i = 0; i < n; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_SF, i);
  }
  if (bugAsk) {
    // After a crash: what happened, then the choice; from SETTINGS: the question alone. NO / NOT NOW leaves it be.
    const char *title = pd_tr(bugAsk == ASK_SS ? "SCREENSCRAPER" : bugAskCrash ? "POKEDAISY CLOSED UNEXPECTEDLY" : "SEND A BUG REPORT?");
    const char *rows[3];
    const int n = ask_rows(rows);
    int w = pd_text_width(title) + 48;
    for (int i = 0; i < n; i++)
      if (pd_text_width(pd_tr(rows[i])) + 48 > w)
        w = pd_text_width(pd_tr(rows[i])) + 48;
    if (w < 240)
      w = 240;
    int h = 2 * 6 + 24 + n * 24 + 4;
    int x = (c->w - w) / 2, y = (c->h - h) / 2;
    int f = window(c, x, y, w, h, title, rows, n, menuCursor);
    for (int i = 0; i < n; i++)
      hit_add(x + f + 2, y + f + 4 + 24 + i * 24, w - 2 * f - 4, 22, LIB_HIT_BUG, i);
  }
  if (SDL_GetTicks() < noticeUntil) {
    int w = pd_text_width(notice) + 24, h = 28;
    const bool wraps = w > c->w - 2 * M; // a sentence in a small window: more lines, never past its edges
    if (wraps) {
      w = c->w - 2 * M;
      h += 16 * (pd_text_wrap(NULL, 0, 0, w - 24, 16, 5, notice, 0, 0) - 1);
    }
    int x = (c->w - w) / 2, y = c->h - M - h - 36;
    int f = pd_style ? pd_list_box(c, x, y, w, h) : pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    if (wraps)
      pd_text_wrap(c, x + 12, pd_text_y(y, 28), w - 24, 16, 5, notice, PD_LABEL, PD_LABEL_SHADOW);
    else
      pd_text(c, x + f + 8, pd_text_y(y, h), notice, PD_LABEL, PD_LABEL_SHADOW);
  }
  osk_draw(c);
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

/* SEARCH's field or CHEATS' ADD / EDIT form takes the keyboard: the host turns text input on. */
bool library_searching(void) { return searchOpen || cheatFormOpen || renameOpen || ra_typing(); }
const char *library_renaming(void) { return renameOpen ? renameText : NULL; }

bool library_cheat_form(void) { return cheatFormOpen; }
#ifdef PD_SWITCH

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
  if (ra_typing()) { // RETROACHIEVEMENTS' sign-in
    ra_text(utf8);
    return;
  }
  if (cheatFormOpen) { // CHEATS' ADD / EDIT: the name or the code
    cheat_form_append(utf8);
    return;
  }
  if (renameOpen) {
    size_t n = strlen(renameText), add = strlen(utf8);
    if (n + add < sizeof renameText)
      memcpy(renameText + n, utf8, add + 1);
    return;
  }
  char *q = search_buf();
  size_t n = strlen(q), add = strlen(utf8);
  if (!searchOpen || n + add >= sizeof query)
    return;
  memcpy(q + n, utf8, add + 1);
  search_changed();
}

const char *library_query(void) { return query; }

void library_search_set(const char *utf8) {
  if (renameOpen) { // the Switch's keyboard: the whole name
    snprintf(renameText, sizeof renameText, "%s", utf8);
    rename_done(true);
    return;
  }
  if (!searchOpen)
    return;
  snprintf(search_buf(), sizeof query, "%s", utf8);
  searchOpen = false;
  focus = F_GAMES;
  search_changed();
}

void library_search_key(int key) {
  if (ra_typing()) {
    ra_key(key);
    return;
  }
  if (renameOpen) {
    if (key == LIB_SEARCH_BACKSPACE) {
      size_t n = strlen(renameText);
      while (n && ((unsigned char)renameText[n - 1] & 0xC0) == 0x80)
        n--;
      if (n)
        n--;
      renameText[n] = 0;
    } else if (key == LIB_SEARCH_DONE || key == LIB_SEARCH_NEWLINE)
      rename_done(true);
    else if (key == LIB_SEARCH_CANCEL)
      rename_done(false);
    return;
  }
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
  char *q = search_buf();
  if (key == LIB_SEARCH_BACKSPACE) {
    size_t n = strlen(q);
    while (n > 0 && (q[n - 1] & 0xC0) == 0x80) // a whole UTF-8 character
      n--;
    if (n > 0)
      n--;
    q[n] = 0;
    search_changed();
  } else if (key == LIB_SEARCH_DONE || key == LIB_SEARCH_CANCEL || key == LIB_SEARCH_NEWLINE) {
    searchOpen = false;
    if (key == LIB_SEARCH_CANCEL) {
      q[0] = 0;
      search_changed();
    }
    focus = F_GAMES;
  }
}

bool library_search_shortcut(int sym) {
  if (sym != '/' || supportWin.open || updateWin.open || searchOpen || cheatFormOpen || renameOpen || restoreOpen || packOpen || (page != P_GAMES && page != P_SETTINGS) || toolNow != TOOL_NONE || menuOpen || closeAsk || importAsk || bugAsk || sfStage || setupOpen ||
      sortOpen || infoOpen || seasonalAsk || cheatsOpen)
    return false;
  searchOpen = true;
  focus = F_GAMES;
  return true;
}

void library_menu_at(int x, int y) {
  if (supportWin.open || updateWin.open || menuOpen || closeAsk || sortOpen || infoOpen || bugAsk || sfStage || setupOpen || importAsk || seasonalAsk || cheatsOpen || cheatFormOpen ||
      renameOpen || restoreOpen || packOpen || page != P_GAMES)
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
    else if (wheel) {
      static int rest;
      rest += wheel;
      licensesTop -= rest / 18;
      rest %= 18;
    }
    return;
  }
  if (field_pointer(x, y, click))
    return;
  if (toolNow != TOOL_NONE && !renameOpen) {
    const int on = click ? hit_under(x, y) : -1;
    if (on >= 0 && libHits[on].action == LIB_HIT_RAIL && !(tool_saves() && lib_saves_dialog(&toolLib))) {
      // The rail leaves the tool, an open save's changes asked about first.
      const int to = libHits[on].arg;
      if (tool_leave()) {
        page = railCursor = to;
        focus = F_GAMES;
      }
    } else if (on >= 0 && libHits[on].action == LIB_HIT_LEGEND) {
      if (libHits[on].arg)
        tool_keys((unsigned)libHits[on].arg);
    } else
      tool_pointer(x, y, click, wheel);
    return;
  }
  int under = hit_under(x, y);
  const struct lib_hit *h = under >= 0 ? &libHits[under] : NULL;
  if (searchOpen && click && (!h || h->action != LIB_HIT_SEARCH))
    searchOpen = false; // a click elsewhere leaves the field; what it found stays

  if (choiceKind) {
    if (click)
      choice_pick(h && h->action == LIB_HIT_CHOICE ? h->arg : -2); // beside it: closed
    else if (wheel) {
      choiceFollow = false;
      choiceScroll -= wheel; // draw_choice keeps it in the list
    }
    return;
  }
  if (restoreOpen) {
    if (click)
      restore_choose(h && h->action == LIB_HIT_RESTORE && h->arg < restoreCount ? h->arg : -1); // CANCEL or beside: closed
    else if (wheel)
      cursor_wheel(&menuCursor, wheel, restoreCount + 1);
    return;
  }
  if (packOpen) {
    const char *rows[3];
    const int n = pack_rows(rows);
    if (click)
      pack_choose(h && h->action == LIB_HIT_PACK ? h->arg : -1);
    else if (wheel)
      cursor_wheel(&menuCursor, wheel, n);
    return;
  }
  if (cheatsOpen) {
    if (click) {
      if (h && h->action == LIB_HIT_CHEAT) {
        cheatCursor = h->arg;
        if (cheatCursor < 0)
          settings.cheats = !settings.cheats, look_save();
        else if (cheatCursor < cheatCount) {
          cheats[cheatCursor].on = !cheats[cheatCursor].on;
          if (!cheats_save())
            say("Couldn't write the cheat file");
        } else
          cheats_import();
      }
      return;
    }
    if (wheel) {
      int line = cheatCursor + 1; // the master switch is the first
      cursor_wheel(&line, wheel, cheats_rows() + 1);
      cheatCursor = line - 1;
    }
    return;
  }
#ifdef PD_UPDATES
  if (updateWin.open) {
    if (click)
      update_chosen(pd_update_tap(&updateWin, x, y));
    return;
  }
#endif
  if (supportWin.open) {
    if (click)
      support_chosen(pd_support_tap(&supportWin, x, y));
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
      cursor_wheel(&menuCursor, wheel, 2);
    return;
  }
  if (importAsk) {
    if (click) {
      if (h && h->action == LIB_HIT_IMPORT) {
        menuCursor = h->arg;
        if (menuCursor == 0)
          import_write(importSrc, importGame, false);
        importAsk = false;
      } else
        importAsk = false;
      return;
    }
    if (wheel)
      cursor_wheel(&menuCursor, wheel, 2);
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
      cursor_wheel(&menuCursor, wheel, S_COUNT);
    return;
  }
  if (sfStage) {
    const int n = sfStage == SF_MENU ? 3 : sfCount + 1;
    if (click) {
      int i = h && h->action == LIB_HIT_SF ? h->arg : -1; // beside it: closed
      if (sfStage == SF_MENU)
        sf_menu_choose(i);
      else
        sf_import(i < sfCount ? i : -1);
    } else if (wheel)
      cursor_wheel(&menuCursor, wheel, n);
    return;
  }
  if (setupOpen) {
    setup_pointer(h, click, wheel);
    return;
  }
  if (bugAsk) {
    if (click)
      ask_choose(h && h->action == LIB_HIT_BUG ? h->arg : -1); // a click beside it: NO
    else if (wheel) {
      const char *rows[3];
      cursor_wheel(&menuCursor, wheel, ask_rows(rows));
    }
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
    if (wheel)
      cursor_wheel(&menuCursor, wheel, menuOpen ? menu_rows() : 2);
    return;
  }
  if (click) {
    if (!h)
      return;
    if (h->action == LIB_HIT_LEGEND) {
      if (h->arg)
        library_keys((unsigned)h->arg); // the legend's buttons are buttons
    } else if (h->action == LIB_HIT_GROUP) {
      settings_group_open(h->arg);
    } else if (h->action == LIB_HIT_COVER_PICK) {
      if (h->arg < 0)
        pick_close();
      else
        pick_choose(h->arg);
    } else if (h->action == LIB_HIT_SET_SEARCH) {
      searchOpen = true; // SETTINGS' search field: typing narrows the rows
      focus = F_GAMES;
    } else if (h->action == LIB_HIT_RAIL) {
      page = railCursor = h->arg;
      focus = F_GAMES;
    } else if (h->action == LIB_HIT_SORT || h->action == LIB_HIT_SEARCH || h->action == LIB_HIT_GRID || h->action == LIB_HIT_ADD ||
               h->action == LIB_HIT_REFRESH) {
      for (int i = 0; i < HB_COUNT; i++)
        if (HEADER_HITS[i] == h->action)
          header_press(i);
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
      tool_open(toolCursor);
    }
    return;
  }
  if (!wheel)
    return;
  // The wheel moves the list under the pointer by what it turned, and stops at the ends: the cursor is only brought along
  // when its row scrolls out of sight (the lists' own drawing), never round from one end to the other.
  followCursor = false;
#ifdef PD_RETROACHIEVEMENTS
  if (page == P_RETRO) {
    cursor_wheel(&raPageMenu.selected, wheel, raPageMenu.count);
    return;
  }
#endif
  if (page == P_SETTINGS)
    scroll_by(&settingsScroll, -wheel, settingsTotal, settingsView);
  else if (page == P_TOOLS)
    scroll_by(&toolScroll, -wheel, toolsTotal, contentH);
  else
    scroll_by(&scroll, -wheel, gamesTotal, contentH);
}

/* The mouse moved to (x, y): the row under it in a window, SETTINGS or a tool takes the cursor, as a desktop's menus do. */
void library_hover(int x, int y) {
  if (osk_hover(x, y))
    return;
  const int under = hit_under(x, y);
  if (under < 0 || cheatFormOpen || renameOpen || licensesOpen)
    return;
  const struct lib_hit *h = &libHits[under];
  if (setupOpen && !sfStage) {
    if (h->action == LIB_HIT_SETUP)
      *(suLanguages ? &suLangCursor : &suCursor) = h->arg, suFollow = false;
    return;
  }
  if (library_dimmed()) {
    if (h->action == LIB_HIT_MENU || h->action == LIB_HIT_CLOSE || h->action == LIB_HIT_SORT_PICK || h->action == LIB_HIT_IMPORT ||
        h->action == LIB_HIT_SEASONAL || h->action == LIB_HIT_BUG || h->action == LIB_HIT_RESTORE || h->action == LIB_HIT_SF ||
        h->action == LIB_HIT_PACK)
      menuCursor = h->arg;
    else if (h->action == LIB_HIT_CHEAT)
      cheatCursor = h->arg;
    else if (h->action == LIB_HIT_CHOICE)
      choiceCursor = h->arg, choiceFollow = false;
    return;
  }
  if (toolNow != TOOL_NONE) {
    if (h->action == LIB_HIT_TOOL_ROW)
      tl.cursor = h->arg, tl.follow = false;
  } else if (h->action == LIB_HIT_SETTING)
    settingsCursor = h->arg, followCursor = false, focus = F_GAMES;
  else if (h->action == LIB_HIT_TOOL)
    toolCursor = h->arg, followCursor = false, focus = F_GAMES;
#ifdef PD_RETROACHIEVEMENTS
  else if (h->action == LIB_HIT_RA_ROW)
    raPageMenu.selected = h->arg, focus = F_GAMES;
#endif
}
