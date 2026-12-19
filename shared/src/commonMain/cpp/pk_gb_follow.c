// PokeDaisy - FOLLOWER on Pokemon Crystal, Gold, Silver, Red and Blue: the party's lead walks a step behind the player, drawn into the finished frame.
// Nothing of the game is written (no RAM, no VRAM, no OAM): the follower is pixels over the picture the core made, so
// states, saves and RetroAchievements never see it. GPL-3.0 (see NOTICE).
//
// Where it walks: the path the screen scrolled (SCX / SCY as the frame was drawn, unwrapped), the player always being
// in the middle (the Game Boy games keep the camera on him); the follower sits 16 pixels of that path behind. A jump
// in the player's map or tile while the screen stands is a warp (walking over a map's edge changes them mid-step): the
// path starts again and the follower waits for the first step, as after a state load or a rewind. What hides it: a battle or its transition, a menu or text (only where their tiles are), surfing, the
// sprites off, the player's sprite gone. Tall grass covers its lower half (its pixels only where the BG is colour 0,
// as the game's own OBJ-behind-BG priority does to the player), the BG's priority tiles and the window cover it too,
// and it goes behind the game's sprites unless it stands lower on the screen than the player. Its colours follow the
// scene: fades and the time of day, read off the player's own OBJ palette. Red and Blue run as a Super Game Boy (a DMG
// cart): there the icon's three shades go through the game's OBP0 and the SGB palette of the screen's area, as a sprite's
// would, so their fades and each place's colours come out as the game draws them.

#include "pk_gb_follow.h"
#include <stdbool.h>
#include <stdio.h>
#include <string.h>
#include <mgba/core/core.h>
#include <mgba/internal/gb/gb.h>
#include <mgba/internal/gb/io.h>
#include <mgba/internal/gb/renderers/software.h>

#define GBF_W 16
#define GBF_H 16
#define GBF_BEHIND 16            // pixels of path between the player and the follower
#define GBF_TRAIL 64
#define GBF_PX 64          // the player's 16 x 16 on screen (OAM 0x48 / 0x4C)
#define GBF_PY 60

// Each cart's RAM (pret/pokecrystal, pret/pokegold, pret/pokered; D000+ is WRAM bank 1 on the Color). Crystal's is the
// same in rev 0, rev 1, Australia and the German cart, Gold / Silver's in English and German; the French, Italian and Spanish carts too. Red and Blue keep no
// object struct: their tile is wXCoord / wYCoord, their grass the player's sprite state (wSpritePlayerStateData2's
// GRASSPRIORITY), and German Red / Blue are English's + 5 from wOnSGB (CF1B) up, like Gen1Reader's GEN1_RED_DE.
struct gbf_ram_map {
    uint16_t tileX, tileY;     // the player's map tile (Crystal / Gold / Silver: its object struct's +0x12 / +0x13)
    uint16_t grass;            // a byte whose grassMask bit is set while the player stands in tall grass
    uint8_t grassMask;
    uint16_t stateFlags;       // a menu / text up: wStateFlags bit 6 (Crystal), wFontLoaded bit 0 (Red / Blue); 0 = no such flag
    uint8_t stateMask;
    uint16_t battleMode;
    uint16_t playerState;
    uint8_t surfA, surfB;      // playerState's surfing values (Crystal / Gold / Silver 4 / 8, Red / Blue's wWalkBikeSurfState 2)
    uint16_t mapGroup, mapNumber;
    uint16_t vblank;           // hVBlank: 1 = the battle transition's (VBLANK_CUTSCENE); 0 = none
    uint16_t spritesUpdate;    // wUpdateSpritesEnabled (Red / Blue): 1 on the field, 0xFF from the battle transition on (a
                               // trainer battle sets wIsInBattle only after it); 0 = none
};
static const struct gbf_ram_map gbfCrystal = {
    0xD4D6 + 0x12, 0xD4D6 + 0x13, 0xD4D6 + 0x05, 0x08, 0xD0ED, 0x40, 0xD22D, 0xD95D, 4, 8, 0xDCB5, 0xDCB6, 0xFF9E, 0 };
