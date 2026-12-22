# What works where

Which device has which feature and which game has it, in one place, checked against the code. An answer for a player is the weakest of three:

1. does the device play that system (`platforms.toml`: `[device]`),
2. is the feature built there (`features.toml`: `[feature.on]`, by build: one codebase, every device that runs it),
3. does the game have it (its tabs and columns in `games/*.toml`, and `platforms.toml`'s `[[limit]]`s for the games one build
   can't read).

`python3 scripts/gen_support.py` checks them and writes `website/src/data/support.json` (the website's What works page,
`website/README.md`), `docs/manual/what-works.md` (the same in the manual and the app's HELP, in English) and the three lists of
games: README's "Supported games", `docs/ROM_FEATURES.md`'s table and the manual's `supported-games.md`, each between two marker comments.
It also writes the app's copy, `SupportGen.kt`: `Support.kt` answers from it for `INFO > WHAT WORKS HERE` and for the reason under an
`N/A` settings row. A feature's name is an app text too, so a new one needs its eight translations in `TrSupport.kt`. `make gen-check` runs it with
`--check`, so `make test-quick` and CI do too.

| When you... | Change |
| --- | --- |
| add a feature | a `[[feature]]`: its label as the app draws it, one plain line of what it does, its systems, its manual link, how it depends on the game (below), an answer for every build, and the code's `flag` if it has one |
| bring a feature to another build | that build's line: the version it ships in |
| turn one off, or find it half working | `"no"`, or `{ since, state = "part", note = "..." }` with a note a player understands |
| add a settings row or a `NewFeatures` id | name it in its feature's `labels` / `new`, or under `[[not-feature]]` |
| add a game or a version | its block in `games/` (below); its name in the `games` lists of the features it has that aren't a column; if the C cores (`3ds/core/pd_game.c`) don't know it, a `[[limit]]` |
| add a device | a `[device]` with the release it came in (`since`), and its DOWNLOAD card |
| change any `label`, `says`, `note` or name | its text in `website/src/i18n/*.json`: `npm test` in `website/` lists what's missing |

A bug changes nothing here. Published in the project hub with where it happens (`device:windows`, `feature:save-states`, `system:ds`,
`game:unbound`), it's marked beside those answers on the site until it's closed (`website/README.md`'s "What works").

`python3 scripts/support_changes.py 1.7.3` lists what a version brought to each device, its new games and what the old ones gained:
the start of its release notes. `--since v1.7.3-beta.1` lists only what changed since a tag.

How a feature depends on the game, exactly one of:

- `needs = "nothing"`: works in any game. `needs = "companion"`: in every game the companion reads.
- `tab = "Party"`: as that tab does in the game's `[[game.tabs]]`. `column = "EXPAND"`: as its `[[game.features]]` says.
- `others = "varies"` with `games` (have it), `some` (in some versions or languages) and `without` (don't), for what neither table has:
  the manual's own list. The page says "may work, see the manual" for the rest; `"no"` or `"yes"` where the list is complete.

Games go by README's name without the system's bracket, or by a family from `platforms.toml`'s `[families]`.

## Games

A game is one `[[game]]` in the file of its kind (`games/gameboy`, `gba`, `ds`, `3ds`, `gba-hacks`), in the order the lists show them:

```toml
[[game]]
name = "Platinum"            # as README has it, without the system
system = "DS"                # GB, GBC, DS or 3DS; left out for a GBA game
official = true              # left out for a ROM hack
manual = [                   # the manual's line: a sentence, or [name, versions] for the GBA hacks' table
  "Pokémon Platinum: the USA releases (revisions 0 and 1).",
]

  [[game.tabs]]              # a row of README's table: what the companion reads
  versions = "USA rev 0 / 1"
  yes = ["Party", "Bag", "Map", "Dex", "Guide"]
  part = ["Battle"]

  [[game.features]]          # a row of ROM_FEATURES: what it can do
  versions = "USA rev 1"
  yes = ["EXPAND 31", "FLY"] # 31: the note under that table that says more
  no = ["Wild pin"]
  na = ["Bike / surf"]
```

Every tab and every column goes in exactly one of `yes`, `part`, `no` and `na`: a missing one fails the check, so nothing new is
left out by accident. Versions that differ get a row each; the two kinds of row needn't split them the same way. `notes = [80]`
puts a note on the version itself. Two games in one sentence of the manual: the second says `manual_with = "the first"`;
`manual_by_hand = true` is for the official GBA games, whose lines are part of the page. A new column: `COLUMNS` in
`scripts/support_games.py`, an answer for every game, a feature with that `column`, and the website's `src/lib/romFeatures.js`.

`games/blocked.toml` has the games their makers asked us not to read. They're in ROM_FEATURES and the manual's list of them, nowhere else.

After a change to `[[game.tabs]]` the website's `compat.json` is stale too: `UPDATE_SITE_DATA=1 ./gradlew :app:testDebugUnitTest
--tests '*SiteDataExportTest'`.

## Versions

A version is the first *stable* release that has it: something new in `1.7.2-beta.3` is `"1.7.2"`. `"yes"` is for things older
than this table. Notes and `says` follow the manual's writing rules: plain words, no dashes, no Pokémon names.

A flag proves the feature is wired, not that it plays right. `python3 scripts/gen_support.py --open` lists the features no flag
covers and the games nobody has tried on a build yet. A blocked game is named in `games/blocked.toml` only: anywhere else
the check fails.
