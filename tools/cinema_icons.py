"""Draw the icon sheet and write the font sizes of the projector panel (Python 3, Pillow).
Run from the repository root: python tools/cinema_icons.py
The cells are 48 px, eight in a row, in the order of PanelUi.Icon."""
import json, math
from pathlib import Path
from PIL import Image, ImageDraw

assets = Path('src/main/resources/assets/pixelpc')
S, N = 48, 8          # Cell size and supersampling.
W = 4.6               # Stroke width.
icons = []

class Pen:
    def __init__(self):
        self.im = Image.new('L', (S * N, S * N), 0)
        self.d = ImageDraw.Draw(self.im)
    def dot(self, x, y, r, on=255): self.d.ellipse([(x - r) * N, (y - r) * N, (x + r) * N, (y + r) * N], fill=on)
    def line(self, *points, w=W, on=255):
        p = [(x * N, y * N) for x, y in points]
        self.d.line(p, fill=on, width=round(w * N), joint='curve')
        for x, y in points: self.dot(x, y, w / 2, on)
    def poly(self, *points, on=255): self.d.polygon([(x * N, y * N) for x, y in points], fill=on)
    def arc(self, x, y, r, a, b, w=W, on=255):
        # Clockwise from the right, in degrees.
        n = max(2, int(abs(b - a) / 4))
        self.line(*[(x + r * math.cos(math.radians(a + (b - a) * i / n)), y + r * math.sin(math.radians(a + (b - a) * i / n))) for i in range(n + 1)], w=w, on=on)
    def box(self, x0, y0, x1, y1, r=4, on=255, w=None):
        if w: self.d.rounded_rectangle([(x0 - w / 2) * N, (y0 - w / 2) * N, (x1 + w / 2) * N, (y1 + w / 2) * N], (r + w / 2) * N, outline=on, width=round(w * N))
        else: self.d.rounded_rectangle([x0 * N, y0 * N, x1 * N, y1 * N], r * N, fill=on)
    def cell(self): return self.im.resize((S, S), Image.LANCZOS)

def icon(draw):
    p = Pen(); draw(p); icons.append((draw.__name__, p.cell()))

def disc(p): p.dot(24, 24, 24)
def back(p): p.line((30, 11), (17, 24), (30, 37))
def forward(p): p.line((18, 11), (31, 24), (18, 37))
def reload(p): p.arc(24, 24, 13.5, -20, 265); p.poly((40.5, 7), (40.5, 22), (26.5, 19))
def close(p): p.line((13, 13), (35, 35)); p.line((35, 13), (13, 35))
def expand(p):
    for x, y, a, b in ((9, 9, 1, 1), (39, 9, -1, 1), (9, 39, 1, -1), (39, 39, -1, -1)): p.line((x + a * 10, y), (x, y), (x, y + b * 10))
def shrink(p):
    for x, y, a, b in ((19, 19, -1, -1), (29, 19, 1, -1), (19, 29, -1, 1), (29, 29, 1, 1)): p.line((x + a * 11, y), (x, y), (x, y + b * 11))
def play(p): p.poly((15, 9), (15, 39), (39, 24)); p.line((15, 9), (15, 39), (39, 24), (15, 9), w=4)
def pause(p): p.box(12, 9, 20, 39, 2.5); p.box(28, 9, 36, 39, 2.5)
def rewind(p): p.arc(25, 26, 13.5, -90, 170); p.poly((26, 4), (26, 21), (12, 12.5))
def skip(p): p.arc(23, 26, 13.5, -90, -350); p.poly((22, 4), (22, 21), (36, 12.5))
def volume(p):
    p.poly((6, 18), (13, 18), (24, 9), (24, 39), (13, 30), (6, 30)); p.line((6, 18), (13, 18), (24, 9), (24, 39), (13, 30), (6, 30), (6, 18), w=3)
    p.arc(24, 24, 9, -42, 42, 4); p.arc(24, 24, 17, -45, 45, 4)
def mute(p):
    p.poly((6, 18), (13, 18), (24, 9), (24, 39), (13, 30), (6, 30)); p.line((6, 18), (13, 18), (24, 9), (24, 39), (13, 30), (6, 30), (6, 18), w=3)
    p.line((31, 18), (43, 30), w=4); p.line((43, 18), (31, 30), w=4)
def power(p): p.arc(24, 26, 14.5, -52, 232); p.line((24, 7), (24, 23))
def picture(p): p.box(7, 10, 41, 38, 5, w=4); p.dot(17, 19.5, 3.6); p.poly((10, 35), (20, 25), (26, 30), (33, 21), (39, 28), (39, 36), (10, 36))
def screen(p): p.box(6, 8, 42, 32, 3, w=4.4); p.line((24, 33), (24, 41)); p.line((15, 41), (33, 41))
def speaker(p): p.box(12, 6, 36, 42, 5, w=4.2); p.dot(24, 29, 7.6); p.dot(24, 29, 3, 0); p.dot(24, 14.5, 3.2)
def people(p):
    p.dot(18, 16, 7.4); p.d.pieslice([4 * N, 27 * N, 32 * N, 57 * N], 180, 360, fill=255)
    p.arc(31, 16, 6.5, -100, 100, 3.8); p.arc(30, 41, 13, -72, 0, 3.8)
