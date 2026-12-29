#!/usr/bin/env python3
"""SETTINGS > SCREENSCRAPER on the desktop host, headless, over a stand-in for the API on this machine (POCKET_SS_URL):

1. a wrong password: nothing is kept, nothing is asked for.
2. the right one: the login in a file only this user can read, a game's facts and its box in DATA/media, a game the API
   doesn't know noted as such, one request at a time.
3. the next start asks for nothing again.
The password is never in the log or on a command line.

    python3 linux/test_screenscraper.py path/to/pokedaisy-linux
Exits 77 (CTest's skip) without curl, or for a build without the developer login.
"""
import http.server
import json
import os
import shutil
import stat
import struct
import subprocess
import sys
import tempfile
import threading
import time
import urllib.parse
import zlib

if len(sys.argv) < 2:
    sys.exit(__doc__)
if not shutil.which("curl"):
    print("no curl: skipped")
    sys.exit(77)
host = os.path.abspath(sys.argv[1])
PASSWORD = "S3cret&pup"
asked, busy, overlaps, listed = [], threading.Lock(), [], []


def png():
    rows = b"".join(b"\0" + b"\x30\x60\xd0" * 8 for _ in range(12))
    chunk = lambda kind, data: struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 8, 12, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


class Api(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        if not busy.acquire(blocking=False):
            overlaps.append(self.path.split("?")[0])
            busy.acquire()
        try:
            url = urllib.parse.urlparse(self.path)
            q = {k: v[0] for k, v in urllib.parse.parse_qs(url.query).items()}
            what = url.path.rsplit("/", 1)[-1]
            asked.append((what, q))
            listed.append(subprocess.run(["ps", "axww", "-o", "command"], capture_output=True, text=True, errors="replace").stdout)
            time.sleep(0.05)
            if q.get("sspassword") != PASSWORD:
                return self.answer(403, b"Erreur de login : V\xc3\xa9rifier vos identifiants !", "text/plain")
            if what == "ssuserInfos.php":
                return self.json({"ssuser": {"id": "pup", "requeststoday": "1", "maxrequestsperday": "20000"}})
            if what == "media.php":
                return self.answer(200, png(), "image/png")
            if what == "jeuInfos.php" and q.get("romnom", "").startswith("Emberpup"):
                box = f"http://127.0.0.1:{self.server.server_port}/media.php?ssid=pup&sspassword={urllib.parse.quote(PASSWORD)}&media=box-2D(us)"
                return self.json({"jeu": {"id": "7", "noms": [{"region": "us", "text": "Emberpup"}], "dates": [{"region": "us", "text": "2005-05-01"}],
                                          "synopsis": [{"langue": "en", "text": "A pup and its day."}],
                                          "medias": [{"type": "box-2D", "region": "us", "url": box}]}})
            if what == "jeuRecherche.php":
                return self.json({"jeux": [{}]})
            self.answer(404, b"Erreur : Rom/Iso/Dossier non trouv\xc3\xa9e !", "text/plain")
        finally:
            busy.release()

    def json(self, response):
        self.answer(200, json.dumps({"header": {"success": "true"}, "response": response}).encode(), "application/json")

    def answer(self, code, body, kind):
        self.send_response(code)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Api)
threading.Thread(target=server.serve_forever, daemon=True).start()

with tempfile.TemporaryDirectory() as tmp:
    data = os.path.join(tmp, "data")
    roms = os.path.join(data, "roms")
    os.makedirs(roms)
    open(os.path.join(data, "library.txt"), "w").write("setup=1\n")
    open(os.path.join(data, "host.ini"), "w").write("web=0\n")
    for name in ("Emberpup (USA).gba", "Nobody Knows Me.gba"):
        with open(os.path.join(roms, name), "wb") as f:
            f.write(name.encode() + bytes(4096))
    login = os.path.join(data, "screenscraper.txt")

    def run(password, frames=240):
        env = dict(os.environ, SDL_VIDEODRIVER="dummy", SDL_AUDIODRIVER="dummy", SDL_RENDER_DRIVER="software", HOME=tmp,
                   POCKET_NO_SETUP="1", POCKET_NO_SEASONAL="1", POCKET_SS_URL=f"http://127.0.0.1:{server.server_port}/", POCKET_WINDOW="1280x960")
        if password is not None:
            # SETTINGS (Y), L steps its group tabs backwards: APP, ONLINE, LIBRARY; then HIDDEN GAMES, SCREENSCRAPER.
            env["POCKET_KEYS"] = "10:y:2,20:l1:2,28:l1:2,36:l1:2,44:down:2,52:a:2,72:start:2,92:start:2"
            env["POCKET_TEXT"] = f"60:pup\n80:{password}"
        r = subprocess.run([host, "--data", data, "--frames", str(frames)], env=env, capture_output=True, text=True, errors="replace", timeout=60)
        logs = r.stdout + r.stderr
        for root, _, files in os.walk(os.path.join(data, "logs")):
            logs += "".join(open(os.path.join(root, f), errors="replace").read() for f in files)
        assert PASSWORD not in logs and urllib.parse.quote(PASSWORD) not in logs, "the password is in the log"
        return r

    run("wrong")
    if not asked:
        print("no request: a build without ScreenScraper's developer login, skipped")
        sys.exit(77)
    assert [w for w, _ in asked] == ["ssuserInfos.php"], asked
    assert not os.path.exists(login), "a wrong login was kept"

    asked.clear()
    run(PASSWORD, 400)
    kept = open(login).read()
    assert kept.startswith("pup\npokedaisy-") and PASSWORD not in kept and PASSWORD.encode().hex() not in kept, kept
    if os.name == "posix":
        assert stat.S_IMODE(os.stat(login).st_mode) == 0o600, oct(os.stat(login).st_mode)
    media = os.path.join(data, "media")
    known = open(os.path.join(media, "Emberpup (USA).txt")).read()
    assert "found=1" in known and "released=2005-05-01" in known and "synopsis=A pup and its day." in known, known
    assert open(os.path.join(media, "Emberpup (USA).png"), "rb").read() == png()
    assert "found=0" in open(os.path.join(media, "Nobody Knows Me.txt")).read()
    first = next(q for w, q in asked if w == "jeuInfos.php" and q["romnom"].startswith("Emberpup"))
    assert first["systemeid"] == "12" and len(first["sha1"]) == 40 and first["devid"] and first["softname"] == "PokeDaisy", first["systemeid"]
    assert not overlaps, overlaps
    assert not any(PASSWORD in p or urllib.parse.quote(PASSWORD) in p for p in listed), "the password is on a command line"
    assert not [f for f in os.listdir(tempfile.gettempdir()) if f.startswith("pokedaisy-curl-")], "a request's file was left behind"

    asked.clear()
    run(None, 120)
    assert not asked, asked

    # An older version's file, the password as typed: still signed in, and not as typed any more.
    open(login, "w").write(f"pup\n{PASSWORD}\n")
    with open(os.path.join(roms, "New Pup (USA).gba"), "wb") as f:
        f.write(b"new" + bytes(4096))
    run(None, 400)
    assert asked and PASSWORD not in open(login).read(), (asked, open(login).read())
print("screenscraper host: ok")
