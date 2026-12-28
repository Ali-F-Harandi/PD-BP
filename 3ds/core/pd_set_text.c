// SETS AS TEXT AND CHECK: pd_set_text.h.
#include "pd_set_text.h"

#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_ds_save.h"
#include "pd_set_names_gen.h"
#include "pd_tr.h"

#define HIDDEN_POWER 237
#define EV_FULL 252

// What each generation's Pokémon have (the app's SaveTraits).
static bool has_dvs(const struct pd_set_mon* m) { return m->gen <= 2; }
static bool one_special(const struct pd_set_mon* m) { return m->gen == 1; }
static bool has_nature(const struct pd_set_mon* m) { return m->gen >= 3; } // and an ability, and where it was met
static bool has_item(const struct pd_set_mon* m) { return m->gen >= 2; }   // and a gender, shininess, friendship
static bool both_genders(const struct pd_set_mon* m) { return m->genderRatio > 0 && m->genderRatio < 254; }
static int iv_max(const struct pd_set_mon* m) { return has_dvs(m) ? 15 : 31; }
static int ev_max(const struct pd_set_mon* m) { return has_dvs(m) ? 0xFFFF : 255; }
static int ev_total(const struct pd_set_mon* m) { return has_dvs(m) ? 0 : 510; }

// --- names (SetNames): English ones, whatever language the cart is in ---

static const char* const NATURES[25] = {
    "Hardy", "Lonely", "Brave", "Adamant", "Naughty", "Bold", "Docile", "Relaxed", "Impish", "Lax", "Timid", "Hasty", "Serious",
    "Jolly", "Naive", "Modest", "Mild", "Quiet", "Bashful", "Rash", "Calm", "Gentle", "Sassy", "Careful", "Quirky",
};
static const char* const HP_TYPES[16] = {
    "Fighting", "Flying", "Poison", "Ground", "Rock", "Bug", "Ghost", "Steel",
    "Fire", "Water", "Grass", "Electric", "Psychic", "Ice", "Dragon", "Dark",
};
// Names that changed after the older games: what the text writes, by the older one's key.
static const char* const RENAMED[][2] = {
    { "faintattack", "Feint Attack" }, { "smellingsalt", "Smelling Salts" }, { "hijumpkick", "High Jump Kick" },
    { "vicegrip", "Vise Grip" }, { "stick", "Leek" },
};
// Forms a set's text names after the species, by the form's number in the record.
static const struct { int species; const char* names[6]; } FORMS[] = {
    { 386, { "", "Attack", "Defense", "Speed" } }, { 413, { "", "Sandy", "Trash" } },
    { 479, { "", "Heat", "Wash", "Frost", "Fan", "Mow" } }, { 487, { "", "Origin" } }, { 492, { "", "Sky" } },
    { 550, { "", "Blue-Striped" } }, { 641, { "", "Therian" } }, { 642, { "", "Therian" } }, { 645, { "", "Therian" } },
    { 646, { "", "White", "Black" } }, { 647, { "", "Resolute" } }, { 678, { "", "F" } },
    { 710, { "", "Small", "Large", "Super" } }, { 711, { "", "Small", "Large", "Super" } }, { 720, { "", "Unbound" } },
};

// A name as it's compared: letters and digits only, small, a gender sign its letter, an accented e plain.
static char* key(const char* name, char* out, size_t len) {
    size_t n = 0;
    for (const unsigned char* p = (const unsigned char*) name; *p && n + 5 < len;) {
        if (*p < 0x80) {
            if (*p >= 'A' && *p <= 'Z') out[n++] = (char) (*p + 32);
            else if ((*p >= 'a' && *p <= 'z') || (*p >= '0' && *p <= '9')) out[n++] = (char) *p;
            p++;
            continue;
        }
        int size = *p >= 0xF0 ? 4 : *p >= 0xE0 ? 3 : 2;
        for (int i = 1; i < size; i++) if ((p[i] & 0xC0) != 0x80) size = i; // cut short
        if (size == 3 && p[0] == 0xE2) { // signs and quotes: only the gender signs count
            if (p[1] == 0x99 && p[2] == 0x80) out[n++] = 'f';
            else if (p[1] == 0x99 && p[2] == 0x82) out[n++] = 'm';
        } else if (size == 2 && p[0] == 0xC3) {
            unsigned c = p[1] >= 0x80 && p[1] <= 0x9E && p[1] != 0x97 ? p[1] + 0x20u : p[1];
            if (c == 0xA9 || c == 0xA8) out[n++] = 'e';
            else out[n++] = (char) 0xC3, out[n++] = (char) c;
        } else if (size > 1 && p[0] != 0xC2) {
            for (int i = 0; i < size; i++) out[n++] = (char) p[i];
        }
        p += size;
    }
    out[n] = 0;
    return out;
}

static const char* renamed(const char* k) {
    for (size_t i = 0; i < sizeof RENAMED / sizeof *RENAMED; i++) if (!strcmp(k, RENAMED[i][0])) return RENAMED[i][1];
    return NULL;
}

// The key two spellings of one thing share ("Hi Jump Kick", "High Jump Kick").
static char* same_key(const char* name, char* out, size_t len) {
    const char* now = renamed(key(name, out, len));
    return now ? key(now, out, len) : out;
}

static bool same_as(const char* text, const char* own, const char* written) {
    char a[96], b[96];
    same_key(text, a, sizeof a);
    return a[0] && ((own && own[0] && !strcmp(a, same_key(own, b, sizeof b))) || (written && written[0] && !strcmp(a, same_key(written, b, sizeof b))));
}

