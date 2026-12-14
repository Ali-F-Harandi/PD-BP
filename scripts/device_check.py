#!/usr/bin/env python3
"""The release's device check on a real Android device: a reachable one over adb, else one rented from Google
Cloud's Developer Device Platform (DDP: real phones and tablets in Google's data centres, reached over adb).

    python3 scripts/device_check.py smoke --apk app.apk            the check (DDP when no device is reachable)
    python3 scripts/device_check.py smoke --apk app.apk --remote   DDP even with a device plugged in
    python3 scripts/device_check.py smoke --apk app.apk --serial X on that device (only after you said so)
    python3 scripts/device_check.py devices                        what adb reaches, and the DDP session if any
    python3 scripts/device_check.py ddp-list [--filter F]          DDP's devices that can stream
    python3 scripts/device_check.py reserve [--model M --version V] rent one and leave it up (prints its serial)
    python3 scripts/device_check.py release                        end the rented session (stops the billing)

`smoke` installs the APK, opens the library, then plays our own diagnostic Game Boy ROM (linux/make_diagnostic.py:
no game code or art, so it may go on someone else's device) through LaunchActivity, reads the `fps=` lines and looks
for crashes / ANRs, turns the screen round a few times (the Samsung rotation crash's kind), screenshots each step and
writes a report under build/device-check/. A rented session is always ended, even on a failure or Ctrl-C, unless
--keep. A device of your own is never uninstalled, and never picked without --serial: a plugged-in Thor gets a
message, not an install (CLAUDE.md's device rules: ask first, the game suspended).

DDP setup, once (docs/RELEASING.md's "Without a device"): a Google Cloud project with billing, its three APIs on,
`gcloud auth application-default login`, and Google's adb forwarder from github.com/google/skills. Settings come from
the environment (DDP_PROJECT, DDP_FORWARDER, DDP_MODEL, DDP_VERSION), else ~/.config/pokedaisy/ddp.env (PROJECT=,
FORWARDER=, MODEL=, VERSION= lines), else `gcloud config get-value project`. Nothing secret is stored here: the
token is your own gcloud login's, asked for on each call. Python 3 standard library only.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import signal
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = "com.pokedaisy.app"
API = "https://devicestreaming.googleapis.com/v1"
STATE = Path.home() / ".cache/pokedaisy/ddp/session.json"
CONFIG = Path.home() / ".config/pokedaisy/ddp.env"
SKILLS = Path.home() / ".cache/pokedaisy/google-skills"
DEFAULT_FORWARDER = SKILLS / "skills/cloud/developer-device-platform-basics/scripts/demo_adb_forwarder.py"
# Tried in order when DDP_MODEL isn't set (catalog modelCode, Android API level): a Samsung tablet first (held
# sideways like a handheld, and Samsung's Android is where our worst device-only crashes were), then Google's.
# The catalog changes: `ddp-list` shows what's there today.
FALLBACK_MODELS = [("gts8uwifi", "33"), ("gts10pwifi", "36"), ("tangorpro", "36"), ("frankel", "36")]
FPS = re.compile(r"fps=([\d.]+).*?late=(-?\d+)")


class Fail(Exception):
    pass


def say(msg: str) -> None:
    print(msg, flush=True)


# --- settings --------------------------------------------------------------------------------------------------

def settings() -> dict:
    out = {}
    if CONFIG.exists():
        for line in CONFIG.read_text().splitlines():
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                out[k.strip().upper()] = os.path.expanduser(v.strip().strip('"').strip("'"))
    for k in ("PROJECT", "FORWARDER", "MODEL", "VERSION"):
        if os.environ.get("DDP_" + k):
            out[k] = os.path.expanduser(os.environ["DDP_" + k])
    if not out.get("PROJECT"):
        r = subprocess.run(["gcloud", "config", "get-value", "project"], capture_output=True, text=True)
        p = r.stdout.strip()
        if p and p != "(unset)":
            out["PROJECT"] = p
    out.setdefault("FORWARDER", str(DEFAULT_FORWARDER))
    return out


# --- adb ---------------------------------------------------------------------------------------------------------

def adb(serial: str | None, *args: str, check: bool = True, timeout: float = 120) -> str:
    cmd = ["adb"] + (["-s", serial] if serial else []) + list(args)
    r = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
    if check and r.returncode != 0:
        raise Fail(f"{' '.join(cmd)} failed: {(r.stderr or r.stdout).strip()}")
    return r.stdout


def adb_devices() -> list[tuple[str, str]]:
    rows = []
    for line in adb(None, "devices").splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2:
            rows.append((parts[0], parts[1]))
    return rows


def own_devices() -> list[tuple[str, str]]:
    """Devices that are the user's own: not an emulator and not a DDP tunnel (localhost:PORT)."""
    return [(s, st) for s, st in adb_devices() if not s.startswith("emulator-") and not s.startswith("localhost:")
            and not s.startswith("127.0.0.1:")]


