---
title: Install on iPhone and iPad
summary: Add PokeDaisy's AltStore or SideStore source on an iPhone or iPad, add your games through the Files app, and keep it running.
section: start
order: 87
keywords: [ios, iphone, ipad, apple, ipa, source, source.json, sideload, sideloading, altstore, sidestore, sideloadly, apple id, developer mode, files app, refresh, expired, seven days, 7 days, app expired, untrusted developer]
---

PokeDaisy runs on iPhone and iPad too: Game Boy, Game Boy Color, Game Boy Advance and DS games, with the same library,
companion, `SETTINGS` and touch controls as on Android. It isn't on the App Store, so you install it through PokeDaisy's
AltStore and SideStore source (or directly from `PokeDaisy.ipa`). This page takes you from setup to your first game.

> [!WARNING]
> The iPhone and iPad version is new and in the betas for now, and some of Android's features aren't on it yet, 3DS
> games among them. If something goes wrong, [tell us](https://pokedaisy.com/feedback/#bug) which device and which game
> you used.

## What you need

- **An iPhone or iPad on iOS 16 or newer** (iPadOS 16 or newer).
- **A computer** (Windows or Mac) for the first install, and an Apple ID. A free one works.
- **Your own games.** PokeDaisy comes with no games. Use ROMs you dumped yourself from cartridges you own: `.gba`, `.gb`,
  `.gbc` or `.nds` files.

## Install with AltStore or SideStore

An app from outside the App Store has to be signed with your own Apple ID before the device runs it. AltStore Classic
and SideStore do that for you, renew it, and deliver new releases from PokeDaisy's source:

1. Install AltStore Classic (altstore.io) or SideStore (sidestore.io) on your device, following its own guide. AltStore
   needs AltServer running on your computer; SideStore needs a computer only for its first setup.
2. In AltStore Classic or SideStore, open **Browse > Sources > +** and add one of PokeDaisy's two sources (or tap
   **ADD TO ALTSTORE** on a [release's page](https://pokedaisy.com/releases/)):
   - **Releases:** `https://pokedaisy.com/downloads/latest/source.json`. You get each new release, never a beta.
   - **Betas:** `https://pokedaisy.com/downloads/beta/source.json`. You get the newest build, beta or release, so a
     release reaches you too once it's out.

   Add only one. To change, remove the one you have and add the other: it's the same app, so your games and saves stay.
   If you added a beta's own source before 1.7.0 (an address with `/dl/` in it), remove it: it never updates.
3. Open **PokeDaisy Builds**, install **PokeDaisy**, and sign in with your Apple ID when it asks. PokeDaisy appears on
   your Home Screen when it's done.
4. On iOS 16 or newer, the first time you open an app installed this way, iOS asks for **Developer Mode**: turn it on
   in **Settings > Privacy & Security > Developer Mode**, and restart when it asks.

### Install from the `.ipa` file

If you prefer to sideload the file directly, download `PokeDaisy.ipa` from the [release page](https://pokedaisy.com/releases/)
(or the [download section](https://pokedaisy.com/#download-ios) once a stable release carries it):

- **AltStore or SideStore:** put `PokeDaisy.ipa` in the Files app, open **My Apps**, tap **+** and pick `PokeDaisy.ipa`.
- **Sideloadly (Windows or Mac):** plug the device in, drop `PokeDaisy.ipa` on Sideloadly, enter your Apple ID and press
  **Start**. If iOS then says the developer isn't trusted, go to **Settings > General > VPN & Device Management**, tap
  your Apple ID and **Trust**.

## Keep it running

With a free Apple ID, an installed app runs for **seven days**, then won't open until it's signed again. AltStore and
SideStore renew it by themselves in the background (AltStore while AltServer is on the same Wi-Fi), or when you tap
**Refresh All** in **My Apps**. Renewing keeps your games, saves and settings. A paid Apple Developer account signs it
for a year.

A free Apple ID can have three sideloaded apps on a device at a time.

## Add your games

PokeDaisy's folder shows in the Files app, under **On My iPhone** (or **On My iPad**) > **PokeDaisy**:

- **From the app:** in the library, tap **+** and pick your games in Files. PokeDaisy copies each one into its `roms`
  folder.
- **From your computer:** copy them into `PokeDaisy/roms` with the Files app, or with Finder (a Mac) or iTunes (Windows)
  under the device's **Files** tab.

You can also open a `.gba`, `.gb`, `.gbc` or `.nds` file from anywhere in Files: tap it, or tap **Share** and pick
PokeDaisy. PokeDaisy copies it into its `roms` folder and starts it, and your own file stays where it is. A game that's
already running is saved and closed first.

Your battery saves are in `PokeDaisy/saves`, named after each game, the way RetroArch and mGBA name them: copy a save
there with the same name as its game to carry on with it, or use the game's **LOAD SAVE** in the library. Save states are
in `PokeDaisy/states`.

## Updates

PokeDaisy tells you on the game list when a newer version is out. `RELEASE PAGE` opens the page with what's new and the file; the update itself goes through AltStore or SideStore, because an iPhone app can't install itself. `VERSION` in `SETTINGS` looks for one now, and `BETA UPDATES` includes [beta versions](install.md#beta-versions).

When installed from the AltStore or SideStore source, updates appear in **My Apps** automatically when a new release is
published. Tap **Update**; your games, saves and settings stay. Back up your saves in Files before switching from an
Xcode-installed copy.

If you installed directly from `PokeDaisy.ipa`, install the new version's `.ipa` the same way over the one you have.

## Controls

Touch controls show over the game, and a Bluetooth controller (an Xbox, PlayStation or MFi pad) works as soon as it's
connected: the touch controls step aside while you play with it. Rebind its buttons in `SETTINGS > CONTROLS`, as on
Android: see [Controls](controls.md).

[Playing on iPhone and iPad](ios.md) has the rest: the screen upright and sideways, the keyboard's keys, where your files
are, and what isn't on iPhone and iPad yet.
