"""Orbit ATX supplies. Use --export to bake existing Blockbench projects."""
import base64, io, json, struct, sys, uuid
from math import cos, sin, pi
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
from packaging_art import stamp

ROOT=Path(__file__).resolve().parents[1]
BB=ROOT/'models/blockbench/components/power'
RES=ROOT/'src/main/resources'
ASSETS=RES/'assets/pixelpc'


def write(path,doc):
    path.parent.mkdir(exist_ok=True,parents=True)
    path.write_text(json.dumps(doc,separators=(',',':'))+'\n',encoding='utf8')


def atlas(watts):
    pro=watts==750
    accent='#ffb540' if pro else '#4ee7e1'
    light='#ecf6ff'
    dark='#0a0e15'
    img=Image.new('RGB',(512,512),dark)
    d=ImageDraw.Draw(img)

    def text(x,y,s,height,fill=light,bold=0):
        d.text((x,y),s,font=ImageFont.load_default(height),anchor='lt',fill=fill,stroke_width=bold,stroke_fill=fill)

    # Side label, rear AC panel and modular face.
    d.rectangle((0,0,511,191),'#191f2b' if pro else '#243343')
    for i in range(-200,500,14):
        d.line((i,191,i+191,0),fill='#323947',width=4)
    d.polygon([(0,0),(448,0),(383,192),(0,192)],dark)
    d.polygon([(0,177),(490,177),(474,187),(0,187)],accent)
    for j in range(3):
        x=28+j*21
        d.polygon([(x,48),(x+18,14),(x+33,14),(x+15,48)],accent)
    text(110,12,'ORBIT',44,light,2)
    stamp(d,str(watts),(21,57,283,112),light)
    stamp(d,'W',(316,93,65,74),accent)
    for j in range(3):
        x=389+j*27
        d.polygon([(x,166),(x+46,23),(x+64,23),(x+18,166)],accent)
    d.rectangle((0,192,511,383),'#2a313c')
    for j in range(18):
        for i in range(18):
            x=48+i*14+(j%2)*7
            y=211+j*9
            d.polygon([(x-6,y-2),(x,y-5),(x+6,y-2),(x+6,y+2),(x,y+5),(x-6,y+2)],'#080b10')
    d.rectangle((308,202,462,373),'#151a21')
    text(315,207,'ORBIT',19,light,1)
    stamp(d,str(watts)+'W',(389,205,70,18),accent)
    text(325,349,'100 - 240V  AC',17)
    d.rectangle((315,228,455,231),accent)
    d.rectangle((0,384,511,447),'#1b2029')
    text(16,397,'ATX     CPU      PCI-E     SATA',27,accent,1)
    for j,col in enumerate([dark,'#222835','#454e5e','#758197','#bbc9d5',light,accent,
                            '#11151b','#08090c','#586576','#d1a954','#3d4553','#99a8b4',
                            '#ffae50','#79c5ff','#e988af','#ac98fa']):
        d.rectangle((j*28,450,j*28+27,510),col)
    return img