static const struct gbf_ram_map gbfGoldSilver = {
    0xD1FD + 0x12, 0xD1FD + 0x13, 0xD1FD + 0x05, 0x08, 0, 0, 0xD116, 0xD682, 4, 8, 0xDA00, 0xDA01, 0xFFA0, 0 };
static const struct gbf_ram_map gbfRedBlue = {
    0xD362, 0xD361, 0xC207, 0x80, 0xCFC4, 0x01, 0xD057, 0xD700, 2, 2, 0xD35E, 0xD35E, 0, 0xCFCB };
static const struct gbf_ram_map gbfRedBlueDe = {
    0xD367, 0xD366, 0xC207, 0x80, 0xCFC9, 0x01, 0xD05C, 0xD705, 2, 2, 0xD363, 0xD363, 0, 0xCFD0 };

// Japanese Green in LandaR's English translation (pret/pokegreen's symbols: the Japanese cart's RAM, its sprite state where Red's is).
static const struct gbf_ram_map gbfGreen = {
    0xD2E1, 0xD2E0, 0xC207, 0x80, 0xCFAB, 0x01, 0xD034, 0xD67F, 2, 2, 0xD2DD, 0xD2DD, 0, 0xCFB2 };

static const struct { uint32_t crc; const struct gbf_ram_map* ram; } gbfCarts[] = {
    { 0x3358E30Au, &gbfCrystal }, { 0xEE6F5188u, &gbfCrystal }, { 0xBB6DD80Cu, &gbfCrystal }, { 0x616D85DEu, &gbfCrystal },
    { 0x878B2AA7u, &gbfCrystal }, { 0xD45AC039u, &gbfCrystal }, { 0xFF0A6F8Au, &gbfCrystal },   // French, Italian, Spanish
    // Gold, Silver (USA, Europe), Goldene Edition, Silberne Edition
    { 0x6BDE3C3Eu, &gbfGoldSilver }, { 0x8AD48636u, &gbfGoldSilver }, { 0x4889DFAAu, &gbfGoldSilver }, { 0x96C9DB95u, &gbfGoldSilver },
    { 0x37A70702u, &gbfGoldSilver }, { 0xE0C216EAu, &gbfGoldSilver }, { 0x4C184CE3u, &gbfGoldSilver },
    { 0xCBA6D2D4u, &gbfGoldSilver }, { 0x3434A92Bu, &gbfGoldSilver }, { 0x1D9FAAC5u, &gbfGoldSilver },
    // Red, Blue (USA, Europe), Rote Edition, Blaue Edition
    { 0x9F7FDD53u, &gbfRedBlue }, { 0xD6DA8A1Au, &gbfRedBlue }, { 0x89197825u, &gbfRedBlueDe }, { 0x9C336307u, &gbfRedBlueDe },
    // Version Rouge / Bleue, Versione Rossa / Blu, Edicion Roja / Azul: German Red's RAM
    { 0x337FCE11u, &gbfRedBlueDe }, { 0x50E2FC1Du, &gbfRedBlueDe }, { 0x2945ACEBu, &gbfRedBlueDe }, { 0x4D0984A9u, &gbfRedBlueDe },
    { 0xD8507D8Au, &gbfRedBlueDe }, { 0xD95416F9u, &gbfRedBlueDe },
    // Pocket Monsters Green (Japan) (En) v1.0 (LandaR)
    { 0x5B4CDEBBu, &gbfGreen },
};
static const struct gbf_ram_map* gbfRam = &gbfCrystal;

static struct {
    bool known, show, have;
    uint32_t icon[2][GBF_W * GBF_H];   // two frames, XBGR with the alpha in the top byte (0 = see-through)
    uint8_t shade[2][GBF_W * GBF_H];   // the same as a sprite's pixel values 1-3 by brightness (0 = see-through), for a DMG cart
    // the path
    int camX, camY;
    uint8_t lastScx, lastScy, lastMapGroup, lastMapNum, lastTileX, lastTileY;
    bool started;
    int tx[GBF_TRAIL], ty[GBF_TRAIL];
    uint8_t tgrass[GBF_TRAIL];
    int tn;
    int walked;              // pixels of path since it last started (the follower waits for its first step)
    unsigned pathPx;         // pixels walked in all: its two poses change with its steps
    int facing;              // 0 down, 1 up, 2 left, 3 right
    unsigned tick;
    char why[48];
    int sx, sy;
    uint32_t c0, c3;
    unsigned movedAt;
} gbf;