def is_rented(serial: str) -> bool:
    return serial.startswith("localhost:") or serial.startswith("127.0.0.1:")


def shell(serial: str, cmd: str, check: bool = False, timeout: float = 60) -> str:
    return adb(serial, "shell", cmd, check=check, timeout=timeout)


def screencap(serial: str, out: Path) -> bool:
    r = subprocess.run(["adb", "-s", serial, "exec-out", "screencap", "-p"], capture_output=True, timeout=60)
    # A device with two displays (a Pixel Fold) prints a warning about them before the PNG, on the same stream.
    start = r.stdout.find(b"\x89PNG") if r.returncode == 0 else -1
    if start >= 0:
        out.write_bytes(r.stdout[start:])
        return True
    print(f"screenshot {out.name}: none ({r.stdout[:120]!r})")
    return False


# --- DDP's REST API -------------------------------------------------------------------------------------------------

def token() -> str:
    r = subprocess.run(["gcloud", "auth", "application-default", "print-access-token"], capture_output=True, text=True)
    if r.returncode != 0 or not r.stdout.strip():
        raise Fail("No gcloud application-default login: run `gcloud auth application-default login` "
                   "(docs/RELEASING.md's \"Without a device\").")
    return r.stdout.strip()


def call(method: str, url: str, project: str, body: dict | None = None) -> dict:
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method, headers={
        "Authorization": "Bearer " + token(),
        "Content-Type": "application/json",
        "x-goog-user-project": project,
    })
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            text = r.read().decode()
    except urllib.error.HTTPError as e:
        raise Fail(f"DDP {method} {url}: HTTP {e.code} {e.read().decode(errors='replace')[:800]}")
    return json.loads(text) if text.strip() else {}


def save_state(state: dict) -> None:
    STATE.parent.mkdir(parents=True, exist_ok=True)
    STATE.write_text(json.dumps(state, indent=2))


def load_state() -> dict | None:
    try:
        return json.loads(STATE.read_text())
    except (OSError, ValueError):
        return None


def forwarder_python(fwd: Path) -> str:
    for venv in (fwd.parent / ".venv", fwd.parent.parent / ".venv"):
        if (venv / "bin/python").exists():
            return str(venv / "bin/python")
    return sys.executable


