// The library (LibraryActivity on a 3DS): a rail of pages down the touch screen's left - GAMES, SAVE EDITOR, TRADE SAVES,
// SETTINGS, each an icon (the app's ToolIcons) - and the page beside it; the top screen shows what the cursor is on (a
// game's save at a glance, a Pokémon in the editor, both sides of a trade). Immediate mode like the companion: the host
// feeds keys and the stylus, the library draws both screens and says when a game was picked.
//
// pd_library.c: the games, their names and tags, the pages' input. pd_library_draw.c: the touch screen. pd_library_top.c:
// the top screen. pd_library_saves.c: SAVE EDITOR and TRADE SAVES (pd_save.c underneath). pd_library_card.c: what a game
// looked like when it was last left (written by the host after a session, read for the top screen).
#ifndef PD_LIBRARY_H
#define PD_LIBRARY_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_canvas.h"

struct pd_game;
struct pd_snapshot;
struct pd_settings;
struct pd_ctr_cart;

#define PD_LIBRARY_MAX 256

// A DS game isn't played here: the host hands it to TWiLight Menu++.
// (a 3DS game is only listed for its save, by the computers' save tools)
enum pd_console { PD_CONSOLE_GBA, PD_CONSOLE_GB, PD_CONSOLE_GBC, PD_CONSOLE_DS, PD_CONSOLE_3DS };
// Which emulator plays a GBA game, picked per game (X on it in the library): AUTO is armGBA today; mGBA is slower but
// the one to try when a game misbehaves on armGBA; gpSP (EXPERIMENTAL) is the fastest on an Old 3DS but can't call into
// the game yet (no PC anywhere, FLY, bag USE, one-press picks there). A Game Boy game is always mGBA's.
enum pd_game_core { PD_CORE_AUTO, PD_CORE_ARMGBA, PD_CORE_MGBA, PD_CORE_GPSP, PD_CORE_COUNT };
const char* pd_core_name(int core);

// The keys the host passes (its own buttons mapped to these).
enum {
    PD_LIB_A = 1 << 0, PD_LIB_B = 1 << 1, PD_LIB_X = 1 << 2, PD_LIB_Y = 1 << 3, PD_LIB_L = 1 << 4, PD_LIB_R = 1 << 5,
    PD_LIB_UP = 1 << 6, PD_LIB_DOWN = 1 << 7, PD_LIB_LEFT = 1 << 8, PD_LIB_RIGHT = 1 << 9, PD_LIB_START = 1 << 10,
    PD_LIB_SELECT = 1 << 11,
};

// What a game looked like when it was last left (the app's SnapshotCache, for the top screen): written by the host from
// the session's snapshot (pd_game_card_fill), kept beside the save as a file of these bytes.
#define PD_CARD_MAGIC 0x32434450u // "PDC2"
#define PD_CARD_ICON 32
struct pd_game_card {
    uint32_t magic;
    uint32_t savedAt; // the 3DS clock (seconds), when the game was left
    char trainer[16];
    char place[32];
    int32_t gender, trainerId, playHours, playMinutes, money, badges, badgeCount, dexCaught, partyCount;
    struct { uint16_t species; uint8_t level, shiny, egg, pad[3]; char name[16]; } party[6];
    // The party's icons as the game drew them (first frame), 0 = see-through.
    uint32_t icons[6][PD_CARD_ICON * PD_CARD_ICON];
};
// From the session as it ends; false if there's nothing worth keeping (no party read).
bool pd_game_card_fill(struct pd_game_card* card, const struct pd_game* g, const struct pd_snapshot* s, uint32_t now);

struct pd_library_game {
    const char* file; // on the SD card (the host's string)
    char title[64];   // what the library calls it
    char code[5];     // the ROM header's game code ("" until read)
    char sha1[41];    // "" until hashed (a known file name never needs it)
    long size;
    uint32_t lastPlayed; // the 3DS clock when it was last started, 0 = never here
    enum pd_console console;
    bool hack;      // a ROM hack, not a retail cart
    bool supported; // the companion knows it
    bool named;     // its title and tags are settled (by file name or hash)
    uint8_t core;   // enum pd_game_core
};

// The host's side: files on the SD card. Every path is the host's (the ROM's file name is the key).
// How opening the Vault's file went (the app's VaultFiles.Opened).
enum pd_library_vault {
    PD_LIBRARY_VAULT_READY,
    PD_LIBRARY_VAULT_RESTORED,  // ready, from its newest copy: the file was damaged or gone
    PD_LIBRARY_VAULT_MISSING,   // not there, though it was before: a card that's out, a folder moved
    PD_LIBRARY_VAULT_NEWER,     // written by a newer PokeDaisy
    PD_LIBRARY_VAULT_DAMAGED,   // neither it nor any copy reads: left as it is
    PD_LIBRARY_VAULT_NO_ACCESS, // its folder can't be read or written
};

