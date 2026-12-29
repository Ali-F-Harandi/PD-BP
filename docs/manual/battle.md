---
title: Battles
summary: The BATTLE tab's touch buttons, move verdicts, the INFO and SUGGESTIONS pages, the foe's team and switching Pokémon.
section: companion
order: 5
keywords: [battle, fight, combat, trainer, wild, effectiveness, super effective, type chart, matchup, switch, swap, run, flee, foe, enemy, opponent, ability, held item, stat stages, boosts, ivs, shiny, sparkle, recommendation, best move, battle buttons, single screen, one screen, widescreen, side buttons, damage, damage range, damage roll, ko, knock out, tera, terastallize, tera type, catch, catch rate, catch chance, capture, ball, ev yield, effort values]
---

In a battle the companion becomes your battle screen: big touch buttons for your turn, and the answers to the questions you'd otherwise look up mid-fight. Will this move hit hard? What is the foe weak to? Who should I send in?

## The BATTLE tab

When a battle starts, a `BATTLE` tab appears at the front of the tab bar and opens by itself. When the battle ends, you're back on the tab you were using. To keep the companion where it is instead, turn off `JUMP TO BATTLE` in SETTINGS > `TWEAKS`; the `BATTLE` tab still shows up for you to tap.

The tab only appears when PokeDaisy can read the battle. In a game where it can't, you stay on your usual tabs rather than looking at an empty page.

## Touch buttons on your turn

On your turn the tab shows buttons laid out like the later handheld games: a big `FIGHT`, with `BAG`, `RUN` and `POKéMON` underneath. Above them, a row of balls shows your party's health (grey for a fainted Pokémon) and, in a trainer battle, the trainer's on the right. Between turns, while attacks play out, the tab shows `INFO` instead.

These buttons press the game's buttons for you: tap `FIGHT` and then a move, and the game picks that move. While the game catches up, a small rocking ball shows over the buttons and your own controls pause for a moment so the two don't fight each other.

![The BATTLE tab on your turn: a large FIGHT button with EMBERPUP's icon, BAG, RUN and POKéMON below, the party's balls along the top](shots/companion-battle.png "Your turn in a trainer battle")

What each button does:

