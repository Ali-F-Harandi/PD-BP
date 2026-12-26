// UNCAUGHT ALERT (the app's UncaughtAlert.kt, keep in step): says so the moment a wild foe the Pokédex hasn't caught shows
// up, once a battle, in a line alone (FF and the music go on). Fed one sample at a time. Only a battle read as wild does,
// and only where the Pokédex's caught flags are read. As a battle opens its first samples can still hold the battle
// before's foes: until the battle's menu is up, or PD_UNCAUGHT_FOE_SAMPLES samples went by, a foe the last battle had is
// skipped, and every foe is while no battle was followed yet.
#ifndef PD_UNCAUGHT_H
#define PD_UNCAUGHT_H

#include <stdbool.h>
#include <stdint.h>

#define PD_UNCAUGHT_FOE_SAMPLES 4 // NuzlockeTracker.FOE_SAMPLES
#define PD_UNCAUGHT_FOES 4

struct pd_uncaught_foe { int species, level, maxHp; uint32_t personality; };

struct pd_uncaught {
    bool alerted, followed; // followed: a battle was seen through, so [stale] holds its foes
    int samples;
    struct pd_uncaught_foe stale[PD_UNCAUGHT_FOES], now[PD_UNCAUGHT_FOES];
    int staleCount, nowCount;
};

// One sample: [trainer] -1 = the battle's kind isn't read; [foes] the battle's foes the game's tables can name, at a real
// level; [caught] the Pokédex's flag for a national number (-1 = not read), [dexOf] a species' national number. Returns
// the index of the foe to announce, else -1.
int pd_uncaught_sample(struct pd_uncaught* u, bool inBattle, int trainer, const struct pd_uncaught_foe* foes, int count,
                       bool menuUp, int (*caught)(void* ctx, int dex), int (*dexOf)(void* ctx, int species), void* ctx);

#endif
