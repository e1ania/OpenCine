#!/usr/bin/env python3
"""Extract and apply Simplified Chinese translations for OpenCine Android string resources.

The three shared UI modules each own their own strings.xml, so a translation is three
values-zh-rCN folders, not one. This keeps placeholders checked mechanically: a dropped
%1$s crashes at runtime with a format error, which is the usual way a localization breaks.

Usage (from the repo root that contains Android/):
    python tools/i18n_zh.py extract --repo src/OpenCine --out i18n
    python tools/i18n_zh.py apply   --repo src/OpenCine --out i18n
    python tools/i18n_zh.py check   --repo src/OpenCine --out i18n
"""

from __future__ import annotations

import argparse
import csv
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

MODULES = ("monitor-ui", "camera-controls", "appkit")
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[@a-zA-Z]|%[.\d]*[df]")
RES = "Android/{module}/src/main/res"


def strings_xml(repo: Path, module: str) -> Path:
    return repo / RES.format(module=module) / "values" / "strings.xml"


def zh_xml(repo: Path, module: str) -> Path:
    return repo / RES.format(module=module) / "values-zh-rCN" / "strings.xml"


def read(path: Path) -> list[tuple[str, str]]:
    root = ET.parse(path).getroot()
    return [(el.get("name", ""), "".join(el.itertext())) for el in root.findall("string")]


def placeholders(text: str) -> list[str]:
    return sorted(PLACEHOLDER.findall(text))


def extract(repo: Path, out: Path) -> None:
    out.mkdir(parents=True, exist_ok=True)
    total = 0
    for module in MODULES:
        rows = read(strings_xml(repo, module))
        total += len(rows)
        with (out / f"{module}.tsv").open("w", encoding="utf-8", newline="") as handle:
            writer = csv.writer(handle, delimiter="\t")
            writer.writerow(("name", "en", "zh"))
            for name, text in rows:
                writer.writerow((name, text, ""))
    print(f"extracted {total} strings into {out}")


def load(out: Path, module: str) -> list[tuple[str, str, str]]:
    path = out / f"{module}.tsv"
    if not path.is_file():
        raise SystemExit(f"missing {path}; run extract first")
    with path.open(encoding="utf-8", newline="") as handle:
        rows = list(csv.reader(handle, delimiter="\t"))
    if not rows or rows[0] != ["name", "en", "zh"]:
        raise SystemExit(f"{path}: expected header name\\ten\\tzh")
    return [(r[0], r[1], r[2] if len(r) > 2 else "") for r in rows[1:]]


def apply(repo: Path, out: Path) -> None:
    missing = 0
    written = 0
    for module in MODULES:
        root = ET.Element("resources")
        for name, en, zh in load(out, module):
            if not zh.strip():
                missing += 1
                continue
            want, got = placeholders(en), placeholders(zh)
            if want != got:
                raise SystemExit(f"{module}/{name}: placeholders {want} != {got}")
            node = ET.SubElement(root, "string", {"name": name})
            node.text = zh
            written += 1
        ET.indent(root)
        target = zh_xml(repo, module)
        target.parent.mkdir(parents=True, exist_ok=True)
        ET.ElementTree(root).write(target, encoding="utf-8", xml_declaration=True)
        print(f"{target} <- {len(root)} strings")
    print(f"wrote {written} translations, {missing} still untranslated (left to the English default)")


def check(repo: Path, out: Path) -> None:
    problems = 0
    for module in MODULES:
        source = dict(read(strings_xml(repo, module)))
        for name, en, zh in load(out, module):
            if not zh.strip():
                problems += 1
                print(f"TODO {module}: {name}")
                continue
            if source.get(name) != en:
                problems += 1
                print(f"STALE {module}: {name} (English changed)")
            if placeholders(en) != placeholders(zh):
                problems += 1
                print(f"PLACEHOLDER {module}: {name}")
    print(f"{problems} problems")
    sys.exit(1 if problems else 0)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("command", choices=("extract", "apply", "check"))
    parser.add_argument("--repo", type=Path, default=Path("src/OpenCine"))
    parser.add_argument("--out", type=Path, default=Path("i18n"))
    args = parser.parse_args()
    {"extract": extract, "apply": apply, "check": check}[args.command](args.repo, args.out)


if __name__ == "__main__":
    main()
