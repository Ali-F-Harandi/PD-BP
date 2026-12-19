# Bug reports with logs (plan, 2026-11-29)

**Status (2026-11-29): phases 1 and 2 built for Android, not yet released or deployed.** What was built differs from the
plan below in one place: the log isn't an in-app ring buffer but Android's own log for the process, streamed to files by
`logcat --pid` (`Diagnostics.kt`), which takes the native code's, melonDS's and mGBA's lines and a crash's stack with
nothing to route; redaction happens when a report is made (`BugReports.kt`, `diag/LogRedactor.kt`). Pieces:
`shared/.../diag/` (format, redactor, `PictureWatch`), `Diagnostics.kt` (capture, header, settings lines, last exits),
`BugReports.kt` (zip, upload, queue, share, history), `AndroidBugReportHost.kt` + `BugReportPage.kt` (the page on both
screens), EmulatorEngine's `frames` line and stuck-picture watch, `website/functions/bug-reports.js` (the endpoint and
its cleanup, `website/README.md`'s "Bug reports"), `scripts/bug_report.py` (read one). Before it works for players:
deploy `functions:default` and hosting from `website/` (the endpoint answers 404 until then: SEND keeps the report and
sends it on a later start). Phase 3 (Linux, Windows, iOS, 3DS) is still to do.

Why: bugs we can't reproduce sit open for weeks. The DS white screen (hub feedback `7T1zQMWzngTzDvH6gG6B`, 12 reports
since 1.6.0, Thor and Odin 2 Portal, every DS game on every DS core) is the example: the players can only tell us
"white screen", and everything that would say why (the pacing line, which stage dropped the frames, the settings) is in
logcat, which no player sends. What we want: a player taps one button, gets a short code, pastes it in Discord or the
feedback form, and we read everything the app knew in one command.

## What the DS white-screen reports already tell us

- Every report: a 120 Hz Snapdragon 8 Gen 2 handheld (Thor, Odin 2 Portal), all DS games, melonDS, DSperate and
  BananaDS alike, GBA / Game Boy fine. Other Thor players (and ours) don't see it, so it hangs on something per player:
  a setting, a state, a file.
- The game runs: the companion reads the party, map and position (dewshcanoe: "pulls up map and tips and everything").
  So the core is fine and the picture is lost between the core and the screen.
