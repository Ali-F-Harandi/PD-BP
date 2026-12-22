# EXPAND on 3DS games and BATTLE ZOOM (DS and 3DS)

Two picture features, 2026-12-11 (the user's ask):

- **EXPAND on 3DS games**: the top screen's 3D world drawn wider to fill a screen wider than the 3DS's 5:3 (a 16:9
  handheld gains a little each side, a 20:9 phone a third), the game's 2D (text, battle boxes, menus) kept at its size in
  the middle. It was "n/a" in `docs/plans/3ds-ds-parity.md` (ZOOM stood in).
- **BATTLE ZOOM**: a battle's 3D drawn from further back (`OFF`, `1.25x`, `1.5x`), the Pokemon smaller and more of
  the field around them, the boxes, text and menus untouched. DS games whose battles are all 3D (Black, White, Black 2,
  White 2 and the hacks on them, melonDS only) and every 3DS game.

## How

### 3DS: one change in Azahar's vertex output (`video_core/pk_wide.h`)

Every 3DS draw ends in the same line of the generated vertex shader (`gl_Position = ...`, three places in
`glsl_shader_gen.cpp`: the PICA shader's, the geometry shader's and the trivial one for CPU-shaded vertices), and the
software renderer's twin is `RasterizerSoftware::AddTriangle`. There, before the host clips, a draw onto the top screen is
moved in clip space by its kind:

- **3D** (clip w not 1, a perspective projection): along the screen's width by 1 / (widen x zoom), along its height by
  1 / zoom. What lay past the screen's sides comes in, and a zoom stands the scene further back.
- **2D** (clip w exactly 1, an orthographic projection: Nintendo's layouts): along the width by 1 / widen only, so it keeps
  its size and place in the middle once the app shows the top screen `widen` times wider. A 2D corner on the screen's very
  edge stays there, so fades and full-screen backdrops still fill the wide screen.

- **A film over the camera** (both cores, `PicaCore::IsFilmOverCamera`): left as it is. Omega Ruby / Alpha Sapphire's
  weather (ash, sandstorm, rain, fog, sun, clouds) lays 24 or 96 vertices in front of the camera, all at w 44.8, without a
  depth test, 1.1 times the console's screen and no more. It has perspective, so it was squeezed with the scene and ended
  before the wide screen's sides. Told by shading its vertices: 6 to 512 of them, no depth test, one w (not 1), and over
  0.98 of the viewport both ways. The scene's draws drop out at their second vertex.

The top screen's draws are told by the **viewport** (240 x 400: the 3DS framebuffer is upright, so the screen's width is
clip y), not the colour buffer, which Pokemon X allocates at 256 x 512 for both screens. Other viewports (the bottom
screen's 240 x 320, Moon's 128 x 128 offscreen pass) are left alone. The scales are a uniform (`VSUniformData.pk_wide`),
set per draw in `RasterizerAccelerated::SyncDrawUniforms`; editing `glsl_shader_gen.cpp` changes Azahar's shader cache
version, so cached shaders without it aren't reused.

The app's side (`pk_n3ds_jni.cpp`): `setWide(expand, zoom)`; the widening is the main surface's own shape over 5:3 while
that surface shows the top screen alone (two surfaces: ONE SCREEN, the Thor's two displays), else 1. Azahar's
`screen_top_stretch` then fills the surface with the top screen. A field picture (`screenshot`) is drawn at the wide shape
and its middle cut out, so the backdrops behind the game's menu screens keep their proportions. The zoom is eased a step
each VBlank (`PkWide::Tick`, ~0.25 s). `N3dsSession` asks for the zoom while its scene reads `BATTLE`.

### Azahar RF (1.7.2)

RF widens the top screen by itself (`Settings::values.wide_top_screen`, Vulkan only: `RendererVulkan::UpdateWideFactor`
draws for the top screen's shape on the surface, `PicaCore::DecideWideScales` finds the game's projection axis among the
uniforms, keeps flat draws in their shape, leaves full-screen fades, blurs and the bottom screen alone; at most twice 5:3).
So on RF `applyWide` turns `wide_top_screen` on with `screen_top_stretch` (the widening capped at 2) and our RF patch adds
only the zoom: `video_core/pk_zoom.h` (target, eased in `UpdateWideFactor` once a composed frame), multiplied into
`DecideWideScales`' x and y for draws onto a viewport of the top screen's shape, so the shader's `ApplyWide` scales the
draws with perspective and leaves the flat ones to the widening.

RF's own rule needs a 5:3 projection among the uniforms. Some moves' close-ups have a camera of another shape (Defense Curl
in X and Omega Ruby: 3:2, read headless 2026-12-20), so the whole scene came out stretched over the wide screen for as long
as they ran. Our patch widens what has perspective onto the whole top screen (240 x 400) whatever its projection's shape, as
`pk_wide.h` always did.

### DS: melonDS's clip-space vertices (`GPU3D::PkZoom`)

`SubmitVertex` and `BoxTest` multiply clip x and y by `PkZoom` (4.12) after the clip matrix: the polygons and the box
tests games cull with see the same wider view, while the matrices, their readback and the position test stay the game's.
EXPAND's capture (`WideSubmitHook`) and DS 60 FPS's shadow GPU3D (`ResetShadow` copies it) get the zoomed vertices.
`pk_nds.cpp` eases it each frame toward 1 / zoom in a battle that's all 3D (`PK_NDS_FIELD_BATTLE` and
`pk_nds_battle_3d`). Gen 4 battles are 2D backdrops with 3D Pokemon on top: zoomed alone they'd float off their ground,
so the row reads `N/A` there.

## Settings

- `ASPECT`'s `EXPAND` on a 3DS game (NEW tag `N3DS_EXPAND` on the row, `BETA`); the GBA-only rows under it (ZOOM, AUTO
  ZOOM, EXPAND MENUS, LOOK AROUND) hide for a 3DS game (`CompanionSettings.expandExtras`).
