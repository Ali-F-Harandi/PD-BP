# Working notes, by topic

What isn't obvious from the code, one file per topic. `CLAUDE.md` holds the rules every session needs and says when to read
which file; this page lists what each one covers. Read the file for what you're changing, not the others. To find one
feature: `grep -n "FEATURE NAME" docs/notes/*.md`, then read around the hit.

A new note goes in its topic's file, next to what it's about. A file past about 60 KB is due for a split.

## [project-rules.md](project-rules.md)

Project rules in full: public repo, legal, blocked games, releases of cores, outreach, the private repo.

This repo is public; Exposed surfaces; Legal; No console keys or game RAM in anything pushed or handed out; Downloaded cores; Blocked games; Never announce a removed / blocked game; Outreach and partnerships; Relationship to the private ROM-hack repo

## [coop-cloud.md](coop-cloud.md)

Co-op link, joined battles, cloud sync, friends and trades.

Co-op link; Co-op joined battles; Cloud sync; More cloud

## [manual-support-tags.md](manual-support-tags.md)

The user manual, the support table, NEW tags, feature tips.

The user manual (`docs/manual/`): keep it current; Every change a player can notice updates the manual in the same change; What works where (`support/`): keep it current; Every feature that starts or stops working on a device changes its answer in `support/features.toml` in the same commit; NEW tags on new features; Every new player-facing feature gets a NEW tag; Feature tips (APP > TIPS, ON)

## [gamedata.md](gamedata.md)

Per-game data in gamedata/.

Per-game data lives in `gamedata/`

## [setup-testing.md](setup-testing.md)

This machine, headless captures, tests, renders, cross-platform checks.

Local setup on this machine; Headless captures; Testing: what each command covers; UI work; Look at every UI change before calling it done; Cross-platform changes (Android, iOS, ui-preview, CI); 3DS headless: any place and any weather in Omega Ruby / Alpha Sapphire

## [port-3ds.md](port-3ds.md)

The 3DS homebrew port (3ds/).

3DS port (`3ds/`, branch `port-3ds`)

## [port-linux.md](port-linux.md)

The Linux / Windows / Mac host and the libretro cores (linux/).

Linux port (`linux/`); DS on Linux; The game list's folders, waits and pickers; The 3DS app's helpers in the desktop's GB / GBA cores; ADD TO STEAM (`steam.c`), and what any shortcut must carry

## [pc-games.md](pc-games.md)

PC fan games, on Linux and in the app.

PC fan games on Linux; PC fan games in the app

## [port-switch-vita.md](port-switch-vita.md)

Switch and PS Vita ports.

Switch homebrew (`switch/`, a preview from the next first beta; docs/plans/switch-port.md); PS Vita port (`vita/`)

## [look-themes.md](look-themes.md)

Looks: RETRO / MODERN, themes, MY LOOK, skins, DARK MODE, CUSTOMIZE, pixel corners.

Its colours are PokeDaisy's blues since 2026-11-22; VIEW: RETRO / MODERN; The look settings apply everywhere; The menus' look is SUMMARY MINT; RETRO's app pieces have small cut corners and one thin line; Companion skins; DS and GBA skins; SETTINGS' group tabs sit outside the card; Buttons are HeartGold's two-tone (2026-11-05, the user's call); DARK MODE; 1.7.0's UI batches; CUSTOMIZE; Corners are pixel art, never smooth arcs

## [companion-tabs.md](companion-tabs.md)

Companion tabs: HOME, MISSIONS, tab bar and MORE, HUNT, SPOILERS, BOXES, CARD, DEX, moves, IVs, bag.

