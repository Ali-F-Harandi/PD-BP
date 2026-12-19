/* DISCORD STATUS: the game being played on the player's Discord profile (Rich Presence). Discord's desktop app listens on
 * a local socket (a named pipe on Windows); this sends it one small message when the game or the place changes. No
 * library, no account, nothing over the network from here. Off by default: everyone on the player's list sees it.
 *
 * Everything is non-blocking and runs on the host's own thread (discord_tick, every loop turn): Discord not running,
 * closing or starting later is fine, it's looked for again every 15 seconds. */
#ifndef POCKET_DISCORD_H
#define POCKET_DISCORD_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/* PokeDaisy's application in Discord's developer portal (not a secret: it's in every message). "" = not registered yet:
 * the setting isn't shown. POCKET_DISCORD_APP_ID in the environment stands in for it in tests. */
#ifndef PD_DISCORD_APP_ID
#define PD_DISCORD_APP_ID ""
#endif

/* This build can show a status at all (it has an application id). */
bool discord_available(void);
/* The setting; off takes the status away at once. */
void discord_enable(bool on);
/* What's playing: the game's name as the companion has it (NULL / "" = only "PokeDaisy", for a game it doesn't name),
 * its place (NULL / "" = none), and when it was opened (seconds since 1970; 0 = in the game list: no status). Cheap:
 * called every frame, sent only when something changed, at most every 5 seconds (Discord drops more). */
void discord_playing(const char *game, const char *place, int64_t since);
/* One step: connects, reads what Discord says, sends what's waiting. [now] in milliseconds, any start. */
void discord_tick(uint32_t now);
void discord_close(void);

/* For tests: the activity message for a game, as it's sent. */
int discord_activity_json(char *out, size_t size, const char *game, const char *place, int64_t since, int pid, unsigned nonce);

#endif
