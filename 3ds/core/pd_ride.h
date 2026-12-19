// RIDE ON (RideOn.kt): the player's bike swapped for one of our vehicles. The rider goes into the hero's own bike
// sheets in the running ROM (blocks the core patches in: their upper body from the standing frames, their leg in the
// hero's colours, clear where the vehicle's front parts go), the vehicle itself is a sprite of its own behind them
// (pk_wide.c's ride, PK_RIDE_BYTES). The data is the app's (3ds/tools/gen_ride.py -> pd_ride_gen.c).
#ifndef PD_RIDE_H
#define PD_RIDE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "pd_romart.h"

struct pd_game;

#define PD_RIDE_CHARS 6    // RED, LEAF, BRENDAN, MAY, RS_BRENDAN, RS_MAY
#define PD_RIDE_PARTS 4    // FR_BIKE, EM_MACH_BIKE, EM_ACRO_BIKE, OW_PAL
#define PD_RIDE_VEHICLES 2 // MOTORCYCLE, SCOOTER (RideVehicle 1, 2; 0 is the bike)
#define PD_RIDE_SMOKE_FRAMES 12
#define PD_RIDE_SPRITE_BYTES (3 * 1024 + PD_RIDE_SMOKE_FRAMES * 64 + 8)

// RideVehiclesGen.Art: the palette (0xRRGGBB, 0 unused), three views (south, north, west; 32 wide, the first 32 rows the
// rider's frame), the rider's cut row per view, the exhaust's puffs (16 x 8 frames) and where they go.
struct pd_ride_art {
    uint32_t palette[16];
    const uint8_t* views[3];
    int viewSize[3];
    int cut[3];
    const uint8_t* smoke;
    int smokeSize;
    int exhaust[6];
    int width;
};

extern const struct pd_blob_sig pd_ride_sigs[PD_RIDE_CHARS][PD_RIDE_PARTS];
extern const struct pd_ride_art pd_ride_vehicles[PD_RIDE_VEHICLES];
extern const char* const pd_ride_carts[];
extern const int pd_ride_cart_count;

// Whether RIDE ON may dress this game (the carts the app dresses: retail in every language, its checked hacks).
bool pd_ride_supported(const struct pd_game* g);

// The vehicle's sprite for pk_ride_set (RideOn.sprite): false for the bike (0) or an unknown one.
bool pd_ride_sprite(int vehicle, uint8_t frames[PD_RIDE_SPRITE_BYTES], uint8_t pal[32], int* width);

// One write into the ROM: [len] bytes at file offset [off], and the CRC32 of the file's bytes there now.
struct pd_ride_block {
    uint32_t off, crc;
    int len;
    uint8_t* data; // malloc'd
};

// The rider's writes for [vehicle] into the hero's bike sheets of g's ROM (the hero by [female]); how many (at most
// [cap]), 0 when there are none (the bike, the sheets not found). Free each block's data. Reads the whole ROM: not
// every frame.
int pd_ride_blocks(const struct pd_game* g, bool female, int vehicle, struct pd_ride_block* out, int cap);

// One bike sheet with the rider for [vehicle] made from [sheet] (its standing frames, as worn) in the hero's overworld
// palette [pal] (16 RGB555 colours): into [made], 9 frames (27 for the Acro bike) of 512 bytes; returns the size, 0 for the
// bike. PLAYER LOOK's builder runs it over the worn sheets (RideOn.withAppearance).
int pd_ride_sheet(int vehicle, bool acro, const uint8_t* sheet, const uint8_t* pal, uint8_t* made);

#endif
