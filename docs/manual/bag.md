---
title: Bag
summary: Every pocket of your bag with icons and descriptions, favorite items, which Pokémon can use a TM, teaching a TM or HM, reusable TMs, a keep-away item that never runs out, and using an item from the bottom screen.
section: companion
order: 4
keywords: [items, inventory, item storage, stored items, withdraw, deposit, cube, pockets, tm, hm, reusable tm, infinite tm, technical machine, hidden machine, teach move, learn move, forget move, description, sort, use item, berries, key items, star, starred, pin, favourite, auto refill, refill, wore off, run out, use another, wild encounters, keep away, spray, obtained, pickup, gain, received, toast]
---

The bag tab shows everything you're carrying, pocket by pocket, as the game has it right now. It's handy for a quick count before a long cave, or for reading what an item does without digging through the game's menus.

The tab's name follows the game: `BAG` in most games, `ITEM` in Red, Blue, Yellow, Yellow Legacy, PureRed, PureBlue, PureGreen, Brown and Green (Translated), `PACK` in Gold, Silver, Crystal, Crystal Legacy, Ambrosia, Crystal Clear and Prism, `CUBE` in Unbound, `INVENTORY` in R.O.W.E. and `POCKETS` in Super Mariomon. The HUD's bag uses the same name. The screen itself is drawn like that game's bag.

## Pockets and sorting

The pockets run down the left like folder tabs. `ALL` shows everything at once; the others are the game's own pockets (items, balls, TMs and HMs, berries, key items, and whatever extra pockets a hack adds). The DS games show theirs as their bags do: Medicine in Black, White, Black 2 and White 2 (where balls sit with your items), and Medicine, Mail and Battle Items in Platinum and HeartGold / SoulSilver. Only pockets with something in them get a tab.

Each row has the item's name and how many you have. TMs and HMs show the move they teach after their number, the way the game's TM case does. In Prism and Polished Crystal TMs never run out, so each one shows a count of 1. Polished Crystal's Medicine pocket shows with your items, and so do Dreamstone Mysteries' Medicine and Battle Items pockets and Monomyth's Medicine and held items pockets. Elite Redux keeps no counts at all (an item you have can be used again and again), so its rows show names only.

The button under the pockets changes the order. Each tap moves to the next: the game's own order, by name, by type, or by count (most first).

![The bag tab with its pocket tabs on the left and the item list on the right](shots/companion-bag.png "The bag tab")

## Item gains

When your bag gains an item, a small `OBTAINED` card slides in at the top of the game screen: the item's icon and name, and `×N` when you got more than one. It covers anything that adds to the bag, such as a pickup, a purchase, or an item taken back from a Pokémon or the PC. Using or selling an item doesn't show it, and neither does loading a save state. It stays for a couple of seconds, then fades by itself. Turn it off with `ITEM POPUPS` in SETTINGS (COMPANION group).

## Item details

Tap an item to open its description at the bottom of the screen, with the item's icon. Tap another item to switch, or the same one to close it.

![SODA SPRAY selected in the bag, its icon and description in a box along the bottom](shots/companion-bag-item.png "An item's description")

Under the description, `FOUND IN` names where in the game the item lies around, is hidden or is handed out (the first two places, then how many more), in the games where the [GUIDE](guide.md) knows what's in each area.

Descriptions are read from your own ROM, in your game's words and language. That means a hack's changed items describe themselves correctly. If an item has no text here, the game's description couldn't be found in that ROM. In Gold, Silver, Crystal, Crystal Legacy, Crystal Clear, Prism and Polished Crystal a TM shows the description of the move it teaches, as those games' own TM pocket does.

In the Game Boy games (Red, Blue, Yellow, Gold, Silver, Crystal and the hacks on them) each TM and HM in the list shows the move it teaches after its number, as the game's own bag does, so you can tell them apart without opening each one. So do Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 on the DS (not the hacks on them).

## Favorites

Some items you reach for all the time: your best healing item, the balls you throw most. Star them and they're always at hand.

Open an item's description and tap the star button in its bar (next to `USE`, where that shows). The item gets a gold star before its name and moves to the top of the bag's default order, ahead of everything else. Starred items keep the bag's own order among themselves, and the star shows whichever order you pick.

While you have at least one starred item in the bag, a `FAVORITES` tab appears under `ALL`, listing only those. Tap the star again to unstar an item. Unstar the last one and the tab goes away, taking you back to `ALL`.

Stars belong to the game you're playing: each ROM keeps its own set, so starring an item in one game doesn't touch your others.

## TMs: who can learn it

Pick a TM or HM and the description box also shows your whole party, each Pokémon's icon tagged:

- `ABLE`: it can learn this move.
- `NOT ABLE`: it can't.
- `LEARNED`: it already knows it.
- `BEST`: of the ones that can, the Pokémon it suits most.

