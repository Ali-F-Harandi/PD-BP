// The battle's numbers: the app's DamageRange.kt, MoveEffects.kt, BattleRace.kt and BattleNumbers.kt in C (keep in sync),
// for the GBA games on Gen 3's rules.
#include "pd_battle_numbers.h"

#include <stdio.h>
#include <string.h>

#include "pd_tables.h"
#include "pd_tr.h"

// --- the Pokémon ---

static int status_of(uint32_t status) {
    const char* s = pd_status_label(status);
    if (!strcmp(s, "SLP")) return PD_BN_SLP;
    if (!strcmp(s, "FRZ")) return PD_BN_FRZ;
    if (!strcmp(s, "BRN")) return PD_BN_BRN;
    if (!strcmp(s, "PAR")) return PD_BN_PAR;
    if (!strcmp(s, "TOX")) return PD_BN_TOX;
    if (!strcmp(s, "PSN")) return PD_BN_PSN;
    return PD_BN_OK;
}

void pd_bn_from_battler(const struct pd_game* g, struct pd_bn_mon* out, const struct pd_battle_mon* b) {
    (void) g;
    memset(out, 0, sizeof *out);
    out->species = b->species;
    out->level = b->level;
    out->hp = b->hp;
    out->maxHp = b->maxHp;
    out->type1 = b->type1;
    out->type2 = b->type2;
    out->status = status_of(b->status);
    for (int i = 0; i < 5; i++) {
        out->stats[i] = b->stats[i];
        out->hasStats |= b->stats[i] > 0;
        // statStages: HP, Atk, Def, Speed, Sp. Atk, Sp. Def ..., read as -6..+6 (0 = unchanged).
        out->stages[i] = b->hasFacts ? b->stages[i + 1] : 0;
    }
    out->heldItem = b->heldItem;
    for (int i = 0; i < 4; i++) {
        out->moves[i] = b->moves[i];
        out->pp[i] = b->pp[i];
    }
}

bool pd_bn_from_party(const struct pd_game* g, struct pd_bn_mon* out, const struct pd_mon* m) {
    memset(out, 0, sizeof *out);
    if (!m->stats.valid || m->egg) return false;
    out->name = m->nickname;
    out->species = m->species;
    out->level = m->level;
    out->hp = m->hp;
    out->maxHp = m->maxHp;
    pd_species_type_pair(g, m->species, &out->type1, &out->type2);
    out->status = status_of(m->status);
    out->hasStats = true;
    out->heldItem = m->heldItem;
    for (int i = 0; i < 5; i++) out->stats[i] = m->stats.values[i + 1];
    for (int i = 0; i < 4; i++) {
        out->moves[i] = m->moves[i];
        out->pp[i] = m->pp[i];
    }
    return true;
}

// --- the moves' effects (moveEffectOf) ---

#define DROP_ATK 1
#define DROP_DEF 2
#define DROP_SPEED 4
#define DROP_SPATK 8
#define DROP_SPDEF 16

static struct pd_bn_effect effect_named(const char* e) {
    struct pd_bn_effect fx = { .hitsMin = 1, .hitsMax = 1 };
    if (!e) return fx;
    fx.any = true;
#define IS(name) (!strcmp(e, name))
    if (IS("EXPLOSION")) fx.selfFaint = true;
    else if (IS("LEVEL_DAMAGE")) fx.fixed = PD_BN_FIX_LEVEL;
    else if (IS("SONICBOOM")) fx.fixed = PD_BN_FIX_AMOUNT, fx.amount = 20;
    else if (IS("DRAGON_RAGE")) fx.fixed = PD_BN_FIX_AMOUNT, fx.amount = 40;
    else if (IS("SUPER_FANG")) fx.fixed = PD_BN_FIX_HALF_HP;
    else if (IS("PSYWAVE")) fx.fixed = PD_BN_FIX_PSYWAVE;
    else if (IS("ENDEAVOR")) fx.fixed = PD_BN_FIX_ENDEAVOR;
    else if (IS("OHKO")) fx.ohko = true;
    else if (IS("MULTI_HIT")) fx.hitsMin = 2, fx.hitsMax = 5;
    else if (IS("DOUBLE_HIT") || IS("TWINEEDLE")) fx.hitsMin = fx.hitsMax = 2;
    else if (IS("TRIPLE_KICK")) fx.hitsMin = fx.hitsMax = 3, fx.tripleKick = true;
    else if (IS("SOLAR_BEAM") || IS("RAZOR_WIND") || IS("SKULL_BASH") || IS("SEMI_INVULNERABLE")) fx.charge = 1;
    else if (IS("SKY_ATTACK")) fx.charge = 1, fx.highCrit = true;
    else if (IS("RECHARGE")) fx.recharge = 1;
    else if (IS("BEAT_UP") || IS("SPIT_UP") || IS("PRESENT") || IS("RETURN") || IS("FRUSTRATION") || IS("LOW_KICK") ||
             IS("COUNTER") || IS("MIRROR_COAT") || IS("BIDE"))
        fx.unknownDamage = true;
    else if (IS("RECOIL")) fx.recoilDiv = 4;
    else if (IS("DOUBLE_EDGE")) fx.recoilDiv = 3; // a third from Gen 3 on
    else if (IS("ABSORB")) fx.drains = true;
    else if (IS("DREAM_EATER")) fx.drains = true, fx.condition = PD_BN_COND_TARGET_ASLEEP;
    else if (IS("SNORE")) fx.condition = PD_BN_COND_USER_ASLEEP;
    else if (IS("FOCUS_PUNCH")) fx.condition = PD_BN_COND_NOT_HIT_FIRST;
    else if (IS("FAKE_OUT")) fx.condition = PD_BN_COND_FIRST_TURN;
    else if (IS("FALSE_SWIPE")) fx.leavesOne = true;
    else if (IS("FUTURE_SIGHT")) fx.delayed = true;
    else if (IS("OVERHEAT")) fx.selfDrops = DROP_SPATK, fx.selfDropBy = 2;
    else if (IS("SUPERPOWER")) fx.selfDrops = DROP_ATK | DROP_DEF, fx.selfDropBy = 1;
    else if (IS("FACADE")) fx.power = PD_BN_POW_FACADE;
    else if (IS("ERUPTION")) fx.power = PD_BN_POW_ERUPTION;
    else if (IS("FLAIL")) fx.power = PD_BN_POW_FLAIL;
    else if (IS("MAGNITUDE")) fx.power = PD_BN_POW_MAGNITUDE;
    else if (IS("SMELLINGSALT")) fx.power = PD_BN_POW_SMELLINGSALT;
    else if (IS("ROLLOUT")) fx.power = PD_BN_POW_ROLLOUT;
    else if (IS("FURY_CUTTER")) fx.power = PD_BN_POW_FURY_CUTTER;
    else if (IS("REVENGE")) fx.power = PD_BN_POW_REVENGE;
    else if (IS("HIGH_CRITICAL") || IS("BLAZE_KICK") || IS("POISON_TAIL")) fx.highCrit = true;
    else fx.any = false;
#undef IS
    return fx;
}


