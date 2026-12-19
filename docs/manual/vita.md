---
title: PS Vita (homebrew)
summary: "PokeDaisy on a PS Vita that runs homebrew: where its games and saves go, the buttons, and what it plays."
section: start
order: 83
keywords: [vita, ps vita, psvita, playstation vita, ps tv, pstv, vpk, homebrew, sony, memory card, ux0, cross, circle, triangle, square]
---

PokeDaisy runs on a PS Vita that can start homebrew programs. It plays Game Boy, Game Boy Color and Game Boy Advance
games, with the companion opening over the game on the Vita's one screen.

> [!WARNING]
> The Vita version is an early preview, in the betas for now. If something goes wrong,
> [tell us](https://pokedaisy.com/feedback/#bug) which game you played and what you did, and keep the log
> ([below](#when-something-goes-wrong)).

## Before you start

PokeDaisy doesn't explain how to set up a console to run homebrew, and doesn't link to anything that does. If your Vita
doesn't run homebrew already, this version isn't for you: the [Android app](install.md) and the
[Linux version](linux-install.md) play the same games and more.

Know the risks of a modified console before you use one. Sony's terms don't allow modified consoles, and it can ban one
from its online services. Running homebrew is your own choice.

PokeDaisy for the Vita comes with no games, no console firmware and no keys. It doesn't play Vita, PSP or PlayStation
games, it keeps to its own folder, and it doesn't go online.

PokeDaisy is free and open source. The licences of PokeDaisy and of everything it's built from are inside the `.vpk`, in
`licenses.txt`.

## Put it on your Vita

1. Download `pokedaisy.vpk` from [PokeDaisy's site](https://pokedaisy.com/#download-vita).
2. Copy it to your Vita and install it the way you install your other homebrew.
3. Start PokeDaisy once. It makes its folder, `ux0:data/pokedaisy/`.
4. Put your games in `ux0:data/pokedaisy/roms/`: `.gb`, `.gbc` and `.gba` files, not zipped. Only games you dumped from
   your own cartridges.

To update, install the new `.vpk` over the old one. Your games, saves and settings stay.

## Saves and states

A save sits beside its game, with the same name and `.sav` at the end. It's the same kind of file other emulators use, so
you can bring a save over from your phone or computer by copying it there. Two games with the same name (one `.gb` and
one `.gba`, say) would share a save, so neither starts until you rename one.

Before a game starts, its save is copied to `roms/pokedaisy-backups/` first, the newest 10 copies of each game kept. If
that copy can't be made, the game doesn't start. Save states are in `ux0:data/pokedaisy/states/`.

## Controls

In a game the Vita's buttons are the Game Boy's, and the left stick works as the D-pad.

| Button | What it does |
| --- | --- |
| Cross, Circle | A and B |
| L, R, START, SELECT | The same |
| Triangle | Opens the companion, and closes it again |
| Square | The quick menu: aim with the left stick |
| Right stick, right | Fast forward while you hold it |
| Right stick, left | The companion's tab before this one |

While the companion is open its buttons are its own: the D-pad moves, Cross picks, Circle goes back, and L and R change
tabs. You can touch it too, and tap the game to use the HUD's parts. If you'd rather have Circle as A and Cross as B, put
`positional=1` on a line of its own in `ux0:data/pokedaisy/vita.ini`.

In the library, `START` closes PokeDaisy.

## The companion on one screen

The companion opens in a window over the game, which is dimmed behind it. Want it beside the game? Set `COMPANION VIEW`
to the side panel in its SETTINGS, under SCREEN. `EXPAND` draws more of the map around the game, as on the other versions.

It knows the same games as the [3DS version](3ds.md): the Game Boy and GBA games in
[Supported games](supported-games.md), and many of the ROM hacks. Any other game plays without a companion.

## When something goes wrong

PokeDaisy writes a log as it runs: `ux0:data/pokedaisy/log.txt`, and `log-prev.txt` for the time before. Copy both off
the Vita before you start PokeDaisy again, and say you have them when you report the problem.

## What it doesn't do yet

- DS games, and the other systems the Android app plays.
- RetroAchievements, cheats from the internet, covers and game media: it doesn't go online.
- Zipped games.
