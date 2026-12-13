#!/bin/bash
# The 3DS program, pokedaisy.elf and .3dsx, into $1, in the devkitARM image (.gitlab-ci.yml's 3ds; was 3ds.yml's build).
# threeds_cia.sh packs the CIA from it in a newer image (makerom wants glibc 2.38).
set -euxo pipefail
out="$1"

# The link's -flto=auto under make -jN hit make's jobserver on the Mac runner ("lto1: internal compiler error: in
# return_token"); Ninja can't take mGBA's 3DS rules (two rules make mgba.3dsx). So: the build in parallel, and when that
# fails, again without -j: only the link is left by then, and without a jobserver LTO splits that work itself. A real
# error fails both.
(cd 3ds/ctr && cmake -S . -B build -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$PWD/../../third_party/mgba/src/platform/3ds/CMakeToolchain.txt" \
    && { cmake --build build -j"$(nproc)" || { echo "the parallel build failed: again without -j"; cmake --build build; }; })
mkdir -p "$out"
cp 3ds/ctr/build/pokedaisy.elf 3ds/ctr/build/pokedaisy.3dsx "$out/"
ls -l "$out"
