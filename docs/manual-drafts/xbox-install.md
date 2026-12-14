---
title: Install on Xbox
summary: Play PokeDaisy on an Xbox in Dev Mode with your own games and saves.
section: start
order: 87
keywords: [xbox, series x, series s, dev mode, uwp, sideload, appx, certificate, device portal, usb drive, external drive, rom folder, save folder]
---

> DRAFT, not published. There is no official Xbox build yet (the UWP host in `windows/uwp/` is built by hand), so this
> page lives in `docs/manual-drafts/` and the manual doesn't list it. When an Xbox build ships: move this file back into
> `docs/manual/`, link it from `windows-install.md` ("On an Xbox in Dev Mode, see Install on Xbox") and README's
> Windows line, and drop this note.

PokeDaisy runs on an Xbox in Dev Mode. The game fills the TV and the companion sits beside it, as on Windows. The Xbox build is a preview: it is not in the Microsoft Store, and you install it yourself.

> [!WARNING]
> The Xbox build needs Dev Mode, a Windows PC and a certificate. It is not a plug-and-play download yet.

## What you need

- An Xbox Series X or Series S with Dev Mode enabled. Turning it on needs a Microsoft account and a one-time activation. Microsoft's Dev Mode page has the current steps.
- A Windows PC on the same network as the Xbox.
- `PokeDaisyUwpHost.appx`, signed with a certificate whose subject is exactly `CN=PokeDaisyHost`, and that certificate's `.cer` file.
- Your own games: `.gba`, `.gb`, `.gbc` or `.nds` files, unzipped.
- A controller.

The exact certificate and signing commands are in [the host's build notes](https://gitlab.com/pokedaisy/pokedaisy/-/blob/main/windows/uwp/README.md). If someone gave you the package, they should also give you the matching `.cer`.

## Install it

1. On the PC, open the Xbox Device Portal at `https://YOUR-XBOX-IP:11443` and sign in with the Xbox's Dev Mode account.
2. Open **Add your certificate**, choose the `.cer` file, and add it. Do this before the package, or the Xbox will refuse the package's publisher.
3. Open **Add package**, choose the signed `PokeDaisyUwpHost.appx`, and install it.
4. On the Xbox, open **PokeDaisy** from the apps list. The first start makes the data folders.

The package is `PokeDaisy.UwpHost_5wqf515wt4wy6`. Keep that identity and the certificate the same when you update: the package family name is what the Xbox keys the app's data by.

## Add your games and saves

On the Xbox, open the Device Portal's **File Explorer** and go to:

`LocalAppData\PokeDaisy.UwpHost_5wqf515wt4wy6\LocalState\PokeDaisy\UwpHost`

Put games in `roms` and battery saves in `saves`. Use the whole ROM file name plus `.sav` for a save, or the ROM name without its extension. Save states go in `states`. The library scans `roms` when it starts.

The host keeps its settings in `host.ini` in that folder. The desktop Windows build starts with its data beside the executable and can also choose folders from `SETTINGS` > `FOLDERS`.

## Choose a folder on another drive

An Xbox fills its internal storage quickly, and a USB drive is the easy place for a large game collection. You can keep games and saves on a drive and leave the app's own folder for settings.

1. Plug the drive into the Xbox. The browser shows the drives the app can read; if yours does not appear, try a plain USB drive formatted on a PC with exFAT or NTFS. A drive the Xbox formatted for games may keep its folders away from apps.
2. Open PokeDaisy and stay on the game list.
3. Open **SETTINGS**, then choose **ROMS FOLDER** or **SAVES FOLDER** under **FOLDERS**.
4. Pick the drive (a row such as **DRIVE E:**), then open the folders you want. Choose **USE THIS FOLDER** when you are in the right one. **B** goes up a folder. The `..` row is in every folder, including the top of a drive; there it opens the list of drives. **B** on the drive list closes the browser. The `DEFAULT` row above `..` puts the setting back to PokeDaisy's own folder. The top rows stay put while the folder list scrolls.

The game list reads the ROM folder again as soon as you choose it. Save states go in a `states` folder beside the save folder, so they stay on the same drive. The two folders are separate: you can keep games on the drive and saves in the app's folder, or both on the drive.

If the drive is not connected, the app cannot read the folder. Connect it and choose the folder again from **SETTINGS**. Changing a folder does not move or delete the games and saves already in the old one; copy them yourself if you want them on the new drive.

## Use the companion on another device

The Xbox build can show the companion in a browser on a phone, tablet or PC on the same network. The page is a second screen: it shows the companion while `WEB COMPANION` is on, whether or not the companion is open on the console, and taps work it without touching the game. Tap the tabs along the bottom to switch pages, and drag a list up or down to scroll it.

1. Open the `START+SELECT` menu and turn on `WEB COMPANION`. The game list's `SETTINGS` has the same row, in the `APP` group.
2. Note the address, such as `http://192.168.1.20:8422/`.
3. Open it in a browser on the other device.
4. That is all: the page is live as soon as the game starts, and it fills the browser window with the companion alone. You do not have to open the companion on the console. The console keeps the game, and a tap on the page works the companion without pressing a game button.

`EXPAND`, `ASPECT` and the `HUD` change the game picture on the console; the page always shows the companion.

The page has no password. Anyone on your network who knows the address can use the companion while it is on, so turn `WEB COMPANION` off when you are done. If the page is blank, start a game.

Your companion settings are kept in a `pokedaisy` folder inside the save folder. When the new save folder has none yet, PokeDaisy copies the old one there, so your settings come along. A save folder that already has its own keeps it.

## Updating

Install the newer appx signed with the same certificate and the same package identity. The Xbox updates it in place and keeps `roms`, `saves`, `states` and `host.ini`.

An appx signed with a different certificate is a different publisher and will not update the installed one.

## If something's wrong

- **The package will not install:** add the matching `.cer` first, and check that its subject is exactly `CN=PokeDaisyHost`.
- **The Xbox says the publisher does not match:** the appx was signed with a different certificate from the one you installed. Use the matching pair.
- **No games are listed:** the files must be right in `roms`, unzipped, and end in `.gba`, `.gb`, `.gbc` or `.nds`.
- **A save does not load:** put it in `saves` under the ROM's whole file name plus `.sav`, or the ROM's name without its extension.
- **The controller does nothing:** start the app with the controller connected, then reopen it.

The Xbox build is new. If it fails before the library opens, the Device Portal's app log has the reason; include it when you [tell us](https://pokedaisy.com/feedback/#bug).
