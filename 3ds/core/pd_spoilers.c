// SPOILERS: see pd_spoilers.h (the app's Spoilers.kt).
#include "pd_spoilers.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_boxes.h"
#include "pd_dex.h"

struct pd_spoilers pd_spoil = { .choice = PD_SPOIL_UNANSWERED };

// Samples in the game before an early save is asked: the field first, not the moment it fades in.
#define ASK_AFTER_SAMPLES 3

static bool bit(const uint8_t* bits, int species) {
    return species > 0 && species < PD_SPOIL_SPECIES && (bits[species / 8] >> (species % 8) & 1);
}

static bool set_bit(uint8_t* bits, int species) {
    if (species <= 0 || species >= PD_SPOIL_SPECIES || bit(bits, species)) return false;
    bits[species / 8] |= (uint8_t) (1 << (species % 8));
    return true;
}

void pd_spoil_reset(void) {
    memset(&pd_spoil, 0, sizeof pd_spoil);
    pd_spoil.choice = PD_SPOIL_UNANSWERED;
}

bool pd_spoil_hiding(void) { return pd_spoil.choice == PD_SPOIL_HIDE; }

bool pd_spoil_mon_shown(int species) { return bit(pd_spoil.shown, species); }

void pd_spoil_reveal_mon(int species) {
    if (set_bit(pd_spoil.shown, species)) pd_spoil.dirty = true;
}

bool pd_spoil_seen_national(const struct pd_game* g, const struct pd_snapshot* s, int national) {
    const bool inDex = national > 0 && pd_dex_seen(s, national);
    if (!pd_spoil_hiding()) return inDex;
    if (inDex) return true;
    const int species = national > 0 ? pd_dex_species(g, national) : 0;
    return bit(pd_spoil.seen, species) || bit(pd_spoil.shown, species);
}

bool pd_spoil_seen(const struct pd_game* g, const struct pd_snapshot* s, int species) {
    const int national = species > 0 ? pd_dex_national(g, species) : 0;
    const bool inDex = national > 0 && pd_dex_seen(s, national);
    if (!pd_spoil_hiding()) return inDex;
    return inDex || bit(pd_spoil.seen, species) || bit(pd_spoil.shown, species);
}

bool pd_spoil_hides(const struct pd_game* g, const struct pd_snapshot* s, int species) {
    return pd_spoil_hiding() && species > 0 && !pd_spoil_seen(g, s, species);
}

bool pd_spoil_hides_national(const struct pd_game* g, const struct pd_snapshot* s, int national) {
    return pd_spoil_hiding() && national > 0 && !pd_spoil_seen_national(g, s, national);
}

int pd_spoil_known_level(int species) {
    return species > 0 && species < PD_SPOIL_SPECIES ? pd_spoil.levels[species] : 0;
}

static bool move_shown(int species, int level, int move) {
    for (int i = 0; i < pd_spoil.moveCount && i < PD_SPOIL_MOVES; i++) {
        const struct pd_spoil_move* m = &pd_spoil.moves[i];
        if (m->species == species && m->level == level && m->move == move) return true;
    }
    return false;
}

bool pd_spoil_move_ahead(int species, int level, int move) {
    if (!pd_spoil_hiding() || move_shown(species, level, move)) return false;
    const int known = pd_spoil_known_level(species);
    if (level == 0) return known == 0;
    return level > (known > 1 ? known : 1);
}

void pd_spoil_reveal_move(int species, int level, int move) {
    if (species <= 0 || move <= 0 || move_shown(species, level, move)) return;
    // Past the list's room the oldest goes: a ring.
    pd_spoil.moves[pd_spoil.moveCount % PD_SPOIL_MOVES] = (struct pd_spoil_move) { (uint16_t) species, (uint16_t) move, (uint8_t) level };
    pd_spoil.moveCount++;
    pd_spoil.dirty = true;
}

static void read_mon(const struct pd_mon* m) {
    if (m->egg || m->species <= 0 || m->species >= PD_SPOIL_SPECIES) return;
    if (set_bit(pd_spoil.seen, m->species)) pd_spoil.dirty = true;
}

static void level_of(const struct pd_mon* m) {
    if (m->egg || m->species <= 0 || m->species >= PD_SPOIL_SPECIES) return;
    const int lv = m->level > 255 ? 255 : m->level;
    if (lv > pd_spoil.levels[m->species]) pd_spoil.levels[m->species] = (uint8_t) lv;
}

