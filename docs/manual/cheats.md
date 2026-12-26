---
title: Cheats
summary: Add GameShark, Action Replay and CodeBreaker codes to a GBA game, or Action Replay codes to a DS game, and switch them on and off while you play.
section: player
order: 5
keywords: [gameshark, action replay, codebreaker, codes, cht, ar, ards, action replay ds, nds cheats, ds cheats, gs, money, shiny, walk through walls]
---

Cheat codes let you skip a grind, try something the game normally won't allow, or get past a bug in a hack. PokeDaisy reads the classic GBA cheat devices: **GameShark**, **Action Replay** and **CodeBreaker**, and **Action Replay** codes for DS games. Game Boy games don't take cheats.

Cheats are off until you turn them on. You add codes on the top screen (that's where the keyboard is), and switch them on and off from either screen, live, while the game runs.

## Turn cheats on

There's one master switch, `CHEATS`, and it starts `OFF`. While it's off, no code reaches any game, even the ones you've ticked on.

You'll find it in two places:

- **Top screen:** Settings > `CHEATS`, in the `GAMEPLAY` group.
- **Companion:** `SETTINGS` > `CHEATS`, in the `GAMEPLAY` group. The row shows `OFF`, or how many of this game's cheats are on (for example `2 ON`).

## Built-in cheats

Some cheats need no code at all. In a GBA game whose battles and money the companion reads, and in the English Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 on the DS (and Boundless Black 2's version 1.0.9, 1.1.0 and Definitive Edition), the companion's `SETTINGS` > `CHEATS` starts with a `BUILT IN` group, above your own codes:

- `INFINITE HP`: your Pokémon's HP stays full in battle (in a double or triple battle, each of yours that's out), and it's still full when the battle ends. A single hit bigger than its whole HP can still knock it out, and so can the hit it takes back from its own move. In the GBA games, Platinum, HeartGold and SoulSilver the HP bar on screen can still show the last hit until your Pokémon's HP changes again; it's at full all the same.
- `INFINITE PP`: your moves never run out of PP in battle, and they still have it when the battle ends.
- `MAX MONEY`: your money stays at the most the game allows. Your save keeps it once you save in the game.

Each one is off until you turn it on, works only while `CHEATS` is on, and belongs to the game you turned it on in. On the 3DS, the PS Vita, a computer and a Linux handheld the three rows sit under `CHEATS` in the companion's `SETTINGS`, for GBA games. Like any cheat, it pauses [achievements](achievements.md) while it's on.

## Add a code

1. On the top screen, open Settings > `CHEATS`, or long-press a game in the library and pick `CHEATS` from its menu.
2. Check the `GAME` row says the right game. It starts on the game you played last; tap it to pick another from your library.
3. Tap `ADD CODE`.
4. Give it a `NAME` you'll recognise later (for example "MONEY 999999").
5. Type or paste the `CODE`. One line or many is fine, with or without spaces.
6. Leave `TYPE` on `AUTO`, which works out what kind of code it is. If a code doesn't take, set it to `GAMESHARK`, `ACTION REPLAY` or `CODEBREAKER` yourself.
7. Tap `ADD`.

A code you type in starts switched on, so it's ready the next time the game runs (as long as the master switch is on).

![The ADD CODE page with a NAME field, a CODE box, the TYPE row set to AUTO, and CANCEL and ADD buttons](shots/settings-cheats-add.png)

> [!NOTE]
> GameShark codes cover Action Replay v1 and v2 as well (they use the same format). Pick `ACTION REPLAY` for Action Replay v3 codes.

### DS games

A DS game takes Action Replay DS codes: every line is two groups of eight digits and letters, like `94000130 FCFF0000`. There's no `TYPE` row for a DS game, since that's the only kind. Paste the whole code, every line of it, as one cheat. This works on Android, iPhone and iPad (on iPhone and iPad, open `SETTINGS` > `CHEATS` while the DS game is running to add, import or toggle codes), and on the Linux, Steam Deck and Windows versions with the melonDS DS core: add the codes from the game list's `CHEATS` page (see [Linux](linux.md)) and turn on the companion's `CHEATS` in the game.

### 3DS games

On Android, a 3DS game takes Action Replay codes in the format the Gateway made common, the same one other 3DS emulators read. They look like a DS game's: every line is two groups of eight digits and letters, and there's no `TYPE` row. Paste the whole code as one cheat, then flip it on the `CHEATS` page or from the companion while you play. A code is made for one game and often for one update of it, so if nothing happens, look for the code made for your version.

## Import a cheat file

If you have cheat files from another emulator, there's no need to type anything. On the same page, tap `IMPORT FILE` and pick:

- a RetroArch `.cht` file, or
- an mGBA `.cheats` file.

For a DS game, a RetroArch `.cht` for its DS core works the same way, and so does a list with each cheat's name in square brackets over its codes, like `[cave lit]`. For a 3DS game, pick a `.txt` list of that same kind; lines that start with `*` are notes and are left out. Empty files and files larger than 1 MiB are not imported.

PokeDaisy tells you how many cheats came in. Imported cheats start switched off, since a file often holds dozens you won't want all at once. Tap the ones you want to turn them on.

### A cheat database for DS games

Many DS players keep one big cheat database, a `usrcheat.dat` with codes for every game. For a DS game, pick that file with `IMPORT FILE` like any other: PokeDaisy takes only the codes for the game you're adding cheats to (it finds them by the cartridge's game code), keeps each folder's name in front of its cheats' names (`Money: Max money`), and adds them all switched off. Turn on just the ones you want. On Linux, the Steam Deck's desktop, Mac and Windows it's the last row of a DS game's `CHEATS` page in the game list. The database is your own file: PokeDaisy doesn't come with one or download it.

