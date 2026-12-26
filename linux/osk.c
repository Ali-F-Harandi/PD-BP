#include "osk.h"

#include <stdio.h>
#include <string.h>

#include "library.h"
#include "pd_font.h"
#include "pd_style.h"
#include "pd_tr.h"

enum { COLS = 10, ROWS = 5 };
enum { K_CHAR, K_SHIFT, K_DELETE, K_LAYER, K_PASTE, K_SPACE, K_LINE, K_DONE };
struct key {
  int what, at, span;
  const char *text; /* K_CHAR's letter */
};
static bool up, shift, signs;
static unsigned flags;
static int row, col; /* the cursor, on a grid of COLS x ROWS: a wide key is all its columns */
static int keyX, keyY, keyW, keyH, boardY; /* where it was last drawn */

/* The letters of the first three rows and the fourth's seven, each layer as it is and with SHIFT. */
static const char *const LETTERS[4][4] = {
    {"1234567890", "qwertyuiop", "asdfghjkl-", "zxcvbnm"},
    {"1234567890", "QWERTYUIOP", "ASDFGHJKL_", "ZXCVBNM"},
    {"1234567890", "!@#$%^&*()", "-_=+[]{}\\|", ";:'\"/?,"},
    {"1234567890", "!@#$%^&*()", "-_=+[]{}\\|", "<>~`,.;"},
};

static struct key key_at(int r, int c) {
  static char letter[2];
  const char *const *l = LETTERS[(signs ? 2 : 0) + shift];
  if (r < 3 || (r == 3 && c >= 1 && c <= 7)) {
    letter[0] = l[r][r == 3 ? c - 1 : c];
    return (struct key){K_CHAR, c, 1, letter};
  }
  if (r == 3)
    return c == 0 ? (struct key){K_SHIFT, 0, 1, NULL} : c == 8 ? (struct key){K_CHAR, 8, 1, "."} : (struct key){K_DELETE, 9, 1, NULL};
  if (c < 2)
    return (struct key){K_LAYER, 0, 2, NULL};
  if (c < 4)
    return (struct key){K_PASTE, 2, 2, NULL};
  if (c >= 8)
    return (struct key){K_DONE, 8, 2, NULL};
  if (flags & OSK_LINES)
    return c < 6 ? (struct key){K_SPACE, 4, 2, NULL} : (struct key){K_LINE, 6, 2, NULL};
  return c < 5 ? (struct key){K_CHAR, 4, 1, "@"} : (struct key){K_SPACE, 5, 3, NULL};
}

void osk_open(unsigned f) {
  if (!up)
    shift = signs = false, row = 1, col = 0;
  up = true;
  flags = f;
}
void osk_close(void) { up = false; }
bool osk_up(void) { return up; }

static int key_height(int h) {
  const int k = (h * 46 / 100 - 24) / ROWS;
  return k > 28 ? 28 : k < 15 ? 15 : k;
}
int osk_height(int w, int h) {
  (void)w;
  return up ? key_height(h) * ROWS + 24 : 0;
}

static enum osk_out press(struct key k, char text[8]) {
  switch (k.what) {
  case K_CHAR:
    snprintf(text, 8, "%s", k.text);
    if (!signs)
      shift = false; /* one capital at a time, as on a phone */
    return OSK_TEXT;
  case K_SPACE:
    snprintf(text, 8, " ");
    return OSK_TEXT;
  case K_SHIFT:
    shift = !shift;
    return OSK_NONE;
  case K_LAYER:
    signs = !signs, shift = false;
    return OSK_NONE;
  case K_DELETE:
    return OSK_BACKSPACE;
  case K_PASTE:
    return OSK_PASTE;
  case K_LINE:
    return OSK_NEWLINE;
  default:
    return OSK_DONE;
  }
}

enum osk_out osk_keys(unsigned down, char text[8]) {
  text[0] = 0;
  if (down & LIB_UP)
    row = (row + ROWS - 1) % ROWS;
  if (down & LIB_DOWN)
    row = (row + 1) % ROWS;
  const struct key k = key_at(row, col);
  if (down & LIB_LEFT)
    col = (k.at + COLS - 1) % COLS;
  if (down & LIB_RIGHT)
    col = (k.at + k.span) % COLS;
  if (down & LIB_START)
    return OSK_DONE;
  if (down & (LIB_B | LIB_MENU))
    return OSK_CANCEL;
  if (down & LIB_X)
    return OSK_BACKSPACE;
  if (down & LIB_Y)
    shift = !shift;
  if (down & LIB_SELECT)
    return OSK_PASTE;
  if ((down & (LIB_L | LIB_R)) && (flags & OSK_FIELDS))
    return OSK_FIELD;
  return down & LIB_A ? press(k, text) : OSK_NONE;
}

