#!/bin/sh
# Fetches and verifies the pinned Metal-backed ANGLE iOS xcframeworks (libEGL + libGLESv2)
# and EGL/GLES3 headers from kivy/angle-builder into <out> (default: shared/build/pkcore/angle).
# Re-runs are a fast no-op once the pinned version is present.
# Set POKEDAISY_ANGLE_ARCHIVE=/path/to/angle-iphoneall-universal.tar.gz to use a local mirror.
set -eu

here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
out=${1:-"$root/shared/build/pkcore/angle"}

ANGLE_VERSION="chromium-7151_rev1"
ANGLE_URL="https://github.com/kivy/angle-builder/releases/download/${ANGLE_VERSION}/angle-iphoneall-universal.tar.gz"
ANGLE_SHA256="ac2b6bff844ce3463fc8386f28d05081ab529a297d7edfe2163a0aefb858a8e2"

is_ready() {
    [ -f "$out/.version" ] \
        && [ "$(cat "$out/.version")" = "$ANGLE_VERSION" ] \
        && [ -d "$out/libEGL.xcframework" ] \
        && [ -d "$out/libGLESv2.xcframework" ] \
        && [ -f "$out/include/EGL/eglext_angle.h" ]
}

if is_ready; then
    exit 0
fi

mkdir -p "$(dirname "$out")"

# Serialize concurrent fetches using a kernel-released flock so SIGKILL never leaves a stale lock.
if [ "${POKEDAISY_ANGLE_LOCKED:-0}" != "1" ]; then
    exec python3 -c '
import fcntl, os, subprocess, sys
lock_path = sys.argv[1]
script = sys.argv[2]
out = sys.argv[3]
with open(lock_path, "w") as f:
    fcntl.flock(f.fileno(), fcntl.LOCK_EX)
    env = os.environ.copy()
    env["POKEDAISY_ANGLE_LOCKED"] = "1"
    sys.exit(subprocess.run(["/bin/sh", script, out], env=env, pass_fds=(f.fileno(),)).returncode)
' "${out}.flock" "$0" "$out"
fi

# Recheck cache after acquiring lock.
if is_ready; then
    exit 0
fi

tmp_dir=$(mktemp -d "${TMPDIR:-/tmp}/pokedaisy-angle.XXXXXX")
stage="${out}.stage.$$"
trap 'rm -rf "$tmp_dir" "$stage"' EXIT

archive="$tmp_dir/angle-iphoneall-universal.tar.gz"
if [ -n "${POKEDAISY_ANGLE_ARCHIVE:-}" ] && [ -f "$POKEDAISY_ANGLE_ARCHIVE" ]; then
    cp "$POKEDAISY_ANGLE_ARCHIVE" "$archive"
else
    echo "Fetching ANGLE (${ANGLE_VERSION}) for iOS..."
    curl --fail --silent --show-error --location --retry 3 "$ANGLE_URL" -o "$archive"
fi

actual_sha256=$(shasum -a 256 "$archive" | awk '{print $1}')
if [ "$actual_sha256" != "$ANGLE_SHA256" ]; then
    echo "ANGLE archive SHA-256 mismatch!" >&2
    echo "  expected: $ANGLE_SHA256" >&2
    echo "  actual:   $actual_sha256" >&2
    exit 1
fi

# Stage beside destination for same-filesystem atomic rename.
rm -rf "$stage"
mkdir -p "$stage"
tar -xzf "$archive" -C "$stage"
printf '%s\n' "$ANGLE_VERSION" > "$stage/.version"

rm -rf "$out"
mv "$stage" "$out"
echo "ANGLE (${ANGLE_VERSION}) ready at $out"
