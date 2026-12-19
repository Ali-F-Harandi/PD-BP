# RetroAchievements hardcore

Status: plan (2026-12-11). Nothing built yet. First step: ask RA the open questions below (a DM to RAdmin).

## Why

PokeDaisy is softcore only. The server downgrades hardcore unlocks from a client RetroAchievements hasn't approved, and approval
needs the emulator to meet RA's
[hardcore compliance requirements](https://docs.retroachievements.org/general/hardcore-compliance-requirements). Players who chase
hardcore points play elsewhere today.

## When we can apply

RA only looks at an emulator that has been public for 6 months, counted from its first public release. Ours was v1.0.4 on
2026-10-06, so the earliest application is **2027-04-06**. Everything below has to be in a public (non-beta) release by then. To
apply: a site DM to [RAdmin](https://retroachievements.org/user/RAdmin). RA can re-check approved emulators later, so the gate has to
keep holding as features are added.

## RA's rules, against what we have

### Automatic fails

| Rule | Today | Work |
|---|---|---|
| No save state loads in hardcore | LOAD STATE, the QUICK MENU's, the hotkey, UNDO, BOSS RETRY, resume on launch | Phase 2 |
| A resumed session drops to casual | RESUME GAMES resumes from a state | Phase 2: hardcore boots from the save file |
| No rewind, slow motion or frame advance | REWIND, SLOWMO HOLD, GAME SPEED 0.5x / 0.25x | Phase 2 |
| No gameplay-altering cheats | CHEATS (idles achievements) | Phase 2 |
| Casual to hardcore only with a game reset | no hardcore yet | Phase 1 |
| A unique user agent of our own | `PokeDaisy/<ver> (Android <ver>) rcheevos/12.5` since 1.1.0 (RA came in with it) | Phase 4: name the core |
| No history of another emulator's user agent | none (`PokeDaisey/` was only the updater's, 1.0.4) | say so when applying |
| No non-commercial cores while anything is paid | NOTICE has none | keep it so |
| A privacy policy without placeholders or contradictions | one paragraph in `docs/manual/legal.md` | Phase 5 |

Fast forward isn't named by RA; RetroArch allows it in hardcore. FF, SMART FF and SCENE SPEEDS above 1x stay.

### Also required

- **Hardcore UX**: one tap to turn it on, clearly labelled; each game start says which mode is on.
- **Leaderboards and Rich Presence can't be turned off in hardcore** (their popups may be).
- **Monetization**: a free vs paid table with exact limits (the cloud's Free / Basic tiers, `CloudLimits.kt`; the donation links), and
  nothing paid that weakens hardcore.
- **Licences**: every shipped core with its licence and upstream link. We have NOTICE and the LICENSES page.
- Already met: the achievement list in game (the ACHIEVEMENTS tab), measured / progress indicators, Rich Presence, leaderboards,
  offline queueing (rc_client, RAOfflineProxy), progress kept with each state (`<state>.ra`), standard save files.

## Open questions for RA (before building)

1. **The companion itself.** It reads game memory live and shows what the game hides: foe IVs (behind FOE IVS), the foe's team,
   wild slots, the next boss's team. RA bans "memory editors, debuggers"; a read-only companion isn't named. Is it acceptable in
   hardcore? If not, which parts must go (likely foe IVs and the unsent foe team)? This decides how big the rest is.
2. **Picture-only changes**: EXPAND (the field drawn past the GBA's edges, our own renderer), DAY AND NIGHT, FOLLOWER. We read them
   as the "widescreen hack" exception.
3. **Cosmetic ROM patches**: PLAYER LOOK, TEXT LOOK, RIDE ON patch graphics into the running ROM in memory (the file untouched;
   RA's GBA map is RAM only).
4. **Speed patches**: INSTANT TEXT (the text routine patched to print at once).
5. **Input helpers**: TURBO A / B, AUTO-RUN (B flipped while walking).
6. **Our battle buttons**: is a companion button allowed if one tap presses exactly one real game button, with no memory writes?
7. **One user agent for every host** (Android, iOS, Linux, Windows), with the core named in its last part?
8. **Beta versions**: our betas are `1.7.1-beta.3`. Send only `1.7.1` in the user agent, or keep hardcore to release builds?

Update this section with the answers.

## Phase 1: the switch and the gate

- SETTINGS > RETROACHIEVEMENTS > HARDCORE (top screen and the companion's ACHIEVEMENTS group), OFF / ON, NEW tag, manual
  (achievements.md), SETTING_KEYWORDS, its eight translations. One tap, labelled.
- Native: `pk_ra_client.c` stops forcing `rc_client_set_hardcore_enabled(client, 0)` and takes the pref; the same in `linux/ra.c`.
- `Hardcore` (shared, `companion/Hardcore.kt`): the one check every feature asks, like `Spoilers`: `active` (signed in, the pref on,
  a game whose set loaded in hardcore), `blocks(feature)`, `dropToCasual(reason)`.
- **On mid-game = restart.** Turning it on while a game runs asks RESTART GAME (boots from the save file, no resume state, no state
  load). Off mid-game is allowed at once (`rc_client_set_hardcore_enabled(0)`, a popup).
- **Every blocked thing has one of two answers**, decided per feature below:
  - *greyed*: the row or button stays, greyed, with "OFF IN HARDCORE" on its grey line (the Nuzlocke run's pattern), and its
    effect is never applied while hardcore is on (the option patches left out of `GameOptions.wanted`, the calls refused);
  - *asks*: "This turns hardcore off until you restart the game." TURN OFF / CANCEL, then `dropToCasual`.
- At each game start the popup says HARDCORE or SOFTCORE (rc_client's own message or ours); the ACHIEVEMENTS tab and the HUD's
  status show a HARDCORE badge while on.
- Leaderboards / Rich Presence rows grey out in hardcore; leaderboard popups keep their switch.
- The existing pause path (`achievementsIdle`) stays for softcore.

## Phase 2: the hard blocks

All *asks* (the player can always choose casual), but never silent:

- LOAD STATE everywhere (STATES tab, QUICK MENU, hotkeys, touch extras), UNDO, BOSS RETRY's RETRY (BOSS RETRY greyed), SHINY HUNT's
  RESETS loads (`loadHeld` path).
- Starting a game: in hardcore never resume from a state (`pkStateMatchesSave` path skipped, `RESUME GAMES` greyed, the library's
  resume and a frontend launch alike); boot from the save. Sleep keeps working (no state load on wake).
- REWIND (row greyed, REWIND HOLD does nothing), SLOWMO HOLD, GAME SPEED below 1x (those steps greyed; a saved one runs at 1x).
- CHEATS: the master switch asks; with hardcore on, no cheat reaches the core (`EmulatorEngine.setCheats`).
- Saving states stays allowed (RA allows it), as do SAVE BACKUPS and LOAD SAVE from the library (outside a session).

## Phase 3: the companion's game-changing helpers

Greyed in hardcore, their patches and calls never applied:

- Already idling achievements: SHINY ODDS, EXP SHARE, ALWAYS CATCH, FREE FLIGHT / FLIGHT AREA ANYWHERE, LEVEL UP ALL, WILD PIN, the
  other-version check.
- ROM patches / RAM writes that don't idle today: REUSABLE TMS, NO HMS NEEDED, LEVEL CAP, WILD ENCOUNTERS OFF (and the QUICK MENU's
  WILD), RUN INDOORS, FIELD POISON OFF, AUTO REFILL, TRADE EVOS, QUICK HATCH.
- Game code run from the companion: POKéMON CENTER (HEAL / RELEARN / FORGET / NICKNAME), PC anywhere, FLY (MAP tab, scenic FLY,
  QUICK MENU), the bag's USE / GIVE / TAKE, the QUICK MENU's BIKE / ROD / REPEL, LAST BALL, the PC's WITHDRAW / DEPOSIT / SWAP.
- Co-op joined battles (behind its flag): refused in hardcore, like with cheats.
- Battle input: BATTLE BUTTONS, ONE-TAP MOVES, the POKéMON switch, HIDE BATTLE MENU's D-pad steering. They write the game's cursors
  and play press sequences with the frame held, which RA's "recorded input playback" rule covers. Off in hardcore at first; the BATTLE
  tab keeps INFO / SUGGESTIONS. If RA answers question 6 yes, a later hardcore mode presses one real button a tap.
- Per RA's answers: FOE IVS (and other hidden-info views), INSTANT TEXT, the cosmetic ROM patches, AUTO-RUN.
- QOL page: its count ignores greyed rows; a hardcore line at its top says why they're off.
- A test that walks `QOL_ROWS`, `QuickAction`, `GameOptions` and the companion's game calls and fails on any that hardcore doesn't
  gate, so a new helper can't slip past it.

## Phase 4: identity

- User agent `PokeDaisy/<version> (<OS> <version>) <core>/<version>`: `mGBA/0.10.5`, `melonDS/1.1`, `DSperate/...`, `BananaDS/...`
  for the core the game runs on (RetroArch's way), the same request after request in a session. Built in `RaSession.init` /
  `serverCall` (Android, iOS) and `linux/ra.c` (Linux, Windows).
- The version numeric: a release's `versionName`; a beta per RA's answer to question 8.
- 3DS / Wii games don't run achievements in the app; nothing to do.

## Phase 5: transparency

- A real privacy policy page (the manual's `privacy.md`, the site's `/docs/privacy/`, linked from the app's Settings and the footer):
  what each service keeps and for how long (bug reports 90 days, crash reports, cloud saves, the co-op relay, the download counter,
  analytics), where the servers are (Firebase's region, Cloudflare, the relay's VM), the third parties (Google sign-in, Firebase,
  Crashlytics, Google Analytics, SteamGridDB, ScreenScraper, RetroAchievements), and how GDPR requests are handled (contact, deletion).
  Every line true today: RA fails a policy with placeholders or a contradiction ("no third parties" with Google sign-in).
- A FREE AND PAID page: donations unlock nothing; the cloud tiers' exact limits from `CloudLimits.kt`; "nothing paid changes
  hardcore".
- The licences list as it is, checked against NOTICE.

## Phase 6: apply

- Everything above in a public release before 2027-04-06; the manual's achievements page explains hardcore.
- Before the DM: run a checklist on a device in hardcore (each auto-fail item tried and refused, the restart on turning it on, the user
  agent in a debug log).
- The DM to RAdmin: the release, the checklist, the user agent, "we never used another emulator's user agent", links to the privacy
  and free / paid pages, the source.

## Other platforms

Linux / Windows (`linux/ra.c`, the libretro host): the same gate on the host's states, rewind, slow motion and the core's companion
helpers (the core asks the host through an environment call). iOS (`IosAchievements`): shares `RaSession` and the companion, so the
gate comes with it; its own state / rewind buttons need the checks. A host that hasn't got the gate keeps hardcore off.