static bool cell(int x, int y) {
  if (!up || keyW <= 0 || keyH <= 0 || x < keyX || y < keyY || x >= keyX + keyW * COLS || y >= keyY + keyH * ROWS)
    return false;
  row = (y - keyY) / keyH;
  col = (x - keyX) / keyW;
  return true;
}
enum osk_out osk_tap(int x, int y, bool *on, char text[8]) {
  text[0] = 0;
  *on = up && y >= boardY;
  return cell(x, y) ? press(key_at(row, col), text) : OSK_NONE;
}
bool osk_hover(int x, int y) { return cell(x, y); }

/* The arrows of SHIFT and DELETE, drawn: neither font has a plain pair. */
static void arrow(struct pd_canvas *c, int cx, int cy, int dir, uint32_t color) {
  for (int i = 0; i < 5; i++)
    if (dir == PD_UP)
      pd_fill(c, cx - i, cy - 5 + i, 2 * i + 1, 1, color);
    else
      pd_fill(c, cx - 6 + i, cy - i, 1, 2 * i + 1, color);
  if (dir == PD_UP)
    pd_fill(c, cx - 1, cy, 3, 5, color);
  else
    pd_fill(c, cx - 1, cy - 1, 7, 3, color);
}

void osk_draw(struct pd_canvas *c) {
  if (!up)
    return;
  const int h = osk_height(c->w, c->h);
  keyH = key_height(c->h);
  keyW = (c->w - 8 < 460 ? c->w - 8 : 460) / COLS;
  keyX = (c->w - keyW * COLS) / 2;
  boardY = c->h - h;
  keyY = boardY + 4;
  pd_fill(c, 0, boardY, c->w, h, pd_mix(PD_LIST_FILL, 0x000000, 40));
  pd_fill(c, 0, boardY, c->w, 1, PD_DIVIDER);
  for (int r = 0; r < ROWS; r++)
    for (int at = 0; at < COLS;) {
      const struct key k = key_at(r, at);
      const int x = keyX + k.at * keyW + 1, y = keyY + r * keyH + 1, w = k.span * keyW - 2, kh = keyH - 2;
      const bool cur = r == row && col >= k.at && col < k.at + k.span;
      const bool lit = cur || k.what == K_DONE || (k.what == K_SHIFT && shift);
      pd_chip_face(c, x, y, w, kh, lit);
      const uint32_t ink = pd_chip_text(lit), under = pd_chip_shadow(lit);
      if (k.what == K_SHIFT || k.what == K_DELETE)
        arrow(c, x + w / 2, y + kh / 2, k.what == K_SHIFT ? PD_UP : PD_LEFT, ink);
      else {
        const char *t = k.what == K_CHAR ? k.text : k.what == K_LAYER ? (signs ? "ABC" : "#+=") : pd_tr(k.what == K_PASTE ? "PASTE" : k.what == K_SPACE ? "SPACE" : k.what == K_LINE ? "NEW LINE" : "DONE");
        const int tw = pd_text_width(t);
        pd_text_fit(c, tw < w - 6 ? x + (w - tw) / 2 : x + 3, pd_text_y(y, kh), w - 6, t, ink, under);
      }
      if (cur) { /* told apart from DONE, which is always lit */
        pd_fill(c, x + w / 2 - 6, y + kh - 4, 12, 2, ink);
      }
      at += k.span;
    }
  char hint[160];
  snprintf(hint, sizeof hint, "A %s   X %s   Y %s   B %s", pd_tr("TYPE"), pd_tr("DELETE"), pd_tr("SHIFT"), pd_tr("CANCEL"));
  if (flags & OSK_FIELDS)
    snprintf(hint + strlen(hint), sizeof hint - strlen(hint), "   L / R %s", pd_tr("NEXT"));
  const int hw = pd_text_width(hint);
  pd_text_fit(c, hw < c->w - 8 ? (c->w - hw) / 2 : 4, pd_text_y(keyY + ROWS * keyH, 18), c->w - 8, hint, PD_MUTED, PD_MUTED_SHADOW);
}
