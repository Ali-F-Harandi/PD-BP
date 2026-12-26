# Game Boy saves: SAVE EDITOR, TRADE SAVES, MISSING, COLLECTION

**Phases 1 to 6 are built** (2026-12-21): Android, iPhone / iPad, computers, Switch, 3DS and PS Vita (docs/DEVELOPMENT.md's "Game Boy
saves"). Left: phase 7 (the hacks), a try on real devices, and the carts that weren't at hand (Red, Blue, Gold, Silver and Crystal in
the other European languages: read by the app from their tables' shape, untried; not yet known to the C core). What follows is the
plan as it was written, when no save tool opened a Game Boy save anywhere.

**Goal**: Red, Blue, Yellow, Gold, Silver and Crystal saves open in the same four tools as the GBA and DS ones, only ever
holding what the games could, and trade with each other the way the games did, the Time Capsule included.

**Not in it**: LINK PLAY for Game Boy games (a cable between two running cores, its own project), and moving a Game Boy
Pokémon to a GBA or DS game. No game ever did that, and it would mean inventing a nature, an ability and a personality.

## What's already there

- **The screens don't care about the generation**: `MonSaveEditor`, `TrainerBagEditor` and `SaveGameData` (`SaveModel.kt`).
  Gen 4 and Gen 5 each came in as a new implementation behind them.
- **Writing is safe for any file**: `SaveFileEdits` (file unchanged, backup first, atomic move, read back, boot fresh).
- **Records and boxes are decoded**, from a running game: `decodeGen1PartyMon` / `decodeGen1BoxMon`, `Gen2*` the same,
  `Gen1BoxLayout` / `Gen2BoxLayout`, with `*_boxes` fixtures for Red, Yellow, Gold, Silver and Crystal, English and German.
- **Rules from the cart**: learnsets and TM / HM bits (`GbLearnsets`), trade evolutions (`GbTradeEvolution`), max PP
  (`GbCenter`), names per language (`GameText`).
- **Saves to test with**: our own for Red, Yellow, Gold, Silver, Crystal and most of the hacks. None for Blue (Red's loads in
  it), and their boxes are empty: Pokémon have to be deposited in the games first, headless.

## The save files

The main data, its second copy and their checksums were checked on 2026-12-21 by working them out again on our own saves.
The boxes' places are the ones `Gen1BoxLayout` / `Gen2BoxLayout` read in a running game; Gen 1's box checksums came out right
only on boxes never used, so they want a filled one.

| | Gen 1 (Red, Yellow) | Gold / Silver | Crystal |
|---|---|---|---|
| Main data | 0x2598-0x3522 | 0x2009-0x2D68 | 0x2009-0x2B82 |
| Its checksum | 0x3523, one byte, the sum inverted | 0x2D69, 16-bit sum | 0x2D0D, 16-bit sum |
| Second copy | **none** | five pieces (0x15C7, 0x3D96, 0x0C6B, 0x7E39, 0x10E8), sum at 0x7E6D | 0x1209, sum at 0x1F0D |
| Box the PC is on | 0x30C0, inside the main data | 0x2D6C, no checksum | 0x2D10, no checksum |
| The other boxes | 0x4000 / 0x6000, 6 a bank, 0x462 each, a checksum a box and one a bank | 0x4000 / 0x6000, 7 a bank, 0x450 each | the same |
| Boxes | 12 of 20 | 14 of 20 | 14 of 20 |

A file is 0x8000 bytes, plus the clock's footer (0x8030 in Gen 2 here), which stays byte for byte.

What that means for writing:

1. **Gen 1 has no fallback copy.** A bad write loses the game, so the backup file is the only net. `build()` reads its own
   result back (checksums, party, every box) before handing it out, as Gen 3's does.
2. **Gen 2 has two copies: write both.** The game takes the main one, then the second if its sum is wrong.
3. **The PC's current box is stale in its own place.** Read and write it only where the table says; leave the stale one.
4. **Boxes may never have been set up.** Gen 1's bit 7 of `wCurrentBoxNum` says so (our Red save: every other box is 0xFF);
   our Crystal save holds count 255. Read those as empty. Before the first Pokémon goes into one, do what the game does
   (`EmptyAllSRAMBoxes`, the bit, the checksums).
5. **Boxes have no holes.** They're a count and a packed list, like a party. Putting a Pokémon on any empty place adds it at
   the end, and taking one out moves the rest up. The Gen 3 to 5 editors allow holes, so this is new for the boxes' screen.
6. **One Pokémon lives in four places**: the species list, the record, the OT names and the nicknames, all moved together.
   Gen 2's Mail is a fifth, by party slot (`sPartyMail`), so a Pokémon holding Mail stays put.

## What differs from the GBA editor

| | Gen 1 | Gen 2 |
|---|---|---|
| Nature, ability | none: the rows go | none: the rows go |
| IVs | DVs 0-15: Attack, Defense, Speed, Special; HP follows from their low bits | the same |
| EVs | stat experience, 0-65535 each, no total | the same |
| Gender, shiny | none | from the DVs: the switch picks the nearest DVs that give it |
| Friendship, Pokérus, eggs | none | yes; an egg isn't edited |
| Held item | none (the catch rate byte is left alone) | yes, through the bag; Mail stays |
| Bag | one list of 20 | Items, Balls, Key Items, TMs / HMs |
| Box names | none | yes |
| Pokédex | 151, seen and owned | 251, seen and caught |

- Changing a DV can change a Gen 2 Pokémon's gender, shine or its letter (the species with 26). The page shows that before
  it's kept, and the letter never changes.
- `SaveMon.nature`, `abilityNum`, the 31 / 255 / 510 limits and 30 slots a box are written into the shared screens
  (`SaveMonPage.kt`, `Gen3StatLimits`). The model needs to say what a game has: `hasNature`, `hasAbility`, `ivMax`, `evMax`,
  `evTotal`, `boxSlots`, `packedBoxes`. The stat labels and the stats' formula too.
- Yellow's own Pikachu stays where it is: no box, no trade, no release (`Gen1BoxSwap` refuses it already).

## Trades

`TradeSide.rules` picks by editor type with Gen 3 as the `else`, so a Game Boy editor needs its own branch first.

| Between | Rule |
|---|---|
| Red, Blue, Yellow | anything; the four trade evolutions happen on arrival |
| Gold, Silver, Crystal | anything but Mail; item evolutions use the item up, an Everstone stops one |
| Gen 1 and Gen 2 | the Time Capsule: only the first 151, only Gen 1's moves, no Mail, no egg |
| Game Boy and GBA / DS | refused, with the reason |

The Time Capsule changes the record: Gen 1's catch rate byte becomes a held item by the game's own table, friendship starts
at its base, the species' number changes (Gen 1 has its own order). Its exact steps come from pokecrystal's
`engine/link/time_capsule.asm` and `link.asm`, both ways, compared with a real trade between two emulated carts.

MISSING then works across the two generations, and TRADE AND BACK comes from the same rules.

## Phases

Each ends with something that can be checked alone. Sizes are relative.

| | What | Size |
|---|---|---|
| **1** | **Read and write, no screen.** `Gen1SaveFile` / `Gen2SaveFile` (parse, mismatch, build), writable records, `Gen1GameData` / `Gen2GameData` from the player's cart. English retail | L |
| **2** | **The editor on Android.** Model changes above, the three pages, icons read from the ROM file. Behind `FeatureFlags.gbSaves`, off | L |
| **3** | **Trades, MISSING, COLLECTION, TRADE AND BACK**, the Time Capsule last | M |
| **4** | **Finish and turn it on**: the European carts, a device try, manual, translations, NEW tag, `support/`, then the flag | M |
| **5** | **iPhone and iPad**: shared code, so mostly `IosSaveFiles.kt` and a run there | S |
| **6** | **Computers, Switch, 3DS, Vita**: the same in C (`3ds/core/pd_save_gb.c`), its list and pages | L |
| **7** | **Hacks**, one at a time, each its own layout | M each |

Phases 1 to 4 are the first release. 5 can ride with it if it's ready.

**Hacks, in this order.** The main checksum sits in retail's place in our saves of Yellow Legacy, Brown, Crystal Legacy,
Crystal Clear, Ambrosia and Prism, which says nothing about their bags and boxes yet. Yellow Legacy first (a player tried it),
then Crystal Legacy: both have public source. Shin Pokémon's box checksums don't match retail's, and Polished Crystal's main
one wasn't found at all, so those two are the most work. Until a hack is mapped it's refused by SHA-1, never read as retail.

## Checks before it ships

- Every retail save here: read, build with no edit, and only the parts the plan names may differ.
- One edit of each kind, booted in `mgba_dump`, shown by the game, **saved in the game on top**, read back.
- A deposit in box 1, a stored box in each bank and a box never set up, then a CHANGE BOX in the game.
- Gen 2 with the main copy broken on purpose: the game loads the second one with the edit in it.
- A trade each way between each pair; the Time Capsule against the game's own result, byte for byte.
- `FeatureFlags.gbSaves` off: no Game Boy game in any list. Cloud trades refuse one either way.

## Risks

- **Tables that follow the running game.** `GbTmMoves`, `lookupMove` and parts of the readers go by `activeGame`. The editor
  opens saves with no game running, two at a time in a trade, so its data must hang on the opened cart.
- **Sources.** Only pret/pokered is checked out in `$DECOMPS` now; pokeyellow, pokegold and pokecrystal need cloning and
  building again (rgbds in Docker) for the labels.
- **Icons.** The Game Boy art is rebuilt when a game runs. The lists need it from the ROM file, as the DS's do. Gen 1's party
  icons are shared by whole groups, so its rows may read better with the front pictures.

## Found on the way

`support/features.toml` says the four tools work on the ROM hacks on computers, Switch, 3DS and Vita. The code there takes
retail carts only (`editable`, `lib_dsed_editable`: `!g->hack`), so the What works page is wrong. It wants fixing on its own,
before Game Boy answers are added beside it.

## For the owner to decide

1. **The Time Capsule's own condition.** Gen 2 opens it the day after BILL is met. Proposed: keep it, as the Sevii Islands
   rule is kept in Gen 3, with the reason shown.
2. **Yellow's Pikachu.** Proposed: it never leaves. The games do let it be traded, so allowing that alone is possible.
3. **Phase 5 in the first release or after it.** Proposed: with it only if nothing waits for it.