const struct pd_bn_rules* pd_bn_rules;
static int generation(void) { return pd_bn_rules ? pd_bn_rules->generation : 3; }

// The original games' effect numbers, which the DS games kept (MoveEffects.kt's GEN3_EFFECT_NUMBERS).
static const char* gen3_effect(int number) {
    static const struct { short id; const char* name; } NAMES[] = {
        { 7, "EXPLOSION" }, { 87, "LEVEL_DAMAGE" }, { 130, "SONICBOOM" }, { 41, "DRAGON_RAGE" }, { 40, "SUPER_FANG" },
        { 88, "PSYWAVE" }, { 189, "ENDEAVOR" }, { 38, "OHKO" }, { 29, "MULTI_HIT" }, { 44, "DOUBLE_HIT" },
        { 77, "TWINEEDLE" }, { 104, "TRIPLE_KICK" }, { 151, "SOLAR_BEAM" }, { 39, "RAZOR_WIND" }, { 145, "SKULL_BASH" },
        { 155, "SEMI_INVULNERABLE" }, { 75, "SKY_ATTACK" }, { 80, "RECHARGE" }, { 154, "BEAT_UP" }, { 161, "SPIT_UP" },
        { 122, "PRESENT" }, { 121, "RETURN" }, { 123, "FRUSTRATION" }, { 196, "LOW_KICK" }, { 89, "COUNTER" },
        { 144, "MIRROR_COAT" }, { 26, "BIDE" }, { 48, "RECOIL" }, { 198, "DOUBLE_EDGE" }, { 3, "ABSORB" },
        { 8, "DREAM_EATER" }, { 92, "SNORE" }, { 170, "FOCUS_PUNCH" }, { 158, "FAKE_OUT" }, { 101, "FALSE_SWIPE" },
        { 148, "FUTURE_SIGHT" }, { 204, "OVERHEAT" }, { 182, "SUPERPOWER" }, { 169, "FACADE" }, { 190, "ERUPTION" },
        { 99, "FLAIL" }, { 126, "MAGNITUDE" }, { 171, "SMELLINGSALT" }, { 117, "ROLLOUT" }, { 119, "FURY_CUTTER" },
        { 185, "REVENGE" }, { 43, "HIGH_CRITICAL" }, { 200, "BLAZE_KICK" }, { 209, "POISON_TAIL" },
    };
    for (size_t i = 0; i < sizeof NAMES / sizeof *NAMES; i++)
        if (NAMES[i].id == number) return NAMES[i].name;
    return NULL;
}

#define LAST_GEN4_EFFECT 276 // Gen 5's own numbers come after it

// A DS move's effect from its record in the cart (dsMoveEffect).
static struct pd_bn_effect ds_effect(int number, int hits, int drain) {
    struct pd_bn_effect fx = { .hitsMin = 1, .hitsMax = 1 };
    if (number > LAST_GEN4_EFFECT && generation() < 5) return fx;
    const char* name = gen3_effect(number);
    if (name) fx = effect_named(name);
    else {
        fx.any = true;
        switch (number) {
        case 217: fx.power = PD_BN_POW_WAKE_UP_SLAP; break;
        case 218: fx.selfDrops = DROP_SPEED, fx.selfDropBy = 1; break; // Hammer Arm
        case 219: fx.power = PD_BN_POW_GYRO_BALL; break;
        case 221: fx.power = PD_BN_POW_BRINE; break;
        // Power from what the battle doesn't read (the berry, the damage taken, the item, PP, raised stats, weight).
        case 222: case 227: case 233: case 235: case 245: case 291: fx.unknownDamage = true; break;
        case 229: fx.selfDrops = DROP_DEF | DROP_SPDEF, fx.selfDropBy = 1; break; // Close Combat
        case 230: fx.power = PD_BN_POW_PAYBACK; break;
        case 237: fx.power = PD_BN_POW_WRING_OUT; break;
        case 253: case 262: fx.recoilDiv = 3; break; // Flare Blitz, Volt Tackle
        case 269: fx.recoilDiv = 2; break;           // Head Smash
        // A turn away (or charging) first.
        case 255: case 256: case 263: case 272: case 311: case 331: case 332: fx.charge = 1; break;
        case 282: fx.hitsDefense = true; break;
        case 283: fx.power = PD_BN_POW_VENOSHOCK; break;
        case 288: fx.alwaysCrit = fx.highCrit = true; break;
        case 293: fx.power = PD_BN_POW_ELECTRO_BALL; break;
        case 297: fx.targetAttack = true; break;
        case 302: fx.power = PD_BN_POW_ECHOED_VOICE; break;
        case 305: fx.power = PD_BN_POW_STORED_POWER; break;
        case 310: fx.power = PD_BN_POW_HEX; break;
        case 317: fx.power = PD_BN_POW_ACROBATICS; break;
        case 320: fx.fixed = PD_BN_FIX_USER_HP, fx.selfFaint = true; break; // Final Gambit
        case 334: fx.selfDrops = DROP_SPEED | DROP_DEF | DROP_SPDEF, fx.selfDropBy = 1; break; // V-create
        default: fx.any = false; break;
        }
    }
    // Gen 5's records say it themselves: the hit count (most in the high half), recoil below 0 and draining above.
    const int lo = hits & 15, hi = hits >> 4 & 15;
    if (hi > 1 && lo >= 1 && lo <= hi && !fx.tripleKick) fx.any = true, fx.hitsMin = lo, fx.hitsMax = hi;
    if (drain < 0) fx.any = true, fx.recoilDiv = 100 / -drain < 1 ? 1 : 100 / -drain;
    if (drain > 0 && fx.fixed == PD_BN_FIX_NONE) fx.any = true, fx.drains = true;
    return fx;
}

