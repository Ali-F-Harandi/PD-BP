---
title: Linux, Steam Deck and handhelds (beta)
summary: Download, install and play the PokeDaisy Linux beta on a Steam Deck, a Linux desktop, TrimUI and PortMaster handhelds, or as libretro cores in your own frontend.
section: start
order: 90
keywords: [linux, steam deck, steamos, game mode, desktop mode, desktop, handheld, trimui, brick, smart pro, crossmix, nextui, nxredux, portmaster, rocknix, knulli, muos, gkd, retroarch, libretro, core, cores, aarch64, arm, x86_64, beta, install, download, zip, hotkeys, host menu, sdl, fullscreen, f11, dual screen, two screens, second screen, second monitor, rg ds, rg ds plus, bananaos, armada, armadaos, thor, window, folder window, interface size, text size, too big, too small, screenscraper, box art, crash reports]
---

PokeDaisy for Linux plays your Game Boy, Game Boy Color and Game Boy Advance games with the same companion, HUD,
quick menu and `EXPAND` as the libretro cores, on a Steam Deck, a Linux desktop and Linux handhelds. It reads your
own ROMs and saves; it never comes with games.

New to it? [Install on Linux, Steam Deck and handhelds](linux-install.md) takes you through the download and
install step by step, in every language the app has.

