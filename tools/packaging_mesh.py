"""Editable Blockbench retail packs. Run --export alone after manual mesh edits."""
import base64
import io
import json
import struct
import sys
import uuid
from math import sin, cos, radians
from pathlib import Path
from PIL import ImageDraw
from packaging_art import ROOT, LINES, print_art, INK, WHITE, METAL

MODELS=Path(__file__).resolve().parents[1]/'models/blockbench/packaging'
BIN=ROOT.parents[1]/'pixelpc/meshes/item'


def write(path,data):
    path.parent.mkdir(exist_ok=True,parents=True)
    path.write_text(json.dumps(data,separators=(',',':'))+'\n',encoding='utf8')


def octagon(w,h,c):
    x,y=w/2,h/2
    return [(-x+c,-y),(x-c,-y),(x,-y+c),(x,y-c),(x-c,y),(-x+c,y),(-x,y-c),(-x,-y+c)]


def sample(name,kind,uid,w,h,z):
    # Reuse the actual installed part, including its original UVs and material.
    item=name[4:]
    if kind=='psu':
        item='workshop_'+item
    model=json.loads((ROOT/f'models/item/{item}.json').read_text())
    sprite=model['textures']['mesh']
    skin=(ROOT/('textures/'+sprite.split(':')[1]+'.png')).read_bytes()
    mesh=(BIN/(item+'.bin')).read_bytes()
    count=struct.unpack_from('>I',mesh)[0]
    assert len(mesh)==count*80+4
    angles={'ram':(0,0,90),'cpu':(90,0,0),'fan':(0,180,0),'psu':(42,-18,0)}
    ax,ay,az=map(radians,angles.get(kind,(0,0,0)))
    points=[]
    for x,y,v,u,t in struct.iter_unpack('>5f',mesh[4:]):
        y,v=y*cos(ax)-v*sin(ax),y*sin(ax)+v*cos(ax)
        x,v=x*cos(ay)+v*sin(ay),v*cos(ay)-x*sin(ay)
        x,y=x*cos(az)-y*sin(az),x*sin(az)+y*cos(az)
        points.append((x,y,v,u,t))
    limits=[(min(axis),max(axis)) for axis in list(zip(*points))[:3]]
    zoom=min(w*.81/(limits[0][1]-limits[0][0]),h*.56/(limits[1][1]-limits[1][0]))
    scale=[zoom,zoom,min(zoom,1.32/(limits[2][1]-limits[2][0]))]
    offset=[0,h*.105,z+.18+scale[2]*(limits[2][1]-limits[2][0])/2]
    vertices,faces,lookup={},{},{}
    for j in range(count):
        uv={}
        for point in points[4*j:4*j+4]:
            xyz=tuple(round((point[k]-sum(limits[k])/2)*scale[k]+offset[k],5) for k in range(3))
            key=lookup.setdefault(xyz,format(len(lookup),'x'))
            vertices[key]=xyz
            uv[key]=[round(v*512,6) for v in point[3:]]
        if len(uv)>=3:
            faces[str(j)]=dict(vertices=list(uv),texture=1,uv=uv)
    part=dict(name=item,type='mesh',origin=[0,0,0],uuid=uid('sample'),vertices=vertices,faces=faces)
    texture=dict(name=sprite.split('/')[-1]+'.png',id='1',uuid=uid('sample skin'),internal=True,
                 mode='bitmap',width=struct.unpack_from('>I',skin,16)[0],height=struct.unpack_from('>I',skin,20)[0],
                 uv_width=512,uv_height=512,source='data:image/png;base64,'+base64.b64encode(skin).decode())
    return part,texture


