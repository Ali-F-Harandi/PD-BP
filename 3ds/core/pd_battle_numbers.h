// The battle's numbers (the app's DamageRange.kt, MoveEffects.kt, BattleRace.kt and BattleNumbers.kt; keep in sync): how
// much of the foe's HP a move takes, who moves first, the BEST move, how a turn would end, how good a switch-in is and the
// BATTLE COACH's plan. Gen 3's rules (the GBA games whose moves are the original games', pd_move_effect_name), or Gen 4's
// and 5's for a DS game (pd_bn_rules: its moves' effects from the cart): critical hits, abilities, held items, weather,
// screens and burns left out, as in the app.
#ifndef PD_BATTLE_NUMBERS_H
#define PD_BATTLE_NUMBERS_H

#include <stdbool.h>
#include <stddef.h>

#include "pd_game.h"
#include "pd_snapshot.h"

enum pd_bn_status { PD_BN_OK, PD_BN_SLP, PD_BN_PSN, PD_BN_BRN, PD_BN_FRZ, PD_BN_PAR, PD_BN_TOX };

// A Pokémon as the numbers see it (the app's MonView): stats in Attack, Defense, Speed, Sp. Atk, Sp. Def order with their
// stages (-6..+6), a move with no PP left is never used.
struct pd_bn_mon {
    const char* name;
    int species, level, hp, maxHp;
    int type1, type2;
    int status;
    bool hasStats;
    int stats[5], stages[5];
    int moves[4], pp[4];
    int heldItem;
};

// A backend whose games run later rules (battleGeneration 4 / 5): each move's effect from its own record (dsMoveEffect:
// the number, then Gen 5's hit count and recoil / drain share). NULL (the default) = Gen 3's.
struct pd_bn_rules {
    int generation;
    bool (*effect)(int move, int* number, int* hits, int* drain);
};
extern const struct pd_bn_rules* pd_bn_rules;

// A battler as the battle has it (its stages where hasFacts).
void pd_bn_from_battler(const struct pd_game* g, struct pd_bn_mon* out, const struct pd_battle_mon* b);
// A party Pokémon as it would come in (asBattler): its party stats at no stage; false where they weren't read.
bool pd_bn_from_party(const struct pd_game* g, struct pd_bn_mon* out, const struct pd_mon* m);

enum pd_bn_fixed { PD_BN_FIX_NONE, PD_BN_FIX_AMOUNT, PD_BN_FIX_LEVEL, PD_BN_FIX_HALF_HP, PD_BN_FIX_PSYWAVE, PD_BN_FIX_ENDEAVOR,
                  PD_BN_FIX_USER_HP };
enum pd_bn_power {
    PD_BN_POW_NONE, PD_BN_POW_FACADE, PD_BN_POW_ERUPTION, PD_BN_POW_FLAIL, PD_BN_POW_MAGNITUDE, PD_BN_POW_SMELLINGSALT,
    PD_BN_POW_ROLLOUT, PD_BN_POW_FURY_CUTTER, PD_BN_POW_REVENGE,
    // The DS games' own.
    PD_BN_POW_WAKE_UP_SLAP, PD_BN_POW_BRINE, PD_BN_POW_WRING_OUT, PD_BN_POW_GYRO_BALL, PD_BN_POW_ELECTRO_BALL,
    PD_BN_POW_PAYBACK, PD_BN_POW_HEX, PD_BN_POW_VENOSHOCK, PD_BN_POW_ACROBATICS, PD_BN_POW_STORED_POWER,
    PD_BN_POW_ECHOED_VOICE,
};
enum pd_bn_cond { PD_BN_COND_NONE, PD_BN_COND_TARGET_ASLEEP, PD_BN_COND_USER_ASLEEP, PD_BN_COND_NOT_HIT_FIRST, PD_BN_COND_FIRST_TURN };

