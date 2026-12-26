// localtime_r: strict C11 on glibc declares it only for POSIX code.
#if !defined(_WIN32) && !defined(_POSIX_C_SOURCE)
#define _POSIX_C_SOURCE 200809L
#endif
#include "pd_style.h"

#include <math.h>
#include <stdio.h>
#include <string.h>
#include <time.h>

#include "pd_games.h"
#include "pd_gb.h"
#include "pd_icons_gen.h"
#include "pd_modern.h"
#include "pd_tr.h"
#include "pd_ui.h"

const struct pd_look* pd_cur = &pd_themes[0].look[0];
int pd_gb_look;
uint32_t pd_gb_ink = 0x181818, pd_gb_paper = 0xFFFFFF;
uint32_t pd_backdrop_colors[3] = { 0x4AADA5, 0x398C8C, 0x216B63 };

// NIGHT (theme/NightColors.kt): what a dark mode backdrop dims towards.
#define NIGHT 0x12141A

static uint32_t channels(uint32_t a, uint32_t b, int (*f)(int, int, int), int k) {
    uint32_t out = 0;
    for (int sh = 0; sh <= 16; sh += 8) out |= (uint32_t) f((int) (a >> sh & 0xFF), (int) (b >> sh & 0xFF), k) << sh;
    return out;
}

static int multiply(int a, int b, int k) {
    (void) k;
    return a * b / 255;
}

static int mix(int a, int b, int k) {
    return (a * (255 - k) + b * k) / 255;
}

bool pd_dark;

// The wash and scrim over the game's backdrop right now.
static uint32_t backdropWash = 0xFFFFFF;
static int backdropScrim;

uint32_t pd_backdrop_tint(uint32_t c) {
    return channels(channels(c, backdropWash, multiply, 0), NIGHT, mix, backdropScrim);
}

void pd_separator(struct pd_canvas* c, int x, int y, int len, bool vertical) {
    // A Game Boy game's windows: its divider, the rows' own rule.
    if (pd_modern) {
        const float t = c->s > 1 ? 0.6f : 1;
        pd_modern->box(c, x, y, vertical ? t : len, vertical ? len : t, 0, pd_cur->divider, pd_cur->divider, 255);
        return;
    }
    uint32_t dark = pd_gb_look ? pd_cur->divider : pd_dark ? 0x0E1116 : 0xB8B8C0;
    uint32_t light = pd_gb_look ? pd_cur->listFill : pd_dark ? 0x3A414D : 0xE8E8EC;
    pd_fill(c, x, y, vertical ? 1 : len, vertical ? len : 1, dark);
    pd_fill(c, x + (vertical ? 1 : 0), y + (vertical ? 0 : 1), vertical ? 1 : len, vertical ? len : 1, light);
}

uint32_t pd_battle_tint(uint32_t c) {
    return channels(c, NIGHT, mix, backdropScrim);
}

// DsBackdrops.kt's BattleBackdrop: HeartGold's battle screens' manner, sampled and drawn here (no game art) - pale mint between
// grey bands, a big faint Poké Ball in the middle, in whole DS-sized pixels (one canvas pixel on the 3DS's 240 rows).
void pd_battle_backdrop(struct pd_canvas* c) {
    static const uint32_t MINT = 0xCBFBF3, RING = 0xBADBCB, THIN = 0xC3E3D3, PEACH = 0xF3D3B2;
    static const struct { int rows; uint32_t color; } BANDS[3] = { { 16, 0xAAAA9A }, { 2, 0xB2C3A2 }, { 2, 0xBADBB2 } };
    int k = c->h / 192 > 1 ? c->h / 192 : 1;
    pd_fill(c, 0, 0, c->w, c->h, pd_backdrop_tint(MINT));
    int edge = 0;
    for (int i = 0; i < 3; i++) {
        int h = BANDS[i].rows * k;
        pd_fill(c, 0, edge, c->w, h, pd_backdrop_tint(BANDS[i].color));
        pd_fill(c, 0, c->h - edge - h, c->w, h, pd_backdrop_tint(BANDS[i].color));
        edge += h;
    }
    int cx = c->w / 2 / k * k, cy = c->h / 2 / k * k;
    const int R = 56, BAND = 5;
    for (int dy = -R; dy <= R; dy++) {
        int radii[5] = { R, R - 5, 20, 15, 10 };
        uint32_t cols[5] = { RING, dy < -BAND ? PEACH : dy > BAND ? MINT : RING, RING, MINT, THIN };
        for (int i = 0; i < 6; i++) {
            int r = i < 5 ? radii[i] : 8;
            uint32_t col = i < 5 ? cols[i] : MINT;
            if (dy * dy >= r * r) continue;
            int half = 0;
            while ((half + 1) * (half + 1) <= r * r - dy * dy) half++;
            if (half > 0) pd_fill(c, cx - half * k, cy + dy * k, half * 2 * k, k, pd_backdrop_tint(col));
        }
    }
}

