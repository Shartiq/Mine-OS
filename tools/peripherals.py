"""Export the Blockbench collection to vanilla cuboids and Fabric mesh data."""
import base64
import copy
import json
import math
import struct
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
resources = root / "src/main/resources"
assets = resources / "assets/pixelpc"
data = resources / "data/pixelpc"
sources = {p.stem: p for p in (root / "models/blockbench").rglob("*.bbmodel")}
directions = ("north", "east", "south", "west")
used = set()
titles = {}
blocks = []


def read(path):
    return json.loads(path.read_text(encoding="utf8"))


def save(path, obj, compact=False):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=None if compact else 2) + "\n", encoding="utf8")


def load(source):
    used.add(source)
    doc = read(sources[source])
    texture, = doc["textures"]
    png = base64.b64decode(texture["source"].split(",", 1)[1], validate=True)
    key = "bb_" + source.lower()
    (assets / f"textures/block/{key}.png").write_bytes(png)
    return doc, "pixelpc:block/" + key


def view(scale, angle=32, yaw=205, height=8):
    return {"gui": {"rotation": [angle, yaw, 0], "scale": [scale]*3,
                    "translation": [0, round((8-height)*math.cos(math.radians(angle))*scale, 3), 0]},
            "firstperson_righthand": {"rotation": [0, 45, 0], "scale": [0.45]*3},
            "thirdperson_righthand": {"rotation": [75, 45, 0], "scale": [0.375]*3, "translation": [0, 2.5, 0]},
            "ground": {"scale": [0.3]*3, "translation": [0, 3, 0]}}


def model(name, doc, skin, point, display, item=False):
    width, height = doc["resolution"]["width"], doc["resolution"]["height"]
    parts, mesh = [], []
    for e in doc["elements"]:
        if e["type"] == "mesh":
            assert not any(e.get("rotation", []))
            vertices = {k: point([a+b for a,b in zip(v, e["origin"])]) for k,v in e["vertices"].items()}
            for face in e["faces"].values():
                assert face["texture"] == 0
                keys = face["vertices"]
                assert len(keys) in (3,4)
                for k in keys + keys[-1:] * (4-len(keys)):
                    x,y,z = vertices[k]
                    u,v = face["uv"][k]
                    mesh.extend((x/16, y/16, z/16, u/width, v/height))
        else:
            assert e["type"] == "cube"
            part = {"from": point(e["from"]), "to": point(e["to"]), "faces": {}}
            for side, face in e["faces"].items():
                if face["texture"] is None:
                    continue
                assert face["texture"] == 0
                uv = [16*v/n for v,n in zip(face["uv"], (width,height)*2)]
                part["faces"][side] = {"texture": "#"+name, "uv": uv}
            for axis, angle in zip("xyz", e.get("rotation", [])):
                if angle:
                    assert "rotation" not in part
                    part["rotation"] = {"axis": axis, "angle": angle, "origin": point(e["origin"])}
            parts.append(part)
    textures = {"particle": skin, "mesh" if mesh else name: skin}
    return {"parent":"minecraft:block/block", "display":display, "textures":textures, "elements":parts}, mesh


