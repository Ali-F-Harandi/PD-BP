# Frame pacing, vsync, FPS, LIGHT COMPANION, weak devices, dex method size

**1x frames follow the game screen's vsync** (`EmulatorEngine.onVsync`, ticked from `EmulatorView`'s GL thread): one game
frame per refresh (60 Hz) or per two (120 Hz), audio resampled to match (`pkSetAudioRate`) with RetroArch-style dynamic
rate control on the AudioTrack's fill, written non-blocking; no usable vsync (or another speed) falls back to the timer +
blocking writes. Before, the audio clock paced frames and the display showed one twice / skipped one every few seconds.
Then (a Thor Pro report: smoother, but pacing still off): a draw no longer races the frame its refresh starts -
`EmulatorEngine.onVsync` returns how long the GL thread may wait for it (~60% of a refresh, only on the refresh that
starts a frame) and `EmulatorView` waits on `publish`; at most one frame's worth of refreshes is banked (4 were: after a
hiccup the game raced through frames); the game surface asks for 60 Hz (`Surface.setFrameRate`, a hint), so a 120 Hz
screen can drop to 60 while it's up. Not yet checked on a Thor - read `fps=` in logcat and `dumpsys SurfaceFlinger`.

**Vsync pacing's band has hysteresis** (`EmulatorEngine.vsyncLock`, 1.7.2): it starts within 1.5% of the GBA's rate and keeps
its refreshes a frame while the measure stays within 5%. A Pixel 8 Pro's ticks measured 57-62 Hz on its 60 Hz screen and the one
band flipped vsync / timer every two seconds (`paced=` on the `fps=` line going 1, 0, 1), a skipped or doubled frame each time.

**Fast-forward on the refresh (2026-10-13)**: a whole-number FF speed (2x / 3x / 4x on 60 Hz, `ffPerTick` =
speed / refreshes per frame, `ffFramesPerRefresh`: 2x is 1 a refresh on 120 Hz - multiplying ran it at 8x, GitHub #64) runs its group of game frames back to back on each refresh tick and draws only the last
(EXPAND's window too), so every displayed frame advances the same number of game frames. Timer-paced FF (frames every
4.17 ms with ms sleeps, EXPAND drawn every 12 ms) gave the 60 Hz screen steps of 3, 3, 5 - the user's "not as smooth as
RetroArch", measured on the Thor at 4x; the compositor itself presented every 16.6 ms. Other speeds (1.5x, below 1x,
uncapped) stay on the timer. The `fps=` log line carries refresh / paced / ffPerTick / late / work / underruns, the
companion's samples (`sample=count:avg/worst`) and the audio made / taken by the track / played (`audio=`); a debug build on
the RP6 (same SoC as the Thor) reads them with `adb logcat | grep fps=`.

