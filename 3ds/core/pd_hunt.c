// SHINY HUNT: see pd_hunt.h (the app's HuntLog.kt / ShinyHunts.kt).
#include "pd_hunt.h"

#include <limits.h>
#include <stdarg.h>
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_tables.h"

struct pd_hunts pd_hunts = { .gameOdds = 8192 };

const int PD_HUNT_ODDS[PD_HUNT_ODDS_CHOICES] = { 0, 8192, 4096, 2731, 1638, 1365, 1024, 512 };

// A RESETS battle's reads before its foe is the try (about a second each): the first can be stale.
#define SETTLE_SAMPLES 2
// Samples after a battle in which a new party member is taken as caught there.
#define JUST_CAUGHT_SAMPLES 20
// Sample gaps longer than this (a pause, the menu) don't count as hunting time.
#define MAX_GAP_MS 5000

static const char* const METHOD_NAMES[PD_HUNT_METHODS] = { "ENCOUNTERS", "RESETS", "EGGS", "BY_HAND" };
static const char* const STATUS_NAMES[3] = { "ACTIVE", "ON_HOLD", "FOUND" };

void pd_hunts_reset(void) {
    const int odds = pd_hunts.gameOdds > 0 ? pd_hunts.gameOdds : 8192;
    memset(&pd_hunts, 0, sizeof pd_hunts);
    pd_hunts.gameOdds = odds;
    // A game starting (a launch, RESTART GAME) is a reset too: its first Pokémon is a try.
    pd_hunt_counter_restart(&pd_hunts.counter);
    pd_hunt_counter_reset(&pd_hunts.counter);
}

struct pd_hunt* pd_hunt_active(void) {
    for (int i = 0; i < pd_hunts.count; i++)
        if (pd_hunts.hunts[i].status == PD_HUNT_ACTIVE) return &pd_hunts.hunts[i];
    return NULL;
}

struct pd_hunt* pd_hunt_find(int64_t id) {
    for (int i = 0; i < pd_hunts.count; i++)
        if (pd_hunts.hunts[i].id == id) return &pd_hunts.hunts[i];
    return NULL;
}

int pd_hunt_odds_of(const struct pd_hunt* h) {
    return h && h->odds > 0 ? h->odds : pd_hunts.gameOdds > 0 ? pd_hunts.gameOdds : 8192;
}

void pd_hunt_changed(void) { pd_hunts.dirty = true; }

static void others_on_hold(const struct pd_hunt* keep) {
    for (int i = 0; i < pd_hunts.count; i++)
        if (&pd_hunts.hunts[i] != keep && pd_hunts.hunts[i].status == PD_HUNT_ACTIVE) pd_hunts.hunts[i].status = PD_HUNT_ON_HOLD;
}

static void copy_name(char* out, const char* name) {
    snprintf(out, PD_HUNT_NAME, "%s", name ? name : "");
    for (char* p = out; *p; p++)
        if (*p == '\t' || *p == '\n' || *p == '\r') *p = ' ';
}

struct pd_hunt* pd_hunt_new(int method, int target, const char* targetName, int odds, int64_t nowMs) {
    others_on_hold(NULL);
    if (pd_hunts.count == PD_HUNTS_MAX) {
        // Full: the oldest found hunt goes, else the oldest of all.
        int drop = PD_HUNTS_MAX - 1;
        for (int i = PD_HUNTS_MAX - 1; i >= 0; i--)
            if (pd_hunts.hunts[i].status == PD_HUNT_FOUND) {
                drop = i;
                break;
            }
        memmove(&pd_hunts.hunts[drop], &pd_hunts.hunts[drop + 1], sizeof(struct pd_hunt) * (size_t) (pd_hunts.count - drop - 1));
        pd_hunts.count--;
    }
    memmove(&pd_hunts.hunts[1], &pd_hunts.hunts[0], sizeof(struct pd_hunt) * (size_t) pd_hunts.count);
    pd_hunts.count++;
    struct pd_hunt* h = &pd_hunts.hunts[0];
    memset(h, 0, sizeof *h);
    h->id = nowMs;
    h->method = method >= 0 && method < PD_HUNT_METHODS ? method : PD_HUNT_ENCOUNTERS;
    h->target = target > 0 ? target : 0;
    copy_name(h->targetName, h->target ? targetName : "");
    h->odds = odds > 0 ? odds : 0;
    h->status = PD_HUNT_ACTIVE;
    h->step = 1;
    pd_hunt_counter_restart(&pd_hunts.counter);
    pd_hunts.dirty = true;
    return h;
}