struct pd_bn_effect pd_bn_effect_of(const struct pd_game* g, int move) {
    int number, hits, drain;
    if (pd_bn_rules && pd_bn_rules->effect) {
        if (pd_bn_rules->effect(move, &number, &hits, &drain)) return ds_effect(number, hits, drain);
        return effect_named(NULL);
    }
    return effect_named(pd_move_effect_name(g, move));
}

int pd_bn_turns(int uses, const struct pd_bn_effect* fx) {
    if (uses <= 0) return 0;
    if (uses == PD_BN_NEVER) return PD_BN_NEVER;
    if (!fx || !fx->any) return uses;
    return uses * (1 + fx->charge) + (uses - 1) * fx->recharge;
}

// --- one use's damage ---

static long staged(int stat, int stage) {
    int s = stage < -6 ? -6 : stage > 6 ? 6 : stage;
    return s >= 0 ? (long) stat * (2 + s) / 2 : (long) stat * 2 / (2 - s);
}

static int flail_power(const struct pd_bn_mon* user) {
    if (user->maxHp <= 0) return 20;
    if (generation() == 4) { // 64ths there, 48ths before and after
        int p = 64 * user->hp / user->maxHp;
        return p <= 1 ? 200 : p <= 5 ? 150 : p <= 12 ? 100 : p <= 21 ? 80 : p <= 42 ? 40 : 20;
    }
    int p = 48 * user->hp / user->maxHp;
    return p <= 1 ? 200 : p <= 4 ? 150 : p <= 9 ? 100 : p <= 16 ? 80 : p <= 32 ? 40 : 20;
}

// Its Speed at its stage for the moves whose power comes from it; 0 = not read.
static long stage_speed(const struct pd_bn_mon* m) {
    return m->hasStats && m->stats[2] > 0 ? staged(m->stats[2], m->stages[2]) : 0;
}

static int ruled_power(enum pd_bn_power rule, int base, int use, const struct pd_bn_mon* user, const struct pd_bn_mon* target,
                       bool low) {
    switch (rule) {
    case PD_BN_POW_FACADE:
        return user->status == PD_BN_BRN || user->status == PD_BN_PSN || user->status == PD_BN_TOX || user->status == PD_BN_PAR
                   ? base * 2 : base;
    case PD_BN_POW_ERUPTION: {
        if (user->maxHp <= 0) return base;
        int p = base * user->hp / user->maxHp;
        return p < 1 ? 1 : p;
    }
    case PD_BN_POW_FLAIL: return flail_power(user);
    case PD_BN_POW_MAGNITUDE: return low ? 10 : 150;
    case PD_BN_POW_SMELLINGSALT: return target->status == PD_BN_PAR ? base * 2 : base;
    // Rollout doubles over five turns in a row, then starts over; Fury Cutter doubles until it's used 5 times (160 at most).
    case PD_BN_POW_ROLLOUT: return base << ((use - 1) % 5);
    case PD_BN_POW_FURY_CUTTER: {
        int p = base << (use - 1 > 4 ? 4 : use - 1);
        return p > 160 ? 160 : p;
    }
    case PD_BN_POW_WAKE_UP_SLAP: return target->status == PD_BN_SLP ? base * 2 : base;
    case PD_BN_POW_BRINE: return target->maxHp > 0 && target->hp * 2 <= target->maxHp ? base * 2 : base;
    case PD_BN_POW_WRING_OUT: {
        int p = target->maxHp <= 0 ? 1 : 120 * target->hp / target->maxHp + (generation() <= 4 ? 1 : 0);
        return p < 1 ? 1 : p;
    }
    case PD_BN_POW_GYRO_BALL: {
        long u = stage_speed(user), t = stage_speed(target);
        if (!u || !t) return 0;
        long p = 25 * t / u + 1;
        return p > 150 ? 150 : (int) p;
    }
    case PD_BN_POW_ELECTRO_BALL: {
        long u = stage_speed(user), t = stage_speed(target);
        if (!u || !t) return 0;
        long k = u / t;
        return k >= 4 ? 150 : k == 3 ? 120 : k == 2 ? 80 : k == 1 ? 60 : 40;
    }
    case PD_BN_POW_HEX: return target->status != PD_BN_OK ? base * 2 : base;
    case PD_BN_POW_VENOSHOCK: return target->status == PD_BN_PSN || target->status == PD_BN_TOX ? base * 2 : base;
    // No held item reads the same as one that wasn't read: twice the power only as the high end of the range.
    case PD_BN_POW_ACROBATICS: return !low && !user->heldItem ? base * 2 : base;
    case PD_BN_POW_STORED_POWER: {
        int up = 0;
        for (int i = 0; i < 5; i++) up += user->stages[i] > 0 ? user->stages[i] : 0;
        return base + 20 * up;
    }
    case PD_BN_POW_ECHOED_VOICE: return base * use > 200 ? 200 : base * use;
    default: return base; // PAYBACK's double is the turn order's to tell
    }
}

