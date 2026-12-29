---
title: Troubleshooting and FAQ
summary: Answers to the questions people ask most, from missing games and lost saves to silent music, achievements and what the app sends online.
section: help
order: 3
keywords: [help, faq, white screen, encrypted, decrypted, decrypt, problem, issue, bug, broken, fix, not working, missing, privacy, data, network, internet, offline, contact, report, discord, community, chat, support, log, logs, logcat, diagnostics, bug report, report code]
---

Something not working the way you expect? Start here. If your question isn't answered, see [the last section](#how-do-i-report-a-bug-or-ask-for-a-game) for how to reach us.

## A game doesn't show up in my library

Work through these in order:

- **Is the folder linked?** Tap `+` > `MANAGE ROMS FOLDERS` in the library (or open Settings > `FOLDERS` > `ROMS FOLDERS`) and check the game's folder is in the list, or one it sits in. If not, tap `ADD FOLDER`. Picking a folder needs Android's "All files access" for PokeDaisy; if Android asks, allow it and tap the button again. Only folders on the device's own storage or SD card work, not cloud folders.
- **Did it rescan?** The library looks for new games every time you open it. Tap the Refresh button (the circular arrow at the top of the library) to scan now; it tells you what it found.
- **Is it deep in subfolders?** The scan looks a few folders down, not forever. Move very deeply nested games up a level or two.
- **Is it a file PokeDaisy reads?** `.gba`, `.gb`, `.gbc` and `.nds` files, or one of those inside a `.zip` or `.7z`. Other archives and disc images aren't games it can play.
- **Is it a game the companion supports?** The linked folders only list Pokémon games: supported ones, plus unknown ones built on FireRed, LeafGreen, Emerald, Ruby or Sapphire (tagged `NOT SUPPORTED`, so you can still try them). Any other GBA or Game Boy game can be added with the **+** button in the library; PokeDaisy asks before adding a game the companion can't read.
- **Did you hide it?** Games you hid with `HIDE` stay out of the library. Open Settings > `GAME LIST` > `HIDDEN GAMES` and tap `SHOW` next to it.

See [Library](library.md) for more on folders and importing.

## The companion says NOT SUPPORTED

