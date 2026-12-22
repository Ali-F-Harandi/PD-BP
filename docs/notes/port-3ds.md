# The 3DS homebrew port (3ds/)

## 3DS port (`3ds/`, branch `port-3ds`)

A homebrew 3DS build, early preview (see `3ds/README.md`): a portable C core (`3ds/core/`) re-implements
the companion's reads (addresses generated from `gamedata/`: `pd_configs_gen.h`; decoding from `Gen3Mon.kt` - keep in sync) and
draws it at 320x240 in the OPTION look; `3ds/ctr/` runs GBA games on armGBA (`third_party/armgba`, ratherDashing's 3DS
fork at `3ds-v1.0.1`, armGBA 2.0's core: a recompiler; MPL-2.0, its GPL-2.0-only Gambatte left out, `3ds/emu/gb_none.c`) and Game Boy
games on libmgba (the same submodule). armGBA sits behind mGBA's own `struct mCore` (`3ds/emu/pd_armgba_core.c`), so the
shared C (`pk_wide.c`, `linux/*.c`) needs no change for it (a third, gpSP 3D at `third_party/gpsp`, EXPERIMENTAL, the library's GBA CORE
GPSP, the same way: `3ds/emu/pd_gpsp*.c`, linked into one object with only `pd_gpsp.keep`'s names global; code that branches on
`pd_armgba_is` and else assumes mGBA must check `pd_gpsp_is` too); the app's `pk_call.c` / `pk_host.c` / `pk_cheats.c` are built
as `*_mgba` there and `3ds/emu/pd_dispatch.c` picks. Code that reaches into mGBA's CPU or renderer checks `pd_armgba_is()`
first; armGBA's renderer can't be hooked (`pk_wide.c`'s `lineHookless`). 3ds/README.md's "Sound and speed" has the numbers. Its
tables, font, map layouts, guides (`Guide*.kt` + `GuideAreas*Gen.kt`, by a Kotlin-subset parser in
`tools/gen_guide.py`) are generated from the app's (`make -C 3ds tables`). Look at UI changes with `make -C
3ds preview` (PNGs from the RAM fixtures); `make -C 3ds azahar-test` boots the real `.3dsx` in the
Azahar emulator on a fixture test ROM (GBA homebrew that loads a fixture's RAM, `3ds/test/`). MAP,
POKéDEX and GUIDE read the ROM: `make -C 3ds decomps` builds pret's FireRed rev 1 / Emerald (retail
SHA1s, checked) into `3ds/build/decomps/`, the preview passes them in, and `fixture-roms` writes the
fixture ROM over the decomp's start (`fixture-*-rom.gba`: the tables sit past 0x08200000) - build/ only,
never committed. Only retail English FireRed / LeafGreen / Emerald so far (ROM table addresses for FireRed
rev 1 and Emerald only: rev 0 / LeafGreen get MAP but no POKéDEX, and GUIDE without wild / BOSS); runs on a New 3DS
(first tried 2026-11-04: `3ds/README.md`). Every release carries `pokedaisy.cia` too (HOME Menu, FBI) and its QR code, from `.github/workflows/3ds.yml`
(release.yml's last job; on a local release run by hand, docs/RELEASING.md): the same ELF packed by `3ds/tools/make_cia.sh` with
`3ds/ctr/cia/` (armGBA's permissions, our banner). Its tabs: PARTY, BAG, MAP, GUIDE, POKéDEX (BATTLE takes the last chip in a battle: INFO /
SUGGESTIONS + the FOE TEAM, ported from BattleInfoScreen / SuggestionsScreen / CompanionScreen's foe state), and
SETTINGS (screen mode, FF, one save state slot - states never carry the save data), with the TRAINER CARD
under it (`pd_card`: its renders match `TrainerCardTest`'s pinned CRCs - `make preview` prints them; keep it
so). ROM art (`pd_romart`) is one scan per ROM for every blob (map + card), done while the game loads. No retail trainer-battle
fixture exists, so `make preview` builds one from `emerald_de_battle` (party structs copied into gEnemyParty)
and keeps it in `3ds/build/fixtures/emerald_trainer` for `make azahar-battle-test`. mGBA's 3DS build
loads every ROM into one fixed buffer, so per-ROM caches key on `pd_rom_id()`, never the ROM pointer. The GPU path
(`3ds/ctr/gpu.c`) writes textures from the CPU in the tiled order: display transfers into textures drew
upside down / rotated in Azahar, so don't go back to them without checking on hardware.