static int chart_pct(const struct pd_game* g, int move, const struct pd_bn_mon* def) {
    int type = pd_move_type(g, move);
    if (type < 0 || type == PD_TYPE_NONE) return 100;
    return pd_type_multiplier_pct(g, type, def->type1, def->type2);
}

struct use { long min, max; bool ok; };

static struct use fixed_damage(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, int move,
                               const struct pd_bn_effect* fx) {
    struct use u = { 0, 0, true };
    if (chart_pct(g, move, def) == 0) return u;
    long level = att->level, hp = def->hp;
    switch (fx->fixed) {
    case PD_BN_FIX_AMOUNT: u.min = u.max = fx->amount; break;
    case PD_BN_FIX_LEVEL: u.min = u.max = level; break;
    case PD_BN_FIX_PSYWAVE: u.min = level / 2 < 1 ? 1 : level / 2, u.max = level * 3 / 2; break;
    case PD_BN_FIX_ENDEAVOR: u.min = u.max = hp - att->hp < 0 ? 0 : hp - att->hp; break;
    case PD_BN_FIX_USER_HP: u.min = u.max = att->hp < 0 ? 0 : att->hp; break;
    case PD_BN_FIX_HALF_HP: u.min = u.max = hp <= 0 ? 0 : hp / 2 < 1 ? 1 : hp / 2; break;
    default: break;
    }
    return u;
}

// One hit at [power] with the [roll] (85 lowest, 100 highest), in Gen 3's order and rounding: never 0 for a hit that lands.
static long hit(int level, int power, long atk, long dfn, bool stab, int pct, int roll, bool crit) {
    long base = ((2L * level / 5 + 2) * power * atk / dfn) / 50 + 2;
    if (crit) base *= 2; // always a critical hit: 2x up to Gen 5
    long d = (stab ? base * 3 / 2 : base) * pct / 100 * roll / 100;
    return d < 1 ? 1 : d;
}

static struct use formula_damage(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, int move,
                                 const struct pd_bn_effect* fx, int use) {
    struct use none = { 0, 0, false };
    int power = pd_move_power(g, move);
    bool ruled = fx->power == PD_BN_POW_FLAIL || fx->power == PD_BN_POW_MAGNITUDE || fx->power == PD_BN_POW_GYRO_BALL ||
                 fx->power == PD_BN_POW_WRING_OUT || fx->power == PD_BN_POW_ELECTRO_BALL;
    if (power <= 1 && !ruled) return none;
    int kind = pd_move_category(g, move);
    if (kind != PD_MOVE_PHYSICAL && kind != PD_MOVE_SPECIAL) return none;
    if (!att->hasStats || !def->hasStats) return none;
    // Future Sight's damage lands typeless (no matchup, no same-type bonus) up to Gen 4.
    bool typeless = fx->delayed && generation() <= 4;
    int pct = typeless ? 100 : chart_pct(g, move, def);
    int ai = kind == PD_MOVE_PHYSICAL ? 0 : 3, di = kind == PD_MOVE_PHYSICAL || fx->hitsDefense ? 1 : 4;
    const struct pd_bn_mon* swinger = fx->targetAttack ? def : att; // Foul Play swings the target's own Attack
    long atk = staged(swinger->stats[ai], swinger->stages[ai]);
    long dfn = staged(def->stats[di], def->stages[di]);
    if (dfn < 1) dfn = 1;
    // Up to Gen 4 a move that faints its user halves the target's Defense first.
    if (fx->selfFaint && generation() <= 4) dfn = dfn / 2 < 1 ? 1 : dfn / 2;
    struct use zero = { 0, 0, true };
    if (pct == 0) return zero;
    int type = pd_move_type(g, move);
    bool stab = !typeless && (type == att->type1 || type == att->type2);
    int lowPower = ruled_power(fx->power, power, use, att, def, true);
    int highPower = ruled_power(fx->power, power, use, att, def, false);
    if (lowPower <= 0 || highPower <= 0) return none;
    struct use u = { 0, 0, true };
    if (fx->tripleKick) {
        for (int i = 1; i <= fx->hitsMax; i++) {
            u.min += hit(att->level, highPower * i, atk, dfn, stab, pct, 85, fx->alwaysCrit);
            u.max += hit(att->level, highPower * i, atk, dfn, stab, pct, 100, fx->alwaysCrit);
        }
    } else {
        u.min = hit(att->level, lowPower, atk, dfn, stab, pct, 85, fx->alwaysCrit) * fx->hitsMin;
        u.max = hit(att->level, highPower, atk, dfn, stab, pct, 100, fx->alwaysCrit) * fx->hitsMax;
    }
    return u;
}

// The [use]-th use in a row on the defender at the HP it has (useDamage).
static struct use use_damage(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, int move,
                             const struct pd_bn_effect* fx, int use) {
    struct use zero = { 0, 0, true };
    if (fx->condition == PD_BN_COND_TARGET_ASLEEP && def->status != PD_BN_SLP) return zero;
    if (fx->condition == PD_BN_COND_USER_ASLEEP && att->status != PD_BN_SLP) return zero;
    if (fx->condition == PD_BN_COND_FIRST_TURN && use > 1) return zero;
    struct use raw = fx->fixed != PD_BN_FIX_NONE ? fixed_damage(g, att, def, move, fx) : formula_damage(g, att, def, move, fx, use);
    if (!raw.ok) return raw;
    // False Swipe leaves 1 HP.
    if (fx->leavesOne) {
        long cap = def->hp - 1L;
        if (raw.min > cap) raw.min = cap;
        if (raw.max > cap) raw.max = cap;
        if (raw.min < 0) raw.min = 0;
        if (raw.max < 0) raw.max = 0;
    }
    return raw;
}

