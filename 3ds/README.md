# PokeDaisy for the Nintendo 3DS (early preview)

A homebrew port of PokeDaisy: the game runs on the top screen and the companion lives on the touch screen. GBA games
run on **armGBA** (`third_party/armgba`: a GBA core with a recompiler for the 3DS's ARM11, at ratherDashing's
`3ds-v1.0.1`, armGBA 2.0's core) on a New 3DS and on **gpSP** (`third_party/gpsp`, bheppe's gpSP 3D at v0.1.7, EXPERIMENTAL) on an
Old 3DS (GBA CORE AUTO, reading the game on demand: "The Old 3DS's memory"), Game Boy and Game Boy Color games on **libmgba** (the
same mGBA 0.10.5 submodule the Android app uses). A GBA game can be put on any of the three by its GBA CORE in the library. It is a rewrite, not a recompile - the Android app is Kotlin
and Jetpack Compose, which the 3DS can't run - so this folder holds a small,
portable C core that re-implements the companion's reading and drawing, plus a
3DS host and a desktop preview tool around it.

**Status: preview.** It builds, every screen below has been driven on real ROMs and copies of real saves in the
headless simulator (`make sim-test`, below), and the dev build runs on a New 3DS: FireRed, Emerald, Unbound and Monomyth
(32 MB) and Yellow boot copies of real saves to the field with the companion, the HUD and the minimap up. It holds
60 FPS on the field and in battle in FireRed, Emerald, Monomyth and Yellow, walking and surfing included, and in the
game's own menus (30 on mGBA); Unbound 58-60 on the field and 60 in battle (43 on mGBA; see "Sound and speed").
On the game's own menu screens (the intro, the title, CONTINUE, the party, the bag: EXPAND's MENU scene, and a fade
from one) EXPAND and ZOOM OUT give way to STRETCH: no map to show past them, and drawing their margins cost the frame
(`menu_screen` in `host/pd_session.c`). EXPAND runs at the same speeds at SHARP 1.5x and 1.25x (Emerald's Route 113, its ash the heaviest scene so far, 55-60), its drawing on the fourth core beside the next frame and the 2x picture built by the GPU; it has no PIXEL 1x, which couldn't keep up, and a battle always goes to 1.5x
(`pdlink.py stat`). HOME and the lid work; most companion screens haven't been tried on a console.
Target the **New 3DS / New 3DS XL / New 2DS XL** first; the original 3DS / 3DS XL / 2DS may not hold full speed
(see "Hardware").

## What works

- Game list (`sdmc:/pokedaisy/roms/` and the folders in it: `.gba`, `.gb`, `.gbc`), D-pad or stylus.
- The game on the top screen, with sound (ndsp), picked in SETTINGS > SCREEN > **VIEW** (SCREEN and ASPECT as one
  pick-list, `pd_view_*`): **SHARP 1.5x** (fills the height) and **STRETCH** (fills the screen), then where
  the game can EXPAND **EXPAND 1.5x** (the default in 1.6.0 only: since 1.6.1 games start at SHARP 1.5x, and 1.6.1 moves everyone off EXPAND once, `expandoff=` in settings.ini), **EXPAND 1.25x** and **EXPAND 1x (EXPERIMENTAL)** (ASPECT's old ZOOM OUT: the whole screen, a
  game pixel a screen pixel; AUTO ZOOM IN under it; picking it shows a notice that it may not run smoothly). PIXEL 1x and SHARP 1.25x of the game's own picture are gone (they looked
  bad; `pd_settings_load` moves them to SHARP 1.5x). The pictures use mGBA's own "sharp bilinear" look: the frame at 2x
  nearest, sampled linearly. Settings still keeps the two (`screen=`, `aspect=`). EXPAND 1x on the console, running
  through grass on FireRed's Route 21: 57-59 FPS (SHARP 1.5x 60), its margins ~5 ms a frame on the fourth core and the
  top texture ~5.5 ms on the third (1.25x: ~1.7 and ~2.7). Past a map's edge EXPAND shows the game's border block, cut
  straight where the map ends: clouds there were tried (2026-11-15) and dropped, as they cost frames at the edges.
  A field move's cut-in (SURF, CUT, STRENGTH...: a band of BG0 inside window 0) stays on EXPAND's cache: its windows differ
  only in BG0, which the margins never draw (`cacheReady`); it used to rebuild the margins every frame of the cut-in, which
  broke up the music.
  A fade between two maps (a door, a warp, the black before a battle) fills the margins with the faded frame's colour
  (`fullDraw`, PK_WIDE_CACHE only): its per-pixel glow cost the console 10-25 ms a frame, and Unbound's area changes and
  battle starts slowed with their music. BATTLE STYLE GEN 5's ball screens are rendered on the companion's first draw
  (`pd_ui_warm`), not by the first battle.
- **Starting a game**: what a start works out over the whole ROM is kept for the next one: its SHA-1 and CRC-32 by the
  file's name, size and time (`rom-art/<file>.id`; `archive_getmtime`, since `stat` gives the SD card's files no time),
  where the ROM art sits (`rom-art/<sha1>.art`, each blob CRC-checked when read back), WILD ENCOUNTERS' switch and Fast
  Flash Saves' two routines (`rom-art/<sha1>.wild` / `.flash1` / `.flash2`, the routines checked against the ROM's bytes).
  armGBA's own passes are faster in `armgba-pokedaisy.patch`: its CRC-32 a table that skips ROMs past 16 MB (every
  cartridge it knows by checksum is 16 MB; bit by bit it cost ~1.4 s), Fast Flash Saves one pass with a word compare and a
  way to be told the places. Unbound on a New 3DS, tap to running: about 12 s before, 6 s the first time now, 3.5 s after,
  3 s of it reading the 32 MB file. The dev build logs each step (`load (ms)` and `start (ms)` in `log.txt`).
