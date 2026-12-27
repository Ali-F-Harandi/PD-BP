# Testing and releasing

**Since 2026-11-26 CI and releases run on GitLab** (`gitlab.com/pokedaisy/pokedaisy`, `.gitlab-ci.yml`): the GitHub
account was suspended, and Codeberg's terms don't take projects written mostly with AI tools. The files are hosted on
the website (Cloudflare R2 behind dl.pokedaisy.com) and the app's updater reads the website's list, so GitLab holds the
code, runs the pipelines and keeps a release entry that links to the files. The `.github/` workflows and the GitHub
sections further down are kept for if the account comes back; nothing runs them now.

| Pipeline | Runs on | What it does |
| --- | --- | --- |
| **Fast checks** | every push to `main` (and everywhere CI runs) | translations, game data and every generator's check, the core's C API, the manual and the website (tests + build): a few minutes. `main` gets only these (the owner's call, 2026-11-26): it's merged into just before a release, and the tag runs everything |
| **CI** | every push to `ci/<name>` (push a branch there to test it before merging), every `v*` tag, a run started from GitLab's Pipelines page | the fast checks, all JVM unit tests, the debug APK, ui-preview's `stress` / docs search / keyed state, the iPad builds (advisory), and every platform below |
| **dev's quick suite** | every push to `dev` | a few minutes on the Mac (the owner's call, 2026-12-16: the platform builds had grown to an hour and a half): every generator's check, the app's quick unit tests (`make test-quick`'s) and the desktop app with its GB / GBA / DS cores, built and tested natively (`scripts/ci/dev_native.sh`, about a minute) |
| **Platforms** | with CI and a release only, not on `dev`: before a beta, push `dev` to a `ci/` branch or start a run from the Pipelines page, so a break only one platform has (Windows, the Switch) shows before the tag | the Linux x86_64 and AArch64 zips (TrimUI toolchain, QEMU tests), the libretro cores, Windows, 3DS (`.3dsx`, CIA), the Switch's `pokedaisy.nro` and its Linux twin's test (`linux-static-core`), the co-op relay's tests, the DS-on-Linux experiment (advisory) |
| **Release** | a `v<versionName>` tag on `main` | checks the tag (on main, = versionName, its notes and the site's latest links in), the ROM-backed tests, the signed APK (arm64 + 32-bit ARM, the key's certificate checked, symbols to Crashlytics), every platform's files, the iOS IPA + AltStore `source.json`, and the source archive, gathered into the **draft**: `stage-files`' artifacts. **PUBLISH** (a manual job, yours) puts it out |

There's no nightly pipeline (the owner's call, 2026-11-26), and merge requests get none of their own: a collaborator's
branch isn't protected, so no runner takes it (see "The runners"). Look at their change, then merge it, or push it to
`ci/<name>` first to run CI on it. `make check` runs the CI's checks locally; for the everyday loop, `make test-quick`
(about a minute) runs the unit tests without the Paparazzi renders and `BestEffortTest`, its forks side by side;
`make test-quick T='*MoneyTest'` runs one class.

## Day to day: releasing a version

```bash
git checkout main && git pull
make bump V=1.2.0          # versionName 1.2.0, versionCode + 1, linux/pd_version.h (what Windows / Linux / Switch show)
# + the version's WHAT'S NEW in app/.../companion/WhatsNew.kt (a few lines; WhatsNewTest fails without them)
# + its notes at the top of website/src/data/releases.json ("prerelease": true for a beta), with a "## Desktop" part
#   when Linux / Windows / Switch files ship (what reached the desktop this version), and for a release
#   website/firebase.json's /downloads/latest/ and /releases/latest redirects moved to v1.2.0
git commit -am "Version 1.2.0" && git push
make release               # tags v1.2.0 on main and pushes the tag (SWITCH=0: a release without the Switch build)
```

