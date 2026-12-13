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
cp linux-artifacts/*.zip windows-out/*.zip "$dir/"
cp 3ds-out/pokedaisy.cia 3ds-out/pokedaisy.3dsx 3ds-out/pokedaisy-cia-qr.png "$dir/"
cp source-out/*-source.tar.gz "$dir/"
if [ -d ios-out ]; then cp ios-out/PokeDaisy.ipa ios-out/source.json "$dir/"; fi
ls -l "$dir"
n=$(ls "$dir"/*.zip | wc -l)
[ "$n" -eq 7 ] || { echo "expected 7 zips (six Linux, one Windows), found $n"; exit 1; }
(cd website && npm ci --silent && node scripts/release-files.mjs "$tag")
