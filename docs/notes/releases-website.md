# CI, releases, website, feedback, answering players, crash and bug reports, WHAT'S NEW

**Crash reports** (`CrashReports.kt`, Firebase Crashlytics + -ndk): opt-in, off by default (manifest
`firebase_crashlytics_collection_enabled=false`); on via Settings > CRASH REPORTS or the Library's one-time ask
(`CrashReports.shouldAsk`: third app open - `PokeDaisyApp` counts process starts - and 48 h after
`firstInstallTime`; shown once ever, `Prefs.crashReportsAsked`). The Firebase plugins apply only when
`app/google-services.json` exists (gitignored - public repo; the release workflow writes it from a secret), so
forks / PR builds have `BuildConfig.CRASHLYTICS = false` and no row or ask. ui-preview stubs `CrashReports`.

**Bug reports** (SETTINGS > SEND A BUG REPORT on both screens, NEW tag `BUG_REPORTS`; docs/plans/bug-reports.md, 2026-11-29):
`Diagnostics.kt` streams this process's own log (`logcat --pid`, so native / melonDS / mGBA lines and crash stacks too) into
`files/logs/<session>/app.log` (rotated, newest 6 sessions), and writes `pokedaisy/diag` lines: the session's device / displays
/ GPU, each game's start and its settings, every setting change. `BugReports.kt` zips report.txt / report.json / the logs,
redacted line by line at that moment (`diag/LogRedactor`: folders, emails, secrets; never saves, sign-ins, game RAM or ROM
bytes), POSTs it to `https://pokedaisy.com/api/bug-reports/v1/` (`website/functions/bug-reports.js`, kept 90 days) for a
`PD-XXXXXX` code, or SHARE FILE's share sheet; `scripts/bug_report.py <code>` reads one. EmulatorEngine logs a `frames` line
beside the `fps=` one (where each window's frames went between the core and the screen) and `PictureWatch` writes a `!!`
dump when the picture stops following a running game (the DS white screen's shape). New diagnostics: log them with tag
`pokedaisy/diag` and keep anything private out of the line. The desktop hosts' (`linux/bug_report.c`) go out from the session after a crash, so
their game is the crashed session's, read from its `app.log`'s `[bug] game:` line (`pd_bug_game_from_log`): `crashed in` in
report.txt and the meta's `game`; before that every desktop crash report said `(none this session)`.

**A log's last seconds** (2026-12-28): `logcat -f` writes a few KB at a time, so a killed or closed app's app.log ends early, often mid-line
(32 of 79 in one batch): never read its end as the moment of a freeze. The next start reads them back by the old process id into
`tail.log` (`Diagnostics.recoverTail`, `BugReportLogs.missingTail`); older versions' reports have none.

**DETAILED LOG** (under it on both screens, NEW tag; 2026-12-17, `companion/DetailedLog.kt`, `Prefs.detailedLog`: on by itself in a beta / rc /
debug build, off in a full version, until the player picks) adds `pokedaisy/trail` lines (`diag/Trail.kt`): tabs, pages, lists, questions, hotkeys, quick
menu, messages over the game, the activities' comings and goings, what the companion reads when it changes, and the errors the app catches
and goes on from. Those come from each package's own `runCatching` (`HiddenErrors.kt` in `com.pokedaisy.app` (app/), `companion` and
`companion.data`: a package's function wins over Kotlin's), so a swallowed error there needs no line of its own; another package's `runCatching` is
Kotlin's and says nothing. A new screen or action a bug could start from: `Trail.note { }`, never once a frame, never a player's own words.

**CI / releases** (docs/RELEASING.md; on GitLab since 2026-11-26, gitlab.com/pokedaisy/pokedaisy, the GitHub account
suspended): `.gitlab-ci.yml` runs every job on the owner's Mac, on two **protected** runners (`pokedaisy-mac`, the shell
executor: Android, ui-preview, iOS, the ROM tests, releases; `pokedaisy-docker`: Linux / Windows / 3DS in x86_64 images),
each refusing all but the owner's jobs on protected refs (`scripts/gitlab_runner_check.sh` as its pre_build_script). Full CI on
`ci/*` and tags (push a branch to `ci/<name>` to test it), only the fast checks on `main` (the tag runs everything), the
quick suite on `dev` (the owner's call, 2026-12-16: a few minutes - the generators' checks, `make test-quick`'s tests, the desktop app and its
GB / GBA / DS cores by `scripts/ci/dev_native.sh`; never put a platform build back on `dev`), no nightly (the owner's call), no merge request pipelines. A `v<versionName>` tag from `make release` builds
everything into the draft (`stage-files`' artifacts) and waits for the manual **PUBLISH** job (`scripts/ci/publish.sh`: R2,
the website, the GitLab release linking to dl.pokedaisy.com); the files stay on the website, never GitLab. Job steps live in
`scripts/ci/*.sh` (runnable by hand). No secret is stored in GitLab: the release key, `google-services.json`, build secrets
(`~/.config/pokedaisy/release/`), wrangler / firebase logins and Cloudflare's token are the Mac's, the key's certificate
pinned in `scripts/ci/android_release.sh`. Collaborators get the Developer role: `main`, `dev`, `ci/*` push / merge by
Maintainers only, every tag created by Maintainers only, shared runners off (`scripts/gitlab_setup.sh`, which the owner
runs with their own token). Never put a secret in a GitLab CI/CD variable, and never give a runner unprotected refs.
The old `.github/` workflows (and RELEASING.md's GitHub sections) are kept for if the account comes back; nothing runs them.

**Releases live on the website since 2026-11-26** (the GitHub account was suspended): notes in `website/src/data/releases.json`,
files in Cloudflare R2 (`pokedaisy-downloads` on dl.pokedaisy.com, listed by `src/data/release-files.json`, uploaded by
`website/scripts/release-files.mjs` from the gitignored `website/release-files/<tag>/`), the app's updater on `/api/releases/v1/releases.json` (GitHub's JSON shape,
`AppUpdater.RELEASES_API`), every download through the counter `/dl/<tag>/<file>` (`functions/downloads.js`, Firestore
`downloadCounts`, shown on top of releases.json's `downloadsOnGitHub`), nothing on the site links to GitHub (`/contact/`,
`/docs/legal/`, `/dmca` instead); docs/RELEASING.md's note at the top has the steps.

**Website** (`website/`, Astro, static, Node 22.23.4+): its ROM check (`src/lib/compat.js`) runs
`isSupported`'s rules in the browser over that JSON - the ROM is never uploaded; keep the two in step.
Deployed to Firebase Hosting (`pokedaisy.com`) by `.github/workflows/website.yml` **only with an app release**
(the user's rule: the site never lists games the downloadable APK can't run, except the newest beta's, tagged BETA with how
to get it - the user's call, 2026-11-22: `src/lib/beta.js` / `betaRelease.js`, read from the beta's tag on GitHub at build
time): a published, non-pre-release release deploys its tag's `website/`, a published pre-release the newest release's again; pushes to main only build + test; a manual run takes a release tag (redeploy / roll
back). A site-only fix therefore waits for the next release (or a manual run of the current tag after moving it); the checker's ASK FOR SUPPORT opens the feedback form, prefilled through its #hash.
The site's game matrix is README's Supported games table; a row of all "—" means detected but no companion yet,
so the export lists it under `inProgress` - off the matrix, and "in progress" in the ROM check (none since R.O.W.E.
got its companion, 2026-10-09).
The site's drawn demos and art never use real Pokémon / move / item names or the games' art (the user's rule). Real
screenshots and clips of the app on real games are allowed on the homepage, the game pages and the README (2026-11-15,
the user's call: `website/public/media/`, taken on the Thor, every picture noted as the real app with the owners named; no title
screens, box art or ROM file names; Ghost Grey never shown). The manual stays invented. The homepage's DOWNLOAD cards
(`src/lib/downloads.js`, `Downloads.astro`) list each platform's release files by name: a new file name in docs/RELEASING.md
goes there and in README's "Download and install" too.

**Website languages** (2026-11-07, website/README.md's "Languages"): the app's nine (EN / JA / KO / FR / DE / IT / ES / pt-BR / pt-PT; not its Chinese yet),
English at the root, the rest under `/<code>/` (`src/views/` drawn by `src/pages/` and `src/pages/[lang]/`); the manual and
release notes stay English, but for pages translated in all eight (`docs/manual/translations/<code>/`, `/<code>/docs/<page>/`: the 3DS and
Linux install guides, `3ds.md` / `linux-install.md`, whose GitHub copies `3ds/INSTALL*.md` / `linux/INSTALL*.md` are made from them by
`website/scripts/install-guides.mjs`: its `GUIDES` list). Site text goes through `tr()` / `msg()` with its eight translations in `src/i18n/<code>.json`
(same writing rules: no dashes), else `test/i18n.test.js` fails; Japanese needs `website/scripts/gen_site_jp_font.py` for a
new character, Korean `website/scripts/gen_site_ko_font.py` for a new syllable. The picker's choice is `localStorage` `pd-lang`, else the browser's language (on English pages only).

**Website analytics** (`website/src/lib/analytics.js`, website/README.md's "Analytics"): anonymous GA4 counts, no cookies, a fixed
event list checked per value, live site only. gtag.js sends nothing without its cookie, so the page posts gtag's own hit itself;
`MEASUREMENT_ID` empty turns it off. A new tracked action goes on `EVENTS` with its allowed values (and the README's list).

**Feedback without GitHub** (`website/src/pages/feedback.astro`, `/feedback/`): game request / bug / idea, written
to Firestore `feedback` (write-only, `firestore.rules`) and posted on GitHub by `website/functions/index.js` (game requests /
ideas as discussions in the `game-requests` / `ideas` categories via GraphQL, bugs as issues)
(2nd-gen Firestore trigger, secret `GITHUB_TOKEN`, Blaze plan; setup in website/README.md). One definition,
`functions/feedback-form.js`, feeds the page, the function and the post layout (mirrors .github/DISCUSSION_TEMPLATE and
bug_report.yml); change it with the rules (`test/feedback.test.js` checks they agree). The contact never reaches the post.
The site's REPORT A BUG / REQUEST A GAME / SUGGEST A FEATURE go there (it links on to GitHub).

**GitHub layout (2026-10-18)**: Issues are for bugs (and accepted work); game requests and ideas are Discussions
(Game requests / Ideas, open-ended, upvoted). Labels: type `bug` / `game request` / `feature request` / `question`, topic
(`companion`, `display / expand`, ...), status `fixed in next release` / `needs info` / `planned`. `rom_request.yml` stays
only for older apps' ASK FOR SUPPORT; its issues get converted to Game requests. Astro needs Node 22.23.4+ (this Mac's
default 22.1 can't build it: use `~/.nvm/versions/node/v22.23.5/bin`).

**Answering GitHub issues** (the user's rules, gathered from every issue batch so far):

- **Draft first, post after.** Show the user every reply (in a batch: all of them at once, issue by issue) and post
  only after a clear OK. Then post, add the label, and close if they say so ("post and close" is the usual).

- **Short and plain.** Two or three sentences: thanks, what the player will see, when. No causes, internals, file
  names, emulator terms, measurements or a list of what was changed. The reporter wants to know it's handled, not how.

- **Future tense until it ships.** A fix that isn't released yet must never read as if it's out: "will show under GBC
  starting with v1.3.1", never "now shows under GBC" or "is fixed".

- **Name the next version** ("v1.3.1": `versionName` in `app/build.gradle.kts` once it's bumped; ask if it isn't).

- **No follow-up promises.** Never "I'll post here when it's out": the user doesn't go back to closed issues. No
  closing line about where releases are posted either (the user's call, 2026-12-15): name the version and stop.

- **Their words, their game names.** Call a game what the reporter called it (no added "Pokemon"); thank anyone who
  added useful details in the thread by @name.

- **No "é", ever.** Pokemon, PokeDaisy, Pokedex, Poke Ball: anything with "Poke" in it is written without the accent in
  every reply (issues, discussions, PRs), whatever the app's own UI says.

- **Not fixed yet?** Ask for exactly what's needed, as a short numbered list, and leave it open (`needs info`).
- Labels: `fixed in next release` on a fixed one. Game requests and ideas go to Discussions (above); exact duplicates
  are closed pointing at the original.

**Support window + WHAT'S NEW (2026-10-27)**: the Library asks for support once (`SupportAsk`, `ui/SupportWindow.kt`): after 5 h of
play (`Prefs.playMillis`, counted by PokeDaisyActivity's play clock while a game runs in front, not asleep), REMIND ME LATER (or
BACK) +5 h, NO THANKS or a site (BUY ME A COFFEE / PATREON / KO-FI, the website's links) ends it; never on WHAT'S NEW's visit or
over an update offer / setup. The user's calls: no play time shown (it read as tracking), no line under the site names, no
scrolling on any screen (a short paragraph and COFFEE on the RG DS). WHAT'S NEW: the flower, the version as a red pill, NEW /
FIXES bands, daisy bullets, and every line leads with its feature and a colon, drawn red (`WhatsNewTest` checks the lead-in).


**The support window outside Android (2026-12-26)**: iOS runs the app's own (`LibraryIntroModals`, `PlayClock`). The C hosts (computers, Linux handhelds,
Switch, 3DS, Vita) have a copy with the same rules: `3ds/core/pd_support.c` (hours, ten-hour gap, play clock), `pd_support_draw.c`, and the codes
to scan in `pd_support_qr_gen.c`. `3ds/tools/gen_support_qr.py --check` (gen-check) fails when the hours or the sites differ from `SupportAsk.kt`:
change them there, copy them to `pd_support.c`, run the script. The answers are in `support.txt` in the data folder (`linux/support_ask.c`, consoles
`3ds/host/pd_support_file.c`). It opens over the plain list only, never over a page, a notice or a picker; with no `openUrl` a site shows its code.