// An all-caps name as the text writes it; one with small letters stays as it is. Then today's name for it.
static const char* english(const char* own, const char* name, char* out, size_t len) {
    char k[96];
    if (name) snprintf(out, len, "%s", name);
    else {
        snprintf(out, len, "%s", own);
        bool small = false, start = true;
        for (const unsigned char* p = (const unsigned char*) own; *p; p++)
            small |= (*p >= 'a' && *p <= 'z') || (*p == 0xC3 && p[1] >= 0x9F);
        for (unsigned char* p = (unsigned char*) out; !small && *p; p++) {
            if (!start && *p >= 'A' && *p <= 'Z') *p += 32;
            else if (!start && *p == 0xC3 && p[1] >= 0x80 && p[1] <= 0x9E && p[1] != 0x97) p[1] += 0x20;
            if (*p < 0x80) start = !((*p >= 'a' && *p <= 'z') || (*p >= 'A' && *p <= 'Z') || (*p >= '0' && *p <= '9')) && *p != '\'';
            else if (*p >= 0xC3) start = false;
        }
    }
    const char* now = renamed(key(out, k, sizeof k));
    if (now) snprintf(out, len, "%s", now);
    return out;
}

static const char* species_text(const struct pd_set_mon* m, char* out, size_t len) {
    const int later = m->species - PD_SET_LATER_FROM; // (Gen 8 has none of them, nor of Gen 5's)
    const char* n = m->species > 0 && m->species <= (m->gen == 8 ? 493 : 649) ? pd_ds_save_species_name(m->species)
                  : m->gen < 8 && later > 0 && later < PD_SET_LATER_SPECIES ? pd_set_later_species[later] : NULL;
    const char* sign = n ? strstr(n, "\xE2\x99") : NULL;
    if (sign) snprintf(out, len, "%.*s%s", (int) (sign - n), n, (unsigned char) sign[2] == 0x80 ? "-F" : "-M");
    else english(m->speciesOwn, n && n[0] ? n : NULL, out, len);
    return out;
}

static const char* form_text(const struct pd_set_mon* m) {
    for (size_t i = 0; m->gen >= 4 && i < sizeof FORMS / sizeof *FORMS; i++)
        if (FORMS[i].species == m->species && !(m->gen == 8 && m->species > 493) && m->form > 0 && m->form < 6) return FORMS[i].names[m->form] ? FORMS[i].names[m->form] : "";
    return "";
}

static bool is_species(const struct pd_set_mon* m, const char* text) {
    char n[PD_SET_NAME];
    return same_as(text, m->speciesOwn, species_text(m, n, sizeof n));
}

static const char* move_text(int move, const char* own, char* out, size_t len) {
    return english(own, move > 0 && move < PD_SET_MOVES ? pd_set_move_names[move] : NULL, out, len);
}

static const char* item_text(int gen, int item, const char* own, bool mail, char* out, size_t len) {
    const char* n = NULL;
    if (gen == 3 && item > 0 && item < PD_SET_ITEMS_GEN3) n = pd_set_item_names_gen3[item];
    // Gen 5 wrote new mail over the older games' numbers.
    if (gen >= 4 && !(gen == 4 && mail) && item > 0 && item < PD_SET_ITEMS_DS) n = pd_set_item_names_ds[item];
    return english(own, n, out, len);
}

static const char* ability_text(int gen, int ability, const char* own) {
    if (gen == 3 && ability == 77) return "Air Lock";
    if (gen == 3 && ability == 76) return "Cacophony";
    if (ability > 0 && ability < PD_SET_ABILITIES && pd_set_ability_names[ability]) return pd_set_ability_names[ability];
    return ability > 0 && gen >= 7 && own[0] != '#' ? own : ""; // the later games' own
}

// --- writing (SetText.write) ---

static const struct { const char* name; int at; } STATS[6] = { { "HP", 0 }, { "Atk", 1 }, { "Def", 2 }, { "SpA", 4 }, { "SpD", 5 }, { "Spe", 3 } };

// All six, so that pasting it back changes nothing.
static const char* stats_text(const int v[6], bool oneSpecial, char* out, size_t len) {
    size_t n = 0;
    out[0] = 0;
    for (int i = 0; i < 6; i++) {
        if (oneSpecial && STATS[i].at == 5) continue;
        n += (size_t) snprintf(out + n, len - n, "%s%d %s", n ? " / " : "", v[STATS[i].at], STATS[i].name);
        if (n >= len) break;
    }
    return out;
}

// The Game Boy games' DVs as IVs twice their size, their stat experience as the EVs that raise a stat as much.
static void ivs_of(const struct pd_set_mon* m, int out[6]) {
    for (int i = 0; i < 6; i++) out[i] = has_dvs(m) ? m->ivs[i] * 2 : m->ivs[i];
}
static void evs_of(const struct pd_set_mon* m, int out[6]) {
    for (int i = 0; i < 6; i++) {
        int root = has_dvs(m) ? (int) ceil(sqrt((double) m->evs[i])) : 0;
        out[i] = has_dvs(m) ? (root > 255 ? 255 : root) / 4 * 4 : m->evs[i];
    }
}

// Hidden Power's type as this game works it out, NULL in the first games.
static const char* hidden_power(const struct pd_set_mon* m) {
    if (m->gen == 1) return NULL;
    if (has_dvs(m)) return HP_TYPES[(m->ivs[1] & 3) * 4 + (m->ivs[2] & 3)];
    int bits = 0;
    for (int i = 0; i < 6; i++) bits += (m->ivs[i] & 1) << i;
    return HP_TYPES[bits * 15 / 63];
}

