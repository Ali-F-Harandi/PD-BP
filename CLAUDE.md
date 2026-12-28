# PokeDaisy: project rules for Claude

A player for the Pokémon games of every generation from Red and Blue to Ultra Sun and Ultra Moon (Game Boy, GBA, DS, 3DS) and
their ROM hacks, with a live companion beside the game, on two screens or one. Android first (AYN Thor, Retroid Pocket Duo), then
iOS, a Linux / Windows / Mac host, and 3DS / Switch / Vita homebrew. Never describe it as a GBA or "Gen 3" app. `README.md` has
the feature list, `docs/DEVELOPMENT.md` how each game was mapped.

**This file is loaded into every request of every session, so it stays under 30 KB** (`make gen-check` fails past that). It holds
the rules every session needs. Everything else is in `docs/notes/`, one file per topic.

## Read the notes for what you're changing

Before changing an area, read its note: the user's past decisions and the traps are there, not in the code. Read only the ones you
need. For one feature, `grep -n "FEATURE NAME" docs/notes/*.md` and read around the hit rather than the whole file.
`docs/notes/README.md` lists every heading.

| Touching | Read |
|---|---|
| A game or ROM hack | `games-gba-emerald` (Emerald, R/S, expansion), `games-gba-firered` (FireRed, CFRU), `games-gb`, `games-ds`, `games-3ds`; adding one: the `add-rom` skill |
| How a ROM is recognised, BEST EFFORT, randomized, unsupported, blocked | `detection`, `project-rules` |
| Addresses, configs, area maps | `gamedata` |
| Companion tabs: HOME, MISSIONS, DEX, BOXES, CARD, HUNT, SPOILERS, the tab bar, the bag | `companion-tabs` |
| GUIDE, region maps, art from the ROM | `guide-map-art` |
| Battle pane, picks, BATTLE BUTTONS / STYLE | `battle` |
| Colours, VIEW, themes, fonts, skins, DARK MODE, CUSTOMIZE | `look-themes` |
| A SETTINGS row or page, key capture, per-game settings | `settings` |
| HUD, STATUS BAR, QUICK MENU | `hud-quickmenu` |
| GAME FONT, READ ALOUD, high contrast | `accessibility` |
| A gameplay helper (QUALITY OF LIFE, cheats, PLAYER LOOK, LINK PLAY) | `helpers` |
| USE / GIVE, PC, FLY, FREE FLIGHT | `field-items-fly` |
| Speed, FF, music, clicks | `speed-sound` |
| EXPAND, ZOOM | `expand` |
| SHADERS, OVERLAY | `shaders-overlay` |
| Screens, panels, touch controls, controllers, BACK | `screens-input` |
| Frame pacing, slow devices, anything on a hot path | `performance` |
| Library, setup, covers, launcher, patches | `library-launch` |
| Save files, states, the save editor, trades | `saves` |
| Achievements | `achievements` |
| Co-op, cloud sync | `coop-cloud` |
| The other hosts | `port-linux`, `port-3ds`, `port-switch-vita`, `pc-games` |
| Translations, language carts | `languages` |
| The manual, `support/`, NEW tags, tips | `manual-support-tags` |
| CI, releases, website, crash / bug reports, replies to players | `releases-website`, `docs/RELEASING.md` |
| Headless captures, renders, this machine's setup | `setup-testing` |

**A new note goes in its topic's file, never here.** Only a rule that every session must know belongs in this file. Write what a
later change would trip on, not a log of what was done.

## Working cheaply

The user's limit goes mostly on context re-read with every request, and time goes on waiting (measured 2026-12-21).

- Keep output small: `grep`, `sed -n` ranges, `| tail -20`, `git diff --stat` first. Send a long log to a file and read its end.
- A one-line change in `shared/` compiles in seconds only with `-Pquick --tests ...` or `-Pfast` (a debug build while working:
  `./gradlew :app:assembleDebug -Pfast`); without them ~100 s. Never `-Pfast` for a merge, a beta or a release.
