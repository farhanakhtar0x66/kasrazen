"""Check YouTube videos with the public oEmbed endpoint.

Usage: python3 -I tools/catalog/check_links.py <json with "video": {"youtubeId"}> <report.json>
200 = embeddable, 401 = embedding disabled, 404/400 = removed or private.
"""
import json
import sys
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor


def ids(node, out):
    if isinstance(node, dict):
        v = node.get("video")
        if isinstance(v, dict) and v.get("youtubeId"):
            out.add(v["youtubeId"])
        for x in node.values():
            ids(x, out)
    elif isinstance(node, list):
        for x in node:
            ids(x, out)
    return out


def check(vid):
    url = "https://www.youtube.com/oembed?format=json&url=https://www.youtube.com/watch?v=" + vid
    req = urllib.request.Request(url, headers={"User-Agent": "catalog-link-check"})
    try:
        with urllib.request.urlopen(req, timeout=15) as r:
            return vid, r.status, json.load(r).get("title", "")
    except urllib.error.HTTPError as e:
        return vid, e.code, ""
    except Exception as e:  # network trouble: report, don't guess
        return vid, 0, str(e)


def main(src, out):
    vids = sorted(ids(json.load(open(src)), set()))
    with ThreadPoolExecutor(8) as ex:
        res = list(ex.map(check, vids))
    report = {v: {"status": s, "title": t} for v, s, t in res}
    json.dump(report, open(out, "w"), indent=1, ensure_ascii=False)
    bad = {v: r for v, r in report.items() if r["status"] != 200}
    print(f"{len(vids)} videos checked, {len(vids) - len(bad)} ok, {len(bad)} bad")
    for v, r in sorted(bad.items()):
        print(f"  {r['status']}  {v}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2]))