- dewshcanoe's photo (1.6.1, Odin 2 Portal, `IMG_2911.jpg` in the help thread): the FPS line reads **119.8**. A DS game
  at 1x shows ~59.8, so the game was running at 2x (FF on, or GAME SPEED 2x: on 120 Hz that's FF on the refresh, one
  frame a tick). The side bars were grey (DS LAYOUT's blurred copy of a white picture); on 1.6.2.2 they stayed black.
- Ruled out by reading the code: the menu-transition hold (`DsTransitionHold` lets go after 600 frames at most) and the
  EXPAND "frame not drawn" flag (`g.wideSkipped`, reset every frame). Not ruled out: the FF / frame-skip drawing plan
  (`pkNdsSetDraw`), DS RESOLUTION's SurfaceTexture path (`gpuFrames` / `pkNdsGlPresented`), `holdFrame`, a speed left at
  2x. A white picture is what a DS shows before the game turns the display on, so "the first frame and never another"
  fits: the GL view uploads whatever the bound buffer holds on its first draw and keeps it while nothing new is published.

What would settle it in one report: per second, frames run / drawn by the core / published to the view / uploaded by
the GL thread / shown, plus the speed, `ffPerTick`, `holdFrame`, `gpuFrames`, EXPAND, DS RESOLUTION, DS LAYOUT and the
DS core. That's phase 1 below. Until then, ask the two players to try FF off and GAME SPEED 1x, EXPAND off and DS
RESOLUTION ORIGINAL, one at a time, and say which one brings the picture back.

## Phase 1: the log (app only, no server)

`AppLog` (shared, commonMain, so Linux / iOS / the 3DS port can write the same format later):

- **Where**: `files/logs/`, one file per game session plus one for the app's own (library, settings), the newest 8
  kept, each capped at 1 MB (the oldest half dropped when it fills). Plain UTF-8 text, one line per event:
  `12:04:31.207 [emu] DS hold: on`.
- **How**: `AppLog.i(tag, msg)` / `w` / `e` write to logcat as today *and* to a ring buffer; a background writer
  flushes it to the file every second and on pause / crash (never the emu or GL thread on the disk). Native code gets
  `pk_log(level, fmt, ...)` in `pk_api.h`, a lock-free ring the Kotlin writer drains, so melonDS / DSperate / mGBA's
  own messages (mGBA's log callback, melonDS `Platform::Log`) land in the same file. The ~108 `Log.i("pokedaisy", ...)`
  calls move over; `BuildConfig.DEBUG` gates stay for the chatty ones, with a LOG DETAIL setting (NORMAL / DETAILED)
  that a player turns on when we ask (DETAILED = what debug builds log today).
  **Built 2026-12-17 as DETAILED LOG** (ON / OFF, on by itself in a beta): `diag/Trail.kt`, CLAUDE.md's "Bug reports".
- **What, always** (release builds too):
  - Session header: app version + build, device model / SoC / Android / RAM, GPU and GL / GLES version, every display
    with its size, density and refresh modes, the input devices, whether the 3D / GL caps checks passed (`GlCaps`).
  - The game: library name, file size, SHA-1 / CRC32, the config it was read as (or BEST EFFORT's verdict), the core and
    DS core, how it started (resume verdict, fresh boot, frontend), and how it ended.
  - The settings that change behaviour: the SETTINGS FILE's JSON minus its secret keys, at session start and on every
    change (one line: `setting dsResolution 1 -> 2`).
  - The pacing line every 2 s (today's `fps=` line, debug or not), plus a **frame path** line for every game:
    `frames ran=120 drawn=60 published=60 uploaded=60 shown=60 repeats=0 unshown=0 hold=0 gpu=0 skipped=0 speed=2.0
    ffPerTick=1`. The counters exist already (`framesRun`, `EmulatorView.repeatedDraws` / `unshownFrames`); add
    drawn (`pk_nds_frame_drawn`), published (`publishFrame`, and why it returned early) and uploaded.
  - Events: scene changes, DS hold on / off, DS LAYOUT / window changes, state loads and saves, GL context loss, audio
    track rebuilds, every caught exception (they're mostly swallowed today), RetroAchievements errors.
- **Watchdogs** that write a `!!` line and a full state dump, the moments we always ask about:
  - **Picture stuck**: game frames keep running for 5 s but no new frame was shown (or the shown frame's checksum
    hasn't changed while the core's has). That's the white screen.
  - Frozen emu thread (the loop hasn't ticked in 3 s), audio underruns in a burst, a frame over 100 ms, a core that
    failed to start.
- **Redaction**, done once in the writer: `/storage/emulated/0` and the app's own paths become `~`, other volumes'
  ids become `SD`, sign-in names / tokens / keys never logged (the SETTINGS FILE's secret list), no save data, no
  game RAM, no ROM bytes (the user's rule: nothing of a game in anything handed out).

Out of phase 1 already: **SHARE LOG** (SETTINGS > APP on the top screen, HELP's page): zips the last sessions + a
`report.txt` (header, settings, the last watchdog dumps) and opens Android's share sheet. A player can drop the zip
in Discord today, no server needed. Behind no flag: it changes nothing unless pressed.

## Phase 2: one tap, one code

- **SEND A BUG REPORT** (replaces SHARE LOG's place; both screens' SETTINGS > APP, the library's `?`, and a "something
  went wrong?" button on the picture-stuck notice): pick what happened (a short list: picture / sound / controls /
  crash / save / other), an optional line of text (top screen only: the companion has no keyboard), whether to add a
  screenshot of both screens (`DsShots` / PixelCopy; off by default), then a preview of exactly what goes (a scrolling
  text window) and SEND.
- The app gzips the zip above (capped at 2 MB) and POSTs it, raw HTTPS like `BestEffortShare` (no SDK), to a Cloud
  Function. The answer is a code, `PD-` + 6 letters / digits without look-alikes (`PD-7KQ3MX`), shown large and copied
  to the clipboard: "Paste this code in Discord or the feedback form". Offline: queued and sent on the next start, the
  code shown then; SHARE stays as the fallback.
- **Server** (`website/functions/`, beside `feedbackToGithub` and `downloads`; the user's call if it should live in the
  private cloud repo instead): `bugReport` (onRequest) checks size, content type and a per-IP limit (a few an hour,
  Firestore counter), stores the file in Cloud Storage `bug-reports/<code>.zip` (no public read; a lifecycle rule
  deletes them after 90 days) and the header's fields in Firestore `bugReports/<code>` (rules: no client reads or
  writes; the function writes as admin). Nothing in the report is trusted: it's parsed as text, never run.
- **Our side**: `scripts/bug_report.py PD-7KQ3MX` downloads it (with the developer's own Firebase login, nothing stored
  in the repo), unpacks it into `~/bug-reports/<code>/` and prints a summary: device, game, settings that differ from
  the defaults, watchdog lines, the frame path's last minute. Project Hub gets a `bug_report` tool on the same call,
  and spots codes in Discord / Reddit messages so they're linked to the feedback entry automatically.
- The website's `/feedback/` bug form gets a "bug report code" field (`functions/feedback-form.js` + its rules test).

## Phase 3: everywhere

**Linux and Windows built 2026-12-02**: [desktop-bug-reports.md](desktop-bug-reports.md) (the session log, a crash note,
the game list's SEND A BUG REPORT and its question after a crash). Still to do: iOS and the 3DS port.

The Linux host (`DATA/logs/`, the host menu's SEND A BUG REPORT), Windows, iOS and the 3DS port (its log to the SD card;
upload only where the console has the network) write the same format and use the same endpoint. Crashlytics (opt-in)
gets the code as a key, so a crash and its report find each other.

## The project's rules it touches

- Manual: a "Bug reports" page (what's in a report, what never is, how long it's kept), `SETTING_KEYWORDS` for the new
  rows, synonyms ("log", "logcat", "debug"); the legal page / the website's privacy note says what's collected, that
  it's sent only when the player presses SEND, and the 90 days.
- NEW tag `BUG_REPORTS`; every label in eight languages (TrSettings / TrLibrary); `GroupedRows` places the rows by
  `SETTINGS_GROUPS` (APP, near HELP).
- Tests: the redaction (paths, secret keys, a ROM name kept, no save data), the ring buffer's caps and rotation, the
  report zip's contents, the code alphabet, the stuck-picture watchdog on simulated counters, the function's size /
  rate limits.
- Cost: a report is ~100-300 KB gzipped; even 1,000 a month is well inside Storage's free tier.

## Order

1. Phase 1 without UI (AppLog, the frame path line, the stuck-picture watchdog) plus SHARE LOG, in the next beta. Ask
   the white-screen players to send theirs. That alone should name the stage that drops the frames.
2. Phase 2 once the endpoint is deployed (needs the user's Firebase deploy).
3. Phase 3 as each port next ships.