- A build or suite over a minute runs in the background, and you're told when it ends. Don't poll it with `sleep` loops.
- Put related commands in one call. Don't read a file again that you just edited.
- A subagent loads all of this again: use one for wide searches or truly parallel work, not for a few commands.
- One task per session. When a task is merged and the user brings an unrelated one, offer a new session.

## Rules that always hold

**This repo is public.**
- Never commit ROMs, saves, game RAM, console keys or secrets (`COOP_RELAY_URL`, `firebase.*`, ScreenScraper, `keystore.properties`,
  `google-services.json`). RAM fixtures live in the private fixtures checkout.
- No game art is bundled, ever: it's rebuilt from the player's own ROM (`RomArt`). The games' prose (item descriptions, dex pages)
  is read from the ROM too. No third-party overlay, touch skin or font is bundled, linked or shown in our pictures.
- Home paths are written `~` in anything committed. User-facing text never names the private ROM-hack repo.
- **Commits carry no Claude / Anthropic attribution** (no `Co-Authored-By`, no "Generated with", never authored as Claude): the
  user's firm rule. A `commit-msg` hook rejects them, never bypass it.
- New bundled code, fonts or data go into NOTICE and the LICENSES page.
- Never push `refs/backup/pre-clean-tags/*` (old tags with RAM dumps). The co-op relay, and the cloud's server, rules and web pages, are private repos:
  never add them here, never deploy Firestore's rules or `functions:cloud` from here.
- Exported activities and the updater are an attack surface: read `project-rules` before touching them.

**Save files are sacred.** Never add a path that writes a save without a backup first and without the check that the file hasn't
changed since the state was made (`pkStateMatchesSave`, `SaveBackups`, `SaveFileEdits`). A state load must never put an old save
back. Nothing from the network reaches game memory. Read `saves` first.

**People.**
- Never pitch, DM or open requests to ROM hack developers or their teams.
- Never announce a removed or blocked game: not in WHAT'S NEW, release notes, posts or replies.
- Replies to players: draft first, post only on the user's OK. Short and plain, future tense until it ships, name the next version,
  no follow-up promises, never "é" (Pokemon, PokeDaisy). The rest is in `releases-website`.
- Anything another person will read goes through the `human-writing` skill.

**On this machine.** Other sessions run at the same time: never `gradlew --stop`, never switch a branch in a checkout that isn't
yours. ROMs are in `~/Downloads/Game ROMs & Emulation/{gba,gbc,nds}` and keep their naming rule (`setup-testing`). Many tests skip
quietly when a ROM or fixture is missing, so check that a test really ran. Outside `make`, export `DECOMPS` and `MON_ICONS`.

## What goes in the same commit as a change

