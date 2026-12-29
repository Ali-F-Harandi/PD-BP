---
title: Your game library
summary: Add games, sort and favorite them, set covers, and use each game's menu for saves, info, cheats and more.
section: start
order: 4
keywords: [shortcut, home screen, launcher icon, search, find a game, filter, support, donate, donation, tip, patreon, ko-fi, kofi, buy me a coffee, games list, add rom, import, folder, folders, multiple folders, several folders, add folder, zip, 7z, archive, cover, box art, artwork, icon, steamgriddb, rename, delete, hide, favourite, star, sort, grid, list view, frontend, es-de, esde, iisu, cocoon, launcher, filter, tabs, recently played, history, hacks, game boy, gbc, gba, console, platform, patch, patching, bps, apply patch, base rom, checksum, crc32, rom hack patch, tools, toolbox, rail, bottom bar, where is settings, small screen, rg ds, cartridges, cartridge view, carousel, cover flow, coverflow, spotlight, immersive, library view, size, bigger, smaller, r3, zoom, columns, screenscraper, screen scraper, scraper, fanart, wheel, game media, videos, randomize, randomizer, randomise, randomiser, randomized run, random starters, random wild, random trainers, shuffle, seed, random evolutions, random abilities]
---

The library is the first thing you see when you open PokeDaisy: every game you've added, in the order you pick. Tap a game to play it.

The first time you play a big game, like a DS game or one in a `.zip`, PokeDaisy reads it through before it starts, which can take a few seconds. The library dims and a little red and white ball rocks in the middle until the game opens; nothing else can be tapped meanwhile.