size_t pd_set_write(const struct pd_set_mon* m, char* out, size_t len) {
    char name[PD_SET_NAME * 2], b[PD_SET_NAME], stats[96];
    int v[6];
    size_t n = 0;
#define PUT(...) do { if (n < len) n += (size_t) snprintf(out + n, len - n, __VA_ARGS__); } while (0)
    const char* form = form_text(m);
    if (m->species > 0) snprintf(name, sizeof name, "%s%s%s", species_text(m, b, sizeof b), form[0] ? "-" : "", form);
    else snprintf(name, sizeof name, "#0");
    char nick[PD_SET_NAME];
    const char* from = m->nickname;
    while (*from == ' ') from++;
    snprintf(nick, sizeof nick, "%s", from);
    for (size_t k = strlen(nick); k && nick[k - 1] == ' ';) nick[--k] = 0;
    if (nick[0] && !is_species(m, nick) && !strpbrk(nick, "\n@")) PUT("%s (%s)", nick, name);
    else PUT("%s", name);
    if (has_item(m) && both_genders(m)) PUT("%s", m->gender == 1 ? " (F)" : " (M)");
    if (has_item(m) && m->item && m->itemOwn[0]) PUT(" @ %s", item_text(m->gen, m->item, m->itemOwn, m->mail, b, sizeof b));
    PUT("\n");
    const char* ability = has_nature(m) ? ability_text(m->gen, m->ability, m->abilityOwn) : "";
    if (ability[0]) PUT("Ability: %s\n", ability);
    PUT("Level: %d\n", m->level);
    if (has_item(m) && m->shiny) PUT("Shiny: Yes\n");
    if (has_item(m)) PUT("Happiness: %d\n", m->friendship);
    evs_of(m, v);
    PUT("EVs: %s\n", stats_text(v, one_special(m), stats, sizeof stats));
    if (has_nature(m) && m->nature >= 0 && m->nature < 25) PUT("%s Nature\n", NATURES[m->nature]);
    ivs_of(m, v);
    PUT("IVs: %s\n", stats_text(v, one_special(m), stats, sizeof stats));
    for (int i = 0; i < 4; i++) {
        if (!m->moves[i]) continue;
        const char* type = m->moves[i] == HIDDEN_POWER ? hidden_power(m) : NULL;
        if (!m->moveOwn[i][0]) snprintf(b, sizeof b, "#%d", m->moves[i]);
        else move_text(m->moves[i], m->moveOwn[i], b, sizeof b);
        PUT("- %s%s%s%s\n", b, type ? " [" : "", type ? type : "", type ? "]" : "");
    }
#undef PUT
    return n < len ? n : len ? len - 1 : 0;
}

// --- CHECK (MonCheck) ---

static void add(struct pd_set_lines* l, enum pd_set_mark mark, const char* en, const char* a, const char* b) {
    if (l->count >= PD_SET_LINES) return;
    struct pd_set_line* o = &l->at[l->count++];
    o->mark = mark;
    pd_trf(o->text, sizeof o->text, en, a, b, NULL, NULL);
}

static uint32_t next(uint32_t s) { return s * 0x41C64E6Du + 0x6073u; }

// Whether the personality's halves and the IVs' are neighbours in the games' random numbers, one number skipped at most.
static bool rolled(uint32_t low, uint32_t high, uint32_t iv1, uint32_t iv2) {
    for (int turn = 0; turn < 2; turn++) { // FireRed's Unown draw the upper half first
        uint32_t a = turn ? high : low, b = turn ? low : high;
        for (uint32_t rest = 0; rest <= 0xFFFF; rest++) {
            uint32_t s = next(a << 16 | rest);
            if (s >> 16 != b) continue;
            s = next(s);
            uint32_t r3 = s >> 16 & 0x7FFF;
            s = next(s);
            uint32_t r4 = s >> 16 & 0x7FFF;
            s = next(s);
            uint32_t r5 = s >> 16 & 0x7FFF;
            if ((r3 == iv1 && (r4 == iv2 || r5 == iv2)) || (r4 == iv1 && r5 == iv2)) return true;
        }
    }
    return false;
}

// 1 yes, 0 no, -1 it says nothing (a hatched one, a Colosseum / XD one, a game with other random numbers).
static int one_roll(const struct pd_set_mon* m) {
    if ((m->gen != 3 && m->gen != 4) || !m->metLevel) return -1;
    const int from = m->origin;
    const bool gba = from >= 1 && from <= 5, ds = from == 7 || from == 8 || (from >= 10 && from <= 12);
    if (!gba && !ds) return -1;
    const int* v = m->ivs;
    bool one = rolled(m->personality & 0xFFFF, m->personality >> 16, (uint32_t) (v[0] | v[1] << 5 | v[2] << 10), (uint32_t) (v[3] | v[4] << 5 | v[5] << 10));
    // The DS games build a shiny they give on purpose bit by bit, from fifteen numbers.
    return !one && m->gen == 4 && ds && m->shiny ? -1 : one;
}

// Its moves' PP and its species' abilities may be another game's: one brought from an older game keeps what it had there.
static bool from_elsewhere(const struct pd_set_mon* m) {
    return m->gen == 4 ? m->origin < 7 || m->origin > 12 : m->gen == 5 ? m->origin < 20 || m->origin > 23
         : m->gen == 6 ? m->origin < 24 || m->origin > 27 : m->gen == 7 && (m->origin < 30 || m->origin > 33);
}

