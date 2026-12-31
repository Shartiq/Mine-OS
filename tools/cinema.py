"""Generate the projector cinema: textures, block models, states, recipes and loot (Python 3, no packages).
Run from the repository root: python tools/cinema.py"""
import json, math, random, struct, zlib
from pathlib import Path

root = Path('src/main/resources')
assets = root / 'assets/pixelpc'
data = root / 'data/pixelpc'

def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + '\n', encoding='utf8', newline='\n')

# ---------------------------------------------------------------- textures

class Image:
    def __init__(self, size=64, color=(0, 0, 0, 0)):
        self.n = size
        self.p = [[tuple(color) if len(color) == 4 else (*color, 255) for _ in range(size)] for _ in range(size)]
    def set(self, x, y, c, a=1.0):
        if 0 <= x < self.n and 0 <= y < self.n:
            if len(c) == 3: c = (*c, 255)
            o = self.p[y][x]
            self.p[y][x] = tuple(round(o[i] + (c[i] - o[i]) * a) for i in range(3)) + (max(o[3], c[3]),)
    def rect(self, x, y, w, h, c, a=1.0):
        for j in range(y, y + h):
            for i in range(x, x + w): self.set(i, j, c, a)
    def gradient(self, x, y, w, h, top, low):
        for j in range(h):
            t = j / max(1, h - 1)
            self.rect(x, y + j, w, 1, tuple(round(top[k] + (low[k] - top[k]) * t) for k in range(3)))
    def grain(self, amount, seed=1, box=None):
        rng = random.Random(seed)
        x0, y0, w, h = box or (0, 0, self.n, self.n)
        for j in range(y0, y0 + h):
            for i in range(x0, x0 + w):
                o = self.p[j][i]
                d = rng.randint(-amount, amount)
                self.p[j][i] = tuple(max(0, min(255, v + d)) for v in o[:3]) + (o[3],)
    def ring(self, cx, cy, r0, r1, c, light=0.0):
        # Antialiased ring, lit from the upper left.
        for y in range(self.n):
            for x in range(self.n):
                dx, dy = x + .5 - cx, y + .5 - cy
                r = math.hypot(dx, dy)
                a = min(1, max(0, r1 - r + .5)) * min(1, max(0, r - r0 + .5))
                if a <= 0: continue
                k = 1 + light * (-(dx + dy) / (r + 1e-6) / 1.414)
                self.set(x, y, tuple(max(0, min(255, round(v * k))) for v in c), a if self.p[y][x][3] else (1 if a > .5 else 0))
    def save(self, name):
        raw = b''.join(b'\0' + bytes(v for px in row for v in px) for row in self.p)
        def chunk(k, d): return struct.pack('>I', len(d)) + k + d + struct.pack('>I', zlib.crc32(k + d))
        path = assets / (f'textures/{name}.png' if '/' in name else f'textures/block/cinema/{name}.png')
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', self.n, self.n, 8, 6, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))

INK, COAL, SLATE, STEEL = (17, 19, 25), (28, 31, 40), (46, 51, 64), (88, 96, 114)
AQUA, VIOLET, COPPER = (92, 226, 214), (142, 116, 255), (214, 142, 88)

def shell(name, base=SLATE, seed=1):
    im = Image(64, base)
    im.gradient(0, 0, 64, 64, tuple(min(255, c + 10) for c in base), tuple(max(0, c - 8) for c in base))
    im.grain(2, seed)
    im.rect(0, 0, 64, 1, tuple(min(255, c + 26) for c in base))
    im.rect(0, 63, 64, 1, tuple(max(0, c - 18) for c in base))
    return im

