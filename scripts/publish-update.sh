#!/usr/bin/env bash
# Publishes an app version: uploads the build files to our S3 (SeaweedFS on 38.45.81.83, served as
# https://dl.imba.live/imba-app/<version>/) and writes release.json for the update feed.
#   scripts/publish-update.sh 4.1.0 ~/Downloads/imba-4.1.0/
# Then put release.json into public/app/update/ of imba-run (branch fly-migration-test) and ~/IMBA, git push.
set -euo pipefail
VER="${1:?version}"; DIR="${2:?folder with the build files}"
HOST=root@38.45.81.83; KEY="${KEY:-$HOME/.ssh/id_rsa}"
BASE="https://dl.imba.live/imba-app/$VER/"
shopt -s nullglob
FILES=("$DIR"/*.dmg "$DIR"/*.apk "$DIR"/*.exe "$DIR"/*.deb "$DIR"/*.AppImage "$DIR"/*.patch "$DIR"/*.patch.gz)
[ ${#FILES[@]} -gt 0 ] || { echo "no build files in $DIR"; exit 1; }
ssh -i "$KEY" "$HOST" "mkdir -p /tmp/imba-upd-$VER"
scp -i "$KEY" "${FILES[@]}" "$HOST:/tmp/imba-upd-$VER/"
ssh -i "$KEY" "$HOST" "set -e; for f in /tmp/imba-upd-$VER/*; do
  curl -sf -o /dev/null -F file=@\"\$f\" http://127.0.0.1:18888/buckets/imba-app/$VER/ && echo uploaded \$(basename \"\$f\")
done; rm -rf /tmp/imba-upd-$VER"
python3 "$(dirname "$0")/make-update-manifest.py" "$VER" "$BASE" "${FILES[@]}" > release.json
echo "release.json written ($(grep -c browser_download_url release.json) files)."