// The user after a use of a move that lowers its own stats (Overheat, Superpower).
static void after_use(struct pd_bn_mon* user, const struct pd_bn_effect* fx) {
    for (int i = 0; i < 5; i++)
        if (fx->selfDrops & (1 << i)) {
            user->stages[i] -= fx->selfDropBy;
            if (user->stages[i] < -6) user->stages[i] = -6;
        }
}

#define MAX_USES_COUNTED 12

bool pd_bn_damage(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, int move, struct pd_bn_range* out) {
    memset(out, 0, sizeof *out);
    if (move <= 0 || def->maxHp <= 0 || att->level < 1 || att->level > 100) return false;
    const struct pd_bn_effect fx = pd_bn_effect_of(g, move);
    out->fx = fx;
    if (fx.unknownDamage) return false;
    if (fx.ohko) {
        // The whole HP left, or nothing when the user is the lower level (or the type can't touch it).
        if (att->level < def->level || chart_pct(g, move, def) == 0) return true;
        out->minPct = out->maxPct = 100;
        out->mayKnockOut = def->hp > 0;
        out->hitsMin = 1;
        out->hitsMax = PD_BN_NEVER;
        return true;
    }
    struct use first = use_damage(g, att, def, move, &fx, 1);
    if (!first.ok) return false;
    long hp = def->maxHp, left = def->hp;
    bool cantKo = fx.fixed == PD_BN_FIX_ENDEAVOR || fx.leavesOne;
    out->cantKo = cantKo;
    if (first.max <= 0) return true;
    out->minPct = (int) (first.min * 100 / hp);
    out->maxPct = (int) ((first.max * 100 + hp - 1) / hp);
    out->knocksOut = !cantKo && def->hp >= 1 && def->hp <= first.min;
    out->mayKnockOut = !cantKo && def->hp > first.min && def->hp <= first.max;
    // Uses to a KO, each on the HP and the user's stages it would meet.
    for (int low = 0; low < 2; low++) {
        int n = PD_BN_NEVER;
        if (left <= 0) n = 0;
        else if (!cantKo) {
            long hpLeft = left;
            struct pd_bn_mon user = *att, target = *def;
            for (int k = 1; k <= MAX_USES_COUNTED; k++) {
                target.hp = (int) hpLeft;
                struct use d = use_damage(g, &user, &target, move, &fx, k);
                if (!d.ok) break;
                long dealt = low ? d.min : d.max;
                if (dealt <= 0) break;
                hpLeft -= dealt;
                if (hpLeft <= 0) {
                    n = k;
                    break;
                }
                after_use(&user, &fx);
            }
        }
        if (low) out->hitsMax = n;
        else out->hitsMin = n;
    }
    return true;
}

void pd_bn_words(char* out, size_t n, const struct pd_bn_range* d, bool withHits) {
    char label[24], hits[24] = "";
    if (d->knocksOut) snprintf(label, sizeof label, "%s", pd_tr("KO"));
    else if (d->mayKnockOut) snprintf(label, sizeof label, "%s", pd_tr("KO?"));
    else if (d->minPct == d->maxPct) snprintf(label, sizeof label, "%d%%", d->minPct);
    else snprintf(label, sizeof label, "%d-%d%%", d->minPct, d->maxPct);
    const struct pd_bn_effect* e = &d->fx;
    int turns = pd_bn_turns(d->hitsMin, e);
    if (!withHits) hits[0] = 0;
    else if (e->selfFaint) snprintf(hits, sizeof hits, "%s", pd_tr("SELF-KO"));
    else if (e->ohko) snprintf(hits, sizeof hits, "%s", pd_tr("OHKO"));
    else if (d->cantKo) snprintf(hits, sizeof hits, "%s", pd_tr("CAN'T KO"));
    else if (e->condition == PD_BN_COND_FIRST_TURN) snprintf(hits, sizeof hits, "%s", pd_tr("1ST TURN"));
    else if (e->condition == PD_BN_COND_NOT_HIT_FIRST) snprintf(hits, sizeof hits, "%s", pd_tr("IF NOT HIT"));
    else if (e->delayed) snprintf(hits, sizeof hits, "%s", pd_tr("LANDS LATER"));
    else if (e->any && d->maxPct > 0 && turns > d->hitsMin && d->hitsMin <= 4)
        snprintf(hits, sizeof hits, pd_tr(d->hitsMin == d->hitsMax ? "%d TURNS" : "%d TURNS?"), turns);
    else if (d->hitsMin > 1 && d->hitsMin <= 4)
        snprintf(hits, sizeof hits, pd_tr(d->hitsMin == d->hitsMax ? "%dHKO" : "%dHKO?"), d->hitsMin);
    if (hits[0]) snprintf(out, n, "%s %s", label, hits);
    else snprintf(out, n, "%s", label);
}

bool pd_bn_racing(const struct pd_bn_range* r) {
    return !r->fx.selfFaint && !r->fx.ohko && !r->cantKo && r->hitsMax > 0 && !r->fx.delayed &&
           r->fx.condition != PD_BN_COND_FIRST_TURN && r->fx.condition != PD_BN_COND_NOT_HIT_FIRST;
}

// --- who moves first, the BEST move, the hardest hit ---

long pd_bn_speed(const struct pd_bn_mon* m) {
    if (!m->hasStats || m->stats[2] <= 0) return -1;
    long s = staged(m->stats[2], m->stages[2]);
    return m->status == PD_BN_PAR ? s / 4 : s; // paralysis quarters it up to Gen 6
}

