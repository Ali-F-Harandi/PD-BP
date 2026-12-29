# GAME SPEED, RTC, FF MODE, FF MUSIC, clips, FF SOUNDS, TEXT CLICK, clicks, AUDIO EFFECTS

**GAME SPEED / RTC (GitHub #50)**: the companion's FF / SPEED group has GAME SPEED (0.25x ... 4x, a pick-list): it sets
`EmulatorEngine`'s speed step, saved per ROM like SPEED CYCLE's (`Prefs.speedIndexFor`). `SPEED_STEPS` appends 0.5x / 0.25x
after the old five (saved indexes keep their meaning); SPEED CYCLE only cycles the first `CYCLE_STEPS` and goes from a slow step
back to 1x. Below 1x the timer paces frames and audio is muted (as SLOWMO HOLD's 0.5x always was); FF, when on, wins. FF SPEED
gained 1.5x on both screens. The RTC needs no code of ours: mGBA's GBA reset applies its overrides - RTC for AXVE / AXPE /
BPEE by code, and for any Pokémon ROM it doesn't know by CRC (the hacks) - reading the device's time(0); saves and states keep it
(`SAVESTATE_RTC`). That RTC reads its GPIO registers (zero) at ROM 0xC4-0xC9, so a hash of the bus differs from the file's for such a cart
(Mystery Dungeon Red, titled POKEMON: `PmdRed.SHA1_RTC`, 2026-11-29). Verified headless: retail Emerald's `sErrorStatus` (0x03000DB8) is 0 and `sRtc` holds the real date / time. One
exception, `pkHealRtc` (pokedaisy_jni.c, after reset and state loads): mGBA restores the clock from the 16 bytes after the
save data, and a save dumped off a real cartridge with a dead battery (power-fail bit) or a 12-hour control byte made R/S/E
say "The internal battery has run dry" - such a clock goes back to a fresh 24-hour one (checked headless: sErrorStatus
0x20 / 0x10 -> 0).

**The Game Boy's clock (Gold / Silver / Crystal's MBC3)** is not read from the device but counts up: mGBA adds the device's time
since the last latch, and the game adds the day and time it was set at (wStartDay..., days modulo 140). So whatever is lost once is
off for good. Three things in `pk_host.c` (measured headless, 2026-12-27; `pk_gb_clock_test.c`):
- `pk_gb_clock_settle`: mGBA can't count backwards (`& 0x1FF`), so GAME CLOCK to an earlier hour gave day 511 or the carry flag, and
  REAL never brought the day back. Every place that moves the clock or loads a state goes through `pk_core_clock_offset`.
- `pk_gb_clock_import`: a save with nothing after its data (RetroArch) takes its clock from the `.rtc` file beside it: 8 bytes
  (Gambatte: when it was zero) or 48 (mGBA). Read only, never written, and never over a save's own clock.
- SET CLOCK (`Gen2Clock`, Android only): works out the count for the device's day and time. Forwards by less than a week, back only
  within the day: a day back is 139 forwards to the game. The save file is backed up first and changes only when the game saves next
  (mGBA writes the 48 bytes after the data then). An older save state brings its own clock.
- CLOCK (`QuickAction.CLOCK`, the user's ask, 2026-12-27; HOME and QUICK MENU): a weekday, an hour or the device's time through the same
  `Gen2Clock.count` (`Pick`), each row saying the days it adds (`daysAhead`). An hour or the device's time puts GAME CLOCK on REAL (in the engine,
  after the backup), since its shift is worked out again at each start; SET CLOCK leaves it on top. `pk_api_set_clock_offset` is only noted until the next
  frame, so `pk_api_gb_clock` / `_set` take it first (`takeClockOffset`): set under the old shift, the clock moved by it a frame later. First off the RING when it's full.

**FF MODE** (SETTINGS,`FfMode`: SMART default / NORMAL). NORMAL = fast everywhere. SMART = 1x while a
menu screen or the region map is up, FF (still on) resuming when it closes. **A battle stays fast but where it waits
for the player** (the user's rule, 2026-10-19: the bobbing Pokémon and boxes at 1x while choosing): in battle the game's
own battle input state decides (`smartSlows`, `SmartFf.kt`, fed by `BattleInputController.gameState`) - ACTION / MOVE /
TARGET_SELECT and PARTY_OPEN / BAG_OPEN slow down, animations and text never, whatever the menu watch below thinks
(it once slowed whole battles); a DS game reports the wait itself (`MgbaCore.FIELD_BATTLE_INPUT`: HG/SS's
BattleContext.command = SELECTION_SCREEN_INPUT, `pk_nds_battle_command`); the menu and map watches only decide outside
battles, or in a game that doesn't report a battle state. Menus are found by `FfMenuWatch`with no per-game table: the field and battles each run one fixed`gMain.callback2`, every standalone screen
(party, bag, summary, PC, Pokédex..., in battle too) its own - the START menu and dialogue are overlays that keep
the field's (checked headless on Emerald, Rogue). gMain is found by scanning IWRAM twice 16 frames
apart (vblankCounter1 at +0x20 moving exactly that much; FireRed's is a pointer, so counter2 at +0x24 then); the
field's callback2 is learned from the player moving (snapshot positions), the battle's from frames in battle,
both persisted per ROM CRC (`Prefs.ffMenuCallbacks`). Ruby/Sapphire's inBattle byte is +0x43D.

**Shops stay fast** (GitHub #41, the user's call: the clerk's lines are printed inside the buy screen and crawled at
1x): `ShopWatch` says a menu screen is a shop's while a script context's scriptPtr sits just past a `pokemart` /
`pokemartdecoration(2)` command (0x86-0x88 + a ROM pointer) - the clerk's script waits there through the menu, the buy
screen and the sell bag. The contexts are found by shape in IWRAM (ROM command table + its end at +0x5C / +0x60), no
per-game table; captured headless on retail Emerald and FireRed (`fixtures/ff_shop`).

**FF steps aside on the game's region map** (SMART only):`RegionMapWatch`finds the map screens' EWRAM
pointers per ROM (FireRed family:`sRegionMap` `0x020399D4`, found beside its `0x4796`struct
offset in the literal pools - Town Map, Fly map, wall maps; retail Emerald:`sFieldRegionMapHandler`+`sFlyMap`+ the PokéNav's HOENN MAP - Emerald has no Town Map item -
via`gPokenavResources` `0x0203CF40`->`substructPtrs[POKENAV_SUBSTRUCT_REGION_MAP_STATE]`(+0x1C, set only while that page is up; verified headless); Emerald hacks and Ruby/Sapphire:
none yet - R/S's PokéNav map has no clean "open" flag), and`EmulatorEngine` caps the
speed at 1x while one is non-null - FF stays on and resumes on close. Verified headless
(`call ShowTownMap`: 0 on the field, set while open, 0 after B).

**A streamed DS song has no STEADY** (`pk_nds_music_stream.h`, every DS core and host): a recording the ARM9 reads off the cart
piece by piece into a buffer two channels loop, so the copy, its ARM9 stopped, repeated the same half second (Boundless Black 2's
2447, 2453, 2481, and a part of Black 2's opening). `pk_nds*_bgm` says -1 for one, so it plays SPED-UP like a cart with no song
mapped; copying again can't help. Told by a looped channel's bytes changing under it, a sound capture unit's buffer left out (the
hardware's reverb on channels 1 and 3, Platinum's opening: without that, Platinum lost STEADY). Headless: `nds_dump`'s `livewav` prints
the frames it takes for streamed, `dsp_dump`'s `steady` says when a song gets no copy.

**FF MUSIC** (SETTINGS: STEADY / SPED-UP / OFF, `FfMusicMode`, in that order - OFF last).
SPED-UP plays the core's own audio box-filtered down to real time, written non-blocking so FF is
never paced by the audio device. STEADY loops a clean clip of the song playing (`FfMusicPlayer`,
`FfMusicCache` per ROM CRC), keyed by the song itself: `FfMusicKey` reads the BGM player's
`songHeader` from the m4a engine every frame (`0x03007FF0` -> SoundInfo -> player chain, BGM is
the tail) - no per-game song table (a hand-picked FireRed "battle song" was MUS_RS_VS_TRAINER, i.e.
Emerald's theme). `M4aSongs` matches agbcc's `m4aSongNumStart` and, masked, Emerald Rogue's gcc build of it, newer expansion's
(ident check), Monomyth's (agbcc, its gSongTable's headers stored top bit flipped: `Signature.headerXor`) and Heart and Soul's, which takes a second argument: set, it plays the song's entry in an alternate
soundtrack table (its songs are `M4aSongs.ALT` ids; `pkRenderForceSong` always passes r1, which used to be whatever the
game left there); the render core boots 300 frames, then waits (up to 30 s) for the game's own music, since Rogue keeps the sound engine paused through ~15 s of splash screens and a forced song never starts there. Clips are **never captured from the live game** (that mix carried menu clicks
and battle sounds): `FfMusicRenderer` renders each song alone on the second core (`rg`) as the
game starts it, calling the ROM's `m4aSongNumStart` - found by code signature (`M4aSongs`; every
agbcc-built game and binary hack, not pokeemerald-expansion) - via `pk_call`, which runs the
call to its return and restores the CPU (a bare PC hijack corrupted Unbound mid-frame; a frame that ended inside the game's
interrupt handler is refused, so the renderer retries a frame at a time, `forceSong` - every song after Let's Go's title once
"didn't start"), after
parking the booted game on a `b .` so its intro can't switch songs (only once the VBlank IRQ is
fully on - Unbound froze otherwise). Until a song's clip exists STEADY is silent
through FF (`SongRenderer.willRender`; the user's call - it used to play the song SPED-UP meanwhile); only a song
that can't get a clip (an unrecognised sound engine, FAILED / ENDED / not in the table, a renderer that died)
plays SPED-UP. Every ROM pre-renders its music once in the background: FireRed/LeafGreen/Emerald-sized
ROMs their `MapMusic*.kt` list, any other ROM every `gSongTable` entry on the BGM player
(`M4aSongs.bgmSongIds`, `ms` 0); a song being heard pre-empts that pass mid-recording, songs that end by
themselves (fanfares) count as done. **Clips loop where the song loops** (`M4aLoop.kt`, cache v6): the BGM's
first track jumping back through its GOTO (0xB2) marks the loop end, the frame its main stream passed the
GOTO target the start (no intro: two GOTOs apart); `M4aLoopSplice` cuts one period starting 1 s into the
loop, tuned to the sample. The recording before that cut is saved as `<key>.intro.wav`: `FfMusicPlayer` (an AudioTrack built like the game's, USAGE_GAME / low latency: a MediaPlayer played as media on the
deep-buffer output, where the Thor's settings app runs a system-wide equalizer - the clips came out louder and harsher
than the game) plays it once, then
runs straight into the loop in one stream, both started at the song's own position
(`Clip.songStartedAt`, when the BGM key changed). Without the intro a song with one started ~9 s in
(FireRed's Route 7). A heard song whose clip predates intros is re-recorded; the background pass isn't redone. The old audio-envelope `LoopDetector` cut battle themes to ~3 s and looped back
to the intro. **The clip follows the FF the player asked for** (`EmulatorEngine.requestedSpeed`), not SMART's
temporary 1x: it plays straight through a menu (game audio muted meanwhile, menu SFX included) instead of
handing over to the game's music and restarting from 0:00 when FF resumed; and a clip that comes back (after a menu, or FF
off for a moment) picks up where the song is by now (`Clip.songStartedAt`). Debug the
render core headless with `native-capture/mgba_dump`'s `call` / `park` / `bgm` / `wav`. The
SETTINGS title also shows the device battery (`BatteryIndicator`, fed by the activity through
`DeviceBattery`).

**FF SOUNDS** (SPEED OPTIONS, `Prefs.ffSounds` OFF, NEW tag; Android, 2026-12-26): a Game Boy game's sound effects over STEADY's clip.
The game's own audio keeps running on SPED-UP's path (and on 1x's through SMART's menus), but only the hardware channels an effect
holds are mixed: `pk_gb_audio_effects_only` sets mGBA's `forceDisableCh` from the sound engine's own flags (`Gen1MusicTables.effectChannels`:
Gen 1 wChannelSoundIDs CHAN5-8, Gen 2 wChannel5-8Flags1, plus wLowHealthAlarm, which plays on channel 1 with no effect flagged). Read
every 32 samples in the core's sample callback, not per frame: the engine moves channels in the VBlank handler, so a per-frame mask
leaked a frame of music after each effect. Nothing is written to the game. Any game with a `Gen1MusicTables` has it; the alarm's
address is only set for the retail carts (the hacks' wasn't checked). GBA mixes music and effects in software into the same two
channels and DS on the ARM7, so there the row is left out (`notInThisGame`). iOS would need the same mask in `IosSteadyMusic`'s path
(`pk_api_gb_effects_only` is shared), the desktop in `pd_libretro.c`. Yellow's PCM cries play outside the channels' flags: not heard.
Headless: `mgba_dump`'s `gbeffects`.

**TEXT CLICK** (the companion's SOUND, `Prefs.textClick` ON = the game's, NEW tag; the user's request, 2026-12-27; `TextClick.kt`, a Game Boy
cart's `GbGamePatches.clickPatch`): OFF = a game-option patch like LOW HP BEEP. The sound is the menus' too (SE_SELECT, SFX_READ_TEXT_2,
SFX_PRESS_AB), so it's never muted by its number: only the text printer's own call goes (Gen 1 ManualTextScroll, Yellow's with one more call before the sound, Gen 2 PromptButton, Gen 3 the two
waits in the text engine), and a YES / NO in a dialogue still clicks. Played headless with and without on Crystal, German Red, FireRed, Ruby and
Emerald: no click, the same picture at the end. gcc's builds (pokeemerald-expansion) show N/A: their waits are shaped differently and none was at hand.
DS and 3DS have no patch, so their row is left out on Android. Not on the C hosts.

**AUDIO EFFECTS** (SOUND on both screens, `Prefs.audioEffects` OFF, NEW tag; GitHub #336): low-latency tracks skip the device's audio effects, so JamesDSP never touched the game (and since 1.4.0 not STEADY's clips either). On, `AudioEffectsTrack` builds the game's and the clips' tracks as media with no low latency, on one shared session announced by Android's open / close broadcasts; from the next game start (a track keeps what it was built with). The Thor's own system-wide equalizer applies then too. Not yet tried on a device.

**Button clicks, no haptics**: companion buttons play the game's own menu click (SE_SELECT = song 5
in every Gen 3 song table), rendered once per ROM by `FfMusicRenderer` (after MUS_DUMMY silences the
title music) into `filesDir/sfx/<crc>-select.wav` and played by `GameClickSound` (SoundPool); a ROM
the renderer can't drive borrows the newest other game's click. In Compose, use
`Modifier.soundClickable` (`companion/ui/ClickSound.kt`, `LocalClickSound`, provided by
`CompanionScreen(clickSound = …)`) instead of `clickable` - except tap-swallowing scrims. Buttons that press the
game's own (battle FIGHT / BAG / moves / BACK / the POKéMON picker's slots: `PlatinumButton(pressesGame = true)`,
`slotClickable(sound = false)`) leave the sound to the game's select sound - one click a tap, the user's call - and click
themselves only while the game can't be heard (`BattleInput.gameSilent` = `EmulatorEngine.gameAudioPaused`: FF with STEADY
music, slow-mo, rewind, a held frame). The top-screen Library / Settings stay silent.

**Heat**: the STEADY background pass runs at most 10x real time (`BACKGROUND_FRAME_NANOS`; songs being heard go flat
out), and gives up on a song that failed on 2 launches (`FfMusicCache.failures`) - a failing song kept the pass, and a
second core, running on every launch.

**Clip storage (2026-10-28, players' caches ran to many GB)**: clips are FLAC (`FlacWriter`, our own encoder: fixed predictors
+ Rice, lossless so loops stay seamless - never a lossy format, whose padding gaps every loop; `FlacWriterTest` decodes it
back), every ROM's under one budget (`FfMusicBudget`: min(1.5 GB, a quarter of clips + free space)). Over it, never-played
(prefetched) songs go first, then those played longest ago (`.played` log at the cache root, noted by the engine when a song
starts under STEADY); the background pass only fills free room and stops for the launch when full. A ROM's WAVs from before
are converted when it next starts (`FfMusicCache.prepare`, half duty, giving way to a song being heard) and play meanwhile.
The player streams WAV: a FLAC clip is decoded first by Android's own decoder into the cache dir (`FlacPcm`, the last 6 kept), on
the player's thread (until 2026-11-03 it opened FLACs as WAVs and STEADY played nothing).
