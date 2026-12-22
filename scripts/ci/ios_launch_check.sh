#!/bin/bash
# Boots a fresh iOS simulator, installs the app ios-app built, launches it and fails if it has exited or left a crash
# report within LAUNCH_WAIT seconds (default 30) (.gitlab-ci.yml's ios-launch). Dec 2026: dev crashed at launch on every iPhone and
# iPad (Compose's CADisableMinimumFrameDurationOnPhone check) and no job opened the app. Then it opens a game, our own
# diagnostic.gba (linux/make_diagnostic.py), and fails unless its picture is on the screen within GAME_WAIT seconds
# (default 60): 1.7.2's betas showed a white screen in every game and nothing here opened one.
#   scripts/ci/ios_launch_check.sh path/to/PokeDaisy.app [device type id, default: the newest Pro iPhone]
# The simulator is headless (no Simulator.app window) and deleted at the end, also on failure. LAUNCH_KIND names it
# (default launch; ios_release.sh's is release), so the two CI jobs never delete each other's.
set -euo pipefail
app="${1:?usage: $0 path/to/PokeDaisy.app [device type]}"
wait_s="${LAUNCH_WAIT:-30}"
game_s="${GAME_WAIT:-60}"
kind="${LAUNCH_KIND:-launch}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
[ -d "$app" ] || { echo "no app at $app"; exit 1; }
bundle="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' "$app/Info.plist")"
exe="$(/usr/libexec/PlistBuddy -c 'Print :CFBundleExecutable' "$app/Info.plist")"

json() { python3 -c "import json,sys; d=json.load(sys.stdin); $1"; }
runtimes="$(xcrun simctl list runtimes -j available)"
# The newest iOS runtime that covers the general devices (Xcode can also carry a runtime made for one device alone,
# such as iOS-27-2-iPhone19-4 for the iPhone Duo): the one with the most device types of its version.
runtime="$(json '
r=[r for r in d["runtimes"] if r["platform"]=="iOS" and r["isAvailable"]]
v=max((tuple(map(int,x["version"].split("."))) for x in r), default=None)
r=[x for x in r if tuple(map(int,x["version"].split(".")))==v]
print(max(r,key=lambda x:len(x.get("supportedDeviceTypes",[])))["identifier"] if r else "")' <<<"$runtimes")"
[ -n "$runtime" ] || { echo "no iOS simulator runtime installed (Xcode > Settings > Components)"; exit 1; }
# The newest Pro iPhone that runtime supports (ProMotion: 120 Hz, where Compose checks CADisableMinimumFrameDurationOnPhone),
# else its newest iPhone. simctl lists them newest first; simctl create refuses a type the runtime doesn't support.
type="${2:-$(json "r=[r for r in d['runtimes'] if r['identifier']=='$runtime'][0]
t=[t for t in r.get('supportedDeviceTypes',[]) if t.get('productFamily')=='iPhone']
p=[x for x in t if x['name'].endswith(' Pro')]
print((p or t)[0]['identifier'] if t else '')" <<<"$runtimes")}"
[ -n "$type" ] || { echo "no iPhone device type for $runtime"; exit 1; }