enum pd_bn_order pd_bn_turn_order(const struct pd_bn_mon* you, const struct pd_bn_mon* foe) {
    long a = pd_bn_speed(you), b = pd_bn_speed(foe);
    if (a < 0 || b < 0) return PD_BN_ORDER_UNKNOWN;
    return a > b ? PD_BN_YOU_FIRST : a < b ? PD_BN_FOE_FIRST : PD_BN_TIE;
}

static int accuracy_of(const struct pd_game* g, int move) {
    int a = pd_move_accuracy(g, move);
    return a > 0 ? a : 100;
}

int pd_bn_best_move(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def) {
    int best = -1, count = 0;
    struct pd_bn_range bestR = { 0 }; // read only once best is set; GCC 11 can't tell
    int bestAcc = 0;
    for (int i = 0; i < 4; i++) {
        if (att->moves[i] <= 0 || att->pp[i] <= 0) continue;
        struct pd_bn_range r;
        if (!pd_bn_damage(g, att, def, att->moves[i], &r) || r.maxPct <= 0 || !pd_bn_racing(&r)) continue;
        int acc = accuracy_of(g, att->moves[i]);
        count++;
        // The fewest turns at the lowest rolls, then at the highest, the surer, the higher crit, the bigger lowest roll.
        int tMax = pd_bn_turns(r.hitsMax, &r.fx), tMin = pd_bn_turns(r.hitsMin, &r.fx);
        if (best >= 0) {
            int bMax = pd_bn_turns(bestR.hitsMax, &bestR.fx), bMin = pd_bn_turns(bestR.hitsMin, &bestR.fx);
            if (tMax != bMax) { if (tMax > bMax) continue; }
            else if (tMin != bMin) { if (tMin > bMin) continue; }
            else if (acc != bestAcc) { if (acc < bestAcc) continue; }
            else if (r.fx.highCrit != bestR.fx.highCrit) { if (!r.fx.highCrit) continue; }
            else if (r.minPct <= bestR.minPct) continue;
        }
        best = i;
        bestR = r;
        bestAcc = acc;
    }
    return count >= 2 ? best : -1;
}

int pd_bn_hardest_hit(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, struct pd_bn_range* out) {
    int best = -1;
    for (int i = 0; i < 4; i++) {
        if (att->moves[i] <= 0 || att->pp[i] == 0) continue;
        struct pd_bn_range r;
        if (!pd_bn_damage(g, att, def, att->moves[i], &r)) continue;
        if (best < 0 || r.maxPct > out->maxPct) {
            best = i;
            *out = r;
        }
    }
    return best;
}

// The attacker's best move in a race over turns (raceThreat): the fewest turns at the highest rolls, then the biggest hit.
struct threat { int slot, turns, uses; struct pd_bn_range range; };

static bool race_threat(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, struct threat* out) {
    bool any = false;
    for (int i = 0; i < 4; i++) {
        if (att->moves[i] <= 0 || att->pp[i] == 0) continue;
        struct pd_bn_range r;
        if (!pd_bn_damage(g, att, def, att->moves[i], &r) || r.maxPct <= 0) continue;
        struct threat t = { i, 0, 0, r };
        if (pd_bn_racing(&r)) t.turns = pd_bn_turns(r.hitsMin, &r.fx), t.uses = r.hitsMin;
        else if (r.fx.selfFaint && (r.knocksOut || r.mayKnockOut)) t.turns = 1, t.uses = 1;
        else continue;
        if (!any || t.turns < out->turns || (t.turns == out->turns && r.maxPct > out->range.maxPct)) *out = t;
        any = true;
    }
    return any;
}

// Whether your move goes before its move: a higher priority, or the same and faster (-1: a speed tie or unread).
static int move_goes_first(const struct pd_game* g, const struct pd_bn_mon* you, int yourMove, const struct pd_bn_mon* foe, int foeMove) {
    int mine = pd_move_priority(g, yourMove), theirs = pd_move_priority(g, foeMove);
    if (mine != theirs) return mine > theirs;
    enum pd_bn_order o = pd_bn_turn_order(you, foe);
    return o == PD_BN_YOU_FIRST ? 1 : o == PD_BN_FOE_FIRST ? 0 : -1;
}

// --- the race (BattleRace.kt) ---

struct racer {
    struct pd_bn_mon mon;
    int move;
    struct pd_bn_effect fx;
    int uses;
    bool charged, resting, hitThisTurn;
    long pending;
    int pendingIn;
};

struct race_end { bool ok, win; int margin; };

#define RACE_TURNS 30

static void act(const struct pd_game* g, struct racer* a, struct racer* d, bool low, bool second) {
    (void) second;
    if (a->mon.hp <= 0 || d->mon.hp <= 0) return;
    const struct pd_bn_effect* fx = &a->fx;
    if (a->resting) {
        a->resting = false;
        return;
    }
    if (fx->charge > 0 && !a->charged) {
        a->charged = true;
        return;
    }
    a->charged = false;
    a->uses++;
    // Future Sight: the damage lands two turns on (one waiting at a time).
    if (fx->delayed) {
        if (a->pending < 0) {
            struct use u = use_damage(g, &a->mon, &d->mon, a->move, fx, a->uses);
            if (!u.ok) return;
            a->pending = low ? u.min : u.max;
            a->pendingIn = 2;
        }
        return;
    }
    struct use u = use_damage(g, &a->mon, &d->mon, a->move, fx, a->uses);
    if (!u.ok) return;
    long dmg = low ? u.min : u.max;
    if (fx->condition == PD_BN_COND_NOT_HIT_FIRST && a->hitThisTurn) dmg = 0;
    if (fx->power == PD_BN_POW_REVENGE && a->hitThisTurn) dmg *= 2;
    long dealt = dmg > d->mon.hp ? d->mon.hp : dmg;
    d->mon.hp -= (int) dealt;
    if (dealt > 0) d->hitThisTurn = true;
    long hp = a->mon.hp;
    if (fx->selfFaint) hp = 0;
    if (fx->recoilDiv > 0 && dealt > 0) hp -= dealt / fx->recoilDiv < 1 ? 1 : dealt / fx->recoilDiv;
    if (fx->drains && dealt > 0) {
        hp += dealt / 2 < 1 ? 1 : dealt / 2;
        if (hp > a->mon.maxHp) hp = a->mon.maxHp;
    }
    a->mon.hp = hp < 0 ? 0 : (int) hp;
    after_use(&a->mon, fx);
    if (fx->recharge > 0 && d->mon.hp > 0) a->resting = true;
}