void pd_hunt_add(int n) {
    struct pd_hunt* h = pd_hunt_active();
    if (!h) return;
    h->count = h->count + n < 0 ? 0 : h->count + n;
    pd_hunts.dirty = true;
}

void pd_hunt_hold(struct pd_hunt* h) {
    if (!h) return;
    h->status = PD_HUNT_ON_HOLD;
    pd_hunts.dirty = true;
}

void pd_hunt_resume(struct pd_hunt* h) {
    if (!h) return;
    others_on_hold(h);
    h->status = PD_HUNT_ACTIVE;
    h->hasFound = false;
    h->ended = 0;
    pd_hunt_counter_restart(&pd_hunts.counter);
    pd_hunts.dirty = true;
}

void pd_hunt_mark_found(struct pd_hunt* h, int species, const char* name, int64_t nowMs) {
    if (!h) return;
    h->status = PD_HUNT_FOUND;
    h->hasFound = true;
    h->found = (struct pd_hunt_shiny) { .species = species, .count = h->count, .at = nowMs };
    copy_name(h->found.name, name);
    h->ended = nowMs;
    pd_hunts.dirty = true;
}

void pd_hunt_delete(int64_t id) {
    for (int i = 0; i < pd_hunts.count; i++)
        if (pd_hunts.hunts[i].id == id) {
            memmove(&pd_hunts.hunts[i], &pd_hunts.hunts[i + 1], sizeof(struct pd_hunt) * (size_t) (pd_hunts.count - i - 1));
            pd_hunts.count--;
            pd_hunts.dirty = true;
            return;
        }
}

double pd_hunt_chance_by(int count, int odds) {
    return odds <= 1 ? 1.0 : 1.0 - pow(1.0 - 1.0 / odds, count);
}

int pd_hunt_count_for(double chance, int odds) {
    return odds <= 1 ? 1 : (int) ceil(log(1.0 - chance) / log(1.0 - 1.0 / odds));
}

// --- the counter (HuntCounter) ---

static int judge(struct pd_hunt_counter* c, const struct pd_hunt_mon* mon) {
    c->havePending = false;
    c->foeReads = 0;
    if (!c->armed) return 0;
    c->armed = false;
    const bool same = mon->key != 0 && mon->key == c->lastRoll;
    c->lastRoll = mon->key;
    return same ? 0 : 1;
}

int pd_hunt_counter_reset(struct pd_hunt_counter* c) {
    const struct pd_hunt_mon pending = c->pending;
    const int add = c->havePending ? judge(c, &pending) : 0;
    c->battleCounted = c->battleShinyReported = false;
    c->sinceBattle = INT_MAX;
    // Who was in the party before this load, but the try itself: read again after it, they're the save's own.
    if (c->partyKnown && c->partyCount > 0) {
        c->beforeCount = 0;
        for (int i = 0; i < c->partyCount; i++)
            if (c->partyKeys[i] != c->lastRoll) c->beforeKeys[c->beforeCount++] = c->partyKeys[i];
    }
    c->partyKnown = false;
    c->armed = true;
    return add;
}

void pd_hunt_counter_restart(struct pd_hunt_counter* c) {
    c->havePending = false;
    c->foeReads = 0;
    pd_hunt_counter_reset(c);
    c->armed = false;
    c->lastRoll = 0;
}

