#!/usr/bin/env python3
"""Incremental translation of UltraTel resource keys. Existing translations are immutable."""
import argparse
import html
import json
import re
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "TMessagesProj/src/main/res"
CAT = ROOT / "localization/telegram-platform-candidates.json"
LIVE = ROOT / "localization/telegram-android-official.json"
FORMAT = re.compile(r"%(?:\d+\$)?[-#+ 0,(<]*\d*(?:\.\d+)?[a-zA-Z%]")
# Android directory, provider target. Keep script/region variants distinct.
ALIASES = {
    "en": ("values", "en"), "pt-br": ("values-pt-rBR", "pt"),
    "pt-pt": ("values-pt", "pt"), "pt": ("values-pt", "pt"),
    "zh-hans": ("values-zh", "zh-CN"), "zh-hant": ("values-b+zh+Hant", "zh-TW"),
    "zh-cn": ("values-zh", "zh-CN"), "zh-tw": ("values-b+zh+Hant", "zh-TW"),
    "id": ("values-b+id", "id"), "he": ("values-b+he", "iw"),
    "fil": ("values-b+fil", "tl"), "nb": ("values-nb", "no"),
}
def normalize(code):
    return code.replace("_", "-").lower()
def destination(code):
    code = normalize(code)
    if code in ALIASES:
        return ALIASES[code]
    if not re.fullmatch(r"[a-z]{2,3}(?:-[a-z0-9]{2,8})*", code):
        raise ValueError("Unsupported locale code: " + code)
    if "-" not in code:
        return "values-" + code, code
    parts = code.split("-")
    parts = [parts[0]] + [p.title() if len(p) == 4 else p.upper() if len(p) == 2 else p for p in parts[1:]]
    return "values-b+" + "+".join(parts), code
def read_strings(path):
    if not path.exists():
        return {}
    result = {}
    for node in ET.parse(path).getroot().findall("string"):
        key = node.get("name")
        if key in result and key.startswith("UltraTel"):
            raise ValueError("Duplicate key: " + key)
        if len(node) == 0:
            result[key] = node.text or ""
    return result
def android_xml(value):
    # Android string escapes are distinct from XML entity escapes.
    value = value.replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")
    return html.escape(value, quote=False)
def valid(source, translated):
    return bool(translated.strip()) and "LOC_ERR" not in translated and sorted(FORMAT.findall(source)) == sorted(FORMAT.findall(translated))
def insert(path, values):
    if not values:
        return
    original = path.read_text(encoding="utf-8") if path.exists() else '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n</resources>\n'
    if not re.search(r"</resources>\s*$", original):
        raise ValueError("Missing resource closing tag: " + str(path))
    lines = "".join('    <string name="%s">%s</string>\n' % (key, android_xml(val)) for key, val in sorted(values.items()))
    updated = re.sub(r"</resources>(\s*)$", lambda m: lines + "</resources>" + m[1], original)
    ET.fromstring(updated)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(updated, encoding="utf-8")
def load_codes():
    data = json.loads(CAT.read_text(encoding="utf-8"))
    codes = set(data["languages"])
    authoritative = LIVE.exists()
    if authoritative:
        raw = json.loads(LIVE.read_text(encoding="utf-8"))
        if isinstance(raw, dict):
            authoritative = raw.get("source") == "langpack.getLanguages:android"
            raw = raw["languages"]
        codes.update(x["lang_code"] if isinstance(x, dict) else x for x in raw if not isinstance(x, dict) or x.get("official", True))
    return sorted({normalize(x) for x in codes}), authoritative
def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--report", type=Path, required=True)
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()
    codes, authoritative = load_codes()
    default = read_strings(RES / "values/strings.xml")
    default.update(read_strings(RES / "values/ultratel_updater.xml"))
    default.update(read_strings(RES / "values/ultratel_messages.xml"))
    ghost_keys = read_strings(RES / "values/ultratel_ghost.xml")
    default.update(ghost_keys)
    keys = {k:v for k,v in default.items() if k.startswith("UltraTel")}
    report = {"live_catalog_present": authoritative, "source_keys": len(keys), "locales": {}}
    if not args.dry_run:
        from deep_translator import GoogleTranslator
        supported = set(GoogleTranslator().get_supported_languages(as_dict=True).values())
    for code in codes:
        row = report["locales"][code] = {"generated": [], "reused": [], "missing": [], "errors": {}}
        try:
            folder, target = destination(code)
            path = RES / folder / "strings.xml"
            updater_path = RES / folder / "ultratel_updater.xml"
            existing = read_strings(path)
            existing.update(read_strings(updater_path))
            messages_path = RES / folder / "ultratel_messages.xml"
            existing.update(read_strings(messages_path))
            ghost_path = RES / folder / "ultratel_ghost.xml"
            existing.update(read_strings(ghost_path))
            missing = {k:v for k,v in keys.items() if k not in existing}
            row["missing"] = sorted(missing)
            if args.dry_run or not missing:
                continue
            pending = {}
            for key, source in missing.items():
                try:
                    # Reuse only unambiguous exact official-source matches.
                    equivalent = [k for k,v in default.items() if not k.startswith("UltraTel") and v == source]
                    official = {existing[k] for k in equivalent if k in existing and valid(source, existing[k])}
                    if len(official) == 1 and not any("\\" in v for v in official):
                        translated = official.pop()
                        row["reused"].append(key)
                    else:
                        if target not in supported:
                            raise ValueError("Provider does not support target " + target)
                        # Never submit markup or format parameters until a protected-token pipeline is implemented.
                        if FORMAT.search(source) or "\\" in source or "<" in source or ">" in source:
                            raise ValueError("Requires manual translation: formatted source")
                        translated = None
                        for attempt in range(2):
                            try:
                                translated = GoogleTranslator(source="en", target=target).translate(source)
                                if translated and valid(source, translated):
                                    break
                                raise ValueError("Empty or invalid provider response")
                            except Exception:
                                if attempt == 1:
                                    raise
                                time.sleep(2)
                        row["generated"].append(key)
                        time.sleep(0.15)
                    if not valid(source, translated):
                        raise ValueError("Placeholder or output validation failed")
                    pending[key] = translated
                except Exception as exc:
                    row["errors"][key] = str(exc)[:200]
            def message_key(k):
                return k.startswith("UltraTelBulk") or k in {"UltraTelEmptyMessage", "UltraTelSelectRecipient"}
            insert(path, {k:v for k,v in pending.items() if not k.startswith("UltraTelUpdate") and not message_key(k) and k not in ghost_keys})
            insert(updater_path, {k:v for k,v in pending.items() if k.startswith("UltraTelUpdate")})
            insert(messages_path, {k:v for k,v in pending.items() if message_key(k)})
            insert(ghost_path, {k:v for k,v in pending.items() if k in ghost_keys})
            row["missing"] = sorted(set(missing) - set(pending))
        except Exception as exc:
            row["errors"]["locale"] = str(exc)[:200]
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("Locales:", len(codes), "Keys:", len(keys), "Locales with gaps/errors:", sum(bool(v["missing"] or v["errors"]) for v in report["locales"].values()))
    print("Live catalog present:", authoritative)
if __name__ == "__main__":
    main()
