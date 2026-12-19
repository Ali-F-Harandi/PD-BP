# RAOfflineProxy: achievements without a connection

Status: built and tried on the Thor (2026-11-29); on for players from 1.7.0 (`FeatureFlags.raProxy` defaults on,
`-Ppokedaisy.raProxy=false` builds without it). Its manual section is achievements.md's "Playing offline with RAOfflineProxy".

## What it is

[RAOfflineProxy](https://github.com/misantronic/RAOfflineProxy) (GPL-3.0, approved by RetroAchievements) is an Android app that runs a
small HTTP proxy on the device, at `127.0.0.1:8080` by default, between emulators and retroachievements.org. Online it passes every
request through and caches what can be cached (`login2`, `achievementsets`, `patch`, `gameid`, `unlocks`, the badges). Offline it
answers those from its cache and queues `awardachievement` / `submitlbentry`, signed in a hash chain, and sends them once the device is
back online. Softcore only, which is all PokeDaisy does anyway.

Other emulators get there by having their config files patched (RetroArch, PPSSPP) or, newer, by asking the proxy themselves. The
proxy's author built that second way for Dolphin (misantronic/RAOfflineProxy#288, dolphin-emu/dolphin#14671): at a game's start the
emulator calls the proxy app's automation API, `content://com.raofflineproxy.config`, method `status` (no permission needed), which
answers `{"running": true, "host": "127.0.0.1:8080", ...}`, and uses that host for the session. That's the way for PokeDaisy: we have
no config file to patch, and rcheevos already lets the host change.

## Phase 1: the plumbing (built)

- `RaProxy` (shared-ui, `companion/RaProxy.kt`: outside `achievements/` so ui-preview's data module, which compiles
  `CompanionSettings`, has it; `RaProxyTest`): the status read (`hostFromStatus`: running and a host, else null),
  `normalizeHost` (only `127.0.0.1` / `localhost`, with a port: a status naming another machine would get the player's token) and
  `route` (only `https://retroachievements.org/...` moves; box art, the Web API, media stay where they are).
- `RaSession.proxyHost`: while set, `serverCall` sends rcheevos' requests to the proxy. A request the proxy can't take (it stopped)
  clears it, so the retry goes to the server; the next game start asks again.
- `RaOfflineProxy` (app, `achievements/RaOfflineProxy.kt`): finds the provider's app, pins the player's choice to its package and
  signing certificate (`Prefs.raProxyPin`, Dolphin's form `package:sha256[+sha256]`; `raProxyDeclined`), `shouldAsk`, `choose`,
  `decline`, and `applyForSession`, called from `RetroAchievements.onCoreStarted` before the set loads (on the emu thread, at most
  1.5 s, only once the player chose it). The pin means an app that takes the provider's name later is never sent the login.
- Manifest: `<queries>` for the provider, the proxy's `com.raofflineproxy.PULLS_AUTOMATION_API` marker (it then never patches us),
  and `network_security_config.xml`: plain HTTP to `127.0.0.1` only (debug builds' config already had it, plus `localhost`).

## Phase 2: the player's side (built)

- One row, `RaProxy.LABEL` ("RAOfflineProxy", never translated) ON / OFF, NEW tag `RA_PROXY`, shown only while its app is installed:
  the top screen's Settings > RetroAchievements under OFFLINE (`RaAccountScreen(proxy, onProxy)`) and the companion's SETTINGS in the
  ACHIEVEMENTS group (`CompanionSettings.raProxy` / `setRaProxy`, in `SETTINGS_GROUPS`). Its grey line (`RaProxy.Choice.subtitle`):
  what it does while off; on, whether the proxy runs, the unlocks waiting (`status`' `pendingAwards.count`) or that it's offline.
- The row's state is Compose state (`RaOfflineProxy.choice`), worked out off the UI thread (`refresh`: at a game's start, when the
  RetroAchievements page opens, and on the provider's change notices, `watch` from `RetroAchievements.init`). Composition never
  makes the provider call.
- Asked once on the Library (`raProxyAsk`, after every other one-time window): when `shouldAsk` (flag on, its app installed, signed in
  to RetroAchievements, its proxy running, no choice yet or the chosen app replaced by another signer). USE IT / NO THANKS; BACK is a no.
- Search words in `SETTING_KEYWORDS`; the manual's section is in `achievements.md` (it asks for RAOfflineProxy 3.3.0 or newer,
  the first that starts with PokeDaisy alone: phase 3). ui-preview: `settings-retroachievements-proxy`, `library-ra-proxy-ask`, `$g-settings-ra-proxy`
  (its stand-in, `src/shims/RaOfflineProxy.kt`: on, offline, three waiting).
- Left for later: the ACHIEVEMENTS tab could say the proxy is in use, and the library's INFO lookups (`lookupGameId`, `progress`) stay
  on the server (asked once, cached by us).

## Phase 3: with the proxy's author (done)

Done: misantronic/RAOfflineProxy#301 (merged 2026-12-04, released in 3.3.0-alpha1 on 2026-12-06) adds a list of apps that ask for
the host themselves (`HOST_PULLING_APPS`, PokeDaisy its first), shown as a read-only row in its emulator list and enough to start the
proxy. Its platforms page lists PokeDaisy from 1.7.0. Tried 2026-12-10 on a clean emulator with PokeDaisy as the only other app: START
PROXY was on offer and the proxy ran (`status`: running).

What it was:

- RAOfflineProxy only starts with an emulator it knows installed (`EmulatorSupport.canStartProxy`: its list, or Argosy). PokeDaisy
  alone can't start it. It needs a PokeDaisy entry that patches nothing (the marker above is how Dolphin's is told apart), or a way to
  start without one. Ask its author (an issue / PR on misantronic/RAOfflineProxy) once phase 2 works on a device.
- Its game cache hashes ROMs in its watched folders with rcheevos' own methods, so a GBA / GB / DS game cached there is the one we ask
  for. A zipped ROM: we hash the ROM inside (`RomIdentity.raHash`), as RetroArch does; check the proxy does the same.

## Tried on the Thor (2026-11-29)

RAOfflineProxy 3.1.0-alpha1 beside RetroArch, Dolphin and PPSSPP (so its start check passed), the dev app with the flag on:

- Online: the sign-in, FireRed's sets (1.7 MB) and the session start go through the proxy, which keeps copies.
- Offline, the app still open: the set comes from the proxy's copy (`Cache HIT`), the session start is the proxy's own,
  its pings answered offline; no failed request, no offline notice.
- Offline from a cold start: first try showed the gap: the sign-in at the app's start went to the server before the proxy
  was looked up, so the proxy never had a sign-in to answer with. Fixed: `RaSession.proxyLookup` asks before each request
  to the server, at most every 30 s (`RaProxyRoutingTest`). Then: the sign-in and the set came from the proxy offline,
  and a proxy started after PokeDaisy was picked up by its next retry.
- Swiping RAOfflineProxy away in the Thor's recents force-stops it, and its proxy doesn't come back by itself
  (`shouldBeRunning` true, `running` false): the manual draft says to press HOME instead.
- Not tried: an unlock made offline, held by the proxy and sent once back online (the proxy's own part; PokeDaisy sends
  the same `awardachievement` RetroArch does).

## Other ports

RAOfflineProxy also runs on Linux handhelds (KNULLI, ROCKNIX, muOS...), where it patches RetroArch's config. `pokedaisy-linux` is our own
frontend and reads no RetroArch config, so it would need the same ask there (its proxy's own way of saying where it listens). Later, if
players ask.