// ---- SUMMARY MINT in PokeDaisy's blues (UiStyle.kt's retroStylePalette, light and dark) ----
struct retro_palette {
    uint32_t titleFill, titleText, titleShadow;
    struct pd_layer title[2];
    uint32_t listFill;
    struct pd_layer list[3];
    uint32_t stripe, selected, label, labelShadow, sectionFill, sectionText, sectionShadow, separatorDark, well;
    struct pd_key button, tab, tabOpen;
    struct pd_cells cells, foeCells;
};
static const struct retro_palette RETRO[2] = {
    { 0x3D6FE0, 0xFFFFFF, 0x2449B0, { { 0x1A3A90, 1 }, { 0x9DB8FF, 1 } },
      0xFFFFFF, { { 0x2449B0, 1 }, { 0xA9C1F5, 2 }, { 0x5A86EA, 1 } },
      0xF2F6FD, 0xE5EDFF, 0x232B40, 0xD5DCEA, 0x5A86EA, 0xFFFFFF, 0x2449B0, 0xA9C1F5, 0xEEF3FC,
      { 0x1A3A90, 0xFFFFFF, 0xE5EDFF, 0x5A86EA, 0x232B40, 0xD5DCEA, PD_NO_SHADOW, false },
      { 0x1A3A90, 0xC9D8FA, 0xA9C1F5, 0x3D6FE0, 0x1A2F6A, 0xE8EFFD, 0xEEF3FF, false },
      { 0x1A3A90, 0x4C7BE6, 0x3D6FE0, 0x1A3A90, 0xFFFFFF, 0x1A3A90, 0x8AA8F2, true },
      { 0x9DB4EC, 0xFFFFFF, 0xEAF0FD, 0x4C7BE6, 0xFFFFFF, 0x1A3A90 },
      { 0xC98494, 0xFFF7F8, 0xF9E3E8, 0xC05A70, 0xFFFFFF, 0x6A2234 } },
    // Dark since 2026-11-29: navy windows, dimmer bands, softer text.
    { 0x2A4A99, 0xEAF0FF, 0x0C1630, { { 0x060B18, 1 }, { 0x4A69B4, 1 } },
      0x172238, { { 0x060B18, 1 }, { 0x2A4478, 2 }, { 0x203760, 1 } },
      0x1A2740, 0x243561, 0xDCE4F5, 0x223050, 0x26438F, 0xEAF0FF, 0x0C1630, 0x060B18, 0x1B2742,
      { 0x060B18, 0x22304F, 0x1E2B47, 0x111A2E, 0xDCE4F5, 0x101828, 0x34466E, false },
      { 0x060B18, 0x1F2C48, 0x1B2740, 0x111A2E, 0xAFC0E0, 0x0E1424, 0x30415F, false },
      { 0x060B18, 0x34539F, 0x2A4A99, 0x162B60, 0xEAF0FF, 0x0C1630, 0x5372BC, true },
      { 0x2A4478, 0x172238, 0x1B2843, 0x26438F, 0xEAF0FF, 0x0C1630 },
      { 0x6E3A4A, 0x261E26, 0x30242C, 0x6E3A4C, 0xFFFFFF, 0x2A0E16 } },
};
// VIEW MODERN's (UiStyle.kt's modernStylePalette), the windows' frames a unit and two: the line is drawn thin
// (pd_canvas.c's modern_box), the rest is the room its round corners need.
static const struct retro_palette MODERN[2] = {
    { 0x3D6FE0, 0xFFFFFF, PD_NO_SHADOW, { { 0x3463D2, 1 }, { 0x3463D2, 1 } },
      0xFFFFFF, { { 0xD5DCEA, 1 }, { 0xD5DCEA, 1 }, { 0xD5DCEA, 1 } },
      0xEFF3FB, 0xE5EDFF, 0x232B40, PD_NO_SHADOW, 0x5A86EA, 0xFFFFFF, PD_NO_SHADOW, 0xE1E7F1, 0xF0F3F9,
      { 0xCCD5E6, 0xFFFFFF, 0xEDF1F8, 0xD6DDEB, 0x1A2E5E, PD_NO_SHADOW, PD_NO_SHADOW, false },
      { 0xD5DCEA, 0xFFFFFF, 0xF1F4FA, 0xDCE2EE, 0x4A5470, PD_NO_SHADOW, PD_NO_SHADOW, false },
      { 0x2F5BC8, 0x5585EE, 0x3463D6, 0x2449B0, 0xFFFFFF, PD_NO_SHADOW, PD_NO_SHADOW, true },
      { 0xE1E7F1, 0xFFFFFF, 0xF5F7FC, 0x3D6FE0, 0xFFFFFF, PD_NO_SHADOW },
      { 0xF2DDDA, 0xFFFFFF, 0xFDF5F4, 0xE2574C, 0xFFFFFF, PD_NO_SHADOW } },
    { 0x3560D0, 0xFFFFFF, PD_NO_SHADOW, { { 0x2A4FB0, 1 }, { 0x2A4FB0, 1 } },
      0x1C2333, { { 0x333D55, 1 }, { 0x333D55, 1 }, { 0x333D55, 1 } },
      0x232C41, 0x2B3A62, 0xE8ECF5, PD_NO_SHADOW, 0x2F55B8, 0xFFFFFF, PD_NO_SHADOW, 0x2E374C, 0x232B3E,
      { 0x3A4560, 0x2E3850, 0x262F44, 0x151B28, 0xE8ECF5, PD_NO_SHADOW, PD_NO_SHADOW, false },
      { 0x333D55, 0x283147, 0x222A3D, 0x151B28, 0xB8C2D8, PD_NO_SHADOW, PD_NO_SHADOW, false },
      { 0x2A4FB0, 0x5585EE, 0x3463D6, 0x1A3A90, 0xFFFFFF, PD_NO_SHADOW, PD_NO_SHADOW, true },
      { 0x2E374C, 0x1C2333, 0x212A3C, 0x3560D0, 0xFFFFFF, PD_NO_SHADOW },
      { 0x4A2E30, 0x241D24, 0x2A2128, 0xC9483E, 0xFFFFFF, PD_NO_SHADOW } },
};
// Each THEME's hue (Theme.kt's ThemeSpec.hue): the style's blues move to it. POKEDAISY and RAINBOW keep the blues.
static const struct { int id; float hue; } THEME_HUES[] = {
    { 20, 345 }, { 22, 200 }, { 23, 155 }, { 24, 265 }, { 25, 22 }, { 26, 110 }, { 27, 50 },
    { 40, 4 }, { 41, 340 }, { 42, 135 }, { 43, 290 }, { 44, 28 }, { 46, 140 }, { 47, 45 },
};

