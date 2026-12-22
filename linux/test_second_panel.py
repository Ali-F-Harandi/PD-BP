"""The second screen on a panel gamescope lends (second_panel.c), without a device: a stand-in gamescope that speaks the
drm-lease protocol and a stand-in kernel (test_panel_shim.c, preloaded): test_second_panel.py BINARY CORES_DIR DIAGNOSTICS_DIR SHIM."""
from pathlib import Path
import os, shutil, socket, struct, subprocess, sys, tempfile, threading, zlib

binary, cores, diag, shim = (Path(a).resolve() for a in sys.argv[1:5])
PANEL = (1080, 1240)  # the Thor's lower panel, on its side: 1240x1080 upright
PITCH = (PANEL[0] * 4 + 255) & ~255
BUFFER = (PITCH * PANEL[1] + 65535) & ~65535


class Gamescope(threading.Thread):
    """One client, one connection. [lends]: the connector's name, None = a gamescope with nothing to lend. The first
    [refusals] requests are turned down; with [revoke] the lease ends when that event is set."""

    def __init__(self, path, panel, lends='DSI-1', refusals=0, revoke=None):
        super().__init__(daemon=True)
        self.listener = socket.socket(socket.AF_UNIX)
        self.listener.bind(str(path))
        self.listener.listen(1)
        self.panel, self.lends, self.refusals, self.revoke = panel, lends, refusals, revoke
        self.asked = self.granted = self.given_back = 0
        self.error = None
        self.start()

    def send(self, obj, op, body=b'', fds=()):
        msg = struct.pack('=II', obj, (8 + len(body)) << 16 | op) + body
        if fds:
            self.conn.sendmsg([msg], [(socket.SOL_SOCKET, socket.SCM_RIGHTS, struct.pack(f'{len(fds)}i', *fds))])
        else:
            self.conn.sendall(msg)

    @staticmethod
    def text(s):
        b = s.encode() + b'\0'
        return struct.pack('=I', len(b)) + b + b'\0' * (-len(b) % 4)

    def run(self):
        try:
            self.conn, _ = self.listener.accept()
            self.serve()
        except (BrokenPipeError, ConnectionResetError):  # the client went while we wrote (a sync's last words): gamescope drops it too
            pass
        except Exception as e:  # shown by the test that ran it
            self.error = repr(e)

    def serve(self):
        kind, top, lease, data = {1: 'display'}, 1, None, b''
        offered = 0xFF000000

        def new(i, what):
            nonlocal top
            assert i == top + 1, f'id {i} after {top}'  # libwayland refuses a gap
            top = i
            kind[i] = what

        while True:
            if self.revoke and lease and self.revoke.wait(0):
                self.send(lease, 1)
                self.revoke, kind[lease] = None, 'ended'
            self.conn.settimeout(0.05)
            try:
                got = self.conn.recv(4096)
            except socket.timeout:
                continue
            if not got:
                break
            data += got
            while len(data) >= 8:
                obj, head = struct.unpack('=II', data[:8])
                size, op = head >> 16, head & 0xFFFF
                if len(data) < size:
                    break
                body, data = data[8:size], data[size:]
                what, word = kind[obj], struct.unpack('=I', body[:4])[0] if body else 0
                if what == 'display' and op == 1:
                    new(word, 'registry')
                    self.send(word, 0, struct.pack('=I', 7) + self.text('wl_compositor') + struct.pack('=I', 5))
                    if self.lends:
                        self.send(word, 0, struct.pack('=I', 33) + self.text('wp_drm_lease_device_v1') + struct.pack('=I', 1))
                elif what == 'display' and op == 0:
                    new(word, 'sync')
                    self.send(word, 0, struct.pack('=I', 1))
                    self.send(1, 1, struct.pack('=I', word))
                elif what == 'registry':
                    assert body[:-8] == struct.pack('=I', 33) + self.text('wp_drm_lease_device_v1')
                    version, device = struct.unpack('=II', body[-8:])
                    assert version == 1
                    new(device, 'device')
                    with open(os.devnull) as look:
                        self.send(device, 0, b'', [look.fileno()])
                    self.send(device, 1, struct.pack('=I', offered))
                    self.send(offered, 0, self.text(self.lends))
                    self.send(offered, 1, self.text('Gamescope leased output'))
                    self.send(offered, 2, struct.pack('=I', 36))
                    self.send(offered, 3)
                    self.send(device, 2)
                elif what == 'device' and op == 0:
                    new(word, 'request')
                elif what == 'request' and op == 0:
                    assert word == offered
                elif what == 'request' and op == 1:
                    new(word, 'lease')
                    self.asked += 1
                    if self.asked <= self.refusals:
                        self.send(word, 1)
                    else:
                        self.granted += 1
                        lease = word
                        with open(self.panel, 'r+b') as f:
                            self.send(word, 0, b'', [f.fileno()])
                elif what in ('lease', 'ended') and op == 0:
                    self.given_back += obj == lease
                    lease = None
                else:
                    raise AssertionError((what, op))
        if lease:
            self.given_back += 1


