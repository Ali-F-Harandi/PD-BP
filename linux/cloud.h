// CLOUD SYNC on the Linux / Windows host: the app's cloud client (app/.../cloud/: CloudAuth, FirebaseCloudApi, CloudSync,
// SyncState), ported to C over the same REST calls, so a save played here meets the same cloud save as the app's. Sign-in
// is the app's USE A CODE (no Google sign-in on a PC host): this device shows a code, the player approves it on
// pokedaisy.com/link or another signed-in device, and this device gets its own custom token (its `did`), like any device.
//
// Everything here blocks (HTTP): call it from a worker thread, never the game's or the UI's loop. One caller at a time
// (cloud_lock / cloud_unlock around a call made from two threads). The host decides when (main.c: before a game starts,
// after it closes, every 10 minutes while it runs, and for every game once the library opens).
#ifndef POCKET_CLOUD_H
#define POCKET_CLOUD_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "cloud_plan.h"

// Why a call didn't do what it was asked (the app's CloudException.Reason).
enum cloud_reason {
  CLOUD_OK,
  CLOUD_OFFLINE,     // no connection, a timeout, a server error: try again later
  CLOUD_SIGNED_OUT,  // not signed in, or the sign-in can't be renewed
  CLOUD_NOT_INVITED, // the account isn't on the invite list
  CLOUD_PAUSED,      // the owner paused the cloud
  CLOUD_REVOKED,     // this device was removed from the account
  CLOUD_LIMIT,       // a limit: a file too big, writing too often
  CLOUD_FULL,        // the account's cloud space is used up
  CLOUD_PLAN_ENDED,  // the account's plan ran out: its saves stay readable, nothing new goes up
  CLOUD_REFUSED,     // anything else
};
const char *cloud_reason_text(enum cloud_reason r); // in the app's words ("NO CONNECTION", "INVITE ONLY"...)

// The host's identity in DEVICES and on the approval page.
struct cloud_device {
  const char *name;     // "Steam Deck", the computer's name
  const char *model;    // "Linux x86_64", "Windows"
  const char *platform; // "linux" / "windows"
  const char *version;  // the app's versionName
};

// The host's side of writing a save (the app's SaveHooks): a backup before every write; false = couldn't, nothing written.
typedef bool (*cloud_backup_fn)(const char *save);

// [dataDir]: DATA (the session in DATA/cloud/, each account's state in DATA/cloud/<uid>/). The project's keys come from the
// build (POCKET_CLOUD_API_KEY / _PROJECT / _BUCKET) or, for tests against the emulators, the environment (the same names,
// plus POCKET_CLOUD_IDENTITY / _TOKEN / _FIRESTORE / _STORAGE / _FUNCTIONS for each service's base URL).
void cloud_init(const char *dataDir, const struct cloud_device *device, cloud_backup_fn backup);
// The build (or the environment) has the project's keys: without them there is no cloud, and no CLOUD SYNC row.
bool cloud_configured(void);
void cloud_lock(void);
void cloud_unlock(void);

bool cloud_signed_in(void);
const char *cloud_email(void); // "" when not known
void cloud_sign_out(void);     // this device forgets its sign-in; its files and the cloud stay

// USE A CODE: a code for this device to show (XXXX-XXXX) and the page that approves it.
enum cloud_reason cloud_link_start(char code[16], char url[160]);
// 0 = still waiting, 1 = approved (signed in now), -1 = declined or expired; *why on a failed call.
int cloud_link_poll(enum cloud_reason *why);
void cloud_link_cancel(void);

// Whether the account may sync now ("invite only", "paused"...), and its plan's name ("free" / "basic").
enum cloud_reason cloud_status(char plan[16]);

// The player saw what this device's first sync will do and said go; until then nothing syncs here for this account.
bool cloud_confirmed(void);
void cloud_set_confirmed(bool yes);
// SYNC SAVES (on unless turned off on this device).
bool cloud_sync_on(void);
void cloud_set_sync_on(bool on);