static bool styleOn;
const struct pd_style_colors* pd_style;
void pd_style_enable(bool on) { styleOn = on; }

static void to_hsl(uint32_t c, float* h, float* s, float* l) {
    float r = (c >> 16 & 0xFF) / 255.f, g = (c >> 8 & 0xFF) / 255.f, b = (c & 0xFF) / 255.f;
    float mx = fmaxf(r, fmaxf(g, b)), mn = fminf(r, fminf(g, b)), d = mx - mn;
    *l = (mx + mn) / 2;
    *s = d == 0 ? 0 : d / (1 - fabsf(2 * *l - 1));
    if (d == 0) *h = 0;
    else if (mx == r) *h = 60 * fmodf((g - b) / d + 6, 6);
    else if (mx == g) *h = 60 * ((b - r) / d + 2);
    else *h = 60 * ((r - g) / d + 4);
}
static uint32_t from_hsl(float h, float s, float l) {
    float c = (1 - fabsf(2 * l - 1)) * s, x = c * (1 - fabsf(fmodf(h / 60, 2) - 1)), m = l - c / 2, r, g, b;
    if (h < 60) r = c, g = x, b = 0;
    else if (h < 120) r = x, g = c, b = 0;
    else if (h < 180) r = 0, g = c, b = x;
    else if (h < 240) r = 0, g = x, b = c;
    else if (h < 300) r = x, g = 0, b = c;
    else r = c, g = 0, b = x;
    int R = (int) lroundf((r + m) * 255), G = (int) lroundf((g + m) * 255), B = (int) lroundf((b + m) * 255);
    return (uint32_t) ((R < 0 ? 0 : R > 255 ? 255 : R) << 16 | (G < 0 ? 0 : G > 255 ? 255 : G) << 8 | (B < 0 ? 0 : B > 255 ? 255 : B));
}
// NightColors.kt's Color.rehued over RETRO_FAMILY (195-250): a blue moved to [to], its saturation and lightness kept,
// greens and yellows calmed; greys and other colours stay.
static uint32_t rehue(uint32_t c, float to) {
    if (c == PD_NO_SHADOW) return c;
    float h, s, l;
    to_hsl(c, &h, &s, &l);
    if (s < 0.04f || h < 195 || h > 250) return c;
    float calm = to >= 45 && to <= 175 ? 0.6f : 1;
    float s2 = s > 0.35f ? s * calm : s;
    float l2 = calm < 1 && s > 0.35f && l >= 0.45f && l <= 0.9f ? l - 0.06f : l;
    return from_hsl(to, s2, l2);
}
static void rehue_key(struct pd_key* k, float to) {
    k->outline = rehue(k->outline, to), k->face = rehue(k->face, to), k->low = rehue(k->low, to);
    k->depth = rehue(k->depth, to), k->text = rehue(k->text, to), k->shadow = rehue(k->shadow, to), k->shine = rehue(k->shine, to);
}

