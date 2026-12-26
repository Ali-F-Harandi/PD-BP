"""ADD TO STEAM and ADD TO DESKTOP in the real pokedaisy-linux, headless, with a made-up home and Steam folder: the row
is picked in the game's menu, then what the shortcut says is started from another folder, as Steam and a desktop do. The
game has to run and its save has to land in the same saves folder.

    test_steam.py <pokedaisy-linux> <diagnostic ROM folder> [<cores folder>]"""
import os, shutil, struct, subprocess, sys, tempfile
from pathlib import Path

binary, diag = Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve()
cores = Path(sys.argv[3]).resolve() if len(sys.argv) > 3 else None


def vdf(data):
    """Steam's binary KeyValues, read by its own rules (not steam.c's code)."""
    at = 0

    def text():
        nonlocal at
        end = data.index(b'\0', at)
        s, at = data[at:end].decode(), end + 1
        return s

    def level():
        nonlocal at
        out = {}
        while data[at] != 8:
            kind = data[at]
            at += 1
            name = text()
            if kind == 0:
                out[name] = level()
            elif kind == 1:
                out[name] = text()
            else:
                assert kind == 2, kind
                out[name] = struct.unpack_from('<I', data, at)[0]
                at += 4
        at += 1
        return out

    top = level()
    assert at == len(data)
    return top


with tempfile.TemporaryDirectory(prefix='pd steam ') as d: # a space in every path, as a player's may have
    d = Path(d).resolve()
    data, home, steam, away = d / 'my data', d / 'home', d / 'Steam', d / 'away'
    for p in (data / 'roms', home / '.local/share', steam / 'config', steam / 'userdata/42/config', away):
        p.mkdir(parents=True)
    shutil.copy(diag / 'diagnostic.gb', data / 'roms' / 'It\'s $HOME "game".gb')
    env = {k: v for k, v in os.environ.items() if not k.startswith(('XDG_', 'Steam', 'APPIMAGE'))}
    env.update(HOME=str(home), POKEDAISY_STEAM_DIR=str(steam), SDL_AUDIODRIVER='dummy', POCKET_NO_SEASONAL='1', POCKET_NO_SETUP='1')
    env.setdefault('SDL_VIDEODRIVER', 'dummy')
    env.setdefault('SDL_RENDER_DRIVER', 'software')
    if cores:
        env['POCKET_CORE_DIR'] = str(cores)

    def run(cmd, cwd, **more):
        r = subprocess.run(cmd, env=dict(env, **more), cwd=cwd, capture_output=True, text=True, timeout=60)
        assert r.returncode == 0, (cmd, r.returncode, r.stderr[-2000:])
        return r.stderr

    def starts(line, cwd):
        for f in (data / 'saves').glob('*.sav'):
            f.unlink()
        run(['sh', '-c', line + ' --frames 120'], cwd) # Steam and a desktop read the line by the shell's rules
        saves = list((data / 'saves').glob('*.sav'))
        assert len(saves) == 1 and saves[0].read_bytes()[:1] == b'\x5a', (line, saves)
        assert not list(away.iterdir()), ('something was left where the shortcut was started', list(away.iterdir()))

    # The first game's menu (B), then up past CANCEL. --data . as the manual has it: the shortcut must say it in full.
    here = [str(binary), '--data', '.', '--frames', '90']
    run(here, data, POCKET_KEYS='20:b,30:up,36:up,44:a')
    shortcuts = vdf((steam / 'userdata/42/config/shortcuts.vdf').read_bytes())['shortcuts']
    assert list(shortcuts) == ['0'], shortcuts
    s = shortcuts['0']
    assert s['appid'] >> 31 and s['AllowOverlay'] == 1 and s['tags'] == {}, s
    starts(s['Exe'] + ' ' + s['LaunchOptions'], away)
    print('steam: added, and it starts the game on its own save')
    before = (steam / 'userdata/42/config/shortcuts.vdf').read_bytes()
    run(here, data, POCKET_KEYS='20:b,30:up,36:up,44:a')
    assert (steam / 'userdata/42/config/shortcuts.vdf').read_bytes() == before, 'added twice'

    if sys.platform.startswith('linux'):
        run(here, data, POCKET_KEYS='20:b,30:up,36:up,42:up,50:a', XDG_CURRENT_DESKTOP='KDE')
        entries = list((home / '.local/share/applications').glob('pokedaisy-*.desktop'))
        assert len(entries) == 1, entries
        line = next(l[5:] for l in entries[0].read_text().splitlines() if l.startswith('Exec='))
        starts(line.replace('\\\\', '\\'), away) # the string rule's doubling undone, as a desktop does first
        print('desktop: added, and it starts the game on its own save')
    # No Steam: no row, so the same presses end on HIDE or CANCEL's neighbour and write nothing there.
    env['POKEDAISY_STEAM_DIR'] = str(d / 'none')
    run(here, data, POCKET_KEYS='20:b,30:up,38:a')
    assert not (d / 'none').exists()
print('ok')