# A job that was cancelled or timed out can be killed before its cleanup runs and leave its simulator booted: in CI
# (one job of a kind at a time), delete every earlier one's first. Never a local run's, nor anyone else's.
if [ -n "${CI_JOB_ID:-}" ]; then
    for stale in $(xcrun simctl list devices -j | json '
for ds in d["devices"].values():
    for x in ds:
        n = x["name"]
        if n.startswith("pokedaisy-'"$kind"'-") and n.split("-")[2].isdigit(): print(x["udid"])'); do
        echo "deleting a simulator an earlier job left ($stale)"
        xcrun simctl shutdown "$stale" >/dev/null 2>&1 || true; xcrun simctl delete "$stale" >/dev/null 2>&1 || true
    done
fi

name="pokedaisy-$kind-${CI_JOB_ID:-local}-$$"
udid="$(xcrun simctl create "$name" "$type" "$runtime")"
cleanup() { xcrun simctl shutdown "$udid" >/dev/null 2>&1 || true; xcrun simctl delete "$udid" >/dev/null 2>&1 || true; }
trap cleanup EXIT
# A cancel or the job's timeout sends TERM: exit through the EXIT trap so the simulator still goes.
trap 'exit 143' TERM; trap 'exit 130' INT HUP
echo "simulator $name: $type, $runtime ($udid)"

xcrun simctl boot "$udid"
xcrun simctl bootstatus "$udid" -b >/dev/null
xcrun simctl install "$udid" "$app"

reports="$HOME/Library/Logs/DiagnosticReports"
stamp="$(mktemp)"
out="$(mktemp)" # the app's stdout / stderr: a Kotlin / Compose abort prints its reason there, not to the system log
work="$(mktemp -d)" # the test game and the screenshots
trap 'cleanup; rm -rf "$stamp" "$out" "$work"' EXIT
# --terminate-running-process: a clean start; the pid it prints is a process on this Mac (simulator apps are).
pid="$(xcrun simctl launch --terminate-running-process --stdout="$out" --stderr="$out" "$udid" "$bundle" \
    | sed -n 's/.*: \([0-9][0-9]*\)$/\1/p')"
[ -n "$pid" ] || { echo "simctl launch printed no pid"; exit 1; }
echo "launched $bundle (pid $pid), watching it for ${wait_s}s"
# Polled each second: the debug build takes ~13 s to reach Compose's first checks on the simulator (the Info.plist one
# aborted at 13.4 s), so a single look after a short wait missed it.
fail=0
for _ in $(seq "$wait_s"); do
    sleep 1
    kill -0 "$pid" 2>/dev/null || { echo "FAIL: $bundle exited within ${wait_s}s of launch"; fail=1; break; }
done

# The game's picture: one-pixel stripes of grey and olive (0x4A52 / 0x0A52), so a share of the screen is near each of them or,
# scaled, between the two. Nothing of the app's own is olive, and a white or black screen has none. No picture library needed:
# simctl writes a BMP.
shows_game() {
    xcrun simctl io "$udid" screenshot --type=bmp "$work/game.bmp" >/dev/null 2>&1 || return 1
    python3 - "$work/game.bmp" <<'PY'
import struct, sys
b = open(sys.argv[1], "rb").read()
at, (w, h), bits = struct.unpack_from("<I", b, 10)[0], struct.unpack_from("<ii", b, 18), struct.unpack_from("<H", b, 28)[0]
h, n = abs(h), bits // 8
row = (w * n + 3) // 4 * 4
olive = seen = 0
for y in range(0, h, 3):
    for x in range(0, w, 3):
        blue, green, red = b[at + y * row + x * n:][:3]
        seen += 1
        olive += abs(red - green) < 24 and 100 < red < 200 and red - blue > 30
print(f"the game's stripes: {100 * olive / seen:.1f}% of the screen")
sys.exit(olive < seen * 0.05)
PY
}
if [ "$fail" = 0 ]; then
    (cd "$work" && python3 -I "$root/linux/make_diagnostic.py")
    # In the app's own folder, like an imported game.
    roms="$(xcrun simctl get_app_container "$udid" "$bundle" data)/Documents"
    mkdir -p "$roms" && cp "$work/diagnostic.gba" "$roms/"
    pid="$(SIMCTL_CHILD_POKEDAISY_OPEN_GAME="$roms/diagnostic.gba" xcrun simctl launch --terminate-running-process \
        --stdout="$out" --stderr="$out" "$udid" "$bundle" | sed -n 's/.*: \([0-9][0-9]*\)$/\1/p')"
    [ -n "$pid" ] || { echo "simctl launch printed no pid"; exit 1; }
    echo "opened a game (pid $pid), looking for its picture for up to ${game_s}s"
    shown=0
    for _ in $(seq $((game_s / 3))); do
        sleep 3
        kill -0 "$pid" 2>/dev/null || { echo "FAIL: $bundle exited while opening a game"; fail=1; break; }
        if shows_game; then shown=1; break; fi
    done
    if [ "$fail" = 0 ] && [ "$shown" = 0 ]; then
        echo "FAIL: a game was opened and its picture never showed"
        fail=1; no_picture=1
        [ -n "${CI_PROJECT_DIR:-}" ] && mkdir -p "$CI_PROJECT_DIR/ios-launch" \
            && xcrun simctl io "$udid" screenshot "$CI_PROJECT_DIR/ios-launch/game.png" >/dev/null 2>&1 || true
    fi
fi
# Only this simulator's (the report names its device folder): another job's app could crash on this Mac meanwhile.
# The report lands a few seconds after the crash (6 s here), so give it up to 30.
find_crashes() {
    find "$reports" -maxdepth 1 -newer "$stamp" \( -name "$exe-*.ips" -o -name "$exe-*.crash" \) \
        -exec grep -l "$udid" {} + 2>/dev/null || true
}
crashes="$(find_crashes)"
if [ "$fail" = 1 ] && [ -z "${no_picture:-}" ] && [ -z "$crashes" ]; then
    for _ in $(seq 30); do sleep 1; crashes="$(find_crashes)"; [ -n "$crashes" ] && break; done
fi
if [ -n "$crashes" ]; then
    echo "FAIL: crash report(s):"
    while IFS= read -r f; do
        echo "--- $f"
        # The exception and the crashing thread's frames (a Kotlin abort names the function that threw).
        python3 - "$f" <<'PY' || head -c 6000 "$f"
import json, sys
d = json.loads(open(sys.argv[1]).read().split("\n", 1)[1])
print("exception:", d.get("exception"), "|", d.get("termination", {}).get("indicator"))
images = d.get("usedImages", [])
for t in d.get("threads", []):
    if t.get("triggered"):
        for fr in t.get("frames", [])[:30]:
            name = images[fr["imageIndex"]].get("name", "?") if fr.get("imageIndex", -1) < len(images) else "?"
            print("  ", name, fr.get("symbol", hex(fr.get("imageOffset", 0))))
PY
        [ -n "${CI_PROJECT_DIR:-}" ] && mkdir -p "$CI_PROJECT_DIR/ios-launch" && cp "$f" "$CI_PROJECT_DIR/ios-launch/"
    done <<<"$crashes"
    fail=1
fi
if [ "$fail" = 1 ]; then
    echo "--- the app's output (last 60 lines)"; tail -60 "$out" 2>/dev/null || true
    [ -n "${CI_PROJECT_DIR:-}" ] && mkdir -p "$CI_PROJECT_DIR/ios-launch" && cp "$out" "$CI_PROJECT_DIR/ios-launch/app-output.txt"
    echo "--- its system log"
    xcrun simctl spawn "$udid" log show --last 2m --style compact --predicate "process == \"$exe\"" 2>/dev/null | tail -60 || true
    exit 1
fi
echo "OK: $bundle still running after ${wait_s}s, a game's picture on the screen, no crash report"