struct pd_hunt_step pd_hunt_counter_sample(struct pd_hunt_counter* c, int method, bool inBattle, bool wild,
                                           const struct pd_hunt_mon* foes, int foeCount,
                                           const struct pd_hunt_mon* party, int partyCount) {
    struct pd_hunt_step step = {0};
    // RESETS: the first Pokémon after a load is the try; the same one as last time isn't a new one.
#define ROLLED(mon)                                                  \
    do {                                                             \
        if (method == PD_HUNT_RESETS && c->armed) {                  \
            if (judge(c, (mon)) == 1) step.add++;                    \
            else step.repeat = true;                                 \
        }                                                            \
    } while (0)
    if (inBattle) {
        c->sinceBattle = 0;
        if (wild && foeCount > 0) {
            if (!c->battleCounted) {
                c->battleCounted = true;
                if (method == PD_HUNT_ENCOUNTERS) step.add += foeCount;
            }
            // A battle's first read can still be the battle before's foe (a loaded state's): the try is the foe once settled.
            if (method == PD_HUNT_RESETS && c->armed) {
                c->pending = foes[0];
                c->havePending = true;
                if (++c->foeReads >= SETTLE_SAMPLES) ROLLED(&foes[0]);
            }
            if (!c->battleShinyReported)
                for (int i = 0; i < foeCount; i++)
                    if (foes[i].shiny) {
                        step.shiny = foes[i];
                        c->battleShinyReported = true;
                        break;
                    }
        }
    } else {
        // A battle over before its try settled: its last read.
        if (c->havePending) {
            const struct pd_hunt_mon pending = c->pending;
            ROLLED(&pending);
            c->havePending = false;
        }
        c->battleCounted = c->battleShinyReported = false;
        if (c->sinceBattle < INT_MAX) c->sinceBattle++;
    }
    // RESETS, back before the gift: no party at all is a real reading then, so the Pokémon that joins next is the try.
    if (!inBattle && partyCount == 0 && c->armed) {
        c->partyKnown = true;
        c->partyCount = 0;
    }
    // The party: hatches and new members. Read only out of battle (a battle's party is the battle's order).
    bool keyed = partyCount > 0;
    for (int i = 0; i < partyCount; i++) keyed = keyed && party[i].key != 0;
    if (!inBattle && keyed) {
        if (c->partyKnown) {
            // The save's own party, read after none on the title screen: not one of them is the gift (HuntCounter).
            const bool fromNone = c->partyCount == 0;
            bool loaded = fromNone && partyCount > 1;
            for (int k = 0; fromNone && k < c->beforeCount; k++) loaded = loaded || c->beforeKeys[k] == party[0].key;
            for (int i = 0; i < partyCount; i++) {
                const struct pd_hunt_mon* mon = &party[i];
                int was = -1;
                for (int k = 0; k < c->partyCount; k++)
                    if (c->partyKeys[k] == mon->key) was = k;
                const bool hatched = was >= 0 && c->partyEggs[was] && !mon->egg;
                // A gift or a starter: only a RESETS hunt looks (else a shiny taken out of the PC would count).
                const bool joined = method == PD_HUNT_RESETS && was < 0 && !mon->egg && !loaded &&
                                    (c->sinceBattle > JUST_CAUGHT_SAMPLES || fromNone);
                if (hatched && method == PD_HUNT_EGGS) step.add++;
                if (joined) ROLLED(mon);
                if ((hatched || (joined && !step.repeat)) && mon->shiny && !step.shiny.species) step.shiny = *mon;
            }
        }
        c->partyKnown = true;
        c->partyCount = partyCount > PD_PARTY_SIZE ? PD_PARTY_SIZE : partyCount;
        for (int i = 0; i < c->partyCount; i++) {
            c->partyKeys[i] = party[i].key;
            c->partyEggs[i] = party[i].egg;
        }
    }
#undef ROLLED
    return step;
}

// --- the game's samples ---

static uint32_t mix(uint32_t h, uint32_t v) { return (h ^ v) * 16777619u; }

int pd_hunt_foes(const struct pd_snapshot* s, struct pd_hunt_mon out[2]) {
    if (!s->inBattle || s->isTrainer) return 0;
    int n = 0;
    const int positions[2] = { PD_POS_OPPONENT_LEFT, 3 }; // 3: the right foe of a double battle
    for (int p = 0; p < 2; p++) {
        const struct pd_battle_mon* b = &s->battlers[positions[p]];
        if (b->species <= 0) continue;
        uint32_t key = 0;
        // The foe's party record has its personality (the wild foe's party in the games that read it).
        for (int i = 0; i < s->foeCount && !key; i++)
            if (s->foes[i].species == b->species && (p == 0 ? i == (s->foeActive >= 0 ? s->foeActive : 0) : i != s->foeActive))
                key = s->foes[i].personality;
        if (!key) { // else what's read of it: a new roll differs in its stats almost always
            key = 2166136261u;
            key = mix(key, (uint32_t) b->species);
            key = mix(key, (uint32_t) b->level);
            key = mix(key, (uint32_t) b->maxHp);
            for (int k = 0; k < 5; k++) key = mix(key, (uint32_t) b->stats[k]);
            for (int k = 0; k < 6; k++) key = mix(key, (uint32_t) b->ivs[k]);
            if (!key) key = 1;
        }
        out[n++] = (struct pd_hunt_mon) { b->species, key, false, b->shiny };
    }
    return n;
}

int pd_hunt_party(const struct pd_snapshot* s, struct pd_hunt_mon out[PD_PARTY_SIZE]) {
    int n = 0;
    for (int i = 0; i < s->partyCount && i < PD_PARTY_SIZE; i++) {
        const struct pd_mon* m = &s->party[i];
        out[n++] = (struct pd_hunt_mon) { m->species, m->personality, m->egg, m->shiny && !m->egg };
    }
    return n;
}

