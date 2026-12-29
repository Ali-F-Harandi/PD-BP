---
title: Controls, hotkeys and touch
summary: Remap the game's buttons, set up turbo, change or turn off the hotkeys, set up the touch controls or an external controller, and what the BACK button does.
section: player
order: 2
keywords: [flash, dark cave, light up cave, remap, rebind, keybind, reset controls, reset buttons, default buttons, reset hotkeys, key bindings, buttons, mapping, controller, gamepad, joystick, bluetooth, 8bitdo, gamesir, xbox, keyboard, shortcut, chord, combo, turbo, autofire, rapid fire, triggers, l2, r2, on screen controls, virtual pad, touch pad, touch controls, layout editor, move buttons, resize buttons, left handed, lefty, button colors, button style, skin, skins, deltaskin, delta, controller skin, opacity, haptics, vibration, wild encounters, encounter rate, random battles, shiny, shiny odds, shiny hunting, rare colors, hm, hms, hm slave, hidden machine, field moves, no hms, without hms, exp share, exp all, experience, share exp, party exp, grinding, level up faster, level cap, max level, hard mode, overleveled, several layouts, multiple layouts, save layout, keep layout, custom layouts, layout lost, layout reset]
---

PokeDaisy works out of the box on handhelds like the AYN Thor: the face buttons, shoulders, START and SELECT are the GBA's, and a few button combinations do emulator things like saving a state. Everything here is about changing that: which button presses what, which shortcuts exist, and what happens when you plug in a controller or play by touch.

The button settings live in the `CONTROLS` group, on both screens: the top screen's Settings (from the library) and the companion's `SETTINGS`. `AUTO-RUN`, `RUN INDOORS`, `RUNNING SHOES`, `WILD ENCOUNTERS`, `SHINY ODDS`, `SHINY ALERT`, `UNCAUGHT ALERT`, `ALWAYS CATCH`, `MIRAGE ISLAND`, `LOW HP BEEP`, `FIELD POISON`, `BOSS RETRY`, `UNDO TURN`, `EXP SHARE`, `LEVEL CAP` and `NO HMS NEEDED` change the game itself, so they're in the companion's `GAMEPLAY` group, near the top.

## Game buttons

`GAME BUTTONS` sets which physical button presses each GBA button. Open it and you'll see a row per button with the keys it's on now, in three groups: the buttons every game uses, then the DS games' own and the GBA and Game Boy games' own.

| Group | Button | Default |
| --- | --- | --- |
| `ALL GAMES` | `GBA A` and `GBA B` | A and B |
| | `GBA L` and `GBA R` | L1 and R1 |
| | `GBA START` and `GBA SELECT` | START and SELECT |
| | `GBA TURBO A` and `GBA TURBO B` | Nothing |
| | `D-PAD UP`, `D-PAD DOWN`, `D-PAD LEFT` and `D-PAD RIGHT` | Nothing |
| `DS GAMES` | `X` and `Y` | X and Y |
| `GBA AND GAME BOY` | `START 2` and `SELECT 2` | X and Y |
| | `TO COMPANION` | X |

`X` and `Y` are the DS games' own X and Y. The GBA and Game Boy games have no X or Y, so the same buttons get rows of their own there: `START 2` and `SELECT 2` are a second START and SELECT, so X opens the menu and Y uses your registered item, like in the DS games. On a handheld with two screens, `TO COMPANION` does one more thing on the field: see [X takes your buttons to the companion](#x-takes-your-buttons-to-the-companion). Each GBA button also has a keyboard key (Z, X, A, S, Enter and so on) for when you play with one.

Some DS moments ask you to blow into the DS's microphone, like the fire traps in the Underground. Hold `GBA L` and `GBA R` together and the game hears you blow. PokeDaisy never turns on your device's own microphone for it.

Since a DS game and a GBA game never run at the same time, a button can be in both groups at once: X is the DS games' `X` and the other games' `START 2`. Change one and the other stays as it was. So you can keep X for the companion in the GBA games and put `START 2` on another button, or clear `TO COMPANION` to have X be only a second START.

In a game, the companion's `GAME BUTTONS` shows the group for the game you're playing under `ALL GAMES`. The top screen's Settings shows all three.

To change one, tap its row (it says `PRESS A BUTTON…`) and press the button you want on your device. That works the same on the top screen and on the companion: there, while a row waits, the game's screen shows a window asking for the button and the keys you hold. `CANCEL`, `BACK` or Escape leaves the button as it was. `TURBO A`, `TURBO B`, the D-pad rows and the GBA and Game Boy rows also get `CLEAR`, which takes them off every button again.

The new button replaces everything that row had, keyboard key included. A button can only do one thing in a game: put it on a new row and it leaves the old one in the same games. `TO COMPANION` is the exception: it shares its button with whatever else is on it.

Got in a muddle, or put `A` somewhere you can't reach? `RESET TO DEFAULTS` at the bottom of the page puts every game button back the way it came, after asking first. You can tap it, so it works even when your buttons don't.

> [!NOTE]
> Buttons go by Android's names, which follow an Xbox controller's layout. On AYN and Retroid devices, `A` is the bottom face button even where the printed label says something else. If A and B feel swapped, swap them here.

The D-pad and the analog stick always move; they can't be remapped. The four D-pad rows add another button to a direction, for a controller whose D-pad sends something else. The 8BitDo Micro does in its keyboard mode, where its D-pad types letters: put each direction on its row and they move again. A direction's button also comes off any hotkey that was that button alone (the Micro's up is the C key, `ZOOM`'s). First-time setup has a page listing these buttons too, and you change them right there the same way.

![The top screen's GAME BUTTONS page: ALL GAMES, DS GAMES and GBA AND GAME BOY, a row for each button with the keys it's on](shots/settings-buttons.png "GAME BUTTONS on the top screen")

## X takes your buttons to the companion

On a handheld with two screens, or a phone held upright with a controller, press `X` (the `TO COMPANION` button in `GAME BUTTONS`) while you walk around in a GBA or Game Boy game and your buttons move down to the companion, like the menu on a DS game's touch screen. A silver strip slides up along the bottom of the game with an arrow pointing down at the companion, and `L` and `R` slide in at the ends of the companion's tab bar.

While your buttons are down there, the game keeps running but doesn't see them:

- The D-pad moves the cursor and `A` picks what it's on. Hold a direction to keep moving.
- `L` and `R` move between the tabs.
- `B` goes back, and when there's nothing left to go back from, it gives your buttons back to the game.
- `X` or `START` give them back from anywhere. So does a tap on the silver strip.

They also come back by themselves when the game needs them: a battle starts, or something you picked on the companion opens on the game, like the PC or a flight.

`X` only does this on the field with nothing else going on. In a text box, a menu or a battle it's still `START`, as long as it's also `START 2`. DS games keep their own X.

## Turbo A and B

`TURBO A` and `TURBO B` press A or B over and over for as long as you hold them. They're good for mashing through text, or for anything that wants you to hammer a button. They aren't on any button until you put them on one in `GAME BUTTONS`.

Turbo counts in game time, so with fast-forward on it mashes faster along with the game. It pauses while the companion's battle buttons are pressing the game's buttons for you.

## Hotkeys

Hotkeys are shortcuts for things outside the game: save states, fast-forward, leaving the game. A hotkey can be one button or a **chord**, several buttons pressed together. SELECT + R1 is a chord: the second button fires it while the first is held.

Chords don't take a button away from the game. SELECT alone still works in game; only SELECT + R1 together saves a state.

When SELECT or START is part of a chord, the game gets it when you let go rather than when you press it. That way holding SELECT to start SELECT + START doesn't press SELECT in the game just before you leave it. If you press another game button while holding SELECT or START (or were already holding one), it goes to the game right away, so the game's own button combinations keep working.

