/* The HUD over the overworld: the app's FieldHud.kt - its four layouts (CORNERS, CORNERS 2, RAILS, DOCK, and the
 * compact one when the party doesn't fit beside the buttons), three looks (GLASS, WHITE GLASS, WINDOW) and every part
 * (PARTY, MINIMAP, POKé BALLS, REPEL STEPS and the PC / BAG / WILD / COMPANION buttons). SIZE is the host's: the
 * canvas scale one step smaller or bigger. Without a touch screen the buttons, party and minimap are reached with
 * the HUD hotkey: hud_draw lists where each one is (struct hud_hits) and rings the focused one. Drawn into a canvas
 * whose see-through pixels carry their alpha, like the quick menu's. GPL-3.0, see ../NOTICE. */
#ifndef POCKET_HUD_H
#define POCKET_HUD_H
#include "pd_canvas.h"
#include "pd_game.h"
#include "pd_snapshot.h"
#include "pd_ui.h"
#include <stdbool.h>
#include <stdint.h>

struct hud_state {
  int repel;     // the Repel's steps left (0 = none working)
  int repelFull; // the steps it started from (the smallest of 100 / 200 / 250 covering the first count seen)
  bool pc;       // the game's PC can open from here (pc_supported): the PC button
  int wild;      // this map's wild species not caught yet (WILD's badge); -1 = no wild data, no WILD button
  int focus;     // the focused target (enum hud_target), -1 = none: the HUD hotkey's cursor
  int left, right; // keeps to these columns (the game's picture); right 0 = the whole canvas
  bool compact;    // smaller HUD for a 3DS (its game is drawn at 1.5x)
  bool noButtons;  // no PC / BAG / WILD / COMPANION buttons (a 3DS: no touch on the top screen, X opens the companion)
  int repelItem;   // the item the REPEL STEPS icon shows, 0 = the plain Repel (last, so positional initializers leave it 0)
  bool mini;       // the libretro cores' HUD: half-size icons, 3x5 digits, icon-only buttons, the compact layout
  // SHINY HUNT's count while a hunt goes (FieldHud's HuntCount): [hunting] set by the host, the species hunted (0 = any
  // shiny: the sparkles), the chance of a shiny by now in % (-1: not shown).
  bool hunting;
  bool heal, healArmed; // HEAL can run here; it was pressed once and waits for the press that says yes
  int huntCount, huntTarget, huntChance;
  // MAP OPENS ON's AREA map where it shows (pd_ui_area_minimap): the minimap draws the floor around the player instead of
  // the region map. NULL = the region map.
  const struct pd_area_minimap *area;
  bool noCompanion; // no COMPANION button: the companion is on a second screen
};

/* How wide the compact HUD's minimap is, its frame included. */
int hud_compact_map_width(void);

/* What a press on the HUD can reach: a party slot, the minimap, the balls, REPEL STEPS, a button, the hunt's count. */
enum hud_target {
  HUD_SLOT = 0, // + party slot (0-5)
  HUD_MAP = 6,
  HUD_BALLS,
  HUD_REPEL,
  HUD_PC,
  HUD_BAG,
  HUD_WILD,
  HUD_MAP_BUTTON, // the compact HUD's MAP (no minimap there)
  HUD_COMPANION,
  HUD_HEAL, // HEAL: the POKéMON CENTER's heal (hud_state.heal)
  HUD_HUNT, // SHINY HUNT's count: + on a BY HAND hunt, else the HUNT tab
  HUD_TARGETS
};
#define HUD_MAX_HITS 16
struct hud_hits {
  int n;
  struct { int x, y, w, h, id; } at[HUD_MAX_HITS];
};

/* The lead's slot if it is visible, otherwise the first visible target. */
int hud_first(const struct hud_hits *);
int hud_step(const struct hud_hits *, int current, int dx, int dy);
void hud_focus_draw(struct pd_canvas *, const struct hud_hits *, int focus);

/* Draws the HUD's shown parts in the settings' layout and look over QUICK_CLEAR; false if nothing shows. [out]
 * (nullable): where each target landed. */
bool hud_draw(struct pd_canvas *c, const struct pd_game *g, const struct pd_snapshot *s, const struct hud_state *h,
              const struct pd_settings *st, struct hud_hits *out);
/* The HUD for a window's own pixels (a host that draws it, PD_ENV_GET_HUD_ROOM): each HUD pixel [px] of the window's, drawn
 * on a canvas of w x h with the [compact] parts or the full ones. [crowded] (nullable): a pick whose party doesn't fit
 * beside the buttons, for hud_draw's that's hud_crowded. */
struct hud_fit { int px; bool compact; int w, h; };
typedef bool (*hud_crowded_fn)(void *ctx, const struct hud_fit *);
struct hud_fit hud_fit_window(int w, int h, int size, hud_crowded_fn crowded, void *ctx);
bool hud_crowded(const struct pd_game *g, const struct pd_snapshot *s, const struct hud_state *h, const struct pd_settings *st, int w);
/* DS uses the same HUD widgets with cartridge art and the companion's controller shortcuts. */
typedef void (*hud_mon_draw_fn)(struct pd_canvas *, void *, const struct pd_mon *, int x, int y, bool faded);
typedef bool (*hud_item_draw_fn)(struct pd_canvas *, int item, int x, int y);
/* The party row alone in the default look, the canvas not cleared (the Linux host's DSperate backend). */
void hud_party_draw(struct pd_canvas *c, const struct pd_snapshot *s, void *ctx, hud_mon_draw_fn draw);
void hud_ds_draw(struct pd_canvas *, const struct pd_snapshot *, const struct hud_state *,
                 const struct pd_settings *, void *, hud_mon_draw_fn, hud_item_draw_fn, int repelItem, bool minimal, int right, struct hud_hits *,
                 const struct pd_party_source_palette *);

typedef void (*hud_ds_map_fn)(struct pd_canvas *, int x, int y, int w, int h);
void hud_ds_minimap(struct pd_canvas *, const struct pd_settings *, const char *name, hud_ds_map_fn draw, struct hud_hits *);
void hud_ds_minimap_parts(struct pd_canvas *, const struct pd_settings *, const struct hud_state *, const char *name,
                          hud_ds_map_fn draw, struct hud_hits *); // the parts [hud_state.mini] / [compact] say, not SIZE
/* hud_crowded for a DS game. */
bool hud_ds_crowded(const struct pd_snapshot *, const struct hud_state *, const struct pd_settings *, int w);

/* A number that changes whenever what the HUD shows does (so the host redraws it only then). */
uint32_t hud_key(const struct pd_game *g, const struct pd_snapshot *s, const struct hud_state *h, const struct pd_settings *st);
/* REPEL STEPS' full bar for a count first seen as [steps] (FieldHud's repelFull). */
int hud_repel_full(int steps);

#endif