struct pd_library_host {
    void* ctx;
    // [len] bytes of the ROM from [offset]: how many were read (0 at its end), -1 = no file.
    long (*read_rom)(void* ctx, const char* file, long offset, void* buf, long len);
    // The save beside the ROM: its length, -1 = none.
    long (*read_save)(void* ctx, const char* file, uint8_t* buf, long max);
    // These saves written together - each backed up first, written, read back - or none (false, with why).
    bool (*write_saves)(void* ctx, int n, const char* const* files, const uint8_t* const* bytes, const long* lens, char* why, size_t whyLen);
    // The whole ROM in memory (one at a time: the next call may reuse the buffer), NULL = couldn't.
    const uint8_t* (*load_rom)(void* ctx, const char* file, size_t* size);
    bool (*read_card)(void* ctx, const char* file, struct pd_game_card* out);
    void (*settings_changed)(void* ctx); // write the settings file
    void (*cache_changed)(void* ctx);    // write pd_library_cache_write's text
    const char* version;                 // SETTINGS > APP
    const char* devLine;                 // the dev build's link address, else NULL
    // Updates: VERSION pressed looks for a newer one, BETA UPDATES says whether betas count. NULL = a host that stays offline.
    void (*check_updates)(void* ctx);
    bool (*beta_updates)(void* ctx);
    void (*set_beta_updates)(void* ctx, bool on);
    // A name typed on the console's keyboard (the 3DS's swkbd): [initial] shown first, at most [max] characters. false =
    // cancelled, or no keyboard (the editor's names then can't be changed).
    bool (*edit_text)(void* ctx, const char* hint, const char* initial, int max, char* out, size_t outLen);
    // A DS game's save (TWiLight Menu++'s, beside its ROM): its length, -1 = none.
    long (*read_ds_save)(void* ctx, const char* file, uint8_t* buf, long max);
    // read_save / write_saves take a DS game's save too (the desktop): SAVE EDITOR then lists the DS games.
    bool dsSaves;
    // A 3DS game's cart, for its save (pd_ctr_save.h): the names in [language] (0 = English), its tables and icons, freed by the
    // caller with pd_ctr_cart_free. false = not one it reads; NULL = no 3DS saves on this host.
    bool (*ctr_cart)(void* ctx, const char* file, int language, struct pd_ctr_cart* out);
    // Whether the game has a save at all: the save tools then list only those (NULL = every game they know).
    bool (*has_save)(void* ctx, const char* file);
    // PATCH A ROM (SETTINGS): the folder its .bps files are listed from, where the patched game is written too (the
    // library's key for a file there is its bare name). NULL = no PATCH A ROM.
    const char* patchDir;
    // SETTINGS FILE (SETTINGS > APP): EXPORT writes every setting into one file (false = not written); the list is the
    // ones there, newest first, with each one's row (its date, BEFORE THE LAST IMPORT); IMPORT puts one back and reloads
    // the settings (false = not a settings file). NULL = no SETTINGS FILE.
    bool (*settings_export)(void* ctx);
    int (*settings_files)(void* ctx, char names[][96], char labels[][32], int max);
    bool (*settings_import)(void* ctx, const char* name);
    // THE VAULT (pd_library_vault.c): its file read ([startOver]: an empty one in its place, the player having said so),
    // the bytes allocated for the caller; [where] its folder, for the ways it can't be opened. NULL = no Vault on this host.
    enum pd_library_vault (*vault_read)(void* ctx, bool startOver, uint8_t** bytes, size_t* len, char* where, size_t whereLen);
    // The Vault's file and [file]'s save (NULL = the Vault alone) written together or neither, the save backed up first.
    bool (*vault_write)(void* ctx, const uint8_t* vault, size_t vaultLen, const char* file, const uint8_t* bytes, size_t len, char* why, size_t whyLen);
    // The clipboard, for SAVE EDITOR's sets as text: [text] put there, what's there read (cut to [len]). false = it didn't work;
    // NULL = no clipboard here, and COPY AS TEXT or PASTE A SET isn't offered.
    bool (*copy_text)(void* ctx, const char* text);
    bool (*paste_text)(void* ctx, char* out, size_t len);
    // SAVE EDITOR's ADD A CARD: a Wonder Card file (.pcd, .pgt, .pgf) the player picks, read into [buf]: its length (no more than
    // [max] of it), 0 = it couldn't be read, -1 = none picked. NULL = no way to pick a file here, and ADD A CARD isn't offered.
    long (*pick_card)(void* ctx, uint8_t* buf, long max);
    // LOOK AT A SAVE: a save file the player picks, as pick_card answers. NULL = no way to pick one here, and no such page.
    long (*pick_save)(void* ctx, uint8_t* buf, long max);
    // ... the files [wanted] by their size in a folder the player picks and the ones in it: their places there (each up to 199
    // bytes, by name), how many; -1 = no folder picked. Then the [i]th of them read, as pick_card answers. NULL = files only.
    int (*find_saves)(void* ctx, bool (*wanted)(long size), char (*places)[200], int max);
    long (*found_save)(void* ctx, int i, uint8_t* buf, long max);
};

