"""Export the Blockbench collection to vanilla cuboids and Fabric mesh data."""
import base64
import copy
import json
import math
import struct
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


# Free meshes use local vertices around an element origin. Fit inventory models
# independently of physical drive capacity and the CPU/GPU performance tiers.
for name, source, title in [
    ("cpu_m1","mine_core_i3_12100f","Mine Core i3-12100F · M1"),
    ("cpu_m2","mine_core_i5_12400f","Mine Core i5-12400F · M2"),
    ("cpu_m3","mine_core_i7_12700k","Mine Core i7-12700K · M3"),
    ("gpu_4","mci_aero","MCI Aero · 4 GB"),
    ("gpu_8","mci_rtx_dual","MCI RTX Dual · 8 GB"),
    ("gpu_16","mci_rtx_trio","MCI RTX Trio · 16 GB"),
    ("hdd_500","blockvault_blue_500gb","BlockVault Blue · HDD 500 GB"),
    ("hdd_3072","deepbyte_orca_3tb","DeepByte Orca · HDD 3 TB"),
    ("ssd_256","blockvault_850_pro_256gb","BlockVault 850 Pro · SSD 256 GB"),
    ("ssd_1024","blockvault_990_pro_1tb","BlockVault 990 Pro · SSD 1 TB")]:
    doc, skin = load(source)
    dims = [b-a for a,b in bounds(doc)]
    size = 14/max(dims)
    height = dims[1]*size/2
    display = view(0.96, 18 if name.startswith("gpu") else 64, 12, 8)
    emit(name, model(name,doc,skin,fitted(doc,size,(8,8-height,8)),display), "item")
    register(name,title,item=True)
    if name.startswith("gpu_"):
        # Fit the installed GPU against the tower side, with the fan face out.
        transform = fitted(doc,1)
        def panel(vertex):
            x,y,z=transform(vertex)
            return [10.75+(z-8)*0.6, 3+y*4.5/dims[1], 8.5-(x-8)*10/dims[0]]
        panel_id = "pc_graphics" + str(["gpu_4","gpu_8","gpu_16"].index(name))
        emit(panel_id,model(panel_id,doc,skin,panel,display))

for name, source, title, size in [
    ("console","voxel_arc_slim_digital","Voxel Arc Slim Digital",1.55),
    ("arcpad","arcpad","ArcPad",1.46),
    ("microphone_basic","desk_mic","Desk Mic",1.45),
    ("microphone","voxblock_desk","VoxBlock Desk",1.55),
    ("microphone_pro","voxblock_rgb","VoxBlock RGB",1.52)]:
    doc,skin = load(source)
    mic = name.startswith("mic")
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
    keys = name.startswith("keyboard")
    mat = name=="desk_mat"
    display = view(0.88 if mat else 1.08 if keys else 3.3,54,12,0.4)
    for suffix in (["","_docked"] if mat else ["","_docked","_raised","_mat"]):
        y = 0.107 if suffix in ("_raised","_mat") else 0
        z = 13.1 if suffix in ("_docked","_raised") else 8
        x = (6 if keys else 8 if mat else 13.5) if suffix else 8
        if doc["elements"][0]["type"]=="mesh":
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


save(data/"loot_table/blocks/desk_mat.json",{"type":"minecraft:block","pools":[drop("desk_mat")]+attachments("desk_mat")})
camera = read(assets/"models/block/webcam_docked.json")
for name,source,title in [("monitor_basic","craftjitsu_monitor","CraftJitsu LCD"),
                          ("monitor","monitor","Mine-OS Display"),("monitor_pro","mg_monitor","MG Display")]:
    doc,skin = load(source)
    register(name,title)
    lcd = next(e for e in doc["elements"] if e["name"] in ("Blank display","Blank LCD 16x9","LCD off"))
    top = max(e["to"][1] for e in doc["elements"])
    front = min(e["from"][2] for e in doc["elements"])

    def screen_point(v):
        # Align the screen and webcam with the monitor interaction plane.
        z = v[2]-lcd["from"][2]
        depth = 6.65+z*(min(1,0.55/max(0.001,lcd["from"][2]-front)) if z<0 else 1)
        return [v[0],round(v[1]*15/top,5),round(depth,5)]

    base = model(name,doc,skin,screen_point,view(0.82,18,202,7.5))
    emit(name,base)
    cam = copy.deepcopy(camera)
    dz = screen_point(lcd["from"])[2]-6.45
    for e in cam["elements"]:
        for k in ("from","to"):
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
        on[0]["textures"]["active"]="pixelpc:block/view"+str(view_id)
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
    emit(name,base)
    on = copy.deepcopy(base)
    on[0]["textures"]["running"]="pixelpc:block/aqua"
    on[0]["elements"].append({"from":[7.35,0.32,0.24],"to":[8.65,0.52,1.6],"light_emission":12,
        "faces":{side:{"texture":"#running","uv":[0,0,16,16]} for side in directions+("up","down")}})
    emit(name+"_on0",on)
    state(name,[layer(name+suffix,d,lit=lit) for d in directions for lit,suffix in [("false",""),("true","_on0")]]
          +[layer("pc_graphics"+str(i-1),d,view=str(i)) for d in directions for i in range(1,4)])

tag = resources/"data/minecraft/tags/block/mineable/pickaxe.json"
values = read(tag)
for block in blocks:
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
                "keyboard": ("Keyboard","Клавиатура","Клавіатура"),
                "mouse": ("Mouse","Мышь","Миша"),
                "monitor": ("Monitor","Монитор","Монітор"),
                "microphone": ("Mic","Микрофон","Мікрофон"),
                "tower": ("Tower","Корпус","Корпус"),
                "console": ("Console","Консоль","Консоль"),
                "arcpad": ("Gamepad","Геймпад","Геймпад"),
            }
            if category in labels and (i or labels[category][i].lower() not in title.lower()):
                title = labels[category][i]+" "+title
            lang[key]=title
    lang["gui.pixelpc.micBasic"]=["Desk Mic · basic","Desk Mic · базовый","Desk Mic · базовий"][i]
    lang["gui.pixelpc.micStudio"]="VoxBlock Desk · 16 kHz"
    lang["gui.pixelpc.micPro"]="VoxBlock RGB · 16 kHz Pro"
    save(path,lang)
assert used==sources.keys(), sources.keys()-used
print(f"Exported {len(used)} Blockbench models.")
