# The user manual, the support table, NEW tags, feature tips

## The user manual (`docs/manual/`): keep it current

**Every change a player can notice updates the manual in the same change**: a new feature, setting, tab,
button or supported game, a changed default, a renamed label, a removed option (if unsure, it counts). The
manual is Markdown in `docs/manual/` (`README.md` there has the format and the writing rules) and the *only*
place it's written: the website renders it as `/docs/` (static pages, for search engines) and as the docs
API `/api/docs/v1/docs.json` (`website/src/lib/docs.js`), which the app's HELP reader (`DocsApi.kt`,
`companion/ui/DocsScreen.kt`: top-screen Settings > HELP, the library's `?`, companion SETTINGS > HELP)
fetches and keeps for offline reading. Both deploy with an app release, like the rest of the site.
Writing rules (the user's): human and plain, second person, **no em / en dashes** (nor a spaced hyphen for
one), **no real Pokémon / move / item names** in text or pictures (the invented creatures EMBERPUP & co. in
`website/src/lib/creatures.js` stand in, also on the homepage demos). Reading text is Atkinson Hyperlegible
(`readingFontFamily`), headings and labels stay pixel. Screenshots: `make docs-shots` (ui-preview's
`docsShots`, `ui-preview/src/render/DocsShots.kt`: the real screens over an invented save, no ROM art; add a
`Shot` there for a new screen). `make docs-check` / CI's Docs job fails on a page that won't parse, a broken
link or image, a dash, or a `SETTING_KEYWORDS` label no page names in backticks (so a new settings row needs
its keywords *and* its docs). Search is one engine in two languages, `website/src/lib/docsearch.js` and
`DocsSearch.kt`, kept in step by `website/test/docsearch-cases.json` (`docsearch.test.js`, `DocsSearchTest`,
ui-preview's `docsSearchCheck`); words people search for go in `docs/manual/synonyms.yml` or a page's
`keywords`. A block type the Markdown gains must be drawn by `DocBlocks.astro` *and* `DocsScreen.kt`.

## What works where (`support/`): keep it current

**Every feature that starts or stops working on a device changes its answer in `support/features.toml` in the same commit**
(2026-12-20, docs/plans/feature-support.md): a new feature gets a `[[feature]]` with an answer for every build, one brought to another
host gets that build's version, a game the C cores can't read gets a `[[limit]]` in `platforms.toml`. `scripts/gen_support.py`
checks them against the code (iOS's overrides, `host.*Supported`, the DS cores' `shell.has*`, SETTINGS' rows, `NewFeatures`,
`support/games/`) and writes `website/src/data/support.json` (the site's What works page, `/compatibility/`: pick a device, a game or both;
`website/README.md`'s "What works") and the manual's `what-works.md`, the lists of games (README, ROM_FEATURES, the manual: from `support/games/`) and the app's
`SupportGen.kt` (INFO > WHAT WORKS HERE and the reason under an N/A row: `Support.kt`, `withReasons`; `support.test.js` checks it against the website), never by hand; `make gen-check` fails on a wrong or missing answer and says which line.
Each feature also says how it depends on the game (`needs` / `tab` / `column`, or its own `games` / `some` / `without` lists with `others`),
so a game that gains one of the listed ones goes on its list. A new or changed line of it is site text: its eight translations in
`website/src/i18n/`, and a feature's name in the app's `TrSupport.kt` too. `support/README.md` has the format. Read it, not the manual, to learn what a host has; a blocked game never goes in it.
`scripts/support_changes.py <version>` lists what a release changed (the start of its notes), `/api/support/v1/support.json` is the same table for
programs, and a bug published in the hub with where it happens (`public_about`) is marked beside its answers until it's closed.

## NEW tags on new features

**Every new player-facing feature gets a NEW tag** (the user's rule, from the HUD on): its settings row on both screens
carries `labelBadge = NewFeatures.badge(NewFeatures.<ID>)` (green, like the Library's NEW), and its id goes into
`NewFeatures.ALL` (`companion/NewFeatures.kt`). The tag shows for 7 days from the first launch of a build that has the
feature (dated at app start, `Prefs.newFeatureSince`), then goes by itself.

## Feature tips (APP > TIPS, ON)

A TIP card (the PokeDaisy flower, NO THANKS / TRY IT, a bar that runs out = later) introduces a feature the player hasn't
found (the user's picks, 2026-10-21): ZOOM / look-around, EXPAND, QUICK MENU, HUD taps, PC, AUTO-RUN, WILD ENCOUNTERS,
REUSABLE TMS, FLY, and the DS triggers (2026-11-03: `TipId.DS_TRIGGERS`, `early`: its moment - a DS game on one screen - skips the half
hour and the gap, `EARLY_SETTLE` into a session) (`TipId`, `companion/FeatureTips.kt`; card + texts `companion/ui/FeatureTip.kt`). `TipScheduler`'s rules
(`TipSchedulerTest`): 30 min of field play first, **at least 5 min of play between two cards** (the user's rule: never one
after the other), only on a calm field (no battle, menu, text, HUD panel, QUICK MENU or companion window), a moment's tip
first (`FeatureTips.moment`: B held while walking, 3 wild battles in 3 min, a TM used up, the game's region map closed),
never for a feature the player used (`FeatureTips.used`, called where each feature runs) or turned down; an ignored one
comes back once, an hour later. Two screens: the card is on the companion (`CompanionSettings.showsTips`); one screen: top
centre of the HUD's view. `PokeDaisyActivity.tickTips` / `tipAvailable` / `tryTip`. A new tip: a `TipId`, its text, where
it's used, its availability and its TRY IT, the manual's TIPS section.