def build(watts):
    name='psu_'+str(watts)
    pro=watts==750
    groups=[]
    parts=[]
    def uid(key):
        return str(uuid.uuid5(uuid.NAMESPACE_URL,'pixelpc/'+name+'/'+key))
    def group(label):
        groups.append(dict(name=label,uuid=uid(label),origin=[0,0,0],children=[]))

    # Build in the local tangent plane of each panel, with outward winding.
    def place(axis,u,v,t):
        return {'top':(u,t,-v),'side':(u,v,t),'ac':(t,v,-u),'dc':(-t,v,u)}[axis]

    def mesh(label,faces):
        verts,polys,keys={},{},{}
        for points,mat in faces:
            ids=[]
            for p in points:
                p=tuple(round(v,5) for v in p)
                k=keys.setdefault(p,str(len(keys)))
                verts[k]=p
                ids.append(k)
            if isinstance(mat,int):
                u=mat*28+14
                mat=[(u-6,488),(u+6,488),(u+6,470),(u-6,470)]
            polys[str(len(polys))]=dict(vertices=ids,texture=0,uv=dict(zip(ids,mat)))
        key=uid(str(len(parts)))
        parts.append(dict(name=label,type='mesh',vertices=verts,faces=polys,origin=[0,0,0],uuid=key))
        groups[-1]['children'].append(key)

    def slab(label,axis,path,a,b,color,wall=1,scale=1):
        cx=sum(p[0] for p in path)/len(path)
        cy=sum(p[1] for p in path)/len(path)
        low=[place(axis,x,y,a) for x,y in path]
        high=[place(axis,cx+(x-cx)*scale,cy+(y-cy)*scale,b) for x,y in path]
        faces=[]
        for i in range(len(path)):
            faces.append(([low[i-1],low[i],high[i],high[i-1]],wall))
        for i in range(1,len(path)-1,2):
            faces.append(([high[0]]+high[i:i+3],color))
            faces.append((([low[0]]+low[i:i+3])[::-1],wall))
        mesh(label,faces)

    def rect(label,axis,x,y,w,h,a,b,col,wall=1,c=0):
        r,s=w/2,h/2
        path=[(-r,-s),(r,-s),(r,s),(-r,s)] if not c else [
            (-r+c,-s),(r-c,-s),(r,-s+c),(r,s-c),(r-c,s),(-r+c,s),(-r,s-c),(-r,-s+c)]
        slab(label,axis,[(x+u,y+v) for u,v in path],a,b,col,wall)

    def decal(label,axis,x,y,w,h,t,uv):
        u,v,r,s=uv
        mesh(label,[([place(axis,x+i*w/2,y+j*h/2,t) for i,j in [(-1,-1),(1,-1),(1,1),(-1,1)]],
                    [(u,s),(r,s),(r,v),(u,v)])])

    def loop(x,y,r,n,angle=0):
        return [(x+r*cos(2*pi*k/n+angle),y+r*sin(2*pi*k/n+angle)) for k in range(n)]

    def ring(r,width,t,n,color):
        inside=loop(0,0,r-width,n,pi/n)
        outside=loop(0,0,r,n,pi/n)
        faces=[]
        for i in range(n):
            for a,b,z1,z2,col in [(outside,outside,t,t+.09,2),(outside,inside,t+.09,t+.09,color),
                                  (inside,inside,t+.09,t,1)]:
                faces.append(([place('top',*a[i-1],z1),place('top',*a[i],z1),
                               place('top',*b[i],z2),place('top',*b[i-1],z2)],col))
        mesh('Guard ring',faces)

    group('Powder coated shell')
    body=7 if pro else 2
    rect('Folded steel','top',0,0,12.6,13.6,-3.9,3.9,body,body,.48)
    for y in (-3.68,3.68):
        rect('Rolled edge','side',0,y,11.65,.18,6.78,6.84,2,1)
    rect('Label bezel','side',0,0,11.51,7.02,6.8,6.88,2,1,.23)
    decal('Nameplate','side',0,0,11.21,6.66,6.9,(2,2,509,190))
    for sign in (-1,1):
        for y in (-3.27,3.27):
            slab('Rivet','side',loop(sign*5.52,y,.135,8),6.89,6.96,4,1)
        for k in range(4):
            rect('Exhaust rib','top',sign*(2.85+k*.50),6.09,.23,1.04,3.9,3.96,8,1,.08)
            rect('Exhaust rib','top',sign*(2.85+k*.50),-6.09,.23,1.04,3.9,3.96,8,1,.08)
    rect('Case seam','side',0,-3.47,11.4,.08,6.8,6.86,6)
    group('Intake and rotor')
    slab('Fan aperture','top',loop(0,0,5.91,32),3.9,3.96,8)
    for k in range(9):
        a=k*2*pi/9
        path=[(r*cos(a+t),r*sin(a+t)) for r,t in
              [(1.24,0),(3.72,-.22),(5.15,-.12),(5.29,.25),(3.81,.39),(1.31,.42)]]
        slab('Impeller','top',path,3.97,4.09,3 if pro else 9,2,.94)
    slab('Hub','top',loop(0,0,1.7,20),3.98,4.22,1,2)
    group('Octagonal guard' if pro else 'Wire guard')
    for k in range(4):
        a=pi/4+k*pi/2
        path=[(r*cos(a)-t*sin(a),r*sin(a)+t*cos(a)) for r,t in
              [(1,-.16),(7.56,-.24),(7.56,.24),(1,.16)]]
        slab('Guard stay','top',path,4.13,4.24,2 if pro else 4)
    for j in range(3):
        ring(2.63+j*1.19,.22 if pro else .16,4.24,8 if pro else 28,2 if pro else 4)
    ring(6.04,.31,4.25,8 if pro else 32,6)
    ring(1.73,.16,4.25,20,6)
    slab('Badge','top',loop(0,0,1.51,20),4.22,4.36,0)
    for k in (-.68,0,.68):
        slab('Orbit logo','top',[(k-.55,-.63),(k-.12,-.63),(k+.55,.63),(k+.12,.63)],4.36,4.4,6)
    for x in (-5.38,5.38):
        for y in (-5.4,5.4):
            slab('Fastener','top',loop(x,y,.36,8),3.91,4.34,4,2)
            rect('Slot','top',x,y,.45,.1,4.34,4.36,8)
    group('Exhaust and AC input')
    decal('Honeycomb','ac',0,0,12.6,7.76,6.31,(2,194,510,382))
    for x in (-5.66,5.66):
        for y in (-3.30,3.30):
            slab('Mount','ac',loop(x,y,.39,12),6.31,6.37,3)
            slab('Thread','ac',loop(x,y,.24,10),6.37,6.4,8)
    rect('IEC bezel','ac',3.15,-1.02,3.36,2.44,6.32,6.52,2,1,.29)
    rect('C14','ac',3.15,-1.02,2.96,2.1,6.52,6.56,8,0,.41)
    for k in (-1,0,1):
        rect('Pin','ac',3.15+.81*k,-.69-.61*abs(k),.16,.59,6.56,6.77,4,3)
    rect('Rocker bezel','ac',3.15,1.46,2.5,1.47,6.32,6.55,8,0,.13)
    rect('Switch','ac',3.15,1.46,2.1,1.15,6.55,6.72,2,0)
    rect('On','ac',2.65,1.46,.12,.56,6.72,6.75,5)
    for r,c in [(.32,5),(.21,2)]:
        slab('Off','ac',loop(3.64,1.46,r,12),6.72,6.81-r*.15,c)
    group('Modular outputs')
    decal('Socket labels','dc',0,1.67,11.4,1.32,6.32,(2,386,510,445))
    for j in range(4):
        x=(j-1.5)*2.85
        rect('Collar','dc',x,-.52,2.54,2.07,6.31,6.49,13+j,1,.17)
        rect('Connector','dc',x,-.52,2.36,1.83,6.49,6.6,1)
        for row in (-.38,.38):
            for col in (-.71,0,.71):
                rect('Socket','dc',x+col,-.52+row,.52,.54,6.6,6.63,8)
    buf=io.BytesIO()
    atlas(watts).save(buf,format='PNG')
    size=dict(width=512,height=512)
    tex=dict(name=name+'.png',id='0',uuid=uid('texture'),internal=True,mode='bitmap',**size,
             uv_width=512,uv_height=512,source='data:image/png;base64,'+base64.b64encode(buf.getvalue()).decode())
    write(BB/(name+'.bbmodel'),dict(name=name,meta=dict(format_version='4.10',model_format='free',box_uv=False),
          resolution=size,elements=parts,outliner=groups,textures=[tex]))


