"""Editable Blockbench retail packs. Run --export alone after manual mesh edits."""
import base64
import io
import json
import struct
import sys
import uuid
from math import sin, cos, pi
from pathlib import Path
from PIL import Image, ImageDraw
from packaging_art import ROOT, LINES, print_art, INK, WHITE, METAL

MODELS=Path(__file__).resolve().parents[1]/'models/blockbench/packaging'
BIN=ROOT.parents[1]/'pixelpc/meshes/item'


def write(path,data):
    path.parent.mkdir(exist_ok=True,parents=True)
    path.write_text(json.dumps(data,separators=(',',':'))+'\n',encoding='utf8')


def octagon(w,h,c):
    x,y=w/2,h/2
    return [(-x+c,-y),(x-c,-y),(x,-y+c),(x,y-c),(x-c,y),(-x+c,y),(-x,y-c),(-x,-y+c)]


def circle(r,n=16):
    return [(r*cos(i*2*pi/n),r*sin(i*2*pi/n)) for i in range(n)]


def design(name,kind,size,i,brand,label,ink):
    w,h,depth=size
    z=depth/2
    ink='#'+ink
    tex=Image.new('RGB',(256,128),INK)
    art=print_art(kind,i,brand,label,ink)
    tex.paste(art)
    tex.paste(art,(128,0))
    d=ImageDraw.Draw(tex)
    d.rectangle((128,15,223,70),'#101728')
    d.polygon([(128,15),(193,15),(140,70),(128,70)],'#29374c')
    d.polygon([(128,45),(162,15),(170,15),(128,54)],ink)
    d.polygon([(223,35),(189,70),(223,70)],'#374661')
    palette=[INK,'#253146',METAL,WHITE,ink,'#e7b94c','#556278','#192131',
             '#060912','#d0def3','#90503c','#ffd5ac','#5179bc','#4ce4e7','#a683fc','#bfccdb']
    for j,color in enumerate(palette):
        a,b=96+j%4*8,96+j//4*8
        d.rectangle((a,b,a+7,b+7),color)
    elements,groups=[],[]

    def uid(label):
        return str(uuid.uuid5(uuid.NAMESPACE_URL,name+'/'+label))

    def group(title):
        groups.append(dict(name=title,uuid=uid(title),origin=[0,0,0],children=[]))

    def solid(title,x,y,points,back,front,color,side=1,taper=1,wrap=False):
        # Paired contour loops form the sides. Cap fans use convex quads/triangles.
        n=len(points)
        verts={str(k+n*r):[round(x+u*s,4),round(y+v*s,4),round(t,4)]
               for r,(t,s) in enumerate([(back,1),(front,taper)]) for k,(u,v) in enumerate(points)}
        faces={}

        def face(indices,material):
            keys=list(map(str,indices))
            if material in ('front','rear'):
                uv={key:[(176 if material=='front' else 48)+(1 if material=='front' else -1)*verts[key][0]*95/w,
                         48-verts[key][1]*95/h] for key in keys}
            elif material=='spine':
                uv=dict(zip(keys,[(97,95),(97,1),(127,1),(127,95)]))
            elif material=='flap':
                uv=dict(zip(keys,[(95,97),(1,97),(1,127),(95,127)]))
            else:
                u,v=100+8*(material%4),100+8*(material//4)
                uv={key:[u+a,v+b] for key,(a,b) in zip(keys,[(-2,2),(2,2),(2,-2),(-2,-2)])}
            faces[str(len(faces))]=dict(vertices=keys,texture=0,uv=uv)

        for a in range(1,n-1,2):
            keys=[0]+list(range(a,min(a+3,n)))
            face([k+n for k in keys],'front' if wrap else color)
            face(keys[::-1],'rear' if wrap else side)
        for k in range(n):
            nxt=(k+1)%n
            mat=side
            if wrap:
                mat={0:0,2:'spine',4:'flap',6:'spine'}.get(k,6)
            face([k,nxt,nxt+n,k+n],mat)
        key=uid(str(len(elements)))
        elements.append(dict(type='mesh',name=title,uuid=key,origin=[0,0,0],vertices=verts,faces=faces))
        groups[-1]['children'].append(key)

    def raised(title,x,y,width,height,base,thickness,color,cut=.1,side=1):
        solid(title,x,y,octagon(width,height,min(cut,width*.4,height*.4)),
              z+base,z+base+thickness,color,side,.96)

    def fan(x,y,r,blade):
        for t,ratio,color in [(0,1,2),(.05,.94,4),(.1,.86,8),(.22,.31,1),(.27,.2,4)]:
            solid('Rotor ring',x,y,circle(r*ratio),z+.35+t,z+.4+t,color)
        for k in range(7):
            a=2*pi*k/7
            points=[(r*s*cos(a+b),r*s*sin(a+b)) for s,b in
                    [(.19,0),(.64,-.23),(.8,-.1),(.8,.38),(.64,.32),(.2,.53)]]
            solid('Swept blade',x,y,points,z+.51,z+.56,blade,6)

    group('Folded sleeve')
    cut={'fan':1.25,'gpu':1.15,'board':.65,'ram':.68,'psu':.72,'cpu':1.4}[kind]
    solid('Die-cut wrap',0,0,octagon(w,h,cut),-z,z,1,wrap=True)
    raised('Left fold',-w*.48,0,.22,h-2*cut,0,.1,4)
    raised('Right fold',w*.48,0,.18,h-2*cut,0,.1,6)
    solid('Tuck tongue',0,h/2-.11,[(-1.8,0),(-1.42,-.39),(1.42,-.39),(1.8,0)],z+.01,z+.08,6)
    if kind in ('ram','fan'):
        group('Hanging tab')
        for sign in (-1,1):
            raised('Bridge support',sign*1.94,h/2+.41,1.65,1.32,-depth*.68,.31,1,.32)
        raised('Euro slot',0,h/2+1.09,5.3,.7,-depth*.68,.31,4,.29)
    group('Moulded tray')
    y=h*.05
    raised('Bevel',0,y,w*.88,h*.57,.01,.17,6,.6)
    raised('Recess',0,y,w*.82,h*.52,.18,.08,8,.45)
    group('Display sample')
    if kind=='gpu':
        raised('Shroud',0,y,11.95,4.84,.26,.085,2,.68)
        raised('PCIe fingers',-1.1,y-2.55,6,.4,.27,.11,5)
        for k in range(i+1):
            fan((k-i/2)*4.0,y,1.88 if i==2 else 2.29,9)
        if i==0:
            for sign in (-1,1):
                for k in range(4):
                    raised('Vent',sign*(3.1+k*.68),y,.32,3.2,.35,.16,1)
    elif kind=='fan':
        raised('Frame',0,y,7.1,7.1,.26,.085,[1,8,11,1,3][i],.55)
        fan(0,y,3.51,[2,6,10,14,3][i])
    elif kind=='cpu':
        raised('Carrier',0,y,6.7,6.7,.26,.18,4,.48)
        for k in range(8):
            for sign in (-1,1):
                raised('Contact',sign*3.34,y-2.51+k*.72,.65,.3,.44,.055,5)
        raised('Nickel cap',0,y,5.65,5.65,.44,.25,9,.55,2)
        raised('Die',0,y,4.68,4.68,.69,.07,3,.27)
        for k in range(i+1):
            raised('Core stripe',(k-i/2)*1.02,y,.67,2.92,.76,.05,12)
    elif kind=='board':
        raised('PCB',0,y,8.65,7.04,.26,.13,1,.2)
        raised('IO shield',-3.34,y+.64,1.34,5,.39,.3,2)
        raised('Socket surround',-.59,y+1.18,3.91,3.75,.39,.14,3)
        raised('Socket',-.59,y+1.18,2.98,2.83,.53,.12,6)
        for k in range(3):
            raised('DIMM',2+k*.77,y+1,.43,4.51,.39,.3,4)
            raised('PCIe',-.98,y-1.19-k*.89,5.64,.46,.39,.27,9)
        raised('Chipset',2.97,y-2.33,2.06,1.89,.39,.34,4)
    elif kind=='psu':
        fan(-1.7,y,2.89,6)
        for k in range(5):
            raised('Fan guard',-1.7,y+(k-2)*.97,5.78-abs(k-2)*.56,.19,.7,.06,9)
        raised('IEC C14',3.02,y-.94,2.68,1.95,.26,.35,2,.4)
        raised('Inlet',3.02,y-.94,2.13,1.43,.61,.07,8,.27)
        raised('Switch',3.02,y+1.33,1.9,1.49,.26,.51,4)
    else:
        raised('DIMM board',0,y,12,3.93,.26,.12,1)
        raised('Heat spreader',0,y+1.46,11.9,.82,.38,.2,4,.36)
        for k in range(8):
            raised('DRAM',-5+k*1.43,y-.12,1.03,1.75,.38,.24,2)
        for k in range(23):
            if k!=10:
                raised('Gold pad',-5.4+k*.49,y-1.63,.38,.63,.38,.05,5)
    buf=io.BytesIO()
    tex.save(buf,format='PNG')
    size=dict(width=256,height=128)
    texture=dict(name=name+'.png',id='0',uuid=uid('atlas'),internal=True,mode='bitmap',**size,
                 uv_width=256,uv_height=128,source='data:image/png;base64,'+base64.b64encode(buf.getvalue()).decode())
    write(MODELS/(name+'.bbmodel'),dict(name=name,meta=dict(format_version='4.10',model_format='free',
          box_uv=False),resolution=size,elements=elements,outliner=groups,textures=[texture]))


def export(name,kind):
    doc=json.loads((MODELS/(name+'.bbmodel')).read_text(encoding='utf8'))
    vertices=[]
    for e in doc['elements']:
        assert e['type']=='mesh' and not any(e.get('rotation',[]))
        for f in e['faces'].values():
            keys=f['vertices']
            assert len(keys) in (3,4)
            for key in keys+keys[-1:]*(4-len(keys)):
                xyz=[(a+b+8)/16 for a,b in zip(e['vertices'][key],e['origin'])]
                u,v=f['uv'][key]
                vertices.extend([*xyz,u/256,v/128])
    BIN.mkdir(exist_ok=True,parents=True)
    (BIN/(name+'.bin')).write_bytes(struct.pack('>I'+str(len(vertices))+'f',len(vertices)//20,*vertices))
    (ROOT/f'textures/item/{name}.png').write_bytes(base64.b64decode(doc['textures'][0]['source'].split(',')[1]))
    skin='pixelpc:item/'+name
    write(ROOT/f'models/item/{name}.json',dict(parent='pixelpc:item/carton_'+kind,
          textures=dict(mesh=skin,particle=skin)))
    write(ROOT/f'items/{name}.json',dict(model=dict(type='minecraft:model',model=skin)))


if __name__=='__main__':
    for kind,(size,brand,variants) in LINES.items():
        write(ROOT/f'models/item/carton_{kind}.json',dict(parent='minecraft:block/block',elements=[],gui_light='front',
              display=dict(gui=dict(rotation=[5,-20,0],translation=[0,-.5 if kind in ('fan','ram') else 0,0],
                                    scale=[.95 if kind in ('fan','psu','cpu') else 1]*3),
                           firstperson_righthand=dict(rotation=[0,-24,0],translation=[1,1,0],scale=[.55]*3),
                           thirdperson_righthand=dict(rotation=[65,-25,0],translation=[0,3,0],scale=[.43]*3))))
        for i,(sku,label,ink) in enumerate(variants):
            name=f'box_{kind}_{sku}'
            if '--export' not in sys.argv:
                design(name,kind,size,i,brand,label,ink)
            export(name,kind)