The game plays fine, but the companion doesn't recognise the file. Usually that means it's a version of a game or hack that isn't on the list, or a ROM that's been modified. Run the file through the [ROM check](https://pokedaisy.com/compatibility/#rom-check) to see why (the ROM stays on your device).

If it's built on one of the original GBA games, PokeDaisy may still read it by best effort, or ask you **WHICH GAME IS THIS?** If you'd like it supported properly, tap `ASK FOR SUPPORT`. All of this is explained in [Supported games](supported-games.md).

## The companion keeps showing LOADING

Right after a game starts, the companion has to work out which game it is and find its data. For the original games that's almost instant; a big hack can take a few seconds while its file is checked. When you resume a game, the companion shows your party and bag as you left them and swaps in the live data a moment later. The `DEX`, `GUIDE` and `CARD` tabs read the game's own tables, so they're the last to fill in.

If it stays on LOADING:

- Get past the title screen and into your save. Some games have nothing to read until then.
- Give it a moment longer. If something's wrong, a short message appears under LOADING after a while saying what it's waiting for.
- Check the game is supported (see above). A game the companion can't read shows NOT SUPPORTED, not LOADING, once it's sure.

## A DS game stays on a white screen

The DS ROM is most likely still **encrypted**. Many DS dumps keep the start of the game's code encrypted, and PokeDaisy has no console BIOS or keys to decrypt it, so the game never gets going. When you start one from the library, PokeDaisy warns you first (`ENCRYPTED DS ROM`).

Use a decrypted copy of your game instead: the usual DS ROM tools decrypt one in a moment, and every ROM hack comes decrypted already, which is why hacks play when the original game doesn't.

On a Chromebook with an Intel or AMD processor, every DS game stayed on a white screen before version 1.7.1, while GBA games played. Update to 1.7.1 or newer.

## A DS game stays on a black screen

If PokeDaisy says `INCOMPLETE DS ROM` when you start it, the file is smaller than the game it holds: part of the game was cut off when it was copied or patched, and the game stops on a black screen once it needs that part. Get a complete copy of your game. A trimmed copy, cut to the end of the game's own data, plays fine and doesn't get this warning.

## START doesn't open the menu in a DS game

The DS games open their menu with `X`. `START` only does it in the games whose own options have a button setting for that. If `X` does nothing on a computer, a Linux handheld or the Switch, look at `HOTKEYS` in PokeDaisy's own menu: a button used there never reaches the game.

## A 3DS game stops and says the graphics driver stopped it

Sometimes your device's graphics driver gives up partway through a 3DS game. Before version 1.7.1 the whole app closed when that happened. Now the game stops and PokeDaisy says so, and you can open the game again from the library.

Anything you saved inside the game is kept. Progress since your last in-game save or save state isn't, because the game's picture at that moment can't be trusted, so no resume state is made then. If it happens often in one place, try a lower `3DS RESOLUTION` (see [3DS games](3ds-games.md)).

## My saves didn't carry over after updating from an old version

Early versions of PokeDaisy had a different app id (the name Android knows an app by). It changed twice, from `com.pokedaisey.PokeDaiseyApp` to `com.pokedaisey.app` and then to `com.pokedaisy.app`, when the "Daisey" misspelling was fixed. To Android each of those is a different app, so a version with a new id starts empty, and your old games, saves, states and settings stay where the old one left them.

They're not lost. To bring them over:

1. Connect the device to a computer over USB (on Android 11 and newer, most file manager apps can't open these folders).
2. Find `Android/data/com.pokedaisey.app/files/` (or `Android/data/com.pokedaisey.PokeDaiseyApp/files/`) on the device's storage.
3. Copy its `roms` and `saves` folders into `Android/data/com.pokedaisy.app/files/`, the new app's folder (open PokeDaisy once first, so the folder exists).
4. Open PokeDaisy. Your games show up with their saves.

If you kept your games in a linked ROMs folder and your saves in a folder of your own (like RetroArch's), there's nothing to copy: link the same folders again in Settings > `FOLDERS`.

Once everything's there, you can uninstall the old app.

## It says the game itself has crashed

The message means the game's own code stopped, the way a cartridge can freeze, while PokeDaisy kept running. It's most common in ROM hacks and with cheat codes on. The game can't go on from there, so load a save state, or pick `RESTART GAME` in the companion's `SETTINGS` to start from your last save in the game. PokeDaisy never keeps a crashed game as the place to resume from. It can tell in GBA and DS games; the `BANANADS` core doesn't report it.

If it happens at the same spot again, turn cheats off and try once more, then [send a bug report](#bug-reports) right after the message.

## My game didn't resume where I left it

When a game opens, PokeDaisy normally puts you back exactly where you were. Before it does, it checks that your save file hasn't changed since that point. If it has (you played the same save in RetroArch, moved your saves folder, or copied a save in), resuming would put the old save back over the newer one. So PokeDaisy sets the old resume point aside and starts the game from your save file instead. Your newest save wins.

Two more reasons a game might start from its save:

- `RESUME GAMES` is off in Settings (in the `GAMEPLAY` group).
- You used `LOAD SAVE` in the game's library menu, which always starts from the save you picked.

> [!TIP]
> Every time a game starts, PokeDaisy copies its save first and keeps the last ten copies. If a save ever goes wrong, long-press the game and use `RESTORE BACKUP`. See [Saves](saves.md).

## The music goes silent when I fast-forward

That's `FF MUSIC` set to `STEADY` (the default) getting ready. Instead of speeding the music up into a squeak, `STEADY` plays a clean recording of the song at its normal tempo while the game races ahead. Those recordings are made from your ROM, one song at a time, the first time you play a game, and until a song's recording is ready it stays quiet while you fast-forward.

Play for a while and it fills in. If you'd rather always hear something, set `FF MUSIC` to `SPED-UP` (the game's own sound, faster) in either Settings screen. See [Fast-forward](fast-forward.md).

## The music plays, but battle sounds and cries are gone

The game is running faster than normal. Above `1×`, `FF MUSIC` on `STEADY` (the default) plays the song alone, without the game's own sounds. `GAME SPEED` is kept for each game, and the `SPEED CYCLE` hotkey changes it, so one press by mistake is enough to leave a game at `1.5×`.

Set `GAME SPEED` back to `1×` in the companion's `SETTINGS`, and turn fast-forward off if it's on. To hear every sound at a higher speed, set `FF MUSIC` to `SPED-UP`. In a Game Boy game on Android you can also keep `STEADY` and turn on `FF SOUNDS`, in `SPEED OPTIONS`.

## The game feels choppy or the device runs hot

Turn on `FPS / CPU` (Settings, `GAME SCREEN` group) to see what's going on. At normal speed it should read about 60. Tap the readout for more detail, including late frames, audio underruns, battery temperature and whether the device is throttling.

If it's below 60 or stutters:

- Set `SMOOTHING` to `OFF` and `FILTER` to `NONE` under `SHADERS`, then add them back one at a time.
- The first time you play a game with `FF MUSIC` on `STEADY`, PokeDaisy records its music in the background, which keeps a second processor core busy for a while. It's capped, but on a small device you may notice the heat. `SPED-UP` or `OFF` skips it.
- Close other apps running in the background, and check the device isn't in a battery saver mode.

If it reads 60 but movement still looks uneven, look at the `SCREEN` line in the panel. `VSYNC` means each frame is timed to your screen's refresh, which is the smoothest. `TIMER` means a clock times them instead, which can look a little less even:

- `TIMER (AUDIO)`: the sound kept running out, so PokeDaisy switched to the clock to keep it playing. It tries the screen's timing again after a minute, then waits longer each time it has to switch back.
- `TIMER (SCREEN)`: your screen's refresh didn't come at a steady pace, as on some devices. PokeDaisy goes back to the screen's timing once it does.

If it stays on `TIMER`, tell us your device on the [feedback page](https://pokedaisy.com/feedback/) along with what the line says.

If the picture runs fine but your buttons react late, for example nothing happens for a moment after `FIGHT`, set `LIGHT COMPANION` to `ON` (Settings, `GAME SCREEN` group, `DISPLAY OPTIONS`). See [Light companion](screen.md#light-companion-for-slow-devices).

## Achievements won't unlock

Check these:

- **Are you signed in?** Sign in on the top screen: Settings > `RetroAchievements`. The companion can't sign you in (the bottom screen has no keyboard).
- **Does your ROM have a set?** Achievements only work for the exact ROM the RetroAchievements site knows. Long-press the game in the library and open `INFO`: its RetroAchievements section says whether there's a set for that file. Most ROM hacks don't have one.
- **Is a cheat on?** While any cheat is loaded, achievements pause. Turn cheats off and they carry on. See [Cheats](cheats.md).
- **Softcore only.** PokeDaisy earns achievements in softcore mode. Hardcore isn't available in PokeDaisy.
- **Offline?** Without a connection, PokeDaisy keeps trying in the background.

More in [Achievements](achievements.md).

## The app won't update

When PokeDaisy finds a new version, it downloads it and opens Android's installer. If that doesn't work:

- **Allow installing apps.** The first time, Android asks you to let PokeDaisy install apps ("Install unknown apps"). Allow it, then go back and tap the update again. A download that already finished is reused, so it won't download again.
- **Same signer, newer version.** Android only installs an update over the app you have if both come from the same place. If you built PokeDaisy yourself or installed a copy from somewhere else, the official update won't go over it. You'd have to uninstall first, and uninstalling deletes everything in PokeDaisy's own folder, so copy your `saves` (and `roms`, if you imported games) out of `Android/data/com.pokedaisy.app/files/` before you do.

You can always get the newest version by hand from the [download page](https://pokedaisy.com/#download), and check for one any time with Settings > `VERSION`.

## The companion is on the wrong screen

On a device whose main display is the bottom one, the game ends up on the bottom and the companion on top. Turn on `SWAP SCREENS` (Settings, `SCREENS` group, on either screen) and they trade places. See [Devices](devices.md).

If the companion has disappeared from its screen entirely, you may have tapped `CLOSE COMPANION`. Tap the game, then press BACK to bring it back.

## What does PokeDaisy send over the internet?

PokeDaisy has no ads and no tracking. Your games and saves never leave your device. It only goes online for these:

- **Update check.** It asks PokeDaisy's website for the newest release when you open the library (and when you tap `VERSION`), and downloads it only if you say so. The Switch and PS Vita versions don't: they never go online.
- **The manual.** `HELP` loads this manual from the PokeDaisy website and keeps a copy for reading offline.
- **Cover art**, only if you add your own key under Settings > `COVER ART`: from SteamGridDB and RetroAchievements. To find a game's art, RetroAchievements is asked by the ROM's fingerprint (its MD5, or for a DS game the fingerprint RetroAchievements uses for DS carts), never the file.
- **ScreenScraper**, only if you sign in: each game's name, size and fingerprints (CRC, MD5, SHA-1; on a computer the SHA-1 alone), to find its media, sent with your screenscraper.fr username and password.
- **RetroAchievements**, only if you sign in. Opening a game's `INFO` in the library also asks RetroAchievements whether there's an achievement set for that ROM, by its fingerprint.
- **Crash reports**, only if you turn `CRASH REPORTS` on (it's off until you do; the app asks once, after a few days). A report holds the device model, the Android or iOS version, the game that was open and where the app crashed.
- **Bug reports**, only when you tap `SEND` in `SEND A BUG REPORT` (on Steam Deck, Linux, Windows and Mac, when you say yes to it, or after a crash with `CRASH REPORTS` on `ALWAYS`): the report described in [Bug reports](#bug-reports), kept 90 days.
- **Discord status**, only on a computer and only if you turn `DISCORD STATUS` on: the game's name and the time you started go to the Discord program on that computer, which shows them on your profile. See [Discord status](discord-status.md).
- **Sharing a best effort match**, only if you tap `SHARE` when asked. The window lists every value sent: the ROM's SHA-1, size, game code and revision, the game it was read as and how well, and the app version. No file name, account or device details.

The play time the library uses to ask for support once ([Supporting PokeDaisy](library.md#supporting-pokedaisy)) never leaves your device either.

On the PokeDaisy website: the ROM check reads your file in your browser and never uploads it. The site counts visits and downloads anonymously, with no cookies, accounts or ads. The feedback form stores what you write, and a way to reach you only if you give one, so the developer can read it and answer. Nobody else can read it back, and your contact is never posted anywhere.

`ASK FOR SUPPORT` doesn't send anything by itself: it opens the game request form in your browser, which you can read before you send it.

## How do I report a bug or ask for a game?

- **Something went wrong in the app?** Open Settings > `SEND A BUG REPORT` (on the top screen, or in the companion's `SETTINGS` while you play), pick what went wrong and tap `SEND`. You get a short code like `PD-7KQ3MX`, already copied: paste it in your message on Discord or in the bug form on the feedback page, with what happened. See [Bug reports](#bug-reports) for what a report holds.
- **Want help, or not sure it's a bug?** Ask on [PokeDaisy's Discord](https://discord.gg/vcmyKZZV5q) (Settings > `DISCORD` opens it). It's also the place for ideas and a chat.
- **Report a bug, ask for a game or share an idea** on the [feedback page](https://pokedaisy.com/feedback/). No account needed.
- **Want a game supported?** See if it's on the [game requests](https://pokedaisy.com/game-requests/) first and upvote it there: the games with the most votes, from the site, the request form, Discord, GitHub, GitLab and Reddit together, come first. No account needed, one vote per game.
- **For a game the companion doesn't read,** `ASK FOR SUPPORT` on the companion's NOT SUPPORTED page (or in the game's library `INFO`) fills in the details we need.

For a bug, it helps a lot to say which device you have, which game and version, what you did and what happened instead. Never attach a ROM: a file name and the SHA-1 from the game's `INFO` are enough.

## Bug reports

PokeDaisy keeps a log of what it does while you play: which game started, the settings it used, how fast frames went, and any errors. It stays on your device, the newest few sessions only, until you send it. Settings > `SEND A BUG REPORT` turns it into a report for us:

- **`WHAT WENT WRONG?`** Pick the closest: `PICTURE`, `SOUND`, `CONTROLS`, `CRASH OR FREEZE`, `SAVES` or `SOMETHING ELSE`.
- **`IN YOUR WORDS`** (top screen only) A line about what happened and what you did just before. Optional, but it helps.
- **`PICTURES OF THE GAME`** (in the companion while a game is open) Adds pictures of both screens as they are when you tap `SEND`.
- **`WHAT'S SENT`** shows the report's text before anything goes.
- **`SEND`** uploads it and shows its code, copied for you to paste. With no connection it waits and goes out the next time the app starts; its code shows on the same page then. The codes you've sent are listed under `YOUR REPORTS`; tap one to copy it again.
- **`SHARE FILE`** (top screen) makes the same report as a `.zip` and opens the system's share menu, to attach it yourself anywhere.

A report holds the device's model, its Android or iOS version, screens and controllers, the app's version and settings, the game that's open (its name, file name and fingerprint), the log of your last few sessions (with the cheat codes that were on, not their names) and, if PokeDaisy crashed or stopped answering, where in the app it was. Folder names on your device are hidden, and so are anything that looks like an email address, a password or a key. It never holds your saves, your sign-ins or the games themselves. Reports are kept 90 days, then deleted, and only the developer can read them.

If the picture stops following the game (the game keeps running behind a frozen or one-color screen), PokeDaisy notices, notes everything about it in the log and says so on screen. Sending a report right then is the most useful thing you can do.

### The detailed log

`DETAILED LOG`, right under `SEND A BUG REPORT`, makes the log say more about what led up to a bug: the tabs, pages and menus you opened, the shortcuts and quick menu actions you used, the messages the app showed, the app going to the background and coming back, what the companion could read from the game, and errors the app got over without telling you.

It's on by itself in a [beta](install.md#beta-versions) and off in a full version, until you pick. If we ask for it, turn it on, make the bug happen again, then send a report.

It follows the same rules as the rest of the log: it stays on your device until you send a report, and it never holds your saves, your sign-ins or the games themselves. It can name a game file the app had trouble with.

### On Steam Deck, Linux and Windows

The desktop version keeps a log of your last few sessions too, in the `logs` folder inside its data folder. If PokeDaisy closes unexpectedly, it notes where it stopped, and the next time it starts the game list asks `POKEDAISY CLOSED UNEXPECTEDLY` with `SEND A BUG REPORT`, `ALWAYS SEND THEM` and `NOT NOW`. `SETTINGS` > `CRASH REPORTS` holds the answer for every crash: `ASK`, `ALWAYS` or `OFF`. You can also send one any time from the game list's `SETTINGS` > `SEND A BUG REPORT`. When you say yes, it asks `WHAT WENT WRONG?`: type a few words about it (the game, what you pressed, what you saw) and press Enter to send, or Esc to send nothing. Enter on an empty line sends the report without words.

The report holds your device's name, the system and its version, the screens and controllers, the program's settings and the log of your last sessions, with your user folder's name hidden. It never holds your saves, your games, your SteamGridDB key or your ScreenScraper account, and it goes out only when you say yes or have `CRASH REPORTS` on `ALWAYS`. Its code is copied for you, ready to paste in Discord or the feedback form, and it stays on the `SEND A BUG REPORT` row until you close PokeDaisy. If it can't be sent (no network, or no `curl` on a Linux system), the report is left as `report.zip` in the `logs` folder and the game list says so: attach that file to your message instead.

Sending uses your system's `curl`. Where there is none (some handhelds), PokeDaisy says so and leaves the report as `report.zip` in the same `logs` folder, for you to attach yourself.