def textures():
    shell('shell').save('shell')
    shell('coal', COAL, 2).save('coal')
    shell('ink', INK, 3).save('ink')
    Image(16, STEEL).save('steel')
    Image(4, (255, 255, 255)).save('misc/cinema_white')
    im = shell('front', COAL, 4)
    # Intake: slats with light upper edges, and the name plate.
    im.rect(4, 14, 30, 36, INK)
    for y in range(15, 49, 4):
        im.rect(5, y, 28, 2, SLATE); im.rect(5, y, 28, 1, STEEL, .55)
    im.rect(4, 13, 30, 1, STEEL, .35); im.rect(4, 50, 30, 1, (8, 9, 12))
    for i, w in enumerate((3, 1, 3, 2, 1, 3, 2)): im.rect(5 + i * 4, 55, w, 2, AQUA if i == 0 else STEEL, .9)
    im.save('front')
    im = shell('side', SLATE, 5)
    for x in range(10, 54, 5):
        im.rect(x, 20, 3, 26, INK); im.rect(x + 3, 20, 1, 26, STEEL, .4)
    im.rect(4, 56, 56, 1, AQUA, .5)
    im.save('side')
    im = shell('back', COAL, 6)
    # Connectors: power, two HDMI, network, audio.
    im.rect(5, 24, 13, 15, INK); im.rect(6, 25, 11, 13, (36, 39, 48)); [im.rect(x, y, 2, 3, STEEL) for x, y in ((8, 28), (13, 28), (10, 33))]
    for x in (23, 34): im.rect(x, 26, 9, 5, INK); im.rect(x + 1, 27, 7, 3, STEEL, .5)
    im.rect(23, 34, 8, 7, INK); im.rect(24, 36, 6, 4, (70, 76, 92)); im.rect(24, 34, 2, 1, (120, 230, 120)); im.rect(28, 34, 2, 1, (240, 190, 90))
    for x, c in ((36, (90, 200, 120)), (41, (235, 110, 120)), (46, (110, 160, 240))): im.ring(x + 1.5, 37.5, 0, 2.4, c); im.ring(x + 1.5, 37.5, 0, 1, INK)
    for y in range(12, 50, 4): im.rect(52, y, 8, 2, INK)
    im.save('back')
    im = shell('top', SLATE, 7)
    # Control pad, seams and a small logo.
    im.rect(3, 3, 58, 58, tuple(c + 7 for c in SLATE), .6)
    for x, y, w, h in ((3, 3, 58, 1), (3, 60, 58, 1), (3, 3, 1, 58), (60, 3, 1, 58)): im.rect(x, y, w, h, INK, .55)
    im.ring(17, 44, 5.5, 8.5, INK); im.ring(17, 44, 6, 8, STEEL, .3); im.ring(17, 44, 0, 3, AQUA)
    for x, y in ((32, 41), (39, 41), (46, 41), (32, 47), (39, 47), (46, 47)): im.rect(x, y, 5, 3, INK); im.rect(x, y, 5, 1, STEEL, .7)
    im.rect(8, 10, 5, 5, AQUA); im.rect(14, 10, 5, 5, VIOLET); im.rect(8, 16, 5, 5, VIOLET); im.rect(14, 16, 5, 5, AQUA, .6)
    im.save('top')
    for lit in (False, True):
        im = Image(64)
        im.ring(32, 32, 0, 31, (10, 12, 20))
        im.ring(32, 32, 27, 31, STEEL, .5)
        im.ring(32, 32, 23, 27, (20, 23, 32), .3)
        if lit:
            for r, c in ((23, (54, 96, 190)), (18, (96, 160, 245)), (13, (170, 214, 255)), (8, (240, 250, 255))): im.ring(32, 32, 0, r, c)
        else:
            for r, c in ((23, (24, 27, 58)), (18, (34, 40, 86)), (12, (22, 26, 60)), (7, (12, 14, 34))): im.ring(32, 32, 0, r, c)
            im.ring(24, 23, 0, 4, (150, 170, 235)); im.ring(41, 42, 0, 2.4, (96, 84, 170))
        im.save('lens_on' if lit else 'lens')
        led = Image(16, AQUA if lit else (196, 58, 66)); led.rect(4, 4, 8, 8, (225, 255, 250) if lit else (255, 140, 140)); led.save('led_on' if lit else 'led')
    im = Image(16, (40, 44, 56))
    for x in range(0, 16, 2): im.rect(x, 0, 1, 16, (70, 76, 94))
    im.save('knurl')
    # Dark walnut with vertical grain.
    rng = random.Random(9); im = Image(64, (74, 50, 38))
    phase = [rng.random() * 6 for _ in range(4)]
    for y in range(64):
        for x in range(64):
            w = math.sin(x * .55 + 1.6 * math.sin(y * .045 + phase[0]) + phase[1]) + .6 * math.sin(x * 1.7 + .9 * math.sin(y * .08 + phase[2]))
            im.set(x, y, tuple(max(0, min(255, round(c + w * 7 + rng.randint(-2, 2)))) for c in (74, 50, 38)))
    for x in (0, 63): im.rect(x, 0, 1, 64, (46, 31, 24), .7)
    im.save('walnut')
    im = shell('baffle', INK, 10); im.save('baffle')
    # Drivers: surround, cone with ribs, dust cap.
    def driver(name, cone, cap, metal=False):
        im = Image(64)
        im.ring(32, 32, 0, 31.5, (24, 26, 33), .25)
        im.ring(32, 32, 29, 31.5, COPPER if metal else STEEL, .45)
        im.ring(32, 32, 23, 29, (30, 32, 40), .5); im.ring(32, 32, 25, 27, (46, 49, 60), .6)
        for r in range(23, 8, -1): im.ring(32, 32, 0, r, tuple(round(c * (.55 + .45 * r / 23)) for c in cone), -.22)
        for r in (20, 16, 12): im.ring(32, 32, r - .5, r + .3, tuple(round(c * .6) for c in cone))
        im.ring(32, 32, 0, 8.5, cap, .55); im.ring(29, 29, 0, 2.2, tuple(min(255, c + 60) for c in cap))
        for k in range(8):
            a = k * math.pi / 4 + .39
            im.ring(32 + 30 * math.cos(a), 32 + 30 * math.sin(a), 0, 1.1, (12, 13, 17))
        im.save(name)
    driver('woofer', (62, 66, 80), COPPER, True)
    driver('mid', (76, 70, 104), (120, 130, 150))
    im = Image(64); im.ring(32, 32, 0, 31.5, INK); im.ring(32, 32, 27, 31.5, STEEL, .5); im.ring(32, 32, 0, 24, (20, 22, 29)); im.ring(32, 32, 0, 15, COPPER, .5); im.ring(27, 27, 0, 4, (255, 214, 172)); im.save('tweeter')
    im = Image(32, (12, 13, 17)); im.ring(16, 16, 0, 9, (3, 3, 5)); im.ring(16, 16, 9, 11, STEEL, .4); im.save('port')
    # Cloth: matte white with a fine weave. The back is dark and light tight.
    rng = random.Random(4); im = Image(64, (232, 234, 238))
    for y in range(64):
        for x in range(64): im.set(x, y, tuple(c - (3 if (x + y) % 2 else 0) - rng.randint(0, 2) for c in (232, 234, 238)))
    im.save('cloth')
    im = Image(64, (30, 32, 40))
    for y in range(64):
        for x in range(64): im.set(x, y, tuple(c - (4 if (x // 2 + y // 2) % 2 else 0) - rng.randint(0, 2) for c in (32, 34, 43)))
    im.save('cloth_back')
    im = shell('frame', (20, 21, 27), 11); im.save('frame')
    im = shell('remote', COAL, 12); im.save('remote')

# ---------------------------------------------------------------- models

SIDES = ('north', 'south', 'east', 'west', 'up', 'down')
def cube(a, b, tex, faces=None, rotation=None, glow=0, uv=None):
    el = {'from': [round(v, 3) for v in a], 'to': [round(v, 3) for v in b], 'faces': {}}
    if rotation: el['rotation'] = rotation
    if glow: el['light_emission'] = glow
    for side in SIDES:
        t = tex
        if faces is not None:
            if side not in faces: 
                if tex is None: continue
            else: t = faces[side]
        if t is None: continue
        el['faces'][side] = {'uv': (uv or {}).get(side, [0, 0, 16, 16]), 'texture': '#' + t}
    return el
def turn(axis, angle, origin): return {'origin': [round(v, 3) for v in origin], 'axis': axis, 'angle': angle}

# A round ring along z: two crossed boxes and the same two turned by 45 degrees.
def octagon(cx, cy, r, z0, z1, tex, front=None):
    s = r * math.tan(math.pi / 8)
    out = []
    for angle in (0, 45):
        for w, h in ((s, r), (r, s)):
            out.append(cube((cx - w, cy - h, z0), (cx + w, cy + h, z1), tex, {'north': front or tex}, turn('z', angle, (cx, cy, 8)) if angle else None))
    return out
def disc(cx, cy, r, z, tex, glow=0):
    return cube((cx - r, cy - r, z), (cx + r, cy + r, z), None, {'north': tex}, glow=glow)

def model(name, elements, extra=None, display=None, particle='coal'):
    used = sorted({f['texture'][1:] for e in elements for f in e['faces'].values()})
    obj = {'parent': 'minecraft:block/block', 'ambientocclusion': False,
           'textures': {'particle': f'pixelpc:block/cinema/{particle}', **{t: f'pixelpc:block/cinema/{t}' for t in used}}, 'elements': elements}
    if display: obj['display'] = display
    write(assets / f'models/block/cinema/{name}.json', obj)

def projector(lit):
    e = []
    for x in (2.5, 12):
        for z in (3, 12.5): e.append(cube((x, 0.4, z), (x + 1.5, 1.2, z + 1.5), 'ink'))
    e.append(cube((1.75, 1.0, 2.25), (14.25, 2.0, 14.75), 'coal'))
    e.append(cube((1.5, 2.0, 2.0), (14.5, 6.0, 15.0), 'shell', {'north': 'front', 'south': 'back', 'east': 'side', 'west': 'side'}))
    e.append(cube((1.75, 6.0, 2.25), (14.25, 6.45, 14.75), 'coal'))
    e.append(cube((2.25, 6.45, 2.75), (13.75, 7.0, 14.25), 'shell', {'up': 'top'}))
    # Side fins catch a little light and break the box.
    for x0, x1 in ((1.2, 1.5), (14.5, 14.8)):
        for y in (2.6, 5.2): e.append(cube((x0, y, 3), (x1, y + .35, 14), 'steel'))
    cx, cy = 10.5, 4.0
    e += octagon(cx, cy, 2.55, 1.55, 2.0, 'coal')
    e += octagon(cx, cy, 2.25, 0.95, 1.55, 'knurl', 'coal')
    e += octagon(cx, cy, 1.95, 0.7, 0.95, 'steel')
    e.append(disc(cx, cy, 1.72, 0.68, 'lens_on' if lit else 'lens', 15 if lit else 0))
    e.append(cube((12.9, 2.45, 1.86), (13.7, 2.85, 2.0), 'led_on' if lit else 'led', glow=15 if lit else 6))
    # Focus wheel in a slot on top.
    e.append(cube((8.9, 6.9, 3.4), (12.1, 7.05, 5.4), 'ink'))
    e.append(cube((9.4, 6.6, 3.6), (11.6, 7.45, 5.2), 'knurl'))
    # A strip of light along the lid.
    e.append(cube((2.6, 6.98, 13.2), (7.6, 7.06, 13.6), 'led_on' if lit else 'ink', glow=12 if lit else 0))
    return e

def flip(elements, height=13):
    out = []
    for el in elements:
        n = json.loads(json.dumps(el))
        n['from'][1], n['to'][1] = round(height - el['to'][1], 3), round(height - el['from'][1], 3)
        f = el['faces']
        n['faces'] = {{'up': 'down', 'down': 'up'}.get(k, k): dict(v) for k, v in f.items()}
        for k, v in n['faces'].items():
            if k not in ('up', 'down'):
                u0, v0, u1, v1 = v['uv']; v['uv'] = [u0, v1, u1, v0]
        if 'rotation' in n:
            n['rotation']['origin'][1] = round(height - n['rotation']['origin'][1], 3)
            n['rotation']['angle'] = -n['rotation']['angle']
        out.append(n)
    return out

def ceiling(lit):
    e = flip(projector(lit))
    e.append(cube((5.0, 15.2, 5.0), (11.0, 16.0, 11.0), 'coal'))
    e.append(cube((5.6, 14.9, 5.6), (10.4, 15.2, 10.4), 'steel'))
    e.append(cube((7.3, 12.8, 7.3), (8.7, 14.9, 8.7), 'steel'))
    e.append(cube((3.5, 12.6, 7.4), (12.5, 13.0, 8.6), 'coal')); e.append(cube((7.4, 12.6, 3.5), (8.6, 13.0, 12.5), 'coal'))
    return e

def driver(cx, cy, r, z, tex):
    return octagon(cx, cy, r * .98, z - .28, z, 'coal') + [disc(cx, cy, r * .93, z - .3, tex)]

def tower(half, lit):
    e = []
    if half == 'lower':
        e.append(cube((2.5, .5, 2.5), (13.5, 1.5, 14.5), 'ink'))
        for x in (2.9, 12.1):
            for z in (2.9, 13.1): e.append(cube((x, 0, z), (x + 1, .5, z + 1), 'steel'))
        e.append(cube((3.75, 1.5, 3.75), (12.25, 16, 13.5), 'walnut'))
        e.append(cube((4.0, 1.75, 3.5), (12.0, 16, 3.75), 'baffle'))
        e += driver(8, 5.7, 3.45, 3.5, 'woofer') + driver(8, 12.6, 3.0, 3.5, 'woofer')
        e.append(cube((7.6, 1.9, 3.36), (8.4, 2.2, 3.5), 'led_on' if lit else 'ink', glow=14 if lit else 0))
        e.append(disc(8, 5, 2.2, 13.52, 'port')); e[-1]['faces'] = {'south': {'uv': [0, 0, 16, 16], 'texture': '#port'}}
    else:
        e.append(cube((3.75, 0, 3.75), (12.25, 13.5, 13.5), 'walnut'))
        e.append(cube((4.0, 0, 3.5), (12.0, 13.25, 3.75), 'baffle'))
        e.append(cube((4.1, 13.5, 4.1), (11.9, 13.9, 13.1), 'ink'))
        e += driver(8, 3.1, 2.3, 3.5, 'mid') + driver(8, 8.1, 1.35, 3.5, 'tweeter') + driver(8, 11.2, .95, 3.5, 'tweeter')
    return e

def center(lit):
    e = [cube((0.25, .4, 5.25), (15.75, 6.25, 12), 'walnut'), cube((0.5, .65, 5.0), (15.5, 6.0, 5.25), 'baffle'), cube((1.5, 0, 6), (3, .4, 11), 'ink'), cube((13, 0, 6), (14.5, .4, 11), 'ink')]
    e += driver(3.2, 3.3, 2.3, 5.0, 'mid') + driver(12.8, 3.3, 2.3, 5.0, 'mid') + driver(8, 4.0, 1.4, 5.0, 'tweeter')
    e.append(cube((7.6, 1.2, 4.88), (8.4, 1.5, 5.0), 'led_on' if lit else 'ink', glow=14 if lit else 0))
    return e

def surround(lit):
    e = [cube((6, 6, 15), (10, 10, 16), 'steel'), cube((4.25, 2.75, 9.5), (11.75, 13.25, 15), 'walnut'), cube((4.5, 3.0, 9.2), (11.5, 13.0, 9.5), 'baffle')]
    e += driver(8, 6.2, 2.7, 9.2, 'mid') + driver(8, 11.0, 1.4, 9.2, 'tweeter')
    e.append(cube((7.7, 3.2, 9.08), (8.3, 3.45, 9.2), 'led_on' if lit else 'ink', glow=14 if lit else 0))
    return e

def sub(lit):
    e = [cube((1.25, 1, 1.25), (14.75, 14.75, 15.25), 'walnut'), cube((1.5, 1.25, 1.0), (14.5, 14.5, 1.25), 'baffle'), cube((1.75, 14.75, 1.75), (14.25, 15.05, 14.75), 'ink')]
    for x in (2, 12.5):
        for z in (2, 13): e.append(cube((x, 0, z), (x + 1.5, 1, z + 1.5), 'steel'))
    e += driver(8, 8.1, 5.7, 1.0, 'woofer')
    e.append(cube((12.6, 2.0, .88), (13.6, 2.4, 1.0), 'led_on' if lit else 'ink', glow=14 if lit else 0))
    return e

def panel(): return [cube((0, 0, 15), (16, 16, 16), 'cloth_back', {'north': 'cloth', 'up': 'frame', 'down': 'frame', 'east': 'frame', 'west': 'frame'})]
# Seen from the front of a north-facing screen the left side has the larger x.
EDGES = {'left': ((15, 0, 14.6), (16, 16, 16.02)), 'right': ((0, 0, 14.6), (1, 16, 16.02)), 'top': ((0, 15, 14.62), (16, 16, 16.03)), 'bottom': ((0, 0, 14.62), (16, 1, 16.03))}
def edge(name): return [cube(*EDGES[name], 'frame')]
def legs(): return [cube((6.6, 0, 10), (9.4, .7, 16), 'frame'), cube((7.4, .7, 12.4), (8.6, 1.5, 14.7), 'steel')]

def remote():
    e = [cube((5.6, 0, 1.5), (10.4, 1.1, 14.5), 'remote'), cube((5.9, 1.1, 1.8), (10.1, 1.35, 14.2), 'ink')]
    e.append(cube((7.2, 1.35, 2.4), (8.8, 1.6, 4.0), 'led_on', glow=8))
    e += [cube((6.5, 1.35, 5.2), (9.5, 1.55, 8.2), 'steel'), cube((7.4, 1.5, 6.1), (8.6, 1.7, 7.3), 'ink')]
    for z in (9.2, 10.8, 12.4):
        for x in (6.4, 8.4): e.append(cube((x, 1.35, z), (x + 1.2, 1.55, z + 1), 'knurl'))
    return e

BLOCK = lambda s, y=0: {'gui': {'rotation': [24, 210, 0], 'translation': [0, y, 0], 'scale': [s] * 3}, 'ground': {'translation': [0, 3, 0], 'scale': [.35] * 3},
    'fixed': {'rotation': [0, 180, 0], 'scale': [.6] * 3}, 'thirdperson_righthand': {'rotation': [70, 45, 0], 'translation': [0, 2.5, 0], 'scale': [.4] * 3},
    'firstperson_righthand': {'rotation': [0, 135, 0], 'translation': [0, 2, 0], 'scale': [.45] * 3}, 'firstperson_lefthand': {'rotation': [0, 315, 0], 'translation': [0, 2, 0], 'scale': [.45] * 3}}

def item(name, target): write(assets / f'items/{name}.json', {'model': {'type': 'minecraft:model', 'model': f'pixelpc:block/cinema/{target}'}})
def loot(name, conditions=()):
    entry = {'type': 'minecraft:item', 'name': f'pixelpc:{name}'}
    if conditions: entry['conditions'] = list(conditions)
    write(data / f'loot_table/blocks/{name}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [entry], 'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
def recipe(name, pattern, key, count=1):
    write(data / f'recipe/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': pattern, 'key': key, 'result': {'id': f'pixelpc:{name}', 'count': count}})
YAW = {'north': 0, 'east': 90, 'south': 180, 'west': 270}

def models():
    for lit in (False, True):
        s = '_on' if lit else ''
        model('projector' + s, projector(lit), display=BLOCK(.86, 3)); model('projector_ceiling' + s, ceiling(lit))
        model('tower_lower' + s, tower('lower', lit)); model('center' + s, center(lit), display=BLOCK(.7, 3))
        model('surround' + s, surround(lit), display=BLOCK(.95)); model('sub' + s, sub(lit), display=BLOCK(.62))
    model('tower_upper', tower('upper', False))
    # The item shows both halves of the tower.
    both = tower('lower', False)
    for el in tower('upper', False):
        el['from'][1] += 16; el['to'][1] += 16
        if 'rotation' in el: el['rotation']['origin'][1] += 16
        both.append(el)
    model('tower_item', both, display=BLOCK(.46, -3))
    model('screen', panel(), particle='cloth')
    for name in EDGES: model('screen_' + name, edge(name), particle='frame')
    model('screen_legs', legs(), particle='frame')
    model('screen_item', panel() + sum((edge(n) for n in EDGES), []), display=BLOCK(.68), particle='cloth')
    grip = {'gui': {'rotation': [58, 0, 38], 'translation': [0, -.5, 0], 'scale': [1.15] * 3}, 'ground': {'translation': [0, 2, 0], 'scale': [.5] * 3}, 'fixed': {'rotation': [90, 0, 0], 'scale': [.9] * 3},
        'thirdperson_righthand': {'rotation': [20, 0, 0], 'translation': [0, 3, 1], 'scale': [.5] * 3}, 'thirdperson_lefthand': {'rotation': [20, 0, 0], 'translation': [0, 3, 1], 'scale': [.5] * 3},
        'firstperson_righthand': {'rotation': [28, 4, 0], 'translation': [0, 3.4, 0], 'scale': [.62] * 3}, 'firstperson_lefthand': {'rotation': [28, -4, 0], 'translation': [0, 3.4, 0], 'scale': [.62] * 3}}
    model('remote', remote(), display=grip)
    write(assets / 'blockstates/projector.json', {'variants': {f'facing={f},hanging={str(h).lower()},lit={str(l).lower()}': {'model': f"pixelpc:block/cinema/projector{'_ceiling' if h else ''}{'_on' if l else ''}", 'y': y}
        for f, y in YAW.items() for h in (False, True) for l in (False, True)}})
    for name in ('center', 'surround', 'sub'):
        write(assets / f'blockstates/cinema_{name}.json', {'variants': {f'facing={f},lit={str(l).lower()}': {'model': f"pixelpc:block/cinema/{name}{'_on' if l else ''}", 'y': y} for f, y in YAW.items() for l in (False, True)}})
    write(assets / 'blockstates/cinema_tower.json', {'variants': {f'facing={f},half={h},lit={str(l).lower()}': {'model': f"pixelpc:block/cinema/tower_{h}{'_on' if l and h == 'lower' else ''}", 'y': y}
        for f, y in YAW.items() for h in ('lower', 'upper') for l in (False, True)}})
    parts = []
    for f, y in YAW.items():
        parts.append({'when': {'facing': f}, 'apply': {'model': 'pixelpc:block/cinema/screen', 'y': y}})
        for name in EDGES: parts.append({'when': {'facing': f, name: 'false'}, 'apply': {'model': f'pixelpc:block/cinema/screen_{name}', 'y': y}})
        parts.append({'when': {'facing': f, 'legs': 'true'}, 'apply': {'model': 'pixelpc:block/cinema/screen_legs', 'y': y}})
    write(assets / 'blockstates/cinema_screen.json', {'multipart': parts})
    for name, target in (('projector', 'projector'), ('cinema_screen', 'screen_item'), ('cinema_tower', 'tower_item'), ('cinema_center', 'center'), ('cinema_surround', 'surround'), ('cinema_sub', 'sub'), ('cinema_remote', 'remote')): item(name, target)

def content():
    for name in ('projector', 'cinema_screen', 'cinema_center', 'cinema_surround', 'cinema_sub'): loot(name)
    loot('cinema_tower', [{'condition': 'minecraft:block_state_property', 'block': 'pixelpc:cinema_tower', 'properties': {'half': 'lower'}}])
    recipe('cinema_screen', ['SSS', 'WWW', 'SBS'], {'S': 'minecraft:stick', 'W': 'minecraft:white_wool', 'B': 'minecraft:black_dye'}, 12)
    recipe('projector', ['IDI', 'ALR', 'ICI'], {'I': 'minecraft:iron_ingot', 'D': 'minecraft:daylight_detector', 'A': 'minecraft:amethyst_shard', 'L': 'minecraft:redstone_lamp', 'R': 'minecraft:redstone', 'C': 'minecraft:comparator'})
    wood = '#minecraft:planks'
    recipe('cinema_tower', ['PNP', 'PCP', 'PNP'], {'P': wood, 'N': 'minecraft:note_block', 'C': 'minecraft:copper_ingot'})
    recipe('cinema_center', ['PPP', 'NCN', 'PPP'], {'P': wood, 'N': 'minecraft:note_block', 'C': 'minecraft:copper_ingot'})
    recipe('cinema_surround', ['PCP', 'PNP'], {'P': wood, 'N': 'minecraft:note_block', 'C': 'minecraft:copper_ingot'}, 2)
    recipe('cinema_sub', ['PCP', 'CNC', 'PCP'], {'P': wood, 'N': 'minecraft:note_block', 'C': 'minecraft:copper_ingot'})
    recipe('cinema_remote', [' R ', 'ICI', ' I '], {'I': 'minecraft:iron_ingot', 'R': 'minecraft:redstone_torch', 'C': 'minecraft:comparator'})
    tags = root / 'data/minecraft/tags/block/mineable'
    path = tags / 'pickaxe.json'
    tag = json.loads(path.read_text(encoding='utf8'))
    if 'pixelpc:projector' not in tag['values']:
        tag['values'].append('pixelpc:projector'); write(path, tag)
    write(tags / 'axe.json', {'replace': False, 'values': ['pixelpc:cinema_tower', 'pixelpc:cinema_center', 'pixelpc:cinema_surround', 'pixelpc:cinema_sub']})

if __name__ == '__main__':
    textures(); models(); content()
    print('Cinema assets written')
