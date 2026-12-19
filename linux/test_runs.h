/* Test runs from a file, for a machine where the program can't be started with test arguments (the Switch's .nro is
 * started from the Homebrew Menu): DATA/test-runs.txt lists runs, one a start. Each plays a game for a number of frames
 * with scripted presses, takes pictures at chosen frames and writes a line of timings a frame, into its own folder
 * DATA/test-results/<run>/ with the run's log. The Switch build starts itself again for the next run; when every run is
 * done the file becomes test-runs-done.txt, so the next start is an ordinary one. A tester drops the file in, starts
 * PokeDaisy once, and sends back the test-results folder.
 *
 *   # a comment
 *   run walk-hg                 a new run, named for its folder (letters, digits, - and _)
 *   game HeartGold.nds          the ROM: a path, or a file name in the roms folder
 *   frames 900                  how long it plays (600 when not given)
 *   shots 120,600,899           frames to take pictures of (shot-<frame>.png)
 *   keys 300:a,330:start:4      presses, as POCKET_KEYS: TICK:KEY[:HOLD]
 *   rstick 400:32767:0:30       the right stick, as POCKET_RSTICK: TICK:X:Y[:HOLD]
 *   env PK_NDS_NOFASTMEM=1      a variable set for this run only (up to 8)
 *
 * test-results/progress.txt says when each run starts and ends: a run that started and never ended (the program
 * crashed or hung and the console was restarted) is marked CRASHED there and skipped. */
#ifndef PD_TEST_RUNS_H
#define PD_TEST_RUNS_H

#include <stdbool.h>
#include <stddef.h>

/* The next run of <data>/test-runs.txt, set up (its folder, its environment, progress.txt's line, this process's log
 * into the folder): true with the game and the frame count to play. False with no file or nothing left to run. */
bool pd_test_run_start(const char *dataDir, const char *romsDir, char *game, size_t gameSize, int *frames);
/* A run is going on (pd_test_run_start said yes). */
bool pd_test_run_active(void);
/* A picture is due at this frame: its path, else false. */
bool pd_test_run_shot(int frame, char *path, size_t size);
/* A frame's timings, milliseconds: the core's frame and the whole of the host's frame. */
void pd_test_run_frame(double coreMs, double workMs);
/* The run's end: its summary and progress.txt's line. [ok]: the game ran its frames. */
void pd_test_run_end(bool ok);
/* Runs are left in <data>/test-runs.txt (the Switch build starts itself again for them). */
bool pd_test_runs_left(const char *dataDir);

#endif