![The library in list view: GAMES, TOOLS and SETTINGS down the left, the header's sort, search, view, add, refresh and help buttons, a row of coloured quick views (ALL, FAVORITES, RECENT, GB, GBC, GBA, DS, HACKS) and the games under them](shots/library-list.png "The library in list view")

The buttons in the header, from left to right:

| Button | What it does |
| --- | --- |
| Sort | Picks the order of your games (see [Sorting](#sorting-and-favorites)). |
| Search | Finds a game by its name or file name (see [Searching](#searching)). |
| View | Picks how your games are shown (see [Views](#views)). |
| `+` | Adds games: `ADD A ROM FILE`, `ADD A ROMS FOLDER`, `MANAGE ROMS FOLDERS`, `PATCH A ROM` or `ADD A GAME KIT` (see [Adding games](#adding-games) and [Game kits](game-kits.md)). |
| Refresh | Looks through your ROMs folders again and tells you what it found. |
| `?` | Opens this manual. |

The game you have open says `PLAYING`, and a small save icon next to a name means it has a save file.

## Views

The view button in the header opens `LIBRARY VIEW`:

- `LIST`: one game per row, with its cover, its name and where its file is.
- `GRID`: covers side by side, the name under each. A name too long for its tile scrolls once the cursor rests on it.
- `CARTRIDGES`: each game a cartridge standing in a rack, the game's cover as its label, the cartridge shaped for its console (a Game Boy cart, an Advance cart, a DS card). Signed in to [ScreenScraper](#game-media-from-screenscraper), an original game shows a picture of its own cartridge instead. The one you pick rises out of its slot with its name and facts above the rack; tap it again (or press A) and it slides into its slot and the game starts.
- `CAROUSEL`: the covers in a row turned like you're flipping through them, the one in front big and the others angled away, with its art blurred behind and its name under it.
- `SPOTLIGHT`: the game you pick across the whole view (its art slowly drifting, its logo or name, its facts, `PLAY` and its menu), the others in a row along the bottom.

In `CARTRIDGES`, `CAROUSEL` and `SPOTLIGHT` one game is in front: swipe the row or tap another (or move the D-pad onto it) to bring it forward, tap the one in front to play it, and long-press any of them for its menu. A swiped row always stops on a game, and the name follows along. With a controller the D-pad moves between the games only: A plays the one in front, Y opens its menu, and B goes up to the tabs over the games. In every view the D-pad starts on the games when you open the library, and after you pick another view, sort them or refresh. The art behind is the game's background picture and logo from [ScreenScraper](#game-media-from-screenscraper) when you're signed in, else its cover. On the dual-screen launcher these three show as the grid, since the second screen already shows the game.

Press R3 (click the right stick) to change the size of what the view shows. In `LIST` it makes the rows bigger, then smaller, then back. In `GRID` and `SPOTLIGHT` it shows one more game across, then two more, then one fewer, then back to the start (5 across on the AYN Thor, more or fewer on other screens to suit their size). Each view keeps the size you left it at.

While a game starts (or you switch to another one), its name and a spinner cover the screen in your THEME's colours until its first picture is up. A game with a background picture from [ScreenScraper](#game-media-from-screenscraper) shows it there. 3DS and Wii games can take a few seconds there.

## Games, tools and settings

Down the left edge of the library are three buttons: `GAMES`, `TOOLS` and `SETTINGS`. On a phone held upright they sit in a bar along the bottom edge instead. `MENU BAR` in Settings (the `LOOK` group, under `LOOK OPTIONS`) puts them where you like: `AUTO` (that way), `LEFT`, `RIGHT`, `TOP` (under the header) or `BOTTOM`, and `MENU BAR SIZE` `COMPACT` shows their icons alone, smaller (`NORMAL` keeps their names, even on a small screen). The dual-screen launcher keeps them on the left or the bottom, where its buttons reach them. They stay on screen whichever one is open, and the page beside them changes. On a small screen, like the RG DS's or a phone held sideways, they show their icons alone under `MENU BAR SIZE` `AUTO` (the controller, the toolbox and the gear) and the rest of the library packs in tighter: a lower header, smaller covers, one line per game, so more of your games fit.

- `GAMES` is your library, the games and the quick views over them.
- `TOOLS` shows, in the games' place, what PokeDaisy can do with your games besides playing them. Tap one to open it. Its header has only the help button, since sorting and adding are for your games.
- `SETTINGS` shows Settings in the same place, under the library's header. Tap `SETTINGS` again on one of its pages to go back to the first one, and `BACK` from there takes you to your games.

| Tool | What it does |
| --- | --- |
| `PATCH A ROM` | Turns a `.bps`, `.ips`, `.ups` or `.xdelta` patch into a game (see [Patch a ROM hack](#patch-a-rom-hack)). |
| `SAVE EDITOR` | Opens a game's save (a GBA game, Diamond / Pearl / Platinum / HeartGold / SoulSilver, or Black / White and their sequels): move Pokémon between the party and the PC, change a Pokémon's nature, IVs, EVs, level and moves, the bag, money and Pokédex, and see what the Pokédex is missing (see [Save editor and save trades](save-trade.md)). |
| `RANDOMIZE` | Makes a new, shuffled game from your Red, Blue, Yellow, Gold, Silver, Crystal, FireRed, LeafGreen, Ruby, Sapphire, Emerald, Platinum, HeartGold, SoulSilver, Black, White, Black 2 or White 2 (see [Randomize a game](#randomize-a-game)). |
| `TRADE SAVES` | Trades Pokémon between two of your games' save files, from the party or the PC, or sends one away and back to evolve it (see [Save editor and save trades](save-trade.md)). |
| `LINK PLAY` | Runs two to four GBA games joined as if by a link cable, to trade and battle between them (see [Link play](link-play.md)). |
| `VAULT` | Boxes of your own outside every game: put Pokémon in from one save and take them out to another whenever you like. Android only (see [The Vault](vault.md)). |
| `COLLECTION` | Every Pokémon in all your saves in one list, to search, sort and open, trade or send to Pal Park (see [Collection](save-trade.md#collection)). |
| `PAL PARK` | Brings six Pokémon from a GBA game's PC to Diamond, Pearl, Platinum, HeartGold or SoulSilver, the way the DS games' Pal Park does (see [Pal Park](save-trade.md#pal-park)). |
| `POKé TRANSFER` | Sends six Pokémon from Diamond, Pearl, Platinum, HeartGold or SoulSilver to Black, White or their sequels, the way the Poké Transfer Lab does (see [Transfer to Black and White](save-trade.md#transfer-to-black-and-white)). |
| `LOOK AT A SAVE` | Shows the party, boxes, bag and Pokédex of a Brilliant Diamond or Shining Pearl save from a file, without changing it (see [Look at a save](save-trade.md#look-at-a-save)). |

A green dot on `TOOLS` means one of them is new. `BACK` on the tools takes you back to your games.

![TOOLS open: a card for each tool, with its icon, its name and a line on what it does](shots/library-tools.png "The tools")

## Quick views

The row of coloured buttons under the header narrows the library down to one kind of game. Tap one to see only those games; the open one is filled with its colour. The number on each says how many games it holds.

| View | What it shows |
| --- | --- |
| `ALL` | Every game. |
| `FAVORITES` | The games you starred (see [Sorting and favorites](#sorting-and-favorites)). |
| `RECENT` | Every game you've played, the one you played last first, whatever the sort order. |
| `GB` | Game Boy games, like Red, Blue and Yellow. |
| `GBC` | Game Boy Color games, like Crystal, and the ones that also play on a Game Boy, like Gold and Silver. |
| `GBA` | Game Boy Advance games. |
| `DS` | Nintendo DS games. |
| `HACKS` | ROM hacks. A copy of an original game from a collection, with its saving patched for instance, is not one. |
| `RANDOM` | Randomized copies of your games, the ones [RANDOMIZE](#randomize-a-game) makes and other randomizers' too. |

The console views and `HACKS` use the same colours as the covers of games without art (see [Cover art](#cover-art)). They and `RANDOM` only show while your library has such a game. A randomized game is in its console's view too. Its cover also carries a small green die in the corner, so you can tell it from the original at a glance. A hack is in `HACKS` and in its console's view too, so a FireRed hack shows under `GBA` as well.

![The GBC quick view open: its button filled in yellow stripes, and only the Game Boy Color games listed](shots/library-views.png "A quick view")

With a controller, L and R open the view before or after this one, from anywhere in the library. Small L and R keys at the ends of the row show it (a tap on them works too).

The library remembers the view you picked, also after you close the app. A view that has nothing yet tells you how to fill it.

Want them in another order? Hold a quick view until it lifts, then drag it left or right and let go. The library keeps your order.

## Adding games

There are three ways to get games into the library. Use whichever suits you; they mix fine. A ROM hack that comes as a patch is made into a game with [Patch a ROM hack](#patch-a-rom-hack).

### Link your ROMs folders

The easiest way if you already keep your games in folders. Link them in first-time setup, with `+` > `ADD A ROMS FOLDER` in the library, or in Settings > `FOLDERS` > `ROMS FOLDERS` with `ADD FOLDER`.

- You can link as many folders as you like. Linking just the ones with your games (say `ROMs/gba`, `ROMs/gbc` and `ROMs/nds`) is quicker to look through than one big folder that holds every system's games.
- Every supported game in them shows up in the library.
- Games are played right where they are. Nothing is copied, so they take no extra space.
- The folders are checked for new games every time you come back to the library, quietly: new ones just turn up in the list. Rather it didn't? Turn off `LOOK FOR NEW GAMES` in Settings > `FOLDERS`. `RESCAN` (in `ROMS FOLDERS`) or the refresh button still checks them whenever you ask.
- When you ask, or link a new folder, `LOOKING FOR GAMES…` shows how far it is. The games appear as they're found, each with a picture of its console until its name and cover are in, and you can play in the meantime. A big folder takes the longest the first time, for example after you import a settings file on a new device.
- `+` > `MANAGE ROMS FOLDERS` opens the list of linked folders, with how many games each one has. `REMOVE` takes a folder's games out of the library. Your files stay where they are.
- A folder inside one you already linked is already covered, so it isn't added twice. Link a folder that holds ones you linked before, and it takes their place.

Games in a linked folder are your own files, so the library never deletes them. Their menu has `HIDE` instead of `DELETE`, except for games PokeDaisy made itself with [`RANDOMIZE`](#randomize-a-game), which you can delete wherever they are.

### Import with +

Tap `+` in the header, pick `ADD A ROM FILE` and pick a game file. PokeDaisy copies it into its own games folder and adds it to the library. If the file is zipped, it's unpacked as it's imported.

If the companion can't read the game, you're told it's `NOT SUPPORTED` and asked whether to add it anyway: the game still plays, only the companion won't show its party, map, items or battles.

### Open a file with PokeDaisy

Tap a game file in your file manager or a finished download and pick PokeDaisy: it's added to the library the same way and starts. Computers can do it too, see [Open a game from its folder](linux.md#open-a-game-from-its-folder).

### Copy files into the app's folder

Games copied straight into `Android/data/com.pokedaisy.app/files/roms/` on the device (with a file manager or from a computer) show up too. Tap refresh in the library after copying.

### Patch a ROM hack

Most ROM hacks come as a patch: a file that turns a game you already have into the hack. PokeDaisy can apply the two usual kinds for you, `.bps` (most GBA and Game Boy hacks) and `.xdelta` (most DS hacks), and the older `.ups` and `.ips` too.

1. Tap `+` and pick `PATCH A ROM` (it's also under `TOOLS`), then pick the patch file. Picking a patch with `ADD A ROM FILE`, or opening one with PokeDaisy from a file manager, does the same.
2. PokeDaisy reads the patch and looks through your library for the game it was made for. A `.bps` patch names that game by its checksum (CRC32, a fingerprint of every byte), so it finds the right file whatever it's called, zipped ones too. An `.xdelta` patch has no such fingerprint of its game, only one of every block of the result, so PokeDaisy tries the patch against your games and takes the one where every block comes out right (zipped games are left out there). A `.ups` patch names its game by checksum like a `.bps` one. You don't pick it yourself.
3. When it's found, you see the patch, the game it goes on and where the patched game will be saved. Tap `APPLY PATCH` and a bar shows how far along it is.
4. When it's done, you're told where the new game is. If the companion can read it, it's in your library right away and `PLAY` starts it.

Your original game is never changed: the patched game is a new file, named after the patch (`My Hack.bps` makes `My Hack.gba`). It goes with your other games of its kind: a linked folder called `gba`, `gb`, `gbc` or `nds`, else the folder the original game is in, else PokeDaisy's own games folder. If a file with that name is already there, the new one gets a number (`My Hack (2).gba`); the same patched game made before is just kept.

If you see `BASE ROM NOT FOUND`, none of your games is the one the patch wants. For an `.xdelta` patch the message names the closest game you have and how many blocks didn't fit: that means you have another dump of the right game (for example a DS game without the extra part newer dumps carry), and the patch needs the exact one it was made from. For a `.bps` patch, none of your games has the checksum the patch wants. The message says which game it is when PokeDaisy knows it (an exact version, such as the first or second release of FireRed). Add that game to your library or a ROMs folder, then try again. Most hacks want a clean, unmodified US FireRed or Emerald: a game that was already patched, or another language or version, has a different checksum.

An `.ips` patch is the exception: it says nothing about the game it was made for and has no checksums at all. PokeDaisy takes a game of yours when the patched result is a hack it knows. Otherwise it goes by the patch's file name: if the name says the base game (for example `Hack (FireRed).ips`) and your library has exactly one copy of that game, it uses it, and the window says it was matched by name and couldn't be checked. If neither works, rename the patch to include its base game, keep one copy of that game, and try again. When a hack offers a `.bps` or `.ups` patch as well, pick that one instead.

X Legacy and Y Legacy, the 3DS hacks, come as a `.zip` of patches: pick that zip the same way and PokeDaisy builds the hack from your own decrypted Pokémon X or Y (see [3DS games](3ds-games.md#x-legacy-and-y-legacy)).

If the companion doesn't support the patched game, you're told so and it stays out of the library, but the file is still saved. `ASK FOR SUPPORT` asks for the game to be added. If it was saved in PokeDaisy's own games folder, Settings > `HIDDEN GAMES` can still show it in the library.

On the 3DS and the PS Vita, put the `.bps` file in the games folder (`sdmc:/pokedaisy/roms/` on a 3DS, `ux0:data/pokedaisy/roms/` on a Vita) and pick it under `PATCH A ROM` in the library's `SETTINGS`. The row shows `LOOKING…` while it finds the game, then how far along it is; the patched game is saved in the same folder and picked on the games page. `NO ROM FITS` means none of your games there is the one the patch wants, and `DAMAGED PATCH` that the file is cut short or damaged. Only `.bps` patches work there, and a big hack takes a while on an older 3DS.

### Randomize a game

A randomized run plays a game you know with everything shuffled: a different first partner, other Pokémon in the grass, new teams for every trainer. `RANDOMIZE` under `TOOLS` makes one from your own copy of an English game: Red, Blue, Yellow, Gold, Silver or Crystal (its second release, Rev 1) on the Game Boy, FireRed or LeafGreen (their second release, Rev 1), Ruby or Sapphire (their third, Rev 2), Emerald, or on the DS Platinum (its second release, Rev 1), HeartGold, SoulSilver, Black, White, Black 2 or White 2. A zipped DS game works too: it's unpacked into the new file as it's made.

RANDOMIZE asks three things, a page each. `BACK` (or the arrow at the top) goes back a page.

1. Tap `TOOLS`, then `RANDOMIZE`. PokeDaisy looks through your library for those games.
2. **Which game?** Pick the system first (`NINTENDO DS`, `GBA` or `GAME BOY`), then the game. With games for only one system the games show at once, and with only one game this page is skipped.
3. **How random should it be?** Pick a style:

| Style | What it shuffles |
| --- | --- |
| `CLASSIC` | New starters that evolve twice, wild Pokémon area by area, gift Pokémon and trainers' teams, each swap close in strength, no legendaries. The leaders keep their own types and your rival carries one of the new starters. |
| `WILD ONLY` | The same starters, wild and gift Pokémon, but trainers keep their teams. |
| `CHAOS` | Everything: any Pokémon as a starter, a random one in every encounter, gift Pokémon, trainers' teams and held items, the items lying around, base stats, abilities, the moves Pokémon learn and what they evolve into, legendaries allowed. |
| `LAST TIME` | The settings you used the last time you made a game. It shows once you've made one. |
| `CUSTOM` | Pick every setting yourself, on seven short pages: `POKéMON`, `WILD POKéMON`, `RULES`, `TRAINERS`, `ITEMS`, `EXTRAS` and `MOVES` (below). |

4. **Ready.** The last page says in plain words what will change. `GAME` and `STYLE` take you back to change them, and `SEED` is the number the shuffle is made from: the same game, settings and seed always make the same game, so a friend can play the same run. Tap it for another number. Then tap `RANDOMIZE`. When it's done, the new game is in your library as, for example, "Pokémon Ruby (Randomized, seed 123456)", so two runs of one game are easy to tell apart, and `PLAY` starts it.

`CUSTOM`'s pages. Under each row a short line says what its setting does right now, and the `STARTERS`, `WILD POKéMON`, `WILD TYPES` and `GYM TYPES` lists say what each choice does too. The `POKéMON` and `WILD POKéMON` pages:

| Row | What it does |
| --- | --- |
| `STARTERS` | The three Pokémon you choose your partner from. `EVOLVE TWICE` (the default) picks Pokémon that evolve two times, like the real ones; `ANY POKéMON` can be anything but a legendary; `AS THEY ARE` keeps them. In FireRed and LeafGreen the professor names the new ones when you choose; in Platinum the briefcase and in HeartGold and SoulSilver Professor Elm's machine show them, each with its name, and in Red, Blue, Black, White, Black 2 and White 2 every scene that names your starter (your rival's pick too) names the new ones. In Black and White the screen you choose on shows the new three as outlines and names each one, but the picture when you pick a ball, and its type, are still the original partner's. In Yellow your partner and your rival's stay as they are, since the story is built around them. |
| `RIVAL` | `ON` makes your rival carry the new starter the game gives them, at the stage their old one was, so it evolves as the story goes on. Their other Pokémon are shuffled like any trainer's. Not in Yellow, whose rival never had a starter. |
| `WILD POKéMON` | What you meet in the grass, caves, water and with a rod. `PER AREA` (the default) swaps each kind of Pokémon for another on each route, so a route still has its common and rare ones. `EVERY ENCOUNTER` picks anew for every slot, `SWAPPED EVERYWHERE` swaps each kind for one other kind across the whole game, and `AS THEY ARE` keeps them. |
| `GIFTS` | `SHUFFLED` swaps the Pokémon the game gives you or leaves waiting for you: gifts, Game Corner prizes, fossils and the ones that sit on the map until you battle them. Every place the game names one (its cry, its picture, the battle) follows. Pokémon that roam aren't swapped. On the GBA and Game Boy games the people who trade with you change too: each offers a new Pokémon and asks for one that lives in the wild in your game, so every trade can be made. The `GUIDE` shows the new trades. On by default in `CLASSIC`, `WILD ONLY` and `CHAOS`. |
| `WILD LEVELS` | Raises every wild Pokémon's level by `+10%`, `+25%` or `+50%` (never past level 100), for a harder run or one that moves faster. It works with `WILD POKéMON` set to `AS THEY ARE` too. |
| `WILD TYPES` | What types the wild swaps keep to, place by place. `OFF` (the default) lets any Pokémon turn up anywhere. `HABITATS` makes them fit the place: Water types in the water and on a rod, Rock and Ground types in the rocks you smash, and Rock, Ground, Poison, Steel and Dark types in caves, with grass and everywhere else open to anything. `ZONES` gives every area one type of its own, picked at random: a whole route of Fire types, the next one Grass. `ZONES BY TERRAIN` does the same with a type that suits the place: caves get Rock, Ground, Ghost, Dark or Steel, the sea and lakes Water, Ice or Flying, and grass routes anything. More on zones below. |
| `WILD ITEMS` | `ON` gives wild Pokémon random held items: berries and items that do something when held, never key items. Some kinds carry one fairly often and many have a rare one, as in the games, so catching or stealing pays off. Not in Red, Blue and Yellow, which have no held items. On in `CHAOS`. |
| `SIMILAR STRENGTH` | Keeps each swap close in strength to what it replaces (their base stats added up), so an early route doesn't fill with fully evolved Pokémon. |

How zones work:

- An area is a place on the town map, so a cave's floors all share one type, and so do a town's pond and its fishing spots.
- Two areas whose edges meet get different types, so you notice when you walk into a new one. A town with no wild Pokémon between two routes counts as a join too.
- On the DS games each map is its own area (a cave's floors can differ), and an area only avoids the type of the one the game lists before it, which is usually but not always the one next door.
- A type only comes up when the game has a few Pokémon of it, so a whole route of one family can't happen. Common types like Water, Normal, Bug and Grass come up more often, as they do in the real games.
- On the water an area keeps its type where there are Pokémon of that type that also swim (a Grass area's pond gets Pokémon that are Grass and Water). Where there are none, the water falls back to Water types.
- On the DS games caves aren't told apart yet, so `ZONES BY TERRAIN` treats them like grass routes there.
- Zones work with `PER AREA` and `EVERY ENCOUNTER`, but not with `SWAPPED EVERYWHERE` or `ONE TYPE`.

The `RULES` page, for run rules like a Nuzlocke's:

| Row | What it does |
| --- | --- |
| `LEGENDARIES` | `NONE` keeps legendary Pokémon out of the grass and out of trainers' teams. |
| `NO DUPLICATES` | `ON` never puts the same Pokémon twice in one area's wild list (as long as there are others to pick), so every catch on a route is a different one. |
| `EVERY POKéMON` | `ON` spreads the wild swaps over Pokémon that haven't turned up yet first, so as many kinds as possible can be caught somewhere. |
| `ONE TYPE` | Picks one type, and only Pokémon of that type turn up: in the grass, as starters and in trainers' teams. Red, Blue and Yellow have no `DARK` or `STEEL` Pokémon to pick. |

The `TRAINERS` page:

| Row | What it does |
| --- | --- |
| `TEAMS` | `SHUFFLED` gives every trainer, the leaders and your rival too, a new team at the same levels. Trainers who had moves picked for them get the moves their new Pokémon know by then. |
| `KEEP TYPES` | `ON` gives each trainer's new Pokémon a type the old one had, so a leader keeps their theme (a water gym stays water). |
| `GYM TYPES` | For the Gym Leaders, the Elite Four and the Champion, when `TEAMS` is `SHUFFLED`. `OWN TYPE` keeps each one's whole new team to one type, the one most of their old team had (a water gym's leader gets Water types only). `RANDOM TYPE` gives each one a type picked for them instead, a different one each while there are types left. A leader you battle again keeps the same type. `AS THEY ARE` lets their new teams be any type. `ONE TYPE` wins over it. |
| `LEVELS` | Raises every trainer's Pokémon by `+10%`, `+25%` or `+50%` (never past level 100), for a harder run. |

The `ITEMS` page (`HELD ITEMS` is there for every game but Red, Blue and Yellow, whose trainers' Pokémon hold nothing):

| Row | What it does |
| --- | --- |
| `FIELD ITEMS` | `SHUFFLED` swaps the items lying around (item balls and hidden items) among themselves, so the same items are in the game, in other places. Key items and HMs stay where they are, so the story still works. On the DS games it's the item balls only: hidden items stay as they are. Off (`AS THEY ARE`) by default. |
| `HELD ITEMS` | `ON` gives every Pokémon of the trainers who use held items one of the items trainers hold somewhere in the game. |

The `EXTRAS` page, for the Pokémon themselves (`ABILITIES` is there for the GBA and DS games: the Game Boy games' Pokémon have none):

| Row | What it does |
| --- | --- |
| `BASE STATS` | `SHUFFLED` gives each Pokémon its own six base stats in another order: the same total, spread another way, so a slow one might be fast now. The `DEX` and the stats on the summary show the new ones. |
| `ABILITIES` | `RANDOM` gives each Pokémon abilities picked at random, two different ones where it had two (in Black, White, Black 2 and White 2 its hidden one too). A few are never handed out: the one that lets only super effective moves hit, the ones that hold their own Pokémon back, and the ones that only work with one Pokémon's forms. A Pokémon built around one of those keeps it. The `DEX` shows the new ones. |
| `EVOLUTIONS` | `RANDOM` makes each evolution lead to another Pokémon, the same way as before: at the same level, with the same stone, by trading. With `SIMILAR STRENGTH` the new one is about as strong as the one it replaces, and `ONE TYPE` and `LEGENDARIES` count too. A Pokémon never evolves into itself, and nothing evolves back into what it came from. The starters are picked after, so `EVOLVE TWICE` still gives you three that evolve twice. On the GBA and DS games the `DEX` shows the new evolutions. |
| `EASY EVOLUTIONS` | `ON` lets every Pokémon evolve without a trade. One that evolves by trading evolves at level 37 instead, or with a stone if it already evolves by level. On the DS one that needs a held item for the trade evolves by levelling up holding that item in the daytime. Evolutions a game has no way to do turn into stones too: day or night friendship in FireRed and LeafGreen (no clock there), and the beauty, mossy rock, icy rock and magnetic cave evolutions where a game lacks them. On by default in `CLASSIC`, `WILD ONLY` and `CHAOS`. |

The `MOVES` page (`TM MOVES` is there for the GBA and Game Boy games: a DS game keeps its TM list in its code, which the tool doesn't change yet; `TOUGHER TRAINERS` for every game but Red, Blue and Yellow):

| Row | What it does |
| --- | --- |
| `LEARNSETS` | `RANDOM` gives each Pokémon new moves at the levels it learned its own, never the same move twice, and its first move always does damage. In Red, Blue and Yellow the moves a Pokémon knows from the start change too. Trainers who had moves picked for them get moves from the new lists. |
| `TM MOVES` | `RANDOM` gives every TM a new move, never the same one twice and most of them moves that do damage. The HMs keep theirs, since the story needs them, and no TM gets an HM's move. The bag and the TM's description show the new move. |
| `TM LEARNERS` | `RANDOM` picks again which Pokémon can learn each TM. A Pokémon is likely to learn a TM of its own type, often a Normal one, and less often any other. Who can learn the HMs stays as it was. With `TM MOVES` on too, it goes by the new moves. |
| `TOUGHER TRAINERS` | `ON` makes trainers fight smarter. Every trainer whose Pokémon have moves picked for them (gym leaders, the Elite Four, your rival and many more) gives each one its strongest moves from everything it has learned by its level: hits of different types first, favouring its own type, then one move that doesn't do damage, like a stat boost or sleep. On the GBA and DS games the bosses' and your rival's Pokémon also get the best possible IVs. The teams themselves, and their levels, stay the same; `LEVELS` raises those. Not in Red, Blue and Yellow, whose trainers have no moves picked for them. |

Your own game is never changed: the randomized one is a new file, named with its seed (`Pokemon FireRed Randomized (seed 123456).gba`), saved where a [patched game](#patch-a-rom-hack) would go. A DS game is the size of the whole cart (128 MB for Platinum, HeartGold and SoulSilver, 256 MB for Black and White, 512 MB for Black 2 and White 2), so it takes a few seconds, and it needs that much free space. It has its own save, so start a new game in it. When you're done with a run, its menu's `DELETE` removes it, even from a linked folder. The companion treats it as the game it came from, with every feature that game has, and reads the shuffled Pokémon from it: the [guide](guide.md)'s wild Pokémon and leaders' teams follow the shuffle on every game, and so do the items lying around and the gift Pokémon it lists for each area.

If you see `NO GAME TO RANDOMIZE`, none of your games is one it works on. A game that was already patched or randomized, another language or another release (such as FireRed's first, Rev 0) won't do.

### File types

- `.gba` files, Nintendo DS `.nds` files, and Game Boy / Game Boy Color `.gb` and `.gbc`.
- Nintendo 3DS `.3ds`, `.cci` and `.cxi` files, decrypted, in the Android app (see [3DS games](3ds-games.md)). They're played where they are and never unzipped for you: keep them unzipped in a linked folder.
- Zipped games, `.zip` or `.7z`. In your ROMs folder they stay zipped: PokeDaisy reads the game out of the archive when you play it. A `.7z` packed with a very big dictionary takes more memory than a phone has, and PokeDaisy says so: unpack that one on a computer. A zipped game's save is named after the game inside the archive, the way RetroArch does it.

## Game names

PokeDaisy recognizes the games it supports and shows their proper names ("Pokémon FireRed", "Pokémon Unbound") whatever the file is called. Other games show their file name, tidied up: dump tags like `(USA, Europe)` and numbering are dropped.

To call a game something else, use `RENAME` in its menu. It only changes what the library shows; the file keeps its name, so its save is still found.

Prefer your own file names? Set `GAME NAMES` to `FILE NAME` in Settings > `GAME LIST`.

Two games with the same name, say two versions of one hack? The list shows each one's file name under its name, so you can tell them apart. `GAME PATHS`, in the same group, changes that: `FULL PATH` shows where every game's file is, `OFF` shows nothing under the names.

## Searching

Tap the search button in the header and start typing. The games behind the window follow what you type, by the name the library shows or by the file name. Case and accents don't matter, and the words can come in any order, so `red fire` finds FireRed.

Tap `DONE` to go through what's left, and the search stays on top of the list. Tap `CLEAR` there or press BACK to see all your games again.

## Sorting and favorites

Tap the sort button and pick under `SORT BY`:

- `NAME`: A to Z.
- `LAST PLAYED`: the game you played most recently first. Games launched from a frontend count too.
- `DATE ADDED`: the newest arrivals first.

Favorites always come first, whatever the order. To make a game a favorite, open its menu and tap `FAVORITE` at the top; it gets a gold star next to its name. `UNFAVORITE` takes it off.

A game that appeared in the last 24 hours wears a green `NEW` tag. Games that were already in your library when you set PokeDaisy up (or when you linked a folder) don't get one, so the tag only marks real arrivals.

## The game menu

Long-press a game, in the list or the grid, to open its menu. In list view, the three dots at the end of a row open it too.

![A game's menu open over the library: UNFAVORITE, INFO, RENAME, REPLACE COVER, SET COVER, LOAD SAVE, RESTORE BACKUP, SAVE FOLDER, CHEATS, HIDE and DELETE](shots/library-menu.png "A game's menu")

| Entry | What it does |
| --- | --- |
| `FAVORITE` / `UNFAVORITE` | Pins the game to the top of the library with a gold star, or takes it off. |
| `INFO` | Everything about the game, its save and its save states (see [Game info](#game-info)). |
| `RENAME` | Changes the name the library shows. |
| `REPLACE COVER` | Opens the cover picker (see [Cover art](#cover-art)). |
| `SET COVER` | Uses an image from your device as the cover. |
| `RESET COVER` | Goes back to the automatic cover, after asking first. Only shows after you picked one yourself. |
| `LINK PLAY` | Runs this GBA game with up to three others, joined as if by a link cable. See [Link play](link-play.md). |
| `SAVE EDITOR` | Opens the game's save: move Pokémon, change them, the bag and the Pokédex, or trade with another game's save. See [Save editor and save trades](save-trade.md). |
| `SAVE TOOLS` | Opens the game's save in one of the tools: `SAVE EDITOR`, `TRADE SAVES` (with this game as the first one), `COLLECTION`, and `PAL PARK` for a GBA game or `POKé TRANSFER` for Diamond, Pearl, Platinum, HeartGold or SoulSilver. Only shows when the game has a save the tools can read. |
| `LOAD SAVE` | Puts another save file into the game. Your current save is kept as a dated copy. |
| `EXPORT SAVE` | Copies the game's save file to a folder or storage location you pick. |
| `RESTORE BACKUP` | Brings back a save backup, and keeps the ones you [give a name](saves.md#name-a-backup-to-keep-it). |
| `SAVE FOLDER` | Gives this game its own save folder, such as another emulator's. Not on 3DS games, whose save always stays in PokeDaisy's folders: use `LOAD SAVE` (see [3DS games](3ds-games.md#saves-and-backups)). |
| `GBA SLOT` | Diamond, Pearl, Platinum, HeartGold and SoulSilver: the GBA game in the DS's second slot. See [A GBA game in the DS's second slot](save-trade.md#a-gba-game-in-the-dss-second-slot). |
| `DEFAULT SAVE FOLDER` | Goes back to the usual save folders. Only shows after you set a `SAVE FOLDER`. |
| `CHEATS` | Opens the game's cheat codes in Settings. See [Cheats](cheats.md). |
| `TEXTURE PACK` | A 3DS game's replacement pictures: add, replace or remove a texture pack. See [Texture packs](3ds-games.md#texture-packs). |
| `ADD TO HOME` | Puts a shortcut to the game on your device's home screen. A tap on it starts the game straight away. |
| `HIDE` | Takes the game off the library without touching any files. |
| `DELETE` | Deletes the game file. Saves and save states are kept. Only for imported games and games `RANDOMIZE` made, never your linked folder's own. |

`LOAD SAVE`, `EXPORT SAVE`, `RESTORE BACKUP` and `SAVE FOLDER` are explained in [Saves, backups and save states](saves.md#load-a-save-file).

With the device held upright, or if the menu doesn't fit the screen's height, it spreads over two columns.

## Hidden games

`HIDE` is for games you want out of the way, like a hack you've finished or a duplicate. The game disappears from the library, but its name, cover and saves are all kept.

To bring one back, open Settings > `GAME LIST` > `HIDDEN GAMES` and tap the game (`SHOW`), or tap `SHOW ALL`.

## Cover art

Covers come from two free services, and you need your own free key for each one you want to use. Add them in first-time setup or in Settings > `COVER ART`:

- `RetroAchievements WEB API KEY`: square box art for every game that has an achievement set. This is tried first.
- `SteamGridDB API KEY`: icons for FireRed, Emerald and the supported hacks, used where RetroAchievements has no art.

Tap `GET KEY` next to either one to open the page where your key is, copy it, paste it in the box and tap `SAVE`. PokeDaisy fetches a cover for each game once and keeps it on the device. `REPLACE ALL` fetches fresh covers for every game, replacing the ones you have (including ones you picked yourself). `CLEAR` removes the keys.

Signed in to [ScreenScraper](#game-media-from-screenscraper), its box art comes before both.

A game with no cover shows what kind of game it is instead, in pixel letters on its own colour: `GB` (grey) for a Game Boy game, `GBC` (yellow) for a Game Boy Color only one, `GBA` (purple) for a Game Boy Advance game, `NDS` (teal) for a DS game, or `HACK` (red) for a ROM hack.

### While covers are fetched

Fetching covers for a whole library takes a while. A small window at the bottom of the screen shows how many games are done and which one it's on, on every page of the library and Settings, so you can go on browsing, playing or changing settings while it runs in the background. It says how it went when it's done. Tap its `X` to hide it: the fetching goes on. Cloud sync shows its progress the same way.

### Pick another cover

Don't like the cover a game got? Open its menu and tap `REPLACE COVER`. The picker shows every icon it found for the game; tap one to use it. If the game isn't found under its name, type another name in the search box and tap `SEARCH`. You need a key saved for the picker to find anything.

![The REPLACE COVER picker: a search box above a grid of cover icons, each with its uploader's name](shots/library-cover-picker.png "Picking a cover")

To use your own image instead, tap `SET COVER` in the menu and pick a picture from your device.

On iPhone or iPad, touch and hold a game and choose `SET COVER`, then pick `PHOTOS` or `FILES`. Drag or zoom to frame your cover and tap `SAVE`. Pick another image to replace it, or choose `RESET COVER` in the same menu to go back to the automatic cover.

## Game media from ScreenScraper

ScreenScraper.fr is a free site with box art, screenshots, title screens, logos, background pictures, videos and each game's story for almost every game. Sign in with your free account (in first-time setup's `GAME MEDIA` step, or Settings > `ScreenScraper`) and PokeDaisy fetches them for your whole library, a game at a time, and keeps them on the device. Its box art comes first for covers (a cover you picked yourself stays), the immersive [views](#views) use its pictures and logos, and with two screens the second one shows them (see [The dual-screen launcher](#the-dual-screen-launcher)). `SIGN UP` opens its site to make an account; the page shows how many of your daily requests are used. Your password is kept on the device and only sent to ScreenScraper.

## The dual-screen launcher

On a device with two screens, the library is made for buttons. It's the same library: `GAMES`, `TOOLS` and `SETTINGS` down the left (see [Games, tools and settings](#games-tools-and-settings)), the [quick views](#quick-views) at the top, then the open view's games as a list or a grid (the view button in the header switches), each row with where its file is.

The D-pad moves a cursor through it: up and down a row, left and right along a row of the grid. Up from the top of the list reaches the quick views: left and right open the next view, and down, A or B go back to the games. Up once more reaches the header's buttons (sort, view, import and the rest); A presses one, down or B goes back. Left from the header's first button, the first quick view, the grid's first column or any row of the list reaches `GAMES`, `TOOLS` and `SETTINGS`: up and down pick one, A opens it, right or B goes back. On `TOOLS` the D-pad moves between the tools, A opens one, and B or `BACK` returns to your games. L and R open the quick view before or after this one, and L2 and R2 jump a page. A small legend in the corner reminds you of the rest:

- **A** opens the game.
- **B** opens the game's menu (the same entries as a long press). Whatever an entry opens, like `INFO`, B takes you back to the menu.
- **Y** opens Settings.

On a screen held upright the legend floats just above the bar of `GAMES`, `TOOLS` and `SETTINGS`, so it never covers them.

With the touch screen, a tap on a game opens it straight away, and a long press opens its menu.

The other screen shows the game under the cursor: its name, its cover, when you last played it and a `PLAY` button that starts it. Signed in to [ScreenScraper](#game-media-from-screenscraper), it fills in the rest: the game's box art, its logo, a screenshot or its video (after a moment), its facts and its story scrolling by. **X** swaps the two screens, the list and the game's media trading places. With no games in the library yet, the other screen tells you how to add some.

When the game has a save the [save tools](save-trade.md) can read, the page shows that instead of the story, read from the save file itself: play time, money, badges and how many Pokémon your Pokédex has caught beside the cover, and a card with your trainer's name and ID and your party with their levels. The card's buttons open the save in `SAVE EDITOR`, `TRADE SAVES`, `COLLECTION`, and `PAL PARK` or `POKé TRANSFER` where the game has them. With the buttons, B's menu has the same under `SAVE TOOLS`.

Prefer the library without the cursor and legend? Turn off `DUAL-SCREEN LAUNCHER` in Settings, in the `LIBRARY` group.

## Game info

`INFO` in a game's menu shows what PokeDaisy knows about it, in sections:

- **GAME**: its name, which game it was recognized as, whether the companion supports it (`SECOND SCREEN`), how many of PokeDaisy's features work in it on this device (`FEATURES`), when you last played it and where its cover came from.
- **ROM**: the file, its folder, where it came from, its size and the game code from its header.
- **SAVE FILE**: where the save is (or where it will be, before the game's first save) and how many backups there are.
- **SAVE STATES**: how many of the 10 slots are used, the newest one and the resume state.
- **RetroAchievements**: whether the game has an achievement set, and how many you've earned if you're signed in.

For a game the companion supports, `WHAT WORKS HERE` opens a page with those features by name:

- **PARTLY**: part of it works in this game.
- **IT DEPENDS**: only some versions of the game have it, or it has a condition. The feature's own page in this manual says which.
- **NOT ON THIS DEVICE YET**: other versions of PokeDaisy have it.
- **NOT IN THIS GAME YET**: PokeDaisy can't do it in this game.
- **WORKS**: everything else.

[What works where](what-works.md) compares the devices.

For a game the companion doesn't support, `ASK FOR SUPPORT` opens a game request on the PokeDaisy website with the file's name, size and fingerprint filled in. The ROM itself is never sent.

## Supported, partly supported and not supported

Every game plays, but the companion only reads the games it knows. The library tags the rest:

- `NOT SUPPORTED`: the game plays, and the companion shows a notice instead of most of its tabs.
- `PARTIALLY SUPPORTED`: a ROM PokeDaisy matched to a game it knows. The party, bag, map and battles work, and whatever didn't match is switched off.

From a linked folder, the library lists the supported games and every other Pokémon game it finds, Game Boy and DS ones too, tagged `NOT SUPPORTED`: they play as any game, without the companion. Games that aren't Pokémon games stay out. For an unsupported hack of FireRed, LeafGreen, Emerald, Ruby or Sapphire, PokeDaisy can try to work out which game it's built on. When PokeDaisy can't tell which game a ROM is built on, `INFO` has `PICK A GAME` to tell it, and `FORGET MATCH` to undo a match. [Supported games](supported-games.md) has the full list and explains how matching works.

Turn on `SUPPORTED ONLY` in Settings > `GAME LIST` to leave games the companion can't read out of the library.

## Supporting PokeDaisy

PokeDaisy is free, has no ads and is made by one person. Now and then, after you've played for a good while, the library asks whether you'd like to support it, with `BUY ME A COFFEE`, `PATREON` and `KO-FI`. Pick one and your browser opens that page. The asks come further apart the longer you play: after 5, 20, 50 and 100 hours of play, then every few hundred hours up to 1,000. `REMIND ME LATER` (or BACK) and picking a site wait for the next one, and `NO THANKS` skips one. Already supporting? `I ALREADY SUPPORT` means it never asks again.

PokeDaisy asks the same way on an iPhone, a computer, a Linux handheld, a 3DS, a Switch and a PS Vita. Where there's no browser to open, picking a site shows a code to scan with your phone.

To know when to ask, PokeDaisy counts how long your games have been running. That count stays on your device and is never sent anywhere.

## Using a D-pad or controller

The library works without touching the screen. Move with the D-pad; the selected game or button gets an orange outline. Press up from the top row of games to reach the quick views, and up again for the header's buttons.

## Launching from a frontend

If you use a frontend like **ES-DE**, **iiSU** or **Cocoon** to browse all your games, it can start your games straight in PokeDaisy, skipping the library. When you leave the game (hold `BACK`, or the exit hotkey), you're back in the frontend.

Cocoon already knows PokeDaisy for GBA, Game Boy, Game Boy Color and DS games, zipped ones too. If it isn't offered, or Cocoon says `Incompatible Player` for a zipped game, refresh Cocoon's platforms (in its settings, under Library & Data) and pick PokeDaisy as the player. For 3DS games, pick PokeDaisy as the game's player in Cocoon's edit menu, and allow PokeDaisy All files access: a 3DS game is always played where it is.

In other frontends, add PokeDaisy as a custom or standalone emulator for each system with these values:

| Field | Value |
| --- | --- |
| Package | `com.pokedaisy.app` |
| Activity | `com.pokedaisy.app.LaunchActivity` |
| Action | `android.intent.action.VIEW` |
| Data | the ROM (the frontend's ROM placeholder) |

A few things to know:

- With All files access allowed, the game is played from where the frontend keeps it. Otherwise it's copied into PokeDaisy's games folder once and reused after that.
- Saves are found by the ROM's file name in your save folders, as usual. To share saves with the frontend's emulator, add its save folder in Settings > `FOLDERS` (see [Saves, backups and save states](saves.md#where-your-saves-live)).
- Starting another game from the frontend while one is open switches to it; the open one is suspended first.

There are step-by-step guides for [ES-DE](https://pokedaisy.com/guides/es-de/) and [iiSU](https://pokedaisy.com/guides/iisu/).