static void check_moves(const struct pd_set_mon* m, struct pd_set_lines* out) {
    bool fine = true;
    int count = 0;
    bool twice = false;
    char name[PD_SET_NAME];
    for (int i = 0; i < 4; i++) {
        if (!m->moves[i]) continue;
        count++;
        for (int k = 0; k < i; k++) twice |= m->moves[k] == m->moves[i];
    }
    if (!count) add(out, PD_SET_WRONG, "It knows no moves", NULL, NULL), fine = false;
    if (twice) add(out, PD_SET_WRONG, "It knows the same move twice", NULL, NULL), fine = false;
    for (int i = 0; i < 4; i++) {
        if (!m->moves[i]) continue;
        snprintf(name, sizeof name, "%s", m->moveOwn[i]);
        if (!name[0] || !m->ppMost[i]) {
            add(out, PD_SET_WRONG, "It knows a move this game doesn't have", NULL, NULL);
            fine = false;
        } else if (m->pp[i] > m->ppMost[i]) {
            // (A real X save has Pokémon caught in it with 25 PP for a move its cart gives 20.)
            if (from_elsewhere(m) || m->gen >= 6) add(out, PD_SET_ODD, "{0} has more PP than this cart gives it. One from an older game or another version of this one can", name, NULL);
            else add(out, PD_SET_WRONG, "{0} has more PP than it can have", name, NULL);
            fine = false;
        } else if (!m->learns[i] && m->eggMovesKnown && m->hatches[i]) {
            add(out, PD_SET_OK, "{0} is an egg move: it can have hatched with it", name, NULL);
        } else if (!m->learns[i]) {
            if (m->eggMovesKnown) add(out, PD_SET_ODD, "{0} isn't a move it learns here by its level, TM, HM or tutor, or from an egg. An event's or one from another game looks the same", name, NULL);
            else add(out, PD_SET_ODD, "{0} isn't a move it learns here by its level, TM, HM or tutor. An egg move, an event's or one from another game looks the same", name, NULL);
            fine = false;
        }
    }
    if (fine) add(out, PD_SET_OK, "It can learn all its moves here", NULL, NULL);
}

void pd_set_check(const struct pd_set_mon* m, struct pd_set_lines* out) {
    char a[16], b[16];
    out->count = 0;
    if (m->badEgg) {
        add(out, PD_SET_WRONG, "Its data is damaged: the game shows it as a Bad Egg", NULL, NULL);
        return;
    }
    if (m->egg) {
        add(out, PD_SET_OK, "An egg is looked at once it has hatched", NULL, NULL);
        return;
    }
    if (m->species <= 0) {
        add(out, PD_SET_WRONG, "This game has no such Pokémon", NULL, NULL);
        return;
    }
    if (m->level < 1 || m->level > 100 || m->exp > m->expMax) add(out, PD_SET_WRONG, "It has more experience than level 100 needs", NULL, NULL);
    else if (has_nature(m) && m->metLevel > m->level) {
        snprintf(a, sizeof a, "%d", m->metLevel);
        add(out, PD_SET_WRONG, "It was met at level {0}, above the level it has", a, NULL);
    } else add(out, PD_SET_OK, "Its level and experience go together", NULL, NULL);

    int total = 0;
    bool stats = true;
    for (int i = 0; i < 6; i++) {
        total += m->evs[i];
        stats &= m->ivs[i] >= 0 && m->ivs[i] <= iv_max(m) && m->evs[i] >= 0 && m->evs[i] <= ev_max(m);
    }
    if (ev_total(m) && total > ev_total(m)) stats = false;
    if (!stats && ev_total(m)) {
        snprintf(a, sizeof a, "%d", ev_max(m));
        snprintf(b, sizeof b, "%d", ev_total(m));
        add(out, PD_SET_WRONG, "Its EVs are over the limit: {0} in a stat, {1} in all", a, b);
    } else if (!stats) add(out, PD_SET_WRONG, "Its DVs or stat experience are over the limit", NULL, NULL);
    else if (has_dvs(m)) add(out, PD_SET_OK, "Its DVs and stat experience are within the limits", NULL, NULL);
    else add(out, PD_SET_OK, "Its IVs and EVs are within the limits", NULL, NULL);

    if (has_nature(m) && (m->nature < 0 || m->nature > 24)) add(out, PD_SET_WRONG, "There's no such nature", NULL, NULL);
    if (has_item(m) && m->genderRatio >= 0) {
        const int fixed = m->genderRatio == 0 ? 0 : m->genderRatio == 254 ? 1 : m->genderRatio == 255 ? 2 : -1;
        // The Game Boy games and Gen 3 keep no gender of their own to disagree with, the 3DS games' has no number; Azurill's line can keep one its number doesn't give.
        const bool azurill = m->species == 183 || m->species == 184 || m->species == 298;
        const int number = fixed >= 0 ? fixed : (m->gen != 4 && m->gen != 5) || azurill ? -1 : (int) (m->personality & 0xFF) < m->genderRatio ? 1 : 0;
        if (fixed < 0 ? m->gender == 2 : m->gender != fixed) add(out, PD_SET_WRONG, "Its species can't have that gender", NULL, NULL);
        else if (number >= 0 && m->gender != number) add(out, PD_SET_WRONG, "Its gender isn't the one its personality gives", NULL, NULL);
        else add(out, PD_SET_OK, "Its species can have that gender", NULL, NULL);
    }
    if (has_nature(m) && m->abilities[0]) {
        const char* name = m->abilityOwn[0] ? m->abilityOwn : "?";
        if (m->ability && (m->ability == m->abilities[0] || m->ability == m->abilities[1] || m->ability == m->hiddenAbility))
            add(out, PD_SET_OK, "Its species can have that ability", NULL, NULL);
        else if (m->form) add(out, PD_SET_ODD, "{0} isn't one of its species' two abilities. A form or a hidden ability can explain it", name, NULL);
        else if (from_elsewhere(m)) add(out, PD_SET_ODD, "Its species can't have {0} in this game. One from an older game can", name, NULL);
        else add(out, PD_SET_WRONG, "Its species can't have {0}", name, NULL);
    }
    const int one = one_roll(m);
    if (one == 1) add(out, PD_SET_OK, "Its nature and IVs come from one roll, the way this game makes wild Pokémon", NULL, NULL);
    if (one == 0) add(out, PD_SET_ODD, "Its nature and IVs don't come from one roll, as a wild one's do here. Eggs, some events and a change in an editor give this too", NULL, NULL);
    if (m->gen == 3 && (m->species == 151 || m->species == 386) && !m->fateful)
        add(out, PD_SET_ODD, "It lacks the mark its event gives, so it won't obey", NULL, NULL);
    check_moves(m, out);
    if (has_item(m) && m->item && !m->itemOwn[0]) add(out, PD_SET_WRONG, "It holds an item this game doesn't have", NULL, NULL);

    // The ones to look at first, each kind in the order it was found.
    struct pd_set_line t;
    for (int i = 1; i < out->count; i++) {
        t = out->at[i];
        int k = i;
        for (; k && out->at[k - 1].mark < t.mark; k--) out->at[k] = out->at[k - 1];
        out->at[k] = t;
    }
    add(out, PD_SET_NOT_COVERED, "Where and how it was met: whether that place has it, at that level, in that ball", NULL, NULL);
    add(out, PD_SET_NOT_COVERED, "Whether it evolved below the level it needs, and its ribbons, dates and trainer", NULL, NULL);
    if (one < 0 && has_nature(m)) add(out, PD_SET_NOT_COVERED, "Whether its nature and IVs come from one roll", NULL, NULL);
    add(out, PD_SET_NOT_COVERED, "Online services have checks of their own: passing here doesn't mean passing theirs", NULL, NULL);
}

