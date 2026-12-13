---
title: 3DS games
summary: "Which Nintendo 3DS games play in the Android app, what you need, where their saves go, and what the companion shows for them."
section: player
order: 14
keywords: [3ds, nintendo 3ds, n3ds, citra, azahar, pokemon x, pokemon y, omega ruby, alpha sapphire, sun, moon, x legacy, y legacy, texture pack, .3ds, .cci, decrypted]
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
- A dump of your own cart as a `.3ds` or `.cci` file, **decrypted**. An encrypted dump shows as `NOT SUPPORTED` in the
  library, and starting it says `ENCRYPTED 3DS GAME`. PokeDaisy never comes with a game or a console's keys, and it doesn't need any keys: a decrypted dump plays
  as it is.
- The file unzipped, in one of your linked ROMs folders (see [Link your ROMs folders](library.md#link-your-roms-folders)).
  A 3DS game is played where it is, never copied, so it can be several gigabytes.

The first time you start a 3DS game, PokeDaisy asks to download the part of the app that plays them (about 10 MB). It
isn't in the app's own download, so the app stays small for everyone who doesn't play 3DS games. Tap `DOWNLOAD` and the
game starts once it's in. It's kept, and downloaded again only after an app update. Start your first 3DS game from the
library: started from another app (a frontend) before that, PokeDaisy goes back and says so.

The first start of a game takes a little longer, and the first minutes can stutter now and then while the game's
pictures are prepared for your device. That goes away as you play.

## Saves and backups

A 3DS game keeps its save in PokeDaisy's files, in the folders the 3DS itself uses on its SD card:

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

Before every start, the save is copied to `n3ds/backups/`, one folder per game, so you can always go back. The newest
10 different copies are kept.

Save states work as in every other game: the save and load hotkeys, the quick menu and the companion's `STATES` tab. A
state never carries your save with it, so loading one can't write over newer progress in the save file. Fast forward
works too. `REWIND` isn't available in 3DS games.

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

On the field you can move the game's own camera:

- The `ZOOM` hotkey pulls the camera back in steps, so you see more of the map. Each game keeps its own.
- The right stick turns and tilts the camera. It stays where you leave it, and up on the circle pad walks away from
  the camera. A new map starts again from the game's own angle.

## The companion

The companion has `HOME`, `PARTY`, `BAG` and `STATES` for 3DS games, drawn in each game's own colours.

- `PARTY`: your team with each Pokémon's summary, its types, moves and what it's weak to, with names, icons and text
  read from your cart.
- `BAG`: every pocket with your items, named as the game names them.

On the field the [HUD](hud.md) shows your party (tap a Pokémon for its summary), a small piece of the game's own map
(tap it for the whole map), `WILD` with the wild Pokémon of the place you're in, and `TOUCH` and `COMPANION`. It
steps out of the way while the game is talking or playing a scene.

**Battles on one screen**: the battle's buttons sit in the top screen's corner, in the game's own look. They press the
game's own touch screen for you: FIGHT and a move, BAG, POKEMON and RUN. With `BATTLE HINTS` on, each move shows how
well it works on the foe. The bag and the party float in as the game's own screens. With two screens, the battle's
touch screen is right there on your bottom screen.

3DS games have no guide, Pokédex or battle tab in the companion yet.

## X Legacy and Y Legacy

X Legacy and Y Legacy come as a set of patches in a `.zip`, not as a game. Pick that zip with `PATCH A ROM` (or
`ADD A ROM FILE`) and PokeDaisy builds the hack from your own decrypted Pokémon X or Y, as a new `.3ds` beside it.
Your original game isn't changed. It takes a little while and needs about 2 GB of free space.

The hack is a game of its own in the library, with its own save, states and settings, so your X or Y save stays as
it is. A save from X or Y loads in it if you copy it over.

## Texture packs

A texture pack swaps a game's pictures for new ones. Long-press a 3DS game in the library and pick `TEXTURE PACK`,
then `ADD A PACK` and the pack's `.zip`, the kind made for Citra or Azahar. The game uses it from its next start.
`REPLACE` puts another pack in its place and `REMOVE` takes it out.

A pack belongs to one game: one made for Pokémon X goes on X Legacy only if you add it there too. Only the pack's
pictures are taken from the zip.