static inline uint8_t gbf_ram(const struct GB* gb, uint32_t a) {
    if (a >= 0xC000 && a < 0xD000) return gb->memory.wram[a - 0xC000];
    if (a >= 0xD000 && a < 0xE000) return gb->memory.wram[4096 + a - 0xD000];
    if (a >= 0xFF80 && a < 0xFFFF) return gb->memory.hram[a - 0xFF80];
    return 0;
}

int pk_gb_follow_knows(uint32_t crc) {
    for (unsigned i = 0; i < sizeof gbfCarts / sizeof gbfCarts[0]; i++)
        if (gbfCarts[i].crc == crc) return 1;
    return 0;
}

static const struct mCore* gbfCore;   // the core the cart was last checked for

/** A new core (another game, a restart): which cart it runs, by its CRC32. */
static void gbf_check(struct mCore* core) {
    if (core == gbfCore) return;
    gbfCore = core;
    uint32_t crc = 0;
    if (core->platform(core) == mPLATFORM_GB) core->checksum(core, &crc, mCHECKSUM_CRC32);
    pk_gb_follow_configure(crc);
}

void pk_gb_follow_forget(void) {
    gbfCore = NULL;
    gbf.known = false;
    // a new core starts with no follower (EmulatorEngine sends its icon / show again only when they change from that)
    gbf.show = false;
    gbf.have = false;
}

int pk_gb_follow_runs(const struct mCore* core) {
    // any thread: only the emu thread's frames check a cart (gbf_check), so this reads what they found
    return core && core == gbfCore && gbf.known;
}

void pk_gb_follow_lost(void) {
    gbf.started = false;
    gbf.walked = 0;
}

void pk_gb_follow_configure(uint32_t crc) {
    gbf.known = false;
    for (unsigned i = 0; i < sizeof gbfCarts / sizeof gbfCarts[0]; i++)
        if (gbfCarts[i].crc == crc) { gbf.known = true; gbfRam = gbfCarts[i].ram; }
    gbf.started = false;
    gbf.tn = 0;
    gbf.walked = 0;
}

void pk_gb_follow_set(const uint32_t* argb) {
    if (!argb) {
        gbf.have = false;
        return;
    }
    for (int f = 0; f < 2; f++)
        for (int i = 0; i < GBF_W * GBF_H; i++) {
            uint32_t c = argb[f * GBF_W * GBF_H + i];
            uint32_t a = c >> 24;
            gbf.icon[f][i] = a < 128 ? 0 : 0xFF000000u | (c & 0xFFu) << 16 | (c & 0xFF00u) | ((c >> 16) & 0xFFu);
            // Red / Blue's party icons are white, a colour and black (their pixel values 1, 2, 3 through OBP0)
            int lum = (int) (((c >> 16) & 0xFF) * 30 + ((c >> 8) & 0xFF) * 59 + (c & 0xFF) * 11) / 100;
            gbf.shade[f][i] = a < 128 ? 0 : lum >= 200 ? 1 : lum >= 64 ? 2 : 3;
        }
    gbf.have = true;
}

void pk_gb_follow_show(int on) {
    gbf.show = on != 0;
}

static void gbf_restart(int camX, int camY, bool grass) {
    gbf.tn = 1;
    gbf.tx[0] = camX;
    gbf.ty[0] = camY;
    gbf.tgrass[0] = grass;
    gbf.walked = 0;
}

