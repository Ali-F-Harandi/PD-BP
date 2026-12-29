# 3DS games in the Android app

**3DS and DS games against the GBA ones** (2026-12-04, `docs/plans/3ds-ds-parity.md`: the gaps and the order of work; trim it as items land).
A 3DS game's tabs past PARTY / BAG are their own screens fed whole by `N3dsSession` (`XyDexNow`, `XyGuideNow`, `XyMapNow`, a `TrainerGlance`
on the snapshot for HOME and the plain CARD tab, `GlanceCardScreen`), because the shared Pokedex tables aren't filled for one; the save's blocks
in memory are offsets from the bag's base (`Gen6Reader.SaveBlocks`, found by looking a save file's blocks up in an `n3ds_dump` dump: docs/3DS_GAMES_PLAN.md's
"More of the companion"). The DS games' BOXES come from the save in memory through the SAVE EDITOR's records (`DsBoxes`, tables read by `NdsArt.prefetch`),
their DEX's AREA and GUIDE's EVOLUTIONS from the guide world and the DEX's links (`GuideWorld.wildMaps` / `encounterSets`, `DexDetails.worldCatchSpots`).
No shared runtime starts for a 3DS game (`GameRuntime.start` never runs): what it would have started is started by the activity for the session
(SPOILERS: `n3dsSpoilers`, fed each snapshot), GAME SPEED / SPEED CYCLE set Azahar's speed (`n3dsBasePercent`), and the SETTINGS rows of the
GBA / DS engine and its picture are left out (`CompanionSettings.notInThisGame`: REWIND, SPEED OPTIONS, SHADERS, OVERLAY). GUIDE > NEXT BOSS
on retail X / Y and Omega Ruby / Alpha Sapphire reads the cart's trainers (`Gen6Trainers.Game`: each boss's number found by its name in the cart).
Two of a 3DS game's tables are in its code, not an archive, and are found there by their contents (`Gen6Code`, from the ExeFS `.code` unpacked by
`N3dsImage.unpackCode`): the machines' moves (in the items' order: handed out as TM01-100 then the HMs, the personal records' bit order) and which
picture of the item archive an item draws. What the shared screens ask by id goes through hooks the session sets and clears: `OwnItemNames.lookup`,
`itemIconLookup` (a held item's picture), `ownMoveFacts` (category, accuracy, PP, priority, the cart's description), `OwnTypeChart` (Gen 6's types and chart:
without it the shared type lists fall back to the old games' chart, and a 3DS label like "ELECTRIC" finds no type at all).
USE / GIVE / TAKE in a 3DS game (`N3dsBag`, pure; `N3dsSession.bagJob` runs it off the UI thread) write the party's encrypted records and the bag on the
free field only; what an item does comes from the cart (`Gen6Items`), never a list of ours. `N3dsParty` is the CENTER, TMs and both orders the same way; a
party slot is a place in the game's own list (`Gen6Reader.partyOrder`, changed by its SWITCH), never the record's place in memory. WILD ENCOUNTERS
(`N3dsWild`) is a table in the field module's data, kept by the scene loop since the module is loaded again with its own bytes: check the bytes before any such write. A new write there: plan it in `N3dsBag` with a test, then headless with
a save in the game and a reboot before a device.
CHEATS (2026-12-24): the same `.cheats` file as the other games' under the title id (`cheatCrcOf`), handed to Azahar's own engine by
`N3dsNative.setCheats` (`applyCheats` in the JNI, on the game's thread; ours are marked by their comment, so a file of Azahar's own stays). `CheatFiles`
skips `*` lines, the 3DS lists' comments. BUILT IN stays off there.
A worktree needs `local.properties` (the SDK; `pokedaisy.n3ds=false` without the Azahar submodule), the submodules (`git -c protocol.file.allow=always
submodule update --init` clones them from the main checkout) and `test-fixtures/resources` linked from the main checkout, or the fixture tests skip quietly.

WINDOW SIZE (2026-12-26): Android's Vulkan never says a swapchain no longer fits its window, and a `SurfaceView` that is
laid out again keeps its surface, so both 3DS cores compare the window's size with the swapchain's themselves
(`PresentWindow::CopyToSwapchain`; Azahar RF: `IsResized`) and ask for the window's own size, not `currentExtent` (the last
shown frame's). Before that a touch screen first laid out tiny stayed a stretched blur until the game was started again
(PD-CT8U54). A 1 x 1 layout is a window without its surface: never remade for that.

**A buffer a card refuses comes from other memory** (2026-12-28, a Windows report on an RTX 4070 SUPER: the app closed as any 3DS game
started, "Failed to allocate Stream buffer ... DeviceLocal | HostVisible | HostCoherent"). The video memory the processor can write to is
a few hundred MB for every program at once without Resizable BAR, and the driver can refuse even 8 KiB of it. Upstream only asked for less
of the same; `StreamBuffer::CreateBuffers` (both cores' patches) now goes through every type the processor can write at each size before a
smaller one, and says in the log which refused. Checked with a made-up driver, not on such a card.

**A 3DS game runs out of memory maps, not memory** (2026-12-28). A process has 65,530 of them, each pipeline costs Adreno's driver
several, and the next allocation past that ends the app wherever it is: the driver, its compiler, Android's own drawing, our shader compiler
(`MAP_FAILED`). So a crash in a library that has nothing to do with it, 5 to 40 minutes in and with hundreds of MB free, is this one. Pipelines
built ahead stop at 32,000 maps (`AheadBuilds::MAX_MAPS`, both cores; 49,000 until 1.7.3 beta 3 left too little for the game itself). In play,
Azahar's core counts them every 300 frames on a worker (`MapWatch`, in the log as "Memory maps: N"), and from 48,000 frees the half of its
pipelines longest without a draw (`PipelineCache::FreeUnusedPipelines`); they come back from the driver's cache when a draw needs them. Azahar
RF only has the lower limit: its pipelines are made of parts that others share. How much Adreno gives back for a freed pipeline isn't
measured yet: the "running out: A -> B" line in a report says it. Both cores interpret a shader there is no memory to compile
for (`shader_jit.cpp`); RF also compiles some on a thread of its own, where a failed one has to leave the cache and wake whoever waits for it.

**GAME VOLUME on 3DS games**: Azahar cubes its volume slider (`DspInterface::OutputCallback`, both cores), so `n3dsVolume` sends the cube root
of `GameVolume.gain`, which is an audio taper already. Tapered twice, 45% was all but silent (PD-WF9V5T).
