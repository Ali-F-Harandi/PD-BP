---
title: Game kits
summary: Add support for a game the app doesn't know yet, from a file someone made for it.
section: player
order: 12
keywords: [game kit, kit, pdkit, unsupported game, rom hack, add support, official kit, community]
---

A game kit is a small file (it ends in `.pdkit`) that teaches PokéDaisy a game it doesn't support yet: a new ROM hack,
a new version of one, or a game in another language. With its kit, the game gets the companion (party, bag, battle,
Pokédex, map) like a game the app knows. Kits are for Game Boy Advance games, and for DS carts in another language (or
another build) of a DS game PokéDaisy supports.

## Adding a kit

Open the `.pdkit` file with PokéDaisy (tap it in your file manager or a download), or open the library's `+` and pick
`ADD A GAME KIT` (also in Settings > LIBRARY > `GAME KITS`) and pick the file. The app shows the kit's name, who made it
and which game it's for, and adds it only when you tap `ADD`. The app checks the whole file before it keeps it and tells you why if it can't. The kit's game
reads with it from the next time you start that game, and the library tags it `KIT`.

The first time, the app shows a notice. Kits are made by other people: PokéDaisy doesn't make, check, host or support
them, and isn't responsible for what they do or hold. Add only kits you trust and have the right to use. A game played
with a kit isn't a supported game, so report its problems to the kit's author, not to us.

## Official kits

Kits tagged `OFFICIAL KIT` are ours: we use them to add a game between app updates. The app knows them by a signature
only we can make, so nobody else can make a kit that shows as official. A kit someone changed after we signed it isn't
taken at all.

## Your kits

Settings > LIBRARY > `GAME KITS` lists every kit you added, with who made it and which game it's for. Tap one to turn it
off or on, or to delete it. Turned off or deleted, its game goes back to how PokéDaisy reads it without the kit.

If a game stopped soon after it started with its kit, the library asks the next time whether to turn that kit off.

A kit never replaces the app's own support: a game the app supports reads the app's way, whatever kit you add for it.
A kit can't hold a game, its pictures or its text. Those always come from your own ROM.

## Games removed at their makers' request

A kit can bring back the companion for a game that was removed from PokéDaisy at its developer's request. The first
time you play it, the app shows that developer's message, and the companion then reads the game with the kit's own data,
never with PokéDaisy's support. The game's other extras (`EXPAND`, the quick menu's game actions, `FLY`, the gameplay
switches) stay off for it.

## Making a kit

Anyone can make a kit for a game they have. The guide for kit authors, with scripts that draft a kit from a ROM hack and
check it the way the app does, is in PokéDaisy's repository:
[docs/game-kits/README.md](https://gitlab.com/pokedaisy/pokedaisy/-/blob/main/docs/game-kits/README.md). A kit is a zip with
one text file, `kit.toml`, that says where the game keeps its party, bag, map and the rest, and up to 8 small pictures
you drew yourself. It never holds the game, its pictures or its text, and nothing in it runs: the app refuses a kit
with anything it doesn't know, and says which line.
