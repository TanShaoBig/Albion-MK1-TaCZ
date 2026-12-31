"""Assemble TaCZ data from the matching release, with local Lua and notices."""
from argparse import ArgumentParser
from hashlib import sha256
import json
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parent
PREFIX = "assets/albion_mk1/custom/albion_mk1_builtin/"
LUA = "assets/albion_mk1/scripts/mk1.lua"
NOTICES = ("LICENSE", "NOTICE.txt", "LICENSES/CC-BY-NC-4.0.txt", "LICENSES/GPL-3.0.txt")
VERSION = (ROOT / "VERSION").read_text("ascii").strip()


def load_data(jar):
    """Do not execute or import classes, scripts or shaders from the input JAR."""
    expected = (ROOT / "assets.sha256").read_text("ascii").split()[0]
    if not jar.is_file() or sha256(jar.read_bytes()).hexdigest() != expected:
        raise SystemExit(f"Supply the original v{VERSION} JAR via -PassetJar=... (see BUILDING.md)")
    data = {}
    with ZipFile(jar) as source:
        for entry in source.namelist():
            if not entry.startswith(PREFIX) or not entry.endswith((".png", ".ogg", ".json")):
                continue
            name = entry[len(PREFIX):]
            if name.startswith("/") or "\\" in name or ".." in name.split("/") or name in data:
                raise ValueError(f"Invalid pack path {name}")
            data[name] = source.read(entry)
    meta = json.loads(data["gunpack.meta.json"])
    if meta != {"namespace": "albion_mk1", "dependencies": {"albion_mk1": f"[{VERSION}]"}}:
        raise ValueError("Unexpected gun pack namespace or version")
    data[LUA] = (ROOT / "mk1.lua").read_bytes()
    for name in NOTICES:
        data[name] = (ROOT / name).read_bytes()
    return data


def assemble(data, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    digest = sha256()
    with ZipFile(output, "w") as archive:
        def put(name, raw):
            item = ZipInfo(name, date_time=(2026, 12, 29, 0, 0, 0))
            item.compress_type = ZIP_DEFLATED
            archive.writestr(item, raw)

        for name, raw in sorted(data.items()):
            put(name, raw)
            digest.update(name.encode() + b"\0" + sha256(raw).digest())
        # Let TaCZ refresh exported files even for same-size edits.
        put(f"albion-{digest.hexdigest()}.stamp", VERSION.encode())


if __name__ == "__main__":
    cli = ArgumentParser(description=__doc__)
    cli.add_argument("asset_jar", type=Path)
    cli.add_argument("output", type=Path)
    args = cli.parse_args()
    assemble(load_data(args.asset_jar), args.output)
