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
        mint='85ffce'
        for i in range(4):
            for y in (14+i*2,26-i*2):
                rect(13+i*2,y,3,2,mint)
        rect(25,26,10,2,mint)
        for i in range(8):
            rect(13+5*i,39,4,3,mint if i<6 else '377276')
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
    for view in range(-1,5 if kind=='monitor' else 1 if kind=='tower' else 0):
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
            parts=[part([3,0,5],[13,0.5,11],'metal'),part([7.1,0.5,7.5],[8.9,7,8.5],'silver'),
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
