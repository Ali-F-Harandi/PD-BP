---
title: PC fan games
summary: How to play fan games made for computers with Pokémon Essentials, where their files go, and how your progress is kept.
section: player
order: 15
keywords: [pc games, fan games, widescreen, wide screen, zoom, quick menu, save state, essentials, rpg maker, mkxp, mkxp-z, joiplay, game.ini, computer games, reborn, rejuvenation, insurgence, infinite fusion, vitro]
---

Some fan games are made for computers rather than for a console. Most of them are built with Pokémon Essentials, a kit
for making these games. PokeDaisy can play the ones made with Essentials version 19 or newer (such as Pokémon Infinite Fusion), Pokémon Reborn and Pokémon Rejuvenation,
and ones made with versions 16 and 17, such as Pokémon GS Vitro and Pokémon Insurgence.

## What you need

The game's folder, as its makers ship it. It holds a file called `Game.ini` next to folders such as `Data`, `Graphics`
and `Audio`. Get it from the game's own website; PokeDaisy doesn't come with any game.

PokeDaisy also needs the part that runs these games, the game core. It downloads it the first time you open a PC game
(about 20 MB, once). If you'd rather use a core of your own, put `mkxp-z_libretro_android.so` in the `cores` folder
beside `games` (the folder in [Adding a game](#adding-a-game)) and PokeDaisy uses that one instead.

## Adding a game

1. Connect your device to a computer, or use a file manager on the device.
2. Open `Android/data/com.pokedaisy.app/files/pc/` on the device.
3. Put the game's whole folder in the `games` folder. One folder per game.
4. Open PokeDaisy and go to **TOOLS**. Each game you added has a card there. Tap it to play.

The first start of a game takes a while, as the game gets its own code ready. After that it starts much faster.

## Playing

- The game fills the screen in its own shape, its pixels kept sharp.
- With `ASPECT` on `EXPAND` (Settings, the same as for your other games), a wide screen shows more of the map round
  you, to the screen's edges. The game's menus, messages and battles stay in the middle in their own shape. It's set
  as the game starts: change it, then close the game and open it again. A spot to come back to (`RESUME GAMES`) made
  the other way isn't used then; the game starts from its own save.
- The buttons and the stick work as in the game itself: A to pick, B to go back. `START` opens the game's own menu,
  as on a console, and `SELECT` is the game's own speed-up: a tap turns it on and off (in Pokémon Infinite Fusion, the
  way its own options set it up).
- Pokémon Insurgence shows a few of its places tilted in 3D, such as the flights over its regions. Here they show flat,
  seen from above like the rest of the game.
- On a screen with no controller, the on-screen controls show, the same ones (and the same `TOUCH CONTROLS` settings)
  as in your other games, with X and Y too.
- With two screens, the companion is on the other one. Press BACK twice to close the game.
- With one screen, press BACK (or tap the small tab on the screen's right edge) to open the companion over the game,
  which keeps running. Your buttons move around the companion while it's open, `L` and `R` switch its tabs, and BACK
  closes it again. To close the game, hold BACK, or tap `CLOSE GAME` while the companion is open. The battle buttons
  are only on a second screen; with one, the companion's BATTLE tab tells you about the battle and the game's own menu
  picks.
- The HUD shows over the game as it does over your other games (`HUD` in Settings: its layout, look, size and parts):
  your team (tap one for its summary), the game's own Town Map around you (tap it for the MAP), your Poké Balls, `BAG`
  and `WILD`, the wild Pokémon where you are. It shows while you walk around and steps aside for a battle, the game's
  own menu, a message or a scene. With one screen, its `COMPANION` button opens the companion.
- `B` opens the game's own menu too, as `X` or `Esc` would on a computer.
- `R3` (pressing the right stick) zooms in on the field, in two steps that keep the pixels sharp, and a third press
  goes back. Menus, messages and battles always show the whole picture.
- `L3` (pressing the left stick) opens the `QUICK MENU`: `SAVE STATE` and `LOAD STATE` (one spot to come back to),
  `FF` (the game's speed-up) and, with one screen, `COMPANION`. Its look and which tiles show are the same `QUICK MENU`
  settings as in your other games.
- The companion's `SETTINGS` has the rows that work in these games: `ASPECT`, `HUD`, `THEME`, `DARK MODE`, the battle
  rows, `TAB BAR`, `CLICK SOUND`, `TOUCH CONTROLS`, `LANGUAGE` and `HELP`, with `CLOSE GAME` and `RESTART GAME` under
  them. `RESTART GAME` starts the game again from its own save.
- The companion has your team (tap one for its summary, its moves and its stats), your
  bag and the MAP, every name and type as the game has them. The MAP is the game's own Town Map with where you are on it:
  tap a spot to see what it's called, or pick a place from `PLACES`. The GUIDE's HERE lists the wild Pokémon where you
  are right now: how to meet them, their levels and how often they show up. One you haven't seen yet stays hidden until
  you tap it. In a battle the BATTLE tab joins them: both sides' Pokémon, how well
  each move works on the other side, what the foe is weak to, and a trainer's whole team. When the game asks what to
  do, the companion's buttons answer it: FIGHT and a move, RUN, or POKéMON to pick who switches in. BAG opens the
  game's own bag.

## Your progress

- Save in the game's own menu, as you would on a computer. The game keeps its saves in `pc/saves/`.
- Before a game opens, PokeDaisy copies its saves to `pc/saves/pokedaisy-backups/`. The newest 10 copies are kept.
- When you leave the game, PokeDaisy remembers where you were. With `RESUME GAMES` on, the next start puts you back
  there.
- If the game's saves changed since you left (you saved in another copy of the game, or copied a save in), the game
  starts from its own save instead, so older progress can't come back over newer.
- If you quit from the game's own menu, it starts from its title next time.

## What doesn't work yet

- The GUIDE's other pages (the next boss, where things are), and the companion's settings that only the other games
  have (speeds, rewind, cheats, the game's buttons).
- The MAP only shows once the game's Town Map has a spot for where you are.
- With `EXPAND`, a game's own pictures (a scene drawn for its 4:3 screen) don't reach past it, and on a few maps the
  water or a shadow looks a little different past the game's own edges.
- Double battles: their picks stay in the game's own menu.
- Games made with versions of Essentials older than 16.
- Anything a game does online. Its update check, online play and Discord status act as on a computer with no internet,
  so update a game by copying its newer folder in. Pokémon Rejuvenation can't see your Pokémon Reborn save for its
  bonuses either.
