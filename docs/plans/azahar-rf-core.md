# A second 3DS core: Azahar RF (1.7.2)

The user's ask (2026-12-09): add [Azahar RF](https://github.com/rfandango/azahar-rf) as another 3DS core, the way DS games
have melonDS / DSperate / BananaDS, downloaded like the first 3DS core.

## What Azahar RF is

An experimental fork of Azahar for Android phones and handhelds with a Qualcomm **Adreno** GPU only (its README: other GPUs
aren't supported or tested). GPL-3.0 (Azahar is GPL-2.0-or-later, so the pair stays compatible; the library we ship carries
GPL-3.0 then). Default branch `experimental`; pinned at `9399f27` (2026-12-06), 283 commits past the merge base with our
Azahar (`26e608f`, Sep 2026). Its changes are mostly in `video_core` (pipelines built from parts, stand-in shaders while one
compiles, per-screen scale, its own async custom texture upload) and its JIT (its own dynarmic fork). Its releases also carry
a Mesa Turnip driver loaded through libadrenotools: **left out** here (we use the system's Vulkan driver, as with Azahar);
offering it is a later decision.

## Shape

- `third_party/azahar-rf`: a submodule beside `third_party/azahar` (`ignore = dirty`), our changes as one patch,
  `third_party/patches/azahar-rf-pokedaisy.patch`, applied at configure time by the same `apply_azahar_patch.cmake` (it takes
  the tree and the patch). The patch is ours ported: the save-state revision stamp, the memory write watch, the software
  rasterizer guard, the Vulkan pipeline guard (a pipeline or pipeline part the driver refuses marks the pipeline failed and its
  draws are skipped, never an abort) on RF's pipeline-from-parts code. RF already fixed the GetPhysMemRegionInfo race, the
  custom texture upload safety and the null sampler id itself, so those hunks are dropped. `ENABLE_BUILTIN_KEYBLOB` stays off
  (`scripts/check_azahar_patch.py` checks both trees).
- `n3dsrf/`: a second Gradle module (only with the n3ds flag and `pokedaisy.n3dsRf`, on by default), its CMake building the
  same front end (`n3ds/src/main/cpp/pk_n3ds_jni.cpp`) against RF into `libpk_n3ds_rf.so`. Two trees can't share one CMake
  project (same target names), hence two modules.
- **Two cores in one process.** Both libraries export the same JNI names today, and ART binds a native method to the first
  library that has the symbol, so the second would never run. Now each library exports one function only (a version script,
  `-Bsymbolic`): `N3dsNative.bindAzahar` / `bindAzaharRf`, which `RegisterNatives` every N3dsNative method to that library.
  The session binds the chosen core on its game thread, after the previous game's shutdown has finished (`stopping.join`),
  so a core is never switched under a running game. Each library has its own Azahar (statics, init once each); only one runs
  at a time.
- RF keeps its shader caches apart (`<user dir>/shaders-rf/`): the same saves (sdmc / nand), never the other's caches.
- **States don't cross cores**: Azahar refuses a state stamped with another revision, so a slot made on the other core fails
  to load and says so ("made on the other 3DS core").

## The setting

GAME SCREEN > DS group: **3DS CORE** AZAHAR (default) / AZAHAR RF, on both screens, NEW tag `N3DS_CORE_RF`
(`N3dsCore` in shared-ui, `Prefs.n3dsCore`). Shown only where RF can run (`N3dsCore.rfRuns`: the build has it and the device
is a Snapdragon: `Build.SOC_MANUFACTURER` QTI, else `Build.HARDWARE` qcom), never picked automatically. In a game it takes
effect when the game restarts, like DS CORE. A saved AZAHAR RF on a device where it can't run plays on Azahar.

## The download

Like the first core (`NativePacks.N3DS`): release / benchmark builds leave `libpk_n3ds_rf.so` out of the APK and carry its
name, size and SHA-256 (`assets/native-packs/n3ds-rf.properties`, written by the same `n3dsPack` task), the gzip
`libpk_n3ds_rf-arm64-<sha12>.so.gz` beside the release's files; the first 3DS game started on AZAHAR RF downloads it
(`NativePacks.N3DS_RF`, the library's `askPack`). Debug builds keep it in. `scripts/ci/android_release.sh` /
`stage_files.sh` stage both.

## Also

NOTICE and the LICENSES page (Azahar RF GPL-3.0, its dynarmic fork); the manual (`3ds-games.md`, `settings-reference.md`);
SETTING_KEYWORDS / SETTINGS_GROUPS; eight translations (+ zh); CLAUDE.md's downloaded-cores note; docs/RELEASING.md.

## Where it stands (2026-12-09)

`:n3dsrf` builds: `libpk_n3ds_rf.so`, 25.8 MB stripped, exporting `bindAzaharRf` alone, key blob off, the patch applied
and matched by `check_azahar_patch.py`. RF's API differs from Azahar's in two places the front end handles
(`ReadTitle` takes a second argument, `dynamic_library.h` moved up a folder). `N3dsBindTest` keeps the registered table
equal to N3dsNative's externals.

EXPAND and BATTLE ZOOM (2026-12-13): RF's own widescreen plus our zoom, docs/plans/3ds-expand-battle-zoom.md's
"Azahar RF". The companion's reads go by the game's memory, so every 3DS game the app knows (X / Y, Omega Ruby / Alpha
Sapphire, Sun / Moon, Ultra Sun / Ultra Moon) reads the same on either core. Checked headless the same day with
`n3ds_dump` built on RF (`-DN3DS_DUMP_RF=ON`, its README): Ultra Sun / Ultra Moon, Sun / Moon, Omega Ruby / Alpha Sapphire
on the players' saves reached the field with the same name, zone and party (every record's checksum right) as on Azahar,
and an Ultra Sun battle gave the same battle menu bytes and battlers; X / Y and the Legacy hacks (no save of theirs on hand) booted to their language screen.
RF's Vulkan widening isn't in that build (software renderer): EXPAND and ZOOM there are compiled, not yet seen running.

## Not yet

- Azahar's own library rebuilt with the new version script and bind function (the same source; built in a checkout with
  `third_party/azahar`).