struct pd_hunt_found pd_hunt_sample(const struct pd_game* g, const struct pd_snapshot* s, bool reads, int64_t nowMs) {
    struct pd_hunt_found found = {0};
    if (!s->inBattle) pd_hunts.shinyBattle = false;
    struct pd_hunt* h = pd_hunt_active();
    if (!h || !s->valid) {
        pd_hunts.lastSampleMs = 0;
        return found;
    }
    int64_t gap = pd_hunts.lastSampleMs ? nowMs - pd_hunts.lastSampleMs : 0;
    if (gap < 0) gap = 0;
    if (gap > MAX_GAP_MS) gap = MAX_GAP_MS;
    pd_hunts.lastSampleMs = nowMs;
    // The game reset itself (its own A + B + START + SELECT): its frame counter starts over, as after a state load (a
    // battle try still waiting is judged as it goes). Samples aren't in step with frames: 120 frames back isn't one.
    const uint32_t before = pd_hunts.lastFrames, frames = s->frame;
    const int settled = before && frames && (int64_t) frames + 120 < (int64_t) before ? pd_hunt_counter_reset(&pd_hunts.counter) : 0;
    pd_hunts.lastFrames = frames;
    if (settled > 0) {
        h->count += settled;
        pd_hunts.dirty = true;
    }
    struct pd_hunt_step step = {0};
    if (reads) {
        struct pd_hunt_mon foes[2], party[PD_PARTY_SIZE];
        const int nf = pd_hunt_foes(s, foes), np = pd_hunt_party(s, party);
        step = pd_hunt_counter_sample(&pd_hunts.counter, h->method, s->inBattle, !s->isTrainer, foes, nf, party, np);
    }
    h->playMs += gap;
    if (gap) pd_hunts.dirty = true;
    if (step.add) {
        h->count += step.add;
        pd_hunts.dirty = true;
    }
    if (step.shiny.species) {
        pd_hunts.holdUntilMs = nowMs + PD_HUNT_HOLD_MS;
        if (s->inBattle) pd_hunts.shinyBattle = true;
        struct pd_hunt_shiny met = { .species = step.shiny.species, .count = h->count, .at = nowMs };
        char name[48];
        copy_name(met.name, pd_species_name(g, step.shiny.species, name, sizeof name));
        found = (struct pd_hunt_found) { true, false, false, step.shiny.species, h->count };
        if (!h->target || h->target == step.shiny.species) {
            h->hasFound = true;
            h->found = met;
            h->status = PD_HUNT_FOUND;
            h->ended = nowMs;
        } else {
            found.phase = true;
            if (h->phaseCount == PD_HUNT_PHASES) {
                memmove(&h->phases[0], &h->phases[1], sizeof(h->phases[0]) * (PD_HUNT_PHASES - 1));
                h->phaseCount--;
            }
            h->phases[h->phaseCount++] = met;
        }
        pd_hunts.dirty = true;
    } else if (step.repeat) {
        found = (struct pd_hunt_found) { true, false, true, s->inBattle ? s->battlers[PD_POS_OPPONENT_LEFT].species
                                                           : s->partyCount ? s->party[s->partyCount - 1].species : 0, h->count };
    }
    return found;
}

void pd_hunt_state_loaded(void) {
    // A battle try the load cut short (its foe not settled yet) counts now.
    const int settled = pd_hunt_counter_reset(&pd_hunts.counter);
    struct pd_hunt* h = pd_hunt_active();
    if (h && settled > 0) {
        h->count += settled;
        pd_hunts.dirty = true;
    }
    pd_hunts.lastFrames = 0;
    pd_hunts.shinyBattle = false;
}

void pd_hunt_shiny_shown(bool inBattle, int64_t nowMs) {
    pd_hunts.holdUntilMs = nowMs + PD_HUNT_HOLD_MS;
    if (inBattle) pd_hunts.shinyBattle = true;
}

bool pd_hunt_load_held(int64_t nowMs) { return pd_hunts.shinyBattle || nowMs < pd_hunts.holdUntilMs; }

// --- the file ---

static size_t put(char* out, size_t cap, size_t at, const char* fmt, ...) {
    if (at >= cap) return at;
    va_list ap;
    va_start(ap, fmt);
    const int n = vsnprintf(out + at, cap - at, fmt, ap);
    va_end(ap);
    return n < 0 ? at : at + (size_t) n;
}

