#!/bin/bash
# The Switch homebrew program, build/switch/pokedaisy.nro, in devkitPro's devkitA64 image (.gitlab-ci.yml's switch;
# `make switch` runs it in the same image on this Mac). Then the legal rules' link check (docs/plans/switch-port.md,
# CLAUDE.md's Switch paragraph): the program must link none of the network, key, system-file or account services.
set -euxo pipefail
# melonDS's patches once, before the build: its two DS engines (with and without the recompiler) are configured side by
# side and each applies them, so on an unpatched checkout one saw the other's half-applied patch and failed.
cmake -DMELONDS_DIR="$PWD/third_party/melonds" -P third_party/patches/apply_melonds_patch.cmake
cmake -S switch -B build/switch -DCMAKE_TOOLCHAIN_FILE=/opt/devkitpro/cmake/Switch.cmake -DCMAKE_BUILD_TYPE=Release
cmake --build build/switch -j"${JOBS:-$(nproc)}"
nm=/opt/devkitpro/devkitA64/bin/aarch64-none-elf-nm
[ -x "$nm" ] || nm=nm
if "$nm" -C build/switch/pokedaisy.elf | grep -E 'socketInitialize|nifm|splInitialize|esInitialize|fsOpenBis|setcal'; then
  echo "pokedaisy.elf links a network, key, system-file or account service: the Switch build's legal rules forbid it"
  exit 1
fi
ls -l build/switch/pokedaisy.nro
