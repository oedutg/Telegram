#!/usr/bin/env python3
"""Check the actual Telegram binary localization assets inside the signed APK."""
import argparse
import re
import struct
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZipFile


def java_hash(value):
    result = 0
    for unit in struct.unpack("<" + "H" * (len(value.encode("utf-16-le")) // 2), value.encode("utf-16-le")):
        result = (31 * result + unit) & 0xFFFFFFFF
    return result


def asset_name(directory):
    if directory == "values":
        return "localization_en.bin"
    tag = directory.removeprefix("values-")
    tag = tag[2:].replace("+", "-") if tag.startswith("b+") else tag.replace("-r", "-", 1)
    return "localization_" + re.sub(r"[^a-z0-9_]", "_", tag.lower()) + ".bin"


def read_strings(data):
    count, = struct.unpack_from("<I", data)
    result = {}
    pos = 4
    for _ in range(count):
        key, = struct.unpack_from("<I", data, pos)
        pos += 4
        start = pos
        size = data[pos]
        pos += 1
        if size == 254:
            size = int.from_bytes(data[pos:pos+3], "little")
            pos += 3
        value = data[pos:pos+size].decode("utf-8")
        pos += size
        pos += (-(pos - start)) % 4
        result[key] = value
    if pos != len(data):
        raise ValueError("invalid localization asset length")
    return result


def read_resource_hashes(data):
    count, = struct.unpack_from("<I", data)
    if len(data) != 4 + count * 8:
        raise ValueError("invalid resource ID map length")
    return {name_hash for _, name_hash in struct.iter_unpack("<II", data[4:])}


def expected_strings(path):
    pairs = {}
    for node in ET.parse(path).getroot().findall("string"):
        value = "".join(node.itertext()).replace("\\n", "\n").replace("\\", "").replace("&lt;", "<")
        pairs[node.attrib["name"]] = value
    return pairs


def verify(apk, resources):
    sources = sorted(resources.glob("values*/ultratel_ghost.xml"))
    base = expected_strings(resources / "values/ultratel_ghost.xml")
    if len(sources) < 71 or len(base) != 16:
        raise AssertionError(f"incomplete ghost translation set: {len(sources)} locales, {len(base)} keys")
    errors = []
    with ZipFile(apk) as archive:
        bindings = read_resource_hashes(archive.read("assets/string_resource_ids.bin"))
        for name in base:
            if java_hash(name) not in bindings:
                errors.append(f"resource ID mapping missing: {name}")
        for path in sources:
            expected = expected_strings(path)
            if expected.keys() != base.keys():
                errors.append(f"{path.parent.name}: wrong source key set")
                continue
            asset = "assets/" + asset_name(path.parent.name)
            try:
                strings = read_strings(archive.read(asset))
            except KeyError:
                errors.append(f"{asset}: missing")
                continue
            for key, value in expected.items():
                actual = strings.get(java_hash(key))
                if not actual or actual != value:
                    errors.append(f"{asset}: missing or incorrect {key}")
    if errors:
        raise AssertionError("\n".join(errors))
    print(f"Ghost localization OK: {len(sources)} locales, {len(base)} keys each, resource ID mapping present.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--resources", type=Path, default=Path("TMessagesProj/src/main/res"))
    args = parser.parse_args()
    verify(args.apk, args.resources)