def export(watts):
    name='psu_'+str(watts)
    doc=json.loads((BB/(name+'.bbmodel')).read_text(encoding='utf8'))
    data=[]
    for e in doc['elements']:
        assert e['type']=='mesh' and not any(e.get('rotation',[]))
        for f in e['faces'].values():
            keys=f['vertices']
            assert len(keys) in (3,4)
            for k in keys+keys[-1:]*(4-len(keys)):
                data.extend((a+b+8)/16 for a,b in zip(e['vertices'][k],e['origin']))
                data.extend(v/512 for v in f['uv'][k])
    path=RES/'pixelpc/meshes/item'/('workshop_'+name+'.bin')
    path.write_bytes(struct.pack('>I'+str(len(data))+'f',len(data)//20,*data))
    (ASSETS/f'textures/item/workshop_{name}.png').write_bytes(base64.b64decode(doc['textures'][0]['source'].split(',')[1]))
    skin='pixelpc:item/workshop_'+name
    write(ASSETS/f'models/item/workshop_{name}.json',dict(parent='minecraft:block/block',gui_light='front',
          textures=dict(mesh=skin,particle=skin),elements=[],display=dict(
          gui=dict(rotation=[29,0,0],translation=[0,0,0],scale=[.95]*3),
          firstperson_righthand=dict(rotation=[14,-18,0],translation=[-1,4,0],scale=[.34]*3),
          ground=dict(translation=[0,2,0],scale=[.32]*3),
          thirdperson_righthand=dict(rotation=[65,-25,0],translation=[0,3,0],scale=[.42]*3))))


if __name__=='__main__':
    for watts in (450,750):
        if '--export' not in sys.argv:
            build(watts)
        export(watts)
