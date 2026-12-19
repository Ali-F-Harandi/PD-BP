#!/bin/sh
# Builds wii_dump (README.md): Dolphin's own build with wii_dump added by hook.cmake, headless (no Qt, Vulkan,
# NetPlay, updater, analytics, sound devices). Run from anywhere; the build goes to native-capture/wii_dump/build.
set -e
here=$(cd "$(dirname "$0")" && pwd)
dolphin="$here/../../third_party/dolphin"
cmake -S "$dolphin" -B "$here/build" -G Ninja -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_PROJECT_INCLUDE="$here/hook.cmake" \
  -DENABLE_QT=OFF -DENABLE_NOGUI=ON -DENABLE_TESTS=OFF -DUSE_MGBA=OFF -DENABLE_AUTOUPDATE=OFF \
  -DENABLE_ANALYTICS=OFF -DUSE_DISCORD_PRESENCE=OFF -DUSE_UPNP=OFF -DUSE_RETRO_ACHIEVEMENTS=OFF \
  -DENABLE_LLVM=OFF -DENCODE_FRAMEDUMPS=OFF -DENABLE_VULKAN=OFF -DUSE_BUNDLED_MOLTENVK=OFF \
  -DMACOS_CODE_SIGNING=OFF -DENABLE_SDL=OFF -DENABLE_CUBEB=OFF
ninja -C "$here/build" wii_dump dolphin-tool
