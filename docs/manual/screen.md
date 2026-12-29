---
title: Screen, aspect and shaders
summary: Change how the game sits on the top screen and how it looks, from widescreen EXPAND to LCD and CRT filters, frames, themes and dark mode.
section: player
order: 3
keywords: [customize, customise, personalize, wizard, walkthrough, make it yours, ds resolution, internal resolution, upscaling, hd, sharper 3d, jagged, lag, slow device, input delay, light companion, widescreen, fullscreen, 16:9, 3:2, ratio, bezel, border, frame, crt, lcd, scanlines, xbrz, scalefx, upscale, unlit, backlight, pixel transparency, night, appearance, framerate, fps, performance, graphics, look, theme, themes, colour scheme, color scheme, skin, holiday, seasonal, christmas, halloween, easter, lunar new year, valentine, cherry, rainbow, custom theme, my look, wallpaper, background picture, photo, own font, ttf, otf, text size, bigger text, theme editor, make a theme, create theme, export theme, share theme, import theme, theme pack, animated background, moving background, gif, live wallpaper, black bars, side bars, blurred bars, letterbox, pillarbox]
---

The top screen is wider than a GBA, so there's a choice to make about the space around the game. You can keep the GBA's own shape, stretch it, or let PokeDaisy draw more of the world into the gaps. On top of that you can run the picture through a filter, put a frame around it and give the app's windows a theme or a dark look.

Everything on this page is on both screens: the top screen's Settings (from the library) and the companion's `SETTINGS` tab. `ASPECT`, the zoom, `FPS / CPU` and `SPEED ON SCREEN` are in the `GAME SCREEN` group, with `STATUS BAR`, `SHADERS`, `OVERLAY` and `LIGHT COMPANION` on its `DISPLAY OPTIONS` page. The DS games' settings are in the `DS` group, and `CUSTOMIZE`, `VIEW`, `THEME`, `IN GAME`, `DARK MODE`, `FONT TYPE` and `FONT SIZE` in the `LOOK` group (with `MY LOOK` on the top screen and `COMPANION BACKGROUND` on the companion). A change made on the companion shows on the game straight away.

## Aspect: how the game fills the screen

`ASPECT` has three choices:

| Choice | What you get |
| --- | --- |
| `ORIGINAL` | The GBA's 3:2 picture, as big as it fits, with bars at the sides. This is the default. |
| `STRETCH` | The game stretched sideways to fill the screen. No bars, but everything looks a bit wider than it should. |
| `EXPAND` | The map drawn past the GBA's edges, so the whole screen is game with square pixels and nothing stretched. Only in the games that support it. |

On the top screen, `ASPECT` opens a preview: each choice is drawn as a little top screen, using your newest save state picture when there is one. Tap the one you want. On the companion it's a pick-list, and the game changes as soon as you pick.

![The ASPECT picker in Settings, showing ORIGINAL, STRETCH and EXPAND side by side as small pictures of the top screen](shots/settings-aspect.png "Pick by looking: each choice is drawn the way the top screen will show it")

## EXPAND: more of the map

On iPhone and iPad, use `SETTINGS` > `ASPECT` to pick `ORIGINAL`, `STRETCH` or `EXPAND`. Supported GB, GBC, GBA and DS games use the same expanded picture and camera as Android. Pick `ZOOM` in Settings or tap its touch button to see more of the map, turn `AUTO ZOOM IN` on or off, and use a controller’s right stick to look around when `LOOK AROUND` is on. Your zoom choice is kept for each game.

With `EXPAND` you see more of the route around you instead of black bars. The strips beside the game aren't stretched or made up: they're rebuilt every frame from the game's own map, tiles and characters, so people walk in from the edges, water moves and the lighting matches. On a phone held upright the extra map goes above and below the game instead.

In a 3DS game `EXPAND` works its own way: the game's 3D world is drawn wider to fill your screen (see
[EXPAND in 3DS games](3ds-games.md#expand-the-whole-screen)).

A few things worth knowing:

- **Battles are wide too.** The battle scenery carries on past the edges, and Pokémon, trainers and health boxes slide in from off screen. Some hacks only draw their battle scenes as wide as the screen; there the scene is mirrored out from its edges so it still flows on. The dark band behind the text and the battle menu runs right across.
- **People and Pokémon in SoulGold.** The Pokémon that roam its towns and routes stay in view past the edges (from version 1.2 on), and anyone who has wandered off walks back to their spot instead of jumping there.
- **Weather and caves work.** Fog, ash and rain reach the screen's edges, and a dark cave stays dark around your light.
- **Menus** like the bag, the Pokédex and the trainer card get plain black bars beside them, and the map comes back when you return to the field. Like them wide instead? Turn on `EXPAND MENUS`, under `EXPAND OPTIONS` in the `GAME SCREEN` group: the menu's own background carries on past the screen, which looks right in some menus and repeats oddly in others. On the Linux, Steam Deck, Windows and Switch versions the row is in the companion's `SETTINGS` under `ASPECT` while EXPAND is on, for the Game Boy and Game Boy Advance games. The title screen and the moments between screens glow softly with the colours at the game's edges.
- **Supported games:** FireRed, LeafGreen, Emerald, Ruby and Sapphire (every language and revision), plus Unbound, Radical Red, Lazarus, SoulGold, Heart and Soul, Gaia, Odyssey, Amethyst 1.3.0, Glazed, Seaglass, Emerald Imperium, Emerald Legacy, Emerald Rogue, Too Many Types 2, Super Mariomon, Ultra Violet, FireRed Rocket Edition, Ash Gray, Let's Go, Elite Redux, Monomyth, Dreamstone Mysteries, Epsilon Emerald, Sword and Shield Ultimate Plus, GS Chronicles, Light and Shadow, Fire of Sky, Wild Indigo and Celia's hack.
- **DS games:** Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White, Black 2, White 2, Origin HeartGold, Heartfelt Gold and HG Reloaded. Their 3D world goes on past the screen, and so do their battles: the whole battle scene of Black, White and their sequels, sky, ground and all, and the others' battle backgrounds with the health boxes carried to the edges. Rain and snow on the field carry on to the edges too.
- **On the Game Boy:** Red and Blue (the English, German, French, Italian and Spanish carts), Yellow (in every language), Yellow Legacy, Green (Translated), Gold, Silver, Crystal, Crystal Legacy, Ambrosia, Crystal Clear and Polished Crystal (version 3.2.3, the normal build) have it too. The town or route goes on past the small screen, with the people standing in it, and zoom and looking around work the same way. People in the next town or route show up in the strips before you cross over. Text boxes, the start menu and the save prompt keep the map around them, and so does the options screen in Gold, Silver and Crystal. So does the train ride in Gold, Silver and Crystal: the bushes, the rails and the train go on past the screen. The opening films of Red, Blue, Yellow, Gold, Silver and Crystal fill the whole width as well, and so do Gold's and Silver's title screens. Crystal's logo and the version's name on Red's and Blue's title come in from the edges of your screen. When you beat the League in Gold, Silver and Crystal, the pictures in the Hall of Fame cross your whole screen, and the credits' dancing Pokémon and wavy borders run from edge to edge. The flashes and the sweep to black that start a battle run across the whole width too, in Red, Blue, Yellow, Green, Gold, Silver and Crystal. Once the battle opens, the wild Pokémon and your trainer slide in from the edges of your screen, not from the edges of the small one, and arrive at the same moment as in the game. When your trainer steps aside for your Pokémon, they leave past the edge of your screen too, and so does the other trainer in a trainer battle. In Gold, Silver and Crystal that trainer also comes back in from the edge of your screen once you have won. Battles and the other menu screens aren't widened: the strips there are plain, in the colours along the screen's sides (white in most of them, Yellow's trainer card too; black beside a screen whose top part is black). With `EXPAND MENUS` on, the Pokédex in Gold, Silver and Crystal is wider instead: its case runs to the edges of your screen in its own colour, and its panels reach further out, with the picture in the middle of its wider panel. Crystal's trainer card is wider the same way, with its border moved out, and so is the bag: its pocket strip sits further left, in line with the text box, and its top band runs to both edges. A line or band that crosses the whole small screen, like the one under a Pokémon's name on its stats page, goes on to the edges of yours. In Red, Blue and Yellow, `EXPAND MENUS` spreads the Pokédex list out: the list moves left, the menu beside it moves right, and the lines under the names reach across the gap. The Pokédex entry, the trainer card and the options screen get wider too, with their borders moved out toward the edges of your screen.