enum pd_set_mark pd_set_worst(const struct pd_set_lines* l) {
    enum pd_set_mark worst = PD_SET_OK;
    for (int i = 0; i < l->count; i++) if (l->at[i].mark <= PD_SET_WRONG && l->at[i].mark > worst) worst = l->at[i].mark;
    return worst;
}

// --- reading (SetText.parse) ---

static char* trim(char* s) {
    while (*s == ' ' || *s == '\t' || *s == '\r') s++;
    for (size_t n = strlen(s); n && (s[n - 1] == ' ' || s[n - 1] == '\t' || s[n - 1] == '\r');) s[--n] = 0;
    return s;
}

static void take(char out[PD_SET_NAME], const char* s) {
    size_t n = strlen(s);
    if (n >= PD_SET_NAME) { // whole characters only
        n = PD_SET_NAME - 1;
        while (n && ((unsigned char) s[n] & 0xC0) == 0x80) n--;
    }
    memcpy(out, s, n);
    out[n] = 0;
}

static bool whole(const char* s, int* out) {
    char* end;
    long v = strtol(s, &end, 10);
    if (end == s || *end || v < -100000 || v > 100000) return false;
    *out = (int) v;
    return true;
}

static void lower(char* s) { for (; *s; s++) if (*s >= 'A' && *s <= 'Z') *s += 32; }

static bool spread(char* value, int rest, int out[6]) {
    static const struct { const char* name; int at; } WORDS[] = {
        { "hp", 0 }, { "atk", 1 }, { "attack", 1 }, { "def", 2 }, { "defense", 2 }, { "spe", 3 }, { "speed", 3 }, { "spa", 4 },
        { "spatk", 4 }, { "spd", 5 }, { "spdef", 5 }, { "spc", 6 }, { "special", 6 },
    };
    for (int i = 0; i < 6; i++) out[i] = rest;
    for (char* part = value; part;) {
        char* slash = strchr(part, '/');
        if (slash) *slash = 0;
        char *p = trim(part), *space = strchr(p, ' '), k[64];
        int n, at = -1;
        if (!space) return false;
        *space = 0;
        if (!whole(p, &n)) return false;
        key(space + 1, k, sizeof k);
        for (size_t i = 0; i < sizeof WORDS / sizeof *WORDS; i++) if (!strcmp(k, WORDS[i].name)) at = WORDS[i].at;
        if (at < 0) return false;
        if (at == 6) out[4] = out[5] = n;
        else out[at] = n;
        part = slash ? slash + 1 : NULL;
    }
    return true;
}

static bool ends(const char* s, const char* with) {
    size_t n = strlen(s), k = strlen(with);
    return n >= k && !strcmp(s + n - k, with);
}

static void set_head(struct pd_set* o, char* line) {
    char* at = NULL;
    for (char* p = line; (p = strstr(p, " @ ")); p++) at = p;
    if (at) {
        take(o->item, trim(at + 3));
        *at = 0;
    }
    char* who = trim(line);
    if (ends(who, "(M)") || ends(who, "(F)")) {
        o->gender = ends(who, "(F)");
        who[strlen(who) - 3] = 0;
        who = trim(who);
    }
    char* open = ends(who, ")") ? strrchr(who, '(') : NULL;
    if (open && open > who) {
        *open = 0;
        take(o->nickname, trim(who));
        who = open + 1;
        who[strlen(who) - 1] = 0;
        who = trim(who);
    }
    take(o->species, who);
}

// One line after the head; false = the set can't be read.
static bool set_line(struct pd_set* o, char* line) {
    char *colon = strchr(line, ':'), word[24] = "", low[PD_SET_NAME], *value = colon ? trim(colon + 1) : NULL;
    if (colon && (size_t) (colon - line) < sizeof word) {
        memcpy(word, line, (size_t) (colon - line));
        word[colon - line] = 0;
        char* t = trim(word);
        memmove(word, t, strlen(t) + 1);
        lower(word);
    }
    int n;
    if (!strcmp(word, "ability") || !strcmp(word, "trait")) take(o->ability, value);
    else if (!strcmp(word, "level")) o->level = whole(value, &n) ? n : -1;
    else if (!strcmp(word, "shiny")) o->shiny = value[0] == 'y' || value[0] == 'Y' ? 1 : value[0] == 'n' || value[0] == 'N' ? 0 : -1;
    else if (!strcmp(word, "happiness") || !strcmp(word, "friendship")) o->friendship = whole(value, &n) ? n : -1;
    else if (!strcmp(word, "evs")) return o->hasEvs = spread(value, 0, o->evs);
    else if (!strcmp(word, "ivs")) return o->hasIvs = spread(value, 31, o->ivs);
    else if (line[0] == '-' || !strncmp(line, "\xE2\x80\x93", 3)) {
        char *move = line + (line[0] == '-' ? 1 : 3), *or = strstr(move, " / "), k[96];
        if (or) *or = 0;
        move = trim(move);
        if (key(move, k, sizeof k)[0] && o->moveCount < 4) take(o->moves[o->moveCount++], move);
    } else {
        take(low, line);
        lower(low);
        if (ends(low, " nature")) {
            line[strlen(line) - 7] = 0;
            take(o->nature, trim(line));
        }
    }
    return true;
}

