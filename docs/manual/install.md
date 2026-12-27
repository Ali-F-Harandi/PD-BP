---
title: Install and first setup
summary: Download the app, install it, go through the five setup steps and keep it up to date.
section: start
order: 2
keywords: [download, apk, sideload, 32-bit, armv7, older tablet, setup, first time, onboarding, permission, storage, update, upgrade, new version, unknown sources, wizard]
---

PokeDaisy isn't on the Play Store. You install it from [its website](https://pokedaisy.com/) as an APK file, and the app then keeps itself up to date. The whole thing takes a few minutes.

## Download and install the APK

1. On the device, open the [Android download on PokeDaisy's site](https://pokedaisy.com/#download-android) in a browser.
2. Tap `PokeDaisy-<version>.apk` to download it. The same file works on every device, including older tablets running a 32-bit Android. The device needs an ARM processor, as nearly every Android phone, tablet and handheld has: on a PC running Android the app may open, but games can't start.
3. Open the downloaded file (from the browser's download notice, or your file manager's Downloads folder).
4. If Android says it isn't allowed to install apps from this source, tap through to its settings, allow it for your browser or file manager, and go back. Then tap **Install**.
5. Open PokeDaisy.

> [!NOTE]
> PokeDaisy comes with no games. You'll need your own ROMs, dumped from cartridges you own.


If you keep your apps in Obtainium, it can install PokeDaisy and keep it up to date instead: see [Install and update with Obtainium](obtainium.md).
## First-time setup

The first time you open PokeDaisy with an empty library, it shows `WELCOME TO POKEDAISY`. Tap `GET STARTED` for a few short steps, numbered in the corner (`1 / 6` and on). Every step is optional. The button at the bottom right says `SKIP` until you've chosen something, then `NEXT`, and `DONE` on the last step. `BACK` goes to the previous step. With a controller, L and R go a step back and forward too.

Everything you pick here can be changed later in Settings, so don't overthink it.

PokeDaisy starts in your device's language if it has it, and in English if not. To pick another, use the `LANGUAGE` button on the welcome page. It shows each language by its own name.

The app is light or dark like your device. To pick one yourself, use the `DARK MODE` buttons on the welcome page: `AUTO`, `ON` or `OFF`.

### Had PokeDaisy before?

Coming from another device, or putting PokeDaisy back after removing it? If you exported your settings before (Settings > `APP OPTIONS` > `SETTINGS FILE` > `EXPORT`), tap `IMPORT SETTINGS FILE` on the welcome page and pick that file. Every setting comes back at once, setup is done, and the app starts again on your library. See [Move your settings to another device](#move-your-settings-to-another-device).

### Step 1: your ROMs folders

If you keep your games in folders (say `ROMs/gba` and `ROMs/nds`), point PokeDaisy at them here. Tap `CHOOSE FOLDER` and pick a folder, then `ADD FOLDER` for each other one. PokeDaisy looks through them (`LOOKING FOR GAMES…`), then lists what it found under `FOUND 3 GAMES` or similar. `REMOVE` beside a folder takes it off again.

While PokeDaisy is looking for games, wait for the scan to finish before going back or continuing setup.

Pick just the folders your games are in rather than one big folder of everything: there's less to look through, so it's quicker.

Games in these folders are played right where they are: nothing is copied. Every time you come back to the library, the folders are checked again for new games, so adding a game later is a matter of dropping it into one.

Skip this step if you'd rather add games one at a time with the `+` button in the library. [Your game library](library.md) explains both ways.

![Setup's ROMs step: YOUR ROMS FOLDERS, with a tip to pick just the folders with your games and a CHOOSE FOLDER button](shots/setup-roms.png "Step 1: link your ROMs folders")

### Step 2: game saves

This decides where your save files go. Your choices:

- `KEEP THEM IN POKEDAISY` (the default): saves go in the app's own folder.
- **A folder that already has saves in it.** PokeDaisy lists any folder it finds with `.sav` or `.srm` files, with how many saves are in each: your ROMs folders (and a `saves` folder inside each), and RetroArch's save folders (such as `RetroArch/saves/mGBA` or `RetroArch/saves/gpSP`) on the device and an SD card.
- `CHOOSE ANOTHER FOLDER…` to pick any other folder.

If you already play these games in another emulator, pick its save folder and carry on with the same saves. A game finds its save by the ROM's file name, so `Pokemon Emerald.gba` uses `Pokemon Emerald.sav` (or `.srm`). [Saves, backups and save states](saves.md) has more on sharing saves.

![Setup's saves step: GAME SAVES, with KEEP THEM IN POKEDAISY and a RetroArch save folder offered with its number of saves](shots/setup-saves.png "Step 2: pick where saves go")

### Step 3: game buttons

This page shows which of your device's buttons presses each GBA button. Check A and B first: some devices print them the other way round from what you'd expect. If anything's off, tap that GBA button's row and press the button you want for it, right there on the page. `CANCEL`, or `BACK`, leaves it as it was.

![Setup's buttons step: GAME BUTTONS, listing each GBA button with the device key bound to it](shots/setup-buttons.png "Step 3: check your buttons")

![The same step with GBA B waiting for a button: PRESS A BUTTON… on its row and CANCEL under it](shots/setup-buttons-capture.png "Tap a row and press the button you want")

### Step 4: game media

`GAME MEDIA (OPTIONAL)` signs you in to ScreenScraper.fr, a free site with box art, screenshots, title screens, logos, videos and each game's story. Type your screenscraper.fr username and password and tap `SIGN IN`; `NO ACCOUNT? SIGN UP` opens its site to make one. PokeDaisy then fetches them for your whole library (see [Game media from ScreenScraper](library.md#game-media-from-screenscraper)). Skip it now and sign in any time in Settings > `ScreenScraper`.

### Step 5: cover art

The library looks much better with box art. Covers come from two free services, and each needs a key you get from your own free account:

- **RetroAchievements** box art: tap `OPEN RetroAchievements`, copy your **Web API key** from the page that opens (it's on your RetroAchievements settings page) and paste it in the box beside the button.
- **SteamGridDB** icons, for games RetroAchievements has no art for: tap `OPEN SteamGridDB`, copy your API key and paste it in the box beside that button.

One key is enough. Tap `SAVE` and PokeDaisy fetches covers for your games (`FETCHING…`). Skip it now and add a key any time in Settings > `COVER ART`.

![Setup's cover art step: COVER ART (OPTIONAL), with a key box for RetroAchievements and one for SteamGridDB](shots/setup-covers.png "Step 5: add cover art keys")

### Step 6: make it yours

`MAKE IT YOURS (OPTIONAL)` has the simplest choices right there. Tap one and the app changes at once:

- `VIEW`: `RETRO` (pixel art) or `MODERN` (smooth and round).
- `FONT SIZE`: `SMALL`, `MEDIUM` or `LARGE`.
- `THEME`: the first few color themes. The rest are in Settings, in the `LOOK` group.

`CUSTOMIZE`, beside the title, walks you through everything else about the look, one question at a time, with a preview of each answer (see [Customize: the look, step by step](screen.md#customize-the-look-step-by-step)). When you're done there, setup is back on this step. Happy with it as it is? Tap `DONE`: all of it can be changed later in Settings > `LOOK`.

![Setup's last step: MAKE IT YOURS (OPTIONAL), with RETRO and MODERN, font sizes, colors and a CUSTOMIZE button](shots/setup-look.png "Step 6: make it yours")

### Move your settings to another device

Your settings can go into one file to keep: handy before removing the app, or to set up a second device the same way. Open Settings > `APP OPTIONS` > `SETTINGS FILE`:

- `EXPORT` saves a file (named like `pokedaisy-settings-2026-11-23.json`) wherever you pick: Downloads, an SD card, a cloud folder.
- `IMPORT` reads one back. Your settings on this device are replaced by the file's, then the app starts again.

The file holds your options, game buttons, hotkeys, cheats, the names you gave your games, your favorites and your folders. A folder the new device doesn't have is left at its default. Sign-ins and keys (RetroAchievements, cover art keys) are never put in it, so sign in again after an import. Your games, saves and save states aren't in it either: copy them over yourself, or keep your saves and save states in folders of your own (see [Saves, backups and save states](saves.md)).

On the 3DS and the PS Vita it's in the library's `SETTINGS`, in the `APP` group: `EXPORT` writes the file into the PokeDaisy folder (`pokedaisy-settings-` and the day's date, `.txt`), and the files there are listed under it, newest first, with `BEFORE THE LAST IMPORT` last to go back. Copy one into another console's PokeDaisy folder and pick it there. It holds the settings, each game's own settings, the built-in cheats and your cheat files; never your games, saves or save states. The Android app reads only its own kind of file.

### Run setup again

Open Settings (`SETTINGS` in the library, down the left or along the bottom) and tap `APP OPTIONS` at the bottom, in the `APP` group, then `RUN SETUP`. Setup opens over the library; `BACK` on the first step takes you back to Settings.

## All files access

When you pick a folder (a ROMs folder, a saves folder, a game's own save folder), Android 11 and newer first ask you to allow PokeDaisy **All files access**. The app needs it to open games and saves by their path, wherever they are on the device, so it can play games from your folder without copying them and write saves where another emulator will see them.

Android opens its own page for it: turn it on and come back. Setup picks up where you left off.

If you don't allow it, PokeDaisy still works: import games with `+` and keep saves in its own folder.

> [!NOTE]
> Only folders on the device's own storage and SD card work. Cloud folders from a file picker (Google Drive and the like) can't be linked.

## After setup

A couple of one-time windows may show up in the library over the next few opens:

- `NEW: EXPAND` offers to turn on EXPAND, which draws the map past the game's edges so the whole top screen is the game. `TURN ON` or `NOT NOW`; it's in Settings > `ASPECT` either way. See [Screen, aspect and shaders](screen.md).
- `CRASH REPORTS?` asks, once, whether the app may send a report when it crashes. It's off unless you say yes, and you can change it any time in Settings > `APP OPTIONS` > `CRASH REPORTS`.

Then pick a game and play. [Your game library](library.md) is the next page.

## Updates

PokeDaisy checks for a new version each time you open the library. When there is one, it shows `UPDATE AVAILABLE` with what's new:

- `UPDATE` downloads the new APK and opens Android's installer. Tap **Update** there. If Android asks to allow installs from PokeDaisy, allow it and go back.
- `RELEASE PAGE` opens the release on PokeDaisy's releases page.
- `LATER` puts it off until the next time you open the library.

Updating keeps everything: your library, saves, states and settings.

The first time you open the library after an update, `WHAT'S NEW` shows the main changes in that version, once. `RELEASE PAGE` opens the full notes on the website and `OK` closes it.

![The UPDATE AVAILABLE window in the library, with release notes and LATER, RELEASE PAGE and UPDATE buttons](shots/library-update.png "An update offer")

To check right now, open Settings and tap `VERSION` (in the `APP` group). It shows the version you have, and tapping it looks for a newer one.

> [!TIP]
> If an update keeps downloading but never installs, check that PokeDaisy is allowed to install apps (Android's settings, **Apps**, PokeDaisy, **Install unknown apps**). [Troubleshooting](troubleshooting.md) has more.

### Beta versions

Before a version goes out to everyone, it comes out as a beta (and then a release candidate, a beta that's nearly done) for a few days, so problems on devices like yours show up early. Anyone can try them: turn on Settings > `BETA UPDATES` (in the `APP` group) and the update offer includes betas too. It's there on Android, iPhone, computers, Linux handhelds and the 3DS.

- A beta can have bugs the full version won't. Your saves are kept the same way, but it's a good idea to keep a backup of the games you care about.
- Tell us what you find in the PokeDaisy Discord: pick the beta tester role to see the beta channels. Turning on `CRASH REPORTS` helps a lot too.
- If something goes wrong, Settings > `SEND A BUG REPORT` right after helps the most: in a beta the [detailed log](troubleshooting.md#the-detailed-log) is on, so the report shows what led up to it.
- Turning `BETA UPDATES` off doesn't take you back. You stay on the beta you have until the full version comes out, and then you get that as usual.
- If you install a beta by hand, `BETA UPDATES` is on for you until you turn it off.
