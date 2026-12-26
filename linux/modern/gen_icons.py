#!/usr/bin/env python3
"""VIEW MODERN's icons for the desktop: the app's own drawings (ModernIcons.kt's drawGlyph) as polylines.

Reads the `when (glyph)` block of shared-ui's ModernIcons.kt with a small interpreter (line, rrect, circle, path, rotate, for,
if) and writes pd_modern_icons_gen.h / .c beside this file: every shape a filled or stroked polyline on the 24-unit grid, in
1/100 units, curves flattened. pd_modern.c draws them at any size. Run it after changing a glyph; --check fails while the
files are stale (make gen-check).
"""
import math
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, '..', '..')
SRC = os.path.join(ROOT, 'shared-ui/src/commonMain/kotlin/com/pokedaisy/app/companion/ui/ModernIcons.kt')

# ---- tokens ----
TOKEN = re.compile(r'\s+|//[^\n]*|(\d+\.\d+f?|\d+f?|[A-Za-z_][\w.]*|->|==|[-+*/%(){},;=:\[\]])')


def tokens(text):
    out, at = [], 0
    while at < len(text):
        m = TOKEN.match(text, at)
        if not m:
            raise SystemExit('gen_icons: cannot read %r' % text[at:at + 40])
        if m.group(1):
            out.append(m.group(1))
        elif '\n' in m.group(0) or m.group(0).startswith('//'):
            out.append('\n')
        at = m.end()
    return out


class Shapes:
    """What a glyph draws: (kind, width, alpha, closed, points)."""

    def __init__(self):
        self.out = []
        self.turn = []

    def at(self, x, y):
        for deg, cx, cy in reversed(self.turn):
            a = math.radians(deg)
            dx, dy = x - cx, y - cy
            x, y = cx + dx * math.cos(a) - dy * math.sin(a), cy + dx * math.sin(a) + dy * math.cos(a)
        return x, y

    def add(self, fill, w, pts, closed=False, alpha=1.0):
        self.out.append((fill, w, alpha, closed, [self.at(*p) for p in pts]))

    def line(self, x0, y0, x1, y1, w=2.0):
        self.add(False, w, [(x0, y0), (x1, y1)])

    def circle(self, x, y, r, fill=True, sw=2.0):
        n = 40 if r > 4 else 24
        self.add(fill, sw, [(x + r * math.cos(2 * math.pi * i / n), y + r * math.sin(2 * math.pi * i / n)) for i in range(n)], True)

    def rrect(self, x, y, w, h, r, fill=True, sw=2.0):
        r = min(r, w / 2, h / 2)
        pts = []
        for cx, cy, a0 in ((x + w - r, y + r, -90), (x + w - r, y + h - r, 0), (x + r, y + h - r, 90), (x + r, y + r, 180)):
            pts += [(cx + r * math.cos(math.radians(a0 + 15 * i)), cy + r * math.sin(math.radians(a0 + 15 * i))) for i in range(7)]
        self.add(fill, sw, pts, True)

    def arc(self, x, y, size, start, sweep, w):
        r, cx, cy = size / 2, x + size / 2, y + size / 2
        n = max(2, int(abs(sweep) / 8))
        self.add(False, w, [(cx + r * math.cos(math.radians(start + sweep * i / n)), cy + r * math.sin(math.radians(start + sweep * i / n)))
                            for i in range(n + 1)])