int pd_set_parse(const char* text, struct pd_set* out, int max) {
    const size_t len = strlen(text);
    if (len > PD_SET_MAX_TEXT * 4) return 0;
    char* copy = malloc(len + 1);
    if (!copy) return 0;
    memcpy(copy, text, len + 1);
    int n = 0, lines = 0;
    bool open = false, good = false;
    struct pd_set s;
#define CLOSE() do { \
        char k_[96]; \
        /* A line of plain words isn't a set. */ \
        if (open && good && key(s.species, k_, sizeof k_)[0] && !(lines == 1 && !s.item[0] && s.gender < 0) && n < max) out[n++] = s; \
        open = false; \
    } while (0)
    for (char* line = copy; line;) {
        char* nl = strchr(line, '\n');
        if (nl) *nl = 0;
        char* t = trim(line);
        if (!t[0] || !strncmp(t, "===", 3)) CLOSE();
        else if (!open) {
            memset(&s, 0, sizeof s);
            s.gender = s.level = s.shiny = s.friendship = -1;
            open = good = true;
            lines = 1;
            set_head(&s, t);
        } else {
            lines++;
            good = set_line(&s, t) && good;
        }
        line = nl ? nl + 1 : NULL;
    }
    CLOSE();
#undef CLOSE
    free(copy);
    return n;
}

// --- pasting (SetPaste) ---

struct paste {
    const struct pd_set_ops* o;
    struct pd_set_lines* out;
    int changes;
};

static void put_line(struct paste* p, enum pd_set_mark mark, const char* label, const char* text, const char* why) {
    if (p->out->count >= PD_SET_LINES) return;
    struct pd_set_line* l = &p->out->at[p->out->count++];
    l->mark = mark;
    snprintf(l->text, sizeof l->text, "%s: %s%s%s", pd_tr(label), text, why ? ". " : "", why ? why : "");
}
static void changed(struct paste* p, const char* label, const char* text) {
    put_line(p, PD_SET_CHANGE, label, text, NULL);
    p->changes++;
}
static void refuse(struct paste* p, const char* label, const char* text, const char* why) { put_line(p, PD_SET_REFUSED, label, text, why); }
// One part done, or refused with [why] (in the menus' language).
static void part(struct paste* p, const char* label, const char* text, const char* why, const char* said) {
    if (said) refuse(p, label, text, why);
    else changed(p, label, text);
}
static void note(struct paste* p, const char* en, const char* a) { add(p->out, PD_SET_NOTE, en, a, NULL); }

static bool fits(const struct pd_set_mon* m, const struct pd_set* s) {
    if (is_species(m, s->species)) return true;
    char cut[PD_SET_NAME]; // whatever form it names
    snprintf(cut, sizeof cut, "%.*s", (int)sizeof cut - 1, s->species);
    for (char* dash; (dash = strrchr(cut, '-')) && dash > cut;) {
        *dash = 0;
        if (is_species(m, cut)) return true;
    }
    return false;
}

// Nature, ability, gender and shininess together: in the older games one number decides all four.
static void paste_traits(struct paste* p, const struct pd_set* s) {
    struct pd_set_mon m;
    if (!p->o->mon(p->o->ctx, &m)) return;
    struct want { const char *label, *text; int nature, shiny, gender, ability; } wants[4];
    int n = 0;
    const char* none = pd_tr("No Pokémon like that can exist");
    char abilityName[PD_SET_NAME];
    if (has_nature(&m) && s->nature[0]) {
        char a[96], b[96];
        int id = -1;
        key(s->nature, a, sizeof a);
        for (int i = 0; i < 25; i++) if (!strcmp(a, key(NATURES[i], b, sizeof b))) id = i;
        if (id < 0) refuse(p, "NATURE", s->nature, pd_tr("There's no nature by that name"));
        else if (id != m.nature) wants[n++] = (struct want){ "NATURE", NATURES[id], id, -1, -1, -1 };
    }
    if (has_nature(&m) && s->ability[0] && !same_as(s->ability, m.abilityOwn, ability_text(m.gen, m.ability, m.abilityOwn))) {
        int i = -1;
        for (int k = 1; k >= 0; k--) if (m.abilities[k] && same_as(s->ability, m.abilitiesOwn[k], ability_text(m.gen, m.abilities[k], m.abilitiesOwn[k]))) i = k;
        if (i < 0) refuse(p, "ABILITY", s->ability, pd_tr("It can't have it here"));
        else {
            snprintf(abilityName, sizeof abilityName, "%s", m.abilitiesOwn[i][0] ? m.abilitiesOwn[i] : ability_text(m.gen, m.abilities[i], ""));
            wants[n++] = (struct want){ "ABILITY", abilityName, -1, -1, -1, i };
        }
    }
    if (has_item(&m) && s->gender >= 0 && s->gender != m.gender) {
        const char* name = pd_tr(s->gender ? "FEMALE" : "MALE");
        if (!both_genders(&m)) refuse(p, "GENDER", name, none);
        else wants[n++] = (struct want){ "GENDER", name, -1, -1, s->gender, -1 };
    }
    if (has_item(&m) && s->shiny >= 0 && s->shiny != (int) m.shiny) wants[n++] = (struct want){ "SHINY", pd_tr(s->shiny ? "YES" : "NO"), -1, s->shiny, -1, -1 };
    if (!n) return;
    if (has_dvs(&m) && s->hasIvs) { // the set's own DVs decide these, and they're in already
        for (int i = 0; i < n; i++) refuse(p, wants[i].label, wants[i].text, pd_tr("Its DVs decide this"));
        return;
    }
    struct want all = { NULL, NULL, -1, -1, -1, -1 };
    for (int i = 0; i < n; i++) {
        if (wants[i].nature >= 0) all.nature = wants[i].nature;
        if (wants[i].shiny >= 0) all.shiny = wants[i].shiny;
        if (wants[i].gender >= 0) all.gender = wants[i].gender;
        if (wants[i].ability >= 0) all.ability = wants[i].ability;
    }
    // A refused one changes nothing, so each can be asked for on its own after.
    const bool together = !p->o->reroll(p->o->ctx, all.nature, all.shiny, all.gender, all.ability);
    for (int i = 0; i < n; i++)
        part(p, wants[i].label, wants[i].text, none,
             together ? NULL : p->o->reroll(p->o->ctx, wants[i].nature, wants[i].shiny, wants[i].gender, wants[i].ability));
}