static void gbf_push(int x, int y, bool grass) {
    if (gbf.tn == GBF_TRAIL) {
        memmove(gbf.tx, gbf.tx + 1, (GBF_TRAIL - 1) * sizeof gbf.tx[0]);
        memmove(gbf.ty, gbf.ty + 1, (GBF_TRAIL - 1) * sizeof gbf.ty[0]);
        memmove(gbf.tgrass, gbf.tgrass + 1, GBF_TRAIL - 1);
        gbf.tn--;
    }
    gbf.tx[gbf.tn] = x;
    gbf.ty[gbf.tn] = y;
    gbf.tgrass[gbf.tn] = grass;
    gbf.tn++;
}

/** A battle, or its transition, under way. */
static bool gbf_inBattle(const struct GB* gb) {
    return gbf_ram(gb, gbfRam->battleMode) || (gbfRam->vblank && gbf_ram(gb, gbfRam->vblank) == 1) ||
        (gbfRam->spritesUpdate && gbf_ram(gb, gbfRam->spritesUpdate) != 1);
}

/** The camera's path this frame: moved, rebased (a redraw with the player where he was) or started again (a warp). */
static void gbf_track(const struct GB* gb) {
    const uint8_t scx = gb->memory.io[GB_REG_SCX], scy = gb->memory.io[GB_REG_SCY];
    const uint8_t mg = gbf_ram(gb, gbfRam->mapGroup), mn = gbf_ram(gb, gbfRam->mapNumber);
    const uint8_t px = gbf_ram(gb, gbfRam->tileX), py = gbf_ram(gb, gbfRam->tileY);
    const bool grass = (gbf_ram(gb, gbfRam->grass) & gbfRam->grassMask) != 0;
    if (!gbf.started) {
        gbf.started = true;
        gbf.camX = gbf.camY = 0;
        gbf_restart(0, 0, grass);
    } else {
        int dx = (int8_t) (scx - gbf.lastScx), dy = (int8_t) (scy - gbf.lastScy);
        bool sameMap = mg == gbf.lastMapGroup && mn == gbf.lastMapNum;
        int tdx = (int) px - gbf.lastTileX, tdy = (int) py - gbf.lastTileY;
        bool tileJump = tdx > 1 || tdx < -1 || tdy > 1 || tdy < -1;
        // a battle scrolls the screen as it slides in and out: none of that is the player walking
        bool field = (gb->memory.io[GB_REG_LCDC] & 0x80) && !gbf_inBattle(gb);
        if (!field) {
        } else if ((!sameMap || tileJump) && !(gbf.tick - gbf.movedAt <= 2 && dx >= -8 && dx <= 8 && dy >= -8 && dy <= 8)) {
            // a warp (the player stood through its fade): start again. Walking over a map's edge into the next
            // map changes the map and the tile numbers mid-step, the screen scrolling on: keep the path
            gbf_restart(gbf.camX, gbf.camY, grass);
        } else if (dx > 8 || dx < -8 || dy > 8 || dy < -8) {
            // the screen redrawn somewhere else with the player where he was: keep the path
        } else if (dx || dy) {
            gbf.camX += dx;
            gbf.camY += dy;
            gbf.movedAt = gbf.tick;
            gbf.walked += (dx < 0 ? -dx : dx) + (dy < 0 ? -dy : dy);
            if (gbf.walked > 1000) gbf.walked = 1000;
            gbf_push(gbf.camX, gbf.camY, grass);
            gbf.pathPx += (unsigned) ((dx < 0 ? -dx : dx) + (dy < 0 ? -dy : dy));
        }
    }
    gbf.lastScx = scx;
    gbf.lastScy = scy;
    gbf.lastMapGroup = mg;
    gbf.lastMapNum = mn;
    gbf.lastTileX = px;
    gbf.lastTileY = py;
}

/** The follower's place on the path: GBF_BEHIND pixels back from the newest point (or its start, before that). */
static void gbf_place(int* x, int* y, bool* grass) {
    int left = GBF_BEHIND;
    int i = gbf.tn - 1;
    while (i > 0) {
        int sx = gbf.tx[i] - gbf.tx[i - 1], sy = gbf.ty[i] - gbf.ty[i - 1];
        int len = (sx < 0 ? -sx : sx) + (sy < 0 ? -sy : sy);
        if (len >= left) {
            // part way along the step from i - 1 to i, facing the way it went
            *x = gbf.tx[i] - (sx * left) / (len ? len : 1);
            *y = gbf.ty[i] - (sy * left) / (len ? len : 1);
            *grass = gbf.tgrass[i - 1] || gbf.tgrass[i];
            if (sx > 0) gbf.facing = 3;
            else if (sx < 0) gbf.facing = 2;
            else if (sy > 0) gbf.facing = 0;
            else if (sy < 0) gbf.facing = 1;
            return;
        }
        left -= len;
        i--;
    }
    *x = gbf.tx[0];
    *y = gbf.ty[0];
    *grass = gbf.tgrass[0];
}

