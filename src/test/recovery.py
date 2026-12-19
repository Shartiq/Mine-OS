"""Run with Python 3.11+ and a Java 25 runtime. No player data required."""
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

root = Path(__file__).resolve().parents[2]
current = json.loads((root / "src/main/resources/fabric.mod.json").read_text())["version"]
legacy = root / "dist/pixelpc-0.61.0.jar"
candidate = root / f"dist/pixelpc-{current}.jar"
tool = root / "tools/save_recovery.py"
fixture = root / "src/test/java/pixelpc/RecoveryFixture.java"
java = sys.argv[1] if len(sys.argv)>1 else "java"


def run(jar, folder, mode):
    classes=base/jar.stem
    if not classes.exists():
        classes.mkdir()
        subprocess.run([Path(java).with_name("javac"+Path(java).suffix),"-proc:none","-cp",jar,"-d",classes,fixture],check=True)
    subprocess.run([java,"-ea","-cp",str(jar)+os.pathsep+str(classes),"pixelpc.RecoveryFixture",folder,mode],check=True)


with tempfile.TemporaryDirectory() as tmp:
    base=Path(tmp)
    old, backup, trial, rollback=[base / name for name in ("old","backup","trial","rollback")]
    run(legacy,old,"seed")
    subprocess.run([sys.executable,tool,"backup",old/"world",backup,"--client",old],check=True)
    subprocess.run([sys.executable,tool,"restore",backup,trial],check=True)
    run(candidate,trial,"verify")
    run(candidate,trial,"verify")
    (trial/"world/mineid/bank.dat").write_bytes(b"damaged")
    subprocess.run([sys.executable,tool,"restore",backup,rollback],check=True)
    run(legacy,rollback,"verify")
    (backup/"data/world/level.dat").write_bytes(b"damaged")
    for target in (old,base/"invalid"):
        assert subprocess.run([sys.executable,tool,"restore",backup,target],stderr=subprocess.PIPE).returncode
    assert not (base/"invalid").exists()
    run(legacy,old,"verify")
    print("Legacy upgrade, restart, rollback, corruption and overwrite checks passed")
