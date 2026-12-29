---
title: Supported games
summary: Which games the companion can read, how to check your ROM, and what happens with a hack or version PokeDaisy doesn't know.
section: help
order: 1
keywords: [hasep, russian, cyrillic, randomizer, randomized, randomiser, universal randomizer, upr, upr zx, nds, nintendo ds, platinum, heartgold, soulsilver, black, unova, gen 5, purered, pureblue, purergb, compatibility, compatible, rom hack, hacks, version, sha1, sha-1, checksum, unsupported, best effort, partially supported, request]
---

Any GBA, Game Boy or DS game plays in PokeDaisy. "Supported" is about the companion on the bottom screen: to show your party, bag, map and battles, it has to know exactly which game you're running and where that game keeps its data. A game it doesn't know still plays fine on the top screen; the companion shows a notice instead of your party.

## What's supported

**The original Game Boy Advance games:**

- Pokémon FireRed, LeafGreen, Emerald, Ruby and Sapphire.
- The English (USA / Europe) releases and the Spanish, German, French, Italian and Japanese ones, every revision.
- English FireRed (both revisions) and Emerald also count when you've run them through Universal Pokemon Randomizer ZX (version 4.6.1), with any settings and any seed. The library calls them "Pokémon FireRed (Randomized)" and "Pokémon Emerald (Randomized)". The companion reads what the randomizer changed from your ROM: each Pokémon's types, the moves' power and type, the type chart, the trainers' teams, the wild Pokémon, evolutions, learnsets and TMs, and the items lying around. The [guide](guide.md#randomized-games) leaves out what it can't know. A randomized copy of another game, or one made with another randomizer, isn't recognized.
- English FireRed and Emerald also count when the file comes from a collection that changed it a little: the empty space at its end cut off or filled with something of its own, or patched to run on a flash cartridge (its save code changed so it saves without the original flash chip, often with the "internal battery has run dry" message reworded). Any change to the game itself makes it a hack the companion doesn't know.
- Pokémon Mystery Dungeon: Red Rescue Team: the US and European carts, with a companion of its own (team, dungeon floor, jobs and items, see [Mystery Dungeon games](mystery-dungeon.md)).

**Game Boy and Game Boy Color:**

<!-- games gameboy: scripts/gen_support.py writes this from support/games/, don't edit -->

- Pokémon Red and Blue: the USA / Europe releases and the German, French, Italian and Spanish ones (Rote Edition and Blaue Edition, Version Rouge and Version Bleue, Versione Rossa and Versione Blu, Edición Roja and Edición Azul), drawn in the game's own look: the colours they show on a Super Game Boy. A German, French, Italian or Spanish copy shows its own names and Pokédex text.
- PureRed, PureBlue and PureGreen, the PureRGB hack of Red and Blue: versions 2.7.6 and 2.7.8, drawn in the game's own look (the colours of its default OG setting), with its own types, moves, items, places and Pokédex. A save from the original Red or Blue works too, once the game itself has updated it: pick CONTINUE and answer its questions.
- Pokémon Yellow: the USA / Europe release and the German, French, Italian and Spanish ones, drawn in the game's own look. A German, French, Italian or Spanish copy shows its own names and Pokédex text. Item descriptions are only shown in the English one, as these games have none of their own.
- Pokémon Yellow Legacy: version 1.0.10, drawn in the game's own look, with its own moves, trainers, wild Pokémon, party icons and town map. Make it from your English Yellow with `PATCH A ROM` and the release's patch. Start a new game: a save from the original Yellow doesn't load correctly in it.
- Pokémon Red and Yellow with the Gen II Graphics patch: Red's version 2.0 and Yellow's 1.1, the games as they are with the patch's new pictures, which the Pokédex shows too.
- Shin Pokémon Red and Shin Pokémon Blue, version 1.25.0, drawn in the colours Red and Blue show on a Super Game Boy, with its own moves, items, type chart and Pokédex pictures. A save from the original Red or Blue doesn't load correctly in it: start a new game. It has no guide yet.
- Pokémon Brown, Koolboyman's hack of Red set in Rijon: versions 6.0.1 and 6.1.2, with its own Pokémon (252 in its Pokédex), types, moves, items, places, town map and Pokédex pages, drawn in the colours it shows on a Super Game Boy. It has no guide yet.
- Pokémon Green (Translated), the Japanese Green in LandaR's English translation: version 1.0, drawn in the colours Red and Blue show on a Super Game Boy, with the game's own party icons and town map. Its Pokédex shows the text only on the pages the translation has finished; the other pages show the numbers and the picture. Using items from the BAG tab and the trainer card don't work in it yet.
- Pokémon Gold and Silver: the USA / Europe releases and the German, French, Italian and Spanish ones (Goldene Edition and Silberne Edition, Version Or and Version Argent, Versione Oro and Versione Argento, Edición Oro and Edición Plata), drawn in the game's own look. A German, French, Italian or Spanish copy shows its own names and Pokédex text.
- Pokémon Crystal: the USA release, the USA / Europe revision 1, the Australian one and the German, French, Italian and Spanish ones (Kristall, Version Cristal, Versione Cristallo, Edición Cristal), drawn in the game's own look. A German, French, Italian or Spanish copy shows its own names and Pokédex text.
- Pokémon Crystal Legacy: version 1.3.1, drawn in the game's own look, with its own moves, items, trainers, wild Pokémon, coloured party icons and maps. Make it from your Crystal (the USA release or revision 1) with `PATCH A ROM` and the release's matching patch. A save from the original Crystal starts, but its bag comes out wrong, so start a new game.
- Pokémon Ambrosia: versions 3.2.0, 3.2.1 and 3.2.2 (both files released under that number), built on Crystal with 253 Pokémon of its own choosing, drawn in the game's own look, with its own Pokédex, moves, items, types and maps, and its walking Pokémon as the party's icons. Its release is an IPS patch for your Crystal (the USA release or revision 1), which `PATCH A ROM` doesn't read: patch it with another tool first. Start a new game: a save from the original Crystal doesn't load correctly in it. A 3.2.0 save keeps working when you move to 3.2.1.
- Pokémon Crystal Clear, the open world hack of Crystal: versions 2.5.11 and 2.6.0, each in its Standard Colors and its Color Filter build, drawn in the game's own look.
- Pokémon Prism, built on Crystal with regions of its own: version 0.95 build 254 (Hotfix 5), drawn in the game's own look, with its own Pokédex.
- Polished Crystal: versions 3.2.0 to 3.2.3 and 3.3.0, each in its normal and its faithful build (and their debug builds), drawn in the game's own look, with its own Pokédex. The faithful builds keep the original types and moves, and the companion shows them that way. Version 3.3.0 does not open a save from 3.2 as it is: update the save with the hack's own save patcher first.

<!-- end of games gameboy -->

**Nintendo DS:**

<!-- games ds: scripts/gen_support.py writes this from support/games/, don't edit -->

- Pokémon Platinum: the USA releases (revisions 0 and 1), the European English one (revision 10), and the French, Spanish, German and Italian ones (revision 0).
- Pokémon Diamond and Pearl: the USA releases (revision 5), the English ones sold in Europe (revision 13), the French, Spanish, German and Italian ones (revision 5), the Korean ones, and the Japanese ones (Diamond's first release and revision 5, Pearl's first release and revisions 1, 5 and 6). The companion has their party, bag, Town Map, Pokédex, guide and battles, with the pictures and pages read from your cart, and each version with its own wild Pokémon. `EXPAND`, the battle buttons, `CATCH`, `WILD ENCOUNTERS`, `PC`, `FLY`, `QUICK HATCH`, `EXP SHARE` and `DS LAYOUT`'s floating touch screen work in them. The Japanese ones don't show the chance `CATCH` gives.
- Pokémon HeartGold: the USA, German, French, Spanish, Italian, Japanese and Korean releases (revision 0), and the English one sold in Europe (revision 10).
- Pokémon SoulSilver: the USA, German, French, Spanish, Italian, Japanese and Korean releases (revision 0), and the English one sold in Europe (revision 10).
- Pokémon Black: the USA / Europe, French, German, Spanish, Italian, Japanese and Korean releases.
- Pokémon Black in its Russian fan translation: it plays as Black, and the companion shows the cart's Russian names and Pokédex text, and your Pokémon's nicknames, in Cyrillic. Those letters are drawn in pixel art like the rest of the text.
- Pokémon White: the USA / Europe, French, German, Spanish, Italian, Japanese and Korean releases.
- Pokémon Black 2: the USA / Europe, French, German, Spanish, Italian and Korean releases, and the Japanese one (revision 1).
- Pokémon White 2: the USA / Europe, French, German, Spanish, Italian and Korean releases, and the Japanese one (revision 1).
- Pokémon Mystery Dungeon: Explorers of Sky (the US cart) and Explorers of Time and Explorers of Darkness (the US and European carts), with the same companion of their own as Red Rescue Team (see [Mystery Dungeon games](mystery-dungeon.md)).
- Pokémon Conquest: the US cart (both releases), the European one and the Japanese one, with a companion of its own for your army, your kingdoms and your battles (see [Pokémon Conquest](conquest.md)).

<!-- end of games ds -->

The companion shows each game's Pokémon, moves, items and places in your cart's own language, read from the cart.
<!-- games ds-hacks: scripts/gen_support.py writes this from support/games/, don't edit -->

- Pokémon Origin HeartGold, the hack: version 4.0.3 with its English patch 1.0.0.
- Pokémon Heartfelt Gold, the hack: version 1.0.15, and its Zoomed In patch.
- Pokémon HG Reloaded, the hack: version 0.9.6.4.
- Pokémon Sacred Gold and Storm Silver, the hacks: version 1.05 (Sacred Gold's Classic version too).
- Pokémon Renegade Platinum, the hack: versions 1.2.0 and 1.3.0, and 1.3.0 with its add-on patches (Classic, the two shiny rates, Speed Up).
- Pokémon Following Renegade Platinum, the hack: version 1.2.0 (some call it 2.0).
- Pokémon Following Platinum, the hack: version 1.1.3, and 1.1.2 with Fairy types.
- Pokémon Platinum Redux, the hack: version 4.0, also its HC and TC6 versions.
- Pokémon Platinum Kaizo, the hack: its Nightmare version.
- Pokémon Platinum Reforged, the hack: version 0.7.4 beta.
- Pokémon Blaze Black and Volt White, the hacks: version 3.1, both the Clean and the Full patch.
- Pokémon Blaze Black 2 Redux and Volt White 2 Redux, the hacks: version 1.4.1, also with their Classic, EVless and Classic EVless patches.
- Pokémon Black 2 251 Edition, the hack: version 2.1.
- Pokémon Boundless Black 2, the hack: versions 1.0, 1.0.8, 1.0.9, 1.0.10 and 1.1.0, and two community patches: the English Definitive Edition for versions 1.0.9 and 1.1.0, and Overworld Encounters for version 1.0.9. A regional form shows its own picture, types and stats in your party, your boxes and a battle; in the `DEX` it shares its species' page. A version the app doesn't know (a newer one, or an old one like 1.0.4) is looked through when you start it: if everything the companion needs is found in your cart, it reads the game like the others, though the PC anywhere and `FLY` stay off when that version changed the code they use. If anything doesn't match, the game still plays, and the companion says it isn't supported and names the versions that are: make 1.1.0 from a clean Black 2 with `PATCH A ROM`.

<!-- end of games ds-hacks -->

The companion reads their party, bag, map, Pokédex and guide, with pictures, Pokédex pages and the map read from your cart. The battles of Platinum, Black, White, Black 2 and White 2 show in the `BATTLE` tab; HeartGold's and SoulSilver's don't yet. In Black, White, Black 2 and White 2 the `MAP` is the game's own Town Map: the towns you've arrived at marked as the game marks them, the others left plain. `PARTY`, `BAG` and `DEX` take each game's own colours: the cut-corner slots on a navy grid of Black, White and their sequels, Black's and White's green Pokédex grid, Black 2's and White 2's red one, Platinum's blue slots on slate stripes. A Pokémon in another form with types or stats of its own shows that form's picture, types and stats in `PARTY`, `BOXES` and `BATTLE`; in the `DEX` it shares its species' page. A form that only looks different shows as the regular one. Origin HeartGold has its own species (every region's, and their forms), moves, Fairy type and battle system: the companion reads its party, bag, map and Pokédex (all 1,025, with its own stats, evolutions and moves) with the names, types and pictures from your cart, and its battles show in the `BATTLE` tab (`INFO` and `SUGGESTIONS`), with battle buttons for its commands and moves. It has no guide yet. Heartfelt Gold plays as HeartGold does, with its own species (every region's), moves, items, Fairy type and type chart read from your cart: the companion reads its party, bag, map and Pokédex (all 1,025, with their pages, pictures, evolutions and level-up moves), and its battles, where the battle buttons press the game's own touch screen. Its Pokédex opens on the national list from the start, as the game's does. It has no guide yet. HG Reloaded reads the same way, and its alternate forms show with their own types, stats and pictures. Its TMs never run out, so `REUSABLE TMS` shows `ON`, greyed out, and `INSTANT TEXT` shows `N/A`: set the game's own text speed to fast and whole pages come up at once. It has no guide yet, and the [save editor](save-trade.md) doesn't open its saves. Sacred Gold and Storm Silver play as HeartGold and SoulSilver do, with their own species' types and moves read from your cart; a HeartGold or SoulSilver save keeps working in them. They have no guide yet. Renegade Platinum plays as Platinum does, with its own types (the Fairy type among them), moves and type chart read from your cart, so the `BATTLE` tab's advice and the `DEX` follow the hack's changes; it has no guide yet either. Platinum Redux reads that way too, with its own types, moves, machines and type chart; a Platinum save keeps working in it. Its patch only applies to some copies of the original Platinum, so `PATCH A ROM` can't build it yet. Platinum Kaizo reads that way as well, with its own moves and machines, and no guide yet; a Platinum save keeps working in it. Platinum Reforged keeps Platinum's world, so it has the guide, and it fights with the battle system of Black 2 and White 2: the battle buttons, switching Pokémon from the companion and `EXPAND` work in its battles. The helpers that change Platinum's own code (`EXP SHARE`, `LEVEL CAP`, `NO HMS NEEDED`, `TRADE EVOS`, and the bag's `USE`, `GIVE` and `TAKE`) don't work in it. A Platinum save keeps working in it. Following Renegade Platinum reads the same way, and Following Platinum as Platinum does; a Platinum save keeps working in both. Blaze Black 2 Redux and Volt White 2 Redux play as Black 2 and White 2 do, with their own types (the Fairy type among them), moves, type chart and machines read from your cart, and no guide yet. A save from the original Black 2 or White 2 keeps working in them. Black 2 251 Edition plays as Black 2 does and gets everything Black 2 gets, but no guide: its wild Pokémon and trainers are its own. A Black 2 save keeps working in it. Boundless Black 2 plays as Black 2 does, with everything it added read from your cart: its new species, moves and items, the Fairy type and its type chart. The companion reads its party, its bag, its Pokédex (all 1,025, the new ones' pages and pictures from your cart) and its Town Map, Unova and the region it added side by side as the game shows them, and its battles show in the `BATTLE` tab. `FLY` reaches its towns in both regions once you've arrived at them. It has no guide yet. A save from the original Black 2 doesn't work in it: start a new game, and give the first save about a minute. You make it with `PATCH A ROM` from a clean copy of Black 2 (see [Patch a ROM hack](library.md#patch-a-rom-hack)). These DS hacks are read by the Android app's companion. On a computer, a Linux handheld and the Switch, the companion reads one of them, Boundless Black 2, for its party, bag and battles, and the others play without one for now (see [Linux, Steam Deck and handhelds](linux.md) for the DS games the companion reads there). [Screens and devices](devices.md#ds-games) has how a DS game uses your screens.

**Nintendo 3DS** (the Android app, and on Windows, Mac and x86_64 Linux; see [3DS games](3ds-games.md)):

<!-- games 3ds: scripts/gen_support.py writes this from support/games/, don't edit -->

- Pokémon X and Pokémon Y: the US carts.
- Pokémon Omega Ruby and Pokémon Alpha Sapphire: the US carts (revision 2).
- Pokémon Sun and Pokémon Moon: the US carts.
- Pokémon Ultra Sun and Pokémon Ultra Moon: the US and European carts.
- X Legacy and Y Legacy, the hacks: version 1.0, made from your own X or Y with `PATCH A ROM`.

<!-- end of games 3ds -->

They play from a decrypted `.3ds`, `.cci` or `.cxi` dump of your own cart. The companion reads their party (with summaries), bag, map, PC boxes, money, badges and play time, and the HUD shows the party, a piece of the map and the wild Pokémon where you are; they have a Pokédex with each entry's moves, TMs, family and areas, and a guide with the wild Pokémon where you are, your party's evolutions and (in X, Y, Omega Ruby and Alpha Sapphire) the next boss's team, and in a battle the `BATTLE` tab shows the two Pokémon that are out, without the foe's team yet.

**ROM hacks**, each in the versions listed:

<!-- games hacks: scripts/gen_support.py writes this from support/games/, don't edit -->

| Hack | Version |
| --- | --- |
| Pokémon Unbound | 2.1.1.1, and its French, German, Italian and Spanish translations (the German one: v2.0.0 and v2.1.3; the Italian one: patch v7; the Spanish one: v1.25, both its builds, with and without the new Mega Evolutions), and 2.1.1.1 with the unofficial ZA Megas patch v1.2 (the same new Mega Evolutions, in English) |
| Pokémon Radical Red | 4.1 |
| Pokémon Gaia | 3.2 |
| Pokémon Odyssey | 4.1.1 |
| Pokémon Heart and Soul | 2.0.6 |
| Pokémon Heart and Soul | German patch (CRC32 DCC4406E) (party, bag, battle information, place names and in-game PC) |
| Hasep (a Heart and Soul fork) | 2.0.6.PLUS.11 and later: every release, read through the table its ROM carries |
| Pokémon Heart and Soul Legends | M9.16, M9.17f (party, bag, map and EXPAND; battles not yet) |
| Pokémon Heart and Soul Legends | M8.1b (party, bag and place names) |
| Pokémon Amethyst | 1.3.0, 1.4.1 and 1.4.3 |
| Celia's Stupid Romhack | 1.1.4 |
| Pokémon Orange Islands | Beta 5.7, and an older beta |
| Pokémon Ultra Violet | 1.22 |
| Pokémon FireRed Rocket Edition | its one release |
| Pokémon Ash Gray | 4.5.3, and its Fork Bug Fix 1.0 build |
| Pokémon Let's Go (both versions) | its English translation, and each version's Translation Only build |
| Pokémon Royal Sapphire | 1.7 |
| Pokémon Light Platinum | the original game, Light Platinum+ (two releases of it) |
| Pokémon Clover | 1.3.3 |
| Pokémon Elysium (Part A) | 2.5.0 |
| Pokémon Elysium (Part B) | 2.5.0 |
| Pokémon Phoenix Red | 2.0 |
| Pokémon Crystal Advance Redux | the 22-11-25 build |
| Sword and Shield Ultimate Plus | 1.2.1.2, plus its three patches |
| Pokémon GS Chronicles | 2.7.6 |
| Pokémon Rhythm | 1.4.0, 1.6.0 and 1.7.1 |
| Pokémon OAE (the "Oops All" Kanto hack) | 1.3.2 |
| Pokémon Super Dark Worship | 2.0.3 (the English translation) |
| Pokémon Azoth | Beta 32 and Beta 33 (English) |
| Pokémon FireRed & LeafGreen+ | 1.5.1 |
| Pokémon Azul Agua | Beta 1.4 (multilingual) |
| Pokémon FireRed Reignited | 2.19.5 |
| Pokémon Pisces | 1.5.4 |
| Pokémon Platinum Emerald | 0.52.1 and 0.54.8 |
| Pokémon Ceruleum | 1.1.1 (both of its builds) |
| Pokémon RecordKeepers | 1.2.1 |
| Pokémon Generation 3 Evolved | 1.0.17, 1.0.22, 1.0.26, 1.1.6 and 1.1.7 |
| Pokémon Generation 3 Evolved | 1.0.0 (party, bag, battle information, place names and in-game PC) |
| Pokémon Journey | 1.0.3 and 1.0.4 (party, bag, battle information, battle buttons, place names, in-game PC, scene speeds and auto-run) |
| Pokémon Emerald Kaizo | 2.0 |
| Pokémon RiverTeal | 2026-12-07 |
| Pokémon Emerald Legacy | 1.1.4 |
| Pokémon Lazarus | 2.0 |
| Emerald Seaglass | 3.0 |
| Too Many Types 2 | 1.5.2 (a Pokémon's third type shows with the others and counts in every matchup) |
| Pokémon Glazed | 9.2.0 |
| Emerald Imperium | 1.3.1 |
| Pokémon Quetzal | English and Spanish Alpha 9 v1, English Alpha 9 v0, Spanish Alpha 9 v0, English and Spanish Alpha 0.8.4 |
| Pokémon Quetzal | Alpha 9 v1 (DE v0.17) (party, bag, battle information, map and in-game PC) |
| Moemon Quetzal | English and Spanish Alpha 0.8.4 Hotfix |
| Super Mariomon | 1.2.1 to 1.3, 1.4.2, 1.5.1 and 1.5.2 |
| Pokémon Modern Emerald | 3.6 (types, base stats and moves follow the settings you picked when you started your game) |
| Pokémon Epsilon Emerald | 1.0.0, 1.0.3, 1.0.4, 1.0.5 and 1.0.6 (a save from Emerald keeps working in all of them) |
| Pokémon Elite Redux | 2.65.3b, 2.65.4.1b and 2.65.5.2b |
| Pokémon Team Rocket Edition: Dragonsden Version | 1.5, and the 2026 edition's 3.0.9 and 3.1 in Spanish (its START menu shows the version) |
| Pokémon Wishes of Tomorrow | 1.2.6, 1.3.0 and 1.3.2 (a save from 1.2.6 keeps working in all of them) |
| Pokémon Crestfall | 2.0.0 and 2.1.0 (party, bag, battle information and place names) |
| Pokémon Petalburg Dynasty | 1.9.1 and 1.11.1 (party, bag, battle information and place names; EXPAND on 1.9.1) |
| Pokémon Mercury | DE Beta 28 (party, bag, battle information and place names) |
| Pokémon Homestead | 1.0.1 (party, bag, battle information and place names) |
| Pokémon Super Emerald | 1.8 (party, bag, battle information, battle buttons, place names, EXPAND, in-game PC and FLY; a save from Emerald loads in it) |
| Pokémon Light and Shadow | 2.0.4 (its own types and type chart are in every matchup) |
| Pokémon Fire of Sky | 1.0.3 (its own type and type chart are in every matchup; no `FLY` button, since the game has no flying) |
| Pokémon Wild Indigo | 1.0.2 (no `FLY` button, since the game has no flying) |
| Pokémon RougeRogue | 1.0.2 (party, bag, battle information, battle buttons and the switch in battle; the game has no overworld) |
| Pokémon Dreamstone Mysteries | its one release (the game shows no version) |
| Pokémon Emerald Ex | 1.0.5 |
| Pokémon Monomyth | 1.0, 1.1 and 1.2 |
| Emerald Rogue | 2.2.1-EX and 2.2.1-Vanilla |
| Pokémon SoulGold | 1.1.4, three builds of 1.2, and two of 1.2.1 |
| Pokémon SoulGold | v1.2 German Alpha 1 (party, bag, battle information, place names and in-game PC) |
| Pokémon R.O.W.E. | 2.1.9.1 Experimental |
| Pokémon Emerald, MWisBest's RTC + RNG fix (its 32-bit RTC and Timer RNG Fix) | 1.0 (plays like the original Emerald) |

<!-- end of games hacks -->

Not every game gets every tab yet. Some hacks have the guide's live pages only, a few have no guide, and battle panes in many hacks haven't been checked in every kind of battle. To see what your own device does in your game, pick both on the [What works page](https://pokedaisy.com/compatibility/); the full table, tab by tab, is further down on it.

## Games removed at their makers' request

Some games aren't read by PokeDaisy because the people who made them asked for that. They still play, as plain games: no companion, no `EXPAND`, no HUD and none of the other extras. Instead of your party, the companion says why and links to where you can ask the game's makers about it. That's the same on every version of PokeDaisy; the 3DS shows the link as an address to open on another device.

<!-- games removed: scripts/gen_support.py writes this from support/games/, don't edit -->

| Game | Why |
| --- | --- |
| Pokémon Ghost Grey | Its developer asked for it to be removed. Ask them on the Ghost Grey Discord if you'd like it back. |
| Pokémon Recharged Emerald | Its developer asked for it to be removed. Ask them on the Recharged Discord if you'd like it back. |
| Pokémon Recharged Yellow | Its developer asked for it to be removed. Ask them on the Recharged Discord if you'd like it back. |

<!-- end of games removed -->

## Support is for the exact version

PokeDaisy recognises a game by its file, using the ROM's SHA-1 checksum (a fingerprint of every byte). So "Radical Red" means Radical Red 4.1, the exact file that version's patch produces. An older or newer version of a hack moves things around in memory, and reading it with the wrong map would show wrong names, wrong sprites or nonsense.

That's why the version matters:

- If you patched a hack yourself, make sure you used the right patch on the right base ROM (most hacks want a clean, unmodified US FireRed or Emerald). [Patch a ROM hack](library.md#patch-a-rom-hack) finds the right base ROM by itself.
- If the hack has a newer version than the one listed, it may not be recognised until it's added. [Best effort](#best-effort-for-games-pokedaisy-doesnt-know) may still read it.

A DS game can be dumped from the same cartridge in more than one way, so two good files of one game can have different checksums. PokeDaisy knows those by the game inside them, and both get the companion.

## Check your ROM before you play

The website's [ROM check](https://pokedaisy.com/compatibility/#rom-check) tells you whether a file is supported. Pick the ROM and it runs the same checks the app does, right in your browser. **The ROM never leaves your device**: nothing is uploaded.

In the app, the library tags games the companion can't read as `NOT SUPPORTED`, and ones it reads only in part as `PARTIALLY SUPPORTED`. A game's `INFO` (long-press it in the library) tells you more.

## Best effort for games PokeDaisy doesn't know

When you play a ROM PokeDaisy doesn't recognise, but its header says it's built on FireRed, LeafGreen, Emerald, Ruby or Sapphire, the companion doesn't give up. It tries reading the game as each game it knows, by itself, while you play, and checks what it would show against the ROM: species, move and item names, the map, your party.

What happens next depends on how well a game fits:

- **A clear match.** A different build of a supported game is then fully supported. A hack that shares a supported game's memory gets party, bag, map and battles. Anything that didn't check out (the Pokédex, the guide, item descriptions, sprites) is switched off, so you get no sprite rather than a wrong one. The library tags it `PARTIALLY SUPPORTED`.
- **A likely match before you have a party.** The companion uses its best guess and confirms it once it can read a Pokémon.
- **No clear winner.** The companion asks you (see below).

The match is remembered for that ROM. To undo it, long-press the game in the library, open `INFO` and tap `FORGET MATCH`.

### Hacks that kept FireRed or Emerald's own code

Many hacks are made by editing the English FireRed or Emerald directly, with a map editor or a patch tool, and leave the game's own code alone. PokeDaisy checks the code of such a ROM against the original game's when it starts. If it still holds what the features below need, the hack gets them even though PokeDaisy doesn't know it by name:

- [EXPAND](screen.md#expand-more-of-the-map) and the field features that read the overworld (TEXT and the other scene speeds, AUTO-RUN, RUN INDOORS). If the hack moved the tables of the people standing further off, those people aren't drawn past the screen's edge.
- Quick battle taps (a tap on `FIGHT`, `BAG`, `RUN` or a move goes straight to it) and [switching during a battle](battle.md#switching-during-a-battle), once best effort reads the game as FireRed or Emerald.

A hack that rebuilt the game from its source code doesn't pass this check, and nothing changes for it.

### A version PokeDaisy hasn't seen of a game it knows

A new release of a hack often moves where the game keeps things in memory, so the version PokeDaisy knows no longer reads it. PokeDaisy looks at the ROM's own code to find where they went, then reads the new version the way it reads the one it knows: your party, your bag, the map and battles.

- If the ROM carries nearly all of that game's own names, the companion uses the match without asking.
- If it doesn't (another game built on the same engine, or a version with many new Pokémon), the game is offered in **WHICH GAME IS THIS?** and the choice is yours.
- Until PokeDaisy learns that version properly, the parts tied to the old version stay off: battle buttons, bag `USE`, `FLY`, the trainer card, and often the sprites, `DEX` and `GUIDE`.

### DS hacks on a retail cart's code

Some DS hacks change a game's data (its Pokémon, trainers, items and maps) and leave most of its program alone. PokeDaisy checks your own file for that, helper by helper: where the code a helper uses is exactly the original cart's, the hack gets that helper.

| Hack | What it gets |
|---|---|
| Platinum Kaizo | `EXP SHARE`, `NO HMS NEEDED` and `TRADE EVOS`, like the cart it's built on |
| Renegade Platinum, Sacred Gold, Storm Silver | `EXP SHARE`, `NO HMS NEEDED`, `TRADE EVOS` and the bag's `USE`, `GIVE` and `TAKE`, like the cart they're built on |
| Blaze Black, Volt White, Blaze Black 2 Redux, Volt White 2 Redux | `EXP SHARE`, `NO HMS NEEDED` and `TRADE EVOS`. The bag stays the game's own, because these hacks may have changed what items do |
| Heartfelt Gold, HG Reloaded | `NO HMS NEEDED`. They rewrote the rest, so those rows stay `N/A` |

### Newer hacks PokeDaisy has never seen

Many recent hacks are built on the same modern engine. When PokeDaisy doesn't know such a hack at all, it reads the game by itself: it finds the game's own tables in your ROM and where the game keeps your save in memory, with no game picked and nothing borrowed from another game. The library tags it `PARTIALLY SUPPORTED`.

What you get:

- `PARTY`, with each Pokémon's summary, moves and types, by the names your ROM uses.
- `BAG`, with item descriptions and your money. These show a moment after the game loads, once PokeDaisy is sure how the game stores them. Pockets the hack added show under `ITEMS`.
- The name of the place you're in, and the sprites.
- In a battle, both sides on the `BATTLE` tab.

What it can't do for such a game yet: the `DEX`, the `GUIDE`, the map picture, battle buttons, bag `USE`, `FLY` and `EXPAND`. Those come when the hack gets proper support, so [asking for it](#not-supported-and-ask-for-support) from the game's `INFO` in the library still helps. The website's ROM check doesn't know these hacks yet and says they aren't supported.

The 3DS, PS Vita, Linux, Windows, Mac and Switch versions read such hacks the same way. Super Emerald is one of them there: its party, bag, money and battles show on those too, without the parts above.

If what it reads stops making sense, PokeDaisy goes back to treating the ROM as unknown for that session.

## WHICH GAME IS THIS?

When more than one game could fit, or none fits clearly, the companion shows **WHICH GAME IS THIS?** in place of your party. The likely ones come first, tagged `LIKELY`. Pick the game your ROM is a version of, or the base game the hack was built on.

- If you're not sure, play on: once you have a Pokémon in your party, PokeDaisy checks again by itself.
- `NONE OF THESE` tells it the ROM isn't any of them. The companion then shows its `NOT SUPPORTED` page.
- After you pick, PokeDaisy checks the pick once it can read your party. If it doesn't fit, a `WRONG GAME?` notice lets you `PICK AGAIN` or `KEEP` it.

You can open the picker again any time:

- On the companion: `SETTINGS` > `PLAYS AS` (at the top, in the `GAME` group, only for a ROM read this way).
- In the library: long-press the game, open `INFO` and tap `PICK A GAME`.
- From the match notice: `WRONG GAME?`.

## NOT SUPPORTED and ASK FOR SUPPORT

When the companion can't read a game at all, the tabs show a `NOT SUPPORTED` page. `SETTINGS`, `CHEEVOS` and the [type chart](types.md) (`TYPES`, under `MORE`) still work. The game itself keeps running normally on the top screen; you lose the companion, not the game.

Want it supported? Tap `ASK FOR SUPPORT`, on that page or in the game's library `INFO`. It opens the game request form on the [feedback page](https://pokedaisy.com/feedback/), filled in with the file's name, game code, size and SHA-1, so the right version can be found. You don't need a GitHub account. It never sends the ROM itself.

Every request is read, and the most wanted games help decide what comes next.

> [!TIP]
> Before you ask, run the file through the [ROM check](https://pokedaisy.com/compatibility/#rom-check). If it's a supported hack in a different version, getting the listed version is the quickest fix.

## Sharing a best effort match (optional)

When best effort finds a match for a ROM, the notice may ask **SHARE THIS MATCH?** Sharing helps a future release support that ROM properly. It's entirely up to you: nothing is sent unless you tap `SHARE`, and `NO THANKS` sends nothing.

The notice lists every value it would send, and that's all of it: the ROM's SHA-1, size, game code and revision, the game it was read as and how well it fit, and the app version. No file name, no account and no device details. It goes to PokeDaisy's own database, where it can't be read back by anyone through the app or the site. If you're offline, it's sent the next time the app starts.