/** BG colour index at a screen pixel (| 0x80 = the tile has priority over sprites), or -1 under the window; its tile's
 * id and attributes in [tile] / [tileAttr]. With [windowIsScreen] (Red / Blue: with a menu or text up they show the
 * whole screen, box and all, through the window, WY 0) the window's pixel is read instead, like the BG's. */
static int gbf_bgIndex(const struct GB* gb, int x, int y, bool windowIsScreen, uint8_t* tile, uint8_t* tileAttr) {
    const uint8_t* io = gb->memory.io;
    const uint8_t* vram = gb->video.vram;
    uint8_t lcdc = io[GB_REG_LCDC];
    int bx, by, map;
    if ((lcdc & 0x20) && y >= io[GB_REG_WY] && x >= (int) io[GB_REG_WX] - 7) {
        if (!windowIsScreen) return -1;
        bx = x - ((int) io[GB_REG_WX] - 7);
        by = y - io[GB_REG_WY];
        map = (lcdc & 0x40) ? 0x1C00 : 0x1800;
    } else {
        bx = (x + io[GB_REG_SCX]) & 255;
        by = (y + io[GB_REG_SCY]) & 255;
        map = (lcdc & 0x08) ? 0x1C00 : 0x1800;
    }
    int cell = map + (by >> 3) * 32 + (bx >> 3);
    uint8_t id = vram[cell], attr = vram[0x2000 + cell];
    *tile = id;
    *tileAttr = attr;
    int base = (lcdc & 0x10) ? id * 16 : 0x1000 + (int8_t) id * 16;
    if (attr & 0x08) base += 0x2000;
    int row = by & 7, col = bx & 7;
    if (attr & 0x40) row = 7 - row;
    if (attr & 0x20) col = 7 - col;
    uint8_t lo = vram[base + row * 2], hi = vram[base + row * 2 + 1];
    int bit = 7 - col;
    int idx = ((lo >> bit) & 1) | (((hi >> bit) & 1) << 1);
    return idx | (attr & 0x80);
}

/** The game's sprites' opaque pixels over the follower's box; and whether the player's own sprite is up. */
static bool gbf_spriteMask(const struct GB* gb, int x0, int y0, uint8_t mask[GBF_H][GBF_W], int* playerPal) {
    bool player = false;
    uint8_t lcdc = gb->memory.io[GB_REG_LCDC];
    int h = (lcdc & 0x04) ? 16 : 8;
    memset(mask, 0, GBF_H * GBF_W);
    for (int n = 0; n < 40; n++) {
        const uint8_t* o = &gb->video.oam.raw[n * 4];
        int oy = o[0] - 16, ox = o[1] - 8;
        uint8_t tile = o[2], attr = o[3];
        if (ox >= GBF_PX && ox < GBF_PX + 16 && oy >= GBF_PY && oy < GBF_PY + 16 && o[2] != 0xFE) {
            if (!player) *playerPal = attr & 7;
            player = true;
        }
        if (oy >= y0 + GBF_H || oy + h <= y0 || ox >= x0 + GBF_W || ox + 8 <= x0) continue;
        if (h == 16) tile &= 0xFE;
        int base = ((attr & 0x08) ? 0x2000 : 0) + tile * 16;
        for (int r = 0; r < h; r++) {
            int sy = oy + r - y0;
            if (sy < 0 || sy >= GBF_H) continue;
            int tr = (attr & 0x40) ? h - 1 - r : r;
            uint8_t lo = gb->video.vram[base + tr * 2], hi = gb->video.vram[base + tr * 2 + 1];
            for (int c = 0; c < 8; c++) {
                int sx = ox + c - x0;
                if (sx < 0 || sx >= GBF_W) continue;
                int bit = (attr & 0x20) ? c : 7 - c;
                if (((lo >> bit) & 1) | ((hi >> bit) & 1)) mask[sy][sx] = 1;
            }
        }
    }
    return player;
}

