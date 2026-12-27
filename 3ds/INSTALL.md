<!-- Made from docs/manual/3ds.md by website/scripts/install-guides.mjs: edit that page, not this file. -->

# Install on a Nintendo 3DS

*Put the PokeDaisy homebrew app on a 3DS step by step, add your games and saves, and turn on sound.*

**English** · [日本語](INSTALL.ja.md) · [한국어](INSTALL.ko.md) · [Français](INSTALL.fr.md) · [Deutsch](INSTALL.de.md) · [Italiano](INSTALL.it.md) · [Español](INSTALL.es.md) · [Português (Brasil)](INSTALL.pt-br.md) · [Português (Portugal)](INSTALL.pt.md)

Also on the website: https://pokedaisy.com/docs/3ds/

PokeDaisy also runs on the Nintendo 3DS as a homebrew app: your game plays on the top screen and the companion lives on the touch screen, with its own game library, a save editor and trading between saves. This page takes you from a console with custom firmware to your first game.

> [!NOTE]
> The 3DS version is an early preview. It's made for the **New Nintendo 3DS, New 3DS XL and New 2DS XL**. An original 3DS, 3DS XL or 2DS may start it but can run slowly. Its menus are in English for now.

![The PokeDaisy library on a 3DS: the selected game on the top screen, the list of games on the touch screen](../docs/manual/shots/3ds-library.png "The library: the game under the cursor on top, your games below")

## What you need

