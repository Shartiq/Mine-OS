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

bevel(0,0,64,64,'24283a','7894bf','19202e')
rect(3,59,58,1,'65dabb')
save('mat')
for on in (False,True):
    bevel(0,0,64,64,cream,high,shade)
    for y in (6,15):
        bevel(5,y,54,8,shade,dark,high)
        rect(10,y+3,43,2,black)
    bevel(23,28,18,10,shade,high,dark)
    rect(26,30,11,5,'72ffd0' if on else black)
    for i in range(6): rect(8,44+2*i,48,1,dark)
    save('panel_on' if on else 'panel')
display_options={'gui':{'rotation':[25,210,0],'translation':[0,0,0],'scale':[0.74]*3}}
for kind in ('tower','monitor','keyboard'):
    variants={}
    for view in range(-1,5 if kind=='monitor' else 1 if kind=='tower' else 0):
        suffix='' if view<0 else '_on'+str(view)
        if kind=='tower':
            parts=[part([4,0,1],[12,16,15],'vents',north='panel_on' if suffix else 'panel',up='shell')]
        elif kind=='keyboard':
            parts=[part([0,0,4],[16,0.25,12],'mat'),part([4.5,0.25,6],[15.5,1.25,10],'base',up='keys'),
                   part([1,0.25,6.5],[3.5,1.5,10],'base',up='mouse')]
            for obj in parts: obj['faces']['up']['rotation']=180
        else:
            parts=[part([2,0,3],[14,1,13],'base'),part([6,1,6],[10,5,10],'base'),
                   part([0,4,2],[16,16,9],'shell',north='screen_on' if suffix else 'screen'),
                   part([2,5,9],[14,15,14],'vents',up='shell')]
            if suffix: parts.append(display(2,1.4,6.7,14.6,14.7,view))
        textures={f['texture'][1:] for p in parts for f in p['faces'].values()}
        write(assets/f'models/block/{kind}{suffix}.json',{'parent':'minecraft:block/block',
              'textures':{'particle':'pixelpc:block/shell',**{t:'pixelpc:block/'+t for t in sorted(textures)}},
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
    'ingredients':['pixelpc:computer','minecraft:bundle'],'result':{'id':'minecraft:bundle',
    'components':{'minecraft:bundle_contents':[{'id':'pixelpc:'+kind,'count':1} for kind in ('tower','monitor','keyboard')]}}})
for lang,words in {'en_us':['PC tower','Monitor','Keyboard and mouse mat','Power on a tower next to the monitor'],
                   'ru_ru':['Системный блок','Монитор','Клавиатура и мышь на коврике','Включи системный блок рядом с монитором'],
                   'uk_ua':['Системний блок','Монітор','Клавіатура та миша на килимку','Увімкни системний блок поруч із монітором']}.items():
    path=assets/f'lang/{lang}.json'
    obj=json.loads(path.read_text(encoding='utf8'))
    obj.update(dict(zip(['block.pixelpc.tower','block.pixelpc.monitor','block.pixelpc.keyboard','gui.pixelpc.connect'],words)))
    write(path,obj)
