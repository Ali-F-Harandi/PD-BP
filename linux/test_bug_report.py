#!/usr/bin/env python3
"""The desktop host's crash note and SEND A BUG REPORT, headless (docs/plans/desktop-bug-reports.md):

1. POCKET_TEST_CRASH=1: the host crashes on purpose after start-up; its session's crash.txt has the signal and a stack.
2. POCKET_TEST_BUG_SEND=1: the next start sends a report (a crash's: the last session crashed) to a stand-in for the
   endpoint on this machine (POCKET_BUG_URL), which checks what website/functions/bug-reports.js checks: a zip body,
   X-PokeDaisy-Meta as base64url JSON with v 1, platform linux, kind crash; the zip holds report.txt and both sessions'
   logs with the crash note, the home folder hidden.

    python3 linux/test_bug_report.py path/to/pokedaisy-linux
Exits 77 (CTest's skip) without curl.
"""
import base64
import http.server
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import threading
import zipfile

if len(sys.argv) < 2:
    sys.exit(__doc__)
if not shutil.which("curl"):
    print("no curl: skipped")
    sys.exit(77)
# x86_64 under Rosetta (the owner's Mac runner, .gitlab-ci.yml) never returns from the deliberate crash: the host
# hangs until the timeout. Native x86_64 and arm64 crash and note it in under 2 s.
if os.environ.get("PD_SKIP_ROSETTA_CRASH"):
    print(f"skipped: the deliberate crash ({os.environ['PD_SKIP_ROSETTA_CRASH']})")
    sys.exit(77)
host = os.path.abspath(sys.argv[1])

received = {}


