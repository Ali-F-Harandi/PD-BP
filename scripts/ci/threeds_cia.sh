#!/bin/bash
# The 3DS CIA (+ on a tag its QR code) from the 3ds job's pokedaisy.elf in $1, written beside it (.gitlab-ci.yml's
# 3ds-cia, Ubuntu 24.04: makerom wants glibc 2.38; was 3ds.yml's CIA and QR steps).
set -euxo pipefail
out="$1"
apt-get update -qq && apt-get install -y -qq --no-install-recommends curl unzip qrencode ca-certificates file >/dev/null
tools="$(mktemp -d)"
curl -fsSL -o "$tools/makerom.zip" "$MAKEROM_URL"
curl -fsSL -o "$tools/bannertool.zip" "$BANNERTOOL_URL"
echo "$MAKEROM_SHA256  $tools/makerom.zip" | sha256sum -c -
echo "$BANNERTOOL_SHA256  $tools/bannertool.zip" | sha256sum -c -
unzip -q "$tools/makerom.zip" -d "$tools/makerom"
unzip -q "$tools/bannertool.zip" -d "$tools/bannertool"
install "$tools/makerom/makerom" "$tools/bannertool/linux-x86_64/bannertool" /usr/local/bin/

version=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts)
3ds/tools/make_cia.sh "$out/pokedaisy.elf" "$out/pokedaisy.cia" "$version"
if [ -n "${CI_COMMIT_TAG:-}" ]; then
    # Plain http: the 3DS can't check Cloudflare's ECDSA certificate (docs/RELEASING.md).
    qrencode -s 8 -m 3 -o "$out/pokedaisy-cia-qr.png" "http://dl.pokedaisy.com/$CI_COMMIT_TAG/pokedaisy.cia"
fi
ls -l "$out"