**Pacing fixes (1.3.1, GitHub #215 / #216, measured on the RP6)**: (1) the companion's full sample no longer decodes on the
emu thread - it took 3-15 ms between two frames (GBA) and every one past ~8 ms cost a refresh: the emu thread copies the RAM
(`RamSnapshot`: EWRAM + IWRAM, a DS's 4 MB main RAM, `pkReadInto` into kept buffers, < 1 ms) and `PokeDaisyActivity.startSample`
decodes it on `pokedaisy-sample`, handing `afterSample` back through `EmulatorEngine.postToEmu`; `TelemetryStore.refresh` is
synchronized (a savestate's copy still refreshes on the emu thread); Game Boy games still sample on the emu thread. (2) A DS
frame (4-20 ms) is never waited for by the GL thread (`onVsync` returns 0 for `nds`): drawn a refresh later, a frame of
latency - waited for within 60% of a refresh, 45 of 120 were late. (3) FF on the refresh fits its group to the device
(`FfGroupFit`: a running average of group time; a frame goes only while the smaller group keeps 3/4 of the late one's
throughput, frames are tried back with a doubling back-off) and SPED-UP divides by the group really run. DS audio is
resampled by `NDS_FPS` (59.83), not the GBA's. (4) A GBA game whose frames keep missing the wait (3+ late draws in two 120-frame
windows: Radical Red, 5-9 ms frames with 12-14 ms ones, GitHub #63) goes the DS way until it closes (`slowFrames`, latched -
flipping back skips / repeats a frame; the `fps=` line says `paced=1 (slow: not waited for)`).

**A screen that keeps going between 120 and 60 Hz made the game race** (2026-12-28, PD-GRA8MD / PD-G9D9EZ, 60 to 78 fps at 1x on 1.7.3-beta.2,
which had the filter's own fix). Two rates are measured, and the sound's (`RefreshAverage`) kept the old one for 30 ticks after the pacing's
(`RefreshRateFilter`) had moved: half a frame's sound per frame, a low buffer, and catch-up frames until it was over (`catchup=30`). It starts over at
once now. And ticks quicker than the rate they read as (a mix that fits neither, with 60 the last that held) aren't a frame's worth: when the
buffer says ahead, the clock holds the frame (`holdNanos`). `VsyncAudioPacingTest.aScreenThatKeepsChangingItsRateNeverMakesTheGameRace` runs
the whole loop on such ticks; change the pacing with it.

**The GL thread's ticks are its draws, not the screen's refreshes**: drawing that misses every other refresh on a 120 Hz screen (EXPAND on
the Retroid Pocket Duo) reads as 60 Hz, and `RefreshRateFilter` follows it there. It must come back as soon as quicker ticks mix in
(`held`, the last rate that lasted): left at 60 Hz it ran a game frame per tick, up to 100 a second (1.7.3-beta.1).

**1.6.0's 1x stutter on 120 Hz screens** (2026-11-17, "lag at 1x, fine at 1.5x" from many players): 681a68bb (GitHub #638's
"up on the refresh that starts the next frame", never checked on a device) was taken out. With it, once a game went
[slowFrames] (a GBA game within seconds on the Thor at 120 Hz, a DS game always) each frame was replaced before its refresh
came: on the Thor at 120 Hz, 3,653 of 3,840 FireRed frames and about half of Black's never reached the screen (`unshown=` on
the `fps=` line), 1 and 0 without it. The DS "top screen stuck white" reports (GitHub #1047) were the same: SoulSilver's boot
at 120 Hz with DS RESOLUTION 2x left 109-120 of every 120 frames unshown, the top screen on one picture for 10 s and more (a
white fade, when it stopped on one), 0 without it. Check pacing on a 120 Hz screen with a non-debuggable build
(`assembleBenchmark`).

**A game's start is covered, its core stopped off the UI thread** (2026-11-29, the user's call: nothing may freeze the app): `GameStartCover` (plain views: the platform spinner turns on the render thread while the UI thread is busy) shows the game's name from a start or switch until its first frames (PokeDaisyActivity, WiiGameActivity). Azahar and Dolphin are shut down off the UI thread, the next game's thread waiting for it (`N3dsSession.stop` / `stopping`, `WiiGameActivity.onDestroy`), and Dolphin's pause runs on its own thread; a stopped 3DS session never touches the native surfaces again (`retired`), and `N3dsNative.stop` gives a window left without its surface a throwaway `AImageReader` one, else Azahar's Vulkan presenter waits for a surface forever and the next 3DS game never starts. Dolphin's "try again?" questions are answered no (`OnAlert`). A new game kind or core: the same.

**No method over 10,000 dex code units on a hot path**: ART compiles none past that (at install or in the JIT), so it runs
interpreted for good - logcat's "Method exceeds compiler instruction limit". `EmulatorEngine.loop` was 7,784 in the 1.6.0
release (18,500 in a debuggable build, which then ran every frame interpreted); it's `GameRun` now, a method per stage of a
frame. `python3 scripts/check_dex_methods.py <apk>` lists app methods over 10,000 (fails) and over 8,000.

**FPS / CPU** (SETTINGS on either screen, SCREEN group, `Prefs.showPerformance`, off): flush in the game screen's
top-left corner on a small dark box (the HUD's messages moved top-right) - frames the core ran per second
(`EmulatorEngine.framesRun`, ~60.0 on a 60 / 120 Hz screen, 59.7 on the timer) and the app's share of the whole CPU
(`CpuUsage`, /proc/self/stat over all cores), twice a second. A tap on it or near it (`TOUCH_REACH`) opens the panel
(`PerfReading`, shadowed text with no box - the user's call: box on the short one, none on the long): frames on screen, late frames (the GL wait timing out), frame time avg / worst,
emulation load, refresh + pacing, speed, audio underruns, battery temperature, thermal status, memory.

**LIGHT COMPANION** (DISPLAY OPTIONS on both screens, `Prefs.lightCompanion` AUTO / ON / OFF, NEW tag; `companion/LightCompanion.kt`,
2026-10-20, an RG DS report: after FIGHT the game took no buttons until the companion had drawn the move list, the picture
running all along): the device's buttons reach the game through `dispatchKeyEvent` on the UI thread, which also draws the
companion, so a weak chip's busy companion leaves presses waiting. While on: TelemetryStore hands the companion a sample only
when something but the frame counter changed, at most every 500 ms (a battle starting / ending or its menu changing goes at
once); CompanionTweaks' motion tweaks read OFF (their rows keep the player's choice); the battle pane cuts instead of
crossfading; ON COMPANION's shaders are off. AUTO = `DevicePerformance.looksWeak` (low-RAM flag, < 3 GB, no core over 2.3 GHz:
the RK3568's A55s top out at 2.0) or a button handled 150 ms+ late 3 times in a minute (`noteKeyDelay`, logged as
`pokedaisy/perf`; remembered in `Prefs.lightCompanionMeasured`). ui-preview's `stress` times the BATTLE tab's samples and menu
flips with it off and on. **Touch controls' fingers are off the UI thread** (`TouchInputWindows`, 2026-11-08, a Galaxy Tab A: a
companion tab switch held the UI thread 150-850 ms and the pad's presses waited behind it): see-through windows of their own
over each button's reach (`reaches`: never one box round several, its empty corners took the HUD's taps), added from the `pokedaisy-touch` thread, the drawn pad's hit test (`touchHits`) into one
`TouchPressTracker` with the drawn pad's; they let every touch through (`NOT_TOUCHABLE`) while anything is open over the game
(`PokeDaisyActivity.touchWindowsAllowed`: a HUD panel, the QUICK MENU, the companion window, a tip, the editor...), and the
drawn pad takes the fingers as before - a new overlay over the game goes on that list. **A window no button
wants is kept for the next one that does** (`spares`, 30 s), never removed and added again: 11 new windows a minute, each with
a graphics surface, came before a realme's system stopped handing any window its buffers back (PD-XSBLWV, 1.7.2). Physical keys still arrive on the UI
thread (a focused window on its own Looper would change how every key arrives: two-screen focus, BACK, the Thor's focus modes). **Never on Samsung's Android**
(`TouchInputWindows.supported`, 1.5.0.1's hotfix): after a configuration change it updates every window of the activity,
sub-windows too, from the UI thread (seen in an S9's framework.jar), which crashed 1.5.0 on rotations on Galaxies; the drawn
pad takes the fingers there. Elsewhere their views read resources nothing updates (`FrozenContext`). The stock emulator never
makes that call: test a change here by turning a Samsung phone in a game, many times, fast.

**Performance guards**: fonts come only from `PixelTypeface.kt`, built once per process (v1.1.0 built
a 1 MB typeface per `GbaText` and crashed when tabs were switched quickly); `PerformanceGuardsTest`
checks that, plus the GL unbind before `pkDeinit` and the native core lock. One emu thread at a time holds the core, in the whole process
(`CoreLease`, from before `pkInit` to after `pkDeinit`): waiting for "the last thread started" let a third start in beside
the first when the second was stopped while it waited (`CoreLeaseTest`). `cd ui-preview && gradle
stress` switches the companion's tabs every 2 frames and fails over its memory / time budgets (it
skips desktop Compose 1.5's own OnPositionedDispatcher NPE, which the app's 1.6.8 doesn't have) - CI runs
it; after touching anything a tab composes, ask the user before running it yourself. Per-visit work belongs in process-wide caches (slot art,
backdrops, card renders, state thumbnails), not `remember`, which a tab loses each time it leaves.

**`PixelCopy.request` holds its caller until the GPU has read the picture back, up to Android 13** (a Galaxy A11 stopped responding,
Crashlytics, 2026-12-27): one that repeats goes on a thread of its own and spaces itself out when slow (`DsShots`, `ShotPace`).

**Weak devices (a Galaxy Tab A, Android 11, Mali-G71, 2026-11-08: tab switches went from 150-1450 ms to 75-150 ms)**: `GbaText`
is one Text node drawing its three shadow copies from its own layout (`drawBehind` + `drawText`; four Text nodes laid every word out four
times). Never `clip()` a large area to a pixel shape: Android 11's renderer draws a path clip as a CPU mask every frame (the companion
window's cost 160 ms a frame) - `pixelClip` (smooth while LIGHT COMPANION is on), and layered backgrounds draw `background(color, shape)`
instead of clipping. Composition must not touch the disk or a system service (`MonArt.available` is cached, `secondScreen()` kept half a
second): SETTINGS' getters run row by row. The touch pad (and, with LIGHT COMPANION, the companion window) sits in an offscreen layer
the renderer keeps. A view over the stage keeps a fixed size (`WRAP_CONTENT` with changing text re-measured the whole stage). The
`benchmark` build is profileable from adb; per-frame work for the UI only when its picture changed (the DS touch screen: `NdsBottomFrame.publish` skips an unchanged frame, it was redrawn ~47 times a second; check with `dumpsys gfxinfo`'s frame count) and no GPU readback on a timer (a 3DS screenshot waits for the whole GPU on the game's thread: the field picture only where it shows, `wantsFieldShots`); a weak device starts 3DS games at 1x (`n3dsResolutionDefault`); `docs/plans/weak-devices.md` has the S9's numbers and what's next; profile a debug build with simpleperf's `app_profiler.py` (`-e task-clock` on that tablet). **The Retroid Pocket Classic** (2026-11-22): a pixel
staircase drawn as a path is painted into a mask on the CPU and uploaded (77 MB of them in SETTINGS): `drawPixelRoundRect` / `Frame`
draw rows of rectangles (`Stairs`, PixelShapes.kt) - never `drawPath` a big staircase. `DaisyBackdrop` moves 4 times a second in an
offscreen layer (at 60 it repainted the screen behind still menus). SETTINGS' home lists are lazy (`GroupedRows(groupTabs, lazy)`;
ui-preview turns that off, `SettingsLook.lazyHome`). Its firmware names a missing `telephony-common.jar` in BOOTCLASSPATH, so no app
there gets AOT code (`pm art dump`: `verify`): everything runs interpreted / JIT, one thread maxed at ~12% total CPU.

**Gal's stack (!179 to !198), what a later change would trip on**:
- `battleInput.switchTo` goes through `EmulatorEngine.battleSwitchTo`, which also calls `syncBattleInputBusy()`: a switch started any
  other way leaves the native busy flag stale.
- The game surface is made again when its view grows only within a second of an EXPAND or of the picture's size changing
  (`EmulatorView.pictureChanged`). On every growth it blinked black on rotation and when a panel closed.
- The companion window's clip is a smooth corner of twice the radius under the pixel frame (`PixelRoundedShape.underFrame`), and
  the frame is drawn outside the clip. A frame thinner than two GBA pixels can't hide it: use the plain shape there.
- `DsFrameSkip.plan(audioLow)` skips more pictures for two seconds at most, then needs two seconds of sound that's fine before it may
  again, so a device at the edge doesn't sit at 20 pictures a second.
- melonDS's 2D renderer draws tiles in batches, and its picture must stay the same as before: compare `nds_dump` `shots` and
  `wideshots` from both builds. That covers the software renderer; DS RESOLUTION's plan needs a device or an `NDS_DUMP_GL` build.
