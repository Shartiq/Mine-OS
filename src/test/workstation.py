"""Run after build.ps1 to check every furniture model combination in the JAR."""
import itertools
import json
from zipfile import ZipFile

prefix = "assets/pixelpc/"
directions = ["north", "east", "south", "west"]
boolean = ["false", "true"]


def models(kind, state):
    root = data[f"{prefix}blockstates/{kind}.json"]
    for part in root["multipart"]:
        if all(state.get(k) == v for k, v in part.get("when", {}).items()):
            yield part["apply"]["model"].split("/")[-1]


with ZipFile("dist/pixelpc-0.5.0.jar") as jar:
    assert jar.testzip() is None
    data = {key: json.loads(jar.read(key)) for key in jar.namelist() if key.endswith(".json")}
    for key, model in data.items():
        if not key.startswith(prefix+"models/block/"):
            continue
        for element in model["elements"]:
            for face in element["faces"].values():
                texture = model["textures"][face["texture"][1:]].split(":")[1]
                assert prefix+"textures/"+texture+".png" in jar.namelist()
    for sides in itertools.product(boolean, repeat=4):
        parts = list(models("desk", dict(zip(directions, sides))))
        assert parts.count("desk_top") == 1
        assert parts.count("desk_trim") == sides.count("false")
        assert parts.count("desk_leg") == sum(sides[i] == sides[i-1] == "false" for i in range(4))
    for d, lit, view, keyboard in itertools.product(directions, boolean, range(5), boolean):
        state = dict(facing=d, lit=lit, view=str(view), keyboard=keyboard)
        parts = list(models("monitor", state))
        assert parts == (["monitor_on"+str(view) if lit == "true" else "monitor"]
                         + (["keyboard_docked"] if keyboard == "true" else []))
    for kind in ("keyboard", "keyboard_docked"):
        parts = data[f"{prefix}models/block/{kind}.json"]["elements"]
        assert [p["faces"]["up"].get("rotation", 0) for p in parts] == [180, 180, 0]
    chair = data[prefix+"blockstates/chair.json"]["variants"]
    assert len(chair) == 8
    for d, half in itertools.product(directions, ["lower", "upper"]):
        assert chair[f"facing={d},half={half}"]["model"].endswith("chair_"+half)
print("Verified desk joins, monitor accessories, mouse orientation and chair halves.")
