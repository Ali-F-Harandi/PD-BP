// RetroAchievements, as the host hands them to the companion. The host fills
// this (linux/ra.c); a core only reads it. Shared by the 3DS, the Linux cores
// and the DS presentation so every companion shows the same tab.
#ifndef PD_ACHIEVEMENTS_H
#define PD_ACHIEVEMENTS_H

#include <stdint.h>

#define PD_ACHIEVEMENT_MAX 96

struct pd_achievement {
    uint32_t id;
    uint32_t points;
    int unlocked;
    float percent;          // measured percent, 0..100
    char progress[24];      // "3/10" measured progress, empty when unknown
    char section[32];       // the bucket's label: "LOCKED", "UNLOCKED", a subset
    char title[96];
    char description[192];
};

struct pd_achievements {
    int available;          // the host compiled RetroAchievements in and answered
    int signed_in;
    int offline;            // the last request failed: cached data only
    int loading;            // the game's achievement set is being fetched
    int game_loaded;        // a supported game is running
    int has_set;            // its set has achievements (or the game has none)
    char user[64];
    char game[96];
    char error[160];
    int total, unlocked, points, points_unlocked;
    int count;
    struct pd_achievement rows[PD_ACHIEVEMENT_MAX];
};

#endif
