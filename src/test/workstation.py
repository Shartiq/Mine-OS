"""Run after build.ps1 to check every furniture model combination in the JAR."""
import itertools
from pathlib import Path
import re
import json
from zipfile import ZipFile

prefix = "assets/pixelpc/"
directions = ["north", "east", "south", "west"]
boolean = ["false", "true"]


def models(kind, state):
    root = data[f"{prefix}blockstates/{kind}.json"]
    for part in root["multipart"]:
        if all(state.get(k) in v.split("|") for k, v in part.get("when", {}).items()):
            yield part["apply"]["model"].split("/")[-1]


version = json.loads(Path("src/main/resources/fabric.mod.json").read_text(encoding="utf8"))["version"]
with ZipFile(f"dist/pixelpc-{version}.jar") as jar:
    assert jar.testzip() is None

    def unique(entries):
        assert len(entries) == len(dict(entries)), "Duplicate language key"
        return dict(entries)

    def parameters(value):
        tokens = re.findall(r"%(?:(\d+)\$)?([sd])", value)
        return sorted((int(number or i), kind) for i, (number, kind) in enumerate(tokens, 1))

    client = Path("src/main/java/pixelpc/client")
    required = set()
    for source, method, namespace in [
        ("DesktopScreen", "label", ""), ("DesktopScreen", "ui", "fs."),
        ("SystemSetup", "tr", "os."), ("apps/mineium/Mineium", "tr", "web.")
    ]:
        code = (client / (source + ".java")).read_text(encoding="utf8")
        for key in re.findall(r'(?<!\.)\b' + method + r'\("([\w.]+)"\)', code):
            required.add("gui.pixelpc." + namespace + key)
        for key in re.findall(r'\bMobileUI\.tr\("([\w.]+)"\)', code):
            required.add("phone.pixelpc." + key)
    # Conservative default-font estimate in logical pixels. Resource packs can differ.
    widths = {"settings": 75, "save_failed": 248, "web.retryBrowser": 100,
              "fs.photoError": 248, "fs.wallTitle": 74, "fs.iconsTitle": 96,
              "fs.barTitle": 122, "fs.wizard": 49, "fs.photoPick": 84, "fs.photoLast": 53,
              "fs.quiet": 94, "fs.animations": 94, "fs.themeStore": 99}
    widths.update(dict.fromkeys("aurora frontier campfire outpost crescent spire mesa portal village meadow".split(), 94))
    widths.update({"fs.intro" + str(i): 310 for i in range(3)})
    widths.update({"fs." + k + "Intro": 70 for k in ("skip", "prev", "done", "next")})
    for locale in ("en_us", "ru_ru", "uk_ua"):
        labels = json.loads(jar.read(prefix + "lang/" + locale + ".json"), object_pairs_hook=unique)
        if locale == "en_us":
            baseline = labels
        assert labels.keys() == baseline.keys(), (locale, labels.keys() ^ baseline.keys())
        assert required <= labels.keys(), (locale, required - labels.keys())
        for key, value in labels.items():
            assert value.strip() and parameters(value) == parameters(baseline[key]), (locale, key)
        for key, limit in widths.items():
            value = labels["gui.pixelpc." + key]
            assert sum(4 if ch == " " else 6 for ch in value) <= limit, (locale, key, value)
    print(f"Verified {len(baseline)} keys in three languages and {len(widths)} compact UI labels.")
    assert "pixelpc/client/Retro.class" in jar.namelist()
    import struct
    for name,size in [("gui/meadow",(424,240)),("block/screen_on",(64,64))]:
        image=jar.read(prefix+"textures/"+name+".png")
        assert struct.unpack(">II",image[16:24])==size
    for language in ("ru_ru","uk_ua","en_us"):
        strings=json.loads(jar.read(prefix+"lang/"+language+".json"))
        for key in "manage systems apps RETRO LITE STANDARD PRO need minimum active inactive fallback install cancel restart keep guest busy changed saving timeout recovery hint".split():
            assert strings["gui.pixelpc.os."+key]
        for tier in ("Go","One","Pro"):
            assert "MineBook "+tier in strings["block.pixelpc.minebook_"+tier.lower()]
        assert "%s" in strings["gui.pixelpc.minebook.cool"] and strings["gui.pixelpc.minebook.trip"]
        assert strings["gui.pixelpc.meadow"] and strings["block.pixelpc.computer"]
    print("Verified retro shell, wallpaper, monitor texture and names.")
    data = {key: json.loads(jar.read(key)) for key in jar.namelist() if key.endswith(".json")}
    with ZipFile(".tools/client.jar") as client:
        vanilla = set(client.namelist())
    for key, model in data.items():
        if not key.startswith(prefix+"models/block/"):
            continue
        if model.get("parent","").startswith("pixelpc:block/"):
            parent=data[prefix+"models/"+model["parent"].split(":")[1]+".json"]
            model={**parent, **model, "textures":{**parent["textures"], **model["textures"]}}
        for element in model["elements"]:
            for face in element["faces"].values():
                namespace, texture = model["textures"][face["texture"][1:]].split(":")
                path = f"assets/{namespace}/textures/{texture}.png"
                assert path in (vanilla if namespace=="minecraft" else jar.NameToInfo), path
    for tier in ("go","one","pro"):
        name="minebook_"+tier
        laptop=data[prefix+"blockstates/"+name+".json"]["variants"]
        for i, facing in enumerate(directions):
            closed=laptop[f"facing={facing},open=false"]
            assert closed["y"]==i*90 and closed["model"]=="pixelpc:block/"+name+"_closed"
            assert prefix+"models/block/"+name+"_closed.json" in data
            for lit in boolean:
                variant=laptop[f"facing={facing},lit={lit},open=true"]
                assert variant["y"] == i*90
                assert variant["model"] == "pixelpc:block/"+name+("_on" if lit=="true" else "")
                assert prefix+"models/"+variant["model"].split(":")[1]+".json" in data
        assert data[prefix+"items/"+name+".json"]["model"]["model"]=="pixelpc:block/"+name+"_closed"
        assert "pixelpc:"+name in data["data/minecraft/tags/block/mineable/pickaxe.json"]["values"]
        drop=data["data/pixelpc/loot_table/blocks/"+name+".json"]["pools"][0]["entries"][0]
        assert drop["name"]=="pixelpc:"+name and drop["functions"]==[
            dict(function="minecraft:copy_components",source="block_entity",include=["minecraft:custom_data"])]
    print("Verified folded and open MineBook orientations, power states and drops.")
    for disk in ("hdd_500","hdd_3072","board_mini","board_plus","board_pro","gpu_4","gpu_8","gpu_16","ram_8","ram_16","ram_32","cpu_m1","cpu_m2","cpu_m3","hdd_128","hdd_512","ssd_256","ssd_1024"):
        assert data[prefix+"items/"+disk+".json"]["model"]["model"]=="pixelpc:item/"+disk
        shape=data[prefix+"models/item/"+disk+".json"]
        for element in shape["elements"]:
            for face in element["faces"].values():
                path=shape["textures"][face["texture"][1:]].split(":")[1]
                assert prefix+"textures/"+path+".png" in jar.namelist()
        for language in ("ru_ru","uk_ua","en_us"):
            assert "item.pixelpc."+disk in data[prefix+"lang/"+language+".json"]
    cpu=data[prefix+"models/item/cpu_m1.json"]
    assert {"gui","firstperson_righthand","thirdperson_righthand","ground"} <= cpu["display"].keys()
    assert all(0<=a<b<=16 for part in cpu["elements"] for a,b in zip(part["from"],part["to"]))
    assert "pixelpc/meshes/item/cpu_m1.bin" in jar.namelist()
    for item in ("board_mini","board_plus","board_pro","ram_8","ram_16","ram_32"):
        assert len(jar.read("pixelpc/meshes/item/"+item+".bin"))>1000
    print("Verified boards, RAM, graphics cards, CPU, HDD and SSD models, textures and translations.")
    for chassis in ("tower","tower_basic","tower_pro"):
        path=prefix+"models/block/"+chassis
        powered=json.loads(jar.read(path+"_on0.json"))
        shell=json.loads(jar.read(path+"_open.json"))
        assert "running" not in powered["textures"]
        assert len(powered["elements"])==len(shell["elements"]), chassis
    for face in directions:
        for case,chassis in enumerate(("tower","tower_basic","tower_pro")):
            part = ("shadow_","shadow_","prism_")[case]
            for step,cpu,gpu in itertools.product(range(8),range(3),range(3)):
                layers=list(models("assembly_bench",dict(facing=face,step=str(step),chassis=str(case),cpu=str(cpu),gpu=str(gpu))))
                assert len(layers)==[1,2,2,3,3,3,4,4][step]
                assert ("bench_"+chassis+"_open" in layers)==(step>0)
                assert ("bench_"+part+"chip"+str(cpu) in layers)==(step>=3)
                assert not any(name.endswith(("ram0","ram1","board")) for name in layers)
                assert ("bench_"+part+"graphics"+str(gpu) in layers)==(step>=6)
                assert all(prefix+"models/block/"+name+".json" in data for name in layers)
            for view,lit,layout in itertools.product(range(8),boolean,range(6)):
                layers=list(models(chassis,dict(facing=face,view=str(view),lit=lit,layout=str(layout))))
                if 1<=view<=3:
                    assert sorted(layers)==sorted([chassis+("_on0" if lit=="true" else "_open")]+[part+"chip"+str(layout%3),part+"graphics"+str(view-1)])
                else:
                    assert layers==[chassis]
                assert all(prefix+"models/block/"+name+".json" in data for name in layers)
    assert data["data/pixelpc/recipe/assembly_bench.json"]["result"]["id"]=="pixelpc:assembly_bench"
    assert data["data/pixelpc/loot_table/blocks/assembly_bench.json"]["pools"][0]["entries"][0]["name"]=="pixelpc:assembly_bench"
    assert "pixelpc:assembly_bench" in data["data/minecraft/tags/block/mineable/pickaxe.json"]["values"]
    print("Verified assembly steps and installed GPU models across all tower states.")
    atm = data[prefix+"blockstates/atm.json"]["variants"]
    for i,d in enumerate(directions):
        assert atm["facing="+d] == {"model":"pixelpc:block/atm","y":90*i}
    assert data[prefix+"items/atm.json"]["model"]["model"]=="pixelpc:block/atm"
    assert data["data/pixelpc/recipe/atm.json"]["result"]["id"]=="pixelpc:atm"
    assert data["data/pixelpc/loot_table/blocks/atm.json"]["pools"][0]["entries"][0]["name"]=="pixelpc:atm"
    assert "pixelpc:atm" in data["data/minecraft/tags/block/mineable/pickaxe.json"]["values"]
    print("Verified ATM model, facing, recipe, drops and pickaxe tag.")
    speakers = data[prefix+"blockstates/speaker.json"]["variants"]
    for index, direction in enumerate(directions):
        assert speakers["facing="+direction] == {"model":"pixelpc:block/speaker","y":index*90}
    assert "META-INF/jars/jlayer.jar" in jar.namelist()
    for sides in itertools.product(boolean, repeat=4):
        parts = list(models("desk", dict(zip(directions, sides))))
        assert parts.count("desk_top") == 1
        assert parts.count("desk_trim") == sides.count("false")
        assert parts.count("desk_leg") == sum(sides[i] == sides[i-1] == "false" for i in range(4))
    # Every mesh has four UV-mapped vertices per face, including triangle padding.
    import math
    binaries = [n for n in jar.namelist() if n.startswith("pixelpc/meshes/") and n.endswith(".bin")]
    assert len(binaries) >= 32
    for file in binaries:
        blob = jar.read(file)
        count, = struct.unpack(">I", blob[:4])
        assert 0 < count <= 8192 and len(blob) == 4+80*count, file
        model = data[prefix+"models/"+file[len("pixelpc/meshes/"):-4]+".json"]
        tex = model["textures"]["mesh"].split(":")[1]
        assert prefix+"textures/"+tex+".png" in jar.namelist()
        for x,y,z,u,v in struct.iter_unpack(">fffff", blob[4:]):
            assert all(math.isfinite(k) and -0.01 <= k <= 1.01 for k in (x,y,z,u,v)), file
    for fan, original in zip(("frostik","hush","noctis","arc","pearl"),(1774,2118,2054,2250,2166)):
        stem="pixelpc/meshes/item/fan_"+fan
        blob=jar.read(stem+".bin")
        count,=struct.unpack(">I",blob[:4])
        split,=struct.unpack(">I",jar.read(stem+".rotor"))
        assert 0 < split < count <= original*.8, fan
        for index, face in enumerate(struct.iter_unpack(">20f",blob[4:])):
            a,b,c=face[:3],face[5:8],face[10:13]
            x,y,z=[i-j for i,j in zip(b,a)]
            u,v,w=[i-j for i,j in zip(c,a)]
            assert math.hypot(y*w-z*v,z*u-x*w,x*v-y*u)>1e-10, (fan,index)
            if index>=split:
                assert all(math.hypot(face[k]-.5,face[k+1]-.5)<5.45/16 for k in range(0,20,5)), fan
    print("Verified fan geometry budgets, face normals and rotor bounds.")
    drives = ("hdd_128","hdd_512","ssd_256","ssd_1024","hdd_500","hdd_3072")
    for chassis,kind,dy,dz in (("tower_pro","prism_",0,0),("tower","shadow_",0.47,-2.06),("tower_basic","shadow_",0.47,-2.06)):
        for index,name in enumerate(drives,1):
            drive = kind+name
            for face,lit,view in itertools.product(directions,boolean,range(4)):
                state = dict(facing=face,lit=lit,view=str(view),layout="0")
                empty = list(models(chassis,dict(state,drive="0")))
                assert not any(layer.startswith((kind+"hdd",kind+"ssd")) for layer in empty)
                assert list(models(chassis,dict(state,drive=str(index))))==empty+([drive] if view else [])
            obj = data[prefix+"models/block/"+drive+".json"]
            if obj["elements"]:
                points = [e[k] for e in obj["elements"] for k in ("from","to")]
            else:
                blob = jar.read("pixelpc/meshes/block/"+drive+".bin")
                points = [(16*x,16*y,16*z) for x,y,z,u,v in struct.iter_unpack(">fffff",blob[4:])]
            assert points and all(6.48<=x<=7.3 and 8.2<=y-dy<=11.8 and 5.68<z-dz<8.02 for x,y,z in points), name
    print("Verified all six drives and empty trays in Prism V10, Shadow Glass and Classic Tower.")
    for form in ("tower_open","tower_on0","bench_tower_open"):
        elements = data[prefix+"models/block/"+form+".json"]["elements"]
        fans = [e for e in elements if any(f["texture"]=="#pc_fan" for f in e["faces"].values())]
        assert not fans, form
    for i in range(3):
        chip = data[prefix+f"models/block/shadow_chip{i}.json"]["elements"]
        assert not any(f["texture"]=="#pc_fan" for e in chip for f in e["faces"].values())
        blob = jar.read(f"pixelpc/meshes/block/shadow_graphics{i}.bin")
        points = list(struct.iter_unpack(">fffff",blob[4:]))
        assert all(6.1<x*16<10.4 and 5.4<y*16<7 and 6.1<z*16<14.33 for x,y,z,u,v in points)
        assert max(p[2] for p in points)*16>14.25
    # Prism V10 has a rear-mounted horizontal card and a separate CPU fan.
    for form in ("tower_pro_open","tower_pro_on0","bench_tower_pro_open"):
        elements = data[prefix+"models/block/"+form+".json"]["elements"]
        fans = [e for e in elements if any(f["texture"]=="#pc_fan" for f in e["faces"].values())]
        assert not fans, form
    intake_top=5.45+1.415*3.84/12*0.68
    atlas = prefix+"textures/block/prism_spin.png"
    assert json.loads(jar.read(atlas+".mcmeta"))["animation"]["frametime"]==1
    assert struct.unpack(">II",jar.read(atlas)[16:24])==(64,384)
    for i in range(3):
        chip = data[prefix+f"models/block/bench_prism_chip{i}.json"]["elements"]
        assert sum(any(face["texture"]=="#pc_fan" for face in e["faces"].values()) for e in chip)==0
        assert all("#pc_fan"!=f["texture"] for e in data[prefix+f"models/block/prism_chip{i}.json"]["elements"]
                   for f in e["faces"].values())
        blob = jar.read(f"pixelpc/meshes/block/prism_graphics{i}.bin")
        points = list(struct.iter_unpack(">fffff",blob[4:]))
        assert all(6.1<x*16<10.4 and intake_top+0.3<y*16<8 and 6.5<z*16<14.8 for x,y,z,u,v in points)
        assert max(p[2] for p in points)*16>14.7
    # Compact cases share the same window.

    widths = []
    for part in ("pc_graphics","pc_chip"):
        for index in range(3):
            name = f"pixelpc/meshes/block/{part}{index}.bin"
            vertices = list(struct.iter_unpack(">fffff", jar.read(name)[4:]))
            assert all(5.8 <= x*16 <= 10.5 and 4.7 <= y*16 <= 13 and 6.7 <= z*16 <= 13.6
                       for x,y,z,u,v in vertices), name
            if part=="pc_graphics":
                widths.append(max(p[2] for p in vertices)-min(p[2] for p in vertices))
            flat = jar.read(name.replace("/block/", "/block/bench_"))
            for placed,bench in zip(vertices,struct.iter_unpack(">fffff",flat[4:]),strict=True):
                x,y,z,u,v = placed
                expected = ((14.8-0.86*y*16)/16,(13+(x*16-5)*0.47)/16,(8+(z*16-8)*0.86)/16,u,v)
                assert all(abs(a-b)<1e-6 for a,b in zip(bench,expected)), name
    assert widths[0]<widths[1]<widths[2]
    assert len([n for n in jar.namelist() if n.startswith(prefix+"textures/block/bb_") and n.endswith(".png")]) == 39

    grades = {"false":None,"true":"","basic":"_basic","pro":"_pro"}
    for d, keys, mouse in itertools.product(directions,grades,grades):
        state = dict(facing=d,keyboard=keys,mouse=mouse)
        fitted = [name+grades[state[name]] for name in ("keyboard","mouse") if state[name]!="false"]
        assert list(models("desk_mat",state)) == ["desk_mat"]+[part+"_mat" for part in fitted]
        for block in ("desk_mat","monitor","monitor_basic","monitor_pro"):
            pools = data[f"data/pixelpc/loot_table/blocks/{block}.json"]["pools"]
            drops = [pool["entries"][0]["name"] for pool in pools if all(
                all(state.get(k)==v for k,v in cond.get("properties",{}).items()) for cond in pool["conditions"])]
            assert drops == ["pixelpc:"+part for part in [block]+fitted]
        for monitor in ("monitor","monitor_basic","monitor_pro"):
            for lit, view, mat, webcam in itertools.product(boolean,range(8),boolean,boolean):
                state.update(lit=lit,view=str(view),desk_mat=mat,webcam=webcam)
                expected = [monitor+("_on"+str(view) if lit=="true" else "")]
                if mat=="true":
                    expected.append("desk_mat_docked")
                expected.extend(name+("_raised" if mat=="true" else "_docked") for name in fitted)
                if webcam=="true":
                    expected.append(monitor+"_cam")
                assert list(models(monitor,state)) == expected, (monitor,state)
                assert all(prefix+"models/block/"+name+".json" in data for name in expected)
    for name in ("monitor","monitor_basic","monitor_pro"):
        for view in range(8):
            panel=data[f"{prefix}models/block/{name}_on{view}.json"]
            lcd,=[e for e in panel["elements"] if e["faces"].get("north",{}).get("texture")=="#active"]
            w,h,_=[b-a for a,b in zip(lcd["from"],lcd["to"])]
            assert abs(w/h-16/9)<.0001, name
            assert panel["textures"]["active"]==f"pixelpc:block/wide_view{view}"
            assert prefix+f"textures/block/wide_view{view}.png" in jar.namelist()
            assert max(e["to"][1] for e in panel["elements"])==12.5
            assert all(0<=e["from"][0]<e["to"][0]<=16 for e in panel["elements"])
        camera=data[f"{prefix}models/block/{name}_cam.json"]["elements"]
        assert min(e["from"][1] for e in camera)==12.4
        copy=data[f"data/pixelpc/loot_table/blocks/{name}.json"]["pools"][0]["entries"][0]["functions"][0]
        assert copy["properties"]==["webcam"] and copy["block"]=="pixelpc:"+name
        assert data[prefix+"items/"+name+".json"]["model"]["cases"][0]["model"]["model"].endswith("/"+name+"_webcam")
    # Docking and rotation should not bring the full-detail source geometry back.
    for name,budget in (("mouse_basic",1170),("mouse",938),("mouse_pro",938),("microphone_basic",790),
                        ("microphone",1342),("microphone_pro",1182)):
        variants=("", "_diagonal") if name.startswith("mic") else ("","_docked","_raised","_mat")
        for suffix in variants:
            blob=jar.read("pixelpc/meshes/block/"+name+suffix+".bin")
            assert 0 < struct.unpack(">I",blob[:4])[0] <= budget, (name,suffix)
    for suffix in ("","_docked","_raised","_mat"):
        model=data[prefix+"models/block/mouse_pro"+suffix+".json"]
        assert not model["elements"] and model["textures"]["mesh"]=="pixelpc:block/bb_hyperblock_mouse"
        blob=jar.read("pixelpc/meshes/block/mouse_pro"+suffix+".bin")
        verts=list(struct.iter_unpack(">fffff",blob[4:]))
        assert min(v[1] for v in verts)>=0 and max(v[1] for v in verts)<1.1/16
        assert any(534<u*1024<566 and 134<v*1024<166 for _,_,_,u,v in verts)
        assert all(0<=x<=1 and 0<=z<=1 for x,y,z,u,v in verts)
    for name in ("microphone","microphone_basic","microphone_pro"):
        for i, facing in enumerate(directions):
            for flag in boolean:
                variant=data[f"{prefix}blockstates/{name}.json"]["variants"][f"facing={facing},diagonal={flag}"]
                assert variant["y"]==i*90
                assert "pixelpc/meshes/"+variant["model"].split(":")[1]+".bin" in binaries
    print("Verified 39 hardware textures, mesh faces, 12288 monitor states and tier-specific drops.")
    discs = data[prefix+"blockstates/disc.json"]["variants"]
    pools = data["data/pixelpc/loot_table/blocks/disc.json"]["pools"]
    for n in range(1, 5):
        for d in directions:
            path = discs[f"facing={d},discs={n}"]["model"].split(":")[1]
            parts = data[prefix+"models/"+path+".json"]["elements"]
            assert len(parts) == 4*n and max(part["to"][1] for part in parts) == 0.625*n
            assert all(abs(p["to"][0]-p["from"][0]-5)<1e-6 for p in parts[::4])
        drops = [entry for pool in pools for entry in pool["entries"]
                 if any(c.get("properties", {}).get("discs") == str(n) for c in pool["conditions"])]
        assert len(drops) == 1 and drops[0]["name"] == "pixelpc:disc"
        assert drops[0]["functions"] == [{"function":"minecraft:set_count", "count":n}]
    chair = data[prefix+"blockstates/chair.json"]["variants"]
    assert len(chair) == 8
    for d, half in itertools.product(directions, ["lower", "upper"]):
        assert chair[f"facing={d},half={half}"]["model"].endswith("chair_"+half)

    # Only starter blocks and MinePhone devices have vanilla recipes.
    recipes = {key: value for key, value in data.items() if key.startswith("data/pixelpc/recipe/")}
    phones={"spark":"copper_ingot","wave":"gold_ingot","apex":"diamond"}
    expected={"atm","assembly_bench"} | {"phone_"+key for key in phones}
    assert set(recipes)=={"data/pixelpc/recipe/"+name+".json" for name in expected}
    for key,material in phones.items():
        recipe=recipes[f"data/pixelpc/recipe/phone_{key}.json"]
        assert recipe["pattern"]==["IGI","RCR","IMI"]
        assert recipe["key"]["C"]=="minecraft:"+material
        assert recipe["result"]=={"id":"pixelpc:phone_"+key,"count":1}
    for recipe in recipes.values():
        assert recipe["type"] == "minecraft:crafting_shaped"
        assert all(item.startswith("minecraft:") for item in recipe["key"].values())
        assert set("".join(recipe["pattern"])) - {" "} == set(recipe["key"])
    print("Verified vanilla-only starter recipes and three MinePhone recipes.")
print("Verified desk joins, webcam and keyboard combinations, eight microphone angles, mouse orientation, speakers, discs and chair halves.")
