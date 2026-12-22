# USE / GIVE / TAKE, PC anywhere, FLY, FREE FLIGHT

**USE on the ITEMS tab** (`FieldItems.kt`, retail FireRed rev 1 / Emerald): a Repel is used by calling the game's own
VarGet / VarSet / CheckBagHasItem / RemoveBagItem between frames (`MgbaCore.pkCall`, the main core's pk_call returning r0),
only while ArePlayerFieldControlsLocked is 0 and no battle / menu screen is up; the functions' code is CRC-checked first.
The game's own step counter then runs it out. mgba_dump's `call` prints r0 to test such calls.

**USE on a Pokémon / GIVE / TAKE** (`FieldItems.kt`'s `PartyItemFns`, `fieldItemsFor(code, rev)`; retail English FireRed rev 1, LeafGreen rev 0 / 1, Emerald - with Kaizo, same code - Ruby and Sapphire rev 1 / 2): medicine and PP items go
through the game's PokemonItemUseNoEffect (which slots / moves light up in the PARTY-slot pick, `ItemPartyPicker`) and
ExecuteTableBasedItemEffect(mon, item, slot, move), then RemoveBagItem; GIVE / TAKE set the held item with SetMonData (it
re-encrypts and fixes the checksum), its `&item` in `scratch` - EWRAM past the build's last symbol, put back after - written by
`MgbaCore.pkWriteBytes` (EWRAM / IWRAM only). `pk_call` takes r0-r3. GIVE follows the game's switch order (the new item out,
the old one in, both back on a full bag); every path undoes the bag if SetMonData didn't take. Not Rare Candy / stones (the
party menu's level-up and evolution), not Mail. Addresses come from pret's pokefirered built clean as firered_rev1 (= retail;
LeafGreen / Ruby / Sapphire likewise from pokefirered / pokeruby built clean, each SHA1 = the retail ROM). Bag rows the ROM can act on get the Poké Ball mark (`PixelIcons.itemAction`, a legend under the
list), only where `party` is set. Checked headless (damage / status / PP poked with SetMonData, the calls, an in-game save, a
reboot from the `.srm`: every change kept, checksums valid) and in the app on the API 32 emulator. The other languages
(and English FireRed / Ruby / Sapphire rev 0) are generated: `scripts/port_field_items.py <multi-language dir>` maps each English
table's functions (code bytes, else BL-masked), party globals and gItems (literal pools) into the port and checks them against the
ROM (gItems' records, the Repel's steps, the mapped field-use routines = what gItems points at) -> `FieldItemsPortsGen.kt`,
35 ROMs, each checked headless like the English ones; since 2026-10-14 the Japanese Emerald / Ruby / Sapphire too (40):
their rebuilt code needs the fallbacks - gItems by its records (`detect_items`), fieldControlsLocked from the
ScriptContext2 trio (`controls_trio`), the small FLY functions by their code alone (`short_code`), the PC special's
index searched (Japanese Emerald's is 60). FLY and PC opened headless on Japanese Emerald and Ruby (English saves). Hacks
that are retail code edited in place (`fieldItemsForGame`, by GameKind): Glazed (Emerald's table, its hooked VarGet / VarSet's CRCs),
Orange Islands and Ultra Violet (FireRed rev 0's), and the CFRU hacks (Unbound, Radical Red, Odyssey, Amethyst, Gaia, Sword and
Shield: FireRed rev 0's functions, each hack's own gItems; S&S keeps Berries / Mail in pocket 2, so only the TM pocket is kept out
by pocket there). CFRU boxes are plaintext: no checksum to check, their own GetMonData reads the changes back after a reboot. Emerald has no
PokemonItemUseNoEffect: its check is ExecuteTableBasedItemEffect on the Pokémon with its 100 bytes put back (`itemNoEffect = null`;
mgba_dump's `memsnap` / `memrestore` check it the same way). **Recharged Emerald** (a gcc rebuild: no retail code, but retail's
BPEE code / revision / kind) gets its tables from its config (`NativeConfig.fieldItems` -> `TelemetrySampler.knownFieldItems`,
which `fieldItemsForGame` takes before the kind; the activity's support cache keys on the table too):
`FieldItemsRechargedEmeraldGen.kt` by `scripts/find_field_items_recharged_emerald.py`, which finds each function through the
game's own callers (gScriptCmdTable's additem / removeitem / checkitem, a Repel's / Potion's fieldUseFunc down to Task_UseRepel and
ItemUseCB_Medicine, script.c's lock trio). Its differences, each a field now: struct Item is 48 bytes with holdEffectParam at 0x15
(`itemParamOffset`), pockets 4 TMs / 6 key items; GetMonData's ids from SPECIES on are 9 later (`monFieldShift`: 9 fields of its
own before ENCRYPT_SEPARATOR); Task_UseRepel also zeroes its Lure's vars 0x4055 / 0x404E and keeps the Repel in 0x4052
(`repelClearVars`, `lastRepelVar`). Its PEWTER ARARE (62) runs the medicine routine with no effect entry, so it isn't offered;
Lures (52-54) aren't either. Checked headless on all three builds the retail way (calls, the dry run leaving RAM untouched but the
stack, an in-game save, a reboot keeping every change; scratch 0x0203FFF0: nothing past 0x0203D600 is ever written).

**FLY on the MAP tab** (`Fly.kt`, `FlyFns` on `FieldItemFns.fly`; retail English FireRed rev 1, LeafGreen rev 0 / 1, Emerald): a FLY button when the ROM's code
matches and a party Pokémon knows MOVE_FLY (19). The party menu's checks in its order (fields locked = NOT NOW, the badge flag,
SetUpFieldMove_Fly = may fly from this map), the list = sMapFlyDestinations' sections whose GetMapsecType is VISITED; a pick runs
LockPlayerFieldControls + FadeScreen(FADE_TO_BLACK), then ~30 frames later (`requestFieldItemJob(delayFrames)`) gPartyMenu.slotId
= the flyer and SetFlyWarpDestination(mapsec) - the game plays its own cut-in, flight and landing. A failed second step fades
back in and unlocks. Checked headless on the user's FireRed save (landed outside Cerulean's Pokémon Center, controls free).
Emerald has no SetFlyWarpDestination: `HealWarp` replays CB_ExitFlyMap (sMapHealLocations' heal location, Littleroot by
gender, Ever Grande = the city, Battle Frontier past the table) + ReturnToFieldFromFlyMapSelect; checked headless (Fortree).
Since 2026-10-14 also every language port + FireRed rev 0 (`port_field_items.py` maps FlyFns: code, gPartyMenu /
gSaveBlock2Ptr by pool, sMapFlyDestinations by pool or bytes) and the hacks on FireRed rev 0's code (Radical Red, Ultra
Violet; Gaia, Odyssey, Amethyst, Sword and Shield, Orange Islands through `GET_MAPSEC_TYPE_U16`, their 16-bit map section
patch of GetMapsecType) - flown headless on each (a party Pokémon given the move by SetMonData, badges poked in where
missing). Emerald Kaizo is off: the shortcut's ReturnToField from the live field crashed its map reload (its own Fly map
works). Ruby / Sapphire (`FLY_RUBY` / `FLY_SAPPHIRE`, every language but Japanese): Emerald's HealWarp with their own
pieces - SetUpFieldMove_Fly there also sets the party menu's callbacks, so `mapHeader` makes the gate
Overworld_MapTypeAllowsTeleportAndFly(gMapHeader.mapType); the static Fly map type function (0x080FB778 in rev 1); the
cut-in's gLastFieldPokeMenuOpened; gSaveBlock2 in place (`saveBlock2Static`). Glazed flies with Emerald's (its towns are
Hoenn's map slots, CB_ExitFlyMap retail's). Unbound (`flyUnbound`): CFRU jumps GetMapsecType / SetFlyWarpDestination
into its own code - a visited flag per section from 0x57, and a list of 10-byte fly spots per region (Borrius: 27 at
0x09FE6694, `FlySpots`, which also gives FLY its towns); the region is GetSelectedRegionMap = sRegionMap (0x020399D4)
+0x479B, NULL on the field, so `RegionMapPin` aims it at a zero scratch byte for the call (unpinned, the warp read
garbage and landed in an indoor battle room). The expansion hacks (2026-10-14: Heart and Soul, Lazarus, Emerald Imperium)
get FLY and PC only (`FieldItemFns.bagActions = false`; 0 = an unused function the CRCs skip): addresses from a build of
their source (Heart and Soul's repo at 2.0.6) or of pokeemerald-expansion 1.10.0 (Lazarus, Imperium), plain `make`
with Debian's arm-none-eabi-gcc 12 in a container, each function then found in the release by its masked first
instructions, else through its callers' BLs (votes), else small ones by their RAM byte (the field-lock trio). The
expansion renumbered MON_DATA (MOVE1 20; IS_EGG 54 Heart and Soul / 52) - `FlyFns.monMoveField` / `monEggField`;
Heart and Soul gates FLY with gFieldMoveInfo's IsFieldMoveUnlocked_Fly / SetUpFieldMove_Fly. SoulGold too (four builds,
`fieldItemsCandidatesForGame` lets the CRCs pick; MOVE1 / IS_EGG 21 / 55; its GetMapsecType takes the section - 0xC3, its
PC is special 71). Seaglass (Lazarus's table ported, PC too) and TMT2 (expansion 1.12.3: functions matched by
instruction sequence against that tag's build, then checked; FLY only), R.O.W.E. and Mariomon 1.5.x (retail's table ported;
R.O.W.E.'s CB_ExitFlyMap switch decoded) and Quetzal Alpha 9 (Hoenn's towns; its own badge check as the flag check) since
2026-11-11. Rogue refuses FLY in its own party menu: none there. Not done: Mariomon 1.2.x / 1.3, Recharged Yellow, Celia. The button is the party menu's field-move
blue (`OptionColors.fieldMove` / `fieldMoveLayers`), under PLACES; the map buttons sit top right on every map (Emerald-style maps had them bottom left, over Hoenn) but Heart and
Soul's and R.O.W.E.'s (`BOTTOM_ROW_MAPS`: land and routes fill their top right), which get one row along the bottom left,
on the sea left of the label window - checked on all three of R.O.W.E.'s maps (ui-preview `rowe-map-region*`).

