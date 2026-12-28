/* SAVE GAME: the game's own save (not a save state) from the QUICK MENU, on the original GBA and Game Boy games. The
 * app's GameSave.kt and GameSaveAction.kt in C - keep them in step (they have the why). GPL-3.0, see ../NOTICE.
 *
 * GBA: the SaveGame special through a script of ours; the game shows its own save window, answered with A only while the
 * script holds the field. Game Boy: SaveGameData itself from the overworld loop, nothing on the screen.
 *
 * The host backs the save file up first, calls game_save_start between two frames, then game_save_frame after every frame
 * that ran while it says GAME_SAVE_RUNNING, holding A when it says so. game_save_cancel before a state is loaded. */
#ifndef PD_GAME_SAVE_H
#define PD_GAME_SAVE_H
#include "pd_game.h"
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

struct mCore;
struct gb_field;

enum game_save_result {
  GAME_SAVE_RUNNING,   /* the game's window is up: game_save_frame goes on */
  GAME_SAVE_SAVED,     /* saved, with nothing on the game's screen to say so */
  GAME_SAVE_SHOWN,     /* saved, and the game said so itself */
  GAME_SAVE_NOT_NOW,
  GAME_SAVE_IN_BATTLE,
  GAME_SAVE_NOT_HERE,  /* the game's own menu has no SAVE here */
  GAME_SAVE_OTHER,     /* no save of this player's to save over */
  GAME_SAVE_NO_BACKUP,
  GAME_SAVE_FAILED,
};

struct gb_save_calls;
struct game_save {
  bool ok; /* this game can: the tile shows */
  /* GBA */
  int special;
  uint32_t lockFlag; /* sLockFieldControls: 1 while a script holds the field */
  bool fireRed;
  /* Game Boy */
  const struct gb_save_calls *gb2; /* Gen 2 */
  const struct gb_field *gb1;      /* Gen 1 */
  uint16_t gb1Save, gb1Ret;        /* Gen 1: SaveGameData (bank 0x1C) and a `ret` in the home bank */
  bool active, seen;
  int frame;
};

/* What [g] (identified, its ROM in memory) can. */
void game_save_setup(struct game_save *s, const struct pd_game *g);
/* Starts it. [sram]: the GBA cart's save memory as it is now. [busy] / [battle]: the host's own, as pc_open's. */
enum game_save_result game_save_start(struct game_save *s, struct mCore *core, const struct pd_game *g,
                                      const uint8_t *sram, size_t sramLen, bool busy, bool battle);
/* After each frame that ran: [pressA] = hold A for the next one. */
enum game_save_result game_save_frame(struct game_save *s, struct mCore *core, const struct pd_game *g, bool *pressA);
void game_save_cancel(struct game_save *s);
/* What to tell the player, in English (pd_tr's key); NULL = the game said it. */
const char *game_save_reason(enum game_save_result r);
#endif
