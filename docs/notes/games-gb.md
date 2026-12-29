# Game Boy and Game Boy Color games

**Game Boy / Color (Pokémon Yellow first)**: mGBA's GB core is on (`M_CORE_GB`; `pk_gb_config` turns
SGB borders off so Red/Blue/Yellow give 160x144, not 256x224); `pkPlatform()` / `RomIdentity.isGameBoy`
(the header logo at 0x104) tell the platforms apart, and every GBA-only path stays off for GB: `pk_call` /
park / `pkRomCode` return early, the engine's watchers (`EmulatorEngine.gba`), FF music
renders, `RomArt` / `RomRegionMap`; the stage takes the core's aspect (10:9) and the touch pad drops L/R.
RetroAchievements identifies GB carts too (console 4, or 6 for a Color-only cart; RA's GB memory map).
A GB cart is bank-switched, so the Poller hashes it through `pkRomRead` (the cart buffer), not the bus.
Yellow's addresses are pret/pokeyellow's symbols - its build is byte-identical to retail, so build it
(rgbds 1.0.3 in Docker) for `pokeyellow.sym` rather than guessing (Red/Blue's WRAM is Yellow's + 1).
`Gen1Reader.kt` reads WRAM (big-endian party_struct / battle_struct, internal species -> Dex number via
PokedexOrder); tables from `scripts/gen_gen1_tables.py` in the game's own ALL-CAPS. **The look is the
game's** (the user's rule: match it even with fewer colours): `Gen1Art` rebuilds the font (8x8 1bpp
FontGraphics -> a TrueType file, `BitmapTtf`, Pixel Operator's 100-unit pixel; `LocalGameFont` from
CompanionScreen makes every `GbaText` use it), the party icons (MonPartySpritePointers into a virtual
VRAM, mirrored halves, the GBC party menu's white / yellow / black), the town map (CompressedMap RLE,
CGB PAL_TOWNMAP) and the player's town-map sprite into rom-art; `OptionColors` / PlatinumButton /
`YellowPartyPalette` / `YellowBag` / `MapLabelStyle.GEN1` switch to Gen 1's black-on-white windows (the
text box's double line) while YELLOW runs. Headless: `mgba_dump`'s `dump` writes `wram.bin` (C000-DFFF)
+ `hram.bin` for a GB core, which `FixtureMemoryReader` loads; a wild battle = poke wCurEnemyLevel
(0xD126) and wCurOpponent (0xD058, an internal species index) on the field.

