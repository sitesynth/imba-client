#!/usr/bin/env python3
"""Puts icon path data into config.json ("icons"), so icons can change on the site without a build.
    python3 scripts/icons-to-config.py <config.json> <msym.js built from @material-symbols/svg-500> name=material_name ...
Example: python3 scripts/icons-to-config.py public/app/config.json msym500.js bell=notifications-fill
Then publish config.json (raise "rev")."""
import json, re, sys
cfg, src, *pairs = sys.argv[1:]
txt = open(src).read(); data = json.loads(txt[txt.index('=') + 1:txt.rindex(';')])
d = json.load(open(cfg)); d.setdefault("icons", {})
for p in pairs:
    name, m = p.split("=")
    d["icons"][name] = " ".join(re.findall(r'<path[^>]*\sd="([^"]+)"', data[m]))
d["rev"] = d.get("rev", 1) + 1
json.dump(d, open(cfg, "w"), ensure_ascii=False, indent=2)
print("icons in config:", len(d["icons"]), "rev", d["rev"])