- **A change a player can notice**: the manual (`docs/manual/`). Plain, second person, **no em / en dashes**, **no real Pokémon, move
  or item names** in text or pictures (nor on the website's drawn demos).
- **A feature that starts or stops working somewhere, or a game that gains one**: its answer in `support/` (`features.toml`,
  `games/*.toml`), then `python3 scripts/gen_support.py`. Never edit the generated tables in README, ROM_FEATURES or the manual.
- **A new player-facing feature**: a NEW tag on its row on both screens (`NewFeatures`).
- **A new settings row**: its words in `SETTING_KEYWORDS`, its place in `SETTINGS_GROUPS`, its manual line.
- **New UI text**: `tr()` with its eight translations in the area's `Tr*.kt`. Website text: `src/i18n/<code>.json`.
- **A new or changed address or config**: the TOML in `gamedata/`, never Kotlin, then `make gamedata`. `*Gen*` files are only ever
  written by their generator.
- **A change to `third_party/`** goes in its patch under `third_party/patches/`, never left in the submodule.

Read `manual-support-tags` or `gamedata` the first time you do one of these in a session.

## Testing: by stage

The user's rule (2026-12-21): test what you touched while working, and the whole quick suite once, at the merge.

1. **While working**: only the tests for the code you're changing, by name: `make test-quick T='*MoneyTest'`. Several at once:
   `./gradlew :shared:testDebugUnitTest -Pquick --tests '*Foo*' --tests '*Bar*'` (`:app:` for the app's). Not after every edit:
   when a piece of the change is ready to be checked. While the user tries builds on a device by hand, build only.
2. **Before a commit**: the named tests for everything the change touched, new ones included, once. `make gen-check` if a
   generator's input or output changed (`gamedata/`, `support/`, `Tr*.kt`, `BlockedGames.kt`, patches, generated files), and
   `make docs-check` if the manual did. `BestEffortTest` by name if detection changed. Not the whole quick suite.
3. **At the merge**: the whole `make test-quick`, once, on the merged or rebased result. It compiles everything again and leaves out
   only the slow ROM tests whose own code is unchanged since they passed (it names them). **Any beta or release build: `make test-quick SLOW=1`**, which leaves none out, wherever a step says `make test-quick`.
4. **Full runs only with the user's OK**, saying why: `make test`, `make check`, `make test-roms`, `testDebugUnitTest` without
   `-Pquick`, every Paparazzi class, the whole ui-preview suites (`render` with no `-Ponly`, `stress`, `docsSearchCheck`,
   `keyedStateCheck`, `docsShots`). Releases run them.

Run a check again only if something it covers has changed since it passed. A change to save writing, the save editor or detection
gets every test of that area at stage 2, not just one. Say in the report what was run and what is left for the merge.

## UI work

**Look at every UI change before calling it done**: render it and read the PNG. Render only the screens you changed, once the
change is ready to look at:
- `./gradlew :app:recordPaparazziDebug --tests '*CompanionScreenshotTest'` (one class), PNGs in `app/src/test/snapshots/images/`;
- `cd ui-preview && gradle render -Ponly=settings-home` for the Library and top-screen Settings, PNGs in `build/shots/`. `gradle`
  isn't on PATH: `~/.gradle/wrapper/dists/gradle-8.10.2-all/*/gradle-8.10.2/bin/gradle`.

What new UI must follow (details in `look-themes`, `settings`, `screens-input`):
- Build from the existing pieces (`GbaMenu.kt`, `OptionButton`, `OptionSelector`, `SummaryFrame`), not new ones, and check both
  VIEWs (`modernView`), DARK MODE and a short screen where the layout could differ.
- Colours come from `OptionColors`, never a bare white or black. Corners are pixel steps (`PixelRoundedShape`), never
  `RoundedCornerShape`. Icons are pixel bitmaps (`PixelIcons`).
- A choice of more than two opens a pick-list. Rebinding is by pressing the keys, never a list of key names.
- Companion taps use `Modifier.soundClickable`. An overlay or sub-page registers `CompanionBackHandler`, and every control works
  with the D-pad.
- Species, move and item names show in the game's own casing and language: don't `.uppercase()` them.
- Composition never touches the disk or a system service. Cores start, stop and pause off the UI thread.
- A row that can't act right now says why instead of doing nothing.

## Shared code and other hosts

- Verify Android, `ui-preview` and `shared` together: a new `shared-ui` file that uses companion UI or Ktor goes in
  `previewScreenSources` in `ui-preview/build.gradle.kts`.
- `linux/`'s shared C and `3ds/core/` are built into several hosts: a change there reaches all of them. Code that reaches into
  mGBA's CPU or renderer checks `pd_armgba_is()` / `pd_gpsp_is()` first.
- Moving a native file: grep `.gitlab-ci.yml` and `app/src/test` for its old path.
- Keep iOS-only memory tricks (ROM `mmap`) on iOS, and don't gate a shared feature on a flag another host never sets.
- A patch script must apply on a fresh checkout and on one that already had the previous patch.
- Tests read ROMs from the ROM folder convention, never a contributor's own path.
