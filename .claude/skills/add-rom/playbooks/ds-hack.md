# Playbook: ds-hack (a DS hack)

Templates:
- **Origin HeartGold** (an hg-engine rebuild over the Japanese HeartGold, IPKJ rev 0: its own tables and battle engine);
- **Renegade Platinum** (retail Platinum USA rev 1 edited in place: its own types, moves, chart, TMs, icons and wild rates
  read from the cart, on Platinum's companion).

Read both docs/notes/games-ds.md / DEVELOPMENT.md sections and `RenegadePlatinum.kt` / `OriginHeartGold`'s code first.

## Steps

1. **Today's behaviour**: a hack that keeps retail's header (identify says so) is already read as that retail game. Run it
   headless (nds_dump) and see what's right and what's wrong before changing anything. That tells you how far it is from
   retail.
2. **Tell it apart by a code word, not the header** (`OriginHeartGold.matches`, `RenegadePlatinum.matches`): a word at an
   offset only the hack has. Do it in the app, native (`pk_nds_field.cpp` / `pk_nds_call.cpp`) and the website (compat.json's
   `dsHacks`: offset + word). The SHA-1 constant (`V<ver>_SHA1`) gives the library title.
3. **Tables from the cart, never bundled**: species, moves, types, chart, icons, DEX pages, wild rates (`NdsArt.readOrigin`
   / `readRenegade`). Run it as the base `GameKind` with a flag (`originHeartGold`, `renegadePlatinum` in ActiveTables)
   unless it needs its own rules.
4. **What it changed underneath**: hg-engine's battle engine (Origin: `Gen4ManagedBattle`, no battle buttons); in-place
   edits keep retail's addresses (Renegade). Check the field reads (`pk_nds_field.cpp`), PC / FLY (`pk_nds_call.cpp`), WILD
   (its own rates, put back from the cart), EXPAND (`widecheck` counts against the base cart's).
5. **Save**: the base game's save may load (Renegade on Platinum's?). Otherwise play a new game headless (Platinum's intro
   wants a *touch* at each yes / no).
6. **Fixtures**: `<hack>`, `_battle`, `_trainer` via nds_dump.
7. **Books**: README row and the DS line naming the hacks, the manual, ROM_FEATURES, DEVELOPMENT.md's section. The manual
   can't name real Pokémon, so name the hack only.

A hack that grew a table into an overlay moves that overlay's load address: the overlay table's entry for it (header
0x50's table, 32 bytes an entry, RAM address at +4) is a good code word (Blaze Black 2 / Volt White 2 Redux: overlay 167,
its chart at the start). Gen 5 move records keep the category as 0 status / 1 physical / 2 special (Gen 4: physical,
special, status), and Gen 5's ARM9 may come unpacked in a hack (compare raw against retail's unpacked one). Patches made
on a "dirty" dump may want a byte the No-Intro `[b]` dump doesn't have: `xdelta3 printdelta` shows the failing window's
copies, and a window's adler32 tells a guessed byte right.

Several builds of one hack (RNGPLAT's "Classic Version" beside the normal one): try the first build's code word and tables
on the second before anything else. They're often one config with two SHA-1s.

**A `[b]` Black 2 / White 2 dump without its DSi part** (everything past the header's NTR ROM size reads 0xFF; Boundless
Black 2, 2026-11-28): a patch made on the clean dump copies a few short strings out of the DSi binaries, so some windows
fail. The DSi ARM7 binary (`arm7i`, 0x470F8 bytes) is the same file in Black / White and Black 2 / White 2: a clean
Black 1 dump's, put at the Black 2 header's `arm7i` offset, made every window but one come out right, each proven by its
Adler-32 (the last few bytes, from `arm9i`, were found among the same binary's strings by checksum). The window left over
covers only the DSi area itself (RSA signature, `arm9i`), where no file, ARM9 or ARM7 of the game sits: check that against
the result's FAT before trusting it. The other languages' `[b]` Black 2 / White 2 dumps on this machine hold a repeated
4 KB block there, not the binaries. The app's own patcher stays strict: it refuses such a dump.

**A hack with a game code of its own** (Boundless Black 2: `IMWE`, title still `POKEMON B2`): melonDS looks the save type up
by game code, and `IMWE` is another game's entry there (a 1 MB save, Black 2's is 512 KB). **Leave it alone**: the hack's
save is bigger than Black 2's and it relies on that entry. Forced to Black 2's 512 KB, the game wrote a save it then
called corrupted at the next boot (tried and taken back, 2026-11-28); a retail Black 2 save is erased as corrupted either
way, so the hack needs a new game.

**A new Boundless Black 2 build**: start with `python3 scripts/boundless_kit.py ROM.nds --version vX --play "<v1.0's save>"`
(`--check ROM.nds` prints every value): it finds the tables and plays the build headless. All found = a row in
`BoundlessBlack2.BUILDS` with those numbers, its size and offset in `pk_nds_boundless_black2`, fixtures, and (for players on
1.7.1) `--add kits/official/boundless-black2`; the 1.7.2 app already reads it by itself meanwhile (`BoundlessFinder`).
Something not found = map that one by hand, as below, and teach it to both searches.

**Boundless Black 2 v1.0** (2026-11-29, supported: `BoundlessBlack2`): the template for a DS hack that hooks retail's
ARM9 into added code. What worked, in order:
1. The right base dump first. The ROM built from the completed `[b]` dump crashed as the first battle's menu came up
   (ARM9 data abort at 0x021B5DB8, three stubs in battle overlay 167); the clean dump the hack names (CRC32 D4427FD1)
   built a game that plays. Don't debug a crash on a dump the patch wasn't made for.
2. Compare every file with retail's (FAT walk) and the unpacked ARM9 word by word: the overlays' sizes and RAM addresses
   unchanged meant retail's statics hold, and Black 2's reader and native table read a new game at once.
3. Bigger tables live in the added code. Each hooked function says where: `bx pc` + an ARM `b`, or `ldr r3, [pc]; bx r3`,
   lands on a trampoline (`ldr r12, [pc]; bx r12; address`) into the added code; find its load address by searching a RAM
   dump for its bytes, then disassemble (`llvm-objcopy -I binary -O elf32-littlearm`, `llvm-objdump -d
   --triple=thumbv5te --adjust-vma=`). An unhooked retail table (its bytes unchanged) is still used for retail's ids.
4. Prove a table by drawing from it: the added species' icons were other species' until the icon number rule (species
   + 41) came out of the hooked function.
5. Its own game code is on no per-cart feature list: turn a feature on only after trying it headless.
6. A hack's first save can take a minute of game time (about 1,900 frames here): wait for "Saving..." to end before
   reading the save file, or the next boot starts a new game and looks like a save-type problem.