// A renderer colour as XBGR: the libretro build keeps 16-bit ones (5-6-5, red high), rounded as its frame conversion is
// (pk_wide_gb.c's gbPaletteRaw); the app's are XBGR already. The frame handed in is XBGR either way.
static inline uint32_t gbf_native(color_t c) {
#ifdef COLOR_16_BIT
    uint32_t r = (c >> 11) & 31, g = (c >> 5) & 63, b = c & 31;
    g |= g >> 5;
    return ((b << 3 | b >> 2) << 16) | ((g << 2 | g >> 4) << 8) | (r << 3 | r >> 2);
#else
    return (uint32_t) c;
#endif
}

static inline uint32_t gbf_liveColor(const struct GB* gb, int i) {
    const struct GBVideoSoftwareRenderer* r = (const struct GBVideoSoftwareRenderer*) gb->video.renderer;
    return gbf_native(r->palette[r->lookup[i]]);
}

static bool gbf_hidden(const char* why) {
    snprintf(gbf.why, sizeof gbf.why, "%s", why);
    return true;
}

void pk_gb_follow_frame(struct mCore* core, uint32_t* video, int w, int h, int stride) {
    gbf.tick++;
    gbf.sx = gbf.sy = -999;
    if (!core || core->platform(core) != mPLATFORM_GB || w != 160 || h != 144) return;
    gbf_check(core);
    if (!gbf.known) return;
    const struct GB* gb = (const struct GB*) core->board;
    gbf_track(gb);
    if (!gbf.show || !gbf.have) {
        gbf_hidden(gbf.have ? "off" : "no icon");
        return;
    }
    const uint8_t lcdc = gb->memory.io[GB_REG_LCDC];
    if (!(lcdc & 0x80) || !(lcdc & 0x02)) { gbf_hidden("objects off"); return; }
    if (gbf_inBattle(gb)) { gbf_hidden("battle"); return; }
    uint8_t state = gbf_ram(gb, gbfRam->playerState);
    if (state == gbfRam->surfA || state == gbfRam->surfB) { gbf_hidden("surfing"); return; }
    // a Super Game Boy's screen frozen or blanked (MASK_EN): the game shows no live picture
    const struct GBVideoSoftwareRenderer* sr = (const struct GBVideoSoftwareRenderer*) gb->video.renderer;
    const bool dmg = !(gb->model & GB_MODEL_CGB);
    const bool sgb = dmg && (gb->model & GB_MODEL_SGB);
    if (sgb && sr->d.sgbRenderMode) { gbf_hidden("sgb mask"); return; }
    if (gbf.walked == 0) { gbf_hidden("waiting for a step"); return; }
    int px, py;
    bool grass;
    gbf_place(&px, &py, &grass);
    int x0 = GBF_PX + (px - gbf.camX), y0 = GBF_PY + (py - gbf.camY);
    if (x0 == GBF_PX && y0 == GBF_PY) { gbf_hidden("under the player"); return; }
    uint8_t mask[GBF_H][GBF_W];
    int pal = 0;
    if (!gbf_spriteMask(gb, x0, y0, mask, &pal)) { gbf_hidden("no player sprite"); return; }
    // a menu / text box up: Crystal says so in wStateFlags, Red / Blue in wFontLoaded; Gold / Silver keep no such flag,
    // so there the font's tiles always stay over it (their map tiles end at 0x5F, the font's start at 0x60; Red / Blue's
    // tilesets too, their text box frame being 0x79-0x7E and the letters 0x80 up)
    bool textUp = !gbfRam->stateFlags || (gbf_ram(gb, gbfRam->stateFlags) & gbfRam->stateMask) != 0;
    bool front = y0 > GBF_PY;
    // The scene's light off the player's palette: colour 0 against the day's (27, 31, 27) for fades to black and
    // the night, colour 3 (black by day) for fades to white.
    uint32_t c0 = gbf_liveColor(gb, 32 + pal * 4), c3 = gbf_liveColor(gb, 32 + pal * 4 + 3);
    int mr = (int) (c0 & 0xFF) * 256 / 222, mg = (int) ((c0 >> 8) & 0xFF) * 256 / 255, mb = (int) ((c0 >> 16) & 0xFF) * 256 / 222;
    if (mr > 256) mr = 256;
    if (mg > 256) mg = 256;
    if (mb > 256) mb = 256;
    gbf.c0 = c0;
    gbf.c3 = c3;
    int wr = (int) (c3 & 0xFF), wg = (int) ((c3 >> 8) & 0xFF), wb = (int) ((c3 >> 16) & 0xFF);
    // two poses, the other one each tile walked (half steps looked hectic): still while the player stands
    int frame = (int) (gbf.pathPx / 16) & 1;
    const uint32_t* icon = gbf.icon[frame];
    const uint8_t* shade = gbf.shade[frame];
    bool flip = gbf.facing == 3;
    snprintf(gbf.why, sizeof gbf.why, "shown");
    gbf.sx = x0;
    gbf.sy = y0;
    for (int j = 0; j < GBF_H; j++) {
        int y = y0 + j;
        if (y < 0 || y >= h) continue;
        for (int i = 0; i < GBF_W; i++) {
            int x = x0 + i;
            if (x < 0 || x >= w) continue;
            uint32_t c = icon[j * GBF_W + (flip ? GBF_W - 1 - i : i)];
            if (!c) continue;
            if (!front && mask[j][i]) continue;
            uint8_t tileId, tileAttr;
            int bg = gbf_bgIndex(gb, x, y, dmg, &tileId, &tileAttr);
            if (bg < 0) continue;                                   // the window over it
            if ((bg & 0x80) && (bg & 3)) continue;                  // a BG tile with priority
            if (grass && j >= GBF_H / 2 && (bg & 3)) continue;         // tall grass round its feet
            // a menu / text box: its frame and letters (tiles 0x60 and up in VRAM bank 0) stay over it; a map tile
            // from bank 1 can have such an id too, and doesn't
            if (textUp && tileId >= 0x60 && !(tileAttr & 0x08)) continue;
            if (dmg) {
                // a DMG cart: the shade through OBP0, then the screen's palette there (the SGB's attribute for this
                // 8 x 8 area, as GBVideoSoftwareRendererFinishScanline picks it)
                int p = 0;
                if (sgb) {
                    p = sr->d.sgbAttributes[(x >> 5) + 5 * (y >> 3)];
                    p >>= 6 - ((x / 4) & 0x6);
                    p = (p & 3) << 2;
                }
                uint32_t dc = gbf_native(sr->palette[p | sr->lookup[0x20 + shade[j * GBF_W + (flip ? GBF_W - 1 - i : i)]]]);
                video[y * stride + x] = dc | 0xFF000000u;
                continue;
            }
            int r = (int) (c & 0xFF) * mr >> 8, g = (int) ((c >> 8) & 0xFF) * mg >> 8, b = (int) ((c >> 16) & 0xFF) * mb >> 8;
            r = r + (255 - r) * wr / 255;
            g = g + (255 - g) * wg / 255;
            b = b + (255 - b) * wb / 255;
            video[y * stride + x] = (uint32_t) r | (uint32_t) g << 8 | (uint32_t) b << 16 | 0xFF000000u;
        }
    }
}

void pk_gb_follow_info(char* out, int n) {
    snprintf(out, (size_t) n, "known=%d show=%d icon=%d walked=%d trail=%d cam=%d,%d at=%d,%d facing=%d c0=%06x c3=%06x %s", gbf.known,
        gbf.show, gbf.have, gbf.walked, gbf.tn, gbf.camX, gbf.camY, gbf.sx, gbf.sy, gbf.facing, gbf.c0 & 0xFFFFFF, gbf.c3 & 0xFFFFFF, gbf.why);
}