// The rest of VIEW MODERN's look (CompanionSkins.MODERN's colours): what the style's palette doesn't name.
static void modern_look(struct pd_look* l, float hue, int dark) {
    static const struct { uint32_t line, fill, text, value, muted, divider, frameDark, frameLight, chip, chipOpen; } M[2] = {
        { 0xD5DCEA, 0xFFFFFF, 0x232B40, 0x2F62D8, 0x5F6980, 0xE3E8F1, 0xC6CFDF, 0xE8EDF6, 0xFFFFFF, 0x3D6FE0 },
        { 0x333D55, 0x222A3D, 0xE8ECF5, 0x8AAEFF, 0x98A1B6, 0x2E374C, 0x3A4560, 0x2A3348, 0x222A3D, 0x4C7EEA },
    };
    const uint32_t themed = l->value; // a THEME's own value colour
#define H(c) (hue >= 0 ? rehue(c, hue) : (c))
    for (int i = 0; i < 2; i++) l->title[i] = (struct pd_layer) { H(M[dark].line), 1 };
    l->titleCount = 2;
    l->titleFill = H(M[dark].fill), l->titleText = H(M[dark].text);
    l->value = hue >= 0 ? themed : M[dark].value;
    l->muted = H(M[dark].muted), l->divider = H(M[dark].divider);
    l->frameDark = H(M[dark].frameDark), l->frameLight = H(M[dark].frameLight);
    l->onBackdrop = H(M[dark].text);
    l->chip[0] = (struct pd_layer) { H(M[dark].line), 1 };
    l->tabIdleFill = H(M[dark].chip), l->tabSelectedFill = H(M[dark].chipOpen);
#undef H
    l->titleShadow = l->labelShadow = l->valueShadow = l->mutedShadow = l->onBackdropShadow = l->hintShadow = PD_NO_SHADOW;
    l->newBadge = 0x2FA04E;
}

// The theme's look with the style's windows over it (OptionColors under a UiStylePalette: the header band is the title
// window, the list window, the rows' colours, the section bands).
static struct pd_look styledLook;
static struct pd_style_colors styleColors;
static void style_build(const struct pd_look* base, int themeId, int dark, float gameHue) {
    struct retro_palette p = pd_modern ? MODERN[dark] : RETRO[dark];
    float hue = -1;
    for (size_t i = 0; i < sizeof THEME_HUES / sizeof *THEME_HUES; i++)
        if (THEME_HUES[i].id == themeId) hue = THEME_HUES[i].hue;
    if (gameHue >= 0) hue = gameHue; // GAME COLORS: the game's in the theme's place
    if (hue >= 0) {
        uint32_t* cols[] = { &p.titleFill, &p.titleText, &p.titleShadow, &p.title[0].color, &p.title[1].color, &p.listFill,
                             &p.list[0].color, &p.list[1].color, &p.list[2].color, &p.stripe, &p.selected, &p.label,
                             &p.labelShadow, &p.sectionFill, &p.sectionText, &p.sectionShadow, &p.separatorDark, &p.well };
        for (size_t i = 0; i < sizeof cols / sizeof *cols; i++) *cols[i] = rehue(*cols[i], hue);
        rehue_key(&p.button, hue);
        rehue_key(&p.tab, hue);
        rehue_key(&p.tabOpen, hue);
        // Your side's cells move with the theme; the foe's keep their red (UiStylePalette.rehued leaves foeCells alone).
        uint32_t* cells[] = { &p.cells.line, &p.cells.a, &p.cells.b, &p.cells.head, &p.cells.headText, &p.cells.headShadow };
        for (size_t i = 0; i < sizeof cells / sizeof *cells; i++) *cells[i] = rehue(*cells[i], hue);
    }
    styledLook = *base;
    struct pd_look* l = &styledLook;
    for (int i = 0; i < 3; i++) l->list[i] = p.list[i];
    l->listCount = pd_modern ? 2 : 3;
    l->listFill = p.listFill, l->rowSelected = p.selected, l->label = p.label, l->labelShadow = p.labelShadow;
    l->groupTitleFill = p.sectionFill, l->groupTitleText = p.sectionText, l->groupTitleShadow = p.sectionShadow;
    l->divider = p.separatorDark, l->imageWell = p.well;
    l->chip[0] = (struct pd_layer) { p.tab.outline, 1 };
    l->chipCount = 1;
    l->tabSelectedFill = p.tabOpen.face, l->tabIdleFill = p.tab.face;
    styleColors = (struct pd_style_colors) { p.titleFill, p.titleText, p.titleShadow, { p.title[0], p.title[1] },
                                              p.sectionFill, p.sectionText, p.sectionShadow, p.stripe, p.well,
                                              p.button, p.tab, p.tabOpen, p.cells, p.foeCells };
    if (pd_modern) modern_look(l, hue, dark);
}

