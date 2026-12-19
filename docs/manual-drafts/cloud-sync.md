---
title: Cloud sync
summary: Keep your saves in the cloud, pick up on another device, and choose when two devices disagree.
section: player
order: 9
keywords: [cloud, sync, backup, online, saves, another device, phone, google, account, sign in, conflict, friends, trade, trading, settings, download]
---

> DRAFT, not published. Cloud sync is behind `FeatureFlags.cloudSync` (off by default, the user's call for 1.7.0).
> When the flag goes, move this page back into `docs/manual/`, the `CLOUD SYNC` words from `FLAGGED_SETTING_KEYWORDS` into
> `SETTING_KEYWORDS`, and put back what the commit that hid it took out (`git log -S"Cloud sync" -- README.md`): its row in
> settings-reference.md (Achievements), its line and bullet in troubleshooting.md's privacy section and README's bullet and
> Privacy lines. Then delete this note.

Cloud sync keeps every game's save in your PokeDaisy cloud. Play on your handheld, put it down, and pick up the same save
on another device. The cloud also keeps older saves of each game, so a mistake can be undone.

Cloud sync is invite only while it's tested. If your account isn't on the list, signing in tells you so and nothing is
stored.

## Signing in

In the game list open `CLOUD`, between `TOOLS` and `SETTINGS` on the side bar (along the bottom on a phone held upright).
There are two ways in:

- `SIGN IN WITH GOOGLE` opens Android's account picker. One tap and you're in.
- `USE A CODE` shows a QR code and a short code. Scan it with your phone, or open pokedaisy.com/link there, and sign in.
  Or, on another device that's already signed in, open `CLOUD SYNC`, then `ADD A DEVICE`, and type the code. This way
  needs no keyboard and no Google account on the handheld. If your account already has as many devices as your plan
  allows, the code waits and says so: remove one under `Devices` on the web, and this one signs in by itself.

> [!WARNING]
> Only approve a code that's on your own device's screen right now. Someone who sends you a code is asking for your saves.

## On a computer or a Linux handheld

PokeDaisy for Windows and Linux (the Steam Deck and the handhelds PortMaster runs on) syncs with the same cloud. In the
game list open `SETTINGS`, then `CLOUD SYNC` in the APP group, and pick `USE A CODE`: approve the code at
pokedaisy.com/link on your phone, or with `ADD A DEVICE` on a device that's already signed in. The computer then shows in
`DEVICES` under its own name.

It syncs the same way as the app: before a game starts (`B` skips the check), when you close it, every 10 minutes while
you play, and when the game list opens. When two saves differ it asks `WHICH SAVE?` with the same three answers. The
page also has `SYNC SAVES` to turn it off on that computer, `SYNC NOW` and `SIGN OUT`. Game Boy, Game Boy Color, GBA and
DS saves sync there; GameCube memory cards and PC fan games don't.

## Your first sync on a device

Right after you sign in, nothing moves yet. `CLOUD SYNC` first shows what your first sync on this device will do: how
many games go up to the cloud, how many come down, how many are already the same, and how many differ on both sides
(each of those asks you when the game starts). `START SYNC` begins; `NOT NOW` leaves everything as it is.

## When it syncs

You don't have to do anything. Cloud sync works around your games:

- **Before a game starts**, it checks the cloud for a newer save. If there is one, the game opens with it. This takes a
  moment at most; `SKIP` plays the save on this device.
- **When you close a game or put the device to sleep**, the save goes up.
- **While you play**, a copy goes up every few minutes.
- **When the library opens**, every game is brought up to date.

When that takes more than a moment (a big library, a slow connection), a small window at the bottom of the library and
Settings shows how far it is. You can keep using the app meanwhile: it goes on in the background. Tap its `X` to hide it.

With no connection your games play from this device as always, and sync later.

## When two devices disagree

If you played the same game on two devices without them syncing in between (one was offline, say), cloud sync never
picks for you. When the game starts it shows `WHICH SAVE?` with both side by side: who's playing, play time, badges and
when each was saved. The one that looks further on is tagged `FURTHER`.

- `USE THIS DEVICE'S` makes this device's save the newest everywhere.
- `USE THE CLOUD'S` loads the cloud's save here.
- `DECIDE LATER` plays this device's save for now and asks again next time. The game shows `CONFLICT` in the library.

Whichever you pick, the other save is kept too. Find it in `CLOUD SYNC`, then `CLOUD SAVES`.

> [!NOTE]
> Loading an old save state puts that state's old save back. If cloud sync sees a save that looks older than the cloud's,
> it asks before sending it: `SEND IT ANYWAY` or `USE THE CLOUD'S`.

If a game is open on another device right now, starting it here asks first: `PLAY HERE` or `CANCEL`. And if you wake a
device whose game was played elsewhere since, it offers `CLOSE AND LOAD`.

## Older saves

`CLOUD SYNC`, then `CLOUD SAVES`, lists every game in your cloud, also ones that aren't on this device. A game's menu in
the library has `CLOUD SAVE` to go straight to its page. Tap a save there for what you can do with it:

- `RESTORE` makes an older one the newest on every device. The one it replaces stays in the list.
- `PIN` keeps one for good.
- `USE FOR ANOTHER GAME` copies it to another game on this device, for example a newer version of the same hack.
- `SAVE TO DOWNLOADS` puts it in your device's Downloads folder, for another emulator or a computer.

`BACKUPS PER GAME` sets how many older saves the cloud keeps: 3, 5, 10 or 20.

When you start a game that has no save yet, but your cloud has one of a game with the same name (an older version of a
hack, say), you're asked `USE THIS SAVE?`: `USE IT` copies it over, `START FRESH` doesn't.

## One game, your choice

A game's menu in the library also has `DON'T SYNC THIS GAME` (and `SYNC THIS GAME` to undo it). If you have the same game
twice on one device, each with its own save, only one of them syncs; the other shows `NOT SYNCED`, and `SYNC THIS COPY`
in its menu makes it the one that syncs instead.

## Mobile data

Saves are small, so they sync on mobile data too. Turn `MOBILE DATA` off and they wait for Wi-Fi instead.

Only your saves go to the cloud, never your games. Each device plays the games you put on it yourself.

## Devices and your account

`DEVICES` lists every device signed in to your cloud. Rename this one there, or remove one you don't use: it's signed out
at once, and its saves on that device stay.

`PLAN` shows which plan your account is on. The free plan has less room and lasts a while: when it ends, your saves stay
in the cloud for you to download, and new ones wait on your devices until you move to another plan.

`SIGN OUT` stops syncing on this device. `DELETE CLOUD DATA` deletes every save in the cloud, then the account.
The saves on your devices always stay.

You can also see your saves on the web at pokedaisy.com/cloud: download one, restore an older one, or upload a save file
from another emulator. For Red, Blue, Yellow, Gold, Silver, Crystal, FireRed, LeafGreen, Ruby, Sapphire, Emerald and the DS games (Diamond, Pearl, Platinum, HeartGold, SoulSilver,
Black, White, Black 2 and White 2) it also shows what's in the save: your trainer
card, your party (tap one for its stats, moves and where you met it), every PC box, your bag and your Pokédex. `Showing`
switches to an older save, and `Open a save file` reads one from your computer without sending it anywhere.

ROM hacks the app's save editor knows show the same way, with their own Pokémon, moves and items: Unbound, Radical Red,
Lazarus, Seaglass, Glazed, Emerald Legacy, Recharged Emerald and the others it opens. The website has no copy of your
game, so the app sends what it read from yours (names, items, how each Pokémon grows, never the game itself) the next
time it syncs that game. Until it has, a hack's save shows its trainer only. Types are the hack's own (its new ones too);
a move's type and Hidden Power show only where the hack keeps them the way the original games do.

`Edit` changes a FireRed, LeafGreen, Ruby, Sapphire or Emerald save right there, and a ROM hack's from that list: your
money and coins, how many of an item you carry, and a Pokémon's IVs, EVs and nickname. Only what the game itself could
hold is allowed (a hack's own limits, like its bigger stacks), and eggs and key items
stay as they are. A Red, Blue, Yellow, Gold, Silver or Crystal save gets `Edit` too: money, coins, items, and a Pokémon's
nickname, DVs (0 to 15) and stat experience, its stats worked out again as the game would. `Save to cloud` makes your changes the newest save, which your devices get the next time they sync; the
save it replaces stays in its history, so you can always go back. `Download file` gives you the changed save instead. Each
Pokémon shows with its own picture once the app has synced that game: the pictures come from your own copy of the game.

On the web, `Save history` has `Show what changed`: next to each save, what happened since the one before it, like more
play time, a new badge, new Pokédex entries, a Pokémon that joined, evolved or leveled up. A play time that went back
means an older save came in. `Account` has `Download every save`: the newest save of every game in your cloud, in one zip.

## Your achievements in the cloud

Signed in to RetroAchievements too? When you close a game, its achievements go up beside its save: which ones you have,
when you got them, and your points. On the web each game's card shows how many you have, its `Overview` shows your
progress, and its `Achievements` tab lists every one with its badge, newest first; `Unlocked` and `Locked` narrow the
list. They're as you left them the last time you closed that game in PokeDaisy, from whichever device that was. In the
app, `CLOUD SAVES` shows the count beside each game. `ACHIEVEMENTS` on the `CLOUD SYNC` page stops sending them.

A game you show to friends shows them your count too, never the list. Computers and Linux handhelds send them the same
way.

## Covers on the web

The cover each game shows in your library goes up beside its save, so the web's games list, a game's page and its
`Overview` show it too. It's the very file your library has (the one it got for you, or a picture you picked yourself),
sent from your device; the cloud never looks for covers itself. A game with no cover shows a cartridge we drew instead.
`COVERS` on the `CLOUD SYNC` page stops sending them.

The cloud keeps one copy of a file that several players sent, and lets each of them see it only because they sent those
same bytes themselves. A friend sees your game's cover only when their own library sent the same file. A cover can be
taken down on its owner's request, like anything else in the cloud.

## A guide for each game

A game with a `GUIDE` tab in the companion gets a `Guide` tab on the web too, once you've played it with cloud sync on.
`Bosses` lists the leaders and other big fights in order, how high their strongest Pokémon is, and which ones your save
has beaten; the next one shows its team, and the ones further ahead keep theirs hidden until you tap `Show their team`.
`Areas` lists every place with its wild Pokémon by how you meet them (grass, surfing, each rod), marks the ones your
Pokédex has caught, and shows the items and gifts around it, the ones you already got marked; the place you're in comes
first, and the search box finds a place, a Pokémon or an item. `Tips` has the guide's own pages.

`Coach` puts the next boss's team against your party: for each of yours against each of theirs, your best move, how
much of their health it takes and in how many hits, their best move back and who goes first. `Bring these` picks the six
from your party and your boxes that answer their team best, and `Only Lv N or under` keeps to the boss's top level for a
level cap run. Under it, tips with a reason each: a Pokémon of theirs nobody in your party hurts much, a move of theirs
that hits most of your party hard, who's hurt in your save, a better pick waiting in a box, a TM in your bag that would
help. Pick another boss from the list to plan ahead (its team shows once you ask). `Damage calc` does the same sums for
any two Pokémon: yours, from your boxes or a boss's. The numbers are the games' own formula without critical hits, held
items, abilities or weather, and a boss's stats are a close guess, so read them as about right.

It comes from what the companion's guide reads from your game while you play, sent beside the save. The cloud keeps one
copy that several players sent and shows it only to the ones who sent it themselves, like covers.

## Your journey

A game's `Journey` tab tells its story from the saves the cloud keeps: day by day, when you played, on which device, the
badges you earned and the Pokédex milestones you passed. `Read each save for more` opens every kept save to add who
joined your team, who evolved and who levelled up. A day you earned a badge has `Share card`, the share card of that
save. The cloud keeps your newest saves (as many as the app's `BACKUPS PER GAME` says); pin one in `Save history` to keep it in your
journey for good.

## Your collection

`Collection` in the side menu puts every Pokémon of every save you keep in the cloud in one place. `Living dex` shows
one cell per species, filled where any of your saves holds one; tap a cell to see which save and box it's in, or where
to get one. `All Pokémon` lists them all with a search, a game, `Shiny only` and an order. `Missing from a game` picks
one of your saves and lists what its Pokédex hasn't caught, each with the ways in: one waiting in another of your saves
(a trade, or Pal Park and Poké Transfer once that game has its National Pokédex), a friend whose shown party has one, or
the places your games' guides list it. The page only says where: make the trade in the app, or a Gen 3 trade under
`Friends`.

## Your Nuzlocke run and shiny hunts

With the companion's Nuzlocke tracker on, a game's page gets a `Nuzlocke` tab: the team still standing, the graveyard
with who fell where, and every area of the run with how it went. A game with hunts in the companion's `HUNT` tab gets
`Shiny hunts`: each hunt's count, odds, the chance of a shiny by now, encounters an hour and the shinies found. Both come
from the app with your save and only show here: change them in the app.

## The map

A game's page has `Map` once the app has sent it: your game's own region map, drawn from your copy of the game, with your
player's head where your newest save stands. Tap a place for its name; where the guide knows it, `What's found here`
opens that place's wild Pokémon and items under `Guide`. `Find a place` picks one by name, and a game with more than one
map has a button for each.

## Watching a game live

While you play, the game's card on the web says `Live`, it moves to the top of your games, a `Live` link to it shows on the
side bar, and its page gets a `Live` tab: where you are, on the game's own
region map when it has one (tap the map to open the `Map` tab), your party as cards with HP, experience, moves and what
each one holds as they change, and in a battle the Pokémon you face with the move your coach would pick against it. It catches up within
a few seconds of the game, and once you close the game it shows how you left it. Only your account sees it. `LIVE VIEW` on
the `CLOUD SYNC` page turns it off.

## Your trainer card

For the games the companion has a `CARD` tab, the app draws your trainer card from your own copy of the game each time it
syncs, and a game's `Overview` on the web shows it small inside the trainer card, as the game does. Tap it for the back. Your games list shows the game's
badges on each card, the ones you have lit, with your player's head from the map. The card carries your name and money,
so only your account sees it, never your friends.

## A card to share

A game's `Overview` on the web has `Share card`: your trainer, badges, play time, Pokédex count and party as a picture,
ready to download, copy or share. `Pokémon pictures` draws your party with the pictures from your own copy of the game;
without it each one is a numbered tile in its type's colour. Nothing else of your save is on the card.

## Your settings on another device

Under `SETTINGS` on the `CLOUD SYNC` page, `SEND MY SETTINGS` puts this device's settings, buttons, hotkeys and cheats in
your cloud. On another device, `USE CLOUD SETTINGS` takes them: every setting there becomes the one you sent, then the app
starts again. Sign-ins and keys never go, and each device keeps its own cloud setup (its name, `SYNC SAVES` and
`MOBILE DATA`). It's the same file as `SETTINGS FILE`, without the file to carry around.
On a new device both buttons are on the first sync page too, so you can take your settings before deciding about your
saves.

## Trading between your own saves

`Trade` on the web's side bar swaps Pokémon between two of your own saves: pick two games, then a Pokémon from each one's PC.
The games' own rules apply, so what wouldn't trade over a link cable won't here either, and a Pokémon that evolves by trading
evolves as it arrives. Pick only one Pokémon that evolves in the other game and `Trade and back` sends it over and brings it
home evolved. Both saves change together or neither does, and your devices get them the next time they sync. Close both games
on your devices and let them sync first: a game that's open somewhere can't trade.

## Friends

On the web, `Friends` has your friend code. Give it to someone you know; they type it under `Add a friend`, and you're
friends on both sides. Nobody can find you any other way: there's no search and no public profile. `New code` stops the
old one (friends you have stay), and `Friends see you as` is the name they see.

A game's `Overview` has `Show to friends`. Your friends then see that game's trainer, badges, play time, Pokédex count,
party, how many achievements you have and which Pokémon its Pokédex has caught, and nothing else of the save. It follows
your newest save by itself. A friend's page shows the games they chose to show you; their Pokémon show with pictures from
your own copy of the same game, when you have it. `Compare with mine` there puts their Pokédex beside every game of yours:
what only they have caught, what only you have, and how many you share. One you haven't seen in any of your games shows
as its number with a `?`, so nothing is spoiled.

`Remove` ends a friendship on both sides. `Report` tells PokeDaisy and removes them too.

In the app, `CLOUD SYNC` has `FRIENDS` too: your code and name, `ADD` a friend by code, each friend's shown games, and
every trade below, step by step. Showing a game to friends stays on the web. Before each trade step the app syncs that
game on this device, so your newest play goes in, and after it the traded save comes down; a game that's open, or waiting
for you to pick between two saves, waits.

## Trading with a friend

FireRed, LeafGreen, Ruby, Sapphire and Emerald saves trade with a friend's, PC to PC, by the games' own rules: a game
without its National Dex yet takes only its own region's Pokémon and no eggs, FireRed and LeafGreen link with the Hoenn
games only after the Sevii Islands, and Mail stays with its save.

1. On a friend's page, `Offer a trade`: pick your game, then a Pokémon from its PC. It leaves your save right away and
   waits for your friend.
2. Your friend sees it under `Trades` and picks `Answer`: one of their games and a PC Pokémon to send back. Pokémon that
   evolve by trading evolve as they arrive, as they would in the games.
3. Back on your `Friends` page, `Take yours in` puts their Pokémon in your PC.

ROM hacks trade too, a save only with saves of the same hack (Unbound with Unbound, Lazarus with Lazarus), by that
hack's own Pokédex, items and trade evolutions. On the web a hack trades once the app has synced it (it sends what the
page needs to read your save); in the app, make each step on a device that has the hack in its library.

