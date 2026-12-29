---
title: 3DS games
summary: "Which Nintendo 3DS games play in the Android app and on computers, what you need, where their saves go, and what the companion shows for them."
section: player
order: 14
keywords: [3ds, nintendo 3ds, n3ds, citra, azahar, pokemon x, pokemon y, omega ruby, alpha sapphire, sun, moon, ultra sun, ultra moon, usum, x legacy, y legacy, texture pack, .3ds, .cci, .cxi, .zcci, compressed, decrypted, 3ds on pc, 3ds on windows, 3ds on linux, 3ds on mac, steam deck 3ds]
---

PokeDaisy plays a few Nintendo 3DS games, with the companion beside them like any other game.

They play in the **Android app** and **on a computer**: Windows, Mac and x86_64 Linux, the Steam Deck too. This page
is written for the Android app; [On a computer](#on-a-computer) says what's different there. The iPhone / iPad, Linux
handheld, Switch and 3DS homebrew versions of PokeDaisy don't play them.

## Which games

- Pokémon X and Pokémon Y, the US carts.
- Pokémon Omega Ruby and Pokémon Alpha Sapphire, the US carts (revision 2).
- Pokémon Sun and Pokémon Moon, the US carts.
- Pokémon Ultra Sun and Pokémon Ultra Moon (from version 1.7.2), the US and European carts, which are the same game.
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
game starts once it's in. It's kept, and downloaded again only after an app update or if the file turns out to be damaged. Start your first 3DS game from the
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
| Pokémon Ultra Sun | `001b5000` |
| Pokémon Ultra Moon | `001b5100` |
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
lists them by date, and the save you have now is backed up first. A backup you [give a
name](saves.md#name-a-backup-to-keep-it) there stays until you delete it.

A 3DS game's library menu has no `SAVE FOLDER` or `LINK PLAY`: neither works for 3DS games yet. `CHEATS` is there: see
[Cheats](cheats.md#3ds-games). `SAVE EDITOR` in the library's `TOOLS` opens the save of every game in the table above but X Legacy and
Y Legacy (see [Save editor and save trades](save-trade.md#3ds-games)).

### A copy you can edit

If the 3DS folder stays in the app's own files, you can still reach a save another way. When you've picked a saves folder (Settings > `FOLDERS` > `GAME SAVES`) or the game has its own (`SAVE FOLDER` in its
library menu), PokeDaisy keeps a copy of the save there too, as `<game name>.sav`, the way it does for every other game.
The copy is brought up to date when you leave the game or go to the home screen.

To edit the save with another tool, close the game first, change that `.sav` and start the game again: a copy newer
than the game's own save is brought in before the game starts, and the game's save is kept in `n3ds/backups/` first.
You can also put a `main` from another emulator there under that name, and it comes in the same way. Editing it while
the game is still open doesn't work: the game's own save wins when it saves.

Save states work as in every other game: the save and load hotkeys, the quick menu and the companion's `STATES` tab. A
state never carries your save with it, so loading one can't write over newer progress in the save file. `UNDO SAVE` puts
back what was in the slot before your last save there, and `UNDO LOAD` takes you back to the moment before your last load.

With `RESUME GAMES` on (Settings, `GAMEPLAY` group), a 3DS game opens right where you left it, as the other games do: the
app makes a resume point when you leave the game or switch away from the app. It only goes back to that point when your
save is still the one it was made with. If you saved inside the game since, loaded a save or restored a backup, the old
resume point is set aside and the game starts from your save. A resume point made on the other `3DS CORE` waits until you
play on that core again. `RESTART GAME` starts from your save and drops the resume point.

On some devices the graphics driver gives up in the middle of a 3DS game, and the game stops with a line saying so. Turn
on `AUTO STATE` (under `RESUME GAMES`) to have a resume point made every 1, 5 or 10 minutes while you play: opening the
game again then takes you back to the last one.

Fast forward works too, at the speed you picked in `FF SPEED`, and the slow motion hotkey halves the game's speed
while you hold it. `GAME SPEED` sets the game's pace while fast forward is off, from 0.25x to 4x, and is kept for each game; the `SPEED CYCLE` hotkey steps through 1x to 4x. With `FF MODE` on `SMART` (in `SPEED OPTIONS`), fast forward goes back to the game's own pace while a battle waits for you to pick, and while the game's menus are open (the field menu, your party, the bag), as in the other games. In `SPEED OPTIONS`, `SCENE SPEEDS`' `BATTLE SPEED` and `MENU SPEED` work too (a battle's bag and party screens follow `MENU SPEED`); `TEXT SPEED`, `BIKE SPEED` and `SURF SPEED` show `N/A`. `REWIND`, `SHADERS`, `OVERLAY` and `FF MUSIC` don't work on 3DS games, so the companion's `SETTINGS` leaves those rows out while one runs.

`3DS RESOLUTION` (in the settings on either screen) picks how sharp the game is drawn: `ORIGINAL` is the console's own
picture, and `2x` to `5x` draw it that many times finer. It starts on `3x`, or on `ORIGINAL` on a device with less power. If a game runs slow on your device, lower it.

On `AZAHAR RF` (below), a device whose graphics chip can't draw every picture in time skips some of them, so the game and
its sound keep their speed. In fast forward that shows as fewer pictures a second at a high resolution: lower
`3DS RESOLUTION` if you want it smoother. The first time you reach a new place or a battle, parts of the picture can
appear a few seconds late while the app prepares them. After that they're there at once.

### Two 3DS cores

`3DS CORE` (in the settings on either screen) picks which emulator plays your 3DS games. `AZAHAR` is the one every
device uses. `AZAHAR RF` is an experimental version of it made only for phones and handhelds with an Adreno graphics
chip (the ones with a Snapdragon inside), so the row only shows up on those. Try it if a game runs slow for you on
`AZAHAR`, and go back if something looks wrong.

The first time a game starts on `AZAHAR RF`, the app asks to download it, the same way it did for your first 3DS game.
Changing the core while a game runs takes effect when the game restarts. Your saves are the same on both, but a save
state made on one core doesn't load on the other: the app tells you so when you try.

## The screens

**With two screens**, the 3DS's top screen fills your top screen and its touch screen your bottom one, with the
`COMPANION` / `GAME SCREEN` switch under it, as for a [DS game](devices.md#ds-games). Tap the bottom screen wherever
the game wants the stylus.

**With one screen**, `DS LAYOUT` in the SCREEN settings picks how the two screens share it (see
[DS layout: two screens on one](devices.md#ds-layout-two-screens-on-one)). On `ONE SCREEN`, the default, the top screen
fills the display and the touch screen floats in over it when the game wants it: the X menu, the screens where you
pick from the touch screen, a "save the game?" question. When the game shows a screen of its own, such as the party or
the bag, both screens show side by side. Bring the touch screen in by hand with `L2`, the HUD's `TOUCH` or the quick
menu's `TOUCH SCREEN`, and tap beside it to send it away. It has a frame around it: `TOUCH SCREEN BORDER` in the `DS` settings turns it off.

**On a phone held upright**, both screens show one over the other, as wide as the phone, and you tap the lower one
where the game wants the stylus. Turn the phone while you play and the game takes a few seconds to come back the
other way, right where you were.

On the field you can move the game's own camera:

- The `ZOOM` hotkey pulls the camera back in steps, so you see more of the map. Each game keeps its own.
- The right stick turns and tilts the camera. It stays where you leave it, and up on the circle pad walks away from
  the camera. A new map starts again from the game's own angle.

### EXPAND: the whole screen

The 3DS top screen is a little narrower than most handhelds and phones. Set `ASPECT` to `EXPAND` (in the SCREEN
settings) and the game's world is drawn past the top screen's sides to fill yours: more of the map on the left and the
right, in battles too, with nothing stretched.

- **The game's boxes stay in the middle.** Text, battle boxes and menus on the top screen keep their size and their
  place in the middle of the screen; only the world around them reaches the edges.
- **On `AZAHAR RF`** (`3DS CORE`) it's that emulator's own widescreen, from version 1.7.2: the same idea, drawn its
  way, up to twice as wide as the 3DS top screen.
- **It's for the top screen on its own:** `ONE SCREEN`, or a device with two displays. With both screens on one display
  (side by side, stacked) the top screen keeps its shape.
- On a 16:9 screen it adds a little at each side; a long phone held sideways gains the most. Now and then something at
  the very edge shows up a moment late, because the game only draws what it expects you to see.

`BATTLE ZOOM` works in 3DS games too: see [Battle zoom](screen.md#battle-zoom-see-more-of-the-battle).

## The companion

The companion has `HOME`, `PARTY`, `DEX`, `MAP`, `GUIDE`, `BAG`, `BOXES`, `CARD` and `STATES` for 3DS games, drawn in each game's own colours.

- `HOME`: your party, where you are, and a trainer card with your play time, your badges (not in Sun, Moon, Ultra Sun and Ultra Moon, which
  have none) and how many Pokémon your Pokédex has caught and seen. Your money is on the status bar.

- `PARTY`: your team with each Pokémon's summary, its types, moves and what it's weak to, with names, icons and text
  read from your cart. The summary's `STATS` page shows its nature, stats, IVs and EVs, and `LEARN` lists the next
  moves it learns by level and the TMs and HMs in your bag that it can use, each with its type, power, accuracy and PP and,
  with `BATTLE HINTS` on, whether to learn it (`LEARN`, `FORGET` a move, or `SKIP`), as in the other games. Moves that only
  change stats or status get no verdict there once the four places are taken. Tap a move for its page:
  physical, special or status, its power, accuracy and PP, and what it does in the game's own words.
  On Android, `CENTER` on the summary heals the party, teaches a move it could have learned by now, forgets a move or changes the nickname
  (see [CENTER](party.md#center-heal-relearn-forget-rename)), and you can drag your Pokémon and their moves into another order.
- `DEX`: laid out like the other games' `DEX`. The left column has your seen and owned counts, then `ALL`, `CAUGHT`,
  `SEEN ONLY`, `NOT SEEN` and `PARTY + PC` (what's in your party and PC right now), each with how many it lists. Under them,
  `TYPE` keeps one type, `NAME` a first letter, and `SORT` orders the ones you have seen by a base stat, highest first. The
  list beside it has every Pokémon by its National number with its icon, a ball on the ones you caught. As in the games,
  one you never saw is only a number. Tap one you have seen for its page: its icon large, its category, types, height and
  weight on the left, and on the right `INFO` (the Pokédex text, base stats, abilities, egg groups, gender ratio and catch rate), `EVOLVE`, `AREA` (where it lives
  in the wild) and `MOVES` (by level, then the TMs and HMs it can use), all read from your cart. The arrows step through the
  list as you filtered it.
- `MAP`: the game's own map with a pin where you are. Tap a town or a route to see its name, or pick
  one from `PLACES`. `ME` (or a tap on the sea) goes back to your own place. Sun, Moon, Ultra Sun and Ultra Moon show the island you're on.
- `GUIDE`: `HERE` lists the wild Pokémon of the place you're in, by how you meet them, with their levels and how
  often they appear, and says how many of them you have caught. Tap one you have seen to open its `DEX` entry.
- `BAG`: every pocket with your items, named and described as the game does. An item you tap shows the game's own picture of it, read from your cart. A TM or HM you tap also shows which of your party can use it.
  `USE` heals, revives, cures or restores PP, and puts on an item that keeps wild Pokémon away; `GIVE` hands an item to a
  Pokémon, and `TAKE` on its summary puts it back in the bag (see [Using an item from the companion](bag.md#using-an-item-from-the-companion)).
  On Android, `USE` on a TM or HM teaches its move. They work while you walk around, with the game's menus closed. Save in the game afterwards, as you would after using its own bag.
  The quick menu's keep-away spray works too.
- `CARD`: a plain [trainer card](trainer-card.md) with your name, ID number, money, play time, Pokédex counts and badges.
- `BOXES`: every box of your PC with its own name, read while you play. Tap a Pokémon for its summary. You can look,
  but moving Pokémon between the party and the PC is done in the game.

On the field the [HUD](hud.md) shows your party (tap a Pokémon for its summary), a small piece of the game's own map
(tap it for the whole map), your Poké Balls, `WILD` with the wild Pokémon of the place you're in, and `TOUCH` and
`COMPANION`. It also shows the steps left on a keep-away spray over your party while one is working, and [`AUTO REFILL`](bag.md#auto-refill) puts another on from your bag before it runs out. It
steps out of the way while the game is talking or playing a scene.

**Battles on one screen**: the battle's buttons sit in the top screen's corner, in the game's own look: round buttons in
X, Y, Omega Ruby and Alpha Sapphire, and from version 1.7.2 the coloured plates and move cards of Sun, Moon, Ultra Sun
and Ultra Moon. These keep the game's eight-sided shapes, colours and emblems but sit closer together in the corner: FIGHT
on top, with RUN under it on the bottom edge of the screen and POKEMON and BAG either side of RUN. In a wild battle a round ball button with a Y on it sits right of
FIGHT, as the game's does, and the Y button presses it too: it opens the game's own ball panel, where you pick the ball
and tap `Use` to throw it. Once you pick FIGHT,
your moves come up as the game's cards in a column that runs off the right edge of the screen. They press the game's own touch screen for you: FIGHT and a move, BAG, POKEMON and RUN. On a
controller the D-pad moves between them as they're laid out, and A picks. With `BATTLE HINTS` on, each move shows how
well it works on the foe. The bag and the party float in as the game's own screens. In a double battle the buttons are for
the Pokémon the game is asking about, the screen where you pick who to hit floats in too, and while the second one is being
asked the arrow in RUN's place (or B) goes back to the first. When a move works differently on the two foes, its card has a
mark for each, in the order they stand. In X, Y, Omega Ruby and Alpha Sapphire, so do the game's
questions on the touch screen: what to do after one of yours faints and the party you pick the next one from, whether to switch
after a trainer's Pokémon faints, and picking a move to forget for a new one, and Omega Ruby and Alpha Sapphire's contests. With two screens, the battle's
touch screen is right there on your bottom screen. With the companion there instead, the D-pad works its battle buttons:
see [On two screens](battle.md#on-two-screens-hide-battle-menu).

With `SPOILERS` on `HIDE`, their `DEX`, `GUIDE`, `LEARN` and the `HUD`'s `WILD` list keep what you haven't met as "???", like the other games.

When the companion is open in a battle, its `BATTLE` tab shows `INFO` and `SUGGESTIONS` for the two Pokémon that are out: your moves with how well each works, and what the foe is weak to. The foe's card also has its ability, held item and nature (its IVs too with `FOE IVS` on), and a trainer's battle shows the `FOE TEAM`, the HP of the one that's out kept up to date. Its `POKEMON` button lists your party
as the other games' does: tap one and the app sends it out through the game's own party screen. Both Pokémon's stats also show as they stand in the battle, with a pill on any stat that's been raised or lowered. `SHINY ALERT`, the [`HUNT`](shiny-hunt.md) tab's encounter count, [`NUZLOCKE`](nuzlocke.md) and [`BOSS RETRY`](controls.md#boss-retry) work in every 3DS game. In a double battle `INFO` shows both Pokémon on each side, and you pick on the game's own touch screen or with the buttons over the game.

Their `GUIDE` is one page: `HERE`'s wild Pokémon, then `EVOLUTIONS` with how each of your party evolves next, and in X, Y, X Legacy, Y Legacy, Omega Ruby and Alpha Sapphire a `NEXT BOSS` line with the next gym leader (the Elite Four and the Champion once you have every badge, marked `BEATEN` once you are in the Hall of Fame). Tap the name for the team, read from your cart. Their `DEX` shows each Pokémon's icon in the picture's place: these games draw their Pokémon in 3D, with no picture to show. Sun, Moon, Ultra Sun and Ultra Moon wrote Pokédex text only for the Pokémon of their own region, so the others show none.

## On a computer

The [Windows](windows-install.md#3ds-games), [Mac](macos-install.md#3ds-games) and x86_64 [Linux](linux.md#3ds-games)
programs play the same games, from the same decrypted files. Put the `.3ds` in the ROM folder, unzipped.

**The screens.** It works as on an Android device with one screen. `DS LAYOUT` picks how the two screens share the
window, and `ONE SCREEN` is the default: the top screen fills the window, the touch screen floats in over it when the
game opens the X menu, and a screen of the game's own (the party, the bag) shows both side by side. `SIDE BY SIDE`,
`LARGE + SMALL`, `PICTURE IN PICTURE` and `STACKED` keep both on show. The mouse, or a finger on a touch screen, is the
stylus. `EXPAND` fills a wide window with more of the game's world, and `3DS RESOLUTION` (under `DISPLAY OPTIONS`)
draws it finer. It starts on `2x`. With a second screen in use (a handheld with two screens, or `SINGLE SCREEN` off on a
computer with two monitors), the top screen has the window to itself and the touch screen goes to the other screen,
with the companion a tap away under it: see [Two screens](linux.md#two-screens).

| Controller | Keyboard | What it does |
| --- | --- | --- |
| L2 | 1 | Opens the companion. Hold it for the quick menu. |
| R2 | 2 | Floats the touch screen in, and away again. |
| L3 | 3 | Opens the quick menu. |
| R3 | | Steps `ZOOM` on the field and `BATTLE ZOOM` in a battle. |
| Left stick | | Moves you, as the Circle Pad does. The D-pad stays the game's own D-pad. |
| Right stick | | Turns the game's camera on the field. |

**The companion and the HUD** are the Android app's, in each game's colours: `HOME`, `PARTY`, `DEX`, `MAP`, `GUIDE`,
`BAG` and `BOXES`, the `BATTLE` tab, `HUNT`, `NUZLOCKE` and `BOSS RETRY`, `SHINY ALERT` and `AUTO REFILL`. On a Pokémon's
`LEARN` page, `MOVE ADVICE` lists its next moves and the TMs and HMs in your bag that would do it good, each with what to
do about it. In a battle the `FIGHT`, `BAG`, `POKéMON` and `RUN` buttons sit in the corner of the game, and the bag and
the party float in as the game's own screens. In a wild battle a ball button sits left of `FIGHT` (Y on a controller, or
Left from `FIGHT`): it opens the game's own list of balls, ready to pick one. The companion's `BATTLE` tab picks for you
too: your move, `BAG`, `RUN`, and which Pokémon to send out.

**Save states.** `UNDO SAVE` and `UNDO LOAD` are in the menu (Escape, or START and SELECT together) once you have
saved over a state or loaded one, until you close the game. `RESUME GAMES` works as in the app. `REWIND` is off for 3DS games.

**Texture packs.** `TEXTURE PACK` is in a 3DS game's menu in the game list (B, or a right click). See
[Texture packs](#texture-packs).

**Only in the Android app:** `AZAHAR RF`, a second core made for the graphics chips in phones and handhelds, which no
computer has. X Legacy and Y Legacy play on a computer, but build them in the Android app first.

## X Legacy and Y Legacy

X Legacy and Y Legacy come as a set of patches in a `.zip`, not as a game. Pick that zip with `PATCH A ROM` (or
`ADD A ROM FILE`) and PokeDaisy builds the hack from your own decrypted Pokémon X or Y, as a new `.3ds` beside it.
Your original game isn't changed. It takes a little while and needs about 2 GB of free space. It needs your X or Y as
a `.3ds` or `.cci`: a compressed `.zcci` can't be patched, so decompress it in Azahar first.

The hack is a game of its own in the library, with its own save, states and settings, so your X or Y save stays as
it is. A save from X or Y loads in it if you copy it over.

## Texture packs

A texture pack swaps a game's pictures for new ones. Open a 3DS game's menu in
the library (a long press; on a computer, B or a right click) and pick `TEXTURE PACK`,
then `ADD A PACK` and the pack's `.zip`, the kind made for Citra or Azahar. The game uses it from its next start.
`REPLACE` puts another pack in its place and `REMOVE` takes it out.

A pack belongs to one game: one made for Pokémon X goes on X Legacy only if you add it there too. Only the pack's
pictures are taken from the zip.
