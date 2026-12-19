// HUD > LAYOUT's WINGS on the desktop cores (the app's FieldHudLayout.WINGS): the game a whole scale smaller in the middle,
// at its own shape (EXPAND steps aside), and the black bars round it filled. The party down the left wing; down the
// right one the place, a minimap round the player, the area's wild kinds and the bag's essentials on the field, the
// battle's matchup in a battle; a bar above the game and one under it. After a contributor's fork of the Linux host
// (2026-11), drawn by the core into its own canvas so any frontend shows it.
//
// The layout is pure (pd_wings_layout): the canvas is the panel over a whole number (the frontend shows it back at that
// scale), the game a whole scale in it, the wings drawn in pictures of their own a whole scale up. The panels draw into
// those pictures, a wing pixel a canvas pixel of the picture.
#ifndef PD_WINGS_H
#define PD_WINGS_H

#include <stdbool.h>
#include <time.h>

#include "pd_canvas.h"
#include "pd_game.h"
#include "pd_snapshot.h"

#define PD_WINGS_MIN 112   // a wing's least width, in wing pixels (its margins on top)
#define PD_WINGS_MARGIN 3  // round each wing and bar, in wing pixels
#define PD_WINGS_MAX_W 1920 // the largest canvas WINGS lays out (a 4K screen's, at 2x)
#define PD_WINGS_MAX_H 1200

struct pd_wings_layout {
    int w, h;       // the canvas
    int unit;       // screen pixels a canvas pixel (what the frontend scales it by)
    int gameScale;  // canvas pixels a game pixel
    int gameX, gameY, gameW, gameH; // the game's picture on the canvas
    int scale;      // canvas pixels a wing pixel
    int sideW, sideH;     // each wing's picture, in wing pixels
    int leftX, rightX, sideY; // where they go on the canvas
    int barW, barH;       // the bars' pictures (0 = no bars: no room above and under the game)
    int barX, topY, bottomY;
};

// The layout for a panelW x panelH screen and an fw x fh game: false when the wings don't fit beside the game at a size
// worth reading (a 4:3 screen, a small one): the normal HUD then. The game keeps at least 55% of the screen's height.
bool pd_wings_layout(int panelW, int panelH, int fw, int fh, struct pd_wings_layout* out);
// The 3DS's top screen (400 x 240): the game pixel for pixel, 118 a side beside a Game Boy game, 78 beside a GBA one, where
// the wings draw their narrow selves (PD_WINGS_NARROW).
bool pd_wings_layout_3ds(int fw, int fh, struct pd_wings_layout* out);
#define PD_WINGS_NARROW 96 // a wing under this drops what doesn't fit
#define PD_WINGS_SHORT 260 // one this low keeps to what matters most
void ui_wing_bar(struct pd_canvas* c, int x, int y, int w, int hp, int maxHp);

// What a tap on a wing does (the core opens the companion there, or presses the button).
enum {
    PD_WINGS_HIT_SLOT = 0,     // + party slot: its summary
    PD_WINGS_HIT_PARTY = 10,   // the party wing: PARTY
    PD_WINGS_HIT_MAP = 11,     // the field wing: MAP
    PD_WINGS_HIT_BATTLE = 12,  // the battle wing: BATTLE
    PD_WINGS_HIT_SAVE = 13,    // SAVE STATE
    PD_WINGS_HIT_CLOSE = 14,   // CLOSE GAME
};
#define PD_WINGS_HITS 16
struct pd_wings_hits {
    int n;
    struct {
        int x, y, w, h, id;
    } at[PD_WINGS_HITS];
};
// The hit at (x, y) of a wing's picture, -1 none (the last added wins: buttons over the wing).
int pd_wings_hit(const struct pd_wings_hits* h, int x, int y);

// What the host knows that the snapshot doesn't.
struct pd_wings_info {
    bool saveButton;  // SAVE STATE (a state the host's LOAD STATE finds)
    bool closeButton; // CLOSE GAME (a host that takes RETRO_ENVIRONMENT_SHUTDOWN)
    bool closeArmed;  // CLOSE GAME pressed once: it asks for a second press
    int repelSteps;   // a Repel's steps left, 0 none, -1 unknown
    int huntCount;    // SHINY HUNT's count while a hunt goes (and the HUD shows it), -1 none
};

// The left wing: PARTY, a card a slot (icon, name, level, HP bar and numbers), an empty place's Poke Ball outline.
void pd_wings_party(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, struct pd_wings_hits* hits);
// The right wing on the field: the place, the minimap round the player, CAUGHT / SEEN, HERE (each kind's icon, its levels
// here, a tick once caught), QUICK BAG and the buttons.
void pd_wings_field(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, const struct pd_wings_info* info,
                    struct pd_wings_hits* hits);
// The right wing in a battle (pd_ui_battle.c): the foe's card and what it's weak to, yours, your moves with their PP and
// verdict on the foe, and SUGGESTIONS' top pick to switch to.
void pd_wings_battle(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, struct pd_wings_hits* hits);
// The bars: over the game the place, the next boss with its top level (the cap to reach) and the clock; under it on the
// field what's caught here, the badges and the money, in a battle the foe, your best move on it and, for a wild one, a
// catching hint.
void pd_wings_top(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s, time_t now);
void pd_wings_bottom(struct pd_canvas* c, const struct pd_game* g, const struct pd_snapshot* s);

#endif
