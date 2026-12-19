# MISSIONS tab (Unbound first) - plan

Status (2026-11-25): built for Unbound, NEW tag `MISSIONS_TAB`. Since 2026-11-27 behind `FeatureFlags.missions` (off, the
user's call: until it has been tried on a device; `-Ppokedaisy.missions=true` or the marker `missions`), its manual page a draft. What changed from the plan below while
building it: the story line isn't a table but the game's own `GetStory` function (a switch on the chapter var 0x500C, then
flag / var checks), run on the side by `ThumbEval` and checked against the game's call for every chapter; the log lists
only started missions, as the game's own does, so it names nothing ahead and needs no SPOILERS gate; no Paparazzi test
yet (ui-preview's `*-missions*` shots and the manual's `companion-missions` shot run on an invented log).

Phase 2 (same day): Lazarus v2.0 and Super Mariomon (all five builds) on the expansion's quest menu (`LAYOUT_QUEST_MENU`):
28-byte records in place (name, text, text once done, place text, sprite, kind, sub-quests of 24 bytes each with a global
id), five bits a quest in SaveBlock2 (Lazarus +0xF31, Mariomon +0xF44: unlocked, active, reward, done, favourite) and a bit
per sub-quest (+0xF5E / +0xF58), found by `scripts/gen_quest_menu_missions.py` beside the table's uses in the menu's code
and checked against the game's own QuestMenu_GetSetQuestState called headless for all 68 Lazarus quests on the user's late
save. Wishes of Tomorrow and Ceruleum carry the menu's code but nothing calls it; Quetzal and Dreamstone only have
placeholder quests. Phase 3 (same day): **Odyssey** v4.1.1 (`LAYOUT_FLAG_QUESTS`). Its START > QUESTS is a side-quest log: 38 records of 16
bytes from 0x09FC3E30 (name, text, the flag that lists it, the flag that marks it done, the person shown), the open ones on
its first page and the done ones on SELECT's red page; Shop LV.3 is unlocked by LV.2's done flag. Checked headless on the
user's save (the `odyssey_quests` fixture: Shop LV.2, I Want a Shroomish!, Holy Cow! open, Talk to me! done). Flags 0x900+
are CFRU's at 0x0202652C. The "Quest Log: open. Current objective: ..." lines found first are another thing (scripts
elsewhere), not this screen. The tab's chip and title say QUESTS there.

**Elite Redux**: its START menu (Pokédex, DexNav, Use the PC, Pokémon, Inventory, its trainer page, Wiki, Settings, Save,
Exit) has no quest entry; the quest menu's code is in the ROM with its one built-in example ("Your First Badge", referenced
only from that code) and can't be opened. No tab.

**Rhythm** v1.4.0 / v1.6.0 (same day, same layout): its Quest Menu (a key item) has three lists, Main / Daily / Raid
Quests, behind a table of their addresses (0x087F3700): 20-byte records (unlock flag, done flag, a third flag, name,
text, 0), 37 + 35 + 10. Checked headless on the user's save: Main shows Crimescene, Daily Pokemart Lottery and A
Mysterious Man, Raid ten Team up!, exactly those with the unlock flag set and the done one not. v1.7.1 (2026-12-18):
37 + 37 + 12, its raid list moved (0x08E47F4C), `MISSIONS_RHYTHM_V1_7_1`; its menu showed the same quests on the same
save, twelve raids (0/12). Flags 0x900+ at 0x0203B174 (GetFlagPointer). `LAYOUT_FLAG_QUESTS` took the record's shape and the extra lists as fields, the headings
as the game's own words; `scripts/gen_flag_quest_missions.py` replaced the Odyssey-only generator.

Still not done:
- **Emerald Rogue**: the Quest Book's run quests and challenges, a different thing; its source (Pokabbie/pokeemerald-rogue)
  would give the layout.

## Context

Some ROM hacks keep a log of side quests of their own (Unbound's Super Cube "Quest Log": every Mission the player
accepted, its state, its steps). Players want it on the companion so they can see what's open without opening the
game's menu. This plan says which supported games have such a log, how Unbound stores it, and how a companion tab
would show it. On approval it's copied into `docs/plans/missions-tab.md` (plan mode only allows this file), then built.

## 1. Which games have a log (ROM scan + menu shots, 2026-11-25)

Every hack ROM in `~/Downloads/Game ROMs & Emulation/gba/` was searched for the log's words in the Gen 3 charset;
the start menus in `~/Projects/pokedaisey/native-capture/menu-shots/*/start.png` were read.