def emit(name, pair, folder="block"):
    obj, mesh = pair
    save(assets / f"models/{folder}/{name}.json", obj, True)
    if mesh:
        assert len(mesh)%20 == 0
        path = resources / f"pixelpc/meshes/{folder}/{name}.bin"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(struct.pack(">I"+str(len(mesh))+"f", len(mesh)//20, *mesh))


def combine(*pairs):
    obj, mesh = copy.deepcopy(pairs[0])
    for other, extra in pairs[1:]:
        assert not (mesh and extra)
        obj["textures"].update({k:v for k,v in other["textures"].items() if k!="particle"})
        obj["elements"].extend(other["elements"])
        mesh.extend(extra)
    return obj, mesh


def bounds(doc):
    points = [tuple(a+b for a,b in zip(v,e["origin"])) for e in doc["elements"] for v in e["vertices"].values()]
    return [(min(c),max(c)) for c in zip(*points)]


def fitted(doc, scale, center=(8,0,8), angle=0):
    (left,right),(low,high),(front,back) = bounds(doc)
    co,si = math.cos(math.radians(angle)), math.sin(math.radians(angle))

    def transform(v):
        x = (v[0]-(left+right)/2)*scale
        z = (v[2]-(front+back)/2)*scale
        return [center[0]+x*co-z*si, center[1]+(v[1]-low)*scale, center[2]+x*si+z*co]
    return transform


def apply(name, angle):
    return {"model":"pixelpc:block/"+name,"y":angle%360}


def register(name, title, angle=0, item=False):
    folder = "item" if item else "block"
    titles[f"{folder}.pixelpc.{name}"] = title
    save(assets / f"items/{name}.json", {"model":{"type":"minecraft:model","model":f"pixelpc:{folder}/{name}"}})
    if item:
        return
    blocks.append("pixelpc:"+name)
    save(assets / f"blockstates/{name}.json", {"variants":{
        "facing="+d:apply(name,i*90+angle) for i,d in enumerate(directions)}})
    save(data / f"loot_table/blocks/{name}.json", {"type":"minecraft:block","pools":[drop(name)]})


def drop(name, owner=None, key=None, value="true"):
    conditions = [{"condition":"minecraft:survives_explosion"}]
    if owner:
        conditions.append({"condition":"minecraft:block_state_property","block":"pixelpc:"+owner,"properties":{key:value}})
    return {"rolls":1,"entries":[{"type":"minecraft:item","name":"pixelpc:"+name}],"conditions":conditions}


def state(name, layers):
    save(assets / f"blockstates/{name}.json", {"multipart":layers})


def layer(name, facing, angle=0, **when):
    return {"when":{"facing":facing,**when},"apply":apply(name,90*directions.index(facing)+angle)}


def laid_flat(pair):
    # Rotate the open case about Z. The bench and the standing PC share all mount points.
    obj, mesh = copy.deepcopy(pair)
    def turn(v):
        x,y,z = v
        return [14.8-0.86*y, 13+(x-5)*0.47, 8+(z-8)*0.86]
    for i in range(0,len(mesh),5):
        mesh[i:i+3] = [c/16 for c in turn([k*16 for k in mesh[i:i+3]])]
    sides = {"east":"up","up":"west","west":"down","down":"east","north":"north","south":"south"}
    for part in obj["elements"]:
        p,q = turn(part["from"]),turn(part["to"])
        part["from"],part["to"] = [list(map(op,p,q)) for op in (min,max)]
        if "rotation" in part:
            r = part["rotation"]
            r["origin"] = turn(r["origin"])
            if r["axis"]=="y":
                r["angle"] *= -1
            r["axis"] = {"x":"y","y":"x","z":"z"}[r["axis"]]
        for side,face in part["faces"].items():
            face["rotation"] = 90 if side=="north" else 270
        part["faces"] = {sides[k]:v for k,v in part["faces"].items()}
    return obj,mesh


def mounted(name,pair):
    emit(name,pair)
    emit("bench_"+name,laid_flat(pair))


def prism_cover(doc, point, display):
    # Match the four sloping rails of the Blockbench window. Keep the lighter
    # in-game glass material, with one quad per side and no rectangular overlay.
    pane=next(e for e in doc["elements"] if e["name"]=="Tempered glass")
    glass=[]
    for face in pane["faces"].values():
        verts=[point([x+y for x,y in zip(pane["vertices"][key],pane["origin"])]) for key in face["vertices"]]
        if len({v[0] for v in verts})!=1:
            continue
        coords=[face["uv"][key] for key in face["vertices"]]
        limits=[(min(axis),max(axis)) for axis in zip(*coords)]
        for uv,v in zip(coords,verts):
            glass.extend(coord/16 for coord in v)
            glass.extend((value-lo)/(hi-lo) for value,(lo,hi) in zip(uv,limits))
    assert len(glass)==40
    return {"parent":"minecraft:block/block","display":display,
            "textures":{"particle":"pixelpc:block/metal","mesh":"pixelpc:block/glass_tower_pro"},
            "elements":[]},glass


def prism_item():
    # The shell and glass use separate atlas sprites and the same display pose.
    return {"model":{"type":"minecraft:composite","models":[
        {"type":"minecraft:model","model":"pixelpc:block/"+name}
        for name in ("tower_pro_empty","tower_pro_panel")]}}


def cuboids(boxes):
    obj = {"parent":"minecraft:block/block","textures":{"particle":"pixelpc:block/metal"},"elements":[]}
    for tex,lo,hi,*limit in boxes:
        obj["textures"][tex]="pixelpc:block/"+tex
        obj["elements"].append({"from":lo,"to":hi,"faces":{
            side:{"texture":"#"+tex,"uv":[0,0,16,16]} for side in (limit[0] if limit else directions+("up","down"))}})
    return obj,[]


def paste_syringe():
    # Revolve a section through the tip, barrel, finger rest and thumb pad.
    import zlib
    palette = ["151f29","354757","728697","b8ccd7","e6f4fa","1599ac","45deeb","f8ffff"]
    def chunk(kind, payload):
        return struct.pack(">I",len(payload))+kind+payload+struct.pack(">I",zlib.crc32(kind+payload))
    row = bytes([0])+b"".join(bytes.fromhex(c)*4 for c in palette)
    skin = "paste_finish"
    (assets/f"textures/item/{skin}.png").write_bytes(
        bytes.fromhex("89504e470d0a1a0a")+chunk(b"IHDR",struct.pack(">IIBBBBB",32,16,8,2,0,0,0))
        +chunk(b"IDAT",zlib.compress(row*16))+chunk(b"IEND",b""))
    mesh=[]
    def vertex(a,y,r,colour):
        mesh.extend(((8+r*math.cos(a))/16,y/16,(8+r*math.sin(a))/16,(colour+.5)/8,.5))
    def band(y,r,h,t,colour,start=0,end=16):
        for i in range(start,end):
            a,b=i*math.pi/8,(i+1)*math.pi/8
            # Keep a valid normal for the first three vertices of a cap.
            face=[(a,y,r),(a,h,t),(b,h,t),(b,y,r)]
            if t==0: face=face[2:]+face[:2]
            for point in face:
                vertex(*point,colour)
    profile=[
        (.35,0,0),(.35,.16,0),(1.8,.24,1),(2.15,.42,3),(2.48,.42,1),
        (2.95,.91,0),(3.14,.96,1),(3.37,.96,6),(3.55,.94,0),
        (4.0,.94,3),(4.06,.94,5),(4.18,.94,6),(9.34,.94,3),
        (9.5,.94,6),(9.56,.94,5),(10.42,.94,4),(10.42,1,2),(10.86,1,0),
        (10.94,1.48,1),(11.18,1.48,2),(11.27,1.39,3),(11.27,.43,1),
        (14.72,.43,3),(14.72,1.12,0),(14.83,1.24,1),(15.17,1.24,0),
        (15.27,1.14,5),(15.27,0,6)]
    for (y,r,_),(h,t,colour) in zip(profile,profile[1:]):
        band(y,r,h,t,colour)
    for side in (0,8):
        band(4.19,.951,9.33,.951,1,side+1,side+6)
        band(4.19,.97,9.33,.97,6,side+1,side+2)
        for i in range(9):
            y=4.47+i*.55
            band(y,.98,y+.18,.98,7,side+2+i%2,side+5)
    texture="pixelpc:item/"+skin
    obj={"parent":"minecraft:block/block","textures":{"particle":texture,"mesh":texture},
         "gui_light":"front","elements":[],"display":{
        "gui":{"rotation":[12,-24,-39],"scale":[.97]*3},
        "firstperson_righthand":{"rotation":[0,70,24],"translation":[.5,3.6,0],"scale":[.38]*3},
        "thirdperson_righthand":{"rotation":[0,90,42],"translation":[0,1,0],"scale":[.29]*3},
        "ground":{"rotation":[0,0,90],"scale":[.27]*3},
        "fixed":{"rotation":[0,0,-39],"scale":[.55]*3}}}
    emit("thermal_paste_syringe",(obj,mesh),"item")


paste_syringe()
if __name__=="__main__" and "--syringe-only" in sys.argv:
    raise SystemExit


def hardware_layer(name,boxes):
    mounted(name,cuboids(boxes))


hardware_layer("pc_board",[
    ("graphite",[5.12,4.85,6.87],[5.58,12.95,13.65]),
    ("cpu_board",[5.58,4.85,6.87],[5.85,12.95,13.65]),
    ("cpu_contacts",[5.85,8.86,9.28],[6.07,12.46,12.88]),
    ("graphite",[5.85,5.33,7.2],[6.42,5.78,13.37])])
for i,z in enumerate((7.25,8.23)):
    hardware_layer("pc_ram"+str(i),[
        ("graphite",[5.85,8.71,z],[7.61,12.63,z+0.54]),
        ("pc_trim0",[7.61,8.71,z],[7.75,12.63,z+0.54])])


# Prism V10: looking through the +X window, the rear of the PC is on the left (+Z).
prism_frame = [
    ("carbon",[5.51,4.91,5.6],[5.83,12.74,7.32]),
    ("graphite",[5.83,7.96,5.61],[6.49,11.86,8.09]),
    ("metal",[6.49,7.96,5.61],[6.79,11.86,5.68]),
    ("metal",[6.49,7.96,8.02],[6.79,11.86,8.09]),
    ("rubber",[6.49,8.01,6.33],[6.69,8.21,7.37]),
    ("rubber",[6.02,5.29,6.42],[6.29,8.14,6.7]),
    ("rubber",[6.02,5.28,6.7],[6.29,5.55,7.54]),
    # Two rails leave the lower intakes open above the vented base.
    ("graphite",[5.52,4.81,5.38],[6.54,5.14,14.69]),
    ("graphite",[9.96,4.81,5.38],[10.39,5.14,14.69]),
    ("pc_trim1",[10.39,4.93,5.65],[10.43,5.03,14.46])]

def shifted(pair,dy,dz):
    obj,mesh = copy.deepcopy(pair)
    for e in obj["elements"]:
        for key in ("from","to"):
            e[key][1] += dy
            e[key][2] += dz
    for i in range(0,len(mesh),5):
        mesh[i+1] += dy/16
        mesh[i+2] += dz/16
    return obj,mesh


def windowed_part(name,pair):
    mounted("prism_"+name,pair)
    mounted("shadow_"+name,shifted(pair,-0.55,-0.86))


def drive_models(name,pair):
    emit("prism_"+name,pair)
    emit("shadow_"+name,shifted(pair,0.47,-2.06))


# Shadow Glass has a straight front panel. The tray sits between the board and intake fans.
shadow_frame = [
    ("carbon",[5.13,3.56,3.42],[5.51,13.26,6.58]),
    ("graphite",[5.51,8.43,3.55],[6.49,12.33,6.03]),
    ("metal",[6.49,8.43,3.55],[6.79,12.33,3.62]),
    ("metal",[6.49,8.43,5.96],[6.79,12.33,6.03]),
    ("rubber",[6.49,8.48,4.27],[6.69,8.68,5.31]),
    ("graphite",[5.13,3.56,6.59],[5.51,13.14,13.82]),
    ("graphite",[5.51,3.56,6.59],[5.80,4.66,13.69]),
    ("rubber",[6.08,7.63,4.67],[6.34,8.48,4.9]),
    ("rubber",[6.08,7.63,4.9],[6.34,7.86,6.44]),
    ("rubber",[6.08,7.86,6.21],[6.34,10.98,6.44]),
    ("rubber",[6.08,10.75,6.44],[6.34,10.98,7.24])]

windowed_part("board",cuboids([
    ("graphite",[5.51,5.21,7.45],[5.8,13.47,14.55]),
    ("cpu_board",[5.8,5.29,7.53],[5.97,13.39,14.47]),
    ("metal",[5.97,9.43,10.44],[6.12,12.55,13.56]),
    ("graphite",[5.97,6.48,8.15],[6.32,6.93,14.36]),
    ("graphite",[5.97,5.69,10.42],[6.18,6.02,14.17]),
    ("carbon",[5.97,8.46,7.62],[6.16,12.98,8.37]),
    ("graphite",[5.97,12.69,10.38],[6.38,13.23,13.7])]))
for i,z in enumerate((9.56,8.87)):
    windowed_part("ram"+str(i),cuboids([
        ("graphite",[5.97,9.02,z],[7.55,12.72,z+0.38]),
        ("silver",[7.55,9.15,z],[7.65,12.59,z+0.38]),
        ("pc_trim0",[7.65,9.33,z+0.07],[7.72,12.41,z+0.31])]))

cooler = [("metal",[6.49,9.7,10.71],[7.11,12.28,13.29])]
for i in range(7):
    y = 9.6+i*0.44
    cooler.append(("silver",[6.55,y,10.59],[7.31,y+0.15,13.41]))
# Board and memory are selected by the block entity so mixed DIMMs render independently.
for name in ("board_mini","board_plus","board_pro","ram_8","ram_16","ram_32"):
    doc,skin=load(name)
    emit(name,model(name,doc,skin,lambda v:[8+c for c in v],view(1,14,22,8)), "item")
    save(assets/f"items/{name}.json",{"model":{"type":"minecraft:model","model":f"pixelpc:item/{name}"}})


# Keep this list in the same order as Medium, including the two original cuboid drives.
windowed_drives = ("hdd_128","hdd_512","ssd_256","ssd_1024","hdd_500","hdd_3072")
for name in windowed_drives[:2]:
    drive = read(assets / f"models/item/{name}.json")
    sides = dict(north="east",east="south",south="west",west="north",up="up",down="down")
    for element in drive["elements"]:
        x,y,z = element["from"]
        X,Y,Z = element["to"]
        element["from"] = [6.49+(10-Z)*0.16,8.21+(y-1)*0.22,6.85+(x-8)*0.185]
        element["to"] = [6.49+(10-z)*0.16,8.21+(Y-1)*0.22,6.85+(X-8)*0.185]
        element["faces"] = {sides[k]:v for k,v in element["faces"].items()}
    drive_models(name,(drive,[]))


def compact_fan(doc):
    """Decimate small concentric rings without changing the Blockbench originals."""
    for part in doc["elements"]:
        label = part["name"]
        verts = part["vertices"]
        faces = part["faces"]
        if label.startswith("Quarter frame "):
            # In fans.mjs all four bolt sleeves are concentric at (+/-5.25, +/-5.25).
            # Restrict the change to the bore, leaving the square and duct untouched.
            x, y, _ = map(sum, zip(*verts.values()))
            cx, cy = math.copysign(5.25, x), math.copysign(5.25, y)
            limit, steps = .62, 12
        elif label in ("Motor bell", "Rear hub"):
            cx = cy = 0
            limit, steps = 2, 18 if label == "Motor bell" else 16
        else:
            continue

        # Map matching near/far rings to exactly the same angular grid. Weld only
        # within a single radius and depth so the bevel and through-hole stay open.
        welded, remap = {}, {}
        for key, (x, y, z) in verts.items():
            radius = math.hypot(x-cx, y-cy)
            if not 0 < radius < limit:
                continue
            angle = math.atan2(y-cy, x-cx) * steps / math.tau
            sector = math.floor(angle + .5001) % steps
            radius = round(radius, 4)
            target = welded.setdefault((radius, z, sector), key)
            remap[key] = target
            a = sector * math.tau / steps
            verts[target] = [cx+radius*math.cos(a), cy+radius*math.sin(a), z]

        for key, face in list(faces.items()):
            uv = {}
            for vertex in face["vertices"]:
                uv.setdefault(remap.get(vertex, vertex), face["uv"][vertex])
            if len(uv) < 3:
                del faces[key]
            else:
                face.update(vertices=list(uv), uv=uv)


# The rotor is the last group in each source. Keep its quads contiguous for the world renderer.
for name,source,title in [
    ("fan_frostik","frostik_p12","Frostik P12"), ("fan_hush","hush_wings_3","Hush Wings 3"),
    ("fan_noctis","noctis_n12","Noctis N12"), ("fan_arc","lumi_li_sl_arc","Lumi Li SL Arc"),
    ("fan_pearl","cosair_ql_pearl","Cosair QL Pearl")]:
    doc,skin=load(source)
    compact_fan(doc)
    rotor=next(g["children"] for g in doc["outliner"] if g["name"]=="Rotor")
    doc["elements"].sort(key=lambda e:e["uuid"] in rotor)
    start=sum(len(e["faces"]) for e in doc["elements"] if e["uuid"] not in rotor)
    emit(name,model(name,doc,skin,lambda v:[8+v[0],2+v[1],8+v[2]],view(1.05,16,202,8)), "item")
    (resources/f"pixelpc/meshes/item/{name}.rotor").write_bytes(struct.pack(">i",start))
    register(name,title+" В· 120 mm",item=True)

# Free meshes use local vertices around an element origin. Fit inventory models
# independently of physical drive capacity and the CPU/GPU performance tiers.
for name, source, title in [
    ("cpu_m1","mine_core_i3_12100f","Mine Core i3-12100F В· M1"),
    ("cpu_m2","mine_core_i5_12400f","Mine Core i5-12400F В· M2"),
    ("cpu_m3","mine_core_i7_12700k","Mine Core i7-12700K В· M3"),
    ("gpu_4","mci_aero","MCI Aero В· 4 GB"),
    ("gpu_8","mci_rtx_dual","MCI RTX Dual В· 8 GB"),
    ("gpu_16","mci_rtx_trio","MCI RTX Trio В· 16 GB"),
    ("hdd_500","blockvault_blue_500gb","BlockVault Blue В· HDD 500 GB"),
    ("hdd_3072","deepbyte_orca_3tb","DeepByte Orca В· HDD 3 TB"),
    ("ssd_256","blockvault_850_pro_256gb","BlockVault 850 Pro В· SSD 256 GB"),
    ("ssd_1024","blockvault_990_pro_1tb","BlockVault 990 Pro В· SSD 1 TB")]:
    doc, skin = load(source)
    if name.startswith("cpu_"):
        # Retain the original engraved spreader. Gold bars on its edge identify each tier.
        tier=int(name[-1])
        for i in range(tier):
            x=.255-i*.092
            corners=[(x,.0804,.31),(x+.044,.0804,.31),(x+.083,.0804,.215),(x+.039,.0804,.215)]
            face={"vertices":list("abcd"),"texture":0,
                  "uv":dict(zip("abcd",[[450,6],[455,6],[455,11],[450,11]]))}
            doc["elements"].append({"type":"mesh","origin":[0,0,0],
                "vertices":dict(zip("abcd",corners)),"faces":{"mark":face}})
    dims = [b-a for a,b in bounds(doc)]
    size = 14/max(dims)
    height = dims[1]*size/2
    display = view(0.96, 18 if name.startswith("gpu") else 64, 12, 8)
    emit(name, model(name,doc,skin,fitted(doc,size,(8,8-height,8)),display), "item")
    register(name,title,item=True)
    transform = fitted(doc,1)
    if name in windowed_drives:
        # Face the label out (+X) and the connector down, preserving the drive's aspect ratio.
        hdd = name.startswith("hdd")
        scale = (3.25 if hdd else 2.92)/dims[2 if hdd else 0]
        def tray(vertex):
            x,y,z = transform(vertex)
            length,width = (z-8,8-x) if hdd else (x-8,z-8)
            return [6.49+y*scale,8.21+(dims[2 if hdd else 0]/2-length)*scale,6.85+width*scale]
        drive_models(name,model(name,doc,skin,tray,display))
    if name.startswith("gpu_"):
        # Fan face points out of the side window. Keep the card inside the narrowest case.
        scale = min(6.46/dims[0],3.34/dims[1])
        def panel(vertex):
            x,y,z = transform(vertex)
            return [6.38+(z-8+dims[2]/2)*scale, 5+y*scale, 13.43-(x-8+dims[0]/2)*scale]
        panel_id = "pc_graphics" + str(["gpu_4","gpu_8","gpu_16"].index(name))
        mounted(panel_id,model(panel_id,doc,skin,panel,display))
        # The I/O bracket meets the rear plate, with the rotors facing down.
        scale = min(8.14/dims[0],3.92/dims[1])
        def horizontal(vertex):
            x,y,z = transform(vertex)
            return [6.23+y*scale,6.72-(z-8)*scale,14.76-(x-8+dims[0]/2)*scale]
        card = model(panel_id,doc,skin,horizontal,display)
        mounted("prism_"+panel_id[3:],card)
        # Route the power lead around the free end of each card, below the drive tray.
        end = 14.30-dims[0]*scale
        lead = cuboids([
            ("rubber",[8.68,5.07,end+0.26],[8.90,5.94,end+0.51]),
            ("rubber",[8.68,5.07,5.68],[8.90,5.29,end+0.26]),
            ("rubber",[8.68,5.29,5.68],[8.90,7.55,5.90]),
            ("rubber",[6.21,7.33,5.68],[8.68,7.55,5.90]),
            ("rubber",[6.08,7.33,5.68],[6.31,7.63,5.90])])
        mounted("shadow_"+panel_id[3:],combine(shifted(card,-0.55,-0.46),lead))
    elif name.startswith("cpu_"):
        def socket(vertex):
            x,y,z = transform(vertex)
            return [6.07+y*0.42/dims[1],10.66-(x-8)*3.31/dims[2],11.08+(z-8)*3.31/dims[2]]
        chip_id = "pc_chip"+str(int(name[-1])-1)
        mounted(chip_id,model(chip_id,doc,skin,socket,display))
        def prism_socket(vertex):
            x,y,z = transform(vertex)
            return [6.12+y*0.37/dims[1],10.99-(x-8)*2.75/dims[2],12+(z-8)*2.75/dims[2]]
        chip = model(chip_id,doc,skin,prism_socket,display)
        complete = combine(chip,cuboids(cooler))
        mounted("shadow_"+chip_id[3:],shifted(complete,-0.55,-0.86))
        mounted("prism_"+chip_id[3:],complete)

def simplify_rings(doc, tolerance):
    """Join adjacent strips only when the entire profile stays within tolerance."""
    for part in doc["elements"]:
        if part["name"] in ("Hinge","Lock","Dial","Thumb lock","Bearing","Axle"):
            continue
        faces = list(part["faces"].values())
        # Closed extrusions end in two triangle fans. Leave arbitrary meshes alone.
        caps = sum(len(f["vertices"])==3 for f in faces)
        n = caps//2
        if not n or caps%2 or (len(faces)-caps)%n or not faces[-1]["vertices"][0].startswith("end"):
            continue
        rows = [faces[i:i+n] for i in range(0,len(faces)-caps,n)]
        if not rows or any(len(f["vertices"])!=4 or f["vertices"][1:3]!=row[(i+1)%n]["vertices"][::3]
                           for row in rows for i,f in enumerate(row)):
            continue
        vertices = part["vertices"]
        rings = [[f["vertices"][0] for f in row] for row in rows]
        rings.append([f["vertices"][3] for f in rows[-1]])

        def smooth(a,b,c):
            p,q,r = (vertices[v] for v in (a,b,c))
            # Bound deviation from the chord, including asymmetric profiles.
            length = math.dist(p,r)
            if length < 1e-8:
                return False
            t = (math.dist(p,q)**2 + length**2 - math.dist(q,r)**2)/(2*length**2)
            return .1<t<.9 and math.dist(q,[x+t*(y-x) for x,y in zip(p,r)]) <= tolerance

        def compatible(left,right):
            # Constant palette swatches or a continuous UV seam.
            a,b = left["uv"],right["uv"]
            shared = a.keys() & b.keys()
            return (len(shared)==2 and all(a[k]==b[k] for k in shared)) or sorted(a.values())==sorted(b.values())

        # Drop complete columns, never individual faces that would open a crack.
        skip = set()
        for i in range(1,n):
            if i-1 in skip or n-len(skip)<=8:
                continue
            if all(smooth(r[i-1],r[i],r[(i+1)%n]) for r in rings) and all(
                    compatible(row[i-1],row[i]) for row in rows):
                skip.add(i)
        drop = set()
        if not skip:
            for i in range(1,len(rows)):
                if i-1 not in drop and all(smooth(a,b,c) for a,b,c in zip(*rings[i-1:i+2])) and all(
                        compatible(a,b) for a,b in zip(rows[i-1],rows[i])):
                    drop.add(i)

        def face(keys,uv):
            return {"vertices":keys,"uv":dict(zip(keys,uv)),"texture":0}

        result = []
        for j,row in enumerate(rows):
            if j in drop:
                continue
            for i,f in enumerate(row):
                if i in skip:
                    continue
                sources = [f]*4
                if (i+1)%n in skip:
                    sources[1] = sources[2] = row[i+1]
                elif j+1 in drop:
                    sources[2] = sources[3] = rows[j+1][i]
                keys = [src["vertices"][k] for k,src in enumerate(sources)]
                result.append(face(keys,[src["uv"][v] for v,src in zip(keys,sources)]))

        # Preserve the cap boundary. Two coplanar triangles sharing a radial edge
        # fit in one Minecraft quad, with the same diagonal and winding.
        for ring,cap in [(rings[0],faces[-caps:-n]),(rings[-1],faces[-n:])]:
            removed = {ring[i]:ring[i-1] for i in skip}
            triangles = []
            for f in cap:
                keys = [removed.get(v,v) for v in f["vertices"]]
                if len(set(keys))==3:
                    triangles.append(face(keys,[f["uv"][v] for v in f["vertices"]]))
            while triangles:
                f = triangles.pop(0)
                a,b,c = f["vertices"]
                if triangles and triangles[0]["vertices"][:2]==[a,c] and compatible(f,triangles[0]):
                    g = triangles.pop(0)
                    d = g["vertices"][2]
                    f = face([a,b,c,d],[f["uv"][a],f["uv"][b],f["uv"][c],g["uv"][d]])
                result.append(f)
        part["faces"] = dict(enumerate(result))


for name, source, title, size in [
    ("console","voxel_arc_slim_digital","Voxel Arc Slim Digital",1.55),
    ("arcpad","arcpad","ArcPad",1.46),
    ("microphone_basic","desk_mic","Desk Mic",1.45),
    ("microphone","voxblock_desk","VoxBlock Desk",1.55),
    ("microphone_pro","voxblock_rgb","VoxBlock RGB",1.52)]:
    doc,skin = load(source)
    mic = name.startswith("mic")
    if mic:
        simplify_rings(doc,.016)
    display = view(1.38,20,210,4.3) if mic else view(2.15,48,12,0.8) if name=="arcpad" else view(0.9,20,210,7)
    register(name,title,180 if name=="arcpad" else 0)
    emit(name,model(name,doc,skin,fitted(doc,size),display))
    if mic:
        emit(name+"_diagonal",model(name,doc,skin,fitted(doc,size,angle=45),display))
        save(assets/f"blockstates/{name}.json",{"variants":{
            f"facing={d},diagonal={flag}":apply(name+suffix,i*90)
            for i,d in enumerate(directions) for flag,suffix in [("false",""),("true","_diagonal")]}})

# Use the original true/false states for standard equipment in old worlds.
devices = [("keyboard_basic","xp_keyboard","XP Keyboard","basic"),
           ("keyboard","keyboard_EN","Keyboard EN","true"),
           ("keyboard_pro","black_gold_75","Black Gold 75","pro"),
           ("mouse_basic","wired_mouse","Wired Mouse","basic"),
           ("mouse","mouse","Mouse X2","true"),
           ("mouse_pro","hyperblock_mouse","HyperBlock Mouse","pro")]
parts = {}
for name,source,title,grade in devices+[("desk_mat","desk_mat","Desk mat","true")]:
    doc,skin = load(source)
    register(name,title,180)
    if name in ("mouse_basic","mouse"):
        simplify_rings(doc,.014)
    keys = name.startswith("keyboard")
    mat = name=="desk_mat"
    display = view(0.88 if mat else 1.08 if keys else 3.3,54,12,0.4)
    for suffix in (["","_docked"] if mat else ["","_docked","_raised","_mat"]):
        y = 0.107 if suffix in ("_raised","_mat") else 0
        z = 13.1 if suffix in ("_docked","_raised") else 8
        x = (6 if keys else 8 if mat else 13.5) if suffix else 8
        # HyperBlock uses block coordinates so the side buttons do not shift the centre.
        if doc["elements"][0]["type"]=="mesh" and name!="mouse_pro":
            width,height,depth = (b-a for a,b in bounds(doc))
            point = fitted(doc,min(1.8/width,3.22/depth,1.05/height),(x,y,z))
        else:
            def point(v):
                scale = 10/12.48 if name=="keyboard_basic" and suffix else 1
                center = 7.315 if name=="keyboard_basic" else 8
                depth = 5.8/7.08 if mat and suffix else scale
                return [round(x+(v[0]-8)*scale,5), round(v[1]+y,5), round(z+(v[2]-center)*depth,5)]
        pair = model(name,doc,skin,point,display)
        emit(name+suffix,pair)
        parts[name+suffix] = pair

register("desk_kit","Desk kit",180)
emit("desk_kit",combine(parts["desk_mat"],parts["keyboard_mat"],parts["mouse_mat"]))
state("desk_mat",[layer("desk_mat",d,180) for d in directions]+[
    layer(name+"_mat",d,180,**{name.split("_")[0]:grade})
    for name,_,_,grade in devices for d in directions])


def attachments(owner):
    return [drop(name,owner,name.split("_")[0],grade) for name,_,_,grade in devices]


save(data/"loot_table/blocks/desk_kit.json",{"type":"minecraft:block","pools":[drop(n) for n in ("desk_mat","keyboard","mouse")]})
save(data/"loot_table/blocks/desk_mat.json",{"type":"minecraft:block","pools":[drop("desk_mat")]+attachments("desk_mat")})
camera = read(assets/"models/block/webcam_docked.json")
for name,source,title in [("monitor_basic","craftjitsu_monitor","CraftJitsu LCD"),
                          ("monitor","monitor","Mine-OS Display"),("monitor_pro","mg_monitor","MG Display")]:
    doc,skin = load(source)
    register(name,title)
    lcd = next(e for e in doc["elements"] if e["name"] in ("Blank display","Blank LCD 16x9","LCD off"))
    top = max(e["to"][1] for e in doc["elements"])
    front = min(e["from"][2] for e in doc["elements"])

    # Restore the LCD aspect independently of stand height. The camera and all
    # three cases share a mounting plane at y=12.5 (Hardware.MONITOR_TOP).
    panel_bottom = next(e["from"][1] for e in doc["elements"]
                        if e["name"] in ("Enclosure","Thin enclosure","Rear housing"))
    width, bezel = {"monitor_basic":(14.15,.36),"monitor":(15,.2),"monitor_pro":(15.8,.16)}[name]
    min_x = min(e["from"][0] for e in doc["elements"])
    left, low, _ = lcd["from"]
    right, high, _ = lcd["to"]
    half = width/2-bezel
    sy = (2*half*9/16)/(high-low)
    bottom = 12.5-bezel-(high-panel_bottom)*sy

    def screen_point(v):
        # Align the screen and webcam with the monitor interaction plane.
        z = v[2]-lcd["from"][2]
        depth = 6.65+z*(min(1,0.55/max(0.001,lcd["from"][2]-front)) if z<0 else 1)
        x,y = v[:2]
        if left <= x <= right:
            x = 8+(x-8)*2*half/(right-left)
        else:
            x = 8+math.copysign(half+(abs(x-8)-(right-left)/2)*bezel/(left-min_x),x-8)
        if y>high:
            y = 12.5-(top-y)*bezel/(top-high)
        elif y>=panel_bottom:
            y = bottom+(y-panel_bottom)*sy
        elif y>.45:
            y = .45+(y-.45)*(bottom-.45)/(panel_bottom-.45)
        return [round(x,5),round(y,5),round(depth,5)]

    base = model(name,doc,skin,screen_point,view(0.87,16,202,6.25))
    emit(name,base)
    cam = copy.deepcopy(camera)
    dz = screen_point(lcd["from"])[2]-6.45
    for e in cam["elements"]:
        for k in ("from","to"):
            e[k][1] = round(e[k][1]-2.5,5)
            e[k][2] = round(e[k][2]+dz,5)
    emit(name+"_cam",(cam,[]))
    emit(name+"_webcam",combine(base,(cam,[])))
    save(assets/f"items/{name}.json",{"model":{"type":"minecraft:select","property":"minecraft:block_state",
        "block_state_property":"webcam","cases":[{"when":"true","model":{"type":"minecraft:model",
        "model":"pixelpc:block/"+name+"_webcam"}}],"fallback":{"type":"minecraft:model","model":"pixelpc:block/"+name}}})
    layers = []
    for view_id in range(8):
        on = copy.deepcopy(base)
        screen = next(e for e in on[0]["elements"] if e["from"]==screen_point(lcd["from"]))
        screen["faces"]["north"]={"uv":[0,0,16,16],"texture":"#active"}
        screen["light_emission"]=12
        screen["shade"]=False
        on[0]["textures"]["active"]="pixelpc:block/wide_view"+str(view_id)
        emit(name+"_on"+str(view_id),on)
    for d in directions:
        layers.append(layer(name,d,lit="false"))
        layers.extend(layer(name+"_on"+str(i),d,lit="true",view=str(i)) for i in range(8))
        layers.append(layer("desk_mat_docked",d,180,desk_mat="true"))
        for part,_,_,grade in devices:
            for flag,suffix in [("true","_raised"),("false","_docked")]:
                layers.append(layer(part+suffix,d,180,desk_mat=flag,**{part.split("_")[0]:grade}))
        layers.append(layer(name+"_cam",d,webcam="true"))
    state(name,layers)
    monitor_drop = drop(name)
    monitor_drop["entries"][0]["functions"]=[{"function":"minecraft:copy_state","block":"pixelpc:"+name,
        "properties":["webcam"],"conditions":[{"condition":"minecraft:block_state_property","block":"pixelpc:"+name,
        "properties":{"webcam":"true"}}]}]
    save(data/f"loot_table/blocks/{name}.json",{"type":"minecraft:block",
         "pools":[monitor_drop,drop("desk_mat",name,"desk_mat")]+attachments(name)})

for name,source,title in [("tower_basic","classic_tower","Classic Tower"),
                          ("tower","shadow_glass","Shadow Glass"),("tower_pro","prism_v10","Prism V10")]:
    doc,skin = load(source)
    register(name,title)
    point = fitted(doc,1) if source=="prism_v10" else lambda v:v
    base = model(name,doc,skin,point,view(0.83,22,213,7.5))
    # Keep the stock vented steel panel on Classic. Other cases use a single
    # glazed surface instead of stacking two reflections over the original.
    covers = ("Vented cover","Smoke","Tempered glass","Fastener")
    if name=="tower_basic":
        panel=model(name,{**doc,"elements":[e for e in doc["elements"] if e["name"]=="Vented cover"]},
                    skin,point,base[0]["display"])
    elif name=="tower_pro":
        panel=prism_cover(doc,point,base[0]["display"])
    else:
        panel=cuboids([("glass_"+name,[11.0,0.75,1.74],[11.02,13.71,14.48],("east","west"))])
    doc["elements"] = [e for e in doc["elements"] if e["name"] not in covers]
    shell = model(name,doc,skin,point,base[0]["display"])
    emit(name+"_panel",panel)
    emit(name+"_empty",shell)
    if name=="tower_pro":
        emit(name,shell)
        save(assets/"items/tower_pro.json",prism_item())
    else:
        emit(name,combine(shell,panel))
    prefix = {"tower":"shadow_", "tower_pro":"prism_", "tower_basic":"shadow_"}[name]
    if name=="tower_pro":
        shell = combine(shell,cuboids(prism_frame))
    elif name=="tower":
        shell = combine(shell,cuboids(shadow_frame))
    else:
        # The Classic uses the same ATX mounting plane, with a shorter PSU bay and single intake.
        shell = combine(shell,cuboids(shadow_frame+[
            ("graphite",[5.14,0.42,7.22],[10.35,3.31,14.32]),
            ("metal",[5.14,3.31,7.22],[10.35,3.49,14.32]),
            ("carbon",[10.35,0.78,7.62],[10.44,2.97,13.94]),
            ("graphite",[5.14,0.42,2.18],[10.35,3.03,7.21]),
            ("metal",[5.14,3.03,2.18],[10.35,3.21,7.21]),
            ("carbon",[5.14,3.21,3.42],[5.51,3.56,7.21]),
            ("metal",[5.55,8.15,1.83],[10.45,8.36,3.35])]))
    emit("bench_"+name+"_open",laid_flat(shell))
    emit(name+"_open",shell)
    on = copy.deepcopy(shell)
    if name=="tower_pro":
        on[0]["textures"]["pc_trim0"]="pixelpc:block/aqua"
        for part in on[0]["elements"]:
            if any(face["texture"] in ("#pc_fan","#pc_trim0","#pc_trim1") for face in part["faces"].values()):
                part["light_emission"]=9
        save(assets/"textures/block/prism_spin.png.mcmeta",{"animation":{"frametime":1}})
    emit(name+"_on0",on)
    layers = []
    for d in directions:
        ready = {"view":"1|2|3"}
        layers.extend([layer(name+"_empty",d,view="0|4|5|6|7"),
            layer(name+"_panel",d,panel_open="false"),
            layer(name+"_open",d,lit="false",**ready),layer(name+"_on0",d,lit="true",**ready),
            ])
        for i in range(3):
            layers.append(layer(prefix+"chip"+str(i),d,layout=f"{i}|{i+3}",**ready))
            layers.append(layer(prefix+"graphics"+str(i),d,view=str(i+1)))
        layers.extend(layer(prefix+drive,d,drive=str(i),**ready)
                          for i,drive in enumerate(windowed_drives,1))
    state(name,layers)

layers = []
for d in directions:
    layers.append(layer("assembly_bench",d))
    for i,case in enumerate(("tower","tower_basic","tower_pro")):
        layers.append(layer("bench_"+case+"_open",d,chassis=str(i),step="1|2|3|4|5|6|7"))
    for cases,prefix in (("0","bench_shadow_"),("1","bench_shadow_"),("2","bench_prism_")):
        for i in range(3):
            layers.append(layer(prefix+"chip"+str(i),d,chassis=cases,cpu=str(i),step="3|4|5|6|7"))
            layers.append(layer(prefix+"graphics"+str(i),d,chassis=cases,gpu=str(i),step="6|7"))
state("assembly_bench",layers)

tag = resources/"data/minecraft/tags/block/mineable/pickaxe.json"
values = read(tag)
for block in blocks+["pixelpc:television"]:
    if block not in values["values"]:
        values["values"].append(block)
save(tag,values)
for i,language in enumerate(("en_us","ru_ru","uk_ua")):
    path=assets/f"lang/{language}.json"
    lang=read(path)
    for key,title in titles.items():
        if key not in ("block.pixelpc.desk_mat","block.pixelpc.desk_kit"):
            category=key.split(".")[-1].split("_")[0]
            labels = {
                "keyboard": ("Keyboard","РљР»Р°РІРёР°С‚СѓСЂР°","РљР»Р°РІС–Р°С‚СѓСЂР°"),
                "mouse": ("Mouse","РњС‹С€СЊ","РњРёС€Р°"),
                "monitor": ("Monitor","РњРѕРЅРёС‚РѕСЂ","РњРѕРЅС–С‚РѕСЂ"),
                "microphone": ("Mic","РњРёРєСЂРѕС„РѕРЅ","РњС–РєСЂРѕС„РѕРЅ"),
                "tower": ("Tower","РљРѕСЂРїСѓСЃ","РљРѕСЂРїСѓСЃ"),
                "console": ("Console","РљРѕРЅСЃРѕР»СЊ","РљРѕРЅСЃРѕР»СЊ"),
                "arcpad": ("Gamepad","Р“РµР№РјРїР°Рґ","Р“РµР№РјРїР°Рґ"),
            }
            if category in labels and (i or labels[category][i].lower() not in title.lower()):
                title = labels[category][i]+" "+title
            lang[key]=title
    lang["gui.pixelpc.micBasic"]=["Desk Mic В· basic","Desk Mic В· Р±Р°Р·РѕРІС‹Р№","Desk Mic В· Р±Р°Р·РѕРІРёР№"][i]
    lang["gui.pixelpc.micStudio"]="VoxBlock Desk В· 16 kHz"
    lang["gui.pixelpc.micPro"]="VoxBlock RGB В· 16 kHz Pro"
    save(path,lang)
assert used==sources.keys(), sources.keys()-used
print(f"Exported {len(used)} Blockbench models.")
