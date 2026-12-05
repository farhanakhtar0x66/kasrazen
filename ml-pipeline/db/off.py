"""Turns ingest_off.py's JSONL into food rows for build_db.py, dropping labels that can't be true."""
import json


def load(path, report):
    out, bad = [], 0
    for line in open(path):
        p = json.loads(line)
        n = p["n"]
        n.setdefault("fiber", 0.0)
        if n.get("sodium", 0) > 40000:  # mg/100 g; pure salt is ~39 g sodium, so this was typed in the wrong unit
            n.pop("sodium")
        if n.get("sugar", 0) > n["carbs"]:
            n.pop("sugar")
        at = 4 * n["protein"] + 4 * n["carbs"] + 9 * n["fat"]
        if not (0 <= n["kcal"] <= 900) or n["protein"] + n["carbs"] + n["fat"] > 101 or abs(at - n["kcal"]) > 0.35 * max(n["kcal"], at, 30):
            bad += 1
            continue
        name = p["name"] if not p.get("brand") or p["brand"].lower() in p["name"].lower() else f"{p['brand']} {p['name']}"
        portions = [("1 serving", p["serving_g"], True)] if p.get("serving_g") else []
        out.append({"pack": "off_in", "src_id": p["code"], "name": name[:120], "kind": "packaged", "prep": None, "n": n,
                    "quality": 1, "portions": portions, "aliases": [], "barcode": p["code"], "brand": p.get("brand"),
                    "serving_g": p.get("serving_g")})
    report.append(f"off: kept {len(out)}, dropped {bad} impossible labels")
    return out