def design(name,kind,size,i,brand,label,ink):
    w,h,depth=size
    z=depth/2
    ink='#'+ink
    names=json.loads((ROOT/'lang/en_us.json').read_text(encoding='utf8'))
    title=names['item.pixelpc.'+name].split(' · ',1)[-1].replace('Board ','')
    tex=print_art(kind,i,title,label,ink)
    d=ImageDraw.Draw(tex)
    palette=[INK,'#253146',METAL,WHITE,ink,'#e7b94c','#556278','#192131',
             '#060912','#d0def3','#90503c','#ffd5ac','#5179bc','#4ce4e7','#a683fc','#bfccdb']
    for j,color in enumerate(palette):
        a,b=352+j%4*8,352+j//4*8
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
                uv={key:[(128 if material=='front' else 384)+(1 if material=='front' else -1)*verts[key][0]*254/w,
                         128-verts[key][1]*254/h] for key in keys}
            elif material=='spine':
                uv=dict(zip(keys,[(257,510),(257,257),(318,257),(318,510)]))
            elif material=='flap':
                uv=dict(zip(keys,[(255,353),(1,353),(1,414),(255,414)]))
            else:
                u,v=356+8*(material%4),356+8*(material//4)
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

    group('Folded sleeve')
    cut={'fan':1.25,'gpu':1.15,'board':.65,'ram':.68,'psu':.72,'cpu':1.4}[kind]
    solid('Die-cut wrap',0,0,octagon(w,h,cut),-z,z,1,wrap=True)
    raised('Left fold',-w*.48,0,.22,h-2*cut,0,.1,4)
    raised('Right fold',w*.48,0,.18,h-2*cut,0,.1,6)
    solid('Tuck tongue',0,h/2-.02,[(-1.8,0),(-1.42,-.29),(1.42,-.29),(1.8,0)],z+.01,z+.08,6)
    for sign in (-1,1):
        raised('Edge crimp',sign*w*.46,h*.10,.22,h*.60,.08,.12,2)
        for q in range(3):
            raised('Seal',sign*w*.46,h*.30-q*.38,.32,.16,.20,.055,4)
    if kind in ('ram','fan'):
        group('Hanging tab')
        for sign in (-1,1):
            raised('Bridge support',sign*1.94,h/2+.41,1.65,1.32,-depth*.68,.31,1,.32)
        raised('Euro slot',0,h/2+1.09,5.3,.7,-depth*.68,.31,4,.29)
    group('Recessed window')
    y=h*.105
    raised('Steel lip',0,y,w*.935,h*.634,.01,.07,2,.67)
    raised('Soft liner',0,y,w*.91,h*.617,.08,.08,8,.61)
    for sign in (-1,1):
        for side in (-1,1):
            raised('Tray lock',sign*w*.414,y+side*h*.26,.55,.5,.16,.15,6,.1)
            raised('Fastener',sign*w*.414,y+side*h*.26,.24,.24,.31,.05,3,.11)
    group('Model plate')
    raised('Seat',0,-h*.344,w*.919,h*.291,.02,.09,0,.3)
    raised('Enamel',0,-h*.344,w*.886,h*.284,.11,.1,4,.22)
    plate=elements[-1]
    for face in plate['faces'].values():
        points=face['vertices']
        if all(int(k)>=8 for k in points):
            face['uv']={k:[128+plate['vertices'][k][0]*253/(w*.886*.96),
                          304-(plate['vertices'][k][1]+h*.344)*94/(h*.284*.96)] for k in points}
    group('Display sample')
    part,skin=sample(name,kind,uid,w,h,z)
    groups[-1]['children'].append(part['uuid'])
    elements.append(part)
    buf=io.BytesIO()
    tex.save(buf,format='PNG')
    size=dict(width=512,height=512)
    texture=dict(name=name+'.png',id='0',uuid=uid('atlas'),internal=True,mode='bitmap',**size,
                 uv_width=512,uv_height=512,source='data:image/png;base64,'+base64.b64encode(buf.getvalue()).decode())
    write(MODELS/(name+'.bbmodel'),dict(name=name,meta=dict(format_version='4.10',model_format='free',
          box_uv=False),resolution=size,elements=elements,outliner=groups,textures=[texture,skin]))


def export(name,kind):
    doc=json.loads((MODELS/(name+'.bbmodel')).read_text(encoding='utf8'))
    layers=[[],[]]
    for e in doc['elements']:
        assert e['type']=='mesh' and not any(e.get('rotation',[]))
        for f in e['faces'].values():
            vertices=layers[f['texture']]
            keys=f['vertices']
            assert len(keys) in (3,4)
            for key in keys+keys[-1:]*(4-len(keys)):
                xyz=[(a+b+8)/16 for a,b in zip(e['vertices'][key],e['origin'])]
                u,v=f['uv'][key]
                vertices.extend([*xyz,u/512,v/512])
    BIN.mkdir(exist_ok=True,parents=True)
    (ROOT/f'textures/item/{name}.png').write_bytes(base64.b64decode(doc['textures'][0]['source'].split(',')[1]))
    item=name[4:]
    if kind=='psu':
        item='workshop_'+item
    skin=json.loads((ROOT/f'models/item/{item}.json').read_text())['textures']['mesh']
    models=[]
    for layer,vertices in enumerate(layers):
        key=name+('_sample' if layer else '')
        tex=skin if layer else 'pixelpc:item/'+name
        assert 0<len(vertices)<=8192*20
        (BIN/(key+'.bin')).write_bytes(struct.pack('>I'+str(len(vertices))+'f',len(vertices)//20,*vertices))
        write(ROOT/f'models/item/{key}.json',dict(parent='pixelpc:item/carton_'+kind,
              textures=dict(mesh=tex,particle=tex)))
        models.append(dict(type='minecraft:model',model='pixelpc:item/'+key))
    write(ROOT/f'items/{name}.json',dict(model=dict(type='minecraft:composite',models=models)))


if __name__=='__main__':
    for kind,(size,brand,variants) in LINES.items():
        write(ROOT/f'models/item/carton_{kind}.json',dict(parent='minecraft:block/block',elements=[],gui_light='front',
              display=dict(gui=dict(rotation=[0,-14,0],translation=[0,-.5 if kind in ('fan','ram') else 0,0],
                                    scale=[.95 if kind in ('fan','psu','cpu') else 1]*3),
                           firstperson_righthand=dict(rotation=[4,-18,0],translation=[-1,3.7,0],scale=[.34]*3),
                           thirdperson_righthand=dict(rotation=[65,-25,0],translation=[0,3,0],scale=[.43]*3))))
        for i,(sku,label,ink) in enumerate(variants):
            name=f'box_{kind}_{sku}'
            if '--export' not in sys.argv:
                design(name,kind,size,i,brand,label,ink)
            export(name,kind)
