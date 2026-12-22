# PokeDaisy website

A static [Astro](https://astro.build) site: the home page and the ROM check. Node 22.23.4+ (`nvm use`).

```sh
npm install
npm run dev      # http://localhost:4321
npm test         # the ROM check's rules (node:test)
npm run build    # -> dist/
npm run cover    # re-renders public/og.png (the social cover) from src/pages/cover.astro with headless Chrome
```

The look: a light, modern page with every border, button and icon in whole pixels and every word in
Pixel Operator, drawn for web text (`scripts/gen_text_fonts.py` in the repo's root: ordinary capitals' height, its own bold, the same at
every size, so text sizes are plain CSS). Sprites (the PokeDaisy daisy-ball mark included) are character grids in `src/lib/pixel.js`, drawn
as SVG by `Pixel.astro`; window frames are pixel 9-slice SVGs (`frameSvg`) used through `.f-<name>` classes.

The PARTY / BATTLE demos (`PartyDemo.astro`, `BattleDemo.astro` on `AppScreen.astro`) redraw the app's own screens in
HTML at its layout and colours (PartyScreen.kt's FireRedPartyPalette, BattleControlsScreen.kt's buttons, BattleInfoScreen.kt's
pills) and play themselves (`src/lib/demo.js`). No game art: a type's emblem stands in for each Pokémon's icon. Their CSS
is scoped under `.app` - global class names like `.bar` once collided with the site's own.

## Languages

The site comes in every language the app's own text does (English, Japanese, Korean, French, German, Italian, Spanish,
Portuguese for Brazil and for Portugal), which covers every language a supported ROM comes in. English lives at
the root (`/compatibility/`), the others under a prefix (`/fr/compatibility/`, `/pt-br/`, `/pt/`): each page's
body is a view in `src/views/`, drawn once per language by `src/pages/` (English) and `src/pages/[lang]/`. The
manual (`/docs/`) and the release notes stay English, but for the few manual pages that have translations
(`docs/manual/translations/<code>/<page>.md`, today the 3DS and Linux install guides): those are drawn at `/<code>/docs/<page>/`
by `src/pages/[lang]/docs/[slug].astro`, link to each other (the page's language row, the picker, hreflang) and are
checked like the manual (`test/docs.test.js`). The docs API and the app's HELP stay English.

Text is looked up by its English, like the app's `tr()`: `const tr = trFor(Astro.url)`, then `tr('ROM CHECK')`, or
`msg('...')` to mark a string kept in a table (`src/lib/gamePages.js`) that's translated where it's drawn. Each
language is `src/i18n/<code>.json` (English -> its own; Portugal's falls back to Brazil's string by string); a
browser script gets its strings already translated in a `data-t` attribute (`src/i18n/fill.js` fills them in).
`npm test` (`test/i18n.test.js`) fails while a language lacks a string, keeps one nothing uses, loses a
`{placeholder}` or a link, or uses a dash. After adding or changing text, `node scripts/i18n-keys.mjs fr` lists
what `fr.json` lacks. Japanese draws with PixelMplus cut to the characters it uses: rerun
`python3 scripts/gen_site_jp_font.py` (fonttools) when the test says a character is missing; Korean draws with Galmuri
the same way (`python3 scripts/gen_site_ko_font.py`).

A visitor's language: the one they picked in the top bar's picker (kept in this browser's `localStorage` as
`pd-lang`, never a cookie), else, on an English page, the first supported one their browser asks for. Base.astro's
`<head>` redirects before anything draws; every page lists its languages as `hreflang` alternates, and so does
the sitemap.

## What works (`/compatibility/`)

Pick a device, a game or both (`src/components/WhatWorks.astro`). The data is `src/data/support.json` (from `support/*.toml`,
`python3 scripts/gen_support.py`, see `support/README.md`), README's games table (`compat.json`) and `docs/ROM_FEATURES.md`:
`src/lib/supportModel.js` makes one small model of them at build time, which the page carries in its language, and
`src/lib/support.js` answers from it in the browser (`test/support.test.js`). The picks are in the address
(`?on=windows&game=unbound`, a game by its slug) and the device is remembered in the browser (`pd-device`).

An answer fits about a screen (the owner's call, 2026-12-20): one window with the features' names by group, side by side, what each
does behind its `i` (`data-tip`: a hover on the name, a tap, or the keyboard; one tip on the body for the whole page), and everything
that isn't there (NOT ON THIS DEVICE YET, MAY WORK, NOT IN THIS GAME) closed until it's opened. A game alone is a line per group with
how many each device has, opened by a tap; on a phone the groups fold too. The long tables under it are closed as well.

What a version newer than the newest release has shows as BETA while a beta covers it, and not at all before that. A device that's
only in the beta (its `since` in `support/platforms.toml`) answers as the beta does. Build it as the real site is, with
`scripts/ci/build_site.sh`: a plain `npm run build` while a beta is out has this tree's games. The table's words are translated like
the rest (`scripts/i18n-keys.mjs` reads them from support.json). The ROM check, the games table's window, the DOWNLOAD cards and the
game pages all link to it.

**Known issues** (`!`): an open bug from the public board (below) that says what it's `about`, the ids of devices, features, systems and
games, gets a mark beside each answer it touches, linked to its card; one about no feature in particular is a line under the answer's
title. `issuesFor` in `src/lib/board.js` has the rules. They come with the build and are read again in the browser, so one closed in the
hub goes without a deploy. An id the page doesn't know marks nothing.

**For programs**: `/api/support/v1/support.json` (`src/lib/supportApi.js`), the same answers worked out: per game and device whether the
companion reads it, and a letter per feature in `features`' order (`answers` in the file says what each means). Fields are only
added; anything else is a v2. The hub offers its ids when a bug is published.

## ROM check

The What works page's ROM check (`src/components/RomCheck.astro`, `/compatibility/#rom-check`) reads a dropped ROM (or the ROM inside a `.zip`) **in the browser** —
nothing is uploaded — and judges it with `src/lib/compat.js`, the same rules as the app's
`CompanionSupport.isSupported`, over `src/data/compat.json`.

`compat.json` is generated from the app's own tables (`TelemetrySampler.SUPPORTED_HACK_SHA1S`,
`otherRetailConfig`, `GameTitles.BY_SHA1`, ...) by `app/src/test/.../SiteDataExportTest.kt`, which fails
while the checked-in file is stale. After adding a game to the app:

```sh
UPDATE_SITE_DATA=1 ./gradlew :app:testDebugUnitTest --tests '*SiteDataExportTest'
```

## A game's details

A tap on a game in the games table (`src/components/Matrix.astro`, on the home page and the ROM check) opens a window
with everything that works in it, version by version: the companion's tabs from `compat.json`, then every column of
`docs/ROM_FEATURES.md`'s first table, read when the site is built (`src/lib/romFeatures.js`; its footnotes are
developers' notes and stay out). `test/romFeatures.test.js` fails when that doc gains a column the site has no label
for, or a game the two tables don't share (Emerald Kaizo is in the doc but not README's Supported games table yet).



