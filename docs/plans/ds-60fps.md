# 60 fps DS 3D (in-between frames)

Status (2026-12-10): steps 1, 2 and 3 done (step 1 and 3 committed, 2 not yet); 4 and 5 left. Checked headless (nds_dump
`smooth 1/0`, `smoothcounts`, `widecheck`) walking in HeartGold, Platinum and Black 2 on the software renderer and in
HeartGold at DS RESOLUTION 2x (`NDS_DUMP_GL`, ANGLE), with and without EXPAND: an in-between scene on most moving scenes,
every real frame pixel for pixel as without it, EXPAND's overlap check about the same with it as without. The setting is
DS 60 FPS (Android; iOS not yet). Nothing tried on a device yet. From the Discord suggestion "60 fps in game" (#suggestions, 2026-11-22: 18 upvotes,
Platinum, HG / SS, B / W and B2 / W2 named).

The DS games draw their overworld's 3D at 30 fps: a new scene every other frame. Battles are already 60. The game can't
be patched to 60: nothing in it takes a delta time, so a 60 fps unlock runs the overworld at double speed. A smoother
picture needs frames the game never drew.

## The approach: a halfway camera

Taken from melonadeDS (NeytotheNey's GPL-3.0 fork of melonDS Android, `GPU3D_HalfCamera.cpp` in its core, "Frame
interpolation (Experimental)"), which a player offered in the thread; credited in NOTICE. Its `docs/frame-interpolation.md`
has the history: a 50/50 blend (blurry, double images), motion vectors on the picture (artifacts on upscaled 3D) and
matching polygon lists vertex by vertex (this file's first plan: seams where 4% of polygons didn't match, mostly at the
screen's edges) were all tried and dropped.

What works: on the frame a new scene B arrives, show scene B's own geometry seen from a camera halfway between scene A's
and B's; the next frame shows the real B. Only the 3D is late, by one frame; the 2D layers aren't touched.

- The geometry commands of each scene are recorded as they run (the FIFO words between two swaps), with the geometry
  state at the scene's start (matrices, stacks, lighting, the vertex in progress).
- The camera is the position-mode `MTX_LOAD_4x3` with the most vertices under it (90% at least). Every load of it in B is
  replaced by the average with A's, and the loads close to it move by the same amount.
- B's commands are replayed into a second GPU3D (the shadow: its own matrices, polygon RAM and vertex RAM, never
  serialized, nothing reaches the NDS), so lighting, texture coordinates, strips and clipping come out of melonDS's own
  code. The shadow's polygon list then stands in for the render list until the next VBlank.
- Characters (billboards drawn after an `MTX_MULT_4x3`) that moved are paired with the last scene's by closeness on
  screen, same shape, palette and texture first; a pair gets the average placement. NitroSystem's billboard commands
  read the position matrix back on the CPU and send it as a load: its translation is taken from the shadow at that point.
- Off when: the swaps aren't every other frame for 8 VBlanks, display capture ran in the last 16 frames or is armed (the
  in-between picture must never reach VRAM: it's game state), the cameras are far apart (a cut), nothing moved, or the
  replay ran out of polygon RAM.
- Savestates always hold the real scene; a load or reset forgets everything recorded.

Its cost on their Fold: about 1 ms a scene on the emulator thread, 3.6 ms at worst.

## How it goes in here

- melonDS stays ours plus hooks (like EXPAND's): `melonds-pokedaisy.patch` gains a record hook in `ExecuteCommand`
  (its body becomes `RunEntry`, which the shadow calls), a VBlank hook before and after the swap, a hook at line 215 and
  line 0 for a late capture, and the savestate's real list. The logic is ours, in `nds/pk_nds_smooth.cpp`, without the
  fork's logging modes and its WideMelon / compute renderer parts.
- Both renderers: the software one (DS RESOLUTION ORIGINAL, the default) draws from the render list at line 215 like the
  GPU one, and its thread is done with it by line 144, before the next VBlank changes the list. The frame after an
  in-between one must not be skipped as identical (`RenderFrameIdentical`).
- DSperate too since 2026-12-23 (not BananaDS): `nds/pk_nds_dsp_smooth.cpp`, over the same scene code
  (`pk_nds_smooth_scene.h`). It runs SWAP_BUFFERS as it comes, so a scene is closed there and replayed at the VBlank, and the
  renderer is handed the shadow engine for the in-between frame instead of having its list swapped.
  The renderer's finished picture is then the in-between one, so line 0 looks at the capture again (`onLatch`) and a
  savestate is written with the real scene drawn in its place (`pk_nds_dsp_smooth_saving`).

## Steps

1. Port the core: hooks, `pk_nds_smooth.cpp`, an nds_dump command (`smooth 1/0`), frames shot every frame while walking
   in HeartGold, Platinum, Black 2: every other frame in between, no seams, real frames unchanged pixel for pixel.
2. Done: EXPAND. The shadow's replay goes through EXPAND's submit hook into lists of their own (`pk_nds_wide_mid_begin` /
   `_end`: the slices' `mid*`, GPU mode's `gpuMidList`), used while the in-between scene is the one drawn
   (`pk_nds_wide_mid_show`, from the smooth's show / restore). The replay keeps the wide view's box tests: the stream
   already holds what the game drew for them.
3. Done: DS 60 FPS (DS group, both screens, OFF by default, NEW tag `DS_SMOOTH`, per game, manual, translations,
   keywords), `pk_nds_set_smooth`. `N/A` on BananaDS. iOS: its host still to add (`PkApiCore`, `IosCompanionSettings`).
4. Pacing: the GL thread's 60 Hz frames already show each emulated frame; check nothing repeats (`unshown=` /
   `repeats` on the `fps=` line) on the Thor and the RP6, and the cost on a weak device (the S9).
5. The bike (faster than walking: the pair limits are tuned for walking), surfing, Gen 5's seasons, cut scenes, a battle's
   intro (3D at 60: never locks), the title screens.

## Risks

- Geometry the game culled for B (box tests) can be missing from the in-between scene at the screen's edges.
- Cost on weak devices: a second geometry pass every other frame and an extra 3D render.
