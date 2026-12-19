/* The minimap's place name (hud.c's name_fit): a long one is read whole, in the small font or over two lines, never cut
 * where there's room (a player's TrimUI showed "LITTLEROOT TC"). hud.c is built in for its static functions. */
#include "hud.c"
#include "pd_settings.h"

#include <assert.h>
#include <stdio.h>

static struct name_fit fit(const char *name, int mw, bool own, int ownLines, bool two) {
  return name_fit(name, mw, own, ownLines, two);
}

// Whether every letter of the name shows.
static bool whole(const char *name, int mw, const struct name_fit *f) {
  char t[64];
  snprintf(t, sizeof t, "%.*s", (int)f->first, name);
  const int room = name_room(f->font, mw);
  return name_width(f->font, t) <= room && (f->lines == 1 || name_width(f->font, name + f->next) <= room);
}

static int drawn_h(const char *name, int w, int h, bool mini_, int repel) {
  static const char *names[1];
  names[0] = name;
  const struct pd_text text_ = {.mapsecs = names, .mapsecsCount = 1};
  const struct pd_config cfg = {.text = &text_};
  struct pd_game g = {.cfg = &cfg, .kind = PD_GAME_EMERALD};
  static struct pd_snapshot s;
  s.valid = true;
  s.bagOk = true;
  s.bag[PD_POCKET_BALLS].count = 1;
  s.bag[PD_POCKET_BALLS].items[0].id = 4;
  s.bag[PD_POCKET_BALLS].items[0].quantity = 12;
  struct pd_settings st;
  pd_settings_defaults(&st);
  const struct hud_state state = {.mini = mini_, .wild = 3, .focus = -1, .pc = true, .repel = repel, .repelFull = 100};
  uint32_t *px = calloc((size_t)w * h, sizeof *px);
  assert(px);
  struct pd_canvas c;
  pd_canvas_init(&c, w, h, px);
  struct hud_hits hits;
  assert(hud_draw(&c, &g, &s, &state, &st, &hits));
  int mapH = 0, mapBottom = 0, top = h;
  for (int i = 0; i < hits.n; i++)
    if (hits.at[i].id == HUD_MAP) {
      mapH = hits.at[i].h;
      mapBottom = hits.at[i].y + mapH;
    } else if (hits.at[i].y < top)
      top = hits.at[i].y;
  assert(mapH && mapBottom <= top); // the taller panel never reaches the windows under it
  free(px);
  return mapH;
}

int main(void) {
  struct name_fit f = fit("LITTLEROOT TOWN", 72, false, 1, true);
  assert(f.font == NAME_SMALL && f.lines == 2 && f.first == 10 && f.next == 11);
  f = fit("ROUTE 110", 72, false, 1, true);
  assert(f.font == NAME_SMALL && f.lines == 1);
  f = fit("LITTLEROOT TOWN", 104, true, 1, true); // the full HUD: its own font where that fits
  assert(f.font == NAME_PIXEL && f.lines == 1);
  f = fit("UNDERWATER (ROUTE 124)", 104, true, 1, true); // ... else the small one, broken at the bracket
  assert(f.font == NAME_SMALL && f.lines == 2 && f.first == 10);
  f = fit("VERTANIA-WALD", 72, false, 1, true);
  assert(f.lines == 2 && f.first == 9 && f.next == 9);
  f = fit("UNDERWATER (ROUTE 124)", 62 - 8, true, 2, true); // RAILS: a first word too wide is cut, the second line kept
  assert(f.lines == 2 && f.next == 11);
  f = fit("LITTLEROOT TOWN", 72, false, 1, false); // no room for a second line
  assert(f.lines == 1);
  f = fit("", 72, false, 1, true);
  assert(f.lines == 1);

  // FireRed's and Emerald's own names, in the mini HUD, TEXT SIZE SMALL's font (the 3DS), DOCK and the full HUD.
  int checked = 0;
  for (int t = 0; t < 2; t++) {
    const char *const *names = t ? pd_mapsec_emerald : pd_mapsec_firered;
    const int n = t ? pd_mapsec_emerald_count : pd_mapsec_firered_count;
    for (int i = 0; i < n; i++)
      for (int k = 0; names[i] && *names[i] && k < 4; k++) {
        static const int W[] = {72, 72, 80, 104};
        pd_font_size_set(k == 1);
        f = fit(names[i], W[k], k > 1, 1, true);
        pd_font_size_set(k == 1);
        if (!whole(names[i], W[k], &f)) {
          fprintf(stderr, "%s is cut at %d\n", names[i], W[k]);
          return 1;
        }
        checked++;
      }
  }
  pd_font_size_set(0);

  // The panel grows by the second line, where the windows under it leave the room.
  const int one = drawn_h("ROUTE 110", 240, 160, true, 0);
  assert(drawn_h("LITTLEROOT TOWN", 240, 160, true, 0) == one + SMALL_LINE);
  drawn_h("LITTLEROOT TOWN", 160, 144, true, 80);
  drawn_h("UNDERWATER (ROUTE 124)", 400, 240, false, 80);
  printf("PASS the minimap's place names, %d fits\n", checked);
  return 0;
}
