/* The game list as the app's library (LibraryActivity): GAMES / TOOLS / SETTINGS down a rail on the left, the POKéDAISY
 * header, the quick views as coloured pills with their counts (ALL, FAVORITES, RECENT, the consoles, HACKS), the games
 * as a grid of covers or a list, a game's menu on B and the button legend in the corner. Immediate mode like the
 * companion: the host feeds the keys pressed each frame and draws it into its canvases.
 *
 * Covers are the firmware's scraped box art (EmulationStation's gamelist.xml / images/), decoded off the UI thread; the
 * host draws them at its own resolution into the wells library_covers() reports, between library_draw (the page) and
 * library_draw_top (the legend, the menus). Names come from the app's game table by the ROM's SHA-1 (hashed in the
 * background, kept in DATA/library-titles.txt), else from the file name. Favorites, last played, the view, the order and
 * grid / list are DATA/library.txt; DARK MODE, THEME and ASPECT are the cores' own settings file (one look everywhere). */
#ifndef POCKET_LIBRARY_H
#define POCKET_LIBRARY_H

#include <stdbool.h>
#include <stdint.h>

#include "pd_canvas.h"

struct pd_menu;

enum {
  LIB_A = 1 << 0, LIB_B = 1 << 1, LIB_X = 1 << 2, LIB_Y = 1 << 3, LIB_L = 1 << 4, LIB_R = 1 << 5, LIB_UP = 1 << 6,
  LIB_DOWN = 1 << 7, LIB_LEFT = 1 << 8, LIB_RIGHT = 1 << 9, LIB_START = 1 << 10, LIB_SELECT = 1 << 11, LIB_MENU = 1 << 12,
};

enum { LIB_PICK_SAVE, LIB_PICK_PICTURE, LIB_PICK_ZIP, LIB_PICK_BPS, LIB_PICK_ROM, LIB_PICK_FOLDER };

/* What the host adds to SETTINGS: its own rows (FF SPEED, REWIND, ...), each a label, its value now and a step. */
struct lib_host {
  int settings; // how many rows
  const char *(*label)(int row);
  const char *(*group)(int row); // the group it sits in (SCREEN, FF / SPEED, CONTROLS)
  void (*value)(int row, char *out, int len);
  void (*step)(int row, int dir); // dir: +1 / -1
  /* A save to import (.sav / .dsv / .srm), by native file dialog; NULL when cancelled or no dialog is available. */
  const char *(*pickSave)(const char *title);
  const char *version;
  /* A PNG picture for REPLACE COVER, the same way; NULL when there's no dialog. */
  const char *(*pickCover)(const char *title);
  /* SAVE FOLDER: the host's folder browser for the game at romPath (its pick kept by pd_set_game_save_folder). */
  void (*pickSaveFolder)(const char *romPath);
  /* SETTINGS FILE's IMPORT wrote the files back: the host reads its own again and starts over (true: the game list
   * closes for it); false where it can't start itself again, and the player is told to. NULL = the same. */
  bool (*settingsImported)(void);
  /* A texture pack's .zip for a 3DS game, by native file dialog; NULL member = no dialog here (TEXTURE PACK isn't offered). */
  const char *(*pickPack)(const char *title);
  /* A file or a folder picked in the computer's own window (LIB_PICK_*; [start] = the folder to open at, or NULL), NULL =
   * cancelled; hasPickers says whether this computer has such a window at all. Both may be NULL (a console). */
  const char *(*pickAny)(const char *title, int kind, const char *start);
  bool (*hasPickers)(void);
  /* A file was made in the games' folder: the list is read again. */
  void (*rescan)(void);
  /* Something long is running: [text] (in the player's language) shown along the list's bottom, drawn at once. */
  void (*busy)(const char *text);
};

/* A cover's place this frame: canvas pixels, the clip it's drawn within, its square of pixels (size x size). */
struct lib_cover {
  int x, y, w, h;
  int clipX, clipY, clipW, clipH;
  int game;        // which game's (the host keys its texture on it)
  unsigned serial; // changes when that game's pixels do
  const uint32_t *px;
  int size;
};

/* The games, DATA/roms' first (a game in two folders is listed once, from the first); each folder's gamelist.xml is read
 * for its covers, favorites and last played. */
void library_open(char *const *paths, int count, const char *dataDir, const char *savesDir, const struct lib_host *host);
void library_keys(unsigned down);
/* A pointer press or the wheel on the canvas library_draw gets: (x, y) canvas pixels, click = a left press, wheel = how far
 * it turned in canvas pixels, > 0 = up. */
