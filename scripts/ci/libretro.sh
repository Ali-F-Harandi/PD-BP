#!/bin/bash
# The libretro cores on x86 and aarch64 (exports, glibc 2.17 for armGBA's), then the 3DS / shared UI previews from
# fixtures: .gitlab-ci.yml's libretro-previews (Ubuntu 24.04's Python: tomllib) (was libretro.yml).
set -euxo pipefail
# armGBA builds itself with LTO (-flto=auto): under make -jN GCC's lto-wrapper wants make's jobserver and loses its
# pipes ("write jobserver: Bad file descriptor"), so its builds run without -j (GCC splits the link work itself).
cmake -S libretro -B build/x86 -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5
cmake --build build/x86 -j4 --target pokedaisy_gbc_libretro gb_field_test
gcc -I third_party/mgba/src/platform/libretro -o build/x86/pd_lr_host libretro/test/pd_lr_host.c -ldl -lm
sh libretro/test/check_exports.sh build/x86/pokedaisy_gbc_libretro.so

cmake -S libretro -B build/arm -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 \
    -DCMAKE_TOOLCHAIN_FILE="$PWD/libretro/aarch64.cmake"
cmake --build build/arm -j4 --target pokedaisy_gbc_libretro
NM=aarch64-linux-gnu-nm sh libretro/test/check_exports.sh build/arm/pokedaisy_gbc_libretro.so

cmake -S libretro/armgba -B build/gba-x86 -DCMAKE_BUILD_TYPE=Release
cmake --build build/gba-x86 --target pokedaisy_gba_libretro
sh libretro/test/check_exports.sh build/gba-x86/pokedaisy_gba_libretro.so
cmake -S libretro/armgba -B build/gba-arm -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$PWD/libretro/aarch64.cmake"
cmake --build build/gba-arm --target pokedaisy_gba_libretro
NM=aarch64-linux-gnu-nm sh libretro/test/check_exports.sh build/gba-arm/pokedaisy_gba_libretro.so
newest=$(aarch64-linux-gnu-objdump -T build/gba-arm/pokedaisy_gba_libretro.so | grep -oE 'GLIBC_2\.[0-9]+' | sort -t. -k2 -n | tail -1)
[ "${newest#GLIBC_2.}" -le 17 ] || { echo "pokedaisy_gba_libretro.so needs $newest (2.17 at most)"; exit 1; }

