#!/bin/bash
# dev's quick native check (.gitlab-ci.yml's dev-native): the desktop host and its GB, GBA and DS cores built for this
# Mac's own CPU, and their tests, a couple of minutes in all. The C they share is the Windows, Linux, 3DS and Switch
# builds' too, so a function only one of them has shows here. Every platform's real build is the full pipeline's.
#
#   scripts/ci/dev_native.sh [build folder]
set -euo pipefail
unset POKEDAISY_ROM_DIR # no player's ROMs here: the runner's folder is the release's rom-tests job's
cd "$(git rev-parse --show-toplevel)"
out="${1:-build/dev-native}"
mkdir -p "$out/cores"
out="$(cd "$out" && pwd)"
common=(-G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5)
step() { # step <log name> <command>...: the output in <log name>.log, its end printed if it fails
  local log="$out/$1.log"; shift
  "$@" >"$log" 2>&1 || { echo "failed: $* (the end of $log)" >&2; grep -nE 'error:|Undefined|FAILED' "$log" | head -20 >&2; tail -30 "$log" >&2; return 1; }
}

step gbc cmake -S libretro -B "$out/gbc" "${common[@]}"
step gbc-build cmake --build "$out/gbc" --target pokedaisy_gbc_libretro
step gba cmake -S libretro/armgba -B "$out/gba" "${common[@]}" -DARMGBA_JIT=OFF
step gba-build cmake --build "$out/gba" --target pokedaisy_gba_libretro
step ds cmake -S linux/ds-core -B "$out/ds" "${common[@]}"
step ds-build cmake --build "$out/ds"
cp "$out"/{gbc,gba}/pokedaisy_*_libretro.dylib "$out/cores/"
cp "$out/ds/pokedaisy_ds_libretro.so" "$out/cores/pokedaisy_ds_libretro.dylib" # a module, the name macos/package.sh gives it
step host cmake -S linux -B "$out/host" "${common[@]}" -DPOCKET_TEST_CORES="$out/cores"
step host-build cmake --build "$out/host"
git -C third_party/zlib checkout -- . 2>/dev/null || true # its build deletes zconf.h (as windows.sh says)

# Left to the Linux builds: the packaging tests (they read a Linux binary), and shared-save and linux-host-test (names that
# differ in their case alone, one file on a Mac's disk).
ctest --test-dir "$out/host" --output-on-failure --timeout 120 -j4 -E '^(sdl-2010-symbols|portmaster-launcher|package-smoke|shared-save|linux-host-test)$'

# The host plays a test game of our own on each core, and draws it.
data="$(mktemp -d)"
trap 'rm -rf "$data"' EXIT
for game in diagnostic.gb diagnostic.gba diagnostic.nds; do
  POCKET_CORE_DIR="$out/cores" POCKET_NO_SEASONAL=1 POCKET_NO_SETUP=1 SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy \
    SDL_RENDER_DRIVER=software step "play-$game" "$out/host/pokedaisy-linux" --data "$data" "$out/host/$game" --frames 120 --shot "$data/$game.png"
  [ -s "$data/$game.png" ] || { echo "$game drew nothing" >&2; exit 1; }
  echo "$game plays"
done