SHINY HUNT; SPOILERS; MISSIONS tab; HOME tab; Round two; Tab bar + GUIDE; TRAINER CARD (the CARD tab, off the bar by default, so under MORE); Unbound gets the same card, not a copy of its own; BOXES tab; DEX entry sections (GitHub #28); DEX forms; DEX list filters; Move advice (GitHub #45, phases 1-2: the original games only); IVs / EVs (summary STATS, battle INFO STATS); Held-item marker; Bag favorites; Item descriptions are read from the player's ROM, never bundled

## [guide-map-art.md](guide-map-art.md)

GUIDE text and tables, region maps, art rebuilt from the ROM.

Which guide a game gets is a `GuideId` on its `GuideTables`; Hack guides; HERE covers the whole area, for every game with a guide (the user's standing rule); ROM art - no game art is bundled; Lazarus's own region map; FireRed-engine hacks' own region maps

## [games-gb.md](games-gb.md)

Game Boy and Game Boy Color games.

Game Boy / Color (Pokémon Yellow first); Yellow, round two; Yellow in German, French, Italian and Spanish (2026-10-14); STEADY FF music on Gen 1; Pokémon Crystal (Game Boy Color, Gen 2; 2026-10-14); PC anywhere, FLY and WILD ENCOUNTERS on the Game Boy (2026-10-18, Red, Blue, Yellow in five languages, Crystal); Crystal Clear (2026-10-14); Prism (2026-10-14); Red / Blue (2026-10-15); PureRed / PureBlue v2.7.6 (2026-10-22); Yellow Legacy v1.0.10 / Crystal Legacy v1.3.1 (2026-11-04); Ambrosia v3.2.1 (2026-12-15); Gold / Silver (2026-10-15); Polished Crystal (2026-10-16); GUIDE on Yellow, Red, Blue and Crystal (2026-10-27, a player's request); Game Boy / Yellow is on

## [games-ds.md](games-ds.md)

DS games, DS cores, DS LAYOUT, DS RESOLUTION, DS ports.

Nintendo DS (2026-10-19; on for players from 1.3.0, `TelemetrySampler.NDS_SUPPORT = true` like the Game Boy's switch, the cart list `NDS_GAMES`, which the website's ROM check reads by header through compat.json's `ds`); DSperate, the second DS core (DS CORE, SCREEN group on both screens, `Prefs.dsCore` AUTO / MELONDS / DSPERATE, NEW tag; 2026-11-10); BananaDS, the third DS core (DS CORE's BANANADS, NEW tag `DS_CORE_BANANADS`); DS hacks on a retail header get a helper only where their code proves it (2026-12-02); NO HMS NEEDED on the other Gen 4 DS carts (2026-12-02); French DS carts (2026-11-06); DS language ports (2026-11-07); DS RESOLUTION; Origin HeartGold (2026-11-02, the user's request); Heartfelt Gold v1.0.15 (2026-11-16); HG Reloaded v0.9.6.4 (2026-12-17); Renegade Platinum v1.3.0 (2026-11-06); Blaze Black 2 / Volt White 2 Redux v1.4.1 (2026-11-12); Boundless Black 2 v1.0 / v1.0.8 / v1.0.9 (2026-11-29 / 12-01 / 12-06); DS LAYOUT (one screen held sideways, 2026-11-01; SETTINGS > SCREEN on both screens, `Prefs.dsLayout`, NEW tag); Black (Gen 5, IRBO; 2026-10-27); White (IRAO; 2026-10-29); Black 2 / White 2 (IREO / IRDO; 2026-10-30); SHINY ODDS on the DS

## [games-3ds.md](games-3ds.md)

3DS games in the Android app.

3DS and DS games against the GBA ones

## [games-gba-emerald.md](games-gba-emerald.md)

GBA hacks on Emerald / Ruby / Sapphire and pokeemerald-expansion.

SoulGold v1.1.4; Emerald Rogue v2.2.1-EX; Glazed / Emerald Imperium / Quetzal (2026-10-09); Royal Sapphire v1.7 (2026-12-05); Light Platinum+ (2026-12-10); Emerald Kaizo v2.0 (2026-10-11); Elite Redux 2.65.3b / 2.65.4.1b (2026-10-16); Team Rocket Edition: Dragonsden Version 1.5 (2026-10-21); Team Rocket Edition 2026, Spanish v3.0.9 (2026-11-01, aelias22's PR #352); Wishes of Tomorrow 1.2.6 (2026-10-22); Dreamstone Mysteries (2026-10-23); Monomyth v1.0 (2026-10-31); MONE; Monomyth v1.1 (2026-11-04); Emerald Legacy v1.1.4 (2026-10-14); Orange Islands / Unbound FR / Quetzal ES (2026-10-09); Quetzal Alpha 0.8.4 (2026-10-13); Quetzal Alpha 9 v1 (2026-10-15); Recharged Emerald (2026-10-14); Super Mariomon (2026-10-11)

## [games-gba-firered.md](games-gba-firered.md)

GBA hacks on FireRed / LeafGreen and CFRU.

Ultra Violet / Sword and Shield Ultimate Plus (2026-10-11); Sword and Shield Ultimate Plus v1.2.1.2; FireRed Rocket Edition / Ash Gray (2026-10-13); Ghost Grey (2026-10-16); Let's Go Pikachu / Eevee (2026-11-02); Clover v1.3.3 (2026-11-18); GS Chronicles v2.7.6 (2026-10-13); Recharged Yellow (2026-10-11)

## [helpers.md](helpers.md)

Gameplay helpers: QUALITY OF LIFE, REUSABLE TMS, EXP SHARE, WILD PIN, PLAYER LOOK, CHEATS, LINK PLAY and more.

Companion options (2026-10-08); QoL batch 1 (GitHub #43 / #85); REUSABLE TMS; WILD PIN; LINK PLAY; TRADE EVOLUTIONS; QUICK HATCH; LEVEL UP ALL; INSTANT TEXT; NO HMS NEEDED; EXP SHARE; LEVEL CAP; AUTO REFILL; SHINY ALERT; LAST BALL; BOSS RETRY; LOW HP BEEP / FIELD POISON; ALWAYS CATCH; POKéMON CENTER anywhere; PLAYER LOOK; QoL batch 2; CHEATS; TURBO A / B

## [battle.md](battle.md)

Battle pane, automated input, one-press picks, BATTLE BUTTONS, HIDE BATTLE MENU, BATTLE STYLE.

No empty BATTLE tab; Battle POKéMON pane + automated input; Faster picks (GitHub #33); Switches run flat out; BATTLE BUTTONS; HIDE BATTLE MENU; BATTLE STYLE

## [field-items-fly.md](field-items-fly.md)

USE / GIVE / TAKE, PC anywhere, FLY, FREE FLIGHT.

USE on the ITEMS tab; USE on a Pokémon / GIVE / TAKE; FLY on the MAP tab; FREE FLIGHT + the scenic FLY

## [speed-sound.md](speed-sound.md)

GAME SPEED, RTC, FF MODE, FF MUSIC, clips, FF SOUNDS, TEXT CLICK, clicks, AUDIO EFFECTS.

GAME SPEED / RTC (GitHub #50); FF MODE; Shops stay fast; FF steps aside on the game's region map; FF MUSIC; FF SOUNDS; TEXT CLICK; AUDIO EFFECTS; Button clicks, no haptics; Heat; Clip storage (2026-10-28, players' caches ran to many GB)

## [settings.md](settings.md)

SETTINGS pages, groups, search, key capture, per-game settings, SETTINGS FILE.

Per-game settings; SETTINGS FILE; Settings search / subtitles / setup buttons; SETTINGS layout; QUALITY OF LIFE; DESCRIPTIONS / GROUP TABS; Settings round (2026-11-01, the user's calls)

## [hud-quickmenu.md](hud-quickmenu.md)

STATUS BAR, HUD, QUICK MENU.

STATUS BAR; HUD; QUICK MENU; HUD REPEL STEPS

## [expand.md](expand.md)

ASPECT, EXPAND (WIDE), ZOOM.

ASPECT; ASPECT > WIDE; ZOOM + look-around; EXPAND on the Game Boy (2026-10-18, English Yellow, then Crystal); EXPAND on Crystal Clear (2026-11-05, GitHub #143); EXPAND on Polished Crystal (2026-11-12); Transitions (2026-10-12, FireRed first); Battles are wide

## [shaders-overlay.md](shaders-overlay.md)

SHADERS, SMOOTHING, OVERLAY.

OVERLAY; SHADERS

## [achievements.md](achievements.md)

RetroAchievements, popups, RAOfflineProxy.

ACHIEVEMENTS from a popup; RetroAchievements; RAOfflineProxy

## [screens-input.md](screens-input.md)

One and two screens, SWAP SCREENS, side panel, upright, foldables, touch controls, controllers, BACK.

SWAP SCREENS; Before the player is in the game; SINGLE SCREEN; Single-screen devices; Phones upright; FOLD LAYOUT; TOUCH CONTROLS; External controllers; No L3 / R3; Device BACK; Issue #31 (STATUS BAR over a portrait game crashed); Button marks; A game always starts on the main display; The app itself opens on both screens; WEB COMPANION on Android

## [performance.md](performance.md)

Frame pacing, vsync, FPS, LIGHT COMPANION, weak devices, dex method size.

1x frames follow the game screen's vsync; Fast-forward on the refresh (2026-10-13); Pacing fixes (1.3.1, GitHub #215 / #216, measured on the RP6); 1.6.0's 1x stutter on 120 Hz screens; A game's start is covered, its core stopped off the UI thread; No method over 10,000 dex code units on a hot path; FPS / CPU; LIGHT COMPANION; Performance guards; Weak devices (a Galaxy Tab A, Android 11, Mali-G71, 2026-11-08: tab switches went from 150-1450 ms to 75-150 ms)

## [library-launch.md](library-launch.md)

Library, setup, folders, archives, patches, covers, ScreenScraper, launcher, frontends.

Updater loop; Frontend launch (Cocoon / iiSU / ES-DE); First-time setup + linked ROMs folders; A scan of the linked folders; Zipped ROMs; PATCH A ROM; Library menu: LOAD SAVE / INFO / HIDE; Library GAMES / TOOLS / SETTINGS; Library order + NEW; Library names; Library covers (SteamGridDB); RetroAchievements box art; ScreenScraper (game media, first for covers - the user's call); Dual-screen launcher

## [saves.md](saves.md)

Save files, resume, backups, REWIND, SAVE EDITOR, PAL PARK, POKe TRANSFER.

Instant companion on a resume; Save files are sacred; Sleep (screen off) doesn't stop the game; Where a save is; SAVE EDITOR / save editing; ROM hacks in the editor; Wonder Cards in DS saves; JOURNEY in the save editor; Sets as text and CHECK; PAL PARK; MISSING; TRADE AND BACK; COLLECTION; POKé TRANSFER; REWIND; The Vault

## [detection.md](detection.md)

How a ROM is recognised: BEST EFFORT, retail dumps, randomized, engine proofs, unsupported.

NOT SUPPORTED / ASK FOR SUPPORT; BEST EFFORT; Sharing a BEST EFFORT match; Collection dumps of retail; Repacked originals aren't hacks (2026-12-20); Randomized retail (2026-10-31); Retail engine (2026-11-07); Engine sites and self-read expansion hacks (2026-12-02); Unsupported ROMs

## [languages.md](languages.md)

App languages, translations, other-language carts.

European Emeralds; Other-language FireRed / LeafGreen / Ruby / Sapphire; Languages; GUIDE text

## [releases-website.md](releases-website.md)

CI, releases, website, feedback, answering players, crash and bug reports, WHAT'S NEW.

Crash reports; Bug reports; DETAILED LOG; CI / releases; Releases live on the website since 2026-11-26; Website; Website languages; Website analytics; Feedback without GitHub; GitHub layout (2026-10-18); Answering GitHub issues; Support window + WHAT'S NEW (2026-10-27)

## [accessibility.md](accessibility.md)

The game's text in a smooth font, the voice that reads it, and what's next for accessibility.

GAME FONT; READ ALOUD