- Tried on a device (Thor / RP6 are Adreno): speed against Azahar in X / Y and Omega Ruby, state save / load, switching
  cores between games in one process.
- The Turnip driver RF ships (libadrenotools).
- Moving the pin: rebase the patch on a newer `experimental` (`git apply -3`, then `git diff > ...patch`).

## Names in the HP boxes (2026-12-16, both cores)

Found playing Alpha Sapphire on the Thor, then reproduced on the Mac (below); both patches carry the fix, checked on the Thor
with empty shader caches on both cores (RF with BATTLE ZOOM too).

- **A name missing for a whole battle (both cores).** With shaders compiled in the background a draw of more than six vertices
  is left out until its pipeline is built, which is fine for what the game draws again next frame. Omega Ruby / Alpha Sapphire
  write each battle name once into a 512x128 picture, and Sun / Moon draw the CONTINUE screen's portrait (128x128) within two
  frames: left out there, they stayed blank. `RasterizerVulkan::DrawsPictureOnce`: a draw into a target that isn't a screen
  (by its viewport) and hasn't been drawn to for half a second without a pause waits for its pipeline. The screens' own draws
  still never wait (over a hundred new ones in a scene's first frame). Azahar's libretro core doesn't compile in the
  background, so the desktop never had it.
- **The gender sign over "Lv" (RF, EXPAND on).** RF leaves a flat draw that samples a GPU-made picture unsqueezed (its 01064e2, for
  a game that blurs the screen's own picture), and the names are GPU-made pictures: 1 / 0.9375 too far from the middle on 16:9.
  `DecideWideScales` takes a picture for the screen's only by its shape now: 2:1 at the most, and a square only where it goes
  over 5% of the view or more.
- **Trying RF without a device**: `libretro/n3ds` configures with `-DAZAHAR_DIR=<azahar-rf>` and `-DPK_AZAHAR_PATCH=<its patch>`, with
  a stand-in `video_core/pk_wide.h` on the include path (its `Set` passes the zoom to `PkZoom`) and three stubs in RF's
  `libretro_vk.h` (`RefreshPeriod`, `SetImagePeriod`, `TakeLateImages`). It runs on MoltenVK; its widening has to be forced
  (`SetWideFactor(0.9375)`). None of that is in the patch.

## Small GPUs: 4x with fast-forward (2026-12-20)

Measured on a Retroid Pocket Duo Lite (Adreno 610), numbers and recipe in docs/plans/weak-devices.md. All in our patch:

- **Pictures left out while the GPU is behind** (`video_core/pk_frame_skip.h`, one of RF's work rules): in fast-forward, and at 1x when
  it is two pictures behind, the next picture isn't drawn, cleared or copied and the one before stays up. Only targets that go
  straight to a screen and were drawn anew in each of the last pictures. Seven in a row at most in FF, two at 1x.
- **Triangles given vertex by vertex** (Pokemon X's effects over the tall grass) were always drawn, also in such a picture. A rule
  can leave them out now (`WorkRule::LeavesOutImmediate`, ours alone), and those drawn in one state go as one draw, as RF does
  for its other CPU-shaded draws: each sampled the depth buffer it writes, so 24 a frame meant 24 conversions of a 4x depth buffer.
- **The depth copy's staging ring** (`BlitHelper::CopyStencil`) made the CPU wait for the GPU each time round. It has an offset of its own and
  a GPU barrier at the wrap.
- **Accurate multiplication only where it matters**: the zero times infinity check goes only where an operand can be infinite
  (`InfinityAnalyzer`, which follows the results of RCP / RSQ / EX2 / LG2 through the program). Shorter vertex shaders, and half the
  driver's compile time.
- **Missing pipelines on the fast cores** where shading holds the device back (`Instance::IsShadingBound`), below the emulation's
  priority.
- **Every finished picture is shown** there: FIFO in FF too, since mailbox gave up pictures the GPU had nearly finished (13 of 22
  a second were seen).
- **Cheaper fragments** on a small GPU: combiner stages aren't rounded to 256 steps between each other (`vk_stages_unrounded`: under one
  step of difference), an alpha test that comes down to the vertex colour is a clip plane (`Clip1`), and the touch screen is
  drawn at 2x while the top one is at more.
- **Wrong colours on Qualcomm's own driver, fixed** (`vk_whole_handed_on`): it loses half precision values where they are only handed
  on, so those aren't marked.

Tried without gain: RF's stand-in shaders (the driver has no graphics pipeline library). On the RP6 (Adreno 740, `IsShadingBound` false, so without the fast
cores, FIFO throughout and the cheaper fragments' first and last) the rest helps too: FF is no longer held to 2x by the display, and
shaders take half as long. Missing pipelines on the fast cores there: not tried. Other Adreno generations: not tried.

## The shader recompiler's stack (2026-12-20, Azahar's own bug)

`JitShader` (shader_jit_a64_compiler.cpp) checks at every place a CALL returns to whether it is in that call, by a return offset
16 bytes up on the stack. The main routine's stand-in for it was written at 8, so the check read the caller's saved X19: where
that held the same number, the shader returned halfway with the stack 256 bytes off. Ultra Sun's battles crashed on it in
`PicaCore::LoadVertices` (a vertex counter in X19, 55 each time) in a measuring build, with and without the changes above; in a
normal build only a few helpers keep a small number there (`SmallDrawBox`, `MeshCoversViewport`), so it's rare, not impossible.
Fixed in our patch (`MAIN_FRAME`), and in the first core's (`third_party/azahar`), which had the same lines. That core runs a shader
on the CPU only for games with geometry shaders and a few odd draws: Ultra Sun's battles never got there (no shader compiled), and
its callers keep a pointer in X19, so no crash was seen on it. Tested by force on the Retroid Pocket 6 (every vertex shader on the
CPU, X19 set to one of the shader's return offsets before each run): the old lines crashed as the game started, after some 33,000
runs; the fixed ones drew Ultra Sun right past 37 million.
