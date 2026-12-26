---
title: HUD
summary: Your party, a minimap, your Poké Balls and quick buttons for the bag and this area's wild Pokémon, right on the game screen while you walk around.
section: player
order: 4
keywords: [field hud, heads up display, wings, black bars, side bars, fill the black bars, wing room, overlay, minimap, mini map, party, hp, status, balls, bag, wild, encounters, overworld, legends, single screen, move hud, customize hud, custom hud, edit hud layout, drag hud, rearrange hud, hud position, hud in the black bars, transparent hud, fade hud, hide hud while walking, hud outside the game]
---

Modern Pokémon games keep the important things on screen while you explore: your team, where you are, what you're carrying. The HUD does the same for the classic games. It's most useful on a device with one screen, where the companion is tucked away until you open it, but it works with two screens too.

It's on by default. Turn it off, or change how it looks, in `HUD`, in the `ON THE GAME` group of Settings on either screen.

On the Game Boy it shows in Red and Blue (the English, German, French, Italian and Spanish carts), Yellow (in every language), Yellow Legacy, Green (Translated), Gold, Silver, Crystal, Crystal Legacy, Ambrosia, Crystal Clear and Polished Crystal (3.2.3, the normal build) too, with or without `EXPAND`. In any other Game Boy game the HUD can't tell when you're walking around, so its switch says it's unavailable there. Those games have no pictures for their items, so the bag lists your items by name, the way their own bag does. In Gold, Silver and Crystal each kind of ball shows as the game throws it in battle, in its own colour (the blue ones a little lighter, so they stand out on the HUD). Red, Blue and Yellow throw every kind alike, so there the HUD colours each kind the way Crystal does, and the one ball Crystal doesn't have gets a camouflage pattern. In the others your balls show as a plain drawn ball with the count.

## What it shows

