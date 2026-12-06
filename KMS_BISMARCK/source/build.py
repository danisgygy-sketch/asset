"""Regenerate, validate and package the KMS Bismarck add-on.

    python3 source/build.py [--states path/to/minecraft-data/bedrock/<ver>/blockStates.json]

Steps: generate structure -> validate manifest/UUIDs/assets/structure/script -> run the offline
script self-test (if Node.js is installed) -> write builds/*.mcpack and builds/*.mcaddon -> verify the archives.
"""
import json
import os
import re
import subprocess
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
BP = os.path.join(ROOT, "behavior_pack")
BUILDS = os.path.join(ROOT, "builds")
sys.path.insert(0, HERE)

import generate_ship  # noqa: E402
import nbt_le  # noqa: E402

UUID_RE = re.compile(r"^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
FIXED_TIME = (2026, 12, 6, 0, 0, 0)


def check(cond, msg):
    if not cond:
        raise SystemExit("VALIDATION FAILED: " + msg)
    print("  ok  " + msg)


def pack_files(folder):
    out = []
    for d, _, files in os.walk(folder):
        for f in files:
            if f.startswith(".") or f.endswith((".pyc",)):
                continue
            full = os.path.join(d, f)
            out.append((full, os.path.relpath(full, folder).replace(os.sep, "/")))
    return sorted(out, key=lambda t: t[1])


def write_zip(path, entries):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for full, arc in entries:      # files only: no empty directory entries
            info = zipfile.ZipInfo(arc, FIXED_TIME)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            with open(full, "rb") as f:
                z.writestr(info, f.read())


def validate():
    print("Validating behavior pack")
    # manifest
    with open(os.path.join(BP, "manifest.json")) as f:
        man = json.load(f)
    check(man.get("format_version") == 2, "manifest format_version 2")
    uuids = [man["header"]["uuid"]] + [m["uuid"] for m in man["modules"]]
    check(all(UUID_RE.match(u) for u in uuids), "manifest UUIDs are valid v4 UUIDs")
    check(len(set(uuids)) == len(uuids), "manifest UUIDs are unique")
    check(man["header"]["min_engine_version"] >= [1, 26, 60], "min_engine_version >= 1.26.60 (needed by @minecraft/server 2.11.0)")
    script_mods = [m for m in man["modules"] if m["type"] == "script"]
    check(len(script_mods) == 1 and script_mods[0]["language"] == "javascript", "one javascript script module")
    entry = os.path.join(BP, script_mods[0]["entry"])
    check(os.path.isfile(entry), f"script entry {script_mods[0]['entry']} exists")
    deps = {d.get("module_name"): d.get("version") for d in man.get("dependencies", [])}
    check(deps == {"@minecraft/server": "2.11.0"}, "only dependency is @minecraft/server 2.11.0 (stable, no experiments)")
    # every JSON file parses
    for full, arc in pack_files(BP):
        if arc.endswith(".json"):
            with open(full) as f:
                json.load(f)
    check(True, "all JSON files parse")
    # icon
    with open(os.path.join(BP, "pack_icon.png"), "rb") as f:
        check(f.read(8) == b"\x89PNG\r\n\x1a\n", "pack_icon.png is a PNG")
    # structure files: segments of <= 64 blocks along X that join into the full ship
    folder = os.path.join(BP, "structures", "bismarck")
    files = sorted(f for f in os.listdir(folder) if f.endswith(".mcstructure"))
    check(files == [f"kms_bismarck_{i}.mcstructure" for i in range(len(files))], f"{len(files)} structure segments")
    schema = generate_ship.load_schema(os.path.join(HERE, "data", "block_schema_1.26.60.json"))
    total_x = 0
    for f in files:
        with open(os.path.join(folder, f), "rb") as fh:
            root = nbt_le.loads(fh.read())
        size = root["size"]
        check(root["format_version"] == 1 and size[0] <= 64 and size[1:] == [generate_ship.LY, generate_ship.LZ],
              f"{f} parses, size {size}")
        layers = root["structure"]["block_indices"]
        pal = root["structure"]["palette"]["default"]["block_palette"]
        n = size[0] * size[1] * size[2]
        check(len(layers) == 2 and all(len(l) == n for l in layers), f"{f}: two block layers of size x*y*z")
        check(all(-1 <= i < len(pal) for i in layers[0]) and set(layers[1]) == {-1}, f"{f}: indices reference the palette")
        generate_ship.validate_palette([(b["name"], tuple(sorted(b["states"].items()))) for b in pal], schema)
        check(True, f"{f}: all {len(pal)} palette entries match the 1.26.60 block-state schema")
        total_x += size[0]
    check(total_x == generate_ship.LX, f"segments add up to the full length {generate_ship.LX}")
    try:
        generate_ship.validate_palette([("minecraft:lever", (("lever_direction", "sideways"), ("open_bit", 0)))], schema)
        check(False, "validator rejects a bad block state")
    except SystemExit as e:
        check("not in" in str(e), "validator rejects a bad block state")
    import redstone
    check(redstone.selftest(), "redstone simulator self-test")
    check(len(generate_ship.CIRCUITS) > 0 and all(c["cases"] for c in generate_ship.CIRCUITS),
          f"{len(generate_ship.CIRCUITS)} redstone circuits verified (each case lights exactly its own outputs)")
    # script references
    with open(entry) as f:
        js = f.read()
    check("SHIP.segments" in js, "script places the structure segments listed in ship_data.js")
    check('from "./ship_data.js"' in js and os.path.isfile(os.path.join(BP, "scripts", "ship_data.js")), "ship_data.js present")
    with open(os.path.join(BP, "functions", "build_bismarck.mcfunction")) as f:
        check("scriptevent bismarck:build_here" in f.read(), "function triggers the script builder")


def selftest():
    try:
        subprocess.run(["node", "--version"], check=True, capture_output=True)
    except (OSError, subprocess.CalledProcessError):
        print("  --  node not found: skipped the offline script self-test")
        return
    r = subprocess.run(["node", os.path.join(HERE, "test", "selftest.mjs")], capture_output=True, text=True)
    check(r.returncode == 0, "offline script self-test (mocked @minecraft/server): " + (r.stdout.strip() or r.stderr.strip()[-400:]))


def package():
    print("Packaging")
    os.makedirs(BUILDS, exist_ok=True)
    files = pack_files(BP)
    bp_pack = os.path.join(BUILDS, "KMS_Bismarck_BP.mcpack")
    addon = os.path.join(BUILDS, "KMS_Bismarck.mcaddon")
    write_zip(bp_pack, files)
    write_zip(addon, [(full, "KMS_Bismarck_BP/" + arc) for full, arc in files])
    for path, prefix in ((bp_pack, ""), (addon, "KMS_Bismarck_BP/")):
        with zipfile.ZipFile(path) as z:
            names = z.namelist()
            check(z.testzip() is None, f"{os.path.basename(path)} CRC ok ({len(names)} files)")
            check(prefix + "manifest.json" in names, f"{os.path.basename(path)}: manifest.json at {prefix or 'root'}")
            check(not any(n.endswith("/") for n in names), f"{os.path.basename(path)}: no empty directory entries")
            json.loads(z.read(prefix + "manifest.json"))
    check(not os.path.exists(os.path.join(BUILDS, "KMS_Bismarck_RP.mcpack")),
          "no resource pack: the ship uses vanilla blocks only, so none is needed")


SCRIPT_PLACED = {"wall_sign", "noteblock", "daylight_detector_inverted", "lit_redstone_lamp", "stone_button", "verdant_froglight", "black_concrete",
                 "water", "stone", "stone_bricks"}


def write_schema(full):
    """Refresh source/data/block_schema_*.json from full block-state data, for the blocks this add-on uses."""
    folder = os.path.join(BP, "structures", "bismarck")
    used = set(SCRIPT_PLACED)
    for f in os.listdir(folder):
        with open(os.path.join(folder, f), "rb") as fh:
            used |= {b["name"][10:] for b in nbt_le.loads(fh.read())["structure"]["palette"]["default"]["block_palette"]}
    used |= generate_ship.FRAGILE_USED
    used.discard("air")
    missing = sorted(used - set(full))
    if missing:
        raise SystemExit(f"blocks missing from the block-state data: {missing}")
    path = os.path.join(HERE, "data", "block_schema_1.26.60.json")
    with open(path, "w") as f:
        json.dump({"source": "Derived from PrismarineJS minecraft-data blockStates.json; only the blocks this add-on uses. "
                             "Regenerate with source/build.py --states <full blockStates.json>.",
                   "blocks": {n: full[n] for n in sorted(used)}}, f, indent=0, sort_keys=True)
    print(f"  ok  wrote {os.path.relpath(path, ROOT)} ({len(used)} blocks)")


def main():
    states = None
    if "--states" in sys.argv:
        states = sys.argv[sys.argv.index("--states") + 1]
        schema = generate_ship.load_schema(states)
        sys.argv = [sys.argv[0], states]
        print(f"Using full block-state data {states} ({len(schema)} blocks)")
    else:
        sys.argv = [sys.argv[0]]
    print("Generating structure")
    generate_ship.main()
    if states:
        write_schema(schema)
    validate()
    selftest()
    package()
    print("Done.")


if __name__ == "__main__":
    main()