static size_t put_shiny(char* out, size_t cap, size_t at, const char* kind, const struct pd_hunt_shiny* m) {
    return put(out, cap, at, "%s\t%d\t%s\t%d\t%lld\n", kind, m->species, m->name, m->count, (long long) m->at);
}

size_t pd_hunt_text(char* out, size_t cap) {
    if (!cap) return 0;
    size_t at = put(out, cap, 0, "v1\n");
    for (int i = 0; i < pd_hunts.count; i++) {
        const struct pd_hunt* h = &pd_hunts.hunts[i];
        at = put(out, cap, at, "hunt\t%lld\t%s\t%d\t%s\t%d\t%d\t%lld\t%s\t%lld\t%d\n", (long long) h->id, METHOD_NAMES[h->method],
                 h->target, h->targetName, h->count, h->odds, (long long) h->playMs, STATUS_NAMES[h->status], (long long) h->ended,
                 h->step);
        for (int k = 0; k < h->phaseCount; k++) at = put_shiny(out, cap, at, "phase", &h->phases[k]);
        if (h->hasFound) at = put_shiny(out, cap, at, "found", &h->found);
    }
    return at < cap ? at : cap - 1;
}

// A line's tab-separated fields, in place (at most [max]).
static int fields(char* line, char** f, int max) {
    int n = 0;
    f[n++] = line;
    for (char* p = line; *p && n < max; p++)
        if (*p == '\t') {
            *p = 0;
            f[n++] = p + 1;
        }
    return n;
}

static int name_index(const char* const* names, int count, const char* s) {
    for (int i = 0; i < count; i++)
        if (!strcmp(names[i], s)) return i;
    return -1;
}

static bool shiny_of(char** f, int n, struct pd_hunt_shiny* out) {
    if (n < 5) return false;
    out->species = atoi(f[1]);
    copy_name(out->name, f[2]);
    out->count = atoi(f[3]);
    out->at = strtoll(f[4], NULL, 10);
    return true;
}

void pd_hunt_parse(const char* text) {
    pd_hunts_reset();
    static char line[512];
    bool active = false;
    for (const char* p = text; p && *p;) {
        const char* nl = strchr(p, '\n');
        size_t len = nl ? (size_t) (nl - p) : strlen(p);
        if (len >= sizeof line) len = sizeof line - 1;
        memcpy(line, p, len);
        line[len] = 0;
        p = nl ? nl + 1 : NULL;
        char* f[12];
        const int n = fields(line, f, 12);
        if (!strcmp(f[0], "hunt") && n >= 10 && pd_hunts.count < PD_HUNTS_MAX) {
            const int method = name_index(METHOD_NAMES, PD_HUNT_METHODS, f[2]), status = name_index(STATUS_NAMES, 3, f[8]);
            if (method < 0 || status < 0) continue;
            struct pd_hunt* h = &pd_hunts.hunts[pd_hunts.count++];
            memset(h, 0, sizeof *h);
            h->id = strtoll(f[1], NULL, 10);
            h->method = method;
            h->target = atoi(f[3]);
            copy_name(h->targetName, f[4]);
            h->count = atoi(f[5]) < 0 ? 0 : atoi(f[5]);
            h->odds = atoi(f[6]) < 0 ? 0 : atoi(f[6]);
            h->playMs = strtoll(f[7], NULL, 10) < 0 ? 0 : strtoll(f[7], NULL, 10);
            // One active at most: the first wins.
            h->status = status == PD_HUNT_ACTIVE && active ? PD_HUNT_ON_HOLD : status;
            active = active || h->status == PD_HUNT_ACTIVE;
            h->ended = strtoll(f[9], NULL, 10);
            // A hunt kept before STEP counts one at a time.
            h->step = n > 10 && atoi(f[10]) >= 1 && atoi(f[10]) <= 6 ? atoi(f[10]) : 1;
        } else if (!strcmp(f[0], "phase") && pd_hunts.count) {
            struct pd_hunt* h = &pd_hunts.hunts[pd_hunts.count - 1];
            struct pd_hunt_shiny m;
            if (shiny_of(f, n, &m)) {
                if (h->phaseCount == PD_HUNT_PHASES) {
                    memmove(&h->phases[0], &h->phases[1], sizeof(h->phases[0]) * (PD_HUNT_PHASES - 1));
                    h->phaseCount--;
                }
                h->phases[h->phaseCount++] = m;
            }
        } else if (!strcmp(f[0], "found") && pd_hunts.count) {
            struct pd_hunt* h = &pd_hunts.hunts[pd_hunts.count - 1];
            h->hasFound = shiny_of(f, n, &h->found);
        }
    }
    pd_hunts.dirty = false;
}
