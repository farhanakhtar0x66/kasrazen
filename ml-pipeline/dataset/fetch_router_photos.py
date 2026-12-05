"""Collects openly licensed photos for the router (and a few plates to test the food model on), with attribution.

    .venv/bin/python -I dataset/fetch_router_photos.py                 # → data/raw/router/…, data/raw/foodtest/…
    .venv/bin/python -I dataset/fetch_router_photos.py --per-term 30   # fewer per search term

Sources and licences (each photo's source, author and licence go in data/raw/router/SOURCES.csv):
- Open Food Facts product photos (CC BY-SA 3.0): pack fronts → packages, nutrition tables and ingredient lists → labels.
- Wikimedia Commons (only CC BY, CC BY-SA, CC0 and public-domain files): plated meals, not-food scenes, test plates.
Blurry and dark examples are made from these at training time (classifier/train_router.py), not downloaded.

Downloads are small thumbnails (≤ 640 px), a few at a time, with a generic client name and no personal data.
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import sys
import time
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UA = "Kasrazen-dbbuild/0.1 (offline food database builder)"
COMMONS = "https://commons.wikimedia.org/w/api.php"
OFF = "https://world.openfoodfacts.org/api/v2/search"
OK_LICENCE = re.compile(r"^(CC BY(-SA)? [0-9.]+|CC0|Public domain|PD|CC-BY|CC-BY-SA)", re.I)

PLATED = ["thali", "rajma chawal", "dal rice", "curd rice", "biryani", "chole bhature", "paneer curry", "idli sambar",
          "masala dosa", "poha", "pav bhaji", "Indian food plate", "dal makhani", "khichdi", "aloo paratha",
          "food plate meal", "breakfast plate", "lunch plate", "salad bowl", "pasta dish", "curry bowl", "fried rice plate",
          "noodles bowl", "sandwich plate", "pizza", "burger fries", "soup bowl", "omelette plate", "steak dinner", "sushi plate"]
NOT_FOOD = ["living room", "bedroom interior", "office desk", "laptop computer", "bookshelf", "street india", "car",
            "bicycle", "dog", "cat", "shoes", "park bench", "tree", "building", "keyboard", "television", "sofa",
            "kitchen sink", "garden", "train station", "beach", "mountain", "classroom", "toys", "clothes"]
FOODTEST = {"rajma_chawal": "rajma chawal", "rajma": "rajma", "dal_chawal": "dal chawal", "curd_rice": "curd rice",
            "thali": "thali vegetarian", "chole": "chole", "paneer": "paneer butter masala", "poha": "poha"}


def get(url: str, tries: int = 6) -> bytes:
    import urllib.error
    for i in range(tries):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=40) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code not in (429, 500, 502, 503, 504) or i == tries - 1:
                raise
            wait = e.headers.get("Retry-After")
            time.sleep(min(900, int(wait)) if wait and wait.isdigit() else 5 * 2 ** i)
        except Exception:  # noqa: BLE001  (timeouts, resets)
            if i == tries - 1:
                raise
            time.sleep(3 * (i + 1))
    return b""


CACHE: Path | None = None


def cached(key: str, fetch):
    """Search results are cached, so a rerun after a rate limit resumes instead of starting over."""
    if CACHE is None:
        return fetch()
    f = CACHE / (re.sub(r"[^A-Za-z0-9]+", "_", key) + ".json")
    if f.exists():
        return json.loads(f.read_text())
    v = fetch()
    CACHE.mkdir(parents=True, exist_ok=True)
    f.write_text(json.dumps(v))
    return v


def commons(term: str, n: int) -> list[dict]:
    try:
        return cached(f"commons {term} {n}", lambda: _commons(term, n))
    except Exception as e:  # noqa: BLE001
        print(f"  search '{term}' failed ({e}); skipped")
        return []


def _commons(term: str, n: int) -> list[dict]:
    out, offset = [], 0
    while len(out) < n and offset < 400:
        q = {"action": "query", "format": "json", "generator": "search", "gsrnamespace": 6, "gsrlimit": 50, "gsroffset": offset,
             "gsrsearch": f"filetype:bitmap {term}", "prop": "imageinfo", "iiprop": "url|mime|extmetadata", "iiurlwidth": 640,
             "iiextmetadatafilter": "LicenseShortName|Artist"}
        d = json.loads(get(COMMONS + "?" + urllib.parse.urlencode(q)))
        pages = sorted(d.get("query", {}).get("pages", {}).values(), key=lambda p: p.get("index", 0))
        for p in pages:
            ii = (p.get("imageinfo") or [{}])[0]
            meta = ii.get("extmetadata", {})
            lic = meta.get("LicenseShortName", {}).get("value", "")
            if ii.get("mime") != "image/jpeg" or not OK_LICENCE.match(lic) or not ii.get("thumburl"):
                continue
            artist = re.sub(r"<[^>]+>", "", meta.get("Artist", {}).get("value", "")).strip()[:120]
            out.append({"url": ii["thumburl"], "page": ii.get("descriptionurl", ""), "licence": lic, "author": artist,
                        "entity": "commons:" + p["title"]})
        if "continue" not in d:
            break
        offset = d["continue"].get("gsroffset", offset + 50)
        time.sleep(1.5)
    return out[:n]


def off(n: int, country: str | None) -> list[dict]:
    try:
        return cached(f"off {country} {n}", lambda: _off(n, country))
    except Exception as e:  # noqa: BLE001  (the search API is often overloaded: 503)
        print(f"  open food facts search ({country or 'world'}) failed ({e}); skipped")
        return []


def _off(n: int, country: str | None) -> list[dict]:
    out, page = [], 1
    while len(out) < n and page < 20:
        q = {"page_size": 100, "page": page, "fields": "code,image_front_url,image_nutrition_url,image_ingredients_url",
             "sort_by": "unique_scans_n"}
        if country:
            q["countries_tags"] = f"en:{country}"
        d = json.loads(get(OFF + "?" + urllib.parse.urlencode(q)))
        for p in d.get("products", []):
            if p.get("code"):
                out.append(p)
        page += 1
        time.sleep(6.5)     # Open Food Facts asks for ≤ 10 search requests a minute
    return out[:n]


def label_urls(code: str) -> dict:
    """The search API only gives the front photo; the product API names the nutrition-table and ingredient photos."""
    def fetch():
        time.sleep(1.0)     # product reads: ≤ 100 a minute (3 threads)
        d = json.loads(get(f"https://world.openfoodfacts.org/api/v2/product/{code}?fields=selected_images"))
        sel = d.get("product", {}).get("selected_images", {})
        out = {}
        for kind in ("nutrition", "ingredients"):
            disp = sel.get(kind, {}).get("display", {})
            url = disp.get("en") or next(iter(disp.values()), None)
            if url:
                out[kind] = url
        return out
    try:
        return cached(f"offp {code}", fetch)
    except Exception as e:  # noqa: BLE001
        print(f"  product {code} failed ({type(e).__name__}); skipped")
        return {}


def thumb(url: str, width: int = 500) -> str:
    """A Commons file at one of the standard thumbnail widths, which the image servers cache and limit less."""
    if "upload.wikimedia.org" not in url:
        return url
    url = url.split("?")[0]
    if "/thumb/" in url:
        return re.sub(r"/\d+px-", f"/{width}px-", url)
    head, name = url.rsplit("/", 1)
    return head.replace("/commons/", "/commons/thumb/", 1) + f"/{name}/{width}px-{name}"


PAUSE = 0.0


def save(item: dict, dst: Path) -> dict | None:
    if dst.exists():
        return {**item, "file": str(dst)}
    time.sleep(PAUSE)
    try:
        data = get(thumb(item["url"]))
    except Exception as e:  # noqa: BLE001
        print(f"  skip {item['url'][:80]}: {type(e).__name__}")
        return None
    if len(data) < 4000 or not data[:3] == b"\xff\xd8\xff":
        return None
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(data)
    return {**item, "file": str(dst)}


def slug(s: str) -> str:
    return re.sub(r"[^A-Za-z0-9]+", "_", s)[:60].strip("_")


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--out", default=str(ROOT / "data" / "raw"))
    ap.add_argument("--per-term", type=int, default=16)
    ap.add_argument("--products", type=int, default=450)
    ap.add_argument("--only", choices=["labels", "not_food"], help="fetch just this route (not_food: slowly, one at a time)")
    a = ap.parse_args()
    global PAUSE
    if a.only == "not_food":
        PAUSE = 2.0
    out = Path(a.out)
    global CACHE
    CACHE = out / "router" / ".cache"
    jobs: list[tuple[dict, Path]] = []

    seen: set[str] = set()
    groups = {None: (("plated", PLATED), ("not_food", NOT_FOOD)), "not_food": (("not_food", NOT_FOOD),), "labels": ()}[a.only]
    for route, terms in groups:
        for t in terms:
            for it in commons(t, a.per_term):
                if it["entity"] in seen:
                    continue
                seen.add(it["entity"])
                jobs.append(({**it, "route": route, "term": t}, out / "router" / route / slug(it["entity"]) / "a.jpg"))
            print(f"  commons {route}: {t}", flush=True)
            time.sleep(1.0)
    for name, t in {} if a.only else FOODTEST.items():
        for k, it in enumerate(commons(t, 4)):
            jobs.append(({**it, "route": "foodtest", "term": t}, out / "foodtest" / f"{name}_{k}.jpg"))

    prods = [] if a.only == "not_food" else off(a.products // 2, "india") + off(a.products // 2, None)
    print(f"  open food facts: {len(prods)} products")
    need = [p["code"] for p in prods if not (p.get("image_nutrition_url") or p.get("image_ingredients_url"))]
    with ThreadPoolExecutor(3) as ex:      # 3 at a time stays under the product-read limit
        labels = dict(zip(need, ex.map(label_urls, need)))
    done_codes: set[str] = set()
    for p in prods:
        if p["code"] in done_codes:
            continue
        done_codes.add(p["code"])
        base = {"licence": "CC BY-SA 3.0", "author": "Open Food Facts contributors",
                "page": f"https://world.openfoodfacts.org/product/{p['code']}", "entity": "off:" + p["code"]}
        if p.get("image_front_url") and not a.only:
            jobs.append(({**base, "url": p["image_front_url"], "route": "packages", "term": "front"},
                         out / "router" / "packages" / p["code"] / "front.jpg"))
        urls = {k: p[f"image_{k}_url"] for k in ("nutrition", "ingredients") if p.get(f"image_{k}_url")} or labels.get(p["code"], {})
        for kind, url in urls.items():
            jobs.append(({**base, "url": url, "route": "labels", "term": kind},
                         out / "router" / "labels" / p["code"] / f"{kind}.jpg"))

    # Two hosts with separate limits: download them side by side, test plates first (they're few and needed most).
    wiki = [j for j in jobs if "wikimedia" in j[0]["url"]]
    wiki.sort(key=lambda j: j[0]["route"] != "foodtest")
    offj = [j for j in jobs if "wikimedia" not in j[0]["url"]]
    print(f"downloading {len(jobs)} photos ({len(wiki)} Commons, {len(offj)} Open Food Facts) …", flush=True)
    with ThreadPoolExecutor(1 if PAUSE else 2) as ew, ThreadPoolExecutor(3) as eo:
        a_, b_ = ew.map(lambda j: save(*j), wiki), eo.map(lambda j: save(*j), offj)
        rows = [r for r in list(a_) + list(b_) if r]
    with open(out / "router" / (f"SOURCES_{a.only}.csv" if a.only else "SOURCES.csv"), "w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["route", "file", "term", "licence", "author", "page", "url", "entity"])
        w.writeheader()
        for r in rows:
            w.writerow({k: r.get(k, "") for k in w.fieldnames})
    from collections import Counter
    print("saved:", dict(Counter(r["route"] for r in rows)))


if __name__ == "__main__":
    main()
