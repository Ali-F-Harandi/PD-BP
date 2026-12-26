#include "pd_uncaught.h"

#include <string.h>

static bool same(const struct pd_uncaught_foe* a, const struct pd_uncaught_foe* b) {
    return a->species == b->species && a->level == b->level && a->maxHp == b->maxHp && a->personality == b->personality;
}

static bool in(const struct pd_uncaught_foe* list, int n, const struct pd_uncaught_foe* f) {
    for (int i = 0; i < n; i++)
        if (same(&list[i], f)) return true;
    return false;
}

int pd_uncaught_sample(struct pd_uncaught* u, bool inBattle, int trainer, const struct pd_uncaught_foe* foes, int count,
                       bool menuUp, int (*caught)(void* ctx, int dex), int (*dexOf)(void* ctx, int species), void* ctx) {
    if (!inBattle) {
        if (u->nowCount) {
            memcpy(u->stale, u->now, sizeof u->stale);
            u->staleCount = u->nowCount;
            u->followed = true;
        }
        u->nowCount = u->samples = 0;
        u->alerted = false;
        return -1;
    }
    u->samples++;
    const bool settled = menuUp || u->samples > PD_UNCAUGHT_FOE_SAMPLES;
    int own[PD_UNCAUGHT_FOES], ownCount = 0;
    for (int i = 0; i < count && i < PD_UNCAUGHT_FOES; i++) {
        if (!settled && (!u->followed || in(u->stale, u->staleCount, &foes[i]))) continue;
        own[ownCount++] = i;
        // Any battle's foes are kept, a trainer's too: they're what the next one's first samples may still hold.
        if (!in(u->now, u->nowCount, &foes[i]) && u->nowCount < PD_UNCAUGHT_FOES) u->now[u->nowCount++] = foes[i];
    }
    if (trainer != 0 || u->alerted) return -1;
    for (int k = 0; k < ownCount; k++) {
        const int i = own[k], dex = dexOf(ctx, foes[i].species);
        if (dex <= 0) continue;
        const int c = caught(ctx, dex);
        if (c < 0) return -1; // the flags aren't read
        if (c == 0) {
            u->alerted = true;
            return i;
        }
    }
    return -1;
}