def reserve(cfg: dict, model: str | None, version: str | None, minutes: int, wait: int) -> dict:
    project = cfg.get("PROJECT")
    if not project:
        raise Fail("No Google Cloud project: set DDP_PROJECT or PROJECT= in ~/.config/pokedaisy/ddp.env.")
    fwd = Path(cfg["FORWARDER"])
    if not fwd.exists():
        raise Fail(f"Google's adb forwarder isn't at {fwd}. Once:\n"
                   f"  git clone --depth 1 https://github.com/google/skills {SKILLS}\n"
                   f"  cd {DEFAULT_FORWARDER.parent} && python3 -m venv .venv && .venv/bin/pip install -r requirements.txt\n"
                   "(or point DDP_FORWARDER at your copy).")
    old = load_state()
    if old:
        raise Fail(f"A DDP session is already up ({old['name']}, {old.get('serial')}): `release` it first, or use "
                   "it with --serial.")
    model = model or cfg.get("MODEL")
    version = version or cfg.get("VERSION")
    tries = [(model, version or "36")] if model else FALLBACK_MODELS
    last = ""
    for m, v in tries:
        say(f"DDP: asking for {m} (Android API {v}) in project {project} for {minutes} min...")
        body = {"androidDevice": {"androidModelId": m, "androidVersionId": v},
                "clientInfo": {"client": "pokedaisy-device-check"},
                "ttl": f"{minutes * 60}s"}
        session = call("POST", f"{API}/projects/{project}/deviceSessions", project, body)
        name = session.get("name")
        if not name:
            raise Fail(f"DDP gave no session name: {session}")
        save_state({"name": name, "project": project, "model": m, "version": v, "started": time.time()})
        deadline = time.time() + wait
        state = session.get("state", "")
        while state != "ACTIVE" and time.time() < deadline:
            if state in ("UNAVAILABLE", "ERROR", "EXPIRED", "FINISHED"):
                break
            time.sleep(5)
            session = call("GET", f"{API}/{name}", project)
            state = session.get("state", "")
        if state == "ACTIVE":
            try:
                return start_forwarder(cfg, name, project, m, v, minutes)
            except BaseException:
                end_session(quiet=True)  # never leave a billed session behind
                raise
        hist = session.get("stateHistories") or [{}]
        last = f"{m}: {state or 'no state'} {hist[-1].get('stateMessage', '')}".strip()
        say(f"DDP: {m} didn't start ({state or 'timed out'}), ending that request.")
        end_session(quiet=True)
    raise Fail(f"No DDP device started. Last answer: {last}")


def start_forwarder(cfg: dict, name: str, project: str, model: str, version: str, minutes: int) -> dict:
    fwd = Path(cfg["FORWARDER"])
    log = STATE.parent / "forwarder.log"
    with open(log, "w") as f:
        proc = subprocess.Popen([forwarder_python(fwd), str(fwd), "--device_session", name, "--ttl", str(minutes * 60),
                                 "--logtostderr"],  # absl's log, where its "listening on localhost:PORT" line is
                                stdout=f, stderr=subprocess.STDOUT, cwd=str(fwd.parent), start_new_session=True)
    state = {"name": name, "project": project, "model": model, "version": version, "pid": proc.pid,
             "started": time.time(), "minutes": minutes}
    save_state(state)
    port = None
    deadline = time.time() + 120
    while time.time() < deadline:
        text = log.read_text(errors="replace")
        m = re.search(r"listening on (?:localhost|127\.0\.0\.1):(\d+)", text)
        if m:
            port = m.group(1)
            break
        if proc.poll() is not None:
            raise Fail("Google's adb forwarder stopped:\n" + text[-1500:])
        time.sleep(1)
    if not port:
        raise Fail("Google's adb forwarder never said its port:\n" + log.read_text(errors="replace")[-1500:])
    serial = f"localhost:{port}"
    state["serial"] = serial
    save_state(state)
    # The forwarder runs `adb connect` itself. Never a second one: it answers on the newest local connection, and a
    # second `adb connect` opens one that closes at once, so the forwarder wrote to a closed socket and died.
    deadline = time.time() + 60
    while (serial, "device") not in adb_devices():
        if proc.poll() is not None or time.time() > deadline:
            raise Fail("adb never saw the DDP device. " + forwarder_tail())
        time.sleep(1)
    for _ in range(60):
        if shell(serial, "getprop sys.boot_completed").strip() == "1":
            break
        if proc.poll() is not None:
            raise Fail(forwarder_tail())
        time.sleep(2)
    say(f"DDP: {model} up as {serial} ({name}).")
    return state


def forwarder_tail() -> str:
    """Whether Google's adb forwarder is still up, and its log's last lines when it isn't."""
    state = load_state() or {}
    pid = state.get("pid")
    try:
        if pid:
            os.kill(pid, 0)
            return "Google's adb forwarder is still running."
    except ProcessLookupError:
        pass
    log = STATE.parent / "forwarder.log"
    tail = log.read_text(errors="replace")[-1200:] if log.exists() else "(no log)"
    return f"Google's adb forwarder stopped ({log}):\n{tail}"