Then follow the tag's pipeline on GitLab (**Build > Pipelines**). Everything runs on your Mac, so it takes the Mac for
a while (about an hour: CI, the ROM tests, every platform). When it's green, the release is a **draft**: the
`stage-files` job's artifacts (**Browse**) hold `website/release-files/v1.2.0/` with every file
(`PokeDaisy-1.2.0.apk`, since 1.7.0 the 3DS games' core it downloads, `libpk_n3ds-arm64-<hash>.so.gz`, which must sit beside
it under this exact tag and name or no 3DS game starts, since 1.7.2 the second 3DS core, `libpk_n3ds_rf-arm64-<hash>.so.gz`, the same way, the six Linux zips, the Windows zip, the 3DS app, CIA and QR code, the Switch's `pokedaisy.nro` (left out by `make release SWITCH=0`: the tag goes up
with `-o ci.variable="SHIP_SWITCH=false"`, so the `switch` job doesn't run and `stage_files.sh` skips it; the site's
SWITCH card keeps the newest release that has one), the PS Vita's `pokedaisy.vpk` (a preview: when its job fails the release goes without it, so check it's there), the source archive, the iOS IPA and AltStore `source.json`) and the `release-files.json` that lists them. Nothing is public yet. Look at them,
then press **PUBLISH** (the `publish` job's play button). It:

1. uploads the files to the R2 bucket `pokedaisy-downloads` (dl.pokedaisy.com, through the Mac's `wrangler` login),
2. tests, builds and deploys the website from the tag (the Mac's `firebase` login: hosting and the download counter),
3. clears Cloudflare's cache (`~/.config/pokedaisy/cloudflare.env`: `CF_TOKEN` / `CF_ZONE`),
4. makes the GitLab release: the notes from `releases.json`, each file a link to `pokedaisy.com/dl/<tag>/<file>`.

The in-app updater offers the version on the next library open (it reads `pokedaisy.com/api/releases/v1/releases.json`).
**Then commit `website/src/data/release-files.json` to main** (the publish job's artifact, or run
`node scripts/release-files.mjs v1.2.0` over the same files): the site lists a release's files from it, so the next
deploy would show this one without them.

- A version with a suffix (`1.2.0-beta.1`, `1.2.0-rc.1`) is a **pre-release**: the updater offers it only with
  Settings > BETA UPDATES on, its page says BETA, and `/downloads/latest/source.json` stays on the newest stable
  release (the beta's IPA goes only to the beta AltStore source, `/downloads/beta/source.json`, which every publish replaces). See "Betas and release candidates".
- If a job fails, nothing is published. Fix it on `main`, delete the tag (`git push --delete origin v1.2.0 && git tag -d
  v1.2.0`), and run `make release` again (a pipeline reads `.gitlab-ci.yml` from the tagged commit). A platform job can
  also just be retried from the pipeline page when the failure wasn't the code's.
- R2's files are uploaded `immutable` and every release gets new paths: a broken file isn't swapped, it's followed by
  a new version.
- Without GitLab (the runners down, GitLab down): the same steps by hand, below ("By hand").

### By hand

> [!NOTE]
> The pipeline's jobs are scripts you can run yourself (`scripts/ci/*.sh`): `android_release.sh` (or `make
> release-apk symbols`), Linux / Windows / 3DS / Switch in Docker (the release skill's recipes, or the scripts in the images
> `.gitlab-ci.yml` names), `source_archive.sh`, `stage_files.sh v<x.y.z>`, then `publish.sh v<x.y.z>` (from the repo,
> without `CI_JOB_TOKEN` its last step, the GitLab release, fails: make that one on GitLab's **Deploy > Releases**).
> What the files and pages are:
> 1. Every file sits in `website/release-files/v<x.y.z>/` (gitignored, never committed): the APK, the Linux,
>    PortMaster, NXRedux and libretro zips, the Windows zip, `pokedaisy.nro` (the Switch: `make switch`, which runs
>    `scripts/ci/switch.sh` in the job's devkitA64 image, the legal rules' link check included), `pokedaisy.vpk` (the PS Vita: `make vita`, `scripts/ci/vita.sh`), `pokedaisy.3dsx`, `pokedaisy.cia` and its QR code
>    (`qrencode -s 8 -m 3 -o pokedaisy-cia-qr.png http://dl.pokedaisy.com/v<x.y.z>/pokedaisy.cia`: plain http, since the 3DS can't check Cloudflare's ECDSA certificate), and the source
>    archive `pokedaisy-<x.y.z>-source.tar.gz` (the tracked files, submodules listed in its `SUBMODULES.txt`). **After the last file,
>    sign the update list: `python3 scripts/sign_update.py v<x.y.z>`** (the owner's key, on this Mac only, never in CI; `publish.sh`
>    stops without it once `3ds/core/pd_update_keys.h` has a key; a file changed afterwards means signing again). Then
>    `cd website && node scripts/release-files.mjs v<x.y.z> --upload`: it puts them in the R2 bucket `pokedaisy-downloads`
>    (served at dl.pokedaisy.com; `npx wrangler login` once) and records names and sizes in `src/data/release-files.json`,
>    which the site lists (`website/src/lib/releases.js`).
> 2. A release's notes (start from `python3 scripts/support_changes.py <x.y.z>`) are at the top of `website/src/data/releases.json` (`"prerelease": true` for a beta, with its
>    `compat.json` and `ROM_FEATURES.md` beside its files), and `/downloads/latest/` and `/releases/latest` in
>    `website/firebase.json`'s `redirects` point at the newest release. Each release gets its own page, `/releases/<tag>/` (notes and
>    files, `src/views/ReleasePage.astro`); GitHub's URL shapes (`/releases/tag/<tag>`, `/releases/download/<tag>/<file>`)
>    redirect to it and to the counter.
> 3. `cd website && npm test && ../scripts/ci/build_site.sh` (not a plain `npm run build` while a beta is out: the script
>    builds with the public release's game tables and tags the beta's games BETA), look at it in the emulators (`firebase emulators:start --only
>    hosting,functions,firestore --project demo-pokedaisy`, http://localhost:5055), then `firebase deploy --only
>    hosting,functions:downloads`. The app's updater reads `/api/releases/v1/releases.json` (GitHub's release JSON shape),
>    built from the same list. Every download link is `/dl/<tag>/<file>`, the counter (`website/functions/downloads.js`):
>    it counts in Firestore `downloadCounts` and redirects to the file in R2; the home page shows `downloadsOnGitHub` plus that
>    count. If GitHub hosts releases again, its live count replaces `downloadsOnGitHub`, never adds to it.
> 4. pokedaisy.com sits behind Cloudflare (free plan, proxied to Firebase): `/dl/` must stay uncached (the function sends
>    `no-store`); the files are R2's (dl.pokedaisy.com, cached by Cloudflare, uploaded `immutable`), never Firebase's. Every release gets new paths, so purge Cloudflare's cache only
>    when a file under the same path changed (or pages and media after a site-only change).

## GitLab setup (once)

### The runners

Every job runs on your Mac, on three runners `scripts/gitlab_setup.sh` registers (GitLab Free's shared runners give
400 minutes a month, a day of this, and no Mac): **pokedaisy-mac** (the shell executor: the Mac's Android SDK, Java 17,
Xcode, Node through nvm, the ROMs, the release key) and **pokedaisy-docker** (Docker Desktop: Linux, Windows and 3DS in
x86_64 images, under Rosetta), plus **pokedaisy-sim** (a second shell executor for the iOS simulator alone: `ios-launch`
opens the app `ios-app` built, so a simulator never waits on a build). All are **protected runners**: they take jobs only from protected branches and tags
(`main`, `dev`, `ci/*`, every tag), which only you can push. And each runs `scripts/gitlab_runner_check.sh` before every
job (copied to `~/.gitlab-runner/`, out of a job's reach), which refuses anything but `pokedaisy/pokedaisy`'s protected
refs started by you (`GITLAB_USER_LOGIN`, `POKEDAISY_RUNNER_OWNERS` for more). That's what the ROM runner's job check did
on GitHub, for every runner now. One job at a time each (`limit = 1`, `concurrent = 3` in `~/.gitlab-runner/config.toml`). Already set up with two:
run `scripts/gitlab_setup.sh runners` again, which adds the third.

1. `brew install gitlab-runner`, and Docker Desktop with **Use Rosetta for x86_64/amd64 emulation** on (Settings >
   General).
2. A personal access token with the `api` scope (gitlab.com > Preferences > Access tokens, a short expiry), in your own
   terminal: `read -rs GITLAB_TOKEN && export GITLAB_TOKEN`, then `scripts/gitlab_setup.sh`. It sets the protections
   below and registers both runners (`brew services` keeps them running). Revoke the token after.
3. System Settings > Privacy & Security > Full Disk Access: add `/opt/homebrew/opt/gitlab-runner/bin/gitlab-runner`,
   or the ROM tests can't read the ROMs (macOS keeps background services out of `~/Downloads`). The ROM folder is
   `POKEDAISY_ROM_DIR` in the shell runner's environment (`~/Downloads/Game ROMs & Emulation/gba`).
4. The release's secrets stay on the Mac, never in GitLab: `~/.config/pokedaisy/release/` (`POKEDAISY_RELEASE_SECRETS`)
   holds `keystore.properties` (`storeFile` an absolute path to `~/.android/pokedaisey-release.jks`; the passwords in
   it or in the Keychain, as `app/build.gradle.kts` says), `google-services.json` and
   `GoogleService-Info.plist` (crash reports, Android's and iOS's) and `build-secrets.properties`
   (`screenscraper.devId` / `screenscraper.devPassword`, `coop.relayUrl`, `firebase.apiKey`, `firebase.bucket`,
   `google.webClientId`: added to the release build's `local.properties`). The Linux and Windows jobs run
   in containers that can't read it, so ScreenScraper's row is missing there unless they're built by hand with
   `SCREENSCRAPER_DEV_ID` / `SCREENSCRAPER_DEV_PASSWORD` passed in (`docker run -e`). PUBLISH uses the Mac's
   `wrangler` and `firebase` logins and `~/.config/pokedaisy/cloudflare.env`. The release key's certificate is pinned
   in `scripts/ci/android_release.sh`: a release signed with any other key fails instead of stranding players.

### Protections (`scripts/gitlab_setup.sh protect`)

What the GitHub repo had (the "Collaborators with write access" table further down), as GitLab has it. Collaborators get
the **Developer** role: they push their own branches and open merge requests, nothing more.

| GitLab | What it stops | GitHub's |
| --- | --- | --- |
| Protected branches `main`, `dev`, `ci/*`: push and merge Maintainers (you) only, no force push | merging, or pushing to `main` / `dev`, without you; running CI on the Mac from a branch you didn't push | the "Review before merge" ruleset |
| Protected tags `*`: created by Maintainers only | starting a release, or any tag | "Only the owner makes tags" |
| Protected runners + `gitlab_runner_check.sh` | a stranger's branch running on your Mac, or a job reaching the key | the ROM runner's job check |
| No secret in GitLab: the key, Firebase and Cloudflare logins are the Mac's, read only by tag jobs | a job on a pushed branch reading them | the `release` / `website` environments |
| PUBLISH is a manual job on a protected tag, in the `production` environment | a release going out without your click | the `release` environment's required reviewer |
| Shared runners off; pipeline variables by Maintainers only; the job token for this project only | jobs on GitLab's machines; a pipeline run with variables that change what it does | |
| `.gitlab/CODEOWNERS` (`* @lidor-pokedaisy`) | on Free it only names you in a merge request; on Premium / Ultimate the script makes your approval required on `main` / `dev`, and protects `production` | CODEOWNERS |

GitLab has no "immutable releases": protected tags keep anyone else from moving or deleting a release's tag, and the
files are R2's, uploaded `immutable`. Required approvals and protected environments are Premium; GitLab's Open Source
program gives qualifying projects Ultimate for free (and 50,000 shared minutes a month), so apply for it and rerun
`scripts/gitlab_setup.sh protect` once it's granted.

## Betas and release candidates

Every version goes out as betas, then a release candidate, before everyone gets it (from 1.6.2 on, after
1.6.0's device-only regressions: 120 Hz pacing, DS white screens). The point is other players' devices, so
anyone can opt in: Settings > APP > BETA UPDATES (`Prefs.betaUpdates`; unset = on while a beta build runs).
There's no tester list: the Discord's self-assigned **Beta tester** role and its #beta-announcements / #beta-feedback channels are where
testers hear about a build and report back.

| Stage | Tag | What goes in | How long |
| --- | --- | --- | --- |
| beta | `v1.6.2-beta.N` | dev frozen for the version: its features, known rough edges allowed | 3 to 5 days, a new beta when fixes pile up |
| release candidate | `v1.6.2-rc.N` | fixes only | 2 to 3 days with no new regression |
| release | `v1.6.2` | the last rc's code, only the version changed | |

**Branches.** `main` is where a version settles: merge dev into main, tag `beta.1` there, and from then on
only fixes land on main (each merged back into dev). New work keeps landing on dev for the version after.
A hotfix (`1.6.3`, `1.6.2.1`) goes on main too; one that can wait a day gets an `rc.1` first.
One for some platforms only (1.7.2.4, Windows) has `"hotfixOf": "v<release>"` in `releases.json`: the site then lists the
mended release alone, with the hotfix's files in place of the broken ones (`website/src/lib/releases.js`); say so in that
release's notes. `firebase.json`'s latest links stay on the full release.

**Versions.** Every beta, every rc and the release get their own `make bump` (versionCode + 1), so each
build installs over the one before and the release always beats the last rc:

```bash
make bump V=1.6.2-beta.1   # then beta.2, rc.1 ..., and V=1.6.2 last
git commit -am "Version 1.6.2-beta.1" && git push
make release               # the same flow: a draft pre-release to publish
```

WHAT'S NEW is written once, under the release's own version (`NOTES_1_6_2`, `version = "1.6.2"`): a beta
shows it (`WhatsNew.notesFor` drops the suffix) and nobody sees it twice (`releaseOf`). What changed between
betas goes in each pre-release's notes and the #beta-announcements post, not in the app. NEW tags start counting from a
tester's first beta, so they fade for testers a little before everyone else.

**Before tagging an rc**, the device check, on the `benchmark` build (`./gradlew :app:assembleBenchmark`; not debuggable, so the pacing
numbers are real; it's debug-signed, so it installs over a debug build, not a release):

- the Thor at 120 Hz: a GBA and a DS game at 1x, `adb logcat | grep fps=` (`unshown=` near 0)
- the Retroid Pocket 6
- the Samsung S9: rotate in a game, many times, fast
- the 32-bit Galaxy Tab A: a game, tab switches, the touch controls
- a resume from a state, a Game Boy game, an update over the last release (the library keeps its games)

`make device-check` runs the part a script can on one device: install, the library, our own diagnostic Game Boy ROM
through `LaunchActivity` (its `fps=` lines, no crash or ANR of ours), eight screen turns, a screenshot of each step and a
report in `build/device-check/<time>-<serial>/` (`scripts/device_check.py smoke`; `APK=<file>` for another build,
`ARGS='--rotate 0'` and so on). It never picks a device of your own by itself: with one reachable it stops and asks for
`SERIAL=<it>` (check no game is open there first) and never uninstalls there.

### Without a device: Google's Developer Device Platform

With no device reachable over adb, `make device-check` rents a real phone or tablet from Google Cloud's
[Developer Device Platform](https://docs.cloud.google.com/developer-device-platform/overview) (DDP, Preview), reached
over adb through Google's forwarder, and ends the session when the check is done (also on a failure or Ctrl-C;
`ARGS=--keep` leaves it up, `python3 scripts/device_check.py release` ends it). `ARGS=--remote` rents one even with a
device plugged in. Sessions are billed to the project while they run (20 minutes at most by default, `--minutes`).
It's a stand-in for the list above, not a replacement: no handheld, no second screen, no 120 Hz Thor. It catches a
build that doesn't install, start or play, and rotation crashes on Samsung's Android.

Setup, once (a Google Cloud project with billing; the `pokedaisy` Firebase project is on Blaze):

```bash
gcloud components update && gcloud components install beta   # device-run needs a recent gcloud (594 has it, 523 didn't)
gcloud services enable devicerun.googleapis.com devicestreaming.googleapis.com testing.googleapis.com --project=<project>
gcloud auth application-default login
gcloud auth application-default set-quota-project <project>
git clone --depth 1 https://github.com/google/skills ~/.cache/pokedaisy/google-skills
cd ~/.cache/pokedaisy/google-skills/skills/cloud/developer-device-platform-basics/scripts && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
```

Your account needs `roles/devicestreaming.admin`, `roles/devicerun.admin` and `roles/serviceusage.serviceUsageConsumer`
on the project. Then `~/.config/pokedaisy/ddp.env` (never committed; the token is your gcloud login's, asked for on each
call):

```
PROJECT=<project>
# optional: the device, its MODEL code and OS_VERSION (`python3 scripts/device_check.py ddp-list` shows today's catalog
# and availability); default: a Galaxy Tab S8 Ultra, then a Galaxy Tab S10+, a Pixel Tablet, a Pixel 10
MODEL=gts8uwifi
VERSION=33
```

Only our own diagnostic ROM goes onto a rented device unless you pass `ARGS='--rom <file>'`: a DDP device is Google's,
not yours, so don't put a game dump there.

**Promoting.** The release is the last rc rebuilt with the version changed and nothing else. If anything
else has to change, it's another rc. Open #beta-feedback's reports and Crashlytics' crash-free users for the rc
before you tag the release.

**Each pre-release:**
- notes start with what to test and a line that it's a beta (the Release workflow marks it a pre-release)
- the 3DS, Windows and Linux files go on it as on a release (the Release run attaches them)
- post it in #beta-announcements with the release page's link (ping the Beta tester role)
- issues from testers get the `beta` label; one that a beta caused blocks the rc

## The 3DS files

The Release run's `3DS app and CIA` job (`.github/workflows/3ds.yml`) builds the 3DS app from the tag and puts
three files on the draft: `pokedaisy.3dsx` (the Homebrew Launcher), `pokedaisy.cia` (the HOME Menu, installed with FBI)
and `pokedaisy-cia-qr.png`, the CIA's download link as a QR code for FBI's Remote Install > Scan QR Code, which it also
adds to the notes (under `<!-- qr -->`; a second run replaces it). So put the notes on before it runs, or run it again
after (the draft's notes are set last, so after setting them run it again). On a local release (the Release run
cancelled), or when that job failed, run it by hand once the draft is up:

```bash
gh workflow run 3ds.yml --ref main -f tag=v1.2.0 -f upload_3dsx=true
```

`upload_3dsx=false` keeps a `.3dsx` already on the draft. Locally, `make -C 3ds cia` builds the CIA too (makerom and
bannertool on the PATH).

## The Linux files (beta)

The Release run's `Linux` job runs the **Linux foundation** workflow (`.github/workflows/linux.yml`, its tests
included) on the tag once the draft is up, and `Linux zips onto the draft` attaches its six files. If either failed, or
on a local release, run it by hand and add the files:

```bash
V=1.2.0
gh workflow run linux.yml --ref v$V        # the tagged commit; about 25 minutes
gh run watch "$(gh run list --workflow linux.yml --branch v$V --limit 1 --json databaseId --jq '.[0].databaseId')"
gh run download "$(gh run list --workflow linux.yml --branch v$V --limit 1 --json databaseId --jq '.[0].databaseId')" -D linux-v$V
ls linux-v$V/*/*.zip                        # the six files below
gh release upload v$V linux-v$V/*/*.zip
```

| File | For |
| --- | --- |
| `pokedaisy-linux-x86_64.zip` | Steam Deck and desktop Linux (glibc 2.35 or newer): the executable and its three cores (GameCube's Dolphin core isn't shipped: players add it, `linux/fetch-dolphin.sh`) |
| `pokedaisy-linux-aarch64.zip` | TrimUI devices, as an app |
| `pokedaisy-portmaster-aarch64.zip` | PortMaster handhelds (`PokeDaisy.sh` + `pokedaisy/`) |
| `pokedaisy-libretro-x86_64.zip`, `pokedaisy-libretro-aarch64.zip` | the three libretro cores (GBA on armGBA, GB/GBC on mGBA, DS on DSperate) and their licenses, for other frontends |
| `PokeDaisy-NXRedux.zip` | the TrimUI Brick on NXRedux (all three cores behind one collection) |

The install guide for all six is the manual's Linux page (`docs/manual/linux.md`); link it in the release notes and
say the Linux files are a **beta** (Android stays the full app). A file missing from the run means a job failed: fix
it on `main`, then follow the "If a run fails" steps above.

## Windows

The Release run's `Windows zip` job runs `.github/workflows/windows.yml` on the tag: the four MinGW-w64 builds
(`libretro`, `libretro/armgba` with `-DARMGBA_JIT=OFF`, `windows/ds-core`, `windows`) in a pinned Fedora 41 container,
then `windows/package.sh`, which packs the zip and stops if the exe or a core imports a DLL that is neither Windows' own
nor in the zip. It attaches the zip to the draft. If it failed, or on a local release:

```bash
gh workflow run windows.yml --ref main -f tag=v1.2.0
```

Locally, the same in Fedora with `mingw64-gcc-c++ mingw64-SDL2 mingw64-zlib mingw64-zlib-static mingw64-winpthreads-static cmake ninja-build
git zip`: the workflow's build step, then `windows/package.sh build/win out`.

| File | For |
| --- | --- |
| `PokeDaisy-<version>-windows-x86_64.zip` | 64-bit Windows 10 / 11: `PokeDaisy.exe`, its three cores' `.dll`s, `SDL2.dll`, the MinGW runtime DLLs (`libgcc_s_seh-1.dll`, `libwinpthread-1.dll`, `zlib1.dll`), `LICENSE`, `NOTICE`, `licenses/` and `SOURCE.txt` (no Dolphin core: players add it) |

The install guide is the manual's `windows-install.md`. A real Windows PC is the only full check: Wine runs the host
but not the DS core's JIT. Never ship a DS core built with its JIT off (a Wine-only test build).

## macOS

The tag's `macos` job (`.gitlab-ci.yml`, on the `pokedaisy-mac` runner) runs `scripts/ci/macos.sh macos-out`:
`macos/package.sh` builds SDL2 2.32 from source, then the host and its three cores for arm64 and x86_64 apart (armGBA's
recompiler off: Apple silicon refuses its memory), joins them with `lipo`, packs `PokeDaisy.app` (the cores and SDL2 in
`Contents/Frameworks`), signs it ad hoc and zips it with `ditto`. On a tag it then plays the real games through the packed
app (`macos/test_games.py`: FireRed, Emerald, Crystal, Yellow, Platinum, Black from the Mac's ROM folder and saves).
Locally, the same: `scripts/ci/macos.sh macos-out` (`MACOS_ARCHS=arm64` for a quick one; `SDL2_SRC=<an SDL 2.32 checkout>`
to skip the clone).

| File | For |
| --- | --- |
| `PokeDaisy-<version>-macos.zip` | macOS 11+, Apple silicon and Intel: `PokeDaisy.app` (the program, its three cores' `.dylib`s, SDL2, `LICENSE`, `NOTICE`, `licenses/`, `SOURCE.txt` in its Resources) |

Signed ad hoc, so players open it once with right click > Open (docs/manual/macos-install.md). With a Developer ID,
`~/.config/pokedaisy/macos/notary.env` (`MACOS_SIGN_IDENTITY`, `MACOS_NOTARY_PROFILE`) makes package.sh sign with the
hardened runtime and `macos/PokeDaisy.entitlements` (JIT for melonDS) and notarize it. docs/plans/macos-port.md.

## One APK for arm64 and 32-bit ARM

The release APK carries the native code for both arm64 (the Thor, the Retroid Pocket, phones) and 32-bit ARM
(`-Ppokedaisy.armv7=true`), so a device running a 32-bit Android (a Galaxy Tab A SM-T510, older tablets) installs
the same `PokeDaisy-<version>.apk` as everyone else, from the website, the release page or the in-app updater
(every updater, old ones too). The cost is the 32-bit libraries: about 5 MB more in every APK (they're stored
uncompressed, so Android maps them straight from the APK). One APK per ABI was tried and dropped (the owner's call,
2026-11-08): players would have had to find the right file, and updaters before it take the first `.apk` of a
release. The 32-bit build has no melonDS JIT (melonDS has none for 32-bit ARM), so DS games run on its interpreter
there. Debug builds stay arm64 only unless they pass the flag.

## GitHub one-time setup (suspended since 2026-11-26, kept for if it comes back)

### 1. Make the PR checks required

The CI workflow runs on every PR, but GitHub only blocks merging once the checks are
required. Run CI once first (open any PR) so the check names exist, then:

1. **Settings → Rules → Rulesets → New ruleset → New branch ruleset**.
2. Name it `main`, set Enforcement to **Active**, and under Target branches add the
   **default branch**.
3. Turn on:
   - **Require a pull request before merging**.
   - **Require status checks to pass**, then add `Unit tests + debug build` and
     `UI preview + stress`. Also tick **Require branches to be up to date**.
   - **Block force pushes**.
4. Optional: add yourself under **Bypass list** if you want to push small fixes
   straight to `main`.

Protect the release tags too, so only you can trigger a release:

- **New tag ruleset**, target `v*`, with **Restrict creations**, **Restrict updates**
  and **Restrict deletions** on, and yourself in the bypass list.

Fork PRs: in **Settings → Actions → General**, set "Approval for running fork pull
request workflows" to **Require approval for all external contributors**.

### Collaborators with write access

A repo owned by a personal account has one collaborator level: write. Write lets
someone push branches, tags and releases and run any workflow, so these are set up
(2026-10-25) to leave them only branches and PRs that you approve:

| Rule | What it stops |
| --- | --- |
| Ruleset **Review before merge (main, dev)**: a PR with 1 approval, the code owner's (`.github/CODEOWNERS`: you), approvals dropped on a new push, the last pusher can't approve | merging, or pushing to `main` / `dev`, without you |
| Tag ruleset **Only the owner makes tags**: every tag, create / update / delete restricted | starting a release (`v*`), or a release on a new tag of any name |
| `release` environment: `v*` tags only, **you as required reviewer** | the signing key and `google-services.json` reaching anything but your release. Each release waits for one click (the run's **Review deployments**) |
| `website` environment: `v*` tags only, holding `FIREBASE_SERVICE_ACCOUNT_POKEDAISY` | a workflow on a pushed branch reading the Firebase key (a repo-level secret would reach it). So there are no PR preview channels |
| **Immutable releases** (Settings → General → Releases) | anyone changing or deleting a published release's APK or tag. Only releases published after it was turned on |
| The ROM runner's job check (section 3) | a pushed branch's workflow running on your Mac |

You bypass both rulesets (the repository admin role), so pushing to `dev` and
`make release` work as before. A collaborator can still push their own branches, run CI
on them, and triage issues and PRs.

The Firebase key moves into the `website` environment once by hand (a secret can't be
read back, so make a new key: Firebase console → Project settings → Service accounts →
Generate new private key):

```bash
gh secret set FIREBASE_SERVICE_ACCOUNT_POKEDAISY --env website < ~/Downloads/pokedaisy-firebase-key.json
gh secret delete FIREBASE_SERVICE_ACCOUNT_POKEDAISY      # the repo-level copy
rm ~/Downloads/pokedaisy-firebase-key.json
```

Then delete the old key in Google Cloud (IAM → Service accounts → the Firebase
service account → Keys).

### 2. The `release` environment: signing key and Firebase config

The release job reads its secrets from an environment called `release`:

1. Go to **Settings → Environments → New environment**, and name it `release`.
2. Under **Deployment branches and tags**, choose "Selected", then add the tag rule `v*`.
3. Add yourself as a **Required reviewer**. Each release then waits for your click
   before the key is used (on since 2026-10-25, see "Collaborators with write access").

Add these **environment secrets**. With the GitHub CLI, from the repo folder on your
Mac:

```bash
base64 -i ~/.android/pokedaisey-release.jks | gh secret set KEYSTORE_BASE64 --env release
gh secret set KEYSTORE_PASSWORD --env release     # paste storePassword from keystore.properties
gh secret set KEY_ALIAS --env release --body pokedaisey
gh secret set KEY_PASSWORD --env release          # paste keyPassword
gh secret set GOOGLE_SERVICES_JSON --env release < app/google-services.json
gh secret set SCREENSCRAPER_DEV_ID --env release        # ScreenScraper developer login
gh secret set SCREENSCRAPER_DEV_PASSWORD --env release
```

| Secret | What it is |
| --- | --- |
| `KEYSTORE_BASE64` | the release keystore (`~/.android/pokedaisey-release.jks`), base64 |
| `KEYSTORE_PASSWORD` / `KEY_PASSWORD` | the two passwords from your `keystore.properties` |
| `KEY_ALIAS` | `pokedaisey` (the key predates the rename) |
| `GOOGLE_SERVICES_JSON` | the Firebase project's `google-services.json` (crash reports). Optional: without it the release builds without crash reporting |
| `SCREENSCRAPER_DEV_ID` / `SCREENSCRAPER_DEV_PASSWORD` | the app's ScreenScraper developer account (asked for on screenscraper.fr's forum), sent with every API call next to the player's own login. Locally: `screenscraper.devId` / `screenscraper.devPassword` in `local.properties`. Optional for the build, but without them ScreenScraper may refuse the app |

Also add one **repository variable**, so a release signed with any other key fails
instead of stranding users. **Every release must use the same key**, or the in-app
update won't install.

```bash
keytool -list -v -keystore ~/.android/pokedaisey-release.jks -alias pokedaisey | grep SHA256
gh variable set RELEASE_CERT_SHA256 --body "AB:CD:…"   # the SHA256 line's value
```

Keep a backup of the keystore outside the repo and outside GitHub. A secret can't be
read back, only replaced.

### 3. The ROM runner: full testing before a release

Many unit tests read real ROMs: ROM art, the trainer card, region maps, guides,
Pokédexes and the hacks' tables. ROMs can't be in this public repo, and they
shouldn't go to GitHub's machines either. So those tests skip themselves on CI
(`Assume`), and the release runs them on **your Mac**, as a self-hosted runner that
already has your ROMs.

What it needs:

- **ROMs only.** No save files: the saves and memory dumps the tests use are already
  committed as fixtures (`test-fixtures/resources/fixtures/`). No decomp builds either:
  only the generator scripts and `ui-preview` use `$DECOMPS`, not the tests.
- Your ROMs, named the way the tests expect. The tests read
  `~/Downloads/Game ROMs & Emulation/gba/` on your Mac by default (every language's GBA carts), and from beside it `gbc/`
  and `nds/`, so point
  `POKEDAISY_ROM_DIR` at the `gba/` folder of that same layout.
  Any test whose ROM isn't there still skips rather than fails. Check which ones ran
  with `make test-roms ROM_DIR=<folder>` and the reports at
  `app/build/reports/tests/testDebugUnitTest/index.html` and `shared/build/reports/tests/testDebugUnitTest/index.html`
  (most ROM-backed tests are the shared module's).

Set it up once:

1. Go to **Settings → Actions → Runners → New self-hosted runner → macOS**, and follow
   the download / `./config.sh` steps it shows.
   - When `config.sh` asks for labels, add `pokedaisy-roms`.
   - Install it somewhere outside this repo, e.g. `~/actions-runner`.
2. In the runner's folder, create `.env` with what the build needs:
   ```
   POKEDAISY_ROM_DIR=/Users/<you>/Downloads/Game ROMs & Emulation/gba
   ANDROID_HOME=/Users/<you>/Library/Android/sdk
   JAVA_HOME=/Library/Java/JavaVirtualMachines/<jdk-17>/Contents/Home
   ```
3. Install the job check, so the runner only takes your releases (anyone with write
   access could otherwise push a branch whose workflow asks for this runner):
   ```bash
   cp scripts/runner_job_check.sh ~/actions-runner/job_check.sh
   chmod +x ~/actions-runner/job_check.sh
   echo "ACTIONS_RUNNER_HOOK_JOB_STARTED=$HOME/actions-runner/job_check.sh" >> ~/actions-runner/.env
   ```
   It fails any job that isn't the Release workflow on a `v*` tag you pushed. Restart the
   runner after changing `.env`.
4. Turn the job on: `gh variable set ROM_RUNNER --body true`.
   - Until you do, releases skip the ROM tests, and the release notes say so.
   - Once it's on, a release **waits** for the runner, so it must be online.

**Security:** a self-hosted runner on a public repo runs whatever workflow reaches it.
This setup keeps that narrow:

- Only the Release workflow targets it, and only tags you can push trigger it (the
  tag ruleset above). The job check (step 3) refuses anything else that asks for it.
- CI never uses it. Fork PRs need your approval to run anything (step 1).
- Simplest of all: don't run it as a service. Start it with `./run.sh` when you
  release, and stop it after (Ctrl+C). The ROM job waits in the queue until it's up.

### 4. Crash reports (Firebase Crashlytics)

- **On your Mac:** put the Firebase project's `google-services.json` in `app/`. It's
  gitignored. With it, release builds can send crash reports and `make symbols`
  uploads the native symbols.
- **Without it** (forks, PR builds), the app builds the same, with crash reports
  unavailable: the Settings row and the one-time ask don't show.
- **iOS:** the same with `GoogleService-Info.plist` (the Firebase project's iOS app) at
  `iosApp/GoogleService-Info.plist`, or in `~/.config/pokedaisy/release/`, where
  `scripts/ci/ios_release.sh` finds it. `scripts/ios_project.sh` then adds Firebase to the
  Xcode project (`iosApp/firebase.yml`), and the release script sends the app's symbols. Without
  it Firebase isn't in the app at all. With it, Firebase starts only after the player's yes.
- **The iOS app is opened before it's packed:** `scripts/ci/ios_release.sh` first builds it for the simulator and runs
  `scripts/ci/ios_launch_check.sh` on it (no crash in 30 seconds, and the picture of a game, our own diagnostic ROM, on
  the screen). When that fails it makes no IPA, so the release goes without iOS and the other platforms don't wait: on
  GitLab `ios-release` shows a warning, with a screenshot or the crash report in its `ios-launch/` artifact. Fix it and
  run the job or the script again. It's the simulator's build, so a try on a real iPhone or iPad is still worth it.
- **Linux, Windows and the Mac** have no Crashlytics: the app keeps a note of its crash and asks at
  the next start whether to send a bug report (`docs/plans/desktop-bug-reports.md`).
- **Collection is off by default.** The manifest turns it off, and only the player's yes
  turns it on: Settings > CRASH REPORTS, or the one-time ask in the Library on the
  third app open, at least 48 h after install. Turning it off drops any report not yet
  sent.
- **Native crashes** (mGBA, the JNI bridge) are reported through `crashlytics-ndk`. They
  only read as function names after `uploadCrashlyticsSymbolFileRelease`, which the
  Release workflow runs.
