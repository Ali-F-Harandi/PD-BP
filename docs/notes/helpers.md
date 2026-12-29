# Gameplay helpers: QUALITY OF LIFE, REUSABLE TMS, EXP SHARE, WILD PIN, PLAYER LOOK, CHEATS, LINK PLAY and more

**Companion options (2026-10-08)**: RESUME GAMES (`Prefs.autoResume`, top-screen Settings > LIBRARY; off =
a launch boots the save, a return from HOME still resumes - `freshLaunch`), CLOSE COMPANION (SETTINGS, two
screens: the Presentation goes away until BACK on the game), STATUS BAR OFF / GAME / COMPANION (`Prefs.statusBarOnCompanion`,
`CompanionStatusBar`: the same `GameStatusBar` over the companion's tabs, via `CompanionScreen(statusBar = …)`), TWEAKS
(`CompanionTweaks`: icon bounce, map cursor blink, tab animations, jump to battle). The Presentation is
FLAG_NOT_FOCUSABLE so HOME (the Thor's double press) acts on the game's display. ui-preview runs with a cached
Gradle (`~/.gradle/wrapper/dists/gradle-8.10.2-all/*/gradle-8.10.2/bin/gradle`): `gradle` isn't on PATH here.

**QoL batch 1 (GitHub #43 / #85)**: SETTINGS > FF / SPEED > SPEED OPTIONS > SCENE SPEEDS (BATTLE / TEXT / MENU SPEED: SAME = GAME
SPEED's, or 1x-4x, while FF is off; `EmulatorEngine.sceneSpeed`, scenes from the battle input state, `FfMenuWatch` and
the field read), CONTROLS > AUTO-RUN (B flipped while walking on the field: never locked, in battle, on a bike - the Acro
Bike's wheelie is B - or off the learned field callback, `FfMenuWatch.onField`) and RUN INDOORS (gMapHeader.allowRunning
set: FireRed +0x19 bit 1, Emerald / expansion +0x1A bit 2; Ruby / Sapphire test mapType instead, so never there). The
field read is `pk_field_state` (pk_wide.c): WIDE's table for the ROM, EXPAND on or off, its own copy of the addresses
(controls locked, gMain, object events, gMapHeader); `mgba_dump`'s `fieldinfo [run]` prints it. TEXT = locked + BG0 text
outside battles: it speeds the whole game while a box is up, not just the printing. GUIDE > HERE says "N of M caught
here" (the DexNav). PC anywhere (BAG's `PC`, `Pc.kt`; on retail the game's whole PC menu, items too: `PcMenuScript` copies its script graph to 0x0203FD00 at run time, found through the storage special, the exit's AnimatePcTurnOff blanked - left in, it stamps a PC tile on the map; hacks and anything of another shape keep the storage alone): `lockall; special ShowPokemonStorageSystemPC; waitstate;
releaseall; end` written to 0x0203FFF4 and run by ScriptContext_SetupScript - special 60 (FireRed / LeafGreen) / 63
(Emerald), traced from each retail ROM's script command table (ScrCmd_special's literal pool: the pokeemerald .map's
gSpecials symbol sat 0x14 off and gave a wrong index once). Debug builds log every scene / speed change and AUTO-RUN's ready / blocked.
GAMEPLAY > WILD ENCOUNTERS (ON / OFF since 2026-10-15, the user's call - the engine still takes a percent, and a 75 / 50 / 25 %
saved before reads as ON (100); `Prefs.wildEncounters`): the game's own
sWildEncountersDisabled (StandardWildEncounter returns at once on 1; fishing, Sweet Scent, scripted battles untouched),
found per ROM by `WildEncounters.find` from StandardWildEncounter's agbcc code (FireRed / Emerald shapes: retail in every
language + hacks that kept it), CFRU's hooked copy reading FireRed's 0x020386DC, or a looser gcc shape (`gccRead`: the
byte compared with 1, a call, 0xFFFF loaded - unique per ROM; SoulGold, Lazarus, Recharged Yellow, Seaglass, Imperium,
TMT2, Heart and Soul, R.O.W.E., Mariomon); with neither, `WildEncounters.Gate.find` patches StandardWildEncounter itself
(Quetzal, Super Emerald, Platinum Emerald; in the C hosts `pd_wild_gate_find`, a ROM patch, with all three switch shapes in `linux/wild.c`); Rogue isn't found (row N/A). Headless walks on the gcc hacks: warp
onto grass with `warp` (0x39 g n 0xFF x y; newer expansion asserts unless a `waitstate` follows, and Lazarus froze after
a cross-map warp - its own map worked), the grass found from the layout's metatile attributes. `pk_field_state`'s `wildRoll` sets it each frame the field is free (not locked / battle / FireRed's quest log
replay, which sets it itself) with probability 1 - keep; NORMAL puts it back once, only if we set it (or it was OFF when the game was configured:
`pk_field_wild(addr, wasOff)` - a resume state taken while OFF carries the switch on). The DS games zero the map's rates
instead and put the cart's own back from `Gen4World.wildRates` (`MgbaCore.pkNdsWildRates`): a remembered value didn't
survive a restart, and a resumed game stayed without wild Pokémon until a map change. Walked headless
(mgba_dump `wild ADDR KEEP`, warp into Route 101 / Route 1 grass): OFF 360 steps, none; 50% about twice NORMAL's steps.

**REUSABLE TMS** (GitHub #135, GAMEPLAY on the companion, `Prefs.reusableTms` OFF, NEW tag; `ReusableTms.kt`): a ROM patch, the
TM-number check before each `RemoveBagItem` (`cmp item, #ITEM_HM01-1; bhi`) turned into a `b`. The sites are found by their code
when a game loads (`ReusableTms.find`, beside WildEncounters.find): the FireRed engine has three, Emerald / Ruby / Sapphire one,
all calling one function. A hack that edited those spots did it so its TMs stay: `keptInPlace` reads ON, greyed, or leaves the spots it
missed as the patch (Elysium: a free move slot). The C hosts read the ON (`pd_tms_kept`), not Elysium's
patch (N/A there). That gives every retail cart in every language
and the hacks on that code (Kaizo, Emerald Legacy, Orange Islands, Rocket Edition, Ultra Violet, Celia). Radical Red / Unbound / SoulGold's
TMs never run out by themselves (checked headless), so `ReusableTms.BUILT_IN` shows the row ON, greyed. Game-option patches are a
list beside the cheats' in `pk_cheats.c` (`sOptions`: loading cheats never drops them), with the same overlay / RA swap, so the
Poller's hash and RetroAchievements' see the file; they don't pause achievements. Played headless with mgba_dump's `rompatch`
(docs/ROM_FEATURES.md note 15). The hacks on pokeemerald-expansion (RHHEXP block, 1.6+) keep the rule as data
(`ReusableTms.readNewer`, 2026-12-02): a TM is used up `if (!GetItemImportance(item))`, so each TM's item record gets its HMs'
byte, a one-byte option patch a TM (`PK_MAX_OPTIONS` 320 for it), the table / record size / TMs / byte all read from the ROM, no
language's words; a hack built with reusable TMs reads ON, greyed (`alreadyReusable` -> `GameOptions.reusableTmsBuiltIn`).

**WILD PIN** (2026-11-11, a PIN on GUIDE > HERE's and the HUD WILD's GRASS / CAVE, SURFING, ROCK SMASH and rod rows - water / rock /
fishing 2026-11-16; GAMEPLAY > QUALITY OF LIFE > WILD PIN ON, NEW tag, OFF hides them; `WildPin.kt` the pure contract, `WildPins.kt` its Compose state + the
activity's host, `ui/WildPinUi.kt`): the next encounter that way on the map is the pinned species. While pinned, the method's slots
({u8 min, u8 max, u16 species}, the WildPokemonInfo's array: `GuideRomSource.pinSlots`; `WildPin.Method` LAND 12 / WATER 5 / ROCK_SMASH 5 /
FISHING 10, fishing's three rods all patched so any rod catches it) go in as one ROM block, every slot the species at its own min / max
over that method's slots, guarded by the file's bytes' CRC32; one pin at a time (`PinControl` carries the method). `pkRomBlocks` replaces every block, so PLAYER LOOK's and the pin's go in one call (`GamePlayerLook.service`, `selectPin`; a pin
that doesn't match drops and the look goes alone). One encounter (the user's call over until-caught): out on the frame a battle starts
with gBattleTypeFlags' TRAINER clear (`WildPin.endsNow`; a trainer's battle keeps it), on another map (the activity's sample) and on
UNPIN; never gEnemyParty, never the file or the save. RetroAchievements idle while one is in (`achievementsIdle` in RaSession.kt, WILD PIN ON / OFF,
PAUSED: WILD PIN). Greyed with the NUZLOCKE tracker on (OFF IN A NUZLOCKE RUN) or in a battle (the reason under the first heading with PINs). Games: retail English FireRed rev 1,
LeafGreen rev 0 / 1, Emerald (randomized ones too), Ruby / Sapphire rev 1 / 2, Royal Sapphire and Monomyth v1.0 / v1.1 (vanilla's wild headers; `WildPin.offered`, by GUIDE tables),
and expansion hacks with a table per time of day (every one is patched, `pinSlotSets`; SoulGold checked 2026-12-25). Headless: `Pin.toText()` is mgba_dump's
`romblocks` line. ui-preview `*-guide-pin*` (`-Prom`), `hud-wild-*` (`WildPins.preview`). Other games: later.

**LINK PLAY** (2026-11-01, a game's library menu; `LinkActivity`, `LinkCore`, native `pk_link.c` / `pk_link_jni.c`): two to
four GBA games on mGBA's own lockstep link cable, apart from the player's core (`g`): only the games, no companion / EXPAND /
HUD / hotkeys / FF / states. mGBA defines only the link's hooks (struct mLockstep); `pk_link.c` fills them with Qt's
MultiplayerController callbacks on ONE thread ("asleep" = not run; game 0 the parent, the others run on its posted cycles) - never
call a sleeping parent's runLoop (its event would advance the transfer without the children). A tap / L2 R2 / L3 R3 picks the game
with the buttons and sound; the focused game's blocking audio writes pace the loop; a second screen gets half the games. Saves:
`SavesLocation.saveFor` + `SaveBackups.snapshot` each, a second copy of one ROM plays `<save> (link N)`; leaving runs frames until
no save is dirty. `native-capture/mgba_link.c` runs the same `pk_link.c` headless (its README: FireRed / LeafGreen / Emerald trades,
four-game record mixing). Not tried on a Thor yet.

**TRADE EVOLUTIONS** (2026-11-01, companion GAMEPLAY, `Prefs.tradeEvolutions` OFF, NEW tag; `TradeEvolution.kt`): the summary's
EVOLVE runs the game's own GetEvolutionTargetSpecies(mon, EVO_MODE_TRADE) + BeginEvolutionScene with gCB2_AfterEvolution =
CB2_ReturnToField, controls locked first, from the field only. Which Pokémon get the button: the same call on each slot with its 100
bytes put back (a held-item evolution's item would be spent otherwise). Records `TRADE_EVO_*` in gamedata (retail English FireRed
rev 1, LeafGreen rev 0 / 1 - found in retail by the shifted `$DECOMPS` build's masked code - and Emerald), the rest of retail (FireRed rev 0,
every language) `TRADE_EVO_PORTS` from `port_field_items.py`; hacks / Kaizo / Legacy off. English Red / Blue / Yellow and Gold /
Silver / Crystal (2026-11-28, `GbTradeEvolution.kt` on `GbField.tradeEvo`, run by `GameBoyFieldActions`): the evolution routine with the
game's link flag set to trading - Gen 1 through a helper in wEnemyMon5 called from the overworld loop, inside a text display like the
in-game trade NPC's; Gen 2 a queued map script in unallocated WRAM0 (`opentext` ... `reloadmap; end`) - the targets read from the
cart's evolution table; docs/DEVELOPMENT.md's Game Boy field section.

**QUICK HATCH** (2026-11-12, companion GAMEPLAY > QUALITY OF LIFE, `Prefs.quickHatch` OFF, NEW tag; `QuickHatch.kt`, `FieldQuickHatch`): an
Egg's summary gets HATCH: the Egg's cycles (MON_DATA_FRIENDSHIP) to 0 through the game's SetMonData and SaveBlock1's daycare.stepCounter
to 254, so the game's own TryProduceOrHatchEgg starts EventScript_EggHatch on the next step ("Huh?", the scene, the nickname question).
Free field only; the window closes for the walk. The game's loop goes down the party: Eggs ahead of it lose a cycle (two with a
Flame Body / Magma Armor in the party), those after it nothing, and an Egg ahead already at 0 hatches first, so HATCH refuses then
(`EGG_AHEAD`). Retail Emerald in every language (+ Kaizo, randomized), counter 0x314C; Ruby / Sapphire but the Japanese carts
(+ Royal Sapphire, `QUICK_HATCH_HACKS`), 0x30B6 in the static gSaveBlock1; FireRed / LeafGreen but the Japanese carts, 0x309A
(2026-12-06: FireRed / LeafGreen on a new game given a Pokemon by `givemon`, no save on hand); English Heart and Soul v2.0.6, a u32
counter at 0x386C that hatches past 255 (`FieldItemFns.daycareCounterU32`, by identity: `activeUnmarkedNativeConfig === NATIVE_HEART_AND_SOUL`, the config before the
Poller's shiny mark, so not a kit or Hasep; its SHINY_ODDS goes by hash, `HACK_SHINY_BELOW`, never on the config, which kits copy);
each checked headless (one step, the scene, IS_EGG 0). SoulGold v1.2.1 (2026-12-25): a u32 at 0x3114 that hatches past 127, FRIENDSHIP 40 and
IS_EGG 55 on 96-byte records (`friendshipFieldOverride`, `monStride`), read off its ROM's code and hatched headless the same way; its older
builds wait for a ROM to read.

**LEVEL UP ALL** (2026-11-08, Monomyth v1.0 / v1.1 / v1.2, companion QUALITY OF LIFE, NEW tag; `LevelUpAll.kt`, `ui/LevelUpAllFlow.kt`, the config's `levelUpAll` record): the party, the PC or both (`LevelUpScope`) raised to the highest level owned, the next unbeaten boss's strongest Pokémon or a level the player picks up to the higher of those two (`LevelUpOffer.pickable`: from one past the scope's lowest, stopping at LEVEL CAP's level while it's on), written to live RAM on a free field, all or nothing (every record re-read first, put back on a failed write); the game's own save keeps it. Level evolutions (and level + ATTACK vs DEFENSE) are silent: species, a still-default name, Pokédex bits. New moves are skipped unless the player picks ASK FOR EACH (`LevelUpSession`). A box record keeps only EXP, a party one also its level and stats. Monomyth's storage is vanilla's 14 x 30 x 80 under its own key, but its box names are 21 bytes apart, and `decodeBoxMon` still uses vanilla's key: the BOXES tab stays off there, and the DEX's PARTY + PC / box numbers read the PC through `boxSpecies` (`Telemetry.boxSpecies`).

**INSTANT TEXT** (GitHub #111, GAMEPLAY on the companion, `Prefs.instantText` OFF, NEW tag; `InstantText.kt`): a game-option patch like REUSABLE TMS (`pkRomPatch` in 4-byte pieces, `EmulatorEngine.applyTmPatch` does both). RenderFont rewritten in its own 40 bytes (no free ROM): it goes on past RENDER_PRINT until a control code, textSpeed 0; Ruby / Sapphire: UpdateWindowText's delay turned into a `b` back to PrintNextChar. A delay of 0 (the game's own instant path) would lose everything after a page break. Found in the ROM's first 64 KB by code. The expansion from 1.14 has an instant speed of its own behind `FlagGet(FLAG_TEXT_SPEED_INSTANT)` (flag 0 in most hacks): `InstantText.findNewer` (2026-12-02) answers that call yes at its fourteen places near the text code (`movs r0, #1; nop` over the `bl`), told by the five small routines gcc builds GetPlayerTextSpeed into; never the other FlagGet(0) calls. TEXT SPEED stays: it's the emulator's speed, stops at what the device runs.
Every other gcc build (2026-12-22): `findFonts` puts the loop over FONT_SHORT_COPY_1 to 3's functions and points gFontInfos at it. The
printer's struct moved with the engine (delay byte 0x1E, later 0x25): read off RenderText, never assumed. The C hosts have all three (`pd_instant_text_find`: the same writes as the app's on all 188 GBA
ROMs here), but for a ROM that isn't whole in memory (an Old 3DS's 64 MB mode): only RenderFont's own bytes there.

**NO HMS NEEDED** (2026-11-14, GAMEPLAY on the companion, `Prefs.hmFree` OFF, NEW tag; `HmFree.kt`): the field moves with the badge
alone, a game-option patch beside INSTANT TEXT's. Every field-move script runs `checkpartymove` after its badge check: ScrCmd_checkpartymove
is rewritten in its own 124 bytes (`scripts/hm_free.s`, assembled with clang `--target=thumbv4t-none-eabi`; calls and literals filled per
ROM) to answer the first Pokémon that isn't an egg when nobody knows the move (a knower still first; MOVE_SECRET_POWER keeps the game's
rule), and PartyHasMonWithSurf's `beq` becomes a `nop` (the A press on water). Both found by agbcc's code, all or nothing, cross-checked
(same GetMonData / MonKnowsMove / gPlayerParty, gSpecialVar_Result = 0x8004 + 0x10). `HmFree.active` makes FLY / FREE FLIGHT / FLASH's
`flyer` / `flasher` fall back the same way. Played headless with `rompatch` (FireRed Cut / Surf, Emerald Rock Smash, Ruby by calls).
Builds of another shape (2026-12-02, `HmFree.locateNewer`: gcc's expansion hacks and Recharged Yellow, agbcc builds that changed
either function): no rewrite, the two tests' branches changed in place - the script command table by shape, command 0x7C bounded by
the next command, MonKnowsMove as the one routine both it and a `movs r1, #57` call test. The first non-egg Pokémon always answers
there (no knower-first) and Secret Power's check passes too; a hack with its own rule (Generation 3 Evolved: the HM in the bag) finds
nothing. Heart and Soul v2.0.6 asks MonKnowsMove first and only then, with the HM in the bag, who could learn it: there the earliest
test of the routine is the one made to pass, checkpartymove's too (`HmFree.Newer.more`), the badge check kept. Each found game was played headless (the command and PartyHasMonWithSurf called, both ways).
Clover's command jumps to its own code for PARTY_SIZE (`hooked`), FireRed & LeafGreen+ asks about Surf in three places (`water` takes the one
after TestPlayerAvatarFlags). Still nothing (2026-12-22): Epsilon Emerald, Crestfall, RougeRogue, Heart and Soul Legends, Super Emerald,
Emerald Rogue (rules of their own in the command), Elite Redux and R.O.W.E. (no Surf question found).
The C hosts have both shapes (`pd_qol_hm_newer`: the app's writes on all 188 GBA ROMs), the newer one only with the whole ROM in memory.
Still N/A where the hack has a rule of its own (looked at 2026-12-22): Epsilon Emerald's command takes any Pokémon that can learn the move, its
water check wasn't found; Super Emerald (expansion 1.18) asks one routine from the scripts and the water, but the party menu's list of field
moves asks the same per-Pokémon check, so patch the loop (it must skip eggs by itself), never that check.

**EXP SHARE** (2026-11-14, GAMEPLAY on the companion, `Prefs.expShare` OFF / SPLIT / FULL EXP, NEW tag; `ExpShare.kt`): Gen 3's getexp pays the
Pokémon in gSentPokesToOpponent (nothing else reads it), the EXP divided by their count. SPLIT: the engine writes the party's non-egg slots there
every frame (`ExpShare.mark`, mask from each sample; per frame because the battle's first turn resets it after the intro). FULL EXP: also the two
`bl __divsi3` after `adds r1, r5` `nop`ed, a game-option patch with the others. Pauses RetroAchievements (`setExpShareActive`, like SHINY ODDS).
MODERN (2026-11-23, Gold / Silver / Crystal, `ExpShare.Found.modern`, `GbGamePatches.expModern`; Red / Blue / Yellow since 2026-11-24, `expModernGen1`: wBoostExpByExpAll = 2 as the pass, wPartyFoughtCurrentEnemyFlags as the fighters): fighters paid first (boxes, level ups), then one
line, then the rest at half with their level ups only (a second pass of the loop, wGivingExperienceToExpShareHolders = 2); offered only where found (`expShareModernSupported`), a saved MODERN runs as FULL elsewhere (`Mode.effective`). A Game Boy battle holds an EXP SHARE change until it ends (`GameOptions.gbBattleSeen`): MODERN prints its line from a routine in the padding and returns into it.
On the GBA (agbcc's getexp, `ExpShare.modernWrites`) and Gen 4 (`EXP_MODERN` in `pk_nds_field.cpp`) MODERN never marks the party: it pays by
the game's own who-fought bits, each Pokémon in its own box. Every word it changes has to match or it isn't there (GBA: not offered; DS: runs as
FULL EXP). Japanese Diamond / Pearl have another compiler's routine: not offered. Headless proof on the DS: `nds_dump`'s `expshare 3`, a party
written on a frame where every slot decrypts (the game re-encrypts one slot at a time, and a write into that makes a Bad Egg).

Builds that changed that read (2026-12-22, `ExpShare.findByWriter`, tried after `findNewer`): the array from the loop that sets it, taken only
when the getexp in the battle's own command table reads it. Odyssey / Let's Go pay everyone always (`sharedByGame`): row ON, greyed. The C hosts
have it all (`pd_qol_exp_array`: the app's answer on all 188 GBA ROMs), but a console that reads the ROM off its card a piece at a time (an
Old 3DS) keeps to retail's. Battles started in `pd_sim`: the bits read 01 with it off, the whole party's with it on. To prove
one: win the same wild battle twice headless with the lead copied into slots 2 and 3, the bits poked in one of them. Write the foe's HP once,
before the hit: written again after it faints, the win pays nobody and the game looks like it ignores the bits.

**LEVEL CAP** (2026-11-14, GAMEPLAY on the companion, `Prefs.levelCap` OFF, NEW tag; `LevelCap.kt`): no Pokémon past the top level of
the first boss NEXT BOSS has ahead (`LevelCap.next`: the guide's bosses and the ROM's trainer table, worked out on the activity's
`level-cap` thread every 2 s at most). getexp's two `cmp r0, #100` (before the EXP message; before each one-level step of
Task_GiveExpToMon, which hands the rest back) become `cmp r0, #cap` + `bcc` / `bcs`, a game-option patch re-applied as the cap moves.
Both it and EXP SHARE take getexp from `ExpShare.getexp`, which wants its address in a command table the code loads: CFRU's hacks keep
the old getexp but run their own (LEVEL CAP N/A there). SoulGold's gcc getexp keeps both checks in another shape (`findSoulGold`,
v1.2.1, 2026-12-25; headless, a Lv7 at a cap of 7 won no EXP, at 8 it did); Wishes' and Dreamstone's aren't found. EXP SHARE also has `ExpShare.findNewer` (2026-12-02): in a game whose getexp
was built from C with gcc (the expansion hacks, Recharged, Elite Redux, CFRU's own routine) gSentPokesToOpponent is the one byte array
loaded by `(battler & 2) >> 1`; the bits alone, no patch, so the row is OFF / ON there (`Found.gameDivides`,
`CompanionSettings.expShareGameDivides`) and the game's own setting divides the EXP. `QolCoverageReport` (opt-in) lists which GBA ROM
each helper finds its code in. Heart and Soul (gcc) has a cap of its own in getexp behind its challenge option (`tx_Challenges_LevelCap`):
`LevelCap.findChallengeCap` makes that test a `nop` and its GetCurrentLevelCap call `movs r0, #cap` (getexp only; `Found.writer`).
N/A without a NEXT BOSS list (`LevelCap.hasBosses`). Doesn't pause achievements.
On the DS the cap is read back from the code each frame, never remembered: a state saved in a battle brings its own along, and taken for the game's own it
kept every level under the old cap for good (ARM9's check outlives the battle; 2026-12-28, SoulSilver, EXP past the next level). Same for any patch a state can carry.
The C hosts have retail's checks and Heart and Soul's own cap (`pd_qol_challenge_cap`), not Modern Emerald's, and only where `pd_guide_gen.c` has bosses.

**AUTO REFILL** (2026-11-15, GAMEPLAY on the companion, `Prefs.repelRefill` OFF, NEW tag; `RepelRefill.kt`): a REPEL with 1..20 steps left
gets one more on top, from the activity's `updateRepelRefill` (each sample makes it ready; `GameAutoRefill.poll` reads the count alone
every 50 ms between samples, `activeRepelReader`: the once-a-second sample missed the last 20 steps in FF, 0.7 s surfing at 4x; a
field item job): GBA `refillRepel` (the field items' VarSet / RemoveBagItem past the "still working" check), DS `useGen4Repel` /
`useGen5Repel(topUp = true)`. The kind working isn't kept by the game: `kindOf` the first count after none, else the smallest in the bag.

**SHINY ALERT** (2026-11-15, GAMEPLAY on the companion, `Prefs.shinyAlert` OFF, NEW tag; `ShinyHunt.kt`): each sample's battle fed to
`ShinyHunt.sample` (a wild battle counted once its foes are read, a shiny foe reported once a battle; `wild` = `isTrainerBattle`, else no
FOE TEAM); the count per ROM (`Prefs.shinyHuntFor`, from 0 when turned on and after each shiny) is the row's subtitle. A shiny: FF off,
`GbaInput.releaseAll` (turbo), the fanfare, an 8 s HUD line. Only where battlers read shiny (`shinyTarget`, SHINY ODDS' games). On the DS a foe is shiny by its party record (`decodeGen4PartyMon`: the OT ID
at the record's +0x0C, block A's +4; read at the block's +0x0C it never fired in a DS game before 1.7.3 beta 4, `DsShinyOddsTest`). No pause:
the battle waits at its menu.

**LAST BALL** (2026-11-15, the BATTLE tab's ball button, COMPANION > LAST BALL `Prefs.lastBallButton` ON, NEW tag; `BattleBall.kt`): BAG picked
(`BattleInputController.throwBall`), then each tick the controller funcs watched for `OpenBagAndChooseItem` (CWCI - 0x3C); there:
RemoveBagItem (the bag's ItemUseInBattle_PokeBall would; `caller` returns `CALL_NOT_NOW` off `pkCallSafe`, retried next frame), the ball in
`gSpecialVar_ItemId`, the func set to CWCI, gPaletteFade's active bit cleared + BeginNormalPaletteFade(all, 0, 0, 0). `BattleBall.find`
reads the rest from CWCI's pool and PlayerHandleChooseItem's first call. Wild, one foe, room for a catch (`canThrow`); the last ball per ROM
from a battle's ball count dropping (`thrown`, `Prefs.lastBallFor`). GEN 4 look only.
**THROW BALL** (2026-12-22, a hotkey with no default keys, NEW tag `THROW_BALL`; players' request): `GameLastBall.press` is the button's throw
with the checks its own screen makes for it (a key comes at any moment), and says why not (`Refusal`). `BattleInputController.throwBall` itself
refuses off the action menu and while a throw is on its way: a second press would pick BAG again. The HUD is off in battles, so on one screen
the ball is a key under RUN in BATTLE BUTTONS (`BallKey`), UNDO under it (or halves, no count, where one fits); not in a DS game's own strip, where the hotkey does it.
Not on the desktop host: its hotkeys are the host's and the throw is the core's.

**BOSS RETRY** (2026-11-15, GAMEPLAY on the companion, `Prefs.battleRetry` OFF, NEW tag): the activity's `updateBattleRetry` asks the engine
for a state (`requestRetrySave` -> `SaveStates.retryFile`, never a slot) on a trainer battle's first sample; a battle that ends with the whole
party fainted puts up `BattleRetryAsk` (FeatureTip.kt, hosted beside FlyStyleAsk on both screens); RETRY = `requestRetryLoad` (undoable,
refused in co-op like any load).

**LOW HP BEEP / FIELD POISON** (2026-11-15, GAMEPLAY on the companion, `Prefs.lowHpBeep` / `fieldPoison` ON = the game's, NEW tags;
`QuietPatches.kt`): OFF = a game-option patch each (engine `setQuietPatches`): the low-HP SE's `bl PlaySE` nopped, UpdatePoisonStepCounter's
DoPoisonFieldEffect call made `movs r0, #0`. Found by agbcc's code; FIELD POISON also by gcc's (`QuietPatches.poisonNewer`: the map type
`cmp #9` test, then a call whose answer is checked `cmp r0, #2`: Heart and Soul, Dreamstone Mysteries, Platinum Emerald,
each walked headless with a poisoned lead); N/A elsewhere.
The C hosts read every shape of both too (`pd_beep_end`, `pd_poison_end`: the app's writes on all 188 GBA ROMs).
What the C finders find is kept per ROM, so **a finder that changes its answers bumps a version** or players keep the old ones: `FACT` in
`3ds/host/pd_helper_scan.c` (3DS, Switch, Vita; WILD's are `wild2` / `wildgate`), `FINDS_VERSION` in `libretro/pd_libretro.c` (computers and handhelds).

**SKIP NICKNAMES** (2026-12-22, GAMEPLAY > QUALITY OF LIFE, `Prefs.skipNicknames` OFF, NEW tag; `SkipNicknames.kt`, a Game Boy cart's in
`GbGamePatches.nickPatch`; players' request): a game-option patch in three places, each found by its shape (catch script, gift scripts, the
hatching's switch). The catch goes on at the game's own step after a NO, never past the command: a jump over it loses "sent to the PC".
Not every catch question is a yes / no: SoulGold's is a menu, and answering it for the player left the name blank, so a hack with its
own catch screen is played before its patch is trusted. The Name Rater's question looks like a gift's; what tells them apart is a slot
the script itself sets. It doesn't pause achievements and stays on in a Nuzlocke run. A catch started by script during FireRed's "Previously
on your quest" recap comes back to a garbled map, with or without the patch: let the recap end first. Not on the C hosts.

**ALWAYS CATCH** (2026-12-09, GAMEPLAY > QUALITY OF LIFE, `Prefs.alwaysCatch` OFF, NEW tag; `AlwaysCatch.kt`): a game-option patch, the
Master Ball test's `bne` in Cmd_handleballthrow made a `nop` (agbcc's and Modern Emerald's gcc shape), only where that function is a loaded
command table's entry 0xEF. The hacks with their own ball code (CFRU, every expansion age; 2026-12-22) go by `findOdds`: the
`cmp odds, #254` every one of them still has, in the ball command a loaded table runs, always taken. `gBattleMons` strides differ (0x58 to
0x8C): find the foe's species in a dump before poking it, or both runs catch. The C hosts have both (`pd_catch_end`, the same places as the
app's on all 188 ROMs), the second only with the whole ROM in memory. EASY FISHING's newer engines are
there the same way (`fish_newer`). **A hack can check its own code**
(Generation 3 Evolved 1.1.6+: a list of function, checksum, length): `GuardedCode` reads the list and `Discovery.outside` drops every option
that would land in it. Never work round the check, and try a new code patch headless on 1.1.7 before it ships. Pauses RetroAchievements (`setAlwaysCatchActive`); left out
during a Nuzlocke run (`GameOptions.wanted`, the row says OFF IN A NUZLOCKE RUN).

**POKéMON CENTER anywhere** (2026-11-14; the summary's pink CENTER button + the QUICK MENU's HEAL, NEW tag `POKEMON_CENTER`; `PokemonCenter.kt`):
HEAL THE PARTY / RELEARN A MOVE / FORGET A MOVE / NICKNAME, each the game's own special (HealPlayerParty, the Move Tutor's screen,
MoveDeleterForgetMove, ChangePokemonNickname) on the summary's Pokémon (gSpecialVar_0x8004), run as a short script at 0x0203FFD8 like PC
anywhere's; found in gSpecials by masked code (HealPlayerParty = entry 0, the relearner three after the deleter), so every language. The
games' rules kept (eggs, the last move, IsMonOTIDNotPlayers for traded ones, the party's last Surf unless NO HMS NEEDED). RELEARN opens in
two steps like the TM screen (`centerRelearnStart` / `Finish`: fade, then cleanup + gFieldCallback + SetMainCallback2) and, on FireRed,
LoadStdWindowFrameGfx first: the relearner never loads the message box palette (15), which a loaded save's recap leaves dark (black word
boxes). Ruby / Sapphire (no TM screen table): the Fallarbor tutor's own script, `special DisplayMoveTutorMenu` (`centerRelearnScript`). Offered only when `relearnableMoves` (DexDetails.levelUp) has some. The DS games
(Platinum, HG / SS, B / W, B2 / W2: the carts `DsCartFeatures.bag` proves, and the hacks whose code is theirs) get all four, and party / move order and
TMs from the bag (`DsPartyOrder.kt`, `DsTm.kt`), as RAM writes to the party's records (`DsCenter.kt`, every DS core): a record is written only at rest (`Open.atRest`: fully encrypted, flags clear), and the job waits up to 30 frames for one (`DsFieldActions.onRestingParty`). The games decrypt a record in place for every read and sum it, a third of HG's field frames end in the middle of that, and one written then becomes a Bad Egg (reproduced 2026-12-26 with nds_dump: 1 in 700 frames for one slot; the same write under INFINITE HP / PP and a party SWITCH). HEAL takes the mark off one whose data adds up (`wronglyMarked`). RELEARN's move and NICKNAME's letters are picked on the companion (the game's screens
are overlays the field can't open). HG / SS's walking Pokémon follows a new lead only after the next game menu or door.

**PLAYER LOOK** (2026-10-22, the companion's MAKEOVER group - first, a plain group title since 2026-11-23, only in a game it works in; per ROM: `Prefs.playerLookFor`, NEW tag; `PlayerLook.kt`,
`PlayerLookSession.kt`, docs/DEVELOPMENT.md's "PLAYER LOOK"): play retail FireRed / LeafGreen / Ruby / Sapphire / Emerald (and Kaizo, Legacy, Imperium, Ultra
Violet: `PlayerLook.HACKS`) as another game's hero, picked from tiles of the heroes walking (`PlayerLookPicker`),
its graphics found by fingerprint in the player's own ROMs (`scripts/gen_player_look_sigs.py`; kept in `rom-art/look/`, never
bundled) and patched into the running ROM in memory as blocks (`pk_cheats_block`, overlaid for the Poller / RA hashes like the
options' patches; mgba_dump `romblocks` / `romunblock`). The player's palette slot is shared with the surf blob, shadows, arrows
and Emerald's FLY bird: across games their colours stay and the hero is remapped into the rest (`PlayerLook.wear`) - a plain
palette swap recoloured the blob. Loaded palettes are swapped in RAM on toggle and after state loads (`pk_cheats_repalette`).
The companion's MAP head and CARD follow `PlayerLook.worn`. Ruby / Sapphire are a third engine (`LookEngine.RUBY`: Emerald's
sheets, walking + running in one, front and back palettes on one tag); a hack is offered only once played dressed up.
Heart and Soul's Gold / Kris are worn by the others (`LookEngine.HEART_AND_SOUL`, never a host; smol front pictures).
The party's Pokémon too (`MonArt`: the follower sprites of Heart and Soul, R.O.W.E., Recharged Yellow, Seaglass; `buildMon` makes the hero's records 32x32 over
new frame tables, frames picked by the records' own animations). RIVAL LOOK (`Prefs.rivalLook`, on): Emerald / R/S's rival (the other gender's hero: same sheets, palette tag,
trainer pic) wears the look's `counterpart`, built in the same patch (`build(rival = true)`, `settleBoth`). TEXT LOOK
(`TextLook.kt`, same group and patch): FireRed's / Emerald's dialogue box and font in the other; FireRed's box in Emerald
needs Emerald's frame routines swapped for `scripts/text_look_dialogue.s` (assembled bytes in `TextLook.DIALOGUE_CODE`).
FOLLOWER (same group): the party lead walks behind the player as one more hardware sprite put in at line 0 and taken
out after line 159 (pk_wide.c `followBegin` / `followEnd`: OBJ tiles 1008-1023, a free OAM entry and palette slot).
Those looks' graphics come only from the player's own ROMs scanned on the device: SPRITE PACK (a zip of them) was removed
on 2026-11-24 (the user's call), so never add a way to load them from a file or a download.
On the 3DS and Vita a cart's own heroes and box are kept at its first start (`pd_makeover.c`'s `keep_own`, in the start log's `helpers`):
slow there means slow `pd_romart_find_all`, not the helper sites (`pd_helper_scan.c`), which the one pass has already kept.
DAY AND NIGHT (`DayNight.kt`, same group, any GBA game): the renderer's BG palettes 0-12 + OBJ tinted at line 0 through
`writePalette` (pk_wide.c `tintPalettes`, palette RAM untouched; text windows 13-15 kept), eased by the engine on the field.

**QoL batch 2**: PC anywhere on every language + FireRed rev 0 + Ruby / Sapphire (`port_field_items.py` maps PcFns, each
checked against its gSpecials; R/S's special is ShowPokemonStorageSystem, 60, same opcodes) and so on the hacks using those
tables (CFRU, Gaia, Odyssey, Orange Islands, Ultra Violet: retail's gSpecials, checked). The field reads take the WIDE
`pending` hacks too (`PK_FIELD_ONLY_ROMS`, `pk_field_knows`, `WideScreen.fieldGameFor` - EXPAND stays off there) and
Celia's CONTROLS_LOCKED (0x03000FA4); the activity's `fieldGame` (not `wideGame`) gates the field rows. Bike / surf come
from gPlayerAvatar.flags (`playerAvatar`: gObjectEvents + 0x240, R.O.W.E. + 0x4A8 from its ROM symbol table, checked live
and latched) - the sprite-id check misread R.O.W.E.'s u16 graphics id as a bike; SCENE SPEEDS gained BIKE / SURF SPEED
(Scene.BIKE / SURF, N/A until `EmulatorEngine.fieldMovesKnown`). pkFieldState now runs every frame on a known game.
docs/ROM_FEATURES.md has a column per QoL feature.

**CHEATS** (GameShark / Action Replay / CodeBreaker, GBA only; docs/DEVELOPMENT.md's "Cheats"): per ROM in
`filesDir/cheats/<CRC32>.cheats` (mGBA's format, `CheatStore`), master switch `Prefs.cheatsEnabled` (off). Added /
imported on the top screen (Settings > CHEATS, or a game's library menu > CHEATS - a keyboard); the companion's SETTINGS
> CHEATS only toggles, live (`EmulatorEngine.setCheats` -> `pkCheatsApply` on the next frame). File formats are parsed
in Kotlin (`CheatFiles`: mGBA's own parsers choke on CRLF and drop bad lines silently); every code line is checked by
mGBA's parser (`pkCheatsCheck`, no core needed) and a bad one is reported, never dropped quietly. Only *enabled* cheats
reach the core, and taking them out undoes hooks and ROM patches (`pk_cheats_clear`), so with none on the ROM is the
file. They work with `USE_DEBUGGERS OFF` (frame-end refresh + the cheat device's BKPT component; checked headless with
mgba_dump's `cheat`, built against the app's flags). A hook / ROM patch would change what identifies the game, so
`pk_cheats.c` keeps the original bytes: `pkReadBytes` overlays them (the Poller's hack SHA1); RA hashes the file. RetroAchievements pauses while any cheat is loaded (`rc_client_idle` instead of `do_frame`; CHEATS ON /
OFF popups, PAUSED badge on the ACHIEVEMENTS tab). The render core `rg` never gets cheats.

**TURBO A / B** (issue #32, GAME BUTTONS, unbound by default): `GbaControls.TURBO` marks them in the key map,
`GbaInput.turboMask` holds them, the engine presses them 2 frames on / 2 off in game frames (so FF mashes faster too);
none while a battle script steers. Binding a key to a button takes it off every other button (it used to stay on the
later one).