Under the icons, a line names the best fit and, if its moves are full, which move it should forget for this one. The reasoning is the same as the `LEARN` page in a Pokémon's summary (see [Party and summaries](party.md)).

`BEST` and the forget suggestion follow `BATTLE HINTS` in SETTINGS: with hints off you still see who's `ABLE`, without the recommendation. SoulGold 1.2 always shows `ABLE`, `NOT ABLE` and `LEARNED` only.

> [!NOTE]
> The TM party row works in FireRed, LeafGreen, Ruby, Sapphire and Emerald (the original games), and on the DS in Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 (every language, not the hacks on them). It works in Wishes of Tomorrow (version 1.3.2) and SoulGold too.

## Teaching a TM or HM

In FireRed, LeafGreen and Emerald, and in Ruby and Sapphire (English), `USE` on a TM or HM opens the game's own screen for it, as if you'd picked it from the game's bag: the screen fades and the game asks "Teach which POKéMON?" with each Pokémon marked `ABLE` or `NOT ABLE`. From there it's all the game: forgetting a move to make room, the tune when it's learned, and a TM leaving your bag (unless `REUSABLE TMS` is on). When you're done, you're back on the field where you were. With two screens, the companion stays up and tells you to pick the Pokémon on the game's screen; the companion window on one screen gets out of the way.

Like the other items, it only works while you're walking around, with no menu, conversation or battle open.

On the DS (Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2, and Boundless Black 2 (versions 1.0.9 and 1.1.0 and both Definitive Editions)), `USE` on a TM or HM teaches it right from the companion, on every DS core. You pick the Pokémon (the ones that can't learn the move, or know it already, are greyed out) and, if it already knows four moves, the one it forgets (a move from an HM can't be forgotten), then confirm. The move is learned at once with its full PP, without the game's tune. In Platinum, HeartGold and SoulSilver a TM leaves your bag and an HM stays; Black, White and their sequels keep their TMs, as those games do. In Boundless Black 2 the machines it added after the 95th show in the bag's TM pocket under the game's own numbers and are taught the same way.

The 3DS games on Android teach TMs and HMs from the companion the same way, and keep their TMs too.

> [!NOTE]
> This works in FireRed, LeafGreen and Emerald, in every language PokeDaisy supports, and in the hacks built on their code: Unbound, Radical Red, Gaia, Odyssey, Orange Islands, Ultra Violet, FireRed Rocket Edition, Ash Gray, Let's Go, Sword and Shield Ultimate Plus, GS Chronicles, Glazed, Emerald Kaizo, Emerald Legacy and the randomized games. Each hack keeps its own TM rules (some never use a TM up). Ruby and Sapphire would drop you back in their own bag afterwards, so there, and in other games, teach the move from the game's own bag.

## Reusable TMs

Normally a TM is gone once it teaches a move, so you think twice before using a rare one. Turn on `REUSABLE TMS` in the companion's `SETTINGS`, `GAMEPLAY` > `QUALITY OF LIFE`, and a TM stays in your bag after it teaches a move, just like an HM. It's `OFF` until you turn it on.

Everything else about TMs works as the game has it: which Pokémon can learn one, forgetting a move to make room, selling one at a shop. One exception: in the newer hacks named below, a TM that stays can't be sold while the setting is on, the same as an HM. The change applies at once, no restart needed, and turning it off makes TMs single use again.

> [!NOTE]
> `REUSABLE TMS` works in FireRed, LeafGreen, Emerald, Ruby and Sapphire (every language and release PokeDaisy supports), and in Emerald Kaizo, Emerald Legacy, Orange Islands, FireRed Rocket Edition, Ultra Violet, Elysium and Celia's Stupid Romhack. It also works in newer hacks whose TMs get used up: Light and Shadow, Wishes of Tomorrow, Heart and Soul, Heart and Soul Legends and Emerald Seaglass, and in a newer hack PokeDaisy has never seen, where it reads the rule from the game itself. On the Game Boy it works in Red, Blue, Yellow, Gold, Silver and Crystal, Brown, Yellow Legacy, Crystal Clear, Crystal Legacy and Green (Translated). On the DS it works in HeartGold, SoulSilver and Platinum in every language, on any DS core; Black, White and their sequels, Origin HeartGold and HG Reloaded already keep their TMs, so there it shows `ON`, greyed out. In Radical Red, Unbound, Gaia, Odyssey, Glazed, Clover, Ash Gray, the Let's Go hacks, Crystal Advance Redux, Amethyst, GS Chronicles, Azoth, Rhythm, Oops All Eevees, Super Dark Worship, Sword and Shield Ultimate Plus, SoulGold, Lazarus, Emerald Imperium, Too Many Types 2, Generation 3 Evolved, Ceruleum and the 2026 edition of Team Rocket Edition a TM already stays after use, so the setting shows `ON`, greyed out. Prism, Polished Crystal and Ambrosia keep their TMs too, and Elite Redux keeps no counts at all. In other games it shows `N/A`.