| Game | Log | Notes |
|---|---|---|
| **Unbound** v2.1.1.1 (EN; FR / IT / ES builds share code) | **Yes, its own (CFRU)** | Super Cube's "Quest Log"; entries are "Missions" (states Inactive / Active / Reward Available / Completed, `0x09FB40B4`). 83 missions + the main story ("A Hero's Journey"), whose current line is the start menu's banner. **First.** |
| Odyssey v4.1.1 | Yes, its own | START menu has QUESTS; "Quest Log" 76 times in the ROM. Second candidate, own reader. |
| Lazarus v2.0, Super Mariomon (all), Wishes of Tomorrow, Ceruleum | The common expansion quest menu (All / Inactive / Active / Reward Available / Completed Missions, "Return to {FD}03 to recieve your reward!") | One shared reader could cover them all. Lazarus has a "Quest Menu" item; for the others, whether the menu is filled with real quests is still to check. |
| Quetzal (all), Dreamstone Mysteries | Same menu compiled in, **unused** | Placeholder names ("Side Quest 7"...), Quetzal even says "Quests are not implemented yet." No tab. |
| Emerald Rogue | Its own "Quest Book" | Run-based quests/challenges; a different thing. Later, maybe. |
| Elite Redux | Its own Quest Menu ("Begin / Details / Reward", "Your First Badge") | Own reader. Later. |
| Rhythm | "Quest Menu" key item | Not looked at yet. |
| Radical Red, Amethyst, GS Chronicles, Gaia, S&S, Glazed, Legacy, Kaizo, Imperium, Seaglass, TMT2, R.O.W.E., Heart and Soul, SoulGold, Monomyth, Gen 3 Evolved, Epsilon, retail | **No** | No log words; their start menus have none. |

Version 1 is **Unbound only**; the data model is shaped so the expansion quest menu (and Odyssey) can be added as
more `MissionLog` kinds later.

## 2. How Unbound stores its missions (confirmed headless, 2026-11-25)

Checked against the game's own **Mission Log** (START menu, the fifth icon; the game's label) on the user's save with
`mgba_dump`, vars and flags poked past each threshold and the log paged: every state, line and count below matched.

**The table** (EN v2.1.1.1, and the FR / IT / ES builds at the same address with their own words): `0x09FB41B4`, 84
pointers to 16-byte records, a non-pointer ends it. Record 0 is the story ("A Hero's Journey"), 1-83 the missions.

```
+0  u32  name
+4  u16  var              several missions share one var (Sweet / Juicy / Ultimate Pie = 0x507E, 1-3 / 4-6 / 7-9)
+6  u8   activeAt         var < activeAt: not started (the game leaves it out of ALL; INACTIVE lists it as ??????)
+7  u8   rewardAt         0 = no reward stage; var >= rewardAt: REWARD
+8  u8   doneAt           var >= doneAt: DONE (255 on the story: never)
+9  u8   person           an overworld sprite id (the picture by the text; left out of v1)
+10 u8   mapsec           "Location:" (Frozen Heights 88, Flower Paradise 136, Icicle Cave 141)
+11 u8   kind
+12 u32  data             kind 0: the description; else a pointer to the kind's block (right after the record)
```

Kinds (each line is what the game prints under "Location: <mapsec>"):
- **0** one description.
- **1** a description per stage: `data[var]` (pointers, index = the var itself; Seasonal Research at 2 = "Summer").
- **2** a game stat toward a goal: block `{u32 stat, u32 goal, u32 description}`; `{FD}02` in the text = goal, then the
  game adds `"\nRemaining: "` (0x09F560BE) + goal - stat (Leg Day: stat 5 = steps, 150000, "Remaining: 148844").
- **3** a var toward a goal: block `{u16 var, u16 ?, u32 goal, u32 description}`; `{FD}02` = goal - var (Major Miner
  "capture 1 Carbink", A Life of No Regrets "Remaining: 2000").
- **4** a checklist: block `{u32 description, items...}`, 16-byte items until a zero one
  `{u32 name (0 = the species' name), u32 text, u16 key, u16 icon, u16 mapsec, u8 iconIsSpecies, u8 keyIsSpecies}`;
  done = flag `key` set, or species `key` caught when keyIsSpecies. The game adds "Remaining: " + undone count (Portal
  Purge 25, Am I Blind? 9) and has a page per checklist (01. ??????, a done item named with its text, "1/9").