DS games trade too, in the app only: Diamond, Pearl, Platinum, HeartGold and SoulSilver with each other, and Black, White,
Black 2 and White 2 with each other, by those games' own rules (a Pokémon holding an item the other game doesn't have
stays home). The app reads these trades with the game itself, so make each step on a device that has the game in its
library. A ROM hack trades only with saves of the same hack. The web page lists DS trades but leaves their buttons to the
app.

An offer nobody answers in 14 days comes back: `Take it back` returns it to your PC, any time before your friend answers.
Each step is saved as your game's next save, which your devices get the next time they sync, so close the game on your
devices first (the page waits while one has it open). A trade stopped halfway (a page closed, no connection) waits on your
`Friends` page with a button to finish it or take it back; nothing is lost and nothing is copied.

## The terms, in short

- The cloud keeps your save files and their older copies, never games. Put only saves of games you own there.
- Your saves are yours and private to your account. Nobody else can read them, and they aren't sold or shared.
- Keep your own copies too: the cloud is a convenience, with no promise it never loses anything.
- An account that stores files it has no right to, or misuses the service, can be closed and its files deleted (see [Legal, copyright and DMCA](legal.md#repeat-infringers)).
- Friends see only what you choose to show them. Trades are between friends, for free: no selling Pokémon or saves, and
  no trading Pokémon a game couldn't have. Someone who does can be removed.
- Taken off the list, your files are deleted 30 days later; `DELETE CLOUD DATA` deletes them at once.
- A paid tier, when there is one, is billed by the platform you join it on, under that platform's terms.
