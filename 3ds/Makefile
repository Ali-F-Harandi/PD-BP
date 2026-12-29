# PokeDaisy for the Nintendo 3DS (homebrew) - see README.md.
#
#   make preview   render the companion from the RAM fixtures into build/shots/
#   make 3ds       build ctr/pokedaisy.3dsx (devkitARM, in Docker)
#   make cia       also ctr/pokedaisy.cia, for the HOME Menu (needs makerom and bannertool on the PATH)
#   make decomps   build pret's FireRed / Emerald (= retail) for the tabs that read a ROM
#   make fixture-roms  build/fixture-*.gba: test ROMs holding a RAM fixture
#   make azahar-test   run the .3dsx in the Azahar emulator, screenshots in build/azahar/
#   make tables    regenerate core/*_gen.c (the app's Kotlin tables + font) and ctr/icon.png

REPO := $(abspath ..)
, := ,
FIXTURES := $(REPO)/test-fixtures/resources/fixtures
# The RAM fixtures are not in the repo (they come from commercial ROMs; see test-fixtures/README.md): the targets
# CI runs (preview, test-scroll) skip without them. The other fixture targets (test-gbdex, test-shiny, ...) need them.
HAVE_FIXTURES := $(wildcard $(FIXTURES)/firered_vanilla/ewram.bin)
BUILD := build
CC ?= cc
CFLAGS ?= -std=c11 -O2 -Wall -Wextra -Werror
CORE_SRC := $(wildcard core/*.c)
comma := ,
DEVKITARM_IMAGE := devkitpro/devkitarm:latest

.PHONY: test-gb-patches test-old3ds test-blocked test-best-effort test-area-gb test-ride test-text-look test-player-look
# Portable scheduling, pixel conversion, worker fallback and log-buffer tests.
# The separate rom_memory_test executable optionally accepts a user's own ROM.
test-old3ds:
	cmake -S test/memory -B $(BUILD)/old3ds-tests -DCMAKE_BUILD_TYPE=Debug
	cmake --build $(BUILD)/old3ds-tests -j4
	ctest --test-dir $(BUILD)/old3ds-tests --output-on-failure

.PHONY: ds-bench-host preview library-preview docs-shots test-scroll test-save test-save-gb test-save-import test-gba-slot test-missions test-lib-saves 3ds-dev cia test-shiny test-shiny-odds test-party-refill test-hunt test-roms test-gbguide test-gbdex test-dex test-font test-card-scale test-tr 3ds decomps fixture-roms azahar-test azahar-battle-test tables clean

$(BUILD)/pd_font_test: $(CORE_SRC) $(wildcard core/*.h) test/font_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -Icore -o $@ $(CORE_SRC) test/font_test.c -lm

test-font: $(BUILD)/pd_font_test
	$(BUILD)/pd_font_test

# The menus' translations (pd_tr_gen.c) match the app's tables and tr_3ds.txt.
test-tr:
	python3 tools/gen_tr.py --check

$(BUILD)/pd_card_scale_test: core/pd_card_scale.c core/pd_card_scale.h test/card_scale_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -Icore -o $@ core/pd_card_scale.c test/card_scale_test.c

# make test-card-scale: the party cards' enlargement, pixel for pixel against the divide-per-pixel version it replaced.
# The support window's schedule and play time (pd_support.c), against the app's.
$(BUILD)/pd_support_test: core/pd_support.c core/pd_support.h test/support_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -Icore -o $@ core/pd_support.c test/support_test.c

test-support: $(BUILD)/pd_support_test
	$(BUILD)/pd_support_test

# The updater's shared parts (pd_update.c): versions, the site's list, the signed list of a release's files.
UPDATE_SRC = core/pd_update.c core/pd_update_sign.c core/pd_update.h
$(BUILD)/pd_update_test: $(UPDATE_SRC) test/update_test.c test/update_test_keys.h
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -Icore -DPD_UPDATE_TEST_KEYS='"../test/update_test_keys.h"' -o $@ $(filter %.c,$^)

test-update: $(BUILD)/pd_update_test
	$(BUILD)/pd_update_test

test-card-scale: $(BUILD)/pd_card_scale_test
	$(BUILD)/pd_card_scale_test

$(BUILD)/pd_stats_test: $(CORE_SRC) $(wildcard core/*.h) test/stats_test.c desktop/pd_png.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/stats_test.c desktop/pd_png.c -lm

$(BUILD)/pd_dex_test: $(CORE_SRC) $(wildcard core/*.h) test/dex_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(filter-out core/pd_game.c,$(CORE_SRC)) test/dex_test.c -lm

$(BUILD)/pd_gb_dex_test: $(CORE_SRC) $(wildcard core/*.h) test/gb_dex_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(filter-out core/pd_game.c,$(CORE_SRC)) test/gb_dex_test.c -lm

# make test-gbdex: the Game Boy POKéDEX flags vs the app's captured WRAM (fixtures dir = $(FIXTURES)).
test-gbdex: $(BUILD)/pd_gb_dex_test
	$(BUILD)/pd_gb_dex_test $(FIXTURES) "$(ROMS)/gbc"

$(BUILD)/pd_gb_guide_test: $(CORE_SRC) $(wildcard core/*.h) test/gb_guide_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(filter-out core/pd_game.c,$(CORE_SRC)) test/gb_guide_test.c -lm

# make test-gbguide: Red / Blue / Yellow's NEXT BOSS vs the app's facts and fixtures.
test-gbguide: $(BUILD)/pd_gb_guide_test
	$(BUILD)/pd_gb_guide_test $(FIXTURES)

$(BUILD)/pd_rom_ids_test: $(CORE_SRC) $(wildcard core/*.h) test/rom_ids_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/rom_ids_test.c -lm

# make test-roms ROMS=<dir>: every ROM in the folders under <dir> is recognised.
test-roms: $(BUILD)/pd_rom_ids_test
	$(BUILD)/pd_rom_ids_test $(ROMS)

$(BUILD)/pd_missions_test: $(CORE_SRC) $(wildcard core/*.h) test/missions_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/missions_test.c -lm

$(BUILD)/pd_mon_art_test: $(CORE_SRC) $(wildcard core/*.h) test/mon_art_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -D_DEFAULT_SOURCE -o $@ $(CORE_SRC) test/mon_art_test.c -lm

# make test-mon-art [ROM_DIR=<dir>]: FOLLOWER's sprites from Heart and Soul, R.O.W.E., Recharged Yellow and Seaglass (the
# app's MonArt): as many species as the app keeps from each (a ROM that isn't there is skipped).
test-mon-art: $(BUILD)/pd_mon_art_test
	$(BUILD)/pd_mon_art_test "$(ROM_DIR)"

$(BUILD)/pd_expansion_auto_test: $(CORE_SRC) $(wildcard core/*.h) test/expansion_auto_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/expansion_auto_test.c -lm

# make test-expansion-auto [ROM_DIR=<dir>]: expansion games read by themselves (pd_expansion_auto.c) vs the app's
# ExpansionAutoTest: Wishes / Generation 3 Evolved against their own configs on their fixtures, Homestead / Crestfall /
# Journey's tables, retail and older shapes left alone (a ROM or fixture that isn't there is skipped).
test-expansion-auto: $(BUILD)/pd_expansion_auto_test
	$(BUILD)/pd_expansion_auto_test "$(ROM_DIR)" "$(FIXTURES)"

$(BUILD)/pd_hack_reads_test: $(CORE_SRC) $(wildcard core/*.h) test/hack_reads_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) $(if $(SAN),-fsanitize=address$(,)undefined) -o $@ $(CORE_SRC) test/hack_reads_test.c -lm

# make test-hack-reads [ROM_DIR=<dir>] [GB_ROM_DIR=<dir>] [FIXTURES=<dir>[:<dir>]] [SAN=1]: hacks read over their own ROM and
# fixture - party, bag, money, place, a battle - against what the app's decode tests expect (a ROM that isn't there is skipped).
test-hack-reads: $(BUILD)/pd_hack_reads_test
	$(BUILD)/pd_hack_reads_test "$(ROM_DIR)" "$(GB_ROM_DIR)" "$(FIXTURES)"

$(BUILD)/pd_kit_test: $(CORE_SRC) $(wildcard core/*.h) test/kit_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) $(if $(SAN),-fsanitize=address$(,)undefined) -o $@ $(CORE_SRC) test/kit_test.c -lm

# make test-kit [ROM_DIR=<dir>] [SAN=1]: game kits in this core (pd_kit.c) on the example and official kits, with each one's
# ROM and fixture where they're there.
test-kit: $(BUILD)/pd_kit_test
	$(BUILD)/pd_kit_test "$(REPO)" "$(ROM_DIR)" "$(FIXTURES)"

$(BUILD)/pd_blocked_test: $(CORE_SRC) $(wildcard core/*.h) test/blocked_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) $(if $(SAN),-fsanitize=address$(,)undefined) -o $@ $(CORE_SRC) test/blocked_test.c -lm

# make test-blocked: games removed at their makers' request aren't read (pd_blocked.h), and their page fits.
test-blocked: $(BUILD)/pd_blocked_test
	$(BUILD)/pd_blocked_test

$(BUILD)/pd_library_patch_test: $(CORE_SRC) $(wildcard core/*.h) test/library_patch_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/library_patch_test.c -lm

$(BUILD)/pd_settings_file_test: ../linux/settings_file.c ../linux/settings_file.h host/pd_settings_layout.h test/settings_file_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ ../linux/settings_file.c test/settings_file_test.c

# make test-settings-file: SETTINGS FILE's files on the 3DS / Vita: what goes in, what an import changes and keeps.
.PHONY: test-settings-file
test-settings-file: $(BUILD)/pd_settings_file_test
	$(BUILD)/pd_settings_file_test

# make test-library-patch: PATCH A ROM in the library, the game found and the patched one written and listed.
.PHONY: test-library-patch
test-library-patch: $(BUILD)/pd_library_patch_test
	$(BUILD)/pd_library_patch_test

$(BUILD)/pd_settings_game_test: $(CORE_SRC) $(wildcard core/*.h) test/settings_game_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/settings_game_test.c -lm

# make test-settings-game: per-game settings (pd_settings_save_game: SETTINGS FOR's files).
test-settings-game: $(BUILD)/pd_settings_game_test
	$(BUILD)/pd_settings_game_test

$(BUILD)/pd_area_map_test: $(CORE_SRC) $(wildcard core/*.h) test/area_map_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/area_map_test.c -lm

# make test-area-map [ROM_DIR=<dir>]: AREA maps (pd_area_map.c) vs the app's AreaMapTest on English FireRed rev 1, Emerald
# and Unbound (a ROM that isn't there is skipped); gen_area_maps.py --check first.
test-area-map: $(BUILD)/pd_area_map_test
	python3 tools/gen_area_maps.py --check
	ROM_DIR="$(ROM_DIR)" $(BUILD)/pd_area_map_test

$(BUILD)/pd_area_gb_test: $(CORE_SRC) $(wildcard core/*.h) test/area_gb_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/area_gb_test.c -lm

$(BUILD)/pd_ride_test: $(CORE_SRC) $(wildcard core/*.h) test/ride_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/ride_test.c -lm

$(BUILD)/pd_text_look_test: $(CORE_SRC) $(wildcard core/*.h) test/text_look_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/text_look_test.c -lm

$(BUILD)/pd_player_look_test: $(CORE_SRC) $(wildcard core/*.h) test/player_look_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/player_look_test.c -lm

# make test-player-look [ROM_DIR=<dir>] [APP=<the app's app/build/player-look>]: PLAYER LOOK (pd_player_look.c) on the
# retail carts and the hacks the app dresses, PlayerLookTest.everyHeroInEveryGame; with APP each patch is compared with
# the app's own (run that test first). gen_player_look.py --check first.
test-player-look: $(BUILD)/pd_player_look_test
	python3 tools/gen_player_look.py --check
	$(BUILD)/pd_player_look_test "$(ROM_DIR)" $(APP)

# make test-text-look [ROM_DIR=<dir>] [OUT=<dir>]: TEXT LOOK (pd_text_look.c) on English FireRed, LeafGreen and Emerald,
# the app's PlayerLookTest.textLooks; OUT gets each patch as romblocks text. gen_text_look.py --check first.
test-text-look: $(BUILD)/pd_text_look_test
	python3 tools/gen_text_look.py --check
	$(BUILD)/pd_text_look_test "$(ROM_DIR)" $(OUT)

# make test-ride [ROM_DIR=<dir>]: RIDE ON (pd_ride.c) on English FireRed, LeafGreen, Emerald, Ruby and Sapphire, the app's
# RideOnTest's checks; gen_ride.py --check first.
test-ride: $(BUILD)/pd_ride_test
	python3 tools/gen_ride.py --check
	$(BUILD)/pd_ride_test "$(ROM_DIR)"

# make test-area-gb [GB_ROM_DIR=<dir>]: the Game Boy games' AREA maps (pd_area_gb.c) vs the app's Gen1AreaMapTest /
# Gen2AreaMapTest on English Red, Blue, Yellow, Crystal rev 1 and Gold (a cart that isn't there is skipped).
test-area-gb: $(BUILD)/pd_area_gb_test
	$(BUILD)/pd_area_gb_test "$(GB_ROM_DIR)"

# make test-missions ROMS=<dir with the ROMs>: MISSIONS (pd_missions.c) vs the app's MissionsTest / QuestMenuMissionsTest on
# the same saves (Unbound, Lazarus, Super Mariomon, Odyssey; a ROM that isn't there is skipped). FIXTURES may list several
# folders, ':' between them.
test-missions: $(BUILD)/pd_missions_test
	$(BUILD)/pd_missions_test "$(FIXTURES)" "$(ROMS)"

# make test-best-effort ROMS=<dir with the ROMs>: BEST EFFORT's automatic match on the app's BestEffortTest games (a ROM or
# save that isn't there is skipped). FIXTURES may list several folders, ':' between them.
test-best-effort: $(BUILD)/pd_best_effort_test
	$(BUILD)/pd_best_effort_test "$(FIXTURES)" "$(ROMS)"

$(BUILD)/pd_best_effort_test: $(CORE_SRC) $(wildcard core/*.h) test/best_effort_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/best_effort_test.c -lm

$(BUILD)/pd_shiny_test: $(CORE_SRC) $(wildcard core/*.h) test/shiny_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/shiny_test.c -lm

$(BUILD)/pd_shiny_odds_test: $(CORE_SRC) $(wildcard core/*.h) test/shiny_odds_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/shiny_odds_test.c -lm

$(BUILD)/pd_party_refill_test: $(CORE_SRC) $(wildcard core/*.h) test/party_refill_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/party_refill_test.c -lm

$(BUILD)/pd_hunt_test: $(CORE_SRC) $(wildcard core/*.h) test/hunt_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/hunt_test.c -lm

$(BUILD)/pd_gb_patches_test: core/pd_gb_patches.c core/pd_gb_patches.h core/pd_hm_free_gb_gen.c core/pd_sha1.c core/pd_sha1.h test/gb_patches_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ core/pd_gb_patches.c core/pd_hm_free_gb_gen.c core/pd_sha1.c test/gb_patches_test.c

# make test-gb-patches: GAMEPLAY's Game Boy patches (pd_gb_patches.c) on the carts in $(ROMS)/gbc, where the app's tests
# pin them; carts not on this machine are skipped. The generated NO HMS table is checked first.
ROMS ?= $(HOME)/Downloads/Game ROMs & Emulation
test-gb-patches: $(BUILD)/pd_gb_patches_test
	python3 tools/gen_hm_free_gb.py --check
	$(BUILD)/pd_gb_patches_test "$(ROMS)"

# make test-shiny-odds: SHINY ODDS' roller (pd_shiny_odds.c) over a GBA memory of its own; no ROM or fixture needed.
test-shiny-odds: $(BUILD)/pd_shiny_odds_test
	$(BUILD)/pd_shiny_odds_test

# make test-hunt: SHINY HUNT's counter (pd_hunt.c), its RESETS hunts; no ROM or fixture needed.
test-hunt: $(BUILD)/pd_hunt_test
	$(BUILD)/pd_hunt_test

# make test-save-note: the note of the loaded save after a state load (pd_save_note); no ROM or fixture needed.
.PHONY: test-save-note
$(BUILD)/pd_save_note_test: core/pd_save_note.c core/pd_save_note.h core/pd_game.h test/save_note_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -Icore -o $@ core/pd_save_note.c test/save_note_test.c

test-save-note: $(BUILD)/pd_save_note_test
	$(BUILD)/pd_save_note_test

# make test-party-refill: INFINITE HP / PP's party side (pd_party_refill) on each form of record; no ROM or fixture needed.
test-party-refill: $(BUILD)/pd_party_refill_test
	$(BUILD)/pd_party_refill_test

# make test-shiny ROMS=<dir with the ROMs>: retail Emerald's shiny marks and icons on the emerald_shiny_battle fixture.
test-shiny: $(BUILD)/pd_shiny_test
	$(BUILD)/pd_shiny_test $(FIXTURES) $(ROMS)

$(BUILD)/pd_card_test: $(CORE_SRC) $(wildcard core/*.h) test/card_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(filter-out core/pd_game.c,$(CORE_SRC)) test/card_test.c -lm

$(BUILD)/pd_guide_test: $(CORE_SRC) $(wildcard core/*.h) test/guide_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(filter-out core/pd_game.c,$(CORE_SRC)) test/guide_test.c -lm

# make test-guide ROMS=<dir with the ROMs>: every hack boss team reads sanely from its ROM.
test-guide: $(BUILD)/pd_guide_test
	$(BUILD)/pd_guide_test $(ROMS) $(FIXTURES)

# make test-card ROMS=<dir with the ROMs>: the cards vs the CRCs of TrainerCardTest.
test-card: $(BUILD)/pd_card_test
	$(BUILD)/pd_card_test $(FIXTURES) $(ROMS)

test-dex: $(BUILD)/pd_dex_test
	$(BUILD)/pd_dex_test $(FIXTURES)

test-stats: $(BUILD)/pd_stats_test
	python3 tools/gen_stats.py --check
	python3 tools/gen_experience.py --check
	@mkdir -p $(BUILD)/stats-shots
	$(BUILD)/pd_stats_test $(FIXTURES)/emerald_vanilla BPEE $(BUILD)/stats-shots
	$(BUILD)/pd_stats_test $(FIXTURES)/firered_vanilla BPRE $(BUILD)/stats-shots

$(BUILD)/pd_preview: $(CORE_SRC) $(wildcard core/*.h) desktop/pd_preview.c desktop/pd_png.c desktop/pd_png.h
	@mkdir -p $(BUILD)
	# -Icore: linux/pd_env.h (the host contract the preview draws against) includes core/pd_achievements.h.
	$(CC) $(CFLAGS) -Icore -o $@ $(CORE_SRC) desktop/pd_preview.c desktop/pd_png.c -lm

# The library on real files (both screens a PNG per page): ROMs and saves are read where they are, never written - the
# save tools' writes land in build/library-shots/. LIBRARY_ROMS / LIBRARY_SAVES move them.
LIBRARY_ROMS ?= $(HOME)/Downloads/Game ROMs & Emulation/gba
LIBRARY_SAVES ?= $(HOME)/Documents/RetroArch/saves/mGBA
$(BUILD)/pd_library_preview: $(CORE_SRC) $(wildcard core/*.h) desktop/pd_library_preview.c desktop/pd_png.c desktop/pd_png.h
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) desktop/pd_library_preview.c desktop/pd_png.c -lm

library-preview: $(BUILD)/pd_library_preview
	@mkdir -p $(BUILD)/library-shots
	$(BUILD)/pd_library_preview "$(LIBRARY_ROMS)" "$(LIBRARY_SAVES)" $(BUILD)/library-shots $(FIXTURES)/firered_vanilla "$(LIBRARY_ROMS)/Pokemon - FireRed Version (USA, Europe) (Rev 1).gba"

# The install guide's screenshots (docs/manual/3ds.md): the library on made-up files, no ROM or save read.
DOCS_SHOTS ?= ../docs/manual/shots
$(BUILD)/pd_docs_shots: $(CORE_SRC) $(wildcard core/*.h) desktop/pd_docs_shots.c desktop/pd_png.c desktop/pd_png.h
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) desktop/pd_docs_shots.c desktop/pd_png.c -lm

docs-shots: $(BUILD)/pd_docs_shots
	$(BUILD)/pd_docs_shots $(DOCS_SHOTS)
	python3 ../scripts/png_deflate.py $(DOCS_SHOTS)/3ds-*.png  # pd_png writes stored blocks: 5 MB a shot otherwise

# The save tools' core (pd_save.c) on real saves: read, written the game's way and read back, a move, the money, trades.
$(BUILD)/pd_save_test: $(CORE_SRC) $(wildcard core/*.h) test/save_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/save_test.c -lm

test-save: $(BUILD)/pd_save_test
	python3 tools/gen_save_tables.py --check
	$(BUILD)/pd_save_test "BPRE=$(LIBRARY_SAVES)/Pokemon - FireRed Version (USA, Europe) (Rev 1).srm" \
		"BPEE=$(LIBRARY_SAVES)/Pokemon - Emerald Version (USA, Europe).srm" "AXVE=$(LIBRARY_SAVES)/Pokemon - Ruby Version (USA, Europe) (Rev 1).sav"

# IMPORT SAVE's reading of other emulators' files (pd_save_import.c): made-up saves, then the player's own. SAVE_IMPORT_CASES: the
# folder the app's GbaSaveImportRealTest wrote (GBA_IMPORT_OUT), to give the same answers and bytes.
SAVE_IMPORT_CASES ?=
$(BUILD)/pd_save_import_test: core/pd_save_import.c core/pd_save_import.h $(CORE_SRC) test/save_import_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/save_import_test.c -lm

test-save-import: $(BUILD)/pd_save_import_test
	$(BUILD)/pd_save_import_test "BPRE:retail=$(LIBRARY_SAVES)/Pokemon - FireRed Version (USA, Europe) (Rev 1).srm" \
		"BPEE:retail=$(LIBRARY_SAVES)/Pokemon - Emerald Version (USA, Europe).srm" "AXVE:retail=$(LIBRARY_SAVES)/Pokemon - Ruby Version (USA, Europe) (Rev 1).sav" \
		"AXPE:retail=$(LIBRARY_SAVES)/Pokemon - Sapphire Version (USA, Europe) (Rev 1).sav" "BPRE:hack=$(LIBRARY_SAVES)/Pokemon - Unbound (v2.1.1.1).sav" \
		$(if $(SAVE_IMPORT_CASES),"cases=$(SAVE_IMPORT_CASES)")

# GBA SLOT's rules (pd_gba_slot.c): made-up saves, then a real migration's. GBA_SLOT_CASE: CODE=the GBA save before=after.
GBA_SLOT_CASE ?=
$(BUILD)/pd_gba_slot_test: core/pd_gba_slot.c core/pd_gba_slot.h $(CORE_SRC) test/gba_slot_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/gba_slot_test.c -lm

test-gba-slot: $(BUILD)/pd_gba_slot_test
	$(BUILD)/pd_gba_slot_test $(if $(GBA_SLOT_CASE),"$(GBA_SLOT_CASE)")

# The Game Boy saves' core (pd_save_gb.c) on the player's own carts and saves (skipped where there are none). SAVE_GB_EDITED /
# SAVE_GB_TRADED: folders the app's GbSaveRealTest wrote (GB_EDIT_OUT, GB_TRADE_OUT), to compare with byte for byte.
GB_ROMS ?= $(LIBRARY_ROMS)/../gbc
SAVE_GB_EDITED ?=
SAVE_GB_TRADED ?=
$(BUILD)/pd_save_gb_test: $(CORE_SRC) $(wildcard core/*.h) test/save_gb_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(filter-out core/pd_save_gb.c,$(CORE_SRC)) test/save_gb_test.c -lm

save_gb = "$(1)=$(GB_ROMS)/$(2)=$(LIBRARY_SAVES)/$(3)=$(if $(SAVE_GB_EDITED),$(SAVE_GB_EDITED)/$(1).sav)=$(if $(SAVE_GB_TRADED),$(SAVE_GB_TRADED)/$(1).sav)"
GB_YELLOW_SAVE := Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).sav
test-save-gb: $(BUILD)/pd_save_gb_test
	$(BUILD)/pd_save_gb_test \
		$(call save_gb,RED,Pokemon - Red Version (USA$(comma) Europe) (SGB Enhanced).gb,Pokemon - Red Version (USA$(comma) Europe) (SGB Enhanced).sav) \
		$(call save_gb,BLUE,Pokemon - Blue Version (USA$(comma) Europe) (SGB Enhanced).gb,Pokemon - Red Version (USA$(comma) Europe) (SGB Enhanced).sav) \
		$(call save_gb,YELLOW,Pokemon - Yellow Version - Special Pikachu Edition (USA$(comma) Europe) (CGB+SGB Enhanced).gb,$(GB_YELLOW_SAVE)) \
		$(call save_gb,YELLOW_DE,Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC$(comma)SGB Enhanced).gb,$(GB_YELLOW_SAVE)) \
		$(call save_gb,YELLOW_FR,Pokemon - Version Jaune - Edition Speciale Pikachu (France) (GBC$(comma)SGB Enhanced).gb,$(GB_YELLOW_SAVE)) \
		$(call save_gb,YELLOW_IT,Pokemon - Versione Gialla - Speciale Edizione Pikachu (Italy) (GBC$(comma)SGB Enhanced).gb,$(GB_YELLOW_SAVE)) \
		$(call save_gb,YELLOW_ES,Pokemon - Edicion Amarilla - Edicion Especial Pikachu (Spain) (GBC$(comma)SGB Enhanced).gb,$(GB_YELLOW_SAVE)) \
		$(call save_gb,GOLD,Pokemon - Gold Version (USA$(comma) Europe) (SGB Enhanced) (GB Compatible).gbc,Pokemon - Gold Version (USA$(comma) Europe) (SGB Enhanced) (GB Compatible).sav) \
		$(call save_gb,SILVER,Pokemon - Silver Version (USA$(comma) Europe) (SGB Enhanced) (GB Compatible).gbc,Pokemon - Silver Version (USA$(comma) Europe) (SGB Enhanced) (GB Compatible).sav) \
		$(call save_gb,CRYSTAL,Pokemon - Crystal Version (USA).gbc,Pokemon - Crystal Version (USA).sav)

# The tabs that read the ROM (MAP, POKéDEX, GUIDE) need one: pret's decomps
# build byte-identical to retail (make decomps, below); without them those
# tabs show their "not available" notices. Point FR_ROM / EM_ROM at builds you
# already have (make preview FR_ROM=...).
FR_ROM ?= $(BUILD)/decomps/pokefirered/pokefirered_rev1.gba
EM_ROM ?= $(BUILD)/decomps/pokeemerald/pokeemerald.gba
rom_if = $(if $(wildcard $(1)),$(1),)
# The Game Boy fixtures need their cart (the shots are skipped without it): retail Red, Blue, Yellow, Crystal, Gold,
# Silver, linked or copied under these names (make preview GB_ROMS=<dir>).
GB_ROMS ?= $(BUILD)/roms
gb_preview = $(if $(wildcard $(GB_ROMS)/$(2)),$(BUILD)/pd_preview $(FIXTURES)/$(1) GB $(BUILD)/shots $(1) $(GB_ROMS)/$(2),@echo "preview: no $(GB_ROMS)/$(2), $(1) skipped")

# make test-scroll: a list dragged on the bottom screen is redrawn alone (pd_ui_draw_scrolled, the press, each step and the
# release), and every such picture must equal a whole redraw pixel for pixel: DEX, BAG, GUIDE, SETTINGS and MAP's PLACES, small and
# normal font, a field and a battle fixture. A mismatch's pictures go to build/scroll-shots/.
scroll_check = PD_PREVIEW_DEX_ONLY=1 PD_PREVIEW_SCROLL_CHECK=1 $(1) $(BUILD)/pd_preview $(FIXTURES)/$(2) $(3) $(BUILD)/scroll-shots $(2) $(call rom_if,$(4))
ifeq ($(HAVE_FIXTURES),)
test-scroll preview:
	@echo "$@: no RAM fixtures in $(FIXTURES) (see test-fixtures/README.md), skipped"
else
test-scroll: $(BUILD)/pd_preview
	@mkdir -p $(BUILD)/scroll-shots
	$(call scroll_check,,firered_vanilla,BPRE,$(FR_ROM))
	$(call scroll_check,PD_PREVIEW_NORMAL_FONT=1,firered_vanilla,BPRE,$(FR_ROM))
	$(call scroll_check,,emerald_vanilla,BPEE,$(EM_ROM))
	$(call scroll_check,PD_PREVIEW_NORMAL_FONT=1,emerald_vanilla,BPEE,$(EM_ROM))
	$(call scroll_check,,emerald_de_battle,BPEE,$(EM_ROM))
	$(call scroll_check,PD_PREVIEW_NORMAL_FONT=1,emerald_de_battle,BPEE,$(EM_ROM))

preview: $(BUILD)/pd_preview
	@mkdir -p $(BUILD)/shots
	$(BUILD)/pd_preview $(FIXTURES)/firered_vanilla BPRE $(BUILD)/shots firered $(call rom_if,$(FR_ROM))
	$(BUILD)/pd_preview $(FIXTURES)/emerald_vanilla BPEE $(BUILD)/shots emerald $(call rom_if,$(EM_ROM))
	# German Emerald keeps English's RAM layout: the only Emerald battle fixture
	# (wild; the preview also turns it into a trainer battle, kept as a fixture
	# of its own in build/fixtures/emerald_trainer for make fixture-roms).
	@mkdir -p $(BUILD)/fixtures/emerald_trainer
	PD_PREVIEW_TRAINER_DIR=$(BUILD)/fixtures/emerald_trainer \
		$(BUILD)/pd_preview $(FIXTURES)/emerald_de_battle BPEE $(BUILD)/shots emerald-battle $(call rom_if,$(EM_ROM))
	$(call gb_preview,red,red.gb)
	$(call gb_preview,blue,blue.gb)
	$(call gb_preview,yellow,yellow.gb)
	$(call gb_preview,crystal,crystal.gbc)
	$(call gb_preview,gold,gold.gbc)
	$(call gb_preview,silver,silver.gbc)
endif

decomps:
	test/build_decomps.sh

tables:
	python3 tools/gen_experience.py
	python3 tools/gen_stats.py
	python3 tools/gen_tables.py
	python3 tools/gen_map_tables.py
	python3 tools/gen_guide.py
	python3 tools/gen_gb_world.py
	python3 tools/gen_randomized.py
	python3 tools/gen_font.py
	python3 tools/gen_font_cjk.py
	python3 tools/gen_tr.py
	python3 tools/gen_support_qr.py
	python3 tools/gen_icon.py
	python3 tools/gen_icons.py
	python3 tools/gen_save_tables.py
	python3 tools/gen_ds_items.py
	python3 tools/gen_set_names.py
	python3 tools/gen_gen8_names.py
	python3 tools/gen_area_maps.py

# The repo is mounted whole: the build needs third_party/mgba next to 3ds/.
3ds:
	docker run --rm -v "$(REPO):/repo" -w /repo/3ds/ctr $(DEVKITARM_IMAGE) \
		bash -c "cmake -S . -B build -DCMAKE_BUILD_TYPE=Release \
			-DCMAKE_TOOLCHAIN_FILE=/repo/third_party/mgba/src/platform/3ds/CMakeToolchain.txt \
			&& cmake --build build -j$$(nproc) && cp build/pokedaisy.3dsx ."

# The HOME Menu install (FBI): the same ELF packed with the banner and the permissions (tools/make_cia.sh). A release's
# comes from .github/workflows/3ds.yml, which attaches it with its QR code.
PD_APP_VERSION = $(shell sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' ../app/build.gradle.kts)
cia: 3ds
	tools/make_cia.sh ctr/build/pokedaisy.elf ctr/pokedaisy.cia $(PD_APP_VERSION)

# The DS spike's desktop bench (ds/, docs/plans/3ds-ds-games.md): the dev build's DSperate and benchmark as a Linux tool, in
# Docker (DSperate embeds its blobs as ELF sections, so not a Mac build). It makes the states the console starts from and
# the frame hashes the console's are checked against: build/dsbench-linux/pd_dsbench_host.
ds-bench-host:
	docker run --rm -v "$(REPO):/repo" -w /repo/3ds debian:bookworm bash -c \
		"apt-get update -qq && apt-get install -y -qq --no-install-recommends cmake g++ make >/dev/null \
			&& cmake -S ds -B build/dsbench-linux -DCMAKE_BUILD_TYPE=Release && cmake --build build/dsbench-linux -j$$(nproc)"

# The dev build: the Wi-Fi link (tools/pdlink.py) and an SD folder of its own. Never a player's build. The last step
# runs without make's job server: devkitARM 16.1's lto1 stopped on it with an internal error (opts-common.cc
# return_token) at the link; the same link run by hand went through.
3ds-dev:
	docker run --rm -v "$(REPO):/repo" -w /repo/3ds/ctr $(DEVKITARM_IMAGE) \
		bash -c "cmake -S . -B build-dev -DCMAKE_BUILD_TYPE=Release -DPD_DEV=ON \
			-DCMAKE_TOOLCHAIN_FILE=/repo/third_party/mgba/src/platform/3ds/CMakeToolchain.txt \
			&& cmake --build build-dev -j$$(nproc) --target mgba pd_armgba pd_gpsp \
			&& cmake --build build-dev -j1 && cp build-dev/pokedaisy.3dsx pokedaisy-dev.3dsx"

# pd_sim: the real cores (armGBA's interpreter for GBA games, mGBA for Game Boy ones, gpSP's interpreter with
# PD_SIM_CORE=gpsp), the real ROMs and the app's host logic, no console (desktop/sim/).
$(BUILD)/sim/pd_sim: $(CORE_SRC) $(wildcard core/*.h) $(wildcard host/*) $(wildcard emu/*) desktop/sim/pd_sim.c desktop/sim/CMakeLists.txt \
		$(wildcard ../linux/*.c ../linux/*.h ../shared/src/commonMain/cpp/pk_*.c ../shared/src/commonMain/cpp/pk_*.h) \
		$(wildcard ../third_party/gpsp/*.c ../third_party/gpsp/*.cc ../third_party/gpsp/*.h ../third_party/patches/gpsp-pokedaisy.patch)
	cmake -S desktop/sim -B $(BUILD)/sim -DCMAKE_BUILD_TYPE=RelWithDebInfo -DCMAKE_POLICY_VERSION_MINIMUM=3.5 >/dev/null
	cmake --build $(BUILD)/sim --target pd_sim -j8

.PHONY: sim sim-test
sim: $(BUILD)/sim/pd_sim

# Each script in test/sim_*.txt, after sim_boot.txt, on the player's ROMs and saves (the saves are copied first).
ROM_DIR ?= $(HOME)/Downloads/Game ROMs & Emulation/gba
SAVE_DIR ?= $(HOME)/Documents/RetroArch/saves/mGBA
FR_NAME := Pokemon - FireRed Version (USA, Europe) (Rev 1)
EM_NAME := Pokemon - Emerald Version (USA, Europe)
sim-test: sim
	@mkdir -p $(BUILD)/sim/out
	@for g in "$(FR_NAME)" "$(EM_NAME)"; do for t in test/sim_[!bg]*.txt test/sim_battle.txt; do \
		[ "$$t" = test/sim_boot.txt ] && continue; \
		o="$(BUILD)/sim/out/$$(echo "$$g" | tr -cd 'A-Za-z')-$$(basename $$t .txt)"; mkdir -p "$$o"; \
		cat test/sim_boot.txt "$$t" | $(BUILD)/sim/pd_sim "$(ROM_DIR)/$$g.gba" "$(SAVE_DIR)/$$g.srm" "$$o" | tail -3 | sed "s|^|$$t: |" || exit 1; \
	done; done

# The Game Boy games' script on English Yellow (its ROM in GB_ROM_DIR, its save copied first).
GB_ROM_DIR ?= $(HOME)/Downloads/Game ROMs & Emulation/gbc
YELLOW_NAME := Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced)
# The Game Boy core's speed-ups (emu/pd_sm83.c, pd_gb_sound.inc) against mGBA's own, frame by frame, on every Game Boy ROM
# of GB_ROM_DIR with its save (read, never written): plain, with states on the way, and with frames skipped.
GB_FRAMES ?= 6000
.PHONY: test-gb-core
test-gb-core:
	cmake -S test/gb_core -B $(BUILD)/gb-core -DCMAKE_BUILD_TYPE=Release
	cmake --build $(BUILD)/gb-core --target pd_gb_core_test -j8
	@for r in "$(GB_ROM_DIR)"/*.gb*; do n="$$(basename "$$r")"; s="$(SAVE_DIR)/$${n%.*}.sav"; \
		for seed in 1 2 3; do $(BUILD)/gb-core/pd_gb_core_test "$$r" "$$s" $(GB_FRAMES) $$seed || exit 1; done; done
# Every Game Boy cart's dex pages, pictures and wild lists against the app's own reading: EXPORT is a gameExport's folder.
.PHONY: gb-check
gb-check:
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -Icore -o $(BUILD)/gb_check $(CORE_SRC) test/gb_check.c -lm
	python3 test/gb_check.py $(BUILD)/gb_check "$(EXPORT)" "$(HOME)/Downloads/Game ROMs & Emulation"

.PHONY: sim-test-gb
sim-test-gb: sim
	@mkdir -p $(BUILD)/sim/out/yellow
	@$(BUILD)/sim/pd_sim "$(GB_ROM_DIR)/$(YELLOW_NAME).gb" "$(SAVE_DIR)/$(YELLOW_NAME).sav" $(BUILD)/sim/out/yellow test/sim_gb_yellow.txt | tail -3

# Test ROMs that load a RAM fixture (test/fixture_rom.c): the 3DS app run on
# them, in Azahar or on a console, shows the fixtures' party with no Pokémon ROM.
# With the decomps built, also build/fixture-*-rom.gba: the same over the
# decomp's ROM, so MAP / POKéDEX / GUIDE have the game's tables (build/ only).
fixture-roms:
	docker run --rm -v "$(REPO):/repo" $(DEVKITARM_IMAGE) bash /repo/3ds/test/build_fixture_roms.sh

# The real .3dsx in the Azahar emulator (linuxserver/azahar image, Xvfb inside)
# on the FireRed fixture ROM (over the decomp's when built), tapped through
# like a player would: the game list, PARTY (SHARP 1.5x, the default), BAG,
# SETTINGS, the SCREEN pick-list, STRETCH, PIXEL, fast-forward on, a saved
# state and loading it, MAP (a tapped place, PLACES), POKéDEX (an entry, the
# next), GUIDE (its notice, HERE, BOSS, a hint), the TRAINER CARD (from
# SETTINGS' title window, x 265 y 40) and its back - screenshots in
# build/azahar/*.png (needs ImageMagick's convert). Taps are window
# coordinates: the bottom screen's (x, y) is (480 + x, 478 + y); the tab
# chips' centres are at y 13, x 27 / 78 / 129 / 180 / 231, FF 273, gear 303
# (`PD_PREVIEW_HITS=1 build/pd_preview ...` prints every shot's targets).
AZAHAR_IMAGE := linuxserver/azahar:latest
AZAHAR_ROM = $(if $(wildcard $(BUILD)/fixture-firered_vanilla-rom.gba),fixture-firered_vanilla-rom.gba,fixture-firered_vanilla.gba)
AZAHAR_SHOTS := 01-menu 02-party 03-bag 04-settings 05-pick 06-stretch 07-pixel 08-ff 09-saved 10-loaded \
	11-map 12-map-tapped 13-places 14-dex 15-dex-entry 16-dex-next 17-guide-notice 18-guide-here \
	19-guide-boss 20-guide-hint 21-card 22-card-back
azahar-test: 3ds fixture-roms
	rm -rf $(BUILD)/azahar && mkdir -p $(BUILD)/azahar
	docker run --rm -v "$(REPO):/repo" -v "$(abspath $(BUILD))/azahar:/out" --entrypoint /bin/sh $(AZAHAR_IMAGE) \
		/repo/3ds/test/azahar_run.sh $(AZAHAR_ROM) \
		shot:01-menu a wait:8 shot:02-party \
		click:558,491 wait:1 shot:03-bag \
		click:783,491 wait:1 shot:04-settings \
		click:580,626 wait:1 shot:05-pick click:580,596 wait:2 shot:06-stretch \
		click:580,626 wait:1 click:580,560 wait:2 shot:07-pixel \
		click:753,491 wait:3 shot:08-ff click:753,491 \
		click:580,662 wait:1 click:586,628 wait:2 shot:09-saved \
		click:580,680 wait:1 click:586,628 wait:2 shot:10-loaded \
		click:609,491 wait:1 shot:11-map click:600,578 wait:1 shot:12-map-tapped \
		click:767,546 wait:1 shot:13-places x \
		click:711,491 wait:1 shot:14-dex click:640,641 wait:1 shot:15-dex-entry \
		click:701,696 wait:1 shot:16-dex-next \
		click:660,491 wait:1 shot:17-guide-notice click:726,704 wait:1 shot:18-guide-here \
		click:576,517 wait:1 shot:19-guide-boss \
		click:765,517 wait:1 click:640,567 wait:1 shot:20-guide-hint \
		click:783,491 wait:1 click:745,518 wait:2 shot:21-card \
		click:640,599 wait:2 shot:22-card-back
	for s in $(AZAHAR_SHOTS); do convert xwd:$(BUILD)/azahar/$$s.xwd -crop 640x500+320+230 $(BUILD)/azahar/$$s.png; done

# BATTLE in Azahar, on the trainer battle `make preview` builds from the wild
# one (build/fixtures/emerald_trainer, over the Emerald decomp's ROM): INFO
# with the FOE TEAM, SUGGESTIONS, an unseen foe tapped, the last one and its
# SUGGESTIONS - screenshots in build/azahar-battle/. The bar's buttons sit at
# y 219: SUGGESTIONS / INFO x 51, the foe slots x 188 / 225 / 262 / 299.
AZAHAR_BATTLE_SHOTS := 01-info 02-suggest 03-foe-unseen 04-foe-last 05-foe-last-suggest
azahar-battle-test: 3ds fixture-roms
	rm -rf $(BUILD)/azahar-battle && mkdir -p $(BUILD)/azahar-battle
	docker run --rm -v "$(REPO):/repo" -v "$(abspath $(BUILD))/azahar-battle:/out" --entrypoint /bin/sh $(AZAHAR_IMAGE) \
		/repo/3ds/test/azahar_run.sh fixture-emerald_trainer-rom.gba \
		a wait:8 shot:01-info \
		click:531,697 wait:1 shot:02-suggest click:531,697 wait:1 \
		click:705,697 wait:1 shot:03-foe-unseen \
		click:779,697 wait:1 shot:04-foe-last \
		click:531,697 wait:1 shot:05-foe-last-suggest
	for s in $(AZAHAR_BATTLE_SHOTS); do convert xwd:$(BUILD)/azahar-battle/$$s.xwd -crop 640x500+320+230 $(BUILD)/azahar-battle/$$s.png; done

clean:
	rm -rf $(BUILD) ctr/build ctr/build-dev ctr/pokedaisy.3dsx ctr/pokedaisy.cia ctr/pokedaisy-dev.3dsx

# Optional host capability: the default 3DS settings remain available.
$(BUILD)/pd_twl_test: core/pd_twl.c core/pd_twl.h test/twl_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ core/pd_twl.c test/twl_test.c

.PHONY: test-twl
test-twl: $(BUILD)/pd_twl_test
	$(BUILD)/pd_twl_test

$(BUILD)/pd_ds_save_test: core/pd_save_ds.c core/pd_save_ds.h test/ds_save_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ core/pd_save_ds.c test/ds_save_test.c

.PHONY: test-ds-save
test-ds-save: $(BUILD)/pd_ds_save_test
	$(BUILD)/pd_ds_save_test

$(BUILD)/pd_ds_art_test: core/pd_ds_art.c core/pd_ds_art.h core/pd_ds_moves.c core/pd_ds_moves.h core/pd_ds_art_tables.h core/pd_nds.c core/pd_nds.h core/pd_save_ds.c core/pd_save_ds.h core/pd_experience.c core/pd_experience_gen.c core/pd_experience.h core/pd_ds_items_gen.c core/pd_ds_items_gen.h desktop/pd_png.c test/ds_art_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -D_POSIX_C_SOURCE=200809L -D_DEFAULT_SOURCE -o $@ core/pd_ds_art.c core/pd_ds_moves.c core/pd_nds.c core/pd_save_ds.c core/pd_experience.c core/pd_experience_gen.c core/pd_ds_items_gen.c desktop/pd_png.c test/ds_art_test.c

.PHONY: test-ds-art
test-ds-art: $(BUILD)/pd_ds_art_test
	$(BUILD)/pd_ds_art_test

# PATCH A ROM's BPS reader (pd_bps.c) on hand-built patches: every action, the CRCs, damaged patches refused.
$(BUILD)/pd_bps_test: core/pd_bps.c core/pd_bps.h test/bps_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ core/pd_bps.c test/bps_test.c

.PHONY: test-bps
test-bps: $(BUILD)/pd_bps_test
	$(BUILD)/pd_bps_test

# PAL PARK / POKé TRANSFER's records and the DS companion's live PC moves (pd_ds_save.c), on a save image the test builds.
$(BUILD)/pd_ds_tools_test: $(CORE_SRC) $(wildcard core/*.h) test/ds_tools_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/ds_tools_test.c -lm

# The DS carts' egg and tutor moves (pd_ds_moves.c). DS_MOVES: the folder the app's DsMovesTest wrote (DS_MOVES_OUT), to compare with.
DS_MOVES ?=
$(BUILD)/pd_ds_moves_test: $(CORE_SRC) $(wildcard core/*.h) test/ds_moves_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/ds_moves_test.c -lm

.PHONY: test-ds-moves
test-ds-moves: $(BUILD)/pd_ds_moves_test
	$(if $(DS_MOVES),$(BUILD)/pd_ds_moves_test $(DS_MOVES)/*.txt,@echo "DS_MOVES=<folder> not given: nothing compared")

# The DS games' AREA maps (pd_area_ds.c). DS_AREAS: the folder the app's DsAreaMapTest wrote (DS_AREA_OUT), to compare with.
DS_AREAS ?=
$(BUILD)/pd_area_ds_test: core/pd_area_ds.c core/pd_nds.c core/pd_save_ds.c $(wildcard core/*.h) test/area_ds_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ core/pd_area_ds.c core/pd_nds.c core/pd_save_ds.c test/area_ds_test.c

.PHONY: test-area-ds
test-area-ds: $(BUILD)/pd_area_ds_test
	$(if $(DS_AREAS),$(BUILD)/pd_area_ds_test $(DS_AREAS)/*.txt,@echo "DS_AREAS=<folder> not given: nothing compared")

.PHONY: test-ds-tools
test-ds-tools: $(BUILD)/pd_ds_tools_test
	python3 tools/gen_ds_items.py --check
	$(BUILD)/pd_ds_tools_test

# SETS AS TEXT AND CHECK (pd_set_text.c). SET_TEXTS: the folder the app's SetTextRealTest wrote (SET_TEXT_OUT), to compare with.
SET_TEXTS ?=
$(BUILD)/pd_set_text_test: $(CORE_SRC) $(wildcard core/*.h) test/set_text_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/set_text_test.c -lm

.PHONY: test-set-text
test-set-text: $(BUILD)/pd_set_text_test
	python3 tools/gen_set_names.py --check
	$(BUILD)/pd_set_text_test $(if $(SET_TEXTS),"$(SET_TEXTS)"/*.txt)

# JOURNEY (pd_journey.c). JOURNEYS: the folder the app's SaveJourneyRealTest wrote (JOURNEY_DUMP), to compare with. Its lists,
# pd_journey_gen.c, are shared's JourneyTablesTest's to write and check.
JOURNEYS ?=
$(BUILD)/pd_journey_test: $(CORE_SRC) $(wildcard core/*.h) test/journey_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/journey_test.c -lm

.PHONY: test-journey
test-journey: $(BUILD)/pd_journey_test
	$(BUILD)/pd_journey_test $(if $(JOURNEYS),"$(JOURNEYS)"/*.txt)

# Its page, by its keys: JOURNEY_PAGES="CODE=save=rom ..." (SET_SHOTS: a folder for its pictures).
$(BUILD)/pd_journey_page_test: $(CORE_SRC) $(wildcard core/*.h) test/journey_page_test.c desktop/pd_png.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/journey_page_test.c desktop/pd_png.c -lm

.PHONY: test-journey-page
test-journey-page: $(BUILD)/pd_journey_page_test
	$(BUILD)/pd_journey_page_test $(SET_SHOTS) $(JOURNEY_PAGES)

# WONDER CARDS (pd_gifts.c). GIFTS: the folder the app's GiftCardsRealTest wrote (GIFT_DUMP), to compare with.
GIFTS ?=
$(BUILD)/pd_gifts_test: $(CORE_SRC) $(wildcard core/*.h) test/gifts_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/gifts_test.c -lm

.PHONY: test-gifts
test-gifts: $(BUILD)/pd_gifts_test
	$(BUILD)/pd_gifts_test $(if $(GIFTS),"$(GIFTS)"/*.txt)

# Its page, by its keys: GIFT_PAGES="CODE=save=rom=card file ..." (SET_SHOTS: a folder for its pictures).
$(BUILD)/pd_gifts_page_test: $(CORE_SRC) $(wildcard core/*.h) test/gifts_page_test.c desktop/pd_png.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/gifts_page_test.c desktop/pd_png.c -lm

.PHONY: test-gifts-page
test-gifts-page: $(BUILD)/pd_gifts_page_test
	$(BUILD)/pd_gifts_page_test $(SET_SHOTS) $(GIFT_PAGES)

# MEMORY LINK (pd_memory_link.c). LINKS: the folder the app's SaveMemoryLinkRealTest wrote (MEMORY_LINK_DUMP), to compare with.
LINKS ?=
$(BUILD)/pd_memory_link_test: $(CORE_SRC) $(wildcard core/*.h) test/memory_link_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/memory_link_test.c -lm

.PHONY: test-memory-link
test-memory-link: $(BUILD)/pd_memory_link_test
	$(BUILD)/pd_memory_link_test $(if $(LINKS),"$(LINKS)")

# Its rows, by their keys: LINK_PAGES="CODE=save=rom from=CODE=save=rom ..." (SET_SHOTS: a folder for the pictures).
$(BUILD)/pd_memory_link_page_test: $(CORE_SRC) $(wildcard core/*.h) test/memory_link_page_test.c desktop/pd_png.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/memory_link_page_test.c desktop/pd_png.c -lm

.PHONY: test-memory-link-page
test-memory-link-page: $(BUILD)/pd_memory_link_page_test
	$(BUILD)/pd_memory_link_page_test $(SET_SHOTS) $(LINK_PAGES)

# LOOK AT A SAVE (pd_gen8_save.c). GEN8: the folder the app's Gen8SaveDumpTest wrote (GEN8_DUMP), to compare with.
GEN8 ?=
$(BUILD)/pd_gen8_save_test: $(CORE_SRC) $(wildcard core/*.h) test/gen8_save_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/gen8_save_test.c -lm

.PHONY: test-gen8-save
test-gen8-save: $(BUILD)/pd_gen8_save_test
	python3 tools/gen_gen8_names.py --check
	$(BUILD)/pd_gen8_save_test $(if $(GEN8),"$(GEN8)")

# Its page, by its keys: VIEW_PAGES="save [other save] [ICONS=CODE=rom]" (SET_SHOTS: a folder for the pictures, "-" for none).
$(BUILD)/pd_view_page_test: $(CORE_SRC) $(wildcard core/*.h) test/view_page_test.c desktop/pd_png.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/view_page_test.c desktop/pd_png.c -lm

.PHONY: test-view-page
test-view-page: $(BUILD)/pd_view_page_test
	$(BUILD)/pd_view_page_test $(SET_SHOTS) $(VIEW_PAGES)

# The page they're on, by its keys: SET_PAGES="CODE=save=rom ..." (SET_SHOTS: a folder for its pictures).
SET_SHOTS ?= -
$(BUILD)/pd_set_text_page_test: $(CORE_SRC) $(wildcard core/*.h) test/set_text_page_test.c desktop/pd_png.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/set_text_page_test.c desktop/pd_png.c -lm

.PHONY: test-set-text-page
test-set-text-page: $(BUILD)/pd_set_text_page_test
	$(BUILD)/pd_set_text_page_test $(SET_SHOTS) $(SET_PAGES)

# THE VAULT (pd_vault.c, pd_vault_moves.c): the app's file read and written back byte for byte; with real saves, every Pokémon
# they hold put in and taken home, and the page driven by its keys (VAULT_SAVES="CODE=save=rom ...").
$(BUILD)/pd_vault_test: $(CORE_SRC) $(wildcard core/*.h) test/vault_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/vault_test.c -lm

$(BUILD)/pd_vault_page_test: $(CORE_SRC) $(wildcard core/*.h) test/vault_page_test.c desktop/pd_png.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/vault_page_test.c desktop/pd_png.c -lm

.PHONY: test-vault test-vault-page
test-vault: $(BUILD)/pd_vault_test
	$(BUILD)/pd_vault_test test/vault/sample.vault $(VAULT_SAVES)
test-vault-page: $(BUILD)/pd_vault_page_test
	$(BUILD)/pd_vault_page_test - $(VAULT_SAVES)

$(BUILD)/pd_host_display_test: $(CORE_SRC) $(wildcard core/*.h) test/host_display_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/host_display_test.c -lm

# The save tools offer only the carts the library knows as retail (a 16 MB hack's save can be its own layout).
test-lib-saves: $(BUILD)/pd_lib_saves_pick_test
	$(BUILD)/pd_lib_saves_pick_test

$(BUILD)/pd_lib_saves_pick_test: $(CORE_SRC) $(wildcard core/*.h) test/lib_saves_pick_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/lib_saves_pick_test.c -lm

# gamedata/ phase 2: the generated configs equal the hand-written ones they replaced.
$(BUILD)/pd_configs_gen_test: $(CORE_SRC) $(wildcard core/*.h) test/configs_gen_test.c
	@mkdir -p $(BUILD)
	$(CC) $(CFLAGS) -o $@ $(CORE_SRC) test/configs_gen_test.c -lm

.PHONY: test-configs-gen
test-configs-gen: $(BUILD)/pd_configs_gen_test
	$(BUILD)/pd_configs_gen_test

.PHONY: test-host-display
test-host-display: $(BUILD)/pd_host_display_test
	$(BUILD)/pd_host_display_test