static void land_pending(struct racer* r, struct racer* target) {
    if (r->pending < 0) return;
    if (--r->pendingIn > 0) return;
    long dealt = r->pending > target->mon.hp ? target->mon.hp : r->pending;
    target->mon.hp -= (int) dealt;
    r->pending = -1;
}

static struct race_end race(const struct pd_game* g, const struct pd_bn_mon* you, int yourMove, const struct pd_bn_mon* foe,
                            int foeMove, int youFirst, bool worst, bool freeHit) {
    struct race_end none = { false, false, 0 };
    if (you->hp <= 0 || foe->hp <= 0 || you->maxHp <= 0 || foe->maxHp <= 0) return none;
    struct racer a = { *you, yourMove, pd_bn_effect_of(g, yourMove), 0, false, false, false, -1, 0 };
    struct racer b = { *foe, foeMove, pd_bn_effect_of(g, foeMove), 0, false, false, false, -1, 0 };
    bool first = youFirst < 0 ? !worst : youFirst == 1;
    if (freeHit) act(g, &b, &a, !worst, false);
    for (int turn = 1; turn <= RACE_TURNS; turn++) {
        a.hitThisTurn = b.hitThisTurn = false;
        if (a.mon.hp <= 0 || b.mon.hp <= 0) break;
        if (first) {
            act(g, &a, &b, worst, false);
            act(g, &b, &a, !worst, true);
        } else {
            act(g, &b, &a, !worst, false);
            act(g, &a, &b, worst, true);
        }
        land_pending(&a, &b);
        land_pending(&b, &a);
        if (a.mon.hp <= 0 || b.mon.hp <= 0) break;
    }
    struct race_end end = { true, b.mon.hp <= 0 && a.mon.hp > 0, 0 };
    if (end.win) end.margin = a.mon.hp * 100 / you->maxHp;
    else {
        int m = b.mon.hp * 100 / foe->maxHp;
        end.margin = -(m < 1 ? 1 : m);
    }
    return end;
}

// --- a turn's outcome (moveWhatIf) ---

static enum pd_bn_outcome outcome_of(const struct pd_bn_range* back) {
    return back->knocksOut ? PD_BN_OUT_FAINT : back->mayKnockOut ? PD_BN_OUT_MAY_FAINT : PD_BN_OUT_SURVIVE;
}

enum pd_bn_outcome pd_bn_move_outcome(const struct pd_game* g, const struct pd_bn_mon* you, const struct pd_bn_mon* foe, int slot,
                                      bool speedKnown) {
    int move = you->moves[slot];
    if (move <= 0) return PD_BN_OUT_NONE;
    struct pd_bn_range dealt;
    bool hasDealt = pd_bn_damage(g, you, foe, move, &dealt);
    int mine = pd_move_priority(g, move);
    enum pd_bn_order order = speedKnown ? pd_bn_turn_order(you, foe) : PD_BN_ORDER_UNKNOWN;
    // A charging move, or a delayed hit, is never a KO before the foe moves.
    bool ko = hasDealt && dealt.fx.charge == 0 && !dealt.fx.delayed && dealt.knocksOut;
#define FIRST_OVER(p) (mine > (p) || (mine == (p) && order == PD_BN_YOU_FIRST))
    struct pd_bn_range back;
    if (pd_bn_hardest_hit(g, foe, you, &back) < 0) {
        if (!hasDealt) return PD_BN_OUT_NONE;
        // The foe's moves unread: first by priority over a plain move's 0.
        bool first = true, anyReply = false;
        for (int i = 0; i < 4; i++)
            if (foe->moves[i] > 0 && foe->pp[i] != 0) {
                anyReply = true;
                first = first && FIRST_OVER(pd_move_priority(g, foe->moves[i]));
            }
        if (!anyReply) first = FIRST_OVER(0);
        return dealt.fx.selfFaint ? PD_BN_OUT_FAINT : first && ko ? PD_BN_OUT_KO_FIRST : PD_BN_OUT_NONE;
    }
    // A move that faints its user ends your side of the turn whatever it does to the foe.
    if (hasDealt && dealt.fx.selfFaint) return PD_BN_OUT_FAINT;
    enum pd_bn_outcome worst = PD_BN_OUT_NONE;
    for (int i = 0; i < 4; i++) {
        if (foe->moves[i] <= 0 || foe->pp[i] == 0) continue;
        enum pd_bn_outcome o;
        struct pd_bn_range r;
        if (ko && FIRST_OVER(pd_move_priority(g, foe->moves[i]))) o = PD_BN_OUT_KO_FIRST;
        else if (pd_bn_damage(g, foe, you, foe->moves[i], &r)) o = outcome_of(&r);
        else o = PD_BN_OUT_SURVIVE;
        if (o > worst) worst = o;
    }
#undef FIRST_OVER
    return worst != PD_BN_OUT_NONE ? worst : outcome_of(&back);
}

// --- a switch-in (switchRank) ---