void library_pointer(int x, int y, bool click, int wheel);
/* The mouse moved to (x, y): a window's, SETTINGS' or a tool's row under it takes the cursor. */
void library_hover(int x, int y);
/* SEARCH (the header's magnifier, SELECT, or / on a keyboard: library_search_shortcut): while its field is open the host
 * turns text input on (Steam's on-screen keyboard in Game Mode), gives it what's typed, and its Backspace / Enter (done,
 * the list stays filtered) / Escape (cleared). CHEATS' ADD / EDIT form takes the keyboard the same way: library_searching
 * says so too, Tab / Up / Down are LIB_SEARCH_FIELD (name <-> code) and Shift+Enter LIB_SEARCH_NEWLINE (a code's next line). */
bool library_searching(void);
/* RENAME (a game's menu) takes the keyboard the same way (library_searching is true): its text so far, or NULL when the
 * field isn't open; Enter keeps the name, Escape cancels; library_search_set gives it a whole name (the Switch). */
const char *library_renaming(void);
void library_text(const char *utf8);
enum { LIB_SEARCH_BACKSPACE, LIB_SEARCH_DONE, LIB_SEARCH_CANCEL, LIB_SEARCH_NEWLINE, LIB_SEARCH_FIELD };
void library_search_key(int key);
/* A key pressed while nothing takes text: / opens SEARCH on the game list. true = it did (the game list sees no key). */
bool library_search_shortcut(int sym);
/* The search as it is, and a whole new one typed elsewhere (the Switch's keyboard): set, the field closed. */
const char *library_query(void);
void library_search_set(const char *utf8);
/* CHEATS' ADD / EDIT on the Switch (open: library_cheat_form), typed on the console's keyboard a field at a time: the field to type now (0 the name,
 * 1 the code, its text in *text), or -1; then what was typed (NULL: closed without text, the field kept). */
bool library_cheat_form(void);
int library_cheat_typing(const char **text);
void library_cheat_typed(const char *utf8);
/* A right click at (x, y): the game under it is picked and its menu opens (the app's long press). */
void library_menu_at(int x, int y);
/* This program's own path, for ADD TO DESKTOP's shortcuts (a Linux desktop only). */
void library_set_exe(const char *path);
/* A line in the list's own notice. */
void library_say(const char *text);
/* SETTINGS is the page shown; show it (a list opened again after a folder was picked there). */
bool library_settings_open(void);
void library_show_settings(void);
void library_tick(void);
void library_draw(struct pd_canvas *c);
int library_covers(struct lib_cover *out, int max);
void library_draw_top(struct pd_canvas *c, uint32_t clear);
/* Second-screen showcase for dual-screen Linux hosts: draws the selected game's art/details or the PokéDaisy banner.
 * When the selected game has a decoded cover ready, fills [coverOut] and sets [*hasCover] = true. */
void library_draw_second(struct pd_canvas *c, struct lib_cover *coverOut, bool *hasCover);
/* A menu or a question is up: the host darkens the covers too before library_draw_top. */
bool library_dimmed(void);

/* The RETROACHIEVEMENTS page opened from SETTINGS, and its text prompt. NULL / false when it is closed. */
struct pd_menu *library_ra_page(void);
bool library_ra_prompt(void);
/* A click at (x, y) of the prompt's page, drawn w x h. */
void library_ra_pointer(int x, int y, int w, int h, bool click);
void library_ra_key(int key);
void library_ra_text(const char *utf8);
void library_ra_paste(void);
void library_ra_paste_text(const char *utf8);
#ifdef PD_UWP
void pd_uwp_clipboard_request(void);
int pd_uwp_clipboard_poll(char *out, int cap);
#endif
/* A game to play (then cleared), NULL = none. */
const char *library_picked(void);
/* The player closed the app. */
bool library_quit(void);
/* A game is playing: the background work (hashing, cover downloads) waits until it's false again. */
void library_pause(bool paused);
/* Back from a game: it's the last played, the cursor on it, its save looked for again. */
void library_played(const char *path);
/* The name DISCORD STATUS may show for a game: the list's own when it knows the game (or the player named it), NULL for a
 * file it only has a file name for. */
const char *library_status_name(const char *path);
/* SHARED SAVES changed: every game's save is looked for again. */
void library_saves(void);
void library_close(void);

#endif
