"""India-first barcode pack from Open Food Facts (ODbL 1.0), through its search API at the polite rate
(≤10 searches a minute, a named User-Agent). Only products whose nutrition facts are marked complete.

    .venv/bin/python -I db/ingest_off.py --out data/off_in.jsonl [--country india]
"""
import argparse, json, time, urllib.parse, urllib.request

API = "https://world.openfoodfacts.org/api/v2/search"
UA = "Kasrazen-dbbuild/0.1 (offline food database builder)"
FIELDS = "code,product_name,product_name_en,brands,serving_quantity,nutriments,popularity_key"
WANT = {"energy-kcal_100g": "kcal", "proteins_100g": "protein", "carbohydrates_100g": "carbs", "fat_100g": "fat",
        "fiber_100g": "fiber", "sugars_100g": "sugar", "sodium_100g": "sodium"}


def page(country, n, size):
    q = urllib.parse.urlencode({"countries_tags_en": country, "states_tags": "en:nutrition-facts-completed",
                                "fields": FIELDS, "page_size": size, "page": n, "sort_by": "popularity_key"})
    req = urllib.request.Request(f"{API}?{q}", headers={"User-Agent": UA})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                return json.load(r)
        except Exception as e:  # rate limit or a slow page: back off and retry
            print(f"page {n}: {e}; retrying")
            time.sleep(30 * (attempt + 1))
    raise SystemExit(f"page {n} kept failing")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", required=True)
    ap.add_argument("--country", default="india")
    ap.add_argument("--size", type=int, default=500)
    a = ap.parse_args()
    first = page(a.country, 1, a.size)
    pages = (first["count"] + a.size - 1) // a.size
    seen, kept = set(), 0
    with open(a.out, "w") as fh:
        for n in range(1, pages + 1):
            d = first if n == 1 else page(a.country, n, a.size)
            for p in d["products"]:
                code = p.get("code")
                name = (p.get("product_name_en") or p.get("product_name") or "").strip()
                if not code or code in seen or not name or not (8 <= len(code) <= 14):
                    continue
                nut = p.get("nutriments") or {}
                v = {WANT[k]: x for k in WANT if (x := _num(nut.get(k), 0, 5000)) is not None}
                if "kcal" not in v and (kj := _num(nut.get("energy_100g"), 0, 4000)) is not None:
                    v["kcal"] = kj / 4.184  # only kJ printed
                if not all(k in v for k in ("kcal", "protein", "carbs", "fat")):
                    continue
                if "sodium" in v:
                    v["sodium"] *= 1000  # g → mg
                seen.add(code)
                fh.write(json.dumps({"code": code, "name": name, "brand": (p.get("brands") or "").split(",")[0].strip() or None,
                                     "serving_g": _num(p.get("serving_quantity"), 0.5, 2000), "n": v}, ensure_ascii=False) + "\n")
                kept += 1
            print(f"page {n}/{pages}: {kept} kept", flush=True)
            time.sleep(7)
    print(f"{a.out}: {kept} products with full macros for {a.country}")


def _num(s, lo=0, hi=2000):
    try:
        g = float(s)
        return g if lo <= g < hi and (lo > 0 or g >= 0) else None
    except (TypeError, ValueError):
        return None


if __name__ == "__main__":
    main()
