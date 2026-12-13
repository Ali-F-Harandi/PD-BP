---
title: Install on Windows
summary: Download PokeDaisy for Windows, start it, add your games, choose where they and your saves live, and bring your saves from another emulator.
section: start
order: 86
keywords: [windows, pc, windows 10, windows 11, exe, dll, zip, extract, smartscreen, windows protected your pc, run anyway, sdl2, desktop, rom folder, save folder, external drive, usb drive, gamecube, dolphin, iso, ciso, rvz, widescreen, 16:9, 4:3, aspect ratio]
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
  `.gb`, `.gbc` or `.nds` files, loose or zipped. GameCube discs (`.iso`, `.gcm`, `.ciso`, `.rvz`) play too, as an extra that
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
3. Pick a drive such as `DRIVE E:`, then open the folders you want. Choose `USE THIS FOLDER` when you are in the right
   one.

A (Z on a keyboard) opens the selected folder. B (X on a keyboard) goes up one folder. The `..` row is in every
folder, including the top of a drive; there it opens the list of drives. B on the drive list closes the browser. You
can also click a folder, and the mouse wheel scrolls the folder list.

The `DEFAULT` row above `..` puts this setting back to PokeDaisy's own `roms` or `saves` folder.
The `USE THIS FOLDER`, `DEFAULT` and `..` rows stay at the top while the folder list scrolls.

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

You can show the companion in a browser on a phone or tablet, and tap it there. The page is a second screen: it shows the companion while `WEB COMPANION` is on, whether or not the companion is open on the PC, and taps work it without touching the game. The other device only needs to be on the same network as the PC.

1. Open the `START+SELECT` menu and turn on `WEB COMPANION`. On the game list you can also turn it on in `SETTINGS`, at `WEB COMPANION` in the `APP` group.
2. PokeDaisy shows an address such as `http://192.168.1.20:8422/k7mq3xpd/`. While it is on, the `SETTINGS` row shows the same address. Type all of it: the letters at the end are a code that's new each time you turn `WEB COMPANION` on.
3. On the other device, open that address in any browser.
4. That is all: the page is live as soon as the game starts, and it fills the browser window with the companion alone. You do not have to open the companion on the PC. The PC keeps the game, and a tap on the page works the companion without pressing a game button.

The code in the address keeps other devices and web pages out, but anyone you give the whole address to can use the companion while it is on, so turn `WEB COMPANION` off when you are done (the next time you turn it on, the code changes). The first time, Windows may ask whether to let PokeDaisy through the firewall: allow it on private networks. If the page is blank, start a game.

## Updating

Download the newer zip and extract it over the old folder. Your games, saves, states and settings aren't in the zip, so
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