> [!WARNING]
> This is a beta. The Android app stays the full PokeDaisy, and some devices below haven't been tried yet. If
> something goes wrong, [report it](https://pokedaisy.com/feedback/#bug) and say which file
> and which device you used.

## Which file to download

Every release has these files. Pick the one for your device.

| Your device | Download |
| --- | --- |
| Steam Deck, or a Linux PC (x86_64) | `pokedaisy-linux-x86_64.zip` |
| A TrimUI handheld, as an app | `pokedaisy-linux-aarch64.zip` |
| A handheld with PortMaster (ROCKNIX, Knulli, muOS and others) | `pokedaisy-portmaster-aarch64.zip` |
| A TrimUI Brick running NXRedux | `PokeDaisy-NXRedux.zip` |
| Your own frontend or RetroArch, on a PC | `pokedaisy-libretro-x86_64.zip` |
| Your own frontend or RetroArch, on an ARM handheld | `pokedaisy-libretro-aarch64.zip` |

The first three are the PokeDaisy program with its cores beside it. The last three are the cores alone, for a
frontend that loads libretro cores.

## Steam Deck and Linux PCs

`pokedaisy-linux-x86_64.zip` runs on SteamOS and on Linux PCs with glibc 2.35 or newer and SDL2 (SteamOS and most
desktops have both). Inside its `pokedaisy-linux-x86_64` folder are the program (`pokedaisy-linux`), the GBA core
(`pokedaisy_gba_libretro.so`), the Game Boy core (`pokedaisy_gbc_libretro.so`), the DS core (`pokedaisy_ds_libretro.so`)
and their licenses. GameCube games need one more core that you add yourself: see [GameCube games](#gamecube-games).

1. Extract the zip somewhere in your home folder. On a Steam Deck, do this in Desktop Mode, for example into a
   `PokeDaisy` folder in your home folder.
2. Put your games in the `roms` folder inside `pokedaisy-linux-x86_64` (it appears after the first start, or make it
   yourself).
3. Start it from a terminal in that folder with `./pokedaisy-linux --data .` (no game named: you get the game list).

The `--data` folder is where PokeDaisy keeps `roms`, `saves`, `states` and its settings. Without `--data` it uses
the folder you started it from, so a shortcut should always pass it.

### Game Mode

In Desktop Mode, close Steam, start PokeDaisy and pick `SETTINGS` > `ADD TO STEAM`. PokeDaisy is in your Steam
library the next time Steam starts. You can do the same for a single game: see
[Add a game to Steam](#add-a-game-to-steam).

Or add it by hand: open Steam in Desktop Mode, choose Games > Add a Non-Steam Game to My Library, browse to
`pokedaisy-linux` and add it. Steam starts it in its own folder, so no launch options are needed.

In Game Mode PokeDaisy fills the whole
screen by itself, and the Deck's controls, touch screen and sound work as they do anywhere else. Steam's on-screen
keyboard shouldn't open at launch; if it does, you're on an older build, so download the newest one.

## Linux handhelds

`pokedaisy-linux-aarch64.zip` is the program as a TrimUI app, built for firmwares like CrossMix or NextUI, but it
should run other places too. Its `pokedaisy-linux-aarch64` folder holds the program, all its cores, `launch.sh` (what
the firmware runs), `config.json` and `icon.png` (the menu entry's name and icon). On CrossMix, copy the folder
into the SD card's `Apps` folder. Its folder carries two DS cores. DS games open on DSperate to start with, the fast
one, which can't draw past the DS's screens: there `EXPAND` fills the screen with the game, a soft glow of its own
edge colours either side rather than more of the map. The other is melonDS, which draws the map past the screen's
edges, and on a handheld it runs much slower: `DS CORE` in the menu (below) picks it. The x86_64 build
has both too, and a new setup opens DS games on melonDS. If you had PokeDaisy on your PC before 1.7.3, your DS games stay
on DSperate until you set `DS CORE` to `MELONDS` in a DS game's menu. Your saves work on both, but a save state only
loads on the DS core that made it.

On [plorpOS](https://github.com/thwonp/plorpos) and on [spruceOS](https://github.com/spruceUI/spruceOS) nightly,
the Game Boy Advance, Game Boy and Game Boy Color cores come installed already, so there you don't need these files:
pick PokeDaisy as the core for your game.

The app keeps everything in its own folder: put your games in its `roms` folder. It runs fullscreen, and on
CrossMix it raises the CPU's lowest speed while you play and puts it back when you quit.

> [!NOTE]
> The program itself hasn't run as a standalone app yet (its cores have). Expect rough edges, and tell us how it goes.

## PortMaster build

`pokedaisy-portmaster-aarch64.zip` is an unpublished PortMaster port: `PokeDaisy.sh` beside a `pokedaisy` folder.
Copy both into your firmware's `ports` folder, then start PokeDaisy from the Ports list. It has been tried on a
GKD 350H running ROCKNIX.

- **Your games:** the game list shows `ports/pokedaisy/roms` and the Pokemon games in the firmware's own `gba`, `gb`,
  `gbc`, `nds`, `Game Boy Advance`, `Game Boy Color`, `Game Boy` and `Nintendo DS` folders, wherever they exist next
  to `ports`. Your other games in those folders stay out of it, and so do the Pokemon spin-offs (Pinball, the card
  games, Puzzle Challenge, Mystery Dungeon).
- **The menu:** press the Menu or Guide button. SELECT and START together quit the port, as in any PortMaster game.
- PortMaster tells PokeDaisy your device's buttons, so they work without setup.

## TrimUI Brick with NXRedux

`PokeDaisy-NXRedux.zip` puts all three cores behind one PokeDaisy collection on a Brick running NXRedux. Extract it
at the root of your SD card. Put your games (`.gb`, `.gbc`, `.gba` and `.nds`, not zipped) in
`Roms/PokeDaisy (PDAI)`; the launcher lives in `Emus/tg5040/PDAI.pak`. GBA games run on the GBA core, Game Boy and
Game Boy Color games on the Game Boy core, and DS games on the DS core. NXRedux keeps your saves, save states,
fast-forward, shaders and resume, from its own menu. Use a different file name for every game, because NXRedux
names saves by the file name alone.

### NXRedux collection and Platinum

In Platinum, L2 opens the companion, L3 opens the quick menu, and holding L2 opens it too. Set `SETTINGS` >
`DS LAYOUT` to `ONE SCREEN` to play on the whole screen, with the touch screen and menus floating in when the game
wants them. R2 switches to the bottom or top screen by hand. Hold SELECT and press Y to show or hide a floating
touch screen in `ONE SCREEN` or `PICTURE IN PICTURE`. SELECT + D-pad moves the stylus and SELECT + A taps.

The DS companion reads Platinum (the US carts, both revisions, and Europe's), HeartGold, SoulSilver, Black, White, Black 2 and White 2
in every language (Europe's HeartGold and SoulSilver too), and the French, Spanish and Italian Platinum. In those its own names stay English, and the `DEX` descriptions are your game's. Of the DS ROM hacks it reads
Boundless Black 2, in every version the Android app knows by name: the `HUD`, your party, bag and battles, with the names,
types and pictures from your cart, a regional form with its own, and its `DEX` and `MAP`. The TMs and HMs it adds show in the bag in versions 1.0.9 and 1.1.0 and both Definitive Editions.
The `DEX` starts on the Unova list and goes to all 1,025 once you've seen a Pokémon from outside it. The `MAP` shows one region at a time:
tap the button beside `ME` for the other one, or press B, pick it with Left and Right and press A. A wide companion shows both at once.
`FLY` in the quick menu reaches the towns of both regions you've been to. Its `BOXES` and guide aren't here yet, and on Linux handhelds
its `PC` and `FLY` aren't either.
The other DS hacks (Origin HeartGold and the rest the Android app reads) play without the companion here for now.

Diamond and Pearl have `HOME`, `PARTY`, `DEX`, `MAP`, `GUIDE`, `BAG`, `BOXES`, `BATTLE`, `HUNT`, `NUZLOCKE`, the `HUD` and `FLY` in the quick menu here,
in every language and revision on the list of [supported games](supported-games.md). The names of Pokémon, moves, items and places
are your game's own, in its language, and so are the `DEX` descriptions. The guide's written pages, the types and the menus don't follow the game.
The Japanese games have no AREA map. The battle buttons work as in Platinum: the moves' names are your game's, `FIGHT`, `BAG` and the rest stay in English.
Most of these hacks do get the battle buttons below and the menus over the game on one screen, with their own move names.
Origin HeartGold has no battle buttons: its touch screen comes up over the game instead.

In a DS game's DEX entry, Left and Right step to the previous and next entry you have seen, going round at either
end.

Turn on `BATTLE STRIP` in the companion settings to choose battle commands with the D-pad. A selects a command or
move, and B goes back from the move list. The move cards show the game's current and maximum PP. The bag and party
open in the game's own floating panels. Doubles use the native battle controls. Both DS cores have it, DSperate and
melonDS, with `ONE SCREEN` as the DS layout (or `SINGLE SCREEN` on), in a game the strip has a look for.

## Two screens

On a handheld with two screens, like the Anbernic RG DS and RG DS Plus or an AYN Thor running Linux, the game is on the
upper screen and the companion on the lower one, and the lower screen takes your taps. PokeDaisy does this by itself
when it finds two screens built into the device, so there's nothing to set up.

- **Game Boy and Game Boy Advance games:** the companion stays open on the lower screen. In a battle its `FIGHT`, `BAG`
  and `RUN` buttons are down there too. Press X to hand your buttons to the companion, and X again to give them back to
  the game. A `COMPANION CONTROLS` strip along the bottom of the game shows while the companion has them.
- **DS games:** the lower screen is the DS's touch screen. Tap `COMPANION` in the bar under it, or press L2, for the
  companion, and `GAME SCREEN` to go back. Pull a list up or down with your finger to scroll it, in `SETTINGS`, the
  `BAG`, the `DEX` and the rest. `CLOSE GAME`, the last row of the companion's `SETTINGS`, leaves the game: tap it
  twice.
- **3DS games:** the 3DS's top screen fills the upper screen and its touch screen the lower one, with the same
  `COMPANION` / `GAME SCREEN` bar under it as a DS game. L2 opens the companion there and hands it your buttons, R2
  switches between the companion and the touch screen, and a battle's own menu comes back on the touch screen until
  you ask for the companion again.
- **The game list:** the list is on the upper screen, and the lower one shows the game you're on.

On a computer with a second monitor, PokeDaisy stays on one screen until you ask. Turn `SINGLE SCREEN` off, in the
menu or in the game list's `SETTINGS`, and the companion gets a window of its own on the other monitor. Closing that
window turns `SINGLE SCREEN` back on.

Two rows in the menu and in the game list's `SETTINGS` change how the screens are used. They only show when there is a second screen:

| Row | What it does |
| --- | --- |
| `SINGLE SCREEN` | `ON`: everything on one screen, with the companion opening over the game. |
| `SWAP SCREENS` | `ON`: the game and the companion trade screens, and so do a DS or 3DS game's two screens. |

What to know for each firmware:

- **RG DS and RG DS Plus:** use the PortMaster build on a firmware that has PortMaster. BananaOS, which starts
  PokeDaisy from its own menu, works too.
- **ROCKNIX:** the companion's window goes to the lower screen and turns it on.
- **ArmadaOS:** both Game Mode and Desktop Mode work. In Desktop Mode PokeDaisy starts fullscreen on both screens, since
  the desktop would put two windows on the same one. `F11` or `FULLSCREEN` gives you windows, which you can drag to the
  screen you want. In Game Mode PokeDaisy borrows the lower screen from the system
  while it runs, and whatever was there comes back when you turn on `SINGLE SCREEN` or close PokeDaisy. If the system
  can't give it up right away, the companion opens over the game and PokeDaisy asks a few more times. Steam's Night Mode
  doesn't reach the lower screen while PokeDaisy has it.

> [!NOTE]
> This hasn't been played on the handhelds themselves yet. If a screen stays dark, the two are the wrong way round or
> taps land on the wrong one, [tell us](https://pokedaisy.com/feedback/#bug) which device and firmware you have. The
> settings under [For advanced users](#for-advanced-users) may put it right in the meantime.

## Cores for your own frontend

`pokedaisy-libretro-x86_64.zip` and `pokedaisy-libretro-aarch64.zip` hold the three cores, their licenses and
`SOURCE.txt` (where the code comes from), in a folder named after the zip:

| Core | Plays | Runs on |
| --- | --- | --- |
| `pokedaisy_gba_libretro.so` | Game Boy Advance | armGBA |
| `pokedaisy_gbc_libretro.so` | Game Boy, Game Boy Color and Game Boy Advance | mGBA |
| `pokedaisy_ds_libretro.so` | Nintendo DS | DSperate |
| `pokedaisy_ds_melonds_libretro.so` | Nintendo DS, the second DS core | melonDS (the app's engine), in the program and PortMaster packages |
| `dolphin_libretro.so` | GameCube and Wii | Dolphin, with its `dolphin-emu` folder (x86_64 program package) |

The x86_64 program package also holds `dolphin_libretro.so` and its `dolphin-emu` folder; the cores-only zip and the
aarch64 package do not. `DS CORE` in a DS game's menu picks between the two DS cores; the cores-only zips keep one DS core each. The ARM cores load on glibc 2.33 and newer, which takes in the TrimUI Brick; the PC cores need glibc 2.35. In
RetroArch, copy a core into RetroArch's cores folder, and its file from the zip's `info` folder into RetroArch's core info
folder, then load it with your game: it shows up as PokeDaisy (the DS
core as PokeDaisy DS). Keep the licenses with the cores if you pass them on.

The companion keeps its settings in your frontend's save folder: `pokedaisy/settings.ini` for the Game Boy and GBA
cores, `pokedaisy-ds/settings.ini` for the DS core.

### As a core inside a launcher

On plorpOS, PokeDaisy runs as a core of the launcher's own emulator. The save is the same file the mGBA core uses,
and the launcher owns save states, fast-forward, rewind, shaders and leaving the game. Pick PokeDaisy in the Core
row of a Game Boy shelf.

In this form the quick menu (L3) keeps PC, FLY, the keep-away spray, BIKE, WILD ENCOUNTERS and COMPANION (with TAKE
OFF in the English FireRed and Emerald), adds a HUD tile that puts the cursor on the HUD, and the game pauses while it
is open. X opens the companion. SETTINGS lists only what the core does itself: ASPECT (with ZOOM and AUTO ZOOM IN while it's on), HUD, QUICK MENU, FLY STYLE,
FLIGHT AREA and FLY ON (where there's TAKE OFF), three button rows, WILD ENCOUNTERS (where the quick menu has it),
AUTO-RUN and RUN INDOORS (where the game's field is read), DARK MODE, THEME, FONT TYPE, TAB BAR and RESET SETTINGS, which puts every companion setting back after you confirm. QUICK MENU BUTTON,
COMPANION BUTTON and HUD CURSOR BUTTON step through X, Y, L2, R2 and L3 (and NONE for the cursor) when you press A on
them, and a button another action already uses swaps over to it. L2 and R2 reach the core on every shelf (for other
Game Boy Advance cores the launcher still keeps them back).

In Polished Crystal 3.2.3 (the normal build) the core also has `EXPAND` and `ZOOM`, and the quick menu gets PC,
FLY, the keep-away spray, BIKE and WILD ENCOUNTERS, each done through the game's own menus. In a battle, X opens the
companion's BATTLE tab: a command or move you pick there plays out in the game.

Game Boy Advance games get the same battle buttons in the `BATTLE` tab as in the app: `FIGHT`, `BAG`, `POKéMON`, `RUN`
and your moves, in either `BATTLE STYLE`, and what you pick plays out in the game. In the games that keep the original
moves, `BATTLE COACH` (in `SETTINGS`, on the `BATTLE` page) puts its advice, the foe's card and each move's result on
them too: see [Battle coach](battle.md#battle-coach).

In the Game Boy Advance games `QUALITY OF LIFE` also has [`BOSS RETRY`](controls.md#boss-retry),
[`LEVEL CAP`](controls.md#level-cap) and `HEAL THE PARTY`, as in the app. After a trainer battle you lost, `BOSS RETRY`
opens the companion on `TRY THAT BATTLE AGAIN?`, and `RETRY` puts you back at the battle's start. `LEVEL CAP` shows the
cap in force on its row (`LV 42`) and works in the original games and the hacks built on their code. `HEAL THE PARTY` adds
a `HEAL` tile to the quick menu, after `PC`: your whole party back to full health, PP and status included, with the
nurse's jingle, wherever the quick menu's `PC` works. In a wild battle the `BATTLE` page has
[`LAST BALL`](battle.md#last-ball)'s button too, as in the app: the ball you threw last, thrown in one tap without the bag.
[`SHINY ODDS`](controls.md#shiny-odds) works there as in the app, in the same games and hacks, from
`NORMAL` to `1 IN 1` (without `1 IN 256`): for the wild Pokémon you meet, and in the original games for your starter, gifts and Day Care eggs.
[`ALWAYS CATCH`](controls.md#always-catch) and [`EASY FISHING`](controls.md#easy-fishing) are there too, in the same Game Boy
Advance games as in the app, and `ALWAYS CATCH` is left out during a Nuzlocke run there as well.

The Game Boy games have a `QUALITY OF LIFE` page of their own: `INSTANT TEXT`, `REUSABLE TMS`, `NO HMS NEEDED`, `EXP SHARE`
(`ON` gives each Pokémon in your party what one alone would have), `ALWAYS CATCH`, `EASY FISHING`, `LOW HP BEEP`, `FIELD POISON`,
[`RUNNING SHOES`](controls.md#running-auto-run-and-run-indoors) and `BOSS RETRY`, and `SHINY ALERT` in Gold, Silver and Crystal. They work in the same
games as in the app and say `N/A` in the others. In Game Boy and Game Boy Advance games,
[`UNCAUGHT ALERT`](controls.md#uncaught-alert) names a wild Pokémon you haven't caught yet, in a small box at the top right of the game.

With `CHEATS` on in a Game Boy Advance game, `INFINITE HP`, `INFINITE PP` and `MAX MONEY` are under it: see
[Built-in cheats](cheats.md#built-in-cheats).

In the companion's BAG, Left moves to the pocket tabs (the one you're on is outlined, and with an item's description
open the same press closes it first), Up and Down choose one and `A` opens it; Right or `B` goes back to the list.

### The picture in the launcher

The core sizes its picture to the screen so the game is always shown at a whole scale. On the Brick (1024x768)
`EXPAND` draws the game at 4x with the map rebuilt out to the screen's edges, and each `ZOOM` step shows one whole
scale further out (3x, 2x), so you see more of the map with the game smaller. `ORIGINAL` shows the game on its own.
The companion and the quick menu always use the 3x picture.

Auto zoom works as in the app: with a `ZOOM` step chosen, a sign or a conversation steps in to `1x`, and it steps
back out when the text closes. Battles, the START menu and every other menu screen step in too, and so do a game's
title screen and its name entry. Building interiors are the overworld, so nothing steps in there. Each kind of screen
has its own row (see ASPECT and ZOOM below), so you can stay zoomed out through any of them.

Fast-forward rebuilds the map as normal play does, so the picture stays sharp out to the edges. When the device
can't keep up, a frame now and then shows the last picture again instead. After a state load, and all through
rewind, the map past the edges is there at once. Rewind keeps the aspect you chose, so your `ZOOM` step stays where
it was while you rewind.

### ASPECT and ZOOM

The companion's `SETTINGS` has the app's `SCREEN` rows: `ASPECT` (the app's `EXPAND` switch), `ZOOM` and `AUTO ZOOM
IN`.

`ASPECT` is `EXPAND` to start with: the picture is laid out for the window you have, so a wide window gets a wide view.
In a game the companion knows, the field is drawn out to the window's edges at the game's own pixels, with no black
bars around it, and the extra space shows the map either side of the route you are on. `ORIGINAL` shows the game's own
smaller picture, centred.

`ZOOM` steps the view out the way the app's `ZOOM` hotkey does: `1x`, then each whole scale the window and the core's
canvas allow (`1.3x`, `2x` on a 720p window). The game stays at its own pixels and the map reaches the edges at
every step, so a step shows more of the route around you with the game a little smaller. The HUD is drawn from its own
pixels at every step, not resampled with the picture, so it stays as sharp at `1x` as it is at `2x`. `AUTO ZOOM IN`
sits right under it, `ON` by default: battles, conversations, text boxes and menus ease back in to `1x`, and the
field eases back out to your step. Each game keeps its own, and a window too small for a step doesn't offer it.

On the GBA and Game Boy cores, `AUTO ZOOM IN` gives way to a row for each kind of screen: `TEXT / SIGNS`,
`FULL MENUS`, `BATTLES` and `TITLE / OTHER`. Each is `1x` (pull in to the closest EXPAND step), `KEEP ZOOM` (leave the view exactly where it
is) or `NO EXPAND` (the game's own screen with no map past its edges, like `ASPECT > ORIGINAL`, while the field goes
back to `EXPAND` and your step).

`KEEP ZOOM` and `NO EXPAND` look almost the same at `ZOOM 1x`: the game is the same size, with map margins instead of
bars. At `2x` the difference is wide: `KEEP ZOOM` leaves the screen at 2x, while `NO EXPAND` shows the game's own
picture. That's why `KEEP ZOOM` is only offered once a `ZOOM` step above `1x` is chosen; at `1x` the rows are `1x` and
`NO EXPAND`. Some games draw their START menu over the field, which makes it count as `TEXT / SIGNS`; a full-screen
party or bag screen counts as `FULL MENUS`, and so does a Game Boy game's title screen.

DS games get the same where the DS core is the app's own melonDS engine (Windows, or Linux with `DS CORE` on
`MELONDS`): the screen sits in the middle of the window and the overworld is drawn out to the edges. Battles stay wide too. `ZOOM` steps the whole wide picture out by
`1.25x`, `1.5x` and `2x` there, so both screens, the HUD and the touch window keep their places. The HUD is drawn after
the picture is scaled to the window, so it stays as sharp at `1.25x` and `1.5x` as it is at `2x`. A text box or a sign
on the field eases back in while `AUTO ZOOM IN` is on, as in the app; battles and menu screens always do. When the game asks for
its touch screen, in a menu or in a battle's commands, bag or party, it floats over the wide picture in a framed window
like the app's `ONE SCREEN`: click or tap inside it to use it, and the game keeps running behind it. Outside a battle the
window is centred and large. In a battle it is smaller and sits on the left, under the enemy's HP bar, so the
battlefield, both Pokemon and their bars stay in view. Fullscreen, windowed and every size in between lay it out again.

On `ONE SCREEN`, the game's menus stay over the field you left, as in the app. From the X menu to the page you open and
back, the last picture of the field stays behind, dimmed, instead of the screen jumping between the wide picture, a
page and black fades. A page that uses one screen (the Pokedex's first page, the party, the options) floats over that
field in the same framed window, and a page that uses both (the bag, a summary) shows them side by side over it. On
`ONE SCREEN` and `PICTURE IN PICTURE`, R2 floats the touch screen over the dimmed game until you
press it again (with `EXPAND`, `PICTURE IN PICTURE` fills the window with the game and keeps the touch screen in the corner); with `DS TOUCH SCREEN` on `STRETCH` it fills the picture instead.

The DS companion's `SETTINGS` carries the rows that used to be `N/A` on the desktop builds. `SHADERS` draws the
game's picture through `FILTER` (`LCD`, `LCD PAPER`, `SCANLINES` and `CRT`), `GRID` and `GBA COLORS` at the window's
own pixels, so a grid line is one screen pixel and the `CRT` mask is real screen pixels; tap `FILTER` or `GRID` to step
through its looks, and `ON COMPANION` says whether the companion's own picture is filtered too. `SMOOTHING` stays off
the desktop: its shaders are the phone's. `DS RESOLUTION` puts the DS's 3D on the graphics card at `2x` to `8x` the
DS's resolution, so the game is drawn sharper at the size it is shown; `ORIGINAL` puts it back. It works on Windows
and Mac; on Linux, or where the graphics card cannot run it, the row says `N/A`. `DS 60 FPS` and `BATTLE ZOOM` are under
`SCREENS`, for DS games on melonDS: in a Black, White or sequel battle, R3 steps `BATTLE ZOOM`. `LOOK AROUND`, with `EXPAND`, moves the view: the right stick pans the wide
picture within the map drawn past the screen's edge, and a drag with the right mouse button does the same with a
keyboard and mouse. It works the same way in Game Boy and Game Boy Advance games. `COMPANION VIEW` picks `WINDOW`, the companion filling the window as the GB / GBA
companion does, or `SIDE PANEL`, the game on the left and the companion docked on the right. `ACHIEVEMENT POPUPS` and
`PROGRESS POPUPS` are the RetroAchievements page's own switches: the first turns the unlock, game-complete, leaderboard and
connection notices off, and the second the counting achievements' progress notices. The host keeps both in `ra.ini`, so
they outlast the game; achievements still unlock and count with them off.

`GAME SPEED` runs a game at `0.25x`, `0.5x`, `1x`, `1.5x`, `2x`, `3x` or `4x` and saves the pace (one pace for every
game). In the Game Boy and Game Boy Advance games, [`SCENE SPEEDS`](fast-forward.md#battles-text-and-menus-at-their-own-speed-scene-speeds)
follows it in `FF / SPEED`: `BATTLE SPEED`, `TEXT SPEED`, `MENU SPEED`, `BIKE SPEED` and `SURF SPEED`, as in the app. Above `1x` the game
runs more than one frame a turn; below it, frames repeat with their sound, so the picture and the audio slow together.
`SPEED OPTIONS` opens a page with `FF SPEED`, `GAME SPEED`, the `SCENE SPEEDS` rows (on the melonDS core) and `FF MODE`; `SMART` runs fast-forward at `1x` while the
game waits for you, and `NORMAL` keeps it at the chosen rate.
In the Game Boy Advance games, and in Red, Blue, Yellow, Gold, Silver, Crystal and the hacks built on their sound (Crystal Clear, Polished Crystal and others), `FF MUSIC` set to `STEADY` (where it starts) keeps the music at its own tempo while you
fast-forward, as in the app: once you have fast-forwarded in a game, each song you hear is recorded once in the
background, and from then on it plays at normal speed while the game races. Until a song's recording is ready,
fast-forward is quiet. The row is in the game list's `SETTINGS` too, for every game at once; a game whose music can't be
kept steady plays `SPED-UP`. `SPED-UP` plays the game's own sound faster and higher, and `OFF` fast-forwards in silence. The
recordings sit in the `pokedaisy/ffmusic` folder beside your saves (a few MB a song); delete it to get the space back.
The Nintendo Switch version has `SPED-UP` and `OFF` only. `AUDIO EFFECTS` turns the companion's own sounds on or
off, and `CLICK SOUND` adds a short click to its buttons. `LOW HP BEEP` beeps while a battle runs and a party member is
in the red. `BOSS RETRY` keeps the state a trainer battle starts from and loads it back if your party is wiped out.
On the desktop builds, `LAST BALL` warns when a battle starts with one ball left, and `ITEM POPUPS` says what the bag
just gained.

`DISPLAY OPTIONS` opens a page with `STATUS BAR`, `SHADERS`, `OVERLAY`, `LIGHT COMPANION` and `DS RESOLUTION`.
`OVERLAY` draws a `DAISY` or `PIXEL` frame around the game's picture. `LIGHT COMPANION` redraws the companion every
other frame so its buttons stay quick on a slower machine. `FONT` picks the pixel font's normal or small size, and
`POKéMON PICTURES` shows or hides the party and Pokédex icons in the companion. `SWAP SCREENS` trades the top and
touch screens, `SINGLE SCREEN` shows one screen only, and `DS TOUCH SCREEN` stretches the touch screen over the whole
picture while it is peeked. `SPEED ON SCREEN`, in any game, puts the speed in the game's top-left corner while it isn't `1x`. `FOE IVS` adds the foe's IVs to its `FOE DETAILS` page, `BATTLE FOCUS` opens battle info when a battle
starts, and `JUMP TO BATTLE` takes the companion to `BATTLE` when a battle starts. The `TWEAKS` page on the desktop
DS core holds `JUMP TO BATTLE`; its `TAB ANIMATIONS` stays `N/A`. `GAME BUTTONS` and `HOTKEYS` show `IN MENU`; they
change in the host's own menu. `ONE-TAP MOVES`, `COMPANION LOOK`, `CHALLENGE ICONS` and
`TOUCH CONTROLS` stay `N/A` on the desktop cores, and `STYLUS SPEED` is `N/A` where the host has no pen cursor (Windows).

On the aarch64 builds the DS core is DSperate unless you set `DS CORE` to `MELONDS` (x86_64 has the same row), and DSperate has no wide
renderer: it draws only what the DS's own registers ask for, so there is no map to carry past the screens. `EXPAND`
still shapes the picture for the screen you have, and the game fills it. At the DS's own 4:3 that is the DS's own
picture, as `ORIGINAL` shows it; on a wide screen it takes the screen's shape, the game in the middle at its own
pixels and the room either side a glow spread from the game's own edges, dimming towards the screen's edge, so no
black bars are left. There is no `ZOOM` or `AUTO ZOOM IN` row with it, unlike with melonDS: both step the picture out
so more of the map shows in the room, and DSperate has no map to put there, so a step could only make the game
smaller. `EXPAND` alone keeps the game as large as the screen allows. The quick menu fills the same picture, so
opening it doesn't shrink a wide game back to a box. Set `DS CORE` to `MELONDS` and the handheld draws the wide
picture the desktop core draws, `ZOOM` and `AUTO ZOOM IN` included, at a much lower frame rate. A frontend that
doesn't say what screen it draws on, RetroArch included, keeps the DS's own picture.

Resizing the window, maximising it or going fullscreen lays the picture out again for the new size, so a 16:9 screen
gets the wide view rather than the bars the old window would have, and so does a window stretched across three 1080p
screens (16:3), its overworld drawn out to both sides. The picture is shown at a whole scale where one fits, so its
pixels stay sharp, and fills the window when one doesn't.

On a Windows PC or a Linux desktop (and the Steam Deck's Desktop Mode), press `F11` or `Alt` + `Enter` to go fullscreen
and back, or use `FULLSCREEN` in the `SCREEN` group of the companion's `SETTINGS` or the game list's. The window opens as
big as your screen comfortably allows the first time, and after that at the size and place you left it, maximised if it
was. In Game Mode and on handhelds the program always fills the screen, so the row isn't there.

### SIDE BARS

When the game doesn't fill the screen (`ASPECT` on `ORIGINAL`, a Game Boy game, or a DS game's two screens), the
companion's `SIDE BARS` row picks what's beside it, as in the app (see [Side bars](screen.md#side-bars)):

- `DEFAULT`: black beside a Game Boy Advance or Game Boy game, and the game's picture blurred behind a DS game's screens.
- `BLACK`: plain black, for every game.
- `MY PICTURES`: two pictures of your own. Put PNG files named `bar-left.png` and `bar-right.png` in the `look` folder
  inside the `pokedaisy` folder of your saves (`DATA/saves/pokedaisy/look`). With only one there, both sides show it.
  Each is cropped to fill its side, and when the room is above and below the game, `bar-left.png` goes on top. They're
  read when a game starts and when you pick `MY PICTURES`.

In another frontend, `MY PICTURES` fills only the room inside the core's own picture, such as around a Game Boy game or
between a DS game's screens; what's past the core's picture is the frontend's.

### STATUS BAR

The strip along the top of the game with its name, where you are, your money, the time and the battery is on to start
with. The game fits in the room under it, so nothing of it is cut off. With `EXPAND` on it can be drawn a step smaller to
fit, with more of the map round it. `STATUS BAR` in the `SCREEN` group of the companion's `SETTINGS` turns it off and
gives the game the whole screen.

### LOOK and FONT TYPE

The companion's `SETTINGS` has a `LOOK` group, as in the app: `DARK MODE`, `THEME` (the same ones as the game list's),
`IN GAME` and `FONT TYPE`, which picks the companion's letters: `PIXEL SMALL`, the app's smaller pixel font, to start with, or
`PIXEL` for the larger one the desktop version used before. The HUD and the quick menu keep their own.

`IN GAME` is `GAME COLORS` to start with: while you play, the companion's menus take the game's own colour (FireRed and
LeafGreen's gold, Emerald's, Ruby and Sapphire's orange, Unbound's purple, HeartGold and SoulSilver's green, Platinum's
blue, Black and White's teal, Black 2 and White 2's violet) and `THEME` is set aside, greyed, until you leave the game.
A game without colours of its own gets the default look. `MY THEME` keeps your `THEME` in your games too. The Game Boy
games keep their own black and white windows either way.

The game list's `SETTINGS` has the same `LOOK` group, with `CUSTOMIZE` and `VIEW` at the top:

- `CUSTOMIZE` walks you through the look one step at a time, as the app's does: `VIEW`, then `THEME` with `DARK MODE`,
  `IN A GAME` (`GAME COLORS` or `MY THEME`, the `IN GAME` row), `TEXT` (`FONT TYPE` and `FONT SIZE`), `TAB BAR` (which of the companion's tabs are on its bar: five at most, the rest
  under `MORE`), `PICTURES` (the two backgrounds below) and `BATTLE` (`GEN 4` or `GEN 5`, the companion's battle screen).
  Each pick changes the program at once. `ALL SET` says how many of the look's
  settings you changed: `KEEP IT` keeps them, `UNDO ALL` puts everything back as it was when you opened it.
- `VIEW` is `RETRO`, the pixel look, or `MODERN`, the app's smooth one: round cards with soft shadows, a blue band along
  the top, drawn icons and rounded letters, at the full sharpness of your screen. A new install starts on `MODERN`; if
  you had PokeDaisy before, you stay on `RETRO` until you change it. The companion in a game wears it too, in its
  window over the game or filling a small handheld screen, drawn at your screen's own sharpness. As in the app, a
  game's own art (the party slots, the bag, the map) stays as the game draws it. `VIEW`, `FONT TYPE` and `FONT SIZE` are in the companion's `SETTINGS` > `LOOK` too.
- `FONT TYPE` there also has `MODERN`, `SMOOTH` and `SMOOTH BOLD`, smooth letters for the game list in either view.
  `MODERN` puts on its own font, and going back to `RETRO` gives you the one you had before.
- `FONT SIZE` makes the letters smaller or larger, in the game list and the companion's window alike: `SMALL`, `MEDIUM`,
  `LARGE`, or one of the in-between sizes from 60% to 150%. Only the letters change, the rows stay where they are. The
  smooth fonts take any size. The pixel fonts stay sharp, so their letters grow in whole steps of your screen's pixels
  and stop short of the size you picked where the window is too small for it (`LARGE` shows from a window of about
  1920 by 1080).
- `DARK MODE` is `OFF`, `ON` or `AUTO`, which follows your computer's own light or dark setting (Windows, macOS and
  Linux desktops; a handheld stays light). A new install starts on `AUTO`.
- `APP BACKGROUND` is the app's `MY LOOK` picture behind the game list: pick a PNG file (up to 16 MB and 2048 pixels a
  side) and it fills the window behind your games and pages, cut to the window's shape. It's kept in the data folder's
  `look` folder, so your file can move or go. Pick the row again to go back to `DEFAULT`.
- `COMPANION BACKGROUND` puts a picture behind the companion's tabs in your games, in place of the game's own backdrop
  (the `BATTLE` tab keeps its own). Each pick of the row moves it on: `DEFAULT`, then `SAME AS APP` (the game list's
  picture, when you have one), then `MY PICTURE`, which asks for a PNG file each time (so you can change it), then back
  to `DEFAULT`, the picture removed. In `DARK MODE` the picture is dimmed, as in the app. It shows in every game the
  program plays, the DS and 3DS games included.
- `LANGUAGE` in the `APP` group picks the program's language; `AUTO` follows your computer's.

## Adding games

The `+` at the top of the game list opens `ADD GAMES`:

- `ADD A ROM FILE` puts one game in the list. It's played from where it is, never copied.
- `ADD A ROMS FOLDER` adds a folder with every game in it and in the folders inside it.
- `MANAGE ROMS FOLDERS` shows the folders you have, to add more or remove one.
- `PATCH A ROM` makes a patched copy of a game (the same tool as in `TOOLS`).
- `ADD A GAME KIT` takes a `.pdkit` file and shows whose it is before you add it. See [Game kits](game-kits.md).

### Open a game from its folder

A `.gba`, `.gb`, `.gbc`, `.nds` or `.3ds` file can open in PokeDaisy straight from your computer's file manager. On a Mac
that works from the start. On Windows and on a Linux desktop, turn on `SETTINGS` > `OPEN GAME FILES` first: PokeDaisy is
then one of the programs your file manager offers for those files. It doesn't take the place of a program you already
open them with, so pick PokeDaisy under **Open with** if another one starts. Turning the row off takes PokeDaisy out
again. If you move PokeDaisy to another folder, start it once from there.

You can also drop a game file on PokeDaisy's window. Either way the file stays where it is, and the game is in the list
from then on. If a game is already running, PokeDaisy asks before it leaves it: `CANCEL` keeps playing, and
`OPEN THE OTHER GAME` saves your place as `QUIT TO GAME LIST` does, then starts the new one. The row isn't there on
handhelds or in the Steam Deck's Game Mode.

### Find games again

The round arrow beside it looks for games again, after you copied some in while PokeDaisy was open.

The program's game list shows the `.gb`, `.gbc`, `.gba` and `.nds` files in the `roms` folder of its data folder (and, on
PortMaster, the firmware's folders above). On the x86_64 build it also shows GameCube discs (`.iso`, `.gcm`, `.ciso`,
`.rvz`, `.gcz` and `.wbfs`). A `.zip` with a game inside is listed too and stays zipped: PokeDaisy unpacks a
copy into the data folder's `unzipped` folder when you play it and keeps only the last one (the first time, a big game
takes a moment, and the list says so). Its save goes by the name of the game inside, as in RetroArch and the Android app:
`My Pack.zip` holding `My Game.gba` saves as `My Game.gba.sav`, and reads a `My Game.sav` you already have. A save under
the zip's own name (`My Pack.sav`) is used when there's none under the game's. A game that's there both loose and zipped
is listed once. `.7z` files have to be unpacked first.

A FireRed, LeafGreen, Emerald, Ruby or Sapphire ROM hack (or a new version of one) that PokeDaisy doesn't know yet is
read here the way the app reads it: once you have a Pokémon, PokeDaisy checks your party and the ROM's own names against
every game it knows and, when one clearly fits, reads the ROM as that game by itself. Before you have a Pokémon, a ROM
whose names are clearly one game's is read as it for now, until your party confirms it. When none fits, the companion
asks [**WHICH GAME IS THIS?**](supported-games.md#which-game-is-this) in place of `NOT SUPPORTED`, the likely ones
first and tagged `LIKELY`. It asks too when a guess still has no party to check after about ten minutes. The answer is kept for that ROM, and `SETTINGS` > `PLAYS AS` opens the list again. Your
party, bag and map show at once; `FLY`, the bag's `USE` and the battle buttons come the next time you start the game.
A [new version of a game PokeDaisy knows](supported-games.md#a-version-pokedaisy-hasnt-seen-of-a-game-it-knows), one
that keeps things elsewhere in memory, is read too, through the ROM's own code: your party, bag, map and battles, with
the parts tied to the old version (battle buttons, `USE`, `FLY`, the trainer card) left off.
A [newer hack PokeDaisy has never seen](supported-games.md#newer-hacks-pokedaisy-has-never-seen), built on the modern
engine, is read by itself as in the app: `PARTY`, `BAG` with your money, the place's name and the battle.
A game you picked is checked once PokeDaisy can read your party: if it doesn't fit, `WRONG GAME?` asks over the
companion, with the game it fits instead when one is clear, and you `PICK AGAIN` or `KEEP` it. The French, Italian and
Spanish builds of Unbound are always yours to pick.

## The game list

The game list is the app's library: `GAMES`, `TOOLS` and `SETTINGS` down the left, your games as covers (or a list)
beside them, and the views over them, each with how many games it holds: `ALL`, `FAVORITES`, `RECENT`, one per console
and `HACKS`.

The first time PokeDaisy starts, setup opens, a page at a time, as in the app. The first page welcomes you, with
`GET STARTED`, `IMPORT SETTINGS FILE` (a [settings file](#the-game-list) from another device: the one in the data
folder, or any you pick), `LANGUAGE` and `DARK MODE`. Then come the `ROMS FOLDERS` your games are in, with how many
games it found, and the folder for `GAME SAVES` (`CHOOSE FOLDER` picks each, as in [`SETTINGS`](#folders)), your `CONTROLLER` and `KEYBOARD` buttons, `GAME MEDIA` (signing in to ScreenScraper), `COVER ART` (your
SteamGridDB key, typed or pasted) and `MAKE IT YOURS`: `VIEW`, `FONT TYPE` and `THEME`, each changing the look as you
pick it. The D-pad moves between the buttons, `A` presses one, `B` or L goes back a page and R or START goes on.
`SKIP` leaves a page as it is, and `DONE` opens the list. Run it again from `SETTINGS` > `RUN SETUP`.

| Button | What it does |
| --- | --- |
| D-pad | Moves through the games. Up from the top row reaches the views and the header's buttons, left reaches the rail. |
| A | Plays the game. |
| B | The game's menu: `PLAY`, `FAVORITE` or `UNFAVORITE`, `CHEATS`, `IMPORT SAVE`, `RESTORE BACKUP`, `SAVE FOLDER`, `GBA SLOT` (Diamond, Pearl, Platinum, HeartGold and SoulSilver: see [A GBA game in the DS's second slot](save-trade.md#a-gba-game-in-the-dss-second-slot)), `TEXTURE PACK` (3DS games only: see [Texture packs](3ds-games.md#texture-packs)), `RENAME`, `REPLACE COVER`, `INFO` (the file, its folder and size, the console, its SHA-1 (not for DS and 3DS games) and where its save is, and the game's facts and story once you've signed in to [ScreenScraper](#covers-and-facts-from-screenscraper)) and `HIDE`, which takes it off the list until `SETTINGS` > `HIDDEN GAMES` puts every hidden game back. On a Linux desktop it also has `ADD TO DESKTOP`, which puts the game in your desktop's app menu, with its cover as the icon: picking it there starts PokeDaisy straight into the game. Where Steam is installed there's also `ADD TO STEAM`: see [Add a game to Steam](#add-a-game-to-steam). |
| Y | `SETTINGS`. |
| X | Switches between covers and a list. |
| L, R | The previous or next view. |
| START, or START and SELECT together, or Menu / Guide | Closes PokeDaisy (it asks first). |

With a mouse, a click plays a game, a right click opens its menu, and the wheel scrolls the list and leaves the picked
game where it was.

The header's magnifier (or A on it) opens `SEARCH`: type and the list keeps only the games whose name has those
letters. Enter or a click elsewhere leaves the field with the list still filtered, Escape clears it. On a Steam Deck in
Game Mode, Steam's keyboard comes up to type with, and B closes the field.
The game list speaks the language you pick in the companion's `SETTINGS` > `LANGUAGE`, as the companion does: English, French, German, Italian, Spanish, Portuguese, Japanese, Korean or Chinese. `AUTO` follows the game's language, else your computer's.

The header's first button opens `SORT BY`: `NAME`, `LAST PLAYED` or `DATE ADDED`; favorites always come first. A game
that turned up in the last day carries a green `NEW` tag (the games already there the first time aren't tagged). The
third one switches between covers and a list.

`IMPORT SAVE` puts another emulator's save into the game: pick a `.sav`, `.dsv` or `.srm` file. A GBA save from VisualBoyAdvance or My Boy! goes in as it is, `.sps`, `.xps` and `.gsv` exports too: PokeDaisy takes off what the emulator put around it, and turns away a file that isn't a save of that game. If half of the file is missing, it says so: check in the game that it's your latest save. A 3DS game's save is a file named `main`, so add `.sav` to a copy of it to pick it, and it has to be a save of that game. If the game already has a save, it asks first and keeps the old one in `saves/pokedaisy-backups`; the imported file becomes the game's own save, ready the next time you play it.

`SAVE FOLDER` gives the game its own saves folder, such as another emulator's: `CHANGE FOLDER` picks it, `USE DEFAULT` goes back to the saves folder. The game's save is copied there if that folder has none yet; the old one stays where it was. If the folder isn't there when you start the game (a drive that's unplugged), PokeDaisy says so and doesn't open the game, rather than starting it without its save. Backups stay in `saves/pokedaisy-backups`.

`RESTORE BACKUP` lists the copies of the game's save that PokeDaisy keeps in `saves/pokedaisy-backups` (one is made each time the game starts, the newest 10 kept), newest first by date and time. Pick one and it becomes the game's save again; the save it replaces is kept as a backup too, so you can go back.

`RENAME` gives the game a name of your own in the list. Type it and press Enter; Escape leaves it as it was. Clear the field and press Enter to get the game's own name back.

`REPLACE COVER` opens a window of covers to pick from, as in the app: with your SteamGridDB key, every icon SteamGridDB has for the game shows as it arrives, and `CHOOSE A PICTURE` takes a PNG file of your own instead. Your pick shows at once, in place of any cover PokeDaisy found. It's kept in the `covers` folder, so it stays until you pick another. On a small screen the menu lays its rows out in two columns.

The game's menu opens `CHEATS`, the app's own file for the game: `saves/pokedaisy/cheats/<ROM CRC32>.cheats`. `ALL CHEATS` is the master switch and each row under it is one code, `ON` or `OFF`: `A` flips it, `X` edits its name and code, `Y` adds a new one, `SELECT` removes the picked one and `B` closes the page. `TAB` switches between the name and the code while adding or editing, `ENTER` saves it. A DS game takes Action Replay DS codes (lines like `02000000 00000063`), on the melonDS core: turn on the companion's `CHEATS` for them to run. A DS game's list ends with `IMPORT FILE`: pick a cheat database (`usrcheat.dat`) and the game's own codes come in, switched off (see [A cheat database for DS games](cheats.md#a-cheat-database-for-ds-games)). RetroAchievements pause while any code runs.

A limited-time theme is announced once each season: when its dates come round, the library opens a small `... IS HERE` card with `WEAR IT` and `NOT NOW`, and the choice is remembered in the library's own settings. If you say yes, it remembers the year-round theme you had on, and puts it back once the season's window closes.
`SETTINGS` holds `CUSTOMIZE`, `VIEW`, `DARK MODE`, `THEME`, `IN GAME`, `FONT TYPE`, `FONT SIZE`, `APP BACKGROUND`, `COMPANION BACKGROUND` and `ASPECT` (shared with the companion in your games) and the program's own
`FULLSCREEN`, `LCD FILTER`, `FF SPEED`, `REWIND`, `FF MUSIC`, `SHARED SAVES`, `A/B BUTTONS`, `KEYBOARD`, the [`FOLDERS`](#folders) and
`WEB COMPANION`. A row with more than two choices opens a list of them with the one in use marked: pick another, or press `B` to leave it as it is. Where the window has room, the groups are tabs beside the list: click one, or press L and R, to go to
it. The search field over the list finds a row by its name, its value or its group: click it, press `SELECT` or type
`/`, then type (`B` or `Esc` clears it). `FULLSCREEN` fills the screen; pressing `F11` does the same at any time, in the game list or in a
game, and pressing it again goes back to the window at the size it had. On a computer, `INTERFACE SIZE` makes the text
and menus `SMALL`, `NORMAL` or `LARGE`. They keep that size however big the window is.
In `CONTROLS`, `BUTTON COLORS` paints the button
legend: `RED A` (red A, green B, blue X, yellow Y) or `GREEN A` (green A, red B, blue X, yellow Y). At the bottom,
`DISCORD STATUS` in `ONLINE` shows the game you're playing on your Discord profile (see [Discord status](discord-status.md)),
`VERSION` says which version you have and looks for a newer one when you pick it, `BETA UPDATES` offers [beta versions](install.md#beta-versions) too, and `LICENSES` shows the open source licences of PokeDaisy and everything it's
built from (L and R jump from one licence to the next; on Linux and Windows they're also in the `licenses`
folder beside the program). `TOOLS` opens the
save editor (Game Boy, GBA, DS and 3DS saves) and the save trader; `PATCH A ROM` asks first for a `.bps` file, then for the ROM it goes on,
then for the folder to put the patched copy in (it is named after the patch, and an existing file gets a number);
`COLLECTION` lists every Pokémon in your Game Boy, GBA, DS and 3DS saves; and `LINK PLAY` picks two to four GBA games,
writes a link file and starts them together. Every game is on the screen at once, two of them side by side
(one above the other in a narrow or square window) and three or four in a grid, with no companion or HUD while they're linked. Player 1 has your usual buttons. Player 2 has `WASD`, `K` / `L`, `U` / `I` and `O` / `P`; player 3 the
numpad (`8`, `5`, `4`, `6`, `0` for A, `.` for B, Enter and `+`); player 4 `T`, `G`, `H` and `J`,
`B` for A, `N` for B, `,` and `.`, and `[` and `]`.

**Typing.** Every text box takes your keyboard, and `Ctrl+V` (`Cmd+V` on a Mac) or its `PASTE` button pastes into it: a
search, a username, a password, a key, a name or a cheat code. If the last thing you used was a controller or a touch
screen, a keyboard comes up on the screen instead: the D-pad moves over its letters and `A` types one, `X` deletes, `Y` is
shift, START is done and `B` cancels. It has a `PASTE` key too. In Steam's Game Mode and on a Switch, theirs opens.

`PAL PARK` moves six Pokémon from a GBA save's boxes into a Gen 4 game's PC, and `POKé TRANSFER` moves six from a
Gen 4 save into a Gen 5 game's PC. Pick the game the Pokémon come from, tick six in its boxes, then pick the game they
go to and press `A`. The DS game needs its National Dex and six free places in its boxes, and they count as caught in
its Pokédex, as the real Pal Park and Poké Transfer make them. Both saves are backed up
before they change, as the save editor's are. The DS games' saves are the `.sav` files beside the `.nds` games in
`saves`; the Gen 4 game's held items go back into its bag when its Pokémon leave for Gen 5.

`SETTINGS FILE` keeps every setting in one file, to set up another computer or handheld the same way or to keep
before you start over. `EXPORT` writes it into the data folder as `pokedaisy-settings-` and the day's date, `.txt`.
Copy it into another device's data folder, then `IMPORT` there lists the settings files it finds, newest first: pick
one, your settings are replaced by its, and PokeDaisy starts again (on the Switch it closes and opens again by itself).
The settings you had are kept first as `BEFORE THE LAST IMPORT` in the same list, so you can go back. The file holds
the program's settings, the companion's (the GBA and Game Boy games' and the DS games'), each game's own settings,
your cheats, and the game list's views, favorites and names. The window's size and place stay the device's own, and a
games or saves folder the other device doesn't have is left as it was. Your RetroAchievements account, cloud sign-in
and cover key never go in it, nor your games, saves or save states. It isn't the app's settings file: the Android app
and this program each read their own.

`SEND A BUG REPORT` sends us the log of your last sessions, with a few words you type about what went wrong. `CRASH REPORTS` says what happens after a crash: on `ASK`
(how it starts) the game list asks once when you open PokeDaisy again, and `ALWAYS SEND THEM` there turns it to `ALWAYS`,
which sends the report by itself. `OFF` never asks or sends. What's in a report: see [Bug reports](troubleshooting.md#on-steam-deck-linux-and-windows).

**Covers.** A game shows the box art your firmware's scraper saved for it (EmulationStation's `images` folder beside the
games), and your favorites and last played games from that list come along too. A game without one gets its console's
picture until a cover is found. For the hacks, PokeDaisy can fetch covers from SteamGridDB, as the app does: put your
own SteamGridDB API key (from its Preferences, API) in a file named `steamgriddb-key.txt` in the data folder
(`ports/pokedaisy` on PortMaster). Each game is looked up once, and its cover is kept in the `covers` folder there;
when SteamGridDB can't be reached (no Wi-Fi), it tries again the next time you start PokeDaisy. On Windows this uses
the `curl` that comes with Windows 10 and 11. Delete a file in `covers` to have that game looked up again.

### Add a game to Steam

On Linux, the Steam Deck and Windows, a game can sit in your Steam library beside your other games. Picking it there
starts PokeDaisy straight into it, with the same saves as always.

1. Close Steam completely. On a Steam Deck do this in Desktop Mode, with Steam > Exit.
2. In PokeDaisy's game list, open the game's menu (`B`, or a right click) and pick `ADD TO STEAM`. For PokeDaisy itself,
   with its game list, pick `SETTINGS` > `ADD TO STEAM`.
3. Start Steam. The game is in your library, with the cover it has in PokeDaisy.

Steam has to be closed because it writes its list of games again when it closes, and would drop the new one. If it's
still open, PokeDaisy says so and changes nothing. In Game Mode Steam is always running, so use Desktop Mode.

Before it changes Steam's list, PokeDaisy keeps a copy of it in `steam-backups` in its data folder, the newest ten. Your
other shortcuts stay as they are. Picking `ADD TO STEAM` again for the same game doesn't add it twice. After you update
PokeDaisy to a file with another name, pick it again and Steam starts the new one. If you move your PokeDaisy folder or
the game, add the game again and remove the old one in Steam. A picture you chose for the game in Steam stays.

A game with no cover in PokeDaisy gets none in Steam: give it one with `REPLACE COVER` first. To take a game out again,
remove it in Steam. The rows only show where Steam is installed, and they aren't there on a Mac.

### Covers and facts from ScreenScraper

ScreenScraper.fr is a free site with box art and facts for almost every game. Make an account there, then pick
`SETTINGS` > `SCREENSCRAPER`, type your username and press Enter, then your password. PokeDaisy looks up your games one
at a time, as a free account allows, and the row counts them (`12 / 80`). Each game gets its box art as its cover, and its
release date, makers, genre, players and story in `INFO`.

A cover you picked with `REPLACE COVER`, or one your firmware's scraper saved, stays. Signed in, PokeDaisy asks
ScreenScraper first and SteamGridDB only for the games it doesn't know. A game it doesn't know is asked about again after
a week. If the day's requests run out, the rest come the next time you start PokeDaisy.

Pick the row again for `FETCH AGAIN`, which looks every game up once more, or `SIGN OUT`. Covers and facts you already have
stay. Your username and password are kept in `screenscraper.txt` in the data folder. The password can't be read there, so
the folder is safe to copy or share: on another computer you sign in again. A few handhelds have nowhere to keep the key to
it, and there the file holds the password as you typed it. Neither goes into a settings file or a bug report. The row is only in official builds, and the program
needs `curl`, as the other covers do.

**Filling the screen.** Games start on `EXPAND`, the picture rebuilt out to the screen's edges. `ASPECT` in `SETTINGS`
(or the companion's) switches back to `ORIGINAL`.

## GameCube games

On the x86_64 build, GameCube games play through Dolphin's libretro core, which isn't in the download: add it yourself.
Put `dolphin_libretro.so` next to `pokedaisy-linux`, and Dolphin's `Sys` folder from the same Dolphin build in a
`dolphin-emu` folder next to it (`dolphin-emu/Sys`). If you build PokeDaisy from its source, `linux/fetch-dolphin.sh`
downloads the build it was tried with and checks it. Then put the disc image (`.iso`, `.gcm`, `.ciso`, `.rvz`,
`.gcz` or `.wbfs`) in the `roms` folder and pick it from the list. They need a graphics card whose driver supports
OpenGL 3.3, and they are heavier than the handheld games: a slower PC may not keep up.

The companion does not read GameCube games yet. `PARTY`, `BAG`, `MAP` and the other tabs have nothing to show for them,
and `EXPAND` and the `HUD` stay off: the game draws its own picture.

While a GameCube game runs, `START+SELECT` opens the menu. `L3` opens a quick menu over the game for `FAST FORWARD`
on and off, `SAVE STATE` and `LOAD STATE`. Move with the D-pad or the left stick, press `A` to use the highlighted
one, and `B` or `L3` to close it. `DOLPHIN CORE` sets `ASPECT` to `16:9`, the default, or `4:3`. `16:9` widens the
3D view to fill a widescreen; the game's menus and text keep their 4:3 shape and are stretched across it. With `4:3`
the game keeps its own shape and a widescreen window shows bars at the sides. `RESOLUTION` sets how finely the game is
drawn: `1x` is the console's own, `2x` is the default, and `3x` is the sharpest and the hardest on the PC. A new
resolution is used the next time the game starts.

A GameCube game saves on Dolphin's memory card, inside the `saves` folder, under `User/GC`. Save states work as they do
for the other games. To use a memory card from another Dolphin setup, copy its card file there under the same name.

## 3DS games

The x86_64 program plays 3DS games (the handhelds' aarch64 builds don't: their chips are too slow for them): X and Y, Omega Ruby and Alpha Sapphire, Sun and Moon, Ultra Sun and Ultra
Moon, and hacks built on them. Their core, `pokedaisy_3ds_libretro.so`, comes in the download next to the others. Put a
decrypted `.3ds` file in the `roms` folder; it shows under `3DS` in the list. PokeDaisy comes with no console keys, so an
encrypted dump won't start. The games are drawn with Vulkan: your graphics driver needs it (Mesa's drivers and the
Steam Deck have it). Without Vulkan the core draws on the processor instead, which is too slow to play.

The companion, the `HUD`, `EXPAND` and `DS LAYOUT` work as in the Android app on one screen, and the mouse or a touch
screen is the stylus. [On a computer](3ds-games.md#on-a-computer) has the buttons and what's different. A 3DS game saves the way the console does, in the `saves` folder under `Azahar/sdmc`, and
its saves are copied to `pokedaisy-backups/3DS` before it opens. To bring a save from another emulator, start the game
once and save, close it, then put your `main` file over the new one in the game's `data/00000001` folder there.

## RetroAchievements

The x86_64 and aarch64 programs have RetroAchievements, as the app and the Windows build do. The game list's `RETRO`
page signs in, shows the current game's set and its progress, and turns `ACHIEVEMENT POPUPS` and `PROGRESS POPUPS` on
and off. The DS companion's `SETTINGS` has the same two rows, and the host keeps both in `ra.ini`. They are
softcore: save states and rewind are allowed. The password is not stored; the login token is kept in `ra.ini` in the
data folder. The program reaches the site through the `curl` program, the same one it uses for SteamGridDB covers, so
install `curl` if your distribution does not have it. `POCKET_RA_LOG=1` writes the server calls to the log.

## Use the companion in a browser

You can show the companion in a browser on a phone or tablet, and tap it there. Turn on `WEB COMPANION` in `SETTINGS` >
`ONLINE` (or in the game menu). Two rows appear under it: `OPEN IN A BROWSER` opens the page on this computer, and
`COPY ITS ADDRESS` shows the address, such as `http://192.168.1.20:8422/k7mq3xpd/`, and copies it when you pick it. Open
that address on a device on the same network. Type all of it: the letters at the end are a code that's new each time you turn `WEB COMPANION` on, and
the page doesn't open without it. The page shows the companion in the middle while a game runs, whether or not it is
open on the PC, with the game's controls around it. Taps work the companion without touching the game, and dragging a
list up or down scrolls it. `L` and `R` sit at the top corners, `FF`, `MENU` and `ZOOM` above the companion, a D-pad on
the left and `X`, `Y`, `A` and `B` on the right. `SELECT` and `START` sit below the companion. `FF` turns fast-forward
on and off, `MENU` opens the quick menu, and `ZOOM` moves to the next `EXPAND` step and back. Press and hold a button to
hold it in the game. While `FF` is on, the page keeps the last companion picture until you turn it off; the controls
still work. DS games show the companion too, for the games the DS core reads (Platinum, HeartGold and SoulSilver, Black
and White and their sequels). Anyone you give the whole address to can use it, so turn `WEB COMPANION` off when you are
done. On a distribution with a firewall, allow the program on the local network. On a phone or tablet you can add the
page to its home screen and open it from there. If the page is blank, start a game.

## Folders

`SETTINGS` > `FOLDERS` has a page for each:

| Row | What it does |
| --- | --- |
| `ROMS FOLDERS` | The folders your games are in, as many as 24, each with how many games it has, and any single ROM files you added. `ADD A ROMS FOLDER`, `ADD A ROM FILE` and `REFRESH` are under them. Pick a folder to `REMOVE` it: it only leaves the list, its files stay. |
| `GAME SAVES` | The folder saves go in. `CHANGE FOLDER` picks another and `USE DEFAULT` goes back to the data folder's `saves`. The saves you already have stay in the old folder, so copy them over to play on with them. |
| `ALSO LOOK IN` | Other emulators' save folders. A game with no save in `GAME SAVES` plays the one it finds here (`.sav` or `.srm`, by the game's file name) and saves right there. If both have one, the `GAME SAVES` copy is played. |
| `SAVE STATES` | The folder save states go in. The ones you have move along to it. If the new folder already has a file of the same name, that one is kept and yours stays in the old folder. |

With a mouse, a folder is picked in your system's own window (on Linux through `zenity` or `kdialog`, which most desktops
have). With a controller, and where there's no such window, PokeDaisy's own opens: the D-pad moves, left and right jump a
page, `A` opens a folder, `B` goes up one, and `USE THIS FOLDER` picks the one you're in.

Anything that takes a while (looking for games, unpacking a zip, patching, moving states) shows a bar with how far it is.

## Moving a save you already have

The program keeps a game's save in its data folder's `saves` folder, named after the ROM without its extension plus
`.sav`, the way the Android app and other emulators name it: for `FireRed.gba` that's `saves/FireRed.sav`, so one save
file works on all of them with no rename. If another ROM beside it has the same name (`FireRed.gb` next to
`FireRed.gba`), each keeps its whole file name instead, as in `saves/FireRed.gba.sav`, since a shared save could be
either game's. A save an older version made under the whole file name (`saves/FireRed.gba.sav`) is still used; if both
are there, the one written last wins. It's the game's own battery save, so a save from another emulator works, a
RetroArch `.srm` included once it ends in `.sav`. Keep a copy of your old save somewhere else first.

To play one save in both RetroArch and PokeDaisy on PortMaster, turn on `SHARED SAVES` in the game list's `SETTINGS`. A
game in the firmware's folders then uses RetroArch's save, and a DS game the one beside it. Gold, Silver and Crystal share
their clock too once RetroArch has played them with Gambatte or mGBA. A game with a save in PokeDaisy's `saves` folder
keeps that one until you move it out, and playing with the row off makes one. The row is there when PokeDaisy finds
RetroArch's settings and save folder, and only if RetroArch doesn't compress saves or sort them by core.

If a shared save can't be used (RetroArch compressed it, or another ROM beside the game has the same name), the game
doesn't open. Change that, or turn `SHARED SAVES` off.

When RetroArch keeps every console's saves in one folder, two games of different consoles with the same name
(`My Game.gb` in the Game Boy folder, `My Game.gba` in the GBA one) would both use `My Game.srm`, so neither shares: each
keeps its save in PokeDaisy's `saves` folder. A save in RetroArch's folder that's too big for the game (another console's)
is left alone the same way.

Don't have the same game open in both, and don't load an older save state after playing in the other: its save comes back
with the next save you make.

Before a game opens, PokeDaisy backs its save up into `saves/pokedaisy-backups` and keeps the newest 10 copies.
Save states are in `states` and belong to the core that made them: a GBA state from another emulator, or from the
other core, won't load.

## Controls

The program uses your controller's layout: the button on the right acts as the game's A and the one at the bottom
as B, as on a Nintendo controller. On ROCKNIX the buttons follow their labels instead, so the button marked A is A,
as long as the firmware's controller layout is Nintendo (its default). If that feels backwards on your device, set
`A/B BUTTONS` to `SWAPPED` in `SETTINGS`. If you set `A/B BUTTONS` to `SWAPPED` on ROCKNIX with an earlier version to
get A on the button marked A, set it back to `NORMAL`. Controllers can be plugged in or pulled out while you play.

On a keyboard: arrows move, Z is A, X is B, Enter is START, Backspace is SELECT, Q and E are L and R, 1 and 2 are L2 and
R2, 3 is L3, Tab is X and F is Y. Hold Space to fast forward and R to rewind, F2 saves a state, F4 loads it, and Escape opens the menu. Every one
of those keys can be changed in the menu's `KEYBOARD` page, or in the game list's `SETTINGS` > `KEYBOARD` before you start a game. For a handheld with only buttons, `CONTROLLER` gives each action a controller button instead; it sits under `KEYBOARD` in both places. A mouse or a touch screen reaches the companion and the HUD:
clicking a tab, the gear, a row or a button presses it, as `ENTER` on it would, and the wheel scrolls the list under the pointer in `BAG`, `DEX`, `GUIDE`, `SETTINGS` and the companion's other lists. You can also pull a list up or down, or drag its scroll bar, in the main window with the companion open and on the web companion.

On the game itself, a right click opens the menu, as Escape does, and another one closes it. Click a part of the HUD to
open it: a party Pokémon's summary, the map, the balls in your bag, the `BAG`, the game's `PC` or the wild Pokémon here.

The companion and the quick menu work as in the cores everywhere: X opens the [companion](companion.md), L3 opens the
quick menu over the game (PC, FLY, the keep-away spray, BIKE, WILD ENCOUNTERS, COMPANION), and both buttons can be
changed in the companion's `SETTINGS`. On a screen tall enough (about 550 pixels or more), the companion opens as a
window in the middle of the screen, over the game, which stays as big as it was and dimmed behind it, like the app's
companion window on one screen. The game keeps running under it (on Linux a DS game waits). Click the dimmed game
beside the window to close it. On a smaller screen the companion fills the screen, as before. When the quick menu has
more actions than fit round its circle with their names, it shows their pictures alone, with the name of the one
you're on in the middle. In the English FireRed and Emerald the quick menu also has `TAKE OFF`, to
[fly over the map](map.md#flying-over-the-map) on your Pokémon's bird (the companion's `MAP` has a `TAKE OFF` button
too). There `FLY` flies you over the map to the town you pick, unless `FLY STYLE` in the companion's `SETTINGS` is
`CLASSIC`, the game's own way. `FLY ON` swaps the bird for an air balloon, a helicopter or a zeppelin. `FLIGHT AREA`
keeps the flight to [places you've already been](map.md#where-you-can-fly) (`VISITED`, the default) or lets it go
`ANYWHERE`. The list of places is kept for each save, in `saves/pokedaisy/flight-area`. In the English FireRed,
LeafGreen, Ruby, Sapphire and Emerald the quick menu has [`FLASH`](controls.md#the-quick-menu) too, to light up a dark
cave once a Pokémon in your party knows the move; it's greyed out where it isn't dark. The
[HUD](hud.md) shows your party and a small map over the overworld (or, with `LAYOUT` on [`WINGS`](hud.md#on-linux-and-in-other-launchers), fills the black bars beside the game), and [EXPAND](screen.md#expand-more-of-the-map)
is `ASPECT` in the companion's `SETTINGS`, with `ZOOM` for even more of the map. The quick menu's tiles follow your HUD look, in two shades with an orange outline on the
one you're on, and the HUD's panels have a battle-style shadow, with an HP bar and room for a status tag on each
party Pokémon. In PokeDaisy's own program (Linux, Windows and the Mac) the HUD is drawn for your screen, with the app's full
pictures and the names on its buttons, from a small handheld to a 4K monitor. `SIZE` makes it smaller or bigger; on a
small screen two of its steps can look the same. In RetroArch or another frontend it's drawn into the game's own
pixels, so it's simpler there, and `SMALL` and `NORMAL` are the same size.

The companion's `SETTINGS` is the app's page, with its group tabs down the side: `GAME`, `FF / SPEED`, `SOUND`,
`GAMEPLAY`, `SCREENS`, `LOOK`, `COMPANION`, `CONTROLS` and `APP`. `GROUP TABS`, its first row, hides the tabs for a
wider list. As in the app, some rows sit on pages of their own, each opened by one row with an arrow at its end:
`QUALITY OF LIFE` in `GAMEPLAY` (the helpers, its row saying how many you have on), `BATTLE` in `COMPANION`,
`SPEED OPTIONS` in `FF / SPEED` and `DISPLAY OPTIONS` in the screen's group. `B` or a tap on the page's title brings
you back. `FF` turns the program's fast-forward on or off (as
the quick menu's tile does), `FF SPEED` sets its rate, `GAME VOLUME` and `MUTE GAME` its sound, and `REWIND` its rewind
buffer, so they do the same as the menu's rows and keep their values in `host.ini`. The `BATTLE` page has `BATTLE INFO`,
`BATTLE HINTS`, `BATTLE VIEW` (`BUTTONS`, `INFO` or `SUGGESTIONS`), `ONE-TAP MOVES`, `LAST BALL`, `BATTLE STYLE` and
`FOE IVS`; `COMPANION` has `TAB BAR`, `ACHIEVEMENT POPUPS` and `PROGRESS POPUPS`; `CONTROLS` has the quick menu's style, the buttons that
open the quick menu, the companion and the HUD's cursor; `APP` has `RESUME GAMES` and, in a core, `RESET SETTINGS` at the
top, then `VERSION` (this build's own), `TIPS`, `LANGUAGE`, `DISCORD`, `SEND A BUG REPORT` and `HELP`. `RESET SETTINGS` puts every companion setting
back after you confirm. `RESUME GAMES` saves a state when you leave a game and picks that game up there when you open it
again.
`TIPS` shows one short tip a few seconds after a game starts, a different one each time. `DISCORD`, `SEND A BUG REPORT`
and `HELP` open the server, the feedback page and this manual in your browser. A core that runs inside a launcher which
owns fast-forward, rewind and sound shows the same groups. The rows the desktop DS core cannot carry out stay `N/A`
instead of disappearing: `CHALLENGE ICONS`, `COMPANION LOOK`, `TOUCH CONTROLS`, `HIDE BATTLE MENU`, `TAB ANIMATIONS`,
and the ROM patches `FIELD POISON`, `FLY STYLE` and `RUN INDOORS`.
[`NO HMS NEEDED`](controls.md#no-hms-needed), [`LEVEL CAP`](controls.md#level-cap),
[`TRADE EVOS`](party.md#trade-evolutions), [`SHINY ODDS`](controls.md#shiny-odds), [`GAME CLOCK`](controls.md#game-clock)
(with `SEASON`) and `CHEATS` work on the melonDS core (`DS CORE` set to `MELONDS`) as they do in the app,
and say `N/A` on DSperate. `RESUME GAMES`, `TIPS` and the three
links say `N/A` too when that launcher does not offer them.

Click a group tab, or press Left to put the cursor on the tabs, Up and Down to pick one and A to open it: the list
jumps to that group's first setting. Right goes back to the rows.
The tab bar begins with a house chip: it opens `HOME`, the first tab, and closes any list or window over the companion.
`HOME` is the app's page: the six party slots (a tap opens that Pokémon's summary), the map (a tap opens `MAP` there),
the clock and battery, and a row of shortcuts to the tabs that start under `MORE`.
It takes one of the bar's five places; `BACK` from a page opened from `HOME` returns to it. The DS companion draws the same
`HOME` from its own save and map. In the
DS core, `SETTINGS`' groups are the same nine tabs down the left of the page; click one to jump to that group. The
DS rows sit in `SCREENS` and `COMPANION`, and the other groups keep the app's rows too: `GAME` shows the game, place
and money, `FF / SPEED` and `SOUND` set the host's fast-forward and volume (the same values as the menu's rows), and
rows the desktop core can't carry out say `N/A` instead of disappearing. On the Windows melonDS core, `STATUS BAR`
switches the strip over the game, `FPS / CPU` puts the frame rate and this app's CPU share in the game's top-right
corner, and `FF MUSIC` says what you hear in fast-forward: `STEADY` (the default) keeps the song playing at its own
speed, as on a GBA game, `SPED-UP` is the game's own sound run fast, and `OFF` is silence. Where the DS core is DSperate
the row is `FF AUDIO`, the game's own sound `ON` or `OFF`.

In a DS game the DS has every face and shoulder button, so L2 opens the companion and R2 switches the screens, and the
game starts on one screen. Where the DS core is melonDS (Windows, x86_64 Linux, or a handheld set to `MELONDS`):
[EXPAND](screen.md#expand-more-of-the-map) fills a wide window with the map past the screen's edges, as it does on
Android, and the companion opens over the running game: a tap of L2 opens it and closes it, and holding L2 for a
moment opens the quick menu (PC, FLY, the keep-away spray, WILD ENCOUNTERS, SAVE GAME, SAVE STATE, LOAD STATE, FF and the companion),
each through the game's
own menus. The companion keeps the game running, sound and all,
and reads the save live: `PARTY`, `BOXES` (with `WITHDRAW`, the full party's swap and `DEPOSIT`), the `POKéDEX`, the region map in the cartridge's own art, the bag, the guide, and its
`SETTINGS`, which keeps its own file in `saves/pokedaisy-ds`. `B` closes it, and `L` and `R` change tab. R2 shows the
touch screen until pressed again: floating over the game on `ONE SCREEN`, by itself in the other layouts. The HUD over a DS game works as it does over a GBA game: the party row,
the minimap, your Poké Balls, the keep-away spray's steps and the PC, BAG, WILD and COMPANION buttons, drawn over the
top screen and out of the way while the game shows text, a menu or a battle. `HUD` in its `SETTINGS` opens the same HUD
page as a GBA game's, with `LOOK`, `SIZE` (`SMALL`, `NORMAL` or `LARGE`) and which parts show. The quick menu's `HUD`
tile puts the cursor on it, and `HUD CURSOR BUTTON` gives it a button of its own: press it and the cursor goes to the
first part, the arrows move it, A opens that party slot's summary, the map, the bag, the guide or the game's PC, and B
puts the cursor away. The mouse works too: click a part of the HUD and it opens, click a quick menu tile to run it, and
click anywhere else on the quick menu to close it. In the companion, a click runs whatever it lands on, a tab, a row, a
button or the gear, as A does, a click on the map moves the selection to that spot, and the wheel moves the open list.
Its `SETTINGS` also has `WILD ENCOUNTERS`, `FLIGHT AREA` (`VISITED` or `ANYWHERE` for the quick menu's `FLY`, read from
this save) and `SHINY ALERT` (counts wild battles, says so and stops fast-forward when a shiny foe appears), and the
`BATTLE` tab's `BATTLE INFO`, `BATTLE HINTS`, `BATTLE VIEW`, `ONE-TAP MOVES`
and `BATTLE STYLE`. Where the DS core is melonDS, `DS CPU BOOST` and `EXP SHARE` join them; DSperate keeps
`AUTO BATTLES`. `BATTLE STRIP` and `BATTLE BUTTONS` work on both cores in the games the strip has a look for. On
Windows the mouse is the stylus, so `STYLUS SPEED` says `N/A`.
The `BATTLE` tab picks for you as it does over a GBA game: your move, `BAG`, `RUN`, and which Pokémon to send out, each
through the game's own menus. `INFO` shows how much of the foe's HP each move takes and marks the best one,
in double battles too. With `LAST BALL` on, a wild battle has the ball button that throws the ball
you threw last (see [Last ball](battle.md#last-ball)), and a Pokémon's `LEARN` page says which move to swap for a new one. `MINIMAL HUD`, `AUTO-RUN` and `SCREEN BUTTON` all work there. `DS CORE` says which core
is running, `DSPERATE` or `MELONDS`.

## The menu

Press START and SELECT together (or the Guide or Menu button, or Escape) to open the menu over the game. The game
pauses while it's open. Click a row to use it, and the mouse wheel moves the highlight through the rows; both work on
the menu's pages too.

| Row | What it does |
| --- | --- |
| `RESUME` | Back to the game. |
| `SAVE STATE`, `LOAD STATE` | `SLOT 0` of the companion's ten save-state slots. `LOAD STATE` asks first. Game Boy Advance states made before this version don't load. |
| `UNDO SAVE`, `UNDO LOAD` | There once you've saved over a state or loaded one from this menu or a hotkey: the state from before your last save, or the moment before your last load. They go when you close the game. |
| `SETTINGS` | Opens the companion's `SETTINGS`, at the program's own rows (below). |
| `HOTKEYS` | Buttons for fast-forward, rewind and states (below). |
| `KEYBOARD` | Which key does what (below). |
| `CONTROLLER` | Which controller button does what (below). |
| `DS CORE` | In a DS game, where both are there (the aarch64 packages and the [Switch](switch.md#ds-games)): `DSPERATE` or `MELONDS`, the core the next DS game opens with. Each core keeps its own save states. |
| `REWIND` | `ON` keeps the last 20 seconds or so to rewind through. |
| `FF SPEED` | How fast fast-forward goes: `MAX`, or 2x to 8x. |
| `REWIND` | `ON` keeps the last 20 seconds or so to rewind through. |
| `LCD FILTER` | A screen texture like a handheld's. |
| `GAME VOLUME` | 20% to 100%, in steps of 20. |
| `MUTE GAME` | `ON` or `OFF`. |
| `FULLSCREEN` | `ON` or `OFF`. `F11` does the same at any time, in a game or in the game list; press it again to go back to the window. |
| `SINGLE SCREEN`, `SWAP SCREENS` | With a second screen only: see [Two screens](#two-screens). |
| `A/B BUTTONS` | `NORMAL` or `SWAPPED`, for devices whose A and B are the other way round. |
| `DOLPHIN CORE` | GameCube games only: the picture's aspect and its internal resolution. |
| `WEB COMPANION` | `ON` or `OFF`: the companion in a browser on your network ([below](#use-the-companion-in-a-browser)). |
| `QUIT` | Leave the game (`QUIT TO GAME LIST` when you picked it from the list). It asks first. |

Every setting is also in the companion's `SETTINGS`, in the same groups and order as on Android. The program's own
rows sit in those groups too: `FF SPEED` and `REWIND` under `FF / SPEED`, `LCD FILTER` under `SCREEN`, `GAME VOLUME` and
`MUTE GAME` under `SOUND`, `A/B BUTTONS`, `KEYBOARD` and `HOTKEYS` under `CONTROLS`, and `WEB COMPANION` under `APP`.

The companion's `STATES` tab shows all ten slots. It isn't in the tab bar at first: find it under `MORE`, left of
the gear, or put it on the bar with `TAB BAR` in the companion's SETTINGS. Each slot shows when it was saved, with a
picture of the moment for slots you save from the tab; `SAVE` under a slot saves the game into it, and `LOAD` goes back
to it; `UNDO SAVE` puts the slot's previous contents back, and `UNDO LOAD` returns the game to where it was before the
last load. The `SAVE STATE` and `LOAD STATE` rows and hotkeys always use `SLOT 0`.

### Hotkeys

Hotkeys are buttons of their own to start with: pick a `MODIFIER` and they work only while you hold it, so their
buttons stay the game's the rest of the time. `HOTKEYS` gives these a button each:

- `FAST FORWARD`: the game runs fast while you hold the button. R2 to start with.
- `REWIND`: the game runs backwards while you hold the button, with `REWIND` set to `ON`. L2 to start with.
- `SAVE STATE` and `LOAD STATE`: one press each, into and from `SLOT 0` of the companion's `STATES` tab. Off to start with.
- `MODIFIER`: off to start with. Press SELECT, START or another assignable button in that row to require holding it for
  every hotkey; press SELECT again to turn it off. A modifier button never reaches the game.

Pick a row, then press the button you want. B cancels and SELECT turns the hotkey off. L1, R1, L2, R2, X, Y, either
stick's click and back buttons can be hotkeys; A, B, START, SELECT and the D-pad stay the game's. A button that
another hotkey had moves over to the new one, and the `MODIFIER` can't be a hotkey's button too.

DS games keep hotkeys of their own, also SELECT + R2 and SELECT + L2 to start with. With the `MODIFIER` off they move
to R3 and L3, since R2 and L2 alone are the DS's screen and companion buttons. On a Steam Deck, the back buttons reach
PokeDaisy only when Steam passes them on.

### Keyboard

`KEYBOARD` lists every action with the key it uses, and you can give any of them another key. Pick a row, then press
the key you want. Escape or B cancels, and Backspace or SELECT turns that row off. A key another row had moves to the one you picked.
A and B always keep a key, so you can't lock yourself out: they can't be turned off, and giving another row the key A
or B uses is refused. To move one, pick the A or B row and press the new key; the row that had it gets A's or B's old
key in return. Your
keys are kept in `host.ini` in the data folder, so they stay as you set them.

The keys it starts with are the ones above: Z for A, X for B, Enter for START, Backspace for SELECT, the arrows for
the D-pad, Q and E for L1 and R1, Tab for X, F for Y, 1 and 2 for L2 and R2, Escape for MENU, Space for fast forward,
R for rewind, F2 for saving a state, F4 for loading it and F11 for fullscreen.

While you pick a key the game doesn't see it, so Escape doesn't open the menu again and Enter doesn't press START.

## For advanced users

The program reads a few settings from the environment:

- `POCKET_FULLSCREEN=1` fills the screen, as `F11` and the `FULLSCREEN` row do.
- `POCKET_WINDOW=1280x800` opens a window of that size, to try a handheld's screen on a PC.
- `POCKET_DUAL_SCREEN=1` uses a second screen even where PokeDaisy wouldn't by itself, and `0` never does.
- `POCKET_SECOND_DISPLAY=0` or `1` picks the display the companion goes on, when it lands on the wrong one.
- `POCKET_SECOND_SCREEN=below` or `right` is for a firmware that joins both screens into one tall or wide picture: the
  game takes the first half and the companion the other.
- `POCKET_SECOND_TOUCH` is part of the path of the lower screen's touch device in `/sys`, when taps go to the wrong screen.
- `POCKET_SECOND_TURN=0`, `90`, `180` or `270` turns the lower screen's picture in ArmadaOS's Game Mode, when it's on its
  side or upside down.
- `POCKET_ROM_DIRS` adds folders to the game list, separated by colons.
- `POCKET_SAVE_DIRS` gives each of those folders a save folder for `SHARED SAVES`, in the same order, instead of looking
  in RetroArch's settings. Leave one empty to keep its saves in PokeDaisy.
- `POCKET_REWIND_MB` sets how much memory rewind may use (32 to start with).
- `POCKET_CORE_DIR` loads the cores from another folder.

To build it yourself, follow `linux/README.md` in the source repository.

## What isn't tested yet

- More devices
- PortMaster firmwares other than ROCKNIX
- DS games in the program on a TrimUI handheld
- Two screens on a handheld
- GameCube games on Linux