class Reader:
    def __init__(self, toks, glyph):
        self.t, self.i, self.glyph, self.env, self.s = toks, 0, glyph, {}, Shapes()
        self.run = True
        self.path = None

    def peek(self):
        while self.i < len(self.t) and self.t[self.i] in ('\n', ';'):
            self.i += 1
        return self.t[self.i] if self.i < len(self.t) else None

    def next(self, want=None):
        tok = self.peek()
        if want is not None and tok != want:
            raise SystemExit('gen_icons: %s: wanted %r, got %r near %r' % (self.glyph, want, tok, self.t[self.i:self.i + 12]))
        self.i += 1
        return tok

    # expressions: + - * % and names
    def expr(self):
        v = self.term()
        while self.i < len(self.t) and self.t[self.i] in '+-' and self.t[self.i] != '\n':
            op = self.next()
            r = self.term()
            v = v + r if op == '+' else v - r
        return v

    def term(self):
        v = self.atom()
        while self.i < len(self.t) and self.t[self.i] in ('*', '/', '%'):
            op = self.next()
            r = self.atom()
            v = v * r if op == '*' else v / r if op == '/' else v % r
        return v

    def atom(self):
        tok = self.next()
        if tok == '-':
            return -self.atom()
        if tok == '(':
            v = self.expr()
            self.next(')')
            return v
        if tok in ('true', 'false'):
            return tok == 'true'
        if re.match(r'\d', tok):
            return float(tok.rstrip('f'))
        if tok == 'glyph':
            self.next('==')
            return self.next().split('.')[-1] == self.glyph
        if tok in self.env:
            return self.env[tok]
        if tok == 'p':
            return self.args()[0]
        raise SystemExit('gen_icons: %s: unknown %r' % (self.glyph, tok))

    def args(self):
        self.next('(')
        pos, named = [], {}
        while self.peek() != ')':
            name = None
            if self.t[self.i + 1:self.i + 2] == ['='] and re.match(r'[a-z]', self.t[self.i]):
                name = self.next()
                self.next('=')
            v = self.expr()
            if name:
                named[name] = v
            else:
                pos.append(v)
            if self.peek() == ',':
                self.next()
        self.next(')')
        return pos, named

    def block(self):
        """A braced block or one statement."""
        if self.peek() == '{':
            self.next('{')
            while self.peek() != '}':
                self.statement()
            self.next('}')
        else:
            self.statement()

    def statement(self):
        tok = self.next()
        if tok == 'val':
            name = self.next()
            self.next('=')
            self.env[name] = self.expr()
        elif tok == 'if':
            self.next('(')
            yes = self.expr()
            self.next(')')
            was = self.run
            self.run = was and yes
            self.block()
            self.run = was
            if self.peek() == 'else':
                self.next()
                self.run = was and not yes
                self.block()
                self.run = was
        elif tok == 'for':
            self.next('(')
            if self.peek() == '(':
                self.next('(')
                a = self.next()
                self.next(',')
                b = self.next()
                self.next(')')
                self.next('in')
                self.next('listOf')
                self.next('(')
                pairs = []
                while self.peek() != ')':
                    x = self.expr()
                    self.next('to')
                    pairs.append((x, self.expr()))
                    if self.peek() == ',':
                        self.next()
                self.next(')')
                values = [{a: x, b: y} for x, y in pairs]
            else:
                a = self.next()
                self.next('in')
                lo = int(self.expr())
                self.next('until')
                values = [{a: float(k)} for k in range(lo, int(self.expr()))]
            self.next(')')
            start = self.i
            for v in values:
                self.env.update(v)
                self.i = start
                self.block()
        elif tok in ('line', 'circle', 'rrect'):
            pos, named = self.args()
            if self.run:
                getattr(self.s, tok)(*pos, **named)
        elif tok == 'rotate':
            self.next('(')
            deg = self.expr()
            self.next(',')
            self.next('p')
            (cx, cy), _ = self.args()
            self.next(')')
            self.s.turn.append((deg, cx, cy))
            self.block()
            self.s.turn.pop()
        elif tok == 'path':
            pos, named = ([], {}) if self.peek() == '{' else self.args()
            self.path, self.closed = [], False
            self.block()
            if self.run and self.path:
                fill = named.get('fill', False)
                self.s.add(fill, named.get('sw', 2.0), self.path, self.closed or fill)
            self.path = None
        elif tok in ('m', 'l'):
            (x, y), _ = self.args()
            self.path.append((x, y))
        elif tok == 'q':
            (cx, cy, x, y), _ = self.args()
            x0, y0 = self.path[-1]
            for k in range(1, 9):
                t = k / 8
                self.path.append(((1 - t) ** 2 * x0 + 2 * t * (1 - t) * cx + t * t * x, (1 - t) ** 2 * y0 + 2 * t * (1 - t) * cy + t * t * y))
        elif tok == 'close':
            self.next('(')
            self.next(')')
            self.closed = True
        else:
            raise SystemExit('gen_icons: %s: unknown statement %r near %r' % (self.glyph, tok, self.t[self.i:self.i + 12]))


# The few drawn with calls of their own (arcs, computed points): written out here after ModernIcons.kt's.
def by_hand(glyph):
    s = Shapes()
    if glyph == 'REFRESH':
        s.arc(4.5, 4.5, 15, -60, 290, 2.4)
        a = math.radians(-60)
        x, y = 12 + 7.5 * math.cos(a), 12 + 7.5 * math.sin(a)
        s.add(False, 2.4, [(x + 3.6, y - 1.6), (x, y), (x - 0.6, y - 4)])
    elif glyph == 'ROTATE':
        s.arc(4.5, 4.5, 15, 200, 260, 2.4)
        s.add(False, 2.4, [(3.5, 5), (4.6, 9.6), (9.2, 8.4)])
    elif glyph in ('STAR', 'STAR_OUTLINE'):
        pts = []
        for i in range(10):
            r, a = (10 if i % 2 == 0 else 4.2), math.radians(-90 + i * 36)
            pts.append((12 + r * math.cos(a), 12.6 + r * math.sin(a)))
        s.add(glyph == 'STAR', 2.0, pts, True)
    elif glyph == 'PARTY':
        s.circle(12, 12, 8.5, fill=False)
        s.line(3.8, 12, 8.6, 12)
        s.line(15.4, 12, 20.2, 12)
        s.circle(12, 12, 3, fill=False, sw=2)
        s.add(True, 0, [(12 + 8.5 * math.cos(math.radians(180 + 9 * i)), 12 + 8.5 * math.sin(math.radians(180 + 9 * i))) for i in range(21)], True, 0.35)
    else:
        return None
    return s