// What a move does past a plain hit (MoveEffect); none = a plain hit.
struct pd_bn_effect {
    bool any;
    bool selfFaint, ohko, tripleKick, unknownDamage, drains, leavesOne, delayed, highCrit;
    bool alwaysCrit, targetAttack, hitsDefense; // Storm Throw; Foul Play; Psyshock
    enum pd_bn_fixed fixed;
    int amount, hitsMin, hitsMax, charge, recharge, recoilDiv;
    int selfDrops, selfDropBy; // a bit per stat (Attack 1 ... Sp. Def 16)
    enum pd_bn_power power;
    enum pd_bn_cond condition;
};
struct pd_bn_effect pd_bn_effect_of(const struct pd_game* g, int move);

#define PD_BN_NEVER 0x7fffffff // hits / turns that never come

// A move's damage on a foe (DamageRange): the roll's shares of its full HP, whether it faints it at the lowest / only the
// highest roll, the uses to faint it from the HP it has left (highest rolls / lowest).
struct pd_bn_range {
    int minPct, maxPct;
    bool knocksOut, mayKnockOut, cantKo;
    int hitsMin, hitsMax;
    struct pd_bn_effect fx;
};
bool pd_bn_damage(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, int move, struct pd_bn_range* out);
int pd_bn_turns(int uses, const struct pd_bn_effect* fx);
// "40-47% 2HKO" / "KO" ... (DamageRange.label, then hitsLabel where [hits]), translated.
void pd_bn_words(char* out, size_t n, const struct pd_bn_range* d, bool hits);
bool pd_bn_racing(const struct pd_bn_range* r);

enum pd_bn_order { PD_BN_ORDER_UNKNOWN, PD_BN_YOU_FIRST, PD_BN_FOE_FIRST, PD_BN_TIE };
long pd_bn_speed(const struct pd_bn_mon* m); // -1 where unread
enum pd_bn_order pd_bn_turn_order(const struct pd_bn_mon* you, const struct pd_bn_mon* foe);
// BEST: the place of the move that faints the defender soonest, -1 with fewer than two to choose from.
int pd_bn_best_move(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def);
// The attacker's hardest hit this turn: its move's place (-1 none) and range.
int pd_bn_hardest_hit(const struct pd_game* g, const struct pd_bn_mon* att, const struct pd_bn_mon* def, struct pd_bn_range* out);

// How a turn would end for your side (TurnOutcome), worst last.
enum pd_bn_outcome { PD_BN_OUT_NONE, PD_BN_OUT_KO_FIRST, PD_BN_OUT_SURVIVE, PD_BN_OUT_MAY_FAINT, PD_BN_OUT_FAINT };
// Using your move [slot] on the foe (moveWhatIf); speedKnown false (SPOILERS): only priority says who's first.
enum pd_bn_outcome pd_bn_move_outcome(const struct pd_game* g, const struct pd_bn_mon* you, const struct pd_bn_mon* foe, int slot,
                                      bool speedKnown);

// How good a switch-in is (SwitchRank): tier 3 wins the race, 2 too close, 1 loses, 0 faints coming in; valid false where
// it can't be worked out. [staying]: the one already out (no free hit).
struct pd_bn_rank {
    bool valid;
    int tier, margin, hits, dealtPct;
};
struct pd_bn_rank pd_bn_switch_rank(const struct pd_game* g, const struct pd_bn_mon* mate, const struct pd_bn_mon* foe, bool staying);
int pd_bn_rank_cmp(const struct pd_bn_rank* a, const struct pd_bn_rank* b);

enum pd_bn_verdict { PD_BN_KO_NOW, PD_BN_WINS, PD_BN_LOSES, PD_BN_CLOSE, PD_BN_UNKNOWN };
#define PD_BN_COACH_MAX_HITS 6
// The coach's line (CoachPlan): the move, its hits, the foe's hits on you (-1 unread), who's first (-1 unknown), how the
// race goes, the move's accuracy.
struct pd_bn_plan {
    bool valid;
    int slot, move, hits, foeHits, first, accuracy;
    enum pd_bn_verdict verdict;
};
struct pd_bn_plan pd_bn_coach_plan(const struct pd_game* g, const struct pd_bn_mon* you, const struct pd_bn_mon* foe);

#endif