// The battler's BEST move (bestPick), else its biggest racing hit: its place, -1 none.
static int pick_move(const struct pd_game* g, const struct pd_bn_mon* m, const struct pd_bn_mon* foe, struct pd_bn_range* out) {
    int i = pd_bn_best_move(g, m, foe);
    if (i >= 0 && pd_bn_damage(g, m, foe, m->moves[i], out)) return i;
    int best = -1;
    for (int k = 0; k < 4; k++) {
        if (m->moves[k] <= 0 || m->pp[k] == 0) continue;
        struct pd_bn_range r;
        if (!pd_bn_damage(g, m, foe, m->moves[k], &r) || !pd_bn_racing(&r)) continue;
        if (best < 0 || r.maxPct > out->maxPct) best = k, *out = r;
    }
    return best;
}

struct pd_bn_rank pd_bn_switch_rank(const struct pd_game* g, const struct pd_bn_mon* mate, const struct pd_bn_mon* foe, bool staying) {
    struct pd_bn_rank none = { false, 0, 0, 0, 0 };
    if (mate->hp <= 0 || !mate->hasStats) return none;
    struct pd_bn_range dealt;
    int slot = pick_move(g, mate, foe, &dealt);
    if (slot < 0 || dealt.maxPct <= 0 || dealt.hitsMax <= 0) return none;
    int hits = pd_bn_turns(dealt.hitsMax, &dealt.fx);
    struct pd_bn_rank close = { true, 2, 0, hits, dealt.maxPct };
    struct threat back;
    if (!race_threat(g, foe, mate, &back) || back.range.maxPct <= 0) return close;
    // It faints from the foe's hit as it comes in (none for the one staying in).
    if (!staying && back.turns <= 1 && (back.range.knocksOut || back.range.mayKnockOut) && back.range.fx.charge == 0)
        return (struct pd_bn_rank) { true, 0, back.turns - 1, hits, dealt.maxPct };
    int first = move_goes_first(g, mate, mate->moves[slot], foe, foe->moves[back.slot]);
    struct race_end worst = race(g, mate, mate->moves[slot], foe, foe->moves[back.slot], first, true, !staying);
    struct race_end best = race(g, mate, mate->moves[slot], foe, foe->moves[back.slot], first, false, !staying);
    if (!worst.ok || !best.ok) return close;
    int tier = worst.win ? 3 : best.win ? 2 : 1;
    return (struct pd_bn_rank) { true, tier, worst.margin, hits, dealt.maxPct };
}

int pd_bn_rank_cmp(const struct pd_bn_rank* a, const struct pd_bn_rank* b) {
    if (a->tier != b->tier) return a->tier < b->tier ? -1 : 1;
    if (a->margin != b->margin) return a->margin < b->margin ? -1 : 1;
    if (a->hits != b->hits) return a->hits > b->hits ? -1 : 1;
    if (a->dealtPct != b->dealtPct) return a->dealtPct < b->dealtPct ? -1 : 1;
    return 0;
}

// --- the coach (coachPlan) ---

struct pd_bn_plan pd_bn_coach_plan(const struct pd_game* g, const struct pd_bn_mon* you, const struct pd_bn_mon* foe) {
    struct pd_bn_plan plan = { 0 };
    // The BEST move, or the only damaging one with PP (no choice to make, but the race still says who wins).
    int i = pd_bn_best_move(g, you, foe);
    if (i < 0) {
        int only = -1, count = 0;
        for (int k = 0; k < 4; k++) {
            struct pd_bn_range r;
            if (you->moves[k] > 0 && you->pp[k] > 0 && pd_bn_damage(g, you, foe, you->moves[k], &r) && pd_bn_racing(&r) && r.maxPct > 0)
                only = k, count++;
        }
        if (count != 1) return plan;
        i = only;
    }
    int move = you->moves[i];
    struct pd_bn_range d;
    if (!pd_bn_damage(g, you, foe, move, &d)) return plan;
    // Past a few hits, heals and switches change it: no plan.
    if (d.hitsMax <= 0 || pd_bn_turns(d.hitsMax, &d.fx) > PD_BN_COACH_MAX_HITS) return plan;
    enum pd_bn_order order = pd_bn_turn_order(you, foe);
    int mine = pd_move_priority(g, move), theirs = 0;
    bool anyFoeMove = false;
    for (int k = 0; k < 4; k++)
        if (foe->moves[k] > 0 && foe->pp[k] != 0) {
            int p = pd_move_priority(g, foe->moves[k]);
            if (!anyFoeMove || p > theirs) theirs = p;
            anyFoeMove = true;
        }
    int first = mine != theirs ? mine > theirs : order == PD_BN_ORDER_UNKNOWN || order == PD_BN_TIE ? -1 : order == PD_BN_YOU_FIRST;
    int acc = pd_move_accuracy(g, move);
    plan.valid = true;
    plan.slot = i;
    plan.move = move;
    plan.first = first;
    plan.accuracy = acc >= 1 && acc <= 99 ? acc : 100;
    plan.foeHits = -1;
    if (d.knocksOut && first == 1 && d.fx.charge == 0) {
        plan.hits = 1;
        plan.verdict = PD_BN_KO_NOW;
        return plan;
    }
    plan.hits = d.hitsMax;
    struct threat back;
    if (!race_threat(g, foe, you, &back) || back.range.maxPct <= 0) {
        plan.verdict = PD_BN_UNKNOWN;
        return plan;
    }
    // The race played out turn by turn, the rolls against you and then for you.
    int raceFirst = move_goes_first(g, you, move, foe, foe->moves[back.slot]);
    struct race_end worst = race(g, you, move, foe, foe->moves[back.slot], raceFirst, true, false);
    struct race_end best = race(g, you, move, foe, foe->moves[back.slot], raceFirst, false, false);
    plan.verdict = worst.ok && worst.win ? PD_BN_WINS : best.ok && !best.win ? PD_BN_LOSES : PD_BN_CLOSE;
    plan.foeHits = back.uses;
    return plan;
}