## AUTO REFILL

Turn on `AUTO REFILL` in the companion's `SETTINGS`, `GAMEPLAY` > `QUALITY OF LIFE`, and the item that keeps wild Pokémon away never runs out on you mid-cave. When the one working is down to its last few steps, another of the same kind goes on from your bag, its steps added to the ones left, so the game never stops to say it wore off. A short note on the game screen says so. If you're out of that kind, the smallest kind you still have goes on. When you have none left, it wears off as usual. It's `OFF` until you turn it on.

It happens while you're walking around: not in a battle, a menu or a conversation. One that's still working when you turn it on is topped up the same way once it gets low.

> [!NOTE]
> `AUTO REFILL` works in the games where the companion can use these items from the bag (see the note under [Using an item from the companion](#using-an-item-from-the-companion)), SoulGold included, in Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2, in every 3DS game (X, Y, their Legacy hacks, Omega Ruby, Alpha Sapphire, Sun, Moon, Ultra Sun and Ultra Moon), and on the Game Boy in Red, Blue, Yellow, Gold, Silver and Crystal (the releases whose bag has `USE`). In other games it shows `N/A`. On a computer or the Switch it's there for the Game Boy Advance games, for DS games on the melonDS core and for the 3DS games on a computer; the Game Boy and GameCube cores and the DSperate core don't offer it yet.

## Using an item from the companion

In many games you can use an item, or hand one to a Pokémon, without opening the game's bag. Rows you can do something with carry a small ball mark, and the line under the list says so. Open the item's description and its bar has the buttons that apply:

- `USE` on an item that keeps wild Pokémon away uses it on the spot, as if you'd picked it from the game's bag: one leaves your bag, and the game counts the steps down as usual. If the last one is still working, it says so and nothing is used.
- `USE` on a healing item, a status cure, a vitamin or an item that restores PP asks which Pokémon, and for some PP items which move. The ones it wouldn't help are dimmed, just as the game would say it won't have any effect.
- `GIVE` hands the item to a Pokémon to hold. If it was already holding something, that item goes back to your bag.

To take a held item back, open the Pokémon's summary on the party tab and tap `TAKE` (see [Party and summaries](party.md)).

It only works while you're walking around. If a menu, a conversation or a battle is open, it tells you so (close the game's menus first). Items that need the game's own screens, like the ones that raise a level or make a Pokémon evolve, and letters, aren't offered here (outside the Game Boy games below).

> [!NOTE]
> This works in FireRed, LeafGreen, Ruby, Sapphire and Emerald (in every language PokeDaisy supports, except the Japanese Ruby, Sapphire and Emerald), and in Unbound, Radical Red, Gaia, Odyssey, Amethyst, Orange Islands, Ultra Violet, FireRed Rocket Edition, Ash Gray, Let's Go, Sword and Shield Ultimate Plus, GS Chronicles, Glazed, Emerald Kaizo and Epsilon Emerald (there, without the vitamins, which an option of its own can turn off). SoulGold has `USE` on the items that keep wild Pokémon away. On the DS, Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2 (the English releases, US and European; HeartGold and SoulSilver also in German, French and Italian, and SoulSilver in Spanish) have `USE`, `GIVE` and `TAKE` too, and so do Renegade Platinum, Sacred Gold, Storm Silver and Boundless Black 2 (versions 1.0.9 and 1.1.0 and both Definitive Editions). In Black, White and their sequels `USE` covers healing items, revives, status cures, PP items and the berries that do the same; vitamins, items that raise a move's PP for good, herbal medicines and items that change a Pokémon's form stay in the game's own bag. In the Android app's 3DS games (X, Y, their Legacy hacks, Omega Ruby, Alpha Sapphire, Sun, Moon, Ultra Sun and Ultra Moon) `USE`, `GIVE` and `TAKE` work the same way: `USE` covers the same items as in Black and White plus the ones that keep wild Pokémon away, and each heals as much as it does in your game. Crystals for a Z-Move stay in the game's own bag there too, and a Pokémon holding one keeps it. On the Game Boy, Gold, Silver and Crystal (English and German) have `USE` on healing items, status cures, items that restore PP, the items that keep wild Pokémon away, the bike (on or off, wherever the game lets you ride) and the fishing rods (facing water, as in the game). Everything else the game's own pack lets you use works there too. For a TM or HM you pick the Pokémon here, as for a healing item: the ones that can't learn the move, or know it already, are greyed out. If it already knows four moves, you also pick the one it forgets (a move from an HM can't be forgotten) and confirm it, since it's gone for good. The game then teaches it on the game screen. Vitamins, the bitter herbs and the item that raises a move's PP for good are picked here too (for that last one, the move as well); they work as in the game, the herbs costing a little friendship. So are an evolution stone and the candy that raises a level: only the Pokémon it works on can be picked (a stone, one that evolves with it and doesn't hold the stone that stops evolving). The game then shows the rest on the game screen, the new level, a new move or the evolution, and the companion window closes so you can watch. An item that works on the spot (the item finder, a rope out of a cave, a key) does what it does in the game, and the game says so when it can't be used where you stand. `GIVE` and `TAKE` work there too, on the field: an item from the items or balls pocket goes from the bag to the Pokémon, and what it held goes back into the bag. If there's no room in the bag for the item it held, nothing changes and you're told the bag is full. As in the game, an Egg can't hold anything and a Pokémon holding mail keeps it until you take the mail off in the game. Red and Blue (English, German, French, Italian and Spanish) and Yellow (English and German) have `USE` on healing items, revives, status cures, items that restore PP, the item that raises a move's PP for good and the items that keep wild Pokémon away. TMs and HMs work as in Crystal: you pick the Pokémon (the ones that can't learn the move, or know it already, are greyed out) and, if it knows four moves, the one it forgets; the move is learned at once, a TM is used up and an HM stays. The bike gets you on or off, wherever the game lets you ride. In Yellow, the partner that follows you likes the medicine and the TMs as it does in the game, and walks behind you again once revived. Vitamins, level-up candies and evolution stones are picked here too: the ones they'd do nothing for are greyed out (a stone lights up only the Pokémon it makes evolve). The game then does the rest on the game screen, so the companion window closes: the new stats, a level gained, a move learned or an evolution. The fishing rods and the rope out of a cave do what they do in the game, right where you stand. In other games, use items in the game as normal; the bag tab updates by itself.

