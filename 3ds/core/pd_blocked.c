#include "pd_blocked.h"

#include <string.h>

bool pd_blocked_enforced = true;

const struct pd_blocked_game* pd_blocked_sha1(const char* sha1) {
    for (const struct pd_blocked_game* g = pd_blocked_games; pd_blocked_enforced && sha1 && *sha1 && g->title; g++)
        for (int i = 0; i < PD_BLOCKED_ROMS && g->sha1s[i]; i++)
            if (!strcmp(g->sha1s[i], sha1)) return g;
    return NULL;
}

const struct pd_blocked_game* pd_blocked_crc(uint32_t crc32) {
    for (const struct pd_blocked_game* g = pd_blocked_games; pd_blocked_enforced && crc32 && g->title; g++)
        for (int i = 0; i < PD_BLOCKED_ROMS && g->crc32s[i]; i++)
            if (g->crc32s[i] == crc32) return g;
    return NULL;
}