## Bad lines are reported

Every line of a code is checked before it's kept. If a line can't be read, PokeDaisy says which one instead of quietly skipping it:

- When you add a code by hand, it isn't added, and you see the line that's wrong. Fix the typo, or try a different `TYPE`.
- When you import a file, the good cheats come in and you're told how many were left out.

## Switch cheats on and off while you play

You don't have to leave the game. On the companion, open `SETTINGS` > `CHEATS`: the first row is the master switch, then there's one row per cheat for the game you're playing. Tap a row to flip it `ON` or `OFF`. The game picks up the change on the next frame.

If the list says `NO CHEATS FOR THIS GAME`, add some on the top screen first.

On the top screen's `CHEATS` page you can flip them the same way, and `REMOVE` lets you delete cheats you don't need any more (tap `DONE` when you're finished). To clear a whole imported list in one go, tap `REMOVE`, then `REMOVE ALL`: it asks once and removes every code of that game.

![The top screen's CHEATS page: the master switch, the GAME row, a CODES list with each cheat ON or OFF, and ADD CODE and IMPORT FILE buttons](shots/settings-cheats.png)

## Cheats on the 3DS

The 3DS version has no page for typing codes, so you write them on a computer:

1. Make a text file named after your game, ending in `.cheats`. For `mygame.gba` that's `mygame.cheats`.
2. Start each cheat with a line that has a `#` and its name, like `# Lots of money`. Put its codes on the lines below, one per line.
3. Put the file next to the game in `sdmc:/pokedaisy/roms/`, or in `sdmc:/pokedaisy/cheats/`.
4. Start the game, open the companion's `SETTINGS` and set `CHEATS` to `ON`. While there's no file for the game, the row says `N/A`.

`CHEATS` turns the whole file on or off. To leave one cheat out, put `!disabled` on a line of its own right under its name. Game Boy games don't take cheats on the 3DS.

## Cheats belong to one game

Each game has its own list, tied to that exact ROM. Codes for one game never load in another, not even a different version of the same game (codes rarely work across versions anyway).

Your cheats stay with the game if you rename the file or zip it. They're kept separately from your saves, so copying a save around won't take them along, and they're never part of a save backup.

## Turning cheats off undoes them

When you turn a cheat off (or flip the master switch), PokeDaisy takes it out completely. Codes that patch the game itself are reversed, so with no cheats on, the game runs exactly as it would without them.

What a cheat already changed in your game stays changed, though. If a code gave you 999 of an item and you saved, you still have them. Save states also keep whatever a cheat wrote into memory, but they don't keep the cheats themselves.

> [!WARNING]
> A cheat can break a save, especially the ones that change items, Pokémon or story flags. PokeDaisy copies your save every time a game starts, so you can go back with `RESTORE BACKUP` in the game's library menu. See [Saves](saves.md).

## Cheats and RetroAchievements

While any cheat is loaded, achievements pause: nothing is checked and nothing unlocks. In a game with an achievement set you see a `CHEATS ON` notice when this happens, and the achievements tab is marked as paused. Turn every cheat off (or the master switch) and they carry on, with a `CHEATS OFF` notice. See [Achievements](achievements.md).

