#!/usr/bin/env python3
"""Fill the `zh` column of i18n/*.tsv from the translation tables, then report gaps.

Keeping the Chinese text in Python dicts (zh_appkit.py, zh_monitor_ui.py,
zh_camera_controls.py) rather than editing the TSVs by hand means the English column is
never touched: `check` compares it byte for byte against strings.xml, and a stray
re-typed apostrophe would show up as a false STALE.

Usage:
    python i18n/fill_zh.py            # fill + report
    python i18n/fill_zh.py --strict   # non-zero exit if anything is missing or unknown
"""

from __future__ import annotations

import argparse
import csv
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

MODULES = {
    "appkit": "zh_appkit",
    "monitor-ui": "zh_monitor_ui",
    "camera-controls": "zh_camera_controls",
}


def table(module: str) -> dict[str, str]:
    import importlib

    return getattr(importlib.import_module(MODULES[module]), "ZH")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path, default=HERE)
    parser.add_argument("--strict", action="store_true")
    args = parser.parse_args()

    problems = 0
    for module in MODULES:
        path = args.out / f"{module}.tsv"
        with path.open(encoding="utf-8", newline="") as handle:
            rows = list(csv.reader(handle, delimiter="\t"))
        if not rows or rows[0] != ["name", "en", "zh"]:
            raise SystemExit(f"{path}: unexpected header {rows[:1]}")
        zh = table(module)
        known = {row[0] for row in rows[1:]}
        unknown = sorted(set(zh) - known)
        if unknown:
            problems += len(unknown)
            print(f"UNKNOWN {module}: {len(unknown)} -> {unknown[:5]}")
        filled = 0
        for row in rows[1:]:
            text = zh.get(row[0], "")
            if text:
                filled += 1
            row[2:] = [text]
        with path.open("w", encoding="utf-8", newline="") as handle:
            csv.writer(handle, delimiter="\t").writerows(rows)
        missing = sorted(known - set(zh))
        problems += len(missing)
        print(f"{module:<16} {filled}/{len(rows) - 1} translated, {len(missing)} missing")
        for name in missing[:10]:
            print(f"  TODO {name}")

    print(f"{problems} problems")
    sys.exit(1 if problems and args.strict else 0)


if __name__ == "__main__":
    main()
