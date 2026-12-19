#!/usr/bin/env bash
# Builds and packs PokeDaisy for macOS as a release ships it: PokeDaisy-<version>-macos.zip holding PokeDaisy.app, one
# universal app (Apple silicon + Intel) of the desktop host (linux/main.c) with its cores and its own SDL2:
#
#   PokeDaisy.app/Contents/MacOS/PokeDaisy               the host
#   PokeDaisy.app/Contents/Frameworks/*.dylib            SDL2 and the cores: pokedaisy_gbc (GB / GBC, mGBA),
#                                                        pokedaisy_gba (GBA, armGBA), pokedaisy_ds (DS, the app's melonDS),
#                                                        pokedaisy_3ds (3DS, Azahar's) and MoltenVK (Vulkan on Metal)
#   PokeDaisy.app/Contents/Resources/                    the icon, LICENSE, NOTICE, licenses/, SOURCE.txt
#
#   macos/package.sh <out dir> [version] [commit]
#
# Each CPU is configured and built on its own (melonDS and armGBA pick their CPU code when CMake runs), then lipo joins
# them. SDL2 is built from source: $SDL2_SRC, else Azahar's copy (third_party/azahar/externals/sdl2/SDL), else a clone of
# the pinned tag. MACOS_ARCHS="arm64" builds one CPU (a quicker local build). The build folder is build/macos
# ($MACOS_BUILD to move it).
#
# The 3DS core (libretro/n3ds) is built from $AZAHAR_DIR, else third_party/azahar (git submodule update --init
# --recursive third_party/azahar): with neither, the app has no 3DS core and says so. It draws through Vulkan (the host's
# hw_vk.c), on MoltenVK's release, downloaded once and checked by its SHA-256 (MACOS_N3DS=0 leaves both out).
#
# Signing: ad hoc by default (players open it with right-click > Open the first time: docs/manual/macos.md). With
# ~/.config/pokedaisy/macos/notary.env (MACOS_SIGN_IDENTITY="Developer ID Application: ..." and MACOS_NOTARY_PROFILE,
# a `xcrun notarytool store-credentials` profile) it is signed with the hardened runtime and notarized instead.
set -euo pipefail

