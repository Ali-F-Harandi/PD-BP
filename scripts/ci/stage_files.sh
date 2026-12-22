#!/bin/bash
# Gathers the tag's files from the jobs before it into website/release-files/<tag>/ and lists them in
# src/data/release-files.json (no upload: that's publish.sh). The pipeline's artifacts are then the release's draft.
set -euo pipefail
tag="$1"
dir="website/release-files/$tag"
rm -rf "$dir" && mkdir -p "$dir"
cp dist/PokeDaisy-*.apk "$dir/"
# The 3DS core the APK downloads (NativePacks.kt): it must be beside the APK under this tag, by this exact name.
cp dist/libpk_n3ds-arm64-*.so.gz "$dir/"
# The second 3DS core (Azahar RF, 3DS CORE), downloaded the same way the first time a game starts on it.
cp dist/libpk_n3ds_rf-arm64-*.so.gz "$dir/"
cp linux-artifacts/*.zip windows-out/*.zip macos-out/*.zip "$dir/"
cp 3ds-out/pokedaisy.cia 3ds-out/pokedaisy.3dsx 3ds-out/pokedaisy-cia-qr.png "$dir/"
# The Switch homebrew program (the switch job; docs/manual/switch.md), unless the tag was pushed without it
# (`make release SWITCH=0`). Otherwise a missing .nro fails here: a broken build never drops it quietly.
if [ "${SHIP_SWITCH:-true}" = "false" ]; then
  echo "SHIP_SWITCH=false: no Switch build in this release"
else
  cp build/switch/pokedaisy.nro "$dir/"
fi
# The PS Vita homebrew (the vita job, which may fail without holding a release back: docs/manual/vita.md).
if [ -f build/vita/pokedaisy.vpk ]; then
  cp build/vita/pokedaisy.vpk "$dir/"
else
  echo "!! no build/vita/pokedaisy.vpk: this release has no PS Vita build"
fi
cp source-out/*-source.tar.gz "$dir/"
# source.json for a release only. No IPA: the app failed its launch check (ios_release.sh), the release goes without iOS.
if [ -f ios-out/PokeDaisy.ipa ]; then cp ios-out/PokeDaisy.ipa ios-out/*source.json "$dir/"; else echo "WARNING: no iOS app in this release"; fi
ls -l "$dir"
n=$(ls "$dir"/*.zip | wc -l)
[ "$n" -eq 8 ] || { echo "expected 8 zips (six Linux, one Windows, one Mac), found $n"; exit 1; }
(cd website && npm ci --silent && node scripts/release-files.mjs "$tag")
