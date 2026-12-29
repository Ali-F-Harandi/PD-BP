"""A game file opened from a file manager, in the real pokedaisy-linux, headless: --open plays it from where it is and lists
it, a second start hands its file to the one that's open and ends, and that one asks before it leaves its game.

    test_open_file.py <pokedaisy-linux> <diagnostic ROM folder> [<cores folder>]"""
import os, shutil, signal, subprocess, sys, tempfile, time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

binary, diag = Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve()
cores = Path(sys.argv[3]).resolve() if len(sys.argv) > 3 else None


def wait(what, seconds=30):
    end = time.time() + seconds
    while time.time() < end:
        if what():
            return True
        time.sleep(0.1)
    return False


def presses(*keys): # over and over, whenever the question comes: a game has no use for them
    return ','.join(f'{at + i * 12}:{k}' for at in range(60, 6000, 60) for i, k in enumerate(keys))


with tempfile.TemporaryDirectory(prefix='pd open ') as d: # a space in every path, as a player's may have
    d = Path(d).resolve()
    home, away = d / 'home', d / 'my games'
    (home / '.local/share').mkdir(parents=True)
    away.mkdir()
    games = [away / 'One é $1 50%.gb', away / 'Two.gb']
    for g in games:
        shutil.copy(diag / 'diagnostic.gb', g)
    (away / 'notes.txt').write_text('not a game')
    env = {k: v for k, v in os.environ.items() if not k.startswith(('XDG_', 'Steam', 'APPIMAGE'))}
    env.update(HOME=str(home), POKEDAISY_STEAM_DIR=str(d / 'none'), SDL_AUDIODRIVER='dummy', POCKET_NO_SEASONAL='1',
               POCKET_NO_SETUP='1')
    env.setdefault('SDL_VIDEODRIVER', 'dummy')
    env.setdefault('SDL_RENDER_DRIVER', 'software')
    if cores:
        env['POCKET_CORE_DIR'] = str(cores)

    def start(data, *args, **more):
        log = open(d / f'{data.name}.log', 'ab')
        return subprocess.Popen([str(binary), '--data', str(data), *map(str, args)], env=dict(env, **more), cwd=d,
                                stdout=log, stderr=log)

    def hand(data, file):
        assert start(data, '--open', file).wait(20) == 0
        assert wait(lambda: not (data / 'open-game.txt').exists()), 'the open one never took the file'

    def end(p):
        p.send_signal(signal.SIGTERM)
        assert p.wait(30) == 0

    def saved(data, game): # the diagnostic game writes its save as it starts
        f = data / 'saves' / (game.stem + '.sav')
        return f.exists() and f.read_bytes()[:1] == b'\x5a'

    def check(data, answers, moves):
        data.mkdir()
        p = start(data, '--open', games[0], POCKET_KEYS=presses(*answers))
        try:
            assert wait(lambda: saved(data, games[0])), (d / f'{data.name}.log').read_text()[-2000:]
            hand(data, games[0]) # the one that's playing: nothing to ask
            hand(data, away / 'notes.txt')
            assert p.poll() is None and not saved(data, games[1])
            hand(data, games[1])
            moved = wait(lambda: saved(data, games[1]), 6)
            for _ in range(4 if moves else 0): # a question that comes between the two presses gets the A on CANCEL
                if not moved:
                    hand(data, games[1])
                    moved = wait(lambda: saved(data, games[1]), 6)
            assert moved == moves, 'the answer was not kept to'
            assert p.poll() is None
        finally:
            if p.poll() is None:
                end(p)
        listed = [l for l in (data / 'host.ini').read_text().splitlines() if l.startswith('rom_file=')]
        assert [l for l in listed if 'One' in l] and bool([l for l in listed if 'Two' in l]) == moves, listed
        assert sorted(f.name for f in away.iterdir()) == ['One é $1 50%.gb', 'Two.gb', 'notes.txt'], 'left beside the games'

    with ThreadPoolExecutor() as pool: # each its own data folder
        for done in [pool.submit(check, d / 'stays', ['b'], False), pool.submit(check, d / 'cancel', ['a'], False),
                     pool.submit(check, d / 'menu', ['menu'], False), pool.submit(check, d / 'goes', ['down', 'a'], True)]:
            done.result()
    print('opened and listed; a second file asks: B, CANCEL and the menu button stay, OPEN THE OTHER GAME plays it')

    # A file from a crash, or from before: not played by a plain start.
    data = d / 'goes'
    (data / 'saves/Two.sav').unlink()
    (data / 'open-game.txt').write_text(str(games[1]))
    p = start(data, '--frames', '60')
    assert p.wait(30) == 0 and not saved(data, games[1]) and not (data / 'open-game.txt').exists()

    if sys.platform.startswith('linux'):
        # OPEN GAME FILES' entry, written for a PokeDaisy that has moved since: put right, and it opens a game.
        entry = home / '.local/share/applications/pokedaisy-files.desktop'
        entry.parent.mkdir()
        entry.write_text('[Desktop Entry]\nExec="/gone/pokedaisy-linux" --open %f\n')
        assert start(data, '--frames', '30', XDG_CURRENT_DESKTOP='KDE').wait(30) == 0
        text = entry.read_text()
        assert 'application/x-gba-rom;' in text and str(binary) in text and '/gone/' not in text, text
        line = next(l[5:] for l in text.splitlines() if l.startswith('Exec=')).replace('\\\\', '\\')
        before = {k: env[k] for k in env}
        p = subprocess.Popen(['sh', '-c', 'exec ' + line.replace('%f', '"$0"'), str(games[1])], env=before, cwd=away)
        assert wait(lambda: saved(data, games[1])), 'the entry opened nothing'
        end(p)
        print('the file manager entry follows the program and opens a game')
print('ok')