def end_session(quiet: bool = False) -> None:
    state = load_state()
    if not state:
        if not quiet:
            say("No DDP session is up.")
        return
    try:
        call("POST", f"{API}/{state['name']}:cancel", state["project"], {})
        say(f"DDP: ended {state['name']}.")
    except Fail as e:
        say(f"DDP: couldn't end {state['name']} ({e}); check the Cloud console, it bills until it expires.")
    if state.get("serial"):
        adb(None, "disconnect", state["serial"], check=False)
    if state.get("pid"):
        try:
            os.killpg(state["pid"], signal.SIGTERM)
        except (ProcessLookupError, PermissionError):
            pass
    STATE.unlink(missing_ok=True)


# --- the check -------------------------------------------------------------------------------------------------------

def diagnostic_rom(work: Path) -> Path:
    subprocess.run([sys.executable, "-I", str(ROOT / "linux/make_diagnostic.py")], cwd=work, check=True,
                   capture_output=True)
    rom = work / "diagnostic.gb"
    if not rom.exists():
        raise Fail("linux/make_diagnostic.py wrote no diagnostic.gb")
    return rom


def install(serial: str, apk: Path) -> None:
    say(f"Installing {apk.name}...")
    r = subprocess.run(["adb", "-s", serial, "install", "-r", "-g", str(apk)], capture_output=True, text=True,
                       timeout=600)
    out = (r.stdout + r.stderr).strip()
    if r.returncode == 0 and "Success" in out:
        return
    if is_rented(serial) and ("INSTALL_FAILED_UPDATE_INCOMPATIBLE" in out or "signatures do not match" in out):
        # A rented device is wiped after the session: another key's copy can go. Never on the user's own devices.
        adb(serial, "uninstall", PKG, check=False)
        r = subprocess.run(["adb", "-s", serial, "install", "-g", str(apk)], capture_output=True, text=True,
                           timeout=600)
        out = (r.stdout + r.stderr).strip()
        if r.returncode == 0 and "Success" in out:
            return
    raise Fail(f"Install failed: {out}")


def resumed(serial: str) -> str:
    text = shell(serial, "dumpsys activity activities")
    for line in text.splitlines():
        if "ResumedActivity" in line:
            return line.strip()
    return ""


def crashes(log: str) -> list[str]:
    """Our app's crashes only (a rented device runs other apps too): a Java one's FATAL EXCEPTION is followed by
    "Process: <pkg>", a native one's "Fatal signal" line names the process, an ANR names the package."""
    lines = log.splitlines()
    out = []
    for i, l in enumerate(lines):
        if "FATAL EXCEPTION" in l and any(f"Process: {PKG}" in n for n in lines[i + 1:i + 3]):
            out.append(l)
        elif ("Fatal signal" in l or "Abort message" in l) and PKG in l:
            out.append(l)
        elif f"ANR in {PKG}" in l:
            out.append(l)
    return out


def activity(line: str) -> str:
    m = re.search(r"[^\s{}]+/[^\s{}]+", line)
    return m.group(0) if m else "-"


