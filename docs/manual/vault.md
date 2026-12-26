---
title: The Vault
summary: Keep Pokémon in boxes of your own outside every game, and bring them to another game later.
section: player
order: 8
keywords: [vault, storage, store, keep, deposit, withdraw, boxes, move, transfer, between games, all games, taken out, lost, export, import, backup, living dex, find, search, sort, order, missing]
---

The Vault is a set of boxes that belong to you and not to a game. Put Pokémon in from one game's save, and take them out
to another game whenever you like: next week, or after you've started a new playthrough.

The Vault is in the Android app. Open the library, then `TOOLS`, then `VAULT`. It works with the saves the
[save editor](save-trade.md) can change:

- the Game Boy games Red, Blue, Yellow, Gold, Silver and Crystal
- the GBA games
- the DS games Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White and their sequels
- the 3DS games X, Y, Omega Ruby and Alpha Sapphire

Save in the game first, and close it: the Vault works on save files, not on a running game.

## Moving Pokémon

The game's party and boxes are on one side, the Vault on the other. `GAME` picks another game, and the arrows over a box
go to the next one.
The Vault opens on the box you were looking at last.

1. Tap a Pokémon to pick it. `PICK SEVERAL` lets you pick as many as you like, and `ALL` picks the whole box.
2. Press `DEPOSIT` to put them in the Vault, or `WITHDRAW` to send them to the game's PC. You can also tap an empty slot
   to choose where they go.
3. Press `SAVE`. Until then nothing is written, and leaving asks you first.

To move a Pokémon inside the Vault, pick it and tap another slot. You can work with several games before you save, so a
Pokémon can go from one game to the Vault and on to another in one go.

If some of the ones you picked can't move, the others still do, and a list tells you why each one stayed.

## What can go where

The Vault keeps the games' own rules:

- A Pokémon goes to any game of its own generation that can trade with the one it came from.
- A GBA Pokémon can go up to the DS games, and a DS one up to Black, White and their sequels. It can't come back down: the
  games never allowed it. A Pokémon that knows an HM move can't go up, so let it forget the move first.
- A Game Boy Pokémon stays among the Game Boy games. Between the first ones and Gold, Silver and Crystal it follows the Time
  Capsule's rules: the newer game's has to be open, and a Pokémon or a move the older game doesn't have can't go back.
- A 3DS Pokémon goes to the other 3DS games in the list above. One from an older game can't go up to them.
- One from a ROM hack goes back to that same hack only. If a new version of the hack changed how it numbers its Pokémon,
  the Vault keeps it instead of handing you a different one.
- In a Game Boy game's PC a box has no gaps, so a Pokémon always lands after the last one there.
- Nothing evolves by going through the Vault, even a kind that evolves by trading.
- What a Pokémon holds goes back to the bag of the game it leaves.
- Your party always keeps at least one Pokémon that isn't an egg.

`MORE`, then `SEE`, shows where the picked Pokémon came from and which of your games can take it.

## Finding and sorting

Everything here is in `MORE`:

- `FIND` looks for a Pokémon by its name, its kind or its Pokédex number in every box. Tap one to go to its box.
- `SORT` puts the Vault in order by number, by level or by the game they came from. You choose between the box you're
  looking at and every box.
- `SORT`, then `LIVING DEX`, gives each kind its own place by Pokédex number and leaves a gap for every kind you don't have
  yet. Extra ones and eggs go in the boxes after. It tells you how many places and gaps there will be before it starts.
- `UNDO SORT` puts everyone back where they were, as long as you haven't changed anything since.

## Living dex

`MORE`, then `LIVING DEX`, shows every kind of Pokémon by region. The ones you have, in the Vault or in any of your saves,
are in color. The missing ones are shadows.

- The button at the top picks the region and counts how many you have of it.
- The button that says `ALL` can show only the `MISSING` ones, or only the ones you've `CAUGHT`.
- `SHINY` counts only shiny ones.
- Tap a Pokémon to see where each one of its kind is. Tap one of those to go to it.

Eggs don't count until they hatch. If you hide spoilers in one of your games, a missing one shows its number and no name.

You can also open it from `COLLECTION`, the list of every Pokémon in your saves, which shows the Vault's too.

## Taken out

`MORE`, then `TAKEN OUT`, lists every Pokémon that left the Vault: which game it went to and when, and the ones you
released. If one got lost, say because you started that game over, `PUT BACK` brings it back just as it left.

The app looks through your saves first. If the Pokémon is still in one of them it says so and asks you to deposit it from
there, so you don't end up with two. If one of your saves can't be read, it names that save and asks you first.

## Keeping it safe

`SAVE` writes the Vault and every save you changed together. If one of them can't be written, none is. If the device turns
off in the middle, the app finishes or undoes the whole change the next time it opens, so a Pokémon is never lost or
copied. Each save is backed up first, and the last 20 versions of the Vault are kept beside it.

If you played one of those saves somewhere else in between, the app leaves it alone and keeps the Vault's side of the change.
You may then find a Pokémon in both places. Release the one you don't want.

The Vault is a folder named `pokedaisy-vault` inside your saves folder. If you haven't set a saves folder it's kept with the
app's own files, and uninstalling the app deletes it. `MORE`, then `VAULT FOLDER`, moves it somewhere that stays.

- `EXPORT` writes the whole Vault to one file you can keep anywhere.
- `IMPORT` adds the Pokémon of an exported file that aren't in your Vault already.

> [!NOTE]
> If your Vault was on an SD card that's out, the app doesn't start an empty one behind your back. It tells you where the
> Vault was and waits for you to put the card back or pick its folder.

## Names and colors

`MORE` also has `BOX NAME` and `THIS BOX'S COLOR` for the Vault's boxes, and `NAMES` shows the Pokémon's names under their
pictures. `UNDO ALL` goes back to how everything was last saved.
