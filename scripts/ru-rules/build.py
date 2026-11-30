#!/usr/bin/env python3
"""Builds the list of Russian services that must go DIRECT (not through the VPN) and publishes it for the app.

Runs on a server outside Russia (GitHub must be reachable), daily from cron:
    python3 build.py /opt/imba-rules            # reads /opt/imba-rules/manual-direct.txt, manual-proxy.txt
Result: <dir>/ru-direct.json  {"rev": <unix time>, "domain_suffix": [...]}, uploaded to the S3 filer
(PUBLISH_URL) so the app can fetch https://dl.imba.live/imba-app/rules/ru-direct.json.

Sources: public lists (itdoginfo allow-domains "Russia outside", v2fly category-ru with includes) + our own
manual-direct.txt (one domain per line, '#' comments). manual-proxy.txt removes domains that must NOT be direct.
Step 2 (later): probe candidates from a Russian and a foreign vantage point and add the ones that block foreign IPs.
"""
import json, os, re, sys, time, urllib.request

PUBLISH_URL = os.environ.get("PUBLISH_URL", "http://127.0.0.1:18888/buckets/imba-app/rules/ru-direct.json")
UA = {"User-Agent": "imba-rules/1"}
V2FLY = "https://raw.githubusercontent.com/v2fly/domain-list-community/master/data/"
# "outside" = Russian services that refuse foreign IPs (must be direct). NOT "inside": that one is the list of
# resources BLOCKED in Russia (YouTube, Instagram...), which must go through the VPN.
ITDOG = "https://raw.githubusercontent.com/itdoginfo/allow-domains/main/Russia/outside-raw.lst"
DOMAIN = re.compile(r"^(?=.{1,253}$)(?!-)[a-z0-9-]{1,63}(?<!-)(\.(?!-)[a-z0-9-]{1,63}(?<!-))*\.[a-z0-9-]{2,63}$")


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=40) as r:
        return r.read().decode("utf-8", "replace")


def clean(d):
    d = d.strip().lower().lstrip("*.").rstrip(".")
    try:
        d = d.encode("idna").decode("ascii")
    except Exception:
        return None
    return d if DOMAIN.match(d) else None


def v2fly(name, seen, depth=0):
    """domain-list-community file: domain:x / full:x / x, include:other (domains only, no regexp/keyword)."""
    if name in seen or depth > 3:
        return set()
    seen.add(name)
    out = set()
    try:
        text = get(V2FLY + name)
    except Exception as e:
        print("skip v2fly", name, e)
        return out
    for line in text.splitlines():
        line = line.split("#")[0].strip()
        if not line or line.startswith(("keyword:", "regexp:")):
            continue
        if line.startswith("include:"):
            out |= v2fly(line[8:].split()[0], seen, depth + 1)
            continue
        line = line.split(" ")[0].split("@")[0]
        d = clean(line.replace("domain:", "").replace("full:", ""))
        if d:
            out.add(d)
    return out


def manual(path):
    try:
        return {d for d in (clean(l.split("#")[0]) for l in open(path, encoding="utf-8")) if d}
    except FileNotFoundError:
        return set()


def main():
    base = sys.argv[1] if len(sys.argv) > 1 else "."
    os.makedirs(base, exist_ok=True)
    domains = set()
    try:
        domains |= {d for d in (clean(l) for l in get(ITDOG).splitlines()) if d}
        print("itdoginfo:", len(domains))
    except Exception as e:
        print("itdoginfo failed:", e)
    n = len(domains)
    domains |= v2fly("category-ru", set())
    print("v2fly category-ru: +", len(domains) - n)
    domains |= {"ru", "su", "xn--p1ai"}                       # Russian top-level domains
    domains |= manual(os.path.join(base, "manual-direct.txt"))
    domains -= manual(os.path.join(base, "manual-proxy.txt"))
    # safety net: well-known blocked services must never be sent direct, whatever a source says
    blocked = {"youtube.com", "googlevideo.com", "ytimg.com", "instagram.com", "cdninstagram.com", "facebook.com",
               "fbcdn.net", "x.com", "twitter.com", "twimg.com", "discord.com", "discord.gg", "discordapp.com",
               "linkedin.com", "telegram.org", "t.me", "whatsapp.com", "whatsapp.net", "signal.org", "openai.com",
               "chatgpt.com", "claude.ai", "anthropic.com", "netflix.com", "spotify.com", "soundcloud.com", "medium.com",
               "patreon.com", "torproject.org", "proton.me", "rutracker.org", "imba.live", "imba.run"}
    domains = {d for d in domains if not any(d == b or d.endswith("." + b) for b in blocked)}
    prev = os.path.join(base, "ru-direct.json")
    if len(domains) < 500:                                      # a broken source must never publish an empty list
        sys.exit(f"too few domains ({len(domains)}), not publishing")
    doc = {"rev": int(time.time()), "domain_suffix": sorted(domains)}
    body = json.dumps(doc, separators=(",", ":")).encode()
    open(prev, "wb").write(body)
    req = urllib.request.Request(PUBLISH_URL, data=body, method="PUT", headers={"Content-Type": "application/json"})
    try:
        urllib.request.urlopen(req, timeout=60).read()
        print("published", len(domains), "domains,", len(body) // 1024, "KB")
    except Exception as e:
        # SeaweedFS filer accepts POST multipart as well; fall back to curl-style upload
        sys.exit(f"publish failed: {e}")


if __name__ == "__main__":
    main()
