---
title: Save editor and save trades
summary: Change a game's Pokémon, party, boxes, bag and Pokédex (from Red and Blue on the Game Boy to Omega Ruby and Alpha Sapphire on the 3DS), see what your Pokédex is missing, trade Pokémon between two of your games' saves, bring GBA Pokémon to a DS game through Pal Park, send DS Pokémon on to Black and White through Poké Transfer, or see every save's Pokémon in one list, straight in the save files.
section: player
order: 8
keywords: [game boy, gameboy, game boy color, gbc, red, blue, yellow, gold, silver, crystal, time capsule, dvs, stat experience, gen 1, gen 2, gen 6, gen 7, 3ds, nintendo 3ds, x, y, omega ruby, alpha sapphire, sun, moon, ultra sun, ultra moon, 3ds save, heartgold, soulsilver, platinum, diamond, pearl, ds save, nds save, save editor, edit save, editor, pc boxes, boxes, trade saves, trade, trading, transfer, move pokemon between games, bag, money, coins, held item, moves, save file, ivs, evs, nature, ability, shiny, gender, level, nickname, rename, friendship, pokedex, event, ticket, mystery gift, release, sort, search, party, pal park, migrate, migration, gba to ds, missing, what am i missing, complete pokedex, living dex, pokedex helper, trade back, trade and back, trade evolution, evolve by trade, collection, all my pokemon, every save, find a pokemon, poke transfer, poketransfer, black, white, black 2, white 2, gen 5, transfer lab]
---

