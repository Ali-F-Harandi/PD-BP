# Convenience wrappers around PokeDaisy's workflows (`make help`). The real
# logic lives in Gradle, scripts/ and ui-preview/.
#
# Machine-local paths (decomp builds, mon icons) go in an untracked local.mk -
# copy local.mk.example. Variables can also be passed per run:
#   make preview MON_ICONS=/path/to/icons

SHELL := /bin/bash
-include local.mk

PKG           := com.pokedaisy.app
CAPTURE_IMAGE := pokedaisy-capture

# Read by scripts/decomps.py and ui-preview (see docs/DEVELOPMENT.md "Build").
export DECOMPS
export MON_ICONS

.DEFAULT_GOAL := help

.PHONY: help docs-shots docs-check submodules apk install run test clean shots preview menu-shots capture-image \
        check gamedata stress test-roms test-quick version bump release-apk symbols release release-local switch vita device-check \
        rom-support rom-identify rom-checklist

# versionName / versionCode, read from app/build.gradle.kts.
VERSION      := $(shell sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
VERSION_CODE := $(shell sed -n 's/^ *versionCode = \([0-9]*\)/\1/p' app/build.gradle.kts)
RELEASE_APK  := dist/PokeDaisy-$(VERSION).apk
# devkitPro's devkitA64, by digest: the image .gitlab-ci.yml's switch job builds the .nro in.
SWITCH_IMAGE := devkitpro/devkita64@sha256:1fc388c3a0d34bd2045a6dadcb1020e069d5f876a187fd705de14b4440c00282
# `make release SWITCH=0`: the tag's pipeline leaves the Switch's .nro out of the release.
SWITCH       ?= 1
ROM_AGENT_VENV := $(HOME)/.cache/pokedaisy-rom-agent/venv

help: ## Show this help
	@awk 'BEGIN{FS=":.*## "} \
	     /^##@ / {printf "\n\033[1m%s\033[0m\n", substr($$0,5); next} \
	     /^[a-zA-Z0-9_-]+:.*## / {printf "  \033[36m%-16s\033[0m %s\n", $$1, $$2}' $(MAKEFILE_LIST)

##@ App

submodules: ## Fetch the mGBA, rcheevos, melonDS and zstd submodules, and BananaDS's two (first build only)
	git submodule update --init third_party/mgba third_party/rcheevos third_party/melonds third_party/zstd
	git submodule update --init third_party/bananads third_party/melonds-bananads

apk: ## Build the debug APK
	./gradlew :app:assembleDebug
	@echo ">> app/build/outputs/apk/debug/app-debug.apk"

install: ## Build + install on a connected Android device (adb)
	./gradlew :app:installDebug

run: install ## Build + install + launch the library screen on the connected device
	adb shell am start -n $(PKG)/.LibraryActivity

install-dev: ## Build + install the dev app (PokeDaisy Dev, $(PKG).dev) beside the release app
	./gradlew :app:installDev

run-dev: install-dev ## Build + install + launch the dev app's library screen
	adb shell am start -n $(PKG).dev/$(PKG).LibraryActivity

gamedata: ## Regenerate the per-game code from gamedata/ (NativeConfigsGen.kt, the DS ports' tables; see gamedata/README.md)
	python3 scripts/gen_gamedata.py
	python3 scripts/gen_nds_ports.py
	python3 scripts/gen_boundless.py
	python3 scripts/gen_area_maps.py

# Unfiltered runs cover all three modules; focused filters discover their owning modules.
MODULE ?= $(if $(strip $(T)),$(shell python3 scripts/test_module.py '$(T)'))
UNIT_TESTS = $(if $(strip $(T)),$(foreach m,$(MODULE),:$(m):testDebugUnitTest --tests '$(T)'),:app:testDebugUnitTest :shared:testDebugUnitTest :shared-ui:testDebugUnitTest)

# Named tests (T=) go straight to Gradle: gen-check belongs to the whole suite (quick_suite.py runs it), once at a merge.
test-quick: ## Quick unit tests, whole at a merge: no Paparazzi or BestEffortTest (T='*FooTest' to pick, MODULE=shared, SLOW=1 for every slow class)
	$(if $(strip $(T)),./gradlew $(UNIT_TESTS) -Pquick,python3 scripts/quick_suite.py $(if $(strip $(SLOW)),--all))

# Generated files that went stale where nothing local looked: 1.6.2-beta.2's 3DS translation table and experience
# stamp showed only on main's Linux run, an extra commit and CI wait each on release day. A second or two; CI's
# "Generated files" job runs it on every PR. gen_gamedata.py (~20 s) stays in `check` and CI's unit test job.
gen-check: ## The generators' --check, all but gen_gamedata.py (fast; test-quick and CI run it)
	@test $$(wc -c < CLAUDE.md) -le 30000 || { echo "CLAUDE.md is over 30 KB: every session loads it, so move notes to docs/notes/"; exit 1; }
	python3 scripts/desktop_version.py --check
	python3 scripts/gen_nds_ports.py --check
	python3 scripts/gen_boundless.py --check
	python3 scripts/gen_dp_pc_script.py --check
	python3 scripts/kits_catalog.py --check
	python3 scripts/test_kit_update.py
	python3 scripts/gen_support.py --check
	python3 scripts/gen_web_page.py --check
	python3 scripts/test_gen_support.py
	python3 scripts/test_support_changes.py
	python3 scripts/gen_area_maps.py --check
	python3 scripts/gen_invented_art.py --check
	python3 scripts/gen_nunito_medium.py --check
	python3 3ds/tools/gen_area_maps.py --check
	python3 3ds/tools/gen_tr.py --check
	python3 3ds/tools/gen_support_qr.py --check
	python3 3ds/tools/gen_stats.py --check
	python3 3ds/tools/gen_experience.py --check
	python3 3ds/tools/gen_save_tables.py --check
	python3 3ds/tools/gen_set_names.py --check
	python3 3ds/tools/gen_gen8_names.py --check
	python3 3ds/tools/gen_engine_sites.py --check
	python3 3ds/tools/gen_hm_free_gb.py --check
	python3 libretro/gen_flight.py --check
	python3 linux/dsperate/gen_data.py --check
	python3 linux/n3ds/gen_icon_tables.py --check
	python3 linux/modern/gen_icons.py --check
	python3 scripts/check_melonds_patch.py
	python3 scripts/check_azahar_patch.py
	python3 scripts/check_dolphin_patch.py
	python3 scripts/check_vita_copies.py
	python3 vita/tools/gen_flight_ports.py --check

test: ## All JVM unit tests, Paparazzi renders included (CLAUDE.md: agents ask first)
	./gradlew $(UNIT_TESTS)

clean: ## gradle clean
	./gradlew clean

##@ Checks (what CI runs)

check: ## Everything a PR must pass: unit tests, translations, game data, ui-preview stress + docs search, docs, debug build
	python3 scripts/check_translations.py
	python3 scripts/check_no_fixtures.py
	python3 scripts/gen_gamedata.py --check
	$(MAKE) --no-print-directory gen-check
	@if python3 -c 'import PIL' 2>/dev/null; then python3 scripts/gen_small_font.py --check; else echo "gen_small_font.py --check skipped: this python3 has no Pillow (pip install pillow)"; fi
	$(MAKE) -C 3ds test-configs-gen test-blocked
	./gradlew $(UNIT_TESTS) :app:assembleDebug :shared:compileKotlinIosArm64
	./gradlew -p ui-preview stress
	./gradlew -p ui-preview docsSearchCheck
	./gradlew -p ui-preview keyedStateCheck
	cd website && npm ci && node --test test/docs.test.js test/docsearch.test.js && npm run build

docs-shots: ## Re-render the manual's screenshots (docs/manual/shots) with the invented save
	cd website && npm run docs-art && npm run build
	./gradlew -p ui-preview docsShots
	$(MAKE) -C 3ds docs-shots

docs-check: ## The manual parses, links resolve, no dashes, every setting documented, search cases pass
	cd website && node --test test/docs.test.js test/docsearch.test.js && npm run build

stress: ## Rapid tab switching against memory / time budgets (ui-preview/src/render/Stress.kt)
	./gradlew -p ui-preview stress

test-roms: ## Unit tests with real ROMs too: ROM_DIR=<folder of your own dumps> (see docs/RELEASING.md)
	@test -n "$(ROM_DIR)" || { echo "ROM_DIR=<folder with your ROMs> is required"; exit 1; }
	POKEDAISY_ROM_DIR="$(ROM_DIR)" ./gradlew $(UNIT_TESTS)

##@ Releasing (docs/RELEASING.md)

version: ## Print the app's versionName / versionCode
	@echo "$(VERSION) (code $(VERSION_CODE))"

bump: ## Set versionName to V=<x.y.z> (the desktop builds' too) and versionCode + 1
	@test -n "$(V)" || { echo "usage: make bump V=1.2.0"; exit 1; }
	sed -i.bak -e 's/^\( *versionName = \)".*"/\1"$(V)"/' \
	    -e 's/^\( *versionCode = \)[0-9]*/\1$(shell echo $$(($(VERSION_CODE) + 1)))/' app/build.gradle.kts
	rm -f app/build.gradle.kts.bak
	python3 scripts/desktop_version.py
	@$(MAKE) --no-print-directory version

release-apk: ## Signed release APK (arm64 + 32-bit ARM) -> dist/PokeDaisy-<version>.apk (needs keystore.properties)
	@test -f keystore.properties || { echo "keystore.properties is missing: release builds would be unsigned"; exit 1; }
	@test -f app/google-services.json || echo "!! no app/google-services.json: this build can't send crash reports"
	./gradlew :app:assembleRelease -Ppokedaisy.armv7=true
	mkdir -p dist
	cp app/build/outputs/apk/release/app-release.apk $(RELEASE_APK)
	@echo ">> $(RELEASE_APK)"

device-check: ## The rc's device check on APK=<file> (default the benchmark build): SERIAL=<your device>, else a Google DDP device is rented (docs/RELEASING.md)
	@APK="$${APK:-app/build/outputs/apk/benchmark/app-benchmark.apk}"; \
	 test -f "$$APK" || { echo "no $$APK: ./gradlew :app:assembleBenchmark first, or APK=<file>"; exit 1; }; \
	 python3 scripts/device_check.py smoke --apk "$$APK" $${SERIAL:+--serial $$SERIAL} $(ARGS)

symbols: ## Upload the release build's native symbols to Crashlytics (after release-apk)
	@test -f app/google-services.json || { echo "needs app/google-services.json"; exit 1; }
	./gradlew :app:uploadCrashlyticsSymbolFileRelease

switch: ## The Switch homebrew build -> build/switch/pokedaisy.nro, in devkitPro's image (Docker), with the legal rules' link check
	git -c protocol.file.allow=always submodule update --init --recursive third_party/mgba third_party/zlib \
	    third_party/melonds third_party/armgba third_party/dsperate-lr
	@# At its own path, with the main checkout's .git beside it: a worktree's submodules point there by relative paths,
	@# and the melonDS patch is applied with git.
	g="$$(git rev-parse --path-format=absolute --git-common-dir)"; \
	docker run --rm --platform linux/arm64 -v "$(CURDIR)":"$(CURDIR)" -v "$$g":"$$g" -w "$(CURDIR)" $(SWITCH_IMAGE) \
	    sh -c 'git config --global --add safe.directory "*" && scripts/ci/switch.sh'

vita: ## The PS Vita homebrew build -> build/vita/pokedaisy.vpk, with the pinned VitaSDK in an amd64 Ubuntu (Docker)
	git -c protocol.file.allow=always submodule update --init third_party/mgba third_party/libvita2d
	g="$$(git rev-parse --path-format=absolute --git-common-dir)"; \
	docker run --rm --platform linux/amd64 -v "$(CURDIR)":"$(CURDIR)" -v "$$g":"$$g" -w "$(CURDIR)" ubuntu:24.04 \
	    sh -c 'apt-get update -qq && apt-get install -y -qq --no-install-recommends ca-certificates cmake make git python3 curl bzip2 xz-utils unzip >/dev/null && git config --global --add safe.directory "*" && scripts/ci/vita.sh'

release: ## Tag v<version> on an up-to-date main and push it: the tag's GitLab pipeline tests and builds it, PUBLISH puts it out (SWITCH=0: no Switch .nro)
	@test "$$(git rev-parse --abbrev-ref HEAD)" = main || { echo "release from main"; exit 1; }
	@test -z "$$(git status --porcelain)" || { echo "the working tree isn't clean"; exit 1; }
	git fetch origin main --tags
	@test "$$(git rev-parse HEAD)" = "$$(git rev-parse origin/main)" || { echo "main isn't the same as origin/main"; exit 1; }
	@! git rev-parse -q --verify "refs/tags/v$(VERSION)" >/dev/null || { echo "v$(VERSION) is already tagged: make bump V=... first"; exit 1; }
	git tag -a "v$(VERSION)" -m "PokeDaisy $(VERSION)"
	git push $(if $(filter 0 no false off,$(SWITCH)),-o ci.variable="SHIP_SWITCH=false") origin "v$(VERSION)"
	@echo ">> pushed v$(VERSION)$(if $(filter 0 no false off,$(SWITCH)), without the Switch build): follow its pipeline on GitLab (Build > Pipelines); when it's green, check the stage-files job's artifacts and run PUBLISH"

release-local: release-apk symbols ## (GitHub, suspended) Without CI: build, upload symbols, tag and put up a draft release with the gh CLI
	@command -v gh >/dev/null || { echo "needs the GitHub CLI (gh)"; exit 1; }
	git tag -a "v$(VERSION)" -m "PokeDaisy $(VERSION)"
	git push origin "v$(VERSION)"
	gh release create "v$(VERSION)" $(RELEASE_APK) --draft $(if $(findstring -,$(VERSION)),--prerelease) --title "PokeDaisy $(VERSION)" --generate-notes
	@echo ">> v$(VERSION) is a draft: publish it with gh release edit v$(VERSION) --draft=false (cancel the Release run the tag started)"

##@ Looking at the UI

shots: ## Paparazzi screenshots of the companion tabs -> app/src/test/snapshots/images/
	./gradlew :app:recordPaparazziDebug --tests '*ScreenshotTest'

preview: ## Render the UI without the Android SDK (Compose Desktop) -> ui-preview/build/shots/
	./gradlew -p ui-preview render

##@ Headless captures (Docker + libmgba)

capture-image: ## Build the Docker image the capture scripts use
	docker build -t $(CAPTURE_IMAGE) native-capture

menu-shots: ## In-game party/pokedex/items screenshots of every ROM in host_roms.conf (KEYS="a b" to pick) -> native-capture/menu-shots/
	scripts/screenshot_menus.sh $(KEYS)

rom-identify: ## What ROM=<file> is: its engine, closest supported game, saves and which add-rom playbook to follow
	@test -n "$(ROM)" || { echo "usage: make rom-identify ROM=<rom> [ARGS=...]"; exit 2; }
	python3 scripts/rom_identify.py "$(ROM)" $(ARGS)

rom-checklist: ## Every place a newly supported ROM=<file> has to reach (detection, title, site, books, fixtures, guard)
	@test -n "$(ROM)" || { echo "usage: make rom-checklist ROM=<rom> [ARGS=...]"; exit 2; }
	python3 scripts/rom_checklist.py "$(ROM)" $(ARGS)

rom-support: ## A Claude agent adds support for ROM=<file> [SAVE=<file>] and / or LIST=<file of games> [ARGS=...], one PR to dev (scripts/rom_agent/)
	@test -n "$(ROM)$(LIST)" || { echo "usage: make rom-support ROM=<rom> [SAVE=<save>] | LIST=<file> [ARGS=...]"; exit 2; }
	@test -x "$(ROM_AGENT_VENV)/bin/python" || python3 -m venv "$(ROM_AGENT_VENV)"
	@"$(ROM_AGENT_VENV)/bin/pip" install -q --disable-pip-version-check -r scripts/rom_agent/requirements.txt
	"$(ROM_AGENT_VENV)/bin/python" scripts/rom_agent/add_rom_support.py $(if $(ROM),"$(ROM)") $(if $(SAVE),--save "$(SAVE)") \
	    $(if $(LIST),--list "$(LIST)") $(ARGS)