- `FIGHT` opens your four moves right away. Tap one to use it, or `CANCEL` to go back. Against a single foe, with `BATTLE HINTS` on, each move card shows the same numbers as `INFO` (see below): the share of the foe's HP it takes where its power was, the hits it takes as a tag by its name (`2HKO`), and `BEST` on the move to pick. Hold a finger on a move to see what it would lead to before you use it (see "Hold to preview" below).
- `BAG` opens the game's own bag on the top screen. Pick your item there; `BACK` on the companion backs out of it.
- `POKéMON` opens your party on the companion to switch (see [Switching during a battle](#switching-during-a-battle)).
- `RUN` runs away, and clears the "got away" message for you too. Against a shiny Pokémon it only picks `RUN` and leaves the rest to you: if the game asks whether you're sure (Unbound does), answer on the game's own `YES` or `NO`. If it asks at another time, `RUN` answers yes.

Elite Redux has no bag in its battle menu, so there the tab shows `RUN` and `POKéMON` side by side under `FIGHT`, with no `BAG`.

> [!NOTE]
> The touch buttons work in FireRed and Emerald and a growing list of hacks, in single battles. In double battles they work in the DS games, the original GBA games and a few ROM hacks (see [Double battles](#double-battles)). In other games, and in other games' double battles, use your controls as usual: `INFO` and `SUGGESTIONS` still work. The [Supported games](supported-games.md) page lists what each game has.

### Double battles

In HeartGold, SoulSilver, Platinum, Black, White, Black 2, White 2 and Origin HeartGold the buttons work in a double battle too. They follow the game's turn: first your Pokémon on the left, then the one on the right. On the second one's turn `RUN` becomes `BACK`, which takes you back to the first one's choice, as in the game.

After you pick a move, the tab shows the game's own choice of who to hit: the two foes on top and your two Pokémon below, in the places the game puts them. The ones the move can reach are lit, and each foe shows how hard the move hits it (`2x`, `½x` and so on). Tap one to use the move on it. A move that hits more than one at once lights them all and says `HITS ALL LIT`; tap any of them. `CANCEL` goes back to your moves.

In HeartGold and SoulSilver on Android, `POKéMON` opens your team on the tab in a double battle too, for either of your two: both that are out are tagged `OUT`, and on the second one's turn the Pokémon the first is switching to can't be picked either. With a partner battling beside you, it opens the game's own party screen. In the other games, and on other devices, `POKéMON` opens the game's own party screen in a double battle, so pick who comes in there. In Black, White, Black 2 and White 2, triple battles, rotation battles and battles with a partner beside you stay on the game's own menu.

In the original FireRed, LeafGreen, Ruby, Sapphire and Emerald, in every language and in their randomized versions, the buttons work in a double battle the same way. On the second Pokémon's turn `RUN` becomes `BACK`, as on the DS. A move that needs a target opens the same choice of who to hit, with both foes and your partner lit, since the game lets a move like that reach any of them. A move that hits more than one at once needs no choice there, so the game goes straight on, and a move that can also be aimed at the Pokémon using it lights that one too. `POKéMON` works as it does in a single battle.

A few ROM hacks work the same way in a double battle: both releases of Light Platinum+, Elysium Part B, FireRed & LeafGreen+ and Rhythm 1.7.1. In Rhythm a move that can also be aimed at its user only lets you pick between your own two, as that game does. Other ROM hacks keep their own menus in a double battle for now.

On the GBA and the DS alike, each move card grades the move against both foes, one short tag each: the first letters of each foe's name and how hard it hits (`CRAG ½x`, `MOTH 2x`).

## Moves and their verdicts

In the original FireRed, LeafGreen and Emerald in English, type tags are the game's own, read from your ROM.

Each move card shows its name, type, an icon for physical, special or status where the game's split is known, power (`PWR`) and `PP` left, plus a verdict against the foe in plain words (status moves deal no damage, so they have none):

| Verdict | Meaning |
| --- | --- |
| `SUPER 2x` | Super effective (`4x` when both of the foe's types are weak to it). |
| `NEUTRAL 1x` | Normal damage. |
| `RESISTED ½x` | Not very effective. |
| `IMMUNE 0x` | It won't affect the foe at all. |
| `STATUS` | A move that doesn't deal damage. In FireRed, LeafGreen, Ruby, Sapphire and Emerald it says what the move does instead: `SLEEP`, `POISON`, `BAD POISON`, `PARALYZE`, `CONFUSE`, a stat it raises for you (`ATK +1`, `SPD +2`, ...) or lowers for the foe (`FOE DEF -1`, ...), `HEAL 1/2`, `SLEEP, FULL HP` or `PROTECT`. Radical Red has these too, by its own moves, with the harsher drops (`FOE ATK -2`, `FOE SP. DEF -2`, ...); a move that does more than one thing there stays `STATUS`. |
| `NO PP` | Out of uses. You can't pick it. |

![The move grid: PAW SWIPE, WARY GLARE, CINDER SPIT and IRON NIP, each with its type, power, PP and verdict, and a CANCEL bar below](shots/companion-battle-moves.png "Picking a move")

When you move the game's cursor with your buttons, the battle buttons show where it is with the DS games' own cursor: red corner marks that pulse in and out. In Game Boy games and games without one-press picks, they don't.

### BATTLE INFO

Want to work the battle out yourself? Turn off `BATTLE INFO` in SETTINGS (the `BATTLE` page, in the `COMPANION` group). The `BATTLE` tab then has only your battle buttons: no `INFO`, no `SUGGESTIONS` and no ratings on your moves. In a double battle (other than in the games listed under [Double battles](#double-battles)), or in the window over the game, it just reminds you to use the game's own menu.

### BATTLE VIEW

The `BATTLE` tab opens on your battle buttons. If you'd rather read about the fight first and use the game's own menu, set `BATTLE VIEW` to `INFO` in SETTINGS (the `BATTLE` page, in the `COMPANION` group), or to `SUGGESTIONS` to see the best picks first. `BACK` on either still brings the buttons up.

### ONE-TAP MOVES

If you want to skip the `FIGHT` step, turn on `ONE-TAP MOVES` in SETTINGS (the `BATTLE` page, in the `COMPANION` group). Your four moves then sit right on your turn's screen, where `FIGHT` was, with `BAG`, `RUN` and `POKéMON` in a row underneath. One tap picks `FIGHT` and the move together.

![ONE-TAP MOVES and BATTLE COACH on: the advice line at the top, the foe card over the four move cards, BAG, RUN and POKéMON in a row below](shots/companion-battle-onetap.png "ONE-TAP MOVES")

### BATTLE COACH

`BATTLE COACH` (in SETTINGS, on the `BATTLE` page, right under `ONE-TAP MOVES`) puts the battle's numbers where you choose your move, so you don't need to open `INFO` to plan your turn. It works against a single foe, with `ONE-TAP MOVES` on or off, and doesn't need `BATTLE HINTS`:

- **A line of advice at the top of your turn's screen**, marked with a light bulb, where your party's balls usually are: which move to use, how many hits it needs against how many the foe needs on you, or that the foe wins the race and which of your Pokémon would do better. In a trainer battle the foe's balls stay at its end, so you still see how many it has left.
- **A card over your moves** names the foe with its HP and both Speeds (`SPEED 40 VS YOUR 48`), then says who moves first (`YOU MOVE FIRST`, `IT MOVES FIRST` or `SPEED TIE`) and how much of your HP the foe's hardest hit takes. With `ONE-TAP MOVES` on it's on your turn's screen; with it off, it's over the moves `FIGHT` opens.
- **Each move card** says how the turn would end if you used it: `KO FIRST` (you knock the foe out before it moves), `SAFE` (you live through its hardest hit), `MAY FAINT` (only its high rolls knock you out) or `FAINTS`. It's the same answer "Hold to preview" gives, without holding.
- **`POKéMON`** (with `ONE-TAP MOVES` on) shows the icon of a Pokémon in your party that would do better than the one out, when there is one. It's worked out the same way as `SUGGESTIONS`.

The line of advice shows on every screen. On a lower screen, such as a phone's, the card shrinks to one line (who moves first and the foe's hardest hit) and the buttons under the moves get a little shorter, so the cards stay readable. In `GEN 5` the advice sits on the red half above `FIGHT!` (under the moves with `ONE-TAP MOVES` on, in place of the party's balls), and the better Pokémon is named there rather than on `POKéMON`. Who moves first and the foe's hardest hit go in one line above the moves. With `SPOILERS` on, the card and the move cards leave out the foe's Speed and moves, as `INFO` does.

### HINTS ON GAME

`HINTS ON GAME` (in SETTINGS, on the `BATTLE` page, under `BATTLE COACH`) marks each move in the game's own move list, on the game's screen, the way newer games mark their move buttons: a small tag at the right end of each move's line with how hard it hits the foe, `2x` or `4x` in green, `1x` in grey, `½x` in red and `0x` in dark grey. Where a long move name leaves no room for the tag, a dot in the same colour stands in for it (with `ASPECT` on `EXPAND` the list's box is wide enough for every tag). Moves that do no damage and moves with no PP left get no tag. It shows while the game's list waits for your pick, in a single battle. It needs `BATTLE HINTS`, and the row is there only in the games that have it: Red, Blue, Yellow, Gold, Silver and Crystal (not the Japanese releases, and not the fan-made games built on them). On the 3DS, the PS Vita, a computer or a Linux handheld it's on the companion's `BATTLE` page too, on the top screen's game picture; there it's left off while `EXPAND` draws the battle.

### LAST BALL

In a wild battle, a small white button with a ball on it sits at the corner of your turn's screen, by `FIGHT` (with `ONE-TAP MOVES` on, at the start of the row underneath). It shows the ball you threw last and how many you have left. Tap it and that ball is thrown at once, without opening the bag: the game plays its own throw, shakes and catch. If you're out of that kind, it shows the first ball in your bag instead. The ball that never fails is left out, so a tap can't spend it by accident: it only shows when it's the ball you threw last.

It only shows when the game would let you throw: a wild battle with one Pokémon facing you, and room for a catch (a free spot in your party, or in a box). Turn it off with `LAST BALL` in SETTINGS (the `BATTLE` page, in the `COMPANION` group). It's there with the `GEN 4` look of `BATTLE STYLE`, in FireRed, LeafGreen, Emerald, Ruby and Sapphire and in the hacks on their code where the bag tab's `USE` works.

In Diamond and Pearl (every language), Platinum, HeartGold, SoulSilver, Black and White the button taps through the game's own bag for you: the Poké Balls pocket (or the bag's last used item) and the ball's `USE`, so you see the bag open and close. There it shows when the ball is the last item you used from the bag in a battle, or sits on the page the pocket opens on (in HeartGold and SoulSilver: when all your balls fit on one page); otherwise there's no button until you've thrown one of that ball from the bag yourself.

On a device with one screen, the same ball sits under `RUN` in the [`BATTLE BUTTONS`](#on-one-screen-battle-buttons) of a GBA game.

You can also throw it with a button of your own: give `THROW BALL` a key on the [`HOTKEYS`](controls.md#hotkeys) page (it has none to start with). Press it while the battle waits at its first menu, the one with `FIGHT` and `RUN`. If it can't throw, a short message on the game says why. The hotkey works with either `BATTLE STYLE`, and it needs `LAST BALL` on.

### BATTLE STYLE

The battle screen comes in two looks, and both work the same way. `GEN 4` is the one shown above: big coloured buttons. `GEN 5` is laid out and coloured like the fifth generation's own touch screen, and fills the whole companion screen above the tab bar. It's a big ball, red on top and pale below, with a dark band across it that swells into the `FIGHT!` button in the middle. `BAG`, `RUN` and `POKéMON` are round dark plates rising from the bottom edge, `BAG` and `POKéMON` joined to the sides and `RUN` a little lower in between. Your party's balls sit under `FIGHT!`, and in a trainer battle the trainer's sit above it. `INFO` and `SUGGESTIONS` are the two small plates in the top corners.

![GEN 5: FIGHT! on the dark band across a red and white ball, round BAG, RUN and POKéMON plates below, the party's balls in between](shots/companion-battle-gen5.png "BATTLE STYLE: GEN 5")

In `GEN 5`, `FIGHT!` grows the band into a dark field with your four moves on it, each plate edged in its move's type colour: the name, the type and PP, then the move's power and, with `BATTLE HINTS` on, how well it hits. Against a single foe, `BATTLE HINTS` puts the share of the foe's HP and the hits it takes in the power's place, and `BEST` beside the PP of the move to pick. The round plate with the arrow at the bottom right takes you back. `POKéMON` opens the game's style of party screen: a plate for each of your Pokémon with its HP bar, and the one to send in marked `BEST` when `BATTLE HINTS` is on. While the attacks play out, the tab shows a closed ball in the dark until your next turn. With a controller, the cursor is a set of rounded pink corners that pulse, as in the game.

![GEN 5's moves: four dark plates edged in their type's colour over a dark field, your party's balls under them and the arrow back](shots/companion-battle-gen5-moves.png "GEN 5's moves")

`CUSTOMIZE` asks which look you want in its `BATTLE` step, with both side by side (see [Customize: the look, step by step](screen.md#customize-the-look-step-by-step)). Change it any time with `BATTLE STYLE` in the companion's SETTINGS (the `BATTLE` page, in the `COMPANION` group). On a device with one screen it also sets the look of the `BATTLE BUTTONS` beside the game (see below). `ONE-TAP MOVES` and `BATTLE COACH` work with either look. Yellow keeps its own black and white text boxes whichever you pick.

## INFO: the whole matchup on one page

Tap `INFO` for the battle at a glance. It's split down the middle, you on the left and the foe on the right, each part in its own ruled box (yours in the menus' colour, the foe's in rose):

- **Top**: a card for each Pokémon in battle with its icon, name, level, status, types and HP. Your card also warns you when the foe's type hits you hard (for example `ROCK 2x`), or says `RESISTS` when you shrug off its types. Against a single foe, with `BATTLE HINTS` on, the foe's card says who moves first: `FASTER` when it acts before you, `SLOWER` when you do, `SPEED TIE` when it's a coin flip. That goes by both Pokémon's Speed and its changes, and paralysis, which quarters it (halves it in ROM hacks built on the newer engine). A move that always goes first (a quick strike) still beats a faster foe. In Quetzal (Alpha 9 v1), a Pokémon that has terastallized shows its Tera type instead, and the verdicts and suggestions go by it. Tap a card's picture or name to open that Pokémon's `DEX` entry; BACK brings you back to the battle ([Pokédex](dex.md#from-other-screens)).
- **Bottom left**: your moves, each with its type tag and name, then its verdict against the foe, power and PP. Against a single foe, a damaging move also shows how much of the foe's HP it takes, as a range for the game's random roll (`40-47%`). `KO` means even the lowest roll finishes the foe off, and `KO?` means only a high roll does. When it takes more than one hit, the count follows from the HP the foe has left: `2HKO` means two hits do it whatever the rolls, `2HKO?` that two do it only with high rolls (up to four hits are counted). The move that finishes the foe in the fewest hits is tagged `BEST`; ties go to the surer move, then the harder hitting one. It's worked out from both Pokémon's stats and stat changes, the move's power and type, and the same-type bonus. In ROM hacks built on the newer engine (Heart and Soul, Lazarus, SoulGold and others like them), each move's own physical or special kind comes from the game, and the damage follows that engine's rounding, which can be a point off the older games'. Radical Red's own split and damage are read from the game the same way.

The move's own effect counts too, where the game's move data says what it is:

- **A move that makes its user faint** shows `SELF-KO` in place of a hit count, its card's turn result is `FAINTS`, and it's never `BEST`, the advice line's move or the move a switch-in is ranked on. A foe's such move counts against you only when it can knock you out in one go.
- **Fixed damage** (a move that always takes the same amount, the user's level, or half the HP left) shows its exact share. A one hit knockout move shows `OHKO` (it does nothing against a higher level), and a move that only cuts the foe down to your HP shows `CAN'T KO`.
- **A move that hits more than once** counts every hit: the fewest hits at the lowest roll, the most at the highest.
- **A move that charges first or has to rest after** counts the turns that costs: `4 TURNS` in place of `2HKO`. It's never `KO FIRST`, since its first turn does nothing.
- **Power the battle decides** is worked out from what the battle shows: twice the power when you're poisoned, burned or paralysed for the move that likes it, less power at lower HP for the eruption kind, more at lower HP for the desperate kind, the lowest and highest of a random power, and a move that grows stronger each turn in a row counted use by use. A move that lowers your own stat after it is counted weaker each use after the first.
- **On the DS games** the move data comes from your own cart, the ROM hacks' included except Origin HeartGold: the later moves' own rules count too, such as more power against a sleeping or worn down foe, power from both Pokémon's Speed, swinging the foe's own Attack, always landing a critical hit, or putting all your HP into one blow. A move whose power hangs on something the companion doesn't read (a held item, a berry, weight) shows no share.
- **In ROM hacks built on the newer engine** each move's effect is read from the game's own move data, so the same rules count there, its own new moves included. Where the game's data doesn't make an effect clear, the move counts as a plain hit.
- **A move that only sometimes works** says so: `1ST TURN` (it only works on your first turn out), `IF NOT HIT` (it fails if the foe hits you first, so it's never `BEST`), `LANDS LATER` (the damage comes two turns on). A move that only hits a sleeping foe shows `0%` while it's awake, and one that leaves the foe at 1 HP shows `CAN'T KO`.

The advice line and the switch-in ranking play the race out turn by turn, once with the rolls against you and once with them for you, so recoil you take, HP you drain back, a turn spent charging or resting and the foe's own such moves all count. When the advice rests on a move that can miss, it says how often it hits (`It hits 85% of the time.`). Among moves that are otherwise equal, `BEST` prefers the surer one, then the one more likely to land a critical hit.

 Critical hits, abilities, held items, weather and burns aren't counted, so treat it as a close guide rather than the exact number. It shows while `BATTLE HINTS` is on.
- **Bottom right**: what the foe is `WEAK TO`, what it `RESISTS` and what it's `IMMUNE TO`, strongest weakness first.

![The INFO page: EMBERPUP's card and moves on the left, CRAGMAW's card and its weaknesses on the right, the foe team along the bottom](shots/companion-battle-info.png "INFO in a trainer battle")

In a single battle all of that fits without scrolling. In a double battle the page shows one of yours and one foe at a time, so it stays as easy to read: it opens on the Pokémon the game is asking you about, its moves graded against the foe on the left. Tap one of your two cards, or one of the foes' cards, to switch to it; the one you're not looking at is dimmed. The foe's weaknesses, details and moves follow the foe you picked.

### Foe details

Scroll down the foe's column for more:

- `ABILITY`, `NATURE` and `HELD ITEM`, and its `EV YIELD`: the effort values it gives the Pokémon that beat it (`1 ATTACK, 1 SPEED`). The yield shows in the games where `CATCH` (below) works. Tap `ABILITY` to see what it does, in the games where the [Pokédex](dex.md#an-entry) can show that too. In SoulGold 1.2.1 `INNATE` lists its extra abilities as well: one that isn't working yet has its level beside it. The `BATTLE HINTS` verdicts don't count them, like any other ability.
- Its stats as they stand in this battle. Any stat that's been raised or lowered gets a small pill (+2 in green, -1 in red), and accuracy and evasion show up once they've changed.
- Its moves, each with a verdict on what it does to *your* Pokémon. A `SUPER` here is a warning.

To give the foe the whole page, tap the button with the corner arrows at the bottom right. Your side shrinks to a strip with your Pokémon's sprite and an upright HP bar, and the foe's facts and moves get the room. Tap it again to go back. PokeDaisy remembers your choice for the next battle.

### Catching

In a wild battle with one foe left, the foe's column starts with a `CATCH` line: each kind of ball in your bag with its chance to catch the foe right now, the best first. It's worked out the way the game works out a throw: the foe's own catch rate, how much HP it has left, a status (sleep or freeze count more than poison, a burn or paralysis), and each ball's own rule, such as the one for water and bug types, the one for under the sea, the one that's better on low level foes, the one for kinds you've already caught and the one that gets better as the battle goes on. The ball that never misses shows `100%`. In the Safari Zone it's the zone's own ball, and it follows the rocks and bait you've thrown.

In HeartGold, SoulSilver, Platinum, Diamond and Pearl the DS games' balls follow their own rules too: the one that's better at night or in a cave, the one that's best on the first turn, and the battle's turn count for the one that gets better as the battle goes on. HeartGold and SoulSilver add the balls made from the berries of the trees in the woods, each with its rule (fast foes, a foe below your own Pokémon's level, a foe you're fishing for, a heavy foe, one of your Pokémon's kind and the other gender, the kinds one evolution stone evolves), and the one for the Bug-Catching Contest. In their Safari Zone the zone's ball follows the bait and mud you've thrown. In the Safari Zone of all three, the line says how many of the zone's balls you have left.

Origin HeartGold has a throw of its own, and the line follows it. Your badges matter: until you have enough of them, a foe above the level they allow is harder to catch, and every throw is far harder while your own Pokémon is at a lower level than the foe. Low level foes are easier, and a ball can catch on its first shake (more often the more kinds your Pokédex has caught, and more often again with the charm that helps catches). Its balls follow its own rules too, including the one that works best on the strange visitors from another world and is weak on everything else.

When there are more kinds of ball than fit on the line, a tag says how many more (`+4`): tap the line to see them all, and tap it again to fold it back. A ball whose rule needs something the companion can't read right now (your Pokédex, or the kind of place you're in) is left off rather than guessed.

`CATCH` works in the original FireRed, LeafGreen, Ruby, Sapphire and Emerald in every language, their randomized versions, and the ROM hacks that kept the original games' throw. On the DS it works in HeartGold, SoulSilver and Platinum, in Diamond and Pearl (every language but Japanese), in Origin HeartGold and in some of the DS ROM hacks that kept those games' throw, but not yet in the fifth generation's games. It doesn't show in a trainer battle, with two foes, when you have no room for another Pokémon, or in ROM hacks with their own catching rules, where the numbers would be wrong.

### Shiny foes

When the wild Pokémon you're facing is shiny, the BATTLE tab says so with a gold `SHINY` plate at the top right, where a trainer's Poké Balls would be. On `INFO` its name gets a gold sparkle, and its icon shows in its shiny colours inside a gold frame. This works in the original FireRed, LeafGreen, Ruby, Sapphire and Emerald, in every language, and in the hacks [SHINY ODDS](controls.md#shiny-odds) lists, and goes well with it. It works in Gold, Silver and Crystal and their hacks too, except Polished Crystal. In Red, Blue and Yellow, which have no shinies, it marks a foe whose hidden strength values would make it shiny in Gold, Silver and Crystal; its icon keeps its usual colours there.

### Battle focus

Turn on `BATTLE FOCUS` in SETTINGS and `INFO` becomes one page that fits the screen, with nothing to scroll. It shows one Pokémon at a time:

- Its sprite, its name with its types under it, and beside them its `ABILITY` and, under that, its `HELD ITEM`. HP and level are left out.
- Its stats, with the same stage pills.
- Its four moves, two by two, each with its verdict.
- What it's `WEAK TO`, what it `RESISTS` and what it's `IMMUNE TO`.

The button at the bottom right turns the page from the foe to your Pokémon and back. The column down the right of the page follows it: on the foe's side it's the trainer's team (balls until you've seen them), on yours it's your whole team, every one showing. Tap one to look at it; the one you're looking at gets the frame. Tap the picture or the name at the top of the page to open its `DEX` entry. Back sits under the column, so the page gets the whole height. `SUGGESTIONS` and `STATS` aren't on this page; turn `BATTLE FOCUS` off to get them back.

In a double battle the page follows the turn. It opens on the Pokémon the game is asking you about, with its moves graded against the foe you've picked. The column lists the four Pokémon out, yours first and then the foes, each with its HP under it. Tap one of yours to look at it, or tap a foe to make it the target. The button at the bottom right then turns the page from your Pokémon to that foe and back.

In a trainer's double battle the page shows one foe at a time, the one on the left to start with. Both foes that are out show their icon in the column, and only the one you're looking at is framed. Tap the other to look at it, just as it is in the battle; a Pokémon that's out is never `UNSEEN`. Your side shows one of yours, the one on the left until you tap another.

### Foe IVs

The foe's IVs, EVs and nature are hidden by default, since knowing them is a bit of a peek. Turn on `FOE IVS` in SETTINGS and `INFO` gets a `STATS` button: your Pokémon and the foe side by side, each stat with its IV and EV, plus `NATURE` and `HIDDEN POWER`. It's the same view as the [STATS page in a summary](party.md). In the Game Boy games it shows DVs and stat experience instead ([how they differ](party.md#in-the-game-boy-games)); a wild foe there never has any stat experience. In SoulGold it works on Android, iPhone and iPad. The other versions of PokeDaisy can't read its IVs yet.

With `FOE IVS` on, the foe's own page (`FOE DETAILS`, or the foe's side of `BATTLE FOCUS`) also shows its `NATURE`, its HP's IV, and each stat's IV right beside the stat. `BATTLE FOCUS` has no `STATS` page, so that's where you find them there. Game Boy games show DVs instead.

## The foe's team

In a trainer battle, the bar along the bottom of `INFO` and `SUGGESTIONS` shows the trainer's whole team in order. Pokémon you've already seen show their icon (faded once fainted). The ones the trainer hasn't sent out yet are balls.

Tap any slot to look at that Pokémon instead of the one in battle: `INFO` and `SUGGESTIONS` switch to it, with a red frame around its slot and a pill by its name:

- `NEXT`: the one the trainer is about to send in. The pages switch to it by themselves when the trainer announces it.
- `FAINTED`: already beaten.
- `RESERVE`: seen earlier in this battle, now waiting.
- `UNSEEN`: not sent out yet. Tapping a ball shows you what's inside, so leave them alone if you like surprises.

Tap the framed slot again to go back to following the battle.

## SUGGESTIONS: who and what to use

Tap `SUGGESTIONS` for a ranking of your whole party against the foe. At the top is a `VS` line with the foe's level, types and HP. Below are the three best picks, marked `1ST`, `2ND` and `3RD`. Each shows the Pokémon's card (with `OUT` on the one already in battle) next to its best move and that move's verdict. Tap a picture or a name, the foe's or one of yours, to open its `DEX` entry.

The ranking plays out each Pokémon against this foe as a race in real damage: how many hits it needs to knock the foe out, how many the foe's best move needs on it, counting the free hit it takes as it comes in, and who moves first. The ones that win the race come first, then the close calls, then the ones that lose, and last any that would faint as they come in. The Pokémon already out is in the race too, without that free hit: when staying in beats every switch, it's the one tagged `BEST`. When the foe's moves aren't known (with `SPOILERS` on, or before they're read), it goes by how fast each one knocks the foe out. Where a Pokémon's stats can't be read, the ranking falls back to how hard its best move hits and how badly the foe's types could hit back. Tap another of the trainer's Pokémon in the bottom bar and the list re-ranks against that one, which is handy for planning your next switch.

Against a single foe, with `BATTLE HINTS` on, each pick's move is the one its move screen would tag `BEST`, with the same numbers as `INFO`: the share of the foe's HP it takes and the hits it needs (`11-16% 2HKO`). The one out uses its battle stats and stat changes; the others use their summary stats.

![SUGGESTIONS against CRAGMAW: a VS line for the foe, then three picks from the party, each with its best move and that move's verdict](shots/companion-battle-suggestions.png "SUGGESTIONS")

## Switching during a battle

`POKéMON` opens your party with the game's own party slots, filling the tab, and "Choose a POKéMON." with a `CANCEL` button below. The cursor starts on SUGGESTIONS' top pick, tagged `BEST`; the Pokémon already in battle is tagged `OUT`, or `BEST` when staying in is the better choice.

Tap a Pokémon to send it in. PokeDaisy works the game's party menu for you, and the top screen holds still while it does, so you don't watch the menus flash by. A fainted Pokémon, an egg or the one already out can't be picked.

The same pane appears when the game asks you to choose, for example after one of your Pokémon faints.

This works in the Game Boy games too (Red, Blue, Yellow, Yellow Legacy, PureRed, PureBlue, PureGreen, Brown, Gold, Silver, Crystal, Crystal Legacy, Ambrosia, Crystal Clear, Prism and Polished Crystal). There the game asks what to do with the Pokémon you picked, and PokeDaisy answers its switch option for you.

On the DS it works in Platinum, HeartGold, SoulSilver, Black, White, Black 2 and White 2, in every language PokeDaisy supports, and in Diamond and Pearl (every language), in a single battle; in HeartGold and SoulSilver on Android in a double battle too. PokeDaisy taps the game's own touch screen for you: `POKéMON`, then your pick's panel, then its `SHIFT`. You'll see the touch screen do it, so it takes about a second. After one of your Pokémon faints, the game's own party screen is yours to tap, as usual.

![The switch pane: the party in the game's slots, one Pokémon tagged BEST, EMBERPUP tagged OUT and GALEFINCH fainted, with Choose a POKéMON. and CANCEL below](shots/companion-battle-switch.png "Choosing who to send in")

## On two screens: HIDE BATTLE MENU

With the companion on a second screen, its battle buttons do the choosing, so the game's own menu is left off the game's screen: no `FIGHT`, `BAG`, `POKéMON` and `RUN` box, and no list of moves. The game's "What will ... do?" box runs the whole width instead, with a sign of two screens at its right, the bottom one lit, like a DS game pointing you at its touch screen. Pick on the companion as usual and the battle plays out on top.

Your game's buttons work on the companion's buttons too. The one the game's cursor is on is lit from the start of your turn, and the D-pad moves it the way the companion lays them out: up to `FIGHT`, down from `FIGHT` to `RUN`, left and right along `BAG`, `RUN` and `POKéMON`. A picks the lit one and B goes back, as in the game. In your moves the D-pad walks the four cards. While the menu is hidden, `FIGHT` and `POKéMON` on the companion open the game's own moves and party screen, so your buttons always work on what you see. The menu comes back by itself where the companion has no buttons for it: in a double battle, in the Safari Zone and in the games' tutorial battles (your very first battle, and the catching lessons). Nothing in the game changes; only the picture does.

This is in FireRed, LeafGreen, Emerald, Ruby and Sapphire in every language, several hacks built on them, and Gold, Silver and Crystal in English, German, French, Italian and Spanish. In those three your moves are a list: up and down walk it. To see the game's menu again, turn off `HIDE BATTLE MENU` in SETTINGS (ON THE GAME group, on either screen). It's on by default, and only there on a device with two screens. On a 3DS it's in FireRed, LeafGreen and Emerald, on every GBA core, in the companion's SETTINGS under GAMEPLAY.

On a computer or a Linux handheld it's in the same three games, while the companion is on a second screen. The row is in the companion's `SETTINGS` under `GAMEPLAY`, and says `NEEDS TWO SCREENS` while there's only one. If you used PokeDaisy there before this row worked, it may be `OFF`: turn it on once.

In a DS or 3DS game the menu is on the touch screen, which the companion covers while it's on your bottom screen. Press the D-pad when it's your turn and your buttons move down to the companion's battle buttons, with a ring round the one you're on: the D-pad moves it, A picks and B goes back. Once the turn starts your buttons are the game's again, and they go back down by themselves on your next turn, until you tap the companion or press START. In a double battle that includes picking who a move hits in the DS games ([Double battles](#double-battles)); in a 3DS game use the touch screen.

## On one screen: BATTLE BUTTONS

On a device with one screen, held sideways, three buttons sit at the top right of the screen during a battle: `FIGHT`, `POKéMON` and `RUN`. They use the room beside the game (with `ASPECT` on `EXPAND`, the background past the battle's edges; on `ORIGINAL`, the black bar), and on a screen where that's narrow they reach a little into the battle's top-right corner, where there's only background.

- `FIGHT` (with your Pokémon's icon on it) opens your moves as a list down the right side of the screen, one row each in the colours of the BATTLE tab's cards: the move's name and `PP` left, its type and power, and with `BATTLE HINTS` on its verdict against the foe (like `SUPER 2x`). Against a single foe, `BATTLE HINTS` also puts the numbers from `INFO` there: a damaging move's share of the foe's HP and the hits it takes (`41-49% 2HKO`) where its power was, the `BEST` tag on the move to pick, and over the list the foe's name with `FASTER`, `SLOWER` or `SPEED TIE` and how much of your HP its hardest hit takes (`HITS YOU 22-29% 3HKO?`). Tap one to use it; a move out of PP can't be picked.
- `POKéMON` opens your party as a list down the right side, drawn like the game's own party list: each Pokémon's icon over its ball (animated like the game's), name, level or status, and HP bar. `BEST` marks the one SUGGESTIONS would pick (it's highlighted, like the game's cursor) and `OUT` the one battling. Tap one to send it in.
- `RUN` runs away. It's greyed out in a trainer battle, where you can't.
- In a wild battle of a GBA game with [`LAST BALL`](#last-ball), a smaller key under `RUN` shows the ball you threw last and how many are left. Tap it to throw that ball without the bag. With `UNDO TURN` on, `UNDO` sits under it, or beside it where there is only room for one (the count is left out then). If your touch controls or the edge of the screen leave no room there, the key stays away.

In supported Game Boy and Game Boy Color games, `FIGHT` opens a two-by-two move grid. The grid fits inside the landscape screen with `CANCEL` below the moves.

To close a list without picking, tap outside it or `CANCEL` under it. The buttons look like the BATTLE tab's and follow `BATTLE STYLE`: in `GEN 5` they're dark plates in a white rim, each move edged in its type's colour and each of your Pokémon in a green rim with its HP on a pale strip. They dim while the battle plays out. They slide in from the right edge as a battle starts, and slide away while a list is open or the game's own party or bag screen is up. They show in single battles of the games with touch buttons, and only when there's room beside the game: not with `ASPECT` on `STRETCH`, nor while the companion is locked open beside the game. To hide them, turn off `BATTLE BUTTONS` in SETTINGS (ON THE GAME group, on either screen).

In HeartGold, SoulSilver, Origin HeartGold, Platinum, Diamond, Pearl, Black, White, Black 2 and White 2 the battle stays wide, and its text box becomes a strip across the bottom of the screen: the game's question ("What will ... do?") at the far left, and the game's four buttons at the right, `FIGHT` and `BAG` over `POKéMON` and `RUN`. Each game keeps its own look: HeartGold's and SoulSilver's coloured buttons (Origin HeartGold's too), Platinum's (Diamond and Pearl wear them too), Black's and White's dark buttons with coloured words, and Black 2's and White 2's black buttons outlined in colour, those last two's round battle panels laid out as the same four buttons. They work like the GBA games' menu: corners pulsing like the game's cursor mark your choice (red in HeartGold, SoulSilver, Platinum, Diamond and Pearl, pink in Black and White, white and red in Black 2 and White 2); move them with the D-pad and press A, or tap a button. `FIGHT` turns the strip into your four moves, drawn like the game's own move buttons: the name, the type and the PP, and in the corner how hard the move hits the foe (`2x`, `1x`, `½x` and so on). B, or the back button beside them, goes back. `BAG` and `POKéMON` open the game's own bag and party, floating over the battle once they've faded in, and when you're done there the buttons come back. With touch controls on, the ones that would sit over the strip's buttons or moves step aside while they're up, so a tap there always reaches the battle. This is while `DS LAYOUT` is on `ONE SCREEN`. With `BATTLE BUTTONS` off, or in a double, triple or rotation battle, the game's own battle buttons float in instead, and so does the choice of which Pokémon to hit. On `PICTURE IN PICTURE` the game's own buttons are already there in the corner, so you tap those.

## Hold to preview

Against a single foe, with `BATTLE HINTS` on, hold a finger on a move instead of tapping it. A card shows what the turn would bring: `YOU HIT` with the share of the foe's HP the move takes, `FOE HITS BACK` with the foe's hardest hit on you (and which move it is), and how the turn ends. `KO FIRST` means you move first and finish the foe before it can hit back, `YOU SURVIVE` that even its hardest hit leaves you standing, `MAY FAINT` that only a high roll faints you, and `FAINTS` that any roll does. Hold a Pokémon in the `POKéMON` list the same way to see how it would fare coming in: the foe's hardest hit on it, `TAKES IT` or not, and the best it hits back with next turn. Lift your finger and the card goes; nothing is used or sent in by a hold, so tap when you've decided. It works on the BATTLE tab's moves and party and on the lists over the game, in either `BATTLE STYLE`. With `SPOILERS` hiding things, the foe's moves stay hidden and the card only says what you'd do.

## Turning the hints off

If you'd rather work out matchups yourself, turn off `BATTLE HINTS` in SETTINGS. The verdicts on moves, the foe's weaknesses, the warnings on your card and the `BEST` tag all go away. The facts stay: HP, types, levels, moves, power and PP. (`SUGGESTIONS` is still there if you ask for it.)