static int find_item(const struct pd_set_ops* o, int gen, const char* text) {
    const int last = gen == 2 ? 255 : gen == 3 ? 376 : gen == 4 ? 536 : gen == 5 ? 626 : 0x7FF;
    char own[PD_SET_NAME], b[PD_SET_NAME];
    for (int i = 1; i <= last; i++) {
        const char* n = o->item_name(o->ctx, i, own, sizeof own);
        if (n && n[0] && same_as(text, n, item_text(gen, i, n, false, b, sizeof b))) return i;
    }
    return 0;
}

static int find_move(const struct pd_set_ops* o, int gen, const char* text) {
    static const int LASTS[6] = { 0, 165, 251, 354, 467, 559 };
    const int last = gen < 6 ? LASTS[gen] : 0x3FF;
    char own[PD_SET_NAME], b[PD_SET_NAME], k[96];
    if (!strncmp(key(text, k, sizeof k), "hiddenpower", 11)) text = "Hidden Power";
    for (int i = 1; i <= last; i++) {
        const char* n = o->move_name(o->ctx, i, own, sizeof own);
        if (n && n[0] && same_as(text, n, move_text(i, n, b, sizeof b))) return i;
    }
    return 0;
}

static bool among(const int* list, int n, int id) {
    for (int i = 0; i < n; i++) if (list[i] == id) return true;
    return false;
}
static bool learnable(const uint16_t* list, int n, int id) {
    for (int i = 0; i < n; i++) if (list[i] == id) return true;
    return false;
}

// The set's moves it can have, in the set's order; a place the set leaves or can't fill keeps a move it knows.
static void paste_moves(struct paste* p, const struct pd_set* s) {
    struct pd_set_mon m;
    static uint16_t learn[1024];
    if (!s->moveCount || !p->o->mon(p->o->ctx, &m)) return;
    const int learns = p->o->learnable(p->o->ctx, learn, 1024);
    const char* late = pd_tr("It can't learn it here by this level");
    int known[4], knows = 0, take_[4], n = 0;
    char own[PD_SET_NAME], text[PD_SET_NAME * 4 + 8] = "";
    for (int i = 0; i < 4; i++) if (m.moves[i]) known[knows++] = m.moves[i];
    for (int i = 0; i < s->moveCount; i++) {
        int id = find_move(p->o, m.gen, s->moves[i]);
        if (!id) refuse(p, "MOVES", s->moves[i], pd_tr("This game doesn't have it"));
        else if (among(take_, n, id)) continue;
        else if (!among(known, knows, id) && !learnable(learn, learns, id)) {
            const char* name = p->o->move_name(p->o->ctx, id, own, sizeof own);
            refuse(p, "MOVES", name ? name : s->moves[i], late);
        } else take_[n++] = id;
    }
    const int want = knows > s->moveCount ? knows : s->moveCount;
    for (int i = 0; i < knows && n < want && n < 4; i++) if (!among(take_, n, known[i])) take_[n++] = known[i];
    bool same = n == knows;
    for (int i = 0; same && i < n; i++) same = take_[i] == known[i];
    if (!n || same) return;
    for (int i = 0; i < n; i++) {
        const char* name = p->o->move_name(p->o->ctx, take_[i], own, sizeof own);
        size_t at = strlen(text);
        snprintf(text + at, sizeof text - at, "%s%s", at ? ", " : "", name ? name : "?");
    }
    const char* said = p->o->moves(p->o->ctx, take_, n);
    part(p, "MOVES", text, late, said);
    if (said) return;
    for (int i = 0; i < knows; i++)
        if (!among(take_, n, known[i]) && !learnable(learn, learns, known[i])) {
            const char* name = p->o->move_name(p->o->ctx, known[i], own, sizeof own);
            note(p, "It would forget {0}, which it can't learn again here", name ? name : "?");
        }
}

