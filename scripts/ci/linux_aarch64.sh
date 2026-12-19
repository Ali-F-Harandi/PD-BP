#!/bin/bash
# The AArch64 host (TrimUI toolchain, tested under QEMU), its cores, then the TrimUI / PortMaster / libretro / NXRedux
# zips into $2. $1 caches the checksum-pinned SDK (.gitlab-ci.yml's linux-aarch64; was linux.yml's trimui job).
set -euxo pipefail
# armGBA builds itself with LTO (-flto=auto): under make -jN GCC's lto-wrapper wants make's jobserver and loses its
# pipes ("write jobserver: Bad file descriptor"), so its builds run without -j (GCC splits the link work itself).
sdk="$1"; out="$2"
tmp="$(mktemp -d)"
python3 linux/setup_trimui_sdk.py "$sdk"
export NEXTUI_TOOLCHAIN="$sdk/cross/x86_64-aarch64-nextui-linux-gnu"
libc="$NEXTUI_TOOLCHAIN/aarch64-nextui-linux-gnu/libc"

cmake -S linux -B linux/build-arm -DCMAKE_TOOLCHAIN_FILE=trimui-toolchain.cmake \
    -DCMAKE_BUILD_TYPE=Release -DBUILD_LTO=OFF \
    -DCMAKE_CROSSCOMPILING_EMULATOR="qemu-aarch64-static;-L;$libc"
cmake --build linux/build-arm -j4
ctest --test-dir linux/build-arm --output-on-failure

# A toolchain without the kernel's DRM headers builds the second panel (ArmadaOS's Game Mode) out without a word.
grep -q wp_drm_lease_device_v1 linux/build-arm/pokedaisy-linux || { echo 'second_panel.c was built without its panel'; exit 1; }

# mGBA and DSperate on the TrimUI toolchain; armGBA needs a newer GCC than its 8.3.
cmake -S libretro -B build/gbc-arm -DCMAKE_TOOLCHAIN_FILE="$PWD/linux/trimui-toolchain.cmake" -DCMAKE_BUILD_TYPE=Release
cmake --build build/gbc-arm -j4 --target pokedaisy_gbc_libretro
cmake -S libretro/armgba -B build/gba-arm -DCMAKE_TOOLCHAIN_FILE="$PWD/libretro/aarch64.cmake" -DCMAKE_BUILD_TYPE=Release
cmake --build build/gba-arm --target pokedaisy_gba_libretro
cmake -S linux/libretro-ds -B build/ds-arm -DCMAKE_TOOLCHAIN_FILE="$PWD/linux/trimui-toolchain.cmake" \
    -DCMAKE_BUILD_TYPE=Release -DBUILD_TESTING=OFF
cmake --build build/ds-arm -j4 --target pokedaisy_ds_libretro
for core in build/gbc-arm/pokedaisy_gbc_libretro.so build/gba-arm/pokedaisy_gba_libretro.so build/ds-arm/pokedaisy_ds_libretro.so; do
    NM=aarch64-linux-gnu-nm sh libretro/test/check_exports.sh "$core"
    if aarch64-linux-gnu-objdump -T "$core" | grep -E 'GLIBC_2\.(3[4-9]|[4-9][0-9])'; then
        echo "$core needs a glibc newer than 2.33"; exit 1
    fi
done

# The second DS core the host's DS CORE row picks beside DSperate: melonDS with real EXPAND (linux/ds-core). C++20, so
# Ubuntu's cross GCC rather than the TrimUI 8.3 SDK, and its zlib from the submodule (the cross sysroot has none). glibc
# 2.34 folded libpthread into libc, so this one is outside the Brick's 2.33 promise: a firmware without it plays on
# DSperate (the host falls back and says so). The name is what DS CORE looks for.
cmake -S third_party/zlib -B build/zlib-arm -DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=aarch64 \
    -DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
    -DCMAKE_INSTALL_PREFIX="$PWD/build/zlib-arm/prefix"
cmake --build build/zlib-arm -j4 && cmake --install build/zlib-arm
git -C third_party/zlib checkout -- . # its build deletes zconf.h
cmake -S linux/ds-core -B build/ds-melon-arm -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_C_COMPILER=aarch64-linux-gnu-gcc -DCMAKE_CXX_COMPILER=aarch64-linux-gnu-g++ \
    -DZLIB_LIBRARY_RELEASE="$PWD/build/zlib-arm/prefix/lib/libz.a" -DZLIB_INCLUDE_DIR="$PWD/build/zlib-arm/prefix/include" \
    "-DCMAKE_MODULE_LINKER_FLAGS=-static-libstdc++ -static-libgcc"
cmake --build build/ds-melon-arm -j4 --target pokedaisy_ds_libretro
NM=aarch64-linux-gnu-nm sh libretro/test/check_exports.sh build/ds-melon-arm/pokedaisy_ds_libretro.so
cp build/ds-melon-arm/pokedaisy_ds_libretro.so build/ds-melon-arm/pokedaisy_ds_melonds_libretro.so

# Boot DS through the AArch64 executable under QEMU. Not on the owner's Mac (.gitlab-ci.yml sets PD_SKIP_QEMU_DS_BOOT):
# there QEMU runs inside an x86_64 container that Rosetta emulates, and DSperate's fixed memory map fails under the two
# ("frontend refused the memory map", then SIGSEGV); every other QEMU test above runs there.
if [ -n "${PD_SKIP_QEMU_DS_BOOT:-}" ]; then
    echo "SKIPPED: the DS boot under QEMU ($PD_SKIP_QEMU_DS_BOOT)"
else
    python3 linux/dsperate/make_diagnostic.py "$tmp/diagnostic.nds"
    SDL_VIDEODRIVER=offscreen SDL_AUDIODRIVER=dummy SDL_RENDER_DRIVER=software POCKET_CORE_DIR="$PWD/build/ds-arm" \
        qemu-aarch64-static -L "$libc" linux/build-arm/pokedaisy-linux \
        --data "$tmp/pd-ds-data" "$tmp/diagnostic.nds" --frames 75 --shot "$tmp/nds.png"
    test -s "$tmp/nds.png"
fi

mkdir -p "$out"
cores="--core build/gba-arm/pokedaisy_gba_libretro.so --core build/gbc-arm/pokedaisy_gbc_libretro.so --core build/ds-arm/pokedaisy_ds_libretro.so --core build/ds-melon-arm/pokedaisy_ds_melonds_libretro.so"
python3 linux/package.py linux/build-arm/pokedaisy-linux "$out" $cores
python3 linux/package.py --portmaster linux/build-arm/pokedaisy-linux "$out" $cores
three="build/gbc-arm/pokedaisy_gbc_libretro.so build/gba-arm/pokedaisy_gba_libretro.so build/ds-arm/pokedaisy_ds_libretro.so"
strip="$NEXTUI_TOOLCHAIN/bin/aarch64-nextui-linux-gnu-strip"
python3 linux/libretro-unified/package.py --cores-only --strip "$strip" --source-ref "$(git rev-parse HEAD)" \
    $three "$out/pokedaisy-libretro-aarch64.zip"
python3 linux/libretro-unified/package.py --strip "$strip" --source-ref "$(git rev-parse HEAD)" \
    $three "$out/PokeDaisy-NXRedux.zip"
ls -l "$out"
