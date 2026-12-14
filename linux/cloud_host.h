// CLOUD SYNC in the Linux / Windows host: the library's CLOUD SYNC page and the checks around a game, over cloud.c on a
// worker thread (HTTP never runs on the loop that draws). main.c owns the input and the drawing; this owns what the pages
// say and what each row does. Built only with -DPOCKET_CLOUD=ON (off by default, like the app's FeatureFlags.cloudSync),
// and shown only when the build has the project's keys (cloud_configured).
#ifndef POCKET_CLOUD_HOST_H
#define POCKET_CLOUD_HOST_H

#include <stdbool.h>

#include "cloud.h"
#include "pd_menu.h"

void cloud_host_init(const char *dataDir, const char *savesDir, const char *version, cloud_backup_fn backup);
void cloud_host_quit(void);
// The CLOUD SYNC row is shown (the build has the keys).
bool cloud_host_available(void);
// The row's value: OFF / SIGN IN / the account.
void cloud_host_value(char *out, int len);

// The page over the library (the KEYBOARD page's way): open, its menu to draw, a row picked, BACK.
void cloud_host_open(void);
bool cloud_host_page_open(void);
struct pd_menu *cloud_host_page(void);
void cloud_host_pick(int row);
void cloud_host_back(void);
// Every library frame: the worker's answers into the page, a waiting code polled.
void cloud_host_tick(void);

// The library's games (paths, as the list has them) and the saves folder they read from: once signed in and confirmed,
// every one is brought in step in the background, and the first sync's summary counts them.
void cloud_host_library(char *const *paths, int count, const char *saves);

// Before a game starts: [rom] (the file the player picked), [playable] (its ROM, unpacked for a .zip), [save] (where the
// game reads its save). The host runs [step] about every frame while this waits (it draws the library with [busy] along
// its bottom and returns true once B was pressed: SKIP); it gives up after 4 s and the game plays its local save. When the
// player has to choose (two saves, an older save, a game open elsewhere) cloud_host_page() is the question: the host shows
// it with [ask] until it returns, which runs [step] the same way. False = don't start the game (CANCEL).
struct cloud_host_ui {
  bool (*step)(const char *busy);         // draw with [busy], read input; true = B / Escape
  int (*ask)(struct pd_menu *question);   // the row picked (A or a click), -1 = B / Escape
};
bool cloud_host_before(const char *rom, const char *playable, const char *save, const struct cloud_host_ui *ui);
// While the game runs (each frame): a copy of the save goes up every 10 minutes if it changed, the lease is renewed.
void cloud_host_playing(void);
// The game is closing: its RetroAchievements ([set], heap-allocated, items too; taken over and freed) go up beside its
// save when they changed since they last did. Before cloud_host_after, while the game is still the one playing.
void cloud_host_achievements(struct cloud_ach_set *set);
// The game closed (its save written): the save goes up in the background, the lease is let go.
void cloud_host_after(void);

#endif