def png_rows(path):
    data, pos, idat = path.read_bytes(), 8, b''
    while pos < len(data):
        n, kind = struct.unpack('>I4s', data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + n]
        pos += 12 + n
        if kind == b'IHDR':
            w, h, _, color = struct.unpack('>IIBB', body[:10])
        if kind == b'IDAT':
            idat += body
    bpp, raw, rows = 3 if color == 2 else 4, zlib.decompress(idat), []
    prev = bytearray(w * bpp)
    for y in range(h):
        f, line = raw[y * (w * bpp + 1)], bytearray(raw[y * (w * bpp + 1) + 1:(y + 1) * (w * bpp + 1)])
        for i in range(len(line)) if f else ():
            a, b, c = line[i - bpp] if i >= bpp else 0, prev[i], prev[i - bpp] if i >= bpp else 0
            p = a + b - c
            near = a if abs(p - a) <= abs(p - b) and abs(p - a) <= abs(p - c) else b if abs(p - b) <= abs(p - c) else c
            line[i] = line[i] + (a, b, (a + b) // 2, near)[f - 1] & 255
        rows.append([tuple(line[x * bpp:x * bpp + 3]) for x in range(w)])
        prev = line
    return rows


def panel_rows(panel, log):
    """What the panel shows: the last picture put on it, its own rows."""
    last = [l for l in log.splitlines() if 'on=' in l][-1]
    raw = panel.read_bytes()[(int(last.split('on=')[1]) - 1) * BUFFER:]
    rows = []
    for y in range(PANEL[1]):
        row = raw[y * PITCH:y * PITCH + PANEL[0] * 4]
        rows.append([(row[i + 2], row[i + 1], row[i]) for i in range(0, len(row), 4)])
    return rows


def upright(rows, way):
    """The panel seen in the hand. Right Side Up: its right edge is the top."""
    h, w = len(rows), len(rows[0])
    if way == 'Right Side Up':
        return [[rows[y][w - 1 - v] for y in range(h)] for v in range(w)]
    if way == 'Left Side Up':
        return [[rows[h - 1 - u][v] for u in range(h)] for v in range(w)]
    if way == 'Upside Down':
        return [row[::-1] for row in rows[::-1]]
    return rows


count = 0
SLOW = {'PD_PANEL_SLOW': '15'}  # at least this many milliseconds a frame


def play(td, rom, frames=90, way='Right Side Up', ini='', touch=b'', env=None, named=True, **server):
    global count
    shutil.rmtree(Path(td) / f'run{count}', ignore_errors=True)  # the run before: the panel's memory is 10 MB
    count += 1
    d = Path(td) / f'run{count}'
    (d / 'data').mkdir(parents=True)
    (d / 'data/host.ini').write_text(ini)
    panel, log, fifo = d / 'panel', d / 'panel.log', d / 'touch'
    panel.write_bytes(b'\0' * BUFFER * 2)
    log.write_text('')
    os.mkfifo(fifo)
    writer = os.open(fifo, os.O_RDWR)
    if touch:
        os.write(writer, touch)
    gs = Gamescope(d / 'gamescope-0', panel, **server)
    e = dict(os.environ, POCKET_CORE_DIR=str(cores), SDL_AUDIODRIVER='dummy', SDL_VIDEODRIVER='dummy', SDL_RENDER_DRIVER='software',
             POCKET_NO_SEASONAL='1', POCKET_WINDOW='640x480', LD_PRELOAD=str(shim), XDG_RUNTIME_DIR=str(d),
             PD_PANEL_LOG=str(log), PD_PANEL_SIZE='%dx%d' % PANEL, PD_PANEL_WAY=way, POCKET_SECOND_TOUCH=str(fifo))
    for k in ('POCKET_DUAL_SCREEN', 'POCKET_SECOND_SCREEN', 'GAMESCOPE_WAYLAND_DISPLAY'):
        e.pop(k, None)
    if named:
        e['GAMESCOPE_WAYLAND_DISPLAY'] = 'gamescope-0'
    e.update(env or {})
    s1, s2 = d / 'top.png', d / 'low.png'
    r = subprocess.run([str(binary), '--data', str(d / 'data'), str(diag / rom), '--frames', str(frames), '--shot', str(s1),
                        '--shot2', str(s2)], env=e, capture_output=True, text=True, timeout=120)
    gs.join(5 if hasattr(gs, 'conn') else 0.2)  # nobody came: it still waits
    os.close(writer)
    assert r.returncode == 0, (r.returncode, r.stderr[-3000:])
    assert not gs.error, (gs.error, r.stderr[-2000:])
    assert 'bad property' not in log.read_text() and 'unknown call' not in log.read_text(), log.read_text()[-1000:]
    return s1, s2, panel, log.read_text(), r.stderr, gs


def colors(rows, y0=0, y1=None):
    return {p for row in rows[y0:y1:17] for p in row[::13]}


def striped(rows):
    seen = set(rows[len(rows) // 2])
    return any(min(p) > 120 for p in seen) and any(p[0] > 120 and p[1] > 120 and p[2] < 60 for p in seen)


def finger(*events):
    """Input events of a touch screen: ('slot', n), ('id', n), ('x', n), ('y', n), ('end',)."""
    codes = {'slot': 0x2F, 'id': 0x39, 'x': 0x35, 'y': 0x36}
    return b''.join(struct.pack('@llHHi', 0, 0, 0, 0, 0) if e[0] == 'end' else struct.pack('@llHHi', 0, 0, 3, codes[e[0]], e[1])
                    for e in events)


def on_panel(u, v):
    """An upright place (parts of a thousand) in the panel's own coordinates, Right Side Up."""
    return (PANEL[0] - 1) * (1000 - v) // 1000, (PANEL[1] - 1) * u // 1000


with tempfile.TemporaryDirectory(prefix='pdp-') as td:
    # 1. The panel taken, lit at its preferred mode, and showing the second screen pixel for pixel, however it's mounted.
    for way in ('Right Side Up', 'Left Side Up', 'Upside Down', 'Normal'):
        s1, s2, panel, log, err, gs = play(td, 'diagnostic.gba', way=way)
        assert 'DSI-1 is ours' in err and 'a panel gamescope lends' in err, err[-2000:]
        assert log.startswith('mode 1080x1240'), log[:200]
        seen, drawn = upright(panel_rows(panel, log), way), png_rows(s2)
        assert (len(drawn[0]), len(drawn)) == ((1240, 1080) if 'Side' in way else (1080, 1240)), way
        assert seen == drawn, (way, 'the panel does not show the second screen as drawn')
        assert striped(png_rows(s1)) and not striped(drawn) and len(colors(drawn)) > 4, way
        assert gs.granted == 1 and gs.given_back == 1 and log.rstrip().endswith('freed, 0 left'), (way, log[-200:])

    # 2. A DS game's touch screen on it, and a finger on the COMPANION bar below it.
    _, s2, _, _, _, _ = play(td, 'diagnostic.nds')
    plain = png_rows(s2)
    assert min(plain[500][620]) > 200, ('no DS touch screen on the panel', plain[500][620])
    x, y = on_panel(500, 985)
    tap = finger(('slot', 1), ('id', 8), ('x', x), ('y', y), ('end',), ('id', -1), ('end',))
    _, s2, _, _, err, _ = play(td, 'diagnostic.nds', touch=tap)
    assert 'touch from' in err
    assert len(colors(png_rows(s2), 0, 900)) > 8, 'a finger on the bar did not open the companion'
    # A finger the screen never let go of (the Thor's driver does that) doesn't keep the next one out.
    x2, y2 = on_panel(300, 300)
    stuck = finger(('slot', 0), ('id', 7), ('x', x2), ('y', y2), ('end',))
    _, s2, _, _, _, _ = play(td, 'diagnostic.nds', touch=stuck + tap)
    assert len(colors(png_rows(s2), 0, 900)) > 8, 'a stuck finger kept the next one out'

    # 3. SWAP SCREENS: the game on the panel, the companion on gamescope's window.
    s1, s2, panel, log, _, _ = play(td, 'diagnostic.gba', ini='swap_screens=1\n')
    assert not striped(png_rows(s1)) and striped(upright(panel_rows(panel, log), 'Right Side Up'))

    # 4. SINGLE SCREEN: the panel is never asked for.
    s1, s2, _, log, _, gs = play(td, 'diagnostic.gba', ini='single_screen=1\n')
    assert striped(png_rows(s1)) and not s2.exists() and gs.asked == 0 and not log

    # 5. Turned down: one screen, and it's asked for again a few seconds later.
    s1, s2, _, log, err, gs = play(td, 'diagnostic.gba', refusals=99)
    assert striped(png_rows(s1)) and not s2.exists() and gs.asked >= 1 and not log, err[-1000:]
    _, s2, _, log, err, gs = play(td, 'diagnostic.gba', frames=400, refusals=1, env=SLOW)
    assert gs.asked == 2 and gs.granted == 1 and s2.exists() and 'mode' in log, (gs.asked, err[-1500:])

    # 6. Taken back in the middle of a game: the game goes on, on one screen.
    ended = threading.Event()
    ended.set()
    s1, s2, _, log, err, gs = play(td, 'diagnostic.gba', revoke=ended)
    assert striped(png_rows(s1)) and 'took the panel back' in err and not s2.exists() and gs.asked == 1, err[-1500:]
    _, s2, panel, log, err, gs = play(td, 'diagnostic.gba', frames=400, revoke=ended, env=SLOW)
    assert gs.asked == gs.granted == 2 and 'freed, 0 left' in log, (gs.asked, err[-1500:])
    assert upright(panel_rows(panel, log), 'Right Side Up') == png_rows(s2)

    # 7. The device's screens off for a moment (sleep): shown again with its mode once they're back.
    _, s2, panel, log, err, _ = play(td, 'diagnostic.gba', frames=400, env={'PD_PANEL_DENY': '2-3', **SLOW})
    assert log.count('denied') == 2 and log.count('mode ') == 2 and 'showing again' in err, (log[:300], err[-1000:])
    assert upright(panel_rows(panel, log), 'Right Side Up') == png_rows(s2)

    # 8. Nothing to lend (the Steam Deck), only somebody's headset, switched off, or no gamescope: one screen, as ever.
    for kw in ({'lends': None}, {'lends': 'DP-1'}, {'env': {'POCKET_DUAL_SCREEN': '0'}}, {'named': False}):
        if 'env' in kw or 'named' in kw:
            kw['lends'] = 'DSI-1'
        s1, s2, _, log, err, gs = play(td, 'diagnostic.gba', frames=30, **kw)
        assert striped(png_rows(s1)) and not s2.exists() and not log and not gs.asked and 'Dual screen' not in err, (kw, err[-800:])

print('second panel ok')
