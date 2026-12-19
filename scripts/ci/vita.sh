#!/bin/bash
# The PS Vita homebrew (vita/, .gitlab-ci.yml's vita job): build/vita/pokedaisy.vpk, in an amd64 Ubuntu with cmake, git,
# curl, bzip2, xz and unzip, with third_party/mgba and libvita2d checked out (`make vita` runs it in Docker). VitaSDK is
# pinned: vdpm's bootstrap script from its v0.1.6 release, checked against its SHA-256, installs the 2026.08 release
# series (VITASDK_CHANNEL). Moving to a newer one is a change here.
set -euo pipefail
export VITASDK="${VITASDK:-/usr/local/vitasdk}" VITASDK_CHANNEL="2026.08"
url=https://github.com/vitasdk/vdpm/releases/download/v0.1.6/bootstrap-vitasdk.sh
sha=d578abb9954962500faae652327c65778da93aecc57179ef62ccc202f495cbc7
if [ ! -x "$VITASDK/bin/arm-vita-eabi-gcc" ]; then # it wants a new directory
  script="$(mktemp)"
  curl -fsSL -o "$script" "$url"
  echo "$sha  $script" | sha256sum -c -
  bash "$script"
fi
export PATH="$VITASDK/bin:$PATH"
vdpm status || true # the series and packages installed, in the log
cmake -S vita -B build/vita -DCMAKE_BUILD_TYPE=Release
cmake --build build/vita -j"${JOBS:-4}"
# The version in it is the app's, and the licences ride along.
version="$(sed -n 's/^ *versionName = "\(.*\)"/\1/p' app/build.gradle.kts | head -1)"
grep -aq "$version" build/vita/pokedaisy.elf || { echo "pokedaisy.elf doesn't say $version"; exit 1; }
unzip -Z1 build/vita/pokedaisy.vpk | grep -x licenses.txt
ls -l build/vita/pokedaisy.vpk
