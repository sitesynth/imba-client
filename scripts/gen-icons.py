#!/usr/bin/env python3
"""Generates the app's icon set from Material Symbols (Outlined, weight 500; Apache-2.0, (c) Google).

    python3 scripts/gen-icons.py <msym.js built from the @material-symbols/svg-300 npm package: {name: "<svg ...>"}>

Edit NAMES to change which Material symbol stands for a name used in the JSON screens ("icon": "bell").
Variants: "<name>-fill" is the filled one. Output: Kotlin path data for Compose + icons.js for docs/sdui/preview.html.
"""
import json, re, sys
NAMES = {   # name used in JSON / app  ->  Material Symbols name
    "vpn_off": "vpn_key_off", "vpn_ready": "vpn_key", "vpn_on": "vpn_key-fill",
    "sim": "sim_card", "sim_off": "no_sim", "card": "credit_card", "card_off": "credit_card_off",
    "support": "support_agent", "ticket": "confirmation_number",
    "bell": "notifications", "settings": "settings", "account": "account_circle", "more": "more_vert",
    "add": "add", "done": "check_circle", "undo": "undo", "lock": "lock", "info": "info",
    "check": "check", "close": "close", "refresh": "refresh", "paste": "content_paste", "link": "link",
    "search": "search", "star": "star", "share": "share", "person": "person", "home": "home",
    "public": "public", "bolt": "bolt", "vpn": "vpn_key", "logout": "logout", "arrow": "arrow_forward", "unlock": "lock_open", "calendar": "calendar_month", "timer": "timer", "expiry": "event_available", "infinity": "all_inclusive", "flag_start": "sports_score", "speed": "speed",
}
src = sys.argv[1] if len(sys.argv) > 1 else sys.exit(__doc__)
txt = open(src).read(); data = json.loads(txt[txt.index('=') + 1:txt.rindex(';')])
icons = {}
for name, m in NAMES.items():
    ds = re.findall(r'<path[^>]*\sd="([^"]+)"', data[m]); assert ds, m
    icons[name] = " ".join(ds)
for cfg in ("YPtun/sharedUI/src/commonMain/composeResources/files/config.json",) + tuple(sys.argv[2:]):
    c = json.load(open(cfg)); c["icons"] = icons; c["rev"] = c.get("rev", 1) + 1
    json.dump(c, open(cfg, "w"), ensure_ascii=False, separators=(",", ":"))
open('docs/sdui/icons.js', 'w').write('window.ICONS=' + json.dumps(icons) + ';')
print(len(icons), 'icons')
