#!/usr/bin/env python3
"""Report UltraTel string coverage and candidate hard-coded UI text.

The expected language list is intentionally supplied separately: export the
Android server catalog (langpack.getLanguages) and review its official codes.
Without that list, this script can only validate bundled languages.
"""
import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "TMessagesProj/src/main/res"
PREFIX = "UltraTel"
FORMAT = re.compile(r"%(?:\d+\$)?[-#+ 0,(<]*\d*(?:\.\d+)?[a-zA-Z%]")
UI_LITERAL = re.compile(r'(?:items\.add|setTitle|setMessage|setText|setPositiveButton|setNegativeButton|setDescription|Toast\.makeText)\s*\([^;\n]*"([^"\n]+)"')
def tag(folder):
    name = folder.name
    if name == "values":
        return "en"
    code = name.removeprefix("values-")
    if code.startswith("b+"):
        return code[2:].replace("+", "-").lower()
    return code.replace("-r", "-").lower()

def strings(path):
    root = ET.parse(path).getroot()
    result = {}
    duplicates = []
    for node in root.findall("string"):
        key = node.get("name", "")
        if not key.startswith(PREFIX):
            continue
        if key in result:
            duplicates.append(key)
        result[key] = "".join(node.itertext())
    return result, duplicates

def locale_strings(folder):
    result, duplicates = {}, []
    for name in ("strings.xml", "ultratel_updater.xml", "ultratel_messages.xml", "ultratel_ghost.xml"):
        path = folder / name
        if not path.exists():
            continue
        values, repeated = strings(path)
        duplicates.extend(repeated)
        duplicates.extend(sorted(result.keys() & values.keys()))
        result.update(values)
    return result, duplicates

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--expected", type=Path, help="JSON array of official Android locale codes, or langpack language objects")
    parser.add_argument("--strict", action="store_true", help="Require an official server catalog and full key coverage")
    parser.add_argument("--check-candidates", action="store_true", help="Validate the bundled public candidate catalog (not proof of official server coverage)")
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    default, default_duplicates = locale_strings(RES / "values")
    report = {"default_keys": sorted(default), "locales": {}, "missing_expected_locales": [], "hardcoded_candidates": []}
    errors = ["en"] if default_duplicates else []
    folders = {path.parent for name in ("strings.xml", "ultratel_updater.xml", "ultratel_messages.xml", "ultratel_ghost.xml")
               for path in RES.glob("values*/" + name)}
    for folder in sorted(folders):
        localized, duplicates = locale_strings(folder)
        code = tag(folder)
        if not localized and not re.fullmatch(r"[a-z]{2,3}(?:-[a-z0-9]+)*", code):
            continue
        missing = sorted(set(default) - set(localized))
        invalid = [key for key in default.keys() & localized.keys()
                   if not localized[key].strip() or "LOC_ERR" in localized[key]
                   or sorted(FORMAT.findall(default[key])) != sorted(FORMAT.findall(localized[key]))]
        report["locales"][code] = {"translated": len(set(default) & set(localized)), "missing": missing,
                                   "duplicates": duplicates, "invalid": sorted(invalid)}
        if missing or duplicates or invalid:
            errors.append(code)
    expected_path = args.expected
    if args.check_candidates:
        if args.expected:
            parser.error("Choose --expected or --check-candidates")
        expected_path = ROOT / "localization/telegram-platform-candidates.json"
    authoritative = False
    if expected_path:
        raw = json.loads(expected_path.read_text(encoding="utf-8"))
        if isinstance(raw, dict):
            authoritative = raw.get("source") == "langpack.getLanguages:android"
            raw = raw["languages"]
        expected = {str(x["lang_code"] if isinstance(x, dict) else x).replace("_", "-").lower()
                    for x in raw if not isinstance(x, dict) or x.get("official", True)}
        aliases = {"pt-pt": "pt", "zh-hans": "zh", "zh-cn": "zh", "zh-sg": "zh",
                   "zh-tw": "zh-hant", "zh-hk": "zh-hant", "zh-mo": "zh-hant",
                   "iw": "he", "in": "id", "tl": "fil", "no": "nb"}
        report["missing_expected_locales"] = sorted(
            code for code in expected if aliases.get(code, code) not in report["locales"]
        )
        report["expected_source"] = str(expected_path)
    else:
        report["expected_source"] = None
    report["authoritative_catalog"] = authoritative
    for module in ("TMessagesProj", "TMessagesProj_App", "TMessagesProj_AppHockeyApp"):
        for path in (ROOT / module / "src/main/java").rglob("UltraTel*.java"):
            for i, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
                if line.strip().startswith("//"):
                    continue
                # Candidate strings are reviewed by a human, not all literals are UI.
                match = UI_LITERAL.search(line)
                if match or (re.search(r'"[^"]*[À-ÿ][^"]*"', line) and not line.lstrip().startswith("*")):
                    report["hardcoded_candidates"].append({"file": str(path.relative_to(ROOT)), "line": i,
                                                          "text": line.strip()[:300]})
    payload = json.dumps(report, ensure_ascii=False, indent=2)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(payload + "\n", encoding="utf-8")
    print(payload)
    if args.strict and not authoritative:
        return 1
    if (args.strict or args.check_candidates) and (errors or report["missing_expected_locales"]):
        return 1
    return 0

if __name__ == "__main__":
    sys.exit(main())
