// RIDE ON: RideOn.kt's rider and vehicle (pd_ride.h).
#include "pd_ride.h"

#include <stdlib.h>
#include <string.h>

#include "pd_game.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

enum { FR_BIKE, EM_MACH_BIKE, EM_ACRO_BIKE, OW_PAL };
enum { ENGINE_NONE = -1, ENGINE_FIRERED, ENGINE_EMERALD, ENGINE_RUBY };

// The art's leg colour (dark navy trousers), taken to the hero's palette.
#define LEG 0x39397B

static int engine_of(const struct pd_game* g) {
    if (!strncmp(g->code, "BPR", 3) || !strncmp(g->code, "BPG", 3)) return ENGINE_FIRERED;
    if (!strncmp(g->code, "BPE", 3)) return ENGINE_EMERALD;
    if (!strncmp(g->code, "AXV", 3) || !strncmp(g->code, "AXP", 3)) return ENGINE_RUBY;
    return ENGINE_NONE;
}

static int cmp_sha(const void* a, const void* b) { return strcmp(*(const char* const*) a, *(const char* const*) b); }

bool pd_ride_supported(const struct pd_game* g) {
    if (!g || !g->rom || engine_of(g) == ENGINE_NONE) return false;
    if (g->retail) return true;
    const char* key = g->sha1;
    return key[0] && bsearch(&key, pd_ride_carts, (size_t) pd_ride_cart_count, sizeof *pd_ride_carts, cmp_sha);
}

bool pd_ride_sprite(int vehicle, uint8_t frames[PD_RIDE_SPRITE_BYTES], uint8_t pal[32], int* width) {
    if (vehicle < 1 || vehicle > PD_RIDE_VEHICLES) return false;
    const struct pd_ride_art* art = &pd_ride_vehicles[vehicle - 1];
    memset(frames, 0, PD_RIDE_SPRITE_BYTES);
    for (int view = 0; view < 3; view++) {
        const uint8_t* v = art->views[view];
        // 4 x 8 tiles, row by row (OBJ 1D mapping); the rows past the view are empty.
        for (int t = 0; t < 32; t++)
            for (int i = 0; i < 32; i++) {
                const int x = (t % 4) * 8 + (i % 4) * 2, y = (t / 4) * 8 + i / 4;
                int px[2];
                for (int k = 0; k < 2; k++) {
                    const int at = y * 32 + x + k;
                    px[k] = at < art->viewSize[view] && !(v[at] & 0x80) ? v[at] & 0x0F : 0;
                }
                frames[view * 1024 + t * 32 + i] = (uint8_t) (px[0] | px[1] << 4);
            }
    }
    // The smoke: each 16 x 8 frame two tiles, left then right.
    const int smoke = 3 * 1024;
    for (int f = 0; f < PD_RIDE_SMOKE_FRAMES && f < art->smokeSize / 128; f++)
        for (int t = 0; t < 2; t++)
            for (int i = 0; i < 32; i++) {
                const int x = t * 8 + (i % 4) * 2, y = i / 4;
                const int a = art->smoke[f * 128 + y * 16 + x] & 15, b = art->smoke[f * 128 + y * 16 + x + 1] & 15;
                frames[smoke + f * 64 + t * 32 + i] = (uint8_t) (a | b << 4);
            }
    for (int k = 0; k < 6; k++) frames[smoke + PD_RIDE_SMOKE_FRAMES * 64 + k] = (uint8_t) (int8_t) art->exhaust[k];
    memset(pal, 0, 32);
    for (int i = 1; i < 16; i++) {
        const uint32_t c = art->palette[i];
        const int v = (int) ((c >> 19) & 31) | (int) ((c >> 11) & 31) << 5 | (int) ((c >> 3) & 31) << 10;
        pal[i * 2] = (uint8_t) v;
        pal[i * 2 + 1] = (uint8_t) (v >> 8);
    }
    *width = art->width;
    return true;
}

// Frame [k] of a 4x4-tile sheet as 32 x 32 palette indices.
static void decode(const uint8_t* sheet, int k, uint8_t* px) {
    const int base = k * 512;
    for (int t = 0; t < 16; t++)
        for (int i = 0; i < 32; i++) {
            const int v = sheet[base + t * 32 + i];
            const int x = (t % 4) * 8 + (i % 4) * 2, y = (t / 4) * 8 + i / 4;
            px[y * 32 + x] = (uint8_t) (v & 15);
            px[y * 32 + x + 1] = (uint8_t) (v >> 4);
        }
}

static void encode(const uint8_t* px, uint8_t* sheet, int k) {
    const int base = k * 512;
    for (int t = 0; t < 16; t++)
        for (int i = 0; i < 32; i++) {
            const int x = (t % 4) * 8 + (i % 4) * 2, y = (t / 4) * 8 + i / 4;
            sheet[base + t * 32 + i] = (uint8_t) (px[y * 32 + x] | px[y * 32 + x + 1] << 4);
        }
}

