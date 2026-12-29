#!/bin/bash
# The x86_64 Linux host, its three cores and their tests, then the Linux / libretro zips into $1
# (.gitlab-ci.yml's linux-x86_64; was linux.yml's native job).
set -euxo pipefail
# armGBA builds itself with LTO (-flto=auto): under make -jN GCC's lto-wrapper wants make's jobserver and loses its
# pipes ("write jobserver: Bad file descriptor"), so its builds run without -j (GCC splits the link work itself).
out="$1"
tmp="$(mktemp -d)"
make -C 3ds test-host-display test-shiny-odds test-party-refill test-save-note test-hunt test-configs-gen test-blocked test-tr test-support test-update test-lib-saves test-vault test-settings-game preview test-scroll

cmake -S linux -B linux/build -DCMAKE_BUILD_TYPE=Release -DBUILD_LTO=OFF
cmake --build linux/build -j4
ctest --test-dir linux/build --output-on-failure

cmake -S linux/libretro-ds -B "$tmp/pd-ds" -DCMAKE_BUILD_TYPE=Release
cmake --build "$tmp/pd-ds" -j4
ctest --test-dir "$tmp/pd-ds" --output-on-failure
cmake -S libretro -B "$tmp/pd-gb" -DCMAKE_BUILD_TYPE=Release
cmake --build "$tmp/pd-gb" --target pokedaisy_gbc_libretro -j4
sh libretro/test/check_exports.sh "$tmp/pd-gb/pokedaisy_gbc_libretro.so"
sh libretro/test/check_exports.sh "$tmp/pd-ds/pokedaisy_ds_libretro.so"
# The second DS core the host's DS CORE row picks, a new PC setup's first one: melonDS with real EXPAND (linux/ds-core).
# The name is what DS CORE looks for.
cmake -S linux/ds-core -B "$tmp/pd-ds-melon" -DCMAKE_BUILD_TYPE=Release "-DCMAKE_MODULE_LINKER_FLAGS=-static-libstdc++ -static-libgcc"
cmake --build "$tmp/pd-ds-melon" --target pokedaisy_ds_libretro -j4
sh libretro/test/check_exports.sh "$tmp/pd-ds-melon/pokedaisy_ds_libretro.so"
python3 linux/libretro-unified/test_launcher.py
cc -I third_party/dsperate-lr/include linux/libretro-unified/test_core.c -ldl -o "$tmp/pd-core-test"
(cd "$tmp" && python3 "$OLDPWD/linux/make_diagnostic.py")
mkdir -p "$tmp/pd-saves"
for rom in diagnostic.gb diagnostic.gba; do
    PD_LEGACY_FF=1 "$tmp/pd-core-test" "$tmp/pd-gb/pokedaisy_gbc_libretro.so" "$tmp/$rom" "$tmp/pd-saves"
done
PD_MODERN_THROTTLE=1 PD_LEGACY_FF=1 "$tmp/pd-core-test" "$tmp/pd-gb/pokedaisy_gbc_libretro.so" "$tmp/diagnostic.gba" "$tmp/pd-saves"
cmake -S libretro/armgba -B "$tmp/pd-gba" -DCMAKE_BUILD_TYPE=Release
cmake --build "$tmp/pd-gba" --target pokedaisy_gba_libretro
sh libretro/test/check_exports.sh "$tmp/pd-gba/pokedaisy_gba_libretro.so"
PD_LEGACY_FF=1 "$tmp/pd-core-test" "$tmp/pd-gba/pokedaisy_gba_libretro.so" "$tmp/diagnostic.gba" "$tmp/pd-saves"

# The 3DS core (Azahar's libretro core, libretro/n3ds), when the Azahar submodule is there: it needs CMake 3.25 and
# GCC 12 (the job's image installs both). Drawn with Vulkan by the host (linux/hw_vk.c).
n3ds_core=()
azahar="${AZAHAR_DIR:-$PWD/third_party/azahar}"
if [ -f "$azahar/externals/dynarmic/CMakeLists.txt" ]; then
    cmake -G Ninja -S libretro/n3ds -B "$tmp/pd-3ds" -DCMAKE_BUILD_TYPE=Release -DAZAHAR_DIR="$azahar" ${PD_N3DS_CMAKE_ARGS:-}
    cmake --build "$tmp/pd-3ds" --target pokedaisy_3ds_libretro
    sh libretro/test/check_exports.sh "$tmp/pd-3ds/pokedaisy_3ds_libretro.so"
    n3ds_core=(--core "$tmp/cores/pokedaisy_3ds_libretro.so")
fi

# The executable over the cores it ships with.
mkdir -p "$tmp/cores"
cp "$tmp/pd-gb/pokedaisy_gbc_libretro.so" "$tmp/pd-gba/pokedaisy_gba_libretro.so" "$tmp/pd-ds/pokedaisy_ds_libretro.so" "$tmp/cores/"
if [ ${#n3ds_core[@]} -gt 0 ]; then
    cp "$tmp/pd-3ds/pokedaisy_3ds_libretro.so" "$tmp/cores/"
    strip --strip-unneeded "$tmp/cores/pokedaisy_3ds_libretro.so" # its symbol table: 47 MB to 31
fi
cmake -S linux -B linux/build -DPOCKET_TEST_CORES="$tmp/cores"
ctest --test-dir linux/build -R linux-host-test --output-on-failure
# The host test makes its own second DS core, so the real one joins now. A new setup opens a DS game on it (its state's
# name says so), one that was on DSperate stays there.
melon="$tmp/cores/pokedaisy_ds_melonds_libretro.so"
cp "$tmp/pd-ds-melon/pokedaisy_ds_libretro.so" "$melon"
strip --strip-unneeded "$melon"
python3 linux/dsperate/make_diagnostic.py "$tmp/diagnostic.nds"
for setup in new old; do
    data="$tmp/ds-$setup"; rm -rf "$data"; mkdir -p "$data"
    if [ "$setup" = old ]; then echo "ds_core=dsperate" >"$data/host.ini"; fi
    SDL_VIDEODRIVER=dummy SDL_AUDIODRIVER=dummy SDL_RENDER_DRIVER=software POCKET_CORE_DIR="$tmp/cores" \
        POCKET_KEYS="20:menu,30:down,40:a" linux/build/pokedaisy-linux --data "$data" "$tmp/diagnostic.nds" --frames 80
done
test -s "$tmp/ds-new/states/diagnostic.nds.melon.ss"
test -s "$tmp/ds-old/states/diagnostic.nds.ss"

mkdir -p "$out"
python3 linux/package.py linux/build/pokedaisy-linux "$out" \
    --core "$tmp/cores/pokedaisy_gba_libretro.so" --core "$tmp/cores/pokedaisy_gbc_libretro.so" \
    --core "$tmp/cores/pokedaisy_ds_libretro.so" --core "$melon" ${n3ds_core[@]+"${n3ds_core[@]}"}
python3 linux/libretro-unified/package.py --cores-only --strip strip --source-ref "$(git rev-parse HEAD)" \
    "$tmp/cores/pokedaisy_gbc_libretro.so" "$tmp/cores/pokedaisy_gba_libretro.so" \
    "$tmp/pd-ds/pokedaisy_ds_libretro.so" "$out/pokedaisy-libretro-x86_64.zip"
ls -l "$out"