**Yellow, round two**: `pk_gb_config` reloads options one by one (`reloadConfigOption`): a whole
`mCoreLoadForeignConfig` left the GB core's volume at 0 (Yellow was silent). It sets the volume to 0x80 (`PK_GB_VOLUME`,
2026-10-28, r/PokeDaisy's "crushed" Gen 1 / 2 sound): at mGBA's 0x100 the GB mixer overflows its int16 in loud passages
(Crystal / Yellow clipped headless; at 0x80 the peak is ~28,700 and the music about FireRed's loudness). That wasn't the
crackle players kept hearing (GitHub #269 / #327, 2026-10-29): mGBA 0.10.5's GB core resamples through a blip_buf hookup
whose 48 kHz output has sudden level drops of up to 25,000 (~4 a second in Crystal, 2.4 in Yellow; its own 131 kHz samples,
newer mGBA, Gambatte and SameBoy: 0 - 0.5). So both cores take the raw samples from the stream's `postAudioFrame` and
resample them themselves (`pk_gb_audio.c`, also in mgba_dump: `gbaudio 0` records mGBA's own path); never read a GB core's
`getAudioChannel` (the desktop's mGBA core and its STEADY recorder go through it since 1.7.2: `gb_sound_frame`, `pd_ffmusic.c`'s `frame`). STEADY clips recorded before that kept the crackle in FF: a Game Boy game's are recorded again when its sound
changes (`FfMusicCache`'s `GB_SOUND` stamp, bump it). Count pops by peaks over 4x the RMS on level-matched 90 s recordings, and listen. Debug builds record what
the AudioTrack is given (`EmulatorEngine.audioTapDir`: an `audio_tap` file in `files/debug/` -> `audio-tap.pcm` / `.txt`, 30 s).
Never tile a 1px backdrop
(`GameBackdrop` draws tiles one by one: Yellow's white was ~53,000 draws a frame, 77 ms on the
RenderThread) - it's stretched once now. A game font is set larger (`LocalGameTextScale`, Gen 1 9/7) except
where layouts are sized to the line (`rememberGbaTextMetrics(gameScaled = false)`: battle INFO / SUGGESTIONS), and drawn
condensed (`LocalGameFontWidth`, Gen 1 0.75: `GbaText`'s scaleX, rounded per size so a font pixel stays whole screen
pixels wide - 4 tall -> 3 wide). Its black-on-white settings get group titles as a black band (`OptionColors.groupTitleFill`).
Tab, button and battle-button labels are bold there (`GbaText(bold = true)` / `gameBoldLabels()`: a second copy
half a font pixel right - its strokes are 1px), the party slot's name and level a slot pixel per font pixel; its moves
are the other games' 2x2 grid (the game lists them in a column; `selectMove` steers either way).
STATES: a slot's thumbnail write time comes with the list (`StateSlots.Slot.thumbModifiedMillis`) and a SAVE / LOAD
re-lists a few times over ~2 s - an unchanged Slot skips its card's redraw, so a file time read in the card went stale.
SETTINGS keeps its page / row / scroll across tabs (`SettingsUiState`, held by CompanionScreen); with STATUS BAR >
COMPANION its HOME title window is dropped (the bar already shows the game and battery). HOME's title is SETTINGS.
The Gen 1 look only applies while a game is up (`OptionColors.inGame`, set by the activities' onResume): `activeGame`
stays YELLOW after closing it, and the Library once kept Yellow's windows. Gen 1's telemetry frame counter is the play
time (STATES re-lists on it; a constant 0 left new thumbnails unseen until the tab was reopened).

**Yellow in German, French, Italian and Spanish (2026-10-14)**: the European carts (`GEN1_YELLOW_DE` .. `_ES`, by hash in
`gen1ConfigFor`) are English's code with their own text: RAM is English's + 5 bytes from wBattleMon (0xD018) up, identical in
all four; menu / tile map / audio RAM didn't move. `scripts/port_gen1.py` maps pokeyellow.sym's symbols into a cart by the
English code that uses them (build pokeyellow in Docker for the .sym: rgbds 1.0.3); every table is then checked by contents
(`gen_gen1_tables.py yellow_<l>` asserts the shared ones are English's bytes). Their names come as a `GameText` keyed by the
CGB manufacturer code (APSD / APSF / APSI / APSS: `Gen1Config.gameCode` / `language` feed `romGameCode` / `romLanguage`, so AUTO
language follows the cart). Two charsets (`Gen1Charset`: German / French, Italian / Spanish) replace English's 'd 'l 's 't 'v 'r 'm
tiles with accented letters; each language gets its own font file (`Gen1Art.yellowFont`), the icons / town map / player are
English's pixels (`YellowEuropeDecodeTest`). Dex pages are metric ("0.4m", `Gen1DexTables.metric`: dm 1 byte + hg 2 before the
text pointer). The battle menu's cursor columns (`battleMenuLeftX` / `RightX`) and words (`gen1BattleMenuWords`) are per
language. The English save loads in all four, but French / Italian / Spanish keep the map header's text / script pointers
elsewhere, so their boot scripts (`native-capture/boot/yellow_<l>.txt`) poke the cart's own 10-byte header for the save's map
before CONTINUE goes on (else the map hangs; Spanish happened to survive). No item descriptions there (ours are English).

**STEADY FF music on Gen 1** (`Gen1MusicRenderer`, `Gen1Music`, `Gen1LoopWatch`): a song is (wAudioROMBank, the first
music channel's wChannelSoundIDs) - ids repeat across banks. The render core boots ~10 s, parks its main loop on a `jr @`
(`pkRenderGbPark`; Yellow 0x1757, the operand of a `jp z` - never a real jump target) and calls PlayMusic (a = id, c = bank,
`pkRenderGbCall`, interrupts held off); the VBlank handler runs the sound engine by itself. The loop is where the music
channels' state (command pointers, return addresses, note delay / loop counters) first repeats an earlier frame's; a state
that stops changing = a fanfare that ended. Checked headless with mgba_dump's `gbpark` / `gbcall` / `gbloop` (wild battle
31.3 s loop after 13 s, Route 1 22.9 s) and on the Thor. Battle controls: `readGen1BattleInput` (which menu waits = the filled ▶ tile at the
cursor in `wTileMap`; FIGHT/PkMn over ITEM/RUN, moves one list) feeds `BattleInputController.gen1`, which steers
from the read cursor; `Gen1ActionButtons` / `Gen1MoveList` draw them. Pokédex: `Gen1Dex` reads the cart bytes
(`Gen1Dex.rom`), `Gen1Pic` is home/uncompress.asm ported (verified on Pikachu), `POKEDEX_YELLOW`.

**Pokémon Crystal (Game Boy Color, Gen 2; 2026-10-14)**: rev 0, rev 1 and Australia (`CRYSTAL_SHA1S`, `GEN2_CRYSTAL`,
`GameKind.CRYSTAL`) - pret/pokecrystal builds all three byte for byte (rgbds 1.0.4 in Docker, `$DECOMPS/pokecrystal`) and
they share every RAM address and table the companion reads. Gen 2 code lives in `Gen2*.kt` (`Gen2Reader`, `Gen2Art`,
`Gen2Dex`), tables from `scripts/gen_gen2_tables.py crystal` (checks the three ROMs agree). **WRAM bank 1 is read by
bank**: the game switches D000 to other banks mid-frame (a bus peek of wBattleMode read 0 in a battle), so D000-DFFF
addresses are `wramx(1, addr)` = 0x1Dxxx, which `pkReadBytes` (`pk_gb_read_banked`) and `FixtureMemoryReader` (mgba_dump's
`wramx.bin`, all 8 banks) resolve to that bank; a C000-CFFF address is a plain bus read. The look is Yellow's (`isGameBoyGame`:
OptionColors' black-on-white windows, white backdrop, condensed game font) with Crystal's own font, red party icons, HP colours,
PACK and its blue checks, the POKéGEAR's Johto / Kanto maps (landmark coords = the icon's centre in screen pixels). The user had
no Crystal save: one was played headless in rev 1 with mgba_dump's `savestate` / `loadstate` (Poké Balls and a BERRY poked in -
the `crystal` fixture's README) and written to RetroArch's saves under each release's name; it loads in all three. Gen 2 can
miss a one-frame press outside its menus (hold 3 frames headless); the battle menus take the controls' one-frame presses.
Battle controls ride the Gen 1 path (`battleGen1Menus`): `readGen2BattleInput` reads `_2DMenu`'s cursor and checks the ▶.
STEADY FF music runs on Gen1MusicRenderer with Crystal's tables (`GEN2_MUSIC_CRYSTAL*`: the song is the playing channel's
MusicID, never the stale `wMusicID`; each recorded after PlayMusic(0), since `_PlayMusic` leaves unused channels playing the
last song). Crystal Clear, Gold / Silver and Polished Crystal have tables too (GitHub #390; `crystalClearMusic`, `goldSilverMusic`,
`polishedCrystalMusic`: Polished's channel struct is its own, `musicIdBack` 7); Prism's sound wrappers match none of them, so it stays SPED-UP. No GUIDE, CARD or trainer-battle fixture yet. The POKéMON switch: see the switch
paragraph's Game Boy part (`GbPartySwitch`).

**PC anywhere, FLY and WILD ENCOUNTERS on the Game Boy (2026-10-18, Red, Blue, Yellow in five languages, Crystal)**:
`GbField.kt`, each the game's own way in (no GBA calls exist there; Gen 1 = `GbField.Gen1`, a config per cart): Crystal
queues a map script (RunMemScript's wMapReentryScript*: PCScript, or FlyFunction.FlyScript after wDefaultSpawnpoint) and
holds wWildEncounterCooldown; Gen 1's PC is the PC tile's routine called through Bankswitch from the overworld loop
(`pk_gb_field.c`'s `pk_gb_call_at`, `MgbaCore.pkGbCallAt`; mgba_dump's `gbcallat`), its FLY the town map's warp flags,
its encounters the map's rates held at 0 (put back from ROM). Code checked in the cart first (`GbFieldTest`: each Gen 1
cart matches only its own config). Carts without an EXPAND scene go by RAM alone. docs/DEVELOPMENT.md's Game Boy field
section.

**Crystal Clear (2026-10-14)**: v2.5.11 / v2.6.0, each a Standard Colors and a Color Filter build (palettes apart, the same
bytes): `GameKind.CRYSTAL_CLEAR` on the Gen 2 reader (`isCrystalFamily` for every Crystal look / behaviour), by SHA-1
(`crystalClearConfigFor`). pokecrystal rebuilt without symbols: RAM mapped with `scripts/port_gen1.py` (now any pret .sym:
`--loose`, `--window`, `--data`) - Crystal's but wMapGroup / wMapNumber at DA3A (`Gen2Config.coords`: wYCoord stayed) and the
caught flags at DA0E. Its species / moves / types / chart are Crystal's (`gen_gen2_tables.py crystal_clear ... --base <Crystal
ROMs>` checks it), items / landmarks / maps its own (maps from the ROM, no decomp); its text is packed with a dictionary
(00:11FF, `Gen2DexTables.textDict`). The versions differ in a few ROM tables only (icon banks, move descriptions:
`*_V2_5_11`). Art into its own paths, rebuilt when another of its builds starts (`Gen2Art`'s `<name>-built` marker):
per-species LZ icons in their own colours, the RED POKéGEAR's maps, no player head (the player designs their look).
Crystal's save breaks it (the moved map ids): a new game was played headless in v2.6.0 and saved beside the others under
each build's name (`crystal_clear` README); hold presses 6 frames in its menus.

**Prism (2026-10-14)**: v0.95 build 254 (Hotfix 5), `GameKind.PRISM` / `GEN2_PRISM` (also `isCrystalFamily`; checked first in
ActiveTables). Its species are its own 254 ids, not Dex numbers (EGG still 253): every table its own, `gen_gen2_tables.py
prism` (`read_prism`: length-prefixed move / item names, 24-byte base data, 2-bit type chart cells, Fairy / Gas / Sound / Tri
/ Prism types, a move's category in its type byte's top bits). Crystal's RAM but the bag: a bit per TM / HM at D859 (TMs
aren't items: the companion lists them as ids 0x100 + n), pockets D866 / D8B8 / D8EC (40 / 50 / 25, `Gen2Config.itemsMax` &
co.). DEX (`POKEDEX_PRISM` / `GEN2_DEX_PRISM`): one list of 253 in its own order (`gen2DexOrderPrism`, 10:4915: dex numbers
are places there, `Gen2DexTables.speciesOf` / `dexOf`; flags by species id), pages metric (dm / hg) and read through its own
text engine (`Gen2PackedText`: plain strings, 3-byte references, 03 + a Huffman stream at 35:4E14, 01 + code that picks the
UNITS option's metric / imperial text - read as metric), item / TM-move descriptions the same way; checked entry by entry
against the game's dex screens headless (`PrismDexTest` pins CRCs, never the prose). A line-end hyphen joins the word back
unless the half after it is a compound's (`Gen2Dex.flow`, `COMPOUND_ENDS`). Art: per-species LZ icons in 8 OBJ palettes, six town maps (`Gen2ArtTables.townMapsLz`).
No save of its own fits it: a new game played headless, the story's D84C bit 5 (no START menu, no encounters) cleared to play
on; the game's own TryAddMonToParty / ReceiveItem / startbattle ran through mgba_dump's new `gbfar` / `gbinject` (README).
The user's "Crystal (USA) (patched)" file is "LOL PRISM": Crystal rev 0 whose first 32 KB only print "LOL" - not supported.

**Red / Blue (2026-10-15)**: `GameKind.RED` / `.BLUE`, `GEN1_RED` / `GEN1_BLUE` - Yellow's reader and tables (`isGen1`; `gen_gen1_tables.py
red` / `blue` checks every table equals Yellow's and writes nothing), RAM Yellow's + 1 from wOnSGB (CF1B) up. Blue is checked on
pret/pokered's `pokeblue.gbc` (= the cart; the user has none). They run as a **Super Game Boy** in mGBA (DMG cart with SGB flag):
their white / black are 0xFFEFFF / 0x181010 (`OptionColors.gbPaper` / `gbInk`, the backdrop, `RedBlueBag`, `RedBluePartyPalette`)
and the art takes the SGB palettes (sampled headless). MEW sits apart in bank 1 (`Gen1DexTables.mewBaseStats`). Their bank 0 has no
`jr @`: STEADY music parks on WRAM 0xCD39, which `pkRenderGbPark` (and mgba_dump's `gbpark`) writes the `jr @` into first. The
user's Red save holds Yellow's team; in Blue its map's tileset pointers are Red's (Blue's are 0x10 lower, garbage graphics until
`boot/blue.txt` pokes them). docs/DEVELOPMENT.md.

**PureRed / PureBlue v2.7.6 (2026-10-22)**: `GameKind.PURE_RED` / `.PURE_BLUE` (`isPureRgb`, in `isGen1`; checked before
`yellow` in ActiveTables), Vortyne's pureRGB at tag v2.7.6 (`$DECOMPS/purergb`, rgbds 1.0.3: `make red blue` = both releases byte for
byte, so its .sym gives everything). A Color cart that keeps its state in WRAM bank 1 (bank 2 = palette buffers): `GEN1_PURE_RED`'s
D000+ addresses are `wramx(1, ...)`. Its own tables (`gen_gen1_tables.py purered`, one `*PureRgb.kt` set for both: types NONE /
CRYSTAL / TRI / FLOATING / MAGMA and a second GROUND, name pointer tables, 35-byte base data, forms that carry a base Dex number,
growth rates, one-byte text words `Gen1Charset.PURE`), its own icon sheet and dex records (`Gen1Art.iconSheet`,
`Gen1DexTables.dexEntryData`), BATTLE_PARTY_MENU 1, a 30-item bag, GbField with its own banks. Its look is its default COLORS = OG:
the Color's two-tone palettes (sampled headless), the DEX in its SGB palettes. No save of its own: the retail Red save converts
through the game's updater on CONTINUE (`native-capture/boot/purergb.txt`: "Original Game", START, wCurMapTileset bit 7 cleared,
NO to its Pallet warp, which froze headless). No EXPAND. PureGreen (`.PURE_GREEN`, 2026-12-13): `make green`, PureRed's RAM and
tables, its own colours. docs/DEVELOPMENT.md. v2.7.8 (2026-12-22, `pureRgbV278`, `GEN1_PURE_*_V278`): v2.7.6's RAM and tables,
six ROM addresses moved; a next version can be mapped cart to cart the same way, no source needed.

**Yellow Legacy v1.0.10 / Crystal Legacy v1.3.1 (2026-11-04)**: `GameKind.YELLOW_LEGACY` / `.CRYSTAL_LEGACY` (`isGen1` / `isCrystalFamily`), cRz-Shadows' pret forks; their
builds (`$DECOMPS/pokeyellowlegacy` rgbds 0.6.1, `pokecrystallegacy` rgbds 0.5.2) are the patched carts byte for byte, so their .sym gives every address. Only what changed
is generated (`shares`; moves, chart, TMs, items). Retail saves don't read right in either: `scripts/convert_save_legacy.py`, and a converted Yellow save must be walked in,
not just looked at (a stale collision pointer turns the player without moving him). Yellow Legacy's status moves are the old BIRD slot, printed NORMAL (`typeless`); SLAM really
is DRAGON. Crystal Legacy scales Chuck / Jasmine / Pryce by badges (`clScaledBoss`) and Red's done flag is EVENT_DEFEATED_RED. docs/DEVELOPMENT.md.

**Ambrosia v3.2.1 (2026-12-15)**: `GameKind.AMBROSIA` (`isCrystalFamily`), AndrewC101's pokecrystal fork, an IPS over either Crystal. Its tag doesn't build
the release, but bank 0, WRAM and every table read sit at the tag's .sym addresses but FollowerSpritePointers (79:43E5) and TrainerGroups: check a
new address in the release's bytes. Its own 253 species (dex number = id, EGG 0xFE: `Gen2Config.egg`), its followers' sprites as party icons,
256 metatiles in EXPAND (`gbBlocks256`: its LoadMetatiles fixed the 128 wrap), TMs reusable, a 2 x 3 battle party grid with no
CANCEL or cursor tile (`Gen2Config.partyGrid`, `GbPartySwitch.grid`) and a four-item SWITCH menu. No GUIDE, BOXES or bag USE (renumbered items).
v3.2.0 (`GEN2_AMBROSIA_V3_2_0`): its tag builds it byte for byte and shares 3.2.1's WRAM and bank 0, so a new build is mostly ROMX
moves: diff the two tags' .sym, then check each table the companion reads (`gen_gen2_tables.py ambrosia_v3_2_0 --base`). v3.2.2 (2026-12-20) was
mapped without source: the old and new cart aligned bank by bank, the same RAM, a few tables moved. Its release was replaced under the
same number (`AMBROSIA_V3_2_2_ALT1_SHA1`, 3.2.2's config): a "not supported" report can be a file we don't have, ask for the SHA-1. docs/DEVELOPMENT.md.

**Gold / Silver (2026-10-15)**: `GameKind.GOLD` / `.SILVER` (`isGoldSilver`, both in `isGen2` with the Crystal family),
`GEN2_GOLD` / `GEN2_SILVER` - pret/pokegold's RAM (wBattleMon / wCurOTMon / wCurBattleMon in bank 0), Crystal's structs, menus and
look (the party menu and PACK are Crystal's colours, sampled headless), one table set (`gen_gen2_tables.py gold_silver`). Dex pages
per version; the page bank is computed and FixPicBank is a pair table (`Gen2DexTables.dexEntryFirstBank` / `picBankFixes`). The user
had no save: one was played headless in Gold (the same file under Silver's name). mgba_dump's `gbfar` / `gbinject` assume Crystal's
hROMBank / FarCall - see `gold_trainer`'s README; `loadstate` broke Gold's PACK, so run captures in one go.

**Polished Crystal (2026-10-16)**: 3.2.0 - 3.2.3, all 16 official release builds (normal / faithful, each with its debug build;
`POLISHED_CRYSTAL_SHA1S`, `GameKind.POLISHED_CRYSTAL`, `isCrystalFamily`, `GEN2_POLISHED_CRYSTAL(_FAITHFUL)`). Open source with a
.sym per release: `scripts/gen_polished_crystal_tables.py <releases dir>` (+ `$DECOMPS/polishedcrystal/src` at 3.2.3) checks every build's
tables equal 3.2.3's (the faithful builds: 33 species' types, 12 moves, 4 item names, an overlay) and writes each build's ROM addresses
(`polishedCrystalAddrs`); RAM is the same in all 16. Its own structs (`decodePolishedPartyMon`: 48-byte party_struct, a 9-bit species =
the byte + the form byte's bit 5, gender a bit, the egg bit 6; variant forms are companion ids past NUM_SPECIES 0x123; egg 255), bag
(Items / Medicine / Balls / Berries pairs, key items a 0-terminated id list at 0x200 + id, a bit per TM), charmap ('@' 0x53, mixed case,
▶ 0xF0: `Gen2Config.cursorTile`) and LZ variant (`Gen2Lz.decompress(polished = true)`), metric dex pages in National order
(`polishedCrystalPokedex(sha1)`, set by the Poller per build), growth rates numbered 0 / 1 / 2 / 3 = medium fast / medium slow / fast /
slow. Battle menus at Crystal's places; its SWITCH / SUMMARY / CANCEL a column left (11, 12); its party menus read keys every other
frame, like Prism's. The user had no save (a third-party Discord one exists, not used): a new game was played headless in 3.2.3 and saved
under every build's name (`polished_crystal` README; hROMBank is FF87, so mgba_dump's `gbfar` / `gbinject` don't work there). Its font
loads at tile 'A' (0x80) like Crystal's. Item / key item / TM descriptions, dex abilities and the map's player (by wPlayerGender:
CHRIS / KRIS / CRYS) come from each build's ROM; its `text` is often Huffman-compressed (<CTXT> 0x5D, `polishedString`).
It has the first Game Boy GUIDE (`GameGuide.world`: a `GuideWorld` gives HERE's wild Pokémon and NEXT BOSS's teams from generated
data, `gen_polished_crystal_guide.py`, every build checked; `readGen2Telemetry` fills `SaveProgress` from wEventFlags, the badges /
trade flags as banks 0x10000+ / 0x20000+ and the clock as var 0x10000). Its controls were run through the real controller headless:
the Game Boy battle menus drop presses as they open and after a cursor move, so every Game Boy pick (FIGHT / BAG / RUN / a move) now
steers on the menu read each frame (`driveGbPickLocked`, `GbPartySwitch.battleMenu`) - docs/DEVELOPMENT.md's Polished section.
Its evening has no list of its own: each encounter rolls Random < 0x99 for the day's, else the night's (GetTimeOfDayNotEve, 0C:469B in
3.2.x), so HERE shows both weighted. MiniIconPointers starts at species 1, PokemonPalettes at 0 (`icon_gen2`).
**3.3.0 (2026-12-28, 4 builds, `GEN2_POLISHED_CRYSTAL_V330`)** isn't 3.2.x with new tables: WRAM bank 0 moved (bank 1 didn't), some
maps were renumbered (own landmarks and GUIDE world), 0x39 cosmetic forms, and its compressed text and its LZ (pictures, maps) are coded anew. A check for
"is it Polished" goes by `GameKind` / `cfg->gb->polished`, never by one config or `pd_gb_polished`. The generators' 3.3.0 mode needs only
the 3.3.0 releases, and leaves the 3.2.x files alone. A 3.2.x save doesn't load in it until the author's web patcher converts it.

**GUIDE on Yellow, Red, Blue and Crystal (2026-10-27, a player's request)**: HERE + NEXT BOSS + the generated WHERE IS over
`GuideWorld`, like Polished Crystal. Gen 1: `scripts/gen_gen1_guide.py` reads pokeyellow / pokered's builds through their .sym
-> `GuideGen1Gen.kt` (`G1Y_` / `G1R_` / `G1B_`), `GuideGen1.kt` (`Gen1World`, `readGen1Progress`: wEventFlags + banks for
toggleable objects / hidden items / trades / badges, wRivalStarter as the champion's team var; the European Yellows = Yellow's RAM
+5 from wBattleMon up, `gen1GuideRam`); areas keyed by wCurMap and regrouped by town map name (`gen1Area`). No event flag survives
Gen 1's Hall of Fame: a League boss is also done once the CERULEAN CAVE guard is hidden. Crystal: `scripts/gen_crystal_guide.py`
(rev 0 / rev 1 / AU checked equal) -> `GuideCrystalGen.kt` in Polished Crystal's line format (`Gen2WildTables` /
`Gen2BossTables` read both), `GuideCrystal.kt`; surfing adds 0-4 levels, RED is done when the League is won and his object
flag is set again. Swarms and roaming beasts aren't listed.

**Game Boy / Yellow is on** (`TelemetrySampler.GAME_BOY_SUPPORT = true`; it was off in v1.1.2): `.gb` /
`.gbc` are in `RomArchive.ROM_EXTENSIONS` (library, folder scan, frontend launch, archives) and the
manifest's VIEW patterns. Setting the flag false switches it all off again (drop the two manifest lines
and the README row with it); the Poller then reads a Yellow cart as unsupported.