class Endpoint(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", "0")))
        meta = self.headers.get("X-PokeDaisy-Meta", "")
        received["body"] = body
        received["meta"] = json.loads(base64.urlsafe_b64decode(meta + "=" * (-len(meta) % 4)))
        received["type"] = self.headers.get("Content-Type")
        self.send_response(201)
        self.send_header("Content-Type", "application/json")
        self.end_headers()
        self.wfile.write(b'{"code":"PD-TEST23"}')

    def log_message(self, *args):
        pass


def run(env_extra, data):
    env = dict(os.environ, SDL_VIDEODRIVER="dummy", SDL_AUDIODRIVER="dummy", **env_extra)
    return subprocess.run([host, "--data", data], env=env, capture_output=True, text=True, timeout=60)


with tempfile.TemporaryDirectory() as tmp:
    # DATA under the home folder, as on a Steam Deck: every path in the logs then starts with it, and the report hides it.
    home = os.path.join(tmp, "home-of-tester")
    data = os.path.join(home, "PokeDaisy")
    os.makedirs(home)
    # 1. The crash.
    r = run({"POCKET_TEST_CRASH": "1", "HOME": home}, data)
    assert r.returncode != 0, f"didn't crash: {r.returncode}"
    logs = os.path.join(data, "logs")
    sessions = sorted(os.listdir(logs))
    crash = os.path.join(logs, sessions[-1], "crash.txt")
    assert os.path.isfile(crash), f"no crash note: {os.listdir(os.path.join(logs, sessions[-1]))}"
    note = open(crash, errors="replace").read()
    assert "crashed" in note and "SIGSEGV" in note and "== stack" in note, note
    # The place and the code's mappings come before the stack: a walk that faults in its turn ends the note there.
    assert -1 < note.find("pc: ") < note.find("== code mappings") < note.find("== stack"), note
    log = open(os.path.join(logs, sessions[-1], "app.log"), errors="replace").read()
    assert "POCKET_TEST_CRASH" in log and "started" in log, log
    # A call through a null pointer leaves no stack to walk: the note names the caller itself (Linux only: crash_place).
    if sys.platform.startswith("linux"):
        other = os.path.join(tmp, "null-call")
        r = run({"POCKET_TEST_CRASH": "2", "HOME": home}, other)
        assert r.returncode != 0, f"didn't crash: {r.returncode}"
        only = os.path.join(other, "logs", os.listdir(os.path.join(other, "logs"))[0], "crash.txt")
        said = open(only, errors="replace").read()
        assert "pc: 0x0" in said and re.search(r"called from: \S*pokedaisy-linux\S*\((\w+)?\+0x", said), said
    print("crash note: ok")

    # 2. The report, a second later (sessions are named by the second).
    import time
    time.sleep(1.1)
    server = http.server.HTTPServer(("127.0.0.1", 0), Endpoint)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{server.server_address[1]}/api/bug-reports/v1"
    r = run({"POCKET_TEST_BUG_SEND": "1", "POCKET_BUG_URL": url, "HOME": home,
             "POCKET_TEST_BUG_NOTE": "  The bag\nclosed the game  "}, data)
    server.shutdown()
    assert r.returncode == 0 and "PD-TEST23" in r.stdout, (r.returncode, r.stdout, r.stderr[-2000:])
    assert received.get("type") == "application/zip", received.get("type")
    meta = received["meta"]
    assert meta["v"] == 1 and meta["platform"] == ("macos" if sys.platform == "darwin" else "linux") and meta["kind"] == "crash", meta
    body = received["body"]
    assert body[:4] == b"PK\x03\x04" and len(body) < 2 * 1024 * 1024, len(body)
    z = zipfile.ZipFile(io.BytesIO(body))
    assert z.testzip() is None
    names = z.namelist()
    assert "report.txt" in names, names
    assert any(n.endswith("/crash.txt") for n in names), names
    assert sum(n.endswith("/app.log") for n in names) >= 2, names
    report = z.read("report.txt").decode()
    assert "what: crash" in report and "== Device" in report and "== Settings" in report, report
    # The player's words come first, on one line (as the app's report.txt has them).
    assert "what: crash\n\n== The player's words\nThe bag closed the game\n\n== Device" in report, report[:400]
    everything = b"".join(z.read(n) for n in names)
    assert home.encode() not in everything, "the home folder's path is in the report"
    assert os.path.isfile(os.path.join(logs, "reports.txt")) and "PD-TEST23" in open(os.path.join(logs, "reports.txt")).read()
    print("bug report: ok,", len(body), "bytes,", len(names), "files")

    # 3. CRASH REPORTS: a game list that opens after a crash asks (nothing goes out by itself), sends at once on ALWAYS,
    # and says nothing on OFF; each crash once.
    os.makedirs(os.path.join(data, "roms"), exist_ok=True)
    with open(os.path.join(data, "roms", "Emberpup (USA).gba"), "wb") as f:
        f.write(bytes(4096))
    server = http.server.HTTPServer(("127.0.0.1", 0), Endpoint)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{server.server_address[1]}/api/bug-reports/v1"
    for setting, sent in ((0, False), (1, True), (2, False)):
        time.sleep(1.1)
        assert run({"POCKET_TEST_CRASH": "1", "HOME": home}, data).returncode != 0
        with open(os.path.join(data, "library.txt"), "w") as f:
            f.write(f"setup=1\ncrash_reports={setting}\n")
        for again in (False, True):
            time.sleep(1.1)
            received.clear()
            env = dict(os.environ, SDL_VIDEODRIVER="dummy", SDL_AUDIODRIVER="dummy", HOME=home, POCKET_BUG_URL=url,
                       POCKET_NO_SETUP="1", POCKET_NO_SEASONAL="1")
            if setting == 0 and not again:
                env["POCKET_KEYS"] = "60:b:2"  # NOT NOW
            subprocess.run([host, "--data", data, "--frames", "150"], env=env, capture_output=True, timeout=60)
            assert bool(received) == (sent and not again), (setting, again, received.get("meta"))
            if received:
                assert received["meta"]["kind"] == "crash"
    server.shutdown()
    print("crash reports setting: ok")
