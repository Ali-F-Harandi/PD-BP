---
title: Linux, Steam Deck and handhelds (beta)
summary: Download, install and play the PokeDaisy Linux beta on a Steam Deck, a Linux desktop, TrimUI and PortMaster handhelds, or as libretro cores in your own frontend.
section: start
order: 90
keywords: [linux, steam deck, steamos, game mode, desktop mode, desktop, handheld, trimui, brick, smart pro, crossmix, nextui, nxredux, portmaster, rocknix, knulli, muos, gkd, retroarch, libretro, core, cores, aarch64, arm, x86_64, beta, install, download, zip, hotkeys, host menu, sdl, fullscreen, f11, window]
---

PokeDaisy for Linux plays your Game Boy, Game Boy Color and Game Boy Advance games with the same companion, HUD,
quick menu and `EXPAND` as the libretro cores, on a Steam Deck, a Linux desktop and Linux handhelds. It reads your
own ROMs and saves; it never comes with games.

New to it? [Install on Linux, Steam Deck and handhelds](linux-install.md) takes you through the download and
install step by step, in every language the app has.

> [!WARNING]
> This is a beta. The Android app stays the full PokeDaisy, and some devices below haven't been tried yet. If
> something goes wrong, [report it](https://pokedaisy.com/feedback/#bug) and say which file
> and which device you used.

## Which file to download

Every release has these files. Pick the one for your device.

| Your device | Download |
| --- | --- |
| Steam Deck, or a Linux PC (x86_64) | `pokedaisy-linux-x86_64.zip` |
| A TrimUI handheld, as an app | `pokedaisy-linux-aarch64.zip` |
| A handheld with PortMaster (ROCKNIX, Knulli, muOS and others) | `pokedaisy-portmaster-aarch64.zip` |
| A TrimUI Brick running NXRedux | `PokeDaisy-NXRedux.zip` |
| Your own frontend or RetroArch, on a PC | `pokedaisy-libretro-x86_64.zip` |
| Your own frontend or RetroArch, on an ARM handheld | `pokedaisy-libretro-aarch64.zip` |

The first three are the PokeDaisy program with its cores beside it. The last three are the cores alone, for a
frontend that loads libretro cores.

## Steam Deck and Linux PCs

`pokedaisy-linux-x86_64.zip` runs on SteamOS and on Linux PCs with glibc 2.35 or newer and SDL2 (SteamOS and most
desktops have both). Inside its `pokedaisy-linux-x86_64` folder are the program (`pokedaisy-linux`), the GBA core
(`pokedaisy_gba_libretro.so`), the Game Boy core (`pokedaisy_gbc_libretro.so`), the DS core (`pokedaisy_ds_libretro.so`)
and their licenses. GameCube games need one more core that you add yourself: see [GameCube games](#gamecube-games).

1. Extract the zip somewhere in your home folder. On a Steam Deck, do this in Desktop Mode, for example into a
   `PokeDaisy` folder in your home folder.
2. Put your games in the `roms` folder inside `pokedaisy-linux-x86_64` (it appears after the first start, or make it
   yourself).
3. Start it from a terminal in that folder with `./pokedaisy-linux --data .` (no game named: you get the game list).

The `--data` folder is where PokeDaisy keeps `roms`, `saves`, `states` and its settings. Without `--data` it uses
the folder you started it from, so a shortcut should always pass it.

### Game Mode

In Desktop Mode, open Steam and choose Games > Add a Non-Steam Game to My Library, browse to `pokedaisy-linux` and
add it. Steam starts it in its own folder, so no launch options are needed. In Game Mode PokeDaisy fills the whole
screen by itself, and the Deck's controls, touch screen and sound work as they do anywhere else. Steam's on-screen
keyboard shouldn't open at launch; if it does, you're on an older build, so download the newest one.

## Linux handhelds

`pokedaisy-linux-aarch64.zip` is the program as a TrimUI app, built for firmwares like CrossMix or NextUI, but it
should run other places too. Its `pokedaisy-linux-aarch64` folder holds the program, all its cores, `launch.sh` (what
the firmware runs), `config.json` and `icon.png` (the menu entry's name and icon). On CrossMix, copy the folder
into the SD card's `Apps` folder. Its folder carries two DS cores. DS games open on DSperate to start with, the fast
one, which can't draw past the DS's screens: there `EXPAND` fills the screen with the game, a soft glow of its own
edge colours either side rather than more of the map. The other is melonDS, which draws the map past the screen's
edges, and on a handheld it runs much slower: `DS CORE` in the menu (below) picks it. The x86_64 build's DS core is
melonDS.

On [plorpOS](https://github.com/thwonp/plorpos) and on [spruceOS](https://github.com/spruceUI/spruceOS) nightly,
the Game Boy Advance, Game Boy and Game Boy Color cores come installed already, so there you don't need these files:
pick PokeDaisy as the core for your game.

The app keeps everything in its own folder: put your games in its `roms` folder. It runs fullscreen, and on
CrossMix it raises the CPU's lowest speed while you play and puts it back when you quit.

> [!NOTE]
> The program itself hasn't run as a standalone app yet (its cores have). Expect rough edges, and tell us how it goes.

## PortMaster build

`pokedaisy-portmaster-aarch64.zip` is an unpublished PortMaster port: `PokeDaisy.sh` beside a `pokedaisy` folder.
Copy both into your firmware's `ports` folder, then start PokeDaisy from the Ports list. It has been tried on a
GKD 350H running ROCKNIX.

- **Your games:** the game list shows `ports/pokedaisy/roms` and the Pokemon games in the firmware's own `gba`, `gb`,
  `gbc`, `nds`, `Game Boy Advance`, `Game Boy Color`, `Game Boy` and `Nintendo DS` folders, wherever they exist next
  to `ports`. Your other games in those folders stay out of it, and so do the Pokemon spin-offs (Pinball, the card
  games, Puzzle Challenge, Mystery Dungeon).
- **The menu:** press the Menu or Guide button. SELECT and START together quit the port, as in any PortMaster game.
- PortMaster tells PokeDaisy your device's buttons, so they work without setup.

## TrimUI Brick with NXRedux

`PokeDaisy-NXRedux.zip` puts all three cores behind one PokeDaisy collection on a Brick running NXRedux. Extract it
at the root of your SD card. Put your games (`.gb`, `.gbc`, `.gba` and `.nds`, not zipped) in
`Roms/PokeDaisy (PDAI)`; the launcher lives in `Emus/tg5040/PDAI.pak`. GBA games run on the GBA core, Game Boy and
Game Boy Color games on the Game Boy core, and DS games on the DS core. NXRedux keeps your saves, save states,
fast-forward, shaders and resume, from its own menu. Use a different file name for every game, because NXRedux
names saves by the file name alone.

### NXRedux collection and Platinum

In Platinum, L2 opens the companion, L3 opens the quick menu, and holding L2 opens it too. Set `SETTINGS` >
`DS LAYOUT` to `ONE SCREEN` to play on the whole screen, with the touch screen and menus floating in when the game
wants them. R2 switches to the bottom or top screen by hand. Hold SELECT and press Y to show or hide a floating
touch screen in `ONE SCREEN` or `PICTURE IN PICTURE`. SELECT + D-pad moves the stylus and SELECT + A taps.

The DS companion reads Platinum (the US carts, both revisions, and Europe's), the US HeartGold, SoulSilver, Black, White, Black 2 and White 2,
and the German HeartGold, SoulSilver, Black, White, Black 2 and White 2. In a German game its own names stay English. DS ROM hacks (Boundless Black 2, Origin HeartGold and the others the Android app reads) play
without the companion here for now, and so do Diamond and Pearl.

In a DS game's DEX entry, Left and Right step to the previous and next entry you have seen, going round at either
end.

Turn on `BATTLE STRIP` in the companion settings to choose battle commands with the D-pad. A selects a command or
move, and B goes back from the move list. The move cards show the game's current and maximum PP. The bag and party
open in the game's own floating panels. Doubles use the native battle controls.

## Cores for your own frontend

`pokedaisy-libretro-x86_64.zip` and `pokedaisy-libretro-aarch64.zip` hold the three cores, their licenses and
`SOURCE.txt` (where the code comes from), in a folder named after the zip:

| Core | Plays | Runs on |
| --- | --- | --- |
| `pokedaisy_gba_libretro.so` | Game Boy Advance | armGBA |
| `pokedaisy_gbc_libretro.so` | Game Boy, Game Boy Color and Game Boy Advance | mGBA |
| `pokedaisy_ds_libretro.so` | Nintendo DS | melonDS on x86_64 (the app's engine); DSperate on aarch64 |
| `dolphin_libretro.so` | GameCube and Wii | Dolphin, with its `dolphin-emu` folder (x86_64 program package) |

The x86_64 program package also holds `dolphin_libretro.so` and its `dolphin-emu` folder; the cores-only zip and the
aarch64 package do not. The aarch64 program and PortMaster packages carry `pokedaisy_ds_melonds_libretro.so` too, the
second DS core (`DS CORE` in a DS game's menu picks it); the cores-only zips keep one DS core each. The ARM cores load on glibc 2.33 and newer, which takes in the TrimUI Brick; the PC cores need glibc 2.35. In
RetroArch, copy a core into RetroArch's cores folder and load it with your game: it shows up as PokeDaisy (the DS
core as PokeDaisy DS). Keep the licenses with the cores if you pass them on.

The companion keeps its settings in your frontend's save folder: `pokedaisy/settings.ini` for the Game Boy and GBA
cores, `pokedaisy-ds/settings.ini` for the DS core.

### As a core inside a launcher

On plorpOS, PokeDaisy runs as a core of the launcher's own emulator. The save is the same file the mGBA core uses,
and the launcher owns save states, fast-forward, rewind, shaders and leaving the game. Pick PokeDaisy in the Core
row of a Game Boy shelf.

In this form the quick menu (L3) keeps PC, FLY, the keep-away spray, BIKE, WILD ENCOUNTERS and COMPANION (with TAKE
OFF in the English FireRed and Emerald), adds a HUD tile that puts the cursor on the HUD, and the game pauses while it
is open. X opens the companion. SETTINGS lists only what the core does itself: ASPECT (with ZOOM and AUTO ZOOM IN while it's on), HUD, QUICK MENU, FLY STYLE,
FLIGHT AREA and FLY ON (where there's TAKE OFF), three button rows, WILD ENCOUNTERS (where the quick menu has it),
AUTO-RUN and RUN INDOORS (where the game's field is read), DARK MODE, THEME, FONT TYPE, TAB BAR and RESET SETTINGS, which puts every companion setting back after you confirm. QUICK MENU BUTTON,
COMPANION BUTTON and HUD CURSOR BUTTON step through X, Y, L2, R2 and L3 (and NONE for the cursor) when you press A on
them, and a button another action already uses swaps over to it. L2 and R2 reach the core on every shelf (for other
Game Boy Advance cores the launcher still keeps them back).

In Polished Crystal 3.2.3 (the normal build) the core also has `EXPAND` and `ZOOM`, and the quick menu gets PC,
FLY, the keep-away spray, BIKE and WILD ENCOUNTERS, each done through the game's own menus. In a battle, X opens the
companion's BATTLE tab: a command or move you pick there plays out in the game.

In the companion's BAG, Left moves to the pocket tabs (the one you're on is outlined, and with an item's description
open the same press closes it first), Up and Down choose one and `A` opens it; Right or `B` goes back to the list.

### The picture in the launcher

The core sizes its picture to the screen so the game is always shown at a whole scale. On the Brick (1024x768)
`EXPAND` draws the game at 4x with the map rebuilt out to the screen's edges, and each `ZOOM` step shows one whole
scale further out (3x, 2x), so you see more of the map with the game smaller. `ORIGINAL` shows the game on its own.
The companion and the quick menu always use the 3x picture.

Auto zoom works as in the app: with a `ZOOM` step chosen, a sign or a conversation steps in to `1x`, and it steps
back out when the text closes. Battles, the START menu and every other menu screen step in too, and so do a game's
title screen and its name entry. Building interiors are the overworld, so nothing steps in there. Each kind of screen
has its own row (see ASPECT and ZOOM below), so you can stay zoomed out through any of them.

Fast-forward rebuilds the map as normal play does, so the picture stays sharp out to the edges. When the device
can't keep up, a frame now and then shows the last picture again instead. After a state load, and all through
rewind, the map past the edges is there at once. Rewind keeps the aspect you chose, so your `ZOOM` step stays where
it was while you rewind.

### ASPECT and ZOOM

The companion's `SETTINGS` has the app's `SCREEN` rows: `ASPECT` (the app's `EXPAND` switch), `ZOOM` and `AUTO ZOOM
IN`.

`ASPECT` is `EXPAND` to start with: the picture is laid out for the window you have, so a wide window gets a wide view.
In a game the companion knows, the field is drawn out to the window's edges at the game's own pixels, with no black
bars around it, and the extra space shows the map either side of the route you are on. `ORIGINAL` shows the game's own
smaller picture, centred.

`ZOOM` steps the view out the way the app's `ZOOM` hotkey does: `1x`, then each whole scale the window and the core's
canvas allow (`1.3x`, `2x` on a 720p window). The game stays at its own pixels and the map reaches the edges at
every step, so a step shows more of the route around you with the game a little smaller. The HUD is drawn from its own
pixels at every step, not resampled with the picture, so it stays as sharp at `1x` as it is at `2x`. `AUTO ZOOM IN`
sits right under it, `ON` by default: battles, conversations, text boxes and menus ease back in to `1x`, and the
field eases back out to your step. Each game keeps its own, and a window too small for a step doesn't offer it.

On the GBA and Game Boy cores, `AUTO ZOOM IN` gives way to a row for each kind of screen: `TEXT / SIGNS`,
`FULL MENUS`, `BATTLES` and `TITLE / OTHER`. Each is `1x` (pull in to the closest EXPAND step), `KEEP ZOOM` (leave the view exactly where it
is) or `NO EXPAND` (the game's own screen with no map past its edges, like `ASPECT > ORIGINAL`, while the field goes
back to `EXPAND` and your step).

`KEEP ZOOM` and `NO EXPAND` look almost the same at `ZOOM 1x`: the game is the same size, with map margins instead of
bars. At `2x` the difference is wide: `KEEP ZOOM` leaves the screen at 2x, while `NO EXPAND` shows the game's own
picture. That's why `KEEP ZOOM` is only offered once a `ZOOM` step above `1x` is chosen; at `1x` the rows are `1x` and
`NO EXPAND`. Some games draw their START menu over the field, which makes it count as `TEXT / SIGNS`; a full-screen
party or bag screen counts as `FULL MENUS`, and so does a Game Boy game's title screen.

DS games get the same where the DS core is the app's own melonDS engine (Windows, x86_64 Linux, or a handheld set to
`MELONDS`): the screen sits in the middle of the window and the overworld is drawn out to the edges. Battles stay wide too. `ZOOM` steps the whole wide picture out by
`1.25x`, `1.5x` and `2x` there, so both screens, the HUD and the touch window keep their places. The HUD is drawn after
the picture is scaled to the window, so it stays as sharp at `1.25x` and `1.5x` as it is at `2x`. A text box or a sign
on the field eases back in while `AUTO ZOOM IN` is on, as in the app; battles and menu screens always do. When the game asks for
its touch screen, in a menu or in a battle's commands, bag or party, it floats over the wide picture in a framed window
like the app's `ONE SCREEN`: click or tap inside it to use it, and the game keeps running behind it. Outside a battle the
window is centred and large. In a battle it is smaller and sits on the left, under the enemy's HP bar, so the
battlefield, both Pokemon and their bars stay in view. R2 still switches to the bottom screen by itself until pressed
again. Fullscreen, windowed and every size in between lay it out again.

The DS companion's `SETTINGS` carries the rows that used to be `N/A` on the desktop builds. `SHADERS` draws the
game's picture through `FILTER` (`LCD`, `LCD PAPER`, `SCANLINES` and `CRT`), `GRID` and `GBA COLORS` at the window's
own pixels, so a grid line is one screen pixel and the `CRT` mask is real screen pixels; tap `FILTER` or `GRID` to step
through its looks, and `ON COMPANION` says whether the companion's own picture is filtered too. `SMOOTHING` stays off
the desktop: its shaders are the phone's. `DS RESOLUTION` puts the DS's 3D on the graphics card at `2x` to `8x` the
DS's resolution, so the game is drawn sharper at the size it is shown; `ORIGINAL` puts it back. The row says `N/A`
where the graphics card cannot run it. `LOOK AROUND`, with `EXPAND`, moves the view: the right stick pans the wide
picture within the map drawn past the screen's edge, and a drag with the right mouse button does the same with a
keyboard and mouse. `COMPANION VIEW` picks `WINDOW`, the companion filling the window as the GB / GBA
companion does, or `SIDE PANEL`, the game on the left and the companion docked on the right. `ACHIEVEMENT POPUPS` and
`PROGRESS POPUPS` are the RetroAchievements page's own switches: the first turns the unlock, game-complete, leaderboard and
connection notices off, and the second the counting achievements' progress notices. The host keeps both in `ra.ini`, so
they outlast the game; achievements still unlock and count with them off.

`GAME SPEED` runs a DS game at `0.25x`, `0.5x`, `1x`, `1.5x`, `2x`, `3x` or `4x` and saves the pace. Above `1x` the game
runs more than one frame a turn; below it, frames repeat with their sound, so the picture and the audio slow together.
`SPEED OPTIONS` opens a page with `FF SPEED`, `GAME SPEED` and `FF MODE`; `SMART` runs fast-forward at `1x` while the
game waits for you, and `NORMAL` keeps it at the chosen rate. `AUDIO EFFECTS` turns the companion's own sounds on or
off, and `CLICK SOUND` adds a short click to its buttons. `LOW HP BEEP` beeps while a battle runs and a party member is
in the red. `BOSS RETRY` keeps the state a trainer battle starts from and loads it back if your party is wiped out.
On the desktop builds, `LAST BALL` warns when a battle starts with one ball left, and `ITEM POPUPS` says what the bag
just gained.

`DISPLAY OPTIONS` opens a page with `STATUS BAR`, `SHADERS`, `OVERLAY`, `LIGHT COMPANION` and `DS RESOLUTION`.
`OVERLAY` draws a `DAISY` or `PIXEL` frame around the game's picture. `LIGHT COMPANION` redraws the companion every
other frame so its buttons stay quick on a slower machine. `FONT` picks the pixel font's normal or small size, and
`POKéMON PICTURES` shows or hides the party and Pokédex icons in the companion. `SWAP SCREENS` trades the top and
touch screens, `SINGLE SCREEN` shows one screen only, and `DS TOUCH SCREEN` stretches the touch screen over the whole
picture while it is peeked. `FOE IVS` adds the foe's IVs to its `FOE DETAILS` page, `BATTLE FOCUS` opens battle info when a battle
starts, and `JUMP TO BATTLE` takes the companion to `BATTLE` when a battle starts. The `TWEAKS` page on the desktop
DS core holds `JUMP TO BATTLE`; its `TAB ANIMATIONS` stays `N/A`. `GAME BUTTONS` and `HOTKEYS` show `IN MENU`; they
change in the host's own menu. `ONE-TAP MOVES`, `HIDE BATTLE MENU`, `COMPANION LOOK`, `CHALLENGE ICONS` and
`TOUCH CONTROLS` stay `N/A` on the desktop cores, `STYLUS SPEED` is `N/A` where the host has no pen cursor (Windows),
and `BATTLE BUTTONS` is `N/A` on the melonDS core, which has no battle strip.

On the aarch64 builds the DS core is DSperate unless you set `DS CORE` to `MELONDS`, and DSperate has no wide
renderer: it draws only what the DS's own registers ask for, so there is no map to carry past the screens. `EXPAND`
still shapes the picture for the screen you have, and the game fills it. At the DS's own 4:3 that is the DS's own
picture, as `ORIGINAL` shows it; on a wide screen it takes the screen's shape, the game in the middle at its own
pixels and the room either side a glow spread from the game's own edges, dimming towards the screen's edge, so no
black bars are left. There is no `ZOOM` or `AUTO ZOOM IN` row with it, unlike with melonDS: both step the picture out
so more of the map shows in the room, and DSperate has no map to put there, so a step could only make the game
smaller. `EXPAND` alone keeps the game as large as the screen allows. The quick menu fills the same picture, so
opening it doesn't shrink a wide game back to a box. Set `DS CORE` to `MELONDS` and the handheld draws the wide
picture the desktop core draws, `ZOOM` and `AUTO ZOOM IN` included, at a much lower frame rate. A frontend that
doesn't say what screen it draws on, RetroArch included, keeps the DS's own picture.

Resizing the window, maximising it or going fullscreen lays the picture out again for the new size, so a 16:9 screen
gets the wide view rather than the bars the old window would have, and so does a window stretched across three 1080p
screens (16:3), its overworld drawn out to both sides. The picture is shown at a whole scale where one fits, so its
pixels stay sharp, and fills the window when one doesn't.

On a Windows PC or a Linux desktop (and the Steam Deck's Desktop Mode), press `F11` or `Alt` + `Enter` to go fullscreen
and back, or use `FULLSCREEN` in the `SCREEN` group of the companion's `SETTINGS` or the game list's. The window opens as
big as your screen comfortably allows the first time, and after that at the size and place you left it, maximised if it
was. In Game Mode and on handhelds the program always fills the screen, so the row isn't there.

### LOOK and FONT TYPE

The companion's `SETTINGS` has a `LOOK` group, as in the app: `DARK MODE`, `THEME` (the same ones as the game list's)
and `FONT TYPE`, which picks the companion's letters: `PIXEL SMALL`, the app's smaller pixel font, to start with, or
`PIXEL` for the larger one the desktop version used before. The HUD and the quick menu keep their own.

## Adding games

The program's game list shows the `.gb`, `.gbc`, `.gba` and `.nds` files in the `roms` folder of its data folder (and, on
PortMaster, the firmware's folders above). On the x86_64 build it also shows GameCube discs (`.iso`, `.gcm`, `.ciso`,
`.rvz`, `.gcz` and `.wbfs`). A `.zip` with a game inside is listed too and stays zipped: PokeDaisy unpacks a
copy into the data folder's `unzipped` folder when you play it and keeps only the last one (the first time, a big game
takes a moment, and the list says so). Its save goes by the name of the game inside, as in RetroArch and the Android app:
`My Pack.zip` holding `My Game.gba` saves as `My Game.gba.sav`, and reads a `My Game.sav` you already have. A save under
the zip's own name (`My Pack.sav`) is used when there's none under the game's. A game that's there both loose and zipped
is listed once. `.7z` files have to be unpacked first.

## The game list

The game list is the app's library: `GAMES`, `TOOLS` and `SETTINGS` down the left, your games as covers (or a list)
beside them, and the views over them, each with how many games it holds: `ALL`, `FAVORITES`, `RECENT`, one per console
and `HACKS`.

| Button | What it does |
| --- | --- |
| D-pad | Moves through the games. Up from the top row reaches the views and the header's buttons, left reaches the rail. |
| A | Plays the game. |
| B | The game's menu: `PLAY`, `FAVORITE` or `UNFAVORITE`, `CHEATS`, `IMPORT SAVE`, `INFO` (the file, its folder and size, the console, its SHA-1 and where its save is) and `HIDE`, which takes it off the list until `SETTINGS` > `HIDDEN GAMES` puts every hidden game back. On a Linux desktop it also has `ADD TO DESKTOP`, which puts the game in your desktop's app menu, with its cover as the icon: picking it there starts PokeDaisy straight into the game. Steam's "Add a Non-Steam Game" lists it too, so on a Steam Deck you can add it to Steam from desktop mode. |
| Y | `SETTINGS`. |
| X | Switches between covers and a list. |
| L, R | The previous or next view. |
| START, or START and SELECT together, or Menu / Guide | Closes PokeDaisy (it asks first). |

With a mouse, a click plays a game, a right click opens its menu, and the wheel scrolls the list.

The header's magnifier (or A on it) opens `SEARCH`: type and the list keeps only the games whose name has those
letters. Enter or a click elsewhere leaves the field with the list still filtered, Escape clears it. On a Steam Deck in
Game Mode, Steam's keyboard comes up to type with, and B closes the field.
The game list speaks the language you pick in the companion's `SETTINGS` > `LANGUAGE`, as the companion does.

The header's first button opens `SORT BY`: `NAME`, `LAST PLAYED` or `DATE ADDED`; favorites always come first. A game
that turned up in the last day carries a green `NEW` tag (the games already there the first time aren't tagged). The
button beside it switches between covers and a list.

`IMPORT SAVE` puts another emulator's save into the game: pick a `.sav`, `.dsv` or `.srm` file. If the game already has a save, it asks first and keeps the old one in `saves/pokedaisy-backups`; the imported file becomes the game's own save, ready the next time you play it.

The game's menu opens `CHEATS`, the app's own file for the game: `saves/pokedaisy/cheats/<ROM CRC32>.cheats`. `ALL CHEATS` is the master switch and each row under it is one code, `ON` or `OFF`: `A` flips it, `X` edits its name and code, `Y` adds a new one, `SELECT` removes the picked one and `B` closes the page. `TAB` switches between the name and the code while adding or editing, `ENTER` saves it.

A limited-time theme is announced once each season: when its dates come round, the library opens a small `... IS HERE` card with `WEAR IT` and `NOT NOW`, and the choice is remembered in the library's own settings. If you say yes, it remembers the year-round theme you had on, and puts it back once the season's window closes.
`SETTINGS` holds `DARK MODE`, `THEME` and `ASPECT` (shared with the companion in your games) and the program's own
`FULLSCREEN`, `LCD FILTER`, `FF SPEED`, `REWIND`, `SHARED SAVES`, `A/B BUTTONS`, `KEYBOARD`, `ROMS FOLDER`, `SAVES FOLDER` and
`WEB COMPANION`. `FULLSCREEN` fills the screen; pressing `F11` does the same at any time, in the game list or in a
game, and pressing it again goes back to the window at the size it had.
`ROMS FOLDER` and `SAVES FOLDER` open a folder browser: `USE THIS FOLDER` keeps the folder you are in, `DEFAULT`
returns to the data folder's `roms` or `saves`, and `..` goes up a folder. In `CONTROLS`, `BUTTON COLORS` paints the button
legend: `RED A` (red A, green B, blue X, yellow Y) or `GREEN A` (green A, red B, blue X, yellow Y). At the bottom,
`VERSION` says which version you have and `LICENSES` shows the open source licences of PokeDaisy and everything it's
built from (L and R jump from one licence to the next; on Linux and Windows they're also in the `licenses`
folder beside the program). `TOOLS` opens the
save editor and the save trader for GBA saves; `PATCH A ROM` asks first for a `.bps` file, then for the ROM it goes on,
then for the folder to put the patched copy in (it is named after the patch, and an existing file gets a number);
`COLLECTION` lists every Pokémon in your GBA, Gen 4 and Gen 5 saves; and `LINK PLAY` picks two to four GBA games,
writes a link file and starts them together. Player 2 has `WASD`, `K` / `L`, `U` / `I` and `O` / `P`; player 3 the
numpad (`8`, `5`, `4`, `6`, `0` for A, `.` for B, Enter and `+`); player 4 `T`, `G`, `H` and `J`,
`B` for A, `N` for B, `,` and `.`, and `[` and `]`.

`PAL PARK` moves six Pokémon from a GBA save's boxes into a Gen 4 game's PC, and `POKé TRANSFER` moves six from a
Gen 4 save into a Gen 5 game's PC. Pick the game the Pokémon come from, tick six in its boxes, then pick the game they
go to and press `A`. The DS game needs its National Dex and six free places in its boxes, and they count as caught in
its Pokédex, as the real Pal Park and Poké Transfer make them. Both saves are backed up
before they change, as the save editor's are. The DS games' saves are the `.sav` files beside the `.nds` games in
`saves`; the Gen 4 game's held items go back into its bag when its Pokémon leave for Gen 5.

`SEND A BUG REPORT` sends us the log of your last sessions, and after a crash
the game list asks about it by itself: see [Bug reports](troubleshooting.md#on-steam-deck-linux-and-windows).

**Covers.** A game shows the box art your firmware's scraper saved for it (EmulationStation's `images` folder beside the
games), and your favorites and last played games from that list come along too. A game without one gets its console's
picture until a cover is found. For the hacks, PokeDaisy can fetch covers from SteamGridDB, as the app does: put your
own SteamGridDB API key (from its Preferences, API) in a file named `steamgriddb-key.txt` in the data folder
(`ports/pokedaisy` on PortMaster). Each game is looked up once, and its cover is kept in the `covers` folder there;
when SteamGridDB can't be reached (no Wi-Fi), it tries again the next time you start PokeDaisy.
Delete a file in `covers` to have that game looked up again.

**Filling the screen.** Games start on `EXPAND`, the picture rebuilt out to the screen's edges. `ASPECT` in `SETTINGS`
(or the companion's) switches back to `ORIGINAL`.

## GameCube games

On the x86_64 build, GameCube games play through Dolphin's libretro core, which isn't in the download: add it yourself.
Put `dolphin_libretro.so` next to `pokedaisy-linux`, and Dolphin's `Sys` folder from the same Dolphin build in a
`dolphin-emu` folder next to it (`dolphin-emu/Sys`). If you build PokeDaisy from its source, `linux/fetch-dolphin.sh`
downloads the build it was tried with and checks it. Then put the disc image (`.iso`, `.gcm`, `.ciso`, `.rvz`,
`.gcz` or `.wbfs`) in the `roms` folder and pick it from the list. They need a graphics card whose driver supports
OpenGL 3.3, and they are heavier than the handheld games: a slower PC may not keep up.

The companion does not read GameCube games yet. `PARTY`, `BAG`, `MAP` and the other tabs have nothing to show for them,
and `EXPAND` and the `HUD` stay off: the game draws its own picture.

While a GameCube game runs, `START+SELECT` opens the menu. `L3` opens a quick menu over the game for `FAST FORWARD`
on and off, `SAVE STATE` and `LOAD STATE`. Move with the D-pad or the left stick, press `A` to use the highlighted
one, and `B` or `L3` to close it. `DOLPHIN CORE` sets `ASPECT` to `16:9`, the default, or `4:3`. `16:9` widens the
3D view to fill a widescreen; the game's menus and text keep their 4:3 shape and are stretched across it. With `4:3`
the game keeps its own shape and a widescreen window shows bars at the sides. `RESOLUTION` sets how finely the game is
drawn: `1x` is the console's own, `2x` is the default, and `3x` is the sharpest and the hardest on the PC. A new
resolution is used the next time the game starts.

A GameCube game saves on Dolphin's memory card, inside the `saves` folder, under `User/GC`. Save states work as they do
for the other games. To use a memory card from another Dolphin setup, copy its card file there under the same name.

## RetroAchievements

The x86_64 and aarch64 programs have RetroAchievements, as the app and the Windows build do. The game list's `RETRO`
page signs in, shows the current game's set and its progress, and turns `ACHIEVEMENT POPUPS` and `PROGRESS POPUPS` on
and off. The DS companion's `SETTINGS` has the same two rows, and the host keeps both in `ra.ini`. They are
softcore: save states and rewind are allowed. The password is not stored; the login token is kept in `ra.ini` in the
data folder. The program reaches the site through the `curl` program, the same one it uses for SteamGridDB covers, so
install `curl` if your distribution does not have it. `POCKET_RA_LOG=1` writes the server calls to the log.

## Use the companion in a browser

You can show the companion in a browser on a phone or tablet, and tap it there. Turn on `WEB COMPANION` in `SETTINGS`
(or in the game menu) and open the address it shows, such as `http://192.168.1.20:8422/k7mq3xpd/`, on a device on the
same network. Type all of it: the letters at the end are a code that's new each time you turn `WEB COMPANION` on, and
the page doesn't open without it. The page shows the companion in the middle while a game runs, whether or not it is
open on the PC, with the game's controls around it. Taps work the companion without touching the game, and dragging a
list up or down scrolls it. `L` and `R` sit at the top corners, `FF`, `MENU` and `ZOOM` above the companion, a D-pad on
the left and `X`, `Y`, `A` and `B` on the right. `SELECT` and `START` sit below the companion. `FF` turns fast-forward
on and off, `MENU` opens the quick menu, and `ZOOM` moves to the next `EXPAND` step and back. Press and hold a button to
hold it in the game. While `FF` is on, the page keeps the last companion picture until you turn it off; the controls
still work. DS games show the companion too, for the games the DS core reads (Platinum, HeartGold and SoulSilver, Black
and White and their sequels). Anyone you give the whole address to can use it, so turn `WEB COMPANION` off when you are
done. On a distribution with a firewall, allow the program on the local network. On a phone or tablet you can add the
page to its home screen and open it from there. If the page is blank, start a game.

## Moving a save you already have

The program keeps a game's save in its data folder's `saves` folder, named after the ROM without its extension plus
`.sav`, the way the Android app and other emulators name it: for `FireRed.gba` that's `saves/FireRed.sav`, so one save
file works on all of them with no rename. If another ROM beside it has the same name (`FireRed.gb` next to
`FireRed.gba`), each keeps its whole file name instead, as in `saves/FireRed.gba.sav`, since a shared save could be
either game's. A save an older version made under the whole file name (`saves/FireRed.gba.sav`) is still used; if both
are there, the one written last wins. It's the game's own battery save, so a save from another emulator works, a
RetroArch `.srm` included once it ends in `.sav`. Keep a copy of your old save somewhere else first.

To play one save in both RetroArch and PokeDaisy on PortMaster, turn on `SHARED SAVES` in the game list's `SETTINGS`. A
game in the firmware's folders then uses RetroArch's save, and a DS game the one beside it. Gold, Silver and Crystal share
their clock too once RetroArch has played them with Gambatte or mGBA. A game with a save in PokeDaisy's `saves` folder
keeps that one until you move it out, and playing with the row off makes one. The row is there when PokeDaisy finds
RetroArch's settings and save folder, and only if RetroArch doesn't compress saves or sort them by core.

If a shared save can't be used (RetroArch compressed it, or another ROM beside the game has the same name), the game
doesn't open. Change that, or turn `SHARED SAVES` off.

When RetroArch keeps every console's saves in one folder, two games of different consoles with the same name
(`My Game.gb` in the Game Boy folder, `My Game.gba` in the GBA one) would both use `My Game.srm`, so neither shares: each
keeps its save in PokeDaisy's `saves` folder. A save in RetroArch's folder that's too big for the game (another console's)
is left alone the same way.

Don't have the same game open in both, and don't load an older save state after playing in the other: its save comes back
with the next save you make.

Before a game opens, PokeDaisy backs its save up into `saves/pokedaisy-backups` and keeps the newest 10 copies.
Save states are in `states` and belong to the core that made them: a GBA state from another emulator, or from the
other core, won't load.

## Controls

The program uses your controller's layout: the button on the right acts as the game's A and the one at the bottom
as B, as on a Nintendo controller. On ROCKNIX the buttons follow their labels instead, so the button marked A is A,
as long as the firmware's controller layout is Nintendo (its default). If that feels backwards on your device, set
`A/B BUTTONS` to `SWAPPED` in `SETTINGS`. If you set `A/B BUTTONS` to `SWAPPED` on ROCKNIX with an earlier version to
get A on the button marked A, set it back to `NORMAL`. Controllers can be plugged in or pulled out while you play.

On a keyboard: arrows move, Z is A, X is B, Enter is START, Backspace is SELECT, Q and E are L and R, Tab is X and F
is Y. Hold Space to fast forward and R to rewind, F2 saves a state, F4 loads it, and Escape opens the menu. Every one
of those keys can be changed in the menu's `KEYBOARD` page, or in the game list's `SETTINGS` > `KEYBOARD` before you start a game. For a handheld with only buttons, `CONTROLLER` gives each action a controller button instead; it sits under `KEYBOARD` in both places. A mouse or a touch screen reaches the companion and the HUD:
clicking a tab, the gear, a row or a button presses it, as `ENTER` on it would, and the wheel scrolls the list under the pointer in `BAG`, `DEX`, `GUIDE`, `SETTINGS` and the companion's other lists. You can also click a list's scroll bar and drag it, in the main window with the companion open and on the web companion.

The companion and the quick menu work as in the cores everywhere: X opens the [companion](companion.md), L3 opens the
quick menu over the game (PC, FLY, the keep-away spray, BIKE, WILD ENCOUNTERS, COMPANION), and both buttons can be
changed in the companion's `SETTINGS`. On a screen tall enough (about 550 pixels or more), the companion opens as a
window in the middle of the screen, over the game, which stays as big as it was and dimmed behind it, like the app's
companion window on one screen. The game keeps running under it (on Linux a DS game waits). Click the dimmed game
beside the window to close it. On a smaller screen the companion fills the screen, as before. When the quick menu has
more actions than fit round its circle with their names, it shows their pictures alone, with the name of the one
you're on in the middle. In the English FireRed and Emerald the quick menu also has `TAKE OFF`, to
[fly over the map](map.md#flying-over-the-map) on your Pokémon's bird (the companion's `MAP` has a `TAKE OFF` button
too). There `FLY` flies you over the map to the town you pick, unless `FLY STYLE` in the companion's `SETTINGS` is
`CLASSIC`, the game's own way. `FLY ON` swaps the bird for an air balloon, a helicopter or a zeppelin. `FLIGHT AREA`
keeps the flight to [places you've already been](map.md#where-you-can-fly) (`VISITED`, the default) or lets it go
`ANYWHERE`. The list of places is kept for each save, in `saves/pokedaisy/flight-area`. In the English FireRed,
LeafGreen, Ruby, Sapphire and Emerald the quick menu has [`FLASH`](controls.md#the-quick-menu) too, to light up a dark
cave once a Pokémon in your party knows the move; it's greyed out where it isn't dark. The
[HUD](hud.md) shows your party and a small map over the overworld (or, with `LAYOUT` on [`WINGS`](hud.md#on-linux-and-in-other-launchers), fills the black bars beside the game), and [EXPAND](screen.md#expand-more-of-the-map)
is `ASPECT` in the companion's `SETTINGS`, with `ZOOM` for even more of the map. The quick menu's tiles follow your HUD look, in two shades with an orange outline on the
one you're on, and the HUD's panels have a battle-style shadow, with an HP bar and room for a status tag on each
party Pokémon. With `EXPAND` on, the HUD's `SIZE` has three steps in PokeDaisy for Linux and Windows. With `EXPAND`
off, and in RetroArch or another frontend, `SMALL` and `NORMAL` are the same size, as the HUD is then drawn into the
game's own pixels.

The companion's `SETTINGS` is the app's page, with its group tabs down the side: `GAME`, `FF / SPEED`, `SOUND`,
`GAMEPLAY`, `SCREENS`, `LOOK`, `COMPANION`, `CONTROLS` and `APP`. `FF` turns the program's fast-forward on or off (as
the quick menu's tile does), `FF SPEED` sets its rate, `GAME VOLUME` and `MUTE GAME` its sound, and `REWIND` its rewind
buffer, so they do the same as the menu's rows and keep their values in `host.ini`. `COMPANION` has `BATTLE INFO`,
`BATTLE HINTS`, `BATTLE VIEW` (`BUTTONS`, `INFO` or `SUGGESTIONS`), `ONE-TAP MOVES`, `LAST BALL`, `BATTLE STYLE`,
`FOE IVS`, `TAB BAR`, `ACHIEVEMENT POPUPS` and `PROGRESS POPUPS`; `CONTROLS` has the quick menu's style, the buttons that
open the quick menu, the companion and the HUD's cursor; `APP` has `RESUME GAMES` and, in a core, `RESET SETTINGS` at the
top, then `VERSION` (this build's own), `TIPS`, `LANGUAGE`, `DISCORD`, `SEND A BUG REPORT` and `HELP`. `RESET SETTINGS` puts every companion setting
back after you confirm. `RESUME GAMES` saves a state when you leave a game and picks that game up there when you open it
again.
`TIPS` shows one short tip a few seconds after a game starts, a different one each time. `DISCORD`, `SEND A BUG REPORT`
and `HELP` open the server, the feedback page and this manual in your browser. A core that runs inside a launcher which
owns fast-forward, rewind and sound shows the same groups. The rows the desktop DS core cannot carry out stay `N/A`
instead of disappearing: `CHALLENGE ICONS`, `COMPANION LOOK`, `TOUCH CONTROLS`, `HIDE BATTLE MENU`, `TAB ANIMATIONS`,
and the ROM patches `NO HMS NEEDED`, `LEVEL CAP`, `TRADE EVOS`, `SHINY ODDS`, `FIELD POISON`, `CHEATS`, `FLY STYLE`
and `RUN INDOORS`. `RESUME GAMES`, `TIPS` and the three links say `N/A` too when that launcher does not offer them.

Click a group tab, or press Left to put the cursor on the tabs, Up and Down to pick one and A to open it: the list
jumps to that group's first setting. Right goes back to the rows.
The tab bar begins with a house chip: it opens `HOME`, the first tab, and closes any list or window over the companion.
`HOME` is the app's page: the six party slots (a tap opens that Pokémon's summary), the map (a tap opens `MAP` there),
the clock and battery, and a row of shortcuts to the tabs that start under `MORE`.
It takes one of the bar's five places; `BACK` from a page opened from `HOME` returns to it. The DS companion draws the same
`HOME` from its own save and map. In the
DS core, `SETTINGS`' groups are the same nine tabs down the left of the page; click one to jump to that group. The
DS rows sit in `SCREENS` and `COMPANION`, and the other groups keep the app's rows too: `GAME` shows the game, place
and money, `FF / SPEED` and `SOUND` set the host's fast-forward and volume (the same values as the menu's rows), and
rows the desktop core can't carry out say `N/A` instead of disappearing. On the Windows melonDS core, `STATUS BAR`
switches the strip over the game, `FPS / CPU` puts the frame rate and this app's CPU share in the game's top-right
corner, and `FF AUDIO` keeps the game's sound under fast-forward (`OFF` sends silence while fast-forward runs).

In a DS game the DS has every face and shoulder button, so L2 opens the companion and R2 switches the screens, and the
game starts on one screen. Where the DS core is melonDS (Windows, x86_64 Linux, or a handheld set to `MELONDS`):
[EXPAND](screen.md#expand-more-of-the-map) fills a wide window with the map past the screen's edges, as it does on
Android, and the companion opens over the running game: a tap of L2 opens it and closes it, and holding L2 for a
moment opens the quick menu (PC, FLY, the keep-away spray, WILD ENCOUNTERS, SAVE STATE, LOAD STATE, FF and the companion),
each through the game's
own menus. The companion keeps the game running, sound and all,
and reads the save live: `PARTY`, `BOXES` (with `WITHDRAW`, the full party's swap and `DEPOSIT`), the `POKéDEX`, the region map in the cartridge's own art, the bag, the guide, and its
`SETTINGS`, which keeps its own file in `saves/pokedaisy-ds`. `B` closes it, and `L` and `R` change tab. R2 shows the
touch screen by itself until pressed again. The HUD over a DS game works as it does over a GBA game: the party row,
the minimap, your Poké Balls, the keep-away spray's steps and the PC, BAG, WILD and COMPANION buttons, drawn over the
top screen and out of the way while the game shows text, a menu or a battle. `HUD` in its `SETTINGS` opens the same HUD
page as a GBA game's, with `LOOK`, `SIZE` (`SMALL`, `NORMAL` or `LARGE`) and which parts show. The quick menu's `HUD`
tile puts the cursor on it, and `HUD CURSOR BUTTON` gives it a button of its own: press it and the cursor goes to the
first part, the arrows move it, A opens that party slot's summary, the map, the bag, the guide or the game's PC, and B
puts the cursor away. The mouse works too: click a part of the HUD and it opens, click a quick menu tile to run it, and
click anywhere else on the quick menu to close it. In the companion, a click runs whatever it lands on, a tab, a row, a
button or the gear, as A does, a click on the map moves the selection to that spot, and the wheel moves the open list.
Its `SETTINGS` also has `WILD ENCOUNTERS`, `FLIGHT AREA` (`VISITED` or `ANYWHERE` for the quick menu's `FLY`, read from
this save) and `SHINY ALERT` (counts wild battles, says so and stops fast-forward when a shiny foe appears), and the
`BATTLE` tab's `BATTLE INFO`, `BATTLE HINTS`, `BATTLE VIEW`, `ONE-TAP MOVES`
and `BATTLE STYLE`. Where the DS core is melonDS, `DS CPU BOOST` and `EXP SHARE` join them; DSperate keeps
`AUTO BATTLES` and `BATTLE STRIP`, which the Windows melonDS core leaves out because its battles use the touch screen. On
Windows the mouse is the stylus, so `STYLUS SPEED` says `N/A`, and the battle tab has no touch controls there, so
`ONE-TAP MOVES` says `N/A` too. `MINIMAL HUD`, `AUTO-RUN` and `SCREEN BUTTON` all work there. `BATTLE BUTTONS` says
`N/A` on the Windows core for the same reason as `BATTLE STRIP`; `DS CORE` says which core is running, `DSPERATE` or
`MELONDS`.

## The menu

Press START and SELECT together (or the Guide or Menu button, or Escape) to open the menu over the game. The game
pauses while it's open. Click a row to use it, and the mouse wheel moves the highlight through the rows; both work on
the menu's pages too.

| Row | What it does |
| --- | --- |
| `RESUME` | Back to the game. |
| `SAVE STATE`, `LOAD STATE` | `SLOT 0` of the companion's ten save-state slots. `LOAD STATE` asks first. Game Boy Advance states made before this version don't load. |
| `SETTINGS` | Opens the companion's `SETTINGS`, at the program's own rows (below). |
| `HOTKEYS` | Buttons for fast-forward, rewind and states (below). |
| `KEYBOARD` | Which key does what (below). |
| `CONTROLLER` | Which controller button does what (below). |
| `DS CORE` | In a DS game, in a package that carries both: `DSPERATE` or `MELONDS`, the core the next DS game opens with. Each core keeps its own save states. |
| `REWIND` | `ON` keeps the last 20 seconds or so to rewind through. |
| `FF SPEED` | How fast fast-forward goes: `MAX`, or 2x to 8x. |
| `REWIND` | `ON` keeps the last 20 seconds or so to rewind through. |
| `LCD FILTER` | A screen texture like a handheld's. |
| `GAME VOLUME` | 20% to 100%, in steps of 20. |
| `MUTE GAME` | `ON` or `OFF`. |
| `FULLSCREEN` | `ON` or `OFF`. `F11` does the same at any time, in a game or in the game list; press it again to go back to the window. |
| `A/B BUTTONS` | `NORMAL` or `SWAPPED`, for devices whose A and B are the other way round. |
| `DOLPHIN CORE` | GameCube games only: the picture's aspect and its internal resolution. |
| `WEB COMPANION` | `ON` or `OFF`: the companion in a browser on your network ([below](#use-the-companion-in-a-browser)). |
| `QUIT` | Leave the game (`QUIT TO GAME LIST` when you picked it from the list). It asks first. |

Every setting is also in the companion's `SETTINGS`, in the same groups and order as on Android. The program's own
rows sit in those groups too: `FF SPEED` and `REWIND` under `FF / SPEED`, `LCD FILTER` under `SCREEN`, `GAME VOLUME` and
`MUTE GAME` under `SOUND`, `A/B BUTTONS`, `KEYBOARD` and `HOTKEYS` under `CONTROLS`, and `WEB COMPANION` under `APP`.

The companion's `STATES` tab shows all ten slots. It isn't in the tab bar at first: find it under `MORE`, left of
the gear, or put it on the bar with `TAB BAR` in the companion's SETTINGS. Each slot shows when it was saved, with a
picture of the moment for slots you save from the tab; `SAVE` under a slot saves the game into it, and `LOAD` goes back
to it; `UNDO SAVE` puts the slot's previous contents back, and `UNDO LOAD` returns the game to where it was before the
last load. The `SAVE STATE` and `LOAD STATE` rows and hotkeys always use `SLOT 0`.

### Hotkeys

Hotkeys are buttons of their own to start with: pick a `MODIFIER` and they work only while you hold it, so their
buttons stay the game's the rest of the time. `HOTKEYS` gives these a button each:

- `FAST FORWARD`: the game runs fast while you hold the button. R2 to start with.
- `REWIND`: the game runs backwards while you hold the button, with `REWIND` set to `ON`. L2 to start with.
- `SAVE STATE` and `LOAD STATE`: one press each, into and from `SLOT 0` of the companion's `STATES` tab. Off to start with.
- `MODIFIER`: off to start with. Press SELECT, START or another assignable button in that row to require holding it for
  every hotkey; press SELECT again to turn it off. A modifier button never reaches the game.

Pick a row, then press the button you want. B cancels and SELECT turns the hotkey off. L1, R1, L2, R2, X, Y, either
stick's click and back buttons can be hotkeys; A, B, START, SELECT and the D-pad stay the game's. A button that
another hotkey had moves over to the new one, and the `MODIFIER` can't be a hotkey's button too.

DS games keep hotkeys of their own, also SELECT + R2 and SELECT + L2 to start with. With the `MODIFIER` off they move
to R3 and L3, since R2 and L2 alone are the DS's screen and companion buttons. On a Steam Deck, the back buttons reach
PokeDaisy only when Steam passes them on.

### Keyboard

`KEYBOARD` lists every action with the key it uses, and you can give any of them another key. Pick a row, then press
the key you want. Escape or B cancels, and Backspace or SELECT turns that row off. A key another row had moves to the one you picked.
A and B always keep a key, so you can't lock yourself out: they can't be turned off, and giving another row the key A
or B uses is refused. To move one, pick the A or B row and press the new key; the row that had it gets A's or B's old
key in return. Your
keys are kept in `host.ini` in the data folder, so they stay as you set them.

The keys it starts with are the ones above: Z for A, X for B, Enter for START, Backspace for SELECT, the arrows for
the D-pad, Q and E for L1 and R1, Tab for X, F for Y, 1 and 2 for L2 and R2, Escape for MENU, Space for fast forward,
R for rewind, F2 for saving a state, F4 for loading it and F11 for fullscreen.

While you pick a key the game doesn't see it, so Escape doesn't open the menu again and Enter doesn't press START.

## For advanced users

The program reads a few settings from the environment:

- `POCKET_FULLSCREEN=1` fills the screen, as `F11` and the `FULLSCREEN` row do.
- `POCKET_WINDOW=1280x800` opens a window of that size, to try a handheld's screen on a PC.
- `POCKET_ROM_DIRS` adds folders to the game list, separated by colons.
- `POCKET_SAVE_DIRS` gives each of those folders a save folder for `SHARED SAVES`, in the same order, instead of looking
  in RetroArch's settings. Leave one empty to keep its saves in PokeDaisy.
- `POCKET_REWIND_MB` sets how much memory rewind may use (32 to start with).
- `POCKET_CORE_DIR` loads the cores from another folder.

To build it yourself, follow `linux/README.md` in the source repository.

## What isn't tested yet

- More devices
- PortMaster firmwares other than ROCKNIX
- DS games in the program on a TrimUI handheld
- GameCube games on Linux
