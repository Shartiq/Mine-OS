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


with ZipFile("dist/pixelpc-0.68.1.jar") as jar:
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
        for key in re.findall(r'\b' + method + r'\("([\w.]+)"\)', code):
            required.add("gui.pixelpc." + namespace + key)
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
    for key, model in data.items():
        if not key.startswith(prefix+"models/block/"):
            continue
        if model.get("parent","").startswith("pixelpc:block/"):
            parent=data[prefix+"models/"+model["parent"].split(":")[1]+".json"]
            model={**parent, **model, "textures":{**parent["textures"], **model["textures"]}}
        for element in model["elements"]:
            for face in element["faces"].values():
                texture = model["textures"][face["texture"][1:]].split(":")[1]
                assert prefix+"textures/"+texture+".png" in jar.namelist()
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
        assert data["data/pixelpc/recipe/"+name+".json"]["result"]["id"]=="pixelpc:"+name
        assert "pixelpc:"+name in data["data/minecraft/tags/block/mineable/pickaxe.json"]["values"]
        drop=data["data/pixelpc/loot_table/blocks/"+name+".json"]["pools"][0]["entries"][0]
        assert drop["name"]=="pixelpc:"+name and drop["functions"]==[
            dict(function="minecraft:copy_components",source="block_entity",include=["minecraft:custom_data"])]
    print("Verified folded and open MineBook orientations, power states, recipes and drops.")
    for disk in ("board_mini","board_pro","gpu_4","gpu_8","gpu_16","ram_8","ram_16","ram_32","cpu_m1","cpu_m2","cpu_m3","hdd_128","hdd_512","ssd_256","ssd_1024"):
        assert data[prefix+"items/"+disk+".json"]["model"]["model"]=="pixelpc:item/"+disk
        shape=data[prefix+"models/item/"+disk+".json"]
        for element in shape["elements"]:
            for face in element["faces"].values():
                path=shape["textures"][face["texture"][1:]].split(":")[1]
                assert prefix+"textures/"+path+".png" in jar.namelist()
        assert data["data/pixelpc/recipe/"+disk+".json"]["result"]["id"]=="pixelpc:"+disk
        for language in ("ru_ru","uk_ua","en_us"):
            assert "item.pixelpc."+disk in data[prefix+"lang/"+language+".json"]
    cpu=data[prefix+"models/item/cpu_m1.json"]
    assert {"gui","firstperson_righthand","thirdperson_righthand","ground"} <= cpu["display"].keys()
    assert all(0<=a<b<=16 for part in cpu["elements"] for a,b in zip(part["from"],part["to"]))
    assert len(cpu["elements"])>=3
    print("Verified boards, RAM, graphics cards, CPU, HDD and SSD models, textures, recipes and translations.")
    for face in directions:
        for step in range(8):
            layers=list(models("assembly_bench",dict(facing=face,step=str(step))))
            assert len(layers)==[1,2,3,4,5,6,6,7][step]
            assert ("assembly_second" in layers)==(step in (5,7))
            assert ("assembly_gpu" in layers)==(step>=6)
            assert all(prefix+"models/block/"+name+".json" in data for name in layers)
        for view,lit in itertools.product(range(8),boolean):
            layers=list(models("tower",dict(facing=face,view=str(view),lit=lit)))
            assert layers[0]==("tower_on0" if lit=="true" else "tower")
            assert layers[1:]==(["pc_graphics"+str(view-1)] if 1<=view<=3 else [])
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
    assert data["data/pixelpc/recipe/speaker.json"]["result"]["id"] == "pixelpc:speaker"
    assert "META-INF/jars/jlayer.jar" in jar.namelist()
    for sides in itertools.product(boolean, repeat=4):
        parts = list(models("desk", dict(zip(directions, sides))))
        assert parts.count("desk_top") == 1
        assert parts.count("desk_trim") == sides.count("false")
        assert parts.count("desk_leg") == sum(sides[i] == sides[i-1] == "false" for i in range(4))
    accessories = ("keyboard", "mouse", "desk_mat")
    recipe = data["data/pixelpc/recipe/desk_kit.json"]
    assert recipe["type"] == "minecraft:crafting_shapeless"
    assert sorted(recipe["ingredients"]) == sorted("pixelpc:" + name for name in accessories)
    assert recipe["result"] == {"id": "pixelpc:desk_kit"}
    assert len(data[prefix+"models/block/desk_kit.json"]["elements"]) == 362
    assert data["data/pixelpc/loot_table/blocks/desk_kit.json"]["pools"][0]["entries"][0]["name"] == "pixelpc:desk_kit"
    for d, keys, mouse in itertools.product(directions, boolean, boolean):
        key = f"facing={d},keyboard={keys},mouse={mouse}"
        block = data[prefix+"blockstates/desk_mat.json"]["variants"][key]["model"]
        parts = {name for name, flag in (("keyboard",keys), ("mouse",mouse)) if flag == "true"}
        assert len(data[prefix+"models/"+block.split(":")[1]+".json"]["elements"]) == (
            8 + (274 if "keyboard" in parts else 0) + (80 if "mouse" in parts else 0))
        pools = data["data/pixelpc/loot_table/blocks/desk_mat.json"]["pools"]
        drops = [pool["entries"][0]["name"] for pool in pools
                 if all(set(cond.get("properties", {})) <= parts for cond in pool["conditions"])]
        assert sorted(drops) == sorted("pixelpc:"+name for name in parts | {"desk_mat"})
    pools = data["data/pixelpc/loot_table/blocks/monitor.json"]["pools"][1:]
    assert len(pools) == 3
    for name, pool in zip(accessories, pools):
        assert pool["entries"][0]["name"] == "pixelpc:" + name
        assert pool["conditions"][-1]["properties"] == {name: "true"}
    for d, lit, view, keyboard, mouse, desk_mat, webcam in itertools.product(
            directions, boolean, range(8), boolean, boolean, boolean, boolean):
        state = dict(facing=d, lit=lit, view=str(view), keyboard=keyboard, mouse=mouse, desk_mat=desk_mat, webcam=webcam)
        parts = list(models("monitor", state))
        expected = ["monitor_on"+str(view) if lit == "true" else "monitor"]
        if webcam == "true":
            expected.append("webcam_docked")
        if desk_mat == "true":
            expected.append("desk_mat_docked")
        for name in ("keyboard", "mouse"):
            if state[name] == "true":
                expected.append(name + ("_raised" if desk_mat == "true" else "_docked"))
        assert parts == expected, state
    monitor = data["data/pixelpc/loot_table/blocks/monitor.json"]["pools"][0]["entries"][0]
    copy = monitor["functions"][0]
    assert copy["function"] == "minecraft:copy_state" and copy["properties"] == ["webcam"]
    assert copy["conditions"][0]["properties"] == {"webcam":"true"}
    assert data[prefix+"items/monitor.json"]["model"]["cases"][0]["model"]["model"].endswith("/monitor_webcam")
    assert data["data/pixelpc/recipe/webcam.json"]["result"]["id"] == "pixelpc:webcam"
    for name in accessories:
        variants = data[f"{prefix}blockstates/{name}.json"]["variants"]
        for i, direction in enumerate(directions):
            yaw = (i * 90 + 180) % 360
            rotations = [v["y"] for key, v in variants.items() if key.split(",")[0] == "facing=" + direction]
            assert rotations == [yaw] * (4 if name == "desk_mat" else 1)
            for layer in data[prefix+"blockstates/monitor.json"]["multipart"]:
                if layer["when"].get("facing") == direction and name in layer["when"]:
                    assert layer["apply"]["y"] == yaw
        model = data[f"{prefix}models/block/{name}.json"]
        assert len(model["elements"]) == {"keyboard":274, "mouse":80, "desk_mat":8}[name]
        for part in model["elements"]:
            for face in part["faces"].values():
                assert all(0 <= v <= 16 for v in face["uv"])
        for suffix in (["_docked"] if name == "desk_mat" else ["_docked", "_raised"]):
            parts = data[f"{prefix}models/block/{name}{suffix}.json"]["elements"]
            assert min(part["from"][1] for part in parts) == (0.107 if suffix == "_raised" else 0)
            assert all(10.2 <= part["from"][2] <= part["to"][2] <= 16 for part in parts)
            if name == "mouse":
                assert min(part["from"][0] for part in parts) > 12
            if name == "keyboard":
                assert max(part["to"][0] for part in parts) < 12
    print("Verified independent peripheral models, orientation, drops and 1024 monitor states.")
    # Faces pointing in the same direction at the same depth compete in the depth buffer.
    pad = data[prefix+"models/block/console.json"]["elements"]
    for a, b in itertools.combinations(pad, 2):
        for axis in range(3):
            if all(min(a["to"][j], b["to"][j]) > max(a["from"][j], b["from"][j])+1e-6
                   for j in range(3) if j != axis):
                for side in ("from", "to"):
                    assert abs(a[side][axis]-b[side][axis]) > 1e-6, (a["from"], b["from"], side, axis)
    mic = data[prefix+"models/block/microphone.json"]["elements"]
    assert max(p["to"][1] for p in mic)==8.75 and min(p["from"][1] for p in mic)==0
    for i, facing in enumerate(directions):
        for flag in boolean:
            variant = data[prefix+"blockstates/microphone.json"]["variants"][f"facing={facing},diagonal={flag}"]
            assert variant["y"] == i*90
            model = data[prefix+"models/"+variant["model"].split(":")[1]+".json"]
            assert len(model["elements"]) == len(mic)
            for element in model["elements"]:
                assert element.get("rotation") == (dict(axis="y", angle=-45, origin=[8,0,8]) if flag=="true" else None)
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

    # Vanilla inputs available without commands in an ordinary Survival world.
    from collections import Counter
    vanilla = set("""
        iron_ingot copper_ingot redstone crafting_table glass_pane emerald hopper gold_ingot
        lapis_lazuli quartz diamond black_wool leather stone_button black_concrete gold_nugget
        amethyst_shard dark_oak_slab string paper iron_nugget iron_bars black_carpet
    """.split())
    reachable = {"minecraft:" + item for item in vanilla}
    inputs = {}
    items = {"pixelpc:" + name.split("/")[-1][:-5] for name in jar.namelist()
             if name.startswith(prefix + "items/") and name.endswith(".json")}
    for name in jar.namelist():
        if not name.startswith("data/pixelpc/recipe/") or not name.endswith(".json"):
            continue
        recipe = json.loads(jar.read(name))
        if recipe["type"] == "minecraft:crafting_shaped":
            rows = recipe["pattern"]
            assert 1 <= len(rows) <= 3 and all(1 <= len(r) == len(rows[0]) <= 3 for r in rows), name
            parts = [recipe["key"][ch] for row in rows for ch in row if ch != " "]
        else:
            assert recipe["type"] == "minecraft:crafting_shapeless", name
            parts = recipe["ingredients"]
        assert 1 <= len(parts) <= 9, name
        result = recipe["result"]
        inputs[result["id"]] = Counter(parts)
        if result["id"] == "pixelpc:desk":
            assert result["count"] == 3
    while True:
        added = {item for item, parts in inputs.items() if set(parts) <= reachable} - reachable
        if not added:
            break
        reachable.update(added)
    missing = (items | set(inputs)) - reachable
    assert not missing, {item: set(inputs.get(item, {})) - reachable for item in missing}
    kit = "assembly_bench tower board_mini cpu_m1 ram_8 gpu_4 hdd_128 monitor keyboard mouse desk_mat chair desk"
    total = sum((inputs["pixelpc:" + item] for item in kit.split()), Counter())
    assert {k.removeprefix("minecraft:"): v for k, v in total.items()} == dict(
        iron_ingot=25, redstone=13, copper_ingot=7, gold_ingot=2, gold_nugget=9, quartz=6,
        lapis_lazuli=1, glass_pane=5, stone_button=4, iron_nugget=1, iron_bars=1, crafting_table=1,
        dark_oak_slab=3, black_wool=2, black_carpet=5, leather=2), total
    print(f"Verified {len(items)} Survival items and starter crafting totals.")
print("Verified desk joins, webcam and keyboard combinations, eight microphone angles, mouse orientation, speakers, discs and chair halves.")
