# Project rules in full: public repo, legal, blocked games, releases of cores, outreach, the private repo

Dual-screen Android app (AYN Thor, Retroid Pocket Duo): an embedded libmgba core on the
top screen and a live companion for Gen 3 Pokémon games and ROM hacks on the bottom
screen. Read `README.md` for the user-facing feature list and `docs/DEVELOPMENT.md` for the
per-ROM support details, how each game was mapped, frontend setup and releasing; this file is
process context that isn't obvious from the code. `docs/ROM_FEATURES.md` tracks which ROM has EXPAND, battle
buttons, one-press picks, the POKéMON switch, field items, FLY and the card: a change to any of those for a ROM (or a
new ROM) updates its game in `support/games/*.toml` in the same commit, and `python3 scripts/gen_support.py` writes that table,
README's and the manual's from it (never edit the three by hand; `support/README.md`).

**This repo is public.** Never commit ROMs, saves or secrets. The SteamGridDB API key is
entered by the user at runtime and must stay that way. Game art (FireRed / Emerald's and the
hacks') is rebuilt from the player's own ROM (`RomArt`), not bundled. Keep it that way. Write home paths as `~` in
anything committed (fixture READMEs: `capture_fixture_headless.sh` does). **Commits carry no Claude /
Anthropic attribution** (no `Co-Authored-By`, no "Generated with" lines, never authored as Claude) - the
user's firm rule; a local `commit-msg` hook rejects them, never bypass it.

**Exposed surfaces**: `LaunchActivity` is exported - it refuses the app's own files / provider, copies at
most 40 MB (512 MB with DS games on: `RomIntake.maxCopyBytes`) and plays only what has a cart header (`RomIdentity.looksLikeRom`); the updater installs only
this package, same signer, newer version (`AppUpdateFlow.isOurUpdate`), and the other platforms' only files a signed list names (`pd_update_signed_file`; never loosen it for a test: `library-launch`); the website's release notes are
escaped (`website/src/lib/releases.js`, `website/test/releases.test.js`); workflow actions are pinned to
commit SHAs. `CoopLinkActivity` is exported for `pokedaisy://coop/<ticket>` only: it passes a `CoopInvite.parse`d ticket to the unexported Settings, nothing else.
**WEB COMPANION opens a port** (Android `WebCompanionServer.kt`, computers `linux/web.c`, one page: `scripts/gen_web_page.py` copies it from
`web.c`). Both keep these: off to start, a new 8-letter code in the path at each start and a bare 404 without it, a Host that's an IPv4 address
(DNS rebinding), POST only for what drives the game, no body read, no CORS header. Android also listens on the Wi-Fi / cable address alone,
answers local addresses only, and says 503 while the game isn't in front. A request can tap the page's own companion, hold the game's buttons, and
do FF / MENU / ZOOM: never add one that takes a file, a path or a memory address. `WebCompanionServerTest` checks each rule.
New bundled code / fonts / data go into NOTICE and the LICENSES page (`licensesAsset`).

**Legal** (`docs/manual/legal.md`, the site's /docs/legal/, footer LEGAL): not affiliated, no games / BIOS / keys / art bundled
or linked, the DMCA notice and counter notice at legal@pokedaisy.com (must stay reachable), repeat infringers lose access. Keep
it true when something hosted changes (2026-11-24, the user's call: cloud saves only, no sprite packs).

**No console keys or game RAM in anything pushed or handed out** (the user's calls, 2026-11-28): Azahar's key blob is forced off
(`scripts/check_azahar_patch.py`); our Dolphin patch leaves its built-in Wii keys out (2026-11-29: `PK_WII_NO_BUILTIN_KEYS`, a
zero-context patch so not even its context holds key bytes) and reads the player's own `keys.bin` (`wii/WiiKeys.kt`); a build
without that is refused outside a local debug build (`pokedaisy.wiiLocalKeys`, `wii/src/main/cpp/hook.cmake`,
`scripts/check_dolphin_patch.py`). The release tags are single commits without
the old fixtures (the originals, with the RAM dumps, only as local `refs/backup/pre-clean-tags/*`: never push those), and a release's
source archive is made from its tag.

**Downloaded cores** (`NativePacks.kt`, 1.7.0, the user's call): a release / benchmark APK leaves the 3DS core (`libpk_n3ds.so`, 35 MB)
out and carries its name, size and SHA-256 (`assets/native-packs/n3ds.properties`, app/build.gradle.kts' `n3dsPack`); the library's
first 3DS game downloads it (`PackDownloadWindow`) from `pokedaisy.com/dl/v<versionName>/libpk_n3ds-arm64-<hash>.so.gz`, so every
release must stage that file beside its APK (`scripts/ci/android_release.sh` / `stage_files.sh` check). Debug builds keep it inside. The
second 3DS core (1.7.2, 3DS CORE `AZAHAR RF`, Adreno only: `N3dsCore`, the `n3dsrf` module over `third_party/azahar-rf` + `azahar-rf-pokedaisy.patch`,
docs/plans/azahar-rf-core.md) is a pack of its own the same way (`NativePacks.N3DS_RF`, `libpk_n3ds_rf-arm64-<hash>.so.gz`). Both libraries
export only their bind function (`n3ds/src/main/cpp/exports.map`): `N3dsNative.use(core)` registers the natives to one, on the game thread. The
PC games' core is the same kind of pack (`NativePacks.PC_CORE`, built by `scripts/build_pc_core.sh`, its URL / hash in the code once
hosted). The site's counter counts `.so.gz` downloads apart from its public total (`packs` in `/api/downloads/v1/count.json`).

**Blocked games** (`companion/data/BlockedGames.kt`, 2026-11-12; Ghost Grey, at its developer's request): a list by SHA-1 and CRC32,
each with its reason and an optional link button. In a release a listed game plays as a plain game: the companion shows `BlockedView`
(no picker, no BEST EFFORT, no ASK FOR SUPPORT), the activity turns off EXPAND, the field reads, the game-option patches, the makeover
and the field items (`romBlocked`), the library tags it BLOCKED (black) and INFO says why; the site leaves it out. The support code stays.
The 3DS app and the Linux / Windows / Mac / Switch cores keep the same list: `3ds/core/pd_blocked_gen.c`, which `make gamedata` writes from
`BlockedGames.kt` (`make gen-check` fails while it's stale). `pd_game.blocked` there turns the game's reading, EXPAND, the HUD, the quick menu,
the makeover and the option patches off, `ui_blocked` draws the page; a new game feature in `pd_libretro.c` / `pd_session.c` that doesn't go by
`game.cfg` checks it (`make -C 3ds test-blocked`).
A new entry: `make gamedata` after it, its hashes, CRCs, sizes, reason (+ its
eight translations in TrCompanion), the manual's "Games removed at their makers' request" and ROM_FEATURES' row (both from `support/games/blocked.toml`).

**Never announce a removed / blocked game** (the user's rule, 2026-12-03): no line about a game losing support or being removed
or blocked in WHAT'S NEW, release notes (`releases.json`, a beta's notes too), posts, replies or any other messaging. The app's
own BLOCKED tag / INFO text and the manual's list above are the only places it's said.

**Outreach and partnerships** (the user's call, 2026-11-24): never pitch, DM, or open pull requests / issues to ROM hack developers
or their teams, however big the hack's audience; leave them out of any partnership list. Press pitches may say the app supports ROM
hacks in general. Tools and challenges that aren't a hack team's own (a save tool, a randomizer challenge) are fine.

## Relationship to the private ROM-hack repo

PokeDaisy was split out of the user's **private** ROM-hack repo (local
checkout `~/Projects/tests/my-rom-hacks`, where it lived as `tools/pokedaisey`
under the misspelled name pokedaisey) on 2026-10-06, without git history. That repo still owns:

- **The Go `tools/telemetry-viewer`**. Several Kotlin files here are ports of its readers
  (`native.go`, `gen3mon.go`, `unbound.go`, ...) and say "keep in sync".

- **The pinned, built decomps** (`build/pokefirered`, `build/pokeemerald`, `build/pokeruby`,
  `build/pokehns`, ...) that the generator scripts and ui-preview read via `$DECOMPS`.

Public readers can't see that repo, so user-facing docs don't name it or link to it.
