#!/bin/bash
# The Windows cores and host under MinGW, zipped into $2 by windows/package.sh (.gitlab-ci.yml's windows; was windows.yml).
set -euxo pipefail
b="$1"; out="$2"
tc=-DCMAKE_TOOLCHAIN_FILE=/usr/share/mingw/toolchain-mingw64.cmake
cmake -G Ninja -S libretro -B "$b/gbc" $tc -DCMAKE_BUILD_TYPE=Release
cmake --build "$b/gbc" --target pokedaisy_gbc_libretro
cmake -G Ninja -S libretro/armgba -B "$b/gba" $tc -DCMAKE_BUILD_TYPE=Release -DARMGBA_JIT=OFF
cmake --build "$b/gba" --target pokedaisy_gba_libretro
rm -rf "$b/ds" # always from a clean folder: a stale one once hid a broken build
cmake -G Ninja -S windows/ds-core -B "$b/ds" $tc -DCMAKE_BUILD_TYPE=Release
cmake --build "$b/ds" --target pokedaisy_ds_libretro
# The 3DS core (Azahar's libretro core, libretro/n3ds), when the Azahar submodule is there.
azahar="${AZAHAR_DIR:-$PWD/third_party/azahar}"
if [ -f "$azahar/externals/dynarmic/CMakeLists.txt" ]; then
  # Azahar calls MinGW's archiver by MXE's name (libretro/n3ds/CMakeLists.txt): Fedora's under that name.
  mkdir -p "$b/mxe-bin"
  ln -sf "$(command -v x86_64-w64-mingw32-gcc-ar)" "$b/mxe-bin/x86_64-w64-mingw32.static-gcc-ar"
  export PATH="$(cd "$b/mxe-bin" && pwd):$PATH"
  cmake -G Ninja -S libretro/n3ds -B "$b/n3ds" $tc -DCMAKE_BUILD_TYPE=Release -DAZAHAR_DIR="$azahar"
  cmake --build "$b/n3ds" --target pokedaisy_3ds_libretro
fi
cmake -G Ninja -S windows -B "$b/host" $tc -DCMAKE_BUILD_TYPE=Release -DAZAHAR_DIR="$azahar"
cmake --build "$b/host" --target PokeDaisy
git -C third_party/zlib checkout -- . # its build deletes zconf.h
windows/package.sh "$b" "$out"
ls -l "$out"
