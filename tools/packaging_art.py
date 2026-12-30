"""Build the TH-23 retail cartons from vector primitives (Pillow 13)."""
from math import pi, cos, sin
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/pixelpc'
# Width, height, depth in model units, product line, SKU and print ink.
LINES = {
    'board': ((13, 14, 3), 'ORBIT', [('mini','MINI','00c7be'), ('plus','PLUS','31f0ba'), ('pro','PRO','9affee')]),
    'cpu': ((12, 13, 6), 'MINE CORE', [('m1','i3','63cfff'), ('m2','i5','439afa'), ('m3','i7','9684ff')]),
    'gpu': ((15, 11, 4), 'MCI', [('4','4G','d1fc46'), ('8','8G','94ef38'), ('16','16G','53ed69')]),
    'ram': ((15, 9, 2), 'PULSE', [('8','8G','ff7294'), ('16','16G','fe5280'), ('32','32G','fc86ed')]),
    'psu': ((13, 12, 6), 'ORBIT', [('450','450W','ffbe39'), ('750','750W','ff8042')]),
    'fan': ((13, 13, 3), '120 MM', [('frostik','P12','78e4fb'), ('hush','H3','ff953b'),
            ('noctis','N12','e6bd89'), ('arc','ARC','aa83ff'), ('pearl','QL','e7f3ff')])
}
INK, WHITE, METAL = '#0c101b', '#f4f9ff', '#8b9bae'

# Each digit encodes a row of a three-column glyph. Solid strokes stay legible
# after Minecraft downsamples a carton to a single inventory slot.
TYPE = dict(zip('0123456789ABCDEFGHIJKLMNOPQRSTUVWXY',
    '75557 26227 71747 71717 55711 74717 74757 71111 75757 75717 '
    '25755 65656 74447 65556 74647 74644 74557 55755 72227 11152 '
    '55655 44447 57755 57775 75557 75744 75571 75655 74717 72222 '
    '55557 55552 55775 55255 55222'.split()))


def print_art(kind, index, brand, label, accent):
    art = Image.new('RGB', (128,128), INK)
    d = ImageDraw.Draw(art)
    rect, poly = d.rectangle, d.polygon

    def disk(x,y,r,color):
        d.ellipse((x-r,y-r,x+r,y+r),color)

    def stamp(cx,cy,s,width,height,color):
        cols=len(s)*4-1
        for k,ch in enumerate(s):
            for j,row in enumerate(TYPE[ch]):
                for i in range(3):
                    if int(row) & (4>>i):
                        x=cx-width/2+(k*4+i)*width/cols
                        y=cy-height/2+j*height/5
                        rect((round(x),round(y),round(x+width/cols)-1,round(y+height/5)-1),color)

    def rotor(x,y,r,blade):
        for rad,col in [(r,WHITE),(r-1,accent),(r-3,INK)]:
            disk(x,y,rad,col)
        for i in range(7):
            a=2*pi*i/7
            poly([(x+(r-3)*v*cos(a+t),y+(r-3)*v*sin(a+t))
                  for v,t in [(.18,0),(.6,-.22),(.94,-.04),(.94,.49),(.76,.38),(.22,.61)]],blade)
        disk(x,y,r*.28,INK)
        disk(x,y,r*.18,accent)

    # Front panel, spine and sealed top flap share a single atlas.
    poly([(0,0),(95,0),(0,86)],'#27344a')
    poly([(0,70),(78,0),(95,0),(95,17),(8,95),(0,95)],'#35455e')
    poly([(0,56),(65,0),(72,0),(0,65)],accent)
    rect((0,0,95,14),INK)
    logo=brand.replace(' ','')
    logo_width=min(58,len(logo)*10)
    stamp(10+logo_width/2,8,logo,logo_width,11,WHITE)
    for x in (73,80,87):
        poly([(x,11),(x+4,3),(x+8,3),(x+4,11)],accent)
    if kind=='cpu':
        rect((0,15,95,70),'#1744a7')
        poly([(0,15),(61,15),(0,64)],accent)
        for p in range(24,73,6):
            rect((p,16,p+2,69),'#ffd874')
            rect((20,p-5,75,p-3),'#ffd874')
        rect((23,18,72,67),INK)
        rect((27,22,68,63),METAL)
        rect((29,23,66,60),WHITE)
        poly([(29,23),(65,23),(29,57)],'#c1d3eb')
        stamp(48,42,label.upper(),30,25,INK)
    elif kind=='board':
        rect((15,15,79,70),accent)
        rect((17,17,77,69),INK)
        rect((19,19,29,49),METAL)
        rect((33,21,55,43),WHITE)
        rect((36,24,52,40),'#444d62')
        for x in range(60,75,5):
            rect((x,19,x+2,46),accent)
        for y in range(50,67,7):
            rect((22,y,54,y+3),WHITE if y==50 else METAL)
        rect((59,51,74,66),accent)
        for i in range(index+1):
            rect((61+i*5,53,62+i*5,64),INK)
    elif kind=='gpu':
        rect((15,62,60,69),'#f7cc56')
        rect((5,19,9,69),WHITE)
        rect((8,22,92,64),METAL)
        rect((10,24,91,62),INK)
        for x in range(14,91,6):
            rect((x,28,x+2,58),'#404957')
        for i in range(index+1):
            rotor(51 if index==0 else int(10+80*(i+.5)/(index+1)),43,13 if index==2 else 19,WHITE)
    elif kind=='fan':
        frame=[INK,'#272726','#ffdfbc',INK,WHITE][index]
        d.rounded_rectangle((17,14,78,72),5,frame,outline=accent,width=2)
        rotor(48,43,27,['#80c3d6','#979696','#b65c42','#9874fa',WHITE][index])
        for x in (22,73):
            for y in (19,66):
                disk(x,y,2,METAL)
    elif kind=='ram':
        rect((4,20,91,58),INK)
        rect((4,21,91,29),accent)
        rect((12,22,83,24),WHITE)
        for k in range(6):
            rect((8+14*k,34,17+14*k,52),METAL)
        rect((6,58,89,64),'#ffce63')
        rect((41,58,45,64),INK)
    else:
        rect((9,18,87,68),METAL)
        rect((11,20,85,66),INK)
        for r in range(22,3,-4):
            d.ellipse((36-r,43-r,36+r,43+r),outline=WHITE,width=2)
        disk(36,43,6,accent)
        rect((63,26,80,43),accent)
        rect((63,48,80,60),METAL)
        rect((66,51,77,57),INK)
    rect((0,71,95,95),accent)
    if kind=='psu':
        stamp(48,83,label,70,19,INK)
    else:
        poly([(0,71),(45,71),(37,95),(0,95)],INK)
        stamp(22,82,'MB' if kind=='board' else kind.upper(),26 if kind=='board' else 32,17,WHITE)
        if kind=='cpu':
            label='M'+str(index+1)
        stamp(66,82,label,32 if len(label)==2 else 43,18,INK)
    rect((96,0,127,95),'#202737')
    rect((96,0,100,95),accent)
    rect((101,70,127,95),accent)
    for y in range(12,60,5):
        rect((106,y,122,y+1),METAL)
    for x in (105,110,116,119,120,124):
        rect((x,74,x,90),INK)
    rect((0,96,95,127),'#273147')
    rect((0,96,95,100),accent)
    stamp(4+logo_width/2,111,logo,logo_width,13,WHITE)
    rect((73,102,91,123),WHITE)
    for x in (75,77,78,81,84,85,87,89):
        rect((x,105,x,120),INK)
    return art