void pd_cell(struct pd_canvas* c, int x, int y, int w, int h, uint32_t line, uint32_t fill) {
    if (pd_modern && c->s > 1) { // the same cell, its line half a unit on each side of where cells meet
        pd_modern->box(c, x + 0.25f, y + 0.25f, w - 0.5f, h - 0.5f, 0, line, line, 255);
        pd_modern->box(c, x + 0.75f, y + 0.75f, w - 1.5f, h - 1.5f, 0, fill, fill, 255);
        return;
    }
    pd_fill(c, x, y, w, h, line);
    pd_fill(c, x + 1, y + 1, w - 2, h - 2, fill);
}

void pd_key(struct pd_canvas* c, int x, int y, int w, int h, const struct pd_key* k) {
    if (pd_modern) {
        pd_modern->button(c, x, y, w, h, k->pressed, pd_mix(k->face, k->low, 128));
        return;
    }
    const int r = 3, d = k->pressed ? 1 : 2;
    pd_round_rect(c, x, y, w, h, r, k->outline);
    pd_round_rect(c, x + 1, y + 1, w - 2, h - 2, r - 1, k->depth);
    pd_two_tone(c, x + 1, y + 1, w - 2, h - 2 - d, r - 1, k->face, k->low, 1);
    if (k->shine != PD_NO_SHADOW) pd_fill(c, x + 1 + (r - 1), y + 2, w - 2 - 2 * (r - 1), 1, k->shine);
}

void pd_chip_face(struct pd_canvas* c, int x, int y, int w, int h, bool open) {
    if (pd_style) pd_key(c, x, y, w, h, open ? &pd_style->tabOpen : &pd_style->tab);
    else pd_layered_two_tone(c, x, y, w, h, 3, pd_cur->chip, pd_cur->chipCount, open ? pd_cur->tabSelectedFill : pd_cur->tabIdleFill, 0);
}
uint32_t pd_chip_text(bool open) { return pd_style ? (open ? pd_style->tabOpen.text : pd_style->tab.text) : open ? PD_VALUE : PD_TITLE_TEXT; }
uint32_t pd_chip_shadow(bool open) {
    return pd_style ? (open ? pd_style->tabOpen.shadow : pd_style->tab.shadow) : open ? PD_VALUE_SHADOW : PD_TITLE_SHADOW;
}

void pd_section_title(struct pd_canvas* c, int x, int y, int w, int h, const char* title) {
    if (pd_style) {
        // StyledGroupTitle: a band 2 pixels in from the row's sides, rounded 3, the title 6 in from its left.
        pd_round_rect(c, x + 2, y + 1, w - 4, h - 2, 3, pd_style->sectionFill);
        pd_text(c, x + 8, pd_text_y(y, h), title, pd_style->sectionText, pd_style->sectionShadow);
        return;
    }
    // Gen 1's value colour is the rows' black: its titles are a black band (groupTitleFill).
    if (pd_cur->groupTitleFill != PD_NO_SHADOW) pd_fill(c, x, y + 1, pd_text_width(title) + 8, h - 2, pd_cur->groupTitleFill);
    pd_text(c, x + 4, pd_text_y(y, h), title, pd_cur->groupTitleText, pd_cur->groupTitleShadow);
}

// The app's Seasons.kt: a limited-time theme's window runs a few days around its holiday. The window's dates are the
// device's own (localtime), as ThemeClock.today is; Lunar New Year comes from the app's table, so a year past it has no
// window until the table grows there too.
enum { SEASON_LUNAR_NEW_YEAR, SEASON_VALENTINES, SEASON_ST_PATRICKS, SEASON_EASTER, SEASON_HALLOWEEN, SEASON_CHRISTMAS, SEASON_NEW_YEAR };