// The palette index (1-15) whose colour is closest to [rgb], weighted as the eye sees (RideOn.nearest).
static int nearest(const uint8_t* pal, int rgb) {
    const int r = rgb >> 16 & 0xFF, gg = rgb >> 8 & 0xFF, b = rgb & 0xFF;
    int best = 1;
    long bestD = 0x7FFFFFFF;
    for (int i = 1; i <= 15; i++) {
        const int c = pal[i * 2] | pal[i * 2 + 1] << 8;
        const int pr = (c & 31) << 3, pg = (c >> 5 & 31) << 3, pb = (c >> 10 & 31) << 3;
        const long d = (long) (pr - r) * (pr - r) * 3 + (long) (pg - gg) * (pg - gg) * 4 + (long) (pb - b) * (pb - b) * 2;
        if (d < bestD) {
            bestD = d;
            best = i;
        }
    }
    return best;
}

// One frame of the rider alone (RideOn.compose): their leg in [leg], their upper body where the vehicle has no front
// part, nothing else (the vehicle's sprite shows there).
static void compose(const uint8_t* rider, const struct pd_ride_art* art, int view, int leg, uint8_t* out) {
    const uint8_t* v = art->views[view];
    for (int i = 0; i < 32 * 32; i++) {
        const int b = i < art->viewSize[view] ? v[i] : 0;
        if (b & 0x80) out[i] = (uint8_t) leg;
        else if ((b & 0x40) && (b & 0x0F)) out[i] = 0;
        else out[i] = i / 32 <= art->cut[view] ? rider[i] : 0;
    }
}

// The bike frames' views: 0 south, 1 north, 2 west (the sheets' standing frames 0, 1, 2), by frame; the Acro bike's past
// the first nine by the Mach bike frame each matches.
static const uint8_t NINE[9] = { 0, 1, 2, 0, 0, 1, 1, 2, 2 };
static const uint8_t ACRO_MORE[18] = { 0, 3, 0, 4, 1, 5, 1, 6, 2, 7, 2, 8, 3, 4, 5, 6, 7, 8 };

int pd_ride_sheet(int vehicle, bool acro, const uint8_t* sheet, const uint8_t* pal, uint8_t* made) {
    if (vehicle < 1 || vehicle > PD_RIDE_VEHICLES) return 0;
    const struct pd_ride_art* art = &pd_ride_vehicles[vehicle - 1];
    const int leg = nearest(pal, LEG);
    int order[27], frames = 0;
    for (int k = 0; k < 9; k++) order[frames++] = NINE[k];
    if (acro)
        for (int k = 0; k < 18; k++) order[frames++] = NINE[ACRO_MORE[k]];
    uint8_t standing[3][32 * 32], px[32 * 32];
    for (int k = 0; k < 3; k++) decode(sheet, k, standing[k]);
    for (int k = 0; k < frames; k++) {
        compose(standing[order[k]], art, order[k], leg, px);
        encode(px, made, k);
    }
    return frames * 512;
}

int pd_ride_blocks(const struct pd_game* g, bool female, int vehicle, struct pd_ride_block* out, int cap) {
    const int engine = engine_of(g);
    if (engine == ENGINE_NONE || vehicle < 1 || vehicle > PD_RIDE_VEHICLES || !g->rom) return 0;
    const struct pd_ride_art* art = &pd_ride_vehicles[vehicle - 1];
    const int me = engine * 2 + (female ? 1 : 0);
    const struct pd_blob_sig* sigs[3];
    int parts[3], n = 0;
    if (engine == ENGINE_FIRERED) parts[n++] = FR_BIKE;
    else parts[n++] = EM_MACH_BIKE, parts[n++] = EM_ACRO_BIKE;
    parts[n++] = OW_PAL;
    for (int i = 0; i < n; i++) sigs[i] = &pd_ride_sigs[me][parts[i]];
    uint8_t* found[3] = { NULL };
    long at[3] = { -1, -1, -1 };
    pd_romart_find_at(g, sigs, n, found, at);
    const uint8_t* pal = found[n - 1];
    int count = 0;
    if (pal) {
        const int leg = nearest(pal, LEG);
        for (int i = 0; i < n - 1 && count < cap; i++) {
            if (!found[i] || at[i] < 0) continue;
            int order[27], frames = 0;
            for (int k = 0; k < 9; k++) order[frames++] = NINE[k];
            if (parts[i] == EM_ACRO_BIKE)
                for (int k = 0; k < 18; k++) order[frames++] = NINE[ACRO_MORE[k]];
            const size_t size = (size_t) frames * 512;
            if ((size_t) at[i] + size > g->romSize) continue;
            const uint8_t* sheet = g->rom + at[i];
            pk_rom_touch(sheet, size);
            uint8_t standing[3][32 * 32], px[32 * 32];
            for (int k = 0; k < 3; k++) decode(sheet, k, standing[k]);
            uint8_t* made = malloc(size);
            if (!made) continue;
            for (int k = 0; k < frames; k++) {
                compose(standing[order[k]], art, order[k], leg, px);
                encode(px, made, k);
            }
            out[count++] = (struct pd_ride_block) { (uint32_t) at[i], pd_crc32(sheet, size), (int) size, made };
        }
    }
    for (int i = 0; i < n; i++) free(found[i]);
    return count;
}
