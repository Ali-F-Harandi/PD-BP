#!/bin/bash
# The PC fan games' core for Android (mkxp-z's libretro core, arm64), the file players download on their first PC game
# (app: PcCoreDownload.kt). Built on a Mac from white-axe/mkxp-z's libretro branch at MKXPZ_COMMIT with
# third_party/patches/mkxp-z-libretro-pokedaisy.patch; native-capture/pc_probe/README.md has the long story.
#
#   scripts/build_pc_core.sh <work dir> [out dir]
#
# Needs (Homebrew): meson ninja binaryen universal-ctags make autoconf automake libtool gnu-sed grep gnu-tar coreutils
# findutils ruby; the Android NDK (ANDROID_NDK, else the newest under ~/Library/Android/sdk/ndk). Fetches WASI SDK 30
# (checked against WASI_SDK_SHA256) and mkxp-z into <work dir>. Writes <out dir>/mkxp-z_libretro_android.so (stripped),
# its .gz (what's hosted) and a .sha256 of each. The core is GPL-2.0-or-later: the release names MKXPZ_COMMIT and the
# patch, which are its source.
set -euo pipefail

MKXPZ_REPO=https://github.com/white-axe/mkxp-z.git
MKXPZ_COMMIT=650cb0888a07d0b5044e131160ddfa53feaf595b
WASI_SDK_URL=https://github.com/WebAssembly/wasi-sdk/releases/download/wasi-sdk-30/wasi-sdk-30.0-arm64-macos.tar.gz
WASI_SDK_SHA256=2c2ed99296857e60fd14c3f40fe226231f296409502491094704089c31a16740

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$(mkdir -p "${1:?usage: build_pc_core.sh <work dir> [out dir]}" && cd "$1" && pwd)"
OUT="$(mkdir -p "${2:-$WORK/out}" && cd "${2:-$WORK/out}" && pwd)"
NDK="${ANDROID_NDK:-$(ls -d "$HOME"/Library/Android/sdk/ndk/* | sort -V | tail -1)}"
NDK_LLVM="$NDK/toolchains/llvm/prebuilt/darwin-x86_64"
BREW="$(brew --prefix)"

# GNU tools first (the Makefile's sed uses \w, which BSD sed doesn't know), Homebrew's Ruby (sandbox-bindgen.rb needs a
# newer one than macOS's 2.6).
for g in gnu-sed grep coreutils findutils libtool make gnu-tar; do
    PATH="$BREW/opt/$g/libexec/gnubin:$PATH"
done
PATH="$BREW/opt/ruby/bin:$PATH"
export PATH

cd "$WORK"
if [ ! -x wasi-sdk-30.0-arm64-macos/bin/clang ]; then
    [ -f wasi-sdk.tar.gz ] || curl -fL --retry 3 -o wasi-sdk.tar.gz "$WASI_SDK_URL"
    echo "$WASI_SDK_SHA256  wasi-sdk.tar.gz" | shasum -a 256 -c -
    tar xzf wasi-sdk.tar.gz
fi
WASI_SDK="$WORK/wasi-sdk-30.0-arm64-macos"

if [ ! -d mkxp-z/.git ]; then
    git clone -q --branch libretro "$MKXPZ_REPO" mkxp-z
fi
git -C mkxp-z checkout -q "$MKXPZ_COMMIT"
# Our patch, once (a tree that has it is left alone).
if ! git -C mkxp-z apply --reverse --check "$ROOT/third_party/patches/mkxp-z-libretro-pokedaisy.patch" 2>/dev/null; then
    git -C mkxp-z apply "$ROOT/third_party/patches/mkxp-z-libretro-pokedaisy.patch"
fi

# Stage 1, platform-agnostic. /bin/bash, not /bin/sh: macOS's sh turns echo's \xNN into raw bytes, and the func-types
# header then isn't valid UTF-8. Ruby itself one job at a time first: its extensions race under -j.
STAGE1=(SHELL=/bin/bash WASI_SDK="$WASI_SDK" WASM_OPT="$(command -v wasm-opt)" CTAGS="$(command -v ctags)")
(cd mkxp-z/libretro && gmake -j1 "${STAGE1[@]}" "$PWD/build/lib/Dist/bin/ruby")
(cd mkxp-z/libretro && gmake -j"$(sysctl -n hw.ncpu)" "${STAGE1[@]}")
if LC_ALL=C grep -q $'[\x80-\xff]' mkxp-z/libretro/build/libretro-stage1/ruby/mkxp-sandbox-ruby-func-types.h; then
    echo "mkxp-sandbox-ruby-func-types.h holds raw bytes: stage 1 ran under a shell whose echo expands escapes" >&2
    exit 1
fi

# Stage 2: the core for Android arm64.
(cd mkxp-z && gmake -f Makefile.libretro platform=android-arm64 ANDROID_NDK_CLANG="$NDK_LLVM" \
    ANDROID_NDK_LLVM="$NDK_LLVM" NUMPROC="$(sysctl -n hw.ncpu)")

core="$(find mkxp-z -name 'mkxp-z_libretro_android.so' -newer mkxp-z/Makefile.libretro | head -1)"
[ -n "$core" ] || { echo "no mkxp-z_libretro_android.so came out of stage 2" >&2; exit 1; }
"$NDK_LLVM/bin/llvm-strip" -o "$OUT/mkxp-z_libretro_android.so" "$core"
gzip -9 -n -c "$OUT/mkxp-z_libretro_android.so" > "$OUT/mkxp-z_libretro_android.so.gz"
(cd "$OUT" && shasum -a 256 mkxp-z_libretro_android.so mkxp-z_libretro_android.so.gz | tee SHA256SUMS)
ls -l "$OUT"
