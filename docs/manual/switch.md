---
title: Nintendo Switch (homebrew)
summary: "Install PokeDaisy on a Nintendo Switch that runs homebrew, where its games and saves go, and what it plays."
section: start
order: 82
keywords: [switch, nintendo switch, homebrew, nro, homebrew menu, hbmenu, joy-con, pro controller, ds, nds, docked, stylus, cursor, touch screen]
---

PokeDaisy runs on a Nintendo Switch that can start homebrew programs, as a program you open from the Homebrew Menu.
It plays Game Boy, Game Boy Color, Game Boy Advance and DS games with the companion beside them, like the
[Linux version](linux-install.md).

> [!WARNING]
> The Switch version is an early preview, in the betas for now. How well DS games run depends on the game and on your
> console. If something goes wrong, [tell us](https://pokedaisy.com/feedback/#bug) which game you played and how you
> opened PokeDaisy.

## Before you start

PokeDaisy doesn't explain how to set up a console to run homebrew, and doesn't link to anything that does. If your
console doesn't run homebrew already, this version isn't for you: the [Android app](install.md) and the
[Linux version](linux-install.md) play the same games.

Know the risks of a modified console before you use one. Nintendo can ban a modified console from its online services,
and Nintendo's user agreement says it can make a modified console stop working. Running homebrew is your own choice.

PokeDaisy for Switch comes with no games, no Switch firmware, no console keys and no patches. It never reads or changes
anything of the console's own, and it doesn't go online. It doesn't play Switch games.

PokeDaisy is free and open source. The licences of PokeDaisy and of everything it's built from are inside the program:
the game list's `SETTINGS` > `LICENSES`.

## Put it on the SD card

1. Download `pokedaisy.nro` from [PokeDaisy's site](https://pokedaisy.com/#download-switch).
2. Put the SD card in your computer and copy the file to the `switch/pokedaisy/` folder on it (make the folder if it
   isn't there).
3. Put your games in `switch/pokedaisy/DATA/roms/`: `.gb`, `.gbc`, `.gba` and `.nds` files, zipped or not. Folders
   inside it work too. Only games you dumped from your own cartridges.
4. Put the card back, open the Homebrew Menu and start PokeDaisy.

Opened from the Homebrew Menu over a game, PokeDaisy gets all the memory it can have. Opened another way it gets less,
and a DS game may not start: PokeDaisy says so once, the first time.

## Saves and states

Your saves are in `switch/pokedaisy/DATA/saves/`, named after the game, and your save states in
`switch/pokedaisy/DATA/states/`. A save from another emulator works if you copy it there under the game's name with
`.sav` at the end. Before a game starts, its save is copied to `DATA/saves/pokedaisy-backups/` first, the newest 10
different copies kept.

[Game kits](game-kits.md) for Game Boy Advance games go in `switch/pokedaisy/DATA/kits/`.

## DS games

A DS game shows both of its screens on the Switch's one, with the companion a button away, as in the
[Linux version](linux-install.md). In handheld mode, tap the touch screen's picture to use the stylus. Docked, or
whenever you'd rather not reach for the screen, push the right stick while the touch screen is showing (`ZR` brings it up when the game
doesn't): a cursor comes up over it, and `ZL` is the stylus (hold it to drag). The cursor goes after three seconds of not moving it, and
`ZL` opens the companion again. PokeDaisy
doesn't need the DS's own system files: if you have dumps of your own console's, put them (`bios7.bin`, `bios9.bin`,
`firmware.bin`) in `switch/pokedaisy/DATA/` and it uses them.

DS games start the fast way. If one didn't get going the last time, the next start takes a slower, safer way by
itself, and if that one didn't either, the slowest way once. Hold `L` while a DS game starts to choose the slowest way
yourself.

If DS games run slowly for you, there's a second DS emulator to try. With a DS game open, press `+` and `-` together,
open `DS CORE` and pick `DSPERATE`: the next DS game you open runs on it. It asks much less of the console than
`MELONDS`, the one PokeDaisy starts with, and leaves some things out: `EXPAND` has no extra map to show, and
`DS RESOLUTION` and `DS CPU BOOST` aren't there. It's new on the Switch and still being
tried. Save in the game before you change it: your saves work on both, but each keeps its own save states. If a game
doesn't get going on `DSPERATE`, the next start goes back to `MELONDS` by itself.

While a DS game runs, the console runs at its boost speed, the one it uses itself while a game loads (and in handheld
mode its graphics chip at its top handheld speed), and goes back when the game ends. It makes DS games smoother and
uses more battery. To turn it off, put `switch_boost=0` on a line of its own in `switch/pokedaisy/DATA/host.ini`.

`DS RESOLUTION` (the companion's SETTINGS) draws a DS game's 3D on the Switch's graphics chip, sharper than the DS
could, from `2x` up. On the Switch it's new and still being tried: if a game ever fails to get going with it, the next
start draws the 3D the usual way again and the row reads N/A until the next version of PokeDaisy. `ORIGINAL` is the
usual way.

Games' clocks (day and night, berries) follow the console's own date, time and time zone.

## Playing with the console upright

A grip that stands the console on its side makes its screen tall, as a phone's. Set `UPRIGHT SCREEN` to the side of the
console that's up, `LEFT SIDE UP` or `RIGHT SIDE UP`: it's in the game list's `SETTINGS`, in the `SCREEN` group, and in
the menu `+` and `-` open during a game. The picture turns right away, with the game in the upper half and the companion
in the lower one, there all the time and worked by touch. A DS game has its two screens one over the other, and the
`COMPANION` bar under the touch screen swaps it for the companion. The game list and the menus turn too.

`SWAP SCREENS` trades the two halves, and `SINGLE SCREEN` leaves the lower one empty and opens the companion over the
game. In the dock the TV gets the usual picture, and it turns again when you take the console out. The console's own
keyboard (`SEARCH`) and its messages stay sideways.

## Controls

The Joy-Con and the Pro Controller work as the game's buttons, with the companion and the menus on the same keys as the
Linux version (see [Linux: controls](linux-install.md)). Press `+` and `-` together for PokeDaisy's own menu. A
DS game opens its own menu with `X`; `+` is its START, which doesn't open it. The HOME button leaves to the console's
menu as in every program. The game list's SEARCH opens the console's own keyboard.

## Helping us test

If we ask you to try something on your console, we'll send you a `test-runs.txt` file. Put it in
`switch/pokedaisy/DATA/` on the SD card, start PokeDaisy once and leave it running: it plays each test by itself,
starting again between them, and goes back to the Homebrew Menu after the last one. If it stops or the console shows
an error, start PokeDaisy again: it notes which test stopped and goes on with the next.
Send us the `test-results` folder it leaves in `DATA` (the pictures, the timings and the logs). Nothing in it is sent
anywhere by itself. The tests use the games in your own `roms` folder; if one is missing, that test says `FAILED` in its
`summary.txt` and the others still run. The next time you start PokeDaisy it opens the game list as usual.

## What it doesn't do yet

- The other systems the Android app plays (3DS, GameCube and Wii, PC fan games).
- Game media and covers from the internet: it doesn't go online.
- The web companion on a phone.
