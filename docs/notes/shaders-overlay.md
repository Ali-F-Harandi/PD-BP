# SHADERS, SMOOTHING, OVERLAY

**OVERLAY** (SCREEN group on both screens, `Prefs.overlay`; `overlay/Overlays.kt` + `OverlayBitmaps.kt`, drawn by
`EmulatorView`): a frame around the game. Two built-in frames of our own (DAISY / BEZEL, drawn at the game's pixel size,
shown at a whole scale) plus the player's imported RetroArch overlays (.cfg + PNG, .zip, bare PNG; window = the .cfg's
viewport or the PNG's see-through middle) under `<external files>/overlays/`. **No third-party overlay is ever bundled,
linked file by file or shown in our screenshots** (the user's rule: the usual console borders carry the console maker's
logo and shell). Imports happen on the top screen (file picker); the companion only picks. See docs/DEVELOPMENT.md's
"Overlays".

**SHADERS** (a sub-page of SETTINGS on either screen; `EmulatorView.FrameRenderer`, shaders in
`ScreenShaders.kt`): FILTER (`Prefs.screenFilter`: NONE / LCD / LCD PAPER / SCANLINES / CRT), GRID (`Prefs.gridStrength`: SOFT /
MEDIUM default / STRONG, for LCD and LCD PAPER - the `uGrid` uniform from `ScreenShaders.gridFor`, greyed out on
the other filters) and GBA COLORS
(`Prefs.gbaColors`, mGBA's `gba-color`), which stack. GBA COLORS runs into an FBO at the GBA's own size. A
`prescale` effect (LCD, SCANLINES: mGBA's MIT shaders, hard-edged) draws into an FBO at the largest whole
multiple of 240x160 that fits per axis, then LINEAR-scales onto the view, so its grid stays even at the
Thor's 6.75x; a direct one (CRT, ours: gaussian beams + a 1-view-pixel RGB mask on `gl_FragCoord`; LCD PAPER, simpletex_lcd's
smooth grid, but lines darken their own pixel - its white or a fixed grey washed colours out - over colours 15%
desaturated (its DARKEN_COLOUR looked more vibrant than plain LCD), + procedural paper) is the view pass itself. Every texture keeps the frame's top-first row order (`vUv.y` runs down the game); only
the view pass flips. Shaders get `uTex` / `vUv` / `uTexSize`. None of it shows in Paparazzi / ui-preview:
screenshot the Thor (`adb exec-out screencap -p -d <display id>`), or run the real shader strings in WebGL
(GLSL ES 1.0, same as GLES2) in the browser pane - how the CRT was tuned, on a 240x160 frame at 1620x1080.
SHADERS > UNLIT SCREEN (`Prefs.unlitScreen`, OFF, NEW tag; GitHub #105, the "pixel transparency" look): `ScreenShaders.UNLIT`,
ours (the issue's shaders were only looked at - one has no licence): linear light = backing x the pixel x (the cell up-left it
came in through, 4 smooth taps), so white is the grey-green backing and dark pixels drop a soft shadow. Its own pass after
SMOOTHING, at FILTER's whole multiple (prescaled) else the view's pixels, which the next pass reads as a picture (`uSmoothed`);
the game only, not ON COMPANION. Tuned in the browser harness on headless Emerald battle / FireRed START frames.
SHADERS > SMOOTHING (`Prefs.smoothing`: OFF / xBRZ / xBR / SCALEFX, GitHub #42; SABR, also asked for, notched
edges in the harness) runs libretro's own .glsl files, unmodified in `assets/shaders/`, between GBA COLORS and FILTER:
`EmulatorView.RetroProgram` draws them as RetroArch would (VertexCoord / TexCoord / MVPMatrix, Texture / TextureSize /
InputSize / OutputSize, PassPrevN, `#pragma parameter` defaults), `ScreenShaders.smoothingSource` makes them GLSL ES 3.00
(+ xBR's `delta` globals const). Hence the ES 3 context (`GlCaps.gles3`; ES 2 devices get the row greyed out); ScaleFX's
first two passes draw into RGBA16F. Sizes: xBRZ at the game's on-screen size, xBR at the largest whole multiple (then
smooth), ScaleFX 3x; with LCD / SCANLINES (prescaled) everything goes through the whole multiple. FILTER then draws
over the smoothed picture (`uSmoothed`: LCD PAPER and CRT read it where they are, not at GBA pixel centres). Never on the
companion. Picked in the harness's mini .glslp runner (WebGL2), then checked on the Thor: every mode and xBRZ + CRT / LCD,
live cycling, FF still 300 fps. A build failure or a missing half-float framebuffer logs and turns it off for that context.
SHADERS > ON COMPANION (`Prefs.companionShaders`, default ON) puts FILTER and GBA COLORS over the companion and
the top screen's status bar too, without touching the colour scheme: `CompanionColors` runs one AGSL shader (GBA
COLORS, then the filter) on every tracked view as a `RenderEffect` (Android 13+; older devices keep the plain look;
a shader that fails to compile is logged and skipped). Its cell is the game's own pixel on screen
(`EmulatorView.onGamePixel` -> `CompanionColors.setCell`: 6.75 px on the Thor, rounded to 7 - a non-whole cell made
some lines look thicker), so both screens show the same grid -
the companion's own 3 px GBA pixel was too fine to see on the bottom screen and only darkened it. Fitted to UI text
in the harness on ui-preview renders: LCD / SCANLINES lines a fixed 2 px, SCANLINES at
0.7 (the game's 0.5 cut letters), CRT without its horizontal blend. New companion `ComposeView`s go through `CompanionColors.track`. Checked on the Thor (GBA COLORS
alone matched the formula within 1 per channel; the filters compiled and ran in a live battle).
