#!/usr/bin/env python3
"""Optional: rebuild the MCC results page by hand (the core already does this itself after every game).

usage: build_page.py [results_dir] [out_html]
  results_dir  folder with mcc<N>.json (default: plugins/MinecraftMondayCore/results)
  out_html     default: <results_dir>/index.html

Uses the same template as the core: plugin-src/results/page.html (placeholder /*MCC_DATA*/[]).
Stdlib only. Complete results (mcc<N>.json) and in_progress.json (shown as LIVE) are included;
*_incomplete.json files are skipped.
"""
import json, re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TEMPLATE = ROOT / "plugin-src" / "results" / "page.html"


def main():
    res = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "plugins" / "MinecraftMondayCore" / "results"
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else res / "index.html"
    items = []
    for f in sorted(res.iterdir()):
        if re.fullmatch(r"(mcc|mm)\d+\.json|in_progress\.json", f.name):
            items.append(json.loads(f.read_text(encoding="utf-8")))
    data = json.dumps(items, ensure_ascii=False, separators=(",", ":")).replace("</", "<\\/")
    page = TEMPLATE.read_text(encoding="utf-8").replace("/*MCC_DATA*/[]", data)
    out.write_text(page, encoding="utf-8")
    print(f"wrote {out} ({len(items)} championship(s))")


if __name__ == "__main__":
    main()
