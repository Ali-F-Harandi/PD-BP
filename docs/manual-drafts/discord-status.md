---
title: Discord status
summary: How to show the game you're playing on your Discord profile, from the Windows, Mac and Linux programs.
section: player
order: 60
keywords: [discord, rich presence, status, activity, playing, show game, profile, friends see]
---

<!-- Into docs/manual once a build carries the app ID (linux/CMakeLists.txt's POCKET_DISCORD_APP_ID): without one the row
     is hidden. Its row in settings-reference.md and its words in synonyms.yml go with it. -->

On a computer, PokeDaisy can show your friends on Discord what you're playing. It's off until you turn it on.

Open `SETTINGS` in the game list and set `DISCORD STATUS` (in the `APP` group) to `ON`. While you play, your profile says
PokeDaisy and the game's name, with how long you've been in it. Close the game and it goes.

Discord's own program has to be running on the same computer. A page in a browser can't show it.

## What it shares

Only the name PokeDaisy knows the game by, and the time you started. A game it doesn't know shows as PokeDaisy alone, so a
file's name never goes out. Nothing about your save, your team or where you are in the game is sent. PokeDaisy talks to the
Discord program on your computer, not to a server of its own.

## Nothing shows

- Check that Discord's `Activity Privacy` settings let it share your activity.
- Discord can take a few seconds to pick up a new game.
- PokeDaisy looks for Discord again while you play, so you can start Discord after the game.
