#!/usr/bin/env bash
# The GameCube / Wii core the Windows build plays .iso / .gcm / .ciso / .rvz with: libretro's prebuilt Dolphin core and
# the Dolphin "Sys" folder it needs (its per-game settings). Build-win.sh stages both beside PokeDaisy.exe.
#
#   bash windows/fetch-dolphin.sh [output folder]     # default: build/win-dolphin
#
# Both are pinned: the core is libretro's Windows x86_64 build of Dolphin 2609.0.159+a91b1d311d, checked by the SHA-256
# of its zip and of the DLL it holds, and Sys comes from that same Dolphin commit (a91b1d311d). A download that doesn't
# match stops the build instead of quietly changing the emulator. To move to a newer build, change all four values below
# together: the version the core reports names the Dolphin commit its Sys folder must come from.
# The libretro buildbot keeps only its "latest" nightly, so once that has moved on, put the matching zip at
# <out>/dolphin_libretro.dll.zip yourself, or set the four values from the environment.
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
out=${1:-$root/build/win-dolphin}
mkdir -p "$out"

dolphin_version=2609.0.159+a91b1d311d
core_url=https://buildbot.libretro.com/nightly/windows/x86_64/latest/dolphin_libretro.dll.zip
core_zip_sha256=${DOLPHIN_CORE_ZIP_SHA256:-e6bf448c20cb743cf285a874982f79bfd487dc6b164d3b7c6ab21f1f0774346e}
core_dll_sha256=${DOLPHIN_CORE_DLL_SHA256:-0e63012aecdcc90f98e1915df6cd4284b9bf0342c1a0ce0b79a39484d6b655d8}
sys_commit=${DOLPHIN_SYS_COMMIT:-a91b1d311d4d57757282e0644a63bfd100d8d232}

sha() { sha256sum "$1" | cut -d' ' -f1; }

if [ ! -f "$out/dolphin_libretro.dll" ] || [ "$(sha "$out/dolphin_libretro.dll")" != "$core_dll_sha256" ]; then
  echo "Dolphin core: downloading libretro's pinned Windows x86_64 build ($dolphin_version)"
  curl -fsSL -o "$out/dolphin_libretro.dll.zip" "$core_url"
  if [ "$(sha "$out/dolphin_libretro.dll.zip")" != "$core_zip_sha256" ]; then
    echo "Dolphin core: the buildbot's latest is not the pinned build." >&2
    echo "  pinned zip sha256: $core_zip_sha256" >&2
    echo "  got:               $(sha "$out/dolphin_libretro.dll.zip")" >&2
    echo "Put the pinned zip at $out/dolphin_libretro.dll.zip, or set DOLPHIN_CORE_ZIP_SHA256 and" >&2
    echo "DOLPHIN_CORE_DLL_SHA256 (with DOLPHIN_SYS_COMMIT) to the new build." >&2
    exit 1
  fi
  unzip -oq "$out/dolphin_libretro.dll.zip" -d "$out"
  if [ "$(sha "$out/dolphin_libretro.dll")" != "$core_dll_sha256" ]; then
    echo "Dolphin core: the zip unpacked to a different DLL than the pinned one." >&2
    exit 1
  fi
fi

if [ ! -f "$out/Sys/codehandler.bin" ] || [ ! -f "$out/.sys-commit" ] || [ "$(cat "$out/.sys-commit")" != "$sys_commit" ]; then
  echo "Dolphin Sys: taking Data/Sys from libretro/dolphin at $sys_commit"
  src=$out/src
  rm -rf "$src" "$out/Sys"
  git init -q "$src"
  git -C "$src" remote add origin https://github.com/libretro/dolphin
  git -C "$src" fetch -q --depth 1 --filter=blob:none --no-tags origin "$sys_commit"
  git -C "$src" sparse-checkout init --cone
  git -C "$src" sparse-checkout set Data/Sys
  git -C "$src" checkout -q --detach FETCH_HEAD
  cp -r "$src/Data/Sys" "$out/Sys"
  printf '%s\n' "$sys_commit" > "$out/.sys-commit"
  rm -rf "$src"
fi

echo "Dolphin: $dolphin_version"
echo "  core sha256: $core_dll_sha256"
echo "  Sys commit:  $sys_commit"
ls -la "$out/dolphin_libretro.dll"
du -sh "$out/Sys"
