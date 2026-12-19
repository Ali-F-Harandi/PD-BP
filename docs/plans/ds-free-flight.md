# FREE FLIGHT in the DS games

Status: planned (2026-11-30). Not started.

FREE FLIGHT and the scenic FLY exist for the GBA games (docs/DEVELOPMENT.md's "FREE FLIGHT and the scenic FLY",
`pk_flight.c`, `Flight.kt`, `ScenicFly.kt`). The DS games have only the game's own FLY called from the MAP tab
(`pk_nds_call.cpp`'s FLY functions, `Gen5Field.kt`). This plan brings the free flight itself to the DS games.

## What it is for the player

The same as on the GBA: TAKE OFF from the MAP tab, the QUICK MENU or the FREE FLIGHT hotkey; steer over the map at
flying speed (no collision, nothing a step would start); LAND where you like (outdoors, on a walkable tile); FLIGHT AREA
VISITED / ANYWHERE and its achievements pause; MAKEOVER > FLY ON's vehicles where the DS's sprites allow.

## The work, game by game

Order: HeartGold / SoulSilver (US) first (the decomp gives every name), then Platinum (US rev 1), then Black / White
and their sequels (no decomp: headless traces, as Gen5Field was mapped).

1. The player's map object while flying. Gen 4: `MapObject` (pret's `map_object.c`): its x / z in tiles, its movement
   state; the field's collision check (`FieldSystem_CheckCollision` and the step's tile behaviours) skipped while the
   flight's mark is set, the way the GBA flight holds movements in `ObjectEvent` instead of patching code. Find the
   least intrusive hold: a movement script written into the object each frame (the GBA way) if the DS's
   `MapObject` movement commands allow a held step with no collision, else a hook of ours on the collision call
   (pk_nds_call's hook mechanism, as FLY's).
2. Map loading while moving fast: Gen 4 loads map chunks around the player (`MapMatrix`, `LandDataManager`); crossing
   several in a second must not outrun the loader. Measure headless at WALK_FASTER-like speeds; cap the speed where it
   tears (the GBA mended MoveMapViewToBackup's leftovers: expect a DS equivalent).
3. The rider and the shadow: the player hidden, our bird (or vehicle) drawn. The DS has no free OBJ slot policy we
   own: draw it into the finished frame like `pk_flight_draw` (after melonDS's 2D, before EXPAND), screen space.
4. Landing: the GBA's rules (a walkable, non-water, non-ledge tile; not in a building) from the DS's tile behaviours
   (`MapObject` + `TileBehavior`); the warp-less landing is just letting the movement go.
5. Map names and the HUD: hold the place sign while flying (Gen 4's `MapNamePopUp`).
6. States: the flight's mark in the game's RAM (as the GBA keeps it in the object), so a state taken in the air comes
   back flying.
7. SCENIC FLY on the DS: the same route search over the DS's map matrix connections; later.

## Checks

Headless with nds_dump (its `watch`, `trace`, a new `ndsflight` command mirroring mgba_dump's `flighton`): take off on
Route 29, fly to New Bark Town and Cherrygrove, land; cross three matrix chunks at full speed; a state in the air,
loaded; EXPAND on and off; FF. Then on the Thor.

## Risks

- Map streaming: the DS loads 3D map chunks on the fly; flying faster than walking may show unloaded chunks.
- No decomp for Gen 5: every address there from traces.
