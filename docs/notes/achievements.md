# RetroAchievements, popups, RAOfflineProxy

**ACHIEVEMENTS from a popup**: `AchievementPopup.achievementId` (unlocks and progress); a tap opens the tab on it
(`AchievementFocus`: scrolled to, the white cursor row, followed for 3 s while the list re-sorts), BACK returns to the
tab it was opened over (`popupReturn`). The list's filter button (pixel funnel, `OptionButton(pixelIcon = …)`) opens a
pick-list: SHOW ALL / LOCKED ONLY / UNLOCKED ONLY (`AchievementFilter`).

**RetroAchievements** (`achievements/RetroAchievements.kt` + `RaNative.kt`, native
`app/src/main/cpp/pokedaisy_ra.c`): rcheevos' `rc_client` over the player's core (`pkMainCore()`,
never `rg`), read through RA's GBA map ($0 IWRAM / $8000 EWRAM / $48000 save RAM, via
`getMemoryBlock`; a DS game: melonDS's main RAM at $0, its data TCM at $1000000); the game is loaded by the ROM
*file's* hash (`RomIdentity.raHash`: its MD5, a DS cart's by RA's DS method - retail FireRed rev 1 = game 515, Emerald
= 668, Unbound v2.1.1.1 = 17530, Platinum = 11732, HG / SS = 7212), never the core's ROM: a state load writes the cart's
GPIO registers into it (0xC4-0xC9), so a resumed game hashed to nothing (GitHub #197).
Kotlin does the HTTP (`User-Agent: PokeDaisy/<versionName> (Android <ver>) rcheevos/12.5`); answers
are queued natively and `RetroAchievements.onFrame` (after every `pkRunFrame`) delivers them before
`rc_client_do_frame`, because rc_client reads game memory while finishing a game load - with no core
up the HTTP thread delivers (login only). Signed in = on; Prefs keep the username + token, never the
password. Each savestate gets its progress beside it (`<state>.ra`); the resume state's is put back
once the set loads. **Softcore only**: the server downgrades hardcore from a client it doesn't
recognise (RA validates new emulators; one must be public 6+ months), and hardcore would also have
to block state loads (incl. the resume-on-launch) and the automated battle input ("scripted input"
is banned).
UI: sign-in is top-screen Settings > RETROACHIEVEMENTS (the Presentation can't host a keyboard well); a
token login that can't reach the server keeps the account and retries with backoff (15 s doubling to
5 min). The companion reads it through `CompanionAchievements` (`companion/Achievements.kt`, faked in
Paparazzi / ui-preview): the ACHIEVEMENTS tab (`AchievementsScreen.kt`, chip label CHEEVOS - the full
word truncates; off the bar by default, under MORE; works on unsupported ROMs too) lists
rc_client's PROGRESS grouping, parsed from `raAchievementList` (0x1E records / 0x1F fields, strings
built from real UTF-8 - `NewStringUTF` takes modified UTF-8 and an emoji title would abort under
CheckJNI); `AchievementPopupHost` shows unlocks / mastery / "N OF M UNLOCKED" on load / progress /
leaderboards / offline notices over every tab, top center; `AchievementIndicators` (bottom right of the
tab area) shows running leaderboard trackers' values and active challenges' badges, from rc_client's
TRACKER_* / CHALLENGE_INDICATOR_* events. The tab's LEADERBOARDS button (only when the set has boards,
`raLeaderboardList`) lists them by set; a board's page (`openLeaderboard`) fetches the top 10 and 5
around the player (`raFetchLeaderboard`, answered through `onLeaderboardEntries`, keyed by a token so a
late answer for another board is dropped) and marks the player's row as the white cursor row. Badges are fetched once into
`cacheDir/ra-badges` (`AchievementBadges.dir`; null in previews = a pixel trophy). rc_client adds a
"Warning: Unknown Emulator" placeholder (id >= 101000001) while the server doesn't recognise the
client; `raAchievementList` drops it, as rc_client's own summary does. Debug builds log
`raDebugStatus` every ~600 frames (rich presence, short memory reads, achievements by state) - the
first thing to read when an achievement doesn't fire (`adb logcat -s pokedaisy/ra`).
An unlock plays the game's own level-up fanfare (MUS_LEVEL_UP: song 257 in FireRed's table - also
LeafGreen's and the CFRU hacks' - 367 in Emerald's and Ruby/Sapphire's, picked by the header's game
code; other games borrow another ROM's), rendered per ROM by `FfMusicRenderer.recordSfx` like the click
into `sfx/<crc>-fanfare.wav` (`GameClickSound(name = FANFARE)`, ~1 s once trimmed). The Library's INFO
has a RETROACHIEVEMENTS section: the ROM's MD5 looked up with the public `r=gameid` request, and the
player's unlocks from `rc_client_begin_fetch_all_user_progress` for all GBA games (cached a minute).
A leaderboard with no entries can be a counter the set only shows as a tracker: its definition never
submits (`SUB:1=2`) - FireRed's three bonus-set boards are all like that.

**RAOfflineProxy** (2026-11-29, on; `FeatureFlags.raProxy`, docs/plans/raofflineproxy.md, achievements.md's "Playing offline with
RAOfflineProxy"): achievements offline through that app's local proxy. `RaSession.proxyLookup` asks its automation API (`status` on
`content://com.raofflineproxy.config`, `RaOfflineProxy.lookup`) before a request to the server, at most every 30 s, and `serverCall`
sends rcheevos' requests to `http://127.0.0.1:<port>` while it runs (`RaProxy.route`: only retroachievements.org, only this
device; `network_security_config.xml` allows plain HTTP to 127.0.0.1 alone). The player's choice is pinned to the proxy app's package
and signing certificate (`Prefs.raProxyPin`). Row: Settings > RetroAchievements > OFFLINE and the companion's ACHIEVEMENTS group
(`RaProxy.Choice`, Compose state `RaOfflineProxy.choice`, never a provider call in composition); the Library asks once (`raProxyAsk`).
Their proxy starts with PokeDaisy alone from RAOfflineProxy 3.3.0 (our PR misantronic/RAOfflineProxy#301: a read-only PokeDaisy row in its emulator list); older versions need an emulator they know installed, so the manual asks for 3.3.0 or newer.