static int theme_season(int id) {
    switch (id) {
    case 40: return SEASON_LUNAR_NEW_YEAR;
    case 41: return SEASON_VALENTINES;
    case 42: return SEASON_ST_PATRICKS;
    case 43: return SEASON_EASTER;
    case 44: return SEASON_HALLOWEEN;
    case 46: return SEASON_CHRISTMAS;
    case 47: return SEASON_NEW_YEAR;
    default: return -1;
    }
}

// Days since 1970-01-01 (Howard Hinnant's civil calendar), so a window's ends compare without mktime's DST.
static long day_number(int y, int m, int d) {
    y -= m <= 2;
    long era = (y >= 0 ? y : y - 399) / 400;
    unsigned yoe = (unsigned) (y - era * 400);
    unsigned doy = (unsigned) ((153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1);
    unsigned doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    return era * 146097 + (long) doe - 719468;
}

// Western Easter Sunday (the anonymous Gregorian computus, Seasons.kt).
static void easter_date(int y, int* month, int* day) {
    int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
    int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
    int m = (a + 11 * h + 22 * l) / 451;
    *month = (h + l - 7 * m + 114) / 31;
    *day = (h + l - 7 * m + 114) % 31 + 1;
}

static bool lunar_new_year(int y, int* month, int* day) {
    switch (y) {
    case 2026: *month = 2; *day = 17; return true;
    case 2027: *month = 2; *day = 6; return true;
    case 2028: *month = 1; *day = 26; return true;
    case 2029: *month = 2; *day = 13; return true;
    case 2030: *month = 2; *day = 3; return true;
    case 2031: *month = 1; *day = 23; return true;
    case 2032: *month = 2; *day = 11; return true;
    case 2033: *month = 1; *day = 31; return true;
    case 2034: *month = 2; *day = 19; return true;
    case 2035: *month = 2; *day = 8; return true;
    default: return false;
    }
}

static bool season_window(int season, int y, int m, int d) {
    long today = day_number(y, m, d);
    for (int yy = y - 1; yy <= y + 1; yy++) {
        long start, end;
        switch (season) {
        case SEASON_LUNAR_NEW_YEAR: {
            int lm, ld;
            if (!lunar_new_year(yy, &lm, &ld)) continue;
            long lny = day_number(yy, lm, ld);
            start = lny - 7;
            end = lny + 15;
            break;
        }
        case SEASON_VALENTINES:
            if (yy != y) continue;
            start = day_number(y, 2, 7); end = day_number(y, 2, 15);
            break;
        case SEASON_ST_PATRICKS:
            if (yy != y) continue;
            start = day_number(y, 3, 10); end = day_number(y, 3, 18);
            break;
        case SEASON_EASTER: {
            int em, ed;
            easter_date(yy, &em, &ed);
            long easter = day_number(yy, em, ed);
            start = easter - 7;
            end = easter + 2;
            break;
        }
        case SEASON_HALLOWEEN:
            if (yy != y) continue;
            start = day_number(y, 10, 17); end = day_number(y, 11, 3);
            break;
        case SEASON_CHRISTMAS:
            start = day_number(yy, 12, 1); end = day_number(yy + 1, 1, 3);
            break;
        case SEASON_NEW_YEAR:
            start = day_number(yy - 1, 12, 28); end = day_number(yy, 1, 4);
            break;
        default:
            return false;
        }
        if (today >= start && today <= end) return true;
    }
    return false;
}

int pd_theme_season_key(const struct pd_theme* t, time_t now) {
    if (!t || !t->seasonal) return 0;
    const int season = theme_season(t->id);
    if (season < 0) return 0;
    struct tm local;
#ifdef _WIN32
    if (localtime_s(&local, &now)) return 0;
#else
    if (!localtime_r(&now, &local)) return 0;
#endif
    int year = local.tm_year + 1900;
    // December's New Year window is the next year's celebration.
    if (season == SEASON_NEW_YEAR && local.tm_mon == 11) year++;
    // January's Christmas days still belong to the year before.
    if (season == SEASON_CHRISTMAS && local.tm_mon == 0) year--;
    return year * 10 + season + 1;
}

bool pd_theme_available(const struct pd_theme* t, time_t now) {
    if (!t || !t->seasonal) return true;
    int season = theme_season(t->id);
    if (season < 0) return false;
    struct tm local;
#ifdef _WIN32
    if (localtime_s(&local, &now)) return false;
#else
    if (!localtime_r(&now, &local)) return false;
#endif
    return season_window(season, local.tm_year + 1900, local.tm_mon + 1, local.tm_mday);
}

const struct pd_theme* pd_theme_current(const struct pd_settings* s) {
    if (!s) return &pd_themes[0];
    time_t now = time(NULL);
    for (int i = 0; i < pd_theme_count; i++) {
        if (pd_themes[i].id != s->theme) continue;
        if (pd_theme_available(&pd_themes[i], now)) return &pd_themes[i];
        break;
    }
    return &pd_themes[0];
}

float pd_game_look_hue(const struct pd_game* g) {
    const char* kind = g && g->entry ? g->entry->gameKind : NULL;
    if (!kind) return -1;
    // Each skin's HUD's most saturated colour, as CompanionSkins.hueOf works it out (CompanionSkin.kt's FIRERED / EMERALD /
    // RUBY_SAPPHIRE); Ruby and Sapphire run as EMERALD, told apart by the cart's code.
    if (!strcmp(kind, "FIRERED")) return 41.36f;
    if (!strcmp(kind, "EMERALD")) return !strncmp(g->code, "AXV", 3) || !strncmp(g->code, "AXP", 3) ? 39.27f : 47.48f;
    if (!strcmp(kind, "UNBOUND")) return 266; // its START menu's purple (GAME_HUES)
    return -1;
}

float pd_ds_look_hue(int game) {
    switch (game) {
    case PD_LOOK_DS_PLATINUM: return 219.84f;
    case PD_LOOK_DS_JOHTO: return 152.61f;
    case PD_LOOK_DS_UNOVA: return 198.49f;
    case PD_LOOK_DS_UNOVA2: return 245.33f;
    default: return -1;
    }
}

static bool hostPlaying, gameColorsNow, myThemeInGame;
static float hostHue = -1;
void pd_look_playing(bool playing, float hue) { hostPlaying = playing, hostHue = hue; }
bool pd_look_game_colors(void) { return gameColorsNow; }

void pd_look_apply(const struct pd_game* g, const struct pd_settings* s) {
    // LANGUAGE follows the same calls: the setting when given (a call without settings keeps the last), the game's letter.
    static int language = PD_LANG_AUTO;
    if (s) language = s->language;
    pd_tr_apply(language, g ? g->language : 0);
    pd_modern_apply(s);
    int dark = s && s->darkMode ? 1 : 0;
    pd_dark = dark;
    const struct pd_game_entry* e = g ? g->entry : NULL;
    const struct pd_gb_config* gb = g && g->cfg ? g->cfg->gb : NULL;
    // IN GAME: GAME COLORS sets the THEME aside while a game runs (the app's AppColors.theme is the default then), its hue
    // the game's if it has one.
    if (s) myThemeInGame = s->myThemeInGame;
    gameColorsNow = (g != NULL || hostPlaying) && !myThemeInGame && (styleOn || pd_modern) && !gb;
    const float gameHue = gameColorsNow ? g ? pd_game_look_hue(g) : hostHue : -1;
    const struct pd_theme* theme = s && !gameColorsNow ? pd_theme_current(s) : &pd_themes[0];
    pd_gb_look = gb != NULL;
    if (gb) {
        // Gen 1's windows by cart (the app's isYellow / Red and Blue's Super Game Boy colours / PureRGB's), Gen 2's for the rest.
        int k = gb->gen == 2 ? PD_GB_LOOK_GEN2 : gb == &pd_gb_red || gb == &pd_gb_blue || gb == &pd_gb_shin ? PD_GB_LOOK_RED :
            gb == &pd_gb_pure_red ? PD_GB_LOOK_PURE : PD_GB_LOOK_YELLOW;
        pd_cur = &pd_gb_looks[k][dark];
        pd_gb_ink = pd_cur->label;
        pd_gb_paper = pd_cur->listFill;
    } else {
        pd_cur = &theme->look[dark];
    }
    pd_style = NULL;
    if ((styleOn || pd_modern) && !gb) {
        style_build(pd_cur, theme->id, dark, gameHue);
        pd_cur = &styledLook;
        pd_style = &styleColors;
    }
    pd_party_cur = e ? e->party[dark] : pd_party_default[dark];
    pd_bag_cur = e ? e->bag[dark] : pd_bag_default[dark];
    static const uint32_t FIRERED[3] = { 0x4AADA5, 0x398C8C, 0x216B63 };
    static const uint32_t PLAIN[3] = { 0xFFFFFF, 0xFFFFFF, 0xFFFFFF };
    const uint32_t* base = gb ? PLAIN : e ? e->backdrop : FIRERED;
    int scrim = pd_cur->scrim;
    if (scrim && gb) scrim = 230; // Gen 1's white goes nearly black
    backdropWash = theme->wash;
    backdropScrim = scrim;
    for (int i = 0; i < 3; i++) {
        uint32_t c = base[i];
        if (!(gb)) c = channels(c, theme->wash, multiply, 0);
        pd_backdrop_colors[i] = channels(c, NIGHT, mix, scrim);
    }
    // MODERN's shapes are the host's: they go by these colours, not the host's own look.
    if (pd_modern && pd_modern->colors) pd_modern->colors(pd_style ? pd_style->headerFill : 0x3D6FE0, PD_LIST_FILL, dark);
}

int pd_header_box(struct pd_canvas* c, int x, int y, int w, int h) {
    if (pd_style) return pd_layered_box(c, x, y, w, h, 3, pd_style->header, 2, pd_style->headerFill);
    return pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
}

int pd_title_box(struct pd_canvas* c, int x, int y, int w, int h, uint32_t fill) {
    return pd_layered_box(c, x, y, w, h, 3, pd_cur->title, pd_cur->titleCount, fill);
}

static const uint16_t BOLT[7] = { 0x18, 0x0C, 0x06, 0x1F, 0x0C, 0x06, 0x03 }; // bit 0 = left, 5 wide

int pd_battery_width(int pct, bool charging) {
    char text[16];
    snprintf(text, sizeof text, "%d%%", pct > 100 ? 100 : pct < 0 ? 0 : pct);
    return 24 + pd_text_width(text) + (charging ? 8 : 0);
}

void pd_battery_draw(struct pd_canvas* c, int end, int ty, int pct, bool charging) {
    if (pct < 0) return;
    if (pct > 100) pct = 100;
    char text[8];
    snprintf(text, sizeof text, "%d%%", pct);
    int x = end - pd_battery_width(pct, charging);
    if (charging) {
        pd_bitmap(c, x + 1, ty + 6, BOLT, 7, 0x1E6A1E); // a darker copy a pixel down-right: the text's shadow
        pd_bitmap(c, x, ty + 5, BOLT, 7, 0x40B840);
        x += 8;
    }
    pd_fill(c, x, ty + 5, 18, 8, PD_HEADER_TEXT);
    pd_fill(c, x + 1, ty + 6, 16, 6, PD_HEADER_FILL);
    pd_fill(c, x + 2, ty + 7, 14 * pct / 100, 4, charging ? 0x40B840 : pct <= 15 ? PD_VALUE : PD_HEADER_TEXT);
    pd_fill(c, x + 18, ty + 7, 2, 4, PD_HEADER_TEXT);
    pd_text(c, end - pd_text_width(text), ty, text, PD_HEADER_TEXT, PD_HEADER_SHADOW);
}

void pd_row_divider(struct pd_canvas* c, int x, int y, int w) {
    if (pd_font_size_small()) pd_fill(c, x, y, w, 1, pd_mix(PD_LIST_FILL, PD_DIVIDER, 150));
}

int pd_list_box(struct pd_canvas* c, int x, int y, int w, int h) {
    return pd_layered_box(c, x, y, w, h, 3, pd_cur->list, pd_cur->listCount, PD_LIST_FILL);
}

void pd_backdrop(struct pd_canvas* c) {
    for (int y = 0; y < c->h; y += 8) pd_fill(c, 0, y, c->w, 8, pd_backdrop_colors[(y / 8) % 2]);
    pd_fill(c, 0, c->h - 4, c->w, 4, pd_backdrop_colors[2]);
}

void ui_art_at(struct pd_canvas* c, const struct pd_art* art, int x, int y, int scale) {
    int step = scale < 1 ? 2 : 1, px = scale < 1 ? 1 : scale;
    for (int r = 0; r < art->h; r += step) {
        for (int col = 0; art->rows[r][col]; col += step) {
            const char* k = strchr(art->keys, art->rows[r][col]);
            if (k && art->rows[r][col] != '.') pd_fill(c, x + col / step * px, y + r / step * px, px, px, art->colors[k - art->keys]);
        }
    }
}

uint32_t pd_bars_color(const struct pd_settings* s, bool gameBoy) {
    switch (s->sideBars) {
    case PD_BARS_DEFAULT: return gameBoy ? 0xFFFFFF : 0x000000;
    case PD_BARS_WHITE: return 0xFFFFFF;
    case PD_BARS_GRAY: return 0x585C68;
    case PD_BARS_THEME: {
        const uint32_t wash = pd_theme_current(s)->wash;
        uint32_t out = 0x3D6FE0; // the classic look has no wash: the app's blue
        if (wash != 0xFFFFFF) {
            out = 0;
            for (int sh = 0; sh <= 16; sh += 8) {
                const int c = 255 - (255 - (int) (wash >> sh & 0xFF)) * 3;
                out |= (uint32_t) (c < 0 ? 0 : c) << sh;
            }
        }
        return s->darkMode ? pd_mix(out, 0x000000, 128) : out;
    }
    default: return 0x000000;
    }
}
