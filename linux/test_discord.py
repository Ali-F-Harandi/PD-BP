#!/usr/bin/env python3
"""DISCORD STATUS against a stand-in for Discord's local socket: the host plays a ROM headless and the messages it sends
are read back. test_discord.py HOST CORE_DIR ROM [--unnamed]  (POSIX only: Windows' pipe isn't covered)."""
import json, os, socket, struct, subprocess, sys, tempfile, threading, time
from pathlib import Path


def stand_in(server, got, stop):
    server.settimeout(0.2)
    while not stop.is_set():
        try:
            c, _ = server.accept()
        except socket.timeout:
            continue
        c.settimeout(0.2)
        buf = b''
        while not stop.is_set():
            try:
                data = c.recv(4096)
            except socket.timeout:
                continue
            if not data:
                got.append(('closed', None))
                break
            buf += data
            while len(buf) >= 8:
                op, n = struct.unpack('<II', buf[:8])
                if len(buf) < 8 + n:
                    break
                got.append((op, json.loads(buf[8:8 + n].decode('utf-8'))))
                buf = buf[8 + n:]
                if op == 0:  # the handshake: READY, longer than the host keeps, then a ping
                    ready = json.dumps({'cmd': 'DISPATCH', 'evt': 'READY', 'data': {'pad': 'x' * 6000}}).encode()
                    c.sendall(struct.pack('<II', 1, len(ready)) + ready + struct.pack('<II', 3, 2) + b'{}')
        c.close()


def run(host, cores, rom, on, frames=900):
    with tempfile.TemporaryDirectory(prefix='pd-dc-', dir='/tmp') as d:
        d = Path(d)
        (d / 'data').mkdir()
        (d / 'data/host.ini').write_text(f'discord={int(on)}\n')
        server = socket.socket(socket.AF_UNIX)
        server.bind(str(d / 'discord-ipc-0'))
        server.listen(1)
        got, stop = [], threading.Event()
        t = threading.Thread(target=stand_in, args=(server, got, stop))
        t.start()
        env = dict(os.environ, XDG_RUNTIME_DIR=str(d), TMPDIR=str(d), POCKET_DISCORD_APP_ID='1234567890', POCKET_CORE_DIR=cores,
                   SDL_VIDEODRIVER='dummy', SDL_AUDIODRIVER='dummy', SDL_RENDER_DRIVER='software', POCKET_WINDOW='960x640')
        try:
            p = subprocess.run([host, '--data', str(d / 'data'), '--frames', str(frames), rom], env=env, capture_output=True, text=True, timeout=300)
            time.sleep(0.5)
        finally:
            stop.set()
            t.join()
            server.close()
        return p.returncode, got


def main():
    host, cores, rom = sys.argv[1:4]
    code, got = run(host, cores, rom, False)
    assert code == 0 and not got, ('OFF sent something', code, got)
    code, got = run(host, cores, rom, True)
    assert code == 0, code
    assert got[0] == (0, {'v': 1, 'client_id': '1234567890'}), got[:1]
    assert (4, {}) in got, 'the ping was not answered'
    acts = [m['args'].get('activity') for op, m in got if op == 1]
    assert acts and acts[0]['timestamps']['start'] > 0 and acts[0]['assets']['large_image'].startswith('https://pokedaisy.com/'), acts
    # The game's name is all that goes out: never the place the companion reads, nor anything else of the save.
    assert all(set(a) <= {'details', 'timestamps', 'assets'} for a in acts if a), acts
    assert got[-1][0] == 'closed', got[-1]
    if '--unnamed' in sys.argv:  # a game nothing knows: PokeDaisy alone, never its file's name
        assert not any(a.get('details') for a in acts if a), acts
    else:
        assert acts[0].get('details'), acts[0]
    print('PASS Discord status:', [a.get('details') for a in acts if a])


main()