Firebase Hosting, project `pokedaisy` → https://pokedaisy.com (`firebase.json`, `.firebaserc`).
`.github/workflows/website.yml` deploys the live site only when an app version is released: publishing a
GitHub release (not a pre-release) builds and deploys `website/` as it is at that release's tag, so the game
table and ROM check always match the APK people can download. Publishing a pre-release (a beta or rc) deploys
the newest release's tag again: the build reads that beta's `compat.json` and `docs/ROM_FEATURES.md` from GitHub
(`src/lib/betaRelease.js`) and lists what it supports on top, tagged BETA, in the games table, the builds list and
the ROM check, each with a window on how to get the beta (`BetaModal.astro`). Once the release is out there's no
beta, and those games are the release's own. Pushes to `main` only test and build. Pull
requests from this repo get a temporary preview channel, linked in a PR comment. To redeploy or roll back,
run the workflow by hand (Actions > Website > Run workflow) with a release tag, e.g. `v1.1.4`. It needs
the repo secret `FIREBASE_SERVICE_ACCOUNT_POKEDAISY`: a service account JSON key with the
*Firebase Hosting Admin*, *API Keys Viewer* and *Cloud Run Viewer* roles.

On GitLab a beta's site goes out from the beta's own checkout, so `scripts/ci/build_site.sh` (run by `publish.sh`) builds it with
the newest release's `compat.json` and `ROM_FEATURES.md`, from its tag: the beta's games get their BETA tag the same way.

