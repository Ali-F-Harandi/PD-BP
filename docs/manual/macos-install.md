---
title: Install on a Mac, Apple silicon or Intel
summary: Download PokeDaisy for macOS, open it the first time, add your games and bring your saves from another emulator.
section: start
order: 87
keywords: [mac, macos, 3ds on mac, 3ds, nintendo 3ds, azahar, vulkan, moltenvk, macbook, imac, mac mini, apple silicon, m1, m2, m3, m4, intel mac, app, zip, gatekeeper, cannot be opened, unidentified developer, open anyway, application support, rom folder, save folder, retina]
---

PokeDaisy also runs on a Mac: the same program as the [Linux](linux.md) and [Windows](windows-install.md) versions, with
the same companion, HUD, quick menu and `EXPAND`, in a window you can resize or make fullscreen with `F11` (or the
window's green button). One download runs on Apple silicon and Intel Macs. It also plays 3DS games: see
[3DS games](#3ds-games).

> [!WARNING]
> The Mac version is new and in the betas only for now. If something goes wrong, [tell us](https://pokedaisy.com/feedback/#bug)
> which Mac and which macOS you used.

## What you need

- **A Mac on macOS 12 (Monterey) or newer.** Apple silicon (M1 and later) or Intel.
- **Your own games.** PokeDaisy comes with no games. Use ROMs you dumped yourself from cartridges you own: `.gba`,
  `.gb`, `.gbc` or `.nds` files, loose or zipped, and decrypted `.3ds` files for 3DS games.

## Download and open it

1. Open the [Mac download on PokeDaisy's site](https://pokedaisy.com/#download-macos) and download
   `PokeDaisy-<version>-macos.zip`.
2. Double click the zip. Drag `PokeDaisy` (the app it unpacks) into your `Applications` folder.
3. The first time, right click (or Control click) `PokeDaisy` in `Applications` and pick **Open**, then **Open** again.

macOS asks first because the app isn't signed with an Apple developer account yet. If it says the app **cannot be
opened** and offers no **Open** button, open **System Settings**, go to **Privacy & Security**, scroll down and click
**Open Anyway** beside PokeDaisy. After that first time it opens like any other app.

## Add your games

PokeDaisy keeps its games, saves, save states and settings in its own folder in your user Library:
`~/Library/Application Support/PokeDaisy`. To get there, open Finder, pick **Go** > **Go to Folder** in the menu bar,
type `~/Library/Application Support/PokeDaisy` and press Return. Copy your games into the `roms` folder there (PokeDaisy
makes it the first time it starts), then open the game list again.

To keep your games somewhere else, such as your Documents folder or an external drive, open `SETTINGS` on the game list
and pick `ROMS FOLDER` under `FOLDERS`: the Mac's own folder window opens, with your drives in its sidebar. `SAVES FOLDER`
does the same for the saves. Picking either again offers `DEFAULT`, which goes back to PokeDaisy's own folder.

The game list opens when PokeDaisy starts: pick a game with the arrow keys or a controller's D-pad and press A (Z on a
keyboard), or click it. The controls, the menu and the companion work as on Linux: see
[Linux, Steam Deck and handhelds](linux.md). Keep the window at least 3:2 (16:9 is) for `EXPAND`: a narrow window
leaves the game's own picture, and a DS game only widens past 3:2. In a DS game the mouse is the stylus.

### Open a game from Finder

Double click a `.gba`, `.gb`, `.gbc`, `.nds` or `.3ds` file in Finder to play it in PokeDaisy, or drop it on PokeDaisy's
window. The file stays where it is, and the game is in the list from then on. If another game is running, PokeDaisy asks
before it leaves it.

If the file opens in another app, hold Control and click it, then pick **Open With** > **PokeDaisy**. To make that stick
for every file of its kind, pick **Get Info** instead, choose PokeDaisy under **Open with** and click **Change All**.

## 3DS games

PokeDaisy plays the 3DS games too: X and Y, Omega Ruby and Alpha Sapphire, Sun and Moon, and Ultra Sun and Ultra Moon,
and hacks built on them. Put the `.3ds` file in the ROM folder like any other game; it shows under `3DS` in the game
list. The game has to be a decrypted dump: PokeDaisy comes with no console keys and can't play an encrypted one.
PokeDaisy draws 3DS games on your Mac's graphics chip.

The companion, the `HUD`, `EXPAND` and `DS LAYOUT` work as in the Android app on one screen, and the mouse is the stylus.
[On a computer](3ds-games.md#on-a-computer) has the buttons and what's different.

A 3DS game keeps its save the way the console does, on a memory card of its own: in the save folder, under `Azahar`,
then `sdmc`. To bring a save from another emulator or from your 3DS, copy the game's save file (`main`) into its
folder there: `Azahar/sdmc/Nintendo 3DS/` then two folders of zeros, then `title/00040000/` and the game's own folder
(`00055d00` for X, `00055e00` for Y, `0011c400` for Omega Ruby, `0011c500` for Alpha Sapphire, `00164800` for Sun,
`00175e00` for Moon, `001b5000` for Ultra Sun, `001b5100` for Ultra Moon), then `data/00000001/`. The easiest way to get
the folders right is to start the game once, make a new save in it, close it, and put your `main` over the new one.
Before a 3DS game opens, PokeDaisy copies its saves to `pokedaisy-backups/3DS` in the save folder, the newest 10 of
each.

## Bring your saves

A game's save is in the `saves` folder next to `roms`, or in the save folder you chose, named after the whole ROM file
name plus `.sav`: for `FireRed.gba` that's `saves/FireRed.gba.sav`. A save from another emulator works when you copy it
there under that name, a RetroArch `.srm` included. A save named after the ROM without its extension works too. The
game list's `IMPORT SAVE` opens the Mac's own file window to pick one. Keep a copy of your old save somewhere else
first.

Before a game opens, PokeDaisy copies its save to `pokedaisy-backups` in the save folder and keeps the newest 10
copies, so an older one is there if you need it. Save states from another emulator don't load.

## Updating

When a newer version is out, PokeDaisy says so on the game list. Pick `UPDATE` and it downloads the new version, checks that it really comes from us, puts it in place and starts again. `LATER` asks again the next time you open PokeDaisy, and `RELEASE PAGE` opens the page with what's new.

You can also look yourself: in the game list's `SETTINGS`, pick `VERSION`. Turn `BETA UPDATES` on there to be offered [beta versions](install.md#beta-versions) too.

If the window has no `UPDATE` button, do it by hand: download the newer zip, unpack it and drag the new `PokeDaisy` into `Applications` over the old one. Your games, saves,
states and settings are in your Library folder, not in the app, so they stay as they are. The first start of a new
version may ask again, as above.

## If something's wrong

- **macOS says PokeDaisy is damaged:** the zip was unpacked by a tool that dropped part of the app. Unpack it again by
  double clicking it in Finder.
- **A game isn't listed:** it has to be in the ROM folder or a folder inside it, end in `.gba`, `.gb`,
  `.gbc`, `.nds` or `.3ds`, or be a `.zip` with one inside (not a 3DS game: unzip those). `.7z` files have to be
  unpacked.
- **A 3DS game says it's encrypted:** it was dumped without being decrypted. Dump it again decrypted; PokeDaisy can't
  decrypt it.
- **My save didn't load:** the save needs the ROM's whole file name with `.sav` added, or the ROM's name without its
  extension, in the save folder. Check `pokedaisy-backups` there for an older copy.
- **The controller does nothing:** SDL doesn't know it yet. Put a `gamecontrollerdb.txt` with its mapping in
  `~/Library/Application Support/PokeDaisy`, next to `roms`.

Still stuck? [Tell us](https://pokedaisy.com/feedback/#bug) which Mac and macOS you used.