def live(p): p.dot(24, 24, 4.6); p.arc(24, 24, 11.5, -48, 48, 4); p.arc(24, 24, 11.5, 132, 228, 4); p.arc(24, 24, 19.5, -48, 48, 4); p.arc(24, 24, 19.5, 132, 228, 4)
def person(p): p.dot(24, 15.5, 8.6); p.d.pieslice([8 * N, 27 * N, 40 * N, 59 * N], 180, 360, fill=255)
def search(p): p.arc(21, 21, 12, 0, 360, 4.4); p.line((30.5, 30.5), (40, 40), w=5.4)
def lock(p): p.box(10, 21, 38, 41, 4); p.arc(24, 20, 9, 180, 360, 4.4); p.dot(24, 30, 3, 0)
def eye(p):
    p.line(*[(24 + 19 * math.cos(math.radians(a)), 24 + 11.5 * math.sin(math.radians(a)) * (1 if abs(math.cos(math.radians(a))) < .98 else .7)) for a in range(0, 361, 6)], w=4); p.dot(24, 24, 6.2)
def hide(p): eye(p); p.line((9, 41), (39, 7), w=10, on=0); p.line((10, 40), (38, 8), w=4.2)
def plus(p): p.line((24, 11), (24, 37)); p.line((11, 24), (37, 24))
def minus(p): p.line((11, 24), (37, 24))
def check(p): p.line((10, 25), (20, 35), (38, 14), w=5.2)
def warning(p): p.poly((24, 8), (42, 39), (6, 39)); p.line((24, 8), (42, 39), (6, 39), (24, 8), w=4); p.line((24, 19), (24, 28), w=4, on=0); p.dot(24, 34, 2.4, 0)
def trash(p): p.line((9, 13), (39, 13), w=4); p.line((19, 8), (29, 8), w=4); p.line((13, 14), (15, 40), (33, 40), (35, 14), w=4); p.line((21, 21), (21.5, 33), w=3.4); p.line((27, 21), (26.5, 33), w=3.4)
def turn(p): p.arc(24, 24, 14, 200, 330, 4.4); p.arc(24, 24, 14, 20, 150, 4.4); p.poly((44, 12), (41, 26), (30, 17)); p.poly((4, 36), (7, 22), (18, 31))
def magic(p):
    p.line((9, 39), (28, 20), w=5.4)
    for x, y, r in ((33, 14, 9), (15, 12, 5.5), (37, 33, 5.5)): p.poly((x, y - r), (x + r * .28, y - r * .28), (x + r, y), (x + r * .28, y + r * .28), (x, y + r), (x - r * .28, y + r * .28), (x - r, y), (x - r * .28, y - r * .28))
def globe(p):
    p.arc(24, 24, 16.5, 0, 360, 3.8); p.line((8, 24), (40, 24), w=3.4)
    p.line(*[(24 + 7.5 * math.cos(math.radians(a)), 24 + 16.5 * math.sin(math.radians(a))) for a in range(0, 361, 6)], w=3.4)
def hand(p): p.dot(15, 17, 6.4); p.d.pieslice([4 * N, 27 * N, 26 * N, 53 * N], 180, 360, fill=255); p.line((27, 21), (42, 21), w=4.2); p.line((36, 14), (43, 21), (36, 28), w=4.2)
def shield(p): p.poly((24, 6), (40, 12), (39, 26), (33, 36), (24, 42), (15, 36), (9, 26), (8, 12)); p.line((16.5, 24), (22, 29.5), (32, 18), w=4.4, on=0)
def projector(p): p.box(5, 16, 43, 35, 5); p.dot(32, 25.5, 6.8, 0); p.dot(32, 25.5, 3.6); p.line((11, 22), (19, 22), w=2.6, on=0); p.line((11, 28), (19, 28), w=2.6, on=0); p.line((11, 38), (15, 38), w=4); p.line((33, 38), (37, 38), w=4); p.line((13, 11), (22, 11), w=3.6)

for f in (disc, back, forward, reload, close, expand, shrink, play, pause, rewind, skip, volume, mute, power, picture, screen, speaker, people, live, person,
          search, lock, eye, hide, plus, minus, check, warning, trash, turn, magic, globe, hand, shield, projector): icon(f)

sheet = Image.new('RGBA', (S * 8, S * 8), (255, 255, 255, 0))
for i, (_, cell) in enumerate(icons):
    white = Image.new('RGBA', (S, S), (255, 255, 255, 0))
    white.putalpha(cell)
    sheet.paste(white, (i % 8 * S, i // 8 * S))
out = assets / 'textures/gui/cinema_icons.png'
sheet.save(out, optimize=True)
Path(str(out) + '.mcmeta').write_text(json.dumps({'texture': {'blur': True, 'clamp': True}}, indent=2) + '\n', encoding='utf8', newline='\n')
# One size of letters for each pixel scale of the panel, so that text is never resampled.
for name, file in (('panel', 'workshop'), ('panel_bold', 'workshop_bold')):
    for tag, scale in (('4', 1), ('5', 1.25), ('6', 1.5), ('8', 2), ('10', 2.5), ('12', 3), ('16', 4), ('24', 6), ('36', 9)):
        path = assets / f'font/{name}{tag}.json'
        path.write_text(json.dumps({'providers': [{'type': 'ttf', 'file': f'pixelpc:{file}.ttf', 'shift': [0, 0], 'size': 8, 'oversample': scale},
                                                  {'type': 'reference', 'id': 'minecraft:default'}]}, indent=2) + '\n', encoding='utf8', newline='\n')
print(len(icons), 'icons:', ', '.join(n.upper() for n, _ in icons))
