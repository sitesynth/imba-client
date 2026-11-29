#!/usr/bin/env python3
"""Builds public/app/update/release.json (the app's update feed) from finished build files.

    python3 scripts/make-update-manifest.py 4.1.0 https://downloads.example/imba/4.1.0/ dist/*.dmg dist/*.apk dist/*.exe > release.json

The app reads https://imba.run/app/update/release.json first (then imba.live, then GitHub releases), picks the file
for its OS/architecture by name (…-macos-arm64.dmg, …-arm64-v8a.apk, …-windows-x64-installer.exe) and checks the
download against the sha256 written here before installing it.
"""
import datetime, hashlib, json, os, sys

if len(sys.argv) < 4:
    sys.exit(__doc__)
version, base, files = sys.argv[1], sys.argv[2].rstrip('/') + '/', sys.argv[3:]
now = datetime.datetime.now(datetime.timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')
assets = []
for path in files:
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for chunk in iter(lambda: f.read(1 << 20), b''):
            h.update(chunk)
    name = os.path.basename(path)
    assets.append({"name": name, "browser_download_url": base + name, "size": os.path.getsize(path),
                   "updated_at": now, "digest": "sha256:" + h.hexdigest()})
json.dump({"tag_name": "v" + version.lstrip('v'), "html_url": "https://imba.run/downloads", "published_at": now,
           "draft": False, "prerelease": False, "assets": assets}, sys.stdout, ensure_ascii=False, indent=2)
print()
