# Game kits: support for a game from a file a player adds

Status: built on `feature/game-kits` (2026-11-27), behind `FeatureFlags.gameKits`: see "Built" for what is and isn't. Ships in 1.7.0 behind a flag (`FeatureFlags.gameKits`, marker `game-kits`).

## What it is

A **game kit** is a file that teaches PokeDaisy a game it doesn't support yet (a new hack, a new build of one, a
language cart), without an app release. Anyone can make one. A player adds it, and that game then gets the companion
and whatever features the kit maps, just as a built-in game would.

A kit holds **facts about a ROM and no content**: where things sit in the game's memory and ROM, which of the app's
built-in readers to use, and the CRCs that prove it fits. Names, sprites, maps and every other piece of the game's
art and text are still read from the player's own ROM. That is the same rule the app follows for its own games
(`RomArt`, `RomItemText`).

## The name

The format's name, its file extension and the UI must avoid every Nintendo / Game Freak / Pokemon mark ("Poke",
"Dex", "Pokemon", "Nintendo", "Game Boy", "GBA").

- **Recommended: GAME KIT**, file `*.pdkit` ("PokeDaisy kit"). It's plain, it says what the file does, and it
  belongs to the app's own name.
- Other options: **PETAL** (`.petal`, fits the daisy brand but says nothing about what it does), **SUPPORT PACK**
  (`.pdpack`, easy to mix up with theme packs), **GAME MAP** (clashes with the MAP tab).

In the UI: Settings > LIBRARY > GAME KITS, the library's + menu > ADD A GAME KIT, the tag KIT on a game, and "Kit:
<kit name> by <author>" in a game's INFO.

## What a kit can carry (v1)

Each part is optional. A part a kit leaves out stays off for that game, as it does for a partly supported game today.

1. **Which game.** It matches by SHA-1 (`romHash`, the masked hash the Poller uses) and/or the file's CRC32, plus
   the size and the header's game code. It also gives a title, an optional version, the kit's own name, its author
   and the kit's own version. The base engine is one of `firered` or `emerald`, which becomes the `GameKind` and
   `fireRedEngine`.
2. **The config**: any `NativeConfig` field, written like `gamedata/gen3/*.toml` with
   `base = 'firered_rev0' | 'emerald' | 'unbound' | ...` (any built-in config's key but a blocked game's). The
   schema is `gamedata/schema/gen3_config.toml`. Authors can copy a `[config.*]` table from the repo and edit it.
3. **The records**, through their sub-tables (`gen3_pokedex.toml`, `gen3_guide.toml`, `gen3_card.toml` (layout
   only), `gen3_field_items.toml`, `gen3_fly.toml`, `gen3_flight.toml`, `gen3_tm.toml`, `gen3_dexflags.toml`, ...):
   the DEX, GUIDE's live pages (HERE, NEXT BOSS: a boss list by trainer id + done flag), FLY, PC, bag USE, trade
   evolutions.
4. **Names**: table addresses, strides and the charset for species, moves, items, abilities, map sections and
   types (what the generators read today, read at run time instead). Never the names themselves, except type names
   and a few labels (the bag pocket words), capped at a few short strings.
