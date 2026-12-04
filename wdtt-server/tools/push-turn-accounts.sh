#!/bin/sh
# Copies ~/imba-turn-accounts/accounts.json to /etc/wdtt/turn_accounts.json (0600) on the WDTT servers;
# wdtt-server re-reads it on the next request, no restart. Usage: push-turn-accounts.sh [host …]
set -eu
FILE="$HOME/imba-turn-accounts/accounts.json"
[ -f "$FILE" ] || { echo "no $FILE — run turn-account-login first" >&2; exit 1; }
python3 -I -c 'import json,sys; d=json.load(open(sys.argv[1])); print("accounts:", ", ".join(a["name"]+"/"+a["provider"]+("+link" if a.get("link") else "") for a in d["accounts"]))' "$FILE"
[ $# -gt 0 ] || set -- amsterdam lisbon berlin prague jacksonville
for h in "$@"; do
  case "$h" in
    amsterdam)    dest="root@85.31.148.149"; key="" ;;
    lisbon)       dest="root@157.173.36.241"; key="-i $HOME/.ssh/id_rsa" ;;
    berlin)       dest="root@31.70.101.181"; key="-i $HOME/.ssh/id_rsa" ;;
    prague)       dest="root@38.45.81.43"; key="-i $HOME/.ssh/id_rsa" ;;
    jacksonville) dest="root@155.103.216.71"; key="-i $HOME/.ssh/novel-letter" ;;
    *) echo "unknown host $h" >&2; continue ;;
  esac
  # shellcheck disable=SC2086
  ssh $key -o ConnectTimeout=10 "$dest" 'umask 077; cat > /etc/wdtt/turn_accounts.json.new && mv /etc/wdtt/turn_accounts.json.new /etc/wdtt/turn_accounts.json' < "$FILE" \
    && echo "$h: ok" || echo "$h: FAILED"
done
