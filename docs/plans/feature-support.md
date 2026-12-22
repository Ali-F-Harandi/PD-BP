# What works where: platforms, features and games (plan, 2026-12-20)

Status: steps 1 and 2 built 2026-12-20 (`support/`, `scripts/gen_support.py`; `support/README.md` is how it works now; the page:
`website/README.md`'s "What works"). It goes out with the next release. Step 3 built the same day (the hub's part is in the
project hub's repo). Step 4 too (`support/games/*.toml`). Step 5 as well (`Support.kt`).

A player has one device and one game and asks "what works for me?". Today they can look up the game, never the device. This
plan adds the device, gives all of it one source, and makes a change that skips it fail a check.

## What's there today

| Where | Says | Kept by |
| --- | --- | --- |
| README "Supported games" (139 rows, 6 tabs) | game x companion tab | hand; exported to `compat.json` by `SiteDataExportTest` |
| `docs/ROM_FEATURES.md` (166 rows, 18 features, 130 notes) | game x feature | hand; the site's details window parses it |
| `docs/manual/supported-games.md` | games and versions again | hand |
| `docs/plans/qol-parity.md` | 34 helpers x platform | hand, written once on 2026-12-13, players never see it |
| The manual | "on Linux...", "on the Switch..." in dozens of lines | hand |

What that leads to (checked on dev, 58bbcdca4):

- **The site never says a feature depends on the device.** The games table ticks PARTY, BAG and the rest for Renegade Platinum;
  `linux.md` says DS hacks have no companion on Linux. One player reported it as a bug on Windows (twice), another
  had to ask.
- **The game tables disagree.** Emerald Kaizo is in the ROM check, the manual and ROM_FEATURES, and missing from README, so from
  the site's table (`UNLISTED` in `romFeatures.js` knows).
- **A malformed row passes.** Nine ROM_FEATURES rows have 17 feature cells instead of 18; the parser reads the missing one as
  "no". Four of them cite note 71 (Boundless Black 2) for PC ANYWHERE; note 74 says those games use their own PC menu.
- **The platform table ages in days.** UNCAUGHT ALERT (12-16) isn't in it, and it still says the desktop has no second-screen
  companion (12-17).
- The page is one flat list, 20,000 px tall.

## The idea

Support has three parts, and an answer is the weakest of them:

1. **Does the device play this system?** (the Vita: no DS)
2. **Is the feature built on this device?** (SHINY ODDS: not on the 3DS)
3. **Does this game have it?** (PLAYER LOOK: not in Radical Red)

Nobody writes the device x feature x game cube by hand. Two small tables plus a short list of exceptions give every cell, **and the
reason for a "no"**: "not on Windows yet" and "not in this game yet" are different answers, and the first one can point
at the devices that have it.

## One source: `support/`

- **`support/features.toml`**: each feature once, with the app's own label, one line of what it does, its group, the systems it
  makes sense on, its manual link, its ROM_FEATURES column if it depends on the game, the code flags that switch it on, and
  where it works.
- **`support/platforms.toml`**: the devices (Android, iPhone / iPad, Linux PC / Steam Deck, Linux handhelds, Windows, Mac,
  Switch, 3DS, PS Vita), the systems each plays, which host build it runs (so Windows, Mac and Linux share one answer unless
  they differ), and the exceptions by game ("DS hacks: no companion on the desktop").
- **The game tables** stay where they are to begin with, and move to one file in phase 4.

```toml
[feature.shiny-odds]
label = "SHINY ODDS"
says = "Wild Pokémon turn up shiny at the odds you pick."
group = "quality-of-life"
systems = ["gbc", "gba", "ds"]
manual = "controls.md#shiny-odds"
game_column = "Shiny odds"
flags = { kotlin = "shinyOddsSupported", c = "shinyOddsSupported" }

[feature.shiny-odds.on]            # the version it arrived in, "yes" where that's lost, or "no"
android = "yes"
ios = "1.7.0"
desktop-gba = "1.7.1"
desktop-ds = { since = "1.7.1", state = "part", note = "Not on Linux handhelds." }
homebrew = "no"
```

(Versions above are examples.) The version does three jobs: it says the feature is there, it keeps a feature that isn't released yet off
the public page (or tags it BETA), and it lists what's new per platform for the release notes.

`scripts/gen_support.py` writes the site's `support.json`, the manual's new "What works where" page (so the app's HELP has it
too) and README's short platform table. `--check` runs in `make gen-check`, so in `make test-quick` runs, in CI and before a merge.

## What players see

**`/compatibility/` becomes "What works"**, with two pickers: MY DEVICE and MY GAME (a list, or drop a ROM: today's check fills
it in). Each is optional:

| Picked | Shows |
| --- | --- |
| nothing | which systems each device plays, and the devices side by side |
| a device | everything on it, then what it doesn't have yet |
| a game | that game on every device |
| both | WORKS / PARTLY / NOT ON YOUR DEVICE YET (with the ones that have it) / NOT IN THIS GAME |

The address keeps the picks (`?on=windows&game=unbound`), so an answer on Discord is one link. A device is remembered. The current
games table stays underneath as "All games". In all the site's languages, like the rest of it.

Also: each DOWNLOAD card links to its device's answer; game pages show their devices; `/api/support/v1/support.json` for the Discord
bot. Later, in the app: a game's INFO gets WHAT WORKS HERE, and an `N/A` row says which of the three reasons it is.

Blocked games appear nowhere on it, as now.

## Keeping it true

| You... | You change | If you forget |
| --- | --- | --- |
| add a feature | its block in `features.toml` | fails: a settings label (`SETTINGS_GROUPS` / `SETTINGS_PAGES`) or a `NewFeatures` id that no feature names |
| bring a feature to another platform | one line: that platform's version | fails: the host's code sets the flag, the table says no (or the other way round) |
| add a game or a version | its game row (the add-rom skill, `rom_checklist.py`) | fails: a build in `compat.json` with no row, or a row with a missing cell |
| add a platform | a block in `platforms.toml` | fails: a DOWNLOAD card with no platform |
| fix a bug | nothing in the table; close it in the hub | the known issue leaves the page by itself |
| turn a feature off because of a bug | its state to `part` with a note | the flag check, where the flag went |

**The flag check is real, not hoped for.** A trial script read `*Supported` flags out of the hosts' code (iOS's
`IosCompanionSettings.kt`, `libretro/pd_libretro.c`, `3ds/host`, `vita/host`) for 23 helpers: the 22 that are in qol-parity.md
matched it in all 66 comparisons, and the 23rd was UNCAUGHT ALERT, the one missing from it. Its limits: it proves a feature is wired, not that it plays right;
the DS and 3DS cores have flags of their own (`shell.has...`), read the same way; and a feature with no flag
(the HUD, the tabs) is checked by name only. The generator lists those (`--open`).

