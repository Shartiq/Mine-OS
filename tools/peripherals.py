"""Export the three Blockbench sources, preserving embedded textures and per-face UVs."""
import base64
import copy
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1]
resources = root / "src/main/resources"
assets = resources / "assets/pixelpc"
data = resources / "data/pixelpc"
sources = root / "models/blockbench/peripherals"
names = ("keyboard", "mouse", "desk_mat")
directions = ("north", "east", "south", "west")


def read(path):
    return json.loads(path.read_text(encoding="utf8"))


def save(path, obj, compact=False):
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=None if compact else 2) + "\n", encoding="utf8")


def export(name):
    source = read(sources / ("keyboard_EN.bbmodel" if name == "keyboard" else name + ".bbmodel"))
    texture = "peripheral_" + name
    png = source["textures"][0]["source"].split(",", 1)[1]
    (assets / f"textures/block/{texture}.png").write_bytes(base64.b64decode(png, validate=True))
    size = source["resolution"]
    factors = [16 / size["width"], 16 / size["height"]] * 2
    for suffix in ("", "_docked", "_raised"):
        if name == "desk_mat" and suffix == "_raised":
            continue

        def point(coords):
            x, y, z = coords
            if suffix:
                # Source faces south. Blockstate yaw turns the kit towards the seated player.
                x += {"keyboard": -2, "mouse": 5.5, "desk_mat": 0}[name]
                z = 13.1 + (z - 8) * (5.8 / 7.08 if name == "desk_mat" else 1)
                if suffix == "_raised":
                    y += 0.107
            return [round(v, 6) for v in (x, y, z)]

        parts = []
        for cube in source["elements"]:
            if cube["type"] != "cube" or any(cube.get("rotation", [])):
                raise ValueError("Unsupported Blockbench geometry in " + name)
            faces = {}
            for side, face in cube["faces"].items():
                if face["texture"] != 0:
                    raise ValueError("Unexpected texture on " + name)
                faces[side] = dict(face, texture="#skin", uv=[v * f for v, f in zip(face["uv"], factors)])
            parts.append({"from": point(cube["from"]), "to": point(cube["to"]), "faces": faces})
        model = {"parent": "minecraft:block/block", "textures": {"particle": "#skin", "skin": "pixelpc:block/" + texture},
                 "elements": parts}
        if not suffix:
            scale = {"keyboard": 1.32, "mouse": 3.3, "desk_mat": 0.86}[name]
            model["display"] = {"gui": {"rotation": [54, 12, 0], "translation": [0, 4.55 * scale, 0],
                                       "scale": [scale] * 3}}
        save(assets / f"models/block/{name}{suffix}.json", model, True)
    save(assets / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": "pixelpc:block/" + name}})
    save(assets / f"blockstates/{name}.json", {"variants": {
        "facing=" + d: {"model": "pixelpc:block/" + name, "y": (180 + i * 90) % 360}
        for i, d in enumerate(directions)}})
    save(data / f"loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [
        {"rolls": 1, "entries": [{"type": "minecraft:item", "name": "pixelpc:" + name}],
         "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


for name in names:
    export(name)

path = assets / "blockstates/monitor.json"
layers = [layer for layer in read(path)["multipart"] if not set(names).intersection(layer["when"])]
for i, d in enumerate(directions):
    for name in ("desk_mat", "keyboard", "mouse"):
        for suffix in (["_docked"] if name == "desk_mat" else ["_docked", "_raised"]):
            when = {"facing": d, name: "true"}
            if name != "desk_mat":
                when["desk_mat"] = "true" if suffix == "_raised" else "false"
            layers.append({"when": when, "apply": {"model": "pixelpc:block/" + name + suffix, "y": (180 + i * 90) % 360}})
save(path, {"multipart": layers})

path = data / "loot_table/blocks/monitor.json"
loot = read(path)
loot["pools"] = [pool for pool in loot["pools"] if pool["entries"][0]["name"] == "pixelpc:monitor"]
for name in names:
    pool = read(data / f"loot_table/blocks/{name}.json")["pools"][0]
    pool["conditions"].append({"condition": "minecraft:block_state_property", "block": "pixelpc:monitor",
                               "properties": {name: "true"}})
    loot["pools"].append(pool)
save(path, loot)

path = resources / "data/minecraft/tags/block/mineable/pickaxe.json"
tag = read(path)
for name in (*names, "desk_kit"):
    if "pixelpc:" + name not in tag["values"]:
        tag["values"].append("pixelpc:" + name)
save(path, tag)
for name, pattern, ingredients in [
        ("mouse", ["B", "I"], {"B": "stone_button", "I": "iron_nugget"}),
        ("desk_mat", ["CCC"], {"C": "black_carpet"})]:
    save(data / f"recipe/{name}.json", {"type": "minecraft:crafting_shaped", "category": "misc",
         "pattern": pattern, "key": {k: "minecraft:" + v for k, v in ingredients.items()},
         "result": {"id": "pixelpc:" + name}})

for lang, labels, hint in [
    ("en_us", ["Keyboard", "Mouse", "Desk mat"], "Right-click the monitor with a keyboard, mouse or desk mat. Sneak and right-click a part with an empty hand to remove it."),
    ("ru_ru", ["Клавиатура", "Мышь", "Коврик для мыши"], "ПКМ по монитору с клавиатурой, мышью или ковриком присоединяет предмет. Чтобы снять его, нажми Shift + ПКМ по нему пустой рукой."),
    ("uk_ua", ["Клавіатура", "Миша", "Килимок для миші"], "Натисни ПКМ по монітору з клавіатурою, мишею або килимком. Щоб зняти предмет, натисни Shift + ПКМ по ньому порожньою рукою.")]:
    path = assets / f"lang/{lang}.json"
    strings = read(path)
    strings.update({"block.pixelpc." + name: label for name, label in zip(names, labels)})
    key = "gui.pixelpc.web.setup.body"
    strings[key] = ". ".join(strings[key].split(". ")[:2] + [hint])
    save(path, strings)

# A placed mat accepts either accessory first. The second one completes the kit.
kit = "desk_kit"
save(data / "recipe/desk_kit.json", {
    "type": "minecraft:crafting_shapeless", "category": "misc",
    "ingredients": ["pixelpc:" + name for name in names], "result": {"id": "pixelpc:desk_kit"}})
save(assets / "items/desk_kit.json", {"model": {"type": "minecraft:model", "model": "pixelpc:block/desk_kit"}})
base = read(assets / "models/block/desk_mat.json")
for part in ("keyboard", "mouse", kit):
    model = copy.deepcopy(base)
    for accessory in (("keyboard", "mouse") if part == kit else (part,)):
        raised = read(assets / f"models/block/{accessory}_raised.json")
        model["textures"][accessory] = raised["textures"]["skin"]
        for cube in raised["elements"]:
            for end in ("from", "to"):
                cube[end][2] = round(cube[end][2] - 5.1, 6)
            for face in cube["faces"].values():
                face["texture"] = "#" + accessory
            model["elements"].append(cube)
    target = kit if part == kit else "desk_mat_" + part
    save(assets / f"models/block/{target}.json", model, True)

variants = read(assets / "blockstates/desk_mat.json")["variants"]
save(assets / "blockstates/desk_kit.json", {"variants": {
    key: dict(value, model="pixelpc:block/desk_kit") for key, value in variants.items()}})
states = {}
for key, value in variants.items():
    for keys, mouse, target in (("false","false","desk_mat"), ("true","false","desk_mat_keyboard"),
                                ("false","true","desk_mat_mouse"), ("true","true",kit)):
        states[f"{key},keyboard={keys},mouse={mouse}"] = dict(value, model="pixelpc:block/" + target)
save(assets / "blockstates/desk_mat.json", {"variants": states})
mat = read(data / "loot_table/blocks/desk_mat.json")
complete = copy.deepcopy(mat)
complete["pools"][0]["entries"][0]["name"] = "pixelpc:desk_kit"
save(data / "loot_table/blocks/desk_kit.json", complete)
for part in ("keyboard", "mouse"):
    pool = read(data / f"loot_table/blocks/{part}.json")["pools"][0]
    pool["conditions"].append({"condition": "minecraft:block_state_property", "block": "pixelpc:desk_mat",
                               "properties": {part: "true"}})
    mat["pools"].append(pool)
save(data / "loot_table/blocks/desk_mat.json", mat)
for lang, title in [("en_us", "Keyboard, mouse and mat"), ("ru_ru", "Клавиатура и мышь на коврике"),
                    ("uk_ua", "Клавіатура та миша на килимку")]:
    path = assets / f"lang/{lang}.json"
    strings = read(path)
    strings["block.pixelpc.desk_kit"] = title
    save(path, strings)
