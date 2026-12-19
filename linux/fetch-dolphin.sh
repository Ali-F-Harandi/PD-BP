#!/usr/bin/env bash
# The GameCube / Wii core the Linux build plays .iso / .gcm / .ciso / .rvz with: libretro's prebuilt Dolphin core and
# the Dolphin "Sys" folder it needs (its per-game settings). package.py stages both beside the executable.
#
#   bash linux/fetch-dolphin.sh [output folder]     # default: build/linux-dolphin
#
# Both are pinned: the core is libretro's Linux build of Dolphin 2609.0.159+a91b1d311d, checked by the SHA-256 of its
# zip and of the .so it holds, and Sys comes from that same Dolphin commit (a91b1d311d). A download that doesn't match
# stops instead of quietly changing the emulator. To move to a newer build, change all four values below together: the
# version the core reports names the Dolphin commit its Sys folder must come from.
# The libretro buildbot keeps only its "latest" nightly, so once that has moved on, put the matching zip at
# <out>/dolphin_libretro.so.zip yourself, or set the values from the environment.
#
# The aarch64 build needs glibc 2.34: it does not load on the TrimUI Brick (glibc 2.33), so the TrimUI package leaves
# GameCube out. The x86_64 build runs on SteamOS and the desktop distributions this port targets.
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
out=${1:-$root/build/linux-dolphin}
arch=${DOLPHIN_ARCH:-$(uname -m)}
case "$arch" in
  x86_64 | amd64) arch=x86_64 ;;
  aarch64 | arm64) arch=aarch64 ;;
  *)
    echo "Dolphin: unsupported architecture: $arch" >&2
    exit 2
    ;;
esac

dolphin_version=2609.0.159+a91b1d311d
sys_commit=${DOLPHIN_SYS_COMMIT:-a91b1d311d4d57757282e0644a63bfd100d8d232}
case "$arch" in
  x86_64)
    core_zip_sha256=${DOLPHIN_CORE_ZIP_SHA256:-76901dd5873c2b09e3c414306ee0dfde890a92b013a82548cbb77ce3124d34f2}
    core_so_sha256=${DOLPHIN_CORE_SO_SHA256:-0af1b1925356cd3b1d0d6f272af0d68a514573f884467c8a4cb72ffc1ede1dfe}
    ;;
  aarch64)
    core_zip_sha256=${DOLPHIN_CORE_ZIP_SHA256:-51651dc1422c3e5ff24532839d1278f83ee43e5c2515a1d68e208a0c8c9c0d20}
    core_so_sha256=${DOLPHIN_CORE_SO_SHA256:-236b2b149a1a74230b534973bbca2ca6c69ff66d4561afa93ac4a8c3e7d1cc69}
    ;;
esac
core_url=https://buildbot.libretro.com/nightly/linux/$arch/latest/dolphin_libretro.so.zip
core=$out/dolphin_libretro.so

sha() { sha256sum "$1" | cut -d' ' -f1; }

mkdir -p "$out"
if [ ! -f "$core" ] || [ "$(sha "$core")" != "$core_so_sha256" ]; then
  echo "Dolphin core: downloading libretro's pinned Linux $arch build ($dolphin_version)"
  curl -fsSL -o "$out/dolphin_libretro.so.zip" "$core_url"
  if [ "$(sha "$out/dolphin_libretro.so.zip")" != "$core_zip_sha256" ]; then
    echo "Dolphin core: the buildbot's latest is not the pinned build." >&2
    echo "  pinned zip sha256: $core_zip_sha256" >&2
    echo "  got:               $(sha "$out/dolphin_libretro.so.zip")" >&2
    echo "Put the pinned zip at $out/dolphin_libretro.so.zip, or set DOLPHIN_CORE_ZIP_SHA256 and" >&2
    echo "DOLPHIN_CORE_SO_SHA256 (with DOLPHIN_SYS_COMMIT) to the new build." >&2
    exit 1
  fi
  unzip -oq "$out/dolphin_libretro.so.zip" -d "$out"
  if [ "$(sha "$core")" != "$core_so_sha256" ]; then
    echo "Dolphin core: the zip unpacked to a different .so than the pinned one." >&2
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
  # Dolphin is GPL 2.0 or later; package.py copies these with the core. COPYING is Dolphin's notice, the SPDX file the
  # licence text itself.
  curl -fsSL "https://raw.githubusercontent.com/libretro/dolphin/$sys_commit/COPYING" -o "$out/COPYING" || rm -f "$out/COPYING"
  curl -fsSL "https://raw.githubusercontent.com/libretro/dolphin/$sys_commit/LICENSES/GPL-2.0-or-later.txt" -o "$out/COPYING-GPL-2.0.txt" || rm -f "$out/COPYING-GPL-2.0.txt"
  printf '%s\n' "$sys_commit" > "$out/.sys-commit"
  rm -rf "$src"
fi
if [ ! -f "$out/COPYING-GPL-2.0.txt" ]; then
  curl -fsSL "https://raw.githubusercontent.com/libretro/dolphin/$sys_commit/LICENSES/GPL-2.0-or-later.txt" -o "$out/COPYING-GPL-2.0.txt" || rm -f "$out/COPYING-GPL-2.0.txt"
fi

echo "Dolphin: $dolphin_version"
echo "  core sha256: $core_so_sha256"
echo "  Sys commit:  $sys_commit"
ls -la "$core"
du -sh "$out/Sys"
