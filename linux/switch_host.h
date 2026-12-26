/* The Switch build's calls into libnx (switch_host.c), apart from the host so <switch.h>'s names stay out of main.c.
 * Only the program's own business: where it is, starting itself again, the applet it runs in, the console's time zone
 * and keyboard, which DS core starts, the clock boost while a DS game runs and a watch on the closing down. Nothing here reads the console's system files, keys or titles
 * (docs/plans/switch-port.md's legal rules). */
#ifndef PD_SWITCH_HOST_H
#define PD_SWITCH_HOST_H

#include <stdbool.h>
#include <stddef.h>

/* Called first, with DATA: the console's time zone for localtime(), the memory it has. False when the player chose to
 * leave at the album's one notice (started as an applet, with less memory). */
bool pd_switch_init(const char *dataDir);
/* The main thread (emulation and drawing) to core 1, before SDL makes its threads (they stay on core 0); the DS core's
 * 3D thread goes to core 2 by itself. POCKET_SWITCH_CORES=0 keeps everything on core 0. */
void pd_switch_spread_cores(void);
/* stderr into DATA/host.log, the last one kept as host-previous.log when it was a game's (a "game: " line). */
void pd_switch_log(const char *dataDir);
void pd_switch_exit(void);
/* The .nro's own path into out (argv[0] from the Homebrew Menu, else the install page's folder): its length. */
long pd_switch_self(const char *argv0, char *out, size_t size);
/* Asks the Homebrew Menu's loader to start this .nro again once it returns, with the game (the list started it, so
 * its QUIT goes back to the list), or with nothing (the game list). False when the loader can't (then the caller
 * goes on in this program). */
bool pd_switch_relaunch(const char *rom);
/* How a DS game starts: melonDS's recompiler with fast memory, without it (the last start with it didn't get going,
 * from then on in this version), or the build without the recompiler (the last start with the recompiler didn't get
 * going, or L is held). With dsperate (DS CORE's pick), DSperate, unless its last start didn't get going or L is held.
 * A marker in dataDir until the game gets going. */
enum pd_switch_ds_mode { PD_DS_INTERPRETER, PD_DS_RECOMPILER, PD_DS_FAST_MEMORY, PD_DS_DSPERATE };
enum pd_switch_ds_mode pd_switch_ds_mode(const char *dataDir, bool dsperate);
/* The DS game got going, or ended normally: its marker goes. */
void pd_switch_ds_running(void);
/* The processor and memory at their boost speeds while a DS game runs (on), the speeds before put back (off). */
void pd_switch_boost(bool on);
/* While boosted: puts the boost back when the system has changed the clocks (docking does). Every 10 s at most. */
void pd_switch_boost_check(void);
/* The console is in handheld mode (its own screen), not in the dock. */
bool pd_switch_handheld(void);
/* The closing down after a save is on the card: armed (on), the program ends by itself if it isn't disarmed within
 * 5 s (it has stopped for good on this console). */
void pd_switch_exit_watch(bool on);
/* The console's keyboard: the text into out, false when it was closed without. */
bool pd_switch_keyboard(const char *guide, const char *initial, char *out, size_t size);

#endif