**FREE FLIGHT + the scenic FLY** (2026-11-10, retail FireRed rev 1 and Emerald; then FireRed rev 0, LeafGreen, Ruby / Sapphire, every language (port_field_items.py's port_flight), the randomized builds, Emerald Legacy and the hacks on retail code - Radical Red, Unbound, Glazed, Ultra Violet, Orange Islands, Ghost Grey (its blank bird: the balloon, in greys), Let's Go, Odyssey, Gaia, Amethyst, Sword and Shield, GS Chronicles, Rocket Edition, Ash Gray, Emerald Kaizo (FLY over the map only: `classicFly` false, its warp crashed), Royal Sapphire (retail Sapphire's record under its own name), and the expansion hacks Imperium, Lazarus, Heart and Soul, Seaglass, TMT2, R.O.W.E., Mariomon 1.5.x, Quetzal Alpha 9 and SoulGold's five builds (their following Pokemon removed at take-off and brought back once down: `followerRemove` / `followerUpdate`; SoulGold's 11-bit grid: `mapGridUndefined`); the player inanimate while up (fast movements' step anims ran past FireRed's table: Rocket Edition reset) - `flightAllowed`, docs/DEVELOPMENT.md's "Which games"; `pk_flight.c` after every frame, `Flight.kt`, `ScenicFly.kt`,
`FLIGHT_FIRERED_REV1` / `FLIGHT_EMERALD` on `FieldItemFns.flight` - Emerald's from pret's `symbols` branch, its rider a sprite of its own; NEW tags `FREE_FLIGHT` / `SCENIC_FLY`; docs/DEVELOPMENT.md's section): TAKE OFF / LAND on the
MAP tab, the QUICK MENU (`QuickAction.FLIGHT`) and the FREE FLIGHT hotkey; MAKEOVER > FLY ON (`FlightVehicle`, NEW tag `FLY_ON`) swaps the bird for our own balloon / helicopter / zeppelin / plane; MAKEOVER > RIDE ON (`RideOn.kt`, `RideVehicle`, `Prefs.rideVehicleId`, NEW tag `RIDE_ON`; `scripts/gen_ride_vehicles.py` -> `RideVehiclesGen.kt`) swaps the bike for a motorcycle / scooter: PLAYER LOOK's patch leaves the rider alone in the hero's bike sheets (`RideOn.withAppearance`: after the look's writes, their upper body from their standing frames, holes where front parts go, no pedalling) and the vehicle is a sprite of its own behind them in its own 15 colours (`RideOn.Sprite` on `Patch.ride` -> `MgbaCore.pkRideSet` / `pkRideShow`, pk_wide.c's ride: OBJ tiles 944-975 as one 32 x 64 sprite (the wheels reach below the rider's frame), its exhaust smoke a 16 x 8 sprite behind it (tiles 942-943, `PK_RIDE_BYTES`), their OAM entries right after the player's with the game's later shown ones moved down a place for the frame (its tyre tracks and grass effects were drawn over the wheels), only while `onBike`, rider and vehicle bobbed a pixel together - slow standing, quick moving; mgba_dump `rideset` / `rideon`). Taking off (TAKE OFF, the scenic FLY) gets off the bike first (`offBikeThen`) (the rider in a standing pose facing west, the whole picture mirrored going east - never mirror the rider again; from behind / the front in the balloon going up / down: `upDown`) (`scripts/gen_flight_vehicles.py` -> `pk_flight_vehicles.h`, the player's sprite in its seat); GAMEPLAY > FLIGHT AREA (`FlightArea.kt`, NEW tag `FLIGHT_AREA`): VISITED (default) flies only over maps the save has seen (kept per save, seeded from its towns, the routes between them and maps with a beaten trainer), ANYWHERE pauses RetroAchievements from the first take-off; the companion's GAMEPLAY > FLY STYLE CLASSIC / SCENIC (`Prefs.flyStyleId`, SCENIC by default; the first scenic landing asks
KEEP IT / USE CLASSIC once, `FlyStyleAsk` in FeatureTip.kt where the tips show, `Prefs.flyStyleAsked`).
No ROM patch: controls locked, held movements written into the player's ObjectEvent (no collision; nothing a step triggers runs), the player
hidden with localId 127 (the game then skips its ground effects), the game's own FLY bird sprite at the player's fixed screen spot, a see-through
shadow drawn into each finished frame (`pk_flight_draw`, undone line by line where mGBA didn't redraw the line); with EXPAND the diagonal staircase is glided out (`pk_wide.c` flyBegin: the view moves at the velocity the flight means,
pulled toward the real camera; the window and the bird's OAM entry moved by the difference); diagonal steps quicker (8 / 6 / 4 / 2 frames a tile
by a running balance) so diagonals match the straight speed; the bird keeps its side view on a diagonal; the map's name sign is held still
(`flyLabel`); the grid's leftovers from FireRed's MoveMapViewToBackup mended once per map (`flMend`); no-fly stand-in maps (`FlightFns.noFly`:
SaffronCity_Connection). Its state is
in the game's RAM (that mark + the bird id in fieldEffectSpriteId), so states / REWIND taken in the air come back flying (`pk_flight_tick` adopts
them; `syncFlight` re-sends the same words every half second, which change nothing). SCENIC: A* over the maps joined by connections, pulled into
staircases, flown at WALK_FASTER with EXPAND at its widest step (`WideCamera.flightZoom`) and the game at `SCENIC_SPEED`; towns not joined to the
player's map (Saffron, the Sevii Islands) fly the classic way. mgba_dump: `flighton` / `flight` / `flightroute` / `flightinfo`. A native build of
mgba_dump on the Mac (no Docker) works: libmgba.a from `third_party/mgba` with cmake, then clang (2026-11-10, when Docker's VM kept crashing).