static void paste_all(struct paste* p, const struct pd_set* s, const struct pd_set_mon* first) {
    const struct pd_set_ops* o = p->o;
    struct pd_set_mon m = *first;
    char text[PD_SET_NAME * 2], b[PD_SET_NAME], why[200], n1[16], n2[16];
    if (!is_species(&m, s->species)) {
        const char* form = form_text(&m);
        char a[96], k[96];
        snprintf(text, sizeof text, "%s-%s", species_text(&m, b, sizeof b), form);
        if (strcmp(key(s->species, a, sizeof a), key(text, k, sizeof k))) note(p, "Its form stays as it is", NULL);
    }
    char nick[PD_SET_NAME];
    snprintf(nick, sizeof nick, "%s", m.nickname);
    if (s->nickname[0] && strcmp(s->nickname, trim(nick)) && !is_species(&m, s->nickname)) {
        if (!m.own) refuse(p, "NICKNAME", s->nickname, pd_tr("Only the trainer who caught it can rename it"));
        else part(p, "NICKNAME", s->nickname, pd_tr("The game can't write that name"), o->nickname(o->ctx, s->nickname));
    }
    // The level first: what it can have learned depends on it.
    if (s->level >= 0 && s->level != m.level) {
        snprintf(text, sizeof text, "%d", s->level);
        snprintf(n1, sizeof n1, "%d", m.levelMin);
        PD_TRF1(why, "It can only be from {0} to 100", n1);
        part(p, "LEVEL", text, why, s->level < m.levelMin || s->level > 100 ? "" : o->level(o->ctx, s->level));
    }
    if (s->hasIvs) {
        int want[6];
        bool ok = true, same = true;
        for (int i = 0; i < 6; i++) want[i] = !has_dvs(&m) ? s->ivs[i] : s->ivs[i] < 0 ? -1 : s->ivs[i] / 2;
        // Gen 1's Special is one stat, and a Game Boy Pokémon's HP DV follows from the others.
        if (one_special(&m)) want[5] = want[4];
        if (has_dvs(&m)) want[0] = m.ivs[0];
        for (int i = 0; i < 6; i++) ok &= want[i] >= 0 && want[i] <= iv_max(&m), same &= want[i] == m.ivs[i];
        if (!same) {
            snprintf(n1, sizeof n1, "%d", iv_max(&m));
            PD_TRF1(why, "Each can be from 0 to {0}", n1);
            part(p, has_dvs(&m) ? "DVs" : "IVs", stats_text(want, one_special(&m), text, sizeof text), why, ok ? o->ivs(o->ctx, want) : "");
        }
    }
    paste_traits(p, s);
    o->mon(o->ctx, &m);
    if (s->hasEvs) {
        int ev[6], now[6], want[6], total = 0;
        bool ok = true, same = true;
        evs_of(&m, now);
        memcpy(ev, s->evs, sizeof ev);
        if (one_special(&m)) ev[5] = ev[4], now[5] = ev[5];
        for (int i = 0; i < 6; i++) {
            ok &= ev[i] >= 0 && ev[i] <= 255;
            same &= ev[i] == now[i];
            total += ev[i];
            // Stat experience the set doesn't change stays to the last point: many amounts are one EV number.
            want[i] = !has_dvs(&m) ? ev[i] : ev[i] == now[i] ? m.evs[i] : ev[i] >= EV_FULL ? 0xFFFF : ev[i] * ev[i];
        }
        if (!same) {
            snprintf(n1, sizeof n1, "%d", ev_total(&m) ? ev_max(&m) : EV_FULL);
            snprintf(n2, sizeof n2, "%d", ev_total(&m));
            if (ev_total(&m)) PD_TRF2(why, "Each can be up to {0}, all six up to {1}", n1, n2);
            else PD_TRF1(why, "Each can be up to {0}", n1);
            ok &= !ev_total(&m) || total <= ev_total(&m);
            part(p, "EVs", stats_text(ev, one_special(&m), text, sizeof text), why, ok ? o->evs(o->ctx, want) : "");
        }
    }
    if (has_item(&m) && s->friendship >= 0 && s->friendship != m.friendship) {
        snprintf(text, sizeof text, "%d", s->friendship);
        PD_TRF1(why, "Each can be from 0 to {0}", "255");
        part(p, "FRIENDSHIP", text, why, s->friendship > 255 ? "" : o->friendship(o->ctx, s->friendship));
    }
    if (s->item[0]) {
        const int id = has_item(&m) ? find_item(o, m.gen, s->item) : 0;
        if (!id) refuse(p, "ITEM", s->item, pd_tr("This game doesn't have it"));
        else if (id == m.item) {}
        else if (m.mail) refuse(p, "ITEM", s->item, pd_tr("Mail stays with its letter"));
        else {
            const char* n = o->item_name(o->ctx, id, b, sizeof b);
            part(p, "ITEM", n ? n : s->item, m.gen == 3 ? pd_tr("It can't be given to hold") : pd_tr("There's none in the bag"), o->item(o->ctx, id));
        }
    }
    paste_moves(p, s);
    for (int i = 0; i < s->moveCount; i++) {
        char k[96], t[96];
        if (strncmp(key(s->moves[i], k, sizeof k), "hiddenpower", 11)) continue;
        o->mon(o->ctx, &m);
        const char* has = hidden_power(&m);
        if (k[11] && has && strcmp(k + 11, key(has, t, sizeof t))) note(p, "Its IVs make Hidden Power another type than the set's", NULL);
        break;
    }
}

const char* pd_set_paste(const struct pd_set_ops* o, const char* text, bool apply, struct pd_set_lines* out, int* changes) {
    static struct pd_set sets[24];
    static char why[200];
    struct pd_set_mon m;
    out->count = 0;
    *changes = 0;
    if (!o->mon(o->ctx, &m)) return pd_tr("There's no Pokémon there");
    if (m.egg || m.badEgg) return pd_tr("Eggs stay as they are until they hatch.");
    const int n = text ? pd_set_parse(text, sets, 24) : 0;
    if (!n) return pd_tr("There's no Pokémon set in what you copied");
    const struct pd_set* s = NULL;
    for (int i = 0; i < n && !s; i++) if (fits(&m, &sets[i])) s = &sets[i];
    if (!s) {
        if (n == 1) return PD_TRF1(why, "That set is for {0}. Open that Pokémon to paste it", sets[0].species);
        return pd_tr("None of those sets is for this Pokémon");
    }
    void* kept = o->keep(o->ctx);
    if (!kept) return pd_tr("Out of memory.");
    struct paste p = { o, out, 0 };
    paste_all(&p, s, &m);
    o->restore(o->ctx, kept, !apply);
    *changes = p.changes;
    return NULL;
}
