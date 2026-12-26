# dsp_dump: headless DSperate, the app's way

`nds_dump`'s twin for the app's second DS core (docs/DEVELOPMENT.md's "DSperate, the second DS core"). It builds DSperate's
core as the app does (`app/src/main/cpp/nds/dsperate.cmake`) and drives the app's own wrapper (`nds/pk_nds_dsp.cpp`, its
`pk_ndsd_*` calls) with nds_dump's script commands, so one script runs on both cores and their outputs compare. DSperate's
recompilers and fast memory are Linux / Android only: build it in an arm64 Linux container (or on an arm64 Linux box). On an x86_64 Linux PC it builds as is with DSperate's interpreter (no recompiler: slower, but the field reads and `wildpin` run the same).

```bash
docker run --rm -v "$PWD":/src -w /src debian:bookworm bash -c '
  apt-get update && apt-get install -y cmake ninja-build g++ zlib1g-dev &&
  cmake -S native-capture/dsp_dump -B /tmp/b -G Ninja && cmake --build /tmp/b && /tmp/b/dsp_dump ROM.nds SAVE.sav < script.txt'
```

Debian 12's clang 14 can't build DSperate's AES instructions (`vaeseq_u8` undeclared): use its GCC there (the NDK's clang is
fine). A checkout in a git worktree needs the main repository mounted at its own path for nds_dump (its melonDS patch is
applied with git).

Like nds_dump it **writes every save the game makes back to `SAVE.sav`**: give it a copy.

## Script commands

As nds_dump's: `wait N`, `keys K`, `press K`, `hold K N`, `touch X Y [N]`, `shot FILE` (both screens, 256x384 PNG),
`dump DIR` (`mainram.bin`, `dtcm.bin`), `savestate FILE` / `loadstate FILE` (the app's DSperate states), `fieldinfo`,
`trace N`, `peek32 ADDR`, `echo TEXT`, `ards W W ...` (one Action Replay cheat; `ards` alone takes it out), `bench N`. Its own:

| Command | What it does |
| --- | --- |
| `wildpin FILE` / `wildpin off` | WILD PIN as nds_dump's `wildpin` takes it, held by DSperate's field read (run every frame from then on, as the app does); a `wildpin: state N` line as it changes. |
| `matches FILE` | `pk_nds_state_matches_save` on FILE: 1 the save matches, 0 it doesn't, -1 can't tell, 2 another core's state. |
| `poke8` / `poke16` / `poke32 ADDR V` | A plain write into the game's RAM (`pk_ndsd_write`). |
| `codewrite ADDR HEX` | Bytes into the game's code as the app's INSTANT TEXT / REUSABLE TMS write them (`pk_ndsd_code_write`: main RAM, or the ITCM from 0x01FFD000; the JIT told); prints 1 / 0. |
| `scriptgo FILE` | Runs FILE's field script bytecode through `pk_nds_call`'s script job (nds_dump's command; Gen 4), e.g. a wild battle. |
| `action N [A0..A3]` | One of `pk_nds_call`'s jobs as the app posts it (`pk_ndsd_action`; nds_dump's command and numbers) and its results. |
| `post N [A0..A3]` | The same, armed with no frame run after it: for a `savestate` / `loadstate` over a job in flight. |
| `itemfx ...`, `itcmkeep FILE ADDR` | nds_dump's: Gen 5's USE effect, and a hack's own ITCM bytes put back after each job. |
| `clock SECONDS` | GAME CLOCK: the DS clock that many seconds off the device's, from now (`pk_ndsd_set_clock_offset`). |
| `itcmdump FILE ADDR LEN` | The ITCM as it is now (from 0x01FFC000). |
| `alwayscatch 1/0`, `lowhpquiet 1/0`, `fieldpoisonquiet 1/0`, `easyfishing 1/0`, `levelcap N`, `expshare MODE MASK` | The code helpers as the app hands them over (`pk_ndsd_set_*`), run by the glue after every frame (`pk_nds_helpers_tick`). |
| `hmfree 1/0`, `hmowned MASK` | NO HMS NEEDED's hooks (`pk_nds_call_hm_free`, after every frame) and the HMs the bag holds (Gen 5's gate). |
| `wide MX [MY]`, `wideshot FILE` | EXPAND with MX pixels either side and MY above and below (`wide 0` = off), and its picture (nds_dump's commands; `pk_nds_dsp_wide.cpp`). |
| `battlezoom PERCENT` | BATTLE ZOOM: a Gen 5 battle's 3D that much further back, eased in (100 = the game's own view). |
| `smooth 1/0`, `smoothcounts` | DS 60 FPS's in-between scenes (`pk_nds_dsp_smooth.cpp`) and what became of each since last asked (nds_dump's commands). |
| `crashed` | Whether the game's own code has crashed (0 no, 1 yes, 2 right after a start or a state). |
| `cpuboost 1/0` | DS CPU BOOST: the ARM9 at twice the DS's clock. |
| `flush` | Writes a pending save now (1 if one was pending). |
| `finishsave N` | Runs up to N frames until the game's save writes are done. |
| `skip 1` / `skip 0` | Frames not drawn (fast-forward's) from here on / drawn again. |
| `ff G N` | N groups of G frames with only each group's last one drawn, as fast-forward runs them. |
| `steady G FILE` / `steady off` | STEADY music as EmulatorEngine runs it (nds_dump's command): the song read every frame, the copy begun and begun again as the song changes, a copy frame every G game frames, its audio into FILE (a WAV) at `steady off` with the copy's CPU time a frame. `steady 0 FILE`: the game's own audio. |

`bench N` prints wall and process CPU time per frame and the audio frames made a frame (48 kHz: ~802). nds_dump's `bench`
prints process CPU too, so `threaded 0` + `arm9shift 2` + `--jit` there (melonDS as the app runs it) compares with this.
