#!/bin/bash
# XcodeGen 2.46.0, checksum-pinned, cached in the checkout's .cache/; prints the binary's path (.gitlab-ci.yml).
set -euo pipefail
dir="$(cd "$(dirname "$0")/../.." && pwd)/.cache/xcodegen-2.46.0"
bin="$dir/xcodegen/bin/xcodegen"
if [ ! -x "$bin" ]; then
    mkdir -p "$dir"
    curl -fsSL -o "$dir/xcodegen.zip" https://github.com/yonaskolb/XcodeGen/releases/download/2.46.0/xcodegen.zip
    echo "4d9e34b62172d645eed6457cac13fc222569974098ef4ee9c3368bedf0196806  $dir/xcodegen.zip" | shasum -a 256 -c - >&2
    unzip -q -o "$dir/xcodegen.zip" -d "$dir"
fi
echo "$bin"