// A save just started: no more than one Pokémon to its name (a starter), the Pokédex the same.
static bool early_save(const struct pd_snapshot* s, const struct pd_boxes* boxes) {
    int mons = 0;
    for (int i = 0; i < s->partyCount; i++) mons += !s->party[i].egg;
    if (boxes && boxes->ok)
        for (int b = 0; b < boxes->boxCount && b < PD_MAX_BOXES; b++) mons += boxes->count[b];
    int caught = mons;
    if (s->dexOk) {
        caught = 0;
        for (int n = 1; n <= s->dexCount; n++) caught += pd_dex_caught(s, n);
    }
    return mons <= 1 && caught <= 1;
}

bool pd_spoil_sample(const struct pd_snapshot* s, const struct pd_boxes* boxes) {
    if (!s->valid) return false;
    memset(pd_spoil.levels, 0, sizeof pd_spoil.levels);
    for (int i = 0; i < s->partyCount && i < PD_PARTY_SIZE; i++) {
        read_mon(&s->party[i]);
        level_of(&s->party[i]);
    }
    if (boxes && boxes->ok)
        for (int i = 0; i < PD_BOX_SLOTS; i++)
            if (boxes->has[i]) {
                read_mon(&boxes->mons[i]);
                level_of(&boxes->mons[i]);
            }
    if (s->inBattle) {
        for (int i = 0; i < 4; i++) {
            const int sp = s->battlers[i].species;
            if (sp > 0 && sp < PD_SPOIL_SPECIES && set_bit(pd_spoil.seen, sp)) pd_spoil.dirty = true;
        }
        // The trainer's Pokémon still in their balls aren't seen: only the ones the battle sent out (above).
    }
    if (pd_spoil.choice != PD_SPOIL_UNANSWERED || pd_spoil.asked) return false;
    const bool inGame = !s->inBattle && (s->partyCount > 0 || s->mapsec > 0);
    if (!inGame) {
        pd_spoil.inGameSamples = 0;
        return false;
    }
    if (++pd_spoil.inGameSamples < ASK_AFTER_SAMPLES || !early_save(s, boxes)) return false;
    pd_spoil.asked = pd_spoil.asking = true;
    return true;
}

bool pd_spoil_page_opened(void) {
    if (pd_spoil.choice != PD_SPOIL_UNANSWERED || pd_spoil.asked) return false;
    pd_spoil.asked = pd_spoil.asking = true;
    return true;
}

static size_t put_bits(char* out, size_t cap, size_t at, const char* key, const uint8_t* bits) {
    if (at < cap) at += (size_t) snprintf(out + at, cap - at, "%s", key);
    bool first = true;
    for (int sp = 1; sp < PD_SPOIL_SPECIES && at < cap; sp++)
        if (bit(bits, sp)) {
            at += (size_t) snprintf(out + at, cap - at, first ? " %d" : ",%d", sp);
            first = false;
        }
    if (at < cap) at += (size_t) snprintf(out + at, cap - at, "\n");
    return at;
}

size_t pd_spoil_text(char* out, size_t cap) {
    if (!cap) return 0;
    size_t at = (size_t) snprintf(out, cap, "choice %d\n", pd_spoil.choice);
    at = put_bits(out, cap, at, "seen", pd_spoil.seen);
    at = put_bits(out, cap, at, "shown", pd_spoil.shown);
    const int n = pd_spoil.moveCount < PD_SPOIL_MOVES ? pd_spoil.moveCount : PD_SPOIL_MOVES;
    for (int i = 0; i < n && at < cap; i++) {
        const struct pd_spoil_move* m = &pd_spoil.moves[i];
        at += (size_t) snprintf(out + at, cap - at, "move %d:%d:%d\n", m->species, m->level, m->move);
    }
    return at < cap ? at : cap - 1;
}

static void parse_bits(const char* p, uint8_t* bits) {
    while (*p && *p != '\n') {
        char* end;
        const long v = strtol(p, &end, 10);
        if (end == p) {
            p++;
            continue;
        }
        set_bit(bits, (int) v);
        p = end;
    }
}

void pd_spoil_parse(const char* text) {
    pd_spoil_reset();
    for (const char* line = text; line && *line;) {
        int a, b, c;
        if (sscanf(line, "choice %d", &a) == 1 && a >= PD_SPOIL_UNANSWERED && a <= PD_SPOIL_HIDE) pd_spoil.choice = a;
        else if (!strncmp(line, "seen ", 5)) parse_bits(line + 5, pd_spoil.seen);
        else if (!strncmp(line, "shown ", 6)) parse_bits(line + 6, pd_spoil.shown);
        else if (sscanf(line, "move %d:%d:%d", &a, &b, &c) == 3) pd_spoil_reveal_move(a, b, c);
        const char* nl = strchr(line, '\n');
        line = nl ? nl + 1 : NULL;
    }
    pd_spoil.dirty = false;
}