| Part | What you see | Tap it to |
| --- | --- | --- |
| Party | Each Pokémon's icon and HP bar. A status like `PSN` or `SLP` sits in a row over the icons, and a fainted Pokémon is faded with `FNT`. The party's window only grows that row while someone has a status. | Open that Pokémon's summary, the same one the `PARTY` tab shows, with its buttons: `DEPOSIT` puts it in a box you pick and `DEX` opens its Pokédex entry in the companion, where the `PARTY` tab has them. Up and down step through your team. |
| Minimap | The region map around you, with your head on the spot you're in and the place's name under it. In a big cave or building, that floor around you instead, zoomed out, and the floor's name (see the [AREA map](map.md#caves-and-buildings-the-area-map)). | Open the whole map, with `PLACES` and `FLY`, always in the map's own shape. |
| Poké Balls | The balls in your bag and how many of each (Elite Redux keeps no counts, so just the balls there). | Open the bag on its `POKé BALLS` pocket. |
| Steps left | While an item that keeps wild Pokémon away is working, a window by your balls shows its icon and the steps it has left, counting down as you walk, over a bar that drains from green to yellow to red. The count turns gold for the last 20 steps, and the window goes when the effect wears off. It shows for the games whose [bag](bag.md) can use those items. | Open the bag. |
| `PC` | Your game's own PC, opened right where you stand, so you can reach your Pokémon and stored items without walking to a Pokémon Center. The small arrow on its corner means it opens the game's own screen, not one of the HUD's. It shows for the games whose [bag](bag.md) has the `PC` button. | |
| `HEAL` | Heals your whole party on the spot, as the nurse at a Pokémon Center does. It asks first (`YES` / `NO`). It's off until you turn it on in `SHOW` (below), and shows for the games whose quick menu has `HEAL`. | |
| `BAG` | A compact bag: the pockets as tabs and your items as a grid with counts. Pick an item to read about it, and `USE` it where the companion can. The button and the bag carry the game's own name for it, like the [bag tab](bag.md) (`PACK`, `CUBE`, `ITEM`...). | |
| `WILD` | This area's wild Pokémon: by grass, water, fishing rod or rock, with their levels and how often they show up. Ones you haven't seen stay `???` until you tap them (tap the row again, away from the picture, to hide them), and a ball marks the ones you've caught. In a game whose wild Pokémon change with its clock, the list says which time it's for, and the ones that only come out at the other time of day follow under `AT NIGHT` or `BY DAY`, as in the `GUIDE`'s `HERE`. Tap the picture of one you've seen to open its page in the companion's `DEX`; with `SPOILERS` on `SHOW`, the picture of one you've tapped open does it too (on one screen the companion opens over the game to show it; not in DS games yet). `KEEP OPEN` leaves the list up without dimming the game, so it follows you from map to map until you close it with its X. The red number on the button counts the ones you haven't caught yet. Each row has a `PIN` button: the next one you meet that way is that Pokémon, and while it's pinned the `WILD` button shows it with a small red pin ([Guide](guide.md#pin-your-next-wild-encounter)). `NOT CAUGHT` at its top leaves only the ones you haven't caught yet, and stays that way until you tap it again. | |

The game keeps running while the map, bag, wild list or a summary is open. Tap anywhere around it, or press `BACK`, to close it. With the `GLASS` and `WHITE GLASS` looks these open in see-through panels too.

`WILD` needs the game's own encounter tables, so it shows only for games whose `GUIDE` tab has a `HERE` page. Items the companion can't use (and ones used on a single move) have no `USE` here: use them from the `BAG` tab or in the game.

## When it shows

Only while you're walking around. The first time you play a game, it shows up once you've taken a few steps (PokeDaisy learns what that game's field looks like, and remembers it). It fades out for a battle, a menu screen like the party or the bag, the game's own town map, and a moment later it comes back. When PokeDaisy can read the game's field controls, it also steps aside for a conversation, a sign, a cutscene or the START menu, with `ORIGINAL`, `STRETCH` and `EXPAND`. `EXPAND` also uses its scene detection for these transitions. In a DS game it does that for a menu the game opens over the field too, like the PC's. On a phone held upright it's off for now: the companion sits right under the game there.

Without `EXPAND`, the HUD stays on the game's picture, not in the bars beside it. `RAILS` is made for those bars, and in [a layout of your own](#your-own-layout) you can put any part there. If the touch controls are showing, the HUD moves its corners in so it never covers the rows of buttons along the top and bottom of the game. Held sideways it keeps to the middle of the screen with `EXPAND` too, away from the sides where the buttons sit. Buttons you move further in with `EDIT LAYOUT` don't push it around: with `CORNERS` and `CORNERS 2`, the party, the minimap and the buttons each step just far enough to sit beside a button that's in their corner, and go back to the corner when it's clear. In Wild Indigo the minimap sits a little lower, so the game's own oxygen gauge stays in view.

When the game's picture is too narrow for your party beside the buttons, for example with the companion's side panel locked beside the game, the HUD gets smaller: the party and the minimap step aside, and your balls and the buttons sit in the bottom left corner, with a `MAP` button after `WILD`. The party is still a tap away in the companion. `LAYOUT` can't be changed meanwhile: it says it's not available because the screen is too small. [A layout of your own](#your-own-layout) still works there, as long as your party doesn't cover the other parts: put it in the bar beside the game, for example.

In a DS game on one screen, a `TOUCH` button joins them while `DS LAYOUT` floats the touch screen in: it brings the touch screen up over the game, and a second tap closes it (see [DS layout](devices.md#ds-layout-two-screens-on-one)).

On a device with one screen, the button that opens the companion joins `BAG` and `WILD` as `COMPANION` while the HUD is up, instead of sitting on the screen's edge. It stays there while the companion's window is open. When the HUD steps aside (in a battle or a menu), the edge tab is back. With `COMPANION BUTTON` set to `OFF` or `BOTTOM SCREEN ONLY` in SETTINGS, neither shows.

## Make it yours

Tap `LAYOUT`, `LOOK` or `SIZE` to step to the next choice. The HUD changes right away, so you can see each one on the game as you go.

| Setting | Choices | What it does |
| --- | --- | --- |
| `HUD` | **`ON`**, `OFF` | The whole HUD. |
| `LAYOUT` | **`CORNERS`**, `CORNERS 2`, `RAILS`, `DOCK`, `WINGS`, your own | `CORNERS` puts the minimap top right (the games show a new area's name at the top left), your party bottom left and the rest bottom right. `CORNERS 2` swaps the right side: the minimap bottom right, the balls and buttons top right. `RAILS` lines everything up in two columns at the sides of the screen, in the bars beside the game (or over the extra map with `EXPAND`), so the game's own picture is never covered. `DOCK` puts your party, balls and buttons in one bar along the bottom, and the minimap top right. `WINGS` makes the game a little smaller and fills the black bars round it (see [Wings](#wings)). Your own layouts (`MY LAYOUT 1` and on) come after these; see [Your own layout](#your-own-layout). |
| `EDIT LAYOUT` | a page | Move the HUD's parts yourself, over the game or in the black bars beside it. |
| `DELETE LAYOUT` | | Forgets the layout of yours in use and goes back to `CORNERS`. Only there while one of yours is in use. |
| `LOOK` | **`GAME`**, `GLASS`, `WHITE GLASS`, `WINDOW` | `GAME` draws the HUD in the style of the game you're playing: HeartGold's green menu window, Black's navy panels and so on (see [In game: the game's colors](screen.md#in-game-the-games-colors)); a game without a look of its own gets `GLASS`. `GLASS` is a dark see-through panel that lets the game show through, with light text. `WHITE GLASS` is the same in white, with dark text. `WINDOW` uses the white windows the rest of the app has. In every look the windows are shaped like the games' battle HP boxes, with a shadow below and to the right, and whatever is picked (a pocket, an item, `KEEP OPEN`) gets an orange edge, like the chosen slot on the games' party screen. |
| `SIZE` | `SMALL`, **`NORMAL`**, `LARGE` | How big it is, from small to large. |
| `FADE WHILE WALKING` | `ON`, **`OFF`** | The HUD turns see-through a moment after you start walking, so you see more of the game. Tap the screen or the HUD and it comes back (see [Fade while walking](#fade-while-walking)). |
| `PARTY`, `MINIMAP`, `POKé BALLS`, the steps left, `PC`, `HEAL`, `BAG`, `WILD POKéMON`, `MOVE ADVICE`, `SHINY HUNT` | **`ON`**, `OFF` (`HEAL`: **`OFF`**) | Show or hide each part. Each row carries the part's icon. `SHINY HUNT` is the count of a [shiny hunt](shiny-hunt.md) while one is going. |

## Fade while walking

Turn on `FADE WHILE WALKING` in `HUD` and the HUD slowly turns see-through once you've walked for a second or two. It stays that way, also when you stop, until you tap the screen or something on the HUD. Then it's back at once, and stays for a few seconds before your next steps fade it again. The buttons of the [touch controls](controls.md#touch-controls) don't count as a tap, so you can walk with them and the HUD stays faded.

Something you open from the HUD, like the bag or the map, always shows in full. `WINGS` doesn't fade: it sits beside the game, not over it.

## Wings

With `LAYOUT` on `WINGS`, the game keeps its own shape at about four fifths of the screen's height, in the middle, and the black bars round it fill up:

- **The left wing** is your party, one card each: the icon, the name, the level, the HP bar and the HP left. An empty place shows a ball's outline. Tap a card for that Pokémon's summary.
- **The right wing** has the minimap at the top, then this area's wild Pokémon with their levels (`HERE`, with how many you've caught; ones you haven't seen are a `?`), and your balls, the steps left, `PC`, `BAG` and `WILD` at the bottom. Tap the list for the `WILD` page, or the minimap for the whole map.
- **The bar above the game** says where you are, the time and the battery, and where the game has a [`GUIDE`](guide.md) with bosses, the next boss and its `LEVEL CAP`.
- **The bar under it** counts this area's catches, your `POKéDEX` and your money.

The wings stay up in a battle and in the game's menus too. In a battle the right wing turns into the matchup: the foe (its types and what it's weak to), you, and your moves with their PP and how each does against the foe. The bar under the game shows the foe, your best move against it and, in a wild battle, whether a ball has a good chance yet. The one you have out is lit in the left wing. With `BATTLE BUTTONS` on, they sit at the top of the right wing and the matchup fills it from the bottom up.

`WINGS` takes the place of `EXPAND` while it's on: the game shows in its own shape, and `ASPECT` and `OVERLAY` wait until you pick another layout. The status bar steps aside too, since the bar above the game says the same. It works held sideways on a GBA or Game Boy game. On a screen without room for the wings beside the game, or held upright, the HUD lays out as `RAILS` instead, and DS and 3DS games keep their own [DS layouts](devices.md#ds-layout-two-screens-on-one).

With the touch controls on screen, each wing sits between their rows, so none of the HUD's buttons is under one of theirs. A short wing shows each party card's name and HP bar alone, and a smaller minimap. Where the controls leave a wing too little room (`A` and `B` halfway up the side, as on most phones), the game keeps its full size and the HUD lays out as `CORNERS` until the controls go away, for example when you pick up a controller. Smaller buttons, or ones nearer the corners, can give the wings their room back. The `LAYOUT` row says when `WINGS` shows as another layout, and why.

## Your own layout

`EDIT LAYOUT` (in the companion's `SETTINGS` > `HUD`, while you play) puts the HUD over the game with a yellow frame round each of its four parts: your party, the minimap, the balls with the steps left, and the buttons. Drag each one where you want it; it stays whole on the screen, at any `SIZE`. That can be off the game too, in the black bars beside it, which are widest in a Game Boy game. `DONE` keeps it, `CORNERS` puts every part back where `CORNERS` has it, and `CANCEL` (or `BACK`) leaves things as they were. While you edit, a tap on a part moves it rather than opening it.

On `CORNERS`, `CORNERS 2`, `RAILS` or `DOCK`, `EDIT LAYOUT` makes a new layout of your own from where the parts are, so a ready-made one never changes. On one of yours, it changes that one. Each layout you make is kept under `LAYOUT`, so you can step to another and back without losing it. `BAG` and `WILD` open next to the buttons: from the top when you placed the buttons in the upper half of the screen.

A few things about the bars:

- **A part at the screen's edge stays there** in every game, however wide its bars are. With `EXPAND` there are no bars, so it sits at the edge over the extra map.
- **A part too wide for the bar stands upright**: your party as a column, the buttons one under the other. It turns when you let go of it.
- **A part takes hold of the game's edge** when you drag it close, so it's easy to line up with the picture.
- **Touch controls come first.** A part that would cover one of the on-screen buttons, or a DS game's touch screen, waits at the edge of the game and goes back when there's room.
- **With the status bar over the game**, the parts stay on the game's picture.

Layouts you made before stay as they are until you move something.

From the top screen's Settings the row says to open it in a game: the HUD needs the game under it to be placed.

## On Linux and in other launchers

PokeDaisy's own program for [Linux](linux.md), Windows and the Mac draws the HUD for your screen: the same pictures, counts and
button names as in the app, sharp at any window size. On a small screen, like a 640x480 handheld's, the parts are a little
smaller and the `COMPANION` button is just its arrow, so your whole party still fits.

When PokeDaisy runs as a libretro core in another program (plorpOS, the NXRedux collection, RetroArch), the
HUD is drawn in the game's own pixels, and the screen shows those several times larger. So at `SMALL` and `NORMAL` it's
drawn at about half the app's size (half of `LARGE`'s): smaller pictures of your party and Poké Balls, small numbers,
and buttons with their pictures but no names. `LARGE` draws it at full size, with the names on the buttons. Every
`LAYOUT` works at each size, and the HUD keeps to its corners on screen at every `ZOOM` step. When your party and the rest don't fit side by side, the HUD keeps to the bottom left corner, with a `MAP` button
in place of the minimap.

`WINGS` is there too, for GBA and Game Boy games on a wide screen, like a 16:9 or 16:10 one of at least 800x480 (on a
4:3 screen the HUD keeps its other layouts). Your party runs down the left side. On the right, while you walk, you see
where you are, the minimap, how many kinds you've caught and seen, this area's wild Pokémon with their levels (a tick
marks the ones you've caught), how many balls, healing items and keep-away sprays you carry, and two buttons,
`SAVE STATE` and `CLOSE GAME`, which asks you to press it a second time. In a battle the right side shows the foe,
what it's weak to, your Pokémon and your moves, and a `SWITCH TO` line when another of your Pokémon would do better.
The bar above the game shows the place, the next leader with the level to reach, and the time; the bar under it your
catches here, your badges and your money, or in a battle your best move and a hint for catching. Click a Pokémon on
the left for its summary, the left side for `PARTY`, and the right side for `MAP` (`BATTLE` in a battle). `EXPAND`
waits while `WINGS` shows. The wings take clicks and taps; a controller's cursor doesn't reach them yet.

On a 3DS, `WINGS` is in `SETTINGS` > `HUD` > `LAYOUT` too. The game shows on the top screen at its own size, pixel for
pixel, with your party on the left and the area on the right: the minimap, your catches, the wild Pokémon here (the ones
you haven't caught are faded) and your balls. In a battle the right side shows the foe, what it's weak to, and how each
of your moves does against it. Beside a GBA game there's less room, so your party shows levels and HP without names.
`VIEW` waits while `WINGS` is on.

`HEAL` works there in the GBA games that have `HEAL THE PARTY`, once that's on and `HEAL` is on in `HUD`'s list. It asks by waiting for a
second press: press `HEAL`, then press it again within three seconds. `WILD` opens the companion's `GUIDE` on `HERE`
there, and `NOT CAUGHT` is a row over its wild Pokémon.
