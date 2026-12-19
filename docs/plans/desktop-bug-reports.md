# Crash and bug reports on the desktop hosts (plan, 2026-12-02)

Phase 3 of [bug-reports.md](bug-reports.md) for the Linux / Windows host (`linux/main.c`, `linux/library.c`: Steam
Deck, Linux PCs, the Linux handhelds, PortMaster, Windows). The user asked for Crashlytics there; Firebase has no
Crashlytics for Linux or Windows, so the host gets the same opt-in reports Android sends, through the same endpoint
(`POST https://pokedaisy.com/api/bug-reports/v1`, which already takes `platform` `linux` / `windows`), read the same
way (`scripts/bug_report.py PD-XXXXXX`). No third-party service, no SDK.

Today the host writes what it does to stderr only (the UWP build to `host.log`) and a crash leaves nothing behind.

## What the host keeps

- **A log per session**: `DATA/logs/<yyyy-mm-dd_hh-mm-ss>/app.log`, what the host writes to stderr (Linux: stderr still
  reaches the terminal too, a thread copies it; Windows: stderr goes to the file, the exe has no console). The newest 6
  sessions are kept, each capped at 1 MB (the host stops writing to it past that, saying so once).
- **A crash note**: a crash writes `crash.txt` into its session's folder before the process ends.
  - Linux: a handler for SIGSEGV / SIGBUS / SIGILL / SIGFPE / SIGABRT on its own stack writes the signal, the fault
    address, the stack (`backtrace` / `backtrace_symbols_fd`: module + offset per frame) and the executable mappings
    from `/proc/self/maps` (so a frame in a core's `.so` can be found), then lets the signal end the process as before.
    Only async-signal-safe calls in the handler: `write`, `open`, `read`, no malloc; `backtrace` is called once at start
    so its library is loaded before a crash.
  - Windows: an unhandled-exception filter writes the exception code, the address, the faulting module and offset, and
    the stack (`RtlCaptureStackBackTrace`, each frame as module + offset).
  - The version and build go at the top, so a stack can be matched with that release's binaries.
- **Nothing private**: the report is redacted as it's made, as Android's: the home folder's path becomes `~`, the user
  name `<user>`. Settings files go in without lines whose key names a secret (`key`, `token`, `password`, `secret`);
  the SteamGridDB key file, saves, states and ROMs never.

## What the player sees

- **After a crash**, the next start opens the game list with a window: `POKéDAISY CLOSED UNEXPECTEDLY` / `SEND A BUG
  REPORT?` with YES / NO. Asked once per crash (`crash.asked` beside it), whatever the answer.
- **Settings > `SEND A BUG REPORT`** (APP group, above `VERSION`), any time: the same YES / NO window, worded for a
  report that isn't a crash.
- **Sending** happens on a thread: a notice says it's sending, then `REPORT SENT: PD-XXXXXX`, the code copied to the
  clipboard (SDL) and kept as the row's value and in `DATA/logs/reports.txt`. A failure says so; the report isn't kept
  for later (unlike Android's queue: a desktop player can press it again).
- The meta header: `v` 1, `platform` `linux` / `windows`, `kind` `crash` or `other`, `build`, `app` (the version),
  `device` (DMI's product name on Linux, the BIOS's system product on Windows), `os` (`/etc/os-release`'s PRETTY_NAME or
  Windows' version), `game` (the last game played), `core`.

## The report

A zip (stored, not compressed: the host has an inflater only, no zlib deflate), at most ~1.9 MB so the endpoint's
2 MiB limit holds:

- `report.txt`: the app, build, platform, device, OS, kernel / CPU, the screen (SDL's display modes, the video and
  render drivers), the controllers SDL sees, the last game, and the settings (`host.ini`, the companion's
  `settings.ini`, redacted).
- `logs/<session>/app.log` for the newest sessions, newest first, each cut to its last 400 KB, until the size limit;
  `crash.txt` with its session.

`scripts/bug_report.py` reads it as it reads Android's (report.txt, then the logs).

## Uploading

The system's `curl` (Linux: posix_spawn, no shell, as SteamGridDB already does; Windows 10+: `System32\curl.exe`,
CreateProcess with no window). `--data-binary @<zip>`, the meta header, 60 s at most. The answer's `PD-` code is
picked out of its JSON. No curl (some handhelds): the notice says the report couldn't be sent and where the zip is,
`DATA/logs/report.zip`, to attach by hand.

Not on the Switch or the UWP build (no curl, no signals of this kind): their code paths stay as they are.

## Tests

- `linux-bug-report-test` (ctest, CI's Linux job): the zip is one `zipfile` / `unzip -t` reads, the redaction, the
  meta's base64url, the code picked from an answer, the size limit.
- Headless, in an `ubuntu:22.04` container: the host started with `POCKET_TEST_CRASH=1` crashes after start-up and
  leaves `crash.txt`; the next start sees it; a report sent to a local stand-in for the endpoint
  (`POCKET_BUG_URL=http://127.0.0.1:...`, a test-only override) arrives with its meta header and a valid zip.
- Windows: the host cross-compiled with MinGW (CI's Fedora image).

## Later

- Each release keeps its unstripped Linux / Windows binaries (CI artifacts) so a stack's offsets can be turned into
  function names with `addr2line`.
- A kind picker and a line of text, as Android's page has, once the desktop host has a keyboard-friendly text field.