// A game on this device, as the cloud sees it. [key]: its ROM's SHA-1 (the ROM inside, for a .zip).
struct cloud_game {
  char key[41];
  char title[96];
  char platform[8]; // gb / gbc / gba / nds
  char save[4096];  // where this device's game reads its save
  char gameCode[5]; // the ROM header's (BPRE...), for a Gen 3 save's summary
  bool retail;
};

enum cloud_outcome {
  CLOUD_IN_STEP,
  CLOUD_UPLOADED,
  CLOUD_DOWNLOADED,
  CLOUD_NOTHING_TO_DO, // no save yet, or the game is turned off
  CLOUD_WAITING,       // a download is due once the game closes
  CLOUD_CONFLICTED,    // both changed (or a device's first sync): THIS DEVICE'S / THE CLOUD'S / DECIDE LATER
  CLOUD_ROLLBACK,      // the local save looks older than the cloud's: send it anyway?
  CLOUD_UNREADABLE_SAVE,
  CLOUD_FAILED,        // couldn't reach the cloud, or it said no: the game plays its local save, synced later
};

struct cloud_result {
  enum cloud_outcome out;
  enum cloud_reason why; // CLOUD_FAILED's
  bool first;            // a first-sync conflict
  struct cloud_facts local;
  struct cloud_head head;
};

// Brings [g] in step. [gameOpen]: a core has the save open, so nothing comes down now.
void cloud_sync(const struct cloud_game *g, bool gameOpen, struct cloud_result *res);
// What cloud_sync would do (FIRST SYNC's summary), with the head when the caller has it (has = false: none).
enum cloud_action cloud_preview(const struct cloud_game *g, const struct cloud_head *head);
// USE THIS DEVICE'S: the local save becomes the cloud's next rev (the cloud's stays in its history).
void cloud_keep_local(const struct cloud_game *g, struct cloud_result *res);
// USE THE CLOUD'S: the local save kept in the cloud as a conflict version (30 days), then the cloud's comes down.
void cloud_keep_cloud(const struct cloud_game *g, struct cloud_result *res);
// DECIDE LATER: the game keeps its CONFLICT mark and plays its local save; asked again next time.
void cloud_decide_later(const char *key);
bool cloud_has_conflict(const char *key);

// Every game's head in the cloud (malloc'd, *count of them; free()). False when the list couldn't be read.
bool cloud_heads(struct cloud_head **out, int *count, enum cloud_reason *why);

// "Open on <device>": the lease another device holds on [key], if any and fresh (heartbeat in the last 6 minutes).
bool cloud_lease_elsewhere(const char *key, char deviceName[48]);
void cloud_hold_lease(const char *key);

// A game's RetroAchievements as rcheevos holds them while it runs (the app's cloud/CloudAchievements.kt): written beside
// its save as users/{uid}/achievements/{key} (the counts) and .../list/current (the list), together.
struct cloud_ach {
  uint32_t id, points;
  int unlocked;       // rcheevos' bits: 1 softcore, 2 hardcore; 0 = locked
  long long at;       // Unix seconds, 0 = locked or not known
  char title[121], desc[401], badge[41];
};
struct cloud_ach_set {
  uint32_t gameId;
  char title[121], user[41];
  int count;
  struct cloud_ach *items;
};
#define CLOUD_ACH_MAX 1000
// The set's counts and a fingerprint of what an unlock changes (an unchanged list isn't sent again).
void cloud_ach_counts(const struct cloud_ach_set *s, int *total, int *unlocked, long long *points, long long *pointsUnlocked);
uint64_t cloud_ach_fingerprint(const struct cloud_ach_set *s);
bool cloud_put_achievements(const char *key, const struct cloud_ach_set *s, enum cloud_reason *why);
void cloud_drop_lease(const char *key);

// When this device last synced anything (server time, ms; 0 = never), and the last problem, for the status line.
long long cloud_last_sync(void);

#endif
