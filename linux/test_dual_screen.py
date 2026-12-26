"""Headless end-to-end dual-screen tests for pokedaisy-linux across Library, GB, GBA and DS cores:
test_dual_screen.py BINARY CORES_DIR DIAGNOSTICS_DIR [MELONDS_SO]."""
from pathlib import Path
import os, shutil, struct, subprocess, sys, tempfile, zlib

binary, cores, diag = (Path(a).resolve() for a in sys.argv[1:4])
melon_so = Path(sys.argv[4]).resolve() if len(sys.argv) > 4 else None


def png_pixels(path):
    data = path.read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n', path
    pos, idat = 8, b''
    while pos < len(data):
        n, kind = struct.unpack('>I4s', data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + n]
        pos += 12 + n
        if kind == b'IHDR':
            w, h, depth, color = struct.unpack('>IIBB', body[:10])
        if kind == b'IDAT':
            idat += body
    assert depth == 8 and color in (2, 6), (depth, color)
    bpp = 3 if color == 2 else 4
    raw = zlib.decompress(idat)
    stride = w * bpp
    rows = []
    prev = bytearray(stride)
    for y in range(h):
        f = raw[y * (stride + 1)]
        line = bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for i in range(stride):
            a = line[i - bpp] if i >= bpp else 0
            b = prev[i]
            c = prev[i - bpp] if i >= bpp else 0
            if f == 1:
                line[i] = (line[i] + a) & 255
            elif f == 2:
                line[i] = (line[i] + b) & 255
            elif f == 3:
                line[i] = (line[i] + (a + b) // 2) & 255
            elif f == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(bytes(line))
        prev = line
    return w, h, bpp, rows


def pixel_at(img, x, y):
    w, h, bpp, rows = img
    o = x * bpp
    return tuple(rows[y][o:o + 3])


def unique_colors(img, y0=0, y1=None):
    w, h, bpp, rows = img
    if y1 is None:
        y1 = h
    seen = set()
    for y in range(y0, y1, max(1, (y1 - y0) // 48)):
        row = rows[y]
        for x in range(0, w, max(1, w // 64)):
            o = x * bpp
            seen.add((row[o], row[o + 1], row[o + 2]))
    return seen


def has_gba_stripes(img):
    w, h, bpp, rows = img
    row = rows[h // 2]
    seen = {tuple(row[i:i + 3]) for i in range(0, w * bpp, bpp)}
    return (any(r > 120 and g > 120 and b > 120 for r, g, b in seen)
            and any(r > 120 and g > 120 and b < 60 for r, g, b in seen))


def is_green(rgb):
    r, g, b = rgb
    return r < 60 and g > 200 and b < 60


def is_white(rgb):
    r, g, b = rgb
    return r > 200 and g > 200 and b > 200


base_env = dict(
    os.environ,
    POCKET_CORE_DIR=str(cores),
    SDL_AUDIODRIVER='dummy',
    POCKET_NO_SEASONAL='1',
    POCKET_DUAL_SCREEN='1',
    POCKET_WINDOW='640x480',
    POCKET_SECOND_WINDOW='640x480',
)
base_env.setdefault('SDL_VIDEODRIVER', 'dummy')
base_env.setdefault('SDL_RENDER_DRIVER', 'software')


def run(data, *args, extra_env=None):
    env = dict(base_env)
    if extra_env:
        env.update({k: v for k, v in extra_env.items() if v is not None})
    r = subprocess.run([str(binary), '--data', str(data), *args], env=env, capture_output=True, text=True, timeout=60)
    assert r.returncode == 0, (args, r.returncode, r.stderr[-2000:])
    return r.stderr


def check_ds_dual(d, core_dir, label):
    extra = {'POCKET_CORE_DIR': str(core_dir)}
    # 1. Default dual-screen DS: top = green DS top screen, bottom = white DS bottom screen + COMPANION bar.
    s1, s2 = d / f'{label}_top.png', d / f'{label}_bot.png'
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '90', '--shot', str(s1), '--shot2', str(s2), extra_env=extra)
    img1, img2 = png_pixels(s1), png_pixels(s2)
    assert (img1[0], img1[1]) == (640, 480) and (img2[0], img2[1]) == (640, 480)
    top_mid = pixel_at(img1, 320, 240)
    bot_mid = pixel_at(img2, 320, 220)
    bar_edge = pixel_at(img2, 16, 470)
    assert is_green(top_mid), (label, 'top screen not DS green', top_mid)
    assert is_white(bot_mid), (label, 'bottom screen not DS white', bot_mid)
    assert max(bar_edge) < 90, (label, 'bottom COMPANION bar missing', bar_edge)

    # 2. Tap the bottom COMPANION bar -> bottom switches to DS Companion, top stays green DS top screen.
    s1c, s2c = d / f'{label}_bar_top.png', d / f'{label}_bar_bot.png'
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '70', '--shot', str(s1c), '--shot2', str(s2c),
        extra_env={**extra, 'POCKET_MOUSE2': '30:320:468:c'})
    img1c, img2c = png_pixels(s1c), png_pixels(s2c)
    assert is_green(pixel_at(img1c, 320, 240)), (label, 'top screen lost DS green after bar tap')
    assert img2c[3] != img2[3] and len(unique_colors(img2c, 0, 430)) > 8, (
        label, 'bar tap did not switch bottom screen to DS Companion')

    # 3. Tap the bottom bar again -> returns to DS bottom touch screen (white).
    s2back = d / f'{label}_bar_back.png'
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '90', '--shot', str(s1c), '--shot2', str(s2back),
        extra_env={**extra, 'POCKET_MOUSE2': '30:320:468:c,55:320:468:c'})
    img2back = png_pixels(s2back)
    assert is_white(pixel_at(img2back, 320, 220)) and len(unique_colors(img2back, 40, 400)) <= 4, (
        label, 'second bar tap did not return to DS bottom screen')

    # 4. L2 opens DS Companion on screen 2 AND focuses controls (draws focus strip along top screen bottom edge).
    s1l, s2l = d / f'{label}_l2_top.png', d / f'{label}_l2_bot.png'
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '65', '--shot', str(s1l), '--shot2', str(s2l),
        extra_env={**extra, 'POCKET_KEYS': '25:l2'})
    img1l, img2l = png_pixels(s1l), png_pixels(s2l)
    assert is_green(pixel_at(img1l, 320, 240)), (label, 'L2 replaced top screen instead of keeping DS top')
    assert img2l[3] != img2[3] and len(unique_colors(img2l, 0, 430)) > 8, (
        label, 'L2 did not open DS Companion on screen 2')
    assert img1l[3][-10:] != img1[3][-10:], (label, 'L2 did not draw COMPANION CONTROLS focus strip on screen 1')

    # 5. R2 toggles DS Companion on screen 2 WITHOUT moving controller focus to companion.
    s1r, s2r = d / f'{label}_r2_top.png', d / f'{label}_r2_bot.png'
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '65', '--shot', str(s1r), '--shot2', str(s2r),
        extra_env={**extra, 'POCKET_KEYS': '25:r2'})
    img1r, img2r = png_pixels(s1r), png_pixels(s2r)
    assert is_green(pixel_at(img1r, 320, 240)), (label, 'R2 replaced top screen')
    assert img2r[3] != img2[3] and len(unique_colors(img2r, 0, 430)) > 8, (
        label, 'R2 did not toggle DS Companion on screen 2')
    assert img1r[3][-10:] == img1[3][-10:], (label, 'R2 unexpectedly drew focus strip')

    # 6. SWAP SCREENS swaps physical displays: display 0 gets white DS bottom, display 1 gets green DS top.
    swap_dir = d / f'{label}_swap'
    (swap_dir / 'roms').mkdir(parents=True)
    os.link(d / 'roms/diagnostic.nds', swap_dir / 'roms/diagnostic.nds')
    (swap_dir / 'host.ini').write_text('swap_screens=1\n')
    sw1, sw2 = swap_dir / 'top.png', swap_dir / 'bot.png'
    run(swap_dir, str(swap_dir / 'roms/diagnostic.nds'), '--frames', '90', '--shot', str(sw1), '--shot2', str(sw2),
        extra_env=extra)
    imgsw1, imgsw2 = png_pixels(sw1), png_pixels(sw2)
    assert is_white(pixel_at(imgsw1, 320, 220)), (label, 'swap_screens did not move DS bottom to display 0')
    assert is_green(pixel_at(imgsw2, 320, 240)), (label, 'swap_screens did not move DS top to display 1')

    # 7. A finger on the companion's SETTINGS (the gear): pulling the rows scrolls the list and presses nothing where it
    # lifts; pulled to its end, CLOSE GAME asks once ("SURE?") and the second tap leaves the game.
    touch_dir = d / f'{label}_touch'
    (touch_dir / 'roms').mkdir(parents=True)
    os.link(d / 'roms/diagnostic.nds', touch_dir / 'roms/diagnostic.nds')
    rom, s1t, s2t = str(touch_dir / 'roms/diagnostic.nds'), touch_dir / 'top.png', touch_dir / 'bot.png'
    opened = '30:320:468:c,40:608:420:c'
    run(touch_dir, rom, '--frames', '100', '--shot', str(s1t), '--shot2', str(s2t), extra_env={**extra, 'POCKET_MOUSE2': opened})
    before = png_pixels(s2t)
    settings = {f: f.read_bytes() for f in touch_dir.rglob('*.ini')}
    pull = ',50:450:340:p,' + ','.join(f'{52 + 2 * i}:450:{310 - 20 * i}' for i in range(9)) + ',80:450:150:r'
    run(touch_dir, rom, '--frames', '100', '--shot', str(s1t), '--shot2', str(s2t),
        extra_env={**extra, 'POCKET_MOUSE2': opened + pull})
    after = png_pixels(s2t)
    # The finger went 190 pixels up: so did the rows.
    def values(img, y0, y1):  # the red words of the rows there
        return {(x, y - y0) for y in range(y0, y1) for x in range(360, 590)
                if (lambda p: p[0] > 170 and p[1] < 60 and p[2] < 60)(pixel_at(img, x, y))}
    was, now = values(before, 322, 385), values(after, 131, 194)  # the picture is smoothed to size: not every pixel
    assert len(was) > 100 and len(was & now) > 0.7 * len(was), (label, 'a finger did not scroll SETTINGS', len(was), len(was & now))
    assert {f: f.read_bytes() for f in touch_dir.rglob('*.ini')} == settings, (label, 'scrolling changed a setting')
    end = ',50:80:366:c,60:450:340:p,64:450:300,70:450:60,74:450:60:r'
    for taps, closes in ((',90:450:366:c', False), (',90:450:366:c,120:450:366:c', True)):
        s1t.unlink(missing_ok=True)
        run(touch_dir, rom, '--frames', '400', '--shot', str(s1t), extra_env={**extra, 'POCKET_MOUSE2': opened + end + taps})
        assert s1t.exists() != closes, (label, 'CLOSE GAME', 'left the game open' if closes else 'did not ask first')


with tempfile.TemporaryDirectory(prefix='pd-dual-') as td:
    d = Path(td)
    (d / 'roms').mkdir()
    for rom in ('diagnostic.gb', 'diagnostic.gba', 'diagnostic.nds'):
        shutil.copy(diag / rom, d / 'roms' / rom)

    # 1. Library dual-screen launch.
    lib = d / 'lib'
    (lib / 'roms').mkdir(parents=True)
    for rom in ('diagnostic.gb', 'diagnostic.gba', 'diagnostic.nds'):
        os.link(d / 'roms' / rom, lib / 'roms' / rom)
    ls1, ls2 = lib / 'top.png', lib / 'bot.png'
    log = run(lib, '--frames', '8', '--shot', str(ls1), '--shot2', str(ls2))
    assert 'Dual screen: secondary window ready' in log, log[-1000:]
    limg1, limg2 = png_pixels(ls1), png_pixels(ls2)
    assert (limg1[0], limg1[1]) == (640, 480) and (limg2[0], limg2[1]) == (640, 480)
    assert len(unique_colors(limg1)) > 4 and len(unique_colors(limg2)) > 4
    assert limg1[3] != limg2[3], 'library screens 1 and 2 rendered identical output'

    # 2. GBA dual-screen: screen 1 = live GBA game, screen 2 = live Companion.
    g1, g2 = d / 'gba_top.png', d / 'gba_bot.png'
    run(d, str(d / 'roms/diagnostic.gba'), '--frames', '90', '--shot', str(g1), '--shot2', str(g2))
    gimg1, gimg2 = png_pixels(g1), png_pixels(g2)
    assert has_gba_stripes(gimg1), 'GBA top screen missing diagnostic stripes'
    assert not has_gba_stripes(gimg2) and len(unique_colors(gimg2)) > 4, 'GBA bottom screen missing live Companion'

    # X directs controller focus to the second-screen companion without overlaying screen 1.
    g1x, g2x = d / 'gba_x_top.png', d / 'gba_x_bot.png'
    run(d, str(d / 'roms/diagnostic.gba'), '--frames', '65', '--shot', str(g1x), '--shot2', str(g2x),
        extra_env={'POCKET_KEYS': '25:x'})
    gimg1x, gimg2x = png_pixels(g1x), png_pixels(g2x)
    assert has_gba_stripes(gimg1x), 'X overlaid screen 1 instead of focusing screen 2 companion'
    assert gimg1x[3][-10:] != gimg1[3][-10:], 'X did not draw COMPANION CONTROLS focus strip on screen 1'
    assert len(unique_colors(gimg2x)) > 4

    # Touch/click on screen 2 operates the GBA companion without pausing or crashing.
    run(d, str(d / 'roms/diagnostic.gba'), '--frames', '60', '--shot', str(g1), '--shot2', str(g2),
        extra_env={'POCKET_MOUSE2': '25:160:120:c,40:320:460:c'})

    # SWAP SCREENS on GBA moves game stripes to display 1 and companion to display 0.
    gswap = d / 'gba_swap'
    (gswap / 'roms').mkdir(parents=True)
    os.link(d / 'roms/diagnostic.gba', gswap / 'roms/diagnostic.gba')
    (gswap / 'host.ini').write_text('swap_screens=1\n')
    run(gswap, str(gswap / 'roms/diagnostic.gba'), '--frames', '90',
        '--shot', str(gswap / 'top.png'), '--shot2', str(gswap / 'bot.png'))
    assert not has_gba_stripes(png_pixels(gswap / 'top.png')) and len(unique_colors(png_pixels(gswap / 'top.png'))) > 4
    assert has_gba_stripes(png_pixels(gswap / 'bot.png')), 'GBA swap_screens did not move game to display 1'

    # SINGLE SCREEN suppresses the secondary window and keeps single-screen overlay behavior.
    gsingle = d / 'gba_single'
    (gsingle / 'roms').mkdir(parents=True)
    os.link(d / 'roms/diagnostic.gba', gsingle / 'roms/diagnostic.gba')
    (gsingle / 'host.ini').write_text('single_screen=1\n')
    run(gsingle, str(gsingle / 'roms/diagnostic.gba'), '--frames', '60',
        '--shot', str(gsingle / 'top.png'), '--shot2', str(gsingle / 'bot.png'))
    assert (gsingle / 'top.png').exists() and not (gsingle / 'bot.png').exists(), 'single_screen still opened screen 2'
    assert has_gba_stripes(png_pixels(gsingle / 'top.png'))

    # 3. GB dual-screen: screen 1 = live GB game, screen 2 = live Companion.
    gb1, gb2 = d / 'gb_top.png', d / 'gb_bot.png'
    run(d, str(d / 'roms/diagnostic.gb'), '--frames', '90', '--shot', str(gb1), '--shot2', str(gb2))
    gbimg1, gbimg2 = png_pixels(gb1), png_pixels(gb2)
    assert len(unique_colors(gbimg1)) > 1 and len(unique_colors(gbimg2)) > 4
    assert gbimg1[3] != gbimg2[3], 'GB companion did not render on screen 2'

    # 4. DS dual-screen on DSperate.
    check_ds_dual(d, cores, 'dsperate')

    # 5. Optional DS dual-screen on melonDS.
    if melon_so and melon_so.is_file():
        mcores = d / 'melon_cores'
        mcores.mkdir()
        shutil.copy(melon_so, mcores / 'pokedaisy_ds_libretro.so')
        check_ds_dual(d, mcores, 'melonds')

    # 6. One window across both screens (BananaOS on the RG DS: 640x960 over two 640x480 panels): the game in the upper
    # half, the companion / the DS touch screen in the lower one; the right half with "right".
    def half(img, part, right=False):
        w, h, bpp, rows = img
        if right:
            cut = w // 2 * bpp
            return w // 2, h, bpp, [r[cut:] if part else r[:cut] for r in rows]
        return w, h // 2, bpp, rows[h // 2:] if part else rows[:h // 2]

    split = {'POCKET_DUAL_SCREEN': '', 'POCKET_SECOND_SCREEN': 'below', 'POCKET_WINDOW': '640x960'}
    whole = d / 'split.png'
    log = run(d, str(d / 'roms/diagnostic.gba'), '--frames', '90', '--shot', str(whole), extra_env=split)
    assert 'one window across both' in log, log[-1000:]
    img = png_pixels(whole)
    assert (img[0], img[1]) == (640, 960)
    assert has_gba_stripes(half(img, 0)) and not has_gba_stripes(half(img, 1)), 'split: the game is not in the upper half'
    assert len(unique_colors(half(img, 1))) > 4, 'split: no companion in the lower half'
    run(d, str(d / 'roms/diagnostic.gba'), '--frames', '90', '--shot', str(whole),
        extra_env={**split, 'POCKET_SECOND_SCREEN': 'right', 'POCKET_WINDOW': '1280x480'})
    img = png_pixels(whole)
    assert has_gba_stripes(half(img, 0, True)) and not has_gba_stripes(half(img, 1, True)), 'split right: wrong halves'
    run(gswap, str(gswap / 'roms/diagnostic.gba'), '--frames', '90', '--shot', str(whole), extra_env=split)
    img = png_pixels(whole)
    assert has_gba_stripes(half(img, 1)) and not has_gba_stripes(half(img, 0)), 'split: SWAP SCREENS did not trade the halves'
    run(gsingle, str(gsingle / 'roms/diagnostic.gba'), '--frames', '90', '--shot', str(whole), extra_env=split)
    img = png_pixels(whole)
    assert has_gba_stripes(half(img, 0)) and len(unique_colors(half(img, 1))) == 1, 'split: SINGLE SCREEN left something below'

    # The DS's touch screen below, and a finger on the COMPANION bar there (a touch screen names no window without a
    # window manager): with the window split, and with a window per screen.
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '90', '--shot', str(whole), extra_env=split)
    img = png_pixels(whole)
    assert is_green(pixel_at(img, 320, 240)) and is_white(pixel_at(img, 320, 700)), 'split: the DS screens are not one over the other'
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '90', '--shot', str(whole),
        extra_env={**split, 'POCKET_FINGER': '30:500:990'})
    img = png_pixels(whole)
    assert len(unique_colors(half(img, 1), 0, 430)) > 8, 'split: a finger on the bar did not open the companion'
    run(d, str(d / 'roms/diagnostic.nds'), '--frames', '90', '--shot', str(g1), '--shot2', str(g2),
        extra_env={'POCKET_FINGER': '30:500:980'})
    assert len(unique_colors(png_pixels(g2), 0, 430)) > 8, 'a finger on the second panel did not reach it'

    # 6b. UPRIGHT SCREEN (a Switch held upright in a grip; POCKET_UPRIGHT offers it here): the 1280x720 window on its side
    # is the 720x1280 split picture turned, pixel for pixel, whichever side is up, and a finger lands where it's seen.
    def upright(img, left):  # the window's picture as someone holding it sees it
        w, h, bpp, rows = img
        px = [[row[x * bpp:x * bpp + bpp] for x in range(w)] for row in rows]
        cols = ([px[h - 1 - i][y] for i in range(h)] if left else [px[i][w - 1 - y] for i in range(h)] for y in range(w))
        return h, w, bpp, [b''.join(c) for c in cols]

    tall = {**split, 'POCKET_WINDOW': '720x1280'}
    sideways = {'POCKET_DUAL_SCREEN': '', 'POCKET_UPRIGHT': '1', 'POCKET_WINDOW': '1280x720'}
    held = {}
    for name, ini in (('left', 'upright=1\n'), ('right', 'upright=2\n'), ('off', 'upright=0\n')):
        held[name] = d / f'upright_{name}'
        (held[name] / 'roms').mkdir(parents=True)
        for rom in ('diagnostic.gba', 'diagnostic.nds'):
            os.link(d / 'roms' / rom, held[name] / 'roms' / rom)
        (held[name] / 'host.ini').write_text(ini)
    # The gear at the right end of the companion's tab bar, and the DS's COMPANION bar left of its middle.
    for rom, fingers in (('diagnostic.gba', ((956, 979),)), ('diagnostic.nds', ((250, 992),))):
        def touch(turn):
            return {'POCKET_FINGER': ','.join(f'{30 + 20 * i}:{t[0]}:{t[1]}' for i, t in enumerate(map(turn, fingers)))}
        run(held['off'], str(held['off'] / 'roms' / rom), '--frames', '90', '--shot', str(whole), extra_env=tall)
        untouched = png_pixels(whole)
        run(held['off'], str(held['off'] / 'roms' / rom), '--frames', '90', '--shot', str(whole),
            extra_env={**tall, **touch(lambda t: t)})
        want = png_pixels(whole)
        assert (want[0], want[1]) == (720, 1280) and want[3] != untouched[3], (rom, 'the finger did nothing to compare')
        for side, turn in (('left', lambda t: (t[1], 1000 - t[0])), ('right', lambda t: (1000 - t[1], t[0]))):
            log = run(held[side], str(held[side] / 'roms' / rom), '--frames', '90', '--shot', str(whole),
                      extra_env={**sideways, **touch(turn)})
            assert f'Upright screen: {side} side up' in log, log[-1000:]
            img = png_pixels(whole)
            assert (img[0], img[1]) == (1280, 720)
            got = upright(img, side == 'left')
            wrong = sum(a != b for a, b in zip(got[3], want[3]))
            assert not wrong, (rom, side, 'not the upright picture turned: rows that differ', wrong)
    # Off, or a setting left by a console where it isn't offered: the usual picture, one screen.
    for name, env in (('off', sideways), ('left', {**sideways, 'POCKET_UPRIGHT': None})):
        log = run(held[name], str(held[name] / 'roms/diagnostic.gba'), '--frames', '90', '--shot', str(whole), extra_env=env)
        assert 'Upright screen' not in log and 'Dual screen' not in log, log[-1000:]
        assert has_gba_stripes(png_pixels(whole)), 'UPRIGHT SCREEN off: the game is not on the whole window'

    # 7. One display and nothing asked for: one screen, and SINGLE SCREEN is not written as if the player had picked it.
    plain = d / 'plain'
    plain.mkdir()
    log = run(plain, str(d / 'roms/diagnostic.gba'), '--frames', '30', '--shot', str(g1), extra_env={'POCKET_DUAL_SCREEN': ''})
    assert 'Dual screen' not in log
    ini = plain / 'host.ini'
    assert not ini.exists() or 'single_screen' not in ini.read_text()

print('dual-screen ok')
