"""Build the TH-23 retail cartons from vector primitives (Pillow 13)."""
from math import pi, cos, sin
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/pixelpc'
# Width, height, depth in model units, product line, SKU and print ink.
LINES = {
    'board': ((13, 14, 3), 'ORBIT', [('mini','MINI','00c7be'), ('plus','PLUS','31f0ba'), ('pro','PRO','9affee')]),
    'cpu': ((13, 14, 6), 'MINE CORE', [('m1','i3','63cfff'), ('m2','i5','439afa'), ('m3','i7','9684ff')]),
    'gpu': ((15, 12, 4), 'MCI', [('4','4G','d1fc46'), ('8','8G','94ef38'), ('16','16G','53ed69')]),
    'ram': ((15, 12, 2), 'PULSE', [('8','8G','ff7294'), ('16','16G','fe5280'), ('32','32G','fc86ed')]),
    'psu': ((13, 13, 6), 'ORBIT', [('450','450W','4ee7e1'), ('750','750W','ffb540')]),
    'fan': ((13, 14, 3), '120 MM', [('frostik','P12','78e4fb'), ('hush','H3','ff953b'),
            ('noctis','N12','e6bd89'), ('arc','ARC','aa83ff'), ('pearl','QL','e7f3ff')])
}
INK, WHITE, METAL = '#0c101b', '#f4f9ff', '#8b9bae'


# Five columns per character. All markings share a seven-row baseline.
GLYPHS = {
    '0':[31,17,17,17,17,17,31], '1':[4,12,4,4,4,4,14],
    '2':[31,1,1,31,16,16,31], '3':[31,1,1,15,1,1,31],
    '4':[18,18,18,31,2,2,2], '5':[31,16,16,31,1,1,31],
    '6':[31,16,16,31,17,17,31], '7':[31,1,3,6,12,8,8],
    '8':[31,17,17,31,17,17,31], '9':[14,17,17,15,1,1,14],
    'A':[14,17,17,31,17,17,17], 'B':[30,19,19,30,19,19,30],
    'C':[15,16,16,16,16,16,15], 'G':[31,16,16,23,17,17,31],
    'H':[17,17,17,31,17,17,17], 'I':[14,4,4,4,4,4,14],
    'L':[16,16,16,16,16,16,31], 'M':[17,27,21,21,17,17,17],
    'N':[17,25,25,21,19,19,17], 'O':[31,17,17,17,17,17,31],
    'P':[31,17,17,31,16,16,16], 'Q':[14,17,17,17,21,18,13],
    'R':[30,17,17,30,20,18,17], 'S':[31,16,16,31,1,1,31],
    'U':[17,17,17,17,17,17,14], 'W':[17,17,17,21,21,27,17],
    'i':[4,0,12,4,4,4,14]
}


def stamp(d, value, bounds, color):
    x,y,w,h=bounds
    step=w/(6*len(value)-1)
    for k,ch in enumerate(value):
        for j,row in enumerate(GLYPHS[ch]):
            for bit in range(5):
                if row & (16>>bit):
                    u=x+(6*k+bit)*step
                    d.rectangle((round(u),round(y+j*h/7),round(u+step)-1,round(y+(j+1)*h/7)-1),color)


def print_art(kind, index, title, label, accent):
    # Top row contains the two faces, bottom row holds the removable
    # identification plate, spine, fold, and material samples.
    art=Image.new('RGB',(512,512),INK)
    d=ImageDraw.Draw(art)
    dark='#111a27'
    d.rectangle((0,0,255,255),dark)
    for x in range(-240,240,12):
        d.line((max(0,x),max(0,-x),min(255,255+x),min(255,255-x)),fill='#1d2a3a',width=3)
    d.polygon([(0,0),(154,0),(0,148)],accent)
    d.polygon([(0,0),(120,0),(0,116)],INK)
    d.polygon([(255,84),(255,255),(80,255)],accent)
    d.polygon([(255,111),(255,255),(107,255)],INK)
    for j in range(3):
        x=35+19*j
        d.polygon([(x,22),(x+10,6),(x+23,6),(x+13,22)],WHITE)
    d.rectangle((256,0,511,255),dark)
    d.rectangle((256,0,511,46),accent)
    def text(x,y,msg,size,fill=WHITE):
        d.text((x,y),msg,font=ImageFont.load_default(size),fill=fill,anchor='lt')
    text(276,15,kind.upper()+'   /   SERIES 0'+str(index+1),19,INK)
    text(274,64,title,min(29,345//len(title)))
    text(275,106,{'gpu':'GRAPHICS CARD','cpu':'PROCESSOR','board':'MOTHERBOARD',
                  'psu':'POWER SUPPLY','fan':'120 MM FAN','ram':'MEMORY'}[kind],18,accent)
    d.line((275,139,490,139),fill=METAL,width=2)
    text(275,155,'ORBIT   /   PC SYSTEMS',14)
    d.rectangle((275,192,484,233),WHITE)
    for x in range(282,476,5):
        d.rectangle((x,196,x+(x+index)%4,229),INK)
    d.rectangle((0,256,255,351),accent)
    value=label+'B' if kind in ('gpu','ram') else label
    width=min(218,len(value)*60)
    stamp(d,value,((256-width)/2,267,width,73),INK)
    d.rectangle((256,256,319,511),'#293345')
    d.rectangle((257,257,267,510),accent)
    for j in range(6):
        d.rectangle((278,299+j*13,310,303+j*13),METAL)
    d.rectangle((267,442,319,511),accent)
    d.rectangle((0,352,255,415),'#273346')
    d.rectangle((0,352,255,361),accent)
    text(17,374,title,min(22,350//len(title)))
    return art
