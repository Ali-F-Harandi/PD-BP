---
title: Playing on iPhone and iPad
summary: What works the same on iPhone and iPad, how the screen, the controls and your files work there, and what isn't there yet.
section: start
order: 88
keywords: [ios, iphone, ipad, apple, portrait, landscape, keyboard, hardware keyboard, controller, files app, bindings, hotkeys, side panel, companion window, grip, not on ios, missing on ios]
---

PokeDaisy on iPhone and iPad is the same app as on Android: the same library, setup, companion, `SETTINGS`, HUD and
touch controls, reading the same games. This page covers what's particular to it. To install it, see
[Install on iPhone and iPad](ios-install.md).

> [!WARNING]
> The iPhone and iPad version is new and in the betas for now. If something goes wrong,
> [tell us](https://pokedaisy.com/feedback/#bug) which device and which game you used.

## What works the same

Everything below works as the rest of this manual describes, in the same games:

- **The companion's tabs**: `PARTY`, `BAG`, `BOXES`, `MAP`, `DEX`, `GUIDE`, `BATTLE`, `NUZLOCKE`, `ACHIEVEMENTS` and the
  rest, with the battle buttons, `ONE-TAP MOVES`, `BATTLE COACH`, `HINTS ON GAME`, `BATTLE STYLE` and
  `LAST BALL`.
- **The game's own services from the companion**: the bag's `USE`, `GIVE` and `TAKE`, the `PC` anywhere, `FLY` from
  the map with the game's own cut-in, `FREE FLIGHT` and the scenic `FLY STYLE`, the box moves (`SWAP`, `DEPOSIT`,
  `WITHDRAW`) and the Pokémon Center's `HEAL THE PARTY`, `NICKNAME`, `FORGET A MOVE` and `RELEARN A MOVE`.
- **The game screen**: `ASPECT` with `EXPAND` and `ZOOM`, `SHADERS` (`FILTER`, `GRID`, `GBA COLORS`, `UNLIT SCREEN`,
  `SMOOTHING`), `OVERLAY` with your own borders, `SIDE BARS`, the HUD and `BATTLE BUTTONS`.
- **The quick menu**: `PC`, `HEAL`, `FLY`, `TAKE OFF`, `FLASH`, the keep-away spray, `BIKE`, `ROD`, `WILD`, `SAVE GAME`, the current
  state's save and load, `FF` and `TURBO A` where the game supports them, and `SOFT RESET` in GBA and Game Boy games
  (it asks first). In a DS game whose touch screen floats over the game, `TOUCH SCREEN` brings it up or closes it.
- **Speed and sound**: `FF`, `FF MODE`, `SCENE SPEEDS`, `GAME SPEED`, `REWIND` and `FF MUSIC`. On iPhone and iPad
  `FF MUSIC` starts on `SPED-UP`; pick `STEADY` to keep the music at its own tempo.
- **Quality of life**: `WILD ENCOUNTERS`, `INSTANT TEXT`, `AUTO-RUN`, `RUN INDOORS`, `AUTO REFILL`, `NO HMS NEEDED`,
  `EXP SHARE`, `LEVEL CAP`, `TRADE EVOS`, `SHINY ODDS`, `SHINY ALERT`, `BOSS RETRY`, `LOW HP BEEP` and `FIELD POISON`.
- **Makeover**: `PLAYER LOOK`, `RIVAL LOOK`, `TEXT LOOK`, `FOLLOWER`, `RIDE ON` and `DAY AND NIGHT`. Their pictures come
  from the games in your library, as on Android, so add the game a look comes from first.
- **The library's tools**: `PATCH A ROM`, `CHEATS` for GBA and DS games (typed in, or a RetroArch `.cht` or mGBA `.cheats` file
  from Files), `SAVE EDITOR`, `TRADE SAVES`, `COLLECTION` and `MISSING` for your Game Boy, GBA and DS saves, `PAL PARK`,
  `POKé TRANSFER`, `LOOK AT A SAVE`, `LINK PLAY`, a game's `INFO`, and RetroAchievements (in the library's `SETTINGS`).
- **DS games**: both screens in every `DS LAYOUT`, the touch screen floating in when the game wants it, the stylus by
  touch, and the DS's `BATTLE BUTTONS`.