def generate():
    text = open(SRC, encoding='utf-8').read()
    names = []
    enum = text[text.index('enum class ModernGlyph'):text.index('companion object')]
    for m in re.finditer(r'^\s{4}([A-Z_]+)\((?:Color\(0xFF([0-9A-F]{6})\), Color\(0xFF([0-9A-F]{6})\)|Color\.Unspecified, Color\.Unspecified)\)', enum, re.M):
        names.append((m.group(1), m.group(2), m.group(3)))
    body = text[text.index('when (glyph) {', text.index('fun DrawScope.drawGlyph')) + len('when (glyph) {'):]
    body = body[:body.index('\n    }\n}\n')]
    # Each branch: "ModernGlyph.A, ModernGlyph.B -> ..." at 8 spaces.
    marks = list(re.finditer(r'^ {8}((?:ModernGlyph\.[A-Z_]+(?:, )?)+) -> ', body, re.M))
    code = {}
    for i, m in enumerate(marks):
        end = marks[i + 1].start() if i + 1 < len(marks) else len(body)
        for g in re.findall(r'ModernGlyph\.([A-Z_]+)', m.group(1)):
            code[g] = body[m.end():end]
    points, shapes, glyphs = [], [], []
    for name, top, low in names:
        s = by_hand(name)
        if s is None:
            if name not in code:
                raise SystemExit('gen_icons: no drawing for ' + name)
            r = Reader(tokens(code[name]), name)
            r.block()
            if r.peek() is not None:
                raise SystemExit('gen_icons: %s: left over %r' % (name, r.t[r.i:r.i + 8]))
            s = r.s
        first = len(shapes)
        for fill, w, alpha, closed, pts in s.out:
            shapes.append((len(points), len(pts), 0 if fill else round(w * 100), round(alpha * 255), 1 if closed else 0))
            points += [(round(x * 100), round(y * 100)) for x, y in pts]
        glyphs.append((name, first, len(shapes) - first, int(top, 16) if top else 0, int(low, 16) if low else 0))
    head = '// Generated by linux/modern/gen_icons.py from the app\'s ModernIcons.kt. Do not edit.\n'
    h = head + '#ifndef PD_MODERN_ICONS_GEN_H\n#define PD_MODERN_ICONS_GEN_H\n\n#include <stdint.h>\n\nenum pd_glyph_id {\n'
    h += ''.join('    PD_GLYPH_%s,\n' % g[0] for g in glyphs)
    h += '    PD_GLYPHS\n};\n// A shape of a glyph: points [first, first + count) of pd_icon_points, 1/100 of the 24-unit grid; width 0 = filled.\n'
    h += 'struct pd_icon_shape {\n    uint16_t first, count, width;\n    uint8_t alpha, closed;\n};\n'
    h += '// A glyph\'s shapes and its tile\'s colours, top and bottom (0 = none of its own).\n'
    h += 'struct pd_icon_glyph {\n    uint16_t first, count;\n    uint32_t top, low;\n};\n'
    h += 'extern const int16_t pd_icon_points[][2];\nextern const struct pd_icon_shape pd_icon_shapes[];\nextern const struct pd_icon_glyph pd_icon_glyphs[PD_GLYPHS];\n\n#endif\n'
    c = head + '#include "pd_modern_icons_gen.h"\n\nconst int16_t pd_icon_points[][2] = {\n'
    for i in range(0, len(points), 10):
        c += '    ' + ' '.join('{%d,%d},' % p for p in points[i:i + 10]) + '\n'
    c += '};\n\nconst struct pd_icon_shape pd_icon_shapes[] = {\n'
    for i in range(0, len(shapes), 5):
        c += '    ' + ' '.join('{%d,%d,%d,%d,%d},' % s for s in shapes[i:i + 5]) + '\n'
    c += '};\n\nconst struct pd_icon_glyph pd_icon_glyphs[PD_GLYPHS] = {\n'
    c += ''.join('    {%d, %d, 0x%06X, 0x%06X}, // %s\n' % (f, n, t, lo, name) for name, f, n, t, lo in glyphs) + '};\n'
    return {'pd_modern_icons_gen.h': h, 'pd_modern_icons_gen.c': c}


def main():
    stale = False
    for name, text in generate().items():
        path = os.path.join(HERE, name)
        old = open(path, encoding='utf-8').read() if os.path.exists(path) else None
        if old == text:
            continue
        if '--check' in sys.argv:
            print('stale: linux/modern/%s (run python3 linux/modern/gen_icons.py)' % name)
            stale = True
        else:
            open(path, 'w', encoding='utf-8').write(text)
    sys.exit(1 if stale else 0)


if __name__ == '__main__':
    main()