| Hotkey | What it does | Controller | Keyboard |
| --- | --- | --- | --- |
| `SAVE STATE` | Saves a state in the current slot | SELECT + R1 | F1 |
| `LOAD STATE` | Loads the current slot's state | SELECT + L1 | F2 |
| `UNDO SAVE` | Puts back the state your last save replaced | | F3 |
| `UNDO LOAD` | Returns to where you were before your last load | | F4 |
| `SLOT NEXT` | Next save state slot | | ] |
| `SLOT PREV` | Previous save state slot | | [ |
| `FF HOLD` | Fast-forward while held | R2 | Space |
| `FF TOGGLE` | Fast-forward on or off | | Tab |
| `SPEED CYCLE` | Steps the game speed through 1x, 1.5x, 2x, 3x and 4x | L2 | = |
| `SLOWMO HOLD` | Half speed while held | | minus |
| `REWIND HOLD` | Plays the last moments backwards (needs `REWIND` on) | | R |
| `ZOOM` | Steps the zoom (needs `ASPECT` set to `EXPAND`). In a battle that has `BATTLE ZOOM`, steps that instead | R3 (shown as `THUMBR`) | C |
| `SOFT RESET` | The game's own soft reset: holds A + B + SELECT + START (L + R + SELECT + START in a DS game), back to the title screen. Anything since your last in game save is lost, as on the console. Boundless Black 2's Definitive Edition and Overworld Encounters add-ons crash on their own reset, so there the app starts the game again from its save instead | | H |
| `EXIT GAME` | Leaves the game, back to the library | SELECT + START | Esc |
| `RESTART GAME` | Starts the game again from its save, like `RESTART GAME` in the companion's `SETTINGS` | | |
| `CLOSE APP` | Leaves the game (it saves as usual) and closes PokeDaisy completely, so it's gone from your recent apps | | |
| `QUICK MENU` | Opens the [quick menu](#the-quick-menu), or closes it | L3 (shown as `THUMBL`) | |
| `COMPANION` | Opens the companion over the game on one screen, where you can hide its buttons on the game screen with `COMPANION BUTTON`. Also brings it back after `CLOSE COMPANION`. On a phone held upright it hides the companion or brings it back. In a DS game with two screens it swaps the second screen between the touch screen and the companion, and your buttons go with it | | |
| `FREE FLIGHT` | Takes off to [fly over the map](map.md#flying-over-the-map), or lands | | |
| `MUTE` | Mutes the game, or brings its sound back (`MUTE GAME` in [SOUND](fast-forward.md#game-volume-and-mute-sound)) | | |
| `TOUCH SCREEN` | In a DS game on one screen: brings its touch screen up over the game, or closes it (see [DS layout](devices.md#ds-layout-two-screens-on-one)) | L2 | T |
| `DS LAYOUT` | In a DS game on one screen held sideways: steps to the next `DS LAYOUT` (`ONE SCREEN`, `SIDE BY SIDE`, `LARGE + SMALL`, `PICTURE IN PICTURE`, `STACKED`, then round again), its name showing on the game for a moment | R2 | |
| `EXPAND` | Switches `ASPECT` between `EXPAND` and `ORIGINAL` in a game that has `EXPAND`, its name showing on the game for a moment | | |
| `THROW BALL` | In a wild battle, throws the ball you threw last without opening the bag (see [LAST BALL](battle.md#last-ball)) | | |

`RESTART GAME`, `CLOSE APP`, `COMPANION`, `FREE FLIGHT`, `MUTE`, `EXPAND` and `THROW BALL` have no buttons until you give them some. `TOUCH SCREEN` and `DS LAYOUT` share L2 and R2 with `SPEED CYCLE` and `FF HOLD`: in a DS game on one screen the triggers are theirs, and everywhere else they're speed's, so changing one never asks you to move the other.

On a handheld whose sticks can't be pushed in, or that has no sticks at all (like the Retroid Pocket Classic), L3 is a button you can't press, so `QUICK MENU` starts on Y and `COMPANION` on X instead, and `START 2` and `SELECT 2` start with no button. In a DS game, X and Y stay the game's own.

The speed hotkeys are explained in [Fast-forward and game speed](fast-forward.md), states and rewind in [Saves](saves.md), and zoom in [Screen](screen.md).

![The top screen's HOTKEYS page: the HOTKEYS switch, then each hotkey with its buttons](shots/settings-hotkeys.png "HOTKEYS on the top screen")

### Changing a hotkey

Tap a hotkey, under Settings > `HOTKEYS` on the top screen or `SETTINGS` > `HOTKEYS` on the companion; it says `PRESS KEYS…`. Press one button, or hold several together and release, to set it. While a hotkey waits for keys:

- `CLEAR` leaves it with no button at all (it shows `-`).
- `CANCEL`, or `BACK`, keeps it as it was.

On the companion, the game's screen shows a window while a hotkey waits, with the buttons you're holding, since that's where your presses go. The game doesn't see them meanwhile, and neither do the other hotkeys.

![Over the game while a companion hotkey waits: SAVE STATE, the button held so far, CLEAR SAVE STATE and CANCEL](shots/game-capture.png "The game's screen while the companion waits for keys")

The new buttons replace the hotkey's whole binding, keyboard key included. A binding takes effect after it saves; an invalid button or a failed save leaves the active controls alone.

![The companion's HOTKEYS page with the HOTKEYS switch and every hotkey's buttons](shots/companion-settings-hotkeys.png "HOTKEYS on the companion")

![The companion's HOTKEYS page with LOAD STATE waiting for keys: SELECT + R1 held, CLEAR LOAD STATE and CANCEL above the list](shots/companion-settings-hotkeys-capture.png "A hotkey waiting for keys on the companion")

### When a button is already taken

If you pick exactly the buttons another hotkey already has (the same buttons in any order), you get `KEY IN USE`. Tap `MOVE` to take them from the other hotkey, or cancel to leave both as they were. Sharing only some buttons is fine: SELECT + R1 and SELECT + L1 can both exist, that's how chords work.

### Turning hotkeys off

The `HOTKEYS` switch at the top of the page turns every hotkey off at once. The bindings stay as they are (greyed out) and every button goes straight to the game. It's handy if a game needs a combination that clashes with a hotkey, and you'd rather not rebind anything.

`RESET TO DEFAULTS` at the bottom of the page puts every hotkey back the way it came, after asking first. The `HOTKEYS` switch stays as you set it.

## The quick menu

The quick menu puts the things you'd otherwise dig through menus for under one button. Press L3 (the left stick, pushed in) and your actions pop up over the game, as a ring or in rows (see `STYLE` below). The rest of the HUD fades back while it's open, and any HUD panel you had open (a summary, the map, the bag, the wild list) closes:

| Action | What it does |
| --- | --- |
| `PC` | Opens your game's own PC right where you stand, as in the [bag](bag.md). |
| `HEAL` | Heals the whole party, as the nurse at a POKéMON CENTER does. It asks first (`YES` / `NO`), then shows each Pokémon's HP bar filling up. The other services are on a Pokémon's summary: see [CENTER](party.md#center-heal-relearn-forget-rename). |
| `FLY` | Lists the places you can fly to; pick one and off you go. Needs a Pokémon in your party that knows the move, or any Pokémon with [`NO HMS NEEDED`](#no-hms-needed) on. In a game whose own party menu lets a Pokémon fly without knowing the move (Unbound, Lazarus), or asks for the HM in your bag (Generation 3 Evolved, Super Emerald, Platinum Emerald with its HM option), it goes by the game's rule. |
| `TAKE OFF` | Takes off on your Pokémon's bird and lets you [fly over the map](map.md#flying-over-the-map); while you're up it says `LAND` and brings you down. The original games in every language, Emerald Legacy and the hacks listed in [Map](map.md#flying-over-the-map). |
| `FLASH` | Lights up a dark cave, the way the move does from the game's party menu: the Pokémon that knows it shows up and the cave lights up. It only shows while a Pokémon in your party knows `FLASH` (any Pokémon will do with [`NO HMS NEEDED`](#no-hms-needed) on), and it's greyed out where it isn't dark. In Emerald it also opens the sealed wall in the ancient tomb when you stand where the game asks. It needs the same badge as in the game. |
| The keep-away spray | Uses an item from your bag that keeps wild Pokémon away (the tile shows its icon and name). With more than one kind in your bag, it lists them with how many you have and how many steps each lasts, so you pick. While one is still working it's greyed out and says how many steps are left. |
| `BIKE` | Gets on your bike. While you're riding it says `GET OFF` and gets you off. |
| `ROD` | Casts your best fishing rod. Face the water first. |
| `WILD` | Turns `WILD ENCOUNTERS` off, and back on the next time. An `OFF` tag on its corner says they're off. It shows in games where `WILD ENCOUNTERS` works. |
| `SAVE GAME` | Saves your game the way `SAVE` in its own menu does: a real save, not a save state. See [Saving your game from the menu](#saving-your-game-from-the-menu). |
| `CLOCK` | In Gold, Silver and Crystal: changes the game's [weekday or time](#clock). On the `HOME` tab its tile shows what they are now. |
| `SAVE STATE`, `LOAD STATE` | Saves or loads the current state slot. |
| `FF` | Turns fast-forward on or off. |
| `TURBO A` | Makes your A button a turbo button: hold it and A is pressed over and over, like [`TURBO A`](#turbo-a-and-b) without binding a button. Tap it again to switch it off; it's off each time you open a game. |
| `TOUCH SCREEN` | In a DS game on one screen: brings its touch screen up over the game, or closes it, like L2. Handy on a phone, which has no L2. |
| `COMPANION` | Opens the companion (on a device with one screen). |
| `HUD` | Hides the [HUD](hud.md), or shows it again. |
| `SOFT RESET` | Restarts the game the way pressing A, B, START and SELECT together does (L, R, START and SELECT in a DS game), after asking first (`NO` is picked to begin with). Anything you haven't saved in the game is lost. It's there in GBA, Game Boy and DS games. |

Press L3 and the menu stays open: move with the D-pad or the left stick (on the ring, point the stick at an action), press `A` to use it, and `B` (or L3 again) closes it. You can also tap an action on the screen. While the menu is open your buttons work it, not the game, and the game keeps running underneath.

An action you can't use right now is greyed out and says why, like a battle going on or nothing for it in your bag. `BIKE` and `ROD` use the game's own way of using a registered item, so the game decides the rest: where you can't ride or fish, it tells you so. They work in FireRed, LeafGreen, Ruby, Sapphire and Emerald, in Emerald Kaizo and Ultra Violet, which run on those games, in Dreamstone Mysteries, and in SoulGold, through its own `SELECT` wheel (it borrows the wheel's bottom slot for a moment, then puts back what you had there). On the DS they work in Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2, through the items you'd register to `Y` (borrowed for a moment, then yours are put back). On the Game Boy they work in the games whose [bag](bag.md) has `USE` (Red, Blue, Yellow, Gold, Silver and Crystal), the same way as from the bag: there `BIKE` keeps its name while you ride, and gets you off all the same. `PC`, `FLY` and the spray show only in games where the [bag](bag.md) and [map](map.md) offer them. `FLASH` works in FireRed, LeafGreen, Ruby, Sapphire and Emerald, in every language PokeDaisy supports, and in Unbound, Radical Red, Amethyst, Sword and Shield Ultimate Plus, GS Chronicles, Ultra Violet, Gaia, Odyssey, Orange Islands, Let's Go, Glazed, Emerald Kaizo, Emerald Legacy, Lazarus, Emerald Imperium, Heart and Soul, SoulGold and the randomized games. It asks for the badge the game's own menu asks for (Unbound, Gaia and Orange Islands ask for none).

Its actions can also be shortcuts on the companion's [`HOME` tab](companion.md#home).

Pick which actions show, and turn the rest off, in `QUICK MENU` (in the `CONTROLS` group of Settings on either screen): each action's row carries the icon of its tile. While a game is open, the companion's page lists only the actions that game has, so one your game can't do (`HEAL` in some ROM hacks, say) isn't there to turn on. Its `STYLE` picks how they're laid out (tap it to switch):

- `RING` (to start with): the actions round a circle, like the weapon wheel in a modern game, each the same distance from the next. Point the left stick at one, and its name shows in the middle, with a light tick of vibration each time you move onto another one. The D-pad steps round it too. The ring holds 12 actions at most: past that, the rest (`CLOCK` first) stay off it until you turn another one off, and the row says so. On a screen too small for the circle (a small window, a split screen), the menu shows the grid instead, and `STYLE` stays on `GRID` and says why.
- `GRID`: rows of tiles, all the same size, with every action you have on. Left and right on the D-pad move along a row, up and down go to the row above or below.

`LABELS` (on to start with) puts each action's name under its icon. Turn it off for icons alone, smaller and closer together: the highlighted one is then named under the row, or in the middle of the ring.

To use another button, change the `QUICK MENU` hotkey.

You can open it with the `QUICK MENU` touch button, even with `HOTKEYS` off. With hotkeys on, L3 or your chosen key opens and closes it. Use the D-pad, a hardware keyboard's game bindings, or the ring's left stick to choose, then press `A`. `B` returns from a destination or item list, then closes the menu. Held buttons stay out of the game until released after closing.

### Saving your game from the menu

`SAVE GAME` asks first (`YES` / `NO`), then has the game save itself. On the Game Boy Advance you see the game's own save window go by, and PokeDaisy presses A through it for you, so leave the buttons alone until it closes. On the Game Boy it saves without a window and a note tells you it's done.

It's in the original Ruby, Sapphire, Emerald, FireRed, LeafGreen, Red, Blue, Yellow, Gold, Silver and Crystal (not the Japanese ones), and in many ROM hacks. [What works where](what-works.md) lists them. Computers, the 3DS, the Switch and the Vita have it in fewer hacks than Android and the iPhone. DS and 3DS games don't have it. If your game can't do it, the quick menu doesn't show `SAVE GAME`.

- You have to be standing free on the map: not in a battle, a menu or a conversation, and not somewhere the game itself won't let you save.
- Your first save of a new game is made in the game. If the save file belongs to another player, `SAVE GAME` won't touch it.
- Your save file is backed up before the first `SAVE GAME` each time you open the game. If it can't be backed up, nothing is saved.

On Android and the iPhone you can put `SAVE GAME` on [HOME](companion.md) too, under SHORTCUTS.

## Touch controls

`TOUCH CONTROLS` puts on-screen buttons over the game, for when you have no real ones: a phone, or a tablet without a controller. It's a page of its own in the `CONTROLS` group, on both screens. At its top, a picture of your screen shows the buttons as they are now, and it changes as soon as you change a setting. Upright it shows the part of the screen around the buttons, so they come out bigger. The button under it says which way the phone is held in the picture (`UPRIGHT` or `SIDEWAYS`); tap it to see the other. Tap any setting on the page to step to its next choice.

![TOUCH CONTROLS on a phone held upright: the preview of the screen with the buttons, then the settings](shots/settings-touch-phone.png "TOUCH CONTROLS on a phone")

- **`SHOW`**: `AUTO` (the default) shows them only when no controller is connected, and hides them as soon as you press a real button. `ALWAYS` keeps them on screen, `NEVER` never shows them. On a phone with nothing plugged in, `AUTO` shows them.
- **`LAYOUT`**: where the buttons sit.
  - `SIDES` (the default): everything in the black bars beside the game when you hold the phone sideways, so nothing covers the picture. When the bars are too narrow for the buttons (an older 16:9 phone, or a phone held upright) it works like `CLASSIC`.
  - `CLASSIC`: the D-pad bottom left, A and B bottom right, `START` and `SELECT` in the middle, L and R in the top corners.
  - `COMPACT`: like `CLASSIC`, smaller and tucked into the corners, with `SELECT` above the D-pad and `START` above A and B.
  - `MIRRORED`: `SIDES` (or `CLASSIC`, where `SIDES` doesn't fit) the other way round, for left hands: A and B on the left, the D-pad on the right. L and R stay on their own sides.
  - `RAISED`: like `CLASSIC`, but held sideways the D-pad and A and B sit higher, where your thumbs rest, with L and R right above them instead of in the top corners.
  - Your own layouts, `MY LAYOUT 1`, `MY LAYOUT 2` and so on: the ones you made in `EDIT LAYOUT`. They show up after the ready-made ones once you've made one, and each keeps its places whatever else you pick.
- **`EDIT LAYOUT`**: move the buttons yourself (see below). On one of your layouts it changes that one; on a ready-made layout it makes a new layout of your own from it, so a ready-made layout or another of yours is never changed.
- **`NEW LAYOUT`**: one more layout of your own, starting where the buttons are now, and straight into `EDIT LAYOUT`. Only there once you've made one.

In a DS game the buttons get X and Y too, around A and B the way the DS has them: X on top, Y on the left.
- **`POSITION`**: with the phone held upright, where the buttons sit in their space: `TOP`, `MIDDLE` (the default) or `BOTTOM`. With the companion `UNDER GAME`, their space is below the companion. With `AT BOTTOM`, it is the gap between the game and the companion, or the game itself when there's no gap. It doesn't move a layout of your own, which keeps your own places. With `EXPAND` and `UNDER GAME` the buttons get a space that fits them exactly, so it's greyed out then.
- **`COMPANION`**: with the phone held upright, the companion right `UNDER GAME` (the default), which leaves the space at the bottom of the screen for the buttons (when there's no room to spare, the companion and then the game get a little smaller to make that space), or `AT BOTTOM` of the screen. It's the same setting as the one in `DISPLAY OPTIONS`, and only on phones and other one-screen devices. With `EXPAND` on, the game fills everything above the companion, so `UNDER GAME` gives the buttons a strip of their own along the bottom of the screen instead, under the companion, where they never cover the game. With no touch controls on screen there's nothing to choose then, and the setting is greyed out.
- **`SIZE`**: `SMALL`, `NORMAL`, `LARGE` or `X-LARGE`, for every button at once.
- **`LOOK`**: how the buttons are drawn. `GLASS` (the default) is see-through with a light edge, `SOLID` fills them in, `OUTLINE` draws only their edges and words (a press fills one in), `CONSOLE` makes them look like a handheld's: raised, sinking a little when you press them, and `MODERN` draws smooth round buttons with plain lettering instead of pixels.
- **`COLORS`**: the buttons' colors. `DARK` (the default), `LIGHT`, `INDIGO`, `GLACIER`, `SPICE`, `KIWI` and `FUCHSIA` color every button; `RETRO` is a grey body with berry A and B, `PRIMARY` a dark body with a red A, a yellow B, a blue X and a green Y, and `OLD SCHOOL` an old console's light grey with a red A, a blue B, a green X and a yellow Y.
- **`OPACITY`**: how solid the buttons are, from 25% to 100%. 50% to start with.
- **`D-PAD`**: `8-WAY` (the default) lets you press diagonals; `4-WAY` presses one direction at a time, which helps if you keep walking the wrong way in a menu.
- **`3DS GAMES`**: what your left thumb gets in a 3DS game. `STICK` (the default) puts the circle pad where the D-pad is: drag the knob any way you like, and the farther you push it, the faster you go. Once your thumb is on the stick it holds on until you lift it, even if it slides far away or over another button. It walks in every game and moves the cursor in every menu, and in Sun, Moon, Ultra Sun and Ultra Moon it's the only way to walk. `D-PAD` gives you the D-pad instead, which in X and Y and in Omega Ruby and Alpha Sapphire moves you one square at a time. `BOTH` puts the stick above the D-pad, as on the console. In `EDIT LAYOUT` during a 3DS game you can move the stick like any other button.
- **`FADE WHEN IDLE`**: the buttons fade to a faint outline a few seconds after you stop touching them, and come back with your next touch.
- **`VIBRATION`**: a buzz each time you press something, `OFF` to start with. Turn it on and **`STRENGTH`** shows under it: `LIGHT`, `MEDIUM` (the default) or `STRONG`. Each tap on `STRENGTH` buzzes once, so you feel what you picked.
- **`DELETE LAYOUT`**: forgets the layout of yours in use and goes back to the ready-made layout. Only there while one of yours is in use.

On a phone held upright the buttons sit between the game and the companion when there's room; see [Devices](devices.md). Your thumb can slide from one button to the next without lifting: from one direction to another on the D-pad, or from B onto A. Touching between A and B presses both.

### Extra buttons

The `EXTRA BUTTONS` group adds buttons the GBA doesn't have. Turn each one on or off:

- **`FF`** (on to start with): a tap turns fast-forward on or off; hold it for fast-forward only while you hold it. Its word lights up while fast-forward is on. Leaving the game or opening button capture cancels the touch hold without counting it as a tap.
- **`QUICK MENU`** (on to start with): opens the [quick menu](#the-quick-menu). A phone has no button for it otherwise. Tap a tile to run it; a tap anywhere else closes it.
- **`TURBO A`** and **`TURBO B`**: press A or B over and over while you hold them, like the [turbo buttons](#turbo-a-and-b).
- **`SAVE STATE`** and **`LOAD STATE`**: save or load a state in the current slot, like the hotkeys. If you load one by mistake, the `UNDO LOAD` hotkey takes you back.
- **`ZOOM`** (on to start with): steps the view out and back in, like the `ZOOM` hotkey. It only shows while `ASPECT` is on `EXPAND`, since that's when there's more map to see.
- **`REWIND`** (on to start with): rewinds the game for as long as you hold it, in GBA and Game Boy games. Turn `REWIND` on in Settings first; until then a press tells you where.
- **`X AND Y`** (on to start with): X and Y buttons in GBA and Game Boy games, which have none of their own, round A, B, X and Y as on a DS: X on top, A right, B below, Y left. They work like a controller's X and Y, so they do whatever you put on them: by default X is `START 2` and `TO COMPANION`, Y is `SELECT 2`, and you can give them a hotkey under `HOTKEYS`. A DS game always shows its own X and Y.

### Skins

A skin replaces the drawn buttons with a picture of a whole controller. PokeDaisy reads skins made for the Delta emulator: `.deltaskin` files, which you can find on skin sites for Delta. Use ones made for the GBA or the Game Boy Color (a Game Boy Color skin is used for Game Boy games too). DS skins don't work yet.

- **`IMPORT SKIN`** (on the top screen's Settings only): pick a `.deltaskin` file, or a zip with several in it. A single new skin is switched on for its games right away. Importing a skin you already have again updates it.
- **`GBA SKIN`** and **`GAME BOY SKIN`**: which skin those games use, or `NONE` for the drawn buttons. You can pick them from the companion too.
- **`DELETE SKIN`**: removes a skin from PokeDaisy. The file you imported it from isn't touched.

Held sideways, the skin fills the screen and the game moves into the skin's own screen. Held upright, the game and the companion keep their places and only the button part of the skin shows, in the space for the buttons. A skin that has no picture for the way you hold your device gives way to the drawn buttons. While a skin is on, the settings that change the drawn buttons (`LAYOUT`, `LOOK`, `COLORS`, `SIZE` and the extra buttons) are greyed out. `OPACITY` works on skins that allow it; the others are always solid around the game. A skin's menu button opens the [quick menu](#the-quick-menu), and its fast-forward, quick save and quick load buttons work like the extra buttons.

### Moving and resizing buttons: EDIT LAYOUT

`EDIT LAYOUT` shows every button at its real size with a dashed outline. In a game it opens over the game itself (from the companion's `SETTINGS`); from the top screen's Settings it opens over a picture of the game's screen.

![EDIT LAYOUT on a phone held sideways: the buttons with dashed outlines in the bars beside the game, the bar with DONE, SNAP ON and RESET at the top](shots/settings-touch-edit.png "EDIT LAYOUT")

- **Move a button:** drag it.
- **Resize a button:** pinch it with two fingers, or tap it and use `-` and `+` in the bar at the top. Each button goes from half to twice its usual size, on top of `SIZE`.
- **Hide a button:** tap it, then `HIDE`. `HIDDEN` brings it back.
- **`SNAP ON`** lines the buttons up on a small grid; tap it for `SNAP OFF` to place them freely.
- **`RESET`** puts every button back where the ready-made layout has it.
- **`DONE`**, or `BACK`, keeps your layout and makes `LAYOUT` read `CUSTOM`.

While you edit, the [HUD](hud.md) stays where it is. It makes room only for buttons along the top and bottom edges, so moving one up the side of the screen won't push it around.

A phone held upright and held sideways each get their own layout: you edit the one for the way you're holding the phone, so turn it to edit the other. A layout stays put on another phone or with the status bar on: each button keeps its distance from the nearest edge.

A DS game puts A, B, X and Y round each other the way the DS does, so they keep their own places there: move them in a DS game and the GBA and Game Boy games keep theirs, and the other way round. Every other button is shared, so moving START or the D-pad moves it in every game. Until you move one of them in a DS game, a DS game uses the places you gave all four elsewhere (in `EDIT LAYOUT` from Settings, say), as long as none of the four is hidden; if you only moved some of them, it keeps the DS's own arrangement.

## Running: AUTO-RUN and RUN INDOORS

`AUTO-RUN` runs for you. Once your game lets you run, walking on the field runs without you holding B, and holding B walks instead. It stays out of the way while you surf or dive, since B is what brings you back up. SoulGold, Odyssey, Heart and Soul, Heart and Soul Legends and Wishes of Tomorrow (1.3.0 and 1.3.2) run by themselves, so the row reads `ON` and is greyed out there: use the game's own option instead. Holding A walks too, so in a game whose DexNav creeps up on a Pokémon while you hold A (Seaglass, for one), that still works. It leaves B alone everywhere else: menus, battles, conversations, and while you ride a bike, where B does something of its own. The first time you play a game it starts working after you've walked around for a few seconds. On Heart and Soul, SoulGold, Too Many Types 2, Emerald Rogue, Quetzal and Monomyth it can't always tell yet that you're on a bike. Elite Redux has an auto run of its own on the R button: use that one or this one, not both.

`RUN INDOORS` lets you run inside buildings too, where the games normally make you walk. It works on games built on FireRed or Emerald. On Ruby and Sapphire it shows `N/A`: those games decide where you can run in a way PokeDaisy can't change safely.

Both show `N/A` on a game PokeDaisy can't read the field of yet.

`RUNNING SHOES` is for the Game Boy games, which have no running of their own: hold B while you walk on the field and you move as fast as on the bike. Let go and you walk again. It only speeds up walking: surfing stays at its own pace, and the bike and the ice work as they always do. It works in Red, Blue, Gold, Silver and Crystal (the English and German releases), Yellow (the English, French, German, Italian and Spanish releases) and the hacks that kept their code; elsewhere it shows `N/A`. The game's own files never change: PokeDaisy changes the game only while it runs.

If you turn indoor running off while inside a building, leave and re-enter to restore that map's normal rule.

## WILD ENCOUNTERS

`WILD ENCOUNTERS` turns wild Pokémon jumping out at you in grass, caves and water on or off. It's in the companion's `GAMEPLAY` > `QUALITY OF LIFE`:

- **`ON`** (the default) leaves the game's own rate.
- **`OFF`** turns them off completely.

Only random encounters change. Fishing, moves that lure wild Pokémon out and battles the story sets up still happen, and items that keep wild Pokémon away work as usual on top. The change applies at once, no restart needed.

It works on the Game Boy Advance originals in every language and on almost every supported hack, including the ones rebuilt from newer source code like SoulGold and Lazarus. On Android, iPhone and iPad it also works on Monomyth, Quetzal, Super Emerald and Platinum Emerald. Quetzal's wild Pokémon that walk around in the grass still do: only the random battles stop. On the DS it works in supported Gen 4 and Gen 5 games on Android, iPhone and iPad, alongside `AUTO-RUN`, `REUSABLE TMS`, `EXP SHARE`, `PC` and `FLY`. In Diamond and Pearl (every language) it works with `EXP SHARE`, `PC` and `FLY`, not yet the others. On the Game Boy it works in Red, Blue, Yellow (in every language), Yellow Legacy, PureRed, PureBlue, Brown, Green (Translated), Gold, Silver, Crystal, Crystal Legacy and Ambrosia. The 3DS games on Android have it too. On Emerald Rogue, Generation 3 Evolved 1.1.6 and 1.1.7 and the other Game Boy games it shows `N/A`: Generation 3 Evolved 1.1.6 and 1.1.7 stop on a screen of their own when their wild Pokémon are switched off from outside.

## LEVEL UP ALL

`LEVEL UP ALL` brings every Pokémon in your party and PC up to one level. It's on the companion's `QUALITY OF LIFE` page (in the `GAMEPLAY` group), in the games it works in (Monomyth for now), and it opens from the field: finish any battle, menu or text box first.

First pick whose Pokémon go up: `PARTY AND PC`, `PARTY ONLY` or `PC ONLY`. A choice with nobody to raise reads `N/A`.

Then pick how high to go:

- `HIGHEST`: the level of your strongest Pokémon, party and PC alike.
- `NEXT BOSS`: the level of the strongest Pokémon on the next team you haven't beaten. Once every boss is beaten this one reads `N/A`.
- `PICK A LEVEL`: any level you like, up to the higher of those two. Slide the bar or press `-` and `+`, then `DONE`. It starts at the top. With `LEVEL CAP` on, it stops at the cap.

Last, pick what happens to new moves:

- `SKIP THEM ALL`, the default, leaves every Pokémon's moves as they are.
- `ASK FOR EACH` asks about each new move a full Pokémon could learn, and fills an empty move slot without asking. Pick a move to forget, `DON'T LEARN IT`, or `SKIP THE REST`.

Pokémon that evolve by reaching a level evolve on the way up, without the animation, and a Pokémon still using its species name takes the new one. Evolutions that need an item, a trade or friendship stay yours to do. A held item that stops evolutions still stops this one. Eggs, and Pokémon already at that level or above it, don't change.

The change is in your running game until you save, so save in the game to keep it. If you change your mind, restart the game before saving.

Once you've used it, achievements pause until you open another game.

## OTHER VERSION

HeartGold and SoulSilver each have wild Pokémon the other doesn't, in the same places. `OTHER VERSION` (in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, only in those two games) brings the other version's into yours: wherever the two differ, a wild Pokémon is the one from either version, about as often as each other, at that place's own levels and rates. It's off unless you turn it on.

It covers grass and caves (morning, day and night), surfing, rock smash and the three rods. Legendary Pokémon, gifts and trades stay with their own version. Both versions' wild Pokémon are already in every HeartGold and SoulSilver cartridge, so nothing is added to your game. It works in the US releases on the `MELONDS` and `DSPERATE` DS cores. While it's on, [achievements](achievements.md) are paused.

## SHINY ODDS

`SHINY ODDS` sets how often a wild Pokémon is shiny. It's in the companion's `GAMEPLAY` > `QUALITY OF LIFE` and opens a list:

- **`NORMAL`** (the default) leaves the game's own odds, 1 in 8192 in the original games.
- **`1 IN 4096`**, **`1 IN 1024`**, **`1 IN 512`**, **`1 IN 256`**, **`1 IN 128`**, **`1 IN 64`**, **`1 IN 32`**, **`1 IN 16`**, **`1 IN 8`** and **`1 IN 4`** make shinies more and more common, and **`1 IN 1`** makes every one shiny.

It counts for every wild Pokémon you meet, in grass, caves, water and from a rod, and for the special ones the story puts in your path. In the original FireRed, LeafGreen, Ruby, Sapphire and Emerald it counts for the Pokémon you're given too: your starter, a fossil brought back to life, a gift egg or a Pokémon someone hands you, and an egg from the Day Care. Trainers' Pokémon and trades stay as they are, and so does a gift sent straight to your PC because your party is full, so make room in your party first. The change applies to the next Pokémon you meet or get, no restart needed.

A shiny one you catch or get stays shiny when you set the odds back to `NORMAL`, and the Pokémon you had before are never touched, even when you take one back from the Day Care or your PC. A shiny made this way keeps its nature, gender, ability, IVs and moves. The one thing that gives it away is a link between its hidden values that the game's own shinies have and save checkers look for, so a checker may flag it if you move it on to a newer game.

While the odds are raised, [achievements](achievements.md) are paused, since some sets reward catching a shiny.

It works in the original FireRed, LeafGreen, Ruby, Sapphire and Emerald, in every language and revision, and in these hacks: Unbound (French too), Radical Red, Gaia, Odyssey, Amethyst, Sword and Shield Ultimate Plus, GS Chronicles, Emerald Kaizo, Emerald Legacy, Glazed, Ultra Violet, Orange Islands, FireRed Rocket Edition, Ash Gray, Recharged Yellow, Lazarus, Emerald Seaglass, Too Many Types 2, Emerald Imperium, Super Mariomon, SoulGold, Team Rocket Edition, Elite Redux, R.O.W.E., Dreamstone Mysteries, Heart and Soul and Wishes of Tomorrow 1.3.2. Many hacks have better odds of their own (1 in 4096 in Unbound, Glazed, the newer Amethyst and most of the hacks rebuilt from newer source code, about 1 in 1800 in Emerald Imperium, 1 in 256 in SoulGold, Dreamstone Mysteries and Wishes of Tomorrow, about 1 in 257 in Odyssey): there `NORMAL` keeps theirs, and a choice that isn't better changes nothing.

On the DS it works in Platinum (the US release), HeartGold and SoulSilver (the US and European releases), and Black, White, Black 2 and White 2 (the US and European release). There it counts for wild Pokémon in grass, caves, water and from a rod, the Safari Zone, the Bug-Catching Contest and the special ones the story puts in your path. In Platinum, HeartGold and SoulSilver the roaming ones stay as they are: the game makes one again each time you meet it, so a shiny one that ran away would come back plain. Boundless Black 2 versions 1.0.9 and 1.1.0 count too, for the Pokémon you meet in the grass, water and from a rod; the ones that walk around in the grass start a battle the game sets up like a trainer's, so they stay as they are. Other languages of the DS games and the other DS hacks show `N/A` for now. The Linux, Steam Deck and Windows versions do the same with the melonDS DS core.

On the Game Boy it works in Gold, Silver and Crystal (the English and German releases). There a Pokémon's shininess comes from its hidden strength values, so a shiny made this way gets new ones: its stats come out a little different, as any shiny's would, and it keeps its gender. It counts for wild Pokémon in grass, caves, water, from a rod or a shaken tree, in the Bug-Catching Contest and the special ones the story puts in your path. The roaming ones and the letter-shaped Pokémon of the ruins stay as they are, and so does a female of a kind that's nearly always male, since the game can't make one of those shiny. Red, Blue and Yellow have no shinies, so they show `N/A`.

## GAME CLOCK

Some Pokémon only come out at night, some evolve only by day, and Black and White change with the seasons. If you can't play at the right time, set `GAME CLOCK` in the companion's `GAMEPLAY` > `QUALITY OF LIFE`: `MORNING`, `DAY` or `NIGHT` starts this game at that time of day, and its clock keeps running from there. `REAL` gives it your device's time again. In Black, White, Black 2 and White 2, `SEASON` picks the season the same way.

Each game keeps its own pick, and it's set again each time the game starts. A save you make in the game keeps the time it was made at, the way changing the clock on a real console would. In Gold, Silver and Crystal, `REAL` also puts the weekday and time back to where they'd be without your pick. It works for the Game Boy, Game Boy Advance and DS games with a clock. On a DS game it needs the melonDS or DSperate core (`DS CORE` in Settings); on `BANANADS` the row says so. On the Linux, Steam Deck, Windows and Switch versions it works for the Game Boy Advance games, for Gold, Silver and Crystal and for the DS games on the melonDS core, and the change takes effect at once.

### SET CLOCK

Gold, Silver and Crystal count the time in the cartridge. If the game's day or hour is wrong, load your save and choose `SET CLOCK` in `GAMEPLAY` > `QUALITY OF LIFE`: the weekday and time become your device's. PokeDaisy backs your save up first. Save in the game afterwards, or the old time comes back the next time you start from that save. A save state made before keeps its own clock, so choose `SET CLOCK` again if you load one.

The clock usually only moves forward, by less than a week, so to the game it's as if you hadn't played for a few days. If you use `GAME CLOCK` as well, its time of day stays on top until you pick `REAL`. `SET CLOCK` is in the Android app, for the original games in English, German, French, Italian and Spanish.

### CLOCK

Some things in Gold, Silver and Crystal only happen on one day of the week. `CLOCK` lets you pick the day. It's an action of the [quick menu](#the-quick-menu), and you can put it on the companion's [`HOME` tab](companion.md#home), where the tile shows the game's day and time. Load your save, then choose:

- `WEEKDAY`: Monday to Sunday, at the time it is now.
- `TIME OF DAY`: `MORNING`, `DAY`, `NIGHT` or any full hour.
- `SYSTEM TIME`: your device's weekday and time.

The clock counts days forward only, so going from Friday to Tuesday moves the game on by four days. Each choice says how many days it adds. What happens daily or weekly in the game comes round again, and anything with a time limit can run out. An hour earlier on the same day usually adds none, but on a clock that has just started it adds a week.

As with `SET CLOCK`, PokeDaisy backs up your save first, you save in the game to keep the new time, and an older save state brings its own clock back. `TIME OF DAY` and `SYSTEM TIME` also set `GAME CLOCK` to `REAL`, so it doesn't move the time again. `CLOCK` works in the same games as `SET CLOCK`, in the Android app.

### A save from RetroArch

A save from RetroArch keeps its clock in a second file that ends in `.rtc`. Put it beside the save under the same name, and PokeDaisy takes the time from it as the game starts. Without it, the clock starts over and the day is wrong until you use `SET CLOCK`.

## LOW HP BEEP and FIELD POISON

Two of the games' old habits, each a switch in the companion's `GAMEPLAY` > `QUALITY OF LIFE`. Both are `ON` (the game's own way) until you turn them off.

- **`LOW HP BEEP`** `OFF`: no more beeping in battle while your Pokémon's health bar is in the red. Every other sound stays.
- **`FIELD POISON`** `OFF`: a poisoned Pokémon no longer loses health while you walk around, and never faints from it on the way. In battle poison works as ever, and it stays poisoned until you heal it.

They work in FireRed, LeafGreen, Emerald, Ruby and Sapphire (every language and release PokeDaisy supports) and in many hacks built on their code, Heart and Soul too; `LOW HP BEEP` also works in Clover, Radical Red, SoulGold, Super Emerald, Wishes of Tomorrow, Monomyth and most hacks made from newer source code, and `FIELD POISON` in Dreamstone Mysteries, Platinum Emerald, Generation 3 Evolved and Heart and Soul Legends. Many newer hacks have no poison damage outside battle at all, so `FIELD POISON` shows `N/A` in them. On the Game Boy they work too, in Red, Blue, Yellow, Gold, Silver and Crystal, Green (Translated) and the hacks built on them. On the DS, `LOW HP BEEP` works in the English (American and European) Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 and in Boundless Black 2 (versions 1.0.9 and 1.1.0 and the Definitive Edition), on any DS core: `OFF` keeps the battle's low-health sound from starting, and one already playing gives way to the battle's music. `FIELD POISON` works in the English Platinum, HeartGold and SoulSilver, also on any DS core. Black, White, Black 2 and White 2 never hurt a poisoned Pokémon while you walk, so `FIELD POISON` shows `N/A` there. Elsewhere they show `N/A`. The change applies at once, no restart needed.

On a computer, a Linux handheld or the Switch, both rows are there for the Game Boy and Game Boy Advance games, and
`LOW HP BEEP` for the DS games too. GameCube games don't have them.

## EASY FISHING

With `EASY FISHING` on, in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, the rod always gets a bite where there's something to fish, and one press of A reels it in: no extra rounds of dots, and no coming up empty by bad luck. Pressing A before the bite still scares it away. It's `OFF` until you turn it on.

It works in FireRed, LeafGreen, Emerald, Ruby and Sapphire (every language and release PokeDaisy supports) and in many hacks built on their code. It also works in most hacks made from newer source code, such as SoulGold, Heart and Soul, Emerald Seaglass, Emerald Imperium, Pisces and R.O.W.E. On the Game Boy it works in Red, Blue, Yellow, Gold, Silver, Crystal and Ambrosia. On the DS it works in the English Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2, on any DS core: every cast gets its bite wherever there's something to fish, and you still press A in time to reel it in, as the game asks. A hack where every cast already bites (such as Lazarus) has nothing to change, so there and elsewhere it shows `N/A`. The change applies at once, no restart needed.

On the Game Boy the rod has no rounds of dots to wait through: with `EASY FISHING` on, the cast simply never comes up empty where the water has fish. In Red, Blue and Yellow that's the two better rods (the first rod always bites anyway).

## MIRAGE ISLAND

In Ruby, Sapphire and Emerald a small island off Route 130 shows up only on days when one of your party's Pokémon happens to match that day's number, which can mean never. With `MIRAGE ISLAND` on, in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, the island is there every day. It's `OFF` (the game's own rule) until you turn it on.

The route decides what it looks like as you arrive, so if you're already on Route 130, leave it and come back. Nothing in your save changes: turn it off and the island goes back to the game's own days.

While it's on, [achievements](achievements.md) are paused, since the island holds things you'd otherwise wait for.

It works in Ruby, Sapphire and Emerald in every release PokeDaisy supports, and in the hacks that kept their code. Other games, and hacks rebuilt from newer source code, show `N/A`.

## SKIP NICKNAMES

The game asks whether you want to give a nickname each time you catch a Pokémon, get one as a gift or hatch an egg. With `SKIP NICKNAMES` on, in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, it doesn't ask: the Pokémon keeps its own name, as if you had answered `NO`. It's `OFF` until you turn it on.

Everything else stays the same, such as the message that a Pokémon went to the PC, or a hack asking whether to add it to your party. You can still rename a Pokémon at the Name Rater, or with [`CENTER`](party.md#center-heal-relearn-forget-rename) in the companion where the game has it.

It works in FireRed, LeafGreen, Emerald, Ruby and Sapphire and in nearly every GBA hack PokeDaisy supports. On the Game Boy it works in Red, Blue, Yellow, Gold, Silver and Crystal and in some of their hacks, such as Yellow Legacy, Brown, Crystal Legacy and Ambrosia. Where it can't work the row shows `N/A`. The change applies at once, no restart needed.

A few games keep some of their questions:

- SoulGold still shows its own menu after a catch, since you also choose there where the Pokémon goes. Gifts and eggs are skipped.
- In Heart and Soul Legends an egg still asks.
- In a few hacks a gift still asks, for example Amethyst and Recharged Emerald.

## BOSS RETRY

`BOSS RETRY` lets you take another go at a trainer battle you lost, without walking back from the Pokémon Center. Turn it on in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, and each time a trainer battle starts PokeDaisy keeps a save state of that moment, apart from your `STATES` slots. If you lose, a card asks whether to try that battle again: `RETRY` puts you back at its start, as if it never happened (your money and your Pokémon as they were then). `NO THANKS`, or letting the card's bar run out, leaves the game as it is.

The battle starts over the same way, so try something different. Going back is a state load like any other: [`UNDO LOAD`](controls.md#hotkeys) takes you back to after the loss. It works in the GBA games, in Red, Blue, Yellow, Gold, Silver and Crystal, in Black, White, Black 2 and White 2, and in the 3DS games, wherever the companion can tell a trainer's battle from a wild one.

## UNDO TURN

`UNDO TURN` takes back a turn of a battle: a wrong move, a switch you regret. Turn it on in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, and each time the battle's menu comes up for a new turn PokeDaisy keeps a save state of that moment, apart from your `STATES` slots. From a turn's menu you can go up to two turns back.

Once a turn has gone by, the companion's `BATTLE` page shows a purple button with a back arrow and how many turns you can go back. Tap it and the battle is back at that turn's menu, ready for a different choice. With `BATTLE BUTTONS` on one screen, an `UNDO` key sits under `RUN`. Tap again to go back one more turn. In `GEN 5` it's a small `UNDO` plate between `INFO` and `SUGGESTIONS`, or at the end of the row under your moves with `ONE-TAP MOVES` on.

A turn starts when the game hands you its menu after the battle has played out, so a `RUN` the game refuses in a trainer's battle doesn't count as one. Holding `REWIND` clears the turns kept so far, since they belong to the moments you rewound away; new ones are kept from the next turn on.

The luck can come out differently the second time: a miss may hit, a critical hit may not happen. Going back is a state load like any other, so [`UNDO LOAD`](controls.md#hotkeys) takes you back to where you were. Your save file is never touched, and `BOSS RETRY` still goes back to the battle's start.

It works in single battles of the Game Boy Advance games. It's off during a [Nuzlocke](nuzlocke.md) run, since taking back a turn would break the run's rules, and in a co-op battle.

On the Linux, Steam Deck, Windows and Switch versions it works in the Game Boy Advance games' single battles too, with its row in the companion's `GAMEPLAY` group. The turns are kept in memory while the battle goes on. The purple button sits in the `BATTLE` tab's bottom bar, next to `SUGGESTIONS` (or `INFO`), and shows how many turns you can go back. Loading a state there takes it back with `UNDO LOAD` too, and any other state load, a rewind included, clears the turns kept so far.

## SHINY ALERT

`SHINY ALERT` is for shiny hunting. Turn it on in the companion's `GAMEPLAY` > `QUALITY OF LIFE` and it counts your wild battles in this game, and the moment a shiny one shows up it says so: fast-forward and turbo stop, the game's level-up tune plays and a line on the game screen names the Pokémon and how many battles it took. The battle waits at its menu, so you can't miss your chance to catch it.

While it's on, the row shows the count so far. It starts from 0 when you turn it on and again after each shiny, and each game keeps its own. Trainers' battles don't count. It works in the Game Boy Advance games the companion knows the shiny rule of, and in Gold, Silver, Crystal, the DS games and the 3DS games too.

It goes well with `SHINY ODDS`. Elsewhere it shows `N/A`.

## UNCAUGHT ALERT

`UNCAUGHT ALERT` is for filling your Pokédex. Turn it on in the companion's `GAMEPLAY` > `QUALITY OF LIFE` and the moment a wild Pokémon you haven't caught yet shows up, a green line on the game screen names it. Fast-forward and turbo keep going, so it never holds you up; only a shiny one, with `SHINY ALERT` on, stops them (its line is gold). It's `OFF` until you turn it on.

It goes by your Pokédex's caught marks, so a Pokémon you've only seen still counts as not caught, and one you caught and traded away counts as caught. It says so once a battle, and never in a trainer's battle, where nothing can be caught. A shiny one that `SHINY ALERT` already named isn't named twice. It works in the games whose Pokédex the companion reads; elsewhere it shows `N/A`. On a 3DS, the PS Vita, a computer, a Linux handheld and the Switch it works in the Game Boy and GBA games.

## ALWAYS CATCH

With `ALWAYS CATCH` on, in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, every ball you throw at a wild Pokémon catches it, whatever its health and whichever ball it is: it shakes three times and it's yours, as with the game's best ball. It's `OFF` (the game's own odds) until you turn it on, and the change applies at once.

The rest of the game stays as it is: a trainer's Pokémon still can't be caught, and you still need a free spot in your party or a box. The Pokémon gets its Pokédex entry and the game asks about a nickname, as with any catch.

While it's on, [achievements](achievements.md) are paused, since some sets reward catching.

It's off during a [Nuzlocke](nuzlocke.md) run, since a sure catch would break the run's rules: the row says so, and your choice comes back once the run ends.

It works in FireRed, LeafGreen, Emerald, Ruby and Sapphire and in nearly every supported hack: the ones that kept the games' code, Unbound, Radical Red and the others on their engine, and the ones rebuilt from newer source code, such as Quetzal, Pisces, Lazarus and SoulGold. On the Game Boy it works in Red, Blue, Yellow, Gold, Silver and Crystal. There too the game still says no where it always did: a trainer's Pokémon, the ghost you can't see yet, and a full box. On the DS it works in the English Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 and in Boundless Black 2 (versions 1.0.9 and 1.1.0 and the Definitive Edition), on any DS core. A few hacks that catch their own way (such as Amethyst and Elite Redux), Generation 3 Evolved 1.1.6 and 1.1.7 (which stop when that part of them is changed), the other DS games and the other DS hacks show `N/A` for now.

## EXP SHARE

Normally only the Pokémon that fought gain EXP when you win, so the rest of your team falls behind unless you swap them in. `EXP SHARE`, in the companion's `GAMEPLAY` > `QUALITY OF LIFE`, opens a list:

- **`OFF`** (the default) leaves the game's own rules.
- **`SPLIT`** counts every Pokémon in your party as having fought: a win's EXP is shared out across the whole team, as the first games' version of this did. Each gets a smaller share, but nobody gets nothing.
- **`FULL EXP`** gives every Pokémon in your party the EXP the one that fought would have had on its own. The game's own boosts still count: a held item that shares or boosts EXP, and the bonus for a Pokémon from a trade.
- **`MODERN`** works like the newer games: the Pokémon that fought get all of the EXP and the rest of your team half of it. You see the message and level ups for the ones that fought first, then one line saying the others gained EXP too, then the others' level ups, instead of a message you have to press past for every Pokémon. It's in Red, Blue, Yellow, Gold, Silver and Crystal. It's also in FireRed, LeafGreen, Emerald, Ruby and Sapphire, in the hacks that kept their EXP code, and on the DS in Platinum, HeartGold, SoulSilver, Diamond and Pearl (not the Japanese Diamond and Pearl); in all of those each Pokémon still gets its own message. Elsewhere the list doesn't offer it.

Eggs and fainted Pokémon are left out. The game shows each Pokémon's EXP as it comes, level ups and new moves included, and evolves the ones that leveled up once the battle is over. Battles that give no EXP in the game (link battles, the Battle Frontier) still give none.

While it's on, [achievements](achievements.md) are paused, since some sets reward reaching a level.

It works in FireRed, LeafGreen, Emerald, Ruby and Sapphire, in every language and release PokeDaisy supports, and in many hacks built on their code. On the Game Boy it works in Red, Blue, Yellow, Gold, Silver and Crystal, Green (Translated) (without `MODERN`) and the hacks built on them; in Gold, Silver and Crystal it steps aside while one of your Pokémon holds the game's own item that shares EXP, which then shares it the game's way. On the DS it works in Diamond and Pearl (every language), Platinum, HeartGold and SoulSilver (every release PokeDaisy supports) and the English Black, White, Black 2 and White 2, on any DS core. In the German Platinum the app first looks for the game's EXP code in your copy, and the row shows `N/A` if it isn't where it should be. It also works in the DS hacks that left the game's EXP code alone: Renegade Platinum, Platinum Kaizo, Sacred Gold and Storm Silver, Blaze Black 2 Redux and Volt White 2 Redux. There the game's own held item that shares EXP keeps working with it: with `SPLIT` its holder still gets its extra share on top of the party's, and with `FULL EXP` every Pokémon gets the whole amount and the holder its extra share on top, so holding it never costs the others anything. Where it can't work the row shows `N/A`.

In hacks built on newer code (SoulGold, Lazarus, Emerald Seaglass, Wishes of Tomorrow, Quetzal, Monomyth, R.O.W.E., Super Mariomon, Platinum Emerald and many more) and in Unbound, Radical Red, Amethyst and the other hacks on their engine, the list is just `OFF` and `ON`. `ON` counts every Pokémon in your party as having fought, and the game then shares a win's EXP by its own rule: some of these hacks give everyone the full amount, some split it. If a hack already shares EXP with the team by itself, `ON` gives the ones on the bench what a Pokémon that fought gets. Odyssey and the Let's Go hacks always give the whole party the same EXP, so there the row shows `ON`, greyed out, with nothing to switch. Boundless Black 2 is one of those on the DS: it gives the Pokémon that didn't fight half by itself, and with `ON` they get the whole amount (version 1.0.9, 1.1.0 and the Definitive Edition, on any DS core).

## LEVEL CAP

A level cap keeps your team from outgrowing the story, the way many hard-mode hacks do. Turn on `LEVEL CAP` in the companion's `GAMEPLAY` > `QUALITY OF LIFE` and no Pokémon goes past the highest level on the next boss's team: the same boss the guide's [NEXT BOSS](guide.md#next-boss-the-next-gym-leader) page shows. The row says the cap now, like `LV 14`.

A Pokémon at the cap gains nothing from a win until you beat that boss. One that reaches the cap during a win stops there, and the rest of that win's EXP is lost. Beat the boss and the cap moves up to the next one's top level by itself. The Elite Four and the champion count as one run, since you face them one after another: from the first of them, the cap is the highest level still ahead there. Once every boss is beaten there's no cap.

Only EXP from battles is capped: items that raise a level and the day care still work. Pair it with `EXP SHARE` to keep the whole team at the cap.

It works in FireRed, LeafGreen, Emerald, Ruby and Sapphire, in every language and release PokeDaisy supports, and in many hacks built on their code. In Heart and Soul, which has a level cap of its own in its challenge settings, `LEVEL CAP` on puts the companion's cap in its place for battles. It works in SoulGold 1.2.1 too, on Android, iPhone and iPad. On the Game Boy it works in Red, Blue, Yellow, Gold, Silver and Crystal, the games with a NEXT BOSS page (in Gold and Silver, the English carts). On the DS it works in the English (American and European) Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2, on any DS core (on the Linux, Steam Deck and Windows versions, with `DS CORE` set to `MELONDS`). In Platinum, HeartGold and SoulSilver a Pokémon that reaches the cap during a win keeps the rest of that win's EXP, as those games keep it: it stays at the cap and gets those levels once the cap moves up, or when it comes out of the PC or the day care. Where it can't work, or the game has no NEXT BOSS page to follow, the row shows `N/A`. Turning it off puts the game back as it was.

## NO HMS NEEDED

In the games, the moves you use out on the field (cutting down a small tree, smashing a cracked rock, pushing a boulder, crossing water, climbing a waterfall, diving) need two things: the right badge, and a Pokémon in your party that knows the move. That second part means teaching those moves to Pokémon you'd rather keep for battles, or carrying one around just for them.

Turn on `NO HMS NEEDED` in the companion's `SETTINGS`, `GAMEPLAY` > `QUALITY OF LIFE`, and the badge is enough. Walk up to the tree, the rock, the boulder or the water and press A as usual: the game asks, and your first Pokémon (the first one that isn't an egg) does the move, with its own picture and all. If a Pokémon in your party does know the move, that one still goes.

The companion's own `FLY`, `TAKE OFF` and `FLASH` (on the [map](map.md) and in the [quick menu](#the-quick-menu)) follow it too: with the badge, they no longer need someone who knows the move. The badges stay: a move the game would refuse without its badge is still refused.

It works in the original FireRed, LeafGreen, Emerald, Ruby and Sapphire, in every language and revision, and in many hacks built on their code.

It also works in most hacks rebuilt from newer source code, such as Heart and Soul, Lazarus, SoulGold, Emerald Imperium, Emerald Seaglass, Wishes of Tomorrow, Too Many Types 2, Dreamstone Mysteries, Ceruleum, Recharged Yellow, Quetzal, Monomyth and Super Mariomon, in Clover and FireRed & LeafGreen+, and in newer hacks PokeDaisy has never seen. Two things differ there: your first Pokémon always does the move, even when another one knows it, and anything else the game checks the same way passes too, like the move that opens a secret base. A hack with a rule of its own shows `N/A`: Generation 3 Evolved asks for the HM in your bag. In Heart and Soul you no longer need the HM in your bag either.

On the Game Boy it works in Red, Blue, Yellow, Gold, Silver and Crystal, in English, French, German, Italian and Spanish:

- In Red, Blue and Yellow you only ever use these moves from the party menu. With the badge, they show in every Pokémon's menu there, after its own (four at most), and work as if it knew them.
- In Gold, Silver and Crystal, press A at the tree, the boulder, the water, the whirlpool or the waterfall as above. The party menu also gets the moves for flying and for lighting up a cave, when there's room for them. Butting a tree and breaking a rock come from TMs in these games, so they still need a Pokémon that knows them.

Where it can't work the row shows `N/A`. Turning it off puts the game back as it was: nothing in your save changes either way.

On the DS it works in HeartGold and SoulSilver in English, French, German, Italian, Spanish, Japanese and Korean, in Platinum in English, French, Spanish and Italian, and in the English Black, White, Black 2 and White 2, on any DS core. It also works in Renegade Platinum, Platinum Kaizo, Sacred Gold and Storm Silver, Blaze Black 2 Redux, Volt White 2 Redux, Heartfelt Gold and HG Reloaded. Walk up to the tree, the rock, the boulder, the water or the waterfall and press A, as above. A move a game lists in its party menu only for a Pokémon that knows it stays that way there; the companion's `FLY` takes anyone. Black, White, Black 2 and White 2 ask for no badge before these moves, so there your bag has to hold the move's HM instead: once you've been given the HM, any Pokémon can do it, as with a badge in the other games. On the Linux, Steam Deck and Windows versions it works the same with the melonDS core, in the original carts (not yet in the hacks).

## External controllers

Bluetooth and USB controllers (8BitDo, GameSir, Xbox and so on) work, and you can connect one while a game is running without restarting it. A short message on the game screen says when a controller connects or goes away. Its buttons follow `GAME BUTTONS` and `HOTKEYS` like the built-in ones, and diagonals on its D-pad press both directions.

A controller's HOME or guide button, unless you've bound it to something, works like a tap of `BACK` (see below).

> [!NOTE]
> External controllers haven't been tested widely yet. If one doesn't behave, please report it with the controller's name.

## Analog L2 and R2

Some handhelds and controllers (Retroid's, for example) send their L2 and R2 triggers as analog values rather than button presses. PokeDaisy treats a trigger pulled past half way as a press of L2 or R2. That means the triggers follow your settings like any other button: by default R2 is `FF HOLD` and L2 is `SPEED CYCLE`, they stop when `HOTKEYS` is off, and you can bind them to anything, including GBA buttons. Hotkeys get first go at them, then the game. The one exception is the companion's `SETTINGS`, where they step through its groups (see [Companion](companion.md)).

## The BACK button

`BACK` does two different things depending on how long you press it:

- **A tap** is the companion's back. It closes whatever is open on the companion (a pick-list, a Pokémon's summary, a sub-page of `SETTINGS`) and steps back from there. With nothing left to close it does nothing, so you can't leave a game by accident. If you closed the companion with `CLOSE COMPANION`, a tap brings it back.
- **A hold** leaves the game and returns to the library (or to the frontend that launched it).

This works from either screen. On a device with one screen, a tap also slides the companion panel in and out; see [Devices](devices.md).
