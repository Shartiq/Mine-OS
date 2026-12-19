"""Generate Pixel PC models and original pixel textures with Python 3."""
import struct, zlib, json
from pathlib import Path

root = Path('src/main/resources')
assets = root / 'assets/pixelpc'
data = root / 'data/pixelpc'
def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2)+'\n', encoding='utf8')

def chunk(name, raw):
    return struct.pack('>I',len(raw))+name+raw+struct.pack('>I',zlib.crc32(name+raw))

def rect(x,y,w,h,color):
    assert x>=0 and y>=0 and x+w<=64 and y+h<=64, (x,y,w,h)
    for j in range(y,y+h):
        pixels[j][x:x+w] = [color]*w

def bevel(x,y,w,h,base,light,shadow):
    rect(x,y,w,h,shadow)
    rect(x,y,w-1,h-1,light)
    rect(x+1,y+1,w-2,h-2,base)

def save(name):
    raw = b''.join(b'\0'+bytes.fromhex(''.join(row)) for row in pixels)
    path = assets/f'textures/block/{name}.png'
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',64,64,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b''))


# PC-04. Original tiled landscape for the classic desktop and the CRT in the world.
def meadow():
    import random, math
    rng=random.Random(486)
    w,h=424,240
    def blend(a,b,t):
        t=max(0,min(1,t))
        return bytes(round(x+(y-x)*t) for x,y in zip(bytes.fromhex(a),bytes.fromhex(b))).hex()
    view=[[blend('1462c3','b1e6ff',y/153)]*w for y in range(h)]
    def box(x,y,sx,sy,c):
        for j in range(max(y,0),min(y+sy,h)):
            view[j][max(x,0):min(w,x+sx)]=[c]*max(0,min(w,x+sx)-max(x,0))
    for x,y,k in [(40,45,2),(149,85,1),(213,31,2),(354,69,1),(43,106,1),(278,105,1)]:
        for left,top,width in [(0,10,42),(7,6,26),(12,0,13),(25,4,6),(40,12,8)]:
            box(x+left*k,y+top*k,width*k,(16-top)*k,'c7e8fc')
            box(x+left*k,y+top*k,width*k,(13-top)*k,'f9fdff')
        box(x+4*k,y+16*k,34*k,k,'a8dbf8')
        box(x+49*k,y+14*k,3*k,k,'e3f5ff')
    for x in range(w):
        ridge=145+int(6*math.sin(x/26)+3*math.sin(x/9)+2*math.sin(x/3))
        box(x,ridge,1,24,'6aa0ac')
        box(x,ridge+5,1,22,'4a8da1')
    for x in range(w):
        q=x/424
        far=round(123+23*math.sin(5*q-0.45))
        hill=round(157-37*math.cos(q*4.1-0.28))
        front=round(212-43*math.sin(q*3.25-1.5))
        for y in range(min(far,hill),h):
            if y>=front:
                c=blend('90cb31','297737',(y-front+7*math.sin(x/32))/62)
            elif y>=hill:
                c=blend('b6df44','458e29',(y-hill+9*math.sin(x/32))/57)
            elif y>=far:
                c=blend('a1cb42','398755',(y-far)/46)
            else: continue
            if rng.random()<.135: c=blend(c,'ffe96c' if rng.random()<.5 else '0d7338',.18)
            view[y][x]=c
    def oak(x,y,s):
        for i in range(6): box(x-s-i*s,y+i//3*s,(13+i)*s,s,'4b842d')
        box(x-2*s,y-14*s,4*s,15*s,'604628')
        box(x-2*s,y-11*s,s,12*s,'976133')
        box(x-6*s,y-10*s,5*s,2*s,'62452a')
        for dx,dy,width,height in [(-9,-16,18,6),(-13,-19,10,7),(4,-21,8,8),(-8,-23,15,9),(-5,-26,9,5)]:
            for j in range(height):
                for i in range(width):
                    palette=('91be2d','a5d73e','69ad27') if j<2 or i==0 else ('397b28','36842a','589724') if j<height-2 else ('225827','2f6926')
                    box(x+(dx+i)*s,y+(dy+j)*s,s,s,rng.choice(palette))
    oak(346,143,3)
    oak(224,156,1)
    for i in range(185):
        x=rng.randrange(424)
        y=rng.randrange(176,239)
        if view[y][x].startswith('6a'): continue
        box(x,y,1,3,'44842b')
        if i%4==0: box(x-1,y-1,3,2,rng.choice(['fff7cc','ffd144','fffce5','fc7d53']))
    raw=b''.join(b'\0'+bytes.fromhex(''.join(row)) for row in view)
    path=assets/'textures/gui/meadow.png'
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',w,h,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b''))
    return view

landscape=meadow()
for lang,title,name in [('en_us','Retro PC','Meadow'),('ru_ru','Ретро-ПК','Луг'),('uk_ua','Ретро-ПК','Луг')]:
    path=assets/f'lang/{lang}.json'
    obj=json.loads(path.read_text(encoding='utf8'))
    obj['block.pixelpc.computer']=title
    obj['gui.pixelpc.meadow']=name
    write(path,obj)

cream,high,shade,dark,black = 'd9d4be','fff6dc','a39b8b','655f60','262633'
pixels = [[cream]*64 for _ in range(64)]
bevel(0,0,64,64,cream,high,shade)
save('shell')
for i in range(7):
    rect(36+i*3,10,2,20,high)
    rect(36+i*3,9,2,20,dark)
save('vents')
bevel(0,0,64,64,shade,cream,dark)
save('base')
bevel(0,0,64,64,cream,high,shade)
rect(3,5,58,54,dark)
for j in range(4):
    for i in range(12):
        if j==3 and 3<i<9: continue
        bevel(4+5*i- i//4,7+j*13,24 if (j,i)==(3,3) else 4,12,
              'f38256' if (i,j)==(0,0) else shade if i in (0,11) or j==3 else cream,high,dark)
save('keys')
bevel(0,0,64,64,cream,high,shade)
rect(1,34,62,2,dark)
rect(31,35,2,29,dark)
rect(28,38,8,14,black)
save('mouse')
for on in (False,True):
    suffix = '_on' if on else ''
    bevel(0,0,64,64,cream,high,shade)
    rect(2,5,60,3,shade)
    bevel(5,20,9,29,shade,high,dark)
    rect(16,31,4,9,'65ffa1' if on else dark)
    for y in (17,39):
        bevel(32,y,28,19,shade,dark,high)
        rect(35,y+6,22,5,black)
    save('drive'+suffix)
    bevel(0,0,64,64,cream,high,shade)
    bevel(3,4,58,49,dark,shade,high)
    rect(5,6,54,44,black)
    for y in range(7,49):
        inset = 2 if y in (7,48) else 1 if y in (8,47) else 0
        rect(6+inset,y,52-2*inset,1,('10454c' if y%2 else '113940') if on else ('37404a' if y<18 else '303640'))
    if on:
        for y in range(38):
            for x in range(50):
                rect(7+x,8+y,1,1,landscape[y*220//38][x*424//50])
        rect(7,45,50,3,'2461c9')
        rect(7,45,10,3,'56b93d')
        rect(49,45,8,3,'4bb8f8')
        for y in (10,16,22):
            rect(9,y,3,3,'f3f3db')
            rect(9,y+2,3,1,'ffb232')
    for i in range(3):
        rect(6+i*3,56,3,4,['f57d53','efb654','58bba9'][i])
    rect(48,57,3,2,'65ffa1' if on else dark)
    bevel(53,55,6,6,shade,high,dark)
    save('screen'+suffix)

def part(start,end,texture,**overrides):
    faces={}
    for face in 'north south east west up down'.split():
        tex=overrides.get(face,texture)
        faces[face]={'uv':[0,0,16,16],'texture':'#'+tex}
        if tex=='screen_on': faces[face]['light_emission']=12
    return {'from':start,'to':end,'faces':faces}

def display(z,x,y,right,top,view):
    return {'from':[x,y,z-0.04],'to':[right,top,z],'light_emission':12,'shade':False,
            'faces':{'north':{'uv':[0,0,16,16],'texture':f'#view{view}'}}}

variants={}
for suffix in ('','_on'):
    name='pixelpc:block/computer'+suffix
    parts=[
        part([1,0,5],[15,3,16],'shell',north='drive'+suffix,south='vents'),
        part([3,3,8],[13,4,14],'base'),
        part([1,4,5],[15,15,12],'shell',north='screen'+suffix),
        part([2,5,12],[14,14,16],'vents',up='shell',down='shell'),
        part([3,0,0],[15,1,4],'base',up='keys'),
        part([0,0,1],[2,1,4],'base',up='mouse')]
    if suffix: parts.append(display(5, 1.4, 6.6, 14.6, 13.9, 0))
    textures={f['texture'][1:] for p in parts for f in p['faces'].values()}
    write(assets/f'models/block/computer{suffix}.json', {
        'parent':'minecraft:block/block','textures':{'particle':'#shell',**{t:'pixelpc:block/'+t for t in sorted(textures)}},
        'display':{'gui':{'rotation':[25,210,0],'translation':[0,0,0],'scale':[0.71]*3},
                   'fixed':{'rotation':[0,180,0],'translation':[0,0,0],'scale':[0.8]*3}},
        'elements':parts})
    for i,d in enumerate(('north','east','south','west')):
        variants[f'facing={d},lit={str(bool(suffix)).lower()}']={'model':name,'y':90*i}
write(assets/'blockstates/computer.json',{'variants':variants})
write(assets/'items/computer.json',{'model':{'type':'minecraft:model','model':'pixelpc:block/computer_on'}})
for lang,label in [('en_us','Computer'),('ru_ru','Компьютер'),('uk_ua',"Комп’ютер")]:
    path=assets/f'lang/{lang}.json'
    if not path.exists(): write(path,{'block.pixelpc.computer':label})
item='pixelpc:computer'
write(data/'recipe/computer.json',{'type':'minecraft:crafting_shaped','category':'misc',
    'pattern':['IGI','IRI',' B '], 'key':{'I':'minecraft:iron_ingot','G':'minecraft:glass_pane','R':'minecraft:redstone','B':'minecraft:stone_button'},
    'result':{'id':item}})
write(data/'loot_table/blocks/computer.json',{'type':'minecraft:block','pools':[{'rolls':1,
    'entries':[{'type':'minecraft:item','name':item}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
write(root/'data/minecraft/tags/block/mineable/pickaxe.json',{'replace':False,'values':[item]})

# Graphite workstation: brushed edges, inset I/O and two-tone LED fan rings.
bevel(0,0,64,64,'232734','444b5c','10131f')
save('metal')
bevel(0,0,64,64,'424b5b','737f91','171d2a')
save('silver')
bevel(0,0,64,64,'10131c','343e53','070910')
save('glass')
bevel(0,0,64,64,'1e2030','5fe6f2','915eef')
for i in range(16):
    rect(1+i*4,61,3,1,'8067cb')
    rect(46+i,4+i,1,1,'37304b')
save('mat')
bevel(0,0,64,64,'171727','535775','0e1120')
for j in range(5):
    for i in range(14):
        if j==4 and 3<i<10: continue
        col='8c68fa' if (i,j) in ((0,0),(13,2)) else '38394d'
        bevel(4+i*4,3+j*12,24 if (j,i)==(4,3) else 4,10,col,'676983','191d24')
        rect(5+i*4,6+j*12,2,2,['70f5df','58c6ed','719dfa','966eed','c266ed'][j])
save('rgbkeys')
bevel(0,0,64,64,'282b3b','585976','0a111b')
rect(1,30,62,2,'0a111b')
rect(31,32,2,32,'111422')
rect(27,36,10,16,'55e4f2')
rect(24,11,16,3,'a473ff')
save('rgbmouse')
def fan(x,y,r,on,stretch=1):
    for dy in range(-r,r+1):
        for dx in range(-r*stretch,r*stretch+1):
            dist=((dx/stretch)**2+dy*dy)**0.5
            if dist>r: continue
            color='181d2d'
            if on and dist>r-3: color='72ebff' if dy<0 else '9565fa'
            elif dist>r-2: color='393c50'
            elif dist<r*0.27: color='657091' if not on else 'b9f6ff'
            elif (dx+dy)%5<2: color='2b354a'
            rect(x+dx,y+dy,1,1,color)
for on in (False,True):
    suffix='_on' if on else ''
    bevel(0,0,64,64,'131824','3b4250','0a0e17')
    for y in (14,32,50): fan(32,y,8,on,2)
    rect(4,3,6,2,'6ef6ea' if on else '434650')
    rect(49,3,10,1,'696c76')
    if on:
        for y in range(8,60): rect(5,y,1,1,'6de9fc' if y<32 else 'a566fa')
    save('panel'+suffix)
    bevel(0,0,64,64,'101521','404958','0b0c12')
    rect(4,4,56,46,'1c2130')
    for x in (8,13,18): rect(x,8,3,18,'6abdff' if on else '393c50')
    fan(41,17,11,on)
    bevel(7,31,49,14,'2e384f','4a536f','131629')
    rect(8,33,44,2,'986bf5' if on else '161925')
    for x in (16,32,47): fan(x,40,5,on)
    for i in range(4): rect(42,53+i*2,16,1,'30374a')
    save('side'+suffix)
display_options={'gui':{'rotation':[25,210,0],'translation':[0,0,0],'scale':[0.74]*3}}
for kind in ('tower','monitor','keyboard'):
    variants={}
    for view in range(-1,8 if kind=='monitor' else 1 if kind=='tower' else 0):
        suffix='' if view<0 else '_on'+str(view)
        if kind=='tower':
            frame='_on' if suffix else ''
            parts=[part([4,0.5,1.5],[12,16,15],'metal',west='side'+frame,east='side'+frame),
                   part([4,0.5,1],[12,16,1.5],'metal',north='panel'+frame),
                   part([4.5,0,2],[11.5,0.5,4],'metal'),part([4.5,0,12],[11.5,0.5,14],'metal')]
        elif kind=='keyboard':
            parts=[part([0,0,4],[16,0.25,12],'mat'),part([4.5,0.25,6],[15.5,1.25,10],'metal',up='rgbkeys'),
                   part([1,0.25,6.5],[3.5,1.5,10],'metal',up='rgbmouse')]
            for obj in parts[:2]: obj['faces']['up']['rotation']=180
        else:
            parts=[part([3,0,6],[13,0.5,12],'metal'),part([7.1,0.5,7.5],[8.9,7,8.5],'silver'),
                   part([4,5,7.5],[12,12,8.25],'metal'),
                   part([0,3,6.5],[16,15,7.5],'metal',north='glass'),
                   part([0,3,6.45],[16,3.55,6.5],'silver')]
            if suffix: parts.append(display(6.45,0.28,3.6,15.72,14.75,view))
        textures={f['texture'][1:] for p in parts for f in p['faces'].values()}
        write(assets/f'models/block/{kind}{suffix}.json',{'parent':'minecraft:block/block',
              'textures':{'particle':'pixelpc:block/metal',**{t:'pixelpc:block/'+t for t in sorted(textures)}},
              'display':display_options,'elements':parts})
        for i,d in enumerate(('north','east','south','west')):
            key=f'facing={d}'
            if kind!='keyboard': key+=',lit='+str(bool(suffix)).lower()
            if kind=='monitor' and suffix: key+=f',view={view}'
            variants[key]={'model':f'pixelpc:block/{kind}{suffix}','y':90*i}
    write(assets/f'blockstates/{kind}.json',{'variants':variants})
    write(assets/f'items/{kind}.json',{'model':{'type':'minecraft:model','model':f'pixelpc:block/{kind}'}})
    write(data/f'loot_table/blocks/{kind}.json',{'type':'minecraft:block','pools':[{'rolls':1,
        'entries':[{'type':'minecraft:item','name':'pixelpc:'+kind}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
    pattern={'tower':['II','IR','IB'],'monitor':['GGG','GIG',' I '],'keyboard':['BB','WW']}[kind]
    keys={'I':'iron_ingot','G':'glass_pane','R':'redstone','B':'stone_button','W':'black_carpet'}
    write(data/f'recipe/{kind}.json',{'type':'minecraft:crafting_shaped','category':'misc','pattern':pattern,
        'key':{k:'minecraft:'+v for k,v in keys.items() if k in ''.join(pattern)},'result':{'id':'pixelpc:'+kind}})
write(root/'data/minecraft/tags/block/mineable/pickaxe.json',{'replace':False,'values':['pixelpc:'+k for k in ('computer','tower','monitor','keyboard')]})
write(data/'recipe/disassemble.json',{'type':'minecraft:crafting_shapeless','category':'misc',
    'ingredients':['pixelpc:computer','minecraft:leather','minecraft:string'],'result':{'id':'minecraft:bundle',
    'components':{'minecraft:bundle_contents':[{'id':'pixelpc:'+kind,'count':1} for kind in ('tower','monitor','keyboard')]}}})
for lang,words in {'en_us':['PC tower','Monitor','Keyboard and mouse mat','Power on a tower next to the monitor'],
                   'ru_ru':['Системный блок','Монитор','Клавиатура и мышь на коврике','Включи системный блок рядом с монитором'],
                   'uk_ua':['Системний блок','Монітор','Клавіатура та миша на килимку','Увімкни системний блок поруч із монітором']}.items():
    path=assets/f'lang/{lang}.json'
    obj=json.loads(path.read_text(encoding='utf8'))
    obj.update(dict(zip(['block.pixelpc.tower','block.pixelpc.monitor','block.pixelpc.keyboard','gui.pixelpc.connect'],words)))
    write(path,obj)


# The desk top tiles independently. Trim and supports only occur on exposed edges.
rect(0,0,64,64,'262939')
for y in range(64):
    for x in range(64):
        if (x + y) % 8 in (0,1):
            rect(x,y,1,1,'282c3c')
save('carbon')
for name,color in [('aqua','57e0de'),('violet','8d71fc'),('rubber','10131d')]:
    rect(0,0,64,64,color)
    save(name)

def furniture(name,parts,display=display_options):
    textures={f['texture'][1:] for p in parts for f in p['faces'].values()}
    write(assets/f'models/block/{name}.json',{'parent':'minecraft:block/block',
        'textures':{'particle':'pixelpc:block/metal',**{t:'pixelpc:block/'+t for t in sorted(textures)}},
        'display':display,'elements':parts})

def furnish_item(kind,names,pattern,ingredients,count=1):
    item='pixelpc:'+kind
    write(assets/f'items/{kind}.json',{'model':{'type':'minecraft:model','model':'pixelpc:block/'+kind}})
    write(data/f'loot_table/blocks/{kind}.json',{'type':'minecraft:block','pools':[{'rolls':1,
        'entries':[{'type':'minecraft:item','name':item}],'conditions':[{'condition':'minecraft:survives_explosion'}]}]})
    write(data/f'recipe/{kind}.json',{'type':'minecraft:crafting_shaped','category':'misc','pattern':pattern,
        'key':{k:'minecraft:'+v for k,v in ingredients.items()},'result':{'id':item,'count':count}})
    for lang,name in zip(('en_us','ru_ru','uk_ua'),names):
        path=assets/f'lang/{lang}.json'
        obj=json.loads(path.read_text(encoding='utf8'))
        obj['block.pixelpc.'+kind]=name
        write(path,obj)
    path=root/'data/minecraft/tags/block/mineable/pickaxe.json'
    obj=json.loads(path.read_text())
    obj['values'].append(item)
    write(path,obj)

top=[part([0,14.5,0],[16,16,16],'rubber',up='carbon')]
leg=[part([1,0,1],[3,14.5,3],'metal'),part([0.8,0,0.8],[3.2,0.8,3.2],'rubber'),
     part([1,1,1],[3,1.5,3],'violet'),part([1,12,1],[3,14.5,3],'silver')]
for p in leg[2:]:
    p['from'][0]=p['from'][2]=0.95
    p['to'][0]=p['to'][2]=3.05
trim=[part([0,14,0],[16,14.5,0.75],'aqua')]
for name,pieces in [('top',top),('leg',leg),('trim',trim)]:
    furniture('desk_'+name,pieces)
directions=['north','east','south','west']
multi=[{'apply':{'model':'pixelpc:block/desk_top'}}]
for i,d in enumerate(directions):
    multi.append({'when':{d:'false'},'apply':{'model':'pixelpc:block/desk_trim','y':90*i}})
    multi.append({'when':{d:'false',directions[i-1]:'false'},'apply':{'model':'pixelpc:block/desk_leg','y':90*i}})
write(assets/'blockstates/desk.json',{'multipart':multi})
desk=list(top)
for x in (0,12):
    for z in (0,12):
        for piece in leg:
            obj=json.loads(json.dumps(piece))
            for side in ('from','to'):
                obj[side][0]+=x
                obj[side][2]+=z
            desk.append(obj)
desk+=trim+[part([0,14,15.25],[16,14.5,16],'aqua'),part([0,14,0.75],[0.75,14.5,15.25],'aqua'),
            part([15.25,14,0.75],[16,14.5,15.25],'aqua')]
furniture('desk',desk)
furnish_item('desk',['Modular desk','Секция стола','Секція столу'],['PPP','IRI','I I'],
             {'P':'dark_oak_slab','I':'iron_ingot','R':'redstone'},3)

# Racing seat with upholstered side bolsters, neck pad, wheel base and adjustable arms.
bevel(0,0,64,64,'191b29','363b51','0f111b')
for y in range(5,61,5):
    rect(3,y,1,3,'646880')
    rect(60,y,1,3,'646880')
save('leather')
for i in range(8):
    rect(16+i*2,17+i*2,3,4,'64ebdf')
    rect(45-i*2,17+i*2,3,4,'64ebdf')
    rect(16+i*2,28+i*2,3,4,'876fed')
    rect(45-i*2,28+i*2,3,4,'876fed')
save('badge')

base=[part([6,1.2,6],[10,4,10],'metal'),part([6.8,4,6.8],[9.2,7,9.2],'silver'),
      part([6,5.75,6],[10,6.25,10],'violet'),part([2,7,1],[14,8,14],'rubber'),
      part([3,8,1],[13,10,12],'leather'),part([3,8,12],[13,16,15],'leather'),
      part([4,10,10.9],[12,13,12],'carbon')]
for x,z in ((1,7),(13,7),(7,1),(7,13)):
    base.append(part([x,0,z],[x+2,2,z+2],'rubber'))
    base.append(part([min(7,x),1.5,min(7,z)],[max(9,x+2),2.6,max(9,z+2)],'metal'))
for x in (1.5,12.5):
    base.extend([part([x,8,1.5],[x+2,10.5,12],'carbon'),
                 part([x,9,1.45],[x+2,9.5,1.5],'aqua'),
                 part([x,10.5,11.5],[x+2,16,15.1],'metal'),
                 part([x,10.5,11.4],[x+2,16,11.5],'violet')])
for x in (0.25,13.25):
    base.extend([part([x+0.6,7,6],[x+1.9,13,8],'silver'),
                 part([x,12.6,3],[x+2.5,14,10.5],'rubber'),
                 part([x,12.5,3],[x+2.5,12.65,10.5],'aqua')])
back=[part([3,0,12],[13,6,15],'leather'),part([4,6,12],[12,10.5,15],'leather'),
      part([4,5.5,10.8],[12,9.5,12],'leather',north='badge'),
      part([4.5,6,15],[11.5,10,15.1],'badge'),part([3.5,10.5,12],[12.5,11,15],'violet')]
for x in (1.5,12.5):
    back.extend([part([x,0,11.5],[x+2,5.5,15.1],'metal'),
                 part([x,0,11.4],[x+2,5.5,11.5],'violet')])
for x in (1,13.5):
    back.append(part([x,1,11.7],[x+1.5,5,15.2],'carbon'))
for x in (3,11.5):
    back.extend([part([x,5.5,11.8],[x+1.5,10.5,15.1],'carbon'),
                 part([x,6,11.7],[x+1.5,10,11.8],'aqua')])
furniture('chair_lower',base)
furniture('chair_upper',back)
full=json.loads(json.dumps(back))
for p in full:
    for end in ('from','to'): p[end][1]+=16
furniture('chair',base+full,{'gui':{'rotation':[19,212,0],'translation':[0,-2.6,0],'scale':[0.49]*3},
    'ground':{'scale':[0.25]*3,'translation':[0,3,0],'rotation':[0,0,0]}})
write(assets/'blockstates/chair.json',{'variants':{
    f'facing={d},half={half}':{'model':'pixelpc:block/chair_'+half,'y':90*i}
    for half in ('upper','lower') for i,d in enumerate(directions)}})
furnish_item('chair',['Gaming chair','Игровое кресло','Ігрове крісло'],[' L ','WLW','III'],
             {'W':'black_wool','L':'leather','I':'iron_ingot'})
path=data/'loot_table/blocks/chair.json'
loot=json.loads(path.read_text())
loot['pools'][0]['conditions'].append({'condition':'minecraft:block_state_property',
      'block':'pixelpc:chair','properties':{'half':'lower'}})
write(path,loot)

# Preserve the same key and mouse orientation when fitted below the monitor.
docked=json.loads((assets/'models/block/keyboard.json').read_text())['elements']
for elem in docked:
    for end in ('from','to'):
        elem[end][2]=round((elem[end][2]-4)*0.725,3)
furniture('keyboard_docked',docked)
path=assets/'blockstates/monitor.json'
layers=[{'when':dict(pair.split('=') for pair in key.split(',')),'apply':model}
        for key,model in json.loads(path.read_text())['variants'].items()]
for i,d in enumerate(directions):
    layers.append({'when':{'facing':d,'keyboard':'true'},'apply':{'model':'pixelpc:block/keyboard_docked','y':90*i}})
    layers.append({'when':{'facing':d,'webcam':'true'},'apply':{'model':'pixelpc:block/webcam_docked','y':90*i}})
write(path,{'multipart':layers})
path=data/'loot_table/blocks/monitor.json'
loot=json.loads(path.read_text())
# Only a fitted monitor carries the component, so plain monitors still stack with crafted ones.
loot['pools'][0]['entries'][0]['functions']=[{'function':'minecraft:copy_state','block':'pixelpc:monitor',
    'properties':['webcam'],'conditions':[{'condition':'minecraft:block_state_property',
    'block':'pixelpc:monitor','properties':{'webcam':'true'}}]}]
loot['pools'].append({'rolls':1,'entries':[{'type':'minecraft:item','name':'pixelpc:keyboard'}],
        'conditions':[{'condition':'minecraft:survives_explosion'},
            {'condition':'minecraft:block_state_property','block':'pixelpc:monitor','properties':{'keyboard':'true'}}]})
write(path,loot)

# Desktop accessories
for name,color in [('porcelain','edf1ff'),('ice','bdcced'),('indigo','526dfb'),
                   ('signal','ff586d'),('graphite','383f55')]:
    rect(0,0,64,64,color)
    save(name)
rect(0,0,64,64,'121723')
for y in range(0,64,4):
    for x in range((y//4)%2*2,62,4):
        rect(x,y,2,2,'4b5268' if y<24 else '393f54')
save('mesh')
mic=[part([4,0,4],[12,0.55,12],'rubber'),part([4.4,0.55,4.4],[11.6,0.9,11.6],'graphite'),
     part([5,0.9,5],[11,1.15,11],'metal'),part([7.1,1,7.1],[8.9,4.7,8.9],'metal'),
     part([7,2,7],[9,2.35,9],'aqua'),part([6.7,3.7,6.7],[9.3,4.9,9.3],'graphite'),
     part([4.5,4.9,7.35],[11.5,5.5,8.65],'metal'),
     part([6,6,6],[10,9.9,10],'metal'),part([6,9.9,6],[10,10.3,10],'aqua'),
     part([5.85,10.3,5.85],[10.15,13.5,10.15],'mesh'),part([6.25,13.5,6.25],[9.75,14,9.75],'mesh'),
     part([7.35,7.3,5.65],[8.65,8.6,6],'silver'),part([7.9,8,5.6],[8.1,8.6,5.65],'rubber'),
     part([7.7,9,5.9],[8.3,9.35,6],'signal')]
for x in (4.5,10.9):
    mic.append(part([x,5.5,7.35],[x+0.6,9.5,8.65],'graphite'))
for x in (4.25,10):
    mic.append(part([x,8.2,7.15],[x+1.75,9.1,8.85],'silver'))

console=[part([8,0,2],[15,0.65,15],'rubber'),part([9,0.65,3],[14,1.2,14],'graphite'),
         part([10,1,2.7],[13,15.25,14.4],'rubber',up='mesh'),
         part([10.2,1.6,2.55],[10.45,14.9,2.7],'indigo'),
         part([12.55,1.6,2.55],[12.8,14.9,2.7],'indigo'),
         part([10.95,2.1,2.5],[12.05,2.35,2.7],'aqua'),
         part([10.85,3.1,2.5],[12.15,3.45,2.7],'graphite'),
         part([11.7,4.3,2.5],[12.05,8.8,2.7],'metal')]
for x,step in ((9.25,-1),(13,1)):
    for y,top,inset in ((1,2,0.4),(2,8,0.15),(8,13,0),(13,15,0.2),(15,16,0.5)):
        edge=x+step*inset
        console.append(part([min(x,edge),y,2-inset],[max(x,edge)+0.75,top,14.7+inset],
                            'porcelain',down='ice'))
console.extend([part([8.5,1.5,3],[9.15,7.7,12],'ice'),
                part([8.63,2,2.8],[8.88,6.9,3],'rubber'),
                # Separate the white grips and black centre so the front faces never overlap.
                part([1,0.55,3],[2.5,1.65,5.8],'porcelain'),
                part([5.5,0.55,3],[7,1.65,5.8],'porcelain'),
                part([1,0.55,5.8],[7,1.65,6.7],'porcelain'),
                part([2.5,0.4,3],[5.5,1.7,5.8],'rubber'),
                part([3,1.7,5],[5,1.9,6.45],'graphite'),
                part([5.5,1.65,4.83],[6,1.9,5.16],'rubber'),
                part([6.32,1.65,4.83],[6.8,1.9,5.16],'rubber'),
                part([6,1.65,4.4],[6.32,1.9,5.65],'rubber')])
for x in (0.6,5.9):
    console.append(part([x,0,2],[x+1.5,1.5,5.7],'porcelain'))
for x in (2.55,4.65):
    console.append(part([x,1.7,3.55],[x+0.8,2.15,4.35],'graphite'))
for x,z,col in [(1.6,4.45,'aqua'),(1.15,4.9,'violet'),(2.05,4.9,'signal'),(1.6,5.35,'indigo')]:
    console.append(part([x,1.65,z],[x+0.33,1.91,z+0.33],col))

def tabletop(parts,scale):
    # Scale about the centre of the base to keep the model resting on the desk.
    scaled=json.loads(json.dumps(parts))
    for element in scaled:
        for corner in ('from','to'):
            x,y,z=element[corner]
            element[corner]=[round(8+(x-8)*scale,5),round(y*scale,5),round(8+(z-8)*scale,5)]
    return scaled

for name,parts in [('microphone',mic),('console',console)]:
    if name=='microphone':
        furniture(name,tabletop(parts,0.625),{'gui':{'rotation':[25,210,0],'translation':[0,4,0],'scale':[1.18]*3}})
    else:
        furniture(name,parts)
    write(assets/f'blockstates/{name}.json',{'variants':{
        'facing='+d:{'model':'pixelpc:block/'+name,'y':90*i} for i,d in enumerate(directions)}})
# Variant rotations accept quarter turns. Rotate the model elements around the stand for half steps.
diagonal=tabletop(mic,0.625)
for element in diagonal:
    element['rotation']={'origin':[8,0,8],'axis':'y','angle':-45}
furniture('microphone_diagonal',diagonal)
write(assets/'blockstates/microphone.json',{'variants':{
    f'facing={d},diagonal={flag}':{'model':'pixelpc:block/microphone'+suffix,'y':90*i}
    for i,d in enumerate(directions) for flag,suffix in [('false',''),('true','_diagonal')]}})
furnish_item('microphone',['Studio microphone','Студийный микрофон','Студійний мікрофон'],
             [' W ','IRI',' I '],{'W':'black_wool','R':'redstone','I':'iron_nugget'})
furnish_item('console',['Game console','Игровая приставка','Ігрова приставка'],
             ['QBQ','QRQ',' I '],{'Q':'quartz','B':'black_concrete','R':'redstone','I':'iron_ingot'})

# One jewel case per layer. The spines and disc labels vary with the stack height.
cases=[]
variants={}
for index,(accent,ink) in enumerate([('aqua','51ebd6'),('violet','ac8aff'),('signal','ff6484'),('indigo','668dff')]):
    bevel(0,0,64,64,'181f34','53627e','070c17')
    for y in range(64):
        for x in range(64):
            r=(x-32)**2+(y-32)**2
            if 12<r<=26**2:
                col=ink if r<11**2 else ('eef8fc' if r>24**2 or r<13**2 else 'b8cbe6')
                if r>13**2 and abs((x-32)-(y-32))<7: col=ink
                if r>13**2 and abs((x-32)+(y-32))<5: col='f0f9ff'
                rect(x,y,1,1,col)
    rect(3,3,2,58,ink)
    save('disc_'+str(index+1))
    y=index*1.25
    x=[3,3.4,2.9,3.2][index]
    z=[3,2.6,3.2,3][index]
    cases.extend([part([x,y,z],[x+10,y+0.25,z+10],'rubber'),
                  part([x,y+0.25,z],[x+10,y+1.05,z+10],accent),
                  part([x,y+1.05,z],[x+10,y+1.25,z+10],'graphite',up='disc_'+str(index+1)),
                  part([x+1,y+0.45,z-0.03],[x+4,y+0.85,z],'rubber')])
    name='disc' if not index else 'disc_'+str(index+1)
    furniture(name,tabletop(cases,0.5),{'gui':{'rotation':[55,210,0],'translation':[0,8,0],'scale':[2.1]*3}})
    for i,d in enumerate(directions):
        variants[f'facing={d},discs={index+1}']={'model':'pixelpc:block/'+name,'y':i*90}
write(assets/'blockstates/disc.json',{'variants':variants})
furnish_item('disc',['Game disc','Игровой диск','Ігровий диск'],[' P ','PIP',' P '],
             {'P':'paper','I':'iron_nugget'},4)
write(data/'loot_table/blocks/disc.json',{'type':'minecraft:block','pools':[
    {'rolls':1,'entries':[{'type':'minecraft:item','name':'pixelpc:disc',
        'functions':[{'function':'minecraft:set_count','count':n}]}],
     'conditions':[{'condition':'minecraft:block_state_property','block':'pixelpc:disc','properties':{'discs':str(n)}},
                   {'condition':'minecraft:survives_explosion'}]} for n in range(1,5)]})

# Matched near-field monitors with recessed cones and contrasting LED rings.
speakers=[]
for x,led,rim in [(1,'aqua','52f7df'),(9.5,'violet','b890ff')]:
    bevel(0,0,64,64,'151925','38435c','080b16')
    for y in range(64):
        for u in range(64):
            r=((u-31.5)**2+(y-31.5)**2)**0.5
            if r>30: continue
            color=('070911' if r>28 else rim if r>25 else '121420' if r>21 else
                   '252f45' if r>18 else '38435c' if r>11 and u+y<63 else
                   '222838' if r>11 else '090e1b' if r>8 else '585e76' if u+y<60 else '2d3245')
            rect(u,y,1,1,color)
    save('driver_'+led)
    speakers.extend([
        part([x+.3,0,5.5],[x+5.2,.5,10.5],'rubber'),
        part([x,.5,5.25],[x+5.5,9,11],'graphite'),
        part([x+.25,.75,5.1],[x+5.25,8.75,5.25],'rubber'),
        part([x+.5,1.25,5],[x+5,5.75,5.1],'metal',north='driver_'+led),
        part([x+1.5,6,5],[x+4,8.5,5.1],'metal',north='driver_'+led),
        part([x+2,.8,5],[x+3.5,1,5.1],led)])
furniture('speaker',speakers)
write(assets/'blockstates/speaker.json',{'variants':{
    'facing='+d:{'model':'pixelpc:block/speaker','y':90*i} for i,d in enumerate(directions)}})
furnish_item('speaker',['Desktop speakers','Колонки','Колонки'],['WWW','RIR','WWW'],
             {'W':'black_wool','R':'redstone','I':'iron_ingot'})

# Clip-on webcam with a blue glass lens, a grille and a turquoise accent.
bevel(0,0,64,64,'121622','454d66','060a10')
for y in range(64):
    for x in range(64):
        r=(x-31.5)**2+(y-31.5)**2
        if r>31**2: continue
        c=('6c7e9e' if r>27**2 else '151a2b' if r>23**2 else '5375dc' if r>20**2
           else '233263' if r>13**2 else '090d24')
        if (x-23)**2+(y-21)**2<5**2: c='a4f4ff'
        rect(x,y,1,1,c)
save('webcam_lens')
camera=[
    part([7.15,15,6.45],[8.85,15.2,7.7],'rubber'),
    part([7.2,14.9,7.51],[8.8,15,7.69],'graphite'),
    part([6.5,15.2,6.25],[9.5,16,7.35],'graphite'),
    part([6.59,15.26,6.18],[9.41,15.94,6.25],'rubber'),
    part([7.65,15.25,6],[8.35,15.95,6.18],'metal',north='webcam_lens'),
    part([8.65,15.4,6.16],[9.23,15.8,6.18],'mesh'),
    part([6.91,15.54,6.16],[7.22,15.66,6.18],'aqua')]
furniture('webcam_docked',camera)
monitor=json.loads((assets/'models/block/monitor.json').read_text())['elements']
furniture('monitor_webcam',monitor+camera)
loose=json.loads(json.dumps(camera))
for el in loose:
    for corner in ('from','to'):
        el[corner]=[round(8+(v-c)*4.5,4) for v,c in zip(el[corner],[8,15.45,6.85])]
furniture('webcam',loose,{'gui':{'rotation':[20,205,0],'scale':[1.02]*3},
    'ground':{'scale':[0.55]*3},'fixed':{'rotation':[0,180,0]},
    'firstperson_righthand':{'rotation':[0,165,0],'scale':[0.6]*3},
    'thirdperson_righthand':{'rotation':[60,180,0],'scale':[0.4]*3}})
def model_ref(name):
    return {'type':'minecraft:model','model':'pixelpc:block/'+name}
write(assets/'items/webcam.json',{'model':model_ref('webcam')})
write(assets/'items/monitor.json',{'model':{'type':'minecraft:select','property':'minecraft:block_state',
    'block_state_property':'webcam','cases':[{'when':'true','model':model_ref('monitor_webcam')}],
    'fallback':model_ref('monitor')}})
write(data/'recipe/webcam.json',{'type':'minecraft:crafting_shaped','category':'misc',
    'pattern':['IGI',' R '],'key':{'I':'minecraft:iron_nugget','G':'minecraft:glass_pane','R':'minecraft:redstone'},
    'result':{'id':'pixelpc:webcam','count':1}})
for lang,title in [('en_us','Webcam'),('ru_ru','Веб-камера'),('uk_ua','Вебкамера')]:
    path=assets/f'lang/{lang}.json'
    obj=json.loads(path.read_text(encoding='utf8'))
    obj['item.pixelpc.webcam']=title
    write(path,obj)

# PixelCore M1. Raised heat spreader, routed substrate and a contact grid underneath.
pixels = [['095148']*64 for _ in range(64)]
bevel(0,0,64,64,'147963','46bd91','073e3f')
for n in range(8,58,6):
    for edge in (3,53):
        rect(n,edge,2,8,'63c596')
        rect(edge,n,8,2,'63c596')
    for edge in (2,58):
        bevel(n-1,edge,4,4,'e6ab45','ffed99','9f6025')
        bevel(edge,n-1,4,4,'e6ab45','ffed99','9f6025')
for i in range(6):
    rect(1,62-i,6-i,1,'fff39c')
save('cpu_board')
pixels = [['10453e']*64 for _ in range(64)]
for y in range(3,60,5):
    for x in range(3,60,5):
        if not (22<x<42 and 22<y<42):
            bevel(x,y,4,4,'f0b338','ffe887','aa6623')
for x in (25,33):
    for y in (25,33):
        bevel(x,y,6,6,'35405b','78839c','16222d')
save('cpu_contacts')
pixels = [['465675']*64 for _ in range(64)]
bevel(0,0,64,64,'a7bdcf','f6ffff','677990')
for y in range(3,61):
    shade=228-y//2+(y%3)*3
    rect(3,y,58,1,bytes([shade-11,shade,shade+10]).hex())
for i,line in enumerate(('100010010','110110110','101010010','100010010','100010111')):
    for j,bit in enumerate(line):
        if bit=='1': rect(14+j*4,21+i*4,4,4,'253953')
rect(14,46,36,4,'138d98')
save('cpu_lid')
cpu_parts=[
    part([1,1,7.5],[15,15,8.5],'cpu_board',south='cpu_contacts'),
    part([2.8,2.8,7],[13.2,13.2,7.5],'graphite'),
    part([3,3,6],[13,13,7],'metal',north='cpu_lid')]
cpu_view={'gui':{'rotation':[17,202,-12],'scale':[0.94]*3},
          'fixed':{'rotation':[0,180,0]},'ground':{'rotation':[90,0,0],'scale':[0.48]*3}}
for side,angle in [('righthand',155),('lefthand',205)]:
    cpu_view['firstperson_'+side]={'rotation':[0,angle,0],'scale':[0.53]*3}
    cpu_view['thirdperson_'+side]={'rotation':[55,180,0],'scale':[0.38]*3}
write(assets/'models/item/cpu_m1.json',{'parent':'minecraft:block/block',
    'textures':{'particle':'pixelpc:block/cpu_board',**{k:'pixelpc:block/'+k
        for k in ('cpu_board','cpu_contacts','cpu_lid','graphite','metal')}},
    'display':cpu_view,'elements':cpu_parts})
write(assets/'items/cpu_m1.json',{'model':{'type':'minecraft:model','model':'pixelpc:item/cpu_m1'}})
write(data/'recipe/cpu_m1.json',{'type':'minecraft:crafting_shaped','category':'misc',
    'pattern':['GRG','CQC','GRG'],'key':{'G':'minecraft:gold_nugget','R':'minecraft:redstone',
    'C':'minecraft:copper_ingot','Q':'minecraft:quartz'},'result':{'id':'pixelpc:cpu_m1','count':1}})
for lang,title in [('en_us','PixelCore M1 Processor'),('ru_ru','Процессор PixelCore M1'),('uk_ua','Процесор PixelCore M1')]:
    path=assets/f'lang/{lang}.json'
    obj=json.loads(path.read_text(encoding='utf8'))
    obj['item.pixelpc.cpu_m1']=title
    write(path,obj)

# PC-01 parts. Keep game IDs in sync with PcPart.
def component(key,names,pattern,parts):
    textures={face['texture'][1:] for el in parts for face in el['faces'].values()}
    write(assets/f'items/{key}.json',{'model':{'type':'minecraft:model','model':'pixelpc:item/'+key}})
    model={'parent':'minecraft:block/block','textures':{'particle':'pixelpc:block/graphite',
        **{t:'pixelpc:block/'+t for t in sorted(textures)}},'display':cpu_view,'elements':parts}
    path=assets/f'models/item/{key}.json'
    path.write_text(json.dumps(model,indent=2).split('"elements":')[0]+'"elements": [\n'+
        ',\n'.join('    '+json.dumps(el,separators=(',',':')) for el in parts)+'\n  ]\n}\n',encoding='utf8')
    ingredients=dict(I='iron_ingot',C='copper_ingot',G='gold_ingot',D='diamond',R='redstone',
                     Q='quartz',A='amethyst_shard',L='lapis_lazuli',N='gold_nugget',B='iron_bars')
    write(data/f'recipe/{key}.json',{'type':'minecraft:crafting_shaped','category':'misc',
        'pattern':pattern,'key':{k:'minecraft:'+ingredients[k] for k in sorted(set(''.join(pattern))-{' '})},
        'result':{'id':'pixelpc:'+key,'count':1}})
    for lang,label in zip(('en_us','ru_ru','uk_ua'),names):
        path=assets/f'lang/{lang}.json'
        obj=json.loads(path.read_text(encoding='utf8'))
        obj['item.pixelpc.'+key]=label
        write(path,obj)

pixels=[['101625']*64 for _ in range(64)]
import math
for y in range(64):
    for x in range(64):
        dx,dy=x-31.5,y-31.5
        radius=math.hypot(dx,dy)
        if 27<radius<30: pixels[y][x]='65738a'
        if 8<radius<=26 and (math.atan2(dy,dx)*9+radius*.13)%(2*math.pi)<4:
            pixels[y][x]='51647a' if dx+dy>0 else '8297ae'
        if radius<=8: pixels[y][x]='b1f4f3' if radius>6 else '22879d'
save('pc_fan')
pixels=[['845224']*64 for _ in range(64)]
for x in range(0,64,4): rect(x,0,3,64,'ffcd59')
save('pc_gold')
for tier,(color,material) in enumerate(zip(('30e9cb','579afe','da77ff'),'CGD')):
    accent='pc_trim'+str(tier)
    pixels=[[color]*64 for _ in range(64)]
    save(accent)
    vram=4<<tier
    gpu=[part([1,5,7],[15,11,9],'graphite'),part([1,10.6,6.7],[15,11.3,8.9],accent),
         part([0.5,4.5,6.7],[1.2,12,9.4],'metal'),part([3,4.25,7.5],[10,5,8],'pc_gold')]
    for j in range(tier+1):
        x=8+(j-tier/2)*4.5
        gpu.append(part([x-2.15,5.5,6.4],[x+2.15,9.8,7],'rubber',north='pc_fan'))
    component('gpu_'+str(vram),[f'{s} Prism G{vram} · {vram} {u}' for s,u in
        [('GPU','GB'),('Видеокарта','ГБ'),('Відеокарта','ГБ')]],['IBI','R'+material+'R','NQN'],gpu)
    ram=8<<tier
    stick=[part([1,6.5,7.5],[15,10,8.5],'cpu_board'),part([1,9.5,7],[15,10.3,8.6],accent),
           part([1.4,5.8,7.6],[7,6.5,8.4],'pc_gold'),part([7.6,5.8,7.6],[14.6,6.5,8.4],'pc_gold')]
    for x in range(2,14,2): stick.append(part([x,6.9,7],[x+1.5,9,7.5],'graphite'))
    component('ram_'+str(ram),[f'{s} Pulse · {ram} {u}' for s,u in
        [('RAM','GB'),('ОЗУ','ГБ'),('ОЗП','ГБ')]],['R'+material+'R','NNN'],stick)
for pro in (False,True):
    key='board_pro' if pro else 'board_mini'
    title='Orbit Pro · 2×32' if pro else 'Orbit Mini · 1×16'
    board=[part([1,1,7.5],[15,15,8.5],'cpu_board'),part([3,7,7],[9,13,7.5],'metal'),
           part([3.5,7.5,6.8],[8.5,12.5,7],'cpu_contacts'),part([1,7,6.3],[2.5,14,7.5],'metal'),
           part([2,4,6.8],[13,5,7.5],'pc_trim1'),part([8,1.6,6.8],[13,3.5,7.5],'graphite')]
    for x in ([10,12] if pro else [11]): board.append(part([x,6,6.6],[x+1,14,7.5],'pc_trim2' if pro else 'pc_trim0'))
    component(key,[f'{s} {title} {u}' for s,u in [('Board','GB'),('Плата','ГБ'),('Плата','ГБ')]],
              ['CRC','QDQ' if pro else 'QIQ','GLG'],board)

# PC-02. The eight steps share a base and add one model per installed slot.
# ATM resources are maintained outside this generator.
pickaxe=root/'data/minecraft/tags/block/mineable/pickaxe.json'
tag=json.loads(pickaxe.read_text())
if 'pixelpc:atm' not in tag['values']:
    tag['values'].append('pixelpc:atm')
    write(pickaxe,tag)
furnish_item('assembly_bench',['PC assembly bench','Верстак для сборки ПК','Верстак для складання ПК'],
    ['ICI','RWR','I I'],dict(I='iron_ingot',C='copper_ingot',R='redstone',W='crafting_table'))
bench=[part([0,11,0],[16,13,16],'graphite',up='mat'),
       part([0,10,0],[16,11,16],'pc_trim0'),part([1,2,1],[15,3,15],'carbon'),
       part([2,4,1],[14,10,15],'rubber'),part([2,4,0.8],[14,6.8,1],'metal'),
       part([2,7,0.8],[14,9.8,1],'metal')]
for y in [5,8]: bench.append(part([6,y,0.45],[10,y+0.6,0.8],'silver'))
for x in [0,14]:
    for z in [0,14]: bench.append(part([x,0,z],[x+2,10,z+2],'graphite'))
    bench.append(part([x,13,14],[x+2,16,16],'metal'))
bench.extend([part([2,13,14],[14,16,16],'carbon'),part([3,14,13.8],[13,15,14],'pc_trim0')])
furniture('assembly_bench',bench)
steps={'assembly_bench':range(8),'assembly_case':range(1,8),'assembly_board':range(2,8),
       'assembly_cpu':range(3,8),'assembly_ram':range(4,8),'assembly_second':[5,7],'assembly_gpu':[6,7]}
furniture('assembly_case',[part([1,13,1],[15,13.5,13],'metal'),
    part([1,13.5,1],[2,15,13],'rubber'),part([14,13.5,1],[15,15,13],'rubber'),
    part([2,13.5,12],[14,15,13],'rubber')])
furniture('assembly_board',[part([2,13.5,2],[14,13.8,12],'cpu_board'),
    part([4,13.8,6],[9,14,11],'cpu_contacts')])
furniture('assembly_cpu',[part([4,14,6],[9,14.6,11],'metal',up='cpu_lid')])
for name,x in [('ram',10),('second',12)]:
    furniture('assembly_'+name,[part([x,13.8,5],[x+0.8,15.6,11],'graphite',up='pc_trim0')])
furniture('assembly_gpu',[part([3,13.8,2],[13,16,4],'graphite',up='pc_trim2'),
    part([4,13.9,1.8],[6,15.9,2],'metal',north='pc_fan'),part([10,13.9,1.8],[12,15.9,2],'metal',north='pc_fan')])
facings=['north','east','south','west']
write(assets/'blockstates/assembly_bench.json',{'multipart':[
    {'when':{'facing':face,'step':'|'.join(map(str,values))},'apply':{'model':'pixelpc:block/'+key,'y':i*90}}
    for key,values in steps.items() for i,face in enumerate(facings)]})

tower=[]
for i,face in enumerate(facings):
    for lit,suffix in [('false',''),('true','_on0')]:
        tower.append({'when':{'facing':face,'lit':lit},'apply':{'model':'pixelpc:block/tower'+suffix,'y':i*90}})
    for tier in range(3):
        key='pc_graphics'+str(tier)
        tower.append({'when':{'facing':face,'view':str(tier+1)},'apply':{'model':'pixelpc:block/'+key,'y':i*90}})
        if i: continue
        trim='pc_trim'+str(tier)
        card=[part([12,3,3],[12.2,7.5,14],'graphite'),part([12.2,7,3],[12.4,7.5,14],trim),
              part([4.5,2,0.85],[11.5,2.6,1],trim)]
        for j in range(tier+1):
            z=8.5+(j-tier/2)*3.5
            card.append(part([12.2,3.4,z-1.5],[12.45,6.4,z+1.5],'metal',east='pc_fan'))
        furniture(key,card)
write(assets/'blockstates/tower.json',{'multipart':tower})

hints={
 'case':['Insert a PC tower','Установи системный блок','Встанови системний блок'],
 'board':['Insert an Orbit board','Добавь плату Orbit','Додай плату Orbit'],
 'cpu':['Insert PixelCore M1','Установи PixelCore M1','Встанови PixelCore M1'],
 'mini':['Mini: one RAM stick, 8 or 16 GB','Mini · одна планка на 8 или 16 ГБ','Mini · одна планка на 8 або 16 ГБ'],
 'ram':['Insert RAM (8–32 GB)','Установи ОЗУ (8–32 ГБ)','Встанови ОЗП (8–32 ГБ)'],
 'more':['Add RAM or a GPU','Добавь вторую планку или видеокарту','Додай другу планку або відеокарту'],
 'gpu':['Insert a GPU','Установи видеокарту','Встанови відеокарту'],
 'full':['RAM slots full','Нет свободных слотов ОЗУ','Немає вільних слотів ОЗП'],
 'ready':['Empty hand: take PC · Sneak: undo','Пустая рука · ПКМ забрать ПК, Shift+ПКМ снять деталь','Порожня рука · ПКМ забрати ПК, Shift+ПКМ зняти деталь'],
 'invalid':['Invalid assembly','Сборка повреждена','Збірку пошкоджено'],
 'done':['PC assembled','ПК собран','ПК зібрано'],
 'bench':['Use a PC assembly bench','Используй верстак для сборки ПК','Використай верстак для складання ПК']}
for i,lang in enumerate(('en_us','ru_ru','uk_ua')):
    path=assets/f'lang/{lang}.json'
    obj=json.loads(path.read_text(encoding='utf8'))
    obj.update({'gui.pixelpc.pc.'+key:names[i] for key,names in hints.items()})
    write(path,obj)

# PC-03: retain the M1 footprint and mark the two faster processors.
for model,digit,accent,core in [(2,('111','001','111','100','111'),'225ecc','A'),
                                (3,('111','001','111','001','111'),'8b3bd0','D')]:
    pixels=[['465675']*64 for _ in range(64)]
    bevel(0,0,64,64,'a7bdcf','f6ffff','677990')
    for y in range(3,61):
        shade=228-y//2+(y%3)*3
        rect(3,y,58,1,bytes([shade-11,shade,shade+10]).hex())
    for y,m in enumerate(('10001','11011','10101','10001','10001')):
        for x,bit in enumerate(m+'0'+digit[y]):
            if bit=='1': rect(14+x*4,21+y*4,4,4,'253953')
    rect(14,46,36,4,accent)
    key='cpu_m'+str(model)
    save(key)
    names=[f'PixelCore M{model} Processor',f'Процессор PixelCore M{model}',f'Процесор PixelCore M{model}']
    component(key,names,['GRG','G'+core+'G','GQG'],cpu_parts[:2]+[part([3,3,6],[13,13,7],'metal',north=key)])
perf={
 'cpu':['Insert PixelCore M1, M2 or M3','Установи PixelCore M1, M2 или M3','Встанови PixelCore M1, M2 або M3'],
 'drive':['Storage','Накопитель','Накопичувач'],
 'boot':['Cold boot','Включение ПК','Увімкнення ПК'],
 'install':['Steamine installation','Установка игры в Steamine','Встановлення гри в Steamine'],
 'game':['New game launch','Запуск новой игры','Запуск нової гри'],
 'limit':['Game launch limited by','Запуск игры ограничивает','Запуск гри обмежує'],
 'tipRAM':['Close apps or install more RAM','Закрой приложения или добавь ОЗУ','Закрий застосунки або додай ОЗП'],
 'tipIO':['Use a faster drive for quicker loading','Установи более быстрый накопитель','Встанови швидший накопичувач'],
 'tipGPU':['A faster GPU loads graphics sooner','Видеокарта мощнее ускорит загрузку графики','Потужніша відеокарта швидше завантажить графіку'],
 'tipCPU':['A faster CPU starts games sooner','Более мощный процессор ускорит запуск','Потужніший процесор прискорить запуск']}
for i,lang in enumerate(('en_us','ru_ru','uk_ua')):
    path=assets/f'lang/{lang}.json'
    obj=json.loads(path.read_text(encoding='utf8'))
    obj.update({'gui.pixelpc.pc.'+key:names[i] for key,names in perf.items()})
    write(path,obj)

# Apply the independent Blockbench accessories after generating the monitor and its drops.
import runpy
runpy.run_path(str(Path(__file__).with_name("tools") / "peripherals.py"))