**Bugs.** The hub's published entries already feed `/known-issues/` live. They get optional tags (feature, device, system, game); the
"What works" page then shows KNOWN ISSUE beside that answer, linked, and it goes when the entry is closed. No deploy either way.
A bug doesn't change a tick by itself. This part is a change in the project hub, not in this repo.

**Releases.** `scripts/support_changes.py 1.7.3` lists what each platform gained in a version (every line with that version, plus the new
game rows): the start of the release notes, their Desktop part and WHAT'S NEW. It leaves out anything removed or blocked.

**The rule** goes in CLAUDE.md beside the manual's ("the same commit updates `support/`"), and into the add-rom, review-pr,
merge-to-dev and release skills.

## Steps

1. **The source and the checks.** Fix the nine rows and the four wrong notes, add Kaizo to README. Write `support/` from qol-parity.md, the flags and
   the manual's lines; the generator, the checks, the DS cores' test; delete qol-parity.md. Nothing visible changes. Anything the
   code can't settle comes to the owner as a list, not a guess.
2. **The page.** "What works", the download cards' links, the manual page, translations. It goes out with a release, as the site does.
3. **Bugs and releases.** The hub's tags, `support_changes.py`, the skills, the public JSON.
4. **One game table.** README's, ROM_FEATURES' and the manual's game lists generated from one file per game family; the old and
   new output compared before the old ones go. Last because every open branch that adds a game edits those tables.
5. **In the app.** INFO's WHAT WORKS HERE, reasons on `N/A` rows.

1 and 2 answer the players' question. 3 keeps it true. 4 and 5 can wait.

## Choices made here (say if you'd rather not)

- One page with two pickers, not a page per platform. Those can be generated later if search traffic calls for them.
- Android is a column like the rest, not "the full version" the others are measured against.
- Linux PCs / Steam Deck and Linux handhelds are two devices: they differ on DS and 3DS.
- "Wired but never tried on a device" is kept in the file for us and not shown to players.
- The site keeps deploying only with a release.
