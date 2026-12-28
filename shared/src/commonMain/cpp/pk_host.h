// What every host (Android, 3DS, Linux) does around a core's save and clock. Moved out of pokedaisy_jni.c so a
// host can't leave them out. GPL-3.0 (see NOTICE).
#ifndef PK_HOST_H
#define PK_HOST_H

#include <stdbool.h>
#include <stdint.h>

struct mCore;

/** Plenty for a Gen 3 save: 276 frames were measured on Emerald. */
#define PK_FINISH_SAVE_FRAMES 600

/** The game wrote its save within the last ~15 frames: mGBA's dirty flag, cleared (and the file synced) once the
 * writes have been quiet that long. A Gen 3 save spans several frames, sector after sector. */
int pk_save_dirty(struct mCore* core);
/** Lets a save the game is writing finish before the core stops (leaving the game, a suspend state): the loop used
 * to stop between any two frames, so leaving mid-"SAVING..." left the newer slot half written - the game said its
 * save was corrupt and loaded the one before. Runs frames with no keys, undrawn, until mGBA has synced the save, at
 * most [maxFrames]; [afterFrame] (may be NULL) runs after each, for the host to throw the audio away. Returns the
 * frames run. On the thread that runs the core. */
int pk_finish_save(struct mCore* core, int maxFrames, void (*afterFrame)(void));
/** A clock the save file brought back broken: mGBA keeps the cart RTC's state in 16 bytes after the save data and
 * restores it on reset (GBASavedataRTCRead), so a save dumped from a real cartridge whose battery had died - its
 * power-fail flag set - or written by a tool that left the 24-hour bit off made Ruby / Sapphire / Emerald say "The
 * internal battery has run dry" on every boot (sErrorStatus 0x20 / 0x10), where emulators that ignore those bytes
 * didn't. The emulated battery never runs dry: such a clock goes back to mGBA's fresh one (24-hour, the device's
 * time), and mGBA writes it into the save with the next save. 12-hour is only undone for the Pokémon games (they
 * always set 24-hour); a state loaded from before this keeps the old byte too, so call it after a reset and after a
 * state load. First, a FireRed / LeafGreen / Emerald hack with its Game Freak title renamed (Oops All Eevees!) gets the
 * clock mGBA gives the hacks that kept theirs. */
void pk_heal_rtc(struct mCore* core);

/** GAME CLOCK's shift of the game's clock, seconds (companion.data.GameClock): mGBA's wall-clock offset on [core]'s RTC
 * (GBA carts and Game Boy MBC3 alike). pk_heal_rtc puts it back after every reset and state load (a state brings its own
 * clock setting). 0 = the device's time. */
extern int64_t pk_clock_offset_seconds;
void pk_apply_clock_offset(struct mCore* core);
/** [core]'s clock [seconds] off the device's, for the hosts that keep the offset themselves. */
void pk_core_clock_offset(struct mCore* core, int64_t seconds);

/** Gold / Silver / Crystal's cartridge clock (MBC3) counts up from the last time the game read it. When that lies ahead
 * (GAME CLOCK went back to an earlier hour, or off), mGBA's _latchRtc wraps the day count at 512: from day 0 the weekday
 * jumped for good, from a later day the carry bit made the game ask for the time ("time not set"). This counts back
 * instead, and below day 0 goes on from the games' own 140 (whole weeks, so the weekday holds). Called with every
 * offset, reset and state load; nothing to do while the clock runs forwards. No other cart is touched. */
void pk_gb_clock_settle(struct mCore* core);
/** That clock now, in seconds since its zero, or -1 for a cart without one. */
int64_t pk_gb_clock_get(struct mCore* core);
/** Sets it (its carry and halt bits cleared). The game's save data isn't touched: the clock is in the bytes after it,
 * which mGBA writes only with the game's next save. Between frames. */
bool pk_gb_clock_set(struct mCore* core, int64_t seconds);
/** RetroArch keeps this clock in a .rtc file beside the save (Gambatte's 8 bytes, or mGBA's 48), so a save brought over
 * has none and started again at zero: the wrong weekday and hour from then on. For a save of [saveSize] bytes with no
 * clock after its data, takes that file's; it's only read. After the reset, before a frame runs. */
bool pk_gb_clock_import(struct mCore* core, const char* savePath, int64_t saveSize);

#endif