PokeDaisy can open a game's save file while the game is closed: you can tidy its PC, change your Pokémon, or move Pokémon between two of your games, the way a trade would. It works with FireRed, LeafGreen, Emerald, Ruby and Sapphire saves (and some ROM hacks, see [ROM hacks](#rom-hacks)), in English and the other Western languages, with HeartGold, SoulSilver, Platinum, Black, White, Black 2 and White 2 saves on the DS (see [On the DS](#on-the-ds)), and with Red, Blue, Yellow, Gold, Silver and Crystal saves (see [On the Game Boy](#on-the-game-boy)). On Android, Linux, Windows and Mac it opens the 3DS games' saves as well (see [3DS games](#3ds-games)). The 3DS app has it too (see [On the 3DS](#on-the-3ds)).

Everything the editor offers is something the game itself could have: a nature, a level or a move your Pokémon could really have, never a value the game would never make.

## Save editor

On iPhone and iPad, `SAVE EDITOR` works with supported GBA saves (FireRed, LeafGreen, Emerald, Ruby and Sapphire), Gen 4 DS saves (Diamond, Pearl, Platinum, HeartGold and SoulSilver) Gen 5 DS saves (Black, White, Black 2 and White 2) and Game Boy saves (see [On the Game Boy](#on-the-game-boy)), including the DS and Game Boy carts' icons. Open it from `TOOLS` or the game's menu. Saving keeps a copy of the previous battery save under `PokeDaisy/saves/pokedaisy-backups` and makes the game start from the edited save on its next launch.

Tap `TOOLS` in the library, then `SAVE EDITOR`, and pick a game. Or open a game's menu in the library (long-press it) and pick `SAVE EDITOR` there. The editor has four pages: `POKéMON`, `BAG`, `TRAINER` and [`JOURNEY`](#journey). Nothing is written until you tap `SAVE`, and `UNDO ALL` drops every change.

With a controller or a keyboard, the D-pad moves an orange cursor (the first press puts it on the Pokémon you picked, or on the open page's button), A presses what it's on and B goes back.

### Your party and boxes

`POKéMON` shows your party beside the PC's boxes. Tap a Pokémon to see it at a glance, then:

- `CHANGE` opens its page (below).
- `MOVE`, then tap where it goes: another box slot, a box on another page, or your party. Moving one into your party takes it out of the PC, and moving a party Pokémon into a box puts it in the PC, the way the game's PC does. Tap a party Pokémon to swap the two.
- `RELEASE` lets a box Pokémon go, after you confirm.

The game's own rules still apply: a Pokémon holding mail stays in your party, your last Pokémon that can battle stays too, and an egg can't be released.

At the top of a box, the magnifier searches every box and your party by name or species (tap a result to go to it), `SORT` puts the box in order by Pokédex number, level or name, and `RENAME` changes the box's name. `NAMES`, at the bottom with the other buttons, shows each Pokémon's name under its picture, or hides them so the pictures are bigger (hidden at first). It's the same switch in `TRADE`, `PAL PARK` and `POKé TRANSFER`.

### A Pokémon's page

The left side shows its name, number, original trainer and where you met it, with a picture from your own game when PokeDaisy knows that game's art. Games whose art it doesn't know leave the space empty.

The page has four tabs. On computers, the Switch, the 3DS and the PS Vita it's one list instead, with `MORE` at the end. Rows you can change have a little arrow at their end.

- `INFO`: its nickname, level, nature, ability, gender, whether it's shiny, its held item and its friendship. You can raise its level, but never below the level it had when you opened the save. Only Pokémon you caught yourself can be renamed, like in the game.
- `STATS`: its base stats, IVs, EVs and the stats they make, with the stat its nature raises or lowers marked. Tap an IV or an EV to change it. IVs go up to 31, and EVs up to 255 for one stat and 510 in all. `MAX IVs` and `CLEAR EVs` do it all at once.
- `MOVES`: its moves and their PP. Tap one to change it, or `ADD MOVE`. Only moves it could have learned by now are offered: by level, TM, HM or a move tutor.
- `MORE`: the Pokémon as text, and `CHECK` ([below](#sets-as-text)).

A Pokémon's nature, gender, ability and shininess all come from one hidden number the game picked when you met it. When you change one of them, the editor picks another number that gives what you asked for and keeps the rest as it was.

### Sets as text

*Android, iPhone, iPad and computers.* `MORE` copies a Pokémon as text, the way Showdown and other battle sites write one, so you can paste it in a chat, a team builder or a calculator. `COPY THE PARTY`, on a party Pokémon's page, copies all of them. The names are in English whatever language your game is in, except for a ROM hack's and a Game Boy item's.

`PASTE A SET` does the opposite. Copy a set somewhere, open the Pokémon it's for, and tap it. The set changes a Pokémon you already have, so it has to be the same species: it never makes a new one. If you copied a whole team, the set for that Pokémon is the one used.

Before anything changes you see what would, and what wouldn't with the reason. The rules are the editor's own:

- The level can't go below the one the Pokémon had when you opened the save.
- Only moves it could have learned by now go in. A move that doesn't leaves the old one in its place.
- The item has to be one the editor would let it hold. In DS, 3DS, Gold, Silver and Crystal saves it has to be in your bag.
- What the text doesn't mention stays as it is.

Nothing is written until you tap `SAVE`.

### Check a Pokémon

`CHECK`, in the same place, works on every device. It looks at whether the game could have made this Pokémon: its level and experience, IVs and EVs, nature, gender, ability, held item, and its moves with their PP. It knows the egg moves too, except in the 3DS games. In the GBA games and Diamond to SoulSilver it also checks that the nature and IVs come from the same roll, the way a wild Pokémon's do.

- A line marked `!` is something the game never makes.
- A line marked `?` is something to look at. An egg move, an event Pokémon or a change you made here can give one, so it doesn't mean the Pokémon is fake.

It can't tell where or how the Pokémon was met, or whether that place has it at that level. The page lists what isn't checked. Online services have their own checks, and passing this one doesn't mean passing theirs.

### Bag

`BAG` shows each pocket. Tap an item to change how many you have or take it out, and `ADD ITEM` lists the items that pocket can hold. Key items and HMs stay as the game gave them.

### Trainer, Pokédex and event tickets

`TRAINER` shows your name, ID and play time. Tap `MONEY` or `COINS` to change them.

The `POKéDEX` window counts what you've seen and caught. `ADD MINE` marks every Pokémon in your party and boxes as caught, `ALL SEEN` marks every Pokémon as seen, and `ALL CAUGHT` marks every Pokémon as caught, even the ones you don't have.

On iPhone and iPad, `MISSING` scans your supported Game Boy, GBA, Gen 4 and Gen 5 saves and opens a trade, Pal Park or Poké Transfer with the Pokémon selected.

`MISSING` lists every Pokémon this Pokédex hasn't caught yet (the region's until you have the National Pokédex), in the Pokédex's order, and looks through your other games' saves for one of each. A row shows where the best one is (the game, then its box or party) and its level. Tap it to open the trade that brings it, with that Pokémon already picked: you only pick where it lands. For a DS game, a Pokémon in a GBA game's PC comes through [Pal Park](#pal-park). For Black, White, Black 2 and White 2, a Pokémon in a HeartGold, SoulSilver or Platinum PC comes through [Poké Transfer](#transfer-to-black-and-white): tap it to open the transfer with it picked, then pick the other five. A Pokémon that only evolves by trading counts too: one in another save that evolves as it arrives, or one of this save's own that could make a [trade and back](#trade-and-back) (tap it to open the trade with it picked). A row that can't come yet says why, by the games' own rules (no National Pokédex yet, the island part of the story, a Pokémon holding mail). `IN MY SAVES` shows only the ones that can come. Save your changes before you bring one over.

`EVENT TICKETS` lists the tickets Nintendo once handed out at events, the ones that open a ferry to a faraway island. `GET` puts one in your key items pocket, the way the event did. The game's port only takes you there after the Hall of Fame (in FireRed and LeafGreen, once you have the pass for all the Sevii Islands). A ticket you already have, or have already used, isn't offered again.

### Wonder Cards

*For DS games, wherever the editor opens their saves: not on the 3DS and PS Vita.* `WONDER CARDS` on the `TRAINER` page lists the Mystery Gift cards a Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White, Black 2 or White 2 save holds, and whether each gift is `WAITING` or `PICKED UP`.

`ADD A CARD` puts one of your own card files in the save: `.pcd` or `.pgt` for Diamond to SoulSilver, `.pgf` for Black to White 2. On computers a window opens to pick the file, or PokeDaisy's own list of folders if you're on a controller, as on the Switch. PokeDaisy comes with no cards. After you save, the delivery person has the gift, in a Poké Mart in Diamond, Pearl, Platinum, HeartGold and SoulSilver, or a Pokémon Center in Black, White and their sequels.

The game's own rules hold. A card made for another game isn't taken, nor one this save already had if the game gives it once. When the game's card album is full, throw a card away in its Mystery Gift menu first. In Diamond to SoulSilver you need the Pokédex before you can get gifts.

### Journey

`JOURNEY` shows what the save remembers of your way so far. What's on it depends on the game, and it only shows what that game's save keeps.

- `BOSSES`: the Gym Leaders, the League and the other big battles, and which ones you've beaten. Not in Diamond, Pearl and the 3DS games.
- `MET ONCE`: the Pokémon you can only meet once, in Emerald, FireRed, LeafGreen, HeartGold and SoulSilver. `CAUGHT` is one you caught. `MET` is one you fought where the game doesn't note how it ended.
- `ITEMS`: how many of the items lying around the region you've picked up, in Ruby, Sapphire, Emerald, FireRed, LeafGreen, Platinum, HeartGold and SoulSilver. Tap it for the list: `TAKEN` and `STILL THERE`, each item with its place, the hidden ones too. It's a quick way to see what you missed.
- `DAY CARE`: the Pokémon you left there, the level each had when you left it and the level it would have now. In the Game Boy, GBA and Gen 4 games it also says when an egg is waiting.
- `ROAMING`: the ones moving around the region now, with their level and the HP they have left. Not in Red, Blue, Yellow, Diamond, Pearl, Black, White, their sequels and the 3DS games.
- `HALL OF FAME`: the teams you won the League with, the newest first. The DS and 3DS games keep the date too. Tap a Pokémon to see its name.

On Linux, Windows, Mac, Switch, 3DS and PS Vita it's one list. The row you're on is shown in full beside it (on the 3DS, on the top screen): a win shows its team, and a boss or an item its place.

You can change two things here, and as always nothing is written until you tap `SAVE`.

**`BRING BACK`.** In Emerald, FireRed, LeafGreen, HeartGold and SoulSilver, a Pokémon you knocked out or ran from is there again after your next win at the League. `BRING BACK` does that now, without the win. It's only offered where the game would do it: you've won the League at least once, and you never caught that Pokémon.

Some Pokémon never come back in the game itself, even after a win at the League. In Emerald, FireRed and LeafGreen, `BRING BACK` works for most of those too, as long as your Pokédex says you never caught that kind. A few are left out because the story depends on them.

**`PUT BACK`.** In the `ITEMS` list, tap an item you took and it lies in its place again, ready to pick up. The game itself only does this for a few hidden items. The one you already have stays in your bag. Key items and HMs aren't in the list, because the story asks about them. In a randomized game the list shows the original game's items, so what you find there can be something else.

Sun, Moon, Ultra Sun, Ultra Moon and GBA ROM hacks that moved their save around don't have this page.

### Memory Link

*For Black 2 and White 2, wherever the editor opens DS saves: not on the 3DS and PS Vita.* These two games can link to a Black or White save and show flashbacks of what happened before them. On the consoles that takes two of them side by side. `MEMORY LINK`, at the top of `JOURNEY`, does it with the Black or White save in your library.

1. Open the Black 2 or White 2 save in the save editor and tap `JOURNEY`, then `LINK A SAVE`.
2. Pick your Black or White game. Its save is only read, never changed.
3. PokeDaisy says how many memories the link opens. Tap `LINK SAVES`, then `SAVE`.

In the game, the memories are in `MEMORY LIST`, under `UNOVA LINK` and `MEMORY LINK` on the first menu. The list in PokeDaisy uses the game's own words. `UNLOCKED` means the memory is in your save, and a tap (or `A`) says where in the game to go for it. Some of them also wait for you to get further in the story.

What comes over is what the game's own link takes: the Gym badges, the ending, your Hall of Fame team and your Musical props. The props only come if you've been in a musical in the older game and haven't been given the case for them in the new one yet. You can link the same save again after playing on in it, and memories you already have stay. If you link a different save, PokeDaisy tells you which trainer was there before.

## On the Game Boy

The editor opens Red, Blue, Yellow, Gold, Silver and Crystal saves too. On Android, iPhone and iPad that is in English, French, German, Italian and Spanish; on computers, the Switch, the 3DS and the PS Vita it is the English games, Yellow in all five languages, and the German Gold, Silver and Crystal. It has the same three pages. Names and pictures come from your own cart, and the save has to be one the game wrote at least once.

`POKéMON` shows your party and the PC's boxes (12 in Red, Blue and Yellow, 14 in Gold, Silver and Crystal) with their 20 places each. These games keep a box packed, so a Pokémon you put in lands at the end and the ones behind one you take out move up. `RENAME` is there for Gold, Silver and Crystal, whose boxes have names.

A Pokémon's page shows what its game has:

- `STATS` has DVs, from 0 to 15, in place of IVs, and stat experience (`EXP`, up to 65535 in each stat) in place of EVs. The HP DV comes from the other four, so it changes with them and can't be set by itself. Red, Blue and Yellow have a single Special stat.
- There's no nature or ability in these games. In Gold, Silver and Crystal a Pokémon's gender and whether it's shiny come from its DVs, so changing one picks the closest DVs that give it.
- Red, Blue and Yellow have no held items, friendship, genders or shiny Pokémon.
- `MOVES` offers what it could have learned by its level or from a TM or HM, as your cart has it.

`BAG` follows each game: one list of 20 items in Red, Blue and Yellow, and four pockets in Gold, Silver and Crystal. `TRAINER` has your money, coins and the Pokédex, `MISSING` included.

In Yellow, the Pokémon that walks behind you stays yours: it can't go to a box, be released or be traded.

ROM hacks of these games and the Japanese and Korean carts don't open in the editor.

## On the DS

A Diamond, Pearl, Platinum, HeartGold or SoulSilver save (the US carts of Diamond, Pearl and Platinum, and the hacks Renegade Platinum, Platinum Kaizo, Platinum Reforged, Sacred Gold and Storm Silver) opens the same way, with the same three pages. On `POKéMON` you get your party and all 18 boxes: move Pokémon between them, search, sort, rename boxes and release, and open a Pokémon's page to change its nickname, nature, ability, gender, shininess, IVs, EVs, level, friendship, moves and held item, with the same rules as above. The moves offered are the ones it could learn by level, TM or HM in your copy of the game (PokeDaisy reads them from it).

A held item works like the game's `GIVE` and `TAKE`: the item comes out of the bag, and the one it held goes back in. So you can only give an item the bag has, and the bag needs room for the one coming back.

`BAG` shows the game's eight pockets, medicine and battle items included, and `ADD ITEM` lists every item your copy of the game puts in that pocket. `TRAINER` has your money and the Pokédex: its counts for the region (Johto or Sinnoh) and the whole National Pokédex, and the same `ADD MINE`, `ALL SEEN` and `ALL CAUGHT`. Until your save has the National Pokédex, marking every Pokémon only marks the region's. These games have no coins or event tickets here, and the play time isn't shown yet. Diamond and Pearl's Pokédex keeps the languages a Pokémon came in for only a few kinds of Pokémon, so a traded Pokémon from another language only shows there for those.

Black, White, Black 2 and White 2 saves open the same way too, in any language, and Blaze Black 2 and Volt White 2 Redux's (with their own TMs). `POKéMON` has your party and all 24 boxes with the same moves, search, sort, renaming and release, and a Pokémon's page as above. In these games the nature is its own, so changing it changes nothing else. A Pokémon with its hidden ability keeps it. `BAG` shows the game's five pockets, where a TM is never used up, so you have one or none. `TRAINER` shows your money (up to 9,999,999), your play time and the Pokédex: Unova's and the National one. They trade with each other (see [Trade between saves](#trade-between-saves)) and get Pokémon from HeartGold, SoulSilver and Platinum through [Poké Transfer](#transfer-to-black-and-white).

## 3DS games

On Android, Linux, Windows and Mac, the saves of X, Y, Omega Ruby and Alpha Sapphire open the same way (the carts PokeDaisy plays, see [3DS games](3ds-games.md)), with the same pages. `POKéMON` has your party and all 31 boxes. On a Pokémon's page, nature, gender, ability and shininess are each their own, so changing one leaves the others alone. EVs go up to 252 for one stat. A Pokémon with its hidden ability keeps it, and one that came from an older game keeps its nature, gender, ability and shininess. `BAG` shows the game's five pockets, and `TRAINER` your money (up to 9,999,999), your play time and the Pokédex.

These four trade with each other in `TRADE SAVES`, by the games' rules: a Pokémon that evolves by trading does, and what arrives goes into that Pokédex. One that knows a move, holds an item or has a form X and Y don't have can't go to them. They don't trade with the GBA and DS games.

You can look at Sun, Moon, Ultra Sun and Ultra Moon saves, and they show up in `COLLECTION` and in each other's `MISSING`, but you can't change them or trade with them: these games refuse a save they didn't write themselves.

The save it opens is the one the game would start from: its own `main` file or, on Android, [the copy you can edit](3ds-games.md#a-copy-you-can-edit) while a change you made there is waiting. The save as it was goes to the game's backups first, where `RESTORE BACKUP` in the game's menu finds it.

On computers a 3DS game shows up in `SAVE EDITOR` and `TRADE SAVES` once you've played it in PokeDaisy and saved in the game. The pages work with the buttons as they do for the other games, and pictures and names come from your own copy of the game. If you left the game with a state to come back to, PokeDaisy starts it from the changed save instead, so the change stays.

## On the 3DS

The 3DS app has the same editor for FireRed, LeafGreen, Emerald, Ruby and Sapphire saves, and for the Game Boy ones: press **SELECT** in the library until `SAVE EDITOR` and pick a game. Its three pages are tabs along the top of the touch screen (**SELECT** steps through them, or tap one), and the top screen shows the Pokémon, item or trainer under the cursor with the buttons that work there.

- `POKéMON`: **L** and **R** go through your party and the 14 boxes. **A** picks a Pokémon up and puts it down in another place, by the same rules as above. **Y** (or `EDIT`) opens its page: a list where **LEFT** and **RIGHT** change a value step by step (or tap its arrows), and **A** opens a window to pick one (a nature, an item, a move) or to type a number. Names are typed on the 3DS's own keyboard. **L** and **R** on the page go to the next Pokémon. `BOX` renames or sorts the box.
- `BAG`: **L** and **R** go through the pockets, **A** changes how many you have (0 takes it out), and **Y** adds an item.
- `TRAINER`: your money and coins, the Pokédex marks and the event tickets. `MISSING` lists what this Pokédex hasn't caught, each with the other GBA save that has one (in grey: none yet, or one the games won't trade yet). The top screen says where it is and how it comes: a trade, one that evolves as it arrives, or one of yours that a [trade and back](#trade-and-back) evolves. Bring it with `TRADE SAVES`.

**X** saves. A copy of the old save goes to `pokedaisy-backups` first.

A Game Boy save has the same tabs, with what [those games](#on-the-game-boy) have: 20 places a box, `DVs` in place of IVs and `STAT EXPERIENCE` in place of EVs, which **LEFT** and **RIGHT** change a thousand at a time and **A** sets exactly. `MISSING` looks through your other Game Boy saves. This is the same on computers, the Switch and the PS Vita.

On Linux, Windows, the Steam Deck and the Switch, the same editor also opens DS saves: HeartGold, SoulSilver, Platinum, Diamond, Pearl, Black, White, Black 2 and White 2 (not the Japanese or Korean carts). It reads the game's `.sav` in `saves`, and the names and pictures come from the game itself, so keep the `.nds` in your games folder. A DS save has three tabs:

- `POKéMON`: **L** and **R** go through your party and the boxes, and **A** picks a Pokémon up and puts it down, as the game's PC does. One put on another trades places with it; one from a box joins the party with its stats worked out from your game; Mail and your last Pokémon that can fight stay. `RELEASE` lets the Pokémon under the cursor go (it asks first). `BOX` renames the box or sorts it by Pokédex number, level or name, and its `UNDO ALL` drops every change since you last saved. The top screen shows its level, nature, item, moves, IVs and EVs. **Y** opens its page, where **LEFT** and **RIGHT** change its level (never below the level it had in the file), nature, friendship, IVs and EVs, and **A** types a number or opens a list. `GENDER`, `SHINY` and `ABILITY` flip with **A** where the species allows it. Each of these keeps the rest: a new nature keeps its gender, its shine and its ability, and so on. `ITEM` gives it one of the items in your bag (the one it held goes back into the bag), or `NONE` takes its item; Mail stays. `NICKNAME` renames a Pokémon you caught yourself. Each `MOVE` lists the moves it knows and the ones it could learn by now (by level, or from a machine, its own or what it grew from); a new move comes with its full PP.
- `BAG`: **L** and **R** go through the pockets, and **A** changes how many of an item you have (0 takes it out). Key items and HMs stay, and so do the TMs of Black, White, Black 2 and White 2 (one of each in those games). `ADD ITEM` (or **Y**) lists the items your game keeps in that pocket that you don't have yet, read from the game itself.
- `TRAINER`: your money (**A** changes it) and your Pokédex: `REGISTER` marks every Pokémon in your party and boxes as caught, and `ALL SEEN` and `ALL CAUGHT` mark every Pokémon your Pokédex lists (the region's own until you have the National Pokédex). Each asks first. `MISSING` lists what this Pokédex hasn't caught and, as on a GBA save, which of your other DS saves of the same generation can bring each one.

`TRADE SAVES` works as above: **L** and **R** reach the party and the boxes on each side, **X** switches sides, **Y** trades (a Pokémon that evolves by trading asks first: `EVOLVE`, or `DON'T` to trade it as it is; one picked alone that the other game would evolve makes a [trade and back](#trade-and-back)), `UNDO ALL` drops the trades you made, and **SELECT** (or `SAVE`) writes both saves together. If you leave or close PokeDaisy with trades or changes not saved, it asks first. DS saves trade too, by the games' rules: HeartGold, SoulSilver, Platinum, Diamond and Pearl with each other, and Black, White, Black 2 and White 2 with each other. What arrives goes into that Pokédex, one that evolves by trading asks first, and a [trade and back](#trade-and-back) works the same way.

## Trade between saves

On iPhone and iPad, `TRADE SAVES` works with supported Game Boy, GBA, Gen 4 and Gen 5 saves (within each generation, and between the two Game Boy ones). Each game needs a readable battery save.

PokeDaisy backs up both saves and recovers an interrupted write before opening a game. If one of your saves is on removable storage, reconnect it so PokeDaisy can finish recovering.

Tap `TOOLS` in the library, then `TRADE SAVES`, and pick the game to trade from and then the one to trade with. `BACK` on the second pick lets you choose the first game again, and `BACK` from the trade takes you back to `TOOLS`. (In a game's `SAVE EDITOR`, `TRADE` starts a trade from that game, and `BACK` returns to its boxes.)

Each game shows its party over its boxes. Pick a Pokémon on one side, then a Pokémon or an empty slot on the other, in the party or the PC: a Pokémon for a Pokémon (`TRADE`), or one sent over (`SEND`). An empty party slot puts the Pokémon at the end of that party. `SAVE` writes both saves together.

Red, Blue and Yellow trade with each other, and so do Gold, Silver and Crystal. Between the two groups, a trade goes through the Time Capsule, with its rules:

- Only the first 151 Pokémon can go back to Red, Blue and Yellow, and only with moves those games have. An egg can't go, and neither can a Pokémon holding mail.
- The Time Capsule has to be open in the Gold, Silver or Crystal save. The game opens it the day after you meet its maker in Ecruteak City. Until then, `TRADE` says so.
- Red, Blue and Yellow have no held items, but a Pokémon keeps the one it holds out of sight and has it again when it goes back. One caught there may arrive holding an item, as in the real games.

Game Boy games don't trade with GBA or DS games.

Diamond, Pearl, Platinum, HeartGold and SoulSilver trade with each other (not with the GBA games). Any Pokémon can go, eggs too, except the Spiky-eared Pichu, and one holding mail can only go to the other game's party. A Pokémon holding an item Platinum doesn't have (some of HeartGold and SoulSilver's newer items) can't go to Platinum, and one holding an item Diamond and Pearl don't have, or in a form only Platinum has (Rotom's appliance forms, Shaymin's Sky Forme), can't go to Diamond or Pearl. What arrives is registered in the Pokédex, as in a real trade.

Black, White, Black 2 and White 2 trade with each other the same way. A Pokémon holding an item Black and White don't have (some of the sequels' newer items) can't go to them. The pair that only evolves when traded for each other evolves when you trade one for the other with `TRADE`, not when one is just sent over.

The games' own trade rules apply. FireRed and LeafGreen only trade with Ruby, Sapphire and Emerald after the island part of their story, a game without its National Pokédex yet only takes Pokémon from its own regional one, and a party has to keep at least one Pokémon that isn't an egg. A Pokémon that evolves when traded evolves when it arrives, as it would with a cable. If you'd rather trade inside the games themselves, see [Link play](link-play.md).

### ROM hacks

The editor also opens saves of these ROM hacks: Unbound (and its French, German, Italian and Spanish translations), Radical Red, Amethyst, GS Chronicles, Sword and Shield Ultimate Plus, Gaia, Let's Go, Elysium, Clover, SoulGold (v1.1.4 and v1.2), Lazarus, Heart and Soul, Wishes of Tomorrow, Dreamstone Mysteries, Too Many Types 2, Emerald Legacy, Emerald Kaizo, Emerald Seaglass, Recharged Emerald (Rebalanced too), Glazed, Orange Islands, Ultra Violet, Ash Gray and FireRed Rocket Edition, and a randomized FireRed or Emerald. It reads each one's own rules from the ROM it's played with (its Pokémon, moves, items and who learns what), so it only offers what that hack could really have. A hack's save trades only with another save of the same hack, its `MISSING` follows the hack's own Pokédex, and Pal Park only takes Pokémon from the five original games. A randomized game is still the original game underneath, so it trades with the others as before.

A hack's `BAG` has the pockets the hack has: Medicine in Recharged Emerald and Heart and Soul, Medicine and Battle Items in Dreamstone Mysteries and Too Many Types 2, Medicine, Held Items and Mega Stones in SoulGold. In the newer hacks a Pokémon's page also offers its hidden ability where the species has one, and the Pokédex is the hack's own. Unbound, Radical Red, Amethyst, GS Chronicles and Sword and Shield Ultimate Plus show all 25 of their PC boxes. Their boxes keep less than a party Pokémon does, so a Pokémon you put in a box loses its contest stats and ribbons and comes back with full PP, as it does in the game. Emerald Imperium, Team Rocket Edition 2026 and Generation 3 Evolved keep their whole save in one block with no backup copy, so the editor leaves them alone for now, and so do hacks that keep their Pokémon their own way (Elite Redux, Emerald Rogue and the like) and SoulGold v1.2.1.

On the DS, Renegade Platinum, Platinum Kaizo, Platinum Reforged, Sacred Gold, Storm Silver, Blaze Black, Volt White and the Black 2 and White 2 Redux games open too. They trade only with a save of the same hack (Sacred Gold with Storm Silver, Blaze Black with Volt White, and the two Redux games with each other), and Pal Park and Poké Transfer are for the original games. Heartfelt Gold and Origin HeartGold open too, with their bigger PC (30 and 24 boxes) and the newer Pokémon they add, and each trades only with another save of the same game. HG Reloaded's saves don't open yet.

### Trade and back

Some Pokémon only evolve when they're traded. Pick one on its own (nothing on the other side) and, if the other game would evolve it, the button reads `TRADE AND BACK`. It goes to the other game, evolves there as it arrives (using up the item it needed), and comes straight back to the same place in its own game, the way two players trade back and forth. Both games' Pokédexes register it, as two real trades would. The other game needs one free box place for the trip. If the way back isn't allowed (say the evolved Pokémon isn't in the regional Pokédex of a game without its National one), nothing happens at all.

## Pal Park

In Diamond, Pearl, Platinum, HeartGold and SoulSilver, Pal Park brings Pokémon over from a GBA game. PokeDaisy does it with the two saves on Android, iPhone and iPad: tap `TOOLS` in the library, then `PAL PARK`, pick the GBA game (FireRed, LeafGreen, Emerald, Ruby or Sapphire) and then the DS game.

The GBA game's PC is on one side and the DS game's on the other. Tap six Pokémon in the GBA game's boxes (tap one again to put it back), then `MIGRATE`. They leave the GBA game and land in the DS game's PC, in the first free places from the box its PC is on, framed so you can see them. You can bring more sixes, `UNDO ALL` puts everything back, and `SAVE` writes both saves together.

It keeps the DS games' own rules:

- The DS game needs its National Pokédex, and the GBA game has to be in the same language.
- Exactly six go at a time, from the PC boxes, never the party, and the GBA game's PC needs at least six.
- An egg can't go, nor a Pokémon that knows an HM or holds mail or a key item.

Each one arrives the way the real Pal Park makes it: the same Pokémon with its trainer, nature, IVs, EVs, moves (at full PP), ribbons and ball, its friendship back to the start, and "met at Pal Park" today at the level it has now. It counts as caught in the DS game's Pokédex. You don't have to wait a day between two sixes, or catch them in the park: all six are always caught there in the end anyway.

## A GBA game in the DS's second slot

A real DS had a second slot for GBA games, and Diamond, Pearl, Platinum, HeartGold and SoulSilver look for one there. You can put one of your own in: open the DS game's menu in the library (on computers, press B or right-click the game), pick `GBA SLOT`, then the GBA game. `NONE` takes it out again. It counts from the next time you start the DS game (on Android, iPhone and iPad `RESTART GAME` is enough), and each DS game remembers its own.

On computers and the Switch it needs the melonDS core. Where there are two DS cores, as on Linux handhelds and the Switch, set [`DS CORE`](linux.md#the-menu) to `MELONDS` first.

The list shows the games the DS game would see: FireRed, LeafGreen, Ruby, Sapphire and Emerald in the DS game's language. ROM hacks aren't there, as their saves are laid out in their own way.

What you get is what the DS games do with it:

- **Wild Pokémon**: in Diamond, Pearl and Platinum, some places have extra wild Pokémon that depend on which GBA game is in. You need the National Pokédex first.
- **Migrate**: once you have the National Pokédex, the DS game's main menu gets a new line to migrate from the GBA game. Pick six Pokémon from its boxes and they move to Pal Park, where you catch them. The game says it can't be undone, and that you can only do it again a day later.

Migrating takes the six out of the GBA game's save. PokeDaisy backs that save up first, writes it only after the DS game has saved, and tells you when it's done. The GBA game then starts from its save the next time, not from where you left it. If its save changed in the meantime, or can't be written, PokeDaisy leaves it alone and says so.

Two things to know:

- Save states of the DS game don't go back in time for the GBA game. If you load a state from before you migrated, the six are gone from the GBA game and not in the DS game either. `RESTORE BACKUP` in the GBA game's menu brings them back.
- The slot needs a save made in the GBA game for migrating. The wild Pokémon only need the game.

If you just want to move Pokémon, [Pal Park](#pal-park) in the save tools is quicker: no waiting a day and nothing to catch.

## Transfer to Black and White

Black, White, Black 2 and White 2 take Pokémon from Diamond, Pearl, Platinum, HeartGold and SoulSilver through the Poké Transfer Lab. PokeDaisy does it with the two saves on Android, iPhone and iPad: tap `TOOLS` in the library, then `POKé TRANSFER`, pick the game to send from (`SEND FROM`), then the one to send to (`SEND TO`).

It works like [Pal Park](#pal-park): tap six Pokémon in the first game's boxes, then `TRANSFER`. They land in the first free places of the other game's PC, from the box its PC is on, framed so you can see them. `UNDO ALL` puts everything back, and `SAVE` writes both saves together.

It keeps the Lab's rules:

- The receiving game needs its National Pokédex, and both games have to be in the same language.
- Exactly six go at a time, from the boxes.
- An egg can't go, nor a Pokémon that knows an HM (the sending game's own HMs), nor the Pichu with the spiky ear.
- A held item goes back into the sending game's bag, so each one arrives holding nothing (the bag needs room for them).

Each one arrives the way the Lab makes it: the same Pokémon with its trainer, nature, IVs, EVs, moves (at full PP), ribbons and ball, its friendship back to the start, and "arrived" today at the level it has now. It counts as caught in the receiving game's Pokédex. You don't have to play the catching game on the other side: all six always make it.

## Collection

On iPhone and iPad, `COLLECTION` lists Pokémon from all your supported Game Boy, GBA, Gen 4 and Gen 5 saves. Tap a Pokémon to open its save in the editor, pick it for a trade or send a GBA PC Pokémon to Pal Park.

On the 3DS and the PS Vita, `COLLECTION` is the button under the games in the library's `SAVE EDITOR` (or `Y` there). It lists the Pokémon of all your FireRed, LeafGreen, Ruby, Sapphire and Emerald saves and your Game Boy ones, party and boxes, with the level, the game and where each one is, a gold mark beside a shiny one. `X` changes the order (by game, by level, by name) and `Y` shows only the shiny ones. `A` opens that save in the editor on that Pokémon, and `BACK` from the editor brings you back to the list.

Tap `TOOLS` in the library, then `COLLECTION`, to see every Pokémon in all your saves in one list: the party and every box of each game the save editor can read. The title counts them, and how many different kinds you have. Each row shows the Pokémon's number, name and level, with the game and the box it's in (or `PARTY`) under it, and a `SHINY` tag on a shiny one.

On Android the list shows the Pokémon in your [Vault](vault.md) too, and its `LIVING DEX` counts them.

- Type in the box at the top to find one by its name or its species.
- `ALL GAMES` picks one game to show, `SHINY` shows only shiny ones, and the order button sorts by Pokédex number, by level or by game.
- The view button lays them out as a `LIST`, a `GRID` of pictures (with `NAMES` to show their names) or `CARDS`, each with its name, species, level, game and box. Each Pokémon is drawn as its own game draws it.

While the saves are being read, a rocking ball shows it's working: with many games that takes a moment, in the save editor's game list too.

Tap a Pokémon for what you can do with it:

- `OPEN` opens its game in the save editor, with that Pokémon picked.
- `TRADE` asks which game to trade with (one of the same generation), then opens the trade with it picked. 
- `PAL PARK` (a GBA game's Pokémon in a box, when you have Diamond, Pearl, Platinum, HeartGold or SoulSilver) asks which DS game, then opens Pal Park with it picked.

`BACK` from any of them comes back to the collection, read again, so what you changed shows.

## Look at a save

*Everywhere except the 3DS and PS Vita.* PokeDaisy doesn't play Brilliant Diamond or Shining Pearl, but it can show you what's in one of their saves. You need the save as a file, which is named `SaveData.bin`.

1. Open `LOOK AT A SAVE` in the library's `TOOLS`.
2. Pick `OPEN A FILE`, then the save. `LOOK IN A FOLDER` (not on iPhone and iPad) finds the saves in a folder and in the folders inside it. If there are several, you pick one from a list.

You get the save editor's pages, without the parts that change anything: `POKéMON` with the party and all 40 boxes, `BAG`, and `TRAINER` with the money, the play time and the Pokédex. `SEE` opens a Pokémon's page, with its IVs, EVs and moves, and its `MORE` tab copies it as text. On computers and the Switch, pick a Pokémon to open its page. On computers, `COPY AS TEXT` is at the end of it. If a mint was used on a Pokémon, `STATS' NATURE` is the nature its stats follow.

- The file is only read, so the save stays exactly as it was. That also means you can't trade from it, and it isn't in `COLLECTION`.
- Names of Pokémon, moves and items are in English. The sprites come from a DS game in your library. Without one you see the names alone, or a ball for each Pokémon on computers and the Switch.
- PokeDaisy doesn't have these games' base stats, so a Pokémon in a box shows a dash for its stats. In the party you see them as the game saved them.
- If a line says the save is damaged or was changed outside the game, some of what you see may be wrong.

## Your saves stay safe

Each save is backed up before it's changed (see [Backups and RESTORE BACKUP](saves.md#backups-and-restore-backup)), and the change is only written if the file is still exactly what PokeDaisy read. The game then starts from the new save rather than resuming, so an old resume can't put the old save back. A save state you made before the change still holds the old save, so don't load one afterwards.

> [!TIP]
> Close the game before you edit its save: the library has to be in front.
