---
title: Install on Windows
summary: Download PokeDaisy for Windows, start it, add your games, choose where they and your saves live, and bring your saves from another emulator.
section: start
order: 86
keywords: [windows, pc, windows 10, windows 11, exe, dll, zip, extract, smartscreen, windows protected your pc, run anyway, sdl2, desktop, rom folder, save folder, external drive, usb drive, gamecube, dolphin, iso, ciso, rvz, widescreen, 16:9, 4:3, aspect ratio, 3ds, nintendo 3ds, azahar, vulkan]
---

PokeDaisy also runs on a Windows PC: the same program as the [Linux version](linux.md), with the same companion, HUD,
quick menu and `EXPAND`, in a window you can resize, or make fullscreen with `F11`. It opens at 1280x720, a 16:9 window, so
`EXPAND` has room beside the game and a DS game can use its side-by-side wide layout. This page takes you from the
download to your first game.

> [!WARNING]
> The Windows version is new and in the betas only for now. Its menus are in English, and it has been tried on few
> PCs yet. If something goes wrong, [tell us](https://pokedaisy.com/feedback/#bug) which file and which PC you used.

## What you need

- **A 64-bit Windows PC.** Windows 10 or 11.
- **Your own games.** PokeDaisy comes with no games. Use ROMs you dumped yourself from cartridges you own: `.gba`,
  `.gb`, `.gbc` or `.nds` files, loose or zipped, and decrypted `.3ds` files: see [3DS games](#3ds-games). GameCube discs (`.iso`, `.gcm`, `.ciso`, `.rvz`) play too, as an extra that
  has no companion yet: see [GameCube games](#gamecube-games).

## Download and start it

1. Open the [Windows download on PokeDaisy's site](https://pokedaisy.com/#download-windows) and download
   `PokeDaisy-<version>-windows-x86_64.zip`.
2. Right click the zip, pick **Extract All** and extract it somewhere you can write to, for example a `PokeDaisy`
   folder in your Documents. Don't run it from inside the zip.
3. In that folder, make a folder called `roms` and copy your games into it. (PokeDaisy makes it the first time it
   starts, if you'd rather start it once first.)
4. Double click `PokeDaisy.exe`.

The first time, Windows may say **Windows protected your PC**, because the program isn't signed. Pick **More info**,
then **Run anyway**.

The game list opens: pick a game with the arrow keys or a controller's D-pad and press A (Z on a keyboard), or click
it. By default PokeDaisy keeps `roms`, `saves`, `states` and its settings in its own folder, next to `PokeDaisy.exe`.
You can choose other folders in `SETTINGS`: see [Choose folders on another drive](#choose-folders-on-another-drive).

The folder holds the program, its three cores and SDL2:

- `pokedaisy_gba_libretro.dll` plays Game Boy Advance games.
- `pokedaisy_gbc_libretro.dll` plays Game Boy and Game Boy Color games.
- `pokedaisy_ds_libretro.dll` plays DS games.

Keep them all together: PokeDaisy loads the cores from beside itself.

The controls, the menu and the companion work as on Linux: see [Linux, Steam Deck and handhelds](linux.md). Keep the
window at least 3:2 (16:9 is) for `EXPAND`: a narrow window leaves the game's own picture, and a DS game only widens
past 3:2.

In a Game Boy Advance game's `SETTINGS`, the `GAMEPLAY` group also has `AUTO REFILL`, `LOW HP BEEP`, `FIELD POISON`,
`SHINY ALERT`, `NO HMS NEEDED` and `EXP SHARE`, and `TURBO A` / `TURBO B` work in every GBA and Game Boy game. They work as
described for the companion (`EXP SHARE` shares the win across the party); the other rows show `N/A` where the game's code
isn't one of the shapes the patch knows. Game Boy games have most of these rows too, with `RUNNING SHOES` and more: see
[Linux, Steam Deck and handhelds](linux.md). GameCube games don't have them; the DS
companion has its own `SHINY ALERT`, `AUTO REFILL` and `EXP SHARE`, and its `FLIGHT AREA` chooses which towns `FLY` lists.
Its `ACHIEVEMENT POPUPS` and `PROGRESS POPUPS` rows are the same two the `RETRO` page turns on and off. The
companion's `APP` group has `RESUME GAMES`, which saves a state when you leave a game and picks it up there next time,
and `TIPS`, which shows one short tip a few seconds after a game starts. `DISCORD`, `SEND A BUG REPORT` and `HELP`
open the server, the feedback page and this manual in your browser. The `COMPANION` group also has `LAST BALL`, `FOE
IVS` and `BATTLE VIEW` (`BUTTONS`, `INFO` or `SUGGESTIONS`). The desktop DS rows work on Windows as on Linux:
`GAME SPEED` with `SPEED OPTIONS`, `AUDIO EFFECTS` and `CLICK SOUND`, `BOSS RETRY`, `LOW HP BEEP`, `ITEM POPUPS`,
`OVERLAY`, `LIGHT COMPANION`, `FONT`, `POKéMON PICTURES`, `BATTLE FOCUS`, `JUMP TO BATTLE`, `SWAP SCREENS`,
`SINGLE SCREEN` and `DS TOUCH SCREEN`. In a DS game the mouse is the stylus; with a controller, push the right stick
while the touch screen is showing and a cursor comes up over it, with `L2` as the stylus until the cursor goes three
seconds after you stop. `GAME BUTTONS` and `HOTKEYS` show `IN MENU`, where they are changed. `ONE-TAP MOVES`, `CHALLENGE
ICONS`, `COMPANION LOOK`, `STYLUS SPEED`, `TOUCH CONTROLS`, `HIDE BATTLE MENU`, `TAB ANIMATIONS`, `BATTLE BUTTONS` and
the ROM patches (`FIELD POISON`, `FLY STYLE`, `RUN INDOORS`) say `N/A` on the
Windows melonDS core. [`NO HMS NEEDED`](controls.md#no-hms-needed), [`LEVEL CAP`](controls.md#level-cap),
[`TRADE EVOS`](party.md#trade-evolutions), [`SHINY ODDS`](controls.md#shiny-odds) and
[`GAME CLOCK`](controls.md#game-clock) work there as in the app, in the original Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 (`LEVEL CAP` in the
English ones); with `NO HMS NEEDED` on, the companion's `FLY` takes any Pokémon too. `CHEATS` runs the game's Action Replay DS codes from the game list's `CHEATS` page.

## Open games from their folder

In PokeDaisy's game list, turn on `SETTINGS` > `OPEN GAME FILES`. Double click a `.gba`, `.gb`, `.gbc`, `.nds` or `.3ds`
file and it plays in PokeDaisy. If the file opens in another program, or Windows asks which one to use, right click it,
pick **Open with** and choose PokeDaisy. More about it is in
[Open a game from its folder](linux.md#open-a-game-from-its-folder).

## 3DS games

PokeDaisy plays the 3DS games: X and Y, Omega Ruby and Alpha Sapphire, Sun and Moon, Ultra Sun and Ultra Moon, and hacks
built on them. Their core, `pokedaisy_3ds_libretro.dll`, is in the zip next to the others. Put a decrypted `.3ds` file
in the ROM folder; it shows under `3DS` in the game list. PokeDaisy comes with no console keys, so an encrypted dump
won't start. The games are drawn with Vulkan, which the graphics drivers of most PCs from the last ten years have.

The companion, the `HUD`, `EXPAND` and `DS LAYOUT` work as in the Android app on one screen, and the mouse or a touch
screen is the stylus. [On a computer](3ds-games.md#on-a-computer) has the buttons and what's different. A 3DS game saves the way the console does, in the `saves` folder under `Azahar\sdmc`, and
its saves are copied to `pokedaisy-backups\3DS` before it opens. To bring a save from another emulator, start the game
once and save, close it, then put your `main` file over the new one in the game's `data\00000001` folder there.

## GameCube games

GameCube games play through Dolphin's libretro core, which isn't in the download: add it yourself. Put
`dolphin_libretro.dll` next to `PokeDaisy.exe`, and Dolphin's `Sys` folder from the same Dolphin build in a `dolphin-emu`
folder next to it (`dolphin-emu\Sys`). Then put the disc image (`.iso`, `.gcm`, `.ciso`, `.rvz`, `.gcz` or `.wbfs`) in
the ROM folder like any other game and pick it from the list. They need a graphics card whose driver supports OpenGL
3.3, and they are heavier than the handheld games: a slower PC may not keep up.

The companion does not read GameCube games yet. `PARTY`, `BAG`, `MAP` and the other tabs have nothing to show for them,
and `EXPAND` and the `HUD` stay off: the game draws its own picture.

While a GameCube game runs, `START+SELECT` opens the menu. `L3` opens a quick menu over the game for `FAST FORWARD`
on and off, `SAVE STATE` and `LOAD STATE`. Move with the D-pad or the left stick, press `A` to use the highlighted
one, and `B` or `L3` to close it. `DOLPHIN CORE` sets `ASPECT` to `16:9`, the default, or `4:3`. `16:9` widens the
3D view to fill a widescreen; the game's menus and text keep their 4:3 shape and are stretched
across it. With `4:3` the game keeps its own shape and a widescreen window shows bars at the sides. Pokémon XD uses the
game's own widescreen code, which keeps some areas from stretching for a moment the way Dolphin's widescreen hack can;
its aspect is used the next time the game starts. Other GameCube games use the hack and change at once. `RESOLUTION` sets
how finely the game is drawn: `1x` is the console's own, `2x` is the default, and `3x` is the sharpest and the hardest on
the PC. A new resolution is used the next time the game starts.

A GameCube game saves on Dolphin's memory card, inside the `saves` folder, under `User\GC`. Save states work as they do
for the other games. To use a memory card from another Dolphin setup, copy its card file there under the same name and
choose it in Dolphin's own settings, the way that setup named it.

## Bring your saves

A game's save is in the `saves` folder next to `roms`, or in the save folder you chose, named after the whole ROM file
name plus `.sav`: for `FireRed.gba` that's `saves\FireRed.gba.sav`. A save from another emulator works when you copy
it there under that name, a RetroArch `.srm` included. A save named after the ROM without its extension works too:
`saves\FireRed.sav` is used for `FireRed.gba` when `saves\FireRed.gba.sav` isn't there. Keep a copy of your old save
somewhere else first.

Before a game opens, PokeDaisy copies its save to `pokedaisy-backups` in the save folder and keeps the newest 10 copies,
so an older one is there if you need it. Save states from another emulator don't load.

## Choose folders on another drive

You can keep your games or their saves on another drive, including a USB drive, and leave the rest in PokeDaisy's own
folder.

1. Open `SETTINGS` on the game list.
2. Choose `ROMS FOLDER` or `SAVES FOLDER` under `FOLDERS`.
3. Windows' own folder window opens: pick the folder, on any drive, and choose **Select Folder**.

Once you've picked a folder, the row asks first: `CHOOSE A FOLDER` picks another, and `DEFAULT` goes back to PokeDaisy's
own `roms` or `saves` folder.

The game list reads the ROM folder again as soon as you choose it. Save states go in a `states` folder beside the save
folder, so they stay on the same drive. The two folders are separate: you can keep games on the drive and saves in
PokeDaisy's folder, or both on the drive.

Changing a folder does not move or delete the games and saves already in the old one. Copy them yourself if you want
them on the new drive. If the drive is not connected, the app cannot read the folder; connect it and choose the folder
again from `SETTINGS`.

Your companion settings (`THEME`, `LANGUAGE`, the HUD and the rest) are kept in a `pokedaisy` folder inside the save
folder. When the new save folder has none yet, PokeDaisy copies the old one there, so your settings come along. A save
folder that already has its own keeps it.

## Use the companion on another device

You can show the companion in a browser on a phone or tablet, and tap it there. The page is a second screen: it shows the companion while `WEB COMPANION` is on, whether or not the companion is open on the PC, and taps work it without touching the game. The other device only needs to be on the same network as the PC. On a phone or tablet you can add the page to its home screen and open it from there.

1. Open the `START+SELECT` menu and turn on `WEB COMPANION`. On the game list you can also turn it on in `SETTINGS`, at `WEB COMPANION` in the `ONLINE` group.
2. PokeDaisy shows an address such as `http://192.168.1.20:8422/k7mq3xpd/`. While it is on, `SETTINGS` has two more rows: `OPEN IN A BROWSER` opens the page on this PC, and `COPY ITS ADDRESS` shows the address and copies it. Type all of it: the letters at the end are a code that's new each time you turn `WEB COMPANION` on.
3. On the other device, open that address in any browser.
4. That is all: the page is live as soon as the game starts. It shows the companion in the middle, with the game's controls around it. You do not have to open the companion on the PC; the page works it either way. The PC keeps the game, and a tap on the page works the companion without pressing a game button. Tap the tabs along the bottom to switch pages, and drag a list up or down to scroll it.

The controls work the game from the browser. `L` and `R` sit at the top corners, `FF`, `MENU` and `ZOOM` above the companion, a D-pad on the left and `X`, `Y`, `A` and `B` on the right. `SELECT` and `START` sit below the companion. `FF` turns fast-forward on and off, `MENU` opens the quick menu, and `ZOOM` moves to the next `EXPAND` step and back. Press and hold a button to hold it in the game. While `FF` is on, the page keeps the last companion picture until you turn it off; the controls still work.

The code in the address keeps other devices and web pages out, but anyone you give the whole address to can use the companion while it is on, so turn `WEB COMPANION` off when you are done (the next time you turn it on, the code changes). The first time, Windows may ask whether to let PokeDaisy through the firewall: allow it on private networks. If the page is blank, start a game.

## Updating

When a newer version is out, PokeDaisy says so on the game list. Pick `UPDATE` and it downloads the new version, checks that it really comes from us, puts it in place and starts again. `LATER` asks again the next time you open PokeDaisy, and `RELEASE PAGE` opens the page with what's new.

You can also look yourself: in the game list's `SETTINGS`, pick `VERSION`. Turn `BETA UPDATES` on there to be offered [beta versions](install.md#beta-versions) too.

If the window has no `UPDATE` button, do it by hand: download the newer zip and extract it over the old folder. Your games, saves, states and settings aren't in the zip, so
they stay as they are.

## If something's wrong

- **Windows says a `.dll` is missing:** the files were split up. Extract the whole zip again into one folder and start
  `PokeDaisy.exe` from there.
- **Nothing opens, or it closes at once:** extract the zip to a folder you can write to (not `Program Files`), so
  PokeDaisy can make its `roms` and `saves` folders.
- **A game isn't listed:** it has to be right in the ROM folder (normally `roms`, or the folder you chose), not in a
  folder inside it, end in `.gba`, `.gb`, `.gbc`, `.nds`, `.iso`, `.gcm`, `.ciso` or `.rvz`, or be a `.zip` with one
  inside. `.7z` files have to be unpacked.
- **A GameCube game won't start:** check that `dolphin_libretro.dll` and the `dolphin-emu` folder sit next to
  `PokeDaisy.exe`, and that the PC's graphics driver supports OpenGL 3.3.
- **My save didn't load:** the save needs the ROM's whole file name with `.sav` added, or the ROM's name without its
  extension, in the save folder. Check `pokedaisy-backups` there for an older copy.
- **The controller does nothing:** SDL doesn't know it yet. Put a `gamecontrollerdb.txt` with its mapping in the
  folder, next to `roms`.

Still stuck? [Tell us](https://pokedaisy.com/feedback/#bug) which PC and file you used.
