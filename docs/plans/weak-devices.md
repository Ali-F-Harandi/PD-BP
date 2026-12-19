# DS and 3DS games on weak and older devices

Players say the app got heavy (the hub, 2026-12): DS games choppy on weaker phones (a Galaxy A70, 11 reports), the RG DS Plus
slow and short of memory (13), Pokemon X slowing down on an RG55G1, a 3DS game on an Odin 3 Pro stuttering every few
seconds with the CPU at 57%, and "Pokidaisy is heavier than I realized" (fixed by the device's performance mode). This
plan is what was measured on a Galaxy S9 (2018, Exynos 9810, Mali-G72, Android 10, not `DevicePerformance.looksWeak`),
what changed, and what's left.

## How to measure

- `adb shell dumpsys gfxinfo com.pokedaisy.app reset`, play a few seconds, read `Total frames rendered`: how often the
  app's own views redraw while a game runs (it should be close to 0 when nothing in the app changes).
- CPU per thread: two reads of `/proc/<pid>/task/*/stat` (utime + stime) a timed interval apart, or `top -H -p <pid>`
  and `/proc/<pid>/task/<tid>/comm` for the names.
- `simpleperf record --app com.pokedaisy.app -e cpu-clock -f 2000 --duration 6` on a debug build, then
  `simpleperf report --sort comm,dso` and `--comms <thread> --sort symbol`.
- The game itself: the `fps=` line (`work=avg/worst`) for GBA / DS, `pokedaisy/n3ds: perf` for a 3DS game (`gpu`, `rest`
  = the emulator's own time a frame).

## What the S9 showed

| | per frame | notes |
|---|---|---|
| Black, melonDS, 1x | 11 ms | 3D software renderer most of it |
| Black, DSperate, 1x | 5.5 ms | |
| Pokemon X, 3D title, 3x | 20 ms (76% speed) | one emulator thread at 98%; the title's video is decoded on the emulated CPU |
| Pokemon X, same, 1x | 20 ms | GPU 1.0 ms against 1.3 ms at 3x: the S9 isn't GPU bound here |

Around a DS game the app's own threads cost about a quarter of a core more than they should (below). Around a 3DS
game they're small (the UI thread about 4%, the session's threads under 1% each): there the emulator is the cost.

## Done (2026-12-06)

1. **The DS touch screen redraws only when it changes** (`NdsBottomFrame.publish`): every DS frame used to copy it and
   invalidate its view, so the UI thread and the RenderThread drew it about 47 times a second even while it stood still
   (most of a DS game). S9, Black at 1x, same core: UI frames in 5 s 234 -> 0; UI thread 11% -> under 1%; RenderThread
   13% -> under 1%; the GPU driver's thread 14% -> under 1%.
2. **A 3DS game's field picture is taken only where it can show, every 5 s** (`N3dsSession.fieldShot`,
   `wantsFieldShots`): the backdrop behind the game's own screens on one screen held sideways was taken every second
   everywhere, and each one makes Azahar's Vulkan renderer make a new image, draw the frame again and wait for the whole
   GPU (`scheduler.Finish()`) on the game's thread. Now only while the 3DS stage is up (`n3dsStageOn`), a second after the
   field comes back, then every 5 s. A likely part of the Odin 3 Pro's stutter.
3. **A weak device starts 3DS games at 1x** (`n3dsResolutionDefault`): 3x draws nine times the pixels. Only until the
   player picks a scale; the S9 and stronger devices keep 3x.

## Next

- **A 3DS gameplay benchmark.** Emulation settings (`cpu_clock_percentage`, `is_new_3ds`, Azahar's other speed options)
  can't be judged on the title screen: its video is unlike play, and the runs weren't steady enough. It needs a save in the
  field (the user's own, or one played headless) and a state to load each run. The S9's profile showed time in dynarmic's
  spin lock (12%) and a tight loop of game code (11%), which an underclock may cut; check it against the game's own
  slowdowns before changing a default.
- **A weak-device check that finds more of the weak devices.** `looksWeak` is the CPU's top speed and the RAM; an RG55G1
  or an older flagship isn't caught, and the GPU isn't looked at. Ideas: the GPU's name (Mali-G52 / G57 MP2, PowerVR), the
  measured frame times of the first minute (as LIGHT COMPANION's late keys already do).
- **The app's views over a GBA game** (HUD, touch controls, companion) were not measured here; the same `gfxinfo` check
  shows whether anything redraws every frame.
- **A device that is really weak** (an RK3568 RG DS Plus, a Galaxy A-series) to confirm the gains: the S9 runs every DS game
  at full speed either way, so what it shows is the cost saved, not the frame rate gained.