- **Tips**: the feature tips show over the game, once the field is calm.
- **Crash reports**: off until you turn `CRASH REPORTS` on in the library's `SETTINGS`. The app asks once, after a few
  days (see [what PokeDaisy sends](troubleshooting.md#what-does-pokedaisy-send-over-the-internet)).

A game whose code PokeDaisy doesn't recognise shows `N/A` on the rows that need it, as on Android. Some rows show
`N/A` for a moment while a game opens and its code is checked.

## Upright or sideways

Held **upright**, the game is at the top and the companion under it. Drag the grip on the companion's top edge to make
it bigger or smaller, or tap the grip to step through its sizes and hide it. The grip stays when the companion is
hidden, so you can bring it back.

Held **sideways**, the companion starts as a panel beside the game. Drag the padlock tab to change its width, tap it to
lock or unlock the panel, and use the tabs on the edges to close it and open it again. `COMPANION VIEW`, in the
companion's `SETTINGS`, swaps the panel for a window over the game (see [Screens and devices](devices.md)). The game
keeps running under the window. Tap outside it or its X to close it. With a controller, `B` goes back (and closes the
window when there's nothing left to go back from), `START` closes it, `L` and `R` change tabs, and the D-pad and `A`
move through the window and press what's picked. A button you were holding when the window closed reaches the game again
once you let go of it.

PokeDaisy remembers the panel's width, the companion's size and whether the panel was locked.

## Touch controls

The companion's `SETTINGS` > `TOUCH CONTROLS` has the same layouts, sizes, looks, colours and D-pad options as on
Android, and `EDIT LAYOUT` the same editor (it pauses the game while you move things). Upright and sideways keep a layout
each. You can open `TOUCH CONTROLS` from the library's `SETTINGS` too, with no game running, to set them up before you
play. `IMPORT SKIN` takes a Delta skin from Files.

`EXTRA BUTTONS` adds `FF`, `QUICK MENU`, `TURBO A`, `TURBO B`, `SAVE STATE`, `LOAD STATE` and `REWIND`, and `X AND Y`
adds two buttons that press whatever you bound X and Y to. `SHOW` on `AUTO` hides the controls while a controller is
connected.

## Controllers and keyboards

A Bluetooth controller (an Xbox, PlayStation or MFi pad) or a hardware keyboard plays the game as soon as it's
connected. On a keyboard, `X` is A, `Z` is B, `A` and `S` are L and R, `Return` is START, and `Backspace` or the right
`Shift` is SELECT. A controller's shoulder buttons and triggers press L and R.

`GAME BUTTONS` rebinds them the same way as on Android: tap a row, then press the key you want for it (`CANCEL` or
`Escape` leaves it as it was). The D-pad and the left stick always move.

`HOTKEYS` starts off on iPhone and iPad, so your triggers keep pressing L and R. Turn it on for the speed, save state,
slot, `EXIT GAME`, `RESTART GAME`, `COMPANION`, `QUICK MENU`, `ZOOM`, `SOFT RESET`, `CLOSE APP`, `FREE FLIGHT`, `MUTE`
and `REWIND HOLD` shortcuts, and in a DS game `TOUCH SCREEN` and `DS LAYOUT` (the defaults are in
[Controls](controls.md#hotkeys)). While you type in a text box, its keys go to the text box, not the game.

Your bindings are kept in Files, in `PokeDaisy/bindings/controls.properties` and `hotkeys.properties`. They use the same
key names as Android, so you can copy them from one to the other.

## Your files

Everything PokeDaisy keeps is in the Files app, under **On My iPhone** (or **On My iPad**) > **PokeDaisy**:

- `roms`: your games. The library's **+** copies the games you pick into it.
- `saves`: the battery saves, named after each game, and `saves/pokedaisy-backups`, a copy of a save made before a game
  starts and before a state is loaded (the newest ten different ones). `RESTORE BACKUP` in a game's menu lists them, with
  the dated copies `LOAD SAVE` keeps. The ones you [name](saves.md#name-a-backup-to-keep-it) are in
  `saves/pokedaisy-backups/named` and stay until you delete them.
- `states`: your save states and the resume snapshots.
- `bindings`: your buttons and hotkeys.

`RESUME GAMES` works as on Android: a game opens where you left it only while its save file still matches, and starts
from the save file otherwise. `LOAD SAVE` and `RESTART GAME` always start from the save file. Keep saving in the game's
own menu too.

## Not on iPhone and iPad yet

Some of Android's features haven't come over yet:

- 3DS games, GameCube and Wii games, and PC fan games.
- Linking ROMs folders (games are copied in from Files instead) and cover art downloads.
- `GAME CLOCK`, `OTHER VERSION`, `HIDE BATTLE MENU`, `DS 60 FPS`, `DS CORE`, `EXPAND MENUS`, `SPEED ON SCREEN`, the
  built-in cheats and `RANDOMIZE`.
- `SWAP SCREENS` and the dual-screen launcher, which need a second screen. (iPhone Duo does have `FOLD LAYOUT`
  and `TABLETOP CONTROLS`: see [Folding phones](devices.md#folding-phones).)
- The library's `INFO` doesn't offer `PICK A GAME`. A game PokeDaisy doesn't know still asks `WHICH GAME IS THIS?` in the
  companion, and `PLAYS AS` in the companion's `SETTINGS` changes your answer (see [Supported games](supported-games.md)).