enum pd_library_page { PD_PAGE_GAMES, PD_PAGE_EDITOR, PD_PAGE_TRADE, PD_PAGE_SETTINGS, PD_PAGE_COUNT };
enum pd_library_view { PD_VIEW_ALL, PD_VIEW_RECENT, PD_VIEW_GBA, PD_VIEW_GB, PD_VIEW_HACKS, PD_VIEW_DS, PD_VIEW_COUNT };

struct pd_library_saves; // pd_library_saves.c's state
struct pd_bps_stream;    // pd_bps.h: PATCH A ROM's job

// A list of games on the screen: their indexes, the cursor and the scroll (pixels).
struct pd_library_list {
    int items[PD_LIBRARY_MAX];
    int count, selected, scroll;
};

struct pd_library {
    struct pd_library_game games[PD_LIBRARY_MAX];
    int count;
    int batteryPct;  // the console's battery, -1 = unknown (the host sets it; every page's title shows it)
    bool charging;   // ... charging: a bolt by it
    struct pd_settings* settings;
    const struct pd_library_host* host;
    int page;       // enum pd_library_page
    int view;       // enum pd_library_view
    struct pd_library_list list; // the games this view lists, in its order
    int picked;     // a game to play (an index into games), -1 = none
    bool quit;      // START: close the app
    char notice[96]; // a line the host wants shown on the top screen until a key is pressed ("" = none)
    bool dirty;     // something to draw
    int columns;    // GRID's
    // The stylus: where it went down, whether it moved, the hit it went down on.
    bool touching, dragged;
    int touchX, touchY, lastY, pressedHit;
    // SETTINGS' list and its pick-list.
    int settingsSelected, settingsScroll, pickRow, pickSelected;
    bool settingsFollow; // the D-pad moved the row: the list scrolls to it (a drag leaves it where it was let go)
    // Naming the games: which one is being hashed, how far.
    int hashing;
    long hashedBytes;
    unsigned frame;
    struct pd_library_saves* saves;
    // PATCH A ROM: the .bps files in the host's patchDir, the one being applied (pd_library_patch.c).
    char patchNames[16][96];
    int patchCount, patchStage, patchCandidate, patchBase;
    long patchAt;
    unsigned long long patchSize;
    uint32_t patchWant, patchCrc;
    const char* patchStatus;            // the row's value once one has ended ("DONE", why it failed), NULL = none
    char patchOut[112];                 // the patched game's file name: the patch's, and a number when it's taken
    struct pd_bps_stream* patchStream;  // while one is applied
    // SETTINGS FILE: the files IMPORT lists (the host's names and their rows' labels), the row's value after one.
    char sfNames[8][96], sfLabels[8][32];
    int sfCount;
    const char* sfStatus;
};

void pd_library_init(struct pd_library* l, struct pd_settings* settings, const struct pd_library_host* host);
// After the games' files are filled in: names what the file names give, sorts, lists the view.
void pd_library_refresh(struct pd_library* l);
// Once a frame: names a few more games by their contents (header, hash), a slice at a time.
void pd_library_tick(struct pd_library* l);
// The keys pressed this frame (PD_LIB_*).
void pd_library_keys(struct pd_library* l, unsigned down);
void pd_library_touch(struct pd_library* l, int x, int y, bool down);
void pd_library_draw(struct pd_library* l, struct pd_canvas* bottom);
void pd_library_draw_top(struct pd_library* l, struct pd_canvas* top);
// Both screens while the picked game loads (drawn once, before the host starts reading it).
void pd_library_draw_loading(struct pd_library* l, struct pd_canvas* bottom, struct pd_canvas* top);
// The cursor on this game (the one just played, back from it).
void pd_library_select(struct pd_library* l, const char* file);
// The cursor on this game and, for a DS game, its page open (its save read again): back from TWiLight Menu++, where
// PLAY sent it. false when it isn't listed or has no page.
bool pd_library_open_page(struct pd_library* l, const char* file);
// The game was started (for RECENT and LAST PLAYED).
void pd_library_played(struct pd_library* l, int game, uint32_t now);

// The core picked for this file (PD_CORE_AUTO when it has none).
int pd_library_core(const struct pd_library* l, const char* file);
// The identification cache the host keeps (one line a game: sha1, code, size, last played, file name, and its core
// when one was picked).
void pd_library_cache_read(struct pd_library* l, const char* text);
size_t pd_library_cache_write(const struct pd_library* l, char* out, size_t len);

// The title for a file name: the app's GameTitles.tidy, or the game's own by its file name.
// Whether it was removed at its maker's request (pd_blocked.h): by its hash, else by the file name that named it. Its save
// isn't read for the list either. NULL = not.
struct pd_blocked_game;
const struct pd_blocked_game* pd_library_blocked(const struct pd_library_game* g);
void pd_library_title(const char* file, char* out, int len, bool* hack, bool* supported);

// The library's page (the app's daisies over soft colours), 400 x 240 or 320 x 240: SIDE BARS' FLOWERS.
void pd_page_backdrop(struct pd_canvas* c);

#endif
