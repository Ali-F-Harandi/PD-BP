---
title: 3DS games
summary: "Which Nintendo 3DS games play in the Android app, what you need, where their saves go, and what the companion shows for them."
section: player
order: 14
keywords: [3ds, nintendo 3ds, n3ds, citra, azahar, pokemon x, pokemon y, omega ruby, alpha sapphire, sun, moon, x legacy, y legacy, texture pack, .3ds, .cci, .cxi, .zcci, compressed, decrypted]
---

PokeDaisy plays a few Nintendo 3DS games, with the companion beside them like any other game.

3DS games are in the **Android app only**. The Linux, Windows, iPhone / iPad and 3DS homebrew versions of PokeDaisy
don't play them.

## Which games

- Pokémon X and Pokémon Y, the US carts.
- Pokémon Omega Ruby and Pokémon Alpha Sapphire, the US carts (revision 2).
- Pokémon Sun and Pokémon Moon, the US carts.
- X Legacy and Y Legacy (version 1.0), the hacks, made from your own X or Y with `PATCH A ROM` (see
  [X Legacy and Y Legacy](#x-legacy-and-y-legacy)).

A US cart holds the game in several languages, and the game plays in the one your save picked.

## What you need

- An Android device with Android 10 or newer and a 64-bit processor. 3DS games don't play on older or 32-bit devices.
- A dump of your own cart as a `.3ds`, `.cci` or `.cxi` file, **decrypted**. An encrypted dump shows as `NOT SUPPORTED` in the
  library, and starting it says `ENCRYPTED 3DS GAME`. PokeDaisy never comes with a game or a console's keys, and it doesn't need any keys: a decrypted dump plays
  as it is. A dump compressed with Azahar (`.zcci`) plays too, and takes less space.
- The file unzipped, in one of your linked ROMs folders (see [Link your ROMs folders](library.md#link-your-roms-folders)).
  A 3DS game is played where it is, never copied, so it can be several gigabytes. Picking one with `ADD A ROM FILE`
  links the folder it's in for you.

The first time you start a 3DS game, PokeDaisy asks to download the part of the app that plays them (about 10 MB). It
isn't in the app's own download, so the app stays small for everyone who doesn't play 3DS games. Tap `DOWNLOAD` and the
game starts once it's in. It's kept, and downloaded again only after an app update. Start your first 3DS game from the
library: started from another app (a frontend) before that, PokeDaisy goes back and says so.

The first start of a game takes a little longer, and the first minutes can stutter now and then while the game's
pictures are prepared for your device. That goes away as you play.

## Saves and backups

A 3DS game keeps its save in the 3DS folder, in the folders the 3DS itself uses on its SD card. Unless you pick
another one (see [Keep 3DS saves in a folder of your own](#keep-3ds-saves-in-a-folder-of-your-own)), that's in
PokeDaisy's files:

`Android/data/com.pokedaisy.app/files/n3ds/sdmc/Nintendo 3DS/00000000000000000000000000000000/00000000000000000000000000000000/title/00040000/<game>/data/00000001/main`

where `<game>` is the game's own folder name:

| Game | Folder |
| --- | --- |
| Pokémon X | `00055d00` |
| Pokémon Y | `00055e00` |
| Pokémon Omega Ruby | `0011c400` |
| Pokémon Alpha Sapphire | `0011c500` |
| Pokémon Sun | `00164800` |
| Pokémon Moon | `00175e00` |
| X Legacy | `0e4c3100` |
| Y Legacy | `0e4c3200` |

To bring a save from another emulator or your console, long-press the game in the library, tap `LOAD SAVE` and pick
your `main` file: PokeDaisy checks it's a save of that game and puts it in the right folder, keeping your current save
in `n3ds/backups/` first. You can also close the game and put the `main` file there yourself (make the folders if they
aren't there yet). A new game makes its own save there the first time you save in it.
A 3DS game has no `SAVE FOLDER`, and `GAME SAVES` in the settings doesn't move its save: it's always that `main` file
(the game's `INFO` shows where), so `LOAD SAVE` and `EXPORT SAVE` are how you bring one in or take a copy out.

### Keep 3DS saves in a folder of your own

Android hides the app's own files from most file managers and from other apps, such as save editors. To keep your 3DS
saves where you can reach them, open Settings > `FOLDERS` > `3DS DATA`, tap `CHANGE FOLDER` and pick a folder. Everything
in the 3DS folder is copied there (your saves, their backups and texture packs), and PokeDaisy starts again to use it.
`USE DEFAULT` goes back to the app's own folder the same way.

To play with the same saves as Azahar, pick Azahar's own folder (the one with `sdmc` in it): both apps then read and write
the same `main` files. If Azahar keeps its files in a `User` folder inside the one you pick, PokeDaisy uses that `User`
folder. Play a game in one app at a time. If the folder you pick already has a save for a game, that save
is the one you play from then on, and the one you had before stays in the old folder: nothing is written over. The old
folder is never emptied for you.

Before every start, the save is copied to `backups/` in the 3DS folder (`n3ds/backups/` in PokeDaisy's files), one folder per game, so you can always go back. The newest
10 different copies are kept. To go back to one, open the game's menu in the library and choose `RESTORE BACKUP`: it
lists them by date, and the save you have now is backed up first.

A 3DS game's library menu has no `SAVE FOLDER`, `CHEATS`, `LINK PLAY` or `SAVE EDITOR`: none of them work for 3DS games yet.

Save states work as in every other game: the save and load hotkeys, the quick menu and the companion's `STATES` tab. A
state never carries your save with it, so loading one can't write over newer progress in the save file. Fast forward
works too, at the speed you picked in `FF SPEED`, and the slow motion hotkey halves the game's speed while you hold
it. `GAME SPEED` sets the game's pace while fast forward is off, from 0.25x to 4x, and is kept for each game; the `SPEED CYCLE` hotkey steps through 1x to 4x. `REWIND`, `CHEATS`, `SHADERS`, `OVERLAY` and `SPEED OPTIONS` don't work on 3DS games, so the companion's `SETTINGS` leaves those rows out while one runs.

`3DS RESOLUTION` (in the settings on either screen) picks how sharp the game is drawn: `ORIGINAL` is the console's own
picture, and `2x` to `5x` draw it that many times finer. It starts on `3x`, or on `ORIGINAL` on a device with less power. If a game runs slow on your device, lower it.

## The screens

**With two screens**, the 3DS's top screen fills your top screen and its touch screen your bottom one, with the
`COMPANION` / `GAME SCREEN` switch under it, as for a [DS game](devices.md#ds-games). Tap the bottom screen wherever
the game wants the stylus.

**With one screen**, `DS LAYOUT` in the SCREEN settings picks how the two screens share it (see
[DS layout: two screens on one](devices.md#ds-layout-two-screens-on-one)). On `ONE SCREEN`, the default, the top screen
fills the display and the touch screen floats in over it when the game wants it: the X menu, the screens where you
pick from the touch screen, a "save the game?" question. When the game shows a screen of its own, such as the party or
the bag, both screens show side by side. Bring the touch screen in by hand with `L2`, the HUD's `TOUCH` or the quick
menu's `TOUCH SCREEN`, and tap beside it to send it away.

**On a phone held upright**, both screens show one over the other, as wide as the phone, and you tap the lower one
where the game wants the stylus. Turn the phone while you play and the game takes a few seconds to come back the
other way, right where you were.

On the field you can move the game's own camera:

- The `ZOOM` hotkey pulls the camera back in steps, so you see more of the map. Each game keeps its own.
- The right stick turns and tilts the camera. It stays where you leave it, and up on the circle pad walks away from
  the camera. A new map starts again from the game's own angle.

## The companion

The companion has `HOME`, `PARTY`, `DEX`, `MAP`, `GUIDE`, `BAG`, `BOXES`, `CARD` and `STATES` for 3DS games, drawn in each game's own colours.

- `HOME`: your party, where you are, and a trainer card with your play time, your badges (not in Sun and Moon, which
  have none) and how many Pokémon your Pokédex has caught and seen. Your money is on the status bar.

- `PARTY`: your team with each Pokémon's summary, its types, moves and what it's weak to, with names, icons and text
  read from your cart. The summary's `STATS` page shows its nature, stats, IVs and EVs, and `LEARN` lists the next
  moves it learns by level and the TMs and HMs in your bag that it can use. Tap a move for its page:
  physical, special or status, its power, accuracy and PP, and what it does in the game's own words.
- `DEX`: every Pokémon by its National number, with a mark on the ones you caught. As in the games, one you never saw
  is only a number. `SHOW` lists them all, the caught ones, the ones you only saw, the ones you haven't seen, or what's in your party and PC right now. `TYPE` keeps one type, `NAME` a first letter, and `SORT` orders the ones you have seen by a base stat, highest first. Tap one you have seen for its height and weight, abilities, base stats, how its family evolves, where it lives in the
  wild, the moves it learns by level and the TMs and HMs it can use, all read from your cart.
- `MAP`: the game's own map with a pin where you are. Tap a town or a route to see its name, or pick
  one from `PLACES`. `ME` (or a tap on the sea) goes back to your own place. Sun and Moon show the island you're on.
- `GUIDE`: `HERE` lists the wild Pokémon of the place you're in, by how you meet them, with their levels and how
  often they appear, and says how many of them you have caught. Tap one you have seen to open its `DEX` entry.
- `BAG`: every pocket with your items, named and described as the game does. An item you tap shows the game's own picture of it, read from your cart. A TM or HM you tap also shows which of your party can use it.
- `CARD`: a plain [trainer card](trainer-card.md) with your name, ID number, money, play time, Pokédex counts and badges.
- `BOXES`: every box of your PC with its own name, read while you play. Tap a Pokémon for its summary. You can look,
  but moving Pokémon between the party and the PC is done in the game.

On the field the [HUD](hud.md) shows your party (tap a Pokémon for its summary), a small piece of the game's own map
(tap it for the whole map), `WILD` with the wild Pokémon of the place you're in, and `TOUCH` and `COMPANION`. It
steps out of the way while the game is talking or playing a scene.

**Battles on one screen**: the battle's buttons sit in the top screen's corner, in the game's own look. They press the
game's own touch screen for you: FIGHT and a move, BAG, POKEMON and RUN. With `BATTLE HINTS` on, each move shows how
well it works on the foe. The bag and the party float in as the game's own screens. In X and Y, so do the game's
questions on the touch screen: what to do after one of yours faints and the party you pick the next one from, whether to switch
after a trainer's Pokémon faints, and picking a move to forget for a new one. With two screens, the battle's
touch screen is right there on your bottom screen.

With `SPOILERS` on `HIDE`, their `DEX`, `GUIDE`, `LEARN` and the `HUD`'s `WILD` list keep what you haven't met as "???", like the other games.

When the companion is open in a battle, its `BATTLE` tab shows `INFO` and `SUGGESTIONS` for the two Pokémon that are out: your moves with how well each works, and what the foe is weak to. In X, Y, Omega Ruby and Alpha Sapphire the foe's card also has its ability, held item and nature (its IVs too with `FOE IVS` on), a trainer's battle shows the `FOE TEAM`, and `SHINY ALERT` works. Sun and Moon don't have those yet, and double battles aren't read in any of them.

Their `GUIDE` is one page: `HERE`'s wild Pokémon, then `EVOLUTIONS` with how each of your party evolves next, and in X, Y, Omega Ruby and Alpha Sapphire a `NEXT BOSS` line with the next gym leader (the Elite Four and the Champion once you have every badge, marked `BEATEN` once you are in the Hall of Fame). Tap the name for the team, read from your cart. Their `DEX` has no pictures yet. Sun and Moon wrote Pokédex text only for the Pokémon of their own region, so the others show none.

## X Legacy and Y Legacy

X Legacy and Y Legacy come as a set of patches in a `.zip`, not as a game. Pick that zip with `PATCH A ROM` (or
`ADD A ROM FILE`) and PokeDaisy builds the hack from your own decrypted Pokémon X or Y, as a new `.3ds` beside it.
Your original game isn't changed. It takes a little while and needs about 2 GB of free space. It needs your X or Y as
a `.3ds` or `.cci`: a compressed `.zcci` can't be patched, so decompress it in Azahar first.

The hack is a game of its own in the library, with its own save, states and settings, so your X or Y save stays as
it is. A save from X or Y loads in it if you copy it over.

## Texture packs

A texture pack swaps a game's pictures for new ones. Long-press a 3DS game in the library and pick `TEXTURE PACK`,
then `ADD A PACK` and the pack's `.zip`, the kind made for Citra or Azahar. The game uses it from its next start.
`REPLACE` puts another pack in its place and `REMOVE` takes it out.

A pack belongs to one game: one made for Pokémon X goes on X Legacy only if you add it there too. Only the pack's
pictures are taken from the zip.