def smoke(args, cfg: dict) -> int:
    apk = Path(args.apk).expanduser().resolve()
    if not apk.exists():
        raise Fail(f"No APK at {apk}")
    serial = args.serial
    rented = False
    if not serial:
        mine = [s for s, st in own_devices() if st == "device"]
        if mine and not args.remote:
            say("A device of your own is reachable: " + ", ".join(mine) + ".\n"
                "The check only installs on your devices when you say so: check no game is open there, then pass "
                "--serial <it>. Or pass --remote to use a DDP device instead.")
            return 3
        state = load_state()
        if state and state.get("serial") and not args.new:
            serial = state["serial"]
            say(f"Using the DDP session already up: {serial}.")
        else:
            try:
                reserve(cfg, args.model, args.version, args.minutes, args.wait)
            except BaseException:
                end_session(quiet=True)  # a request still waiting would bill once it starts
                raise
            serial = load_state()["serial"]
            rented = True
    stamp = time.strftime("%Y%m%d-%H%M%S")
    out = Path(args.out) if args.out else ROOT / "build/device-check" / f"{stamp}-{re.sub(r'[^A-Za-z0-9]+', '_', serial)}"
    out.mkdir(parents=True, exist_ok=True)
    report: list[str] = []
    failed: list[str] = []

    def note(line: str) -> None:
        report.append(line)
        say(line)

    try:
        model = shell(serial, "getprop ro.product.model").strip()
        release = shell(serial, "getprop ro.build.version.release").strip()
        sdk = shell(serial, "getprop ro.build.version.sdk").strip()
        abi = shell(serial, "getprop ro.product.cpu.abi").strip()
        size = shell(serial, "wm size").strip().replace("\n", "; ")
        note(f"device: {model} (Android {release}, API {sdk}, {abi}) {size} via {serial}")
        note(f"apk: {apk}")
        install(serial, apk)

        rot_before = (shell(serial, "settings get system accelerometer_rotation").strip(),
                      shell(serial, "settings get system user_rotation").strip())
        shell(serial, "logcat -c")
        shell(serial, f"am start -W -n {PKG}/.LibraryActivity", timeout=90)
        time.sleep(6)
        screencap(serial, out / "1-library.png")
        if PKG not in resumed(serial):
            failed.append("the library didn't come up")

        with tempfile.TemporaryDirectory() as work:
            rom = Path(args.rom).expanduser() if args.rom else diagnostic_rom(Path(work))
            dest = f"/sdcard/Android/data/{PKG}/files/roms/{rom.name}"
            shell(serial, f"mkdir -p /sdcard/Android/data/{PKG}/files/roms")
            if subprocess.run(["adb", "-s", serial, "push", str(rom), dest], capture_output=True).returncode != 0:
                dest = f"/sdcard/Download/{rom.name}"
                adb(serial, "push", str(rom), dest)
        note(f"rom: {rom.name} -> {dest}")
        shell(serial, "logcat -c")
        shell(serial, f"am start -n {PKG}/.LaunchActivity --es rom '{dest}'")
        time.sleep(args.seconds)
        top = resumed(serial)
        screencap(serial, out / "2-game.png")
        log = shell(serial, "logcat -d", timeout=120)
        (out / "logcat-game.txt").write_text(log)
        if "PokeDaisyActivity" not in top:
            failed.append(f"the game isn't in front ({top or 'nothing resumed'})")
        fps = [(float(m.group(1)), int(m.group(2))) for m in FPS.finditer(log)]
        if fps:
            vals = [f for f, _ in fps[1:]] or [fps[0][0]]  # the first window includes the start
            note(f"fps: {len(fps)} lines, min {min(vals):.1f}, avg {sum(vals) / len(vals):.1f}, "
                 f"late {sum(l for _, l in fps if l > 0)}")
            if min(vals) < args.min_fps:
                failed.append(f"fps fell to {min(vals):.1f} (under {args.min_fps})")
        else:
            failed.append("no fps= line: the game never ran a frame window")
        bad = crashes(log)
        if bad:
            failed.append(f"{len(bad)} crash lines while playing (logcat-game.txt)")
            for l in bad[:5]:
                note("  " + l)

        if args.rotate:
            shell(serial, "logcat -c")
            shell(serial, "settings put system accelerometer_rotation 0")
            for i in range(args.rotate):
                shell(serial, f"settings put system user_rotation {(1, 0, 3, 2)[i % 4]}")
                time.sleep(1.2)
            shell(serial, "settings put system user_rotation 1")
            time.sleep(3)
            screencap(serial, out / "3-rotated.png")
            log = shell(serial, "logcat -d", timeout=120)
            (out / "logcat-rotate.txt").write_text(log)
            bad = crashes(log)
            top = resumed(serial)
            note(f"rotate: {args.rotate} turns, {len(bad)} crash lines, in front: {activity(top)}")
            if bad:
                failed.append(f"{len(bad)} crash lines while rotating (logcat-rotate.txt)")
            if "PokeDaisyActivity" not in top:
                failed.append("the game left the screen while rotating")
            if not is_rented(serial):
                acc, user = rot_before
                if acc not in ("", "null"):
                    shell(serial, f"settings put system accelerometer_rotation {acc}")
                if user not in ("", "null"):
                    shell(serial, f"settings put system user_rotation {user}")
        if not is_rented(serial):
            shell(serial, "input keyevent HOME")  # the game writes its resume state and stops
    except Fail as e:
        failed.append(str(e))
        if is_rented(serial):
            note(forwarder_tail())
    finally:
        verdict = "PASS" if not failed else "FAIL: " + "; ".join(failed)
        report.append(verdict)
        (out / "report.txt").write_text("\n".join(report) + "\n")
        say(verdict)
        say(f"report and screenshots: {out}")
        if rented and not args.keep:
            end_session()
        elif rented:
            say(f"DDP session left up as {serial}: `python3 scripts/device_check.py release` ends it.")
    return 0 if not failed else 1


