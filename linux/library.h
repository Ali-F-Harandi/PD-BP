/* The game list as the app's library (LibraryActivity): GAMES / TOOLS / SETTINGS down a rail on the left, the POKEDAISY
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

enum { LIB_PICK_SAVE, LIB_PICK_PICTURE, LIB_PICK_ZIP, LIB_PICK_BPS, LIB_PICK_ROM, LIB_PICK_FOLDER, LIB_PICK_CHEATS, LIB_PICK_SETTINGS, LIB_PICK_KIT, LIB_PICK_GAME, LIB_PICK_CARD,
       LIB_PICK_BIN };

/* SETTINGS > FOLDERS: the ROMS FOLDERS (and single ROM files), GAME SAVES, ALSO LOOK IN, SAVE STATES, and a game's own SAVE
 * FOLDER; and what one of them is. */
enum { LIB_DIR_ROMS, LIB_DIR_SAVES, LIB_DIR_ALSO, LIB_DIR_STATES, LIB_DIR_GAME };
enum { LIB_DIR_FOLDER, LIB_DIR_FILE, LIB_DIR_DEFAULT };

enum { LIB_SLOT_NONE, LIB_SLOT_YES, LIB_SLOT_OTHER_CORE }; // the last: the one DS CORE isn't on

/* What the host adds to SETTINGS: its own rows (FF SPEED, REWIND, ...), each a label, its value now and a step. */
struct lib_host {
  int settings; // how many rows
  const char *(*label)(int row);
  const char *(*group)(int row); // the group it sits in (SCREEN, FF / SPEED, CONTROLS)
  void (*value)(int row, char *out, int len);
  void (*step)(int row, int dir); // dir: +1 / -1, or a row with choices moved on by that many of them
  /* A row of more than two choices: how many ([i] < 0) and which is on ([now]), or the [i]th's name. 0 / NULL = none. */
  int (*choices)(int row, int i, char *out, int len, int *now);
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
  /* An update is in place: this program again, from the same folder. True = on its way; one that can't returns false. */
  bool (*restart)(void);
  /* A texture pack's .zip for a 3DS game, by native file dialog; NULL member = no dialog here (TEXTURE PACK isn't offered). */
  const char *(*pickPack)(const char *title);
  /* A file or a folder picked in the computer's own window (LIB_PICK_*; [start] = the folder to open at, or NULL), NULL =
   * cancelled. The host's own browser where there's no such window, or for a player on a controller. NULL: no pickers. */
  const char *(*pickAny)(const char *title, int kind, const char *start);
  /* FOLDERS (LIB_DIR_*): the [i]th folder (false: no more), one picked ([path]) added or used, one taken off the list or back
   * to the default. The last two answer with a line to show, NULL = nothing to say. */
  bool (*dirAt)(int which, int i, char *out, int len, int *kind);
  const char *(*dirAdd)(int which, const char *path);
  const char *(*dirRemove)(int which, int i);
  /* A file was made in the games' folder: the list is read again. */
  void (*rescan)(void);
  /* Something long: [job] run on a thread of its own while the host shows [text] with a progress bar; it returns once the job
   * is done. The job calls [progress] (done of total; total 0 = how many so far), draws nothing and asks the player nothing. */
  void (*run)(const char *text, void (*job)(void *), void *arg);
  void (*progress)(int done, int total);
  /* A web page in the device's browser; false (or NULL): it has none that opened. */
  bool (*openUrl)(const char *url);
  /* Whether the DS core here takes a GBA game in its second slot (GBA SLOT): LIB_SLOT_*. NULL = none does. */
  int (*gbaSlot)(void);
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
/* This program's own path and its data folder (--data's), for the shortcuts ADD TO DESKTOP (a Linux desktop only) and
 * ADD TO STEAM make: started from one, it keeps the same saves. */
void library_set_exe(const char *path, const char *data);
/* A line in the list's own notice. */
void library_say(const char *text);
/* MY LOOK's COMPANION BACKGROUND (PD_ENV_GET_BACKDROP): the picture [which] (1 its own, 2 the game list's) cut to w x h
 * pixels of 0xRRGGBB, dimmed in [dark], or NULL; good until the next call. */
/* Where the data and saves folders are, before the game list opens (a game started from the command line has none): its
 * settings are read from there, for COMPANION BACKGROUND's pick. */
void library_data_dir(const char *data, const char *saves);
/* The same with the settings read and the look on, before the list opens: what's drawn while the games are looked for. */
void library_prepare(const char *data, const char *saves);
/* A FOLDERS page (LIB_DIR_*) over whatever is shown. */
void library_folders(int which);
const uint32_t *library_companion_backdrop(int which, int w, int h, bool dark);
/* SETTINGS is the page shown; show it (a list opened again after a folder was picked there). */
bool library_settings_open(void);
void library_show_settings(void);
void library_tick(void);
/* DARK MODE on AUTO: the computer's look may have changed (its window came back). */
void library_system_dark(void);
/* VIEW, THEME, DARK MODE and the font as the settings have them now, before the canvases are made. */
void library_look(void);
void library_draw(struct pd_canvas *c);
int library_covers(struct lib_cover *out, int max);
void library_draw_top(struct pd_canvas *c, uint32_t clear);
/* A long job's window instead of it: its line and how far it is ([total] 0: no telling; [done] then counts). */
void library_draw_busy(struct pd_canvas *c, uint32_t clear, const char *text, int done, int total);
/* Second-screen showcase for dual-screen Linux hosts: draws the selected game's art/details or the PokeDaisy banner.
 * When the selected game has a decoded cover ready, fills [coverOut] and sets [*hasCover] = true. */
void library_draw_second(struct pd_canvas *c, struct lib_cover *coverOut, bool *hasCover);
/* A menu or a question is up: the host darkens the covers too before library_draw_top. */
bool library_dimmed(void);

/* What the player just used (LIB_INPUT_*): a text box opened from a controller or a finger brings the on-screen keyboard up
 * (osk.h), a key on a real one sends it away. [on]: Steam's own comes up by itself (Game Mode), so ours waits to be asked. */
enum { LIB_INPUT_KEYS, LIB_INPUT_PAD, LIB_INPUT_TOUCH, LIB_INPUT_MOUSE };
void library_input(int kind);
void library_steam_keyboard(bool on);
/* The clipboard into the open text box; library_paste_text: a clipboard that answers later (the Xbox's). */
void library_paste(void);
void library_paste_text(const char *utf8);
#ifdef PD_UWP
void pd_uwp_clipboard_request(void);
int pd_uwp_clipboard_poll(char *out, int cap);
#endif
/* A game to play (then cleared), NULL = none. */
const char *library_picked(void);
/* One of TOOLS' pages is open (the save editor, a trade): what's typed there isn't in the save yet. */
bool library_tool_open(void);
/* The player closed the app. */
bool library_quit(void);
/* A game is playing: the background work (hashing, cover downloads) waits until it's false again. */
void library_pause(bool paused);
/* Back from a game: it's the last played, the cursor on it, its save looked for again. */
void library_played(const char *path);
/* The name DISCORD STATUS may show for a game, in the list or opened without it: the list's own when it knows the game, a
 * retail game's, or the one the player gave it; NULL for a file there's only a file name for. */
const char *library_status_name(const char *path);
/* SHARED SAVES changed: every game's save is looked for again. */
void library_saves(void);
bool library_saves_waiting(void); // a write of several saves is still to be finished or undone (save_journal.h)
void library_close(void);

/* GBA SLOT: the GBA game picked for the DS game whose file is [dsFile] (the name its saves go by), its ROM and its save's chip
 * as the DS game may see it, the caller's to free. false = none, or it can't be read. The save's file is only written by
 * library_gba_slot_store: a backup first, only over the file as it was read, read back. [said] = the line for the player. */
bool library_gba_slot_open(const char *dsFile, uint8_t **rom, size_t *romLen, uint8_t **chip, size_t *chipLen);
bool library_gba_slot_store(const uint8_t *chip, size_t len, char *said, size_t saidLen);
void library_gba_slot_close(void);

#endif
