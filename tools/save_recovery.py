"""Offline, verified Mine-OS backups. Restore into a new folder only."""
import argparse
import contextlib
import hashlib
import json
import os
from pathlib import Path
import shutil
import tempfile


@contextlib.contextmanager
def offline(world):
    lock = world / "session.lock"
    if not lock.exists():
        yield
        return
    with lock.open("r+b") as f:
        try:
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.lockf(f, fcntl.LOCK_EX | fcntl.LOCK_NB, 1)
        except OSError as ex:
            raise ValueError("World in use. Save and stop Minecraft first.") from ex
        yield


def files(root):
    if root.is_symlink() or getattr(root, "is_junction", lambda: False)():
        raise ValueError(f"Refusing linked path {root}")
    if root.is_dir():
        for child in root.iterdir():
            yield from files(child)
    elif root.is_file():
        yield root
    else:
        raise ValueError(f"Missing or unsupported file {root}")


def manifest(root):
    result = {}
    for path in files(root):
        with path.open("rb") as stream:
            result[path.relative_to(root).as_posix()] = hashlib.file_digest(stream, "sha256").hexdigest()
    return result


def sources(world, client):
    for f in files(world):
        if f != world / "session.lock":
            yield f, Path("world") / f.relative_to(world)
    if client:
        config = client / "config"
        if config.is_dir():
            for entry in config.iterdir():
                if entry.name.startswith("mine-os-") or entry.name in {"mineium.txt","minestudio","dime","steamine"}:
                    for f in files(entry):
                        yield f, f.relative_to(client)
        music = client / "minetify"
        if music.is_dir():
            for f in files(music):
                if ".codecs" not in f.relative_to(music).parts:
                    yield f, f.relative_to(client)


def copy_verified(source, target, client=None, restore=False):
    source, target = source.resolve(), target.resolve()
    if client:
        client = client.resolve()
    if target.exists() or target.is_relative_to(source) or (client and target.is_relative_to(client)):
        raise ValueError("Choose a new folder outside the source and client folders")
    if not restore and not (source / "level.dat").is_file():
        raise ValueError("Select a Minecraft world containing level.dat")
    if client and not (client / "config").is_dir():
        raise ValueError("Client config directory missing")
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        stage = Path(tmp) / "stage"
        if restore:
            expected = json.loads((source / "manifest.json").read_text(encoding="utf8"))
            if "world/level.dat" not in expected or manifest(source / "data") != expected:
                raise ValueError("Backup is incomplete or has changed")
            shutil.copytree(source / "data", stage)
            if manifest(stage) != expected:
                raise ValueError("Restore verification failed")
        else:
            with offline(source):
                expected = {}
                for f, rel in sources(source, client):
                    out = stage / "data" / rel
                    out.parent.mkdir(parents=True, exist_ok=True)
                    with f.open("rb") as stream:
                        expected[rel.as_posix()] = hashlib.file_digest(stream, "sha256").hexdigest()
                    shutil.copy2(f, out)
                if manifest(stage / "data") != expected:
                    raise ValueError("Copy verification failed")
                (stage / "manifest.json").write_text(json.dumps(expected, indent=2), encoding="utf8")
        if target.exists():
            raise FileExistsError(target)
        stage.rename(target)
    print(f"Verified {len(expected)} files in {target}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("backup","restore"))
    parser.add_argument("source", type=Path)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--client", type=Path, help="Minecraft instance folder for backup")
    args = parser.parse_args()
    if args.action == "restore" and args.client:
        parser.error("Restore always writes a new directory")
    try:
        copy_verified(args.source, args.destination, args.client, args.action == "restore")
    except (ValueError, OSError) as ex:
        parser.error(str(ex))
