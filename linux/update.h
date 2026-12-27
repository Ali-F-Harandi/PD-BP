/* New versions of PokeDaisy on a computer (the app's AppUpdateFlow): asks pokedaisy.com for each platform's newest file, and where
 * this build can, downloads it, checks it against the release's signed list (3ds/core/pd_update.h), and puts it in place
 * (update_files.h). Everything that waits runs on a thread of its own; these are the main thread's. Not in the Switch build, which
 * stays offline. */
#ifndef POCKET_UPDATE_H
#define POCKET_UPDATE_H

#include <stdbool.h>

#include "pd_update.h"

enum {
  UPDATE_IDLE,
  UPDATE_CHECKING,
  UPDATE_NEWEST,   // looked: nothing newer
  UPDATE_OFFLINE,  // no answer
  UPDATE_OFFER,    // update_offer() has it
  UPDATE_FETCHING, // update_percent() says how far
  UPDATE_READY,    // checked and unpacked: update_install()
  UPDATE_FAILED,   // the download: try again
  UPDATE_REFUSED,  // not a file we signed
  UPDATE_STUCK,    // it couldn't be put in place
};

/* Once, before a core loads: undoes a swap the last run didn't finish. [exe]: this program's path; [current]: its version. */
void update_init(const char *exe, const char *current);
/* Looks for a newer version, betas too with [betas]. Nothing while one is being fetched. */
void update_check(bool betas);
int update_state(void);
/* The one on offer; good from UPDATE_OFFER on. */
const struct pd_update *update_offer(void);
int update_percent(void);
/* A release's own folder, as it was unpacked: those look for updates by themselves, a build of one's own only when asked. */
bool update_packaged(void);
/* Whether UPDATE can be offered at all: a build that checks signatures, a folder of ours it can write. */
bool update_can_install(void);
void update_fetch(void);
/* At UPDATE_READY: the files in place, for the caller to start the program again. False = UPDATE_STUCK, all as it was. */
bool update_install(void);
/* Waits for the thread, cutting a download short. */
void update_close(void);

#endif
