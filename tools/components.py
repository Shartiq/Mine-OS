"""Build editable free-mesh Blockbench boards and DIMMs, in local model pixels."""
import base64, json, struct, uuid, zlib
from pathlib import Path

root = Path(__file__).resolve().parents[1]/"models/blockbench/components"
palettes = [
    "184439 2c6955 141f28 364349 849393 b9c9c6 d6a947 7dd28b 63ae96",
    "161d29 283143 0a1019 495161 838a9e c3cddd e9ab53 ff7628 ffc65a",
    "20223a 383960 111229 646c94 b0bdd7 e7effd f4c76b 21ebfa c160ff"]


def atlas(colors):
    def chunk(key, data):
        return struct.pack(">I",len(data))+key+data+struct.pack(">I",zlib.crc32(key+data))
    pixels = b"".join(bytes(1)+b"".join(bytes.fromhex(c)*16 for c in colors.split()) for _ in range(16))
    return (bytes.fromhex("89504e470d0a1a0a")+chunk(b"IHDR",struct.pack(">IIBBBBB",144,16,8,2,0,0,0))+
            chunk(b"IDAT",zlib.compress(pixels))+chunk(b"IEND",b""))


def export(name,tier,board):
    elements,groups=[],[]
    def identity():
        return str(uuid.uuid5(uuid.NAMESPACE_URL,f"pixelpc/{name}/{len(groups)}/{len(elements)}"))
    def group(label):
        groups.append(dict(name=label,origin=[0,0,0],children=[],uuid=identity()))
    def box(label,x,y,z,w,h,d,color):
        verts={str(i):[x+w*(i&1),y+h*((i>>1)&1),z+d*(i>>2)] for i in range(8)}
        faces={}
        for i,indices in enumerate(("0231","4576","0462","1375","0154","2673")):
            uv={v:[16*color+u,t] for v,(u,t) in zip(indices,[(1,15),(15,15),(15,1),(1,1)])}
            faces[str(i)]=dict(vertices=list(indices),texture=0,uv=uv)
        key=identity()
        elements.append(dict(name=label,type="mesh",origin=[0,0,0],vertices=verts,faces=faces,uuid=key))
        groups[-1]["children"].append(key)
    if board:
        group("PCB and copper")
        box("Laminate",-6,-7,-.4,12,14,.4,0)
        for i in range(6):
            box("Bus",-4+i*.34,-5,.01,.065,4+i*.22,.03,1)
            box("Signal",1+i*.17,-2+i*.23,.01,4-i*.18,.05,.04,6 if i==0 else 1)
        for x in (-5.65,5.36):
            for y in (-6.5,6.35):
                box("Standoff",x,y,0,.29,.29,.1,4)
                box("Bore",x+.07,y+.07,.1,.15,.15,.02,2)
        group("Socket and VRM")
        box("Socket",-4,0,0,5,5,.25,2)
        box("Latch",-3.77,.22,.25,4.54,4.54,.15,5)
        box("Contacts",-3.5,.5,.4,4,4,.03,6)
        box("Retention arm",.96,0,.26,.1,4.9,.2,4)
        for i in range(6):
            box("Choke",-3.96+.83*i,5.24,0,.63,.7,.64,3)
            box("Phase",-3.96+.83*i,6.06,0,.55,.37,.19,2)
        for i in range(3):
            box("Rear I/O",-6,.4+1.68*i,0,1.28,1.5,1.32,4 if not tier else 3)
        group("DIMM and PCIe")
        for i in range(1+(tier>0)):
            x=2.18+i*1.15
            box("DIMM",x,-.9,0,.68,7.1,.35,2)
            for y in (-1,5.88):box("Clip",x,y,.32,.68,.42,.32,5)
        for y in (-2.8,-5.35):
            box("PCIe",-5.5,y,0,7.9,.57,.55,4 if tier else 2)
            box("Key",-5.36,y+.18,.55,7.56,.18,.06,2)
        box("Chipset",3,-5.8,0,2.4,2.4,.58,3)
        for i in range(4):box("Fins",3.12+i*.56,-5.6,.58,.31,2,.15,4+tier%2)
        if tier:
            group("Thermal armor")
            for x,y,w,h in [(-6,.14,1.53,5.52),(-4.25,5,5.66,1.82),(-5.35,-4.54,7.84,1.3)]:
                box("Heatsink",x,y,1.34,w,h,.25,5 if tier==2 else 3)
                for i in range(3):
                    box("Inlay",x+.12,y+.15+i*.3,1.6,w-.28-.13*i,.14,.07,7+i%2 if i<2 else 2)
    else:
        group("DIMM")
        box("PCB",-2.2,-7,-.18,4.4,14,.36,0)
        for i in range(32):
            if i!=14:box("Gold fingers",-2.43,-6.7+i*.42,-.19,.68,.31,.38,6)
        for side in (-1,1):
            for i in range(8):box("DRAM",-1.36,-6.65+i*1.7,.32*side-.13,2.84,1.42,.26,2)
        if tier:
            group("Heat spreader")
            for sign in (-1,1):
                z=.58*sign-.1
                box("Armor",-1.48,-6.9,z,3.86,13.8,.2,5 if tier==2 else 3)
                for i in range(8):
                    box("Ribs",-.98,-6.6+i*1.69,.75*sign-.07,2.65,1.02,.14,4 if tier==2 else 2)
            for i in range(14):
                box("Light bar",2.39,-6.86+i*.98,-.63,.54,.96,1.26,7+(i//3)%2 if tier==2 else 7)
        else:
            box("Label",-.94,-2,.46,2.14,4,.08,5)
    size=dict(width=144,height=16)
    tex=dict(name=name+".png",id="0",uuid=identity(),internal=True,mode="bitmap",**size,
             uv_width=144,uv_height=16,source="data:image/png;base64,"+base64.b64encode(atlas(palettes[tier])).decode())
    doc=dict(name=name,meta=dict(format_version="4.10",model_format="free",box_uv=False),
             resolution=size,elements=elements,outliner=groups,textures=[tex])
    folder=root/("boards" if board else "memory")
    folder.mkdir(exist_ok=True)
    (folder/(name+".bbmodel")).write_text(json.dumps(doc,separators=(",",":"))+"\n",encoding="utf8")


for tier,board in enumerate(("board_mini","board_plus","board_pro")):
    export(board,tier,True)
    export("ram_"+str(8<<tier),tier,False)
