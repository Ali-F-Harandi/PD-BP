---
title: Game kits
summary: Add support for a game the app doesn't know yet, from a file someone made for it.
section: player
order: 12
keywords: [game kit, kit, pdkit, unsupported game, rom hack, add support, official kit, community, download kit, get kit]
---

A game kit is a small file (it ends in `.pdkit`) that teaches PokeDaisy a game it doesn't support yet: a new ROM hack,
a new version of one, or a game in another language. With its kit, the game gets the companion (party, bag, battle,
Pokédex, map) like a game the app knows, and when the kit has them, the PC anywhere, `FLY` and the bag's `USE` too. A kit
can also bring the game's own `GUIDE`: its bosses in order, which `NEXT BOSS` and `LEVEL CAP` then follow, and pages its
maker wrote. The app shows you who wrote them before you read. Kits
are for Game Boy Advance games, and for DS carts in another language (or another build) of a DS game PokeDaisy
supports, a new build of Boundless Black 2 among them (the app reads most of those by itself).

Kits work in PokeDaisy for Android, iPhone and iPad. The Linux (Steam Deck included), Windows, Mac, Nintendo Switch, 3DS
and PS Vita versions read kits for Game Boy Advance games from a folder: see "Kits on a computer, Steam Deck or Switch" below.

## Adding a kit

Open the `.pdkit` file with PokeDaisy (tap it in your file manager or a download), or open the library's `+` and pick
`ADD A GAME KIT` (also in Settings > LIBRARY > `GAME KITS`) and pick the file. The app shows the kit's name, who made it
and which game it's for, and adds it only when you tap `ADD`. The app checks the whole file before it keeps it and tells you why if it can't. The kit's game
reads with it from the next time you start that game, and the library tags it `KIT`.

The first time, the app shows a notice. Kits are made by other people: PokeDaisy doesn't make, check, host or support
them, and isn't responsible for what they do or hold. Add only kits you trust and have the right to use. A game played
with a kit isn't a supported game, so report its problems to the kit's author, not to us.

## Kits on a computer, Steam Deck or Switch

These versions have no `GAME KITS` page. On a computer, a Steam Deck and a Switch, press the `+` at the top of the game
list, then `ADD A GAME KIT`, pick the `.pdkit` file and press `ADD`. Or put it in place yourself:

1. Download the kit. Ours are on [pokedaisy.com/kits/](https://pokedaisy.com/kits/).
2. Put the `.pdkit` file, as it is, in the `kits` folder next to your `roms` and `saves` folders. PokeDaisy makes the
   folder the first time it starts. On a Switch it's `switch/pokedaisy/DATA/kits/` on the SD card, on a 3DS
   `sdmc:/pokedaisy/kits/` and on a Vita `ux0:data/pokedaisy/kits/`. If you use our cores in RetroArch, make a
   `pokedaisy/kits` folder in its system folder or its saves folder.
3. Start the game. A line on the screen says `GAME KIT` and the kit's name. If a kit for this game can't be used, the line
   says why.

Take the file out of the folder to play without it. With two versions of a kit in the folder, the newer one is used.

A kit gives the game its companion here too: party, bag, battle, Pokédex, map and the names. A few things are only on
Android, iPhone and iPad for now: kits for DS games, the guide pages and bosses its maker wrote, `USE`, `GIVE` and `TAKE` on a Pokémon, and
the `OFFICIAL KIT` tag. New versions of a kit don't come by themselves, so download them again from the website. On these
versions a kit can't bring back a game that was removed at its maker's request.

## Official kits

Kits tagged `OFFICIAL KIT` are ours: we use them to add a game between app updates. The app knows them by a signature
only we can make, so nobody else can make a kit that shows as official. A kit someone changed after we signed it isn't
taken at all.

### Getting an official kit

With `OFFICIAL KITS: AUTO` (the default, at the bottom of the `GAME KITS` page) the app fetches every official kit by
itself, a few times a day, and drops one once an app update reads its game without it. Turn it to `OFF` to fetch them
only when you ask.

To get one yourself, open the library's `TOOLS` and pick `GAME KITS` (the same page as Settings > LIBRARY >
`GAME KITS`). Its `OFFICIAL KITS` group lists every kit we publish, each with what it is now: `GET`, `ADDED`, `UPDATE`
when we published a newer version, `OFF` when you turned it off, or `NEWER APP` when it needs a newer PokeDaisy. Tap one
to see which versions of its game it's for, how big it is, and to get it.

When a game in your library isn't supported but an official kit fits it, the game's `INFO` says so and has a
`GET THE KIT` button that opens that kit. The app works this out on your device from your ROM's checksums: nothing about
your games is sent anywhere.

The official kits are on the website too, at [pokedaisy.com/kits/](https://pokedaisy.com/kits/), to download and open
with PokeDaisy, and the site's ROM check offers the kit when your ROM fits one.

## Your kits

The `GAME KITS` page's `YOUR KITS` group lists every kit you added, with who made it and which game it's for. Tap one to turn it
off or on, or to delete it. Turned off or deleted, its game goes back to how PokeDaisy reads it without the kit.

If a game stopped soon after it started with its kit, the library asks the next time whether to turn that kit off.

## A kit for a game PokeDaisy supports

A kit names the exact copy of the game it's for, and for that copy it wins over the app's own support: add a kit for a
game PokeDaisy already reads and the game reads the kit's way from the next time you start it (the library tags it
`KIT`). That lets a kit fix or add something before an app update does. Turn the kit off or delete it to go back to the
app's own support. `EXPAND` stays the app's own on such a game, and `FREE FLIGHT` isn't something a kit can add.

A kit can't hold a game, its pictures or its text. Those always come from your own ROM. The PC, `FLY` and `USE` a kit
turns on run only after the app has checked the game's own code is where the kit says, every time the game starts.

## Games removed at their makers' request

A kit can bring back the companion for a game that was removed from PokeDaisy at its developer's request. The first
time you play it, the app shows that developer's message, and the companion then reads the game with the kit's own data,
never with PokeDaisy's support. The game's other extras (`EXPAND`, the quick menu's game actions, `FLY`, the gameplay
switches) stay off for it.

## Making a kit

Anyone can make a kit for a game they have. The guide for kit authors, with scripts that draft a kit from a ROM hack and
check it the way the app does, is in PokeDaisy's repository:
[docs/game-kits/README.md](https://gitlab.com/pokedaisy/pokedaisy/-/blob/main/docs/game-kits/README.md). A kit is a zip with
a text file, `kit.toml`, that says where the game keeps its party, bag, map and the rest, the guide pages you wrote if
you want any (`guide.txt`), and up to 8 small pictures you drew yourself. It never holds the game, its pictures or its text, and nothing in it runs: the app refuses a kit
with anything it doesn't know, and says which line.