## The PC from anywhere

In FireRed, LeafGreen, Emerald, Ruby and Sapphire, the bag tab has a `PC` button above the sort button (its small arrow means it opens the game's own screen, not a companion page). Tap it and the game's own PC opens right where you're standing, with the same menu a PC in a Pokémon Center gives you: the Pokémon storage, your own PC with your stored items and mailbox, and the game's other PCs as you unlock them. The Pokémon storage lets you take Pokémon out, put them away and move them between boxes (and, outside Ruby and Sapphire, move their items). Back out of it as usual and you're on the field again.

It works in every language, and Royal Sapphire, the original Light Platinum and the later release of Light Platinum+ open the same whole PC. Most other hacks that kept those games' code open the Pokémon storage alone, with no item storage: Glazed, Emerald Kaizo, Emerald Legacy, Gaia, Odyssey, Orange Islands, Ultra Violet, Let's Go and the CFRU hacks (Unbound, Radical Red, Amethyst, Sword and Shield Ultimate Plus). Heart and Soul, SoulGold, Lazarus, Emerald Imperium, Emerald Seaglass, R.O.W.E., Super Mariomon (1.5.1 and 1.5.2), Quetzal (Alpha 9), Monomyth, Epsilon Emerald, Dreamstone Mysteries, Journey, Generation 3 Evolved (1.0.17, 1.0.22, 1.0.26 and 1.1.7), Platinum Emerald (0.52.1 and 0.54.8), Super Emerald, Light and Shadow, Fire of Sky, Wild Indigo and Wishes of Tomorrow (1.3.2) have the `PC` button too, but not the bag's `USE`, `GIVE` and `TAKE` yet (SoulGold's `USE` for the keep-away spray aside). So do Red, Blue and Yellow (in every language), PureRed, PureBlue, PureGreen and Brown on the Game Boy, and Gold, Silver and Crystal (Red, Blue and Yellow in English and German have `USE` too, and Gold, Silver and Crystal `USE`, `GIVE` and `TAKE`, see above): the PC there is the whole one from their Pokémon Centers, with its other choices too, like the PC that stores your items. Where the bag tab shows your stored items itself (below), that PC opens from the HUD or the quick menu instead.

On the DS it works in Diamond, Pearl (every language), Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2, with the same whole PC as their Pokémon Centers.

### The PC's items in the bag tab

In Gold, Silver and Crystal, and in Red, Blue and Yellow (Yellow in English and German), the bag tab's `PC` button doesn't open the game's PC: it switches the list to the items stored in your PC, and back to the bag (the button then reads `BAG`). Tap a stored item and `WITHDRAW` puts it in your bag; in the bag, `DEPOSIT` stores the item you tapped. If you have more than one, you pick how many first. It follows the game's rules: the bag and the PC each hold so many kinds, and the PC doesn't take TMs and HMs in Gold, Silver and Crystal. To open the game's own PC there, use the PC button on the HUD or in the quick menu.

Like `USE`, it only works while you're walking around: with a menu, a conversation or a battle open, it says so instead.
