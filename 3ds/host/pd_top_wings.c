// See pd_top_wings.h.
#include "pd_top_wings.h"

#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "../core/pd_map.h"

#define TOP_W 400
#define EVERY 8 // frames between two looks at what changed

enum { LEFT, RIGHT, TOP, BOTTOM };

static uint32_t mix(uint32_t k, const void* at, size_t n) {
    for (const uint8_t *p = at, *e = p + n; p < e; p++) k = (k ^ *p) * 16777619u;
    return k;
}
#define MIX(v) (k = mix(k, &(v), sizeof(v)))

static void size_of(const struct pd_wings_layout* l, int part, int* w, int* h) {
    *w = part < TOP ? l->sideW : l->barW;
    *h = part < TOP ? l->sideH : l->barH;
}

static uint32_t* picture(const struct pd_top_wings* w, int part) {
    uint32_t* at = w->px;
    for (int i = 0; i < part; i++) {
        int pw, ph;
        size_of(&w->layout, i, &pw, &ph);
        at += pw * ph;
    }
    return at;
}

void pd_top_wings_start(struct pd_top_wings* w, int gameW, int gameH) {
    memset(w, 0, sizeof *w);
    w->fits = pd_wings_layout_3ds(gameW, gameH, &w->layout);
}

void pd_top_wings_end(struct pd_top_wings* w) {
    free(w->px);
    memset(w, 0, sizeof *w);
}

void pd_top_wings_stale(struct pd_top_wings* w) {
    w->drawn = false;
}

static uint32_t mix_battler(uint32_t k, const struct pd_battle_mon* m, bool moves) {
    MIX(m->species);
    MIX(m->hp);
    MIX(m->maxHp);
    MIX(m->level);
    MIX(m->status);
    MIX(m->type1);
    MIX(m->type2);
    if (moves) {
        MIX(m->moves);
        MIX(m->pp);
    }
    return k;
}

static uint32_t key_of(int part, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_wings_info* info) {
    uint32_t k = 2166136261u;
    MIX(s->valid);
    if (part == LEFT) {
        MIX(s->partyCount);
        for (int i = 0; i < s->partyCount && i < PD_PARTY_SIZE; i++) {
            const struct pd_mon* m = &s->party[i];
            MIX(m->species);
            MIX(m->hp);
            MIX(m->maxHp);
            MIX(m->level);
            MIX(m->status);
            MIX(m->shiny);
            k = mix(k, m->nickname, strlen(m->nickname));
        }
        return k;
    }
    MIX(s->inBattle);
    MIX(s->mapsec);
    if (part != TOP && s->inBattle) {
        MIX(s->isTrainer);
        k = mix_battler(k, &s->battlers[PD_POS_OPPONENT_LEFT], false);
        return mix_battler(k, &s->battlers[PD_POS_PLAYER_LEFT], true);
    }
    if (part == TOP) {
        const long minute = (long) (time(NULL) / 60);
        MIX(minute);
        return MIX(s->flags); // the next boss
    }
    // The area's kinds go by the map and the hour; the dex says which are caught.
    MIX(s->mapGroup);
    MIX(s->mapNum);
    MIX(s->hour);
    MIX(s->gbTimeOfDay);
    MIX(s->pcTimeOfDay);
    MIX(s->dexCaught);
    if (part == BOTTOM) {
        MIX(s->flags); // the badges
        return MIX(s->money);
    }
    MIX(s->dexSeen);
    const struct pd_pocket_items* balls = &s->bag[PD_POCKET_BALLS];
    MIX(s->bagOk);
    k = mix(k, balls->items, sizeof balls->items[0] * (size_t) (balls->count > 0 && balls->count <= PD_POCKET_SLOTS ? balls->count : 0));
    MIX(info->repelSteps);
    MIX(info->huntCount);
    int page = -1, tx = 0, ty = 0; // the tile the minimap shows, not every step
    if (pd_map_player_tile(g, s, &page, &tx, &ty)) {
        MIX(page);
        MIX(tx);
        MIX(ty);
    }
    return k;
}

static void draw(struct pd_top_wings* w, int part, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_wings_info* info) {
    struct pd_canvas c;
    int pw, ph;
    size_of(&w->layout, part, &pw, &ph);
    if (!pw || !ph) return;
    pd_canvas_init(&c, pw, ph, picture(w, part));
    if (part == LEFT) pd_wings_party(&c, g, s, NULL);
    else if (part == RIGHT && s->inBattle) pd_wings_battle(&c, g, s, NULL);
    else if (part == RIGHT) pd_wings_field(&c, g, s, info, NULL);
    else if (part == TOP) pd_wings_top(&c, g, s, time(NULL));
    else pd_wings_bottom(&c, g, s);
    w->serial++;
}

bool pd_top_wings_tick(struct pd_top_wings* w, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_wings_info* info) {
    if (!w->fits) return false;
    if (!w->px) {
        const struct pd_wings_layout* l = &w->layout;
        w->px = malloc(sizeof(uint32_t) * 2 * (size_t) (l->sideW * l->sideH + l->barW * l->barH));
        w->drawn = false;
        if (!w->px) return w->fits = false;
    }
    if (!w->drawn) {
        for (int i = 0; i < 4; i++) {
            w->key[i] = key_of(i, g, s, info);
            draw(w, i, g, s, info);
        }
        w->drawn = true;
        return true;
    }
    // Each picture has a frame of its own in every eight.
    const int part = (int) (w->tick++ % EVERY);
    if (part & 1) return true;
    const uint32_t key = key_of(part / 2, g, s, info);
    if (key != w->key[part / 2]) {
        w->key[part / 2] = key;
        draw(w, part / 2, g, s, info);
    }
    return true;
}

void pd_top_wings_put(const struct pd_top_wings* w, uint32_t* overlay, uint32_t clear, bool behind) {
    if (!w->px || !w->drawn) return;
    const struct pd_wings_layout* l = &w->layout;
    const int at[4][2] = { { l->leftX, l->sideY }, { l->rightX, l->sideY }, { l->barX, l->topY }, { l->barX, l->bottomY } };
    for (int part = 0; part < 4; part++) {
        int pw, ph;
        size_of(l, part, &pw, &ph);
        const uint32_t* from = picture(w, part);
        for (int y = 0; y < ph; y++, from += pw) {
            uint32_t* to = overlay + (at[part][1] + y) * TOP_W + at[part][0];
            // What's past the window's stepped corners was left black.
            int x0 = 0, x1 = pw;
            if (y < 4 || y >= ph - 4) {
                while (x0 < 4 && !from[x0]) x0++;
                while (x1 > pw - 4 && !from[x1 - 1]) x1--;
            }
            if (!behind) memcpy(to + x0, from + x0, sizeof(uint32_t) * (size_t) (x1 - x0));
            else
                for (int x = x0; x < x1; x++)
                    if (to[x] == clear) to[x] = 0xFF000000u | ((from[x] >> 1 & 0x7F7F7F) + (from[x] >> 3 & 0x1F1F1F));
        }
    }
}
