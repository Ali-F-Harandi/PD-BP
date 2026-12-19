// SPOILERS (the app's Spoilers.kt, docs/plans/spoiler-free.md, keep in sync): with HIDE the companion shows only what the
// game has shown the player, and the rest as "???". The one check every screen asks.
//
// Seen: the save's Pokédex seen marks, every species the companion read in that game (party, boxes, battles: the games
// whose Pokédex isn't read), and what the player tapped open (pd_spoil_reveal_*). The host keeps the choice, that list and
// the reveals per game (pd_spoil_text / pd_spoil_parse) and feeds each sample (pd_spoil_sample). Never answered = SHOW:
// nothing changes. A host that doesn't keep them (the 3DS port) leaves pd_spoil at UNANSWERED.
#ifndef PD_SPOILERS_H
#define PD_SPOILERS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_game.h"
#include "pd_snapshot.h"

enum { PD_SPOIL_UNANSWERED = -1, PD_SPOIL_SHOW = 0, PD_SPOIL_HIDE = 1 };

#define PD_SPOIL_SPECIES 4096 // species ids up to Elite Redux's 2901
#define PD_SPOIL_MOVES 256    // move reveals kept (a ring past that)

struct pd_spoil_move {
    uint16_t species, move;
    uint8_t level;
};

struct pd_spoilers {
    int choice;
    uint8_t seen[PD_SPOIL_SPECIES / 8];  // the companion read it
    uint8_t shown[PD_SPOIL_SPECIES / 8]; // the player tapped it open
    struct pd_spoil_move moves[PD_SPOIL_MOVES];
    int moveCount;
    uint8_t levels[PD_SPOIL_SPECIES]; // the highest level the player has each species at (party, boxes), this sample
    bool dirty;                        // seen / shown changed since the host last wrote them
    // The question: asked once a run at most; [asking] until the companion puts it up.
    bool asked, asking;
    int inGameSamples;
};

extern struct pd_spoilers pd_spoil;

// A new game: everything cleared, UNANSWERED.
void pd_spoil_reset(void);
// HIDE is on for the running game.
bool pd_spoil_hiding(void);

// Whether [species] (the game's id) counts as seen. Not hiding: the Pokédex's mark, as the screens did before. Hiding: the
// mark, or the companion read it, or the player tapped it open.
bool pd_spoil_seen(const struct pd_game* g, const struct pd_snapshot* s, int species);
// The same for a Pokédex number.
bool pd_spoil_seen_national(const struct pd_game* g, const struct pd_snapshot* s, int national);
// HIDE is on and [species] / the entry [national] doesn't count as seen: what each screen asks before naming it.
bool pd_spoil_hides(const struct pd_game* g, const struct pd_snapshot* s, int species);
bool pd_spoil_hides_national(const struct pd_game* g, const struct pd_snapshot* s, int national);
// Whether the player tapped [species] open.
bool pd_spoil_mon_shown(int species);
void pd_spoil_reveal_mon(int species);

// The highest level the player has [species] at (party or boxes); 0 = none.
int pd_spoil_known_level(int species);
// Whether a level-up move at [level] is still to come for [species]: past the level of the player's best one of it
// (level 1 moves are known from the start, a move on evolving, level 0, once you have one). Not hiding: never.
bool pd_spoil_move_ahead(int species, int level, int move);
void pd_spoil_reveal_move(int species, int level, int move);

// Each sample: the species read go on the seen list (party, battlers, foes; [boxes] the PC's, or NULL), and whether a new
// or early save that never answered should be asked now (true once: the host puts the question up).
struct pd_boxes;
bool pd_spoil_sample(const struct pd_snapshot* s, const struct pd_boxes* boxes);
// A page that can spoil opened (DEX, GUIDE): true once a run for a save that never answered (ask it over the page).
bool pd_spoil_page_opened(void);

// The host's file: "choice N", "seen a,b,c", "shown a,b", "move species:level:move" lines. Parse fills pd_spoil.
size_t pd_spoil_text(char* out, size_t cap);
void pd_spoil_parse(const char* text);

#endif