# --- commands ----------------------------------------------------------------------------------------------------------

def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)

    s = sub.add_parser("smoke", help="install and run the check")
    s.add_argument("--apk", required=True, help="the APK to check (benchmark or release build)")
    s.add_argument("--serial", help="a device of your own to use (only after checking no game is open on it)")
    s.add_argument("--remote", action="store_true", help="use DDP even with a device of your own reachable")
    s.add_argument("--new", action="store_true", help="rent a new DDP device even if a session is up")
    s.add_argument("--keep", action="store_true", help="leave the rented session up afterwards")
    s.add_argument("--rom", help="another ROM to play (it goes onto the device: on DDP, Google's)")
    s.add_argument("--seconds", type=int, default=25, help="how long the game runs before the read (25)")
    s.add_argument("--rotate", type=int, default=8, help="screen turns after the game (8; 0 = none)")
    s.add_argument("--min-fps", type=float, default=55.0, help="the lowest fps window that passes (55)")
    s.add_argument("--out", help="where the report and screenshots go (build/device-check/<time>-<serial>)")
    for x in (s, sub.add_parser("reserve", help="rent a DDP device and leave it up")):
        x.add_argument("--model", help="DDP modelCode (ddp-list's MODEL_CODE), e.g. gts10pwifi")
        x.add_argument("--version", help="Android API level, e.g. 36")
        x.add_argument("--minutes", type=int, default=20, help="session length before it expires (20)")
        x.add_argument("--wait", type=int, default=300, help="seconds to wait for the device (300)")
    sub.add_parser("release", help="end the rented DDP session")
    sub.add_parser("devices", help="what adb reaches, and the DDP session if any")
    l = sub.add_parser("ddp-list", help="DDP's devices that can stream")
    l.add_argument("--filter", default="platform=ANDROID AND supportedProducts:deviceStreaming",
                   help="gcloud's --filter")
    args = p.parse_args()
    cfg = settings()

    try:
        if args.cmd == "smoke":
            return smoke(args, cfg)
        if args.cmd == "reserve":
            state = reserve(cfg, args.model, args.version, args.minutes, args.wait)
            say(state["serial"])
            return 0
        if args.cmd == "release":
            end_session()
            return 0
        if args.cmd == "devices":
            for s_, st in adb_devices():
                kind = "DDP" if is_rented(s_) else "emulator" if s_.startswith("emulator-") else "your device"
                say(f"{s_}\t{st}\t{kind}")
            state = load_state()
            say(f"DDP session: {state['name']} ({state.get('model')}, {state.get('serial')})" if state
                else "DDP session: none")
            return 0
        if args.cmd == "ddp-list":
            cmd = ["gcloud", "beta", "device-run", "devices", "list", f"--filter={args.filter}"]
            if cfg.get("PROJECT"):
                cmd.append(f"--project={cfg['PROJECT']}")
            return subprocess.run(cmd).returncode
    except Fail as e:
        say(f"error: {e}")
        return 2
    except KeyboardInterrupt:
        return 130
    return 0


if __name__ == "__main__":
    sys.exit(main())