mkdir -p "$1"
out=$(cd "$1" && pwd)
root=$(cd "$(dirname "$0")/.." && pwd)
version=${2:-$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' "$root/app/build.gradle.kts")}
build_number=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' "$root/app/build.gradle.kts")
commit=${3:-$(git -C "$root" rev-parse HEAD)}
archs=${MACOS_ARCHS:-arm64 x86_64}
build=${MACOS_BUILD:-$root/build/macos}
min_macos=12.0 # MoltenVK's own minimum
sdl_tag=release-2.32.10
moltenvk_version=v1.4.2
moltenvk_sha256=f95765a6229cb7b915990a2890ce12ebe36a730b021545d3d52ae69ce4c4024e
azahar=${AZAHAR_DIR:-$root/third_party/azahar}
n3ds=${MACOS_N3DS:-1}
if [ "$n3ds" = 1 ] && [ ! -f "$azahar/externals/dynarmic/CMakeLists.txt" ]; then
  echo "no Azahar at $azahar: the app is built without its 3DS core" >&2
  n3ds=0
fi
name="PokeDaisy-${version}-macos"
jobs=$(sysctl -n hw.ncpu)
mkdir -p "$build"
# Each step's output goes to build/macos/<step>.log; a failing step prints its log's end.
step() { # step <log name> <command>...
  local log="$build/$1.log"; shift
  "$@" >"$log" 2>&1 || { echo "failed: $* (see $log)" >&2; tail -30 "$log" >&2; return 1; }
}

# ---- SDL2 (one universal dylib) ----
sdl_src=${SDL2_SRC:-}
if [ -z "$sdl_src" ] && [ -f "$root/third_party/azahar/externals/sdl2/SDL/CMakeLists.txt" ]; then
  sdl_src="$root/third_party/azahar/externals/sdl2/SDL"
fi
if [ -z "$sdl_src" ]; then
  sdl_src="$build/sdl2-src"
  [ -f "$sdl_src/CMakeLists.txt" ] || git clone -q --depth 1 --branch "$sdl_tag" https://github.com/libsdl-org/SDL.git "$sdl_src"
fi
sdl_prefix="$build/sdl2"
if [ ! -f "$sdl_prefix/lib/libSDL2-2.0.0.dylib" ]; then
  step sdl2-configure cmake -S "$sdl_src" -B "$build/sdl2-build" -G Ninja -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_OSX_ARCHITECTURES="${archs// /;}" -DCMAKE_OSX_DEPLOYMENT_TARGET=$min_macos \
    -DCMAKE_INSTALL_PREFIX="$sdl_prefix" -DSDL_SHARED=ON -DSDL_STATIC=OFF -DSDL_TEST=OFF -DSDL_TESTS=OFF
  step sdl2-build cmake --build "$build/sdl2-build" -j "$jobs"
  step sdl2-install cmake --install "$build/sdl2-build"
fi
sdl_lib="$sdl_prefix/lib/libSDL2-2.0.0.dylib"
sdl_license="$sdl_src/LICENSE.txt"
[ -f "$sdl_license" ] || sdl_license="$sdl_src/COPYING.txt"

# ---- MoltenVK (the 3DS core's Vulkan; one universal dylib in its release) ----
moltenvk="$build/moltenvk/MoltenVK/MoltenVK/dynamic/dylib/macOS"
if [ "$n3ds" = 1 ] && [ ! -f "$moltenvk/libMoltenVK.dylib" ]; then
  mkdir -p "$build/moltenvk"
  curl -sSL -o "$build/moltenvk/MoltenVK-macos.tar" \
    "https://github.com/KhronosGroup/MoltenVK/releases/download/$moltenvk_version/MoltenVK-macos.tar"
  echo "$moltenvk_sha256  $build/moltenvk/MoltenVK-macos.tar" | shasum -a 256 -c - >/dev/null ||
    { echo "MoltenVK's download doesn't match its SHA-256" >&2; exit 1; }
  tar -xf "$build/moltenvk/MoltenVK-macos.tar" -C "$build/moltenvk"
  rm "$build/moltenvk/MoltenVK-macos.tar"
fi

# ---- the host and the cores, one CPU at a time ----
for arch in $archs; do
  b="$build/$arch"
  # CMAKE_SYSTEM_PROCESSOR follows the CPU being built (it is the Mac's own otherwise), so the cores' CPU code matches.
  common=(-G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 -DCMAKE_OSX_ARCHITECTURES=$arch
          -DCMAKE_OSX_DEPLOYMENT_TARGET=$min_macos)
  if [ "$arch" != "$(uname -m)" ]; then
    common+=(-DCMAKE_SYSTEM_NAME=Darwin -DCMAKE_SYSTEM_PROCESSOR=$arch)
  fi
  echo "== $arch"
  step "$arch-gbc" cmake -S "$root/libretro" -B "$b/gbc" "${common[@]}"
  step "$arch-gbc-build" cmake --build "$b/gbc" --target pokedaisy_gbc_libretro -j "$jobs"
  step "$arch-gba" cmake -S "$root/libretro/armgba" -B "$b/gba" "${common[@]}" -DARMGBA_JIT=OFF
  step "$arch-gba-build" cmake --build "$b/gba" --target pokedaisy_gba_libretro -j "$jobs"
  step "$arch-ds" cmake -S "$root/linux/ds-core" -B "$b/ds" "${common[@]}"
  step "$arch-ds-build" cmake --build "$b/ds" -j "$jobs"
  if [ "$n3ds" = 1 ]; then
    step "$arch-3ds" cmake -S "$root/libretro/n3ds" -B "$b/n3ds" "${common[@]}" -DAZAHAR_DIR="$azahar"
    step "$arch-3ds-build" cmake --build "$b/n3ds" --target pokedaisy_3ds_libretro -j "$jobs"
  fi
  step "$arch-host" cmake -S "$root/linux" -B "$b/host" "${common[@]}" -DBUILD_TESTING=OFF \
    -DSDL2_INCLUDE_DIR="$sdl_prefix/include/SDL2" -DSDL2_LIBRARY="$sdl_lib" \
    -DPD_VULKAN_INCLUDE="$azahar/externals/vulkan-headers/include"
  step "$arch-host-build" cmake --build "$b/host" --target pokedaisy-linux -j "$jobs"
done

git -C "$root/third_party/zlib" checkout -- . 2>/dev/null || true # its build deletes zconf.h (as windows.sh says)

# ---- the app ----
stage=$(mktemp -d)
app="$stage/PokeDaisy.app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Frameworks" "$app/Contents/Resources/licenses"
join() { # join <out> <one file per CPU>...
  local target=$1; shift
  if [ $# -eq 1 ]; then cp "$1" "$target"; else lipo -create "$@" -output "$target"; fi
}
files() { for arch in $archs; do echo "$build/$arch/$1"; done; }
join "$app/Contents/MacOS/PokeDaisy" $(files host/pokedaisy-linux)
join "$app/Contents/Frameworks/pokedaisy_gbc_libretro.dylib" $(files gbc/pokedaisy_gbc_libretro.dylib)
join "$app/Contents/Frameworks/pokedaisy_gba_libretro.dylib" $(files gba/pokedaisy_gba_libretro.dylib)
join "$app/Contents/Frameworks/pokedaisy_ds_libretro.dylib" $(files ds/pokedaisy_ds_libretro.so)
cp "$sdl_lib" "$app/Contents/Frameworks/libSDL2-2.0.0.dylib"
if [ "$n3ds" = 1 ]; then
  join "$app/Contents/Frameworks/pokedaisy_3ds_libretro.dylib" $(files n3ds/pokedaisy_3ds_libretro.dylib)
  cp "$moltenvk/libMoltenVK.dylib" "$app/Contents/Frameworks/libMoltenVK.dylib"
fi
# The host finds SDL2 in Contents/Frameworks.
install_name_tool -id @rpath/libSDL2-2.0.0.dylib "$app/Contents/Frameworks/libSDL2-2.0.0.dylib"
old_sdl=$(otool -L "$app/Contents/MacOS/PokeDaisy" | awk '/libSDL2/ {print $1; exit}')
install_name_tool -change "$old_sdl" @rpath/libSDL2-2.0.0.dylib "$app/Contents/MacOS/PokeDaisy"
install_name_tool -add_rpath @executable_path/../Frameworks "$app/Contents/MacOS/PokeDaisy"
# The cores' own names (a library's first entry in otool -L), so none names a build folder. The DS core is a module
# (no name of its own).
cores="gbc gba"
[ "$n3ds" = 1 ] && cores="$cores 3ds"
for core in $cores; do
  install_name_tool -id "@rpath/pokedaisy_${core}_libretro.dylib" "$app/Contents/Frameworks/pokedaisy_${core}_libretro.dylib"
done

# Every library the app loads is the system's or the app's own.
bad=0
for f in "$app/Contents/MacOS/PokeDaisy" "$app/Contents/Frameworks/"*.dylib; do
  # (otool lists each CPU of a universal file under its own header line; the libraries are the indented lines.)
  for lib in $(otool -L "$f" | awk '/^\t/ {print $1}' | sort -u); do
    case "$lib" in
      /usr/lib/*|/System/*|@rpath/*) ;;
      *) echo "outside the app: $(basename "$f") links $lib" >&2; bad=1 ;;
    esac
  done
  for arch in $archs; do
    lipo "$f" -verify_arch "$arch" || { echo "$(basename "$f") has no $arch code" >&2; bad=1; }
  done
done
[ "$bad" = 0 ] || exit 1

# The icon: macos/AppIcon.png (macos/make_icon.py) at every size macOS asks for.
iconset="$stage/PokeDaisy.iconset"
mkdir "$iconset"
for s in 16 32 128 256 512; do
  sips -z $s $s "$root/macos/AppIcon.png" --out "$iconset/icon_${s}x${s}.png" >/dev/null
  sips -z $((s * 2)) $((s * 2)) "$root/macos/AppIcon.png" --out "$iconset/icon_${s}x${s}@2x.png" >/dev/null
done
iconutil -c icns "$iconset" -o "$app/Contents/Resources/PokeDaisy.icns"
rm -rf "$iconset"

# Info.plist: the short version is numbers only (1.7.2 of 1.7.2-beta.1), the build number the app's versionCode.
short=$(echo "$version" | sed 's/^\([0-9][0-9.]*\).*/\1/')
sed -e "s/@VERSION@/$short/" -e "s/@BUILD@/$build_number/" -e "s/@MIN_MACOS@/$min_macos/" \
  "$root/macos/Info.plist.in" > "$app/Contents/Info.plist"
plutil -lint "$app/Contents/Info.plist" >/dev/null

r="$app/Contents/Resources"
cp "$root/LICENSE" "$root/NOTICE" "$r/"
l="$r/licenses"
cp "$root/third_party/mgba/LICENSE" "$l/mGBA-MPL-2.0.txt"
cp "$root/third_party/mgba/src/third-party/blip_buf/license.txt" "$l/blip_buf-LGPL-2.1.txt"
cp "$root/third_party/mgba/src/third-party/inih/LICENSE.txt" "$l/inih-BSD.txt"
cp "$root/third_party/armgba/LICENSES/MPL-2.0.txt" "$l/armGBA-MPL-2.0.txt"
cp "$root/third_party/melonds/LICENSE" "$l/melonDS-GPL-3.0.txt"
cp "$root/third_party/zlib/LICENSE" "$l/zlib.txt"
cp "$root/third_party/rcheevos/LICENSE" "$l/rcheevos-MIT.txt"
cp "$sdl_license" "$l/SDL2-zlib.txt"
if [ "$n3ds" = 1 ]; then
  cp "$azahar/license.txt" "$l/Azahar-GPL.txt"
  cp "$build/moltenvk/MoltenVK/LICENSE" "$l/MoltenVK-Apache-2.0.txt"
  sed -n '1,/\*\//p' "$root/linux/libretro_vulkan.h" > "$l/libretro_vulkan-MIT.txt"
  # Azahar's externals keep their own licenses: every one's text, by the folder it came from.
  mkdir -p "$l/azahar-externals"
  for d in "$azahar"/externals/*/; do
    for f in "$d"LICENSE* "$d"COPYING* "$d"LICENCE* "$d"license.*; do
      [ -f "$f" ] && cp "$f" "$l/azahar-externals/$(basename "$d")-$(basename "$f")"
    done
  done
fi
echo 'Pixel Operator by Jayvee Enaguas. CC0. See NOTICE.' > "$l/PixelOperator.txt"
printf 'Source: https://gitlab.com/pokedaisy/pokedaisy\nVersion: %s\nCommit: %s\nBuild: macos/package.sh at this commit\n' \
  "$version" "$commit" > "$r/SOURCE.txt"

# ---- signing ----
notary="$HOME/.config/pokedaisy/macos/notary.env"
if [ -f "$notary" ]; then
  # shellcheck disable=SC1090
  . "$notary"
  # The hardened runtime with the DS core's JIT allowed (melonDS maps its code with MAP_JIT).
  for f in "$app/Contents/Frameworks/"*.dylib; do
    codesign --force --timestamp --options runtime --sign "$MACOS_SIGN_IDENTITY" "$f"
  done
  codesign --force --timestamp --options runtime --entitlements "$root/macos/PokeDaisy.entitlements" \
    --sign "$MACOS_SIGN_IDENTITY" "$app"
else
  # Ad hoc: Apple silicon runs nothing unsigned. No hardened runtime, so the JIT needs no entitlement.
  for f in "$app/Contents/Frameworks/"*.dylib; do codesign --force --sign - "$f"; done
  codesign --force --sign - "$app"
fi
codesign --verify --strict --deep "$app"

rm -f "$out/$name.zip"
ditto -c -k --sequesterRsrc --keepParent "$app" "$out/$name.zip"
if [ -f "$notary" ]; then
  xcrun notarytool submit "$out/$name.zip" --keychain-profile "$MACOS_NOTARY_PROFILE" --wait
  xcrun stapler staple "$app"
  rm -f "$out/$name.zip"
  ditto -c -k --sequesterRsrc --keepParent "$app" "$out/$name.zip"
fi
rm -rf "$stage"
ls -l "$out/$name.zip"