- **5** the story: the line and its location come from the game's GetStory(u8 *mapsec, u16 *person, const u8 **text)
  (0x09EBF831): a switch on the chapter var 0x500C, one case a second switch on 0x5011, others flag / var checks
  (Bellin Town's "Get Prof. Log's package..." at 0x5011 = 12, Route 1 at 13, Dresco Town at 20). The app runs it in
  `ThumbEval` with VarGet / FlagGet answered from the save; `MissionsTest` compares it with the game's own call
  headless for chapters 0-90 (`unbound_missions/story_calls.txt`). A case that builds its line in code hands back a
  function, which `RomMissionText` doesn't read as text.

REWARD's line is the game's own `"Return to {FD}02 to\nreceive your reward!"` (0x09F560DA) with the mission's location.

**Where the state lives**: CFRU's expanded flags 0x900-0x18FF at `0x0203B174` and vars 0x5000-0x51FF at `0x0203B374`
(fixed EWRAM; GetFlagPointer 0x0806E5C1 / GetVarPointer 0x0806E455 asked headless), so two absolute `SaveBank`s.
The user's save is early (story var 12, no mission started): the `unbound_missions` fixture pokes vars / flags for every
kind (README lists them).

**Text**: read from the player's ROM at run time, cached per ROM like `RomItemText`, never bundled. `{FC}` codes
dropped, `{FD}02` filled per kind, FD 01 the player's name; line breaks kept.

## 3. The tab

User's calls (2026-11-25): chip **MISSIONS**; not-started missions **as the game's own log shows them**; **no feature flag**.

**Data path** (no Kotlin addresses):
- `gamedata/schema/gen3_missions.toml` (new record type, `kotlin_class = 'MissionTable'`): `table` (0x09FB41B4),
  `maxCount` (84), `layout` (`'unbound'` - the 16-byte record above; another engine is another layout), `storyVar`
  (0x5011), `storyLines` (0x09EBFC38). A `missions` field (`type = 'ref'`, `record = 'gen3_missions'`, default none) in
  `gamedata/schema/gen3_config.toml` and `NativeConfig` (`shared/.../data/NativeReader.kt`), set in
  `gamedata/gen3/hacks/unbound.toml` on every Unbound config; `make gamedata` regenerates `NativeConfigsGen.kt`.
- Unbound's 0x5000+ vars: a `varBanks` entry on `GUIDE_TABLES_UNBOUND` (`gamedata/gen3/records/ported.toml`) once the
  address is known, so `SaveProgress.variable(id)` (`shared/.../data/GuideRom.kt:252`) reads them (and GUIDE can too).
  If the store isn't SaveBlock1-relative, `SaveBank` gains an absolute address.
- `shared/.../data/Missions.kt` (pure, tested): `MissionRecord` decode from ROM bytes, `MissionState` (NOT STARTED /
  ACTIVE / REWARD / DONE by the thresholds), `MissionLog` (each mission's state + step states, the story's line index).
  Read in the sample next to `progress` (`NativeReader.kt:548`, 84 u16s) onto `SnapshotView.missions`.
- `shared/.../data/RomMissionText.kt`: names / descriptions / steps / story lines read through `PokedexSource.reader`,
  cached in memory per ROM (`RomItemText`'s pattern: `use(t)` resets on a new ROM, failures not cached, nothing on disk).
  `Gen3Text.decode` (`Pokedex.kt:2160`) gains an optional buffers map so FD 01 (player name) and FD 06 (rival, FireRed's
  SaveBlock1 rivalName, checked on the fixture) are filled; a buffer we can't fill is dropped as today. Line breaks kept.

**Tab plumbing** (HUNT / BOXES' pattern):
- `"MISSIONS"` in `COMPANION_TABS` (`shared-ui/.../companion/CompanionSettings.kt:571`), not in the bar's defaults: it
  sits under MORE until picked in TAB BAR. Available when `snapshot.missions != null` (`CompanionScreen.kt:334`).
  `companionTabLabel` "MISSIONS" (`CompanionScreen.kt:1174`); a pixel icon in `TabIcons.forTab` (a notepad with a tick, our
  own drawing) and a `ModernIcons` glyph; HOME shortcut eligible by itself (`HomeTab.shortcutTargets`).
- NEW tag: `NewFeatures.MISSIONS_TAB` in `ALL`, on its TAB BAR row (`CompanionSettingsScreen.kt:259`).
- Text: our words (MISSIONS, NOT STARTED, ACTIVE, REWARD, DONE, STORY, "{0} OF {1} DONE", "Collect your reward from the
  person who asked.", filter names, empty states) with eight translations in `TrCompanion.kt`. The game's text stays the
  game's language.

**Look** (`shared-ui/.../companion/ui/MissionsScreen.kt`, SUMMARY MINT pieces, `optionLook`, dark-mode safe):
- Title window: MISSIONS + "12 OF 83 DONE"; a filter `OptionButton` opening an `OptionSelector` (ALL / ACTIVE / REWARD /
  DONE / NOT STARTED, whichever the game's log has), remembered for the session.
- First, the STORY band: "A Hero's Journey" with its current line (the start menu's objective).
- Then `OptionListWindow` rows in the game's order, REWARD first (it wants an action): name + a `GameTag` state tag
  (REWARD gold, ACTIVE blue, DONE green, NOT STARTED grey; colours from `OptionColors`, no bare white / black).
- Tap a row = it opens in place (one at a time, like GUIDE's `GuideUiState.tap`): the description, then its steps with a
  ball per step (done / to do), a step not yet reached hidden behind a tap (hint-first: "NEXT STEP" -> its text), REWARD's
  line. `EntryRow` is private to GUIDE: the row is written for this screen, sharing GUIDE's tag / hint pieces where they're
  already public, not by generalising GUIDE.
- Not-started missions aren't listed (the game's own log leaves them out; its INACTIVE filter stays empty), and a
  checklist's items not found yet read ?????? as in the game: nothing ahead is named, so no SPOILERS gate.
- D-pad: rows are stops (`focusRow`), the open one `gbaFocusRing`; BACK closes an open row first (`CompanionBackHandler`).
  Short companion (RG DS) and the window on one screen checked.

**Manual and docs**: `docs/manual/missions.md` (second person, no dashes, invented names in shots), the tab added to
`companion.md`'s list and MORE, `sections.yml`, synonyms ("quests", "quest log", "side quests") in `synonyms.yml`;
README's feature list; CLAUDE.md a short paragraph (where the table and vars are, how to add a game); docs-shots get a
`Shot` with invented missions (`ui-preview/src/render/DocsShots.kt`).

## 4. First version vs later

In: Unbound (EN / FR / IT / ES), read-only, the tab, story line, states, steps, spoilers, HOME shortcut.

Later (each its own reader on the same `MissionLog` model): the expansion quest menu family (Lazarus, Mariomon, Wishes,
Ceruleum - first check each really fills it), Odyssey's QUESTS, Elite Redux, Rhythm, Rogue's Quest Book; a HOME card;
a "MISSION DONE" popup / HUD line when a state changes; the mission's icon if the +9 field proves simple (else left out);
3DS / Linux ports.

## Build order

0. This plan into `docs/plans/missions-tab.md` (with the ROM scan table), so the repo keeps it.
1. Headless (mgba_dump on the user's save): the vars' store (`call` GetVarPointer 0x0806E455 with 0x5011), the game's
   Quest Log screen paged and compared with the decode, steps' layout, vars poked past each threshold; capture
   `unbound_missions` fixture (README says what was poked).
2. gamedata record + config field + var bank; `make gamedata`, `make gen-check`.
3. `Missions.kt`, `RomMissionText.kt`, the Gen3Text buffers; `MissionsTest` (ROM + `unbound` / `unbound_missions`
   fixtures: 83 records + the story, thresholds rising, every state the game's screen showed; names pinned, prose by CRC).
4. Snapshot field, tab plumbing, `MissionsScreen`, translations, NEW tag.
5. ui-preview shots `$g-missions`, `-open`, `-filter`, `-spoilers` (`-Pgame=UNBOUND`, invented data unless `-Prom`), dark,
   RG DS size, window; one Paparazzi test in `CompanionScreenshotTest`. Read every PNG.
6. Manual + docs-shot; CLAUDE.md note.

## Verification

- `make test-quick T='*MissionsTest'` while working, `make test-quick` before calling it done; `TranslationsTest`,
  `FlaggedFeaturesTest` untouched; no full runs without asking.
- `gradle render -Ponly=missions -Pgame=UNBOUND -Prom=<Unbound>` and the Paparazzi class for the companion, PNGs read.
- `make docs-check` for the new page.
- The decode against the game's own Quest Log on the user's save, headless (step 1), mission by mission.
- No commit without asking.