5. **Graphics from the ROM**: `RomBlob`-style entries (address or fingerprint, size, compression: LZ77 / smol /
   none) for the party slot art, the backdrop, region map tiles / tilemap / palette and the map heads, plus a
   `RegionLayout` (section rects, cursor grid). Then `RomArt` builds them into `rom-art/kit-<sha>/` like its own.
   Colours for the drawn pieces (`PartyPalette`, `BagPalette`, `MapLabelStyle`, the party menu's grid or list) are
   given as hex numbers.
6. **Optional own pictures**: up to 8 PNGs the kit maker drew (a backdrop, a map head). They pass `LookLimits`'
   checks with smaller caps (256 KB each, 512x512 at most). In the UI they're "drawn by the kit's author".
7. **Native rows**: EXPAND / field reads (a `PkWideRom` row: today's `pk_wide_add_derived`, from a base CRC plus
   the kit's addresses), the WILD ENCOUNTERS switch, battle cursors and `SwitchAddrs`, `M4aSongs`' table for
   STEADY music, FREE FLIGHT's addresses.
8. **Feature switches**: the QoL features find their sites by code already (`WildEncounters.find`,
   `ReusableTms.find`, `InstantText`, `HmFree`, `ExpShare.getexp`, `LevelCap`, `QuietPatches`, ...). A kit can turn
   one off for its game, or give the address where the finder misses it. An address only counts if the kit also
   gives the CRC32 of the code there (see "Safety"). The feature's own patch is applied, never bytes from the kit.

**Left out of v1:** new engines (other struct shapes need code: Quetzal's bit-stream bag, packed records). A kit
can only pick one of the readers the app already has, by name (`PartyMonLayout`, `BattleMonLayout`, `PcStorageLayout`,
bag layouts, `EvoScheme`). Also left out: DS and Game Boy games (a later version could add DS language-port rows in
`gamedata/nds/ports.toml`'s shape), hand-written GUIDE text, the trainer card's drawing, PLAYER LOOK sheets, raw ROM
patches, the save editor, cloud trades and co-op. A game played through a kit is refused by co-op, cloud trades and
Pal Park, as any game they don't know is today.

## Safety: a kit can't harm the device or the player

**A kit is data, never code.** It is one TOML file, plus PNGs, in a zip. Nothing in it runs on the device. There are
no scripts, no expressions, no plugins or native libraries, and no URLs the app opens or fetches.

1. **Strict parsing** (`companion/kits/KitParser.kt`, commonMain, so the 3DS / Linux ports can come later):
   - It reads only the TOML subset `gamedata/` uses (tables, keys, ints in hex and decimal, strings, bools, arrays),
     with its own small parser and no library.
   - A key that isn't in the schema refuses the kit and names the key.
   - Sizes are capped: the zip ≤ 2 MB, ≤ 16 entries, ≤ 4 MB unpacked, the TOML ≤ 256 KB, strings ≤ 64 chars (printable,
     no control or bidi characters), lists ≤ 4096 items.
   - It unzips like `ThemePackFiles.unzip`: names flat, an allowed list of names, no duplicates.
   - The parser generates its field table from `gamedata/schema/*.toml`: `gen_gamedata.py` writes
     `KitFieldsGen.kt`. That way the kit format and the built-in configs can never drift apart.
2. **Every number is range-checked** against what it names:
   - RAM addresses must sit inside EWRAM `0x02000000-0x0203FFFF` or IWRAM `0x03000000-0x03007FFF`.
   - ROM addresses must sit inside the loaded ROM's size.
   - Strides, counts and offsets must be inside the schema's own min and max values (new `min` / `max` keys there).
   - The check runs in Kotlin when the kit is added, and again in C at the JNI boundary (`pk_wide_add_derived` and
     every new setter), because the C side mustn't trust its caller.
3. **The C readers.** The native code reads only through mGBA's bus and the app's bounds-checked readers. Before the
   flag goes, audit `pk_wide.c`, `pk_field`, `pk_flight.c` and `pk_cheats.c` for any pointer arithmetic on a row's
   values. Also fuzz them headless: `mgba_dump` with random rows, ASan build, so a bad row can't crash or read
   outside a buffer. `pk_wide.c`'s fault guard (`lastFault`) stays as the last line.
4. **Proof before a feature runs.**
   - A feature that calls the game's code (FLY, PC, USE, the battle switch) needs the CRC32 of each function's first
     bytes, like `FieldItems`' checked functions. A wrong-build kit then turns into "not available", never a call
     into garbage.
   - Reads are checked by BestEffort's own tests (`RomNames`, `RomNameTables`, `Fit`): do the species names hold at
     their ids? Does the party read? A part that fails is switched off. INFO shows what holds and what doesn't, as
     PICK A GAME does.
5. **The guest stays a guest.** Whatever a kit makes the emulated game do stays inside mGBA, like any ROM. Saves keep
   their own rules: `SaveBackups` before every start, `pkStateMatchesSave`, and no kit field writes a save file.
   Game-RAM writes go only through the features' own guarded paths. Achievements pause for a kit game the way they
   do for cheats (a kit can move what the app reads, and RA mustn't count it).
6. **A crash turns the kit off.**
   - Before a kit's game starts, a marker `kits/<id>.starting` is written. It's removed after 30 s of play.
   - If the next launch finds the marker, that kit is set aside: "This kit stopped the game last time: TURN IT
     OFF / KEEP IT".
   - Any exception from a kit's data turns that kit off and shows the reason.
   - Crash reports carry a "kit game" flag and the kit's id, never its contents.
7. **No way in from the network.**
   - Kits come in only through the file picker, or by opening a `.pdkit` with the app (`LaunchActivity`'s rules: a
     size cap, never the app's own files).
   - There's no catalog of players' kits, no download of them, no QR or link import. The only downloads are our own
     signed kits ("Official kits", "Kit downloads").
   - Kits stay in the app's private `files/kits/`, are left out of the SETTINGS FILE and cloud sync, and only the
     player can delete them.

## Legal: the player's responsibility, not ours

- **We don't host or list other people's kits.** Only our own signed ones (see "Official kits"). No catalog of
  players' kits in the app or on the site, and no links to kit sites. Players share
  them however they like. This keeps the app a loader, like an emulator that opens files. (The site's legal page
  gets a paragraph saying so.)
- **One notice on the first import**, in plain words, accepted once:
  - Game kits are made by other people.
  - PokeDaisy doesn't make, check, host or support them, and isn't responsible for what they do or contain.
  - Add only kits you trust and have the right to use.
  - A game played with a kit isn't a supported game, so bug reports about it go to the kit's author.

  The notice comes with I UNDERSTAND / CANCEL, and its wording goes into `docs/manual/legal.md`.
- **What can't go in a kit is enforced, not just written down:**
  - A kit can't hold ROM data. The size caps leave no room for it, a blob larger than 64 KB is refused, and so is
    any file with a GBA / DS / GB cart header (the logo bytes at 0x04 / 0xC0 / 0x104).
  - The only pictures it can hold are small PNGs.
  - The game's art still comes from the player's own ROM, so a kit never needs to carry any.
- **Its names stay marked as the author's.** The title and kit name are shown as the author wrote them, only on
  the device, under the author's name, never under PokeDaisy's.
- **Support.** The feedback form and ASK FOR SUPPORT say "played with a kit" and send the kit's id.
- **No outreach.** We don't make or publish kits for ROM hacks ourselves (CLAUDE.md's outreach rule; it would be
  support under another name). The repo's own configs stay how we support a game.

## Official kits (signed by us)

We publish our own kits between releases, and the app marks them OFFICIAL. Nobody else can make a kit that shows as
official. That's done with a **digital signature**, not encryption: an official kit stays readable (it's facts,
like `gamedata/`), but only our private key can sign one, and any change to a signed file breaks the signature.

- **The key.** An Ed25519 key pair. The private key is made once, offline, and kept off the repo and off CI, in
  `~/.config/pokedaisy/kit-signing/` with an encrypted backup. The app carries two public keys, the one in use and a
  spare. If the key ever leaks, a release drops it and moves to the spare.
- **Signing.** `scripts/sign_kit.py <kit dir>` does three things:
  - It writes `manifest.toml` into the zip: the kit's id, its version, the lowest app version it needs, the format
    version, and the SHA-256 of every other file in the zip.
  - It signs the manifest's bytes into `signature`.
  - The id and version are inside the signed part, so an old official kit can't be passed off as the newest one.
- **Checking.** When a kit is added, the app takes three steps:
  - It checks `signature` against its public keys (Bouncy Castle's `Ed25519Signer`; the app already ships Bouncy
    Castle for co-op's X25519), and every file's hash against the manifest.
  - Valid means OFFICIAL. "Official" is never a field a kit can set: it comes from the signature alone.
  - A kit whose signature fails, or whose files were edited, is refused ("The kit was changed after it was signed").
    Ids starting with `official.` are kept for signed kits, so a player's kit can't take one.
- **What an official kit may do beyond a player's.**
  - It skips the first-import notice.
  - It shows as OFFICIAL in the library and INFO, and bug reports for its game are ours.
  - It still goes through the same parser, caps and checks. A signature proves we made the kit, not that the kit is
    safe.
- **Delivery.** The library check that looks for updates also fetches `pokedaisy.com/api/kits/v1/index.json`.
  - The index file is signed too. It lists each official kit: id, version, file, size, SHA-256, the lowest app
    version, and the games it matches (SHA-1s).
  - The app downloads only the kits for games in the player's library, verifies them, and keeps them in
    `files/kits/official/`.
  - The index also carries a **revoked** list: a kit that turned out wrong is taken off every device on the next
    check, without waiting for a release.
  - Players can also add an official `.pdkit` by hand (offline, from Discord). It's still checked the same way.
  - A setting, OFFICIAL KITS: AUTO / OFF, lets a player turn the downloads off.
- **Publishing.** Official kits go up on their own path, apart from the website's release-only deploy. Their files
  and index sit under `website/public/api/kits/` (or a bucket path of their own), uploaded by
  `scripts/publish_kits.py`, which signs, builds the index and uploads. Only the owner can run it, since only they
  hold the key.
  - The site lists a game with an official kit (the user's call, 2026-11-27): the APK runs it once the kit is in,
    so the site's rule holds. Its row says "with an official kit".
- **Lifecycle.** A kit naming the exact ROM wins over the app's own support for it (since 1.7.1, the user's call: below,
  "Kits for supported games"); a game code alone never takes over. When a release adds the game, the
  official kit gets a `retiredIn` version in the index, and the app drops the kit on that version. Official beats a
  player's kit by default; a player can still pick their own in PLAYS AS.
- **Rules official kits keep.** An official kit is our support, under our own rules. It never matches a blocked game:
  the app refuses an official kit whose hashes are on `BlockedGames`, and the signing script refuses to sign one. It
  follows the outreach rule too: we publish kits where we'd ship a config anyway, and never pitch them to a hack's
  team. The "not our responsibility" notice covers only kits that aren't signed.

## Blocked games (your call: a kit overrides the list)

The block holds our **built-in** support back from a game whose developer asked. A kit brings its own, so:

- A kit may match a game on `BlockedGames.ALL`. That game then plays with the kit, and the library tag reads KIT.
- **The kit can't borrow the blocked game's own built-in config.** `blocked = true` on a config in `gamedata/`
  (Ghost Grey's) keeps it, every config built on it and every value only they use out of what a kit can name: they
  aren't in `kitBaseConfig` or KitConfigsGen.kt at all, and the generator fails if a name of theirs gets in. Otherwise a three-line kit
  would just switch our own Ghost Grey support back on, and the block would mean nothing on our side.
- The first time a blocked game starts with a kit, the block's reason and link are shown once ("The developer asked
  PokeDaisy not to support this game. You're using a kit from <author>."), with PLAY WITH THE KIT / CANCEL.
- Built: only the companion reads it through the kit. The activity's `romBlocked` stays set, so EXPAND, the field reads,
  FLY and the game-option patches stay off: they go by the app's own tables for that CRC, which is the support the block
  holds back. The support code for Ghost Grey stays as it is.

My worry here: Ghost Grey's developer may see a kit that turns everything back on as us working around their
request. The rule above (nothing of ours is used, and the player is told) is what makes "a kit's support, not
ours" true. Keep it.

## Making a kit

- **EXPORT AS A KIT.** Every built-in hack config can be written out as a kit by a debug-only tool
  (`scripts/export_kit.py <config>`). It gives authors working examples, and gives us a test: every exported kit has
  to load back into the exact same `NativeConfig` and records. That test is `KitRoundTripTest`, run over every config
  in `gamedata/` except the blocked ones.
- **`scripts/kit_check.py <kit> <rom>`** checks a kit on the desktop: the same parser rules, the CRCs against the ROM,
  and the name tables found.
- **The in-app KIT CHECK** (the game's INFO) runs BestEffort's checks live and lists each part as WORKS / OFF and why.
- **The format guide** goes in `docs/manual/game-kits.md`: the fields, with examples taken from the add-rom
  skill's methods (literal pools, `nm` on an expansion build, headless dumps), in the manual's plain voice. It moves
  to `docs/manual/` when the flag goes.

## Where it plugs in

- `Poller.detect` asks `GameKits.match(sha1, crc, code, size)` first, before the blocked check, the hash tables and
  BEST EFFORT. A match sets `kind`, `fireRedEngine`, `nativeCfg` (built from the kit), the overlays (`HackText`
  from the ROM's tables) and `ramVerified` only where the kit's CRC proofs hold.
- `CompanionSupport.verdict` adds `KIT`, which the library caches as `K`. The NOT SUPPORTED tag turns into KIT.
- `WideScreen` sends the kit's row through `pkWideAddDerived`. It's one at a time today, which is enough while one
  game runs.
- `RomArt` scans a kit's blobs as one more fingerprint set, under `rom-art/kit-<sha>/`.
- `ActiveTables` gets a `kitText` overlay beside `fireRedHack` / `emeraldHack`.
- `GameTitles`: the kit's title is used where no RENAME is set.
- UI: Settings > LIBRARY > GAME KITS (list, ADD, TURN OFF, DELETE, INFO). It gets a NEW tag `GAME_KITS`, keywords in
  `FLAGGED_SETTING_KEYWORDS`, and eight translations. The library's + menu gets ADD A GAME KIT. There's a KIT tag
  (a `GameTag`) and an INFO section. On the companion, SETTINGS > GAME > PLAYS AS shows "kit: <name>".

## Phases

1. **Format + parser + round trip.** `KitParser`, `KitFieldsGen.kt` from the schemas, the `min` / `max` keys in the
   schemas, `export_kit.py`, `KitRoundTripTest`, and a test set of bad kits (too big, unknown keys, addresses out of
   range, zip slips, a ROM inside) that must all be refused with a reason.
2. **Match + companion.** Matching in `detect()`, the config built from the kit, the name tables and the BestEffort
   checks, the library's KIT tag, INFO, the import screen with its notice, and the blocked-game rule. After this phase
   a kit gives PARTY / BAG / BATTLE / DEX / MAP.
3. **Art.** `RomArt` from a kit's blobs, palettes and layouts, the region map, and the kit's own PNGs.
4. **Native.** EXPAND / field rows, the wild switch, cursors, the switch, STEADY music and FREE FLIGHT, with the C
   bounds checks and the fuzz run done before any of it ships.
5. **Features.** The finders' overrides with CRC proofs, FLY / PC / USE, GUIDE's live pages and LEVEL CAP's boss
   list.
6. **Official kits.**
   - The key pair, `sign_kit.py` and the check (signature, manifest hashes, `official.` ids, a version that only goes
     up).
   - The signed index with revocations and retirement, the download in the library's update check, and
     `publish_kits.py`.
   - Tests: an edited official kit loads as a player's, an old version is refused, a revoked kit is removed, and an
     official kit for a blocked game is refused.
7. **Ship behind the flag in 1.7.0**: the manual draft, the legal page's paragraph, a NEW tag. The flag turns off
   matching, the UI and imports. Kits already added are kept but not read.

Later: the 3DS / Linux companion (the same parser in C or a pre-converted binary form), DS language carts, packed
record shapes as new named readers, and raw ROM patches (inside the emulator, with RA paused).

## Decided (2026-11-27)

1. The name: GAME KIT, `.pdkit`.
2. Kits may hold small PNGs of their author's own.
3. The blocked-game rule above.
4. Official kits are hosted on pokedaisy.com (`/api/kits/v1/`), and the site's game list shows games that have one.

## Built (2026-11-27, `feature/game-kits`)

- **Format and reader** (phase 1): `scripts/gen_gamedata.py` writes `KitConfigsGen.kt` (a builder per schema a config
  spells out, the values each field may name, `kitBaseConfig` / `KIT_BASE_KEYS` in `NativeConfigsGen.kt`);
  `companion/kits/`: `KitToml` + `KitLimits`, `GameKit` (`GameKits.read`, `KitPackage`, `KitKeys`), `Ed25519`, `KitWide`,
  `GameKitRegistry`, `OfficialKitIndex`; `data/KitNode.kt` (the builders' accessors, `KitValueRules`).
- **In the app** (phase 2): `GameKitFiles` (files/kits, unzip caps, the crash marker), `GameKitsPage` (Settings >
  LIBRARY > GAME KITS), the library's ADD A GAME KIT and KIT / OFFICIAL KIT tags (`RomFolder`'s "K" / "O"), INFO's line,
  the companion's GAME KIT row, the blocked game's notice and the "stopped its game" question (`LibraryActivity`),
  Poller's `useKit`, `TrGameKits.kt`, NEW tag `GAME_KITS`, manual `docs/manual/game-kits.md`.
- **Pictures** (phase 3, smaller than planned): a kit's PNG named after a RomArt path (`/` as `-`) replaces that art while
  its game runs (`GameArt`). Kits don't carry RomBlob addresses: the art RomArt and RomRegionMap find by fingerprint and
  by code in the player's ROM already reaches a hack that kept or repointed it.
- **EXPAND** (phase 4): a kit's `[wide]` moves a built-in row's addresses only (`KitWide`, checked against pk_wide.h);
  `WideScreen.kitRow` sets it through `pk_wide_add_derived` from `pk_wide_row` (new). pk_wide.c reads through `mem()`,
  bounds-checked, so a wrong address reads nothing.
- **Features** (phase 5, by what's already there): a kit's config can name the app's field-item / FLY / card records,
  which check the game's code by CRC before anything runs; one-press battle picks stay off (`ramVerified` false).
- **Official kits** (phase 6): `scripts/sign_kit.py`, `scripts/publish_kits.py` (kits/official/ -> R2
  `pokedaisy-downloads/kits/v1/`, served at `https://dl.pokedaisy.com/kits/v1/`), `OfficialKitSync` (every 6 hours while
  OFFICIAL KITS is AUTO; every listed kit, the revoked / retired ones dropped).
- **Opening a .pdkit** (2026-11-27): the library's VIEW filter takes `*.pdkit` (and a zip with a kit.toml opened with
  the app); `LibraryActivity.openKit` hands its copy to GAME KITS, which reads it and asks ADD THIS KIT? (name, author,
  game, and the one-time notice) before keeping it. The file picker's kit is asked about the same way.
- **For kit authors** (2026-11-27): `docs/game-kits/README.md` (the guide), `scripts/kit_check.py` (the app's checks on a
  computer, `--hash` for a ROM's `[game]` lines), `scripts/kit_draft.py` (a hack edited in place: its moved ROM tables
  found through the code's pointers, checked on Odyssey against its real config), and a Claude Code skill,
  `docs/game-kits/make-game-kit/SKILL.md`.
- **Builds and names** (2026-11-27): `[build.<name>]` tables (each matched by its own hashes, its
  `[build.<name>.config]` built on the kit's with `KitNode(inherit = true)`: a record table without a base starts from the
  inherited record; `GameKit.matchable()`, `GameKitRegistry` matches builds), and `[names]` (`KitNames`, read by
  `KitText` into a `HackText` the Poller lays over the base game's: species / move / item names, base stats' types and
  growth, move power and type, the type chart). `kit_check.py` checks both (`--official` for ours).
- **The first official kit** (2026-11-27): Hyper Emerald, Lost Artifacts v5.7 bugfix 2 and EN+QoL
  (`kits/official/hyper-emerald/`): drafted by `kit_draft.py`, its names tables found the same way, checked on a new
  game played headless (`hyper_emerald` fixture, `HyperEmeraldKitTest`). Staged by `publish_kits.py` into
  `build/kits/v1/`, not uploaded. EXPAND isn't in the kit: an in-place hack of retail gets it from `RetailEngine`'s
  proof when that holds (not checked for this game). Version 2 (2026-12-02) adds EN+QoL v2.0 (`[build.en-qol-2]`, Nn-Exe's
  .hpatch over bugfix 2): bugfix 2's RAM word for word (every RAM pool word paired through the code before it), most ROM
  tables moved and 1,326 species, each table found where bugfix 2's code sites now point; its names read from its ROM in
  `HyperEmeraldKitTest` (no save of its own was made). Not yet published: `publish_kits.py` is the owner's. Version 3
  (2026-12-13) adds the first 5.7 release (`[build.original]`, before its bugfixes): bugfix 2 less 318 bytes of trainer and
  learnset move lists, every table where bugfix 2 has it and every RAM word in its code bugfix 2's; its names read from its
  ROM in `HyperEmeraldKitTest`. Signing and upload are the owner's step.
- **Feature switches** (2026-11-28): `[features]` (`KitFeatures`: `off`, and places `{ at, crc32 }` per feature,
  `[build.<name>.features]` too). `KitFeatureFinds` runs each finder the kit's way: off finds nothing, a place is checked
  by its CRC32 (32 bytes) and then by the finder's own shape there (`WildEncounters.findAt`, `InstantText.findAt`,
  `ReusableTms.findAt`, `HmFree.locateAt`, `ExpShare` / `LevelCap.find(at)`, `QuietPatches.findAt`,
  `PokemonCenter.findAt`), never searched elsewhere. `GameOptions.start(kit)` gets the kit's from the activity, only for
  a game the kit reads (since 1.7.1 also one the app supports, when a kit names it; a blocked game keeps them off). `kit_check.py` checks the table
  and the CRCs (`--place` prints one). `KitFeaturesTest` (retail Emerald / FireRed / Ruby: each place gives what the
  search does). Hyper Emerald needs none: the search finds the rest, and its own EXP code and reusable TMs are its own.
- **DS kits** (2026-11-28): `engine` heartgold / platinum / black / black2, `revision`, `crc32` (no SHA-1: a DS cart
  isn't hashed as it starts) and `[ds]`, a gamedata/nds/ports.toml row's words (`KitDs`, checked against
  `NDS_PORT_BASES`, which gen_nds_ports.py now writes; builds with their own `[build.<name>.ds]`). A cart the app reads
  is refused. The activity hands the row to the native side before the core starts (`MgbaCore.pkNdsKitPort` ->
  `pk_nds_set_kit_port` -> `pk_nds_field_set_kit`, BananaDS's copy too) and sets `DsPorts.kit`, which `DsPorts.of` /
  `byCode` / `codes` / `all` find after the built-in ports; Poller's detectDs reads it as that port. Native:
  `pk_nds_field.cpp`'s port builders (`game4` / `game4p` / `game5`, `touch4` / `touch4p` / `touch5`) and
  `pk_nds_call.cpp`'s (`fns4` / `fns4p` / `fns5`) make the kit's row's tables as a port's, callSet 100 / 300 / 200 +
  `PK_NDS_KIT_PORT` (90). `DsKitTest` (every base: a ports.toml row as a kit is that port), pk_nds_field_test's
  `testKitPortIsItsBasesPort`. Not checked on a cart yet: there's no DS cart in the app's reach that has no row of its
  own. What a DS kit can't fix: a language whose text banks NdsArt doesn't know (its names come out wrong).
- **Tests**: `GameKitTest` (every built-in config read back as a kit, bad kits, signatures, RFC 8032), `OfficialKitIndexTest`,
  `KitWideTest`, app `GameKitFilesTest`; ui-preview `settings-game-kits*`.

- **Kit downloads** (2026-12-06): the official kits shown where players look for them.
  - **The catalog.** `scripts/kits_catalog.py` writes what each kit is (title, author, platform, builds with their
    version names and hashes, the parts it maps past PARTY / BAG / BATTLE, `minApp`, `retiredIn`): into
    `website/src/data/kits.json` (the site's list at build time, `make gen-check` fails while it's stale), and through
    `publish_kits.py` as `catalog.json` beside the signed index on dl.pokedaisy.com/kits/v1/, with each signed file's
    size and SHA-256. It isn't signed and doesn't need to be: it only names kits, and GET still goes through the signed
    index and the kit's signature. (`OfficialKitIndex.read` refuses keys it doesn't know, so the titles couldn't go in
    the index without breaking 1.7.0.)
  - **The site.** `/kits/` (nav GAME KITS, `src/views/Kits.astro`): a card a kit, from kits.json, replaced in the browser
    by `/api/kits/v1/kits.json` (the downloads function reads the bucket's catalog, `cleanCatalog`) when one was published
    since the deploy. The homepage has a strip, the ROM check matches an unsupported ROM against the catalog (SHA-1 or
    CRC32, in the browser) and offers WITH A KIT / DOWNLOAD THE KIT.
  - **The app.** TOOLS > GAME KITS (`kitTools()`, NEW tag `KIT_DOWNLOADS`, opens Settings' GAME KITS page as a browser):
    OFFICIAL KITS (the catalog, `OfficialKitCatalog` / `OfficialKitCatalogs`, 30 min cache) with GET / ADDED / UPDATE / OFF /
    NEWER APP, then YOUR KITS. GET is `OfficialKitUpdater.getOne` (the signed index, then the kit's SHA-256 and
    signature). A game's INFO matches an unsupported ROM against the catalog on the device and shows GET THE KIT.
  - **Counting.** Every kit file goes through `pokedaisy.com/dl/kits/<id>-<n>.pdkit?via=site|app|auto` (functions'
    `parseKitDownload`, 302 to the bucket): the site's DOWNLOAD THE KIT (`site`), the app's GET (`app`), OFFICIAL KITS:
    AUTO (`auto`). Only the kit id and the way are counted (sharded `downloadCounts/<n>.kits.<id>.<via>`); count.json's
    `kits` sums them, apart from the release total. The site's GA4 adds `kit_download` (kit id, where). The index itself
    is still read straight from the bucket. The project hub reads count.json's `kits`.

- **Kits for supported games, PC / FLY / USE, Boundless builds** (2026-12-06, for 1.7.1; the user's request: "load kit
  for a game it already supports and also give game kits more options to support features like PC, FLY or bag USE").
  - **Which wins.** A kit naming the exact ROM (SHA-1 / CRC32) wins over the app's own support, official or a player's:
    the player added it and can turn it off in GAME KITS. The Poller's `sampleUntagged` tries `useKit` before anything
    else (a blocked game too, as before) and clears the built-in reads' leftovers (`retailEngine`, `randomizedRom`,
    `mappedText`); `CompanionSupport.verdict` and INFO show KIT for it; the activity passes the kit's `[features]`. EXPAND
    keeps the app's own row (a kit's `[wide]` is used only for a CRC the app doesn't know).
  - **PC / FLY / USE.** `[config.fieldItems]` is a record the kit spells out (`record = 'gen3_field_items'` in the schema;
    KitConfigsGen's builders for FieldItemFns / PartyItemFns / PcFns / FlyFns / HealWarp, a `base` naming any table a
    config uses, Epsilon Emerald's builds included). `KitFieldChecks` refuses one that isn't whole: a CRC per function
    (the runtime checks zip functions with CRCs and would skip an unpaired one), functions in ROM, the RAM the app writes
    in work RAM, small indexes, no `nativeMenu`. The runtime checks (`fieldItemCodeMatches`, `pcCodeMatches`,
    `flyCodeMatches`) are unchanged and still run on every start. FREE FLIGHT stays by identity (`flightAllowed`).
    `kit_check.py` checks the tables (and their CRCs on `--rom`, `--crcs` prints a list); `kit_draft.py` adds the retail
    game's table with its ROM tables followed.
  - **Boundless Black 2 builds.** A DS kit's `[boundless]` (`KitBoundless`: `base` a built-in build, then arm9Crc,
    arm9Size and the table offsets) instead of `[ds]`, for code IMWE only: the one supported DS cart a kit can add to.
    The activity puts the kit's build in `BoundlessBlack2.kitBuilds` (checked before `BUILDS` in `buildOf`) and its
    ARM9 size on the native side (`pkNdsKitArm9` -> `pk_nds_set_kit_arm9` -> `pk_nds_field_set_kit_arm9`, BananaDS's copy
    too); `gen5BoundlessConfig` makes a config for a ram shift no built-in build has, `isBoundless` goes by the extra
    dex's magic. Other supported DS carts stay refused for `[ds]` (a port row over a US cart isn't what that cart is).
  - **New builds without a kit** (2026-12-15, for 1.7.2): `BoundlessFinder` reads an unknown build's offsets off the
    cart (docs/DEVELOPMENT.md's "Boundless Black 2, a build the app doesn't know"), and `scripts/boundless_kit.py` is
    the same search writing a kit, for 1.7.1. `pkNdsKitArm9` takes the ARM9's offset too now.

- **Kits for games that weren't possible** (2026-12-10, for 1.7.2; the user's request: extend kits so the games that
  couldn't be kits can be). Each new section is proven by a real game written as a kit in `docs/game-kits/examples/`,
  checked against the app's own support for it (`KitExamplesRomTest`, the ROMs needed); an older app refuses the new keys,
  so a kit using them needs `minApp = '1.7.2'`.
  - **`[names]` in any shape** (`KitNames`, `KitText`): names behind pointers or inside bigger records (species / move /
    item strides and name offsets), base stats and move data of any record size, expansion's packed move u16, places
    (`mapSections`: gRegionMapEntries' names and boxes) and `typeNames` (an id's type by the app's English name). Elite
    Redux 2.65.5.2b and Journey's own names read as the app's generated tables do (an apostrophe aside: the app's tables
    write ' or ’ by generator, a kit the ROM's own).
  - **Names on any kind** (`kitOverlay`, ActiveTables): a kit's `HackText` used to reach only `fireRedHack` /
    `emeraldHack`, so it did nothing on a kind with tables of its own (ELITE_REDUX, MARIOMON, GEN3_EVOLVED). The active
    species / moves / items / types / places now merge base + the kit's overlay (a cache per base table and overlay).
  - **`[map]`** (`KitMap`, `KitRegionMaps`): an Emerald-style region map screen from the ROM (tiles, tilemap, palette,
    each LZ77 / smol / plain), drawn once by `RomArt.emeraldRegionMap` into `rom-art/regionmap/kit-<sha1>-<hash>.png`,
    with its cursor grid as a `RegionLayout`; `activeRegionMapImages` / `activeRegionMap` take it first. Light Platinum+'s
    and Super Mariomon 1.4.2's pictures equal RomArt's pixel for pixel, their grids the built-in ones.
  - **`evoLayout` spelled out** (`KitNode.evoLayout`): `{ scheme, table, perMon, record, conditionsEnd, probeLevel }`.
  - **`[cart] ownTables`** (DS, engine black, IRBO / IRAO rev 0): a Black / White hack on retail's header read with its
    tables from the cart (`BlazeBlack.ownTables`, `kitCart`, which the activity sets for the kit's game): Blaze Black /
    Volt White without their maker code.
  - **The official kits for 1.7.1** (same day): Journey (`kits/official/journey/`, from 1.7.0), Boundless Black 2's
    Overworld Encounters and Definitive Edition builds (`kits/official/boundless-black2/`, `[boundless]` over v1.0.9) and
    Super Mariomon 1.4.2 (`kits/official/super-mariomon/`, over v1.5.1's records): `index.toml`'s `[minApp]` 1.7.1 for the
    last two, all three `[retired]` in 1.7.2, which reads them itself. Not signed or published (the owner's).
  - `kit_check.py` checks all of it (`[names]`' ranges and record bounds, `[map]`, `[cart]`, an inline evoLayout).
  - Left out then: a GUIDE of its own and a FireRed-style map (both done 2026-12-15, below); a packed bag's own item list
    (Elite Redux's) still is.
- **The third round** (2026-12-15, for 1.7.2; what players asked for in the hub, and what was left over):
  - **Moving a kit to a new build**: `scripts/kit_update.py` (README, "When the game gets a new build"; `--check` on every
    pair of builds the app knows, `scripts/test_kit_update.py`). `BoundlessFinder` does it in the app for Boundless Black 2.
  - **Battle** (`KitBattle`): the cursors (used only when the ROM's own code names the same two), gPartyMenu,
    gEnemyParty, `shinyBelow` and `[battle]`: one-press picks, the POKéMON switch, shiny marks, SHINY ODDS.
  - **Field** (`KitFieldChecks`): the TM screen, FLASH and TRADE EVOS beside the PC, FLY and USE, each behind its CRCs.
  - **Guide** (`KitGuide`): `[guide]`'s bosses (NEXT BOSS, LEVEL CAP) and `guide.txt`'s pages, the author shown first.
    `scripts/kit_trainers.py` drafts the bosses.
  - **Layouts spelled out** (`KitNode`, `KitLayoutChecks`): the party and battle records, the PC, wild records and odds. A
    layout that reads past its record is refused.
  - **FireRed-style maps** (`KitScreensMap`, `scripts/kit_map.py`), several screens and all.
  - **iPhone and iPad** match kits by the same code as Android (`KitMatch`), DS kits too.
  - **Linux, Windows, Mac and Switch** read GBA kits in C: `3ds/core/pd_kit.c` (the same caps and refusals as `KitToml`),
    its fields, bases and records generated by `make gamedata` from `gamedata/targets/3ds.toml`
    (`pd_kit_fields_gen.h`, so they can't drift from what the port reads), the files by `linux/kit_files.c`, hooked up in
    `libretro/pd_libretro.c`'s `kit_setup` before BEST EFFORT. Tests: `make -C 3ds test-kit [ROM_DIR=...] [SAN=1]` (every
    GBA kit in the repo on its ROM and fixtures against the port's own reading), `linux/test_kit_files.py`. Left out
    there: DS kits, the guide and bosses, `[features]` places, USE / GIVE / TAKE on a Pokémon, the OFFICIAL tag, fetching and updating. A
    removed game's kit is refused there (`pd_blocked_crc`, the list `BlockedGames.kt` makes: `3ds/core/pd_blocked.h`).

**Not done (follow-ups):**
- Packed bags (Elite Redux's owned bits, Quetzal's BAG3 / BAG4) spelled out; a kit names the built-in ones.
- On the desktop: DS kits, a kit's guide, and a page to see and turn off kits. The 3DS version reads none.
- Game Boy kits; DS hacks edited in place under a cart the app reads (they run as that cart already; their own tables,
  like Renegade Platinum's, need code per hack).
- The site's legal page paragraph (with the flag going): we don't host or list other people's kits; they're the player's
  and their author's responsibility.