- **A 3DS with custom firmware (Luma3DS) and the Homebrew Launcher.** If your console doesn't have them yet, follow [3ds.hacks.guide](https://3ds.hacks.guide/). It's the community's guide, kept up to date for every console and system version, and it sets up everything this page needs. Come back here when you've finished it.
- **The SD card**, and a computer that can read it (or an FTP app on the 3DS, if you'd rather not take the card out).
- **Your own games.** PokeDaisy comes with no games. Use ROMs you dumped yourself from cartridges you own: `.gba`, `.gb` or `.gbc` files.

## Step 1: get the app

1. Open the [3DS downloads on PokeDaisy's site](https://pokedaisy.com/#download-3ds) on a computer.
2. Download `pokedaisy.3dsx`.

## Step 2: copy it to the SD card

1. Turn the 3DS off and put its SD card in your computer.
2. Open the `3ds` folder at the top of the card. Your custom firmware setup made it; if it isn't there, make it.
3. Copy `pokedaisy.3dsx` into it, so the card has `sdmc:/3ds/pokedaisy.3dsx`.

`sdmc:/` is how the 3DS names the top of the SD card: on your computer, `sdmc:/3ds/` is just the `3ds` folder on the card.

> [!TIP]
> Rather start PokeDaisy from the HOME Menu? Each release also has `pokedaisy.cia`. Open FBI on the 3DS (your custom firmware setup installed it), pick **Remote Install**, then **Scan QR Code**, and scan the code on the [newest release's page](https://pokedaisy.com/releases/latest#3ds). Or copy `pokedaisy.cia` to the SD card and install it from FBI's **SD** list. The steps below are the same, and you start PokeDaisy from its HOME Menu icon.

## Step 3: add your games and saves

1. At the top of the card, make a folder called `pokedaisy`, and inside it a folder called `roms`: `sdmc:/pokedaisy/roms/`. (PokeDaisy makes both the first time it starts, if you'd rather start it once first.)
2. Copy your games into `roms`. Folders inside it are fine (`roms/gba/`, say). Unzip the games first: PokeDaisy on the 3DS reads loose `.gba`, `.gb` and `.gbc` files only. DS games go elsewhere: see [DS games](#ds-games) below.
3. Bringing a save from another emulator? Put it in `roms` next to its game with the same name and `.sav` at the end: `Pokemon Emerald.gba` reads `Pokemon Emerald.sav`. A RetroArch save ends in `.srm`: rename it to `.sav`. Keep a copy of the save on your computer too, just in case.

With no save, the game starts fresh and PokeDaisy makes its `.sav` in the same folder the first time you save in the game.

## Step 4: turn on sound

3DS homebrew can only play sound once the console's sound firmware has been copied to the SD card, a one time step:

1. Turn the 3DS on (SD card back in) and hold **L**, then press **Down** on the D-pad and **SELECT** to open the Rosalina menu.
2. Pick **Miscellaneous options**, then **Dump DSP firmware**.
3. Press **B** until the menu closes.

That writes `sdmc:/3ds/dspfirm.cdc`. Without it the games run silent. If you've done this before for another app, there's nothing to do.

## Step 5: start PokeDaisy

1. Open the Homebrew Launcher. On a console set up with 3ds.hacks.guide, it opens from the Download Play app.
2. Pick **PokeDaisy** in the list.

The library opens: the touch screen lists your games and the top screen shows the one under the cursor, with your player, play time and party once you've played it. Move with the D-pad or tap a game, then press **A** to play.

![The library's first start with no games: the top screen says to put your games in sdmc:/pokedaisy/roms/](../docs/manual/shots/3ds-library-empty.png "No games yet: the library says where they go")

If the library says **No games yet**, check that your games are in `sdmc:/pokedaisy/roms/` and end in `.gba`, `.gb` or `.gbc`.

## Find your way around

| Button | What it does |
| --- | --- |
| **A** | Play the game under the cursor |
| **L** / **R** | Switch the library's views: `ALL`, `RECENT`, `GBA`, `GB`, `HACKS`, `DS` |
| **SELECT** | The next page: games, `SAVE EDITOR`, `TRADE SAVES`, `SETTINGS` |
| **START** | Close PokeDaisy and go back to the Homebrew Launcher |

In a game, the GBA's buttons are the 3DS's own (the circle pad works as the D-pad) and the touch screen is the companion. A few more:

| Button | What it does |
| --- | --- |
| **Y** | The quick menu: PC, `FLY`, your bike, save states, fast-forward and more |
| **X** | On the field, hand the buttons to the companion (**X** again gives them back to the game) |
| **ZR** | Fast-forward while held (New 3DS) |
| **ZL** | The companion's previous tab (New 3DS) |

While you fast-forward, you still hear the game, sped up to match: the music plays faster and higher. To fast-forward in silence, set `FF MUSIC` in the companion's `SETTINGS` to `OFF`.

To leave a game, use `CLOSE GAME` at the bottom of the companion's `SETTINGS`. The **HOME** button and closing the lid work too.

The menus come in English, French, German, Italian, Spanish, Portuguese, Japanese, Korean and Chinese. `LANGUAGE` in the library's `SETTINGS` (and at the end of the companion's) picks one; `AUTO` follows the game's language, else your 3DS's.

![The library's SETTINGS page on a 3DS: VIEW, SORT, THEME, DARK MODE, SCREEN, ASPECT and the sound](../docs/manual/shots/3ds-settings.png "The library's SETTINGS: the look and screen settings for every game")

## Beside the game

Most `VIEW` sizes leave some room beside the game. `SETTINGS` > `SIDE BARS` picks what fills it: `DEFAULT` (white beside a
Game Boy game, black beside a GBA one), `BLACK`, `WHITE`, `GRAY`, `THEME` (your theme's color), `FLOWERS` (the library's
page) or `GAME, BLURRED` (the game's own picture, blurred and darkened).

To put that room to use, set `HUD` > `LAYOUT` to `WINGS`: your party, a map and the wild Pokémon of the area, or the battle's matchup, sit around the game. See [Wings](https://pokedaisy.com/docs/hud/#wings).

## Which games work

Any Game Boy, Game Boy Color or Game Boy Advance game plays. The companion reads the games PokeDaisy knows on Android: FireRed, LeafGreen, Ruby, Sapphire and Emerald, Red, Blue, Yellow, Gold, Silver and Crystal, and many ROM hacks ([Supported games](https://pokedaisy.com/docs/supported-games/) has the list). DS games don't play inside PokeDaisy, but a few of them show in the library and start through another app: see [DS games](#ds-games).

## DS games

Diamond, Pearl, Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 show in the library under `DS`, with a page of their own. The page reads games in English, French, German, Italian and Spanish; a Japanese or Korean game shows too and `PLAY` starts it, but its page can't read the save. PokeDaisy doesn't run DS games itself: `PLAY` hands the game to TWiLight Menu++, which has to be installed on your 3DS already, and the game starts straight away with no menu in between.

1. Install TWiLight Menu++ if you haven't. [Its guide](https://wiki.ds-homebrew.com/twilightmenu/) covers every console.
2. Copy the game's `.nds` file into `sdmc:/roms/nds/`, the folder TWiLight Menu++ looks in. It shows up in PokeDaisy's library the next time it opens.
3. Select it and press **A**. The page opens with four tabs (**SELECT** or the touch screen's tabs switch them):

| Tab | What it shows |
| --- | --- |
| `PLAY` | The game, your trainer and a `PLAY` button that starts it in TWiLight Menu++ |
| `PARTY` | Your party: icons, levels, health, held items. **A** opens a Pokémon's moves |
| `TRAINER` | Your name, ID, money, play time and badges |
| `BOXES` | Every PC box. **L** and **R** change the box, **A** opens a Pokémon |

The page reads the game's save as it was the last time you saved in the game, so a Pokémon you caught since then isn't there until you save. The save is the one TWiLight Menu++ keeps: a `.sav` with the game's name, in a `saves` folder beside the game (or right next to it). PokeDaisy only reads it and never changes it. Names, moves, items and icons come from your own game file, and a Pokémon in a box gets its level worked out from its experience.

With no save yet, the page says so, and `PLAY` still starts the game. To make the game start, PokeDaisy sets TWiLight Menu++ to start this game by itself, and puts every setting it changed back the next time PokeDaisy opens. Before the first change it keeps a copy of TWiLight Menu++'s settings as they were: `settings.ini.pokedaisy-backup`, in `sdmc:/_nds/TWiLightMenu/`. If the game doesn't start, the top screen says why, most often that TWiLight Menu++ isn't installed. Come back to PokeDaisy the way you started it, from the HOME Menu or the Homebrew Launcher.

## Where things are on the SD card

| Path | What's there |
| --- | --- |
| `sdmc:/3ds/pokedaisy.3dsx` | The app |
| `sdmc:/3ds/dspfirm.cdc` | The sound firmware (step 4) |
| `sdmc:/pokedaisy/roms/` | Your games, and each game's `.sav` next to it |
| `sdmc:/roms/nds/` | Your DS games (and their saves, in `saves`), for TWiLight Menu++ |
| `sdmc:/_nds/TWiLightMenu/settings.ini.pokedaisy-backup` | TWiLight Menu++'s settings as they were before PokeDaisy first started a DS game |
| `sdmc:/pokedaisy/roms/pokedaisy-backups/` | A copy of each save before every start, the newest 10 per game |
| `sdmc:/pokedaisy/states/` | Save states |
| `sdmc:/pokedaisy/cheats/` | Cheats, one file per game |
| `sdmc:/pokedaisy/kits/` | Game kits: a `.pdkit` file for a game PokeDaisy doesn't know yet ([Game kits](https://pokedaisy.com/docs/game-kits/)) |
| `sdmc:/pokedaisy/games/` | What the companion keeps for each game: its own settings, shiny hunts and what it may show |
| `sdmc:/pokedaisy/settings.ini` | Your settings |
| `sdmc:/pokedaisy/log.txt` | What the last run did: attach it when you report a bug |

## Updating

With Wi-Fi on, PokeDaisy looks for a newer version when you open it and says so on the game list. Pick `UPDATE` and it downloads the new version, checks that it really comes from us and puts it in place, both for the `.3dsx` and the installed app. Then close PokeDaisy and open it again. `LATER` asks again the next time you open it.

You can also look yourself: in the library's `SETTINGS`, pick `VERSION`. Turn `BETA UPDATES` on there to be offered [beta versions](https://pokedaisy.com/docs/install/#beta-versions) too.

If the window has no `UPDATE` button, do it by hand: download the newer `pokedaisy.3dsx` and copy it over the old one in `sdmc:/3ds/`. Your games, saves, states and settings all live in `sdmc:/pokedaisy/` and stay as they are.

## If something's wrong

- **No sound:** `sdmc:/3ds/dspfirm.cdc` is missing. Do step 4.
- **PokeDaisy isn't in the Homebrew Launcher:** the file must be in `sdmc:/3ds/` and end in `.3dsx`.
- **A game isn't listed:** it has to be in `sdmc:/pokedaisy/roms/` or a folder inside it, and not zipped. Two files with the same name in different folders show once.
- **My save didn't load:** the save needs the game's exact name with `.sav` at the end. Every start copies the save to `sdmc:/pokedaisy/roms/pokedaisy-backups/` first, so an older copy is there if you need it.
- **It runs slowly:** an original 3DS or 2DS is slower than the New models. In the library's `SETTINGS`, keep `VIEW` on `SHARP 1.5x`, the lightest view: the `EXPAND` views draw more of the map and ask more of the console. On a GBA game, `GBA CORE` `AUTO` already plays it on `GPSP` there, an experimental core that runs faster on these models.
- **A game says only gpSP plays it:** an original 3DS or 2DS doesn't have room for a whole big game, so PokeDaisy reads it from the SD card as you play. Only `GPSP` can do that. The other cores play games up to 16 MB there. Press `X` on the game in the library and set `GBA CORE` to `AUTO`. Your save in the game carries over. Save states made on another core stay on the SD card, but `GPSP` can't load them.
- **The game didn't start:** the top screen says why, followed by your 3DS's memory. When you tell us, take a photo of the whole message or attach `sdmc:/pokedaisy/log.txt`.

Still stuck? [Tell us](https://pokedaisy.com/feedback/#bug) and attach `sdmc:/pokedaisy/log.txt`.
