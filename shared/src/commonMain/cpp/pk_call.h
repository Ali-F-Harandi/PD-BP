// Calls the game's own functions between frames (FieldItems / FLY / PC on Android, the Linux host's FLY): the GBA
// core's CPU run from a Thumb function to its return, then put back exactly as it was. Moved out of
// pokedaisy_jni.c so every host shares it. GPL-3.0 (see NOTICE).
#ifndef PK_CALL_H
#define PK_CALL_H

#include <stdint.h>

struct mCore;

/** Calls Thumb function [fn] with r0-r3 = [args]; 1 once it returned ([r0], if given, = what it returned), 0 if it
 * couldn't run now ([pk_call_safe]) or never returned. A GBA core only. */
int pk_call(struct mCore* core, uint32_t fn, const uint32_t args[4], uint32_t* r0);
/** Calls Thumb function [fn] with [nargs] (0..8) arguments: r0-r3 plus stack words [sp+0], [sp+4], ... (8-byte
 * aligned; SP restored on return). 1 once it returned, 0 if unavailable/unsafe/timed out. A GBA core only. */
int pk_call_args(struct mCore* core, uint32_t fn, const uint32_t* args, int nargs, uint32_t* r0);
/** Whether the game's code can be called now: parked on a `b .`, or waiting for VBlank at its main loop's depth. */
int pk_call_safe(struct mCore* core);
/** A core whose main loop is parked on the `b .` at [spin] (FF MUSIC's recorder) run on to the end of the interrupt handler its frame
 * ended in, so a call starts from the park.
 * 0 = it never came back to one. */
int pk_call_to_park(struct mCore* core, uint32_t spin);
/** The step cap of this thread's pk_calls (2,000,000; the co-op save's call raises it: pk_coop_after.c); 0 = the default. */
void pk_call_set_cap(long steps);
/** Learns the main loop's depth: once after every frame the host runs (GBA only). */
void pk_rest_note(struct mCore* core);

/** Whether the GBA game has crashed: it runs on, but where no memory is. After every frame [pk_crash_note]; a new game
 * or a state load starts over ([pk_crash_reset]). [pk_crash_state]: 0 = no, 1 = yes, 2 = yes, and within seconds of
 * that start (a state taken of a crashed game). */
void pk_crash_note(struct mCore* core);
void pk_crash_reset(void);
int pk_crash_state(void);
/** Forgets it: a new game. */
void pk_rest_reset(void);

#endif
