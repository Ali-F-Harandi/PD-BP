---
title: Saves, backups and save states
summary: Where your saves live, how they're protected, how to share them with RetroArch, and how save states, resume and rewind work.
section: start
order: 5
keywords: [save file, sav, srm, savestate, saveram compression, compressed save, quicksave, quick save, load state, slot, backup, named backup, name a backup, keep a backup, restore, retroarch, sync, syncthing, resume, continue, rewind, undo, lost save, progress]
---

Your progress lives in two kinds of files. The **save file** is what the game writes when you save in the game's own menu: a standard `.sav` or `.srm`, the same as mGBA and RetroArch use, so you can carry it between emulators. **Save states** are snapshots of the whole moment, taken by PokeDaisy at any time, even mid-battle.

This page covers both, and how PokeDaisy keeps your save file safe.

## Your save file is protected

Losing a 40-hour save is the worst thing an emulator can do, so PokeDaisy is careful with it:

- **A backup every time you start a game.** Before the game opens its save, PokeDaisy copies it into a `pokedaisy-backups` folder next to the save. It keeps the newest 10 different copies for each game, and only makes a new one when the save has changed. You can change all of this in Settings > `FOLDERS` > `SAVE BACKUPS` (see [Change how backups are kept](#change-how-backups-are-kept)).
- **Resuming never overwrites a newer save.** When a game picks up where you left off, PokeDaisy first checks the save file hasn't changed since. If it has (you played it in RetroArch, copied in another save, or moved your saves folder), the old snapshot is set aside and the game starts from the save file instead.
- **A save in progress always finishes.** If you leave the game while it says it's saving (HOME, the recent apps screen, `CLOSE GAME`), PokeDaisy lets the save finish before it stops the game, so swiping PokeDaisy away right after can't leave a half written save behind.
- **Loading another save keeps the old one.** `LOAD SAVE` renames your current save to a dated copy before putting the new one in place.

## Where your saves live

A game finds its save by the ROM's file name: `Pokemon Emerald.gba` uses `Pokemon Emerald.sav` (or `.srm`). For a zipped game, it's the name of the ROM inside the archive, the same as RetroArch.

PokeDaisy looks for a game's save in this order, and uses the first place that has one:

1. **The game's own save folder**, if you gave it one (`SAVE FOLDER` in its library menu).
2. **The saves folder**: PokeDaisy's own, or the one you picked in setup or Settings.
3. **The `ALSO LOOK IN` folders**, in the order you added them.

If none of them has a save yet, the game's first save goes into the saves folder (or its own folder, if it has one). Only the folders themselves are looked in, never the folders inside them.

A DS game looks in one more place first: the folder its ROM is in, where melonDS and other DS emulators keep a game's save. A `.sav` next to the ROM wins over the saves folder. A DS game with no save yet starts one in the saves folder you picked; if you haven't picked one, it goes next to the ROM, when PokeDaisy can write there. So if you move a DS game's save into the saves folder, move it rather than copy it: a copy left next to the ROM is the one the game keeps playing and saving. The game's `INFO` in the library shows which save file it uses.

### Change the saves folder

Open Settings > `FOLDERS` > `GAME SAVES`. You'll see the current folder and the saves in it:

- `CHANGE FOLDER` picks another folder.
- `USE DEFAULT` goes back to PokeDaisy's own folder, `Android/data/com.pokedaisy.app/files/saves/`.
- `COPY PATH` copies the folder's path, handy for a file manager.

Changing the folder doesn't move any saves. Copy them over yourself if you want them in the new place.

If the game screen says `Can't write the save to` and a folder's name as a game starts, Android lets PokeDaisy read that save but not change it, so nothing you save in the game is kept. Close the game, then give PokeDaisy access to all files in Android's settings, or pick another folder.

On a few devices Android never makes PokeDaisy's own folder. PokeDaisy then keeps its saves, states and covers inside the app itself, where a file manager can't reach them. To have your saves where you can see them, pick a folder of your own with `CHANGE FOLDER`.

![The FOLDERS page: a row each for ROMS FOLDERS, GAME SAVES, ALSO LOOK IN, SAVE BACKUPS and SAVE STATES](shots/settings-folders.png "FOLDERS: a page for each kind of folder")

### Share saves with RetroArch

To keep playing the same saves in RetroArch and PokeDaisy, add RetroArch's save folders in Settings > `FOLDERS` > `ALSO LOOK IN` with `ADD FOLDER`. RetroArch often keeps one folder per core, so add each one you use, for example `RetroArch/saves/mGBA` and `RetroArch/saves/gpSP`.

A save found in one of those folders is played and written right there, so RetroArch keeps seeing your latest progress. `REMOVE` takes a folder off the list.

If RetroArch's SaveRAM Compression is on (Settings > Saving), its `.srm` files are packed much smaller than the game's save. PokeDaisy unpacks such a save the first time it opens it, after keeping a copy of the packed file with your backups, and RetroArch reads the unpacked one just as well. `LOAD SAVE` takes packed saves too. A few newer RetroArch builds pack saves in a way PokeDaisy can't read yet: then the game doesn't start and the save is left as it is, and turning SaveRAM Compression off in RetroArch (then saving there once) fixes it.

> [!WARNING]
> If a game has a save in the saves folder *and* in an `ALSO LOOK IN` folder, the saves folder's copy wins. Keep one copy of each save to avoid surprises.

If you sync your saves between devices (with Syncthing, say), it's fine to point PokeDaisy at the synced folder. Since only the folder itself is looked in, old copies kept in a folder inside it (like Syncthing's `.stversions`) are left alone.

### Give one game its own folder

Sometimes only one game should use another folder, such as a hack you play in another emulator. Long-press it in the library, tap `SAVE FOLDER` and pick the folder.

If that folder has no save for the game yet, your current save is copied there (copied, not moved: the old file stays where it was). From then on, the game reads and writes its save in that folder. `DEFAULT SAVE FOLDER` in the same menu sends it back to the usual folders.

A 3DS game is different: its save stays in PokeDaisy's own folder, and the folder you pick gets a copy of it you can edit (see [3DS games](3ds-games.md#a-copy-you-can-edit)).

## Backups and RESTORE BACKUP

Backups go into a `pokedaisy-backups` folder beside the save, named after the game with the date and time, like `Pokemon Emerald.backup-20261007-233512.sav`. Since they sit next to your saves (not hidden in the app), a file manager reaches them, and they stay even if you uninstall PokeDaisy.

To bring one back, long-press the game in the library and tap `RESTORE BACKUP`. Pick a backup by its date and time, tap `RESTORE`, then confirm with `LOAD`. Your current save is kept as a dated copy first, so restoring is never a one-way trip.

### Name a backup to keep it

Dated backups make way for newer ones. One you give a name stays until you delete it, however many come after it.

![RESTORE BACKUP for a game: NAME A NEW BACKUP at the top, two named backups with their dates, then the dated ones](shots/library-backups.png "RESTORE BACKUP")

In the game's `RESTORE BACKUP`:

- `NAME A NEW BACKUP` copies your save as it is now. Type a name, like "Before the last gym", and tap `SAVE`.
- To keep one of the dated backups, tap it, then `KEEP WITH A NAME`.
- Named backups are at the top of the list. Tap one to `RESTORE`, `RENAME` or `DELETE` it. Deleting a backup never touches the game's own save.

A name can be up to 32 characters. It's part of the backup's file name, in a `named` folder inside the backups folder, so you can tell your backups apart in a file manager too. They don't count toward `KEEP PER GAME`, and you can name one even with `BACKUPS` off.

This works for every game in the library, 3DS games included, on Android, iPhone and iPad.

### Change how backups are kept

Open Settings > `FOLDERS` > `SAVE BACKUPS`:

- `BACKUPS` turns the backup at each start on or off. It's on unless you turn it off.
- `WHILE PLAYING` adds a backup every 15, 30 or 60 minutes of play, for long sessions. It's off unless you pick a time. Time with the game closed, in the background or asleep doesn't count, and a backup is only made when the save has changed since the last one. These backups count toward `KEEP PER GAME` like the others.
- `KEEP PER GAME` picks how many backups each game keeps: 1, 3, 5, 10 (the usual), 20 or 50. When a new backup is made, the oldest ones past that number are deleted.
- `CHANGE FOLDER` puts every game's backups in one folder of your choice, instead of a `pokedaisy-backups` folder beside each save. `USE DEFAULT` goes back to beside each save, and `COPY PATH` copies the folder's path.

Backups you already have stay where they are when you change the folder, and `RESTORE BACKUP` still lists them.

![The SAVE BACKUPS page: BACKUPS ON, KEEP PER GAME 10, and the backup folder under them](shots/settings-folders-backups.png "SAVE BACKUPS")

> [!WARNING]
> With `BACKUPS` off, nothing is copied when a game starts, so `RESTORE BACKUP` has nothing new to offer if a save goes wrong. Leave it on unless you back up your saves another way.

> [!TIP]
> Cheats can break a save. Since a backup is taken every time a game starts, you can always go back to how the save was before you turned one on.

## Load a save file

To use a save from somewhere else (an old save from another emulator, a friend's file), long-press the game in the library and tap `LOAD SAVE`. Pick the file, and PokeDaisy tells you what it's about to do before you confirm with `LOAD`:

- Your current save is renamed to `<game>.backup-<date and time>` next to it, so nothing is lost. If that name is already taken, a number is added so both copies are kept.
- The new file is written under the name the game reads.
- The next time you start the game, it starts from this save rather than picking up where you left off.

A DS save from DeSmuME or DraStic (`.dsv`) or from an Action Replay (`.duc`) loads as it is: PokeDaisy takes off what those add around the save. There's no need to convert it first.

Another emulator's save state (a DraStic `.dss`, for example) can't be loaded. Save inside the game in that emulator, then pick the save file it writes.

A GBA save from VisualBoyAdvance or My Boy! loads as it is too, and so do VisualBoyAdvance's GameShark exports (`.sps`, `.xps`, `.gsv`). PokeDaisy finds the save inside the file, whatever the emulator put before or after it. If the file isn't a save of the game you picked, it isn't loaded and your save stays as it was.

Some emulators write only half of a save when they're set to the wrong save type. PokeDaisy loads that half if it holds a whole save, and the confirmation says so: check in the game that it's your latest one.

For a game whose saves PokeDaisy can't check, the confirmation says when the file doesn't look like a GBA save.

An unreadable or oversized file is rejected before confirmation. Wait for the import result before starting a game or loading another save.

If replacing the save fails, PokeDaisy tries to put the old one back. If your storage prevents that, the error gives you the backup's name.

## Export a save file

To copy a game's battery save somewhere else (for another emulator, another device, or your own backup), long-press the game in the library and tap `EXPORT SAVE`. On iOS, `EXPORT SAVE` is also on the `TOOLS` tab.

Pick where to save the file, and PokeDaisy writes a copy of the game's `.sav` (or `.srm`) file there without touching your current save. For a 3DS game it's the game's own save file, `main`, the one `LOAD SAVE` takes back and other 3DS emulators use. If the game does not have an in-game save yet, PokeDaisy lets you know instead of creating an empty file.

## Resuming where you left off

With `RESUME GAMES` on (the default, in the `GAMEPLAY` group of Settings), closing a game saves a snapshot of the exact moment, and starting it again drops you right back there, mid-route or mid-battle. You don't even need to have saved in the game.

Turn it off if you'd rather every launch start at the title screen and load your in-game save, like a real cartridge. Coming back to a game you left open (after pressing HOME, say) still carries on where you were.

Putting your device to sleep mid-game is safe too. The game holds still on the exact frame and carries on from it the moment you wake the device, with nothing to reload. If Android closes the app while the device sleeps, that counts as closing the game: with `RESUME GAMES` on, you pick up from the moment it went to sleep.

`AUTO STATE` (under `RESUME GAMES` on the top screen's Settings) also takes that snapshot while you play, every 1, 5 or 10 minutes of play, so the app closing on its own or a flat battery loses at most those few minutes. It's off unless you pick a time, and it needs `RESUME GAMES` on. A DS or 3DS game can pause for a moment while its snapshot is written, since it's bigger than a GBA game's. It never replaces your last good snapshot until the new one is complete.

> [!WARNING]
> With `RESUME GAMES` off, closing a game loses anything since your last in-game save. `CLOSE GAME` and `RESTART GAME` in the companion's `SETTINGS` remind you.

## Save states

Save states are instant snapshots you can take and load at any moment: before a tough battle, before trying to catch something rare, before a choice you might regret.

### The STATES tab

The companion's `STATES` tab shows 10 slots (`SLOT 0` to `SLOT 9`), each with a screenshot of the moment and when it was saved. It isn't in the tab bar at first: find it under `MORE`, left of the gear, or put it in the tab bar with `TAB BAR`.

- `SAVE` under a slot saves the game into it, replacing what was there.
- `LOAD` puts the game back to that moment. Tapping a slot's screenshot does the same.
- Long-press a saved slot to delete it: its screenshot turns into `DELETE`, a tap asks `CONFIRM DELETE?`, and a second tap removes the slot. A tap anywhere else keeps it. Your game's own save is never touched.
- `UNDO SAVE` gives the last slot you saved over its previous contents back.
- `UNDO LOAD` takes you back to right before the last load.

The title shows the current slot, the one the hotkeys save to and load from.

Saving or loading a slot makes it your current slot. If a state cannot be saved, your previous copy stays available.
If PokeDaisy cannot keep the moment needed for `UNDO LOAD`, it leaves your game running instead of loading the slot.

After you import a save or restart a game, PokeDaisy keeps starting from that save until it has captured a new
resume point. An interrupted first launch cannot bring back an older slot automatically.

![The companion's STATES tab: UNDO SAVE and UNDO LOAD buttons above slot cards, each with a screenshot and SAVE and LOAD buttons](shots/companion-states.png "The STATES tab")

> [!NOTE]
> A save state holds the game's save file as it was at that moment, too. Loading an old state brings that older in-game save back with it. If that wasn't what you wanted, `UNDO LOAD` returns you to where you were, and your save was backed up when the game started.

In DS games a state only loads on the `DS CORE` it was saved with. If you changed the core, `LOAD` tells you which one to pick to get that slot back.

### Hotkeys for states

You can save and load without opening the tab:

| Hotkey | Default |
| --- | --- |
| `SAVE STATE` | SELECT + R1 (F1 on a keyboard) |
| `LOAD STATE` | SELECT + L1 (F2) |
| `UNDO SAVE` | F3 |
| `UNDO LOAD` | F4 |
| `SLOT NEXT` | ] on a keyboard |
| `SLOT PREV` | L3 ([ on a keyboard) |

Change them under `HOTKEYS` in Settings. See [Controls](controls.md).

The library's `INFO` for a game shows how many slots it uses.

### Every game's states in Settings

Settings > `FOLDERS` > `SAVE STATES` lists the games you have states for, each with the picture of its newest state, how many states it has and how much room they take. Tap a game to see all its states as pictures: the resume state (`RESUME`), each slot and `BOSS RETRY`'s. Tap a picture to see it large, with `DELETE` to remove that state. `DELETE ALL` removes every state of that game. Its save file is never touched.

### Move your save states

Save states are kept in the app's own folder (`Android/data/com.pokedaisy.app/files/states/`), which Android removes with the app. To keep them somewhere of your own, such as an SD card or a synced folder, tap `CHANGE FOLDER` on the `SAVE STATES` page and pick a folder. The states you already have move there, and new ones go there too. `USE DEFAULT` moves them back.

Each game gets a folder of its own inside it, with a `game.txt` naming the game. Close any game you're playing before you change the folder.

## Rewind

Walked into the wrong trainer, or picked the wrong move? With rewind on, you can hold a button and play the last 20 seconds or so backwards, then carry on from any point.

1. Turn on `REWIND` in Settings (top screen or companion, in the `FF / SPEED` group). It's off by default, since it uses some memory and a little battery while on.
2. Hold the `REWIND HOLD` hotkey to go back. Let go to play on from there.

On a keyboard, `REWIND HOLD` is R. It has no controller button until you pick one under `HOTKEYS` (see [Controls](controls.md)). The sound is muted while you rewind, and when you reach the oldest moment it keeps, the picture stops there.

Loading a save state starts a new rewind history. You cannot rewind from the loaded state into the timeline you left behind.

Rewinding never touches your save file: it only moves the game back in time, and whatever you saved in the game stays saved until the game saves again.