- **The Wireless Adapter check's wait** (FireRed, LeafGreen, Emerald; `pd_armgba_fast_adapter_check`): the game looks
  for the adapter as a Pokemon Center's map loads, waiting on a timer it reads in a three-instruction loop for about 30
  frames. Each read is a call out of armGBA's compiled code, some 30,000 a frame: 45 ms a frame in Azahar's New 3DS,
  the black screen before a Center about 1.4 s instead of 0.5, with the sound breaking up. The loop's read is a BKPT in
  the ROM (after its SHA-1 is taken), and `pd_armgba_call.c`'s `adapter_wait` moves the game's clock on to the next
  event instead: the same time passes (the sim's scripts end on the same frames with the same logs and screenshots),
  that stretch at 52 FPS instead of 19 in Azahar. Its place is kept per ROM (`rfucheck`), like the flash routines'.
- **armGBA's warm list** (`armgba/<CRC32>.warm`): the code a game ran compiled, kept at close and compiled ahead the next
  time in what each frame leaves before 60% of a refresh (`pd_armgba_warm_one`, main.c), in the order the game first ran
  it, until the code memory is 3/4 full. Without it a battle's code was compiled the moment the battle started (Monomyth
  on a New 3DS: 5 s at ~35 FPS each battle). Until 2026-11-21 it never loaded (its check read the cartridge clock's
  bytes, which the game changes) and nothing compiled from it. The code memory is up to 30 MiB (A32's branches reach 32):
  Monomyth's ~20,000 blocks didn't fit in 24 and were all thrown away and compiled again every minute or so.
  `armGBA perf` in `log.txt` counts blocks compiled, how many came from the list, and the flushes.
- **Fast-forward**: the ▶▶ chip on the companion toggles it, ZR (New 3DS) holds
  it; 2x / 3x / 4x in SETTINGS. The game's sound plays meanwhile as FF MUSIC says: SPED-UP (the default: the core's audio
  box-filtered down to real time by `host/pd_ffaudio.h`, the ratio measured from the frames the loop really ran, so SMART's
  1x or a core too slow for the set speed doesn't over-average) or OFF (muted).
- **Save state**: one slot per game (`sdmc:/pokedaisy/states/`). Loading one keeps the save memory as it is, so it
  can't write an old copy over the save file; the save is backed up before every load anyway. A GBA game's states are
  armGBA's own: one made by an earlier (mGBA) build is turned away with a notice and left where it is. A GBA game whose
  GBA CORE is MGBA keeps its states apart (`<game>.mgba.ss1`), on GPSP `<game>.gpsp.ss1` (gpSP's own, "PGSP" and the
  game's CRC first), so a state never reaches another core.
- `sdmc:/pokedaisy/log.txt` says what the last run did (`log-prev.txt`: the run before): memory, whether armGBA's
  recompiler and its render thread started, each save written. Attach it to a bug report. `armgba/` keeps each game's
  warm list (the code the recompiler translated, so a second run translates it ahead of need); `system/gba_bios.bin` is
  used if it's there, else armGBA's own BIOS.
- Saves next to the ROM (`<rom>.sav`, in mGBA's layout: the save memory, then the clock, so a save moves either way
  between this build and mGBA; armGBA's are written to a new file first, then put in place), and a backup
  of the save before every start in `sdmc:/pokedaisy/roms/pokedaisy-backups/`
  (newest 10 per game) - the repo's "save files are sacred" rule.
- Settings kept in `sdmc:/pokedaisy/settings.ini`.
- The companion, in the app's FireRed OPTION-screen look with 1.5.0's buttons: every tab chip, button and tile has
  HeartGold's two-tone face (`pd_two_tone`, the app's drawTwoTone).
  - **One text size**: the companion's, the library's, the HUD's and the QUICK MENU's text are all one font, our own drawn pixel font (`pd_font_small_glyphs`: linux/hud.c's
    place-name font with the characters it lacked drawn in `tools/gen_font.py`; capitals 8 tall against Pixel Operator's 9,
    letters 5 wide), the outside of its diagonal steps softened. Lists (SETTINGS, DEX, the bag, GUIDE, PLACES) sit on 16 px
    rows instead of 18 (`pd_list_row`) with a line between rows like the bag's (`ui_row_divider`), wrapped text 13 / 16 as
    far apart (`pd_lh`), the tab bar is 22 px instead of 28 (`TAB_BAR_H`) with its MORE and gear icons 12 px and smoothed,
    MORE's tiles are squares four to a row, their icons smoothed (`ui_icon_smooth`: Scale2x, then averaged down), the
    PARTY's cards keep the other tabs' margins, the QUICK MENU's ring tiles are squares on a round ring 82% of the screen's height (smaller gaps
    rather than an oval) with their labels in a smaller drawn pixel font of our own (quick_menu.c's `MINI_FONT`: capitals 6 tall, whole pixels, the small font's softened steps; 3/4 of the small font read blurry), the HUD's party sprites 30 px (15/16) on 22 px tiles 3 apart, and the library follows it too.
    Big labels (FIGHT, BAG, RUN ...) and a Game Boy game's own font stay as they were. A TEXT SIZE row (SMALL / NORMAL, the
    bigger Pixel Operator) was there for a while and went (the user's call, 2026-11-15): an old `bigtext=` in settings.ini is
    ignored. Tried and left: Atkinson Hyperlegible smoothed at 9-11 px; Pixel Operator
    for the lists beside the small font (two fonts).
  - **PARTY**: two columns of three across the whole width, each card the game's own where
    the app has its art: its own height and paddings, widened only, shown as big as three
    rows allow (4/3 or 5/4 in sharp bilinear like the game on the top screen, 1x under the
    battle pane's bar). A scaled card's text is drawn over it at whole pixels in Pixel Operator.
    `pd_party_art` rebuilds the frames, Poke Ball, status icons, FONT_SMALL and the
    backdrop from your ROM, by RomArt's fingerprints. Any other game keeps the slot in its
    palette (`PartySlot` / `SlotGeometry`), edge to edge like
    `PartyGrid`; tap one for its summary (moves, type, PP). The summary's SWITCH (MonDetailScreen's) shows the party
    and trades the two records whole on the field (`swap_jobs`, the app's swapPartySlots). Its STATS draws each IV as a
    bar with the number inside.
  - **BATTLE**: opens by itself in a battle and goes back after it, over the DS battle screens' mint and Poké Ball.
    The controls are HeartGold's layout and buttons: FIGHT over the four pale move places, BAG and POKéMON in the
    corners with RUN between them a little lower, the moves as HeartGold's cards (the type's colour round white over
    beige). SETTINGS > BATTLE STYLE > GEN 5 (`pd_ui_battle_gen5.c`, the app's `BattleControlsGen5.kt`) draws Black / White's
    touch screen instead, edge to edge: the red and lilac ball with FIGHT! in its lens, BAG / RUN / POKéMON as round plates
    rising from the bottom, the moves as hexagon plates in the opened field, the game's green-rimmed party slots, and the
    closed ball in the dark behind INFO / SUGGESTIONS (a Game Boy game keeps its own look). BATTLE INFO off leaves the
    buttons alone (no INFO, SUGGESTIONS or move ratings; a double battle says to use the game's own menu); BATTLE VIEW picks
    whether the tab opens on the buttons or INFO; after RUN the buttons stay up until the battle ends. English FireRed and
    Emerald draw their own type tags, read from the ROM (`pd_type_tags`). **INFO**: you and the foe side by side (side, icon, type tags, level, HP), your moves with
    the app's verdict pills (SUPER 2x / NEUTRAL 1x / RESISTED 1/2x / IMMUNE 0x / STATUS) on the left and what the
    foe is WEAK TO / RESISTS / IMMUNE TO on the right (the lists run on under the card, at 320x240 too). Its corner button
    opens **FOE DETAILS**: your side shrinks to a strip (icon, HP standing up) and the foe gets the page - its ability (named
    from the ROM), held item, live stats with stage pills, its IVs when FOE IVS is on (the DS companion's battle read has no
    ability, item or stats, so there its page is the card, the IVs, the moves and the lists), and its moves with what each
    does to you, then the lists under them. **SUGGESTIONS**: your party's three best picks against
    the foe, each with its best move and verdict (OUT on the one already in
    battle) - the app's ranking. In a trainer battle the bar under both carries
    the **FOE TEAM**: the trainer's party in order, Poké Balls until sent out
    or announced, fainted ones faded; tap one to see it (NEXT / FAINTED /
    RESERVE / UNSEEN) and have INFO and SUGGESTIONS work against it, tap it
    again to follow the battle.
  - **BAG**: one pocket at a time in the game's own order and colours (FireRed's
    or Emerald's bag), item names and counts as the game prints them, a list a
    drag scrolls, the tapped item's description.
  - **MAP**: the game's own region map, rebuilt from your ROM (the app's
    `RomArt`: found by fingerprint, nothing bundled) - Kanto and the Sevii
    pages, or Hoenn - with the player's head where the game puts it, the place
    name in the game's own label, and FireRed's blinking cursor on a tapped
    tile. PLACES lists every town, route and place to jump to.
  - **GUIDE**: the app's hand-written pages (TIPS / WHERE IS / STUCK?, with the
    save's progress checked off), hint first, then the answer. HERE is the
    current area: its to-dos, wild POKéMON (from the ROM, with odds), gifts,
    trades and items (a ball = done). BOSS is the next unbeaten gym leader /
    Elite Four / champion with their team from the ROM. A game with no WHERE IS
    of its own gets one built from its area data: HMs, key items, gift POKéMON.
    Red, Blue, Yellow in five languages, Yellow Legacy, the Gen II Graphics builds, English Gold and Silver, Crystal (English and German) and Crystal Legacy
    have it from the app's generated guide tables (`core/pd_guide_gen.c`,
    `tools/gen_guide.py`), Polished Crystal from its own world (`core/pd_gb_world_gen.c`,
    `tools/gen_gb_world.py`): HERE follows the game's clock and, on Polished Crystal,
    your badges (Crystal Legacy's three any-order gyms too); the champion's teams show
    side by side until the save settles one. A first-open notice says the guide is
    AI-written and may be wrong, as in the app.
  - **POKéDEX**: seen / caught from the save, in Kanto / Hoenn or National
    order (the save's own, or the other with the button under the filters); the app's filters down the left (SEEN / OWN,
    ALL / CAUGHT / SEEN ONLY / NOT SEEN with their counts, TYPE and NAME, each a grid to pick from), the list beside them; an entry has the game's
    picture, category, types, height / weight, text and base stats. On every Game
    Boy game too, one list each, read from the cart (`core/pd_gb_dex.c`: Gen 1's
    sprite compression, Gen 2's LZ, Crystal Clear's dictionary, Prism's packed text,
    Polished Crystal's Huffman, the German Gen 2 carts' metric pages). `make gb-check EXPORT=<a gameExport>` holds every
    page, picture and wild list of every cart against the app's own reading (the German Gen 2 carts' entries were written
    from the app's tables without the carts: not run through it yet).
  - **SETTINGS** (the gear): GAME (place, money, file and speed), FF / SPEED, SOUND, GAMEPLAY, SCREEN and
    COMPANION, with the app's group tabs down the left outside the list's window (a tap scrolls to the group,
    the group in view lit); TAB BAR (which tabs sit on the bar, at most five; the rest open from MORE, a grid of
    tiles across the whole width), CLOSE GAME / RESTART GAME. The list scrolls (a drag) where it doesn't fit.
    LANGUAGE (last row, also in the library's SETTINGS): the menus in English, French, German, Italian, Spanish or
    Portuguese, AUTO = the game's language, else the console's; `pd_tr("EN")` (`pd_tr.c`) looks the English up in `pd_tr_gen.c`, which
    `tools/gen_tr.py` writes from the app's `Tr*.kt` plus `tools/tr_3ds.txt` (`make tables`; `make test-tr` fails while stale).
    Game data, guide prose and bag pocket names stay as they are; Japanese / Korean wait for their glyphs.
  - **TRAINER CARD** (the CARD tab, under MORE unless it's on the tab bar): the
    game's own card, drawn from your ROM's art pixel for pixel - name, ID,
    money, POKéDEX, play time with its blinking colon, badges, stars, the
    trainer pic; a tap flips it to the back (Hall of Fame debut, link battles,
    trades, FireRed's stickers ...) the way the game does. FireRed rev 1,
    LeafGreen and Emerald, as in the app.
- **Games: what the app knows**, found by SHA-1 (`core/pd_game.c`; configs from `gamedata/`, `core/pd_configs_gen.h`,
  the looks the TOML doesn't hold from the app's export, `core/pd_games_gen.c`): every retail GBA game in every
  language, collection dumps of retail, retail FireRed / Emerald as Universal Pokemon Randomizer ZX leaves them (any
  seed: `core/pd_randomized.c`, what the randomizer changed read from the ROM), the GBA hacks, and the Game Boy games
  (Red, Blue, Yellow in five languages, Yellow Legacy, Gold, Silver and Crystal in English and German, Crystal Clear, Crystal Legacy, Ambrosia 3.2.0 / 3.2.1 / 3.2.2, Prism,
  Polished Crystal, PureRed / PureBlue / PureGreen, Brown, Shin Red / Blue, the Gen II Graphics builds of Red and Yellow). A game removed at its maker's request isn't read (`core/pd_blocked.h`, the app's
  list): it plays on its own and the companion says why. Per game: its names, moves, types and type chart, party and bag palettes,
  backdrop, and the companion's windows in the Game Boy games' black on white. No DS: the 3DS can't run melonDS.
- **Library**: a rail of pages down the touch screen, an icon each (the app's tool icons): GAMES, SAVE EDITOR, TRADE SAVES and
  SETTINGS (SELECT steps through them), each page's title with the battery and its percentage. GAMES lists the games as rows or tiles (SETTINGS > VIEW) in the companion's look,
  ALL / RECENT / GBA / GB / HACKS on L / R, sorted by NAME or LAST PLAYED. A game is named by its file name when the app
  knows it, else by its contents: the header's code at once, its SHA-1 a slice a frame (once; kept in `library.tsv`), so
  `unbound.gba` shows as Pokémon Unbound, a HACK. The top screen shows the game under the cursor the way the games' CONTINUE
  screen does: player, time, Pokédex, the badges, money, the place, and the party with its icons (from the save itself where
  the save editor reads it, the rest from `cards/<game>.card`, what the game looked like when it was last left). SETTINGS
  holds the settings that aren't a game's: the library's LAYOUT (LIST / GRID) and SORT, THEME, DARK MODE, VIEW, the sound, the
  battle buttons, HUD and FLY STYLE. X on a GBA game picks its **GBA CORE** (AUTO / ARMGBA / MGBA / GPSP, `enum pd_game_core`,
  the pick-list SETTINGS uses): AUTO is armGBA on a New 3DS and gpSP on an Old 3DS, where the other two only fit games up to 16 MB; MGBA is slower but the one to try when a game misbehaves on armGBA; GPSP
  (EXPERIMENTAL, "Sound and speed"). Kept per
  file as `library.tsv`'s sixth column (only when picked); the top screen's hint says the pick (X: MGBA).
- **SAVE EDITOR** (`core/pd_library_saves.c` over `core/pd_save.c`, the app's `Gen3SaveFile` / `Gen3SaveEditor` ported, round two
  included): a game's save file opened with the game closed (retail carts only, known by hash or No-Intro name: a 16 MB hack
  can keep its save its own way, `editable`; `make test-lib-saves`), the app's three pages as tabs (SELECT steps them). POKéMON: the
  party and the 14 boxes (L / R), A picks a Pokémon up and puts it down (party <-> PC by the PC's rules: mail, the last one
  able to battle, a full party), Y / EDIT opens its page - level (never below what it was), nature / gender / shiny / ability
  (another personality keeping the rest, Unown's letter and Wurmple's branch), friendship, IVs, EVs (510), nickname (its OT
  only, typed on the console's keyboard: libctru's swkbd through the host's `edit_text`), held item, moves (what it could
  learn by level, TM / HM or tutor, its pre-evolutions' too), RELEASE - with ◀ / ▶ stepping a value and A a pick-list or a
  number; BOX renames or sorts the box (Pokédex, level, name). BAG: the five pockets, a stack's count (0 takes it out), ADD
  ITEM from what the game files there; key items and HMs stay. TRAINER: money, coins, the Pokédex (register what the save
  holds, all seen / caught, the regional dex until the National one) and the event tickets as their distributions gave them.
  The top screen shows the Pokémon (its stats with IVs / EVs on its page), the item or the trainer. Every value only one
  `Gen3Legal` allows (`core/pd_save_tables_gen.c`, `tools/gen_save_tables.py` from the app's generated tables). Written the
  game's way (the other slot, counter + 1, read back before it's handed out), backed up first and checked again on the SD
  card before it replaces the file. Retail English / European FireRed, LeafGreen, Ruby, Sapphire and Emerald saves, and the Game
  Boy's (`core/pd_save_gb.c`, `core/pd_library_saves_gb.c`: Red to Crystal, `make test-save-gb`), as in the app (no DS saves: the
  3DS can't play them).
- **TRADE SAVES**: two games' saves, party or PC, by the games' own rules (`Gen3Trade`: FireRed / LeafGreen only after the
  Sevii Islands, no National Dex = no eggs or Pokémon outside the regional dex, Mew / Deoxys from an event only, no mail, a
  party keeps one that isn't an egg; trade evolutions, the Pokédex, Ruby / Sapphire's National Dex). A tab per side over its
  party or a box, a Pokémon (or an empty place) picked on each, Y trades - a trade evolution asks EVOLVE / DON'T first, as
  the app does - and trades pile up in both saves until SAVE (SELECT) writes the two together, both or neither; UNDO ALL drops
  them, and leaving or START with trades not saved asks first. Game Boy saves trade with each other, between Gen 1 and Gen 2 through
  the Time Capsule's rules. `make test-save`
  runs `core/pd_save.c` on real saves (every edit, then written and read back).
- **Battle controls**: FIGHT / BAG / RUN / POKéMON, the moves, the party to send in (BEST / OUT), ONE-TAP MOVES,
  on the GBA games with their handlers known and on every Game Boy game (its 2x2 menu in the cart's own words).
- **GAMEPLAY**, as in the app: **REUSABLE TMS** (the `bhi` before each TM's RemoveBagItem turned into a `b`; ON, greyed,
  where the game's TMs never run out: Unbound, Radical Red, SoulGold) and **INSTANT TEXT** (RenderFont rewritten in its own
  40 bytes, or Ruby / Sapphire's text delay turned into a `b`), both found in the game's own code (`host/pd_rom_options.c`,
  ReusableTms.kt / InstantText.kt ported; the TM sites kept per ROM in `rom-art/`) and written into the cartridge between
  frames, armGBA's recompiled code there dropped (`pd_armgba_rom_write`); off puts the bytes back. **TRADE EVOS**: the
  summary's EVOLVE for a party Pokémon that evolves by trading, through the game's own trade evolution (the config's
  TRADE_EVO record, `[part.tradeevo]` in `gamedata/targets/3ds.toml`: retail English FireRed rev 1, LeafGreen and Emerald);
  each slot asked with its 100 bytes put back. **NUZLOCKE** (`core/pd_nuzlocke.c`, the app's tracker rule for rule;
  `core/pd_ui_nuzlocke.c`, its tab under MORE: HERE, TEAM, ENCOUNTERS, GRAVEYARD, RULES, each row put right by hand), per
  game in `nuzlocke/<CRC32>.txt` (the app's text, an `on` line first). **SCENE SPEEDS** under FF / SPEED: BATTLE, TEXT, MENU,
  BIKE and SURF SPEED (SAME, 1x ... 4x) while FF is off, from the battle state and the field read.
- **QUICK MENU** (Y): PC, FLY, FLASH (English FireRed, LeafGreen, Emerald, Ruby, Sapphire: the game's own cut-in and light,
  dimmed outside a dark cave; `linux/flash.c`), REPEL, BIKE, WILD, states, FF. The Game Boy games have PC, FLY and WILD (`GbField`).
- **FREE FLIGHT** (retail English FireRed, LeafGreen and Emerald, as in the app): TAKE OFF from the QUICK MENU or under the
  MAP's buttons puts you on the game's FLY bird (or FLY ON's balloon, helicopter or zeppelin), the D-pad flies over anything,
  B or LAND comes down on the nearest ground. FLY STYLE SCENIC (the default) flies FLY's trip over the real map, zoomed out on
  EXPAND, and lands at the town's FLY spot; a town that isn't joined to where you are gets the game's own FLY. FLIGHT AREA
  VISITED (the default; the app's WHERE YOU'VE BEEN) keeps both to the maps your save has seen, kept per save in
  `sdmc:/pokedaisy/flight-area/`. The flying is the app's own `pk_flight.c`; `linux/flight.c` has its gates, the area and the
  route (a breadth-first search over the joined maps, about a millisecond on a desktop). Clouds drift under the bird while
  it's up, over the frame and EXPAND's margins, as in the app: drawn from the sheet's lit runs, two channels a multiply
  (`flDrawCloudsAt`): ~3.5x cheaper than when they were switched off for costing ~3.5 ms a frame on the game's core (pd_sim,
  every pixel the same). Not the clouds at a map's edge, which stay gone.
  In a view without EXPAND (SHARP 1.5x, STRETCH) the D-pad flies one way at a time, the newer of two held
  (`flight_one_way`): a diagonal there was the game camera's staircase, which only EXPAND's glide smooths.
- **EXPAND / ZOOM OUT** on the games the app has it for, Game Boy too, and the **HUD** (party, minimap, balls,
  Repel steps; during a FREE FLIGHT the minimap alone; LAYOUT's `WINGS` is `host/pd_top_wings.c`: the game at 1x with the team,
  the area and the battle round it, each wing drawn again only when it changed), kept to the game's picture without EXPAND, in the app's battle HP box look: every window with its
  shadow down and right, the party as sprite and HP bar (status tags in a row of their own), the QUICK MENU's tiles
  two-tone glass with the party screen's orange on the picked one.
- **BOXES**: the PC's boxes live, in FireRed's and Emerald's colours and wallpapers; encrypted, plain and CFRU
  storage. WITHDRAW, DEPOSIT and SWAP through the game's own functions where the app has them.
- **USE / GIVE / TAKE** (USE on a TM or HM opens the game's own TM screen in English FireRed, LeafGreen and Emerald,
  back to the field when it closes: `linux/tm_teach.c`), the summary's STATS, the bag's SORT, **DEX** sections (INFO, EVOLVE, AREA, MOVES on
  vanilla's tables), region maps on the hacks (`RomRegionMap`, RomArt's fingerprints, smol) and the Game Boy games'
  town maps, **STATES** with ten slots, thumbnails and UNDO, **DARK MODE**, **THEME**, **FF MODE**, **CHEATS**
  (mGBA's format, `sdmc:/pokedaisy/cheats/<CRC32>.cheats`, one master switch).
- **GAMEPLAY's helpers** on every GBA core (`host/pd_helpers.c`, the desktop core's own rules: `pd_qol.c` /
  `pd_rom_options.c`, their code sites found in the one ROM pass, `host/pd_helper_scan.c`): NO HMS NEEDED, EXP SHARE,
  LEVEL CAP, LOW HP BEEP, FIELD POISON, ALWAYS CATCH (off in a Nuzlocke run), EASY FISHING, AUTO REFILL, LAST BALL,
  POKéMON CENTER (HEAL THE PARTY, and on the summary RELEARN / FORGET A MOVE and NICKNAME, the game's own specials:
  `host/pd_center.c`), SHINY ODDS / SHINY ALERT, UNCAUGHT ALERT (`core/pd_uncaught.c`), QUICK HATCH, WILD PIN, BATTLE COACH, UNDO TURN, BOSS RETRY, GAME CLOCK
  (armGBA / gpSP / mGBA each keep their own clock offset; Gold, Silver and Crystal too), SPOILERS and the HUNT tab, each
  game's own file in `sdmc:/pokedaisy/games/`. SETTINGS FOR ALL GAMES / THIS GAME, EXPAND MENUS, TURBO A / B,
  the AREA map (its pictures only while the heap has room: `pd_area_set_budget`) and GAME KITS from
  `sdmc:/pokedaisy/kits/` (`linux/kit_files.c`). The PS Vita build gets the same (its session is a copy).
- **The Game Boy games' helpers** (`core/pd_gb_patches.c`, the app's GbGamePatches.kt in C): INSTANT TEXT, REUSABLE TMS,
  LOW HP BEEP, FIELD POISON, EXP SHARE (its FULL way, every party Pokémon marked in a battle), RUNNING SHOES, ALWAYS CATCH,
  EASY FISHING and NO HMS NEEDED, each found in the cart's code and put in through mGBA's `GBPatch8` (`pk_cheats_patch`),
  all taken out and the wanted ones put back when one changes. The English carts' NO HMS NEEDED is the app's generated
  table (`core/pd_hm_free_gb_gen.c`, `tools/gen_hm_free_gb.py`); `make test-gb-patches` checks the places on the carts.
  Not yet: EXP SHARE's MODERN and LEVEL CAP. SHINY ALERT (Gen 2: the battle read's DVs), UNCAUGHT ALERT and BOSS RETRY
  run on the Game Boy games too.
- **MAKEOVER's PLAYER LOOK, RIVAL LOOK and TEXT LOOK** (`host/pd_makeover.c`, the desktop core's rules): ROM blocks over the
  bytes they were built from, the loaded palettes swapped (`help_repalette`: mGBA's own, armGBA's and gpSP's through the
  session), the player's sprite set up again (`pk_look_refresh`). Each FireRed / LeafGreen / Ruby / Sapphire / Emerald played
  keeps its heroes and box in `sdmc:/pokedaisy/look/` for the others. Not with the ROM read on demand (an Old 3DS): the
  keeping and the build read the whole ROM. On mGBA a ROM write goes where mGBA runs the ROM now (`rom_write`): its
  breakpoints make it copy the ROM, after which the session's pointer is the old copy.
- **LOOK AROUND** on a New 3DS: the C-stick moves EXPAND's view (`core/pd_wide_look.c`, WideCamera.kt's rules), the sim's
  `cstick X Y` stands in for it.

Not here yet: GUIDE's live pages on hacks with their own tables, the hacks'
evolutions and learnsets in DEX, Quetzal v1's BAG4, the game's own font on the Game Boy games, Japanese text
(kana), REWIND, STEADY music, shaders, ACHIEVEMENTS, co-op, seasonal themes, RAINBOW's coloured chips,
per-cheat switches, MAKEOVER's FOLLOWER, DAY AND NIGHT and RIDE ON (they draw into the picture: armGBA's and gpSP's
renderers can't be hooked), PLAYER LOOK's Pokémon, the status bar, PATCH A ROM, COLLECTION, the SETTINGS FILE.

## Sound and speed

**armGBA** (GBA games, `emu/`): its recompiler runs the game on the main core, its renderer on the New 3DS's third core
(one worker: armGBA-3DS puts a second on the fourth, where it starved the companion's draw thread and EXPAND's; `ctr/host.c`
declines it) and its mixer on the game's thread. It sits behind mGBA's own `struct mCore` (`emu/pd_armgba_core.c`: a
`struct GBA` of mGBA's shape whose memory points into armGBA's, io / palette / OAM copied after each frame), so every
reader shared with the mGBA hosts runs unchanged; `emu/pd_dispatch.c` sends `pk_call` / `pk_host` / `pk_cheats` to the
core that runs the game (the app's files are built with those names given an `_mgba` ending), and `pk_call` runs the
game's functions on armGBA's interpreter (`emu/pd_armgba_call.c`). armGBA's renderer can't be hooked, so EXPAND takes every
line as drawn with the registers the frame ended with and finds the VRAM tiles that changed by comparing
(`pk_wide.c`'s `lineHookless`), and FREE FLIGHT's glide is worked out after each frame (`pk_wide_after_frame`) instead of
at line 0, `pk_flight` drawing the bird at it; the composed screen equals mGBA's frame for frame in the sim (`widesum`,
walking, battles, a diagonal flight's glide). The native m4a mixer (`host/pd_mixer.c`, below) runs on armGBA too: a Thumb BKPT
there goes to `gbaBkptHook` first (`third_party/patches/armgba-pokedaisy.patch`, applied at configure time by
`apply_armgba_patch.cmake`, as melonDS's is), and the mixer reaches the CPU through `pd_armgba_reg` / `_set_reg` / `_jump`.
In the sim it matches the game's own mixer byte for byte on both cores (`mixer`), and `PD_SIM_MIXER_CHECK=OFF` builds the
native one alone, as the console runs it. It's what armGBA gains most from in Unbound (ipatix's mixer rewrites its own
code): fast-forward 130 FPS (95 without). A battle keeps the H-blank interrupt on with no callback set: 228 interrupts a frame
that only set two flags, 12 ms of armGBA's 18 (it leaves compiled code for each; 52-55 FPS). Where the game has the
stock HBlankIntr (found by its code, FireRed's at 0x080007F0, Emerald's at 0x08000814), armGBA asks first
(`gbaHblankIrqHook`, the same patch) and `pd_armgba.c` sets the two flags itself and charges the handler's time (190
cycles), so the game keeps its speed and lag frames: in the sim seven of eight test runs equal the real interrupts frame for
frame, the eighth reaching its battle menu a frame sooner (`PD_SIM_HBLANK=0` raises them as ever,
`PD_SIM_HBLANK_COST=N` tries another cost). Battles: FireRed, Emerald and Unbound 60 FPS, about 6-7 ms of armGBA a frame. Measured on a New 3DS (FireRed, `pdlink stat`): emulation 6-7 ms a frame on the field (mGBA 8.8), the game's
party menu 60 FPS (30), fast-forward 152 FPS at ORIGINAL and 141 with EXPAND (111). Gambatte, which armGBA runs Game Boy
games on, is GPL-2.0-only and can't be distributed with this GPL-3.0 code: `emu/gb_none.c` stands in for it. The cartridge
buffer is one 32 MB block reserved at start (`host_rom_arena`): a block per game left the heap too broken up for a 32 MB
game after another had run. **The memory budget** where the buffer is whole (a New 3DS; an Old one has its own, below): the app's image (code,
static data), 12 MB of linear memory, and the heap gets the rest, which has to hold that 32 MB block and, for armGBA's
recompiler, ~10 MB more (`jitmem.c`'s HEAP_CODE_MIN + reserve; less and it runs its interpreter). 1.6.0's static data reached
31 MB (gpSP's arrays on top of EXPAND's buffers at Android's 800 x 800) and left the heap under 32 MB: no game started on any
3DS. EXPAND's buffers are the top screen's size now (`PK_WIDE_MAX_VIEW_W` / `_H` = 400 x 240 in `ctr/CMakeLists.txt` and the
sim's; the same pictures, frame for frame), ~21 MB of static data in all: check `arm-none-eabi-size` on the ELF after adding a
big static buffer (FREE FLIGHT's bird pictures and route grid come from the heap at the first flight for the same reason).
What a game leaves of the 32 MB block is armGBA's code memory when it's 4 MB or more (`host.c`'s
`__wrap_jitHostAllocCode`, made executable as jitmem.c does; LTO inlines jitmem.c's free, so `main.c` gives it back,
`host_lent_code_release`): a 16 MB game then leaves the heap to everything else. A game that doesn't start says why on the top screen with `host_memory_report`'s numbers (model, CIA or
3dsx, app memory and mode, heap / linear, static data, heap free at start and now), also in the log. The dev build's `sdmc:/pokedaisy-dev/armgba/mgba` runs GBA games on mGBA, to compare;
`stat` adds armGBA's counters (`ag_wait_us` / `ag_render_us` / `ag_compile_us` / `ag_flush_us`) and the fourth core's
(`wide_thread_us`, `draw_job_us`; its split `job_tex_us` / `job_begin_us`, the wait for the refresh / `job_canvas_us` /
`job_rest_us`). Each `stat` busies the link's core ~25 ms (its `clock_us`), so a reading a second costs frames of its own:
for a quiet measurement read the running totals (`tot_loops`, `tot_late` split by `tot_late_core` / `_draw` / `_rest`,
`tot_gaps`, the sound queue's `queue_min`) twice, a stretch of play apart. The sim runs armGBA's interpreter (a desktop recompiler would need its own executable
memory); `PD_SIM_CORE=mgba` puts a GBA game on mGBA there too.

**The Old 3DS's memory** (`ctr/rom_pager.c`, `rom_pager.h`; 2026-12-16): the CIA asks an Old 3DS for its normal 64 MB mode
(`ctr/cia/pokedaisy.rsf`'s SystemMode; a New 3DS goes by SystemModeExt, 124 MB, as before). The 80 MB mode it asked for until
then reboots the console's system at every launch: 23 s from HOME to the library, 9 s without. In
64 MB there's no room for a 32 MB game, so gpSP's cartridge is a 32 MB window of which only the 32 KB pieces in use are
real memory (17 MB of them in the release build, 13.4 in the bigger dev one), read off the SD card as they're asked for and the oldest dropped when they run out.
- **Whoever reads the ROM through a pointer asks for the bytes first** (`pk_rom_touch.h`: `pk_rom_touch`, `pk_rom_walk` for a
  scan; nothing at all on every other platform). `pd_rom_at` / `pd_rom_read`, `pd_lz77` and `pd_smol` do it themselves. A read
  nobody asked for is caught as a data abort and served, but never rely on it: the 3DS's kernel crashes when a
  higher-priority thread interrupts one being handed over (an Old 3DS, within 5,000 of them; 120,000 plain calls were fine).
- **After touching code that reads the ROM**: the sim with `PD_SIM_CORE=gpsp PD_SIM_PAGER_MB=13` runs the same pager and prints
  every "read nobody asked for" with where it came from: it has to be 0. On the console the dev link's `pager` counts them
  (`faults`), and `pagercap KIB` gives the next game a smaller pool, so pieces come and go within a minute.
- **A game's first start** finds everything it needs of the whole ROM in one pass (`host/pd_rom_scan.c`: SHA-1, CRC32, the art, the
  mixer, WILD ENCOUNTERS' switch, REUSABLE TMS, a hack's self-test), each search a step over 4 KB at a time, while a thread reads
  the next pieces from the card (`pager_ahead`). Unbound on an Old 3DS: 68 s before, 15 s now, under 2 s from the second start on (what
  was found is kept, `rom-art/<sha1>.*`). A new search of the whole ROM at a start goes in that pass, never one of its own.
  The one exception is a cart's own heroes and box, kept the first time it's played (`host/pd_makeover.c`'s `keep_own`, inside
  the start log's `helpers`): it needs to know the game first, and never runs on a ROM read on demand. Its searches were 24 s of a
  New 3DS's first start of Emerald (2026-12-24) until `pd_romart_find_all` got the art search's filter; what a ROM turns out not
  to have goes in its `looks` fact, or Japanese Emerald looked for its box at every start.
  `test/rom_scan_test.c` (in `make test-old3ds`) holds the searches' shortcuts to the plain way.
- armGBA and mGBA read a GBA game whole, so there they only fit one up to the pool's size (16 MB games in the release build); the app says so and names the fix.

**gpSP** (GBA CORE: GPSP, EXPERIMENTAL; `emu/pd_gpsp.c`, `emu/pd_gpsp_core.c`, `emu/gpsp.cmake`): bheppe's gpSP 3D
(GPL-2.0-or-later), AUTO's core on an Old 3DS: in the dev build's Old 3DS mode on a New 3DS (2026-11-20, LeafGreen in Oak's lab)
armGBA ran 36-42 FPS with 11-17 sound gaps a second, gpSP drawn with the game 52-55 FPS with 0-2. On a New 3DS
(2026-11-17, FireRed on Route 21 with the companion): 60 FPS, the game's own work 5.1 ms a frame against armGBA's 6.5-6.7, CPU 37%
against 46%; PC anywhere, FLY (scenic), WILD ENCOUNTERS, the battle buttons, states and the native mixer all worked there. Its
recompiler's caches are one heap block made executable in place (the patch's retro_init: MEMOP_PROT, as armGBA's jitmem.c,
made read-write again before it's freed): stock gpSP 3D maps them at a fixed address under 0x02000000, which this app's own
static data covers, and the first translated block crashed the console; refused, it runs its interpreter. A
libretro core like armGBA, behind the same kind of mGBA-shaped view (`pd_gpsp_core.c`: RAM, ROM, VRAM, and io / palette /
OAM copied after each frame, no renderer, so EXPAND takes the hookless path). gpSP's objects and our glue are linked
into one object whose only globals are `pd_gpsp.keep`'s names (its globals - `reg`, `ewram`, `retro_run` ... - clash
with armGBA's): `objcopy --keep-global-symbols`, Apple's `ld -r -exported_symbols_list` for the simulator.
`third_party/patches/gpsp-pokedaisy.patch` puts its cartridge in the arena (`gpsp_host_rom_arena`). Its recompiler's
caches (10.5 MB) live only while it runs; its static arrays and code cost every player ~3.8 MB of heap. The save file is
mGBA's layout (the save memory, then the 16-byte clock armGBA and mGBA keep, left as it was), written 15 frames after
the game's writes stop. Its renderer runs on a thread of its own (gpSP 3D's `video_thread.cc`: it records each line's
registers, palette and OAM and draws a few lines behind the game - the same picture, no frame later, so EXPAND and FREE
FLIGHT read a finished frame as ever), on the New 3DS's third core or an Old 3DS's system core at 80%, its frame hook
converting the picture there too; the dev build's `armgba/nothreads` keeps it on the game's core, and `pdlink stat`'s
`gp_render_us` / `gp_wait_us` give its last frame. gpSP 3D's deferred finish (a drawn frame not waited for when the next
are skipped) isn't used: everything after a frame here reads its finished picture at once. Calls into the game (pk_call:
PC anywhere, FLY, FREE FLIGHT, the bag's USE, TM teaching) run the function to its return on gpSP's interpreter, in the
recompiler's build too (the patch's `execute_arm_until`: stopped at the return address or a cap, the GBA's hardware not
run), every register put back after. gpSP ends a frame wherever its CPU is when the time is up - FireRed in its wait loop,
Emerald mostly mid-work - so a call first runs the game on to its wait (`gpsp_advance`: halted in VBlankIntrWait, or the
stack depth and PC most frames end at, the counts halved every 120 frames so the boot's screens don't decide it). The
native m4a mixer (`host/pd_mixer.c`) runs on it as on armGBA: the patch hands a Thumb BKPT to the host (`gpsp_bkpt`, from
the interpreter and from the recompiler through `arm_stub.S`'s `execute_bkpt_thumb`, which stores the cached registers
and goes on from wherever the hook left the CPU). Cheats are mGBA's own parser and cheat device over the mCore view
(`pd_gpsp_core.c`): RAM codes and ROM patches as on the other cores, but a master code's hook isn't put in (it would go
through mGBA's own CPU), so its set runs at the frame's end like any other. The H-blank shortcut is armGBA's too: the
patch's `gpsp_hblank_hook` asks `pd_gpsp.c` before raising the interrupt, the stock handler's flags set there and its 190
cycles taken from the CPU's next run (Unbound's battles, where it fires 228 times a frame: 410 us a frame on the
simulator's interpreter, 504 without; FireRed's and Emerald's scripted battles never turn the interrupt on). Checked in
the simulator
(`PD_SIM_CORE=gpsp`, gpSP's interpreter there; `PD_SIM_THREADED_VIDEO=1` its render thread): FireRed and Emerald boot
from their saves to the field with the companion, HUD and EXPAND right; the picture with the render thread equals the one
without, frame for frame (`framesum` over walking, the START menu, a state saved and loaded); an in-game save written,
then booted by both gpSP and armGBA to the same place; `make sim-test`'s scripts with `PD_SIM_CORE=gpsp`: seven of eight
pass with the mixer check on (`PD_SIM_MIXER_CHECK`, the default: the native mixer against the game's own on every mix,
2,500 to 7,700 mixes a script, none different), FireRed's battle failing late only because it counts on armGBA's random
rolls (its first move knocks the foe out on gpSP); with the native mixer alone (`-DPD_SIM_MIXER_CHECK=OFF`, as the console
runs) all eight pass, as on armGBA. `press-to-state` presses A every 41 frames (it was 40: all on one frame parity, which
FireRed's GEN 5 battle on gpSP, reading the keys every other frame there, never saw); the sim's `cheats FILE`: a
CodeBreaker RAM write, a set behind a master code and a GameShark ROM patch apply, and the ROM patch comes out again.
Not run on a console yet.

**Game Boy games** run on mGBA's core with three of its parts replaced, the submodule untouched (`emu/pd_gb_core.cmake` makes
patched copies in the build folder and fails the configure when a text it swaps has moved). Stock, an Old 3DS played Crystal at
36 to 45 FPS with about 14 sound gaps a second (2026-12-15, `pdlink stat`), a new refresh's work taking 14 to 26 ms.
`emu/pd_sm83.c` is the CPU: whole instructions at a time while nothing is due, everything near an event (and HALT, EI, DMA)
left to mGBA's own tick. `emu/pd_gb_sound.*` is the sound: a channel is worked out only where its output changes, and the
high-pass filter runs at the DSP's rate; the app takes the samples itself (`pd_gb_sound_read`), so **both** entries of
`gb/audio.c` in mGBA's source list have to be the copy (`gba/CMakeLists.txt` lists it a second time): with one left stock the
linker took that one and every Game Boy game was silent. `emu/pd_gb_draw.inc` draws the background a tile at a time. An Old
3DS also skips pictures to keep the game's speed, as it does for the GBA cores (`catchUpMax`). `make test-gb-core` runs them
beside stock mGBA on every Game Boy ROM in `GB_ROM_DIR`: registers, clock, memory, channels and picture equal every frame, the
sound compared in dB. It isn't a check that the 3DS app plays sound: listen on the console after touching the build.

**The screens' job** ends in `C3D_FrameEnd(0)`, which cleans the cache over the whole 8 MB of linear memory. Leaving that out
(`GX_CMDLIST_FLUSH`) hung an Old 3DS's GPU on the first frame, and cleaning citro3d's and citro2d's own blocks alone saved nothing
(4.5 ms against 4.7), so it stays.

**mGBA on GBA games** (the comparison above): half of a frame on a New 3DS is the game's own sound mixer, the m4a
engine's `SoundMainRAM`. `host/pd_mixer.c` runs it natively:
a BKPT over its first instruction in IWRAM hands it to C, on every ROM that carries the stock routine (106 of the 136 GBA ROMs the app
knows, found by its CRC, and only once the copy in IWRAM is that code). Every sim run does both on the same state and compares every
byte (`mixer` in a script, `make sim-test`). Saved states never hold the hook. Unbound (both builds), Odyssey and Rocket Edition run
ipatix's self-modifying high-quality mixer in its place, ported the same way (`hq_*`), down to its skipped multiplies. GS Chronicles
runs another build of that one; Amethyst, Dreamstone Mysteries and Wishes of Tomorrow variants of the stock one: those stay emulated.

Sound plays at the DSP's own 32728 Hz, a sample out for a sample in. A game under full speed can't make its sound in time, so the
channel's rate follows how fast the chunks arrive (`audio_follow` in `ctr/main.c`): the music slows with the game rather than breaking
up, down to 85%, and is back at exactly 1 at full speed. `stat` on the dev link reports `gaps`, `drops` and the `rate`, with where a
frame went (`run_us` the game, `wait_us` its renderer, `wide_us` EXPAND, `snap_us` the snapshot), and the companion's `redraws`
with the slowest (`redraw_worst_us`). A redraw runs between two game frames, so it's paid in frame time: about 3.5-7 ms on a
New 3DS (a 320 x 240 x 4 memcpy alone is 1-1.8 ms there; a desktop is ~150x faster, so judge screens against each other with
the simulator's `bench N`). Boxes paint each frame layer once (`pd_canvas.c`'s rings), text is clipped a row at a time with its
shadow in one pass, and PARTY's scaled cards are kept until the party, cursor or look changes. GEN 5's ball screens are kept
as runs of one colour a row (drawn again with writes only) and drawn a row at a time: columns of fills missed the cache on
every pixel, 42 ms a redraw before, about 4 ms now.

## Controls

| | |
|---|---|
| A / B / START / SELECT / L / R / D-pad or circle pad | the GBA's buttons |
| Touch screen | the companion |
| Y | QUICK MENU (the circle pad aims the ring) |
| X | on the field: the buttons go to the companion, a silver strip on the game pointing down at it (L / R step its tabs, the D-pad and A its cursor; X, START, or B with nothing left to go back from bring them back). Elsewhere companion back |
| ZL (New 3DS) | previous companion tab |
| ZR (New 3DS) | fast-forward while held |
| START on the library | quit to the Homebrew Launcher |
| SELECT on the library | the next page: GAMES, SAVE EDITOR, TRADE SAVES, SETTINGS |

## Installing on a 3DS

The step-by-step guide for players is [INSTALL.md](INSTALL.md), in every language the app has: [日本語](INSTALL.ja.md),
[한국어](INSTALL.ko.md), [Français](INSTALL.fr.md), [Deutsch](INSTALL.de.md), [Italiano](INSTALL.it.md),
[Español](INSTALL.es.md), [Português (Brasil)](INSTALL.pt-br.md), [Português (Portugal)](INSTALL.pt.md) (the manual's
`docs/manual/3ds.md` and its translations, also on pokedaisy.com/docs/3ds/). In short: a 3DS with custom firmware
(Luma3DS) and the Homebrew Launcher; `pokedaisy.3dsx` in `sdmc:/3ds/` (or `pokedaisy.cia` installed with FBI, for the HOME
Menu: each release's notes have its QR code, `.github/workflows/3ds.yml`); your own `.gba` / `.gb` / `.gbc` files (and any
`.sav` with the same name) in `sdmc:/pokedaisy/roms/`; the DSP firmware dumped once for sound (`sdmc:/3ds/dspfirm.cdc`,
Rosalina's Miscellaneous options > Dump DSP firmware), without which the game runs silent. `make docs-shots` renders the
guide's screenshots (`desktop/pd_docs_shots.c`: the library over made-up file names).

## Running it without a 3DS (Azahar)

[Azahar](https://azahar-emu.org) (Citra's successor) runs `.3dsx` homebrew on
a Mac, Windows or Linux.

1. Install Azahar (macOS: the `.dmg` from its releases page). In its settings,
   turn on **Enable New 3DS mode** (System) - the port targets the New 3DS.
2. Build the app: `cd 3ds && make 3ds` (Docker Desktop running) gives
   `ctr/pokedaisy.3dsx`.
3. **File > Open Azahar Folder**, then in `sdmc/` make `pokedaisy/roms/` and
   put your `.gba` files there (a `.sav` beside one with the same name is used).
   No ROM handy? `make decomps fixture-roms` makes test ROMs: the
   `build/fixture-*-rom.gba` ones open every tab (the trainer battle is
   `fixture-emerald_trainer-rom.gba`).
4. **File > Load File...** and pick `pokedaisy.3dsx`. The mouse is the stylus
   on the bottom screen.

Azahar's default keys (Emulation > Configure > Controls to change them): A =
`A`, B = `S`, X = `Z` (next companion tab), Y = `X` (companion back), START =
`M`, SELECT = `N`, L / R = `Q` / `W`, ZR = `2` (fast-forward), D-pad =
`T` `F` `G` `H`, circle pad = the arrow keys. Azahar plays sound without the
DSP firmware. It shows that things work, not how fast they'll run on a console.

## A dev build over Wi-Fi

`make 3ds-dev` builds `ctr/pokedaisy-dev.3dsx`, kept apart from the real one (`sdmc:/pokedaisy-dev/`, title
"PokeDaisy [DEV]"), with a small link (`ctr/devlink.c`, TCP 17498, a UDP beacon on 17499) that `tools/pdlink.py`
talks to: `find`, `ping`, `stat`, `log`, `put` / `push` / `get` / `ls` / `rm` (only under `sdmc:/pokedaisy-dev/`),
`press`, `tap`, `drag`, `shot`, `leave`, `restart`, `launch`. Start it once from the Homebrew Launcher (press Y
there for its netloader and send it with `3dslink`, or copy it to `sdmc:/3ds/`), then `tools/pdlink.py find`. Its port
17491 can take a while to open after Y, so retry `3dslink -a IP`. `push` puts the build in `sdmc:/3ds/` too, and games go
in `roms/` (a new one shows after `restart`). `sd/...` reaches the SD card's root for setting up other homebrew (never its
`Nintendo 3DS` / `luma` folders or `boot.firm`), and `cia` installs a CIA already on the card the way FBI does (a DSiWare
title to NAND): TWiLight Menu++ for the DS games was put on that way. Never in a release build.

## The simulator

`make sim` builds `build/sim/pd_sim` (`desktop/sim/`): the real session (`host/`) and companion over the real mGBA,
with no 3DS code, from a script of `run`, `press`, `quick`, `tap`, `hit ID`, `hits`, `shot`, `wild`, `wait-state`,
`press-to-state`, `poke`, `peek`, `cheats FILE`, `state`, `expect`, `aspect`, `screen`, `dark`, `theme`, `gen5` / `onetap` / `noinfo` /
`infofirst` (BATTLE STYLE, ONE-TAP MOVES, BATTLE INFO, BATTLE VIEW), `gameplay TMS TEXT EVOS` / `nuzlocke` / `scenespeed SCENE N` / `tab N` / `options` (GAMEPLAY's switches, a tab by number, and what this game has of them), `charging 0|1`, `script HEX` (script bytes run by the game: a warp),
`teach SLOT INDEX MOVE` (the game's SetMonData), `flash` (FLASH picked), `idle detect|remove|ignore` (mGBA's busy-loop
skipping; the console uses detect), `trace N [KEYS]` (N frames one by one, each with its tick, game, EXPAND, snapshot and companion redraw in us and EXPAND's scene; PD_TRACE_US hides the ones under it), `timeframes N` (the session's and a bare runFrame's cost a frame; PD_SIM_THREADED_VIDEO=1
puts the renderer on a thread of its own, as on a New 3DS), `bench` (times the companion's redraw). `make sim-test` runs
`test/sim_*.txt` on FireRed and Emerald (`ROM_DIR`, `SAVE_DIR`), `make sim-test-gb` the Game Boy script on Yellow; saves
are copied first, never written.

## Game data from the app

```sh
cd ui-preview && gradle gameExport -PgameExport -Proms=<ROMs folder> -Pout=<dir>
python3 3ds/tools/gen_games.py <dir>
```

`src/render/GameExport.kt` runs each ROM through the app's own detection (with `-PgameExport` the core is a stub
answering from the file) and writes what it picked: the config, the tables, the palettes, every theme's windows,
which art it wants. `gen_games.py` turns that into `core/pd_games_gen.c`. A new game or a changed table: run both. With only
some of the ROMs at hand, export those and use `gen_games.py --add <dir>`: their rows join the table and
every other game's stays (delete a row to have it written again).

A game's own config comes from `gamedata/targets/3ds.toml` and its row from `KNOWN_ROMS` / `GB_ROMS` in `core/pd_game.c`.
`make test-hack-reads` (the ROMs, and the RAM fixtures in `FIXTURES`, several folders with ':' between) then reads it: add a
line there with what the app's decode test expects.

## Building and testing

Everything runs in Docker, so it works the same on a Mac or a cloud session.

```sh
cd 3ds
make decomps       # pret's FireRed rev 1 / Emerald, = retail (below; optional)
make preview       # the companion from the RAM fixtures -> build/shots/*.png
make library-preview  # the library on real ROMs and saves (read, never written) -> build/library-shots/*.png
make test-save     # the save tools' core on real saves
make 3ds           # ctr/pokedaisy.3dsx (devkitpro/devkitarm image)
make cia           # + ctr/pokedaisy.cia (tools/make_cia.sh: makerom and bannertool on the PATH; cia/pokedaisy.rsf)
make fixture-roms  # build/fixture-*.gba test ROMs (below)
make azahar-test   # the .3dsx in the Azahar 3DS emulator -> build/azahar/*.png
make azahar-battle-test  # BATTLE in Azahar, a trainer battle -> build/azahar-battle/
make tables        # regenerate core/*_gen.c and ctr/icon.png from the app
```

- **`make preview`** is this port's ui-preview: `desktop/pd_preview.c` reads a
  fixture's `ewram.bin` / `iwram.bin` (`test-fixtures/resources/fixtures/`) and
  drives the companion with taps found by hit id - a pressed slot, a summary,
  BATTLE, BAG (an item, a drag, the next pocket), SETTINGS, a pick-list, a
  confirm, MAP (a tapped tile, the blink, PLACES), POKéDEX (scrolled, an
  entry, the next, the other dex), GUIDE (the notice, every page, a hint and
  its answer), BATTLE's INFO and SUGGESTIONS, the TRAINER CARD (blinked, mid-flip,
  the back) - drawing each as the 3DS's two screens. It also renders each card
  whole and prints the CRC32 `TrainerCardTest` pins: FireRed's `d62339db` /
  `045996a2` and Emerald's `f3e14960` / `74484c21`, the cards that matched the
  games' own screens pixel for pixel, come out the same here. There's no retail trainer-battle fixture, so the preview makes one
  from the wild battle (`emerald_de_battle`): three of the player's Pokémon
  copied into gEnemyParty beside the wild one, the trainer flag set; then the
  first faints and the trainer's next pick is set, and the last slot is
  tapped (`-trainer*` shots). That RAM is kept as
  `build/fixtures/emerald_trainer` for `make fixture-roms`. No emulator: look at
  every UI change here. `PD_PREVIEW_HITS=1` also prints each shot's tap
  targets, for writing the Azahar steps.
- **`make decomps`** (`test/build_decomps.sh`; git, a C compiler, libpng and
  devkitARM) builds pret's pokefirered (rev 1) and pokeemerald at pinned
  commits into `build/decomps/` and checks they match the retail SHA1s. The
  tabs that read the ROM need one; the preview passes them in when they're
  there (or `make preview FR_ROM=... EM_ROM=...`). Never commit them.
- **Fixture ROMs** (`test/fixture_rom.c`) are a few lines of GBA homebrew that
  copy a fixture's RAM into the GBA and idle, with FireRed's or Emerald's game
  code in the header. The companion can't tell them from the real game, so the
  whole app can be tested without a Pokémon ROM. They hold no game code or
  data, only the fixture's save state. With the decomps built there's also
  `build/fixture-*-rom.gba`: the same written over the decomp's ROM (its
  first ~300 KB, game code the loader never runs), so MAP / POKéDEX / GUIDE
  find the game's tables and art - derived from a game ROM, so build/ only.
- **`make azahar-test`** boots the real `.3dsx` in Azahar (the
  `linuxserver/azahar` image, on Xvfb) on the FireRed fixture ROM and taps
  through it like a player: game list, PARTY, BAG, SETTINGS, each SCREEN mode,
  fast-forward, a save state and loading it, MAP, PLACES, POKéDEX, GUIDE (on
  the `-rom` fixture when it's built) - screenshots in `build/azahar/`,
  and the emulated SD card (states, backups, settings) in `build/azahar/sd/`.
  Azahar shows that it works, not how fast: speed has to be measured on a
  console. **`make azahar-battle-test`** does BATTLE the same way on the
  trainer battle: INFO with the FOE TEAM, SUGGESTIONS, foes tapped.

## DS games (experiment)

DS games are listed in the library (`.nds` in `sdmc:/pokedaisy/roms/` or in TWiLight Menu++'s `sdmc:/roms/nds/`, which the
library keys as `@nds/<file>`) but never run in the port: **PLAY** hands the cart to TWiLight Menu++ and the app exits.

- **Launch** (`ctr/twl.c`, `core/pd_twl.c`, `test/twl_test.c`): `twl_launch` edits `sdmc:/_nds/TWiLightMenu/settings.ini`
  (`[SRLOADER]`'s `AUTORUNGAME`, `ROM_PATH`, `PREVIOUS_USED_DEVICE`, `LAUNCH_TYPE`: every other line kept as it was),
  keeps the player's file once as `settings.ini.pokedaisy-backup`, writes the four keys' old values (or that a key wasn't
  there) to `sdmc:/pokedaisy/twl_autorun_restore.txt` before the ini changes (an earlier launch's file is kept), writes the
  ini as `settings.ini.new`, reads it back and renames it over, then jumps to TWiLight Menu++'s title
  (`APT_DoApplicationJump`, else `NS_RebootToTitle`). `twl_restore` puts all four back (a key PLAY added is taken out)
  when PokeDaisy next starts. The save TWiLight Menu++ will use is copied into `pokedaisy-backups/` first (newest 10), as
  every GBA start does. Quitting the game from nds-bootstrap's in-game menu (L + Down + SELECT) goes to the HOME
  Menu; PLAY keeps the game in `sdmc:/pokedaisy/twl_return.txt`, so PokeDaisy's next start opens its page with the save
  read again. A failure is a notice on the library's top screen (translated through `pd_tr`, lines in
  `tools/tr_3ds.txt`).
- **Languages**: the page reads English, French, German, Italian and Spanish carts. Japanese and Korean ones
  (`pd_ds_code_readable`) show and PLAY, but their page says the save can't be read: their names need kana and Hangul,
  which neither the Western charmap here nor the port's font has, and their HG / SS text banks are numbered apart
  (NdsArt.kt's `NAMES_HEARTGOLD_JA` / `_KO`).
- **The page** (`core/pd_library_ds.c`, A on a DS game): PLAY / PARTY / BAG / DEX / TRAINER / BOXES, opened and freed with
  the page. BAG shows the game's own pockets (L R, ◀ ▶; Gen 5 has five), DEX the National list (a ball for caught, a ring
  for seen, unseen names hidden) with its counts; the save's bag pockets and Pokédex bits are read beside the party. The
  top screen's PLACE (and PLAY's "Saved in") is where the game was saved: the save's map header / zone named by the
  cart's place names through the app's map -> place tables (`core/pd_ds_art_tables.h`, `tools/gen_ds_icon_pals.py`).
  The **save** is read by `core/pd_save_ds.c` (HeartGold / SoulSilver, Platinum, Diamond / Pearl: the two copies and
  their footers, CRC16, the shuffled and XOR-ed 136-byte records, the party's extra 100 bytes, trainer block with badges
  and play time at +0x22 / +0x24 / +0x25 as in PKHeX's `SAV4`), and Black / White, Black 2 / White 2 (`SAV5`'s layout: a 0x24000 / 0x26000 save in two equal copies, a CRC16 per block, the 24 PC boxes at
  0x400 and a 220-byte party record; play time is hours and minutes, the Unova badges one byte beside the money), found at `<rom folder>/saves/<name>.sav` or beside the ROM
  (`lib_read_ds_save`, read only). The **cart** is read in place by `core/pd_nds.c` (file system, NARC, message files) and
  `core/pd_ds_art.c` (species / move / item names (Gen 5: species 1..649), the party icons, each species' growth rate from the personal data, which
  with the Gen 3 experience tables gives a box Pokemon's level): a few small reads per game, nothing bundled. The top
  screen of a highlighted DS game reads the same save and cart lazily once the cursor rests (`read_ds_info`).
- **Tests**: `make test-ds-save test-ds-art test-twl` (env `PD_DS_SAVE`, `PD_DS_ROM`, `PD_DS_GAME`,
  `PD_DS_PLAYTIME`; the ROM and save tests skip without them), and `build/pd_library_preview` with `PD_DS_ROM`,
  `PD_DS_SAVE` and `PD_DS_OUT` draws the page's PNGs (keep them outside the repo: they hold the cart's art).
- **Running them in the app** (the spike, docs/plans/3ds-ds-games.md): the dev build links DSperate's core (`ds/`,
  `ds/dsperate.cmake`: interpreters, no recompiler, its fixes on a copy of the submodule's files) behind `pdlink dsbench`
  (`ctr/dsbench_dev.c`; `pdlink leave` stops it between frames). HeartGold's field on a New 3DS: 225 ms a frame (4.4 FPS),
  every frame equal to the desktop's (`ds/pd_dsbench_host`, the same code); the ARM9 interpreter is two thirds of it, the
  3D a fifth. The core needs ~70 MB: its big buffers borrow the GBA's ROM buffer while it runs (`ds/pd_ds_maps.c`).

## Layout

| Path | What |
|---|---|
| `core/` | Portable C, no platform code: game detection (`pd_game`, the app's `NativeConfig` addresses), the snapshot reader (`pd_snapshot`: party, battle, bag, money, place - ports `Gen3Mon.kt` / `readNativeTelemetry` / `readNativeBag`), the canvas (`pd_canvas`: pixel-stepped corners, layered OPTION frames, GBA-shadowed and wrapped text, drawn cursors), the companion (`pd_ui.c` frame + `pd_ui_party` / `_battle` (INFO, SUGGESTIONS, FOE TEAM) / `_bag` / `_map` / `_guide` / `_dex` / `_settings` / `_widgets`), the ROM readers (`pd_romart`: `RomArt`'s scan - every blob of the game in one pass, its offsets kept per ROM in `rom-art/<sha1>.art` so a start reads them back instead (a 32 MB hack's pass cost 3.6 s), each CRC-checked again; `pd_party_art`: the party's slot art and backdrop; `pd_map`: the region map and heads, `RegionMapModel`'s pick, `PlayerMapTile`; `pd_dex`: the dex tables and front pics; `pd_guide`: `GuideRom.kt`'s bosses, teams and wild tables), the party icons (`pd_icon`: `DecompIconSource`'s tables), the TRAINER CARD (`pd_card`: `readTrainerCard` + `TrainerCardArt`; `pd_ui_card`), the library (`pd_library*`: its games and pages, the touch screen, the top screen, the save tools, the card a session leaves), the save file (`pd_save`) and the settings file (`pd_settings`) |
| `core/*_gen.c` | Generated: names / moves / type chart / map sections / item text / gender ratios from the app's Kotlin tables (`tools/gen_tables.py`), the ROM art's fingerprints (map and card) and the cursor grids (`tools/gen_map_tables.py`), the guides and area data (`tools/gen_guide.py`), Pixel Operator as a 1-bit font plus drawn ♂ ♀ and the companion's small pixel font (`tools/gen_font.py`, needs Pillow) |
| `ctr/` | The 3DS host: `main.c` (game loop, ndsp audio, HID, files, states), `gpu.c` (citro2d: the game and canvases written into textures in the GPU's tiled order, drawn as quads), `host.c` (the heap split, the ROM buffer, the log, what armGBA's 3DS code asks of its frontend), and the CMake build against the armGBA and mGBA submodules |
| `emu/` | armGBA behind mGBA's `struct mCore` (`pd_armgba*.c`), the dispatch to whichever core runs the game (`pd_dispatch.c`), no Game Boy side in armGBA (`gb_none.c`), and its build (`armgba.cmake`) |
| `host/` | What a running game needs on any host: the session (`pd_session`), USE / GIVE / TAKE and the PC's moves (`pd_items`), the Game Boy games' field actions through the Linux host's `linux/gb_field.c` |
| `desktop/` | The preview tool, its small PNG writer and the simulator (`sim/`) |
| `test/` | The fixture ROM, the decomp build and the Azahar script |
| `tools/` | The generators |

Keep in sync with the app: `core/pd_configs_gen.h`'s addresses are generated from
`gamedata/` with the app's (`make gamedata`; `gamedata/targets/3ds.toml` picks what
this port reads), `pd_snapshot.c` mirrors `Gen3Mon.kt` / `readNativeTelemetry`,
and the tables are regenerated (`make tables`) whenever the app's change.

GPU notes (found in Azahar): textures are written by the CPU straight into
linear memory in the tiled order, top row first (v = 1). Display transfers into
textures came out upside down, and into VRAM textures rotated, so they're
not used; nor is render-to-texture.

## Hardware

- **New 3DS / New 3DS XL / New 2DS XL** (804 MHz, 256 MB): the target; the app
  turns on the faster clock (`osSetSpeedupEnable`).
- **3DS / 3DS XL / 2DS** (268 MHz, 128 MB): not tried on one yet, only on a New 3DS playing one (below). There the app
  borrows the system's core (core 1, 80% of its time, `host_core1_take` in `ctr/host.c`; 30% while the app is in the
  background, as gpSP 3D does it) for the screens' draw thread (`ctr/gpu.c`), so the game no longer waits for the refresh
  itself, and for armGBA's renderer, run One Frame Late (`pd_armgba_host.lateVideo`, host.c's `renderThreadHostCreate` in
  place of jitmem.c's, which kept it off an Old 3DS): drawn in step there, the game waited on it a third of each second.
  A late picture is a frame behind the game's memory, which EXPAND's margins can't be (the middle split from them at the
  seam while walking), so a game started in EXPAND keeps the renderer on the game's core; an Old 3DS's first start is
  SHARP 1.5x for that. Fades, FREE FLIGHT's bird and a held battle frame are a frame off at worst. A game that falls a
  refresh or two behind runs the frames it owes undrawn next loop, two at most (`pd_input.catchUp`, main.c's
  `behindTicks`), so it and its sound keep closer to full speed while the picture skips; a New 3DS keeps every frame
  drawn. While a game runs the log waits in memory (`host_log_hold`): gpSP 3D's Old 3DS freezes were its log written to
  the SD card mid-game. Measured 2026-11-17 on FireRed's Route 21 at SHARP 1.5x, game frames a second / shown / sound:
  before (everything on the game's core) 22-27 / all / its 85% floor, ~19 gaps a second; the draw thread on core 1 30 /
  all; the renderer on core 1 in step 36 / 12; on the game's core with up to two frames skipped 45 / 15 / full rate, ~10
  gaps; the renderer on core 1 late with up to two skipped (the default) 52 / 18 / full rate, 0-3 gaps; late without
  skipping 33 / all / 85%. armGBA's own code is what's slow at 268 MHz: no full speed yet. The dev build plays an Old 3DS
  on a New one with `sdmc:/pokedaisy-dev/old3ds` (no 804 MHz mode or L2 cache, no third or fourth core): close to one,
  not the same (its memory and GPU stay a New 3DS's); `catchup` (holding 0, 1 or 2) sets the most frames skipped, `draw0`
  keeps the drawing on the game's core, and `armgba/nothreads` armGBA's renderer. `pdlink stat`'s `skipped` and
  `draw_core` say what it did.

## Next steps

- Run it on a New 3DS: measure the frame time per screen mode, check the texture orientation, the overlay's byte
  order, sound and save writes on hardware.
- The list under "What works": the Game Boy games' DEX and GUIDE first.