- `BATTLE ZOOM` (`Prefs.battleZoom`, percent; `BattleZoom.STEPS`; `SharedSetting.BATTLE_ZOOM`, per-game capable; NEW tag
  `BATTLE_ZOOM`) in the DS group on both screens.

## Checked (headless)

- Pokemon X on Lumiose's field (n3ds_dump `pkwide 1.3333 1` + `wshot`): the city past both sides, the player and the 2D
  arrow at their size in the middle, the bottom bar across the whole width. `pkwide 1.3333 1.5`: the 3D further back, the
  2D as before.
- Black 2 on Route 1, a wild battle at its command menu (nds_dump `zoom3d 125` / `150`): the Pokemon, platforms and
  backdrop further back, the HP boxes and the text box pixel-identical, the backdrop still filling the screen.

## Checked on a device (Retroid Pocket 6, 16:9, Vulkan, 2026-12-11)

- X on its field and title fills the screen edge to edge (a 3DS game kept ASPECT's EXPAND only after `effectiveAspect`
  stopped turning it to ORIGINAL for games without GBA EXPAND tables).
- BATTLE ZOOM in X's and Black's (DS RESOLUTION 8x) wild battles: the same camera shot OFF and at 1.5x, the 3D further
  back, the 2D boxes and menus unchanged. The ZOOM hotkey (R3) steps it in Black's battle: 1.25x, 1.5x, OFF, saved.

## iOS

DS games: BATTLE ZOOM's row (NEW tag `IOS_BATTLE_ZOOM`) and the ZOOM hotkey's step in a Gen 5 battle, sent each frame it
changes (`GameViewController.ndsBattleZoom`, `PkApiCore.ndsBattleZoom`; `IosDsGameplayTest`). iOS has no 3DS games.

## Not yet

- R3 in a 3DS battle on a device (the same scene check as the setting, which works there).
- The Thor's two displays, and a 20:9 phone on ONE SCREEN (the rendering at 1.33x was checked headless; the layout is
  the RP6's path with other numbers).
- iOS on a device or in the simulator's app (its option sync is tested in the simulator).
- The game culls what it thinks is off screen: at the widest a thing at the very edge can show a moment late.