`EXPAND` is tagged `BETA` in Settings: it works in every game listed above, but it isn't perfect yet, and now and then you may spot something at the edges that the game itself doesn't show. If you do, [tell us](https://pokedaisy.com/feedback/) where it happened.

In a game that doesn't support it yet, `EXPAND` shows as `ORIGINAL` and the companion's pick-list tags it `NOT YET`. You can leave it on: it kicks in for every game that has it.

> [!NOTE]
> On plorpOS, where PokeDaisy runs as a core, the picture is sized to the screen instead: see [Linux handhelds](linux.md#the-picture-in-the-launcher).

> [!TIP]
> The first time you start a game that supports it, PokeDaisy may ask whether to turn `EXPAND` on (`TURN ON` or `NOT NOW`). Either answer is fine, and you can change it any time under `ASPECT`.

### Zoom and looking around

With `EXPAND` on, the `ZOOM` hotkey steps the view out so you see further around you. It's R3 (clicking the right stick) by default, or `C` on a keyboard; you can move it to any button under `HOTKEYS` (see [Controls](controls.md)). No right stick? Pick the zoom from a list in the companion's Settings: `ZOOM`, in the `GAME SCREEN` group, while a game is running. Each game keeps the zoom you picked: open it again and, once you're back on the field, the view eases out to it. To switch `EXPAND` on and off without opening Settings, give the `EXPAND` hotkey a button under `HOTKEYS`.

`AUTO ZOOM`, under `EXPAND OPTIONS`, opens a page that decides what each kind of screen does with your zoom: `TEXT / SIGNS`, `FULL MENUS`, `BATTLES` and `TITLE / OTHER`. Each is `1x` (pull in to EXPAND's closest step, the default), `KEEP ZOOM` (stay at your chosen step) or `NO EXPAND` (the game's own picture with no map past its edges, like `ORIGINAL`, while the field goes back to EXPAND). At `ZOOM` `1x`, `KEEP ZOOM` does the same as `1x`, so in a game the companion offers it only once you pick a step above `1x`; the top screen's Settings always lists it. Some games draw their START menu over the field, so it follows `TEXT / SIGNS`; a full-screen party or bag screen, in a battle too, follows `FULL MENUS`. In a Game Boy game the title screen counts as a menu and follows `FULL MENUS`. A picture over the field never moves the camera. A DS game on Android has one row instead, `AUTO ZOOM IN`: turn it off to keep your zoom through conversations and signs, while battles and menus still ease in.

The **right stick** looks around (turn off `LOOK AROUND`, under `EXPAND OPTIONS` in the `GAME SCREEN` group, if you'd rather it didn't). Push it and the view moves; let go and it stays put until you walk, then glides back to you. Hold it while you walk and the camera looks ahead in that direction, keeping your character on screen. On a computer you can also drag with the right mouse button. On a New 3DS the C-stick does the same (an older 3DS has none, so the row isn't there).

## DS core: DS games on weaker devices

PokeDaisy has three DS emulators. melonDS has every DS feature. DSperate needs far less from your device, so it keeps DS games at full speed on budget handhelds, older phones and tablets, and devices running 32-bit Android, where melonDS can be slow. BananaDS is the DS emulator from BananaOS, the custom firmware for the Anbernic RG DS handhelds: melonDS's core with BananaOS's speed work and its own way of drawing the screens, with `EXPAND` too. `DS CORE` picks which one runs your DS games. `DS CORE` switching here is Android's; the Linux handhelds and the [Switch](switch.md#ds-games) choose between melonDS and DSperate in their own menu, and iPhone and iPad run DS games on melonDS.

| Choice | What you get |
| --- | --- |
| `AUTO` | DSperate on a device that looks weak or runs 32-bit Android, melonDS everywhere else. The row shows which one it picked. This is the default. |
| `MELONDS` | Always melonDS. |
| `DSPERATE` | Always DSperate. |
| `BANANADS` | Always BananaDS. It's only offered on a 64-bit device with Android 10 or newer. |

A few things worth knowing:

- **Some features don't run on every core yet.** On DSperate, `DS RESOLUTION` is greyed out. The companion's `PC` and `FLY`, using and giving items from the bag, `TRADE EVOS`, `EXPAND`, `BATTLE ZOOM`, `DS 60 FPS`, `DS CPU BOOST` and `FF MUSIC`'s `STEADY` work there as on melonDS. `EXPAND` about doubles the work a DS game gives your device, so if a game slows down on a budget device, zoom in or set `ASPECT` back to `ORIGINAL`. On BananaDS, `EXPAND` and `DS CPU BOOST` work, but `DS RESOLUTION`, `DS 60 FPS`, `BATTLE ZOOM`, `GAME CLOCK` and `OTHER VERSION` don't, the companion's `PC` and `FLY` don't show for DS games and fast-forward plays the music sped up (`STEADY` needs melonDS or DSperate, so in a DS game there it shows `SPED-UP` and offers only `SPED-UP` and `OFF`; your pick comes back on the other two). The companion's tabs, the touch screen, `DS LAYOUT`, `BATTLE BUTTONS`, cheats, achievements and your saves all work the same on all three, and so do the game helpers in `GAMEPLAY` (`EXP SHARE`, `LEVEL CAP`, `ALWAYS CATCH`, `LOW HP BEEP`, `FIELD POISON`, `EASY FISHING`, `NO HMS NEEDED`, `INSTANT TEXT` and `REUSABLE TMS`), but `TRADE EVOS`, which needs melonDS or DSperate.

> [!NOTE]
> The Linux handhelds open DS games on DSperate to start with, the fast core. There `EXPAND` fills the screen with the
> game, a glow of its own edge colours either side instead of more map, and there is no `ZOOM`: since DSperate can't draw
> past the DS's screens, a step out could only make the game smaller. A package that carries melonDS too offers `DS CORE`
> in its own menu (START and SELECT together) for the wide picture, at a much lower speed. See
> [Linux handhelds](linux.md#aspect-and-zoom).
- **It applies when a DS game starts.** Change it in the companion while a game is running and it takes effect at `RESTART GAME` or the next time you open the game.
- **Save in the game before you switch.** Each emulator only reads its own save states. When you switch, the game starts from your save file, and the place you left it on the other emulator is kept: switch back and the game picks up there again, as long as you haven't saved in the game since. Save states you made in `STATES` load only on the emulator that made them.

## DS resolution: sharper 3D

The DS games (Platinum, HeartGold and SoulSilver) draw their world in 3D, and the DS drew it small: 256 by 192 pixels, so on a big screen the edges look jagged. `DS RESOLUTION` draws that 3D at more pixels instead.

| Choice | What you get |
| --- | --- |
| `ORIGINAL` | The DS's own picture, pixel for pixel. This is the default. |
| `2x` to `8x` | The 3D drawn that many times sharper by your device's graphics chip. `4x` is about as sharp as a 1080p screen can show; `6x` and `8x` go past it, which smooths the edges even more. |

Text, menus and anything the game draws flat keep their own pixels, so they look the same at every choice.

With `2x` or more and `ASPECT` on `EXPAND`, the world past the screen's edges is drawn together with the screen in one go, just as sharp, and the strips stay smooth as you walk. Zoomed far out, the 3D is drawn a little less sharp to keep things quick; it's small on screen then anyway.

A few things worth knowing:

- **It works the graphics chip harder.** If a game slows down or your device runs warm, pick a lower choice.
- **Some scenes run the graphics chip at full speed.** When a game shows 3D on both screens at once (a title screen, some menus and cutscenes), the app has to wait for the graphics chip every frame, and the chip would stay at its slowest speed. On a device with a Snapdragon chip, PokeDaisy runs it at full speed during those scenes and lets it slow down again after. They play at full speed and fast-forward works there, at the cost of a little more battery while they last.
- **Not every device can do it.** It needs OpenGL ES 3.2 on Android, or Metal (through ANGLE) on iPhone and iPad. On a device without one the row shows `N/A` and the game uses `ORIGINAL`.
- **Some shaders step aside.** `SMOOTHING` and `UNLIT SCREEN` work on the DS's own pixels, so they're off at `2x` and up. `FILTER` and `GBA COLORS` still apply.
- On the companion, the row only shows while a DS game is running, and a change shows on the game straight away.

## DS CPU boost: fewer slowdowns

The DS games sometimes can't finish a frame in time and hold the last picture a little longer: walking in HeartGold and SoulSilver stutters every few steps, more so with a Pokémon following you. That happens on a real DS too. `DS CPU BOOST` runs the DS's processor twice as fast, so the game finishes its frames and walking stays smooth. The game itself doesn't speed up: it still waits for each frame as it always does.

The overworld in these games runs at 30 frames a second on a DS as well, so that's as smooth as walking gets; the boost removes the hiccups on top of it.

It costs your device more work, so it starts on only where the device has the speed for it. On a handheld with a slower processor (no core faster than 2.3 GHz, or less than 3 GB of memory) it starts off, because there the boost takes more time than it saves. Whatever it started as, you can switch it: if a DS game runs slower with it on, or your device runs warm, turn it off. On the companion, the row only shows while a DS game is running. `DS CPU BOOST` is also available on iPhone and iPad while a DS game is running.

### When your device can't keep up

On a device that can't run a DS game at full speed, PokeDaisy keeps the game at the DS's own speed by drawing fewer pictures: it draws one frame and skips drawing the next one (or up to three) while the game itself keeps running. The music, walking and battles stay at their real pace, and the picture is a little less smooth. It happens by itself, only when it's needed, and stops when the game is light enough again. On a device so slow that skipping wouldn't bring the speed back, every frame is drawn and the game simply runs slower. Fast-forward does its own skipping, so none of this applies while it's on.

## DS 60 FPS: smoother 3D

The DS games draw their 3D world 30 times a second, every other frame: walking around a town looks a little choppy next
to a battle, which runs at 60. `DS 60 FPS` fills the gaps. On every frame the game skipped, PokeDaisy draws the game's
world once more from a camera halfway between the two pictures the game drew, so the town, the people walking and the
camera move every frame.

A few things worth knowing:

- **Only the 3D world changes.** Menus, text boxes and the touch screen stay as the game draws them. The 3D is shown one
  frame later than before, which you won't notice.
- **It steps aside by itself** when there's nothing to fill: in battles (already 60), when the camera cuts to another
  place, when nothing moves, and for a moment after the game uses certain screen effects.
- **`EXPAND` moves with it.** The extra space at the sides gets its in-between pictures too, so the whole wide view
  moves every frame.
- **Your saves and save states never hold the in-between pictures.** A state you make with it on loads the same with it
  off.
- It runs on melonDS and DSperate, and reads `N/A` on BananaDS. On melonDS it works with `DS RESOLUTION` on or off (DSperate has
  no `DS RESOLUTION`). It costs your device a little extra work while you walk around.

It starts off. On the companion, the row only shows while a DS game is running. The idea and much of how it works come
from melonadeDS, a player's version of melonDS.

## Battle zoom: see more of the battle

`BATTLE ZOOM` draws a battle from further back: `1.25x` or `1.5x`, or `OFF` for the game's own view. The Pokémon stand
smaller and more of the battlefield shows around them, while the battle's boxes, the text and the menus keep their size
and place. It eases in as a battle starts and back out when it ends.

- **DS games:** Black, White, Black 2 and White 2 (and the ROM hacks built on them), whose battles are all 3D. The
  older DS games draw their battle backgrounds flat, so the row reads `N/A` there. It runs on melonDS and DSperate, and
  reads `N/A` on BananaDS. It works with `EXPAND` and `DS 60 FPS`, and on melonDS with `DS RESOLUTION` too.
- **3DS games:** every 3DS game PokeDaisy plays, with or without [EXPAND](3ds-games.md#expand-the-whole-screen), on
  both 3DS cores (`AZAHAR RF` from version 1.7.2).
- Some of a move's effects are drawn flat on top of the 3D (weather, a few flashes): those keep the game's own size.
- **The `ZOOM` hotkey changes it in a battle** (R3 to start with): `OFF`, `1.25x`, `1.5x` and round again, saved as
  `BATTLE ZOOM`. On the field the hotkey is the map's own zoom, as before, and keeps its own step.
- Your saves and save states never hold the zoom.

It starts off. On the companion, the row only shows while a DS or 3DS game is running.

## Status bar

`STATUS BAR` adds a thin strip with the game's name, where you are, your money, the time and the battery. It's handy when the game is full screen and you can't see the device's own clock.

| Choice | Where it goes |
| --- | --- |
| `OFF` | No bar (the default). |
| `GAME` | Across the top of the game, exactly as wide as it. The game shrinks a little to make room. |
| `COMPANION` | Over the companion's tabs on the bottom screen, so the game keeps its full size. |

On the 3DS and the PS Vita it's `ON` or `OFF` (off to begin with): the strip runs along the top of the top screen, as wide as the game, and the game moves down under it. At 1x and 1.25x the game keeps its size; the bigger views shrink it a little. It stays off while the HUD's layout is `WINGS`, whose side panels already show the place and the time.

The clock follows your device's 12 or 24 hour setting. Money shows for the games where PokeDaisy can read it.

![The status bar above the game, showing the game's name, the current town, money, the time and battery](shots/status-bar.png)

## Shaders

`SHADERS` opens a page of effects for how the game is drawn. They stack: you can have smoothing, the GBA's colours, the unlit screen and a filter all at once.

![The SHADERS page with FILTER, GRID, SMOOTHING, GBA COLORS, UNLIT SCREEN and ON COMPANION rows](shots/settings-shaders.png)

### Filter

`FILTER` changes on every tap, so you can tap through them and watch the game change (from the companion it's instant; from the top screen the game picks it up when you go back to it).

| Filter | Look |
| --- | --- |
| `NONE` | Clean pixels (the default). |
| `LCD` | The GBA's fine pixel grid. |
| `LCD PAPER` | A softer grid over a faint paper texture, like an unlit handheld screen. |
| `SCANLINES` | Dark lines between the rows, like an old TV. |
| `CRT` | Soft glowing beams and a colour mask, like a tube TV up close. |

`GRID` sets how strong the grid is for `LCD` and `LCD PAPER`: `SOFT`, `MEDIUM` (the default) or `STRONG`. It's greyed out for the other filters.

### Smoothing

`SMOOTHING` rounds off the blocky edges of the pixel art before any filter is drawn. It's for people who like a cleaner, painted look over sharp pixels. Tap to step through:

- `OFF`: the original pixels (the default).
- `xBRZ`: sharp, the cleanest edges.
- `xBR`: rounder and softer.
- `SCALEFX`: the most even outlines.

Smoothing only applies to the game, never to the companion. On devices whose graphics chip can't run it, the row shows `N/A`.

### GBA COLORS

The GBA's own screen was darker and less saturated than a modern one, and the games' colours were picked for it. `GBA COLORS` shows them the way they looked back then. It works with any filter. Off by default.

### UNLIT SCREEN

The first GBA had no light behind its screen. Light from the room went in through the screen and bounced off a dull grey green backing, so white parts of the picture showed that backing instead of glowing, and dark pixels cast a faint shadow onto it, down and to the right. `UNLIT SCREEN` draws the game that way. It's softer on the eyes than bright white, and it pairs well with `GBA COLORS` and the `LCD` filter. Off by default.

### On the companion too

`ON COMPANION` (on by default) puts the same `FILTER` and `GBA COLORS` (not `UNLIT SCREEN`) over the companion screen and the status bar, so both screens match. The grid is sized to the game's pixels, so the lines line up with the top screen's. This needs Android 13 or newer; on older devices the companion keeps its plain look. A DS game's touch screen is part of the game, so it gets `FILTER` and `GBA COLORS` either way (Android 13 and newer).

## Overlay: a frame around the game

`OVERLAY` draws a frame around the game, filling the space a 3:2 picture leaves. PokeDaisy has two of its own:

- `DAISY`: PokeDaisy's blue with a dot grid and the flower mark in the margin.
- `BEZEL`: a plain dark surround.

They're drawn at the game's own pixel size and the game is shown at a whole-number scale inside them, so everything stays crisp (the game is a little smaller than without a frame).

A frame needs room beside the game, so it isn't drawn while `ASPECT` is `EXPAND`, while the device is held upright, or in a DS game, whose screens fill the space themselves (`SIDE BARS` picks what's beside them). The companion's `OVERLAY` row is greyed out then and says why.

![The game inside the DAISY frame: a blue border with a dot pattern and the PokeDaisy flower beside the screen](shots/overlay-daisy.png)

### Your own RetroArch overlays

If you already use overlays in RetroArch, you can bring them over. On the top screen, open Settings > `OVERLAY` and tap `IMPORT FILE`. You can pick:

- a RetroArch overlay `.cfg` together with its PNG image,
- a `.zip` with overlays in it,
- or any PNG with a see-through hole where the screen goes.

PokeDaisy finds where the game goes from the `.cfg`, or from the see-through part of the PNG. A PNG with no hole is used as a background behind the game. If a `.cfg` arrives without its picture, it asks you to `PICK THE IMAGE`. A pack with both landscape and portrait versions uses whichever fits the screen.

Imported overlays are listed under `IMPORTED`. Tap one to use it, or use `REMOVE` to delete them. Once imported, you can pick them from the companion's `OVERLAY` list too.

![The OVERLAY page: NONE, DAISY and BEZEL under BUILT-IN, an IMPORTED list, and the IMPORT FILE button](shots/settings-overlay.png)

> [!NOTE]
> PokeDaisy doesn't ship or link any third-party overlays. Most console borders carry the console maker's logo, so bring the ones you already have.

Overlays are switched off on a phone held upright, where the game sits across the top. With `STRETCH`, the game fills the overlay's screen area.

## Customize: the look, step by step

`CUSTOMIZE`, first in the `LOOK` group of the top screen's Settings, walks you through how the app looks, one question at a time, with a companion that shows each answer as you pick it. The companion it shows has an invented team, bag and island, so you can try things out before you start a game.

It's also in the companion's `SETTINGS`, in the `LOOK` group, while you play. The game pauses while it's open and goes on when you close it, and the companion you see is your own, with your team and your bag. On two screens the wizard covers the game and the companion on the other screen shows each pick; on one screen the two share the screen over the paused game.

The steps:

| Step | What it sets |
| --- | --- |
| `VIEW` | `RETRO` or `MODERN`. |
| `COLORS` | Your `THEME` and `DARK MODE`. |
| `IN A GAME` | `IN GAME`: the companion in each game's own colors while you play, or in your theme. |
| `TEXT` | `FONT TYPE` and `FONT SIZE`. |
| `PICTURES` | `COMPANION BACKGROUND` and, from the library, `APP BACKGROUND`: the look's own, or a picture you added. `ADD A PICTURE` opens your pictures: the one you pick becomes that background. |
| `TAB BAR` | Where the companion's tabs sit, how big they are, names or icons, and which tabs are on the bar (tap each to put it on or take it off, drag one by its bars to move it along; six at most, the rest under `MORE`). |
| `HOME` | Which cards the companion's `HOME` tab shows, and its `SHORTCUTS` under them (the quick menu's actions and the tabs, eight at most): tap each to show or hide it. |
| `BATTLE` | `BATTLE STYLE`: the companion's battle screen like the fourth or the fifth generation's. |
| `LIBRARY` | From the library only: `LIBRARY VIEW`, where its `MENU BAR` sits and its `MENU BAR SIZE`. You see them in the library once you close `CUSTOMIZE`. |
| `ALL SET` | A list of what you changed. `KEEP IT` to finish, or `UNDO ALL` to put everything back. `SAVE AS A THEME` keeps the colors you have on, with your added font and pictures, as a theme of your own in `THEME`'s list. |

Each step shows its choices as tiles drawn in the look they give, with the one you have now framed. A tap puts it on straight away, everywhere: the wizard, the companion and the rest of the app. `NEXT` keeps what you have, so you can skip anything you're happy with. `SEE BEFORE` shows that step's settings as they were when you opened `CUSTOMIZE`; tap `SEE AFTER` to go back to your picks.

On two screens the wizard is on the top screen and the companion on the bottom one. On one screen they share it: side by side when you hold the device sideways, the companion above the wizard when you hold it upright. When a step changes only part of the companion, like the tab bar, that part blinks in a frame after each pick and the companion leans in on it for a moment, so you can see what moved. Tap the companion (or `FULL VIEW`) to see it on the whole screen, with the step's choices along the bottom to try one after another; `CLOSE` goes back.

![CUSTOMIZE on the top screen: the COLORS step, its themes as tiles, with BACK, SEE BEFORE and NEXT](shots/customize-wizard.png "The wizard on the top screen")

![The companion on the bottom screen while CUSTOMIZE runs: the invented team and island, its tab bar framed](shots/customize-preview.png "Its preview on the bottom one")

![CUSTOMIZE on one screen: the TAB BAR step on the left, the companion beside it](shots/customize-one-screen.png "On one screen, side by side")

The first time you open the library after the update that brought it, PokeDaisy offers it: `TRY IT` opens it, `LATER` asks once more the next time you start the app, and `NO THANKS` doesn't ask again. A new install doesn't ask; it starts on `MODERN`, and first-time setup offers `CUSTOMIZE` as its last step.

With a controller: the D-pad and A pick, B goes back a step, L and R move a step, Y is `SEE BEFORE`, X is `FULL VIEW` and START goes to `ALL SET`.

Every pick is saved as you make it, like changing the setting itself, so leaving early keeps what you picked. If you leave from the first step with changes made, PokeDaisy asks whether to `KEEP` them or `UNDO ALL`. The rows themselves are all still in Settings, together with the ones `CUSTOMIZE` leaves out, like `MY LOOK` and `MORE SIZES`.

## View: retro or modern

`VIEW` changes the look of the whole app on both screens at once: the library, `TOOLS`, Settings and the companion while you play. A tap on the row switches between the two:

- `RETRO`: the pixel look, with pixel corners, pixel icons and pixel letters. If you had PokeDaisy before `VIEW` came, you stay on it until you change it.
- `MODERN` (where a new install starts): smooth and round, like the newer games. White cards with soft shadows, a blue bar along the top, round buttons with a thin white rim and a line in a darker shade of their own colour, rounded tags, and drawn icons in coloured tiles. While you play a 3DS game in its own colors, the buttons carry a faint pattern that goes with that game.

`MODERN` also puts on its own rounded letters (`MODERN` in `FONT TYPE`). Going back to `RETRO` gives you the font you had before. You can still pick any `FONT TYPE` in either view.

`VIEW`, `THEME`, `DARK MODE`, `FONT TYPE` and `FONT SIZE` work the same everywhere, on both screens, in a game or not, and you can change each one from either screen. The only thing that changes while you play is the colors, and `IN GAME` decides that (see [In game: the game's colors](#in-game-the-games-colors)).

The first time you open the library after the update, a window offers to walk you through the new look settings with `CUSTOMIZE` (see [Customize: the look, step by step](#customize-the-look-step-by-step)).

On Linux, Windows, macOS and the Switch, `VIEW` is in the game list's `SETTINGS`, its setup and the companion's `SETTINGS`. The companion wears it in its window over the game; where it fills a small handheld's whole screen it keeps the `RETRO` look (see [Linux handhelds](linux.md#look-and-font-type)).

In `MODERN`, the thin lines behind the library, Settings and setup drift slowly toward the bottom right corner. They stay still while you play, and everywhere with `LIGHT COMPANION` on.

The game's own art stays as the game draws it in both views: the region map, the trainer card and the Pokémon icons. In `MODERN`, the party, the bag and the type tags are drawn in the modern style instead of the game's: the party as the newer games set it out, a column of rounded bars beside a large picture of the Pokémon under the cursor.

## Dark mode

`DARK MODE` turns the app's white and grey windows into dark slate ones with light text, on both screens at once. Nice at night or in a dim room. Each tap on the row moves to the next choice, so you see each one right away:

- `OFF`: the light windows, whatever your device is on.
- `ON`: always dark.
- `AUTO` (the default): follows your device's dark theme setting.

The first page of setup has the same three choices.

The game's own art stays as it is: party slots, the map, the trainer card and battle buttons keep the game's colours. Backgrounds dim behind them.

## Font

`FONT TYPE` sets the letters the app is written in, on both screens at once, short messages included (`Library refreshed`, or the zoom step and fast forward over the game, where their window is see-through). Pick it in the top screen's Settings or in the companion's SETTINGS, under `LOOK`; the list shows each one in its own letters:

- `PIXEL SMALL` (the default): small, crisp pixel letters, a little shorter and narrower than `PIXEL`, so more fits on a line. A Game Boy game shows its own letters while it runs.
- `PIXEL`: the taller pixel letters the app used before.
- `MODERN`: rounded letters that go with the `MODERN` view (it puts them on by itself).
- `SMOOTH`: soft, rounded letters that are easy to read on any screen.
- `SMOOTH BOLD`: the same letters, heavier, closer to the games' thick menu text.
- `SYSTEM`: your device's own font.
- Any font you added under `MY LOOK`, by its file's name (see [Your own fonts](#your-own-fonts)).

The game's own art keeps its pixel letters: type tags, party slots and the trainer card stay as the game draws them.

`FONT SIZE`, right under it, makes the app's text a size smaller or bigger: `SMALL`, `MEDIUM` (the default) or `LARGE`. The spacing around the text stays the same, so `LARGE` fits less on a screen. The pixel letters stay sharp at every size.

For a size in between, or bigger or smaller still, pick `MORE SIZES`: a slider opens, from 50% to 200% of `MEDIUM` in steps of 5%, and the text changes size as you move it. The row then shows the size you set, like `120%`. The pixel letters grow in whole pixels, so a few steps in a row can look the same with them; the smooth fonts change with every step.

On a computer or a Linux handheld, `FONT SIZE` has no slider: its list has `SMALL`, `MEDIUM` and `LARGE` with five sizes from 60% to 150% around them (see [the desktop version](linux.md#look-and-font-type)).

## Theme

`THEME` gives the whole app a colour scheme: the library, Settings, setup and the companion while you play, on both screens at once. It works like `DARK MODE`: the windows take the theme's colour, the values in the lists take its accent, and the backdrop behind them gets its own colours. You can pick it in the top screen's Settings or in the companion's SETTINGS, under `LOOK`, and use it with `DARK MODE` on or off.

- `POKEDAISY` (the default): the classic white and grey windows over the website's light page with soft blobs and floating logos.
- `CHERRY`, `RAINBOW`, `OCEAN`, `MINT`, `LAVENDER`, `SUNSET`, `FOREST`, `LEMON` and `NAVIGATOR`: always there. The list shows each theme's colours beside its name, as a little window. `CHERRY` floats blossoms over the library, and `RAINBOW` keeps the usual windows but fills the tabs and buttons with the colours of the rainbow (in `MODERN`, each tab of the companion has its own colour, the open one at full strength). `NAVIGATOR` takes after the handheld map device of the Hoenn remakes: a warm orange page, deep plum title bands, and the companion's tabs as a row of coloured keys on a dark dock, the open one in a gold rim.

![The companion's SETTINGS in NAVIGATOR: deep plum title bands over an orange frame, the tabs as coloured keys along the bottom](shots/companion-theme-navigator.png "NAVIGATOR")

The game's own art stays as it is: party slots, the map, the trainer card and type colours keep the game's look. Behind them, the game's backdrop takes a soft wash of the theme's colour. While you play with `IN GAME` on `GAME COLORS` (the default), the theme stays out of the game's screens and `THEME` is greyed out in the companion; see [In game: the game's colors](#in-game-the-games-colors).

![The library in the CHERRY theme: pink windows over a light pink backdrop with blossoms](shots/library-theme-cherry.png)

![The THEME pick-list in Settings with POKEDAISY selected and the other themes below it](shots/settings-theme.png)

### Holiday themes

A few themes show up only around a holiday, from a few days before it to a few days after: `LUNAR NEW YEAR`, `VALENTINE'S DAY`, `ST. PATRICK'S DAY`, `EASTER`, `HALLOWEEN`, `CHRISTMAS` and `NEW YEAR`. Each has its own picture floating over the library (a pumpkin, lanterns and so on) and carries a `LIMITED` tag in the `THEME` list. `CHRISTMAS` goes further: a snowy page (a winter night in `DARK MODE`), red bands over green windows, a tree, a present and an ornament floating, the PokeDaisy flower made a snowflake, and snowflakes falling in front of the library and Settings. The snow never falls over your game, and it stays off when `LIGHT COMPANION` is on.

When one of them arrives, the library tells you once with a small window. `TRY IT` puts it on right away; `NO THANKS` leaves your theme alone, and the holiday theme stays in the `THEME` list until its dates are over. When they end, the app goes back to the theme you had before.

The dates follow your device's calendar. `CHRISTMAS` stays through January 3. If two holidays overlap (`CHRISTMAS` and `NEW YEAR` do, `LUNAR NEW YEAR` and `VALENTINE'S DAY` sometimes do), you get one window for each.

![The window for a holiday theme: its picture, its name, the last day it's available, NO THANKS and TRY IT](shots/library-seasonal-popup.png)

## My look: your own backgrounds, themes and fonts

`MY LOOK`, in the top screen's Settings under `LOOK`, is where you add your own touches: themes you make or get from friends, a picture behind the app and the companion (a still one or a moving one), pictures beside the game, and fonts you like. Each one shows on both screens as soon as you add it, and stays until you remove it here.

### Making a theme

`CREATE A THEME` makes a new theme from the colours you wear now, puts it on, and opens its page (`EDIT THEME`). Every change there is kept at once and shows on the page around you, since the theme you edit is the one you wear. Your themes are listed under `MY THEMES`; tap one to edit it again.

| On its page | What it does |
| --- | --- |
| `NAME` | Its name in the `THEME` list (20 letters at most). |
| `COLOR` | Its colour: pick a ready one, or set it with `HUE`, `SATURATION` and `LIGHTNESS` below. The windows' tint, the values, the backdrop and its glows all follow it. |
| `WINDOW TINT` | How much the windows take the colour, from 0 (plain grey) to 100. |
| `TEXT COLOR` | The words in the windows: `AUTO` (the look's own grey), `THEME COLOR` (a deep shade of the theme's colour) or a ready dark one. In `DARK MODE` the words take a light shade of the same colour. |
| `SECOND COLOR` | A second colour for the title and group bands, the buttons and the tabs, and one of the backdrop's glows; the windows and the values keep `COLOR`. `SAME AS COLOR` (the default) uses one colour for everything. |
| `PAGE` | `LIGHT` or `DARK`: the backdrop behind the library and Settings (`DARK` writes white text on it). |
| `FONT` | A font that goes on with the theme: `NONE`, one of your fonts, or `ADD A FONT`. |
| `APP BACKGROUND`, `COMPANION BACKGROUND` | Pictures that come with the theme: behind the app and behind the companion. |
| `LEFT BAR`, `RIGHT BAR` | Pictures that come with the theme for the [side bars](#side-bars). |
| `WEAR IT` | Puts the theme on (when you wear another one). |
| `EXPORT` | Saves the theme as one file to share: its font and pictures go in it. |
| `DELETE THEME` | Removes it. |

For each picture, `CHOOSE A PICTURE` opens your file picker, `USE MY PICTURE` copies the one you set under `BACKGROUNDS` or `SIDE BARS`, and `REMOVE PICTURE` takes it out. A theme's pictures show while you wear it, wherever your own setting is `DEFAULT`; a picture you picked yourself (`MY PICTURE`, `MY PICTURES`) always wins.

### Sharing themes

`EXPORT` saves a `.zip` file: the theme, its font and its pictures. Send it to anyone with PokeDaisy: `ADD A THEME` takes it (or a single `.json` theme file) and puts the theme on, with everything that came in it. A second theme with a name you already have gets a number after its name.

A theme file is text you can write yourself too. The smallest one is a name and a colour: `{ "name": "MIDNIGHT", "color": "#3D6FE0" }`. The app works out the rest from that colour. Anything else in the file wins over what it would work out:

| Field | What it sets | If you leave it out |
| --- | --- | --- |
| `name` | The theme's name in the `THEME` list (20 letters at most). | Needed. |
| `color` | The theme's colour, as `#RRGGBB`: the values in the lists, and the hue the windows take. | Needed. |
| `tint` | How much the windows take the colour, from `0` (plain grey) to `1`. | `0.5` |
| `darkColor` | The values' colour in `DARK MODE`. | A lighter `color`. |
| `page` | The colour of the backdrop behind the library and Settings. | A very light `color`. |
| `darkPage` | `true` for a dark backdrop with white text, even in light mode. | `false` |
| `glows` | Two to five colours that drift over the backdrop, like `["#FFC2D4", "#C4DAFF"]`. | Three shades of `color`. |
| `gameTint` | A colour laid over the game's backdrop in the companion, or `null` for none. | A light `color`. |
| `textColor` | The words in the windows. | The look's own grey. |
| `darkTextColor` | The words in `DARK MODE`. | A light `textColor`. |
| `secondColor` | The bands, buttons and tabs (and a glow), with the windows in `color`. | `color` for everything. |

Each field goes between the braces, with a comma between two fields. In a `.zip`, that file is named `theme.json`, and it can sit beside a font named `font.ttf` (or `font.otf`) and pictures named `app-background`, `companion-background`, `bar-left` and `bar-right`, each ending in `.png`, `.jpg`, `.webp` or `.gif`. Nothing else is taken. If something in a file isn't right, the app says what and keeps your current theme.

### Backgrounds

`APP BACKGROUND` puts a picture behind the library and the top screen's Settings. `COMPANION BACKGROUND` puts one behind the companion's tabs, in every game, in place of the game's own backdrop. For each, `CHOOSE A PICTURE` opens your device's file picker. A still picture (PNG, JPEG, WebP) is kept as a copy sized for your screen, so you can delete or move the original. A moving one (an animated GIF or WebP) plays behind the windows; it needs Android 9 or newer, and before that it shows its first picture. With `LIGHT COMPANION` on, the companion's moving picture stays still, so a weak device keeps its time for the game. The picture fills the screen and is cropped to fit.

The list also has `DEFAULT` (your theme's picture if it has one, else the look's own backdrop), `MY PICTURE` (back to your picture after trying `DEFAULT`) and `REMOVE PICTURE`. The companion's can use `SAME AS APP`, so one picture covers both. While you play, the companion's `SETTINGS` has `COMPANION BACKGROUND` too, under `LOOK`, once you've added a picture.

The windows stay as they are over your picture, so the text keeps reading well. In `DARK MODE` the picture is dimmed like the game's backdrops.

### Side bars

When a game doesn't fill the screen (no `EXPAND`, or a DS game showing its two screens), the space beside it is the side bars. `SIDE BARS`, here and in the `GAME SCREEN` group on both screens, picks what's there:

- `DEFAULT`: your theme's bar pictures if it has some, else the app's own: a DS game's picture blurred behind its screens, black for the others.
- `BLACK`: plain black, for every game.
- `MY PICTURES`: your `LEFT BAR` and `RIGHT BAR` pictures (when you set only one, both sides show it). Each is cropped to fill its side. When the room is above and below the game instead, `LEFT BAR` goes on top and `RIGHT BAR` at the bottom.

### Your own fonts

`ADD A FONT` takes a TrueType or OpenType file (`.ttf` or `.otf`). The font goes on at once and joins the `FONT TYPE` list under its file's name, drawn in its own letters. The app sizes it so its capital letters are as tall as the other fonts', so the screens still fit. Letters the font doesn't have (Japanese, Korean or Chinese, say) come from the pixel font. `REMOVE A FONT` takes one off; if you were using it, the app goes back to `PIXEL SMALL`.

### What the app takes

Every file is checked by what's in it, not its name, before anything is kept. A file that doesn't pass is turned down with the reason, and nothing changes:

- A still picture: PNG, JPEG, WebP, GIF or BMP, up to 40 MB, at least 16 pixels a side and at most 20,000.
- A moving picture: an animated GIF or WebP, up to 30 MB and at most 4096 pixels a side.
- A font: a whole TrueType or OpenType file with letters in it, up to 10 MB.
- A theme: a `.json` file up to 16 KB, or a `.zip` up to 80 MB holding at most 16 files, 100 MB unpacked.
- Up to 30 fonts and 60 themes in all.

## FPS / CPU

`FPS / CPU` shows a small readout in the game's top-left corner: how many frames the game ran in the last second and how much of the CPU PokeDaisy is using. It should read about 60 at normal speed.

Tap the readout to open a longer panel with frame times, late frames, the screen's refresh and pacing, audio underruns, battery temperature, thermal state and memory. Its frame times and emulation load count only the work of running each frame, not the time PokeDaisy spends waiting for the sound to catch up, so they show how hard your device is working. It's useful when a game feels choppy; see [Troubleshooting](troubleshooting.md#the-game-feels-choppy-or-the-device-runs-hot).

## SPEED ON SCREEN

`SPEED ON SCREEN` puts the game's speed in its top-left corner whenever it isn't running at `1x`: `FF` and its speed in gold while fast-forward is on, or the speed itself (`2x`, `0.5x`) when `GAME SPEED` or a scene's speed has changed it. At `1x` nothing shows, and with `FPS / CPU` on it sits under that readout. It's off until you turn it on, in the `GAME SCREEN` group.

On the 3DS and the PS Vita it's in the companion's `SETTINGS` next to `FPS / CPU`, at the top left of the game's picture (the readout is at the top right there). On a computer or a Linux handheld it's there too, for DS and 3DS games as well.

## In game: the game's colors

`IN GAME`, right under `THEME`, picks the colors while you play. On `GAME COLORS` (the default), the companion keeps your `VIEW` and font but wears the game's colors in place of your theme, the same colors as the game's own menus and the HUD over the game, and the HUD takes on the game's own windows:

| Game | Companion | HUD |
| --- | --- | --- |
| FireRed, LeafGreen | Gold | The bag's window |
| Emerald | The yellow of its bag's band | The bag's window |
| Ruby, Sapphire | Orange | The bag's window |
| HeartGold, SoulSilver | Green | The green menu window, with a red cursor |
| Platinum | Blue | Dark slate panels with a silver line |
| Black, White | Teal | Navy panels with a cyan rim and a magenta cursor |
| Black 2, White 2 | Violet | Violet panels with a pink cursor |
| Unbound | Its own purple and gold | The app's own |
| X, Y | Their own smooth green windows and rounded font | Their own buttons and panels |

Hacks that run on one of these games wear its colors. Other games get the app's own blue, never your theme: on `GAME COLORS` the theme stays out of every game's screens, so `THEME` is greyed out in the companion while you play. Your theme is still there for the library and the top screen's Settings. `DARK MODE` still turns the windows dark.

Pick `MY THEME` to keep your theme while you play too, in every game, X and Y included: the companion then looks just like the library. The HUD's own `LOOK` setting picks `GAME` for the game's style or one of the app's looks; see [HUD](hud.md).

## Camera notch

On a phone whose front camera sits in the screen, the game runs right up to the edge, so the camera can hide part of it, or the HUD's party when it's on that side. Set `CAMERA NOTCH` (on the `DISPLAY OPTIONS` page) to `AVOID` and the game, its HUD and the touch controls keep clear of the camera, with black where it is. The row only shows on a screen with a camera in it.

On an iPhone held sideways the game's picture runs out to the screen's edges too, but the HUD, the touch controls and the companion always keep clear of the notch and the home bar, whatever `CAMERA NOTCH` says. `AVOID` keeps the picture clear of the notch as well.

## Light companion for slow devices

On a slower handheld, the companion can keep the device so busy that your button presses reach the game late: you press a button and nothing happens for a moment, often right after `FIGHT` while the companion draws your moves. `LIGHT COMPANION` makes the companion easier on the device:

- it redraws only when something it shows has changed, and at most twice a second (a battle's menu changing still shows at once);
- its animations are off: the bouncing party icons, the blinking map cursor, sliding tabs and the battle buttons' fade;
- `ON COMPANION` under `SHADERS` is off, so no filter is drawn over the companion.

`AUTO`, the default, turns it on by itself on a device that looks slow, and on any device once your buttons have come late a few times, which it remembers from then on. The line under the setting says what `AUTO` decided. `ON` and `OFF` choose for yourself.

## Other screen settings

- `SWAP SCREENS` (devices with two screens) puts the game on the second screen and the companion on the main one, for devices whose main display is the bottom one. See [Devices](devices.md).
- `COMPANION` (single-screen devices held upright) puts the companion `AT BOTTOM` of the screen or `UNDER GAME`. See [Devices](devices.md).