By hand (this skips the release rule - deploy from a release tag's checkout): `../scripts/ci/build_site.sh && npx firebase-tools deploy --only hosting` (or `hosting:channel:deploy <name>` for a preview).

**Bandwidth** is what Firebase bills for (2026-11-18 on: ~20 GB a day once 1.6.0's homepage clips went up). So pictures and
clips go out with a day's `Cache-Control` (`firebase.json`), every homepage clip has an AV1 copy the page offers first
(`node scripts/av1-clips.mjs` after replacing one; a clip new to the page goes in its `CLIPS` list and gets
Home.astro's two `<source>`s), clips wait for a tap under Data Saver, and the site is meant to sit behind Cloudflare's
free plan (DNS at Cloudflare, the apex proxied, SSL "Full"). The deploy then clears Cloudflare's cache once the
`website` environment has `CLOUDFLARE_PURGE_TOKEN` (a token with only Zone > Cache Purge) and `CLOUDFLARE_ZONE_ID`.
Keep big files off the site: a PNG written with stored blocks (the 3DS docs shots were 5 MB each) goes through
`python3 scripts/png_deflate.py` (pixels unchanged).

## Analytics

Anonymous visit counts in the project's Google Analytics 4 (Firebase Analytics), all in `src/lib/analytics.js`:
a `page_view` per page, and `download_apk` (`where`, `version`, `platform`: android, linux, windows, 3ds, ios, switch or vita), `rom_check` (`verdict`, `reason`: never the file's
name, code or hash), `kit_download` (`kit`: an official kit's public id, `where`), `feedback_sent` (`kind`, `ok`: nothing typed) and `link_click` (`to`: GitHub, Reddit, Discord,
Ko-fi, Patreon, coffee). Anything else, and any value off each parameter's list, is dropped before sending
(`test/analytics.test.js`). No cookies or stored ids (the language picker's choice is the one thing kept, in `localStorage`, and never sent; every page load is a new visit, so "users" count page loads),
addresses without query or #hash (the ROM check's request link carries a file name and SHA-1 there), the referrer as
its site only. It sends only on pokedaisy.com, and never with Global Privacy Control or Do Not Track.

gtag.js isn't used: it sends nothing when it can't keep its `_ga` cookie, and its cookieless mode (consent denied)
keeps those visits out of the reports. The page sends gtag's own hit (`/g/collect`) with a beacon instead, so no
Google script loads either.

`MEASUREMENT_ID` is the GA4 web stream for `https://pokedaisy.com` (public; empty turns it off). In GA4 Admin: Google signals off, granular location and device data off, Enhanced
measurement off (only the events above), data retention 2 months.

## Game kits

`/kits/` (`src/views/Kits.astro`) lists the official game kits (docs/plans/game-kits.md's "Kit downloads"), the homepage has a
short block linking there, and the ROM check offers a kit's DOWNLOAD when a ROM matches one. At build time the list is
`src/data/kits.json` (`python3 scripts/kits_catalog.py` writes it from `kits/official/`; `make gen-check` fails while it's
stale); in the browser it's replaced by `/api/kits/v1/kits.json`, which the `downloads` function reads from the bucket's
`kits/v1/catalog.json` (written by `scripts/publish_kits.py`), so a kit published between releases shows without a deploy.
Every kit DOWNLOAD is `/dl/kits/<id>-<version>.pdkit`: the same function counts it in `downloadCounts` shards' `kits.<id>.<via>`
(`via`: `site`, or the app's `app` GET / `auto` sync) and redirects to dl.pokedaisy.com/kits/v1/. `/api/downloads/v1/count.json`
carries the sums as `kits` (by id: site / app / auto / total), never in the site's total; the project hub reads them from there.

## Feedback form (no GitHub account)

`/feedback/` (`src/pages/feedback.astro`) lets anyone request a game, report a bug or suggest a feature. The
fields and limits live in one file, `functions/feedback-form.js`, which mirrors
`.github/DISCUSSION_TEMPLATE/*.yml` and `.github/ISSUE_TEMPLATE/bug_report.yml`; `firestore.rules` holds the same limits (`test/feedback.test.js` fails if they
drift). A submission is written straight to Firestore's `feedback` collection (write-only: nobody can read one
back through the API) and the Cloud Function `feedbackToGithub` in `functions/index.js` checks it and stamps it:
`status` `received`, `held` (more than 3 links) or `invalid`, plus `processedAt`, which the project hub's sync reads
new submissions by. Nothing is posted anywhere: the project hub shows them. The optional contact (email / Discord)
stays in Firestore.
The bug form's optional "Bug report code" (`report_code`, `PD-` + 6 of the codes' letters, typed in any case) is the
code from the app's SEND A BUG REPORT (see Bug reports below).

Until 2026-12 the function posted each submission on GitHub (a discussion or an issue) with a personal token. That
went with the old account: never post under a personal account again. If posting comes back, it's a GitHub App with
access to the one repository (`toPost` in `feedback-form.js` still writes the layout). The export keeps its old name
so a deploy replaces the running function in place.

One-time setup (none of it goes through the website workflow, which deploys hosting only):

1. Firebase console > Firestore: create the database if it isn't there yet.
2. Switch the project to the **Blaze** plan (Cloud Functions need it; this traffic stays within the free tier).
3. Deploy the function: `npx firebase-tools deploy --only functions:default` (redo after changing `functions/`).
   Firestore's rules are deployed from the private cloud repo, which puts its own block in at `firestore.rules`'
   `// @cloud-rules` line: after changing this file, bump its `pokedaisy` submodule and deploy the rules from there.

Without the function, submissions still land in Firestore (rules deployed), but the project hub's sync only sees
them on its periodic full read. Test the rules locally with
`npx firebase-tools emulators:exec --only firestore "<script>"` (no project needed).

## Known issues and roadmap

`/known-issues/` and `/roadmap/` show the entries the maintainer publishes from the project hub, read from its public
board (`https://lidor-project-hub.web.app/api/public/v1/pokedaisy/board.json`: public titles, notes and where a bug happens, never names,
descriptions or contacts). `src/lib/board.js` places them (by each entry's `page` and `column`; bugs on the known issues
and features, games and requests on the roadmap when a board has no such fields) and draws them; the build fetches the
board for the static pages and each page fetches it again in the browser, redrawing when it changed, so a publish shows
up without a rebuild. A failed fetch or the board turned off (404) is the empty state, never a failed build. The
feedback form's bug report lists the known issues its text matches (`matchIssues`).

To look at the pages with entries, build or run the dev server from the fixture (every type and column, invented
entries; `node test/fixtures/make-board.mjs` writes it again):

```
PD_BOARD_FIXTURE=test/fixtures/board.json npm run dev
```

## Game requests

`/game-requests/` (every language) ranks the games players asked PokeDaisy to support, with an UPVOTE that needs no
account (docs/plans/game-requests.md has the design). Each game is a Firestore document, `gameRequests/<id>`:
`{ name, system (gba / gb / nds / 3ds / pc / other), counts: { votes, form, discord, github, gitlab, reddit },
plannedIn, links: { game, kit, page }, hidden }`. Every platform's count is kept apart and the page shows their sum;
a platform is added in `functions/game-requests.js`' `PLATFORMS` and `src/lib/gameRequests.js`' `PLATFORM_LABELS`.

- `GET /api/game-requests/v1/list.json` and `POST /api/game-requests/v1/vote` (`{ game, device, undo? }`) are Hosting
  rewrites to the `gameRequests` function (`functions/index.js`, pure parts in `functions/game-requests.js`,
  `test/game-requests.test.js`). Only it changes `counts.votes`.
- A vote: one per device (the page's random id in localStorage `pd-voter`, stored as its SHA-256 in
  `gameRequestVotes`), at most `PER_IP_PER_GAME` (3) per address and game and `PER_HOUR` (30) an hour per address
  (`gameRequestIpVotes` / `gameRequestLimits`, keyed by an HMAC of the address under the `VOTE_SALT` secret: never the
  address). Address markers go after 30 days, hour counters after 2 (`gameRequestsCleanup`, daily). Someone who clears
  their browser and changes address can vote again: it stops casual repeat votes, not a determined bot.
- A game linked to a supported title (`links.game`, a title in this build's `compat.json` or the newest beta's) or an
  official kit (`links.kit`, checked against the live catalog) leaves the ranking for NOW SUPPORTED and stops taking
  votes; `plannedIn` shows as PLANNED FOR v<x>, then SUPPORTED IN v<x>. `links.page` links a game page (`/g/<slug>/`).
- Blocked games (the app's `BlockedGames.kt` titles) are refused by the script and left off the page.
- The build reads the live list for the static page (any failure: an empty list), the browser reads it again. Look at
  the page with invented games: `PD_GAME_REQUESTS_FIXTURE=test/fixtures/game-requests.json npm run dev`.

The owner sets everything but the votes with `node scripts/game-requests.mjs` (as themselves: gcloud application
default credentials, firebase-admin from `functions/`, `npm ci --prefix functions` once): `list`, `add "<name>" --system
gba`, `set <id> --discord 40 --github +2 --planned 1.7.2`, `link <id> --game "<title>" | --kit <id> | --page <slug>`,
`sync [--write]` (links games whose name is a supported title or a kit), `import <file.json> [--write]`, `hide` /
`show`, `merge <from> <into>`. The hub's numbers come in by hand: Claude reads the project hub (the form's game
requests by game, Discord / GitHub / GitLab / Reddit threads and their upvotes), writes an import file, shows it, and
imports it on the owner's OK.

Deploying it (with a release): `firebase functions:secrets:set VOTE_SALT` once (a long random value; changing it lets
every address vote again), then `firebase deploy --only functions:default` and the site. The explicit closed rules for
its collections in `firestore.rules` change nothing (the catch-all already closes them): the cloud repo picks them up
with its next rules deploy.

## Bug reports

The app's SEND A BUG REPORT (docs/plans/bug-reports.md, phase 2) zips its logs and sends them here; the player gets a
short code to paste in Discord or the feedback form's "Bug report code" field. The pure parts are
`functions/bug-reports.js` (tested by `test/bug-reports.test.js`), the handlers `bugReports` and `bugReportsCleanup`
in `functions/index.js`.

**Endpoint**: `POST https://pokedaisy.com/api/bug-reports/v1` (a Hosting rewrite in `firebase.json`, with and without
the trailing slash, to the 2nd-gen HTTPS function `bugReports`, us-central1, at most 5 instances). Only POST; OPTIONS
answers 204, anything else 405.

- Body: the zip itself (`Content-Type: application/zip`), read from `req.rawBody`: at most 2 MiB (2,097,152 bytes),
  starting with `PK\x03\x04`. The zip is stored as bytes and never opened on the server.
- Header `X-PokeDaisy-Meta`: base64url (padding optional) of a UTF-8 JSON object, at most 2048 bytes decoded. Kept:
  `v` (must be 1), `platform` (`android` / `linux` / `windows` / `ios` / `3ds`) and `kind` (`picture` / `sound` /
  `controls` / `crash` / `save` / `other`), all three required; `build` when it's a whole number; the strings `app`,
  `device`, `os`, `game`, `core`, each with control and format characters taken out, trimmed and cut to 80 characters.
  Unknown keys are dropped.
- Answers (all `Cache-Control: no-store`): `201 {"code":"PD-XXXXXX"}`; errors as `{"error": ...}`: 400 `bad_request`
  (bad or missing meta, not a zip, empty), 413 `too_large`, 429 `rate_limited`, 405 `method_not_allowed`, 503
  `unavailable` (Firestore or Storage failed).
- The code: `PD-` + 6 of `23456789ABCDEFGHJKLMNPQRSTUVWXYZ` (crypto random), made on the server; Firestore's
  `create()` of its document refuses one already taken, so up to 5 are tried.

**What's kept**: the zip in the project's default bucket as `bug-reports/<CODE>.zip` (`application/zip`, no public
access) and `bugReports/<CODE>` in Firestore: `{ code, createdAt, size, status: 'new', v, platform, kind, build?, app?,
device?, os?, game?, core? }`. Never the sender's address: the limits (5 an hour, 20 a day per address, UTC hours and
days, in a transaction) are counted in `bugReportLimits/<id>`, the id the first 32 hex digits of sha256(address + a
fixed pepper), the address Cloudflare's `cf-connecting-ip`, else `x-forwarded-for`'s first entry, else the request's.
Those headers can be set by anyone who reaches Firebase Hosting without Cloudflare, so the limit slows a casual
flood, no more (the 5 instances and the 2 MiB cap bound the rest). `firestore.rules` gives clients neither collection
(`allow read, write: if false`). **Storage's rules are the cloud repo's** (it deploys Firestore's and Storage's rules,
never this repo): they must keep `bug-reports/` closed to every client; only the function (as admin) and the developer
read them.

**Cleanup**: `bugReportsCleanup` runs every day at 04:30 UTC: reports older than 90 days go (document and zip, and any
zip under `bug-reports/` older than that without one), and limit documents not written for 2 days.

**Reading one**: `python3 scripts/bug_report.py PD-7KQ3MX` downloads the zip with your own `gcloud storage cp` login
(an account that can read the bucket; nothing is stored in the repo), unpacks it into `~/bug-reports/PD-7KQ3MX/`
(`--out DIR` for another folder; entries with absolute paths or `..` are refused) and prints report.txt, every
watchdog (` !! `) line, the newest log's last 30 frame-path and 10 `fps=` lines, and the files. The bucket comes from
`POKEDAISY_BUG_BUCKET`, else `BUCKET=<name>` in `~/.config/pokedaisy/bug-reports.env` (the default bucket's name, as
the Firebase console's Storage page shows it). `--file report.zip` summarises a zip a player shared with SHARE LOG.
Its tests: `python3 scripts/test_bug_report.py`.

**Deploying** (the owner, from `website/`): `npx firebase-tools deploy --only functions:default` (Cloud Scheduler is
turned on for the project by the first deploy of the cleanup) and hosting for the rewrite, with an app release like
the rest of the site (or `--only hosting`). Then check one POST through `pokedaisy.com` answers 201 rather than a
redirect. Firestore's rules go out from the cloud repo as always.

## The cloud's pages

CLOUD SYNC's web pages (sign-in for a device, players' saves, the admin page), its Cloud Functions and its Firestore /
Storage rules are in a private repo and served from `cloud.pokedaisy.com`, a hosting site of the same Firebase project
(`firebase.json` here names this site, `pokedaisy`, and redirects `/cloud/`, `/link/` and `/admin/cloud/` there, the
`#hash` kept). Deploys from here are `--only hosting,functions:default`: never Firestore's rules or the `cloud` codebase.
