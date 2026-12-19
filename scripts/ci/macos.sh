#!/bin/bash
# The Mac app: macos/package.sh builds the host, its cores and SDL2 for Apple silicon and Intel and zips PokeDaisy.app
# into $1 (.gitlab-ci.yml's macos). On a tag it then plays the real games from the Mac's ROM folder through the packed
# app (macos/test_games.py: a game whose ROM or save isn't there is skipped).
set -euxo pipefail
out="$1"
rm -rf build/macos/arm64 build/macos/x86_64 # the host and cores from a clean folder (SDL2's build is kept)
macos/package.sh "$out"
if [ -n "${CI_COMMIT_TAG:-}" ] || [ "${MACOS_TEST_GAMES:-}" = "1" ]; then
  app=$(mktemp -d)
  ditto -x -k "$out"/PokeDaisy-*-macos.zip "$app"
  python3 macos/test_games.py "$app/PokeDaisy.app" --out "$out/test-games"
  rm -rf "$app"
fi
ls -l "$out"
